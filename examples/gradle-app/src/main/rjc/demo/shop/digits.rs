pub fn of(code: &str) -> impl Iterator<Item = u32> + '_ {
    code.chars().filter_map(|c| c.to_digit(10))
}
