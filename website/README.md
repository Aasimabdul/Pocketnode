# PocketNode Website UI Preview

A standalone responsive HTML/CSS/JavaScript prototype for the PocketNode personal-cloud concept.

## Preview

Open `index.html` in a modern browser. No build tool is required.

![PocketNode website UI preview](../docs/screenshots/pocketnode-website-preview.svg)

The image is an **illustrative UI mockup** using sample data; it is not a screenshot from a running server or connected phone.

## Included

- Demo username/password form and personalised welcome greeting.
- Responsive desktop, tablet and mobile layout.
- Sample file/folder cards, favourites, search, sorting, and grid/list views.
- Demo create-folder, rename, move, delete, multi-select and clear-selection actions.
- Browser file picker that adds file names to the demo list only.
- Four themes: Midnight, Deep Ocean, Soft Paper, and Graphite.
- Selected theme saved in the current browser's local storage.
- PocketNode SVG favicon at `pocketnode-icon.svg`.

## Limitations and safety

This is **front-end only**. It does not provide real authentication, a phone-hosted server, access to the Android folder selected in the companion app, or remote HTTPS access. The sign-in accepts any non-empty credentials. Sample files and file operations remain in browser memory; files selected in the browser are not uploaded or persisted.

Do not expose this prototype as a secure file-sharing service. Before real use, integrate the Android host API, enforce server-side authentication and session expiry, confine all paths to the user-selected directory, add safe file operations and streaming, and configure an authenticated HTTPS tunnel. Never store account passwords in browser local storage.

## Next integration phase

1. Define and implement the Android-hosted API.
2. Replace demo data and actions with API-backed operations.
3. Connect the selected Android directory and real server start/stop lifecycle.
4. Add secure login/session handling and remote HTTPS tunnel support.
5. Test on Android Chrome and desktop browsers, including permission and failure cases.
