//! Calls with structs, for StructCalls.java.
#[repr(C)]
#[derive(Clone, Copy)]
pub struct Spot { pub x: f64, pub y: f64, pub z: f64 }
pub enum Side { Left, Right }
pub struct Named { pub name: String, pub at: Spot, pub weights: Vec<f64> }

pub fn number(x: f64) -> f64 { x + 1.0 }
pub fn length(at: Spot) -> f64 { at.x + at.y + at.z }
pub fn moved(at: Spot, by: f64) -> Spot { Spot { x: at.x + by, y: at.y, z: at.z } }
pub fn turned(side: Side) -> Side { match side { Side::Left => Side::Right, Side::Right => Side::Left } }
pub fn total(spots: &[Spot]) -> f64 { spots.iter().map(|spot| spot.x).sum() }
pub fn weight(one: &Named) -> f64 { one.weights.iter().sum::<f64>() + one.name.len() as f64 }
pub fn renamed(one: Named) -> Named { Named { name: one.name + "x", ..one } }
pub fn weights(all: &[Named]) -> f64 { all.iter().map(weight).sum() }

pub enum Shape { Empty, Circle(f64), Box { low: Spot, high: Spot } }
impl Spot { pub fn sum(&self) -> f64 { self.x + self.y + self.z } pub fn push(&mut self, by: f64) { self.x += by; } }
impl Shape { pub fn area(&self) -> f64 { match self { Shape::Empty => 0.0, Shape::Circle(r) => r * r, Shape::Box { low, high } => high.x - low.x } } }
pub fn grown(shape: Shape) -> Shape { match shape { Shape::Circle(r) => Shape::Circle(r + 1.0), other => other } }
pub fn areas(shapes: &[Shape]) -> f64 { shapes.iter().map(Shape::area).sum() }
pub fn bounds(x: f64) -> (f64, f64) { (x, x + 1.0) }
pub fn counts(of: &std::collections::HashMap<i32, f64>) -> f64 { of.values().sum() }
pub fn table(size: i32) -> std::collections::HashMap<i32, f64> { (0..size).map(|key| (key, 1.0)).collect() }

pub struct Counter { count: i64 }
impl Counter { pub fn new(count: i64) -> Self { Counter { count } } pub fn count(&self) -> i64 { self.count } pub fn add(&mut self, by: i64) { self.count += by; } }
