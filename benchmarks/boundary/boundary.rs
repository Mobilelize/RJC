//! Native side of BoundaryBench: the smallest functions that show what the call itself costs.

#[unsafe(no_mangle)]
pub extern "C" fn small(a: i64, b: i64) -> i64 {
    (a ^ (b << 7)).wrapping_add(3)
}

/// Wrapping sum of `len` integers. The caller guarantees `data` is valid for `len` elements.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn sum(data: *const i32, len: i64) -> i64 {
    let values = unsafe { std::slice::from_raw_parts(data, len as usize) };
    values.iter().fold(0i64, |total, value| total.wrapping_add(*value as i64))
}
