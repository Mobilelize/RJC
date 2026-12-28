//! String[] in native code: a Vec in which null is None. Appended by JavaTexts.

type RjcTexts = Vec<RjcBox<String>>;

/** The String at an index, for a use of it: null is Java's NullPointerException. */
#[allow(dead_code)]
#[inline]
fn __rjc_texts_get(texts: &RjcTexts, index: i32) -> Result<&str, JavaFault> {
    match texts.get(index as usize) {
        Some(Some(text)) => Ok(text),
        Some(None) => Err(__rjc_thrown(10, None)),
        None => Err(JavaFault::IndexOutOfBounds(index, texts.len() as i32)),
    }
}

#[allow(dead_code)]
fn __rjc_texts_box(texts: &RjcTexts, index: i32) -> Result<RjcBox<String>, JavaFault> {
    texts.get(index as usize).cloned().ok_or(JavaFault::IndexOutOfBounds(index, texts.len() as i32))
}

#[allow(dead_code)]
fn __rjc_texts_put(texts: &mut RjcTexts, index: i32, text: RjcBox<String>) -> Result<(), JavaFault> {
    let length = texts.len() as i32;
    *texts.get_mut(index as usize).ok_or(JavaFault::IndexOutOfBounds(index, length))? = text;
    Ok(())
}

#[allow(dead_code)]
fn __rjc_texts_new(length: i32) -> Result<RjcTexts, JavaFault> {
    __rjc_new_items(length)
}

#[allow(dead_code)]
#[inline]
fn __rjc_texts_length(texts: &RjcTexts) -> i32 {
    texts.len() as i32
}

/** String.join(between, array). */
#[allow(dead_code)]
fn __rjc_texts_join(between: &str, texts: &RjcTexts) -> String {
    let mut made = String::new();
    for (index, text) in texts.iter().enumerate() {
        if index > 0 {
            made.push_str(between);
        }
        made.push_str(text.as_deref().unwrap_or("null"));
    }
    made
}

/** String.join(between, collection). */
#[allow(dead_code)]
fn __rjc_texts_join_all(between: &str, texts: &impl RjcSource<String>) -> String {
    let mut made = String::new();
    let mut first = true;
    texts.each(|text| {
        if !first {
            made.push_str(between);
        }
        first = false;
        made.push_str(text);
    });
    made
}
