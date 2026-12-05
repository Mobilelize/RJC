# RJC — continuous implementation plan

## Mission and execution contract

Provide Rust's language, safety, execution, and tooling capabilities through Java
syntax, with ordinary Java interoperability. Use the [capability registry](RUST-CAPABILITIES.md)
to track research and coverage across milestones.
Build a usable Rust-inspired Java compiler and runtime, not an annotation library or a collection of disconnected experiments. Work in the existing repository. Read AGENTS.md, architecture, roadmap, coverage, research ledger and benchmark results. Inspect Git status and staged changes; preserve user work. Reconcile this plan with actual code and report discrepancies. Do not restart the project.

Execute the milestones below in dependency order. A milestone is a checkpoint, not a request for permission. After implementing, testing and documenting one milestone, immediately start the next within the available execution budget. Do not stop merely to report progress, offer options, or ask whether to continue. Make reversible engineering decisions independently, record them, and use conservative defaults. Ask only when genuinely blocked by permissions, missing essential inputs, destructive changes or incompatible requirements. If one optional feature is blocked, document it and proceed with independent work. Never bypass safety to pass a gate. Do not claim background execution or unlimited session capacity. If the session must end, update docs/IMPLEMENTATION-STATUS.md with exact next commands, remaining tests, changed files and the next actionable task. Resume from that file next time.

## Baseline (reported by handoff, not independently verified)
Gradle Groovy multi-module build, reported wrapper 9.9.3 and JDK 22. Python straight-line prototype generates Java and invokes javac. Java OwnershipAnalysis and JavaOwnershipControlFlow implement partial whole-place flow analysis; JavaOwnershipUnitAudit always fails closed. RjcBuffer, RjcOwnedBuffer and RjcIntVector provide checked FFM resources. 262 JUnit tests reportedly passed. Existing benchmarks show checked buffer access slower than arrays and move handles allocating 24 B/op in a short run. Rust 1.91.0 and OpenJDK jdk-25+36 snapshots are available according to handoff. Full upstream harnesses have not run. Verify all these claims locally.

## Product targets
- RJC 0.1: ordinary Java input, working strict compilation for a documented subset, runnable class files, deterministic resources, meaningful errors and Gradle integration.
- RJC 0.2: interprocedural ownership, broader Java coverage, generated cleanup, concurrency and verified allocation policies.
- RJC 0.3: ownership-aware lowering and measurable optimization, reusable standard library, multi-JDK support and application pilots.
- Later: expanded Rust mechanisms, async lowering, Graal/JVMCI and optional native backend. Do not claim full Rust equivalence or universal speed.

These releases are milestones toward a broader end-state, not a ceiling on RJC.
The intended platform has four capability levels: (0) ordinary Java compatibility
and auditing; (1) opt-in compile-time ownership/lifetime/effect safety; (2) automatic
memory and bytecode transformations driven by verified compiler facts; and (3)
aggressive specialization, layout/loop/vector optimization, deeper JIT/AOT
integration, and optional native modules. JVM class files remain the primary
compatibility backend. Runtime wrappers are an initial representation and a tool
for dynamic boundaries, not the permanent requirement for every source-level
borrow or owner. Compiler-native ownership and proof-driven removal of wrappers,
borrow tracking, checks and allocations are explicit research and implementation
goals.

The compiler should investigate ordinary Java allocations automatically and choose
only a representation that preserves observable semantics: allocation elimination,
scalar replacement, stack or inline storage where supported, deterministic regions,
reusable/native storage, or ordinary JVM heap. Ownership is distinct from placement.
Each decision should be explainable by source location, evidence, selected
representation and unresolved boundaries. The optimizer must actively pursue
measurable improvements against optimized Java, checked RJC and equivalent Rust
workloads; no universal parity claim is implied. RJC runtime services may include
allocators, collections, concurrency, async execution and scheduling where they
provide a demonstrated benefit, while reusing JVM services when those satisfy the
required contract.

## Architecture and invariants
Use existing javac attributed trees and symbols initially; do not write a Java parser from scratch. Own the semantic IR, analysis, transformations and verification. Emit standard JVM class files using javac initially; investigate supported compiler APIs and avoid unstable internals unless isolated behind a version adapter. Python prototype is a regression fixture, not the production frontend. Separate policy resolution, frontend, CFG, ownership/effects, allocation analysis, lowering, optimization, backend, diagnostics and runtime. Keep Minecraft out of core. Java compatibility mode preserves identity, aliasing, exception order, dispatch and observable behavior. Strict rules apply to opted-in resources/scopes. No ordinary heap object becomes non-GC by annotation. Unknown effects are conservative; untrusted code cannot certify itself. Track safety proofs separately from performance hypotheses.

