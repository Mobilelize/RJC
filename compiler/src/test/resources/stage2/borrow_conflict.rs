fn main() {
    let mut values = vec![1];
    let shared = &values;
    let exclusive = &mut values;
    println!("{} {}", shared[0], exclusive[0]);
}
