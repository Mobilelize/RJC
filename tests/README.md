# tests

Stage 1 negative fixtures also reject borrow declarations whose mutability differs
from the selected borrow method.

Run Stage 1 positive and negative compiler cases from the repository root:

```powershell
python tests\run_stage1.py
```

The test compiles and executes JVM classes for immutable borrowing and mutable borrowing
after a move; checks diagnostics for use after release, double release, use after move,
conflicting borrows, immutable writes, and owner access during a borrow; and probes FFM bounds,
confined cross-thread access, `finally` cleanup on an exception, and reflective
loading of the generated class. This is narrow behavior coverage, not a concurrency
or dynamic transformation suite.
It also changes the generated class's source-file metadata and defines that class
in a separate loader before running it with verification enabled. This is one
small class transformation case, not a general instrumentation compatibility test.
The Stage 1 runner also invokes the JVM with `-Xverify:all`, inspects the class with
`javap`, checks source locations and invalid UTF-8, and tests generated identifier
collisions and numeric boundaries. Gradle `check` runs this suite through
`:compiler:stage1PrototypeTest`.
The runner also checks opt-in straight-line last-use view closure, including an
unused view, an explicitly closed view, emitted IR and exceptional cleanup.

Java compiler tests cover source-to-IR ownership graphs, conservative exceptional
edges, selected `finally` and try-with-resources cleanup, aliases, and import of
the Stage 1 compiler's emitted ownership operations. Comparable Rust fixtures live
in `compiler/src/test/resources/stage2/`; they are not run automatically by Gradle.
One interoperability test also compiles and runs unchanged Java before and after
analysis with JVM verification enabled.
Run the pinned Rust comparison explicitly with:

```powershell
.\gradlew.bat :compiler:stage2RustComparison '-PrjcRustc=path/to/rustc.exe'
```

The task requires rustc 1.91.0 and fails if the compiler is missing or the version
differs. It checks successful sequential borrows and the conflicting-borrow E0502.
