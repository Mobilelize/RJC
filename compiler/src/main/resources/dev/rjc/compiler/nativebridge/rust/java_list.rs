//! java.util.ArrayList and the lists of List.of, with Java's rules: the same exceptions with the same messages, in the
//! same order. JavaCollections names the Java method of each function. Appended when native code uses a Java list.
//! An index is checked here, never by a panic of Rust.

/** A value that a Java collection holds: a box of a primitive or a record, compared and hashed as its Java class does. */
#[allow(dead_code)]
trait RjcElement: Clone + 'static {
    /** Object.equals. */
    fn same(&self, other: &Self) -> bool;
    /** Object.hashCode. */
    fn hash_code(&self) -> i32;
    /** Comparable.compareTo. The compiler refuses to ask a value without an order. */
    fn natural(&self, _: &Self) -> std::cmp::Ordering {
        unreachable!("a value without a natural order")
    }
    /** toString(), where a message needs it. */
    fn said(&self) -> Option<String> {
        None
    }
    /** How the message of Map.of and Set.of about this value, of a mapping, begins. */
    const TWICE: &'static str = "duplicate key: ";
}

/** A reference that may be null in Java. */
#[allow(dead_code)]
type RjcBox<T> = Option<T>;

/** intValue() and the others, or a use of the object: Java's NullPointerException when it is null. */
#[allow(dead_code)]
#[inline]
fn __rjc_unbox<T>(value: RjcBox<T>) -> Result<T, JavaFault> {
    value.ok_or_else(|| __rjc_thrown(RJC_NULL, None))
}

/** The object behind a variable that may be null, for a call of a method of it. */
#[allow(dead_code)]
fn __rjc_held<T>(value: &RjcBox<T>) -> Result<&T, JavaFault> {
    value.as_ref().ok_or_else(|| __rjc_thrown(RJC_NULL, None))
}

/** The same for a parameter that is lent (Lending): it holds a reference to the caller's. */
#[allow(dead_code)]
#[inline]
fn __rjc_lent<T>(value: RjcBox<&T>) -> Result<&T, JavaFault> {
    value.ok_or_else(|| __rjc_thrown(RJC_NULL, None))
}

/** The record behind one: its copies are one value, as a record does not change. */
#[allow(dead_code)]
fn __rjc_held_copy<T: Clone>(value: &RjcBox<T>) -> Result<T, JavaFault> {
    __rjc_held(value).cloned()
}

#[allow(dead_code)]
fn __rjc_held_text(value: &RjcBox<String>) -> Result<&str, JavaFault> {
    __rjc_held(value).map(String::as_str)
}

#[allow(dead_code)]
fn __rjc_copied<T: Clone>(value: &RjcBox<T>) -> RjcBox<T> {
    value.clone()
}

/** The String that a call gave, as a part of a joined text. */
#[allow(dead_code)]
fn __rjc_shown(value: RjcBox<String>) -> String {
    value.unwrap_or_else(|| String::from("null"))
}

/** A String that may be null, as a part of a joined text. */
#[allow(dead_code)]
fn __rjc_box_view(value: &RjcBox<String>) -> RjcBox<&str> {
    value.as_deref()
}

#[allow(dead_code)]
#[inline]
fn __rjc_none<T: Copy>(value: RjcBox<T>) -> bool {
    value.is_none()
}

#[allow(dead_code)]
#[inline]
fn __rjc_none_in<T>(value: &RjcBox<T>) -> bool {
    value.is_none()
}

/** null for a collection that refuses it in Java too. */
#[allow(dead_code)]
#[inline]
fn __rjc_box<T>(value: T) -> RjcBox<T> {
    Some(value)
}

/** An element for a collection that holds null in Java, which these here do not. */
#[allow(dead_code)]
#[inline]
fn __rjc_not_null<T>(value: RjcBox<T>) -> T {
    value.expect("a null is given to a collection of native code, which holds none: ask for null before")
}

/** Any collection, where a function only reads it. */
#[allow(dead_code)]
trait RjcSource<T> {
    fn count(&self) -> usize;
    fn each(&self, work: impl FnMut(&T));
    fn holds(&self, item: &T) -> bool;
    /** Of a sorted set or a PriorityQueue its order, which a new PriorityQueue takes over. */
    fn sorting(&self) -> Option<RjcOrder<T>> {
        None
    }
}

