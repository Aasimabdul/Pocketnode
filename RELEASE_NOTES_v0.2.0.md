# PocketNode 0.2.0 — UI preview

## Included
- Android dashboard scaffold with selected-folder picker, credentials dialog, connection information and theme menu.
- Responsive website prototype with custom login, personalised welcome dashboard, file/folder cards, search, sorting, grid/list modes, favourites, folder creation, rename, move, delete, multi-select and three themes.
- GitHub Actions workflow to build a debug APK on pull requests and main pushes, and attach the APK to GitHub Releases when a `v*` tag is pushed.

## Important status
This is not a production cloud release. Website login and file operations are still browser-demo behavior; the website is not yet connected to the Android-selected directory. The Android server start control, real authentication/session handling, actual file CRUD API, persistent credentials, foreground server lifecycle and secure global HTTPS tunnel are not implemented. No APK or device/browser tests have been run from this change.

The workflow is configured to create a GitHub Release only when a version tag such as `v0.2.0` is pushed. A tag/release must not be presented as a tested production build until the workflow succeeds and the missing backend/tunnel work is completed.
