use std::mem::size_of;
use std::num::NonZeroI32;

enum Failure {
    Even,
}

fn main() {
    println!("Result<i32, Failure>: {} bytes", size_of::<Result<i32, Failure>>());
    println!("Option<i32>: {} bytes", size_of::<Option<i32>>());
    println!("Option<NonZeroI32>: {} bytes", size_of::<Option<NonZeroI32>>());

    let checksum: i64 = (1000..1_001_000)
        .map(|input: i32| {
            let outcome = if input & 1 != 0 { Ok(input) } else { Err(Failure::Even) };
            match std::hint::black_box(outcome) {
                Ok(value) => i64::from(value),
                Err(Failure::Even) => -1,
            }
        })
        .sum();
    println!("checksum={checksum}");
}
