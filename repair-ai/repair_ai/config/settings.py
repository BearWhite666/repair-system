from __future__ import annotations

import math
import os
import re
from collections.abc import Mapping
from dataclasses import dataclass, field
from pathlib import Path

from dotenv import dotenv_values

ENV_FILE = Path(__file__).resolve().parents[2] / ".env"
ENDPOINT = "https://api.deepseek.com/chat/completions"
MODEL = "deepseek-flash"
ALLOWED_ENDPOINTS = frozenset({ENDPOINT, "https://api.deepseek.com/v1/chat/completions"})


def validate_target(endpoint: str, model: str) -> None:
    """Reject endpoints outside the official allowlist or invalid model identifiers."""

    if endpoint not in ALLOWED_ENDPOINTS:
        raise ValueError("DEEPSEEK_API_URL must be an official DeepSeek chat-completions HTTPS URL")
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9._-]{0,127}", model):
        raise ValueError("DEEPSEEK_MODEL must be a valid model identifier")


def validate_api_key(key: str | None) -> str:
    """Return a nonempty visible-ASCII key or raise ValueError without disclosing it."""

    stripped = (key or "").strip(" 	")
    if not stripped:
        raise ValueError("DEEPSEEK_API_KEY is required")
    if any(not 33 <= ord(char) <= 126 for char in stripped):
        raise ValueError("DEEPSEEK_API_KEY must contain visible ASCII characters")
    return stripped


def configuration_values() -> dict[str, str | None]:
    """Merge the project dotenv and process environment, giving the process precedence."""

    file_values = dotenv_values(ENV_FILE, interpolate=False, encoding="utf-8-sig")
    return {**file_values, **os.environ}


def timeout_value(values: Mapping[str, str | None], key: str, default: float) -> float:
    """Parse the named timeout in seconds or raise ValueError for invalid values."""

    try:
        raw = values.get(key, default)
        if raw is None:
            raise ValueError
        value = float(raw)
    except (ValueError, TypeError):
        raise ValueError(f"{key} must be greater than 0 and at most 60") from None
    validate_timeout(value, key)
    return value


def validate_timeout(value: float, key: str) -> None:
    """Require a finite timeout greater than zero and no longer than sixty seconds."""

    if not math.isfinite(value) or not 0 < value <= 60:
        raise ValueError(f"{key} must be greater than 0 and at most 60")


@dataclass(frozen=True)
class DeepSeekSettings:
    """Hold validated provider settings and separate service and evaluation timeouts."""

    endpoint: str = ENDPOINT
    model: str = MODEL
    api_key: str | None = field(default=None, repr=False)
    timeout_seconds: float = 2.5
    eval_timeout_seconds: float = 8.0

    def __post_init__(self) -> None:
        validate_target(self.endpoint, self.model)
        validate_timeout(self.timeout_seconds, "REPAIR_AI_TIMEOUT_SECONDS")
        validate_timeout(self.eval_timeout_seconds, "REPAIR_AI_EVAL_TIMEOUT_SECONDS")

    @classmethod
    def from_values(cls, values: Mapping[str, str | None]) -> DeepSeekSettings:
        """Construct provider settings from an explicit mapping and configured defaults."""

        return cls(
            endpoint=values.get("DEEPSEEK_API_URL") or ENDPOINT,
            model=values.get("DEEPSEEK_MODEL") or MODEL,
            api_key=values.get("DEEPSEEK_API_KEY"),
            timeout_seconds=timeout_value(values, "REPAIR_AI_TIMEOUT_SECONDS", 2.5),
            eval_timeout_seconds=timeout_value(values, "REPAIR_AI_EVAL_TIMEOUT_SECONDS", 8.0),
        )

    @classmethod
    def from_env(cls) -> DeepSeekSettings:
        """Load provider settings from the project dotenv and process environment."""

        return cls.from_values(configuration_values())


@dataclass(frozen=True)
class Settings:
    """Hold validated internal server authentication, mode, and provider settings."""

    token: str = field(repr=False)
    mode: str = "offline"
    api_key: str | None = field(default=None, repr=False)
    timeout_seconds: float = 2.5
    endpoint: str = ENDPOINT
    model: str = MODEL

    def __post_init__(self) -> None:
        token = self.token.strip()
        if not token or not token.isascii() or any(not 33 <= ord(char) <= 126 for char in token):
            raise ValueError("REPAIR_AGENT_TOKEN must contain visible ASCII characters")
        object.__setattr__(self, "token", token)
        if self.mode not in {"offline", "deepseek"}:
            raise ValueError("REPAIR_AI_MODE must be offline or deepseek")
        if self.mode == "deepseek":
            validate_api_key(self.api_key)
        validate_timeout(self.timeout_seconds, "REPAIR_AI_TIMEOUT_SECONDS")
        validate_target(self.endpoint, self.model)

    @classmethod
    def from_env(cls) -> Settings:
        """Load service configuration and enforce its mode and credential requirements."""

        values = configuration_values()
        deepseek = DeepSeekSettings.from_values(values)
        return cls(
            token=values.get("REPAIR_AGENT_TOKEN") or "",
            mode=values.get("REPAIR_AI_MODE") or "offline",
            api_key=deepseek.api_key,
            timeout_seconds=deepseek.timeout_seconds,
            endpoint=deepseek.endpoint,
            model=deepseek.model,
        )
