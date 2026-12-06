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
4. For a Rust library binding, record the trusted Java declaration, resolved
   signature and Rust function path in `definitions/rust-libraries.json`.
   Generate registrations and verify the function signatures with pinned
   rustc. Verify alias,
   exception, and return behavior at the call site. Cargo dependencies and
   lifetimes in mappings remain open.
5. Update `tools/native-ir.json` for a new expression, initialization, projection or terminator
   and run `python tools/rjc_dev.py generate`. Update the applicable
   guarantees in the [safety registry](NATIVE-SAFETY.md) and add acceptance and
   rejection tests tied to the guarantee. Use the same Java inputs on both
   backends for behavior tests. Run `rjcVerifyLocal`, the pinned Rust
   comparison, and the native-JAR smoke and allocator fixtures. Check
   emitted Rust and measure material changes with matched workloads.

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
