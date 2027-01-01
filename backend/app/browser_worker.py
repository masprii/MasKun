"""Isolated Playwright worker for explicitly allowlisted browser-session jobs.

Jobs contain a small JSON action list. Profiles are persisted per account ID.
This worker does not bypass login, MFA, CAPTCHA, paywalls, or provider controls.
"""
from __future__ import annotations

import hashlib
import json
import os
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path
from typing import Any
from urllib.parse import urlparse

from playwright.sync_api import sync_playwright

BACKEND_URL = os.getenv("MASKUN_WORKER_BACKEND_URL", "http://maskun-backend:8000").rstrip("/")
WORKER_TOKEN = os.getenv("MASKUN_WORKER_TOKEN", "").strip()
WORKER_ID = os.getenv("MASKUN_BROWSER_WORKER_ID", f"browser-{uuid.uuid4().hex[:10]}")
POLL_SECONDS = max(2, min(60, int(os.getenv("MASKUN_WORKER_POLL_SECONDS", "5"))))
PROFILE_ROOT = Path(os.getenv("MASKUN_BROWSER_PROFILE_DIR", "/browser-profiles"))
ALLOWED_HOSTS = {
    host.strip().lower().removeprefix("*.").rstrip(".")
    for host in os.getenv("MASKUN_BROWSER_ALLOWED_HOSTS", "").split(",")
    if host.strip()
}
MAX_ACTIONS = 20
MAX_RESULT_CHARS = 12000


def _request(url: str, payload: dict[str, Any]) -> dict[str, Any]:
    request = urllib.request.Request(
        url, data=json.dumps(payload).encode("utf-8"), method="POST"
    )
    request.add_header("Content-Type", "application/json")
    request.add_header("X-Maskun-Worker-Token", WORKER_TOKEN)
    try:
        with urllib.request.urlopen(request, timeout=100) as response:
            return json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace")[:1000]
        raise RuntimeError(f"HTTP {exc.code}: {detail}") from exc


def host_allowed(url: str) -> bool:
    parsed = urlparse(url)
    host = (parsed.hostname or "").lower().rstrip(".")
    return parsed.scheme == "https" and bool(host) and any(
        host == allowed or host.endswith("." + allowed) for allowed in ALLOWED_HOSTS
    )


def parse_actions(raw: str) -> list[dict[str, Any]]:
    try:
        data = json.loads(raw)
    except json.JSONDecodeError as exc:
        raise RuntimeError("Instruksi browser harus berupa JSON action list yang valid.") from exc
    if not isinstance(data, list) or not data or len(data) > MAX_ACTIONS:
        raise RuntimeError(f"Jumlah action harus 1 sampai {MAX_ACTIONS}.")
    allowed = {"navigate", "click", "fill", "press", "visible_text"}
    for action in data:
        if not isinstance(action, dict) or action.get("type") not in allowed:
            raise RuntimeError("Tipe action browser tidak dikenal.")
        if action["type"] == "navigate" and not host_allowed(str(action.get("url", ""))):
            raise RuntimeError("Navigasi ditolak: hostname tidak ada di allowlist HTTPS.")
        if action["type"] in {"click", "fill", "press"} and not str(action.get("selector", "")).strip():
            raise RuntimeError("Selector wajib diisi untuk action ini.")
        if action["type"] == "fill" and "value" not in action:
            raise RuntimeError("Action fill membutuhkan value.")
    return data


def run_actions(account_id: str, raw_actions: str) -> str:
    if not ALLOWED_HOSTS:
        raise RuntimeError("Browser worker belum diaktifkan: MASKUN_BROWSER_ALLOWED_HOSTS masih kosong.")
    if not account_id.strip():
        raise RuntimeError("Browser job harus terhubung ke account_id.")
    actions = parse_actions(raw_actions)
    profile_key = hashlib.sha256(account_id.encode("utf-8")).hexdigest()
    profile_dir = PROFILE_ROOT / profile_key
    profile_dir.mkdir(parents=True, exist_ok=True)
    output: list[str] = []
    with sync_playwright() as playwright:
        context = playwright.chromium.launch_persistent_context(
            user_data_dir=str(profile_dir),
            headless=True,
            args=["--no-sandbox"],
            viewport={"width": 1280, "height": 800},
        )
        try:
            context.route(\n                "**/*",\n                lambda route: route.continue_() if host_allowed(route.request.url) else route.abort(),\n            )\n            page = context.pages[0] if context.pages else context.new_page()
            for index, action in enumerate(actions, start=1):
                kind = action["type"]
                if kind == "navigate":
                    page.goto(action["url"], wait_until="domcontentloaded", timeout=45000)
                elif kind == "click":
                    page.locator(action["selector"]).first.click(timeout=15000)
                elif kind == "fill":
                    page.locator(action["selector"]).first.fill(str(action["value"]), timeout=15000)
                elif kind == "press":
                    page.locator(action["selector"]).first.press(str(action.get("key", "Enter")), timeout=15000)
                elif kind == "visible_text":
                    output.append(page.locator("body").inner_text(timeout=10000)[:MAX_RESULT_CHARS])
                if page.url and not host_allowed(page.url):
                    raise RuntimeError("Navigasi lintas-domain dihentikan karena tujuan tidak diizinkan.")
                output.append(f"Action {index}/{len(actions)}: {kind} selesai; halaman={page.url[:300]}")
        finally:
            context.close()
    return "\n".join(output)[-MAX_RESULT_CHARS:]


def process_one() -> bool:
    claimed = _request(
        f"{BACKEND_URL}/v1/browser-worker/jobs/claim", {"worker_id": WORKER_ID}
    )
    if not claimed.get("claimed"):
        return False
    job = claimed["job"]
    job_id = str(job["job_id"])
    try:
        result = run_actions(str(job.get("account_id", "")), str(job["prompt"]))
        completion = {"worker_id": WORKER_ID, "result": result}
    except Exception as exc:
        completion = {"worker_id": WORKER_ID, "error": str(exc)[:4000]}
    _request(f"{BACKEND_URL}/v1/worker/jobs/{job_id}/complete", completion)
    return True


def main() -> None:
    if not WORKER_TOKEN:
        raise SystemExit("MASKUN_WORKER_TOKEN wajib diatur.")
    PROFILE_ROOT.mkdir(parents=True, exist_ok=True)
    while True:
        try:
            if not process_one():
                time.sleep(POLL_SECONDS)
        except KeyboardInterrupt:
            break
        except (OSError, RuntimeError, ValueError, KeyError) as exc:
            print(f"MasKun browser worker: {exc}", flush=True)
            time.sleep(POLL_SECONDS)


if __name__ == "__main__":
    main()
