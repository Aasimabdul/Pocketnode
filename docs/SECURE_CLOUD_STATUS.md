# PocketNode 0.4.0 public HTTPS integration status

## Added in this candidate

- Android setting for an exact custom HTTPS origin, persisted locally.
- Host allowlisting for the configured public hostname while preserving private IPv4 and localhost access.
- Same-origin validation for the configured HTTPS hostname and the existing local HTTP origin.
- `Secure; HttpOnly; SameSite=Strict` session cookies when the request uses the configured public hostname.
- Cloudflare Tunnel deployment instructions for a named tunnel, custom domain, always-on LAN gateway, and safe tunnel-token handling.
- Unit tests for HTTPS-origin normalization and rejection cases.

## Scope and limitations

- The repository does not provision a Cloudflare account, register a domain, create DNS records, or start cloudflared on Android.
- The documented connector runs on an always-on gateway PC on the same trusted LAN as the phone. It cannot reach the phone if the phone leaves that network unless an additional private route is configured.
- HTTPS terminates at Cloudflare. The connector-to-phone origin leg is HTTP on the trusted LAN; this is not end-to-end encryption.
- Saving a domain in the app does not mean the tunnel is running or a public URL is live.
- Do not port-forward port 8080.

## Required verification before stable release

- GitHub Actions unit tests and debug APK build must pass.
- Install on a real Android device; test Start/Stop, local HTTP, public HTTPS, Secure cookies, logout, session expiry, and folder-boundary operations.
- Test allowed and blocked Host/Origin values, hostname mismatch, tunnel gateway restart, and a genuine external-network browser.
- Confirm no port-forward exists and no tunnel token is committed or logged.
- Validate uploads/downloads and the selected Android Storage Access Framework provider.
