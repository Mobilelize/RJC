package dev.rjc.runtime.bridge;

/**
 * Memory of one thread into which native code writes the record that a native method returns: one
 * 64-bit slot for each primitive of the record, nested records included, in the order of their
 * components. The generated binding passes the address of the slots as a shared array of longs and
 * reads them right after the call. A call that may run Java code, which may call native code again, has
 * the slots alone: {@link #take}.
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

    /** The same for a call that may run Java code: until {@link #back} no other call of the thread gets these slots. */
    public static NativeResult take(int slots) {
        NativeResult result = of(slots);
        THREADS.set(null);
        return result;
    }

    public void back() {
        THREADS.set(this);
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
