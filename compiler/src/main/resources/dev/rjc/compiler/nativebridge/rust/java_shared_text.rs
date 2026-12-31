impl RjcWhole for RjcBuilder {
    fn same_whole(&self, _other: &Self) -> bool {
        false
    }
    fn hash_whole(&self) -> Option<i32> {
        None
    }
}
