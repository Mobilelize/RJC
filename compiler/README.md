# compiler

The Java CLI is `dev.rjc.compiler.Rjc`. It uses attributed javac trees for its
strict-subset gate and javac to emit standard JVM class files. Compatibility mode
is the default and accepts ordinary Java through javac. Strict mode is explicitly
opt-in and currently accepts only one top-level class with one
`static void main(String[])`, local `RjcOwnedBuffer`/view values, primitive
operations, explicit moves, supported try-with-resources and `RjcConsole.printInt`.
Fields, helper methods, nested types, non-policy annotations, unverified calls
and other unsupported constructs fail closed. `@RjcStrict` has source retention;
`--policy auto` recognizes class/method markers and recursively inherited
`package-info.java` markers. Explicit compatibility cannot weaken an inherited
strict marker. This is not general Java ownership analysis.

The strict compiler places the compiler's loaded RJC runtime ahead of a user
classpath, attributes methods against those symbols, checks trusted close metadata,
and stages emitted class files in an empty destination. Runtime class replacement
or bytecode transformation after compilation remains an open-world boundary.
Strict compilation disables annotation processors; compatibility mode keeps javac's
processor behavior. A successful compile does not certify allocation freedom or
JVM-wide absence of garbage collection.

The policy dimensions are independently selectable at the CLI:

```powershell
java -cp "compiler\build\classes\java\main;runtime\build\classes\java\main" `
  dev.rjc.compiler.Rjc compile Main.java --safety compatibility `
  --memory deterministic --optimization off --out build\rjc-out
```

`--policy` remains an alias for `--safety`. `--memory deterministic` currently
rejects every allocation/effect found by the conservative source inventory and
also requires the small verified source subset. It is not a whole-Java allocation
proof; code outside that subset is rejected. The default `--optimization off`
keeps javac's output. Hierarchical policy configuration and `rjc.toml` remain
future work. Policy discovery attributes input files together and names the source
of a strict-marker conflict.

## Result-use checking

`--result-use require` enables attributed result-use checking for `check` and
`compile`. Mark a value-returning method or an outcome type with
`dev.rjc.runtime.RjcMustUse`. The checker rejects direct discards through
statement calls or constructions, for-loop updates, switch statement rules, and
void-adapted lambdas and references. Class-retained markers also work on
declarations from compiled dependencies.
The invocation disables annotation processing. The default `off` retains the
normal javac path.

~~~powershell
.\gradlew.bat :compiler:rjc '-PrjcCommand=compile' '-PrjcSource=examples/results/Division.java' '-PrjcResultUse=require' '-PrjcOutput=build/result-example' '-PrjcTarget=21'
java -Xverify:all -cp "build/result-example;runtime/build/classes/java/main" Division
~~~

The example uses the standard `Result<T, E>` API and Java's exhaustive sealed-type
switch to handle success and division by zero. The checker treats assigning, passing, or returning a result
as using it. Type checks use the nominal result type inferred by javac for calls
and constructions, or the declared return type for method references. Contracts
on supertype declarations and overridden methods, generic method-reference return
substitutions, tracking after assignment or forwarding, automatic propagation,
and specialized storage remain open. Java exception behavior is unchanged.

## Consuming an owned argument

In the strict subset, the trusted runtime call
`RjcOwnedBuffer.readIntAndClose(owner, offset)` takes a live, unborrowed owner.
The compiler learns consumption from the resolved method contract. The call can
appear as a statement or a primitive local initializer. A use of the original
binding or a tracked alias after the call is rejected.

```java
try (var frame = new RjcOwnedBuffer(4)) {
    frame.writeInt(0, 42);
    int value = RjcOwnedBuffer.readIntAndClose(frame, 0);
    RjcConsole.printInt(value);
}
```

The resource scope covers failure before the call takes ownership. Once the method
accepts a valid resource, a bounds failure still closes it. The current contract
is confined to the owner thread. General inference for user-defined consuming
methods, ownership returned from other methods, and cross-thread transfer are open.

## Local array scalar replacement

`--optimization scalar-replace-int-arrays` opts into a javac-to-JVM-bytecode pass.
The contract allows the pass to remove a proven private allocation and its possible
`OutOfMemoryError`, allocation events, and debugger-visible array local. The option
also disables annotation processing to limit its inputs to javac-produced classes.
Use it with `compile` and a new output directory. The option reports transformed
allocations by class, method and line. Unsupported methods retain their javac code.

```powershell
.\gradlew.bat :compiler:rjc '-PrjcCommand=compile' '-PrjcSource=examples/optimization/Calculator.java' '-PrjcOptimization=scalar-replace-int-arrays' '-PrjcOutput=build/scalar-example'
javap -c -classpath build/scalar-example Calculator
```

