"""Negative-path contract checks; all providers and credentials are synthetic."""

import asyncio
import json
import socket
import urllib.error
from types import SimpleNamespace

import httpx
import pytest
from fastapi import HTTPException, Request
from fastapi.testclient import TestClient
from pytest_socket import SocketConnectBlockedError

from evaluate import response
from repair_ai.app import create_app
from repair_ai.config.settings import Settings
from repair_ai.controller import internal
from repair_ai.service.agent.foundation import AgentResult, build_agent
from repair_ai.service.agent.triage import EmergencyAgent, Signal

TOKEN = "synthetic-contract-token"
KEY = "synthetic-provider-key"
AUTH = {"Authorization": f"Bearer {TOKEN}"}
RAW = {"category": "照明", "siteOptions": [], "description": "模拟报修"}


@pytest.mark.integration
@pytest.mark.parametrize(
    "headers,expected",
    [
        ({"Authorization": "Bearer wrong"}, 401),
        ({**AUTH, "Content-Type": "text/plain"}, 415),
        ({**AUTH, "Content-Type": "application/json", "Transfer-Encoding": "chunked"}, 415),
        ({**AUTH, "Content-Type": "application/json", "Content-Length": "0"}, 400),
        ({**AUTH, "Content-Type": "application/json", "Content-Length": "invalid"}, 400),
        ({**AUTH, "Content-Type": "application/json", "Content-Length": "99999"}, 413),
        ({**AUTH, "Content-Type": "application/json", "Content-Length": "1"}, 400),
    ],
)
def test_request_rejections(headers, expected):
    with TestClient(create_app(Settings(token=TOKEN))) as client:
        result = client.post("/v1/triage", content=json.dumps(RAW), headers=headers)
        assert result.status_code == expected
        assert TOKEN not in result.text


@pytest.mark.integration
def test_duplicate_authorization_and_unknown_routes():
    with TestClient(create_app(Settings(token=TOKEN))) as client:
        duplicate = [("Authorization", f"Bearer {TOKEN}"), ("Authorization", f"Bearer {TOKEN}")]
        result = client.post("/v1/triage", json=RAW, headers=duplicate)
        assert result.status_code == 401
        assert client.get("/does-not-exist").json() == {"error": "not_found"}
        assert client.post("/health/live").json() == {"error": "method_not_allowed"}


@pytest.mark.integration
def test_readiness_and_smoke_unavailable():
    app = create_app(Settings(token=TOKEN))
    assert TestClient(app).get("/health/ready").status_code == 503

    class Unavailable:
        async def run(self):
            return AgentResult("unavailable", None, 1)

    with TestClient(app) as client:
        app.state.smoke_agent = Unavailable()
        assert client.get("/internal/v1/agent/smoke", headers=AUTH).status_code == 503


@pytest.mark.integration
@pytest.mark.parametrize(
    "event,status",
    [
        ({"type": "http.disconnect"}, 400),
        ({"type": "http.request", "body": b"x" * 8193, "more_body": False}, 413),
    ],
)
def test_stream_limits_and_disconnect(event, status):
    async def receive():
        return event

    req = Request(
        {
            "type": "http",
            "headers": [(b"content-type", b"application/json"), (b"content-length", b"1")],
        },
        receive,
    )
    with pytest.raises(HTTPException) as caught:
        asyncio.run(internal.read_signal(req))
    assert caught.value.status_code == status


@pytest.mark.integration
def test_body_timeout(monkeypatch):
    async def receive():
        await asyncio.sleep(1)
        return {"type": "http.request", "body": b"x", "more_body": False}

    original = asyncio.timeout
    monkeypatch.setattr(internal, "asyncio", SimpleNamespace(timeout=lambda _: original(0.001)))
    req = Request(
        {
            "type": "http",
            "headers": [(b"content-type", b"application/json"), (b"content-length", b"1")],
        },
        receive,
    )
    with pytest.raises(HTTPException) as caught:
        asyncio.run(internal.read_signal(req))
    assert caught.value.status_code == 408


