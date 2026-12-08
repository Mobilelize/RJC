import unittest

import rust_effects


SIGNED = """
macro_rules! int_impl { () => {
    pub const fn wrapping_add(self, rhs: Self) -> Self { intrinsics::wrapping_add(self, rhs) }
    pub const fn count_ones(self) -> u32 { (self as $UnsignedT).count_ones() }
    pub const fn wrapping_shl(self, rhs: u32) -> Self {
        // SAFETY: the masking by the bitsize of the type ensures that we do not shift out of bounds
        unsafe { self.unchecked_shl(rhs & (Self::BITS - 1)) }
    }
    pub const fn checked_add(self, rhs: Self) -> Option<Self> {
        let (a, b) = self.overflowing_add(rhs);
        if intrinsics::unlikely(b) { None } else { Some(a) }
    }
    pub const fn overflowing_add(self, rhs: Self) -> (Self, bool) {
        let (a, b) = intrinsics::add_with_overflow(self as $ActualT, rhs as $ActualT);
        (a as Self, b)
    }
    pub const fn abs(self) -> Self { if self.is_negative() { -self } else { self } }
    pub const fn is_negative(self) -> bool { self < 0 }
    pub const fn pow(self, exp: u32) -> Self { let mut acc = 1; acc = acc * self; acc }
    pub const fn isqrt(self) -> Self { assert!(self >= 0, "negative"); self }
    pub const fn uses_abs(self) -> Self { self.abs() }
    pub const fn unknown(self) -> Self { self.elsewhere() }
    pub const fn odd(self) -> Self { intrinsics::exotic(self) }
    pub const fn first(self) -> u8 { self.to_ne_bytes()[0] }
} }
"""
UNSIGNED = """
    pub const fn count_ones(self) -> u32 { return intrinsics::ctpop(self); }
    pub const fn to_ne_bytes(self) -> u8 { 0 }
"""


class EffectsTest(unittest.TestCase):
    def setUp(self):
        self.scan = rust_effects.Scan({"signed": SIGNED, "unsigned": UNSIGNED})

    def test_proves_only_bodies_without_a_panic_path(self):
        for name in ("wrapping_add", "count_ones", "wrapping_shl", "checked_add", "overflowing_add", "is_negative"):
            self.assertIsNone(self.scan.reason("signed", name), name)
        reasons = {"abs": "operator -", "pow": "operator *", "isqrt": "mentions assert", "uses_abs": "calls abs: operator -",
                   "unknown": "calls elsewhere, which is not in the scanned sources",
                   "odd": "intrinsic exotic is not on the list", "first": "indexing"}
        for name, reason in reasons.items():
            self.assertIn(reason, self.scan.reason("signed", name), name)

    def test_facts_round_trip_and_the_recorded_facts_cover_both_families(self):
        text = rust_effects.render(self.scan.rows(), "1.0.0")
        self.assertIn("signed\tabs\tunproved\toperator -", text)
        self.assertIn("signed\twrapping_add\tno\t", text)
        facts = rust_effects.load()
        self.assertTrue(facts[("signed", "wrapping_add")] and facts[("unsigned", "rotate_left")])
        self.assertFalse(facts[("signed", "pow")] or facts[("signed", "abs")])


if __name__ == "__main__":
    unittest.main()
