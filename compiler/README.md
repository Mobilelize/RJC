# compiler

Stage 1 prototype lives in `rjc.py`. It accepts only the strict integer-buffer
subset shown in `examples/stage1_buffer.rjc`, lowers that program to Java source,
and calls the host `javac`. JDK 22+ is needed for the finalized Foreign Function
and Memory API; JDK 25 is the inspected host.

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
straight-line owned buffers, explicit moves, read-only/mutable borrows, integer
reads/writes, printing, and explicit release. See `docs/ROADMAP.md` for limits.
Source diagnostics identify the statement line, including the declaration of an
owner or view left unreleased. Source input must be UTF-8.
Its generated `finally` closes owner variables in reverse declaration order and
preserves unchecked body failures when cleanup also fails. General drop semantics
remain under investigation.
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
