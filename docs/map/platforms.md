# Platforms and Java versions

Written by hand. Where RJC has run, and what is configured but never run. Marks: see [INDEX](INDEX.md#marks). Codes: `F..`.

## Operating systems and processors

- [x] F01 Windows x86-64 (`x86_64-pc-windows-msvc`): built and run, JDK 8, 11, 17, 21, 22, 25; baseline and x86-64-v3 libraries.
- [ ] F02 m Windows ARM64 (`aarch64-pc-windows-msvc`): configured; Rust std for it missing locally; never run.
- [ ] F03 m Linux x86-64 (`x86_64-unknown-linux-gnu`): `full-tests.yml`, see below.
- [ ] F04 m Linux ARM64 (`aarch64-unknown-linux-gnu`): `full-tests.yml`, see below.
- [ ] F05 m macOS Intel (`x86_64-apple-darwin`): configured; CI never run.
- [ ] F06 m macOS Apple Silicon (`aarch64-apple-darwin`): `full-tests.yml`, see below.
- [~] F03, F04, F06: `.github/workflows/full-tests.yml` runs the whole gate on Linux x86-64, Linux ARM64 and macOS Apple Silicon at each push to `guarantees`. First run: 10 of 911 tests failed on Linux ARM64, 7 on x86-64, macOS got no machine. Second run: 1 failed on each of the three. Third run: Linux green on both, macOS got no machine (D-2026-12-26-11). The cases of std::fs, std::path and std::process now run on Unix too: read what the next run shows.
- [ ] F07 m The six-target combined JAR (`:compiler:assembleNativeJar`): tested with fixtures and a real Windows payload; never with six real libraries.
- [?] F08 Linux musl: would need its own target and tests; not planned yet.

## Behavior that differs by system (not run off Windows)

- [ ] F10 m Files, paths, environment on Unix (`std::fs`, `std::path`, `std::env`): the Unix rules are written (PathParts, Disk), never run.
- [ ] F11 m Sockets on Unix (`std::net`).
- [ ] F12 m Starting programs on Unix (`std::process`): argument quoting differs; Unix rules written, never run.
- [ ] F13 s Symbolic links: Windows wants a privilege (error 1314), so the cases are not run here.
- [ ] F14 s Clocks: `generate_cases.Table(system="Windows")` skips Windows-only cases elsewhere; the vectors of those were made on Windows.
- [ ] F15 s Java 11 and older cut file times to microseconds on Windows; check on Unix.

## Java versions

- [x] F20 Java 8, 11, 17 run the generated library tests (`rustCasesOnJava8/11/17`) and every native example (JNI).
- [x] F21 Java 21 runs native examples through JNI; Java 22+ through FFM; one JAR serves both.
- [ ] F22 s Java 25+ native examples in the gate (only 22 in the gate today; 25 run by hand earlier).
- [?] F23 GraalVM and JVMCI (roadmap phase 8): no measurement yet.

## How to start

- + F03..F06 need only a push of the workflow and reading its results; the jobs build and run their target JAR. Ask the user before pushing (commits are theirs).
- + F10..F12 could run in WSL if the user installs it (not on this machine today).
