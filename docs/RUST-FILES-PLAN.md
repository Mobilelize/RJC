# Rust files beside Java files

Owner's idea, 2026-12-25: a program has Java files and Rust files, and RJC runs both. The user installs no Rust and compiles nothing by hand.
**Status: steps 1 to 4 are built (D-2026-12-25-18, -19, D-2026-12-26-01, -03), step 4 tried on Windows x86-64.** The rest is a proposal.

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
5. Crates from crates.io (C32). Larger, and later.

## Open questions

- **The linker on Windows: solved (D-2026-12-26-02).** The usual target needs Microsoft's linker, which Rust does not bring. With `--windows-parts` RJC
  builds for `x86_64-pc-windows-gnullvm` with Rust's own linker and parts, and all tests of the compiler pass. Earlier trial of the target `-gnu`, whose C
  library computes `sin` and `cos` wrongly for large arguments: D-2026-12-26-01, [speed](../benchmarks/results/2026-12-25/windows-gnu-target.txt).
  Speed is level with MSVC (D-2026-12-26-03). Open: Windows on ARM.
- **Size and consent: answered (D-2026-12-26-03).** 78 MB (rustc), 27 MB and 0.6 MB for Windows. RJC asks once; `--rustc` names a toolchain without a network.
- **`unsafe`** in a user's Rust file is the user's own, as in any Rust program. RJC's proofs and `@Guarantee` cover it only as far as they read compiled code.
- **Structs with methods** could become native objects, as `NativeObject` classes are now. After step 2.

## Next

What a real file needs first: structs as records, unsigned numbers, `char`. Then a build that is skipped when nothing changed, and crates (step 5).
