//! java.util.ArrayDeque, LinkedList and PriorityQueue, with Java's rules: the same results, exceptions and order. JavaCollections
//! names the Java method of each function. Appended when native code uses one of them.
//!
//! One difference: a loop over an ArrayDeque that removes elements from the middle ends with ConcurrentModificationException;
//! OpenJDK's then goes on or not, by where its array has room. Java promises neither.

/** Which class it is: they differ in what a loop notices, in messages, and a PriorityQueue in its order. */
#[derive(Clone, Copy, PartialEq)]
enum RjcKind {
    Array,
    Linked,
    Heap,
}

#[allow(dead_code)]
#[derive(Clone)]
struct RjcQueue<T> {
    /** Of a heap always one piece from its start, as it only grows and shrinks at the end. */
    items: std::collections::VecDeque<T>,
    kind: RjcKind,
    order: RjcOrder<T>,
    changes: i32,
    /** How far the first element of an ArrayDeque moved: a loop keeps its place while elements leave or come at the ends. */
    front: i64,
}

#[allow(dead_code)]
impl<T: RjcElement> RjcQueue<T> {
    fn made(kind: RjcKind, order: RjcOrder<T>) -> Self {
        RjcQueue { items: std::collections::VecDeque::new(), kind, order, changes: 0, front: 0 }
    }

    #[inline]
    fn whole(&self) -> &Self {
        self
    }

    fn array() -> Self {
        Self::made(RjcKind::Array, None)
    }

    fn array_sized(capacity: i32) -> Result<Self, JavaFault> {
        let mut queue = Self::array();
        queue.room(capacity.max(0) as usize)?;
        Ok(queue)
    }

    fn array_copy(other: &impl RjcSource<T>) -> Result<Self, JavaFault> {
        let mut queue = Self::array();
        queue.add_all(other)?;
        Ok(queue)
    }

    fn linked() -> Self {
        Self::made(RjcKind::Linked, None)
    }

    fn linked_copy(other: &impl RjcSource<T>) -> Result<Self, JavaFault> {
        let mut queue = Self::linked();
        queue.add_all(other)?;
        Ok(queue)
    }

    fn heap() -> Self {
        Self::made(RjcKind::Heap, None)
    }

    fn heap_sized(capacity: i32) -> Result<Self, JavaFault> {
        if capacity < 1 {
            return Err(__rjc_thrown(RJC_ILLEGAL_ARGUMENT, None));
        }
        let mut queue = Self::heap();
        queue.room(capacity as usize)?;
        Ok(queue)
    }

    fn heap_with(order: impl Fn(T, T) -> i32 + Send + Sync + 'static) -> Result<Self, JavaFault> {
        Ok(Self::made(RjcKind::Heap, Some(std::sync::Arc::new(order))))
    }

    fn heap_sized_with(capacity: i32, order: impl Fn(T, T) -> i32 + Send + Sync + 'static) -> Result<Self, JavaFault> {
        let mut queue = Self::heap_sized(capacity)?;
        queue.order = Some(std::sync::Arc::new(order));
        Ok(queue)
    }

    fn heap_copy(other: &impl RjcSource<T>) -> Result<Self, JavaFault> {
        let mut queue = Self::heap();
        queue.room(other.count())?;
        other.each(|item| queue.items.push_back(item.clone()));
        match other.sorting() {
            Some(order) => queue.order = order,
            None => queue.heapify(),
        }
        Ok(queue)
    }

    #[inline]
    fn room(&mut self, more: usize) -> Result<(), JavaFault> {
        if more > self.items.capacity() - self.items.len() {
            self.grow(more)
        } else {
            Ok(())
        }
    }

    #[cold]
    #[inline(never)]
    fn grow(&mut self, more: usize) -> Result<(), JavaFault> {
        let size = self.items.len().saturating_add(more);
        if size > i32::MAX as usize || self.items.try_reserve(more).is_err() {
            return Err(JavaFault::OutOfMemory(size.saturating_mul(std::mem::size_of::<T>()) as i64));
        }
        Ok(())
    }

    #[inline]
    fn changed(&mut self) {
        self.changes = self.changes.wrapping_add(1);
    }

    /** A change at an end: a loop over an ArrayDeque does not notice it. */
    #[inline]
    fn end_changed(&mut self) {
        if self.kind != RjcKind::Array {
            self.changed();
        }
    }

    // The heap: binary, and moved as OpenJDK moves it, so that equal elements come out in the same order.

    fn heap_slice(&mut self) -> &mut [T] {
        self.items.make_contiguous()
    }

