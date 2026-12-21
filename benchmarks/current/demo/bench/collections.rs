//! The work of CollectionKernels.java written in Rust: kernel, count, ns per number, result.
use std::collections::{BTreeMap, BinaryHeap, HashMap, LinkedList, VecDeque};
use std::hint::black_box;
use std::time::{Duration, Instant};

fn step(next: &mut i32) -> i32 {
    *next = next.wrapping_mul(1103515245).wrapping_add(12345);
    ((*next as u32) >> 8) as i32
}

fn mix(sum: i64, value: i64) -> i64 {
    sum.wrapping_mul(31).wrapping_add(value)
}

fn vec(count: i32) -> i64 {
    let (mut values, mut next) = (Vec::new(), 1);
    for _ in 0..count { values.push(step(&mut next)); }
    let mut sum = 0i64;
    for index in 0..count as usize { sum += values[index] as i64; }
    sum
}

fn deque(count: i32) -> i64 {
    let (mut queue, mut next, mut sum) = (VecDeque::new(), 1, 0);
    for _ in 0..count {
        queue.push_back(step(&mut next));
        if queue.len() > 1000 { sum = mix(sum, queue.pop_front().unwrap() as i64); }
    }
    sum + queue.len() as i64
}

fn linked(count: i32) -> i64 {
    let (mut queue, mut next, mut sum) = (LinkedList::new(), 1, 0);
    for _ in 0..count {
        queue.push_back(step(&mut next));
        if queue.len() > 1000 { sum = mix(sum, queue.pop_front().unwrap() as i64); }
    }
    sum + queue.len() as i64
}

fn heap(count: i32) -> i64 {
    let (mut heap, mut next, mut sum) = (BinaryHeap::new(), 1, 0);
    for _ in 0..count { heap.push(step(&mut next)); }
    for _ in 0..count { sum = mix(sum, heap.pop().unwrap() as i64); }
    sum
}

fn hash_map(count: i32) -> i64 {
    let (mut map, mut next, mut sum) = (HashMap::new(), 1, 0);
    for index in 0..count { map.insert(step(&mut next), index as i64); }
    next = 1;
    for index in 0..count {
        let key = step(&mut next);
        sum = mix(sum, map.get(&if index & 1 == 0 { key } else { -1 - key }).copied().unwrap_or(-1));
    }
    sum + map.len() as i64
}

/// The hash of RJC's FastState (tools/generators/generate_state.py), as the only hasher of the map.
struct Fast(u64);
struct FastHasher(u64);
impl std::hash::BuildHasher for Fast { type Hasher = FastHasher; #[inline] fn build_hasher(&self) -> FastHasher { FastHasher(self.0) } }
impl std::hash::Hasher for FastHasher {
    fn finish(&self) -> u64 { self.0 }
    fn write(&mut self, _: &[u8]) { unreachable!() }
    fn write_i32(&mut self, value: i32) {
        let wide = u128::from(self.0 ^ u64::from(value as u32)) * 0x9E37_79B9_7F4A_7C15;
        self.0 = wide as u64 ^ (wide >> 64) as u64;
    }
}

fn fast_map(count: i32) -> i64 {
    let (mut map, mut next, mut sum) = (HashMap::with_hasher(Fast(std::hash::BuildHasher::hash_one(&std::hash::RandomState::new(), 0_u8))), 1, 0);
    for index in 0..count { map.insert(step(&mut next), index as i64); }
    next = 1;
    for index in 0..count {
        let key = step(&mut next);
        sum = mix(sum, map.get(&if index & 1 == 0 { key } else { -1 - key }).copied().unwrap_or(-1));
    }
    sum + map.len() as i64
}

fn tree_map(count: i32) -> i64 {
    let (mut map, mut next, mut sum) = (BTreeMap::new(), 1, 0);
    for index in 0..count { map.insert(step(&mut next), index as i64); }
    next = 1;
    for index in 0..count {
        let key = step(&mut next);
        sum = mix(sum, map.get(&if index & 1 == 0 { key } else { -1 - key }).copied().unwrap_or(-1));
    }
    sum + map.len() as i64
}

fn time(name: &str, count: i32, work: fn(i32) -> i64) {
    let calls = (200_000 / count).max(1);
    let mut result = 0;
    let warm = Instant::now();
    let mut round = 0;
    while round < 3 || warm.elapsed() < Duration::from_millis(200) {
        for _ in 0..calls { result = black_box(work(black_box(count))); }
        round += 1;
    }
    let mut rounds = Vec::new();
    let from = Instant::now();
    while rounds.len() < 5 || from.elapsed() < Duration::from_millis(400) {
        let start = Instant::now();
        for _ in 0..calls { result = black_box(work(black_box(count))); }
        rounds.push(start.elapsed().as_nanos() as f64 / (calls as f64 * count as f64));
    }
    rounds.sort_by(f64::total_cmp);
    println!("{name} {count} {:.2} {result}", rounds[rounds.len() / 2]);
}

fn main() {
    let only = std::env::args().nth(1).unwrap_or_default();
    let work: [(&str, fn(i32) -> i64); 7] = [("vec", vec), ("deque", deque), ("linked", linked), ("heap", heap), ("hashMap", hash_map), ("fastMap", fast_map), ("treeMap", tree_map)];
    for count in [100, 10_000, 1_000_000] {
        for (name, kernel) in work.iter().copied().filter(|(name, _)| name.contains(&only)) { time(name, count, kernel); }
    }
}
