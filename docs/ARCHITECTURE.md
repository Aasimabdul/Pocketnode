# PocketNode architecture

## Request flow

Browser on another device -> managed HTTPS tunnel -> PocketNode local server -> authenticated file API -> selected Android folder.

The tunnel is a transport/routing component, not an authentication system. The local server must independently authenticate and authorize every request.

## Android components

- **MainActivity:** status dashboard, folder picker, global access controls, security settings.
- **FolderAccessRepository:** owns the persisted Storage Access Framework tree URI and checks permission before operations.
- **HostService:** foreground service while the user explicitly runs the server; shows persistent notification and a Stop action.
- **LocalHttpServer:** serves static web assets and API routes on loopback only. The tunnel connector is the only intended remote path.
- **AuthManager:** password verifier, session issuance/revocation, rate limiting.
- **TunnelController:** provider-neutral interface for start, status, URL retrieval, stop and error reporting. Provider implementation remains undecided until compatibility testing.
- **Diagnostics:** minimal operational events with secrets and file contents redacted.

## File API boundaries

Initial routes (exact routing library is a later implementation decision):
- GET /api/session — current authenticated session state.
- POST /api/login and POST /api/logout.
- GET /api/files — list one directory within the selected tree.
- GET /api/files/content — stream an authorized file.
- PUT /api/files/upload — bounded streaming upload into an authorized directory.
- POST /api/files/rename and POST /api/files/mkdir.
- DELETE /api/files — delete one authorized item after explicit UI confirmation.

Use opaque item identifiers or validated tree-relative paths rather than accepting arbitrary filesystem paths. Resolve every item against the persisted selected tree. Reject traversal, malformed encodings, symlink escapes where applicable, and operations outside the tree. Enforce request-size limits and stream large files rather than buffering them fully in memory.

## Android storage

Use the system folder picker and persist URI permission when granted. Do not request broad storage access unless a verified requirement cannot be met with the Storage Access Framework. Show a clear recovery path if the user revokes permission or the folder disappears.

## Tunnel integration gate

Before choosing a provider, prove all of the following on a real Android device:
1. The client can run on the supported Android version and CPU architecture.
2. The provider supports the required public HTTPS routing model.
3. Credentials can be provisioned and stored safely.
4. Stop reliably withdraws public access and closes active sessions.
5. Reconnect and phone-sleep behavior are understood.
6. Domain/account requirements and any costs are documented.

Do not claim global access works until tested from a separate network using the actual HTTPS URL.
