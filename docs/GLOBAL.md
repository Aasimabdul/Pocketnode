# PocketNode Global

Reach your phone's files from anywhere at `https://<your VPS IP>`. No domain, Cloudflare, Tailscale or router port forwarding.

```
Browser ──HTTPS :443──> Nginx ──loopback──> pocketnode-gateway ──TLS :8443 (phone dials out)──> PocketNode app ──> selected folder
```

## Install

You need an Ubuntu 24.04+ VPS with a public IPv4 address, and ports 80, 443 and 8443 open in the provider's firewall.

On Oracle Cloud images the installer uses iptables instead of UFW, because [UFW can stop those instances from booting](https://docs.oracle.com/en-us/iaas/Content/Compute/References/bestpracticescompute.htm). Do not enable UFW there by hand.

On the VPS:

```sh
git clone https://github.com/Aasimabdul/pocketnode && cd pocketnode
sudo ./deployment/install.sh YOUR-VPS-IP you@example.com
```

Add `--staging` to rehearse without using certificate rate limits; browsers will not trust a staging certificate.

The installer ends by printing a `pocketnode://…` pairing code. Treat it like a password.

On the phone:

1. Install the APK, choose the folder and set the website login.
2. Paste the code under **Global access** and tap **Pair with VPS**.
3. Tap **Start hosting** and wait for **Connected**.
4. Samsung: Settings → Apps → PocketNode → Battery → **Unrestricted**.
5. Open `https://YOUR-VPS-IP` in any browser.

The certificate is a Let's Encrypt IP certificate (6 days), renewed automatically by Certbot. Port 80 must stay open for renewal.

## Operating the VPS

| Task | Command |
|---|---|
| Status | `pocketnode-gateway status` |
| Logs | `journalctl -u pocketnode-gateway -f` |
| New pairing code (revokes the old phone) | `sudo -u pocketnode pocketnode-gateway pair -public-host YOUR-VPS-IP` |
| Renewal check | `sudo certbot renew --dry-run` |
| Update | `git pull && sudo ./deployment/install.sh …` (prints a new code; pair again) |

## Tunnel protocol (PNT1)

Inside TLS, one text line each way. The phone accepts only the certificate whose SHA-256 is in the pairing code.

| Line | Direction | Meaning |
|---|---|---|
| `PNT1 CONTROL <id> <key>` | phone → VPS | open the control link (`OK` or `ERR`) |
| `PING` / `PONG` | both | every 20 s |
| `OPEN <conn>` | VPS → phone | a browser request needs a connection |
| `PNT1 DATA <id> <key> <conn>` | phone → VPS | after `OK`, the bytes are plain HTTP/1.1 |

## HTTP API

All routes except health, login and logout need a session. Cookie-authenticated `POST`s need `X-CSRF-Token`.

| Route | Purpose |
|---|---|
| `GET /gateway/health` | VPS is up; is the phone connected |
| `GET /api/health` | app version and route (`lan` or `https`) |
| `POST /api/login` `{username,password}` | sets the cookie, returns `csrfToken` |
| `POST /api/logout`, `POST /api/sessions/revoke` | end this / all sessions |
| `GET /api/me`, `/api/info`, `/api/audit` | identity, status, recent events |
| `GET /api/files?parent=` | list a folder |
| `POST /api/folders` `{parent,name}`, `/api/rename` `{id,name}`, `/api/move` `{id,destinationParent}`, `/api/delete` `{id}` | manage items |
| `GET /api/download?id=`, `/api/preview?id=` | stream, with `Range` support |
| `POST /api/upload/start`, `/chunk` (multipart, `X-Upload-Id`), `/finish`, `/cancel` | chunked upload, up to 8 GiB |

## Security

- The phone opens no public port. The VPS accepts one paired device, and stores only a hash of its key.
- The pairing code is encrypted on the phone with an Android Keystore key.
- Browser login is separate from device pairing: salted PBKDF2, Secure/HttpOnly/SameSite=Strict cookie, CSRF token, 30 min idle and 12 h total session life, revocation.
- Login is rate limited in Nginx, the gateway and the phone.
- File access is limited to the folder picked on the phone.
- **Not end-to-end encrypted.** TLS ends on the VPS, which can see passwords and file contents in transit. Only use a VPS you control and keep it patched.
- If the phone or code is lost, run `pair` again.

## Limits

- Every byte passes through the VPS, so its bandwidth quota applies.
- Large uploads are first staged in the app cache, so the phone needs free space for the file twice.
- Android or the manufacturer may still stop background apps; after a reboot, open PocketNode and start hosting.

## What was tested

Automated (`.github/workflows`): Go gateway tests; Android unit tests, including the app's tunnel client against the real gateway with a restart; `tests/e2e.sh`, which drives the app on an Android 15 emulator through Nginx HTTPS (login, list, download, Range, CSRF, origin and traversal checks, 20 MB round trip, screen off, gateway restart, stop hosting, dashboard in Chromium); `tests/install-test.sh`, which runs the installer on Ubuntu 24.04 with a stand-in for Certbot.

**Not tested:** a physical Galaxy A05, mobile data and CGNAT, a real VPS and real Let's Encrypt certificate, transfers of several GB, and many hours in the background.

## Changes to the repository

| Path | Change |
|---|---|
| `vps-gateway/`, `deployment/`, `tests/` | new |
| `app/…/TunnelClient.kt`, `PairingCode.kt`, `SecretStore.kt`, `NodeStats.kt` | new |
| `app/…/PocketNodeHttpServer.kt` | tunnel requests, CSRF, audit, status, 12 h limit |
| `app/…/PocketNodeService.kt` | runs the tunnel, wake/Wi-Fi locks, network changes |
| `app/…/MainActivity.kt` | pairing replaces the domain field |
| `app/…/FolderGateway.kt` | rejects `..` in item ids |
| `app/src/main/assets/index.html` | CSRF header, status panel |
| `deploy/cloudflare-tunnel/`, `TunnelSettings.kt` and its test | removed (Cloudflare replaced; still in git history) |
