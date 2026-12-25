use std::time::*;
struct K { a: Vec<Vec<f64>>, b: Vec<Vec<f64>>, c: Vec<Vec<f64>> }
#[inline(never)] fn multiply(k: &mut K) -> f64 { let n = k.a.len();
    for i in 0..n { for j in 0..n { let mut s = 0.0; for m in 0..n { s += k.a[i][m] * k.b[m][j]; } k.c[i][j] = s; } } k.c[n-1][1] }
#[inline(never)] fn rows(k: &mut K) -> f64 { let n = k.a.len();
    for i in 0..n { let out = &mut k.c[i]; for j in 0..out.len() { out[j] = 0.0; }
        for m in 0..n { let f = k.a[i][m]; let from = &k.b[m]; for j in 0..out.len() { out[j] += f * from[j]; } } } k.c[n-1][1] }
fn time(name: &str, k: &mut K, f: fn(&mut K) -> f64) { let end = Instant::now() + Duration::from_secs(2); let mut best = f64::MAX; let mut v = 0.0;
    while Instant::now() < end { let t = Instant::now(); v = f(k); best = best.min(t.elapsed().as_secs_f64() * 1e6); } println!("{name} {best:.1} us  {v}"); }
fn main() { let n = 200; let make = |g: fn(f64, f64) -> f64| (0..n).map(|i| (0..n).map(|j| g(i as f64, j as f64)).collect()).collect::<Vec<Vec<f64>>>();
    let mut k = K { a: make(|i, j| i * 0.5 + j), b: make(|i, j| i - j * 0.25), c: make(|_, _| 0.0) };
    time("multiply", &mut k, multiply); time("rows", &mut k, rows); }
