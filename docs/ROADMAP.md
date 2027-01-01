# PocketNode roadmap

## Phase 0 — Foundation
- [x] Create project repository.
- [x] Record product scope, architecture, security requirements, and implementation gates.
- [ ] Choose Android minimum/target SDK and server library.
- [ ] Add license after owner selects one.

## Phase 1 — Local Android MVP
- [ ] Kotlin Android project and light-theme dashboard.
- [ ] Pick a folder through Android Storage Access Framework.
- [ ] Persist and recover folder permission.
- [ ] Start/stop a local server with foreground notification.
- [ ] Serve a basic web file browser on the local network.
- [ ] Restrict all operations to the selected folder.

## Phase 2 — File management and authentication
- [ ] Login and owner password setup.
- [ ] Session expiry/revocation, rate limiting and CSRF protections.
- [ ] Upload/download streaming, directory navigation, search and sorting.
- [ ] Rename, create folder and confirmed delete.
- [ ] Security tests for traversal and authorization bypass.

## Phase 3 — Global HTTPS access
- [ ] Evaluate managed tunnel providers for Android compatibility and requirements.
- [ ] Implement provider adapter and safe credential provisioning.
- [ ] Show HTTPS URL and copy/revoke controls.
- [ ] Test stop/revoke, reconnect, sleep and background restrictions from a separate network.

## Phase 4 — Release readiness
- [ ] Build reproducibly and verify APK install on a real device.
- [ ] Measure memory, battery use, large-file transfers and video streaming.
- [ ] Complete security checklist and document limitations.
- [ ] Publish signed APK and a versioned release only after verification.
