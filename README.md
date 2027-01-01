# PocketNode

**Your phone. Your files. Your private cloud.**

PocketNode by **SimGamelabs** hosts a folder selected by you on an Android phone and exposes a browser file manager to other devices on the same trusted Wi-Fi network.

## Current release candidate: 0.3.0

This is a **local-network release candidate**, not a global internet cloud service. The outbound HTTPS tunnel is not implemented yet.

### Included in this candidate
- Android folder picker using Storage Access Framework with persisted access.
- Username/password setup stored on-device as a salted PBKDF2-HMAC-SHA256 verifier.
- Foreground hosting service with persistent notification and Start/Stop controls.
- Phone-hosted responsive website with login, folder browsing, create folder, rename, delete, upload, and streaming download.
- Session cookies, session expiry, failed-login throttling, and API authentication.
- File operations constrained to document IDs within the selected folder.
- GitHub Actions build workflow for a debug APK and tag-triggered GitHub Release.

## How to try it

1. Install the APK from the GitHub Actions artifact or a published release.
2. Open PocketNode and select the folder you want to share.
3. Set a unique username and a strong password of at least 12 characters.
4. Connect the phone and the other device to the same trusted Wi-Fi network.
5. Tap **Start hosting**. Open the displayed HTTP phone-IP address on port 8080 in the other device's browser.
6. Sign in with the credentials you set. Use **Stop hosting** when finished.

The server only runs while hosting is enabled. Android displays an ongoing notification while the service is active.

## Security and limitations

- **Do not port-forward port 8080 or expose the HTTP link to the public internet.** This build has no outbound HTTPS tunnel and the session cookie is not marked Secure because transport is plain HTTP.
- Use only on a trusted Wi-Fi network. Anyone who can reach the service and knows the password can access the selected folder while hosting is running.
- The app uses Android's Storage Access Framework. Rename/move behavior and file support vary by storage provider.
- Large uploads use chunked transfer and are capped at 8 GiB by the API; actual limits depend on free phone storage and the selected provider.
- Download uses browser streaming. Byte-range seeking/resume is not implemented.
- This branch is a release candidate until the Android build passes and the app is installed and tested on a real device.

## Build

The workflow uses JDK 17, Gradle 8.9, Android SDK platform 35, and runs:

```sh
gradle --no-daemon :app:assembleDebug
```

The generated debug APK is at app/build/outputs/apk/debug/app-debug.apk.

## Project status

See [the release-candidate status](docs/SECURE_CLOUD_STATUS.md), [security requirements](docs/SECURITY.md), [architecture](docs/ARCHITECTURE.md), and [roadmap](docs/ROADMAP.md).

## License

No license has been selected yet. Do not assume redistribution rights until a license is added.
