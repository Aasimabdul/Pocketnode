# PocketNode — Public HTTPS setup

PocketNode's Android app hosts your selected folder on port 8080. A named Cloudflare Tunnel can publish a custom domain without router port-forwarding, but this deployment uses an **always-on gateway computer on the same trusted Wi-Fi/LAN as the phone** to run `cloudflared`. The gateway forwards requests to the phone's private LAN address. If the phone leaves that network, this gateway arrangement cannot reach it.

This is a setup template, not a live tunnel: it does not create a Cloudflare account, register a domain, create DNS records, or reveal a public URL.

## Requirements

- A domain you own and can add to Cloudflare DNS (or a domain already active on Cloudflare).
- A Cloudflare account with a named Tunnel and public hostname route.
- The Android phone and an always-on gateway PC on the same trusted network.
- A DHCP reservation for the phone so its LAN IP remains stable.
- PocketNode 0.4.0+ with your exact public HTTPS origin saved in the app.

## 1. Create the tunnel and hostname

1. Sign in to the Cloudflare dashboard and open **Zero Trust → Networks → Tunnels** (dashboard labels may vary).
2. Create a named tunnel and add a connector for the operating system running on your gateway PC.
3. Under the tunnel's **Public Hostnames** / published application route, add:
   - Hostname: `cloud.your-domain.example` (replace with your real subdomain and domain).
   - Service type: HTTP.
   - Service URL: `http://PHONE_LAN_IP:8080` (replace with the phone's reserved LAN IP).
4. Keep the hostname/DNS record managed by Cloudflare. Do **not** create a router port-forward for port 8080.
5. On the gateway PC, install `cloudflared` using Cloudflare's official instructions and keep it running as a service. Use the tunnel token shown by the dashboard only on that gateway PC.

Cloudflare's tunnel token is a secret. Never paste it into the Android app, GitHub, screenshots, chat, or the public hostname URL. If exposed, rotate it from the Cloudflare dashboard.

## 2. Configure PocketNode

1. Open PocketNode on the phone and select the folder you want to share.
2. Set a unique username and a strong password of at least 12 characters.
3. In **Public HTTPS domain**, enter only the exact origin, for example `https://cloud.your-domain.example`. Do not include a path or token.
4. Tap **Save HTTPS domain** while hosting is stopped, then tap **Start hosting**.
5. Make sure the Cloudflare connector is running on the gateway PC and can reach the phone's `http://PHONE_LAN_IP:8080` address.
6. From mobile data or another external network, open `https://cloud.your-domain.example` and sign in.

The app accepts the configured public hostname and exact HTTPS Origin only when that hostname is explicitly saved. For public-host requests, the session cookie is marked `Secure; HttpOnly; SameSite=Strict`. Local-network HTTP access remains available by the displayed phone IP. Changing the public hostname requires stopping hosting first and updating the app and Cloudflare route to match.

## Secret handling

- Treat the tunnel token like a password; use the gateway OS's secret/environment facility and restrict access to its service account.
- Do not commit `.env`, tunnel credentials JSON, account certificates, or token-bearing service commands to Git.
- Never put the tunnel token in Android preferences, web JavaScript, URLs, app logs, or issue reports.
- Use a unique PocketNode password; rotate it if you suspect exposure.
- Keep the gateway OS and cloudflared updated. Stop the tunnel at the gateway and stop PocketNode hosting when you do not need remote access.

## Security model and limitations

- HTTPS terminates at Cloudflare's edge. The connector-to-phone origin leg is plain HTTP on the trusted local network; this is **not end-to-end encryption**. Do not use an untrusted LAN for this setup.
- Anyone with the domain can reach the login page; valid PocketNode credentials are still required. The hostname is not a secret.
- Cloudflare Tunnel avoids opening inbound router ports, but it does not itself prove that the Android app's file operations are production-ready.
- Keep login throttling, session expiry, selected-folder boundaries, and Origin checks enabled. Do not enable broad CORS.
- The tunnel gateway must be able to reach the phone. This documented gateway design does not work while the phone is on mobile data or a different Wi-Fi network unless the gateway also has a private route to it.
- Validate real-device behavior, uploads/downloads, logout/session revocation, gateway restart, domain mismatch, and access from an external network before treating this as stable.

## Troubleshooting

- **400 host rejected:** confirm the Public HTTPS domain saved in PocketNode exactly matches the Cloudflare hostname.
- **403 Origin rejected:** open the site using the configured `https://` origin, not a different alias or IP.
- **502/timeout:** confirm the phone is hosting, the phone LAN IP is reserved/current, and the gateway can open `http://PHONE_LAN_IP:8080` locally.
- **Login works but actions fail:** check browser devtools and verify that all API requests stay on the same public origin; do not add permissive CORS headers.
