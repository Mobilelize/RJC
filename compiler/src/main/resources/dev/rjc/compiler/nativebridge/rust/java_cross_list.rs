impl<T: RjcElement + RjcCross> RjcCross for RjcList<T> {
    fn cross_put(&self, out: &mut Vec<i8>) {
        self.fixed.cross_put(out);
        self.items.cross_put(out);
    }
    fn cross_take(input: &mut &[i8]) -> Self {
        let fixed = bool::cross_take(input);
        RjcList { items: Vec::cross_take(input), changes: 0, fixed, sized: false }
    }
}
