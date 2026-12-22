//! A Java integer given as a width or precision of a format text (FormatTexts.COUNT).

trait __RjcCount {
    fn count(&self) -> i64;
}
impl __RjcCount for i8 {
    fn count(&self) -> i64 {
        i64::from(*self)
    }
}
impl __RjcCount for i16 {
    fn count(&self) -> i64 {
        i64::from(*self)
    }
}
impl __RjcCount for i32 {
    fn count(&self) -> i64 {
        i64::from(*self)
    }
}
impl __RjcCount for i64 {
    fn count(&self) -> i64 {
        *self
    }
}
impl<T: __RjcCount + ?Sized> __RjcCount for &T {
    fn count(&self) -> i64 {
        (**self).count()
    }
}
#[inline]
fn __rjc_count<T: __RjcCount>(value: &T) -> usize {
    match usize::try_from(value.count()) {
        Ok(count) if count <= u16::MAX as usize => count,
        _ => panic!("Formatting argument out of range"),
    }
}
