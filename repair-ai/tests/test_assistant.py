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
    DraftArguments,
    DraftReceipt,
    KnowledgeItem,
    ReportOptions,
    create_report_draft,
    get_report_options,
    parse_response,
    search_faq,
    validate_image,
)
from repair_ai.service.agent.assistant import (
    DiagnosticAssistant as NativeAssistant,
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
    "followupCount": 0,
    "callbackPort": 18123,
    "callbackGrant": "a" * 64,
}
FAQ = KnowledgeItem.model_validate(
    {
        "faqId": "1",
        "question": "灯不亮，如何避免漏电风险",
        "version": 2,
        "categoryId": "9",
        "answer": "请勿自行拆卸设备。可先查看校园设备故障公告。",
    }
)
PREDICTION = {
    "status": "FAQ_GUIDANCE",
    "causes": [],
    "actionIds": [],
    "faqId": "1",
    "faqVersion": 2,
    "title": "照明故障",
    "description": "灯不亮",
    "confidence": 0.9,
}


def prediction(**changes):
    """构建真实最终结构化响应。"""
    if changes.get("status", "FAQ_GUIDANCE") != "FAQ_GUIDANCE":
        changes.setdefault("faqId", None)
        changes.setdefault("faqVersion", None)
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


def tool(query, *, call_id="call-1", name="search_faq"):
    """构建原生 tool_calls，而非自定义规划 JSON。"""
    return tool_batch(
        [
            {
                "index": 0,  # DeepSeek 完整工具响应真实附带的位置字段。
                "id": call_id,
                "type": "function",
                "function": {"name": name, "arguments": json.dumps({"query": query})},
            }
        ]
    )


def tool_batch(calls):
    return json.dumps(
        {
            "choices": [
                {
                    "finish_reason": "tool_calls",
                    "message": {
                        "role": "assistant",
                        "content": None,
                        "tool_calls": calls,
                    },
                }
            ]
        }
    ).encode()


TEST_REF = "11111111-1111-4111-8111-111111111111"


def report_options(_signal, _timeout):
    """合成目录仅供旧专项模型夹具完成新的只读选项调用。"""
    return ReportOptions.model_validate(
        {
            "categories": [{"id": "2", "name": "照明"}],
            "locations": [{"ref": TEST_REF, "label": "北校区 / 宿舍区 / 宿舍 A 栋"}],
        }
    )


def draft_receipt(_signal, draft, _timeout):
    """合成草稿接受模型传入的真实工具参数，不写实际工单。"""
    return DraftReceipt.model_validate({**draft.model_dump(by_alias=True), "createdByAgent": True})


def draft_packet(call_id="draft-test", **changes):
    args = {
        "title": "故障待维修",
        "description": "用户报告故障，请现场检查。",
        "categoryId": "2",
        "locationRef": TEST_REF,
        "priority": "NORMAL",
        **changes,
    }
    return tool_batch(
        [
            {
                "index": 0,
                "id": call_id,
                "type": "function",
                "function": {"name": "create_report_draft", "arguments": json.dumps(args)},
            }
        ]
    )


def mock_assistant(key, *, transport=None, **kwargs):
    """既有专项夹具额外模拟新工具；新增原生协议测试直接使用真实 Agent。"""
    if transport is None:
        return NativeAssistant(key, **kwargs)

    def provider(request, timeout):
        payload = json.loads(request.data)
        tools = payload.get("tools", [])
        if payload.get("tool_choice") == "required" and len(tools) == 1:
            name = tools[0]["function"]["name"]
            if name == "get_report_options":
                return tool_batch(
                    [
                        {
                            "index": 0,
                            "id": "options-test",
                            "type": "function",
                            "function": {"name": name, "arguments": "{}"},
                        }
                    ]
                )
            if name == "create_report_draft":
                user_signal = json.loads(payload["messages"][1]["content"][0]["text"])
                return draft_packet(room="301室" if user_signal["locationKnown"] else None)
        return transport(request, timeout)

    return NativeAssistant(
        key,
        transport=provider,
        options_reader=report_options,
        draft_creator=draft_receipt,
        **kwargs,
    )