## M0 — establish reproducible baseline
Run gradlew.bat --version, java -version, javac -version, git status, gradlew.bat check and existing examples. Verify wrapper availability, toolchains and Rust comparison command from docs. Record exact results, dependencies and test counts; do not fabricate success. Repair reproducibility issues without replacing the existing build. Add a single local verification task and machine-readable status. Exit: clean reproducible build or documented environment blocker, existing regressions retained.

## M1 — first end-to-end strict Java compiler (highest priority)
1. Define a narrow supported Java subset: local RjcOwnedBuffer creation, primitive expressions, explicit move, reads/writes, shared/exclusive views, supported try-with-resources, and a simple main method. Allow only verified external calls; include a controlled output API or verified println contract for demo. Reject unsupported constructs, not entire valid units by default.
2. Introduce coverage states VERIFIED, REJECTED, UNKNOWN, and distinguish audit findings from compile errors. Replace unconditional incomplete-coverage failure only when the entire relevant unit has been accounted for. Inventory constructors, implicit members, fields, initializers and nested types; prove harmless or reject.
3. Reuse JavaOwnershipControlFlow and OwnershipAnalysis; connect diagnostics to source spans. Check all reachable paths and explicitly account for exceptional edges. Use runtime symbol identity and trusted implementation metadata, not method names alone.
4. Build a Java CLI with proposed commands rjc audit, rjc check, rjc compile. Support source files, classpath, output directory, target and policy. Use attributed javac analysis before emission. Stage class output in a temporary directory; publish only after verification and successful compilation. Prevent stale outputs from being mistaken for a successful build. Nonzero exit for rejected/unknown strict input.
5. Add valid Java demo and invalid move, borrow, close, unknown call and unsupported construct fixtures. Run valid class on ordinary JVM. Verify normal and exceptional cleanup using existing try-with-resources; generated cleanup comes later. Test no output publication on failure.
6. Add Gradle tasks for strict compile and end-to-end tests. Update README with actual runnable commands.
Exit: one ordinary Java program compiles and runs via RJC, invalid programs fail before publication, and existing tests pass. Do not expand the IR endlessly before this gate works.

## M2 — policy and ownership contracts
Separate safety, memory and optimization policies; strict ownership must not imply deterministic memory, and aggressive optimization must not silently relax Java semantics. Define independently configurable project/module/package/class/method/resource scopes, precedence and conflicts, including explicit recursive package inheritance. Narrow scopes cannot weaken inherited API guarantees. Compatibility mode may retain Java behavior; a required strict memory constraint rejects unresolved allocation and unverified effects with an origin and call path. A `rjc.toml` surface is illustrative until format and precedence are implemented. Start contracts for owned, borrowed, mutable, managed and external effects only when the compiler consumes and validates them. Infer local ownership/read-only borrowing where proven; do not default parameters to transfer. Define move vs alias, borrow vs copy, return transfer, reborrow and shared mutation. Add tests for policy axes, package-info, incompatible overrides, and strict requirement failure. Exit: independently selectable project policy with local refinements and consistent fail-closed diagnostics.

## M3 — control flow and complete coverage

