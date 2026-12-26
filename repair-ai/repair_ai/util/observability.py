import logging
import re
from collections.abc import Awaitable, Callable
from secrets import token_hex
from time import monotonic

from fastapi import Request
from starlette.responses import Response

logger = logging.getLogger(__name__)
TRACEPARENT = re.compile(r"00-([0-9a-f]{32})-([0-9a-f]{16})-([0-9a-f]{2})")


async def trace_request(
    request: Request, call_next: Callable[[Request], Awaitable[Response]]
) -> Response:
    """Set trace and cache-control headers; log only route, status, trace ID, and elapsed time."""

    start = monotonic()
    incoming = request.headers.getlist("traceparent")
    parent = TRACEPARENT.fullmatch(incoming[0]) if len(incoming) == 1 else None
    if parent and int(parent[1], 16) and int(parent[2], 16):
        trace_id, flags = parent[1], parent[3]
    else:
        trace_id, flags = token_hex(16), "00"
    request.state.trace_id = trace_id
    request.state.span_id = token_hex(8)
    response = await call_next(request)
    response.headers["traceparent"] = f"00-{trace_id}-{request.state.span_id}-{flags}"
    response.headers["Cache-Control"] = "no-store"
    route = request.scope.get("route")
    logger.info(
        "route=%s status=%s trace_id=%s duration_ms=%.2f",
        getattr(route, "path", "<unmatched>"),
        response.status_code,
        trace_id,
        (monotonic() - start) * 1000,
    )
    return response
