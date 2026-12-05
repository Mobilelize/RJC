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

Stage 1 borrow syntax correction: the prototype previously inferred mutable kind
from the declaration when `.borrow()` was used, accidentally accepting a mutable
declaration with the readonly method. It now derives kind from the selected method
and rejects mismatches in both directions. Two negative fixtures cover the cases;
Stage 1 tests passed and the runtime test task was up-to-date. This prototype rule
does not establish Java or Rust borrow semantics.

Runtime close correction: pinned OpenJDK `ArenaImpl.java` lines 46–50 delegates
arena close to its session; `ConfinedSession.java` lines 74–75 checks validity
before closing, and `MemorySessionImpl.java` lines 199–215 checks thread/state.
RJC previously marked its wrapper closed before attempting arena close, so a
wrong-thread failure could block subsequent owner cleanup. It now reads the arena
scope's liveness and closes the arena before reporting it closed. A new test checks
wrong-thread failure, continued owner access, owner cleanup and idempotent close.
Constructor allocation/fill failures also close the newly created arena and retain
any cleanup failure as suppressed. Runtime and Stage 1 tests passed; forced native
allocation failure is not covered by the new test.
Borrow confinement follow-up: pinned OpenJDK `MemorySegment.java` line 599 exposes
`isAccessibleBy(Thread)` and `test/jdk/java/foreign/TestSegments.java` lines
245–246 checks confined versus shared access. Previously RJC allowed a foreign
thread to create a view or mutate its wrapper's closed state without touching the
segment. Borrow creation and view operations/close now check owner-thread access;
a test verifies rejection and continued owner access. Runtime and Stage 1 tests
passed. This does not provide runtime alias enforcement or general thread transfer.
Runtime borrow follow-up: pinned Rust 1.91.0 `library/core/src/cell.rs` lines
1025–1045 and 1120–1135 uses shared and exclusive runtime borrow guards, reporting
conflicts. The independent confined `RjcBuffer` now tracks active shared/exclusive
views, rejects conflicts and owner access/close during a borrow, and releases a
view's guard idempotently on the owner thread. The Stage 1 generator now hoists
views into cleanup resources, closing them before owners on exceptional paths.
Runtime tests exercise conflict and release behavior; an instrumented Stage 1
fixture checks view-before-owner cleanup after a body exception. Full Gradle check
passed (some tasks were up-to-date). This only covers this explicit buffer type,
does not implement Rust `RefCell`, and introduces runtime checks and wrapper state;
performance has not been measured. No Rust code copied.
The generated borrowed-view exception fixture now also runs with the real FFM
runtime before substituting the instrumented test double. It checks that the
expected bounds exception remains primary and no cleanup exception is suppressed;
the test double separately observes view-before-owner close order. Stage 1 tests
passed; the runtime test task was up-to-date. The test does not directly measure
native memory reclamation.
Runtime validation follow-up: OpenJDK `test/jdk/java/foreign/TestSegments.java`
lines 198–219 tests bounds failures. New RJC tests exercise an actual FFM bounds
exception through a mutable view, confirm try-with-resources releases the loan so
the owner can be used and closed, and reject use of a closed view after reborrow.
Runtime and Stage 1 tests passed. These are tests of the explicit buffer, not proof
of general Java alias or lifetime safety.
Generated cleanup order follow-up: pinned Rust `rustc_mir_build/src/builder/scope.rs`
lines 1115–1117 iterates scopes and their drops in reverse, and lines 1865 onward
construct scope cleanup from reverse drop iteration. The straight-line prototype's
generated `finally` now visits owner variables in reverse declaration order. A
fixture checks the generated order and executes an out-of-bounds exceptional path;
compiler and runtime tasks passed. It does not directly observe native deallocation
order or test a close operation that itself throws. Cleanup failure suppression,
full Rust drop ordering, branches, and partial initialization remain open.
Cleanup failure follow-up: pinned OpenJDK `javac/comp/Lower.java` lines 1537–1564
describes try-with-resources desugaring and suppression, and lines 1637–1651 build
the suppressed-exception call. The Stage 1 generator now uses Java
try-with-resources for owner cleanup and retains a body `RuntimeException` or
`Error` as primary if cleanup also fails. An instrumented test double verifies
reverse close attempts, two close failures and suppression under a body failure.
Compiler and runtime tasks passed (runtime tests were up-to-date). This covers the
prototype's unchecked failure paths, not full Rust unwinding or arbitrary Java.
An additional instrumented Stage 1 fixture exercises successful body execution
followed by two cleanup failures. It confirms reverse cleanup order, the first
cleanup failure as primary and the second as suppressed. The Stage 1 task passed.
The deliberately failing test double is used to exercise exception handling; it
is not a claim that the current arena implementation fails in that manner.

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
Follow-up tests place throw points both before and after an explicit ownership
transfer. Separate cleanup paths release the correct owner; a shared cleanup path
that assumes the transfer occurred reports a potentially uninitialized destination
and an outstanding source obligation. Compiler and Stage 1 tests passed. The graph
is hand-built; Java exception-edge inference remains pending.

