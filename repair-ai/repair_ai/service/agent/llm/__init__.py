"""LangChain adapter for the fixed DeepSeek HTTPS endpoint."""

import json
import urllib.request
from collections.abc import Callable
from typing import cast

from langchain_core.prompt_values import PromptValue
from langchain_core.runnables import RunnableLambda

from repair_ai.config.settings import ENDPOINT, MODEL, validate_target

MAX_RESPONSE_BYTES = 65536
Transport = Callable[[urllib.request.Request, float], bytes]


class NoRedirect(urllib.request.HTTPRedirectHandler):
    """Disable HTTP redirects so provider credentials are not forwarded to another URL."""

    def redirect_request(
        self, req: object, fp: object, code: int, msg: str, headers: object, newurl: str
    ) -> None:
        """Return no replacement request, causing urllib to reject the redirect."""

        return None


def http_transport(request: urllib.request.Request, timeout: float) -> bytes:
    """Send the provider request without ambient proxies and bound the response size."""

    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
    with opener.open(request, timeout=timeout) as response:
        return cast(bytes, response.read(MAX_RESPONSE_BYTES + 1))


class DeepSeekModel:
    """Keep the provider transport injectable for full offline graph testing."""

    def __init__(
        self,
        key: str,
        timeout: float,
        transport: Transport,
        *,
        endpoint: str = ENDPOINT,
        model: str = MODEL,
    ) -> None:
        """Configure a validated provider target, injected transport, and LangChain runnable."""

        validate_target(endpoint, model)
        self._endpoint = endpoint
        self._model = model
        self._key = key
        self._timeout = timeout
        self._transport = transport
        self.runnable = RunnableLambda(self._invoke, name="deepseek_model")

    def _invoke(self, prompt: PromptValue) -> bytes:
        messages = prompt.to_messages()
        payload = {
            "model": self._model,
            "thinking": {"type": "disabled"},
            "temperature": 0,
            "max_tokens": 256,
            "stream": False,
            "response_format": {"type": "json_object"},
            "messages": [
                {"role": role, "content": message.content}
                for role, message in zip(("system", "user"), messages, strict=True)
            ],
        }
        request = urllib.request.Request(
            self._endpoint,
            data=json.dumps(payload).encode(),
            method="POST",
            headers={"Authorization": "Bearer " + self._key, "Content-Type": "application/json"},
        )
        return self._transport(request, self._timeout)
