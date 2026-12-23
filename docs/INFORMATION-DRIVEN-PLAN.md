# Information-driven compiler: facts, reports and verified speed

Added 2026-12-22. Part 1 is the working plan. Part 2 is the owner's text and part 3 the owner's addendum of the same day on
optimizations from other projects, both unchanged (headings one level down). Where they differ, part 1 holds (D-2026-12-22-01,
D-2026-12-22-04). Implemented so far: "Already there" and the ticked steps.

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
- **Aligned rows (part 3, section 3):** every column of a `SharedStore` has the same row order; removal keeps them aligned, ids are
  checked by generation. This is what EnTT's owning groups give.
- **Selections by hand (part 3, section 2):** the spark demo copies only the sparks on screen and searches the burnt-out ones natively,
  each written for its case.
- **Measured defaults (part 3, section 7):** the critical-call limit of 64 and the threshold for `parallel` were chosen by measurement.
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
7. **From part 3:** a general `Selection` over a `SharedStore` (a range, a bitset or a list of rows, valid for one version of the
   store) and grouping by key on top of it; the spark demo is the first fixture, not a new entity pipeline. Profile-guided builds
   (`-Cprofile-generate`/`-Cprofile-use`, stable rustc) as one experiment. `@Uniform` mostly repeats what LLVM does inside one kernel
   (hoisting, vectorizing) and is left. Constant and dictionary columns wait for a memory finding: each read from Java would need a
   branch. mimalloc would need a vendored crate (RJC calls rustc without cargo); RoaringBitmap loses to a plain bitset at 10,000 rows;
   egg, Souper, TVM and BOLT (Linux only) are research. Render passes and meshes stay outside the core.
8. **Left until the report shows a need:** loop fusion across methods (LLVM fuses inside one native method; across JVM calls this is
   batching, which shared storage does), Perceus-style reuse (Rust moves already reuse), `@Shape`, a solver in the style of Alive2.
   RealtimeSanitizer needs nightly Rust: pending.

## Steps

1. [x] Optimization report (D-2026-12-22-05): LLVM's loop vectorizer remarks (through `-C llvm-args`; `-C remark` alone does not
   give them) mapped to Java loops by `// rjc-loop` marks; `rjc_dev.py remarks <example>`, `--remarks=<file>` when packaging. The
   spark demo's old remark is not found again: the compiler no longer emits the slow form, and a copy of it was not kept. Left:
   remarks placed in inlined library code have no Java place (stable rustc prints no inlining chain).
2. [x] Guarantees on optimized IR as a second stage (D-2026-12-22-06): `@Guarantee(stage = OPTIMIZED)`, the library built from the
   examined code; each property names its stage; negative tests for allocations that stay and a helper that allocates; the boundary
   listed apart. Found: the result depends on the whole library (kept in a JAR for both boundaries, removed in an FFM-only one).
3. [x] `@SameLength` (D-2026-12-22-07): checked where the native method starts, for every caller; unequal lengths fail with a
   panic, the same array twice is tested. Benchmark: the bounds checks are gone from the IR, but no gain, because LLVM already
   versions such loops on the lengths (negative result).
4. [x] Incremental results on `SharedStore` (D-2026-12-22-08): `trackChunks` versions, `ChunkResults` reuses only the results
   of `PURE` methods the build proved; the delayed-reader and world-reload test passes. One changed chunk of 98: 2 µs against
   65 µs; a `set` is a few ns slower with versions.
5. [x] `Selection` over `SharedStore` (D-2026-12-22-09): range, bitset and row list, checked when made, refused after an element is
   added or removed. On the spark fixture with 4 passes it is 2 to 4 times faster than a full scan at 1 to 50 percent of 100,000;
   with one pass, or with everything selected, it is not faster, and a range matches the scan. The compact scratch batch is not built.
6. [x] Profile-guided native build (D-2026-12-22-10): on the spark demo 4 to 11 percent faster at the median, in 37 of 40
   pairs, so kept as the packager options `--profile-generate`/`--profile-use` (`-PrjcProfileGenerate`/`-PrjcProfileUse`).
7. [x] Grouping by key over a selection (D-2026-12-22-11): `Groups.byKey`, stable, checked, stale with its selection. Negative
   result: slower than a branch per element in every case measured (LLVM vectorizes the branchy loop; the grouped loop goes through
   an index); the grouping costs 2.3 to 4 ns a row.
8. [ ] The rest of parts 2 and 3 only with a finding from the report or a measurement. First survey (D-2026-12-22-12): the report
   over all 74 examples ([counts](../benchmarks/results/2026-12-22/remarks-all-examples.txt)) and the measurements of steps 1
   to 7 give no finding for any item left; the report's parser was fixed on the way. Stays open: run the report on each new
   kernel.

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

