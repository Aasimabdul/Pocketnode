# PocketNode v0.4.0 — Global Web Cloud Release

## What's New

### Full Browser Cloud Workspace
- Upgraded the live phone-hosted web app (`app/src/main/assets/index.html`) from a basic prototype to a full responsive cloud workspace with **4 themes** (Midnight, Deep Ocean, Soft Paper, Graphite).
- Added sidebar category filters (All files, Folders, Images, Videos, Audio, Documents, Archives), Grid/List toggle, live search (`Ctrl+K`), sorting, breadcrumbs, and phone storage stats via `/api/info`.
- Added **drag-and-drop multi-file uploads** with real progress bar, transfer size readout, and **Cancel** support.
- Added safe inline **Preview modal** for images, video (with HTTP `206` byte-range seeking), audio, PDF, and plain text/Markdown/JSON/CSV files.
- Added **Move to folder** modal, bulk selection actions, and **Sign out all devices** (`/api/sessions/revoke`).

### Global HTTPS Access & Tunnel Kit
- Exact custom HTTPS origin validation (`TunnelSettings.kt` + `HttpSecurity.kt`) with `Secure; HttpOnly; SameSite=Strict` cookies on the configured public hostname.
- Complete deployment kit in `deploy/cloudflare-tunnel/`:
  - `docker-compose.yml` and `.env.example`
  - `config.yml.example`
  - `start-tunnel.sh` (Linux/macOS/Termux) & `start-tunnel.ps1` (Windows) supporting both permanent named tunnels and instant `trycloudflare.com` quick test tunnels.

### Server & Security Hardening
- Safe RFC 5987 `Content-Disposition` filenames on downloads and inline previews.
- Cookie clearing (`Max-Age=0`) on `/api/logout` and `/api/sessions/revoke`.
- `Sec-Fetch-Site: cross-site` rejection on state-changing requests and `Referrer-Policy: no-referrer`.
- Bounded per-`(ip, username)` + per-`ip` login rate limiting.
- Pre-upload disk space check, destination folder validation, and stale temp file cleanup.
- Strict MIME allowlist for `/api/preview` (blocks HTML, SVG, XML, JS inline execution).
- Full JUnit test suite covering HTTPS origin normalization, Host/Origin validation, filename safety, Content-Disposition, safe preview MIME types, and HTTP byte-range parsing.

### Android App Polish
- Adaptive PocketNode launcher icon matching repo branding.
- Persistent foreground notification with a **Stop hosting** action button and dynamic LAN/HTTPS status text.
- Android 13+ `POST_NOTIFICATIONS` permission request on start.
- **Copy link**, **Open web**, and **Clear domain** controls plus setup completion checkmarks.
- Cleaned up duplicate broken CI workflow and enabled optional signed release builds in GitHub Actions.

## Notes & Limitations
- HTTPS terminates at Cloudflare's edge; the connector-to-phone leg is plain HTTP on your trusted LAN (not end-to-end encrypted).
- **Do not port-forward port 8080.** Always use a Cloudflare Tunnel or trusted VPN for internet access.
- If no release signing keystore secrets are configured in GitHub Actions, the attached APK is built with the debug key so it can be installed directly for testing.
