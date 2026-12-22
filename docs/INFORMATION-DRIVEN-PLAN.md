# Information-driven compiler: facts, reports and verified speed

Added 2026-12-22. Part 1 is the working plan. Part 2 is the owner's text, unchanged (headings one level down). Where they differ,
part 1 holds (D-2026-12-22-01). Implemented so far: "Already there" and the ticked steps.

# Part 1: working plan

## Already there

- **Guarantees (part 2, section 4):** `@Guarantee` is proven on the LLVM IR rustc makes, fails closed, names the call path, and lists
  what a proof does not cover ([GUARANTEES](GUARANTEES.md)). Native code never switches backend at run time.
- **Ownership, borrows, lifetimes (section 3):** rustc proves them for the generated Rust (AGENTS, rule 1). RJC adds checks only where
  Java meets Rust: arguments from the JVM, shared storage, `@Columnar` methods.
- **Effects for tasks (section 7):** the [task graph](TASK-GRAPH-PLAN.md): ready-only dispatch, generations, leases, tasks that may be
  skipped, a reserve for tasks that must run.
- **Generations and versions (section 8):** `SharedStore` ids with generations ([shared storage](SHARED-STORAGE-PLAN.md)).
- **Differential checks (section 9):** examples against plain Java on every boundary and Java 8 to 25; library values against rustc.
- **One report by hand (section 5):** an LLVM remark ("write to a loop invariant address could not be vectorized") found a step 9 times
  too slow in the spark demo (D-2026-12-20-05).

## Differences from part 2

1. **No general fact engine first.** A fact is added when a measured speedup or a check needs it, at the place that needs it. rustc
   already proves ownership, aliasing and last use inside native code; a second engine would duplicate it (AGENTS, rule 1).
2. **The report comes first** (section 5 before section 3): it shows which facts are worth having.
3. **Guarantees on optimized code are a second stage**, next to the present one: an allocation LLVM removes may then pass, as part 2
   wants. The present stage stays the strict default.
4. **Contract annotations one at a time**, each checked at the caller or the boundary, never assumed: `@SameLength` first, because
   it removes bounds checks that can be measured.
5. **Incremental results are a runtime library on shared storage**, opt-in, with a version per chunk. A result is reused only when the
   effect check proves the function pure (no IO, no atomics, no unknown calls). Minecraft parts stay outside the core.
6. **JVM code inside RJC's scope is marked `@Jvm`** (owner decision 2026-12-07), not chosen by the build.
7. **Left until the report shows a need:** loop fusion across methods (LLVM fuses inside one native method; across JVM calls this is
   batching, which shared storage does), Perceus-style reuse (Rust moves already reuse), `@Shape`, a solver in the style of Alive2.
   RealtimeSanitizer needs nightly Rust: pending.

## Steps

1. [ ] Optimization report: rustc remarks (`-C remark=...`, `-C debuginfo`) mapped to Java lines through the `rjc-origin` marks of
   the generated Rust; `rjc_dev.py remarks <example>`. Done when the spark demo's old remark is found again by the tool on a copy of
   the slow form, and an example with a vectorized loop says so.
2. [ ] Guarantees on optimized IR as a second stage; a property names the stage it was proven at. Negative tests: an allocation that
   stays, a helper that allocates, the boundary's own costs reported separately.
3. [ ] `@SameLength` checked at the boundary, with a benchmark of the bounds checks it removes; negative tests for unequal lengths and
   for the same array passed twice.
4. [ ] Incremental results on `SharedStore`: versions per chunk, reuse only of proven-pure functions; the delayed-reader and
   world-reload test of part 2 (section 8).
5. [ ] The rest of part 2 only with a finding from the report or a measurement.

# Part 2: the owner's plan

## RJC — Information-Driven Compiler and Verified Optimization Plan

**Status:** Proposed design and implementation roadmap, 2026-12-22  
**Scope:** Java source compatibility, compiler analysis, native Rust lowering, JVM interoperability, shared component storage, and task scheduling. This document does not claim that the proposed features are already implemented.

### 1. Objective

RJC should use verified information about a program to remove unnecessary work, enforce safety, and protect performance from regressions. The developer writes ordinary Java; the compiler infers as much as it can, verifies explicit contracts, and explains what prevents additional optimizations.

Avoid ten separate subsystems with incompatible rules. Build a common fact and effect analysis framework on the existing typed RJC IR. Ownership, guarantees, columnar storage, native compilation, and task scheduling should consume the same facts.

