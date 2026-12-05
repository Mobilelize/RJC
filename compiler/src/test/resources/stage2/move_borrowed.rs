fn main() {
    let first = Box::new(17);
    let borrowed = &first;
    let moved = first;
    println!("{}", borrowed);
    drop(moved);
}
