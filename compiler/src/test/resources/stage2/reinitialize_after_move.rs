fn main() {
    let mut value = Box::new(1);
    let previous = value;
    value = Box::new(2);
    assert_eq!(*previous + *value, 3);
}