    fn up(&mut self, mut at: usize) {
        let order = self.order.clone();
        let items = self.heap_slice();
        while at > 0 {
            let parent = (at - 1) / 2;
            if __rjc_order(&order, &items[at], &items[parent]).is_ge() {
                break;
            }
            items.swap(at, parent);
            at = parent;
        }
    }

    /** Whether the element moved. */
    fn down(&mut self, start: usize) -> bool {
        let order = self.order.clone();
        let items = self.heap_slice();
        let mut at = start;
        loop {
            let mut child = 2 * at + 1;
            if child >= items.len() {
                break;
            }
            if child + 1 < items.len() && __rjc_order(&order, &items[child], &items[child + 1]).is_gt() {
                child += 1;
            }
            if __rjc_order(&order, &items[at], &items[child]).is_le() {
                break;
            }
            items.swap(at, child);
            at = child;
        }
        at != start
    }

    fn heapify(&mut self) {
        for at in (0..self.items.len() / 2).rev() {
            self.down(at);
        }
    }

    fn poll_heap(&mut self) -> Option<T> {
        let last = self.items.len().checked_sub(1)?;
        self.items.swap(0, last);
        let first = self.items.pop_back();
        self.down(0);
        first
    }

    /** Removes the element at a place. A last element that went up to a place before it is given back: an iterator has passed that place. */
    fn take(&mut self, at: usize) -> Option<T> {
        self.changed();
        if self.kind != RjcKind::Heap {
            self.items.remove(at);
            return None;
        }
        let last = self.items.len() - 1;
        self.items.swap(at, last);
        self.items.pop_back();
        if at == last || self.down(at) {
            return None;
        }
        let moved = self.items[at].clone();
        self.up(at);
        if self.items[at].same(&moved) {
            None
        } else {
            Some(moved)
        }
    }

    // Queue and Deque.

    #[inline]
    fn size(&self) -> i32 {
        self.items.len() as i32
    }

    #[inline]
    fn is_empty(&self) -> bool {
        self.items.is_empty()
    }

    #[inline]
    fn offer(&mut self, item: T) -> Result<bool, JavaFault> {
        self.room(1)?;
        self.end_changed();
        self.items.push_back(item);
        if self.kind == RjcKind::Heap {
            self.up(self.items.len() - 1);
        }
        Ok(true)
    }

    fn add_last(&mut self, item: T) -> Result<(), JavaFault> {
        self.offer(item).map(|_| ())
    }

    #[inline]
    fn add_first(&mut self, item: T) -> Result<(), JavaFault> {
        self.room(1)?;
        self.end_changed();
        self.front -= 1;
        self.items.push_front(item);
        Ok(())
    }

    fn offer_first(&mut self, item: T) -> Result<bool, JavaFault> {
        self.add_first(item).map(|_| true)
    }

    #[inline]
    fn poll(&mut self) -> Result<RjcBox<T>, JavaFault> {
        if self.items.is_empty() {
            return Ok(None);
        }
        self.end_changed();
        if self.kind == RjcKind::Heap {
            return Ok(self.poll_heap());
        }
        self.front += 1;
        Ok(self.items.pop_front())
    }

    #[inline]
    fn poll_last(&mut self) -> Result<RjcBox<T>, JavaFault> {
        if self.items.is_empty() {
            return Ok(None);
        }
        self.end_changed();
        Ok(self.items.pop_back())
    }

    #[inline]
    fn peek(&self) -> RjcBox<T> {
        self.items.front().cloned()
    }

    #[inline]
    fn peek_last(&self) -> RjcBox<T> {
        self.items.back().cloned()
    }

    fn element(&self) -> Result<T, JavaFault> {
        self.peek().ok_or_else(|| __rjc_thrown(RJC_NO_ELEMENT, None))
    }

    fn last(&self) -> Result<T, JavaFault> {
        self.peek_last().ok_or_else(|| __rjc_thrown(RJC_NO_ELEMENT, None))
    }

    #[inline]
    fn remove_first(&mut self) -> Result<T, JavaFault> {
        self.poll()?.ok_or_else(|| __rjc_thrown(RJC_NO_ELEMENT, None))
    }

    fn remove_last(&mut self) -> Result<T, JavaFault> {
        self.poll_last()?.ok_or_else(|| __rjc_thrown(RJC_NO_ELEMENT, None))
    }

    fn remove(&mut self, item: T) -> Result<bool, JavaFault> {
        let found = self.items.iter().position(|one| one.same(&item));
        if let Some(at) = found {
            self.take(at);
        }
        Ok(found.is_some())
    }

    fn remove_last_of(&mut self, item: T) -> Result<bool, JavaFault> {
        let found = self.items.iter().rposition(|one| one.same(&item));
        if let Some(at) = found {
            self.take(at);
        }
        Ok(found.is_some())
    }

