from __future__ import annotations

import hmac
import os
import secrets
import sqlite3
from contextlib import contextmanager
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Iterator
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from fastapi import Depends, FastAPI, Header, HTTPException, status
from pydantic import BaseModel, Field
from typing import Literal

APP_VERSION = "0.1.0"
DATA_DIR = Path(os.getenv("MASKUN_DATA_DIR", "/data"))
DATA_DIR.mkdir(parents=True, exist_ok=True)
DB_PATH = DATA_DIR / "maskun.sqlite3"
API_TOKEN = os.getenv("MASKUN_API_TOKEN", "").strip()
TIMEZONE_NAME = os.getenv("MASKUN_TIMEZONE", "Asia/Jakarta")
DAILY_LIMIT_SECONDS = max(60, int(os.getenv("MASKUN_DAILY_LIMIT_SECONDS", "28800")))

try:
    LOCAL_TZ = ZoneInfo(TIMEZONE_NAME)
except ZoneInfoNotFoundError:
    LOCAL_TZ = timezone(timedelta(hours=7))
    TIMEZONE_NAME = "UTC+07:00"

app = FastAPI(
    title="MasKun VPS Backend",
    version=APP_VERSION,
    description="Private control plane for MasKun Android workspaces.",
    docs_url=None,
    redoc_url=None,
)


@contextmanager
def db() -> Iterator[sqlite3.Connection]:
    conn = sqlite3.connect(DB_PATH, timeout=15)
    conn.row_factory = sqlite3.Row
    try:
        conn.execute("PRAGMA journal_mode=WAL")
        conn.execute("PRAGMA foreign_keys=ON")
        yield conn
        conn.commit()
    finally:
        conn.close()


def initialize_database() -> None:
    with db() as conn:
        conn.execute("""
            CREATE TABLE IF NOT EXISTS usage_sessions (
                id TEXT PRIMARY KEY,
                started_at TEXT NOT NULL,
                ended_at TEXT,
                consumed_seconds INTEGER NOT NULL DEFAULT 0,
                local_day TEXT NOT NULL,
                state TEXT NOT NULL CHECK(state IN ('active', 'stopped', 'expired'))
            )
        """)
        conn.execute("""
            CREATE INDEX IF NOT EXISTS idx_usage_day
            ON usage_sessions(local_day, state)
        """)
        conn.execute("""
            CREATE TABLE IF NOT EXISTS workspace_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                event_type TEXT NOT NULL,
                payload_json TEXT NOT NULL DEFAULT '{}',
                created_at TEXT NOT NULL
            )
        """)
        conn.execute("""
            CREATE TABLE IF NOT EXISTS jobs (
                id TEXT PRIMARY KEY,
                group_id TEXT NOT NULL,
                account_id TEXT NOT NULL DEFAULT '',
                job_type TEXT NOT NULL CHECK(job_type IN ('api_task', 'browser_session')),
                prompt TEXT NOT NULL,
                state TEXT NOT NULL CHECK(state IN ('queued', 'running', 'succeeded', 'failed', 'cancelled')),
                result TEXT NOT NULL DEFAULT '',
                error TEXT NOT NULL DEFAULT '',
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL,
                claimed_by TEXT NOT NULL DEFAULT '',
                lease_until TEXT,
                attempts INTEGER NOT NULL DEFAULT 0
            )
        """)
        conn.execute("CREATE INDEX IF NOT EXISTS idx_jobs_state_created ON jobs(state, created_at)")
        conn.execute("""
            CREATE TABLE IF NOT EXISTS account_credentials (
                account_id TEXT PRIMARY KEY,
                provider TEXT NOT NULL,
                model TEXT NOT NULL,
                encrypted_api_key TEXT NOT NULL,
                updated_at TEXT NOT NULL
            )
        """)


@app.on_event("startup")
def on_startup() -> None:
    initialize_database()


def now_local() -> datetime:
    return datetime.now(timezone.utc).astimezone(LOCAL_TZ)


def iso(value: datetime) -> str:
    return value.isoformat()


