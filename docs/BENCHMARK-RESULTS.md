# Exploratory benchmark results

Date: 2026-12-04. These are first-run diagnostics, not performance claims or a
Stage 5 acceptance result.

These measurements predate the runtime's shared/exclusive borrow checks and must
not be treated as measurements of the current buffer implementation.

## Workload and method

The workload repeatedly increments one of 256 `i32` slots, selected by a rotating
index. Java and Rust paths reuse a primitive array/vector. The RJC path uses a
reused FFM-backed `RjcBuffer`, whose reads and writes retain its open-state and
segment bounds checks. Setup and cleanup happen outside the timed methods. Java
returns each result to JMH's blackhole; Rust passes each result through
`std::hint::black_box`.

An earlier fixture wrote the constant `42` and immediately read the same slot. Its
results were discarded because either compiler could fold that pair away. The
current workload changes values and indices; generated-code inspection remains
necessary before drawing stronger conclusions.

## Environment

- Windows `10.0.26200.0`, AMD64 Family 25 Model 116, 16 logical processors; the
  exact CPU model was unavailable to the test process.
- Java: Temurin 22.0.2+9, OpenJDK 64-Bit Server VM.
- JMH: 1.37; one thread, one fork, 3 x 1-second warmup iterations, 5 x 1-second
  measurement iterations.
- Rust: Criterion 0.8.2; 100 samples, 3-second warmup, about 5 seconds of
  measurement. Both Rust 1.94.1 and the pinned Rust 1.91.0 toolchain were run.
- No profiler, allocation recorder, or hardware performance counters were used.

## Results

| Harness / compiler | Workload | Estimate | Reported interval |
|---|---|---:|---:|
| JMH / JDK 22, run A | Java array RMW | 856,522,641 ops/s | 801,395,984–911,649,299 (99.9%) |
| JMH / JDK 22, run A | RJC FFM buffer RMW | 362,684,433 ops/s | 332,790,849–392,578,018 (99.9%) |
| JMH / JDK 22, run B | Java array RMW | 1,332,202,537 ops/s | 1,328,301,410–1,336,103,664 (99.9%) |
| JMH / JDK 22, run B | RJC FFM buffer RMW | 566,567,776 ops/s | 556,730,978–576,404,574 (99.9%) |
| Criterion / Rust 1.94.1 | Rust vector RMW | 707.17 ps/op | 697.04–720.28 ps/op |
| Criterion / Rust 1.91.0 | Rust vector RMW | 664.98 ps/op | 659.85–670.68 ps/op |

Both JMH runs show lower throughput for the FFM wrapper than for the Java array
in this specific fixture. The absolute JMH rates changed by roughly one third
between runs, while the relative gap stayed near 2.4x. This run-to-run movement
is too large for a stable conclusion. The Criterion runs used different Rust
compiler versions; their difference is not a controlled compiler comparison.
Criterion's reported change between those runs must not be read as evidence of a
Rust speed improvement.

JMH and Criterion use different harnesses and optimize under different rules, so
their numbers are not compared across languages. The fixture also does not measure
allocation, cleanup cost, memory footprint, contention, cold startup, or application
workloads. No performance improvement is established.

## Raw data

- [JMH run A JSON](../benchmarks/results/2026-12-04/jmh.json)
- [JMH run B JSON](../benchmarks/results/2026-12-04/jmh-repeat.json)
- [Criterion Rust 1.94.1 raw estimates and samples](../benchmarks/results/2026-12-04/criterion-rust-1.94.1/)
- [Criterion Rust 1.91.0 raw estimates and samples](../benchmarks/results/2026-12-04/criterion-rust-1.91.0/)

## Next benchmark work

Pin the CPU power plan and background load; run more forks and longer iterations;
inspect generated code; profile allocation and native memory; and compare equivalent
operations with deliberate control of bounds-check and wrapper costs. Preserve noisy
and negative runs alongside later results.
