# Architecture and proposed specification

## Purpose
Build a reusable Java-compatible compiler, runtime and standard library that enforce Rust-inspired practices and expose predictable control over allocation, lifetime, layout, concurrency and generated code. Use it in Minecraft, TeamChat, Javelin and other Java projects. Rust is a reference, not a mandatory runtime. Performance means throughput, memory, startup and tail latency, not only average FPS. No compiler can guarantee globally optimal code or universal parity with Rust.

## Language and modes
Compatibility mode preserves Java observable behavior (identity, exceptions, evaluation order, initialization, synchronization, reflection, dispatch, class loading and GC semantics). Strict mode adds ownership, moves, immutable and exclusive mutable borrows, lifetimes, deterministic destruction, thread transfer, shared immutable ownership and explicit synchronized sharing. Syntax is provisional: investigate annotations versus language extensions and IDE/build tooling before freezing it. Java dependencies remain usable through explicit boundaries. Track unsafe operations and require documented contracts.

## Allocation and memory
Classify each allocation site as deterministic, managed (intentional JVM GC), or unresolved. Strict no-managed-allocation regions reject unresolved sites and unapproved managed allocations, including transitive calls; compatibility mode retains Java behavior. Track boxing, lambdas, varargs, exceptions, strings, reflection, class initialization and library calls; report unknown effects conservatively. Distinguish allocation-free from GC-pause-free: a JVM process may still collect other objects. Ordinary JVM heap objects cannot be individually exempted from GC or manually freed. Deterministic payloads use explicit storage; wrappers may still allocate unless eliminated or proven absent.

Study stack/scalar replacement, region/arena allocation, reusable buffers, packed structs, arrays, alignment, padding, cache locality, allocator strategies, fragmentation, reference counting for shared resources and deterministic cleanup. Preserve identity and escape semantics before transforming allocations. FFM (standard since JDK 22) is a candidate backend, not a commitment; compare heap arrays, direct buffers (not inherently deterministic release), and native allocation. Track peak heap/native memory and reclamation. Define zero initialization, bounds, alignment, integer overflow and failure behavior. Never free storage with outstanding borrows or GPU work.

## Ownership and effects
Use control-flow/data-flow analysis for moves, partial initialization, aliases, last-use lifetimes, branches, loops, exceptional exits, returns, fields, generics and interprocedural summaries. Permit multiple immutable borrows or one exclusive mutable borrow of overlapping storage; prove disjoint access where possible. Reject use after move/release, escaping local borrows, double release and unsafe thread transfers. Define cleanup on all supported exits, drop order and failure semantics. Track effects such as allocation, blocking, mutation, escape, synchronization and external/unknown calls. Separate static proofs from dynamic checks; eliminate checks only with valid proofs. Shared ownership requires explicit policy for cycles and synchronization. Study Rust Send/Sync, traits, monomorphization, variance, interior mutability and unsafe boundaries; do not assume direct Java equivalents.

### Stage 2 direction

Standard Java syntax is the intended user-facing baseline. In opt-in strict scopes,
infer ownership and borrowing where proof permits; annotations and configuration
provide constraints and explicit boundaries. Compatibility mode preserves Java
assignment, identity, and parameter semantics. The existing prototype syntax is
only a research vehicle; none of these Java rules is implemented yet.

Proposed configuration spans project, module, package hierarchy, type, member,
parameter, return, local and allocation. Specific settings may refine broader
settings only when inherited safety contracts remain satisfied. Recursive package
policy requires explicit compiler resolution; Java package annotations alone do not
provide inheritance. Compatibility, strict, deterministic and audit modes remain
design candidates, not implemented switches.

The proposed annotation-independent IR carries source and evidence provenance,
allocation identity and classification, places, aliases, ownership, loans, regions,
initialization, escape, cleanup, thread permissions, and effects. Control-flow
edges must include normal and exceptional exits; callbacks and suspension require
explicit models. Unknown effects and unverified external contracts remain unknown;
strict deterministic analysis must reject unresolved allocation effects. Ownership
does not imply off-heap or stack placement. Classifications are deterministic,
managed, eliminated, or unresolved, each with evidence. No optimization consumes a
fact until its proof and invalidation boundaries are defined.