# Part 3: the owner's addendum

## RJC — GitHub Optimization Research Addendum

**Date:** December 22, 2026  
**Related design:** RJC Information-Driven Compiler Plan, Shared Storage Plan, and Task Graph Design.  
**Status:** Research and proposed implementation, not confirmed RJC features or benchmark results.

### 1. Objective

Investigate optimization mechanisms from compilers, databases, game engines, and performance-oriented libraries that can improve RJC beyond native execution, ownership, and automatic parallelism.

The central goal is to reduce the actual amount of work, memory traffic, and scheduling overhead before adding more threads. Use the existing typed IR, shared-store abstractions, compiler guarantees, and native runtime rather than creating incompatible new systems.

Every proposed optimization must preserve Java behavior, data ownership, stable entity identity, and compatibility. Use conservative inference and checked contracts. Do not add per-entity bookkeeping or performance restrictions unless measurements justify the cost.

### 2. DuckDB: selection vectors and logical compaction

**Sources:** [DuckDB vector representations](https://github.com/duckdb/duckdb-web/blob/main/docs/current/internals/vector.md), [SIGMOD 2025 research repository](https://github.com/embryo-labs/Chunk-Compaction-in-Vectorized-Execution), [merged DuckDB pull request #14956](https://github.com/duckdb/duckdb/pull/14956).

**Implemented mechanism:** Selection vectors describe which rows are relevant without copying the complete data. The merged DuckDB hash-join implementation consolidates fragmented output chunks by combining selection vectors and gathering payloads together.

#### RJC application

Suppose a world has 10,000 entities, but only 800 are visible in a particular render pass. Instead of repeatedly scanning 10,000 objects or copying their complete components, build a bounded selection of the 800 row indices and pass it to downstream kernels.

Illustrative API (not finalized):

```java
Selection visible = entities.select(isVisible);
visible.forEach(prepareRender);
```

Internally:

```text
Entity storage:     10,000 rows
Visibility mask:   10,000 bits
Selected rows:        800 indices
Render preparation:   800 rows
```

Use the cheapest representation for the workload:

- Dense contiguous range for nearly all rows.
- Bitmask for set operations.
- Compact index list when relatively few rows survive.
- Contiguous scratch batch when repeated indirect loads cost more than gathering once.

A second-stage filter can refine the existing selection. Combine underfilled batches when that reduces scheduling and vector overhead, while respecting frame deadlines. Do not wait indefinitely for a full batch.

**Safety:** Selection indices are valid for their associated storage version or lease, not permanent entity IDs. Preserve observable row ordering where required. Validate selection lifetime and reject stale selections after structural changes. Avoid copying live Java objects or changing user-visible behavior.

**Acceptance test:** Compare full scanning, stable compact selection, bitmask iteration, and compact scratch batches over 10k entities at multiple visibility ratios (1%, 10%, 50%, 100%). Include mask creation, downstream work, and native boundary costs in the measurements. Require identical selected IDs and outputs.

**Priority:** Very high. This is directly relevant to our existing shared arrays and render-preparation pipeline.

### 3. EnTT: aligned component storage

**Source:** [EnTT entity documentation and full-owning groups](https://github.com/skypjack/entt/blob/main/docs/md/entity.md#full-owning-groups).

**Implemented mechanism:** EnTT groups can arrange selected component pools in a shared row order. This lets a multi-component query iterate several packed arrays without resolving each component through a separate entity lookup. There are tradeoffs: pool rearrangement affects sorting, mutation cost, and ownership constraints.

#### RJC application

```text
Row     Position     Velocity     Animation
0       Entity A     Entity A     Entity A
1       Entity B     Entity B     Entity B
2       Entity C     Entity C     Entity C
```

An eligible movement kernel can load position and velocity using one row index rather than repeated entity ID resolution.

```java
// Illustrative compiler declaration.
@CoLocated({Position.class, Velocity.class})
class MovingEntityStore {}
```

Reuse existing common row layouts first. Do not physically reorder unrelated components just to improve one rare query. Group components based on proven task access patterns and measured frequency. If internal reordering is allowed, preserve stable generation-checked handles through an ID-to-row mapping and restrict structural changes to an exclusive publication phase.

**Safety:** No relocation while a reader holds a view. Respect deterministic or observable iteration order. Do not expose movable storage addresses as durable identity. Structural changes must update all aligned columns and index maps atomically within the storage ownership protocol.

**Acceptance test:** Compare direct aligned row access against independent component lookups, including insertion/removal cost. Verify stable entity handles, stable-order requirements, and snapshot leases across churn.

**Priority:** Very high if the current SharedStore does not already provide aligned rows for the relevant components; otherwise reuse the existing mechanism.

### 4. Intel ISPC: uniform values and coherent batches

**Source:** [Intel ISPC repository](https://github.com/ispc/ispc).

**Project-reported claim:** The README describes gains often at least 3x on four-lane SSE and 5–6x on eight-lane AVX for suitable programs. This is not a benchmark of RJC, Java, Minecraft, or every workload.

**Implemented mechanism:** Single-program multiple-data compilation maps instances to hardware vector lanes. ISPC distinguishes values shared across a group from values varying by lane. It can exploit coherent control flow and avoid redundant per-lane calculations when safe.

#### RJC application

Group independent render work by immutable model, compatible animation mode, material, or other behavior when grouping reduces branch divergence and memory traffic.

```text
Mixed work:   A B A C B A C B
Grouped work: A A A | B B B | C C
```

A verified uniform value can be computed once and broadcast across the batch instead of recomputed for every entity.

Illustrative declarations:

```java
@BatchKernel
void prepare(@Uniform RenderConfig config, @Varying EntityView entity) {
    // Ordinary Java algorithm, lowered only when verified.
}
```

Do not assume a batch is uniform from profiler observations. Prove uniformity from batch construction, frozen configuration, or a validated partition invariant. SIMD transformations must respect floating-point behavior, exceptions, and inter-element dependencies. Reordering is allowed only when effect analysis proves order independence, or when results can be restored to the required order.

**Acceptance test:** Compare mixed and grouped modes with different distributions and batch sizes; include grouping overhead and stable result reconstruction. Inspect generated native code and exact outputs.

**Priority:** High for entity render preparation and fused native kernels.

### 5. DuckDB: constant and dictionary vectors

**Source:** [DuckDB vector documentation](https://github.com/duckdb/duckdb-web/blob/main/docs/current/internals/vector.md).

**Implemented mechanism:** Different logical vector representations avoid materializing redundant values. Constant vectors contain a value shared by the logical rows; dictionary vectors retain a child vector and a selection mapping.

#### RJC application

A store of 10,000 entities may have the same default scale or model configuration. Instead of storing 10,000 identical values, a column may be represented as a single constant. Immutable shared configurations can use a dictionary of values with compact per-row IDs.

```text
Flat:        [1.0, 1.0, 1.0, 1.0, ...]
Constant:    value=1.0, length=10000
Dictionary: values=[defaultModel, alternateModel], indices=[0, 0, 1, ...]
```

When a mutable row changes, transition safely to another representation, such as a dense column or bounded sparse overrides plus a default. Dispatch per batch/layout, not per element where possible. Preserve equality, identity and update semantics. A shared immutable value is not permission to merge distinguishable mutable Java objects.

**Acceptance test:** Compare memory, reads and mutations for constant, mostly-default, and high-variation columns. Benchmark materialization cost and verify snapshot compatibility.

**Priority:** Medium-high for suitable fields; avoid adding representation complexity to every column automatically.

### 6. Other verified project mechanisms

| Project | Implemented mechanism | Proposed RJC use |
|---|---|---|
| [RoaringBitmap](https://github.com/RoaringBitmap/RoaringBitmap) | Compressed sets with efficient set operations | Combine component presence, visibility, and dirty-state filters. Compare against ordinary bitsets: compression is not necessarily faster for small or dense universes. |
| [mimalloc](https://github.com/microsoft/mimalloc) | Fine-grained free lists and separate handling of local versus concurrent frees | Improve temporal allocation locality and reduce allocator contention. Study techniques before changing the runtime allocator; use native ownership and bounded scratch storage first. |
| [Graal/Truffle](https://github.com/oracle/graal/blob/master/truffle/docs/PartialEvaluation.md) | Partial evaluation of stable interpreter state, with runtime specialization and invalidation | Adapt proven static specialization for known configuration values. Generate direct kernels without unnecessary branches when assumptions are verified at build time or an explicit boundary. Do not copy Truffle's speculative runtime behavior wholesale. |
| [meshoptimizer](https://github.com/zeux/meshoptimizer) | Vertex/index reordering, cache/fetch optimization, meshlet generation and other rendering optimizations | Optimize immutable meshes during asset processing or asynchronous preparation. Preserve geometry attributes, transparency ordering, primitive IDs and other observable rendering semantics. |
| [LLVM BOLT](https://github.com/llvm/llvm-project/blob/main/bolt/docs/OptimizingClang.md) | Profile-driven code layout optimization after linking | Improve instruction-cache and branch locality in sufficiently large native binaries. Requires supported binary formats, profiling and toolchain integration; evaluate on Linux first if applicable. |
| [Apache TVM MetaSchedule](https://github.com/apache/tvm/blob/main/docs/deep_dive/tensor_ir/tutorials/meta_schedule.py) | Search-based schedule generation, measurement, cost modeling and a tuning database | Developer-time automatic tuning of verified native kernels. Cache results per target and code fingerprint. |
| [egg](https://github.com/egraphs-good/egg) | E-graphs and equality saturation | Explore multiple provably equivalent expressions, then select a low-cost form. Restrict initial use to supported pure integer operations and bound analysis time/memory. |
| [Souper](https://github.com/google/souper) | Solver-assisted discovery of missed LLVM integer transformations | Research inspiration for finding reusable optimization rules. Archived repository, not recommended as a runtime dependency; validate all rules against RJC's exact Java semantics. |

#### Claims and evidence

- **ISPC:** The reported 3x+ SSE and 5–6x AVX gains are upstream's claims for suitable workloads, not a promised speedup for RJC.
- **BOLT:** The project's Clang-7 tutorial documents an end-to-end build reduction from 202.72 seconds to 180.11 seconds on a 48-core Haswell system after applying BOLT to a PGO+LTO compiler. Instruction-cache misses per thousand instructions dropped from around 22 to 15 while instruction counts were approximately unchanged. This is a concrete example of improving code placement rather than changing the algorithm; it does not establish a Minecraft speedup.
- **DuckDB:** Logical compaction is confirmed merged through pull request #14956 on November 25, 2024. The PR covers hash joins; adaptation to render selections is an RJC proposal.
- **EnTT, meshoptimizer, mimalloc, RoaringBitmap, TVM, egg and Graal:** Their repositories document the relevant techniques. No numerical RJC performance claim is made for any of them.
- **Souper:** Study its solver strategy and limitations. The archived project documents known undefined-behavior-model issues in its [instruction reference](https://github.com/google/souper/blob/main/docs/InstRef.md); its transformations are not automatically trustworthy for RJC.

No benchmark has been run against the current RJC implementation for this addendum. Claims must be established through our own tests.

### 7. Developer-time RJC auto-tuning

The information-driven compiler plan allows RJC to understand which optimizations are legal. Auto-tuning would determine which *legal* option actually performs best.

```text
Java source
    ↓
Typed IR + checked facts/effects
    ↓
Generate legal candidate kernels
    ↓
Verify semantics / run differential tests
    ↓
Benchmark representative workloads
    ↓
Choose target-specific strategy
    ↓
Publish verified native artifact + tuning record
```

Candidate choices:

- Batch size and tile size.
- Fused versus separate loops.
- Flat, selected, or aligned storage access.
- Scalar versus SIMD.
- Serial versus parallel.
- Scratch reuse and eligible layout alternatives.

Use a bounded optimization search, fixed reproducible configurations, cached results and representative workloads. Compiler or solver timeout must not cause unsafe code or unbounded build time. Record the CPU target, compiler/toolchain version, input shape distributions, code hash, correctness results, p95/p99 timings, memory and code-size cost. Retest when inputs, contracts, target, or implementation changes.

Prefer an optimized artifact chosen at developer build time or a validated platform-selection boundary, rather than searching for a faster strategy inside the frame loop. Performance observations inform the choice; the legal transformation requires independent semantic evidence. Differential tests supplement proof, not replace it.

### 8. Suggested order of implementation

1. **Selection representation and stable compaction.** Add range/bitmap/index variants on top of existing shared storage, with versioned lease and exact-result tests.
2. **Aligned row access and fused kernels.** Reuse existing alignment if already available; compare direct iteration against stable ID lookups.
3. **Uniform and coherent-batch analysis.** Add verified grouping, constant broadcasting, and scalar/SIMD cost measurements.
4. **Representation-aware columns.** Start with immutable or frozen default-heavy fields; benchmark mutation economics.
5. **Offline kernel auto-tuning.** Introduce a small candidate runner and reproducible database, expanding only after correctness and cost tests.
6. **Targeted secondary experiments.** Compare bitmaps, allocator strategies, mesh optimization and PGO/BOLT only where profiles show the relevant bottleneck. Explore solver-based peephole optimization after the fact and guarantee system is mature.

#### First benchmark fixture

Run a native fused entity preparation pipeline with 10,000 records, variable visibility ratios and animation/model distributions. Compare:

- Existing serial baseline with exact output.
- Dense SIMD and fused kernel.
- Stable selection vectors over shared columns.
- Coherent batch grouping.
- Multiple worker partitions only where justified.

Record the complete cost including data acquisition, selection creation, grouping, scheduling, native wrappers, allocations, publication and cleanup, not just the inner math. Use repeatable checksums and stable entity IDs; measure tail latency and memory, not merely throughput. Verify no frame wait, no unbounded allocation, and no stale publication when work crosses a world unload or resource reload.

**Decision:** Prioritize eliminating redundant work and memory traffic before introducing additional threads or compiler complexity. These are complementary mechanisms, not reasons to rewrite the existing RJC architecture.
