// What the translation loses: the Rust that RJC makes from the number kernels, beside the same kernels written by
// hand, in one program with the same flags. No JVM and no boundary. RJC_KERNELS names the directory with the
// generated sources (<Class>.rs, without #[no_mangle]). Prints ns for each element, the median of the rounds.
//
// The handwritten form is what a Rust programmer would write with the same result: iterators and zip, wrapping
// arithmetic where Java wraps, a panic where Java throws.
#![allow(clippy::all, non_snake_case, unused, private_interfaces)]
use std::hint::black_box;
use std::time::Instant;

macro_rules! generated { ($($name:ident $file:literal),*) => { $(mod $name { include!(concat!(env!("RJC_KERNELS"), "/", $file, ".rs")); })* } }
generated!(k "Kernels", m "MathKernels", s "SliceKernels", h "SharedKernels", l "SameLengthKernels", y "LayoutKernels");

#[repr(C)]
#[derive(Clone, Copy, PartialEq, Debug)]
struct Particle { x: f32, y: f32, z: f32, id: i32 }

#[repr(C)]
#[derive(Clone, Copy, PartialEq, Debug)]
struct Entity { x: f32, y: f32, z: f32, vx: f32, vy: f32, vz: f32, r: f32, f: [f32; 9] }

fn a<T>(values: &[T]) -> i64 { values.as_ptr() as i64 }
fn f(value: f32) -> i64 { value.to_bits() as i64 }

// The flags are those of RJC, with overflow-checks=on. A plain release build has them off, so the handwritten forms
// count and add with wrapping_add: sum() and count() would check every addition here, which LLVM does not vectorize.

/// The value of a result; every kernel here succeeds.
fn value<T>(result: T) -> i64 {
    assert_eq!(std::mem::size_of::<T>(), 16);
    let words: [i64; 2] = unsafe { std::mem::transmute_copy(&result) };
    assert_eq!(words[1], 0, "a kernel failed");
    words[0]
}

/// Sixteen columns in one block, each 320 bytes further than its room, as SharedColumns places them, and the block on a cache line. Columns that start
/// at the same offset of a memory page make a loop over all of them up to 17 times as slow, in either form.
#[repr(C, align(64))]
#[derive(Clone, Copy, PartialEq)]
struct Line([f32; 16]);

#[derive(Clone, PartialEq)]
struct Columns { memory: Vec<Line>, room: usize, n: usize }

impl Columns {
    fn of(rows: &[Entity]) -> Self {
        let room = rows.len().next_multiple_of(128) + 80;
        let mut memory = vec![Line([0.0; 16]); room];
        for (i, e) in rows.iter().enumerate() {
            let fields: [f32; 16] = unsafe { std::mem::transmute(*e) };
            for k in 0..16 { let at = k * room + i; memory[at / 16].0[at % 16] = fields[k]; }
        }
        Columns { memory, room, n: rows.len() }
    }
    fn all(&self) -> [&[f32]; 16] { let all = unsafe { std::slice::from_raw_parts(self.memory.as_ptr().cast::<f32>(), self.room * 16) };
        std::array::from_fn(|k| &all[k * self.room..][..self.n]) }
    fn all_mut(&mut self) -> [&mut [f32]; 16] {
        let n = self.n;
        let all = unsafe { std::slice::from_raw_parts_mut(self.memory.as_mut_ptr().cast::<f32>(), self.room * 16) };
        let mut parts = all.chunks_exact_mut(self.room);
        std::array::from_fn(|_| &mut parts.next().unwrap()[..n])
    }
}

struct Bench { only: String, rounds: usize }

impl Bench {
    /// Times both forms in turn over the same memory: with a copy for each, the place of the copy made up to a factor of
    /// two for the fastest loops. One call of each on equal data must give equal data and results.
    fn case<D: Clone + PartialEq>(&self, name: &str, elements: usize, data: D, mut rjc: impl FnMut(&mut D) -> i64, mut hand: impl FnMut(&mut D) -> i64) {
        if !name.contains(&self.only) { return; }
        let (mut first, mut second) = (data.clone(), data.clone());
        let same = rjc(&mut first) == hand(&mut second) && first == second;
        let mut once = |form: usize, calls: u64| {
            let start = Instant::now();
            for _ in 0..calls { black_box(if form == 0 { rjc(black_box(&mut first)) } else { hand(black_box(&mut first)) }); }
            start.elapsed().as_nanos() as f64
        };
        let mut calls = 1;
        while once(1, calls) < 4e6 { calls *= 2; }
        let mut times = [Vec::new(), Vec::new()];
        for round in 0..self.rounds {
            for turn in 0..2 { let form = (round + turn) % 2; times[form].push(once(form, calls) / calls as f64 / elements as f64); }
        }
        for form in &mut times { form.sort_by(f64::total_cmp); }
        let [rjc, hand] = times.map(|form| form[form.len() / 2]);
        println!("{name:18} {elements:7} {rjc:9.3} {hand:9.3} {:6.2} {}", rjc / hand, if same { "same" } else { "DIFFERENT RESULTS" });
    }
}

