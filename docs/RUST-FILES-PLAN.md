# Rust files beside Java files

Owner's idea, 2026-12-25: a program has Java files and Rust files, and RJC runs both. The user installs no Rust and compiles nothing by hand.
**Status: steps 1 to 5 are built (D-2026-12-25-18, -19, D-2026-12-26-01, -03, D-2026-12-27-01), step 4 tried on Windows x86-64.**

## What it would look like

`physics.rs`, beside the Java sources:

```rust
pub fn energy(mass: f64, speeds: &[f64]) -> f64 {
    speeds.iter().map(|speed| 0.5 * mass * speed * speed).sum()
}
```

`App.java`:

```java
double total = Physics.energy(2.0, speeds);
```

RJC finds the file, makes the Java class `Physics` for its public functions, compiles the Rust and packs it into the JAR with the rest.

Today:

```
./gradlew :compiler:installRjc
build/rjc-cli/bin/rjc run App.java physics.rs
```

Or as a JAR to keep:

```
./gradlew packageNativeJar -PrjcNativeSource=physics.rs -PrjcJvmSources=App.java -PrjcNativeMain=App
java -jar build/rjc/Physics.jar
```

What the types are in Java:

| Rust | Java |
|---|---|
| `i8` to `i64`, `f32`, `f64`, `bool` | `byte` to `long`, `float`, `double`, `boolean` |
| `u8`, `u16`, `u32`, `u64` | `byte`, `char`, `int`, `long` with the same bits: `Integer.toUnsignedString(x)` prints a `u32` |
| `usize`, `isize` | `long` |
| `char` | `int`, the code point |
| `&str`, `String` | `String` |
| `&[T]`, `&mut [T]`, `Vec<T>` of numbers | an array, or a slice such as `SliceF64` |
| `pub struct S { pub x: f32 }` | `record S(float x)`; for `&[S]` and `&mut [S]` an `S[]`, or a `SharedView<S>` and `SharedArray<S>` without a copy |
| `pub enum E { One, TwoTwo }` | `enum E { ONE, TWO_TWO }` |
| `pub enum E { None, Card { limit: u32 } }` | `sealed interface E` with `record None()` and `record Card(int limit)` in it |
| `impl S { pub fn new(..) -> S; pub fn total(&self) -> i32 }` | `S.of(..)`, `s.total()` |
| `pub fn add(&mut self, ..)`, the same with a result `R` | `S add(..)`, `Tuple2<S, R>`: the changed value is a new one |
| `pub struct Account { balance: i64 }`, private fields | a class `Account` with the methods, `AutoCloseable`; `&mut self` changes the object |
| `(A, B)`, `HashMap`, `BTreeMap`, `HashSet`, `BTreeSet`, `[T; 3]`, `Box<T>` | `Tuple2<A, B>`, `Map`, `Set`, `T[]`, `T` |
| `Vec<T>` of anything here, also in a struct | `T[]` |
| `Option<T>`, `Result<T, E>` | `Option<T>`; `T`, and an `Err` is a `RustException` |

Name only the root file of a source with several: `rjc run ForestApp.java forest.rs`. `pub use other::f;` in it gives Java a function of another file.
For a large list that is passed often, a `SharedArray` is more than ten times as fast as an array.

Examples: [structs](../examples/rust-file/demo/rustfile/shapes.rs), [several files, texts, enums](../examples/rust-file/demo/forest/forest.rs),
[methods, enums with fields, maps](../examples/rust-file/demo/market/market.rs), [objects](../examples/rust-file/demo/bank/bank.rs)

## Crates from crates.io

A Rust library is used through a Rust file: name it at the start, and write small `pub fn`s with types that Java has.

```rust
//! ```cargo
//! [dependencies]
//! regex = "1"
//! ```

pub fn tags(text: &str) -> Vec<String> {
    let tag = regex::Regex::new(r"#(\w+)").unwrap();
    tag.captures_iter(text).map(|found| found[1].to_string()).collect()
}
```

In one line: `// cargo-deps: regex="1", either="1"`. Both are the form of the tool `rust-script`, so rustc and editors read the file as it is.

- Cargo chooses the versions and builds them. They stay in a file beside the source, `notes.lock` for `notes.rs`: keep it with the source. Delete it to get newer ones.
- Built once for these versions and kept in `~/.rjc/crates`, the 20 used last. After that a change in the Rust file builds only the file.
- The JAR gets the licenses of all crates in `META-INF/licenses/crates`, with a list in `crates.txt`. Whether they fit the program is for its author to decide.
- **Crates run code on the computer that builds** (build scripts and macros), as with cargo. Name only crates that you trust.
- Not supported: a crate of a folder (`path = ..`), and other tables than `[dependencies]`.

Example: [notes](../examples/rust-crates/demo/notes/notes.rs), with `regex`, `serde` and `serde_json`.

## What exists already

- The boundary for both JVM interfaces, Java 8 to 25: primitives, slices, Strings, records, arrays, faults and `throw`.
- Rust compiled and packed for each platform, the library loaded from the JAR. **Who runs the JAR needs no Rust today.** Who builds it does.
- `-PrjcInstallRust=true` lets rustup install the stable toolchain, where rustup is there.

## Steps, each useful alone

1. [x] **Call a Rust file from Java.** RJC reads the signatures of the `pub fn`s, and refuses with a reason the types that it cannot pass. The
   generated call is Rust itself, so rustc checks that the signature was read correctly. A panic arrives as `dev.rjc.rust.Panic`.
2. [x] **Call it from native Java code**, directly, without the boundary: both are in one library, so LLVM can inline the one into the other.
3. [x] **One command**, `rjc run App.java physics.rs`, also for a Rust file with its own `main`.
4. [x] **No Rust to install.** On first use RJC offers to fetch the pinned toolchain into its own folder and checks its digest.
5. [x] **Crates from crates.io** (C32, D-2026-12-27-01): named in a comment at the start of the Rust file. See below.

## Open questions

- **The linker on Windows: solved (D-2026-12-26-02).** The usual target needs Microsoft's linker, which Rust does not bring. With `--windows-parts` RJC
  builds for `x86_64-pc-windows-gnullvm` with Rust's own linker and parts, and all tests of the compiler pass. Earlier trial of the target `-gnu`, whose C
  library computes `sin` and `cos` wrongly for large arguments: D-2026-12-26-01, [speed](../benchmarks/results/2026-12-25/windows-gnu-target.txt).
  Speed is level with MSVC (D-2026-12-26-03). Open: Windows on ARM.
- **Size and consent: answered (D-2026-12-26-03).** 78 MB (rustc), 27 MB and 0.6 MB for Windows. RJC asks once; `--rustc` names a toolchain without a network.
- **`unsafe`** in a user's Rust file is the user's own, as in any Rust program. RJC's proofs and `@Guarantee` cover it only as far as they read compiled code.

## Next

Done since: structs as records, unsigned numbers, `char`, and no build when nothing changed (D-2026-12-26-04).
Also several files, enums and structs with texts and lists (D-2026-12-26-05).
Also enums with fields, methods, tuples and maps (D-2026-12-26-06).
Also types with private fields, as objects that Java holds and closes, and type aliases (D-2026-12-26-07).
Also crates (D-2026-12-27-01). Later: lists of objects, objects in native Java code, methods of traits.
