//! RjcResult, the result of a checked export, and how a JavaFault becomes a status and a value. The RJC_STATUS_ constants
//! are written before it from dev.rjc.runtime.bridge.NativeSignature, their one definition (RustSources.statuses).

#[repr(C)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct RjcResult {
    pub value: i64,
    pub status: i64,
}

#[allow(dead_code)]
impl RjcResult {
    fn ok(value: i64) -> Self {
        RjcResult { value, status: RJC_STATUS_OK }
    }

    fn fault(fault: JavaFault) -> Self {
        match fault {
            JavaFault::DivideByZero => RjcResult { value: 0, status: RJC_STATUS_DIVIDE_BY_ZERO },
            JavaFault::IndexOutOfBounds(index, length) => {
                RjcResult { value: (i64::from(length as u32) << 32) | i64::from(index as u32), status: RJC_STATUS_INDEX_OUT_OF_BOUNDS }
            }
            JavaFault::NegativeArraySize(size) => RjcResult { value: i64::from(size), status: RJC_STATUS_NEGATIVE_ARRAY_SIZE },
            JavaFault::OutOfMemory(bytes) => RjcResult { value: bytes, status: RJC_STATUS_OUT_OF_MEMORY },
            JavaFault::Overflow(kind) => RjcResult { value: kind, status: RJC_STATUS_OVERFLOW },
            JavaFault::Panic => RjcResult { value: 0, status: RJC_STATUS_PANIC },
            JavaFault::StringIndexOutOfBounds(index, length, latin) => RjcResult {
                value: (i64::from(latin) << 63) | (i64::from(length as u32) << 32) | i64::from(index as u32),
                status: RJC_STATUS_STRING_INDEX_OUT_OF_BOUNDS,
            },
            // The one status with more in it: the length and the number of arguments (NativeSignature).
            JavaFault::StringRangeOutOfBounds(begin, end, length, tail) => RjcResult {
                value: (i64::from(end as u32) << 32) | i64::from(begin as u32),
                status: (i64::from(length as u32) << 32) | (i64::from(tail) << 8) | RJC_STATUS_STRING_RANGE_OUT_OF_BOUNDS,
            },
        }
    }
}
