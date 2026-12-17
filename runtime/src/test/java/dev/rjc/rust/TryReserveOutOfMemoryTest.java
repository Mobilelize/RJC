package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.rjc.rust.alloc.collections.vec_deque.VecDequeI64;
import dev.rjc.rust.alloc.vec.VecI64;

/**
 * try_reserve when the Java heap cannot give the array: Rust's AllocError with the layout asked for
 * (owner decision 2026-12-10). Whether Rust's own allocator gives that much memory depends on the
 * machine, so there is no rustc-computed case; the request here is larger than the test JVM's heap.
 */
class TryReserveOutOfMemoryTest {
    private static final long ELEMENTS = Integer.MAX_VALUE - 9L;     // a Java array can have it; 17 GB of i64

    @org.junit.jupiter.api.Test void vecReportsTheHeapsRefusalAsAllocError() {
        assumeTrue(Runtime.getRuntime().maxMemory() < ELEMENTS * 8, "the heap could hold the array");
        var vector = new VecI64();
        var result = vector.tryReserveExact(ELEMENTS);
        assertTrue(result.isErr());
        assertEquals(dev.rjc.rust.alloc.collections.TryReserveError.allocError(ELEMENTS * 8, 8), result.err().unwrap());
        assertEquals(0, vector.capacity());
        vector.push(1L);
        assertEquals(1, vector.len());
    }

    @org.junit.jupiter.api.Test void dequeReportsTheHeapsRefusalAsAllocError() {
        assumeTrue(Runtime.getRuntime().maxMemory() < ELEMENTS * 8, "the heap could hold the array");
        var deque = VecDequeI64.new_();
        var result = deque.tryReserveExact(ELEMENTS);
        assertTrue(result.isErr());
        assertEquals(dev.rjc.rust.alloc.collections.TryReserveError.allocError(ELEMENTS * 8, 8), result.err().unwrap());
        assertEquals(0, deque.capacity());
    }
}
