#!/usr/bin/env bash
# Runs the real installer on a throwaway Ubuntu machine and checks the services.
set -eux
cd "$(dirname "$0")/.."
IP=203.0.113.10
sudo env CERTBOT="$PWD/tests/fake-certbot.sh" ./deployment/install.sh $IP ci@example.com
sleep 2
systemctl is-active pocketnode-gateway nginx
curl -sf 127.0.0.1:9000/gateway/health
curl -sk -H "Host: $IP" https://127.0.0.1/ | grep "Phone is offline"
test "$(curl -sk -o /dev/null -w '%{http_code}' -H "Host: $IP" https://127.0.0.1/api/me)" = 503
pocketnode-gateway status
sudo ufw status | grep -E '443|8443'
echo | openssl s_client -connect 127.0.0.1:8443 2>/dev/null | grep -q pocketnode-tunnel
