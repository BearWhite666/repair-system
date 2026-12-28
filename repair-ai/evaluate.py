"""使用仓库中已标注的合成报修工单评测险情分流 Agent。"""

import argparse
import json
import sys
from hashlib import sha256
from math import ceil
from pathlib import Path

from repair_ai.config.settings import DeepSeekSettings
from repair_ai.service.agent.triage import ENDPOINT, MODEL, PROMPT, UNKNOWN, EmergencyAgent, Signal

FIXTURE = (
    Path(__file__).resolve().parents[1]
    / ".BearWhite/sdlc-workflow/build/archive/dispatch/fixtures/emergency-classification.json"
)
LABELS = ("ALERT", "REVIEW", "UNKNOWN")


def load_cases():
    """读取并校验固定的标注样本集，返回样本列表及其 SHA-256 摘要。"""

    raw = FIXTURE.read_bytes()
    data = json.loads(raw)
    if (
        data.get("schemaVersion") != 1
        or not isinstance(data.get("cases"), list)
        or not data["cases"]
    ):
        raise ValueError("评测样本格式错误")
    seen = {}
    for row in data["cases"]:
        case_id, expected, transport = row["id"], row["expected"], row.get("transport")
        if (
            not isinstance(case_id, str)
            or not case_id
            or case_id in seen
            or not row.get("scenario")
        ):
            raise ValueError("用例编号或场景无效")
        row["signal"] = Signal.from_json(row["input"])
        outcome = expected.get("outcome")
        if outcome not in LABELS or expected.get("route") != (
            "NEEDS_REVIEW" if outcome == "UNKNOWN" else outcome
        ):
            raise ValueError(f"{case_id} 标注无效")
        if transport not in (None, "TIMEOUT", "INVALID", "DUPLICATE"):
            raise ValueError(f"{case_id} 注入类型无效")
        if transport == "DUPLICATE":
            first = seen.get(row.get("duplicateOf"))
            if (
                not first
                or first.get("transport")
                or row["signal"] != first["signal"]
                or outcome != first["expected"]["outcome"]
            ):
                raise ValueError(f"{case_id} 重放必须匹配前序用例")
        elif transport and outcome != "UNKNOWN":
            raise ValueError(f"{case_id} 故障注入须进待核查")
        seen[case_id] = row
    return data["cases"], sha256(raw).hexdigest()


def response(route, summary, finish="stop"):
    """构造模拟模型服务响应，用于离线契约验证和结果回放。"""

    content = json.dumps({"route": route, "summary": summary}, ensure_ascii=False)
    return json.dumps(
        {"choices": [{"finish_reason": finish, "message": {"content": content}}]}
    ).encode()


def mock_transport(row):
    """返回针对当前样本的离线模拟服务，并严格验证请求契约。"""

    def send(request, _timeout):
        body = json.loads(request.data)
        messages = [
            {"role": "system", "content": PROMPT},
            {"role": "user", "content": json.dumps(row["signal"].payload(), ensure_ascii=False)},
        ]
        if (
            request.full_url != ENDPOINT
            or request.get_method() != "POST"
            or body["model"] != MODEL
            or body["thinking"] != {"type": "disabled"}
            or body["response_format"] != {"type": "json_object"}
            or body["messages"] != messages
        ):
            raise ValueError("离线请求不符合模型输入契约")
        if row.get("transport") == "TIMEOUT":
            raise TimeoutError("模拟超时")
        if row.get("transport") == "INVALID":
            return response("ASSIGN_DIRECTLY", "模拟无效枚举")
        # 按标注构造的响应仅用于验证契约，不能用于衡量模型质量。
        replies = {
            "ALERT": ("HAZARD", "模拟输出：描述提示当前疑似险情。"),
            "REVIEW": ("REVIEW", "模拟输出：现场待人工审核。"),
            "UNKNOWN": ("REVIEW", UNKNOWN),
        }
        return response(*replies[row["expected"]["outcome"]])

    return send


