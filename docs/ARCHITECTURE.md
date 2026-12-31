# Architecture and proposed specification

## Purpose

Build a Rust-equivalent development and execution environment through Java syntax
and ordinary Java interoperability. RJC owns the semantic analysis, optimizer,
runtime services, and backend decisions that make stronger language guarantees
usable. Developers can adopt those guarantees inside designated scopes while
keeping the rest of their application on ordinary Java. Evaluate equivalence
mechanism by mechanism using the [Rust capability registry](RUST-CAPABILITIES.md).
Performance includes throughput, memory, startup, and tail latency.

## Long-term objective and compiler levels

The strict Java buffer compiler is the first usable slice, not the definition of
RJC's finished scope. RJC is intended to become a general-purpose compiler and
optimization platform for ordinary Java, with compiler-native ownership analysis,
automatic memory selection, a reusable runtime-services library, and JVM plus
additional backend research. Compatibility and strict safety are foundations for
optimization; they are not the only product goals.

### Intended user experience (illustrative, not implemented)

A project should remain an ordinary Java project. A plausible layout is:

```text
sensor-app/
  settings.gradle
  build.gradle
  src/main/java/com/example/sensor/Main.java
  src/main/java/com/example/sensor/Frame.java
  src/test/java/com/example/sensor/FrameTest.java
  rjc.toml                 # optional policy and report settings
```

The build would opt into RJC and select its policy explicitly. Compatibility mode
would compile as Java; strict mode would ask RJC to reject code outside the
configured and verified safety contract.

```java
package com.example.sensor;

import java.util.Arrays;

public final class Frame {
    private final int[] samples;

    public Frame(int[] samples) {
        this.samples = Arrays.copyOf(samples, samples.length);
    }

    public int peak() {
        int result = 0;
        for (int sample : samples) result = Math.max(result, sample);
        return result;
    }
}
```

The intended direction is that RJC can reason about the copied array, its escape,
identity, aliases and calls, then report whether it retained a JVM array, proved a
transformation safe, or left a boundary unresolved. Source code need not expose an
owner/view wrapper for every borrow. A report might explain “JVM heap retained:
array escapes through this field and Java identity must be preserved”; reports
must be generated from compiler evidence, never guessed. The current compiler does
not perform this analysis or optimization: its strict subset accepts a tiny `main`
shape and relies on explicit runtime wrappers in its verified example.

The expected deliverable is normal JVM class files runnable with the application's
JDK, plus diagnostics and optional machine-readable policy/optimization reports.
Compiler-native ownership facts are compile-time data; runtime metadata and checks
are needed only at boundaries the compiler cannot prove. Optional later backends
may add JVMCI/Graal, AOT or native modules, but ordinary JVM deployment remains the
baseline and those backends require separate compatibility evidence.

### Performance expectations

There is no defensible universal speedup target yet. RJC should aim to improve
measured workloads through allocation elimination, reduced copying and wrapper
churn, better storage layout, specialization and other semantics-preserving
optimizations. It should report workloads where it loses, including compile time,
startup, throughput, tail latency, peak memory and allocation rate. Baselines must
use equivalent algorithms and inputs and include optimized Java; Rust is a useful
comparison, not a promise of parity. Until a transformation is implemented and
benchmarked reproducibly, its expected gain is a hypothesis, not a performance
claim. See the benchmark laboratory and `docs/BENCHMARK-RESULTS.md` for measured
results and their limits.

| Level | Intended capability | Evidence required to advance |
|---|---|---|
| 0 — compatibility and audit | Compile ordinary Java with normal JVM semantics; report coverage, effects and allocations without silently changing behavior. | Differential behavior, class-file verification and useful source diagnostics. |
| 1 — compile-time safety | Infer ownership, borrowing, lifetimes, escape and effects for a documented strict subset. Keep proof state in compiler IR; use runtime checks at open or unverified boundaries. | Positive and negative tests over normal and exceptional paths, including aliasing and dynamic dispatch limits. |
| 2 — automatic memory and bytecode transformations | Use verified facts to eliminate allocations, lower storage, generate cleanup and remove redundant checks where Java semantics permit. Produce a reasoned allocation/optimization report. | Before/after IR and bytecode inspection, differential tests, allocation profiling and repeatable benchmarks against optimized Java. |
| 3 — aggressive optimization and backend integration | Specialize types and layouts, optimize loops and data movement, vectorize where appropriate, and investigate Graal/JVMCI, AOT and native modules. | Backend-specific correctness, deployment, interoperability, startup and latency evidence; no universal speed claim. |

Compiler ownership is the target for ordinary statically verified code. Runtime
owner/view wrappers remain useful in the first slice and at dynamic boundaries,
but they are not a permanent requirement for every source borrow. The optimizer
should be able to eliminate a handle, borrow tracker or bounds check when a proof
shows it is unobservable and safe. If proof is absent, retain the check or the JVM
representation. Ownership and memory placement are separate facts.

For an ordinary allocation such as `int[] data = new int[4]`, the compiler should
investigate escape, aliases, identity, mutation and calls before choosing among
elimination, scalar replacement, stack/inline storage where a backend supports it,
a deterministic region, reusable/native storage, or the JVM heap. This is an
optimization objective, not implemented strict semantics: Java array identity,
aliasing, reflection, exceptions, native calls and dynamic dispatch can make a
representation change observable. Strict policy may add constraints, but cannot
turn an unproven transformation into a proof.

Every changed allocation or access should have an explanation tied to evidence:
source location, selected representation, relevant escape/alias/lifetime facts,
reason, and unresolved boundaries. Report when an allocation remains managed or
when an optimization was considered but rejected. Do not classify a source-level
allocation as eliminated until generated output or runtime measurement confirms it.

RJC runtime services are part of the target architecture, not excluded by the JVM
backend. Develop allocators, deterministic memory, collections, concurrency,
async execution and scheduling where they provide a measured or semantic benefit;
reuse JVM services where they already meet the contract. Keep the compatibility
backend on standard JVM bytecode. Investigate deeper JIT/AOT/native integration as
additional backends without requiring existing Java applications to abandon the
JVM.

## Language and modes
Compatibility mode preserves Java observable behavior (identity, exceptions, evaluation order, initialization, synchronization, reflection, dispatch, class loading and GC semantics). Strict mode adds ownership, moves, immutable and exclusive mutable borrows, lifetimes, deterministic destruction, thread transfer, shared immutable ownership and explicit synchronized sharing. Syntax is provisional: investigate annotations versus language extensions and IDE/build tooling before freezing it. Java dependencies remain usable through explicit boundaries. Track unsafe operations and require documented contracts.

### Typed outcomes and interoperability

Keep ordinary exception behavior at Java boundaries. Within selected RJC scopes,
investigate compiler-checked result use, typed propagation, nullable-to-optional
conversion, exhaustive variant handling, and cleanup at both normal and
exceptional exits. Trace panic and abort policy separately from recoverable
outcomes. Compare Java sealed types, records, and switch as source forms with
compiler-defined variant operations and explicit early returns expressed in Java.

A backend-neutral sum representation needs variant identity, payload type,
validity, and consumption facts. A managed boundary can expose a normal Java
reference. In a verified non-escaping region investigate scalar values and tagged
primitive lowering. Niche encoding requires a proven invalid payload value for
each reserved representation and consistent rules across calls, storage, and
debugging. Ordinary Java references can be null, and a nullable payload cannot
automatically share null with an absent variant.

Boundary designs must cover managed and deterministic storage, ownership transfer,
recoverable errors and exceptions, callbacks, dynamic dispatch, and thread access.
Classfile signatures and ordinary Java linkage remain part of the JVM backend
contract. Trusted external summaries and post-compilation transformations need
explicit invalidation rules.

### Independent policy axes and required guarantees

Safety, memory and optimization are independent policy axes, not synonyms for one
`strict` switch. A project may request strict ownership checking while retaining
managed heap allocation, or request optimizations in compatibility mode only when
they preserve Java behavior. A deterministic memory policy may reject a program
even when its ownership use is otherwise safe. Resolve project/module/package/type/
method/resource settings from broad to narrow, report conflicts, and never let a
narrower setting weaken an inherited API guarantee. A configuration file such as
`rjc.toml` is a proposed interface, not a frozen or implemented format.

Compatibility mode may preserve JVM-managed behavior and report why a requested
optimization was unavailable. A strict memory requirement must instead fail
compilation when allocation behavior or a transitive call cannot be proven to meet
the requirement. Diagnostics should point to the originating operation and call
path. A “no managed allocation” guarantee applies only to the analyzed code and
verified boundary contracts; it cannot promise that the JVM itself never allocates
internally or never pauses for collection.

The effect model should separately represent allocation, copying, mutation, alias
creation, escape/retention, blocking, synchronization, boxing, dispatch certainty,
exceptions and cleanup. Infer summaries for project methods and propagate them
through the call graph, including recursion, overrides, callbacks and module
boundaries. Unknown external effects stay unknown until a versioned contract is
verified. Cost estimates and optimization opportunities are separate from safety
proofs: “may allocate” is an effect fact; estimated cost is not a correctness
guarantee.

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
exists. The CLI now has a narrow `--memory deterministic` gate: it rejects findings
from the read-only allocation/effect inventory and also requires the current
fail-closed strict source subset to verify. This is not general deterministic
allocation proof; most ordinary Java source remains unsupported under this setting,
and implicit/JVM-internal behavior is outside its guarantee.

The separate Java ownership source frontend now lowers selected local buffer
operations and structured control flow to ownership IR. It resolves symbols using
javac and retains an unconditional incomplete-coverage diagnostic. It is not a
strict Java compiler mode. `docs/STAGE2-COVERAGE.md` lists supported constructs and
outstanding work, including exceptional control flow and external contracts.

## Compiler
Pipeline: parse → resolve types/symbols → lower to typed control-flow IR → ownership/lifetime/effect analysis → cleanup insertion → optimization → verification → backend → packaging. IR must represent exceptional edges, aliasing, memory effects, moves, borrows and source locations. Investigate Rust HIR/MIR and JVM constraints. Maintain diagnostics with source spans and actionable errors. Consider javac frontend reuse, existing parsers and class-file libraries before writing replacements; decide after research. Keep backend-neutral IR and versioned metadata for cross-module contracts.

Optimization candidates: ownership-driven transfer and copy elimination, constant folding/propagation, dead code, common subexpressions, inlining, devirtualization, escape analysis, scalar replacement, allocation removal, bounds-check elimination, loop transformations, vectorization, generic specialization, layout optimization and redundant synchronization removal. Investigate array storage selection, packed layouts, automatic cleanup and removal of ownership handles/tracking when compile-time proofs make them unnecessary. Preserve Java overflow, floating-point, exception, initialization and memory-model rules; stronger transformations require explicit enforceable ownership contracts. Compare with optimizations already performed by OpenJDK/HotSpot and Graal, and with Rust/LLVM where relevant. Prioritize added guarantees or measured improvements over duplicating existing JIT work. Verify every pass with differential tests and generated-code inspection. Reports must distinguish applied transformations, retained operations, unproven opportunities and estimated benefits. Support disabling individual passes.

## Backends
Initial JVM class files retain ordinary signatures, linking and interoperability. Study javac/class-file tooling and verifier requirements. JVM JIT still controls final machine code; bytecode optimization is not a replacement for it. Later investigate Graal/JVMCI integration and custom optimization phases, including deployment and version constraints. Native backend (LLVM or alternatives) for isolated modules first, then assess broader compilation. Native ABI, exceptions, callbacks, GC roots, safepoints, deoptimization, debugging and platform packaging require explicit designs. Do not assume closed-world AOT can support arbitrary dynamic classes.

The optimization strategy should complement the runtime compiler: prioritize
ownership and lifetime facts, deterministic resource guarantees, cross-module
effect contracts and representation choices that HotSpot cannot safely infer from
open-world Java behavior. Treat this as a research priority, not a claim that any
specific HotSpot optimization is unavailable or that RJC is faster.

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

The Python Stage 1 compiler remains a regression prototype. The initial ordinary-
Java path uses javac's public `JavacTask`, `Trees` and `JavaCompiler` APIs. Its
compatibility policy delegates to javac; the strict policy currently accepts one
small, fail-closed source subset and passes its ownership graph before delegating
class-file generation back to javac. The CLI stages output in an empty destination.
The Gradle plugin `dev.rjc` builds native code (D-2026-12-27-07); the proposed `rjc { strictOwnership ... }` DSL
for the strict policy remains future work. Benchmark fixtures are not
equivalent enough to support performance claims.

## Decision log

### D-2026-12-31-14 — Single-thread counters and lent objects

The owner asked for objects without tests at run time: what the compiler knows, the program does not check again. Both choices are made when the program is compiled.

- **Counting** (`Counting`): native Java code starts no thread. So an object can only reach a second thread through something that outlives the call: a static field, or a field of a native object, which Java may use in several threads. A program that keeps nothing counted there uses `java_alone.rs` (`Rc`, `Cell`, `RefCell`), any other `java_sync.rs` (`Arc`, atomics, `RwLock`). The support code is the same for both. The choice is for the whole program: one such field gives all of it the thread-safe form.
- **Proof:** the single-thread types are not `Send`, so rustc refuses them in a static field or a thread. It cannot see native objects, which Java holds as a number. There `Counting` reads the fields, and only names known to hold no counter are taken for plain; a new or unread form gets the thread-safe one.
- **Static numbers** are atomics of 64 bits in both forms, so a static counter alone does not make a program thread-safe and slow.
- **Lending** (`Lending`): a method that only reads through a parameter, or copies it, takes `&RjcRef` and not a counted one. A method that assigns the parameter keeps its own. A test for null looks at the place without a copy. rustc checks every borrow.
- **Default methods** of a functional interface (`andThen`, `negate`) are only written when the program names them: each one added classes to the choice that every call makes.
- **Rejected:** a test at run time of whether a second thread is there (it costs on every use); counters chosen per class (one class can hold another, and the support code would be needed twice).

### D-2026-12-31-13 — Ordinary Java classes, functions, streams and exceptions

One batch, written first and tested at the end, as the owner asked. RJC finds these forms in ordinary Java and compiles them; Rust types and `.rs` files stay, and nothing is forced.

- **Passes:** `NestedTypes`, `OpenTypes` (new), `JavaIdioms` (new), `JavaForms`, then `RustKernelEmitter`. Each writes plain Java for the next one, so rustc still checks everything. What has no form fails the build with a reason.
- **Classes:** plain classes with inheritance, abstract methods, interfaces, several constructors, generic classes and methods, anonymous and local classes, own iterators, enums with fields and methods. An object of a plain class is counted (`java_ref.rs`), so two names mean one object, as in Java.
- **Native objects in static methods:** `static int run(World world, int ticks)`. Native code lends the object to the method. Java has no such call, so the object gets a method that does it (`OpenTypes.lent`). One object is not passed twice; the build refuses that.
- **Sealed types:** a value may be null, and a default method may ask which record `this` is.
- **Functions:** all interfaces of `java.util.function` and own ones, handed on, returned or kept in fields and collections. A function that is only handed on becomes a static call; one that is kept is a counted object.
- **Collections:** lists, maps, sets and queues in each other, in records and in fields, with a second name for the same one; views, streams, collectors, `Optional`, `Arrays`, `Collections`, `Objects`, text of every collection.
- **Other:** own and checked exceptions, `try` with resources, `String.format` with widths from variables, `Random`, `System.out`, `System.nanoTime`, `assert`, `synchronized`, static fields that change.
- **Between Java and native code:** collections, `Optional`, arrays of records, Strings and booleans, and exceptions, as bytes (`Crossing`, `RustBytes`, `ProgramError`). Runtime ABI 9.

Limits, by design:

- A collection that goes between Java and native code is a copy. When native code changes one that Java gave, Java's gets the changes after a normal return, not after an exception.
- Objects that point at each other in a circle are never freed.
- An object of a plain class stays in native code: Java cannot receive one.
- An iterator that a method gives notices a change of its collection only by the size. `EnumMap` and `EnumSet` become sorted maps and sets, with the same order.
- A record with a `null` String from Java gives `NullPointerException`. Exceptions that `close()` throws beside another one are lost.
- A cast of a generic value that Java would refuse later with `ClassCastException`, after a wrong unchecked cast, is not noticed.

Refused with a reason: `new Thread`, a class that extends a library collection, `BitSet`, `c ? new int[1] : new int[2]`, a reflective or dynamic class, a constructor of a record that may give another value a second time.

`Random` is `dev.rjc.lib.RjcRandom`, written for RJC from the documented algorithm; the `log` in `nextGaussian` follows FDLIBM 5.3, whose notice is in the file and in `THIRD-PARTY.md`.

- **Checked:** `EverydayProgramsTest` (273 small programs in four libraries, each compared with plain Java for four inputs), `JavaCollectionsTest`, `JavaTextsTest`; `everyday-java.txt` has no line left that is refused.
- **A whole program:** `examples/world`, a small game of eight Java files and one Rust file, gives the lines that plain Java gives, except the line that the Rust file makes.
- **Speed:** measured on 2026-12-31 (BENCHMARK-RESULTS.md, "Ordinary Java as native code"). Sorting and maps are faster than Java; objects of plain classes, kept functions, streams and lists across the border were slower, objects about 7x; D-2026-12-31-14 changed that.

### D-2026-12-28-12 — Constructors of records, objects made with Strings, null in private methods

- **Records:** compact constructors, constructors that assign `this.name`, and others that start with `this(...)`, also in records with enums. Each becomes a static method of `RjcForms` (`JavaForms.constructor`), which native code calls for `new`.
- **The same value in Java:** Java makes a record that native code returns again, with its constructor. The build refuses that result unless the constructor only looks at the components: no assignment to them, and only calls of `String`, `Math`, `Objects` and the boxes (`RecordConstructors`). Such a record is in no shared array or columns, because Java would run the constructor on memory that nothing has filled.
- **Native objects:** the constructor that Java calls takes Strings and records too. A method takes them together, and beside arrays, and may then return a record.
- **null:** a String, a record or a box that may be null goes to and comes from private methods, static or of a native object. The method receives a copy. `Objects.requireNonNull` works; with a message only for a value that is never null.
- **Fixed, failed builds:** a String that may be null given to a method that returns a number; a sealed type of which only some records have a String; `name + ownMethod()` in a native object, where the text of the field is now copied first; code of a `@Jvm` class among the native sources that makes such a record.
- **Limits:** no early `return` in a constructor of a record and no call of its methods there. A constructor of a native object takes no enum, array or other object. A native object has one constructor.
- **Checked:** `JavaCollectionsTest#constructorsOfRecordsGiveTheResultsOfJava` (110 lines), example `values/Desk` on FFM and JNI, four refusals. Speed was not measured.

### D-2026-12-28-11 — Records with Strings between Java and native code

- **What works:** a public native method, static or of a native object, takes and returns records with Strings, also with records, enums and sealed types in them, and returns `P[]` and `P[][]` of them.
- **To native code:** a generated function `<name>_parts` takes the parts of the record; each String crosses as any String parameter does (UTF-8, lent or copied) and becomes the record's own text.
- **To Java:** as the bytes of D-2026-12-25-13, a text with its length before it. The class that Java sees reads them with `RustBytes` and calls the constructor of the record. A method of a native object that takes such a record returns every record this way.
- **null:** a null String in a record is a `NullPointerException` before native code runs, also where plain Java would not look at it.
- **Limits:** no array or list of records from Java to native code; such a method takes no other native object; native code of another JAR does not call these methods.
- **Checked:** example `values/Shop` against plain Java, on FFM and on JNI with older JVMs, among it a text of 100,000 chars and texts beyond ASCII.
- **Speed**, one run on Java 25 and Windows with a text of 14 chars, in ns per call: record in 39 to 43, record back 55 to 98, both 92 to 107. For comparison, a record of two ints both ways 6 to 12, a String in 27 to 50.

### D-2026-12-28-10 — Ordinary Java in native code: Strings in records

- **What works:** `record Player(String name, int score)`, also in other records, sealed interfaces, arrays, lists, maps, queues, comparators and fields of native objects.
- **Form:** the String of a record is `RjcText`, a counted text that all copies share (`Arc<str>`); reading it copies nothing. Such a record is `Clone` and not `Copy` in Rust. Records of numbers are as before. A variable that keeps the text of a record whose variable or array changes later gets its own copy (`TextJoins`).
- **equals, hashCode, toString** that Java gives a record work for every record, and `"" + record` too. One with an enum has only `equals`; its hash is another number in every run of Java.
- **Fixed, a wrong result:** `builder.append(kind)`, `String.valueOf(kind)` and `String.format("%s", kind)` wrote the number of an enum instead of its name (since D-2026-12-28-09).
- **Fixed, a failed build:** a call of one of Rust's own `split` functions pulled in the Java collections, whose trait `RjcItem` met another of that name; it is `RjcElement` now.
- **Limits:** the String of a record is never null. Such a record is not in a shared array; it goes between Java and native code since D-2026-12-28-11. An own `equals(Object)` is refused, as is a native object class inside another class.
- **Checked:** `JavaCollectionsTest#recordsWithStringsGiveTheResultsOfJava` (147 lines), a record in the native object `Page`, three refusals; `everyday-java.txt` has two more cases, 70 of 104 are taken. Speed was not measured.

### D-2026-12-28-09 — Ordinary Java in native code: String, StringBuilder and the boxes

- **Classes:** `String`, `StringBuilder`, `StringBuffer`, `StringJoiner`, `Character` and the other boxes. Each public method has a row in `JavaTexts` or `JavaLibrary`, or the reason why there is none. `String[]` works inside native code, with null elements. A native object can have fields of all of these.
- **Form:** a String is Rust text (UTF-8), a builder is bytes as long as all is ASCII, then UTF-16 units. A chain such as `b.append(x).append(y)` is one Rust call inside the next, in Java's order; one that reads its own builder in a later argument is refused.
- **Patterns and formats** (`replaceAll`, `split`, `matches`, `String.format`, `formatted`) are constants that the compiler reads: a wrong one fails the build. Lookaround, back references, possessive repeats and a repeated part that may be empty are refused.
- **Characters** (`isLetter`, `getType`, `toUpperCase`, ...) come from a table of the JDK that runs the compiler, not from Rust, whose Unicode version is a newer one.
- **Reading by index:** in a loop, `s.charAt(i)`, `length`, `substring` and `codePointAt` of a variable use a remembered place (`RjcSeen`). Without it a loop over 114,000 characters took 6,500 ms, with it 0.10 ms.
- **Tests for null** count (`NullFlow`): after `if (a == null) return ...;`, `if (a == null) a = "";`, `a == null ? b : a` or `a != null && ...` the variable is not null, as long as nothing assigns it afterwards. So such a method can give its result to Java.
- **Contract:** the default `Locale` of native code is `Locale.ROOT` (`ENGLISH` and `US` are accepted too), the default charset UTF-8. Messages of exceptions are those of JDK 25; older ones word some differently. A text with half of a surrogate pair has no form in UTF-8 and ends with `dev.rjc.rust.Panic`.
- **Speed** (one machine, Java 25, best round, native against Java, ms): 300,000 `append` 1.37 against 0.78; `charAt` loop 0.10 against 0.07, with a wide character 0.019 against 0.003; `toCharArray` 0.021 against 0.024; `split` 0.13 against 0.03; words into a `HashMap` 1.1 against 0.45; turning a builder by hand 0.09 against 0.054; `replaceAll` 0.68 against 0.54; 5,000 `format` 1.0 against 0.95. **Native text is slower than Java here**, except `toCharArray`: Java's allocator is much faster for many small texts. Text work alone is no reason to go native; numbers with some text are fine.
- **Checked:** `JavaTextsTest`: one program with about 12,000 lines, equal to plain Java except 72 lines at most with half a pair, and all code points of Unicode; a native object with such fields; twelve refusals. `JavaLibraryTest` compares every new static method. 68 of the 102 cases in `everyday-java.txt` are taken, up from 58.
- **Limits:** no `String[]` between Java and native code. No `chars()`, `lines()` or other streams. One owner for a builder: a second name for it is an error.

### D-2026-12-28-08 — Ordinary Java in native code: maps, sets, queues and null

- **Classes:** `HashMap`, `LinkedHashMap`, `TreeMap`, `HashSet`, `LinkedHashSet`, `TreeSet`, `ArrayDeque`, `LinkedList`, `PriorityQueue`, their interfaces, `Map.Entry`, and `Comparator` with `comparing...`, `thenComparing...`, `reversed`, `naturalOrder` and `reverseOrder`. Each public method has a row in `JavaCollections` or the reason why there is none. Elements, keys and values are numbers, booleans, chars, Strings, records and enums. Collections can be locals, parameters of helper methods and fields of native objects.
- **Order:** a `HashMap` gives its elements in OpenJDK's order: the same hash, table sizes and growth (`java_map.rs`, written from the behaviour; no OpenJDK code). A `TreeMap` is sorted blocks of 64, a `PriorityQueue` a binary heap with Java's steps, so that its loop shows the same order too. The natural order of a record is its own `compareTo`.
- **null:** `NullFlow` finds the variables, private parameters and results that a null can reach, such as `Integer old = map.put(k, v)`. Only those are an `Option` in Rust; a use of the value of an empty one is Java's `NullPointerException`. All others cost nothing. Before this, no value of native code could be null.
- **Views:** `m.keySet()`, `m.values()` and `m.entrySet()` are no values of their own. A loop over one, a call on one (`m.values().removeIf(...)`) and one as an argument (`new ArrayList<>(m.keySet())`) work on the map itself. The variable of an `entrySet()` loop is the place in the map.
- **Speed** (one machine, Java 25, best of 60 rounds, native against Java): counting 200,000 numbers in a `HashMap` 2.7 against 3.3 ms; a search with a set and a queue of records 3.0 against 3.2; 100,000 numbers in a `TreeMap` with as many `floorKey` 14.5 against 17.2; a `PriorityQueue` of 100,000 numbers 10.0 against 16.0. So the gain is small where the work is reading memory.
- **Differences from Java:** eight or more keys in one place of a `HashMap`'s table become a tree in OpenJDK, which changes their order in a loop; here they stay a list, and a map with very many such keys is slow. Copies made by `new HashSet<>(collection)` have JDK 25's table size, which gives another order than older JDKs for some sizes. A loop over an `ArrayDeque` that removes from it always ends with a `ConcurrentModificationException`; Java sometimes goes on. `Map.of` and `Set.of` give the order of writing, where Java's order is another one in every run. An entry of a loop that is read after the loop put or removed a key ends with an error.
- **Limits:** no collections inside collections, no null inside a collection, no collection between Java and native code, no `subMap`, `headMap`, `descendingMap` and other second views, no streams, `toArray` or `toString`. A comparator that a `TreeMap` or `PriorityQueue` keeps reads no variables of the method. A method that Java calls, also one that is only package-private, neither takes nor gives null. Records hold no Strings. A parameter of the type `Collection` is refused: it has no single form.
- **Checked:** `JavaCollectionsTest`: three more programs with the lines of plain Java, 22 kinds of failure at five values each, fourteen refusals. 58 of the 102 cases in `everyday-java.txt` are taken, up from 47.

### D-2026-12-28-07 — Ordinary Java in native code: enums, constant arrays, overloads, recursion

- **Enums** are an `int` in native code: 0 is `null`, a constant is its ordinal + 1. Fields, methods, constants with bodies, `values`, `valueOf`, `switch`, `==` and texts work. Java code still sees the enum; public methods convert at the edge (`JavaForms`). A record that holds an enum has a second record of numbers for native code.
- **Public nested types** are allowed: the class files get the `InnerClasses` entries that javac would write, so Java code and reflection find `World.Step`.
- **Constant arrays** (`static final int[] T = {1, 2}`, also of two dimensions) are tables in the native library (`ConstantTables`). Native code only reads them. Java code that writes such an array or gives it away is refused, since it would change another array.
- **Overloads and varargs:** native methods of one name get different names inside; Java code calls them as written.
- **Assignments and steps as values** (`a[i++] = b = c`) are the operation `Effect`: its stores run where Java evaluates the expression.
- **Fields of a native object** may have first values, which run at the start of the constructor, and the class may have constants.
- **Recursion:** each round of a method that can call itself compares the stack with its limit and ends with Java's `StackOverflowError` before the process would crash. A static method with no other exception returns a plain value, and the error unwinds to the entry or to a `try`; the others return a `Result`. The address of a local is taken and hidden from LLVM: with a plain register read LLVM made a loop of endless recursion, which never ended.
- **Speed of recursion** (one machine, Java 25, best of the rounds): `fib(32)` 11.3 ms native against 7.7 ms Java, so still 1.5 times slower; it was 15.8 ms with a `Result`. A quicksort of 200,000 numbers takes 15.9 against 17.8 ms. Not helpful: an error type without data, or with its data kept elsewhere (within the noise of the measurement).
- **Runtime:** ABI 8, for `Thrown.STACK_OVERFLOW`.
- **Checked:** `JavaCollectionsTest`: five programs give the same lines as plain Java, with stack overflows on stacks of 256 KB to 8 MB; a Java class in another package uses the nested types; nine refusals. 47 of the 102 cases in `everyday-java.txt` are taken, up from 37.
- **Limits:** an enum is used in one package only and has no `hashCode`, changing fields, or initializer block. No tables that code computes (`static final int[] T = make();`, `static {}`). A static method that is not public cannot take a native object. A String that is assigned inside an expression is refused.

### D-2026-12-28-06 — Ordinary Java in native code: Java's own lists

- **Decision (owner):** native code takes ordinary Java classes as they are and compiles them to Rust; a class that is supported gets all its methods. It is an option: the Rust collections (`VecI32`, `BTreeMapI32`, ...) and Rust files stay beside it, and a program may use both. Nothing is switched on: the type that the code names decides.
- **First class:** `ArrayList` and `List` with `Iterator`, `ListIterator`, `List.of`, `List.copyOf` and 15 methods of `Collections`. Elements are the boxes of all primitives and records of the program.
- **How:** `JavaCollections` is the one table from Java method to Rust function, or to the reason why there is none. The Rust (`rust/java_list.rs`) is a `Vec` with Java's rules: the same exceptions with the same messages, `modCount`, unchangeable lists, Java's `equals`, `hashCode` and order of floating point numbers. `for (T x : list)` is an index with the check of the iterator.
- **Checked:** `JavaCollectionsTest`: every public method of the classes in the JDK that runs the test has a row or a reason; programs in `resources/collections` give the same lines as plain Java and as native code, with 26 kinds of failure at three values each.
- **Also new for all native code:** `Integer::compare`, `Math::max` and the other static methods of `java.lang` as functions, a lambda that is an assignment, `UnaryOperator` and `BinaryOperator`, locals of type `Integer`.
- **Speed** (one machine, one Java, best of 7; add, sort, removeIf, ten loops): 2.3 against 8.2 us for 100 elements, 269 against 1,435 us for 10,000, 34.8 against 322 ms for a million.
- **Limits:** a list has one owner: a second name for it is an error of rustc (`List b = a`), and so is any use of a list while its iterator lives. No `null` elements, no lists of lists (Strings since D-2026-12-28-08), no `subList`, `reversed`, streams, `toArray` or `toString`, no list between Java and native code. `ensureCapacity` does not count as a change in a loop. `everyday-java.txt` lists 102 things that ordinary Java code uses, with those that native code takes: 37, up from 25.

### D-2026-12-28-05 — Types written inside a class of native code

- **Records, sealed interfaces, enums and static classes inside a class** become files of their own before anything else reads the sources (`NestedTypes`): `record Step` in `World` is the class `World$Step`, the name that javac gives its class file, so that it meets no other class. Messages keep the user's file and line.
- **Limits:** a type inside sees no private constants or methods of the class around it. Public ones and enums are taken since D-2026-12-28-07.
- **Checked:** `JavaCollectionsTest#nestedTypesAndListsOfRecordsGiveTheResultsOfJava`, `#anErrorInANestedTypeNamesItsPlace`.

### D-2026-12-28-04 — Native code for tests: src/test/rjc

- **Tests of native code** are ordinary tests in `src/test/java`: they always had the project's native classes on their class path. New is `src/test/rjc`, native code that only the tests have, such as a loop that calls a native method a million times, a slow way to compare with, or a Rust file that makes samples.
- **How:** a source set `rjcTest` and the task `rjcBuildTest`, which builds a JAR for this computer with the project's native JAR as `--jar`. So test code calls the public static methods of `src/main/rjc` directly, native to native (`NativeApi`), and Java tests call both. `rjcTestImplementation` names further JARs and has those of `rjcImplementation`.
- **Nothing of it is in the project's JAR**, and packing the project does not build it. A change in the project's native code builds it again.
- **IDE:** as `src/main/rjc`, with `rjcTestSources` for the Rust files.
- **Checked:** `RjcPluginTest#testsHaveNativeCodeOfTheirOwn`, also for a project with native code for its tests only; by hand a project with JUnit, where a failing test shows the exception with the lines of the user's Java.
- **Limits:** the two JARs exchange what two RJC projects do: primitives, Strings, arrays and slices, shared arrays; no records or native objects, and nothing private. `#[test]` functions of Rust files are not run. Other source sets for tests, such as `integrationTest`, get the project's native code and not that of `src/test/rjc`.

### D-2026-12-28-03 — Java passes its arrays to native methods as they are

- **`public static int span(int[] xs)`** can be called from Java, also with several arrays, primitives, Strings, records and slices beside them, and as a method of a native object. Elements: every number type and `char`. In Rust the parameter is `&[T]`, or `&mut [T]` when the method or a helper that it calls writes it, as for helpers (D-2026-12-25-12). `@Jvm` and slices are no longer needed for this.
- **How:** the class that Java sees makes the slice of the whole array (`SliceI32.of`), so everything of slices holds: short arrays are lent, long ones copied or lent by the meter, what native code wrote is seen by Java, also after a failure, on both boundaries. The slices in the signature remain for parts of arrays and Rust's functions.
- **Replaces** the first form of the ABI for `int f(int[])`, which copied each call into a new arena. A plain sum keeps its form without checks; everything else is compiled as any method. The rule that the caller wraps an array to say that native code may write it is given up: the owner found it confusing, and Java's own methods do not say it either.
- **Differences to Java:** one array given twice to a method that writes it throws `IllegalArgumentException`; `null` throws at the call, not at the first use.
- **Between two RJC JARs** native code passes arrays the same way; the list of the other JAR says which are written. An older JAR lists its `int f(int[])` as not callable, as before.
- **Fixed beside it:** with `rjc build` and the Gradle plugin a public `static int f(int, int)` did not link, as its export had another name than its function.
- **Checked:** example `arrays/Plain` with `arrays/Ledger` against plain Java on both boundaries, `pair` for two JARs, `NativeJarPackagingTest#javaArraysAreLentToTheCallOnly`, `BuildCommandTest#aMethodOfTwoIntsIsBuiltFromAFolder`.
- **Speed** (one machine, Java on the PATH, median of 15): largest distance over an `int[]` 28.8 ns, as slice 33.5, in Java 10.2 for 8 elements; 70, 76 and 110 ns for 1,000; 53.7, 53.4 and 99.8 us for a million.
- **Limits:** no `boolean[]` (the foreign-function API lends none), no arrays of arrays or records (a SharedArray does that), no constructor of a native object takes one, a method that takes one beside a native object or a shared array of its object is refused, and an array parameter cannot be kept, returned or given another array. As for slices, no other thread may write the array during the call.

### D-2026-12-28-02 — One way to find Rust

- The Gradle task `packageNativeJar` looks for Rust as `rjc build` and the plugin do (`RunCommand.rustc`): the named one, rustup's stable one, RJC's own. `-PrjcOwnRust=true` takes RJC's own first. A named one that is not there is an error, never replaced by another.
- `-PrjcInstallRust=true` fetches RJC's own Rust when there is none, and what other systems need. It no longer has rustup install or change toolchains. `-PrjcNativeTargets=all` builds for every system.
- A Rust of the target `*-windows-gnullvm` that is named by its path has its own parts used.
- A missing linker names the system, what was looked for, the remedy and the variable `RJC_LINKER_<TARGET>`.
- **Tried by hand** (Windows, PATH with `System32` only): with RJC's own Rust the mixed example is built and runs; without any the message says how to get one.

### D-2026-12-28-01 — Comments of Rust fields in the IDE

- The comments of a struct's fields are `@param` texts of the Java record, where IDEs show those of its components; those of an enum's values stand before the constants, or before the records of a sealed interface.
- **Corrected:** as in Rust, empty lines, other comments and attributes of several lines may stand between a comment and its item. An item with other code before it on its line has no comment; before, it got that of the item around it.
- **Limit:** a comment on the same line as its item, `/** Up. */ pub height: f64`, is not shown.

### D-2026-12-27-12 — Notices in every native JAR

- `META-INF/licenses/RJC.txt` has RJC's MIT text (one of the two licenses is enough) and the notice of the `expm1` from FreeBSD; `Rust-std.txt` has those of Rust's standard library and of the crates and Unicode tables in it. Both say that they are not about the program. Together 8 KB.
- **Why:** MIT asks for its notice in copies, and a library that rustc makes has pieces of std in it. rustc adds no such text, and a user of RJC would have to know. No legal advice.
- **Read at their source:** `COPYRIGHT-library.html` of Rust 1.94.1, the license files of `compiler-builtins` and its `libm`, those of the crates adler2 2.0.1, addr2line 0.25.1, memchr 2.7.6, miniz_oxide 0.8.9 and object 0.37.3 (the HTML file leaves these five out), and unicode.org.
- `NativeJarAssembler` keeps the notices of all JARs that it combines. Before, it refused two JARs with different ones, such as those of a Windows library with MinGW's parts and a Linux library.
- A test compares the text with `LICENSE-MIT` and fails when the std of a newer Rust has a crate that `Rust-std.txt` does not name.

### D-2026-12-27-11 — One JAR for every system

- **Decided (owner):** a normal build makes a JAR that runs on Windows, Linux and macOS, on x86-64 and ARM64, whichever system builds it, with nothing to set up.
- **How:** `SystemParts`. Rust's own std for the target (`rust-std` from static.rust-lang.org), the `rust-lld` that every Rust has, and lists of names in place of the system's libraries. For Linux these are shared objects without contents that have glibc's names and symbol versions up to 2.17; for macOS a text file with the names of libSystem. A name that is not listed fails the build.
- **Where the names are from:** glibc's ABI lists (2.33), the crate `libc` 0.2.178, and what std leaves undefined; `tools/system_names.py`. **Nothing is from an SDK of Apple:** sections 2.2, 2.5 and 2.7 of its license keep that on Apple's computers. ARM Windows is Rust's `gnullvm` target, as in D-2026-12-26-02.
- **Not Zig:** it would be one more download, and Rust's linker does the same.
- **Digests:** those of Rust 1.94.1 are in `rust-archives.tsv`. For another release RJC takes the `.sha256` beside the archive, over https: this finds a broken download, not a false server.
- **Commands:** `rjc build --target all`, `--install-targets`, `rjc install-rust --target all`. The download is about 27 MB for a system, 120 MB on disk, once for a release of Rust, in `~/.rjc/rust`.
- **Gradle:** `rjcBuild` is for this computer, for running and testing; `rjcBuildTargets` is for the project's JAR and builds for all systems unless `targets` says otherwise.
- **Measured** (mod of D-2026-12-27-10, Windows x86-64, one run each): `rjc build` 3.3 s for the host, 6.5 s for all six; native JAR 2.6 and 4.1 MB before the ARM Windows library was stripped.
- **Shown** (`every-system.yml`, 7f5defb): the JAR that Windows built runs on Windows, Linux and macOS, x86-64 and ARM64 each, on Java 8 (21 on ARM Windows) and 25, and on CentOS 7 (glibc 2.17). It uses files, threads, sockets, mathematics and panics.
- **Corrected after that run:** the first list for macOS was read from the source of the crate `libc`, which has declarations of other systems in the same files; 162 names were not on a Mac. No library used them, but one that did would have linked and then failed to load. The list is now what the crate declares when it is compiled for macOS; `SystemPartsTest` asks a Mac for each name.
- **Limits:** a crate that compiles C code or needs a framework of Apple needs that system, or a linker named by `RJC_LINKER_<TARGET>`. Another Gradle project of the same build is used through its JAR, so running a program of several projects builds the others for all systems, once.

### D-2026-12-27-10 — First use in a mod

- **What was tried:** the plugin in a Fabric mod of the owner, outside this repository (Loom 1.15.5, Gradle 9.2.1, Minecraft 26.3, Java 25 and 26, Windows). Static methods, a sealed interface, records, a native object and a Rust file work from the project (`runClient`); the manifest sections of the libraries are in the mod's JAR after Loom's packing.
- **Not tried:** the mod's JAR in an installed game, a version of Minecraft whose classes Loom renames, other loaders, other systems.
- **Fixed:** in an IDE, code outside the native folder could not resolve `NativeObject` ("Cannot access dev.rjc.runtime.NativeObject"). When IntelliJ loads the project, each source set now has the runtime too.
- **Clearer:** where a Rust function takes a slice, its Java class has two methods. The documentation of the one with `SliceI32` says that ordinary Java calls the one with arrays.
- **Open:** the game sometimes ends with an access violation on that computer while it loads. It did so in one try without RJC as well; the cause is not known, and how often it happens with and without RJC has not been compared.
- **Size:** the native JAR adds about 2.5 MB to a mod, nearly all of it the runtime.
- **Gradle 7.6.6** on Java 17 builds and runs the sample, with the configuration cache (by hand).

### D-2026-12-27-09 — A project keeps its own Java and Gradle

- **Why (owner):** the Java and the Gradle of a project, a mod for instance, are often held at a version. RJC's compiler needs Java 22 or later.
- **Java:** the compiler always ran in a JVM of its own while building; now it no longer needs one that Gradle finds. `CompilerJava` takes the project's toolchain, Gradle's own Java, RJC's, or any toolchain of 25, 26, 24, 23, 22. With `rjc { installJava = true }` the plugin
  downloads Eclipse Temurin 25 into `~/.rjc/java` (`JavaInstall`; address, size and SHA-256 in `java-archives.tsv`), as the compiler does with Rust. Without that permission it downloads nothing and says what to do; an IDE still loads the project.
- **Gradle 8:** worked without the configuration cache. With it, Gradle 8 could not read two records of the plugin that were not public. `RjcPluginTest` tries the newest Gradle 8 that the computer has, with Java 17, the configuration cache, and no newer Java to be found, and skips that where there is none (GitHub).
- **Tried by hand** on Windows: Gradle 8.8 on Java 17 with the sample; `JavaInstall` with a real archive of Temurin 25.0.3 from a server on the same computer (2 s to check and unpack), and a build with the result. The five addresses answer with the sizes in the table. The archives of the table themselves were not downloaded.
- **Limits:** Gradle must run on Java 17 or later. No Java for Alpine Linux or for Windows on ARM. A newer Temurin comes with a newer plugin. The command `rjc` itself still needs a Java 22 that the user starts it with.

### D-2026-12-27-08 — Native code in an IDE, and the license

- **License (owner):** MIT or Apache 2.0, as Rust. No code of Javelin (LGPL) is in RJC; the work of others is listed in `THIRD-PARTY.md`. The published JARs and their descriptions have the license.
- **`rjc sources --out <folder> <folders>`** writes the Java classes of Rust files, the same text that the packager compiles. It reads the files itself and needs no rustc: 0.4 s for the examples. A Rust file that cannot be read is left out with a message, so that a half-written one does not stop the IDE.
- **Comments:** `///`, `/** */` and `//!` become Javadoc (`RustDocs`), with paragraphs, headings, lists and code. Characters that would end a Java comment or start a Unicode escape are written as entities.
- **Names of parameters** are in the class files of native JARs (`-parameters`).
- **Gradle:** the folder is a source set. When IntelliJ loads the project (`idea.sync.active`), the class path of `main` has the output of that source set instead of the native JAR, and `rjcSources` runs; for Eclipse it is a task of its synchronization. Builds are unchanged.
- **A newer Rust builds again:** what `rustc -vV` says is an input of `rjcBuild` (0.07 s for each build).
- **Tested:** what Gradle gives an IDE, not the IDEs themselves. IntelliJ must be new enough for Gradle 9.
- **Limits:** `@param` text of Rust comments does not exist, so there is none. Fields and enum values have no comments yet. Completion inside `.rs` files needs rust-analyzer and a `rust-project.json`, which RJC does not write yet (C41). In an IDE a project does not see the native classes of another project's `rjc` folder as sources.
  Native JARs have it since D-2026-12-27-12.

### D-2026-12-27-07 — The Gradle plugin, and builds in which every class is callable

- **Use:** `id 'dev.rjc'`, native code in `src/main/rjc`. Ordinary Java calls it, native code never sees `src/main/java`, so there is no circle between the two compilers. Settings: [NATIVE-JAR-DISTRIBUTION](NATIVE-JAR-DISTRIBUTION.md#gradle-plugin). Example `examples/gradle-app`.
- **`rjc build --out x.jar <folder>`** (`BuildCommand`) does the work, in a JVM of its own, because Gradle may run on a Java that is too old for the compiler. The plugin only calls it and has no compiler code.
- **Every class is an entry.** Until now JVM code could call the static methods of one class per JAR. A build of folders hangs the library on a generated empty class, and binds the public static methods of all classes. `packageNativeJar` and `rjc run` keep the
  old rule. Each class also has its own list for native code of other JARs (`NativeApi`), in one table of the library; the format of the lists did not change.
- **In the project's JAR:** the native classes, the library and the runtime are packed into it, and the digests go into its manifest, where the loader looks for them. So a published project needs no second artifact.
- **Tested** from outside projects that get the plugin from a Maven repository in a folder, offline: run, install, the JAR alone, nothing rebuilt when nothing changed, a changed module of a Rust file, the place of a mistake, one project using another's native code.
  The JAR of the sample runs on Java 8, 11, 17, 21 and 22+. By hand: Gradle on Java 21.
- **Program starts in the tests:** the runs of the examples that only say what plain Java prints, and those without native memory, use the small collector and the first compiler. One start takes 219 ms of processor time instead of 391 (Java 22+, least of 5). The runs that test native code are unchanged.
- **Limits:** not published: that needs an account of the owner at the Plugin Portal and a license. One native source folder for each project, none for tests. Two native classes of a project need two simple names.
  No Kotlin or Android projects tried. JARs packed together by other plugins lose the manifest sections unless told otherwise.

### D-2026-12-27-06 — Sealed interfaces, methods of records and generic methods in native code

- **What works:** a sealed interface whose permitted classes are records: as a parameter, a result, a local, an element of an array; calls through it, default and private methods, `Shape.super.m()`; `instanceof` and `switch` with type and record
  patterns. Methods of records, static ones too, and constants in records and interfaces. Generic static methods of the program's classes, with bounds, called with numbers, records, interfaces and library types. Also `f(x).a()` of a call that
  returns a record. Example `shapes/`.
- **The form:** `JavaForms` runs before the lowering and writes these forms as Java that has none of them. javac checks that Java again, so a place that the pass missed is meant to fail the build. A program without the forms is passed on
  as it is. A generic method becomes one copy for each list of types, as rustc does; a box that a type parameter stands for becomes the primitive. An interface becomes a record of a number, which says the class, and of the components, where classes share
  those of the same type. A call through it is a `switch`, so rustc can inline each method. Lines stay in place, and messages about a copy name the user's file and line.
- **Why not a Rust enum or `dyn`:** records already cross to Java, live in arrays and are lowered. An enum needs a second path through each of these, `dyn` an address and an indirect call. The price is that a value is as large as all different components
  together.
- **Who runs what:** a method of a record that native code calls is native. When Java code calls the same method on its object, it runs on the JVM, from the same source.
- **Measured** (Windows, 200,000 elements, best of 60 rounds, three runs): two calls through an interface with three classes take 0.68 ns for each element, in plain Java 4.8 to 5.0 ns. A generic `larger` over doubles takes 0.95 ns, in plain Java 0.96 to 1.06 ns:
  no difference to speak of, since the JVM removes those boxes itself.
- **Refused, because the result could differ from Java's:** `==` of two values of an interface or a type parameter; one of two values of different types in a generic method (Java keeps two boxes, primitives would be widened); a cast to a type parameter;
  `null` for an interface.
- **Limits:** the interface permits only records, each in a file of its own among the native sources, no other interface. An interface that is not sealed serves only as a bound. No generic classes, interfaces or methods of records; no generic instance methods.
  A generic method cannot be called from JVM code. No `when`, no cast to a record of the interface, no pattern inside a pattern, no method reference to such a method. A pattern with names needs a variable that is assigned once, except in a `switch` statement.
  Native objects implement no interface of the program, and their public methods take none. No `toString`, `equals` or `hashCode` of an interface or a record. A record keeps the accessors and the constructor that Java gives it.

### D-2026-12-27-05 — try, catch and finally in native code

- **What works:** `try` with any number of `catch`es, `A | B`, `finally`, and all of them inside each other; `return`, `break` and `continue` out of each part, where that of a `finally` wins, as in Java; `throw e;` of a caught exception;
  `e.getMessage()`. In static methods, private helpers, native objects, their constructors, and lambdas. Examples `values/Catches`, `values/Guarded`.
- **What can be caught:** all that native code throws: the exceptions of `Thrown`, those of Java's own checks (index, division, size, overflow, no memory), `Panic`, `RustException`, and the classes above them. Naming another class is an error.
- **The form:** a new IR statement, `ScalarFlow.Try`. The body is a closure under `__rjc_guard`, which already turned panics into faults at the export. What leaves the closure is a value, `RjcFlow`: the end, a return, or a break with its
  label; the statement after the closure acts on it (`try_catch.rs`). rustc checks every borrow over it. A returned text or array that a local holds is taken out of the local, or copied where the function has a `finally`, which may still read it.
- **Messages** of Java's checks differ between Java versions. `fault_text.rs`, until now a part of the JNI boundary, writes them for `getMessage()` too, in the form that the JVM told the library. The foreign-function binding tells
  nothing and needs nothing: it runs on Java 22 and later, whose forms are the first ones.
- **Not around the JVM:** a method with a `try` whose code reaches a `@Jvm` method, or a native method of another JAR, is refused. Only the JVM knows the class of their exceptions, and letting them pass a `catch (RuntimeException e)`
  unseen would be wrong.
- **Guarantees:** the setup of the guard is not proven free of allocation or locks, so a method with a `try` gets no such guarantee. It never has `NO_EXCEPTIONS`, even with `catch (Throwable t)`.
- **Measured** (Windows, Java 25, best of 25 rounds in one run): dividing over 100,000 ints takes 1.30 ns for each without a try, 1.29 with one around the loop, 1.31 with one inside it. An exception thrown and caught takes 31 ns, in plain Java 308 ns.
- **Annotations:** a native method may carry `@SuppressWarnings` and `@Deprecated`.
- **Limits:** no `try` with resources; no exception classes of the program and no checked ones; of a caught exception only `getMessage()` and `throw e;`, no cause, no stack trace, no other variable for it. `getMessage()` of an exception
  without a message is a panic, as no String of native code is null. A `StackOverflowError` can be caught since D-2026-12-28-07.

### D-2026-12-27-04 — The slow tests run beside the work

- **`tools/background_gate.py`** runs the whole gate on a copy of the project with half the test threads at low priority, so the files can be edited meanwhile. It shares the cache of built libraries, whose keys are contents. No test is left
  out. `status` says when the result is for older files. First run: passed, 353 s with the machine in use, against 185 s in front.
- **GitHub** keeps the built libraries, Gradle's JARs and the crates of the example between runs, by the content they come from. Whether that shortens a run was not measured yet.

### D-2026-12-27-03 — Joining texts in native code

- **What works:** `a + b` with Strings, `RustString`s, numbers, chars and booleans; `s += x`; `String.valueOf(x)` and `Integer.toString(x)` and the like for primitives; `equals` of two Strings; private helper methods and methods of
  native objects that return a String; a `float` or `double` in the message of an exception. Example `values/Joins`, `TextJoins`, `text_join.rs`.
- **The form:** one new Rust String for a whole chain of `+`. A Java String stays a view (`&str`). Only a variable that is assigned a new text later is a Rust String itself, so `s += x` and `s = s + x` add at its end instead of copying
  it. Another name for such a text (`old = s`) is a copy, because Java's name keeps the old text. rustc checks every view: a missed copy would be a failed build, not a wrong result.
- **Floats and doubles** are written as Java 19 and later write them, checked by comparing 9,078,207 values (all powers of two and their neighbours, 1 to 99 times each power of ten, random bits) with Java 25: no difference. Rust's
  shortest digits differ from Java's only for a value exactly between two texts, where Java takes the even digit. **Java 8 to 18 write some values with more digits than needed** (JDK-4511638, fixed in 19); native code
  gives the corrected text there too.
- **Measured** (Windows, Java 25, median of 9, plain Java against native): a text grown 1,000 times 112 to 128 ns against 10 to 13 ns for each addition, grown 20,000 times about 3,000 ns against 13 to 16 ns. **Slower:** a new line of 7 parts
  52 to 61 ns against 73 to 87 ns, a double 43 to 49 ns against 136 ns, a small text given back to Java 7 to 9 ns against 74 to 107 ns. Not looked into further; the allocation of a new String is the first suspect.
- **Limits:** half of a surrogate pair as a part is a panic (`s += text.charAt(i)` over an emoji), since no Rust text holds it. A lambda gives no new String (a `RustString` instead). No `StringBuilder`, `concat`, `String.format` or `repeat` yet.
  No String fields in native objects. Recursion stays refused.

### D-2026-12-27-02 — Native libraries name no folder of the computer that built them

- **Before:** every library had folder names in it, for example `C:\Users\<name>\.rustup\..` from the places of possible panics in Rust's library, RJC's temporary folder and that of the user's Rust file. Whoever got
  the JAR could read the name of the Windows user. JARs built before 2026-12-27 still have them.
- **Now:** rustc leaves them out with `--remap-path-prefix` (`PlaceNames`): Rust's own files are `/rustc/<commit>/library/..`, as in Rust's archives, others have the name without the folder. On macOS the library also
  gets an install name (`@rpath/..`), else the path that it was linked to would be in it. The same for the crates and for a Rust program of `rjc run`.
- **Errors of rustc** still name the whole path of the user's file: RJC puts it back into the message. (`--remap-path-scope`, which would do this in rustc, is not stable in 1.94.)
- **Test:** a file alone and one with a module, both processor levels: no home folder, temporary folder or source folder in the library (`RustFileTest`).
- **Found by the test on macOS** (GitHub run of `a83d6d0`): Apple's linker also lists the files that it linked, with their folders, for debuggers (`N_OSO`). `-Wl,-S` leaves that list out. Not yet seen passing on a Mac.
- **Limits:** what a program puts in itself, such as `env!`, stays. A profile-guided build was not looked at.
- **Side effect:** the key of the library cache no longer has temporary folders, so user's crates are found there too.

### D-2026-12-27-01 — Crates of crates.io in Rust files

- **What:** a user's Rust file names crates in a comment at its start (`//! ```cargo` with `[dependencies]`, or `// cargo-deps: regex="1"`), the form of rust-script (`src/manifest.rs`, commit `99d2c790`).
  rustc sees a comment, so editors and plain rustc read the file as before. Cargo's own frontmatter (`---`) is not stable in Rust 1.94.
- **How:** Cargo resolves, downloads and builds; nothing of it is written again. RJC makes an empty package with these dependencies, reads `cargo metadata` (the name of each crate in the code, and its
  package) and the messages of `cargo build` (the library of each package, the folders of C libraries), and gives them as `--extern` and `-L` to the calls of rustc that it had already. The user's file is
  then a crate of its own. `RustCrates`, `Json`.
- **Versions:** in `<file>.lock` beside the source, written when cargo chooses something new. Builds are kept in `~/.rjc/crates` by the digest of rustc, target, options, dependencies and versions, the 20 used last;
  what only cargo needs is deleted.
- **Processor levels:** the crates are built for both. With RJC's own Rust on Windows only for the baseline: its linker needs arguments that cargo gives to build scripts only when no target is named, and then
  the higher level would be theirs too.
- **Licenses:** a list and the texts that the crates bring are in the JAR, `META-INF/licenses/crates`. RJC does not judge them.
- **Own Rust:** `rjc install-rust` fetches cargo too, 8 to 11 MB more.
- **Tried by hand** on Windows x86-64 with `regex`, `serde` (its macros), `serde_json` under another name, 15 crates in all: first run 19 s, after a change in the file 4.4 s, without a change 0.5 s. The very first
  use of cargo on that computer took 2 minutes more before anything was built; a repetition of that step took 1.4 s. The gate uses made-up crates and no network (`RustCratesTest`); the workflow on GitHub
  runs the real example.
- **Also tried on Windows:** RJC's own Rust, without Microsoft's linker, with the same real crates (17 s the first time), and `--windows-parts`.
- **Limits:** no crates of a folder, no other tables. Overflow checks in crates are those of cargo's release builds (off), in the user's file they are on. A crate of the C world may need a C compiler. Two
  Rust files that name the same crate with different features each keep their own (tried with `serde_json`). Two builds of one crate for one program are refused when it cannot be told which is meant (own Rust on Windows alone).
- **Found on the way:** native libraries named folders of the computer that built them: D-2026-12-27-02.

### D-2026-12-26-11 — The whole gate on Linux and macOS

- **What:** `.github/workflows/full-tests.yml` runs `rjcVerifyLocal` on Linux x86-64, Linux ARM64 and macOS Apple Silicon at each push to `guarantees` or `main`. `tools/ci_failures.py` writes the
  failures as annotations, which can be read without the log.
- **First run:** Linux ARM64: 911 tests, 10 failed, 1 skipped, 6 minutes. Linux x86-64: 7 failed, 1 skipped, 15 minutes. On both the cases on Java 8, 11 and 17 failed too. macOS: GitHub had no free
  machine, nothing ran. Causes found in the code:
  - Expected values were made by Rust on Windows x86-64. Rust answers differently elsewhere: error texts of the system, sizes of hash tables (hashbrown's groups have 8 bytes on ARM, 16 on x86-64).
    The workflow now computes them with the Rust of the machine first (`tools/generate_families.py --rustc`). Cases marked as Windows-only are left out of the Rust programs there.
  - `definitions/runtime-api.txt` recorded `static final` fields that are computed when the class starts as if javac copied them. It now records values only for fields with a `ConstantValue`.
  - The optimization report took the file name of a Windows path by the rules of the system it runs on.
  - Tests that expected two libraries (ARM64 has one), and rustfmt that was not installed.
- **Not only a test:** off Windows, Rust allocates 56 bytes to raise a panic (`panic_unwind/src/gcc.rs`, `Exception`). RJC uses a panic to carry an `OutOfMemoryError` out of some of std's code. When not
  even 56 bytes are left, the process ends instead, as any Rust program does there. A large request that fails is not affected.
- **Found by the gate here:** HotSpot replaces an exception that hot code throws often by one without its text. `ArithmeticException` lost `/ by zero` in 4 of 150 plain Java runs of the pair example on
  Java 22 and in 99 of 150 on Java 26; in none of 150 with `-XX:-OmitStackTraceInFastThrow`. Native code always gives the text. `OtherJarTest` makes its expected output with that option now.
- **Gate on Windows:** 911 tests, 1 failed (that one), 5m 35s. The test was corrected and passes alone; the gate was not run again.
- **Checked on Windows:** the affected tests; every program of expected values compiles for Linux x86-64 and macOS ARM64.
- **Second run:** 911 tests on each machine, 1 failed (`RustSocketTest`), 1 skipped (kept libraries, a mechanism of Windows only). Linux ARM64 10 minutes, Linux x86-64 12, macOS 16. The Mac ran the
  compiler's tests one after another, because it has 3 processors and the default is half of them; the workflow asks for 3 threads now, and each finished test class prints a line. Two causes: macOS words an
  unknown host differently (corrected), and the peer of a finished connection.
- **Limits:** Rust's `TcpStream::peer_addr` fails on Linux and macOS when both ends have finished; Java keeps the address and RJC's class returns it. Java does not tell a child's end by a signal from a code of 128 and more. No Intel Mac and no Windows ARM64.
- **Third run:** Linux ARM64 and x86-64: 911 tests, none failed, 1 skipped, 9 and 12 minutes. macOS got no machine again.
- **Cases for every system:** 1,590 of the 2,494 cases of std::fs, path, process, env, time, net and io streams were marked Windows-only and passed over elsewhere. 151 are now; the others run
  everywhere, against the answers of the Rust of that machine. std::process has 67 new cases for Unix, with sh and grep as children. The results on Windows are the same as before. 
- **Fourth run:** no result. A new case waited for ever on Linux, where a connection taken from a listener that does not wait does wait itself (`accept4` without `SOCK_NONBLOCK`; RJC's runtime does the
  same). The case has a time limit now. A program of expected values that fails or takes more than 2 minutes no longer costs the values of the others, and the tests that depend on the system end after
  5 minutes and say where they waited.
- **Fifth run, the first with Linux's own answers:** 911 tests; 2 failed on ARM64, 4 on x86-64. All cases of std::fs, path, env and time agreed on Java 22. Corrected in the runtime for Linux:
  - Older versions of Java give the time of the last change as the time of creation. `Metadata::created` is an error of the kind Unsupported there.
  - Time limits of sockets are rounded up to 1 ms, and one that is too long is none, as the kernel does (a kernel with 250 ticks a second rounds to 4 ms; RJC does not).
  - A socket bound to an address of version 6 refuses one of version 4 with Rust's codes, and an option of version 6 on a socket of version 4 gives 95.
  - The Debug text of a command escapes `'` in the program, the arguments and the directory.
- **Two failures were the workflow's:** the x86-64 machine loaded the values of the ARM64 one, because the name of one cache was the start of the other's. The names differ now, and the key of each
  value holds the system and the processor.
- **macOS, the same run:** 911 tests, 2 failed, 15 minutes with the values; std::fs, path, env and time agreed there too. Corrected for macOS: its codes for addresses and options of the wrong version, a datagram to
  port 0, a second shutdown of the same direction, and a file in the place of a directory when a program starts. Left as they are: Java sends datagrams of 65,507 bytes where Rust stops at 9,216; the
  longest time limit, with which Rust 1.94.1 panics when it is read back.
- **Sixth run:** 911 tests, none failed on any of the three machines (Linux ARM64 6 minutes, x86-64 11, macOS 16). One case failed on Java 8 on macOS: that Java reads the times of a file in whole seconds there
  (`UnixNativeDispatcher.c`, `prepAttributes`: the nanoseconds are read only with `_POSIX_C_SOURCE >= 200809L`). A limit of that Java, recorded at `Metadata`; the case uses whole seconds there now.
- **Seventh run:** 917 tests, none failed on any of the three machines, and the example with real crates ran on all three. The case of file times passes on Java 8 on macOS. Another case failed there, by timing: Java 8
  reads what has arrived after it connects a datagram socket (`DatagramChannelImpl.connect`), and gave the refusal of an earlier datagram as a failure of `connect`, though the socket was connected. Rust's `connect` succeeds;
  RJC's does now too. Corrected from the source of jdk8u; the next run on a Mac did not fail there, which for a case of timing is no proof.
- **Limits of sockets on Unix:** Rust sets the options of version 4 also for a socket of version 6, and joins groups of version 4 with it; Java refuses both, and so does RJC's class.

### D-2026-12-26-10 — One runtime JAR for all native JARs of a program; optional JARs

- **What:** `--runtime=separate` (Gradle `-PrjcRuntime=separate`) leaves the runtime classes out of the native JAR and writes `rjc-runtime.jar` beside it, once for all. The manifest's `Class-Path` names
  it, so `java -jar` and a class path find it there. The default stays: a JAR that carries its own runtime and needs nothing beside it.
- **Two versions of RJC in one program.** `RuntimeVersion` has two numbers: ABI, the version that this RJC builds for, and OLDEST, the oldest one its runtime still serves. The newest runtime serves
  the JARs of all versions between. Before, the numbers had to be equal, and on the JNI side the runtime was not compared at all.
- **The promise is checked.** `definitions/runtime-api.txt` has a line for each public member of `dev.rjc.runtime` with the version it came with and, if so, went with. `RuntimeApiTest` fails when a
  member is gone, a constant or the position of an enum constant changed, and OLDEST was not raised. `:compiler:rjcRuntimeApi` updates the file.
- **Errors that name the JARs,** before any other class of the runtime is used: no runtime, one that is too old or too new, and two that are mixed, because the JVM takes each class from the first JAR
  that has it.
- **Calls between native JARs** now depend on OLDEST: JARs of versions 6 and 7 call each other.
- **Optional JARs:** `--optional-jar=physics.jar` (`-PrjcOptionalJars`). The program may lack it. A call of its native code then throws `NoClassDefFoundError`, as Java code would get. Another version of it
  is still an error at load. `NoClassDefFoundError` can now also be thrown by native code.
- **Measured** ([result](../benchmarks/results/2026-12-26/separate-runtime.txt)): 123 KB for a small native JAR in place of 2.5 MB; rjc-runtime.jar has 2.4 MB. The start takes 2 to 5 ms longer in the
  median of 20 runs, less than the runs differ among themselves.
- **Checked:** Java 8, 21 and 26: the pair of JARs with one runtime beside them; without the optional one; without a runtime; with a class of another runtime first. Java 21 and 26: each JAR in a class
  loader of its own, with a runtime of its own or with the one of their parent. By hand: the JARs that the RJC of D-2026-12-26-09 built (version 6) with the new runtime, alone and together with a JAR of
  version 7. Last round's test of class loaders gave both JARs one runtime, through the parent.
- **Gate:** 911 tests, none failed or skipped, 6m 6s: every library was built again because of the version number, and another project was built on the computer at the same time, so
  the time says nothing about this change.
- **Limits:** the record does not cover the Rust library's Java classes (`dev.rjc.rust`): a method missing there is a `NoSuchMethodError` at its call. Whoever changes the runtime decides when ABI goes up;
  the test cannot know which versions are in use. In one class loader an older carried runtime before a newer one is an error and not repaired. No Maven artifact of rjc-runtime.jar yet.

### D-2026-12-26-09 — Native code of one JAR calls native code of another

- **What:** native code calls a public native method of a class in another RJC JAR as any Java method; the call goes from one library into the other without Java between them. The JAR is named when the
  caller is built: `--jar=physics.jar` for the packager, `-PrjcJars=physics.jar` for Gradle, `physics.jar` for `rjc run`. Example `examples/native-jar/demo/nativejar/pair`. Java code of the
  build can use any JAR named so, also one without native code.
- **The list.** Every native JAR has `META-INF/rjc/api/<class>`: for each public static native method its C function, the types, and a fingerprint of these, the names and the ABI version. The library
  gives the address of a line by its number (`rjc_api`), so its exported names stay its own matter. A line can also say why a method cannot be called.
- **The call.** The C interface that the method has for Java, through a function pointer. Rust's own interface differs between compilers, so it is not used. The caller's binding class asks for the
  addresses when it is loaded and gives them to its library (`rjc_import`) before any native method runs (`NativeImports`).
- **Differences are errors.** Another fingerprint, a missing method or a missing JAR stops the program when the caller's class is loaded, and the message names both JARs and the method. There is no
  second way through Java.
- **Values:** primitives, Strings, slices and `SharedArray`/`SharedView` of primitives. A returned text is copied once. Two uses of one array in a call that writes it are refused when it is built.
- **Exceptions and panics** go through as value and status (`JavaFault::Other`), so Java sees what the other JAR's method throws. The JNI side now reads a message at the address in the result and no longer
  from its own library: the text can be in the other one.
- **The other library stays loaded:** the caller holds its class, and a library that gave an address is not unloaded when the program ends, because a daemon thread may still be in it.
- **Guarantees:** none of the ten properties is proven of a method that calls another JAR; the code there can be another version when the program runs. A call is indirect, so rustc cannot inline it.
- **Found on the way:** javac looked for plugins on the class path of the sources, through a class loader that it never closed. It kept the JARs open, and a JAR could have run code in the
  compiler. The search path is empty now.
- **Measured** (one run, best of 7, [result](../benchmarks/results/2026-12-26/native-calls-native.txt)): 1.1 ns a call on Java 26, 21 and 8; through Java 26, 92 and 115 ns. A text of 20
  characters in and out: 33 to 41 ns, through Java 145 to 472.
- **Checked:** Java 8, 11, 17, 21, 22 and 26 against plain Java, with and without AVX2 libraries, `-Xcheck:jni`, each JAR in a class loader of its own (with one runtime for both; D-2026-12-26-10), four threads, the end of the program while both
  libraries run, a changed list, a list without the method, no JAR.
- **Gate:** 908 tests, 3m 6s, with 8 test threads and the libraries kept. The run before it, with every library built again, took 4m 6s and failed in one test, whose program ended while it was
  still loading a library.
- **ABI version 6.** JARs built before have to be built again.
- **Limits:** only the first native class of a JAR has a list, not its helper classes and Rust files. No native objects, records or arrays of records. A method that may call Java is not callable
  directly: the caller would have to hold its arrays alone. Two JARs that call each other cannot both be built first. Runtimes of different versions: D-2026-12-26-10.

### D-2026-12-26-08 — Native code calls Java

- **What:** native Java code calls a static `@Jvm` method of the same build. `game.say(text)` in native code runs on the JVM and comes back. Example `examples/native-jar/demo/nativejar/calls`.
- **Values:** primitives, Strings (copied as UTF-8, checked) and `void`. An object, array or record is refused when the JAR is built, with what to do instead. Java's `null` for a String
  is a `NullPointerException` that names the method.
- **Exceptions:** the same Java object reaches the Java code that called the native method, also a checked one, with its cause. Native code stops at the call; what it wrote before stays, as in Java.
- **Two ways, chosen by the binding class that was loaded.** Java 22 and later: a function pointer for each method (`Linker.upcallStub`), made when the class is loaded. Java 8 to 21: JNI,
  with the method's id kept. An exception must not leave a function pointer (the JVM ends the process), so generated Java catches it, and native code returns the new status 10.
- **Stack overflow:** the JVM would throw before the first line of the generated method, where nothing can catch it. Rust checks for 160 KiB of free stack before the call and ends with
  `StackOverflowError`. The JVM's own zones are 48 KiB on Windows (`-XX:+PrintFlagsFinal`, Java 22 and 26). A thread with a 256 KiB stack can therefore hardly call Java.
- **Calls inside calls.** Four mechanisms assumed that native code never calls Java, and were changed: the copy buffer (`NativeSlices`) hands out memory after what is in use;
  a record's slots belong to one call (`NativeResult.take`); shared arrays and native objects have no owner while such a call uses them, so Java code inside it cannot read, write, close or
  lend them (`lendAlone`, `useAlone`: an `IllegalStateException`); and Java arrays are always copied, never lent, because a lent array stops the JVM's safepoints and forbids JNI calls.
  A shared view may still be read by both.
- **Guarantees:** no property is proven of a method that calls Java, and `@NativeOnly` refuses it, also through other methods.
- **ABI version 5.** The generated library and the runtime classes must agree on the new status.
- **Measured** (one run, best of 7, [result](../benchmarks/results/2026-12-26/native-calls-java.txt)): 24 ns on Java 26, 77 on Java 21, 98 on Java 8; Java to native is 4 ns in the same program.
  A text of 20 characters in and out: 92 ns on Java 26. So a loop with one call for each element belongs on the Java side, or the work in batches.
- **Checked:** Java 8, 11, 17, 21 and 22 against plain Java, `-Xcheck:jni` on Java 21, the eight kinds of misuse on both boundaries.
- **Gate:** 905 tests, 3m 54s, with every native library built again because of the ABI version. The compiler tests alone, libraries kept, one run each: 171 s with 6 test threads,
  154 s with 8. The default is now 8 at most, and still at most half of the processors.
- **Limits:** no methods of objects, no lambdas from Java (`impl Fn` in a Rust file is still refused), no calls from a Rust file, no arrays or records. The method must not be private. A constructor that
  calls Java takes primitives and Strings only. With function pointers the class of the JAR is never unloaded. The stack check on Linux and macOS is written but was not run.

### D-2026-12-26-07 — Rust types with private fields are objects that Java holds; aliases

- **Which types:** one that a record cannot show: a field is not `pub` for all, or has a type that Java cannot have, or there is no field. Before, these were refused (D-2026-12-26-04).
  An enum becomes one only for a field's type. javac's message about a missing constructor or name is followed by the reason.
- **What Java has:** a final class with the type's methods, `AutoCloseable`, over `NativeHandle`, as native objects have (D-2026-12-14-07): used by the thread that made it, closed once,
  freed by the garbage collector's cleaner when it was not closed. The value is a `Box` in Rust; only its address crosses.
- **`&mut self` changes the object itself.** A method that returns `&mut Self` or `&Self` gives Java the same object; that it is the same one is checked.
- **By value** (`self`, `other: Account`): Rust owns it from then on, and the Java object is closed. Arguments are made before that, so a null text gives nothing away.
  After a panic the object given away stays closed.
- **One object twice in a call** is refused unless Rust only reads both.
- **Not `Send`:** such a value is dropped only by its own thread. When it is not closed it stays until the program ends. rustc tells which types these are.
- **Aliases** (`type Id = u32`, `type Answer<T> = Result<T, String>`) and constants (`[f64; SIDES]`, a plain number) are followed, also from another module.
- **`pub(crate)` fields** make an object now, also in a source of one file.
- **Speed** ([values](../benchmarks/results/2026-12-26/rust-file-calls.txt), one run): a method that reads or changes an object 11 to 12 ns, a call with one number 10, made and closed 66.
- **Checked:** `RustFileTest` (example `bank` on both boundaries and packaged for Java 8: closing, wrong thread, two objects, values given away, garbage collection; a value that is not `Send`).
- **Limits:** an object is a parameter, a result, or in an `Option` or `Result`, not in a list, tuple or record; no borrowed object as a result; native Java code does not call functions with
  objects; no types with lifetimes or type parameters; one thread. An own `close` method is only in the file's class (`Bank.accountClose`).

### D-2026-12-26-06 — Enums with fields, methods, tuples, maps of Rust files

- **An enum with fields** is a sealed interface with a record for each value (`Payment.Card`); fields without names are `value`, or `value0`, `value1`. The records hide other
  types of their names, so types are written with their package there; without a package such an enum is refused. A tuple struct is a record too.
- **Methods:** a public function in an `impl` block of a type that Java has, in any module of the source, is a method of the Java type, and a static method of the file's class
  (`basket.total()` is `Market.basketTotal(basket)`), which native Java code calls for structs of numbers. `new` is `of`. A type at the root needs no function that names it.
- **`&mut self`:** Java's records do not change. The result is the changed value, or a `Tuple2` of it and what the method returns. After an `Err` the changes are lost.
- **What Java cannot have of a type's methods is left out,** as sources that worked before have such methods. When javac then misses the name, the message says why.
  A `pub fn` outside `impl` is refused as before. Left out in the Java type only: names that Java has there (`toString`, the accessor of a field).
- **More types:** tuples of 2 to 4 (`Tuple2`), `HashMap`, `BTreeMap`, `HashSet`, `BTreeSet` (`java.util.Map`, `Set`, in Rust's order), `Box<T>`, `[T; 3]`. Names are followed through `use .. as`.
  Keys with lists are refused: Java compares arrays by identity.
- **Records in native sources** may have `@Jvm` methods now, for all users.
- **Repaired:** a Rust function named `shared` had the name of a helper method in the generated class.
- **Speed** ([values](../benchmarks/results/2026-12-26/rust-file-calls.txt), one run): method of a struct 14 ns, one that changes it 33, an enum with a field in 25, in and out 55, a tuple out 42,
  a map of 1000 numbers 16 ns an entry in and 30 out.
- **Checked:** `RustFileTest` (example `market` on both boundaries and packaged for Java 8, methods from native Java, which methods are found, names that hide others, more refusals).
- **Limits** (some lifted by D-2026-12-26-07): no trait methods or generic types; `&mut S` only as `self`; no `self: Rc<Self>`.

### D-2026-12-26-05 — Rust sources of several files, enums, structs with texts

- **Several files:** a source with `mod other;`, `crate::` or `include_str!` is compiled as a crate of its own (`RustCrate`), so its paths mean what the user means.
  rustc lists the files it reads (`--emit=dep-info`, 0.05 s); RJC compiles a copy, whose root names at its end the types Java has too, as they may be in private
  modules. `--remap-path-prefix` keeps the user's files in error messages. One file without those stays a module of the library.
- **Names** are found by `RustModule`: declarations, `use` with groups, `as` and `*`, nested modules. `pub use other::f` in the named file gives Java the function too.
  rustc compiles the paths that were found, so a wrong finding is an error, not another type.
- **Enums** without fields in their values are Java enums (`DeepWinter` is `DEEP_WINTER`), which cross as their place.
- **Values that have no common layout** (structs with `String`, `Vec`, `Option`, enums or structs of these, also of themselves in a list; `Vec<bool>`, `Vec<char>`,
  `Vec<Option<..>>`, `&[&str]`, `Option<&str>`) cross as bytes: `RustPack` makes the Java class and the Rust code, `RustBytes` is the buffer. Rust reads them with checked slices.
- **Lifetimes** in a function are read over; rustc checks them in the generated call. `&'static str` is a result, not a parameter.
- **An array of structs that Rust only reads** crosses as bytes now: shared memory for one call cost 18 ns a struct with 1000 of them, bytes 7, a `SharedView` that stays 0.6.
- **Speed** ([values](../benchmarks/results/2026-12-26/rust-file-calls.txt)): a call with a number 10 ns, with a struct of three `double` 12, in and out 16, an enum in and out 12, a struct
  with a text and a list 93, in and out 180. A small function in a crate of its own is inlined into native Java code as one in the same crate.
- **Checked:** `RustFileTest` (example `forest` on both boundaries, packaged for Java 8, 11 more refusals), `RunCommandTest`, `RustBytesTest`.
- **Limits** (some lifted by D-2026-12-26-06): no generic struct or `#[path]` for a type that Java has; private fields; `&mut` of a value with texts;
  native Java code does not call a function with enums or such values; no crates from crates.io. rustc's list of files is that of the computer that builds, also for another target.

### D-2026-12-26-04 — Structs, unsigned numbers and `char` in Rust files; a program is built once

- **Structs:** a `pub struct` with `pub` named fields that a `pub fn` names becomes a Java record of the same name, with the structs in its fields.
  It crosses as `S`, `&S`, `&[S]`, `&mut [S]`, `Vec<S>` and `Option<S>` (result). Fields: numbers, `bool`, `char`, structs of the file.
- **No layout is assumed.** The generated library converts field by field between RJC's `repr(C)` struct and the user's. For `&[S]` a constant that rustc
  computes compares size, alignment and every field's offset: equal, and Java's shared memory is lent as it is; else, or with a `char` or `usize` in it, the
  elements are copied. `&mut [S]` is never copied: with another layout rustc stops with "write #[repr(C)] before struct S".
- **In Java:** `&[S]` takes a `SharedView<S>` and `&mut [S]` a `SharedArray<S>`, without a copy from Java. A second method takes `S[]`, copied to shared memory
  and back; after a panic the elements that Rust had changed are changed, as in Rust.
- **Unsigned numbers** have the bits of the signed Java type, as in the classes `U8` to `USize`: `u8` a `byte`, `u16` a `char`, `u32` an `int`, `u64` a `long`.
  A `char` is its code point in an `int`; an `int` that is none is a `Panic`. Native Java code that lends a `byte[]` for `&[u8]` calls a second function.
- **Found on the way:** the exports of functions in a second source file that return a record had the name of the first file's (`exportName`).
- **`rjc run` keeps what it built** (`KeptPrograms`, the last 20 in `~/.rjc/runs`): named by the digest of sources, options, rustc, JDK and RJC. For a program
  that is one Rust file, the files that rustc read (dep-info) are compared too, so a changed `mod` counts. A file with `env!` is always built. `--fresh` builds again.
  Example with 3 files, second run: 3.3 s before, 0.5 s now; a lone Rust program 0.6 s and 0.3 s (Windows, one machine, one to three runs each).
- **rustc's warnings** are off for a library with a Rust file: they were about generated code, and hid the user's error.
- **Checked:** `RustFileTest` (both boundaries, a struct that Rust reorders, 14 more refusals), `RunCommandTest`.
- **Limits:** no struct with a lifetime or private field; no `&mut S`; native Java code does not take an `Option<S>`.
  Texts, lists, enums, several files and speed: D-2026-12-26-05.

### D-2026-12-26-03 — A Rust of RJC's own

Step 4 of [RUST-FILES-PLAN](RUST-FILES-PLAN.md): a computer without Rust runs `rjc run App.java physics.rs`.

- **`rjc install-rust`** (`RustInstall`) fetches Rust's own archives from static.rust-lang.org: 106 MB for Windows x86-64, 570 MB unpacked. It asks at a
  terminal; without one it needs `--yes`. `rjc run` offers the same when it finds no Rust, and without a terminal says what to do.
- **Order:** `--rustc`, then rustup's stable toolchain, then RJC's own. `--own-rust` takes RJC's own first.
- **What is trusted:** size and SHA-256 of each archive are in the compiler (`rust-archives.tsv`, release of `definitions/toolchain.json`). Another file is
  deleted and nothing installed. Only https, or this computer. Nothing in an archive is run to install it; a path out of the folder and a link are refused.
- **Place:** `~/.rjc/rust/<release>-<host>` (`-Drjc.home`), moved there when all is unpacked. Deleting the folder removes it. No PATH or registry change.
- **Windows:** the archives of `*-windows-gnullvm` hold compiler, linker and libraries, so the folder is its own `rjc.windowsParts` (D-2026-12-26-02).
- **xz:** `org.tukaani:xz` 1.13 (0BSD), as the JDK reads gzip only and those archives are 176 MB.
- **Checked:** `RustInstallTest` with a server that breaks off, sends another file, more bytes or none. With the real archives, from a local server and with only
  `System32` on the path: install in 7 s, then the examples of `rust-file` print what they print with rustup's Rust.
- **Speed of this target:** level with MSVC, median ratio 1.00 over 46 rows, 34 within 5%. Largest differences: a tree map of a million keys 0.79,
  replacing in a text of 100,000 letters 1.37 with a wide spread ([values](../benchmarks/results/2026-12-26/windows-gnullvm-speed.txt)).
- **Limits:** Linux, macOS and Windows on ARM are in the table and not tried; the first two need a `cc` to link. The Gradle task `packageNativeJar` uses
  this Rust since D-2026-12-28-02. The download is one connection.

### D-2026-12-26-02 — Windows libraries without Microsoft's linker: gnullvm

- **Choice:** `x86_64-pc-windows-gnullvm`, not the `-gnu` of D-2026-12-26-01. It uses the C library that Windows has now, so its mathematics needs no
  workaround: 34 functions gave MSVC's bits for 119,988 arguments each ([values](../benchmarks/results/2026-12-26/windows-gnullvm-math.txt)). Its
  parts have no GCC in them, the link libraries are 0.6 MB instead of 5 MB (compressed; `rust-std` is 27 MB), there is a profiler, and Rust makes
  the same parts for ARM.
- **Use:** `-Drjc.windowsParts=<folder>`, `rjc run --windows-parts <folder>`, `-PrjcWindowsParts=<folder>`. The folder has the `lib` folders of Rust's archives
  `rust-std` and `rust-mingw` for the target. Without it nothing changes. `WindowsParts` has the arguments; the linker is the `rust-lld` that is in
  every Rust. `+crt-static` puts the unwinder into the library, which otherwise asks for a `libunwind.dll`.
- **Place in the JAR:** that of the MSVC target, as a JVM on Windows loads either.
- **Checked:** all 608 tests of the compiler with libraries of this target, without the library cache: none failed, none skipped. In the gate
  `WindowsPartsTest` compares hashes of 24 functions between the targets, where `build/windows-parts` holds the parts; elsewhere it prints NOT RUN.
- **Licenses, read at their source:** the parts come from llvm-mingw 20251104 (Rust 1.94.1, `src/ci/scripts/install-mingw.sh`). LLVM's libunwind:
  Apache 2.0 with the LLVM exception, which lets a program contain it without a notice. The MinGW-w64 runtime (commit `287a0d4d`): permissive
  licenses that ask for their notices beside a binary, so such a JAR has `META-INF/licenses/MinGW-w64-runtime.txt`. That text also names headers from
  Wine under the LGPL; Rust's parts have libraries only, and RJC compiles no such header.
- **Gate:** the cases on Java 8, 11 and 17 are a project of their own (`old-jvm`), since Gradle runs the tasks of one project one after another: they
  waited for the tests of the compiler. `generate_families.py --check` took 44 s and takes 12: `impl_ids` read the whole snapshot for each trait
  of each class, and has an index now. The generated files are the same.
- **Limits:** Windows on ARM is not tried; the parts and rustc must be of one version, which rustc checks.

### D-2026-12-26-01 — rjc run, and a Windows target without Microsoft's linker

Step 3 of [RUST-FILES-PLAN](RUST-FILES-PLAN.md), and the trial that step 4 waited for.

- **`rjc run App.java physics.rs`** (`RunCommand`): builds the JAR in a temporary folder, runs it, gives back the program's exit status and
  deletes the folder. `--native Fast.java` compiles a Java class to native code, `--main` chooses among several main methods, arguments of the
  program stand after `--`. One Rust file alone runs its own `fn main`. `gradlew :compiler:installRjc` puts the command into `build/rjc-cli/bin`.
- **Order of the native sources:** Java classes go before Rust files, as JVM code calls the primary source and the Rust files only.
- **Target `x86_64-pc-windows-gnu`, tried with a compiler wrapper; RJC's own code is unchanged.** Rust's parts `rust-std` and `rust-mingw` 1.94.1 link the
  libraries. All 606 compiler tests ran there, without the library cache: its key has no target of a wrapper. 601 passed at first.
- **Wrong results, found by those tests:** that target takes C's mathematics from MinGW's static library, whose `sin` and `cos` are far off for large
  arguments (`sin(1e22)` was 0.46, right is -0.85) and whose `fma` is not rounded once. LLVM also joins a `sin` and a `cos` into `sincos`, which only
  that library has. **RJC may not use this target without the fix** (and does not use it: D-2026-12-26-02)**:** import the mathematics from `ucrtbase.dll`, and define `sincos` from it. With it
  34 functions gave MSVC's bits for 119,988 arguments each ([values](../benchmarks/results/2026-12-26/windows-gnu-math.txt),
  [source](../benchmarks/results/2026-12-26/windows-gnu-math.rs)), and the failed mathematics test passes.
- **What remains there:** no profile-guided builds (`profiler_builtins` is not in the archive); the test of the optimization report expects paths of
  a toolchain with other folders. One example (`RustScalars`) was reported as skipped, without a reason, in the run before the fix, and passes with it.
- **Gate:** the generated example `RustIntegers` with 3,040 functions is four now (`EXAMPLE_PARTS`), built beside each other.
- **Limits:** the command needs a JDK 22 or newer and an installed Rust; every run compiles again; of several `--native` classes JVM code calls the first.

### D-2026-12-25-19 — Rust files: called from native code, panic messages, Result and Option

Step 2 of [RUST-FILES-PLAN](RUST-FILES-PLAN.md), and what Rust files use everywhere.

- **Beside other sources:** a `.rs` file may stand anywhere in the list of sources, and there may be several, all in the package of the primary source. JVM code calls their functions through the boundary, native Java code calls them directly (`Lowering.helperCall`): both are in one library. A native array goes to a `&[T]` or `&mut [T]` as it is.
- **Measured:** a small function called in a loop takes 1.0 to 1.4 ns from native Java code, as long as the same loop in Java (1.0 to 1.1), and 9 ns from the JVM (one process, Java 25).
- **Panic messages:** `__rjc_guard` keeps the panic with its text, and the boundary reads it there, as the message of a `throw` (D-2026-12-25-16). A first form that copied the text kept LLVM from removing an allocation elsewhere in the library; a guarantee test found it. This holds for every native method. A panic without a text keeps the old message.
- **Result:** the value, or a `dev.rjc.rust.RustException` with the text of the error. The error type needs `Display`; rustc checks that.
- **Option:** `dev.rjc.rust.core.option.Option` of a number or a text. Native code receives the Option itself. To the JVM it crosses as an array of no element or one, or as a text with a sign before it.
- **Texts without a name:** `String s = Str.toUppercase(t).asStr();` failed in rustc, as nothing owned the String. It has a hidden local now (`RustRegionSource.unnamedText`), as an array without a name had.
- **Checked:** `RustFileTest` (example `Garden`, and two files with one function name), `helpers_test.rs`.
- **Limits:** no `Option` of `bool`, or of a text in native code; no place of a panic in its message; native code cannot catch an `Err`; no crates; an editor knows the Java class only after a build.

### D-2026-12-25-18 — A Rust file that Java calls

Step 1 of [RUST-FILES-PLAN](RUST-FILES-PLAN.md): the native source of a build may be a `.rs` file. `physics.rs` becomes the Java class `Physics`, in the package of the Java files beside it.

- **Form:** `RustFile` reads the top-level `pub fn`s and writes a Java class with one native method for each; `kinetic_energy` is `kineticEnergy`. The body of each is one call of the user's function (`Lowering.fileMethod`). Everything else is that of every native method: both boundaries, Java 8 and later, faults, texts, lending of arrays. A panic arrives as `dev.rjc.rust.Panic`.
- **The reading is checked:** only signatures are read, not Rust as a whole. The generated call has the types that were read, so rustc refuses a wrong reading. rustc compiles the user's file itself (`#[path]`), so its errors name the user's file and line.
- **Types:** `bool`, `i8` to `i64`, `f32`, `f64`, `usize` as a `long` (a negative one panics), `&str` and `String`; `&[T]`, `&mut [T]` and `Vec<T>` of `i8` to `i64`, `f32` and `f64`. Arrays pass as Java arrays or as RJC's slices, which borrow a part. A `Vec` or `String` parameter is a copy, as the function owns it.
- **Refused with a reason:** other types, generic, `unsafe`, `async` and `extern` functions, `mod other;` and `include!`. `pub(crate)` functions are left out. Never a silent omission.
- **Checked:** `RustFileTest`, with the example `examples/rust-file` run on both boundaries.
- **Limits:** those of D-2026-12-25-19; `unsafe` inside the file is the user's own.

### D-2026-12-25-17 — Text: vector search, no copy of a returned text, a cheaper append

S22, the owner's question: what makes Java faster, and can native code have it? For text, three of the causes were ours or std's.

- **Search:** `str::find` has no vector code, Java's `indexOf` has. `__rjc_find` (`rust/search.rs`) compares the first and the last byte of the piece at 64 places at once, and the whole piece only where both fit. It is safe Rust: LLVM makes the vector code. Below 64 places, for one byte and for the empty piece it is std's `find`; after many false starts too, so that the time stays in proportion to the text. `Str.find` with a String uses it.
- **`return text.asStr()`** copied a text that ended with the method. Its memory is given away now (`RustRegionSource.ownText`). A text of a field is copied as before.
- **Append:** `String::try_reserve` before each append is a call into std. Whether there is room already is seen before that call (`__rjc_reserve_string`).
- **Measured** ([BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)): find takes half the time, building a text half, upper case and replacing up to 17% less. Building is as fast as Java at 1,000 letters and 1.5 times as fast at 100,000.
- **Tried and not kept:** the same check for a `Vec`: small vectors 13% slower, since try_reserve is inlined there. The search in `replace`: slower than std where matches are close together. A first size for each line of `lines()` from the line before: slower from 40 letters on; `readLine` into one text is the fast form. Other checks of a Java text for surrogates: none faster than that of D-2026-12-24-04.
- **Checked:** a Rust test compares 60,000 random texts of letters of one to four bytes with std. It found a mistake: where std's search takes over, the place could be inside a letter, which panics. Example `values/TextForms` has long texts and texts given away.
- **Left:** a Java text must still be encoded and copied, about 0.13 ns for each letter and 27 ns for a short one, so a single find stays 2.3 to 2.7 times as slow as Java's from 1,000 letters on, and short texts stay slower.

### D-2026-12-25-16 — throw: a fault that carries its class and its message

C35. Native code refused `throw`, so also `default -> throw new ...`.

- **`throw new X(message)`** is a new IR statement, `ScalarFlow.Throw`, written as `return Err(__rjc_thrown(kind, parts))`. It leaves helpers with `?` and lambdas by unwinding, as the faults of divisions and indexes do already (`JavaFault`). What was written before the throw stays written.
- **The classes** have one definition, the enum `dev.rjc.runtime.bridge.Thrown`: 16 unchecked exceptions and errors of `java.lang` and `java.util`. The compiler writes their names into the JNI library, and the foreign-function binding calls their constructors.
- **The message** is a String that native code can evaluate, or texts, integers, chars and booleans joined with `+`. It is built as UTF-16 units, so that half of a surrogate pair and the char 0 arrive as they were. The thread keeps it in native memory and the status carries its address and length; Java, or JNI, reads it before the thread runs native code again. No new export is needed. The ABI version is 4.
- **`throws`** may name unchecked exceptions. A purely native source may import the classes of the list.
- **Guarantees:** a throw violates `NO_EXCEPTIONS`. Making its message is not on the normal path, as with a panic, so `NO_ALLOCATION` still holds.
- **Checked:** examples `values/Throws` and `values/Purse` (constructor and methods of a native object) against plain Java, on the foreign-function binding and on JNI with Java 8, 11, 17 and 21: class, message and absent cause. `NativeSemanticCoverageTest#aThrowIsAFaultWithItsMessage`, `NativeMemoryBudgetTest#aThrowHasItsClassAndMessage`, and a Rust test of the helpers. No speed was measured.
- **Limits:** (`try` and `catch`: D-2026-12-27-05) no exception classes of the program and no checked ones; no cause; no exception that a variable holds; no float or double in a message, whose text differs between Rust and Java; the stack trace starts in the binding, not at the line of the throw.

### D-2026-12-25-15 — switch: one IR statement that is Rust's match

C34. Native code had no `switch`.

- **`ScalarFlow.Switch`** runs one body, that of the first case with the selector's value. Constants of an `int`, `char`, `short`, `byte` or `String` are the patterns of a Rust `match`; a library enum constant, and a label that is no literal constant in the IR, is a guard (`_ if x == ...`). Java's String switch and Rust's `&str` match both compare the text.
- **Fall through** is made of scopes, not of copied bodies: `'b: { 'a: { match x { 1 => break 'a, 2 => break 'b } } body of 1 } body of 2`. Without a fall through the bodies are in the arms. `break` leaves the switch, `continue` the round of the loop around it.
- **A switch expression** gets a local for its value, and its cases run before the statement it is in (`JavaScalarControlFlow.hoist`). That is Java's order when the statement evaluates the switch first, or reads before it only locals and fields that the switch does not assign (`s += switch ...`, `a[i + 1] = switch ...`). Otherwise it is refused, with the advice to give the value a variable of its own.
- **Record patterns with `when`** are a sequence of tests: a record always has its type (D-2026-12-25-14), so only the guards choose. A switch expression without `default` names every constant of its enum, so its last case needs no test.
- **Also fixed:** the variables of a pattern in the initializer of a declaration (`boolean b = p instanceof P(int a, int c) && a > 3;`) were not known, so D-2026-12-25-14 refused them.
- **Checked:** examples `values/Switches` and `arrays/Patterns` against plain Java, on FFM and on JNI with Java 8, 11 and 17; `NativeSemanticCoverageTest#aSwitchIsAMatchWhoseBodiesFallThroughByScopes`. No speed was measured.
- **Limits:** no switch in the condition of a loop or in a lambda without a block; its value is a primitive, a String, a record or a library value that is copied, not an array or a collection; no patterns on library types (`Option.Some`); a pattern case written with a colon ends with `break`, `yield` or `return`.
- **Gate time:** the last gate took 4m 19s after 3m 44s. The example `RustIntegers` sets the length: 117 s in that gate beside the others, 67 s alone, of which translation is 4 to 5 s with none of the new code in its profile. Nothing was changed for it.

### D-2026-12-25-14 — Record patterns, == on library enums, arrays of library values

C05, by what each means in Java and what native code can keep of it.

- **`==`** asks in Java whether two names mean one object. Native values have no identity, so it is refused for records and library values, with the advice to compare what they hold. The constants of a library enum (`Ordering`, `ErrorKind`, ...) are one object each in Java, so there `==` is Rust's `==` on the value (`__rjc_same`). `== null` is refused: a native value is never null. Two boxes keep their refusal.
- **`r instanceof P(int a, var b)`**, nested, `_` and `P p` too: a native record is never null and its class is known, so the test is true and only the variables need values. `JavaScalarControlFlow.match` reads them before the statement. That is Java's order when the record is what the statement evaluates first; for another place in the statement the record must be a local variable that the statement does not assign. A field is refused there, because a method called before may replace it.
- **`VecI32[]`** is `Vec<Vec<i32>>`, a value that native code owns. `all[i]` and `for (VecI32 v : all)` lend the element as a helper's parameter is lent (`&mut Vec<i32>`), `all[i] = v` moves the value in and drops the old one, and `new VecI32[n]` follows the fill rule of D-2026-12-21-19, which now also takes a literal length. rustc refuses the use of an element by a name from before it was replaced (E0499), and of a value by its own name after it went into the array (E0382); Java allows both.
- **Checked:** examples `arrays/Patterns` and `arrays/Shelves` against plain Java. The source of `Patterns` needs Java 21, but its bodies are Rust: the same JAR gives the output of the plain run on Java 8, 11 and 17. `NativeSemanticCoverageTest#patternsConstantsAndArraysOfLibraryValues`, `NativeExecutionTest#aReplacedElementUsedByItsOldNameFailsTheBuild`. No speed was measured.
- **Limits:** no pattern in the condition of a loop or in a lambda without a block; `equals` of records and library values has no native form; an array of library values has one local, made where it is declared: it is no field, parameter or result, and not cloned; elements need a first value (`new()` or `default()`), so arrays of iterators or native objects are written out.
- **Found:** native code has no `switch` at all, statement or expression, although docs/map listed it as done. Corrected there as C34.

### D-2026-12-25-13 — Arrays at the edges: object methods, late assignment, arrays of records and of arrays to Java

What D-2026-12-25-11 and -12 left open in C01.

- **Private methods of native objects** take arrays as static helpers do (`&[T]`, or `&mut [T]` when they write) and return arrays they made. An array of the object's own field is not passed to a method of that object, which has the whole object as `&mut`: refused, with the advice to make the method static.
- **`int[] a; a = new int[n];`**: a variable takes the form of the arrays it is given. It is `[T; N]` on the stack while every array it gets has the same constant length, otherwise a `Vec`. So `int[] a = {1}; a = new int[n];` works too. `P[] all; all = new P[n];` follows the fill rule of D-2026-12-21-19 in its new place.
- **Java receives** `P[]`, `T[][]` and `P[][]`. The export writes the primitives of the elements one after the other, without padding, into the thread's slot that String results use; for rows also their number and lengths. The binding takes them as a `byte[]` and makes the Java array, records through their constructor (`Binding.ENCODED`, `RustRegionSource.put`, `RustKernelEmitter.decoded`).
- **A second name for a library value that a method received to change it** (`VecI32 b = a`) has a source message instead of an internal error.
- **Checked:** example `arrays/Handed` with `arrays/Maze` and `arrays/Mark`, a record with every size of primitive (against plain Java on FFM, and JNI on the older JVMs), and `NativeSemanticCoverageTest#arraysComeLateAndGoToJava`. No speed was measured: each such result is copied twice and read element by element.
- **Limits:** the bytes of one encoded result stay below 2 GiB; when native memory runs out for them the process ends, as for the other handed results; no arrays of three dimensions to Java; methods that Java calls take `int[]` since D-2026-12-28-03.

### D-2026-12-25-12 — Helpers take what they use: several arrays, arrays they write, one collection twice

A helper method took one array, only to read, and beside it only primitives and slices; it took every collection as `&mut`, so one could not go twice to a call.

- **Arrays:** any number, in any place, beside every other parameter a helper takes. A parameter is `&[T]`, or `&mut [T]` when the helper writes an element: itself, through a local that names a row, or through another helper (`RustKernelEmitter.writesArray`). The caller lends a variable, a field, a row, or a new array of primitives. A helper with an array may also return nothing, or an array it made.
- **Library values:** a parameter is `&T` when each use of its name is a call that takes `&self` or `&T`, or a helper that only reads it; any other use makes it `&mut T`. Cells and handles kept their own rule.
- **Twice in one call:** allowed when both parameters only read. An array that the call writes cannot go to it twice, though Java allows it: refused.
- **A wrong result fixed:** `v.push(next())` with `v` a field and `next` putting a new collection there pushed to the new one; Java pushes to the old one. Native code evaluates the arguments before it lends the receiver. Such a call is refused now, for collections, native objects and arrays (`requireSameValues`). The check follows the called methods and refuses only when one of them assigns the field; the rule of D-2026-12-25-11 for `data[next()]` uses it too, and so accepts more than it did.
- **Checked:** example `arrays/Lent` (against plain Java on FFM, and JNI on the older JVMs), `NativeSemanticCoverageTest#aHelperTakesArraysAndCollectionsAsItUsesThem`, and new cases in `#anArrayFieldOfANativeObjectHasItsArrayBeforeAnythingReadsIt`. No speed was measured.
- **Limits:** `fill(a[i], a[i].length)` is refused by rustc (use a local for the length); an array that Java passes to a native method still reaches only helpers that add it up.

### D-2026-12-25-11 — Arrays as fields of native objects, and arrays of arrays

Both were refused since D-2026-12-21-19. A Java array variable is a reference; a Rust `Vec` has one owner. The rule stays that each array has one name in native code, and rustc checks it.

- **Fields:** `private int[] data;` is a `Vec<i32>` in the object's struct, freed with the object. Elements: primitives, records, arrays of these. Java has null in the field until the constructor assigns it, so each constructor assigns every array field in a statement of its own, before it reads the field, calls a method of the object or returns; anything else is refused.
- **Arrays of arrays** are `Vec<Vec<T>>`: `new int[r][c]` (primitives; both lengths are checked before anything is made, as in Java), `{{1, 2}, {3}}`, and `new int[n][]` whose rows the next statement makes (the fill rule of D-2026-12-21-19). `a[i][j]` checks `i` before it evaluates `j`, for a write also before the value. Helpers take and return them. A row can be replaced by a new array, not by another row.
- **A row in a local** (`int[] row = a[i]`, `for (int[] row : a)`) is a borrow, `&mut [T]` when the method writes through it and `&[T]` otherwise. rustc refuses another use of the array while the row is used.
- **An array moves**: `data = larger`, `b = a`. The first name ends there; a later use is rustc's E0382. That is stricter than Java, never different from it. The array of a field cannot leave it, but `t = a; a = b; b = t;` with a field is Rust's `swap`.
- **`clone()`** works for every array of values, with Java's `OutOfMemoryError`; for an array of arrays it is refused, since the rows would get a second name.
- **Order of evaluation:** Java takes the array of `data[next()]` before it calls `next`, native code reads the field after it. When `next` is a method of the object and could put another array there (the field is not final, or it holds rows), the statement is refused; likewise for the assigned value and the body of a for-each loop.
- **Checked:** example `arrays/Grids` with `arrays/Waves` (FFM, and JNI on the older JVMs, against plain Java, exceptions and their texts included); `NativeSemanticCoverageTest#arraysOfArraysAreVecsOfVecsWhoseRowsHaveOneName` and `#anArrayFieldOfANativeObjectHasItsArrayBeforeAnythingReadsIt`; two refusals by rustc in `NativeExecutionTest`.
- **Measured** ([BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)): a stencil over two fields 3.2 times as fast as Java 25; products of arrays of arrays 13 to 23% slower than Java, the plain one as fast as the same code in Rust.
- **Limits:** `new int[a][b][c]` and `new P[r][c]` are refused; no field initializers; two rows do not change places; a row is not written while another row is named; an array field of another object is used through its methods. (Array results and late assignment: D-2026-12-25-13.)

### D-2026-12-25-10 — Collection iterators give their items without an `Option`

The iterators over RJC's collections on the JVM were up to 17 times as slow as a loop over `java.util`; only large trees and maps were faster.

- **`Ends.each`**: every generated iterator that holds an `Ends` overrides `Iterator.each` (D-2026-12-25-08) with it. An item is taken and counted before the step sees it, as with `next()`.
- **`KeyKind`** (`runtime/support`) makes a boxed key of a `long` by a switch, for the hash tables and the trees; it replaces a lambda in each collection.
- **Not kept:** walks that push their items themselves. One more call that HotSpot cannot foresee for each item; slower almost everywhere.
- **Not reached:** walks without a boxed key. The items of a Rust iterator over `i32` are `Integer` in Java's generics; only an iterator class for each type, with its own function types, would avoid it.
- **Checked:** `IteratorEachTest` for 27 collection iterators: items, size hints and the rest, for places to stop, with items taken from the back before, and after an exception.
- **Measured:** "Going through collections" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md), with what got slower.

### D-2026-12-25-09 — Ordered maps and sets of integers have primitive keys on the JVM

`BTreeMapI32`, `BTreeSetU8` and so on had a `java.util.TreeMap` or `TreeSet` inside: two objects of 56 bytes for each key, and `get` and `insert` searched twice.

- **`KeyTree`** (`runtime/support/tree`): a B+ tree with up to 32 keys in a node, all integer types in `long[]`, leaves linked. For an unsigned type the highest bit is turned, which gives its order.
  A full node is divided on the way down; ascending keys fill the leaves. A leaf with under 8 keys is joined with the one beside it where both fit.
- **`OrderedMap` and `OrderedSet`** have the methods of `TreeMap` and `TreeSet` that the generated bodies use, so `BTreeMap<K, V>` keeps the same rules (`MAP_RULES`) over `TreeMap`; it searches once now too.
- **Entries** stay with their key when the tree moves it, and keep the last value when it is removed. An iterator finds its place again after a removal.
- **Checked:** `OrderedTreeTest` against `java.util.TreeMap` with 600 random maps, parts, removals on the way and the tree's own rules; 250,000 keys in and out in three orders; the cases computed by rustc.
- **Measured:** "Ordered maps and sets of integers" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md). Small maps that change got slower; kept for memory, `get` and large maps.
- **Left:** boxed values; an iterator without a boxed key.

### D-2026-12-25-08 — Iterators push their items on the JVM

The rest of S19: "Iterator chains on the JVM" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md).

- **`Iterator.each(step)`** (not a Rust function) gives the items to a test until it answers false. By default it is the loop over `next()`; slice iterators, ranges, `windows`, `chunks`, `Map`, `Filter`,
  `FilterMap`, `Enumerate`, `Skip`, `Zip` and `FlatMap` write it out. `fold`, `count` and `forEach` use it. Native code is unchanged: it calls Rust's own functions.
- **Same behavior:** the state changes before the step sees an item, so stopping or an exception leaves the iterator where `next()` would. `IteratorEachTest` compares items, calls of the user's functions, size
  hints and the rest of the items, for every place to stop.
- **Rule:** an adapter gets its own `each` only where it was measured to be faster (`EACH` in `tools/generators/generate_iter.py`).
- **Left:** `find`, `any`, `all`, `reduce`, `max` and `min` over adapters still use `next()`; the boxes remain.

### D-2026-12-25-07 — The translation measured against handwritten Rust

S17: "What the translation loses" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md). On 47 number kernels the Rust that RJC makes takes 3 to 7% longer than Rust written by hand, in the mean. No change to the compiler followed.

- **`sortBy` keeps its copy.** It costs part of the 16 to 23% and holds the documented rule that a failed comparison leaves the array as it was. `sortByKey` is the faster form.
- **Method:** both forms in one program on the same memory. With a copy for each form, the place of the copy alone made up to a factor of two.
- **Not covered:** the kernels of the other families have their handwritten Rust in `collections.rs`, `iterators.rs`, `text.rs`, `share.rs`, `io.rs` and `orders.rs`, timed through the JVM.

### D-2026-12-25-06 — The start of a native JAR

S16: "The start of a native JAR" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md).

- **Defect found:** on Windows every run on JNI left its library in the temporary directory, as a loaded library cannot be deleted. This computer had 146,949 such directories, about 16 GiB.
- **Kept library (Windows):** `rjc-kept-<SHA-256>` in the temporary directory holds one copy for each library, used by every run. Its digest is checked on every start; it is written under another name and moved
  into place. A damaged one is replaced, and where that fails the run makes a private copy.
- **Only where safe:** the temporary directory must lie in the user's own `LOCALAPPDATA`; a known name in a directory that others can write would let them prepare the library. Only the first use in a JVM:
  JNI refuses one file in two class loaders, and each needs its own static data. `-Drjc.native.keepLibrary=false` turns it off. Other systems delete the private copy and stay as they were.
- **Private directory:** made without `SecureRandom`. The name can be guessed, but creating it fails if it exists; `rwx------` on POSIX, as before.
- **Linker:** with more than one processor, a daemon thread makes the first downcall handles while the library is extracted. It uses classes of the JDK only.
- **Not done:** loading the x86-64-v3 library first, so that the baseline one is not needed. With kept libraries the second one costs 0 to 5 ms, within the spread. SHA-256 stays, though its provider costs 11 ms.
- **Limit:** each new build of a library leaves one directory more, until the temporary directory is cleaned.

### D-2026-12-25-05 — A native object gives text and arrays to Java; a whole program measured

S15: "A whole program" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md). Writing it showed what such a program needs.

- **New:** a public method of a `NativeObject` returns a `String` or an array of primitives, as static methods do (the value waits in the thread's slot until the binding takes it). Both bindings, Java 8 to 25.
  Native code itself does not call such a method: it calls a private one that returns the `RustString` or `Vec`.
- **Checked:** `Particles` (text with and without arguments, not ASCII, empty array, panic, null) against plain Java on every release; refusals in `NativeJarPackagingTest`.
- **Found, left** (each stops the build, none gives a wrong result):
  - `values.asMutSlice().set(i, values.asSlice().index(i) + x)` needs a local for the new value;
  - `text.pushStr(Fmt.format(...).asStr())` needs a local for the formatted text;
  - Java's `for (x : iterator)` does not go over Rust's iterators; a loop with `next()` does;
  - the constructor of a native object takes primitives only, so settings come by a method.
- **Next:** the time a native JAR takes to start (S16), which decides for short programs.

### D-2026-12-25-04 — Hash maps and sets of integers have primitive keys on the JVM

The classes `HashMapI32`, `HashSetU8` and so on had a `java.util.HashMap` inside: an object for each key and each lookup, and `get` and `insert` looked twice.

- **`KeyTable`** (`runtime/support/hash`): keys of every integer type in one `long[]`, values beside them, linear probing, at most half full. A removal moves later keys back, so there are no marks.
  `IntegerMap` and `IntegerSet` are `java.util.Map` and `Set` over it, so the generated bodies stay; Java picks the overloads with a primitive key by itself.
- **Order:** other than before, the same in each process. Rust promises none.
- **Keys chosen to collide:** `java.util.HashMap` has trees for them. Here a run of more than 128 gives the table a random multiplier; 100,000 such keys are part of the tests.
- **Going through:** starts before a free place and goes backwards, so that a removal moves only keys already seen. An entry stays with its key when the table moves.
- **Also:** `HashMap<K, V>` looks once in `get` and `insert`; it keeps `java.util.HashMap`.
- **Checked:** `IntegerTableTest` against `java.util` with 1,500 random maps; the cases computed by rustc.
- **Measured:** "Maps and sets of integers" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md), with what got slower.
- **Left:** boxed values, an iterator without a boxed key. `BTreeMapI32` and its family: D-2026-12-25-09.

### D-2026-12-25-03 — `Option.none()` stays a new object; formatting makes none

S21 asked for one shared `None`. Tried through the generator and measured ("One shared `None`" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)): `count` 14 to 56% slower on Java 21 and 25, formatting 3 to 5% faster. Not kept.

- **Do not try it again** for all of `Option` without a new measurement of `IteratorKernels`: less allocation is not the aim, and the new `None` of a loop is mostly removed by the JIT.
- **Kept:** `FormattingOptions` has one `None` for each of its three optional fields and copies its fields directly; `Formatter` reads width and precision as numbers. `FormattingOptionsTest` checks the copy.

### D-2026-12-25-02 — Freed small blocks wait for the next allocation, on Windows

S10, S12 and S14 each found the heap of Windows: 25 ns or more for a block that the program uses for 2.

- **`rust/small_blocks.rs`:** blocks up to 512 bytes, in 32 classes of 16 bytes. A thread keeps the ones it freed, at most 8 KiB of each class (256 KiB in all), and gives them back when it ends. No lock, no
  atomic operation. Larger blocks, more than 16 bytes of alignment and large zeroed memory go to the system as before.
- **A crate of its own** (`SmallBlocks`, an rlib beside each library, 0.4 s once per target). Inside the library LLVM inlined it: an allocation nobody needs stayed, and the check of guarantees could not see it by name.
- **Only on Windows and from Rust 1.94.1.** `thread_local` in a global allocator is allowed when std keeps its list of destructors in memory of `System`; that was read in 1.94.1
  (`std/src/sys/thread_local/destructors/list.rs`, `core/src/alloc/global.rs` "Re-entrance"). Older versions, which RJC still accepts, keep the system allocator.
- **Not mimalloc:** a C library or a vendored crate for what 150 lines do here; RJC calls rustc without cargo.
- **Checked:** `small_blocks_test.rs`: random blocks that keep their own bytes, ended by another thread; a thread-local that allocates after the lists are gone; 3,000 threads give their memory back. 8,200 threads of the JVM: the same growth with and without.
- **Cost:** up to 256 KiB for each thread that frees native memory, for each library, until the thread ends.
- **Measured:** "Small blocks" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md).

### D-2026-12-25-01 — Lines go straight from the buffer into the text on the JVM

What S14 showed ("Files and sockets" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)): native code is as fast as Rust and the system call decides most cases. The JVM classes lost time at lines.

- **`readLine`** (`Streams.readLine`): a line that lies in the buffer as a whole is searched and checked in one loop and copied once. Before, each line made a function, a vector and two passes. A line
  over the end of the buffer, a wrong one, and every reader that is not `BufReader` or `Cursor` go the general way: a reader of the program would see a second `fillBuf`.
- **Short texts for native code and `Str.asBytes`:** the text is encoded and the bytes are searched for '?', the only byte that an unpaired surrogate leaves. Only a text with one is looked at char by char.
- **Checked:** `ReadLineTest` compares both ways for 40,000 random inputs, wrong UTF-8 and buffers of 1 to 30 bytes included; `NativeTextTest`; the cases computed by rustc.
- **Measured:** a line by `lines()` 43.5 to 34.7 ns, into one text 30.5 to 23.2 on Java 25.
- **Left:** the memory of each line in native code (D-2026-12-25-02), and the metadata of an open file on the JVM.

### D-2026-12-24-06 — Guards the JIT can remove, and atomic counts of `Arc` on the JVM

What S13 showed ("Cells, counted pointers, locks, atomics" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)): native code is as fast as Rust; the JVM classes were not as fast as Java's.

- **`Mem.drop`:** `Counted.drop` was one method of 523 bytes, which HotSpot never puts into its caller. So every guard and handle was a real object. The test for a
  handle is a small method now and the other kinds of values are in `Counted.Parts`. The JIT sees the end of a guard and makes no object for it.
- **`Arc`:** both counts are one `AtomicLong`, the strong handles in the low 32 bits and the Weaks in the high ones, where each change took a Java lock before. One long, because
  `getMut`, `makeMut` and `Weak::weak_count` need both counts at one moment. `Rc` keeps its plain counts.
- **Limit:** 2^31 - 1 handles of each kind; one more is a Panic. Rust ends the process at its own, larger limit.
- **Corrected:** `Arc.intoInner` tried `tryUnwrap` and then dropped the handle. When two threads ended the last two handles so, both could get None and the value was lost
  (17,787 of 100,000 races). Rust promises that one gets it (alloc/src/sync.rs, `into_inner`). It is one atomic step now: 0 of 100,000.
- **Checked:** `ArcThreadsTest`: counts, the end of the value, upgrades, `intoInner`, `tryUnwrap` and `makeMut` with four threads, and the limit; and the cases computed by rustc.
- **Left:** `Cell`, `RefCell`, `Mutex` and `RwLock` of a number box it on the JVM. Classes for primitive values would not.

### D-2026-12-24-05 — Short ways through the text functions on the JVM

S12 showed the JVM bodies of `Str` at up to 15 times Java's time. A profile named the causes, and each has a short way now (S20):

- **Parsing:** every integer went through `BigInteger`. `ParseIntError.parse` computes in an unsigned `long`; only 128-bit numbers that do not fit in 64 bits use
  `BigInteger` (`parseWide`). A text of digits needs no check for surrogates; one that is refused gets it before the error, so the same texts throw.
- **Searching for a char or white space:** a lambda with an `Integer` for each char became `String.indexOf` or a comparison (`RustText.Searcher`).
- **ASCII:** case mapping changes the bytes in place, `RustString.push` and `pushStr` write into the buffer. Other texts take the full rules as before.
- **`{:.2}`:** a double is a whole number over a power of two; its decimals are computed exactly in a `long` for up to 17 decimals and values from 2^-7 to 2^52, and for zero.
  Other values still use `BigDecimal`. Half to even, as before.
- **Scanning:** `NativeText.allUnits` copies a long text through an array of 512 chars, which the JVM reads with vector code; 2 to 3 times as fast as `charAt`.
- **`StrChars.count`** is a method of its own, as in Rust, with its own native row.
- **Checked:** `TextPathsTest` compares each with the plain rule: integers of all widths in all radixes around their limits, 190,000 floats against `BigDecimal`, searches from
  both ends in random order, every char pushed and popped; and the cases computed by rustc.
- **Left:** `Option.none()` makes an object each time, a third of what `format` allocates. One shared object may keep the JIT from removing others, so it needs the iterator benchmarks first.

### D-2026-12-24-04 — A text is checked with vector code on its way to native code

The first measurement of text (S12, "Text" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)): native code was slower than Java nearly everywhere, and the cause was
not Rust but `NativeText`. It looked at every char for an unpaired surrogate, which no `str` can hold, before the text was encoded.

- **Now:** the text is encoded first. If it has as many bytes as chars, and the bytes read as Latin-1 equal the text, then each char is one byte and
  none is a surrogate. The JVM has vector code for all three steps. Any other text is looked at char by char as before.
- **Why the length alone is not enough:** `getBytes` writes one `?` for an unpaired surrogate.
- **`scalarValues`**, which the JVM bodies of `Str` use, first joins all chars with "or": without the bit 0x8000 there is no surrogate.
- **Measured:** 1.5 to 2.0 ns for each letter to 0.21 to 0.26 on Java 21 and 25, from 1,000 letters on. On Java 8 about as before.
- **Checked:** `NativeTextTest` compares with the plain rule for every char alone and beside others and for 200,000 mixed texts.
- **Names:** the JNI boundary refused native methods named `built`, `abi`, `cpu`, `adopt` or `style`, and since D-2026-12-24-03 one named `time` that takes an
  array would have failed in rustc. Its own functions are named `__rjc_...` now, and every ordinary name works (`LongSlices`).
- **Left:** a text still is encoded and copied; short texts lose by that. The JVM bodies of `Str` are slow (splitting above all).

### D-2026-12-24-03 — The same rule for lending on Java 8 to 21

On the JNI boundary a lent array is pinned (`GetPrimitiveArrayCritical`), which keeps a collection from starting; threads that allocate stand
still until the call returns. Measured on Java 21 and 8, the picture is that of D-2026-12-24-02, and the copy costs more, because each call
makes a new buffer.

- **One rule:** `NativeSlices.Meter` is now `dev.rjc.runtime.support.LendMeter`, which both boundaries use.
- **Times:** JNI copies inside the native call, so the library reads the clock: the second bit of `lend` asks for it, and `n___rjc_time` gives the
  time of the copying and of the call, kept for each thread. Short arrays ask for nothing.
- **Hardened, on both boundaries:** a copy can wait for a collection itself, and one such copy would have excused long loans. A slow copy counts
  by half now, and a loan excused by the copy is at most 20 times `lendMicros` long (2 ms).
- **Checked:** `LongSlices` on Java 8, 11, 17 and 21, and on 21 with both extremes of `lendMicros`; `LendMeterTest`.
- **Limits:** the copy's buffer is still made for each call on JNI. The rule for other threads (D-2026-12-24-02) now holds for long arrays here too.

### D-2026-12-24-02 — Long arrays are lent where the call is expected to be short

D-2026-12-08-05 lends arrays of at most 4,096 elements and copies longer ones, because a garbage collection waits for a call that was lent
an array. The number of elements stood for the time. Measured now ("Lending long arrays" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)): the copy
doubled the time of short methods or worse, and holds up a collection itself; for slow methods the limit is right.

- **Rule** (foreign-function boundary, Java 22 and later): the binding of each method with slices has a meter (`LendMeter`) with the time for each
  element of its last calls. An array above 4,096 elements is lent if the call is expected to take at most 100 µs, or no longer than
  the last copy took. Else it is copied.
- **Careful side:** the first long call always copies. A slow call counts at once, a fast one by half. No loan is longer than twice the
  longest measured call, as a method can be worse than linear.
- **Not bounded:** a method whose time depends on the data can be fast many times and then slow once; that one call holds up a collection.
- **Cost:** two or four readings of the clock for a call with long arrays; none for short arrays.
- **Found on the way:** a field for each meter grew the class initializer of `RustIntegers` past Java's 64 KB ("code too large"). The meters
  are one array now. The two handles of each method still are fields, so a class with many more methods would meet that limit.
- **Settings:** `-Drjc.native.lendMicros=N` changes the 100 µs, `0` copies every long array. A program that sets
  `-Drjc.native.borrowLimitElements=N` gets that limit alone, as before; `0` still copies every array.
- **Same results** lent or copied, also what is written before a fault (example `slices/LongSlices`, also run with both extremes of
  `lendMicros`; `LendMeterTest`). The unchecked condition of D-2026-12-08-05 now reaches long arrays: no other Java thread may write an
  array while native code has it. Before, a long array was copied and such a race gave old or mixed values.
- **Java 21 and older (JNI):** done in D-2026-12-24-03.

### D-2026-12-24-01 — `max`, `min` and `count` of native chains as vector code

The first measurement of iterator chains (S11, "Iterator chains" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)) showed two that were 5 to 17
times as slow as handwritten Rust. The optimization report named both loops as not vectorized.

- **`max`, `min`:** a slice iterator gives `&i32`, and the wrapper kept the reference to the best one so far. LLVM has no vector code for
  that. Rust programmers write `.copied().max()`; the wrappers now do the same.
  - `IterI32` and the other slice iterators: `it.by_ref().copied().max()`.
  - Every other iterator: `RjcItem::greatest` and `least`. The default is Rust's `max`; for references to numbers the values are compared.
    They are compared as Rust's type, so `u32` keeps its order. Equal numbers cannot be told apart, so which one is kept is not visible.
- **`count` after `filter` and `filterMap`:** Rust counts with an addition that inherits overflow checks, which RJC turns on. The check is a
  second way out of the loop. The wrapper is now a `fold` with `wrapping_add` over an `i64`; it could only wrap after 2^63 items.
  - Other iterators keep Rust's `count`, because some have a faster one of their own (`chars`, ranges, slices).
  - The row is named `count<Filter>`: the compiler looks for a row of the receiver's class first when the function is an interface's.
- **Checked:** `OrderForms` has a new method with `u32` values above and below `i32::MAX`; same output on plain Java, FFM and JNI on Java 8.
  `everyNativeRustFunctionCompiles` type-checks the table.
- **Measured:** at 10,000 numbers `max` 0.45 to 0.086 ns and `count` 0.34 to 0.128 ns; without the copy of the array 0.031 and 0.071,
  handwritten Rust 0.027 and 0.07 to 0.11.
- **Limits:** a `count` after another adapter over a filter (`filter(..).map(..).count()`) has the checked addition. `takeWhile` and
  the like leave the loop early and are not vector code in Rust either. On the JVM chains stay slow.

### D-2026-12-22-17 — Casts of floats to integers through `to_int_unchecked`

D-2026-12-22-16 found Java's cast of a float to an integer scalar inside vectorized loops on x86 (LLVM's `fptosi.sat`). Only one
Rust form tried was vector code, and it is `unsafe`; the owner agreed to it (2026-12-22).

- **Lowering:**
  - `RustRegionSource.floatToInteger` is the one definition:
    `if a.is_nan() { 0 } else if a >= 2^(n-1) { MAX } else { unsafe { a.max(-2^(n-1)).to_int_unchecked() } }`, for `i32` and
    `i64` from `f32` and `f64`.
  - `cast` uses it for every float-to-integer cast. `byte`, `short` and `char` go through `int` first (JLS 5.1.3).
  - `JavaLibrary`'s `Math.round` rows use it through `$INT{...}` and `$LONG{...}`, so every entry point has the same rule.
- **Proof** (in the comment):
  - `to_int_unchecked` needs a value that is not NaN, not infinite, and whose whole part fits.
  - The branches remove NaN and every value from 2^(n-1) up. `max` raises the rest to at least -2^(n-1), which both float
    types hold exactly.
  - So the value lies in [-2^(n-1), 2^(n-1)), and its whole part fits.
- **Checked:**
  - Before the change, a Rust program compared the four forms with `as` on 200,024 `f32` and 400,037 `f64` values (edges and
    random bits): none differed.
  - Example `values/FloatCasts` compares every cast and `Math.round` with the JVM: about 50 edges and 20,000 random values, one
    at a time and in a loop over shared arrays. `JavaLibraryTest` passes with the new rows.
- **Measured** ("Casts of floats to integers in vector code" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)):
  - In a vectorized loop (the 16-bit spark rounding by a cast), 4.3 to 4.6 times as fast.
  - In scalar code (`DrawKernels.draw`), unchanged.
  - Same results and checksums.
- **Safety record:** NATIVE-SAFETY names this as the generated code's second `unsafe` operation, besides the raw slice.
  `NativeSemanticCoverageTest` now expects this form and that every `unsafe` in its output is this cast's (it expected none).

### D-2026-12-22-16 — Sparks in 16 bits: faster beyond the cache only; casts of floats to ints are scalar

The move at 1,000,000 sparks is memory-bound (D-2026-12-22-14). Fewer bytes per spark were the next way.

- **Measured** ("Sparks in 16 bits" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)): `SmallSpark` holds the five numbers as
  `short` in units of 1/1024 (14 bytes against 24). Its move is 1.4 times as fast at 1,000,000 sparks and 1.3 to 2.5 times as slow
  up to 500,000, where the conversions cost more than the bytes saved. Its results stay within 0.4 percent of the floats.
- **Not adopted:** the demo keeps floats. As with the fused pass (D-2026-12-22-14), it pays only when the store exceeds the L3
  cache. `SmallSpark` stays as the measurement and as a pattern for a program whose sparks are that many.
- **Finding:**
  - The first `SmallSpark` rounded with `Math.round` and with `(int) (v + 0.5f)`; its move took 25 and 15 times as long as floats.
  - Java's narrowing of a float to an `int` saturates (NaN to 0, out of range to the limit). The generated Rust is `as i32`, which
    is LLVM's `fptosi.sat`. LLVM vectorizes the loop, but the x86 back end turns each vector `fptosi.sat` into one scalar
    conversion per lane (85 `cvttss2si` in the move).
  - Every kernel that casts floats to ints in a loop pays this, for instance pixel coordinates in `Sparks.draw`.
- **Forms tried** in Rust, x86-64-v3 (raw file):
  - **Scalar code:** `as i32`; a clamp and then `as i32`; `as i64` and then a clamp; through `f64`; `trunc` and selects.
  - **Vector code:** only a clamp to the range of `i32`, NaN to 0, and `to_int_unchecked`. Its result equals Java's, since the
    clamped value is always in range, but the call is `unsafe`. AGENTS.md allows `unsafe` only where Rust offers no safe form and a
    proof is practical. Both hold, but this is the first `unsafe` in the lowering of an arithmetic operation, so it waits for the
    owner.
- **In the source meanwhile:** `SmallSpark` rounds with `Float.floatToRawIntBits(v * 1024 + 1.5 * 2^23) - 0x4B400000`, exact for
  values below 2^22. It needs no conversion and is vector code.

### D-2026-12-22-15 — `SharedStore.replaceRows`: a new element in the row of an old one

D-2026-12-22-14 found `destroyRows` memory-bound: it moves an element from the end into each gap, six columns each, and the
spawns then write the new ones at the end. A world where as many come as go needs neither move.

- **API:** `replaceRows(SharedArray<Integer> rows, int count, IntFunction<? extends T> made)`.
  - Rows ascend, as for `destroyRows`.
  - For each row: the element ends (its id finds nothing), and `made.apply(row)` becomes the element of that row, with a new id
    (`idAt(row)`).
  - Equal to `destroy` and `spawn` in what ids find; only the rows differ: the new element is not at the end.
- **All or nothing:**
  - Rows are checked, then `made` runs for every row, then the store changes.
  - A wrong row, an exception from `made`, a null, or a `made` that spawned or destroyed (the shape counter moved) throws, and
    nothing is replaced.
  - A slot whose generations are used up retires as in `end`, and the last free slot takes the row. If too few are free, the
    store grows first, as for a spawn, or throws `IllegalStateException` if it may not.
- **Shape:** counts as a change for `Selection` and `Groups`; chunk versions change per row.
- **Measured** ("Replacing in place" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)): removing and adding 1.15 to 1.25 times as fast
  at 10,000 to 1,000,000 sparks (median 427 → 360 µs at 1,000,000). The rest is writing the six columns at each row.
- **The demo** (`Fountain.step`) uses it, and its plain-Java check (`SparksApp.Plain`) replaces in place too, so both still agree.
- **Tests:** `SharedStoreTest.replacingRowsIsDestroyingAndSpawningInPlace` (against the ids and elements before, generations used
  up, growth and a full store), `aFailedReplacementChangesNothing`, and `replaceRows` among the changes of `keysFindWhatIdsFind`.

### D-2026-12-22-14 — The fountain at 1,000,000 sparks: one slot table, no fused pass

After D-2026-12-22-13, removing (`destroyRows`, about 300 µs) and moving (600 to 700 µs) were the long parts of a step at
1,000,000 sparks. Measured ("The fountain at 1,000,000 sparks" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)):

- **`destroyRows`:**
  - By parts, the column move is half, then ending slots, exchanging them, finding the sources.
  - Every part is random access into arrays of 1,000,000. The move writes six columns at each gap, about 6 ns a line: the
    memory's pace.
- **Changed:**
  - `SharedStore` keeps each slot's generation and row in one `long[] slotInfo`, not two `int[]`.
  - Ending a slot, adding, `find` and `idOf` each read one line instead of two.
  - `destroyRows` reads its rows with `copyInts`, not a boxed `get` each.
  - Adding is 1.3 to 1.5 times as fast (median 158 → 106 µs for 5,600 sparks at 1,000,000). Removing is unchanged within the
    noise, since the move dominates.
- **Not changed:**
  - **The move** reads and writes 40 MB a step, about 60 GB/s: memory-bound. LLVM already leaves out the column it does not change.
  - **A pass that moves and searches each block:** 15 to 25 percent faster at 1,000,000 sparks, slower up to 500,000. Blocks of
    64 are up to 75 percent slower; blocks of 4,096, 5 to 15 percent. The point where it pays is the processor's L3 size, so
    the demo keeps two scans. `FuseKernels` stays as the measurement.
  - **The search's mask:** 32-bit masks, and a count before each mask, were slower.
- **Tests:** the store's tests (`SharedStoreTest`, `SelectionTest`, `GroupsTest`, `ChunkResultsTest`, ids) pass unchanged.

### D-2026-12-22-13 — The burnt-out spark search by masks of 64

Since the fountain was measured (D-2026-12-20-05), the search for the sparks that went out was the longest part of a step up to
100,000 sparks. The optimization report says why: the loop writes a list, and a loop with such a write is not vectorized
("value that could not be identified as reduction is used outside the loop").

- **Measured** ([`SearchApp`](../benchmarks/current/demo/nativejar/sparks/SearchApp.java), forms interleaved in one process, each
  checked to write the same rows; "The search for burnt-out sparks" in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md)):
  - **Mask of 64:** a `long` per block, one bit per spark that went out, built in a loop without writes; LLVM vectorizes it. Then
    the set bits are visited with `Long.numberOfTrailingZeros`. 1.8 times as fast: 27.0 against 48.6 µs at 100,000 sparks.
  - **Without a branch** (write the row every time, count by the test): slower, 55 µs.
  - **Count per block, then search only blocks with one:** vectorized, but reads every spark twice. Equal per 64, slower per 16
    and per 256.
- **Chosen:** `Sparks.out` uses the mask. In `Phase` the search went from 46.6 to 25.6 µs at 100,000 sparks; the other parts
  did not change. The whole step varies too much between runs to show it. The demo's output is unchanged.
- **Not done:** the compiler does not rewrite a search loop into this form by itself. That would be a pattern ("filter into a
  list") to recognize; it waits for a second kernel that needs it (step 8's rule). The form is ordinary Java and works on the JVM.

### D-2026-12-22-12 — Step 8: the report over every example; nothing more without a finding

Step 8 of the [information-driven plan](INFORMATION-DRIVEN-PLAN.md): the rest of parts 2 and 3 only with a finding.

- **Fixed:**
  - `rjc_dev.py remarks` over all 74 examples first ended with an `InvalidPathException`.
  - rustc also prints `remark: remark: a.rs:0:0: b.rs:1648:0: message`, with the prefix twice and a chain of places before the
    message.
  - The greedy pattern took the prefix into the path. `OptimizationRemarks` now strips the prefixes and reads the chain.
  - A place in the generated source wins (it maps to Java); else the last place with a line.
  - The path is matched up to the first `:line:column: `, so `C:` stays in it, and file names are cut from text, not `Path.of`.
  - `OptimizationRemarksTest.doubledPrefixesAndChainsOfPlaces`.
- **The report over every example** ([counts](../benchmarks/results/2026-12-22/remarks-all-examples.txt)):
  - 570 remarks at Java places (19 vectorized, 535 not) and 1,344 in inlined library code.
  - Most examples cover APIs, not speed. Their loops call into collections, allocate, or end on data.
  - In the kernel examples (Sparks, Particles, Simulation, Motions, SharedBodies, ColumnBodies, MadeArrays, SharedNumbers,
    Chasers, RecordResults), the misses fall into five groups:
    - **Floating-point sums:** Java's order of operations may not change.
    - **Real dependences:** histograms, an element that changes from one pass to the next.
    - **Writes through a computed index:** pixels, scatter.
    - **Lists written as found:** the burnt-out search; known, D-2026-12-20.
    - **Records in rows:** read and written whole ("unsafe dependent memory operations"); the columns layout is for that
      (D-2026-12-20-01, measured in "Methods of columnar classes").
  - None is a form the compiler emits badly where another form would be equally correct.
- **Against the items left:**
  - Steps 1 to 7 and this report give no finding for any of them, so none is started:
    - constant or dictionary columns (no memory finding);
    - mimalloc (no allocation-bound kernel measured);
    - loop fusion across methods, Perceus-style reuse, `@Shape`;
    - a solver in the style of Alive2; egg, Souper, TVM, BOLT.
  - `@Uniform` is confirmed as left: step 7 measured LLVM vectorizing the branch on a kind in one kernel.
  - RealtimeSanitizer still needs nightly Rust.
- **Rule from now on:** step 8 stays open. A new kernel gets `rjc_dev.py remarks`; a remark that points at RJC's emitted form,
  or a measurement, starts the matching item.

### D-2026-12-22-11 — `Groups`: rows by key, measured slower than branching

Step 7 of the [information-driven plan](INFORMATION-DRIVEN-PLAN.md), part 3 section 4 (ISPC's uniform values and coherent
batches). Use: [NATIVE-JAR-DISTRIBUTION](NATIVE-JAR-DISTRIBUTION.md).

- **What:**
  - `Groups.byKey(selection, keys, keyCount)` (`dev.rjc.runtime.bridge`) reads the keys once, one per living row, written by a
    native method into a `SharedArray<Integer>`.
  - It checks that each is below `keyCount`, and sorts the selected rows by key with a stable counting sort on the JVM.
  - It gives two new shared arrays as views: rows group after group, and `keyCount + 1` starts.
- **Rules:**
  - Rows ascend within a group, so results written by row are in the store's order whatever the grouping; nothing has to be
    restored.
  - Stale with the selection's shape: every use after an element is added or removed is refused.
  - `close` frees the arrays.
  - Native methods take the views as any `SharedView<Integer>`; the compiler is unchanged.
- **Bulk access:** `SharedArray.putInts` writes the grouped rows in one copy, `copyInts` reads the keys (the same mechanism as
  `Selection`'s check).
- **Not done:** the `@Uniform`/`@BatchKernel` annotations of the plan's illustration; the grouping on native code; reuse of the
  arrays from frame to frame without new ones.
- **Measured, a negative result** ([BENCHMARK-RESULTS](BENCHMARK-RESULTS.md#groups-by-key-2026-12-22)):
  - The mote fixture with light and heavy work that differs by kind, random kinds and runs, 10,000 to 1,000,000 motes.
  - A branch per element in row order was faster every time: 2.3 to 5.5 times with light work, 1.2 to 1.3 times with heavy.
  - The optimization report shows the mixed loop vectorized after the branches became selects, and the grouped loop not
    vectorized, because it reads rows through an index with a bounds check.
  - The grouping costs 1.6 to 4 ns a row.
  - So no speed is claimed and nothing groups by itself. `Groups` is kept for work that needs something once per key, which
    was not measured.
- **Tests:**
  - `GroupsTest`: groups and their order from a range, rows and bits; refused keys, sizes and stale groups.
  - The `MoteGroups` example on every JVM: the same positions bit for bit, mixed and grouped.

### D-2026-12-22-10 — Profile-guided builds: kept, opt-in

Step 6 of the [information-driven plan](INFORMATION-DRIVEN-PLAN.md): one experiment, kept only if faster. Use:
[NATIVE-JAR-DISTRIBUTION](NATIVE-JAR-DISTRIBUTION.md).

- **Mechanism:** rustc's own `-C profile-generate=<folder>` and `-C profile-use=<file>`, on stable. Profiles are merged by
  `llvm-profdata` of the same toolchain (`rustup component add llvm-tools`); RJC does not merge them itself.
- **Packager:** `--profile-generate` and `--profile-use`, not both. Gradle `-PrjcProfileGenerate`, `-PrjcProfileUse`; a missing
  profile is refused before rustc runs.
- **Only the libraries:** the flags are added when a library is linked, not to the code that guarantees examine. So an
  instrumented library's counters, which write files, are not judged as the program's IO; the training JAR is for training
  only, and that is the rule, not a check. An optimized-stage guarantee examines the optimized code with the same profile, so
  what is checked is what ships. The optimization report (`--remarks`) is of the build without a profile.
- **Cache:** the library cache key has the profile's SHA-256, not its path, so a new profile in the same file builds anew. An
  instrumented build is keyed by the folder it writes to, which is compiled into it.
- **Semantics:** a profile changes layout, inlining and unrolling, not what the code does. The demo's check output is the same
  with and without, and the test runs both.
- **Measured** ([BENCHMARK-RESULTS](BENCHMARK-RESULTS.md#profile-guided-build-2026-12-22)): spark demo, 4 to 11 percent faster at
  the median, faster in 37 of 40 paired processes; an earlier run with libraries built by hand, 5 to 9 percent (output not saved). Kept as an
  option, not the default: it needs a training run that represents the program, and the default build has none.
- **Tests:** `ProfileGuidedBuildTest`: a training JAR writes a profile; merged (when `llvm-profdata` is installed), the guided JAR
  gives the same output, with an optimized-stage `NO_IO`/`NO_ALLOCATION` guarantee; both options together and a missing profile
  are refused; a profile's key follows its contents.

### D-2026-12-22-09 — `Selection`: rows of a store for one shape

Step 5 of the [information-driven plan](INFORMATION-DRIVEN-PLAN.md), part 3 section 2 (DuckDB's selection vectors). Use:
[NATIVE-JAR-DISTRIBUTION](NATIVE-JAR-DISTRIBUTION.md).

- **A runtime class, no new crossing type:**
  - `Selection` (`dev.rjc.runtime.bridge`) holds a range, a row list or a bitset.
  - A row list is a `SharedArray<Integer>`, which native code already writes for `destroyRows`. A bitset is a `SharedArray<Long>`.
  - A native method takes `SharedView<Integer>` and a count, or a `SharedView<Long>`, as any view.
  - The compiler is unchanged.
- **Checked once, when made:**
  - Rows must be in range and ascending, so there are no repeats and the order is the store's. No bit may be set after the last row.
  - The check reads 1,024 elements at a time with a bulk buffer copy (`SharedArray.copyInts`/`copyLongs`), not one boxed read each.
  - The given array is read through a view until `close`. Nothing can write it meanwhile, and its thread holds it again afterwards.
  - Arrays the selection made itself are freed.
- **Good for one shape:**
  - The store counts additions and removals (`spawn`, `destroy`, `destroyRows` of at least one row). A selection keeps the count it was made at.
  - Every use after that is refused with an `IllegalStateException`, as is any use once the store is closed.
  - Changing elements (`set`, `update`, `pair`, scans) keeps it good. It lists rows; it does not ask again.
  - It can be made and used while the store is viewed or lent to a scan, because no element comes or goes then.
- **Not covered:**
  - A `SharedView` obtained from `rows()` and kept past a removal is not closed by the store. Native code still checks every
    index, so it reads wrong elements at worst, never memory that is not the store's.
  - Selections are not handed to other threads.
  - Not built: refining a selection by a second filter, and the plan's compact scratch batch (a gathered copy).
- **Measured** ([BENCHMARK-RESULTS](BENCHMARK-RESULTS.md#selections-2026-12-22)):
  - With 4 passes over 1 to 50 percent of 100,000 sparks, 2 to 4 times faster than testing every spark.
  - With one pass, no gain, because finding the rows is itself a scan. With everything selected it is slower, and a range is as fast as the scan.
  - The first check, at 3.5 ns a row, took half the frame at 100,000 rows. Bulk reads brought it to 0.4 ns.
- **Tests:**
  - `SelectionTest`: the three kinds give the same rows and ids; rows and bits are refused when wrong; staleness after each
    structural change but not after a change of values; use while viewed.
  - The `SparkSelections` example on every JVM: same ids and the same picture from scan, rows and bits; a stale use refused.

### D-2026-12-22-08 — Chunk results: versions per chunk, reuse only of proven-pure work

Step 4 of the [information-driven plan](INFORMATION-DRIVEN-PLAN.md), with the delayed-reader test of
[part 2, section 8](SHARED-STORAGE-PLAN.md). Use: [NATIVE-JAR-DISTRIBUTION](NATIVE-JAR-DISTRIBUTION.md).

- **Versions:** opt-in, `SharedStore.trackChunks(rowsPerChunk)`, a power of two, the same if asked again. One `long` per chunk.
  Every path that writes rows stores the store's epoch in the chunk of the row: `set` (and `update`), `pair`, `spawn`, `destroy`
  (the row and the last row moved into it), `destroyRows` (from the first row moved), `grow` (new chunks) and a scan (everything,
  also in parallel). Reading the versions moves the epoch on, so a chunk written afterwards has a version not seen before; a write
  costs one store, no count. A view writes nothing.
- **Reuse only of proven work:** `ChunkResults.columns`/`rows` take a `ChunkWork`, a serializable functional interface. A method
  reference names its static method in its `SerializedLambda`; the result is reused only if the class's loader has
  `META-INF/rjc/pure/<class>` with the method's name and descriptor. The packager writes that file only for methods with
  `@Guarantee(profile = PURE)` that every library proved (`GuaranteeCheck.pureMethods`); the emitter refuses a `PURE` method that
  is not static, has an argument native code could write (`SliceMut*`, `SharedArray`, objects) or a result that is not primitive.
  Anything else computes every chunk at every refresh: on the JVM no proof exists, and the results are the same.
- **Not covered:** a JAR could carry a hand-made list; it is code of the same application, as its classes are, and the list is
  only a performance statement. A `PURE` method's result depends only on the rows it reads, the bounds and its arguments, so a
  result is never reused for different bounds: a chunk with another number of rows has a new version, because growing or shrinking
  the living rows writes it.
- **Results from other threads:** `compute(view)` reads through a view on any thread and gives a `Pending`; `commit` on the owner
  thread takes it only for the same store (a number no other store of the JVM has), still open, with the versions unchanged.
  Tasks may hand a `Pending` to other threads (`Values` checks its results). Nothing waits.
- **The acceptance test of part 2:** a reader parked on world 1; the next state published in the other slot; an optional third
  refused with only the reserve left; world 1 can be neither written nor closed while read; a world loaded again with the same
  elements has the same versions; the late results go into neither world (`ChunkResultsTest`).
- **Measured** ([BENCHMARK-RESULTS](BENCHMARK-RESULTS.md#chunk-results-2026-12-22)): one changed chunk of 98, 2 µs against 65 µs;
  all changed, a few percent slower; a refresh with nothing changed, 1.3 µs. `set` is 4 to 5 ns slower with versions in quiet runs,
  within the noise of plain `set`; a counter and an epoch measured the same, the simpler epoch is kept.
- **Tests:** `ChunkResultsTest` (each write path, reuse of changed chunks only, unproven work, a refused late commit, the
  acceptance test), `GuaranteeTest` (the listed descriptor; writable argument and unproven effect refused), the `ChunkSums` example
  on every JVM (equal output; natively 23 chunks computed in 5 refreshes, on the JVM 50).

### D-2026-12-22-07 — `@SameLength`: one comparison where the method starts

Step 3 of the [information-driven plan](INFORMATION-DRIVEN-PLAN.md). `@SameLength({"a", "b"})` on a static native method
names slice parameters (`SliceI32`, `SliceMutF64`, ...) of one length ([NATIVE-JAR-DISTRIBUTION](NATIVE-JAR-DISTRIBUTION.md)).

- **Where it is checked:** in the Rust function itself, as its first statements (`RustKernelEmitter.sameLengths`, put in by
  `withPrologue` as `@Columnar`'s lengths are): `if b.len() != a.len() { __rjc_same_length(...) }`. Every caller passes it, the JVM
  on both boundaries and other native methods, so it is one definition and nothing is assumed: no `unsafe`, no
  `unreachable_unchecked`. The comparison is the fact LLVM uses to remove the other slices' bounds checks.
- **Outcome of a broken contract:** `__rjc_same_length` (prelude.rs, cold) panics, as Rust's `assert_eq!` does, and the guard of
  the export turns it into `dev.rjc.rust.Panic` (its message is the fixed one of every panic). On the JVM the annotation does
  nothing: plain Java has no such check, and the example's unequal case gives a number there and fails natively. A check in the
  Java bindings with an `IllegalArgumentException` was not chosen: it would be a second definition, in two generators, and native
  callers would pass around it.
- **The same array twice:** two read-only slices may overlap and do (tested); a writable one is still refused by the existing
  overlap rule before native code runs.
- **Refused at build time:** fewer than two names, a name twice, a name that is not a slice parameter (also a `String`, which
  crosses as bytes), a method of a native object, and a method that only returns an expression (compiled without statements).
- **Measured, a negative result:** no faster on a dot product and an element-wise add of up to 4,000 `int`s, although the IR has no
  bounds check left: LLVM already versions the checked loops on the lengths and vectorizes them. An `int` counter keeps the check
  on the first slice (it could wrap). Recorded in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md#samelength-2026-12-22); the report of
  step 1 showed which loops were vectorized. Kept, because it costs one comparison and states the contract, but no speed is claimed.
- **Tests:** `SameLengthTest` (the comparison written, five refusals), `helpers_test.rs` (the panic), the `RustSlices` example on
  every JVM (equal lengths, the same array twice, unequal lengths refused natively on both boundaries and not on the JVM).

### D-2026-12-22-06 — Guarantees on optimized code, a second stage

Step 2 of the [information-driven plan](INFORMATION-DRIVEN-PLAN.md). `@Guarantee(stage = Guarantee.Stage.OPTIMIZED)` proves the
properties on the LLVM IR as optimized for the library (`--emit=llvm-ir` with the library's arguments, without
`-C no-prepopulate-passes`); `SOURCE`, the code before optimization, stays the default ([GUARANTEES](GUARANTEES.md)).

- **Sound for the shipped code:** a proof on optimized IR holds for the library only if the library is that IR. With such a
  requirement the library is built from the checked source (`GuaranteeCheck.source`) with `-C codegen-units=1`, so rustc runs the
  same pipeline on the same module; each method with the stage is `#[inline(never)]` (an `#[inline]` on it is dropped), so the
  exported function calls the examined body and does not get a copy optimized again with the crossing. Other methods inline as
  before. rustc does not run LTO across crates for a `cdylib` by default, and machine code generation adds no allocation.
- **Stage per property:** `Requirement.optimized` holds the properties every annotation requiring them asks on optimized code, so an
  outer `SOURCE` is not relaxed by an inner `OPTIMIZED`. `NO_EXCEPTIONS` keeps the faults the emitter writes (a fallible operation
  returns its fault as a value, not as a call that optimization would show); `NO_UNBOUNDED_LOOPS` keeps its loop analysis. The
  report (format 2) gives `"stage"` per property. A method LLVM merged or removed has no body to examine: not proven.
- **The boundary apart:** `"boundary"` lists what the exported function reaches besides the method's own function, before
  optimization (`CompiledEffects.reach(name, stops)`): the panic guard frees its payload. No property covers it, as before.
- **Measured (rustc 1.94.1):** `VecI32.withCapacity(4)` with two pushes is removed; a push onto an empty vector (the growth is a
  call), `resize(x, ...)`, `new int[x & 7]` and a helper that allocates stay; reading an element back keeps it. A negative result:
  the same method in the `Guarantees` example is removed in an FFM-only JAR and kept in one for both boundaries, where LLVM infers
  `cold` for it and optimizes it for size. The outcome depends on the whole module, which is why each library is checked and why the
  example only warns. No case was found yet where the stage lets real code (beyond these examples) pass: not claimed.
- **Cost:** only builds with the stage pay one more rustc run per library and build in one unit; the gate's other builds are
  unchanged. Tests: `GuaranteeTest` (removed allocation proven only on optimized code; three that stay; a helper named on the path;
  outer source stage not relaxed; the boundary listed), and the `Guarantees` example on every JVM.

### D-2026-12-22-05 — The optimization report: LLVM's loop vectorizer by Java loop

Step 1 of the [information-driven plan](INFORMATION-DRIVEN-PLAN.md). `python tools/rjc_dev.py remarks Sparks Simulation` (Gradle
`:compiler:rjcRemarks -PrjcExamples=...`), or `--remarks=<file>` / `-PrjcRemarks=<file>` when packaging, prints what LLVM's loop
vectorizer did with each loop, by Java file and line:

```text
done    Simulation.java:25 (loop): vectorized loop (vectorization width: 4, interleaved count: 1) (Rust line 365)
missed  Sparks.java:42 (loop): loop not vectorized: unsafe dependent memory operations in loop ... (Rust line 488)
missed  Sparks.java:52 (loop): loop not vectorized: Cannot vectorize early exit loop (Rust line 543)
```

- **How:** one more rustc run of the first target's baseline library (not packaged), with line tables and LLVM's
  `-pass-remarks`, `-pass-remarks-missed` and `-pass-remarks-analysis` for `loop-vectorize` through `-C llvm-args`
  (`OptimizationRemarks.arguments`). Measured on rustc 1.94.1: `-C remark=...` alone prints only the code generator's notes, not the
  loop vectorizer's; LLVM's YAML output (`-pass-remarks-output`) is refused by stable rustc and `-Z remark-dir` is nightly, so the text
  remarks are parsed. Not run unless asked: the gate pays nothing.
- **Mapping:** each `ScalarFlow.Loop` now carries the Java line it starts at (`JavaScalarControlFlow.lines`, given on every lowering
  path), rendered as a `// rjc-loop N` comment before the loop; a remark's generated line maps to the innermost such loop (by its
  indent) and to the method's `// rjc-origin`. The generated Rust gains only these comments.
- **Limit:** a remark is placed at the instruction LLVM chose, often inside Rust library code that was inlined (the bounds check of
  `SliceI32.index` in `core/src/slice/index.rs`, a `BinaryHeap` loop). Stable rustc prints only that innermost place, not the chain of
  inlining, so such remarks are listed apart, "in Rust library code that was inlined (the Java place is not known)". A sum over a
  slice that LLVM vectorized is reported that way (`OptimizationRemarksTest`). A remark says what one pass did, not what the final
  machine code is.
- **First findings:** in the spark demo 1 of 6 loops is vectorized; four are refused as "early exit" loops, because a Java exception
  can leave them (a checked index or `set` whose `?` returns the fault), and the count by height is a histogram ("unsafe dependent
  memory operations"), which no vectorizer can do as written. In `Simulation` 2 of 3 loops are vectorized. Early exits from Java's
  checks are the common reason: step 3 of the plan (`@SameLength` and checks proven before the loop) is where to act. Not measured
  yet whether vectorizing those loops would pay.
- **Tests:** `OptimizationRemarksTest#remarksAreMappedToTheInnermostJavaLoop` (mapping, nesting by indent, library remarks, the bare
  "loop not vectorized" left out where a reason is given) and `#aPackagedBuildReportsItsLoops` (a real build: the histogram at its
  Java loop, the vectorized sum under library code).

### D-2026-12-22-04 — The owner's optimization addendum joins the plan

The owner's addendum (selections, aligned components, uniform values, constant columns, auto-tuning, and other projects' mechanisms)
is part 3 of [INFORMATION-DRIVEN-PLAN](INFORMATION-DRIVEN-PLAN.md). Already there: aligned rows (`SharedStore`), selections written
by hand (the spark demo), defaults chosen by measurement. Added steps after the optimization report: a general `Selection` over a
store, one profile-guided build experiment, grouping by key. The spark demo is the first fixture. The rest waits for a finding.

### D-2026-12-22-03 — The fixed Rust of the compiler in .rs files

Rust that does not depend on the Java being compiled now lives in `.rs` files in the compiler's resources
(`compiler/src/main/resources/dev/rjc/compiler/nativebridge/rust`), read by `RustSources.text`; Rust that depends on the input is still
written by the compiler. Ten files: `prelude.rs` (JavaFault, checks of arrays and ids, guard, raise, reservations), `result.rs`
(RjcResult and the encoding of faults), `text.rs` (String and array results, `rjc_text_take`), `view.rs`, `arrays.rs`,
`clear_upper.rs`, `format_count.rs`, and the fixed JNI parts `jni_env.rs`, `jni_result.rs`, `jni_pin.rs`. Each starts with `//!` lines
that say what it is and when it is appended; the loader leaves them out.

- **One definition of the statuses.** The Rust used to receive the status numbers by `String.formatted`; it now names them
  (`RJC_STATUS_OK`, ...), and `RustSources.statuses` writes the constants from the `STATUS_` fields of `NativeSignature`.
- **The same output.** The generated Rust of all 71 native examples was written out before and after the move: equal byte for byte
  except the status constants (a check that put the numbers back found 0 differences), then equal up to layout after rustfmt (trailing
  commas, braces of match arms).
- **One prelude for the generator.** `tools/generate_families.py` checked its wrappers against a shortened copy of the prelude
  (`WRAPPER_PRELUDE`), which had to be changed by hand with each new fault (twice in D-2026-12-21-22 and D-2026-12-22-02). It now reads
  `prelude.rs`; the wrappers compile against it with `-D warnings`.
- **Checks:** `RustSourcesTest`: rustfmt `--check` over the files (`rustfmt.toml` beside them: 140 columns, small heuristics at max);
  the helpers as the compiler writes them plus `helpers_test.rs` under `rustc --test` (11 Rust tests: index and length checks, new
  arrays, ids, `__rjc_guard` with a panic, a raised fault and a refused allocation, every fault's status and value, the text and array
  hand-over and its length limit, views, arrays of references, format counts); every `RJC_STATUS_` name used is defined.
- **Clippy** over all ten files, the JNI parts included, with `-D warnings` (`RustSourcesTest#clippyFindsNothing`; skipped where the
  toolchain has no clippy). It found two safety contracts written as plain comments instead of `# Safety` docs (`rjc_text_take`,
  the unsafe trait `RjcCarrier`): now docs.
- **An unsound helper made sound.** `__rjc_array_put<T: Copy>` copied the bytes of any `Copy` type; for a type with padding that reads
  uninitialized bytes. The compiler only passed primitive arrays (`RustRegionSource.arrayResult`), so no program was affected, but the
  helper relied on its caller. It now takes `T: RjcPrimitive`, an unsafe marker trait implemented for the nine primitive carriers only.
- **Found on the way:** the doc of `__rjc_raise` said a fault unwinds to `__rjc_catch`, which stopped catching when catching was moved
  to `__rjc_guard`; the JNI style comment counted bits from 1. Both corrected.
- **Left:** the JNI parts are only compiled by the examples and linted, not unit-tested (they need a JVM).
  Small fixed lines inside input-dependent code (an export's `#[no_mangle]` and safety comment, `n_built`, `rjc_cpu_level`) stay in Java.

### D-2026-12-22-02 — substring in native code

`String.substring(begin)` and `substring(begin, end)` run in native code: a view of the receiver (`&str`, no copy), with indexes in
UTF-16 units, and a bad range throws what this JVM's own `substring` throws.

- **The message has three forms** (measured on Java 8u432, 11.0.33, 17.0.13, 21.0.4, 25.0.3; the same for Latin-1 and other text):
  one number on Java 8 ("String index out of range: -1": the begin when negative, else the end when past the length, else
  end - begin), "begin 3, end 2, length 4" on 11 and 17, "Range [3, 2) out of bounds for length 4" on 21 and 25. On Java 11 the one
  argument form still gives the single number. `JvmFaults` finds the form of each call once by calling it.
- **A fault with three numbers.** Begin, end and length do not fit the 64-bit value of the result, so status 8
  (`STATUS_STRING_RANGE_OUT_OF_BOUNDS`) is the one status with more in it: its high 32 bits hold the length and bit 8 the number
  of arguments; the value holds begin and end. `PackagedNative.fault` and the JNI result match it by its low bits; every other status is
  still one number. ABI version 3 already covers it (no release between D-2026-12-21-22 and this).
- **Java's order:** the range is checked before anything else, so a bad range of a text with 😀 is the exception, not a panic. An empty
  range is `""` even between the halves of a pair, as in Java. ASCII up to the end is cut directly; other text is walked once.
- **A cut inside a surrogate pair** gives Java a string with a lone surrogate, which no `str` holds (`NativeText` already refuses
  such strings at the boundary). Native code panics there (`dev.rjc.rust.Panic`). This is a difference from Java, recorded here.
- **Tests:** `values/TextForms.cutJava` for 14 × 14 begin/end pairs and the one-argument form over each text of the example, against plain
  Java on FFM, JNI and Java 8, 11, 17; the app prints `split` where Java's result has a lone surrogate and where native code panics, so
  the test checks that both happen at the same places. `NativeMemoryBudgetTest#aStringRangeFaultIsWhatThisJvmsSubstringThrows`
  compares decoded faults with this JVM's own `substring`.
- **Found by the gate:** the socket case `connect_timeout` "zero and late" recorded whether a 30 ms connect to 192.0.2.1:80 fails.
  That address (RFC 5737, documentation only) answered on this machine's network on 2026-12-22, so the case no longer records it.

### D-2026-12-22-01 — The owner's information-driven compiler plan joins the project

The owner's plan (facts, guarantees, optimization reports, reuse, incremental results) is
[INFORMATION-DRIVEN-PLAN](INFORMATION-DRIVEN-PLAN.md), with a working plan in front of it. Most of its sections already have a form in
RJC (guarantees on LLVM IR, rustc's borrow checking, the task graph, store generations, differential tests). Decided: no general fact
engine first; the optimization report (rustc remarks mapped to Java lines) is step 1, then guarantees on optimized code as a second
stage, `@SameLength`, and incremental results on shared storage. The rest waits for a finding or a measurement.

### D-2026-12-21-22 — A native String index fault: charAt

`String.charAt` runs in native code and a bad index throws what this JVM's own `charAt` throws: `StringIndexOutOfBoundsException`
with this JVM's message.

- **The message has four forms** (measured on Corretto 8u432, Microsoft 11.0.33, Temurin 17.0.13 and 21.0.4, with and without
  `-XX:-CompactStrings`): "String index out of range: 5" on Java 8, and on 11 and 17 for a text the JVM stores as Latin-1;
  "index 5,length 2" on 11 and "index 5, length 2" on 17 for other text; "Index 5 out of bounds for length 2" on 21. So the form depends
  on the version and on the text. `JvmFaults` finds the form of a Latin-1 text and of another text once, by calling `charAt` (as it
  already did for the array forms), not by reading the version; with compact strings off both probes give the wide form.
- **A new fault**: `JavaFault::StringIndexOutOfBounds(index, length, latin)` with status 7 (`STATUS_STRING_INDEX_OUT_OF_BOUNDS`); the
  value holds the index, the length in UTF-16 units and the Latin-1 flag in bit 63. FFM turns it into the exception in
  `PackagedNative.fault`, JNI in `__rjc_jni_result` from the style bits 2 to 5 the binding sets. ABI version 3.
- **The Rust form** (a row of `JAVA_STRING`): the unit at a UTF-16 index; when the text up to the index is ASCII it reads the byte
  (`is_ascii` over the prefix), else walks `encode_utf16`. The length and the Latin-1 flag are computed only on the fault path. O(index),
  where Java reads an array: not measured.
- **Tests:** `values/TextForms.unitAt` for 13 indexes (negative, inside, at and past the end, the int extremes) over texts with accents,
  😀 and CJK, against plain Java on FFM, JNI and Java 8, 11, 17; `NativeMemoryBudgetTest#aStringIndexFaultIsWhatThisJvmsCharAtThrows`
  compares the decoded fault with this JVM's own `charAt` for Latin-1, accented, wide and surrogate texts.
- **Limits:** `substring` was left (done in D-2026-12-22-02): its messages differ again on every version (Java 8 reports one bound, 11 and 17 "begin 3, end 2,
  length 2", 21 "Range [3, 2) out of bounds for length 2"), and a cut inside a surrogate pair has no `&str`. A JVM whose message is none
  of the four forms gets the Java 21 form.

### D-2026-12-21-21 — Methods of Java's String in native code

Java's own `String` is a borrowed `&str` in native code (valid UTF-8). Seven of its methods now have Rust forms, as rows of the
compiler's table (`JAVA_STRING` in `tools/generate_families.py`), with Java's results:

- `length`, `indexOf(String)` and `compareTo(String)` count UTF-16 units, as Java does: `"😀é".length()` is 3. `compareTo` gives Java's
  number (the difference of the first differing units, else of the lengths), not only its sign.
- `hashCode` is Java's (`31 * h + unit` over the UTF-16 units, wrapping), so a hash computed natively equals the JVM's.
- `isEmpty`, `startsWith(String)`, `endsWith(String)`: the same on UTF-8 as on UTF-16 for a valid text.
- None of them can fail. `length` and `indexOf` walk the text (O(n)) where Java reads a stored length; a hot loop that asks often
  should keep the value in a local. Not measured.
- **Tests:** `values/TextForms.javaString` over every pair of the example's texts (empty, ASCII, accents, 😀, CJK, Greek), against
  plain Java on every boundary.
- **Limits:** `charAt` and `substring` were left: Java throws `StringIndexOutOfBoundsException`, which native code had no fault for
  (`charAt` since D-2026-12-21-22, `substring` since D-2026-12-22-02). `equals(Object)`, `contains(CharSequence)` and the other methods that take an Object or a
  CharSequence have no native argument type.

### D-2026-12-21-20 — Limits polished: six small compiler gaps closed

Map items C02, C06, C08, C09, C10, C12 (the small ones of [compiler](map/compiler.md)):

- **C08, a lambda that yields nothing may be one call with a value** (`forEach(v -> total.fetchAdd(v, ..))`), as Java allows: the
  closure drops the value (`core::mem::drop`), in `RustKernelEmitter.yielding`. Example `values/Atomics.summed`.
- **C10, a borrow that ends inside one expression** (`PeekMut.pop(heap.peekMut().unwrap()) + heap.len()`): rustc refused it (E0502)
  because in edition 2021 the temporary of a `?` lives to the end of the statement, and that of `peek_mut` holds the heap's borrow and a
  Drop. A binary operator whose two operands may fail now evaluates the left one into a `let` first (`RustRegionSource.binary`):
  Java's order, and the temporaries end with the let. A first try that ended each generated block through a local was not enough (the
  `?` of the outer call keeps one too) and was taken back. Example `collections/HeapTop.take`.
- **C12, a width or precision from a value** (`{:1$}`, `{:>1$.2$}`, `{:.*}`) in `Fmt.format` and `writeFmt` in native code: the
  generated function turns the Java integer into Rust's `usize` (`__rjc_count`, a trait for i8, i16, i32, i64). Rust panics with
  "Formatting argument out of range" above `u16::MAX` (core/src/fmt/rt.rs `from_usize`, 1.94.1); a Java value below 0 has no usize and
  panics the same way, now on the JVM too (`Template.count`, which threw `IllegalArgumentException` for both). A value that is no integer
  stays the text's error on the JVM and rustc's in native code. `.*` takes the precision before the value, as Rust's grammar does.
  Two rustc cases (both panic) in `generate_fmt_cases.py`; native cases for widths -1 to 65536 in `values/Printing.counted`.
- **C02, an element or the length of an array without a name** (`f(x)[i]`, `f(x).length`, `P p = path(n)[i]`): prelude helpers
  `__rjc_at` and `__rjc_length` take the fresh array by value; the index is evaluated after the array and then checked, as Java does.
  Not yet: a component of such an element in one expression (`path(n)[i].at()`), which needs a local.
- **C06, static fields of native classes** that are compile-time constants (`static final int N = 10;`, a String): javac folds each use
  (JLS 13.1), so native code needs no static storage; the class may now declare them. After attribution any static field without a
  value javac computed (`= Integer.parseInt("3")`, a non-final one) is refused with the reason. Mutable statics stay refused.
- **C09, a float key of a function that needs Ord** (`sortByKey(x -> x * 0.5)`, `maxByKey`): refused with RJC's message (f32 and f64 are
  not Ord; use the `_by` form with `totalCmp`) instead of rustc's E0277. Found from the `Ord` bound in the function's source;
  `PartialOrd` bounds (`isSortedByKey`) still take floats. Native maps have integer keys by class, so no map type needed a check.
- **Tests:** examples `Atomics`, `HeapTop`, `Printing`, `MadeArrays` against plain Java on every boundary; `NativeSemanticCoverageTest`
  `#floatKeysOfOrderedFunctionsAreRefusedWithAReason`, `#staticFieldsOfNativeClassesAreConstants`; `RustFmtTest` with the new cases.
- **Limits:** `String.length()` had no native form (found on the way; done in D-2026-12-21-21); `path(n)[i].at()` needs a local; a static field of a native
  object class or a record is as before.

### D-2026-12-21-19 — Arrays of any length, arrays of records, arrays as results

Native code had arrays of primitives of a constant length (`[T; N]` on the stack), the one-array entry form, and arrays it received.
Now (map C01, compiler `RustKernelEmitter.arrayValue`/`recordArray`, `JavaScalarControlFlow.returned`):

- **A length known when the code runs** (`new long[n]` anywhere, or a constant over 4 KiB) is a `Vec`, made by the prelude's
  `__rjc_new_array(size, zero)`: Java's checks in Java's order, a negative length (`NegativeArraySizeException`) and then the memory
  (`try_reserve_exact`, `OutOfMemoryError` where Rust's `vec!` would abort), every element zero. An array local takes the form of the
  array it is given: `[T; N]` or `Vec<T>`; it is declared without a value, and javac and rustc both check it is assigned before use.
- **Arrays of records** are `Vec`s of the record's struct. `new P[] {a, b}` is `vec!(a, b)`. `new P[n]` has null elements in Java, and a
  native record is never null: it is accepted only as `P[] all = new P[n];` followed at once by `for (int i = 0; i < n; i++) all[i] = v;`
  (bound `n`, a local or parameter, or `all.length`), where `v` does not name the array and assigns nothing. Every element is then written
  before any can be read, so the zeros it starts with are never seen; a fault in `v` leaves the native call (native code has no `catch`),
  so no code sees the array half filled. Any other form is refused with that rule in the message. Elements are read whole (`P p = all[i]`,
  `for (P p : all)`), read by component and replaced whole; they are lent to helpers as `&[P]` as before.
- **A helper returns an array it made**: its result is a `Vec<T>` that moves to the caller's local, which is its only name; a `[T; N]` is
  copied into one (`Vec::from`). Returning an array the method received is refused: Java would give the caller's array back, a second
  name. Arrays of primitives and of records.
- **Java receives an array** (`public static int[] f(...)`, every primitive type): the export leaves the bytes of the `Vec` in the
  thread's slot that a String result uses and returns the count; the binding makes the Java array and `rjc_text_take` copies into it,
  through a heap segment on FFM (a critical call), through a `byte[]` and a buffer view on JNI. `boolean[]` goes through bytes on both.
  One copy more than needed on the native side (the `Vec` to the slot's bytes); not measured yet.
- **Memory budget:** these `Vec`s are not counted against `rjc.native.memoryBudgetBytes`, as the library's `VecI32` and the other
  collections are not; only the one-array entry form reserves its array there before the call.
- **Tests:** example `arrays/MadeArrays` (native against plain Java, FFM, JNI and Java 8, 11, 17: lengths -1 to 100,000, faults in a fill,
  each primitive result type), `NativeSemanticCoverageTest#arraysOfAnyLengthAreFreshVecsThatHelpersGiveAway` (the IR rule that a Vec is
  stored only fresh, the Rust written, five refused fills, a returned parameter, an array of arrays).
- **Limits:** (arrays of arrays and array fields: D-2026-12-25-11) arrays of records are not returned to Java; an array local is
  given its array where it is declared (`int[] a; a = new int[n];` is refused); `f(x)[0]` needs a local first (C02); the fill of
  `new P[n]` is the one loop form above, not two loops or a `while`; element writes of a `Vec` through a slice view are shared only.

### D-2026-12-21-18 — `Backtrace`, `current_exe`; `args` stays without a JVM form

- **`dev.rjc.rust.std.backtrace.Backtrace`, `BacktraceStatus`** (`tools/generators/generate_backtrace.py`): `capture`, `force_capture`, `disabled`,
  `status`, Debug and Display; `eq`/`ne` and Debug of the status. `capture` follows Rust's rule (std/src/backtrace.rs 253): `RUST_LIB_BACKTRACE`, else
  `RUST_BACKTRACE`, set and not `"0"`, read once for the process. A captured one holds the frames of the Java stack from the caller of the capture on, as
  Rust's starts after its own frame; Display prints them in Rust's short layout (`   0: Class.method` / `             at File.java:3`), Debug as Rust's
  list of `{ fn: .., file: .., line: .. }`. The texts of a disabled one are Rust's. Rust leaves the text of frames to the platform, so a JVM's frames are a
  form of it, not a copy. `Unsupported` never happens on the JVM; `frames` is unstable. JVM only (no native form yet, in native-exclusions).
- **`Env.currentExe`:** the JVM's program (`java` with its path), which Rust's `current_exe` in this process also is. Java 9 and later tell it
  (`ProcessHandle.Info.command`, asked through the interface: the class of the info is not public, a first try failed on that); Java 8 does not, and
  then it is an `io::Error` of kind `Unsupported`, which Rust's type allows. Helper `Launch.program`.
- **`args`, `args_os`: no JVM form, now written down** (map note and the class comment of `Env`). Rust's are the command line of the process, which is
  the JVM's. Java does not tell it: on Windows `ProcessHandle.Info.arguments` and `commandLine` are empty (tried on Java 25), and
  `sun.java.command` joins the arguments with spaces, so `"a b" c` and `a b c` look the same. A Java program takes `main`'s arguments.
- **Tests:** 5 cases against rustc for Backtrace (also on Java 8, 11 and 17), one for `current_exe` (on Java 8 it checks the error kind).

### D-2026-12-21-17 — A waiting picture is withdrawn for a newer one

- **`task.withdraw()`**, for skippable work only (must-work fails: it runs): a task that waits in the queue for a thread is cancelled ("withdrawn for a newer
  one") and everything lent is back at once, so the lender writes a newer copy and offers it with the same memory. False, and nothing changes, if a thread has
  it, it ended, it waits for tasks before it, or others come after it. One step under the lock: a thread cannot begin it in between.
- **Measured** (`Frames`, fifth way `Tasks newest`, 120 frames, three processes, quiet machine): with the queue full of other work, 18 pictures a run were
  withdrawn, and the mean age of the shown picture fell from 2.55 to 2.40 frames, the same in all three runs. The oldest stayed 8 frames: then the drawing
  was refused (the reserve), not waiting, so there was nothing to withdraw. With a slow drawing nothing was withdrawn: it runs. Frame time unchanged.
- **Limits:** work named in `onFinished` for a withdrawn task runs too, and finds its memory already taken back. A small gain in this scene; it grows with the
  time a drawing waits for the thread.
- **Fixed:** the comment of `cancel` stood above `onFinished` since step 4b. **Tests:** `TaskSkippableTest` (three cases); two of them hung once when a check
  failed before their latch was opened, so the latch is now opened in `finally` (`whileBusy`).
- **`Frames`:** the copy of only the visible sparks runs with `views <frames>` now; the default fifth way is `Tasks newest`. Raw output:
  `frames-newest-java25.txt`.

### D-2026-12-21-16 — Negative result: copying only the sparks in view costs the frame more

The idea: the drawing needs only the sparks it shows, so copy only those. Measured, it is slower on the frame's thread in every case tried; the full copy stays.

- **`Frames`** has a fifth way (`Tasks seen`, kernel `DrawKernels.copySeen`) and two views besides the whole world: half the width (ZOOM, 85% of the sparks
  in view) and a quarter at the side (CLOSE, 13%). The copy of the visible sparks gives the same picture pixel for pixel (checked at the start of each run).
  Frame time at 1,000,000 sparks: about 9-13 ms against 4-7 ms with the full copy, in all views; at 100,000, 1.1-1.5 against 0.8-0.9 ms.
- **The kernels alone** (`Frames kernels`, 1,000,000 sparks spread over a second of steps, median of 100): copy of all 0.8-1.2 ms; copy of those in view
  with an int test and a branch 4.3-6.9 ms; with a float test and no branch (`copySeenFlat`) 1.8-3.3 ms, for 100%, 88% and 20% in view. Even with no spark
  in view, testing them took 1.7 ms against 0.7 for copying all.
- **Why (hypothesis):** the full copy is a straight loop that is bound by memory; one that keeps only some of the
  sparks writes at a place that depends on the sparks before, which stops vectorization, and needs a bounds check for each write. A test that is not
  predictable (13-88% in view) adds wrong guesses of the branch.
- **Where it does help:** the drawing on the other thread has less to do (3.4-3.9 ms against 5.8-6.3 at half the width). That thread was not the limit here.
- **Measured on a busy machine** (IntelliJ used 23-96% of the processor in these runs): absolute times are too high, but the ways take turns in one process
  and the ratio was the same in all five processes and both kernel runs. Raw output: `frames-seen-java25.txt`.
- **Checked against hand-written Rust** (`benchmarks/current/demo/bench/cull.rs`, RJC's rustc flags, quiet machine; `cull-rust-java25.txt`): Rust copies
  all in 0.57-0.68 ms and the filters take 1.2-5.2 ms, also written as an iterator with `filter` and no index (1.2-5.2 ms). RJC's kernels in the same
  minutes: 0.54-0.65, 1.7-4.2 with a branch, 1.09-1.19 without. So the loop itself is the cost, not RJC's code; RJC's branch-free kernel was as fast as the
  best Rust one or faster. Inside a frame the filter does not pay for this scene.
- **Noise seen:** one Rust run took twice as long for all four kernels (the x86-64-v3 build at first, then the baseline build); the next runs did not. A
  state of the machine, not of the build. The Java numbers of the first runs (busy machine) were about 1.5-2 times the quiet ones.

### D-2026-12-21-15 — Work that must happen goes first in the queue

- **The queue of ready tasks** is a `PriorityBlockingQueue`: tasks that must happen before skippable ones, each kind in the order its tasks became ready
  (a counter under the lock). A must task that becomes ready later still goes before pictures that waited longer. The reserve (D-2026-12-21-14) keeps a
  place; this gives the turn.
- **Still not:** a skippable task that runs is not stopped; must-work waits for its end. With one thread that is up to the length of one drawing.
- **Cost:** none measurable. A task there and back 2.0-2.1 µs, as before (`queue-java25.txt`).
- **Negative result:** `Frames` shows no difference (counts and times as in D-2026-12-21-14, `frames-queue-java25.txt`): there the other work is offered
  before the drawing in the same frame, and waits behind other work that runs, not behind waiting drawings. The order is shown by
  `TaskSkippableTest.workThatMustHappenGoesFirstInTheQueue`, not by a measured gain.
- **A test was racy:** `TaskReportTest.droppedTasksSayWhy` assumed that its first task already ran; with the new queue the worker took it later, the test
  failed and then waited forever in `close`. It now waits until the task began, and opens its latch in `finally`.

### D-2026-12-21-14 — A reserve of room for work that must happen

- **`new Tasks(threads, waiting, reserved)`:** skippable work is refused when no more than `reserved` places are left ("no room for work that may be left
  out: the rest is kept for work that must happen"); work that must happen may use all. `roomForSkippable()` next to `room()`. The old constructor
  reserves nothing, as before.
- **Measured** (`Frames`, full queue, 60 frames, three processes on a quiet machine): with `Tasks(1, 2, 1)` all 6 of 6 pieces of must-work were accepted in
  every run; without a reserve 4 of 6, and in the earlier copy runs 6-9 of 12. The price is on the skippable side: more pictures not drawn (21 against 8-9)
  and older ones (mean 2.55 frames against 1.80), because the thread does the must-work first. That is the intent.
- **A first run was thrown away:** IntelliJ used 82% of the processor, and all ways were slower and far more uneven (p99 up to 125 ms).
- **Not done:** the reserve keeps a place, not a turn. Must-work still waits behind a skippable task that runs, and in the queue behind those offered
  before it. Must-work first in the queue is the next item (priorities in the plan's later list).
- **Tests:** `TaskSkippableTest.skippableWorkLeavesTheReserveToWorkThatMustHappen`.

### D-2026-12-21-13 — The rule of D-2026-12-21-12, checked at the offer

- **`tasks.live(memory)`** marks memory that the owner changes every turn (the sparks, a world). **`tasks.skippable()`**, and `after(...).skippable()`,
  offer work that may be left out, with offer, compute and reading as for any task.
- **Refused at the offer, nothing changed** (an `IllegalStateException`, not counted in `totals`): live memory lent to or read by skippable work ("give it
  a copy"); work that is not skippable offered after skippable work, because the refusal or cancellation of the skippable one would stop it too. So what must
  happen never waits for what may be left out, and a left-out task leaves out only itself and skippable work after it.
- **Not checked:** what is live is the program's statement; RJC does not find it. A copy that is lent to skippable work is not live and may be.
  Skippable work gets no room of its own yet: it can fill the room that must-work needs (a reserve is in the plan's later list).
- **Tests:** `TaskSkippableTest` (also on Java 8, 11 and 17), with the pattern of the sparks: the world moves in all 50 turns while 19-21 pictures are left out.
  `Frames` uses the mark; frame times as before (523-551 µs at 100,000, raw output `frames-skippable-java25.txt`).

### D-2026-12-21-12 — Work that must happen gets no lent memory from work that may be skipped

After the owner's question: a frame may be left out, but only things that are needed should be shown, and nothing that must happen may be lost.

- **Two kinds of work.** What must happen every turn (moving the sparks; in a game the world, physics, rules) and what may be left out when it is late
  (a picture, a sound level, statistics). A late picture is replaced by the next; a left-out move changes the world.
- **Rule for programs:** memory that must-work changes is never lent to may-work. May-work gets a copy of only what it needs (here `Dot`: x, y and color,
  12 bytes), made on the owner's thread. Lending stays right when the owner does nothing with the memory until it is back, or the work is cheap to wait for.
- **How it is accounted for:** RJC cannot lose a move silently: lent memory cannot be used (it throws), so the program had to decide to leave the move
  out. `Frames` now counts both: moves left out and pictures not drawn. With the copy the first is 0 in every run (BENCHMARK-RESULTS).
- **Only what is needed:** the copy holds only the fields the drawing reads, and a picture is drawn from the newest copy when the thread is free; frames in
  between are not drawn at all, not drawn and thrown away.
- **Not done:** the task library does not know which work may be skipped. An idea for later: a task marked as such may not be lent memory that the
  owner must change, checked at the offer; and a copy of only the sparks on screen.

### D-2026-12-21-11 — Each task explains itself

Step 6, the last of the [task graph plan](TASK-GRAPH-PLAN.md). A slow frame should be explained, not guessed at.

- **`task.report()`** (`Report`): the task before it that finished last and why it came after that one (it had the memory this one writes, it read
  what this one writes, it wrote what this one reads, it computes a value, or only the order), the wait for other tasks, the wait for a thread, the
  work and its thread, how old the result was when it was taken, and why it was refused or cancelled, or what the work threw. Any thread may ask.
- **`tasks.totals()`** (`Totals`): counts by end, and the sums and largest of the three waits. Kept always, so a program logs it now and then and
  asks for single reports only when something is slow.
- **Kept always:** four time stamps a task, under the lock that was taken anyway. Cost: there and back 2.0-2.2 µs against 1.8-1.9 before, within the
  spread between processes; not hidden behind a switch, because an explanation that is off when the problem happens is of no use.
- **Example:** `Frames` names its slowest drawing. With the queue full: "waited for no task, for a thread 59.944 ms, ran 0.246 ms": the other
  work held the thread. With a slow drawing: "ran 25.709 ms". Workers are now named `rjc-task-1`, `-2`, ...
- **Limits:** one task before it is named, the last to finish; not a whole chain. No timeline across tasks is kept; a program that wants one stores
  the reports. Times are of `System.nanoTime`.

### D-2026-12-21-10 — The task library stays: measured in a frame that never waits

Step 5 of the [task graph plan](TASK-GRAPH-PLAN.md). The plan's test: no repeatable gain over the frame's thread, or a clear loss against a plain executor, and the
library would stay an experiment. Neither happened (BENCHMARK-RESULTS): the frame was a third to half less busy, as with the executor. So it stays and goes on.
`Tasks.room()` is new: how many more may wait, as a hint, after the example of step 4b counted wrong. Lent memory has a price that the numbers show: while a late
drawing has the sparks, they do not move.

### D-2026-12-21-09 — Values that come later; tasks that start tasks

Step 4b of the [task graph plan](TASK-GRAPH-PLAN.md), after the owner's wish: the program goes on, and only the part that needs a value waits for it.

- **`Later<T>`:** `tasks.compute(version, () -> value)` gives a place for the value at once. It can be a field of a record that is complete but for this part
  (the owner's example: an entity whose id or look comes later). `Later.of(value)` is a place that is filled from the start.
- **Nothing waits:** `ready()` and `get()` never wait. A task that needs the value is offered `after(later)`. In a task `get` fails without that order, also if the
  value happens to be there, so that a program never works by chance. Other code asks `ready()` and does something else meanwhile.
- **Only values that cannot change** leave a task: a final class whose instance fields are final and of such classes, here and in its superclasses, besides
  boxes, String, BigInteger, BigDecimal, enums, `Id` and `Later`. So records of such parts pass, also when rewritten for Java 8; arrays, lists, interfaces
  and classes that are not final are refused, and the task fails with the reason. This is a check of the classes by reflection, cached for each class.
- **Tasks start tasks** that compute values; their lender is the thread that offered the first one. A task cannot lend memory: it would have to give it back first.
- **`onFinished` and `runFinished()`:** work for the lender when a task or value is finished, which the lender runs at a moment of its choice, in the order the tasks
  finished. So the main thread does not ask each task.
- **Memory that a computation reads** comes back with the first look at the finished value on the lender's thread (`get`, or `onFinished`).
- **Limits:** a value whose class is mutable cannot be passed, even if the program never changes it (no lists yet). A `Later` of a `Later` is not
  flattened: the next step is a task after it. A value read inside a task must come from a task named in `after`, not one that comes after that.
- **Speed:** a value task costs as much as one with memory (BENCHMARK-RESULTS).

### D-2026-12-21-08 — Tasks that read the same memory at once

Step 4 of the [task graph plan](TASK-GRAPH-PLAN.md). `tasks.reading(a, b).offer(...)`, also after `after(...)`: the work gets `views`, and `views.of(a)` is what it reads.

- **Read or write is stated by the place:** memory in `reading(...)` is read, the output and what is lent are written. The task gets only a view of what it reads, so
  it cannot write it: Java refuses it, and Rust sees `&[T]`. The statement is a limit that is checked, not a promise.
- **Order:** tasks that read the same memory need none among each other. One that writes it names all of them that were not taken, else the offer fails. One
  that joins the readers names the task that wrote what they read, or another reader, unless the lender has that memory from before or took that task.
- **How:** the first reader to begin makes the view, the last one to end closes it. The memory comes back to the lender with the last reader that is taken.
- **`SharedStore.view()`** is new: `SharedStoreView`, read by id and as rows or columns, by any number of threads.
- **Limits:** the lender cannot read the memory itself while it is lent for reading. It can make a view of its own first, which the tasks then use without `reading`.
  A task that is never taken keeps the memory it reads from being freed, as long as the `Tasks` are in use. Elements of a store cannot be found by key (`SharedIds`) in its view.
  Before Java 22 the JVM frees memory that was viewed some time after its `close`, as with every view.
- **Checked:** 300 random graphs in which each task reads two arrays, with failures, against the same work done one after the other; also on Java 8, 11 and 17.

### D-2026-12-21-07 — Tasks in a stated order

Step 3 of the [task graph plan](TASK-GRAPH-PLAN.md). `tasks.after(a, b).offer(...)` offers a task that begins when `a` and `b` are done.

- **An input is memory.** The later task is lent what the earlier one wrote, and has it as that one left it. So there is no second kind of input: Java's types already say
  what `picture` or `sparks` is. An order without shared memory is stated the same way, for side effects.
- **A missing order is refused.** Memory is with one task at a time. A task that wants it names the one that has it now, else the offer fails and changes nothing.
  Two tasks that use the same memory therefore always have an order, and it is never guessed. Two that only read the same memory need one too, until step 4 (or a `view()`).
- **No thread waits for a task.** A task enters the queue when the last one before it is done. While it waits it takes room, so an accepted task is never refused later.
- **Failure:** what comes after a failed or cancelled task is cancelled, with the failure as its cause, the same whether it was offered before the failure or after. What
  comes after a refused task is refused. A cancelled task ends only when those before it have ended, because they may still use its memory.
- **`take`** gives back what the task still has. What was lent on comes back with the last task that had it.
- **Changed from D-2026-12-21-06:** after `cancel` the memory comes back by `take`, not at once, for the same reason. An own bound counts the tasks that wait; the
  executor's queue has none.
- **No circles:** a task can only name tasks that exist.
- **Limits:** the tasks before must be offered by the same thread and to the same `Tasks`. One lock for each `Tasks`, held for a few steps but not while work runs;
  a failure at the start of a long chain settles the whole chain under it. A task that must run even after a failure cannot be stated.
- **Checked:** 300 random graphs with failures against the same work done one after the other, also on Java 8, 11 and 17.

### D-2026-12-21-06 — `Tasks`: work on another thread, with its memory lent to it

Step 2 of the [task graph plan](TASK-GRAPH-PLAN.md). `dev.rjc.runtime.task.Tasks` has a fixed number of threads and a bounded queue (a `ThreadPoolExecutor`).
`offer(version, output, work, lent...)` gives back a `Task` at once.

- **Memory:** `SharedArray`, `SharedColumns` and `SharedStore` are `Lendable`. `offer` releases them, the worker claims them and releases them after the work,
  and `take` claims them for the lender. So the owner checks that exist already refuse every use by the wrong thread, and shared memory that was not lent.
  A copy is lent like anything else. A `view()` needs no lending: many threads may read it.
- **Refused:** no room gives a task that is `refused()`; it is no exception, because it is normal under load. The lender holds everything as before.
- **Always back:** `take` returns the memory also after a failure (then a `CompletionException`) or a cancellation. The task frees nothing. Who never takes
  a finished task can close the memory directly; it is freed once. This differs from the plan, where a failed task frees its memory: a lent store must survive a failed drawing.
- **No waiting:** `offer`, `finished`, `take` and `cancel` never wait for a task. `close` does, for the tasks that run, and is for the end of a program or a world.
  There is no `join`: a program polls, or closes.
- **Refused as mistakes:** offering or closing from inside a task; taking on another thread than the lender's; taking before the end.
- **Limits:** ordinary Java objects that the work refers to are not checked. The queue has a short lock. Released memory can be claimed by any thread, so one that claims
  what was lent before the worker does makes the task fail. A running task cannot be stopped. A view that is closed too early fails the task or the close, as
  `SharedView` says. The threads of tasks that are never closed stay until the program ends.
- **Speed:** as a plain executor (BENCHMARK-RESULTS).

### D-2026-12-21-05 — Tasks are lent their data; a copy is the second choice

Measured for step 1 of the [task graph plan](TASK-GRAPH-PLAN.md): a `SharedStore` that the frame gives away with `release` and takes back at the next
frame costs it 13 to 20 µs at any count, a copy up to 976 (BENCHMARK-RESULTS). So a task takes its inputs lent, and copied when the frame needs them
meanwhile. The plan goes on with step 2, although the gain is small below 1,000,000 sparks: what it adds are the checks, not speed over a plain executor.

### D-2026-12-21-04 — A plan for a task graph

The owner's two texts on a task graph are one [plan](TASK-GRAPH-PLAN.md), with a working plan in front of them. Decided there: a library first, without
annotations or inferred effects (they need C22); the first job is the drawing of the sparks; sets of columns that change places, not a copy for each
frame; a conflict without a stated order is refused; the frame's thread never waits for a task; nothing about Minecraft in the core. Step 1 is a
measurement that can stop the plan. Nothing is implemented.

### D-2026-12-21-03 — A deque's push without a second way out of the loop; `RJC_CODEGEN_UNITS`

- **`pushBack`, `pushFront` of the VecDeques:** the wrapper asks whether the deque is full and only then calls `__rjc_grow_deque`, which reserves as
  before. After it `assert_unchecked(len < capacity)` tells rustc that there is room: the deque was not full, or `try_reserve(1)` succeeded.
- **A refused allocation** there unwinds to `__rjc_guard` (`__rjc_refuse`), as panics do, and Java gets the same OutOfMemoryError. The fault is
  kept in a thread local and the payload has no size, so RJC allocates nothing for it. On Unix Rust's own unwinding allocates a small object; if
  that fails too, the process ends.
- **`RJC_CODEGEN_UNITS`:** an environment variable for rustc's `codegen-units`. Default: rustc's 16. With 1 a deque's loop is as fast as Rust's, but builds
  take longer and some maps are slower (BENCHMARK-RESULTS), so the default stays.
- **Checked:** pushes at both ends against std's from every head, each growth first refused by an allocator that refuses everything.

### D-2026-12-21-02 — `FastState`: a faster hasher for native maps

- **`HashMap*.withHasher`, `withCapacityAndHasher`, the same for `HashSet*`:** with Rust's `RandomState` or RJC's own `dev.rjc.rust.FastState`. The
  hasher is no part of the Java type, so maps of both can be compared, joined and passed to one method. Default: unchanged, Rust's SipHash.
- **Native form:** `RjcState` (`tools/generators/generate_state.py`). In a library that names no `FastState` it is `RandomState`, so its maps are Rust's
  own type. Otherwise it is one of the two for each map. Always having the choice was tried and dropped: it made default maps slower.
- **The hash:** (hash ^ value) times an odd constant to 128 bits, both halves folded by xor; each state starts at random. It is no protection
  against keys chosen to collide: keep the default for keys from outside. The method is known (wyhash, foldhash); no code was copied.
- **Limits:** the JVM's maps accept a hasher and do not use it. The generic `HashMap<K, V>` and `HashSet<T>` have no `withHasher`, no class has
  `hasher()`, and a hasher of the program's own is not possible. `Mem.sizeOf` and `Layout` give the size of Rust's type (48), where a map in a
  library with `FastState` takes 56.
- **Checked:** 8 cases against rustc; example `collections/Hashers` the same on plain Java and in native code. Speed: BENCHMARK-RESULTS.

### D-2026-12-21-01 — Generic maps: `HashMap<K, V>` and `BTreeMap<K, V>` of any key

- **`dev.rjc.rust.std.collections.HashMap<K, V>`, `dev.rjc.rust.alloc.collections.BTreeMap<K, V>`:** the functions of the maps with
  primitive keys, entries and iterators included, for String, tuple, Option, record and other keys. The bodies are the rules of
  those classes (`generate_hash.MAP_RULES`, `generate_btree.MAP_RULES`) with the key type K. Rules: `tools/generators/generate_maps.py`.
- **Keys:** equality, hash and order as for the generic sets (D-2026-12-20-14). `get_key_value` and `remove_entry` give the key the map
  holds, not the equal one asked with. `java.util.HashMap` has no way to look that key up, so in the HashMap these two take O(n),
  where Rust's are a lookup; every other function has the usual cost.
- **Defects found in the generic sets, fixed:** `clone` cloned each element twice, so an `Rc` was counted once too often; `BTreeSet.append`
  mixed the two sets' elements when they were equal, where Rust keeps this set's. Neither had a test; both have one now.
- **Tests:** 23 cases against rustc for the maps, and 3 more for the sets (23).
- **Limits:** JVM only. As in the maps with primitive keys, `clear`, `retain`, `append` and replacing a value do not end the values
  they drop, where Rust does (an `Rc` in them keeps its count); `Mem.drop` of the whole collection does. Not here: `try_reserve`
  of the HashMap, other hashers, `get_disjoint_mut`.

### D-2026-12-20-14 — Generic sets: `HashSet<T>` and `BTreeSet<T>` of any element

- **Before:** only the sets of primitive elements had classes (`HashSetI32`, `BTreeSetU8`...); a set of Strings, tuples,
  Options or records had none, and the translator had no class for the Rust types themselves.
- **Now:** `dev.rjc.rust.std.collections.HashSet<T>` and `dev.rjc.rust.alloc.collections.BTreeSet<T>`, with the functions
  of the primitive classes: insert, replace, contains, get, remove, take, retain, iter, drain (HashSet), the set operations
  and their tests, capacity and reserve (HashSet), first/last/pop (BTreeSet), append, split_off, into_iter, clone, eq, cmp
  (BTreeSet), default; they reuse the generic iterator classes and `SetWalk`. Rules: `tools/generators/generate_sets.py`.
- **Semantics:** an element's equals and hashCode are its Eq and Hash (true of the library's values); a BTreeSet orders by
  Rust's Ord (`RustItems.partialCompare`: a String by its UTF-8 bytes, None first, tuples by field), and refuses values
  without a total order. The elements are keys of a map to themselves, so `get`, `replace` and `take` give the element
  the set holds, as Rust. `Mem.drop` of a set ends each element; `clear`, `retain` and a refused `insert` do not, where Rust does.
- **Capacity:** hashbrown's, for an entry of 4 bytes or more: matches Rust for every element a Java object stands for
  here, not for bool, u8 or () (they have smaller entries; their sets are their own classes or none).
- **Not here:** `try_reserve` (its error reports Rust's layout, which needs the element's size), `with_hasher` and the
  other hashers, `extract_if` and `range` of the generic forms.
- **Tests:** 20 cases against rustc with String, tuple and Option elements, including the UTF-8 order of é, U+FF61 and
  an emoji, which UTF-16 order would get wrong.
- **Limits:** JVM only.

### D-2026-12-20-13 — MaybeUninit, Waker and Context, and Cow by rule

- **`dev.rjc.rust.core.mem.MaybeUninit<T>`:** `new`, `uninit`, `zeroed`, `write` (a Place over the value), `Clone`; with
  `Box::new_uninit`, `new_zeroed`, `Box::write`, and `new_uninit`, `new_zeroed` of Rc and Arc. Only the safe functions: they put
  a value in, and reading one out is `assume_init` and its relatives, unsafe in Rust and not here (B01). Like Rust's it has no drop:
  a value written over or left inside is not ended (tested with an Rc's count). `zeroed` is `uninit`: Java has no zero of an
  arbitrary type, and nothing safe reads it. Rules: `tools/generators/generate_uninit.py`, 12 cases against rustc.
- **`core::task::Waker`, `Context`, `alloc::task::Wake`:** a Waker holds the Arc of a value whose class implements
  `Wake<W>`, or nothing for `noop` (one shared value that waking or dropping leaves as it is; a clone of it is a new Waker).
  `wake`, `wake_by_ref`, `will_wake` (the same Arc, or two noop wakers, as Rust compares data and vtable), `Clone`, drop ends the
  Arc's count; `Context::from_waker` and `waker`. As in Rust, `wake` gives the Arc to the value, whose Java method ends it with
  `Mem.drop` unless it keeps it. Not here: `Waker::new`, `from_raw` (unsafe), `data`, `vtable` (raw pointers).
  Rules: `tools/generators/generate_waker.py`, 6 cases against rustc.
- **Snapshot gap:** the snapshot has no row for alloc's `From<Arc<W>> for Waker` (an impl of core's trait for core's type);
  the Java `Waker.from` states it.
- **Cow:** no class. Pattern P12 already returned the owned value; the translator now has the rule (`Cow<str>` is a String,
  `Cow<Path>` a PathBuf, OsStr and CStr likewise), so `from_utf8_lossy` and the `to_string_lossy` functions translate.
- **Defect found by the tests:** the first Waker let `wake` on the shared noop value mark it moved, so every later noop
  panicked. Fixed as above.
- **Limits:** JVM only, no native forms. `Cow::into_owned` and `to_mut` wait on associated types (B04).

### D-2026-12-20-12 — `Pin`: the pointer with Rust's functions, since every Java value is Unpin

- **Changed decision:** Pin was left out as meaningless for a Java object (D-2026-12-15, Option's `as_pin_ref`), so every function with Pin
  in its signature waited. A Java object has no address that code can see, so nothing depends on a value staying where it is: every
  Java value is `Unpin`. Then Pin is the pointer, and Rust's safe functions keep their meaning.
- **`dev.rjc.rust.core.pin.Pin<P>`:** `new`, `into_inner`, `as_ref`, `as_mut`, `set`, `get_ref`, `into_ref`, `get_mut`, `static_ref`,
  `static_mut`, `PartialEq`, `Ord` (rust-src 1.94.1 core/src/pin.rs). A `&T` is the Java value and a `&mut T` a Place, so `Pin<&mut T>` is
  `Pin<Place<T>>`; as for `as_deref`, `as_ref`, `as_mut` and `set` take the pointer's deref (`p.asRef(Box::get)`). Also `Box::pin`,
  `Box::into_pin`, `Rc::pin`, `Arc::pin`, `Option::as_pin_ref` and `as_pin_mut`. Rules: `tools/generators/generate_pin.py`.
- **Comparison:** Rust compares a Pin with a Pin of another pointer type (`PartialEq<Pin<Q>>`); Java only with a Pin, stated in the tags.
- **Not here:** the five unsafe functions (`new_unchecked`, `get_unchecked_mut`, `map_unchecked`...), declared missing in the class's tag.
- **Tests:** 16 cases against rustc: Box, Rc, Arc and `&mut i32` pointers, writes through `as_mut`, `set` and `get_mut`, order.
- **Limits:** JVM only; native code that calls them fails the build. `Pin::as_deref_mut` and receivers `self: Pin<&mut Self>` (B11) wait.

### D-2026-12-20-11 — `as_deref` and `as_deref_mut` of Option and Result

- **Java has no `Deref` trait,** so the Java function takes T's deref: `Option.asDeref(o, Box::get)`, and for `as_deref_mut` a function
  from the Place of the payload to a Place of the target: `Option.asDerefMut(cell, p -> p.get().asMut())`. Rust's bodies apply exactly
  that to the payload (rust-src 1.94.1 core/src/option.rs 1390-1419, result.rs 1046-1079), as `fromIter` already takes the function
  that Rust picks by type. Rules in `tools/generators/generate_option.py`.
- **Tests:** 8 cases against rustc on `Box<i32>`: None, Some, Ok, Err, and a write through the target.
- **Limits:** JVM only for now; native code that calls them fails the build (`definitions/native-exclusions.tsv`), because a Java method
  reference such as `Box::get` has no native form as an argument yet.

### D-2026-12-20-10 — `SharedColumnsView`: columns that many threads read

- **`columns.view()`** gives a `SharedColumnsView<T>` with `length`, `get` and `close`, and the rules of `SharedView`: any number of
  threads and native calls read, the columns themselves refuse every use until it is closed, and closing fails while a call reads.
- **In Rust** each column is a `&[F]` in place of a `&mut [F]`, so rustc refuses a write as javac does. One call may take the
  same view several times, also in a record. The lowering is that of `SharedColumns`; only the borrow differs.
- **What it is for:** each thread reads all elements and writes its own part, as `Chasers.stepPart` does with a copy from before the
  step. The result does not depend on the number of threads.
- **Limits:** the store's elements cannot be read whole and written in parts at once, as Rust refuses both borrows: the step reads a
  copy, which costs time and memory ([numbers](BENCHMARK-RESULTS.md#elements-that-refer-to-others-2026-12-20)).

### D-2026-12-20-09 — Elements that refer to others, found in native code

- **A key** is an id as a `long`: the generation in the upper half, the slot in the lower. An element keeps it in a field. `store.key(id)`
  and `store.idOf(key)` convert; 0 is the key of no element, and zeroed memory refers to nothing.
- **`store.scan((all, ids) -> ...)`** and `parallel` also hand out a `SharedIds<T>`: `ids.row(key)` is the row or -1, `ids.key(row)` the
  key to keep. A destroyed element is not found, also after its slot is used again.
- **Two tables of `long`** hold the generation with the row of each slot, and the key of each row. The first such scan makes them (16 bytes
  for each slot); from then on each change of the store changes them too, so a scan copies nothing and other stores pay nothing.
- **In Rust** they are two `&[i64]`, lent as a `SharedView` is. The lookup is one checked load and a comparison. A record may hold the
  ids together with the arrays.
- **Limits:** a key does not know its store, so another store may find an element of its own with it; memory stays safe. In
  `parallel` a part reaches only targets within itself; D-2026-12-20-10 adds a view of all. Native code can read an element found
  by key, but not add or destroy one ([numbers](BENCHMARK-RESULTS.md#elements-that-refer-to-others-2026-12-20)).

### D-2026-12-20-08 — Stores that grow

- **`SharedStore.columns(type, n, most)`** and `rows(type, n, most)` have room for n elements and grow when they are full, up to most.
  With one number a store stays fixed, as before. `reserve(k)` makes room ahead of time, as Rust's `Vec::reserve`.
- **Growing** makes an array of at least twice the size (Rust's rule, at least 4), copies the living elements in bulk, column by column,
  and frees the old memory. Ids stay good, because they name slots. Both memories count against the budget meanwhile.
- **Nothing can hold the old memory:** only a scan hands it out, the store refuses to grow during one, and an open part keeps it
  refused. If there is no memory or the limit is reached, the store stays as it was.
- **Another thread** takes the store with `claim()`. The array is a field that changes now, so `claim` and `close` read it through a
  volatile field; every other use is refused for a thread that has not claimed the store.
- **Two defects fixed:** `SharedStore.pair` (D-2026-12-20-07) kept row numbers while the work ran, so work that destroyed an element could
  write to another one; it finds both ids again now. And a view of a part did not tell the memory that it has readers, so on Java 8 to
  21 the memory could be freed below one that was not finished.
- **Limits:** a store does not shrink; one block has at most 2^31 - 1 bytes, and doubling is not replaced by a smaller step when
  it fails, so `most` should be what is really needed ([numbers](BENCHMARK-RESULTS.md#shared-stores-2026-12-20)).

### D-2026-12-20-07 — Operations on two elements

- **A method of a `@Columnar` class may take other objects of such classes** and change them: `a.bounce(b)`. Each is a `&mut` struct in
  Rust. D-2026-12-20-04 refused this; a method without such a parameter still reaches no other element.
- **Why two locals are two objects:** `ColumnarUses` gives every object one name, so different locals cannot be one object. The call
  is given no object twice and not to its own method, and rustc checks the two exclusive references again.
- **`all.pair(i, j, (a, b) -> a.bounce(b))`** copies two elements, runs the lambda in place and puts both back. Equal indexes fail
  with a `Panic` before anything changes, as Rust's `get_disjoint_mut` refuses an overlap. `SharedStore.pair` takes two ids.
- **A parameter keeps its object.** Assigning a new object to a parameter of `each` did nothing in Java and replaced the element in
  native code, a defect of D-2026-12-20-04. It and the same for `pair` and method parameters are refused now.
- **Limits:** an object is still not passed to a static method, nor `this` as an argument. `pair` copies both elements for each call: a loop
  over all pairs keeps the first in a local ([numbers](BENCHMARK-RESULTS.md#pairs-of-objects-2026-12-20)).

### D-2026-12-20-06 — `SharedStore.destroyRows`: many elements end in one call

- **`destroyRows(rows, count)`** takes ascending rows, as a native search writes them into a `SharedArray<Integer>`. Every row is
  checked before anything changes. The result, with the order of the elements and the next ids, is that of `destroy` for each
  row from the last to the first; a test compares the two over 6,000 random rounds, also while generations run out.
- **Each element moves at most once,** from behind the new end into a gap, and one column is moved after the other. The
  processor then waits for many distant rows at the same time. 4 times as fast as single calls ([numbers](BENCHMARK-RESULTS.md#the-spark-fountain-2026-12-20)).

### D-2026-12-20-05 — The spark fountain, and elements copied field by field in both directions

- **The demo** `examples/native-jar/demo/nativejar/sparks` is an application on top of RJC, with no code in compiler or runtime:
  a `SharedStore` of a `@Columnar` class, native steps on one or more threads, a native search for the sparks that went out, Java
  code that replaces them, and a native drawing into shared pixels. Its check compares 400 steps with Java objects in a list.
- **Reading an element copies its fields one by one too** (a generated macro, because a function argument is a copy of the whole
  struct). D-2026-12-20-04 did this for writing only. Without it the object of the demo stayed in memory inside the loop, LLVM
  reported "write to a loop invariant address could not be vectorized", and a step took 9 times as long.
- **Threads are a choice of the program.** `parallel` costs about 10 microseconds for 8 parts, so for this loop it pays only for data larger than the caches.

### D-2026-12-20-04 — `@Columnar`: elements that are objects with methods

- **A final class with private fields** (primitives, records of primitives) is an element of `SharedColumns`, `SharedArray` or
  `SharedStore`. It becomes the struct a record with these fields would be; an instance method is a Rust function of `&mut` that struct.
- **An element is a value.** `get` copies, `set` puts back, `each(m -> m.advance(dt))` does both for every element. Plain
  Java does the same: the array copies the object field by field without running its constructor.
- **A method reaches no other element by construction:** the Rust function receives one struct and its arguments. This is the
  `SELF_ONLY` and `NO_STRUCTURAL_CHANGE` of the owner's plan, always on, so there is no guarantee name for them.
- **One object, one name.** A Java local is a reference and the struct is a copy, so they differ as soon as an object has a
  second name. `ColumnarUses` therefore lists the uses that agree (`new`, `get` and `each` into a local, method calls, `set`)
  and refuses all others: aliases, arguments, results, fields, collections, `==`, conditionals, capture by a lambda, `this` as a value.
- **A field that holds a record** is null in Java and zeros in Rust until it is assigned: the constructor must assign these first.
- **On the JVM the methods run as Java**, because JVM code has Java objects, as with a record's accessors. `@NativeOnly` on a
  method removes that body. No loop moves to the JVM by itself: a loop is native if its method is.
- **The object is put back field by field.** Copied as a whole, LLVM read two neighboring fields with one wide load right after
  storing them separately. The processor waits for that: 5.8 ns in place of 0.1 for each element.
- **Limits:** one constructor, which takes primitives; no final fields, inheritance, interfaces or arrays in a class; an object is not
  passed to a helper; a component of a record that a method returned needs a local first; no pair operations on two elements.
  `get(i).advance(1)` in JVM code changes a copy and is not reported; `SharedStore.update` does what was meant.

### D-2026-12-20-03 — `SharedStore`: elements that come and go, found by a lasting id

- **`SharedStore.rows(type, n)` and `SharedStore.columns(type, n)`** over the memory of a `SharedArray` or `SharedColumns`.
  The second type argument is what a scan hands out, so javac refuses a native method of the other layout.
- **An `Id<T>`** holds the store's token, a slot and an unsigned 32-bit generation. Only a store makes one. Destroyed: a
  `NoSuchElementException`; of another store: an `IllegalArgumentException`, also from `contains`.
- **The living elements are always rows 0 to size:** `destroy` moves the last one into the gap. The order changes.
- **12 bytes for each slot:** the free slots are kept in the part of the row table that the living elements do not use. A
  slot whose generation is exhausted goes behind them for good, so no old id becomes valid again.
- **A scan is the only way to the memory.** The living elements are lent as a part of the array; until the work returns the
  store refuses every use, and afterwards what it handed out is refused. So no row number can meet a moved element. Native
  code never sees the store: it cannot add or remove. If the work leaves a part open, the store stays refused.
- **Model test:** 40,000 random steps against a map on Java objects, also while generations run out, and 8,000 in shared
  memory through native steps on both layouts (FFM, and JNI on Java 8).
- **Limits:** ids are resolved in Java only, not in native code (until D-2026-12-20-09); fixed capacity (until D-2026-12-20-08); an `Id` is a Java object; one field cannot be
  written alone; adding and destroying is slower than in a `HashMap` ([numbers](BENCHMARK-RESULTS.md#shared-stores-2026-12-20)).

### D-2026-12-20-02 — `SharedColumns`: the same record and source, each field in a column

- **The parameter's type chooses the layout:** `SharedColumns<Body>` beside `SharedArray<Body>`. A type, not an option of
  `SharedArray.of`, because native code is compiled for one layout and javac then refuses the other.
- **Each column is a Rust parameter** (`&mut [f32]`), by the rule for a record of shared arrays (D-2026-12-14-09). rustc
  borrows each field by itself, and the Rust side has no new unsafe code. `get(i).x()` reads one column; a whole `get` or
  `set` finds the element in every column before it uses one, so a bad index changes nothing.
- **One length:** a function that may fail first cuts all columns to the length of the first one, in safe Rust, so that
  LLVM can drop the further checks of an index. Measured: level with hand-written columns ([numbers](BENCHMARK-RESULTS.md#rows-and-columns-2026-12-20)).
- **One block:** each column has room for a multiple of 128 elements and starts 320 bytes after the end of that room, so
  columns of one type (16 bits or wider) start at different cache offsets, up to 64 of them. Only Java computes where a
  column starts; the binding passes each address and length.
- **Built on `SharedArray`:** owner, parts, budget and faults are its own.
- **Limits:** at most 32 fields, counted through nested records; no `view`, sorting or other slice functions yet; a small
  store wastes up to 127 elements and 320 bytes for each field. Refused as for shared arrays: a local made in native code, a result.

### D-2026-12-20-01 — Shared storage: the layout is a choice per store

The owner's [shared storage plan](SHARED-STORAGE-PLAN.md) is part of the project, with a working plan in front of it.

- **Rows and columns both stay.** Measured over elements of 16 floats: loops over few fields are 3 to 8 times faster in
  columns at 10,000 elements; whole elements in random order are about 3 times slower ([numbers](BENCHMARK-RESULTS.md#rows-and-columns-2026-12-20)).
- **One block for all columns**, whose starts differ in their cache offset. Sixteen allocations took 8.6 to 10.2 ns per
  element where one block took 2.6 to 2.7.
- **Built on `SharedArray`**: its memory, owner, parts and views serve the store too. No second lease mechanism.
- The column layout followed in D-2026-12-20-02, stores and ids in -03, `@Columnar` classes in -04.

### D-2026-12-19-05 — Copies of iterators, cycle, and Rust's hashes

- **`clone` of iterators:** every iterator class whose Rust type is Clone has it, by one rule (`generate_traits.cloned_iterators`): Java's shallow copy, then a copy of each field that moves
  (an inner iterator, the ends of a collection, a peeked item). The ends of a collection are read into an array that both then walk (`Ends.copy`): the first clone
  costs a step for each item left. `RustClone` is what an adapter asks of its inner iterator.
- **`cycle`** keeps a copy and makes another whenever the items end, as Rust's.
- **Hashes:** `Hash`, `Hasher`, `DefaultHasher` and `RandomState`. `Hash.hash(value, hasher)` writes what Rust's type writes (`support/hash/Hashes`), and `DefaultHasher` is SipHash-1-3 with
  Rust's fixed keys (`Sip13`), so the JVM, native code and a Rust program get one number. Rust does not promise that number for other releases. A record hashes as `#[derive(Hash)]` does,
  in native code by an `impl Hash` of its struct. A class of the program implements `Hash`, or `Hasher`, on the JVM.
- **Limits:** two copies share a lambda, where Rust copies the closure and what it holds. In native code a chain with a lambda in it has no clone (E0277: the wrapper's closure
  type does not say Clone): write `cycle()` before `map`. The set operations (union, ...) have no clone. Not hashed in Java: paths, OsString, CString and other small types. Native
  code has DefaultHasher and RandomState alone, no hasher of the program. `hash_slice`, `BuildHasherDefault` and a HashMap with another hasher have no form.
- **Checked:** `RustCloneTest`, 245 cases, and `RustHashTest`, 46 cases, equal to rustc. Examples `values/Hashed` and `records/RecordPrinting` the same on plain Java, FFM and JNI on
  Java 8; of 8 small programs 3 gave plain Java's result, 4 were refused by rustc and one did not compile as Java. No speed was measured.

### D-2026-12-19-04 — Iterators that lend values Rust does not copy

- **Decision:** `values`, `iter` and `range` of a native map work for vectors, Strings, sets and maps too: their items are Rust's `&V` and `(K, &V)`.
- **Rust side:** `RjcRead` says what native code gets of an item behind a reference: a copy of a value that Rust copies, the reference itself of a collection, and the parts of a
  tuple or an Option each by its own rule. It replaces the `T: Copy` of `RjcItem for &T`. An Option is an item now (`values` of a map of Options).
- **Compiler side:** Java's type names V. Whether an item is lent follows from the iterator's Rust type (`NativeIr.RustValue.lentItem`): `Values`, `Iter` and `Range` lend; filter, take,
  skip, rev, peekable, fuse, inspect, step_by, chain, take_while and skip_while keep the items; enumerate and zip pair them; what map and the other
  functions make is the program's own value. The lambda's parameter, the result of `next`, `max`, `find`, ... , a local and a tuple's component get the type of the reference.
  In fold, try_fold and scan only the last parameter is the item.
- **Limits:** a lambda that gives the lent value itself back (`map(v -> v)`, `reduce`) is refused: give a `clone`. Changing a lent value is refused with a message (on the JVM it
  changes the value in the map). A zip of which only one side lends is refused by rustc.
- **Checked:** example `collections/MapsOfValues` (new method `read`) the same on plain Java, FFM and JNI on Java 8; of 14 small programs 9 gave plain Java's result and 5 were
  refused. No speed was measured.

### D-2026-12-19-03 — Native maps hold values that Rust does not copy

- **Decision (replaces the bound of D-2026-12-10-17):** the wrappers of HashMap and BTreeMap take any value V. Only those that copy a value out keep `V: Copy`:
  `getKeyValue`, `firstKeyValue`, `lastKeyValue` and `get` of an occupied entry. `insert` moves its value into the map, and so does `Place.set` into its place;
  a value that Rust copies is still evaluated before the receiver is borrowed (`place[i].set(place[j].get())`).
- **`get` of a value that is not Copy** is Rust's own `Option<&V>` in native code (row `get<ref>`, `NativeIr.RustValue.lentOption`). `isSome`, `isNone`, `unwrap` and
  `expect` work on it, and `unwrap` gives the `&V` that a helper's read-only parameter already had, also in a local. The value can be read, copied with `clone` and compared.
  A function that would change it is refused with a message that names `getMut` and `entry`; on the JVM it changes the value in the map.
- **Iterators:** `valuesMut`, `iterMut`, `intoValues`, `intoIter` and `retain` give such values (`RjcItem` and `RjcSame` of the collections and String).
- **Limits:** `values` and `iter` of such a map were refused until D-2026-12-19-04.
  On what `get` lends, `map` and the other functions of Option are refused.
- **Checked:** example `collections/MapsOfValues` (groups of vectors, maps of Strings and sets, a clone, moved values) the same on plain Java, FFM and JNI on Java 8;
  of 19 small programs 13 gave plain Java's result and 6 were refused, among them a use after the value went into the map (E0382), a change of the map while
  a value is lent (E0502) and a change through `get`. No speed was measured.

### D-2026-12-19-02 — Whole values are copied, compared and ordered

- **Decision:** `clone`, `eq`, `ne`, `partialCmp`, `lt`, `le`, `gt`, `ge`, `cmp`, `max`, `min`, `clamp` and `default_` come from rules over all generated classes
  (`tools/generators/generate_traits.py`), not from each class's generator. Collections, String, Option and Result get their own bodies (before, only Vec could be
  cloned and compared); a class with `eq` gets `ne`, and a class with `cmp` gets what Rust derives from it, with its native form made from that of its own `cmp`.
  967 more members can be called from native code (12,540 with those of D-2026-12-19-01).
- **Nested values:** `RustItems` compares a collection in an Option, a tuple or a map by its content (`RustEq`, `RustOrder`); before, two equal vectors in two Options
  were different on the JVM. `ItemOrder.total` refuses a float inside a pair, Option or Result too, as rustc does.
- **Fixed: classes missing from a native JAR.** The packager packed a list of support classes kept by hand, and `ItemOrder` (D-2026-12-18-03), `Backward` (D-2026-12-19-01)
  and the printing classes (D-2026-12-17-07) were not in it: a `@Jvm` method of the JAR that used them failed with NoClassDefFoundError. The packager now
  follows the references of the packed classes; `NativeJarPackagingTest.packsEverySupportClassThatThePackedClassesUse` checks it.
- **Fixed: two records that meet, on Java 8 and 11.** For `c ? circle : square` javac names `java.lang.Record` in the verifier's frames, casts and calls; the rewritten
  classes kept the name, which Java before 16 does not have. `ClassDowngrade` writes Object there (`ClassDowngradeTest.twoRecordsThatMeetAreObjects`).
- **Limits:** `max`, `min` and `clamp` are not on Rc, Arc, Box (one of the two values ends, which the JVM does not see), maps, Path, OsStr and CStr. RefCell has `ne` and no order functions.
  A native map of vectors was refused until D-2026-12-19-03. `hash` has no Java form: there is no Hasher.
- **Left out on purpose** (`rust_ports`): `clone_from` (Java: `a = b.clone()`) and `clone` of a Copy type without a Java clone (the value is its own copy).
- **Checked:** `RustTraitsTest`, 72 cases equal to rustc: three values of 24 types, every pair through every function. Example `values/Compared` the same on plain Java, FFM and JNI
  on Java 8; of 10 small programs 5 gave plain Java's result and 5 were refused. No speed was measured.

### D-2026-12-19-01 — Adapters walked from the back

- **Decision:** Map, Filter, FilterMap, Copied, Cloned, Inspect, Fuse, Peekable, Chain, Enumerate, Skip, Take, StepBy, FlatMap and Flatten are
  `DoubleEndedIterator`s in Java, so `iter().map(f).rev()`, `next_back`, `nth_back`, `rfind` and `rfold` work on them. The bodies follow
  core/src/iter/adapters (`generate_iter.NEXT_BACK`); Chain clears its second half once the back finds it empty, and the two flattening adapters keep
  a back inner iterator beside the front one, as Rust's do.
- **Why always, and not only where the inner iterator is double-ended:** Rust implements the trait on that condition; a Java class cannot. Native code is checked
  by rustc (E0277). The JVM throws `IllegalArgumentException` when `nextBack` is called on an inner iterator without a back, or, for Enumerate, Skip, Take
  and StepBy, without an exact length (`runtime/support/Backward`). The exact length is a `size_hint` with equal bounds, so a Filter that is known to be
  empty passes there on the JVM and not in Rust.
- **Counted right:** D-2026-12-18-03 spoke of 86 adapter classes without `rev`; most of those types have no back in Rust (hash iterators, TakeWhile, ...), so
  `rust_ports.trait_reach` now leaves 64 of them out. Open trait pairs: 2,701 → 2,612, of Iterator 244 → 165.
- **No form:** Zip from the back (Rust first trims the longer side). Scan, TakeWhile, SkipWhile and MapWhile have none in Rust either.
- **Checked:** `RustBackTest`, 215 cases equal to rustc: every adapter and every allowed pair, 5 arrays with 6 mixes of both ends, with each item, the size_hint after
  each step and the order of the closure calls. Example `iterators/BackForms` the same on plain Java, FFM and JNI on Java 8; of 8 small programs 4 gave plain Java's
  result and 4 were refused by rustc. No speed was measured.

### D-2026-12-18-03 — Iterator's comparing functions on every iterator

- **Decision:** `cmp`, `partial_cmp`, `lt`, `le`, `gt`, `ge`, `is_sorted`, `max` and `min` are default methods of the Java `Iterator` interface, so every
  iterator has them (before, only the iterators of numbers did). They compare by the order the iterator knows of its items, `itemOrder()`
  (`runtime/support/ItemOrder`, not a Rust item): Java carries u8..u64 and usize in signed boxes, so a source of unsigned items says so,
  and so does every collection of unsigned integers for the generic iterators it makes (`Ends.ordered`, one rule in
  `generate_families.order_unsigned_ends`); the adapters that keep the items (filter, take, skip, rev, peekable, fuse, ...) pass the order on,
  `zip` and `enumerate` pair it. Items that Java code made (map's results) have the order of their Java type, as in native code, where they are that Rust type.
- **Native code:** the existing wrappers (Rust's own order of the items; `max` and `min` from `generate_sources.SHARED`) now serve the interface.
- **Refused or different:** `cmp`, `max` and `min` need `Ord`: rustc refuses float items in native code; the JVM throws `IllegalArgumentException`
  when two float items meet (one float item alone gives it back). Rust moves the iterator; here it is left where the comparison stopped.
- **Counted right:** `rust_ports.trait_reach` counts a method of any Java interface the class implements (`rev` of DoubleEndedIterator), a function
  the trait's interface leaves out on purpose (`collect`, `unzip`), and `sum`/`product`, whose result type the caller chooses. Open trait pairs: 4,693 → 2,701;
  of Iterator 2,227 → 244, of which `rev` on 86 adapter classes that are double-ended in Rust and not yet in Java.
- **Checked:** 6,255 new cases in RustIterTest (every pipeline with the new ends), RustOrderTest with 18 cases of unsigned sources (each would differ
  in a signed order), all equal to rustc. Example `iterators/OrderForms` the same on plain Java, FFM and JNI on Java 8; 9 small programs gave
  plain Java's result or were refused (E0277 for floats, E0382 for a use after a move). No speed was measured.

### D-2026-12-18-02 — A work map: docs/map

- **Decision:** one place lists what is done, open and blocked: `docs/map/`. `tools/map.py` (`python tools/rjc_dev.py map`, also run by `generate`)
  writes it from the inventory of Rust functions, the trait implementations without a Java method, the rules that unlock most, the port patterns
  and the limits each decision recorded. Rows are grouped by module and type and marked with short codes: status, kind (G, R, C, N, J, U),
  size, blocker `B01`.., pattern `P01`... Hand notes live in `definitions/map-notes.tsv` and are merged in. Files without the generated marker are
  written by hand: next steps, tricks and traps, compiler gaps, platforms, speed, roadmap.
- **Found on the way:** a trait method on the trait's own Java interface is a method of every class that implements the interface. `rust_ports.trait_reach`
  counted it per class, so 2,488 pairs (Iterator's default methods, mostly) were counted as open. Now 4,934 are provided and 4,693 open (was 2,446 and 7,181).
- **Checked:** `generate --check` covers the map; `tools/test_map.py`. The gate runs `coverage`, not `generate`, so the map adds no time to it.

### D-2026-12-18-01 — The runtime classes of a native JAR are read and rewritten once in each JVM

- **Measured** (one example of NativeExecutionTest on its own, rustc's libraries already in the library cache): 10 s, of which the packager took 4 s
  and javac and java processes the rest. Per example the packager wrote the ~750 runtime classes twice to disk and rewrote them for Java 8;
  the test copied the 830 runtime classes three times and rewrote them for Java 8 and 11. About 4,000 small files per example.
- **Now:** the packager reads the runtime classes of a boundary once in each JVM, rewrites them once for each release, and keeps them in memory
  for the JAR; javac reads them from one directory written once in each JVM. Per example only the program's own classes are rewritten.
  That gives the same classes: ClassDowngrade widens a private member only for another class of its nest, and the runtime and a program share none.
  The Java library check runs on both, as before. `rustc -Vv` and `--print target-libdir` are asked once per rustc.
  The test does the same for its runs on Java 8, 11 and 17, and runs javac in its own JVM.
- **Result:** NativeExecutionTest 222 s → 108 s in the gate, the whole gate 4m 35s → 3m 47s. An example after the first takes about 3 s.
  RustIntegers (all 3,040 native functions) takes 44 s and starts first; the others run beside it.
- `-PrjcExamples=Printing,MixedBoundary` runs only the examples whose source names contain one of the words (for work on one example; the gate runs all).

### D-2026-12-17-08 — Format texts in native code, and records that print themselves

- **`Fmt.format(text, values)` and `formatter.writeFmt(text, values)` in native code.** A constant text becomes Rust's own `format!` or `write!`, in a function of its own
  (`FormatTexts`), so rustc reads it. Each value is generic, bounded by the traits that its places name (`{}` Display, `{:?}` Debug, `{:x}` LowerHex and so on), and only read.
  The compiler refuses a text that is not constant, a name in the braces, a value that is not used, a missing value, null, and a width or precision from a value (`1$`, `.*`: Rust takes a usize there).
- **A record prints as Rust's `#[derive(Debug)]` does:** `Point { x: 1, y: 2.5 }`. On the JVM its components are read by reflection: from Java 16 on those of the record,
  and on Java 8 and 11, where ClassDowngrade rewrites a record as a plain class, the names it keeps in the annotation `runtime/support/fmt/Components`.
  Native code writes `impl Debug` for the struct of each record, with the names of the record and its components.
- **Also:** a value of the program whose class has no Debug and is no record still prints by its toString, which Rust would refuse.
- **Checked:** 502 cases equal to rustc (records too, also on Java 8). The examples `Printing` (now with format texts) and `RecordPrinting` give the same on plain Java, with FFM and with JNI on Java 8.
  13 small programs gave plain Java's result or were refused. No speed was measured.

### D-2026-12-17-07 — Printing as Rust does

`core::fmt` has Java forms: `Formatter`, the builders `DebugStruct`, `DebugTuple`, `DebugList`, `DebugSet` and `DebugMap`, the traits `Debug`, `Display` and `FmtWrite`, `FmtFromFn`, `Alignment` and `FmtError`.
`Fmt` has the functions and the macro `format!`.

- **A class prints itself** by implementing `Debug` or `Display`. Rust calls both methods `fmt`; one Java class cannot have both, so they are `debug` and `display`.
- **Any value prints** (`runtime/support/fmt/Shown`): Java's own values, its collections and arrays, and the values of the library with Rust's Debug text.
  With a width, a precision or `{:#?}` the plain text of a library value is read back and printed again by the builders (`Replay`). A value whose Debug text is not known is a Panic, never a wrong text.
- **`Fmt.format(text, values)`** reads the format text when it runs: Rust's grammar without names. A wrong text is an IllegalArgumentException, as Rust refuses it when it compiles.
- **Native code** gives a `Formatter` to a lambda or a helper method as `&mut`. It has the builders, `pad`, the questions about the options, and `Fmt.debug`, `debugPretty`, `display` and `fromFn`.
  A parameter of type Object stands for `&dyn Debug`: the argument's own type is used, and it is only read (`Shown` in a wrapper, `RustIntrinsic.shares`).
- **JVM only:** `format` and `writeFmt` (the text is not known to the compiler of native code as one), objects of the program that implement `Debug`, `FormattingOptions`, `Sign`, `DebugAsHex` and the functions
  ending in `With` (unstable in Rust), `Fmt.ofChar` and `Fmt.unsigned`.
- **Limits:** a Java `char` is a u16 and an `int` is an i32, so a char or an unsigned number is named by `Fmt.ofChar` and `Fmt.unsigned`. An array given as the only value is Java's list of values: cast it to Object.
  With a width, `Display` of an error is always padded; Rust does it for some only. A writer that is full may have received a little less of a number or an escaped text, which Rust writes in pieces.
  In native code a `FmtFromFn` that uses a collection is printed where it is made: rustc refuses a local that holds it. A type alias `core::fmt::Result` is now known to the check of signatures.
- **Also corrected:** `toString` of a `BTreeMap` showed a text without its quotes.
- **Checked:** 499 cases equal to rustc. The example `Printing` gives the same on plain Java, with FFM and with JNI on Java 8. 16 small programs gave plain Java's result or were refused. No speed was measured.

### D-2026-12-17-06 — Values made when first read, and the strings of C

`LazyCell`, `LazyLock`, `CStr`, `CString` and their five error types have Java forms.

- **Lazy values.** `LazyCell.force(cell)` and the other functions are static, as Rust's take the cell as an argument. Native code holds the cell in a local: the type of its
  function has no name in Rust, so a helper method cannot take it. A constructor may now take a lambda there. `force` and `get` need a Copy type in native code;
  `deref()` lends any other value to one function, as `Rc.asRef()` does (`CountedHandles`).
- **After a failure** there is never a value, as in Rust: a `LazyLock` differs here from a `OnceLock`, which tries again.
- **Strings of C.** `CString.tryNew` is Rust's `new`, as a constructor of Java gives no `Result`. `CStr` lends its bytes. `toString` is Rust's `Debug` text.
  `FromBytesWithNulError` is asked for its variant by `interiorNul()` and `isNotNulTerminated()`.
- **No form:** pointers (`as_ptr`, `from_ptr`, `into_raw`, `from_raw`), the unchecked constructors, a `Box` of a `CStr`, `Default` of a lazy value (it needs `Default` of a Java type parameter), `into_inner` (unstable).
- **Limits:** `CStr.toStringLossy` has no `@Rust` tag, as the snapshot does not list it. A lazy value in a static field has no native form.
- **Checked:** 83 cases equal to rustc. The example `LazyCStrings` gives the same on plain Java, with FFM and with JNI on Java 8. 11 small programs gave plain Java's result or were refused. No speed was measured.

### D-2026-12-17-05 — Starting programs

`std::process` has Java forms: `Command`, `Child`, its three pipes, `Stdio`, `Output`, `ExitStatus`, `ExitCode`, `Termination`, `id`, `exit` and `abort`.

- **Native code** calls Rust's own functions. A `Child` does not cross between Java and native code.
- **On the JVM** `runtime/support/process` works over `ProcessBuilder`, whose rules for a command line differ from Rust's. `CommandLine` writes each argument
  so that Java passes it on unchanged, and the arguments of a batch file as Rust does. `Programs` searches for the program in Rust's order.
  `Launch` starts it; `Relay` is a thread that carries the bytes of a `File` or of another child's pipe, as Java cannot hand those to a child.
- **The end of a pipe.** The child sees it. Native code refuses a `Child` or a pipe that is not ended in its block by `Mem.drop` or `waitWithOutput` (`CountedHandles`).
- **Builders.** `command.arg(a).arg(b)` works as in Rust: the functions give back their receiver. `Command c = new Command(p).arg(a)` is refused in native code, as Rust
  lends the receiver there; the message says to name the new value first. `OpenOptions` follows the same rule.
- **Names:** `Child.wait_`, as Java has a `wait`; `Stdio.null_`. The fields of `Child` are places: `Option.take(child.stdin())`.
- **JVM only:** `exit`, `abort`, `ExitCode` and `Termination`: they end the JVM.
- **Limits on the JVM:** the first argument that the program sees of itself is its full path. A cleared environment keeps `SystemRoot` on Windows. No `=` in the name of a variable.
  A `Relay` stops with the JVM and may read more of an input file than the child does. The pipe of another child goes to the first child of a `Command`, a second gets `Unsupported`.
  `Child.id` on Java 8 and Windows throws `UnsupportedOperationException`. A child of Unix that a signal ended has the code 128 and more.
- **Limit in native code:** a pipe is read and written after `Option.take`, not through `child.stdout().get()`.
- **No form:** `exit_ok`, `makes_pipe`, `exit_process` (unstable) and what only one system has (`raw_arg`, `creation_flags`, `pre_exec`).
- **Checked:** 96 cases equal to rustc on Windows; 25 hard arguments come to a Java child unchanged (`ChildArgumentsTest`); both also on Java 8, 11 and 17. The example `ProcessForms` gives the
  same on plain Java, with FFM and with JNI on Java 8. 20 small programs gave plain Java's result or were refused. Not run: Unix. No speed was measured.

### D-2026-12-17-04 — Sockets

`TcpStream`, `TcpListener`, `Incoming`, `UdpSocket`, `Shutdown` and `ToSocketAddrs` of `std::net` have Java forms.

- **Two sides, one program.** Java starts the threads, loads and sets up; a native method moves the bytes and calls the system without Java.
  A socket does not cross between them: each side opens its own, and `SocketForms` shows them talking to each other.
- **On the JVM** `OpenSocket` uses Java's channels without blocking and waits with a selector for each direction, so that one thread reads while another
  writes and time-outs hold. `NetErrors` finds the code of the system by the text of the exception, as `DiskErrors` does.
  Java has no peek: the bytes are kept for the next read.
- **The end of a socket.** The other side sees it. Native code refuses a socket that is not ended in its block by `Mem.drop` (`CountedHandles`).
  `accept().unwrap()._0()` gives the stream away when the other part of the tuple has no end that shows. `TcpStream.byRef` is lent.
- **Forgotten on the JVM:** `NativeCleaner` closes sockets, and files since this round, when they are collected. Java 8 did not do it by itself.
- **Limits of Java:** no time to live (`ttl`, `set_ttl` give `Unsupported`) and no kept error (`take_error` gives none). A connected `UdpSocket`
  sends to its peer alone, and none connects to port 0. The names of hosts come in Java's order and from its memory. Before Java 15 a listener at `0.0.0.0` takes
  connections of version 6 too. On Windows a `shutdown` from another thread does not wake a read in Rust; on the JVM it does. A thread that is interrupted gets an `IllegalStateException`.
- **No form:** a slice of several addresses, `only_v6` (deprecated), `linger` and `into_incoming` (unstable), vectored reads and writes.
- **Checked:** 99 cases equal to rustc on Windows, between sockets of this computer alone. No test listens at all addresses: the firewall of Windows asks the user then.
  Not run: Unix, and listeners at all addresses. The example `SocketForms` gives the same on plain Java, with FFM and with JNI on Java 8. 18 small programs gave plain Java's result or were refused.
  No speed was measured.

### D-2026-12-17-03 — Paths, files, streams and the environment

`std::path`, `std::ffi` (`OsStr`, `OsString`), `std::io` (readers and writers), `std::fs` and `std::env` have Java forms.

- **On the JVM** a path follows Rust's rules for the system it runs on (`PathParts`), not those of `java.nio.file.Path`, which drops and refuses
  more. Files go through `java.nio.file` (`Disk`, `OpenFile`). Java hides the code of the system in its exceptions: `DiskErrors` finds it by the
  class of the exception, then by the English text of the system. An unknown text gives an error without a code.
- **In native code** every call is Rust's own function; Java is not asked. The standard streams and pipes have no native form: they belong to the JVM.
- **`Read` and `Write` are interfaces** with the type of the class itself as their parameter, as `Iterator` is. A class of the program can implement them.
- **The end of a value.** Rust writes out a `BufWriter`, closes a `File` and gives back its lock when the variable ends. The JVM sees no such end:
  `Mem.drop` does it there. Native code refuses a `BufWriter` or `LineWriter`, and a `File` whose program locks files, that is not ended in its block
  (`CountedHandles`), because the two runs would write different files. What holds a reader or a writer ends it too.
  `byRef` of such a value is refused in native code, because the JVM cannot tell the value from what was lent; `File.byRef` gives a lent `File`.
- **Limits of Java:** metadata, permissions and times of an open file are read by its path. An exclusive lock needs a file open for writing.
  Java 11 and older cut file times to microseconds on Windows. A file that is never dropped stays open until the JVM collects it, while native code
  closes it at once. An interrupted thread closes the channel that it reads. Of a junction of Windows `read_link` gives the place
  where it ends, also when it goes through a further one.
- **No form:** `args`, `current_exe`, `set_current_dir` (Java has no such knowledge or would not follow it), `set_var` and `remove_var` (unsafe in
  Rust), vectored reads and writes, `write_fmt`, `IsTerminal`, boxed and leaked paths, `&mut Path`.
- **Checked:** 2006 cases equal to rustc on Windows (paths 898, streams 610, files 453, environment 45), on Java 8 to 22. The rules of Unix paths against
  the values of Rust's own tests; files and the environment of Unix have not been run, nor symbolic links, for which
  Windows wants a privilege here. Junctions were compared by hand: `remove_dir_all` leaves their target alone. Examples `PathForms`, `StreamForms` and `FileForms` against plain Java, with
  FFM and JNI. 23 small programs gave plain Java's result or were refused.

No speed was measured.

### D-2026-12-17-02 — Helper methods return values that own something

A helper method of the native sources returns a value of Rust's library that owns something: a `Result` with an `IoError`, a vector, a `Box`, an `Rc`.
So does a private method of a native object, also another native object that it made. Before, a result was a primitive, a record or a Copy value.

- **A helper gives away what it made.** Rust moves the value out, and in Java the helper's own reference ends with the method, so both see one owner.
- **A value that the helper received, or that its object holds, is refused:** in Java the caller and the owner would then share it.
- **A text is a result too**, alone or in a `Result` or an `Option`. It lives as long as the texts that the helper received (one lifetime `'a`),
  which a constant text fits too. rustc refuses a text of a `RustString`, which the helper drops or was lent.
- **`return c ? a : b`** gives away only the chosen value: it is lowered as an if with two returns.
- **Counts and borrows** (`CountedHandles`, D-2026-12-16-14) hold: an `Rc` that a helper returns is not ended in it, one that it leaves behind is refused.
- **Limits:** no slice, iterator or guard as a result. A method that Java calls returns a primitive, a String or a record, as before, and says so now.
  Native methods still cannot call themselves. A method of a native object returns no text.
- **Checked:** the example `HelperResults` and new methods of `Tally` against plain Java, with FFM and JNI; refusals in `RustKernelEmitterTest` and
  `NativeJarPackagingTest`. 29 more small programs gave plain Java's result or were refused.

No speed was measured.

### D-2026-12-17-01 — Errors of input and output: std::io::Error

`IoError` and `ErrorKind` (`tools/generators/generate_io.py`), on the JVM and in native code. The threads of D-2026-12-16-25 give an `IoError` now, where
they gave an IOException.

- **Names:** java.lang has `Error`, so Rust's `io::Error` is `IoError`. `ErrorKind` has Rust's name and all its constants in Rust's order.
- **A value, not a Throwable:** it comes in a `Result`, as the other errors.
- **What is inside:** Rust takes a str or a value that implements the trait `Error`. Java has no such trait, so any object counts: its `toString` is
  the text, and the cause of a Throwable is its source. `downcast(Own.class)` gives it back by its class, subclasses included, so that a sealed
  interface stands for a Rust enum.
- **The kind of a code** depends on the system. Windows' codes from -20 to 70,000 agree with rustc. Those of Linux and macOS are the constants of the
  crate libc 0.2.178, compared by script; they were not run there. Other systems are read as macOS.
- **Kinds without a public name in Rust** (`FilesystemLoop`, `InProgress`, `Uncategorized`) are constants here, as `kind()` returns them. Native code
  cannot name them.
- **A thread that does not start** gives a code by rule, as Java does not say the system's: 87 on Windows for a stack that is too large, as rustc
  shows; else 8 on Windows and EAGAIN on the others.
- **In native code** an error moves into a `Result`, an `Option`, a `Bound` or a tuple. Before, an owned value was
  lent there, which rustc refused.
  `ParseIntError` and `TryReserveError` are lent like other owned values, so `isErr` can come before `unwrapErr`.
- **Limits:** the text of a code has the words of its kind, `entity not found (os error 2)`, where Rust asks the system for its own. `last_os_error` is
  missing, as plain Java cannot read the last code. `getRef`, `getMut`, `intoInner` and `source` give an Object, so they are for the JVM; native code
  uses `downcast`. A native helper method could not return one until D-2026-12-17-02.
- **Checked:** 99 cases of `RustIoTest`, all compared with rustc, also on Java 8, and one more of `RustThreadTest`. `ErrorForms` runs the native forms.

Members callable from native code: 10,892 to 10,942. No speed was measured. Ten native examples stood twice in the list of `NativeExecutionTest`, so each
ran twice; they run once now (538 tests before this round, 532 after it).

### D-2026-12-16-27 — Names and identities of types: core::any

`Types.typeName`, `typeNameOfVal` and `typeId`, `TypeId` (`tools/generators/generate_any.py`), and `Box.downcast`, on the JVM and, but for `downcast`, in
native code.

- **A class is the type argument**, as for Layout (D-2026-12-16-24): `Types.typeName(VecI32.class)` is `alloc::vec::Vec<i32>`.
- **The classes of one Rust type have one TypeId:** `int.class`, `Integer.class` and `I32.class` are `i32`.
- **A class of the program** has its Java name and is its own TypeId on the JVM. Native code refuses it.
- **A class with type parameters has no TypeId:** `Rc<Integer>` and `Rc<String>` are one class in Java and two types in Rust. It is an
  IllegalArgumentException on the JVM and does not compile in native code.
- **`Box.downcast`** takes a `Box<Object>` for Rust's `Box<dyn Any>`. The class must be that of the Java value: `int.class`, not `I32.class`.
- **Limits:** a class literal of a String, a slice or an array works on the JVM alone; a value of these has a native form. The text of a TypeId is
  the type's name, where Rust prints a number. The order of two TypeIds, which Rust leaves open, is not there.
- **Checked:** 190 cases of `RustAnyTest` and two of `RustBoxTest` for `downcast`, one of them for a moved value, which rustc refuses to compile. Also on
  Java 8. `LayoutForms` runs the native forms.

Members callable from native code: 10,885 to 10,892. No speed was measured.

### D-2026-12-16-26 — Panics: std::panic

`Panics.catchUnwind`, `resumeUnwind`, `panicAny`, `setHook` and `takeHook`, with `PanicHookInfo` and `Location` (`tools/generators/generate_panic.py`),
on the JVM.

- **A panic** is whatever Java code throws, errors of the JVM included, as for a thread (D-2026-12-16-25). `catchUnwind` gives it as
  `Err(Throwable)`.
- **The panic hook** is Java's default UncaughtExceptionHandler. So one hook hears of a panic that is caught, of one that ends a thread and of one that
  ends the program, also in a plain Java thread. A thread with a handler of its own tells that one instead.
- **A caught panic is printed**, as in Rust, unless the program sets another hook. `resumeUnwind` does not tell the hook again.
- **Location** is read from the stack trace. The methods of the library and of Java are passed over, so it is the place that called them.
- **JVM only.** In native code a panic keeps no payload. A native method that panics throws a `Panic` on the JVM, which `catchUnwind` catches there.
- **Limits:** the hook hears of a panic where it is caught, not where it starts, as Java runs nothing at a throw. A hook that throws is ignored, where
  Rust ends the program. `Location` has no column, so two places on one line are equal. `Location::file_as_c_str` waits for CStr.
- **Checked:** 25 cases, 23 of them compared with rustc. Two (a plain Java thread, and a hook
  that sets a hook, where Rust ends the program) are Java's alone.
  `RustPanicTest`, also on Java 8.

The members callable from native code are the same 10,885. No speed was measured.

### D-2026-12-16-25 — Threads: std::thread

`Threads.spawn`, `scope`, `current`, `park`, `sleep` and the others, `JoinHandle`, `ScopedJoinHandle`, `ThreadBuilder`, `ThreadScope`,
`RustThread`, `ThreadId`, `LocalKey` and `AccessError` (`tools/generators/generate_thread.py`), on the JVM.

- **Names:** java.lang has `Thread`, so Rust's is `RustThread`, and the functions of the module are in `Threads`.
- **A panic** is whatever the body throws: `join` gives it as `Err(Throwable)`. The thread's UncaughtExceptionHandler hears of it first, and
  prints it unless the program set another, as Rust's panic hook does.
- **Threads that nobody joins** do not keep the program alive, as in Rust: they are daemon threads.
- **Scopes:** `Threads.scope` returns when its threads have ended. It is a Panic if one panicked and nobody joined it.
- **Thread-local values:** `new LocalKey<>(() -> new Cell<>(1))` is what `thread_local!` writes. The values of a thread that `Threads` started end
  with it, the last one first.
- **io::Error** had no Java class; `ThreadBuilder.spawn` and `availableParallelism` gave an IOException for it. They give an `IoError` since
  D-2026-12-17-01.
- **In native code** only `sleep`, `yieldNow` and `panicking`: it starts no threads, so a program that spawns one there fails the build.
- **Limits:** `LocalKey::take` needs a Default of T, which Java cannot make. `RUST_MIN_STACK` is not read. Java's StackOverflowError is an Err, where
  Rust ends the program.
- **Checked:** 38 cases, 34 of them compared with rustc. Two with an interrupt and two that use a value which Rust
  has moved or whose scope is over, which rustc refuses to compile, are Java's alone. `RustThreadTest`, also on Java 8.

Members callable from native code: 10,882 to 10,885. No speed was measured.

### D-2026-12-16-24 — Layout, and a class as Rust's type argument

`Layout` and `LayoutError` of `core::alloc`, and `Mem.sizeOf`, `alignOf`, `sizeOfVal`, `alignOfVal`, `needsDrop` of `core::mem`
(`tools/generators/generate_layout.py`), on the JVM and in native code.

- **A class stands for a type:** Rust's `Layout::new::<i32>()` is `new Layout(int.class)`. In native code a class literal is a
  `PhantomData<i32>`, from which rustc infers the type argument; `Class<T>` is a Copy type in the table of native types. Later functions
  with a type argument can use the same.
- **On the JVM** the layouts are a table of 185 Rust types, by class name, so that no class is loaded for it. The test compares each one with
  rustc. It holds for the pinned rustc and 64 bits: Rust does not promise the layout of its library types.
- **Refused in both:** a type whose layout its Java class does not say, such as `Option<T>`, a tuple or a program's own class. Native code fails the
  build, by the trait `RjcLayout` that the types of the table alone have; the JVM throws an IllegalArgumentException.
- **Values:** `forValue` of a String, a slice or an array is the layout of what it refers to, and of a Place that of its value.
- **Compiler:** a Copy value is lent as `&` where a wrapper takes `&T` of any type; a constructor may have a type parameter of its own.
- **Limits:** `HashMapI32.class` and `Rc.class`, generic classes, work on the JVM only; their values work in both. `SystemTime` is left out, as its
  layout is another one on Windows.

Members callable from native code: 10,862 to 10,882, with two entries that only the compiler uses. No speed was measured.

### D-2026-12-16-23 — The channels of std::sync::mpsc

`Mpsc.channel` and `Mpsc.syncChannel` with `Sender`, `SyncSender`, `Receiver`, its three iterators and the five errors
(`tools/generators/generate_mpsc.py`), on the JVM.

- **How it works:** one class with a lock and two conditions, not Rust's lock-free lists. What a program sees is the same: the order
  of one sender's values, when a call waits, when the channel is closed. With the bound 0 a send ends when its value is received.
- **The end of a channel:** the JVM sees no end of a variable, so `Mem.drop` says that a sender or the receiver ends. A receiver
  waits for ever if a sender was left alone. When the receiver ends, the values left in the channel end too, as in Rust.
- **Interrupts:** Rust has none, so a wait goes on, and the thread keeps its interrupt for later.
- **Not in native code:** it starts no threads, so nobody is at the other end; such a program fails the build.
- **Limits:** a bound that Rust could not allocate is accepted here unless it is above 2^59. A value cannot be null.
- **Checked:** 29 cases, 26 of them compared with rustc. One with an interrupt and two that use a moved value, which
  rustc refuses to compile, are Java's alone. `RustMpscTest`, also on Java 8.

No speed was measured.

### D-2026-12-16-22 — No `new_` is left

Owner request, after D-2026-12-16-20.

- **`tryNew`** is Rust's `new` where that returns an `Option` or a `Result` of its own type: `NonZeroI32.tryNew(0)` is none. The signature
  translator names it, so the rule holds for types to come.
- **`new NonZeroI32(5)`** is RJC's own: a checked constructor that is a Panic for zero, as `NonZero::new(n).unwrap()` in Rust. It has no
  `@Rust` tag. The library's functions make their values with it too, so no class of the package can hold a zero by mistake.
- **`SocketAddr.of(ip, port)`** is Rust's `SocketAddr::new`: the type is an interface, which has no constructor.

Members callable from native code: 10,850 to 10,862, the new constructors.

### D-2026-12-16-21 — Instant and SystemTime

The clocks of `std::time` and `SystemTimeError` (`tools/generators/generate_time.py`), on the JVM and in native code. Members
callable from native code: 10,824 to 10,850.

- **They follow the system, as Rust's do.** On Windows a `SystemTime` counts 100 ns from 1601 on, so a finer part of a
  `Duration` is dropped and nothing is earlier; elsewhere it has i64 seconds and nanoseconds. An `Instant` has u64 seconds on
  Windows and i64 seconds elsewhere. One rule for all would give other results than native code on the same machine.
- **The clocks** are `System.nanoTime` and `java.time.Instant.now`; Java 8 reads the time in milliseconds.
- **Names:** `Instant - Instant` is `subInstant`, because a native function is found by its name and parameter count.
- **Limits:** on Windows Rust takes a difference of one tick of the counter as none. Java cannot ask for the tick, so it is
  100 ns, that of a 10 MHz counter. No `AddAssign` and `SubAssign` (write `time = time.add(d)`), as for `Duration`. An
  Instant's text is not Rust's `Debug`.
- **Checked:** 153 cases compared with rustc, 80 of them valid on Windows only (`RustTimeTest`). The rules of other systems
  were read in the source and are tested in a JVM that is told it runs on Linux (`ClockSystemsTest`); they were not compared
  with rustc on such a system. The example `TimeForms` equals plain Java over FFM and over JNI on Java 8.

No speed was measured.

### D-2026-12-16-20 — Rust's `new` is the Java constructor

Owner request. `new Mutex<>(5)`, `new HashSetI32()` and `new Ipv4Addr(...)` replace `Mutex.new_(5)` and the like. `new_` came from
`new` being a word of Java; only `Vec` had constructors before.

- **Rule:** the signature translator (`tools/rust_signature.py`) makes a constructor of every `new` that returns its own type. Its
  row in the table of native functions is `<init>`.
- **Not constructors:** `new` of `NonZero`, which returns an `Option`, and of `SocketAddr`, an interface (D-2026-12-16-22).
- **Native code:** a constructor takes what a method takes: an owned value moves into it, and a library value may be a
  parameter. A later use of the moved value fails the build, as it did.

### D-2026-12-16-19 — Once, OnceLock, Condvar and Barrier

Four types of `std::sync` with their results (`tools/generators/generate_sync.py`), on the JVM. `OnceLock` also has native
forms. Members callable from native code: 10,814 to 10,824.

- **Java names:** `std::sync::Once` is `SyncOnce`, because `core::iter::Once` has the name Once. Every Java object has the
  final methods `wait()` and `notifyAll()`, so these are `wait_` and `notifyAll_`.
- **Once** remembers a function that ended with an exception, as Rust's does after a panic. A function that starts itself
  again, or waits for itself, is a Panic; Rust leaves open what happens.
- **Condvar** keeps its own queue of sleepers. A `Condition` of java.util.concurrent needs the lock to give a notice, which
  Rust does not. A condition that ends with an exception ends its guard in a panic: the lock is free and poisoned.
- **Interrupts:** Rust has none, so a wait goes on, and the thread keeps its interrupt for later.
- **Not in native code:** `SyncOnce` (it takes a closure without a result, which has no native form), `Condvar`, `Barrier` and
  `OnceLock.wait_`. A lock lives in one call of native code, which starts no threads, so nobody could end the wait.
- **Limits:** no `wait_timeout_ms` (deprecated), no `Debug` text, no `Default`.
- **Checked:** 32 cases, of which 29 are compared with rustc's result; the other three are Java's alone: two where Rust leaves the
  result open, and the interrupt. `RustSyncTest`, `CountedHandlesTest`, and the example `OnceForms`, which equals plain Java
  over FFM and over JNI on Java 8.

No speed was measured.

### D-2026-12-16-18 — Smaller folders

Owner request. Folders with many classes are split where a smaller one makes sense; no class changed what it does, and no
member was opened for it.

- **Library** (`SUBPACKAGES` in `tools/generate_families.py`): the folder is the module in Rust's source, such as
  `alloc.collections.vec_deque`, `core.iter.adapters`, `core.iter.sources`, `core.num.nonzero`, `core.ops.range` and
  `core.slice.iter`, and `primitive.slice` and `primitive.arrays` for the slices. 253 classes moved. `alloc.vec` stays whole:
  a Vec uses fields of its IntoIter that other packages do not see.
- **Runtime:** `dev.rjc.runtime` keeps what programs use. `dev.rjc.runtime.bridge` has the way to native code with the shared
  arrays, and `dev.rjc.runtime.support` the helpers of the library. Strict source may declare no class in any of the three.
- **Examples** are in `collections`, `iterators`, `records`, `slices` and `values`; the first ones stay where CI names them.
- **Tools:** the module of each family is in `tools/generators/`; the commands did not change.
- **Clearer conditions:** a generated class of integers writes `a >= b` instead of `!(a < b)`. Classes of floats keep the
  second form, because a NaN makes both comparisons false.

### D-2026-12-16-17 — Mutex and RwLock

`Mutex`, `RwLock`, their three guards, `PoisonError` and `TryLockError` (`tools/generators/generate_lock.py`), on the JVM and in native
code. Members callable from native code: 10,775 to 10,814.

- **On the JVM** a Mutex is a `ReentrantLock` and an RwLock a `ReentrantReadWriteLock`; **in native code** they are Rust's own.
- **Guards** end with `Mem.drop`, on the thread that took the lock. The check of the Rc handles and the RefCell borrows
  (`CountedHandles`) now covers them: native code whose guard would end unseen is refused. On the JVM a guard that is left
  alone keeps the lock, also when an exception passes: use `try` and `finally` there.
- **Poison:** Rust poisons a lock whose guard ends while a panic passes. The JVM does not see that, so the program says it
  with `guard.dropPanicking()`, which is not a Rust function. In native code it ends the guard in a real unwind.
- **Locking twice on one thread:** Rust says only that the call does not return. Here it is a Panic, on the JVM and in native
  code. A lock lives in one call of native code, which starts no threads, so there the caller is the only possible holder.
- **Not Rust's functions:** `dropPanicking`, `TryLockError.isWouldBlock` and `TryLockError.poisonError` (Rust writes a `match`).
- **Limits:** a lock cannot be a field of a native object, so native code does not share one with other threads or with Java.
  Native code has no `finally`, and no `catch` around these values. No `map` of a guard (unstable in Rust), no `Debug` text, no
  `Default`, no `Condvar`.
- **Checked:** 43 cases against rustc (`RustLockTest`), among them four threads that count together; `CountedHandlesTest`;
  and the example `LockForms`, which equals plain Java over FFM and over JNI on Java 8.

No speed was measured.

### D-2026-12-16-16 — Box and Poll

`Box` of one value (`tools/generators/generate_box.py`) and `Poll` with its 7 functions (`tools/generators/generate_core.py`), on the JVM and in
native code. Members callable from native code: 10,755 to 10,775.

- **Box** is Rust's own `Box<T>` in native code. It reads and writes as an Rc and a RefMut do: `get()`, `asRef()`,
  `set()` and `asMut()`. It ends with `Mem.drop`, and ends a handle inside it.
- **Two functions that are not Rust's:** `Box.intoInner` is Rust's `*boxed`, which moves the value out
  (`Box::into_inner` is unstable). `Poll.readyValue` gives the value as an Option, where Rust writes a `match`.
- **Poll:** Rust has `map_ok` and `map_err` twice, for a Poll of a Result and for a Poll of an Option of a Result. The
  second pair is `mapOkOption` and `mapErrOption` in Java.
- **Fixed on the way:** `cmp` of an Rc, a RefCell or a tuple that holds an Option, a Result, a cell or a handle threw
  IllegalArgumentException on the JVM, where native code gave Rust's order. `RustItems.partialCompare` knows them now.
  `Mem.drop` and the clone of `Counted` now look into a ControlFlow.
- **Fixed on the way:** the generators imported a class that only a string of `@Rust` names. The signature check knows
  `From<T>` of a generic Java class.
- **Limits:** Box of a slice, a text or a trait object, `pin`, `leak`, raw pointers, uninitialized memory. `tryFold` takes
  no Poll as an answer. A Box cannot be a field of a native object. Too little memory for a new Box ends the process, as
  in Rust.
- **Checked:** 27 cases of Box (`RustBoxTest`) and 22 of Poll (`RustCoreTest`) against rustc, `CountedHandlesTest`, and the
  example `BoxForms`, which equals plain Java over FFM and over JNI on Java 8.

No speed was measured.

### D-2026-12-16-15 — RefCell and its guards

`RefCell` with 13 functions of Rust, its guards `Ref` and `RefMut`, `BorrowError` and `BorrowMutError`, on the JVM and in
native code (`tools/generators/generate_refcell.py`). Members callable from native code: 10,735 to 10,755.

- **The end of a borrow:** Rust ends a borrow with the variable of its guard. The JVM does not see that end, so a guard
  ends with `Mem.drop`. Native code refuses a guard that Rust would end by itself where a later borrow could show it:
  `CountedHandles` tracks the guards when the native sources borrow a RefCell, apart from the counts of Rc and Arc.
  So `cell.borrow().get()` in one expression is refused: keep the guard in a local.
- **Reading and writing:** a guard has `get()` and `asRef()`, as an Rc has. A RefMut also has `set`, and `asMut()`, which
  gives a Place. A refused borrow is a Panic; `tryBorrow` and `tryBorrowMut` give Rust's error.
- **Native code, for all types:**
  - `place.get()` of a value that Rust does not copy gives its own reference on: `guard.asMut().get().push(1)`, and the
    same for `Rc.makeMut`.
  - `guard.set(guard.get() + 1)` and `place.get().push(place.get().len())` evaluate the argument first, as Rust does.
  - A helper that only reads a cell or a handle takes `&T` instead of `&mut T`. Its caller may hold borrows of the
    cell, pass it twice, or pass `shared.asRef()`.
- **Limits:** `map`, `filter_map` and `map_split` of the guards (their function returns a reference to a part of the
  value), `take` (needs `Default`), raw pointers. A RefCell cannot be a field of a native object.
- **Checked:** 31 cases against rustc (`RustRefCellTest`), `CountedHandlesTest`, and the example `RefCellForms`, which
  equals plain Java over FFM and over JNI on Java 8.

No speed was measured.

### D-2026-12-16-14 — Rc, Arc and their Weak

`Rc`, `RcWeak`, `Arc` and `ArcWeak` with 22 functions of Rust for each pair, on the JVM and in native code
(`tools/generators/generate_rc.py`). Members callable from native code: 10,691 to 10,735.

- **Native code** holds Rust's own `std::rc::Rc` and `std::sync::Arc`. Rust has two types named Weak, so the Java
  names are `RcWeak` and `ArcWeak`.
- **The end of a handle:** Rust ends a handle with its variable, and a count goes down. The JVM does not see the end of
  a variable. There a handle ends with `Mem.drop`, or with a function that takes it (`tryUnwrap`, `intoInner`,
  `unwrapOrClone`). `Mem.drop` also ends the handles inside an Option, a Result, a tuple, a cell or another Rc. A use
  after the end is a Panic on the JVM and fails the build in native code.
- **New check (`CountedHandles`):** native code and the JVM must give the same result. When the native sources read a
  count (`strongCount`, `weakCount`, `tryUnwrap`, `intoInner`, `getMut`, `upgrade`), the build refuses every handle
  that Rust would end by itself where that could show: one left in a nested block, a lambda or a helper, a value used
  once and not kept, a variable that is written over, and a library function that may drop what it takes. The locals
  of the outer block of a static method that Java calls need no `Mem.drop`. The check is stricter than needed.
- **Reading the value:** `get()` copies a Copy value (Rust's `*rc`). `asRef()` lends any other value to one function that
  only reads it: `shared.asRef().len()`. The emitter now passes such a `&T` on as it is (`RustIntrinsic.lends`).
- **Changing the value:** through a `Cell` inside, or with `getMut` and `makeMut`, which give a Place. `makeMut` and
  `unwrapOrClone` need a clone: on the JVM `Counted.cloned` knows the values of the library, and is a Panic for others.
- **Threads:** on the JVM the counts of an Arc change under a lock. Native code starts no threads.
- **Fixed on the way:** a helper method can now take a `Cell`, an `OnceCell`, an `Rc` or another owned value without a
  first value. A field of such a type in a native object gave Rust that did not parse; it is now refused with the reason.
- **Fixed on the way:** `RustItems.equal` compares cells by their values, as Rust does.
- **Limits:** `downcast` (needs `dyn Any`), `pin`, raw pointers, uninitialized memory, the conversions from a slice, a
  text or a Box, and printing. A handle cannot be a field of a native object or the result of a helper. Too little
  memory for a new Rc ends the process, as in Rust.
- **Checked:** 58 cases against rustc (`RustRcTest`), `CountedHandlesTest` for what is refused and accepted, and the
  example `RcForms`, which equals plain Java over FFM and over JNI on Java 8.

No speed was measured.

### D-2026-12-16-13 — The addresses of core::net

`Ipv4Addr`, `Ipv6Addr`, `IpAddr`, `SocketAddrV4`, `SocketAddrV6`, `SocketAddr` and `AddrParseError`, on the JVM and in
native code (`tools/generators/generate_net.py`). Members callable from native code: 10,583 to 10,691.

- **Values:** the six address types are Copy in Rust, so a Java value does not change and a second variable is a copy.
  A Rust function with `&mut self` (`set_ip`, `set_port`, `set_flowinfo`, `set_scope_id`) is a static function over the
  `Place` that holds the value.
- **Enums:** `IpAddr` and `SocketAddr` are sealed interfaces with the records `V4` and `V6`. Native code cannot match on
  a record yet, so `asV4()` and `asV6()` return an Option of the variant's value. They are not Rust functions.
- **Carriers:** a u8 is a `byte`, a u16 (a port, a segment) is a `char`, a u32 is an `int`, a u128 is a `U128`.
- **Reading a text:** Rust's parser is ported (`AddrParser`). It accepts other texts than `java.net`: no host names, no
  leading zeros in an IPv4 part, and at most 15 bytes for an `Ipv4Addr`.
- **Text:** `toString()` is Rust's `Display` on the JVM; native code calls `toRustString()`.
- **From** an array is `fromOctets` and `fromSegments`; from an address and a port it is `SocketAddr.of`.
- **Limits:** the unstable functions (`is_global` and others), comparing an `IpAddr` with an `Ipv4Addr` or `Ipv6Addr`
  without a conversion, the assigning operators, `java.net.InetAddress` conversions, and `toString`, `equals`,
  `compareTo`, pattern matching and arrays of addresses in native code. Native code refuses these.
- **Checked:** 1,605 cases against rustc (`RustNetTest`), 390 of them texts read as an address; the example `NetForms`
  equals plain Java over FFM and over JNI on Java 8.
- **Tests on older JVMs:** `RustCoreTest`, `RustStrTest` and `RustNetTest` now also run on Java 8, 11 and 17
  (`rustCasesOnJava*`); the first two had been left out of that list.

No speed was measured.

### D-2026-12-16-12 — The functions of str

58 functions of `str` and the 21 iterators they return, on the JVM and in native code (`tools/generators/generate_str.py`,
`dev.rjc.runtime.support.RustText`). Members callable from native code: 10,423 to 10,583.

- **`Str`** holds the functions as static functions that take the text first, as `Char` does. A Java `String` is a
  `&str`. A function that makes a new text returns a `RustString`.
- **Positions are Rust's:** they count the bytes of UTF-8. `String.length()` and `String.indexOf` count UTF-16 units.
- **A Pattern has three forms**, because the table of Rust functions knows a Java member by its name and its number
  of parameters: `find` (a text), `findChar` (an `int` code point), `findBy` (a function of a char).
- **Iterators:** `StrChars`, `StrSplit` and the others are in `dev.rjc.rust.core.str`. The prefix tells them from the
  classes of `core::slice` and `core::char` with the same Rust name.
- **Unicode:** the case of a letter, the sigma that ends a word, white space and the escapes come from rustc's
  tables. Three tables are new in `definitions/rust-unicode.tsv`.
- **Memory:** a function that makes a text asks for its memory first, so that too little is a Panic. Rust's own
  `to_lowercase` and `to_uppercase` are called after a trial of the text's size; growth beyond that size can still abort.
- **Fixed, wrong results in native code:** a lambda with a block body that wrote an array of the method wrote a
  copy, so the method did not see it (`int[] n = {0}; ... e -> { n[0]++; ... }`). It is now the same array, and
  rustc refuses two uses at once. A lambda that returns an iterator whose own lambda reads such an array is
  refused, because that inner lambda takes a copy (`RustKernelEmitter.refuseChangedArray`).
- **Fixed:** a Rust helper was left out when only a function after it in the table called it.
- **Differences:** Rust has no search for a text from both ends (`split(",").rev()`). Native code refuses it; on the
  JVM it runs from the end, and is a Panic once both ends were used. `asBytes` copies on the JVM.
- **Not provided:** `parse` (Java cannot pass F; each type has `fromStr`), the functions of `&mut str` and of
  `Box<str>`, raw pointers, and a Pattern that is an array or a slice of chars (use `...By`).
- **Checked:** 1,150 cases over 18 texts each against rustc (`RustStrTest`); the example `TextForms` equals plain Java over
  FFM and over JNI on Java 8; a text used after its `RustString` changed fails the build.

No speed was measured.

### D-2026-12-16-11 — ControlFlow, Cell, OnceCell, and functions of core::mem, core::cmp and core::hint

33 Rust functions of types and modules that had no Java class, on the JVM and in native code
(`tools/generators/generate_core.py`). Members callable from native code: 10,388 to 10,423.

- **`ControlFlow<B, C>`** is a sealed interface with a record per variant, as `Option` is. It implements
  `dev.rjc.runtime.Try`, so `tryFold` and its relatives accept it. `break` and `continue` are Java keywords:
  the factories are `break_` and `continue_`.
- **`Cell<T>` and `OnceCell<T>`** change through a shared reference. In native code two lambdas may hold one
  cell, which a captured Java variable does not allow. `get`, `update` and `getOrInit` need a Copy type.
- **A module has no Java form.** Its functions are static functions of a class named after it: `Mem` (`swap`,
  `replace`, `drop`), `Cmp` (`min`, `max` and their `By` and `ByKey` forms), `Hint` (`blackBox`,
  `selectUnpredictable`, `spinLoop`). A `&mut` argument is a `Place`. `Mem.drop` frees a native value early.
- **Fixed in the compiler:** a call that moves one of its arguments lent every other owned value as `&mut`,
  also when the Rust function takes `&self`. `cell.set(cell.get() + 1)` was refused. The rule of
  `RustIntrinsic.shares` now holds for every call (`RustRegionSource.lentArgument`).
- **Fixed on the JVM:** `RustItems.partialCompare` ordered strings by UTF-16 units. Rust orders them by their
  UTF-8 bytes, which differs for chars above U+FFFF. `isSortedByKey` used it.
- **Differences:** `Cmp.min` and `max` order an unsigned value as the signed Java type that carries it (the
  classes `U8` to `USize` have the unsigned forms). They accept floats on the JVM, and native code refuses
  them, as Rust does. `blackBox` is no barrier on the JVM.
- **Not provided:** `Cell.take` and `mem::take` need `Default`; `Cell::from_mut` and the slices of cells are views
  of memory; `RefCell` needs a guard that ends its borrow at the end of a scope; `mem::forget` leaks.
- **Checked:** 95 cases against rustc (`RustCoreTest`); the example `CoreForms` equals plain Java over FFM and
  over JNI on Java 8; misuse (a value used after `drop`, one place given twice, a cell changed while its place
  is live) fails the build.

No speed was measured.

### D-2026-12-16-10 — a &mut to a primitive, the rest of Peekable, and try_fold with its relatives

23 Rust functions that had no Java form have one now, on the JVM and in native code. Members callable from
native code: 10,362 to 10,388.

- **`get_mut` of the 11 atomics** gives the `Place` of the value. The atomic is the receiver, so rustc refuses
  any other use while the place is live. On the JVM nothing stops another thread meanwhile, which the
  `adapted` note states.
- **`make_ascii_lowercase` and `make_ascii_uppercase` of `u8` and `char`** are static functions over the
  `Place` that holds the value, the form of `Option.take`.
- **`Peekable`**: `peekMut`, `nextIfEq`, `nextIfMap`, `nextIfMapMut`. Native code needs to turn a Java value back
  into the item (`RjcBack`) or to see the item's memory as the Java value (`RjcSlot`). An item that is a
  reference has neither, so `iter().peekable()` needs `copied()` first for all of these but `nextIfEq`.
- **`try_fold`, `try_for_each`, `try_rfold`**: Rust wraps `init` as Some or Ok when the iterator ends, by the
  result type. Java has no such type at run time, and an empty iterator gives no value to read it from. So
  `init` is given wrapped: `items.tryFold(Option.some(0), (sum, x) -> I32.checkedAdd(sum, x))`. Two functions
  named for Option and Result were rejected, because one signature serves both. `Option` and `Result`
  implement the Java interface `dev.rjc.runtime.Try`, which stands for Rust's unstable trait of that name. Native code runs
  Rust's own `try_fold`.
- **`rposition`** is on `DoubleEndedIterator`. Rust also asks for `ExactSizeIterator`: rustc refuses any other
  iterator in native code, and the JVM body panics where `size_hint` is not exact.
- **`partition`** carries its reason beside `collect` and `unzip`: the collection is chosen by the result type.
- **Checked:** against rustc for every chain of `RustIterTest`, every atomic type, every u8 and every char;
  the example `TryFolds` equals plain Java over FFM and over JNI on Java 8; misuse (two places at once, an
  atomic used or moved while its place is live) fails the build.

No speed was measured.

### D-2026-12-16-09 — the remaining functions of a slice, slices of arrays, and Place.holding

Of the 21 functions of a slice without a Java form, 19 have one now, on the JVM and in native code, for every
element type that Rust has them for. Members callable from native code:
9,988 to 10,362. `into_vec` and `element_offset` carry their reason on the slice classes.

- **`get_mut`** gives `Option<Place<T>>`, as `first_mut` does.
- **`split_off`, `split_off_first`, `split_off_last` and their `_mut` forms** have the receiver `&mut &[T]`: they
  shorten the reference itself. A view is an immutable Java object, so these are static functions over the
  `Place` that holds it, the form of `Option.take` (D-2026-12-10-06). A view with changing fields was
  rejected: a second variable would see the change in Java and not in Rust. The range is a pair of bounds, as for
  `drain`; one that is no `OneSidedRange` is a compile error in Rust and a `Panic` here.
- **`Place.holding(value)`** is Rust's `let mut v = value; &mut v`. The variable is a hidden local of the
  native method, by the mechanism of `fromUtf8Lossy` (`RustRegionSource.stores`). It also makes
  `Option.take`, `replace` and the other functions of `&mut Option` usable on a local value.
- **`&[[T; N]]` and `&mut [[T; N]]`** are the classes `ArraysI32`, `ArraysMutI32` and so on
  (`tools/generators/generate_arrays.py`). N is a field in Java. In native code the type of a local is `&[[i32; _]]` and
  rustc finds N, so arrays of two sizes cannot share a variable. `iter` gives a `ChunksExact`, which yields the
  same views in the same order as Rust's `Iter<[T; N]>`.
- **`concat` and `join`** are functions of such a slice. Rust also has them for a slice of strings or of Vecs,
  which have no Java class.
- **`select_nth_unstable`** and its two variants give the two sides and the `Place` of the element. Rust
  states no order for the sides. The JVM body sorts the slice, which is slower than Rust's selection; native
  code is Rust's own. A program that depends on the order of a side can differ between the two.
- **A reference made by a call and read at once** (`parts()._1().get()`) was refused by rustc for a generic `&T`;
  the compiler now writes the shared reborrow.
- **Limits, refused at build time:** two `getMut` places of one slice at the same time (use `splitAtMut` or
  `getDisjointMut`); N that is no compile-time constant.
- **Checked:** every function for every element type against rustc (`RustSliceTest`); the example
  `SliceArrays` equals plain Java over FFM and over JNI on Java 8; of 30 edge cases, those that build equal
  plain Java.

No speed was measured.

### D-2026-12-16-08 — every provided function has a native form: sources with a function, fromIter and extend

The 70 Java methods with a `@Rust` tag, no native row and no recorded reason have native forms. Members
callable from native code: 9,894 to 9,988, of which 24 are the second form of `fromIter` below.

- **The table cannot miss one again.** `generate_families.tagged_methods` reads the `@Rust` methods of the
  generated classes; one without a native row or a reason gets a row "no native form yet" in
  `definitions/native-exclusions.tsv`. `IntoIterator.intoIter` is the only entry: it is the method of an
  interface, and native code calls `intoIter` of the class. `SharedArray` is not generated and not covered;
  it is native by another way (`SharedSlices`).
- **`from_fn`, `once_with`, `repeat_with`, `successors`** are Rust's own and hold the lambda. Such a lambda
  borrows the vector or iterator it takes from until the source was last used, as in Rust. `successors` gives
  Rust's closure the value and not the reference, so its items are Copy.
- **`from_iter` of Vec and VecDeque.** The items pass through a Map to their Java value, which hides Rust's
  rule for an iterator that owns its buffer. A Vec, a VecDeque or the iterator that owns one therefore goes to
  `fromIter<own>`, without the Map, when the element type is the same (`RustKernelEmitter.ownBuffer`). The
  capacity then equals Rust's and the JVM's; for a Vec this was recorded as a difference before.
- **`String`** has Rust's own `extend` and `from_iter` for char, `&str` and String. An int that is no Unicode
  scalar value is a `Panic`, as on the JVM.
- **A lambda that yields a `RustString`** by several statements was refused, because its Rust type is also that
  of a Java String result; fixed in `RustRegionSource.ownText`.
- **Limits.** Refused at build time: `successors` over a String; `repeatWith` whose items are Options; a helper
  method that returns an owned Vec (as before). `extend` and `from_iter` allocate inside std, as Vec's already
  did: when memory runs out, for example with an iterator without end, the process aborts as in Rust, where the
  JVM class throws.
- **Checked:** `FunctionSources` and `Collected` equal plain Java over FFM and over JNI on Java 8. Of 35 edge
  cases, those that build equal plain Java, except the abort above.

No speed was measured.

### D-2026-12-16-07 — the last native exclusions: by_ref, flat_map, sums of Options, atomics, get_disjoint_mut

Every one of the 14 entries left in `definitions/native-exclusions.tsv` has a native form, within the
limits below. The table is now empty, but it lists only functions whose generator gives a reason. A
comparison of the `@Rust` tags with the native rows shows about 90 more Java methods without a native row
and without a recorded reason: `fromIter` and `extend` of the collections other than Vec, `start` and `end`
of the ranges, the sources that hold a function (`FromFn`, `OnceWith`, `RepeatWith`, `Successors`) and some
`RustString` functions. They come next. (The SharedArray methods in that list are native by another way,
`SharedSlices`.)

- **`Option` and `Result`: `iter`, `as_ref`.** Only with a Copy payload. Native code holds the payload
  itself, as with `copied`, so the iterator is `IntoIter`, which gives the same one item. rustc refuses a
  String payload. `into_iter` moves the value and takes any payload. The Java bodies of these functions
  failed on Java 8 (a lambda that reads `this` in an interface, IncompatibleClassChangeError); fixed.
- **`char::encode_utf16`** is Rust's own function on the caller's `&mut [u16]`.
- **`String::from_utf16`** decodes in the wrapper, with the capacity and growth of Rust's, so that a
  refused allocation is `OutOfMemoryError`. std alone can make a `FromUtf16Error`; the wrapper lets it fail
  on one lone surrogate, for which std allocates one byte.
- **`String::from_utf8_lossy`** gives the bytes themselves when they are UTF-8 (Rust's borrowed Cow). Other
  text is written to a String that the compiler declares in the calling method, one for each call
  (`RustRegionSource.textStores`). A text kept over the next run of the same call is refused (E0499).
- **`by_ref`** gives a reborrow (`RustValue.BY_REF`). Java's type of `it.byRef().take(2)` names the
  iterator and not the borrow, so the type of a local is taken from the value. The iterator can be used
  again after the last use of the borrow, as in Rust. A helper method may call it on its parameter.
- **`flat_map`** takes a lambda that yields any native IntoIterator: a range, a chain, a vector it made.
  The result type is the type of the lambda's value. Lambdas inside such a lambda take what they read by
  value (`RustRegionSource.escaping`), because they can leave with the iterator.
- **`fromIter`, `sum`, `product` of `Option` and `Result`**: Rust's GenericShunt is private, so
  `generate_option.SHUNT_NATIVE` is the same iterator with the same `next` and `size_hint`.
- **Atomics** are Rust's own types in a local of one native method. No other thread sees them: an atomic
  cannot be a parameter or a result. What threads share stays the JVM class. Rust's panic for an ordering
  it has not is Java's `Panic`. `compare_exchange_weak` is Rust's and may fail spuriously on processors
  that do so; the Java class never does.
- **`get_disjoint_mut`** of slices and of `HashMap` returns `[&mut T; N]`: a local whose elements are read by
  index or by for-each, with Java's index check. `a[i].set(a[j].get())` works. The varargs are written at
  the call, or are an array with a constant length.
- **Limits, all refused at build time:** two elements of such an array in two locals; two elements that are
  Options in one expression; a lambda inside a `flatMap` lambda that reads a vector of the method; a range
  argument that reads the length of the same vector in the call. A lambda for `forEach` whose body is a
  call with a result needs a block. (Since D-2026-12-21-20 it does not.)

No speed was measured.

### D-2026-12-16-06 — peek_mut and PeekMut::pop in native code

`peek_mut` of the ten BinaryHeap classes, and `get`, `set` and `pop` of the PeekMut, are Rust's own in
native code. Native exclusions from 25 to 14.

- They were excluded because Rust sifts the heap when the PeekMut is dropped and Java at the heap's next
  use. No program that compiles sees the difference: the PeekMut borrows the heap and has a `Drop`, so
  rustc refuses any use of the heap before the drop. Native code holds Rust's own type.
- The local of a PeekMut stands in a block of its own (or is popped) before the heap is used again, as in
  Rust; otherwise the build fails (E0502). Use after `pop` is E0382.
- **Left:** `BinaryHeapPeekMut.pop(heap.peekMut().unwrap()) + heap.len()` in one expression is refused,
  because the generated `?` keeps a temporary to the end of the statement. With a local for the popped
  value it compiles.

No speed was measured.

### D-2026-12-16-05 — Vec::splice in native code

`splice` of the twelve Vec classes calls Rust's own `Vec::splice` in native code. Native exclusions from 37
to 25. The replacement is anything that is an IntoIterator in native code: a range, a slice, a vector, an
iterator with lambdas.

- Rust replaces the range when the `Splice` is dropped. At the end of a native method that would run the
  replacement's lambdas, and their faults, outside the call that catches faults. The wrapper therefore
  takes the removed elements out and drops the Splice itself, inside the catch
  (`generate_vec.splice_row`). The Java class already works this way.
- The result owns the removed elements (`std::vec::IntoIter`) and borrows nothing: the vector can be used
  at once, as on the JVM. Rust would refuse that while the Splice lives.
- Cost: one allocation for the removed elements when the range is not empty, also when the result is not
  used. It is reserved before the vector changes; a refusal is `OutOfMemoryError`. When the vector itself
  grows, a failed allocation aborts, as in `Vec::extend`.

No speed was measured.

### D-2026-12-16-04 — A heap becomes a Vec in native code

`into_vec` and `into_sorted_vec` of the ten BinaryHeap classes are Rust's own in native code (20
functions). Native exclusions from 57 to 37. The table generator passes a collection by value when Rust's
receiver is `self` (`generate_vec.native_row`), as `intoIter` and `intoBytes` already did by rules of
their own.

- The heap's memory becomes the Vec's: nothing is allocated or copied. The JVM class copies the elements
  into a new Vec of the same capacity.
- **Difference from plain Java:** there the heap is empty after the call and can be used again. In native
  code a use after the call is rustc's E0382 and the build fails. A new heap may be assigned to the same
  local. No program gives two different answers.
- A helper method borrows its collection parameters from the caller, so it cannot use one up. The compiler
  now says so at the call; before, `intoIter` on such a parameter was rustc's E0308, "mismatched types".

No speed was measured.

### D-2026-12-16-03 — The gate: cached code for the guarantee check, runs side by side

The `RustIntegers` native test was reported at 135 s and later 171 s. Packaging the same example with the
compilers of three older commits and of today showed no regression: the same LLVM IR size (248.75 MB), and
one old compiler took 46 s and, minutes later, 62 s. The difference is the machine's. The test did have
work to save, and no check was dropped:

- The LLVM IR that rustc writes for the guarantee check was made again in every run, for one library after
  the other. It is now made for all libraries at the same time, in every build, and kept compressed in the
  library cache, which only the tests use (`NativeJarPackager.llvmIr`). Key: compiler version, checked source
  and arguments, as for a library. The guarantee report is the same from the cache and without it.
- The runs of a packaged example on the JVMs are independent and start side by side
  (`NativeExecutionTest.Checks`). All are waited for, and every failure is reported.
- The table of native types was one `Map.ofEntries` of 343 `Map.entry` calls whose types javac inferred
  together. This grew with every ported type. The generator now names the types.
- Cache files that no test run used for a week are deleted by the test task.

Times are in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md).

### D-2026-12-16-02 — Search by a key, and lambdas that run only when needed, in native code

`binary_search_by_key` of the 24 slice classes and the 12 VecDeque classes, `bool::then` and
`Ordering::then_with` are Rust's own in native code. Native exclusions from 95 to 57.

- The key searched for is passed by value and the wrapper borrows it (`&B`); Java evaluates it before the
  call, as Rust does. The lambda gets the element's Java carrier, so the key of an unsigned element is
  computed from Java's value of the same bits, on the JVM and in native code alike.
- A key is what Rust's `B: Ord` accepts: an integer, a char, a boolean, an Ordering. A float or double key
  is refused by rustc (E0277), although the Java method accepts it on the JVM, because Rust's floats are
  not Ord. `SharedSlices` (views of Java arrays) does take float keys, by `total_cmp`.
- `bool::then` and `Ordering::then_with` run the lambda only when its value is used. The lambda may change
  a collection of the method; a fault in it ends the method, as the Java exception would. A lambda that
  returns an owned value (a Vec) is refused, as for every other function.

No speed was measured.

### D-2026-12-16-01 — Set operations in native code; a function that only reads takes a shared borrow

**Set operations.** `union`, `intersection`, `difference` and `symmetric_difference` of the ten HashSet
and ten BTreeSet classes are Rust's own in native code (80 functions and the `next` and `size_hint` of
eight iterator classes). The iterator borrows both sets for one lifetime, `&'a self` and `&'a other`;
nothing is copied. Native exclusions from 175 to 95.

**Shared borrows.** Native code lent every collection as `&mut`, also to a function that takes `&self`.
rustc therefore refused what it allows in Rust: `set.len()` beside a live iterator of the set, two
iterators of one set, `a.union(a)`. The wrappers now take `&` where Rust's receiver or argument is `&`, and
the compiler lends accordingly (`RustIntrinsic.shares` reads it from the wrapper's signature;
`RustRegionSource.call`). This holds for Vec, VecDeque, BinaryHeap, the sets, the maps, LinkedList,
String, ranges and iterator lengths. One value may be passed twice to a call that only reads it. A change
while a reader lives is still refused by rustc, as E0502 where it was E0499.

**Two gaps closed on the way.**
- A helper may pass its own collection parameter on as an argument (`left.union(right)`,
  `left.append(right)`), not only as a receiver.
- A local that holds the iterator of an unsigned collection did not compile (`BTreeSetIter<Byte>` from a
  `BTreeSetU8`: declared with i8 elements, E0308). Java names only the carrier, so the element type of a
  local iterator is now left to rustc (`RustRegionSource.ELEMENT`).

**Left.** A helper method still receives each collection as `&mut`, so one collection cannot be passed
twice to a helper, also when the helper only reads. No speed was measured.

### D-2026-12-15-15 — `shrink_to` and `shrink_to_fit` report a refused allocation in native code

The 110 functions (`Vec`, `VecDeque`, `BinaryHeap`, `HashSet`, `HashMap`, `String`) had no native form,
because std reallocates inside them and aborts the process when that fails. Native code now shrinks by
functions of its own (`tools/generators/generate_shrink.py`), which throw `OutOfMemoryError` and leave the
collection as it was. Native exclusions from 285 to 175.

- **Vec, String:** `realloc` of the buffer, as std does it (raw_vec `shrink_unchecked`), so no second
  buffer is needed and shrinking works when memory is short. This is `unsafe` code: the buffer of a
  `Vec` comes from the global allocator with the layout of its capacity, and `from_raw_parts` takes the
  new one, or the old one again when `realloc` fails.
- **BinaryHeap:** the same on its buffer. Putting the buffer back compares the elements once more, O(n)
  where std does nothing, and moves none, because they are in heap order.
- **VecDeque:** its buffer as a `Vec`, which neither conversion reallocates, then laid out as std lays
  it out, because `as_slices` shows where the elements wrap.
- **HashSet, HashMap:** a new table of the size std takes, reserved first, with the same hasher.

**Difference from std, hash tables only.** std compares numbers of buckets, which are not public; here
`capacity()` decides. The two agree unless removed elements still take places in the table. Then the
table may be rebuilt at its size, which frees those places, and rarely a smaller size is not taken: in
180,000 random tables 115 ended larger than std's and none smaller. Rust promises only that the capacity
stays at least the length and the requested minimum, which holds. After a removal the JVM classes do not
follow Rust's capacity either (D-2026-12-10-14).

**Found on the way:** `VecDeque.shrinkTo` on the JVM failed with `NegativeArraySizeException` for a
minimum above `Long.MAX_VALUE` (a usize), where Rust does nothing. Fixed; rustc cases for such sizes
were added to every collection. No speed was measured.

### D-2026-12-15-14 — Small Java arrays are Rust's `[T; N]` in native code

The 84 functions `to_be_bytes`, `to_le_bytes`, `to_ne_bytes` and `from_*_bytes` of the twelve
integers and two floats had JVM bodies only, because native code had no array value (9334 members
of the table now). The missing form was added for every array of primitives, not for bytes alone.

**Form.** A local array is `[T; N]` on the stack (`NativeIr.OwnedArray` with `fixed`). It comes from
`new int[4]`, `{1, 2, 3}`, a library function or `clone()` of another such array. The Java type does
not name N, so the local is written `[i32; _]` and rustc infers it (stable since Rust 1.89; the
minimum here is 1.91). The limit is 4096 bytes, that of an inline record, because the bytes are on
the stack of the calling Java thread. A length that is not a constant is refused, except in the
earlier kernel form `new int[size]` with the entry's own parameter, which is a `Vec`.

**References.** A Java array variable is a reference, and `[T; N]` is Copy in Rust. Reading the whole
array would silently give two arrays where Java has one, and rustc would not object. The frontend
therefore refuses `b = a`, a choice between arrays, and an array as a result. It reads elements, the
length, or a borrow.

**Borrows.** `SliceU8.of(bytes)` is `&bytes` and `SliceMutI32.of(values)` is `&mut values`, so an array
reaches every function that takes a slice; `of(a, b)` gives the array a hidden local first. rustc
refuses a write that overlaps a view (E0499, E0502). A lambda borrows the arrays it reads, so a write
before a lazy iterator runs is refused also. A `byte[]` as `&[u8]` is a pointer cast
(`RustRegionSource.VIEW`, `unsafe`): the two types have one size and alignment (asserted) and every bit
pattern is a value of both. An array parameter of a helper gives a shared view only.

**For-each** over an array is an index loop with Java's order: the array once, then the length test and
the element read per round. A body that assigns another array to the same variable is refused.

**Failures.** An index outside the array throws Java's exception. `from_*_bytes` of another length is a
Panic, as on the JVM; native code has one message for every panic. Two arrays of different length in
one variable are refused by rustc (E0308). No speed was measured.

### D-2026-12-15-13 — `&mut T` results, pairs, iterators and closure states in native code

A `Place` was already Rust's `&mut T` in native code, but only map entries and closures gave one.
Every function of this kind now has a native form (477 more members of the table, 9250 in all):

- `first_mut`, `last_mut`, `split_first_mut`, `split_last_mut`, `split_at_mut`(`_checked`) and the
  `&mut [T; N]` forms of slices; `front_mut`, `back_mut`, `get_mut` of VecDeque and LinkedList;
  `BTreeMap::get_mut`; `as_slices` and `as_mut_slices` of VecDeque.
- `iter_mut` of slices (with `as_slice` and `into_slice`), VecDeque, LinkedList, both maps, Option
  and Result; `values_mut`, `range_mut`; `IntoIterator for &mut [T]`.
- `Iterator::scan`, whose closure gets the state's `&mut`.
- `Option::take`, `replace`, `insert`, `get_or_insert`(`_with`), `take_if`, `as_mut`, and
  `Result::as_mut`, on the Place that holds the value.

**Unsigned elements.** Java carries a `u32` as an `int`, so its Place is `&mut i32`. The trait
`RjcItem` turns `&mut u32` into `&mut i32` with a pointer cast, the one `unsafe` of this family. It is
sound because both types have one size and alignment (asserted when compiling, also for `usize`
and `i64`), every bit pattern is a value of both, and the old reference is given up for the new one.

**Pairs.** A tuple that holds a `&mut` is not Copy. Its accessor took the tuple by value, so only
one half could be used. `pair._0()` on a local is now the place `pair.0` (`NativeIr.Component`), and
a reference in it is reborrowed (`&mut *pair.0`): both halves are usable at once, and rustc still
refuses the same half twice (E0499).

**Helper methods** take a `Place` parameter. An exported method does not.

**Not provided.** Functions whose Rust closure gets `&Item` (`filter`, `inspect`, `peek`,
`max_by`) need a Copy item, which a `&mut` is not: rustc refuses them over `iter_mut`.
`BinaryHeap::peek_mut`: native since D-2026-12-16-06. `get_disjoint_mut`: an array of Places.

**All rows are compiled.** `everyNativeRustFunctionCompiles` gives rustc the whole table (4 s),
also the functions no example calls.

### D-2026-12-15-12 — Large sources are compiled on all processors, and the gate runs side by side

The full gate took 10 min 27 s on a machine with 16 processors that were mostly idle. Causes and
changes, with the numbers in [BENCHMARK-RESULTS](BENCHMARK-RESULTS.md):

- **rustc used one processor.** It never divides a module between code generation units, and the
  generated source was one module. A source with 512 or more exports now has its exported
  functions in 16 modules (`NativeJarPackager.inModules`). `__rjc_guard` is `#[inline]`: without
  that, every instance of the generic function was placed in one unit. Smaller sources stay one
  module; for two examples the instructions with and without `#[inline]` are the same.
- **The libraries for baseline and x86-64-v3 were linked one after the other.** They are linked at
  the same time. The guarantee analysis still reads them in order, so the report is deterministic.
- **Tests ran one at a time.** Test classes, and the methods of `NativeExecutionTest` and
  `GuaranteeTest`, run side by side: up to 6, for memory. `-PrjcTestThreads=1` restores the old way.
- **Checks waited for each other.** Gradle runs the tasks of one project in turn, so the Python
  checks are tasks of the root project; `:compiler:rjcDevCheck` and the others remain as aliases.

No test or comparison was removed.

The error types of the Rust library (`ParseIntError` and others) are Clone but not Copy. Native
code now lends them (`&mut`) instead of passing them by value, so a Result holding one can be read
twice, as in Java. Found by `Duration.tryFromSecsF64` in the TextIterators example.

### D-2026-12-15-11 — Classes for the iterators a char, a byte or a byte slice returns

26 stable members waited for "a Java class for a Rust type". Those were several different gaps;
14 of them needed only the class and are provided (`tools/generators/generate_text_iter.py`, with `scan` and
`flatten` in `generate_iter.py` and the Duration error in `generate_families.py`):

- `char::to_lowercase`, `to_uppercase`, `escape_unicode`, `escape_default`, `escape_debug`,
  `decode_utf16`; `u8::escape_ascii`; `slice::escape_ascii`, `utf8_chunks`.
- `Iterator::scan` (the closure's `&mut St` is a `Place`) and `Iterator::flatten`, a static
  function `Iterator.flatten(it)`: a default method cannot require that the item is iterable.
- `Duration::try_from_secs_f32` and `_f64` with `TryFromFloatSecsError`. `from_secs_*` uses them.
- `slice::iter_mut` and `IntoIterator for &mut [T]`: one `IterMut` class per element type, whose
  items are Places.

**Unicode.** The case mappings and the chars `escape_debug` writes by number are rustc's tables in
`definitions/rust-unicode.tsv` (runs of first, last, step, distance; the chars that map to several
apart), as for `is_alphabetic`: the JVM's tables differ by Java release. The test walks every char
through all five functions and compares one number with rustc's.

**Found by the comparison.** An exhausted `EscapeDebug` of a char that needs no escape still
displays that char in Rust (`core/src/escape.rs`, `to_char` reads `alive.end` only). The Java class
does the same.

**Native.** Rust's own iterators, with `next`, `next_back`, `len` and every adapter. `iter_mut` and
`scan` followed with D-2026-12-15-13. `size_hint` of `flatten` over
Options is looser than Rust's, which chooses a tighter one by the item's type.

**Not provided, 12 of the 26, each for another reason than a class:** `into_boxed_slice`,
`into_boxed_str`, `into_vec` (a `Box<[T]>`: an owned slice without capacity); `as_pin_ref`,
`as_pin_mut` (Pin has no meaning for a Java object, which has no address; changed by D-2026-12-20-12); `with_hasher` and
`with_capacity_and_hasher` of both hash types (the Java classes fix the hasher);
`Vec::into_flattened`, `array_windows` (arrays as elements); `Iterator::cycle`, declared missing: it needs
`Clone` of every iterator class. These are counted with their reasons by `ports --missing all`.

### D-2026-12-15-10 — Rust's const N as a compile-time constant argument

Java has no const generics. A Rust function with `const N: usize` (`first_chunk::<N>`) takes N
as its first Java argument, `long n`; the `[T; N]` it returns is a slice view of n elements. On
the JVM n may be any value. In native code the table row's wrapper is
`fn name<const N: usize>(...)` (`RustIntrinsic.constArgument()`), and the call site requires the
argument to lower to a constant (a literal or a `final` constant that javac folds) from 0 to
2^31 - 1, which it passes as `name::<4>(...)`: Rust's own function runs, monomorphized for that
N. Any other argument, and a method reference to such a function, is refused at build time; there
is no runtime-N fallback. `calledNames` reads `name::<...>(` as a call of `name`, so the wrapper is
emitted.

Provided this way: `as_array`, `first_chunk`, `last_chunk`, `split_first_chunk`,
`split_last_chunk` (native) and their `_mut` forms (JVM; an `Option<&mut [T; N]>` has no native
form yet). The rustc cases unroll N over 0, 1, 2, 3, 5, and the `_mut` cases write through the
array part. Not yet: `as_chunks`, `as_rchunks`, `as_flattened` (their `_mut` forms) and
`array_windows`, which need a slice of arrays `&[[T; N]]`.

### D-2026-12-15-09 — Slice methods of alloc and the &mut accessors

`tools/generators/generate_slice.py` gains rules for `sort`, `sort_by_key` (stable: Java's sort of objects is
stable, and Rust's `sort` of these elements cannot show its stability), `to_vec`, `repeat` (Rust's
`Vec::new()` for n = 0, exactly len × n reserved, "capacity overflow" past usize),
`to_ascii_uppercase`/`lowercase` (`[u8]`), and `first_mut`, `last_mut`, `split_first_mut`,
`split_last_mut`, whose `&mut T` is a `Place` over the element. The rustc cases read each place,
write 4 through it and print the slice after, so a place that points at the wrong element fails.
Native code calls Rust's own function for the first six; a `&mut T` result is refused natively
(no native value for a Place yet).

`rust_signature.parse` now moves a `where` bound on the function's own type parameter onto that
parameter (`where F: FnMut(&T) -> K` is `F: FnMut(&T) -> K`), which is the same in Rust; the
generated families were unchanged by it. `ports` counts a method defined in
`core/src/mem/maybe_uninit.rs` as uninitialized memory (`write_copy_of_slice`,
`write_clone_of_slice`: their element type is only `Self`), and the slice classes declare
`element_offset` missing: it compares addresses, which a Java value does not have. A panic in
native code still arrives without Rust's message (open item above), so the examples print only
the exception type.

### D-2026-12-15-08 — The last ready members, and blockers declared on the class

Generator rules add `carrying_mul_add` for the unsigned types (its carry and add take 0, 1 and the
largest value in the rustc cases), `bool::then`, `char::encode_utf16` (the families translator maps
`&mut [u16]` to `SliceMutU16`, so the result is the prefix of `dst`, as Rust's borrow is; a native
call is refused, as for any function that takes a slice), the inherent `Range::contains` and
`RangeInclusive::contains` (Rust's body calls `RangeBounds::contains`, so the one Java method
carries both ids), and the associated types `Iterator::Item`, `IntoIterator::Item` and `IntoIter`
on the interfaces whose type parameters they are.

The rest had real blockers that lived as unused tables in the generators (`NOT_PROVIDED` in
`generate_entries.py` and `generate_hash.py`), so `ports` called them ready. A class now states
them with `@Rust(missing = {"#name: reason"})`, written by its generator; `ports --missing` lists
them as waiting with that reason and `--missing all` fails on an entry that is provided or not in
the snapshot. Declared: `unwrap_or_default`, `get_or_insert_default`, `Entry::or_default`
(`T: Default` of a type parameter), `Option`/`Result` `cloned` (`T: Clone` of a type parameter;
returning the same value, as `copied` does, would alias a `Vec`), `HashMap`/`HashSet::hasher`
(`RandomState` has no Java class), `Iterator::collect` and `unzip` (the result type chooses `B`),
`char::UNICODE_VERSION` (the Unicode table file does not record its version). Ready is now 0.

### D-2026-12-15-07 — Constants of NonZero and Saturating

`STRUCT_CONSTANTS` in `generate_families.py` gives each `NonZero<T>` and `Saturating<T>` class
`BITS`, `MAX` and `MIN` where the snapshot has them stable on every target (`NonZero<unsigned>::MIN`
is 1); rules add `NonZero::abs` (the integer's `abs`: it panics on `MIN`, as `strict_abs`) and
`Saturating<unsigned>::is_power_of_two`. A `MAX`/`MIN` read in native code is a table row whose
Rust wrapper returns `<NonZero<i32>>::MAX`; `BITS` is a constant int, which javac writes where it is
read. Each constant is a case of `RustFamiliesTest` with the value rustc printed (84 members).

### D-2026-12-15-06 — Rust snapshot rows read from source where rustdoc JSON is silent

rustdoc JSON (1.94.1) leaves out alloc's inherent impls on `[T]` and `[u8]`, so the snapshot had no
`slice::sort`, `sort_by`, `sort_by_key`, `sort_by_cached_key`, `to_vec`, `repeat`, `concat`,
`join` and `to_ascii_*` and `ports` reported `@Rust("slice::sort_by")` as unknown.
`rust_snapshot.py` reads the public methods of exactly these blocks from the pinned rust-src
(`SOURCE_IMPLS`): name, stability attribute (`deprecated` kept), signature normalized as rustdoc
writes one, source line; every target. The reader fails the build if the block's opening line is not
found once, rows rustdoc lists win, and `snapshot.json` counts the rows (`fromSource`) and states
the limit. Not a general Rust parser: it covers these two blocks, and a new block needs a review.

### D-2026-12-15-05 — A choice of records

`condition ? recordA : recordB` is a record value wherever one is: a result, a local, a component of
a new record, `SharedArray.set`, a field of a native object. It is `NativeIr.Select`, whose
invariant now admits a record layout for both arms (a record of the native scope is a `Copy`
struct), written as Rust's `if c { a } else { b }`.

- **Lazy as in Java:** only the chosen arm runs, so a division by zero in the other arm does not
  fail; a fault in the condition fails before either arm (example `RecordChoices`).
- **Each arm** is any record value native code takes: a new record, an element, a local, a field, a
  native call, another choice.
- No speed claim: the choice is a branch or a select that rustc picks; nothing was measured.

### D-2026-12-15-04 — Small records come back in one register

A native method that returns a record whose primitives take at most 64 bits returns them as one
`long`: each primitive at its offset in the order of the fields, nested records flattened (a boolean
takes 1 bit, a byte 8, a short or char 16, an int or float 32, a long or double 64). The Rust
adapter `X_packed` ORs the bits of the fields; the binding takes them apart with shifts and casts
into `new Record(...)`. No thread-local, no memory: the record is the export's result register.
Wider records keep the slots of `NativeResult` (D-2026-12-14-13).

- **Every path:** static methods (scalar and shared-array exports), methods of native objects, and
  methods that may fail (the checked ABI returns the long).
- **Critical:** a packed export with primitive parameters is proven short (`RecordCall.hit`).
- **Bits are kept:** floats and doubles by `to_bits`, NaN payloads and -0.0 included; signed
  values are zero-extended in Rust and narrowed back by the cast in Java.
- **Measured** (`benchmarks/results/2026-12-15/small-records.txt`): `Hit(float, int)` 5.0-5.7 ns
  per call against 7.8-8.6 for a 16-byte record in slots and 4.5-4.8 for a float.
- **Found:** `Math.max` over two different NaNs keeps another NaN's bits in native code than on
  the JVM; Java promises only "NaN" (as for `Math.abs`, D-2026-12-14-16). The example uses one NaN.

### D-2026-12-15-03 — Searching records by a key

`binarySearchByKey(key, b -> b.speed())` on a view or an array: Rust's `binary_search_by_key`
(`core/src/slice/mod.rs` lines 3071-3077: `binary_search_by(|k| f(k).cmp(b))`), the key first as in
Rust. The JVM side is the same search loop with the key's comparison, so the index among equal
keys, the keys computed and a key that fails are Rust's.

- **Float and double keys** compare by `total_cmp`, the order `sortByKey` sorts in: a search after a
  sort by the same key finds what the sort put there, NaN and -0.0 included.
- **Records and numbers** both work; the key is a number, a char or a boolean.
- **The key searched for has the function's key type.** javac already refuses most mismatches
  (`K` has no type for `2` and a float key); one that passes is refused in native code, because the
  JVM side would fail to compare two boxes.
- **Measured** (`slice-functions.txt`, 2026-12-15): 100,000 searches in 100,000 records by a float
  field, 56-73 ns per search native against 239-268 for `Arrays.binarySearch(Particle[], probe,
  comparator)`. At 1,000,000 records both wait on memory (231-446 against 485-882).

### D-2026-12-15-02 — Rust's functions of a read-only slice

`SharedView` and `SharedArray` have `contains`, `binarySearch`, `isSorted`, `startsWith`,
`endsWith` (from an array or a view) and `partitionPoint(test)`: in native code Rust's functions of
`&[T]` (a `&mut [T]` is lent as `&[T]` for the call). A view has no other slice function: it is
read-only.

- **Equality** is Rust's `==`, which is Java's `==`: `contains(NaN)` is false, `contains(-0.0)`
  finds `0.0`. **Order** is `Ord`, and `total_cmp` for floats and doubles, so an array that
  `sortUnstable` sorted is sorted for `isSorted` and `binarySearch`.
- **`binarySearch`** returns the int of `Arrays.binarySearch`: the index, or `-(insertion point) - 1`.
  Among equal elements it returns the one Rust's search finds, which is not always the one
  `Arrays.binarySearch` finds: the JVM side runs Rust 1.94.1's loop (`core/src/slice/mod.rs`
  `binary_search_by`, lines 2970-3022: no early exit, `base = mid` unless Greater) step by step,
  so both sides return the same index. `partitionPoint` is that loop too, so the elements it tests,
  a test that fails, and its result for an array not split by the test are Rust's.
- **Records** are not compared (`contains`, `binarySearch`, `isSorted`, `startsWith`, `endsWith`):
  Rust compares them with derived traits that a Java record does not state, and a record's
  `equals` compares floats unlike `==`. `partitionPoint` takes records.
- **Measured** (`slice-functions.txt`, 2026-12-15 lines): 100,000 searches in 100,000 sorted ints
  in one call, 24-27 ns per search native against 85-90 for `Arrays.binarySearch` in a Java loop;
  `contains` of an absent value 0.05-0.08 ns per element against 0.18 (a Java loop).

### D-2026-12-15-01 — Sorting by a comparison

`SharedArray.sortBy(compare)` takes a lambda written at the call (`(a, b) -> Float.compare(a.speed(), b.speed())`,
a block lambda, several fields). `java.util.Comparator` is now a function type of native code: two
elements to an int. In native code it is Rust's `sort_by` with the lambda as a closure; the int
becomes an `Ordering` by `cmp(&0)`.

- **Stable on both sides**, so for a comparison that is a total order the result is one.
- **A comparison that fails** (a division by zero) throws the same exception and leaves the array as
  it was: Rust sorts a copy (`to_vec`) and writes it back when the sort ends; the JVM side sorts an
  `Object[]` copy. `sort_by` allocates a buffer anyway; the copy adds one pass.
- **Not a total order:** Java's contract leaves the result open, and `Arrays.sort` may throw
  `IllegalArgumentException`; Rust's `sort_by` may panic (`dev.rjc.rust.Panic`). Neither is
  promised; the order of such a sort is not compared.
- **Refused:** a comparator built at run time (`Comparator.comparing(...)`): a closure needs its
  code at the call.
- **`Float.compare`/`Double.compare` made branch-free:** the ordered integer of the bits, NaN made
  canonical first (as `floatToIntBits`), compared once. Same results (checked against this JVM by
  `JavaLibraryTest` on special values and random bits); the comparison sort went from 109-115 to
  30-33 ns per element at 100,000 (Java: 117-148).

### D-2026-12-14-16 — Sorting records by a key

`SharedArray.sortByKey(key)` takes a lambda or a method reference (`Body::speed`,
`b -> b.position().x()`) whose key is a number, a char or a boolean. In native code it is Rust's
`sort_by_cached_key` with the lambda as a Rust closure over the record (a `Copy` struct, now
admitted as a closure parameter); `Record::component` references are the component.

- **Stable, not unstable:** with equal keys an unstable sort may order different records in any
  way, and the JVM would not match Rust. Both sides sort stably, so the order is one.
- **Each key once, before anything moves:** `sort_by_cached_key` computes the keys in order first;
  the JVM side does the same. A key that fails (a division by zero) leaves the array as it was on
  both sides, and throws the same exception.
- **Float keys** sort in the order of `total_cmp`: the key becomes the integer that `total_cmp`
  compares.
- **Allocates** the keys (n pairs of key and index); on OOM Rust aborts, as for its other
  allocations in native code.
- **Found:** `Math.abs` of a NaN keeps its sign bit on Java 8 to 17 and clears it on Java 18+ (as
  Rust's `abs` does, so native code gives the Java 18+ bits everywhere). Java promises only "NaN",
  so both are allowed; a float key in total order shows the difference. The example avoids it.
- **Measured:** 100,000 records by a float field, 20-22 ns per element native against 118-150
  for `Arrays.sort(Particle[], comparingDouble(Particle::x))`.

### D-2026-12-14-15 — Rust's slice functions on shared arrays

`SharedArray` has `fill`, `reverse`, `swap`, `rotateLeft`, `rotateRight`, `copyFromSlice` (from an
array or a view), `copyWithin` and `sortUnstable`. In native code each is Rust's function on the
array's `&mut [T]` (`SharedSlices`, one generic Rust function per method, emitted only when called).
On the JVM, SharedArray does the same work through get and set.

- **Rust's rules on both sides:** where Rust panics (an index or a count out of range, lengths that
  differ) both throw `dev.rjc.rust.Panic`, before any element changes, as the generated slice
  classes do. A negative int is out of range, as Rust's `usize` of it would be.
- **Sorting:** integers, chars and booleans by `Ord`; floats and doubles by `total_cmp`
  (-NaN < -Infinity < ... < -0.0 < 0.0 < ... < NaN), with every bit kept. Equal elements have equal
  bits, so an unstable sort gives one result. Records have no order and are refused; Rust sorts them
  with `sort_unstable_by`, which needs a closure.
- **Aliasing:** an array copied onto itself is refused at build time (`copyWithin` does that).
- **Measured** (`slice-functions.txt`): sorting 100,000 ints 8.6-9.3 ns per element native against
  36-37 for `Arrays.sort(int[])`; floats 16-18 against 45-48. `fill` and `reverse` of large arrays run at
  memory speed on both; one call on 1,000 elements is too short for the timer (noisy numbers).

### D-2026-12-14-14 — Fields of another native object

Java lets a class name the private fields of another object of the class (`other.balance`). In
native code the field is the place behind the reference that holds the object: `arg0.f0` for a
parameter (`&mut S`), `local0.f0` for an object made in the method, `this.f0.f2` behind a field,
as `this.balance` is `this.f0`. Reads, assignments, compound assignments and `++` work on numbers
and records, and record components of such a field (`other.spot.x()`).

- `Lowering.objectField` names the place; `JavaScalarControlFlow.destination` decides by the form
  `x.field`, not by the lookup, because the field's element maps to this object's field.
  `ScalarFlow.validate` accepts a store to `holder.fN` when the holder is a known local.
- **Refused:** a field that holds a Rust value or another object (`other.values.len()`): use a
  method of that object, so that two places of one object are never lent at once; and a holder
  that is no local, parameter or field (`(mine ? this : other).total`).
- No cost of its own: the Rust is the same field access as for `this`.

### D-2026-12-14-13 — Records as results of native methods

A static native method and a method of a native object return a record of plain values (nested
records included), like a Rust function that returns a struct. Each thread has a small block of
native memory, `NativeResult`, one 64-bit slot per primitive of the record. The binding passes its
address and length as one more shared array of longs (`&mut [i64]`); a generated Rust function
calls the method and writes the fields with a slice pattern (`if let [slot0, slot1, ..] = out`),
which has no bounds check and no panic path; the binding builds the record from the slots.

- **No new boundary path:** to FFM and JNI the call is a call with one more shared array and no
  result, so both boundaries, checked results and exceptions work unchanged.
- **Safe across threads:** the slots belong to the thread, so nothing writes them between the call and the
  read. A method that calls Java has slots of its own for that time (D-2026-12-26-08).
- **Short calls stay short:** an export whose only array is the slots skips the vector-register
  clearing step (an atomic feature test), so the guarantee check may prove it a critical call.
  Measured before that: 10.4 ns (FFM) and 19.4 ns (JNI, Java 21); after: 7.5 ns on both.
- **A record field in a native object** (`private Position total;`) is a field of its struct; records
  are now resolved before the fields of objects are read.
- **Refused:** a record that holds a shared array as a result (the array is only lent to the call),
  and a record result in an object method that takes an older slice type.

### D-2026-12-14-12 — Shared arrays as parameters of native objects

A method of a `NativeObject` class takes `SharedArray`, `SharedView` and records (also records that
hold shared arrays), with the same rules as a static method: the binding lends each array for the
call and returns it in `finally`, inside the use of the object's handle. The export receives the
object's address, then each array as address and length, then records as their primitives
(`RustRegionSource.objectExport`); Rust sees `this: &mut S` beside `&mut [T]` and `&[T]`. An object
method passes a shared array or a record of them on to a method of an object it holds, as to a
static helper.

- **Aliasing, as in Rust:** one array twice in a call, and an object passed to its own method,
  are refused at run time (`IllegalArgumentException`), as for static methods and objects already.
  Plain Java allows both; this is the documented difference of native code.
- **Order of checks:** the object's handle is checked before the arrays are lent, so a call on a
  closed object reports the object, where plain Java would fail later on an argument.
- **Not combined:** the older slice types (`SliceI32`, ...) with objects, shared arrays or records
  in one method; the message says to use a SharedArray.
- **Cost:** a call costs what the static call costs (15-23 ns FFM, 12-23 ns JNI, up to 16
  elements); 1,000 and 10,000 elements take the same time both ways.

### D-2026-12-14-11 — java.lang.Math and friends in native code

`JavaLibrary` holds one row per static method of `Math`, `StrictMath`, `Integer`, `Long`, `Float`,
`Double`, `Short`, `Byte` and `Character` that native code may call: the Java signature and the
Rust expression. The compiler lowers a call to the row's function; a method without a row fails
the build with the reason. `JavaLibraryTest` builds every row into one native JAR and compares
it with this JVM on special values and random bits, through FFM, through FFM with the baseline
library, and through JNI on Java 21.

- **Exact rows** give the JVM's bits. Rust functions that only look alike are not used:
  `f64::max` drops a NaN, `f64::round` breaks ties away from zero, `rem_euclid` is not floorMod.
- **Exceptions** (`addExact`, `floorDiv` by zero, `toIntExact`) carry Java's message on both
  boundaries: a new fault, `Overflow`, status 6.
- **Approximate rows** (`sin`, `exp`, `pow`, ... 18 in all) have Java's special cases and stay
  within the error Java allows `Math`: measured against 160-bit results (mpmath) over 60,000
  values in ordinary and in extreme ranges. The Windows C library missed it for `expm1` (2.5 ulp),
  `cbrt` (1.7), `hypot` (1.07) and `exp` near ±1.5e-8 (1.47). `expm1` is now Rust's libm copy of
  FreeBSD's (Sun notice kept, `libm-expm1.rs`), `cbrt` and `hypot` add one exact correction step,
  `exp` handles small arguments itself. Afterwards every function measured below 1 ulp, or below
  1.25 for sinh and cosh, which Java allows 2.5. A measurement, not a proof.
- **StrictMath** promises fdlibm's exact bits; its approximate functions are refused. A later
  option: Rust's libm copies of fdlibm, after a check that they give StrictMath's bits.
- **HotSpot is wrong for `Math.pow(-0.0, -4503599627370495.5)`** (and `-Infinity` as base): it
  answers `-Infinity`, the specification and `StrictMath` say `Infinity`, on Java 17 to 26. RJC
  follows the specification.

### D-2026-12-14-10 — many readers of one shared array

`array.view()` gives a `SharedView<T>`, a Rust `&[T]`. Every thread may read it, and the array
refuses every use until the view is closed: Rust's rule of many readers or one writer, checked
when the program runs.

- A separate type, because the parameter's type says in Java what the native method may do: a
  view has no `set`, and javac refuses the attempt.
- A native call counts itself as a reader for its duration, once per parameter, and `close()`
  fails while the count is not zero. The count costs nothing measurable beside the call.
- `get` on the JVM is not counted, as that would cost more than the read. A thread that reads while
  another one closes the view gets the exception or a value that a new writer is changing. It
  never reads freed memory: from Java 22 the arena refuses, and before that an array that had a
  view is freed by the JVM, which waits for the last reader. Checking a volatile field in each
  `get` made loops five times slower and closed that gap only in part, so it was removed.
- The thread that made the view holds the array again after `close()`.
- Found here: a refused call from a thread that does not hold an array ended the loan of the
  thread that does, so that one could have passed the array twice. Only the holder ends it now.

### D-2026-12-14-09 — parts of one array for several threads, and whole records as parameters

- `split(n)` gives n views that do not overlap, as Rust's `split_at_mut` does. While one is open
  the whole array refuses every use, so two threads never reach the same element. The last
  `close()` of a part releases the whole array, which a thread then claims.
- `parallel(n, work)` does that on the common `ForkJoinPool`, as Rust's `thread::scope`: it
  returns when every part is done, also when one fails, and throws the failure of the first part
  in order. The calling thread works too, so a busy pool cannot block it.
- A part is an ordinary `SharedArray`. Native methods need no second form, and `start()` tells
  where the part begins.
- A record is a parameter of a native method. It crosses as its primitives. One that holds shared
  arrays is taken apart by the compiler: each component is a Rust parameter, so several
  `&mut [T]` from one record live side by side and no struct of pointers is built per call.
  Such a record is passed on as it is; native code does not create or store one.
- Not yet: a record as the result of a native method.

### D-2026-12-14-08 — shared arrays of numbers, and handing an array to another thread

- `SharedArray.of(float.class, n)` is a `SharedArray<Float>` and a Rust `&mut [f32]`, for
  all eight primitives. No class per primitive: the JIT removes the box if `set` unboxes
  before it checks the index. After the check an `int` write costs 1.9 instead of 0.33 ns,
  because of `Integer.valueOf`'s cache.
- `release()` gives an array up and `claim()` takes it, so one thread at a time holds it,
  as Rust's `Send` moves a value. Each access compares a plain field with the current
  thread; the atomic step happens only at the hand-over and makes the earlier writes
  visible. Between the two no thread can use the array. `close()` on a released array
  takes it first; on one that another thread holds it fails.
- Comparing two elements with `==` is refused in native code: Java compares two boxes there.

### D-2026-12-14-07 — a native object outlives every call on it

The JVM may treat an object as unreachable while one of its own methods still runs (JLS
12.6.1). The cleaner then freed the Rust value during the call: a loop of short-lived
native objects under garbage collection crashed the JVM (reproduced on Java 25). The
cleaner now watches the `NativeHandle`, which only the object refers to, and generated
code calls `NativeHandle.done()` in a `finally` after each call, for the receiver and
for every native object it was given. `done()` is a reachability fence and a store;
the store is for Java 8, which has no fence. Test:
`SharedArrayTest#aNativeObjectIsNotFreedDuringItsOwnCall`.

### D-2026-12-14-06 — shared layouts: one record, one memory, no copy

A record of the native scope is the one declaration of a layout: a `#[repr(C)]` struct
in native code, and a class generated beside the record that reads and writes the same
bytes on the JVM. rustc asserts the size and every offset that class uses.
`SharedArray.of(Body.class, n)` makes the memory; a native method takes
`SharedArray<Body>` and sees `&mut [Body]`.

- **Values, not views.** `get` returns a record and `set` replaces one, so source code
  stays ordinary Java, nothing can point into freed memory, and the JIT removes the
  record. A view object with setters was not chosen: it can outlive the array.
- **A `ByteBuffer` on every Java version.** Measured: as fast as a `MemorySegment` for
  reads and twice as fast for writing back a record (0.62 against 1.15 ns), and Java 8
  has it. From Java 22 the memory is an arena's; before, a direct buffer. JVMs differ in
  nothing else.
- **The address and the length cross as two numbers**, so both boundaries and the
  existing bindings carry a shared array without a new signature.
- **Safety.** One thread uses an array; an array is lent to one parameter at a time; a
  closed array refuses every use; the memory outlives every call (D-2026-12-14-07);
  indexes are checked on both sides with the message of a Java array. The address is
  given out only after the record class and its size are compared with what the native
  method was compiled for.
- **Limits.** Elements are records of primitives and such records; 2 GiB per array; the
  memory counts against `rjc.native.memoryBudgetBytes` (64 MB unless set). Not yet:
  read-only sharing of one array by two parameters or threads, shared arrays in native objects, `Vec` functions such as
  sorting on shared elements, layouts of several fields each in its own column.

### D-2026-12-14-05 — short methods are critical calls by proof, without an annotation

A method of primitives that is proven to have the properties of `NATIVE_CRITICAL` in
every library of the JAR is bound as a critical call if it has at most 64 instructions.
The limit is measured, and lower than the 2,000 of a declared one: past it the call
saves nothing and a garbage collection still waits ([numbers](GUARANTEES.md)). The
proof changes how a method is called, never whether it builds. `critical_calls =
"declared"` in `rjc.toml` turns it off. JNI has no such call, so nothing is examined
for a JAR with only that boundary.

### D-2026-12-14-04 — LLVM counts the loops, and a package guarantee is read

(Number 03 is on the branch `temp-template`.) A loop bound needs induction variables,
wrapping arithmetic and ranges. LLVM's scalar evolution has them, and stable rustc
runs and prints it through `-C passes`. RJC adds only the check that every cycle of
the control flow is a counted loop with one entry, and the multiplication. `indvars`
and the passes that delete loops are left out: in a trial `indvars` replaced a loop of
2^31 steps by a formula, which the shipped library need not do. Rejected: an analysis
of loops in RJC's own IR, which would see neither library code nor closures.

Found by the new tests and corrected: a guarantee in `package-info.java` was ignored
without a message, `REALTIME` did not cover loops, and a `NATIVE_CRITICAL` method that
rustc did not inline was refused for the abort that follows a panic of its callee.

### D-2026-12-14-01 — guarantees are proven on rustc's LLVM IR before optimization

`@Guarantee` could be decided on RJC's own IR with a table of facts per Rust
function, or on the code rustc makes. The table would need 8,463 facts and has no
answer for closures and generic code. The LLVM IR before optimization has every
call with its types resolved, costs one rustc run without code generation, and
follows the program that is packaged. LLVM later removes calls; RJC relies on it
not adding an allocation, a lock or a call cycle. Anything without a body is
unknown unless it is on a short list, and unknown fails a strict requirement.
[What is proven](GUARANTEES.md). The first use of a proof is the critical call of
a short method of primitives. Rejected: deriving the proof from optimized code
only, because it changes with the optimizer; it is planned as a second stage for
"the allocation was removed".

### D-2026-12-14-02 — a view of a slice compares by its elements

Resolves the known divergence of D-2026-12-11-03. `PartialEq` for `[T]` is now a
rule of the slice generator (`eq`, `ne` on both view classes), checked against
rustc. `RustItems.equal` compares views through `RustEq`, and compares the
components of `Option` and `Result`, so the iterator functions `eq` and `ne` give
Rust's result on the JVM. The `Copy` bound is dropped, so native code accepts the
comparison of mutable views. `equals` stays identity: a float slice with a NaN is
not equal to itself in Rust, which the contract of `equals` forbids.

### D-2026-12-11-03 — preserve mutable slice loans in iterator items

The existing part iterator definitions also drive native chunk and split
wrappers, including the predicates held by the mutable variants. The shared
iterator item adapter returns an `&mut [T]` with its original lifetime. An
`Option` holding that slice is owned, so extracting the slice moves it out.
Both `intoRemainder` methods move their exact-chunk iterator. Rust owns the
disjointness proof. Native fixtures exercise all ten mutable constructors,
two live chunks and their remainder, predicate faults, and compile-time
rejection of an invalidated borrow or a moved iterator.

At first iterator `eq` and `ne` required Copy Java carriers in native code, which
refused mutable views and left shared views compared by content natively and by
identity on the JVM. D-2026-12-14-02 replaced that.

### D-2026-12-11-04 — native iterator size_hint

Use one generic wrapper for the trait method and generated overrides on
iterators whose `next` already has a native form. The wrapper asks the Rust
iterator for its current bounds without advancing it and converts the two
`usize` fields to Java's existing `long` carriers. The upper bound stays
optional. Fixtures exercise the hint after advancing a mutable chunk
iterator, a filtered iterator, an infinite source, and a wide range.

### D-2026-12-11-01 — native String retain and into_bytes

Generate `retain` through the shared closure adapter. A Rust `char` becomes
the predicate's Java `int` code point. Native code uses `String::retain` and
unwinds through its drop guard if the predicate faults. The generated JVM
body commits the kept UTF-8 prefix in `finally` and propagates the exception.
Native `intoBytes` moves the String and returns its backing Vec directly. The
JVM preserves the existing behavior of copying the bytes and leaving the
receiver empty. `RustVecTest` uses rustc to check retained text and capacity,
including faults after rejecting or moving multibyte scalars. `RustVectors`
exercises both native operations and predicate faults, and `NativeExecutionTest`
requires rustc E0382 for using the moved String.

### D-2026-12-11-02 — native map key and value projections

`generate_walks` registers the owned projection iterator types and emits
moving wrappers for BTreeMap and HashMap `intoKeys` and `intoValues`. Native
code uses Rust's collection and iterator directly. Both projections infer
the key type from the moved map. The shared iterator wrappers convert items
to their Java carriers as they are yielded, so an unsigned tree still
traverses its keys in Rust's unsigned order.
`RustCollections` exercises bidirectional tree iteration, exact lengths, and
order-independent checks for hash projections. `NativeExecutionTest` requires
rustc E0382 for using the moved map.

### D-2026-12-07-05 — facts are derived, rules are the only hand-written part

For the generated library, a person writes one rule per pattern.
Signatures, availability, enum shape, native eligibility and expected
values are derived by tools from the snapshot, the Rust source and
rustc. Consequences decided here:

- Native eligibility comes from `tools/rust_effects.py` and fails closed:
  a function the scan cannot prove is JVM-only.
- A generic Rust type has one Java class per primitive instance
  (`Vec<i32>` is `VecI32`), tagged with `instance` and `part`.
- A Rust panic on the JVM is `dev.rjc.rust.Panic`.
- A Rust tuple is a `TupleN` record with boxed components; a native
  representation is undecided.
- A type name that several Rust types share is written with its full
  path in the snapshot, and the translator never matches it by short name.

Open: the native representation of `Option`, tuples, `Ordering` and
`Vec*`; replacing `RjcIntVector` in the native compiler.

### D-2026-12-08-03 — a Java lambda at a Rust library call is a Rust closure

Proposed design, implemented. Native code has no function values. A
lambda written as the argument of a Rust library function is lowered to
a Rust closure expression at that place (`NativeIr.Closure`); rustc
monomorphizes it into the callee. A method reference written there is
the closure that calls the method (amended 2026-12-08). Nothing else
that has a function type is accepted: no function in a local, a field or
a parameter. Reason: each of those needs a representation of a function
value (a type name, a lifetime, an owner), and the closure at the call
needs none.

The body is one expression or a block of statements. A fault in it unwinds to the Rust library
function that called the closure, which returns the fault (amended
2026-12-08; before, a body that may fail was rejected). The fault is the
payload of `std::panic::resume_unwind`, and `__rjc_catch`, inside which
every such function runs, returns it unchanged. Reason: Java's exception
leaves the lambda and every caller at once, and unwinding is the Rust
mechanism with that behavior; the alternative, closures that yield
`Result` with every wrapper short-circuiting, cannot stop std's own
loops (`fold`, `for_each`) at the failing item. Requirement: the native
library is built with `panic=unwind`, as `__rjc_catch` already needs.
Cost accepted: a fault in a lambda is slower than a fault outside one.

A type that contains a closure type (`Map<I, F>`) has no name. Such a
local is declared without a first value and rustc infers the type. The
compiler relies on rustc for definite assignment of these locals.

### D-2026-12-09-10 — Owned `String` (`RustString`)

Implemented 2026-12-09. Rust's `alloc::string::String` is
`dev.rjc.rust.alloc.string.RustString`, with 22 functions generated
in `tools/generators/generate_vec.py`.

- **Why a new class.** Rust's `String` owns mutable UTF-8; Java's is
  immutable UTF-16. The signature translator keeps
  `java.lang.String` for a borrowed `&str` and for a `String` that
  other functions return. A Java class named `String` would shadow
  `java.lang.String` in every file that imports it, hence the name
  `RustString`.
  - The translator maps `String` to the owned class only when the
    caller names one (`instances["String"]`). Only `String`'s own
    methods do.
  - The three functions that return an owned `String` (`new`,
    `with_capacity`, `split_off`) state this with `adapted` on
    `@Rust`. The structure check requires it.
- **JVM side.** A `byte[]` of UTF-8 with the growth rule of
  `Vec<u8>` (double, at least 8), so capacities agree with Rust.
  The fields and growth helpers come from one generator function
  (`owned_buffer`), which every `Vec` class also uses. The capacity
  functions (`len`, `capacity`, `is_empty`, `clear`, `reserve*`,
  `shrink*`) are `Vec`'s own rules, so the two cannot drift apart.
  The `Vec` classes regenerate byte for byte the same.
  - Indexes are byte offsets, and Rust's `is_char_boundary` decides
    every `insert`, `remove`, `truncate` and `split_off`.
  - A char is an `int` code point; one that is not a Unicode scalar
    value panics.
  - A `&str` argument must hold no unpaired surrogate
    (`NativeText.scalarValues`).
  - The functions: `new`, `with_capacity`, `len`, `capacity`,
    `is_empty`, `clear`, `reserve`, `reserve_exact`,
    `shrink_to_fit`, `shrink_to`, `push`, `push_str`, `insert`,
    `insert_str`, `pop`, `remove`, `truncate`, `split_off`,
    `retain`, `as_str`, `as_bytes` and `into_bytes`.
  - `into_bytes` leaves the receiver empty, as `VecU8.intoIter`
    does, because Java cannot move the receiver.
- **Verified.** 363 rustc cases, from four starting strings with
  one-, two- and four-byte chars (`"h\u00e9llo"`, `"a\U0001F600b"`).
  Each case compares the result, the text and the capacity,
  including every panic at a non-boundary index.
- **Native code.** A `RustString` local is a real Rust `String`,
  owned like `Vec`: one local, freed by Rust when the method
  returns.
  - 17 functions have native forms.
  - Each function that may allocate first reserves with
    `try_reserve`, using the same growth rule
    (`__rjc_reserve_string`). A failed allocation is then
    `OutOfMemoryError`, not a process abort.
  - `insert` and `insert_str` reserve only at a char boundary, as
    Rust does, so a panicking call leaves the capacity unchanged.
  - `split_off` reserves the tail exactly, as `Vec::split_off`
    allocates it.
  - A char argument is checked inside the catch.
- **Not native, each with a recorded reason:** `into_bytes` (consumes the receiver), `retain`
  (closure). `shrink_to_fit` and `shrink_to` are native since D-2026-12-15-15.
- **Example.** `RustVectors.text` uses `push`, `push_str`, `insert`,
  `insert_str`, `as_bytes`, `remove`, `pop`, `truncate`, `split_off`,
  `is_empty`, `clear` and `reserve` with a Java `String` argument
  (ASCII, `\u00e9`, an emoji). Over 128 calls the output is the same
  as plain Java through FFM (Java 22) and JNI (Java 8). The gate runs
  it on every boundary.
- **Not provided:**
  - `from_utf8` and `from_utf16` (their error types)
  - `from_utf16_lossy` (its capacity comes from collecting an
    iterator; not matched yet)
  - `drain`, `extend_from_within`, `replace_range` (`RangeBounds`)
  - `as_mut_str`, `try_reserve*` (`TryReserveError`)
  - `leak`, `into_boxed_str`, and the raw-parts functions (unsafe)

Totals: 5,013 functions, 5,015 members callable natively, 447,440
rustc cases.

### D-2026-12-09-22 — try_reserve, TryReserveError, the unit type as Tuple0

Implemented 2026-12-09, in `tools/generators/generate_vec_more.py` (the error class), `tools/generators/generate_deque.py`
(the shared rule body), the Vec, VecDeque, BinaryHeap, String and HashSet generators, and
`tools/rust_signature.py`.

- **`()` is `Tuple0`:** Rust's unit type is the empty tuple. It is now a generated record with one
  value, `Tuple0.UNIT`, beside `Tuple2`–`Tuple4`. The translator turns `()` inside a type into it,
  as in `Result<(), E>` → `Result<Tuple0, E>`, and states the note. A function returning `()`
  itself is still `void`.
- **`TryReserveError`:** CapacityOverflow, or AllocError with the layout that was asked for.
  Display is Rust's text (collections/mod.rs 177-186). Debug is `debug()`, with Rust's text checked
  by rustc, including `align: 4 (1 << 2)`. Rust's `kind()` and `TryReserveErrorKind` are unstable,
  so they have no Java counterpart.
- **One growth rule:** `TryReserveError.grow` is Rust's RawVec rule (raw_vec/mod.rs grow_amortized
  486-515, grow_exact 754-771, layout_array 867-873, Layout::repeat). The check order is: length plus
  additional overflows, then the layout exceeds `isize::MAX - (align - 1)`, then the allocation.
  Vec, VecDeque (it then moves the head as `reserve` does), BinaryHeap and String use the same body
  from `generate_deque.try_reserve`.
- **HashSet** follows hashbrown 0.16.1 (try_reserve 975-987, capacity_to_buckets 105-165,
  calculate_layout_for 218-237). The entry is the element, and the control groups are 16 bytes.
- **The JVM limit (default chosen, owner question open):**
  - A capacity whose layout Rust accepts but that a Java array cannot have is reported as
    AllocError with Rust's layout. That is more than `Integer.MAX_VALUE - 8` elements, or more than
    2^28 buckets for a hash table. Rust's allocator might give that memory, so Rust might answer Ok.
    This is stated as an adaptation on each function.
  - The JVM's `OutOfMemoryError` while the array grows is AllocError with the layout asked for
    (owner decision 2026-12-10: the Java heap is the allocator, and an allocator's refusal is what
    Rust reports as AllocError, raw_vec/mod.rs finish_grow 527-552). Vec, VecDeque, BinaryHeap and
    String share the one body; the hash tables allocate nothing at `try_reserve` on the JVM.
    `TryReserveOutOfMemoryTest` asks for 17 GB of `i64` (skipped on a heap that could hold it).
- **Tests:** `try_reserve` also gets sizes 2^58, 2^62, 2^63-1 and 2^64-1. These cover the overflow of
  length plus additional, an over-large layout for the wider elements, and allocations no machine
  gives (2^58 elements is at least 2^58 bytes, more than any packaged target's address space), so
  the expected AllocError is the same everywhere. 4,796 new rustc cases (598,953 in all), all equal.
- **Also added:** String `extend_from_within` and `replace_range`. For `replace_range`, Vec's Splice
  grows only when the bytes do not fit the gap. With no tail it extends from the range start;
  otherwise it reserves the rest from the old length. The tests compare the capacities.
- **Not done:** `HashMap::try_reserve`. Its AllocError layout holds the size of `(K, V)`, and the
  Java class generic in V does not know V's size. **Done since** (D-2026-12-10-03). Also not done: native forms of the new functions
  (no native TryReserveError or range yet).

### D-2026-12-09-23 — size_hint on every iterator class, by Rust's rule for its type

Implemented 2026-12-09, in `tools/generators/generate_iter.py` (the interface default, adapters, sources,
`SizeHint`), `tools/generators/generate_slice.py` (slice `Iter` and the 21 part iterators),
`tools/generators/generate_sources.py` (ranges, Vec `IntoIter`) and `tools/generators/generate_walks.py` (collection
iterators).

- **One value, one helper:** `size_hint` returns `Tuple2<Long, Option<Long>>`, Rust's
  `(usize, Option<usize>)`, with `usize::MAX` as -1. The generated `SizeHint` class (not a Rust item)
  holds Rust's unsigned `saturating_add`, `saturating_sub`, `checked_add` and `min`, and the Debug
  text the tests compare.
- **Default and overrides:** `Iterator.sizeHint()` is Rust's default `(0, None)`. Each class whose
  Rust type has its own `size_hint` overrides it with Rust's rule (file and line in the generator):
  the 18 adapters, `Rev`, 7 sources (`from_fn` has none), slice `Iter`, the part iterators,
  `Range`/`RangeInclusive` (Step::steps_between: exact, inclusive saturating and checked), Vec
  `IntoIter`, and the collection iterators.
- **Collection iterators:** each `Walk` names its kind. `exact` gives the length left. `given` is
  Rust's `ExtractIf` rule, `(0, upper)`, where the collection gives the constructor its upper
  bound: Vec `end - idx`, LinkedList `old_len - idx`, BTree the whole length, hash the items the raw
  table iterator has not visited. `rust-default` is BTree `Range`/`RangeMut`, which have none in
  Rust. `pending` is the eight set operations: Rust computes their hints from inner iterators (BTree
  Stitch/Search/Answer, hash `Chain` of `Difference`) that the Java classes do not keep. They have
  the default, which differs from Rust, and the class documentation and the tests say so.
- **Two bugs found and fixed:**
  - `FlatMap` called its outer iterator again after it gave None. Rust fuses it (flatten.rs:
    `FlattenCompat` holds `Fuse<Map<I, F>>`), so a `from_fn` source could restart.
  - The mapped `Ends.meeting` (BTreeMap `range_mut`) read both ends at construction. A walk from
    the front only lost the last entry, which the back end had taken. Both ends now read only when
    Rust's `next` would.
- **Tests:** every iterator pipeline, slice part iterator, range, `IntoIter` and collection walk
  shows `size_hint` before and after stepping. Hash walks show only the first hint, because the
  order of items differs. 11,500 new rustc cases (610,453 in all), all equal. No native form yet
  (a tuple result has none).

### D-2026-12-10-40 — extract_if native on every collection that has it

Implemented 2026-12-10: `generate_vec.EXTRACT_RESULT`, `EXTRACT_MIDDLE`, `closure_type` and the
`held` form of `closure_argument`; `generate_walks.NATIVE_EXTRACTS`.

- **Decision:** `extract_if` of Vec, LinkedList, HashSet, HashMap, BTreeSet and BTreeMap returns
  Rust's own ExtractIf, by the rule of D-2026-12-10-39: the wrapper names the closure as an `impl`
  (`std::vec::ExtractIf<'a, u32, impl FnMut(&mut u32) -> bool + 'a>`), the collection is borrowed
  `&'a mut`, and a BTree range's type is the pair of Bounds of the element. A local of an ExtractIf
  class infers every type argument (`std::vec::ExtractIf<'_, _, _>`) and starts unassigned. `next`
  of each class is native; a fault in the function ends that `next`.
- **Drop:** Rust's ExtractIf is dropped at the end of the local's scope, where Vec's moves the
  unvisited elements back and the BTree and hash forms stop; the JVM forms keep the collection whole
  after every `next`. Both leave the same elements. Natively the collection stays borrowed until the
  scope ends, so a program uses it after a closing brace (as the example does), as with a Drain.
- **Fails the build:** `NativeExecutionTest#anExtractIfUsedAfterItsVectorChangesFailsTheBuild`
  (rustc's E0499).
- **Verified by execution:** `RustCollections.extractClosures` (each collection; a Vec range that
  panics for an empty vector; u32 and u8 elements written through Places; a LinkedList stopped after
  two items; a fault inside `next`) over 5 counts × 3 seeds. Native equals plain Java. Native
  members: 8,101.

### D-2026-12-10-39 — slice iterators that hold the closure, native

Implemented 2026-12-10: `generate_slice.CLOSURE_PARTS`, the closure-part branch of
`SliceFunction.row`, `part_types` and `part_rows`.

- **Decision:** `split`, `rsplit`, `splitn`, `rsplitn`, `split_inclusive` and `chunk_by` on every
  shared and mutable slice class return Rust's own iterator. Its closure type is the wrapper's
  closure around the Java function, which Rust names only as an `impl`: the wrapper returns
  `core::slice::Split<'a, u32, impl FnMut(&u32) -> bool + 'a>` and the Java function must outlive
  the borrow (`F: ... + 'a`). A local of the iterator has type `core::slice::Split<'_, _, _>`,
  rustc infers the element and the closure. `next` of all six and `next_back` of the four that are
  double-ended (not SplitN, RSplitN) are the shared iterator rows. A fault in the Java function
  ends the `next` that called it, which is fallible.
- **Borrow:** the iterator borrows the slice for as long as it lives, as in Rust; rustc refuses a
  change to the vector meanwhile.
- **Not here:** the `_mut` forms (items are `&mut [T]`, as for `chunks_mut`), `binary_search_by_key`
  (`&B`).
- **Verified by execution:** `RustCollections.sliceSplits` (each function, from the front and the
  back, u32 elements above i32::MAX, a fault inside `next`) over 5 counts × 3 seeds. Native equals
  plain Java. Native members: 8,031.

### D-2026-12-10-38 — collection functions that take a closure, native

Implemented 2026-12-10: `generate_vec.closure_shape`, `closure_argument` and the closure branch of
`native_row`; `generate_deque.NATIVE_RESULTS` adds `Result<usize, usize>`; `resize_with` reserves
first in the Vec and VecDeque native forms. Picked from the inventory: `parameter of type F` was
the largest group of recorded reasons.

- **Decision:** one rule for every owned collection: a closure parameter is native when its Rust
  bound (`FnMut(&T) -> bool`, `FnOnce(&mut T) -> bool`, `FnMut(&K, &mut V) -> bool`,
  `FnMut() -> T`, `FnMut(&T) -> Ordering`, `FnMut(&mut T) -> K`) has a native form for each
  parameter and its result. The shape is read from the snapshot's signature, not listed by name.
  Rust's `&T` reaches the Java function as the element's carrier; `&mut T` as a `Place` of the
  carrier (`&mut i32` for a u32), copied in and written back after the call when the carrier is
  not the element type; a map's `&mut V` is passed as it is. Now native: Vec `retain`,
  `retain_mut`, `dedup_by`, `dedup_by_key`, `resize_with`, `pop_if`; VecDeque `retain`,
  `retain_mut`, `resize_with`, `pop_front_if`, `pop_back_if`, `partition_point`,
  `binary_search_by` and (by the new result) `binary_search`; `retain` of HashSet, BTreeSet,
  BinaryHeap, HashMap and BTreeMap. 216 members.
- **Allocation:** `resize_with` reserves the missing elements with `try_reserve` first, the
  amount Vec's `extend_trusted` and VecDeque's TrustedLen `spec_extend` reserve (rust-src 1.94.1
  vec/mod.rs 3051-3061, vec_deque/mod.rs 2763-2771), so a refusal is a Java error.
- **Differences from the JVM form, Rust's outcome natively:** `dedup_by_key` compares keys with
  Rust's `PartialEq` natively and `Objects.equals` on the JVM (a float key: NaN, ±0.0 differ).
  HashSet and HashMap `retain` visit elements in hashbrown's order, so a closure with effects
  sees another order than on the JVM. Neither occurs in the example.
- **Not here:** `extract_if` (its iterator holds the closure; native since D-2026-12-10-40), String `retain`
  (`FnMut(char)`), `binary_search_by_key` (`&B`), `splice` (`I`).
- **Verified by execution:** `RustCollections.collectionClosures` (u32 above i32::MAX through
  Places, u8 deque wrapped, a fault in `resize_with`'s function) over 5 counts × 3 seeds. Native
  equals plain Java. Native members: 7,877.

### D-2026-12-10-37 — map entry functions that take a closure, native

Implemented 2026-12-10: `generate_entries.NATIVE_ENTRY_CLOSURES`.

- **Decision:** `Entry::or_insert_with`, `or_insert_with_key` and `and_modify` of HashMap and
  BTreeMap are Rust's own in native code. `or_insert_with_key`'s closure gets `&K` in Rust and the
  key's carrier in Java; `and_modify`'s Java function gets `Place<V>`, which is Rust's `&mut V`
  itself (D-2026-12-10-32), so `andModify(p -> p.set(p.get() + 1))` is Rust's closure over the
  value. Every row is fallible: a fault in the closure ends the call with it.
- **Allocation:** unchanged from D-2026-12-10-32: HashMap's `entry` reserved the place first.
- **Verified by execution:** `RustCollections.entryClosures` (and_modify then or_insert_with, the
  counting idiom; or_insert_with_key on u32 keys above i32::MAX) over 5 counts × 3 seeds. Native
  equals plain Java. Native members: 7,661.

### D-2026-12-10-36 — slice functions that take a closure, native

Implemented 2026-12-10: `generate_slice.NATIVE_CLOSURES` and the closure parameters of
`SliceFunction.row`; `RustKernelEmitter.FUNCTIONS` adds `BiPredicate`.

- **Decision:** `sort_unstable_by`, `sort_unstable_by_key`, `binary_search_by`, `partition_point`,
  `is_sorted_by`, `is_sorted_by_key` and `fill_with` on every slice class are Rust's own in native
  code. Rust's closure gets `&T`; the wrapper gives the Java function the element's carrier
  (`*item as i32` for a u32), and `fill_with` turns the produced carrier back into the element.
- **Unstable sort:** the JVM form sorts stably (`Arrays.sort` of boxed values); Rust's
  `sort_unstable_by` leaves the order of elements the comparator calls equal unspecified, and may
  call the comparator a different number of times. Both meet Rust's contract. Native output equals
  the JVM's whenever the comparator ties only equal values; a program that observes the order of
  distinct tied elements or counts comparator calls sees Rust's outcome natively. A comparator
  that is not a total order may panic in Rust (1.81+) where Java's sort may throw or not.
- **Not here:** split, rsplit, splitn, split_inclusive and chunk_by (their iterator holds the
  closure) and binary_search_by_key (its `&B` parameter) keep their recorded reason.
- **Verified by execution:** `RustCollections.sliceClosures` over 5 counts × 3 seeds (u32 order
  above i32::MAX, a fault in `fill_with`'s closure). Native equals plain Java. Native members: 7,655.

### D-2026-12-10-35 — Option and Result functions that take a closure, native

Implemented 2026-12-10: `generate_option.NATIVE_CLOSURES`; `RustKernelEmitter.FUNCTIONS` adds
`Supplier` (a function of no parameters); `generate_families.native_exclusions` leaves out a member
that has a native row of its class and name.

- **Decision:** in native code, `map`, `map_or`, `map_or_else`, `and_then`, `filter`,
  `unwrap_or_else`, `is_some_and`, `is_none_or`, `ok_or_else`, `or_else` and `inspect` of Option,
  and `map`, `map_err`, `and_then`, `or_else`, `unwrap_or_else`, `is_ok_and`, `is_err_and`,
  `map_or`, `map_or_else`, `inspect` and `inspect_err` of Result, are Rust's own functions with
  the Java lambda as a Rust closure (`FnOnce` over the payload's native value). Where Rust's closure
  receives `&T` (filter, inspect, inspect_err) the payload must be Copy and is passed by value.
- **Ownership:** these consume the receiver in Rust; a Copy Option or Result is copied, an owned
  one moves, and using it again is rustc's error (fail closed, not a JVM fallback).
- **Faults:** every row is fallible: a fault in the closure (Java's `/ by zero`) ends the call with
  that fault, as the Java exception would.
- **Verified by execution:** `RustCollections.optionClosures` over 9 (a, b) pairs, one of them
  dividing by zero inside `map`. Native equals plain Java, including the fault. Native members: 7,523.

### D-2026-12-10-34 — free chain/zip native; every Java-ported function without a native row has a reason

Implemented 2026-12-10: `generate_iter.NATIVE_FREE` and `NOT_NATIVE`; `NOT_NATIVE` in
`generate_heap.py`, `generate_slice.py` and `generate_disjoint.py`, written to
`definitions/native-exclusions.tsv` by `generate_families.native_exclusions`.

- **Decision:** `core::iter::chain` and `core::iter::zip` (the free functions) are Rust's own in
  native code; both arguments move and give the same Chain/Zip types as the methods.
- **Recorded, not native yet:** `Iterator::by_ref` (a reborrowed iterator local),
  `Iterator::flat_map` (FlatMap holds the closure's IntoIterator), `Sum::sum`/`Product::product` on
  Option and Result (the Java form takes the closure Rust picks by result type), `PeekMut::pop`
  (native since D-2026-12-16-06), `into_remainder` of the `&mut` exact-chunk iterators,
  `get_disjoint_mut` on slices and HashMap (`[&mut T; N]`, N a const generic).
- **Result:** the inventory's "native row not generated, no reason recorded" group is empty: every
  function with Java is native or names why not.
- **Verified by execution:** `RustIterators.chainedAndZipped` (a vector chained with a range, two
  ranges zipped). Native equals plain Java. Native members: 7,501.

### D-2026-12-10-33 — iterator sources, RangeInclusive bounds and IntoIter views in native code

Implemented 2026-12-10: `generate_iter.NATIVE_TYPES` (Empty, Once, Repeat, RepeatN) and
`NATIVE_SOURCES`; `generate_sources.BOUND_ROWS`/`VIEW_ROWS`; `rust_inventory.native_key`. Picked
from the inventory's functions without a recorded reason.

- **Decision:** `core::iter::{empty, once, repeat, repeat_n}` make Rust's own source types in
  native code; their `next`/`next_back` are the shared iterator rows. `RangeInclusive`'s `start`,
  `end` and `into_inner` and `vec::IntoIter`'s `as_slice`/`as_mut_slice` call Rust's functions; a
  bound crosses by RjcItem, so a u32 bound above i32::MAX is the Java carrier of the same bits.
- **Inventory fix:** a constructor (Java `Class.Class`) is the table's `<init>`; `Vec::new`,
  `LinkedList::new` and `RangeInclusive::new` were reported as having no native row.
- **Verified by execution:** `RustIterators.sourcesAndBounds` over the example's counts and n
  values (repeat_n from both ends, a range consumed once before reading its bounds, an IntoIter
  advanced once). Native equals plain Java. Native members: 7,499.

### D-2026-12-10-32 — map entries and Place in native code: Rust's own Entry and &mut V

Implemented 2026-12-10: `generate_entries.NATIVE_ENTRY`, `native_types`, `native_rows`; map
results in `generate_vec.native_row` and `generate_deque.MAP_RESULTS`; HashMap's `entry` body in
`generate_hash.py`; `RustKernelEmitter.valueType` (a value holding a `&mut` is owned);
`dev.rjc.runtime.Place` staged by `NativeJarPackager.supportClasses`. Picked from the inventory's
functions without a recorded reason.

- **Decision:** the entry API of HashMap and BTreeMap is Rust's own in native code:
  - `entry` gives `Entry`, `last_entry`/`first_entry` give `Option<OccupiedEntry>`, `get_mut`
    gives `Option<&mut V>`;
  - Entry: `key`, `or_insert`, `insert_entry`;
  - OccupiedEntry: `key`, `get`, `get_mut`, `into_mut`, `insert`, `remove`, `remove_entry`;
  - VacantEntry: `key`, `into_key`, `insert`, `insert_entry`.
  An entry holds the map's `&mut`: its local has Rust's type with key and value inferred (the Java
  key is a carrier, Integer for a u32) and starts unassigned, like a Drain. A key crosses by
  RjcItem.
- **Place:** `Place<V>` is Rust's `&mut V`, read by `get` and written by `set`, reborrowed for each
  call. Its type comes from the Java type argument, which is exact for a map's V (already the
  native value type). A deque's `get_mut` stays JVM-only: an unsigned element's Java carrier would
  not be its Rust type. A value holding a `&mut` (an `Option<Place<V>>`) is owned, not Copy, so it
  is lent and moved, never copied.
- **Allocation:** hashbrown's `rustc_entry` (0.16.1 src/rustc_entry.rs 34-53) reserves one place
  before it returns a vacant entry. The native `entry` reserves that place first with
  `try_reserve`, so a failure is a Java error (D-2026-12-07), and the vacant insert then fills the
  reserved place. A BTreeMap vacant insert allocates a node and may abort (D-2026-12-10-15).
- **Found on the way:** the compiler adds the RjcItem trait only when generated code calls
  `RjcItem::java(`. A wrapper naming it only in a bound compiled in the example (which called
  other iterator functions) and failed alone. Only wrappers that call it name it now, and
  `tools/test_native_table.py` checks every row.
- **Verified by execution:** `RustCollections.entries` (counting by `or_insert` on a HashMap<i32>
  and a BTreeMap<u32>, `get_mut`, an Entry's key, `last_entry`'s insert and remove_entry; 5 counts
  × 3 seeds). Native equals plain Java over FFM and JNI on Java 8, 11, 17 and 21.
  `NativeExecutionTest#aPlaceUsedAfterItsMapChangesFailsTheBuild`: inserting into the map while a
  Place lives is rustc's E0499. Native members: 7,433.

### D-2026-12-10-31 — iterator order functions native, by Rust's order of the items; Bound::as_ref and cloned

Implemented 2026-12-10: `generate_iter.NATIVE_ITERATOR` (cmp, partialCmp, lt, le, gt, ge,
isSorted), `generate_sources.order_rows`, Bound rows in `generate_families.extra_rows`. Picked from
the inventory's list of functions without a recorded reason.

- **Decision:** `Iterator::cmp`, `partial_cmp`, `lt`, `le`, `gt`, `ge` and `is_sorted` call
  Rust's own functions on the Rust items:
  - the classes that declare them in Java (IntoIter, Range, RangeInclusive and the slice Iter of
    each element type; floats without `cmp`) name the shared wrappers;
  - both iterators are moved, as in Rust.
- **Rejected on the way:** comparing by the Java values, as `eq` does. A `u32` item is carried by
  a signed `int`, so `u32::MAX` would compare below 1. Equality does not depend on the sign;
  order does. The Java bodies already compare by the element type's Rust order, which is why they
  are declared per class.
- **Bound:** `as_ref` and `cloned` give back the value native code holds; `Bound<&T>` is
  `Bound<T>` in Java.
- **Verified by execution:** `RustIterators.compared` (vectors that differ at a chosen place or in
  length, and a `u32` pair with `u32::MAX`) and `RustCollections.helpers` (Bounds through `asRef`
  and `cloned`). Native equals plain Java over FFM and JNI on Java 8, 11, 17 and 21. Native
  members: 7,353.

### D-2026-12-10-30 — every missing native form has a recorded reason; Option and Result value functions native

Implemented 2026-12-10: `generate_families.native_exclusions` writes
`definitions/native-exclusions.tsv`; `tools/rust_inventory.py` reads it (column `native_reason`);
`generate_option.NATIVE`, `NOT_NATIVE` and `native_rows`.

- **Decision:** the reason a ported function has no native form is collected from the generators
  into one generated table, not kept in each generator only:
  - every generator member with `native_reason()` gives its reason, under the snapshot id;
  - a whole module without a native form gives one row for its id prefix (the atomics:
    `generate_atomic.JVM_ONLY`);
  - single functions give one row each (`generate_option.NOT_NATIVE`).
  The inventory then tells deliberate JVM-only functions from work not done. Of the 334 Rust
  functions provided in Java without a native row at the start, 60 are left with no recorded reason after this batch.
- **Native, picked from that list:**
  - `Option::flatten`, `Option::transpose`, `Option::unzip`, `Option<&T>::copied`;
  - `Result::transpose`, `Result::flatten`, `Result<&T, E>::copied`.
  Each is Rust's own function on the value. Native code holds `Option<&T>` as the value, which
  `copied` returns.
- **Recorded as without a native form:** the `&mut self` functions (`take`, `replace`, `insert`,
  `get_or_insert`, `as_mut`, `iter_mut`), which take the Place of an Option; and `iter`, whose
  OptionIter/ResultIter had no native type then (native since D-2026-12-16-07).
- **Verified by execution:** `RustCollections.optionShapes` over Some/None and Ok/Err of three
  values each; native equals plain Java over FFM and JNI on Java 8, 11, 17 and 21. Native
  members: 7,040.

### D-2026-12-10-29 — slice results that borrow the slice, and the part iterators, in native code

Implemented 2026-12-10 in `tools/generators/generate_slice.py` (`NATIVE_RESULTS`, `NATIVE_PARTS`,
`part_types`, `part_rows`) and `tools/generators/generate_iter.py` (`RjcItem` for `&[T]`). Picked from the
port inventory: these were provided in Java without a native row.

- **Decision:** native code calls Rust's own slice functions whose result borrows the slice, on
  every element type and on shared and mutable slices:
  - `binary_search` gives `Result<usize, usize>`, as `Result<i64, i64>`;
  - `strip_prefix`/`strip_suffix` give `Option<&[T]>`;
  - `split_first`/`split_last` give `Option<(T, &[T])>`, the element copied out.
  A wrapper with two borrowed inputs names the receiver's lifetime on its result, which
  elision cannot pick.
- **The part iterators** `Chunks`, `ChunksExact`, `RChunks`, `RChunksExact` and `Windows` are
  Rust's own in native code:
  - `next`, `next_back` and the exact forms' `remainder`;
  - their items are `&[T]`, which `RjcItem` passes to Java as the slice;
  - a local of one has the type `core::slice::X<'_, _>` (element inferred) and starts unassigned
    (they have no `Default`).
  A size of 0 panics inside Rust (`chunk size must be non-zero`), which is a Java fault, as on
  the JVM.
- **Not yet:** the closure forms (`split`, `chunk_by`, `rsplitn`, ...) and the `&mut` part
  iterators (items as places).
- **Verified by execution:** `RustCollections.sliceParts` (counts 0 to 9, probes on and between
  elements, prefixes and suffixes that match and do not) and `sliceChunks` (5 iterators × sizes
  0, 1, 2, 3, 7 × counts 0 to 9, both ends). Native equals plain Java over FFM and JNI on Java
  8, 11, 17 and 21. Native members: 6,785 → 7,033.

### D-2026-12-10-28 — native helper methods take and return Rust library values

Implemented 2026-12-10: `RustKernelEmitter.helperValue`, `helperCall` and the signature checks of
`method`; test `RustKernelEmitterTest#helpersTakeAndReturnRustLibraryValuesButReturnNoOwnedValue`.

- **Decision:** a static method that native code calls and that is no entry (a helper) may take
  and return Rust library values, besides primitives and slices, and may return nothing:
  - a Copy value (an Option of a primitive, a Bound, a tuple of them, a Utf8Error) is passed and
    returned by value: Java passes a reference to an immutable object, which has the same meaning;
  - an owned value (a Vec, a String, a collection) is a parameter only, lent as `&mut` (a helper; a
    library function that only reads takes `&` since D-2026-12-16-01): Java
    passes the reference, so the callee's changes are the caller's, as they are through the
    borrow, and rustc refuses keeping the borrow beyond the call; one value lent twice to one call
    is refused, as two `&mut` are;
  - an owned result is refused: Java may return the very object it was given, which a borrow
    cannot give back, and a fresh one would need a rule for which the evidence is not there yet.
  - a borrowed result (a `str`, a slice) is refused: its lifetime would have to be named, which
    the helper's signature does not do.
  Entries keep their boundary signature (primitives, slices, String text), since the JVM passes
  them.
- **Verified by execution:** `RustCollections.helpers`: `bound` returns a `Bound<Long>`, `fill`
  pushes into the caller's vector, `drainBack` empties it, `head` returns an `Option<Integer>`;
  over counts 0, 1, 4, 9, every bound kind and seven pairs of ends; native equals plain Java over
  FFM and JNI on Java 8, 11, 17 and 21. The unit test checks the `&mut` parameter, the by-value
  result and the refusal of an owned result.

### D-2026-12-10-27 — owned payloads in Option and Result; from_utf8 and the UTF-8 errors native

Implemented 2026-12-10: `RustKernelEmitter.valueType` (ownership and an unassigned start pass
from a type argument to the whole); the Option/Result wrappers in tools/generate_families.py
(`SumMember.wrapper`, `row`); `NATIVE_TYPES`, `NATIVE_METHODS` and `native_rows` in
tools/generators/generate_utf.py.

- **Decision:** a value whose type argument is owned is owned: `Result<RustString,
  FromUtf8Error>` is lent to a function that takes `&self` (`&mut` at first, see D-2026-12-16-01) and moved into one that
  takes `self`, never copied, as Rust does. An Option or Result wrapper for `&self` takes
  `A0: Borrow<Option<T>>` (or Result), which a Copy value passed by value and an owned one passed
  as `&mut` both satisfy, rustc inferring T from the one impl that applies (checked with a
  standalone rustc program before use); a wrapper for `self` moves its receiver (`moves`). A type
  argument with no first value (`RustValue.ASSIGNED`) leaves the whole without one.
- **Native forms:** `Utf8Error` is Rust's (Copy; its first value `from_utf8(&[0xFF])`, which
  allocates nothing) with `validUpTo` and `errorLen`; `FromUtf8Error` is owned, starts unassigned,
  with `asBytes`, `utf8Error` and `intoBytes` (which moves it). `RustString.fromUtf8` moves the
  Vec into Rust's `String::from_utf8`, which allocates nothing.
- **Kept on the JVM:** `fromUtf16`. Rust makes a FromUtf16Error only inside `from_utf16`, after
  `with_capacity` has allocated inside std (string.rs 719-722), and the type has no other public
  maker, so native code could not reserve first (D-2026-12-07).
- **Verified by execution:** `RustCollections.utf8` over 30 byte mixes, valid and broken at the
  end (a bad lead byte, a cut sequence, a bad continuation, an encoded surrogate); it reads the
  String's capacity, the error's position and length, and the bytes given back; native equals
  plain Java over FFM and JNI on Java 8, 11, 17 and 21. Every other native example still compiles
  and matches with the changed Option and Result wrappers.

### D-2026-12-10-26 — String::from_utf8, from_utf16, from_utf16_lossy and their errors

Implemented 2026-12-10: tools/generators/generate_utf.py (classes `Utf8Error`, `FromUtf8Error`,
`FromUtf16Error`; the String rules, test inputs and formats), wired into tools/generators/generate_vec.py.

- **Source (rust-src 1.94.1):** core/src/str/validations.rs 126-250 (run_utf8_validation:
  valid_up_to, error_len Some(1..=3) or None for a sequence cut by the end; the lead-byte table and
  the narrowed second-byte ranges after E0, ED, F0, F4); core/src/str/error.rs 44-124 (Utf8Error,
  derived Debug, Display); alloc/src/string.rs 388-413, 560-565, 716-727, 755-759, 2329-2340;
  core/src/char/decode.rs 43-105 (decode_utf16 and its size_hint).
- **Decision:** Java's `Utf8Error.check` is Rust's validation without the word-at-a-time ASCII
  skip, which finds the same first error. `fromUtf8` keeps the Vec's capacity, as Rust's String
  takes the Vec's buffer; Rust moves the Vec, and the Java Vec is left empty (the error owns it on
  failure, and `intoBytes` gives it back). `fromUtf16` is `with_capacity(units)` and a push per
  char; `fromUtf16Lossy` is collect's `reserve` of DecodeUtf16's lower bound, `ceil(units / 2)`,
  then a push per char, U+FFFD for each lone surrogate. Capacities therefore equal Rust's.
- **Checked against rustc:** 46 cases (22 byte sequences: valid one- to four-byte chars, a lone
  continuation, overlong, surrogate and too-large forms, F5, sequences cut by the end, a bad
  continuation at each position; 12 unit sequences: pairs, lone leading and trailing surrogates
  at each place), comparing Display, Debug, valid_up_to, error_len, as_bytes and the returned
  bytes' capacity.
- **Native:** `fromUtf16Lossy` (a `&[u16]` parameter now passes as Rust's slice): the same steps,
  each push's growth reserved first by String::push's rule, so an allocation failure is a Java
  error (D-2026-12-07). `fromUtf8` and `fromUtf16` wait for native forms of their error types.
  `RustCollections.utf16` over 30 unit mixes: native equals plain Java over FFM and JNI on Java 8,
  11, 17 and 21, capacities included.
- **from_utf8_lossy, ported the same day:** Rust's `Cow<'_, str>` is a Java String here (the
  translator's instance `Cow<str>`): borrowed when the bytes are UTF-8 and owned otherwise, either
  is the same text, and Java cannot tell them apart. The body walks Utf8Chunks' steps (string.rs
  619-645): the valid text, then U+FFFD for error_len bytes, or for the rest when the input ends
  inside a sequence; `Utf8Error.check` gained a start offset for it. 22 more rustc cases agree.
  JVM-only: a Cow, borrowed or owned, has no native form.

### D-2026-12-10-25 — String::replace_range in native code, reserving Splice's growth first

Implemented 2026-12-10: `STRING_NATIVE_BODIES["replace_range"]` in tools/generators/generate_vec.py.

- **Source (rust-src 1.94.1):** `replace_range` checks `slice::range` and both char boundaries
  (string.rs 2080-2089), then `as_mut_vec().splice(range, replace_with.bytes())` (2091). Splice's
  drop (vec/splice.rs) grows once: with no tail, `extend` of the bytes, which are TrustedLen
  (core/src/str/iter.rs 404), reserves their exact count at the length cut to the range start;
  otherwise it fills the gap and `move_tail` reserves the bytes beyond it at the old length
  (splice.rs 126-130, `buf.reserve(tail_start + tail_len, additional)`); the `collect` after it is
  then empty and allocates nothing.
- **Decision:** both are Vec's amortized reserve, whose result depends on the length plus the
  additional count only. The wrapper reserves first at the old length, asking
  `(start + bytes) - length` more when the range reaches the end and `bytes - gap` otherwise, so the
  capacity Rust needs is there and Splice grows nothing; a refusal is Java's OutOfMemory or Panic
  (D-2026-12-07). Where `__rjc_range` or a boundary refuses the range, nothing is reserved and Rust
  panics. Then Rust's own `replace_range` runs.
- **Verified by execution:** `RustCollections.replaceText` with a one-byte, an empty and a longer
  replacement, every bound kind and seven pairs of ends, over texts of one-, two- and three-byte
  chars; it reads the capacity after the call, so a different growth would show. Native equals
  plain Java (whose rule the rustc cases check) over FFM and JNI on Java 8, 11, 17 and 21.

### D-2026-12-10-24 — Vec::drain in native code

Implemented 2026-12-10: a `std::vec::Drain` alternative in `ITERATOR_RESULT` (tools/generators/generate_vec.py)
and `VecDrain` in `NATIVE_DRAINS` (tools/generators/generate_walks.py).

- **Decision:** `drain` of every Vec element type is Rust's own, by the rules of D-2026-12-10-21
  (index range as long Bounds; Rust's panic for a refused range) and D-2026-12-10-22 (the Drain is
  dropped at the end of its Java block, where Rust moves the tail back; the Java class has moved
  it at once, and nothing can read the vector in between). `VecDrain` is native with `next`,
  `next_back` and `len`.
- **String::drain, ported the same day:** Java `RustString.drain` and the class `StringDrain`
  (tools/generators/generate_vec.py `string_drain_class`): slice::range, then both ends must be char
  boundaries (string.rs 1985-1987), the chars as int code points from both ends, `size_hint` that
  of Chars from the bytes left (core/src/str/iter.rs 100-106) and `as_str`. 64 cases from rustc
  (four texts with one-, two- and four-byte chars, sixteen bound pairs) agree with Java. Native:
  `std::string::Drain<'_>`, `next`/`next_back` through `RjcItem`, which now carries a char as
  Java's int; `as_str` is not native (its &str borrows the Drain, which the wrapper cannot name
  under elision). `RustCollections.drainText` checks it for every bound pair, with ends inside
  a char; native equals plain Java over FFM and JNI on Java 8, 11, 17 and 21.
- **Verified by execution:** `RustCollections.ranges` drains a `VecI32` in a block for every bound
  pair, then reads its length, capacity and elements; native equals plain Java over FFM and JNI
  on Java 8, 11, 17 and 21. 15 rows; 6,774 in all.

### D-2026-12-10-23 — into_iter of the collections in native code

Implemented 2026-12-10: `NATIVE_INTO`, `into_rows` and `INTO_WRAPPER` in tools/generators/generate_walks.py.

- **Decision:** `intoIter()` of VecDeque, BinaryHeap, BTreeSet, HashSet, LinkedList, BTreeMap and
  HashMap (every element type) is Rust's `IntoIterator::into_iter`, one generic wrapper
  `__rjc_collection_into_iter<C: IntoIterator>(a0: C) -> C::IntoIter`, whose row moves the
  receiver (as Vec's intoIter, generate_sources.py). The local that held the collection is moved
  out: rustc refuses a later use, as Rust does. The IntoIter types are native, with `next`,
  `next_back` (all but the hash ones) and `len`; a local of one starts unassigned
  (`RustValue.ASSIGNED`), since only a collection makes one. Items are owned values, read across
  through `RjcItem` (u64 as Java's long, a map's (K, V) as a Tuple2).
- **Order:** a BinaryHeap's IntoIter yields its internal vector order (binary_heap/mod.rs
  `IntoIter` wraps `vec::IntoIter`), which the Java class reproduces; the example also sums it
  order-free. A hash collection's order is unspecified, so only order-free sums of it are used.
- **Verified by execution:** `RustCollections.consume` over all seven collections (both ends, len
  during the walk); native equals plain Java over FFM and JNI on Java 8, 11, 17 and 21. 93 rows;
  6,759 in all.

### D-2026-12-10-22 — a Java block's locals are declared in its Rust block

Implemented 2026-12-10: `ScalarFlow.Scope` carries the locals of its block;
`JavaScalarControlFlow.simple` lowers a Java block to a scope that declares them, and an
expression statement's ignored value to a scope of its own; `RustRegionSource.declare`.

- **Decision:** the native Rust of a method declares a local in the block where Java declares it,
  not at the top of the function, and an ignored result (`set.drain();`) in a block around its
  statement. Rust drops a value at the end of the block that declares it, so native code drops it
  where the same Rust program would: a Drain removes the rest of its range and releases its
  collection at the end of its Java block, and an ignored Drain at once. The method's own block
  and a `for` loop's initializer stay the function's. Labels of these scopes are negative, apart
  from the labels that breaks name.
- **Replaces the limit of D-2026-12-10-21:** using a collection after a Drain's block is native
  now. Using it while the Drain's block is still open is refused by rustc, as Rust refuses it.
- **Checked:** `NativeSemanticCoverageTest#declaresTheLocalsOfAJavaBlockInItsRustBlock` (placement,
  and the IR refuses a scope that declares a local twice); `RustCollections.ranges` uses the deque
  after its drained block, `drains` uses each collection after its block and after an ignored
  `drain()`; native equals plain Java over FFM and JNI on Java 8, 11, 17 and 21. Every native
  example still compiles and matches.

### D-2026-12-10-21 — range and drain iterators in native code

Implemented 2026-12-10: `NATIVE_DRAINS` and the Range entries of `NATIVE_WALKS`
(tools/generators/generate_walks.py); `ITERATOR_RESULT` widened and a `RangeBounds<K>` parameter in
`native_row` (tools/generators/generate_vec.py); `NativeIr.RustValue.ASSIGNED`.

- **Decision:** `VecDeque::range` and `drain`, `BTreeSet::range`, `BTreeMap::range`,
  `BinaryHeap::drain`, `HashSet::drain` and `HashMap::drain` call Rust's own functions, and their
  iterators (`Range`, `Drain`) are Rust's types in native code, with the class's own `next`,
  `next_back` (double-ended ones) and `len` (exact ones). A range of keys is a
  `Tuple2<Bound<K>, Bound<K>>` in Java and `(Bound<K>, Bound<K>)` in Rust, a `RangeBounds<K>`
  whose K rustc infers from the element. The index ranges of a VecDeque take the long bounds of
  D-2026-12-10-19. Rust panics where it refuses a range (vec_deque `slice::range`; btree
  `range_search`: start after end, or equal excluded bounds), and native code ends with that Panic,
  as the Java classes do.
- **A type without a first value:** a Drain has no `Default`; only a borrow of a collection makes
  one. Its table entry's initial value is `RustValue.ASSIGNED`, so a local of it is declared
  without a value, and rustc checks it is assigned before use (javac checks the same of the Java
  local).
- **Stated limit (fail-closed):** native locals are declared at the top of the function, and a
  Drain has a destructor, so its borrow of the collection lasts to the end of the function. Native
  code that uses the collection after draining it is refused by rustc's borrow checker, and the
  build fails; the JVM class allows it. Ending the borrow at the Java local's last use (dropping
  the Drain there, as Rust drops it at the end of its scope) is the follow-up.
- **Not yet:** `into_iter` (consumes the collection: the receiver must be moved, which the
  `@Override` trait method of the class does not mark yet), `range_mut`, `IterMut` (items are
  Places), `Vec::drain`/`String::drain` (Vec's walks are generated elsewhere).
- **Verified by execution:** `RustCollections.ranges` (counts 0, 1, 4, 9; every pair of bound
  kinds; seven pairs of ends, including refused ones) and `drains`; native equals plain Java over
  FFM and JNI on Java 8, 11, 17 and 21. 6,666 rows.

### D-2026-12-10-20 — collection iterators in native code: Rust's own Iter, Keys and Values

Implemented 2026-12-10: `NATIVE_WALKS`, `native_types` and `native_rows` in tools/generators/generate_walks.py;
`ITERATOR_RESULT` in `native_row` (tools/generators/generate_vec.py).

- **Decision:** inside native code `VecDequeIter<Integer>` is `std::collections::vec_deque::Iter<'_, i32>`,
  and likewise the `Iter` of BinaryHeap, BTreeSet, HashSet and LinkedList, and the `Iter`, `Keys`
  and `Values` of BTreeMap and HashMap: the Java class's type arguments are the Rust type's (T, or
  K and V, which the map iterator classes keep even where the item is only one of them). `iter()` of each
  collection returns it, borrowing the collection through the wrapper's `&mut` parameter, so rustc
  refuses a change to the collection while the iterator is used. The class's own `next`,
  `next_back` (double-ended ones) and `len` have rows; the Iterator interface's rows serve the
  rest (`count`, `skip`, `last`, ...), with items `&T` read as T and `(&K, &V)` as a Tuple2 through `RjcItem`. A local starts as the
  iterator's `Default` (stable 1.70-1.83).
- **Stated difference:** a HashSet's order is unspecified; native code iterates hashbrown's real
  table, which may order differently from the JVM class, as two Rust programs may.
- **Not yet:** `IntoIter`, `Drain`, `Range`, `IterMut` (items are Places).
- **Verified by execution:** `RustCollections.iterate` over the five collections (both ends, len
  during the walk, `count`, `skip`; the HashSet by sum and count only) and `iterateMaps` (BTreeMap
  pairs from both ends, keys().last(), values().count(); HashMap by order-free sums); native equals
  plain Java over FFM and JNI on Java 8, 11, 17 and 21. 143 rows; 6,578 in all.

### D-2026-12-10-19 — ranges in native code: Bound and tuples are native values, extend_from_within

Implemented 2026-12-10: native type `Bound` and rows for its variants and for the tuple
constructors (tools/generate_families.py `extra_rows`), a `RangeBounds<usize>` parameter in
`native_row` and the String row (tools/generators/generate_vec.py), `__rjc_range` in `RustRegionSource`,
generic constructor arguments in `RustKernelEmitter.rustLibrary`.

- **Decision:** a Java range argument, `Tuple2<Bound<Long>, Bound<Long>>` (D-2026-12-09-21), is in
  native code `(Bound<i64>, Bound<i64>)`; the wrapper maps each value to usize (a negative long is
  the same 64 bits, as on the JVM, where the long is read unsigned) and passes the pair, which is a
  `RangeBounds<usize>`. `Bound.included/excluded/unbounded` are Rust's variants and
  `new Tuple2<>(a, b)` is the tuple expression `(a, b)`. The compiler now lowers a constructor whose
  parameter is a type variable: the argument's attributed type is the parameter's, and javac's type
  of the `new` expression is the result (`Tuple2<Bound<Long>, Bound<Long>>`).
- **extend_from_within (Vec of every element type, String):** Rust checks the range with
  `slice::range` (a panic for an end past the length, a start after the end, or an overflowing
  bound) and then reserves its length (vec/mod.rs 3466-3478; String also asserts both ends are char
  boundaries, string.rs 1147-1157). `__rjc_range` repeats those refusals, so the wrapper reserves
  first only where Rust reaches its reserve, then calls Rust's own function, which panics where
  Rust panics. 13 wrappers; 6,435 in all.
- **Not yet native:** `drain` and `range` (they return iterators), String `replace_range` (Vec's
  Splice grows inside std by a rule not yet reproduced before the call), a native helper method
  that takes or returns a library value (only primitives cross a native method's signature).
- **Verified by execution:** `RustCollections.within` for counts 0, 1, 4, 9, every pair of bound
  kinds and seven pairs of ends (including a start after the end, an end past the length and -1),
  on `VecI32` and a `RustString` with two-byte chars; native equals plain Java over FFM and JNI on
  Java 8, 11, 17 and 21.

### D-2026-12-10-18 — TryReserveError native: try_reserve on every collection in native code

Implemented 2026-12-10: native type `TryReserveError` (tools/generate_families.py NATIVE_TYPES),
`TRY_RESERVE_RESULT` in `native_row` and the String row (tools/generators/generate_vec.py), a Vec `NativeForm`
for the members of tools/generators/generate_vec_more.py.

- **Decision:** in native code `TryReserveError` is `std::collections::TryReserveError`, a "copy"
  local as `ParseIntError` is: Clone but not Copy, so rustc refuses a second use of a moved error
  (fail closed). `try_reserve` and `try_reserve_exact` of Vec, VecDeque, BinaryHeap and String, and
  `try_reserve` of HashSet and HashMap, are Rust's own: they are the fallible allocation, so
  nothing is reserved before them. 90 wrappers; 6,415 in all.
- **Observable natively:** `isOk`/`isErr` and the other Result functions. The error's kind is
  unstable in Rust (`kind()`, `TryReserveErrorKind`), so native code cannot tell CapacityOverflow
  from AllocError, as Rust code cannot.
- **Stated difference:** the JVM refuses a capacity a Java array cannot have (about 2^31
  elements) as AllocError, where a native allocator may give it. The example therefore uses sizes
  both refuse: 2^60 i32 (2^62 bytes, AllocError) and 2^62 or 2^64-1 (CapacityOverflow).
- **Verified by execution:** `RustCollections.tryReserve` on all six collections at 0, 1, 5, 30,
  2^60, 2^62 and 2^64-1, comparing refusals and every capacity after; native equals plain Java
  over FFM and JNI on Java 8, 11, 17 and 21.

### D-2026-12-10-17 — HashMap and BTreeMap native: the value is the Java type argument, bound by Copy

Implemented 2026-12-10: `NativeForm.valued` (tools/generators/generate_deque.py), `native_row(..., valued)`
(tools/generators/generate_vec.py), forms in `tools/generators/generate_hash.py` and `tools/generators/generate_btree.py`.

- **Decision:** inside native code `HashMapI64<Integer>` is `std::collections::HashMap<i64, i32>`
  and `BTreeMapI32<Long>` is `std::collections::BTreeMap<i32, i64>`: the native type table entry is
  `HashMap<i64, {0}>`, where `{0}` is the native type of the Java type argument, as for `Option`.
  The wrappers are generic in `V: Copy`, and rustc infers V at each call. Copy because a Java
  value is shared, not moved: only a value whose copy is the same value can be a native map value;
  rustc refuses any other at the call (fail closed).
- **Functions:** HashMap 13 per key type (`new`, `with_capacity`, `capacity`, `len`, `is_empty`,
  `clear`, `reserve`, `insert`, `get`, `get_key_value`, `contains_key`, `remove`, `remove_entry`);
  BTreeMap 16 (`new`, `len`, `is_empty`, `clear`, `insert`, `get`, `get_key_value`,
  `contains_key`, `remove`, `remove_entry`, `first_key_value`, `last_key_value`, `pop_first`,
  `pop_last`, `append`, `split_off`). 290 wrappers; 6,325 in all. A borrowed `(&K, &V)` result is
  copied into the `Tuple2` the Java method returns.
- **Allocation:** HashMap reserves before an absent insert as HashSet does (D-2026-12-10-14);
  BTreeMap may abort as BTreeSet (D-2026-12-10-15).
- **Stated difference:** hashbrown's smallest capacities depend on the entry size (3, 7 or 14 for
  entries of 4 bytes or more, 2-3 bytes, 1 byte at group width 16). The JVM class lays a Java value
  out as a pointer (D-2026-12-10-03), so its entry is always 4 bytes or more; natively the entry is
  the real `(K, V)`, so a `HashMap<u8, bool>` (2 bytes) starts at a larger capacity there, which is
  what Rust gives that type.
- **Not native:** `get_mut` (a Place), closures, iterators, entries, `try_reserve`. Shrinking is native since D-2026-12-15-15.
- **Verified by execution:** `RustCollections.map` (`HashMapI64<Integer>`: insert returning the old
  value, capacities under several `with_capacity`, `reserve` and capacity overflow, then
  `get_key_value`, `remove`, `remove_entry`, `contains_key`, `get`) and `orderedMap`
  (`BTreeMapI32<Long>`: first/last, `split_off`, `append`, `pop_first`, `get`, `remove`); native
  equals plain Java over FFM and JNI on Java 8, 11, 17 and 21. The JVM classes equal rustc in
  `RustHashMapTest` and `RustBTreeMapTest`.

### D-2026-12-10-16 — compile-time constant fields are constants in native code

Implemented 2026-12-10 in `RustKernelEmitter.scalar`.

- **Rule:** a field read (`Double.NaN`, `Integer.MAX_VALUE`, `Thread.MAX_PRIORITY`, a String
  constant) whose element is a static final field with a compile-time constant value (JLS 4.12.4,
  13.1; `VariableElement.getConstantValue()` from javac's attribution) is the IR `Constant` of the
  field's type, or `Text` for a String. javac itself folds such a read into the reading class, so no
  class is initialized and no Java code runs; native code doing the same keeps Java's meaning.
  Floats keep their bits (`f64::from_bits`), so NaN and -0.0 are exact.
- **Still refused:** a static final field without a constant value (`java.io.File.separatorChar`,
  set when its class initializes), and any other field read; native kernel classes still declare
  no fields of their own.
- **Tests:** `RustKernelEmitterTest.foldsCompileTimeConstantFieldsAndRejectsOtherFields`;
  `RustCollections.list` reads `Double.NaN` natively (FFM and JNI, Java 8 to 21).

### D-2026-12-10-15 — BTreeSet and LinkedList native; their node allocation may abort, as in Rust

Owner decision 2026-12-10, answering D-2026-12-10-14: native forms of BTreeSet, BTreeMap and
LinkedList may abort the process when an allocation fails, as plain Rust does. This is an
exception to D-2026-12-07 ("an allocation failure must not abort the JVM") for collections whose
node allocation inside std has no fallible form; every collection that has `try_reserve` still
reserves first. Implemented in `tools/generators/generate_btree.py` and `tools/generators/generate_linked.py` (one
`NativeForm` each, no reservation).

- **Native:** `BTreeSetI32` is `std::collections::BTreeSet<i32>` (19 functions per key type:
  `new`, `len`, `is_empty`, `clear`, `insert`, `replace`, `contains`, `get`, `remove`, `take`,
  `first`, `last`, `pop_first`, `pop_last`, `append`, `split_off`, `is_disjoint`, `is_subset`,
  `is_superset`); `LinkedListF64` is `std::collections::LinkedList<f64>` (13 per element type:
  `new`, `len`, `is_empty`, `clear`, `front`, `back`, `push_front`, `push_back`, `pop_front`,
  `pop_back`, `contains`, `append`, `split_off`). 346 wrappers; 6,035 in all.
- **On the JVM** the same failure stays `OutOfMemoryError`: JVM code keeps Java's outcome.
- **Not native:** BTreeMap (its V needs a native value type), closures, iterators, Places.
- **Verified by execution:** `RustCollections.ordered` (i32 keys: insert with repeats, first/last,
  split_off at a key, subset/disjoint, append, pops, take, replace, remove), `orderedBytes` (u8
  order) and `list` (f64: NaN never contained, -0.0 equals 0.0, split_off past the end panics,
  append, pops); native equals plain Java over FFM and JNI on Java 8, 11, 17 and 21. The JVM
  classes equal rustc in `RustBTreeSetTest` and `RustLinkedTest`.
- **Gap found:** the native compiler refused `Double.NaN` ("unsupported primitive expression"): a
  JDK compile-time constant field, which javac folds, had no native form. **Fixed** in
  D-2026-12-10-16.

### D-2026-12-10-14 — HashSet of primitives native; BTree and LinkedList blocked by node allocation

Implemented 2026-12-10, `tools/generators/generate_hash.py` (a `NativeForm` for `std::collections::HashSet`);
`native_row` takes `&Q` and a shared borrow of another collection of the same type.

- **Decision:** inside native code `HashSetI64` is `std::collections::HashSet<i64>` with
  `RandomState`, owned as a Vec is. 16 functions per key type (160 in all): `new`,
  `with_capacity`, `capacity`, `len`, `is_empty`, `clear`, `reserve`, `insert`, `replace`,
  `contains`, `get`, `remove`, `take`, `is_disjoint`, `is_subset`, `is_superset`. Another set
  passed as `&HashSet` is lent from its `&mut` local as `&*`.
- **Allocation (hashbrown 0.16.1 src/raw/mod.rs, insert):** hashbrown reserves one slot inside
  std when the slot found is EMPTY and `growth_left` is 0. The wrapper calls `try_reserve(1)`
  before an insert or replace of an absent value: with growth left that is a no-op, without it is
  the same `reserve_rehash(1)` Rust makes. One stated difference: after removals Rust may reuse a
  DELETED slot without reserving, where `try_reserve(1)` may resize; Rust leaves that capacity
  unspecified and the JVM class already differs there (`CONTENTS_ONLY`). `with_capacity` is an
  empty set and `try_reserve(n)`, which reaches the same bucket count.
- **Blocked, exactly:** BTreeSet, BTreeMap and LinkedList allocate a node inside std on insert
  and push, with no fallible form (no `try_insert`, `try_push_back`), and stable Rust cannot turn an
  allocation failure into an error: `std::alloc::set_alloc_error_hook` (`alloc_error_hook`) and
  `-Zoom=panic` are unstable. D-2026-12-07's rule (an allocation failure must not abort the JVM)
  therefore leaves them JVM-only. Unblocked by: a stable alloc-error hook, a fallible node API, or
  an owner decision to accept the abort for these types (**taken 2026-12-10, D-2026-12-10-15**).
  HashMap waits for a native value type V.
- **Verified by execution:** the example (renamed `RustCollections`, it now holds the VecDeque,
  BinaryHeap and HashSet methods) inserts with repeats under several `with_capacity` values,
  `reserve` and capacity overflow, compares capacities before any removal, then `remove`, `take`,
  `get`, `replace` and the three comparisons for `i64` and `u64` keys; native equals plain Java.
  The JVM class equals rustc in `RustHashSetTest`. 5,689 native wrappers (was 5,529).

### D-2026-12-10-13 — VecDeque and BinaryHeap of primitives are Rust's own in native code

Implemented 2026-12-10: `NativeForm` in `tools/generators/generate_deque.py` (one per collection path, used by
every collection generator that subclasses its Member), `native_row` and `native_reason` in
`tools/generators/generate_vec.py` (shared with Vec), `__rjc_reserved` in `RustRegionSource`.

- **Decision:** inside native code `VecDequeI32` is `std::collections::VecDeque<i32>` and
  `BinaryHeapI32` is `std::collections::BinaryHeap<i32>`, owned locals as a `Vec` is
  (D-2026-12-07 Vec form): the functions are Rust's own, called through generated wrappers that
  take the collection as `&mut`. A collection whose path has no `NativeForm` stays JVM-only, and its
  methods say so in the native table's reasons.
- **Allocation:** a function that grows inside std, where a failed allocation aborts the process,
  first calls `try_reserve`/`try_reserve_exact` by the rule the function grows by, and
  `__rjc_reserved` turns a refusal into Rust's capacity-overflow panic or out of memory, as
  `__rjc_reserve` does for Vec. rust-src 1.94.1 alloc/src/collections: VecDeque `grow` is
  `grow_one` (amortized, as `try_reserve(1)` when full), `reserve`/`reserve_exact` are RawVec's,
  `resize` extends by `repeat_n` (TrustedLen: one `reserve`), `append` reserves `other.len()`;
  BinaryHeap `push` is `Vec::push`, and `append` (binary_heap/mod.rs 938-946) swaps the heaps when
  self is the shorter, so the reservation is made on the longer one. `with_capacity` and
  `split_off` allocate their collection inside std, so the wrapper makes it empty, reserves
  exactly (`with_capacity_in` is exact) and fills it.
- **Not native** (`shrink_to`/`shrink_to_fit` are since D-2026-12-15-15, the heap's `into_vec` since D-2026-12-16-04): `try_reserve*`
  (`TryReserveError` has no native form), closures, iterators, `Place` results (`get_mut`,
  `front_mut`), `as_slices` (a tuple of slices), `binary_search` (`Result<usize, usize>`), and
  BinaryHeap `into_vec`/`into_sorted_vec` (they consume the heap; the JVM class keeps its
  storage, which `mem::take` would not).
- **Verified by execution:** `RustCollections` (example, hand-written; renamed `RustCollections` in D-2026-12-10-14) runs pushes at both ends with
  wrap-around, insert/remove/swap_remove, rotate, make_contiguous and sort, split_off/append,
  reserve with capacity overflow, `u8` and `u16` elements, heap order through `as_slice`, pop
  order and `append` capacities; the native run equals the plain Java run over FFM and JNI on
  Java 8, 11, 17 and 21. The JVM classes equal rustc in `RustDequeTest` and `RustHeapTest`, so
  the native run is compared with Rust's values through them. 466 more native wrappers
  (5,063 → 5,529), all compiled by rustc with `-D warnings`.

### D-2026-12-10-12 — get_disjoint_mut: a const-generic array is a Java array

Implemented 2026-12-10, in `tools/generators/generate_disjoint.py` (members inserted by the slice, hash and
source generators).

- **Source:** rust-src 1.94.1 core/src/slice/mod.rs 4998 (`get_disjoint_mut`), 5470-5487 (checks in
  index order: IndexOutOfBounds for the index, then OverlappingIndices against each earlier one),
  5505-5521 (`GetDisjointMutError`, Display), 5567-5605 (`GetDisjointMutIndex` for usize,
  Range<usize>, RangeInclusive<usize>: a Range overlaps when `start < other.end && other.start <
  end`, so an empty range inside another overlaps it). hashbrown 0.16.1 raw/mod.rs 1313-1330: all
  keys are looked up first; two present keys in one bucket panic "duplicate keys found"; repeated
  absent keys give None each time.
- **Decision:** Rust's `[I; N]` argument is a Java varargs array and its `[&mut T; N]` result a Java
  array; N is the array's length. That is the rule for const-generic arrays of this kind (the
  `ports --reach` item "const generic parameters"). An element is a Place (D-2026-12-09-20), a range
  a `SliceMut*` view. The three index types are overloads of one Java name, each tagged with its
  instance (`::<usize>`, `::<Range<usize>>`, `::<RangeInclusive<usize>>`). HashMap gives
  `Option<Place<V>>[]`. `GetDisjointMutError` is a Java enum (native since D-2026-12-16-07; Rust's is Clone, not
  Copy). Ranges got Rust's accessors: Range's public fields `start`/`end` as methods,
  RangeInclusive `start`, `end`, `into_inner`; `exhausted()` (not Rust) gives the slice an
  exhausted inclusive range selects, as Rust's SliceIndex does.
- **Not added:** the `unsafe` `get_disjoint_unchecked_mut` of both; `RangeInclusive::contains`.
- **Tests:** `RustDisjointTest`, 360 rustc cases: every element type with usize, Range and
  RangeInclusive indices (results, view lengths and the slice after writing through every view),
  every integer key type of HashMap (Some/None, the panic, the map after the writes), into_inner of
  an exhausted range. All equal. 619,420 rustc cases.

### D-2026-12-10-11 — Tags of per-instance classes: the instance tells them apart; implementations of every generated class

Implemented 2026-12-10, in `tools/rust_ports.py` (`analyse`, `declaration`) and
`tools/generate_families.py` (`tag_implementations`, `instance_impls`).

- **Found:** 626 tags were reported "tagged more than once": the class of each instance
  (`RangeI16` for `Range<i16>`, `IntoIterI32`), its members, and trait functions told apart only
  by `instance` (`Shl<i8>`, `TryFrom<usize>`, `Extend<char>`). The tags were right; the check keyed
  a tag by item and part only. A second fault: the scanner ended a declaration at the first comma,
  also inside type arguments, so `static Result<I128, TryFromIntError> tryFromIsize(...)` was read
  as a field named `I128` (107 such ports; `RUST-PORTS.md` named members `Short`, `Integer`).
- **Decision:** a tag is keyed by item, part, its own instance and the instance of its class: one
  Rust item may be provided once per instance. The scanner counts `<`/`>` depth. Then one pass over
  all generated classes (`tag_implementations`, run before layout) adds the implementations each
  class shows in Java: the iterator interfaces it implements, ExactSizeIterator where a member is
  tagged with its `len`, TrustedLen where it overrides `trustedLen()`. Each shown trait must have a
  Rust row for the class's type and instance, or generation fails; rows for other instances do not
  count (`ExactSizeIterator for Range<i32>` exists, for `Range<i64>` not; `RangeI64` has no `len`
  and claims none). Nothing is claimed from behaviour alone (FusedIterator, Clone, Debug).
- **Members:** a member tagged with a trait function (`Extend::extend`, `Shl::shl`,
  `PartialEq::eq`, ...) provides the implementation row of its trait arguments: its `instance`
  (`Extend<&str>`, `Shl<i8>`, lifetimes ignored) or, without one, the row whose trait has no
  arguments or only type parameters (`Extend<T>`, not `Extend<&'a T>`). These rows are claimed only
  where they match exactly; none is required. Primitive classes are included; a slice class
  stands for `&slice` or `&mut slice` by its part.
- **Consequences in the ports tool:** the owner of a member is its class's type tag, not an
  implementation listed after it (`structure`, `trait_reach`). With the declaration fix, 52 methods
  were compared for the first time; 51 differed only by the allocator parameter `A`, which the
  translator now drops (`A: Allocator` has no Java counterpart: one global allocator), and
  `String::from_iter` of `char` now states that a Rust char is an int code point.
- **Measured:** tag problems 626 → 0; implementation rows provided 285 → 1394; items provided
  3212 → 4321; structure gate 0 unstated differences.
- **Tests:** `test_rust_ports`: a comma inside type arguments, per-instance and per-trait-argument
  tags without problems, `instance_impls` on Range, `trait_rows` on Vec, String and i32.

### D-2026-12-10-10 — Trait implementations tagged on the class, from the snapshot

Implemented 2026-12-10, in `tools/generate_families.py` (`impl_ids`, `rust_tag`), used by
`generate_walks.py`, `generate_iter.py` and the Option/Result classes.

- **Question:** `ports --missing X --impls` listed every trait implementation as missing, even
  where the Java class provides it (Iterator of every iterator class); no `@Rust("impl ...")` tag
  existed (research ledger, "Tooling gaps noticed").
- **Decision:** a class's `@Rust` lists its Rust type first, then the implementation rows of that
  type it provides, by their exact snapshot ids (`impl core::iter::Iterator for
  core::option::Iter<'a, A>`). The generator takes the ids from the snapshot, never writes them by
  hand. A trait the Java class provides by construction (Iterator; DoubleEndedIterator where it has
  `next_back`; ExactSizeIterator where it has `len`) must have a row, or generation fails: drift
  between Java and Rust is caught. Traits that follow from behaviour are tagged where Rust has a
  row: FusedIterator (Ends-based classes and the sources stay exhausted; an adapter is fused when
  its inner iterator is, under the same condition as Rust's impl), TrustedLen and
  TrustedRandomAccess where the Java tests of those names say so. Option and Result: IntoIterator,
  FromIterator, Sum, Product. Clone, Debug and the comparison traits are not claimed.
- **Measured:** 285 implementation rows provided, 0 tag problems; walks, sources, adapters, Rev,
  Option, Result.
- **Not yet:** per-element classes (VecI32, VecDequeI32, ...) share one Rust type, so their tags
  need parts first; their type tags already report "tagged more than once".
- **Test:** `test_rust_ports.SnapshotTest.test_implementation_tags_come_from_the_snapshot_and_fail_on_drift`.
  `rust_ports.translator` skips the impl values of a class tag (they name no class for a type);
  the first verification run found that `TraitReachTest` failed without this.

### D-2026-12-10-09 — FromIterator, Sum and Product of Option and Result: GenericShunt, the collector passed in

Implemented 2026-12-10, in `tools/generators/generate_option.py`.

- **Source (rust-src 1.94.1):** `core/src/option.rs` 2643 and `core/src/result.rs` 2111
  (`FromIterator`), `core/src/iter/traits/accum.rs` 200-320 (`Sum`, `Product`): all six are
  `iter::try_process(iter, f)`. `core/src/iter/adapters/mod.rs` 144-229: `try_process` hands `f` a
  private `GenericShunt` that yields the payloads, stores the first `None`/`Err` as the residual and
  then ends; its `size_hint` is `(0, Some(0))` once a residual is stored, else `(0, upper)`; it is
  `SourceIter` and `InPlaceIterable` when its inner iterator is.
- **Decision:** one generated Java class `GenericShunt<T, R>` (in `dev.rjc.rust.core.iter`, beside
  the adapters; no `@Rust` tag, the Rust type is private) with Rust's `next`, `size_hint` and the
  in-place forwarding (`inPlaceSource`). Java does not choose a `FromIterator`, `Sum` or `Product`
  by the result type, so the caller passes `f`: `Option.fromIter(iter, VecI32::fromIter)`,
  `Result.sum(iter, s -> s.fold(0, Integer::sum))`. Six static functions, tagged with the trait
  function and part `Option<V>`, `Option<T>`, `Result<V, E>`, `Result<T, E>`.
- **Tests:** 29 rustc cases: items pulled (the stop at the first `None`/`Err`), the result, and for
  collect the Vec's capacity, which shows Vec's `from_iter` saw the shunt's `size_hint` (4 for 3
  items, 8 for 5) and that a Vec's own IntoIter under the shunt is collected in place (capacity
  10 kept). All equal. 619,060 rustc cases.
- **Open:** the Java `Iterator` has no `collect`/`sum`/`product` naming a target type; these
  functions are the entry points. The `impl` rows stay unmarked until `@Rust("impl ...")` tags exist.

### D-2026-12-10-08 — Option and Result iterators: `iter`, `iter_mut`, `into_iter`

Implemented 2026-12-10, in `tools/generators/generate_walks.py` (six `Walk` rows) and `tools/generators/generate_option.py`.

- **Source (rust-src 1.94.1):** `core/src/option.rs` 1438 (`iter`), 1459 (`iter_mut`), 2284
  (`into_iter`), 2476-2600 (`Iter`, `IterMut`, `IntoIter` over the private `Item`, each
  DoubleEndedIterator, ExactSizeIterator, FusedIterator and TrustedLen); `core/src/result.rs` 1939,
  1975-2104 (the same three types over `self.ok()`).
- **Decision:** the six types are walks like the collection iterators (D-2026-12-09-19): one
  generic class over `Ends.indexed` of length 0 or 1, double-ended, of known length, TrustedLen.
  `iter` and `into_iter` are default methods; `iter_mut` is a static function over the Place
  (D-2026-12-10-06) and yields a Place that writes a new `Some`/`Ok` into it. Option and Result now
  extend the Java `IntoIterator` (field `Sum.supertypes` in the generator); `into_iter` is tagged
  `core::iter::IntoIterator::into_iter` with part `Option<T>` / `Result<T, E>` (new `Member.part`).
  Rust moves the value into the iterator; the Java record is immutable and stays as it was.
- **Not added:** `as_slice`/`as_mut_slice` (no slice of a generic element type yet), `as_deref*`
  (no Deref), Pin forms, `unwrap_or_default`/`get_or_insert_default` (no Default), `cloned` (no
  Clone), the unchecked `unsafe fn`s. `FromIterator`, `Sum`, `Product` of Option and Result (Rust's
  `try_process` over a GenericShunt): D-2026-12-10-09. The trait
  implementation rows of the new types stay unmarked: no `@Rust("impl ...")` tag exists yet.
- **Tests:** `RustOptionTest`, 30 new rustc cases (len, size_hint before and after the first step,
  both steps, from each end; for `iter_mut` the value left after writing through every item); all
  equal. Option missing 13 → 11, Result 9 → 7. 619,031 rustc cases.

### D-2026-12-10-07 — Faster porting loop: cached and parallel rustc, case tables, `rjc_dev.py quick`

Implemented 2026-12-10, owner request ("make it fast").

- **Measured before:** regeneration without rustc 7 s, with rustc 2 min 9 s (16 programs
  compiled one after another, none cached; the iterator program alone 52 s);
  `rjcVerifyLocal` 3 to 5 min. A family took 3 to 6 regenerations and 1 or 2 full verifications.
- **Decision:** keep the rustc comparison for every family (a failure is cheap to find while the
  batch is small) and make it cheap instead of postponing it. (1) Each program's output is cached
  by SHA-256 of toolchain, flags and source; the programs read no input, so equal keys give equal
  output. (2) Programs compile in parallel, and large ones are split into crates. (3) A family
  without logic of its own is a case table (`tools/generators/generate_cases.py`). (4) The inner loop is
  `rjc_dev.py quick <TestClass>`; the full `rjcVerifyLocal` runs once per batch.
  `:compiler:verifyRustFamilies` passes `--no-cache` and stays a full recomputation.
- **Measured after:** cold 18 s, warm 7 s, `quick RustOptionTest` 10 s. Expected values unchanged.

### D-2026-12-10-06 — Option and Result: `&mut self` functions take the Place; nested types are static functions

Implemented 2026-12-10, in `tools/generators/generate_option.py` (members inserted into the sealed interfaces by
`generate_families.sum_class`).

- **Question:** Option and Result are immutable records in Java, so `slot.take()` cannot change the
  slot. And `Option<Option<T>>::flatten`, `transpose` and `unzip` constrain the type argument, which a
  default method of `Option<T>` cannot.
- **Decision:** a `&mut self` function is a static function over `Place<Option<T>>`
  (`Option.take(place)`), the Place that stands for every `&mut` crossing into Java (D-2026-12-09-20).
  A returned `&mut T` (insert, get_or_insert, get_or_insert_with, as_mut, take_if's predicate) is a
  Place that reads the payload and writes a new `Some` into the Option's place, so `*r += 10` in Rust
  and `r.set(r.get() + 10)` in Java leave the same Option behind. A function of a nested type is a
  static function over that type (`Option.flatten(Option<Option<T>>)`). `copied` of `Option<&T>` and
  `Option<&mut T>` (and Result's) is one default method returning `this`, tagged with both items:
  `Option<&T>` is `Option<T>` in Java. Each difference is stated with `adapted`.
- **Added:** Option take, replace, insert, get_or_insert, get_or_insert_with, take_if, as_mut,
  flatten, transpose, unzip, copied (two items); Result as_mut, transpose, flatten, copied (two
  items). 17 Rust items; Option 32 → 13 missing, Result 27 → 9.
- **Not added:** `cloned`: Java has no Clone, and returning the shared object would differ from Rust
  for a mutable value. `unwrap_or_default` and `get_or_insert_default`: the Java type has no
  `Default`. `iter`/`iter_mut` (iterator classes), `as_slice`, `as_deref`, Pin forms, unchecked.
- **Tests:** `RustOptionTest`, 48 rustc cases: each result and the value left in the place, in Rust's
  Debug text; all equal. 619,001 rustc cases.

### D-2026-12-10-05 — Option and Result: closure and combinator methods; a returned borrow is the value

Implemented 2026-12-10, in `tools/generate_families.py` (OPTION_RULES, RESULT_RULES).

- **Added:** Option `is_some_and`, `is_none_or`, `map_or_else`, `ok_or_else`, `or_else`, `inspect`,
  `as_ref`; Result `expect`, `expect_err`, `unwrap_err`, `and`, `or`, `or_else`, `is_ok_and`,
  `is_err_and`, `map_or`, `map_or_else`, `inspect`, `inspect_err`, `as_ref`. 20 functions, each a
  one-line rule on the sealed interface; Rust's panic texts (core/src/result.rs `unwrap_failed`
  1866, `"{msg}: {error:?}"`).
- **`as_ref`:** `Option<&T>` and `Result<&T, &E>` are the same Java value as `Option<T>`: a reference
  to a Java object is the object. `as_ref` returns `this`. A function that returns a borrow inside
  a value has no native wrapper (the carrier conversion would have to copy out of the borrow).
- **Generator:** a closure in argument position (`impl FnOnce(T) -> bool`) is a closure input like a
  generic `F: FnOnce`; a closure without a result (`FnOnce(&T)`, for `inspect`) gets the test
  closure `|x| {}`; a borrowed number in a result is read through `*`.
- **Not added:** `as_mut`, `take`, `replace`, `insert`, `get_or_insert*`, `take_if` mutate the Option
  in place; Option is an immutable record, so they need a Place-based form (as Vec's `&mut`
  accessors have) — pending. `copied`/`cloned`, `flatten`, `transpose`, `unzip`,
  `unwrap_or_default` need a rule for the type argument they constrain (nested Option, Default).
- **Tests:** 96 new rustc cases, all equal; 618,953 rustc cases.

### D-2026-12-10-04 — In-place collect; OutOfMemoryError in try_reserve is AllocError

Implemented 2026-12-10, in `tools/generators/generate_iter.py`, `tools/generators/generate_sources.py` and
`tools/generators/generate_deque.py`.

- **In-place collect** (alloc/src/vec/in_place_collect.rs 168-300): Rust's `Vec::from_iter` takes
  the buffer of a vec `IntoIter` when every adapter above it is `SourceIter` and `InPlaceIterable`,
  and the elements have the same alignment with the source at least as large. The capacity is the
  source's, scaled by the sizes (`needs_realloc` 192-209).
  - `Iterator.inPlaceSource()` (not a Rust function) answers what the two traits answer: a vec
    `IntoIter` returns itself; Cloned, Copied, Enumerate, Filter, FilterMap, Inspect, Map, MapWhile,
    Skip, SkipWhile, Take, TakeWhile and Zip (its first iterator) forward it; every other iterator
    returns null (Flatten, FlatMap, Fuse and Peekable are SourceIter only).
  - Every primitive's alignment is its size, so in-place means the same size, and the capacity is
    the source's unchanged. The source buffer is written in place when the Java array type is the
    same (`i32` and `u32` are both `int[]`); otherwise a new array of that capacity is filled
    (`i32` to `f32`). The items are written behind the ones read, as Rust's contract says.
  - A bare vec `IntoIter` keeps Rust's more specific rule (the buffer unless it advanced past half).
  - **Native:** the `fromIter` wrapper no longer puts an empty Chain in front, so Rust collects in
    place natively too. **Known gap:** natively a bare vec `IntoIter` also goes through the item
    conversion `Map`, so it collects in place where Rust's own call (and the JVM) would allocate
    anew after advancing past half.
- **OutOfMemoryError in `try_reserve`** (owner decision 2026-12-10): the Java heap is the
  allocator, so its refusal while the array grows is Rust's AllocError with the layout asked for
  (see D-2026-12-09-22).
- **Tests:** rustc-computed cases of collect through skip and filter, enumerate and map, zip, take,
  and into another type of the same size (`i32` to `f32`, `u32` to `i32`, `f32` to `i32`, `i64` to
  `f64`, `f64` to `i64`) and of another size (`i16` to `i64`, not in place). 618,857 rustc cases,
  all equal. `TryReserveOutOfMemoryTest` for the heap's refusal.

### D-2026-12-10-03 — HashMap::try_reserve: a Java value is laid out as a pointer

Implemented 2026-12-10, in `tools/generators/generate_hash.py`.

- **Question (D-2026-12-09-22):** hashbrown's table layout, and so both the CapacityOverflow
  threshold and the AllocError layout, depends on `size_of::<(K, V)>()`. The Java class is generic in
  V and cannot know a Rust size for it.
- **Decision:** a Java value is a reference, so the entry is laid out as `(K, a pointer)`: 16 bytes,
  aligned to 8, for every key type. That is Rust's layout for `HashMap<K, Box<V>>`, the Rust type
  whose values are owned through a pointer as a Java object is. The rule is HashSet's (one shared
  body, the entry size 16). It is stated on the function.
- **Tests:** the Rust program runs `try_reserve` on a `HashMap<K, Box<i32>>` built as the other map
  tests build theirs (same `with_capacity`, same inserts), so the capacities and errors are Rust's
  for that layout. 500 new rustc cases, all equal. The AllocError branch (more than 2^28 buckets)
  is not reached by these sizes: with 16-byte entries the large sizes overflow first.
- **Pending:** the same question for any future collection generic in a Java value
  (`BTreeMap` has no try_reserve).
- **Found while checking the layout: hashbrown's group width depends on the machine.** SSE2 groups on
  x86 and x86_64 are 16 bytes; NEON groups on aarch64 are 8 (hashbrown 0.16.1 control/group/mod.rs
  1-39). The width sets the smallest capacity of a small table (raw/mod.rs 133-138: 14, 7 or 3
  with 16-byte groups; 7 or 3 with 8-byte ones) and the table's control bytes and alignment
  (205-237). The generated HashSet and HashMap assumed 16, so `HashSet<u8>::with_capacity(1)`
  would have said 14 on an aarch64 machine where Rust says 7. They now read the width from
  `HashTables.GROUP_WIDTH`, chosen by `os.arch` when the class loads, so the JVM answers as Rust
  does on the same machine. The rustc-computed tests check the x86_64 width on this machine;
  `HashTablesTest` checks the choice and the aarch64 minimums from the source table. **Not yet run
  on an aarch64 machine.**

### D-2026-12-10-02 — Set operations take Rust's steps (SetWalk), so size_hint is Rust's

Implemented 2026-12-10, in `SetWalk` (runtime), `tools/generators/generate_btree.py`, `tools/generators/generate_hash.py`
and `tools/generators/generate_walks.py`.

- **Problem:** `Ends.merged` had one merge algorithm and read one item ahead. Rust's BTreeSet chooses
  an algorithm per call, and each has its own `size_hint`. The eight set-operation iterators had
  Iterator's default `(0, None)` (the "pending" kind of D-2026-12-09-23).
- **`SetWalk`:** a runtime iterator that takes Rust's steps and reads an item only when Rust's
  `next` would. Its `lower()` and `upper()` are Rust's hint at that point.
  - BTreeSet `difference`: Iterate (disjoint ranges, or the first or last element dropped when they
    touch), Search (`self.len() <= other.len() / 16`), else Stitch with the other side peekable.
    Hint: `(self_len - other_len saturating, Some(self_len))`, where other_len is the peekable's
    length, the other set's length, or 0.
  - BTreeSet `intersection`: Answer (none, or the one touching element), Search from the smaller
    side when one is 16 times smaller, else Stitch. Hints `(0, min)`, `(0, small)`, `(0|1, ..)`.
  - BTreeSet `union` and `symmetric_difference`: Rust's MergeIterInner, one item held back when
    the two differ, counted in `lens()`. Hints `(max, Some(sum))` and `(0, Some(sum))`.
  - HashSet (std's own, not hashbrown's): `difference` and `intersection` filter one iterator
    (`(0, upper)`), `union` chains the larger set with the other's difference
    (`(larger left, Some(sum))`), `symmetric_difference` chains two differences.
- **Walk kind `computed`:** the class takes both bounds as suppliers. The tests print the hint
  before every item for BTreeSet; HashSet's order is not Rust's, so only the first hint is compared.
- **Test states:** the other set now includes `[1]` and `[3, 5, 9]` (they meet `[1, 2, 3]` at an
  end: Iterate and Answer) and 1..=19 (Search both ways). 618,231 rustc cases, all equal.
- `Ends.merged` is no longer used by the set operations.

### D-2026-12-10-01 — VecDeque and String extend and from_iter; a VecDeque IntoIter keeps its deque

Implemented 2026-12-10, in `tools/generators/generate_sources.py`, `tools/generators/generate_deque.py`,
`tools/generators/generate_vec.py`, `tools/generators/generate_walks.py` and `Ends.popping`.

- **`VecDeque::extend`** (vec_deque/spec_extend.rs): a TrustedLen iterator reserves its length once
  and panics "capacity overflow" without an upper bound; `vec::IntoIter` and `slice::Iter`, which
  Rust specializes, reserve the same. Any other iterator reserves `lower + 1` of size_hint at its
  first item and at each item taken while the deque is full. Unlike Vec's `extend_desugared`, the
  first reservation happens even when the deque has room. With an exact lower bound both rules
  reserve up to the final length, so the capacity is the same; a test grows a deque that has room.
- **`VecDeque::from_iter`** (vec_deque/spec_from_iter.rs):
  - A vec `IntoIter` gives its buffer as it stands, the head where the remaining elements start
    (`into_vecdeque`, vec/into_iter.rs 171-194; `from_contiguous_raw_parts_in`, mod.rs 870-888).
  - A VecDeque `IntoIter` gives back its deque, capacity and head unchanged.
  - Any other iterator is collected by Vec's `from_iter`, whose buffer becomes the deque's with head
    0 (`From<Vec>`, mod.rs 3739-3753).
- **A VecDeque `IntoIter` keeps its deque:** Rust's struct is `IntoIter { inner: VecDeque }` and its
  `next` is `pop_front`. The Java iterator now pops a deque object of its own through
  `Ends.popping`, a sequence counted by the collection's length, and `origin()` gives that deque to
  `from_iter`. `origin()` is not a Rust function.
- **`vec::IntoIter::as_slice` and `as_mut_slice`** (stable since 1.15) are provided; the deque reads
  the buffer through `as_slice`. `forgetRemainingElements()` mirrors Rust's crate-private
  `forget_remaining_elements` and is not a Rust function.
- **String:** `Extend<char>` reserves the lower bound once and pushes (string.rs 2467-2486);
  `Extend<&str>` and `Extend<String>` push each. `FromIterator<char>` and `<&str>` start from
  `String::new`; `FromIterator<String>` returns the first string with the rest appended, as Rust
  moves it. Java cannot overload on the item type (the erasures are equal), so each implementation
  has its own name: `extend`/`fromIter` (char, and `&char`, which is the same Java item),
  `extendStr`/`fromIterStr`, `extendString`/`fromIterString`. Each declaration's `@Rust` names the
  implementation in `instance`.
- **Not provided:** `Extend` and `FromIterator` of `Box<str>`, `Cow<str>` (no Java type yet), and the
  unstable `ascii::Char` ones. The `[&str; N]` specialization (`push_str_slice`, which reserves the
  total first) has no Java source: a Java array of strings is not an iterator here.
- **Tests:** rustc-computed cases for every element type: a deque whose head wraps, extended by
  TrustedLen and other iterators, a Vec and a slice; `from_iter` through Vec, from an advanced vec
  `IntoIter` (head kept) and from an advanced VecDeque `IntoIter` (deque kept); String extend and
  collect of each item type, with capacities. 615,671 rustc cases, all equal; 2,877 items.

### D-2026-12-09-24 — Vec extend, from_iter and splice with Rust's capacity; TrustedLen as a test

Implemented 2026-12-09, in `tools/generators/generate_iter.py`, `tools/generators/generate_slice.py`,
`tools/generators/generate_sources.py`, `tools/generators/generate_walks.py`, `tools/generators/generate_vec_more.py`,
`tools/generators/generate_deque.py` and `tools/rust_signature.py`.

- **TrustedLen and TrustedRandomAccess:** Rust chooses Vec's specializations by these unstable
  traits. Java cannot implement an interface on a condition, so `Iterator` has two tests,
  `trustedLen()` and `trustedRandomAccess()`, false by default. Each class answers as Rust's impls
  say (research ledger, "size_hint"): an adapter by its bounds (`Skip` and `StepBy` are TrustedLen
  over a TrustedRandomAccess iterator, `Chain` over two TrustedLen ones, kept when `a` ends), the
  sources, ranges, slice and chunk iterators, Vec `IntoIter` and `Drain`, VecDeque and BTree
  iterators. Neither is a Rust function.
- **`extend`:** a TrustedLen iterator reserves its exact length once (and panics "capacity
  overflow" without an upper bound); any other reserves `lower + 1` of size_hint each time the
  vector is full. That is `extend_trusted` and `extend_desugared` (vec/mod.rs 3897-3953).
- **`from_iter`:** a vec `IntoIter` gives its buffer back when it has not advanced or holds at least
  half of it (spec_from_iter.rs). A TrustedLen iterator starts at `with_capacity(upper)`. Any other
  starts at `max(MIN_NON_ZERO_CAP, lower + 1)` after its first item (spec_from_iter_nested.rs).
  Then extend. **Not followed:** Rust's in-place collect of adapters over a vec `IntoIter`
  (in_place_collect.rs), which reuses the source buffer. That is stated on the function.
  **Done since** (D-2026-12-10-04).
- **Native wrappers:** stable Rust cannot test TrustedLen, so native `extend` and `fromIter` now call
  Rust's own functions. The item conversion is a `Map`, which keeps TrustedLen. `fromIter` puts an
  empty `Chain` in front, which keeps Rust's in-place collect out, as on the JVM. The native
  example agrees with the JVM. **Known gap:** native `fromIter` of a vec `IntoIter` gets the
  TrustedLen capacity, not the reused buffer.
- **`Vec::splice`:** returns `VecSplice` (double-ended, exact). The work Rust does when the Splice
  is dropped runs in `splice` itself, so that the vector and its capacity are what Rust leaves:
  - fill the gap; `move_tail` by size_hint's lower bound (RawVec::reserve of the whole length) and
    fill again; then collect the rest and `move_tail` by its count (splice.rs 56-149);
  - with no tail, `extend`.
  The replacement is read before the drained items are walked. That order is observable only
  through effects of the replacement, and it is stated on the function.
- **Translator:** `I: IntoIterator<Item = X>` becomes `IntoIterator<X, I>` with
  `I extends Iterator<X, I>`, wherever the translator knows the class `IntoIterator`.
- **Tests:**
  - Extend and collect cases now print the capacity. New cases cover non-TrustedLen iterators
    (`filter`, `skip` of a vec `IntoIter`, a chain with one) and an advanced `IntoIter`.
  - Splice is tested with five replacements: empty, exact (2 or 5 items), lower bound 0, lower
    bound 1 of 4. Each runs on every state and range. 4,960 cases.
  - 615,513 rustc cases in all, all equal; 2,875 items.

### D-2026-12-09-21 — LinkedList, extract_if, Vec functions with closures and ranges

Implemented 2026-12-09, in `tools/generators/generate_linked.py`, `tools/generators/generate_vec_more.py`, the BTree and
hash generators, `tools/generators/generate_walks.py`, `Ends.extracting` and `Bound.past`.

- **LinkedList:** all 18 stable members for the twelve element types, plus `into_iter`.
  - The Java class is a doubly linked list of nodes, as Rust's is, not a ring buffer. The costs
    match Rust's: constant time at both ends, for `append`, and to unlink a reached node in
    `extract_if`. `split_off` walks from the nearer end.
  - Nothing of the layout is observable, so the tests compare the length and the elements.
  - Iterators: `Iter`, `IterMut` (Places), `IntoIter`, all double-ended and of known length, and
    `ExtractIf`.
- **`extract_if` on LinkedList, BTreeSet, BTreeMap, HashSet, HashMap:**
  - Each is lazy, as in Rust: an element is tested and removed only when `next` reaches it.
  - None of these Rust `ExtractIf` types has a `Drop`, so an iterator dropped early leaves the
    unreached elements in place. Java needs no settle step here.
  - `Ends.extracting` is the one walk for the four `java.util`-backed collections. It computes
    the returned item before removing it, because `TreeMap` may move a successor's key and value
    into a removed entry.
  - The BTree range starts at the lower bound of its start and tests only the end on each element
    (btree/map.rs 1476-1504, 2039-2075). No pair of bounds panics, unlike `range`. `Bound.past` is
    that end test.
  - A HashSet or HashMap removal gives the slot back to `growth_left`, as `remove` does. The tests
    compare contents only after `extract_if` (`REMOVING`).
- **Vec:** `retain_mut`, `pop_if`, `resize_with`, `dedup_by`, `dedup_by_key`, `extend_from_within`,
  `drain`, `extract_if`.
  - These are `generate_deque` Members put in the Vec classes. They are tested by the shared
    collection machinery in `RustVecMoreTest`, because `generate_vec.py`'s own test has no
    closures, Places or ranges.
  - `dedup_by` passes the current element first, then the last one kept (vec/mod.rs 2548).
  - `extract_if` checks its range when it is called. Rust sets the length to 0 while the iterator
    lives and moves the unreached tail when it is dropped. Java has no drop, so here the vector
    is whole after every `next`: the successors of a removed element move down at once. Elements,
    order and capacity agree with Rust at any point where the iterator may be dropped. The cost
    is one tail move per removed element instead of one at the end. It is not measured. The
    PeekMut-style settle (D-2026-12-09-20) is the alternative if a measurement shows the cost.
- **Tests:**
  - New closure kinds: `pair_mut` (`eq`, `le`, and `copy`, which writes the kept element) and
    `key_mut`.
  - Extra cases `extract_if.first` (LinkedList, Vec): one `next`, then the iterator is dropped.
    The state shows that the walk is lazy and that the unreached elements stay.
  - 594,157 rustc cases in all (581,777 before), all equal.
- **Not done (recorded):** `Vec::splice` (an `IntoIterator` argument whose iterator type appears in
  the result), `try_reserve` everywhere, `get_disjoint_mut`, `size_hint`, and Vec's raw-pointer, `unsafe`,
  `Box`, `leak`, `into_flattened` and `spare_capacity_mut` functions.

### D-2026-12-09-20 — &mut access as Place, the entry API, PeekMut

Implemented 2026-12-09, in `tools/generators/generate_entries.py`, `tools/rust_signature.py` and the
collection generators.

- **`&mut T` as a Place:**
  - A Rust `&mut T` of a primitive or a type parameter is a `dev.rjc.runtime.Place<T>`. It is
    a hand-written interface, not a Rust item, with `get` and `set`: Java has no reference to an
    array slot, a primitive or a map value.
  - The translator rule is opt-in (`Translator(places=True)`), and the collection translators
    turn it on.
  - Every Java signature that uses a Place states the adaptation automatically
    (`Translator.PLACE_NOTE`). The structure check therefore stays strict.
  - Rust's borrow keeps the collection unchanged while the `&mut` lives, so a place keeps
    pointing where it was made. Use after a change is outside those rules and is not specified.
- **New functions:**
  - VecDeque: `get_mut`, `front_mut`, `back_mut`, `iter_mut`, `range_mut`.
  - BTreeMap: `get_mut`, `iter_mut`, `values_mut`, `range_mut`, `entry`, `first_entry`,
    `last_entry`.
  - HashMap: `get_mut`, `iter_mut`, `values_mut`, `entry`.
  - BinaryHeap: `peek_mut`.
- **Write-capable closures:** `retain_mut`, `pop_front_if`/`pop_back_if` and the map `retain`
  now receive a Place, so a closure may write, as in Rust. Their earlier "reads only"
  adaptations are gone.
- **Entry API:** BTreeMap and HashMap each get Entry (a sealed interface with Vacant and
  Occupied records), OccupiedEntry and VacantEntry, generic in K and V (36 functions).
  - An entry holds the java.util map and its key.
  - HashMap's `entry` reserves one place before it returns a vacant entry, and the vacant insert
    uses it (hashbrown rustc_entry.rs 34-53, 512). The map class passes the entry its capacity
    hooks.
- **PeekMut:**
  - Rust sifts a written top when the `PeekMut` drops (binary_heap/mod.rs 308-320). Java has no
    drop, so a write marks the heap, and every heap function settles it first.
  - Rust's borrow puts the heap's next use after that drop, so the result is the same.
  - `PeekMut::pop` pops without sifting first (mod.rs 434-448).
- **Ends:** `Ends.meeting(front, back, f)` compares map entries before turning them into places,
  which are never equal. `range_mut` uses this.
- **Tests:**
  - A place in a result or an iterator item is shown, then written with 5, so the state after
    the call shows the write.
  - Mutating closures are tested too: `flip`, which XORs 1, and `bump`, which adds 1.
  - Entry functions run over states × keys (present and absent), matched on Occupied or Vacant
    as Rust's `match` does.
  - About 9,860 cases, all equal.
- **Not done (recorded):**
  - `Entry::or_default`: `V: Default` has no Java counterpart; `or_insert_with` covers it.
  - `HashMap::get_disjoint_mut`: no rule yet for an array of references.
  - `extract_if`.
  - `try_reserve`.
  - Primitive-specialized places: boxing cost not measured.

### D-2026-12-09-19 — Collection iterators and Bound

Implemented 2026-12-09, in `tools/generators/generate_walks.py` with rules in each
collection generator.

- **Iterator types:** 34 generic Java classes, one per Rust iterator type,
  generic in the item (`VecDequeIter<T>`, `BTreeMapRange<K, V>`,
  `HashSetUnion<T>`, ...).
  - Each has Rust's `next`. It also has `next_back` and `len` exactly where
    Rust implements `DoubleEndedIterator` and `ExactSizeIterator` for the
    type; this was checked by grepping the impls in rust-src 1.94.1.
  - Every other iterator function comes from the Java `Iterator` interface,
    so the adapters work on them.
- **One engine:** the hand-written `dev.rjc.runtime.support.Ends` (not a Rust item)
  holds the front and back of the sequence.
  - **Counted:** the ends meet when the count runs out; the count is what
    `len` answers.
  - **Meeting:** a BTree range of distinct keys, which Rust gives no length,
    ends when one end reaches what the other took last.
  - **Forward-only:** hash iterators and set operations.
  - `Ends.merged` is the ordered merge of the BTreeSet operations.
  - An iterator reads its collection directly. Rust does not let the
    collection change while it is borrowed, so this is not a snapshot.
- **Functions added:**
  - VecDeque: `iter`, `range`, `drain`.
  - BinaryHeap: `iter`, `drain`.
  - BTreeSet: `iter`, `range`, `union`, `intersection`, `difference`,
    `symmetric_difference`.
  - BTreeMap: `iter`, `keys`, `values`, `into_keys`, `into_values`,
    `range`.
  - HashSet: `iter`, `drain`, and the four set operations.
  - HashMap: `iter`, `keys`, `values`, `into_keys`, `into_values`,
    `drain`.
  - All six collections: `IntoIterator::into_iter`. The classes now
    implement `IntoIterator`, so they can go straight into the adapters.
- **Drain:** Rust removes the drained elements when the `Drain` is
  dropped. Here they leave at once, which is what Rust shows once the drain
  is gone.
  - VecDeque's drop rule is ported: the shorter side moves, and the head
    moves with it when that side is the front; an empty result resets the
    head to 0 (vec_deque/drain.rs 94-230). As a result, `as_slices` agrees.
  - Hash drain empties the table as `clear` does (hashbrown `RawDrain`
    drop).
  - A leaked Drain (`mem::forget`) is not modelled.
- **Ranges:**
  - `core::ops::Bound` is generated (variants, `as_ref`, `cloned`, `map`).
  - A range function takes the pair `(Bound<T>, Bound<T>)`, which is one of
    Rust's `RangeBounds`. This is marked as adapted.
  - VecDeque follows `core::slice::range` (core/src/slice/index.rs 908).
  - BTree ranges panic as `search_tree_for_bifurcation` does (btree/search.rs
    108-121). An empty tree has no root, is never searched and never
    panics (map.rs 1277); the tests found this.
- **Tests:**
  - A double-ended result is walked alternately from the front and the back.
  - Other results are walked from the front.
  - Hash results are sorted.
  - An exact-size result shows `len` first.
  - About 7,190 iterator cases, all equal.
- **Not done (recorded):**
  - `iter_mut`, `values_mut`, `range_mut` (these give `&mut`).
  - `extract_if`.
  - `size_hint`, which is not in the Java `Iterator` interface yet.
  - `Clone` and `Debug` of iterators.
  - The BinaryHeap sorted drains (unstable).
  - Native forms.

### D-2026-12-09-18 — Collections batch, part 3: HashSet and HashMap

Implemented 2026-12-09, in `tools/generators/generate_hash.py`.

- **Classes:**
  - `HashSet<T>` is one class per key type (19 functions).
  - `HashMap<K, V>` is one class per key type, generic in `V`
    (16 functions).
  - Only the default hasher (`RandomState`) is provided.
- **Capacity follows hashbrown 0.16.1,** the version std 1.94.1 pins
  (`library/std/Cargo.toml` 23). Rules from `src/raw/mod.rs`:
  `capacity_to_buckets` 105, `bucket_mask_to_capacity` 184,
  `shrink_to` 889, `reserve` 955, `reserve_rehash_inner` 2781,
  `clear_no_drop` 3207.
  - `insert` and `replace` reserve one place before they look up the
    key (`find_or_find_insert_index` 1161), so re-inserting a present
    key can grow a full table. The Java class does the same.
  - The class keeps the bucket count and `growth_left`;
    `capacity() = items + growth_left`.
- **Stated limits:**
  1. The smallest table depends on the group width (16 with SSE2 on
     x86_64, 8 elsewhere) and on entry size. Java follows x86_64:
     capacity 14 for 1-byte keys, 7 for 2-byte keys, 3 otherwise.
     Map entries hold a reference, so 3.
  2. After a removal, Rust marks the slot EMPTY or DELETED depending on
     where the hashes (random per process) put the neighbours (`erase`
     3249), and a DELETED slot is not returned to `growth_left`. So
     Rust's capacity after a removal is not determined by the calls.
     Java returns the slot, which is one of Rust's outcomes. The tests
     compare contents only after `remove`/`take`/`retain`/`remove_entry`
     (the shared `CONTENTS_ONLY` hook).
  3. Iteration order is unspecified, so the tests compare sorted
     contents.
- **Tests:** 4,590 cases, all equal. Verified examples: `u8`
  `with_capacity(1)` → 14; `i64` → 3; `shrink_to_fit` of 5 elements →
  7.
- **Not done (recorded):**
  - Iterators and set operations.
  - `entry` and `get_mut`.
  - Custom hashers.
  - `try_reserve`.
  - Native forms.

### D-2026-12-09-17 — Collections batch, part 2: BTreeSet and BTreeMap

Implemented 2026-12-09, in `tools/generators/generate_btree.py`.

- **Classes:**
  - `BTreeSet<T>` is one class per `Ord` element type (20 functions).
  - `BTreeMap<K, V>` is one class per key type, generic in the value:
    `BTreeMapI32<V>` (17 functions).
- **Representation:** a `java.util.TreeSet`/`TreeMap` ordered by the
  key type's `Ord`, unsigned for the unsigned types.
  - A B-tree shows a caller nothing of its nodes, only the elements in
    order, so the nodes are not copied.
  - The boxed form is a first form: it stays unless measurement shows
    a cost.
  - `retain` visits in ascending order.
  - `append` lets the other map's values win.
  - `split_off` keeps keys below the given key.
- **Translator use:**
  - The instance `BTreeMap<i32>` binds only the key, so `V` stays a
    Java type parameter.
  - `fixed={"Q": key}` turns Rust's borrowed key `Q` into the key type.
    This is stated as `adapted` on each function, as are the generic
    static `new` and the same-class `other` parameters.
- **Tests:**
  - States are built by inserts. Map values are 10 × the key's
    position.
  - Debug text is compared after every call.
  - 3,970 cases, all equal.
- **Shared machinery** (`generate_deque.Member`/`Spec`) gained hooks:
  `fixed_of`, `self_class_of`, `java_type_of`, `RUST_ARGUMENTS`, `K`/`V`
  inputs, key-value predicates, and borrowed second collections.
- **Not done (recorded):**
  - Iterators and set operations (`iter`, `range`, `keys`, `values`,
    `union`, `intersection`, `difference`, `symmetric_difference`).
  - `entry` and the `&mut V` functions.
  - `extract_if`.

### D-2026-12-09-16 — Collections batch, part 1: VecDeque and BinaryHeap

Implemented 2026-12-09.

- **Generators:**
  - `tools/generators/generate_deque.py` gives `VecDeque<T>` (41 functions); its
    `Member` and `Spec` form the shared test machinery for collections.
  - `tools/generators/generate_heap.py` gives `BinaryHeap<T>` (18 functions, `Ord`
    element types only).
  - One class per primitive element type, as for `Vec` (primitive
    arrays, no boxing).
- **The layout is observable,** so it follows Rust:
  - `VecDeque` always keeps its elements at physical `head..head+len`
    modulo the capacity. Its state is therefore (capacity, head,
    elements).
  - The Java class keeps those three and changes head and capacity by
    Rust's rules. These are `handle_capacity_increase`, insert and
    remove moving the shorter side, `shrink_to`, `make_contiguous`,
    `rotate_*`, and `clear` resetting the head (rust-src 1.94.1
    `vec_deque/mod.rs`; line ranges in the generator).
  - Rust's `wrap_copy` steps are not copied: where elements end up
    follows from the head.
  - `binary_search_by` and `partition_point` search the back half
    first, as Rust does, so the index found among equal elements
    depends on the layout and matches.
  - `BinaryHeap` moves elements by Rust's `sift_up`,
    `sift_down_range`, `sift_down_to_bottom` and `rebuild_tail`
    (including its 2048 heuristic). `append` swaps the heaps first, as
    Rust does, so `as_slice` and `into_vec` give Rust's order.
- **Tests:**
  - Each state is built the same way in both languages: `with_capacity`,
    pushes and pops that move the head (some states wrap), then pushes.
  - Capacity plus `as_slices` (or `as_slice`) is compared after every
    call.
  - Closures are Rust `fn` pointers in arrays, so the cases are not
    unrolled.
  - 17,902 cases, all equal.
- **Not done (recorded):**
  - `&mut T` access (`get_mut`, `front_mut`, `iter_mut`, `peek_mut`).
  - The iterators (`iter`, `range`, `drain`).
  - `try_reserve*`.
  - Native forms.
- **Coverage:** 2,604 Rust items provided. `VecDeque` has 10 members
  left, `BinaryHeap` 5.

### D-2026-12-09-15 — Slice batch, part 2: closures and part iterators

Implemented 2026-12-09, as rules in `tools/generators/generate_slice.py`. Slices
gain 582 Java functions: 6,268 in all.

- **Closure functions:** `binary_search_by`, `binary_search_by_key`,
  `partition_point`, `is_sorted_by`, `is_sorted_by_key`,
  `sort_unstable_by`, `sort_unstable_by_key` and `fill_with`.
  - The searches use Rust's `binary_search_by` steps (rust-src
    1.94.1 `core/src/slice/mod.rs` 2970, 3071, 4643).
  - `sort_unstable_by*` sort stably. That is one of the orders Rust
    allows for equal elements; the tests use only closures under
    which no two elements are equal.
- **Part iterators:** `Chunks`, `RChunks`, `ChunksExact`,
  `RChunksExact`, `Windows`, `Split`, `RSplit`, `SplitInclusive`,
  `SplitN`, `RSplitN` and `ChunkBy`, plus the `Mut` form of each
  except `Windows` (21 classes in all), and
  `remainder`/`into_remainder`.
  - Each is one generic class over the view class it yields
    (`Chunks<SliceI32>`), for every element type. It keeps positions;
    the slice supplies the views (`dev.rjc.runtime.support.SubSlice`) and tests
    elements by position (`IntPredicate`).
  - The steps are Rust's (`core/src/slice/iter.rs` line ranges in the
    generator), so parts agree from the front, the back and alternating
    ends. Tests walk every iterator all three ways.
  - Zero sizes panic with Rust's messages.
- **Translator:**
  - A receiver `self: &'a Self` reads as `&self`.
  - A type parameter bounded by `Ord`/`PartialOrd` becomes `extends
    Comparable<? super K>`.
  - `cmp::Ordering` maps to `Ordering`.
- **Test program:** one Rust function per member. A single `main` with
  1,656 closure blocks did not finish compiling in 10 minutes; split, the
  whole regenerate takes 75 s.
- **Not done (recorded):**
  - Functions whose result holds `&mut T` (`select_nth_unstable*`,
    `first_mut`, `split_first_mut`, `iter_mut`): no write-through form.
  - Const-generic arrays (`as_chunks`, `first_chunk`, `array_windows`).
  - Raw pointers and `unsafe` functions.
  - `split_off*`, `copy_within` and `get_disjoint_mut`.
  - Native form of closures and part iterators.
- **Verified:** 538,569 rustc cases, all equal. Ports: 2,543 provided;
  55 slice members missing.

### D-2026-12-09-14 — Slice batch, part 1: functions without closures

Implemented 2026-12-09, as rules in `tools/generators/generate_slice.py`. That is
164 Java functions over every element type, 36 of them callable
natively.

- **Functions:** `binary_search` (not floats, which are not `Ord`),
  `split_first`, `split_last`, `strip_prefix`, `strip_suffix`,
  `split_at_mut_checked`, `swap_with_slice`, `clone_from_slice`, and on
  `[u8]` only: `is_ascii`, `eq_ignore_ascii_case`,
  `make_ascii_lowercase`, `make_ascii_uppercase`, `trim_ascii`,
  `trim_ascii_start` and `trim_ascii_end`.
- **`binary_search` copies Rust's algorithm** (rust-src 1.94.1
  `core/src/slice/mod.rs` 2970–3000: halve with no early exit, then
  decide at the base), because which of several equal elements it
  finds is observable. Verified on duplicates: 7 in `[7, 7, 9, 4, 1]`
  gives `Ok(1)`, as in Rust.
- **Length panics** use Rust's message ("destination and source slices
  have different lengths", 4210 and 5386).
- **Generator changes:**
  - `ONLY` limits a rule to the element types Rust implements it for.
  - `PATTERNS` fixes `SlicePattern` `&P` to a slice of the same
    elements (adapted).
  - Writable slice arguments (`&mut [T]`) are tested on fresh copies.
  - `[u8]` gets ASCII test inputs: letters, Rust's five whitespace
    bytes, ``, and bytes past ASCII.
  - `Result` results translate to the `Result` class.
- **Native:** only result types native code already has a value for
  (`NATIVE_RESULTS`). Each of the others has a recorded reason.
- **Verified:** 3,580 more rustc cases (519,669 in all), all equal.
- **Part 2 (next):** functions with closures (`binary_search_by*`,
  `partition_point`, `is_sorted_by*`, `sort_unstable_by*`,
  `select_nth_unstable*`, `fill_with`) and the iterators that yield
  slices (`chunks*`, `rchunks*`, `windows`, `split*`, `iter_mut`).

### D-2026-12-09-13 — Atomics (`core::sync::atomic`)

Implemented 2026-12-09, from one rule set in `tools/generators/generate_atomic.py`:
`AtomicOrdering` (Rust's `core::sync::atomic::Ordering`; renamed
because `core::cmp::Ordering` is `Ordering`) and `AtomicBool`,
`AtomicI8` … `AtomicUsize`. That is 173 Java functions and 190 Rust
items.

- **Functions:** `new`, `load`, `store`, `swap`, `compare_exchange`,
  `compare_exchange_weak`, `fetch_add`/`sub`/`and`/`nand`/`or`/`xor`/
  `max`/`min` (integers), `fetch_and`/`nand`/`or`/`xor`/`not` (bool),
  `fetch_update` and `into_inner`.
- **JVM form.** Each class holds an `AtomicInteger` (bool and up to 32
  bits) or an `AtomicLong`; both exist on Java 8. Every operation is a
  volatile read, a volatile write or a compare-and-set loop. That is
  sequentially consistent, at least as strong as any ordering Rust
  allows. A narrow type wraps through its carrier cast, and unsigned
  max/min compare unsigned.
  - `compare_exchange` is linearizable: a failed exchange returns the
    value it saw, not a later read.
  - `compare_exchange_weak` never fails spuriously, which Rust permits.
- **Orderings Rust rejects panic with Rust's message**, taken from
  rust-src 1.94.1 `core/src/sync/atomic.rs` (`atomic_load` 4030–4031,
  `atomic_store` 4015–4016, `atomic_compare_exchange` 4147–4148): a
  release or acquire-release load, an acquire or acquire-release store,
  and a release or acquire-release failure ordering. `fetch_update`
  loads with its fetch ordering first, as Rust does.
- **Verified.** 45,914 rustc cases: every operation × every start value
  (the edges of the type) × every argument × every ordering (every
  pair where there are two). Plus two JVM tests with 8 threads: no lost
  update (`fetch_add`, a wrapping `u8`, `fetch_update`, `fetch_not`),
  and exactly one winner per `compare_exchange`.
- **Not measured:** the cost of the CAS loop compared with
  `getAndAdd`-style intrinsics for narrow types. A Relaxed or Release
  store could use `lazySet` (a release store on Java 8); this is
  pending measurement.
- **Not provided:** `fence`/`compiler_fence` (Java 8 has no public full
  fence), `get_mut` (`&mut` to a primitive), `as_ptr`/`from_ptr`
  (pointers), `AtomicPtr`, the trait impls (`Default`, `From`), and a
  native form. Native code uses Rust's atomics when that form exists.

### D-2026-12-09-12 — Iterator batch: shared consumers and source iterators

Implemented 2026-12-09. Work is now ranked by how many Rust items one rule
unlocks (`rjc_dev.py ports --reach`), not by plan order. This batch is in
`tools/generators/generate_iter.py` and `tools/generators/generate_sources.py`; 34 Rust items,
336 Java functions, 10 classes.

- **Consumers written once in `Iterator`** (every iterator class has
  them): `eq`, `ne`, `is_sorted_by`, `is_sorted_by_key`, `by_ref`. Items
  compare by Rust's rules through `dev.rjc.runtime.support.RustItems` (support
  code, not a port): NaN equals nothing, `-0.0 == 0.0`, tuples by
  component, a NaN key is unordered.
- **Adapters:** `cloned` (`Cloned`), `flat_map` (`FlatMap`).
- **Sources and free functions:** `empty`, `once`, `once_with`,
  `repeat`, `repeat_n`, `repeat_with`, `from_fn`, `successors`, each a
  class with its function as a static method; `chain` and `zip` as
  static methods of `Chain` and `Zip`. `Empty`, `Once`, `OnceWith`,
  `Repeat` and `RepeatN` are double-ended, as in Rust.
- **Item ordering on element-typed classes** (`generate_sources.order_members`):
  `partial_cmp`, `cmp` (not for floats, which are not `Ord`), `lt`,
  `le`, `gt`, `ge` and `is_sorted` on every slice `Iter*`, `IntoIter*`,
  `Range*` and `RangeInclusive*` class: 304 functions from one rule.
  They are not in `Iterator`: an unsigned item is carried by a signed
  Java box, so a generic order would be wrong for `u32` items. The
  comparison follows Rust's `iter_compare` (the other's `next` after
  this one's, once more after this one ends). Verified on every element
  type, including `[255, 0, 1, 255]` for `u8`, NaN (`None`) and
  `-0.0 == 0.0`; 1,170 more rustc cases (470,175 in all).
- **Adapted:** `repeat`, `repeat_n` and `cloned` yield the same Java
  value each time (Java has no `Clone`); for a mutable Java class every
  item is one object. `by_ref` returns the iterator itself.
- **Verified.** The differential test now also starts from each of the
  ten sources, alone and with one step of each kind, and ends every
  chain with the new consumers. That adds 21,565 rustc cases (469,005
  in all; `rust-iter.tsv` has 37,405), all equal on the JVM. Native
  rows: `eq`, `ne`, `isSortedBy`, `isSortedByKey`, `cloned` (5,022
  members callable natively).
- **Still open in `core::iter`** (29): `size_hint`,
  `try_fold`/`try_for_each` (`Try`), `collect`/`partition`/`unzip`
  (`FromIterator`/`Extend` targets), `cycle` (needs `Clone` of the
  iterator), `scan`, `flatten`, `rposition`, and the `Peekable`
  extras.

### D-2026-12-09-11 — `String` results of native methods

Implemented 2026-12-09. An exported native method may return
`java.lang.String`; the caller gets the same text as plain Java.

- **Rust side.** The result type is an owned Rust `String`
  (`RustRegionSource.TEXT_RESULT`). A returned `&str` (an argument,
  a literal, `RustString.asStr()`) becomes `String::from(..)` at the
  `return`, while the locals it borrows still live. This applies to
  the straight-line path and the control-flow path
  (`JavaScalarControlFlow`). Any other returned value fails the
  build, and so does `null`.
- **Crossing.** The export returns the UTF-8 length as its value (or a
  fault, as for any checked result). The bytes wait in a thread-local
  slot (`__rjc_text_put`). The binding then calls `rjc_text_take(dest,
  len)` on the same thread, which copies them into a new `byte[]` and
  frees the slot. Java decodes them with `new String(bytes, UTF_8)`.
  This costs one extra downcall and one copy; no Rust memory outlives
  the call, and Java never frees Rust memory.
  - FFM: the take is a critical downcall that writes the heap array
    in place.
  - JNI: the take is an export with one writable `u8` slice, so it
    reuses the lent/copied slice glue (pinned under the
    `SliceRules.borrows` limit, copied above it).
  - The slot code is emitted only when a method returns a String, so
    other libraries keep no `unsafe` code beyond their glue.
- **Why not a pointer and a free export.** That leaves Rust memory
  alive across a Java frame and needs a second call on every path,
  including exceptions. A length check (`copied != length`) catches a
  missing slot instead of reading stale memory.
- **Scope.** Only entry methods (bindings) return a String. A native
  helper that returns `String` is still refused ("expected a static
  primitive kernel"): inside native code a `&str` result would need
  lifetimes the compiler does not prove yet.
- `RustString.as_str` is now native (`Ok(a0.as_str())`): its `&str`
  borrows the local `String` and is copied at the return.
- **Verified.** `RustVectors.repeat` (a `RustString` built natively,
  up to 2,000 pieces, so both the lent and the copied JNI paths run),
  `echo` (the argument back) and `pick` (a literal chosen by control
  flow) over ASCII, `é` and an emoji. The output is byte-for-byte
  equal to plain Java on FFM (Java 22) and JNI (Java 8, 21). New
  refusal tests cover a native helper returning String and a `null`
  result.
- **Not measured:** the cost of the extra take call. No speed claim is
  made.

### D-2026-12-09-09 — Shifts by every integer type

Implemented 2026-12-09. Rust implements `Shl<U>` and `Shr<U>` for
every integer `T` and every integer count type `U`, 12 by 12.
`ports --reach` listed these as the largest group of open trait
pairs that are cheap to add. 268 new functions:

- The 10 narrow integers had only the shift by their own type. Each
  now has the shift by each other count type, named with the count
  type as `tryFrom` is named: `I32.shlU8(int, byte)`. `i32` and `u32`
  are both a Java `int`, so overloads cannot tell the count types
  apart.
- `u128` and `i128` had no shift operators at all; they now have all
  12 for each direction. The shift by their own type is `shl` and
  `shr`. That impl is written `impl Shl for u128`, with the default
  `Rhs`, so the rule looks it up by that text.
- **Rule.** A count that is negative or not below the width
  panics with "attempt to shift left/right with overflow" (RJC
  builds native code with overflow-checks=on, D-2026-12-08-04).
  Otherwise the existing `wrappingShl`/`wrappingShr` gives the
  result. One `shift_body` serves every pair. A 128-bit count
  overflows when its high half is not zero.
- **Verified.** rustc computes every test value of each `T` with
  every test value of each `U`, including negative and 128-bit
  counts: 447,077 cases in all. All 268 run as native code through
  both boundaries.

Totals: 4,991 functions, 4,998 members callable natively, 3,025 run
as native code.

### D-2026-12-09-08 — Hidden-module re-exports in the snapshot; native parse errors

Implemented 2026-12-09.

- **Snapshot gap, cause.** `core::num::ParseFloatError` is defined
  in `core::num::dec2flt`, which is `#![doc(hidden)]`
  (`core/src/num/dec2flt/mod.rs:83`). `core/src/num/mod.rs:62`
  re-exports it publicly. rustdoc's HTML shows the struct at
  `core::num::ParseFloatError`, but rustdoc JSON leaves it out of
  the index entirely, impls included.
- **Rejected: one run with `--document-hidden-items`.** I tried it
  with my own copy of rustdoc's strip rules. The snapshot gained
  about 50 rows that rustdoc hides:
  - impls of hidden traits defined in private modules (`SourceIter`,
    `InPlaceIterable`, `TrustedFused`, `LegacyReceiver`)
  - `From<Unique<T>>`
  - the legacy `core::i32::MAX`-style constants

  Private modules are not in the JSON, so their hidden attribute
  cannot be seen.
- **Adopted: a second run, used only for dropped targets.**
  `rust_snapshot.py` runs rustdoc a second time with
  `--document-hidden-items` into `build/rjc/rustdoc-hidden`. It uses
  that output only for a visible, non-glob `pub use` whose target
  the first run left out:
  - The target is found by its definition path. A derive macro
    shares its trait's path, so macros are skipped.
  - It is emitted under the public path, with only the impls of
    traits that are publicly named.
  - A target that is itself hidden, a module, or absent stays out
    and is counted as incomplete.
- **Result.** The whole diff is `core::num::ParseFloatError`, its 8
  impls, and the alias `std::num::ParseFloatError`. The incomplete
  count fell from 30 to 28 on each target. Still absent and counted:
  - the deprecated `std::i32`-style legacy modules (defined in a
    hidden private module)
  - the `std_detect` macros (crate not extracted)
- **Cost.** The snapshot build takes about 4 minutes instead of
  about 2.5.
- **Native parse errors.** `ParseBoolError`, `ParseCharError` and
  `ParseFloatError` are now native values, copied like
  `ParseIntError`. rustc still refuses a second use of a moved
  value, so this fails closed.
  - Each constant is a native row computed by Rust:
    `"".parse::<char>().unwrap_err()` for `EMPTY_STRING`, and so on.
  - Each class gets `PartialEq::eq`, `ne` and `Clone::clone` from
    the snapshot's impls: 9 functions, checked against rustc on
    every pair of constants.
  - The rustc test program clones values of these types for each
    case, because they are not Copy.
- **Example.** It now runs `from_str` of `bool`, `char`, `f32` and
  `f64` as native code. It tells the error kinds apart with `eq` in
  native code, over 69 texts, through FFM and JNI on Java 8 to 22.

Totals: 4,723 functions, 4,730 members callable natively, 2,757 run
as native code, 419,415 rustc cases.

### D-2026-12-09-07 — `FromStr` of `bool`, `char` and the floats

Implemented 2026-12-09. Five functions (`Bool.fromStr`,
`Bool.thenSome`, `Char.fromStr`, `F32.fromStr`, `F64.fromStr`), a
new `Bool` class, and three error classes: `ParseBoolError`,
`ParseCharError` and `ParseFloatError`. Each error class holds one
constant per kind, with Rust's `Display` text. Rust has no public
constructor for these errors.

- `bool`: only `"true"` and `"false"`, as in `core/str/traits.rs`.
- `char`: exactly one scalar value, otherwise the error
  `EmptyString` or `TooManyChars`.
- **Floats.** `ParseFloatError.syntax` checks Rust's grammar
  (`core/num/dec2flt/parse.rs`, rustc 1.94.1): an optional sign;
  digits with an optional point and at least one digit; an optional
  exponent that has digits; or `inf`, `infinity` and `nan` in any
  ASCII case only (`ınf` is refused). Java then reads the accepted
  decimal with `Float.parseFloat` or `Double.parseDouble`, rounded
  once. Java's own grammar (hex floats, the `f` and `d` suffixes,
  surrounding whitespace) never reaches it.
- **Rounding.** 66 texts, including halfway points, subnormals,
  overflow to infinity and the JDK-4396272 double-rounding inputs,
  agree with rustc bit for bit: 135 rustc cases per function. The
  unit tests run on the build JDK. The JDK-4396272 inputs and seven
  other hard texts were checked by hand on Corretto 8, Temurin 17
  and JDK 22, with the same bits as Rust. Other Java 8 builds were
  not checked.
- **Native values and the snapshot gap.** Both were open here;
  D-2026-12-09-08 closed them.

### D-2026-12-09-06 — `FromStr` of the integers and of `NonZero`

Implemented 2026-12-09. `"7".parse::<i32>()` is
`<i32 as FromStr>::from_str`: 24 functions (`I32.fromStr` and the
like, 12 integer types, and `NonZero` of each).

- An integer's `from_str` is `from_str_radix(s, 10)`, as in Rust
  (`core/num/mod.rs`), so the rule calls the existing function.
- `NonZero`'s is `NonZero::new(from_str_radix(s, 10)?)` with the
  error `Zero` for 0 (`core/num/nonzero.rs`).
- Verified on the 72 texts of `from_str_radix`: 1,728 rustc cases.
  The 12 integer functions run as native code through both
  boundaries, taking the `String` itself; the `NonZero` ones are in
  the compiler's table but not run by the example (it shows no
  `Result` of a struct yet).
- The test reader kept no empty argument: `""` as the only argument
  read as no argument. It now splits with `-1`; a function of no
  arguments reads none.

Not provided: `FromStr` of `bool`, `char` and the floats (their own
error types and, for the floats, Rust's decimal parser).

### D-2026-12-09-05 — `String` arguments across both boundaries

Implemented 2026-12-09. A native method may take a `String`
parameter; in native code it is a Rust `&str` borrowed for the call
(the type of D-2026-12-09-04 is now `&str`, not `&'static str`, so a
constant and an argument are one type).

- **Java side.** New `dev.rjc.runtime.bridge.NativeText` (in every native
  JAR, Java 8 and later): `utf8(text, name)` refuses null and a
  string with an unpaired surrogate (`IllegalArgumentException`:
  no Rust `str` holds one, and `String.getBytes` would replace it
  silently), then gives its UTF-8 bytes. Both bindings (FFM and
  JNI) call it first and pass the bytes as a read-only slice, with
  the slice rules that already exist (lent when short, copied when
  long, pinned by JNI).
- **Rust side.** `SliceParameter` has a `text` kind for `&str`. The
  export reads the bytes as `&[u8]` and makes the `&str` with
  `core::str::from_utf8`: a check, one pass over the bytes, and not
  `from_utf8_unchecked`, so no unchecked memory contract is added.
  The check cannot fail for bytes the binding made; if it did, the
  call would panic, not read invalid UTF-8.
- **JVM bodies.** A Rust function that takes `&str` refuses the
  same strings on the JVM (`NativeText.scalarValues`), so the JVM
  and native code agree on every Java string, not only on those Rust
  can have. `from_str_radix` is the first.
- **Example.** The `from_str_radix` entries take the `String`
  itself: 7,776 cases agree with rustc through FFM (Java 22) and JNI
  (Java 8, 11, 17, 21), non-ASCII texts included. A `nostr` run
  checks that four strings with unpaired surrogates are refused on
  the JVM and by both bindings.

Limits: a `String` result, a string made in native code
(concatenation, `String` methods), a `String` field of a native
object and a `String` parameter of a method of a native object that
also takes a native object are not provided. Each string argument
costs a scan, an encoding and an allocation on the JVM side and a
UTF-8 check on the native side: not measured.

### D-2026-12-09-04 — String constants in native code

Implemented 2026-12-09. First slice of Java `String` in native code.

- **Value.** A Java `String` in native code is a Rust `&'static str`:
  native type `java.lang.String` in the compiler's table, a "copy"
  value. Only string constants make one: new IR expression `Text`,
  lowered from a Java string literal to a Rust string literal of the
  same Unicode scalar values (printable ASCII as is, the rest as
  `\u{..}`). A constant with an unpaired surrogate, which no Rust
  `str` holds, fails the build. Locals, conditionals and arguments
  of Rust library functions that take `&str` work as for any other
  copy value.
- **Not yet, and refused at build time:** a `String` result of a
  native method (parameters came with D-2026-12-09-05), a string from
  anything but a constant (concatenation, `String` methods, a
  `static final` field), a `String` field of a native object. These
  need a decision on the boundary (UTF-16 to UTF-8, with the same
  refusal of unpaired surrogates) and on owned strings.
- **Library functions.** A wrapper parameter `&str` takes the
  constant. `from_str_radix` of every integer is now in the
  compiler's table (with `ParseIntError` as a native value, its
  `kind()`, and `variant()` of the enums: the position of a variant
  in Rust's declaration, marked as not a Rust function, which native
  code reads with a `match`). `ParseIntError` is Clone but not Copy;
  it is a "copy" value in the table, so a second use of a moved error
  is refused by rustc, not run.
- **Example.** An entry takes the index of a constant and selects it
  in native code; the 12 `from_str_radix` functions run as native
  code on 72 texts and 9 radixes: 7,776 cases each through FFM and
  JNI agree with rustc. The example now writes UTF-8 on every JVM.

**Correction.** The generator decoded the rustc program's output
in the console's code page, so the non-ASCII texts of
D-2026-12-08-18 were stored double-encoded in `rust-families.tsv`
(`é` as `Ã©`). The JVM test read the same wrong text and agreed,
so the earlier claim that non-ASCII digits were verified was not
true then. The generator now decodes UTF-8; the cases are correct
and still agree on the JVM, and now in native code too.

### D-2026-12-09-03 — Two quadratic passes of the packager removed

Implemented 2026-12-09. Measured with Java Flight Recorder on the
packaging of the generated example `RustIntegers.java` (about 10,000
methods), library cache warm, so no rustc time:

| Step | Packaging time |
| --- | --- |
| before | 98 s |
| tree paths indexed | 20 s |
| called names collected once | 13 s |

- **Tree paths.** `TreePath.getPath(unit, tree)` searches the whole
  compilation unit on each call; the frontend, the ownership pass
  and the Rust emitter asked it for nearly every node (48 % of the
  samples were `TreePath.<init>`). New `dev.rjc.compiler.TreePaths`
  builds one identity index per unit, from the same scan order, so
  it returns the path `getPath` returns; a tree not in the index
  falls back to the search. The index is held softly: the first
  version held it weakly by unit, but the index refers to its unit,
  so nothing was freed and the test JVM ran out of memory.
- **Wrapper selection.** The emitter searched the whole generated
  Rust text once per table entry (4,670) for `name(`. Now one pass
  collects the names and paths followed by `(` (with each shorter
  path that ends them, so `a::b(` still calls `b`), and a wrapper
  that is added adds the names it calls, as before. The first
  version split paths and lost `RjcItem::java`: four examples failed
  to link, so the test caught it.

Equivalence: the packaged JAR's contents are byte-identical before
and after, and the Rust source is the same (same library cache keys).

Effect on the `RustIntegers` native test with a warm library cache:
162 s → 63 s. The remaining 63 s are about 15 JVM runs of the
example, a few seconds each. A gate run after a change to the
example also runs rustc twice (baseline and x86-64-v3): the run
before this change took 317 s for that test and about 8 minutes in
all; the run after, with a warm cache, about 4 minutes.

### D-2026-12-09-02 — The native example runs structs and `Result`

Implemented 2026-12-09. The generated native example
(`RustIntegers.java`, `RustIntegersApp.java`) now also runs:

- every function of `Saturating`, `Wrapping` and `NonZero` of a
  primitive integer whose inputs and result the example can pass: a
  struct crosses as the integer inside (`new SaturatingI8(a)`,
  `NonZeroI8.tryNew(a).unwrap()` in native code, `._0()` or `.get()`
  back). 903 functions.
- every function that returns `Result<T, TryFromIntError>` with `T` a
  scalar or a 128-bit class: two entries, `isOk()` and the value.
  The 97 `try_from` functions.

So 2729 of the 4670 functions in the compiler's table run as native
code through the FFM and JNI boundaries and agree line for line with
rustc's own output.

Limits:

- Structs of the 128-bit types and functions that return an
  `Option` of a struct are not run yet.
- The example roughly doubled: `rjcVerifyLocal` took about 8 minutes.
  D-2026-12-09-03 brought it back to about 4 by making the packager
  faster, not by splitting the example.

### D-2026-12-09-01 — `TryFrom` between the integers, `TryFromIntError`

Implemented 2026-12-09. The 97 `TryFrom<source> for target` of the
snapshot between the twelve integer types, and class
`dev.rjc.rust.core.num.TryFromIntError`.

- **Body.** A value in the target's range is `Ok` of the same value,
  any other is `Err`. Only the bounds the source can pass are
  tested. Both types in a long: compared as longs; a `u64` or
  `usize` source: compared unsigned; a 128-bit type on either side:
  compared as `BigInteger`. Java names carry the source type, as for
  `From` (`tryFromI32`).
- **The error** holds nothing: one value, all equal, Rust's
  `Display` text. Rust has no public constructor; `error()` is
  public, marked as not a Rust function, for the other packages.
- **Native.** `TryFromIntError` is a native "copy" value (a local
  starts as the error of `u8::try_from(-1i32)`), and a native wrapper
  carries a `Result` by mapping both sides. The 97 functions are in
  the compiler's table; rustc compiles every wrapper.

Verified: 991 rustc cases on the source type's test values (the
first slice ran one wrong: `u32` to `isize` sign-extended, fixed by
converting the exact value). On Java 8, 11, 17 and 22.

Limits:

- The functions run as native code since D-2026-12-09-02.
- `TryFrom` of the `NonZero` types, `TryFrom<u32> for char`
  (`CharTryFromError`) and the float conversions are not provided.

### D-2026-12-08-18 — `ParseIntError`, `IntErrorKind` and `from_str_radix`

Implemented 2026-12-08. `from_str_radix` for the ten primitive
integers and the two 128-bit classes; class
`dev.rjc.rust.core.num.ParseIntError` with `kind()`; enum
`IntErrorKind` with Rust's five variants.

- **One parser.** Rust's parser is one generic function
  (`from_ascii_radix`, `core/num/mod.rs`). Here it is one Java
  function, `ParseIntError.parse(src, radix, signed, bits)`, over
  `BigInteger`; each integer narrows the result. A radix outside
  2..=36 panics. An empty text is `Empty`; a lone sign is
  `InvalidDigit`; a minus is a sign only for a signed type; the
  first character that is no ASCII digit of the radix is
  `InvalidDigit`, the first digit that takes the value out of the
  range is `PosOverflow` or `NegOverflow`. `Character.digit` accepts
  digits of other scripts, Rust does not: the body asks it only for
  characters below 128.
- **The error.** Rust has no public constructor. `ofKind` and
  `parse` are public, marked as not Rust functions, because the
  integers are in another Java package. `toString` is Rust's
  `Display` text.
- **Test values by function.** A string and a radix have no useful
  values by type, so `CASE_VALUES` gives 72 texts and 9 radixes to
  `from_str_radix` alone.

Verified: 7,776 rustc cases (648 per type: the edges of every width
with their neighbours, signs, both cases, spaces, underscores, an
invalid digit before and after an overflow, long runs of zeros,
non-ASCII digits) and 5 for `kind()`. On Java 8, 11, 17 and 22.

Limits:

- Native since D-2026-12-09-04, for string constants.
- The parser allocates `BigInteger` values for every type. Not
  measured.
- `FromStr` (`"7".parse::<i32>()`), `TryFromIntError` and the float
  parser are not provided.

### D-2026-12-08-17 — `u128` and `i128`: an object of two longs

Implemented 2026-12-08. Classes `dev.rjc.rust.primitive.U128` and
`I128`, generated: 280 functions and `MIN`, `MAX`, `BITS` for each
(187 in the first slice, 93 in the second).
This replaces "no 128-bit integer carrier" in the signature rules.

- **Value.** Java has no 128-bit primitive. A value is a final object
  of two longs, the high and the low 64 bits. As for the other
  integers, each Rust method is a static method with the receiver
  first. In native code the value is a Rust `u128` or `i128`.
- **One rule per operation.** The JVM body computes the exact result
  with `java.math.BigInteger` and applies Rust's overflow mode to it
  (`wrapping`, `checked`, `overflowing`, `saturating`, `strict`), so
  `add`, `sub`, `mul`, `neg`, `div`, `rem`, `div_euclid`,
  `rem_euclid`, `pow` and `abs` each have one rule for all modes. A
  remainder overflows where its division does (`MIN % -1`). A power
  above 128 of a base of two or more is not computed: it cannot fit.
  Shifts, rotations, bit counts, byte and bit reversal, `abs_diff`,
  `unsigned_abs`, `signum`, the comparisons and the operator traits
  complete the slice. The operators are the strict forms
  (D-2026-12-08-04).
- **Not Rust functions**, marked so: `ofParts(high, low)`, `high()`,
  `low()`, which Rust writes with casts and shifts, and
  `toBigInteger`, `fromBigInteger`. The first three are in the
  compiler's table, so native code can make and take apart a value.
- **`Duration`** gains `as_millis`, `as_micros`, `as_nanos` and
  `from_nanos_u128`.
- **Second slice.** The functions of the other sign
  (`checked_add_signed`, `wrapping_sub_unsigned` and the like, by
  the same mode rule), `cast_signed` and `cast_unsigned`,
  `strict_shl` and `strict_shr`, `to_be`, `to_le`, `from_be`,
  `from_le`, `ilog`, `ilog2`, `ilog10` and their checked forms,
  `isqrt` (Newton's steps: Java 8 has no `BigInteger.sqrt`),
  `midpoint` (floor for `u128`, towards zero for `i128`),
  `is_multiple_of`, `div_ceil`, `next_multiple_of`,
  `next_power_of_two`, `checked_signed_diff`, `carrying_add`,
  `borrowing_sub`, `carrying_mul`, `carrying_mul_add`, the
  deprecated `min_value` and `max_value`, `From` of `bool`, `char`
  and each smaller integer the snapshot lists, and the six
  byte-array functions over `[u8; 16]`.

- **Third slice: the structs.** `Saturating`, `Wrapping` and
  `NonZero` of `u128` and `i128` are six more classes
  (`SaturatingU128` and the like), 204 functions, from the rules the
  other integers' structs already have: the 128-bit class answers
  what those rules ask of an integer. Only the bodies that use a
  Java operator on the value inside have a second form (`&`, `|`,
  `^`, `~`, the zero of `Default`, the zero test of `NonZero::new`,
  `equals`). `From<NonZero<u64>>` and `From<NonZero<i64>>` exist for
  the 128-bit targets only.

Verified: 46,109 rustc cases for the two types on 11 and 12 values
(the edges, both sides of 2^64, a bit pattern); the functions with
values the example can pass run as native code through both
boundaries, a value crossing as its two halves. On Java 8, 11, 17
and 22.

Limits:

- Speed. Every arithmetic function allocates `BigInteger` values on
  the JVM. Correct first; a two-long form of `add`, `sub`, the
  comparisons and the shifts is the obvious next step. Not measured.
- A value is an object on the JVM (16 bytes of fields and a header)
  where Rust has 16 bytes.
- The structs of the 128-bit types have rustc cases and are in the
  compiler's table; the example does not run them as native code
  yet (D-2026-12-09-02 runs the structs of the primitive integers).
- Not provided yet: the shift operators (`Shl`, `Shr`). `TryFrom`
  came with D-2026-12-09-01. The `unchecked_*` functions are `unsafe fn` and stay
  out. The byte-array functions are JVM only, as for the other
  integers (D-2026-12-08-15).

### D-2026-12-08-16 — `core::time::Duration`

Implemented 2026-12-08. Class `dev.rjc.rust.core.time.Duration`,
generated: 47 functions (30 of its own, 17 of the traits `Add`,
`Sub`, `Mul<u32>`, `Div<u32>`, `PartialEq`, `PartialOrd`, `Ord`,
`Clone`, `Default`) and the constants `ZERO` and `MAX`.

- **Value.** Seconds as a `u64` in a `long` with the same bits, and
  nanoseconds below 1,000,000,000. The class is final and its
  constructor private, so the invariant on the nanoseconds holds as
  it does in Rust. In native code it is `core::time::Duration`
  itself, a copied value.
- **Bodies** follow `library/core/src/time.rs` of rustc 1.94.1 step by
  step (`new` 194, `from_millis` 244, `from_hours` 422, `from_mins`
  450, `abs_diff` 650, `checked_sub` 727, `checked_mul` 783,
  `checked_div` 839, `as_secs_f32` 887, `div_duration_f32` 1128).
  The saturating forms use private helpers that return null instead
  of an `Option`, so they allocate only their result.
- **Native example.** A `Duration` crosses the example's entries as
  its seconds and nanoseconds; every function runs as native code on
  nine values (zero, single steps, carries, the largest values)
  through both boundaries and equals the JVM and rustc's cases.

- **Seconds as a float** (`from_secs_f32/f64`, and `mul_f*`, `div_f*`
  through them). Rust's `try_from_secs!` (time.rs 1560 to 1634)
  refuses a negative value, a NaN and 2^64 or more, and otherwise
  gives the exact value rounded to the nearest nanosecond, a tie to
  the even one. The JVM body computes that with exact decimal
  arithmetic. Besides the usual float values, rustc printed 26 more
  cases for it: the examples of Rust's own documentation, ties, the
  carry into the seconds (`1 - 2^-53`) and both sides of 2^64.

Limits: no `Debug` text (`toString` is Java's default); not provided
are `try_from_secs_*` (needs `TryFromFloatSecsError`), `as_millis`,
`as_micros`, `as_nanos`, `from_nanos_u128` (no 128-bit carrier), the
assigning operators and `Sum`. The float constructors use
`BigDecimal` on the JVM: correct, slow, not measured. A `Duration` is
one more object on the JVM where Rust has two words; not measured.

**Proposed, not implemented: a fixed-length array as a native
value.** The byte-array functions of D-2026-12-08-15 need it. A Java
`byte[]` has no length in its type, so the type of a local in native
code cannot come from the Java type alone. Proposed: the compiler's
table gives the Rust type of the result (`[u8; 4]`), a local declared
from such a call takes that type (a copied value on the stack, no
allocation and so nothing for the memory budget), indexing and
`length` read it, and passing it to `from_be_bytes` checks the type
at build time instead of the length at run time. The alternative, a
`Vec<i8>`, allocates four bytes and loses the length. Blocker: local
types are fixed from the Java type before initializers are lowered
(`JavaScalarControlFlow.lower`).

### D-2026-12-08-15 — Byte arrays of fixed length; functions that follow the build's overflow mode

Implemented 2026-12-08.

**`[u8; N]` is a Java `byte[]`.** `to_be_bytes`, `to_le_bytes`,
`to_ne_bytes` and the three `from_*_bytes` of the ten integers and
two floats (72 functions). The length is part of the Rust type and
not of the Java type, so a function that takes an array refuses one
of another length with a `Panic`, as an `int` that is no `char` is
refused. `ne` is little-endian: every packaged target is. Verified
against rustc on nine byte patterns per length, including the bytes
of a NaN and an infinity; three refusals of a wrong length.

Limit, removed by D-2026-12-15-14: these 72 functions had JVM bodies only. An array is not yet a
value that crosses into a generated Rust function by value, so they
are not in the compiler's table, and a native-designated method that
calls one fails the build (no JVM fallback). Slices and vectors cross
already; the fixed-length array as a value is the missing form.

**`abs`, `pow`, `next_power_of_two`, `next_multiple_of`** have no
mode in their name: in Rust they follow the build
(`#[rustc_inherit_overflow_checks]`). RJC builds native code with
`overflow-checks=on` (D-2026-12-08-04), so they are the strict forms
and an overflow panics. 25 functions; rustc's cases, compiled with
the same flag, agree, and the native example runs them.

Limit: `next_power_of_two` and `next_multiple_of` call their checked
forms on the JVM, which allocates an `Option`; not measured.

### D-2026-12-08-14 — `char`: an `int` code point, checked, with rustc's Unicode tables

Implemented 2026-12-08. Class `dev.rjc.rust.primitive.Char`: 27
functions and 5 constants of Rust's `char`, generated.

- **Carrier.** A Rust `char` is a Unicode scalar value (21 bits, no
  surrogate); a Java `char` is 16 bits. The signature rules already
  carry it as an `int` code point.
- **Invariant.** An `int` can hold what is no `char`: negative, a
  surrogate, above U+10FFFF. Rust has no such value and its functions
  assume there is none. So every function with a `char` argument
  refuses such an `int` with a `Panic`: the JVM body first
  (`scalar`), and the native wrapper with `char::from_u32(..)`
  before the Rust function runs. Nothing is converted unchecked.
- **Unicode tables.** `is_alphabetic`, `is_alphanumeric`,
  `is_numeric`, `is_lowercase`, `is_uppercase`, `is_whitespace`,
  `is_control` depend on the Unicode version. The JVM's tables are
  those of its release (Java 8 has Unicode 6.2), so
  `Character.isLetter` would answer differently per JVM and
  differently from native code. The tables are therefore rustc's own:
  `generate_families.py --rustc` runs a Rust program that asks every
  scalar value and records the accepted ranges in
  `definitions/rust-unicode.tsv` (Unicode 17.0.0 from rustc 1.94.1;
  761 ranges for `is_alphabetic`), and the class holds them as sorted
  arrays, each in a nested class that loads on first use.

Verified: 5,913 cases against rustc for 51 values (ASCII of every
class, the edges of each UTF-8 and UTF-16 length and of the
surrogates, letters, digits and spaces beyond ASCII); for each table
function, the count and the sum of all accepted scalar values equal
rustc's (all 1,112,064 values asked on the JVM); the refusal of seven
ints that are no `char`. On Java 8, 11, 17 and 22. `from_digit` and
`from_u32` also run as native code in the example.

Limits:

- (Closed the same day.) The functions with a `char` argument run as
  native code in the example on the same 51 values, and four ints
  that are no `char` are refused there through both boundaries
  (`RustIntegersApp nochar`, `NativeExecutionTest`).
- The tables are those of the rustc that generated the class. Native
  code built with a rustc of another Unicode version answers by its
  own tables; the generator records the version but nothing compares
  it at build time.
- Not provided: `to_lowercase`, `to_uppercase`, the three `escape_*`
  and `decode_utf16` (they return iterator types without a Java
  class), `encode_utf8` (`&mut str`), `encode_utf16`,
  `make_ascii_*` (`&mut` to a primitive), `UNICODE_VERSION` (a tuple
  of three), `from_u32_unchecked` (unsafe).
- Table lookup is a binary search without an ASCII fast path; not
  measured.

### D-2026-12-08-13 — Float functions whose result Rust leaves open

Implemented 2026-12-08. Until now a float function had a rule only
if Rust and IEEE 754 fix its result exactly. That left out `min`,
`max` and the transcendental functions. They are now provided, 28
functions for each of `f32` and `f64`, under a stated rule instead of
an exact one:

| Functions | What Rust leaves open | JVM body | Test against rustc |
|---|---|---|---|
| `min`, `max` | which zero for -0 and +0 (`intrinsics::minnum`/`maxnum`) | the other argument for a NaN, else `Math.min`/`Math.max` | equal, or both a zero |
| `sin cos tan asin acos atan sinh cosh tanh exp exp_m1 cbrt ln ln_1p log10 exp2 log2 log atan2 hypot powf sin_cos` | precision (the platform's C library) | `java.lang.Math`, for `f32` computed in `double` and rounded | within 1 unit of the last place |
| `asinh`, `acosh`, `atanh` | as above | Rust's own formulas (`std/src/num/f64.rs` 1093 to 1153 of rustc 1.94.1), step by step in the float's type | within 1 |
| `powi` | as above | the squaring loop of compiler-rt `__powidf2` | within 1, see below |

Consequence, stated: for these functions a program may print another
last digit on the JVM than as native code, and native code on one
platform another than on the next. That is Rust's own contract, not
one RJC adds. The native example therefore does not compare them line
for line (no probe); rustc still compiles their native wrappers.

Measured on this machine (rustc 1.94.1, x86_64-pc-windows-msvc, 16
values per argument, JVMs 8, 11, 17 and 22): 11 of the 56 functions
differ from rustc on at least one case, each by exactly 1 unit; the
test prints them. The limit of 1 is that measurement, not a bound
from either specification: `java.lang.Math` allows up to 2.5 for
`sinh` and `cosh`, and the C library promises nothing.

Found: `f32::powi` on this target is a call of `powf` with the power
converted to `f32` (seen in rustc's assembly), so a power `f32` does
not hold exactly is another power: `(-2.5f32).powi(i32::MAX)` is
`+inf`, not `-inf`. The JVM body keeps the power as given; the test
does not compare those cases. `Math.pow` differs from C's `pow` for a
base of 1 with a NaN power and -1 with an infinite power (NaN against
1); `powf` returns 1 as C does.

Limits: other platforms not measured; 16 values per argument is not a
search for the worst case; the byte-array functions wait for the rule
for Java arrays.

Deprecated functions. A function deprecated in Rust (177 rows of the
snapshot) may have a rule: the Java method is `@Deprecated`, and its
native wrapper carries `#[allow(deprecated)]`, so a program that
calls it still builds. `abs_sub` is the first (exact: libm `fdim`).

### D-2026-12-08-12 — Java 8 and 11: class files compiled for Java 17 are rewritten

Implemented 2026-12-08. Owner direction the same day: Java 8 is the
floor and Java 11 is supported; no mechanism is dropped, only defaults
are chosen. `-PrjcJavaRelease=8` or `11` (packager `--java-release=`)
with the boundary `jni` or `both` builds a JAR for that JVM. This
replaces the limit "Java 8 and 11 not attempted" of D-2026-12-08-11.

The sources (generated library, runtime, generated bindings, the
program) use records, sealed interfaces and type patterns; javac has
no target below 16 for them. So javac compiles for Java 17 and RJC
rewrites the class files (`ClassDowngrade`, ASM tree API). Measured
before the design, 175 runtime classes against Java 8: 10 records with
30 `ObjectMethods` call sites, 3 sealed types, 16 nest groups, 92
string concatenations through `StringConcatFactory`, and eight kinds
of library use after Java 8.

| Java 17 class file | Rewritten for Java 8 / 11 |
|---|---|
| record (`java.lang.Record`, `ObjectMethods` bootstrap) | final class under `Object`; `toString`, `equals`, `hashCode` written as methods with the documented results (`Name[a=1, b=2]`, `31 * h + hash`, `Float.compare`/`Double.compare` for floats) |
| sealed type | list of permitted subtypes removed (javac has checked it) |
| nest group (Java 8 only) | removed; a private member another class uses becomes package-private, such a method also final; a private method of the same class is called with `invokespecial` |
| string concatenation bootstrap (Java 8 only) | not rewritten: javac writes it inline with `-XDstringConcat=inline`; a class that still has it is refused |
| any other bootstrap method | refused |
| class-file version | 52 / 55 |

The code of every method stays as javac wrote it; only one branch
target is written by RJC (in `equals`), with a frame equal to the
method's start.

Library use. After the rewrite the packager checks every class,
method and field of the Java library that the classes name against the
release (`JavaApi`), and fails the build with the list. The data is
javac's own for `--release`: `lib/ct.sym` of the JDK that runs the
packager (entries `<releases>/<module>/<class>.sig`, release as a
digit of base 36; read from Temurin 25.0.3). ct.sym omits non-public
classes, so a member inherited through one (the superclass of
`StringBuilder`) is not judged.

The runtime itself no longer names anything after Java 8 (`Java8`):
`Math.multiplyHigh`, `unsignedMultiplyHigh`, `fma` and the range form
of `Arrays.equals` are called through constant method handles where
the JVM has them, so the JIT keeps their intrinsics, and are computed
by methods of `Java8` where it does not; `Cleaner` is `NativeCleaner`
(phantom references, one daemon thread); `HexFormat`, `transferTo`,
`Path.of`, `Optional.isEmpty`, `Objects.checkFromIndexSize` are
written out.

Exception texts. Java 8 words two faults differently:
`ArrayIndexOutOfBoundsException: -1` and `NegativeArraySizeException`
without a message. Native code throws what the JVM it runs on throws:
`JvmFaults` finds both forms once by doing the operations, and the
binding class gives them to the library (`n_style`). This is not a
version test.

Verified (`NativeExecutionTest`, Corretto 1.8.0_432, Microsoft JDK
11.0.33.1, Temurin 17.0.13
and 21.0.4, Temurin 22 as the test JVM, Windows x86-64): the nine
examples from one `both` JAR built for Java 8, with `-Xverify:all`.
On each older JVM the example is compared with its own plain run
there, from the same rewritten classes without native code.
`ClassDowngradeTest`: a program of records (all primitive kinds, NaN,
negative zero, null, arrays), a sealed interface, private access
across nested classes and a lambda prints the same from javac's
classes and from the rewritten ones, for 8 and 11; three refusals.

The library's own tests on the older JVMs. `rustCasesOnJava8`, `11`
and `17` (part of `check`) compile the five generated test classes of
`dev.rjc.rust` for Java 17, rewrite them with the runtime classes
(`ClassDowngrade` has a `main` for this) and run them on a JVM of that
version: every generated function against the value rustc printed.
All pass. The first run found a real difference: the `Debug` text of
a float took its digits from `Float.toString`, which gives the
shortest digits only from Java 19 on (`9.999999E15f` prints as
`9.9999992E15` before). `Java8.shortest` now asks the JVM once
whether its text is the shortest and otherwise finds the digits from
the exact value. Not caught by the examples: they compare a JVM with
itself.

Limits:

- Java 11 was run after the owner installed a JDK (Microsoft
  11.0.33.1): the nine examples pass there too. A machine without one
  fails the gate; `-PrjcSkipJava11=true` skips those runs and prints
  `NOT RUN`.
- A program in such a JAR may use only the library of its release;
  the build says what it uses beyond it. Nothing is substituted for
  the program's own calls.
- A private interface method used by another class, and a subclass
  that declares a method with the name of a widened private method,
  are refused or not detected respectively; neither occurs in the
  tree.
- A new rule of the generators must keep to Java 17 source in the
  tests it writes (no pattern `switch`); `compileOldJvmCases` fails
  otherwise.
- Precedents not read: Retrolambda, D8 desugaring, Jabel,
  JvmDowngrader. The rewrite covers what this tree's class files
  contain, measured, not the general problem.
- Speed on Java 8 not measured.

### D-2026-12-08-11 — Java 17 is the lowest version of a JNI native JAR

Implemented 2026-12-08. `-PrjcJavaRelease=17` (packager
`--java-release=17`) with the boundary `jni` or `both` builds a JAR
whose class files and application sources are for Java 17. The default
release stays 21.

Found by compiling the runtime for release 17; these were all:

| Needs | Where | Now |
|---|---|---|
| record patterns (Java 21) | 18 generated lines of `Option` and `Result`, 2 of `IntResult` | type patterns (Java 16); rules in `generate_families.py` |
| `Math.unsignedMultiplyHigh` (Java 18) | 28 generated lines of `U64`, `USize` | `Java17.unsignedMultiplyHigh`, the same arithmetic over `Math.multiplyHigh` |
| `WrongThreadException` (Java 19) | `NativeHandle`, 2 places | `Java17.wrongThread`: that class where the JVM has it, else `IllegalStateException` with the same message |

The runtime classes outside the foreign-function set are now compiled
for Java 17 (`runtime/build.gradle`), one set for every JAR. Nothing in
the generated Rust or the JNI functions depends on the Java version.

Verified (`NativeExecutionTest`, Temurin 17, 21 and the test JVM,
Windows x86-64): the nine examples from one JAR built for Java 17.
On Java 17 each is compared with the same sources compiled for
release 17 on a plain Java 17 JVM, because the JDK's own text of a
`float` changed in Java 19 (JDK-4511638). `RustIntegers` there runs the
library's JVM bodies of 1,369 functions on Java 17 against the native
results.

Limits and differences:

- **Observable difference before Java 19:** a native object used on
  another thread throws `IllegalStateException`, not
  `WrongThreadException`. Default chosen here; the owner may prefer
  one class on every version.
- `F32.debug` and `F64.debug` give Rust's shortest digits only on Java
  19 and later (the earlier limit); on Java 17 they follow the JDK's
  older text. Not tested on Java 17 beyond the examples.
- The runtime's own tests (the rustc-computed cases) run on the test
  JVM only, not on Java 17.
- `Java17.unsignedMultiplyHigh` is not the JIT intrinsic that
  `Math.unsignedMultiplyHigh` is on Java 18 and later; cost on the JVM
  not measured (native code does not use it).
- Java 8 and 11: see D-2026-12-08-12.

### D-2026-12-08-10 — one JAR for both boundaries is a multi-release JAR

Implemented 2026-12-08. `-PrjcNativeBoundary=both` (packager
`--boundary=both`) builds one JAR that runs on Java 21 over JNI and on
Java 22 and later over the foreign-function API. The default stays
`ffm`.

- The JAR is a JNI JAR (D-2026-12-08-09): class files of version 65,
  the JNI binding class, the library with its JNI functions.
- Under `META-INF/versions/22` it carries the binding class of the
  other boundary under the same name, and the four runtime classes
  that use `java.lang.foreign`. The manifest says `Multi-Release:
  true`. A Java 22 JVM loads the versioned binding class; a Java 21
  JVM does not see it. The JDK's own mechanism (JEP 238) makes the
  choice once, at class loading; no RJC code tests the Java version
  and nothing is chosen per call.
- Every class that calls the binding class is compiled against the JNI
  one. The packager reads both class files and fails the build unless
  their `call_` methods have the same names and descriptors.
- The library is the same file for both; the foreign-function binding
  does not use its JNI functions.

Verified (`NativeExecutionTest`, Windows x86-64): the nine examples
from one JAR print the same as a plain JVM on Temurin 21.0.4 (reports
the JNI library) and on the JVM of the test, Java 22 or later (reports
the foreign-function lookup, not the JNI library).

Limits:

- Application sources in such a JAR are compiled for the release of
  the JAR: Java 21, or 17 (D-2026-12-08-11).
- A class loader that does not read multi-release JARs sees the JNI
  classes on every Java version. That works, but is not the faster
  slice path of Java 22. Mod loaders are not checked.
- `NativeJarAssembler` copies the versioned entries with the rest; a
  combined JAR for several targets was not run.
- Not the default: which boundary a JVM of Java 22 and later should
  use is a measurement, not yet made for slices.

### D-2026-12-08-09 — a JNI boundary for Java 21

Implemented 2026-12-08, first slice. Owner requirement: Minecraft JVMs
are Java 21 and lower, and the foreign-function API is final only in
Java 22. `-PrjcNativeBoundary=jni` (packager `--boundary=jni`) builds
the same program as a native JAR that runs on Java 21; the default
stays `ffm`.

What is the same on both boundaries: the generated Rust of the program,
its exported functions, the fault values, the classes JVM code sees
(native objects, handles, slice rules), the library extraction and its
digest check (`NativeLibraryFile`), and the slice rules (`SliceRules`).

What the JNI boundary adds (`JniBoundary`):

- In the library, one JNI function per exported function
  (`Java_<binding class>_n_<name>`). It calls the exported function.
  A fault result becomes a pending Java exception of the class and
  message the other boundary throws (`FindClass`, `ThrowNew`).
- In the binding class, one `native` method per exported function; the
  class loads the library with `System.load`.
- A slice parameter arrives as array, offset and length. Lent (at most
  4,096 elements, the same limit): the array is held with
  `GetPrimitiveArrayCritical` for the call. Copied: it is held only
  while it is copied to native memory and, if writable, back.
- Class files of version 65. The runtime is compiled in two sets:
  classes that use `java.lang.foreign` for Java 22
  (`runtime/build.gradle`, set `ffm`), every other for Java 21. A JNI
  JAR carries none of the first set.

Two libraries for x86-64, as on the other boundary (added 2026-12-08,
D-2026-12-08-06). The JVM resolves a native method in the first loaded
library that has it, so loading a second library changes nothing by
itself. The library built for x86-64-v3 therefore has one JNI function
the baseline one lacks (`n_adopt`, compiled under
`cfg(target_feature = "avx2")`), which calls `RegisterNatives` with its
own function for every native method of the binding class. The binding
class loads the baseline library, checks its ABI version, asks it for
the processor level (`rjc_cpu_level`), and where that is 3 and
`-Drjc.native.cpuLevel=baseline` is not set, loads the second library,
calls `n_adopt` and checks the ABI version again. `n_built` says which
library answers: the class calls it before (1) and requires 3 after,
so a JVM that kept a bound method fails the load; nothing runs on a
mix of the two libraries unnoticed. `RegisterNatives` is entry 215 of
the table (`jni.h` lines 720 to 722, counted by the same script, equal
in Temurin 21.0.4 and 22.0.2); `JNINativeMethod` is name, signature,
function pointer (`jni.h` lines 180 to 184).

The two array forms of the first ABI (added 2026-12-08). An `int[]`
that native code reads (`READ_ONLY_INTS`) goes through the slice
function: lent when short, copied when long (the other boundary always
copies it). An array that native code makes itself (`OWNED_INT_ARRAY`)
passes its length; the binding admits the payload against the native
memory budget first (`NativeMemoryBudget.admitArray`, now the one
definition for both boundaries), and a fault result is thrown from the
JNI function. With a budget of 0 the JNI JAR throws the same
`OutOfMemoryError`.

Evidence: OpenJDK `jni.h` (Temurin 22.0.2 `include/jni.h`, GPLv2 with
Classpath exception; read, nothing copied): `struct
JNINativeInterface_` lines 214 to 778, entries `FindClass` 6,
`ThrowNew` 14, `GetPrimitiveArrayCritical` 222,
`ReleasePrimitiveArrayCritical` 223; `JNI_ABORT` 2 at line 173. The
indices were counted from the header by script. `unsafe` code: the
calls through that table and the JNI functions themselves; each states
its condition.

Verified (`NativeExecutionTest`, Temurin 21.0.4, Windows x86-64): the
nine examples print the same as a plain JVM (seven in the first slice,
`PrimitiveFamily` and `Arithmetic` since the `int[]` forms below),
among them the
1,369 integer functions with rustc's own values and panics, slices
lent and copied, native objects with the closed, thread, twice and
overlap rules.

Measured: a call costs less than over the foreign-function API (4.3 to
4.7 ns against 5.7 to 8.3 ns), see BENCHMARK-RESULTS.

Limits:

- Java 21 in this first slice; Java 17 since D-2026-12-08-11.
- The x86-64-v3 library is not checked on a processor without AVX2
  (the test host has it); there the binding class never loads it.
- A lent array blocks garbage collection for the call on collectors
  without region pinning; not measured.
- A library loaded by JNI is not unloaded; its extracted file may stay
  in the temporary directory where the system locks it. Not verified.
- The fault messages exist twice (`PackagedNative.fault`, generated
  Rust); the tests compare the two.
- Linux and macOS not verified.

### D-2026-12-08-08 — a panic is caught once, at the exported function

Implemented 2026-12-08 after a measurement. Every wrapper of a Rust
library function that may panic ran its call inside `catch_unwind`
(`__rjc_catch`), also `len` and `as_slice`. rustc could not inline an
element access into its loop: a loop over `index`/`set` cost 4.5 ns per
element against 0.07 to 0.15 ns for the Java loop.

Now `__rjc_catch` calls the function and returns `Ok`; a panic unwinds,
as in Rust, to `__rjc_guard`, which every exported function that may
fail puts around its body (`scalarExport`, `sliceExport`,
`objectExport`, the owned-array exports). The result seen by the JVM is
the same fault as before: native code has no `try`, so nothing between
the call and the export could observe it. A fault raised in a closure
(`__rjc_raise`) arrives at the same guard.

Measured: the same loop 0.077 ns per element (58 times faster), level
with the JIT. Verified: all nine `NativeExecutionTest` examples,
including the 1,369 functions of `RustIntegers` whose panics are
compared with rustc's. The generators' own test prelude
(`tools/generate_families.py`) still catches per call; it checks the
wrappers, not the exports.

Limit: an exported function that the effect analysis calls infallible
has no guard. It calls only library functions classified as not
panicking; a wrong classification would abort the process there.

### D-2026-12-08-07 — native objects: a class is a Rust struct, the JVM holds a handle

Owner decision 2026-12-08 (option 1 of three; "values private so they
can only be modified by methods"), first slice implemented.

```java
public final class Particles implements NativeObject {
    private final VecF64 positions;
    private long steps;
    public Particles(int count) { ... }
    public void step(double dt) { ... }
    public double energy() { ... }
}
```

In a native JAR the fields are a Rust struct (`RjcObject`), the
constructor builds it on the Rust heap, and each method is a Rust
function over `&mut RjcObject`. The class the JVM sees keeps its name
and methods, loses its fields and holds a `NativeHandle`. Data stays in
native memory between calls: no copy, no critical call, no garbage
collector involved. On a plain JVM the class runs as written.

Rules, each a build failure when broken (`NativeJarPackagingTest`):

- The class implements `dev.rjc.runtime.NativeObject` and nothing
  else. It is the primary native source or a helper source in the same
  package; a JAR may hold several (structs `RjcObject`, `RjcObject1`,
  ...; exports of a helper class carry its name: `Tally_new`,
  `Tally_close`).
- Fields are private, not static, without initializer, and hold a
  primitive or a Rust library value that owns its data (`VecF64`,
  `Option<Integer>`); not a Java object, not a slice.
- One constructor, which takes primitives. Methods take primitives and
  slices of primitives (D-2026-12-08-05 applies: lent when short,
  copied when long) and return a primitive or nothing.
- A method may call other methods of the object, public or private
  (`step(dt)`, `this.step(dt)`); the object is passed on as
  `&mut *this`.
- `close()` is generated and cannot be written.

Lifetime and threads (`NativeHandle`), owner defaults accepted:

- `close()` frees the Rust value; try-with-resources works. A call
  after it throws `IllegalStateException`; a second `close()` does
  nothing.
- An object that is never closed is freed by a `Cleaner` after the
  garbage collector finds it unreachable.
- Only the creating thread may call or close it
  (`WrongThreadException`): Rust's `&mut` needs one user at a time.

Difference from the JVM run, by design: on a plain JVM `close()` does
nothing and any thread may call. A program that relies on either is
wrong natively and is told so.

`unsafe` code: the cast of the handle in each exported method and in
`close`. Its conditions are the two checks above plus the fact that
native code never calls back into Java.

Native objects inside native code (2026-12-08). A native object class
is a value type there, like `Vec`: a field of that type is part of the
holder's struct and is freed with it; `new X(..)` in a native method
makes a value owned by the local or field it is assigned to, dropped
at the end of its scope; its methods are called on that local or
field. As for every owned value, a second name for it (`X other =
field`) fails the build, so the one-owner rule of Rust holds and the
Java program cannot observe the difference between a reference and a
value. No handle, no thread check and no boundary call are involved.
A class may not hold itself, directly or through another class.

Native objects as parameters (2026-12-08). A method of a native object
may take other native objects (`absorb(Tally other)`). In Rust the
parameter is `&mut` to the struct. From JVM code the handle of each
argument is checked like the receiver's (closed, thread) and its
address is passed. Rust allows one exclusive reference per object, so:

- from JVM code, the receiver and the object arguments of one call
  must be different objects (`NativeHandle.distinct`,
  `IllegalArgumentException` before native code runs);
- in native code, passing one object twice, or passing a held object
  to a method of its holder, fails the build.

Difference from the JVM run, by design: `a.absorb(a)` works on a plain
JVM and is refused natively. The generated handle field `__rjc` is
package-private so that classes of the package can pass each other.

Not yet (build fails): slices in the constructor; objects as results;
an object parameter together with a slice parameter; object
parameters of static native methods; `this` as an argument; a method
call on a fresh object without a local (`new X(1).get()`); a static method calling a method of the object; sharing
between threads.
Not verified: the cleaner path under memory pressure; a field read
before the constructor assigns it sees Rust's first value (empty
vector, zero), where Java has `null`.

### D-2026-12-08-06 — two libraries for x86-64: baseline and x86-64-v3, chosen at load

Implemented 2026-12-08, following the owner's goal (speed first) and the
measurement in ledger D071. rustc's default x86-64 target uses SSE2
only; the JIT uses what the processor has. For every x86-64 target the
packager now builds the library twice: as before, and with
`-C target-cpu=x86-64-v3` (AVX, AVX2, BMI1, BMI2, F16C, FMA, LZCNT,
MOVBE), stored at `META-INF/rjc/native/<triple>/x86-64-v3/`.

Loading (`PackagedNative.open`), fail-closed:

1. The baseline library is loaded and checked as before.
2. Its export `rjc_cpu_level` reports 3 only when
   `is_x86_feature_detected!` holds for all eight features (this
   includes the operating system's support for AVX state).
3. Only then is the x86-64-v3 library extracted, checked against its
   digest and ABI version, and used. Otherwise the baseline library
   runs. `-Drjc.native.cpuLevel=baseline` keeps the baseline library.

Both libraries come from the same generated Rust source. Results differ
only where Rust allows it; none was found (`NativeExecutionTest` runs
every example with both).

Cost: a second rustc run per x86-64 target and a second library in the
JAR (139 KiB each for the benchmark kernels). Limits: no level above
v3 (AVX-512), none for aarch64; one machine measured; floating-point
`mul_add` and similar may use FMA in one library and a call in the
other, with the same result by IEEE 754, not compared bit by bit beyond
the examples.

### D-2026-12-08-05 — Java arrays reach native code as slices: lent when short, copied when long

Owner decision 2026-12-08 (option B of three), implemented. A native
method takes primitives and slices of primitives: `SliceI32` is `&[i32]`
and `SliceMutI32` is `&mut [i32]` in native code, for all twelve element
types. The caller on the JVM wraps its array (`new SliceI32(array,
offset, length)`); the type says whether native code may write it.

How the array crosses (`NativeJarPackager.sliceBinding`,
`dev.rjc.runtime.bridge.NativeSlices`):

- **At most 4,096 elements in every slice argument: lent.** The call is
  a `Linker.Option.critical(true)` downcall and the native function
  reads and writes the Java array itself. No copy.
- **Longer: copied** to native memory that the thread keeps (up to
  16 MiB; above that, memory for one call), by an ordinary downcall,
  and copied back when native code may write it, also after a fault.
- (Since D-2026-12-24-02 longer arrays are lent too where the call is expected to be short.)
- `-Drjc.native.borrowLimitElements=N` changes the limit; `0` copies
  every array.

Reason for the limit: a critical call writes no thread state and has no
safepoint poll (ledger D071), so a garbage collection requested during
it waits for it. Lending costs nothing per element; copying costs about
0.05 ns per element. The limit bounds the wait when the method is linear
in its arrays. It does not bound a method that loops longer than that:
this is not checked.

Rust's rules at the boundary:

- Two slice arguments over one array that share an element, one of them
  writable, are refused before native code runs
  (`IllegalArgumentException`). On the JVM the same call is allowed;
  bringing Rust's borrow rules to the JVM side is step 2 of the owner's
  order and not done.
- **Not checked:** another Java thread writing a lent array during the
  call. Rust assumes it does not happen. With the limit at 0 native
  code only sees its own copy.
- An owned value (`VecI32`) is not a parameter; the build fails. A Java
  array type (`int[]`) is one since D-2026-12-28-03.

The export clears the upper halves of the vector registers on entry
(`vzeroupper` when the processor has AVX; ledger D071). This and the
construction of the slices are the only `unsafe` code in a generated
library, and are present only when a method has slice parameters.

Limits: Java 22 or later (`critical`); the JNI path for Java 21 and
lower does not exist. One machine measured.

### D-2026-12-08-04 — integer overflow in Rust's operators panics in every build

Owner decision 2026-12-08, implemented. Rust leaves the overflow of
`a + b`, `a - b`, `a * b`, `-a`, `a << b`, `a >> b` and of an iterator's
`sum` and `product` to the build: a panic with overflow checks, the
wrapped or masked value without. RJC fixes it: native code is compiled
with `-C overflow-checks=on` (`NativeJarPackager`), and `I32.add`,
`I32.shl`, `iter.sum()` ... panic on overflow on the JVM too. They are
the same functions as `strict_add` and its family.

Reason: Rust calls this overflow an error, and one program must not have
two results. Java's own operators are not changed: `a + b` in Java wraps
on the JVM and in native code (`wrapping_add`). Who wants a wrapped
result says so, with the Java operator or `wrappingAdd`.

Cost, not measured: a check for each of these operations. The functions
of Rust's library that are compiled into the program follow the flag
(verified: `(1..=50i64).product()` panics in the native example); a
function that Rust's library ships already compiled does not, and none
of the provided functions is one.

### D-2026-12-08-02 — a Rust trait with provided functions is a Java interface

Proposed design, implemented for `Iterator` and `DoubleEndedIterator` on
the JVM. A trait is a generated interface; its required functions are
abstract, its provided functions are default methods written once. The
interface has the type parameters `T` for `Self::Item` and `S` for
`Self` (`S extends Iterator<T, S>`), and a generic Rust type that
implements the trait is a generic Java class with the same parameters
after `T`. The Java type of a chain then names the same nesting as the
Rust type (`Skip<Integer, IterI32>` for `Skip<Iter<'_, i32>>`).

Reason: the earlier form, one class per instance (`IterI32`), cannot
express adapters, because every combination would be a class. The
alternative of tracking Rust types inside the native compiler, apart
from Java types, was not taken now: the compiler derives a Rust type
from the Java type and its type arguments, and this design keeps that.

Native form (implemented for the functions without a closure, see
DEVELOPMENT-INFRASTRUCTURE.md, "Native form of iterators"): a default
method is one Rust function generic over the implementor, and a call of
a Rust function that takes `self` passes the Java local by value, so
that rustc checks the move. The compiler does not check moves itself.
Cost accepted: long generic types that callers hide with
`var`; conditional implementations (`Skip` is double-ended when its
source is) are not expressible.

### D-2026-12-08-01 — Java packages follow Rust's module tree

Owner decision. A generated class is in `dev.rjc.rust.` plus the module
path of its Rust type; primitive types, which have no module, are in
`dev.rjc.rust.primitive`. `Option` and `Result` moved from
`dev.rjc.runtime` to `dev.rjc.rust.core.option` and `.core.result`. The
package is derived from the Rust path, never chosen by hand. Cost
accepted: members shared between packages are public and documented as
not Rust; native code cannot call them.

### D-2026-12-07-07 — `RjcIntVector` and its JVM borrow model are removed

Owner decision. The hand-written `RjcIntVector` duplicated the generated
`Vec*` and slice classes. The JVM ownership checker modelled its slices
through explicit `close()` calls, which generated slices do not have.
rustc checks `Vec` and slice borrows in native code, so the JVM model is
deleted, not ported. Consequence: on the JVM nothing checks borrows of
`Vec*` or slices; the checker still covers `RjcBuffer` and
`RjcOwnedBuffer`. The vector benchmark results of 2026-12-05 stay as
history and cannot be rerun.

### D-2026-12-07-06 — library values in native code are Rust values; panics are typed faults

Decided while lowering the generated library natively.

- A value of a generated library type inside a native method is the Rust
  value itself (`NativeIr.RustValue`), typed from the javac type. It has
  no Java layout and does not cross a native method boundary. rustc
  checks every use; the frontend adds the Java-specific rules (no boxes
  in locals, no reference comparison).
- An owned value (`Vec<T>`) has exactly one local and is only ever
  borrowed as `&mut` for a library call. Java aliasing of it is rejected,
  so Java reference semantics and Rust ownership cannot disagree.
- A library function that is not proved free of panics is called through
  `catch_unwind`; a panic is the typed fault `Panic` and the JVM receives
  `dev.rjc.rust.Panic`. No unwinding crosses the C boundary. The native
  ABI version is 2.
- An allocation failure must not abort the JVM. A `Vec` function that may
  allocate is preceded by `try_reserve`; functions that allocate inside
  std in a way that cannot be preceded have a native body written in the
  generator or no native form.
- Only runtime classes on the compiler's restricted class path are the
  Rust library; a same-named source class is an error. This replaces the
  `NativeLibraryMappings` trust check, which is deleted with the old
  `RjcIntVector` lowering.
- The table of native functions is generated from Rust signatures and is
  compiled by rustc before it is written. `Option` and `Result` are
  generated like every other library type.

Not decided: a native-side memory budget; carrying panic messages;
library values in native method signatures.

### D-2026-12-07-04 — library functions are generated per family

One rule per Rust function produces the Java member, the compiler's
intrinsic row and the differential cases for every type of the family.
In native code a call to a generated member is lowered to the Rust
function itself; the Java body exists for JVM execution only and is
held to the same rustc-computed results. Only functions without a panic
path are callable from native code, because a panic cannot cross the C
boundary. Members whose types have no native representation fail the
build when called from native code.

### D-2026-12-07-03 — signatures are translated by rule, structure is gated

Carrier rules confirmed by the owner on 2026-12-07 and used by the
family generator (D-2026-12-07-04). Originally proposed as a checking tool only. Java signatures
for Rust items come from explicit rules in `tools/rust_signature.py`;
anything without a rule is reported with its reason. Every tagged Java
method is compared with the translation, and an unstated difference
fails the gate. Open decisions before code is generated from the rules:
unsigned integers and `usize` in signed Java carriers, `char` as `int`,
tuples as records. No effect claim (allocation, panic, retention) is
derived from a signature.

### D-2026-12-07-02 — Rust provenance lives in annotations

Owner decision: what a Java declaration provides of Rust is recorded by
`@Rust` on the declaration, not in a central file. A tool derives lists
and coverage by comparing the annotations with a snapshot of the Rust
libraries built from rustdoc JSON. Unknown tags are reported, not
rejected. The goal is that nothing Rust offers is missed by accident:
`ports --missing` is the list of what remains. The annotation states
origin only; correctness evidence remains tests and verification.
Rejected alternative: parsing the source archive, which misses macro
expansions and re-exports. Details in
[the infrastructure document](DEVELOPMENT-INFRASTRUCTURE.md).

### D-2026-12-07-01 — native and strict by default, no JVM fallback

The owner's [native-strict requirements](NATIVE-STRICT-REQUIREMENTS.md)
replace the earlier opt-in model. Inside the configured scope, code is
native and strict unless `@Jvm` says otherwise, and native-designated
code that cannot be compiled fails the build. JVM fallback, budget and
size fallbacks to the Java body, and replay of checked faults on the
JVM are to be removed. Checked failures will return a typed fault and
the generated facade will throw the Java exception. `AGENTS.md` rules
that made strict execution opt-in were changed to match. As of this
entry the code still contains all four fallback mechanisms; the
execution plan orders their removal after typed faults exist.

Typed faults landed the same day: arithmetic and index failures no
longer replay on the JVM. The exception is built in the binding from
the fault kind and operands, so its stack trace starts there. Three
fallbacks remain (missing target, budget denial, array length outside
the native bound).

The remaining fallbacks were removed on 2026-12-07 and selection was
inverted: methods in the native scope are native unless `@Jvm` applies.
Consequences that follow from the rule and are now implemented:

- The packager replaces native method bodies instead of prefixing a
  dispatch. An authored native body left in the class file would be a
  second implementation that JVM code could reach.
- Because unexported native methods have no JVM body, a JVM call to
  one is a build error, and reflection reaches a throwing stub.
- Size and budget limits are runtime validity checks with Java-defined
  errors (`NegativeArraySizeException`, `OutOfMemoryError`). They do
  not select a backend. The earlier four-MiB placement bound existed
  only to route large requests to the JVM and is removed.
- `rjc.toml` cannot weaken the mandatory settings, and cannot request
  enforcement that does not exist (`"error"` for the efficiency
  diagnostics).

- Each library exports its ABI version and the loader checks it
  before binding. A mismatch fails initialization.

Open: native-to-JVM bridges, an ABI version derived from the
signatures, and the earlier policy CLI.

Two failure types now separate rejected source (`UnsupportedJava`) from
broken IR invariants (`InvalidIr`), and `NativeExecutionTest` runs the
packaged examples in the local gate.

### D-2026-12-06-02 — structured statements as the primary native IR

Scalar bodies are a statement tree with labeled loops, scopes and
breaks instead of numbered basic blocks. Java source control flow is
reducible, and generated Rust is source text, so the tree renders
directly to Rust loops that rustc and LLVM optimize as ordinary code.
A control-flow graph is derived from the tree when an analysis needs
one. The registry's terminator kind is retired; `If`, `Loop`, `Scope`,
`Break` and `Return` are statements. Exceptional exits will be added as
statements with explicit handlers, not as block edges.

### D-2026-12-06-01 — stable Rust toolchain and general IR priority

The owner decided that RJC uses the installed stable Rust instead of
requiring the earlier 1.91.0 pin. `definitions/toolchain.json` sets the
minimum release (1.91.0), requires the stable channel, and records the
last verified release (1.94.1, `e408947bf`). The packager, Gradle
report, Stage 2 comparison, library mapping check and CI read this rule.
Pre-release compilers are rejected. The source archive under
`research/upstream/` remains Rust 1.91.0, so upstream line ranges and
fingerprints describe 1.91.0 while build results describe the recorded
toolchain. Refresh the archive before citing source newer than 1.91.0.

The next compiler work is the single general native IR in
[the execution plan](EXECUTION-PLAN.md). The managed snapshot boundary
previously listed as the next task follows it. The owner also permits
restructuring existing code where it gives a clearer design, with
existing tested behavior preserved unless a decision retires it.

### D-2026-12-05-01 — javac frontend and JVM backend

Use attributed javac trees and symbols for the first Java frontend, and javac for
class-file emission. Do not bind the first compiler to javac internals or a
separate bytecode assembler. This follows the pinned OpenJDK 25 implementation
evidence in `docs/RESEARCH-LEDGER.md`: `JavacTaskImpl.parse()` and `analyze()` are
public entry points; `JavaCompiler` runs attribute, flow and desugar before its
generation path; the public tree API exposes the source and symbol information
needed by the prototype. The project already depends on javac-compatible class
files and needs ordinary JVM execution and interoperability. A direct use of the
JDK ClassFile API remains a later backend comparison.

Compatibility compilation is the CLI default. Strict mode is explicit and
currently accepts one top-level class with a single static `main(String[])`,
primitive locals, local `RjcOwnedBuffer`/view resources, selected read/write/move/
borrow operations and `RjcConsole.printInt`. Javac-resolved symbols and the
compiler's own runtime classpath entry are used for these contracts. Strict mode
disables annotation processors, rejects other class members and unknown calls,
and does not publish output on verification failure. `RjcRuntimeContract` metadata
allows the analyzer to treat valid owner/view cleanup as non-throwing; this is a
trusted runtime assumption, not a proof against modified or transformed classes
after compilation. The small supported subset does not establish general Java or
Rust safety.

`@RjcStrict` is a source-retained opt-in for `--policy auto`. The resolver
recognizes class/method annotations in the source unit and recursively checks the
package-info chain for its package and parent packages. Explicit compatibility
conflicts with an inherited strict marker. This is only a strict-mode switch, not
a complete hierarchy of ownership/effect policies or an ownership contract.

Safety can also be selected with `--safety`; the older `--policy` spelling remains
accepted. `--memory managed|deterministic` is an independent axis. Deterministic
mode currently accepts only code that passes both the unresolved-site inventory
and the supported-source verifier. `--optimization off` is the sole implemented
optimizer setting; requests for other presets fail explicitly. Project/module/
package/type/method/resource configuration and `rjc.toml` are not implemented.

### D-2026-12-05-02 — separate policy axes and fail-closed memory requirements

Represent safety, memory and optimization as independent policy decisions. A
strict memory constraint must reject unverified allocation/effect behavior instead
of silently falling back to JVM-managed allocation. The first CLI slice implements
the memory gate only over the existing source inventory and verified subset; it
does not claim broad Java coverage. Optimization presets without implemented,
verified passes are rejected rather than treated as no-ops. This follows the
user-approved direction and the existing fail-closed rule for unproven contracts;
it is not evidence that current RJC infers ownership or improves performance.

### D-2026-12-05-03 — early JVM optimization and proof boundary

Keep the public javac frontend, JVM backend, and checked FFM runtime for explicit
resources. The first allocation optimization runs on class files emitted into
RJC's staging directory. ASM 9.10.1 keeps the compiler on the repository's JDK 22
toolchain. A JDK ClassFile API comparison remains a separate backend experiment.
The default compilation path continues to emit javac's output.

The experimental `scalar-replace-int-arrays` policy authorizes removing the
allocation, its possible `OutOfMemoryError`, and allocation and debugger
observability for the removed local. This invocation disables processors so the
transform consumes javac-produced classes. The pass proves freshness,
non-escape, exclusive local access, bounds, and initialization before modifying
the method. A completed proof is an instruction-level rewrite plan. Scalar cells
live in JVM integer locals, and unwritten cells read as zero. Publishing occurs
after all staged transforms succeed. No runtime ownership handle is generated.
[Java array creation semantics](https://docs.oracle.com/javase/specs/jls/se25/html/jls-15.html#jls-15.10.2)

The prototype's string-named ownership graph remains in use for explicit
resources. To extend this work across branches and calls, define typed places
with stable local or allocation IDs and projections, and attach alias, escape,
initialization, and effect facts at program points. Keep conditional cleanup and
storage selection as distinct consumers. The current straight-line proof is
local to the JVM adapter while those interfaces are defined.

Strict-marker discovery attributes the supplied source set as a group and
retains each annotated declaration and source line for conflicts. It still requests the existing strict
unit gate when a marker applies. Full per-scope verification and cross-module
policy contracts remain M2 work.

### D-2026-12-05-04 — result-use checking before typed lowering

Implement an opt-in result-use check on one attributed javac task before
generation. Read `@RjcMustUse` from the selected method or nominal result type,
including compiled dependencies, and reject a direct discard. Value-returning
lambdas and references continue to pass values through. Use Java's sealed types and switch
in the example to exercise an explicit outcome in ordinary Java. The check neither
changes Java exception behavior nor selects a new storage layout.

The policy applies to the supplied source set and disables annotation processing
in that invocation. Scope integration, inherited contracts, generic
method-reference result substitution, and tracking values after they are stored
or forwarded are later work. Typed residual propagation and cleanup-aware variant lowering need their own
IR and acceptance tests. [Rust and javac evidence](RESEARCH-LEDGER.md)

### D-2026-12-05-05 — standard outcomes and consuming-call contracts

Ship sealed Java `Result` and `Option` as the first standard library outcomes.
Their published JVM representation uses generic records, with a non-null payload
contract and an explicit nullable conversion for optional values. The source
checker enforces direct result use; the audit recognizes standard factory
variants and reports unresolved call and boxing effects. Study a primitive
payload representation before attempting general variant scalarization. The
generic ABI stays available when Java callers need it.

Match the consuming buffer operation by attributed owner, signature, and
versioned trusted runtime metadata. The compiler tracks release on the caller's
place, including known aliases and loans. The exceptional edge before entry
retains the obligation and the edge after entry reflects cleanup. General
consuming contracts will need callee effect and cleanup proofs, with the argument
evaluation order and dispatch target accounted for before a transfer is inferred.
No implicit change to ordinary Java assignment is required.

Develop the standard library together with these compiler facts. Use Rust as the
correctness and performance reference for equivalent workloads. The performance
targets progress from stronger safety with little overhead, through beating
optimized Java where the evidence supports it, toward matching optimized Rust
where technically achievable. When a measurement falls short, investigate
boxing, representation, allocation, dispatch, checks, or backend effects before
selecting a change. Compare any async state machine and executor with virtual
threads and existing asynchronous Java implementations.
[Outcome measurements](BENCHMARK-RESULTS.md#escaping-outcome-representation-2026-12-05)

### D-2026-12-05-06 — scalar local outcomes and primitive JVM boundaries

Keep the generic JVM ABI. Specialize one local success shape at compile time
when the method consumes only its integer payload. Start with exact staged
bytecode patterns for direct payload access and a type-test branch with a
provably known variant. Check the runtime class bytes before trusting the
factory. Preserve the stack order and source lines of the remaining integer
operations. Keep an explicit opt-in for allocation failure and observability.

Offer `IntResult<E>` for escaping integer results whose source API can choose
a primitive payload. The result remains a managed Java record at this boundary.
The consumer can adapt explicitly to a generic result. General tag dataflow,
failure-variant scalarization and exception-aware propagation remain separate
checkpoints. [Compiler guide](../compiler/README.md#local-integer-result-scalar-replacement)

### D-2026-12-05-07 — use unchanged rustc for the first native kernel

Keep the JVM pipeline. Test native execution through a javac-attributed subset
that emits Rust source and invokes the upstream toolchain. A scalar C ABI entry
demonstrates hybrid use while the borrowed slice benchmark runs in Rust with
native-owned input. Direct frontend replacement and MIR provider reuse remain
pinned research experiments. Use the measured dependencies and maintenance
cost of a driver spike before selecting a deeper integration.
[Source audit, decision and reproduction](NATIVE-BACKEND-EXPERIMENT.md)

### D-2026-12-05-08 — native regions through bounded interfaces

Develop the source-to-rustc route as the primary strict native direction.
Use the JVM backend for ordinary Java and for RJC workloads requiring
JVM-managed identity or dynamic classes. The native emitter can keep
verified acyclic scalar calls inside one native class and map a confined
vector to the actual Rust standard library. Rust supplies storage and
destruction. RJC verifies Java-side uses and the semantics of the mapping.

Expose a bounded, synchronous integer slice ABI through FFM. Give callers a
copied heap-array form and a reusable thread-confined native buffer form.
The generated Rust bridge receives a raw address, and the Java facade
guarantees its lifetime and access. Choose a native region based on measured
boundary costs, with setup and cleanup included where they occur. Widening
to concrete records, modules, Cargo libraries or callbacks requires an
explicit ABI and separate correctness tests.
[Boundary measurements](BENCHMARK-RESULTS.md#checked-java-to-native-array-boundary-2026-12-05)

### D-2026-12-05-09 — ordinary Java sources and target-specific distribution

Select native scalar code in the build and generate bindings inside the build
directory. Run attributed Java through the existing Rust source emitter and
compile each requested native target with pinned rustc. Keep Java method
signatures as the call surface. Backend selection and JVM fallback are separate
build policies. Transparent fallback is limited to the verified scalar subset.

Use target-specific JARs built on compatible hosts as merge inputs. Compare
the Java output and source fingerprint before merging. The embedded loader
selects a native payload from the JAR containing its binding and checks its
digest before loading. Reject any manifest declaration without a corresponding
native payload before publishing the merged JAR. Close the library's shared
FFM arena on shutdown before deleting the extraction, since Windows holds
the DLL file open while loaded. [Native JAR distribution](NATIVE-JAR-DISTRIBUTION.md)

### D-2026-12-05-10 — shared ABI and batched native regions

Use one ABI definition for Rust export symbols, C carriers, and Java FFM
descriptors. Generate a Java downcall for each public entry in the selected
class. Resolve helper calls through javac and lower them to Rust calls within
the same region. Reject cycles, external calls, and a second traversal of a
Java array from the same region. A region that copies the array once cannot
reproduce a second pass over the original array.

The read-only slice ABI uses a synchronous call over a fresh, thread-confined
copy. The original Java body handles null inputs, preserving the exception
site inside the region. Only the shim constructs a slice from an address.
The Java bridge provides ordered Java int reads and closes the copy on exit.
This establishes a region contract for later copy, borrow and transfer
strategies. Continue language and build work while measuring each strategy.

### D-2026-12-05-11 — reachable source sets and explicit stable-input memory

Attribute the entry source and enrolled helpers in one javac task. Walk
reachable static methods by their resolved symbols so overloads in helper
classes remain distinct. Generate exports only for the entry class and keep
the helper bytecode in the same JAR for JVM callers. Reject class initialization
and inheritance features that the graph cannot preserve.

Keep Java reads for packaged heap arrays. Provide bulk copying and explicitly
owned reusable native storage for callers that can uphold their lifetime and
stability contracts. Unbounded Java array processing cannot use an FFM
critical downcall. Profile extraction, library loading and FFM linkage before
introducing a persistent library cache or changing when symbols are resolved.

### D-2026-12-05-12 — Rust-owned Java array allocations

Select a Rust-owned allocation when a packaged `int -> int` entry creates
one `int[length]`, optionally fills each index once, and returns through
one verified read-only consumer. The allocation and loop are recognized by
attributed Java symbols. The consumer borrows the slice in Rust, including
when its Java declaration comes from an enrolled helper class. Array identity
and storage stay within the region.

Pass only the length through FFM. Reserve the vector fallibly and initialize
it with zeros or, after proving complete writes before reads, with the fill
values. Rust drops the allocation before returning the integer. A tagged
reservation failure resumes the original Java body before any application
work has taken place. Negative lengths and requests above the per-call
native placement bound use the original Java body. A successful allocation
uses native memory, with resource consumption distinct from the JVM heap.
This contract keeps JVM array-size policy on the Java branch and bounds
one in-flight native allocation to four MiB.

### D-2026-12-05-13 — confined record values and array admission

Enroll record declarations explicitly alongside native helper sources.
Recognize a top-level record with int components and no authored members.
Use javac's attributed canonical constructor and accessor symbols. A
fresh local or each element of a full array fill may use the internal Rust
struct representation. A record array is borrowed by its verified consumer
after the full fill, so JVM default null slots have no observer. Record
references, equality operations and arbitrary calls are outside the supported
shape. No record layout crosses the native ABI.

Assert each native struct's layout width during Rust compilation. Use this
width for the per-call cap and class-loader-scoped admission counter. The
counter limits outstanding requested payload bytes, and is released in
a Java finally block after Rust has destroyed the allocation. A denied
reservation runs the authored Java body before the native region starts.

### D-2026-12-05-14 — typed native operations and shared lowering

Build typed expressions and local bindings from javac symbols before
rendering Rust. Use one reduction operation for proven enhanced-for,
indexed for, and postfix-increment while loops. A new syntax adapter
must preserve evaluation order, bounds and the Java exception path.
The renderer is driven by exhaustive IR operations rather than source
trees. JNI or FFM signatures remain separate from semantic types.

Use the same recursive value type and projection operations for both
local and array-contained records. Each admitted nested component is
fresh, non-null at construction and unobservable as an independent
reference. The initial inline layout width is bounded to 4 KiB per value.
Rust verifies the resulting layout and owns storage and destruction.

Keep the existing JVM ownership graph as an analysis over places, loans
and exits. General typed Java control flow and exceptional effects must
be represented before projecting native or JVM events into a shared
analysis. Keep the native safety registry linked to the sealed IR and
rejection tests. [Contributor guide](NATIVE-COMPILER-GUIDE.md)

### D-2026-12-05-15 — deterministic development automation

Use a scoped machine-readable registry to generate the native safety table.
Verify the output and referenced evidence in a Gradle gate, and compare
the registered scope with actual sealed operations in JUnit. Separate
classification, evidence presence, and execution results. Add further
automation where it removes a demonstrated recurring cost.
Reuse original Javelin tooling where it fits under the owner's permission.
Start with focused source retrieval for the typed control-flow slice.
[Reference and workflow](DEVELOPMENT-INFRASTRUCTURE.md)

### D-2026-12-05-16 — explicit ownership continuation edges

Represent straight-line successors, calls with distinct normal and
exceptional continuations, and method exits in `TypedControlFlow`. An
invoke carries effects that occur only on successful completion. Its
projection to the existing ownership graph preserves the exceptional
state before those effects, without creating a second ownership solver.
Use it for Java ownership statements and resource initialization and
cleanup. It does not opt new Java operations into the native backend.

### D-2026-12-06-17 — checked ownership projections

An ownership location is a whole owner or an aligned, bounded integer
slot. The analyzer tracks initialization, moves, and destruction at the
whole owner. It can distinguish two valid slots on the same base with a
matching extent. It treats unknown base aliases and inconsistent extents
as potential overlap. A reborrow inherits its parent's location.

Java buffer calls use slot locations only when the frontend can recover
the literal capacity of a stable receiver and prove the literal offset.
Other accesses stay whole. Java buffer views still borrow the whole
buffer. Direct owner reads require an unborrowed buffer, in line with
the existing runtime contract. Slot locations do not add a partial
borrow API or bypass FFM checks.

### D-2026-12-06-18 — opt-in native methods and attributed contracts

Add explicit public method selection to native JAR packaging. Generate FFM
dispatch at those entries and verify every reachable native callee. Ordinary
Java source units may resolve JVM types during attribution. Their methods
need separate enrollment as native helpers to enter the native call graph.
A public helper can be lowered internally without creating another ABI entry.
Preserve javac as the compatibility compiler and the existing native carriers.

Associate ownership and conditional cleanup effects with attributed runtime
methods after checking the runtime class bytes and contract version.
Unknown external calls remain managed or rejected according to the
compilation policy. Treat effect inference and automatic region extraction as
separate milestones. [Interoperability design](JAVA-NATIVE-INTEROP.md)

### D-2026-12-06-19 — organize the compiler around feature families

1. Javac provides ordinary Java parsing, attribution, resolution and
   compatibility compilation.
2. RJC verifies Java semantics, representations, places, control flow and
   the effects allowed at a native boundary.
3. RJC lowers verified regions to Rust and generates library mappings,
   ABI bindings and source locations.
4. Pinned rustc compiles the Rust normally and provides its borrow checker,
   destruction, trait solving, optimization and native code generation.
5. The interoperability layer manages memory exchange, errors, loading and
   deployment. The JVM ownership analysis remains responsible for its own
   Java and managed-runtime proofs.

The initial protected primitive inventory includes eight value types and the
unary, arithmetic, shift, bitwise, comparison, equality and short-circuit
operators. Javac checks Java types and definite assignment. Generated tables
describe operator families and carriers. Shared semantic rules implement
promotion, conversions and Rust rendering. Mutable primitive statements use
validated basic blocks. Simple returns and initialized locals use direct
rendering. A general aggregate, shared JVM object or external method
requires separate representation and effect proof.

Nonzero integer proof removes the arithmetic status path. For other integral
division and remainder, Rust propagates a checked Result through the scalar
call graph. An exceptional outcome causes the Java facade to execute the
authored body and produce the Java exception, including the source stack.
This retry is valid for the admitted scalar regions because their native
writes affect locals and their calls remain inside the verified graph.
Arithmetic faults within array regions require their own cleanup and
exception protocol before admission.

<!-- rjc-primitive-scope ea4d736838c39a43cc76ce38ed0690bcfd75c59b91937f93a2343687501264b5 -->

### D-2026-12-06-20 — checked element places in fresh primitive arrays

Reuse the scalar graph for the body after a verified entry allocation.
The allocation uses one fresh primitive array sized by the int entry
parameter. The native Vec starts with the corresponding Java default
values and remains region-local. The existing budgeted owned-array
descriptor passes the length and preserves the JVM retry path.

An attributed index is evaluated once with Java int promotion. A read
uses Rust's checked shared lookup. A simple store evaluates the value
before the checked mutable lookup. A compound store or statement
increment checks and copies the old element first, evaluates the new
value, and then acquires the mutable reference. The reference stays
inside that store.

Bounds and arithmetic faults propagate through the checked graph. The
native local storage is dropped before the retry status leaves Rust.
The original Java body reproduces the exception on the JVM. Only
region-local writes and verified calls can occur in a retryable graph.
Copied JVM input and reference arrays keep their separate admission
rules. Complete fills and reduction fixtures retain their proven forms.

### D-2026-12-06-21 — prove stable origins for indexed read-only helpers

An internal native helper can take one read-only array and primitive
arguments and return a primitive value. It can read by index, use array
length and project default record components out of fully initialized
elements. Generated Rust passes a shared slice and checks each dynamic
index before reading. The borrow lasts for the call.

Only a length-based entry can introduce an owned array. All other array
calls forward the caller's sole array input directly. Starting at each
copied JVM entry, follow those forwarding edges and reject reachable
helpers that require stable storage. Method selection can opt an owner
into native compilation while keeping a separate JVM caller of the same
authored helper. Writes and alias bindings on borrowed arrays are outside
the verified helper subset.

Complete-fill owners preserve their original fast representation for
total operations. If filling or consuming the array can fail, emit a
checked Rust path that owns the Vec through cleanup and returns the
existing JVM retry status. Copied entry points retain the legacy
read-only reduction admission rules.
