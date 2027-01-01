# PocketNode v0.4.0 release status

## Included in v0.4.0

- Full responsive browser workspace served by the phone (`app/src/main/assets/index.html`) with 4 themes, category filters, grid/list toggle, search (`Ctrl+K`), sorting, breadcrumbs, phone storage stats, drag-and-drop chunked upload with progress/cancel, move-to-folder, bulk actions, and safe inline media/text/PDF preview.
- Optional exact HTTPS public-origin setting persisted in Android (`TunnelSettings.kt`).
- Strict Host/Origin/`Sec-Fetch-Site` validation, `Secure; HttpOnly; SameSite=Strict` cookies on the configured public HTTPS hostname, cookie clearing on logout, and session revocation endpoint (`/api/sessions/revoke`).
- Safe RFC 5987 `Content-Disposition` filenames, single-range HTTP `206` streaming for video/audio seeking, and bounded per-`(ip, username)` + per-`ip` login rate limiting.
- Pre-upload disk space check, destination folder verification, and stale temp-file cleanup.
- Companion Cloudflare Tunnel kit (`deploy/cloudflare-tunnel/`) with Docker Compose, `.env.example`, `config.yml.example`, `start-tunnel.sh`, and `start-tunnel.ps1`.
- Android adaptive launcher icon, setup checkmarks, Copy link / Open web buttons, Android 13+ notification permission flow, and foreground notification **Stop hosting** action.
- JUnit tests for `TunnelSettings` and `HttpSecurity`, plus optional release keystore signing and `SHA256SUMS.txt` in CI.

## Security model and limitations

- The app does not create a Cloudflare account, buy a domain, or embed `cloudflared` inside Android. Use the deployment kit in `deploy/cloudflare-tunnel/` to connect a custom domain (recommended), a quick test tunnel, or Termux.
- HTTPS terminates at Cloudflare's edge. The connector-to-phone leg is plain HTTP on your trusted local network (or loopback if run via Termux on the same phone). This is not end-to-end encryption.
- Do not port-forward port `8080`.
- Real-device verification across Storage Access Framework providers and external networks is recommended before calling a build production-stable.
