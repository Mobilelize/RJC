# Native JAR distribution experiment

## Build and run

The selected input is an ordinary Java class. A separate Gradle setting chooses
the source to lower. This slice supports all Java primitive value types in
static scalar methods and single-pass read-only `int[]` batches. Both can call verified
acyclic helpers in the selected class or in sources listed in
`rjcNativeHelpers`. Application code calls the
class normally. The generated facade keeps the public Java signatures and
dispatches to a generated FFM companion. The authored files remain available to
ordinary javac.

The primitive family includes arithmetic and conversions, comparisons,
bitwise and boolean operations, plus selected primitive-local assignments,
branches and loops. General scalar signatures use 64-bit carriers, including
raw bits for floating-point values. Fallible arithmetic adds a status to the
return layout. RJC uses the authored Java body for the exceptional path and
keeps the compact ABI for total two-`int` kernels. Scalar exports accept up
to 125 parameters because the checked FFM adapter also needs slots for the
callee address and aggregate return buffer.

`PrimitiveFamily.java` and `PrimitiveFamilyApp.java` demonstrate the ABI and
compare plain Java and packaged execution at boundary values and seeded inputs.
The class-wide source can be packaged with the following command.

```powershell
.\gradlew.bat :compiler:packageNativeJar `
  '-PrjcNativeSource=examples/native-jar/demo/nativejar/PrimitiveFamily.java' `
  '-PrjcJvmSources=examples/native-jar/demo/nativejar/PrimitiveFamilyApp.java' `
  '-PrjcNativeMain=demo.nativejar.PrimitiveFamilyApp'
java -Xverify:all -jar build/rjc/PrimitiveFamily.jar
```

The packager can also place a Java-authored `new int[length]` inside a native
region. `Arithmetic.calculate(int)` fills the array and borrows it to
`BatchMath.calculate`, while `Arithmetic.zeroed(int)` observes zero
initialization. The facade sends only the length across FFM. The initial
placement policy handles zero through 1,048,576 elements per request.
Negative lengths, larger requests and a rejected native reservation execute
the authored Java allocation. This placement guard is separate from
missing-target fallback. Successful placement consumes native memory.

For a fresh primitive array sized by the entry's int parameter, native
compilation also supports dynamic element reads and writes, compound
assignment, statement increments, and array length inside primitive
control flow. The array stays in its region. A checked bounds or
arithmetic fault releases the native array and runs the authored body
to reproduce the Java exception. The payload guard scales with the
primitive element width.

An internal helper can take one array alongside primitive arguments.
Checked indexing and length require a stable borrow from native-owned
storage. Fully initialized record arrays can supply indexed field reads.
The compiler follows array-forwarding calls and rejects a copied JVM
entry that can reach a stable-only helper. Such a Java caller can stay
managed when a different entry is opted into native compilation.

```powershell
.\gradlew.bat :compiler:packageNativeJar `
  '-PrjcNativeSource=examples/native-jar/demo/nativejar/Arithmetic.java' `
  '-PrjcNativeHelpers=examples/native-jar/demo/nativejar/BatchMath.java,examples/native-jar/demo/nativejar/Point.java,examples/native-jar/demo/nativejar/TaggedPoint.java' `
  '-PrjcJvmSources=examples/native-jar/demo/nativejar/App.java' `
  '-PrjcNativeMain=demo.nativejar.App'
java -Xverify:all -jar build/rjc/Arithmetic.jar
```

List multiple helper files with commas. Only the selected entry class gets a
facade. The JAR retains the authored helper classes for JVM calls and fallback.
Helpers participating in the native slice must come from plain classes without
fields, static initializers, or inheritance, or enrolled top-level records
with int or fresh enrolled record components and default members.

### Select a native method in mixed Java source

`MixedBoundary.apply` reads an `AtomicInteger` on the JVM, calls
`calculate(int, int)`, and writes the returned value on the JVM. The whole
file also compiles and runs with javac alone.

```powershell
.\gradlew.bat :compiler:packageNativeJar `
  '-PrjcNativeSource=examples/native-jar/demo/nativejar/MixedBoundary.java' `
  '-PrjcNativeMethods=calculate' `
  '-PrjcJvmSources=examples/native-jar/demo/nativejar/MixedBoundaryApp.java' `
  '-PrjcNativeMain=demo.nativejar.MixedBoundaryApp' `
  '-PrjcNativeFallback=jvm'
java -Xverify:all -jar build/rjc/MixedBoundary.jar
```

List unique, unoverloaded public kernel names separated by commas. Only
selected methods get FFM dispatch. Same-class dependencies that pass native
verification can be lowered as internal Rust functions. `rjcJvmSources`
supplies ordinary Java types for attribution and packaging. Cross-class
native helpers still require `rjcNativeHelpers`. Explicit selection allows
ordinary type imports in the primary source. Static imports and imports
using the generated binding name are currently rejected there. The primary
class still requires the existing shape without fields, nested classes,
initializers, or inheritance. Omitting `rjcNativeMethods` uses class-wide
public-entry selection.

See [Java–RJC interoperability](JAVA-NATIVE-INTEROP.md) for the boundary
contracts and the staged design.

### Native record layouts

`Arithmetic.pointValue` lowers a local record to a Rust struct.
`Arithmetic.recordBatch` lowers a fully filled `Point[]` to a contiguous
Rust vector. The compiler verifies that the records are constructed before
any read and used only through default accessors. Record array length is
capped by a four MiB payload, which is 524,288 elements for this two-int type.
`Arithmetic.nestedRecordBatch` additionally fills each slot with a fresh
`TaggedPoint` containing a fresh `Point`. Nested fields stay within the
region and use the same construction and projection as local records.

`-Drjc.native.memoryBudgetBytes=<bytes>` controls total in-flight payload
admission for compiler-placed arrays in the loaded runtime. The default
is 64 MiB. A denied request uses the authored Java body. The budget covers
requested payload bytes and is scoped to the defining runtime class loader.
Allocator overhead, other native allocations and process RSS are outside
this counter. `NativeMemoryBudget.snapshot()` reports current and peak
admission, admitted calls, and rejected calls.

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
fallback runs the original Java body. The array path also runs that body for
null input to preserve Java's exception site. For non-null inputs, the native
path makes a confined copy per call, so it requires additional native memory
proportional to array size. Calls on different threads use separate copies.

This checkpoint selects one entry class and an explicit list of native helper
sources. Package/module policies, floating point,
`Math.sqrt`, and a published Gradle plugin remain later work. The existing
explicit array/native-region experiment remains available.

Use `java -Drjc.native.profileStartup=true -jar build/rjc/Arithmetic.jar` to
report loader and binding phase durations to standard error. The extraction
and SHA-256 phases are measured together because verification runs as bytes
are streamed. Measure overall cold latency separately without the phase logs.
