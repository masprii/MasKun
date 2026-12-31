import os
import tempfile
import unittest
from pathlib import Path

TEMP_DATA = tempfile.TemporaryDirectory()
os.environ["MASKUN_DATA_DIR"] = TEMP_DATA.name
os.environ["MASKUN_API_TOKEN"] = "test-maskun-token"\nos.environ["MASKUN_WORKER_TOKEN"] = "test-worker-token"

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


if __name__ == "__main__":
    unittest.main()
