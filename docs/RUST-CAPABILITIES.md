# Rust capability registry

RJC aims to make the capabilities of Rust available through Java syntax and
ordinary Java interoperability. This registry tracks implementation and evidence
by mechanism. A planned Java equivalent is a research direction. Candidate source
paths listed in pending rows still need caller, invariant, and test traces.
The [upstream manifest](UPSTREAM-SOURCES.md) pins Rust 1.91.0 and OpenJDK 25+36.
Detailed traces, source ranges, licenses, and test history are in the
[research ledger](RESEARCH-LEDGER.md). Performance measurements are pending
unless an entry identifies existing measurements.

## Language and compiler

| Rust capability | Source evidence and disposition | RJC implementation or proposed equivalent | Constraints and verification |
|---|---|---|---|
| Parsing, attribution, type inference | Rust parser, HIR and inference audit pending. javac frontend traced. Reuse javac. | Ordinary Java syntax and symbol resolution. Keep stricter analysis in RJC. | Existing Java compilation tests. Audit Rust inference before introducing added constraints. |
| Queries, incremental compilation, dependencies | Pending `rustc_query_system` and `rustc_incremental` caller audit. | Track provenance and invalidate summaries by source, class, target, and policy. | Compare incremental and clean output before relying on cached proofs. |
| MIR, pass scheduling and dataflow | Traced in ledger. Adapt explicit edge and program-point facts. | Whole-place ownership graphs and a separate JVM proof experiment. Typed projections and neutral IR pending. | CFG fixtures pass. Preserve exceptional flow and source mapping. |
| Result and recoverable errors | `core/src/result.rs` and `rustc_lint/src/unused.rs` traced. Adapt. | Standard JVM `Result`, opt-in direct result-use, audit of factory variants. | Caller-side and mapping tests pass. [Boxing and escape measurements](BENCHMARK-RESULTS.md#escaping-outcome-representation-2026-12-05). Compact storage and complete handling are pending. |
| Option and nullability | `core/src/option.rs` enum, map and residual traced. Adapt. | Standard JVM `Option` with non-null payload, explicit nullable conversion and factory audit. | Absence and null rejection tested. Rust niche and fallback layouts measured. RJC alternative option layout and strict nullness analysis remain pending. |
| Typed propagation and `?` | AST lowering and `Try`/`FromResidual` traced. Adapt. | Explore variant branch and typed early-return operations expressed through valid Java. | Requires conversion rules and tests for cleanup, exceptions, and callbacks. |
| Panic, unwind, abort | Initial `core/src/panicking.rs` entry point and MIR cleanup traced. Full runtime strategy pending. | Retain Java exceptions. Evaluate separate strict panic policies and native unwind contracts. | Verify catch/finally, suppression, process abort, and native boundaries independently. |
| Sum types, discriminants, niches | rustc `layout_of_enum` inspected. Adapt layout proofs. | Java sealed types at JVM boundaries, private scalar/tagged representations as candidates. | Identity, subtype validity, null, ABI and layout evidence required before lowering. |
| Patterns, exhaustiveness, destructuring | javac flow and Rust tests indexed. Rust `rustc_pattern_analysis` audit pending. | Reuse Java record patterns and sealed switch. Explore strict variant/null coverage. | Java division example exercises exhaustive switch. Separate compilation and evolution remain open. |
| Traits, resolution, coherence, associated types | Pending `rustc_trait_selection` and solver traces. | Explore interfaces, extra semantic constraints and associated-type encodings. | Need coherence, ambiguity, erasure, and cross-module evolution tests. |
| Static/dynamic dispatch, trait objects | Pending vtable and monomorphization caller traces. | Compare ordinary JVM linkage, verified specialization and native vtables. | Account for overrides, class loading, reflection and transformed code. |
| Generics, monomorphization and specialization | Pending `rustc_monomorphize` and codegen audit. | Preserve erased JVM signatures at boundaries. Explore primitive or layout-specialized versions. | Measure code size, startup, inlining and boxing. |
| Compile-time evaluation, const generics | Pending `rustc_const_eval` audit. Rust const propagation is traced separately. | Reuse Java constants; evaluate opt-in compile-time evaluation and value parameters. | Define overflow, termination, observable effects, and diagnostic rules. |
| Macros and conditional compilation | Pending `rustc_expand` and `rustc_builtin_macros` audit. | Compare generated Java, hygienic compiler transformations and build-time source selection. | IDE visibility, reproducibility, policy checking and source maps. |
| Diagnostics and debugging | Source spans traced for javac and RJC. Rust diagnostics, debuginfo and debugger adapters pending. | Source diagnostics and line tables now. Explore transformed variables, variants, and native debugging. | Scalar replacement tests check exception lines. Debugger integration pending. |

## Ownership, library and execution

| Rust capability | Source evidence and disposition | RJC implementation or proposed equivalent | Constraints and verification |
|---|---|---|---|
| Moves, places, partial moves, initialization | MIR move paths and argument consumption traced. Adapt. | Whole-place resource analysis, explicit runtime transfer and a compiler-verified consuming argument. Typed field/index projections and general transfer inference pending. | Branch and initialization tests. Consuming calls reject a live loan or a later use of the owner or tracked alias. |
| Borrowing, reborrows, two-phase borrows, regions and NLL | Borrow checker, region inference, and reservation/activation traced in ledger. Adapt. | Checked shared/exclusive views and limited analysis. Infer general loans and region constraints later. | Pinned Rust comparison and Java conflict tests. General joins, re-entry and return lifetimes remain open. |
| Drop, conditional destruction, unwinding | MIR drop elaboration traced. Adapt. | Existing explicit resource cleanup and try-with-resources. Generate conditional cleanup after CFG coverage. | Test success, partial initialization, reverse order, failure and exception suppression. |
| Unsafe boundaries, pointers, pinning | Selected `Pin`/`Unpin` behavior traced. Full pointer validity and unsafe contract audit pending. | Explicit foreign boundaries and bounded FFM. Study pinning only for representations with a valid stability contract. | No unchecked storage access. JVM object movement and native references require separate studies. |
| Allocation, alignment, layout, reuse | Rust vector growth and OpenJDK FFM/HotSpot analyzed. | Checked FFM resources and vector, local array scalar replacement. Compiler-driven placement pending. | Existing RJC FFM and vector measurements. No universal storage or speed guarantee. |
| Box, Rc, Arc, Weak | Selected Arc/Weak lifecycle and thread bounds traced. Box and Rc complete traces pending. | Compare affine resource ownership and runtime shared handles or managed references. | Verify cycles, last release, weak upgrade, and concurrent handoff. |
| Cell, RefCell and shared mutation | Selected borrow counter and guards traced. Adapt. | Runtime borrow checks for explicit buffers, possible compiler-proven cell access. | Java alias and thread contracts remain separate. |
| Collections, iterators, adapters | Vec growth audited; iterator contracts, exact size, fusion, and ownership adapters pending. | Checked integer vector. Investigate typed iterators, specialized loops and contiguous storage. | Measure equivalent array, collection, iterator, and Rust workloads. |
| Owned strings, `HashMap` and `BTreeMap` | Rust `alloc::string`, hash-table backend and `alloc::collections::btree` traces pending. | Compare UTF-8 owned text with JVM strings and study hash/map and ordered-tree layouts for strict code. | Verify encoding, key and ordering semantics, borrowed lookups, capacity behavior, and mixed Java workloads. |
| Closures and capture | Selected coroutine liveness audited. General capture and environment representation pending. | Track capture mode, escape and retained state; compare JVM lambdas and scalarized environments. | Test closures that escape, terminate exceptionally, cross threads, or suspend. |
| Send, Sync, thread transfer | Rust bounds and FFM confinement traced. Adapt. | Existing confined runtime checks. Design static thread permissions and safe handoff. | Test cross-thread lifetime, publication and synchronization. |
| Atomics, locks, channels, scheduling | Pending detailed Rust and ecosystem memory-ordering traces. | Compare VarHandle, Java concurrency, and specialized runtime services. | Stress tests and memory-model evidence before replacing JVM mechanisms. |
| Async, futures, cancellation, executors | Selected rustc coroutine pass traced. Tokio and futures-rs pins and source audits pending. | Compare Java virtual threads with explicit state machines, polling and executor services. | Verify cleanup across suspension/cancellation. Benchmark scheduling and I/O separately. |
| Standard library and tooling | Audits above cover selected core and alloc mechanisms. Broader std, Cargo, rustdoc, formatting, test and lint integration pending. | Reuse JDK/build tooling where semantics fit. Add compiler-aware library services and Gradle integration as proofs mature. | Establish platform and dependency compatibility, useful diagnostics, reproducible builds and external project adoption. |
| JVM/LLVM optimization and intrinsics | Rust MIR constant propagation, HotSpot C2 and local scalar replacement traced. Rust LLVM, Graal and JVMCI audits remain open. | Local array scalarization. Investigate method specialization, check removal and platform intrinsics. | Existing allocation probe found a difference in the interpreter. Both warmed JVM variants allocated zero. |
| SIMD and platform optimization | Pending Rust intrinsics, `std::arch`, SIMD lowering and JVM Vector API source audits. | Verify vectorizable workloads and compare JVM and native lowering. | Require fallback correctness across CPU features and numerical behavior. |
| Native and mixed compilation, linking | Traced rustc frontend, MIR, monomorphization and codegen dependencies. | Standard JVM path and Java-to-Rust native regions for bounded kernels. Packaged regions can allocate Rust-owned arrays and inline confined nested primitive records. | Windows x64 code and boundary measurements. Cross-thread ownership, callbacks, broader targets, typed CFG integration and direct MIR injection remain open. [Evidence](NATIVE-BACKEND-EXPERIMENT.md) |

The current result-use check has correctness evidence from the JVM integration
tests. It performs no representation transformation. Runtime measurements for
typed propagation, nullability, tagged layouts and niche encodings remain pending.
The [benchmark log](BENCHMARK-RESULTS.md) records performance evidence for the
experiments that change executable code or storage.
