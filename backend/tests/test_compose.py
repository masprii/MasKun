import unittest
from pathlib import Path

import yaml


class ComposeConfigurationTests(unittest.TestCase):
    def test_api_worker_is_a_service_and_waits_for_backend_health(self):
        config_path = Path(__file__).resolve().parents[1] / "docker-compose.yml"
        config = yaml.safe_load(config_path.read_text(encoding="utf-8"))
        services = config["services"]
        self.assertIn("maskun-backend", services)
        self.assertIn("maskun-api-worker", services)
        worker = services["maskun-api-worker"]
        self.assertEqual(worker["command"], ["python", "-m", "app.worker"])
        self.assertEqual(
            worker["depends_on"]["maskun-backend"]["condition"],
            "service_healthy",
        )
        self.assertIn("maskun-data", config["volumes"])


if __name__ == "__main__":
    unittest.main()
