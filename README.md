# PocketNode

**Your phone. Your files. Your private cloud.**

PocketNode by **SimGamelabs** is an Android-hosted personal-cloud project in development. The goal is to select a folder on your phone, host it locally, and access its files through a private, authenticated web interface from another device.

![PocketNode website UI preview](docs/screenshots/pocketnode-website-preview.svg)

> **Current status: early UI preview / foundation.** The Android dashboard scaffold and responsive website prototype are in the development branch. The screenshot above is an illustrative UI preview with sample data, not a live server capture. PocketNode is not yet a working or secure file-hosting service.

## Current preview

- Android dashboard scaffold with folder picker, connection information and credentials dialog.
- Responsive website concept for phone, tablet and desktop.
- Personalised welcome dashboard and sample file/folder cards.
- Search, sorting, grid/list layout, favourites and multi-select.
- Demo actions for creating folders, renaming, moving and deleting sample entries.
- Four website themes: **Midnight**, **Deep Ocean**, **Soft Paper** and **Graphite**. The selected theme is remembered in that browser.
- Custom PocketNode SVG favicon / logo.
- GitHub Actions workflow configured to build a debug APK and attach it to a GitHub Release when a version tag is pushed.

## Important limitations

This is a UI preview, **not a production release**:

- Website sign-in accepts any non-empty username/password; it does not authenticate a real account.
- The web file list and file actions are demo state. They are not connected to the Android-selected folder, and browser-picked files are not uploaded to the phone.
- The Android Start control does not start a real file server.
- Real authentication/session security, server-side file APIs, persistent server lifecycle, and a secure remote HTTPS tunnel are not implemented.
- The Android build and device/browser tests have not yet been verified for this change. Do not treat the workflow configuration as proof of a successful build.
- A `v0.2.0` tag or published release is not created by this branch alone. The PR must be merged and the release workflow must succeed.

**Do not expose the prototype to the public internet or use it to store sensitive files.**

## Planned architecture

1. **Android host app** — Kotlin UI, persistent access to one user-selected folder, and a foreground service while hosting.
2. **Local file server** — serves the web client and a narrowly scoped file API; operations stay inside the selected folder.
3. **Web client** — responsive browser file manager for desktop and mobile.
4. **Security layer** — password hashing, short-lived sessions, rate limiting, safe path handling, and appropriate CSRF/origin protection.
5. **Remote access** — a managed HTTPS tunnel selected after validating Android compatibility, authentication and revocation behavior.

See [Architecture](docs/ARCHITECTURE.md), [Security](docs/SECURITY.md), [Roadmap](docs/ROADMAP.md), and [Website UI preview](website/README.md).

## Preview locally

Open `website/index.html` in a modern browser. It is a standalone HTML/CSS/JavaScript prototype and does not require a build tool. The UI uses sample data only.

## Contributing / next steps

The next major milestones are real Android-hosted server startup, API-backed file operations limited to the selected folder, server-side authentication, large-file streaming, and secure remote access. Builds and security/device tests should be recorded only after they have actually run and passed.

## License

A license has not been selected yet. Do not assume redistribution rights until a license is added.
