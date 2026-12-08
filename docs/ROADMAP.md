# Roadmap and acceptance gates

The active delivery plan groups work into eight phases. Independently
verifiable families can proceed in parallel, especially compiler foundations,
tooling, library research and platform verification. The earlier JVM milestones
below remain acceptance gates and historical references.

| Phase | Delivery scope |
|---|---|
| 1. General compiler foundation | Primitive semantics, typed places and signatures, blocks, memory and effects. |
| 2. Automated development tools | Source inventories, retrieval, generators, scope protection and verification. |
| 3. Java language families | Assignments, control flow, arrays, records, classes, interfaces, generics and exceptions. |
| 4. Rust ownership integration | Native representation, Java aliasing, verified loans, destruction and diagnostics. |
| 5. Rust libraries and Cargo | Pinned metadata, generated Java mappings, real Rust APIs and locked dependencies. |
| 6. Java interoperability | Native regions, values, shared memory, handles, callbacks and typed failure. |
| 7. Advanced Rust capabilities | Traits, closures, specialization, iterators, sharing, concurrency and async. |
| 8. Production integration | Gradle, IDE diagnostics, incremental compilation, portable JARs and measured application performance. |

Track current status in [the machine-readable phase inventory](../definitions/roadmap.json)
and [implementation status](IMPLEMENTATION-STATUS.md). Benchmark complete
systems and performance-sensitive changes with equivalent workloads.

## End-state direction

RJC targets a Rust-equivalent development and execution environment through Java
syntax. The [capability registry](RUST-CAPABILITIES.md) tracks language, runtime,
optimization, ecosystem, and tooling work across these stage gates.

The current ownership checker and buffer runtime are a foundation, not the final
product. RJC is intended to pursue ordinary-Java optimization, compiler-native
ownership/lifetime/escape/effect reasoning, automatic memory selection, and reusable
runtime services while retaining standard JVM bytecode as the primary compatibility
backend. Runtime wrappers are valid boundary tools and a first implementation, not
the required representation of every owned value or borrow.

| Level | Product capability | Current status |
|---|---|---|
| 0 | Ordinary Java compatibility and read-only audit. | Compatibility javac path works; source audit is incomplete and informational. |
| 1 | Opt-in compile-time safety with ownership/lifetime facts primarily in compiler IR. | One `main`-method subset uses the existing ownership CFG; general Java is unsupported. |
| 2 | Automatic memory/bytecode transformations selected from verified facts, with a report explaining each choice. | Opt-in single-block JVM scalar replacement consumes a fresh-array non-escape proof. General ownership IR integration is pending. |
| 3 | Specialization, layout/loop/vector optimization and deeper JIT/AOT/native backend work. | Research and backend experiments only; JVM remains primary. |

The memory chooser should consider elimination, scalar replacement, stack/inline
storage where supported, deterministic regions, reusable/native storage, and JVM
heap allocation. It must preserve Java identity, aliasing, exceptions, reflection,
dynamic dispatch and interoperation unless strict contracts prove a transformation
valid. Performance is an active objective: pursue measurable improvements over
optimized Java, checked RJC, and equivalent Rust workloads, while reporting losses
and uncertainty rather than promising universal parity.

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
| 9 | Native experiments | Isolated module ABI, safety, cross-platform tests and [native JAR distribution](NATIVE-JAR-DISTRIBUTION.md). Windows x64 runs are verified; five target jobs await results. |
| 10 | Application integration | Minecraft chunk vertical slice, then TeamChat/Javelin; compatibility and latency results |

## Current status (2026-12-05)

The native track now moves from shared signatures and packaged array batches
to method regions, additional Java lowering, and explicit representations for
records and ownership. Start package and module selection and internal Gradle
integration as the method-region interface stabilizes. Prototype a pinned
Cargo path dependency once native lowering can provide a stable binding.
Run correctness, measurements and native target verification alongside these
milestones. Use batch benchmarks to guide boundary improvements and measure
application components separately.

The first record slice uses internal Rust structs for int-only Java records
and contiguous vectors for their fully initialized arrays. Next, prove
transitive non-nullness and non-escape for nested record components, then
evaluate ordinary classes and mutable field effects. Keep each layout
internal until the boundary has explicit identity and lifetime rules.

