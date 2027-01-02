#!/usr/bin/env bash
# Installs the PocketNode gateway on an Ubuntu 24.04 (or newer) VPS.
# CERTBOT=/path/to/certbot overrides the snap install (used by the CI install test).
# Usage: sudo ./deployment/install.sh <VPS_PUBLIC_IPV4> <email> [--staging]
set -euo pipefail

IP="${1:-}"; EMAIL="${2:-}"; STAGING="${3:-}"
TUNNEL_PORT="${TUNNEL_PORT:-8443}"
[[ $EUID -eq 0 ]] || { echo "Run with sudo."; exit 1; }
[[ $IP =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ && $EMAIL == *@* ]] || { echo "Usage: sudo $0 <VPS_PUBLIC_IPV4> <email> [--staging]"; exit 1; }
ROOT="$(cd "$(dirname "$0")/.." && pwd)"

# Oracle's Ubuntu images can fail to boot after UFW edits their firewall, so use iptables there.
if [[ -z "${FIREWALL:-}" ]]; then
    FIREWALL=ufw
    grep -qi oraclecloud /sys/class/dmi/id/chassis_asset_tag 2>/dev/null && FIREWALL=iptables
fi

echo "==> Packages"
apt-get update -q
apt-get install -y -q nginx golang-go snapd
if [[ $FIREWALL == ufw ]]; then
    apt-get install -y -q ufw
elif ! command -v netfilter-persistent >/dev/null; then
    DEBIAN_FRONTEND=noninteractive apt-get install -y -q iptables-persistent
fi
if [[ -z "${CERTBOT:-}" ]]; then
    # Certificates for IP addresses need Certbot 5.4+, newer than the apt package.
    snap install certbot --classic 2>/dev/null || snap refresh certbot
    CERTBOT=/snap/bin/certbot
fi

echo "==> Gateway"
(cd "$ROOT/vps-gateway" && CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /usr/local/bin/pocketnode-gateway .)
id pocketnode >/dev/null 2>&1 || useradd --system --no-create-home --shell /usr/sbin/nologin pocketnode
install -d -m 700 -o pocketnode -g pocketnode /var/lib/pocketnode-gateway
runuser -u pocketnode -- /usr/local/bin/pocketnode-gateway init
printf 'PUBLIC_HOST=%s\nTUNNEL_PORT=%s\n' "$IP" "$TUNNEL_PORT" > /etc/pocketnode-gateway.env
install -m 644 "$ROOT/deployment/systemd/pocketnode-gateway.service" /etc/systemd/system/
systemctl daemon-reload
systemctl enable pocketnode-gateway
systemctl restart pocketnode-gateway

echo "==> Firewall ($FIREWALL)"
if [[ $FIREWALL == ufw ]]; then
    # Allow the port SSH really listens on before enabling the firewall.
    for port in $(sshd -T 2>/dev/null | awk '/^port /{print $2}') ${SSH_CONNECTION:+$(echo "$SSH_CONNECTION" | awk '{print $4}')}; do
        ufw allow "$port/tcp"
    done
    ufw allow OpenSSH || true
    ufw allow 80/tcp
    ufw allow 443/tcp
    ufw allow "$TUNNEL_PORT/tcp"
    ufw --force enable
else
    # Only add accept rules above the image's reject rule; existing rules stay.
    for port in 80 443 "$TUNNEL_PORT"; do
        iptables -C INPUT -p tcp --dport "$port" -j ACCEPT 2>/dev/null || iptables -I INPUT -p tcp --dport "$port" -j ACCEPT
    done
    netfilter-persistent save
fi

echo "==> Nginx and certificate"
install -d /var/www/pocketnode
rm -f /etc/nginx/sites-enabled/default
sed "s/__VPS_IP__/$IP/g" "$ROOT/deployment/nginx/pocketnode-http.conf" > /etc/nginx/conf.d/pocketnode-http.conf
rm -f /etc/nginx/conf.d/pocketnode-https.conf
nginx -t
systemctl enable --now nginx
systemctl reload nginx

"$CERTBOT" certonly --non-interactive --agree-tos -m "$EMAIL" \
    --preferred-profile shortlived \
    --webroot --webroot-path /var/www/pocketnode \
    --ip-address "$IP" \
    --deploy-hook "systemctl reload nginx" \
    ${STAGING:+--staging}

sed -e "s/__VPS_IP__/$IP/g" -e "s#__CERT_DIR__#/etc/letsencrypt/live/$IP#g" \
    "$ROOT/deployment/nginx/pocketnode-https.conf" > /etc/nginx/conf.d/pocketnode-https.conf
nginx -t
systemctl reload nginx

echo
echo "==> Done. Browser address: https://$IP"
echo "    Also open ports 80, 443 and $TUNNEL_PORT in your VPS provider's firewall."
echo "    The certificate lasts 6 days and renews automatically; check with: sudo certbot renew --dry-run"
echo
runuser -u pocketnode -- /usr/local/bin/pocketnode-gateway pair -public-host "$IP" -tunnel-port "$TUNNEL_PORT"