@pytest.mark.contract
def test_native_tool_loop_requeries_then_answers_with_exact_published_text():
    calls = []
    searches = []
    times = []

    def transport(request, timeout):
        assert request.full_url == "https://api.deepseek.com/chat/completions"
        assert request.get_header("Authorization") == "Bearer mock-key"
        payload = json.loads(request.data)
        calls.append(payload)
        times.append(timeout)
        assert payload["model"] == "deepseek-flash"
        assert "13812345678" not in str(payload)
        assert SIGNAL["callbackGrant"] not in str(payload)
        assert "callbackPort" not in str(payload)
        if len(calls) == 1:
            assert payload["tools"][0]["function"]["name"] == "search_faq"
            assert payload["tools"][0]["function"]["parameters"]["required"] == ["query"]
            content = payload["messages"][1]["content"]
            assert {"type": "image_url", "image_url": {"url": JPEG}} in content
            assert FAQ.answer not in str(payload)
            assert "faqId" not in str(content)
            return tool("宿舍灯")
        if len(calls) == 2:
            assert payload["messages"][-2]["tool_calls"][0]["id"] == "call-1"
            assert "index" not in payload["messages"][-2]["tool_calls"][0]
            assert payload["messages"][-1]["role"] == "tool"
            assert json.loads(payload["messages"][-1]["content"])["results"] == []
            return tool("照明", call_id="call-2")
        assert "search_faq" not in [tool["function"]["name"] for tool in payload.get("tools", [])]
        assert payload["messages"][-1]["tool_call_id"] == "call-2"
        assert json.loads(payload["messages"][-1]["content"])["results"][0]["answer"] == FAQ.answer
        return prediction()

    def search(signal, query, timeout):
        assert signal.callback_grant == SIGNAL["callbackGrant"]
        assert 0 < timeout <= 2.5
        searches.append(query)
        return [FAQ] if query == "照明" else []

    signal = AssistantInput.model_validate(
        {**SIGNAL, "description": "灯不亮，电话13812345678", "images": [JPEG]}
    )
    agent = mock_assistant("mock-key", transport=transport, knowledge_search=search)
    result = asyncio.run(agent.run(signal))
    assert result.status == "FAQ_GUIDANCE" and result.faq_id == "1" and result.source == "FAQ"
    assert result.reply == FAQ.answer
    assert result.followup_count == 0 and result.can_ask
    assert searches == ["宿舍灯", "照明"] and len(calls) == 3
    assert 0 < times[2] <= times[1] <= times[0] <= 2.5


@pytest.mark.contract
def test_native_report_tools_create_structured_draft_from_actual_location():
    calls = []
    created = []
    first = tool_batch(
        [
            {
                "index": 0,
                "id": "faq-1",
                "type": "function",
                "function": {"name": "search_faq", "arguments": '{"query":"寝室停电"}'},
            },
            {
                "index": 1,
                "id": "opts-1",
                "type": "function",
                "function": {"name": "get_report_options", "arguments": "{}"},
            },
        ]
    )
    packets = iter(
        [
            first,
            draft_packet(
                title="寝室供电中断", description="刚刚发生停电，仅本寝室受影响。", room="301室"
            ),
            prediction(status="NEEDS_DISPATCH"),
        ]
    )

    def transport(request, _timeout):
        calls.append(json.loads(request.data))
        assert "fixture-north-a" not in str(calls[-1])
        assert "301室" in str(calls[-1])
        return next(packets)

    def create(_signal, draft, _timeout):
        assert draft.title == "寝室供电中断"
        assert draft.description == "刚刚发生停电，仅本寝室受影响。"
        assert draft.category_id == "2" and draft.location_ref == TEST_REF and draft.room == "301室"
        created.append(draft)
        return draft_receipt(_signal, draft, _timeout)

    result = asyncio.run(
        NativeAssistant(
            "mock-key",
            transport=transport,
            knowledge_search=lambda *_: [],
            options_reader=report_options,
            draft_creator=create,
        ).run(
            AssistantInput.model_validate(
                {
                    **SIGNAL,
                    "description": "A栋301室，刚刚，只有我们停电了",
                    "locationKnown": False,
                }
            )
        )
    )
    assert len(calls) == 3 and len(created) == 1 and result.draft_created
    assert (
        result.status == "NEEDS_DISPATCH" and result.question is None and result.followup_count == 0
    )
    assert [t["function"]["name"] for t in calls[0]["tools"]] == [
        "search_faq",
        "get_report_options",
        "create_report_draft",
    ]


