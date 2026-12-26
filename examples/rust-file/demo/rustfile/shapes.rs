//! Structs, unsigned numbers and `char` between Java and Rust: RJC makes the class `Shapes` and a record for each struct.

#[repr(C)]
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Point {
    pub x: f32,
    pub y: f32,
}

/// A struct in a struct. Without `#[repr(C)]` Rust orders the fields as it likes; Java does not notice.
#[derive(Debug)]
pub struct Shape {
    pub visible: bool,
    pub centre: Point,
    pub mark: char,
    pub area_covered: f64,
    pub color: u32,
    pub parts: usize,
}

pub fn shape(mark: char, centre: Point, color: u32) -> Shape {
    Shape { visible: color > 0x7fff_ffff, centre, mark, area_covered: 0.5, color, parts: 3 }
}

pub fn describe(shape: &Shape) -> String {
    format!("{shape:?}")
}

/// Rust reads the memory that Java filled: nothing is copied.
pub fn centre(points: &[Point]) -> Option<Point> {
    let count = points.len() as f32;
    let sum = points.iter().fold((0.0, 0.0), |sum, point| (sum.0 + point.x, sum.1 + point.y));
    (count > 0.0).then(|| Point { x: sum.0 / count, y: sum.1 / count })
}

/// Changes Java's elements in place.
pub fn shift(points: &mut [Point], by: Point) {
    for point in points {
        point.x += by.x;
        point.y += by.y;
        assert!(point.x < 1000.0, "out of the world");
    }
}

pub fn corners(size: f32) -> Vec<Point> {
    vec![Point { x: 0.0, y: 0.0 }, Point { x: size, y: 0.0 }, Point { x: 0.0, y: size }]
}

pub fn covered(shapes: &[Shape]) -> f64 {
    shapes.iter().filter(|shape| shape.visible).map(|shape| shape.area_covered).sum()
}

pub fn marks(shapes: Vec<Shape>) -> Result<String, String> {
    if shapes.is_empty() { Err("no shapes".to_string()) } else { Ok(shapes.into_iter().map(|shape| shape.mark).collect()) }
}

pub fn largest(bytes: &[u8]) -> Option<u8> {
    bytes.iter().copied().max()
}

pub fn invert(bytes: &mut [u8]) {
    for byte in bytes {
        *byte = !*byte;
    }
}

pub fn halves(values: Vec<u32>) -> Vec<u32> {
    values.into_iter().map(|value| value / 2).collect()
}

pub fn half(value: u64) -> u64 {
    value / 2
}

pub fn next(letter: char) -> Option<char> {
    char::from_u32(letter as u32 + 1)
}

pub fn port(text: &str) -> Result<u16, std::num::ParseIntError> {
    text.parse()
}

pub fn less(value: isize) -> isize {
    value - 1
}
