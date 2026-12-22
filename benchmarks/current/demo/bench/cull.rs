// Hand-written Rust for D-2026-12-21-16: copying all sparks against copying only those in view.
// The same layout as RJC's SharedColumns<Spark> (six columns, three read) and SharedColumns<Dot>,
// and the same tests as DrawKernels.copy, copySeen and copySeenFlat. Built with RJC's flags:
//   rustc --edition=2021 -O -C overflow-checks=on [-C target-cpu=x86-64-v3] cull.rs
// Prints the median of 100 runs of each copy, in microseconds, for three views.
use std::hint::black_box;
use std::time::Instant;

const WIDTH: i32 = 1000;
const HEIGHT: i32 = 600;
const COUNT: usize = 1_000_000;

struct Sparks {
    x: Vec<f32>,
    y: Vec<f32>,
    vx: Vec<f32>,
    vy: Vec<f32>,
    life: Vec<f32>,
    color: Vec<i32>,
}

struct Dots {
    x: Vec<f32>,
    y: Vec<f32>,
    color: Vec<i32>,
}

struct Random(u64);

impl Random {
    fn next(&mut self) -> f32 {
        self.0 ^= self.0 << 13;
        self.0 ^= self.0 >> 7;
        self.0 ^= self.0 << 17;
        (self.0 >> 40) as f32 / (1u64 << 24) as f32
    }
}

fn spawn(s: &mut Sparks, i: usize, r: &mut Random) {
    s.x[i] = 10.0;
    s.y[i] = 0.1;
    s.vx[i] = r.next() * 6.0 - 3.0;
    s.vy[i] = 6.0 + r.next() * 6.0;
    s.life[i] = 0.05 + r.next() * 5.0;
    s.color[i] = 0xFF0000 | ((r.next() * 256.0) as i32) << 8 | (r.next() * 64.0) as i32;
}

/** A second of the fountain, as Frames runs before it measures; a spark that goes out is replaced in place. */
fn sparks() -> Sparks {
    let mut s = Sparks { x: vec![0.0; COUNT], y: vec![0.0; COUNT], vx: vec![0.0; COUNT], vy: vec![0.0; COUNT], life: vec![0.0; COUNT], color: vec![0; COUNT] };
    let mut r = Random(42);
    for i in 0..COUNT {
        spawn(&mut s, i, &mut r);
    }
    let time = 1.0 / 60.0;
    for _ in 0..120 {
        for i in 0..COUNT {
            s.vy[i] += -9.8 * time;
            s.x[i] += s.vx[i] * time;
            s.y[i] += s.vy[i] * time;
            s.life[i] -= time;
            if s.y[i] < 0.0 {
                s.y[i] = -s.y[i];
                s.vy[i] = -s.vy[i] * 0.6;
                s.vx[i] *= 0.8;
            }
            if s.life[i] <= 0.0 {
                spawn(&mut s, i, &mut r);
            }
        }
    }
    s
}

#[inline(never)]
fn copy_all(s: &Sparks, d: &mut Dots) {
    for (((x, y), c), ((dx, dy), dc)) in s.x.iter().zip(&s.y).zip(&s.color).zip(d.x.iter_mut().zip(d.y.iter_mut()).zip(d.color.iter_mut())) {
        *dx = *x;
        *dy = *y;
        *dc = *c;
    }
}

/** As DrawKernels.copySeen: int columns, a branch, a write at the next place with its bounds check. */
#[inline(never)]
fn copy_seen(s: &Sparks, d: &mut Dots, left: f32, bottom: f32, size: f32) -> usize {
    let scale = WIDTH as f32 / size;
    let mut found = 0;
    for i in 0..s.x.len() {
        let column = ((s.x[i] - left) * scale) as i32;
        let row = HEIGHT - 1 - ((s.y[i] - bottom) * scale) as i32;
        if column >= 0 && column < WIDTH && row >= 0 && row < HEIGHT {
            d.x[found] = s.x[i];
            d.y[found] = s.y[i];
            d.color[found] = s.color[i];
            found += 1;
        }
    }
    found
}

/** As DrawKernels.copySeenFlat: float tests, every spark written at the next place, no branch. */
#[inline(never)]
fn copy_seen_flat(s: &Sparks, d: &mut Dots, left: f32, bottom: f32, size: f32) -> usize {
    let scale = WIDTH as f32 / size;
    let mut found = 0;
    for i in 0..s.x.len() {
        let column = (s.x[i] - left) * scale;
        let row = (s.y[i] - bottom) * scale;
        d.x[found] = s.x[i];
        d.y[found] = s.y[i];
        d.color[found] = s.color[i];
        found += ((column > -1.0) & (column < WIDTH as f32) & (row > -1.0) & (row < HEIGHT as f32)) as usize;
    }
    found
}

/** What a Rust programmer would write: a filter, zipped with the places it fills; no index, no bounds check. */
#[inline(never)]
fn copy_seen_iter(s: &Sparks, d: &mut Dots, left: f32, bottom: f32, size: f32) -> usize {
    let scale = WIDTH as f32 / size;
    let seen = s.x.iter().zip(&s.y).zip(&s.color).filter(|((x, y), _)| {
        let column = (**x - left) * scale;
        let row = (**y - bottom) * scale;
        column > -1.0 && column < WIDTH as f32 && row > -1.0 && row < HEIGHT as f32
    });
    let mut found = 0;
    for (((x, y), c), ((dx, dy), dc)) in seen.zip(d.x.iter_mut().zip(d.y.iter_mut()).zip(d.color.iter_mut())) {
        *dx = *x;
        *dy = *y;
        *dc = *c;
        found += 1;
    }
    found
}

fn median(mut times: Vec<f64>) -> f64 {
    times.sort_by(|a, b| a.partial_cmp(b).unwrap());
    times[times.len() / 2]
}

fn main() {
    let s = sparks();
    let mut d = Dots { x: vec![0.0; COUNT], y: vec![0.0; COUNT], color: vec![0; COUNT] };
    for &(left, size) in &[(0.0f32, 20.0f32), (5.0, 10.0), (12.0, 5.0)] {
        let mut times = [Vec::new(), Vec::new(), Vec::new(), Vec::new()];
        let mut counts = [0usize; 3];
        for round in 0..200 {
            let t0 = Instant::now();
            copy_all(black_box(&s), black_box(&mut d));
            let t1 = Instant::now();
            counts[0] = copy_seen(black_box(&s), black_box(&mut d), left, 0.0, size);
            let t2 = Instant::now();
            counts[1] = copy_seen_flat(black_box(&s), black_box(&mut d), left, 0.0, size);
            let t3 = Instant::now();
            counts[2] = copy_seen_iter(black_box(&s), black_box(&mut d), left, 0.0, size);
            let t4 = Instant::now();
            if round >= 100 {
                for (k, (a, b)) in [(t0, t1), (t1, t2), (t2, t3), (t3, t4)].iter().enumerate() {
                    times[k].push((*b - *a).as_secs_f64() * 1e6);
                }
            }
        }
        assert!(counts[0] == counts[1] && counts[1] == counts[2], "{:?}", counts);
        let [a, b, c, e] = times;
        println!("view {} wide: copy all {:.0} us, copy seen {:.0} us, flat {:.0} us, iterator {:.0} us, {} in view",
                 size, median(a), median(b), median(c), median(e), counts[0]);
    }
}
