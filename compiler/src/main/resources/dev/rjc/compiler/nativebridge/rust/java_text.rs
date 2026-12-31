//! The methods of Java's String, StringBuilder, StringJoiner and Character, and texts of numbers. Appended by JavaTexts when
//! native code calls one. Indexes and lengths count UTF-16 units, as Java does.

#[allow(dead_code)]
const RJC_TEXT_ARGUMENT: u8 = 1;
#[allow(dead_code)]
const RJC_TEXT_BOUNDS: u8 = 4;
#[allow(dead_code)]
const RJC_TEXT_INDEX: u8 = 6;
#[allow(dead_code)]
const RJC_TEXT_NUMBER: u8 = 9;

/** A text by its UTF-16 units: most texts are ASCII, where a unit is a byte. */
#[allow(dead_code)]
enum RjcUnits<'a> {
    Ascii(&'a str),
    Wide(std::borrow::Cow<'a, [u16]>),
}

#[allow(dead_code)]
impl<'a> RjcUnits<'a> {
    fn of(text: &'a str) -> Self {
        if text.is_ascii() {
            RjcUnits::Ascii(text)
        } else {
            RjcUnits::Wide(text.encode_utf16().collect())
        }
    }

    fn len(&self) -> usize {
        match self {
            RjcUnits::Ascii(text) => text.len(),
            RjcUnits::Wide(units) => units.len(),
        }
    }

    fn get(&self, at: usize) -> u16 {
        match self {
            RjcUnits::Ascii(text) => u16::from(text.as_bytes()[at]),
            RjcUnits::Wide(units) => units[at],
        }
    }

    /** The code point that starts at a unit; half of a pair is one of its own. */
    fn point(&self, at: usize) -> u32 {
        let high = u32::from(self.get(at));
        if (0xD800..0xDC00).contains(&high) && at + 1 < self.len() {
            let low = u32::from(self.get(at + 1));
            if (0xDC00..0xE000).contains(&low) {
                return 0x10000 + ((high - 0xD800) << 10) + (low - 0xDC00);
            }
        }
        high
    }

    /** The code point that ends before a unit. */
    fn point_before(&self, at: usize) -> u32 {
        let low = u32::from(self.get(at - 1));
        if (0xDC00..0xE000).contains(&low) && at > 1 && (0xD800..0xDC00).contains(&self.get(at - 2)) {
            return self.point(at - 2);
        }
        low
    }

    fn matches(&self, at: usize, other: &RjcUnits) -> bool {
        (0..other.len()).all(|index| self.get(at + index) == other.get(index))
    }

    /** The first place of other in from..to. The caller has put both into the text. */
    fn find(&self, other: &RjcUnits, from: usize, to: usize) -> i32 {
        if let (RjcUnits::Ascii(text), RjcUnits::Ascii(other)) = (self, other) {
            return text[from..to].find(other).map_or(-1, |at| (from + at) as i32);
        }
        let length = other.len();
        if to - from < length {
            return -1;
        }
        (from..=to - length).find(|at| self.matches(*at, other)).map_or(-1, |at| at as i32)
    }

    fn rfind(&self, other: &RjcUnits, from: i32) -> i32 {
        let last = self.len() as i64 - other.len() as i64;
        let from = last.min(i64::from(from));
        if from < 0 {
            return -1;
        }
        if let (RjcUnits::Ascii(text), RjcUnits::Ascii(other)) = (self, other) {
            return text[..from as usize + other.len()].rfind(other).map_or(-1, |at| at as i32);
        }
        (0..=from as usize).rev().find(|at| self.matches(*at, other)).map_or(-1, |at| at as i32)
    }
}

/** The text of UTF-16 units. Half of a pair ends the call: no Rust text holds it. */
#[allow(dead_code)]
fn __rjc_t_units(units: &[u16]) -> String {
    let mut text = String::with_capacity(units.len());
    for character in char::decode_utf16(units.iter().copied()) {
        text.push(character.unwrap_or_else(|half| __rjc_half_character(half.unpaired_surrogate())));
    }
    text
}

#[allow(dead_code)]
fn __rjc_t_point(point: i32) -> Option<char> {
    char::from_u32(point as u32)
}

/** The units of a code point: those of a character, or the unit itself. Empty for no code point. */
#[allow(dead_code)]
fn __rjc_t_point_units(point: i32, room: &mut [u16; 2]) -> &[u16] {
    match char::from_u32(point as u32) {
        Some(character) => character.encode_utf16(room),
        None if (0..0x10000).contains(&point) => {
            room[0] = point as u16;
            &room[..1]
        }
        None => &[],
    }
}

/** Character.isWhitespace: no space that forbids a line break. */
#[allow(dead_code)]
fn __rjc_t_space(c: char) -> bool {
    matches!(c, '\t'..='\r' | '\x1C'..=' ' | '\u{1680}' | '\u{2000}'..='\u{2006}' | '\u{2008}'..='\u{200A}' | '\u{2028}' | '\u{2029}' | '\u{205F}' | '\u{3000}')
}

// ---- String ----

#[allow(dead_code)]
#[inline]
fn __rjc_t_same(text: &str) -> &str {
    text
}

#[allow(dead_code)]
fn __rjc_t_trim(text: &str) -> &str {
    // A byte up to the space is a character of its own in UTF-8.
    let bytes = text.as_bytes();
    let from = bytes.iter().position(|byte| *byte > b' ').unwrap_or(bytes.len());
    let to = bytes.iter().rposition(|byte| *byte > b' ').map_or(from, |last| last + 1);
    &text[from..to]
}

#[allow(dead_code)]
fn __rjc_t_strip(text: &str) -> &str {
    text.trim_matches(__rjc_t_space)
}

#[allow(dead_code)]
fn __rjc_t_strip_leading(text: &str) -> &str {
    text.trim_start_matches(__rjc_t_space)
}

#[allow(dead_code)]
fn __rjc_t_strip_trailing(text: &str) -> &str {
    text.trim_end_matches(__rjc_t_space)
}

#[allow(dead_code)]
fn __rjc_t_blank(text: &str) -> bool {
    text.chars().all(__rjc_t_space)
}

#[allow(dead_code)]
fn __rjc_t_upper(text: &str) -> String {
    if text.is_ascii() {
        text.to_ascii_uppercase()
    } else {
        text.to_uppercase()
    }
}

#[allow(dead_code)]
fn __rjc_t_lower(text: &str) -> String {
    if text.is_ascii() {
        text.to_ascii_lowercase()
    } else {
        text.to_lowercase()
    }
}

#[allow(dead_code)]
#[inline]
fn __rjc_t_contains(text: &str, other: &str) -> bool {
    text.contains(other)
}

#[allow(dead_code)]
#[inline]
fn __rjc_t_content(text: &str, other: &str) -> bool {
    text == other
}

/** startsWith(text, from). */
#[allow(dead_code)]
fn __rjc_t_starts_at(text: &str, other: &str, from: i32) -> bool {
    let (text, other) = (RjcUnits::of(text), RjcUnits::of(other));
    from >= 0 && from as usize <= text.len() && other.len() <= text.len() - from as usize && text.matches(from as usize, &other)
}

#[allow(dead_code)]
fn __rjc_t_find_from(text: &str, other: &str, from: i32) -> i32 {
    let (text, other) = (RjcUnits::of(text), RjcUnits::of(other));
    let from = (from.max(0) as usize).min(text.len());
    text.find(&other, from, text.len())
}

#[allow(dead_code)]
fn __rjc_t_range(from: i32, to: i32, length: usize) -> Result<(), JavaFault> {
    if from < 0 || from > to || to as usize > length {
        return Err(__rjc_thrown(RJC_TEXT_INDEX, Some(&[&"Range [", &from, &", ", &to, &") out of bounds for length ", &(length as i32)])));
    }
    Ok(())
}

/** The same for the methods that throw another class. */
#[allow(dead_code)]
fn __rjc_t_span(kind: u8, from: i32, to: i32, length: usize) -> Result<(), JavaFault> {
    if from < 0 || from > to || to as usize > length {
        return Err(__rjc_thrown(kind, Some(&[&"Range [", &from, &", ", &to, &") out of bounds for length ", &(length as i32)])));
    }
    Ok(())
}

#[allow(dead_code)]
fn __rjc_t_find_within(text: &str, other: &str, from: i32, to: i32) -> Result<i32, JavaFault> {
    let (text, other) = (RjcUnits::of(text), RjcUnits::of(other));
    __rjc_t_range(from, to, text.len())?;
    Ok(text.find(&other, from as usize, to as usize))
}

#[allow(dead_code)]
fn __rjc_t_find_point_in(units: &RjcUnits, point: i32, from: usize, to: usize) -> i32 {
    let mut room = [0; 2];
    let wanted = __rjc_t_point_units(point, &mut room);
    if wanted.is_empty() {
        return -1;
    }
    if let (RjcUnits::Ascii(text), 0..=127) = (units, point) {
        return text[from..to].find(point as u8 as char).map_or(-1, |at| (from + at) as i32);
    }
    units.find(&RjcUnits::Wide(wanted.into()), from, to)
}

#[allow(dead_code)]
fn __rjc_t_find_point(text: &str, point: i32) -> i32 {
    let text = RjcUnits::of(text);
    __rjc_t_find_point_in(&text, point, 0, text.len())
}

#[allow(dead_code)]
fn __rjc_t_find_point_from(text: &str, point: i32, from: i32) -> i32 {
    let text = RjcUnits::of(text);
    __rjc_t_find_point_in(&text, point, (from.max(0) as usize).min(text.len()), text.len())
}

#[allow(dead_code)]
fn __rjc_t_find_point_within(text: &str, point: i32, from: i32, to: i32) -> Result<i32, JavaFault> {
    let text = RjcUnits::of(text);
    __rjc_t_range(from, to, text.len())?;
    Ok(__rjc_t_find_point_in(&text, point, from as usize, to as usize))
}

#[allow(dead_code)]
fn __rjc_t_rfind(text: &str, other: &str) -> i32 {
    RjcUnits::of(text).rfind(&RjcUnits::of(other), i32::MAX)
}

#[allow(dead_code)]
fn __rjc_t_rfind_from(text: &str, other: &str, from: i32) -> i32 {
    RjcUnits::of(text).rfind(&RjcUnits::of(other), from)
}

#[allow(dead_code)]
fn __rjc_t_rfind_point(text: &str, point: i32) -> i32 {
    __rjc_t_rfind_point_from(text, point, i32::MAX)
}

#[allow(dead_code)]
fn __rjc_t_rfind_point_from(text: &str, point: i32, from: i32) -> i32 {
    let mut room = [0; 2];
    let wanted = __rjc_t_point_units(point, &mut room);
    if wanted.is_empty() {
        return -1;
    }
    RjcUnits::of(text).rfind(&RjcUnits::Wide(wanted.into()), from)
}

#[allow(dead_code)]
fn __rjc_t_index_fault(index: i32, length: usize) -> JavaFault {
    __rjc_thrown(RJC_TEXT_INDEX, Some(&[&"Index ", &index, &" out of bounds for length ", &(length as i32)]))
}

#[allow(dead_code)]
fn __rjc_t_point_at(text: &str, index: i32) -> Result<i32, JavaFault> {
    __rjc_t_point_in(&RjcUnits::of(text), index)
}

#[allow(dead_code)]
fn __rjc_t_point_in(units: &RjcUnits, index: i32) -> Result<i32, JavaFault> {
    if index < 0 || index as usize >= units.len() {
        return Err(__rjc_t_index_fault(index, units.len()));
    }
    Ok(units.point(index as usize) as i32)
}

#[allow(dead_code)]
fn __rjc_t_point_before(text: &str, index: i32) -> Result<i32, JavaFault> {
    __rjc_t_point_before_in(&RjcUnits::of(text), index)
}

#[allow(dead_code)]
fn __rjc_t_point_before_in(units: &RjcUnits, index: i32) -> Result<i32, JavaFault> {
    if index < 1 || index as usize > units.len() {
        return Err(__rjc_t_index_fault(index.wrapping_sub(1), units.len()));
    }
    Ok(units.point_before(index as usize) as i32)
}

#[allow(dead_code)]
fn __rjc_t_point_count(text: &str, from: i32, to: i32) -> Result<i32, JavaFault> {
    __rjc_t_point_count_in(&RjcUnits::of(text), from, to)
}

#[allow(dead_code)]
fn __rjc_t_point_count_in(units: &RjcUnits, from: i32, to: i32) -> Result<i32, JavaFault> {
    if from < 0 || from > to || to as usize > units.len() {
        return Err(__rjc_thrown(
            RJC_TEXT_BOUNDS,
            Some(&[&"Range [", &from, &", ", &to, &") out of bounds for length ", &(units.len() as i32)]),
        ));
    }
    let (mut at, mut count) = (from, 0);
    while at < to {
        at += if at + 1 < to && units.point(at as usize) > 0xFFFF { 2 } else { 1 };
        count += 1;
    }
    Ok(count)
}

#[allow(dead_code)]
fn __rjc_t_point_offset(text: &str, index: i32, count: i32) -> Result<i32, JavaFault> {
    __rjc_t_point_offset_in(&RjcUnits::of(text), index, count)
}

#[allow(dead_code)]
fn __rjc_t_point_offset_in(units: &RjcUnits, index: i32, count: i32) -> Result<i32, JavaFault> {
    let fault = || __rjc_thrown(RJC_TEXT_BOUNDS, None);
    if index < 0 || index as usize > units.len() {
        return Err(fault());
    }
    let mut at = index as usize;
    for _ in 0..count.unsigned_abs() {
        if count > 0 {
            if at >= units.len() {
                return Err(fault());
            }
            at += if units.point(at) > 0xFFFF { 2 } else { 1 };
        } else {
            if at == 0 {
                return Err(fault());
            }
            at -= if units.point_before(at) > 0xFFFF { 2 } else { 1 };
        }
    }
    Ok(at as i32)
}

/** Whether two code points are the same without their case, by Java's rule: the capital letters, then the small ones of these. */
#[allow(dead_code)]
fn __rjc_t_folded(point: i32) -> i32 {
    __rjc_c_lower(__rjc_c_upper(point))
}

#[allow(dead_code)]
fn __rjc_t_equal_case(text: &str, other: &str) -> bool {
    if text.is_ascii() && other.is_ascii() {
        return text.eq_ignore_ascii_case(other);
    }
    let (mut one, mut two) = (text.chars(), other.chars());
    loop {
        match (one.next(), two.next()) {
            (None, None) => return true,
            (Some(a), Some(b)) if a == b || a.len_utf16() == b.len_utf16() && __rjc_t_folded(a as i32) == __rjc_t_folded(b as i32) => {}
            _ => return false,
        }
    }
}

#[allow(dead_code)]
fn __rjc_t_compare_case(text: &str, other: &str) -> i32 {
    let (one, two) = (RjcUnits::of(text), RjcUnits::of(other));
    let (mut at, mut on) = (0, 0);
    // Java compares a text of Latin-1 characters with another one unit by unit.
    let pairs = [text, other].iter().all(|text| text.chars().any(|c| c as u32 > 0xFF));
    while at < one.len() && on < two.len() {
        let (a, b) = if pairs { (one.point(at), two.point(on)) } else { (u32::from(one.get(at)), u32::from(two.get(on))) };
        if a != b {
            let (a, b) = (__rjc_t_folded(a as i32), __rjc_t_folded(b as i32));
            if a != b {
                return a - b;
            }
        }
        at += if a > 0xFFFF { 2 } else { 1 };
        on += if b > 0xFFFF { 2 } else { 1 };
    }
    one.len() as i32 - two.len() as i32
}

#[allow(dead_code)]
fn __rjc_t_region(text: &str, at: i32, other: &str, on: i32, length: i32) -> bool {
    __rjc_t_region_case(text, false, at, other, on, length)
}

#[allow(dead_code)]
fn __rjc_t_region_case(text: &str, ignore: bool, at: i32, other: &str, on: i32, length: i32) -> bool {
    let (one, two) = (RjcUnits::of(text), RjcUnits::of(other));
    let (at, on, length) = (i64::from(at), i64::from(on), i64::from(length));
    if on < 0 || at < 0 || at > one.len() as i64 - length || on > two.len() as i64 - length {
        return false;
    }
    let (at, on, length) = (at as usize, on as usize, length.max(0) as usize);
    let mut index = 0;
    while index < length {
        let (a, b) = (one.get(at + index), two.get(on + index));
        if a != b {
            if !ignore {
                return false;
            }
            // A pair is compared as its code point when both halves are in the region.
            let (p, q) = (one.point(at + index), two.point(on + index));
            if p > 0xFFFF && q > 0xFFFF && index + 1 < length {
                if __rjc_t_folded(p as i32) != __rjc_t_folded(q as i32) {
                    return false;
                }
                index += 2;
                continue;
            }
            if __rjc_t_folded(i32::from(a)) != __rjc_t_folded(i32::from(b)) {
                return false;
            }
        }
        index += 1;
    }
    true
}

#[allow(dead_code)]
fn __rjc_t_repeat(text: &str, count: i32) -> Result<String, JavaFault> {
    if count < 0 {
        return Err(__rjc_thrown(RJC_TEXT_ARGUMENT, Some(&[&"count is negative: ", &count])));
    }
    let mut made = String::new();
    let bytes = text.len().checked_mul(count as usize).filter(|bytes| *bytes <= i32::MAX as usize);
    match bytes {
        Some(bytes) if made.try_reserve_exact(bytes).is_ok() => {}
        _ => return Err(JavaFault::OutOfMemory(text.len() as i64 * i64::from(count))),
    }
    for _ in 0..count {
        made.push_str(text);
    }
    Ok(made)
}

#[allow(dead_code)]
fn __rjc_t_replace(text: &str, old: &str, new: &str) -> String {
    if old.is_empty() {
        if let Some(pair) = text.chars().find(|c| *c as u32 > 0xFFFF) {
            __rjc_half_character(pair.encode_utf16(&mut [0; 2])[0]);
        }
    }
    text.replace(old, new)
}

#[allow(dead_code)]
fn __rjc_t_replace_char(text: &str, old: u16, new: u16) -> String {
    match (char::from_u32(u32::from(old)), char::from_u32(u32::from(new))) {
        (Some(old), Some(new)) => text.replace(old, new.encode_utf8(&mut [0; 4])),
        _ => __rjc_t_units(&text.encode_utf16().map(|unit| if unit == old { new } else { unit }).collect::<Vec<_>>()),
    }
}

#[allow(dead_code)]
fn __rjc_t_indent(text: &str, count: i32) -> String {
    let mut made = String::with_capacity(text.len());
    let mut rest = text;
    while !rest.is_empty() {
        let end = rest.find(['\n', '\r']).unwrap_or(rest.len());
        let line = &rest[..end];
        rest = &rest[end..];
        rest = rest.strip_prefix("\r\n").or_else(|| rest.strip_prefix(['\n', '\r'])).unwrap_or(rest);
        if count >= 0 {
            made.extend(std::iter::repeat_n(' ', count as usize));
            made.push_str(line);
        } else {
            let mut left = count.unsigned_abs();
            made.push_str(line.trim_start_matches(|c| {
                let strip = left > 0 && __rjc_t_space(c);
                left -= u32::from(strip);
                strip
            }));
        }
        made.push('\n');
    }
    made
}

#[allow(dead_code)]
fn __rjc_t_chars(text: &str) -> Vec<u16> {
    if text.is_ascii() {
        text.bytes().map(u16::from).collect()
    } else {
        text.encode_utf16().collect()
    }
}

#[allow(dead_code)]
fn __rjc_t_bytes(text: &str) -> Vec<i8> {
    text.bytes().map(|byte| byte as i8).collect()
}

/** new String(bytes, UTF_8): what is no UTF-8 becomes U+FFFD, by Java's count of them. */
#[allow(dead_code)]
fn __rjc_t_of_bytes(bytes: &[i8]) -> String {
    let bytes = bytes.iter().map(|byte| *byte as u8).collect::<Vec<_>>();
    String::from_utf8_lossy(&bytes).into_owned()
}

#[allow(dead_code)]
fn __rjc_t_of_chars(units: &[u16]) -> String {
    __rjc_t_units(units)
}

#[allow(dead_code)]
fn __rjc_t_part_fault(from: i32, count: i32, length: usize) -> Result<(), JavaFault> {
    if from < 0 || count < 0 || i64::from(from) + i64::from(count) > length as i64 {
        return Err(__rjc_thrown(
            RJC_TEXT_INDEX,
            Some(&[&"Range [", &from, &", ", &from, &" + ", &count, &") out of bounds for length ", &(length as i32)]),
        ));
    }
    Ok(())
}

#[allow(dead_code)]
fn __rjc_t_of_chars_part(units: &[u16], from: i32, count: i32) -> Result<String, JavaFault> {
    __rjc_t_part_fault(from, count, units.len())?;
    Ok(__rjc_t_units(&units[from as usize..(from + count) as usize]))
}

#[allow(dead_code)]
fn __rjc_t_of_points_part(points: &[i32], from: i32, count: i32) -> Result<String, JavaFault> {
    __rjc_t_part_fault(from, count, points.len())?;
    let mut units = Vec::new();
    for point in &points[from as usize..(from + count) as usize] {
        let mut room = [0; 2];
        match __rjc_t_point_units(*point, &mut room) {
            [] => return Err(__rjc_thrown(RJC_TEXT_ARGUMENT, Some(&[point]))),
            found => units.extend_from_slice(found),
        }
    }
    Ok(__rjc_t_units(&units))
}

#[allow(dead_code)]
fn __rjc_t_get_chars(text: &str, from: i32, to: i32, into: &mut [u16], at: i32) -> Result<(), JavaFault> {
    __rjc_t_get_units(&RjcUnits::of(text), false, from, to, into, at)
}

#[allow(dead_code)]
fn __rjc_t_get_units(units: &RjcUnits, builder: bool, from: i32, to: i32, into: &mut [u16], at: i32) -> Result<(), JavaFault> {
    __rjc_t_span(RJC_TEXT_INDEX, from, to, units.len())?;
    if at < 0 || i64::from(at) + i64::from(to - from) > into.len() as i64 {
        if builder {
            return Err(__rjc_thrown(
                RJC_TEXT_BOUNDS,
                Some(&[&"Range [", &at, &", ", &at.wrapping_add(to - from), &") out of bounds for length ", &(into.len() as i32)]),
            ));
        }
        return Err(__rjc_thrown(
            RJC_TEXT_INDEX,
            Some(&[&"Range [", &at, &", ", &at, &" + ", &(to - from), &") out of bounds for length ", &(into.len() as i32)]),
        ));
    }
    for index in 0..(to - from) as usize {
        into[at as usize + index] = units.get(from as usize + index);
    }
    Ok(())
}

/** The place of the last character that a loop read of a String, so that it finds the next one at once. The compiler makes a new one when the variable changes. */
#[allow(dead_code)]
#[derive(Default)]
struct RjcSeen {
    known: std::cell::Cell<bool>,
    ascii: std::cell::Cell<bool>,
    length: std::cell::Cell<usize>,
    unit: std::cell::Cell<usize>,
    byte: std::cell::Cell<usize>,
}

#[allow(dead_code)]
impl RjcSeen {
    #[inline(always)]
    fn is_ascii(&self, text: &str) -> bool {
        if !self.known.get() {
            self.look(text);
        }
        self.ascii.get()
    }

    #[inline(never)]
    fn look(&self, text: &str) {
        let ascii = text.is_ascii();
        self.ascii.set(ascii);
        self.length.set(if ascii { text.len() } else { text.chars().map(char::len_utf16).sum() });
        self.known.set(true);
    }

    #[inline]
    fn length(&self, text: &str) -> i32 {
        self.is_ascii(text);
        self.length.get() as i32
    }

    /** The character in which a unit is, and whether it is its second one. The unit is in the text. */
    fn find(&self, text: &str, index: usize) -> (char, bool) {
        let (mut unit, mut byte) = (self.unit.get(), self.byte.get());
        if index < unit / 2 {
            (unit, byte) = (0, 0);
        }
        while unit > index {
            let before = text[..byte].chars().next_back().unwrap_or_default();
            unit -= before.len_utf16();
            byte -= before.len_utf8();
        }
        let mut found = ' ';
        for c in text[byte..].chars() {
            found = c;
            if unit + c.len_utf16() > index {
                break;
            }
            unit += c.len_utf16();
            byte += c.len_utf8();
        }
        self.unit.set(unit);
        self.byte.set(byte);
        (found, unit < index)
    }

    #[cold]
    #[inline(never)]
    fn fault(&self, text: &str, index: i32) -> JavaFault {
        JavaFault::StringIndexOutOfBounds(index, self.length(text), text.chars().all(|c| u32::from(c) < 256))
    }

    #[inline(always)]
    fn char_at(&self, text: &str, index: i32) -> Result<u16, JavaFault> {
        if self.is_ascii(text) {
            return match text.as_bytes().get(index as usize) {
                Some(byte) => Ok(u16::from(*byte)),
                None => Err(self.fault(text, index)),
            };
        }
        self.wide_at(text, index)
    }

    #[inline(never)]
    fn wide_at(&self, text: &str, index: i32) -> Result<u16, JavaFault> {
        if index < 0 || index as usize >= self.length.get() {
            return Err(self.fault(text, index));
        }
        let (c, second) = self.find(text, index as usize);
        Ok(c.encode_utf16(&mut [0; 2])[usize::from(second)])
    }

    fn point_at(&self, text: &str, index: i32) -> Result<i32, JavaFault> {
        let length = self.length(text) as usize;
        if index < 0 || index as usize >= length {
            return Err(__rjc_t_index_fault(index, length));
        }
        let (c, second) = self.find(text, index as usize);
        Ok(if second { i32::from(c.encode_utf16(&mut [0; 2])[1]) } else { c as i32 })
    }

    /** The byte of a unit, which may be the end. A cut inside a pair has no form, as in String.substring. */
    fn byte(&self, text: &str, index: usize) -> Result<usize, JavaFault> {
        if self.ascii.get() {
            return Ok(index);
        }
        if index == self.length.get() {
            return Ok(text.len());
        }
        let (_, second) = self.find(text, index);
        if second {
            return Err(JavaFault::Panic);
        }
        Ok(self.byte.get())
    }

    fn part<'a>(&self, text: &'a str, from: i32, to: i32) -> Result<&'a str, JavaFault> {
        let length = self.length(text);
        if from < 0 || from > to || to > length {
            return Err(JavaFault::StringRangeOutOfBounds(from, to, length, false));
        }
        if from == to {
            return Ok("");
        }
        Ok(&text[self.byte(text, from as usize)?..self.byte(text, to as usize)?])
    }

    fn part_from<'a>(&self, text: &'a str, from: i32) -> Result<&'a str, JavaFault> {
        let length = self.length(text);
        if from < 0 || from > length {
            return Err(JavaFault::StringRangeOutOfBounds(from, length, length, true));
        }
        Ok(&text[self.byte(text, from as usize)?..])
    }
}

