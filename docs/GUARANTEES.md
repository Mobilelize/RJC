# `@Guarantee`: properties the compiler proves

Started 2026-12-14 from the owner's design brief (`RJC-Guarantee-Design.md`,
a proposal, not evidence). This page says what is implemented.

```java
import static dev.rjc.runtime.Guarantee.Property.*;

@Guarantee({NO_ALLOCATION, NO_EXCEPTIONS})
public static long total(SliceI32 values) {
    return values.iter().fold(0L, (sum, value) -> sum + value);
}
```

A property that is violated or not proven fails the build and names the calls
that lead to the operation:

```text
Kernel.java:5: NO_ALLOCATION is violated for Kernel.run
  Kernel.run
    -> Kernel.step
    -> Kernel.grow
    -> ...
    -> __rustc::__rust_realloc
```

## How it is decided

`NativeJarPackager` runs rustc once more on the generated source with the
arguments of the library and `-C no-prepopulate-passes --emit=llvm-ir`. Generic
library code and closures are then compiled for their types and every call is
still present. `CompiledEffects` reads that text, `GuaranteeCheck` decides. Each
target, and the `x86-64-v3` library, is checked by itself. A build without a
guarantee does not run this step.

Only blocks that a branch leads to are counted: rustc leaves behind the branch of
an assertion it decided itself, such as one about the size of a type.

The check fails closed. A function without a body is *unknown* unless it is on
the short list in `CompiledEffects` (allocator, memory, mathematics), and so are
inline assembly and a call through a pointer. Unknown is not proven, and not
proven fails a strict requirement.

| Property | Refused when the code can reach |
|---|---|
| `NO_ALLOCATION` | Rust's allocator, or anything unknown |
| `NO_FREE` | the deallocator or a reallocation, or anything unknown |
| `NO_RECURSION` | a call cycle, also inside the Rust library (its sort has one) |
| `NO_EXCEPTIONS` | a panic, a checked division or index, a refused allocation |
| `NO_ATOMICS` | an atomic operation |
| `NO_LOCKING`, `NO_BLOCKING` | an atomic operation (locks are made of them), or anything unknown |
| `NO_IO` | anything unknown: input and output are outside the compiled code |
| `NO_INDIRECT_CALLS` | a call through a pointer |
| `NO_UNBOUNDED_LOOPS` | any loop. A bound is not computed yet |

Profiles: `NATIVE_CRITICAL`, `REALTIME`, `HOT_PATH` (see `Guarantee.Profile`).
Modes: `STRICT` (default), `WARN`, and `INFER`, which examines everything and
requires nothing. Annotations on a method, class and package add up; an inner one
cannot relax an outer one. `rjc.toml` can require properties of every native
method:

```toml
[guarantees]
require = ["NO_IO", "NO_LOCKING"]
```

The findings are in the JAR as `META-INF/rjc/guarantees.json`, with the compiler,
the library and the path of each finding.

## What a proof does not cover

- The crossing from the JVM: argument conversion, the copy of a long array, and
  the guard that turns a panic into an exception.
- A path that ends in an exception, except for `NO_EXCEPTIONS`. Making the
  exception allocates. Require both properties to exclude that.
- Feasibility. An operation on a path that can never run still refuses the
  property, as does an allocation that LLVM would later remove.
- Methods that run on the JVM. `@Guarantee` on one is an error.

## Used for speed

A method with `NATIVE_CRITICAL` that takes and returns primitives is bound with
`Linker.Option.critical(false)` on Java 22 and later: the JVM makes no thread
transition. The JDK asks for an extremely short running time, so besides the
properties the exported function may have no copy of variable length and at most
2,000 instructions before optimization. The limit is RJC's choice. JNI has no such
call, so on Java 21 and lower the proof holds and the call is an ordinary one.

Measured on 2026-12-14 (Windows x86-64, Java 25.0.3, rustc 1.94.1), the same
two-`int` method with and without the profile, in a loop of 20 million dependent
calls, best of 10 rounds after 5 to warm up, three runs each: 3.81 to 3.98 ns per
call against 4.84 to 4.99 ns. This is a hand-written loop on one machine, not JMH.

## Open, by phase of the brief

| Phase | State |
|---|---|
| 1 Foundation | Done: annotation, configuration, strict, warn and infer modes, paths, class inheritance. Package inheritance is read from the symbol and has no test. |
| 2 Basic verification | Done for native code: allocation, recursion, locking, blocking, input and output. Reflection cannot occur in native code. |
| 3 Advanced analysis | Open: escape and alias facts, loop bounds, resource limits (`maxAllocations`, ...). `maxInstructions` is reported for code without loops. |
| 4 Use of proofs | Critical calls done. Open: LLVM metadata, inference for methods without an annotation, parallel execution. |
| 5 Advanced verification | Open: the `GENERATED` stage (optimized code), contracts for external code, transformed classes, a cache of findings. |

Names of the brief that RJC already enforces for all native code, so that no
annotation is needed: `NATIVE_ONLY`, `NO_FALLBACK`, `NO_CALLBACKS`,
`NO_GC_ALLOCATION`, `NO_REFLECTION`, `NO_CLASS_LOADING`, `NO_NATIVE_TRANSITIONS`.
