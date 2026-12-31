//! A Java collection that has several names: one in another collection or in a record, or one that a second variable names.
//! Every name is a counted reference to the one collection, as in Java. JavaShared decides for which types of a program the
//! names are of this kind; all others have one owner, which costs nothing. Appended when native code uses it.

/** What a collection is as an element of another one: Object.equals and Object.hashCode of its class. */
#[allow(dead_code)]
trait RjcWhole: Clone + 'static {
    fn same_whole(&self, other: &Self) -> bool;
    /** None for a class that has the equals of Object, as ArrayDeque. */
    fn hash_whole(&self) -> Option<i32>;
}

/** The lock is for collections that several threads read; it is never waited for. */
#[allow(dead_code)]
struct RjcShared<C>(std::sync::Arc<std::sync::RwLock<C>>);

impl<C> Clone for RjcShared<C> {
    #[inline]
    fn clone(&self) -> Self {
        RjcShared(std::sync::Arc::clone(&self.0))
    }
}

#[cold]
#[inline(never)]
fn __rjc_in_use() -> JavaFault {
    // Java finds this change when the method of the collection goes on after the lambda.
    __rjc_thrown(RJC_CONCURRENT, None)
}

#[allow(dead_code)]
impl<C> RjcShared<C> {
    #[inline]
    fn of(whole: C) -> Self {
        RjcShared(std::sync::Arc::new(std::sync::RwLock::new(whole)))
    }

    #[inline]
    fn look(&self) -> Result<std::sync::RwLockReadGuard<'_, C>, JavaFault> {
        match self.0.try_read() {
            Ok(guard) => Ok(guard),
            // A lambda ended a method of the collection with an exception: the collection itself is whole.
            Err(std::sync::TryLockError::Poisoned(guard)) => Ok(guard.into_inner()),
            Err(std::sync::TryLockError::WouldBlock) => {
                panic!("a lambda given to a method that changes a collection reads that collection, which native code does not do")
            }
        }
    }

    #[inline]
    fn change(&self) -> Result<std::sync::RwLockWriteGuard<'_, C>, JavaFault> {
        match self.0.try_write() {
            Ok(guard) => Ok(guard),
            Err(std::sync::TryLockError::Poisoned(guard)) => Ok(guard.into_inner()),
            Err(std::sync::TryLockError::WouldBlock) => Err(__rjc_in_use()),
        }
    }

    /** Java's == of two references. */
    #[inline]
    fn is(&self, other: &Self) -> bool {
        std::sync::Arc::ptr_eq(&self.0, &other.0)
    }
}

#[allow(dead_code)]
impl<C: Clone> RjcShared<C> {
    /** The elements for a call that changes another collection, which may be this one. */
    fn copy(&self) -> Result<C, JavaFault> {
        Ok(self.look()?.clone())
    }
}

impl<C: RjcWhole> RjcElement for RjcShared<C> {
    fn same(&self, other: &Self) -> bool {
        self.is(other) || __rjc_raise(self.look()).same_whole(&*__rjc_raise(other.look()))
    }
    fn hash_code(&self) -> i32 {
        // Java gives an object that has no hashCode of its own any number.
        __rjc_raise(self.look()).hash_whole().unwrap_or(1)
    }
}

impl<T: RjcElement> RjcWhole for RjcList<T> {
    fn same_whole(&self, other: &Self) -> bool {
        self.same_list(other)
    }
    fn hash_whole(&self) -> Option<i32> {
        Some(self.list_hash())
    }
}

/** What an iterator over a collection with several names compares: another name may change the collection between two steps. */
#[allow(dead_code)]
trait RjcCounts {
    fn counts(&self) -> i32;
}

impl<T> RjcCounts for RjcList<T> {
    fn counts(&self) -> i32 {
        self.changes
    }
}

/** Iterator of a map, a set or a queue with several names. It opens the collection for each step. */
#[allow(dead_code)]
struct RjcFar<T, C> {
    on: RjcShared<C>,
    changes: i32,
    next: i64,
    last: i64,
    read: fn(&C, i64) -> T,
    later: Vec<T>,
    gave: Option<T>,
}

