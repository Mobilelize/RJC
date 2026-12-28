//! String.split with a pattern that the compiler has read. Appended by JavaTexts.

#[allow(dead_code)]
fn __rjc_r_split(steps: &[RjcStep], slots: usize, text: &str, limit: i32) -> Result<RjcTexts, JavaFault> {
    let (mut parts, mut done): (RjcTexts, _) = (Vec::new(), 0);
    let mut matched = false;
    __rjc_r_each(steps, slots, text, |places| {
        if limit > 0 && parts.len() as i32 >= limit - 1 {
            return Ok(false);
        }
        matched = true;
        // No empty text before an empty match at the start.
        if places[1] > 0 {
            parts.push(Some(text[done..places[0]].into()));
            done = places[1];
        }
        Ok(true)
    })?;
    Ok(__rjc_t_parts(text, parts, done, matched, limit))
}

/** The rest behind the last match, and without a limit no empty texts at the end. */
#[allow(dead_code)]
fn __rjc_t_parts(text: &str, mut parts: RjcTexts, done: usize, matched: bool, limit: i32) -> RjcTexts {
    if !matched || done == 0 && parts.is_empty() {
        return vec![Some(text.into())];
    }
    parts.push(Some(text[done..].into()));
    if limit == 0 {
        while parts.last().is_some_and(|part| part.as_deref() == Some("")) {
            parts.pop();
        }
    }
    parts
}

/** split with a pattern that is a plain text. */
#[allow(dead_code)]
fn __rjc_t_split(text: &str, between: &str, limit: i32) -> RjcTexts {
    let (mut parts, mut done): (RjcTexts, _) = (Vec::new(), 0);
    let most = if limit <= 0 { usize::MAX } else { limit as usize - 1 };
    if let [only] = between.as_bytes() {
        // The parts are short as a rule: a plain loop finds the next place sooner than a search that has to be set up.
        for (at, byte) in text.bytes().enumerate() {
            if byte == *only {
                if parts.len() >= most {
                    break;
                }
                parts.push(Some(text[done..at].into()));
                done = at + 1;
            }
        }
    } else {
        for (at, _) in text.match_indices(between).take(most) {
            parts.push(Some(text[done..at].into()));
            done = at + between.len();
        }
    }
    let matched = !parts.is_empty();
    __rjc_t_parts(text, parts, done, matched, limit)
}
