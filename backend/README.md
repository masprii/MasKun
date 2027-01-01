# MasKun VPS Backend

FastAPI control plane for MasKun Android, with a persistent job queue and separate API and browser workers.

## Included
- Authenticated backend status and daily usage ledger (default 8 hours / 28,800 seconds).
- Persistent SQLite job queue for `api_task` and `browser_session` jobs.
- API worker for official OpenAI, Anthropic Claude, Google Gemini, and DeepSeek APIs.
- Isolated Playwright Chromium browser worker with persistent per-account browser profiles.
- Browser actions are limited to an explicit HTTPS hostname allowlist and a small action schema.
- Separate worker-token authentication, job leases, and worker-owned completion.
- Browser automation does not bypass login, MFA, CAPTCHA, paywalls, or provider controls.

## VPS configuration

Keep the real `.env` only on the VPS. Never commit it or share its values in chat.

Required values:
- `MASKUN_API_TOKEN`: private Android-to-backend token.
- `MASKUN_WORKER_TOKEN`: separate worker-only token.
- `MASKUN_BROWSER_ALLOWED_HOSTS`: comma-separated HTTPS host allowlist, e.g. `muse.ai,claude.ai`, only after checking each provider's automation terms.
- `MASKUN_CREDENTIAL_ENCRYPTION_KEY`: Fernet key used to encrypt API keys at rest in SQLite. Generate once with `python -c "from cryptography.fernet import Fernet; print(Fernet.generate_key().decode())"` and retain it securely. Do not rotate or lose it without re-encrypting stored credentials.

Android can register or update a provider API credential through `PUT /v1/accounts/{account_id}/credentials` and remove it through `DELETE /v1/accounts/{account_id}/credentials`. API keys are encrypted before they enter SQLite. The API worker retrieves the decrypted key over the private Docker network using the separate worker token; job records never contain API keys.

The browser worker stores profile data in the persistent Docker volume `maskun-browser-profiles`. Profiles are separated by a one-way hash of the MasKun account ID. Do not mount this volume publicly or include it in backups accessible to untrusted users.

## Build and run

From the backend directory on the VPS:

```bash
docker compose up -d --build
docker compose ps
curl http://127.0.0.1:8000/health
```

Put the backend behind the provider's TLS ingress or a trusted TLS reverse proxy. Do not expose the internal worker token or Docker network.

## Job API

Android uses the MasKun API token:
- `POST /v1/jobs` — enqueue an `api_task` or `browser_session`.
- `GET /v1/jobs/{job_id}` — inspect status and result.
- `POST /v1/jobs/{job_id}/cancel` — cancel a queued job.

Workers use `X-Maskun-Worker-Token`:
- `POST /v1/worker/jobs/claim` — API worker claims API jobs.
- `POST /v1/browser-worker/jobs/claim` — browser worker claims browser jobs.
- `POST /v1/worker/jobs/{job_id}/heartbeat` — extend the worker lease.
- `POST /v1/worker/jobs/{job_id}/complete` — return result or error.

A browser job's prompt is a JSON array with 1–20 actions. Supported types: `navigate`, `click`, `fill`, `press`, and `visible_text`. Navigations require HTTPS and a hostname in `MASKUN_BROWSER_ALLOWED_HOSTS`. Use stable, provider-approved selectors. Do not use this mechanism to bypass provider restrictions or automate consumer sites where automation is prohibited.

## Operational limits and current scope

The 28,800-second usage ledger is MasKun's own session budget; it does not power off the VPS or verify provider-side runtime quotas. Browser and API workers are separate processes. The browser worker currently executes queued bounded actions and returns text results; it does not yet provide live remote desktop/video streaming or a full interactive Android browser-control screen. Capacity must be benchmarked on the actual VPS before increasing concurrent browser sessions.