Combined ownership experiment: Rust 1.91.0 `rustc_borrowck/src/lib.rs` lines
1184–1224 routes accesses through conflict checking; lines 1251–1331 distinguish
reads, reservations and writes against loan kinds. Independently written RJC
`OwnershipAnalysis` now checks moves, reads, writes and explicit loans together
on whole-place names with conservative union at joins. Tests cover moves during a
loan, shared reads, exclusive conflicts, branch joins and loops. This is not a port
of Rust's place conflict or lifetime logic; aliasing and two-phase loans remain
unmodeled. Compiler unit tests and Stage 1 fixtures passed.
Release follow-up: pinned `rustc_mir_transform/src/elaborate_drops.rs` lines
66–84 computes initialization state and prepares drop flags; lines 197–204 clear
flags. The independent experiment now tracks explicit whole-place release as a
possibly released state at joins and rejects release with an active loan, repeated
release, and later access or borrow. Tests cover branch joins and an exceptional
cleanup path after a move. This is not Rust drop elaboration, initialization
tracking, or automatic destruction. Compiler and Stage 1 tests passed.
Exit-obligation experiment: Rust's drop elaboration uses `MaybeInitializedPlaces`
at lines 64–71 and sets drop flags for initialization and arguments at lines
423–452. The independent RJC graph experiment now supports explicit `Own` and
terminal `Exit` operations, tracking possible outstanding whole-place obligations
across joins and explicitly modeled exceptional edges. An explicit move transfers
the obligation out of this modeled scope; it does not model a destination. Tests
cover conditional release, exceptional cleanup and missing cleanup. This is not
automatic destruction, reinitialization, destination tracking or a proof for
arbitrary Java. Compiler and Stage 1 tests passed.
Transfer follow-up: pinned Rust `rustc_mir_dataflow/src/move_paths/builder.rs`
lines 73–94 builds move-path entries and parent/child links. The RJC experiment
now has an explicit whole-place `Transfer` with a fresh destination, tracks the
destination's cleanup obligation, and rejects potentially absent sources, reused
destinations and active loans. Tests cover branch-dependent ownership, release of
the destination and loan conflicts. This does not implement Rust move paths,
partial moves, reinitialization or arbitrary aliasing. Compiler and Stage 1 tests
passed; no Rust code was copied.
Conditional initialization follow-up: pinned `rustc_mir_dataflow/src/impls/initialized.rs`
lines 102–138 and 192–228 separately track possibly initialized and possibly
uninitialized places. The RJC experiment now rejects access or borrowing of a
tracked owner that may not have been initialized, including a destination created
on only one branch. Tests also cover releasing the transferred destination on an
exceptional cleanup path. The representation remains whole-place and experimental;
compiler and Stage 1 tests passed.
Loan exit experiment: pinned `rustc_borrowck/src/dataflow.rs` lines 435–468
computes loans out of scope and removes them from the active dataflow state. The
RJC experimental IR instead requires explicit `End` operations and now reports
loans possibly active at explicit terminal exits, including exceptional exits.
Tests cover both branches ending a loan and one path leaving it active. This is a
conservative local rule, not Rust non-lexical lifetime inference or a model of
returning a borrow with a valid external lifetime. Compiler and Stage 1 tests passed.
Loan access follow-up: `rustc_borrowck/src/lib.rs` lines 1289–1295 distinguishes
reads against shared loans, and lines 1329–1363 handle write conflicts. The
independent RJC experiment now represents reads and writes through explicit loans,
rejects use after a possible end, and rejects writes through shared loans. Tests
cover shared/exclusive access and conditional endings. This does not model Rust
reborrows, projections or inferred lifetimes. Compiler and Stage 1 tests passed.
Repeated loan-site correction: pinned Rust `rustc_borrowck/src/borrow_set.rs`
lines 13–31 indexes loans by borrow site, while `tests/ui/borrowck/borrowck-lend-flow-loop.rs`
contains loop lifetime cases (not executed here). RJC's experimental set-based
model previously collapsed repeated live shared-loan instances at one site, so a
single end could hide an earlier instance. Both experimental analyses now reject
re-entering a loan site while its prior loan may still be active, including shared
loans. Re-entering after an end is accepted. Compiler and Stage 1 tests passed.
This is a conservative limitation of the prototype, not Rust-equivalent NLL.
Graph completeness follow-up: pinned `rustc_middle/src/mir/mod.rs` lines
1301–1310 and 1329–1339 document that completed MIR blocks must have terminators.
The experimental `analyzeComplete` entry point now reports reachable terminal
blocks lacking explicit `Exit`, including exceptional targets, while allowing
unreachable blocks and cycles. This detects missing modeled exits, not missing
exceptional edges: the frontend must still supply those edges. Compiler and Stage 1
tests passed.
Untracked-place follow-up: pinned `rustc_borrowck/src/lib.rs` lines 2200–2204
checks move-data lookup for local places. The experimental `analyzeComplete` now
reports reachable accesses, borrows and transfer sources that lack an explicit
`Own` or transfer destination in the graph. The older `analyze` entry point still
supports partial experiments and must not be treated as a complete safety check.
Tests cover tracked and untracked owners; compiler and Stage 1 tests passed. This
does not establish Java symbol identity or alias information.
Place identity follow-up: pinned Rust MIR `rustc_middle/src/mir/mod.rs` line 244
stores locals in an indexed declaration table. Until RJC has symbol identities,
`analyzeComplete` rejects multiple static introductions of the same place name,
including transfer destinations on separate branches. This is deliberately more
restrictive than Java assignment or Rust reinitialization; it prevents accidental
merging of distinct obligations and is not a permanent language rule. Compiler
tests and Stage 1 fixtures passed.
Unknown-effect experiment: pinned Rust MIR `rustc_middle/src/mir/syntax.rs`
lines 812–827 represents call operands, destination, and unwind action explicitly.
The independent experimental graph now represents an `UnknownEffect` and its
complete-graph check rejects reachable unknown effects, including on exceptional
paths. This is RJC's conservative proposed policy, not a claim that Rust performs
the same effect analysis. The Java audit is not yet lowered into these operations;
external contracts and verified call summaries remain pending. Compiler and Stage 1
tests passed.
Allocation bridge follow-up: explicit Java allocation findings now lower to IR
`Allocation` operations classified unresolved with their source path, line and
evidence text. The experimental coverage gate runs deterministic analysis, which
rejects these sites and the separate incomplete-control-flow marker. Tests confirm
classification, evidence, source line and resulting diagnostics; compiler and
Stage 1 tests passed. Java CFG lowering and evidence verification remain pending.
Source position follow-up: pinned OpenJDK `com/sun/source/util/SourcePositions.java`
defines tree start and end positions. Java allocation findings now retain both
offsets, and the IR site label includes the source start offset. Tests verify two
identical allocations on one line retain distinct positions and IR labels. Offsets
identify a site within a particular source version; they are not stable across
source edits. Compiler and Stage 1 tests passed.
Effect inventory follow-up: the flat bridge now assigns an ordinal to each audit
effect so identical same-line calls are not collapsed by diagnostic deduplication.
A test verifies two same-line calls remain distinct. The ordinal is local to the
audit result and is not a stable source identity; precise effect offsets remain
pending. Compiler and Stage 1 tests passed.
Effect position follow-up: audit effects now retain javac start/end source offsets,
and the bridge uses source path plus start offset instead of an inventory ordinal.
A test checks the source substring and two identical same-line call diagnostics.
These offsets are tied to a source version and can be unavailable for synthetic
nodes; the audit does not claim stable identities across edits. Compiler and Stage 1
tests passed.

