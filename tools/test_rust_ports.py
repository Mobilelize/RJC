import json
from pathlib import Path
import tempfile
import unittest

import rust_ports
import rust_snapshot

ROOT = Path(__file__).resolve().parents[1]


class SnapshotTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.header, cls.items, cls.aliases = rust_snapshot.load()

    def test_snapshot_is_pinned_to_the_verified_toolchain(self):
        verified = json.loads((ROOT / "definitions/toolchain.json").read_text(encoding="utf-8"))["rust"]["verified"]
        self.assertEqual(verified["release"], self.header["release"])
        self.assertEqual(verified["commit"], self.header["commit"])
        self.assertEqual(sum(self.header["crates"].values()), len(self.items))

    def test_members_outside_the_strict_rules_say_why(self):
        reasons = {name: rust_ports.outside_rules(self.items["alloc::vec::Vec::" + name], [])
                   for name in ("as_ptr", "from_raw_parts", "into_raw_parts", "leak", "spare_capacity_mut", "push", "into_boxed_slice")}
        self.assertTrue(reasons["as_ptr"].startswith("raw pointer"))
        self.assertTrue(reasons["from_raw_parts"].startswith("unsafe fn"))
        self.assertTrue(reasons["into_raw_parts"].startswith("raw pointer"))
        self.assertTrue(reasons["leak"].startswith("leaks its storage"))
        self.assertTrue(reasons["spare_capacity_mut"].startswith("uninitialized memory"))
        self.assertEqual("", reasons["push"])
        self.assertTrue(rust_ports.outside_rules(self.items["core::sync::atomic::AtomicI32::compare_and_swap"], []).startswith("deprecated"))
        # Entry::or_default returns a borrow of the map; only a method named leak leaks.
        self.assertEqual("", rust_ports.outside_rules(self.items["std::collections::hash_map::Entry::or_default"], []))
        self.assertEqual("", reasons["into_boxed_slice"])
        # [MaybeUninit<T>]::write_copy_of_slice: the element type is only in the source file.
        self.assertTrue(rust_ports.outside_rules(self.items["slice::write_copy_of_slice"], []).startswith("uninitialized memory"))

    def test_slice_methods_of_alloc_are_read_from_the_source(self):
        # rustdoc JSON leaves out alloc's `impl<T> [T]`; the snapshot reads those methods from the source.
        self.assertEqual(13, self.header["fromSource"])
        cached = self.items["slice::sort_by_cached_key"]
        self.assertEqual(("method", "stable 1.34.0"), (cached["kind"], cached["stability"]))
        self.assertEqual("impl<T> fn<K, F>(&mut self, f: F) where F: FnMut(&T) -> K, K: Ord", cached["signature"])
        self.assertTrue(cached["source"].startswith("alloc/src/slice.rs:"))
        self.assertEqual("unstable allocator_api", self.items["slice::to_vec_in"]["stability"])
        self.assertIn("deprecated", self.items["slice::connect"]["stability"])

    def test_a_source_signature_is_written_as_rustdoc_writes_one(self):
        lines = ["pub fn sort_by<F>(&mut self, mut compare: F)", "where", "F: FnMut(&T, &T) -> Ordering,", "{"]
        self.assertEqual("impl<T> fn<F>(&mut self, compare: F) where F: FnMut(&T, &T) -> Ordering",
                         rust_snapshot.source_signature(lines, "impl<T> "))
        self.assertEqual("fn(&self) -> Vec<u8>", rust_snapshot.source_signature(["pub fn to_ascii_uppercase(&self) -> Vec<u8> {"], ""))

    def test_known_items_have_their_kind_stability_and_signature(self):
        push = self.items["alloc::vec::Vec::push"]
        self.assertEqual(("method", "stable 1.0.0"), (push["kind"], push["stability"]))
        self.assertIn("&mut self, value: T", push["signature"])
        self.assertEqual("fn(self) -> f64", self.items["f64::sqrt"]["signature"])
        self.assertEqual("impl", self.items["impl core::hash::Hash for i32"]["kind"])
        self.assertEqual("variant", self.items["core::option::Option::Some"]["kind"])
        # One method name in two inherent impl blocks is told apart by the self type.
        self.assertIn("core::option::Option<&T>::copied", self.items)
        self.assertIn("core::option::Option<&mut T>::copied", self.items)

    def test_items_record_the_targets_they_exist_on(self):
        self.assertEqual(6, len(self.header["targets"]))
        self.assertEqual("all", self.items["alloc::vec::Vec::push"]["targets"])
        unix = self.items["std::os::unix::fs::MetadataExt"]["targets"].split(",")
        self.assertTrue(all("linux" in triple or "darwin" in triple for triple in unix) and len(unix) == 4)
        windows = self.items["std::os::windows::fs::MetadataExt"]["targets"].split(",")
        self.assertTrue(all("windows" in triple for triple in windows) and len(windows) == 2)
        self.assertEqual(3, len(self.items["core::arch::x86::_mm_add_epi8"]["targets"].split(",")))
        self.assertEqual("none", self.items["core::arch::wasm32::i32x4_add"]["targets"])
        # The x86_64 module re-exports the x86 items.
        self.assertEqual("core::arch::x86::_mm_add_epi8",
                         rust_snapshot.resolve("std::arch::x86_64::_mm_add_epi8", self.items, self.aliases))

    def test_families_group_one_operation_across_types(self):
        rows = rust_ports.families(self.items, set(), minimum=10)
        wrapping = next(row for row in rows if row[0] == "wrapping_add")
        owners = {identifier.rsplit("::", 1)[0] for identifier in wrapping[2]}
        self.assertTrue({"i8", "i32", "i64", "u16", "usize"} <= owners)

    def test_implementation_tags_come_from_the_snapshot_and_fail_on_drift(self):
        import generate_families as families
        found = families.impl_ids(self.items, "core::option::Iter", ["core::iter::Iterator", "core::iter::FusedIterator"])
        self.assertEqual(["impl core::iter::Iterator for core::option::Iter<'a, A>",
                          "impl core::iter::FusedIterator for core::option::Iter<'_, A>"], found)
        # A trait implemented for &Option<T> is not one of Option<T>.
        self.assertEqual(["impl core::iter::IntoIterator for core::option::Option<T>"],
                         families.impl_ids(self.items, "core::option::Option", ["core::iter::IntoIterator"]))
        # FromFn is not DoubleEndedIterator in Rust: a class that claims it is an error.
        with self.assertRaises(ValueError):
            families.impl_ids(self.items, "core::iter::FromFn", ["core::iter::DoubleEndedIterator"],
                              required=["core::iter::DoubleEndedIterator"])
        # A member tagged with a trait function provides the row of its trait arguments only.
        self.assertEqual(["impl core::iter::Extend<T> for alloc::vec::Vec<T, A>"],
                         families.trait_rows(self.items, "alloc::vec::Vec", "core::iter::Extend", ""))
        self.assertEqual(["impl core::iter::Extend<&'a str> for alloc::string::String"],
                         families.trait_rows(self.items, "alloc::string::String", "core::iter::Extend", "Extend<&str>"))
        self.assertEqual(["impl core::ops::Shl<i8> for i32"], families.trait_rows(self.items, "i32", "core::ops::Shl", "Shl<i8>"))
        self.assertEqual(["impl core::ops::Add for i32"], families.trait_rows(self.items, "i32", "core::ops::Add", ""))
        # ExactSizeIterator is implemented for Range<i32>, not for Range<i64>.
        rows = families.impl_ids(self.items, "core::ops::Range", ["core::iter::ExactSizeIterator"])
        self.assertEqual(["impl core::iter::ExactSizeIterator for core::ops::Range<i32>"], families.instance_impls(rows, "Range<i32>"))
        self.assertEqual([], families.instance_impls(rows, "Range<i64>"))
        self.assertIn('"impl core::iter::Iterator for core::option::Iter<\'a, A>"',
                      families.rust_tag(["core::option::Iter"] + found, "note"))

    def test_reexports_resolve_to_the_defining_crate(self):
        resolve = lambda tag: rust_snapshot.resolve(tag, self.items, self.aliases)
        self.assertEqual("alloc::vec::Vec::push", resolve("std::vec::Vec::push"))
        self.assertEqual("core::option::Option", resolve("std::option::Option"))
        self.assertIsNone(resolve("alloc::vec::Vec::no_such_method"))


