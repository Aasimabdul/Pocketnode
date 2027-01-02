# PocketNode

**Your phone. Your files. Your private cloud.**

PocketNode by **SimGamelabs** turns an Android phone into a personal cloud file server with a browser workspace, on your Wi-Fi or from anywhere through your own VPS at `https://<VPS IP>`. No domain, Cloudflare, Tailscale or router port forwarding.

## PocketNode Global (0.5.0)

- Browse, upload, download, preview and stream (with seeking), create, rename, move and delete.
- Your phone dials out to a small gateway on your VPS over pinned TLS, so it works behind CGNAT and on mobile data.
- Device pairing, separate website login, CSRF protection, rate limiting, session revocation and an activity log.
- Connection, transfer and storage status in the dashboard.

## Quick start

1. On an Ubuntu 24.04+ VPS: `sudo ./deployment/install.sh YOUR-VPS-IP you@example.com`. It prints a pairing code.
2. In the app: choose a folder, set the website login, paste the code under **Global access**, tap **Start hosting**.
3. Open `https://YOUR-VPS-IP`.

Full guide, API, security model and test coverage: [docs/GLOBAL.md](docs/GLOBAL.md).

## Security and limitations

- Do not port-forward port 8080.
- TLS ends on your VPS, so this is not end-to-end encrypted.
- Local Wi-Fi mode is plain HTTP; use it only on a trusted network.
- Uploads are capped at 8 GiB and need free phone storage.

## Build & Test

Requires JDK 17+, Gradle 8.9, Android SDK Platform 35, and Build Tools 35.0.0:

```sh
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

Optional signed release builds use `POCKETNODE_KEYSTORE_PATH`, `POCKETNODE_KEYSTORE_PASSWORD`, `POCKETNODE_KEY_ALIAS`, and `POCKETNODE_KEY_PASSWORD` environment variables (or GitHub Actions secrets).

## Documentation

- [PocketNode Global: install, API, security](docs/GLOBAL.md)
- [Release notes v0.4.0](docs/RELEASE_NOTES_v0.4.0.md)
- [Release status](docs/SECURE_CLOUD_STATUS.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Security requirements](docs/SECURITY.md)
- [Roadmap](docs/ROADMAP.md)

## License

No license has been selected yet. Do not assume redistribution rights until a license is added.