def test_agent_may_leave_ambiguous_building_blank_but_fill_explicit_room():
    options_packet = tool_batch(
        [
            {
                "index": 0,
                "id": "opts-location",
                "type": "function",
                "function": {"name": "get_report_options", "arguments": "{}"},
            }
        ]
    )
    packets = iter(
        [
            options_packet,
            draft_packet(locationRef=None, room="301室"),
            prediction(status="ASK_USER", question="请问具体是哪个楼栋？"),
        ]
    )
    created = []

    def create(signal, draft, timeout):
        created.append(draft)
        return draft_receipt(signal, draft, timeout)

    result = asyncio.run(
        NativeAssistant(
            "mock-key",
            transport=lambda *_: next(packets),
            options_reader=lambda *_: ReportOptions.model_validate(
                {
                    "categories": [{"id": "2", "name": "水电"}],
                    "locations": [
                        {"ref": TEST_REF, "label": "宿舍 A 栋"},
                        {"ref": "22222222-2222-4222-8222-222222222222", "label": "公寓 A 栋"},
                    ],
                }
            ),
            draft_creator=create,
        ).run(
            AssistantInput.model_validate(
                {
                    **SIGNAL,
                    "description": "A栋301室刚刚断电",
                    "history": [{"role": "user", "content": "停电了"}],
                }
            )
        )
    )
    assert len(created) == 1 and created[0].location_ref is None and created[0].room == "301室"
    assert result.draft_created and result.status == "ASK_USER"


def test_native_draft_survives_malformed_final_and_voluntary_update_after_two_questions():
    options_packet = tool_batch(
        [
            {
                "index": 0,
                "id": "opts-1",
                "type": "function",
                "function": {"name": "get_report_options", "arguments": "{}"},
            }
        ]
    )
    for final in [b"malformed", prediction(status="ASK_USER", question="还要补充什么？")]:
        packets = iter([options_packet, draft_packet(room="301室"), final])
        result = asyncio.run(
            NativeAssistant(
                "mock-key",
                transport=lambda *_: next(packets),
                options_reader=report_options,
                draft_creator=draft_receipt,
            ).run(
                AssistantInput.model_validate(
                    {
                        **SIGNAL,
                        "description": "今天依然故障",
                        "followupCount": 2,
                        "locationKnown": True,
                        "history": [{"role": "user", "content": "原有故障现象"}],
                    }
                )
            )
        )
        assert result.draft_created and result.followup_count == 2
        assert result.question is None and result.status == "NEEDS_DISPATCH"


def test_vague_physical_fault_invites_optional_evidence_in_same_question():
    response = prediction(status="NEEDS_DISPATCH")
    result = asyncio.run(
        mock_assistant("mock-key", transport=lambda *_: response).run(
            AssistantInput.model_validate(
                {
                    **SIGNAL,
                    "description": "水管漏了，不清楚哪段水管，情况不太会描述。",
                    "locationKnown": True,
                    "history": [{"role": "user", "content": "故障原因尚未查明"}],
                }
            )
        )
    )
    assert result.status == "ASK_USER" and result.followup_count == 1
    assert result.question and "方便" in result.question and "照片" in result.question
    assert not result.faq_id and result.draft_created


def test_optional_fault_specific_photo_question_is_preserved_and_bounded():
    first = prediction(status="ASK_USER", question="能否从安全位置拍一张漏水范围的照片？")
    result = asyncio.run(
        mock_assistant(
            "mock-key",
            transport=lambda *_: first,
        ).run(
            AssistantInput.model_validate(
                {
                    **SIGNAL,
                    "description": "水管漏水",
                    "followupCount": 1,
                    "locationKnown": True,
                    "history": [{"role": "user", "content": "水管附近发现水渍"}],
                }
            )
        )
    )
    assert result.status == "ASK_USER" and result.followup_count == 2
    assert result.question == "能否从安全位置拍一张漏水范围的照片?"
    assert result.draft_created


