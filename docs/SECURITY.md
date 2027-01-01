# PocketNode security requirements

PocketNode is intended for personal use but its public URL is internet-reachable. Treat it as an internet-facing service.

## Authentication and sessions

- No public registration. Owner sets a dedicated PocketNode password.
- Store only a salted password verifier using a suitable password-hashing function; never store or log plaintext passwords.
- Use unpredictable session identifiers, short idle/absolute expiry, server-side revocation, and rotate sessions after login.
- Remote session cookies must use Secure, HttpOnly, and an appropriate SameSite policy.
- Rate-limit failed login attempts and return generic authentication errors.
- Protect state-changing requests against CSRF; validate Origin where appropriate.

## Transport and tunnel

- Require HTTPS for remote access and never expose file operations through an unauthenticated tunnel.
- Do not rely on a secret URL as the only protection.
- Keep tunnel tokens and provider credentials out of source control, browser JavaScript, URLs, screenshots, and logs.
- Stop Global Access must stop the tunnel and invalidate sessions; verify from an external network.
- If the tunnel provider cannot meet the security and Android lifecycle requirements, do not ship that integration.

## File boundary

- The selected folder is the maximum access boundary.
- Reject path traversal, encoded traversal, unexpected separators, invalid item IDs, and requests that escape the selected tree.
- Enforce authorization on every list/read/write/rename/delete operation, not only in the UI.
- Validate filenames, MIME types where relevant, upload size, and available storage.
- Stream large files; do not load whole videos or uploads into memory.
- Require confirmation for deletion and avoid executing or rendering uploaded content as active HTML.

## Operational privacy

- Keep logs minimal; redact credentials, session IDs, full file contents, and sensitive query strings.
- Explain that anyone with valid credentials can access the selected folder while the server is running.
- Show persistent hosting notification and a prominent Stop control.
- Provide session revocation and password rotation.
- Do not describe PocketNode as end-to-end encrypted: HTTPS encrypts transport, while files remain readable on the host phone.

## Release gate

No public/global release until authentication, folder-boundary, CSRF, upload-limit, session-revocation, tunnel-stop, and cross-network tests pass. Document known limitations and do not claim tests that have not run.
