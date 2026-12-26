# Speed

Written by hand. What has been measured, and which claims still wait for a measurement. Rule: no speed claim without a benchmark
([BENCHMARK-RESULTS](../BENCHMARK-RESULTS.md)). Marks: see [INDEX](INDEX.md#marks). Codes: `S..`.

## Measured (see BENCHMARK-RESULTS for numbers)

- [x] S01 Call cost of both boundaries (FFM, JNI on Java 21), array passing, processor levels (2026-12-08).
- [x] S02 Native object held by native code; single panic guard (2026-12-08).
- [x] S03 Shared arrays, also in methods of native objects; Rust slice functions on shared arrays (2026-12-14).
- [x] S04 Records as results; small records in one register (2026-12-14, -15).
- [x] S05 java.lang.Math in native code (2026-12-14).
- [x] S06 Early kernels: sums, integer batches, record arrays, memory strategies (2026-12-05).
- [x] S07 Time of the local gate (2026-12-16, -18).

## Not measured (rounds that made no claim)

- [x] S10 m Collections in native code vs Java collections, with handwritten Rust beside them (2026-12-21).
- [x] S18 m What S10 showed: a hasher faster than SipHash for native maps (done, `FastState`, D-2026-12-21-02); a faster allocator for small blocks (done on Windows, D-2026-12-25-02);
  the boxed key of the JVM hash maps and sets (done, D-2026-12-25-04; `BTreeMap` D-2026-12-25-09; going through them D-2026-12-25-10). The VecDeque's gap to Rust is explained (D-2026-12-21-03): closed with `RJC_CODEGEN_UNITS=1`, open by default.
- [~] S22 l Where Java is still faster (owner, 2026-12-25: take over what makes Java faster, where that is possible without new problems).
  Text: search and building done (D-2026-12-25-17). Left: replacing 1.6 to 1.8 times Java's time; short texts, handed over in about 27 ns; `lines()`, tried without gain;
  boxed keys of the JVM hash maps (S10, partly closed by D-2026-12-25-04); `Str` on the JVM (S20).
- [x] S11 m Iterator chains in native code vs Java streams and loops (2026-12-24, D-2026-12-24-01).
- [x] S19 m What S11 showed: the copy past 4,096 elements (done, D-2026-12-24-02 and -03); chains on the JVM up to 6 times as fast (done, D-2026-12-25-08), boxing remains.
- [x] S12 m Strings and text (`str` functions, `format!`) vs Java String and String.format. Done 2026-12-24 (D-2026-12-24-04).
- [x] S20 m What S12 showed: the JVM bodies of `Str` are 5 to 15 times as slow as Java's String functions, splitting and parsing above all. Done 2026-12-24 (D-2026-12-24-05).
- [x] S21 s One shared `None` for `Option.none()`: a third of the allocation of `format`; measure `IteratorKernels` on the JVM before and after. Tried and not kept: `count` 14 to 56% slower. Formatting avoids `None` itself (D-2026-12-25-03).
- [x] S13 m Cells, Rc, Arc, locks, atomics vs Java equivalents. Done 2026-12-24 (D-2026-12-24-06). Left: cells and locks of primitive values, which box on the JVM.
- [x] S14 m Files, streams, sockets: native code vs JVM I/O (expect the system call to dominate). Done 2026-12-25 (D-2026-12-25-01).
- [x] S15 l Whole programs: a realistic workload mixing JVM and native code (the end goal: Rust speed from Java). Done 2026-12-25 (D-2026-12-25-05): warm a third of Java's time; starting costs 130 ms.
- [x] S16 m Startup cost of a native JAR (extraction, SHA-256, loading); `-Drjc.native.profileStartup=true` gives the phases. Done 2026-12-25 (D-2026-12-25-06): 213 to 166 ms on Java 25, 248 to 147 on Java 21.
- [x] S17 m Equivalent handwritten Rust beside each RJC kernel, to see what the translation loses. Done 2026-12-25 (D-2026-12-25-07): 3 to 7% in the mean.

## How

- + S10..S13: one JMH-style harness in `benchmarks/` per family, the same algorithm in Java, RJC on the JVM, RJC native and plain Rust.
- + Record negative results too (AGENTS rule 6).
- + Use the same machine state each time; the VPN (X05) and other load change numbers.
