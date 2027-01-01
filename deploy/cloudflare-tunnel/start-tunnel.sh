#!/usr/bin/env bash
set -euo pipefail

# PocketNode Global HTTPS Tunnel Launcher (Linux / macOS / Termux)
#
# Usage:
#   Named tunnel (permanent custom HTTPS domain):
#     CLOUDFLARE_TUNNEL_TOKEN="..." ./start-tunnel.sh named
#
#   Quick tunnel (instant temporary trycloudflare.com URL for testing):
#     ./start-tunnel.sh quick http://192.168.1.25:8080

MODE="${1:-named}"
PHONE_URL="${2:-}"

if ! command -v cloudflared >/dev/null 2>&1; then
  echo "Error: cloudflared is not installed."
  echo "Install it from: https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/downloads/"
  exit 1
fi

case "$MODE" in
  named)
    if [[ -z "${CLOUDFLARE_TUNNEL_TOKEN:-}" ]]; then
      if [[ -f ".env" ]]; then
        set -a
        # shellcheck disable=SC1091
        source .env
        set +a
      fi
    fi
    if [[ -z "${CLOUDFLARE_TUNNEL_TOKEN:-}" || "${CLOUDFLARE_TUNNEL_TOKEN}" == replace-* ]]; then
      echo "Error: Set CLOUDFLARE_TUNNEL_TOKEN in your environment or copy .env.example to .env."
      exit 1
    fi
    echo "Starting PocketNode named Cloudflare Tunnel..."
    exec cloudflared tunnel --no-autoupdate run --token "$CLOUDFLARE_TUNNEL_TOKEN"
    ;;
  quick)
    if [[ -z "$PHONE_URL" ]]; then
      echo "Usage: $0 quick http://PHONE_LAN_IP:8080"
      exit 1
    fi
    echo "Starting temporary Cloudflare Quick Tunnel for $PHONE_URL"
    echo "IMPORTANT: Copy the generated https://*.trycloudflare.com URL into PocketNode's"
    echo "'Global HTTPS Access' field, tap Save domain, and restart hosting so Host/Origin checks pass."
    exec cloudflared tunnel --no-autoupdate --url "$PHONE_URL"
    ;;
  *)
    echo "Unknown mode: $MODE (use 'named' or 'quick')"
    exit 1
    ;;
esac
