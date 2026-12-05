use criterion::{criterion_group, criterion_main, Criterion};
use std::hint::black_box;

fn reused_vector_append_and_sum(c: &mut Criterion) {
    let mut values = Vec::with_capacity(256);
    let mut seed = 0_i32;
    c.bench_function("rust_vector_append_and_sum_256", |b| {
        b.iter(|| {
            let base = black_box(seed);
            seed = seed.wrapping_add(1);
            values.clear();
            for i in 0_i32..256 {
                values.push(base.wrapping_add(i));
            }
            black_box(values.iter().copied().fold(0_i32, i32::wrapping_add))
        })
    });
    c.bench_function("rust_vector_grow_and_sum_256", |b| {
        b.iter(|| {
            let base = black_box(seed);
            seed = seed.wrapping_add(1);
            let mut values = Vec::new();
            for i in 0_i32..256 {
                values.push(base.wrapping_add(i));
            }
            black_box(values.iter().copied().fold(0_i32, i32::wrapping_add))
        })
    });
    let mut source = [0_i32; 256];
    let mut bulk = Vec::with_capacity(256);
    c.bench_function("rust_vector_bulk_and_sum_256", |b| {
        b.iter(|| {
            let index = (seed as usize) & 255;
            seed = seed.wrapping_add(1);
            source[index] = source[index].wrapping_add(1);
            bulk.clear();
            bulk.extend_from_slice(black_box(&source));
            black_box(bulk.iter().copied().fold(0_i32, i32::wrapping_add))
        })
    });
}

criterion_group!(benches, reused_vector_append_and_sum);
criterion_main!(benches);