Allocation classification experiment: the requested deterministic, managed,
eliminated and unresolved categories are now represented as explicit RJC IR
claims with required evidence text. A separate experimental deterministic check
rejects managed/unresolved sites and also rejects deterministic/eliminated claims
until their evidence can actually be verified. Reachability includes explicit
exceptional edges. This is proposed RJC policy, not a port of a Rust allocation
classifier; ownership does not imply storage placement. Tests cover all classes,
exceptional paths and unreachable blocks. Compiler and Stage 1 tests passed.
Audit bridge follow-up: `AuditOwnershipBridge` translates the Java source audit's
allocation and effect inventory into explicit unknown-effect IR operations with
source file and line information, rejecting javac-error results. Since this flat
inventory has no control-flow or complete allocation coverage, it always includes
an unresolved coverage marker: even an empty inventory cannot pass complete
ownership analysis. This is a conservative diagnostic bridge, not Java CFG
lowering or a strict compiler. Tests cover allocations, calls, empty inventory and
compiler errors; compiler and Stage 1 tests passed.
Bridge entry-point follow-up: the Java audit CLI now exposes `--require-complete`,
also available as Gradle property `rjcAuditRequireComplete=true`. It runs the
experimental complete-graph check and fails on unresolved coverage. A test checks
that an empty class succeeds in inventory mode but fails the coverage gate. This
is not an implementation of Java strict mode. Compiler and Stage 1 tests passed.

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
Multi-file follow-up: pinned `javac/main/JavaCompiler.java` lines 1018–1022 accepts
an iterable of source files and parses them as a compilation group. The audit now
accepts multiple source paths in one javac task, and Gradle can scan a directory
via `rjcAuditDir`. Compiler errors include the source name. Tests cover cross-file
resolution and empty input; the compiler tests, Stage 1 fixtures and runtime source
directory audit passed. External dependencies and annotation processing remain
unsupported by the audit configuration.
Classpath follow-up: pinned OpenJDK `javax/tools/StandardJavaFileManager.java` line
358 defines `setLocationFromPaths`. The audit now accepts an explicit replacement
classpath through its API and `rjcAuditClasspath` Gradle property. A test compiles
an external dependency and confirms resolution fails without and succeeds with the
provided classpath. Annotation processing and module-path configuration remain
unsupported. Compiler and Stage 1 tests passed.
Module-path follow-up: pinned OpenJDK `javax/tools/StandardLocation.java` line 106
defines `MODULE_PATH`. The audit now configures that location through
`setLocationFromPaths`, including through `rjcAuditModulepath`. A test compiles an
exported dependency module and verifies that an audited module resolves it only
with the supplied module path. Compiler and Stage 1 tests passed. Annotation
processing, module source-path configuration and generated sources remain pending.
Constructor effects follow-up: pinned `javac/comp/Lower.java` lines 2953–2961
handles constructor invocation and argument conversions for `new` expressions.
The audit now emits both an unresolved allocation site and an unknown constructor
effect for each explicit object creation. This avoids treating constructor bodies
or transitive calls as allocation-free. Tests cover object and array creation and
multiple constructors; compiler and Stage 1 tests passed. Explicit `this(...)` and
`super(...)` invocations are already reported as unknown calls when present.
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
Follow-up: `Lower.java` lines 3262–3298 checks primitive/reference conversion and
lowers boxing through a wrapper `valueOf` call; whether that call allocates at
runtime is not assumed. The Java audit now flags primitive-to-reference variable
initializers and assignments as unresolved boxing effects. Unit tests cover boxed
locals, `Object` targets, primitive locals, assignments and explicit `valueOf`.
Arguments, returns, conditional expressions, casts and other boxing contexts are
not yet classified, so the audit remains incomplete.
Follow-up: primitive method return expressions targeting reference types are now
flagged as possible boxing. Lambda bodies stop the search for an enclosing method,
so their returns are not incorrectly classified using that method's return type.
Tests cover boxed and primitive returns and a nested lambda; lambda return boxing,
arguments, casts and other conversion contexts remain pending. Compiler tests and
Stage 1 fixtures passed.
Further follow-up: pinned OpenJDK `Lower.java` lines 2960 and 3224–3231 routes
method arguments through `boxArgs` and translates fixed parameters to their
expected types. The audit now flags primitive arguments to reference parameters
for resolved fixed method parameters using the attributed method signature. The
varargs tail, constructor arguments, lambda returns and other contexts remain
unclassified. Tests cover primitive and reference parameters and explicit boxing;
compiler and Stage 1 tests passed.
Pinned OpenJDK `Lower.java` lines 2954–2961 also passes constructor arguments to
`boxArgs`. The audit now inspects fixed constructor parameters using the resolved
constructor as a member of the constructed type. Tests cover overloaded primitive
and reference constructors and a generic constructed class. Varargs tails and
generic constructor method inference remain unclassified. Compiler and Stage 1
tests passed; source code was not copied.
Varargs follow-up: `Lower.java` lines 3237–3248 translates expanded elements to
the varargs element type before constructing the array. The audit now flags
primitive elements passed to reference-typed varargs in methods and constructors;
an existing array argument and primitive varargs do not produce boxing warnings.
Tests passed. Generic inference and other conversion contexts remain incomplete.
Expression follow-up: pinned `Lower.java` includes cast lowering at line 2779 and
conditional lowering at line 3070. The audit now flags primitive expressions cast
to reference types and primitive conditional branches with an attributed reference
result as possible boxing. Tests cover reference and primitive casts and a mixed
conditional. It does not model every poly expression or implicit conversion;
compiler and Stage 1 tests passed.
Array initializer follow-up: pinned `javac/comp/Lower.java` lines 4257–4261
translates array initializer elements to the array element type. The Java audit now
flags primitive elements of reference array initializers as unresolved boxing
effects. A test covers `Object[]`, `Integer[]` and primitive `int[]`; compiler and
Stage 1 tests passed. This remains an inventory, not a proof of runtime allocation.
Lambda follow-up: pinned `javac/comp/Attr.java` lines 3159–3187 uses the target
descriptor during lambda attribution, and `LambdaToMethod.java` lines 815–819 uses
the functional descriptor for generated linkage. The audit now records primitive
lambda expression and block-return values as unresolved boxing risks. It does not
yet resolve the functional descriptor, so it deliberately reports both boxed and
primitive-return functional interfaces; it does not assert that boxing occurs.
Tests cover both forms and a reference return; compiler and Stage 1 tests passed.
Follow-up: OpenJDK `JavacElements.java` lines 726–731 implements the public
`Elements.isFunctionalInterface` query. The audit now uses that query, member
enumeration and `Types.asMemberOf` to resolve a single abstract method's return
type when exactly one abstract member is found. Primitive or void returns suppress
the lambda-return boxing warning; reference returns retain it. Ambiguous or
unresolved descriptors remain unresolved. Tests cover `Supplier<Integer>` and
`IntSupplier`; compiler and Stage 1 tests passed. More complex inherited and
intersection descriptors remain conservatively unresolved.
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