Principles:

- Preserve observable Java behavior, including evaluation order, integer wrapping, exceptions, identity, synchronization, and floating-point semantics.
- Inference is preferred over annotation. An annotation is a checked requirement, not permission to assume an unproven fact.
- Strict verification profiles may reject unsupported code at build time. Ordinary compatible code may use the JVM path when chosen at build time. A required native method must not silently switch backends at runtime.
- A guarantee applies only to its declared scope, build configuration, target platform, and validated boundaries.
- Parallelism, SIMD, memory reuse, and native execution are optimization decisions, not automatic evidence of speed.
- Never move unnecessary work onto the frame-critical thread merely because a worker or resource is unavailable.

### 2. Research map

| Project | Mechanism worth studying | RJC application |
|---|---|---|
| [Koka / Perceus](https://github.com/koka-lang/koka) ([documentation](https://koka-lang.github.io/koka/doc/book.html)) | Last-use and ownership-sensitive allocation reuse | Reuse exclusively owned native value storage instead of allocating another record or component |
| [Julia AllocCheck](https://github.com/JuliaLang/AllocCheck.jl) | Inspect generated code and reachable calls for allocations | Verify that required allocation limits survive optimization; explicitly account for exception paths and entry wrappers |
| [OpenJDK IR Framework](https://github.com/openjdk/jdk/tree/master/test/hotspot/jtreg/compiler/lib/ir_framework) | Tests for expected and forbidden compiler IR patterns | Regression fixtures that verify optimization properties |
| [GHC](https://github.com/ghc/ghc/blob/master/docs/users_guide/using-optimisation.rst) | Demand, strictness, usage and representation analysis | Track fields used, escape, last use, demand, and specialized calling conventions without changing Java evaluation semantics |
| [Halide](https://github.com/halide/Halide/blob/main/tutorial/lesson_08_scheduling_2.cpp) | Separate algorithm from schedule; fusion, tiling, reuse | Fuse eligible component passes, batch calls, and compare scheduling strategies |
| [Swift region-based isolation](https://github.com/swiftlang/swift-evolution/blob/main/proposals/0414-region-based-isolation.md) | Analysis of connected isolation regions | Transfer whole exclusive regions to workers without unnecessary copying |
| [Dex](https://github.com/google-research/dex-lang) | Typed array shapes and indices | Verify dimensions, indexing, stride, contiguous ranges and useful specialization |
| [Kotlin contracts](https://github.com/JetBrains/kotlin/blob/master/libraries/stdlib/src/kotlin/contracts/ContractBuilder.kt) | Callback invocation cardinality | Verify synchronous callback usage, non-escape, invocation count and initialization contracts |
| [C# interpolated string handlers](https://github.com/dotnet/csharplang/blob/main/proposals/csharp-10.0/improved-interpolated-strings.md) | Conditional evaluation of expensive expressions | Explicit lazy computations for disabled logging and invisible objects; never implicitly omit observable Java evaluation |
| [Julia JET](https://github.com/aviatesk/JET.jl/blob/master/docs/src/optanalysis.md) | Diagnostics for missed optimization opportunities | Explain unresolved dispatch, aliasing, escape and unverified native boundaries |
| [Clang RealtimeSanitizer](https://github.com/llvm/llvm-project/blob/main/clang/docs/RealtimeSanitizer.md) | Detect unsafe operations in annotated real-time paths | Optional debug instrumentation for allocation, locks and blocking operations on frame-critical code |
| [LLVM MLIR dataflow](https://mlir.llvm.org/docs/Tutorials/DataFlowAnalysis/) | Propagating abstract facts through IR | Reusable compiler fact engine and conservative merging |
| [MLIR bufferization](https://mlir.llvm.org/docs/Bufferization/) | In-place storage decisions using use-def and alias analysis | Plan allocations, storage reuse, and temporary buffers after high-level transformations |
| [LLVM optimization remarks](https://llvm.org/docs/Remarks.html) and [rustc remark option](https://doc.rust-lang.org/rustc/codegen-options/index.html#remark) | Successful, missed, and analytical optimization diagnostics | Reuse rustc/LLVM reports rather than rebuilding every optimizer |
| [Alive2](https://github.com/AliveToolkit/alive2) | Translation validation for supported LLVM transformations | Inspiration for checking equivalence of RJC IR rewrites; not a complete Java-to-Rust correctness proof |

Treat these as implementation references, not dependencies to install wholesale. Use upstream licenses and provenance rules before borrowing source. Koka's dynamic reuse strategy is not necessarily the right cost model for RJC: prefer statically proven reuse where possible.

### 3. Common compiler fact system

Track facts about values, operations, memory objects, methods, call sites, and task regions.

| Domain | Initial facts | Later facts |
|---|---|---|
| Value | Type, nullability, integer range, known constant | Known bits, divisibility, monotonicity, uniformity, finite/NaN properties |
| Shape/layout | Length and dimensions, element size | Alignment, stride, layout, region bounds |
| Memory | Ownership, read/write permission, escape, last use, initialization | Alias sets, partition disjointness, reuse and locality |
| Execution | Call targets, effects, possible exceptions, thread affinity | Invocation count, stack bounds, loop bounds, recursion depth |
| Temporal state | Snapshot generation and lifetime | Dependency versions, dirty regions and result freshness |
| Backend | Chosen backend, explicit ABI | Verified generated artifact properties and optimization outcomes |

Each fact should carry:
 
- Subject and predicate, e.g. length(velocities) >= length(positions).
- Program point or region in which it is valid.
- Evidence: static derivation, validated boundary precondition, or trusted implementation summary.
- Dependencies on original code, method summaries, layouts and other facts.
- Validity limits such as target, ownership lifetime, immutable snapshot, or a branch condition.

Distinguish **proven**, **validated at boundary**, **observed only**, and **unknown**. Profiling may guide optimization choices, never establish unconditional correctness. Unknown facts must remain unknown rather than defaulting to true.

Use conservative dataflow over the current IR, propagate interprocedural summaries and invalidate facts after writes, escaping references, unknown calls, ownership transfer, changed method bodies or altered class/mixin assumptions. Merge branch facts conservatively; use bounded analysis and widening for loops. Cache method summaries using source/body fingerprints, dependency fingerprints, compiler version, target and policy. Do not cache across incompatible builds.

Illustrative Java contract syntax (exact names to be decided):

```java
void update(
    @Unique float[] positions,
    @ReadOnly @SameLength("positions") float[] velocities
) {
    for (int i = 0; i < positions.length; i++) {
        positions[i] += velocities[i];
    }
}
```

RJC must establish non-null inputs, length equality, and any needed alias and ownership constraints at the caller or a checked entry boundary. Separate arrays do not automatically prove non-overlap for arbitrary views. The strict native ABI must use valid Rust references only after exclusivity and lifetimes are established.

### 4. Guarantee semantics and backend verification

Separate three categories:

| Category | Examples |
|---|---|
| Semantic/safety | NO_UNDECLARED_ACCESS, NO_CONFLICTING_BORROWS, NO_ESCAPE, NO_INVALID_INDEX |
| Resource/effect | NO_HEAP_ALLOCATION, NO_BLOCKING_CALLS, MAX_SCRATCH_BYTES, NO_JVM_CALLBACKS |
| Generated artifact | NATIVE_REQUIRED, NO_BOXING, NO_UNRESOLVED_VIRTUAL_DISPATCH, NO_REDUNDANT_BOUNDS_CHECKS, required SIMD for specified loop/target |

Proposed API:

```java
@Guarantee({NO_HEAP_ALLOCATION, NO_JVM_CALLBACKS, NO_BLOCKING_CALLS})
@NativeRequired
void updatePositions(/* verified views */) {
    // Ordinary Java source.
}
```

The semantic/effect checker validates the source IR and transitive calls. The artifact verifier checks the optimized output and relevant reachable implementations (including helper calls and unresolved boundaries). Use actual post-optimization output, not only successful compiler remarks, as evidence for enforceable generated-code requirements. Account for link-time optimization and platform-specific binaries.

A source-level allocation may be permitted by a generated-code allocation guarantee when it is safely eliminated. Conversely, code with no visible allocation can violate the requirement through a helper, exception, wrapper or initialization.

Specify scope:

- Kernel only vs complete Java-to-native entry path.
- Normal completion vs all covered error paths.
- Warmed invocation vs initialization.
- Managed allocation vs native heap allocation vs fixed stack/scratch reuse.
- Named method, region, loop or whole call graph.
- Target CPU features and chosen backend.

AllocCheck is a useful reference precisely because its default behavior excludes exception-path allocations, and its dynamic entry wrapper can allocate. RJC must not conceal similar costs. An unverified external call cannot satisfy a transitive strict guarantee. A pure JVM JIT compilation cannot be claimed to have a stable native machine-code property simply from inspecting Java source.

Do not assume no explicit blocking implies a wall-clock deadline. OS scheduling, memory faults, GC, GPU waits, hardware variability and contention can still delay execution. Use deadlines and measured budgets as a separate level of assurance.

### 5. Optimization diagnostics and profiling

Capture result records from RJC passes and rustc optimization remarks, then map them to original Java symbols and source locations. Proposed output:

```text
updateEntities() [native kernel, x86-64]
  Native compilation: verified
  Heap allocation: verified none within kernel
  JVM callbacks: verified none
  Vectorization: missed
  Reason: potential overlapping memory views
  Evidence needed: disjoint partition ownership or compatible alias-safe kernel
  Estimated impact: prioritize based on measured profile, not guesswork
```

Use existing rustc capabilities such as `-C remark=all` in analysis builds; investigate structured LLVM remarks and optimized IR artifacts for the pinned toolchain. Store codegen evidence per target and configuration. A remark alone cannot prove that an optimization survived later passes.

Integrate with the profiler: hotness, input sizes, allocation volume, JNI/FFM boundary costs, p95/p99 latency, and worker queue delays. Filter missed opportunities by measured cost to avoid flooding developers. Show source and call paths. Compare build reports to detect new allocations, lost inlining, missing fusion, native boundary growth or newly unverified effects.

### 6. Storage reuse, loop fusion and shape-aware execution

#### Allocation reuse

An immutable-looking record operation can reuse native storage if old value access is impossible, layout is compatible, identity is unobservable, and no reader or snapshot retains the region. Never mutate an observable Java record object's fields or violate final-field publishing semantics.

Use owned RJC storage first rather than arbitrary JVM objects. Prefer last-use reuse and preallocated scratch over per-object runtime uniqueness scanning.

#### Loop fusion

Example:

```java
var transformed = transform(vertices);
var projected = project(transformed);
var visible = visibility(projected);
```

Eligible operations can become a single native loop that transforms, projects and evaluates visibility per element. Intermediate data need not be copied or allocated if it is not observable or consumed elsewhere. Preserve ordering, exceptions and dependencies; cross-element reads or visible intermediate state can prevent fusion.

Allow separate scheduling configuration (tiling, fusion, vectorization, worker partitions), but require safety checks and use benchmarks rather than considering more threads inherently better.

#### Shape and layout

```java
@Shape({16, 16, 16})
Block[] chunkSection;
```

Prove dimensions and indexing; do not treat shape as unchecked metadata. Track actual layout and stride; alignment must be verified for the underlying buffer, not assumed from Java array declarations. Specialize native kernels and field projections where safe, preserving null checks and observable evaluation.

### 7. Effects, callback contracts and background tasks

Use method summaries to describe read/write footprints, thread affinity, external effects, exceptions and whether callbacks escape or suspend. Region transfers should prove ownership of the connected mutable state. No unverified aliases, native retained pointers, or conflicting leases.

Callback contracts such as CalledExactlyOnce, DoesNotEscape, CalledOnSameThread and NeverConcurrent are independent predicates. Exactly-once alone does not establish any of the others. Check normal and exceptional paths according to the contract.

Explicit lazy arguments should use an API with deferred semantics (e.g. a supplier verified not to escape) rather than silently skipping an ordinary Java argument expression. Avoid skipping class initialization, exceptions, synchronization or other effects.

Feed the same effect summaries into the task graph. Disjoint verified operations can run concurrently; conflicts establish exclusion, but do not determine which operation logically needs to run first. Use explicit output/version dependencies to preserve intended ordering. Workers should only receive ready tasks; no waiting on predecessor jobs on a worker or frame thread. Use bounded queue admission, lifetimes and generation tokens to reject stale completion.

### 8. New proposal: incremental computation using dependency versions

A pure computation may be reused when all relevant inputs remain compatible. This can avoid processing unchanged entities entirely rather than just completing the same work faster.

Example dependencies:

| Task | Relevant inputs |
|---|---|
| Equipment render preparation | Equipment state, model/resource revision, render configuration |
| Entity transform | Position, rotation, interpolation parameters and camera-relative convention |
| Visibility | Camera/frustum, bounds, transforms and pass-specific rules |
| Pose calculation | Animation state, time, model and active effects |

For columnar stores, maintain optional version or dirty information at the cheapest useful granularity: store, component, chunk, dense range or entity. Measure metadata and write overhead. Avoid tracking every element by default if a chunk-level version is sufficient.

A reusable result key must include every dependency, world/entity generation, configuration and external resource revisions. Only deterministic effect-verified calculations with complete dependency information can skip recomputation automatically. Time-dependent state still changes even if no array elements were written. Never silently skip authoritative game updates.

Use bounded result ownership and leases. Acceptance scenario: park a reader on snapshot N; publish N+1 in the other slot; attempt optional N+2 while both slots are occupied; unload and reload before the old reader finishes. No frame wait, unbounded memory growth, inline work, early release or old-world publication. The reader keeps its lease until completion; late results cannot commit into the replacement world even if tick numbers repeat.

### 9. Correctness and regression prevention

Borrow the translation-validation principle from Alive2: compare eligible IR transformations against their original behavior, not just whether new code compiles. Alive2 is limited to supported LLVM transformations and does not support general interprocedural transformation verification; it cannot prove full Java-to-Rust equivalence by itself.

Use layered tests:

1. Static verifier golden tests: accepted and rejected contracts, aliased inputs, missing effects, dynamic calls and invalidated facts.
2. IR transformation tests: compare unoptimized and optimized RJC IR for supported kernels; use solver-based validation where practical.
3. Java/native differential tests: equality of outputs, wrapping integer arithmetic, exceptions, signed zero, NaNs, out-of-bounds access and observable effects.
4. Artifact regression tests: deliberately reintroduce allocation, callback, or unresolved dispatch and verify the strict build fails.
5. Lifecycle/concurrency tests: generation IDs, retained snapshot leases, delayed workers, failure propagation and disposal.
6. Benchmarks: realistic batches, small and large workloads, exact output checks, allocations, p95/p99 latency, frame budget, peak memory and compilation time. Compare fused serial kernels before scaling workers.

Run expensive proof and artifact validation in the developer build or CI, not in the published Minecraft hot path. Instrumentation is supplemental; passing runtime tests is not proof of absence of errors.

### 10. Implementation order

| Phase | Deliverable | First acceptance gate |
|---|---|---|
| 0 | Inspect existing typed IR, ownership/effect checks, native ABI and columnar storage; reuse existing structures | Document exact available proof hooks and avoid duplicate checker implementations |
| 1 | Minimal shared fact engine, source mapping, method-summary dependencies | Prove length, initialization, last-use and disjointness for the existing verified array kernel; reject contradictory or unknown strict facts |
| 2 | Post-optimization verifier and scope definitions | Kernel with no allocation passes; intentionally allocating transitive helper fails; wrapper costs are separately reported |
| 3 | Developer optimization report | Map at least one rustc missed vectorization remark to Java source; explain missing facts without guessing |
| 4 | Native reuse, shape and loop-fusion transformations | Match Java/native reference and reduce allocations or intermediate traffic on a representative existing component fixture |
| 5 | Task-region/callback effects and bounded scheduling | Ready-only dispatch; verify disjoint writes and reject unknown calls; no frame waits under saturation |
| 6 | Incremental dependency versions | Reuse unchanged equipment results; invalidate on equipment/model/world changes; pass delayed-reader and world-reload test |
| 7 | Broader profiling and optimization search | Compare measured throughput and tail latency across targets; guard against code size, compile-time and memory regressions |

Start with the existing native array and record pipeline rather than designing a new language or replacing the current compiler. Every stage should ship a small verified capability and a negative test before expanding to more Java features.

### 11. Success criteria

- Developers can use ordinary Java and receive understandable diagnostics rather than manually writing every proof.
- Strict guarantees cannot silently become optimistic hints or change backends at runtime.
- RJC can explain which fact enables or blocks a transformation and what evidence supports it.
- Optimization reports distinguish verified properties, observed performance and unsupported/unknown operations.
- Incremental work and native execution preserve behavior, bounded memory and ownership across task boundaries.
- Compiler overhead and runtime bookkeeping are measured, and unnecessary restrictions are avoided.
- Specific Minecraft improvements are demonstrated on end-to-end frame workloads, not extrapolated from microbenchmarks alone.

**Design direction:** infer widely, verify conservatively, optimize where justified, and make performance contracts explicit and testable.
