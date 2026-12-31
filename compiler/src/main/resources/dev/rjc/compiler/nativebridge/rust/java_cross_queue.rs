impl<T: RjcElement + RjcCross> RjcCross for RjcQueue<T> {
    fn cross_put(&self, out: &mut Vec<i8>) {
        let kind = match self.kind {
            RjcKind::Array => 0_i8,
            RjcKind::Linked => 1,
            RjcKind::Heap => {
                if self.order.is_none() {
                    2
                } else {
                    3
                }
            }
        };
        kind.cross_put(out);
        (self.items.len() as i32).cross_put(out);
        self.items.iter().for_each(|item| item.cross_put(out));
    }
    fn cross_take(input: &mut &[i8]) -> Self {
        let kind = match i8::cross_take(input) {
            0 => RjcKind::Array,
            1 => RjcKind::Linked,
            _ => RjcKind::Heap,
        };
        let mut queue = RjcQueue::made(kind, None);
        queue.items = Vec::cross_take(input).into();
        queue
    }
}
