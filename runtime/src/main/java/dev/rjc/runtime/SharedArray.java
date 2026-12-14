package dev.rjc.runtime;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Objects;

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
 * <p>The record is the one declaration of the layout. Its components are primitives or other such
 * records, its source is part of the native scope, and it has no code of its own. Every element
 * starts with zeros. An element is a value: {@code get} returns a new record each time, and
 * {@code ==} on two of them means nothing.
 *
 * <p>The thread that created an array is the only one that may use it, because Rust requires that
 * nothing else touches the memory during a native call. One array cannot be passed twice to a call.
 * {@link #close()} frees the memory; an array that is never closed is freed some time after it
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
    private final Thread owner = Thread.currentThread();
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
        memory = shared == null ? null : shared.buffer;
        registration = shared == null ? null : NativeCleaner.register(this, shared);
    }

    /** A new array whose elements hold zeros. */
    public static <T> SharedArray<T> of(Class<T> type, int length) {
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

    /** The element at the index, as a new record. */
    public abstract T get(int index);

    /** Replaces the element at the index. */
    public abstract void set(int index, T value);

    /** Frees the memory. A second call does nothing; any other use of the array then fails. */
    @Override
    public final void close() {
        if (closed) return;
        requireOwner();
        closed = true;
        if (shared != null) registration.clean(shared::free);
    }

    /** The byte offset of an element, after the checks every access makes. */
    protected final int offset(int index) {
        if (closed || Thread.currentThread() != owner) throw unusable();
        if (index < 0 || index >= length) throw JvmFaults.index(index, length);
        return index * elementBytes;
    }

    /** Called after the last access to the memory, which is not freed before. */
    protected final void keep() {
        Java8.keep(this);
    }

    private void requireOwner() {
        if (Thread.currentThread() != owner) throw Java8.wrongThread("a shared array is used only by the thread that created it");
    }

    private RuntimeException unusable() {
        requireOwner();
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
        if (array.type != type) throw new ClassCastException("a shared array of " + array.type.getName() + " is passed for one of " + type.getName());
        if (array.shared == null || array.elementBytes != elementBytes) {
            throw new IllegalStateException(type.getName() + " does not have the native layout of this JAR");
        }
        if (array.lent) throw new IllegalArgumentException("a shared array is passed twice to one native call");
        array.lent = true;
        return array.shared.address;
    }

    /** For generated code: the native call is over. Also keeps the array reachable until here. */
    public static void returned(SharedArray<?> array) {
        if (array == null) return;
        array.lent = false;
        Java8.keep(array);
    }

    /** The elements as Java objects. */
    private static final class Heap<T> extends SharedArray<T> {
        private final Object[] elements;

        Heap(Class<T> type, int length) {
            super(type, length, 1, null);
            elements = new Object[length];
            java.util.Arrays.fill(elements, zero(type));
        }

        @Override
        @SuppressWarnings("unchecked")
        public T get(int index) {
            return (T) elements[offset(index)];
        }

        @Override
        public void set(int index, T value) {
            elements[offset(index)] = Objects.requireNonNull(value, "element");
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
