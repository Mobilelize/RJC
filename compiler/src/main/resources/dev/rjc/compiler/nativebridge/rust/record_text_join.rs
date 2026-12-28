//! The String of a record in a joined text. Appended by RustKernelEmitter.

impl RjcJoined for RjcText {
    fn most(&self) -> usize {
        self.0.len()
    }
    fn join(&self, text: &mut String) {
        text.push_str(&self.0);
    }
}
