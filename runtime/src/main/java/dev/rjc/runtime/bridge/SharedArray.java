package dev.rjc.runtime.bridge;

import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.support.Java8;
import dev.rjc.rust.Panic;
import dev.rjc.upstream.Rust;

import java.io.Serial;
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
public abstract class SharedArray<T> implements Lendable {
    /** Ends the name of the class the packager generates beside a record of the native scope. */
    public static final String LAYOUT_SUFFIX = "__RjcShared";

    /** The same for the class that keeps each field in a column of its own: see {@link SharedColumns}. */
    static final String COLUMNS_SUFFIX = "__RjcColumns";
    /** A column has room for a multiple of this many elements. */
    private static final int COLUMN_STEP = 128;
    /**
     * Bytes left free before each further column. Columns that start at the same offset of a memory page evict each
     * other from the processor's cache; with both constants, columns of one type start at different ones.
     */
    private static final int COLUMN_SHIFT = 320;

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
    /** For how many elements each column has room; 0 if the fields of an element are side by side. */
    private final int room;
    private final SharedMemory shared;
    private final NativeCleaner.Registration registration;
    /** For the generated layout class: the elements, in the byte order of the machine. */
    protected final ByteBuffer memory;
    private boolean closed;
    private boolean lent;
    /** The thread whose running native call has the elements alone ({@link #lendAlone}); meanwhile there is no owner. */
    private Thread alone;

    /** For the generated layout class of a record. */
    protected SharedArray(Class<T> type, int length, int elementBytes) {
        this(type, length, elementBytes, SharedMemory.allocate(length, elementBytes), 0);
    }

    /** For the generated column class: elementBytes is the sum of the sizes of the fields. */
    protected SharedArray(Class<T> type, int length, int elementBytes, int columns) {
        this(type, length, elementBytes, SharedMemory.allocate(columnBytes(length, elementBytes, columns), 1), room(length));
    }

