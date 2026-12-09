from pathlib import Path
import tempfile
import unittest

import rust_ports
import rust_signature
import rust_snapshot


class ParseTest(unittest.TestCase):
    def test_parses_receiver_generics_bounds_and_result(self):
        parsed = rust_signature.parse("impl<T, A: Allocator> fn<F: FnMut(&T) -> bool>(&mut self, f: F) where T: Clone")
        self.assertEqual("&mut self", parsed.receiver)
        self.assertEqual({"T": [], "A": ["Allocator"]}, parsed.outer)
        self.assertEqual({"F": ["FnMut(&T) -> bool"]}, parsed.generics)
        self.assertEqual(["T: Clone"], parsed.where)
        self.assertIsNone(parsed.result)
        parsed = rust_signature.parse("const unsafe fn(self, rhs: Self) -> (Self, bool)")
        self.assertEqual({"const", "unsafe"}, parsed.flags)
        self.assertEqual("tuple", parsed.result.kind)
        self.assertEqual(["generic", "primitive"], [part.kind for part in parsed.result.arguments])

    def test_parses_type_forms(self):
        kinds = {"&'a mut [u8]": "ref", "*const T": "pointer", "[u8; 4]": "array", "Option<&T>": "path",
                 "impl Iterator<Item = T>": "impl", "dyn Any + Send": "dyn", "!": "never", "I::Output": "assoc",
                 "<T as Deref>::Target": "assoc", "fn(u8) -> u8": "fn", "()": "tuple"}
        for text, kind in kinds.items():
            self.assertEqual(kind, rust_signature.parse_type(text, {"T", "I"}).kind, text)
        with self.assertRaises(ValueError):
            rust_signature.parse("struct Vec")


class TranslateTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        _, cls.items, _ = rust_snapshot.load()
        cls.rules = rust_signature.Translator({"Option": "Option", "Result": "Result", "Vec": "Vector"})

    def java(self, identifier, instance=""):
        translation = self.rules.translate(identifier, self.items[identifier], instance)
        return translation.status, translation.java(self.rules.owner_class(identifier.rsplit("::", 1)[0]))

    def test_primitive_methods_become_static_methods_with_the_receiver_first(self):
        self.assertEqual(("exact", "static int wrappingAdd(int self, int rhs)"), self.java("i32::wrapping_add"))
        self.assertEqual(("exact", "static double sqrt(double self)"), self.java("f64::sqrt"))
        self.assertEqual(("exact", "static Option<Integer> checkedAdd(int self, int rhs)"), self.java("i32::checked_add"))
        self.assertEqual(("exact", "static String toUppercase(String self)"), self.java("str::to_uppercase"))

    def test_type_methods_closures_and_instances(self):
        self.assertEqual(("exact", "void push(T value)"), self.java("alloc::vec::Vec::push"))
        self.assertEqual(("exact", "void push(int value)"), self.java("alloc::vec::Vec::push", "Vec<i32>"))
        self.assertEqual(("exact", "Option<Integer> pop()"), self.java("alloc::vec::Vec::pop", "Vec<i32>"))
        self.assertEqual(("exact", "void retain(Predicate<T> f)"), self.java("alloc::vec::Vec::retain"))
        self.assertEqual(("exact", "Vector()"), self.java("alloc::vec::Vec::new"))
        self.assertEqual(("partial", "<U> Option<U> map(Function<T, U> f)"), self.java("core::option::Option::map"))

    def test_tuples_and_ambiguous_type_names(self):
        rules = rust_signature.Translator(rust_signature.class_map(
            {"core::cmp::Ordering": "Ordering", "core::option::Option": "Option"}, self.items), tuples=(2,))
        overflowing = rules.translate("i32::overflowing_add", self.items["i32::overflowing_add"])
        self.assertEqual("static Tuple2<Integer, Boolean> overflowingAdd(int self, int rhs)", overflowing.java())
        self.assertEqual("Ordering reverse()", rules.translate(
            "core::cmp::Ordering::reverse", self.items["core::cmp::Ordering::reverse"]).java())
        # The snapshot writes a shared type name with its full path, so the other Ordering finds no class.
        self.assertIn("core::sync::atomic::Ordering", self.items["core::sync::atomic::AtomicBool::load"]["signature"])
        atomic = rules.translate("core::sync::atomic::AtomicBool::load", self.items["core::sync::atomic::AtomicBool::load"])
        self.assertTrue(any("core::sync::atomic::Ordering: no Java class" in reason for reason in atomic.reasons))

    def test_lost_information_is_a_note_and_missing_rules_are_reasons(self):
        unsigned = self.rules.translate("u32::wrapping_add", self.items["u32::wrapping_add"])
        self.assertEqual("partial", unsigned.status)
        self.assertIn("unsigned meaning", unsigned.notes[0])
        reasons = {
            "i32::overflowing_add": "no TupleN record of this length",
            "core::arch::aarch64::vabdh_f16": "no 16-bit float carrier",
            "alloc::vec::Vec::set_len": "unsafe fn",
            "alloc::vec::Vec::as_ptr": "raw pointer",
            "alloc::vec::Vec::drain": "no Java class is tagged for this Rust type",
        }
        for identifier, reason in reasons.items():
            translation = self.rules.translate(identifier, self.items[identifier])
            self.assertEqual("none", translation.status, identifier)
            self.assertEqual("", translation.java())
            self.assertTrue(any(reason in text for text in translation.reasons), translation.reasons)

    def test_every_function_row_parses_or_reports(self):
        failures = [identifier for identifier, item in self.items.items() if rust_signature.function(item)
                    and self.rules.translate(identifier, item).status not in ("exact", "partial", "none")]
        self.assertEqual([], failures)


