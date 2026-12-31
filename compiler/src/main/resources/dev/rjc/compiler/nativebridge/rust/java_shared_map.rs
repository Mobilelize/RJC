impl<K: RjcElement, V: RjcElement> RjcWhole for RjcMap<K, V> {
    fn same_whole(&self, other: &Self) -> bool {
        self.same_map(other)
    }
    fn hash_whole(&self) -> Option<i32> {
        Some(self.map_hash())
    }
}

impl<K, V> RjcCounts for RjcMap<K, V> {
    fn counts(&self) -> i32 {
        self.changes
    }
}
