# Instructions for Codex and contributors

Read all documents in `docs/` before implementation. [The execution plan](docs/EXECUTION-PLAN.md) holds the current order of work and progress. Use the eight-phase [roadmap](docs/ROADMAP.md) and deliver coherent, tested feature families. Continue eligible work across phases within the session.

## Engineering rules

1. Investigate actual upstream implementations before adding a duplicate. Use javac for Java attribution and semantics it already checks. Submit verified generated Rust to the normal rustc pipeline for native borrow checking, destruction, traits, optimization and code generation.
2. Design composable types, operations, places and effects. Implement related operations as a family and use the same rules at every compatible entry point.
3. Keep one canonical definition per capability. Generate repeatable declarations, registrations, test scaffolding and documentation from those definitions. Check generated output and record the reason for deliberate changes to protected scope.
4. Preserve ordinary Java syntax. Inside the configured RJC scope, code is native and strict by default and `@Jvm` marks explicit JVM execution; outside it, compatibility behavior is unchanged. Native-designated code compiles to native or fails the build: no JVM fallback, per-call backend choice or retry after native failure. Reject any unverified transformation. [Requirements](docs/NATIVE-STRICT-REQUIREMENTS.md) User annotations provide intent and evidence references, never a substitute for proof.
5. Classify every capability within the declared scope. Run correctness checks continuously, compare behavior with javac and rustc, and benchmark completed performance-sensitive paths before making performance claims.
6. Advance through the highest-value eligible families without intermediate approval stops. Record exact blockers and continue independent work.

## Safety and evidence

1. Begin with source research, not invented APIs. Pin revisions of rustc, OpenJDK and relevant dependencies; record paths, symbols, line ranges, licenses and tests. Trace callers and invariants. Do not treat documentation alone as implementation evidence.
2. Study the full Rust ecosystem, including apparently unrelated mechanisms. Record every mechanism as reusable, adaptable, new implementation, incompatible under demonstrated constraints, or pending. Never silently omit difficult features.
3. Preserve ordinary Java semantics in compatibility mode. Strict native execution is the default only inside the configured RJC scope (owner decision 2026-12-07); `@Jvm` authorizes a boundary, not unsafe access or arbitrary effects. Never silently convert an arbitrary Java object into manually freed storage.
4. Reject unproven ownership/lifetime rules in strict code; use explicit managed boundaries. Do not label unknown external calls allocation-free.
5. No unchecked memory access, unsafe aliasing or optimization that changes observable semantics without an explicit language contract. Test exceptional exits, concurrency and dynamic loading.
6. Benchmark before claiming improvements. Compare equivalent algorithms and layouts; record negative results. Do not fabricate benchmark numbers or source findings.
7. Keep Minecraft integration outside compiler/runtime core. Preserve normal JVM interoperability and account for transformed classes, reflection and dynamic dispatch.
8. Check licenses before reuse; keep provenance and notices. Do not copy proprietary Minecraft source into this repository.
9. Update the research ledger, decision log and milestone status after each change. Clearly separate verified findings, hypotheses and proposed designs.

## Development infrastructure

Use Javelin at `C:/Users/Lize/Documents/Coding/Javelin` as a **read-only reference**. The owner authorizes copying and adapting original, non-upstream Javelin tooling into RJC. Check the provenance of the selected files and their dependencies, preserve notices, and handle upstream or third-party material under its own terms. Keep all copies and adaptations in RJC. Inspect the complete workflow across Javelin's source modules, pinned upstream checkouts, snapshots, ledgers, generators, Gradle tasks, project instructions, verification reports, and tests. Record which mechanisms are reusable, adaptable, simplified, omitted, or pending, with implementation evidence and license provenance. [Javelin audit and RJC decisions](docs/DEVELOPMENT-INFRASTRUCTURE.md)

1. Automate repeatable research, generation, and verification with deterministic tools that run without AI. Prefer compiler or upstream metadata and scoped, pinned snapshots. Report incomplete extraction and stale references. Use focused queries before rereading entire checkouts.
2. Keep one canonical definition per capability, including its stable ID, tracked scope, dependencies, backend, semantic and safety requirements, implementation and test evidence, and limitations. Report classification coverage separately from verified implementation. Treat claimed evidence and test results as separate facts.
3. Generate repetitive declarations, mappings, ABI metadata, documentation, and test scaffolding where one definition can drive them. Keep semantic contracts and transformations explicit. Check generated output in Gradle and CI. Record the reason for deliberate changes to scope, safety, or verification. Keep safety violations fail-closed.
4. Compare observable Java behavior against plain Java and Rust-specific behavior against actual Rust. Keep verification fast by default, with deeper checks for generated code, differential tests, benchmarks, and platform execution. Record reproducible seeds and retain negative results.
5. Before designing major compiler or interop mechanisms, investigate pinned implementations of rustc, OpenJDK, LLVM/GraalVM, and relevant precedents such as rustc_codegen_jvm, java2rust, jni-rs, j4rs and UniFFI. Evaluate an optional JVM backend independently of the existing native backend. Pin sources and check licenses before reuse.
6. Develop automation alongside the compiler families that consume it. Prefer read-only status and inspection, dry runs, and reviewable mechanical changes. Leave semantic decisions explicit. Track maintenance and development costs before expanding the toolchain.

Record what a Java declaration provides of Rust with `@Rust` on that declaration, never in a central file; `python tools/rjc_dev.py ports` lists coverage and `ports --missing <type>` what remains. `python tools/rjc_dev.py inventory` writes one row per Rust function (blocker, port group, allocation and panic leads in the pinned source) to `build/rust-inventory/inventory.tsv`; pick the next family from its groups. Port Rust library items by adding a rule to `tools/generate_families.py` or `tools/generate_vec.py`, never by writing the Java by hand; `python tools/generate_families.py --rustc <rustc>` regenerates the classes, the compiler table and the rustc-computed test values. Start tracked native IR work with `python tools/rjc_dev.py status` and `inspect <id>`. For control flow and place research, use the `exception-edges` and `places` topics with `inspect <topic> --source`. Update the canonical registry and run `generate` when its documentation changes. `rjcVerifyLocal` checks generated output and the sealed-operation coverage test. [Tool commands and verification](docs/DEVELOPMENT-INFRASTRUCTURE.md)

## Original assignment
Audit rustc ownership/MIR/drop elaboration and OpenJDK class-file generation, memory and JIT behavior. Produce a pinned evidence ledger and an architecture decision for the initial frontend and runtime backend. Then implement the smallest JVM-targeting vertical slice from the roadmap, with positive and negative tests. Do not claim full Java compatibility or Rust-equivalent safety from the prototype.
