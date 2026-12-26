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
            JavaFault::Other(value, status) => RjcResult { value, status },
            JavaFault::Java => RjcResult { value: 0, status: RJC_STATUS_JAVA },
            JavaFault::StringIndexOutOfBounds(index, length, latin) => RjcResult {
                value: (i64::from(latin) << 63) | (i64::from(length as u32) << 32) | i64::from(index as u32),
                status: RJC_STATUS_STRING_INDEX_OUT_OF_BOUNDS,
            },
            // More in the status: the length and the number of arguments (NativeSignature).
            JavaFault::StringRangeOutOfBounds(begin, end, length, tail) => RjcResult {
                value: (i64::from(end as u32) << 32) | i64::from(begin as u32),
                status: (i64::from(length as u32) << 32) | (i64::from(tail) << 8) | RJC_STATUS_STRING_RANGE_OUT_OF_BOUNDS,
            },
            // The message is read before the thread runs native code again (NativeSignature.STATUS_THROWN).
            JavaFault::Thrown(kind, said) => {
                let (address, length) = if kind == RJC_KIND_PANIC {
                    // UTF-8, as Rust has it.
                    __rjc_last_panic(|text| (text.as_ptr() as i64, text.len()))
                } else if said {
                    RJC_THROWN.with(|slot| (slot.borrow().as_ptr() as i64, slot.borrow().len()))
                } else {
                    (0, 0)
                };
                RjcResult {
                    value: address,
                    status: ((length as i64) << 32) | (i64::from(said) << 16) | (i64::from(kind) << 8) | RJC_STATUS_THROWN,
                }
            }
        }
    }
}
