# PocketNode

**Your phone. Your files. Your private cloud.**  
PocketNode by SimGamelabs is a planned Android-hosted personal cloud: choose a folder on your phone, run a lightweight file server, and access it through a protected web interface from another device.

> **Project status: planning / foundation.** The app, HTTPS tunnel, and APK are not implemented or verified yet. Do not use this repository as a running server.

## Product goals

- Android phone stores the original files in a user-selected folder.
- Browser-based file manager with sign-in, upload, download, search, and previews.
- Global access through a managed HTTPS tunnel.
- Start/stop controls, copy-link action, session revocation, and connection status.
- Lightweight, accessible **light theme** with restrained blue/cyan accents.
- No public sign-up and no separate cloud file-storage account.

## Planned architecture

1. **Android host app** — native Kotlin UI, persistent folder permission via Android Storage Access Framework, and a foreground service while hosting.
2. **Local file server** — serves the web UI and a narrowly scoped file API. All operations are confined to the chosen folder.
3. **Web client** — responsive HTML/CSS/JavaScript interface served by the phone.
4. **Security layer** — owner-managed login, password hashing, short-lived sessions, CSRF protection, rate limiting, safe path handling, and redacted logs.
5. **Managed tunnel adapter** — provider integration selected only after confirming Android compatibility, authentication requirements, and reliable stop/revoke behavior.

See [Architecture](docs/ARCHITECTURE.md), [Security](docs/SECURITY.md), and [Roadmap](docs/ROADMAP.md).

## Important limitations

- The phone must be powered on, connected to the internet, and allowed to keep the service and tunnel running.
- A managed tunnel may require a provider account, domain, or credentials.
- HTTPS protects data in transit; it does not replace login or authorization.
- Never expose the whole phone filesystem or place tunnel credentials in the web assets or repository.

## Development status

The repository currently contains project documentation only. Implementation, builds, security tests, device tests, and releases must be recorded only after they have actually been completed and verified.

## License

License not selected yet. Do not assume this project is licensed for redistribution until a license is added.
