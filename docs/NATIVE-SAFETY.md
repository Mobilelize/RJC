# Native semantic guarantee registry

Scope is the compiled native subset and its generated bindings. A verified
row describes the stated shape. General Java compatibility and Rust-equivalent
safety for arbitrary Java remain open. Verification of each new construct must
precede placement, ABI generation, and rustc invocation. Native method bodies do not exist as JVM code in a packaged JAR, and
there is no fallback: invalid input and resource refusal throw the Java-defined
error, and a library that cannot load fails initialization.
An unsupported native method fails compilation; `@Jvm` is the explicit alternative.

The implementation and negative tests are under
`compiler/src/main/java/dev/rjc/compiler/nativebridge/` and
`compiler/src/test/java/dev/rjc/compiler/nativebridge/`. The native-JAR
`App` fixture runs the same correctness checks under plain javac and native
execution, including 128 seeded generated arrays. The
`owned_array_bench.rs` fixture tests generated Rust allocator failure and
release. [Source pins and line ranges](RESEARCH-LEDGER.md)

| Area | Guarantee | Component and scope | Evidence | Remaining |
|---|---|---|---|---|
| Java attribution | Resolved overloads, arguments and result types | javac `JavacTask`; native frontend checks the selected declarations | `NativeJarPackagingTest` cross-source overloads, invalid exports | Dynamic dispatch and arbitrary dependencies |
| Primitive operations | Java numeric promotion, wrapping integer operations, conversions, shifts, comparison and short-circuiting | Generated primitive and operator tables, `PrimitiveSemantics`, typed Rust lowering | `PrimitiveFamilyApp` edge values and 2,000 seeded cases, plus `NativeSemanticCoverageTest` | Boxing, expression side effects and general reference conversions |
| Evaluation order | Arguments and field initializers are evaluated in source order, within verified pure operations | `scalar`, `constructRecord`, ordered IR operands; Rust call and struct expressions | `RustKernelEmitterTest` argument graphs, nested array comparison in `App` | Side effects, throwing arguments and arbitrary qualifiers |
| Nullability | Nullable Java slice inputs use the authored body; inline fields are fresh and non-null before projection | Facade guard, `constructRecord`, complete array fill | `App` null test, `NativeSemanticCoverageTest` nested null rejection | Nullable native reference representations |
| Initialization | Verified zero-initialization or a complete write before any read | `ownedArray`, `arrayFill`, sized Rust Vec | `App` zero-initialization case, allocator fixture, incomplete record-fill rejection | Arbitrary partial initialization and joins |
| Bounds | Verified reductions use bounded iteration. Fresh primitive storage and verified shared views use checked lookups | `Reduction`, typed indexed places, Rust `get` and `get_mut` | Reduction form tests, `PrimitiveFamilyApp`, direct Rust exports in `checked_owned_array.rs` | Dynamic indexing into JVM arrays and generalized bounds inference |
| Identity | Only default record construction and component reads are admitted | `kernelType`, `recordProjection`; value representation requires confinement | `NativeJarPackagingTest` identity and custom behavior rejection · nested `App` cases | Identity, equality, monitors, reflection |
| Aliasing and escape | A fresh array stays inside its region. Shared helpers can forward the array without changing its origin or writing through the borrow. | Attributed local operations, `NativeIr.Borrow`, copied-origin call graph and Rust scoped access | `NativeSemanticCoverageTest` origin and mutation rejection, `NativeJarPackagingTest` alias and escape rejection | General alias tracking and escaping representations |
| Ownership and lifetimes | A local Vec owns its storage and can lend it for the dynamic call | Safe generated Rust Vec and slices; rustc checks ownership and lifetimes | Allocator probe, pinned Stage 2 Rust comparison for the separate JVM ownership analysis | General Java ownership inference and transferred values |
| Destruction and cleanup | Vec release before return, scratch close on Java exit, DLL release on normal shutdown | rustc drop, `NativeIntKernel` confined arenas, `PackagedNative` shared library arena | Allocator and concurrent budget tests, native CI cleanup checks | Shutdown interrupted by process termination and general exceptional cleanup |
| Exceptions | Bounds and arithmetic faults and `throw` statements of verified regions throw the Java exception class and message from the generated binding; the authored body is not re-run. Stack traces start in the binding, not at the faulting source line | Rust `Result<T, JavaFault>`, result status and operand payload, `PackagedNative.result` | Message, store-ordering and bounds cases in `PrimitiveFamilyApp`; `tests/checked_owned_array.rs`; `NativeMemoryBudgetTest`; `App` negative length and heap limit (still JVM fallback) | Catch and finally in native regions, general cross-language errors |
| Threads | Each admitted operation owns its scratch or Vec; handles borrow through the applicable scope | FFM shared or confined arenas; synchronized admission | `NativeMemoryBudgetTest`, `NativeArrayInterop`, concurrent `App` | Explicit shared children, thread transfer and callbacks |
| Memory accounting | Outstanding requested payload is capped for compiler-placed arrays | `NativeMemoryBudget`, generated layout width assertions, `PackagedNative.invokeOwnedArray` | Admission/denial and release on exceptional downcall tests | Per-process aggregation across class loaders and allocator overhead |
| External effects | Direct calls require a verified source graph or an enrolled trusted library symbol | `scalar` and `rustLibrary` with the generated `RustIntrinsic` | Unselected call, source impostor and recursion rejections | External effect summaries and Cargo mappings |
| Native ABI | Generated carriers preserve primitive data; checked scalar status is separate from the 64-bit result | `NativeSignature`, generated facade and FFM handles | `PrimitiveFamilyApp`, ABI packaging and allocator status tests | Arbitrary reference ABI, direct record carriers and callbacks |
| Unsafe Rust | The generated raw-slice shim checks alignment, range and length; Java owns the matching live, initialized allocation and holds its read-only borrow through return | `sliceBridge`, `NativeIntKernel`, `NativeSignature`; Rust `core::slice::from_raw_parts` | Empty, overflow and wrong-thread/closed-memory fixtures; owned-array tests assert absence of raw slices in owned-only output | General unsafe operations and unrestricted pointers |

