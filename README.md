# PocketNode

**Your phone. Your files. Your private cloud.**

PocketNode by **SimGamelabs** turns an Android phone into a personal cloud file server with a full browser workspace accessible over trusted Wi-Fi or globally over the internet via a **Cloudflare Tunnel** HTTPS domain.

## Current Release: v0.4.0

### Highlights
- **Full responsive web workspace served by your phone:** Midnight, Deep Ocean, Soft Paper, and Graphite themes; sidebar filtering (All, Folders, Images, Videos, Audio, Documents, Archives); Grid/List toggle; search (`Ctrl+K`) and sorting; breadcrumbs.
- **Real file management:** create folders, rename, move between folders, delete with confirmation, bulk actions, drag-and-drop multi-file chunked uploads (up to 8 GiB) with live progress bar and cancel.
- **Safe in-browser preview & streaming:** preview images, plain text/markdown/JSON/CSV, PDFs, audio, and video with HTTP `206` byte-range seeking — while strictly blocking HTML/SVG/JS inline execution.
- **Global HTTPS access ready:** save your exact `https://` custom domain (or `trycloudflare.com` quick tunnel URL) in the Android app. Requests through that hostname are strictly validated by Host/Origin checks and receive `Secure; HttpOnly; SameSite=Strict` session cookies.
- **One-command tunnel launcher kit:** `deploy/cloudflare-tunnel/` includes `docker-compose.yml`, `.env.example`, `config.yml.example`, `start-tunnel.sh`, and `start-tunnel.ps1`.
- **Hardened security:** salted PBKDF2-HMAC-SHA256 password verifier (210,000 iterations), CSRF/Origin/`Sec-Fetch-Site` enforcement, bounded login rate limiting, cookie clearing on logout, and **Sign out all devices** (`/api/sessions/revoke`).
- **Polished Android app:** adaptive launcher icon, setup checklist, **Copy link** & **Open web** buttons, Android 13+ notification permission flow, and a persistent foreground notification with a **Stop hosting** action.

## Quick Start

1. Download and install the APK from [GitHub Releases](https://github.com/Aasimabdul/Pocketnode/releases).
2. Open PocketNode on your Android phone:
   - Tap **Choose** to select the folder to share (via Storage Access Framework).
   - Tap **Set up** to create a username and strong 12+ character password.
   - *(Optional for global internet access)* Enter your HTTPS tunnel domain under **Global HTTPS Access** and tap **Save domain**.
3. Tap **Start hosting**.
4. Open the displayed link in any browser (same Wi-Fi `http://PHONE_IP:8080`, or your HTTPS tunnel domain from anywhere in the world) and sign in.

For step-by-step global internet setup (custom domain, quick test tunnel, Docker Compose, or Termux), see [deploy/cloudflare-tunnel/README.md](deploy/cloudflare-tunnel/README.md).

## Security & Limitations

- **Do not port-forward port 8080** on your router. Use Cloudflare Tunnel (or a trusted VPN) for global internet access.
- HTTPS terminates at Cloudflare's edge; the connector-to-phone leg is plain HTTP on your local network (not end-to-end encrypted).
- When running in local Wi-Fi HTTP mode (no HTTPS domain), session cookies are not marked `Secure` — use only on a trusted network.
- Moving files depends on your Android Storage Access Framework provider.
- Uploads are capped at 8 GiB and require sufficient free phone storage.

## Build & Test

Requires JDK 17+, Gradle 8.9, Android SDK Platform 35, and Build Tools 35.0.0:

```sh
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

Optional signed release builds use `POCKETNODE_KEYSTORE_PATH`, `POCKETNODE_KEYSTORE_PASSWORD`, `POCKETNODE_KEY_ALIAS`, and `POCKETNODE_KEY_PASSWORD` environment variables (or GitHub Actions secrets).

## Documentation

- [Global HTTPS setup (Cloudflare Tunnel)](deploy/cloudflare-tunnel/README.md)
- [Release notes v0.4.0](docs/RELEASE_NOTES_v0.4.0.md)
- [Release status](docs/SECURE_CLOUD_STATUS.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Security requirements](docs/SECURITY.md)
- [Roadmap](docs/ROADMAP.md)

## License

No license has been selected yet. Do not assume redistribution rights until a license is added.
