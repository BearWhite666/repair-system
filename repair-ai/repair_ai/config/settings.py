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
    """拒绝不在官方端点白名单内的地址及不合法的模型标识。"""

    if endpoint not in ALLOWED_ENDPOINTS:
        raise ValueError("DEEPSEEK_API_URL must be an official DeepSeek chat-completions HTTPS URL")
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9._-]{0,127}", model):
        raise ValueError("DEEPSEEK_MODEL must be a valid model identifier")


def validate_api_key(key: str | None) -> str:
    """返回非空且仅含可见 ASCII 字符的密钥；否则抛出不泄露密钥的 ValueError。"""

    stripped = (key or "").strip(" 	")
    if not stripped:
        raise ValueError("DEEPSEEK_API_KEY is required")
    if any(not 33 <= ord(char) <= 126 for char in stripped):
        raise ValueError("DEEPSEEK_API_KEY must contain visible ASCII characters")
    return stripped


def configuration_values() -> dict[str, str | None]:
    """合并项目 dotenv 文件与进程环境变量，后者优先。"""

    file_values = dotenv_values(ENV_FILE, interpolate=False, encoding="utf-8-sig")
    return {**file_values, **os.environ}


def timeout_value(values: Mapping[str, str | None], key: str, default: float) -> float:
    """解析指定配置项的超时时间（秒）；无效数值将引发 ValueError。"""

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
    """要求超时时间为大于零且不超过六十秒的有限数值。"""

    if not math.isfinite(value) or not 0 < value <= 60:
        raise ValueError(f"{key} must be greater than 0 and at most 60")


@dataclass(frozen=True)
class DeepSeekSettings:
    """保存已校验的模型服务配置，以及分别用于在线服务和评测的超时时间。"""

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
        """根据显式配置映射与默认值构造模型服务配置。"""

        return cls(
            endpoint=values.get("DEEPSEEK_API_URL") or ENDPOINT,
            model=values.get("DEEPSEEK_MODEL") or MODEL,
            api_key=values.get("DEEPSEEK_API_KEY"),
            timeout_seconds=timeout_value(values, "REPAIR_AI_TIMEOUT_SECONDS", 2.5),
            eval_timeout_seconds=timeout_value(values, "REPAIR_AI_EVAL_TIMEOUT_SECONDS", 8.0),
        )

    @classmethod
    def from_env(cls) -> DeepSeekSettings:
        """从项目 dotenv 文件和进程环境变量加载模型服务配置。"""

        return cls.from_values(configuration_values())


@dataclass(frozen=True)
class Settings:
    """保存已校验的内部服务鉴权、运行模式和模型服务配置。"""

    token: str = field(repr=False)
    mode: str = "offline"
    api_key: str | None = field(default=None, repr=False)
    timeout_seconds: float = 2.5
    endpoint: str = ENDPOINT
    model: str = MODEL
    assistant_mode: str = "offline"
    assistant_timeout_seconds: float = 6.5

    def __post_init__(self) -> None:
        token = self.token.strip()
        if not token or not token.isascii() or any(not 33 <= ord(char) <= 126 for char in token):
            raise ValueError("REPAIR_AGENT_TOKEN must contain visible ASCII characters")
        object.__setattr__(self, "token", token)
        if self.mode not in {"offline", "deepseek"}:
            raise ValueError("REPAIR_AI_MODE must be offline or deepseek")
        if self.assistant_mode not in {"offline", "deepseek"}:
            raise ValueError("REPAIR_ASSISTANT_MODE must be offline or deepseek")
        if self.mode == "deepseek" or self.assistant_mode == "deepseek":
            validate_api_key(self.api_key)
        validate_timeout(self.timeout_seconds, "REPAIR_AI_TIMEOUT_SECONDS")
        validate_timeout(self.assistant_timeout_seconds, "REPAIR_ASSISTANT_TIMEOUT_SECONDS")
        if self.assistant_timeout_seconds > 7:
            raise ValueError(
                "REPAIR_ASSISTANT_TIMEOUT_SECONDS must be greater than 0 and at most 7"
            )
        validate_target(self.endpoint, self.model)

    @classmethod
    def from_env(cls) -> Settings:
        """加载服务配置，并校验运行模式与凭证是否满足要求。"""

        values = configuration_values()
        deepseek = DeepSeekSettings.from_values(values)
        return cls(
            token=values.get("REPAIR_AGENT_TOKEN") or "",
            mode=values.get("REPAIR_AI_MODE") or "offline",
            api_key=deepseek.api_key,
            timeout_seconds=deepseek.timeout_seconds,
            endpoint=deepseek.endpoint,
            model=deepseek.model,
            assistant_mode=values.get("REPAIR_ASSISTANT_MODE") or "offline",
            assistant_timeout_seconds=timeout_value(
                values, "REPAIR_ASSISTANT_TIMEOUT_SECONDS", 6.5
            ),
        )
