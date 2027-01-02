# PocketNode architecture

See [GLOBAL.md](GLOBAL.md) for the request path, tunnel protocol, API and security model.

- `app/` — Android app: folder access, web server, dashboard, tunnel client.
- `vps-gateway/` — Go gateway (standard library only): tunnel server and reverse proxy.
- `deployment/` — installer, Nginx and systemd files.
- `tests/` — end-to-end and installer tests.
