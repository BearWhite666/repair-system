import unittest

from langchain_core.language_models.fake_chat_models import FakeListChatModel

from repair_ai.service.agent.foundation import READY, AgentResult, build_agent, build_offline_agent


class FoundationTest(unittest.IsolatedAsyncioTestCase):
    async def test_fixed_offline_probe(self):
        self.assertEqual(await build_offline_agent().run(), AgentResult("ok", READY, 1))

    async def test_unexpected_output_is_not_returned(self):
        runtime = build_agent(FakeListChatModel(responses=["unexpected"], cache=False))
        self.assertEqual(await runtime.run(), AgentResult("invalid", None, 1))

    async def test_slow_call_is_bounded(self):
        runtime = build_agent(
            FakeListChatModel(responses=[READY], sleep=0.2, cache=False), timeout_seconds=0.01
        )
        self.assertEqual(await runtime.run(), AgentResult("timeout", None, 1))
