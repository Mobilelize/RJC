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
