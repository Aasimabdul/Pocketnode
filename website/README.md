# PocketNode Website UI Preview

This directory keeps the original responsive UI concept as a design playground. It is **not** the website served by the Android host and it still uses sample data only.

## Preview

Open `index.html` in a modern browser. No build tool is required.

![PocketNode website UI preview](../docs/screenshots/pocketnode-website-preview.svg)

The image is an illustrative mockup, not a screenshot from a running server.

## Included

- Demo sign-in and personalised welcome greeting.
- Responsive desktop, tablet and mobile layout.
- Sample files, favourites, search, sorting, grid/list views, and demo file actions.
- Four themes: Midnight, Deep Ocean, Soft Paper, and Graphite.

## Working browser client

The browser client used by the Android local-network server is bundled separately at `app/src/main/assets/index.html`. It calls the authenticated same-origin API and displays the real contents of the selected Android folder. See [the 0.3.0 release-candidate notes](../docs/RELEASE_NOTES_v0.3.0.md).

## Safety

Do not expose either this mockup or the local HTTP server as a public internet service. The current candidate has no outbound HTTPS tunnel and is intended only for a trusted local Wi-Fi network.