/** The order that a TreeMap or a PriorityQueue was given; without one its elements are Comparable. */
type RjcOrder<T> = Option<rjc_sync::Arc<dyn Fn(T, T) -> i32 + Send + Sync>>;

#[allow(dead_code)]
#[inline]
fn __rjc_order<T: RjcElement>(order: &RjcOrder<T>, one: &T, two: &T) -> std::cmp::Ordering {
    match order {
        None => one.natural(two),
        Some(order) => order(one.clone(), two.clone()).cmp(&0),
    }
}

/** Comparator.naturalOrder(), and the comparison of two keys. */
#[allow(dead_code)]
#[inline]
fn __rjc_natural<T: RjcElement>(one: T, two: T) -> i32 {
    one.natural(&two) as i32
}

/** Comparator.thenComparing: the second comparison is made only when the first finds no difference. */
#[allow(dead_code)]
#[inline]
fn __rjc_then(first: i32, second: impl FnOnce() -> i32) -> Result<i32, JavaFault> {
    Ok(if first != 0 { first } else { second() })
}

/** Comparator.comparing(key, order): the keys of both elements, compared by the order. */
#[allow(dead_code)]
#[inline]
fn __rjc_by<T>(one: T, two: T, order: impl FnOnce(T, T) -> i32) -> Result<i32, JavaFault> {
    Ok(order(one, two))
}

impl<T: RjcElement> RjcSource<T> for RjcList<T> {
    fn count(&self) -> usize {
        self.items.len()
    }
    fn each(&self, work: impl FnMut(&T)) {
        self.items.iter().for_each(work);
    }
    fn holds(&self, item: &T) -> bool {
        self.items.iter().any(|one| one.same(item))
    }
}

/** What an Iterator over a map, a set or a queue needs of it. A place says where an element is; -1 is none. */
#[allow(dead_code)]
trait RjcWalk<T> {
    fn first_place(&self) -> i64;
    fn next_place(&self, place: i64) -> i64;
    /** Removes the element there and gives the place of the next. An element that moved behind the iterator goes to later. */
    fn drop_place(&mut self, place: i64, later: &mut Vec<T>) -> Result<i64, JavaFault>;
    /** Removes an element that came from later. */
    fn drop_later(&mut self, _: &T) {}
}

/** Iterator of a map, a set or a queue. It borrows the collection, so that nothing else can change it while it is used. */
#[allow(dead_code)]
struct RjcWalker<'a, T, C> {
    on: &'a mut C,
    next: i64,
    last: i64,
    read: fn(&C, i64) -> T,
    later: Vec<T>,
    gave: Option<T>,
}

#[allow(dead_code)]
impl<'a, T: RjcElement, C: RjcWalk<T>> RjcWalker<'a, T, C> {
    fn new(on: &'a mut C, read: fn(&C, i64) -> T) -> Self {
        RjcWalker { next: on.first_place(), on, last: -1, read, later: Vec::new(), gave: None }
    }

    #[inline]
    fn has_next(&self) -> bool {
        self.next >= 0 || !self.later.is_empty()
    }

    #[inline]
    fn next(&mut self) -> Result<T, JavaFault> {
        if self.next < 0 {
            if self.later.is_empty() {
                return Err(__rjc_thrown(RJC_NO_ELEMENT, None));
            }
            self.last = -1;
            let item = self.later.remove(0);
            self.gave = Some(item.clone());
            return Ok(item);
        }
        self.last = self.next;
        self.next = self.on.next_place(self.next);
        Ok((self.read)(self.on, self.last))
    }

    fn remove(&mut self) -> Result<(), JavaFault> {
        if let Some(item) = self.gave.take() {
            self.on.drop_later(&item);
            return Ok(());
        }
        if self.last < 0 {
            return Err(__rjc_thrown(RJC_ILLEGAL_STATE, None));
        }
        self.next = self.on.drop_place(self.last, &mut self.later)?;
        self.last = -1;
        Ok(())
    }

    fn rest(&mut self, mut work: impl FnMut(T)) -> Result<(), JavaFault> {
        while self.has_next() {
            work(self.next()?);
        }
        Ok(())
    }
}