## Operation coverage gate

`NativeSemanticCoverageTest` checks that every sealed expression, projection,
initialization and statement has a registry row and that malformed
typed operations are rejected. The Rust
renderer has exhaustive switches over sealed operations and types.

<!-- rjc-dev: native-ir begin -->

| Category | Operation | Checked invariant |
|---|---|---|
| IR expression | Constant | Literal carrier matches its primitive type |
| IR expression | Text | A Java string constant is a Rust str literal of the same Unicode scalar values; a constant with an unpaired surrogate, which no Rust str holds, is refused |
| IR expression | Read | Reads a typed local or record field, with checked indexing on owned or stable borrowed storage |
| IR expression | ArrayLength | Returns the length of the owned or stable borrowed array in Java int units |
| IR expression | Binary | Promoted operands and operation types checked; dynamic integral faults propagate as Rust Result |
| IR expression | Unary | Unary numeric promotion and operation domain checked |
| IR expression | Convert | Boolean and numeric domains are separate; float narrowing to a small integral carrier first converts to int |
| IR expression | Select | Condition is boolean, branches have the same promoted result type, and evaluation is lazy |
| IR expression | StaticCall | Selected target and ordered arguments checked against parameter types |
| IR expression | Construct | Every field receives a value of the required type |
| IR expression | ArrayValue | A fresh fixed array of primitives: one value per element, or all zero, within the inline limit |
| IR expression | Borrow | A Rust-owned array provides a scoped shared slice, or a mutable one for a row, a fixed array or a helper that writes it; rustc checks overlapping borrows, and the call graph checks the stable origin |
| IR expression | Effect | Stores to locals and array elements, and then a value that is copied: an assignment, a compound assignment or a step used as a value. A Rust block in the place of the expression, so that it runs where Java evaluates it |
| IR expression | Closure | A Rust closure from a Java lambda or method reference: typed parameters and one expression or a block of checked statements; rustc checks what it borrows from the enclosing function. A fault in the body unwinds to the fallible call that took the closure, which returns it |
| IR projection | Field | Projection follows a validated value-record field |
| IR projection | Index | An int index identifies an array element and uses a bounds check or a proven full-fill range |
| IR projection | Component | A component of a Rust tuple that is not Copy, named in place (t.1): a mutable reference in it is reborrowed, so the other components stay usable; rustc checks moves and overlapping borrows |
| IR statement | Store | Stores a matching primitive, value record, Rust value or fresh fixed array in an attributed local; a Vec only when it is fresh or moved out of its local, and a row of an array as a borrow of it, so that rustc refuses every use of a second name of an array |
| IR statement | WriteElement | Checks an element of owned or writable shared storage before a compound right operand and after a simple one |
| IR statement | If | A boolean selects one statement list or exits on a checked fault |
| IR statement | Switch | Runs one body: that of the first case that has the selector's value, or the other one; no body runs into the next |
| IR statement | Loop | Repeats its body until a break names its unique label or the body returns |
| IR statement | Scope | A uniquely labeled block that a break leaves early, declaring the locals of its Java block; Java continue targets the scope around a loop body |
| IR statement | Break | Names an enclosing loop or scope |
| IR statement | Return | The value matches the declared function result and uses the region's checked return when required |
| IR statement | Throw | Ends the method, and those that called it, with a fault that the boundary turns into this exception; the parts of its message are texts, numbers as texts, chars and booleans, evaluated in order |
| IR statement | Try | Runs the body, then the first catch whose classes hold the fault, or the last part whatever happened; a return, a break or another fault of the body goes on after that |
| IR statement | Rethrow | Ends the method, as a throw does, with the fault that the local holds and its message |
| IR initialization | Zeroed | Default initialization is allowed for primitive elements |
| IR initialization | FullFill | The frontend proves all indices are written and the IR checks the target place and element type |