The ownership IR supports explicit whole-place reinitialization after transfer or
release, with branch, borrow and exceptional-path checks. Selected Java resource
constructor reassignments lower to that operation; general Java reassignment and
partial-place reinitialization remain unresolved. The executable Stage 1 subset
also accepts explicit allocation into a previously moved or released binding and
emits its reinitialization into the ownership IR.
Java resource declarations without an initializer now have a distinct IR
declaration, allowing constructor assignments on alternative branches to be
checked as initialization of the same place.
The graph no longer invents an exceptional edge for a bare resource declaration;
constructor and cleanup failure paths remain conservative.
The executable ownership subset supports explicit moves into previously moved or
released bindings, with corresponding IR and source-comparison tests.
Java now has an opt-in `RjcOwnedBuffer` with checked moves, borrows and explicit
cleanup; the source analyzer recognizes selected operations. These checks are
dynamic and the general strict Java compilation gate remains incomplete.
An initial JMH run measures its access, borrow and move operations; observed handle
allocation and benchmark limitations are recorded in `docs/BENCHMARK-RESULTS.md`.
The Java ownership audit can inspect all explicit source method and constructor
bodies in a compilation unit; unit-level effects and external contracts remain
unresolved, and the audit cannot certify compilation.
It identifies source lines for selected unresolved fields, initializer blocks,
bodyless methods, lambdas and method references.
Selected resource operations accept side-effect-free primitive argument expressions;
arguments with unmodeled effects remain unresolved.
Selected explicit Java owner moves into existing local bindings now lower to the
IR's `TransferInto` operation and retain allocation uncertainty.
Cleanup analysis models `RjcOwnedBuffer.close()` on a moved-from handle as a
no-op, including through stable aliases and try-with-resources.
The IR separately tracks possibly never-initialized places so released paths
cannot mask uninitialized paths at a join.
Separately declared Java owner and view locals assigned once from a stable tracked
source now retain the source's ownership or loan state.
`RjcOwnedBuffer` views support checked nested reborrowing; the frontend lowers
selected calls and tests compare representative cases with rustc.

2026-12-05: Selected vector/array transfers are checked for vector borrow conflicts;
their managed-array effects and potential wrapper allocations remain unresolved.
Removed 2026-12-07 (D-2026-12-07-07): `RjcIntVector`, its tests, example and benchmark are deleted; `dev.rjc.rust.VecI32` and the generated slices replace it. The text below is history.

`RjcIntVector` implements a growable, confined integer vector with
checked operations, shared/mutable slices, disjoint mutable splitting, and deterministic native-storage cleanup. Its example and
correctness tests pass; exploratory reuse and growth benchmark results are recorded
in `docs/BENCHMARK-RESULTS.md`. This runtime component is usable from Java; the
general Java ownership compiler remains in progress.
It also supports checked bulk transfers to and from Java arrays; a separate bulk
benchmark is recorded without an allocation-free or performance-parity claim.

Follow-up: the benchmark source path now matches its declared Java package, and
Gradle `:benchmarks:compileJmhJava` passed. An initial javac and MIR source trace
is recorded in the research ledger. Production frontend/backend selection, a typed
control-flow implementation, reproducible upstream harnesses, and benchmark
profiling remain open.