The pass supports one fresh `int[]` at method entry, length 1–16, a straight-line
static method with only `int` parameters and an `int` return, and provably in-range
literal indices. Its proof accounts for every reference use and preserves integer
operations and their order. Calls, aliases, escapes, control flow, exception
handlers and other unsupported operations make the method ineligible. The pass
does not provide strict memory or ownership certification. [Allocation probe](../docs/BENCHMARK-RESULTS.md#local-int-array-scalar-replacement-2026-12-05)

## Local integer result scalar replacement

`--optimization scalar-replace-int-results` recognizes a fresh `Result.ok` of an
`int` argument whose only observable use is an integer payload read. It supports
a direct cast/access and a javac type-pattern branch that is provably always a
success. Eligible methods are static `(int) -> int` methods with an integer-only
continuation and no handlers. Other method shapes retain javac output. The pass
preserves exception behavior and source lines for retained integer operations.

This opt-in disables annotation processing and permits removal of allocation
failure, allocation events and debugger-visible temporaries for the erased
objects. It checks that the compile-time `Result` and `Result.Ok` classes match
the compiler runtime, and assumes the same implementation, without replacement
or instrumentation, at execution.

```powershell
.\gradlew.bat :compiler:rjc '-PrjcCommand=compile' '-PrjcSource=examples/results/LocalResult.java' '-PrjcOptimization=scalar-replace-int-results' '-PrjcOutput=build/scalar-result' '-PrjcTarget=21'
javap -c -classpath build/scalar-result LocalResult
```

For an integer outcome that escapes through the JVM API, use `IntResult<E>` when
you control the signature. Its success payload is a primitive. `boxed()` adapts
it to an existing `Result<Integer, E>` boundary. [Allocation measurements](../docs/BENCHMARK-RESULTS.md)

## Experimental Java-to-Rust backend

`:compiler:emitRustKernel` uses javac attribution to verify a small Java
kernel subset and emits Rust source for the pinned compiler. The separate
Windows benchmark script builds native code, verifies the generated scalar
DLL export from Java, and compares the sum kernels. The native path is an
explicit experiment alongside the existing JVM compiler.
[Supported forms and reproduction](../docs/NATIVE-BACKEND-EXPERIMENT.md)

`:compiler:packageNativeJar` generates transparent FFM bindings for a selected
plain Java class with supported scalar and read-only integer batch methods.
Use `rjcNativeHelpers` to enroll additional Java sources in the native graph.
Eligible length-taking methods can also place a local Java-authored
`int[]` in Rust-owned storage inside the region.
Enrolled int-only records with default members can be used as local structs
or in a fully initialized native record array.
Outputs are under `build/rjc/`.
See the [native compiler contributor guide](../docs/NATIVE-COMPILER-GUIDE.md)
and [native semantic guarantee registry](../docs/NATIVE-SAFETY.md) for the
current IR, ownership boundaries, and verification tests.
`:compiler:assembleNativeJar` merges compatible target JARs built on separate
hosts. [Configuration and platform matrix](../docs/NATIVE-JAR-DISTRIBUTION.md)

From the repository root, run the strict example with:

```powershell
.\gradlew.bat :compiler:strictCompileExample
```

The CLI form is:

```powershell
java -cp "compiler\build\classes\java\main;runtime\build\classes\java\main" `
  dev.rjc.compiler.Rjc compile examples\strict\OwnedBufferMain.java `
  --policy strict --out build\rjc-out
java -cp "build\rjc-out;runtime\build\classes\java\main" OwnedBufferMain
```

The Python straight-line prototype remains available as a regression fixture. It
accepts only the custom subset in `examples/*.rjc`, lowers to Java source, and
calls host `javac`. JDK 22+ is needed for the finalized Foreign Function and
Memory API; JDK 25 is the inspected host.

From the repository root:

```powershell
python compiler\rjc.py examples\stage1_buffer.rjc --class-name Stage1Buffer -d out
java -cp out Stage1Buffer
```

The Gradle tasks `:compiler:compileSample` and `:compiler:stage1PrototypeTest`
provide the project build entry points. The compiler parser remains Python during
this transition; the Gradle modules and Java toolchain now govern runtime and
benchmark code while the compiler moves toward a Java implementation.
The prototype invokes `javac` from `PATH`; its selected JDK controls the emitted
class-file version independently of Gradle's Java toolchain.

This is not a Java parser or compatibility compiler. The source checker supports
straight-line owned buffers, explicit moves, read-only/mutable borrows, nested reborrows, integer
reads/writes, printing, and explicit release. See `docs/ROADMAP.md` for limits.
Source diagnostics identify the statement line, including the declaration of an
owner or view left unreleased. Source input must be UTF-8.
Its generated `finally` closes owner slots in reverse creation order and
preserves unchecked body failures when cleanup also fails. General drop semantics
remain under investigation.

An explicitly moved or released Stage 1 buffer can be initialized again with
`buffer = allocate(4);`. Overwriting a live owner is rejected. Each allocation
gets a separate cleanup slot, and a move clears the old slot. Run the example with:

```powershell
python compiler/rjc.py examples/stage2_reinitialize.rjc --class-name Reinitialize -d out
java -cp out Reinitialize
```

This syntax belongs to the prototype, not standard Java.
The subset also supports moving into a moved or released binding with
`destination = move(source);`; overwriting a live buffer remains an error. See
`examples/stage2_move_into.rjc` for an executable example.

Stage 2 also has a read-only Java ownership graph checker. Run the deliberately
invalid example with:

```powershell
.\gradlew.bat :compiler:ownershipJava '-PrjcOwnershipSource=examples/stage2/OwnershipDemo.java' '-PrjcOwnershipMethod=check'
```

It always reports incomplete coverage and exits nonzero; it cannot certify Java
code yet. Supported source constructs, classpath configuration and deferred
mechanisms are listed in `docs/STAGE2-COVERAGE.md`.
Use `:compiler:ownershipJavaUnit` with `-PrjcOwnershipSource=<file>` to audit
each explicit method and constructor body, including overloads. That audit also
fails closed because class initialization and other unit-level behavior are not
verified. Selected fields, initializer blocks, unavailable bodies, lambdas and
method references are reported with their source lines.
The Stage 1 compiler can also emit its parsed ownership operations with
`--ownership-ir <file>`. The `:compiler:ownershipIr` task reads that file into
the ownership IR; it reports incomplete cleanup and allocation evidence and does
not gate Stage 1 compilation.
Prototype owner and view names map to generated Java locals, preventing collisions
with Java keywords and compiler-generated locals. Output class naming still follows
the separate `--class-name` option.
Generated references are qualified, so class names such as `System` and
`RjcBuffer` work. The prototype rejects Java keywords and restricted type names,
and currently reserves `java` and `dev` because they shadow generated package
references. Class names use the prototype's ASCII identifier subset.
Numeric literals are interpreted as decimal, including leading zeroes. Buffer
sizes and byte offsets must fit signed 64-bit values; written integers must fit
signed 32-bit values. Buffer bounds remain checked by the runtime.
`--infer-view-lifetimes` opts into automatic view closure after its last use in
the straight-line prototype. Views with explicit `close()` keep their explicit
lifetime. This does not infer Java lifetimes or implement Rust's general NLL.
For nested views, inferred closure keeps each parent alive through its children and
closes children before parents.

```powershell
python compiler/rjc.py examples/stage2_last_use.rjc --infer-view-lifetimes --class-name LastUse -d out
java -cp out LastUse
```

An experimental read-only Java audit finds explicit `new` expressions and labels
them unresolved. Run it from the repository root with:

```powershell
.\gradlew.bat :compiler:auditJava '-PrjcAuditSource=path/to/Example.java'
.\gradlew.bat :compiler:auditJava '-PrjcAuditDir=path/to/source/root'
```

Add `-PrjcAuditRequireComplete=true` to route findings through the experimental
ownership bridge. This currently fails for every input because Java control-flow
and allocation coverage are incomplete; it is a diagnostic gate, not strict mode.

The audit also flags calls, constructor effects, varargs methods and constructors, lambdas, method references and string concatenation as having unresolved
effects; it does not assert that each one allocates. It analyzes one file or all
Java files under a directory together, with annotation processing disabled and the
JDK's default classpath. Set `-PrjcAuditClasspath=<paths>` to replace that classpath
with dependency paths separated by the platform separator (`;` on Windows, `:` on
Unix). Set `-PrjcAuditModulepath=<paths>` for modular dependencies using the same
separator. Missing dependencies can produce compiler errors. It does not
accept empty entries in either explicit path list; use `.` explicitly if the
current directory is intended. The audit does not
fully identify implicit allocations or check ownership, and cannot prove deterministic code.
Varargs calls with an exactly matching array argument omit the separate varargs
array warning; unknown call effects are still reported. Other cases remain conservative.
Primitive-to-reference initializers, assignments, method returns, fixed method and
constructor arguments, and reference varargs elements are flagged as possible
boxing, as are reference casts, array initializers and conditional branches with primitive values;
other boxing contexts are not yet covered.
Boxed increment/decrement and compound assignments are also flagged, as is
string `+=`; these findings do not establish whether an allocation occurs at runtime.
Enhanced loops over non-array values and try-with-resources also flag implicit
iterator and resource-close calls as unresolved effects.
Enhanced loops that assign primitive array elements to reference loop variables
also report potential boxing; primitive loop variables do not produce that finding.
Primitive switch-expression results are flagged when the attributed switch type
is a reference, including arrow expressions and explicit `yield` statements.
Assertions are conservatively flagged for possible implicit `AssertionError`
construction, including constant-true assertions that javac may remove.
Synchronized blocks and methods are recorded as unresolved monitor effects; this
does not yet model other concurrency mechanisms or prove allocation behavior.
Resolved reads, writes and updates of volatile fields are also unresolved effects.
Primitive lambda results are checked against a functional interface's return type
when exactly one abstract member can be resolved. Complex descriptors remain
unresolved.
