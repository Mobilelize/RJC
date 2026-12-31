impl<T: RjcElement> RjcWhole for RjcQueue<T> {
    fn same_whole(&self, other: &Self) -> bool {
        matches!(self.kind, RjcKind::Linked) && self.same_list(other)
    }
    fn hash_whole(&self) -> Option<i32> {
        matches!(self.kind, RjcKind::Linked).then(|| self.list_hash())
    }
}

impl<T> RjcCounts for RjcQueue<T> {
    fn counts(&self) -> i32 {
        self.changes
    }
}

/** descendingIterator of a queue with several names. */
#[allow(dead_code)]
struct RjcFarBack<T> {
    queue: RjcShared<RjcQueue<T>>,
    changes: i32,
    next: usize,
    last: Option<usize>,
}

#[allow(dead_code)]
impl<T: RjcElement> RjcFarBack<T> {
    fn over(queue: RjcShared<RjcQueue<T>>) -> Result<Self, JavaFault> {
        let (changes, next) = {
            let whole = queue.look()?;
            (whole.changes, whole.items.len())
        };
        Ok(RjcFarBack { queue, changes, next, last: None })
    }

    fn step<R>(&mut self, work: impl FnOnce(&mut RjcBackward<'_, T>) -> Result<R, JavaFault>) -> Result<R, JavaFault> {
        let mut whole = self.queue.change()?;
        if whole.changes != self.changes {
            return Err(__rjc_in_use());
        }
        let mut near = RjcBackward { queue: &mut *whole, next: self.next, last: self.last };
        let given = work(&mut near);
        (self.next, self.last) = (near.next, near.last);
        self.changes = whole.changes;
        given
    }

    fn has_next(&self) -> bool {
        self.next > 0
    }

    fn next(&mut self) -> Result<T, JavaFault> {
        self.step(|near| near.next())
    }

    fn remove(&mut self) -> Result<(), JavaFault> {
        self.step(|near| near.remove())
    }

    fn rest(&mut self, mut work: impl FnMut(T)) -> Result<(), JavaFault> {
        while self.has_next() {
            work(self.next()?);
        }
        Ok(())
    }
}