An early M8 experiment proceeds alongside M2 to test the complete proof-to-emission
path. The single-block array transformation informs the typed-place and lowering
interfaces. The full M8 gate stays in place. [Architecture decision](ARCHITECTURE.md#d-2026-12-05-03--early-jvm-optimization-and-proof-boundary)
Extend CFG to evaluation order, short circuit, conditional expressions, assignments, loops, break/continue, switch, returns, throw, try/catch/finally and resource initialization failures. Handle implicit constructors, field initialization and static initialization or explicitly reject unsupported cases. Model exceptional edges at actual throwing operations. Implement fixed-point convergence, conservative joins, definite initialization, reassignment and flow-sensitive aliases. Keep unreachable code handling consistent with Java. Add differential tests for observable order and exceptions. Exit: realistic multi-method Java examples accepted, unknown constructs precisely identified, no false acceptance in negative suite.

## M4 — interprocedural effects and trust boundaries

Include typed outcomes, nullability, and Java exception boundaries in method
summaries. Start with attributed direct result-use checking, then model success and
failure paths, caller obligations, and explicit conversions. Verify cleanup on
early propagation before optimizing a result representation.
Define separate summaries for allocation, copying, mutation, aliasing, escape/retention, blocking, synchronization, boxing, dispatch certainty, exceptions, cleanup, ownership transfer, return lifetime, callbacks and thread access. Infer summaries for analyzed methods; solve recursive call graphs conservatively. Propagate requirements such as no managed allocation or no blocking through verified call paths and report the source operation and callers. Keep cost estimates separate from verified effect facts. Validate declared contracts against bodies. Support separate compilation with versioned summaries and dependency fingerprints. Treat dynamic dispatch using verified targets or conservative contracts; check overrides. Reflection, JNI, method handles, class loading, unsafe code and Mixins require explicit boundary policy. Bind trusted runtime contracts to implementation versions/hashes; acknowledge compile-time hashes alone cannot prevent runtime replacement. Define trusted deployment assumptions and runtime checks for open-world use. Exit: ownership and effects across methods/modules with negative tests for lying contracts and incompatible overrides.

## M5 — Rust-inspired lifetime and place analysis
Study pinned rustc MIR, borrowck, move paths, region inference and drop elaboration source and tests. Implement liveness-based loan ending, lifetime constraints and elision, projections and field-sensitive places, disjoint slices, partial initialization/moves, nested reborrows and parent suspension. Investigate two-phase borrowing only after ordinary loans are sound. Model loops and exceptional paths. Distinguish reference lifetime from allocation lifetime. Test positive/negative equivalents against rustc where semantics correspond; record differences. Exit: verified examples with multiple scopes, returned borrows, disjoint fields and nested loans; unsupported mechanisms remain explicitly rejected.

## M6 — cleanup lowering and executable IR
Introduce typed lowering IR with explicit cleanup obligations and source maps. Generate cleanup for owned resources on normal and exceptional exits, including partial initialization, transfer, early return, cleanup failure and suppressed exceptions. Preserve Java evaluation order and try-with-resources semantics where applicable. Do not rely on finalizers or Cleaner for deterministic release. Ensure exactly-once release and no cleanup after transfer. Use source generation or bytecode transformation chosen from evidence; keep backend replaceable. Reverify transformed output. Exit: Java demo without manually written close calls for supported owned resources, fault-injection tests for all cleanup paths.

## M7 — allocation and deterministic mode
Track explicit and implicit allocation sites, including boxing, varargs, lambdas, iterators, strings, exceptions, wrapper handles and external calls. Classify deterministic, managed, eliminated, unresolved; distinguish intended classification from verified emitted behavior. Track payload and wrapper separately. Report scope, source, reason, confidence and call effects. Define whether policy covers normal path, exceptional path and transitive calls; default strict policy must not hide exclusions. NoGCAllocation cannot guarantee absence of JVM internal allocations or GC pauses. Unresolved strict allocations fail; managed exceptions explicit. Use FFM regions and packed primitive storage; do not move arbitrary identity-bearing objects off heap. Verify with bytecode inspection and JFR/JMH allocation profiling. Exit: deterministic workload with documented allocation guarantees and negative hidden-allocation tests.

## M8 — optimizer and memory lowering
Build optimization passes consuming verified IR facts. Start with removal of redundant wrapper creation, ownership handle churn, provably unnecessary checks, scalar replacement opportunities, constant propagation and dead work. Preserve exceptions, volatile operations, synchronization, identity and memory safety. Never remove FFM safety checks merely because a source annotation exists. Compare existing checked runtime, optimized RJC and Java baseline. Add pass toggles, before/after IR dumps, differential tests and rollback for regressions. Investigate packed layouts, specialization, inlining, loop optimization and vectorization after first measurable win. Distinguish javac bytecode transformations from JIT machine-code optimization. Exit: at least one reproducible improvement over existing RJC implementation without correctness regression; report Java/Rust comparisons even if slower.

## M9 — runtime library and concurrency
Extend existing buffer/vector rather than duplicate them. Add scoped arenas, owned values, shared immutable handles, reference counting and weak handles inspired by Box/Rc/Arc/Weak where semantics fit. Investigate cycles, atomic refcounts, interior mutability, address stability and pinning. Implement Send/Sync-like contracts and safe ownership transfer using suitable memory backends; confined FFM segments cannot simply change threads. Design explicit handoff, shared arenas, synchronization and publication under Java memory model. Add queues, task scopes, cancellation and cleanup; compare existing Java concurrency primitives before inventing replacements. Test races with stress tests/jcstress where applicable. Exit: producer/consumer ownership transfer, shared read and cancellation examples with no leaks or illegal access.

## M10 — Gradle integration and distribution
Implement real local Gradle plugin or included build, not a fictional published plugin ID. Wire Java compilation gate, runtime dependency, toolchains, diagnostics, policy and reports. Prevent unverified class publication and account for annotation processors/generated sources; reject or analyze them in strict mode. Test incremental builds, cache invalidation, dependency summary changes and multi-module compilation. Provide sample external project using local publication/composite build. Runtime jar ships with application; compiler is build-time tooling. No separate end-user installation for JVM backend. Exit: fresh external Java project can adopt RJC with documented build configuration and run without compiler installed at runtime.

## M11 — version compatibility and release engineering
Start with verified JDK 22 baseline. Add selected supported JDKs (e.g. 21 and 25 only after backend feasibility checks); do not claim JDK 21 FFM compatibility with finalized API. Separate compiler host JDK, source level, bytecode target and runtime backend. Unsupported combinations fail clearly. Use CI matrix for Windows/Linux/macOS and available architectures; distinguish tested from planned. Add release artifacts, reproducible build metadata, licenses, versioned contracts and upgrade tests. Exit: documented tested matrix and installable release candidate.

## M12 — benchmark laboratory and real workloads
Use JMH forks/warmup and Criterion release builds, equivalent algorithms/data/input and checksums. Measure cold start separately from steady state; record hardware, JDK, GC, rustc, flags, memory, allocations, throughput and latency. Include arrays, buffers, vector growth, ownership transfer, allocation/release, parallel queues, chunk-like storage and complete decode/process/publish pipeline. Compare ordinary Java, optimized Java, checked RJC, optimized RJC, Rust; Graal when available. Keep raw results and uncertainty. Existing short measurements are not a performance claim. No arbitrary speed target overrides correctness. Exit: reproducible benchmark suite and honest report identifying wins, losses and next bottlenecks.

## M13 — application pilots and later compiler research
First integrate a small independent Java library, then a Minecraft adapter for one chunk-like workload. Keep vanilla signatures, identity and contracts where required; avoid duplicate authoritative storage. Treat transformed classes and mod calls as open-world boundaries; provide fallback and diagnostics. Test startup, p95/p99 frame times, GC, memory and compatibility. Keep version-specific adapters outside RJC core. Research async state machines, ownership across suspension, cancellation, pinning, Tokio/futures scheduling, virtual threads, specialization and native compilation. Graal/JVMCI integration and LLVM/native backend are separate experimental targets, not prerequisites for usable RJC. Native modules need platform packaging and boundary tests. Maintain a ledger of every deferred Rust mechanism and why it is deferred.

## Continuous verification and completion rules
For every feature: positive and negative tests, exceptional paths, unknown effects, regression test, documentation, actual command results. For transformations: differential behavior and generated output inspection. For performance claims: reproducible benchmark. Pin upstream revisions, record file/symbol/line evidence and licenses; research in parallel with implementation where independent, not as an endless prerequisite. Do not invent upstream findings or skip hard features silently. Maintain docs/IMPLEMENTATION-STATUS.md with milestone, completed items, remaining items, exact commands/results, known limitations, decisions and next task. A green test count alone does not certify arbitrary Java.

## Minimum release acceptance checklist
- Ordinary .java source accepted through RJC strict gate and executable on supported JVM.
- Invalid ownership and unknown strict effects rejected without publishing output.
- Hierarchical policies and useful source diagnostics.
- Verified ownership across methods, supported control flow and deterministic cleanup.
- Allocation report and explicit managed boundaries; runtime wrappers accounted for.
- At least one ownership-aware optimization with correctness and measured results.
- External Gradle project integration, runtime artifact, documented supported subset and JDK matrix.
- Reproducible tests and Java/Rust benchmarks, honest limitations.

Start now with M0, then M1. Continue through subsequent milestones without asking for routine approval. The immediate objective is the first working strict Java compilation path, not another isolated ownership feature.