### Explicit audit path entries

In pinned OpenJDK jdk-25+36, `src/jdk.compiler/share/classes/com/sun/tools/javac/file/Locations.java`
lines 207–221 describe and split empty search-path elements; lines 782–786 configure
the user class path to substitute the current directory. This is implementation
evidence for javac's class path, not a claim about all module-path behavior.
OpenJDK source is GPL-2.0 with Classpath Exception where applicable; no code was copied.

- D009 (experimental): reject empty entries in explicit audit CLI classpath and
  module-path lists. A caller can explicitly supply `.`. This avoids accidentally
  widening the requested dependency set and does not change javac or the audit API's
  explicit `List<Path>` inputs. Tests exercise leading and trailing empty entries.

### Unverified moves across the model boundary

In pinned Rust 1.91.0, `compiler/rustc_mir_dataflow/src/move_paths/builder.rs`
lines 520–526 calls `gather_move` for an MIR move operand; `move_paths/mod.rs`
lines 361–366 exposes move-data gathering. The drop-elaboration caller in
`compiler/rustc_mir_transform/src/elaborate_drops.rs` lines 60–78 gathers moves
and computes possible initialized and uninitialized places. This is evidence of
tracked move state, not proof that RJC models Rust's complete drop rules. Rust's
source is MIT OR Apache-2.0; no implementation was copied.

