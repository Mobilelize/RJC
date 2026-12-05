"""Compare Stage 2 borrow fixtures with the pinned rustc version."""

from __future__ import annotations

import argparse
import subprocess
import sys
import tempfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / "compiler" / "src" / "test" / "resources" / "stage2"


def run() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rustc", default="rustc", help="path to the Rust 1.91.0 compiler")
    args = parser.parse_args()
    try:
        version = subprocess.run([args.rustc, "--version"], capture_output=True, text=True, check=False)
        if version.returncode or not version.stdout.startswith("rustc 1.91.0 ") or "f8297e351" not in version.stdout:
            print(f"Rust 1.91.0 commit f8297e351 required; found {version.stdout.strip() or version.stderr.strip()}", file=sys.stderr)
            return 1
        with tempfile.TemporaryDirectory(prefix="rjc-stage2-rust-") as temporary:
            for fixture, expected in (("borrow_sequence.rs", None), ("borrow_conflict.rs", "E0502"),
                                      ("reinitialize_after_move.rs", None), ("conditional_reinitialize.rs", "E0382"),
                                      ("branch_initialization.rs", None), ("branch_missing_initialization.rs", "E0381"),
                                      ("move_into_existing.rs", None), ("move_borrowed.rs", "E0505"),
                                      ("reborrow_nested.rs", None), ("reborrow_conflict.rs", "E0506")):
                output = Path(temporary) / (fixture + ".rmeta")
                result = subprocess.run([args.rustc, "--emit=metadata", str(FIXTURES / fixture), "-o", str(output)],
                                        capture_output=True, text=True, check=False)
                if expected is None and result.returncode != 0:
                    print(f"{fixture} unexpectedly failed:\n{result.stderr}", file=sys.stderr)
                    return 1
                if expected is not None and (result.returncode == 0 or expected not in result.stderr):
                    print(f"{fixture} did not report {expected}:\n{result.stderr}", file=sys.stderr)
                    return 1
        print(f"{version.stdout.strip()}: Stage 2 borrow comparison passed")
        return 0
    except OSError as error:
        print(f"could not run rustc: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(run())
