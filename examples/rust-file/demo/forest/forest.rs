//! A Rust source of several files. Java names only this one: `rjc run ForestApp.java forest.rs`.
mod trees;

use trees::{Kind, Season, Tree};

pub use trees::leaf::{color as leaf_color, leaves};

const NAMES: &str = include_str!("names.txt");

/// A struct with texts, a list and an enum becomes a record with them.
pub fn plant(name: &str, kind: Kind, heights: Vec<f64>) -> Tree {
    Tree { name: name.to_string(), kind, heights, nickname: None, rings: 3, seeds: Vec::new() }
}

/// Java's record goes in as `&Tree`, and a new one comes out.
pub fn grown(tree: &Tree, by: f64) -> Tree {
    let mut tree = tree.clone();
    tree.heights.push(crate::trees::highest(&tree) + by);
    tree.rings += 1;
    tree.nickname = tree.nickname.map_or_else(|| Some(format!("little {}", tree.name)), Some);
    tree
}

/// A tree of trees.
pub fn seeded(mut tree: Tree, count: usize) -> Tree {
    tree.seeds = (0..count).map(|index| plant(&format!("{} {index}", tree.name), tree.kind, vec![])).collect();
    tree
}

pub fn count(tree: &Tree) -> usize {
    1 + tree.seeds.iter().map(count).sum::<usize>()
}

pub fn tallest(trees: &[Tree]) -> Option<&Tree> {
    trees.iter().filter(|tree| !tree.heights.is_empty()).max_by(|one, other| trees::highest(one).total_cmp(&trees::highest(other)))
}

pub fn known() -> Vec<&'static str> {
    NAMES.lines().collect()
}

pub fn next(season: Season) -> Season {
    match season {
        Season::Spring => Season::Summer,
        Season::Summer => Season::Autumn,
        Season::Autumn => Season::DeepWinter,
        Season::DeepWinter => Season::Spring,
    }
}

pub fn months(season: &Season) -> &'static str {
    match season {
        Season::DeepWinter => "December to February",
        _ => "the others",
    }
}

pub fn season(name: &str) -> Result<Season, String> {
    match name {
        "spring" => Ok(Season::Spring),
        "winter" => Ok(Season::DeepWinter),
        _ => Err(format!("{name} is no season")),
    }
}

pub fn seasons() -> Vec<Season> {
    vec![Season::Summer, Season::DeepWinter]
}

pub fn joined(words: &[&str], sign: Option<&str>) -> String {
    words.join(sign.unwrap_or(" "))
}

pub fn flags(count: usize) -> Vec<bool> {
    (0..count).map(|index| index % 2 == 0).collect()
}

pub fn letters(text: &str) -> Vec<char> {
    text.chars().rev().collect()
}

pub fn rows(sizes: &[usize]) -> Vec<Vec<Option<i32>>> {
    sizes.iter().map(|&size| (0..size as i32).map(|value| (value != 1).then_some(value)).collect()).collect()
}

pub fn find<'a>(trees: &'a [Tree], name: &str) -> Result<&'a Tree, String> {
    trees.iter().find(|tree| tree.name == name).ok_or_else(|| format!("no tree {name}"))
}