// ---- StringBuilder ----

/** A StringBuilder. As long as all is ASCII it is the bytes, where a unit is a byte; then the units themselves. */
#[allow(dead_code)]
#[derive(Default, Clone)]
struct RjcBuilder {
    text: Vec<u8>,
    units: Vec<u16>,
    wide: bool,
}

#[allow(dead_code)]
impl RjcBuilder {
    fn new() -> Self {
        Self::default()
    }

    fn sized(capacity: i32) -> Result<Self, JavaFault> {
        if capacity < 0 {
            return Err(JavaFault::NegativeArraySize(capacity));
        }
        let mut made = Self::default();
        made.room(capacity as usize)?;
        Ok(made)
    }

    fn of(text: &str) -> Result<Self, JavaFault> {
        let mut made = Self::default();
        made.append(text)?;
        Ok(made)
    }

    #[inline]
    fn room(&mut self, more: usize) -> Result<(), JavaFault> {
        let done = if self.wide { self.units.try_reserve(more) } else { self.text.try_reserve(more) };
        done.map_err(|_| JavaFault::OutOfMemory(more as i64))
    }

    #[cold]
    fn widen(&mut self) {
        self.units = String::from_utf8_lossy(&self.text).encode_utf16().collect();
        self.text = Vec::new();
        self.wide = true;
    }

