# runtime

The confined buffer derives its closed state from its arena scope. If a close from
the wrong thread fails, the owning thread can still close the arena. Allocation or
initialization failure closes the newly created arena before propagating the error.
Creating, accessing and closing borrowed views require the segment's owner thread.
The buffer permits multiple shared views or one exclusive view and rejects owner
access or closure while any view is active. Close each view before its owner.
`RjcOwnedBuffer` adds an explicit Java `move()` operation that invalidates the
old handle and its aliases. It rejects moves or owner closure while views are live;
try-with-resources handles normal and exceptional cleanup. Ownership enforcement
for this API is dynamic, confined to the creating thread, and does not prove
arbitrary Java code safe. Run `./gradlew :examples:runOwnedBufferExample`.
Its views support nested `borrow(boolean)` calls; close children before parents.
Views can create nested views with `borrow(boolean)`. A parent is suspended while
any child is live, mutable children require a mutable parent, and shared children
can coexist. Children must close before their parent. All levels remain confined
to the owner thread; this policy is more restrictive than general Rust reborrowing.

`src/main/java/dev/rjc/runtime/RjcBuffer.java` is the Stage 1 prototype payload. It uses a confined FFM Arena
and MemorySegment, initializes bytes to zero, performs checked integer reads and
writes, and closes native storage explicitly. Borrow wrappers remain normal JVM
objects and are managed by the JVM. This runtime does not convert Java objects to
manual storage or claim Rust-equivalent safety.
`RjcIntVector` provides a growable, thread-confined integer vector backed by
explicitly closed native storage. It supports `push`, `pop`, indexed `get`/`set`,
`reserve`, `insert`, `remove`, `truncate`, and `clear`. Growth preserves existing values and replaces the old
arena only after the replacement is ready. Use try-with-resources to close it.
`extendFrom` and `copyInto` transfer initialized integers to and from Java arrays;
they use managed array-segment wrappers and make no allocation-free claim.
`borrow(from, to, mutable)` creates a checked slice of initialized elements;
multiple shared slices or one mutable slice can be live. `splitAtMutable(index)`
creates two disjoint mutable slices. Close both before using or closing the vector.
The vector blocks all direct access during a borrow, which is conservative. Slices
can reborrow subranges; a parent is suspended while children are live. Both halves
of a mutable split can independently reborrow their disjoint ranges.
Run `./gradlew :examples:runIntVectorExample` for a Java example.
At source level each `RjcBuffer` construction creates a managed buffer object,
and each `borrow` creates a managed `View`; the FFM arena and segment also have
managed API representations. JIT elimination and actual allocation counts have
not been measured, so no wrapper-allocation elimination is claimed.