macro_rules! rjc_item {
    ($($number:ty: $hash:expr, $said:expr);*) => {$(
        impl RjcElement for $number {
            #[inline]
            fn same(&self, other: &Self) -> bool { self == other }
            #[inline]
            fn hash_code(&self) -> i32 { let hash: fn($number) -> i32 = $hash; hash(*self) }
            #[inline]
            fn natural(&self, other: &Self) -> std::cmp::Ordering { self.cmp(other) }
            fn said(&self) -> Option<String> { let said: fn($number) -> String = $said; Some(said(*self)) }
        }
    )*};
}
rjc_item!(i8: i32::from, |value| value.to_string(); i16: i32::from, |value| value.to_string();
          u16: i32::from, |value| String::from_utf16_lossy(&[value]); i32: |value| value, |value| value.to_string();
          i64: |value| (value ^ ((value as u64) >> 32) as i64) as i32, |value| value.to_string();
          bool: |value| if value { 1231 } else { 1237 }, |value| value.to_string());

/** A String: its hash is of UTF-16 units, and so is its order. */
impl RjcElement for String {
    #[inline]
    fn same(&self, other: &Self) -> bool {
        self == other
    }
    fn hash_code(&self) -> i32 {
        if self.is_ascii() {
            self.bytes().fold(0_i32, |hash, unit| hash.wrapping_mul(31).wrapping_add(unit as i32))
        } else {
            self.encode_utf16().fold(0_i32, |hash, unit| hash.wrapping_mul(31).wrapping_add(unit as i32))
        }
    }
    fn natural(&self, other: &Self) -> std::cmp::Ordering {
        if self.is_ascii() && other.is_ascii() {
            self.cmp(other)
        } else {
            self.encode_utf16().cmp(other.encode_utf16())
        }
    }
    fn said(&self) -> Option<String> {
        Some(self.clone())
    }
}

/** Double and Float compare their bits, where every NaN is one value above all others, and -0.0 comes before 0.0. */
macro_rules! rjc_item_float {
    ($($number:ty: $hash:expr),*) => {$(
        impl RjcElement for $number {
            #[inline]
            fn same(&self, other: &Self) -> bool { self.to_bits() == other.to_bits() || self.is_nan() && other.is_nan() }
            #[inline]
            fn hash_code(&self) -> i32 { let hash: fn($number) -> i32 = $hash; hash(if self.is_nan() { <$number>::NAN } else { *self }) }
            #[inline]
            fn natural(&self, other: &Self) -> std::cmp::Ordering {
                match (self.is_nan(), other.is_nan()) {
                    (false, false) => self.total_cmp(other),
                    (left, right) => left.cmp(&right),
                }
            }
        }
    )*};
}
rjc_item_float!(f32: |value| value.to_bits() as i32, f64: |value| (value.to_bits() ^ (value.to_bits() >> 32)) as i32);

/** The positions in dev.rjc.runtime.bridge.Thrown; JavaCollectionsTest compares them. */
const RJC_ILLEGAL_ARGUMENT: u8 = 1;
const RJC_ILLEGAL_STATE: u8 = 2;
const RJC_UNSUPPORTED: u8 = 3;
const RJC_BAD_INDEX: u8 = 4;
const RJC_BAD_ARRAY_INDEX: u8 = 5;
const RJC_NO_ELEMENT: u8 = 12;
const RJC_CONCURRENT: u8 = 13;
const RJC_NULL: u8 = 10;

#[cold]
#[inline(never)]
fn __rjc_list_index(index: i32, size: i32) -> JavaFault {
    __rjc_thrown(RJC_BAD_INDEX, Some(&[&"Index ", &index, &" out of bounds for length ", &size]))
}
#[cold]
#[inline(never)]
fn __rjc_list_place(index: i32, size: i32) -> JavaFault {
    __rjc_thrown(RJC_BAD_INDEX, Some(&[&"Index: ", &index, &", Size: ", &size]))
}

/** A Java list. The elements are values, so that two lists never share one that can change. */
#[allow(dead_code)]
#[derive(Clone)]
struct RjcList<T> {
    items: Vec<T>,
    /** ArrayList.modCount: a loop over the list compares it. */
    changes: i32,
    /** Made by List.of, List.copyOf or Collections.nCopies: every change throws. */
    fixed: bool,
    /** Made by Arrays.asList: its elements change, its size does not. */
    sized: bool,
}

