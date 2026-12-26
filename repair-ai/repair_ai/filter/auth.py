from hmac import compare_digest

from fastapi import HTTPException, Request


def require_service_token(request: Request) -> None:
    """Require exactly one matching Bearer token or raise HTTP 401."""

    tokens = request.headers.getlist("authorization")
    expected = f"Bearer {request.app.state.settings.token}".encode()
    if len(tokens) != 1 or not compare_digest(tokens[0].encode(), expected):
        raise HTTPException(401, "unauthorized", headers={"WWW-Authenticate": "Bearer"})
