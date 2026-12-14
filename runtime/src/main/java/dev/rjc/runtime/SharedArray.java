package dev.rjc.runtime;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.RecursiveAction;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.function.Consumer;

/**
 * An array of records in memory that Java and native code share. Java reads and writes an element
 * with {@link #get} and {@link #set} and makes no native call; a native method that takes the array
 * works on the same bytes, as a Rust {@code &mut [T]}. Nothing is copied at the call.
 *
 * <pre>{@code
 * public record Body(float x, float y, float speed) {}
 *
 * try (var bodies = SharedArray.of(Body.class, 100_000)) {
 *     bodies.set(0, new Body(1, 2, 3));
 *     Physics.step(bodies, 0.1f);      // native: the loop is in Rust
 *     float x = bodies.get(0).x();
 * }
 * }</pre>
 *
 * <p>An array of plain numbers works the same way: {@code SharedArray.of(float.class, 100_000)} is a
 * {@code SharedArray<Float>}, a Rust {@code &mut [f32]}. The second argument is the number of elements.
 *
 * <p>The record is the one declaration of the layout. Its components are primitives or other such
 * records, its source is part of the native scope, and it has no code of its own. Every element
 * starts with zeros. An element is a value: {@code get} returns a new record each time, and
 * {@code ==} on two of them means nothing.
 *
 * <p>One thread at a time uses an array, at first the one that created it, because Rust requires that
 * nothing else touches the memory during a native call. To hand it to another thread, the first one
 * calls {@link #release} and the other one {@link #claim}. One array cannot be passed twice to a call.
 *
 * <p>Several threads work on one array at the same time when each has its own part of it:
 * {@link #parallel} splits the array, runs the parts and puts the array together again, and
 * {@link #split} does the first step alone, for threads of your own. With {@link #view} many threads
 * read the same elements at once.
 *
 * <p>{@link #close()} frees the memory; an array that is never closed is freed some time after it
 * became unreachable. The memory counts against {@code rjc.native.memoryBudgetBytes}, and one array
 * holds at most 2 GiB.
 *
 * <p>For a record outside the native scope, and on a plain JVM, the elements are Java objects with
 * the same behavior.
 */
public abstract class SharedArray<T> implements AutoCloseable {
    /** Ends the name of the class the packager generates beside a record of the native scope. */
    public static final String LAYOUT_SUFFIX = "__RjcShared";

    private final Class<T> type;
    private final int length;
    private final int elementBytes;
    /** Read without synchronization: a thread finds itself here only if it was the last to claim the array. */
    private Thread owner = Thread.currentThread();
    /** 1 between release and claim. The atomic exchange also makes all earlier writes visible to the next owner. */
    private volatile int released;
    private static final AtomicIntegerFieldUpdater<SharedArray> RELEASED =
            AtomicIntegerFieldUpdater.newUpdater(SharedArray.class, "released");
    /** The array this one is a part of, which then also owns the memory; else null. */
    private final SharedArray<T> whole;
    private final int start;
    /** How many parts of this array are not closed yet, or VIEWED. Meanwhile no thread holds the array. */
    private volatile int open;
    private static final AtomicIntegerFieldUpdater<SharedArray> OPEN = AtomicIntegerFieldUpdater.newUpdater(SharedArray.class, "open");
    private static final int VIEWED = -1;
    /** Whether these are the elements of a SharedView, which every thread may read. */
    private boolean readable;
    private final long address;
    private final SharedMemory shared;
    private final NativeCleaner.Registration registration;
    /** For the generated layout class: the elements, in the byte order of the machine. */
    protected final ByteBuffer memory;
    private boolean closed;
    private boolean lent;

    /** For the generated layout class of a record. */
    protected SharedArray(Class<T> type, int length, int elementBytes) {
        this(type, length, elementBytes, SharedMemory.allocate(length, elementBytes));
    }