    /** The bytes as a text: they are ASCII. */
    fn ascii(&self) -> &str {
        core::str::from_utf8(&self.text).unwrap_or_default()
    }

    fn view(&self) -> RjcUnits<'_> {
        if self.wide {
            RjcUnits::Wide(self.units.as_slice().into())
        } else {
            RjcUnits::Ascii(self.ascii())
        }
    }

    #[inline]
    fn append(&mut self, part: impl RjcJoined) -> Result<&mut Self, JavaFault> {
        self.room(part.most())?;
        if self.wide {
            let mut text = String::new();
            part.join(&mut text);
            self.units.extend(text.encode_utf16());
            return Ok(self);
        }
        if !part.put(&mut self.text) {
            self.widen();
        }
        Ok(self)
    }

    #[inline]
    fn append_char(&mut self, unit: u16) -> Result<&mut Self, JavaFault> {
        self.room(1)?;
        if !self.wide && unit < 128 {
            self.text.push(unit as u8);
            return Ok(self);
        }
        if !self.wide {
            self.widen();
        }
        self.units.push(unit);
        Ok(self)
    }

    fn append_units(&mut self, units: &[u16]) -> Result<&mut Self, JavaFault> {
        self.room(units.len())?;
        for unit in units {
            self.append_char(*unit)?;
        }
        Ok(self)
    }

    fn append_units_part(&mut self, units: &[u16], from: i32, count: i32) -> Result<&mut Self, JavaFault> {
        let end = i64::from(from) + i64::from(count);
        if from < 0 || count < 0 || end > units.len() as i64 {
            return Err(__rjc_thrown(
                RJC_TEXT_BOUNDS,
                Some(&[&"Range [", &from, &", ", &(end as i32), &") out of bounds for length ", &(units.len() as i32)]),
            ));
        }
        self.append_units(&units[from as usize..end as usize])
    }

    fn append_part(&mut self, text: &str, from: i32, to: i32) -> Result<&mut Self, JavaFault> {
        let units = RjcUnits::of(text);
        __rjc_t_span(RJC_TEXT_BOUNDS, from, to, units.len())?;
        for at in from..to {
            self.append_char(units.get(at as usize))?;
        }
        Ok(self)
    }

    fn append_point(&mut self, point: i32) -> Result<&mut Self, JavaFault> {
        let mut room = [0; 2];
        match __rjc_t_point_units(point, &mut room) {
            [] => Err(__rjc_t_no_point(point)),
            units => self.append_units(units),
        }
    }

    fn repeat_point(&mut self, point: i32, count: i32) -> Result<&mut Self, JavaFault> {
        if count < 0 {
            return Err(__rjc_thrown(RJC_TEXT_ARGUMENT, Some(&[&"count is negative: ", &count])));
        }
        let mut room = [0; 2];
        let units = __rjc_t_point_units(point, &mut room);
        if units.is_empty() {
            return Err(__rjc_thrown(RJC_TEXT_ARGUMENT, Some(&[&"codePoint is not valid: ", &point])));
        }
        self.room(count as usize)?;
        for _ in 0..count {
            self.append_units(units)?;
        }
        Ok(self)
    }

    fn repeat_text(&mut self, text: &str, count: i32) -> Result<&mut Self, JavaFault> {
        if count < 0 {
            return Err(__rjc_thrown(RJC_TEXT_ARGUMENT, Some(&[&"count is negative: ", &count])));
        }
        self.room(text.len().saturating_mul(count as usize))?;
        for _ in 0..count {
            self.append(text)?;
        }
        Ok(self)
    }

    /** Puts units in the place of from..to. */
    fn splice(&mut self, from: usize, to: usize, new: &RjcUnits) -> Result<&mut Self, JavaFault> {
        self.room(new.len())?;
        if !self.wide {
            if let RjcUnits::Ascii(new) = new {
                drop(self.text.splice(from..to, new.bytes()));
                return Ok(self);
            }
            self.widen();
        }
        match new {
            RjcUnits::Ascii(new) => drop(self.units.splice(from..to, new.bytes().map(u16::from))),
            RjcUnits::Wide(new) => drop(self.units.splice(from..to, new.iter().copied())),
        }
        Ok(self)
    }

    fn offset(&self, at: i32) -> Result<usize, JavaFault> {
        if at < 0 || at > self.length() {
            return Err(__rjc_thrown(
                RJC_TEXT_INDEX,
                Some(&[&"Range [", &at, &", ", &self.length(), &") out of bounds for length ", &self.length()]),
            ));
        }
        Ok(at as usize)
    }

    fn insert(&mut self, at: i32, part: impl RjcJoined) -> Result<&mut Self, JavaFault> {
        let at = self.offset(at)?;
        let mut text = String::new();
        part.join(&mut text);
        self.splice(at, at, &RjcUnits::of(&text))
    }

    /** insert(index, sequence): the index is checked with another exception. */
    fn insert_text(&mut self, at: i32, text: &str) -> Result<&mut Self, JavaFault> {
        let at = self.offset(at)?;
        self.splice(at, at, &RjcUnits::of(text))
    }

    fn insert_char(&mut self, at: i32, unit: u16) -> Result<&mut Self, JavaFault> {
        self.insert_units(at, &[unit])
    }

    fn insert_units(&mut self, at: i32, units: &[u16]) -> Result<&mut Self, JavaFault> {
        let at = self.offset(at)?;
        if units.iter().all(|unit| *unit < 128) {
            let text = __rjc_t_units(units);
            return self.splice(at, at, &RjcUnits::Ascii(&text));
        }
        self.splice(at, at, &RjcUnits::Wide(units.into()))
    }

    fn insert_units_part(&mut self, at: i32, units: &[u16], from: i32, count: i32) -> Result<&mut Self, JavaFault> {
        self.offset(at)?;
        let end = i64::from(from) + i64::from(count);
        if from < 0 || count < 0 || end > units.len() as i64 {
            return Err(__rjc_thrown(
                RJC_TEXT_INDEX,
                Some(&[&"Range [", &from, &", ", &(end as i32), &") out of bounds for length ", &(units.len() as i32)]),
            ));
        }
        self.insert_units(at, &units[from as usize..end as usize])
    }

    fn insert_part(&mut self, at: i32, text: &str, from: i32, to: i32) -> Result<&mut Self, JavaFault> {
        self.offset(at)?;
        let units = RjcUnits::of(text);
        __rjc_t_span(RJC_TEXT_BOUNDS, from, to, units.len())?;
        self.insert_units(at, &(from..to).map(|index| units.get(index as usize)).collect::<Vec<_>>())
    }

    fn delete(&mut self, from: i32, to: i32) -> Result<&mut Self, JavaFault> {
        let to = to.min(self.length());
        __rjc_t_span(RJC_TEXT_INDEX, from, to, self.length() as usize)?;
        self.splice(from as usize, to as usize, &RjcUnits::Ascii(""))
    }

    #[inline]
    fn check(&self, index: i32) -> Result<usize, JavaFault> {
        if index < 0 || index >= self.length() {
            return Err(self.outside(index));
        }
        Ok(index as usize)
    }

    fn delete_char(&mut self, index: i32) -> Result<&mut Self, JavaFault> {
        let index = self.check(index)?;
        self.splice(index, index + 1, &RjcUnits::Ascii(""))
    }

    fn replace(&mut self, from: i32, to: i32, text: &str) -> Result<&mut Self, JavaFault> {
        let to = to.min(self.length());
        __rjc_t_span(RJC_TEXT_INDEX, from, to, self.length() as usize)?;
        self.splice(from as usize, to as usize, &RjcUnits::of(text))
    }

    fn reverse(&mut self) -> &mut Self {
        if !self.wide {
            self.text.reverse();
            return self;
        }
        self.units.reverse();
        let mut at = 0;
        while at + 1 < self.units.len() {
            if (0xDC00..0xE000).contains(&self.units[at]) && (0xD800..0xDC00).contains(&self.units[at + 1]) {
                self.units.swap(at, at + 1);
                at += 1;
            }
            at += 1;
        }
        self
    }

    fn set_length(&mut self, length: i32) -> Result<(), JavaFault> {
        if length < 0 {
            return Err(__rjc_thrown(RJC_TEXT_INDEX, Some(&[&"String index out of range: ", &length])));
        }
        let (length, before) = (length as usize, self.length() as usize);
        if length > before {
            self.room(length - before)?;
        }
        if self.wide {
            self.units.resize(length, 0);
        } else if length <= before {
            self.text.truncate(length);
        } else {
            self.text.resize(length, 0);
        }
        Ok(())
    }

    #[inline]
    #[inline]
    fn set_char(&mut self, index: i32, unit: u16) -> Result<(), JavaFault> {
        let index = self.check(index)?;
        if !self.wide {
            if unit < 128 {
                self.text[index] = unit as u8;
                return Ok(());
            }
            self.widen();
        }
        self.units[index] = unit;
        Ok(())
    }

    #[inline]
    fn char_at(&self, index: i32) -> Result<u16, JavaFault> {
        let found =
            if self.wide { self.units.get(index as usize).copied() } else { self.text.get(index as usize).map(|byte| u16::from(*byte)) };
        match found {
            Some(unit) => Ok(unit),
            None => Err(self.outside(index)),
        }
    }

    #[cold]
    #[inline(never)]
    fn outside(&self, index: i32) -> JavaFault {
        __rjc_thrown(RJC_TEXT_INDEX, Some(&[&"Index ", &index, &" out of bounds for length ", &self.length()]))
    }

    #[inline]
    fn length(&self) -> i32 {
        (if self.wide { self.units.len() } else { self.text.len() }) as i32
    }

    fn is_empty(&self) -> bool {
        self.length() == 0
    }

    fn text(&self) -> String {
        if self.wide {
            __rjc_t_units(&self.units)
        } else {
            self.ascii().into()
        }
    }

    fn part(&self, from: i32, to: i32) -> Result<String, JavaFault> {
        __rjc_t_span(RJC_TEXT_INDEX, from, to, self.length() as usize)?;
        let (from, to) = (from as usize, to as usize);
        Ok(if self.wide { __rjc_t_units(&self.units[from..to]) } else { String::from(&self.ascii()[from..to]) })
    }

    fn part_from(&self, from: i32) -> Result<String, JavaFault> {
        self.part(from, self.length())
    }

    fn find(&self, text: &str) -> i32 {
        self.view().find(&RjcUnits::of(text), 0, self.length() as usize)
    }

    fn find_from(&self, text: &str, from: i32) -> i32 {
        self.view().find(&RjcUnits::of(text), from.clamp(0, self.length()) as usize, self.length() as usize)
    }

    fn rfind(&self, text: &str) -> i32 {
        self.view().rfind(&RjcUnits::of(text), i32::MAX)
    }

    fn rfind_from(&self, text: &str, from: i32) -> i32 {
        self.view().rfind(&RjcUnits::of(text), from)
    }

    fn point_at(&self, index: i32) -> Result<i32, JavaFault> {
        let index = self.check(index)?;
        Ok(self.view().point(index) as i32)
    }

    fn point_before(&self, index: i32) -> Result<i32, JavaFault> {
        __rjc_t_point_before_in(&self.view(), index)
    }

    fn point_count(&self, from: i32, to: i32) -> Result<i32, JavaFault> {
        __rjc_t_point_count_in(&self.view(), from, to)
    }

    fn point_offset(&self, index: i32, count: i32) -> Result<i32, JavaFault> {
        __rjc_t_point_offset_in(&self.view(), index, count)
    }

    fn get_chars(&self, from: i32, to: i32, into: &mut [u16], at: i32) -> Result<(), JavaFault> {
        __rjc_t_get_units(&self.view(), true, from, to, into, at)
    }

    fn compare(&self, other: &RjcBuilder) -> i32 {
        let (one, two) = (self.view(), other.view());
        for at in 0..one.len().min(two.len()) {
            if one.get(at) != two.get(at) {
                return i32::from(one.get(at)) - i32::from(two.get(at));
            }
        }
        one.len() as i32 - two.len() as i32
    }

    fn ensure(&mut self, capacity: i32) -> Result<(), JavaFault> {
        self.room((capacity - self.length()).max(0) as usize)
    }

    fn trim(&mut self) {
        self.text.shrink_to_fit();
        self.units.shrink_to_fit();
    }
}