- D010 (experimental): a bare RJC IR move still represents an escape in the
  low-level analysis, but complete-graph and deterministic checks reject it
  because no verified recipient or external ownership contract is represented.
  Transfers to tracked fresh destinations remain supported. Unit tests cover
  normal and exceptional paths, unreachable blocks, and tracked transfers.

### Valid operation kinds in the ownership experiment

Pinned Rust 1.91.0 `compiler/rustc_middle/src/mir/syntax.rs` defines `BorrowKind`
at lines 153–180 and `MutBorrowKind` at lines 200–203; these Rust enum variants
represent explicit borrow categories. This is a representation observation, not
evidence that RJC implements all of those categories. Rust source is MIT OR
Apache-2.0; no implementation was copied.

- D011 (experimental): RJC IR constructors reject null access and loan kinds and
  null or blank owner/loan names. Java enum fields can otherwise hold null, which
  could evade kind comparisons. Unit tests cover the affected operation types;
  frontend symbol identity and alias verification remain pending.

### Boxed updates and string compound assignment

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Lower.java`
lines 3352–3388 rewrites compound assignment when boxing is required. Lines
3446–3467 lower boxed postfix updates through a compound assignment, and lines
3471–3495 handle boxed prefix and postfix updates. Lines 3397–3403 also handle
string compound assignment. `boxPrimitive` at lines 3285–3298 uses wrapper
conversion; the runtime allocation outcome is not established by this trace.
OpenJDK source is GPL-2.0 with Classpath Exception where applicable; no code copied.

- D012 (experimental): report boxed update expressions and string `+=` as
  unresolved effects in the javac-tree audit. Tests include primitive updates as
  controls. This inventory is incomplete and cannot establish allocation freedom.

### Calls implicit in iteration and resource cleanup

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Lower.java`
lines 3548–3552 chooses array or Iterable enhanced-loop lowering. Lines 3646–3653
and 3658–3689 show the Iterable iterator, hasNext and next calls. Lines 4303–4307
select try-with-resources lowering and lines 1682–1692 construct a close call.
These findings describe javac lowering, not the actual effects of user methods.
OpenJDK is GPL-2.0 with Classpath Exception where applicable; no code was copied.

