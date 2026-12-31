//! Objects of plain Java classes in native code. A reference is a counted pointer, each field a cell of its own, so that all names
//! of an object see a change, also in other threads, as in Java. A field of a number is an atomic that is read and written
//! relaxed, which is a plain load and store. Objects that refer to each other in a circle are not freed. Appended when native code uses it.

#[allow(dead_code)]
struct RjcRef<C>(std::sync::Arc<C>);

impl<C> Clone for RjcRef<C> {
    #[inline]
    fn clone(&self) -> Self {
        RjcRef(std::sync::Arc::clone(&self.0))
    }
}

/** What the class of an object says of it; generated for each family of classes. */
#[allow(dead_code)]
trait RjcClass: Sized + Send + Sync + 'static {
    fn equal(one: &RjcRef<Self>, other: &RjcRef<Self>) -> bool {
        one.is(other)
    }
    fn hash(one: &RjcRef<Self>) -> i32 {
        // Any number, as Object.hashCode: the place of the object.
        (std::sync::Arc::as_ptr(&one.0) as usize >> 4) as i32
    }
    fn order(_: &RjcRef<Self>, _: &RjcRef<Self>) -> std::cmp::Ordering {
        std::cmp::Ordering::Equal
    }
    fn text(one: &RjcRef<Self>) -> String {
        format!("Object@{:x}", Self::hash(one))
    }
}

#[allow(dead_code)]
impl<C> RjcRef<C> {
    #[inline]
    fn of(object: C) -> Self {
        RjcRef(std::sync::Arc::new(object))
    }
    /** Java's == of two references. */
    #[inline]
    fn is(&self, other: &Self) -> bool {
        std::sync::Arc::ptr_eq(&self.0, &other.0)
    }
}

impl<C: RjcClass> RjcElement for RjcRef<C> {
    fn same(&self, other: &Self) -> bool {
        self.is(other) || C::equal(self, other)
    }
    fn hash_code(&self) -> i32 {
        C::hash(self)
    }
    fn natural(&self, other: &Self) -> std::cmp::Ordering {
        C::order(self, other)
    }
}

/** A value that a field can hold, and the cell that holds it. */
#[allow(dead_code)]
trait RjcHold: Sized {
    type Cell: Default + Send + Sync;
    fn read(cell: &Self::Cell) -> Self;
    fn write(cell: &Self::Cell, value: Self);
}

macro_rules! rjc_hold {
    ($($value:ty, $cell:ident, $to:expr, $from:expr;)*) => {$(
        impl RjcHold for $value {
            type Cell = std::sync::atomic::$cell;
            #[inline(always)]
            fn read(cell: &Self::Cell) -> Self {
                $from(cell.load(std::sync::atomic::Ordering::Relaxed))
            }
            #[inline(always)]
            fn write(cell: &Self::Cell, value: Self) {
                cell.store($to(value), std::sync::atomic::Ordering::Relaxed)
            }
        }
    )*};
}
rjc_hold! {
    bool, AtomicBool, |it| it, |it| it;
    i8, AtomicI8, |it| it, |it| it;
    i16, AtomicI16, |it| it, |it| it;
    u16, AtomicU16, |it| it, |it| it;
    i32, AtomicI32, |it| it, |it| it;
    i64, AtomicI64, |it| it, |it| it;
    f32, AtomicU32, f32::to_bits, f32::from_bits;
    f64, AtomicU64, f64::to_bits, f64::from_bits;
}

/** A reference: null at first. Nothing panics while it is locked. */
impl<T: Clone + Send + Sync> RjcHold for Option<T> {
    type Cell = std::sync::RwLock<Option<T>>;
    #[inline]
    fn read(cell: &Self::Cell) -> Self {
        cell.read().unwrap_or_else(|error| error.into_inner()).clone()
    }
    #[inline]
    fn write(cell: &Self::Cell, value: Self) {
        // The old value goes when the lock is open again: its end may read this field.
        let old = std::mem::replace(&mut *cell.write().unwrap_or_else(|error| error.into_inner()), value);
        drop(old);
    }
}

/** An array in a field. Most fields get one array for their whole life: it is reached without a lock. */
#[allow(dead_code)]
struct RjcRow<E> {
    once: std::sync::OnceLock<Box<[E]>>,
    moved: std::sync::atomic::AtomicBool,
    now: std::sync::RwLock<Option<Box<[E]>>>,
}

impl<E> Default for RjcRow<E> {
    fn default() -> Self {
        RjcRow { once: std::sync::OnceLock::new(), moved: std::sync::atomic::AtomicBool::new(false), now: std::sync::RwLock::new(None) }
    }
}