#[allow(dead_code)]
impl<T: RjcElement> RjcList<T> {
    fn new() -> Self {
        RjcList { items: Vec::new(), changes: 0, fixed: false, sized: false }
    }

    fn sized(capacity: i32) -> Result<Self, JavaFault> {
        if capacity < 0 {
            return Err(__rjc_thrown(RJC_ILLEGAL_ARGUMENT, Some(&[&"Illegal Capacity: ", &capacity])));
        }
        let mut list = Self::new();
        list.room(capacity as usize)?;
        Ok(list)
    }

    /** The list, where a text is made of it. */
    #[inline]
    fn whole(&self) -> &Self {
        self
    }

    /** new ArrayList<>(other). */
    fn copied(other: &impl RjcSource<T>) -> Result<Self, JavaFault> {
        let mut list = Self::sized(other.count() as i32)?;
        other.each(|item| list.items.push(item.clone()));
        Ok(list)
    }

    /** One more element of List.of(a, b, ...), which are given in Java's order. */
    fn with(mut self, item: T) -> Result<Self, JavaFault> {
        self.room(1)?;
        self.items.push(item);
        Ok(self)
    }

    fn fixed(mut self) -> Self {
        self.fixed = true;
        self
    }

    fn copy_of(other: &impl RjcSource<T>) -> Result<Self, JavaFault> {
        Ok(Self::copied(other)?.fixed())
    }

    fn copies(count: i32, item: T) -> Result<Self, JavaFault> {
        if count < 0 {
            return Err(__rjc_thrown(RJC_ILLEGAL_ARGUMENT, Some(&[&"List length = ", &count])));
        }
        let mut list = Self::sized(count)?;
        list.items.resize(count as usize, item);
        Ok(list.fixed())
    }

    /** Memory for more elements: Java's OutOfMemoryError where there is none, or where the size is no int. */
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

    /** Before every change. */
    #[inline]
    fn resizable(&self) -> Result<(), JavaFault> {
        if self.fixed || self.sized {
            Err(__rjc_thrown(RJC_UNSUPPORTED, None))
        } else {
            Ok(())
        }
    }

    #[inline]
    fn writable(&self) -> Result<(), JavaFault> {
        if self.fixed {
            Err(__rjc_thrown(RJC_UNSUPPORTED, None))
        } else {
            Ok(())
        }
    }

    #[inline]
    fn changed(&mut self) {
        self.changes = self.changes.wrapping_add(1);
    }

    #[cold]
    #[inline(never)]
    fn outside(&self, index: i32) -> JavaFault {
        let size = self.size();
        // List.of has a class for up to two elements and one with an array: their messages differ.
        if !self.fixed {
            __rjc_list_index(index, size)
        } else if size == 1 || size == 2 {
            __rjc_thrown(RJC_BAD_INDEX, Some(&[&"Index: ", &index, &" Size: ", &size]))
        } else {
            __rjc_thrown(RJC_BAD_ARRAY_INDEX, Some(&[&"Index ", &index, &" out of bounds for length ", &size]))
        }
    }

    #[inline]
    fn at(&self, index: i32) -> Result<usize, JavaFault> {
        if (index as usize) < self.items.len() {
            Ok(index as usize)
        } else {
            Err(self.outside(index))
        }
    }

    fn place(&self, index: i32) -> Result<usize, JavaFault> {
        if index < 0 || index > self.size() {
            Err(__rjc_list_place(index, self.size()))
        } else {
            Ok(index as usize)
        }
    }

    #[inline]
    fn size(&self) -> i32 {
        self.items.len() as i32
    }

    #[inline]
    fn is_empty(&self) -> bool {
        self.items.is_empty()
    }

    #[inline]
    fn get(&self, index: i32) -> Result<T, JavaFault> {
        match self.items.get(index as usize) {
            Some(item) => Ok(item.clone()),
            None => Err(self.outside(index)),
        }
    }

    fn set(&mut self, index: i32, item: T) -> Result<T, JavaFault> {
        self.writable()?;
        let at = self.at(index)?;
        Ok(std::mem::replace(&mut self.items[at], item))
    }

    #[inline]
    fn add(&mut self, item: T) -> Result<bool, JavaFault> {
        self.resizable()?;
        self.room(1)?;
        self.changed();
        self.items.push(item);
        Ok(true)
    }

