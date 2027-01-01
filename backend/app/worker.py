"""MasKun VPS API worker.

Executes only official provider API requests. It never automates consumer browser
sessions or reads credentials from job payloads.
"""
from __future__ import annotations

import json
import os
import socket
import time
import urllib.error
import urllib.request
import uuid
from typing import Any

BACKEND_URL = os.getenv("MASKUN_WORKER_BACKEND_URL", "http://maskun-backend:8000").rstrip("/")
WORKER_TOKEN = os.getenv("MASKUN_WORKER_TOKEN", "").strip()
WORKER_ID = os.getenv("MASKUN_WORKER_ID", f"worker-{uuid.uuid4().hex[:10]}")
POLL_SECONDS = max(2, min(60, int(os.getenv("MASKUN_WORKER_POLL_SECONDS", "5"))))



def _request(url: str, payload: dict[str, Any], headers: dict[str, str] | None = None) -> dict[str, Any]:
    data = json.dumps(payload).encode("utf-8")
    request = urllib.request.Request(url, data=data, method="POST")
    request.add_header("Content-Type", "application/json")
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    try:
        with urllib.request.urlopen(request, timeout=100) as response:
            return json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace")[:1500]
        raise RuntimeError(f"HTTP {exc.code}: {detail}") from exc


def fetch_account_credentials(account_id: str) -> dict[str, str]:
    if not account_id.strip():
        raise RuntimeError("Job tidak memiliki account_id.")
    request = urllib.request.Request(
        f"{BACKEND_URL}/v1/worker/accounts/credential",
        data=json.dumps({"account_id": account_id}).encode("utf-8"),
        method="POST",
        headers={"Content-Type": "application/json", "X-Maskun-Worker-Token": WORKER_TOKEN},
    )
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace")[:500]
        raise RuntimeError(f"Kredensial akun tidak tersedia (HTTP {exc.code}): {detail}") from exc


def generate(account: dict[str, str], prompt: str) -> str:
    provider = account.get("provider", "").strip().lower()
    api_key = account.get("api_key", "").strip()
    model = account.get("model", "").strip()
    if not api_key or not model:
        raise RuntimeError("Worker credential requires api_key and model.")
    if provider == "openai":
        data = _request("https://api.openai.com/v1/responses", {"model": model, "input": prompt},
                        {"Authorization": f"Bearer {api_key}"})
        if data.get("output_text"):
            return str(data["output_text"]).strip()
        chunks: list[str] = []
        for item in data.get("output", []):
            for part in item.get("content", []):
                if part.get("type") == "output_text":
                    chunks.append(str(part.get("text", "")))
        return "\n".join(chunks).strip() or "Model tidak mengembalikan teks."
    if provider == "claude":
        data = _request("https://api.anthropic.com/v1/messages",
                        {"model": model, "max_tokens": 3000,
                         "messages": [{"role": "user", "content": prompt}]},
                        {"x-api-key": api_key, "anthropic-version": "2023-06-01"})
        return "\n".join(str(x.get("text", "")) for x in data.get("content", [])
                          if x.get("type") == "text").strip() or "Model tidak mengembalikan teks."
    if provider == "gemini":
        data = _request(
            f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={api_key}",
            {"contents": [{"parts": [{"text": prompt}]}]},
        )
        parts = data.get("candidates", [{}])[0].get("content", {}).get("parts", [])
        return "".join(str(x.get("text", "")) for x in parts).strip() or "Model tidak mengembalikan teks."
    if provider == "deepseek":
        data = _request("https://api.deepseek.com/chat/completions",
                        {"model": model, "max_tokens": 3000,
                         "messages": [{"role": "user", "content": prompt}]},
                        {"Authorization": f"Bearer {api_key}"})
        return str(data.get("choices", [{}])[0].get("message", {}).get("content", "")).strip() or "Model tidak mengembalikan teks."
    raise RuntimeError(f"Provider API tidak didukung worker: {provider or 'kosong'}")


def process_one() -> bool:
    claimed = _request(f"{BACKEND_URL}/v1/worker/jobs/claim", {"worker_id": WORKER_ID},
                       {"X-Maskun-Worker-Token": WORKER_TOKEN})
    if not claimed.get("claimed"):
        return False
    job = claimed["job"]
    job_id = str(job["job_id"])
    try:
        account = fetch_account_credentials(str(job.get("account_id", "")))
        if account.get("provider", "").lower() not in {"openai", "claude", "gemini", "deepseek"}:
            raise RuntimeError("Provider ini belum didukung oleh worker API.")
        result = generate(account, str(job["prompt"]))
        completion = {"worker_id": WORKER_ID, "result": result}
    except Exception as exc:
        completion = {"worker_id": WORKER_ID, "error": str(exc)[:4000]}
    _request(f"{BACKEND_URL}/v1/worker/jobs/{job_id}/complete", completion,
             {"X-Maskun-Worker-Token": WORKER_TOKEN})
    return True


def main() -> None:
    if not WORKER_TOKEN:
        raise SystemExit("MASKUN_WORKER_TOKEN wajib diatur.")
    while True:
        try:
            did_work = process_one()
            if not did_work:
                time.sleep(POLL_SECONDS)
        except KeyboardInterrupt:
            break
        except (OSError, RuntimeError, ValueError, KeyError) as exc:
            print(f"MasKun worker: {exc}", flush=True)
            time.sleep(POLL_SECONDS)


if __name__ == "__main__":
    main()
