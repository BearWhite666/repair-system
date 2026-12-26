"""Run the same Python quality gates locally and in CI."""

import argparse
import json
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def run(*arguments, capture=False):
    """Execute a checked subprocess in the project directory, optionally capturing stdout."""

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
    """Invoke a Python module with the current interpreter using the shared subprocess policy."""

    return run(sys.executable, "-B", "-m", name, *args, capture=capture)


def static():
    """Run Ruff, strict Mypy, and import-contract checks against the actual package graph."""

    module("ruff", "check", ".")
    module("ruff", "format", "--check", ".")
    module("mypy", "repair_ai")
    executable = Path(sys.executable).with_name(
        "lint-imports.exe" if os.name == "nt" else "lint-imports"
    )
    run(executable, "--config", "pyproject.toml", "--no-cache")
    # The import graph must contain actual modules and edges, not a vacuous lint.
    import grimp

    sys.path.insert(0, str(ROOT))
    graph = grimp.build_graph("repair_ai")
    count = graph.count_imports()
    print(f"Import graph: {len(graph.modules)} modules, {count} imports")
    if len(graph.modules) < 10 or count < 8:
        raise ValueError("Import Linter graph is unexpectedly small")


def totals(files):
    """Aggregate separate covered-line and branch counts, rejecting missing denominators."""

    keys = ("covered_lines", "num_statements", "covered_branches", "num_branches")
    values = {k: sum(item["summary"][k] for item in files) for k in keys}
    if not values["num_statements"] or not values["num_branches"]:
        raise ValueError("coverage report has no line or branch denominator")
    values["linePercent"] = 100 * values["covered_lines"] / values["num_statements"]
    values["branchPercent"] = 100 * values["covered_branches"] / values["num_branches"]
    return values


def tests(output):
    """Run isolated pytest, preserve baseline cases, and enforce separate coverage thresholds."""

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
    # Use the separate exact denominators; coverage's overall combined percentage is not this gate.
    if core["covered_lines"] * 100 < core["num_statements"] * 85:
        raise ValueError("Core line coverage below 85%")
    if core["covered_branches"] * 100 < core["num_branches"] * 75:
        raise ValueError("Core branch coverage below 75%")


def main():
    """Dispatch requested quality gates and return a failing exit code if any gate rejects."""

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
