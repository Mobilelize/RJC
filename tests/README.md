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
