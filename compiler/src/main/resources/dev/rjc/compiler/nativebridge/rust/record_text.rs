//! The String of a record. Appended by RustKernelEmitter when a record has one.

/** An unchangeable text that all copies of a record share, also those on other threads. */
#[allow(dead_code)]
#[derive(Clone, PartialEq, Eq, Hash)]
struct RjcText(std::sync::Arc<str>);

#[allow(dead_code)]
impl RjcText {
    #[inline]
    fn view(&self) -> &str {
        &self.0
    }
}

impl Default for RjcText {
    fn default() -> Self {
        RjcText(std::sync::Arc::from(""))
    }
}

impl From<&str> for RjcText {
    #[inline]
    fn from(text: &str) -> Self {
        RjcText(std::sync::Arc::from(text))
    }
}

impl std::fmt::Debug for RjcText {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        self.0.fmt(f)
    }
}
