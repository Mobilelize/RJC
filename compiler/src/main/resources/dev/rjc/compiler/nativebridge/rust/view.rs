//! A Java array as a slice of the Rust type its elements carry (RustRegionSource.VIEW).

/// A Java element type J that carries the Rust type R.
///
/// # Safety
///
/// An implementation states that both types have one size and alignment and that every bit pattern is a value of both.
/// The slice of __rjc_view keeps the lifetime and the exclusivity of its source.
unsafe trait RjcCarrier<R> {}
unsafe impl RjcCarrier<u8> for i8 {}
unsafe impl RjcCarrier<u32> for i32 {}
unsafe impl RjcCarrier<u64> for i64 {}
unsafe impl RjcCarrier<usize> for i64 {}
unsafe impl RjcCarrier<isize> for i64 {}
#[allow(dead_code)]
#[inline]
fn __rjc_view<J: RjcCarrier<R>, R>(values: &[J]) -> &[R] {
    const { assert!(size_of::<J>() == size_of::<R>() && align_of::<J>() == align_of::<R>()) };
    unsafe { core::slice::from_raw_parts(values.as_ptr().cast(), values.len()) }
}
#[allow(dead_code)]
#[inline]
fn __rjc_view_mut<J: RjcCarrier<R>, R>(values: &mut [J]) -> &mut [R] {
    const { assert!(size_of::<J>() == size_of::<R>() && align_of::<J>() == align_of::<R>()) };
    unsafe { core::slice::from_raw_parts_mut(values.as_mut_ptr().cast(), values.len()) }
}
