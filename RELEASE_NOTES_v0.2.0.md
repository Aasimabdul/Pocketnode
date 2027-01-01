# PocketNode v0.2.0 — Website UI preview

**Release type:** Development preview / not production-ready.

## Description

PocketNode is a SimGamelabs project exploring a private personal cloud hosted on an Android phone. This preview brings together the first Android dashboard scaffold, a responsive browser file-manager concept, visual branding, and an automated Android debug-build workflow.

## What's included

- Android dashboard scaffold with a folder picker, connection details, credentials dialog, and theme menu.
- Responsive website prototype with a custom sign-in screen and personalised welcome dashboard.
- Sample file/folder manager UI with search, sorting, grid/list modes, favourites, multi-select, and demo create/rename/move/delete actions.
- Four website themes: Midnight, Deep Ocean, Soft Paper, and Graphite. Theme preference persists in the current browser.
- PocketNode SVG icon used as the website favicon.
- Illustrative website UI preview image: [docs/screenshots/pocketnode-website-preview.svg](docs/screenshots/pocketnode-website-preview.svg).
- GitHub Actions workflow configured to build a debug APK on pull requests and main pushes, and to attach the APK to a GitHub Release when a `v*` tag is pushed.

## Important limitations

This is **not a working private-cloud release**. The login form is demo-only and accepts any non-empty credentials. File actions and the file list are sample browser state and are not connected to the Android-selected folder. The Android Start control does not start a real server. Real authentication/session handling, server-side file operations, persistent server lifecycle, and a secure HTTPS tunnel for remote access are still pending.

The preview image is an illustrative UI mockup with sample data, **not a screenshot captured from a running app**. No successful APK build or device/browser test has been confirmed for this change.

## Release status

The workflow is configured but a successful build is not guaranteed until it runs. This branch does not itself create a `v0.2.0` tag or published GitHub Release. Merge the pull request, verify the workflow, and only then publish a release with accurate build/test status.
