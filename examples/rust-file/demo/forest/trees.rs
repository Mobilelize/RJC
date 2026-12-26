//! A module of forest.rs, in the file where Rust looks for it.
pub mod leaf;

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Kind {
    Oak,
    Pine = 7,
}

pub enum Season {
    Spring,
    Summer,
    Autumn,
    /// `DEEP_WINTER` in Java.
    DeepWinter,
}

#[derive(Debug, Clone)]
pub struct Tree {
    pub name: String,
    pub kind: Kind,
    pub heights: Vec<f64>,
    pub nickname: Option<String>,
    pub rings: usize,
    pub seeds: Vec<Tree>,
}

pub fn highest(tree: &Tree) -> f64 {
    tree.heights.iter().copied().fold(0.0, f64::max)
}
