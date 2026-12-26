"""Test shared dotenv loading without reading a developer's private file."""

import json
import os
import sys
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

import pytest
from fastapi.testclient import TestClient

import evaluate as evaluation
from repair_ai import app as app_module
from repair_ai.app import create_app
from repair_ai.config import settings
from repair_ai.config.settings import DeepSeekSettings, Settings
from repair_ai.service.agent.triage import ENDPOINT, EmergencyAgent, Signal

TOKEN = "synthetic-test-token"
MODEL_LINE = "DEEPSEEK_MODEL=deepseek-v4-pro\n"
KEY_LINE = "DEEPSEEK_API_KEY=synthetic-test-key\n"
VERSIONED_ENDPOINT = "https://api.deepseek.com/v1/chat/completions"
SIGNAL = {"category": "电路故障", "siteOptions": [], "description": "模拟冒烟"}


@pytest.fixture
def workspace():
    with TemporaryDirectory(prefix="repair-ai-settings-") as path:
        yield Path(path)


@pytest.fixture
def dotenv(workspace, monkeypatch):
    tmp_path = workspace
    path = tmp_path / "config" / ".env"
    path.parent.mkdir()
    monkeypatch.setattr(settings, "ENV_FILE", path)
    monkeypatch.chdir(tmp_path)

    def write(content="", *, encoding="utf-8"):
        path.write_text(f"REPAIR_AGENT_TOKEN={TOKEN}\n" + content, encoding=encoding)

    with patch.dict(os.environ, {}, clear=True):
        yield write


def test_configured_file_is_independent_of_cwd_and_overridden_by_process(
    dotenv, workspace, monkeypatch
):
    dotenv(
        KEY_LINE + MODEL_LINE + "REPAIR_AI_TIMEOUT_SECONDS=3\nREPAIR_AI_EVAL_TIMEOUT_SECONDS=9\n"
    )
    (workspace / ".env").write_text("DEEPSEEK_MODEL=wrong-directory\n", encoding="utf-8")
    monkeypatch.setenv("REPAIR_AI_TIMEOUT_SECONDS", "4")
    cfg = DeepSeekSettings.from_env()
    assert cfg.endpoint == ENDPOINT
    assert cfg.model == "deepseek-v4-pro"
    assert cfg.api_key == "synthetic-test-key"
    assert cfg.timeout_seconds == 4
    assert cfg.eval_timeout_seconds == 9
    assert "DEEPSEEK_API_KEY" not in os.environ


def test_service_stays_offline_when_only_key_is_configured(dotenv):
    dotenv(KEY_LINE)
    with TestClient(create_app()) as client:
        assert client.app.state.settings.mode == "offline"
        assert client.app.state.triage_agent is None
        sent = client.post("/v1/triage", headers={"Authorization": f"Bearer {TOKEN}"}, json=SIGNAL)
        assert sent.json()["actual"]["route"] == "NEEDS_REVIEW"


def test_empty_process_key_overrides_file_and_disables_deepseek(dotenv, monkeypatch):
    dotenv(KEY_LINE + "REPAIR_AI_MODE=deepseek\n")
    monkeypatch.setenv("DEEPSEEK_API_KEY", "")
    with pytest.raises(ValueError, match="DEEPSEEK_API_KEY"):
        Settings.from_env()


@pytest.mark.parametrize(
    "endpoint",
    [
        "http://api.deepseek.com/chat/completions",
        "https://api.deepseek.com.evil.invalid/chat/completions",
        "https://user@api.deepseek.com/chat/completions",
        "https://api.deepseek.com/chat/completions?token=secret",
        "https://api.deepseek.com:444/chat/completions",
        "https://api.deepseek.com/chat/completions#fragment",
    ],
)
def test_rejects_untrusted_endpoint(dotenv, endpoint):
    dotenv(f"DEEPSEEK_API_URL={endpoint}\n")
    with pytest.raises(ValueError):
        DeepSeekSettings.from_env()


def test_http_and_evaluation_read_same_model_settings(dotenv, monkeypatch, workspace):
    dotenv(
        KEY_LINE
        + MODEL_LINE
        + f"DEEPSEEK_API_URL={VERSIONED_ENDPOINT}\n"
        + "REPAIR_AI_MODE=deepseek\nREPAIR_AI_TIMEOUT_SECONDS=3\nREPAIR_AI_EVAL_TIMEOUT_SECONDS=9\n"
    )
    calls = []

    def transport(request, timeout):
        calls.append((request.full_url, json.loads(request.data)["model"], timeout))
        assert request.get_header("Authorization") == "Bearer synthetic-test-key"
        return evaluation.response("HAZARD", "模拟险情")

    def build_agent(*args, **kwargs):
        return EmergencyAgent(*args, **kwargs, transport=transport)

    monkeypatch.setattr(app_module, "EmergencyAgent", build_agent)
    with TestClient(create_app()) as client:
        sent = client.post("/v1/triage", headers={"Authorization": f"Bearer {TOKEN}"}, json=SIGNAL)
        assert sent.json()["actual"]["route"] == "ALERT"

    import evaluate_live_guarded as guarded

    def guarded_evaluate(configuration, cases, digest, destination):
        assert cases and digest
        agent = build_agent(
            configuration.api_key,
            timeout_seconds=configuration.eval_timeout_seconds,
            endpoint=configuration.endpoint,
            model=configuration.model,
        )
        assert agent.classify(Signal.from_json(SIGNAL)).route()["route"] == "ALERT"
        destination.write_text(json.dumps({"model": configuration.model}), encoding="utf-8")
        return {"complete": True, "stopped": None}

    monkeypatch.setattr(guarded, "run", guarded_evaluate)
    dest = workspace / "evaluation.json"
    monkeypatch.setattr(sys, "argv", ["evaluate.py", "--live", "--output", str(dest)])
    assert evaluation.main() == 0
    assert calls == [
        (VERSIONED_ENDPOINT, "deepseek-v4-pro", 3),
        (VERSIONED_ENDPOINT, "deepseek-v4-pro", 9),
    ]
    assert '"model": "deepseek-v4-pro"' in dest.read_text(encoding="utf-8")


def test_bom_and_credentials_are_handled_without_disclosure(dotenv):
    dotenv(KEY_LINE, encoding="utf-8-sig")
    service = Settings.from_env()
    assert service.token == TOKEN
    assert service.api_key == "synthetic-test-key"
    for config in [service, DeepSeekSettings.from_env()]:
        assert TOKEN not in repr(config)
        assert "synthetic-test-key" not in repr(config)


@pytest.mark.parametrize("key", ["REPAIR_AI_TIMEOUT_SECONDS", "REPAIR_AI_EVAL_TIMEOUT_SECONDS"])
@pytest.mark.parametrize("invalid", ["0", "-2", "60.1", "nan", "inf", "not-a-number"])
def test_rejects_timeout_outside_finite_range(dotenv, key, invalid):
    dotenv(f"{key}={invalid}\n")
    with pytest.raises(ValueError, match=key):
        DeepSeekSettings.from_env()
