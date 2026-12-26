package dev.rjc.runtime.bridge;

import dev.rjc.runtime.support.Java8;
import java.util.function.LongConsumer;

/**
 * The JVM side of a native object: the address of the Rust value, the thread that may use it, and
 * the function that frees it. Generated code asks for the address before every call.
 */
public final class NativeHandle {
    /** Null while a native call that may run Java code uses the value: that code must not use or free it. */
    private Thread owner = Thread.currentThread();
    private final State state;
    private final NativeCleaner.Registration cleanable;
    private int calls;

    /** Does not refer to the handle, so that the handle can become unreachable. */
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

    private NativeHandle(long address, LongConsumer free) {
        state = new State(address, free);
        // Only the Java object refers to its handle, and generated code uses the handle after each
        // call (done), so the value is never freed while a call still works on it.
        cleanable = NativeCleaner.register(this, state);
    }

    /** When the Java object that holds the handle is unreachable and was not closed, the value is freed. */
    public static NativeHandle open(long address, LongConsumer free) {
        if (address == 0) throw new IllegalStateException("native code returned no object");
        return new NativeHandle(address, free);
    }

    /**
     * Rust gives a method one exclusive reference to each object it receives, so one object
     * cannot be the receiver and an argument, or two arguments, of one native call.
     */
    public static void distinct(NativeHandle first, NativeHandle second) {
        if (first == second) throw new IllegalArgumentException("a native object is passed twice to one native call");
    }

    /** The address for one call, which ends with {@link #done()}. Rust requires that nothing else uses the value during it. */
    public long use() {
        if (Thread.currentThread() != owner) throw refused("a native object is used only by the thread that created it");
        long address = state.address;
        if (address == 0) throw new IllegalStateException("the native object is closed");
        return address;
    }

    private RuntimeException refused(String otherThread) {
        return owner == null ? new IllegalStateException("a native call that is still running uses this native object") : Java8.wrongThread(otherThread);
    }

    /** {@link #use()} for a call that may run Java code. Until {@link #doneAlone()} every other use of the object is refused. */
    public long useAlone() {
        long address = use();
        owner = null;
        return address;
    }

    /** Ends {@link #useAlone()}, on the same thread. */
    public void doneAlone() {
        owner = Thread.currentThread();
        done();
    }

    /**
     * The call is over. The JVM may free an object as soon as no later code needs it, also while one
     * of its own methods runs; this is the later code. The store serves Java 8, which has no
     * reachability fence.
     */
    public void done() {
        calls++;
        Java8.keep(this);
    }

    /** A call is over that was given the value itself: it is not here any more, and nothing is left to free. */
    public void taken() {
        cleanable.clean(() -> state.address = 0);
        done();
    }

    /** Frees the value. A second call does nothing. */
    public void close() {
        if (Thread.currentThread() != owner) throw refused("a native object is closed by the thread that created it");
        cleanable.clean();
    }
}
