# benchmarks

Gradle has separate JMH and Cargo tasks. JMH sources live in `src/jmh/java`; Rust
Criterion sources live under `rust/`. Run `gradlew :benchmarks:jmh` or
`gradlew :benchmarks:cargoBench`. The current sample compares repeated integer
read/modify/write on rotating slots in a reused Java array, an owned FFM buffer,
and a Rust vector. Each slot changes across operations to prevent the compiler from
folding a constant write/read pair away. The FFM path includes runtime liveness and
bounds checks; Java array and Rust vector paths retain language-level checks.
`boundary/` is a hand-written experiment on the cost of the JVM-to-native call and on passing a
Java array without a copy. `current/` holds kernels written against the generated Rust library, timed as Java arrays, as
the same source on the JVM, and packaged natively; the commands are in `../docs/BENCHMARK-RESULTS.md`.
Results are microbenchmark observations, not general performance claims.
Raw exploratory results and environment notes are in `../docs/BENCHMARK-RESULTS.md`
and `results/2026-12-04/`.
