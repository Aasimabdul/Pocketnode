# PocketNode secure cloud implementation status

This branch adds a native Android API backend foundation:
- PBKDF2-HMAC-SHA256 password hashes with random salts (210,000 iterations).
- In-memory sessions, HttpOnly/SameSite cookie, 30-minute rolling expiry, logout, and five-failure/five-minute IP throttling.
- Storage Access Framework file listing, folder creation, rename, move and delete.
- Streaming file reads and chunk-staged uploads with a declared 8 GiB ceiling.

## Important status

This is not production-ready and must not be exposed to the public internet. The backend is not yet wired to the Android server controls and credential setup UI, and browser API calls still need to replace demo-only website actions. Instrumentation and integration tests are required.

The remote-access tunnel is not implemented in this branch. Until an authenticated encrypted outbound tunnel is integrated and verified, keep port 8080 on a trusted LAN only. Do not configure router port forwarding.

Large-file transfer currently uses a temporary file and chunk staging. Browser-side resumable upload, reliable Content-Range download handling, range validation and cancellation UX still need end-to-end implementation and testing.

## API outline

- POST /api/login; POST /api/logout; GET /api/me
- GET /api/files?parent=documentId
- POST /api/folders; POST /api/rename; POST /api/move; POST /api/delete
- GET /api/download?id=documentId
- POST /api/upload/start; PUT /api/upload/chunk; POST /api/upload/finish; POST /api/upload/cancel

Document IDs are Storage Access Framework provider IDs, not filesystem paths. Move support varies by storage provider.