    fn contains(&self, item: T) -> bool {
        self.items.iter().any(|one| one.same(&item))
    }

    fn contains_all(&self, other: &impl RjcSource<T>) -> bool {
        let mut all = true;
        other.each(|item| all = all && self.items.iter().any(|one| one.same(item)));
        all
    }

    fn clear(&mut self) {
        self.changed();
        self.items.clear();
    }

    fn add_all(&mut self, other: &impl RjcSource<T>) -> Result<bool, JavaFault> {
        self.room(other.count())?;
        let before = self.items.len();
        other.each(|item| {
            self.items.push_back(item.clone());
            if self.kind == RjcKind::Heap {
                self.up(self.items.len() - 1);
            }
        });
        let changed = self.items.len() != before;
        if changed {
            self.end_changed();
        }
        Ok(changed)
    }

    /** The test sees every element before one is removed. */
    fn keep(&mut self, mut wanted: impl FnMut(&T) -> bool) -> bool {
        let kept: Vec<bool> = self.items.iter().map(&mut wanted).collect();
        if kept.iter().all(|kept| *kept) {
            return false;
        }
        let mut at = 0;
        self.items.retain(|_| {
            at += 1;
            kept[at - 1]
        });
        self.changed();
        if self.kind == RjcKind::Heap {
            self.heapify();
        }
        true
    }

    fn remove_if(&mut self, mut test: impl FnMut(T) -> bool) -> Result<bool, JavaFault> {
        Ok(self.keep(|item| !test(item.clone())))
    }

    fn remove_all(&mut self, other: &impl RjcSource<T>) -> Result<bool, JavaFault> {
        Ok(self.keep(|item| !other.holds(item)))
    }

    fn retain_all(&mut self, other: &impl RjcSource<T>) -> Result<bool, JavaFault> {
        Ok(self.keep(|item| other.holds(item)))
    }

    fn for_each(&self, mut work: impl FnMut(T)) -> Result<(), JavaFault> {
        self.items.iter().for_each(|item| work(item.clone()));
        Ok(())
    }

    // What a LinkedList has as a List.

    fn at(&self, index: i32, size: i32) -> Result<usize, JavaFault> {
        if index < 0 || index >= size {
            Err(__rjc_list_place(index, self.size()))
        } else {
            Ok(index as usize)
        }
    }

    fn get(&self, index: i32) -> Result<T, JavaFault> {
        Ok(self.items[self.at(index, self.size())?].clone())
    }

    fn set(&mut self, index: i32, item: T) -> Result<T, JavaFault> {
        let at = self.at(index, self.size())?;
        Ok(std::mem::replace(&mut self.items[at], item))
    }

    fn insert(&mut self, index: i32, item: T) -> Result<(), JavaFault> {
        let at = self.at(index, self.size() + 1)?;
        self.room(1)?;
        self.changed();
        self.items.insert(at, item);
        Ok(())
    }

    fn insert_all(&mut self, index: i32, other: &impl RjcSource<T>) -> Result<bool, JavaFault> {
        let at = self.at(index, self.size() + 1)?;
        self.room(other.count())?;
        let after = self.items.split_off(at);
        other.each(|item| self.items.push_back(item.clone()));
        let changed = self.items.len() != at;
        self.items.extend(after);
        if changed {
            self.changed();
        }
        Ok(changed)
    }

    fn remove_at(&mut self, index: i32) -> Result<T, JavaFault> {
        let at = self.at(index, self.size())?;
        self.changed();
        Ok(self.items.remove(at).expect("an element that is there"))
    }

    fn index_of(&self, item: T) -> i32 {
        self.items.iter().position(|one| one.same(&item)).map_or(-1, |at| at as i32)
    }

    fn last_index_of(&self, item: T) -> i32 {
        self.items.iter().rposition(|one| one.same(&item)).map_or(-1, |at| at as i32)
    }

    fn same_list(&self, other: &Self) -> bool {
        self.items.len() == other.items.len() && self.items.iter().zip(&other.items).all(|(one, two)| one.same(two))
    }

    fn list_hash(&self) -> i32 {
        self.items.iter().fold(1_i32, |hash, item| hash.wrapping_mul(31).wrapping_add(item.hash_code()))
    }

    fn replace_all(&mut self, mut change: impl FnMut(T) -> T) -> Result<(), JavaFault> {
        for item in &mut self.items {
            *item = change(item.clone());
        }
        Ok(())
    }

    fn sort_with(&mut self, mut compare: impl FnMut(T, T) -> i32) -> Result<(), JavaFault> {
        self.items.make_contiguous().sort_by(|one, two| compare(one.clone(), two.clone()).cmp(&0));
        Ok(())
    }

