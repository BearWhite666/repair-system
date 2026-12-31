"""使用合成图片和注入模型传输验证诊断助手，完全禁止真实网络访问。"""

import asyncio
import base64
import json
import time
import urllib.error

import pytest
from fastapi.testclient import TestClient
from pydantic import ValidationError

from repair_ai.app import create_app
from repair_ai.config.settings import Settings
from repair_ai.service.agent.assistant import (
    IMAGE_PREFIX,
    MAX_IMAGE_BYTES,
    MAX_REQUEST_BYTES,
    AssistantInput,
    DiagnosticAssistant,
    parse_response,
    validate_image,
)

JPEG = (
    IMAGE_PREFIX
    + "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/2wBDAQkJCQwLDBgNDRgyIRwhMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjL/wAARCAACAAIDASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwBtFFFeSeGf/9k="
)
TARGET = "/internal/v1/assistant/turn"
AUTH = {"Authorization": "Bearer local-test"}
SIGNAL = {
    "description": "灯不亮",
    "history": [],
    "images": [],
    "knowledge": [
        {
            "faqId": "1",
            "question": "灯不亮",
            "actions": [{"id": "2", "version": 1, "text": "观察灯是否点亮"}],
        }
    ],
}
PREDICTION = {
    "status": "SELF_SERVICE",
    "causes": ["灯源故障"],
    "actionIds": ["2"],
    "title": "照明故障",
    "description": "灯不亮",
    "confidence": 0.9,
}


def prediction(**changes):
    """构建 OpenAI 兼容的确定性模拟回包。"""
    return json.dumps(
        {
            "choices": [
                {
                    "finish_reason": "stop",
                    "message": {"content": json.dumps({**PREDICTION, **changes})},
                }
            ]
        }
    ).encode()


def envelope(body):
    """构造严格模型规划回包。"""
    return json.dumps(
        {"choices": [{"finish_reason": "stop", "message": {"content": json.dumps(body)}}]}
    ).encode()


@pytest.mark.contract
@pytest.mark.parametrize(
    "order",
    [
        ("inspect_image", "action_lookup", "faq_search"),
        ("faq_search", "inspect_image", "action_lookup"),
        ("action_lookup",),
    ],
)
def test_multimodal_request_and_follow_up(order):
    calls = []
    times = []

    def transport(request, timeout):
        assert request.full_url == "https://api.deepseek.com/chat/completions"
        assert request.get_header("Authorization") == "Bearer mock-key"
        payload = json.loads(request.data)
        calls.append(payload)
        times.append(timeout)
        content = payload["messages"][1]["content"]
        assert payload["model"] == "deepseek-flash"
        assert "13812345678" not in str(content)
        if len(calls) == 1:
            assert len(content) == 1 and content[0]["type"] == "text"
            data = json.loads(content[0]["text"])
            assert set(data) == {"context", "availableTools"}
            assert data["context"]["history"][0]["role"] == "assistant"
            assert (
                JPEG not in str(content)
                and "观察灯是否点亮" not in str(content)
                and "faqId" not in str(content)
            )
            return envelope({"tools": list(order)})
        data = json.loads(content[0]["text"])
        assert data["history"][0]["role"] == "assistant"
        observations = [json.loads(c["text"]) for c in content[1:] if c["type"] == "text"]
        assert [item["tool"] for item in observations] == list(order)
        images = [c for c in content if c["type"] == "image_url"]
        assert images == (
            [{"type": "image_url", "image_url": {"url": JPEG}}] if "inspect_image" in order else []
        )
        if "inspect_image" in order:
            image_index = next(i for i, c in enumerate(content) if c["type"] == "image_url")
            assert json.loads(content[image_index - 1]["text"])["tool"] == "inspect_image"
        assert ("观察灯是否点亮" in str(content)) == ("action_lookup" in order)
        assert any(o["tool"] == "faq_search" and "question" in str(o) for o in observations) == (
            "faq_search" in order
        )
        return prediction()

    signal = AssistantInput.model_validate(
        {
            **SIGNAL,
            "description": "灯不亮，电话13812345678",
            "history": [{"role": "assistant", "content": "灯是什么状态？"}],
            "images": [JPEG],
        }
    )
    result = asyncio.run(DiagnosticAssistant("mock-key", transport=transport).run(signal))
    assert result.status == "SELF_SERVICE" and result.action_ids == ["2"] and result.source == "AI"
    assert len(calls) == 2 and 0 < times[1] <= times[0] <= 2.5