#[allow(dead_code)]
impl<T: RjcElement, C: RjcWalk<T> + RjcCounts> RjcFar<T, C> {
    fn over(on: RjcShared<C>, start: impl FnOnce(&mut C) -> RjcWalker<'_, T, C>) -> Result<Self, JavaFault> {
        let mut whole = on.change()?;
        let changes = whole.counts();
        let RjcWalker { next, last, read, later, gave, .. } = start(&mut whole);
        drop(whole);
        Ok(RjcFar { on, changes, next, last, read, later, gave })
    }

    fn step<R>(&mut self, work: impl FnOnce(&mut RjcWalker<'_, T, C>) -> Result<R, JavaFault>) -> Result<R, JavaFault> {
        let mut whole = self.on.change()?;
        if whole.counts() != self.changes {
            return Err(__rjc_in_use());
        }
        let mut near = RjcWalker {
            on: &mut *whole,
            next: self.next,
            last: self.last,
            read: self.read,
            later: std::mem::take(&mut self.later),
            gave: self.gave.take(),
        };
        let given = work(&mut near);
        (self.next, self.last, self.later, self.gave) = (near.next, near.last, near.later, near.gave);
        self.changes = whole.counts();
        given
    }

    fn has_next(&self) -> bool {
        self.next >= 0 || !self.later.is_empty()
    }

    fn next(&mut self) -> Result<T, JavaFault> {
        self.step(|near| near.next())
    }

    fn remove(&mut self) -> Result<(), JavaFault> {
        if self.last < 0 && self.gave.is_none() {
            return Err(__rjc_thrown(RJC_ILLEGAL_STATE, None));
        }
        self.step(|near| near.remove())
    }

    fn rest(&mut self, mut work: impl FnMut(T)) -> Result<(), JavaFault> {
        while self.has_next() {
            work(self.next()?);
        }
        Ok(())
    }
}

/** Iterator and ListIterator of a list with several names. */
#[allow(dead_code)]
struct RjcFarList<T> {
    list: RjcShared<RjcList<T>>,
    changes: i32,
    next: i32,
    last: i32,
}

#[allow(dead_code)]
impl<T: RjcElement> RjcFarList<T> {
    fn over(list: RjcShared<RjcList<T>>, next: i32) -> Result<Self, JavaFault> {
        let changes = {
            let mut whole = list.change()?;
            whole.iterator_at(next)?;
            whole.changes
        };
        Ok(RjcFarList { list, changes, next, last: -1 })
    }

    fn step<R>(&mut self, work: impl FnOnce(&mut RjcCursor<'_, T>) -> Result<R, JavaFault>) -> Result<R, JavaFault> {
        let mut whole = self.list.change()?;
        if whole.changes != self.changes {
            return Err(__rjc_in_use());
        }
        let mut near = RjcCursor { list: &mut *whole, next: self.next, last: self.last };
        let given = work(&mut near);
        (self.next, self.last) = (near.next, near.last);
        self.changes = whole.changes;
        given
    }

    fn has_next(&self) -> bool {
        self.next != __rjc_raise(self.list.look()).size()
    }

    fn next(&mut self) -> Result<T, JavaFault> {
        self.step(|near| near.next())
    }

    fn has_previous(&self) -> bool {
        self.next != 0
    }

    fn previous(&mut self) -> Result<T, JavaFault> {
        self.step(|near| near.previous())
    }

    fn next_index(&self) -> i32 {
        self.next
    }

    fn previous_index(&self) -> i32 {
        self.next - 1
    }

    fn remove(&mut self) -> Result<(), JavaFault> {
        if self.last < 0 {
            return Err(__rjc_thrown(RJC_ILLEGAL_STATE, None));
        }
        self.step(|near| near.remove())
    }

    fn set(&mut self, item: T) -> Result<(), JavaFault> {
        if self.last < 0 {
            return Err(__rjc_thrown(RJC_ILLEGAL_STATE, None));
        }
        self.step(|near| near.set(item))
    }

    fn add(&mut self, item: T) -> Result<(), JavaFault> {
        self.step(|near| near.add(item))
    }

    fn rest(&mut self, mut work: impl FnMut(T)) -> Result<(), JavaFault> {
        while self.has_next() {
            work(self.next()?);
        }
        Ok(())
    }
}
