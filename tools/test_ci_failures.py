import tempfile
import unittest
from pathlib import Path

import ci_failures


class CiFailuresTest(unittest.TestCase):
    def test_failures_fit_into_the_annotations_that_github_keeps(self):
        with tempfile.TemporaryDirectory() as root:
            results = Path(root, "compiler/build/test-results/test")
            results.mkdir(parents=True)
            cases = "".join(f'<testcase classname="a.B" name="t{n}()"><failure message="m">100% wrong\n\tat org.junit.X\nend {n}</failure></testcase>' for n in range(23))
            Path(results, "TEST-a.B.xml").write_text(f'<testsuite>{cases}<testcase classname="a.B" name="ok()"/><testcase classname="a.B" name="s()"><skipped/></testcase></testsuite>', encoding="utf-8")
            totals, failures = ci_failures.collect(root)
        self.assertEqual([25, 23, ["B s()"]], totals)
        lines = ci_failures.annotations(totals, failures, ["x", "* What went wrong:", "no rustc"])
        self.assertEqual("::notice title=Tests::25 tests, 23 failed, 1 skipped%0Askipped: B s()", lines[0])
        self.assertLessEqual(sum(line.startswith("::error") for line in lines), 10)
        self.assertIn("no rustc", lines[1])
        text = "".join(lines)
        self.assertTrue(all(f"end {n}" in text for n in range(23)))
        self.assertIn("100%25 wrong%0Aend 0", text)
        self.assertNotIn("org.junit", text)

    def test_a_green_run_is_one_line(self):
        self.assertEqual(["::notice title=Tests::5 tests, 0 failed, 0 skipped"], ci_failures.annotations([5, 0, []], [], ["BUILD SUCCESSFUL"]))


if __name__ == "__main__":
    unittest.main()