class ScannerTest(unittest.TestCase):
    def scan(self, text):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "Sample.java"
            path.write_text(text, encoding="utf-8")
            return rust_ports.scan(path, "Sample.java")

    def test_a_class_declares_what_it_does_not_provide_yet(self):
        ports = self.scan('''
            package sample;
            import dev.rjc.upstream.Rust;
            @Rust(value = {"core::option::Option", "impl core::clone::Clone for core::option::Option<T>"},
                  missing = {"#unwrap_or_default: T: Default", "core::option::Option<&T>::cloned: T: Clone, for now"})
            public interface Sample {
                @Rust(value = "#is_some", missing = {"#ignored: not a class"}) boolean isSome();
            }
        ''')
        declared = rust_ports.declared_missing(ports)
        self.assertEqual({"core::option::Option::unwrap_or_default": "T: Default",
                          "core::option::Option<&T>::cloned": "T: Clone, for now"}, declared)
        self.assertEqual(1, sum(1 for port in ports if port.missing and port.member == "type"))
        outside, waiting = rust_ports.classify_missing(["core::option::Option::unwrap_or_default"], {}, None, declared)
        self.assertEqual({}, outside)
        self.assertEqual(rust_ports.DECLARED + "T: Default", waiting["core::option::Option::unwrap_or_default"])

    def test_reads_class_member_and_nested_tags(self):
        ports = self.scan('''
            package sample;
            import dev.rjc.upstream.Rust;
            // @Rust("ignored::in::comment")
            @Rust(value = "alloc::vec::Vec", adapted = "fixed " + "element")
            @Deprecated
            public final class Sample {
                String text = "@Rust(\\"ignored::in::string\\") {";
                @Rust("#new") public Sample() {}
                @Rust({"#push", "alloc::vec::Vec::push_mut"}) @Override
                public <T> void push(int value) { if (value > 0) { } }
                @dev.rjc.upstream.Rust(value = "#capacity", revisit = "later")
                private int capacity;
                @Rust("core::option::Option")
                static final class Inner {
                    @Rust("#map") void map() {}
                }
                @Rust("#len") int size() { return 0; }
                record Pair(int a, int b) { @Rust(value = "slice::get", part = "pair") int get() { return a; } }
            }
            @Rust("#orphan") class Other {}
        ''')
        found = [(port.tag, port.java, port.member) for port in ports]
        self.assertEqual([
            ("alloc::vec::Vec", "sample.Sample", "type"),
            ("alloc::vec::Vec::new", "sample.Sample.Sample", "method"),
            ("alloc::vec::Vec::push", "sample.Sample.push", "method"),
            ("alloc::vec::Vec::push_mut", "sample.Sample.push", "method"),
            ("alloc::vec::Vec::capacity", "sample.Sample.capacity", "field"),
            ("core::option::Option", "sample.Sample.Inner", "type"),
            ("core::option::Option::map", "sample.Sample.Inner.map", "method"),
            ("alloc::vec::Vec::len", "sample.Sample.size", "method"),
            ("slice::get", "sample.Sample.Pair.get", "method"),
            ("#orphan", "sample.Other", "type"),
        ], found)
        self.assertEqual("fixed element", ports[0].adapted)
        self.assertEqual("later", ports[4].revisit)
        self.assertEqual("pair", ports[8].part)
        self.assertIn("relative tag", ports[9].problem)

    def test_a_comma_inside_type_arguments_does_not_end_the_declaration(self):
        ports = self.scan('''
            import dev.rjc.upstream.Rust;
            @Rust("alloc::vec::Vec") class Sample {
                @Rust("#pop") public static Result<Sample, Error> take(long value) { return null; }
                @Rust("#len") public <S extends Iterator<Integer, S>> void extend(IntoIterator<Integer, S> iter) {}
            }
        ''')
        self.assertEqual(["Sample", "take", "extend"], [port.java.rsplit(".", 1)[-1] for port in ports])
        self.assertEqual(["type", "method", "method"], [port.member for port in ports])

    def test_instances_of_one_type_and_trait_arguments_are_distinct_tags(self):
        ports = self.scan('''
            import dev.rjc.upstream.Rust;
            class Holder {
                @Rust(value = "core::ops::Range", instance = "Range<i32>") final class RangeI32 {
                    @Rust("#is_empty") boolean isEmpty() { return true; }
                }
                @Rust(value = "core::ops::Range", instance = "Range<i64>") final class RangeI64 {
                    @Rust("#is_empty") boolean isEmpty() { return true; }
                }
                @Rust(value = "core::ops::Shl::shl", part = "i32", instance = "Shl<i8>") int shlI8() { return 0; }
                @Rust(value = "core::ops::Shl::shl", part = "i32", instance = "Shl<i16>") int shlI16() { return 0; }
            }
        ''')
        header, items, aliases = rust_snapshot.load()
        self.assertEqual([""] * 6, [port.problem for port in rust_ports.analyse(ports, items, aliases)])

    def test_unknown_and_repeated_tags_are_reported_not_rejected(self):
        ports = self.scan('''
            import dev.rjc.upstream.Rust;
            @Rust("alloc::vec::Vec") class Sample {
                @Rust("#push") void a() {}
                @Rust("#push") void b() {}
                @Rust(value = "#pop", part = "int") void c() {}
                @Rust(value = "#pop", part = "long") void d() {}
                @Rust("#not_in_rust") void e() {}
            }
        ''')
        header, items, aliases = rust_snapshot.load()
        problems = {port.java: port.problem for port in rust_ports.analyse(ports, items, aliases)}
        self.assertIn("tagged more than once", problems["Sample.a"])
        self.assertIn("tagged more than once", problems["Sample.b"])
        self.assertEqual("", problems["Sample.c"])
        self.assertEqual("", problems["Sample.d"])
        self.assertEqual("not in the snapshot", problems["Sample.e"])
        self.assertIn("Sample.e", rust_ports.document(header, ports, items))


