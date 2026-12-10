# RJC execution plan

Written 2026-12-06 from the project handoff and an inspection of the live
tree at `714b43a` (step 17). This is the working plan for the general
machinery. [The roadmap](ROADMAP.md) defines the eight phases and
[the phase inventory](../definitions/roadmap.json) is the machine-readable
checkpoint. Update the "Progress" section at the end of each family.

## Owner decisions (2026-12-06)

1. **Rust toolchain.** Use the installed stable Rust. An older pin is not
   required when a later stable release is available. The toolchain is
   still recorded exactly (currently 1.94.1, `e408947bf`, LLVM 21.1.8) so
   results stay reproducible. Use a non-stable toolchain only where a
   feature needs one, and record why.
2. **Refactoring.** The existing code may be restructured or rewritten
   where a clearer design helps. Preserve behavior covered by existing
   tests unless a recorded decision retires it.
3. **Structure.** Borrow project structure and workflow from Javelin
   (read-only reference) where it fits a compiler integration project.
4. **Pace.** Coherent tested families, no approval stops, no repeated
   near-identical benchmarks.

Consequence of decision 1: the source archive under `research/upstream/`
is still Rust 1.91.0. Line ranges and file fingerprints in
`tools/research-topics.json` and the research ledger refer to 1.91.0.
Until the archive is refreshed, source evidence is 1.91.0 and build and
comparison evidence is 1.94.1. Keep the two labelled separately.

## Native-strict requirements (owner, 2026-12-07)

[The requirements document](NATIVE-STRICT-REQUIREMENTS.md) is the
owner's text, copied unchanged. It supersedes earlier direction where
they differ. Decision D-2026-12-07-01 records the change.

| Requirement | Current tree | Work |
|---|---|---|
| Code in the configured scope is native and strict by default; `@Jvm` marks JVM execution | Done for the native source and helpers given to the packager (2026-12-07). `rjc.toml` is validated but does not select the scope | Scope selection from configuration; reconcile `@RjcStrict` (step 2.5) |
| Native code compiles to native or the build fails | Done (2026-12-07): build error with location, reason and fixes | Diagnostics with resolved symbol and missing guarantee per construct |
| No JVM fallback, no per-call backend choice, no retry after native failure | Done (2026-12-07): all four mechanisms removed; native bodies replaced in packaged classes | — |
| Missing library, ABI mismatch or unsupported platform fails initialization clearly | Done (2026-12-07): `PackagedNativeLoadTest`, `rjc_abi_version` | Derive the ABI version from the signatures |
| Native-to-JVM calls through generated bridges | Only JVM-to-native downcalls exist | FFM upcalls or JNI, callbacks, exception translation (step 6) |
| Native objects with Java facades and validated handles | Not present | Step 6 with ownership (step 4) |
| `@NativeOnly`, NoAllocation, NoBlocking, allocation budgets | A 64 MiB admission budget and a narrow deterministic-memory gate | Transitive effect analysis (steps 1.3, 4) |
| Library mappings keyed by resolved owner, descriptor and version | Vec prototype with three operations | Capability registry (step 5) |
| Bytecode frontend sharing analysis with the javac frontend | Not present | Evaluate in step 5; needed for libraries and transformed classes |
| IDE and build share one semantic service | Not present | Compiler query API first, then IntelliJ (step 7) |

Open points the requirements leave as proposals. Defaults chosen here
until the owner says otherwise:

- Annotation names `@Jvm` and `@NativeOnly` are used as written.
- A native allocation over budget throws `OutOfMemoryError` from the
  generated facade. It no longer runs the Java body.
- Java exceptions raised in native code are constructed on the Java
  side from a typed fault (kind plus operands), so class and message
  match the JVM's. This replaces replay.

## Hardening before the rewrite

1. Native execution in the local gate. Done 2026-12-07:
   `NativeExecutionTest` builds each example with rustc, packages it
   without fallback, and compares the run with plain javac output.
2. Separate failure types. Done 2026-12-07: `UnsupportedJava` for
   rejected source, `InvalidIr` for broken IR invariants. Pattern
   fallbacks catch only `UnsupportedJava`.
3. Remaining review findings folded into the steps below: recognizer
   chain and pre-rendered `specialized` strings (step 1.4), registry
   status that does not prove a test passed (step 3.3), tests that
   assert generated text, rustc warnings in generated code, fixed Rust
   local names (step 1.4).

## Where the handoff is out of date

- Tree is at step 17 with 342 JUnit tests reported (handoff says 326).
- `AGENTS.md` already uses feature families and the eight-phase roadmap.
- All eight primitive types, promotions, casts and operators are
  generated from `definitions/primitives.json`.
- A scalar CFG (`ScalarFlow`), composable `Place`, checked owned arrays
  and stable borrowed indexing exist.

So the first assignment in the handoff is partly done. The remaining
work is unification and generalization.

## Restrictions in the current native IR

Found in `compiler/.../nativebridge/NativeIr.java` and `ScalarFlow.java`.

| Restriction | Where | Effect |
|---|---|---|
| Four body shapes | `ScalarRegion`, `ScalarFlow.Graph`, `OwnedRegion`, `Reduction` | Each has its own validation and its own path in `RustKernelEmitter` (1018 lines). New features multiply across shapes. |
| Hard-wired `I32` | `Reduction` contribution, `OwnedRegion` result and length, `Index` | Other result types and long indices need new special cases. |
| One array per region | `OwnedRegion` | No multi-array kernels. |
| Four types only | `Primitive`, `ValueRecord`, `Slice`, `OwnedArray` | No nullable, reference, handle or class type. Java type and native representation are the same object. |
| Narrow writes | `Store` (primitive locals), `WriteElement` (one index, owned primitive element) | No field writes, no writes through nested places. |
| No throw or switch | `ScalarFlow` statements | No throw, switch, or call with an exceptional edge. (Block terminators were replaced by structured statements on 2026-12-06.) |
| Whole-region replay on fault | Result status then JVM re-execution | Sound only while the region has no visible effect before the fault. |
| Two IR worlds | `nativebridge/` vs `ir/` (`TypedControlFlow`, `OwnershipAnalysis`) | Ownership analysis cannot see native regions. |
| Registry generates docs only | `@IrOperation` annotations (earlier `tools/native-ir.json`) | Sealed types, renderer dispatch and test matrices are handwritten. |

## Target structure

Rework toward these packages. Move code as each family lands rather than
in one large rename.

```text
definitions/          canonical JSON: primitives, operations, libraries, roadmap, scope lock
tools/                deterministic generators, rjc_dev CLI, fuzzer driver
compiler/
  frontend/           javac attribution -> Body (one lowering, all statement forms)
  ir/                 Body, Type/Repr, Place, effects, validation, analyses
  ownership/          alias/escape analysis, lowering decisions (uses existing OwnershipAnalysis)
  rust/               Body -> Rust source, source maps, rustc/cargo driver, diagnostics mapping
  abi/                signatures, generated Java bindings, carriers
  packaging/          native JAR, loader manifest, targets
  jvm/                existing JVM passes (kept)
runtime/              loader, memory budget, native-owned storage
tests/                differential fixtures, fuzz seeds, Rust comparisons
```

Javelin patterns to adopt: pinned revisions file, scope file with a lock
and required reason, snapshot plus crosscheck, a gate that separates
classification from behavioral evidence, focused `brief`-style source
queries, generators that record their source and notice.

## Step 0 — Baseline and toolchain

1. Run `rjcVerifyLocal` and the Python tool tests. Record real counts.
2. Replace the hard 1.91.0 requirement with one toolchain definition
   (`definitions/toolchain.json`): minimum version, recorded verified
   version, stability requirement. Consumers: `build.gradle`,
   `compiler/build.gradle`, `NativeJarPackager`, `tests/run_stage2_rust.py`,
   `.github/workflows/native-jar.yml`.
3. Re-run the Stage 2 borrow comparison and Vec mapping witnesses on the
   installed stable compiler. Record any diagnostic differences.
4. Resolve the doc conflict: the status doc names a managed snapshot
   boundary as next task; this plan puts the general IR first. Record in
   the decision log.

## Step 1 — One general IR (phase 1)

1. Single `Body`: typed locals, basic blocks, `Assign(Place, Rvalue)`
   statements, terminators `Goto`, `Branch`, `Switch`, `Return`,
   `Call { normal, unwind }`, `Throw`. Modeled on
   `rustc_middle/src/mir/syntax.rs`.
2. Separate `JavaType` (semantics) from `Repr` (scalar, inline struct,
   owned Vec, shared slice, mutable slice, optional, later managed
   handle). Representation is chosen by analysis, not by the frontend.
3. Per-statement effects: places read and written, allocation, fault
   kind, calls.
