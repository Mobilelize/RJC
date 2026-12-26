# Rust files beside Java files

Owner's idea, 2026-12-25: a program has Java files and Rust files, and RJC runs both. The user installs no Rust and compiles nothing by hand.
**Status: steps 1 to 3 are built (D-2026-12-25-18, -19, D-2026-12-26-01).** The rest is a proposal.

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
4. **No Rust to install.** On first use RJC fetches the pinned toolchain into its own folder and checks its digest.
5. Crates from crates.io (C32). Larger, and later.

## Open questions

- **The linker on Windows: answered by a trial (2026-12-25).** The MSVC target needs Microsoft's linker, which Rust does not bring. The target
  `x86_64-pc-windows-gnu` does not: Rust's own parts `rust-mingw` and `rust-std` hold a linker and the libraries. The library of `examples/rust-file`,
  linked with only those and with no other tool on the path, loads in Java 25, returns values and catches panics, also on other threads. It needs
  only DLLs that Windows has. Speed is about level with MSVC ([raw output](../benchmarks/results/2026-12-25/windows-gnu-target.txt), two noisy runs):
  a tree map a tenth faster or more, splitting words up to a tenth slower, building a text of 1,000 letters a quarter slower.
  The compiler's tests on this target (2026-12-26, D-2026-12-26-01): all examples pass on both boundaries, with the allocator for small blocks. C's
  mathematics must come from `ucrtbase.dll`, or `sin` and `cos` are wrong. Open: no profile-guided builds, Windows on ARM, and the licenses: the
  archives of Rust name MIT and Apache only, with no text for the MinGW and GCC parts in them.
- **Size and consent.** The parts for Windows are 70 MB (rustc), 27 MB and 5 MB, compressed. RJC should ask once, and builds without a network need a way to name a toolchain.
- **`unsafe`** in a user's Rust file is the user's own, as in any Rust program. RJC's proofs and `@Guarantee` cover it only as far as they read compiled code.
- **Structs with methods** could become native objects, as `NativeObject` classes are now. After step 2.

## Next

Step 4: the GNU target as a target of RJC, with the mathematics of `ucrtbase.dll` and the comparison of values as a test; then the download, asked for once and
checked by digest. Before it: read the licenses of the MinGW parts at their source.
