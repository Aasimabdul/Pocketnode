# PocketNode 0.3.0 — Release candidate

## Highlights
- Start and stop a local file server from the Android dashboard.
- Select one Android folder through the Storage Access Framework.
- Configure a username and password; only a salted PBKDF2-HMAC-SHA256 verifier is stored.
- Access a same-origin browser file manager over the same trusted Wi-Fi network.
- Browse folders, create folders, rename and delete items, upload files in chunks, and download files using browser streaming.
- Keep hosting alive with a foreground-service notification.
- Add a CI workflow that builds a debug APK and publishes it when a version tag is pushed.

## Important limitations
- Local Wi-Fi only. No outbound HTTPS tunnel is included.
- Do not expose port 8080 to the public internet or configure router port forwarding.
- HTTP transport means cookies are not marked Secure. Use only on a trusted network.
- Byte-range downloads/resume and universal Storage Access Framework provider compatibility are not claimed.
- This candidate still requires a successful CI build and real-device/browser testing before it should be called a stable release.