def require_token(
    authorization: str | None = Header(default=None),
    maskun_token: str | None = Header(default=None, alias="X-Maskun-Token"),
) -> None:
    if not API_TOKEN:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Backend is not configured: set MASKUN_API_TOKEN.",
        )
    # Instabox private-port access uses Authorization: Bearer ibp_... at its
    # gateway. Android therefore sends the separate MasKun API secret in
    # X-Maskun-Token so both authentication layers can be enforced.
    valid_api_token = (
        maskun_token is not None and hmac.compare_digest(maskun_token, API_TOKEN)
    ) or (
        authorization is not None and hmac.compare_digest(authorization, f"Bearer {API_TOKEN}")
    )
    if not valid_api_token:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid or missing API token")


def active_session(conn: sqlite3.Connection) -> sqlite3.Row | None:
    return conn.execute(
        "SELECT * FROM usage_sessions WHERE state='active' ORDER BY started_at DESC LIMIT 1"
    ).fetchone()


def usage_for_day(conn: sqlite3.Connection, day: str, now: datetime) -> int:
    rows = conn.execute(
        "SELECT started_at, ended_at, consumed_seconds, state FROM usage_sessions WHERE local_day=?",
        (day,),
    ).fetchall()
    total = 0
    for row in rows:
        if row["state"] == "active":
            started = datetime.fromisoformat(row["started_at"])
            total += max(0, int((now - started).total_seconds()))
        else:
            total += int(row["consumed_seconds"])
    return total


def close_expired_session(conn: sqlite3.Connection, now: datetime) -> None:
    row = active_session(conn)
    if row is None:
        return
    started = datetime.fromisoformat(row["started_at"])
    elapsed = max(0, int((now - started).total_seconds()))
    started_local = started.astimezone(LOCAL_TZ)
    midnight = datetime.combine(started_local.date() + timedelta(days=1), datetime.min.time(), tzinfo=LOCAL_TZ)
    seconds_until_midnight = max(0, int((midnight - started_local).total_seconds()))
    used_before = usage_for_day(conn, row["local_day"], now)
    elapsed_today = min(elapsed, seconds_until_midnight)
    used_without_active = max(0, used_before - elapsed_today)
    remaining = max(0, DAILY_LIMIT_SECONDS - used_without_active)
    if elapsed >= seconds_until_midnight:
        conn.execute(
            "UPDATE usage_sessions SET ended_at=?, consumed_seconds=?, state='stopped' WHERE id=?",
            (iso(midnight), seconds_until_midnight, row["id"]),
        )
    elif elapsed_today >= remaining:
        end_time = started + timedelta(seconds=remaining)
        conn.execute(
            "UPDATE usage_sessions SET ended_at=?, consumed_seconds=?, state='expired' WHERE id=?",
            (iso(end_time), remaining, row["id"]),
        )


class UsageStart(BaseModel):
    client_label: str = Field(default="MasKun Android", max_length=80)


class AccountCredentialUpsert(BaseModel):
    provider: Literal["openai", "claude", "gemini", "deepseek"]
    model: str = Field(min_length=1, max_length=160)
    api_key: str = Field(min_length=8, max_length=4096)


class WorkerCredentialLookup(BaseModel):
    account_id: str = Field(min_length=1, max_length=120)


def credential_cipher():
    from cryptography.fernet import Fernet
    key = os.getenv("MASKUN_CREDENTIAL_ENCRYPTION_KEY", "").strip()
    if not key:
        raise HTTPException(status_code=503, detail="Credential encryption is not configured on VPS.")
    try:
        return Fernet(key.encode("ascii"))
    except (ValueError, TypeError):
        raise HTTPException(status_code=503, detail="Credential encryption key is invalid.")


class JobCreate(BaseModel):
    group_id: str = Field(min_length=1, max_length=120)
    account_id: str = Field(default="", max_length=120)
    job_type: Literal["api_task", "browser_session"] = "api_task"
    prompt: str = Field(min_length=1, max_length=30000)


@app.get("/health")
def health() -> dict:
    return {"status": "ok", "service": "maskun-vps", "version": APP_VERSION}


@app.get("/v1/status", dependencies=[Depends(require_token)])
def status_snapshot() -> dict:
    now = now_local()
    day = now.date().isoformat()
    with db() as conn:
        close_expired_session(conn, now)
        used = usage_for_day(conn, day, now)
        active = active_session(conn)
    return {
        "service": "maskun-vps",
        "version": APP_VERSION,
        "server_time": iso(now),
        "timezone": TIMEZONE_NAME,
        "backend_connected": True,
        "browser_worker": os.getenv("MASKUN_BROWSER_WORKER_STATUS", "available_if_configured"),
        "job_queue": "ready",
        "daily_limit_seconds": DAILY_LIMIT_SECONDS,
        "used_seconds_today": min(used, DAILY_LIMIT_SECONDS),
        "remaining_seconds_today": max(0, DAILY_LIMIT_SECONDS - used),
        "usage_active": active is not None,
        "usage_session_id": active["id"] if active else None,
    }


