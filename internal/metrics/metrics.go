package metrics

import (
	"bufio"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"runtime"
	"sort"
	"strconv"
	"strings"
	"syscall"
	"time"
)

type Snapshot struct {
	Hostname     string    `json:"hostname"`
	OS           string    `json:"os"`
	Architecture string    `json:"architecture"`
	CollectedAt  time.Time `json:"collectedAt"`
	Uptime       int64     `json:"uptimeSeconds"`
	CPUPercent   float64   `json:"cpuPercent"`
	Memory       Memory    `json:"memory"`
	Disks        []Disk    `json:"disks"`
	Network      Network   `json:"network"`
}

type Memory struct {
	TotalBytes uint64  `json:"totalBytes"`
	UsedBytes  uint64  `json:"usedBytes"`
	Percent    float64 `json:"percent"`
}

type Disk struct {
	Mount      string  `json:"mount"`
	Filesystem string  `json:"filesystem"`
	TotalBytes uint64  `json:"totalBytes"`
	UsedBytes  uint64  `json:"usedBytes"`
	Percent    float64 `json:"percent"`
}

type Network struct {
	ReceivedBytes uint64 `json:"receivedBytes"`
	SentBytes     uint64 `json:"sentBytes"`
}

func Collect() (Snapshot, error) {
	hostname, err := os.Hostname()
	if err != nil {
		return Snapshot{}, err
	}
	cpu, err := cpuPercent()
	if err != nil {
		return Snapshot{}, err
	}
	memory, err := readMemory()
	if err != nil {
		return Snapshot{}, err
	}
	up, err := readUptime()
	if err != nil {
		return Snapshot{}, err
	}
	disks, err := readDisks()
	if err != nil {
		return Snapshot{}, err
	}
	network, err := readNetwork()
	if err != nil {
		return Snapshot{}, err
	}
	return Snapshot{
		Hostname: hostname, OS: runtime.GOOS, Architecture: runtime.GOARCH,
		CollectedAt: time.Now().UTC(), Uptime: up, CPUPercent: cpu,
		Memory: memory, Disks: disks, Network: network,
	}, nil
}

func cpuPercent() (float64, error) {
	first, err := cpuCounters()
	if err != nil {
		return 0, err
	}
	time.Sleep(200 * time.Millisecond)
	second, err := cpuCounters()
	if err != nil {
		return 0, err
	}
	totalDelta := second.total - first.total
	idleDelta := second.idle - first.idle
	if totalDelta == 0 || idleDelta > totalDelta {
		return 0, errors.New("invalid CPU counters")
	}
	return roundPercent(float64(totalDelta-idleDelta) * 100 / float64(totalDelta)), nil
}

type counters struct{ total, idle uint64 }

func cpuCounters() (counters, error) {
	file, err := os.Open("/proc/stat")
	if err != nil {
		return counters{}, err
	}
	defer file.Close()
	scanner := bufio.NewScanner(file)
	if !scanner.Scan() {
		return counters{}, errors.New("missing aggregate CPU line")
	}
	fields := strings.Fields(scanner.Text())
	if len(fields) < 5 || fields[0] != "cpu" {
		return counters{}, errors.New("invalid aggregate CPU line")
	}
	var result counters
	for i, field := range fields[1:] {
		value, parseErr := strconv.ParseUint(field, 10, 64)
		if parseErr != nil {
			return counters{}, parseErr
		}
		result.total += value
		if i == 3 || i == 4 { // idle and iowait
			result.idle += value
		}
	}
	return result, scanner.Err()
}

func readMemory() (Memory, error) {
	file, err := os.Open("/proc/meminfo")
	if err != nil {
		return Memory{}, err
	}
	defer file.Close()
	values := make(map[string]uint64)
	scanner := bufio.NewScanner(file)
	for scanner.Scan() {
		fields := strings.Fields(scanner.Text())
		if len(fields) >= 2 {
			value, parseErr := strconv.ParseUint(fields[1], 10, 64)
			if parseErr == nil {
				values[strings.TrimSuffix(fields[0], ":")] = value * 1024
			}
		}
	}
	if err := scanner.Err(); err != nil {
		return Memory{}, err
	}
	total, hasTotal := values["MemTotal"]
	available, hasAvailable := values["MemAvailable"]
	if !hasTotal || !hasAvailable || total == 0 {
		return Memory{}, errors.New("missing memory fields in /proc/meminfo")
	}
	used := total - min(total, available)
	return Memory{TotalBytes: total, UsedBytes: used, Percent: roundPercent(float64(used) * 100 / float64(total))}, nil
}

