#!/usr/bin/env bash
# Runs the real installer on a throwaway Ubuntu machine and checks the services.
set -eux
cd "$(dirname "$0")/.."
IP=203.0.113.10
FW="${1:-ufw}"
sudo env FIREWALL="$FW" CERTBOT="$PWD/tests/fake-certbot.sh" ./deployment/install.sh $IP ci@example.com
sleep 2
systemctl is-active pocketnode-gateway nginx
curl -sf 127.0.0.1:9000/gateway/health
curl -sk -H "Host: $IP" https://127.0.0.1/ | grep "Phone is offline"
test "$(curl -sk -o /dev/null -w '%{http_code}' -H "Host: $IP" https://127.0.0.1/api/me)" = 503
pocketnode-gateway status
if [ "$FW" = ufw ]; then
    sudo ufw status | grep -E '443|8443'
else
    for port in 80 443 8443; do sudo iptables -C INPUT -p tcp --dport $port -j ACCEPT; done
    sudo grep -- '--dport 8443' /etc/iptables/rules.v4
fi
echo | openssl s_client -connect 127.0.0.1:8443 2>/dev/null | grep -q pocketnode-tunnel
