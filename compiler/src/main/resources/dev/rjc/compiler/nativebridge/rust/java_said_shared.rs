impl<C> RjcJoined for RjcShared<C>
where
    for<'a> &'a C: RjcJoined,
{
    fn most(&self) -> usize {
        8
    }
    fn join(&self, text: &mut String) {
        let whole = __rjc_raise(self.look());
        (&*whole).join(text);
    }
}
