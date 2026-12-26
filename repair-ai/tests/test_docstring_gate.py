"""Exercise the configured Ruff public API docstring gate with isolated source fixtures."""

import json
import shutil
import subprocess
import sys
from pathlib import Path

import pytest

pytestmark = pytest.mark.unit
ROOT = Path(__file__).resolve().parents[1]

CASES = {
    "D101": "class Public:\n    pass\n",
    "D102": 'class Public:\n    """Represent a sample API."""\n\n    def call(self):\n        pass\n',
    "D103": "def public_function():\n    pass\n",
    "D106": 'class Public:\n    """Represent a sample API."""\n\n    class Nested:\n        pass\n',
    "D107": 'class Public:\n    """Represent a sample API."""\n\n    def __init__(self):\n        pass\n',
    "D419": 'def public_function():\n    """ """\n    pass\n',
}

DOCUMENTED = """class Public:
    \"""Represent a documented sample API.\"""

    def __init__(self):
        \"""Initialize the example without external effects.\"""
        pass

    def call(self):
        \"""Return the example response.\"""
        return None

    class Nested:
        \"""Represent an embedded public component.\"""
        pass


def public_function():
    \"""Return a sample value.\"""
    return 1
"""


def run_ruff(workspace, relative, source):
    """Run the pinned Ruff using an exact copy of the project lint configuration."""
    shutil.copyfile(ROOT / "pyproject.toml", workspace / "pyproject.toml")
    path = workspace / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(source, encoding="utf-8")
    return subprocess.run(
        [
            sys.executable,
            "-B",
            "-m",
            "ruff",
            "check",
            "--no-cache",
            "--config",
            "pyproject.toml",
            "--output-format",
            "json",
            relative,
        ],
        cwd=workspace,
        capture_output=True,
        encoding="utf-8",
        check=False,
    )


@pytest.mark.parametrize("rule", list(CASES))
def test_missing_or_empty_public_docstring_fails(tmp_path, rule):
    result = run_ruff(tmp_path, "repair_ai/probe.py", CASES[rule])
    assert result.returncode == 1, result.stderr
    assert {item["code"] for item in json.loads(result.stdout)} == {rule}


def test_documented_public_api_passes(tmp_path):
    result = run_ruff(tmp_path, "repair_ai/probe.py", DOCUMENTED)
    assert result.returncode == 0, result.stderr
    assert json.loads(result.stdout) == []


def test_test_directory_exempts_only_missing_docstrings(tmp_path):
    result = run_ruff(tmp_path, "tests/probe.py", "def test_sample():\n    pass\n")
    assert result.returncode == 0, result.stderr
    assert json.loads(result.stdout) == []

    result = run_ruff(tmp_path, "tests/probe.py", 'def test_sample():\n    """ """\n    pass\n')
    assert result.returncode == 1, result.stderr
    assert {item["code"] for item in json.loads(result.stdout)} == {"D419"}


def test_test_named_production_module_is_not_exempt(tmp_path):
    result = run_ruff(tmp_path, "repair_ai/tests_support.py", CASES["D103"])
    assert result.returncode == 1, result.stderr
    assert {item["code"] for item in json.loads(result.stdout)} == {"D103"}
