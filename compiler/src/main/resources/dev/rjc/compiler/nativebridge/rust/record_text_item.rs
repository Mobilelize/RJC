//! The String of a record that is in a collection. Appended by JavaCollections.

impl RjcElement for RjcText {
    #[inline]
    fn same(&self, other: &Self) -> bool {
        self.0 == other.0
    }
    fn hash_code(&self) -> i32 {
        self.0.encode_utf16().fold(0_i32, |hash, unit| hash.wrapping_mul(31).wrapping_add(i32::from(unit)))
    }
}
