// Appended to the generated shrinking functions by
// NativeExecutionTest#shrinkingMatchesStdAndSurvivesAFailedAllocation.
use std::alloc::{GlobalAlloc, Layout, System};
use std::collections::{BinaryHeap, HashMap, HashSet, VecDeque};
use std::sync::atomic::{AtomicBool, Ordering};

static REFUSE: AtomicBool = AtomicBool::new(false);

struct Refusing;

unsafe impl GlobalAlloc for Refusing {
    unsafe fn alloc(&self, layout: Layout) -> *mut u8 {
        // Off Windows a panic, which carries a refusal out of std's code, allocates 56 bytes for the unwinder (panic_unwind/src/gcc.rs,
        // Exception). Without them the process ends, as any Rust program does there.
        let unwinder = cfg!(not(windows)) && layout.size() == 56 && layout.align() == 8;
        if REFUSE.load(Ordering::Relaxed) && !unwinder { std::ptr::null_mut() } else { unsafe { System.alloc(layout) } }
    }
    unsafe fn dealloc(&self, pointer: *mut u8, layout: Layout) {
        unsafe { System.dealloc(pointer, layout) }
    }
    unsafe fn realloc(&self, pointer: *mut u8, layout: Layout, size: usize) -> *mut u8 {
        if REFUSE.load(Ordering::Relaxed) { std::ptr::null_mut() } else { unsafe { System.realloc(pointer, layout, size) } }
    }
}

#[global_allocator]
static ALLOCATOR: Refusing = Refusing;

/// Both shrinks of equal collections, then one with a refusing allocator; returns whether it was refused.
fn check<C, S: PartialEq + std::fmt::Debug>(make: impl Fn() -> C, std: impl Fn(&mut C),
        ours: impl Fn(&mut C) -> Result<(), JavaFault>, shown: impl Fn(&C) -> S, capacity: impl Fn(&C) -> usize) -> usize {
    let (mut left, mut right, mut kept) = (make(), make(), make());
    std(&mut left);
    assert!(ours(&mut right).is_ok());
    assert_eq!((capacity(&left), shown(&left)), (capacity(&right), shown(&right)));
    let (before, elements) = (capacity(&kept), shown(&kept));
    REFUSE.store(true, Ordering::Relaxed);
    let refused = ours(&mut kept);
    REFUSE.store(false, Ordering::Relaxed);
    match refused {
        Ok(()) => {
            assert_eq!(capacity(&kept), capacity(&right));
            0
        }
        Err(JavaFault::OutOfMemory(bytes)) => {
            assert!(bytes > 0);
            assert_eq!((capacity(&kept), shown(&kept)), (before, elements));
            1
        }
        Err(other) => panic!("{other:?}"),
    }
}

