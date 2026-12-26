from argparse import ArgumentParser

import uvicorn


def main() -> None:
    """Parse the local server port and start the loopback-only FastAPI application."""

    parser = ArgumentParser()
    parser.add_argument("--port", type=int, default=18765)
    args = parser.parse_args()
    uvicorn.run(
        "repair_ai.app:create_app",
        factory=True,
        host="127.0.0.1",
        port=args.port,
        access_log=False,
        proxy_headers=False,
        limit_concurrency=32,
    )


if __name__ == "__main__":
    main()
