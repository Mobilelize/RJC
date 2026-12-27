//! The message of the exception that a fault becomes, as this JVM writes it for the same Java operation. Appended where
//! JNI throws it, and with try_catch.rs, whose getMessage() reads it. The foreign-function binding makes it in Java
//! (PackagedNative.fault): it runs on Java 22 and later only, whose forms are those of style 0.

#[allow(dead_code)]
fn __rjc_fault_text(result: RjcResult) -> Option<String> {
    let style = RJC_JNI_STYLE.load(core::sync::atomic::Ordering::Relaxed);
    match result.status {
        RJC_STATUS_DIVIDE_BY_ZERO => Some(String::from("/ by zero")),
        RJC_STATUS_INDEX_OUT_OF_BOUNDS => Some(if style & 1 != 0 {
            (result.value as i32).to_string()
        } else {
            format!("Index {} out of bounds for length {}", result.value as i32, ((result.value as u64) >> 32) as i32)
        }),
        RJC_STATUS_NEGATIVE_ARRAY_SIZE => {
            if style & 2 != 0 {
                None
            } else {
                Some(result.value.to_string())
            }
        }
        RJC_STATUS_OUT_OF_MEMORY => Some(if result.value < 0 {
            String::from("RJC native allocation failed")
        } else {
            format!("RJC native allocation failed for {} bytes", result.value)
        }),
        RJC_STATUS_OVERFLOW => Some(String::from(match result.value {
            0 => "integer overflow",
            1 => "long overflow",
            2 => "Overflow to represent absolute value of Integer.MIN_VALUE",
            _ => "Overflow to represent absolute value of Long.MIN_VALUE",
        })),
        RJC_STATUS_PANIC => Some(String::from("a Rust library function panicked in native code")),
        RJC_STATUS_STRING_INDEX_OUT_OF_BOUNDS => Some({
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
        // More in the status (NativeSignature.STATUS_STRING_RANGE_OUT_OF_BOUNDS).
        status if status & 0xff == RJC_STATUS_STRING_RANGE_OUT_OF_BOUNDS && status & 0xffff_fe00 == 0 => Some({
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
        other => Some(format!("unknown RJC native result status {other}")),
    }
}