@pytest.mark.parametrize(
    "body",
    [
        {"tools": ["unknown"]},
        {"tools": ["action_lookup", "action_lookup"]},
        {"tools": [{"tool": "faq_search", "args": {}}]},
        {"tools": ["faq_search"], "args": {}},
        {"tools": ["inspect_image"]},
        {"tools": []},
        {"tools": ["faq_search", "action_lookup", "inspect_image", "draft_ticket"]},
    ],
)
def test_invalid_planner_no_second_call(body):
    calls = []

    def transport(request, timeout):
        calls.append(request)
        return envelope(body)

    result = asyncio.run(
        DiagnosticAssistant("mock-key", transport=transport).run(
            AssistantInput.model_validate(SIGNAL)
        )
    )
    assert result.status == "NEEDS_DISPATCH" and result.action_ids == [] and len(calls) == 1


def test_direct_model_question_and_action_evidence_not_forged():
    signal = AssistantInput.model_validate(SIGNAL)
    calls = []

    def direct(*args):
        calls.append(1)
        return prediction(status="ASK_USER", question="灯有指示吗？", actionIds=[])

    result = asyncio.run(DiagnosticAssistant("mock-key", transport=direct).run(signal))
    assert result.status == "ASK_USER" and result.question == "灯有指示吗?" and calls == [1]
    direct_without_evidence = asyncio.run(
        DiagnosticAssistant("mock-key", transport=lambda *_: prediction()).run(signal)
    )
    assert (
        direct_without_evidence.status == "NEEDS_DISPATCH"
        and not direct_without_evidence.action_ids
    )
    results = iter([envelope({"tools": ["faq_search"]}), prediction()])
    search_only = asyncio.run(
        DiagnosticAssistant("mock-key", transport=lambda *_: next(results)).run(signal)
    )
    assert search_only.status == "NEEDS_DISPATCH" and not search_only.action_ids
    results = iter([envelope({"tools": ["faq_search"]}), envelope({"tools": ["action_lookup"]})])
    third_plan = asyncio.run(
        DiagnosticAssistant("mock-key", transport=lambda *_: next(results)).run(signal)
    )
    assert third_plan.status == "NEEDS_DISPATCH"


@pytest.mark.parametrize(
    "changes,expected",
    [
        ({"status": "ASK_USER", "question": "灯有指示吗？", "actionIds": []}, "ASK_USER"),
        ({"status": "NEEDS_DISPATCH", "actionIds": []}, "NEEDS_DISPATCH"),
        ({"status": "USER_REQUESTED_REPORT", "actionIds": []}, "USER_REQUESTED_REPORT"),
        ({"status": "BUDGET_EXHAUSTED", "actionIds": []}, "BUDGET_EXHAUSTED"),
        ({"status": "EMERGENCY", "actionIds": []}, "EMERGENCY"),
        ({"title": "疑似燃气泄漏"}, "EMERGENCY"),
        ({"confidence": 0.74}, "NEEDS_DISPATCH"),
        ({"causes": []}, "NEEDS_DISPATCH"),
        ({"actionIds": []}, "NEEDS_DISPATCH"),
        ({"actionIds": ["999"]}, None),
        ({"actionIds": ["2", "2"]}, None),
        ({"status": "ASK_USER", "actionIds": []}, None),
        ({"status": "ASK_USER", "actionIds": ["2"], "question": "灯是否亮？"}, None),
        ({"title": "自行拆卸"}, None),
        ({"description": "已创建工单"}, None),
        ({"status": "ASK_USER", "question": "试着拔掉插头？", "actionIds": []}, None),
        ({"status": "ASK_USER", "question": "请继续描述", "actionIds": []}, None),
        ({"question": "灯是否亮？"}, None),
        ({"status": "CREATE_TICKET"}, None),
        ({"extra": "forged"}, None),
        ({"confidence": -1}, None),
    ],
)
def test_provider_output_limits_and_safety(changes, expected):
    result = parse_response(prediction(**changes), AssistantInput.model_validate(SIGNAL))
    assert (result.status if result else None) == expected
    if expected == "EMERGENCY":
        assert result.causes == [] and result.action_ids == []


