package dev.rjc.runtime.bridge;

/**
 * Memory of one thread into which native code writes the record that a native method returns: one
 * 64-bit slot for each primitive of the record, nested records included, in the order of their
 * components. The generated binding passes the address of the slots as a shared array of longs and
 * reads them right after the call. Native code does not call back into the JVM, so no other call
 * of the thread writes the slots in between.
 */
public final class NativeResult {
    private static final ThreadLocal<NativeResult> THREADS = new ThreadLocal<>();

    private final SharedMemory memory;
    private final int slots;

    private NativeResult(int slots) {
        this.memory = SharedMemory.allocate(slots, Long.BYTES);
        this.slots = slots;
        // The memory of a thread that ended, or of slots that a larger record replaced, is freed with them.
        NativeCleaner.register(this, memory);
    }

    /** The slots of the current thread, at least this many. */
    public static NativeResult of(int slots) {
        NativeResult result = THREADS.get();
        if (result == null || result.slots < slots) {
            result = new NativeResult(Math.max(slots, 16));
            THREADS.set(result);
        }
        return result;
    }

    public long address() {
        return memory.address;
    }

    public long length() {
        return slots;
    }

    public long slot(int index) {
        return memory.buffer.getLong(index * Long.BYTES);
    }
}
