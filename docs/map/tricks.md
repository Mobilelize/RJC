# Tricks and traps

Written by hand. Shortcuts that saved time (`K` numbers) and traps that cost time (`X` numbers).
Name them by number in notes (`definitions/map-notes.tsv`) and in memory. Marks: see [INDEX](INDEX.md#marks).

## Before a round

- K01 Pick work from the map, not from memory: [INDEX](INDEX.md) order, then the module file. Regenerate first: `python tools/rjc_dev.py map` (~20 s, reads only).
- K02 One family per round. A family = rows that share a blocker (`B..`) or pattern (`P..`) — a blocker rule unlocks every row behind it.
- K03 `python tools/rjc_dev.py ports --missing <full Rust type>` gives one type's gaps with reasons; ~10 s each, do not loop over many types.
- K04 `ports --families <prefix>` groups members with one name and shape on many types: one rule, many functions (P01).
- K05 Look for the trait's Java interface before writing methods per class: a method there is inherited by every class that implements it (2,488 trait pairs were counted as open until 2026-12-18 for this reason).

## Writing a port

- K25 One rule over every generated class beats a rule per generator: see generate_traits.complete and generate_families.order_unsigned_ends.

- K24 Comparing items on the JVM: use the iterator's `itemOrder()` (ItemOrder), never RustItems directly: Java boxes of u8..u64 are signed.

- K10 Never write generated Java by hand: add a rule to `tools/generate_*.py` or `tools/generators/`, then `python tools/generate_families.py --rustc "$(rustup which --toolchain stable rustc)"`.
- K11 Unstable Rust items cannot carry `@Rust`: write them with `Forms.plain` (JVM only).
- K12 A Java signature that differs from Rust's needs an `adapted` note. Check: `cd tools && python -c "import rust_ports; [print(f) for f in rust_ports.structure_failures(rust_ports.ROOT)]"` prints nothing when good.
- K13 A value parameter that Rust takes by reference but rustc rejects as `&T not Sized`: make the wrapper generic by value with the name `Shown`, call it with `&a1` inside; the compiler lends it as `&` (RustIntrinsic.shares).
- K14 A wrapper that takes a closure must be fallible. A fallible wrapper `-> &T` lends (RustIntrinsic.lends). A builder that returns `&mut self` is `chained`.
- K15 A by-value owned argument needs `moves=True` in `families.Row`, else the emitter lends `&mut` (E0308).
- K16 Functions that are not Rust's (Box.intoInner) stand in the class text without `@Rust`, with a table row.
- K17 A trait with arguments needs `instance="From<T>"` in Member.
- K18 A new library value type goes into RustItems.equal and partialCompare, Counted.drop and copy, and CountedHandles.KEEPS.
- K19 A shared Rust helper is a table row `<name>` with arity -2, after all wrappers; the compiler adds it when called.
- K20 `NativeExecutionTest.everyNativeRustFunctionCompiles` type-checks the whole table (~4 s rustc): run it first after a generator change.
- K21 A native example: `examples/native-jar/demo/nativejar/<Name>.java` + `<Name>App.java`, `bash build/px.sh <Name>` prints SAME. Helper sources: `EXTRA="A.java B.java" bash build/px.sh <Name>`.
- K22 Misuse batches: `bash build/neg_m.sh < cases.txt` (one method body per line): prints the refusal, or `same` when plain Java agrees.
- K23 `-PrjcExamples=Name1,Name2` runs only those native examples in NativeExecutionTest.

## Checks

- K30 Targeted tests during a round; the full gate once, at the end: `./gradlew rjcVerifyLocal --console=plain --continue > build/gate.log 2>&1`, then `python build/fails.py`. Never `--rerun-tasks` or `--no-build-cache`.
- K31 Before the gate: `python tools/rjc_dev.py generate`, `generate --check`, `cd tools && python -m unittest`.
- K32 A new runtime test class goes in the lists of `rustCasesOnJava*` in compiler/build.gradle.

## Traps

- X01 No Java 9+ API in runtime or test expressions (`Set.of`, `List.of`, `Stream.toList`): Java 8 is the floor. Only `rustCasesOnJava8` or the full gate shows it.
- X02 Two generated classes with one simple name: the later deletes the earlier (FromFn clash, now FmtFromFn). The generator fails on it since 2026-12-17.
- X03 Doc comments that mention a common class name pulled imports into hundreds of files: words go in `COMMON_WORDS`.
- X04 A test that listens at 0.0.0.0 or [::] opens the Windows firewall dialog for the user: loopback only.
- X05 The VPN NordLynx answers 192.0.2.1: the socket case "zero and late" fails while it is on.
- X06 On Windows a shutdown of a cloned socket does not wake a blocked read in Rust: it hangs.
- X07 Java 8's clock counts milliseconds, file times are finer: never `elapsed().unwrap()` of a fresh file time in a case.
- X08 Java 8 prints some doubles differently; examples print only an exception's class.
- X09 A lambda that reads `this` in a default method of an interface fails on Java 8: write `T self = this;` first.
- X10 `[T; N]` is Copy in Rust: the frontend must refuse every read of a whole array.
- X11 A Rust formatter writes floats in pieces: a full-writer test over a float differs from the JVM. Records of the library package look like library values to `Shown` (LIBRARY_RECORDS).
- X12 A `FromFn` held in a local that captures a Vec is refused by rustc (E0597).
- X13 Native code refuses `==` on a library value that is no enum constant (use `cmp(..).isGt()`), record patterns and switch expressions in loop conditions, `throw`, static fields of native classes.
- X14 A Python patch script that stops on an assert leaves earlier files patched: check before rerunning.
- X15 Long Bash heredocs fail on Windows ("too long"): write files with the Write tool. Backslashes in heredocs break Java strings.
- X16 `grep -P` fails in this Git Bash; an empty variable as grep's file argument hangs on stdin. Never `find /`.
- X17 After a change to tools/port_patterns.py run `python tools/port_patterns.py --write`, else rjcDevToolTest fails.
- X18 A test size above Long.MAX_VALUE finds JVM bugs; use RESERVE_SIZES for usize parameters.
- X19 Case tables: a Rust side of `panic!()` for a use after move is a stand-in, not compared with rustc.
- X20 `gradlew clean` may delete the helper scripts in build/ (git-ignored).
- X21 A class in a native JAR that only JVM bodies need: the packager follows references from the packed classes (NativeJarPackager.withReferences). `bash build/jvmuse.sh` tries a @Jvm method.
- X22 `c ? recordA : recordB` makes javac name java.lang.Record: ClassDowngrade replaces it (D-2026-12-19-02).

More failures with their fixes: [PORT-PATTERNS](../PORT-PATTERNS.md) (section Failures).
