package dev.rjc.compiler.nativebridge;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The methods of {@code dev.rjc.runtime.bridge.SharedArray} that are Rust's slice functions: in native
 * code each calls the function on the {@code &mut [T]} of the array. One row per Java method: its
 * Rust function, whether it may panic (the call is then checked, and the panic becomes
 * {@code dev.rjc.rust.Panic}), and the Rust source. The JVM side, with the same panics, is in
 * SharedArray.
 */
final class SharedSlices {
    private SharedSlices() {}

    record Method(String java, String rustName, boolean panics, String rustSource) {}

    private static final Map<String, Method> METHODS = new LinkedHashMap<>();

    private static void add(String java, String rustName, boolean panics, String body) {
        METHODS.put(rustName, new Method(java, rustName, panics, "\n#[allow(dead_code)]\n#[inline]\n" + body + "\n"));
    }

    /** The functions of a read-only slice: a view has them too. */
    private static final java.util.Set<String> READ_ONLY = java.util.Set.of("contains", "binarySearch", "binarySearchByKey", "isSorted",
            "startsWith", "endsWith", "partitionPoint");

    static boolean readOnly(String java) {
        return READ_ONLY.contains(java);
    }

    static {
        // &[T]. Equality is Rust's ==, which is Java's ==; order is Ord, and total_cmp for floats, as
        // sortUnstable sorts. binary_search's result becomes the int of Arrays.binarySearch.
        add("contains", "__rjc_shared_contains", false,
                "fn __rjc_shared_contains<T: PartialEq>(a: &[T], value: T) -> bool {\n    a.contains(&value)\n}");
        String found = " {\n        Ok(index) => index as i32,\n        Err(index) => -(index as i32) - 1,\n    }\n}";
        add("binarySearch", "__rjc_shared_binary_search", false,
                "fn __rjc_shared_binary_search<T: Ord>(a: &[T], value: T) -> i32 {\n    match a.binary_search(&value)" + found);
        add("binarySearch", "__rjc_shared_binary_search_f32", false,
                "fn __rjc_shared_binary_search_f32(a: &[f32], value: f32) -> i32 {\n    match a.binary_search_by(|x| x.total_cmp(&value))" + found);
        add("binarySearch", "__rjc_shared_binary_search_f64", false,
                "fn __rjc_shared_binary_search_f64(a: &[f64], value: f64) -> i32 {\n    match a.binary_search_by(|x| x.total_cmp(&value))" + found);
        // By a key that the closure computes; it may fail (a checked call). Float keys by total_cmp.
        String keyFound = " {\n        Ok(index) => index as i32,\n        Err(index) => -(index as i32) - 1,\n    })\n}";
        add("binarySearchByKey", "__rjc_shared_binary_search_by_key", true,
                "fn __rjc_shared_binary_search_by_key<T: Copy, K: Ord, F: FnMut(T) -> K>(a: &[T], key: K, mut by: F) -> Result<i32, JavaFault> {\n"
                        + "    __rjc_catch(move || match a.binary_search_by_key(&key, |x| by(*x))" + keyFound);
        add("binarySearchByKey", "__rjc_shared_binary_search_by_key_f32", true,
                "fn __rjc_shared_binary_search_by_key_f32<T: Copy, F: FnMut(T) -> f32>(a: &[T], key: f32, mut by: F) -> Result<i32, JavaFault> {\n"
                        + "    __rjc_catch(move || match a.binary_search_by(|x| by(*x).total_cmp(&key))" + keyFound);
        add("binarySearchByKey", "__rjc_shared_binary_search_by_key_f64", true,
                "fn __rjc_shared_binary_search_by_key_f64<T: Copy, F: FnMut(T) -> f64>(a: &[T], key: f64, mut by: F) -> Result<i32, JavaFault> {\n"
                        + "    __rjc_catch(move || match a.binary_search_by(|x| by(*x).total_cmp(&key))" + keyFound);
        add("isSorted", "__rjc_shared_is_sorted", false,
                "fn __rjc_shared_is_sorted<T: Ord>(a: &[T]) -> bool {\n    a.is_sorted()\n}");
        add("isSorted", "__rjc_shared_is_sorted_f32", false,
                "fn __rjc_shared_is_sorted_f32(a: &[f32]) -> bool {\n    a.is_sorted_by(|x, y| x.total_cmp(y).is_le())\n}");
        add("isSorted", "__rjc_shared_is_sorted_f64", false,
                "fn __rjc_shared_is_sorted_f64(a: &[f64]) -> bool {\n    a.is_sorted_by(|x, y| x.total_cmp(y).is_le())\n}");
        add("startsWith", "__rjc_shared_starts_with", false,
                "fn __rjc_shared_starts_with<T: PartialEq>(a: &[T], prefix: &[T]) -> bool {\n    a.starts_with(prefix)\n}");
        add("endsWith", "__rjc_shared_ends_with", false,
                "fn __rjc_shared_ends_with<T: PartialEq>(a: &[T], suffix: &[T]) -> bool {\n    a.ends_with(suffix)\n}");
        // The test may fail (a checked call); nothing is changed.
        add("partitionPoint", "__rjc_shared_partition_point", true,
                "fn __rjc_shared_partition_point<T: Copy, F: FnMut(T) -> bool>(a: &[T], mut before: F) -> Result<i32, JavaFault> {\n"
                        + "    __rjc_catch(move || a.partition_point(|x| before(*x)) as i32)\n}");

        add("fill", "__rjc_shared_fill", false,
                "fn __rjc_shared_fill<T: Copy>(a: &mut [T], value: T) {\n    a.fill(value)\n}");
        add("reverse", "__rjc_shared_reverse", false,
                "fn __rjc_shared_reverse<T>(a: &mut [T]) {\n    a.reverse()\n}");
        // A negative Java int becomes a usize above every length, so Rust panics as for any index out of range.
        add("swap", "__rjc_shared_swap", true,
                "fn __rjc_shared_swap<T>(a: &mut [T], i: i32, j: i32) -> Result<(), JavaFault> {\n"
                        + "    __rjc_catch(move || a.swap(i as usize, j as usize))\n}");
        add("rotateLeft", "__rjc_shared_rotate_left", true,
                "fn __rjc_shared_rotate_left<T>(a: &mut [T], mid: i32) -> Result<(), JavaFault> {\n"
                        + "    __rjc_catch(move || a.rotate_left(mid as usize))\n}");
        add("rotateRight", "__rjc_shared_rotate_right", true,
                "fn __rjc_shared_rotate_right<T>(a: &mut [T], k: i32) -> Result<(), JavaFault> {\n"
                        + "    __rjc_catch(move || a.rotate_right(k as usize))\n}");
        add("copyFromSlice", "__rjc_shared_copy_from_slice", true,
                "fn __rjc_shared_copy_from_slice<T: Copy>(a: &mut [T], source: &[T]) -> Result<(), JavaFault> {\n"
                        + "    __rjc_catch(move || a.copy_from_slice(source))\n}");
        add("copyWithin", "__rjc_shared_copy_within", true,
                "fn __rjc_shared_copy_within<T: Copy>(a: &mut [T], start: i32, end: i32, dest: i32) -> Result<(), JavaFault> {\n"
                        + "    __rjc_catch(move || a.copy_within(start as usize..end as usize, dest as usize))\n}");
        add("sortUnstable", "__rjc_shared_sort", false,
                "fn __rjc_shared_sort<T: Ord>(a: &mut [T]) {\n    a.sort_unstable()\n}");
        add("sortUnstable", "__rjc_shared_sort_f32", false,
                "fn __rjc_shared_sort_f32(a: &mut [f32]) {\n    a.sort_unstable_by(f32::total_cmp)\n}");
        add("sortUnstable", "__rjc_shared_sort_f64", false,
                "fn __rjc_shared_sort_f64(a: &mut [f64]) {\n    a.sort_unstable_by(f64::total_cmp)\n}");
        // Stable, as Java's sort of objects. The copy replaces the slice only when the sort ends: a
        // comparison that fails leaves it as it was, as on the JVM. Rust may panic for a comparison
        // that is not a total order; Java may throw or not there (its contract leaves it open).
        add("sortBy", "__rjc_shared_sort_by", true,
                "fn __rjc_shared_sort_by<T: Copy, F: FnMut(T, T) -> i32>(a: &mut [T], mut compare: F) -> Result<(), JavaFault> {\n"
                        + "    __rjc_catch(move || { let mut sorted = a.to_vec(); sorted.sort_by(|x, y| compare(*x, *y).cmp(&0)); a.copy_from_slice(&sorted); })\n}");
        // Stable, each key computed once and in order before anything moves: the same result, and the
        // same array after a key that fails, as the JVM side. A float key becomes the integer that
        // f32::total_cmp compares. The key may fail (a checked call), and the Vec of keys allocates.
        add("sortByKey", "__rjc_shared_sort_by_key", true,
                "fn __rjc_shared_sort_by_key<T: Copy, K: Ord, F: FnMut(T) -> K>(a: &mut [T], mut key: F) -> Result<(), JavaFault> {\n"
                        + "    __rjc_catch(move || a.sort_by_cached_key(|x| key(*x)))\n}");
        add("sortByKey", "__rjc_shared_sort_by_key_f32", true,
                "fn __rjc_shared_sort_by_key_f32<T: Copy, F: FnMut(T) -> f32>(a: &mut [T], mut key: F) -> Result<(), JavaFault> {\n"
                        + "    __rjc_catch(move || a.sort_by_cached_key(|x| { let bits = key(*x).to_bits() as i32; bits ^ ((((bits >> 31) as u32) >> 1) as i32) }))\n}");
        add("sortByKey", "__rjc_shared_sort_by_key_f64", true,
                "fn __rjc_shared_sort_by_key_f64<T: Copy, F: FnMut(T) -> f64>(a: &mut [T], mut key: F) -> Result<(), JavaFault> {\n"
                        + "    __rjc_catch(move || a.sort_by_cached_key(|x| { let bits = key(*x).to_bits() as i64; bits ^ ((((bits >> 63) as u64) >> 1) as i64) }))\n}");
    }

    /** The row of a Java method for elements (for sortByKey: keys) of this kind: "f32", "f64" or any other. */
    static Method find(String java, String elements) {
        for (var method : METHODS.values()) {
            if (!method.java().equals(java)) continue;
            // A row for floats or doubles where there is one (its name ends with _f32 or _f64).
            boolean floats = elements.equals("f32") || elements.equals("f64");
            if (floats && METHODS.containsKey(method.rustName() + "_" + elements)) continue;
            if (method.rustName().endsWith("_f32") || method.rustName().endsWith("_f64")) {
                if (!method.rustName().endsWith("_" + elements)) continue;
            }
            return method;
        }
        return null;
    }

    /** The Java methods, for a message. */
    static String names() {
        return String.join(", ", METHODS.values().stream().map(Method::java).distinct().toList());
    }

    /** Adds the functions that the generated Rust calls. */
    static void write(StringBuilder generated, Collection<String> called) {
        for (var method : METHODS.values()) {
            if (called.contains(method.rustName())) generated.append(method.rustSource());
        }
    }
}
