import unittest
from pathlib import Path

import yaml


class ComposeConfigurationTests(unittest.TestCase):
    def test_workers_are_services_and_wait_for_backend_health(self):
        config_path = Path(__file__).resolve().parents[1] / "docker-compose.yml"
        config = yaml.safe_load(config_path.read_text(encoding="utf-8"))
        services = config["services"]
        self.assertIn("maskun-backend", services)
        self.assertIn("maskun-api-worker", services)
        self.assertIn("maskun-browser-worker", services)
        api_worker = services["maskun-api-worker"]
        self.assertEqual(api_worker["command"], ["python", "-m", "app.worker"])
        browser = services["maskun-browser-worker"]
        self.assertEqual(browser["command"], ["python", "-m", "app.browser_worker"])
        self.assertEqual(
            browser["depends_on"]["maskun-backend"]["condition"],
            "service_healthy",
        )
        self.assertTrue(any(volume.startswith("maskun-browser-profiles:") for volume in browser["volumes"]))
        self.assertIn("maskun-browser-profiles", config["volumes"])
        self.assertIn("maskun-data", config["volumes"])


if __name__ == "__main__":
    unittest.main()