#[allow(dead_code)]
#[cold]
fn __rjc_t_no_point(point: i32) -> JavaFault {
    __rjc_thrown(RJC_TEXT_ARGUMENT, Some(&[&"Not a valid Unicode code point: 0x", &format!("{point:X}").as_str()]))
}

// ---- StringJoiner ----

#[allow(dead_code)]
#[derive(Default)]
struct RjcJoiner {
    between: String,
    before: String,
    after: String,
    empty: Option<String>,
    parts: Option<String>,
}

#[allow(dead_code)]
impl RjcJoiner {
    fn new(between: &str) -> Self {
        Self::with(between, "", "")
    }

    fn with(between: &str, before: &str, after: &str) -> Self {
        RjcJoiner { between: between.into(), before: before.into(), after: after.into(), empty: None, parts: None }
    }

    fn add(&mut self, part: &str) -> &mut Self {
        match &mut self.parts {
            Some(parts) => {
                parts.push_str(&self.between);
                parts.push_str(part);
            }
            None => self.parts = Some(part.into()),
        }
        self
    }

    fn merge(&mut self, other: &RjcJoiner) -> &mut Self {
        if let Some(parts) = &other.parts {
            self.add(parts);
        }
        self
    }

    fn empty_value(&mut self, text: &str) -> &mut Self {
        self.empty = Some(text.into());
        self
    }