@pytest.mark.integration
def test_agent_wait_budget_preserves_review():
    class Slow:
        async def classify_async(self, signal):
            await asyncio.sleep(0.1)

    with TestClient(
        create_app(Settings(token=TOKEN, timeout_seconds=0.001), triage_agent=Slow())
    ) as client:
        body = client.post("/v1/triage", json=RAW, headers=AUTH).json()
        assert body["status"] == "timeout" and body["actual"]["route"] == "NEEDS_REVIEW"


@pytest.mark.contract
def test_mock_httpx_provider_and_response_redaction():
    seen = []

    def respond(req):
        assert str(req.url) == "https://api.deepseek.com/chat/completions"
        assert req.headers["Authorization"] == f"Bearer {KEY}"
        body = json.loads(req.content)
        seen.append(json.loads(body["messages"][1]["content"]))
        return httpx.Response(200, content=response("REVIEW", "联系 test@example.com"))

    with httpx.Client(transport=httpx.MockTransport(respond)) as client:

        def fake_transport(req, timeout):
            return client.post(
                req.full_url, content=req.data, headers=dict(req.header_items()), timeout=timeout
            ).content

        signal = Signal.from_json({**RAW, "description": "电话 13800138000，邮箱 test@example.com"})
        classified = EmergencyAgent(KEY, transport=fake_transport).classify(signal)
    assert seen == [signal.payload()]
    assert classified.prediction is not None
    assert "test@example.com" not in classified.prediction["summary"]
    assert "13800138000" not in seen[0]["description"]


@pytest.mark.contract
@pytest.mark.parametrize(
    "exception,expected",
    [
        (urllib.error.URLError(TimeoutError()), "timeout"),
        (urllib.error.URLError(OSError("synthetic failure")), "network_error"),
        (OSError("synthetic failure"), "network_error"),
    ],
)
def test_provider_errors_route_to_manual_review(exception, expected):
    def fail(*_):
        raise exception

    decision = EmergencyAgent(KEY, transport=fail).classify(Signal.from_json(RAW))
    assert decision.status == expected
    assert decision.route()["route"] == "NEEDS_REVIEW"


@pytest.mark.unit
@pytest.mark.parametrize(
    "raw",
    [
        None,
        {**RAW, "category": ""},
        {**RAW, "description": ""},
        {**RAW, "siteOptions": [1]},
        {**RAW, "siteOptions": "invalid"},
    ],
)
def test_invalid_signal(raw):
    with pytest.raises(ValueError):
        Signal.from_json(raw)


@pytest.mark.unit
def test_foundation_failure_is_not_exposed():
    class Broken:
        async def ainvoke(self, _):
            raise RuntimeError("synthetic private body")

    result = asyncio.run(build_agent(Broken()).run())
    assert result == AgentResult("unavailable", None, 1)


@pytest.mark.unit
def test_invalid_foundation_timeout():
    with pytest.raises(ValueError):
        build_agent(None, timeout_seconds=0)


@pytest.mark.contract
def test_network_guard_denies_external_address():
    with pytest.raises(SocketConnectBlockedError):
        socket.create_connection(("203.0.113.1", 9), timeout=0.05)


@pytest.mark.contract
def test_network_guard_denies_external_dns():
    with pytest.raises(SocketConnectBlockedError):
        socket.getaddrinfo("provider.invalid", 443)


@pytest.mark.contract
def test_urllib_provider_transport_is_injectable(monkeypatch):
    import urllib.request

    from repair_ai.service.agent import llm

    class Reply:
        def __enter__(self):
            return self

        def __exit__(self, *args):
            return None

        def read(self, maximum):
            assert maximum == llm.MAX_RESPONSE_BYTES + 1
            return b"mock-envelope"

    class Opener:
        def open(self, request, timeout):
            assert request.full_url == "https://api.deepseek.com/chat/completions"
            assert timeout == 8
            return Reply()

    def fake_opener(*handlers):
        assert isinstance(handlers[0], urllib.request.ProxyHandler)
        assert isinstance(handlers[1], llm.NoRedirect)
        return Opener()

    monkeypatch.setattr(urllib.request, "build_opener", fake_opener)
    assert (
        llm.http_transport(urllib.request.Request("https://api.deepseek.com/chat/completions"), 8)
        == b"mock-envelope"
    )