def test_actual_options_and_draft_http_contract(monkeypatch):
    """真实 Python 回调适配使用固定端点和短期能力，字段不含精确地点。"""
    calls = []

    class Response:
        def __init__(self, data):
            self.data = data

        def __enter__(self):
            return self

        def __exit__(self, *_args):
            return None

        def read(self, _limit):
            return json.dumps(self.data, ensure_ascii=False).encode()

    class Opener:
        def open(self, request, timeout):
            calls.append(request.full_url)
            assert request.get_method() == "POST"
            assert request.get_header("Authorization") is None
            assert request.get_header("X-repair-assistant-grant") == SIGNAL["callbackGrant"]
            assert timeout == 1.0
            body = json.loads(request.data)
            if request.full_url.endswith("/report-options"):
                assert body == {}
                return Response(report_options(None, 1.0).model_dump(by_alias=True))
            assert body["categoryId"] == "2" and body["locationRef"] == TEST_REF
            assert "buildingCode" not in body and "room" not in body and "fileIds" not in body
            return Response({**body, "createdByAgent": True})

    monkeypatch.setattr("urllib.request.build_opener", lambda *_args: Opener())
    signal = AssistantInput.model_validate(SIGNAL)
    options = get_report_options(signal, 1.0)
    draft = DraftArguments.model_validate(
        {
            "title": "停电",
            "description": "刚刚发生停电。",
            "categoryId": options.categories[0].id,
            "locationRef": options.locations[0].ref,
            "priority": "NORMAL",
        }
    )
    receipt = create_report_draft(signal, draft, 1.0)
    assert receipt.created_by_agent and calls == [
        "http://127.0.0.1:18123/api/assistant/internal/report-options",
        "http://127.0.0.1:18123/api/assistant/internal/report-draft",
    ]


def test_callback_http_contract_does_not_use_user_token(monkeypatch):
    calls = []

    class FakeResponse:
        def __enter__(self):
            return self

        def __exit__(self, *_args):
            return None

        def read(self, _limit):
            return json.dumps([FAQ.model_dump(by_alias=True)], ensure_ascii=False).encode()

    class FakeOpener:
        def open(self, request, timeout):
            calls.append(request)
            assert request.full_url == "http://127.0.0.1:18123/api/assistant/internal/faq-search"
            assert request.get_method() == "POST"
            assert request.get_header("X-repair-assistant-grant") == SIGNAL["callbackGrant"]
            assert request.get_header("Authorization") is None
            assert json.loads(request.data) == {"query": "照明"}
            assert timeout == 1.0
            return FakeResponse()

    monkeypatch.setattr("urllib.request.build_opener", lambda *_args: FakeOpener())
    assert search_faq(AssistantInput.model_validate(SIGNAL), "照明", 1.0) == [FAQ]
    assert len(calls) == 1


@pytest.mark.parametrize(
    "raw",
    [
        tool("灯", name="anything_else"),
        tool(""),
        tool("x" * 51),
        tool_batch([]),
        tool_batch(
            [
                {
                    "index": 1,
                    "id": "a",
                    "type": "function",
                    "function": {"name": "search_faq", "arguments": '{"query":"a"}'},
                }
            ]
        ),
        tool_batch(
            [
                {
                    "id": "a",
                    "type": "function",
                    "function": {"name": "search_faq", "arguments": '{"query":"a","query":"b"}'},
                }
            ]
        ),
        tool_batch(
            [
                {
                    "id": "a",
                    "type": "function",
                    "function": {
                        "name": "search_faq",
                        "arguments": '{"query":"a","url":"http://x"}',
                    },
                }
            ]
        ),
        tool_batch(
            [
                {
                    "id": str(i),
                    "type": "function",
                    "function": {"name": "search_faq", "arguments": '{"query":"a"}'},
                }
                for i in range(3)
            ]
        ),
    ],
)
def test_invalid_tool_call_executes_nothing(raw):
    calls = []

    def transport(*_args):
        calls.append(1)
        return raw

    def forbidden(*_args):
        raise AssertionError("invalid tools never reach Java")

    result = asyncio.run(
        mock_assistant("mock-key", transport=transport, knowledge_search=forbidden).run(
            AssistantInput.model_validate(SIGNAL)
        )
    )
    assert result.status == "NEEDS_DISPATCH" and calls == [1]


