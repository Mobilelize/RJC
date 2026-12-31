# Writes four Rust programs to build/countexp: thread-safe or single-thread counters, each cloned for a call or lent. Build with rustc -Copt-level=3.
T='''use std::time::Instant;
%s
struct Shape { kind: i32, size: SIZE }
#[inline(never)] fn grow(s: PASS<Shape>) { SET(&s.size, GET(&s.size) %% 50 + 1); }
#[inline(never)] fn area(s: PASS<Shape>) -> i32 { if s.kind == 0 { square(HAND!(s)) } else { bar(HAND!(s)) } }
fn square(s: PASS<Shape>) -> i32 { GET(&s.size) * GET(&s.size) }
fn bar(s: PASS<Shape>) -> i32 { GET(&s.size) * 3 }
fn objects(n: i32) -> i64 {
    let all: Vec<P<Shape>> = (0..1000).map(|i| P::new(Shape { kind: i %% 2, size: SIZE::new(i %% 50) })).collect();
    let mut sum = 0i64;
    for _ in 0..n { for i in 0..all.len() { let one = all[i].clone(); grow(GIVE!(one)); sum += area(GIVE!(one)) as i64; } }
    sum
}
struct Node { value: i32, left: Link, right: Link }
fn node(value: i32) -> P<Node> { P::new(Node { value, left: Link::new(None), right: Link::new(None) }) }
fn tree(n: i32) -> i64 {
    let root = node(n / 2); let mut key = 17i32;
    for _ in 0..n {
        key = key.wrapping_mul(1103515245).wrapping_add(12345) & 0x7fffffff; let value = key %% (n * 4);
        let mut at = root.clone();
        loop { let side = if value < at.value { &at.left } else { &at.right };
            if READ(side).is_none() { WRITE(side, Some(node(value))); break; }
            let next = READ(side).unwrap(); at = next; }
    }
    let mut steps = 0i64;
    for i in 0..n { let mut at = Some(root.clone()); while let Some(x) = at { steps += 1; at = if i < x.value { READ(&x.left) } else { READ(&x.right) }; } }
    steps
}
fn run(name: &str, f: impl Fn() -> i64) { let mut t: Vec<u128> = (0..60).map(|_| { let s = Instant::now(); std::hint::black_box(f()); s.elapsed().as_nanos() / 1000 }).collect(); t.sort(); println!("%s {name} {} us, result {}", t[30], f()); }
fn main() { let n = std::hint::black_box(1000); run("objects", || objects(n)); run("tree", || tree(n * 20)); }
'''
A='''use std::sync::{Arc as P, RwLock, atomic::{AtomicI32 as SIZE, Ordering::Relaxed}};
type Link = RwLock<Option<P<Node>>>; type PASS<T> = P<T>;
macro_rules! GIVE { ($e:expr) => { $e.clone() } } macro_rules! HAND { ($e:expr) => { $e.clone() } }
fn GET(c: &SIZE) -> i32 { c.load(Relaxed) } fn SET(c: &SIZE, v: i32) { c.store(v, Relaxed) }
fn READ(c: &Link) -> Option<P<Node>> { c.read().unwrap().clone() } fn WRITE(c: &Link, v: Option<P<Node>>) { *c.write().unwrap() = v }'''
R=A.replace("type PASS<T> = P<T>;","type PASS<'a, T> = &'a P<T>;").replace("{ $e.clone() } } macro","{ &$e } } macro",1).replace("HAND { ($e:expr) => { $e.clone() } }","HAND { ($e:expr) => { $e } }")
def rc(x): return x.replace("std::sync::{Arc as P, RwLock, atomic::{AtomicI32 as SIZE, Ordering::Relaxed}}","std::{rc::Rc as P, cell::{Cell, RefCell as RwLock}}").replace("type Link","type SIZE = Cell<i32>; type Link").replace("c.load(Relaxed)","c.get()").replace("c.store(v, Relaxed)","c.set(v)").replace("c.read().unwrap()","c.borrow()").replace("*c.write().unwrap() = v","*c.borrow_mut() = v")
for n,h in(("arc",A),("arc_lent",R),("rc",rc(A)),("rc_lent",rc(R))): open("build/countexp/%s.rs"%n,"w").write("#![allow(warnings)]\n"+T%(h,n))