@app.post("/v1/usage/start", dependencies=[Depends(require_token)])
def start_usage(body: UsageStart) -> dict:
    now = now_local()
    day = now.date().isoformat()
    with db() as conn:
        close_expired_session(conn, now)
        existing = active_session(conn)
        if existing:
            return {"started": False, "reason": "already_active", "session_id": existing["id"]}
        used = usage_for_day(conn, day, now)
        remaining = max(0, DAILY_LIMIT_SECONDS - used)
        if remaining <= 0:
            raise HTTPException(status_code=409, detail="Daily VPS usage limit reached")
        session_id = secrets.token_urlsafe(18)
        conn.execute(
            "INSERT INTO usage_sessions(id, started_at, local_day, state) VALUES(?,?,?,'active')",
            (session_id, iso(now), day),
        )
    return {
        "started": True,
        "session_id": session_id,
        "started_at": iso(now),
        "remaining_seconds_today": remaining,
        "client_label": body.client_label,
    }


@app.post("/v1/usage/stop", dependencies=[Depends(require_token)])
def stop_usage() -> dict:
    now = now_local()
    with db() as conn:
        row = active_session(conn)
        if row is None:
            return {"stopped": False, "reason": "not_active"}
        started = datetime.fromisoformat(row["started_at"])
        elapsed = max(0, int((now - started).total_seconds()))
        conn.execute(
            "UPDATE usage_sessions SET ended_at=?, consumed_seconds=?, state='stopped' WHERE id=?",
            (iso(now), elapsed, row["id"]),
        )
        used = usage_for_day(conn, now.date().isoformat(), now)
    return {
        "stopped": True,
        "session_id": row["id"],
        "consumed_seconds": elapsed,
        "used_seconds_today": min(used, DAILY_LIMIT_SECONDS),
        "remaining_seconds_today": max(0, DAILY_LIMIT_SECONDS - used),
    }


@app.get("/v1/usage", dependencies=[Depends(require_token)])
def usage_status() -> dict:
    now = now_local()
    day = now.date().isoformat()
    with db() as conn:
        close_expired_session(conn, now)
        used = usage_for_day(conn, day, now)
        active = active_session(conn)
    return {
        "date": day,
        "timezone": TIMEZONE_NAME,
        "daily_limit_seconds": DAILY_LIMIT_SECONDS,
        "used_seconds": min(used, DAILY_LIMIT_SECONDS),
        "remaining_seconds": max(0, DAILY_LIMIT_SECONDS - used),
        "active": active is not None,
    }


@app.post("/v1/jobs", dependencies=[Depends(require_token)])
def create_job(body: JobCreate) -> dict:
    now = iso(now_local())
    job_id = secrets.token_urlsafe(18)
    with db() as conn:
        conn.execute(
            """INSERT INTO jobs
            (id, group_id, account_id, job_type, prompt, state, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, 'queued', ?, ?)""",
            (job_id, body.group_id, body.account_id, body.job_type, body.prompt, now, now),
        )
    return {"job_id": job_id, "state": "queued", "created_at": now}


@app.get("/v1/jobs", dependencies=[Depends(require_token)])
def list_jobs(state: str | None = None, limit: int = 50) -> dict:
    if state is not None and state not in {"queued", "running", "succeeded", "failed", "cancelled"}:
        raise HTTPException(status_code=400, detail="Invalid job state")
    limit = max(1, min(limit, 100))
    with db() as conn:
        if state:
            rows = conn.execute(
                "SELECT id, group_id, account_id, job_type, state, result, error, created_at, updated_at, attempts FROM jobs WHERE state=? ORDER BY created_at DESC LIMIT ?",
                (state, limit),
            ).fetchall()
        else:
            rows = conn.execute(
                "SELECT id, group_id, account_id, job_type, state, result, error, created_at, updated_at, attempts FROM jobs ORDER BY created_at DESC LIMIT ?",
                (limit,),
            ).fetchall()
    return {"jobs": [dict(row) for row in rows]}