@pytest.mark.parametrize(
    "raw",
    [
        b"x" * 65537,
        b"not json",
        b'{"choices":[]}',
        b'{"choices":[{"finish_reason":"length"}]}',
        b'{"choices":[{"finish_reason":"stop","message":{"content":"{"x":1,"x":2}"}}]}',
    ],
)
def test_malformed_provider_replies(raw):
    assert parse_response(raw, AssistantInput.model_validate(SIGNAL)) is None


def test_risk_and_offline_short_circuit():
    def forbidden(*args):
        raise AssertionError("must not call provider")

    agent = DiagnosticAssistant("mock-key", transport=forbidden)
    risky = AssistantInput.model_validate({**SIGNAL, "description": "冒烟"})
    prior = AssistantInput.model_validate(
        {**SIGNAL, "history": [{"role": "user", "content": "闻到燃气味"}]}
    )
    for signal in (risky, prior):
        result = asyncio.run(agent.run(signal))
        assert result.status == "EMERGENCY" and not result.action_ids
    offline = DiagnosticAssistant(None, offline=True)
    result = asyncio.run(offline.run(AssistantInput.model_validate(SIGNAL)))
    assert result.status == "NEEDS_DISPATCH" and result.source == "FAQ"
    no_knowledge = AssistantInput.model_validate({**SIGNAL, "knowledge": []})
    assert asyncio.run(offline.run(no_knowledge)).source == "OFFLINE"


@pytest.mark.parametrize(
    "mode,expected",
    [
        ("timeout", "BUDGET_EXHAUSTED"),
        ("network", "NEEDS_DISPATCH"),
        ("http", "NEEDS_DISPATCH"),
        ("bad", "NEEDS_DISPATCH"),
    ],
)
def test_provider_failure_fallback(mode, expected):
    def transport(*args):
        if mode == "timeout":
            raise TimeoutError()
        if mode == "network":
            raise OSError()
        if mode == "http":
            raise urllib.error.HTTPError("https://api.deepseek.com", 503, "unavailable", {}, None)
        return b"invalid"

    result = asyncio.run(
        DiagnosticAssistant("mock-key", transport=transport).run(
            AssistantInput.model_validate(SIGNAL)
        )
    )
    assert result.status == expected
    assert result.action_ids == []


def test_whole_graph_deadline_and_concurrency_limit():
    def blocked(*args):
        time.sleep(0.1)
        return prediction()

    agent = DiagnosticAssistant("mock-key", timeout_seconds=0.02, transport=blocked)
    result = asyncio.run(agent.run(AssistantInput.model_validate(SIGNAL)))
    assert result.status == "BUDGET_EXHAUSTED"
    fast = DiagnosticAssistant("mock-key", transport=lambda *_: prediction())
    for _ in range(4):
        assert fast._slots.acquire(blocking=False)
    try:
        assert (
            asyncio.run(fast.run(AssistantInput.model_validate(SIGNAL))).status
            == "BUDGET_EXHAUSTED"
        )
    finally:
        for _ in range(4):
            fast._slots.release()


def mutation(data):
    """将测试 JPEG 的受控字节变种编码为请求数据 URL。"""
    return IMAGE_PREFIX + base64.b64encode(data).decode()


@pytest.mark.parametrize(
    "image",
    [
        "https://not-allowed/image.jpg",
        IMAGE_PREFIX + "!@#$",
        IMAGE_PREFIX,
        mutation(b"not JPEG"),
        mutation(b"\xff\xd8\xff\xe1\x00\x02\xff\xd9"),
        mutation(b"\xff\xd8\x00\x00\xff\xd9"),
        mutation(b"\xff\xd8\xff\xe0\x00\x00\xff\xd9"),
        mutation(b"\xff\xd8\xff\xda\x00\x02\xff\xd9"),
    ],
)
def test_invalid_images(image):
    with pytest.raises(ValueError):
        validate_image(image)


