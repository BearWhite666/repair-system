#!/usr/bin/env bash
set -euo pipefail

root=$(pwd -P)
server="$root/repair-server"
evidence_root="$server/target"
java_package=edu.campus.repair.controller

verify_redis() {
    python -B - <<'PY'
import os
import re
import socket

port = int(os.environ["TEST_PIPELINE_REDIS_PORT"])
expected = os.environ["TEST_PIPELINE_REDIS_RUN_ID"]
if not 1024 <= port <= 65535 or port == 6379 or not re.fullmatch(r"[a-f0-9]{40}", expected):
    raise SystemExit("专用 Redis 配置无效")
with socket.create_connection(("127.0.0.1", port), timeout=2) as connection:
    connection.sendall(b"*2\r\n$4\r\nINFO\r\n$6\r\nserver\r\n")
    with connection.makefile("rb") as stream:
        header = stream.readline()
        if not header.startswith(b"$"):
            raise SystemExit("Redis INFO server 响应无效")
        fields = stream.read(int(header[1:])).decode("ascii").splitlines()
if f"run_id:{expected}" not in fields:
    raise SystemExit("Redis 实例与本轮预检记录不一致")
PY
}

verify_surefire() {
    local class=$1 method=$2
    local report="$server/target/surefire-reports/TEST-$java_package.$class-$suffix.xml"
    cp "$report" "$evidence/$stage.xml"
    python -B - "$evidence/$stage.xml" "$java_package.$class($suffix)" "$method" <<'PY'
import sys
from xml.etree import ElementTree

path, class_name, method = sys.argv[1:]
suite = ElementTree.parse(path).getroot()
expected = {"tests": "1", "failures": "0", "errors": "0", "skipped": "0"}
cases = suite.findall("testcase")
if (any(suite.get(k) != v for k, v in expected.items()) or len(cases) != 1
        or cases[0].get("classname") != class_name or cases[0].get("name") != method
        or any(cases[0].find(tag) is not None for tag in ("failure", "error", "skipped"))):
    raise SystemExit(f"专项 Surefire 结果不符合预期: {method}")
PY
}

run_java() {
    local test=$1
    shift
    (
        cd "$server"
        mvn -o -B -Dstyle.color=never test "-Dtest=$test" "-Dsurefire.reportNameSuffix=$suffix" "$@"
    )
}

run_browser() {
    local stop="$evidence/browser.stop" backend_pid backend_status=0 browser_status=0
    local password browser_evidence="$root/repair-web/test-results/emergency"
    [[ ! -e "$browser_evidence" ]]
    password=$(openssl rand -hex 24)
    export EMERGENCY_BROWSER_PASSWORD="$password"
    (
        cd "$server"
        exec mvn -o -B -Dstyle.color=never test '-Dtest=EmergencyBrowserTest#serve' \
            -Demergency.browser=true "-Demergency.browser.stop-file=$stop" "-Dsurefire.reportNameSuffix=$suffix"
    ) > "$evidence/browser-server.log" 2>&1 &
    backend_pid=$!
    # EXIT 可能发生在函数栈已回收后，显式保留本轮诊断进程的清理句柄。
    browser_stop=$stop
    browser_pid=$backend_pid
    trap 'touch -- "$browser_stop"; kill "$browser_pid" 2>/dev/null || true' EXIT

    for ((attempt = 0; attempt < 90; attempt++)); do
        if grep -Fqx 'EMERGENCY_BROWSER_READY' "$evidence/browser-server.log"; then
            break
        fi
        kill -0 "$backend_pid" 2>/dev/null || break
        sleep 1
    done
    grep -Fqx 'EMERGENCY_BROWSER_READY' "$evidence/browser-server.log"
    (
        cd "$root/repair-web"
        timeout --signal=TERM 8m node e2e/emergency-browser.mjs
    ) | tee "$evidence/browser-driver.log" || browser_status=$?
    touch "$stop"
    wait "$backend_pid" || backend_status=$?
    trap - EXIT
    verify_surefire EmergencyBrowserTest serve
    [[ $browser_status -eq 0 && $backend_status -eq 0 ]]
    grep -Fqx 'fallback, quota, ordinary submission and access guard passed' "$evidence/browser-driver.log"
    compgen -G "$browser_evidence/*.png" > /dev/null
}

