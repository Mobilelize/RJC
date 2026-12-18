import unittest

import map as work_map


class MapTest(unittest.TestCase):
    def test_every_blocker_has_one_code(self):
        codes = list(work_map.BLOCKERS.values())
        self.assertEqual(len(codes), len(set(codes)))
        for rule, code in work_map.BLOCKERS.items():
            self.assertEqual(code, work_map.blocker(rule))
        self.assertEqual("", work_map.blocker(""))
        self.assertEqual("B??", work_map.blocker("a rule nobody has named"))

    def test_hand_notes_parse(self):
        notes = work_map.load_notes()
        for identifier, (mark, note) in notes.items():
            self.assertTrue(identifier and mark and note, identifier)

    def test_rows_go_to_their_module(self):
        self.assertEqual("core::num", work_map.module_of("core::num::i32::abs"))
        self.assertEqual("std::io", work_map.module_of("std::io::Read::read"))
        self.assertEqual("primitive", work_map.module_of("str::len"))


if __name__ == "__main__":
    unittest.main()