#[cold]
#[inline(never)]
fn __rjc_row_index(index: i32, length: usize) -> JavaFault {
    __rjc_thrown(RJC_BAD_ARRAY_INDEX, Some(&[&"Index ", &index, &" out of bounds for length ", &(length as i32)]))
}

#[allow(dead_code)]
impl<E: Default> RjcRow<E> {
    #[inline(always)]
    fn with<R>(&self, work: impl FnOnce(&[E]) -> Result<R, JavaFault>) -> Result<R, JavaFault> {
        if self.moved.load(std::sync::atomic::Ordering::Acquire) {
            return match &*self.now.read().unwrap_or_else(|error| error.into_inner()) {
                Some(items) => work(items),
                None => Err(__rjc_thrown(RJC_NULL, None)),
            };
        }
        match self.once.get() {
            Some(items) => work(items),
            None => Err(__rjc_thrown(RJC_NULL, None)),
        }
    }

    #[inline(always)]
    fn at<R>(&self, index: i32, work: impl FnOnce(&E) -> Result<R, JavaFault>) -> Result<R, JavaFault> {
        self.with(|items| match items.get(index as u32 as usize) {
            Some(item) => work(item),
            None => Err(__rjc_row_index(index, items.len())),
        })
    }

    fn give(&self, items: Box<[E]>) {
        if let Err(items) = self.once.set(items) {
            *self.now.write().unwrap_or_else(|error| error.into_inner()) = Some(items);
            self.moved.store(true, std::sync::atomic::Ordering::Release);
        }
    }

    fn fresh(&self, length: i32) -> Result<(), JavaFault> {
        if length < 0 {
            return Err(JavaFault::NegativeArraySize(length));
        }
        let mut items = Vec::new();
        if items.try_reserve_exact(length as usize).is_err() {
            return Err(JavaFault::OutOfMemory((length as usize).saturating_mul(std::mem::size_of::<E>()) as i64));
        }
        items.resize_with(length as usize, E::default);
        self.give(items.into_boxed_slice());
        Ok(())
    }

    fn fill<T: RjcHold<Cell = E> + Clone>(&self, values: &[T]) {
        self.give(
            values
                .iter()
                .map(|value| {
                    let cell = E::default();
                    T::write(&cell, value.clone());
                    cell
                })
                .collect(),
        );
    }

    fn back<T: RjcHold<Cell = E> + Clone>(&self, values: &[T]) -> Result<(), JavaFault> {
        self.with(|items| {
            items.iter().zip(values).for_each(|(item, value)| T::write(item, value.clone()));
            Ok(())
        })
    }

    fn copy<T: RjcHold<Cell = E>>(&self) -> Result<Vec<T>, JavaFault> {
        self.with(|items| Ok(items.iter().map(T::read).collect()))
    }
}

/** The values that an object held, which go one after the other: a long chain of objects would end the stack otherwise. */
#[allow(dead_code)]
fn __rjc_last(held: Box<dyn std::any::Any>) {
    thread_local!(static LEFT: std::cell::RefCell<Option<Vec<Box<dyn std::any::Any>>>> = const { std::cell::RefCell::new(None) });
    let first = LEFT.try_with(|left| {
        let mut left = left.borrow_mut();
        match &mut *left {
            Some(waiting) => {
                waiting.push(held);
                false
            }
            None => {
                *left = Some(vec![held]);
                true
            }
        }
    });
    if first != Ok(true) {
        return;
    }
    while let Some(next) = LEFT.with(|left| left.borrow_mut().as_mut().and_then(Vec::pop)) {
        drop(next);
    }
    LEFT.with(|left| *left.borrow_mut() = None);
}

/** synchronized: a thread that has the lock may take it again. */
#[allow(dead_code)]
struct RjcMonitor {
    has: std::sync::Mutex<(usize, u32)>,
    free: std::sync::Condvar,
}

impl Default for RjcMonitor {
    fn default() -> Self {
        RjcMonitor::new()
    }
}

#[allow(dead_code)]
impl RjcMonitor {
    const fn new() -> Self {
        RjcMonitor { has: std::sync::Mutex::new((0, 0)), free: std::sync::Condvar::new() }
    }
    fn me() -> usize {
        thread_local!(static ME: u8 = const { 0 });
        ME.with(|me| me as *const u8 as usize)
    }
    fn enter(&self) {
        let me = Self::me();
        let mut has = self.has.lock().unwrap_or_else(|error| error.into_inner());
        while has.1 > 0 && has.0 != me {
            has = self.free.wait(has).unwrap_or_else(|error| error.into_inner());
        }
        *has = (me, has.1 + 1);
    }
    fn leave(&self) {
        let mut has = self.has.lock().unwrap_or_else(|error| error.into_inner());
        has.1 -= 1;
        if has.1 == 0 {
            drop(has);
            self.free.notify_one();
        }
    }
}
