# MasKun VPS Backend (Milestone 2 - Foundation)

This is the first VPS backend foundation. It provides authenticated status and a persistent daily usage ledger. Remote browser automation is intentionally not enabled yet.

## Included
- FastAPI service with a public minimal health endpoint.
- Bearer-token authentication for all control endpoints.
- SQLite database persisted in a Docker volume.
- Configurable daily usage cap (default: 8 hours / 28,800 seconds).
- Start/stop usage sessions and remaining-time reporting.
- Asia/Jakarta as the default accounting timezone.

## Deploy on Ubuntu VPS

Install Docker Engine and the Docker Compose plugin using the official Docker instructions for your Ubuntu release. Then:

```bash
cd MasKun/backend
cp .env.example .env
```

Generate a private token on the VPS and put it in `.env`:

```bash
openssl rand -hex 32
nano .env
```

Set `MASKUN_API_TOKEN` to the generated value. Keep `.env` private and do not commit it.

Start the backend:

```bash
docker compose up -d --build
docker compose ps
curl http://127.0.0.1:8000/health
```

The service binds to localhost only. Put it behind a TLS reverse proxy (for example Caddy or Nginx) before connecting from an Android device. Do not expose port 8000 directly to the public internet.

## API

Authenticated requests use:

```
Authorization: Bearer YOUR_MASKUN_API_TOKEN
```

- `GET /health` — minimal liveness check (no private information).
- `GET /v1/status` — backend, browser-worker placeholder, and usage status.
- `GET /v1/usage` — today's usage and remaining allowance.
- `POST /v1/usage/start` — start consuming today's allowance.
- `POST /v1/usage/stop` — stop the current usage session.

The accounting timezone is `MASKUN_TIMEZONE`. The default daily cap is 28,800 seconds. This initial ledger controls MasKun's managed usage sessions; it does not power off the VPS or measure provider-side billing. If the VPS provider enforces its own 8-hour cap, that provider limit remains authoritative.

## Next milestone
1. Connect the Android app to authenticated status and usage endpoints.
2. Add remote browser worker with persistent, isolated profiles.
3. Add task queue and workspace synchronization.
4. Add deployment TLS and operational monitoring.
5. Validate capacity against the actual VPS CPU/RAM before enabling 50-member workloads.
