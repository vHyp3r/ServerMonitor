# ServerMonitor

Server monitoring for home servers, with Android and terminal clients.

## Android app

The initial Android app targets Android 8.0 (API 26) and newer, including LineageOS devices. It is a native Kotlin and Jetpack Compose app. Add a server using its LAN address and agent token; the app then polls live CPU, memory, disk, and uptime metrics every five seconds.

Open this repository in Android Studio and run the `app` configuration on an Android device or emulator.

## Linux monitoring agent

The first agent supports Linux hosts and exposes a small, versioned HTTP API. It uses only the Go standard library.

```sh
go build -o servermonitor-agent ./cmd/agent
export SERVERMONITOR_TOKEN="$(openssl rand -hex 32)"
export SERVERMONITOR_LISTEN="0.0.0.0:8765"
./servermonitor-agent
```

Find the host's LAN IP address and enter `IP:8765` plus the same token in the Android app. The agent binds to `127.0.0.1:8765` if `SERVERMONITOR_LISTEN` is not set. The initial API uses HTTP, so keep it on a trusted home network and do not forward port 8765 from the internet.

See [docs/api-v1.md](docs/api-v1.md) for the endpoint and response format.
