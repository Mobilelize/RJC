mod kernels;

use std::time::Instant;

fn batch(values: &mut [i32], iterations: usize) -> i64 {
    let mut checksum = 0_i64;
    for i in 0..iterations {
        let index = i & (values.len() - 1);
        values[index] ^= (i + 1) as i32;
        checksum += i64::from(kernels::rjc_sum(std::hint::black_box(&*values)));
    }
    checksum
}

fn main() {
    assert_eq!(kernels::rjc_sum(&[]), 0);
    assert_eq!(kernels::rjc_sum(&[i32::MAX, 1]), i32::MIN);
    assert_eq!(kernels::rjc_sum(&[i32::MIN, -1]), i32::MAX);
    assert_eq!(kernels::rjc_sum(&[4, -9, 2]), -3);
    let mut arguments = std::env::args().skip(1);
    let size: usize = arguments.next().map_or(16_384, |size| size.parse().unwrap());
    let iterations: usize = arguments.next().map_or(10_000, |count| count.parse().unwrap());
    assert!(size.is_power_of_two() && iterations > 0);
    let mut values = vec![0; size];
    let mut state = 0x12345678_u32;
    for value in &mut values {
        state ^= state << 13;
        state ^= state >> 17;
        state ^= state << 5;
        *value = state as i32;
    }
    for _ in 0..5 {
        std::hint::black_box(batch(&mut values, iterations));
    }
    for _ in 0..7 {
        let start = Instant::now();
        let checksum = batch(&mut values, iterations);
        let ns_per_element = start.elapsed().as_nanos() as f64 / (iterations * values.len()) as f64;
        println!("checksum={checksum} ns/element={ns_per_element:.3}");
    }
}
