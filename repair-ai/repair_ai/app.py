import logging
from collections.abc import AsyncIterator, Awaitable, Callable
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException
from starlette.responses import Response

from repair_ai.config.settings import Settings
from repair_ai.controller.internal import router
from repair_ai.service.agent.assistant import DiagnosticAssistant
from repair_ai.service.agent.foundation import build_offline_agent
from repair_ai.service.agent.triage import EmergencyAgent
from repair_ai.util.observability import trace_request


def create_app(
    settings: Settings | None = None,
    *,
    triage_agent: EmergencyAgent | None = None,
    assistant_agent: DiagnosticAssistant | None = None,
) -> FastAPI:
    """组装 FastAPI 应用，并使用服务令牌保护内部 Agent 路由。"""
    settings = settings if settings is not None else Settings.from_env()

    @asynccontextmanager
    async def lifespan(app: FastAPI) -> AsyncIterator[None]:
        app.state.smoke_agent = build_offline_agent()
        app.state.triage_agent = triage_agent
        if triage_agent is None and settings.mode == "deepseek":
            app.state.triage_agent = EmergencyAgent(
                settings.api_key,
                timeout_seconds=settings.timeout_seconds,
                endpoint=settings.endpoint,
                model=settings.model,
            )
        app.state.assistant_agent = assistant_agent or DiagnosticAssistant(
            settings.api_key,
            timeout_seconds=settings.assistant_timeout_seconds,
            endpoint=settings.endpoint,
            model=settings.model,
            offline=settings.assistant_mode != "deepseek",
        )
        app.state.ready = True
        try:
            yield
        finally:
            app.state.ready = False

    app = FastAPI(lifespan=lifespan, docs_url=None, redoc_url=None, openapi_url=None)
    app.state.settings = settings
    app.state.ready = False
    app.include_router(router)

    @app.middleware("http")
    async def safe_errors(
        request: Request, call_next: Callable[[Request], Awaitable[Response]]
    ) -> Response:
        try:
            return await call_next(request)
        except Exception as error:
            logging.getLogger(__name__).error(
                "request_failed trace_id=%s error_type=%s",
                request.state.trace_id,
                type(error).__name__,
            )
            return JSONResponse({"error": "internal_error"}, status_code=500)

    app.middleware("http")(trace_request)

    @app.exception_handler(HTTPException)
    async def http_error(_request: Request, error: HTTPException) -> JSONResponse:
        code = {404: "not_found", 405: "method_not_allowed"}.get(error.status_code, error.detail)
        return JSONResponse({"error": code}, status_code=error.status_code, headers=error.headers)

    return app
