fn main() {
    let mut value = 0;
    let parent = &mut value;
    let child = &*parent;
    *parent = 1;
    println!("{child}");
}
