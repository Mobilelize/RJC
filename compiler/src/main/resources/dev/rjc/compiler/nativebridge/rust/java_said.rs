impl RjcJoined for String {
    fn most(&self) -> usize {
        self.len()
    }
    fn join(&self, text: &mut String) {
        text.push_str(self);
    }
}

/** toString() of a collection: its elements in the order of its iterator. */
#[allow(dead_code)]
fn __rjc_say<'a, T: RjcJoined + 'a>(open: char, items: impl Iterator<Item = &'a T>, close: char, text: &mut String) {
    text.push(open);
    for (index, item) in items.enumerate() {
        if index > 0 {
            text.push_str(", ");
        }
        item.join(text);
    }
    text.push(close);
}

impl<T: RjcElement + RjcJoined> RjcJoined for &RjcList<T> {
    fn most(&self) -> usize {
        2 + 4 * self.items.len()
    }
    fn join(&self, text: &mut String) {
        __rjc_say('[', self.items.iter(), ']', text);
    }
}
