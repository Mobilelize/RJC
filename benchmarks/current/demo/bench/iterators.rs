//! The chains of IteratorKernels.java written in Rust: kernel, count, ns per number, result.
use std::hint::black_box;
use std::time::{Duration, Instant};

type Kernel = fn(&[i32], &[i32]) -> i64;

const KERNELS: [(&str, Kernel); 11] = [
    ("squares", |a, _| a.iter().map(|&v| v as i64 * v as i64).sum()),
    ("count", |a, _| a.iter().filter(|&&v| v & 3 == 0).count() as i64),
    ("evens", |a, _| a.iter().filter(|&&v| v & 1 == 0).map(|&v| v as i64 * 3).sum()),
    ("dot", |a, b| a.iter().zip(b).map(|(&x, &y)| x as i64 * y as i64).sum()),
    ("max", |a, _| a.iter().copied().max().unwrap_or(-1) as i64),
    ("position", |a, b| { let wanted = -(b.len().min(1) as i32); a.iter().position(|&v| v == wanted).map_or(-1, |at| at as i64) }),
    ("chained", |a, _| a.iter().chain(a.iter().skip(10)).map(|&v| (v ^ 5) as i64).sum()),
    ("nested", |a, _| (0..a.len() as i32 / 8).flat_map(|group| (0..8).map(move |place| group ^ place)).fold(7i64, |t, v| t.wrapping_mul(31).wrapping_add(v as i64))),
    ("collected", |a, _| { let made: Vec<i32> = black_box(a.iter().map(|&v| v.wrapping_mul(3).wrapping_add(1)).collect()); made[made.len() - 1] as i64 + made.len() as i64 }),
    ("windows", |a, _| a.windows(2).map(|two| (two[1].wrapping_sub(two[0]) as i64).abs()).sum()),
    ("chunks", |a, _| a.chunks(16).map(|part| part.iter().map(|&v| v as i64).sum::<i64>()).max().unwrap_or(-1)),
];

fn numbers(count: usize, seed: i32) -> Vec<i32> {
    let mut next = seed;
    (0..count).map(|_| { next = next.wrapping_mul(1103515245).wrapping_add(12345); ((next as u32) >> 12) as i32 }).collect()
}

fn time(name: &str, a: &[i32], b: &[i32], work: Kernel) {
    let (count, mut result) = (a.len(), 0);
    let calls = (1_000_000 / count).max(1);
    let warm = Instant::now();
    while warm.elapsed() < Duration::from_millis(100) { result = black_box(work(black_box(a), black_box(b))); }
    let mut rounds = Vec::new();
    let from = Instant::now();
    while rounds.len() < 5 || from.elapsed() < Duration::from_millis(100) {
        let start = Instant::now();
        for _ in 0..calls { result = black_box(work(black_box(a), black_box(b))); }
        rounds.push(start.elapsed().as_nanos() as f64 / (calls * count) as f64);
    }
    rounds.sort_by(f64::total_cmp);
    println!("{name} {count} {:.3} {result}", rounds[rounds.len() / 2]);
}

fn main() {
    let only = std::env::args().nth(1).unwrap_or_default();
    for count in [100, 10_000, 1_000_000] {
        let (a, b) = (numbers(count, 1), numbers(count, 2));
        for (name, kernel) in KERNELS.iter().copied().filter(|(name, _)| name.contains(&only)) { time(name, &a, &b, kernel); }
    }
}