def test_tool_budget_and_repeated_query():
    searches = []
    results = iter([tool("照明"), tool("照明", call_id="call-2"), tool("台灯", call_id="call-3")])

    def search(_signal, query, _timeout):
        searches.append(query)
        return [FAQ]

    result = asyncio.run(
        mock_assistant("mock-key", transport=lambda *_: next(results), knowledge_search=search).run(
            AssistantInput.model_validate(SIGNAL)
        )
    )
    assert searches == ["照明"]
    assert result.status == "NEEDS_DISPATCH"
    assert result.faq_id is None


def test_first_fault_help_requires_actual_search_and_final_polite_prompt():
    calls = []
    queries = []
    outputs = iter(
        [
            prediction(status="ASK_USER", question="请提供楼栋和房间号。"),
            tool("照明"),
            prediction(status="ASK_USER", question="请提供楼栋和房间号。"),
        ]
    )

    def provider(request, _timeout):
        calls.append(json.loads(request.data))
        return next(outputs)

    def search(_signal, query, _timeout):
        queries.append(query)
        return []

    result = asyncio.run(
        mock_assistant("mock-key", transport=provider, knowledge_search=search).run(
            AssistantInput.model_validate(SIGNAL)
        )
    )
    assert queries == ["照明"] and len(calls) == 3
    assert calls[1]["tool_choice"] == "required"
    assert result.status == "ASK_USER" and result.followup_count == 1
    assert result.question == "请提供楼栋和房间号。"

    def no_search(*_args):
        raise AssertionError("explicit report must not search")

    result = asyncio.run(
        mock_assistant(
            "mock-key",
            transport=lambda *_: prediction(status="USER_REQUESTED_REPORT"),
            knowledge_search=no_search,
        ).run(AssistantInput.model_validate(SIGNAL))
    )
    assert result.status == "USER_REQUESTED_REPORT"


@pytest.mark.contract
def test_real_empty_faq_needs_dispatch_still_asks_two_useful_questions():
    """真实工具返回空且模型没有主动问：第一次补位置，第二次补时间/影响，第三次收尾。"""
    queries = []

    def empty_search(_signal, query, _timeout):
        queries.append(query)
        return []

    def turn(signal, query=None):
        packets = (
            [tool(query), prediction(status="NEEDS_DISPATCH", title="供电异常", description="停电")]
            if query
            else [prediction(status="NEEDS_DISPATCH", title="供电异常", description="停电")]
        )
        outputs = iter(packets)
        return asyncio.run(
            mock_assistant(
                "mock-key",
                transport=lambda *_: next(outputs),
                knowledge_search=empty_search,
            ).run(AssistantInput.model_validate(signal))
        )

    # 与真实 Java 脱敏后的无地点事实一致，不依赖模型自己输出 ASK_USER。
    first = turn({**SIGNAL, "description": "[已隐藏]停电了"}, "寝室停电")
    assert first.status == "ASK_USER" and first.followup_count == 1 and first.can_ask
    assert "维修工" in first.reply and "楼栋" in first.question
    assert first.faq_id is None and first.action_ids == []
    hist = [
        {"role": "user", "content": "[已隐藏]停电了"},
        {"role": "assistant", "content": first.reply},
    ]
    second = turn(
        {
            **SIGNAL,
            "description": "[已隐藏] [已隐藏]",
            "history": hist,
            "followupCount": 1,
            "locationKnown": True,
        }
    )
    assert second.status == "ASK_USER" and second.followup_count == 2 and not second.can_ask
    assert "什么时候" in second.question and "影响范围" in second.question
    assert "楼栋" not in second.question
    hist += [
        {"role": "user", "content": "[已隐藏] [已隐藏]"},
        {"role": "assistant", "content": second.reply},
    ]
    final = turn(
        {
            **SIGNAL,
            "description": "昨晚开始，只有本室",
            "history": hist,
            "followupCount": 2,
            "locationKnown": True,
        }
    )
    assert final.status == "NEEDS_DISPATCH" and final.followup_count == 2
    assert final.question is None and not final.can_ask and "提交工单" in final.reply
    assert queries == ["寝室停电"]  # 位置/时间补全不重复调用检索。


