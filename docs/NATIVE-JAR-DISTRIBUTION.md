# Native JAR distribution experiment

## Build and run

The selected input is an ordinary Java class. A separate Gradle setting chooses
the source to lower. This slice supports two-`int` methods with wrapping
arithmetic and verified acyclic calls between them. Application code calls the
class normally. The generated facade keeps the public Java signatures and
dispatches to a generated FFM companion. The authored files remain available to
ordinary javac.

```powershell
.\gradlew.bat :compiler:packageNativeJar `
  '-PrjcNativeSource=examples/native-jar/demo/nativejar/Arithmetic.java' `
  '-PrjcJvmSources=examples/native-jar/demo/nativejar/App.java' `
  '-PrjcNativeMain=demo.nativejar.App'
java -Xverify:all -jar build/rjc/Arithmetic.jar
```

The build selects the JVM host's OS and architecture by default. Override with
`-PrjcNativeTargets=<comma-separated-triples>`. Generated Rust, Java bindings,
linker diagnostics, native libraries, and the final JAR live under `build/rjc/`.
The compiler uses rustup's pinned 1.91.0 installation unless `rjcRustc` supplies
the matching executable explicitly. `-PrjcInstallRust=true` enables rustup
provisioning of the compiler and requested standard libraries. Normal builds
locate installed tools. The platform linker and SDK are still required. For
a custom linker, set `RJC_LINKER_<UPPERCASE_TRIPLE_WITH_UNDERSCORES>`.
Provisioning and Gradle offline mode are mutually exclusive.

The JAR needs JDK 22 or newer. It embeds the generated bindings and runtime
helpers, so end users do not need Rust, Gradle, or RJC. For an executable JAR
the manifest opts the unnamed module into restricted native access. When
loading it as a classpath dependency, the launcher's native-access configuration
is the application's responsibility. Minecraft loaders and transformations are
outside this experiment.

## Platform matrix

All six triples appear in pinned rustc's `--print target-list`. This establishes
target recognition. Linux entries select the GNU/glibc ABI. A musl ABI would
need a distinct target selection and compatibility test.
[CI workflow](../.github/workflows/native-jar.yml)

| OS and architecture | Rust target | Library | RJC verification |
|---|---|---|---|
| Windows x86-64 | `x86_64-pc-windows-msvc` | `.dll` | Built and executed on Windows with JDK 22 and 25 |
| Windows ARM64 | `aarch64-pc-windows-msvc` | `.dll` | Configured. Missing Rust std verified locally; ARM64 execution pending |
| Linux x86-64 | `x86_64-unknown-linux-gnu` | `.so` | Configured. Native CI pending |
| Linux ARM64 | `aarch64-unknown-linux-gnu` | `.so` | Configured. Native CI pending |
| macOS Intel | `x86_64-apple-darwin` | `.dylib` | Configured. Native CI pending |
| macOS Apple Silicon | `aarch64-apple-darwin` | `.dylib` | Configured. Native CI pending |

Each CI job builds and runs its target JAR. The combine job verifies matching
Java entries, source fingerprint, policy and target digests before merging.
The assembler rejects input that declares a native library missing from the
archive before replacing the output JAR.
Run the same assembler independently using
`:compiler:assembleNativeJar -PrjcNativeJars=<comma-separated-target-jars>`.
It writes `build/rjc/combined.jar`. Tests cover different target entries with
archive fixtures, and a real Windows payload was assembled and executed.
The six-target combined binary remains to be verified by CI.
[Rust platform documentation](https://doc.rust-lang.org/rustc/platform-support.html) ·
[GitHub runner labels](https://docs.github.com/en/actions/reference/runners/github-hosted-runners)

## Loading, fallback and scope

The loader selects a target from the JVM's OS and architecture and opens the
JAR from the generated class's local code source. In that JAR it verifies
the library against its SHA-256 manifest entry before loading a copy in a
fresh temporary directory. Digests check integrity within a trusted JAR.
A generated static binding caches the FFM lookup and downcall handles.
On normal JVM shutdown, a hook closes the shared FFM arena to unload the
library before deleting the temporary file and directory. Abrupt process
termination can leave the extraction behind. Custom and nested archive loaders
are outside this slice.
[JDK symbol lookup and lifetime](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/foreign/SymbolLookup.html)

Fallback defaults to `none`. `-PrjcNativeFallback=jvm` permits the original
Java method when the host has no packaged target. A corrupted or unloadable
library, invalid manifest, or missing symbol is an error. The demonstrated
fallback is restricted to scalar methods with the same verified wrapping
semantics on the JVM and native paths.

Version one selects one scalar class by source path. Package/module policies,
multiple native classes, an array-bearing transparent facade, floating point,
`Math.sqrt`, and a published Gradle plugin remain later work. The existing
explicit array/native-region experiment remains available.
