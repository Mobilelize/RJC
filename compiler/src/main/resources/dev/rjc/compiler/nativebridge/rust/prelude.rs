//! JavaFault and the helpers every checked library uses: Java's checks of arrays and ids, the catching of panics, the
//! reservation of memory as Java reports its failure. Appended before result.rs (RustRegionSource.FAULTS). Also the
//! prelude of the wrappers tools/generate_families.py checks.

#[allow(dead_code)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum JavaFault {
    DivideByZero,
    IndexOutOfBounds(i32, i32),
    NegativeArraySize(i32),
    // A bad index of a java.lang.String, its length in UTF-16 units, and whether all its characters are Latin-1.
    StringIndexOutOfBounds(i32, i32, bool),
    // A bad range of String.substring: begin, end, the length in UTF-16 units, and whether the call had one argument.
    StringRangeOutOfBounds(i32, i32, i32, bool),
    OutOfMemory(i64),
    Overflow(i64),
    Panic,
    // A throw of the program: the position in dev.rjc.runtime.bridge.Thrown, and whether RJC_THROWN holds its message.
    Thrown(u8, bool),
    // The fault of a function of another RJC library, given on as it came: value and status.
    Other(i64, i64),
    // A Java method that native code called threw; the JVM side holds the exception.
    Java,
}

/** A part of the message of a throw, as Java's + appends it. */
#[allow(dead_code)]
trait RjcSaid {
    fn say(&self, message: &mut Vec<u16>);
}
macro_rules! rjc_said {
    ($($number:ty),*) => {$(
        impl RjcSaid for $number {
            fn say(&self, message: &mut Vec<u16>) {
                message.extend(self.to_string().encode_utf16());
            }
        }
    )*};
}
rjc_said!(i8, i16, i32, i64, bool);
/** A Java char, also one half of a surrogate pair. */
impl RjcSaid for u16 {
    fn say(&self, message: &mut Vec<u16>) {
        message.push(*self);
    }
}
impl RjcSaid for &str {
    fn say(&self, message: &mut Vec<u16>) {
        message.extend(self.encode_utf16());
    }
}
thread_local! { static RJC_THROWN: std::cell::RefCell<Vec<u16>> = const { std::cell::RefCell::new(Vec::new()) }; }

/**
 * A throw of the program. The message, its UTF-16 units, stays with the thread until the boundary has read it
 * (RJC_STATUS_THROWN). Out of line and cold: a loop that may throw keeps a compare and a jump.
 */
#[allow(dead_code)]
#[cold]
#[inline(never)]
fn __rjc_thrown(kind: u8, message: Option<&[&dyn RjcSaid]>) -> JavaFault {
    if let Some(parts) = message {
        let mut text = Vec::new();
        for part in parts {
            part.say(&mut text);
        }
        RJC_THROWN.with(|slot| *slot.borrow_mut() = text);
    }
    JavaFault::Thrown(kind, message.is_some())
}

/** SharedIds.row: one load finds the generation and the row plus 1 of a slot; 0 is no element. */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_ids_row(slots: &[i64], key: i64) -> i32 {
    match slots.get(key as u32 as usize) {
        Some(&entry) if (entry ^ key) as u64 >> 32 == 0 => entry as i32 - 1,
        _ => -1,
    }
}

/** SharedIds.key. */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_ids_key(keys: &[i64], row: i32) -> Result<i64, JavaFault> {
    keys.get(row as usize).copied().ok_or(JavaFault::IndexOutOfBounds(row, keys.len() as i32))
}

/**
 * new T[size] with a length known only when it runs: Java's checks, a negative length first,
 * then the memory, which Rust's vec! would abort on. Every element is zero; the elements of
 * an array of records are all written before any is read (the frontend proves it).
 */
#[allow(dead_code)]
fn __rjc_new_array<T: Clone>(size: i32, zero: T) -> Result<Vec<T>, JavaFault> {
    if size < 0 {
        return Err(JavaFault::NegativeArraySize(size));
    }
    let count = size as usize;
    let mut values = Vec::<T>::new();
    if values.try_reserve_exact(count).is_err() {
        return Err(JavaFault::OutOfMemory((count as i64).checked_mul(std::mem::size_of::<T>() as i64).unwrap_or(-1)));
    }
    values.resize(count, zero);
    Ok(values)
}

