package dev.rjc.runtime.bridge;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Collections between Java and native code, as the bytes of {@link RustBytes}. The compiler generates the calls: Java code uses the
 * methods with a RustBytes, native code the first four, which java_cross.rs has in Rust.
 */
public final class Crossing {
    private static final int HASH = 0, LINKED = 1, SORTED = 2, ORDERED = 3;

    private Crossing() {}

    /** Writes a value. */
    public interface Put<T> { void put(RustBytes out, T value); }

    /** Reads a value. */
    public interface Get<T> { T get(RustBytes in); }

    /** In native code: no bytes yet. */
    public static byte[] none() { throw inNative(); }

    /** In native code: the bytes with those of a value after them. */
    public static <T> byte[] put(byte[] before, T value) { throw inNative(); }

    /** In native code: the same for whether a value is there. */
    public static byte[] there(byte[] before, boolean there) { throw inNative(); }

    /** In native code: the value that Java wrote. */
    public static <T> T given(byte[] bytes) { throw inNative(); }

    private static IllegalStateException inNative() { return new IllegalStateException("only native code calls this"); }

    public static <T> byte[] bytes(T value, Put<? super T> put) {
        RustBytes out = new RustBytes();
        put.put(out, value);
        return out.bytes();
    }

    /** Whether every change of the collection throws, as far as its class tells it. */
    private static boolean fixed(Object collection) {
        String name = collection.getClass().getName();
        return name.startsWith("java.util.ImmutableCollections$") || name.startsWith("java.util.Collections$Unmodifiable") || name.startsWith("java.util.Collections$Empty")
                || name.startsWith("java.util.Collections$Singleton") || name.equals("java.util.Collections$CopiesList");
    }

    public static <T> void putList(RustBytes out, List<T> list, Put<? super T> put) {
        out.putBoolean(fixed(list));
        putAll(out, list, put);
    }

    private static <T> void putAll(RustBytes out, Collection<T> items, Put<? super T> put) {
        out.putInt(items.size());
        for (T item : items) put.put(out, there(item));
    }

    private static <T> T there(T item) {
        if (item == null) throw new NullPointerException("a collection that native code takes holds null");
        return item;
    }

    public static <T> List<T> getList(RustBytes in, Get<? extends T> get) {
        boolean fixed = in.getBoolean();
        List<T> list = fill(in, new ArrayList<T>(), get);
        return fixed ? Collections.unmodifiableList(list) : list;
    }

    private static <T, C extends Collection<T>> C fill(RustBytes in, C into, Get<? extends T> get) {
        for (int left = in.getInt(); left > 0; left--) into.add(get.get(in));
        return into;
    }

    private static void sorted(Object order) {
        if (order != null) throw new IllegalArgumentException("a sorted collection with a Comparator of its own does not go between Java and native code");
    }

    public static <K, V> void putMap(RustBytes out, Map<K, V> map, Put<? super K> key, Put<? super V> value) {
        if (map instanceof SortedMap) sorted(((SortedMap<K, V>) map).comparator());
        out.putByte((byte) (map instanceof SortedMap ? SORTED : map.getClass() == HashMap.class ? HASH : LINKED));
        out.putBoolean(fixed(map));
        out.putInt(0);
        out.putInt(map.size());
        for (Map.Entry<K, V> entry : map.entrySet()) {
            key.put(out, there(entry.getKey()));
            value.put(out, there(entry.getValue()));
        }
    }

    public static <K, V> Map<K, V> getMap(RustBytes in, Get<? extends K> key, Get<? extends V> value) {
        int kind = in.getByte();
        boolean fixed = in.getBoolean();
        int table = in.getInt();
        if (kind == ORDERED) sorted(kind);
        // The table of the native map: the order of a HashMap depends on it.
        Map<K, V> map = kind == SORTED ? new TreeMap<K, V>() : kind == LINKED ? new LinkedHashMap<K, V>() : table == 0 ? new HashMap<K, V>() : new HashMap<K, V>(table);
        for (int left = in.getInt(); left > 0; left--) {
            K one = key.get(in);
            map.put(one, value.get(in));
        }
        return !fixed ? map : map instanceof SortedMap ? Collections.unmodifiableSortedMap((SortedMap<K, V>) map) : Collections.unmodifiableMap(map);
    }

    public static <T> void putSet(RustBytes out, Set<T> set, Put<? super T> put) {
        if (set instanceof SortedSet) sorted(((SortedSet<T>) set).comparator());
        out.putByte((byte) (set instanceof SortedSet ? SORTED : set.getClass() == HashSet.class ? HASH : LINKED));
        out.putBoolean(fixed(set));
        out.putInt(0);
        putAll(out, set, put);
    }