    fn sort(&mut self) -> Result<(), JavaFault> {
        self.items.make_contiguous().sort_by(T::natural);
        Ok(())
    }

    // Loops and iterators.

    #[inline]
    fn changes(&self) -> i32 {
        self.changes
    }

    /** Of an ArrayDeque: the place in the lower half, counted from where the queue once began, and the end that the loop saw. */
    #[inline]
    fn start(&self) -> i64 {
        if self.kind == RjcKind::Array {
            (self.items.len() as i64) << 32 | (self.front as u32 as i64)
        } else {
            0
        }
    }

    #[inline]
    fn more(&self, place: i64) -> bool {
        if self.kind == RjcKind::Array {
            place >> 32 != 0
        } else {
            place < self.items.len() as i64
        }
    }

    #[inline]
    fn after(&self, place: i64) -> i64 {
        if self.kind == RjcKind::Array {
            ((place >> 32) - 1) << 32 | (place as u32).wrapping_add(1) as i64
        } else {
            place + 1
        }
    }

    #[inline]
    fn index(&self, place: i64) -> usize {
        if self.kind == RjcKind::Array {
            (place as u32).wrapping_sub(self.front as u32) as i32 as usize
        } else {
            place as usize
        }
    }

    #[inline]
    fn step(&self, place: i64, changes: i32) -> Result<T, JavaFault> {
        match self.items.get(self.index(place)) {
            Some(item) if self.changes == changes => Ok(item.clone()),
            _ => Err(__rjc_thrown(RJC_CONCURRENT, None)),
        }
    }

    fn cursor(&mut self) -> RjcWalker<'_, T, Self> {
        RjcWalker::new(self, |queue, place| queue.items[queue.index(place)].clone())
    }

    fn back_cursor(&mut self) -> RjcBackward<'_, T> {
        RjcBackward { next: self.items.len(), queue: self, last: None }
    }
}

impl<T: RjcElement> RjcSource<T> for RjcQueue<T> {
    fn count(&self) -> usize {
        self.items.len()
    }
    fn each(&self, work: impl FnMut(&T)) {
        self.items.iter().for_each(work);
    }
    fn holds(&self, item: &T) -> bool {
        self.items.iter().any(|one| one.same(item))
    }
    fn sorting(&self) -> Option<RjcOrder<T>> {
        if self.kind == RjcKind::Heap {
            Some(self.order.clone())
        } else {
            None
        }
    }
}

impl<T: RjcElement> RjcWalk<T> for RjcQueue<T> {
    fn drop_later(&mut self, item: &T) {
        if let Some(at) = self.items.iter().position(|one| one.same(item)) {
            self.take(at);
        }
    }
    fn first_place(&self) -> i64 {
        if self.items.is_empty() {
            -1
        } else {
            self.start()
        }
    }
    fn next_place(&self, place: i64) -> i64 {
        let next = self.after(place);
        if self.more(next) {
            next
        } else {
            -1
        }
    }
    fn drop_place(&mut self, place: i64, later: &mut Vec<T>) -> Result<i64, JavaFault> {
        let at = self.index(place);
        let next = self.next_place(place);
        if self.kind == RjcKind::Heap {
            let next = match self.take(at) {
                None => at,
                Some(moved) => {
                    later.push(moved);
                    at + 1
                }
            };
            return Ok(if next < self.items.len() { next as i64 } else { -1 });
        }
        self.take(at);
        Ok(if next < 0 {
            -1
        } else if self.kind == RjcKind::Array {
            (next >> 32) << 32 | (place as u32 as i64)
        } else {
            place
        })
    }
}

/** ArrayDeque.descendingIterator and that of a LinkedList. */
#[allow(dead_code)]
struct RjcBackward<'a, T> {
    queue: &'a mut RjcQueue<T>,
    next: usize,
    last: Option<usize>,
}

#[allow(dead_code)]
impl<T: RjcElement> RjcBackward<'_, T> {
    fn has_next(&self) -> bool {
        self.next > 0
    }

    fn next(&mut self) -> Result<T, JavaFault> {
        if self.next == 0 {
            return Err(__rjc_thrown(RJC_NO_ELEMENT, None));
        }
        self.next -= 1;
        self.last = Some(self.next);
        Ok(self.queue.items[self.next].clone())
    }

    fn remove(&mut self) -> Result<(), JavaFault> {
        let last = self.last.take().ok_or_else(|| __rjc_thrown(RJC_ILLEGAL_STATE, None))?;
        self.queue.take(last);
        Ok(())
    }

    fn rest(&mut self, mut work: impl FnMut(T)) -> Result<(), JavaFault> {
        while self.has_next() {
            work(self.next()?);
        }
        Ok(())
    }
}
