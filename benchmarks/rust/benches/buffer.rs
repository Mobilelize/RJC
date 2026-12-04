use criterion::{criterion_group, criterion_main, Criterion};
use std::hint::black_box;

fn reused_integer_array(c: &mut Criterion) {
    let mut buffer = vec![0_i32; 256];
    let mut index = 0_usize;
    c.bench_function("rust_reused_array_read_modify_write", |b| {
        b.iter(|| {
            let element = index & 255;
            let value = buffer[element].wrapping_add(1);
            buffer[element] = value;
            index = index.wrapping_add(1);
            black_box(value)
        })
    });
}

criterion_group!(benches, reused_integer_array);
criterion_main!(benches);
