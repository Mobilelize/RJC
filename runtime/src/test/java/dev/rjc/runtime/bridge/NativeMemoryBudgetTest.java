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

    /** A String index fault carries the index, the length and whether the text is Latin-1; this JVM's own charAt says the rest. */
    @Test void aStringIndexFaultIsWhatThisJvmsCharAtThrows() {
        for (String text : new String[] {"ab", "a\u00e9", "a\u0100", "\ud83d\ude00"}) {
            boolean latin = text.chars().allMatch(unit -> unit < 256);
            for (int index : new int[] {-1, 2, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
                long value = (latin ? Long.MIN_VALUE : 0) | (long) text.length() << 32 | (index & 0xffff_ffffL);
                var fault = PackagedNative.fault(NativeSignature.STATUS_STRING_INDEX_OUT_OF_BOUNDS, value);
                var own = assertThrows(StringIndexOutOfBoundsException.class, () -> text.charAt(index));
                assertEquals(own.getMessage(), fault.getMessage(), text + " " + index);
                assertEquals(StringIndexOutOfBoundsException.class, fault.getClass());
            }
        }
    }

    /** A substring range fault keeps the length and the number of arguments in the status; this JVM's own substring says the rest. */
    @Test void aStringRangeFaultIsWhatThisJvmsSubstringThrows() {
        int[] bounds = {Integer.MIN_VALUE, -1, 0, 2, 3, 5, Integer.MAX_VALUE};
        for (String text : new String[] {"abcd", "a\u0100c"}) {
            for (int begin : bounds) {
                for (int end : bounds) {
                    for (boolean tail : new boolean[] {false, true}) {
                        int last = tail ? text.length() : end;
                        if (begin >= 0 && begin <= last && last <= text.length()) continue;
                        long status = (long) text.length() << 32 | (tail ? 0x100 : 0) | NativeSignature.STATUS_STRING_RANGE_OUT_OF_BOUNDS;
                        var fault = PackagedNative.fault(status, (long) last << 32 | (begin & 0xffff_ffffL));
                        var own = assertThrows(StringIndexOutOfBoundsException.class, () -> {
                            if (tail) text.substring(begin);
                            else text.substring(begin, end);
                        });
                        assertEquals(own.getMessage(), fault.getMessage(), text + " " + begin + " " + end + " " + tail);
                    }
                }
            }
        }
    }

    /** The thrown exceptions by their position, with a message, an empty one and none; a position past the list is no exception of it. */
    @Test void aThrowHasItsClassAndMessage() {
        try (var arena = java.lang.foreign.Arena.ofConfined()) {
            String text = "n\uD83D \u0000\u20ac";
            var message = arena.allocateFrom(java.lang.foreign.ValueLayout.JAVA_CHAR, text.toCharArray());
            for (var thrown : Thrown.values()) {
                if (thrown == Thrown.PANIC) continue;
                long status = (long) thrown.ordinal() << 8 | NativeSignature.STATUS_THROWN;
                for (String expected : new String[] {null, "", text}) {
                    var fault = PackagedNative.fault(expected == null ? status : status | 0x1_0000 | (long) expected.length() << 32, message.address());
                    assertEquals(thrown.type(), fault.getClass());
                    assertEquals(expected, fault.getMessage());
                }
            }
            // The text of a panic is UTF-8, its length in bytes.
            String panicked = "\u00e9 \uD83D\uDE00";
            byte[] utf8 = panicked.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            var bytes = arena.allocateFrom(java.lang.foreign.ValueLayout.JAVA_BYTE, utf8);
            var panic = PackagedNative.fault((long) utf8.length << 32 | 0x1_0000 | (long) Thrown.PANIC.ordinal() << 8 | NativeSignature.STATUS_THROWN, bytes.address());
            assertEquals(dev.rjc.rust.Panic.class, panic.getClass());
            assertEquals(panicked, panic.getMessage());
            assertEquals(IllegalStateException.class, PackagedNative.fault(0xff00 | NativeSignature.STATUS_THROWN, 0).getClass());
        }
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
