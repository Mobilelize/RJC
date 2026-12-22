//! Arrays of mutable references (get_disjoint_mut), with Java's check of an index (RustRegionSource.ARRAYS).

/** One reference of the array, reborrowed. */
#[allow(dead_code)]
#[inline]
fn __rjc_array_place<'a, T: ?Sized, const N: usize>(values: &'a mut [&mut T; N], index: i32) -> Result<&'a mut T, JavaFault> {
    values.get_mut(index as usize).map(|value| &mut **value).ok_or(JavaFault::IndexOutOfBounds(index, N as i32))
}
/** One Option of a reference, reborrowed. */
#[allow(dead_code)]
#[inline]
fn __rjc_array_value<'a, T, const N: usize>(values: &'a mut [Option<&mut T>; N], index: i32) -> Result<Option<&'a mut T>, JavaFault> {
    values.get_mut(index as usize).map(|value| value.as_deref_mut()).ok_or(JavaFault::IndexOutOfBounds(index, N as i32))
}
#[allow(dead_code)]
#[inline]
fn __rjc_array_check<T, const N: usize>(_: &[T; N], index: i32) -> Result<(), JavaFault> {
    if (index as usize) < N {
        Ok(())
    } else {
        Err(JavaFault::IndexOutOfBounds(index, N as i32))
    }
}
#[allow(dead_code)]
#[inline]
fn __rjc_array_length<T, const N: usize>(_: &[T; N]) -> i32 {
    N as i32
}
