# Exploratory benchmark results

## Packaged scalar dispatch, 2026-12-05

On Windows x86-64 with Temurin 25.0.3+9, `ScalarBench` called the same source
method `Arithmetic.add` with changing arguments. Three processes per variant,
five warmup and seven timed batches of two million calls, `-Xbatch`.
All sampled checksums matched. Timing excludes native library extraction,
linkage and initial Java class initialization.

| Path | Median ns/call | Min–max ns/call |
|---|---:|---:|
| Plain javac/JVM arithmetic | 0.358 | 0.348–0.542 |
| Packaged native dispatch through FFM | 3.533 | 3.321–3.800 |
| Explicit JVM fallback on simulated missing target | 0.387 | 0.316–0.598 |

A single native addition did not amortize the FFM boundary. The result favors
grouping substantial work per native call and retaining trivial arithmetic in
the JVM. The fallback ranges overlap the plain JVM ranges. The kernel and
array-boundary measurements below use different operations and should be
considered separately.
[Raw samples](../benchmarks/results/2026-12-05/native-jar-scalar.json)

## Checked Java-to-native array boundary, 2026-12-05

AMD Ryzen 9 7940HS, Windows x64, Temurin 25.0.3+9, pinned rustc 1.91.0.
The Java harness updates one element and sums 16,384 integers per call. Each
case ran in three processes, with five batches of 10,000 warmup calls and seven
timed batches per process. All paths matched the same checksum sequence across
all measured batches. JVM and FFM paths used `-Xbatch` and JVM verification.

| Path | Median ns/element | Min–max ns/element | Median setup ms | Median final cleanup ms |
|---|---:|---:|---:|---:|
| Java heap array, JVM sum | 0.220 | 0.200–0.282 | 1.449 | 0.001 |
| Allocate, copy, invoke native, and close every call | 0.132 | 0.118–0.280 | 157.500 | 0.244 |
| Reuse native buffer, copy and invoke each call | 0.100 | 0.084–0.240 | 171.662 | 0.517 |
| Java initializes native-owned buffer, invoke without copying | 0.032 | 0.030–0.122 | 180.695 | 0.353 |

The timed copy-each path includes scratch allocation, the array copy, native
invocation, and closing the scratch allocation. Reused buffers include only
per-call work in these timings. Setup includes Java-side data initialization
and, on native paths, cold FFM linkage and library loading. Final cleanup
includes releasing persistent native resources. Zero-copy here means a
Java-accessible native allocation with no heap-array shadow and no per-call
copy. Each native call is synchronous and thread-confined. Small arrays, other
workloads, sharing, and application startup need separate measurements. The
observed ranges include slow samples in both copied modes.