- D013 (experimental): the source audit flags non-array enhanced loops and each
  try-with-resources resource as unresolved implicit call effects. Array loops and
  ordinary try statements are controls; tests include multiple resource closes.
  Exception suppression, conversions, and other implicit calls remain to audit.

### Assertion failure construction

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Lower.java`
lines 3117–3138 lowers a non-constant-true assertion to a conditional throw of a
new `AssertionError`; lines 547–557 build and resolve the constructor expression.
The constant-true case becomes a skip. Source is GPL-2.0 with Classpath Exception
where applicable; no implementation copied.

- D014 (experimental): report each source `assert` as an unresolved failure
  construction effect, including constant-true cases conservatively. Tests check
  source offsets, nested explicit calls, and propagation to deterministic analysis.
  This does not model assertion enablement or prove runtime allocation.

### Enhanced-loop array element conversion

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Lower.java`
lines 3555–3574 describe array enhanced-loop lowering, and lines 3602–3617 build
the element access as the loop-variable initializer and translate it. Lines
3260–3279 handle required boxing during translation. This is source evidence for
the conversion path; it does not prove allocation at runtime. OpenJDK is GPL-2.0
with Classpath Exception where applicable; no implementation was copied.

- D015 (experimental): flag primitive-array elements assigned to reference
  enhanced-loop variables as potential boxing; report unresolved type information
  conservatively. Tests cover wrapper and supertype variables, primitive widening,
  inferred `var`, reference arrays and propagation through the IR bridge. Other
  implicit conversion contexts remain under investigation.

