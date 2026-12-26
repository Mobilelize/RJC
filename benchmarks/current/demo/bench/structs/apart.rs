//! The function of calls.rs in a source of its own crate: `crate::` makes it one.
pub fn number(x: f64) -> f64 { crate::one() + x }
pub(crate) fn one() -> f64 { 1.0 }