The initial standalone Java experiment models explicit blocks, successor edges,
whole-place moves and uses. It computes possible moves to a fixed point, including
joins and loops. It is not yet wired into the frontend, and does not represent
inferred borrow lifetimes, exceptional cleanup, allocation or effects. A separate
experiment checks explicit shared and exclusive loans on whole-place names across
joins and loops, and rejects ending a loan that may be absent. The borrow-only
experiment has no ownership, exceptional edges or lifetime inference. A combined
experiment also checks owner access and moves against
active loans, tracks explicit release, and propagates state from explicit throw points to cleanup blocks.
The borrow-only experiment has an alternative conservative mode that treats all
place names as potentially overlapping. It can reject disjoint places and does
not infer aliases or supply a complete ownership proof.
The combined analysis offers the same conservative overlap assumption for loans,
owner accesses and transfers, and rejects simultaneous unproven owners. The
experimental deterministic gate uses that assumption; the exact-name entry points
remain research experiments, not evidence of disjoint Java objects.
Explicitly tracked ownership obligations can be checked at explicitly marked exits;
the experimental transfer operation carries an obligation to a fresh destination,
while the existing move operation transfers it out of the modeled scope.
The complete-graph gate rejects that bare move because it has no verified recipient;
the lower-level experimental analysis still models the escape. No external ownership
contract or return-boundary proof is implemented yet.
IR operation constructors require explicit access/loan kinds and nonblank owner
and loan names. This validates the model's inputs, not the identity or aliasing of
the Java values a future frontend may associate with them.
The standalone graph analysis does not itself generate cleanup or infer exception
edges. None of these analyses establishes general alias safety or is the finalized IR.

The Java source audit uses javac's public tree API to inventory explicit and selected
implicit allocation/effect sites as unresolved. It is read-only and does not claim
complete allocation coverage or a deterministic-scope proof.
Its experimental IR bridge preserves unresolved sites but deliberately prevents
success because a flat inventory does not establish complete control flow or effects.
The experimental ownership IR also records explicit allocation classifications
and evidence text. Its deterministic analysis rejects managed and unresolved sites
and does not trust deterministic or eliminated claims until evidence verification
exists. The read-only Java source frontend can feed this IR; no production
deterministic operating mode exists.

The separate Java ownership source frontend now lowers selected local buffer
operations and structured control flow to ownership IR. It resolves symbols using
javac and retains an unconditional incomplete-coverage diagnostic. It is not a
strict Java compiler mode. `docs/STAGE2-COVERAGE.md` lists supported constructs and
outstanding work, including exceptional control flow and external contracts.

## Compiler
Pipeline: parse → resolve types/symbols → lower to typed control-flow IR → ownership/lifetime/effect analysis → cleanup insertion → optimization → verification → backend → packaging. IR must represent exceptional edges, aliasing, memory effects, moves, borrows and source locations. Investigate Rust HIR/MIR and JVM constraints. Maintain diagnostics with source spans and actionable errors. Consider javac frontend reuse, existing parsers and class-file libraries before writing replacements; decide after research. Keep backend-neutral IR and versioned metadata for cross-module contracts.

Optimization candidates: constant folding/propagation, dead code, common subexpressions, inlining, devirtualization, escape analysis, scalar replacement, allocation removal, bounds-check elimination, loop transformations, vectorization, generic specialization, layout optimization and redundant synchronization removal. Preserve Java overflow, floating-point, exception, initialization and memory-model rules. Compare with optimizations already performed by HotSpot/Graal; avoid duplicating work without benefit. Verify every pass with differential tests and generated-code inspection. Support optimization reports and disabling individual passes.

## Backends
Initial JVM class files retain ordinary signatures, linking and interoperability. Study javac/class-file tooling and verifier requirements. JVM JIT still controls final machine code; bytecode optimization is not a replacement for it. Later investigate Graal/JVMCI integration and custom optimization phases, including deployment and version constraints. Native backend (LLVM or alternatives) for isolated modules first, then assess broader compilation. Native ABI, exceptions, callbacks, GC roots, safepoints, deoptimization, debugging and platform packaging require explicit designs. Do not assume closed-world AOT can support arbitrary dynamic classes.

### Stage 0 decision and prototype boundary (2026-12-04)

For the first executable milestone, use a deliberately small strict-only RJC syntax
and lower it to Java source, then invoke the installed `javac` to produce JVM class
files. This provides class-file validity, verifier checks and ordinary JVM execution
without implementing a class-file writer before source semantics are understood.
This is a prototype choice, not the permanent frontend/backend decision. A later
milestone will compare direct use of the JDK 24+ `java.lang.classfile` API, javac
integration, and third-party emitters after caller and test audits.

