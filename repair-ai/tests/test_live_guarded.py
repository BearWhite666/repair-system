"""Guarded live entrypoint tests always inject a fake provider."""

import io
import json
from urllib.error import HTTPError

import pytest

from evaluate import load_cases, response
from evaluate_live_guarded import run
from repair_ai.config.settings import DeepSeekSettings

pytestmark = pytest.mark.contract
KEY = "synthetic-local-key"


def guarded_run(tmp_path, *, exceptions=None, overrides=None, name="report.json", config=None):
    cases, digest = load_cases()
    live = [r for r in cases if not r.get("transport")]
    calls = []
    exceptions = exceptions or {}
    overrides = overrides or {}

    def fake(request, timeout):
        case = live[len(calls)]
        calls.append(case["id"])
        assert timeout == 8
        assert request.get_header("Authorization") == f"Bearer {KEY}"
        payload = json.loads(request.data)
        assert set(json.loads(payload["messages"][1]["content"])) == {
            "category",
            "siteOptions",
            "description",
        }
        if case["id"] in exceptions:
            raise exceptions[case["id"]]
        label = case["expected"]["outcome"]
        content = overrides.get(case["id"])
        if content is None:
            content = response(
                "HAZARD" if label == "ALERT" else "REVIEW",
                "无法判断，待核查" if label == "UNKNOWN" else "模拟真实结果",
            )
        try:
            envelope = json.loads(content)
        except ValueError:
            return content
        envelope.update(
            model="deepseek-flash",
            usage={"prompt_tokens": 2, "completion_tokens": 3, "total_tokens": 5},
        )
        return json.dumps(envelope).encode()

    target = tmp_path / name
    result = run(config or DeepSeekSettings(api_key=KEY), cases, digest, target, provider=fake)
    assert KEY not in target.read_text(encoding="utf-8")
    assert len(calls) == len(set(calls)) == result["deepSeekRequests"]
    return result, calls


def test_complete_guarded_evaluation_maximum_and_cached_controls(tmp_path):
    report, calls = guarded_run(tmp_path)
    assert report["complete"] and len(calls) == 33
    assert report["quality"]["correct"] == 33
    assert report["transportChecks"] == {"cases": 4, "passed": 4}
    assert report["duplicateReplays"] == 2 and report["simulatedRequests"] == 2
    assert report["usageTotals"]["total_tokens"] == 165


@pytest.mark.parametrize(
    "error",
    [
        TimeoutError(),
        HTTPError(
            "https://api.deepseek.com/chat/completions", 429, "test", None, io.BytesIO(b"private")
        ),
    ],
)
def test_guard_stops_after_failed_smoke(tmp_path, error):
    report, calls = guarded_run(tmp_path, exceptions={"A01": error})
    assert calls == ["A01"]
    assert report["stopped"]["reason"] == "initial_smoke_failed"
    assert report["completedSemanticCases"] == 1 and report["unmeasuredSemanticCases"] == 32


def test_guard_stops_two_consecutive_failures(tmp_path):
    report, calls = guarded_run(tmp_path, exceptions={"A02": TimeoutError(), "A03": TimeoutError()})
    assert calls == ["A01", "A02", "A03"]
    assert report["stopped"]["reason"] == "two_consecutive_failures"
    assert report["quality"]["cases"] == 3
    assert report["duplicateReplays"] == 1 and report["transportChecks"]["cases"] == 3


def test_guard_stops_http_policy_error_after_smoke(tmp_path):
    error = HTTPError(
        "https://api.deepseek.com/chat/completions", 401, "test", None, io.BytesIO(b"private")
    )
    report, calls = guarded_run(tmp_path, exceptions={"A02": error})
    assert calls == ["A01", "A02"]
    assert report["stopped"]["reason"] == "http_guard"


def test_guard_stops_malformed_smoke(tmp_path):
    report, calls = guarded_run(tmp_path, overrides={"A01": b"malformed"})
    assert calls == ["A01"] and report["stopped"]["reason"] == "initial_smoke_failed"


def test_guard_one_failure_then_recovery(tmp_path):
    report, calls = guarded_run(tmp_path, exceptions={"A02": TimeoutError()})
    assert len(calls) == 33 and report["callFailures"] == 1


def test_guard_rejects_unapproved_configuration_without_requests(tmp_path):
    with pytest.raises(ValueError):
        guarded_run(tmp_path, config=DeepSeekSettings(api_key=KEY, model="unapproved-model"))
    assert not (tmp_path / "report.json").exists()


def test_guard_does_not_overwrite_report(tmp_path):
    target = tmp_path / "report.json"
    target.write_text("original")
    with pytest.raises(FileExistsError):
        guarded_run(tmp_path)
    assert target.read_text() == "original"


def test_guard_redacts_sensitive_provider_summary_and_stops(tmp_path):
    report, calls = guarded_run(tmp_path, overrides={"A01": response("HAZARD", KEY)})
    assert calls == ["A01"]
    assert report["stopped"]["reason"] == "sensitive_output"
    assert not report["rows"][0]["prediction"]


def test_guard_internal_transport_exception_is_sanitized(tmp_path):
    report, calls = guarded_run(
        tmp_path, exceptions={"A01": RuntimeError("synthetic-private-error")}
    )
    assert calls == ["A01"]
    assert report["stopped"]["reason"] == "internal_or_outbound_guard"
    assert report["rows"][0]["status"] == "internal_error"
    assert "synthetic-private-error" not in (tmp_path / "report.json").read_text(encoding="utf-8")


def test_guard_usage_details_and_missing_model_are_safe(tmp_path):
    cases, digest = load_cases()

    def provider(*_):
        envelope = json.loads(response("REVIEW", "无法判断，待核查"))
        envelope["usage"] = {
            "prompt_tokens_details": {"cached_tokens": 2, "ignore": "private"},
            "completion_tokens_details": {"reasoning_tokens": 3},
            "total_tokens": 5,
        }
        return json.dumps(envelope).encode()

    report = run(
        DeepSeekSettings(api_key=KEY), cases, digest, tmp_path / "report.json", provider=provider
    )
    assert report["complete"] and report["returnedModels"] == []
    record = report["attempts"][0]["usage"]
    assert record["prompt_tokens_details"] == {"cached_tokens": 2}
    assert record["completion_tokens_details"] == {"reasoning_tokens": 3}


def test_legacy_live_cli_requires_evidence_and_cannot_use_unguarded_transport(monkeypatch):
    import sys

    import evaluate

    def unexpected(*args, **kwargs):
        pytest.fail("legacy CLI must not touch settings or an unguarded provider")

    monkeypatch.setattr(evaluate.DeepSeekSettings, "from_env", unexpected)
    monkeypatch.setattr(evaluate, "EmergencyAgent", unexpected)
    monkeypatch.setattr(sys, "argv", ["evaluate.py", "--live"])
    with pytest.raises(SystemExit) as stopped:
        evaluate.main()
    assert stopped.value.code == 2
