# RJC implementation status

Updated: 2026-12-05

## Current checkpoint

M0 and M1 are complete. M2 remains in progress alongside the first M8 experiment.
The starting Git tree was clean. A re-run of the baseline test suite counted
279 tests, with zero failures or errors, before the changes below.

### Policy attribution and JVM optimization checkpoint

- `StrictSourcePolicy` attributes input units together and retains the package
  ancestry check. It records the location and attributed package, type, or method
  behind each strict marker. The regression checks the reported method when its
  body depends on a sibling input.
- `--target` now selects the javac release in policy discovery, the effect
  inventory, strict validation, ownership lowering, and class generation.
  An audit regression accepts `List.getFirst()` at target 21 and rejects it at 17.
- `scalar-replace-int-arrays` is a compile-only opt-in. It eliminates the fresh
  array and its access bytecode in `examples/optimization/Calculator.java`. It
  uses ASM 9.10.1 in the compiler and emits standard JVM class files. The option
  permits removal of the erased allocation's failure and observability, and it
  disables processors.
- Differential tests exercise signed overflow, nested reads and writes, default
  zero, exceptions and line information, reflection, concurrent calls and
  independent class loading. Negative tests retain dynamic indexing, aliases,
  escapes, identity observations, branches, and handlers.
- The interpreted allocation probe measured 32 B/call for javac and 0 B/call
  for RJC. Warmed HotSpot measured 0 B/call for both variants. See the [probe
  setup and results](BENCHMARK-RESULTS.md#local-int-array-scalar-replacement-2026-12-05).
- The pinned Rust 1.91.0 Stage 2 comparison ran separately using the toolchain
  already cached under `build/upstream-rust-toolchain/`. The default `rustc`
  on PATH is still 1.94.1.

The final command passed with **283 JUnit tests**, zero failures or errors, the
Stage 1 positive and negative fixtures, the JVM examples, and the pinned Rust
comparison. The JSON report covers `rjcVerifyLocal` and its PATH probe. The
separate comparison task used the explicit executable below.

```powershell
.\gradlew.bat rjcVerifyLocal :compiler:stage2RustComparison --offline '-PrjcRustc=build/upstream-rust-toolchain/rustup/toolchains/1.91.0-x86_64-pc-windows-msvc/bin/rustc.exe'
```

## M0 — reproducible baseline (complete)

- `.\gradlew.bat --version`: Gradle 9.9.3, revision
  `0dd6ee0b627383856db81ba6635c3fc6718160ce`.
- `java -version` / `javac -version`: Temurin 25.0.3+9, JDK 25.0.3.
- `.\gradlew.bat rjcVerifyLocal --rerun-tasks`: `BUILD SUCCESSFUL`; 18 tasks
  executed. The report is [rjc-verification.json](../build/rjc-verification.json):
  270 tests, 0 failures, 0 errors. `:compiler:stage1PrototypeTest` passed.
- Existing examples ran and printed `123`, `42`, and `28` / `[6, 9, 2, 3]`.
  The new strict Java example compiled and ran, printing `42`.
- `rustc --version` reports 1.94.1 (`e408947bf`), not pinned rustc 1.91.0
  (`f8297e351`). `:compiler:stage2RustComparison` was not run with the wrong
  compiler. This is a research comparison blocker, not a build blocker.
- The wrapper initially could not connect to its daemon inside the filesystem
  sandbox. Running the authorized Gradle command outside that sandbox succeeded;
  later commands can use `GRADLE_USER_HOME=.gradle-home` to avoid the denied
  global wrapper-cache lock.

## M1 — javac-backed ordinary-Java path (vertical-slice gate complete)

Implemented:

- `dev.rjc.compiler.Rjc` exposes `audit`, `check`, and `compile`. Compatibility
  mode is the default and accepts one or more ordinary Java source files through
  javac. It preserves javac annotation processing. The `--target` option maps to
  javac `--release`.
- Explicit `--policy strict` accepts a deliberately narrow subset: one top-level
  class; one `public static void main(String[])`; primitive local expressions;
  local `RjcOwnedBuffer` and view construction, reads, writes, borrows and moves;
  `try-with-resources`; and `RjcConsole.printInt`. Unsupported fields, methods,
  nested types, non-policy annotations and calls without a strict contract fail
  closed. `--policy auto` recognizes source-retained `@RjcStrict` on a class or
  method and inherits the marker through the current/parent package-info chain.
- The strict source-unit whitelist feeds the existing Java ownership CFG and
  complete-graph analysis. Coverage output distinguishes `VERIFIED`, `REJECTED`
  and `UNKNOWN`. Strict mode disables processors and places the runtime loaded by
  the compiler before user classpath entries. Output is compiled in a temporary
  sibling directory and published only after success to an empty destination.
- `RjcRuntimeContract` metadata marks narrowly trusted valid-handle close
  operations for the owner and view. A successful strict demo and exceptional
  body-exit test verify the javac-generated cleanup call. This assumes the runtime
  implementation is not replaced or transformed after compilation.
- The Python `.rjc` prototype remains in `check` as a regression fixture.

Verification after M1 changes:

- `.\gradlew.bat :compiler:test --rerun-tasks`: passed; all 8 `RjcTest`
  integration tests passed.
- `.\gradlew.bat rjcVerifyLocal --rerun-tasks`: passed; all 270 JUnit tests,
  Stage 1 positive/negative fixtures, existing examples and strict Java compile/run
  passed. Exact machine-readable result is in `build/rjc-verification.json`.
- Positive cases cover ordinary Java single- and multi-file compatibility,
  strict owner/view use, explicit transfer, JVM execution, and exceptional cleanup.
  Negative cases cover use after move, borrow conflict, use after close, unknown
  calls, unsupported fields, and output preservation/no publication on failure.

## M2 — policy foundation (in progress)

Added `@RjcStrict` source-retention annotation targets for package, type and method,
and `--policy auto` detection for class/method annotations through attributed javac
symbols. Explicit `--policy strict` and the compatibility default remain available.
`rjc audit` in compatibility mode also invokes the existing read-only allocation
and effect scanner without rejecting Java source. `--policy auto` now detects
`@RjcStrict` on the source type/method or in `package-info.java` for the current
package and parent package chain. An explicit compatibility policy rejects a
source with inherited `@RjcStrict` rather than weakening it. Seventeen compiler CLI
integration tests pass. The full `rjcVerifyLocal` gate passed after these changes:
279 tests, zero failures/errors after the policy-axis changes. See
[rjc-verification.json](../build/rjc-verification.json).

Added independent CLI axis names: `--safety` (`--policy` remains a compatibility
alias), `--memory managed|deterministic`, and `--optimization off`. The first
deterministic-memory implementation rejects any allocation/effect from the
conservative source inventory and additionally requires the existing strict
verified subset, even when safety is configured as compatibility. Added positive,
negative allocation/call-effect and unsupported-optimization tests. Other presets fail
explicitly. This is a fail-closed slice, not a general Java allocation proof;
hierarchical project/module/package/type/method/resource policies, `rjc.toml`,
and transitive effects remain unimplemented.

Prior M2 verification: `.\gradlew.bat --no-daemon rjcVerifyLocal` succeeded on
Gradle 9.9.3 / Temurin 25.0.3: 279 tests, 0 failures, 0 errors; existing strict
Java example and prototype regression tests passed. Rust comparison remains
unavailable because host rustc 1.94.1 differs from pinned 1.91.0.

The package strict-marker chain and CLI strict/compatibility conflict are covered.
Full project/module/package/class/method precedence for multiple policy kinds,
override checks and ownership/borrow/mutable/managed/external-effect contracts
remain unimplemented. No annotation was added for a contract the strict gate does
not consume.

Architecture direction reaffirmed: ordinary Java is the optimization input;
safety, memory and optimization policies are independent; strict memory
requirements reject unproven guarantees, while compatibility mode may preserve
JVM behavior. Interprocedural effects should include allocation, copying,
mutation, aliasing, escape, blocking, synchronization, boxing, dispatch,
exceptions and cleanup. Optimizations should complement HotSpot and be reported
with correctness evidence separate from estimated performance benefits. These
are roadmap requirements, not current compiler capabilities. The illustrative
`Frame` example and performance expectations are in `docs/ARCHITECTURE.md`.

Known limits: the strict source grammar and class shape are tiny; there is no
general Java strict mode, helper-method support, full typed policy hierarchy, full CFG
coverage, interprocedural effects, deterministic allocation proof, generated
cleanup, or cross-JDK test matrix. Runtime metadata is a trusted
compile-time boundary, not an anti-transformation mechanism. No performance claim
is made.

## Next implementation task — continue M2 policy resolution

Compute effective policy for each declaration using the resolved `@RjcStrict`
origins. Require verifier coverage for every affected declaration before relaxing
the one-unit gate. Test inherited markers across mixed source roots and overrides
that would weaken inherited guarantees. Then add summaries for
statically bound helper calls with a finite worklist over recursive call groups.
Keep external and virtual dispatch conservative. `rjc.toml` remains provisional
until its precedence and diagnostics have executable tests.

Start with:

```powershell
.\gradlew.bat rjcVerifyLocal
Get-Content docs/IMPLEMENTATION-STATUS.md
```

## Remaining roadmap

M2 is in progress. The full acceptance gates for M3–M13 remain pending. The Java source-to-IR audit
and research ledgers are not safety certifications. Rust `Box`/`Rc`/`Arc`/`Weak`,
`RefCell`, `Pin`, `Send`/`Sync`, NLL, partial moves, async/coroutine lowering,
allocation proofs, concurrency and optimizer mechanisms remain as recorded in
`docs/STAGE2-COVERAGE.md` and `docs/RESEARCH-LEDGER.md`.
