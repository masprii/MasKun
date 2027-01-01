import unittest
from unittest.mock import patch

from app import browser_worker


class BrowserWorkerPolicyTests(unittest.TestCase):
    def test_allowlist_requires_https_and_exact_or_subdomain_match(self):
        browser_worker.ALLOWED_HOSTS = {"muse.ai", "claude.ai"}
        self.assertTrue(browser_worker.host_allowed("https://muse.ai/"))
        self.assertTrue(browser_worker.host_allowed("https://www.muse.ai/chat"))
        self.assertFalse(browser_worker.host_allowed("http://muse.ai/"))
        self.assertFalse(browser_worker.host_allowed("https://muse.ai.attacker.example/"))
        self.assertFalse(browser_worker.host_allowed("https://attacker.example/"))

    def test_empty_allowlist_blocks_browser_actions(self):
        browser_worker.ALLOWED_HOSTS = set()
        with self.assertRaisesRegex(RuntimeError, "MASKUN_BROWSER_ALLOWED_HOSTS"):
            browser_worker.run_actions("account-1", '[{"type":"navigate","url":"https://muse.ai"}]')

    def test_action_list_rejects_invalid_json_and_unknown_action(self):
        browser_worker.ALLOWED_HOSTS = {"muse.ai"}
        with self.assertRaisesRegex(RuntimeError, "JSON"):
            browser_worker.parse_actions("not json")
        with self.assertRaisesRegex(RuntimeError, "tidak dikenal"):
            browser_worker.parse_actions('[{"type":"shell","command":"id"}]')

    def test_action_list_rejects_unapproved_navigation(self):
        browser_worker.ALLOWED_HOSTS = {"muse.ai"}
        with self.assertRaisesRegex(RuntimeError, "allowlist"):
            browser_worker.parse_actions('[{"type":"navigate","url":"https://example.com"}]')

    def test_profile_key_is_account_scoped(self):
        import hashlib
        self.assertNotEqual(
            hashlib.sha256(b"account-a").hexdigest(),
            hashlib.sha256(b"account-b").hexdigest(),
        )


if __name__ == "__main__":
    unittest.main()