class RepositoryTest(unittest.TestCase):
    def test_generated_document_is_current_and_annotations_are_read(self):
        self.assertTrue(rust_ports.generate(ROOT, True), "run python tools/rjc_dev.py generate")
        tags = {(port.tag, port.part): port.java for port in rust_ports.collect(ROOT)}
        # One generic Rust type has a Java class per instance; the part keeps their tags apart.
        self.assertEqual("dev.rjc.rust.alloc.vec.VecI32.push", tags[("alloc::vec::Vec::push", "Vec<i32>")])


class TraitReachTest(unittest.TestCase):
    def test_counts_each_implementation_of_a_trait_function(self):
        _, items, aliases = rust_snapshot.load()
        ports = rust_ports.analyse(rust_ports.collect(ROOT), items, aliases)
        one = {identifier: item for identifier, item in items.items()
               if item["kind"] != "impl" or identifier.endswith(" for core::num::Saturating<i32>")}
        found = rust_ports.trait_reach(ports, one)
        self.assertEqual(found["implementations"], found["pairs"])       # an operator trait has one function
        self.assertEqual(found["pairs"], found["native"])
        # The ten operators Java provides. Add<&Saturating<i32>> is the Java method of Add: eight
        # of the ten take a second operand. AddAssign changes a Copy value and has no method on purpose.
        self.assertEqual(18, found["provided"])
        self.assertNotIn("core::ops::AddAssign", dict(found["traits"]))
        self.assertEqual([rust_ports.ASSIGNED], [reason for reason, _ in found["omitted"]])


if __name__ == "__main__":
    unittest.main()