    fn insert(&mut self, index: i32, item: T) -> Result<(), JavaFault> {
        self.resizable()?;
        let at = self.place(index)?;
        self.room(1)?;
        self.changed();
        self.items.insert(at, item);
        Ok(())
    }

    fn add_first(&mut self, item: T) -> Result<(), JavaFault> {
        self.insert(0, item)
    }

    fn add_last(&mut self, item: T) -> Result<(), JavaFault> {
        self.add(item).map(|_| ())
    }

    fn add_all(&mut self, other: &impl RjcSource<T>) -> Result<bool, JavaFault> {
        self.writable()?;
        if self.sized && other.count() != 0 {
            self.resizable()?;
        }
        self.room(other.count())?;
        self.changed();
        other.each(|item| self.items.push(item.clone()));
        Ok(other.count() != 0)
    }

    fn insert_all(&mut self, index: i32, other: &impl RjcSource<T>) -> Result<bool, JavaFault> {
        self.writable()?;
        if self.sized && other.count() != 0 {
            self.resizable()?;
        }
        let at = self.place(index)?;
        self.room(other.count())?;
        self.changed();
        let mut given = Vec::with_capacity(other.count());
        other.each(|item| given.push(item.clone()));
        self.items.splice(at..at, given);
        Ok(other.count() != 0)
    }

    fn remove_at(&mut self, index: i32) -> Result<T, JavaFault> {
        self.resizable()?;
        let at = self.at(index)?;
        self.changed();
        Ok(self.items.remove(at))
    }

    fn remove(&mut self, item: T) -> Result<bool, JavaFault> {
        self.writable()?;
        let found = self.items.iter().position(|one| one.same(&item));
        if let Some(at) = found {
            self.resizable()?;
            self.changed();
            self.items.remove(at);
        }
        Ok(found.is_some())
    }

    fn remove_first(&mut self) -> Result<T, JavaFault> {
        if self.items.is_empty() {
            Err(__rjc_thrown(RJC_NO_ELEMENT, None))
        } else {
            self.remove_at(0)
        }
    }

    fn remove_last(&mut self) -> Result<T, JavaFault> {
        if self.items.is_empty() {
            Err(__rjc_thrown(RJC_NO_ELEMENT, None))
        } else {
            self.remove_at(self.size() - 1)
        }
    }

    fn first(&self) -> Result<T, JavaFault> {
        self.items.first().cloned().ok_or_else(|| __rjc_thrown(RJC_NO_ELEMENT, None))
    }

    fn last(&self) -> Result<T, JavaFault> {
        self.items.last().cloned().ok_or_else(|| __rjc_thrown(RJC_NO_ELEMENT, None))
    }

    fn clear(&mut self) -> Result<(), JavaFault> {
        self.writable()?;
        if !self.items.is_empty() {
            self.resizable()?;
        }
        self.changed();
        self.items.clear();
        Ok(())
    }

    fn contains(&self, item: T) -> bool {
        self.items.iter().any(|one| one.same(&item))
    }

