# PocketNode 0.4.0 — Public HTTPS integration

## Added
- Configurable custom HTTPS origin in the Android app.
- Exact public-host allowlisting and HTTPS Origin validation for the configured hostname.
- Secure session cookies when accessing through the configured public hostname.
- Cloudflare Tunnel deployment guide covering DNS, a named tunnel, gateway requirements, secret handling, and troubleshooting.

## Important scope
This release candidate provides app-side hostname validation and deployment instructions. It does not provision a domain or tunnel automatically and does not run cloudflared inside Android. The documented tunnel connector runs on an always-on gateway PC on the same trusted LAN as the phone. Remote access is unavailable when that gateway cannot reach the phone.

HTTPS terminates at Cloudflare; the connector-to-phone hop is HTTP on the local network. This is not end-to-end encryption.

## Validation still required
CI and real-device testing are required before a stable release. No public URL is provisioned by this repository change.
