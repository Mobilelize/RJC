//! The work of TextKernels.java written in Rust: kernel, letters, ns per letter, result.
use std::hint::black_box;
use std::time::{Duration, Instant};

const WORDS: [&str; 10] = ["the", "quick", "brown", "fox", "jumps", "over", "a", "lazy", "dog", "again"];

fn prose(count: usize) -> String {
    let (mut text, mut next) = (String::new(), 1i32);
    while text.len() < count {
        next = next.wrapping_mul(1103515245).wrapping_add(12345);
        text.push_str(WORDS[(next as u32 >> 16) as usize % 10]);
        text.push(' ');
    }
    text.truncate(count);
    text
}

fn digits(count: usize) -> String {
    let (mut text, mut next) = (String::new(), 1i32);
    while text.len() < count {
        next = next.wrapping_mul(1103515245).wrapping_add(12345);
        text.push_str(&format!("{},", (next as u32 >> 8) % 100_000));
    }
    text + "7"
}

fn sum(text: String) -> i64 {
    text.len() as i64 * 31 + text.as_bytes()[text.len() / 2] as i64
}

fn built(count: usize) -> String {
    let mut text = String::new();
    for index in 0..count / 8 {
        text.push_str("item ");
        text.push((b'a' + (index % 26) as u8) as char);
        text.push_str(", ");
    }
    text
}

fn formatted(count: usize) -> i64 {
    (0..count as i32 / 24).map(|index| format!("row {:>6}: {:.2} [{}]", index, index as f64 * 0.37, index % 7).len() as i64).sum()
}

type Kernel = fn(&str, &str, usize) -> i64;
const KERNELS: [(&str, Kernel); 9] = [
    ("handed", |text, _, _| text.len() as i64),
    ("letters", |text, _, _| text.chars().count() as i64),
    ("find", |text, _, _| text.find(black_box("cat again")).map_or(-1, |at| at as i64)),
    ("words", |text, _, _| text.split_whitespace().count() as i64),
    ("numbers", |_, digits, _| digits.split(',').map(|part| part.parse::<i32>().unwrap_or(-1) as i64).sum()),
    ("upper", |text, _, _| sum(text.to_uppercase())),
    ("replace", |text, _, _| sum(text.replace(black_box("fox"), black_box("wolf")))),
    ("built", |_, _, count| sum(built(count))),
    ("format", |_, _, count| formatted(count)),
];

fn main() {
    let only = std::env::args().nth(1).unwrap_or_default();
    for count in [30, 1_000, 100_000] {
        let (text, numbers) = (prose(count), digits(count));
        for (name, kernel) in KERNELS.iter().filter(|(name, _)| name.contains(&only)) {
            let (calls, mut result) = ((200_000 / count).max(1), 0);
            let warm = Instant::now();
            while warm.elapsed() < Duration::from_millis(50) { result = black_box(kernel(black_box(&text), black_box(&numbers), black_box(count))); }
            let (mut rounds, from) = (Vec::new(), Instant::now());
            while rounds.len() < 5 || from.elapsed() < Duration::from_millis(100) {
                let start = Instant::now();
                for _ in 0..calls { result = black_box(kernel(black_box(&text), black_box(&numbers), black_box(count))); }
                rounds.push(start.elapsed().as_nanos() as f64 / (calls * count) as f64);
            }
            rounds.sort_by(f64::total_cmp);
            println!("{name} {count} {:.3} {result}", rounds[rounds.len() / 2]);
        }
    }
}
