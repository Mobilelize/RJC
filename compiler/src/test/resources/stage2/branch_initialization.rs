fn main() {
    let value;
    if std::env::args().len() > 1 {
        value = Box::new(1);
    } else {
        value = Box::new(2);
    }
    assert!(*value > 0);
}
