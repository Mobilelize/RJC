# RJC development infrastructure

## Javelin reference audit

Javelin was inspected read-only at `C:/Users/Lize/Documents/Coding/Javelin`.
The local Git HEAD resolved to `af9c776532e33bae9f9fd00b049d29ea8ce34264`.
Findings describe the files inspected in the local tree. Javelin's tools
were reviewed from their implementations and existing artifacts.
Its project license is LGPL-3.0-or-later. RJC adapts the workflow concepts
with its own implementation.

The committed snapshot manifest and the existing gate report were readable.
Chromium's CSS property input was also readable. Git access to the sibling
Chromium and Skia checkouts was denied in this environment, so the reported
upstream commits come from the manifest. The Javelin build and generators
were left untouched.

| Javelin mechanism and source trace | Where it helps | RJC decision |
|---|---|---|
| `upstream/revisions.toml` and `upstream/scope/planned.tsv` feed `tools/snapshot/snapshot.py`, `extract.py` and `crosscheck.py`. The committed `upstream/snapshot/MANIFEST.json` names Chromium `b8e05e05` and Skia `c8844875`. `scripts/ledger/verify_snapshot.py` rebuilds into a temporary directory and compares shards and manifest. | Normal builds can consume the pinned inventory without rescanning all upstream C++. Recovery and parse-error records make incomplete extraction visible. Snapshot statistics also contain elapsed time, so the determinism check compares authoritative artifacts. | Adapt the pin, scope, and regeneration pattern. Keep current RJC source pins. Start with explicit native IR scope from javac-compiled sealed types. Add selected upstream inventories using upstream metadata after evaluating extractors. Omit Javelin's C++ parser and machine-specific checkout defaults. |
| `upstream-api/…/Upstream.java` defines symbol identities used in Blink and Skia source. `TagScanner.java`, `Snapshot.java`, `Ledger.java` and `Gate.java` connect source tags to the inventory and ledger. `Gate.checkBehavior` looks up referenced evidence. `upstream/ledger/behavior.tsv` links test batteries and Chrome cases. HarfRust has a separate source gate. | Coverage, original source and verification evidence can be located without reconstructing them from the port. Classification and behavioral checks are distinct. | Adapt stable IDs, evidence references, and narrow scope. In RJC the sealed IR provides independent evidence of the tracked operations. Avoid blanket source tags or class-wide waivers for ordinary Java. |
| `PlannedLock.java` checks the normalized hash of `planned.tsv` against the lock and the last decision log entry. The Gradle `acceptPlanned` task requires a reason. | A change in project requirements is reviewable separately from implementation progress. | Adapt explicit scope and policy decisions first. Evaluate a lock once RJC has a stable, independently enumerated scope. |
| Root `build.gradle` runs `:tools:upstreamGate`, `:tools:fidelityCheck` and `:tools:sourceGate` on `check`. Its `markerIndex` task adds a generated index to module outputs. `fidelity.py` reports new violations and fixed baseline entries. `semantic_sweep.py` groups known translation mistakes and can apply mechanical edits. Existing artifacts under `build/reports` include gate and behavior reports. | Repeatable checks catch omissions early and separate new debt from work already accounted for. | Reuse Gradle as the entry point. Adapt evidence and stale-output checks. Reserve ratchets for explicitly tracked debt with no effect on unsafe execution. Omit C++ structural-fidelity rules because RJC checks Java behavior and may intentionally restructure programs. |
| `gen_css_property_id.py` imports upstream Chromium's `CSSProperties`. The generated Blink `CSSPropertyID.java` records the generator, source, and notice. | Upstream decides ordering and metadata once, and the generator removes manual synchronization. | Adapt upstream-driven metadata and verifiable output. The first RJC output is documentation generated from the native safety registry. Extend toward recognized library mappings and ABI scaffolding only after the types and contracts are verified. |
| `CLAUDE.md` links `status.py`, `brief.py`, `jx.py`, `session.py`, `session_ask.py`, `gate.py` and `finish_unit.py`. `docs/next.md` and `history.md` supply scope and handoff. `brief.py` uses snapshots to retrieve relevant source, `jx.py` indexes implementations, and the session driver keeps dry-run overlays, decision cards and undo snapshots. | Compact reports reduce source rereads and separate routine repairs from changes requiring judgment. | Adapt focused queries and small report output. Defer automatic fixes and session orchestration until repeated work demonstrates the savings. Omit direct use of porting defaults, the C++ translator, and its shadow tree. |
| `tools/slice/closure.py` and `scripts/analysis/readiness.py` use reachability and dependencies to size or rank ports. `scripts/analysis/pattern_census.py` counts repeated converter patterns. | Planning concentrates effort on prerequisites and recurring problems. | Adapt dependency-aware queries after a real RJC dependency graph exists. Keep the existing compiler roadmap as the priority authority. |
| `tools/chrome-diff/run.py` compares browser output with a Gradle test battery. `tests/build.gradle` exposes batteries used by the C++ and Chrome oracles. `docs/token-plan.md` records source-reading and build-loop costs. | Independent expectations catch semantic differences. Workflow measurements help decide what to automate. | Use plain JVM and handwritten Rust as the relevant oracles. Measure output volume, repeated edits and verification time before claiming improved developer or token efficiency. Do not import the Chrome/layout machinery. |

## First RJC slice

`tools/native-ir.json` is the input for the native IR operation table in
[NATIVE-SAFETY.md](NATIVE-SAFETY.md). `NativeSemanticCoverageTest`
compares its generated rows with the actual sealed operation types. This
keeps the registry's scope independent of the generator. The check
establishes consistency, while the JUnit, Rust and native platform tests
provide behavioral evidence. Tooling and documentation can run with the
existing Python and Gradle setup without upstream checkouts.

```powershell
python tools/rjc_dev.py status
python tools/rjc_dev.py inspect ir.expression.IntBinary
python tools/rjc_dev.py --json coverage
python tools/rjc_dev.py generate
python tools/rjc_dev.py generate --check
.\gradlew.bat rjcVerifyLocal
```

The next increment should use typed blocks, exceptional edges, places, and
effects as the first new compiler features developed against the ledger.
Then evaluate a scoped javac or rustdoc inventory, a dependency query and
requirements-lock workflow. A full upstream index, arbitrary mapping
generator and automatic session driver remain pending.

## Existing projects to evaluate

Initial source entry points were located for the optional JVM codegen and
translation studies [rustc_codegen_jvm](https://github.com/IntegralPilot/rustc_codegen_jvm)
and [java2rust](https://github.com/henriksson-lab/java2rust), and for the
interop and generator studies [jni-rs](https://github.com/jni-rs/jni-rs),
[j4rs](https://docs.rs/crate/j4rs/latest),
[UniFFI](https://github.com/mozilla/uniffi-rs), and
[UniFFI Java JNI generator](https://docs.rs/crate/uniffi-bindgen-java-jni/latest).
Pin implementations and licenses before any reuse decision. The default
RJC JVM and FFM-native paths remain the references for these evaluations.
