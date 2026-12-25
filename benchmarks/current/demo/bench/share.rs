//! The work of ShareKernels.java written in Rust: kernel, steps, ns per step, result.
use std::cell::{Cell, RefCell};
use std::hint::black_box;
use std::rc::Rc;
use std::sync::atomic::{AtomicI64, Ordering::*};
use std::sync::{Arc, Mutex, RwLock};
use std::time::{Duration, Instant};

fn step(value: i64, next: i64) -> i64 {
    value.wrapping_mul(31).wrapping_add(next)
}

const KERNELS: [(&str, fn(i64) -> i64); 12] = [
    ("cell", |count| {
        let total = Cell::new(1);
        for index in 0..count { total.set(step(total.get(), index)); }
        total.get()
    }),
    ("refcell", |count| {
        let total = RefCell::new(1);
        for index in 0..count { let mut writer = total.borrow_mut(); *writer = step(*writer, index); }
        total.into_inner()
    }),
    ("rc", |count| {
        let first = Rc::new(Cell::new(1));
        for index in 0..count { let second = first.clone(); second.set(step(second.get(), index)); }
        first.get()
    }),
    ("arc", |count| {
        let (first, mut total) = (Arc::new(7), 1);
        for _ in 0..count { let second = first.clone(); total = step(total, *second); }
        total
    }),
    ("mutex", |count| {
        let total = Mutex::new(1);
        for index in 0..count { let mut guard = total.lock().unwrap(); *guard = step(*guard, index); }
        total.into_inner().unwrap()
    }),
    ("rwlock", |count| {
        let (held, mut total) = (RwLock::new(7), 1);
        for _ in 0..count { total = step(total, *held.read().unwrap()); }
        total
    }),
    ("load", |count| {
        let (value, mut total) = (AtomicI64::new(7), 1);
        for _ in 0..count { total = step(total, value.load(Acquire)); }
        total
    }),
    ("store", |count| {
        let value = AtomicI64::new(7);
        for index in 0..count { value.store(index, Release); }
        value.load(Acquire)
    }),
    ("add", |count| {
        let (value, mut total) = (AtomicI64::new(7), 1);
        for index in 0..count { total = step(total, value.fetch_add(index, Relaxed)); }
        total
    }),
    ("xor", |count| {
        let (value, mut total) = (AtomicI64::new(7), 1);
        for index in 0..count { total = step(total, value.fetch_xor(index, AcqRel)); }
        total
    }),
    ("exchange", |count| {
        let (value, mut done) = (AtomicI64::new(0), 0);
        for index in 0..count { if value.compare_exchange(index & 2, index & 3, AcqRel, Acquire).is_ok() { done += 1; } }
        done * 10 + value.load(Acquire)
    }),
    ("update", |count| {
        let value = AtomicI64::new(1);
        for index in 0..count { value.fetch_update(AcqRel, Acquire, |held| Some(step(held, index))).unwrap(); }
        value.load(Acquire)
    }),
];

fn main() {
    let (only, count) = (std::env::args().nth(1).unwrap_or_default(), 10_000);
    for (name, kernel) in KERNELS.iter().filter(|(name, _)| name.contains(&only)) {
        let mut result = 0;
        let warm = Instant::now();
        while warm.elapsed() < Duration::from_millis(50) { result = black_box(kernel(black_box(count))); }
        let (mut rounds, from) = (Vec::new(), Instant::now());
        while rounds.len() < 5 || from.elapsed() < Duration::from_millis(200) {
            let start = Instant::now();
            result = black_box(kernel(black_box(count)));
            rounds.push(start.elapsed().as_nanos() as f64 / count as f64);
        }
        rounds.sort_by(f64::total_cmp);
        println!("{name} {count} {:.3} {result}", rounds[rounds.len() / 2]);
    }
}
