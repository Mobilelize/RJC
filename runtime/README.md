# runtime

The confined buffer derives its closed state from its arena scope. If a close from
the wrong thread fails, the owning thread can still close the arena. Allocation or
initialization failure closes the newly created arena before propagating the error.
Creating, accessing and closing borrowed views require the segment's owner thread.
The buffer permits multiple shared views or one exclusive view and rejects owner
access or closure while any view is active. Close each view before its owner.

`src/main/java/dev/rjc/runtime/RjcBuffer.java` is the Stage 1 prototype payload. It uses a confined FFM Arena
and MemorySegment, initializes bytes to zero, performs checked integer reads and
writes, and closes native storage explicitly. Borrow wrappers remain normal JVM
objects and are managed by the JVM. This runtime does not convert Java objects to
manual storage or claim Rust-equivalent safety.
