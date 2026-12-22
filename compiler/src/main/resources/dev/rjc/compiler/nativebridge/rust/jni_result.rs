//! Turns the result of a checked export into a Java exception through JNI. Appended when an export is checked
//! (JniBoundary.rust); uses the RJC_STATUS_ constants of result.rs.

// Safety: env is the JNI environment the JVM passed to the native method that is running.
// Entries 6 and 14 of its table are FindClass and ThrowNew (JNI specification).
unsafe fn __rjc_jni_throw(env: RjcJniEnv, class: &str, message: Option<String>) {
    let find: unsafe extern "system" fn(RjcJniEnv, *const core::ffi::c_char) -> *mut core::ffi::c_void =
        unsafe { core::mem::transmute((**env)[6]) };
    let throw: unsafe extern "system" fn(RjcJniEnv, *mut core::ffi::c_void, *const core::ffi::c_char) -> i32 =
        unsafe { core::mem::transmute((**env)[14]) };
    let class = std::ffi::CString::new(class).unwrap_or_default();
    // Without a message the exception has none, as when the JVM gives none.
    let message = message.map(|text| std::ffi::CString::new(text).unwrap_or_default());
    // When the class is not found, the JVM has already made NoClassDefFoundError pending.
    let found = unsafe { find(env, class.as_ptr()) };
    if !found.is_null() {
        unsafe { throw(env, found, message.as_ref().map_or(core::ptr::null(), |text| text.as_ptr())) };
    }
}

// The exception class and message match what this JVM produces for the same Java operation.
unsafe fn __rjc_jni_result(env: RjcJniEnv, result: RjcResult) -> i64 {
    if result.status == RJC_STATUS_OK {
        return result.value;
    }
    let style = RJC_JNI_STYLE.load(core::sync::atomic::Ordering::Relaxed);
    let (class, message) = match result.status {
        RJC_STATUS_DIVIDE_BY_ZERO => ("java/lang/ArithmeticException", Some(String::from("/ by zero"))),
        RJC_STATUS_INDEX_OUT_OF_BOUNDS => (
            "java/lang/ArrayIndexOutOfBoundsException",
            Some(if style & 1 != 0 {
                (result.value as i32).to_string()
            } else {
                format!("Index {} out of bounds for length {}", result.value as i32, ((result.value as u64) >> 32) as i32)
            }),
        ),
        RJC_STATUS_NEGATIVE_ARRAY_SIZE => {
            ("java/lang/NegativeArraySizeException", if style & 2 != 0 { None } else { Some(result.value.to_string()) })
        }
        RJC_STATUS_OUT_OF_MEMORY => (
            "java/lang/OutOfMemoryError",
            Some(if result.value < 0 {
                String::from("RJC native allocation failed")
            } else {
                format!("RJC native allocation failed for {} bytes", result.value)
            }),
        ),
        RJC_STATUS_OVERFLOW => (
            "java/lang/ArithmeticException",
            Some(String::from(match result.value {
                0 => "integer overflow",
                1 => "long overflow",
                2 => "Overflow to represent absolute value of Integer.MIN_VALUE",
                _ => "Overflow to represent absolute value of Long.MIN_VALUE",
            })),
        ),
        RJC_STATUS_PANIC => ("dev/rjc/rust/Panic", Some(String::from("a Rust library function panicked in native code"))),
        RJC_STATUS_STRING_INDEX_OUT_OF_BOUNDS => (
            "java/lang/StringIndexOutOfBoundsException",
            Some({
                // The forms of JvmFaults.STRING_FORMS, in its order.
                let (index, length) = (result.value as i32, ((result.value as u64) >> 32) as i32 & i32::MAX);
                let shift = if result.value < 0 { 2 } else { 4 };
                match (style >> shift) & 3 {
                    1 => format!("String index out of range: {index}"),
                    2 => format!("index {index},length {length}"),
                    3 => format!("index {index}, length {length}"),
                    _ => format!("Index {index} out of bounds for length {length}"),
                }
            }),
        ),
        // The one status with more in it (NativeSignature.STATUS_STRING_RANGE_OUT_OF_BOUNDS).
        status if status & 0xff == RJC_STATUS_STRING_RANGE_OUT_OF_BOUNDS && status & 0xffff_fe00 == 0 => (
            "java/lang/StringIndexOutOfBoundsException",
            Some({
                let (begin, end, length) = (result.value as i32, (result.value >> 32) as i32, (status >> 32) as i32);
                let tail = status & 0x100 != 0;
                // The forms of JvmFaults.RANGE_FORMS, in its order.
                match (style >> if tail { 8 } else { 6 }) & 3 {
                    1 => format!(
                        "String index out of range: {}",
                        if begin < 0 {
                            begin
                        } else if end > length {
                            end
                        } else {
                            end - begin
                        }
                    ),
                    2 => format!("begin {begin}, end {end}, length {length}"),
                    _ => format!("Range [{begin}, {end}) out of bounds for length {length}"),
                }
            }),
        ),
        other => ("java/lang/IllegalStateException", Some(format!("unknown RJC native result status {other}"))),
    };
    unsafe { __rjc_jni_throw(env, class, message) };
    0
}