<!-- rjc-dev: native-ir end -->

## Boundary inventory

The JVM frontend recognizes the runtime ownership contracts below after
matching attributed declarations and verifying the class files against the
compiler's runtime. The inventory records audited effects and test references.

<!-- rjc-dev: interop begin -->

| Runtime contract | Mutation | Retention | Allocation | Exceptions | Ownership | Aliasing | Thread |
|---|---|---|---|---|---|---|---|
| `rjc.owned-buffer.read-int-and-close.v1` | Reads one int and invalidates the owner | No argument escapes | Unspecified | Entry failure preserves the owner. Success and bounds failure close it | Consumes argument 0 after entry checks | Requires a live owner with no outstanding views | Owner thread |
| `rjc.owned-buffer.close.valid.v1` | Invalidates the owner | No new retention | Unspecified | Cleanup is modeled as nonthrowing under the verified preconditions | Releases the receiver; repeated close is allowed | Requires no outstanding views | Owner thread |
| `rjc.owned-buffer-view.close.valid.v1` | Closes the view and updates its owner's view state | No new retention | Unspecified | Cleanup is modeled as nonthrowing under the verified preconditions | Ends the receiver loan; repeated close is allowed | Requires no outstanding child views | Owner thread |

<!-- rjc-dev: interop end -->

A generated native region uses one explicit unsafe Rust operation, construction
of a raw slice in the existing read-only integer array export. Zero length
uses an empty slice directly. All owned arrays and record values use checked
Rust library operations. One more is in the lowering of Java's cast of a float or
double to an integer: `to_int_unchecked` after branches and a clamp that put the
value in range (`RustRegionSource.floatToInteger`, its proof in the comment there,
D-2026-12-22-17; tested against `as` by the `FloatCasts` example). Support code and wrappers add their own, each with its
reason beside it, among them the `realloc` of `__rjc_shrink_vec`
(`tools/generators/generate_shrink.py`, D-2026-12-15-15). The allocator fixture has its own test-only
`GlobalAlloc` delegation, with the original system pointer and layout. On Windows a library has
RJC's own `GlobalAlloc` (`rust/small_blocks.rs`, its reasons beside each block, D-2026-12-25-02): a freed
small block is in the list of one thread only until that thread allocates it again.
