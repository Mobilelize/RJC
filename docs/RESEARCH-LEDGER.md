# Research ledger

Last updated: 2026-12-04. Source inspection began after reading every repository
document. This ledger separates verified source observations from design proposals.
The workspace Git repository is present. Git's partial-clone blob fetch failed, so
full release archives were downloaded instead; archive hashes and resolved commits
are recorded below.

## Pinned primary source audit

| Repository / revision / license | Source, symbols and verified behavior | Callers, invariants and tests | RJC disposition |
|---|---|---|---|
| rust-lang/rust, tag `1.91.0`; Apache-2.0 OR MIT (file-specific exceptions exist) | `compiler/rustc_mir_transform/src/lib.rs` lines 601-627 registers `ElaborateDrops` in runtime lowering, after post-analysis normalization and before drop-recursion linting / packed-drop move insertion. `elaborate_drops.rs` lines 49-90: `run_pass` filters move data by `needs_drop`, runs maybe-initialized and maybe-uninitialized analyses to fixpoint, builds drop flags, elaborates and applies a `MirPatch`. `ElaborateDropsCtxt::elaborate_drops` begins at line 337. | Inspected tests: `tests/mir-opt/issue_41110.*.ElaborateDrops.panic-{unwind,abort}.diff`, `tests/mir-opt/box_partial_move.maybe_move.ElaborateDrops.diff`; UI tests `tests/ui/drop/conditional-drop-10734.rs`, `drop-once-on-move.rs`, `drop-scope-exit.rs`. Not run locally; rustc compiler test harness/bootstrap was not run. | Adaptable: model path-sensitive drop state in RJC IR and elaborate cleanup after ownership analysis. Preserve Java `finally`, try-with-resources and exception edges. No code copied. |
| rust-lang/rust, tag `1.91.0`; Apache-2.0 OR MIT, exceptions by file | `compiler/rustc_borrowck/src/lib.rs` lines 112-138 registers and implements the `mir_borrowck` query; it reads promoted MIR and invokes `BorrowCheckRootCtxt::do_mir_borrowck`. `root_cx.rs` line 240 implements that entry. `dataflow.rs` lines 15-57 composes borrow, maybe-uninitialized, and ever-initialized analyses; lines 191-258 walk CFG successors to find locations where region constraints end a borrow. | Caller: `compiler/rustc_interface/src/passes.rs` line 1095 calls `tcx.ensure_ok().mir_borrowck(def_id)`. Inspected UI fixtures: `tests/ui/borrowck/borrowck-and-init.rs`, `borrowck-access-permissions.rs`, `borrowck-borrow-from-temporary.rs`, and `borrowck-reborrow-from-mut.rs`. Not run locally. | Adaptable as CFG dataflow; RJC needs explicit contracts at Java field, alias, reflection and unknown-call boundaries. Prototype remains straight-line only. |
| openjdk/jdk, tag `jdk-25+36`; GPL-2.0-only; Classpath exception applies only where the individual source header says so | `src/java.base/share/classes/java/lang/classfile/ClassFile.java` lines 68-80 declares the API and `of()`; lines 555-572 expose `build`. Internal `jdk/internal/classfile/impl/ClassFileImpl.java` lines 45 and 139 implement the API. OpenJDK build caller `make/langtools/src/classes/build/tools/symbolgenerator/CreateSymbols.java` lines 806-817 emits class bytes with `ClassFile.of().build(...)`. HotSpot `src/hotspot/share/opto/escape.cpp` lines 104-123 enters connection-graph escape analysis; lines 131-177 build graph and track non-escaping allocations. Caller in `src/hotspot/share/opto/compile.cpp` line 2417. | Inspected tests: `test/jdk/jdk/classfile/WriteTest.java` (`testJavapWrite`, `testPrimitiveWrite`) and `VerifierSelfTest.java` (`testVerify`, `testFailed`); C2 tests `test/hotspot/jtreg/compiler/escapeAnalysis/TestEliminateAllocation.java` and `TestEscapeThroughInvoke.java`. Not run locally. | Reuse JDK ClassFile API without copying for a later backend comparison; current prototype delegates to `javac`. Adapt escape-analysis ideas only where semantic contracts match; HotSpot remains authoritative. |
| openjdk/jdk, tag `jdk-25+36`; GPL-2.0-only with file-specific Classpath Exception for `Arena.java` and implementation files as marked | Public `Arena.java` lines 256-260 routes `ofConfined`; `jdk/internal/foreign/ArenaImpl.java` lines 46-56 delegates `close` and allocation to a session. `SegmentFactories.java` lines 179-230 allocates native memory and registers cleanup (`Unsafe` is encapsulated inside the JDK implementation); line 247 contains the allocation primitive. `ConfinedSession` implements scope/owner-thread rules. | Inspected tests: `test/jdk/java/foreign/TestScopedOperations.java`, `TestScope.java` (including `testZeroedOfConfined`), and `TestConcurrentClose.java`. Not run locally. | Adaptable for explicitly owned native payloads, not arbitrary Java objects. FFM provides runtime bounds/liveness and thread-access checks; RJC's compile-time proof is separate. Wrappers remain managed JVM objects. |

