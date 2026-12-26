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
target, and the `x86-64-v3` library, is checked by itself.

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
| `NO_UNBOUNDED_LOOPS` | a loop whose number of steps is not known when it starts, or a call cycle |

### Optimized code

`stage = Guarantee.Stage.OPTIMIZED` proves the properties on the code LLVM optimized instead:
an allocation that LLVM removes then no longer counts.

```java
@Guarantee(value = {NO_ALLOCATION, NO_FREE}, stage = Guarantee.Stage.OPTIMIZED)
public static long run(int x) {
    VecI32 v = VecI32.withCapacity(4);   // removed by LLVM: never grows, never read back
    v.push(x);
    v.push(x);
    return v.len();
}
```

- **The library is the code that was examined.** With such a requirement the library is built
  from the checked source in one unit (`-C codegen-units=1`), and each method with the stage is
  `#[inline(never)]`: the exported function calls the body that was examined, not a copy inlined
  into it and optimized again. Other methods are inlined as before.
- **Per library.** The baseline and the `x86-64-v3` library are each examined; what holds may
  change with the compiler, the target and the rest of the library.
- **Source stays for the rest.** A checked operation that the source makes fallible still counts
  for `NO_EXCEPTIONS`; loops are counted as for the source stage. An outer annotation on source
  code is not relaxed by an inner one on optimized code. `rjc.toml` requirements are on source code.
- **Each property names its stage** in the report: `"stage": "source"`, `"optimized"` or `"loops"`.

Measured with rustc 1.94.1 (`GuaranteeTest`): `withCapacity(4)` and two pushes are removed; a
push onto an empty vector, `resize(x, ...)`, `new int[x & 7]` and a helper that allocates stay
(the helper is named on the path). Reading an element back keeps the allocation. The same method
in the `Guarantees` example is removed in a JAR for the foreign-function API alone, but kept in
one for both boundaries, where LLVM marks the function cold: the result depends on the whole
library, so the example only warns.

### The boundary

What the exported function does besides calling the method is listed apart, as `"boundary"`,
before optimization: catching a panic at `__rjc_guard` frees its payload, a text argument is
converted, a long array is copied. No property covers it.

### Loops

When a requirement on loops meets one, rustc runs once more with the passes of
`CompiledEffects.LOOP_PASSES`, which inline calls, simplify loops and print the trip
counts of LLVM's scalar evolution. RJC checks that every cycle in the code is one of
the counted loops and multiplies the counts of nested loops and calls.

| Loop | Result |
|---|---|
| `for (int i = 0; i < count; i++)` | proven; also with a `break` |
| `for (int i = 0; i < 100; i += 7)` | proven |
| `while (k != 0) k >>>= 1` | proven, at most 32 steps |
| `for (int i = 0; i <= last; i++)` | refused: endless when `last` is `Integer.MAX_VALUE` |
| `for (int i = 0; i < count; i += 2)` | refused: `i` can wrap around and stay below `count` |
| `while (x != 1) ...` | refused unless LLVM finds a count |

Proven means that the loop ends after a known number of steps, not that it is short.
Walking a tree, a hash table or a linked list is refused, and so are some iterators
such as `chunks`: their end depends on data, not on a counter.

Profiles: `NATIVE_CRITICAL`, `REALTIME`, `HOT_PATH` and `PURE` (see `Guarantee.Profile`). `PURE` is
`NO_IO`, `NO_ATOMICS`, `NO_LOCKING` and `NO_BLOCKING`, on a static method whose arguments native code
can only read (primitives, `SharedView`, `SharedColumnsView`, read-only slices) and whose result is a
primitive. Proven in every library, the method is listed in `META-INF/rjc/pure/<class>` for
`ChunkResults`, which reuses its results. It does not cover global state through a `static` field of
native code, which the strict native subset does not compile.
Modes: `STRICT` (default), `WARN`, and `INFER`, which examines everything and
requires nothing. Annotations on a method, class and package add up; an inner one
cannot relax an outer one. A `package-info.java` beside a native source is read
without being listed; its guarantee is for the native methods of that package, not
its JVM code and not packages below it. `rjc.toml` can require properties of every native
method:

