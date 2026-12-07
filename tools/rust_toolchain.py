"""Check a rustc executable against definitions/toolchain.json."""
import json
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEFINITION = ROOT / "definitions" / "toolchain.json"


def definition():
    return json.loads(DEFINITION.read_text(encoding="utf-8"))["rust"]


def parse(verbose):
    """Return the release and commit reported by `rustc -Vv`."""
    fields = dict(line.split(": ", 1) for line in verbose.splitlines() if ": " in line)
    if "release" not in fields:
        raise ValueError(f"unrecognized rustc version output: {verbose.strip()!r}")
    return fields["release"].strip(), fields.get("commit-hash", "unknown").strip()


def require(verbose, rust=None):
    """Accept a stable release at or above the minimum; reject pre-release channels."""
    rust = rust or definition()
    release, commit = parse(verbose)
    match = re.fullmatch(r"(\d+)\.(\d+)\.(\d+)", release)
    if not match:
        raise ValueError(f"Rust {rust['channel']} required; found {release}")
    minimum = tuple(int(part) for part in rust["minimum"].split("."))
    if tuple(int(part) for part in match.groups()) < minimum:
        raise ValueError(f"Rust {rust['minimum']} or later required; found {release}")
    return release, commit


def check(rustc):
    result = subprocess.run([rustc, "-Vv"], capture_output=True, text=True, check=False)
    if result.returncode:
        raise ValueError(f"cannot run {rustc}: {result.stderr.strip() or result.stdout.strip()}")
    return require(result.stdout)


def describe(rustc):
    release, commit = check(rustc)
    verified = definition()["verified"]
    state = "recorded" if (release, commit) == (verified["release"], verified["commit"]) else "not the recorded verification toolchain"
    return f"rustc {release} ({commit[:9]}), {state}"
