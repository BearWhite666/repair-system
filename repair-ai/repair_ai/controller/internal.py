import asyncio
import json
from typing import Any

from fastapi import APIRouter, Depends, HTTPException, Request
from langsmith import tracing_context
from starlette.requests import ClientDisconnect

from repair_ai.filter.auth import require_service_token
from repair_ai.service.agent.assistant import (
    MAX_REQUEST_BYTES as MAX_ASSISTANT_REQUEST_BYTES,
)
from repair_ai.service.agent.assistant import (
    AssistantInput,
    DiagnosticAssistant,
)
from repair_ai.service.agent.foundation import AgentRuntime
from repair_ai.service.agent.triage import Decision, EmergencyAgent, Signal

router = APIRouter()
MAX_REQUEST_BYTES = 8192


@router.get("/health/live")
async def live() -> dict[str, str]:
    """返回内部 HTTP 服务的存活状态。"""

    return {"status": "ok"}


@router.get("/health/ready")
async def ready(request: Request) -> dict[str, str]:
    """返回应用就绪状态；未就绪时返回 HTTP 503。"""

    if not request.app.state.ready:
        raise HTTPException(503, "service_unavailable")
    return {"status": "ok"}


@router.get("/internal/v1/agent/smoke", dependencies=[Depends(require_service_token)])
async def smoke(request: Request) -> dict[str, object]:
    """执行经过鉴权的离线探测；结果不可用时返回 HTTP 503。"""

    with tracing_context(enabled=False):
        agent: AgentRuntime = request.app.state.smoke_agent
        result = await agent.run()
    if result.status != "ok":
        raise HTTPException(503, "agent_unavailable")
    return {"status": result.status, "text": result.text, "calls": result.calls}


def unique_keys(pairs: list[tuple[str, Any]]) -> dict[str, Any]:
    """构造 JSON 对象，并拒绝重复的键。"""

    result: dict[str, Any] = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("duplicate JSON key")
        result[key] = value
    return result


async def read_signal(request: Request) -> Signal:
    """校验请求媒体类型、声明大小、读取流的大小上限及最小请求结构。"""

    media_type = request.headers.get("content-type", "").split(";", 1)[0].strip().lower()
    if media_type != "application/json" or "transfer-encoding" in request.headers:
        raise HTTPException(415, "unsupported_content")
    lengths = request.headers.getlist("content-length")
    if len(lengths) != 1 or not lengths[0].isascii() or not lengths[0].isdigit():
        raise HTTPException(400, "invalid_size")
    digits = lengths[0].lstrip("0")
    if not digits:
        raise HTTPException(400, "invalid_size")
    if len(digits) > 4 or int(digits) > MAX_REQUEST_BYTES:
        raise HTTPException(413, "payload_too_large")
    size = int(digits)
    data = bytearray()
    try:
        async with asyncio.timeout(5):
            async for chunk in request.stream():
                if len(data) + len(chunk) > MAX_REQUEST_BYTES:
                    raise HTTPException(413, "payload_too_large")
                data.extend(chunk)
        if len(data) != size:
            raise ValueError("size mismatch")
        return Signal.from_json(json.loads(data, object_pairs_hook=unique_keys))
    except TimeoutError:
        raise HTTPException(408, "request_timeout") from None
    except (ValueError, RecursionError, ClientDisconnect):
        raise HTTPException(400, "invalid_signal") from None


@router.post("/v1/triage", dependencies=[Depends(require_service_token)])
async def triage(request: Request, signal: Signal = Depends(read_signal)) -> dict[str, object]:
    """在服务时限内对已鉴权的险情信号进行分类，否则转入人工核查。"""

    agent: EmergencyAgent | None = request.app.state.triage_agent
    if agent is None:
        result = Decision("unavailable")
    else:
        try:
            with tracing_context(enabled=False):
                async with asyncio.timeout(request.app.state.settings.timeout_seconds):
                    result = await agent.classify_async(signal)
        except TimeoutError:
            result = Decision("timeout")
    return {
        "status": result.status,
        "prediction": result.prediction,
        "actual": result.route(),
        "latencyMs": result.latency_ms,
        "httpStatus": result.http_status,
    }


async def read_assistant(request: Request) -> AssistantInput:
    """单独验证图文内部入口的请求大小、媒体类型、严谨 JSON 和图片结构。"""
    media_type = request.headers.get("content-type", "").split(";", 1)[0].strip().lower()
    if media_type != "application/json" or "transfer-encoding" in request.headers:
        raise HTTPException(415, "unsupported_content")
    lengths = request.headers.getlist("content-length")
    if len(lengths) != 1 or not lengths[0].isascii() or not lengths[0].isdigit():
        raise HTTPException(400, "invalid_size")
    digits = lengths[0].lstrip("0")
    if not digits:
        raise HTTPException(400, "invalid_size")
    if len(digits) > 8 or int(digits) > MAX_ASSISTANT_REQUEST_BYTES:
        raise HTTPException(413, "payload_too_large")
    size = int(digits)
    data = bytearray()
    try:
        async with asyncio.timeout(5):
            async for chunk in request.stream():
                if len(data) + len(chunk) > MAX_ASSISTANT_REQUEST_BYTES:
                    raise HTTPException(413, "payload_too_large")
                data.extend(chunk)
        if len(data) != size:
            raise ValueError("size mismatch")
        return AssistantInput.model_validate(json.loads(data, object_pairs_hook=unique_keys))
    except TimeoutError:
        raise HTTPException(408, "request_timeout") from None
    except (ValueError, RecursionError, ClientDisconnect):
        raise HTTPException(400, "invalid_assistant_request") from None


@router.post("/internal/v1/assistant/turn", dependencies=[Depends(require_service_token)])
async def assistant_turn(
    request: Request, signal: AssistantInput = Depends(read_assistant)
) -> dict[str, object]:
    """仅鉴权 Java 能提交有界图文诊断；不接受用户身份、日志文本或业务写命令。"""
    agent: DiagnosticAssistant = request.app.state.assistant_agent
    result = await agent.run(signal)
    return result.model_dump(exclude_none=True, by_alias=True)