    fn text(&self) -> String {
        match (&self.parts, &self.empty) {
            (None, Some(empty)) => empty.clone(),
            (parts, _) => [self.before.as_str(), parts.as_deref().unwrap_or(""), self.after.as_str()].concat(),
        }
    }

    fn length(&self) -> i32 {
        self.text().encode_utf16().count() as i32
    }
}

// ---- Character ----

/** What the table says of a code point: its type, and 32, 64 and 128 for an upper case, a lower case and an alphabetic one. */
#[allow(dead_code)]
fn __rjc_c_entry(point: i32) -> u32 {
    if !(0..0x110000).contains(&point) {
        return 0;
    }
    let run = RJC_CHARACTER_TYPES.partition_point(|run| run >> 8 <= point as u32);
    RJC_CHARACTER_TYPES[run - 1] & 255
}

/** Character.getType. */
#[allow(dead_code)]
fn __rjc_c_type(point: i32) -> i32 {
    (__rjc_c_entry(point) & 31) as i32
}

#[allow(dead_code)]
fn __rjc_c_type_char(unit: u16) -> i32 {
    __rjc_c_type(i32::from(unit))
}

/** Whether the type of a code point is one of a set of bits. */
#[allow(dead_code)]
fn __rjc_c_in(point: i32, types: u32) -> bool {
    types >> __rjc_c_type(point) & 1 != 0
}

