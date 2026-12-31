impl RjcCross for RjcText {
    fn cross_put(&self, out: &mut Vec<i8>) {
        (self.0.len() as i32).cross_put(out);
        __rjc_cross_raw(out, self.0.as_bytes());
    }
    fn cross_take(input: &mut &[i8]) -> Self {
        RjcText::from(String::cross_take(input).as_str())
    }
}
