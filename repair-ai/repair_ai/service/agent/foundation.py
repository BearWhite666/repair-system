"""Run one fixed offline prompt through the shared graph stack."""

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
    """Represent the offline probe outcome, optional text, and number of model calls."""

    status: Status
    text: str | None
    calls: int


class AgentState(TypedDict, total=False):
    """Carry the result produced by the fixed graph probe."""

    result: AgentResult


class AgentRuntime:
    """Hold the compiled graph and run each probe with an isolated state."""

    def __init__(self, model: BaseChatModel, timeout_seconds: float):
        """Compile an isolated probe graph with a finite positive model timeout."""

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
        """Invoke the offline probe graph and return its final result with tracing disabled."""

        with tracing_context(enabled=False):
            result = cast(AgentState, await self._graph.ainvoke({}))
            return result["result"]


def build_agent(model: BaseChatModel, timeout_seconds: float = 1.0) -> AgentRuntime:
    """Wrap a chat model and timeout in the single-probe graph runtime."""

    return AgentRuntime(model, timeout_seconds)


def build_offline_agent() -> AgentRuntime:
    """Create the deterministic fake-model probe without external provider requests."""

    return build_agent(FakeListChatModel(responses=[READY], cache=False))
