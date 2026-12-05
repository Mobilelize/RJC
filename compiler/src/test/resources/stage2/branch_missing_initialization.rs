fn main() {
    let value;
    if std::env::args().len() > 1 {
        value = Box::new(1);
    }
    drop(value);
}
