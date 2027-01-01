# PocketNode

**Your phone. Your files. Your private cloud.**

PocketNode by **SimGamelabs** hosts a folder selected by you on an Android phone and serves a browser file manager.

## Current development: 0.4.0 public HTTPS integration candidate

This candidate adds custom HTTPS-origin validation and setup guidance for a named Cloudflare Tunnel. The repository change does **not** create your domain, provision a Cloudflare tunnel, or make a public URL live.

The documented deployment uses an **always-on gateway PC on the same trusted LAN as the phone**. It can publish the phone's private LAN service without router port-forwarding. If the phone leaves that network, the gateway cannot reach it unless another private route exists.

### Included
- Android folder picker using Storage Access Framework with persisted access.
- Username/password setup stored on-device as a salted PBKDF2-HMAC-SHA256 verifier.
- Foreground hosting service with persistent notification and Start/Stop controls.
- Phone-hosted responsive website with login, folder browsing, create folder, rename, delete, upload, and streaming download.
- Session cookies, session expiry, failed-login throttling, and API authentication.
- File operations constrained to document IDs within the selected folder.
- Optional exact HTTPS origin setting, public hostname allowlisting, same-origin validation, and Secure session cookies for public-host requests.
- Cloudflare Tunnel custom-domain setup and tunnel-token secret-handling guide.

## Local Wi-Fi use

1. Install the APK from a GitHub Actions artifact.
2. Open PocketNode and select the folder you want to share.
3. Set a unique username and a strong password of at least 12 characters.
4. Connect the phone and the browser device to the same trusted Wi-Fi network.
5. Tap **Start hosting** and open the displayed HTTP phone-IP address on port 8080.
6. Sign in with the credentials you set. Use **Stop hosting** when finished.

## Custom HTTPS domain

Follow [the Cloudflare Tunnel setup guide](deploy/cloudflare-tunnel/README.md). You need a domain/DNS you control through Cloudflare and an always-on gateway PC on the same trusted LAN as the phone. Set the exact origin in the app's **Public HTTPS domain** field while hosting is stopped, and configure the same hostname in the tunnel's public-hostname route.

Do not port-forward port 8080. Keep tunnel tokens on the gateway PC only. The domain setting alone does not prove the tunnel is online.

## Security and limitations

- HTTPS terminates at Cloudflare; the connector-to-phone hop is HTTP on the trusted local network. This is not end-to-end encryption.
- The gateway-PC setup cannot reach the phone when it leaves that LAN unless the gateway has another private route to the phone.
- Anyone with valid PocketNode credentials can access the selected folder while hosting is running.
- Android Storage Access Framework behavior varies by provider; rename/move and large-file support must be tested.
- Large uploads are capped at 8 GiB by the API; actual limits depend on free phone storage and the selected provider.
- Download streaming is supported; byte-range seeking/resume is not implemented.
- This is a release candidate until CI, real-device checks, and external-network tests pass.

## Build

The workflow uses JDK 17, Gradle 8.9, Android SDK platform 35, and runs:

```sh
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

The generated debug APK is at `app/build/outputs/apk/debug/app-debug.apk`.

## Project status

See [the public HTTPS integration status](docs/SECURE_CLOUD_STATUS.md), [security requirements](docs/SECURITY.md), [architecture](docs/ARCHITECTURE.md), and [roadmap](docs/ROADMAP.md).

## License

No license has been selected yet. Do not assume redistribution rights until a license is added.