    fn contains_all(&self, other: &impl RjcSource<T>) -> bool {
        let mut all = true;
        other.each(|item| all = all && self.holds(item));
        all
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

    /** Keeps what the test wants kept. The test sees every element before one is removed, so a throw of it changes nothing. */
    fn keep(&mut self, mut wanted: impl FnMut(&T) -> bool) -> Result<bool, JavaFault> {
        let kept: Vec<bool> = self.items.iter().map(&mut wanted).collect();
        if kept.iter().all(|kept| *kept) {
            return Ok(false);
        }
        self.resizable()?;
        let mut at = 0;
        self.items.retain(|_| {
            at += 1;
            kept[at - 1]
        });
        self.changed();
        Ok(true)
    }

    fn remove_all(&mut self, other: &impl RjcSource<T>) -> Result<bool, JavaFault> {
        self.writable()?;
        self.keep(|item| !other.holds(item))
    }

    fn retain_all(&mut self, other: &impl RjcSource<T>) -> Result<bool, JavaFault> {
        self.writable()?;
        self.keep(|item| other.holds(item))
    }

    fn remove_if(&mut self, mut test: impl FnMut(T) -> bool) -> Result<bool, JavaFault> {
        self.writable()?;
        __rjc_guard(|| self.keep(|item| !test(item.clone())))
    }

    fn replace_all(&mut self, mut change: impl FnMut(T) -> T) -> Result<(), JavaFault> {
        self.writable()?;
        __rjc_guard(|| {
            for item in &mut self.items {
                *item = change(item.clone());
            }
            Ok(())
        })?;
        self.changed();
        Ok(())
    }

    fn for_each(&self, mut work: impl FnMut(T)) -> Result<(), JavaFault> {
        __rjc_guard(|| {
            for item in &self.items {
                work(item.clone());
            }
            Ok(())
        })
    }

    /** Stable, as Java's sort. A comparator that contradicts itself gives some order, and may end with an exception, as in Java. */
    fn sort_with(&mut self, mut compare: impl FnMut(T, T) -> i32) -> Result<(), JavaFault> {
        self.writable()?;
        __rjc_guard(|| {
            self.items.sort_by(|one, two| compare(one.clone(), two.clone()).cmp(&0));
            Ok(())
        })?;
        self.changed();
        Ok(())
    }

    fn ensure_capacity(&mut self, capacity: i32) -> Result<(), JavaFault> {
        self.room((capacity.max(0) as usize).saturating_sub(self.items.len()))
    }

    fn trim_to_size(&mut self) {
        self.items.shrink_to_fit();
        self.changed();
    }

    /** What a loop over the list remembers. */
    #[inline]
    fn changes(&self) -> i32 {
        self.changes
    }

    /** Iterator.next of a loop: the element, or Java's exception when the loop's body changed the list. */
    #[inline]
    fn step(&self, index: i32, changes: i32) -> Result<T, JavaFault> {
        if self.changes != changes {
            return Err(__rjc_thrown(RJC_CONCURRENT, None));
        }
        self.items.get(index as usize).cloned().ok_or_else(|| __rjc_thrown(RJC_NO_ELEMENT, None))
    }

    fn iterator(&mut self) -> RjcCursor<'_, T> {
        RjcCursor { list: self, next: 0, last: -1 }
    }

    fn iterator_at(&mut self, index: i32) -> Result<RjcCursor<'_, T>, JavaFault> {
        let size = self.size();
        if index < 0 || index > size {
            return Err(if self.fixed {
                __rjc_thrown(RJC_BAD_INDEX, Some(&[&"Index: ", &index, &" Size: ", &size]))
            } else {
                __rjc_list_place(index, size)
            });
        }
        Ok(RjcCursor { list: self, next: index, last: -1 })
    }

    // The static methods of java.util.Collections. Those that write use List.set, which counts no change.

    fn reverse(&mut self) -> Result<(), JavaFault> {
        if self.items.len() > 1 {
            self.writable()?;
        }
        self.items.reverse();
        Ok(())
    }

    fn swap(&mut self, one: i32, two: i32) -> Result<(), JavaFault> {
        let first = self.at(one)?;
        self.writable()?;
        let second = self.at(two)?;
        self.items.swap(first, second);
        Ok(())
    }

    fn fill(&mut self, item: T) -> Result<(), JavaFault> {
        if !self.items.is_empty() {
            self.writable()?;
        }
        self.items.fill(item);
        Ok(())
    }

    fn rotate(&mut self, distance: i32) -> Result<(), JavaFault> {
        let size = self.size();
        if size == 0 || distance.rem_euclid(size) == 0 {
            return Ok(());
        }
        self.writable()?;
        self.items.rotate_right(distance.rem_euclid(size) as usize);
        Ok(())
    }

    fn replace(&mut self, old: T, new: T) -> Result<bool, JavaFault> {
        if self.holds(&old) {
            self.writable()?;
        }
        let mut found = false;
        for item in self.items.iter_mut().filter(|item| item.same(&old)) {
            *item = new.clone();
            found = true;
        }
        Ok(found)
    }

    fn frequency(&self, item: T) -> i32 {
        self.items.iter().filter(|one| one.same(&item)).count() as i32
    }

    fn disjoint(&self, other: &Self) -> bool {
        !self.items.iter().any(|item| other.holds(item))
    }

    /** The first of the greatest elements, as Collections.max finds it; min asks with the order turned. */
    fn most_with(&self, mut compare: impl FnMut(T, T) -> i32) -> Result<T, JavaFault> {
        let mut most = self.first()?;
        __rjc_guard(|| {
            for item in &self.items[1..] {
                if compare(item.clone(), most.clone()) > 0 {
                    most = item.clone();
                }
            }
            Ok(most)
        })
    }

    fn least_with(&self, mut compare: impl FnMut(T, T) -> i32) -> Result<T, JavaFault> {
        let mut least = self.first()?;
        __rjc_guard(|| {
            for item in &self.items[1..] {
                if compare(item.clone(), least.clone()) < 0 {
                    least = item.clone();
                }
            }
            Ok(least)
        })
    }

    /** Java's own halving, so that of several equal elements the same one is found. */
    fn search_with(&self, item: T, mut compare: impl FnMut(T, T) -> i32) -> Result<i32, JavaFault> {
        __rjc_guard(|| {
            let (mut low, mut high) = (0_i32, self.size() - 1);
            while low <= high {
                let middle = ((low as u32 + high as u32) >> 1) as i32;
                let Some(found) = self.items.get(middle as usize) else { break };
                match compare(found.clone(), item.clone()) {
                    order if order < 0 => low = middle + 1,
                    order if order > 0 => high = middle - 1,
                    _ => return Ok(middle),
                }
            }
            Ok(-(low + 1))
        })
    }
}