def test_real_provider_partial_ask_json_keeps_known_facts_and_continues():
    # 实测 DeepSeek 追问只给 status/question/confidence，未必生成 title/description。
    partial = json.dumps(
        {
            "choices": [
                {
                    "finish_reason": "stop",
                    "message": {
                        "role": "assistant",
                        "content": json.dumps(
                            {
                                "status": "ASK_USER",
                                "question": "暂时无法确认原因。请补充设备在哪个具体位置？如果方便，也可以发一张照片。",
                                "confidence": 0.7,
                            },
                            ensure_ascii=False,
                        ),
                    },
                }
            ]
        }
    ).encode()
    outputs = iter([tool("饮水机"), partial])
    signal = AssistantInput.model_validate({**SIGNAL, "description": "饮水机一直有异常声响。"})
    result = asyncio.run(
        mock_assistant(
            "mock-key", transport=lambda *_: next(outputs), knowledge_search=lambda *_: []
        ).run(signal)
    )
    assert result.status == "ASK_USER" and result.followup_count == 1
    assert result.question and "位置" in result.question
    assert "饮水机" in result.title and "饮水机" in result.description and result.faq_id is None


def test_empty_faq_with_sufficient_report_details_stops_naturally():
    outputs = iter([tool("灯不亮"), prediction(status="NEEDS_DISPATCH")])
    result = asyncio.run(
        mock_assistant(
            "mock-key",
            transport=lambda *_: next(outputs),
            knowledge_search=lambda *_: [],
        ).run(
            AssistantInput.model_validate(
                {
                    **SIGNAL,
                    "description": "[已隐藏] 昨晚开始灯不亮，只有本室",
                    "locationKnown": True,
                }
            )
        )
    )
    assert result.status == "NEEDS_DISPATCH" and result.question is None
    assert result.followup_count == 0 and not result.can_ask
    assert "提交工单" in result.reply
    assert "暂时无法确认故障原因" in result.reply


def test_empty_faq_after_generic_location_and_repeated_question_does_not_repeat():
    outputs = iter([prediction(status="ASK_USER", question="请提供具体楼栋和房间号。")])
    result = asyncio.run(
        mock_assistant(
            "mock-key",
            transport=lambda *_: next(outputs),
        ).run(
            AssistantInput.model_validate(
                {
                    **SIGNAL,
                    "description": "我暂时说不清具体位置",
                    "followupCount": 1,
                    "history": [
                        {"role": "user", "content": "寝室灯不亮"},
                        {"role": "assistant", "content": "方便告诉我具体楼栋和房间号吗？"},
                    ],
                }
            )
        )
    )
    assert result.status == "ASK_USER" and result.followup_count == 2
    assert "什么时候" in result.question and "楼栋" not in result.question


def test_photo_only_can_use_same_generic_followup_when_no_faq():
    outputs = iter([tool("设施故障"), prediction(status="NEEDS_DISPATCH")])
    result = asyncio.run(
        mock_assistant(
            "mock-key",
            transport=lambda *_: next(outputs),
            knowledge_search=lambda *_: [],
        ).run(
            AssistantInput.model_validate(
                {
                    **SIGNAL,
                    "description": "仅根据所选图片诊断",
                    "images": [JPEG],
                }
            )
        )
    )
    assert result.status == "ASK_USER" and result.followup_count == 1
    assert "故障现象" in result.question and "位置" in result.question


