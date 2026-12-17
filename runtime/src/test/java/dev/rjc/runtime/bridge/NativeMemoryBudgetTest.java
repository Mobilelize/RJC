package dev.rjc.runtime.bridge;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NativeMemoryBudgetTest {
    @Test void accountsForConcurrentAdmissionAndTracksPeak() throws Exception {
        var budget = new NativeMemoryBudget(1024);
        var reserved = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var task = new FutureTask<>(() -> {
            assertTrue(budget.reserve(800));
            reserved.countDown();
            try { release.await(); }
            finally { budget.release(800); }
            return null;
        });
        Thread worker = Thread.ofVirtual().start(task);
        try {
            assertTrue(reserved.await(5, java.util.concurrent.TimeUnit.SECONDS));
            assertFalse(budget.reserve(400));
            assertTrue(budget.reserve(224));
            budget.release(224);
        } finally {
            release.countDown();
            worker.join();
        }
        task.get();
        assertEquals(new NativeMemoryBudget.Snapshot(1024, 0, 1024, 2, 1), budget.read());
    }

    @Test void releasesAdmissionWhenTheDowncallThrows() throws Exception {
        var target = MethodHandles.lookup().findStatic(NativeMemoryBudgetTest.class, "fail",
                MethodType.methodType(java.lang.foreign.MemorySegment.class, java.lang.foreign.SegmentAllocator.class, int.class));
        assertThrows(IllegalStateException.class, () -> PackagedNative.invokeOwnedArray(target, 137, 8));
        assertEquals(0, NativeMemoryBudget.snapshot().inUseBytes());
    }

    private static java.lang.foreign.MemorySegment fail(java.lang.foreign.SegmentAllocator allocator, int size) {
        throw new IllegalStateException("forced failure");
    }

    @Test void nativeFaultsBecomeTheExactJavaExceptionAndReleaseAdmission() throws Exception {
        var target = MethodHandles.lookup().findStatic(NativeMemoryBudgetTest.class, "report",
                MethodType.methodType(java.lang.foreign.MemorySegment.class, java.lang.foreign.SegmentAllocator.class, int.class));
        assertEquals(41, PackagedNative.invokeOwnedArray(target, 0, 4));
        assertEquals("/ by zero",
                assertThrows(ArithmeticException.class, () -> PackagedNative.invokeOwnedArray(target, 1, 4)).getMessage());
        assertEquals("Index -3 out of bounds for length 7", assertThrows(ArrayIndexOutOfBoundsException.class,
                () -> PackagedNative.invokeOwnedArray(target, 2, 4)).getMessage());
        assertEquals("-9", assertThrows(NegativeArraySizeException.class,
                () -> PackagedNative.invokeOwnedArray(target, 3, 4)).getMessage());
        assertThrows(OutOfMemoryError.class, () -> PackagedNative.invokeOwnedArray(target, 4, 4));
        assertThrows(IllegalStateException.class, () -> PackagedNative.invokeOwnedArray(target, 5, 4));
        // The binding rejects these before the downcall, as Java does before any allocation.
        assertEquals("-1", assertThrows(NegativeArraySizeException.class,
                () -> PackagedNative.invokeOwnedArray(target, -1, 4)).getMessage());
        assertTrue(assertThrows(OutOfMemoryError.class, () -> PackagedNative.invokeOwnedArray(target, Integer.MAX_VALUE, 8))
                .getMessage().contains("RJC native memory budget exceeded"));
        assertEquals(0, NativeMemoryBudget.snapshot().inUseBytes());
    }

    private static java.lang.foreign.MemorySegment report(java.lang.foreign.SegmentAllocator allocator, int size) {
        var result = allocator.allocate(NativeSignature.RESULT_LAYOUT);
        long[] encoded = switch (size) {
            case 0 -> new long[] {41, NativeSignature.STATUS_OK};
            case 1 -> new long[] {0, NativeSignature.STATUS_DIVIDE_BY_ZERO};
            case 2 -> new long[] {(7L << 32) | (-3 & 0xffff_ffffL), NativeSignature.STATUS_INDEX_OUT_OF_BOUNDS};
            case 3 -> new long[] {-9, NativeSignature.STATUS_NEGATIVE_ARRAY_SIZE};
            case 4 -> new long[] {64, NativeSignature.STATUS_OUT_OF_MEMORY};
            default -> new long[] {0, 99};
        };
        result.set(java.lang.foreign.ValueLayout.JAVA_LONG, 0, encoded[0]);
        result.set(java.lang.foreign.ValueLayout.JAVA_LONG, Long.BYTES, encoded[1]);
        return result;
    }
}