4. Lower the old shapes onto `Body`. A reduction is an ordinary loop. A
   full fill is a loop plus an initialization analysis over the CFG.
   Remove `ScalarRegion`, `OwnedRegion`, `Reduction` and `FullFill` once
   their tests pass through `Body`.
5. Fault model. Every checked failure returns a typed fault
   (`Result<T, JavaFault>` with kind and operands) and the generated
   facade throws the matching Java exception. JVM replay is removed;
   the requirements forbid retry after native failure. This is also
   the prerequisite for in-region try/catch/finally.
6. Renderer. Java control flow is structured, so keep the structure and
   emit Rust `loop` and labeled blocks. Done 2026-12-06: the earlier
   renderer emitted an `enum Block` dispatch loop for every body with
   control flow. The structured form is the primary IR; derive a CFG
   from it when a dataflow analysis needs one.

Fallback for 1.4: if the general initialization analysis stalls, keep the
canonical induction-loop recognizer and record the limit.

## Step 2 — Execution policy

1. Scope configuration (`rjc.toml`, proposed keys in the requirements)
   and `@Jvm` on method, class and package with defined precedence and
   override rules.
2. Everything in scope without `@Jvm` must lower to native. Report each
   unsupported construct with resolved symbol, location, missing
   guarantee and possible fixes. Never insert a JVM boundary silently.
3. Remove the four fallback mechanisms once step 1.5 lands. Update
   `NativeExecutionTest`: the zero-budget run then expects the defined
   error.
4. Tests: unsupported call in scope, missing native library, wrong
   platform, tampered library, ABI version mismatch.
5. Reconcile the earlier compatibility and policy CLI (`--safety`,
   `--memory`, `@RjcStrict`) with the new default. Compatibility mode
   remains for code outside the configured scope.

## Step 3 — Automation (parallel with steps 1 and 2)

1. Move the operation registry to `definitions/`. Generate renderer
   exhaustiveness checks, coverage scaffolding, documentation, and
   operator × type × edge-value test matrices from `primitives.json`.
2. Seeded differential fuzzer: generate random valid programs over the
   supported IR family, run javac/JVM and native, compare results and
   exceptions, record seeds, minimize failures.
3. Evidence states kept separate: registered, implemented, test exists,
   test passed. Passed results are read from JUnit XML and keyed to the
   tree hash and toolchain. Stale evidence is reported.
4. `rjc_dev.py find <symbol>` over the upstream archives with a cached
   index. Scope lock adapted from Javelin `PlannedLock`.

## Step 4 — Java families on `Body` (phase 3)

In order, each with positive, negative and differential tests:

1. `switch`, `break`, `continue`, labels, do-while, short-circuit.
2. Arrays of every primitive element type, several arrays per region,
   mutable slice parameters, `long`-safe index checks.
3. Records with any primitive fields, nested; then non-escaping final
   classes with mutable fields.
4. `throw`, `try`/`catch`/`finally`, try-with-resources.
5. Instance methods, static dispatch on final and record types, sealed
   interfaces as closed variants.
6. Generics where erasure and boxing permit; lambdas and closures.

## Step 5 — Ownership (phase 4)

Alias and escape analysis on `Body`, projected into the existing
`OwnershipAnalysis`. `int[] b = a` lowers to a reborrow of the same
storage and never to a second Vec. Cases that cannot be proven stay on
the JVM in compatibility mode and are rejected in strict mode. Map rustc
diagnostics back to Java lines (the E0382 mapping exists; extend it).
No `unsafe` to satisfy the borrow checker.

## Steps 6–9 — Later phases

- **Libraries and Cargo.** Public API metadata is extracted
  (`definitions/rust-snapshot`); mappings come from `@Rust` annotations,
  with semantic adaptations stated in `adapted`. Next: generate whole
  families from rules (see the infrastructure document). Option, Result, String, Box, HashMap, VecDeque
  first. Generated manifest, lockfile and offline build under
  `build/rjc`. Rustdoc JSON output is unstable; evaluate the extraction
  route before committing to a design.
- **Interop.** General signatures (all primitives, records by value,
  mutable slices, result carriers), managed and native handles,
  callbacks, typed errors, automatic region selection.
- **Capability registry.** One machine-readable registry keyed by
  resolved owner, method descriptor and dependency version. It
  generates compiler registrations, IDE metadata, documentation, ABI
  and test scaffolding. Evaluate a bytecode frontend for libraries and
  transformed classes.
- **Native-to-JVM.** Generated upcall or JNI bridges, managed handles
  for JVM objects, native objects behind Java facades, callbacks with
  reentrancy and exception contracts.
- **JNI binding backend (owner request, 2026-12-07).** The bridge uses
  the FFM API, final in Java 22, so packaged JARs need Java 22 or
  later. Add a second generated binding backend over JNI from the same
  signature and contract model, with the runtime classes compiled for
  the oldest supported bytecode level. Target runtimes: Java 8, 17 and
  21 (FFM is preview-only in 21). The Rust kernels are shared; only
  the exported symbols, generated Java bindings and loader differ.
  Select the backend at build time per target runtime, never per
  call. Measure crossing cost against FFM. Java 8 source has no
  records, so record value layouts are unavailable there.
- **IDE.** Compiler semantic queries (status, effects, representation,
  reasons for rejection) used by both the build and an IntelliJ
  integration, so the two cannot disagree.
- **Advanced.** Propagation, traits, iterators, sharing, concurrency,
  async.
- **Production.** Gradle plugin, incremental builds, IDE diagnostics,
  six targets, real workloads.
- **Research side track.** Pin and classify rustc_codegen_jvm,
  java2rust, jni-rs, j4rs and UniFFI in the ledger. Isolated feasibility
  test only; the native backend does not depend on it.

## Working method

- Fast loop: `:compiler:test` and `python tools/rjc_dev.py generate --check`.
- Family end: `rjcVerifyLocal`, Rust comparisons, native JAR examples.
- Update the research ledger, decision log, `roadmap.json` checkpoint
  and the Progress section below after each family.
- Benchmarks only for performance-sensitive changes and integrated
  workloads. Keep negative results.

## Known blockers and risks

- Five non-Windows targets need CI runners. They stay pending until the
  workflow runs there.
- The upstream Rust source archive lags the toolchain (see decision 1).
- Rustdoc JSON stability (step 5).
- General initialization analysis (step 1.4).

## Progress

