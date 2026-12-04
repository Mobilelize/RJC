# Roadmap and acceptance gates

Milestones are tracked below. Order is provisional; research may change it through documented decisions.

| Stage | Deliverable | Acceptance gate |
|---|---|---|
| 0 | Source audit and decisions | Pinned evidence, licenses, minimal semantic reproductions, selected frontend/backend |
| 1 | Minimal compiler and JVM output | Compile/run simple typed program; valid class files; useful diagnostics |
| 2 | Ownership and lifetime IR | Positive/negative tests for moves, borrows, aliases, branches and release |
| 3 | Deterministic runtime | Safe allocation, bounds, cleanup on exceptions, managed boundaries; measure wrappers |
| 4 | Effects and interprocedural analysis | Strict regions reject unknown or managed allocations; cross-module contracts tested |
| 5 | Optimizer | Differential correctness, pass toggles, bytecode/machine-code evidence and benchmark results |
| 6 | Collections and concurrency | Packed storage, queues, transfer, cancellation, async research/prototype |
| 7 | Version compatibility | Explicit supported JDK/OS/CPU matrix and CI; target API validation |
| 8 | Graal/JVMCI experiments | Measured comparison with stock HotSpot and Graal; deployment constraints documented |
| 9 | Native experiments | Isolated module ABI, safety, cross-platform tests; no mandatory native runtime |
| 10 | Application integration | Minecraft chunk vertical slice, then TeamChat/Javelin; compatibility and latency results |

## Current status (2026-12-04)

Follow-up: the benchmark source path now matches its declared Java package, and
Gradle `:benchmarks:compileJmhJava` passed. An initial javac and MIR source trace
is recorded in the research ledger. Production frontend/backend selection, a typed
control-flow implementation, reproducible upstream harnesses, and benchmark
profiling remain open.

The Stage 2 experiment checks possibly uninitialized tracked owners at control-flow
joins, checks explicitly active loans at terminal exits, checks reads and writes
through explicit loans, and has exceptional
cleanup tests after ownership transfer.
The buffer runtime now preserves owner cleanup after a wrong-thread close fails;
the failure path has a runtime test. Borrow creation and view closure also enforce
confined thread access; this does not enforce borrow alias rules at runtime.
The Stage 1 generator emits owner cleanup in reverse declaration order; a fixture
checks the emitted order, exceptional execution and multiple cleanup failures using
an instrumented test double, including cleanup failures after a successful body.
Complete Rust drop semantics remain pending.
The experimental complete-graph entry point also reports reachable terminal blocks
that have no explicit exit and rejects untracked owner references; frontend edge
discovery and Java symbol/alias mapping remain pending.
Explicit unresolved effects are rejected on reachable paths by that experimental
entry point. A flat audit bridge carries Java findings into IR but always reports
incomplete coverage; it is not Java control-flow lowering.
The complete-graph experiment also rejects duplicate static owner introductions
until symbol identity and reinitialization are modeled.

A read-only javac tree audit reports explicit Java object and array allocation
sites and call, constructor, varargs, lambda, method-reference, selected boxing (including array initializers) and string-concatenation effects as unresolved; it does not yet
lower Java into ownership IR or find all hidden allocations. Compiler tests cover
this audit and its syntax-error behavior. The
`:compiler:auditJava` task supports a file or directory and optional dependency
classpath and module path; multi-file and external dependency resolution have unit tests.

Build foundation: Groovy DSL Gradle multi-project structure and wrapper are in place;
Gradle `check` and the JVM example task passed. The
complete Rust 1.91.0 and OpenJDK jdk-25+36 tracked source archives are downloaded
and extracted under `research/upstream/`, which `.gitignore` excludes. The local
cache manifest records commits, archive hashes, licenses and Windows symlink notes.

| Stage | Status | Evidence / remaining gate |
|---|---|---|
| 0 | In progress; source archive, caller audit, and selected source tests recorded | Full Rust 1.91.0 and OpenJDK jdk-25+36 archives are local, ignored by Git, checksum-pinned, and indexed for primary source paths, line ranges, callers, and test names. Selected ownership/drop tests ran with pinned rustc 1.91.0; selected OpenJDK ClassFile/FFM tests ran with JUnit/TestNG and HotSpot tests ran on Temurin 25.0.3. Full rustc compiletest and OpenJDK jtreg suites remain pending; see `docs/RESEARCH-LEDGER.md`. Rust submodules and the wider supporting-project queue also remain open. |
| 1 | Prototype started; small subset passes current cases | `compiler/rjc.py` lowers strict integer-buffer programs to Java and invokes javac. Positive output covers immutable borrows and mutable borrows after move; negative diagnostics cover use after release/move, double release, overlapping borrows, immutable writes, and owner access during a borrow. Probes cover FFM bounds, confined cross-thread access, exception cleanup, and reflective class loading. Gradle `check` and the sample task pass. This is not a full Java frontend, and ownership analysis is straight-line only. |
| 2 | Experimental analysis started | Standalone Java control-flow experiments track whole-place transfers with fresh destinations, release, owner access and explicit shared/exclusive loans through joins, loops and explicit exceptional edges. Explicit exits report possible outstanding ownership obligations. They are not connected to the prototype frontend and do not infer lifetimes, aliases, cleanup or Java semantics. Java syntax and inference direction, hierarchical policy and IR requirements are recorded; deeper source and test audits remain pending. |
| 3+ | Pending | No claims of general ownership, lifetime, effects, concurrency, or optimization support. |

## First vertical slice
Choose minimal syntax after research. Implement an owned integer buffer, read/write, immutable borrow, release and print. Compile to JVM bytecode. Reject use after release, overlapping live mutable/read borrows, double release and use after move. Test cleanup on exceptions. Verify actual deterministic payload release and report any managed wrapper allocations. Do not claim general borrow-checker completeness.

## Benchmark protocol
Use ordinary Java, optimized Java, RJC deterministic memory, RJC optimized, HotSpot C2, Graal where supported, and equivalent Rust release builds. Use JMH and Criterion or justified equivalents; record toolchain versions, hardware, flags, inputs, warmup, repetitions, variance and correctness checks. Match algorithms, layouts and semantics; distinguish cold startup from warmed throughput. Prevent dead-code elimination and constant folding of benchmark workloads. Measure throughput, p50/p95/p99 latency, allocations, GC, peak RSS/heap/native memory, cache metrics where available, compilation cost and thread scaling. Inspect generated code with appropriate tools. Retain raw results and regressions.

Workloads: object vs packed layout; allocation/reuse; lifetime cleanup; bounds/access; collections; generic specialization; queues and contention; async scheduling; chunk simulation; decode/process/publish/release pipeline; dynamic class transformation and startup. Include negative tests and realistic workloads, not only microbenchmarks. JOL/JFR are candidate Java inspection tools.

The 2026-12-04 Java-array/FFM/Rust-vector run is an exploratory baseline only. Its
single-fork JMH rates varied substantially between repeats; it does not satisfy the
Stage 5 benchmark gate. Results and limitations are in `docs/BENCHMARK-RESULTS.md`.
