import json

import pytest
from fastapi.testclient import TestClient

from repair_ai.app import create_app
from repair_ai.config.settings import Settings
from repair_ai.service.agent.triage import Decision

TOKEN = "local-test-token"
AUTH = {"Authorization": f"Bearer {TOKEN}"}
SIGNAL = {"category": "电路故障", "siteOptions": ["烟雾"], "description": "模拟持续冒烟"}


@pytest.fixture
def client():
    with TestClient(create_app(Settings(token=TOKEN, api_key="irrelevant-test-key"))) as test:
        yield test


def test_health_and_authenticated_smoke(client, monkeypatch):
    monkeypatch.setenv("LANGSMITH_TRACING", "true")
    assert client.get("/health/live").json() == {"status": "ok"}
    assert client.get("/health/ready").json() == {"status": "ok"}
    target = "/internal/v1/agent/smoke"
    assert client.get(target).status_code == 401
    assert client.get(target, headers=AUTH).json() == {
        "status": "ok",
        "text": "repair-ai-ready",
        "calls": 1,
    }


def test_request_limits_and_unknown(client):
    assert client.post("/v1/triage", json=SIGNAL).status_code == 401
    assert (
        client.post("/v1/triage", json={**SIGNAL, "assignee": 11}, headers=AUTH).status_code == 400
    )
    headers = {**AUTH, "Content-Type": "application/json"}
    assert client.post("/v1/triage", content=b"x" * 8193, headers=headers).status_code == 413
    repeated = json.dumps(SIGNAL).replace('{"category":', '{"category":"other","category":')
    assert client.post("/v1/triage", content=repeated, headers=headers).status_code == 400
    response = client.post("/v1/triage", json=SIGNAL, headers=AUTH)
    assert response.status_code == 200
    assert response.json()["actual"]["route"] == "NEEDS_REVIEW"
    assert response.json()["prediction"] is None


def test_trace_preserves_trace_id_with_new_span(client):
    parent = "00-1234567890abcdef0123456789abcdef-1234567890abcdef-01"
    response = client.get("/health/live", headers={"traceparent": parent})
    trace = response.headers["traceparent"]
    assert trace.split("-")[1] == parent.split("-")[1]
    assert trace.split("-")[2] != parent.split("-")[2]
    assert response.headers["Cache-Control"] == "no-store"


@pytest.mark.parametrize("fail", [False, True])
def test_compatible_triage_response_and_safe_errors(fail):
    class Stub:
        async def classify_async(self, signal):
            assert signal.description == SIGNAL["description"]
            if fail:
                raise ValueError("sensitive body")
            return Decision("ok", {"route": "HAZARD", "summary": "模拟险情"})

    with TestClient(create_app(Settings(token=TOKEN), triage_agent=Stub())) as app:
        response = app.post("/v1/triage", json=SIGNAL, headers=AUTH)
        if fail:
            assert response.status_code == 500
            assert response.json() == {"error": "internal_error"}
        else:
            assert response.status_code == 200
            assert response.json()["actual"]["route"] == "ALERT"
            assert response.json()["prediction"]["route"] == "HAZARD"