| Date | Step | State | Notes |
|---|---|---|---|
| 2026-12-06 | Plan | Written | |
| 2026-12-06 | 0.1 Baseline | Done | `rjcVerifyLocal` passed at `714b43a`: 342 JUnit, 5 Python tool tests. |
| 2026-12-06 | 0.2 Toolchain rule | Done | `definitions/toolchain.json`, `tools/rust_toolchain.py`, `RustToolchain.java`; 345 JUnit. CI workflow edited, not run. |
| 2026-12-06 | 0.3 Comparisons on 1.94.1 | Done | Stage 2 borrow fixtures (10) and Vec mapping witnesses passed; primitive native JAR packaged and ran on Java 25. Other JARs, Java 22 and benchmarks not rerun. |
| 2026-12-06 | 0.4 Doc conflict | Done | Decision D-2026-12-06-01. |
| 2026-12-06 | 1.6 Structured flow | Done | `ScalarFlow` is now a statement tree (`If`, `Loop`, `Scope`, `Break`, `Return`); the block-dispatch renderer is removed. Labeled break/continue and labeled blocks added. 347 JUnit; three native JARs ran. One kernel measured 5.39 ms to 0.13 ms. |
| 2026-12-07 | Hardening 1 | Done | `NativeExecutionTest`: three examples built with rustc, packaged without fallback, compared with plain javac and a zero-budget run on Java 22. Missing rustc fails; `-PrjcSkipNative=true` skips visibly and is written to the report. |
| 2026-12-07 | Hardening 2 | Done | `UnsupportedJava`, `InvalidIr`; four fallback catches narrowed. No test or example depended on an IR invariant failure as a fallback signal. |
| 2026-12-07 | Requirements | Recorded | Native-strict requirements copied to `docs/`; plan reordered; `AGENTS.md` updated. No policy code changed yet. |
| 2026-12-07 | 1.5 Typed faults | Done | `JavaFault` in Rust, status and operand payload in `RjcResult`, exception built in `PackagedNative.result`. Arithmetic and index replay removed; `RetryArithmetic` deleted; owned-array ABI returns the result structure. 351 JUnit; direct Rust ABI test passes. Remaining fallbacks: missing target, budget denial, array length outside the native bound (step 2.3). |
| 2026-12-07 | JNI backend | Planned | Added under later phases for Java 8/17/21 runtimes. |
| 2026-12-07 | 2.1–2.4 Execution policy | Done, limits listed | `@Jvm`, `@NativeOnly` (runtime module, class retention). Every method of the native source and its helpers is native unless `@Jvm` applies (method, enclosing type, package). `rjcNativeMethods`, `--native-method`, `rjcNativeFallback=jvm` and `PackagedNative.open(…, fallback)` are removed and refused with a message. All JVM fallbacks are gone: a native method body is replaced in the packaged class (bound methods call the binding; unbound native methods throw), negative length throws `NegativeArraySizeException`, budget refusal and reservation failure throw `OutOfMemoryError`, null array input throws `NullPointerException` at the binding. The four-MiB placement bound is removed; the native memory budget is the only limit. Unsupported native code fails the build with location, reason and fix. JVM code that calls an unbound native method, native code that calls a `@Jvm` method, and `@Jvm` with `@NativeOnly` are build errors. `ScopeConfig` reads `rjc.toml` (`-PrjcConfig`) and rejects settings that weaken or overstate a guarantee. `PackagedNativeLoadTest` covers missing library, digest mismatch, missing digest, unloadable library, unsupported platform missing export and ABI version mismatch (`rjc_abi_version` export, checked in `PackagedNative.open` before any binding). 361 JUnit; gate, stage 2, mapping witnesses and the Rust ABI test pass on Windows x64, rustc 1.94.1, Java 22. Limits: the ABI version is one hand-maintained constant, not derived from the signatures; class- and package-level `@Jvm` are tested only through build errors; `rjc.toml` is validated, not yet used to choose the scope; native-to-JVM calls are rejected, not bridged; step 2.5 (old `--safety`/`--memory`/`@RjcStrict` CLI) is open; CI workflow edited, not run. |
| 2026-12-07 | 3 Automation: Rust provenance | Started | `@Rust` annotation; `definitions/rust-snapshot` (36,363 public items of core, alloc, std for 1.94.1, from rustdoc JSON; a full rebuild reproduced it); `rjc_dev.py ports` with `--missing`, `--find`, `--list`; generated `docs/RUST-PORTS.md` checked in the gate; 6 tool tests. Tagged: `RjcIntVector` (12 of 44 stable `Vec` members), `Option` (3 of 49), `Result` (4 of 39). Third-party crates are not covered. |
| 2026-12-07 | 3 Automation: registries from annotations, all targets | Done | Snapshot rebuilt for the six packaged targets (36,514 items; 21,554 on all targets, 14,960 target-specific; platform modules assigned by module name). `definitions/rust-libraries.json` deleted: `generate_library_mappings.py` derives `RjcIntVectorOperation` (14 rows) from `@Rust` + `instance` and rustc resolves each path. `tools/native-ir.json` deleted: `@IrOperation` on the 21 IR declarations. `PrimitiveOperator` generated with `@Rust` tags (18 integer functions). `ports` adds accounting buckets and `--families` (673 families, 4,280 members). 42 Rust items provided. 361 JUnit, 11 tool tests, gate and Rust comparisons pass. Change in evidence: the hand-written fn-pointer signature witnesses for 3 Vec functions are replaced by path resolution of 14 functions plus snapshot signatures. Not done: signature translator and family generator (tools that write the Java side); effect facts per item; `primitives.json`, `interop-contracts.json`, `research-topics.json` remain hand-written. |
| 2026-12-07 | 3 Automation: signature translator, structure gate | Done, limits listed | `tools/rust_signature.py`: parser for all snapshot function signatures and rule-based Java translation with reasons and notes; snapshot signatures now carry generic bounds and impl parameters. `ports --translate`, `ports --structure`, blocking-type ranking. Gate fails on a tagged method that differs from Rust without `adapted`/`revisit`. 1,282 exact, 2,568 with notes, 16,035 untranslated of 19,885. 22 tool tests. Limits: rules are proposed, not owner-confirmed (unsigned and `usize` carriers); structure check covers methods only; nothing is generated from translations yet. |
| 2026-12-07 | 3 Automation: family generator, first family | Done, limits listed | Owner confirmed the carrier rules (unsigned and `usize` in signed carriers, `char` as `int`, tuples as records). `tools/generate_families.py`: 31 rules give 62 functions and 6 constants in `dev.rjc.rust.I32`/`I64`, the compiler table `RustIntrinsic` (48 native), 4,710 rustc-computed cases, a JVM differential test and a packaged native differential test. Native code calls the Rust function; a function without a native form is a build error. 100 Rust items provided. Limits: rule bodies hand-written and checked on listed values only; panic-freedom judged by reading source; two types. |
| 2026-12-07 | 3 Automation: families from patterns, effect scan, enum and container generation | Done, limits listed | Integer rules rewritten as operation × overflow mode over ten types; `tools/rust_effects.py` derives "cannot panic" from the Rust source (106 proved, 149 unproved) and replaces the hand-set native flag; snapshot signatures write shared type names in full and variant rows record order and discriminant; tuples translate to `TupleN`; `Ordering` generated from its variants; `tools/generate_vec.py` generates `Vec<T>` per element type with capacity and panic behaviour compared with the real Vec. 64 rules, 649 functions, 21 types, 265 native, 39,281 rustc cases, 512 items provided. 364 JUnit, 25 tool tests. Limits: `RjcIntVector` still the class the native compiler lowers; `Vec*`, `Option`, tuples and `Ordering` have no native form; panicking integer functions, mixed-sign functions and floats have no rule. |
| 2026-12-07 | 3 Automation: native library values, native `Vec`, floats, panics | Done, limits listed | `NativeIr.RustValue` (Copy and owned); `RustIntrinsic` generated with 889 rows from Rust signatures and compiled by rustc; fallible calls through `catch_unwind` → `JavaFault::Panic` → `dev.rjc.rust.Panic` (status 5, ABI 2); `Vec` reserve-before-allocate. `Option` and `Result` are now generated (25 functions). Float family (60 functions, exact results only), `FpCategory`, integer `strict_*`, panicking div/rem modes, `div_euclid`, `rem_euclid`, `ilog2`, `wrapping_pow`, `Ord` for integers. 939 functions, 79,109 rustc cases; 671 functions run natively against rustc values. Native compiler no longer lowers `RjcIntVector`; `NativeLibraryMappings`, `RjcIntVectorOperation`, `generate_library_mappings.py` and their Gradle tasks deleted. **Blocker, exact:** `RjcIntVector` itself is not deleted — `JavaOwnershipControlFlow` (30 references, its tests, a JMH benchmark) models borrowed slices and split views that `VecI32` does not have; needs a generated slice family first. Open: native memory budget for `Vec` growth, effect scan beyond integers, closures in native code, library values across native method boundaries. |
| 2026-12-07 | 3 Automation: slice family | Done, limits listed | `tools/generate_slice.py`: 19 rules give `SliceI8` … (`&[T]`) and `SliceMutI8` … (`&mut [T]`), 300 functions; `Vec` gains `as_slice`, `as_mut_slice`, and `extend_from_slice` takes a slice. Translator: slice classes per element type, and a method's own generic fixed by the rule (`get` with a `usize` index). Native: slices are Rust references (`RustValue` access COPY, OWNED, REBORROW); rustc rejects a stale view and the build fails (tested). 1,259 functions, 84,439 rustc cases, 1,219 native rows, 368 JUnit. |
| 2026-12-07 | Retire `RjcIntVector` | Done (owner chose b) | Deleted `RjcIntVector`, `RjcIntVectorTest`, `IntVectorExample`, `RjcIntVectorBenchmark`, task `runIntVectorExample`, the vector model in `JavaOwnershipControlFlow` (92 lines) and its 10 tests. 337 JUnit. Decision text before deletion: | The JVM checker `JavaOwnershipControlFlow` ends a loan only at `close()`; generated slices have none. Either (a) give the checker loans that end at the last use of a view and port its 10 vector tests, example and benchmark, or (b) remove the vector model from the JVM checker, since rustc checks these borrows natively, and keep the 2026-12-05 benchmark results as history. Recommendation: (b). |
| 2026-12-08 | 3 Automation: slice index and iterator | Done, limits listed | `index`, `set` (`Index`, `IndexMut`) and `iter` on slices; `SliceIterI8` … = `core::slice::Iter<'_, T>` with 13 rules (`next`, `nth`, `count`, `last`, `min`, `max`, `all`, `any`, `position`, `len`, `next_back`, `nth_back`, `as_slice`). Translator: classes per instance of a generic type. 1,439 functions, 89,189 rustc cases, 1,369 native rows; native `RustVectors.iterate` equals plain Java. Limits: closures not native; no adapters, `sum`, `iter_mut`, `for (x : slice)`; gate does not resolve associated types. |
| 2026-12-08 | 3 Automation: reach measurement, packages | Done | `ports --reach`: 4,184 stable functions on all targets; 2,363 have a Java signature, 2,164 native-typed, 703 provided, 1,461 not; top missing rule is classes for more Rust types (895). Generated classes moved to packages that follow Rust's module tree (`dev.rjc.rust.primitive`, `.core.cmp`, `.core.num`, `.core.option`, `.core.result`, `.core.slice`, `.alloc.vec`); `Option` and `Result` left `dev.rjc.runtime`. |
| 2026-12-08 | 3 Automation: integer families, `Saturating`, `NonZero` | Done, limits listed | 68 integer rules (mixed-sign add and sub in five modes, Euclid modes, `saturating_div`, `pow` modes, `ilog`, `isqrt`, `midpoint`, carries, `div_ceil`, multiples, endianness, ASCII of `u8`) give 411 functions; float `midpoint`. `STRUCTS`: a struct function is the integer function on the value inside, 48 rules give 350 functions on `SaturatingI8` … and `NonZeroI8` …. Table rows moved to the resource `rust-intrinsics.tsv` (JVM method size limit). Generator removes generated classes no rule produces. Slice iterator renamed `IterI8` …. 2,200 functions, 149,084 rustc cases, 2,150 native rows, 1,072 run natively. Next in this family: `Saturating` operators (needs associated types in the gate), struct constants, `char`. |
| 2026-12-08 | 3 Automation: trait associated types in the gate | Done, limits listed | Snapshot records on each implementation row its type parameters and associated types, on each trait row its parameter defaults and supertraits; an implementation for `&T` is listed as such (it was listed as one for `T`). `rust_signature.implementation`, `project`, `fixed_types` resolve `Self::Output`, `Rhs`, `<A as Trait>::Name`. Stated differences 151 → 10. `Saturating` operators as methods: 10 rules, 95 functions, all equal to rustc. Slice `get`/`index` types derived, not stated. 2,295 functions, 157,652 rustc cases. Next: use implementation rows in `ports --reach`; assigning operators need a mutable place. |
| 2026-12-08 | 3 Automation: trait functions in `ports --reach` | Done | `trait_reach`: one row per stable implementation and trait function, translated with the implementation's types. 20,219 pairs, 9,788 with a Java signature, 7,326 native-typed, 134 provided. Largest ready groups: `Iterator` (3,141), `Clone` (484), `Shl`/`Shr` (888), `PartialOrd`/`PartialEq`/`Ord` (748), `From` (206). Translator takes the implementation's type parameters as generics and reads a self-naming fixed type once. Next rules by this measurement: comparison and `Clone`/`Default` for the existing classes, `Wrapping` as a third struct, shifts of `Saturating`-like structs, `From` between integers. |
| 2026-12-08 | 3 Automation: comparison, `Clone`, `Default`, `From`, `Wrapping` | Done, limits listed | `PartialEq`, `PartialOrd`, `Clone`, `Default` for integers, floats and the three structs; `From` between `bool`, integers and floats (46, source type in the Java name); `Wrapping<T>` with operators and `Shl<usize>`/`Shr<usize>` (250). A rule may name a trait with arguments. 2,929 functions, 209,634 rustc cases, all equal on the JVM at the first run. Snapshot correction: 2,735 implementation rows were listed under a type they are not for; removed (33,452 items). Rust test program split into one function per member: rustc time from over 20 minutes to 36 seconds. No rule on purpose: `Shl`/`Shr` of plain integers (build-dependent overflow). Next: assigning operators need a mutable place; `Ord::clamp`; iterator family beyond slices. |
| 2026-12-08 | 3 Automation: iterator family, JVM side | Done on the JVM; native form open | `tools/generate_iter.py`: `Iterator<T, S>` and `DoubleEndedIterator<T, S>` as interfaces, 10 consuming functions and 9 adapters written once as default methods, 9 adapter classes; slice iterators implement the interface (D-2026-12-08-02). 84 chains, 5,040 rustc cases, equal at the first run. Structure gate reads `T`/`S` of a trait interface as `Self::Item`/`Self`. Negative test: an adapter in native code fails the build. Next: native form (a call that moves its receiver, wrappers generic over the iterator, one conversion from a Rust item to its Java value); then `max`/`min`/`sum`, `peekable`, `take_while`, more double-ended adapters. |
| 2026-12-08 | 3 Automation: iterator family, native form | Done for functions without a closure | Table column `moves` and `StaticCall.moves`: a Rust function that takes `self` receives the owned local by value and rustc rejects a later use (E0382 test). 21 generic wrappers (`fn __rjc_iterator_skip<I: Iterator>`) and the `RjcItem` trait for items; type templates for seven adapter classes. Example `RustIterators` equal in plain Java and native runs. Open: closures in native code (`map`, `filter`, `fold`, ...), an iterator as method parameter or result, items other than integers. Next by reach: closures (needed by most of what is left of `Iterator`), or `max`/`min`/`sum`/`peekable`/`take_while` on the JVM. |
| 2026-12-08 | 3 Automation: closures in native code | Done for a lambda with one expression that cannot fail | IR `Closure`; lowering in `RustKernelEmitter.closure` for `Predicate`, `Function`, `BiFunction`, `Consumer`; wrappers for `map`, `filter`, `all`, `any`, `position`, `find`, `fold`, `reduce`; inferred types for locals of `Map`/`Filter` (D-2026-12-08-03). Example `RustIterators.closures` equal in plain Java and native runs; two negative tests. Open: lambda bodies that may fail (so `for_each` with `vec.push`), block bodies, method references, calls of program methods inside a lambda, boxed conditionals. Next: iterator functions that the closures unlock on the JVM and natively (`take_while`, `skip_while`, `map_while`, `filter_map`, `flat_map`, `inspect`, `max_by_key`, `sum`, `collect` into `Vec`). |
| 2026-12-08 | 3 Automation: iterator functions with closures | Done | 23 rules in `tools/generate_iter.py`: adapters `take_while`, `skip_while`, `map_while`, `filter_map`, `fuse`, `inspect`, `peekable` (+ `Peekable::peek`, `next_if`), searches `find_map`, `max_by_key`, `min_by_key`, `max_by`, `min_by`, and `rfind`, `rfold`. JVM: 174 chains, 15,750 rustc cases, equal at the first run. Native: all but `inspect`; example `RustIterators.searched`. Not ported, each with its reason in DEVELOPMENT-INFRASTRUCTURE.md: `max`/`min`/`sum`/`product`/comparisons (need `Ord`/`Sum` of the item), `collect` (result class depends on the item), `flat_map`, `cycle`, `scan`, `try_*`. Next candidates: lambda bodies that may fail (gives `for_each`, `inspect`, `cmp` in a lambda); `sum`/`max`/`min`/`collect` as rules of the slice iterator classes; iterators of `Vec` and of ranges. |
| 2026-12-08 | 3 Automation: ranges, `Vec::into_iter`, `collect` | Done | `tools/generate_sources.py`, 12 rules x 10 integer types: `Range*` (the iterator itself, O(1) `nth`/`count`/`last`/`max`/`min`), `IntoIter*`, `Vec*.intoIter`, `Vec*.fromIter` (Rust's `collect`), `Vec*.extend`. 10,460 rustc cases equal at the first run; native example `RustIterators.sources` equal including capacity; negative test for a vector used after `intoIter`. Table column `moves` now `NONE`/`ALL`/`REST`. Decided: capacity after `fromIter`/`extend` grows as by `push` on both sides (Rust leaves it unspecified); no `sum`/`product` (build-dependent overflow). Open: `RangeInclusive`, `RangeFrom`, `Vec::drain`, `IntoIterator` arguments (a `Vec` or slice where an iterator is expected), lambda bodies that may fail. |
| 2026-12-08 | 3 Automation: lambda bodies that may fail | Done | A fault in a lambda unwinds (`__rjc_raise`) to the fallible Rust library function that called it, which returns the same fault (D-2026-12-08-03 amended). Lambdas may now divide, read arrays, call fallible Rust functions (`vec.push`, `I32.cmp`) and methods of the program. `for_each` and `inspect` native. Example `RustIterators.effects`: 20 numbers, 18 panics, 4 divisions by zero, equal in both runs; negative tests for a block lambda and for a vector used while a closure holds it (E0499). Open: block lambdas, method references, boxed conditionals, `RangeInclusive`, `IntoIterator` arguments. |
| 2026-12-08 | 3 Automation: block lambdas and method references | Done | A lambda's block is lowered by `JavaScalarControlFlow` (any result type, own local names) into the closure's fallible function; `Closure` holds an expression or a `ScalarFlow.Graph`. Method references to a static method of the program, a Rust library static function, or a method of a local. Example `RustIterators.blocks`: 32 numbers, 10 divisions by zero, equal in both runs; negative tests for a function in a variable and a JDK method reference. Open: `Type::method` references, constructor references, boxed conditionals, `switch`/`try` in native bodies (limits of method bodies too), `RangeInclusive`, `IntoIterator` arguments. |
| 2026-12-08 | 3 Automation: `RangeInclusive`, `IntoIterator`, boxed conditional | Done | `RangeInclusive*` for ten integer types (flag for the taken last value; `count` panics for a full 64-bit range). Interface `IntoIterator<T, I>` implemented by `Vec*`, shared slices and every iterator; `chain`, `zip`, `fromIter`, `extend` take it, and the native compiler takes the parameter's Rust type from the argument. `copied` adapter. Conditional of a box type lowered to the chosen arm's value. `RustSourcesTest` 20,760 cases, `RustIterTest` 15,840, equal at the first run; native example `RustIterators.everyday`; negative test: chaining `&i32` items with `i32` items is rustc's E0271. Open: `RangeFrom`, `Vec::drain`, `IntoIterator` for `&mut [T]`/`&Vec<T>`. Next by the owner's order: the rest of the Rust port by `ports --reach` (`Clone`, `PartialOrd`, `Shl`/`Shr` pairs). |
| 2026-12-08 | 3 Automation: rest of the port by `ports --reach`, first part | Done, rest listed | Measurement: `Add<&i32> for i32` is the Java method of `Add<i32>`; omissions on purpose are counted apart with their reason (overflow depends on the build: 510 pairs; assignment to a `Copy` value: 725). Rules: `Div`, `Rem`, `BitAnd`, `BitOr`, `BitXor`, `Not`, `Ord::clamp` for ten integers; `Add`..`Neg` for floats; `clamp` for `Wrapping`, `Saturating`, `NonZero`; `Clone`, `PartialEq`, `RangeBounds::contains`, `ExactSizeIterator::len`, `Default` for ranges. A `where Self: Sized` clause no longer keeps a function out of native code (`Ord::max`, `min`, `clamp`). 452 rules, 3,472 functions, 3,511 native rows, 305,106 rustc cases, equal at the first run. Trait pairs provided: 467 -> 811 of 8,351; 1,235 more have no method on purpose. Open for types that have a class: `Hash`, `Sum`/`Product` of `Wrapping`/`Saturating`/floats, `From<NonZero>`, `Div<NonZero>`, `Clone`/`PartialEq`/`Default` of `Vec`, `Option`, `Result`, `Ordering` and the iterator adapters. Largest block: a Java class for a Rust type (3,019 pairs). |
| 2026-12-08 | 3 Automation: integer operators with overflow, `sum`/`product`, traits of `Vec` | Done | Owner decision D-2026-12-08-04: overflow of Rust's operators panics in every build; native code is compiled with `overflow-checks=on`; Java's operators still wrap. Rules: `Add`, `Sub`, `Mul`, `Neg`, `Shl`, `Shr` for the integers (the strict functions), `Neg` for `NonZero`; `sum` and `product` on the slice iterator, both ranges and `IntoIter`; `Clone`, `PartialEq`, `Default` for `Vec*`. 461 rules, 3,652 functions, 3,711 native rows, 312,676 rustc cases, equal at the first run. Native example: `(1..=50i64).product()` and `1 << 40` panic on both sides. Trait pairs provided: 811 -> 931 of 8,351; 725 have no method on purpose. Open from the owner's list (2026-12-08, all approved): `From<NonZero>`, `Div<NonZero>`, `Clone`/`PartialEq` of `Option`, `Result`, `Ordering` and the adapters; floats in `Vec`/slice/range; `Duration`; design of generic element types before `VecDeque` and maps; `String` design; `Hash` with `HashMap`. Cost of the overflow checks is not measured. |
| 2026-12-08 | 3 Automation: `Ordering` comparisons, `NonZero` conversions and division | Done | `PartialEq`, `PartialOrd`, `Ord` (with `clamp`) for `Ordering`; `From<NonZero<narrow>>` for `NonZero<wide>` as `fromU8`...; `Div`/`Rem<NonZero<u>>` for the unsigned integers as `divNonZero`/`remNonZero`. One Java name per implementation, because the native table finds a function by class, name and parameter count. 477 rules, 3,696 functions, 3,755 native rows, 314,183 rustc cases, equal at the first run. Trait pairs provided: 984 of 8,351. Left with a reason: `PartialEq` of `Option`/`Result` (boxed float equality), `Clone` of `Ordering` (Java enum). Next: floats in `Vec`/slice/range; `Duration`; generic element types. |
| 2026-12-08 | 3 Automation: float elements in `Vec`, slices and their iterators | Done | The generators take an element model of integers and floats (`families.ELEMENTS`); ten new classes (`VecF32/F64`, `SliceF32/F64`, `SliceMutF32/F64`, `IterF32/F64`, `IntoIterF32/F64`). Rules needing `Ord` (`sort_unstable`, `max`, `min`) are not applied to floats. `F32.debug`/`F64.debug` give Rust's `Debug` text. Found by rustc, fixed: the sum of no floats is `-0.0`; Java prints two digits (`1.4e-45`) where Rust prints one (`1e-45`). 3,862 functions in 146 types, 3,919 native rows, 318,521 rustc cases; native example `RustIterators.floats`. Limit: shortest digits need Java 19+ (`Float.toString`). Next: `Duration`; generic element types; `String` design. |
| 2026-12-08 | Owner goal restated: Rust's speed from Java, cheap boundary; work is weighed by that | Recorded | New order: 1. measure the current state (done, next row); 2. data across the boundary without a copy; 3. shared layouts; 4. cheaper entry calls (`Linker.Option.critical` on Java 22+, generated JNI for 21 and lower); 5. port more of the library where measurements or real code need it (`Duration`, strings, generic element types move here). |
| 2026-12-08 | 5 Benchmark: current library kernels | Done, one machine | `benchmarks/current`: six kernels, Java arrays vs RJC native vs the same source on the JVM. Native: sort 3.8x faster, wrapping sum 2.4x faster, checked sum slower than Java (0.26 vs 0.21 ns/element), scalar arithmetic and float fold equal, an almost empty native call 5.2 ns vs 0.77 ns. The JVM bodies of the library are 6-40x slower than arrays. [Results](BENCHMARK-RESULTS.md#current-library-kernels-jvm-arrays-rjc-on-the-jvm-rjc-native-2026-12-08). Next: data across the boundary. |
| 2026-12-08 | 5 Experiment: boundary cost, array passing, processor level | Done, one machine; design decision open | `benchmarks/boundary` (hand-written). Downcall 4.9 ns, `critical` 4.0 ns, Java call 0.8 ns. A Java `int[]` passed as a heap segment of a `critical(true)` call costs nothing per element (0.10 ns, as off-heap). Found: baseline SSE2 Rust code runs 3x slower when the JIT caller leaves vector state in use; `vzeroupper` on entry or an `x86-64-v3` build removes it. `x86-64-v3` is 3x faster for a widening sum and changes nothing in the six library kernels. [Results](BENCHMARK-RESULTS.md#boundary-call-cost-array-passing-processor-level-2026-12-08). Open for the owner: `critical` blocks safepoints for the length of the call. |
| 2026-12-08 | 2 Boundary: Java arrays as slice parameters (owner chose B) | Done, limits listed | Native methods and helpers take `SliceT`/`SliceMutT` of twelve element types. Up to 4,096 elements lent in place by a critical call, longer copied to a per-thread buffer and back; `-Drjc.native.borrowLimitElements`. Overlapping writable slices refused; `vzeroupper` on entry. `NativeSlices`, `NativeSignature.bindSlices`, `RustRegionSource.sliceExport`, `NativeJarPackager.sliceBinding`; example `RustSlices`; 347 JUnit tests. Measured: sort 2x (4,096) and 4.3x (65,536) faster than `Arrays.sort`; plain sum slower than the JIT. [Decision](ARCHITECTURE.md#d-2026-12-08-05--java-arrays-reach-native-code-as-slices-lent-when-short-copied-when-long). Next: processor-level build (AVX2 next to baseline, chosen at load); shared layouts; JNI path for Java 21 and lower. Owner: testing of the limit later. |
| 2026-12-08 | 2 Boundary: processor-level libraries | Done, one machine | x86-64 targets are built twice (baseline, `x86-64-v3`); `PackagedNative.open` asks the baseline library (`rjc_cpu_level`) and loads the second only when every feature is present; `-Drjc.native.cpuLevel=baseline`. Sum of a lent 4,096-element array: 0.036 ns against 0.11 baseline and 0.052 JIT. No change for sort; slower at 16 elements. [Decision](ARCHITECTURE.md#d-2026-12-08-06--two-libraries-for-x86-64-baseline-and-x86-64-v3-chosen-at-load). Next: shared layouts; JNI path for Java 21 and lower; call cost (12-16 ns per slice call, 5 ns per scalar call). |
| 2026-12-08 | 2 Boundary: native objects, first slice (owner chose option 1) | Done, limits listed | `class X implements NativeObject`: private fields become a Rust struct, constructor and methods run on it, the JVM holds a `NativeHandle` (close, use-after-close and thread checks, cleaner). `Lowering.declareObject/objectMethod/emitObjectMethod`, `RustRegionSource.objectExport`, `NativeJarPackager.objectBinding`; example `Particles`; 349 JUnit tests. [Decision](ARCHITECTURE.md#d-2026-12-08-07--native-objects-a-class-is-a-rust-struct-the-jvm-holds-a-handle). Next: methods calling methods; slice parameters on methods; several object classes; then shared layouts for small value types. |
| 2026-12-08 | 5 Speed: one panic guard per exported function | Done | Found with the native-object benchmark: `catch_unwind` at every library call made an indexed loop 4.5 ns per element. `__rjc_catch` no longer catches; `__rjc_guard` wraps each fallible export. 0.077 ns per element, level with the JIT. [Decision](ARCHITECTURE.md#d-2026-12-08-08--a-panic-is-caught-once-at-the-exported-function). |
| 2026-12-08 | 2 Boundary: native objects, methods calling methods and slice parameters | Done | `this` is a local of the method (`&mut RjcObject`), passed on by a call to another method; methods take `SliceT`/`SliceMutT` through the slice binding with the object's address first. `borrowsOwned` covers reborrowed references, which removes the E0499 limit of D072. `Particles.stepTwice/load/store`; 349 JUnit tests. Next: several object classes per JAR and objects as fields of objects. |
| 2026-12-08 | 2 Boundary: several native object classes per JAR | Done | `Lowering.objects` maps each class to `ObjectClass(struct, prefix, members)`; helper sources may declare native objects, with the rules of the primary; `HelperUnit` carries its edits and bindings. Example `Tally` beside `Particles`; 349 JUnit tests. Next: a native object as a field or parameter of another, and use from native code; then shared layouts for small value types. |
| 2026-12-08 | 2 Boundary: native objects held by native code | Done | `valueType` maps an object class to its struct as an owned value; `new X(..)` calls the generated `_make` function; methods are called on a field or local (`&mut this.f2`). `registerObject`, `checkNesting`, `rjc_initial`. `Particles` holds a `Tally`; 349 JUnit tests. Next: objects as parameters (JVM passes a handle; two handles must differ), then shared layouts for small value types. |
| 2026-12-08 | 2 Boundary: native objects as parameters | Done | `objectReference` (`&mut` struct) for parameters; exports take addresses; the JVM class checks each handle and `NativeHandle.distinct`; aliasing in native code fails the build. `Tally.absorb/absorbBoth`, `Particles.take`; benchmark `Bodies.held/lent`. 349 JUnit tests. Next: shared layouts for small value types (direct field access); JNI path for Java 21 and lower; entry cost (5.7 to 8.3 ns). |
| 2026-12-08 | 4 Boundary: JNI for Java 21, first slice | Done, limits listed | `JniBoundary` (JNI functions in the library, `native` methods in the binding class), `JniNative`, `NativeLibraryFile`, `SliceRules`; runtime compiled in a Java 21 set and a Java 22 set; `NativeExecutionTest` runs seven examples on a Java 21 JVM. [Decision](ARCHITECTURE.md#d-2026-12-08-09--a-jni-boundary-for-java-21). Next: the x86-64-v3 library over JNI (two binding classes or a probe); `int[]` ABIs; one JAR for both boundaries; Java 17; JNI as the default where its call is cheaper. |
| 2026-12-08 | 4 Boundary: x86-64-v3 library over JNI | Done, one machine | The JNI JAR carries both libraries; the second has `n_adopt` (`RegisterNatives`, entry 215) and takes over the native methods of the binding class at load; `n_built` proves which library answers, and a failed takeover fails the load. `JniBoundary`, `JniNative.advanced/requireAdopted`; `NativeExecutionTest` requires level 3 on the host (`-PrjcExpectedCpuLevel`) and level 1 with `-Drjc.native.cpuLevel=baseline`. Indexed loop at 1,000 elements 0.125 → 0.085 ns per element. Next: one JAR for both boundaries; Java 17; JNI as the default where its call is cheaper. |
| 2026-12-08 | 4 Boundary: `int[]` forms over JNI | Done | `READ_ONLY_INTS` through the slice function (lent or copied), `OWNED_INT_ARRAY` with the budget check of `NativeMemoryBudget.admitArray` (shared with `PackagedNative.invokeOwnedArray`). Every signature now has a JNI form: the nine examples run on Java 21 and the zero-budget run throws the same error. Next: one JAR for both boundaries; Java 17; JNI as the default where its call is cheaper. |
| 2026-12-08 | 4 Boundary: one JAR for both boundaries | Done, limits listed | `--boundary=both`: a multi-release JAR, JNI binding class in the base (Java 21), foreign-function binding class and its four runtime classes under `META-INF/versions/22`; the build fails unless both binding classes declare the same `call_` methods. The nine examples run from one JAR on Java 21 and on the test JVM. [Decision](ARCHITECTURE.md#d-2026-12-08-10--one-jar-for-both-boundaries-is-a-multi-release-jar). Next: Java 17 (what of the runtime and the generated library needs 21); slice calls measured JNI against foreign-function API, then the default on Java 22 and later; mod-loader class loaders. |
| 2026-12-08 | 5 Benchmark: JNI against foreign-function API on one JVM | Done, one machine; decision open | `Kernels` on Temurin 25.0.3: a call 3.6 ns over JNI, 5.3 ns over the foreign-function API; slices equal within the spread. [Results](BENCHMARK-RESULTS.md#both-boundaries-on-one-jvm-2026-12-08). Open for the owner: whether JNI becomes the only or the default boundary (it would remove the second binding generator and the Java 22 runtime set); not measured: pauses while an array is lent, threads, startup. |
| 2026-12-08 | 4 Boundary: Java 17 | Done, limits listed | `--java-release=17` for `jni` and `both` JARs. Runtime outside the foreign-function set compiled for Java 17: record patterns in the `Option`/`Result` rules and `IntResult` replaced by type patterns, `Math.unsignedMultiplyHigh` by `Java17.unsignedMultiplyHigh`, `WrongThreadException` by `Java17.wrongThread` (falls back to `IllegalStateException` before Java 19). The nine examples run from one JAR on Java 17, 21 and the test JVM. [Decision](ARCHITECTURE.md#d-2026-12-08-11--java-17-is-the-lowest-version-of-a-jni-native-jar). Open: the runtime's rustc-computed tests on a Java 17 JVM; Java 8 and 11 need a second form of the generated classes (records, sealed interfaces); owner: exception class on Java 17, default boundary. |
| 2026-12-08 | Owner direction | Recorded | No mechanism is a fixed boundary; RJC sets defaults and changes them by measurement. Breadth first: the whole Rust library and every Java version down to 8, with 11. Optimization follows. |
| 2026-12-08 | 4 Boundary: Java 8 and 11 | Done for 8 and 11 | `ClassDowngrade` rewrites Java 17 class files (records, sealed types, nest groups) for Java 8 and 11; `JavaApi` checks library use against javac's `ct.sym`; `Java8`, `NativeCleaner`, `JvmFaults` in the runtime; generators no longer emit calls after Java 8. The nine examples run from one `both` JAR on Java 8, 17, 21 and 22; `ClassDowngradeTest` compares rewritten classes with javac's. 353 JUnit. [Decision](ARCHITECTURE.md#d-2026-12-08-12--java-8-and-11-class-files-compiled-for-java-17-are-rewritten). Java 11 run on Microsoft JDK 11.0.33.1 once the owner installed it (the build downloads no JDK; `-PrjcSkipJava11=true` skips visibly on a machine without one). Then: the library's rustc-computed tests run on Java 8, 11 and 17 (`rustCasesOnJava*`); they found that float `Debug` text was wrong before Java 19, fixed by `Java8.shortest`. Execution test 227 s to 156 s (one JAR per example) and 103 s with unchanged libraries (`build/rjc-library-cache`, keyed by source, arguments and rustc; `-PrjcLibraryCache=off`). Rust port resumed: the seven format constants of `f32` and `f64` (`RADIX`, `MANTISSA_DIGITS`, `DIGITS`, `MIN_EXP`, `MAX_EXP`, `MIN_10_EXP`, `MAX_10_EXP`), values checked by rustc 1.94.1. Then `min`, `max` and 26 transcendental functions per float under a stated rule for results Rust leaves open ([decision](ARCHITECTURE.md#d-2026-12-08-13--float-functions-whose-result-rust-leaves-open)): 3918 functions from 505 rules; worst difference from rustc 1 ulp on Java 8, 11, 17 and 22. Then `char` as a checked `int` code point with rustc's Unicode 17 tables ([decision](ARCHITECTURE.md#d-2026-12-08-14--char-an-int-code-point-checked-with-rustcs-unicode-tables)): 27 functions, 5 constants; 3945 functions from 532 rules. Then: `char` arguments in the native example (1398 functions run as native code) with the refusal of ints that are no `char` through both boundaries; deprecated Rust functions (`@Deprecated`, wrapper allowed), `abs_sub` first: 3947 functions from 533 rules. Then the plain `abs`, `pow`, `next_power_of_two`, `next_multiple_of` (strict under `overflow-checks=on`) and the 72 byte-array functions (`to_be_bytes` family, JVM bodies only) ([decision](ARCHITECTURE.md#d-2026-12-08-15--byte-arrays-of-fixed-length-functions-that-follow-the-builds-overflow-mode)): 4044 functions from 549 rules, 1423 run as native code. Then `core::time::Duration` ([decision](ARCHITECTURE.md#d-2026-12-08-16--coretimeduration)), 24 functions and 2 constants, as native code too: 4068 functions from 573 rules, 1447 run as native code. Then `Duration`'s float constructors (exact rounding, 26 extra rustc cases) and its operator and comparison traits: 4091 functions from 596 rules, 1469 run as native code. Then `u128` and `i128` as objects of two longs ([decision](ARCHITECTURE.md#d-2026-12-08-17--u128-and-i128-an-object-of-two-longs)), 280 functions in two slices, `Duration`'s four functions over them, and `Saturating`/`Wrapping`/`NonZero` of them (204 functions in six classes): then `ParseIntError`, `IntErrorKind` and `from_str_radix` for every integer ([decision](ARCHITECTURE.md#d-2026-12-08-18--parseinterror-interrorkind-and-from_str_radix)): 4588 functions in 158 types from 876 rules; then `TryFrom` between the integers and `TryFromIntError` ([decision](ARCHITECTURE.md#d-2026-12-09-01--tryfrom-between-the-integers-tryfrominterror)), 97 functions: 4685 functions, 415,510 rustc cases; then the native example runs the structs of the primitive integers and `Result` ([decision](ARCHITECTURE.md#d-2026-12-09-02--the-native-example-runs-structs-and-result)): 2729 functions run as native code (was 1729); then two quadratic passes of the packager removed ([decision](ARCHITECTURE.md#d-2026-12-09-03--two-quadratic-passes-of-the-packager-removed)): packaging of the example 98 s → 13 s, its native test 162 s → 63 s with a warm cache; then string constants in native code ([decision](ARCHITECTURE.md#d-2026-12-09-04--string-constants-in-native-code)): `&'static str`, IR expression `Text`, `from_str_radix` native (2741 run as native code), and a fix of the generator's decoding of rustc output. Then `String` arguments across both boundaries ([decision](ARCHITECTURE.md#d-2026-12-09-05--string-arguments-across-both-boundaries)): UTF-8 slices, checked in Rust, unpaired surrogates refused on the JVM and in both bindings. Then `FromStr` of the integers and `NonZero` ([decision](ARCHITECTURE.md#d-2026-12-09-06--fromstr-of-the-integers-and-of-nonzero)): 4709 functions, 2753 run as native code, 417,238 rustc cases. Then `FromStr` of `bool`, `char` and the floats ([decision](ARCHITECTURE.md#d-2026-12-09-07--fromstr-of-bool-char-and-the-floats)): 4714 functions, 419,392 rustc cases. Then hidden-module re-exports in the snapshot and native parse errors ([decision](ARCHITECTURE.md#d-2026-12-09-08--hidden-module-re-exports-in-the-snapshot-native-parse-errors)): 4723 functions, 2757 run as native code, 419,415 rustc cases. Then shifts by every integer type ([decision](ARCHITECTURE.md#d-2026-12-09-09--shifts-by-every-integer-type)): 4991 functions, 3025 run as native code, 447,077 rustc cases. Then owned `String` as `RustString` ([decision](ARCHITECTURE.md#d-2026-12-09-10--owned-string-ruststring)): 22 functions, 18 native, 5013 in all. `String` results of native methods ([decision](ARCHITECTURE.md#d-2026-12-09-11--string-results-of-native-methods)): `RustVectors.repeat/echo/pick` the same as plain Java over FFM and JNI (Java 8, 21). Iterator batch ([decision](ARCHITECTURE.md#d-2026-12-09-12--iterator-batch-shared-consumers-and-source-iterators)): work ranked by items unlocked; 34 Rust items (5,349 functions), `Iterator` missing 25 → 11, 470,175 rustc cases. Atomics ([decision](ARCHITECTURE.md#d-2026-12-09-13--atomics-coresyncatomic)): 11 atomic types and `AtomicOrdering`, 190 Rust items, 45,914 rustc cases plus thread tests; 2,474 items provided, 516,089 rustc cases. Slices part 1 ([decision](ARCHITECTURE.md#d-2026-12-09-14--slice-batch-part-1-functions-without-closures)): 164 functions, 519,669 rustc cases. Slices part 2 ([decision](ARCHITECTURE.md#d-2026-12-09-15--slice-batch-part-2-closures-and-part-iterators)): closures and 21 part iterators, 538,569 rustc cases. Collections part 1 ([decision](ARCHITECTURE.md#d-2026-12-09-16--collections-batch-part-1-vecdeque-and-binaryheap)): VecDeque and BinaryHeap with Rust's layout, 556,471 rustc cases. Collections part 2 ([decision](ARCHITECTURE.md#d-2026-12-09-17--collections-batch-part-2-btreeset-and-btreemap)): BTreeSet and BTreeMap, 560,641 rustc cases. Collections part 3 ([decision](ARCHITECTURE.md#d-2026-12-09-18--collections-batch-part-3-hashset-and-hashmap)): HashSet and HashMap with hashbrown capacity, 565,231 rustc cases. Collection iterators ([decision](ARCHITECTURE.md#d-2026-12-09-19--collection-iterators-and-bound)): 34 iterator types, Bound, into_iter for six collections, 572,417 rustc cases. &mut access and entry API ([decision](ARCHITECTURE.md#d-2026-12-09-20--mut-access-as-place-the-entry-api-peekmut)): Place, entries, PeekMut, 581,777 rustc cases. LinkedList, extract_if and Vec closures ([decision](ARCHITECTURE.md#d-2026-12-09-21--linkedlist-extract_if-vec-functions-with-closures-and-ranges)): LinkedList as linked nodes (18 members), lazy extract_if on six collections (`Ends.extracting`), eight Vec functions with closures, Places and ranges (`RustVecMoreTest`); 2,860 Rust items provided, 594,157 rustc cases. try_reserve ([decision](ARCHITECTURE.md#d-2026-12-09-22--try_reserve-tryreserveerror-the-unit-type-as-tuple0)): `TryReserveError` with Rust's RawVec rule in one place, `()` as `Tuple0`, Vec, VecDeque, BinaryHeap, String and HashSet, String `extend_from_within`/`replace_range`; 2,872 items, 598,953 rustc cases; owner decision 2026-12-10: `OutOfMemoryError` while growing is AllocError (done). size_hint ([decision](ARCHITECTURE.md#d-2026-12-09-23--size_hint-on-every-iterator-class-by-rusts-rule-for-its-type)): every iterator class by Rust's rule for its type (set operations pending), `FlatMap` fuses its outer iterator, `Ends.meeting` reads lazily; 2,873 items, 610,453 rustc cases. Vec extend, from_iter and splice ([decision](ARCHITECTURE.md#d-2026-12-09-24--vec-extend-from_iter-and-splice-with-rusts-capacity-trustedlen-as-a-test)): TrustedLen and TrustedRandomAccess as tests on Iterator, Rust's capacities for extend, from_iter (not in-place collect) and splice, native wrappers on Rust's own functions; 2,875 items, 615,513 rustc cases. VecDeque and String extend and from_iter ([decision](ARCHITECTURE.md#d-2026-12-10-01--vecdeque-and-string-extend-and-from_iter-a-vecdeque-intoiter-keeps-its-deque)): Rust's spec_extend and spec_from_iter for the deque (a VecDeque IntoIter keeps and gives back its deque, `Ends.popping`), vec IntoIter `as_slice`/`as_mut_slice`, String's Extend and FromIterator of char, &str and String (one Java name per implementation); 2,877 items, 615,671 rustc cases. Set-operation size_hint ([decision](ARCHITECTURE.md#d-2026-12-10-02--set-operations-take-rusts-steps-setwalk-so-size_hint-is-rusts)): `SetWalk` takes Rust's BTreeSet algorithms (Iterate, Search, Stitch, Answer, the merge) and std's HashSet chains step by step; 618,231 rustc cases. HashMap::try_reserve ([decision](ARCHITECTURE.md#d-2026-12-10-03--hashmaptry_reserve-a-java-value-is-laid-out-as-a-pointer)): a Java value laid out as a pointer, compared with `HashMap<K, Box<i32>>`; 618,731 rustc cases. Hash tables take hashbrown's group width of the machine (`HashTables`: 16 on x86_64, 8 on aarch64), which sets small capacities; not yet run on aarch64. In-place collect ([decision](ARCHITECTURE.md#d-2026-12-10-04--in-place-collect-outofmemoryerror-in-try_reserve-is-allocerror)): `inPlaceSource()` by Rust's SourceIter/InPlaceIterable, same-size element types keep the source buffer, native wrappers collect in place too; OutOfMemoryError in try_reserve is AllocError (owner decision); 618,857 rustc cases. Option and Result combinators ([decision](ARCHITECTURE.md#d-2026-12-10-05--option-and-result-closure-and-combinator-methods-a-returned-borrow-is-the-value)): 20 functions (`is_some_and`, `map_or_else`, `expect_err`, `inspect`, `as_ref`, ...), closures in argument position in the generator; 618,953 rustc cases. Option and Result on a place ([decision](ARCHITECTURE.md#d-2026-12-10-06--option-and-result-mut-self-functions-take-the-place-nested-types-are-static-functions)): `Option.take(place)` and the other `&mut self` functions over `Place`, `flatten`/`transpose`/`unzip`/`copied` as static or identity functions; Option missing 32 → 13, Result 27 → 9; 619,001 rustc cases. Porting loop made fast ([decision](ARCHITECTURE.md#d-2026-12-10-07--faster-porting-loop-cached-and-parallel-rustc-case-tables-rjc_devpy-quick)): rustc output cached by SHA-256, programs in parallel, case tables, `rjc_dev.py quick`; regeneration 2 min 9 s → 7 s warm. Option and Result iterators ([decision](ARCHITECTURE.md#d-2026-12-10-08--option-and-result-iterators-iter-iter_mut-into_iter)): six walk classes, `iter`, `iter_mut` over the Place, `into_iter` (Option and Result extend `IntoIterator`); Option missing 13 → 11, Result 9 → 7; 619,031 rustc cases. FromIterator, Sum and Product of Option and Result ([decision](ARCHITECTURE.md#d-2026-12-10-09--fromiterator-sum-and-product-of-option-and-result-genericshunt-the-collector-passed-in)): Rust's `try_process` over a generated `GenericShunt` (size_hint and in-place collect as Rust's), the collector passed in; 619,060 rustc cases. Trait implementations tagged on the class from the snapshot ([decision](ARCHITECTURE.md#d-2026-12-10-10--trait-implementations-tagged-on-the-class-from-the-snapshot)): 285 impl rows provided, generation fails on drift. Per-instance tags ([decision](ARCHITECTURE.md#d-2026-12-10-11--tags-of-per-instance-classes-the-instance-tells-them-apart-implementations-of-every-generated-class)): 626 false "tagged more than once" reports and 107 misread declarations fixed in the ports tool; one pass tags the implementations of every generated class and of every member tagged with a trait function: 1394 impl rows, 4321 items provided (was 3212). get_disjoint_mut ([decision](ARCHITECTURE.md#d-2026-12-10-12--get_disjoint_mut-a-const-generic-array-is-a-java-array)): const-generic arrays as Java arrays, slices (usize, Range, RangeInclusive) and HashMap, `GetDisjointMutError`, RangeInclusive accessors; 619,420 rustc cases. Native VecDeque and BinaryHeap ([decision](ARCHITECTURE.md#d-2026-12-10-13--vecdeque-and-binaryheap-of-primitives-are-rusts-own-in-native-code)): Rust's own collections in native code through one `NativeForm` per collection, reservation before growth inside std; `RustCollections` equals plain Java on FFM and JNI; 5,529 native wrappers (was 5,063). Native HashSet ([decision](ARCHITECTURE.md#d-2026-12-10-14--hashset-of-primitives-native-btree-and-linkedlist-blocked-by-node-allocation)): 160 wrappers, `try_reserve(1)` before an absent insert; BTree and LinkedList blocked exactly (node allocation inside std, no stable alloc-error hook); 5,689 native wrappers. Native BTreeSet and LinkedList ([decision](ARCHITECTURE.md#d-2026-12-10-15--btreeset-and-linkedlist-native-their-node-allocation-may-abort-as-in-rust)): owner decision that their node allocation may abort as in Rust; 346 wrappers, 6,035 in all. Gap found by the example and fixed: compile-time constant fields (`Double.NaN`, `Integer.MAX_VALUE`) are constants in native code ([decision](ARCHITECTURE.md#d-2026-12-10-16--compile-time-constant-fields-are-constants-in-native-code)). Next (source findings and proposals in the research ledger, 'size_hint' and 'Research for the next batch'): a native value type for HashMap's V (then HashMap of primitives), `TryReserveError` and ranges as native values, collections. Also: `from_utf8`/`from_utf16` with their errors, `RangeBounds` functions and owned strings (`alloc::string::String`), strings as native arguments (65 functions wait, `from_str_radix` among them), `FromStr`, `TryFrom` of `NonZero`, the shift operators, and a two-long form of the hot 128-bit functions; a fixed-length array as a native value (design proposed in the same decision), so the byte-array functions enter the compiler's table; iterator classes for `to_lowercase`/`to_uppercase`/`escape_*`; `from_str_radix` (needs `ParseIntError`); speed on Java 8. |
| | RJC build settings like Cargo profiles (owner, 2026-12-08: later) | Proposed, not started | The same control Rust gives: first `overflow-checks` (default on, D-2026-12-08-04; off makes `I32.add`, `sum`, `product` wrap, measured 3x faster for `sum`). Open: the library's JVM bodies must follow the same setting, or JVM and native results differ on overflow. Until then the fast form in native code is Java's own operator (`fold` with `+`). |
| | Order set by owner 2026-12-08 | Next | 1. Finish the Rust port. 2. Then JVM-side consequences (borrow rules for `Vec*` and slices on the JVM). 3. Then Java and native Rust support, and a review of what the approach itself missed. |
| | Shared layouts between JVM and native code (owner idea 2026-12-08) | Proposed, not started; belongs to step 2 of the order above | One declaration, one memory layout, no copy at the boundary: a restricted Java class (final, fields of primitive or shared-layout type) is a `#[repr(C)]` Rust struct in native code and accessors over an FFM `MemorySegment` on the JVM. rustc is the layout authority: generated `size_of`, `align_of`, `offset_of!` constants, checked when the library loads. First direction only: the JVM owns the memory in an `Arena`, native code borrows it for one call (`&T`, `&mut T`, lifetime checked by rustc, nothing retained). Open before any design decision: Rust-owned values seen from the JVM (needs a checked handle), concurrent access, cost of segment access against plain fields (benchmark first), arrays and `Vec` of such structs. Not adopted from the external brief `RJC-Java-Rust-Interoperability-Research.md`: JVM fallback, opaque handles for arbitrary Java objects in native code; they conflict with D-2026-12-07 (native or build failure) or are outside the scope. The brief is unverified input, not evidence. |
| | Java 21 and lower (owner requirement 2026-12-08) | Required, not started; research first | Minecraft runs on Java 21 (1.20.5+), 17 (1.18–1.20.4) and 8 (older). Today the runtime is compiled with `release = 22` and binds native code through the final FFM API, in five files (`NativeIntKernel`, `NativeSignature`, `PackagedNative`, `RjcBuffer`, `NativeJarPackager`). FFM is a preview API in Java 21 and absent before, so those JVMs need a second generated binding: JNI entry points in the same Rust library. The native code itself does not depend on the Java version. The generated library classes use records, sealed interfaces and pattern switches; the generator must also emit a lower language level. To pin before design: JEP 454 and JEP 442 texts, the JNI specification, jni-rs. Decide the lowest supported version from evidence, test every supported version in the gate. Owner idea 2026-12-08: one RJC boundary interface with two generated backends, FFM for Java 22+ and static JNI methods for lower versions (the lowest version is not decided; Java 8 was an example). Keep the interface as small as the generated bindings need (call, buffer, panic report), not a copy of the FFM API; no third-party binding library. Revises the shared-layout row above: a JNI path is not rejected. |
| | 1.1–1.4 General IR | Next | Fold `ScalarRegion`, `OwnedRegion`, `Reduction`, `FullFill` into the statement tree; split `JavaType`/`Repr`; add effects and the typed fault. Then split `RustKernelEmitter` into frontend and renderer. |
