"""通过共用的执行图组件运行固定的离线提示词。"""

import asyncio
import math
from dataclasses import dataclass
from typing import Literal, TypedDict, cast

from langchain_core.language_models import BaseChatModel
from langchain_core.language_models.fake_chat_models import FakeListChatModel
from langchain_core.messages import HumanMessage
from langgraph.graph import END, START, StateGraph
from langsmith import tracing_context

READY = "repair-ai-ready"
Status = Literal["ok", "timeout", "invalid", "unavailable"]


@dataclass(frozen=True)
class AgentResult:
    """记录离线探测状态、可选输出文本及模型调用次数。"""

    status: Status
    text: str | None
    calls: int


class AgentState(TypedDict, total=False):
    """保存固定探测执行图产生的结果。"""

    result: AgentResult


class AgentRuntime:
    """持有已编译的执行图，并为每次探测使用独立状态。"""

    def __init__(self, model: BaseChatModel, timeout_seconds: float):
        """编译独立的探测执行图；模型超时时间须为有限正数。"""

        if not math.isfinite(timeout_seconds) or timeout_seconds <= 0:
            raise ValueError("timeout_seconds must be finite and positive")

        async def invoke(state: AgentState) -> AgentState:
            try:
                async with asyncio.timeout(timeout_seconds):
                    reply = await model.ainvoke([HumanMessage(content=f"Reply exactly {READY}")])
            except TimeoutError:
                return {"result": AgentResult("timeout", None, 1)}
            except Exception:
                return {"result": AgentResult("unavailable", None, 1)}
            if reply.content != READY:
                return {"result": AgentResult("invalid", None, 1)}
            return {"result": AgentResult("ok", READY, 1)}

        builder: StateGraph[AgentState, None, AgentState, AgentState] = StateGraph(AgentState)
        builder.add_node("probe", invoke)
        builder.add_edge(START, "probe")
        builder.add_edge("probe", END)
        self._graph = builder.compile()

    async def run(self) -> AgentResult:
        """在禁用外部追踪的情况下调用离线探测执行图，返回最终结果。"""

        with tracing_context(enabled=False):
            result = cast(AgentState, await self._graph.ainvoke({}))
            return result["result"]


def build_agent(model: BaseChatModel, timeout_seconds: float = 1.0) -> AgentRuntime:
    """将聊天模型与超时配置封装到单次探测执行图中。"""

    return AgentRuntime(model, timeout_seconds)


def build_offline_agent() -> AgentRuntime:
    """构建输出确定的模拟模型探测，不向外部模型服务发起请求。"""

    return build_agent(FakeListChatModel(responses=[READY], cache=False))
