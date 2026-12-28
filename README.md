# RJC — Rust Java Compiler

RJC is a compiler, semantic system, optimizer, and runtime platform that aims to
provide the capabilities of Rust through Java syntax while interoperating with
ordinary Java. The goal is to let developers keep performance-critical components
in Java while opting into stronger guarantees for errors, ownership, memory,
concurrency, and execution. JVM bytecode is the primary deployment target.
Additional backends are part of the research plan.

Ordinary Java compilation is the default. The current strict and optimization
experiments cover small, documented subsets. See the [capability registry](docs/RUST-CAPABILITIES.md)
for the Rust mechanisms under investigation and their implementation status.

## Build and verify

Requirements: the Gradle Wrapper, Python 3.12+ for the retained prototype, and a
JDK 22+ for the Foreign Function and Memory runtime. The wrapper pins Gradle 9.9.3.
The checked-in Gradle toolchain defaults to Java 22; the current verified host is
Temurin 25.0.3.

```powershell
.\gradlew.bat check
.\gradlew.bat rjcVerifyLocal
```

`rjcVerifyLocal` runs the project checks and existing JVM examples, plus the
ordinary-Java strict subset example. It writes `build/rjc-verification.json`.
The Rust comparisons accept any stable rustc from the minimum recorded in
`definitions/toolchain.json`, which also records the last verified release.

## Run Java and Rust files together

Needs a JDK 22 or newer. Without a Rust on the computer, `rjc install-rust` fetches one for RJC alone. `App.java` calls the public functions of `physics.rs` as `Physics.name(...)`:

```powershell
.\gradlew.bat :compiler:installRjc
build\rjc-cli\bin\rjc run App.java physics.rs
```

## Native code in a Gradle project

Put native code into `src/main/rjc`: Java classes, records and `.rs` files. Ordinary code of `src/main/java` calls the public methods as if they were its own.
Tests in `src/test/java` do too; native code for tests only goes into `src/test/rjc`.

```groovy
plugins {
    id 'application'
    id 'dev.rjc'
}
```

`run`, `test` and `jar` then work as always; the project's JAR holds the native library and needs nothing else. The sample is
[examples/gradle-app](examples/gradle-app): `gradlew -p examples/gradle-app run`. The plugin is not in the Gradle Plugin Portal yet; the sample takes it from this
repository, and `gradlew :gradle-plugin:publishToFolder` puts it into the Maven repository `build/repository`. [All settings](docs/NATIVE-JAR-DISTRIBUTION.md#gradle-plugin)

In an IDE, native classes and the public functions of Rust files complete like other Java, with their documentation; IntelliJ has them once the project is loaded, also before the first build.

Without Gradle: `rjc build --out native.jar src/main/rjc`.

## Compile ordinary Java

Compatibility mode is the default and sends standard Java source to javac. The
CLI accepts one or more source files, an optional classpath and an optional target:

```powershell
java -cp "compiler\build\classes\java\main;runtime\build\classes\java\main" `
  dev.rjc.compiler.Rjc compile src\Main.java src\Helper.java `
  --policy compatibility --classpath "lib\dependency.jar" --target 22 --out build\classes
java -cp "build\classes;lib\dependency.jar" Main
```

For a strict-subset compile, opt in explicitly and put RJC's runtime on the
classpath. The current subset is one top-level class with one `static void main(String[])`,
local integer buffers/views, primitive operations, explicit moves, supported
try-with-resources, and `RjcConsole.printInt(int)`. It rejects other class members
and unknown calls before publishing class files.

```powershell
.\gradlew.bat :compiler:strictCompileExample
```

The example compiles ordinary `.java` source, emits standard JVM class files,
executes on the JVM and prints `42`. Use `:compiler:rjc` with `rjcCommand`,
`rjcSource`, `rjcPolicy`, `rjcClasspath`, `rjcTarget` and `rjcOutput` Gradle
properties to invoke the CLI. Strict output requires an empty destination and is
staged before publication. The compatibility path retains javac annotation
processing behavior; strict mode disables processors.

`--policy auto` opts a class or main method annotated with
`dev.rjc.runtime.RjcStrict` into strict checking. The source-retained annotation
also inherits recursively from `package-info.java` files in the source package and
its parent packages. An explicit compatibility policy that would weaken that
strict marker is rejected.

## Existing experiments

The Python straight-line `.rjc` compiler remains a regression fixture:

```powershell
.\gradlew.bat :compiler:compileSample
python compiler\rjc.py examples\stage1_move.rjc --class-name Stage1Move -d out
java -cp out Stage1Move
```

The read-only Java ownership auditor and ownership IR experiments remain separate
from the strict compilation gate. Their limitations and pinned upstream evidence
are recorded in [the research ledger](docs/RESEARCH-LEDGER.md),
[architecture decisions](docs/ARCHITECTURE.md),
[Stage 2 coverage](docs/STAGE2-COVERAGE.md), and
[implementation status](docs/IMPLEMENTATION-STATUS.md).

## License

MIT or Apache 2.0, at your option: [LICENSE-MIT](LICENSE-MIT), [LICENSE-APACHE](LICENSE-APACHE). Work of others: [THIRD-PARTY.md](THIRD-PARTY.md).
