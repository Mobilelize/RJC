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
        tags = {port.tag: port.java for port in rust_ports.collect(ROOT)}
        self.assertEqual("dev.rjc.runtime.RjcIntVector.push", tags["alloc::vec::Vec::push"])


if __name__ == "__main__":
    unittest.main()