The first ownership payload is an explicitly owned integer buffer backed by
`java.lang.foreign.Arena` and `MemorySegment`. The owner uses a confined Arena;
closing it deterministically ends the native segment lifetime. Borrowed views are
ordinary JVM-managed wrappers around the segment. FFM bounds and scope checks stay
enabled. The limited prototype rejects simple straight-line use-after-release,
double release, use-after-move, and conflicting live borrows. It does not prove
cleanup on arbitrary exceptional control flow, Java interoperation, aliases,
branches, loops, fields, concurrency, or general lifetime soundness. Those remain
Stage 2/3 requirements, not inferred guarantees.

## Runtime and standard library
Provide memory regions, typed buffers, owned handles, borrowed views, packed data structures, primitive collections, strings, queues, atomics, synchronization, task scratch storage, allocators and diagnostics. Prefer APIs that make safe fast patterns natural. Study Agrona, fastutil, JCTools, Chronicle Bytes and Checker Framework as candidates/references; no dependency is mandatory. Avoid per-access wrapper allocation and unnecessary copies. Runtime checks should remain when static proofs are unavailable.

## Async and concurrency
Study rustc coroutine lowering, futures, polling, wakeups, pinning, cancellation, executor scheduling, work stealing, backpressure, atomics and memory ordering. Compare Tokio/futures-rs with Java virtual threads, executors and asynchronous APIs. Async state machines should retain only live state across suspension; borrowed resources must remain valid. Define cancellation cleanup, thread affinity, ownership transfer, synchronization and shutdown. Do not conflate Rust async syntax with an executor. Benchmark scheduling overhead and tail latency.

## Compatibility and versions
Version the RJC language, IR, runtime ABI and metadata separately from JDK targets. Use one core compiler with target-specific adapters and feature checks; investigate JDK 17, 21, 22+ and 25 as candidate targets, not promised support. A newer host JDK may emit older class files but must also validate target APIs. Maintain a tested matrix of JDK, OS, CPU, backend and application versions. Native artifacts may require Windows/Linux/macOS and x86-64/AArch64 builds. No silent fallback in strict mode; report compatibility fallbacks in other modes.

## Minecraft integration
Separate adapter modules by actual Minecraft version (including candidate 1.21 variants and 26.1). Preserve vanilla-facing classes, signatures and contracts while engine-owned storage becomes authoritative. Mixins/accessors/redirects bridge to custom storage; direct fields, constructors, identity, reflection and other mods require explicit handling. Investigate Fabric Loader and Mixin transformation order, class loaders, runtime-generated classes, transformed bytecode compilation and invalidation of analysis assumptions. Keep JVM fallback for unsupported dynamic paths, with diagnostics. Do not promise universal mod compatibility. First integration: packed chunk storage, vanilla-facing views, safe worker preparation, main-thread publication, render leases and unload cleanup. Measure frame-time spikes, allocation and loading latency. Later extend to rendering, world transitions and scheduling.

## Tooling
CLI, Gradle integration, diagnostics, allocation/effect reports, ownership visualizations, IR/bytecode dumps, profiling, reproducible benchmark runner and compatibility matrix. Proposed CLI: `rjc compile --target-jdk 25 --backend jvm --mode strict Example.rjc`. Not implemented. Maintain source maps and usable stack traces. Keep application-specific policies outside core.

### Build foundation (2026-12-04)

Use a Gradle multi-project build from the beginning: `compiler`, `runtime`,
`benchmarks`, and `examples`, using the Groovy DSL (`*.gradle`) per project
preference. The Gradle Wrapper is pinned to 9.9.3 because the
workspace host has JDK 25, while the Gradle and IntelliJ project default is JDK 22
to match the registered project SDK and the stable FFM baseline. Set
`-PrjcJavaVersion=25` or another installed version to select a different toolchain.
JUnit Jupiter 5.12.2 is the correctness-test framework, JMH 1.37 is the Java
benchmark harness, and Criterion 0.8.2 is the Rust comparison harness. The Cargo
task is optional when Cargo or the Rust fixture is absent. Maven publishing is
configured for the runtime artifact but no remote publication endpoint or release
credentials are configured. Gradle dependency locking and `Cargo.lock` pin
transitive build dependencies.

The executable Stage 1 compiler remains a Python prototype, invoked by Gradle
verification and sample-compilation tasks. Java-based ownership source analysis
is implemented separately, but a Java compilation frontend and code generator are
future work. A
dedicated RJC Gradle plugin and the proposed `rjc { strictOwnership ... }` DSL are
future work; no such plugin API exists yet. Benchmark fixtures are not equivalent
enough to support performance claims.
