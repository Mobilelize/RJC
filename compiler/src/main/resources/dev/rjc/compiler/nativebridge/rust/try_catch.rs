//! Java's try, catch and finally. The body is a closure, whose panics __rjc_guard turns into faults; what leaves it is a
//! value, which the statement after it acts on. Appended by RustKernelEmitter when a method has a try.

/** How the body of a try ended without a fault. */
#[allow(dead_code)]
enum RjcFlow<T> {
    /// At its end.
    Next,
    Return(T),
    /// With a break or continue that leaves the try, to the label of this number.
    Break(i32),
}

/** The classes of an exception, as bits: the position in dev.rjc.runtime.bridge.Thrown, and bit 30 for OutOfMemoryError. */
#[allow(dead_code)]
#[cold]
fn __rjc_fault_class(fault: &JavaFault) -> u32 {
    match fault {
        JavaFault::Thrown(kind, _) => 1 << kind,
        JavaFault::IndexOutOfBounds(..) => 1 << 5,
        JavaFault::StringIndexOutOfBounds(..) | JavaFault::StringRangeOutOfBounds(..) => 1 << 6,
        JavaFault::NegativeArraySize(_) => 1 << 7,
        JavaFault::DivideByZero | JavaFault::Overflow(_) => 1 << 8,
        JavaFault::Panic => 1 << RJC_KIND_PANIC,
        JavaFault::OutOfMemory(_) => 1 << 30,
        // The compiler refuses a try around code that can end with one of these: only the JVM knows their class.
        JavaFault::Other(..) | JavaFault::Java => 0,
    }
}

/** An exception that was caught, or that waits for a finally: with its message, whose place another exception may need. */
#[allow(dead_code)]
struct RjcCaught {
    fault: JavaFault,
    message: Option<Vec<u16>>,
    panicked: Option<Box<dyn std::any::Any + Send>>,
}

#[allow(dead_code)]
impl RjcCaught {
    #[cold]
    fn of(fault: JavaFault) -> RjcCaught {
        let mut caught = RjcCaught { fault, message: None, panicked: None };
        match fault {
            JavaFault::Thrown(RJC_KIND_PANIC, true) => caught.panicked = RJC_PANICKED.take(),
            JavaFault::Thrown(_, true) => caught.message = Some(RJC_THROWN.take()),
            _ => {}
        }
        caught
    }

    /// The same exception, thrown again. It keeps its message: a catch around may give it on while this one is still read.
    #[cold]
    fn again(&self) -> JavaFault {
        if let Some(message) = &self.message {
            RJC_THROWN.set(message.clone());
        }
        if let Some(text) = self.panicked.as_deref().and_then(__rjc_panic_text) {
            RJC_PANICKED.set(Some(Box::new(text.to_string())));
        }
        self.fault
    }
}

/** getMessage() of an exception. */
#[allow(dead_code)]
fn __rjc_caught_message(caught: &RjcCaught) -> Result<String, JavaFault> {
    if let Some(text) = caught.panicked.as_deref().and_then(__rjc_panic_text) {
        return Ok(text.to_string());
    }
    let text = match (&caught.message, caught.fault) {
        (Some(units), _) => match String::from_utf16(units) {
            Ok(text) => Some(text),
            Err(_) => panic!("the message of this exception holds half of a surrogate pair, which no text of native code can"),
        },
        (None, JavaFault::Thrown(..)) => None,
        (None, fault) => __rjc_fault_text(RjcResult::fault(fault)),
    };
    match text {
        Some(text) => Ok(text),
        None => panic!("this exception has no message, and a String in native code is never null"),
    }
}