if [[ ${1:-} == "all" && $# == 1 ]]; then
    verify_redis
    mkdir -p "$evidence_root"
    evidence=$(mktemp -d "$evidence_root/special-XXXXXXXXXXXX")
    status=0
    for stage in report-performance progress-performance offline-replay python-loopback browser; do
        if bash scripts/ci-special.sh "$stage" "$evidence" 2>&1 | tee "$evidence/$stage.log"; then
            echo "$stage PASS" | tee -a "$evidence/results.txt"
        else
            echo "$stage FAIL" | tee -a "$evidence/results.txt"
            status=1
        fi
    done
    exit "$status"
fi

[[ $# == 2 ]]
stage=$1
evidence=$2
[[ $(dirname "$evidence") == "$evidence_root" && $(basename "$evidence") =~ ^special-[a-zA-Z0-9]{12}$ && -d "$evidence" ]]
suffix="$(basename "$evidence")-$stage"
verify_redis
unset DB_URL DB_USERNAME DB_PASSWORD SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD
unset SPRING_FLYWAY_URL SPRING_FLYWAY_USER SPRING_FLYWAY_PASSWORD
unset DEEPSEEK_API_KEY REPAIR_AGENT_TOKEN LANGSMITH_API_KEY LANGCHAIN_API_KEY
unset HTTP_PROXY HTTPS_PROXY ALL_PROXY http_proxy https_proxy all_proxy MAVEN_ARGS
export NO_PROXY=127.0.0.1,localhost,::1
export LANGSMITH_TRACING=false LANGCHAIN_TRACING_V2=false
export SPRING_DATA_REDIS_HOST=127.0.0.1 SPRING_DATA_REDIS_PORT="$TEST_PIPELINE_REDIS_PORT"
export SPRING_DATA_REDIS_URL="redis://127.0.0.1:$TEST_PIPELINE_REDIS_PORT/15"
export APP_DEV_SEED_ENABLED=false NOTIFICATION_DELIVERY_MODE=DIRECT
export TEST_PIPELINE_ATTACHMENTS="$evidence/attachments-$stage"
export PYTHONPATH="$root/repair-ai"

case "$stage" in
    report-performance)
        run_java 'ReportControllerTest#degrade' -Dreport.performance=true \
            "-Dreport.performance.output=$evidence/report-performance.csv"
        verify_surefire ReportControllerTest degrade
        python -B - "$evidence/report-performance.csv" <<'PY'
import csv
import sys
from collections import Counter

with open(sys.argv[1], encoding="utf-8") as source:
    rows = list(csv.DictReader(source))
expected = {"AI": 20, "AI_UNAVAILABLE": 20, "AI_INVALID": 20, "AI_TIMEOUT": 20}
if Counter(row["scenario"] for row in rows) != expected or any(row["http_status"] != "201" for row in rows):
    raise SystemExit("报修性能样本不完整")
PY
        ;;
    progress-performance)
        run_java 'TicketQueryTest#performance' -Dprogress.performance=true
        verify_surefire TicketQueryTest performance
        ;;
    offline-replay)
        offline="$evidence/offline-model.json"
        python -B repair-ai/evaluate.py --offline --output "$offline"
        python -B - "$offline" <<'PY'
import hashlib
import json
import sys
from pathlib import Path

corpus = Path(".BearWhite/sdlc-workflow/build/archive/dispatch/fixtures/emergency-classification.json").read_bytes()
result = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
if (result["mode"] != "offline-contract" or result["deepSeekRequests"] != 0 or result["simulatedRequests"] != 35
        or result["quality"] is not None or result["fixtureSha256"] != hashlib.sha256(corpus).hexdigest()
        or result["offlineContract"] != {"cases": 37, "passed": 37}
        or result["transportChecks"] != {"cases": 4, "passed": 4}
        or [row["id"] for row in result["rows"]] != [row["id"] for row in json.loads(corpus)["cases"]]
        or not all(row["matchesExpected"] is True for row in result["rows"])):
    raise SystemExit("离线评测缺少完整的 37 条合成结果")
PY
        run_java 'ReportControllerTest#emergencyModelReplay' -Demergency.classifier=simulator \
            "-Demergency.model.replay=$offline" | tee "$evidence/offline-replay-java.log"
        verify_surefire ReportControllerTest emergencyModelReplay
        grep -Fqx 'EMERGENCY_MODEL_H2_REPLAY_PASSED 37/37' "$evidence/offline-replay-java.log"
        ;;
    python-loopback)
        MAVEN_ARGS="-Dsurefire.reportNameSuffix=$suffix" python -B repair-ai/tests/test_h2_loopback.py \
            | tee "$evidence/python-loopback-java.log"
        verify_surefire ReportControllerTest emergencyPythonAgent
        grep -Fqx 'EMERGENCY_PYTHON_AGENT_H2_PASSED 6' "$evidence/python-loopback-java.log"
        grep -Fqx 'JAVA_H2_PYTHON_HTTP_PASSED 6; mocked upstream calls: 6' "$evidence/python-loopback-java.log"
        ;;
    browser)
        run_browser
        ;;
    *)
        echo "Unknown specialized test stage: $stage" >&2
        exit 2
        ;;
esac
