//! String.format in native code: one value as its place in the format text says. Appended by JavaTexts.

/** The flags of a place, as the compiler passes them. */
#[allow(dead_code)]
const RJC_F_LEFT: i32 = 1;
#[allow(dead_code)]
const RJC_F_PLUS: i32 = 2;
#[allow(dead_code)]
const RJC_F_SPACE: i32 = 4;
#[allow(dead_code)]
const RJC_F_ZERO: i32 = 8;
#[allow(dead_code)]
const RJC_F_GROUP: i32 = 16;
#[allow(dead_code)]
const RJC_F_BRACKET: i32 = 32;
#[allow(dead_code)]
const RJC_F_OTHER: i32 = 64;
#[allow(dead_code)]
const RJC_F_UPPER: i32 = 128;

#[allow(dead_code)]
fn __rjc_f_pad(text: String, flags: i32, width: i32) -> String {
    let missing = (width.max(0) as usize).saturating_sub(text.encode_utf16().count());
    if missing == 0 {
        return text;
    }
    let spaces = " ".repeat(missing);
    if flags & RJC_F_LEFT != 0 {
        text + &spaces
    } else {
        spaces + &text
    }
}

/** %s, %c and %b: the text, cut to the precision. */
#[allow(dead_code)]
fn __rjc_f_text(text: &str, flags: i32, width: i32, precision: i32) -> String {
    let mut made = String::from(text);
    if precision >= 0 && text.encode_utf16().count() > precision as usize {
        made = __rjc_t_units(&text.encode_utf16().take(precision as usize).collect::<Vec<_>>());
    }
    if flags & RJC_F_UPPER != 0 {
        made = made.to_uppercase();
    }
    __rjc_f_pad(made, flags, width)
}

/** The sign, the zeros and the groups of a number whose digits are known. */
#[allow(dead_code)]
fn __rjc_f_number(negative: bool, digits: &str, flags: i32, width: i32) -> String {
    let point = digits.find(['.', 'e']).unwrap_or(digits.len());
    let mut body = String::new();
    if flags & RJC_F_GROUP != 0 {
        for (index, digit) in digits[..point].chars().enumerate() {
            if index > 0 && (point - index) % 3 == 0 {
                body.push(',');
            }
            body.push(digit);
        }
        body.push_str(&digits[point..]);
    } else {
        body.push_str(digits);
    }
    let (before, after) = match negative {
        true if flags & RJC_F_BRACKET != 0 => ("(", ")"),
        true => ("-", ""),
        false if flags & RJC_F_PLUS != 0 => ("+", ""),
        false if flags & RJC_F_SPACE != 0 => (" ", ""),
        false => ("", ""),
    };
    if flags & RJC_F_ZERO != 0 {
        let missing = (width.max(0) as usize).saturating_sub(body.len() + before.len() + after.len());
        body.insert_str(0, &"0".repeat(missing));
    }
    let mut made = [before, &body, after].concat();
    if flags & RJC_F_UPPER != 0 {
        made = made.to_uppercase();
    }
    __rjc_f_pad(made, flags, width)
}

#[allow(dead_code)]
fn __rjc_f_integer(value: i64, flags: i32, width: i32) -> String {
    __rjc_f_number(value < 0, &value.unsigned_abs().to_string(), flags, width)
}

/** %x and %o of the bits of a number of this many bytes. */
#[allow(dead_code)]
fn __rjc_f_bits(value: i64, bytes: i32, radix: i32, flags: i32, width: i32) -> String {
    let bits = if bytes == 8 { value as u64 } else { value as u64 & ((1 << (bytes * 8)) - 1) };
    let mut body = if radix == 16 { format!("{bits:x}") } else { format!("{bits:o}") };
    let before = if flags & RJC_F_OTHER == 0 {
        ""
    } else if radix == 16 {
        "0x"
    } else {
        "0"
    };
    if flags & RJC_F_ZERO != 0 {
        body.insert_str(0, &"0".repeat((width.max(0) as usize).saturating_sub(body.len() + before.len())));
    }
    body.insert_str(0, before);
    if flags & RJC_F_UPPER != 0 {
        body = body.to_uppercase();
    }
    __rjc_f_pad(body, flags, width)
}

