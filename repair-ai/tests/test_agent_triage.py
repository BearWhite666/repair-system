import io
import json
import unittest
import urllib.error

from evaluate import evaluate, load_cases, response
from repair_ai.service.agent.triage import ENDPOINT, UNKNOWN, EmergencyAgent, NoRedirect, Signal


class AgentTest(unittest.TestCase):
    def setUp(self):
        self.signal = Signal.from_json(
            {
                "category": "照明故障",
                "siteOptions": ["回电 010-12345678"],
                "description": "灯管不亮，回电 １３８００１３８０００，邮箱 test@example.com。",
            }
        )

    def test_minimal_redacted_input_and_output(self):
        def inspect(request, timeout):
            self.assertEqual(request.full_url, ENDPOINT)
            self.assertEqual(request.get_method(), "POST")
            self.assertEqual(timeout, 8)
            payload = json.loads(request.data)
            self.assertEqual(payload["model"], "deepseek-flash")
            self.assertEqual(payload["thinking"], {"type": "disabled"})
            self.assertEqual(payload["response_format"], {"type": "json_object"})
            supplied = json.loads(payload["messages"][1]["content"])
            self.assertEqual(
                supplied,
                {
                    "category": "照明故障",
                    "siteOptions": ["回电 [号码已隐去]"],
                    "description": "灯管不亮,回电 [号码已隐去],邮箱 [邮箱已隐去]。",
                },
            )
            return response("REVIEW", "灯管不亮，请联系 13800138000")

        result = EmergencyAgent("fake", transport=inspect).classify(self.signal)
        self.assertEqual(result.route()["route"], "REVIEW")
        self.assertNotIn("13800138000", result.prediction["summary"])
        with self.assertRaises(ValueError):
            Signal.from_json({**self.signal.payload(), "employeeNo": "test"})

    def test_incomplete_invalid_and_timeout_are_not_low_risk(self):
        for body, status in [
            (response("REVIEW", UNKNOWN), "uncertain"),
            (response("HAZARD", UNKNOWN), "invalid"),
            (response("HAZARD", ""), "invalid"),
            (response("HAZARD", "长" * 501), "invalid"),
            (response("HAZARD", "截断", "length"), "invalid"),
            (response("ALERT", "非法枚举"), "invalid"),
            (b"not JSON", "invalid"),
            (b'{"choices": [], "choices": []}', "invalid"),
            (b"[" * 2000 + b"]" * 2000, "invalid"),
        ]:
            with self.subTest(status=status, body=body[:60]):
                result = EmergencyAgent("fake", transport=lambda *_: body).classify(self.signal)
                self.assertEqual(result.status, status)
                self.assertEqual(result.route()["route"], "NEEDS_REVIEW")

        def timeout(*_):
            raise TimeoutError

        result = EmergencyAgent("fake", transport=timeout).classify(self.signal)
        self.assertEqual(result.status, "timeout")
        self.assertEqual(result.route()["route"], "NEEDS_REVIEW")

    def test_http_errors_do_not_expose_response_or_follow_redirects(self):
        def rejected(request, _timeout):
            raise urllib.error.HTTPError(
                request.full_url, 429, "throttle", None, io.BytesIO(b"private response")
            )

        result = EmergencyAgent("fake", transport=rejected).classify(self.signal)
        self.assertEqual(result.http_status, 429)
        self.assertEqual(result.route()["route"], "NEEDS_REVIEW")
        self.assertNotIn("private response", str(result))
        self.assertIsNone(
            NoRedirect().redirect_request(None, None, 307, "", {}, "https://other.invalid")
        )

    def test_hazard_calls_provider_once_and_transmits_only_allowed_fields(self):
        calls = []

        def mock_transport(request, _timeout):
            calls.append(json.loads(json.loads(request.data)["messages"][1]["content"]))
            return response("HAZARD", "模拟险情")

        decision = EmergencyAgent("fake", transport=mock_transport).classify(self.signal)
        self.assertEqual(decision.route()["route"], "ALERT")
        self.assertEqual(calls, [self.signal.payload()])

    def test_expired_graph_does_not_call_provider(self):
        def unexpected_call(*_):
            self.fail("expired request must not invoke the provider")

        agent = EmergencyAgent("fake", transport=unexpected_call)
        self.assertEqual(agent._run(self.signal, 0).route()["route"], "NEEDS_REVIEW")

    def test_offline_corpus_validates_all_requests_and_deduplicates(self):
        cases, _digest = load_cases()
        report, real_calls, mocked_calls, stopped = evaluate(cases)
        replays = [row for row in report if row["status"] == "duplicate"]
        by_id = {row["id"]: row for row in report}
        self.assertEqual(real_calls, 0)
        self.assertEqual(len(report), len(cases))
        self.assertEqual(mocked_calls, len(cases) - len(replays))
        self.assertIsNone(stopped)
        self.assertTrue(all(row["matchesExpected"] for row in report))
        for row in replays:
            self.assertIs(row["actual"], by_id[row["duplicateOf"]]["actual"])


if __name__ == "__main__":
    unittest.main()
