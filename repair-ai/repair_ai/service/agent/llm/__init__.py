"""固定 DeepSeek HTTPS 端点的 LangChain 适配器。"""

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
    """禁用 HTTP 重定向，防止模型服务凭证被转发至其他地址。"""

    def redirect_request(
        self, req: object, fp: object, code: int, msg: str, headers: object, newurl: str
    ) -> None:
        """不返回替代请求，使 urllib 拒绝重定向。"""

        return None


def http_transport(request: urllib.request.Request, timeout: float) -> bytes:
    """绕过进程默认代理发送模型服务请求，并限制响应数据大小。"""

    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
    with opener.open(request, timeout=timeout) as response:
        return cast(bytes, response.read(MAX_RESPONSE_BYTES + 1))


class DeepSeekModel:
    """允许注入模型服务传输层，以便对完整执行图开展离线测试。"""

    def __init__(
        self,
        key: str,
        timeout: float,
        transport: Transport,
        *,
        endpoint: str = ENDPOINT,
        model: str = MODEL,
    ) -> None:
        """配置已校验的服务目标、可注入的传输层及 LangChain 可运行组件。"""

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


class DeepSeekAssistantModel:
    """使用同一 DeepSeek 模型提供受限图文请求；不允许模型直接调用服务。"""

    def __init__(
        self,
        key: str,
        timeout: float,
        transport: Transport,
        *,
        endpoint: str = ENDPOINT,
        model: str = MODEL,
    ) -> None:
        """仅允许已校验的官方 HTTPS 目标和可注入传输。"""
        validate_target(endpoint, model)
        self._endpoint = endpoint
        self._model = model
        self._key = key
        self._timeout = timeout
        self._transport = transport

    def invoke(
        self,
        policy: str,
        messages: list[dict[str, object]],
        tools: list[dict[str, object]],
        timeout: float,
        require_tool: bool = False,
    ) -> bytes:
        """发送原生函数工具契约与已验证消息，限制本轮剩余调用时间。"""
        payload: dict[str, object] = {
            "model": self._model,
            "thinking": {"type": "disabled"},
            "temperature": 0,
            "max_tokens": 1000,
            "stream": False,
            "response_format": {"type": "json_object"},
            "messages": [{"role": "system", "content": policy}, *messages],
        }
        if tools:
            payload["tools"] = tools
            payload["tool_choice"] = "required" if require_tool else "auto"
        request = urllib.request.Request(
            self._endpoint,
            data=json.dumps(payload, ensure_ascii=False).encode(),
            method="POST",
            headers={"Authorization": "Bearer " + self._key, "Content-Type": "application/json"},
        )
        return self._transport(request, min(self._timeout, timeout))