@app.get("/v1/jobs/{job_id}", dependencies=[Depends(require_token)])
def get_job(job_id: str) -> dict:
    with db() as conn:
        row = conn.execute(
            "SELECT id, group_id, account_id, job_type, state, result, error, created_at, updated_at, attempts FROM jobs WHERE id=?",
            (job_id,),
        ).fetchone()
    if row is None:
        raise HTTPException(status_code=404, detail="Job not found")
    return dict(row)


@app.post("/v1/jobs/{job_id}/cancel", dependencies=[Depends(require_token)])
def cancel_job(job_id: str) -> dict:
    now = iso(now_local())
    with db() as conn:
        cur = conn.execute(
            "UPDATE jobs SET state='cancelled', updated_at=? WHERE id=? AND state='queued'",
            (now, job_id),
        )
        row = conn.execute("SELECT state FROM jobs WHERE id=?", (job_id,)).fetchone()
    if row is None:
        raise HTTPException(status_code=404, detail="Job not found")
    if cur.rowcount == 0 and row["state"] != "cancelled":
        raise HTTPException(status_code=409, detail="Only queued jobs can be cancelled")
    return {"job_id": job_id, "state": "cancelled"}



# Worker credentials are intentionally separate from the Android client token.
WORKER_TOKEN = os.getenv("MASKUN_WORKER_TOKEN", "").strip()
WORKER_LEASE_SECONDS = max(30, min(900, int(os.getenv("MASKUN_WORKER_LEASE_SECONDS", "120"))))


def require_worker_token(
    worker_token: str | None = Header(default=None, alias="X-Maskun-Worker-Token"),
) -> None:
    if not WORKER_TOKEN:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Worker is not configured: set MASKUN_WORKER_TOKEN.",
        )
    if worker_token is None or not hmac.compare_digest(worker_token, WORKER_TOKEN):
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid or missing worker token")


class WorkerIdentity(BaseModel):
    worker_id: str = Field(min_length=1, max_length=120)


class WorkerCompletion(WorkerIdentity):
    result: str = Field(default="", max_length=100000)
    error: str = Field(default="", max_length=4000)



@app.put("/v1/accounts/{account_id}/credentials", dependencies=[Depends(require_token)])
def upsert_account_credentials(account_id: str, body: AccountCredentialUpsert) -> dict:
    if not account_id.strip() or len(account_id) > 120:
        raise HTTPException(status_code=400, detail="Invalid account ID")
    encrypted = credential_cipher().encrypt(body.api_key.encode("utf-8")).decode("ascii")
    now = iso(now_local())
    with db() as conn:
        conn.execute(
            """INSERT INTO account_credentials(account_id, provider, model, encrypted_api_key, updated_at)
               VALUES (?, ?, ?, ?, ?)
               ON CONFLICT(account_id) DO UPDATE SET provider=excluded.provider,
               model=excluded.model, encrypted_api_key=excluded.encrypted_api_key,
               updated_at=excluded.updated_at""",
            (account_id, body.provider, body.model, encrypted, now),
        )
    return {"account_id": account_id, "provider": body.provider, "model": body.model, "synced": True}


@app.delete("/v1/accounts/{account_id}/credentials", dependencies=[Depends(require_token)])
def delete_account_credentials(account_id: str) -> dict:
    with db() as conn:
        conn.execute("DELETE FROM account_credentials WHERE account_id=?", (account_id,))
    return {"account_id": account_id, "deleted": True}


@app.post("/v1/worker/accounts/credential", dependencies=[Depends(require_worker_token)])
def worker_account_credential(body: WorkerCredentialLookup) -> dict:
    cipher = credential_cipher()
    with db() as conn:
        row = conn.execute(
            "SELECT provider, model, encrypted_api_key FROM account_credentials WHERE account_id=?",
            (body.account_id,),
        ).fetchone()
    if row is None:
        raise HTTPException(status_code=404, detail="Account API credential is not configured.")
    try:
        api_key = cipher.decrypt(row["encrypted_api_key"].encode("ascii")).decode("utf-8")
    except Exception:
        raise HTTPException(status_code=500, detail="Stored account credential could not be decrypted.")
    return {"provider": row["provider"], "model": row["model"], "api_key": api_key}

