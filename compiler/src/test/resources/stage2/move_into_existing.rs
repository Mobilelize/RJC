fn main() {
    let mut first = Box::new(17);
    let saved = first;
    let second = Box::new(31);
    first = second;
    assert_eq!(*saved + *first, 48);
}
