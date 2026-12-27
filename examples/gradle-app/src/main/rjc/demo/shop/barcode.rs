//! Java calls the public functions as Barcode.name(...).
mod digits;

/// The check digit of an EAN-13 code from its first twelve digits.
pub fn check_digit(code: &str) -> i32 {
    let sum: u32 = digits::of(code).enumerate().map(|(at, digit)| if at % 2 == 0 { digit } else { digit * 3 }).sum();
    ((10 - sum % 10) % 10) as i32
}
