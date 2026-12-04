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

This is not a Java parser or compatibility compiler. The source checker supports
straight-line owned buffers, explicit moves, read-only/mutable borrows, integer
reads/writes, printing, and explicit release. See `docs/ROADMAP.md` for limits.
Its generated `finally` closes owner variables in reverse declaration order and
preserves unchecked body failures when cleanup also fails. General drop semantics
remain under investigation.

An experimental read-only Java audit finds explicit `new` expressions and labels
them unresolved. Run it from the repository root with:

```powershell
.\gradlew.bat :compiler:auditJava '-PrjcAuditSource=path/to/Example.java'
.\gradlew.bat :compiler:auditJava '-PrjcAuditDir=path/to/source/root'
```

The audit also flags calls, constructor effects, varargs methods and constructors, lambdas, method references and string concatenation as having unresolved
effects; it does not assert that each one allocates. It analyzes one file or all
Java files under a directory together, with annotation processing disabled and the
JDK's default classpath. Set `-PrjcAuditClasspath=<paths>` to replace that classpath
with dependency paths separated by the platform separator (`;` on Windows, `:` on
Unix). Set `-PrjcAuditModulepath=<paths>` for modular dependencies using the same
separator. Missing dependencies can produce compiler errors. It does not
fully identify implicit allocations or check ownership, and cannot prove deterministic code.
Varargs calls with an exactly matching array argument omit the separate varargs
array warning; unknown call effects are still reported. Other cases remain conservative.
Primitive-to-reference initializers, assignments, method returns, fixed method and
constructor arguments, and reference varargs elements are flagged as possible
boxing, as are reference casts, array initializers and conditional branches with primitive values;
other boxing contexts are not yet covered.
Primitive lambda results are checked against a functional interface's return type
when exactly one abstract member can be resolved. Complex descriptors remain
unresolved.
