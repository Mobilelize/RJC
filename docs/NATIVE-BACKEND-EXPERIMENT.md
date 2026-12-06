# Java-to-Rust native backend experiment

This document records the original experimental subset and its benchmark
setup. For current primitive and control-flow support, see
[native JAR distribution](NATIVE-JAR-DISTRIBUTION.md).

## Decision

Keep the JVM compilation path and develop source translation through rustc as
the primary candidate for strict native regions.
Use public javac APIs for Java name and type resolution, validate a narrow kernel
contract, and lower that contract to Rust source. Compile the output with an
unmodified pinned rustc. This exercises Rust parsing, type checking, MIR,
analysis, optimization, library code, and LLVM as upstream components.

The experiment supports a zero-initialized enhanced-for sum over a single
`int[]` argument and scalar two-`int` methods that return expressions built
from arguments and integer constants using addition, subtraction, or
multiplication. The arithmetic lowers to wrapping `i32` operations. Verified
acyclic static calls between supported methods in explicitly selected sources stay
inside Rust. Compiler-selected classpath resolution resolves the shipped
`RjcIntVector`. A second shape maps one local try-with-resources vector, integer
pushes and a proven in-bounds literal get to Rust `Vec<i32>`.

| Java construct | Native coverage |
|---|---|
| Static methods and calls | One entry class and explicit helper sources. Javac resolves direct calls and overloads to supported methods. Only reachable helpers are generated. Cycles and external calls are rejected. |
| Integer arithmetic | Wrapping addition, subtraction and multiplication. Division by a nonzero int literal truncates toward zero. Dynamic division is rejected. |
| Locals and return | Initialized primitive int locals in array-entry regions, and int returns. General assignment and control flow are pending. |
| Arrays and loops | Enhanced-for, indexed for, and index-postincrement while loops share one checked forward reduction over a read-only int array. A packaged length-taking entry can allocate one array and fill exactly indices `0..length` before borrowing it to a read-only consumer. General indexing, escaped aliases, and mutation through borrowed arrays are rejected. |
| Try-with-resources and exceptions | The standalone local vector shape uses Rust `Vec<i32>`. Packaged null inputs run the original Java body. General exception edges are pending. |
| Java objects and generics | Enrolled records with int or fresh enrolled record components and default members lower to internal Rust structs. Fresh construction and a complete record-array fill prove non-nullness before default accessor calls. Classes with fields, generic instantiation, and identity-sensitive uses remain pending. |

The scalar method generates a named C ABI export. An ordinary Java process
loads the generated DLL with the Foreign Function and Memory API, binds the
signature `(int, int) -> int`, and verifies boundary values with JDK 22-compatible
APIs. The Java test owns the lifetime of the library lookup arena. The scalar
ABI has no Java object, raw pointer, return allocation, or callback.

## Checked array and collection boundaries

Compile `examples/native/` with `.\gradlew.bat :examples:compileNativeDemoJava`.
The Gradle `nativeDemo` source set adds `:runtime` to the example's classpath
so `NativeKernels.java` can import `dev.rjc.runtime.RjcIntVector`. The benchmark
also uses these Gradle-built example classes.

`NativeIntKernel` binds an emitted slice export. A Java heap array can be copied
into a confined scratch allocation per call or into a reusable `OwnedInts`
allocation. Java can also initialize `OwnedInts` directly. It holds initialized,
native-endian `i32` elements and never exposes the segment or address. The
Java binding and buffer are confined to their owning thread. A synchronous
call retains the allocation and does not call back into Java. A heap-array
caller provides a stable input during copying for deterministic results.
The explicit `NativeIntKernel.invokeBulk` path requires the caller to keep
its input unchanged for the call. `OwnedInts.copyFrom` applies the same
bulk copy into reusable thread-confined storage. The packaged compatibility
bridge uses ordinary Java `int` reads.