### Generated local-name collisions

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Lower.java`
lines 669–683 constructs fresh synthetic names by checking a scope; lines 686–687
describe checking conflicts with user symbols. This is evidence for the need to
manage generated names, not a direct implementation of javac's algorithm. OpenJDK
is GPL-2.0 with Classpath Exception where applicable; no code was copied.

- D016 (prototype): map Stage 1 owner and view identifiers to distinct generated
  Java locals. The prototype's source identifier grammar excludes `$`, which
  keeps these locals separate from source names. An end-to-end test exercises
  `args`, `System`, a Java keyword, a move, borrow, read and cleanup. Generated
  class-name collisions and general Java name resolution remain separate work.

### Generated output class names

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/parser/Tokens.java`
lines 95–159 defines keyword, literal and underscore tokens. In
`comp/Lower.java` lines 669–687 javac documents synthetic-name conflict handling;
`parser/JavacParser.java` lines 3854–3879 checks restricted type names depending
on source version. These traces do not constitute a complete Java name resolver.
OpenJDK source is GPL-2.0 with Classpath Exception where applicable; no code copied.

- D017 (prototype): qualify generated runtime and `java.lang` references, allowing
  output classes named like those types. Reject Java reserved and restricted type
  names and, conservatively, `java` and `dev`, which shadow generated package
  references. End-to-end tests compile and run `System`, `RjcBuffer`, `String` and
  `Throwable`, and exercise rejected names. The class-name grammar remains ASCII
  and version-specific completeness is not claimed.

### Decimal literal emission and target ranges

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/parser/JavacParser.java`
lines 945–965 distinguishes invalid octal/binary digits and oversized integral
literals; `JavaTokenizer.java` line 622 notes octal digit scanning. The Java
backend therefore cannot safely emit the prototype's decimal text unchanged when
it has leading zeroes. Source is GPL-2.0 with Classpath Exception where applicable;
no implementation was copied.

- D018 (prototype): interpret matched numeric literals as decimal, normalize them
  before Java generation, and reject buffer sizes and offsets outside signed
  64-bit range and written values outside signed 32-bit range. Source diagnostics
  precede javac; runtime still checks bounds and allocation. Tests execute
  leading-zero and minimum-int cases and reject out-of-range and very long values.

### Monitor synchronization effects

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/jvm/Gen.java`
lines 1471–1502 emits `monitorenter` and a finalizer containing `monitorexit` for
synchronized statements. HotSpot `src/hotspot/share/interpreter/abstractInterpreter.cpp`
lines 170–174 selects synchronized interpreter entry kinds for synchronized methods;
`src/hotspot/share/oops/method.hpp` lines 517 and 564 identifies method synchronization
and monitor bytecodes. This does not establish optimization or scheduling behavior.
OpenJDK is GPL-2.0 with Classpath Exception where applicable; no code was copied.

- D019 (experimental): record source synchronized statements and methods as
  unresolved monitor effects, including static and nested cases. Tests exercise
  source positions and propagation to the deterministic gate. This is an inventory,
  not a complete concurrency or lock analysis.

### Volatile field effects

Pinned OpenJDK jdk-25+36 `src/hotspot/cpu/x86/templateTable_x86.cpp` lines
2164–2189 describes x86 interpreter volatile ordering and its barrier helper;
lines 2740–2746 show a volatile-store flag check. This is architecture-specific
implementation evidence, not a complete Java memory-model or JIT audit. OpenJDK
is GPL-2.0 with Classpath Exception where applicable; no code was copied.

- D020 (experimental): use attributed javac symbols to report references to
  volatile fields as unresolved effects. Tests cover reads, writes, updates,
  qualified and static fields, local-variable shadowing and propagation to the
  IR gate. The inventory does not classify read versus write or prove ordering.

