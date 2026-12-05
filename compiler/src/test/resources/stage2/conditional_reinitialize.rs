fn main() {
    let mut value = Box::new(1);
    let previous = value;
    if std::env::args().len() > 1 {
        value = Box::new(2);
    }
    drop(previous);
    drop(value);
}
