import os
import tempfile
import unittest
from pathlib import Path

TEMP_DATA = tempfile.TemporaryDirectory()
os.environ["MASKUN_DATA_DIR"] = TEMP_DATA.name
os.environ["MASKUN_API_TOKEN"] = "test-maskun-token"
os.environ["MASKUN_WORKER_TOKEN"] = "test-worker-token"
from cryptography.fernet import Fernet
os.environ["MASKUN_CREDENTIAL_ENCRYPTION_KEY"] = Fernet.generate_key().decode("ascii")

from fastapi.testclient import TestClient
from app.main import app


class JobQueueApiTests(unittest.TestCase):
    def setUp(self):
        self.client_context = TestClient(app)
        self.client = self.client_context.__enter__()
        self.headers = {"Authorization": "Bearer test-maskun-token"}

    def tearDown(self):
        self.client_context.__exit__(None, None, None)

    def test_private_job_routes_require_token(self):
        response = self.client.get("/v1/jobs")
        self.assertEqual(response.status_code, 401)

    def test_create_list_and_cancel_job(self):
        created = self.client.post(
            "/v1/jobs",
            headers=self.headers,
            json={
                "group_id": "group-test",
                "account_id": "account-test",
                "job_type": "api_task",
                "prompt": "Summarize the project status",
            },
        )
        self.assertEqual(created.status_code, 200)
        job_id = created.json()["job_id"]
        self.assertEqual(created.json()["state"], "queued")

        listed = self.client.get("/v1/jobs?state=queued", headers=self.headers)
        self.assertEqual(listed.status_code, 200)
        self.assertTrue(any(job["id"] == job_id for job in listed.json()["jobs"]))

        cancelled = self.client.post(f"/v1/jobs/{job_id}/cancel", headers=self.headers)
        self.assertEqual(cancelled.status_code, 200)
        self.assertEqual(cancelled.json()["state"], "cancelled")

        inspected = self.client.get(f"/v1/jobs/{job_id}", headers=self.headers)
        self.assertEqual(inspected.status_code, 200)
        self.assertEqual(inspected.json()["state"], "cancelled")

    def test_invalid_job_type_is_rejected(self):
        response = self.client.post(
            "/v1/jobs",
            headers=self.headers,
            json={"group_id": "group-test", "job_type": "shell_command", "prompt": "x"},
        )
        self.assertEqual(response.status_code, 422)


    def test_worker_claim_heartbeat_and_complete(self):
        created = self.client.post(
            "/v1/jobs", headers=self.headers,
            json={"group_id": "worker-group", "account_id": "api-account",
                  "job_type": "api_task", "prompt": "Prepare a concise summary"},
        )
        self.assertEqual(created.status_code, 200)
        job_id = created.json()["job_id"]
        worker_headers = {"X-Maskun-Worker-Token": "test-worker-token"}

        denied = self.client.post("/v1/worker/jobs/claim", json={"worker_id": "worker-1"})
        self.assertEqual(denied.status_code, 401)

        claimed = self.client.post(
            "/v1/worker/jobs/claim", headers=worker_headers,
            json={"worker_id": "worker-1"},
        )
        self.assertEqual(claimed.status_code, 200)
        self.assertTrue(claimed.json()["claimed"])
        self.assertEqual(claimed.json()["job"]["job_id"], job_id)

        heartbeat = self.client.post(
            f"/v1/worker/jobs/{job_id}/heartbeat", headers=worker_headers,
            json={"worker_id": "worker-1"},
        )
        self.assertEqual(heartbeat.status_code, 200)

        wrong_owner = self.client.post(
            f"/v1/worker/jobs/{job_id}/complete", headers=worker_headers,
            json={"worker_id": "worker-2", "result": "Not allowed"},
        )
        self.assertEqual(wrong_owner.status_code, 409)

        completed = self.client.post(
            f"/v1/worker/jobs/{job_id}/complete", headers=worker_headers,
            json={"worker_id": "worker-1", "result": "Summary ready"},
        )
        self.assertEqual(completed.status_code, 200)
        self.assertEqual(completed.json()["state"], "succeeded")
        inspected = self.client.get(f"/v1/jobs/{job_id}", headers=self.headers)
        self.assertEqual(inspected.json()["result"], "Summary ready")

    def test_worker_does_not_claim_browser_session_jobs(self):
        created = self.client.post(
            "/v1/jobs", headers=self.headers,
            json={"group_id": "browser-group", "job_type": "browser_session",
                  "prompt": "Open approved interactive session"},
        )
        self.assertEqual(created.status_code, 200)
        claimed = self.client.post(
            "/v1/worker/jobs/claim",
            headers={"X-Maskun-Worker-Token": "test-worker-token"},
            json={"worker_id": "worker-1"},
        )
        self.assertEqual(claimed.status_code, 200)
        self.assertFalse(claimed.json()["claimed"])


    def test_account_credentials_are_encrypted_and_worker_only(self):
        headers = {"Authorization": "Bearer test-maskun-token"}
        payload = {"provider": "openai", "model": "gpt-4.1-mini", "api_key": "test-provider-secret-key"}
        denied = self.client.put("/v1/accounts/acc-1/credentials", json=payload)
        self.assertEqual(denied.status_code, 401)

        saved = self.client.put("/v1/accounts/acc-1/credentials", headers=headers, json=payload)
        self.assertEqual(saved.status_code, 200)
        self.assertTrue(saved.json()["synced"])

        from app.main import db
        with db() as conn:
            row = conn.execute("SELECT encrypted_api_key FROM account_credentials WHERE account_id=?", ("acc-1",)).fetchone()
        self.assertNotEqual(row["encrypted_api_key"], payload["api_key"])
        self.assertNotIn(payload["api_key"], row["encrypted_api_key"])

        worker_headers = {"X-Maskun-Worker-Token": "test-worker-token"}
        denied_worker = self.client.post("/v1/worker/accounts/credential", json={"account_id": "acc-1"})
        self.assertEqual(denied_worker.status_code, 401)
        fetched = self.client.post("/v1/worker/accounts/credential", headers=worker_headers,
                                   json={"account_id": "acc-1"})
        self.assertEqual(fetched.status_code, 200)
        self.assertEqual(fetched.json()["api_key"], payload["api_key"])
        self.assertEqual(fetched.json()["provider"], "openai")

        deleted = self.client.delete("/v1/accounts/acc-1/credentials", headers=headers)
        self.assertEqual(deleted.status_code, 200)
        missing = self.client.post("/v1/worker/accounts/credential", headers=worker_headers,
                                   json={"account_id": "acc-1"})
        self.assertEqual(missing.status_code, 404)


if __name__ == "__main__":
    unittest.main()