### Switch expression result conversions

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Attr.java`
lines 1635–1669 attributes switch expressions and collects yield result types,
avoiding nested class and lambda bodies. `comp/TransTypes.java` lines 847–851 and
908–912 translate switch expressions and yields. Public `TreeScanner.java` lines
399–406 scans a rule's body or a statement case's statements. These are source
observations, not proof that every conversion is inventoried. OpenJDK is GPL-2.0
with Classpath Exception where applicable; no code was copied.

- D021 (experimental): flag primitive arrow and explicit yield results when the
  attributed enclosing switch expression is reference-typed. Tests cover nested
  switches, primitive results as controls, source spans and IR-gate propagation.
  Other conversion contexts and runtime allocation outcomes remain unresolved.

### Loan ends in the borrow-only experiment

Pinned Rust 1.91.0 `compiler/rustc_borrowck/src/borrow_set.rs` lines 73–86 records
borrow kind, region and places. `compiler/rustc_borrowck/src/dataflow.rs` lines
444–468 describes killing loans that leave scope and begins place-based kill
handling. These sources motivate explicit loan state; RJC does not implement
rustc's inferred regions or place-conflict logic here. Rust source is MIT OR
Apache-2.0; no implementation was copied.

- D022 (experimental): the borrow-only graph tracks both possibly active and
  possibly absent loans and diagnoses an end when the loan may be absent. Tests
  cover branch joins, repeated ends, valid paths and loop reuse. Its diagnostics
  now distinguish conflicts from missing loans. This does not establish frontend
  coverage, exceptional flow, alias safety or non-lexical lifetime inference.

### Conservative overlap in the borrow-only experiment

Pinned Rust 1.91.0 `compiler/rustc_borrowck/src/places_conflict.rs` lines 66–95
defines overlap and no-overlap biases for place conflict queries; the exit
invalidation caller in `compiler/rustc_borrowck/src/lib.rs` lines 1815–1824 uses
overlap bias. This is a design reference, not equivalence to Rust place projections
or its region analysis. Rust source is MIT OR Apache-2.0; no code was copied.

- D023 (experimental): add a borrow-only mode that treats any pair of place names
  as potentially overlapping. Tests cover shared and exclusive loans, explicit
  ends, distinct names and branch joins. The exact-name mode remains available;
  neither mode determines Java aliases or constitutes a complete safety check.

### Conservative overlap in the combined ownership experiment

The pinned Rust 1.91.0 place-conflict implementation and overlap-biased caller
traced in D023 are the source reference for this adaptation. RJC's whole-name
approximation does not implement rustc's projection or region rules. Rust source
is MIT OR Apache-2.0; no implementation was copied.

- D024 (experimental): add a combined complete-graph mode that treats distinct
  place names as potentially overlapping when checking loans, owner accesses and
  transfers, and reports simultaneously active owner introductions as potentially
  overlapping. The deterministic gate uses this mode. Tests cover possible alias
  reads, borrows and transfers, shared reads, and overlapping owner obligations.
  This deliberately rejects some distinct resources until verified allocation
  identity exists; it is not Java alias inference or a complete safety proof.

### Stage 1 acceptance and diagnostics

Pinned Rust 1.91.0 `compiler/rustc_errors/src/diagnostic.rs` lines 1249–1256
records a diagnostic span and uses its primary span for sorting. Pinned OpenJDK
jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/jvm/ClassWriter.java`
lines 1535–1553 resolves class output and calls `writeClassFile`. These are source
references for location-bearing diagnostics and the selected javac backend, not
claims that the prototype reproduces either compiler. Rust is MIT OR Apache-2.0;
OpenJDK is GPL-2.0 with Classpath Exception where applicable. No code copied.

- D025 (Stage 1 vertical slice accepted): retain the scoped Python frontend and
  javac JVM backend for this milestone. Unreleased owner/view diagnostics now point
  to declarations; invalid UTF-8 produces a normal error. Gradle task inputs include
  the runtime source and exclude generated example output. The acceptance run on
  Temurin 25.0.3 and Python 3.12.3 passed Gradle `check`, `:compiler:compileSample`,
  `javap` inspection, JVM `-Xverify:all`, negative fixtures, runtime cleanup,
  confinement and reflection probes. The sample printed `123`. This is not full
  Java compatibility, general Rust-equivalent ownership, or a supported JDK matrix.

The Stage 1 runtime creates a managed `RjcBuffer.View` for each source-level
borrow (`runtime/src/main/java/dev/rjc/runtime/RjcBuffer.java` lines 53–58); it
also uses managed arena/segment API objects. No allocation-elimination measurement
is claimed. For the class-loading probe, pinned OpenJDK jdk-25+36
`src/java.base/share/classes/java/lang/ClassLoader.java` lines 956–962 delegates
class definition to `defineClass1`; HotSpot's `classfile/classFileParser.cpp`
lines 3402–3407 checks the SourceFile attribute. The probe changes source-file
metadata and defines a separate class; it does not cover arbitrary transformations.