The generated Rust shim guards nonzero slices against negative lengths,
overflow, null and misalignment before taking a shared slice. Those checks
alone cannot establish pointer provenance or liveness. The Java binding supplies
those invariants by controlling the allocation and aliasing for the entire
call. The raw ABI requires a trusted matching library and the caller invariant
stated in the emitted safety comment. The unsafe operation is scoped to
the shim. The sum operates on a safe Rust slice. The `i64` return
reserves `1 << 32` for a boundary failure, outside the complete `i32` domain.

The local vector lowering uses the standard `Vec::try_reserve_exact` and
`push`, followed by a checked `get`. It proves the requested index from the
number of pushes. Rust handles initialization, allocation and destruction.
The JVM adapter translates reservation failure into `OutOfMemoryError`.
Generated MIR contains drops for the vector on normal and reservation-failure
paths. The vector stays local to the native method. Java-visible native
objects and cross-thread transfers are later boundary designs.

The script displays the originating Java method for primary rustc errors in
generated code. A probe injected a move-then-use into a copy of the emitted
vector code. rustc rejected it with `E0382`, which the script mapped to the Java
`vectorLookup` method. Precise expression spans and translation of arbitrary
Java ownership constructs remain open.

## Reuse assessment

The implementation source below is pinned to rustc 1.91.0
`f8297e351a40c1439a467bbbb6879088047f50b3`, with LLVM 21.1.2 in the toolchain.
License terms and archive hashes are in [Upstream sources](UPSTREAM-SOURCES.md).
RJC emits original code and uses the Rust standard library through its public
API. It does not vendor any compiler implementation or add third-party crates.

| Approach | Source evidence | Current disposition |
|---|---|---|
| Translate Java to Rust source | `rustc_driver_impl/src/lib.rs` 344–383 creates the global context, verifies analysis, and starts code generation. The generated example passed unmodified rustc and emitted typed MIR containing `wrapping_add` and the expected ABI. | **Executable, selected for the experiment.** A small Java semantic adapter can track upstream versions without forking rustc. Rust's checks validate the generated program. RJC remains responsible for the fidelity of translation and for the Java boundary. |
| Replace or adapt the Rust frontend | `rustc_interface/src/passes.rs` 883–975 installs the HIR provider and creates the context with a resolver input. `rustc_ast_lowering/src/lib.rs` 474 onward takes that resolver data and lowers Rust definitions. `rustc_mir_build/src/thir/cx/mod.rs` 21–33 and 75–89 obtain the Rust HIR body and its type-check results. | **Source-traced.** Providing names and trees is only part of the integration. A replacement must also create compatible definitions, type facts, language items, trait resolution and diagnostics in a Rust compilation context. Start with a pinned disposable driver before considering any permanent fork. |
| Feed a typed IR into adapted MIR | `rustc_middle/src/query/mod.rs` 633–653 and 1247–1250 key MIR and borrow checking on `LocalDefId` and store bodies under `TyCtxt`. `rustc_mir_build/src/builder/custom/mod.rs` 32–103 provides internal custom MIR through a Rust source attribute. | **Source-traced.** Query provider substitution is a possible pinned adapter. The installed stable compiler supports MIR emission, and its target libraries do not include `rustc_interface` development metadata. An external stable MIR input path was not demonstrated. Keep a Java/RJC semantic model outside these private types. |
| Reuse borrow checking, lifetimes, drop and optimization | `rustc_borrowck/Cargo.toml` depends on HIR, inference, traits, MIR dataflow and `rustc_middle`. `rustc_borrowck/src/lib.rs` 336–435 gathers moves and computes regions. `rustc_mir_transform/src/lib.rs` 494–512 runs borrow checking before drop-elaborated MIR, while 744–780 provides optimized MIR. | **Direct via source translation** for supported Rust-shaped inputs. A separate MIR adapter would need valid places, Rust type and trait facts, region inputs, cleanup and unwind semantics. Ordinary JVM references and Java exception behavior need explicit RJC contracts. |
| Reuse query infrastructure and native codegen | `rustc_interface/src/interface.rs` 357 exposes the internal query-provider hook; `passes.rs` 958–975 applies it. `rustc_query_system/Cargo.toml` depends on Rust AST/HIR support, spans and diagnostics. `rustc_monomorphize/src/partitioning.rs` 1112–1139 collects and partitions mono items under `TyCtxt`. `rustc_interface/src/util.rs` 308–332 selects LLVM and `rustc_codegen_ssa/src/traits/backend.rs` 39 onward accepts `TyCtxt`. | **Native codegen reused end to end through rustc.** Extracting the query system alone or adding a JVM writer behind rustc's private backend trait was not demonstrated. Keep the existing JVM writer and evaluate code size, Java erasure and JVM linking separately from native monomorphization. |
| Port algorithms and reuse library/runtime services | `library/core/src/slice/iter.rs` 21–29 exposes borrowing iteration; `slice/iter/macros.rs` 152–180 establishes iterator advancement. `library/alloc/src/raw_vec/mod.rs` 344–390 exposes raw capacity reservation. See the capability registry for drops, variants, shared ownership, synchronization and async. | **Direct core slice iteration and integer operations are exercised.** The Rust harness uses a Vec and the usual native runtime. A Rust allocator, executor or collection may back private native storage in a later experiment. Cross-language ownership, aliasing, cancellation and ABI boundaries remain prerequisites. No Tokio integration or Java-port performance claim. |
| Hybrid JVM and native application | OpenJDK `java/lang/foreign/Linker.java` 587–613 and 629–637 describe bound downcalls and address segment lifetime. Rust `library/core/src/slice/raw.rs` 13–34 and 124–138 specifies slice provenance, alignment and bounds. | **Scalar and copied/confined-array interop demonstrated.** The boundary benchmark includes per-call transfer costs and separates setup and destruction for reused buffers. Callback lifetimes, cross-thread sharing and arbitrary Rust-owned Java objects remain open. |