```toml
[guarantees]
require = ["NO_IO", "NO_LOCKING"]
```

A build without a guarantee runs the analysis only for methods that may become
critical calls (below).

The findings are in the JAR as `META-INF/rjc/guarantees.json` (format 2), with the
compiler, the library, the path and the stage of each finding, and the boundary of each
method.

## What a proof does not cover

- The crossing from the JVM: argument conversion, the copy of a long array, and
  the guard that turns a panic into an exception.
- A path that ends in an exception, except for `NO_EXCEPTIONS`. Making the
  exception allocates. Require both properties to exclude that.
- Feasibility. An operation on a path that can never run still refuses the
  property, as does an allocation that LLVM would later remove, unless the property is
  on optimized code.
- Methods that run on the JVM. `@Guarantee` on one or on its class is an error.

Some library code is known only by name, because the standard library ships it
compiled: growing a `Vec` or `VecDeque` of some element types, `String.tryReserve`,
`from_utf8`. It leaves every property of a method that can reach it unproven.

## Used for speed

A method with `NATIVE_CRITICAL` that takes and returns primitives is bound with
`Linker.Option.critical(false)` on Java 22 and later: the JVM makes no thread
transition. The JDK asks for an extremely short running time, so besides the
properties the exported function may have no copy of variable length and at most
2,000 instructions before optimization, counting each step of a loop. The limit is
RJC's choice. JNI has no such
call, so on Java 21 and lower the proof holds and the call is an ordinary one.

A short method gets this call without an annotation when the same properties are
proven in every library of the JAR and it has at most 64 instructions. The report
lists each method that was considered under `inferredCalls`, with the reason when it
was refused. Nothing is required of such a method: if the analysis fails, the build
goes on with ordinary calls. The analysis runs beside the compilation of the library.
To have critical calls only where `NATIVE_CRITICAL` is written:

```toml
[execution]
critical_calls = "declared"
```

Measured on 2026-12-14 (Windows x86-64, Java 25.0.3, rustc 1.94.1), the same
two-`int` method with and without the profile, in a loop of 20 million dependent
calls, best of 10 rounds after 5 to warm up, three runs each: 3.81 to 3.98 ns per
call against 4.84 to 4.99 ns. This is a hand-written loop on one machine, not JMH.

The limit of 64 is from the same kind of measurement with 10 million calls, for 14
methods of 6 to 74 instructions, best of three runs with and without inference:

| Instructions | Saved per call |
|---|---|
| 6 to 36 | 0.8 to 1.5 ns |
| 46 to 60 | 0.7 to 1.1 ns |
| 74 | nothing (6.18 against 6.13 ns) |

A loop of 12 steps, above the limit, gained nothing either (9.7 against 9.4 ns). With
the first limit that was tried, 200, it was a critical call for no benefit. The time of
a build did not change measurably: 2.1 to 2.2 s for a small class either way.

## Open, by phase of the brief

| Phase | State |
|---|---|
| 1 Foundation | Done: annotation, configuration, strict, warn and infer modes, paths, class and package inheritance. |
| 2 Basic verification | Done for native code: allocation, recursion, locking, blocking, input and output. Reflection cannot occur in native code. |
| 3 Advanced analysis | Open: escape and alias facts, resource limits (`maxAllocations`, ...). Loop bounds are done; `maxInstructions` is reported, not yet required. |
| 4 Use of proofs | Critical calls done, also inferred. Open: LLVM metadata, parallel execution. |
| 5 Advanced verification | `OPTIMIZED` stage done (D-2026-12-22-06). Open: contracts for external code, transformed classes, a cache of findings. |

Names of the brief that RJC enforces for all native code except a method that calls a
`@Jvm` method (D-2026-12-26-08; `@NativeOnly` excludes that): `NATIVE_ONLY`, `NO_FALLBACK`, `NO_CALLBACKS`,
`NO_GC_ALLOCATION`, `NO_REFLECTION`, `NO_CLASS_LOADING`, `NO_NATIVE_TRANSITIONS`.