macro_rules! rjc_character {
    ($($point:ident $unit:ident($given:ident) $body:expr;)*) => {$(
        #[allow(dead_code)]
        #[inline]
        fn $point($given: i32) -> bool { $body }
        #[allow(dead_code)]
        #[inline]
        fn $unit(unit: u16) -> bool { $point(i32::from(unit)) }
    )*};
}
rjc_character! {
    __rjc_c_letter __rjc_c_letter_char(p) if p < 128 { (p | 32).wrapping_sub(97) as u32 <= 25 } else { __rjc_c_in(p, 0x3E) };
    __rjc_c_digit __rjc_c_digit_char(p) if p < 128 { p.wrapping_sub(48) as u32 <= 9 } else { __rjc_c_in(p, 1 << 9) };
    __rjc_c_letter_digit __rjc_c_letter_digit_char(p) __rjc_c_letter(p) || __rjc_c_digit(p);
    __rjc_c_defined __rjc_c_defined_char(p) __rjc_c_type(p) != 0;
    __rjc_c_title __rjc_c_title_char(p) __rjc_c_type(p) == 3;
    __rjc_c_space_char __rjc_c_space_char_char(p) __rjc_c_in(p, 7 << 12);
    __rjc_c_control __rjc_c_control_char(p) (0..32).contains(&p) || (127..160).contains(&p);
    __rjc_c_white __rjc_c_white_char(p) __rjc_t_point(p).is_some_and(__rjc_t_space);
    __rjc_c_is_upper __rjc_c_is_upper_char(p) if p < 128 { (65..91).contains(&p) } else { __rjc_c_entry(p) & 32 != 0 };
    __rjc_c_is_lower __rjc_c_is_lower_char(p) if p < 128 { (97..123).contains(&p) } else { __rjc_c_entry(p) & 64 != 0 };
    __rjc_c_alphabetic __rjc_c_alphabetic_char(p) if p < 128 { __rjc_c_letter(p) } else { __rjc_c_entry(p) & 128 != 0 };
    __rjc_c_valid __rjc_c_valid_char(p) (0..0x110000).contains(&p);
    __rjc_c_bmp __rjc_c_bmp_char(p) (0..0x10000).contains(&p);
    __rjc_c_supplementary __rjc_c_supplementary_char(p) (0x10000..0x110000).contains(&p);
    __rjc_c_high __rjc_c_high_char(p) (0xD800..0xDC00).contains(&p);
    __rjc_c_low __rjc_c_low_char(p) (0xDC00..0xE000).contains(&p);
    __rjc_c_surrogate __rjc_c_surrogate_char(p) (0xD800..0xE000).contains(&p);
}

