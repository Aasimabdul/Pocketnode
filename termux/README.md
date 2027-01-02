# Global access from Termux

No server, account or card. Your phone gets a temporary `https://….trycloudflare.com` link
that opens in any browser. Use it with the PocketNode v0.4.0 APK.

1. Install Termux (from F-Droid) and the PocketNode APK. In the app, choose a folder and set up the website login.
2. In Termux:

       pkg install -y curl
       curl -fsSLO https://raw.githubusercontent.com/Aasimabdul/Pocketnode/claude/termux-global/termux/global.sh
       bash global.sh

3. Follow the steps it prints: paste the link in the app, Save domain, Start hosting.

Next time, just run `bash global.sh` and paste the new link.

Limits: the link changes on every run, Cloudflare offers quick tunnels for testing with no uptime
guarantee, and the traffic passes through Cloudflare.