[Raw per-fork samples](../benchmarks/results/2026-12-05/native-array-boundary.json) ·
[Reproduce the experiment](NATIVE-BACKEND-EXPERIMENT.md#reproduce)

## Java-to-Rust sum kernel, 2026-12-05

A Java enhanced-for sum translated to Rust and compiled by rustc 1.91.0
(`f8297e351`, LLVM 21.1.2) was compared with the same Java source on HotSpot
and a handwritten Rust wrapping fold. AMD Ryzen 9 7940HS, Windows x64,
Temurin 25.0.3+9. Both Rust versions used `-O -C codegen-units=1`, the default
target CPU, and a non-inlined kernel. Java ran with `-Xbatch`, both with and
without a `dontinline` directive for the kernel.

Each process warmed up with five batches, then timed seven batches of 10,000
calls over 16,384 integers, updating one element before each call. Three
processes per variant. Every sample's checksum sequence matched across all runs.
The Rust programs consumed Rust-owned vectors. The experiment does not time
Java-to-native array transfer, startup, or native boundary overhead.

| Build and execution | Median ns/element | Min–max across 21 samples |
|---|---:|---:|
| Java, inlining allowed | 0.209 | 0.199–0.234 |
| Java, sum kept out of line | 0.206 | 0.198–0.218 |
| Generated Rust | 0.026 | 0.026–0.031 |
| Handwritten Rust | 0.026 | 0.025–0.036 |

The two Rust kernels both used packed `paddd` with two SIMD accumulators and
eight integers per vector-loop iteration. Their prologues and residual loops
differed. The decoded HotSpot C2 out-of-line kernel used an unrolled series of
scalar integer adds. This is a plausible explanation for the kernel gap in
this run. The measured workload was small and had repeated accesses to a
single array. It establishes no application-level speedup or cross-platform
ranking. The generated scalar C ABI was exercised from Java through FFM
separately, with identical values at the tested signed overflow boundaries.

[Raw timings](../benchmarks/results/2026-12-05/native-kernel.json) ·
[Script and code inspection](NATIVE-BACKEND-EXPERIMENT.md#reproduce)

## Local integer result scalar replacement, 2026-12-05

Compiled `LocalResult.calculate(int)` from identical Java source using ordinary
javac output and `scalar-replace-int-results`. `javap` showed the optimized body
contains four JVM instructions and no boxing, result construction, or type
branch. Temurin 25.0.3+9 on Windows x64, target 21, three fresh JVMs per cell,
five one-million-call warmup batches and one one-million-call measured batch.
All runs under `-Xverify:all` produced checksum `3359704641`.

| JVM mode | javac allocation | RJC allocation |
|---|---:|---:|
| Interpreter, `-Xint` | 32.000 B/call | 0 B/call |
| Default warmed compilation, `-Xbatch` | 0 B/call | 0 B/call |
| Warmed compilation with `Result.ok` inlining disabled | 32.000 B/call | 0 B/call |

The no-inline case is a diagnostic configuration shared by both variants.
Default warmed HotSpot already removed the allocations in this fixture.
The measurement does not cover elapsed time. The third case isolates what
happens when the factory is deliberately kept out of the caller's JIT body.

```powershell
$runtime = 'runtime/build/classes/java/main'
foreach ($mode in @('off', 'scalar-replace-int-results')) {
    .\gradlew.bat :compiler:rjc '-PrjcCommand=compile' '-PrjcSource=examples/results/LocalResult.java' "-PrjcOptimization=$mode" "-PrjcOutput=build/local-result-$mode" '-PrjcTarget=21'
    javap -c -cp "build/local-result-$mode" LocalResult
}
javac --release 21 -cp build/local-result-off -d build/local-result-probe benchmarks/LocalResultAllocationProbe.java
foreach ($flags in @('-Xint', '-Xbatch', '-Xbatch -XX:CompileCommand=dontinline,dev.rjc.runtime.Result::ok')) {
    foreach ($mode in @('off', 'scalar-replace-int-results')) {
        1..3 | ForEach-Object {
            & java ($flags -split ' ') -Xverify:all -cp "build/local-result-probe;build/local-result-$mode;$runtime" LocalResultAllocationProbe
        }
    }
}
```

## Escaping outcome representation, 2026-12-05

`OutcomeAllocationProbe` processes one million alternating successes and errors.
The four JVM variants publish each outcome through a volatile reference to force
it to escape, then match it and accumulate a checksum. Success values start above
the default integer cache. Temurin 25.0.3+9 on Windows x64, target 21, three fresh
JVMs per cell, five warmup batches and one measured batch per JVM. All runs
reported checksum `250499500000`.

| JVM mode | Java record with `int` | Java record with `Integer` | RJC generic `Result<Integer, Failure>` | RJC `IntResult<Failure>` |
|---|---:|---:|---:|---:|
| `-Xint` | 16 B/op | 24 B/op | 24 B/op | 16 B/op |
| `-Xbatch` | 16 B/op | 24 B/op | 24 B/op | 16 B/op |

The 8 B/op aggregate difference tracks boxing on the success half of this workload.
The boxed Java control and generic RJC representation allocated the same amount.
The new primitive RJC variant matched the primitive Java control in both modes.
`javap` on the updated `Division` shows `IntResult.ok:(I)` and the integer payload
accessor `IntResult.Ok.value:()I`. Managed record allocation remains on this
escaping path.

The pinned rustc 1.91.0 x86-64 MSVC build of `OutcomeLayoutProbe.rs` produced the
same checksum and reported inline sizes of 8 bytes for `Result<i32, Failure>`,
8 for `Option<i32>`, and 4 for `Option<NonZeroI32>`. Inline layout sizes and JVM
heap allocation counters measure different quantities. The Rust probe does not
reproduce publication through a Java object reference. These are allocation and
layout observations, and timing remains unmeasured.

```powershell
.\gradlew.bat :runtime:classes
$runtime = 'runtime/build/classes/java/main'
javac --release 21 -cp $runtime -d build/outcome-allocation-probe benchmarks/OutcomeAllocationProbe.java
foreach ($vm in @('-Xint', '-Xbatch')) {
    foreach ($variant in @('java', 'java-boxed', 'rjc', 'rjc-int')) {
        1..3 | ForEach-Object { & java $vm -cp "build/outcome-allocation-probe;$runtime" OutcomeAllocationProbe $variant }
    }
}
$rust = 'build/upstream-rust-toolchain/rustup/toolchains/1.91.0-x86_64-pc-windows-msvc/bin/rustc.exe'
& $rust -O benchmarks/OutcomeLayoutProbe.rs -o build/outcome-layout.exe
& ./build/outcome-layout.exe
```

## Local int array scalar replacement, 2026-12-05

Measured the same `Calculator.calculate(int)` source with javac output and the
RJC transform. Temurin 25.0.3+9 on Windows, JVM class-file target 17, one thread,
three separate JVMs per variant and mode. Each JVM executed five one-million-call
warmup batches and one one-million-call measured batch with varied integers.
The HotSpot `ThreadMXBean` counter measures bytes allocated by the benchmark
thread. Every measured batch returned checksum `3359704641`.

| JVM flags | javac B/call | RJC B/call |
|---|---:|---:|
| `-Xint` | 32.000 | 0.000 |
| `-Xbatch` | 0.000 | 0.000 |
| `-Xbatch -XX:-DoEscapeAnalysis` | 0.000 | 0.000 |

All three runs in each cell agreed. `javap` shows that RJC removes `newarray`,
`iaload`, and `iastore` from `calculate`. Warmed HotSpot showed no allocation
advantage even when `DoEscapeAnalysis` was disabled. The run did not inspect
machine code or isolate the HotSpot phase responsible. It measured allocations.

Reproduce from a fresh pair of output directories:

```powershell
$baseline = 'build/scalar-probe-baseline'
$optimized = 'build/scalar-probe-optimized'
.\gradlew.bat :compiler:rjc '-PrjcCommand=compile' '-PrjcSource=examples/optimization/Calculator.java' "-PrjcOutput=$baseline" '-PrjcTarget=17'
.\gradlew.bat :compiler:rjc '-PrjcCommand=compile' '-PrjcSource=examples/optimization/Calculator.java' "-PrjcOutput=$optimized" '-PrjcTarget=17' '-PrjcOptimization=scalar-replace-int-arrays'
javap -c -cp $baseline Calculator
javap -c -cp $optimized Calculator
javac -cp $baseline -d build/scalar-probe-harness benchmarks/ScalarArrayAllocationProbe.java
foreach ($flags in @('-Xint', '-Xbatch', '-Xbatch -XX:-DoEscapeAnalysis')) {
    foreach ($variant in @($baseline, $optimized)) {
        "$flags $variant"
        1..3 | ForEach-Object {
            & java ($flags -split ' ') -cp "build/scalar-probe-harness;$variant" ScalarArrayAllocationProbe
        }
    }
}
```

## Checked ownership handle, 2026-12-05

`RjcBufferBenchmark` compares changing read-modify-write operations on a reused
256-int Java array, `RjcBuffer`, and `RjcOwnedBuffer`. A separate case creates
and closes an exclusive view around each access; `moveOwner` repeatedly moves the
handle, stores the new handle in JMH state and returns it. The move and borrow
operations have no equivalent Java-array comparison in this run. Setup and final
cleanup are outside the timed methods.

JMH 1.37, Temurin JDK 22.0.2, one thread, one fork, two 1-second warmups,
three 1-second measurements, average-time mode, GC profiler enabled. Lower is
better; this is a short exploratory run on the machine described below.

| Operation | Average time | GC profiler allocation |
|---|---:|---:|
| Java array read-modify-write | 0.737 ns/op | approximately 0 B/op |
| `RjcBuffer` read-modify-write | 2.255 ns/op | approximately 0 B/op |
| `RjcOwnedBuffer` read-modify-write | 2.750 ns/op | approximately 0 B/op |
| Owned buffer borrow, read-modify-write, close | 3.381 ns/op | 0.024 B/op observed |
| Owned buffer move | 2.714 ns/op | 24.000 B/op observed |

The checked-owner timing had a 99.9% interval of 0.273–5.227 ns/op with only
three samples, so its difference from the underlying buffer is not established.
The move result includes a new handle stored in benchmark state and measured
garbage collection; it is not a comparison with Rust's compile-time move. The
borrow result is specific to this JIT and benchmark; generated code was not
inspected, and it does not establish that borrowing is allocation-free generally.
The Java array is heap storage and the buffers use native storage, so their
lifetime and allocation semantics differ. No multi-fork stability, native-memory
profile or application-level performance was measured.

Raw measurements: [owned-buffer JMH JSON](../benchmarks/results/2026-12-05/owned-buffer-jmh.json).
Reproduce from the repository root with:

```powershell
.\gradlew.bat :benchmarks:jmh '-PjmhArgs=dev.rjc.benchmarks.RjcBufferBenchmark.* -bm avgt -tu ns -f 1 -wi 2 -w 1s -i 3 -r 1s -prof gc -rf json -rff results/2026-12-05/owned-buffer-jmh.json'
```

## Growable integer vector, 2026-12-05

`RjcIntVector` adapts Rust's amortized growth strategy to checked FFM storage.
The workload appends 256 changing `int` values and sums them. The reuse case
retains capacity across invocations; the growth case starts empty and includes
the RJC vector's explicit close and Rust vector destruction. Java arrays rely on
garbage collection, so cleanup semantics and allocation placement differ.

Windows 10.0.26200, AMD64 Family 25 Model 116, 16 logical processors. JMH 1.37
used Temurin JDK 22.0.2, one thread, one fork, 2 × 1-second warmup and 3 ×
1-second measurement iterations. Criterion 0.8.2 used Rust 1.94.1, 2-second
warmup, about 3 seconds of measurement and 20 samples. One operation is one batch
of 256 appends and a sum; lower times are better.

| Workload | Harness | Estimate |
|---|---|---:|
| Java array, reused | JMH | 98.0 ns/batch |
| RJC vector, reused | JMH | 188.9 ns/batch |
| Java array, grow | JMH | 246.0 ns/batch |
| RJC vector, grow and close | JMH | 1,524.8 ns/batch |
| Rust `Vec`, reused | Criterion | 163.1 ns/batch |
| Rust `Vec`, grow and drop | Criterion | 596.5 ns/batch |

These short exploratory runs show the RJC vector behind the Java array in this
fixture. The JMH error ranges, especially for growth, are wide; more forks and
warmup are needed. JMH and Criterion use different harnesses, so their values are
not a controlled cross-language ranking. We did not inspect generated code, profile
allocations, measure GC or native memory, or pin the machine's power and background
load. The tests verify correctness separately; no speedup is claimed.
The JMH numbers above were rerun after adding vector borrow checks, but the
workloads do not create slices or measure split operations. Earlier JMH files
below predate those checks and should not be treated as current measurements.

A separate bulk-copy workload changes one input element, copies 256 integers and
sums them. In another short run with the same JMH settings, Java array copy
measured 76.3 ns/batch and RJC `extendFrom` measured 79.5 ns/batch. Criterion's
Rust `extend_from_slice` workload measured 26.5 ns/batch. The three-sample JMH
error intervals were wider than the estimates, and JMH and Criterion are different
harnesses; these results do not establish parity or a cross-language ranking.
Generated code and wrapper allocations were not inspected.

Raw results: [JMH after borrow checks](../benchmarks/results/2026-12-05/vector-jmh-borrows.json),
[earlier JMH reuse and growth](../benchmarks/results/2026-12-05/vector-jmh-growth.json),
[earlier JMH reuse run](../benchmarks/results/2026-12-05/vector-jmh.json),
[Rust reuse repeat](../benchmarks/results/2026-12-05/vector-rust-reuse-repeat/),
[Rust initial reuse](../benchmarks/results/2026-12-05/vector-rust/), and
[Rust growth](../benchmarks/results/2026-12-05/vector-rust-growth/). Bulk-copy raw
data: [JMH](../benchmarks/results/2026-12-05/vector-jmh-bulk.json) and
[Rust](../benchmarks/results/2026-12-05/vector-rust-bulk/).

Reproduce the Java run with `:benchmarks:jmh` and `jmhArgs` selecting
`RjcIntVectorBenchmark`; run the Rust side with `cargo bench --locked --manifest-path
benchmarks/rust/Cargo.toml --bench vector`. Use the same warmup and sample settings
above when comparing a repeat.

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