/**
 * new T[rows][columns]: Java checks both lengths before it makes anything. Each row is a Vec of its own, as
 * each is an object in Java.
 */
#[allow(dead_code)]
fn __rjc_new_rows<T: Clone>(rows: i32, columns: i32, zero: T) -> Result<Vec<Vec<T>>, JavaFault> {
    if rows >= 0 && columns < 0 {
        return Err(JavaFault::NegativeArraySize(columns));
    }
    let mut all = __rjc_new_array(rows, Vec::new())?;
    for row in all.iter_mut() {
        *row = __rjc_new_array(columns, zero.clone())?;
    }
    Ok(all)
}

/** array.clone(), with Java's OutOfMemoryError where Rust's clone would abort. */
#[allow(dead_code)]
fn __rjc_clone_array<T: Copy>(array: &[T]) -> Result<Vec<T>, JavaFault> {
    let mut copy = Vec::<T>::new();
    if copy.try_reserve_exact(array.len()).is_err() {
        return Err(JavaFault::OutOfMemory(std::mem::size_of_val(array) as i64));
    }
    copy.extend_from_slice(array);
    Ok(copy)
}

/** t = a; a = b; b = t; of two arrays. */
#[allow(unused_macros)]
macro_rules! __rjc_swap {
    ($a:expr, $b:expr) => {
        core::mem::swap(&mut $a, &mut $b)
    };
}

/** f(x)[i]: an element of an array that has no name, with Java's check of the index. */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_at<T: Copy, A: AsRef<[T]>>(values: A, index: i32) -> Result<T, JavaFault> {
    let values = values.as_ref();
    values.get(index as usize).copied().ok_or(JavaFault::IndexOutOfBounds(index, values.len() as i32))
}

/** The element of an array of library values, lent; Java's check of the index. */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_item<T>(values: &mut [T], index: i32) -> Result<&mut T, JavaFault> {
    let length = values.len() as i32;
    values.get_mut(index as usize).ok_or(JavaFault::IndexOutOfBounds(index, length))
}

/** values[index] = value for an array of library values: the one that was there is dropped. */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_put_item<T>(values: &mut [T], index: i32, value: T) -> Result<(), JavaFault> {
    *__rjc_item(values, index)? = value;
    Ok(())
}

/** new T[size] of library values. The compiler has checked that the next statement writes every element. */
#[allow(dead_code)]
fn __rjc_new_items<T: Default>(size: i32) -> Result<Vec<T>, JavaFault> {
    if size < 0 {
        return Err(JavaFault::NegativeArraySize(size));
    }
    let count = size as usize;
    let mut values = Vec::<T>::new();
    if values.try_reserve_exact(count).is_err() {
        return Err(JavaFault::OutOfMemory((count as i64).checked_mul(std::mem::size_of::<T>() as i64).unwrap_or(-1)));
    }
    values.resize_with(count, T::default);
    Ok(values)
}

/** The length of an array of library values. */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_items_length<T>(values: &[T]) -> i32 {
    values.len() as i32
}

/** == on the constants of a library enum, of which Java has one object each. */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_same<T: PartialEq>(left: T, right: T) -> bool {
    left == right
}

/** f(x).length. */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_length<T, A: AsRef<[T]>>(values: A) -> i32 {
    values.as_ref().len() as i32
}

/** The check of SharedArray.pair, with its message. */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_distinct(first: i32, second: i32) -> Result<(), JavaFault> {
    assert!(first != second, "a pair of elements needs two different indexes");
    Ok(())
}

/**
 * Calls a Rust library function that may panic. The panic is not caught here: it
 * unwinds, as in Rust, to __rjc_guard at the exported function. Catching at every
 * call kept rustc from inlining an element access into its loop (measured,
 * docs/BENCHMARK-RESULTS.md).
 */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_catch<T>(body: impl FnOnce() -> T) -> Result<T, JavaFault> {
    Ok(body())
}

/**
 * The body of an exported function that may fail. A panic stops here and becomes a
 * fault with its message, so it never unwinds into the JVM. A fault
 * raised by a closure (__rjc_raise) arrives here too and is returned as it is.
 */
