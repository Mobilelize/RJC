//! Clears the upper halves of the vector registers on entry from the JVM (RustRegionSource.CLEAR_UPPER).

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx")]
#[allow(dead_code)]
unsafe fn __rjc_vzeroupper() {
    core::arch::x86_64::_mm256_zeroupper()
}

/**
 * Clears the upper halves of the vector registers when the processor has them. A
 * JIT-compiled caller can leave them in use, and code built for the baseline
 * processor then runs several times slower (measured, docs/BENCHMARK-RESULTS.md).
 */
#[allow(dead_code)]
#[inline]
fn __rjc_clear_upper() {
    #[cfg(target_arch = "x86_64")]
    if std::is_x86_feature_detected!("avx") {
        unsafe { __rjc_vzeroupper() }
    }
}
