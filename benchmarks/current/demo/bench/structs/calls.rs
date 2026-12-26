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
