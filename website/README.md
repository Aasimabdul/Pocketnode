# PocketNode Website UI Preview

This directory contains the first responsive website interface prototype for PocketNode.

## Preview

Open `index.html` in a modern browser. The page is a standalone HTML/CSS/JavaScript prototype and does not require a build tool.

## Included in this prototype

- Username/password sign-in screen and personalised welcome greeting
- Responsive layout for desktop, tablet and mobile screens
- Dashboard welcome note, sample file cards, favourites and folder counts
- Grid/list layouts, search and sorting
- Create folders, select items, favourite items, rename, move and delete sample entries
- Browser file picker to preview adding local filenames to the demo list
- Midnight, Deep Ocean and Soft Paper themes
- Sidebar navigation, recent items and favourites view

## Important limitations

This is a **front-end prototype only**. It does not implement real authentication, a phone-hosted HTTP server, access to the Android folder selected in the companion app, or remote access over HTTPS. The sign-in form accepts any non-empty username/password; the password is not checked against an account. Sample files and file operations exist only in the current browser page and are not synced to the Android device. Files selected through the browser picker are represented as demo entries; their contents are not uploaded or persisted.

Do not expose this prototype as a secure file-sharing service. Before real use, connect it to the Android host API and implement server-side authentication, session expiry, path validation constrained to the user-selected directory, safe file operations, upload/download streaming, CSRF/origin protections as appropriate, and an authenticated HTTPS tunnel. Never store account passwords in browser local storage.

## Next integration phase

1. Define and implement the Android-hosted API contract.
2. Replace demo state with API-backed folder/file listings and operations.
3. Connect the app's selected Android directory and persistent server settings.
4. Add secure login/session handling and a managed HTTPS tunnel.
5. Test on Android Chrome and desktop browsers, including permission and error cases.