#[allow(dead_code)]
fn __rjc_c_pair(high: u16, low: u16) -> bool {
    __rjc_c_high_char(high) && __rjc_c_low_char(low)
}

/** One code point in the other case: a full mapping of one character, else the short one that Java's table has. */
#[allow(dead_code)]
fn __rjc_c_mapped(point: i32, mut full: impl ExactSizeIterator<Item = char>, short: &[(u32, u32)]) -> i32 {
    if full.len() == 1 {
        // Rust may know a newer Unicode than the JDK, with a partner that has no type there.
        return full.next().map(|c| c as i32).filter(|c| __rjc_c_type(point) != 0 && __rjc_c_type(*c) != 0).unwrap_or(point);
    }
    short.binary_search_by_key(&(point as u32), |pair| pair.0).map_or(point, |at| short[at].1 as i32)
}

#[allow(dead_code)]
#[inline]
fn __rjc_c_upper(point: i32) -> i32 {
    match __rjc_t_point(point) {
        Some(c) if c.is_ascii() => c.to_ascii_uppercase() as i32,
        Some(c) => __rjc_c_mapped(point, c.to_uppercase(), RJC_SHORT_UPPER),
        None => point,
    }
}

#[allow(dead_code)]
#[inline]
fn __rjc_c_lower(point: i32) -> i32 {
    match __rjc_t_point(point) {
        Some(c) if c.is_ascii() => c.to_ascii_lowercase() as i32,
        Some(c) => __rjc_c_mapped(point, c.to_lowercase(), RJC_SHORT_LOWER),
        None => point,
    }
}

#[allow(dead_code)]
#[inline]
fn __rjc_c_upper_char(unit: u16) -> u16 {
    __rjc_c_upper(i32::from(unit)) as u16
}

#[allow(dead_code)]
#[inline]
fn __rjc_c_lower_char(unit: u16) -> u16 {
    __rjc_c_lower(i32::from(unit)) as u16
}

/** Character.digit(point, radix). */
#[allow(dead_code)]
fn __rjc_c_value(point: i32, radix: i32) -> i32 {
    let value = match point {
        48..=57 => point - 48,
        97..=122 => point - 87,
        65..=90 => point - 55,
        0xFF21..=0xFF3A => point - 0xFF21 + 10,
        0xFF41..=0xFF5A => point - 0xFF41 + 10,
        128.. if __rjc_c_digit(point) => {
            // The digits of a script stand together, from 0 to 9.
            let run = RJC_CHARACTER_TYPES.partition_point(|run| run >> 8 <= point as u32);
            (point - (RJC_CHARACTER_TYPES[run - 1] >> 8) as i32) % 10
        }
        _ => -1,
    };
    if (2..=36).contains(&radix) && value < radix {
        value
    } else {
        -1
    }
}

#[allow(dead_code)]
fn __rjc_c_value_char(unit: u16, radix: i32) -> i32 {
    __rjc_c_value(i32::from(unit), radix)
}

#[allow(dead_code)]
fn __rjc_c_for_digit(digit: i32, radix: i32) -> u16 {
    if !(2..=36).contains(&radix) || digit < 0 || digit >= radix {
        return 0;
    }
    (if digit < 10 { 48 + digit } else { 87 + digit }) as u16
}

#[allow(dead_code)]
fn __rjc_c_count(point: i32) -> i32 {
    if point >= 0x10000 {
        2
    } else {
        1
    }
}

#[allow(dead_code)]
fn __rjc_c_join(high: u16, low: u16) -> i32 {
    ((i32::from(high) << 10) + i32::from(low)) + (0x10000 - (0xD800 << 10) - 0xDC00)
}

#[allow(dead_code)]
fn __rjc_c_high_of(point: i32) -> u16 {
    ((point as u32 >> 10) as u16).wrapping_add(0xD800 - (0x10000 >> 10) as u16)
}

#[allow(dead_code)]
fn __rjc_c_low_of(point: i32) -> u16 {
    ((point & 0x3FF) + 0xDC00) as u16
}

#[allow(dead_code)]
fn __rjc_c_text(point: i32) -> Result<String, JavaFault> {
    let mut room = [0; 2];
    match __rjc_t_point_units(point, &mut room) {
        [] => Err(__rjc_t_no_point(point)),
        units => Ok(__rjc_t_units(units)),
    }
}

#[allow(dead_code)]
fn __rjc_c_units(point: i32) -> Result<Vec<u16>, JavaFault> {
    let mut room = [0; 2];
    match __rjc_t_point_units(point, &mut room) {
        [] => Err(__rjc_t_no_point(point)),
        units => Ok(units.to_vec()),
    }
}

// ---- Texts of numbers ----

