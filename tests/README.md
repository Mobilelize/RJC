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
