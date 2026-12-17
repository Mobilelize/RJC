# Handoff

Written 2026-12-16. Replace or delete this file when a later round makes it stale. The order of work is in
[EXECUTION-PLAN.md](EXECUTION-PLAN.md); the rules are in [AGENTS.md](../AGENTS.md).

## Where things stand

- Branch `guarantees`, last commit `2c3bdf4`.
- **Uncommitted, finished:** `Layout` and the sizes of `core::mem` (D-2026-12-16-24 in [ARCHITECTURE.md](ARCHITECTURE.md)):
  `tools/generators/generate_layout.py`, `RustLayoutTest`, example `LayoutForms`. A class literal is now Rust's type argument in native code.
- The last full gate (`./gradlew rjcVerifyLocal`) passed: 533 tests, 0 failed, 2 min 38 s (part of it was up to date from the run before). After it only
  documentation changed.
- 10,882 members can be called from native code. Every function that the generated Java classes provide has a
  native form or a reason in `definitions/native-exclusions.tsv`: mostly the classes that wait for a thread.
- No speed was measured in the rounds of 2026-12-16.
- Agreed way of working: port first, broad coverage before polish. Record limits and go on.

## What is left to port

54 stable Rust functions of types with a Java class have no Java form, and none can be ported with the rules as they are.
`python tools/rjc_dev.py ports --missing all` gives the counts, `ports --missing <type>` the functions with
their reason.

| Group | Functions | What it needs |
|---|---|---|
| Reason recorded on the class (33) | `unwrap_or_default`, `or_default`, `cloned`, `collect`, `partition`, `cycle`, `unzip`, `hasher`, `into_vec`, `element_offset` and others | Mostly `Default`, `Clone` or `FromIterator` of a Java type parameter; for `Str` a `&mut str` |
| A Java class for a Rust type (9) | `with_hasher`, `into_boxed_str`, `into_boxed_slice` and others | New classes, or a recorded reason |
| Associated types (4) | `as_deref`, `as_deref_mut` of `Option` and `Result` | `Deref`: String to str, Vec to slice |
| Other (8 entries) | `as_slice` of `Option` and `Drain`, `&mut str`, `Pin` receivers, `into_flattened` | Mixed |

A function can wait for more than one rule, so the groups overlap.

**Suggested next step:** Rust types without any Java class, which this list does not show
(`python tools/rjc_dev.py inventory`, status `open`): the types of `std::thread`, such as `JoinHandle`, and then `TypeId` and
`type_name` of `core::any`, which take a type argument as `Layout` does.

## How to add a function

1. Add a rule to the generator of its type (`tools/generate_*.py`), never to the Java file. The recipes are in
   [PORT-PATTERNS.md](PORT-PATTERNS.md). A native form is a `families.Row` with its Rust wrapper.
2. `python tools/generate_families.py --rustc "$(rustup which --toolchain stable rustc)"` (Git Bash, about 45 s).
   This also computes the expected values with rustc.
3. `./gradlew :runtime:test --tests '*RustSliceTest*'` or the test class of the type.
4. Write an example `examples/native-jar/demo/nativejar/<Name>.java` and `<Name>App.java`, compare it with plain
   Java by the script below, and register it in `NativeExecutionTest.examples()`.
5. Try misuse as well (a value used after it moved, two borrows at once). It must fail the build or give plain
   Java's result.
6. Update ARCHITECTURE (a decision), EXECUTION-PLAN, IMPLEMENTATION-STATUS and RESEARCH-LEDGER, then run
   `python tools/rjc_dev.py generate`.
7. `./gradlew rjcVerifyLocal`, then `python tools/rjc_dev.py generate --check`.

## Things that cost time

- A wrapper whose first generic is `const N: usize` takes N from the first Java argument. Put another generic
  first when rustc should find N.
- A hidden local for a call is made by `RustRegionSource.stores`.
- A lambda that reads `this` in a default method of an interface fails on Java 8. Write `T self = this;`
  first. Nothing checks this yet.
- Rust's `new` is the Java constructor: `new VecI32()`, `new Mutex<>(5)`. One that returns an Option or a Result is `tryNew`,
  and `SocketAddr.of` stands for that of an interface.
- A nested repetition in a regular expression of the generator made it run for more than ten minutes. If it
  takes much longer than a minute without a new rustc program, stop it and look there.
- `build/` is ignored by Git and `gradlew clean` deletes the helper scripts in it.

## Left for the polish round

The limits are listed in D-2026-12-16-07, -08 and -09. The main ones: a helper method cannot return an owned
Vec; `String.length` has no native form; some refusals are rustc's message without one from RJC; the
JVM body of `selectNthUnstable` sorts the whole slice; `extend` and `fromIter` abort the process when memory
runs out, as Rust does.

## Script: compare an example with plain Java

`build/probe.sh`, run as `bash build/probe.sh <Name>` from the repository root in Git Bash after
`./gradlew :compiler:classes :runtime:classes`. It must print `SAME`. Change the path of the Java 8 runtime
for another machine.

```sh
E=examples/native-jar/demo/nativejar; n=$1; D=build/probe_$n; rm -rf "$D"; mkdir -p "$D/plain"
ASM=$(find ~/.gradle -name 'asm*-9.10*.jar' ! -name '*sources*' | while read f; do cygpath -m "$f"; done | tr '\n' ';')
RT="runtime/build/classes/java/main;runtime/build/classes/java/ffm"
CP="$ASM;compiler/build/classes/java/main;compiler/build/resources/main;$RT"
javac -nowarn -d "$D/plain" -cp "$RT" $E/$n.java $E/${n}App.java 2>&1 | head -30
java -cp "$CP" dev.rjc.compiler.nativebridge.NativeJarPackager $E/$n.java "$D/out" "" none host demo.nativejar.${n}App false \
  --boundary=both --java-release=8 $E/${n}App.java > "$D/log.txt" 2>&1; echo "pack $?"
grep -E "^error" -A14 "$D/log.txt" | cut -c1-230 | head -${2:-70}
J=$(ls $D/out/*.jar 2>/dev/null | head -1); [ -z "$J" ] && { head -20 "$D/log.txt" | cut -c1-300; exit 1; }
java -cp "$D/plain;$RT" demo.nativejar.${n}App > "$D/p"
java --enable-native-access=ALL-UNNAMED -jar "$J" > "$D/f" 2>&1
~/.jdks/corretto-1.8.0_432/bin/java -jar "$J" > "$D/j" 2>&1
cmp "$D/p" "$D/f" && cmp "$D/p" "$D/j" && echo SAME; diff "$D/p" "$D/f" | head
```