The Stage 2 experiment checks possibly uninitialized tracked owners at control-flow
joins, checks explicitly active loans at terminal exits, checks reads and writes
through explicit loans, and has exceptional
cleanup tests after ownership transfer.
Hand-built graph tests now distinguish exceptions before and after a transfer;
automatic construction of those paths remains pending.
The Stage 1 parser now rejects mismatches between readonly/mutable declarations
and borrow methods in both directions, with negative fixtures.
The buffer runtime now preserves owner cleanup after a wrong-thread close fails;
the failure path has a runtime test. Borrow creation and view closure also enforce
confined thread access. The explicit buffer runtime checks shared/exclusive borrow
conflicts; generated Stage 1 exception cleanup closes views before their owners.
Runtime tests also cover an FFM bounds exception during a borrow and use of a
closed view after reborrowing.
Generated borrowed-view cleanup also has an exceptional execution test using the
real FFM runtime; the instrumented variant checks observable close order.
The Stage 1 generator emits owner cleanup in reverse declaration order; a fixture
checks the emitted order, exceptional execution and multiple cleanup failures using
an instrumented test double, including cleanup failures after a successful body.
Complete Rust drop semantics remain pending.
Stage 1 source identifiers are mapped to distinct generated locals, with an
end-to-end test for names that collide with Java keywords and generated names.
Generated type references are qualified to support output class names such as
`System` and `RjcBuffer`; reserved or package-shadowing names are diagnosed.
Stage 1 normalizes decimal literals before Java emission and diagnoses values
outside the target integer widths; runtime buffer bounds checks remain in force.
The experimental complete-graph entry point also reports reachable terminal blocks
that have no explicit exit and rejects untracked owner references; frontend edge
discovery and Java symbol/alias mapping remain pending.
The set-based loan experiment rejects re-entry into a loan site while a previous
instance may remain active; it still does not infer non-lexical lifetimes.
The separate borrow-only experiment also tracks possibly absent loans at joins
and reports conditional or repeated loan ends.
The Stage 1 straight-line compiler has an opt-in last-use view-closure pass;
general Java and control-flow-sensitive lifetime inference remain pending.
The confined buffer runtime and ownership IR now support nested views with explicit
parent suspension and ordered closure; Java source analysis and the Stage 1
compiler recognize these calls, including inferred straight-line child closure.
Its conservative mode treats all place names as potentially aliasing; it may
reject disjoint storage and does not infer actual Java aliases.
The combined complete-graph experiment now has the same conservative assumption
for accesses and transfers and rejects simultaneous owners of unproven disjointness;
the experimental deterministic gate uses it. Allocation identity proofs remain open.
Explicit unresolved effects are rejected on reachable paths by that experimental
entry point. A flat audit bridge carries Java findings into IR but always reports
incomplete coverage; it is not Java control-flow lowering.
An experimental deterministic check records allocation claims but rejects all
unverified classifications; the audit bridge supplies unresolved allocation sites.
Allocation inventory includes source offsets, distinguishing same-line sites.
Effect inventory entries also include source offsets, distinguishing identical
calls on the same line within a source version.
The audit task exposes this always-incomplete experimental gate via
`rjcAuditRequireComplete=true`; it is not a strict Java compiler mode. A narrow
CLI `--memory deterministic` gate now rejects inventoried sites and requires the
small strict verified subset; it is not a general Java allocation guarantee.
The complete-graph experiment also rejects duplicate static owner introductions
until symbol identity and reinitialization are modeled.

A read-only javac tree audit reports explicit Java object and array allocation
sites and call, constructor, varargs, lambda, method-reference, selected boxing (including array initializers) and string-concatenation effects as unresolved; it does not yet
lower Java into ownership IR or find all hidden allocations. Compiler tests cover
this audit and its syntax-error behavior. The
`:compiler:auditJava` task supports a file or directory and optional dependency
classpath and module path; multi-file and external dependency resolution have unit tests.
Explicit CLI path lists reject empty entries to avoid implicitly adding the current
directory; an explicit `.` remains available when intended.
The complete-graph gate rejects bare ownership moves out of the model until an
external recipient contract can be verified; tracked transfers remain supported.
Ownership IR operations also reject missing kinds and blank owner or loan names
at construction, preventing malformed inputs from bypassing kind-based checks.
The source audit flags boxed updates and string compound concatenation as unresolved
effects; this extends its inventory without making it complete.
Implicit iterator calls in non-array enhanced loops and resource-close calls in
try-with-resources are also reported as unresolved effects.
Primitive-array enhanced loops with reference variables report potential boxing.
The audit also flags selected primitive switch-expression results converted to
reference types; broader conversion coverage remains incomplete.
Assertion statements are conservatively reported for implicit failure construction,
including constant-true assertions; assertion enablement is not modeled.
The audit reports synchronized blocks and methods as unresolved monitor effects
and resolved volatile-field accesses as unresolved effects. Library concurrency,
thread semantics and complete memory-model analysis remain pending.