def metrics(rows):
    """汇总已评测样本，生成混淆矩阵、异常样本编号及延迟分位数。"""

    matrix = {expected: {actual: 0 for actual in LABELS} for expected in LABELS}
    for row in rows:
        matrix[row["expected"]["outcome"]][row["actual"]["outcome"]] += 1
    correct = sum(row["matchesExpected"] for row in rows)
    latencies = sorted(row["latencyMs"] for row in rows)

    def percentile(p):
        return latencies[ceil(len(latencies) * p) - 1] if latencies else None

    return {
        "cases": len(rows),
        "correct": correct,
        "accuracy": correct / len(rows) if rows else None,
        "matrix": matrix,
        "hazardSentToLowRiskReview": matrix["ALERT"]["REVIEW"],
        "hazardSentToUnknownReview": matrix["ALERT"]["UNKNOWN"],
        "nonHazardAlerted": matrix["REVIEW"]["ALERT"] + matrix["UNKNOWN"]["ALERT"],
        "errors": [row["id"] for row in rows if not row["matchesExpected"]],
        "serviceFailures": [row["id"] for row in rows if row["status"] not in ("ok", "uncertain")],
        "latencyMs": {"p50": percentile(0.50), "p95": percentile(0.95)},
    }


def evaluate(cases, client=None):
    """逐条评测样本，模拟故障注入，并复用先前的重复样本判定结果。"""

    rows = {}
    live_requests = simulated_requests = 0
    stopped = None
    for row in cases:
        case_id, transport = row["id"], row.get("transport")
        result = {
            key: row[key]
            for key in ("id", "scenario", "expected", "transport", "duplicateOf")
            if key in row
        }
        if transport == "DUPLICATE":
            first = rows.get(row["duplicateOf"])
            if first is None:
                continue
            result.update(
                prediction=first["prediction"],
                actual=first["actual"],
                status="duplicate",
                latencyMs=0,
            )
        else:
            if client and transport is None:
                if stopped:
                    continue
                agent = client
                live_requests += 1
            else:
                agent = EmergencyAgent("offline", transport=mock_transport(row))
                simulated_requests += 1
            outcome = agent.classify(row["signal"])
            result.update(
                prediction=outcome.prediction,
                actual=outcome.route(),
                status=outcome.status,
                latencyMs=outcome.latency_ms,
                httpStatus=outcome.http_status,
            )
            if client and transport is None and outcome.http_status in (401, 402, 403, 429):
                stopped = {"id": case_id, "httpStatus": outcome.http_status}
        expected, actual = row["expected"], result["actual"]
        result["matchesExpected"] = all(
            expected[key] == actual[key] for key in ("outcome", "route")
        )
        rows[case_id] = result
    return list(rows.values()), live_requests, simulated_requests, stopped


def main():
    """执行离线评测；显式请求真实评测时，交由受限评测入口执行。"""

    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--offline", action="store_true")
    mode.add_argument("--live", action="store_true")
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    try:
        if args.live:
            # 仅保留兼容入口，不提供无安全约束的真实模型调用命令。
            if args.output is None:
                parser.error(
                    "--live requires --output; use evaluate_live_guarded.py --output <new path>"
                )
            from evaluate_live_guarded import run

            configuration = DeepSeekSettings.from_env()
            cases, fixture_sha = load_cases()
            report = run(configuration, cases, fixture_sha, args.output)
            return int(not report["complete"] or report["stopped"] is not None)
        configuration = DeepSeekSettings()
        cases, fixture_sha = load_cases()
        rows, requests, simulated, stopped = evaluate(cases)
        transport = [row for row in rows if "transport" in row]
        passed = sum(row["matchesExpected"] for row in rows)
        by_id = {row["id"]: row for row in rows}
        transport_passed = sum(
            row["actual"] is by_id[row["duplicateOf"]]["actual"]
            if row["status"] == "duplicate"
            else row["matchesExpected"]
            for row in transport
        )
        report = {
            "schemaVersion": 1,
            "mode": "offline-contract",
            "model": configuration.model,
            "timeoutMs": 1000 * configuration.eval_timeout_seconds,
            "fixtureCases": len(cases),
            "fixtureSha256": fixture_sha,
            "promptSha256": sha256(PROMPT.encode()).hexdigest(),
            "deepSeekRequests": requests,
            "simulatedRequests": simulated,
            "stopped": stopped,
            "quality": None,
            "offlineContract": {"cases": len(rows), "passed": passed},
            "transportChecks": {"cases": len(transport), "passed": transport_passed},
            "rows": rows,
        }
        if args.output:
            with args.output.open("x", encoding="utf-8") as stream:
                json.dump(report, stream, ensure_ascii=False, indent=2)
                stream.write("\n")
        else:
            print(json.dumps(report, ensure_ascii=False, indent=2))
        return int(bool(stopped) or passed != len(cases))
    except (KeyError, ValueError, OSError) as error:
        parser.exit(1, str(error) + "\n")


if __name__ == "__main__":
    sys.exit(main())
