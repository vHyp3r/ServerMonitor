# Server Monitor Agent API v1

The Linux agent serves these authenticated endpoints:

- `GET /api/v1/health` — agent status and version.
- `GET /api/v1/metrics` — one current host snapshot.

Send the configured token as `Authorization: Bearer <token>`. Missing or incorrect tokens receive HTTP 401. Responses are JSON and carry `Cache-Control: no-store`.

## Metrics response

```json
{
  "hostname": "homeserver",
  "os": "linux",
  "architecture": "amd64",
  "collectedAt": "2026-12-01T12:00:00Z",
  "uptimeSeconds": 86400,
  "cpuPercent": 7.2,
  "memory": {
    "totalBytes": 16777216000,
    "usedBytes": 8388608000,
    "percent": 50.0
  },
  "disks": [
    {
      "mount": "/",
      "filesystem": "ext4",
      "totalBytes": 1000000000000,
      "usedBytes": 400000000000,
      "percent": 40.0
    }
  ],
  "network": {
    "receivedBytes": 123456789,
    "sentBytes": 987654321
  }
}
```

CPU percentage is sampled over a 200 ms interval when metrics are requested. Memory uses Linux `MemAvailable`; disk usage is reported for readable mounted filesystems, excluding common virtual filesystems; network byte counts are cumulative across non-loopback interfaces. Metrics are host-level and do not yet include platform-specific data from Proxmox, TrueNAS, CasaOS, or ZimaOS.
