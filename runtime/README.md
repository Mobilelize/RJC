# runtime

`src/main/java/dev/rjc/runtime/RjcBuffer.java` is the Stage 1 prototype payload. It uses a confined FFM Arena
and MemorySegment, initializes bytes to zero, performs checked integer reads and
writes, and closes native storage explicitly. Borrow wrappers remain normal JVM
objects and are managed by the JVM. This runtime does not convert Java objects to
manual storage or claim Rust-equivalent safety.
