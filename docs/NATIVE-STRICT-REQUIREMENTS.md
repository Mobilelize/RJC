# RJC — Native-first Java, strict guarantees, IDE and interoperability

## Purpose

RJC (Rust Java Compiler) should preserve Java as the source language and programming model while using actual rustc, Rust libraries and LLVM for native execution. Minecraft is a major application, not the sole purpose. Developers should not have to rewrite ordinary classes into Rust-style APIs or manually construct bindings. This document updates the earlier roadmap: these are requirements and proposed designs, not claims about current implementation coverage.

## 1. Mandatory execution policy

- All code within the configured RJC compilation scope is native and strict by default.
- Explicit `@Jvm` method, class or package policies designate JVM execution. Define inheritance and override precedence precisely. External dependencies are classified by resolved symbol and version; they are not silently exempted.
- Native-designated code must compile to native machine code or fail compilation. Missing native libraries, ABI mismatches or unsupported platforms fail initialization clearly. No per-call backend selection, automatic JVM fallback or retry after native failure.
- Native-to-native calls stay native. JVM-to-JVM calls stay JVM. Cross-environment calls use generated bindings determined at build time. Dynamic dispatch is allowed but must respect execution contracts.
- `@Jvm` authorizes a boundary, not unsafe memory access or arbitrary effects. `@NativeOnly` additionally prohibits JVM calls, including transitive calls. Names and syntax of annotations are proposals.

```toml
[execution]
default = "native"
fallback = false
explicit_jvm_boundaries = true
[safety]
ownership = "required"
lifetimes = "required"
thread_safety = "required"
external_contracts = "required"
[memory]
implicit_gc = "forbidden"
unbounded_growth = "warning"
unnecessary_allocations = "warning"
unnecessary_copies = "warning"
```

## 2. Preserve Java, change representation

Use javac for parsing, attribution and symbol resolution. Build a general Java semantic IR with types, places, control flow, exceptional edges and effects. Investigate a bytecode frontend for existing libraries and transformed Minecraft classes. Both frontends should share semantic analysis and lowering.

Automatically choose registers, inline structures, owned allocations, arenas, pools, shared ownership or managed handles based on verified usage. Preserve identity, aliasing, nullability, inheritance, initialization, exceptions, synchronization and Java Memory Model obligations where promised. Strict mode may reject Java constructs rather than silently change their meaning. Do not infer exclusive ownership merely because a variable is local. Cyclic graphs need an explicit lifetime strategy or rejection under no-GC policies.

Use actual rustc for native borrowing, lifetimes, drop elaboration, specialization and optimization. RJC remains responsible for correctness of Java-to-Rust lowering and boundary contracts. Never bypass rustc with unsafe code just to make a translation compile.

Map resolved Java library APIs to actual Rust implementations when semantics permit. Examples: ArrayList to Vec-backed storage, ArrayDeque to VecDeque, Optional to Option, compatible maps and sets. Java String has UTF-16 code-unit semantics; Rust String is UTF-8. Java collections have identity, null, equality, ordering and iterator contracts that must be preserved. Generate mappings from canonical definitions; signatures alone do not prove behavior.

## 3. Strict guarantees and allocation policies

Infer ownership, moves, shared/exclusive access, retention, escape, lifetime, mutation, allocation, blocking, exceptions, thread safety and external effects. Unknown runtime values are fine; unknown guarantees that are required by a caller are errors. Analyze transitive dependencies, virtual targets and callbacks conservatively. Explicit contracts require evidence or an auditable trusted boundary.

Separate memory safety from resource efficiency. Native allocation is not inherently bad; unbounded growth, excessive allocations and copies are policy concerns. Support enforceable NoAllocation, NoBlocking, NativeOnly, allocation budgets and deterministic cleanup requirements. Define scope and accounting precisely, including transitive calls and runtime support. If a required property cannot be proved, reject or use an explicitly authorized checked contract, never silently weaken it. Necessary bounds, null, lifetime and synchronization checks remain unless proven redundant.

## 4. Automatic bidirectional interoperability

The same process and CPU do not imply a shared calling convention, object layout, GC protocol or exception model. Rust's default ABI is not a stable external ABI. JVM JIT entry points are implementation-dependent and must not be called as arbitrary C functions. Use supported interfaces first: FFM downcalls for JVM-to-native, FFM upcall stubs or JNI for native-to-JVM. JNI is particularly useful for managed Java objects, virtual methods and callbacks. Reuse existing binding generators where suitable.

```java
public int calculate(int x) {
    return normalize(x) + 1;
}
@Jvm
private int normalize(int x) {
    return ExternalLibrary.normalize(x);
}
```

The compiler emits a native calculate body, a JVM normalize body and a generated bridge. Ordinary Java callers see the original Java signatures through generated facades. Native callers use direct native symbols for native methods. A JVM callback does not change the execution target of its native caller. If NativeOnly is required, this example is rejected.

### Boundary representations