    public static <T> Set<T> getSet(RustBytes in, Get<? extends T> get) {
        int kind = in.getByte();
        boolean fixed = in.getBoolean();
        int table = in.getInt();
        if (kind == ORDERED) sorted(kind);
        Set<T> set = fill(in, kind == SORTED ? new TreeSet<T>() : kind == LINKED ? new LinkedHashSet<T>() : table == 0 ? new HashSet<T>() : new HashSet<T>(table), get);
        return !fixed ? set : set instanceof SortedSet ? Collections.unmodifiableSortedSet((SortedSet<T>) set) : Collections.unmodifiableSet(set);
    }

    /** 0: an ArrayDeque, 1: a LinkedList, 2: a PriorityQueue in the natural order. */
    public static <T> void putQueue(RustBytes out, Queue<T> queue, Put<? super T> put) {
        if (queue instanceof PriorityQueue) sorted(((PriorityQueue<T>) queue).comparator());
        out.putByte((byte) (queue instanceof PriorityQueue ? 2 : queue instanceof LinkedList ? 1 : 0));
        putAll(out, queue, put);
    }

    public static <T> Queue<T> getQueue(RustBytes in, Get<? extends T> get) {
        int kind = in.getByte();
        if (kind == ORDERED) sorted(kind);
        // The elements of a heap come in its order, in which adding moves none.
        return kind == 2 ? fill(in, new PriorityQueue<T>(), get) : kind == 1 ? fill(in, new LinkedList<T>(), get) : fill(in, new ArrayDeque<T>(), get);
    }

    /** An element of an array, or a result, that may be null. */
    public static <T> void putMaybe(RustBytes out, T value, Put<? super T> put) {
        out.putBoolean(value != null);
        if (value != null) put.put(out, value);
    }

    public static <T> T getMaybe(RustBytes in, Get<? extends T> get) {
        return in.getBoolean() ? get.get(in) : null;
    }

    /** An enum is its ordinal + 1, and null 0. */
    public static <E> E constant(RustBytes in, E[] constants) {
        int at = in.getInt();
        return at == 0 ? null : constants[at - 1];
    }

    public static <T> void putArray(RustBytes out, T[] items, Put<? super T> put) {
        out.putInt(items.length);
        for (T item : items) put.put(out, item);
    }

    public static <T> T[] getArray(RustBytes in, T[] none, Get<? extends T> get) {
        return fill(in, new ArrayList<T>(), get).toArray(none);
    }

    /**
     * Native code changed its copy of a collection or an array that Java gave it: makes the same changes here. What did not change
     * is not written, and a collection or an array inside stays the one that it was.
     */
    @SuppressWarnings("unchecked")
    public static void again(Object given, Object now) {
        if (given instanceof Object[]) {
            Object[] to = (Object[]) given, from = (Object[]) now;
            for (int index = 0; index < to.length; index++) if (!inside(to[index], from[index])) to[index] = from[index];
        } else if (given instanceof Map) {
            Map<Object, Object> to = (Map<Object, Object>) given, from = (Map<Object, Object>) now;
            if (to.equals(from)) return;
            if (!to.keySet().equals(from.keySet())) to.keySet().retainAll(from.keySet());
            for (Map.Entry<Object, Object> entry : from.entrySet()) if (!inside(to.get(entry.getKey()), entry.getValue())) to.put(entry.getKey(), entry.getValue());
        } else if (given instanceof List && ((List<?>) given).size() == ((List<?>) now).size()) {
            List<Object> to = (List<Object>) given, from = (List<Object>) now;
            for (int index = 0; index < to.size(); index++) if (!inside(to.get(index), from.get(index))) to.set(index, from.get(index));
        } else if (given instanceof Collection) {
            Collection<Object> to = (Collection<Object>) given, from = (Collection<Object>) now;
            if (given instanceof Set ? to.equals(from) : new ArrayList<Object>(to).equals(new ArrayList<Object>(from))) return;
            to.clear();
            to.addAll(from);
        } else {
            System.arraycopy(now, 0, given, 0, java.lang.reflect.Array.getLength(now));
        }
    }

    /** Whether nothing is left to do for a value inside of another one. */
    private static boolean inside(Object given, Object now) {
        if (given == null || now == null) return given == now;
        boolean arrays = given.getClass().isArray() && now.getClass().isArray() && java.lang.reflect.Array.getLength(given) == java.lang.reflect.Array.getLength(now);
        if (arrays || given instanceof Collection && now instanceof Collection || given instanceof Map && now instanceof Map) {
            again(given, now);
            return true;
        }
        return given.equals(now);
    }
}
