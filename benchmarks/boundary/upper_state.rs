//! Native side of UpperStateProbe: one sum, with and without clearing the upper halves of the
//! vector registers on entry.

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx")]
unsafe fn clear_upper() {
    core::arch::x86_64::_mm256_zeroupper()
}

#[inline(never)]
fn total(values: &[i32]) -> i64 {
    values.iter().fold(0i64, |total, value| total.wrapping_add(*value as i64))
}

/// The caller guarantees `data` is valid for `len` elements.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn sum(data: *const i32, len: i64) -> i64 {
    total(unsafe { std::slice::from_raw_parts(data, len as usize) })
}

/// The same sum after `vzeroupper`, when the processor has AVX.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn sum_cleared(data: *const i32, len: i64) -> i64 {
    #[cfg(target_arch = "x86_64")]
    if std::is_x86_feature_detected!("avx") {
        unsafe { clear_upper() }
    }
    total(unsafe { std::slice::from_raw_parts(data, len as usize) })
}
