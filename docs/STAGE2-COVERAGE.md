# Stage 2 ownership and lifetime coverage

Stage 2 is **in progress**. The Java source-to-IR checker is read-only and
fail-closed: every method reports incomplete coverage. A source-unit audit can
now enumerate explicit method and constructor bodies, including overloads, and
reports source locations for selected unverified unit-level effects. It does not rewrite Java,
enforce a strict language mode, or establish a complete ownership proof.
Runtime calls are recognized by javac-resolved declared type and method names;
the checker does not verify implementation bytecode or rule out transformed or
substituted classes. The incomplete marker remains mandatory for that reason too.

The M1 `rjc` strict compiler is a separate, deliberately small gate. A source-unit
whitelist accounts for its complete single-class shape, then feeds the selected
`main` graph through the same ownership analysis with the incomplete marker
omitted only after that whitelist succeeds. It prepends the runtime implementation
loaded by the compiler to the javac classpath and recognizes the owner/view close
contracts by exact method symbols and `RjcRuntimeContract` metadata. It emits
class files through javac only after analysis passes. This does not remove the
read-only checker's incomplete status, prove arbitrary runtime replacement safe,
or certify Java outside the documented subset.

The Stage 1 compiler can emit its actual parsed owner, move, loan, access and
release operations, including explicit reinitialization, with `--ownership-ir <file>`. `Stage1OwnershipIr` loads those
operations into the same IR. Generated cleanup and exceptional edges are not yet
lowered, so this path also cannot certify safety and does not gate compilation.

| Mechanism | Current implementation or research status |
|---|---|
| Control flow | Source `if`, switch statements, `while`, `do-while`, `for`, unlabeled break/continue, and return build graph edges. Switch fall-through is tracked but selectors, labels and patterns remain unresolved. Selected side-effect-free primitive locals, arithmetic and comparisons are recognized; field reads, division and other expressions remain unresolved. |
| Exceptional exits | Modeled operations have conservative exceptional edges, except a tracked local declaration without an initializer, which cannot evaluate an expression. Simple `finally` blocks containing recognized buffer/view closes are copied onto normal, return, exceptional, break and continue paths. Catch dispatch considers every catch and the unhandled path; exception types remain unresolved. Try-with-resources handles recognized buffer/view resources and reverse cleanup, including partial initialization and close failure. Closing a moved-from `RjcOwnedBuffer` is modeled as a no-op. Arbitrary resources and finalizers remain unresolved; exception suppression is not represented. |
| Owners and release | Recognizes symbol-resolved local `RjcBuffer` construction, including separate declaration and initialization on alternative branches, read, write and `close` with selected side-effect-free primitive arguments. Reads in primitive local initializers, assignments and returns are tracked; reference-return boxing remains unresolved. The IR distinguishes declaration from whole-place initialization and supports initialization after a transfer or release, with branch, loan and exceptional checks. The Java graph lowers selected constructor assignments; other reassignments remain unresolved. The graph does not insert cleanup. |
| Parameters | Buffer parameters are represented as read-only borrowed inputs without local cleanup obligations. Mutation, release, exclusive borrow and transfer are rejected in this analysis; caller contracts are always reported unverified. This is a provisional diagnostic model, not a Java mode or verified default. |
| Shared and exclusive loans | Recognizes local literal-boolean buffer, owned-buffer and view `borrow`, view reads/writes and close; tracks nested loans, parent suspension and conflicts. Both buffer runtimes and the straight-line compiler support confined nested views with the same conservative parent suspension. General lifetime inference and Rust-equivalent reborrowing remain pending. |
| Vector slices | `RjcIntVector` supports checked shared/mutable slices, nested slice reborrows and a disjoint mutable split with explicit closure. The Java graph lowers selected vector operations, models a split as one exclusive grouped loan, and tracks selected reborrows. Selected array transfers retain unknown managed-array and allocation effects while checking vector borrow conflicts. Independent half closure and escaped halves remain unresolved; grouping can conservatively reject access to the other half during a reborrow. |
| Aliases | A buffer or view local initialized from a stable tracked local or buffer parameter shares its owner or loan state when neither binding is reassigned in the method; explicit `final` is not required. A local declared without an initializer and assigned exactly once from a stable tracked source is also recognized. Other rebound references, fields, relations between distinct parameters and escape paths remain unresolved. No arbitrary alias proof. |
| Moves and return | The IR supports tracked whole-place transfers into a new or existing empty place. The executable Stage 1 subset supports both explicit forms. Java `RjcOwnedBuffer.move()` dynamically invalidates the source handle and its aliases; selected local move declarations and assignments lower to IR transfers. Ordinary Java reference assignment is not silently converted to a move; owned or borrowed returns and general Java moves remain unresolved. |
| Copy and partial moves | Pending Rust source and Java-semantics audit; no Java rules implemented. |
| Field-sensitive borrows and projections | Pending; the current model treats whole local places only. |
| Non-lexical lifetimes, elision and lifetime constraints | The Stage 1 straight-line subset can opt into closing unclosed views after their last syntactic use, retaining parents until nested children end. It emits inferred ends into its operation stream. Java lifetime inference, region constraints, branching NLL and lifetime elision remain pending. |
| Two-phase borrows | Pending; rustc's reservation and activation tracking is indexed in the research ledger. |
| Drop elaboration and conditional destruction | Rust drop dataflow and test paths are recorded; Java cleanup insertion and full failure behavior remain pending. |
| Interior mutability, `Cell` and `RefCell` | Selected borrow-counter and guard source traced; detailed audit and Java contract design remain pending. Runtime buffer borrow checking is not a general `RefCell` equivalent. |
| `Box`, `Rc`, `Arc`, `Weak` | Selected `Arc`/`Weak` thread bounds and final-strong-drop source traced; detailed implementation and lifecycle comparison remain pending. |
| `Send`, `Sync`, threads | Trait declarations and selected `Rc`/`Arc` bounds traced; Java contracts and analysis remain pending. FFM confinement is a runtime check. |
| `Pin`, unsafe boundaries | Selected constructor and `Unpin` access source traced; full contract audit remains pending. No address-stability proof or unsafe-boundary analysis. |
| Closures, callbacks and async suspension | Selected rustc coroutine liveness implementation traced; Java lowering and contracts remain pending. Unknown calls and unsupported constructs are reported unresolved. |
| Generics, monomorphization and zero-cost abstractions | Pending source and Java compatibility investigation; no optimization guarantee. |
| Allocation identity and memory regions | Recognized buffer construction and borrow-wrapper sites are recorded as unresolved allocations. Verified identities, regions and alias proofs remain pending; the deterministic experiment rejects unverified allocation claims. |
| Initialization and escape | Whole-place state is tracked in the IR; partial initialization, field escape and interprocedural proof remain pending. |
| External calls and managed boundaries | Unknown calls are rejected as unresolved. No external-contract verifier or hierarchical managed-boundary policy exists. |
| Project/package/type/member configuration | Compatibility safety is default. `--safety` and `--policy` select compatibility, strict or auto. Deterministic memory rejects inventoried unresolved sites and requires the supported strict subset. Optimization defaults to `off` and supports `scalar-replace-int-arrays`. `@RjcStrict` detection attributes inputs together and includes class/method and recursive package-info markers. Compatibility conflicts cite the strict source file. Hierarchical precedence, resource scopes, overrides and consumed ownership/effect contracts remain pending. |
| Compatibility, strict, deterministic and audit modes | Compatibility invokes javac; strict verifies only a tiny subset before javac emission. The narrow deterministic memory gate requires that same subset plus a clean unresolved-site inventory; it does not establish a general Java allocation guarantee or alter bytecode. Audit remains informational outside verified strict coverage. |
| Optimization | The JVM scalar-replacement pass uses its own single-block freshness, non-escape and bounds proof for small primitive arrays. Optimization using the ownership graphs for explicit resources is pending. |
| Result obligations | `--result-use require` checks direct discards from marked methods or nominal outcome types, including the standard `Result` and `Option`. Propagation, inheritance, and handling after assignment or forwarding are pending. |
| Consuming arguments | The strict gate recognizes the versioned `RjcOwnedBuffer.readIntAndClose` contract. The CFG models the release of the argument and pre-entry and post-entry exception paths. User-defined contracts and cross-thread transfer are pending. |