For a deeper reuse experiment, use a pinned `rustc-dev` setup to test a provider
override with an ordinary Rust definition as the initial type anchor. Compare
the exact same kernel with the stable source emitter. Before expanding the
adapter, require evidence that region and drop analysis still runs correctly and
that a second pinned compiler revision can be adopted at reasonable cost.
Use normal rustc source and core libraries for native services where the verified
boundary permits it. Port an algorithm into the JVM side when it needs Java
object semantics or when measured interoperation makes direct native reuse
inappropriate. [Rust capability registry](RUST-CAPABILITIES.md)

For third-party crates, start with explicit audited bindings and an isolated
Cargo package per native module. Pin the toolchain, target, features and
`Cargo.lock`, build through `cargo build --locked`, and report the resolved
dependency and license graph. A target-specific Java facade needs explicit
conversion and ownership contracts for each exposed function. Arbitrary
crate API generation and Tokio/Rayon integration remain unverified. The
prototype uses the pinned compiler and its standard library.

## Reproduce

From the repository root on Windows, select the pinned MSVC rustc with a usable
linker and a JDK 22 or newer:

```powershell
.\benchmarks\native-kernel\run.ps1 -Rustc .\build\upstream-rust-toolchain\rustup\toolchains\1.91.0-x86_64-pc-windows-msvc\bin\rustc.exe
```

The script invokes `:compiler:emitRustKernel`, builds the generated and
handwritten kernels, runs Java FFM checks for scalar graphs, local Vec and arrays, and compares every benchmark
checksum. Outputs under `build/native-kernel/` include the generated Rust, both
Rust assembly files and COFF objects, Java bytecode, warmed HotSpot code dump,
and per-fork timing logs. `objdump -d` decodes the COFF objects. If the JDK has
no `hsdis`, its `[MachCode]` output still provides the address-ordered bytes for
the non-OSR C2 method's `main code` range. Those bytes can be decoded with
`objdump -D -b binary -m i386:x86-64`.
[Benchmark results](BENCHMARK-RESULTS.md#java-to-rust-sum-kernel-2026-12-05)
