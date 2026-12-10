import unittest

import rust_inventory


SOURCE = """
impl Thing {
    /// Docs with a { brace } and a "string { " too.
    pub const fn from_bytes(bytes: [u8; 4]) -> Self {
        Self::from_bits(u32::from_be_bytes(bytes))
    }

    pub fn required(&self) -> u32;

    pub fn grow(&mut self, text: &str) {
        assert!(self.ok(), "{ not a brace");
        self.buf.reserve(text.len());
        for c in text.chars() {
            unsafe { self.push_unchecked(c) }
        }
        let tail = &self.buf[1..];
    }
}

macro_rules! int_impl {
    () => {
        pub const fn checked_twice(self) -> Option<Self> {
            self.checked_mul(2)
        }
    };
}

int_impl! {
    Self = i32,
}
""".strip("\\n").splitlines()


class BodyTest(unittest.TestCase):
    def line(self, text):
        return next(index + 1 for index, line in enumerate(SOURCE) if text in line)

    def test_an_array_type_in_the_signature_does_not_end_it(self):
        first, last, text = rust_inventory.body(SOURCE, self.line("fn from_bytes"))
        self.assertEqual((first, last), (self.line("fn from_bytes"), self.line("fn from_bytes") + 2))
        _, delegate, calls = rust_inventory.leads(text, first)
        self.assertEqual(delegate, "Self::from_bits")
        self.assertIn(("Self", "from_bits"), calls)

    def test_a_declaration_without_a_body_has_none(self):
        self.assertIsNone(rust_inventory.body(SOURCE, self.line("fn required")))

    def test_leads_report_lines_and_ignore_braces_in_strings(self):
        start = self.line("fn grow")
        first, last, text = rust_inventory.body(SOURCE, start)
        self.assertEqual(last, self.line("let tail") + 1)
        found, delegate, _ = rust_inventory.leads(text, first)
        self.assertEqual(found["panics"], [self.line("assert!"), self.line("let tail")])
        self.assertEqual(found["allocates"], [self.line("reserve")])
        self.assertEqual(found["unsafe"], [self.line("push_unchecked")])
        self.assertEqual(found["loops"], [self.line("for c in")])
        self.assertEqual(delegate, "")


class MacroTest(unittest.TestCase):
    def test_a_function_a_macro_generates_is_found_in_the_macro(self):
        sources = rust_inventory.Sources(None)
        sources.files["core/src/num/mod.rs"] = SOURCE
        line = lambda text: next(index + 1 for index, entry in enumerate(SOURCE) if entry.startswith(text))
        sources.macros = {"int_impl": [("core/src/num/mod.rs", line("macro_rules!"), line("int_impl! {") - 2)]}
        at, first, last, text = sources.locate("core/src/num/mod.rs", line("int_impl! {"), "checked_twice")
        self.assertEqual((at, first), ("core/src/num/mod.rs", line("        pub const fn checked_twice")))
        self.assertIn("checked_mul", "".join(text))


if __name__ == "__main__":
    unittest.main()
