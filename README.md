# RJC — Rust Java Compiler

RJC explores Rust-inspired ownership, memory, concurrency, and optimization in a
Java-compatible compiler. Compatibility mode and strict RJC rules are separate
goals; the current prototype implements only a small strict integer-buffer subset.

## Stage 1 prototype

Requirements: Gradle Wrapper, Python 3.12+, and JDK 22+ (`javac` and `java`). The
wrapper pins Gradle 9.9.3; the project defaults to JDK 22 to match its IntelliJ
project SDK and the installed FFM baseline. Override `rjcJavaVersion` to select
another installed Java toolchain. The current compiler
prototype lowers sample source to Java and uses javac to emit a JVM class file.
Build scripts use Gradle's Groovy DSL (`*.gradle`).

```powershell
gradlew.bat check
gradlew.bat :compiler:compileSample
gradlew.bat :examples:compileBufferExample
gradlew.bat :benchmarks:jmh
gradlew.bat :benchmarks:cargoBench
```

This prototype is not a Java frontend and does not establish general Java
compatibility or Rust-equivalent safety. Read [the roadmap](docs/ROADMAP.md),
[architecture decisions](docs/ARCHITECTURE.md), and
[source research ledger](docs/RESEARCH-LEDGER.md) for scope and progress. The full
upstream Rust and OpenJDK source snapshots are locally available under
`research/upstream/`; Git ignores this cache. See `research/upstream/README.md` for
revision and archive checksums.
