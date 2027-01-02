#!/usr/bin/env bash
# CI stand-in for Certbot: writes a self-signed certificate where the real one would go.
set -e
while [[ $# -gt 0 ]]; do [[ $1 == --ip-address ]] && IP=$2; shift; done
mkdir -p /etc/letsencrypt/live/$IP
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj "/CN=$IP" -addext "subjectAltName=IP:$IP" \
  -keyout /etc/letsencrypt/live/$IP/privkey.pem -out /etc/letsencrypt/live/$IP/fullchain.pem 2>/dev/null
