# Roadmap: where each phase stands

Written by hand from [ROADMAP](../ROADMAP.md), [RJC-IMPLEMENTATION-PLAN](../RJC-IMPLEMENTATION-PLAN.md),
[NATIVE-STRICT-REQUIREMENTS](../NATIVE-STRICT-REQUIREMENTS.md) and [IMPLEMENTATION-STATUS](../IMPLEMENTATION-STATUS.md).
Marks: see [INDEX](INDEX.md#marks). Codes: `M..` milestones, `Q..` requirement steps. Links to the other area files in brackets.

## Milestones (RJC-IMPLEMENTATION-PLAN)

- [x] M0 Reproducible baseline.
- [x] M1 First end-to-end strict Java compiler (vertical slice gate; not a general Java frontend).
- [~] M2 Policy and ownership contracts: `@RjcStrict`, safety and memory axes done; effective policy per declaration open [compiler C21, C23].
- [~] M3 Control flow and complete coverage: native code covers a broad subset [compiler C01..C16]; the JVM audit is incomplete.
- [~] M4 Interprocedural effects and trust boundaries: guarantees for native code done; summaries of helper calls open [compiler C22, C24].
- [ ] M5 Rust-inspired lifetime and place analysis for general code [compiler C20]. Native code leans on rustc's borrow checker today.
- [~] M6 Cleanup lowering and executable IR: native IR runs; general typed lowering open [compiler C20].
- [~] M7 Allocation and deterministic mode: allocation guarantee, memory budget runs; general placement open.
- [ ] M8 Optimizer and memory lowering: one JVM scalar replacement; the rest research [speed S10..S17].
- [~] M9 Runtime library and concurrency: the Rust std port (this map's port files); threads in native code open [compiler C16].
- [~] M10 Gradle integration and distribution: native JAR, combined JAR assembler; published plugin open [compiler C31, platforms F07].
- [~] M11 Version compatibility and release engineering: Java 8..25 on Windows; other systems never run [platforms].
- [ ] M12 Benchmark laboratory and real workloads [speed S15].
- [ ] M13 Application pilots (Minecraft integration stays outside core) and later compiler research.

## Requirement steps (NATIVE-STRICT-REQUIREMENTS section 8)

- [x] Q1 General semantic IR and canonical operation families (registry, `@IrOperation`, generated docs).
- [x] Q2 Native and strict by default, explicit `@Jvm`, no fallback; tests for unsupported calls and missing libraries.
- [~] Q3 Generated primitive bridges both ways: Java to native done; native to Java callbacks are refused on purpose today (`NO_CALLBACKS`).
- [~] Q4 Objects, ownership and effects with managed and native handles, shared memory: native objects, shared arrays, counted handles done; general inference open.
- [~] Q5 Standard library mappings: the Rust std port; recursive dependency analysis and a bytecode frontend open.
- [ ] Q6 IDE: compiler semantic queries, diagnostics while typing [compiler C30].
- [ ] Q7 Real applications, transformed classes, every OS in one JAR [platforms, speed S15].

## Product levels (ROADMAP "End-state direction")

- [~] Level 0 Ordinary Java compatibility and audit: works; audit informational.
- [~] Level 1 Compile-time safety from compiler IR: native code (rustc checks the generated Rust); the JVM subset is one `main`-method slice.
- [~] Level 2 Automatic memory transformations with a report: one opt-in JVM case.
- [ ] Level 3 Specialization, layout, loop and vector optimization.

## Research left open (RUST-CAPABILITIES)

- [?] Trait selection, coherence, associated types; monomorphization; const evaluation; macros (audits pending).
- [?] Async, futures, executors vs virtual threads; SIMD and `std::arch` vs the Vector API; Graal/JVMCI.
- [?] Full rustc compiletest and OpenJDK jtreg suites (selected tests only so far).

## Distance (estimate, not measured, 2026-12-18)

- Rust library port: the reachable part is mostly done; 5-10 rounds clear most of the rest ([INDEX](INDEX.md) order).
- All platforms: a few rounds once CI runs (F03..F06).
- The full roadmap (any Java at Rust speed, proven): many months.