    private static int room(int length) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1, ((long) length + COLUMN_STEP - 1) / COLUMN_STEP) * COLUMN_STEP);
    }

    private static int columnBytes(int length, int elementBytes, int columns) {
        if (length < 0) throw JvmFaults.negativeSize(length);
        long bytes = (long) room(length) * elementBytes + (long) COLUMN_SHIFT * columns;
        if (bytes > Integer.MAX_VALUE) {
            throw new OutOfMemoryError("RJC shared columns of " + bytes + " bytes: the limit is " + Integer.MAX_VALUE);
        }
        return (int) bytes;
    }

    private SharedArray(Class<T> type, int length, int elementBytes, SharedMemory shared, int room) {
        this.room = room;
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
        room = whole.room;
        address = room > 0 ? whole.address : whole.address + (long) start * elementBytes;
        shared = null;
        registration = null;
        if (whole.memory == null || room > 0) {
            memory = whole.memory;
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

    /**
     * Copies the element of each row in from to the row at the same place in to. No row is in both. The generated
     * column class copies one column after the other, so that the processor waits for many rows at the same time.
     */
    protected void move(int[] from, int[] to, int count) {
        for (int index = 0; index < count; index++) set(to[index], get(from[index]));
    }

    /** Copies the first elements to the same rows of a larger array of this class. The generated column class copies each column. */
    protected void copyTo(SharedArray<T> larger, int count) {
        if (memory == null) {
            for (int index = 0; index < count; index++) larger.set(index, get(index));
        } else {
            copyBytes(larger, 0, 0, count * elementBytes);
        }
    }

    /** For the generated column class: {@link #copyTo} for the column at this index, with the arguments of {@link #column}. */
    protected final void copyColumn(SharedArray<T> larger, int index, int bytesBefore, int fieldBytes, int count) {
        copyBytes(larger, column(index, bytesBefore), larger.column(index, bytesBefore), count * fieldBytes);
    }

    private void copyBytes(SharedArray<T> larger, int from, int to, int bytes) {
        requireHeld();
        larger.requireHeld();
        Buffer source = memory.duplicate();
        source.limit(from + bytes);
        source.position(from);
        Buffer target = larger.memory.duplicate();
        target.position(to);
        ((ByteBuffer) target).put((ByteBuffer) source);
        keep();
        larger.keep();
    }

    /** A new array whose elements hold zeros. */
    public static <T> SharedArray<T> of(Class<T> type, int length) {
        @SuppressWarnings("unchecked")
        var primitives = (SharedArray<T>) SharedPrimitives.of(type, length);
        if (primitives != null) return primitives;
        return layout(type, length, LAYOUT_SUFFIX);
    }

    static <T> SharedArray<T> layout(Class<T> type, int length, String suffix) {
        Class<?> layout;
        try {
            layout = Class.forName(type.getName() + suffix, true, type.getClassLoader());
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

    /**
     * Gives a copy of each element to the work, from the first to the last, and puts the copy back when the work
     * returns. This is how every element of a {@link dev.rjc.runtime.Columnar} class changes:
     * {@code all.each(m -> m.advance(dt))}. If the work fails, the element it had stays as it was.
     */
    public final void each(Consumer<? super T> work) {
        Objects.requireNonNull(work, "work");
        for (int index = 0; index < length; index++) {
            T element = get(index);
            work.accept(element);
            set(index, element);
        }
    }

    /**
     * Gives copies of two elements to the work and puts both back when it returns: {@code all.pair(i, j, (a, b) -> a.bounce(b))}.
     * The two are different elements: equal indexes fail with a {@link Panic}, as an overlap does in Rust's
     * {@code get_disjoint_mut}. If anything fails, both elements stay as they were.
     */
    public final void pair(int first, int second, java.util.function.BiConsumer<? super T, ? super T> work) {
        Objects.requireNonNull(work, "work");
        if (first == second) throw new Panic("a pair of elements needs two different indexes");
        T one = get(first);
        T other = get(second);
        work.accept(one, other);
        set(first, one);
        set(second, other);
    }

    // Rust's slice functions on the elements. In native code each is that function on the
    // `&mut [T]` of the array; here it is the same work through get and set. Where Rust panics,
    // these throw dev.rjc.rust.Panic, before they change an element. Indexes are Java ints; a
    // negative one is out of range, as Rust's usize of it would be.

    /** Every element becomes the value. */
    @Rust(value = "slice::fill", part = "&mut [T]", adapted = "a method of SharedArray<T>, the Java side of &mut [T] for primitives and records")
    public final void fill(T value) {
        Objects.requireNonNull(value, "element");
        writable();
        for (int index = 0; index < length; index++) set(index, value);
    }

    /** The elements in the opposite order. */
    @Rust(value = "slice::reverse", part = "&mut [T]", adapted = "a method of SharedArray<T>, the Java side of &mut [T] for primitives and records")
    public final void reverse() {
        writable();
        for (int low = 0, high = length - 1; low < high; low++, high--) exchange(low, high);
    }

    /** Exchanges two elements. */
    @Rust(value = "slice::swap", part = "&mut [T]", adapted = "int indexes; a negative one panics as an out-of-range usize does")
    public final void swap(int a, int b) {
        writable();
        if (a < 0 || a >= length || b < 0 || b >= length) throw new Panic("index out of bounds");
        exchange(a, b);
    }

    /** Moves the first mid elements to the end; the element at mid becomes the first. */
    @Rust(value = "slice::rotate_left", part = "&mut [T]", adapted = "int count")
    public final void rotateLeft(int mid) {
        writable();
        if (mid < 0 || mid > length) throw new Panic("mid > len");
        rotate(mid);
    }

    /** Moves the last k elements to the front. */
    @Rust(value = "slice::rotate_right", part = "&mut [T]", adapted = "int count")
    public final void rotateRight(int k) {
        writable();
        if (k < 0 || k > length) throw new Panic("k > len");
        rotate(length - k);
    }

    /** Copies the elements of source, which has the same length, into this array. */
    @Rust(value = "slice::copy_from_slice", part = "&mut [T]", adapted = "a method of SharedArray<T>, the Java side of &mut [T] for primitives and records; the source is another shared array")
    public final void copyFromSlice(SharedArray<T> source) {
        writable();
        if (source.length != length) throw new Panic("source slice length does not match destination slice length");
        List<T> values = new ArrayList<>(length);
        for (int index = 0; index < length; index++) values.add(source.get(index));
        for (int index = 0; index < length; index++) set(index, values.get(index));
    }

    /** Copies the elements of a view, which has the same length, into this array. */
    @Rust(value = "slice::copy_from_slice", part = "&mut [T] from &[T]", adapted = "a method of SharedArray<T>, the Java side of &mut [T] for primitives and records; the source is a view")
    public final void copyFromSlice(SharedView<T> source) {
        writable();
        if (source.length() != length) throw new Panic("source slice length does not match destination slice length");
        List<T> values = new ArrayList<>(length);
        for (int index = 0; index < length; index++) values.add(source.get(index));
        for (int index = 0; index < length; index++) set(index, values.get(index));
    }

    /** Copies the elements from start up to end to the place that begins at dest, as if through a copy. */
    @Rust(value = "slice::copy_within", part = "&mut [T]", adapted = "the range is start and end, int indexes")
    public final void copyWithin(int start, int end, int dest) {
        writable();
        if (start < 0 || start > end) throw new Panic("slice index starts after it ends");
        if (end > length) throw new Panic("range end index out of range for slice");
        if (dest < 0 || dest > length - (end - start)) throw new Panic("dest is out of bounds");
        List<T> values = new ArrayList<>(end - start);
        for (int index = start; index < end; index++) values.add(get(index));
        for (int index = 0; index < values.size(); index++) set(dest + index, values.get(index));
    }

    /**
     * Sorts the elements: numbers, chars and booleans in Rust's order (Ord), floats and doubles in
     * the total order of {@code f32::total_cmp}: -NaN, -Infinity, ..., -0.0, 0.0, ..., Infinity, NaN.
     * Elements that compare equal have the same bits, so the result does not depend on the method.
     */
    @Rust(value = {"slice::sort_unstable", "slice::sort_unstable_by"}, part = "&mut [T]",
            adapted = "floats sort by total_cmp, as Rust has no Ord for them; records have no order")
    public final void sortUnstable() {
        writable();
        java.util.Comparator<Object> order;
        if (type == Float.class) {
            order = (a, b) -> Integer.compare(total((Float) a), total((Float) b));
        } else if (type == Double.class) {
            order = (a, b) -> Long.compare(total((Double) a), total((Double) b));
        } else if (Comparable.class.isAssignableFrom(type)) {
            order = (a, b) -> {
                @SuppressWarnings("unchecked")
                var first = (Comparable<Object>) a;
                return first.compareTo(b);
            };
        } else {
            throw new UnsupportedOperationException(type.getName() + " has no order: Rust sorts a record with sort_unstable_by");
        }
        Object[] values = new Object[length];
        for (int index = 0; index < length; index++) values[index] = get(index);
        java.util.Arrays.sort(values, order);
        for (int index = 0; index < length; index++) {
            @SuppressWarnings("unchecked")
            T value = (T) values[index];
            set(index, value);
        }
    }

    /**
     * Sorts the elements by a key, such as a field of a record: {@code bodies.sortByKey(b -> b.speed())}.
     * The sort is stable: elements with equal keys keep their order. The key of each element is
     * computed once, from the first element to the last, before any element moves, so a key that
     * fails leaves the array as it was. Float and double keys sort in the total order of
     * {@link #sortUnstable}.
     */
    @Rust(value = "slice::sort_by_cached_key", part = "&mut [T]",
            adapted = "named sortByKey: Rust's sort_by_cached_key, stable, each key computed once; float keys by total_cmp")
    public final <K extends Comparable<? super K>> void sortByKey(java.util.function.Function<? super T, ? extends K> key) {
        Objects.requireNonNull(key, "key");
        writable();
        Object[] values = new Object[length];
        Object[] keys = new Object[length];
        for (int index = 0; index < length; index++) {
            values[index] = get(index);
            @SuppressWarnings("unchecked")
            T value = (T) values[index];
            keys[index] = Objects.requireNonNull(key.apply(value), "key");
        }
        Integer[] order = new Integer[length];
        for (int index = 0; index < length; index++) order[index] = index;
        // Arrays.sort of objects is stable, as Rust's sort_by_cached_key is.
        java.util.Arrays.sort(order, (a, b) -> compareKeys(keys[a], keys[b]));
        for (int index = 0; index < length; index++) {
            @SuppressWarnings("unchecked")
            T value = (T) values[order[index]];
            set(index, value);
        }
    }

    /**
     * Sorts the elements by a comparison: {@code bodies.sortBy((a, b) -> Float.compare(a.speed(), b.speed()))}.
     * The sort is stable. The elements are sorted in a copy that replaces them only when the sort
     * ends, so a comparison that fails leaves the array as it was. The comparison must be a total
     * order, as {@link java.util.Comparator} requires; for one that is not, the order is not
     * specified and the sort may throw.
     */
    @Rust(value = "slice::sort_by", part = "&mut [T]",
            adapted = "named sortBy and takes a Comparator: Rust's stable sort_by on a copy written back when the sort ends")
    @SuppressWarnings("unchecked")
    public final void sortBy(java.util.Comparator<? super T> compare) {
        Objects.requireNonNull(compare, "compare");
        writable();
        Object[] values = new Object[length];
        for (int index = 0; index < length; index++) values[index] = get(index);
        // Arrays.sort of objects is stable, as Rust's sort_by is.
        java.util.Arrays.sort(values, (a, b) -> compare.compare((T) a, (T) b));
        for (int index = 0; index < length; index++) set(index, (T) values[index]);
    }

    // Rust's functions of a read-only slice, &[T]: SharedView has them too. Equality is Java's ==
    // on the values, which is Rust's == (a NaN is in no array; -0.0 and 0.0 are equal). Order is
    // Rust's Ord, and for floats and doubles the total order of sortUnstable, so a sorted array is
    // sorted here. Records are not compared: Rust compares them with derived traits that a Java
    // record does not state.

    /** Whether an element is == the value. */
    @Rust(value = "slice::contains", part = "&[T]", adapted = "a method of SharedArray<T> and SharedView<T>, the Java side of &[T] for primitives")
    public final boolean contains(T value) {
        comparable("compared");
        Objects.requireNonNull(value, "value");
        for (int index = 0; index < length; index++) if (same(get(index), value)) return true;
        return false;
    }

    /**
     * The index of an element equal to the value in a sorted array, or, if there is none,
     * {@code -(insertion point) - 1} as {@link java.util.Arrays#binarySearch(int[], int)} gives it.
     * Where several elements are equal, the index is the one Rust's binary search finds: the
     * search is Rust's own, step by step.
     */
    @Rust(value = "slice::binary_search", part = "&[T]", adapted = "a method of SharedArray<T> and SharedView<T>, the Java side of &[T] for primitives; the result is the int of Arrays.binarySearch")
    public final int binarySearch(T value) {
        comparable("ordered");
        Objects.requireNonNull(value, "value");
        return search(element -> order(element, value));
    }

    /**
     * {@link #binarySearch} by a key, such as a field of a record, in an array sorted by that key
     * ({@link #sortByKey}): {@code bodies.binarySearchByKey(2f, b -> b.speed())}. Float and double
     * keys compare in the total order of sortByKey. Works for records. Rust's search, step by
     * step: the same index among equal keys, the same keys computed, and a key that fails throws
     * where Rust's would.
     */
    @Rust(value = "slice::binary_search_by_key", part = "&[T]", adapted = "named binarySearchByKey, the key first as in Rust; "
            + "the result is the int of Arrays.binarySearch; float keys by total_cmp")
    public final <K extends Comparable<? super K>> int binarySearchByKey(K key, java.util.function.Function<? super T, ? extends K> by) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(by, "by");
        return search(element -> compareKeys(Objects.requireNonNull(by.apply(element), "key"), key));
    }

    /** Whether each element is at most the next one. */
    @Rust(value = "slice::is_sorted", part = "&[T]", adapted = "a method of SharedArray<T> and SharedView<T>, the Java side of &[T] for primitives; floats in the total order")
    public final boolean isSorted() {
        comparable("ordered");
        for (int index = 1; index < length; index++) if (order(get(index - 1), get(index)) > 0) return false;
        return true;
    }

    /** Whether the first elements are those of the prefix. */
    @Rust(value = "slice::starts_with", part = "&[T]", adapted = "a method of SharedArray<T> and SharedView<T>, the Java side of &[T] for primitives")
    public final boolean startsWith(SharedArray<T> prefix) {
        return matches(prefix, 0);
    }

    /** Whether the first elements are those of the prefix. */
    @Rust(value = "slice::starts_with", part = "&[T] of a view", adapted = "a method of SharedArray<T> and SharedView<T>, the Java side of &[T] for primitives")
    public final boolean startsWith(SharedView<T> prefix) {
        return matches(prefix.elements(), 0);
    }

    /** Whether the last elements are those of the suffix. */
    @Rust(value = "slice::ends_with", part = "&[T]", adapted = "a method of SharedArray<T> and SharedView<T>, the Java side of &[T] for primitives")
    public final boolean endsWith(SharedArray<T> suffix) {
        return matches(suffix, -1);
    }

    /** Whether the last elements are those of the suffix. */
    @Rust(value = "slice::ends_with", part = "&[T] of a view", adapted = "a method of SharedArray<T> and SharedView<T>, the Java side of &[T] for primitives")
    public final boolean endsWith(SharedView<T> suffix) {
        return matches(suffix.elements(), -1);
    }

    /**
     * The index of the first element for which the test is false, in an array where it is true
     * for every element before those it is false for: {@code bodies.partitionPoint(b -> b.speed() < 2)}
     * on bodies sorted by speed. Rust's binary search, step by step, so the result and the elements
     * tested are Rust's also for an array that is not split that way. Works for records.
     */
    @Rust(value = "slice::partition_point", part = "&[T]", adapted = "a method of SharedArray<T> and SharedView<T>, the Java side of &[T] for primitives and records")
    public final int partitionPoint(java.util.function.Predicate<? super T> before) {
        Objects.requireNonNull(before, "before");
        int found = search(element -> before.test(element) ? -1 : 1);
        return found >= 0 ? found : -found - 1;
    }

    private interface Probe<T> {
        int compare(T element);
    }

    /** Rust 1.94.1 core::slice::binary_search_by: a loop that runs log2(length) times, no early exit. */
    private int search(Probe<T> probe) {
        int size = length;
        if (size == 0) return -1;
        int base = 0;
        while (size > 1) {
            int half = size / 2;
            int mid = base + half;
            if (probe.compare(get(mid)) <= 0) base = mid;
            size -= half;
        }
        int last = probe.compare(get(base));
        if (last == 0) return base;
        return -(base + (last < 0 ? 1 : 0)) - 1;
    }

    private boolean matches(SharedArray<T> needle, int end) {
        comparable("compared");
        if (needle.length > length) return false;
        int start = end == 0 ? 0 : length - needle.length;
        for (int index = 0; index < needle.length; index++) if (!same(get(start + index), needle.get(index))) return false;
        return true;
    }

    private void comparable(String how) {
        if (type != Boolean.class && type != Character.class && !Number.class.isAssignableFrom(type)) {
            throw new UnsupportedOperationException(type.getName() + " is not " + how + " here: Rust compares a record with derived traits");
        }
    }

    private static boolean same(Object a, Object b) {
        if (a instanceof Float) return (Float) a == ((Float) b).floatValue();
        if (a instanceof Double) return (Double) a == ((Double) b).doubleValue();
        return a.equals(b);
    }

    @SuppressWarnings("unchecked")
    private static int order(Object a, Object b) {
        return compareKeys(a, b);
    }

    @SuppressWarnings("unchecked")
    private static int compareKeys(Object a, Object b) {
        if (a instanceof Float) return Integer.compare(total((Float) a), total((Float) b));
        if (a instanceof Double) return Long.compare(total((Double) a), total((Double) b));
        return ((Comparable<Object>) a).compareTo(b);
    }

    /** The key of f32::total_cmp: the bits, with those below the sign flipped for a negative value. */
    private static int total(Float value) {
        int bits = Float.floatToRawIntBits(value);
        return bits ^ ((bits >> 31) >>> 1);
    }

    private static long total(Double value) {
        long bits = Double.doubleToRawLongBits(value);
        return bits ^ ((bits >> 63) >>> 1);
    }

    private void writable() {
        if (closed || Thread.currentThread() != owner || readable) throw unusable();
    }

    private void exchange(int a, int b) {
        T first = get(a);
        set(a, get(b));
        set(b, first);
    }

    private void rotate(int mid) {
        List<T> values = new ArrayList<>(length);
        for (int index = 0; index < length; index++) values.add(get((index + mid) % Math.max(1, length)));
        for (int index = 0; index < length; index++) set(index, values.get(index));
    }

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

    /** Fails unless this thread may use the array now: it holds it, and no part, view or scan is open. */
    final void requireHeld() {
        if (closed || Thread.currentThread() != owner) throw unusable();
    }

    /** The first elements alone, held by this thread. The rest cannot be used either until this part is closed and the array claimed. */
    final SharedArray<T> front(int count) {
        requireHeld();
        var part = part(0, count);
        open = 1;
        owner = null;
        part.claim();
        return part;
    }

    /**
     * Lets any number of threads read the array at the same time. Nothing is copied, and nobody can
     * write the array until the view is closed.
     */
    @Override
    public final SharedView<T> view() {
        if (closed || Thread.currentThread() != owner) throw unusable();
        var elements = part(0, length);
        elements.readable = true;
        var view = new SharedView<>(this, elements);
        var root = this;
        while (root.whole != null) root = root.whole;
        if (root.shared != null) root.shared.keepForReaders();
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
        @Serial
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
    @Override
    public final void release() {
        if (closed || Thread.currentThread() != owner) throw unusable();
        owner = null;
        released = 1;
    }

    /** Takes an array that was released. This thread then sees everything the earlier owners wrote. */
    @Override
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

    /** Whether the memory was given up. */
    final boolean isClosed() {
        return closed;
    }

    /** The byte offset of an element, after the checks every access makes. */
    protected final int offset(int index) {
        if (closed || Thread.currentThread() != owner && !readable) throw unusable();
        if (index < 0 || index >= length) throw JvmFaults.index(index, length);
        return index * elementBytes;
    }

    /** For the generated column class: which row of the columns holds an element, after the checks every access makes. */
    protected final int row(int index) {
        offset(index);
        return start + index;
    }

    /** Where a column begins, in bytes: the one at this index, after columns whose fields take this many bytes together. */
    protected final int column(int index, int bytesBefore) {
        return room * bytesBefore + COLUMN_SHIFT * index;
    }

    /** The address of this array's first element in a column whose field has this size. */
    final long columnAddress(int index, int bytesBefore, int fieldBytes) {
        return address + column(index, bytesBefore) + (long) start * fieldBytes;
    }

    /** Called after the last access to the memory, which is not freed before. */
    protected final void keep() {
        Java8.keep(this);
    }

    /**
     * Copies {@code count} elements from {@code from} of an array of ints into {@code into}, after the checks of an access: for
     * checks of the runtime that read many elements, one bulk copy instead of a boxed read each.
     */
    final void copyInts(int from, int[] into, int count) {
        copyInts(from, into, 0, count);
    }

    /** {@link #copyInts} into {@code into} from {@code at}. */
    final void copyInts(int from, int[] into, int at, int count) {
        if (elementBytes != 4 || type != Integer.class) throw new IllegalStateException("not an array of ints");
        if (count == 0) return;
        int base = offset(from);
        offset(from + count - 1);
        Buffer source = memory.duplicate();
        source.position(base);
        ((ByteBuffer) source).order(ByteOrder.nativeOrder()).asIntBuffer().get(into, at, count);
        keep();
    }

    /** Writes {@code count} ints from {@code from} of the source, after the checks of a write: the bulk form of set. */
    final void putInts(int from, int[] source, int at, int count) {
        if (elementBytes != 4 || type != Integer.class) throw new IllegalStateException("not an array of ints");
        if (count == 0) return;
        if (Thread.currentThread() != owner) throw unusable();
        int base = offset(from);
        offset(from + count - 1);
        Buffer target = memory.duplicate();
        target.position(base);
        ((ByteBuffer) target).order(ByteOrder.nativeOrder()).asIntBuffer().put(source, at, count);
        keep();
    }

    /** {@link #copyInts} for an array of longs. */
    final void copyLongs(int from, long[] into, int count) {
        if (elementBytes != 8 || type != Long.class) throw new IllegalStateException("not an array of longs");
        if (count == 0) return;
        int base = offset(from);
        offset(from + count - 1);
        Buffer source = memory.duplicate();
        source.position(base);
        ((ByteBuffer) source).order(ByteOrder.nativeOrder()).asLongBuffer().get(into, 0, count);
        keep();
    }

    /** For the elements of a view that ends: the reads that see this fail. */
    final void endReading() {
        closed = true;
    }

    private RuntimeException unusable() {
        if (readable) return new IllegalStateException("the shared view is closed");
        if (alone != null) return new IllegalStateException("a native call that is still running uses this shared array");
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

    /**
     * {@link #lend} for a call that may run Java code. Native code has the only reference to the elements, so until
     * {@link #returnedAlone} every use of the array is refused, also on this thread.
     */
    public static long lendAlone(SharedArray<?> array, Class<?> type, int elementBytes) {
        long address = lend(array, type, elementBytes);
        array.alone = array.owner;
        array.owner = null;
        return address;
    }

    /** Follows a {@link #lendAlone} that succeeded, on the same thread. */
    public static void returnedAlone(SharedArray<?> array) {
        array.owner = array.alone;
        array.alone = null;
        returned(array);
    }

    /** The elements as Java objects. */
    private static final class Heap<T> extends SharedArray<T> {
        private final Object[] elements;
        private final int first;
        /** For a Columnar class, whose objects change: the array keeps copies and gives copies. Else null. */
        private final Copies copies;

        Heap(Class<T> type, int length) {
            super(type, length, 1, null, 0);
            elements = new Object[length];
            copies = type.isAnnotationPresent(dev.rjc.runtime.Columnar.class) ? new Copies(type) : null;
            java.util.Arrays.fill(elements, copies != null ? copies.zero() : zero(type));
            first = 0;
        }

        private Heap(Heap<T> whole, int start, int length) {
            super(whole, start, length);
            elements = whole.elements;
            first = whole.first + start;
            copies = whole.copies;
        }

        @Override
        protected SharedArray<T> part(int start, int length) {
            return new Heap<>(this, start, length);
        }

        @Override
        @SuppressWarnings("unchecked")
        public T get(int index) {
            Object element = elements[first + offset(index)];
            return (T) (copies == null ? element : copies.of(element));
        }

        @Override
        public void set(int index, T value) {
            int at = first + offset(index);
            Objects.requireNonNull(value, "element");
            elements[at] = copies == null ? value : copies.of(value);
        }

        /** Copies objects of a class field by field, without running its constructor. The values of the fields do not change. */
        private static final class Copies {
            private final Constructor<?> blank;
            private final List<java.lang.reflect.Field> fields = new ArrayList<>();

            Copies(Class<?> type) {
                try {
                    // As deserialization makes an object; jdk.unsupported has the class since Java 9, rt.jar before.
                    Class<?> factory = Class.forName("sun.reflect.ReflectionFactory");
                    blank = (Constructor<?>) factory.getMethod("newConstructorForSerialization", Class.class, Constructor.class)
                            .invoke(factory.getMethod("getReflectionFactory").invoke(null), type, Object.class.getDeclaredConstructor());
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("cannot copy objects of " + type.getName() + " on this JVM", failure);
                }
                for (var field : type.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers())) continue;
                    field.setAccessible(true);
                    fields.add(field);
                }
            }

            Object zero() {
                return copy(null);
            }

            Object of(Object element) {
                return copy(element);
            }

            private Object copy(Object element) {
                try {
                    Object made = blank.newInstance();
                    for (var field : fields) {
                        if (element != null) field.set(made, field.get(element));
                        else if (!field.getType().isPrimitive()) field.set(made, Heap.zero(field.getType()));
                    }
                    return made;
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("cannot copy an element", failure);
                }
            }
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