Build foundation: Groovy DSL Gradle multi-project structure and wrapper are in place;
Gradle `check` and the JVM example task passed. The
complete Rust 1.91.0 and OpenJDK jdk-25+36 tracked source archives are downloaded
and extracted under `research/upstream/`, which `.gitignore` excludes. The local
cache manifest records commits, archive hashes, licenses and Windows symlink notes.

| Stage | Status | Evidence / remaining gate |
|---|---|---|
| 0 | In progress; source archive, caller audit, and selected source tests recorded | Full Rust 1.91.0 and OpenJDK jdk-25+36 archives are local, ignored by Git, checksum-pinned, and indexed for primary source paths, line ranges, callers, and test names. Selected ownership/drop tests ran with pinned rustc 1.91.0; selected OpenJDK ClassFile/FFM tests ran with JUnit/TestNG and HotSpot tests ran on Temurin 25.0.3. Full rustc compiletest and OpenJDK jtreg suites remain pending; see `docs/RESEARCH-LEDGER.md`. Rust submodules and the wider supporting-project queue also remain open. |
| 1 | Minimal vertical-slice gate complete | `compiler/rjc.py` remains the custom-language regression prototype. The ordinary-Java CLI now has javac-backed compatibility compilation and a strict single-class subset using attributed javac trees, the existing ownership CFG, staged class publication, explicit moves, owner/view borrows, verified console output and try-with-resources. Positive and negative source fixtures pass; normal and exceptional JVM execution was checked. This is not a general Java frontend, full compatibility certification, or Rust-equivalent safety. |
| 2 | In progress; Java source-to-IR path and strict policy foundation | `JavaOwnershipControlFlow` feeds the M1 gate only after a separate source-unit whitelist accepts every class member and call. Safety/memory/optimization CLI axes now exist (`--optimization` currently accepts only `off`); deterministic memory rejects inventoried unresolved sites and requires the strict verified subset. `@RjcStrict` opts a class/method in with `--safety auto` (also `--policy auto`) and inherits through parent package-info files. Explicit compatibility cannot weaken that marker. General hierarchical policy precedence, ownership contracts, interprocedural effects and complete Java effect accounting remain open. The read-only audit still reports incomplete coverage and does not certify arbitrary units; see `docs/STAGE2-COVERAGE.md`. |
| 3+ | Pending | No claims of general ownership, lifetime, effects, concurrency, or optimization support. |

## First vertical slice
Choose minimal syntax after research. Implement an owned integer buffer, read/write, immutable borrow, release and print. Compile to JVM bytecode. Reject use after release, overlapping live mutable/read borrows, double release and use after move. Test cleanup on exceptions. Verify actual deterministic payload release and report any managed wrapper allocations. Do not claim general borrow-checker completeness.

## Benchmark protocol
Use ordinary Java, optimized Java, RJC deterministic memory, RJC optimized, HotSpot C2, Graal where supported, and equivalent Rust release builds. Use JMH and Criterion or justified equivalents; record toolchain versions, hardware, flags, inputs, warmup, repetitions, variance and correctness checks. Match algorithms, layouts and semantics; distinguish cold startup from warmed throughput. Prevent dead-code elimination and constant folding of benchmark workloads. Measure throughput, p50/p95/p99 latency, allocations, GC, peak RSS/heap/native memory, cache metrics where available, compilation cost and thread scaling. Inspect generated code with appropriate tools. Retain raw results and regressions.

Workloads: object vs packed layout; allocation/reuse; lifetime cleanup; bounds/access; collections; generic specialization; queues and contention; async scheduling; chunk simulation; decode/process/publish/release pipeline; dynamic class transformation and startup. Include negative tests and realistic workloads, not only microbenchmarks. JOL/JFR are candidate Java inspection tools.

The 2026-12-04 Java-array/FFM/Rust-vector run is an exploratory baseline only. Its
single-fork JMH rates varied substantially between repeats; it does not satisfy the
Stage 5 benchmark gate. Results and limitations are in `docs/BENCHMARK-RESULTS.md`.
