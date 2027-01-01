import unittest
from unittest.mock import patch

from app import worker


class WorkerProviderAdapterTests(unittest.TestCase):
    @patch("app.worker._request")
    def test_openai_responses_adapter(self, request):
        request.return_value = {"output_text": "OpenAI result"}
        result = worker.generate(
            {"provider": "openai", "api_key": "secret", "model": "gpt-4.1-mini"},
            "Summarize this",
        )
        self.assertEqual(result, "OpenAI result")
        self.assertEqual(request.call_args.args[0], "https://api.openai.com/v1/responses")

    @patch("app.worker._request")
    def test_claude_messages_adapter(self, request):
        request.return_value = {"content": [{"type": "text", "text": "Claude result"}]}
        result = worker.generate(
            {"provider": "claude", "api_key": "secret", "model": "claude-model"},
            "Summarize this",
        )
        self.assertEqual(result, "Claude result")
        self.assertEqual(request.call_args.args[1]["max_tokens"], 3000)

    @patch("app.worker._request")
    def test_gemini_adapter(self, request):
        request.return_value = {"candidates": [{"content": {"parts": [{"text": "Gemini result"}]}}]}
        result = worker.generate(
            {"provider": "gemini", "api_key": "secret", "model": "gemini-model"},
            "Summarize this",
        )
        self.assertEqual(result, "Gemini result")

    @patch("app.worker._request")
    def test_deepseek_adapter(self, request):
        request.return_value = {"choices": [{"message": {"content": "DeepSeek result"}}]}
        result = worker.generate(
            {"provider": "deepseek", "api_key": "secret", "model": "deepseek-model"},
            "Summarize this",
        )
        self.assertEqual(result, "DeepSeek result")

    def test_missing_key_or_model_is_rejected(self):
        with self.assertRaisesRegex(RuntimeError, "api_key and model"):
            worker.generate({"provider": "openai", "api_key": "", "model": ""}, "hello")

    def test_unknown_provider_is_rejected(self):
        with self.assertRaisesRegex(RuntimeError, "tidak didukung"):
            worker.generate({"provider": "other", "api_key": "secret", "model": "model"}, "hello")


    @patch("app.worker.urllib.request.urlopen")
    def test_worker_fetches_account_credentials_from_backend(self, urlopen):
        import json
        from unittest.mock import MagicMock
        response = MagicMock()
        response.__enter__.return_value.read.return_value = json.dumps({
            "provider": "openai", "model": "gpt-4.1-mini", "api_key": "private-key"
        }).encode("utf-8")
        urlopen.return_value = response
        account = worker.fetch_account_credentials("account-42")
        self.assertEqual(account["provider"], "openai")
        self.assertEqual(account["api_key"], "private-key")
        request = urlopen.call_args.args[0]
        self.assertTrue(request.full_url.endswith("/v1/worker/accounts/credential"))
        self.assertEqual(request.get_header("X-maskun-worker-token"), worker.WORKER_TOKEN)


if __name__ == "__main__":
    unittest.main()
