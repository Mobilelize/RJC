# Extending the native compiler

1. Attribute Java with javac. In `RustKernelEmitter.translate`, keep the
   parsed declarations for checks that distinguish authored and synthesized
   members. Resolve variables, calls, constructors, and accessors with
   `Trees` over the attributed compilation units.
2. Lower each proven source operation to `NativeIr` or `ScalarFlow`. Use the
   generated primitive and operator families from `definitions/primitives.json`
   and the shared Java rules in `PrimitiveSemantics`. A shape adapter may normalize more than one Java
   syntax form. For example, the three supported loops establish the same
   bounds and effect facts before producing one reduction. Unhandled syntax
   needs a diagnostic with the Java source location.
3. Extend `RustRegionSource` for a new IR operation. Keep javac symbols
   outside the renderer. Runtime layout belongs on the type representation
   and ABI carriers belong in `NativeSignature`. `NativeJarPackager`, the
   assembler, and runtime manage linking, distribution, and loading.
4. For a Rust library function, add a rule to `tools/generate_families.py`
   or `tools/generators/generate_vec.py` and run
   `python tools/generate_families.py --rustc <rustc>`. It generates the
   Java, the compiler table `RustIntrinsic` with the Rust function native
   code calls, and the rustc-computed test values; rustc compiles every
   native function before the table is written. Do not write the Java or a
   table row by hand. Library values in native code follow the rules in
   [Rust values in native code](DEVELOPMENT-INFRASTRUCTURE.md#rust-values-in-native-code).
   Cargo dependencies and lifetimes remain open.
5. Put `@IrOperation` on a new expression, initialization, projection or statement
   and run `python tools/rjc_dev.py generate`. Update the applicable
   guarantees in the [safety registry](NATIVE-SAFETY.md) and add acceptance and
   rejection tests tied to the guarantee. Use the same Java inputs on both
   backends for behavior tests. Run `rjcVerifyLocal`, the pinned Rust
   comparison, and the native-JAR smoke and allocator fixtures. Check
   emitted Rust and measure material changes with matched workloads.

A method that relies on an effect, such as not allocating, states it with
`@Guarantee` ([guarantees](GUARANTEES.md)). New runtime helpers without a body
that rustc can compile make such a method unproven.

Generated source is in the work directory printed by `packageNativeJar`.
Each generated method carries a `rjc-origin` comment with its Java source
path and line. Rust diagnostics still report Rust positions. Use the
comment to locate the authored method. [Build command](NATIVE-JAR-DISTRIBUTION.md)

The existing `OwnershipAnalysis` graph tracks ownership operations, exits,
and unresolved effects for the JVM audit. It has no value operands or
record projections. The native scalar graph carries ordered assignments and
control flow. Its current exceptional result reaches the Java facade.
General indexed access, exceptional cleanup, external effects and a common
ownership-aware graph still require typed lowering. Derive proof facts from
attributed inputs and the IR.
