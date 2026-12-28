//! Java's + on Strings: the parts of a joined text, each written as Java writes it. Appended by TextJoins when a method joins texts.

/** A part of a joined text. */
#[allow(dead_code)]
trait RjcJoined {
    /** At least the bytes that the part needs, for one allocation. */
    fn most(&self) -> usize;
    fn join(&self, text: &mut String);
    /** The same at the end of the bytes of a StringBuilder; whether all of it is ASCII. */
    #[inline]
    fn put(&self, bytes: &mut Vec<u8>) -> bool {
        let mut text = String::new();
        self.join(&mut text);
        bytes.extend_from_slice(text.as_bytes());
        text.is_ascii()
    }
}

#[allow(dead_code)]
#[inline]
fn __rjc_digits(text: &mut String, negative: bool, value: u64) {
    let (digits, at) = __rjc_decimal(value);
    if negative {
        text.push('-');
    }
    text.push_str(core::str::from_utf8(&digits[at..]).unwrap_or_default());
}

/** The digits of a number, which start at the index. */
#[allow(dead_code)]
#[inline]
fn __rjc_decimal(mut value: u64) -> ([u8; 20], usize) {
    let mut digits = [0_u8; 20];
    let mut at = digits.len();
    // Two digits for one division.
    while value >= 10 {
        let two = (value % 100) as u8;
        value /= 100;
        at -= 2;
        digits[at] = b'0' + two / 10;
        digits[at + 1] = b'0' + two % 10;
    }
    if value > 0 || at == digits.len() {
        at -= 1;
        digits[at] = b'0' + value as u8;
    }
    (digits, at)
}

/** The digits written where they stay: their count is known first. */
#[allow(dead_code)]
#[inline]
fn __rjc_put_digits(bytes: &mut Vec<u8>, negative: bool, value: u64) {
    if negative {
        bytes.push(b'-');
    }
    let start = bytes.len();
    bytes.extend_from_slice(&[b'0'; 20][..value.checked_ilog10().unwrap_or(0) as usize + 1]);
    let mut places = bytes[start..].iter_mut().rev();
    let mut high = value;
    while high > u64::from(u32::MAX) {
        if let Some(place) = places.next() {
            *place = b'0' + (high % 10) as u8;
        }
        high /= 10;
    }
    let mut low = high as u32;
    for place in places {
        *place = b'0' + (low % 10) as u8;
        low /= 10;
    }
}

macro_rules! rjc_joined_integer {
    ($($number:ty: $most:literal),*) => {$(
        impl RjcJoined for $number {
            #[inline]
            fn most(&self) -> usize { $most }
            #[inline]
            fn join(&self, text: &mut String) {
                __rjc_digits(text, *self < 0, i64::from(*self).unsigned_abs());
            }
            #[inline]
            fn put(&self, bytes: &mut Vec<u8>) -> bool {
                __rjc_put_digits(bytes, *self < 0, i64::from(*self).unsigned_abs());
                true
            }
        }
    )*};
}
rjc_joined_integer!(i8: 4, i16: 6, i32: 11, i64: 20);

impl RjcJoined for bool {
    #[inline]
    fn most(&self) -> usize {
        5
    }
    #[inline]
    fn join(&self, text: &mut String) {
        text.push_str(if *self { "true" } else { "false" });
    }
}

impl RjcJoined for &str {
    #[inline]
    fn most(&self) -> usize {
        self.len()
    }
    #[inline]
    fn join(&self, text: &mut String) {
        text.push_str(self);
    }
    #[inline]
    fn put(&self, bytes: &mut Vec<u8>) -> bool {
        bytes.extend_from_slice(self.as_bytes());
        self.is_ascii()
    }
}

/** A Java char. Half of a surrogate pair is no character, which no Rust text holds. */
impl RjcJoined for u16 {
    #[inline]
    fn most(&self) -> usize {
        3
    }
    #[inline]
    fn join(&self, text: &mut String) {
        match char::from_u32(u32::from(*self)) {
            Some(character) => text.push(character),
            None => __rjc_half_character(*self),
        }
    }
}

#[cold]
#[inline(never)]
#[allow(dead_code)]
fn __rjc_half_character(unit: u16) -> ! {
    panic!("a text of native code cannot hold half of a surrogate pair: \\u{unit:04X}")
}

