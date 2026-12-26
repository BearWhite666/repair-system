"""One bounded, non-retrying DeepSeek evaluation on the checked-in synthetic corpus."""

import argparse
import json
import re
from collections import Counter
from hashlib import sha256
from math import ceil
from pathlib import Path

import evaluate as evaluation
from repair_ai.config.settings import DeepSeekSettings, validate_api_key
from repair_ai.service.agent.llm import http_transport
from repair_ai.service.agent.triage import PROMPT, Decision, EmergencyAgent

LIMIT = 33
STOP_HTTP = {400, 401, 402, 403, 404, 422, 429}
USAGE_FIELDS = {
    "prompt_tokens",
    "completion_tokens",
    "total_tokens",
    "prompt_cache_hit_tokens",
    "prompt_cache_miss_tokens",
    "reasoning_tokens",
}


def latency(rows):
    """Summarize observed latencies and count requests exceeding the service budget."""

    values = sorted(row["latencyMs"] for row in rows)
    return {
        "p50": values[ceil(len(values) * 0.5) - 1] if values else None,
        "p95": values[ceil(len(values) * 0.95) - 1] if values else None,
        "max": max(values) if values else None,
        "over2500ms": sum(v > 2500 for v in values),
    }


def run(cfg, cases, fixture_sha, output, provider=http_transport):
    """Run the approved bounded evaluation and checkpoint redacted evidence to a new file."""

    key = validate_api_key(cfg.api_key)
    if (cfg.endpoint, cfg.model, cfg.eval_timeout_seconds) != (
        evaluation.ENDPOINT,
        evaluation.MODEL,
        8.0,
    ):
        raise ValueError("evaluation target or timeout differs from approved configuration")
    live = [r for r in cases if not r.get("transport")]
    if (
        len(live) != LIMIT
        or live[0]["id"] != "A01"
        or Counter(r["expected"]["outcome"] for r in live)
        != {"ALERT": 15, "REVIEW": 14, "UNKNOWN": 4}
    ):
        raise ValueError("unexpected evaluation corpus")
    decisions = {}
    attempts = []
    stopped = None
    current = None

    def counted(request, timeout):
        body = json.loads(request.data)
        expected = [
            {"role": "system", "content": PROMPT},
            {
                "role": "user",
                "content": json.dumps(current["signal"].payload(), ensure_ascii=False),
            },
        ]
        if (
            request.full_url != cfg.endpoint
            or request.get_method() != "POST"
            or body["model"] != cfg.model
            or body["messages"] != expected
            or timeout != cfg.eval_timeout_seconds
            or len(attempts) >= LIMIT
            or any(a["id"] == current["id"] for a in attempts)
        ):
            raise ValueError("outbound guard rejected request")
        attempt = {"id": current["id"], "responseReceived": False}
        attempts.append(attempt)
        raw = provider(request, timeout)
        attempt["responseReceived"] = True
        try:
            envelope = json.loads(raw)
            model = envelope.get("model")
            if (
                isinstance(model, str)
                and re.fullmatch(r"[A-Za-z0-9._:-]{1,128}", model)
                and key not in model
            ):
                attempt["returnedModel"] = model
            usage = envelope.get("usage")
            if isinstance(usage, dict):
                record = {
                    k: v
                    for k, v in usage.items()
                    if k in USAGE_FIELDS and type(v) is int and v >= 0
                }
                for section in ("prompt_tokens_details", "completion_tokens_details"):
                    detail = usage.get(section)
                    if isinstance(detail, dict):
                        nums = {
                            k: v
                            for k, v in detail.items()
                            if re.fullmatch(r"[a-z_]{1,50}", k) and type(v) is int and v >= 0
                        }
                        if nums:
                            record[section] = nums
                if record:
                    attempt["usage"] = record
        except (ValueError, TypeError, AttributeError):
            pass
        return raw

    agent = EmergencyAgent(
        key,
        timeout_seconds=cfg.eval_timeout_seconds,
        endpoint=cfg.endpoint,
        model=cfg.model,
        transport=counted,
    )

    def build_report():
        selected = [r for r in cases if r.get("transport") or r["id"] in decisions]
        ordered = iter([r["id"] for r in selected if not r.get("transport")])

        class Replay:
            def classify(self, signal):
                case_id = next(ordered)
                original = next(r for r in live if r["id"] == case_id)
                if signal != original["signal"]:
                    raise ValueError("cached decision mismatch")
                return decisions[case_id]

        rows, _, simulations, _ = evaluation.evaluate(selected, Replay())
        semantic = [r for r in rows if not r.get("transport")]
        contract = [r for r in rows if r.get("transport")]
        byid = {r["id"]: r for r in rows}
        contract_passed = sum(
            r["actual"] == byid[r["duplicateOf"]]["actual"]
            and r["prediction"] == byid[r["duplicateOf"]]["prediction"]
            if r["status"] == "duplicate"
            else r["matchesExpected"]
            for r in contract
        )
        valid = [r for r in semantic if r["status"] in ("ok", "uncertain")]
        usage = Counter()
        for attempt in attempts:
            usage.update({k: v for k, v in attempt.get("usage", {}).items() if type(v) is int})
        return {
            "schemaVersion": 1,
            "mode": "deepseek-api",
            "model": cfg.model,
            "endpoint": cfg.endpoint,
            "timeoutMs": 1000 * cfg.eval_timeout_seconds,
            "serviceTimeoutMs": 1000 * cfg.timeout_seconds,
            "fixtureCases": len(cases),
            "fixtureSha256": fixture_sha,
            "promptSha256": sha256(PROMPT.encode()).hexdigest(),
            "plannedSemanticCases": LIMIT,
            "completedSemanticCases": len(semantic),
            "unmeasuredSemanticCases": LIMIT - len(semantic),
            "complete": len(semantic) == LIMIT and len(rows) == len(cases),
            "deepSeekRequests": len(attempts),
            "simulatedRequests": simulations,
            "duplicateReplays": sum(r["status"] == "duplicate" for r in contract),
            "stopped": stopped,
            "quality": evaluation.metrics(semantic),
            "offlineContract": None,
            "validModelQuality": evaluation.metrics(valid),
            "transportChecks": {"cases": len(contract), "passed": contract_passed},
            "latencyMs": latency(semantic),
            "modelUncertain": sum(r["status"] == "uncertain" for r in semantic),
            "callFailures": sum(r["status"] not in ("ok", "uncertain") for r in semantic),
            "validModelDecisions": len(valid),
            "returnedModels": sorted(
                {a["returnedModel"] for a in attempts if "returnedModel" in a}
            ),
            "providerEnvelopes": sum(a["responseReceived"] for a in attempts),
            "usageRecords": sum("usage" in a for a in attempts),
            "usageTotals": dict(usage),
            "cost": None,
            "attempts": attempts,
            "rows": rows,
        }

    # Refuse overwriting prior evidence. Checkpoint after every case, not just at end.
    with output.open("x", encoding="utf-8") as stream:
        json.dump(build_report(), stream, ensure_ascii=False, indent=2)
    consecutive = 0
    for current in live:
        case_id = current["id"]
        previous_attempts = len(attempts)
        try:
            decision = agent.classify(current["signal"])
        except Exception:
            # Never print exceptions: provider exceptions may carry confidential request information.
            if len(attempts) > previous_attempts:
                decisions[case_id] = Decision("internal_error")
            stopped = {"id": case_id, "reason": "internal_or_outbound_guard"}
            break
        if decision.prediction is not None and key in decision.prediction["summary"]:
            decisions[case_id] = Decision("internal_error", latency_ms=decision.latency_ms)
            stopped = {"id": case_id, "reason": "sensitive_output"}
            break
        decisions[case_id] = decision
        good = decision.status in ("ok", "uncertain")
        consecutive = 0 if good else consecutive + 1
        if not good and case_id == "A01":
            stopped = {
                "id": case_id,
                "reason": "initial_smoke_failed",
                "status": decision.status,
                "httpStatus": decision.http_status,
            }
        elif decision.http_status in STOP_HTTP or (
            decision.http_status is not None and not 500 <= decision.http_status <= 599
        ):
            stopped = {
                "id": case_id,
                "reason": "http_guard",
                "status": decision.status,
                "httpStatus": decision.http_status,
            }
        elif consecutive >= 2:
            stopped = {
                "id": case_id,
                "reason": "two_consecutive_failures",
                "status": decision.status,
                "httpStatus": decision.http_status,
            }
        output.write_text(
            json.dumps(build_report(), ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
        )
        print(
            f"{case_id}: {decision.status}, {decision.latency_ms:.1f} ms; attempted {len(attempts)}/{LIMIT}",
            flush=True,
        )
        if stopped:
            break
    report = build_report()
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return report


def main():
    """Load configured credentials and run the guarded evaluation into a new report."""

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    configuration = DeepSeekSettings.from_env()
    cases, fixture_sha = evaluation.load_cases()
    report = run(configuration, cases, fixture_sha, args.output)
    print(
        json.dumps(
            {
                k: report[k]
                for k in (
                    "complete",
                    "deepSeekRequests",
                    "completedSemanticCases",
                    "stopped",
                    "quality",
                    "latencyMs",
                    "modelUncertain",
                    "callFailures",
                    "returnedModels",
                    "usageRecords",
                    "usageTotals",
                    "transportChecks",
                )
            },
            ensure_ascii=False,
        )
    )
    return int(not report["complete"] or report["stopped"] is not None)


if __name__ == "__main__":
    raise SystemExit(main())