@app.post("/v1/worker/jobs/claim", dependencies=[Depends(require_worker_token)])
def claim_worker_job(body: WorkerIdentity) -> dict:
    now = now_local()
    lease_until = now + timedelta(seconds=WORKER_LEASE_SECONDS)
    with db() as conn:
        # Reclaim expired API jobs after a worker crash. Browser jobs are never
        # claimed by this API worker; they require a separately approved adapter.
        conn.execute("BEGIN IMMEDIATE")
        row = conn.execute(
            """SELECT * FROM jobs
               WHERE job_type='api_task'
                 AND (state='queued' OR (state='running' AND lease_until IS NOT NULL AND lease_until < ?))
               ORDER BY created_at ASC LIMIT 1""",
            (iso(now),),
        ).fetchone()
        if row is None:
            return {"claimed": False, "retry_after_seconds": 5}
        conn.execute(
            """UPDATE jobs SET state='running', claimed_by=?, lease_until=?,
               attempts=attempts+1, updated_at=? WHERE id=?""",
            (body.worker_id, iso(lease_until), iso(now), row["id"]),
        )
        attempts = int(row["attempts"]) + 1
    return {
        "claimed": True,
        "job": {
            "job_id": row["id"],
            "group_id": row["group_id"],
            "account_id": row["account_id"],
            "job_type": row["job_type"],
            "prompt": row["prompt"],
            "attempt": attempts,
            "lease_until": iso(lease_until),
        },
    }


@app.post("/v1/worker/jobs/{job_id}/heartbeat", dependencies=[Depends(require_worker_token)])
def heartbeat_worker_job(job_id: str, body: WorkerIdentity) -> dict:
    now = now_local()
    lease_until = now + timedelta(seconds=WORKER_LEASE_SECONDS)
    with db() as conn:
        cur = conn.execute(
            """UPDATE jobs SET lease_until=?, updated_at=?
               WHERE id=? AND state='running' AND claimed_by=?""",
            (iso(lease_until), iso(now), job_id, body.worker_id),
        )
    if cur.rowcount != 1:
        raise HTTPException(status_code=409, detail="Job is not owned by this worker or is no longer running")
    return {"job_id": job_id, "lease_until": iso(lease_until)}


@app.post("/v1/worker/jobs/{job_id}/complete", dependencies=[Depends(require_worker_token)])
def complete_worker_job(job_id: str, body: WorkerCompletion) -> dict:
    now = iso(now_local())
    succeeded = not body.error.strip()
    with db() as conn:
        cur = conn.execute(
            """UPDATE jobs SET state=?, result=?, error=?, lease_until=NULL, updated_at=?
               WHERE id=? AND state='running' AND claimed_by=?""",
            ("succeeded" if succeeded else "failed", body.result, body.error, now, job_id, body.worker_id),
        )
    if cur.rowcount != 1:
        raise HTTPException(status_code=409, detail="Job is not owned by this worker or is no longer running")
    return {"job_id": job_id, "state": "succeeded" if succeeded else "failed", "updated_at": now}


@app.post("/v1/browser-worker/jobs/claim", dependencies=[Depends(require_worker_token)])
def claim_browser_job(body: WorkerIdentity) -> dict:
    """Claim one browser session job for the isolated Playwright worker."""
    now = now_local()
    lease_until = now + timedelta(seconds=WORKER_LEASE_SECONDS)
    with db() as conn:
        conn.execute("BEGIN IMMEDIATE")
        row = conn.execute(
            """SELECT * FROM jobs
               WHERE job_type='browser_session'
                 AND (state='queued' OR (state='running' AND lease_until IS NOT NULL AND lease_until < ?))
               ORDER BY created_at ASC LIMIT 1""",
            (iso(now),),
        ).fetchone()
        if row is None:
            return {"claimed": False, "retry_after_seconds": 5}
        conn.execute(
            """UPDATE jobs SET state='running', claimed_by=?, lease_until=?,
               attempts=attempts+1, updated_at=? WHERE id=?""",
            (body.worker_id, iso(lease_until), iso(now), row["id"]),
        )
        attempts = int(row["attempts"]) + 1
    return {
        "claimed": True,
        "job": {
            "job_id": row["id"],
            "group_id": row["group_id"],
            "account_id": row["account_id"],
            "job_type": row["job_type"],
            "prompt": row["prompt"],
            "attempt": attempts,
            "lease_until": iso(lease_until),
        },
    }