## Run the current checker

Audit explicit method bodies in one Java source file (this task exits nonzero
because unit and runtime coverage remain incomplete):

```powershell
.\gradlew.bat :compiler:ownershipJavaUnit '-PrjcOwnershipSource=examples/stage2/OwnershipDemo.java'
```

From the repository root, using a JDK with the Foreign Function and Memory API:

```powershell
.\gradlew.bat :compiler:ownershipJava '-PrjcOwnershipSource=examples/stage2/OwnershipDemo.java' '-PrjcOwnershipMethod=check'
```

The example intentionally has a possible use after release. The task exits
nonzero for findings and also for the mandatory incomplete-coverage diagnostic.
Cleanup operations are conservatively allowed to fail before changing their
ownership state. Consequently, even a correctly ordered try-with-resources block
can report a possible active loan or owner on a cleanup-failure path; the current
diagnostics do not yet identify that path precisely.
The runtime classes are supplied by default; `-PrjcOwnershipClasspath=<paths>`
replaces that classpath, using the operating system path separator. The selected
method name must be unique within the source file.
Add `-PrjcOwnershipDeterministic=true` to additionally run the conservative
allocation check. It rejects unverified allocations and can reject distinct
owners when disjointness is not proven; it is a diagnostic check, not a
production deterministic compiler mode.

The Rust comparison fixtures in `compiler/src/test/resources/stage2/` compare a
shared/exclusive conflict and sequential loans. Rust's non-lexical lifetime ends
the first loan after its last use; the Java fixture explicitly closes its view.
These are comparable conflict scenarios, not equivalent language semantics.
Run `:compiler:stage2RustComparison` with `-PrjcRustc=<path>` to repeat the Rust
side with rustc 1.91.0; Gradle compiler tests check the Java side.

To inspect operations from the Stage 1 compiler:

```powershell
python compiler/rjc.py examples/stage1_move.rjc --class-name Stage1Move -d compiler/build/ir-sample --ownership-ir compiler/build/stage1.ir
.\gradlew.bat :compiler:ownershipIr '-PrjcOwnershipIr=compiler/build/stage1.ir'
```

The IR analyzer intentionally exits nonzero while cleanup edges and allocation
evidence are incomplete. IR is written only after the javac invocation succeeds;
an older file at the requested path is not removed when compilation fails.