#[allow(dead_code)]
impl<T: RjcElement> RjcList<T> {
    fn sort(&mut self) -> Result<(), JavaFault> {
        self.writable()?;
        self.items.sort_by(T::natural);
        self.changed();
        Ok(())
    }

    fn most(&self) -> Result<T, JavaFault> {
        self.most_with(|one, two| one.natural(&two) as i32)
    }

    fn least(&self) -> Result<T, JavaFault> {
        self.least_with(|one, two| one.natural(&two) as i32)
    }

    fn search(&self, item: T) -> Result<i32, JavaFault> {
        self.search_with(item, |one, two| one.natural(&two) as i32)
    }
}

/** Iterator and ListIterator. It borrows the list, so that nothing else can change the list while it is used. */
#[allow(dead_code)]
struct RjcCursor<'a, T> {
    list: &'a mut RjcList<T>,
    next: i32,
    last: i32,
}

#[allow(dead_code)]
impl<T: RjcElement> RjcCursor<'_, T> {
    #[inline]
    fn has_next(&self) -> bool {
        self.next != self.list.size()
    }

    #[inline]
    fn next(&mut self) -> Result<T, JavaFault> {
        let Some(item) = self.list.items.get(self.next as usize) else { return Err(__rjc_thrown(RJC_NO_ELEMENT, None)) };
        self.last = self.next;
        self.next += 1;
        Ok(item.clone())
    }

    fn has_previous(&self) -> bool {
        self.next != 0
    }

    fn previous(&mut self) -> Result<T, JavaFault> {
        let Some(item) = self.list.items.get(self.next.wrapping_sub(1) as usize) else { return Err(__rjc_thrown(RJC_NO_ELEMENT, None)) };
        self.next -= 1;
        self.last = self.next;
        Ok(item.clone())
    }

    fn next_index(&self) -> i32 {
        self.next
    }

    fn previous_index(&self) -> i32 {
        self.next - 1
    }

    /** The element that next or previous gave, for a change of it. */
    fn given(&self) -> Result<i32, JavaFault> {
        self.list.writable()?;
        if self.last < 0 {
            Err(__rjc_thrown(RJC_ILLEGAL_STATE, None))
        } else {
            Ok(self.last)
        }
    }

    fn remove(&mut self) -> Result<(), JavaFault> {
        let last = self.given()?;
        self.list.remove_at(last)?;
        self.next = last;
        self.last = -1;
        Ok(())
    }

    fn set(&mut self, item: T) -> Result<(), JavaFault> {
        let last = self.given()?;
        self.list.set(last, item).map(|_| ())
    }

    fn add(&mut self, item: T) -> Result<(), JavaFault> {
        self.list.insert(self.next, item)?;
        self.next += 1;
        self.last = -1;
        Ok(())
    }

    fn rest(&mut self, mut work: impl FnMut(T)) -> Result<(), JavaFault> {
        __rjc_guard(|| {
            while self.has_next() {
                work(self.next()?);
            }
            Ok(())
        })
    }
}
