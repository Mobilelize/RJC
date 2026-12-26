//! Functions that Java calls: RJC makes the class `Physics` of this file.

/// The kinetic energy of bodies of one mass.
pub fn kinetic_energy(mass: f64, speeds: &[f64]) -> f64 {
    speeds.iter().map(|speed| square(*speed) * 0.5 * mass).sum()
}

pub fn scale(values: &mut [f32], by: f32) {
    for value in values {
        *value *= by;
    }
}

pub fn steps(count: usize, size: f64) -> Vec<f64> {
    (0..count).map(|step| step as f64 * size).collect()
}

/// The name before a colon, or all of it.
pub fn name(line: &str) -> &str {
    line.split_once(':').map_or(line, |(name, _)| name.trim())
}

pub fn greeting(name: String, loud: bool) -> String {
    if loud { format!("HELLO, {}!", name.to_uppercase()) } else { format!("Hello, {name}.") }
}

pub fn at(values: Vec<i32>, place: usize) -> i32 {
    values[place]
}

pub fn half(value: i32) -> i32 {
    assert!(value % 2 == 0, "{value} is odd");
    value / 2
}

pub fn letters(text: &str) -> usize {
    text.chars().filter(|&letter| letter != '"' && letter != '\'').count()
}

/// An Err is a RustException in Java.
pub fn parse(text: &str) -> Result<i32, std::num::ParseIntError> {
    text.trim().parse()
}

pub fn root(value: f64) -> Result<Option<f64>, String> {
    match value {
        value if value.is_nan() => Err(format!("{value} has no root \u{1f331}")),
        value if value < 0.0 => Ok(None),
        value => Ok(Some(value.sqrt())),
    }
}

pub fn find(text: &str, piece: &str) -> Option<usize> {
    text.find(piece)
}

pub fn after(text: &str, sign: &str) -> Option<String> {
    text.split_once(sign).map(|(_, rest)| rest.to_string())
}

pub fn check(value: i64) -> Result<(), Box<dyn std::error::Error>> {
    if value < 0 { Err("negative".into()) } else { Ok(()) }
}

/// Not for Java: `pub(crate)` and private functions stay in Rust.
pub(crate) fn square<T: std::ops::Mul<Output = T> + Copy>(value: T) -> T {
    value * value
}
