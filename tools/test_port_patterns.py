import unittest

import port_patterns


class PatternTest(unittest.TestCase):
    def test_the_document_is_current(self):
        self.assertEqual(port_patterns.DOCUMENT.read_text(encoding="utf-8"), port_patterns.render(),
                         "run python tools/port_patterns.py --write")

    def test_ids_are_unique_and_ordered(self):
        ids = [pattern.id for pattern in port_patterns.PATTERNS]
        self.assertEqual(ids, sorted(set(ids)))

    def test_signals_match_known_rows(self):
        drain = {"receiver": "&mut self", "result": "alloc::vec::Drain<'_, T, A>", "bounds": "RangeBounds",
                 "allocates": "", "callee_allocates": "", "panics": "2001", "owner": "alloc::vec::Vec"}
        self.assertEqual(port_patterns.tag(drain), ["P08", "P10", "P13"])
        lossy = {"receiver": "", "result": "Cow<'_, str>", "allocates": "633", "owner": "alloc::string::String"}
        self.assertEqual(port_patterns.tag(lossy), ["P12"])
        consume = {"receiver": "self", "result": "IntoIter<T, A>", "name": "into_iter", "owner_traits": "Clone"}
        self.assertEqual(port_patterns.tag(consume), ["P05", "P09"])
        # The unit result is no tuple value.
        self.assertNotIn("P03", port_patterns.tag({"result": "()"}))
        self.assertIn("P03", port_patterns.tag({"result": "(usize, Option<usize>)"}))


if __name__ == "__main__":
    unittest.main()
