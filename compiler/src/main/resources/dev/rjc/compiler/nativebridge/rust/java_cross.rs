/** A value as the bytes in which it goes between Java and native code: dev.rjc.runtime.bridge.Crossing and RustBytes are the other side. */
#[allow(dead_code)]
trait RjcCross: Sized {
    fn cross_put(&self, out: &mut Vec<i8>);
    fn cross_take(input: &mut &[i8]) -> Self;
}

#[allow(dead_code)]
fn __rjc_cross_raw(out: &mut Vec<i8>, bytes: &[u8]) {
    out.extend(bytes.iter().map(|byte| *byte as i8));
}

/** The next bytes. Java wrote them for this type, so that they are there; a mistake of the compiler ends in a panic here. */
#[allow(dead_code)]
fn __rjc_cross_part<'a>(input: &mut &'a [i8], size: usize) -> &'a [i8] {
    let (part, rest) = input.split_at(size);
    *input = rest;
    part
}

#[allow(dead_code)]
fn __rjc_cross_count(input: &mut &[i8]) -> usize {
    <i32 as RjcCross>::cross_take(input) as usize
}

#[allow(dead_code)]
fn __rjc_cross_put<T: RjcCross>(mut before: Vec<i8>, value: T) -> Vec<i8> {
    value.cross_put(&mut before);
    before
}

/** Of a value that was asked for null. */
#[allow(dead_code)]
fn __rjc_cross_some<T: RjcCross>(mut before: Vec<i8>, value: Option<T>) -> Vec<i8> {
    if let Some(value) = value {
        value.cross_put(&mut before);
    }
    before
}

#[allow(dead_code)]
fn __rjc_cross_text(mut before: Vec<i8>, value: &str) -> Vec<i8> {
    (value.len() as i32).cross_put(&mut before);
    __rjc_cross_raw(&mut before, value.as_bytes());
    before
}

#[allow(dead_code)]
fn __rjc_cross_given<T: RjcCross>(bytes: &[i8]) -> T {
    let mut input = bytes;
    T::cross_take(&mut input)
}

macro_rules! rjc_cross {
    ($($number:ty),*) => {$(
        impl RjcCross for $number {
            #[inline]
            fn cross_put(&self, out: &mut Vec<i8>) {
                __rjc_cross_raw(out, &self.to_le_bytes());
            }
            #[inline]
            fn cross_take(input: &mut &[i8]) -> Self {
                let mut bytes = [0_u8; core::mem::size_of::<$number>()];
                for (to, from) in bytes.iter_mut().zip(__rjc_cross_part(input, core::mem::size_of::<$number>())) {
                    *to = *from as u8;
                }
                <$number>::from_le_bytes(bytes)
            }
        }
    )*};
}
rjc_cross!(i8, i16, u16, i32, i64, f32, f64);

impl RjcCross for bool {
    fn cross_put(&self, out: &mut Vec<i8>) {
        out.push(*self as i8);
    }
    fn cross_take(input: &mut &[i8]) -> Self {
        __rjc_cross_part(input, 1)[0] != 0
    }
}

impl RjcCross for String {
    fn cross_put(&self, out: &mut Vec<i8>) {
        (self.len() as i32).cross_put(out);
        __rjc_cross_raw(out, self.as_bytes());
    }
    fn cross_take(input: &mut &[i8]) -> Self {
        let size = __rjc_cross_count(input);
        String::from_utf8(__rjc_cross_part(input, size).iter().map(|byte| *byte as u8).collect()).expect("Java writes UTF-8")
    }
}

impl<T: RjcCross> RjcCross for Vec<T> {
    fn cross_put(&self, out: &mut Vec<i8>) {
        (self.len() as i32).cross_put(out);
        self.iter().for_each(|item| item.cross_put(out));
    }
    fn cross_take(input: &mut &[i8]) -> Self {
        (0..__rjc_cross_count(input)).map(|_| T::cross_take(input)).collect()
    }
}

/** An element of a String[], which may be null. */
impl<T: RjcCross> RjcCross for Option<T> {
    fn cross_put(&self, out: &mut Vec<i8>) {
        self.is_some().cross_put(out);
        if let Some(value) = self {
            value.cross_put(out);
        }
    }
    fn cross_take(input: &mut &[i8]) -> Self {
        bool::cross_take(input).then(|| T::cross_take(input))
    }
}