#[allow(dead_code)]
#[cold]
fn __rjc_n_fault(text: &str, radix: i32) -> JavaFault {
    if radix == 10 {
        return __rjc_thrown(RJC_TEXT_NUMBER, Some(&[&"For input string: \"", &text, &"\""]));
    }
    __rjc_thrown(RJC_TEXT_NUMBER, Some(&[&"For input string: \"", &text, &"\" under radix ", &radix]))
}

#[allow(dead_code)]
fn __rjc_n_parse(text: &str, radix: i32, least: i64, most: i64) -> Result<i64, JavaFault> {
    if radix < 2 {
        return Err(__rjc_thrown(RJC_TEXT_NUMBER, Some(&[&"radix ", &radix, &" less than Character.MIN_RADIX"])));
    }
    if radix > 36 {
        return Err(__rjc_thrown(RJC_TEXT_NUMBER, Some(&[&"radix ", &radix, &" greater than Character.MAX_RADIX"])));
    }
    let (negative, digits) = match text.as_bytes().first() {
        Some(b'-') => (true, &text[1..]),
        Some(b'+') => (false, &text[1..]),
        _ => (false, text),
    };
    if digits.is_empty() {
        return Err(__rjc_n_fault(text, radix));
    }
    let mut value = 0_i64;
    for digit in digits.chars() {
        // Java reads unit by unit: a digit of two units is none.
        let digit = if digit as u32 > 0xFFFF { -1 } else { __rjc_c_value(digit as i32, radix) };
        let next = if digit < 0 { None } else { value.checked_mul(i64::from(radix)).and_then(|value| value.checked_sub(i64::from(digit))) };
        match next {
            Some(next) if next >= least => value = next,
            _ => return Err(__rjc_n_fault(text, radix)),
        }
    }
    if negative {
        Ok(value)
    } else if value < -most {
        Err(__rjc_n_fault(text, radix))
    } else {
        Ok(-value)
    }
}

#[allow(dead_code)]
fn __rjc_n_int(text: &str) -> Result<i32, JavaFault> {
    __rjc_n_int_radix(text, 10)
}

#[allow(dead_code)]
fn __rjc_n_int_radix(text: &str, radix: i32) -> Result<i32, JavaFault> {
    __rjc_n_parse(text, radix, i64::from(i32::MIN), i64::from(i32::MAX)).map(|value| value as i32)
}

#[allow(dead_code)]
fn __rjc_n_long(text: &str) -> Result<i64, JavaFault> {
    __rjc_n_long_radix(text, 10)
}

#[allow(dead_code)]
fn __rjc_n_long_radix(text: &str, radix: i32) -> Result<i64, JavaFault> {
    __rjc_n_parse(text, radix, i64::MIN, i64::MAX)
}

#[allow(dead_code)]
fn __rjc_n_small(text: &str, radix: i32, least: i32, most: i32, name: &str) -> Result<i32, JavaFault> {
    let value = __rjc_n_int_radix(text, radix)?;
    if value < least || value > most {
        return Err(__rjc_thrown(RJC_TEXT_NUMBER, Some(&[&"Value out of range. Value:\"", &text, &"\" Radix:", &radix, &name])));
    }
    Ok(value)
}

#[allow(dead_code)]
fn __rjc_n_short(text: &str) -> Result<i16, JavaFault> {
    __rjc_n_small(text, 10, -32768, 32767, "").map(|value| value as i16)
}

#[allow(dead_code)]
fn __rjc_n_byte(text: &str) -> Result<i8, JavaFault> {
    __rjc_n_small(text, 10, -128, 127, "").map(|value| value as i8)
}

#[allow(dead_code)]
fn __rjc_n_boolean(text: &str) -> bool {
    text.eq_ignore_ascii_case("true")
}

/** The number that Double.parseDouble reads, as the text that Rust reads; None for no number. */
#[allow(dead_code)]
fn __rjc_n_decimal(text: &str) -> Result<&str, JavaFault> {
    let whole = __rjc_t_trim(text);
    if whole.is_empty() {
        return Err(__rjc_thrown(RJC_TEXT_NUMBER, Some(&[&"empty String"])));
    }
    let number = whole.trim_start_matches(['+', '-']);
    let fault = || __rjc_thrown(RJC_TEXT_NUMBER, Some(&[&"For input string: \"", &whole, &"\""]));
    if whole.len() - number.len() > 1 {
        return Err(fault());
    }
    if number == "NaN" || number == "Infinity" {
        return Ok(whole);
    }
    if number.starts_with("0x") || number.starts_with("0X") {
        panic!("native code reads no hexadecimal floating point number: {whole}");
    }
    let number = number.strip_suffix(['f', 'F', 'd', 'D']).unwrap_or(number);
    // Rust reads the same grammar, and besides it names that begin with a letter.
    if !number.starts_with(|c: char| c.is_ascii_digit() || c == '.') {
        return Err(fault());
    }
    Ok(&whole[..whole.len() - (whole.trim_start_matches(['+', '-']).len() - number.len())])
}

#[allow(dead_code)]
fn __rjc_n_double(text: &str) -> Result<f64, JavaFault> {
    let number = __rjc_n_decimal(text)?;
    number.parse().map_err(|_| __rjc_thrown(RJC_TEXT_NUMBER, Some(&[&"For input string: \"", &__rjc_t_trim(text), &"\""])))
}

#[allow(dead_code)]
fn __rjc_n_float(text: &str) -> Result<f32, JavaFault> {
    let number = __rjc_n_decimal(text)?;
    number.parse().map_err(|_| __rjc_thrown(RJC_TEXT_NUMBER, Some(&[&"For input string: \"", &__rjc_t_trim(text), &"\""])))
}

#[allow(dead_code)]
fn __rjc_n_shown(value: u64, radix: u32, negative: bool) -> String {
    let (mut digits, mut at, mut value) = ([0_u8; 65], 65, value);
    loop {
        at -= 1;
        let digit = (value % u64::from(radix)) as u8;
        digits[at] = if digit < 10 { 48 + digit } else { 87 + digit };
        value /= u64::from(radix);
        if value == 0 {
            break;
        }
    }
    if negative {
        at -= 1;
        digits[at] = b'-';
    }
    String::from_utf8_lossy(&digits[at..]).into_owned()
}

macro_rules! rjc_shown {
    ($($name:ident($number:ty as $unsigned:ty) $radix:literal;)*) => {$(
        #[allow(dead_code)]
        fn $name(value: $number) -> String { __rjc_n_shown(u64::from(value as $unsigned), $radix, false) }
    )*};
}
rjc_shown! {
    __rjc_n_hex(i32 as u32) 16; __rjc_n_octal(i32 as u32) 8; __rjc_n_binary(i32 as u32) 2; __rjc_n_unsigned(i32 as u32) 10;
    __rjc_n_hex_long(i64 as u64) 16; __rjc_n_octal_long(i64 as u64) 8; __rjc_n_binary_long(i64 as u64) 2; __rjc_n_unsigned_long(i64 as u64) 10;
}

#[allow(dead_code)]
fn __rjc_n_radix(value: i64, radix: i32) -> String {
    let radix = if (2..=36).contains(&radix) { radix as u32 } else { 10 };
    __rjc_n_shown(value.unsigned_abs(), radix, value < 0)
}

#[allow(dead_code)]
fn __rjc_n_radix_int(value: i32, radix: i32) -> String {
    __rjc_n_radix(i64::from(value), radix)
}
