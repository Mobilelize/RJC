import json
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

import rjc_dev


class DevRegistryTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name).resolve()
        self.registry = self.root / rjc_dev.IR_SOURCES / "Ir.java"
        self.registry.parent.mkdir(parents=True)
        (self.root / "tools").mkdir()
        (self.root / "Compiler.java").write_text("class Compiler {}", encoding="utf-8")
        (self.root / "Check.java").write_text("class Check { void provesConstant() {} }", encoding="utf-8")
        self.data = {
            "operations": [{"kind": "expression", "symbol": "Constant", "status": "verified",
                            "invariant": "integer literal", "checks": ["Check.java#provesConstant"]}],
        }

    def load(self):
        # The registry is the @IrOperation annotations on the IR declarations.
        records = "".join(
            '@IrOperation(kind = "%s", status = "%s", invariant = "%s", checks = {%s}) record %s() {} ' % (
                row["kind"], row["status"], row["invariant"], ", ".join('"%s"' % check for check in row["checks"]),
                row["symbol"]) for row in self.data["operations"])
        self.registry.write_text("final class Ir { " + records + "}", encoding="utf-8")
        return rjc_dev.load_registry(self.root)

    def test_regeneration_is_idempotent_and_keeps_handwritten_sections(self):
        operations = self.load()["operations"]
        document = f"before\n{rjc_dev.BEGIN}\nstale\n{rjc_dev.END}\nafter\n"
        generated = rjc_dev.generated_document(document, operations)
        self.assertIn("| IR expression | Constant | integer literal |", generated)
        self.assertTrue(generated.startswith("before\n") and generated.endswith("\nafter\n"))
        self.assertEqual(generated, rjc_dev.generated_document(generated, operations))
        with self.assertRaisesRegex(ValueError, "marker pair"):
            rjc_dev.generated_document("no markers", operations)

    def test_rejects_duplicate_unclassified_and_unproved_claims(self):
        row = self.data["operations"][0]
        self.data["operations"].append(row)
        with self.assertRaisesRegex(ValueError, "duplicate"):
            self.load()
        self.data["operations"].pop()
        row["status"] = "unclassified"
        with self.assertRaisesRegex(ValueError, "unclassified"):
            self.load()
        row["status"] = "verified"
        row["checks"] = []
        with self.assertRaisesRegex(ValueError, "missing or unknown evidence"):
            self.load()

    def test_rejects_stale_evidence(self):
        self.data["operations"][0]["checks"] = ["Check.java#renamedMethod"]
        with self.assertRaisesRegex(ValueError, "stale evidence"):
            self.load()

    def test_interop_inventory_tracks_contract_ids_and_documents_all_effects(self):
        identifier = "rjc.sample.close.v1"
        (self.root / "Compiler.java").write_text(f'class Compiler {{ String id = "{identifier}"; }}', encoding="utf-8")
        row = dict.fromkeys(rjc_dev.EFFECTS, "Unspecified")
        row.update(id=identifier, checks=["constant"])
        data = {"implementation": "Compiler.java", "contracts": [row],
                "evidence": {"constant": {"file": "Check.java", "test": "provesConstant"}}}
        inventory = self.root / rjc_dev.INTEROP
        inventory.write_text(json.dumps(data), encoding="utf-8")
        contracts = rjc_dev.load_contracts(self.root)
        document = f"{rjc_dev.INTEROP_BEGIN}\n{rjc_dev.INTEROP_END}\n"
        generated = rjc_dev.generated_contracts(document, contracts)
        self.assertIn(f"`{identifier}`", generated)
        self.assertEqual(generated, rjc_dev.generated_contracts(generated, contracts))
        row["retention"] = ""
        inventory.write_text(json.dumps(data), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "invalid retention effect"):
            rjc_dev.load_contracts(self.root)
        row.update(retention="Unspecified", id="rjc.sample.other.v1")
        inventory.write_text(json.dumps(data), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "contract IDs differ"):
            rjc_dev.load_contracts(self.root)

    def test_research_excerpt_is_bounded_and_rejects_stale_or_missing_sources(self):
        pinned = "first\nsecond\nthird\n"
        cache = self.root / "cache"
        checkout = cache / "pinned"
        checkout.mkdir(parents=True)
        file = checkout / "source"
        file.write_bytes(pinned.replace("\n", "\r\n").encode("utf-8"))
        inventory = {
            "repositories": {"upstream": {"revision": "a" * 40, "directory": "pinned"}},
            "topics": {"edge": {"summary": "Control flow edge", "implementation": [], "tests": [],
                                "upstream": [{"repository": "upstream", "file": "source", "symbol": "Call",
                                              "lines": [1, 2], "sha256": sha256(pinned.encode()).hexdigest()}]}},
        }
        result = rjc_dev.research_topic(self.root, cache, inventory, "edge", True)
        self.assertEqual("first\nsecond", result["upstream"][0]["source"])
        self.assertEqual("a" * 40, result["upstream"][0]["revision"])
        file.write_text("changed\n", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "stale pinned source"):
            rjc_dev.research_topic(self.root, cache, inventory, "edge", True)
        file.unlink()
        with self.assertRaisesRegex(ValueError, "missing pinned source"):
            rjc_dev.research_topic(self.root, cache, inventory, "edge", True)
        self.assertNotIn("source", rjc_dev.research_topic(self.root, cache, inventory, "edge", False)["upstream"][0])
