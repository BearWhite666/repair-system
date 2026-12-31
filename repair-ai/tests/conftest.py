"""测试不读取开发者 dotenv 文件，也不调用真实服务。"""

import socket
from pathlib import Path
from tempfile import TemporaryDirectory

import pytest
from pytest_socket import SocketConnectBlockedError


def pytest_configure(config):
    """在用例收集前设置测试专用环境，并阻止外部 DNS 查询。"""
    from repair_ai.config import settings

    patch = pytest.MonkeyPatch()
    directory = TemporaryDirectory(prefix="repair-ai-test-config-")
    config._repair_ai_isolation = (patch, directory)
    patch.setattr(settings, "ENV_FILE", Path(directory.name) / ".env")
    for name, value in {
        "DEEPSEEK_API_KEY": "synthetic-debug-key",
        "DEEPSEEK_API_URL": settings.ENDPOINT,
        "DEEPSEEK_MODEL": settings.MODEL,
        "REPAIR_AI_TIMEOUT_SECONDS": "2.5",
        "REPAIR_AI_EVAL_TIMEOUT_SECONDS": "8",
        "REPAIR_AI_MODE": "offline",
        "REPAIR_ASSISTANT_MODE": "offline",
        "REPAIR_ASSISTANT_TIMEOUT_SECONDS": "6.5",
        "REPAIR_AGENT_TOKEN": "synthetic-internal-token",
        "LANGSMITH_TRACING": "false",
        "LANGCHAIN_TRACING": "false",
        "LANGCHAIN_TRACING_V2": "false",
    }.items():
        patch.setenv(name, value)
    for name in ("LANGSMITH_API_KEY", "LANGCHAIN_API_KEY"):
        patch.delenv(name, raising=False)

    # pytest-socket 阻止非回环 TCP 连接；这里同时禁止外部 DNS 查询，
    # 确保误启用真实模型服务时也无法解析外部地址。
    original = socket.getaddrinfo
    allowed = [None, "localhost", "127.0.0.1", "::1"]

    def loopback_resolution(host, *args, **kwargs):
        if host not in allowed:
            raise SocketConnectBlockedError(allowed[1:], host)
        return original(host, *args, **kwargs)

    patch.setattr(socket, "getaddrinfo", loopback_resolution)


def pytest_unconfigure(config):
    resources = getattr(config, "_repair_ai_isolation", None)
    if resources is not None:
        patch, directory = resources
        patch.undo()
        directory.cleanup()


def pytest_collection_modifyitems(items):
    """就地分类用例，确保原有 37 个测试节点标识保持不变。"""
    for item in items:
        if any(item.get_closest_marker(name) for name in ("unit", "integration", "contract")):
            continue
        if item.path.name == "test_service.py" or "http_and_evaluation" in item.name:
            item.add_marker(pytest.mark.integration)
        elif item.path.name == "test_agent_triage.py" or "guarded" in item.path.name:
            item.add_marker(pytest.mark.contract)
        else:
            item.add_marker(pytest.mark.unit)
