# PocketNode 0.3.0 release candidate status

## Scope
This candidate targets a **trusted local Wi-Fi network only**. It does not claim global HTTPS access.

## Implemented in this branch
- Android foreground hosting service with a persistent notification and Start/Stop controls.
- Persisted Storage Access Framework folder selection and salted password verifier.
- Same-origin website served by the phone, real login/session checks, and API-backed folder listing, folder creation, rename, delete, download, and chunked upload.
- Selected-folder document-ID boundary checks; cross-origin API headers are not enabled.
- Upload declared-size checks and no longer advertises unsupported HTTP byte ranges.
- CI workflow to build a debug APK; a pushed v* tag publishes that APK as a GitHub Release.

## Release gates still required
- GitHub Actions build must pass; this connector cannot execute the Android build locally.
- Install the APK on a real Android device and test start/stop, app backgrounding, Wi-Fi changes, browser login, folder boundary, upload/download, and storage providers.
- The session cookie is not Secure because this local-only service is plain HTTP. Use only on a trusted Wi-Fi network; do not port-forward port 8080.
- No outbound HTTPS tunnel is included. Do not label this candidate global-access ready.
- SAF providers differ in support for move/rename and large files. Validate the target device and provider before claiming universal support.