func readUptime() (int64, error) {
	data, err := os.ReadFile("/proc/uptime")
	if err != nil {
		return 0, err
	}
	fields := strings.Fields(string(data))
	if len(fields) == 0 {
		return 0, errors.New("invalid /proc/uptime")
	}
	seconds, err := strconv.ParseFloat(fields[0], 64)
	return int64(seconds), err
}

func readDisks() ([]Disk, error) {
	file, err := os.Open("/proc/mounts")
	if err != nil {
		return nil, err
	}
	defer file.Close()
	skipped := map[string]bool{"proc": true, "sysfs": true, "devtmpfs": true, "devpts": true, "tmpfs": true, "cgroup": true, "cgroup2": true, "overlay": true, "squashfs": true, "tracefs": true, "securityfs": true, "pstore": true, "debugfs": true, "mqueue": true, "fusectl": true, "configfs": true, "autofs": true}
	seen := map[string]bool{}
	var disks []Disk
	scanner := bufio.NewScanner(file)
	for scanner.Scan() {
		fields := strings.Fields(scanner.Text())
		if len(fields) < 3 || skipped[fields[2]] || seen[fields[1]] {
			continue
		}
		mount := unescapeMount(fields[1])
		info, statErr := os.Stat(mount)
		if statErr != nil || !info.IsDir() {
			continue
		}
		var stat syscall.Statfs_t
		if syscall.Statfs(mount, &stat) != nil || stat.Blocks == 0 {
			continue
		}
		fsid := fmt.Sprintf("%v", stat.Fsid)
		if fsid == "{0 0}" {
			fsid = fmt.Sprintf("%s:%d:%d:%d", fields[2], stat.Blocks, stat.Bfree, stat.Bavail)
		}
		if seen[fsid] {
			continue
		}
		total := stat.Blocks * uint64(stat.Bsize)
		free := stat.Bavail * uint64(stat.Bsize)
		used := total - min(total, free)
		seen[fsid] = true
		disks = append(disks, Disk{Mount: mount, Filesystem: fields[2], TotalBytes: total, UsedBytes: used, Percent: roundPercent(float64(used) * 100 / float64(total))})
	}
	if err := scanner.Err(); err != nil {
		return nil, err
	}
	if len(disks) == 0 {
		return nil, fmt.Errorf("no readable filesystems found")
	}
	sort.Slice(disks, func(i, j int) bool {
		if disks[i].Mount == "/" {
			return true
		}
		if disks[j].Mount == "/" {
			return false
		}
		if len(disks[i].Mount) != len(disks[j].Mount) {
			return len(disks[i].Mount) < len(disks[j].Mount)
		}
		return disks[i].Mount < disks[j].Mount
	})
	return disks, nil
}

func readNetwork() (Network, error) {
	file, err := os.Open("/proc/net/dev")
	if err != nil {
		return Network{}, err
	}
	defer file.Close()
	var result Network
	scanner := bufio.NewScanner(file)
	for scanner.Scan() {
		line := scanner.Text()
		if !strings.Contains(line, ":") {
			continue
		}
		parts := strings.SplitN(line, ":", 2)
		if strings.TrimSpace(parts[0]) == "lo" {
			continue
		}
		fields := strings.Fields(parts[1])
		if len(fields) < 9 {
			continue
		}
		rx, rxErr := strconv.ParseUint(fields[0], 10, 64)
		tx, txErr := strconv.ParseUint(fields[8], 10, 64)
		if rxErr != nil || txErr != nil {
			continue
		}
		result.ReceivedBytes += rx
		result.SentBytes += tx
	}
	return result, scanner.Err()
}

func unescapeMount(path string) string {
	replacer := strings.NewReplacer("\\040", " ", "\\011", "\t", "\\134", "\\")
	return filepath.Clean(replacer.Replace(path))
}

func roundPercent(value float64) float64 {
	return float64(int(value*10+0.5)) / 10
}
