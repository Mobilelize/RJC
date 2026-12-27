//! ```cargo
//! [dependencies]
//! regex = "1"
//! serde = { version = "1", features = ["derive"] }
//! json = { package = "serde_json", version = "1" }
//! ```
//!
//! Three crates of crates.io, used from Java: RJC lets cargo fetch and build them. notes.lock has their versions.

use regex::Regex;
use serde::{Deserialize, Serialize};

#[derive(Serialize, Deserialize)]
pub struct Note {
    pub title: String,
    pub stars: i32,
    pub tags: Vec<String>,
}

/// The words after a `#`.
pub fn tags(text: &str) -> Vec<String> {
    let tag = Regex::new(r"#(\w+)").unwrap();
    tag.captures_iter(text).map(|found| found[1].to_string()).collect()
}

pub fn to_json(note: &Note) -> String {
    json::to_string(note).unwrap()
}

pub fn from_json(text: &str) -> Result<Note, String> {
    json::from_str(text).map_err(|wrong| wrong.to_string())
}
