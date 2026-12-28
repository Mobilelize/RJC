# Compiler: Java to native code

Written by hand. What the native compiler (`compiler/.../nativebridge`) takes from Java, and what it still refuses.
Marks: see [INDEX](INDEX.md#marks). Codes here: `C..` (compiler gap).

## Done (short)

- [x] Primitives, operators, Java's overflow and division rules; loops, branches, exceptions as Java faults.
- [x] Records as structs (inline up to 4096 bytes, nested), small records in one register, records as results.
- [x] Native objects (`NativeObject`) with fields, constructors, methods; handles closed by the JVM.
- [x] Shared arrays (`SharedArray`), slices of Java arrays, small fixed arrays `[T; N]`.
- [x] Rust library values in native code: 11,572 members (Vec, maps, sets, strings, iterators, cells, locks, files, sockets, processes, fmt).
- [x] Lambdas as closures, also capturing; method references to library functions.
- [x] Helper methods in other classes, also returning owned values (Result, Vec, Box, text).
- [x] Guarantees: allocation, recursion, locking, blocking, I/O, loop bounds; critical calls ([GUARANTEES](../GUARANTEES.md)).
- [x] Both boundaries (FFM on Java 22+, JNI on Java 8/11/17/21) in one JAR, x86-64-v3 second library.

## Open: Java constructs

- [x] C01 m Arrays of records, two-dimensional arrays, arrays as results or object fields, arrays with non-constant length. Done (D-2026-12-21-19): any length, arrays of records, arrays as results of helpers and to Java (primitives). Arrays of arrays and arrays as object fields: D-2026-12-25-11. Arrays of records and of arrays to Java, in private object methods, assigned late: D-2026-12-25-13.
- [x] C02 s `f(x)[0]` without a local first (D-2026-12-21-20; `f(x)[0].a()` still needs one).
- [x] C03 m A helper with an array and a library value, or several arrays, also written (D-2026-12-25-12).
- [x] C04 m A helper that only reads a collection takes `&T`: one collection can go to it twice (D-2026-12-25-12).
- [x] C05 m `==` on library enums; record patterns; arrays of library values (X13): D-2026-12-25-14.
- [x] C34 m `switch`, statement and expression, with record patterns: D-2026-12-25-15.
- [x] C35 m `throw` in native code: D-2026-12-25-16.
- [x] C36 l `try`, `catch` and `finally` in native code: D-2026-12-27-05.
- [ ] C38 m Exception classes of the program in native code; `try` with resources; `try` around calls to the JVM.
- [x] C06 s Static fields of native classes that are constants (D-2026-12-21-20); mutable statics stay refused.
- [ ] C07 m Closures over `iterMut` items: filter, inspect, peek, max_by refused (the closure gets `&Item`).
- [x] C08 s `forEach(e -> a.fetchAdd(..))`: a call with a result in an expression lambda (D-2026-12-21-20).
- [x] C09 s A float key of an Ord function now has an RJC message (D-2026-12-21-20).
- [x] C10 s `PeekMut.pop(heap.peekMut().unwrap()) + heap.len()` in one expression (D-2026-12-21-20).
- [ ] C11 m Splice allocates for removed elements even when they are not used.
- [x] C12 m A width or precision from a value in `Fmt.format` (`{:1$}`, `{:.*}`) (D-2026-12-21-20).
- [x] C13 l Sealed interfaces of records, and methods of records, in native code: D-2026-12-27-06.
- [x] C14 l Generic static methods of the program, one copy for each list of types: D-2026-12-27-06.
- [ ] C39 m What D-2026-12-27-06 leaves out: `when`, sealed interfaces inside others, native objects that implement interfaces, generic classes and records, `equals` and `hashCode` of records.
- [x] C15 l Strings joined with `+` and `+=` (D-2026-12-27-03).
- [ ] C37 m `StringBuilder`, `concat`, `repeat` and String fields in native objects.
- [ ] C16 l Threads started by native code (native code starts no threads today: JVM-only rows in std::thread and std::sync::mpsc).
- [x] C17 Maps whose values are not Copy (D-2026-12-19-03).
- [x] C18 Iterators whose items are `&V` of a value that is not Copy (D-2026-12-19-04). Left: giving the lent value back from a lambda.

## Open: analysis (roadmap M2 and on)

- [ ] C20 l General ownership IR for all native code (one graph with value operands, projections, exceptional cleanup).
- [ ] C21 l Effective `@RjcStrict` policy per declaration, inherited markers across source roots, tests for weakening overrides.
- [ ] C22 l Summaries of statically bound helper calls with a worklist over recursive call groups; virtual dispatch stays conservative.
- [ ] C23 m `rjc.toml` precedence and diagnostics with executable tests.
- [ ] C24 l Guarantees phase 3: escape and alias facts, resource limits (`maxAllocations`); `maxInstructions` is reported, not required.
- [ ] C25 l Guarantees phase 4: LLVM metadata from proofs, parallel execution.
- [ ] C26 l Guarantees phase 5: the `GENERATED` stage (optimized code), contracts for external code, transformed classes, a cache of findings.
- [ ] C27 l Snapshot boundary for managed arrays whose writers follow one publication protocol.

## Open: tooling around the compiler

- [ ] C30 l IDE integration: diagnostics, completion and inspection from the same compiler queries (NATIVE-STRICT-REQUIREMENTS step 6).
- [x] C31 m Gradle plugin and `rjc build`: D-2026-12-27-07.
- [ ] C40 s Publish the plugin, compiler and runtime: needs the owner's account; the license is there (D-2026-12-27-08).
- [ ] C43 m Go through docs/LIMITS-AND-POLISH-PLAN.md; first its three small changes (license in JARs, docs of Rust fields, packageNativeJar with the configured Rust).
- [ ] C42 m Put only the runtime classes that a program can reach into its JAR; now about 2.5 MB for any.
- [ ] C41 s Completion inside `.rs` files: write `rust-project.json` for rust-analyzer, with the crates.
- [x] C32 l Cargo dependencies for native code: in Rust files (D-2026-12-27-01).
- [ ] C33 m Rust diagnostics mapped back to Java lines (`rjc-origin` comments exist; mapping is by hand).

## Ideas

- + C16 could reuse the JVM: start threads on the JVM side, run native bodies on them (see [jvm and native together] in memory).