fn main() {
    let mut refused = [0; 6];
    for room in 0..12_usize {
        for count in 0..=room {
            for least in (0..16).chain([i64::MAX, -1]) {
                let to = least as usize;
                refused[0] += check(|| { let mut v = Vec::with_capacity(room); v.extend((0..count).map(|x| (x as u16).wrapping_mul(7919))); v },
                    |v| v.shrink_to(to), |v| __rjc_vecu16_shrink_to(v, least), |v| v.clone(), |v| v.capacity());
                refused[1] += check(|| { let mut v = BinaryHeap::with_capacity(room); v.extend((0..count).map(|x| (x * 37 % 5) as u8)); v },
                    |v| v.shrink_to(to), |v| __rjc_binaryheapu8_shrink_to(v, least), |v| v.as_slice().to_vec(), |v| v.capacity());
                refused[2] += check(|| { let mut v = String::with_capacity(room * 2); for _ in 0..count { v.push('\u{e9}'); } v },
                    |v| v.shrink_to(to), |v| __rjc_rust_string_shrink_to(v, least), |v| v.clone(), |v| v.capacity());
                for head in 0..room.max(1) {
                    let make = || {
                        let mut v = VecDeque::with_capacity(room);
                        if room > 0 { for _ in 0..head { v.push_back(0); v.pop_front(); } }
                        v.extend((0..count).map(|x| x as i32 + 1));
                        v
                    };
                    refused[3] += check(make, |v| v.shrink_to(to), |v| __rjc_vecdequei32_shrink_to(v, least),
                        |v| v.iter().copied().collect::<Vec<i32>>(), |v| v.capacity());
                    // as_slices and later pushes show that the elements are where std has them.
                    let (mut left, mut right) = (make(), make());
                    left.shrink_to(to);
                    assert!(__rjc_vecdequei32_shrink_to(&mut right, least).is_ok());
                    assert_eq!(left.as_slices(), right.as_slices());
                    for value in 0..4 {
                        left.push_back(value);
                        right.push_back(value);
                        left.pop_front();
                        right.pop_front();
                        assert_eq!((left.as_slices(), left.capacity()), (right.as_slices(), right.capacity()));
                    }
                }
            }
        }
    }
    for room in [0, 1, 3, 4, 7, 8, 14, 15, 28, 60, 200] {
        for count in [0, 1, 3, 4, 7, 8, 14, 29, 100] {
            for least in [0, 1, 3, 4, 8, 14, 15, 57, 1000, i64::MAX, -1] {
                let to = least as usize;
                refused[4] += check(|| { let mut v = HashSet::with_capacity(room); v.extend((0..count).map(|x| x as u8)); v },
                    |v| v.shrink_to(to), |v| __rjc_hashsetu8_shrink_to(v, least),
                    |v| { let mut all: Vec<u8> = v.iter().copied().collect(); all.sort(); all }, |v| v.capacity());
                refused[5] += check(|| { let mut v = HashMap::with_capacity(room); v.extend((0..count).map(|x| (x as i64 * 1000003, x as i32))); v },
                    |v| v.shrink_to(to), |v| __rjc_hashmapi64_shrink_to(v, least),
                    |v| { let mut all: Vec<(i64, i32)> = v.iter().map(|(&k, &x)| (k, x)).collect(); all.sort(); all }, |v| v.capacity());
            }
        }
    }
    assert!(refused.iter().all(|&count| count > 100), "{refused:?}");
    // Removed elements may still take places in a table, so its capacity may differ from std's there.
    for count in 1..120_i64 {
        for kept in [0, 1, count / 2, count - 1] {
            let mut map: HashMap<i64, i32> = (0..count).map(|x| (x, x as i32)).collect();
            let full = map.capacity();
            for key in kept..count { map.remove(&key); }
            assert!(__rjc_hashmapi64_shrink_to(&mut map, 0).is_ok());
            assert!(map.len() == kept as usize && map.capacity() >= map.len() && map.capacity() <= full);
            assert!((0..count).all(|key| map.get(&key).copied() == if key < kept { Some(key as i32) } else { None }));
        }
    }
    // A deque grows as std's does; a refused growth is a fault that needs no memory, and leaves the deque as it was.
    for head in 0..9 {
        for front in [false, true] {
            let (mut left, mut right) = (VecDeque::new(), VecDeque::new());
            for value in 0..head { left.push_back(value); right.push_back(value); left.pop_front(); right.pop_front(); }
            for value in 0..100 {
                if front { left.push_front(value) } else { left.push_back(value) }
                let push = if front { __rjc_vecdequei32_push_front } else { __rjc_vecdequei32_push_back };
                let (full, before) = (right.len() == right.capacity(), right.clone());
                REFUSE.store(true, Ordering::Relaxed);
                let refused = __rjc_guard(|| push(&mut right, value));
                REFUSE.store(false, Ordering::Relaxed);
                if full {
                    assert!(matches!(refused, Err(JavaFault::OutOfMemory(bytes)) if bytes == (before.len() as i64 + 1) * 4), "{refused:?}");
                    assert_eq!(before, right);
                    assert!(__rjc_guard(|| push(&mut right, value)).is_ok());
                } else {
                    assert!(refused.is_ok());
                }
                assert_eq!((left.as_slices(), left.capacity()), (right.as_slices(), right.capacity()));
            }
        }
    }
    println!("equal");
}
