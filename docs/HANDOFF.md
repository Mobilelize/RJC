# Handoff

Written 2026-12-19. Replace or delete this file when a later round makes it stale. The order of work is in
[EXECUTION-PLAN.md](EXECUTION-PLAN.md); the rules are in [AGENTS.md](../AGENTS.md).

## Where things stand

- Branch `guarantees`, last commit `a9482e9`: everything up to D-2026-12-22-13 is in it. The list below of what was
  uncommitted is from 2026-12-21 and is kept for its pointers.
- **Uncommitted:** the spark fountain, step 5 of the [shared storage plan](SHARED-STORAGE-PLAN.md), and elements read field by field (D-2026-12-20-05; example `sparks/Sparks`), and `SharedStore.destroyRows` (D-2026-12-20-06), methods on two objects and `pair` (D-2026-12-20-07; example `records/Balls`), stores that grow (D-2026-12-20-08), elements that refer to others (D-2026-12-20-09; example `records/Chasers`), `SharedColumnsView` (D-2026-12-20-10), `as_deref` (D-2026-12-20-11), `Pin` (D-2026-12-20-12), MaybeUninit, Waker, Cow (D-2026-12-20-13), generic sets (D-2026-12-20-14), generic maps (D-2026-12-21-01). The plan's steps are done; what is left is in [next.md](map/next.md).
- **Committed last:** adapters walked from the back (D-2026-12-19-01): `generate_iter.NEXT_BACK`, `runtime/support/Backward`, `generate_back.py`, example `iterators/BackForms`.
  Whole values copied, compared and ordered (D-2026-12-19-02): `generate_traits.py`, `generate_traits_cases.py`, `runtime/support/RustOrder`, example `values/Compared`;
  with two fixes: support classes missing from native JARs (`NativeJarPackager.withReferences`) and `java.lang.Record` on Java 8 and 11 (`ClassDowngrade.withoutRecord`).
  Native maps of vectors, Strings and other owned values (D-2026-12-19-03): row `get<ref>`, `NativeIr.RustValue.lentOption`, example `collections/MapsOfValues`.
  Iterators that lend such values (D-2026-12-19-04): `RjcRead` in generate_iter.py, `NativeIr.RustValue.lentItem`.
  Clone of iterators, cycle, hashes (D-2026-12-19-05): `generate_traits.cloned_iterators`, `generate_hashing.py`, `runtime/support/hash`, example `values/Hashed`.
- The work map is `docs/map/`: start at [docs/map/INDEX.md](map/INDEX.md) and [docs/map/next.md](map/next.md).
- The last full gate (`./gradlew rjcVerifyLocal`, 2026-12-19, after D-2026-12-19-05) passed: 588 tests, 0 failed, 5m 00s; again on 2026-12-22, after D-2026-12-22-17: 730 tests, 0 failed, 3m 6s; and on 2026-12-24, after D-2026-12-24-06 (see EXECUTION-PLAN).
  The socket case "zero and late" connects to 192.0.2.1; it failed on 2026-12-18 while a VPN (NordLynx) answered that address.
- 12,744 members can be called from native code. Every function that the generated Java classes provide has a
  native form or a reason in `definitions/native-exclusions.tsv`: mostly the classes that wait for a thread or a stream of the JVM.
- Not run yet: files, sockets and programs on Unix, symbolic links (Windows wants a privilege).
- No speed was measured in the rounds of 2026-12-16.
- Agreed way of working: port first, broad coverage before polish. Record limits and go on.

## What is left to port

70 stable Rust functions of types with a Java class have no Java form.
`python tools/rjc_dev.py ports --missing all` gives the counts, `ports --missing <type>` the functions with
their reason.

| Group | Functions | What it needs |
|---|---|---|
| Reason recorded on the class (51) | `unwrap_or_default`, `or_default`, `cloned`, `collect`, `partition`, `cycle`, `unzip`, `hasher`, `into_vec`, `element_offset` and others | Mostly `Default`, `Clone` or `FromIterator` of a Java type parameter; for `Str` a `&mut str` |
| A Java class for a Rust type (7) | `with_hasher`, `into_boxed_str`, `into_boxed_slice` and others | New classes, or a recorded reason |
| Associated types (4) | `as_deref`, `as_deref_mut` of `Option` and `Result` natively (JVM forms done, D-2026-12-20-11) | `Deref`: String to str, Vec to slice |
| Other (8 entries) | `as_slice` of `Option` and `Drain`, `&mut str`, `Pin` receivers, `into_flattened` | Mixed |

A function can wait for more than one rule, so the groups overlap.

**Suggested next step:** the first item of [docs/map/next.md](map/next.md). `-PrjcExamples=Name` runs single native examples.
The full gate reads and writes much on the disk: run it once, at the end of a round.
A new module of rules is named once, in the list `later` in `generate_families.main()`.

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
  first. `InterfaceLambdasTest` checks it.
- Rust's `new` is the Java constructor: `new VecI32()`, `new Mutex<>(5)`. One that returns an Option or a Result is `tryNew`,
  and `SocketAddr.of` stands for that of an interface.
- A nested repetition in a regular expression of the generator made it run for more than ten minutes. If it
  takes much longer than a minute without a new rustc program, stop it and look there.
- `build/` is ignored by Git and `gradlew clean` deletes the helper scripts in it.

## Left for the polish round

The limits are listed in D-2026-12-16-07, -08 and -09. The main ones (`String.length` has a native form since D-2026-12-21-21): some refusals are rustc's message without one from RJC; the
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
