"""Compare Stage 2 borrow fixtures with the configured stable rustc."""

from __future__ import annotations

import argparse
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import rust_toolchain  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / "compiler" / "src" / "test" / "resources" / "stage2"


def run() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rustc", default="rustc", help="stable Rust compiler accepted by definitions/toolchain.json")
    args = parser.parse_args()
    try:
        try:
            print("Using " + rust_toolchain.describe(args.rustc))
        except ValueError as failure:
            print(failure, file=sys.stderr)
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
        print("Stage 2 borrow comparison passed")
        return 0
    except OSError as error:
        print(f"could not run rustc: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(run())
