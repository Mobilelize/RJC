//! Regular expressions that the compiler has read (JavaRegex): the steps of a pattern, and a search that goes back as Java's does.
//! Appended by JavaTexts.

#[allow(dead_code)]
#[derive(Clone, Copy)]
enum RjcStep {
    /** One character. */
    Char(char),
    /** One character in, or not in, the ranges. */
    In(&'static [(u32, u32)], bool),
    /** Goes on at the first step, and later at the second when that fails. */
    Try(usize, usize),
    Go(usize),
    /** Remembers the place in the text. */
    Save(usize),
    Start,
    End,
    /** The end, or before the line break at the end. */
    LastLine,
    /** Whether a word begins or ends here is this. */
    Word(bool),
    Done,
}

#[allow(dead_code)]
fn __rjc_r_word(c: Option<char>) -> bool {
    c.is_some_and(|c| c == '_' || c.is_ascii_alphanumeric())
}

/** The places of the groups of the first match at or after a byte; whole: the match is all of the text. */
#[allow(dead_code)]
fn __rjc_r_match(steps: &[RjcStep], slots: usize, text: &str, from: usize, whole: bool) -> Option<Vec<usize>> {
    let mut start = from;
    let (mut places, mut back) = (vec![usize::MAX; slots], Vec::new());
    // A text that begins with this character or these: the search goes on at the next one.
    let first = steps.iter().find(|step| !matches!(step, RjcStep::Save(_)));
    loop {
        if !whole {
            start += match first {
                Some(RjcStep::Char(c)) => text[start..].find(*c)?,
                Some(RjcStep::In(ranges, inside)) => {
                    text[start..].find(|c| ranges.iter().any(|(first, last)| (*first..=*last).contains(&(c as u32))) == *inside)?
                }
                _ => 0,
            };
        }
        if __rjc_r_at(steps, text, start, whole, &mut places, &mut back) {
            return Some(places);
        }
        if whole {
            return None;
        }
        start += text[start..].chars().next()?.len_utf8();
    }
}

#[allow(dead_code)]
fn __rjc_r_at(
    steps: &[RjcStep],
    text: &str,
    start: usize,
    whole: bool,
    places: &mut [usize],
    back: &mut Vec<(usize, usize, bool)>,
) -> bool {
    places.fill(usize::MAX);
    // Where to go on when a way fails: a step and a place, or a slot and what it held.
    back.clear();
    let (mut step, mut at) = (0, start);
    loop {
        let next = text[at..].chars().next();
        let goes = match steps[step] {
            RjcStep::Char(c) => {
                at += if next == Some(c) { c.len_utf8() } else { 0 };
                next == Some(c)
            }
            RjcStep::In(ranges, inside) => match next {
                Some(c) if ranges.iter().any(|(first, last)| (*first..=*last).contains(&(c as u32))) == inside => {
                    at += c.len_utf8();
                    true
                }
                _ => false,
            },
            RjcStep::Try(first, second) => {
                back.push((second, at, true));
                step = first;
                continue;
            }
            RjcStep::Go(to) => {
                step = to;
                continue;
            }
            RjcStep::Save(slot) => {
                back.push((slot, places[slot], false));
                places[slot] = at;
                true
            }
            RjcStep::Start => at == 0,
            RjcStep::End => at == text.len(),
            RjcStep::LastLine => {
                matches!(&text[at..], "" | "\n" | "\r" | "\r\n" | "\u{85}" | "\u{2028}" | "\u{2029}")
                    && !(&text[at..] == "\n" && text[..at].ends_with('\r'))
            }
            RjcStep::Word(wanted) => (__rjc_r_word(text[..at].chars().next_back()) != __rjc_r_word(next)) == wanted,
            RjcStep::Done => {
                if !whole || at == text.len() {
                    places[0] = start;
                    places[1] = at;
                    return true;
                }
                false
            }
        };
        if goes {
            step += 1;
            continue;
        }
        loop {
            let Some((to, place, way)) = back.pop() else { return false };
            if way {
                (step, at) = (to, place);
                break;
            }
            places[to] = place;
        }
    }
}

/** Whether the pattern matches nothing between two characters of a pair. */
#[allow(dead_code)]
fn __rjc_r_empty(steps: &[RjcStep], slots: usize) -> bool {
    let mut places = vec![usize::MAX; slots];
    __rjc_r_at(steps, "\u{10FFFF}\u{10FFFF}", 4, false, &mut places, &mut Vec::new()) && places[1] == 4
}

/** The matches of a text one after the other: after an empty one the search goes on one character later. */
#[allow(dead_code)]
fn __rjc_r_each(
    steps: &[RjcStep],
    slots: usize,
    text: &str,
    mut found: impl FnMut(&[usize]) -> Result<bool, JavaFault>,
) -> Result<(), JavaFault> {
    let mut from = 0;
    while let Some(places) = __rjc_r_match(steps, slots, text, from, false) {
        if !found(&places)? {
            break;
        }
        from = places[1];
        if places[0] == places[1] {
            match text[from..].chars().next() {
                Some(c) => {
                    // Java goes on between the halves of a pair, where only an empty match is possible.
                    if c as u32 > 0xFFFF && __rjc_r_empty(steps, slots) {
                        __rjc_half_character(c.encode_utf16(&mut [0; 2])[0]);
                    }
                    from += c.len_utf8();
                }
                None => break,
            }
        }
    }
    Ok(())
}

#[allow(dead_code)]
fn __rjc_r_replace(steps: &[RjcStep], slots: usize, groups: usize, text: &str, new: &str, all: bool) -> Result<String, JavaFault> {
    let (mut made, mut done) = (String::new(), 0);
    __rjc_r_each(steps, slots, text, |places| {
        made.push_str(&text[done..places[0]]);
        done = places[1];
        let mut rest = new.chars().peekable();
        while let Some(c) = rest.next() {
            match c {
                '\\' => {
                    made.push(rest.next().ok_or_else(|| __rjc_thrown(RJC_TEXT_ARGUMENT, Some(&[&"character to be escaped is missing"])))?)
                }
                '$' => {
                    let digit = |c: Option<&char>| c.and_then(|c| c.to_digit(10)).map(|digit| digit as usize);
                    let Some(mut group) = digit(rest.peek()) else {
                        let message = if rest.peek().is_none() {
                            "Illegal group reference: group index is missing"
                        } else {
                            "Illegal group reference"
                        };
                        return Err(__rjc_thrown(RJC_TEXT_ARGUMENT, Some(&[&message])));
                    };
                    rest.next();
                    if group > groups {
                        return Err(__rjc_thrown(RJC_TEXT_BOUNDS, Some(&[&"No group ", &(group as i32)])));
                    }
                    while let Some(more) = digit(rest.peek()).map(|digit| group * 10 + digit).filter(|more| *more <= groups) {
                        group = more;
                        rest.next();
                    }
                    if places[group * 2] != usize::MAX && places[group * 2 + 1] != usize::MAX {
                        made.push_str(&text[places[group * 2]..places[group * 2 + 1]]);
                    }
                }
                c => made.push(c),
            }
        }
        Ok(all)
    })?;
    made.push_str(&text[done..]);
    Ok(made)
}