def test_unavailable_search_is_not_false_empty_and_keeps_direct_report():
    outputs = iter([tool("照明"), prediction(status="NEEDS_DISPATCH")])
    payloads = []

    def provider(request, _timeout):
        payloads.append(json.loads(request.data))
        return next(outputs)

    def unavailable(*_args):
        raise OSError("local callback unavailable")

    result = asyncio.run(
        mock_assistant(
            "mock-key",
            transport=provider,
            knowledge_search=unavailable,
        ).run(AssistantInput.model_validate(SIGNAL))
    )
    assert json.loads(payloads[1]["messages"][-1]["content"]) == {
        "status": "unavailable",
        "results": [],
    }
    assert result.status == "NEEDS_DISPATCH" and result.source == "OFFLINE"
    assert result.question is None and result.faq_id is None and not result.can_ask
    assert "维修工" in result.reply


def test_direct_report_intent_does_not_wait_for_any_missing_field_or_model():
    def forbidden(*_args):
        raise AssertionError("explicit report must not call model or search")

    result = asyncio.run(
        mock_assistant(
            "mock-key",
            transport=forbidden,
            knowledge_search=forbidden,
        ).run(AssistantInput.model_validate({**SIGNAL, "description": "直接报修吧"}))
    )
    assert result.status == "USER_REQUESTED_REPORT" and result.question is None
    assert result.followup_count == 0 and not result.can_ask


def test_forged_faq_or_stale_version_cannot_answer():
    signal = AssistantInput.model_validate(SIGNAL)
    direct = asyncio.run(mock_assistant("mock-key", transport=lambda *_: prediction()).run(signal))
    assert direct.status == "NEEDS_DISPATCH" and "维修工" in direct.reply
    for invalid in [prediction(faqId="2"), prediction(faqVersion=1)]:
        results = iter([tool("照明"), invalid])
        result = asyncio.run(
            mock_assistant(
                "mock-key", transport=lambda *_: next(results), knowledge_search=lambda *_: [FAQ]
            ).run(signal)
        )
        assert result.status == "NEEDS_DISPATCH" and result.faq_id is None
        assert "维修工" in result.reply and FAQ.answer not in result.reply


def test_followup_budget_two_and_dynamic_questions():
    first = prediction(status="ASK_USER", question="哪个宿舍楼、哪个房间？")
    second = prediction(status="ASK_USER", question="方便提供现场照片吗？")
    for count, raw, expected in [(0, first, 1), (1, second, 2), (2, second, 2)]:
        signal = AssistantInput.model_validate({**SIGNAL, "followupCount": count})
        result = parse_response(raw, signal)
        assert result is not None
        assert result.followup_count == expected
        if count < 2:
            assert result.status == "ASK_USER" and result.question in result.reply
            assert "楼" in result.reply if count == 0 else "照片" in result.reply
        else:
            assert result.status == "NEEDS_DISPATCH" and result.question is None
        assert result.can_ask == (expected < 2)
    repeated = AssistantInput.model_validate(
        {
            **SIGNAL,
            "followupCount": 1,
            "history": [{"role": "assistant", "content": "暂时无法确定：哪个宿舍楼、哪个房间？"}],
        }
    )
    result = parse_response(first, repeated)
    assert result is not None and result.status == "NEEDS_DISPATCH" and result.followup_count == 1


@pytest.mark.parametrize(
    "changes,expected",
    [
        ({"status": "ASK_USER", "question": "灯有指示吗？"}, "ASK_USER"),
        ({"status": "NEEDS_DISPATCH"}, "NEEDS_DISPATCH"),
        ({"status": "USER_REQUESTED_REPORT"}, "USER_REQUESTED_REPORT"),
        ({"status": "BUDGET_EXHAUSTED"}, "BUDGET_EXHAUSTED"),
        ({"status": "EMERGENCY"}, "EMERGENCY"),
        ({"confidence": 0.74}, "FAQ_GUIDANCE"),
        ({"faqId": None}, None),
        ({"faqId": "999"}, "NEEDS_DISPATCH"),
        ({"faqId": "faq-step:1:1:1"}, None),
        ({"actionIds": ["999"]}, None),
        ({"status": "ASK_USER"}, "NEEDS_DISPATCH"),
        ({"status": "ASK_USER", "question": "可以先断 电吗？"}, "NEEDS_DISPATCH"),
        ({"status": "ASK_USER", "question": "请拆开插座看看吗？"}, "NEEDS_DISPATCH"),
        ({"status": "ASK_USER", "question": "请继续描述"}, "ASK_USER"),
        ({"question": "灯是否亮？"}, None),
        ({"status": "CREATE_TICKET"}, None),
        ({"extra": "forged"}, None),
        ({"confidence": -1}, None),
    ],
)
def test_provider_output_limits_and_safety(changes, expected):
    result = parse_response(prediction(**changes), AssistantInput.model_validate(SIGNAL), [FAQ])
    assert (result.status if result else None) == expected
    if result:
        assert result.action_ids == [] and result.causes == []


