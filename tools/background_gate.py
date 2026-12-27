"""Runs the full gate (rjcVerifyLocal) on a copy of the project, so that work on the files can go on.

    python tools/background_gate.py          copies, runs and says how it ended
    python tools/background_gate.py status   what the last run was made of, and whether files changed since

The copy is build/background/project. A run copies only files that changed and keeps the copy's build folder, so Gradle runs again what
depends on a change and nothing else. Libraries that rustc made come from the cache of the project itself. The run has a lower
priority and half of the test threads. Every test runs that rjcVerifyLocal runs here: only the place differs.
"""

from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[1]
PLACE = ROOT / "build" / "background"
COPY, LOG, STATE, LOCK = PLACE / "project", PLACE / "gate.log", PLACE / "state.json", PLACE / "running"


def files() -> list[str]:
    """What git has or would add: no build folders."""
    listed = subprocess.run(["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard"], cwd=ROOT, check=True, capture_output=True).stdout
    return sorted({name for name in listed.decode("utf-8").split("\0") if name and (ROOT / name).is_file()})


def digest(names: list[str], root: Path) -> str:
    whole = hashlib.sha256()
    for name in names:
        whole.update(name.encode("utf-8") + b"\0" + hashlib.sha256((root / name).read_bytes()).digest())
    return whole.hexdigest()


def copy(names: list[str]) -> int:
    """Makes the copy the same as the project. Only files that an earlier run copied are deleted."""
    before = json.loads(STATE.read_text(encoding="utf-8"))["files"] if STATE.exists() else []
    for gone in set(before) - set(names):
        (COPY / gone).unlink(missing_ok=True)
    changed = 0
    for name in names:
        source, target = ROOT / name, COPY / name
        content = source.read_bytes()
        if target.exists() and target.stat().st_size == len(content) and target.read_bytes() == content:
            continue
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(content)
        shutil.copymode(source, target)
        changed += 1
    return changed


def run() -> int:
    PLACE.mkdir(parents=True, exist_ok=True)
    try:
        lock = os.open(LOCK, os.O_CREAT | os.O_EXCL | os.O_WRONLY)
    except FileExistsError:
        print(f"a run is going on, or one was stopped: then delete {LOCK}")
        return 2
    try:
        os.close(lock)
        names = files()
        changed = copy(names)
        state = {"files": names, "digest": digest(names, COPY), "started": time.strftime("%Y-%m-%d %H:%M:%S"), "result": "running"}
        STATE.write_text(json.dumps(state), encoding="utf-8")
        print(f"{changed} files copied", flush=True)
        threads = max(1, min(8, (os.cpu_count() or 2) // 2) // 2)
        command = [str(COPY / ("gradlew.bat" if os.name == "nt" else "gradlew")), "rjcVerifyLocal", "--offline", "--continue", "--priority", "low",
                   f"-PrjcTestThreads={threads}", f"-PrjcLibraryCache={ROOT / 'compiler' / 'build' / 'rjc-library-cache'}",
                   f"-PrjcWindowsPartsFolder={ROOT / 'build' / 'windows-parts'}", *sys.argv[2:]]
        begun = time.monotonic()
        with LOG.open("wb") as log:
            code = subprocess.run(command, cwd=COPY, stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT).returncode
        state["result"] = "passed" if code == 0 else "FAILED"
        state["seconds"] = round(time.monotonic() - begun)
        STATE.write_text(json.dumps(state), encoding="utf-8")
        subprocess.run([sys.executable, str(COPY / "tools" / "ci_failures.py"), str(LOG)], cwd=COPY)
        return status() or code
    finally:
        LOCK.unlink(missing_ok=True)


def status() -> int:
    if not STATE.exists():
        print("no run yet")
        return 2
    state = json.loads(STATE.read_text(encoding="utf-8"))
    names = files()
    same = digest(names, ROOT) == state["digest"]
    print(f"{state['result']}, started {state['started']}, {state.get('seconds', '?')} s; the project "
          + ("is what was tested" if same else "changed since: this result is for the older files"))
    return 0


if __name__ == "__main__":
    sys.exit(status() if sys.argv[1:2] == ["status"] else run())
