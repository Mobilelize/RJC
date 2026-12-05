fn main() {
    let mut values = vec![1];
    let shared = &values;
    println!("{}", shared[0]);
    let exclusive = &mut values;
    exclusive[0] = 2;
    println!("{}", exclusive[0]);
}
