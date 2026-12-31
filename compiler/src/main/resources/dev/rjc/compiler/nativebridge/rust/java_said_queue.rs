impl<T: RjcElement + RjcJoined> RjcJoined for &RjcQueue<T> {
    fn most(&self) -> usize {
        2 + 4 * self.items.len()
    }
    fn join(&self, text: &mut String) {
        __rjc_say('[', self.items.iter(), ']', text);
    }
}
