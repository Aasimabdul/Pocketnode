# PocketNode — Global HTTPS Access Setup (Cloudflare Tunnel)

PocketNode hosts your selected Android folder on port `8080` and serves a full responsive website workspace. To access that website safely from anywhere on the internet without router port-forwarding, route it through **Cloudflare Tunnel** (`cloudflared`).

> **Security note:** HTTPS terminates at Cloudflare's edge. The connector-to-phone leg is plain HTTP on your trusted local Wi-Fi (or `http://127.0.0.1:8080` if run in Termux on the same phone). Never expose port `8080` via router port-forwarding.

---

## Option A — Permanent Custom Domain (Recommended)

### Requirements
- A domain managed in Cloudflare DNS (free plan works).
- A Cloudflare Zero Trust named tunnel.
- An always-on gateway device on the same trusted Wi-Fi (PC, Raspberry Pi, Linux box, or mini-server).
- A DHCP reservation for your phone so its LAN IP stays constant.

### Steps
1. Open Cloudflare Dashboard → **Zero Trust → Networks → Tunnels** and create a named tunnel.
2. Add a **Public Hostname** route:
   - Hostname: `cloud.your-domain.example`
   - Service: `HTTP`
   - URL: `PHONE_LAN_IP:8080` (e.g. `192.168.1.25:8080`)
3. Start the connector on your gateway device using one of:
   - **Docker Compose:** copy `.env.example` to `.env`, set `CLOUDFLARE_TUNNEL_TOKEN`, then run:
     ```sh
     docker compose up -d
     ```
   - **Linux / macOS:** copy `.env.example` to `.env`, set `CLOUDFLARE_TUNNEL_TOKEN`, then run:
     ```sh
     ./start-tunnel.sh named
     ```
   - **Windows PowerShell:**
     ```powershell
     .\start-tunnel.ps1 -Mode named
     ```
4. In the **PocketNode** Android app (with hosting stopped):
   - Select your folder and configure a unique username + strong 12+ character password.
   - Under **Global HTTPS Access**, enter `https://cloud.your-domain.example` and tap **Save domain**.
   - Tap **Start hosting**.
5. From mobile data or another network, open `https://cloud.your-domain.example` and sign in.

---

## Option B — Instant Test URL (No Domain Required)

Cloudflare Quick Tunnels give you a temporary `https://*.trycloudflare.com` URL for immediate testing:

- **Linux / macOS / Termux:**
  ```sh
  ./start-tunnel.sh quick http://PHONE_LAN_IP:8080
  ```
- **Windows PowerShell:**
  ```powershell
  .\start-tunnel.ps1 -Mode quick -PhoneUrl http://PHONE_LAN_IP:8080
  ```

Copy the printed `https://*.trycloudflare.com` URL into PocketNode's **Global HTTPS Access** field, tap **Save domain**, and restart hosting so Host/Origin checks and `Secure` cookies match. Quick tunnel URLs change every time the connector restarts and are intended for testing only.

---

## Option C — Directly on the Phone via Termux (Advanced)

If you don't want a separate gateway PC, you can run `cloudflared` on the same Android phone using **Termux** pointing to `http://127.0.0.1:8080`:

```sh
pkg install cloudflared
cloudflared tunnel --url http://127.0.0.1:8080
```

Disable battery optimization for both PocketNode and Termux so Android does not kill the tunnel in the background. Note that Android background limits vary by manufacturer.

---

## Troubleshooting

- **400 host rejected:** The **Global HTTPS Access** domain saved in PocketNode must exactly match the `https://` hostname you open in the browser.
- **403 Origin rejected:** Open the exact `https://` URL (no extra path or custom port).
- **502 Bad Gateway:** Confirm PocketNode is **LIVE**, the phone LAN IP hasn't changed, and the gateway device can open `http://PHONE_LAN_IP:8080/api/health`.
- **Forgot password or suspect exposure:** Stop hosting, change the PocketNode password, rotate the Cloudflare Tunnel token, or use **Sign out all devices** in the web menu.