@pytest.mark.parametrize(
    "raw",
    [
        b"x" * 65537,
        b"not json",
        b'{"choices":[]}',
        b'{"choices":[{"finish_reason":"length"}]}',
        b'{"choices":[{"finish_reason":"stop","message":{"content":"{\\"x\\":1,\\"x\\":2}"}}]}',
    ],
    ids=["oversize", "not-json", "no-choices", "truncated", "duplicate-keys"],
)
def test_malformed_provider_replies(raw):
    assert parse_response(raw, AssistantInput.model_validate(SIGNAL)) is None


def test_risk_and_offline_short_circuit():
    def forbidden(*_args):
        raise AssertionError("must not call provider")

    agent = mock_assistant("mock-key", transport=forbidden)
    risky = AssistantInput.model_validate({**SIGNAL, "description": "冒烟"})
    prior = AssistantInput.model_validate(
        {**SIGNAL, "history": [{"role": "user", "content": "闻到燃气味"}]}
    )
    for signal in (risky, prior):
        result = asyncio.run(agent.run(signal))
        assert result.status == "EMERGENCY" and result.source == "SAFETY"
    offline = mock_assistant(None, offline=True)
    assert asyncio.run(offline.run(AssistantInput.model_validate(SIGNAL))).source == "OFFLINE"
    normal = AssistantInput.model_validate(
        {
            **SIGNAL,
            "description": "停电，没有冒烟，没有漏电",
            "history": [{"role": "assistant", "content": "请描述现象"}],
        }
    )
    result = asyncio.run(
        mock_assistant("mock-key", transport=lambda *_: prediction(status="NEEDS_DISPATCH")).run(
            normal
        )
    )
    assert result.status == "ASK_USER" and result.source == "AI"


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
    def transport(*_args):
        if mode == "timeout":
            raise TimeoutError()
        if mode == "network":
            raise OSError()
        if mode == "http":
            raise urllib.error.HTTPError("https://api.deepseek.com", 503, "unavailable", {}, None)
        return b"invalid"

    result = asyncio.run(
        mock_assistant("mock-key", transport=transport).run(AssistantInput.model_validate(SIGNAL))
    )
    assert result.status == expected and result.action_ids == []


def test_whole_graph_deadline_and_concurrency_limit():
    def blocked(*_args):
        time.sleep(0.1)
        return prediction()

    agent = mock_assistant("mock-key", timeout_seconds=0.02, transport=blocked)
    result = asyncio.run(agent.run(AssistantInput.model_validate(SIGNAL)))
    assert result.status == "BUDGET_EXHAUSTED"
    fast = mock_assistant("mock-key", transport=lambda *_: prediction())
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
    monkeypatch.setenv("REPAIR_AGENT_TOKEN", "local-test")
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


def test_faq_text_only_from_real_current_candidate():
    signal = AssistantInput.model_validate(SIGNAL)
    result = parse_response(prediction(), signal, [FAQ])
    assert result is not None and result.faq_id == "1" and result.reply == FAQ.answer
    assert parse_response(prediction(actionIds=["2"]), signal, [FAQ]) is None
    with pytest.raises(ValidationError):
        AssistantInput.model_validate({**SIGNAL, "knowledge": [{"faqId": "1"}]})
    with pytest.raises(ValidationError):
        AssistantInput.model_validate({**SIGNAL, "callbackGrant": "not-a-capability"})
