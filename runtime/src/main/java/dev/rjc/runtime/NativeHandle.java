package dev.rjc.runtime;

import java.lang.ref.Cleaner;
import java.util.function.LongConsumer;

/**
 * The JVM side of a native object: the address of the Rust value, the thread that may use it, and
 * the function that frees it. Generated code asks for the address before every call.
 */
public final class NativeHandle {
    private static final Cleaner CLEANER = Cleaner.create();

    private final Thread owner = Thread.currentThread();
    private final State state;
    private final Cleaner.Cleanable cleanable;

    /** Does not refer to the holder, so that the holder can become unreachable. */
    private static final class State implements Runnable {
        private long address;
        private final LongConsumer free;

        State(long address, LongConsumer free) {
            this.address = address;
            this.free = free;
        }

        @Override
        public void run() {
            long freed = address;
            address = 0;
            if (freed != 0) free.accept(freed);
        }
    }

    private NativeHandle(Object holder, long address, LongConsumer free) {
        state = new State(address, free);
        cleanable = CLEANER.register(holder, state);
    }

    /** The holder is the Java object; when it is unreachable and was not closed, the value is freed. */
    public static NativeHandle open(Object holder, long address, LongConsumer free) {
        if (address == 0) throw new IllegalStateException("native code returned no object");
        return new NativeHandle(holder, address, free);
    }

    /** The address for one call. Rust requires that nothing else uses the value during it. */
    /**
     * Rust gives a method one exclusive reference to each object it receives, so one object
     * cannot be the receiver and an argument, or two arguments, of one native call.
     */
    public static void distinct(NativeHandle first, NativeHandle second) {
        if (first == second) throw new IllegalArgumentException("a native object is passed twice to one native call");
    }

    public long use() {
        if (Thread.currentThread() != owner) {
            throw new WrongThreadException("a native object is used only by the thread that created it");
        }
        long address = state.address;
        if (address == 0) throw new IllegalStateException("the native object is closed");
        return address;
    }

    /** Frees the value. A second call does nothing. */
    public void close() {
        if (Thread.currentThread() != owner) {
            throw new WrongThreadException("a native object is closed by the thread that created it");
        }
        cleanable.clean();
    }
}
