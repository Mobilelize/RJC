impl<C: RjcWhole + RjcCross> RjcCross for RjcShared<C> {
    fn cross_put(&self, out: &mut Vec<i8>) {
        match self.look() {
            Ok(whole) => whole.cross_put(out),
            Err(_) => panic!("a collection that another thread changes goes to Java"),
        }
    }
    fn cross_take(input: &mut &[i8]) -> Self {
        RjcShared::of(C::cross_take(input))
    }
}
