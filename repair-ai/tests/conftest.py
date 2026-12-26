"""Tests never read the developer dotenv or call real services."""

import socket
from pathlib import Path
from tempfile import TemporaryDirectory

import pytest
from pytest_socket import SocketConnectBlockedError


def pytest_configure(config):
    """Install test-only environment before collection and prevent external DNS lookups."""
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
        "REPAIR_AGENT_TOKEN": "synthetic-internal-token",
        "LANGSMITH_TRACING": "false",
        "LANGCHAIN_TRACING": "false",
        "LANGCHAIN_TRACING_V2": "false",
    }.items():
        patch.setenv(name, value)
    for name in ("LANGSMITH_API_KEY", "LANGCHAIN_API_KEY"):
        patch.delenv(name, raising=False)

    # pytest-socket blocks non-loopback TCP connections. Also forbid external DNS so
    # even a mistakenly enabled real provider cannot resolve an external address.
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
    """Classify in place: the original 37 node ids remain stable."""
    for item in items:
        if any(item.get_closest_marker(name) for name in ("unit", "integration", "contract")):
            continue
        if item.path.name == "test_service.py" or "http_and_evaluation" in item.name:
            item.add_marker(pytest.mark.integration)
        elif item.path.name == "test_agent_triage.py" or "guarded" in item.path.name:
            item.add_marker(pytest.mark.contract)
        else:
            item.add_marker(pytest.mark.unit)
