// The handwritten reference uses a wrapping fold over the same borrowed slice.
#[inline(never)]
pub fn rjc_sum(values: &[i32]) -> i32 {
    values.iter().copied().fold(0_i32, i32::wrapping_add)
}

#[no_mangle]
pub extern "C" fn rjc_add(left: i32, right: i32) -> i32 {
    left.wrapping_add(right)
}