### Source checkout and line-index status

Source archives are present locally with resolved commit hashes and SHA-256 checks
in `research/upstream/README.md`. `rg -n` was used on both extracted trees to record
the paths, line ranges, callers and test names above. Test cases have been inspected
but not run under the upstream harness. Rust compiler bootstrap tests and OpenJDK
jtreg require separate build setups and remain pending. Rust submodules and other
supporting projects remain separate sources in the queue.

## Supporting-project survey queue

No supporting implementation has yet been copied or treated as verified. Each is
kept visible for follow-up rather than silently excluded.

| Project/mechanism | Initial disposition | Needed evidence |
|---|---|---|
| LLVM / rustc_codegen_llvm | Pending | Rust codegen caller chain, LLVM license and optimization tests |
| Rust `alloc`, `core::ptr`, allocators, `Drop` | Pending | allocator APIs, safety invariants, drop glue and tests |
| Rust async lowering, `Future`/`Pin`/`Waker`, Tokio, futures-rs | Pending | coroutine transform, cancellation, executor scheduling, wake races and tests |
| Rust atomics, `Send`/`Sync`, std locks/channels, Crossbeam | Pending | memory-ordering and transfer contracts, loom/Miri tests |
| Rust specialization/monomorphization, traits, variance, interior mutability, panic/unwind | Pending | separate source audits and Java semantic constraints |
| javac, ASM, Byte Buddy | Pending | compare frontend reuse and classfile generation, licenses, verifier tests |
| Graal/JVMCI, HotSpot C1/C2, OpenJ9 | Pending | actual optimization phases, integration constraints and differential tests |
| Java FFM, direct buffers, Cleaner | Adaptable candidate | compare lifetime, cleanup, bounds and wrapper allocations on supported JDKs |
| Agrona, fastutil, JCTools, Chronicle Bytes | Pending | layout, concurrency, allocation and license inspection |
| Checker Framework, JMH, JOL, JFR, Criterion | Pending | analysis/measurement support and test protocols |
| Fabric Loader, SpongePowered Mixin | Pending; outside compiler core | transformed-class timing, loader boundaries, tests and licenses |
| Horizon, RustCraft | Pending identification | exact repositories and licenses are not established |

## Verified observations vs hypotheses

**Verified:** Rust has a MIR drop-elaboration pass distinct from type drop
requirements; C2 escape analysis runs in HotSpot; OpenJDK's own build tooling uses
the JDK ClassFile API; FFM exposes scoped native memory with explicit Arena close.
The workspace has JDK 25.0.3 with `java` and `javac`, Python 3.12, and a Git
repository.

The verified local tools are Temurin OpenJDK/javac 25.0.3+9, rustc/cargo 1.94.1,
and Python 3.12.3. The source references are pinned separately to Rust tag 1.91.0
and OpenJDK tag jdk-25+36; the runtime actually tested is a later 25.0.3 update.
No third-party source implementation is copied into the tracked RJC source tree.

