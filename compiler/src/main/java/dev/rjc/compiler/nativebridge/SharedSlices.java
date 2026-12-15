package dev.rjc.compiler.nativebridge;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The methods of {@code dev.rjc.runtime.SharedArray} that are Rust's slice functions: in native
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

    static {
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
    }

    /** The row of a Java method for elements of this kind: "f32", "f64" or any other. */
    static Method find(String java, String elements) {
        for (var method : METHODS.values()) {
            if (!method.java().equals(java)) continue;
            if (java.equals("sortUnstable")) {
                String wanted = elements.equals("f32") || elements.equals("f64") ? "__rjc_shared_sort_" + elements : "__rjc_shared_sort";
                if (!method.rustName().equals(wanted)) continue;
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