    private SharedArray(Class<T> type, int length, int elementBytes, SharedMemory shared) {
        this.type = type;
        this.length = length;
        this.elementBytes = elementBytes;
        this.shared = shared;
        whole = null;
        start = 0;
        address = shared == null ? 0 : shared.address;
        memory = shared == null ? null : shared.buffer;
        registration = shared == null ? null : NativeCleaner.register(this, shared);
    }

    /** For the generated layout class: the part of whole that begins at its element start. A thread claims it. */
    protected SharedArray(SharedArray<T> whole, int start, int length) {
        type = whole.type;
        this.length = length;
        elementBytes = whole.elementBytes;
        this.whole = whole;
        this.start = whole.start + start;
        address = whole.address + (long) start * elementBytes;
        shared = null;
        registration = null;
        if (whole.memory == null) {
            memory = null;
        } else {
            Buffer range = whole.memory.duplicate();
            range.limit((start + length) * elementBytes);
            range.position(start * elementBytes);
            memory = ((ByteBuffer) range).slice().order(ByteOrder.nativeOrder());
        }
        owner = null;
        released = 1;
    }

    /** For the generated layout class: a view of {@code length} elements of this array, of the same class. */
    protected abstract SharedArray<T> part(int start, int length);

    /** A new array whose elements hold zeros. */
    public static <T> SharedArray<T> of(Class<T> type, int length) {
        @SuppressWarnings("unchecked")
        var primitives = (SharedArray<T>) SharedPrimitives.of(type, length);
        if (primitives != null) return primitives;
        Class<?> layout;
        try {
            layout = Class.forName(type.getName() + LAYOUT_SUFFIX, true, type.getClassLoader());
        } catch (ClassNotFoundException plain) {
            return new Heap<>(type, length);
        }
        try {
            @SuppressWarnings("unchecked")
            var array = (SharedArray<T>) layout.getConstructor(int.class).newInstance(length);
            return array;
        } catch (java.lang.reflect.InvocationTargetException failure) {
            if (failure.getCause() instanceof RuntimeException) throw (RuntimeException) failure.getCause();
            if (failure.getCause() instanceof Error) throw (Error) failure.getCause();
            throw new IllegalStateException(failure.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("unusable shared layout " + layout.getName(), failure);
        }
    }

    public final int length() {
        return length;
    }

    /** A copy of the element at the index. */
    public abstract T get(int index);

    /** Replaces the element at the index. */
    public abstract void set(int index, T value);

    /** For a part: the index that its first element has in the whole array. Otherwise 0. */
    public final int start() {
        return start;
    }

    /**
     * Cuts the array into parts of about the same length, one after the other. Each part is used
     * like an array of its own: the thread that works on it calls {@link #claim}, and {@link #close}
     * when it is done. The whole array cannot be used until every part is closed; then a thread
     * takes it with {@code claim()}. The parts are views: nothing is copied.
     */
    public final List<SharedArray<T>> split(int parts) {
        if (parts < 1) throw new IllegalArgumentException("a shared array is split into " + parts + " parts");
        if (closed || Thread.currentThread() != owner) throw unusable();
        var views = new ArrayList<SharedArray<T>>(parts);
        for (int index = 0; index < parts; index++) {
            int from = (int) ((long) length * index / parts);
            int to = (int) ((long) length * (index + 1) / parts);
            views.add(part(from, to - from));
        }
        open = parts;
        owner = null;
        return views;
    }

    /**
     * Lets any number of threads read the array at the same time. Nothing is copied, and nobody can
     * write the array until the view is closed.
     */
    public final SharedView<T> view() {
        if (closed || Thread.currentThread() != owner) throw unusable();
        var elements = part(0, length);
        elements.readable = true;
        var view = new SharedView<>(this, elements);
        if (shared != null) shared.keepForReaders();
        open = VIEWED;
        owner = null;
        return view;
    }

    /** The view was closed: the thread that made it holds the array again, or else the next one to claim it. */
    final void viewed(Thread maker) {
        open = 0;
        if (Thread.currentThread() == maker) {
            owner = maker;
        } else {
            released = 1;
        }
    }

    /** {@link #parallel(int, Consumer)} with a part for each processor. */
    public final void parallel(Consumer<? super SharedArray<T>> work) {
        parallel(Runtime.getRuntime().availableProcessors(), work);
    }

    /**
     * Splits the array and runs the work on every part, at the same time on the threads of the
     * common ForkJoinPool and this one. Returns when all parts are done; this thread then holds the
     * array again. If parts fail, the rest still runs, and the failure of the first such part is
     * thrown. {@link #start()} tells the work where its part begins. An array shorter than the
     * number of parts has one part for each element.
     */
    public final void parallel(int parts, Consumer<? super SharedArray<T>> work) {
        Objects.requireNonNull(work, "work");
        if (parts < 1) throw new IllegalArgumentException("a shared array is split into " + parts + " parts");
        var shares = new ArrayList<Share<T>>();
        for (var part : split(Math.max(1, Math.min(parts, length)))) shares.add(new Share<>(part, work));
        ForkJoinTask.invokeAll(shares);
        Throwable failure = null;
        for (var share : shares) {
            if (failure == null) {
                failure = share.failure;
            } else if (share.failure != null && share.failure != failure) {
                failure.addSuppressed(share.failure);
            }
        }
        // A part that the work gave to another thread may still be in use: the array then stays split.
        if (failure == null || open == 0) claim();
        if (failure instanceof Error) throw (Error) failure;
        if (failure instanceof RuntimeException) throw (RuntimeException) failure;
        if (failure != null) throw new IllegalStateException(failure);
    }

    /** One part of a parallel run. It never fails itself, so that all parts are waited for. */
    private static final class Share<T> extends RecursiveAction {
        private static final long serialVersionUID = 1L;

        private final transient SharedArray<T> part;
        private final transient Consumer<? super SharedArray<T>> work;
        private transient Throwable failure;

        Share(SharedArray<T> part, Consumer<? super SharedArray<T>> work) {
            this.part = part;
            this.work = work;
        }

        @Override
        protected void compute() {
            try {
                part.claim();
                work.accept(part);
            } catch (Throwable thrown) {
                failure = thrown;
            }
            try {
                part.close();
            } catch (RuntimeException thrown) {
                if (failure == null) failure = thrown;
            }
        }
    }

    /** Gives the array up, for another thread to {@link #claim}. Until then no thread can use it. */
    public final void release() {
        if (closed || Thread.currentThread() != owner) throw unusable();
        owner = null;
        released = 1;
    }

    /** Takes an array that was released. This thread then sees everything the earlier owners wrote. */
    public final void claim() {
        if (!RELEASED.compareAndSet(this, 1, 0)) {
            if (open != 0) throw unusable();
            throw new IllegalStateException("the shared array was not released by the thread that uses it");
        }
        owner = Thread.currentThread();
    }

    /**
     * Frees the memory; for a part, gives the elements back to the whole array. A second call does
     * nothing; any other use of the array then fails.
     */
    @Override
    public final void close() {
        if (closed) return;
        if (released == 1) claim();
        if (Thread.currentThread() != owner) throw unusable();
        closed = true;
        if (whole != null) {
            // The last part hands the whole array over, with everything the parts wrote.
            if (OPEN.decrementAndGet(whole) == 0) whole.released = 1;
        } else if (shared != null) {
            registration.clean(shared::free);
        }
    }

    /** The byte offset of an element, after the checks every access makes. */
    protected final int offset(int index) {
        if (closed || Thread.currentThread() != owner && !readable) throw unusable();
        if (index < 0 || index >= length) throw JvmFaults.index(index, length);
        return index * elementBytes;
    }

    /** Called after the last access to the memory, which is not freed before. */
    protected final void keep() {
        Java8.keep(this);
    }

    /** For the elements of a view that ends: the reads that see this fail. */
    final void endReading() {
        closed = true;
    }

    private RuntimeException unusable() {
        if (readable) return new IllegalStateException("the shared view is closed");
        int parts = open;
        if (parts == VIEWED) return new IllegalStateException("the shared array is being read: its view is not closed");
        if (parts > 0) return new IllegalStateException("the shared array is split and " + parts + " of its parts are not closed");
        if (Thread.currentThread() != owner) {
            return Java8.wrongThread("another thread holds this shared array: it calls release(), then this one claim()");
        }
        return new IllegalStateException("the shared array is closed");
    }

    /**
     * For generated code: the address of the memory for one native call, after which the caller
     * calls {@link #returned}. Until then the array cannot be lent again, so a call never holds two
     * references to it.
     */
    public static long lend(SharedArray<?> array, Class<?> type, int elementBytes) {
        Objects.requireNonNull(array, "shared array argument");
        if (array.closed || Thread.currentThread() != array.owner) throw array.unusable();
        long address = array.address(type, elementBytes);
        if (array.lent) throw new IllegalArgumentException("a shared array is passed twice to one native call");
        array.lent = true;
        return address;
    }

    /** Where the elements are, if they are what the native code was compiled for. */
    final long address(Class<?> type, int elementBytes) {
        if (this.type != type) throw new ClassCastException("a shared array of " + this.type.getName() + " is passed for one of " + type.getName());
        if (memory == null || this.elementBytes != elementBytes) {
            throw new IllegalStateException(type.getName() + " does not have the native layout of this JAR");
        }
        return address;
    }

    /** For generated code: the native call is over. Also keeps the array reachable until here. */
    public static void returned(SharedArray<?> array) {
        // A call that failed because another thread holds the array must not end that thread's loan.
        if (array == null || Thread.currentThread() != array.owner) return;
        array.lent = false;
        Java8.keep(array);
    }

    /** The elements as Java objects. */
    private static final class Heap<T> extends SharedArray<T> {
        private final Object[] elements;
        private final int first;

        Heap(Class<T> type, int length) {
            super(type, length, 1, null);
            elements = new Object[length];
            java.util.Arrays.fill(elements, zero(type));
            first = 0;
        }

        private Heap(Heap<T> whole, int start, int length) {
            super(whole, start, length);
            elements = whole.elements;
            first = whole.first + start;
        }

        @Override
        protected SharedArray<T> part(int start, int length) {
            return new Heap<>(this, start, length);
        }

        @Override
        @SuppressWarnings("unchecked")
        public T get(int index) {
            return (T) elements[first + offset(index)];
        }

        @Override
        public void set(int index, T value) {
            elements[first + offset(index)] = Objects.requireNonNull(value, "element");
        }

        /** The record with zeros. Its fields are its components, in order, also where records do not exist yet (Java 8). */
        private static Object zero(Class<?> type) {
            if (type.isPrimitive()) return java.lang.reflect.Array.get(java.lang.reflect.Array.newInstance(type, 1), 0);
            var parameters = new ArrayList<Class<?>>();
            var values = new ArrayList<Object>();
            for (var field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                if (!field.getType().isPrimitive() && (field.getType() == type || field.getType().isArray() || field.getType().isInterface()
                        || field.getType().getName().startsWith("java."))) {
                    throw new IllegalArgumentException(type.getName() + "." + field.getName()
                            + ": a component of a shared record is a primitive or another such record");
                }
                parameters.add(field.getType());
                values.add(zero(field.getType()));
            }
            try {
                Constructor<?> constructor = type.getDeclaredConstructor(parameters.toArray(new Class<?>[0]));
                constructor.setAccessible(true);
                return constructor.newInstance(values.toArray());
            } catch (ReflectiveOperationException failure) {
                throw new IllegalArgumentException(type.getName() + " is not a record of primitives", failure);
            }
        }
    }
}
