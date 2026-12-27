//! The style of this JVM's messages. Appended once, with the JNI boundary or with fault_text.rs (RustSources.style).

// How this JVM words a bad array index, a negative array size and a bad String index (JvmFaults.style
// of the runtime): bit 0 for the index alone, bit 1 for no message, bits 2-3 and 4-5 for the form of a
// String index in Latin-1 text and in other text, bits 6-7 and 8-9 for the form of a bad range of substring with two
// arguments and with one. The binding class says it once.
#[allow(dead_code)]
static RJC_JNI_STYLE: core::sync::atomic::AtomicI64 = core::sync::atomic::AtomicI64::new(0);
