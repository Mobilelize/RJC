//! The slot of a String or array result and its take export (rjc_text_take). Appended by RustKernelEmitter when a
//! method returns a String or an array (RustRegionSource.TEXT).

// The UTF-8 of the String a native method returned, or the bytes of its array, until the
// binding takes them. The export returns the length; the binding then calls rjc_text_take
// on the same thread, before any other native method of the library can run there.
thread_local! {
    static __RJC_TEXT: core::cell::RefCell<Vec<u8>> = const { core::cell::RefCell::new(Vec::new()) };
}

#[allow(dead_code)]
fn __rjc_text_put(text: String) -> i64 {
    let length = text.len() as i64;
    __RJC_TEXT.with(|slot| *slot.borrow_mut() = text.into_bytes());
    length
}

/// A Java primitive (an integer, a char, a float or a boolean), the element of an array result.
///
/// # Safety
///
/// Implemented only for types without padding, every byte of whose values is initialized.
unsafe trait RjcPrimitive: Copy {}
unsafe impl RjcPrimitive for i8 {}
unsafe impl RjcPrimitive for u8 {}
unsafe impl RjcPrimitive for i16 {}
unsafe impl RjcPrimitive for u16 {}
unsafe impl RjcPrimitive for i32 {}
unsafe impl RjcPrimitive for i64 {}
unsafe impl RjcPrimitive for f32 {}
unsafe impl RjcPrimitive for f64 {}
unsafe impl RjcPrimitive for bool {}

/** The elements of an array result, as their bytes in the machine's order; returns how many there are. */
#[allow(dead_code)]
fn __rjc_array_put<T: RjcPrimitive>(values: Vec<T>) -> i64 {
    let count = values.len() as i64;
    // Safety: T is RjcPrimitive: every byte of the elements is initialized.
    let bytes = unsafe { core::slice::from_raw_parts(values.as_ptr().cast::<u8>(), core::mem::size_of_val(values.as_slice())) };
    __RJC_TEXT.with(|slot| *slot.borrow_mut() = bytes.to_vec());
    count
}

/** The elements of an array of records, each as the bytes of its primitives; returns how many bytes there are. */
#[allow(dead_code)]
fn __rjc_items_put<T>(items: Vec<T>, size: usize, put: impl Fn(&T, &mut Vec<u8>)) -> i64 {
    let mut out = Vec::<u8>::with_capacity(items.len() * size);
    for item in &items {
        put(item, &mut out);
    }
    let count = out.len() as i64;
    __RJC_TEXT.with(|slot| *slot.borrow_mut() = out);
    count
}

/** An array of arrays: the number of rows, then for each row its length and its elements; returns how many bytes there are. */
#[allow(dead_code)]
fn __rjc_rows_put<T>(rows: Vec<Vec<T>>, size: usize, put: impl Fn(&T, &mut Vec<u8>)) -> i64 {
    let mut out = Vec::<u8>::with_capacity(4 + rows.iter().map(|row| 4 + row.len() * size).sum::<usize>());
    out.extend_from_slice(&(rows.len() as i32).to_ne_bytes());
    for row in &rows {
        out.extend_from_slice(&(row.len() as i32).to_ne_bytes());
        for item in row {
            put(item, &mut out);
        }
    }
    let count = out.len() as i64;
    __RJC_TEXT.with(|slot| *slot.borrow_mut() = out);
    count
}

/// Copies the waiting UTF-8 to dest, at most len bytes, and frees it. Returns the bytes copied.
///
/// # Safety
///
/// dest is memory for len bytes that nothing else uses during the call; the binding passes such memory.
#[no_mangle]
pub unsafe extern "C" fn rjc_text_take(dest: *mut u8, len: i64) -> i64 {
    let bytes = __RJC_TEXT.with(|slot| core::mem::take(&mut *slot.borrow_mut()));
    let count = bytes.len().min(len.max(0) as usize);
    if count > 0 {
        unsafe { core::ptr::copy_nonoverlapping(bytes.as_ptr(), dest, count) };
    }
    count as i64
}