- Primitives: fixed-width ABI types; define boolean encoding, signedness, char as UTF-16 code unit and Java arithmetic semantics.
- Value structures: verified ABI layout, alignment, padding, nullability and conversion. Do not expose arbitrary Rust struct layout as stable ABI.
- JVM objects: JNI local/global references or equivalent managed handles; never cache raw movable JVM object addresses. Respect reference lifetime, thread attachment and GC protocols.
- Native objects: generated Java facades with validated opaque handles; preserve identity and aliasing. Native data has one authoritative owner. Use explicit close/verified lifetimes for deterministic cleanup; Cleaner only as nondeterministic backup where allowed.
- Arrays and buffers: copy when required, otherwise controlled native memory with verified bounds, alignment, lifetime and access permissions. Do not expose mutable Rust references while unrestricted Java aliases can mutate the same storage.
- Callbacks: manage stub lifetime, thread attachment, reentrancy, exceptions and synchronization. Do not hold exclusive borrows or locks across arbitrary reentrant callbacks without proof.
- Errors: translate Java exceptions and Rust Result/panic into defined boundary outcomes. Never allow unsupported unwinding across FFI. Preserve cleanup and Java exception semantics where required.

Generate bindings from one resolved signature and contract model. Use direct native calls, batch work, avoid duplicate state and unnecessary copies. Cache linkage at initialization. A required native method has no JVM fallback. Runtime validity checks are distinct from backend selection.

## 5. IDE and compiler must share authority

Build an incremental semantic service around the compiler's actual rules, not a second independent checker. Integrate IntelliJ first as a proposed priority; support LSP/other editors where useful. Reuse normal Java completion, navigation and refactoring.

Autocomplete should prioritize valid methods and optionally show unavailable ones with explanations. Display native/JVM status, mutation, ownership, allocation, retention, blocking, thread safety and errors. Context matters: a method may be valid generally but prohibited under NoAllocation or a shared borrow. Unknown analysis while typing is provisional, never a verified guarantee.

For an unsupported call, show resolved symbol, source location, dependency path, missing guarantee and possible fixes: find native alternative, implement native mapping, or create explicit @Jvm wrapper if permitted. Never silently insert a JVM boundary. The build compiler remains authoritative even when IDE integration is absent.

Provide hover/inspection of selected representation, allocation placement, ownership, lifetime, GC involvement, generated Rust and boundary calls. Distinguish proven properties from estimates and unknowns.

## 6. One capability registry, generated documentation

Maintain a canonical machine-readable registry keyed by resolved owner, method descriptor, dependency version and applicable generic/representation conditions. Include execution target, implementation mapping, effects, ownership/lifetime rules, restrictions, upstream references, verification evidence and status. Separate registered, implemented, tested and verified-for-current-revision states.

Generate compiler registrations, IDE metadata, searchable documentation, ABI scaffolding and test scaffolding from these definitions. Documentation must describe supported APIs, unsupported APIs, alternatives, guarantees, costs and examples. Coverage gates detect missing operations, stale mappings, stale evidence and generated-file drift. A registry declaration is not proof.

## 7. Minecraft integration

Compile large connected systems rather than individual tiny methods. Preserve Java-facing classes and signatures, with one authoritative state where feasible. Native systems should directly access native storage; JVM callers use generated facades. Direct field access, reflection, identity, inheritance, mixins and dynamic loading require explicit handling. Analyze transformed bytecode or pin and validate transformations; do not silently bypass mod injections. Unsupported native-required transformations fail clearly. Do not promise universal compatibility.

Prioritize chunks, mesh generation, lighting, collision, particles, entity storage and asset processing based on actual profiles. Measure complete workloads, memory, startup and boundary overhead, not just isolated native kernels.

## 8. Implementation order and acceptance criteria

1. Audit existing compiler and remove narrow benchmark-specific abstractions. Establish general semantic IR and canonical operation families.
2. Enforce native/strict defaults and explicit JVM boundaries; remove fallback paths for native-required code. Test unsupported calls and missing native libraries.
3. Generalize signatures and generate bidirectional primitive bridges; verify Java→native→Java→native calls, exceptions and thread behavior.
4. Implement object representation and ownership/effect inference alongside managed/native handles, arrays and controlled shared memory. Test identity, aliasing, stale handles, cleanup, concurrency and reentrancy.
5. Generate standard library mappings and recursive dependency analysis; add bytecode frontend where justified.
6. Expose compiler semantic queries, generate docs and integrate IDE diagnostics, completion and inspection. Verify IDE/build agreement.
7. Integrate real applications, transformed Minecraft classes, Gradle and platform-specific native libraries in one distributable JAR. Verify each supported OS/architecture rather than claiming untested support.

Use actual upstream source and tools; inspect Javelin infrastructure read-only for reusable automation. Implement complete feature families, generate repetitive code, run correctness tests continuously, benchmark meaningful changes against ordinary Java and equivalent handwritten Rust, and continue independent work when blocked. Preserve requirements rather than flawed implementations. Report blockers, unsupported semantics and actual verification evidence. Do not claim all Java can already be compiled natively or that native code is always faster.

## Final objective

Java remains the language. RJC enforces a stricter programming contract and chooses efficient native representations automatically. Rust provides native compiler technology and libraries. JVM execution remains an explicit, interoperable part of the same application, not a silent escape hatch. Developers should see what they can use, why it is valid, and how to fix unsupported code while typing.
