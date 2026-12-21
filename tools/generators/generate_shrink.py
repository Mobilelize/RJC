"""The native form of shrink_to and shrink_to_fit (rust-src 1.94.1).

Inside std a failed reallocation aborts the process, so native code shrinks by functions that report
it as a fault; the collection is then unchanged. Sources: alloc/src/raw_vec/mod.rs shrink_unchecked
800-834, alloc/src/vec/mod.rs shrink_to, alloc/src/collections/vec_deque/mod.rs shrink_to 1204-1303
and From<VecDeque> for Vec 3756, hashbrown 0.16.1 src/raw/mod.rs shrink_to 889-949. The test
NativeExecutionTest#shrinkingMatchesStdAndSurvivesAFailedAllocation compares them with std.
"""

import generate_families as families

VEC = '''/// Vec::shrink_to whose failed reallocation is a fault: std aborts the process there.
/// It reallocates in place as std does (raw_vec shrink_unchecked), so it needs no second buffer.
#[allow(dead_code)]
fn __rjc_shrink_vec<T: Copy>(vector: &mut Vec<T>, least: usize) -> Result<(), JavaFault> {
    let (capacity, target) = (vector.capacity(), least.max(vector.len()));
    if std::mem::size_of::<T>() == 0 || capacity <= target {
        return Ok(());
    }
    if target == 0 {
        *vector = Vec::new();
        return Ok(());
    }
    let layout = std::alloc::Layout::array::<T>(capacity).map_err(|_| JavaFault::Panic)?;
    let bytes = target * std::mem::size_of::<T>();
    let mut held = std::mem::ManuallyDrop::new(std::mem::take(vector));
    let (old, length) = (held.as_mut_ptr(), held.len());
    // Safety: a Vec's buffer comes from the global allocator with the layout of its capacity, which is
    // not zero here, and `held` never frees it. `bytes` is not zero and below the old size. When
    // realloc fails the old buffer is still valid and goes back; otherwise the new one holds the first
    // `target` elements, of which `length` (at most `target`) are initialized.
    unsafe {
        let new = std::alloc::realloc(old.cast(), layout, bytes).cast::<T>();
        if new.is_null() {
            *vector = Vec::from_raw_parts(old, length, capacity);
            return Err(JavaFault::OutOfMemory(bytes as i64));
        }
        *vector = Vec::from_raw_parts(new, length, target);
    }
    Ok(())
}
'''
# What push_back and push_front of a deque call where it is full. The refusal unwinds (__rjc_refuse, RustRegionSource.java).
GROW_DEQUE = """/// Room for one more element of a full deque, or no return.
#[allow(dead_code)]
#[cold]
#[inline(never)]
fn __rjc_grow_deque<T>(deque: &mut std::collections::VecDeque<T>) {
    if let Err(fault) = __rjc_reserved::<T>(deque.len(), 1, deque.try_reserve(1)) {
        __rjc_refuse(fault)
    }
}
"""
DEQUE = '''/// VecDeque::shrink_to on the deque's buffer as a Vec (neither conversion reallocates), with the
/// elements where std puts them (vec_deque/mod.rs shrink_to): as_slices shows the place they wrap.
#[allow(dead_code)]
fn __rjc_shrink_deque<T: Copy>(deque: &mut std::collections::VecDeque<T>, least: usize) -> Result<(), JavaFault> {
    let (capacity, length) = (deque.capacity(), deque.len());
    let target = least.max(length);
    if std::mem::size_of::<T>() == 0 || capacity <= target {
        return Ok(());
    }
    let (front, wrapped) = (deque.as_slices().0.as_ptr() as usize, !deque.as_slices().1.is_empty());
    let mut buffer = Vec::from(std::mem::take(deque));
    let old = (front - buffer.as_ptr() as usize) / std::mem::size_of::<T>();
    let head = if length == 0 {
        0
    } else if wrapped {
        target - (capacity - old)
    } else if old >= target {
        0
    } else {
        old
    };
    let shrunk = __rjc_shrink_vec(&mut buffer, target);
    if shrunk.is_err() || head == 0 {
        *deque = buffer.into();
        return shrunk;
    }
    // A full deque turns without moving an element, so the buffer is laid out first, turned to its
    // head and then cut to the length. The filling stays inside the capacity.
    let filling = buffer[0];
    buffer.resize(target, filling);
    buffer.rotate_right(head);
    let mut turned = std::collections::VecDeque::from(buffer);
    turned.rotate_left(head);
    turned.truncate(length);
    *deque = turned;
    Ok(())
}
'''

# A heap's buffer is taken out and put back: building a heap of elements already in heap order moves none.
_HEAP = ("let least = {least};\n    if a0.capacity() <= least.max(a0.len()) {{\n        return Ok(());\n    }}\n"
         "    let mut buffer = std::mem::take(a0).into_vec();\n    let shrunk = __rjc_shrink_vec(&mut buffer, least);\n"
         "    *a0 = buffer.into();\n    shrunk")
_STRING = "// Safety: the bytes are moved, not changed, so they stay UTF-8.\n    __rjc_shrink_vec(unsafe {{ a0.as_mut_vec() }}, {least})"
# A new table of the size std takes, filled in the order std fills it. std compares the number of
# buckets, which is not public: the capacity tells it unless removed elements still take places. A
# capacity of 3 or 7 * 2^n is a whole table's, so a target above its half has no smaller table; any
# other capacity has such places, and the new table, at most as large, frees them.
_TABLE = ("let (capacity, target) = (a0.capacity(), ({least}).max(a0.len()));\n"
          "    let whole = capacity % 7 == 0 && (capacity / 7).is_power_of_two();\n"
          "    if target >= capacity || target > 0 && (capacity == 3 || whole && target > capacity / 2) {{\n        return Ok(());\n    }}\n"
          "    let mut smaller = std::collections::{table}::with_hasher(a0.hasher().clone());\n"
          "    __rjc_reserved::<{entry}>(0, target, smaller.try_reserve(target))?;\n"
          "    smaller.extend(a0.drain());\n    *a0 = smaller;\n    Ok(())")


def bodies(form, **names):
    """The wrapper bodies of shrink_to (its argument is a1) and shrink_to_fit."""
    return {"shrink_to": form.format(least="a1 as usize", **names), "shrink_to_fit": form.format(least="0", **names)}


VEC_BODIES = bodies("__rjc_shrink_vec(a0, {least})")
DEQUE_BODIES = bodies("__rjc_shrink_deque(a0, {least})")
HEAP_BODIES = bodies(_HEAP)
STRING_BODIES = bodies(_STRING)
SET_BODIES = bodies(_TABLE, table="HashSet", entry="{T}")
MAP_BODIES = bodies(_TABLE, table="HashMap", entry="({T}, V)")


def rows():
    """After the wrappers: the compiler adds a table entry when the code before it names it."""
    return [families.Row("dev.rjc.rust.VecDequeI32", "<shrink>", -2, False, True, "__rjc_shrink_deque", DEQUE),
            families.Row("dev.rjc.rust.VecI32", "<shrink>", -2, False, True, "__rjc_shrink_vec", VEC),
            families.Row("dev.rjc.rust.VecDequeI32", "<grow>", -2, False, True, "__rjc_grow_deque", GROW_DEQUE)]