/** The shortest digits that give the number back, and the place of the point among them. */
#[allow(dead_code)]
fn __rjc_f_digits(value: f64) -> (Vec<u8>, i32) {
    let mut shown = format!("{value:e}");
    if !shown.contains('.') {
        // Java writes two digits at least, and of those the nearest: 4.9E-324.
        shown = format!("{value:.1e}");
    }
    let (number, power) = shown.split_once('e').unwrap_or((&shown, "0"));
    (number.bytes().filter(|byte| *byte != b'.').collect(), power.parse::<i32>().unwrap_or(0) + 1)
}

/** Cuts the digits to a count; a 5 rounds up, as Java does with the shortest digits. */
#[allow(dead_code)]
fn __rjc_f_round(digits: &mut Vec<u8>, point: &mut i32, count: i32) {
    if count < 0 {
        digits.clear();
        return;
    }
    let count = count as usize;
    if count >= digits.len() {
        return;
    }
    let up = digits[count] >= b'5';
    digits.truncate(count);
    if up {
        for at in (0..count).rev() {
            if digits[at] < b'9' {
                digits[at] += 1;
                return;
            }
            digits[at] = b'0';
        }
        digits.insert(0, b'1');
        *point += 1;
    }
}

#[allow(dead_code)]
fn __rjc_f_special(value: f64, flags: i32, width: i32) -> Option<String> {
    if value.is_finite() {
        return None;
    }
    let text = if value.is_nan() {
        "NaN"
    } else if value > 0.0 {
        if flags & RJC_F_PLUS != 0 {
            "+Infinity"
        } else if flags & RJC_F_SPACE != 0 {
            " Infinity"
        } else {
            "Infinity"
        }
    } else if flags & RJC_F_BRACKET != 0 {
        "(Infinity)"
    } else {
        "-Infinity"
    };
    Some(__rjc_f_text(text, flags, width, -1))
}

/** %f. */
#[allow(dead_code)]
fn __rjc_f_fixed(value: f64, flags: i32, width: i32, precision: i32) -> String {
    if let Some(special) = __rjc_f_special(value, flags, width) {
        return special;
    }
    let precision = if precision < 0 { 6 } else { precision as usize };
    let (mut digits, mut point) = __rjc_f_digits(value.abs());
    let count = point + precision as i32;
    __rjc_f_round(&mut digits, &mut point, count);
    let mut text = String::new();
    for at in 0..point.max(0) {
        text.push(digits.get(at as usize).map_or('0', |digit| *digit as char));
    }
    if text.is_empty() {
        text.push('0');
    }
    if precision > 0 || flags & RJC_F_OTHER != 0 {
        text.push('.');
    }
    for place in 0..precision as i32 {
        let at = point + place;
        text.push(if at < 0 { '0' } else { digits.get(at as usize).map_or('0', |digit| *digit as char) });
    }
    __rjc_f_number(value.is_sign_negative(), &text, flags, width)
}

/** %e. */
#[allow(dead_code)]
fn __rjc_f_power(value: f64, flags: i32, width: i32, precision: i32) -> String {
    if let Some(special) = __rjc_f_special(value, flags, width) {
        return special;
    }
    let precision = if precision < 0 { 6 } else { precision as usize };
    let (mut digits, mut point) = __rjc_f_digits(value.abs());
    __rjc_f_round(&mut digits, &mut point, precision as i32 + 1);
    let mut text = String::from(digits.first().map_or('0', |digit| *digit as char));
    if precision > 0 || flags & RJC_F_OTHER != 0 {
        text.push('.');
    }
    for at in 1..=precision {
        text.push(digits.get(at).map_or('0', |digit| *digit as char));
    }
    let power = if value == 0.0 { 0 } else { point - 1 };
    text.push_str(&format!("e{}{:02}", if power < 0 { '-' } else { '+' }, power.abs()));
    __rjc_f_number(value.is_sign_negative(), &text, flags, width)
}

/** %n. */
#[allow(dead_code)]
fn __rjc_f_line() -> &'static str {
    if cfg!(windows) {
        "\r\n"
    } else {
        "\n"
    }
}

#[allow(dead_code)]
fn __rjc_f_char(point: i32) -> Result<String, JavaFault> {
    __rjc_c_text(point)
}
/** A width or a precision that the program computes. Java's exceptions for a wrong format text are IllegalArgumentExceptions. */
#[allow(dead_code)]
fn __rjc_f_size(size: i32, least: i32) -> Result<i32, JavaFault> {
    if size < least {
        return Err(__rjc_thrown(1, Some(&[&"the format text has the size ", &size])));
    }
    Ok(size)
}