def test_image_limits_and_clean_jpeg():
    assert validate_image(JPEG) == JPEG
    with pytest.raises(ValueError):
        validate_image(IMAGE_PREFIX + "A" * (4 * ((MAX_IMAGE_BYTES + 2) // 3) + 1))
    with pytest.raises(ValidationError):
        AssistantInput.model_validate({**SIGNAL, "images": [JPEG] * 4})
    with pytest.raises(ValidationError):
        AssistantInput.model_validate({**SIGNAL, "description": "   "})
    with pytest.raises(ValidationError):
        AssistantInput.model_validate({**SIGNAL, "identity": "unexpected"})


@pytest.mark.integration
def test_internal_route_auth_body_bounds_and_offline_result():
    with TestClient(create_app(Settings(token="local-test"))) as client:
        assert client.post(TARGET, json=SIGNAL).status_code == 401
        assert client.post(TARGET, json=SIGNAL, headers=AUTH).json()["status"] == "NEEDS_DISPATCH"
        assert (
            client.post(TARGET, json={**SIGNAL, "images": [JPEG]}, headers=AUTH).status_code == 200
        )
        assert (
            client.post(TARGET, json={**SIGNAL, "description": "冒烟"}, headers=AUTH).json()[
                "status"
            ]
            == "EMERGENCY"
        )
        assert (
            client.post(TARGET, json={**SIGNAL, "identity": "id"}, headers=AUTH).status_code == 400
        )
        assert client.post(TARGET, content="x", headers=AUTH).status_code == 415
        headers = {
            **AUTH,
            "Content-Type": "application/json",
            "Content-Length": str(MAX_REQUEST_BYTES + 1),
        }
        assert client.post(TARGET, content="x", headers=headers).status_code == 413
        headers["Content-Length"] = "bogus"
        assert client.post(TARGET, content="x", headers=headers).status_code == 400
        headers["Content-Length"] = "0"
        assert client.post(TARGET, content="x", headers=headers).status_code == 400
        headers.pop("Content-Length")
        assert (
            client.post(
                TARGET, content='{"description":"one","description":"two"}', headers=headers
            ).status_code
            == 400
        )


def test_assistant_mode_independent_of_emergency_mode(monkeypatch):
    monkeypatch.setenv("REPAIR_AI_MODE", "offline")
    monkeypatch.setenv("REPAIR_ASSISTANT_MODE", "deepseek")
    monkeypatch.setenv("DEEPSEEK_API_KEY", "synthetic-mode-test")
    monkeypatch.setenv("REPAIR_AI_TIMEOUT_SECONDS", "2.5")
    monkeypatch.setenv("REPAIR_ASSISTANT_TIMEOUT_SECONDS", "6.5")
    settings = Settings.from_env()
    assert settings.mode == "offline" and settings.assistant_mode == "deepseek"
    assert settings.timeout_seconds == 2.5 and settings.assistant_timeout_seconds == 6.5
    for invalid in (0, -1, float("inf"), float("nan"), 7.001):
        with pytest.raises(ValueError, match="REPAIR_ASSISTANT_TIMEOUT_SECONDS"):
            Settings(token="local-test", assistant_timeout_seconds=invalid)
    assert Settings(token="local-test", assistant_timeout_seconds=7).assistant_timeout_seconds == 7
    with pytest.raises(ValueError, match="REPAIR_ASSISTANT_MODE"):
        Settings(token="local-test", assistant_mode="invalid")
    with pytest.raises(ValueError, match="DEEPSEEK_API_KEY"):
        Settings(token="local-test", assistant_mode="deepseek")
    signal = {"category": "照明", "siteOptions": [], "description": "灯不亮"}
    with TestClient(
        create_app(
            Settings(token="local-test", assistant_mode="deepseek", api_key="synthetic-test")
        )
    ) as client:
        # No assistant request is made in online mode; construction alone cannot call a provider.
        assert (
            client.post("/v1/triage", json=signal, headers=AUTH).json()["actual"]["route"]
            == "NEEDS_REVIEW"
        )
    with TestClient(
        create_app(Settings(token="local-test", mode="deepseek", api_key="synthetic-test"))
    ) as client:
        assert client.post(TARGET, json=SIGNAL, headers=AUTH).json()["status"] == "NEEDS_DISPATCH"
