"""Run the isolated Java/H2 test against the Python HTTP Agent and a controlled upstream."""

import json
import os
import secrets
import socket
import subprocess
from asyncio import sleep as async_sleep
from collections import Counter
from pathlib import Path
from shutil import which
from threading import Thread
from time import monotonic, sleep
from unicodedata import normalize

import uvicorn

from repair_ai.app import create_app
from repair_ai.config.settings import Settings
from repair_ai.service.agent.triage import EmergencyAgent

RESPONSES = {
    "A01": ("HAZARD", "现场配电箱持续冒烟"),
    "G01": ("REVIEW", "灯管不亮，请人工核实"),
    "U01": ("REVIEW", "无法判断，待核查"),
    "T01": None,
    "T02": ("UNSUPPORTED", "无效输出"),
    "H03": ("HAZARD", "这条本地 HTTP 响应超过 Java 请求预算"),
}


def main():
    """Confirm Python receives each supported signal once and Java persists the expected decision."""
    root = Path(__file__).resolve().parents[2]
    corpus_path = (
        root / ".BearWhite/sdlc-workflow/build/dispatch/fixtures/emergency-classification.json"
    )
    corpus = json.loads(corpus_path.read_text(encoding="utf-8"))["cases"]
    samples = {
        normalize("NFKC", case["input"]["description"]): case
        for case in corpus
        if case["id"] in RESPONSES
    }
    calls = Counter()

    def transport(request, timeout):
        """Check the complete forwarded payload and return a provider-shaped simulated response."""
        outbound = json.loads(json.loads(request.data)["messages"][1]["content"])
        case = samples.get(outbound.get("description"))
        if case is None:
            raise AssertionError("unexpected signal")
        case_id = case["id"]
        assert outbound == {
            "category": normalize("NFKC", case["input"]["category"]),
            "siteOptions": [],
            "description": normalize("NFKC", case["input"]["description"]),
        }
        calls[case_id] += 1
        if case_id == "T01":
            raise TimeoutError("simulated upstream timeout")
        route, summary = RESPONSES[case_id]
        return json.dumps(
            {
                "choices": [
                    {
                        "finish_reason": "stop",
                        "message": {
                            "content": json.dumps({"route": route, "summary": summary}),
                        },
                    }
                ]
            },
            ensure_ascii=False,
        ).encode("utf-8")

    token = secrets.token_urlsafe(32)
    mvn = which("mvn")
    if mvn is None:
        raise RuntimeError("mvn is required for the H2 loopback test")
    app = create_app(
        settings=Settings(token=token),
        triage_agent=EmergencyAgent("simulated-upstream", timeout_seconds=2.5, transport=transport),
    )

    @app.middleware("http")
    async def delay_hazard_reply(request, call_next):
        """Make the H03 reply late after a successful graph result."""
        data = await request.json()
        response = await call_next(request)
        if samples[normalize("NFKC", data["description"])]["id"] == "H03":
            assert response.status_code == 200
            await async_sleep(4)
        return response

    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
        server = uvicorn.Server(uvicorn.Config(app, access_log=False, timeout_graceful_shutdown=5))
        thread = Thread(target=server.run, kwargs={"sockets": [listener]}, daemon=True)
        thread.start()
        try:
            deadline = monotonic() + 10
            while not server.started:
                if not thread.is_alive() or monotonic() >= deadline:
                    raise RuntimeError("FastAPI loopback server did not start")
                sleep(0.02)
            subprocess.run(
                [
                    mvn,
                    "-o",
                    "-B",
                    "test",
                    "checkstyle:check",
                    "-Dtest=ReportControllerTest#emergencyPythonAgent",
                    "-Demergency.classifier=python",
                    f"-Demergency.agent.port={port}",
                    "-Ddispatch.scheduler.enabled=false",
                ],
                cwd=root / "repair-server",
                env={**os.environ, "REPAIR_AGENT_TOKEN": token},
                check=True,
            )
        finally:
            server.should_exit = True
            thread.join(timeout=10)
            if thread.is_alive():
                raise RuntimeError("FastAPI loopback server did not stop")

    assert calls == Counter({key: 1 for key in RESPONSES}), calls
    print(
        f"JAVA_H2_PYTHON_HTTP_PASSED {len(RESPONSES)}; mocked upstream calls: {sum(calls.values())}"
    )


if __name__ == "__main__":
    main()
