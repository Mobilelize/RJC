# Java–RJC interoperability

An application can use ordinary Java to read or modify a managed object and
call a verified native kernel with the data it needs. The first mixed-source
milestone uses the native packager's explicit method selection. Javac resolves
the full source, RJC checks the selected roots and their reachable native call
graph, and the packager generates dispatch using the existing `NativeSignature`
ABI. Unselected Java methods use the JVM's normal dispatch, synchronization and
exception handling.

## Data crossing the boundary

| Strategy | Current behavior and proof needed next |
|---|---|
| Primitive values | All eight Java primitive value types have generated scalar bindings. Unchecked two-`int` methods retain the compact ABI. General scalar carriers are 64-bit bits, with a separate status field for checked arithmetic. |
| Verified records | Fresh enrolled records and nested record arrays lower inside Rust using checked layouts for primitive and nested fields. Public by-value record parameters and results are pending. Prove null handling, eager construction, accessor order and the extent to which identity is observable before generating aggregate carriers. |
| Copies and snapshots | `READ_ONLY_INTS` copies using ordered element reads into a confined arena and borrows the copy for one call. Isolation starts after copying. A coherent snapshot requires the same lock or publication protocol used by every writer. Add a separate strategy only when that protocol can be enforced. Follow the same rule for collections and define string encoding and malformed input before adding strings. |
| Controlled native memory | The runtime's reusable `OwnedInts` path supports a thread-confined, call-scoped read of private FFM storage. General shared native memory is pending. Require a single authority for bounds, alignment, lifetime and access, and one protocol obeyed by all threads and both runtimes. |
| Shared and exclusive borrows | Native helpers can index shared slices of Rust-owned arrays. The compiler checks that copied JVM inputs cannot reach a stable-only helper. JVM runtime views enforce their own borrow rules. Cross-boundary exclusive loans require suspending every competing accessor and pinning the allocation for the complete call. |
| Native ownership transfer | The native-owned array signature takes a length and ends ownership within the kernel. Java runtime move invalidates aliases at its managed handle. Future FFI transfer must record who owns the allocation before entry, after successful acceptance and after failure, with a matching allocator and deallocator. |
| Managed Java object handles | Pending. Start with JVM-owned, call-scoped opaque tokens only when a use case requires access from a verified callback. A retained handle needs an explicit root, release, class-loader policy and thread attachment or dispatch protocol. The handle gives no ownership or mutation rights over the Java object. |
| Native object handles | Pending. Start with an opaque identity checked for type, generation and liveness on each operation. Hold a lifetime guard across use and define close versus in-flight-call behavior. Keep Java object reachability and Rust allocation ownership distinct. |
| Native code of another JAR | Public static native methods of the first native class of an RJC JAR that the build names, called directly through function pointers, with fingerprints compared at load (D-2026-12-26-09) |
| Java callbacks | Static `@Jvm` methods of the same build, called from native Java code with primitives and Strings, synchronously and on the same thread (D-2026-12-26-08). The exception barrier, calls inside calls and the stack check are described there. Pending: functions that Java passes in, calls from Rust files, object arguments. Asynchronous callbacks require a separate lifecycle protocol. |
| Exception and Result translation | JVM wrapper exceptions stay on the JVM. Integer division, remainder and array index failures return a typed fault (kind and operands) through the native result, and the generated binding throws the matching `ArithmeticException` or `ArrayIndexOutOfBoundsException`. The authored Java body is not replayed. A general bridge still needs typed payload ownership, upcall exception handling and a Rust panic policy. |

## External effects

The current JVM ownership frontend recognizes three runtime effects. It
matches attributed declarations, exact signatures, versioned contract IDs and
the compiler's runtime class bytes. The development registry documents
mutation, retention, allocation, exceptions, ownership, aliases and thread
requirements. The compiler currently consumes the corresponding ownership and
exception effects. The documented allocation policy is unspecified.

For third-party contracts, use the declaring module or artifact, its content
digest, method name and descriptor, and resolved dispatch targets as the
identity. Summaries should scope each effect to a receiver, argument, return
value or global state. Distinguish pre-entry failure from normal and exceptional
postconditions. Track reads and writes, escape or retention, ownership and
provenance, allocation scope and budget, exceptions, blocking, concurrency, and
reentrancy. Supplied annotations can request checking and point to evidence.
Only a verified summary can make a call eligible.

Start inference from small, statically bound source bodies lowered to typed
control flow. Check alias and escape effects and join summaries across normal
and exceptional paths. Only infer from bytecode when equivalent facts survive
at that level, and analyze the actual transformed class bytes when relevant.
Dynamic dispatch, reflection, class initialization, class loading and unknown
native code require their own proof or a managed boundary. Do not publish an
allocation-free claim for a first call that also performs class initialization,
library extraction or FFM linking.

## Automatic region discovery

1. Capture attributed types, ordered control flow and exception handlers.
   Classify operations by verified effects. Treat unknown operations as JVM
   boundaries. In strict code, reject an unverified operation when preserving
   the strict guarantee requires proof.
2. Within an explicitly enabled method, identify connected computations with
   one entry and verified control flow. Use liveness to identify inputs,
   outputs, and outstanding loans. Start with a straight-line primitive
   computation between two JVM statements.
3. Check Java evaluation order, class initialization, synchronization, failure
   order and whether any formerly observable allocation or identity would
   change. Keep those operations at their original JVM points until the proof
   can cover them. Native faults are reported as typed results and are never retried on the JVM.
4. Generate the private ABI and one dispatch per chosen region. Differentially
   execute the ordinary and mixed implementations for boundary values and
   failure paths. Benchmark equivalent work at several batch sizes, including
   copy costs and cold startup, before enabling automatic placement.

The initial proof is the explicit [mixed-source JAR example](NATIVE-JAR-DISTRIBUTION.md).
Automatic extraction, general inference, and the new boundary types above
are tracked as pending in [implementation status](IMPLEMENTATION-STATUS.md).
Source findings and upstream revisions are recorded in the
[research ledger](RESEARCH-LEDGER.md).
