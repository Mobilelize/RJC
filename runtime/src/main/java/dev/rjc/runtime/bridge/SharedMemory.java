package dev.rjc.runtime.bridge;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Zeroed memory outside the Java heap that a {@link SharedArray} owns: the JVM reads and writes it
 * through a buffer, native code through its address. Only {@link SharedArray#of} makes one.
 *
 * <p>Java 22 and later: an arena of the foreign-function API, closed by {@link #run()}. Before: a
 * direct buffer. Both are reached by reflection, once per array, because this class is compiled
 * for Java 17 and rewritten for Java 8.
 */
final class SharedMemory implements Runnable {
    private static final boolean ARENA = arenas();

    final ByteBuffer buffer;
    final long address;
    private final long admitted;
    private AutoCloseable arena;
    private boolean read;

    private SharedMemory(ByteBuffer buffer, long address, long admitted, AutoCloseable arena) {
        this.buffer = buffer.order(ByteOrder.nativeOrder());
        this.address = address;
        this.admitted = admitted;
        this.arena = arena;
    }

    private static boolean arenas() {
        String version = System.getProperty("java.specification.version", "1.8");
        return !version.startsWith("1.") && Integer.parseInt(version) >= 22;
    }

    static SharedMemory allocate(int length, int elementBytes) {
        if (length < 0) throw JvmFaults.negativeSize(length);
        if ((long) length * elementBytes > Integer.MAX_VALUE) {
            throw new OutOfMemoryError("RJC shared array of " + (long) length * elementBytes + " bytes: the limit is " + Integer.MAX_VALUE);
        }
        long admitted = NativeMemoryBudget.admitArray(length, elementBytes);
        boolean done = false;
        try {
            var memory = ARENA ? arena(admitted) : direct(admitted);
            done = true;
            return memory;
        } catch (java.lang.reflect.InvocationTargetException failure) {
            if (failure.getCause() instanceof Error) throw (Error) failure.getCause();
            throw new IllegalStateException("RJC could not allocate shared memory", failure.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("RJC could not allocate shared memory", failure);
        } finally {
            if (!done) NativeMemoryBudget.releaseArray(admitted);
        }
    }

    private static SharedMemory arena(long bytes) throws ReflectiveOperationException {
        var arenas = Class.forName("java.lang.foreign.Arena");
        var segments = Class.forName("java.lang.foreign.MemorySegment");
        // Shared, not confined: the cleaner thread closes the arena of an array that was never closed.
        // SharedArray itself refuses every thread but its owner.
        var arena = (AutoCloseable) arenas.getMethod("ofShared").invoke(null);
        Object segment = arenas.getMethod("allocate", long.class, long.class).invoke(arena, bytes, 64L);
        return new SharedMemory((ByteBuffer) segments.getMethod("asByteBuffer").invoke(segment),
                (Long) segments.getMethod("address").invoke(segment), bytes, arena);
    }

    private static SharedMemory direct(long bytes) throws ReflectiveOperationException {
        var buffer = ByteBuffer.allocateDirect((int) bytes);
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        long offset = (Long) unsafe.getMethod("objectFieldOffset", Field.class).invoke(unsafe(), Buffer.class.getDeclaredField("address"));
        long address = (Long) unsafe.getMethod("getLong", Object.class, long.class).invoke(unsafe(), buffer, offset);
        return new SharedMemory(buffer, address, bytes, null);
    }

    private static Object unsafe() throws ReflectiveOperationException {
        Field field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return field.get(null);
    }

    /**
     * A view of the memory exists, which a thread may still read when the array is closed. An arena
     * refuses such a read. A direct buffer does not, so the JVM frees it when no thread can reach it.
     */
    void keepForReaders() {
        read = true;
    }

    /**
     * Frees the memory now. The array has closed itself before and no longer uses the buffer, or it
     * is unreachable.
     */
    void free() {
        if (arena == null && !read) {
            try {
                freeDirect();
            } catch (ReflectiveOperationException | RuntimeException unavailable) {
                // The JVM frees a direct buffer itself once the buffer is unreachable.
            }
        }
        run();
    }

    /** Java 9 and later have Unsafe.invokeCleaner; on Java 8 the buffer's own cleaner is accessible. */
    private void freeDirect() throws ReflectiveOperationException {
        Method invoke;
        try {
            invoke = Class.forName("sun.misc.Unsafe").getMethod("invokeCleaner", ByteBuffer.class);
        } catch (NoSuchMethodException java8) {
            Method cleaner = buffer.getClass().getMethod("cleaner");
            cleaner.setAccessible(true);
            Object found = cleaner.invoke(buffer);
            found.getClass().getMethod("clean").invoke(found);
            return;
        }
        invoke.invoke(unsafe(), buffer);
    }

    /**
     * What the cleaner does for an array that became unreachable without close(). A direct buffer is
     * left to the JVM, which knows whether an access is still running.
     */
    @Override
    public void run() {
        NativeMemoryBudget.releaseArray(admitted);
        if (arena == null) return;
        try {
            arena.close();
        } catch (Exception failure) {
            throw new IllegalStateException("RJC could not free shared memory", failure);
        }
    }
}
