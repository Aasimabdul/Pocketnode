#!/usr/bin/env bash
# Run in Termux on the phone that runs PocketNode. Gives it a temporary public HTTPS link
# through a Cloudflare quick tunnel: no server, account or card. Stop with Ctrl+C.
set -euo pipefail

PORT="${PORT:-8080}"
command -v cloudflared >/dev/null || pkg install -y cloudflared

LOG="$(mktemp)"
PID=""
cleanup() {
    [[ -n $PID ]] && kill "$PID" 2>/dev/null || true
    command -v termux-wake-unlock >/dev/null && termux-wake-unlock || true
    rm -f "$LOG"
}
trap cleanup EXIT
trap 'exit 0' INT TERM
command -v termux-wake-lock >/dev/null && termux-wake-lock || true

echo "Starting the tunnel..."
cloudflared tunnel --no-autoupdate --url "http://127.0.0.1:$PORT" >"$LOG" 2>&1 &
PID=$!

URL=""
for _ in $(seq 1 60); do
    URL="$(grep -oE 'https://[a-z0-9]+(-[a-z0-9]+)+\.trycloudflare\.com' "$LOG" | head -n1 || true)"
    [[ -n $URL ]] && break
    kill -0 "$PID" 2>/dev/null || break
    sleep 1
done
if [[ -z $URL ]]; then
    echo "Could not get a link. Last messages:" >&2
    tail -n 15 "$LOG" >&2
    exit 1
fi

cat <<MSG

Your link:  $URL

In the PocketNode app:
  1. Tap "Stop hosting" if it is running.
  2. Paste the link under "GLOBAL HTTPS ACCESS" and tap "Save domain".
  3. Tap "Start hosting".
Then open the link in any browser and log in.

Keep Termux open. Anyone with the link sees your login page, so use a strong password.
The link changes every time you run this. Press Ctrl+C to stop.
MSG
wait "$PID"
