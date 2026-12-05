# RJC — Rust Java Compiler

## Project direction

RJC aims to provide a Rust-equivalent development and execution environment using
Java syntax. Ordinary Java and RJC-verified code must be able to coexist in one
application. Developers should be able to keep performance-critical components in
Java and opt into stronger rules. Rust supplies the reference for language
semantics, compiler mechanisms, standard library design, runtime behavior, and
developer tooling. Minecraft is one intended application.

The approach is source-first: study existing implementations rather than inventing solutions from incomplete knowledge. Research the entire Rust compiler and runtime ecosystem, including features that may not initially appear relevant. Nothing should be silently excluded from research simply because it is difficult to adapt to Java.

For each mechanism, trace its semantics, compiler representation, lowering,
optimization, runtime dependencies, interactions, and upstream tests. Compare
Java equivalents and evaluate JVM, native, or mixed lowering before classifying a
constraint as definitive. Maintain the [Rust capability registry](RUST-CAPABILITIES.md)
with source evidence, implementation, correctness, and performance status.

## Primary source references

- [Rust source code](https://github.com/rust-lang/rust): primary implementation reference.
- [Rust compiler development guide](https://rustc-dev-guide.rust-lang.org/): navigation and architectural context.
- [LLVM](https://github.com/llvm/llvm-project): optimization and native code generation.
- [OpenJDK](https://github.com/openjdk/jdk): Java semantics, JVM behavior, memory, class loading and existing optimizations.
- [Tokio](https://github.com/tokio-rs/tokio) and [futures-rs](https://github.com/rust-lang/futures-rs): async executors, scheduling, wakeups and concurrency.
- [Fabric Loader](https://github.com/FabricMC/fabric-loader) and [Mixin](https://github.com/SpongePowered/Mixin): Minecraft class transformation and dynamic compatibility.
- Horizon and RustCraft: investigate their relevant implementations once the exact repositories and licenses are identified.

## What to study in Rust

These are starting points, not limits on the research scope. Verify paths against the pinned source revision.

| Area | Example source location | Potential RJC application |
|---|---|---|
| Compiler frontend | `compiler/rustc_parse`, `rustc_hir`, `rustc_hir_typeck` | Parsing, type checking and semantic analysis |
| Intermediate representation | `compiler/rustc_middle`, `rustc_mir_build` | Represent control flow, memory and lifetimes explicitly |
| Ownership and borrowing | `compiler/rustc_borrowck` | Prove safe ownership, aliasing and lifetime guarantees |
| Memory and destruction | `compiler/rustc_mir_transform`, `library/alloc`, `library/core/src/ptr` | Allocation strategies, deterministic cleanup and memory safety |
| Generic specialization | `compiler/rustc_monomorphize` | Generate specialized implementations and reduce boxing |
| Optimization | `compiler/rustc_mir_transform` | Eliminate unnecessary operations and improve generated code |
| Native compilation | `compiler/rustc_codegen_ssa`, `rustc_codegen_llvm` | Native machine code, LLVM integration and target support |
| Async/await | `compiler/rustc_ast_lowering`, `rustc_mir_transform`, `library/core/src/future`, `library/core/src/task` | Compiler-generated state machines, suspension, polling and wakeups |
| Concurrency and libraries | `library/std`, `library/core`, `library/alloc` | Threads, atomics, synchronization, collections, I/O and data layouts |

Rust's async language machinery and its executors are separate concerns. Study both rustc's coroutine lowering and external runtimes such as Tokio; do not assume Rust supplies a universal built-in async executor.

## Examples of intended adaptations

**Memory:** For `PlayerData data = new PlayerData();`, determine whether the allocation escapes, whether identity is observable and whether stack allocation, scalar replacement or deterministic cleanup is safe. Otherwise preserve ordinary Java semantics.

**Async:** Investigate lowering an RJC async method into a resumable state machine, retaining only the necessary state across suspension points. Compare Rust futures and executors with Java virtual threads and existing asynchronous APIs before choosing an implementation.

**Dynamic classes:** Investigate compiling transformed Minecraft bytecode after Mixin applies its changes, with runtime compilation or JVM fallback where necessary. Do not assume all classes are known ahead of time.

## Mandatory research and implementation guards

1. Pin source revisions. Record repository, commit, file, symbol and relevant line ranges for every implementation claim.
2. Read actual source and trace callers, callees, invariants and tests. Documentation alone is not implementation evidence.
3. Never invent APIs, file paths, limitations, performance benefits or compatibility problems. Mark unverified claims as hypotheses and distinguish observed facts from inference.
4. Before declaring a feature impossible, identify the exact conflicting Java requirement, demonstrate the conflict with a minimal reproducible example, and investigate alternatives. If evidence is insufficient, say so.
5. Classify each Rust mechanism as directly reusable, adaptable, requiring a new implementation, or incompatible under specific verified constraints. Keep a record of deferred features; do not silently skip them.
6. Preserve Java's observable semantics in compatibility mode. Introduce explicit opt-in RJC rules where stronger ownership, lifetime or concurrency guarantees require different semantics.
7. Check licenses and attribution before copying or adapting code. Open source does not mean unrestricted reuse.
8. Validate with correctness tests, differential tests against Java, generated-code inspection and benchmarks against HotSpot, GraalVM and Rust. Do not claim speedups without measurements.

## Expected workflow

Read source → trace behavior → document evidence → identify Java equivalents and differences → design RJC rules and guards → implement → test → benchmark.

The objective is to adopt as much useful Rust technology as possible, including its async system, rather than limiting RJC to a handful of optimization tricks. Build the compiler and runtime foundation first, then build the modular Minecraft client on top of it.

*Handoff note: This document defines the research direction and proposed safeguards. The source locations are research starting points, not findings from a completed source audit. No performance or compatibility guarantees have been established yet.*
