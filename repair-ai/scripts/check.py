"""在本地和 CI 中运行同一套 Python 质量门禁。"""

import argparse
import json
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def run(*arguments, capture=False):
    """在项目目录执行子进程，检查退出状态，并按需捕获标准输出。"""

    result = subprocess.run(
        [str(arg) for arg in arguments],
        cwd=ROOT,
        check=True,
        text=True,
        encoding="utf-8",
        capture_output=capture,
        env={**os.environ, "PYTHONUTF8": "1", "PYTHONDONTWRITEBYTECODE": "1"},
    )
    return result.stdout if capture else None


def module(name, *args, capture=False):
    """通过共用子进程执行策略，使用当前解释器运行指定 Python 模块。"""

    return run(sys.executable, "-B", "-m", name, *args, capture=capture)


def static():
    """执行 Ruff、strict Mypy 及基于真实包依赖图的导入契约检查。"""

    module("ruff", "check", ".")
    module("ruff", "format", "--check", ".")
    module("mypy", "repair_ai")
    executable = Path(sys.executable).with_name(
        "lint-imports.exe" if os.name == "nt" else "lint-imports"
    )
    run(executable, "--config", "pyproject.toml", "--no-cache")
    # 导入图必须包含真实模块及依赖边，避免空图形式上通过检查。
    import grimp

    sys.path.insert(0, str(ROOT))
    graph = grimp.build_graph("repair_ai")
    count = graph.count_imports()
    print(f"Import graph: {len(graph.modules)} modules, {count} imports")
    if len(graph.modules) < 10 or count < 8:
        raise ValueError("Import Linter graph is unexpectedly small")


def totals(files):
    """分别汇总语句覆盖与分支覆盖计数，拒绝缺少分母的报告。"""

    keys = ("covered_lines", "num_statements", "covered_branches", "num_branches")
    values = {k: sum(item["summary"][k] for item in files) for k in keys}
    if not values["num_statements"] or not values["num_branches"]:
        raise ValueError("coverage report has no line or branch denominator")
    values["linePercent"] = 100 * values["covered_lines"] / values["num_statements"]
    values["branchPercent"] = 100 * values["covered_branches"] / values["num_branches"]
    return values


def tests(output):
    """运行隔离的 pytest，验证基线用例仍被收集，并分别约束两种覆盖率门槛。"""

    output.mkdir(parents=True, exist_ok=True)
    coverage = output / "coverage.json"
    junit = output / "junit.xml"
    summary = output / "summary.json"
    for path in (coverage, junit, summary):
        path.unlink(missing_ok=True)
    collected = module("pytest", "--collect-only", "-q", capture=True)
    nodeids = {line for line in collected.splitlines() if "::" in line}
    baseline = set((ROOT / "tests/baseline-nodeids.txt").read_text(encoding="utf-8").splitlines())
    if len(baseline) != 37 or not baseline <= nodeids:
        raise ValueError(f"Original tests missing: {sorted(baseline - nodeids)}")
    print(f"Baseline: {len(baseline)}/{len(baseline)}; total collected: {len(nodeids)}")
    module(
        "pytest",
        "-q",
        "--cov=repair_ai",
        "--cov=evaluate_live_guarded",
        "--cov-branch",
        f"--cov-report=json:{coverage}",
        f"--junitxml={junit}",
    )
    data = json.loads(coverage.read_text(encoding="utf-8"))
    files = data["files"]
    core = totals([v for k, v in files.items() if k.replace("\\", "/").startswith("repair_ai/")])
    guard = totals(
        [v for k, v in files.items() if k.replace("\\", "/") == "evaluate_live_guarded.py"]
    )
    summary.write_text(
        json.dumps(
            {"baseline": len(baseline), "collected": len(nodeids), "core": core, "guard": guard},
            indent=2,
        )
        + "\n",
        encoding="utf-8",
    )
    print(
        "Core line {covered_lines}/{num_statements} = {linePercent:.2f}%; "
        "branch {covered_branches}/{num_branches} = {branchPercent:.2f}%".format(**core)
    )
    print(
        "Guard line {covered_lines}/{num_statements} = {linePercent:.2f}%; "
        "branch {covered_branches}/{num_branches} = {branchPercent:.2f}%".format(**guard)
    )
    # 分别使用精确分母计算覆盖率；coverage 总体百分比不是本门禁的判断依据。
    if core["covered_lines"] * 100 < core["num_statements"] * 85:
        raise ValueError("Core line coverage below 85%")
    if core["covered_branches"] * 100 < core["num_branches"] * 75:
        raise ValueError("Core branch coverage below 75%")


def main():
    """执行指定质量门禁；任一门禁不通过时返回非零退出码。"""

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("all", "static", "tests"))
    parser.add_argument("--output-dir", type=Path, default=ROOT / ".quality")
    args = parser.parse_args()
    try:
        if args.mode in ("all", "static"):
            static()
        if args.mode in ("all", "tests"):
            tests(args.output_dir.resolve())
    except (subprocess.CalledProcessError, ValueError) as error:
        print(f"Quality gate failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
