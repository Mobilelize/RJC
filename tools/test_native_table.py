import unittest
from pathlib import Path

TABLE = Path(__file__).resolve().parents[1] / "compiler/src/main/resources/dev/rjc/compiler/nativebridge/rust-intrinsics.tsv"


class NativeTableTest(unittest.TestCase):
    def test_a_wrapper_that_names_rjc_item_calls_it(self):
        # The compiler adds the RjcItem trait's source only when generated code calls
        # RjcItem::java( (RustKernelEmitter.calledNames); a wrapper that only names the trait in a
        # bound would not compile in a program that calls nothing else that adds it.
        for line in TABLE.read_text(encoding="utf-8").splitlines():
            fields = line.split("\t")
            if len(fields) > 7 and "RjcItem" in fields[7] and fields[1] != "<item>":
                self.assertIn("RjcItem::java(", fields[7], f"{fields[0]}.{fields[1]}")


if __name__ == "__main__":
    unittest.main()
