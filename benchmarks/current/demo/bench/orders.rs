//! The program of OrdersApp.java and Orders.java written in Rust: `once <file>` or `time <file>`.
use std::collections::HashMap;
use std::fmt::Write;
use std::fs::File;
use std::io::{BufRead, BufReader};
use std::time::Instant;

const PRODUCTS: usize = 200;

fn percent() -> Vec<i32> {
    let mut special: HashMap<usize, i32> = (0..PRODUCTS).step_by(7).map(|product| (product, 85)).collect();
    special.insert(13, 120);
    (0..PRODUCTS).map(|product| *special.get(&product).unwrap_or(&100)).collect()
}

fn order(line: &str) -> Option<(i32, usize, i32, i32)> {
    let mut fields = line.split(',').map(|field| field.parse::<i32>().ok().filter(|value| *value >= 0));
    let found = (fields.next()??, fields.next()?? as usize, fields.next()??, fields.next()??);
    (fields.next().is_none() && found.1 < PRODUCTS).then_some(found)
}

fn report(path: &str) -> String {
    let percent = percent();
    let mut customers: HashMap<i32, i64> = HashMap::new();
    let mut products = vec![0i64; PRODUCTS];
    let (mut lines, mut wrong) = (0i64, 0i64);
    let mut reader = BufReader::new(File::open(path).unwrap());
    let mut line = String::new();
    while reader.read_line(&mut line).unwrap() != 0 {
        lines += 1;
        if let Some((customer, product, quantity, cents)) = order(line.trim_end()) {
            let sum = quantity as i64 * cents as i64 * percent[product] as i64 / 100;
            *customers.entry(customer).or_insert(0) += sum;
            products[product] += sum;
        } else {
            wrong += 1;
        }
        line.clear();
    }
    let mut order: Vec<i64> = customers.iter().map(|(customer, sum)| sum * 1_000_000 + (999_999 - *customer as i64)).collect();
    order.sort_unstable();
    let mut text = String::new();
    writeln!(text, "{lines} lines, {wrong} wrong, {} customers", customers.len()).unwrap();
    for (place, held) in order.iter().rev().take(10).enumerate() {
        writeln!(text, "{:>3}. customer {:>6} {:>12}", place + 1, 999_999 - held % 1_000_000, held / 1_000_000).unwrap();
    }
    for (product, sum) in products.iter().enumerate() {
        writeln!(text, "product {product:03} {sum:>14}").unwrap();
    }
    text
}

fn main() {
    let args: Vec<String> = std::env::args().collect();
    if args[1] == "once" {
        print!("{}", report(&args[2]));
        return;
    }
    let mut text = report(&args[2]);
    let count = text.split(' ').next().unwrap().parse::<f64>().unwrap();
    let mut rounds: Vec<f64> = (0..20).map(|_| {
        let start = Instant::now();
        text = report(&args[2]);
        start.elapsed().as_nanos() as f64 / count
    }).collect();
    rounds.sort_by(f64::total_cmp);
    let hash = text.bytes().fold(0i32, |hash, byte| hash.wrapping_mul(31).wrapping_add(byte as i32));
    println!("rust {count} {:.1} {hash}", rounds[10]);
}