fn next(state: &mut u32) -> u32 { *state = state.wrapping_mul(1103515245).wrapping_add(12345); *state >> 8 }

// Calls a function over sixteen columns, with more arguments after them.
macro_rules! columns { ($call:path, $c:expr $(, $more:expr)*) => {{ let c = $c.all(); let n = c[0].len() as i64;
    $call(a(&c[0]), n, a(&c[1]), n, a(&c[2]), n, a(&c[3]), n, a(&c[4]), n, a(&c[5]), n, a(&c[6]), n, a(&c[7]), n,
        a(&c[8]), n, a(&c[9]), n, a(&c[10]), n, a(&c[11]), n, a(&c[12]), n, a(&c[13]), n, a(&c[14]), n, a(&c[15]), n $(, $more)*) }} }

fn inside(x: f32, y: f32, z: f32, r: f32, low: f32, high: f32) -> bool {
    (x + r > low) & (x - r < high) & (y + r > low) & (y - r < high) & (z + r > low) & (z - r < high)
}

fn main() {
    let arguments: Vec<String> = std::env::args().collect();
    let n: usize = arguments[1].parse().unwrap();
    let bench = Bench { only: arguments.get(2).cloned().unwrap_or_default(), rounds: 15 };
    let len = n as i64;
    let mut state = 12345u32;
    let ints: Vec<i32> = (0..n).map(|_| next(&mut state) as i32).collect();
    let doubles: Vec<f64> = (0..n).map(|i| i as f64 * 0.37 % 7.0 + 0.001).collect();
    let floats: Vec<f32> = ints.iter().map(|&i| (i % 100_000) as f32 * 0.01).collect();
    let mut sorted = ints.clone();
    sorted.sort_unstable();
    let targets: Vec<i32> = (0..n).map(|_| next(&mut state) as i32).collect();
    let particles: Vec<Particle> = (0..n).map(|i| Particle { x: floats[i], y: i as f32 * 0.001, z: 1.0, id: i as i32 }).collect();

    unsafe {
        // Kernels: they make their own data.
        bench.case("mix", n, (), |_| k::__rjc_mix_scalar(len), |_| {
            (0..black_box(n) as i64).fold(0x9E3779B97F4A7C15u64 as i64, |s, i| (s ^ (s as u64 >> 29) as i64).wrapping_mul(0xBF58476D1CE4E5B9u64 as i64).wrapping_add(i))
        });
        bench.case("sumChecked", n * 100, (), |_| value(k::__rjc_sumChecked_checked_scalar(len, 100)), |_| {
            let values: Vec<i64> = (0..n as i64).map(|i| (i * 31) ^ 5).collect();
            (0..100).fold(0i64, |total, round| total.wrapping_mul(31).wrapping_add(black_box(&values).iter().sum::<i64>()).wrapping_add(round))
        });
        bench.case("sumWrapping", n * 100, (), |_| value(k::__rjc_sumWrapping_checked_scalar(len, 100)), |_| {
            let values: Vec<i64> = (0..n as i64).map(|i| (i * 31) ^ 5).collect();
            (0..100).fold(0i64, |total, round| total.wrapping_mul(31).wrapping_add(black_box(&values).iter().fold(0i64, |s, v| s.wrapping_add(*v))).wrapping_add(round))
        });
        bench.case("push+sort", n, (), |_| value(k::__rjc_sort_checked_scalar(len, 1)), |_| {
            let mut state = 12345i32;
            let mut values = Vec::new();
            for _ in 0..n { state = state.wrapping_mul(1103515245).wrapping_add(12345); values.push((state as u32 >> 8) as i32); }
            values.sort_unstable();
            values[0] as i64 + values[n - 1] as i64
        });
        bench.case("scale", n * 100, (), |_| value(k::__rjc_scale_checked_scalar(len, 100)), |_| {
            let values: Vec<f64> = (0..n).map(|i| i as f64 * 0.25).collect();
            let mut total = 0.0;
            for _ in 0..100 { total += black_box(&values).iter().map(|v| v * 1.5).sum::<f64>(); }
            total as i64
        });
        bench.case("sumSlice", n, ints.clone(), |v| value(k::__rjc_sumSlice_checked_scalar(v.as_ptr(), len)), |v| v.iter().fold(0i64, |sum, &v| sum.wrapping_add(v as i64)));

        // MathKernels: from the first array into the second.
        let pair = (doubles.clone(), vec![0.0f64; n]);
        macro_rules! math { ($name:literal, $call:path, $body:expr) => {
            bench.case($name, n, pair.clone(), |d| value($call(a(&d.0), len, a(&d.1), len)),
                |d| { let body = $body; for (out, v) in d.1.iter_mut().zip(&d.0) { *out = body(*v); } 0 }) } }
        math!("sqrtAbs", m::__rjc_sqrtAbs_checked_scalar, |v: f64| v.abs().sqrt());
        math!("minMax", m::__rjc_minMax_checked_scalar, |v: f64| v.min(0.9).max(0.1));
        math!("floor", m::__rjc_floor_checked_scalar, |v: f64| v - v.floor());
        math!("sin", m::__rjc_sin_checked_scalar, |v: f64| v.sin());
        math!("exp", m::__rjc_exp_checked_scalar, |v: f64| v.exp());
        math!("pow", m::__rjc_pow_checked_scalar, |v: f64| v.powf(1.7));

        // SliceKernels: a sort begins with a copy of the unsorted data in both forms.
        bench.case("sortInts", n, ints.clone(), |v| { v.copy_from_slice(&ints); s::__rjc_sortInts_scalar(a(v), len) }, |v| { v.copy_from_slice(&ints); v.sort_unstable(); 0 });
        bench.case("sortFloats", n, floats.clone(), |v| { v.copy_from_slice(&floats); s::__rjc_sortFloats_scalar(a(v), len) },
            |v| { v.copy_from_slice(&floats); v.sort_unstable_by(f32::total_cmp); 0 });
        bench.case("sortParticles", n, particles.clone(), |v| { v.copy_from_slice(&particles); value(s::__rjc_sortParticles_checked_scalar(a(v), len)) },
            |v| { v.copy_from_slice(&particles); v.sort_by(|a, b| a.x.total_cmp(&b.x)); 0 });
        bench.case("compareParticles", n, particles.clone(), |v| { v.copy_from_slice(&particles); value(s::__rjc_compareParticles_checked_scalar(a(v), len)) },
            |v| { v.copy_from_slice(&particles); v.sort_by(|a, b| a.x.total_cmp(&b.x)); 0 });
        bench.case("fill", n, ints.clone(), |v| s::__rjc_fill_scalar(a(v), len, 7), |v| { v.fill(7); 0 });
        bench.case("reverse", n, ints.clone(), |v| s::__rjc_reverse_scalar(a(v), len), |v| { v.reverse(); 0 });
        bench.case("contains", n, ints.clone(), |v| s::__rjc_contains_scalar(a(v), len, -1), |v| v.contains(&-1) as i64);
        bench.case("searchMany", n, (sorted.clone(), targets.clone()), |d| value(s::__rjc_searchMany_checked_scalar(a(&d.0), len, a(&d.1), len)),
            |d| d.1.iter().fold(0i64, |sum, t| sum.wrapping_mul(31).wrapping_add(match d.0.binary_search(t) { Ok(at) => at as i64, Err(at) => -(at as i64) - 1 })));

        // SharedKernels.
        bench.case("step", n, particles.clone(), |v| value(h::__rjc_step_checked_scalar(a(v), len, f(0.001))), |v| { for p in v { p.x += p.y * 0.001; } 0 });
        bench.case("heavy", n, particles.clone(), |v| value(h::__rjc_heavy_checked_scalar(a(v), len, f(0.001))), |v| {
            for p in v { for _ in 0..32 { let x = p.x + p.y * 0.001; p.y -= p.x * 0.001; p.x = x; } } 0 });
        let few = 1.max(4_000_000 / n / n).min(n).max(16.min(n));
        bench.case("neighbours", n * few, (particles.clone(), particles[..few].to_vec()), |d| value(h::__rjc_neighbours_checked_scalar(a(&d.0), len, a(&d.1), few as i64, 0)),
            |d| { for (out, p) in d.1.iter_mut().zip(&d.0) { let pull = d.0.iter().fold(0f32, |pull, o| { let away = o.x - p.x; pull + away / (1.0 + away * away) });
                *out = Particle { y: pull, ..*p }; } 0 });
        bench.case("sum", n, particles.clone(), |v| value(h::__rjc_sum_checked_scalar(a(v), len)) as u32 as i64, |v| v.iter().fold(0f32, |s, p| s + p.x).to_bits() as i64);
        bench.case("numbers", n, ints.clone(), |v| value(h::__rjc_numbers_checked_scalar(a(v), len)), |v| { for v in v { *v = v.wrapping_mul(31).wrapping_add(1); } 0 });
        bench.case("numbersSlice", n, ints.clone(), |v| value(h::__rjc_numbersSlice_checked_scalar(v.as_mut_ptr(), len)), |v| { for v in v { *v = v.wrapping_mul(31).wrapping_add(1); } 0 });
        bench.case("stepSlice", n, floats.clone(), |v| value(h::__rjc_stepSlice_checked_scalar(v.as_mut_ptr(), len, f(0.001))), |v| { for p in v.chunks_exact_mut(4) { p[0] += p[1] * 0.001; } 0 });

        // SameLengthKernels.
        let two = (ints.clone(), targets.clone(), vec![0i32; n]);
        macro_rules! dot { ($name:literal, $call:path) => { bench.case($name, n, two.clone(), |d| value($call(d.0.as_ptr(), len, d.1.as_ptr(), len)),
            |d| d.0.iter().zip(&d.1).fold(0i64, |sum, (a, b)| sum.wrapping_add(*a as i64 * *b as i64))) } }
        dot!("dot", l::__rjc_dot_checked_scalar);
        dot!("dotChecked", l::__rjc_dotChecked_checked_scalar);
        dot!("dotInt", l::__rjc_dotInt_checked_scalar);
        macro_rules! add { ($name:literal, $call:path) => { bench.case($name, n, two.clone(), |d| value($call(d.0.as_ptr(), len, d.1.as_ptr(), len, d.2.as_mut_ptr(), len)),
            |d| { for ((out, a), b) in d.2.iter_mut().zip(&d.0).zip(&d.1) { *out = a.wrapping_add(*b); } 0 }) } }
        add!("add", l::__rjc_add_checked_scalar);
        add!("addChecked", l::__rjc_addChecked_checked_scalar);

        // LayoutKernels: records of sixteen floats, and sixteen columns.
        let rows: Vec<Entity> = (0..n).map(|i| { let v = |k: usize| (i * 7 + k * 13) as f32 % 97.0;
            Entity { x: v(0), y: v(1), z: v(2), vx: v(3), vy: v(4), vz: v(5), r: v(6) * 0.1, f: std::array::from_fn(|k| v(k + 7)) } }).collect();
        let cols = Columns::of(&rows);
        let order: Vec<i32> = targets.iter().map(|t| (*t as usize % n) as i32).collect();
        let (time, low, high) = (0.001f32, 20.0f32, 60.0f32);
        bench.case("oneRows", n, rows.clone(), |v| value(y::__rjc_oneRows_checked_scalar(a(v), len, f(time))), |v| { for e in v { e.x += e.vx * time; } 0 });
        bench.case("moveRows", n, rows.clone(), |v| value(y::__rjc_moveRows_checked_scalar(a(v), len, f(time))), |v| {
            for e in v { e.x += e.vx * time; e.y += e.vy * time; e.z += e.vz * time; } 0 });
        bench.case("insideRows", n, rows.clone(), |v| value(y::__rjc_insideRows_checked_scalar(a(v), len, f(low), f(high))),
            |v| v.iter().fold(0i32, |sum, e| sum.wrapping_add(inside(e.x, e.y, e.z, e.r, low, high) as i32)) as i64);
        bench.case("fullRows", n, rows.clone(), |v| value(y::__rjc_fullRows_checked_scalar(a(v), len, f(time))), |v| {
            for e in v { for field in std::mem::transmute::<&mut Entity, &mut [f32; 16]>(e) { *field = *field * 0.999 + time; } } 0 });
        bench.case("lookupRows", n, (rows.clone(), order.clone()), |d| value(y::__rjc_lookupRows_checked_scalar(a(&d.0), len, a(&d.1), len)) as u32 as i64,
            |d| d.1.iter().fold(0f32, |sum, &at| { let e = &d.0[at as usize]; sum + e.f.iter().fold(e.x + e.y + e.z + e.vx + e.vy + e.vz + e.r, |s, f| s + f) }).to_bits() as i64);
        bench.case("oneColumns", n, cols.clone(), |c| { let c = c.all(); value(y::__rjc_oneColumns_checked_scalar(a(&c[0]), len, a(&c[3]), len, f(time))) }, |c| {
            let [x, _, _, vx, ..] = c.all_mut();
            for (x, vx) in x.iter_mut().zip(&*vx) { *x += vx * time; } 0 });
        let move_columns = |c: &mut Columns| { let [x, y, z, vx, vy, vz, ..] = c.all_mut();
            for (p, v) in [(x, vx), (y, vy), (z, vz)] { for (p, v) in p.iter_mut().zip(&*v) { *p += v * time; } } 0 };
        bench.case("moveColumns", n, cols.clone(), |c| { let c = c.all(); value(y::__rjc_moveColumns_checked_scalar(a(&c[0]), len, a(&c[1]), len, a(&c[2]), len, a(&c[3]), len, a(&c[4]), len, a(&c[5]), len, f(time))) }, move_columns);
        let inside_columns = |c: &mut Columns| { let c = c.all(); c[0].iter().zip(c[1]).zip(c[2]).zip(c[6]).fold(0i32, |sum, (((x, y), z), r)| sum.wrapping_add(inside(*x, *y, *z, *r, low, high) as i32)) as i64 };
        bench.case("insideColumns", n, cols.clone(), |c| { let c = c.all(); value(y::__rjc_insideColumns_checked_scalar(a(&c[0]), len, a(&c[1]), len, a(&c[2]), len, a(&c[6]), len, f(low), f(high))) }, inside_columns);
        let full = |c: &mut Columns| { for column in c.all_mut() { for v in column { *v = *v * 0.999 + time; } } 0 };
        bench.case("fullColumns", n, cols.clone(), |c| value(columns!(y::__rjc_fullColumns_checked_scalar, c, f(time))), full);
        // The loop that RJC gets, every column in one pass, written by hand.
        bench.case("full, one pass", n, cols.clone(), full, |c| {
            let [a, b, c, d, e, f, g, h, i, j, k, l, m, n, o, p] = c.all_mut();
            let count = [&a, &b, &c, &d, &e, &f, &g, &h, &i, &j, &k, &l, &m, &n, &o, &p].iter().map(|v| v.len()).min().unwrap();
            for at in 0..count { macro_rules! each { ($($v:ident)*) => { $($v[at] = $v[at] * 0.999 + time;)* } } each!(a b c d e f g h i j k l m n o p); } 0 });
        bench.case("oneStore", n, cols.clone(), |c| value(columns!(y::__rjc_oneStore_checked_scalar, c, f(time))), |c| {
            let [x, _, _, vx, ..] = c.all_mut();
            for (x, vx) in x.iter_mut().zip(&*vx) { *x += vx * time; } 0 });
        bench.case("moveStore", n, cols.clone(), |c| value(columns!(y::__rjc_moveStore_checked_scalar, c, f(time))), move_columns);
        bench.case("insideStore", n, cols.clone(), |c| value(columns!(y::__rjc_insideStore_checked_scalar, c, f(low), f(high))), inside_columns);
        bench.case("fullStore", n, cols.clone(), |c| value(columns!(y::__rjc_fullStore_checked_scalar, c, f(time))), full);
        let lookup = |d: &mut (Columns, Vec<i32>)| { let c = d.0.all(); d.1.iter().fold(0f32, |sum, &at| sum + c[1..].iter().fold(c[0][at as usize], |s, c| s + c[at as usize])).to_bits() as i64 };
        bench.case("lookupColumns", n, (cols.clone(), order.clone()), |d| value(columns!(y::__rjc_lookupColumns_checked_scalar, d.0, a(&d.1), len)) as u32 as i64, lookup);
        bench.case("lookupStore", n, (cols.clone(), order.clone()), |d| value(columns!(y::__rjc_lookupStore_checked_scalar, d.0, a(&d.1), len)) as u32 as i64, lookup);
    }
}