#[allow(dead_code)]
#[inline]
fn __rjc_guard<T>(body: impl FnOnce() -> Result<T, JavaFault>) -> Result<T, JavaFault> {
    static QUIET: std::sync::Once = std::sync::Once::new();
    QUIET.call_once(|| std::panic::set_hook(Box::new(|_| {})));
    match std::panic::catch_unwind(std::panic::AssertUnwindSafe(body)) {
        Ok(result) => result,
        Err(payload) if payload.is::<RjcRefused>() => Err(RJC_REFUSED.take().unwrap_or(JavaFault::Panic)),
        Err(payload) => Err(__rjc_panicked(payload)),
    }
}

/** The positions of Panic, RustException and StackOverflowError in dev.rjc.runtime.bridge.Thrown. */
#[allow(dead_code)]
const RJC_KIND_PANIC: u8 = 16;
#[allow(dead_code)]
const RJC_KIND_ERR: u8 = 17;
#[allow(dead_code)]
const RJC_KIND_STACK_OVERFLOW: u8 = 19;

/**
 * The fault that __rjc_raise unwound with, or a panic with the text that Rust gave it. The text stays where Rust made it,
 * until the boundary has read it or the thread panics again. Every library has this function: a copy of the text here kept
 * LLVM from removing an allocation of the program's own code (GuaranteeTest).
 */
#[allow(dead_code)]
#[cold]
#[inline(never)]
fn __rjc_panicked(payload: Box<dyn std::any::Any + Send>) -> JavaFault {
    if let Some(fault) = payload.downcast_ref::<JavaFault>() {
        return *fault;
    }
    if __rjc_panic_text(&*payload).is_none() {
        return JavaFault::Panic;
    }
    RJC_PANICKED.with(|slot| *slot.borrow_mut() = Some(payload));
    JavaFault::Thrown(RJC_KIND_PANIC, true)
}
thread_local! { static RJC_PANICKED: std::cell::RefCell<Option<Box<dyn std::any::Any + Send>>> = const { std::cell::RefCell::new(None) }; }

#[allow(dead_code)]
fn __rjc_panic_text(payload: &(dyn std::any::Any + Send)) -> Option<&str> {
    payload.downcast_ref::<String>().map(String::as_str).or_else(|| payload.downcast_ref::<&str>().copied())
}

/** Reads the text of the thread's last panic that had one. */
#[allow(dead_code)]
fn __rjc_last_panic<T>(read: impl FnOnce(&str) -> T) -> T {
    RJC_PANICKED.with(|slot| read(slot.borrow().as_deref().and_then(__rjc_panic_text).unwrap_or("")))
}

/** The Err of a function of a Rust file. Its Display may panic; the guard around the call catches that too. */
#[allow(dead_code)]
#[cold]
#[inline(never)]
fn __rjc_failed(error: impl std::fmt::Display) -> JavaFault {
    __rjc_thrown(RJC_KIND_ERR, Some(&[&error.to_string().as_str()]))
}

/**
 * The value of a closure body that may fail. A closure cannot return from the function
 * around it, so a fault unwinds, as a Java exception does, to the __rjc_guard of the
 * exported function, which returns the fault.
 * No panic hook runs and nothing else is called on the way.
 */
#[allow(dead_code)]
fn __rjc_raise<T>(result: Result<T, JavaFault>) -> T {
    match result {
        Ok(value) => value,
        Err(fault) => std::panic::resume_unwind(Box::new(fault)),
    }
}

/**
 * A refused allocation that unwinds to __rjc_guard, from a function whose loop must have no other
 * way out: a return of the fault can make a queue's loop a third slower (docs/BENCHMARK-RESULTS.md). There may
 * be no memory left, so the fault is kept for the thread and the payload has no size, which allocates nothing.
 */
#[allow(dead_code)]
#[cold]
#[inline(never)]
fn __rjc_refuse(fault: JavaFault) -> ! {
    RJC_REFUSED.set(Some(fault));
    std::panic::resume_unwind(Box::new(RjcRefused))
}
struct RjcRefused;
thread_local! { static RJC_REFUSED: std::cell::Cell<Option<JavaFault>> = const { std::cell::Cell::new(None) }; }