## Local source cache and build dependencies

Complete tracked-file source archives were downloaded into `research/upstream/` and
extracted there. Git ignore verification confirmed that both trees and both archives
are excluded from the RJC repository. The Rust archive SHA-256 is
`2ce409cbf48e9e41d83fbc1858931cf83129baacf982eafe65109d62843812c`; its tag commit is
`f8297e351a40c1439a467bbbb6879088047f50b3`. The OpenJDK archive SHA-256 is
`b54e6d4316c1b396d46cbce47924d65ae0d7ecd2cd54817cfc39fd9020434635`; its tag commit
is `6c48f4ed707bf0b15f9b6098de30db8aae6fa40f`. GitHub source archives omit separate
Rust git submodules (including LLVM); those stay visible in the supporting-source
queue. Windows could not materialize four Rust license symlinks, so their exact
target license files were copied in the extracted tree; original symlink entries
remain in the ignored tarball.

The Gradle Wrapper is pinned to 9.9.3; wrapper JAR SHA-256 verified as
`621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8`; distribution
SHA-256 is pinned in `gradle-wrapper.properties`. Official Gradle compatibility
documentation lists JDK 25 support from Gradle 9.1.0 onward. Dependencies are exact
versions: JUnit Jupiter 5.12.2 (EPL-2.0), JMH 1.37 (GPL-2.0 with its source-specific
Classpath Exception), and Criterion 0.8.2 (Apache-2.0 OR MIT). TestNG 7.10.2
(Apache-2.0, [upstream license](https://github.com/testng-team/testng/blob/master/LICENSE.txt))
was resolved only for the temporary OpenJDK test harness under ignored `build/`.
These are test/build dependencies; no third-party implementation source was copied
into RJC.

Verification: Gradle 9.9.3 `projects` and `check` succeeded; `check` ran the JUnit
runtime tests, compiled JMH fixtures, and ran positive/negative Stage 1 cases.
`:examples:compileBufferExample` succeeded and printed `123`. The installed Gradle
8.10.1 failed to initialize its Windows native library, so validation used the
project wrapper. JMH and Criterion measurements were later run; their raw data and
limitations are recorded in `docs/BENCHMARK-RESULTS.md`.

IDE configuration audit found IntelliJ's registered project SDK is `openjdk-22`,
while Gradle's prior default toolchain was 25. The default is now JDK 22 to match
the IDE and the FFM baseline; `rjcJavaVersion` remains overridable. IntelliJ is
explicitly set to use the Gradle wrapper and registered `openjdk-22` Gradle JVM.
The user reported IntelliJ's `KotlinBuildScript` script-base-class error and chose
the Groovy DSL. All project Kotlin DSL build files were converted to Groovy DSL;
the Gradle wrapper `check` and buffer example then passed. The IDE itself has not
yet been observed after a Gradle reload. A sandboxed wrapper invocation failed
because the sandbox denied Gradle's local daemon socket; rerunning with local
socket access succeeded.

### Selected upstream source tests (2026-12-04)

The exact Rust 1.91.0 toolchain (`rustc 1.91.0`, commit prefix `f8297e351`) was
installed under ignored `build/` and used directly on source tests from the pinned
Rust archive. `conditional-drop-10734.rs`, `drop-once-on-move.rs`, and
`drop-scope-exit.rs` compiled and ran successfully. `borrowck-and-init.rs` produced
the expected E0381 possibly-uninitialized diagnostic. `borrowck-access-permissions.rs`
produced six expected E0596 access-permission diagnostics. These were direct
compiler invocations; rustc's compiletest harness and golden stderr matching were
not run.

Selected OpenJDK tests from pinned `jdk-25+36` source also passed. `WriteTest.java`
ran 2 JUnit tests; `TestScopedOperations.java` ran 66 TestNG cases with native access
enabled. Temporary harness lives under ignored `build/upstream-jdk-tests/` and
resolves JUnit 5.12.2 and TestNG 7.10.2. `TestEliminateAllocation.java` and
`TestEscapeThroughInvoke.java` compiled and ran with their relevant VM flags on
Temurin JDK 25.0.3. `TestEscapeThroughInvoke` checks object identity through an
escaping call; `TestEliminateAllocation` completed but has no allocation-count
assertion. These tests used a later JDK update, not a build of the pinned `jdk-25+36`
tree. `jtreg` is not installed and the JDK source tree is not configured or built,
so the full jtreg suites remain unrun.

### Exploratory measurements

JMH and Criterion results, raw JSON/sample data, hardware and harness settings are
recorded in `docs/BENCHMARK-RESULTS.md` and `benchmarks/results/2026-12-04/`.
The literal constant write/read fixture was discarded after review because it could
be optimized away; the current rotating read/modify/write fixture avoids that
specific issue. Two one-fork JMH repeats still differed substantially in absolute
throughput, so no speed claim is made. Rust Criterion runs used Rust 1.94.1 and
1.91.0, respectively; their difference is not a controlled comparison. These
results do not meet the Stage 5 benchmark gate.

**Hypotheses:** a small RJC frontend can lower a deliberately restricted strict
ownership syntax to Java and use FFM for native integer payload storage. This does
not establish Java compatibility, allocation freedom, or general Rust-like safety.

**Still open:** deeper Rust ecosystem and supporting-project audits, full rustc
compiletest and OpenJDK jtreg runs, Rust submodule sources, frontend expansion,
native vs heap memory tradeoffs, and the supported JDK policy.

## Decision log

### Initial control-flow experiment

The combined experiment now tracks both possibly active and possibly absent loans.
An explicit end is rejected if a loan may be absent on any incoming path; tests
cover conditional creation and repeated ends. This conservative check prevents
the earlier experiment from silently accepting invalid explicit lifetime events.
It does not infer lifetimes or implement Rust's region analysis.

Exceptional-edge experiment: pinned Rust 1.91.0 `rustc_middle/src/mir/syntax.rs`
lines 680–687 and 791–827 represents unwind behavior on terminators, including
drop and call; lines 1041–1054 define cleanup targets. In
`rustc_mir_transform/src/elaborate_drops.rs` lines 98–121, dead unwind edges are
identified using initialization data. The standalone RJC experiment now supports
an explicit may-throw point that propagates its current state to a cleanup block;
normal execution continues independently. Tests cover state at the throw point,
outstanding loans and explicit loan end on cleanup. This is not automatic cleanup,
Java exception lowering, or Rust unwind equivalence. Tests passed with Gradle.

Combined ownership experiment: Rust 1.91.0 `rustc_borrowck/src/lib.rs` lines
1184–1224 routes accesses through conflict checking; lines 1251–1331 distinguish
reads, reservations and writes against loan kinds. Independently written RJC
`OwnershipAnalysis` now checks moves, reads, writes and explicit loans together
on whole-place names with conservative union at joins. Tests cover moves during a
loan, shared reads, exclusive conflicts, branch joins and loops. This is not a port
of Rust's place conflict or lifetime logic; aliasing and two-phase loans remain
unmodeled. Compiler unit tests and Stage 1 fixtures passed.

Follow-up: pinned `rustc_borrowck/src/borrow_set.rs` lines 73–85 records a loan's
kind, region and borrowed place. `dataflow.rs` lines 435–468 computes and applies
out-of-scope loan kills; lines 485–501 consult place conflict checks. The new
independently written RJC experiment tracks explicit loan identifiers and ends,
joins possible active loans, and checks shared/exclusive conflicts on identical
whole-place names. It does not implement Rust's region inference, alias or
projection analysis. Source license and reuse conditions are recorded below.

Rust 1.91.0 `compiler/rustc_middle/src/mir/mod.rs` lines 1293–1327 stores
statements and a terminator in each basic block. Its dataflow framework in
`compiler/rustc_mir_dataflow/src/framework/mod.rs` joins propagated states at
successors around line 294 and iterates to a fixed point. Initialized and
uninitialized places have distinct analyses in `impls/initialized.rs` lines
138, 228, 355 and 492. These observations guided a separate, minimal Java
may-move experiment; it is independently written and does not copy Rust source.
Rust is primarily MIT OR Apache-2.0 with per-file exceptions; any future code port
requires per-file provenance, license compliance and notices. This experiment
tracks only whole-place moves, not rustc's move paths, loans or unwind semantics.

- D008 (experimental): use union at control-flow joins for possible moves, and
  reject a use when a move may have occurred. The standalone analysis does not
  accept Java programs or establish safety for the existing prototype.

### Stage 2 initial source observations

Pinned Rust 1.91.0 `compiler/rustc_borrowck/src/borrow_set.rs` lines 63–85 records
reservation and activation locations, region and borrowed and assigned places;
lines 285–319 record a unique later activation and lines 339–376 register eligible
two-phase loans as pending. `rustc_middle/src/mir/statement.rs` lines 798–806
restricts eligibility to `TwoPhaseBorrow`. Candidate tests include
`tests/ui/borrowck/two-phase-method-receivers.rs` and
`two-phase-control-flow-split-before-activation.rs`; these have not been run or
fully audited. Java adaptation remains pending: call evaluation order, aliasing,
and dynamic dispatch must be analyzed before accepting analogous behavior.

Pinned Rust `library/core/src/cell.rs` lines 1025–1045 and 1120–1135 implements
`RefCell` shared and mutable borrow attempts using runtime borrow guards and
returns errors on conflict; the guard is the stated safety basis for access to the
underlying cell. This is a candidate for an explicit dynamically checked shared
mutation boundary, not proof that arbitrary Java aliases are safe. Caller and test
audit remains pending. Both paths are from Rust's Apache-2.0 OR MIT licensed
source tree; inspect file and third-party notices before reuse. No code copied.

The user's Stage 2 direction makes inference, Java syntax, configuration hierarchy,
conservative contracts, allocation evidence and all four operating modes explicit
research requirements. Copy, partial moves, NLL, elision, reborrowing, interior
mutability, smart pointers, concurrency traits, pinning, unsafe, closures, async,
generics, monomorphization and allocation elimination remain pending individual
source and test audits; none is declared unavailable.

### Follow-up source trace: javac and MIR

Java audit experiment: OpenJDK `jdk-25+36` `JavacTaskImpl.java` lines 247–258
implements `parse()` by invoking `compiler.parseFiles`; lines 378–398 implement
analysis entry points. The public `com.sun.source.util.Trees` API declares source
positions and element/type lookups at lines 104, 192 and 202. OpenJDK tests
`test/langtools/tools/javac/api/T6412669.java` and `TestGetElementReference.java`
exercise related tree APIs; those upstream tests have not been run here. The new
independently written `JavaSourceAudit` uses javac's public task/tree APIs to report
explicit object and array syntax as unresolved and return compiler errors. Tests
cover valid allocations and invalid Java. It is an exploratory API, not an
exhaustive allocation analysis, ownership checker, or code generator. OpenJDK
source is GPL-2.0-only with file-specific exceptions; no implementation copied.
The audit now has a Gradle `:compiler:auditJava` entry point. An actual run against
`RjcBuffer.java` reported five explicit `new` expressions as unresolved, including
view and exception objects; this is an inventory, not a count of all allocations.
Compiler tests and this audit task passed. Its one-file default classpath and
disabled annotation processing limit analysis of dependent source files.
Follow-up: OpenJDK `com/sun/source/util/TreeScanner.java` lines 589 and 646 exposes
visitors for method invocation and lambda syntax. The exploratory scanner now
records calls, lambdas and method references as unresolved effect sites, without
asserting allocation. Scanning occurs before attribution to avoid reporting
javac-synthesized tree nodes; attribution errors are still returned afterward.
Tests cover explicit allocation and unresolved calls/lambdas. Hidden boxing,
varargs, concatenation, callbacks and external contract analysis remain pending.
Further trace: pinned OpenJDK `javac/jvm/Gen.java` lines 2203–2206 delegates
string addition to `StringConcat.makeConcat`; `javac/comp/Lower.java` lines
3224–3248 constructs an array for expanded varargs and lines 3262–3290 handle
boxing conversion. The audit now uses attributed expression types to flag string
addition as an unresolved allocation effect; it does not assert an allocation
occurs, including for constants. Tests distinguish string and integer addition.
Boxing and varargs classification remain pending.
The Java audit now flags invocations resolved to varargs methods as an unresolved
array-allocation effect. This deliberately includes calls passing an existing array:
the public method symbol alone does not establish which invocation conversion was
chosen. Zero, expanded and existing-array call forms have a compiler test. Varargs
constructors are now flagged using their resolved constructor symbol as well;
tests cover zero, expanded and existing-array arguments plus a non-varargs
constructor. Exact invocation conversion classification remains pending; no
allocation is claimed merely from the warning. The compiler tests and Stage 1
fixtures passed.
Follow-up: for a varargs method or constructor with the same number of arguments
as formal parameters, the audit suppresses the array-risk warning when the last
argument's attributed array type exactly matches the formal array type. Subtype
arrays and unresolved or more complex cases retain the conservative warning.
Tests cover both methods and constructors; this does not classify general generic
invocation conversion or unknown call effects.

In the locally pinned OpenJDK `jdk-25+36` tree, `JavaCompiler.java` lines 624–651
creates a parser using `ParserFactory.newParser` and invokes
`parseCompilationUnit`; lines 939–968 order parsing, module initialization, symbol
entry, attribution, flow analysis, desugaring and generation. Its generation path
at lines 1721–1765 calls `genCode`, which calls `ClassWriter.writeClass` at line
767. `ClassWriter.java` lines 1535–1553 opens the output and calls
`writeClassFile`. These observations identify a pipeline to investigate; they do
not establish a supported public API for internal javac classes. Source license:
OpenJDK GPL-2.0 with Classpath Exception where applicable; no implementation copied.

In pinned Rust 1.91.0, `compiler/rustc_middle/src/mir/mod.rs` lines 1293–1327
define basic blocks containing statements, one terminator, and a cleanup marker.
The comments require unwind blocks to branch only to unwind blocks, and finished
blocks to have a terminator. `mir/syntax.rs` lines 309 and 704 define statement
and terminator variants. These are evidence for explicit control flow and cleanup,
not an RJC safety guarantee. Caller and test audit for this trace remains pending.

- D001 (accepted for prototype): JVM output first; host `javac` emits the class file.
  Reason: preserve JVM linking and verifier behavior while the source language is
  tiny. Later compare direct JDK ClassFile API use. This does not select a permanent
  compiler frontend or backend.
- D002 (accepted): strict ownership is explicit opt-in. Unknown Java calls are not
  classified allocation-free, and arbitrary Java objects never become manually
  freed. Prototype permits no Java calls.
- D003 (accepted): use `Arena.ofConfined()` and `MemorySegment` only for an explicit
  owned integer buffer; release closes the Arena. Views are managed Java wrappers,
  and this prototype does not claim wrapper-allocation elimination.
- D004 (accepted): compiler does a limited source-level check; runtime FFM bounds and
  liveness checks remain. No unchecked memory access or unsafe aliasing is added.
- D005 (open): syntax, production frontend, classfile API backend, JDK minimum,
  general cleanup semantics and support-project reuse require more evidence.
- D006 (accepted): use Gradle multi-project from the start, with wrapper 9.9.3,
  Java toolchains, JUnit/JMH/Cargo integration, and runtime Maven publication
  metadata. The compiler remains the Python prototype for now; the RJC Gradle plugin
  and its proposed DSL are future work. Upstream Rust/OpenJDK archives are local and
  gitignored, not vendored into the project history.
- D007 (accepted): use Gradle Groovy DSL build files (`*.gradle`) at the user's
  request, replacing Kotlin DSL files after IntelliJ reported a missing
  `KotlinBuildScript` base class. Wrapper build verification passes; IDE reload is
  still needed to confirm its editor state.
