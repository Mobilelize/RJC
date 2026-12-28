//! Saves worlds in a small file of runs.

use std::collections::BTreeMap;

/// How often each letter stands in a drawing.
pub fn letters(drawing: &str) -> BTreeMap<String, i32> {
    let mut counts = BTreeMap::new();
    for letter in drawing.chars().filter(|c| *c != '\n') {
        *counts.entry(letter.to_string()).or_insert(0) += 1;
    }
    counts
}

/// The drawing as runs: a letter and how often it comes, such as `#12`.
pub fn pack(drawing: &str) -> String {
    let mut packed = String::new();
    let mut letters = drawing.chars().peekable();
    while let Some(letter) = letters.next() {
        let mut count = 1;
        while letters.next_if_eq(&letter).is_some() {
            count += 1;
        }
        packed.push(letter);
        packed.push_str(&count.to_string());
    }
    packed
}

/// The drawing of these runs, or what is wrong with them.
pub fn unpack(packed: &str) -> Result<String, String> {
    let mut drawing = String::new();
    let mut letters = packed.chars().peekable();
    while let Some(letter) = letters.next() {
        let mut digits = String::new();
        while let Some(digit) = letters.next_if(char::is_ascii_digit) {
            digits.push(digit);
        }
        let count: usize = digits.parse().map_err(|_| format!("no number after {letter:?}"))?;
        drawing.extend(std::iter::repeat_n(letter, count));
    }
    Ok(drawing)
}