/**
 * Reserves room before a Vec function that would otherwise allocate inside std, where a
 * failed allocation aborts the process. The growth rule is the one the function uses.
 * A size Rust rejects as "capacity overflow" is a panic; any other failure is out of memory.
 */
#[allow(dead_code)]
fn __rjc_reserve<T>(vector: &mut Vec<T>, additional: usize, exact: bool) -> Result<(), JavaFault> {
    let result = if exact { vector.try_reserve_exact(additional) } else { vector.try_reserve(additional) };
    result.map_err(|_| {
        let bytes = vector.len().checked_add(additional).and_then(|count| count.checked_mul(std::mem::size_of::<T>()));
        match bytes {
            Some(bytes) if bytes <= isize::MAX as usize => JavaFault::OutOfMemory(bytes as i64),
            _ => JavaFault::Panic,
        }
    })
}

/**
 * The outcome of a try_reserve made before a collection function that would otherwise
 * allocate inside std (VecDeque, BinaryHeap), by the rule that function grows by. A
 * size Rust rejects as "capacity overflow" is a panic; any other failure is out of memory.
 */
#[allow(dead_code)]
fn __rjc_reserved<T>(length: usize, additional: usize, result: Result<(), std::collections::TryReserveError>) -> Result<(), JavaFault> {
    result.map_err(|_| {
        let bytes = length.checked_add(additional).and_then(|count| count.checked_mul(std::mem::size_of::<T>()));
        match bytes {
            Some(bytes) if bytes <= isize::MAX as usize => JavaFault::OutOfMemory(bytes as i64),
            _ => JavaFault::Panic,
        }
    })
}

/**
 * The start and end core::slice::range gives a range of a collection of `length`, or None
 * where it panics (an end past the length, a start after the end, an overflowing bound),
 * so a wrapper reserves only for a range Rust accepts.
 */
#[allow(dead_code)]
fn __rjc_range(range: (std::ops::Bound<usize>, std::ops::Bound<usize>), length: usize) -> Option<(usize, usize)> {
    let end = match range.1 {
        std::ops::Bound::Included(end) => end.checked_add(1)?,
        std::ops::Bound::Excluded(end) => end,
        std::ops::Bound::Unbounded => length,
    };
    let start = match range.0 {
        std::ops::Bound::Included(start) => start,
        std::ops::Bound::Excluded(start) => start.checked_add(1)?,
        std::ops::Bound::Unbounded => 0,
    };
    if start > end || end > length {
        None
    } else {
        Some((start, end))
    }
}

/**
 * The same for a String, whose bytes grow as a Vec<u8>. Room that is there already is seen here: for bytes try_reserve is a
 * call into std, which made building a text from small pieces take twice as long. For a Vec of numbers it is inlined, and
 * this check made it slower (docs/BENCHMARK-RESULTS.md).
 */
#[allow(dead_code)]
#[inline(always)]
fn __rjc_reserve_string(string: &mut String, additional: usize, exact: bool) -> Result<(), JavaFault> {
    if additional <= string.capacity() - string.len() {
        return Ok(());
    }
    __rjc_grow_string(string, additional, exact)
}
#[allow(dead_code)]
#[cold]
#[inline(never)]
fn __rjc_grow_string(string: &mut String, additional: usize, exact: bool) -> Result<(), JavaFault> {
    let result = if exact { string.try_reserve_exact(additional) } else { string.try_reserve(additional) };
    result.map_err(|_| match string.len().checked_add(additional) {
        Some(bytes) if bytes <= isize::MAX as usize => JavaFault::OutOfMemory(bytes as i64),
        _ => JavaFault::Panic,
    })
}

/// Two parameters that `@SameLength` names have different lengths: the caller broke the contract, and the method fails
/// where it starts, as Rust's `assert_eq!` would. Cold and apart, so that the comparison is all a caller keeps.
#[allow(dead_code)]
#[cold]
#[inline(never)]
fn __rjc_same_length(names: &str, first: usize, other: usize) -> ! {
    panic!("@SameLength({names}): {first} and {other} elements")
}