/** Room for the shortest digits of a number, without an allocation. */
#[allow(dead_code)]
struct RjcShort {
    bytes: [u8; 40],
    length: usize,
}

#[allow(dead_code)]
impl RjcShort {
    fn of(value: core::fmt::Arguments<'_>) -> RjcShort {
        let mut short = RjcShort { bytes: [0; 40], length: 0 };
        let _ = core::fmt::Write::write_fmt(&mut short, value);
        short
    }

    fn text(&self) -> &str {
        core::str::from_utf8(&self.bytes[..self.length]).unwrap_or_default()
    }
}

impl core::fmt::Write for RjcShort {
    fn write_str(&mut self, part: &str) -> core::fmt::Result {
        let end = self.length + part.len();
        self.bytes.get_mut(self.length..end).ok_or(core::fmt::Error)?.copy_from_slice(part.as_bytes());
        self.length = end;
        Ok(())
    }
}

/**
 * Whether a value may lie in the middle between two numbers of so many digits. A value m * 2^-e with an odd m has exactly
 * e places after the point, so the 5 that such a value ends with is its place number e.
 */
#[allow(dead_code)]
fn __rjc_halfway(value: f64, digits: usize, power: i32) -> bool {
    let bits = value.to_bits();
    let (field, fraction) = ((bits >> 52) as i32 & 0x7FF, bits & ((1 << 52) - 1));
    let whole = if field == 0 { fraction } else { fraction | 1 << 52 };
    let exponent = field.max(1) - 1075 + whole.trailing_zeros() as i32;
    exponent >= 0 || digits as i32 - power == -exponent
}

/**
 * A float or a double as Double.toString of Java 19 and later writes it: the shortest digits that give the value back, and
 * of those with one digit the nearest with two; from 0.001 to below 10^7 without an exponent. Between two that are as near,
 * Java takes the one with an even last digit and Rust's shortest form the upper one; Rust's rounding to a number of digits does as Java.
 */
macro_rules! rjc_joined_float {
    ($($number:ty: $most:literal),*) => {$(
        impl RjcJoined for $number {
            #[inline]
            fn most(&self) -> usize { $most }
            fn join(&self, text: &mut String) {
                let value = *self;
                if !value.is_finite() {
                    text.push_str(if value.is_nan() { "NaN" } else if value > 0.0 { "Infinity" } else { "-Infinity" });
                    return;
                }
                if value.is_sign_negative() {
                    text.push('-');
                }
                let value = value.abs();
                if value == 0.0 {
                    text.push_str("0.0");
                    return;
                }
                let mut shown = RjcShort::of(format_args!("{value:e}"));
                let split = |shown: &RjcShort| {
                    let (number, power) = shown.text().split_once('e').unwrap_or((shown.text(), "0"));
                    (number.len(), power.parse::<i32>().unwrap_or(0))
                };
                let (mut length, mut power) = split(&shown);
                let places = if length == 1 { 1 } else { length - 2 };
                if length == 1 || __rjc_halfway(f64::from(value), length - 1, power) {
                    let nearest = RjcShort::of(format_args!("{value:.places$e}"));
                    if nearest.text().parse::<$number>() == Ok(value) {
                        shown = nearest;
                        (length, power) = split(&shown);
                    }
                }
                let number = &shown.text()[..length];
                let (first, rest) = number.split_once('.').unwrap_or((number, ""));
                let rest = rest.trim_end_matches('0');
                let or_zero = |digits: &str, text: &mut String| text.push_str(if digits.is_empty() { "0" } else { digits });
                if (-3..0).contains(&power) {
                    text.push_str("0.");
                    for _ in 1..-power {
                        text.push('0');
                    }
                    text.push_str(first);
                    text.push_str(rest);
                } else if (0..7).contains(&power) {
                    let whole = power as usize;
                    text.push_str(first);
                    text.push_str(&rest[..whole.min(rest.len())]);
                    for _ in rest.len()..whole {
                        text.push('0');
                    }
                    text.push('.');
                    or_zero(&rest[whole.min(rest.len())..], text);
                } else {
                    text.push_str(first);
                    text.push('.');
                    or_zero(rest, text);
                    text.push('E');
                    __rjc_digits(text, power < 0, u64::from(power.unsigned_abs()));
                }
            }
        }
    )*};
}
rjc_joined_float!(f32: 15, f64: 25);