class StructureTest(unittest.TestCase):
    def rows(self, body):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "Sample.java"
            path.write_text("import dev.rjc.upstream.Rust;\n" + body, encoding="utf-8")
            _, items, aliases = rust_snapshot.load()
            ports = rust_ports.analyse(rust_ports.scan(path, "Sample.java"), items, aliases)
            return {row[0].java: row for row in rust_ports.structure(ports, items)}, rust_ports.undeclared(ports, items)

    def test_a_tagged_method_must_match_rust_or_state_the_difference(self):
        rows, failures = self.rows('''
            @Rust(value = "alloc::vec::Vec", instance = "Vec<i32>") class Sample {
                @Rust("#new") Sample() {}
                @Rust("#push") void push(int value) {}
                @Rust("#clear") int clear() { return 0; }
                @Rust(value = "#pop", adapted = "throws when empty") int pop() { return 0; }
                @Rust("#truncate") void truncate(int length) {}
            }''')
        self.assertTrue(rows["Sample.Sample"][3] and rows["Sample.push"][3])
        self.assertFalse(rows["Sample.pop"][3])
        self.assertEqual({"Sample.clear", "Sample.truncate"}, {row[0].java for row in failures})

    def test_a_difference_stated_on_the_class_covers_its_members_and_enum_constants_are_not_methods(self):
        rows, failures = self.rows('''
            @Rust(value = "alloc::vec::Vec", instance = "Vec<i32>", adapted = "lengths are int") class Sample {
                @Rust("#truncate") void truncate(int length) {}
            }
            enum Operator { @Rust("i32::wrapping_add") ADD("+"); Operator(String token) {} }''')
        self.assertEqual([], failures)
        self.assertEqual({"Sample.truncate"}, set(rows))

    def test_the_repository_has_no_unstated_difference(self):
        self.assertEqual([], rust_ports.structure_failures(rust_ports.ROOT))


class ImplementationTest(unittest.TestCase):
    """The snapshot's implementation rows give the types a trait's functions name."""

    @classmethod
    def setUpClass(cls):
        _, cls.items, _ = rust_snapshot.load()

    def test_an_operator_names_its_default_parameter_and_output(self):
        found = rust_signature.implementation(self.items, "core::ops::Add", "core::num::Saturating", "Saturating<i32>")
        self.assertEqual({"Self::Output": "Saturating<i32>", "Rhs": "Self"}, found)
        by_reference = rust_signature.implementation(self.items, "core::ops::Add", "core::num::Saturating", "Saturating<i32>",
                                                     ["&Saturating<i32>"])
        self.assertEqual("&Saturating<i32>", by_reference["Rhs"])
        # The output of the implementation for a reference is written as a projection, and resolved.
        self.assertEqual("Saturating<i32>", by_reference["Self::Output"])

    def test_an_implementation_for_a_reference_is_not_one_for_the_type(self):
        self.assertIsNone(rust_signature.implementation(self.items, "core::ops::Neg", "core::num::Saturating", "Saturating<u32>"))
        self.assertIn("impl core::ops::Neg for &core::num::Saturating<i32>", self.items)

    def test_a_supertrait_gives_its_associated_types(self):
        found = rust_signature.implementation(self.items, "core::iter::DoubleEndedIterator", "core::slice::Iter", "Iter<u8>")
        self.assertEqual({"Self::Item": "&'a u8"}, found)

    def test_a_chosen_index_type_fixes_the_output(self):
        index = self.items["core::ops::Index::index"]
        self.assertEqual({"Self::Output": "i16", "Idx": "usize"},
                         rust_signature.fixed_types(self.items, "core::ops::Index::index", index, "slice", "[i16]", "Index<usize>"))
        # Without a chosen index the output stays a projection, which has no Java type.
        open_output = rust_signature.fixed_types(self.items, "core::ops::Index::index", index, "slice", "[i16]")
        self.assertEqual("<I as SliceIndex<[i16]>>::Output", open_output["Self::Output"])
        self.assertEqual({"I": "usize", "I::Output": "i16"},
                         rust_signature.fixed_types(self.items, "slice::get", self.items["slice::get"], "", "[i16]", "::<usize>"))

    def test_an_unknown_projection_stays_as_written(self):
        self.assertEqual("<Q as Unknown>::Output", rust_signature.project(self.items, "<Q as Unknown>::Output"))
        self.assertEqual("Option<Saturating<i8>>", rust_signature.project(self.items, "Option<<Saturating<i8> as Neg>::Output>"))


if __name__ == "__main__":
    unittest.main()
