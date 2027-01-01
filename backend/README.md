# MasKun VPS Backend (Milestone 2 - Foundation)

This is the first VPS backend foundation. It provides authenticated status and a persistent daily usage ledger. Remote browser automation and worker execution are intentionally not enabled yet; the queue is groundwork only.

## Included
- FastAPI service with a public minimal health endpoint.
- Bearer-token authentication for all control endpoints.
- SQLite database persisted in a Docker volume.
- Configurable daily usage cap (default: 8 hours / 28,800 seconds).
- Start/stop usage sessions and remaining-time reporting.
- Persistent authenticated job queue with create, list, inspect, and cancel endpoints.\n- Separate worker-token authentication with atomic API-job claiming, lease heartbeat, ownership checks, and completion callbacks.
- Optional API worker container for official OpenAI, Anthropic Claude, Google Gemini, and DeepSeek APIs; credentials are read from VPS environment configuration, never from job payloads.
- Worker adapter tests for all four supported API providers.\n- Expired API-job leases can be reclaimed after a worker crash; browser-session jobs are not claimable by the API worker.
- Job records survive container restarts through the existing SQLite volume.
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

Set `MASKUN_API_TOKEN` to the generated value. Generate a second, different value for `MASKUN_WORKER_TOKEN`. Keep `.env` private and do not commit it. The worker token must only be installed in the future worker service, never in the Android app.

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
- `POST /v1/jobs` — enqueue an `api_task` or `browser_session` request.
- `GET /v1/jobs` — list recent jobs; optional `state` and `limit` query parameters.
- `GET /v1/jobs/{job_id}` — inspect one job.
- `POST /v1/jobs/{job_id}/cancel` — cancel a job while it is still queued.\n\nWorker-only routes use `X-Maskun-Worker-Token` and are not accessible with the Android API token:\n- `POST /v1/worker/jobs/claim` — atomically claim the oldest queued `api_task` with a time-limited lease.\n- `POST /v1/worker/jobs/{job_id}/heartbeat` — extend a job lease for its owning worker.\n- `POST /v1/worker/jobs/{job_id}/complete` — submit result or error for a job owned by that worker.

The accounting timezone is `MASKUN_TIMEZONE`. The default daily cap is 28,800 seconds. This initial ledger controls MasKun's managed usage sessions; it does not power off the VPS or measure provider-side billing. If the VPS provider enforces its own 8-hour cap, that provider limit remains authoritative.

## Next milestone
1. Connect Android groups to the authenticated persistent job queue.
2. Add a separately authenticated worker service and remote browser worker.
3. Add persistent, isolated browser profiles and provider-approved interactive access.
4. Add task result synchronization to Android groups.
5. Validate capacity against actual VPS CPU/RAM before enabling larger workloads.
