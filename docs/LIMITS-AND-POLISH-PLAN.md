# RJC limits and polish plan

**Baseline** — [guarantees at 48c510cc](https://github.com/Mobilelize/RJC/tree/48c510cc108d356b08149e469ba3e9e15c80c3b8) · December 27, 2026

> A proposal that the owner brought on 2026-12-27, saved as it was. Section 6 is done by D-2026-12-27-11 as far as building goes; `every-system.yml` runs the result. The rest is open.

**Start with three small changes.** Verify the license survives JAR assembly, carry Rust field documentation into the IDE, and make native packaging use the configured Rust toolchain. Each change can ship independently and has a clear pass condition.

This is a proposed backlog. The [limits map](https://github.com/Mobilelize/RJC/blob/48c510cc108d356b08149e469ba3e9e15c80c3b8/docs/map/limits.md) contains 110 historical leads across 105 decisions. One lead may contain several restrictions, some already lifted. Confirm each item on the working branch before changing code.

## 1. Reconcile the list as fixes land

- [ ] Split compound entries into independently testable behaviors. Keep the original decision ID and add a stable short suffix for each behavior.
- [ ] Update definitions/map-notes.tsv or tools/map.py as appropriate. Regenerate docs/map/limits.md and check that a second generation produces no diff.
- [ ] Start with older claims about crates.io, charAt and substring. Compare them with D-2026-12-27-01, D-2026-12-21-22 and D-2026-12-22-02 respectively. Keep unsupported Unicode cases separate.
- [ ] Record the revision, backend, target, reproducer and test result. Keep historical decisions available when hiding closed items from the active list.

| Status | Evidence |
|---|---|
| Unverified | Historical claim awaiting reproduction |
| Open | Current reproducer demonstrates the gap |
| Partial | Tests identify supported and rejected cases |
| Blocked | A named prerequisite prevents implementation |
| Intentional | A documented guarantee requires the restriction |
| Superseded | A later decision replaces this entry |
| Resolved | A passing regression test covers the original case |

## 2. First three changes

| Order | Work | Acceptance test |
|---|---|---|
| 1, done (D-2026-12-27-12) | Include RJC’s own license in native JARs. D-2026-12-27-08 | Inspect individual and combined JARs. Compare the packaged text with the repository license and verify third-party notices survive merging. |
| 2, done (D-2026-12-28-01) | Extend RustDocs to fields and enum variants. D-2026-12-27-08 | Generate IDE sources before a native build. Check comments across attributes, blank lines and undocumented neighbors. Compile the generated Java and ensure comments attach to the right member. |
| 3, done (D-2026-12-28-02) | Share Rust toolchain selection with packageNativeJar. D-2026-12-26-03 | Build without Rust on PATH using RJC’s configured toolchain. Verify explicit overrides win and missing linker errors identify the target and remedy. |

## 3. Developer workflow

- [x] (D-2026-12-28-04) Add src/test/rjc alongside src/main/rjc. Extend RjcPluginTest so tests can call production natives and the release JAR excludes every test class and library.
- [ ] Generate rust-project.json from the same source roots, dependencies and target settings used by compilation. Verify a clean checkout resolves a multi-file Rust project.
- [ ] Use qualified class identities throughout generation and packaging. Compile two packages containing the same simple class name and call both from Java.
- [ ] Retry transient toolchain download failures with bounded backoff. Validate downloads before installation and discard partial files. Test an interrupted transfer and a corrupt archive.
- [ ] Cache unchanged rjc run builds. Include generated sources, transitive inputs, lockfiles, RJC and Rust versions, target, flags and relevant environment values. Verify a warm run skips compilation and changing any one input invalidates the affected build.
- [ ] Clean stale extracted libraries only inside RJC-owned directories. Test two JVMs sharing a cache, a locked Windows library and recovery after a crash.

## 4. Java compatibility

Run the same small program through ordinary Java and the native backend. Compare results, mutations, exception classes and observable evaluation order. Keep strict rejection for cases the compiler cannot preserve.

| Order | Scope | Cases that matter |
|---|---|---|
| 1 | String.concat and repeat | Empty input, zero and negative counts, supplementary characters, checked output size, Java API availability |
| 2 | String equality and contains | Start with statically known String arguments. Track arbitrary Object and CharSequence separately. |
| 3 | Record equals, hashCode and toString | Different record types, nested records, NaN, signed zero and array identity. Verify equal records produce equal hashes. |
| 4 | Native field initializers and owned String fields | Declaration order, constructor failures, replacement and release |
| 5 | Local StringBuilder | Append chains, snapshots after mutation and unsupported unpaired surrogates |
| 6 | Array rows, dimensions and direct primitive parameters | Aliasing, jagged rows, negative lengths, mutation visibility and exceptional exits |

### Remove one manual workaround first

D-2026-12-25-12 documents a borrow conflict in `fill(a[i], a[i].length)`. Evaluate the arguments in Java order and delay the exclusive borrow until the call when safe. Capture a row once only if the compiler proves both reads select the same row without observable effects.

Test `fill(a[i++], a[i++].length)` separately. It must evaluate both increments when the first access succeeds, and skip the second when the first throws. Retain a precise diagnostic if the borrow cannot be proven safe.

## 5. Performance experiments

| Decision | Proposed change | Verification |
|---|---|---|
| D-2026-12-24-03 | Reuse JNI copy buffers on Java 8–21 with bounded retention and independent leases for nested calls. | Measure allocations, retained bytes and latency for small, large and alternating arrays. Exercise reentry, exceptions and concurrent callers. Preserve copy-back and lending rules. |
| D-2026-12-24-01 | Propagate upper bounds through iterator chains. | For filter → map → count, remove checked addition only when the bound fits the counter. Preserve mapper effects and exceptions. Inspect generated code and benchmark against the current implementation. |
| D-2026-12-22-05 | Carry Java locations through IR and generated Rust. | Test an ordinary loop and an inlined library loop. Label ambiguous LLVM remarks as unattributed. |
| D-2026-12-25-19 | Include source positions in panic diagnostics. | Trigger failures in two different files and check location, message and absence of build-machine paths. |

For input bound N, map and filter retain N as an upper bound. Take(k) gives min(N, k), skip(k) gives max(N − k, 0), and zip takes the smaller bound. Keep checked arithmetic when a bound is unknown or widened beyond the counter range.

Record baseline and candidate on the same machine with identical flags, warmup and inputs. Report median and tail latency alongside memory use. Treat speedups as unverified until measured.

## 6. Release defaults

Use host-only builds during development. Default releases to Windows, Linux and macOS on x86-64 and ARM64. Allow explicit target subsets and host-specific tuning. Keep host-only CPU instructions out of portable baseline libraries.

- [ ] Build each requested target and run its native tests. Use hosted Macs for Apple toolchains.
- [ ] Assemble once and distribute the identical combined JAR to every selected runner. Verify the checksum before running it outside the checkout.
- [ ] Load the library from a clean cache, call a native method and repeat with a warm cache. Check the selected CPU variant against the JVM architecture.
- [ ] Fail a universal release if a required target is missing, cancelled or untested. Label intentionally restricted releases with their actual targets.

## 7. Larger design work

Track generic instance methods, try-with-resources, general recursion, arbitrary Java callbacks, shared mutable native objects, exposed Rust lifetimes, full UTF-16 fidelity and circular native JAR dependencies separately. For each, identify the Java behavior to preserve and the ownership, cleanup or ABI rule that needs to change before relaxing a restriction.

## Completion checklist for each fix

- [ ] Capture the original failure or identify the existing passing test.
- [ ] Add a nearby negative case that must remain rejected or throw.
- [ ] Run focused tests during development and rjcVerifyLocal before merging. Record platform coverage separately.
- [ ] Regenerate the limits map and link the test and decision.
- [ ] Document any remaining workaround and exactly when it applies.
