package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.NativeSignature;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The JNI boundary of a native JAR, for JVMs without the foreign-function API (Java 21 and
 * lower). Each exported function of the library gets one JNI function that calls it, and the
 * binding class declares the matching {@code native} method. The exported functions, the fault
 * values and the classes the JVM sees are those of the foreign-function boundary.
 *
 * <p>The JNI function table is used by index, as the JNI specification fixes it: FindClass 6,
 * ThrowNew 14, GetPrimitiveArrayCritical 222, ReleasePrimitiveArrayCritical 223 (OpenJDK jni.h,
 * struct JNINativeInterface_).
 */
final class JniBoundary {
    /** The class-file version of a JNI native JAR. */
    static final int RELEASE = 21;

    private JniBoundary() {}

    /**
     * One exported function: its JNI method name, the Rust function it calls, and its shape.
     * slices has one entry per parameter of the exported function, null where it is not a slice.
     */
    private record Export(String method, String symbol, boolean checked, String carrier,
                          List<RustRegionSource.SliceParameter> slices) {
        Export(String method, String symbol, int arity, boolean checked, String carrier) {
            this(method, symbol, checked, carrier, java.util.Collections.nCopies(arity, null));
        }

        boolean hasSlices() {
            return slices.stream().anyMatch(java.util.Objects::nonNull);
        }
    }

    private static List<Export> exports(List<RustKernelEmitter.Binding> bindings) {
        var exports = new ArrayList<Export>();
        exports.add(new Export("abi", NativeSignature.ABI_VERSION_EXPORT, 0, false, "i64"));
        for (var method : bindings) {
            if (method.signature() == NativeSignature.TWO_INTS) {
                // Two int values in, one out, without a fault: passed as they are.
                exports.add(new Export(method.name(), method.signature().symbol(method.name()), 2, false, "i32"));
                continue;
            }
            if (method.signature() != NativeSignature.SCALAR && method.signature() != NativeSignature.CHECKED_SCALAR) {
                throw new IllegalArgumentException(method.name() + ": the JNI boundary passes primitives, slices and native objects; "
                        + "this kind of array parameter is not available on it yet. Build with the foreign-function boundary "
                        + "(Java 22 and later).");
            }
            boolean checked = method.signature() == NativeSignature.CHECKED_SCALAR;
            String symbol = method.signature().symbol(method.name());
            if (RustRegionSource.hasSlices(method.scalar())) {
                exports.add(new Export(method.name(), symbol, checked, "i64",
                        method.scalar().parameters().stream().map(RustRegionSource.SliceParameter::of).toList()));
                continue;
            }
            exports.add(new Export(method.name(), symbol,
                    method.scalar().parameters().size() + (method.role().equals("method") ? 1 : 0), checked, "i64"));
            if (method.role().equals("new")) {
                String close = method.name().substring(0, method.name().length() - 3) + "close";
                exports.add(new Export(close, NativeSignature.SCALAR.symbol(close), 1, false, "i64"));
            }
        }
        return exports;
    }

    /** The JNI name of a class or method name: `_` is the separator, so it is escaped. */
    static String mangle(String name) {
        var mangled = new StringBuilder();
        for (char character : name.toCharArray()) {
            if (character == '.') mangled.append('_');
            else if (character == '_') mangled.append("_1");
            else if (character < 128 && Character.isLetterOrDigit(character)) mangled.append(character);
            else mangled.append(String.format("_0%04x", (int) character));
        }
        return mangled.toString();
    }

    /** The Rust source appended to the library: one JNI function per exported function. */
    static String rust(String packageName, String binding, List<RustKernelEmitter.Binding> bindings) {
        var exports = exports(bindings);
        var code = new StringBuilder("""

                // JNI boundary. Each function below is what a `native` method of the binding class calls;
                // it calls the exported function of the same name and turns a fault into a Java exception.
                #[allow(dead_code)]
                type RjcJniEnv = *mut *const [*const core::ffi::c_void; 229];
                """);
        if (exports.stream().anyMatch(Export::checked)) {
            code.append("""

                    // Safety: env is the JNI environment the JVM passed to the native method that is running.
                    // Entries 6 and 14 of its table are FindClass and ThrowNew (JNI specification).
                    unsafe fn __rjc_jni_throw(env: RjcJniEnv, class: &str, message: String) {
                        let find: unsafe extern "system" fn(RjcJniEnv, *const core::ffi::c_char) -> *mut core::ffi::c_void =
                            unsafe { core::mem::transmute((**env)[6]) };
                        let throw: unsafe extern "system" fn(RjcJniEnv, *mut core::ffi::c_void, *const core::ffi::c_char) -> i32 =
                            unsafe { core::mem::transmute((**env)[14]) };
                        let class = std::ffi::CString::new(class).unwrap_or_default();
                        let message = std::ffi::CString::new(message).unwrap_or_default();
                        // When the class is not found, the JVM has already made NoClassDefFoundError pending.
                        let found = unsafe { find(env, class.as_ptr()) };
                        if !found.is_null() {
                            unsafe { throw(env, found, message.as_ptr()) };
                        }
                    }

                    // The exception class and message match what the JVM produces for the same Java operation.
                    unsafe fn __rjc_jni_result(env: RjcJniEnv, result: RjcResult) -> i64 {
                        if result.status == %d {
                            return result.value;
                        }
                        let (class, message) = match result.status {
                            %d => ("java/lang/ArithmeticException", String::from("/ by zero")),
                            %d => ("java/lang/ArrayIndexOutOfBoundsException", format!("Index {} out of bounds for length {}",
                                result.value as i32, ((result.value as u64) >> 32) as i32)),
                            %d => ("java/lang/NegativeArraySizeException", result.value.to_string()),
                            %d => ("java/lang/OutOfMemoryError", if result.value < 0 {
                                String::from("RJC native allocation failed")
                            } else {
                                format!("RJC native allocation failed for {} bytes", result.value)
                            }),
                            %d => ("dev/rjc/rust/Panic", String::from("a Rust library function panicked in native code")),
                            other => ("java/lang/IllegalStateException", format!("unknown RJC native result status {other}")),
                        };
                        unsafe { __rjc_jni_throw(env, class, message) };
                        0
                    }
                    """.formatted(NativeSignature.STATUS_OK, NativeSignature.STATUS_DIVIDE_BY_ZERO,
                    NativeSignature.STATUS_INDEX_OUT_OF_BOUNDS, NativeSignature.STATUS_NEGATIVE_ARRAY_SIZE,
                    NativeSignature.STATUS_OUT_OF_MEMORY, NativeSignature.STATUS_PANIC));
        }
        if (exports.stream().anyMatch(Export::hasSlices)) {
            code.append("""

                    // The elements of a Java array of primitives, in place, until __rjc_jni_unpin. Between the two
                    // the thread makes no other JNI call and does not block (JNI specification, entries 222 and
                    // 223: GetPrimitiveArrayCritical, ReleasePrimitiveArrayCritical). Null when the JVM cannot
                    // give them; an exception is then pending.
                    // Safety: env as above; array is a live reference to an array of primitives.
                    unsafe fn __rjc_jni_pin(env: RjcJniEnv, array: *mut core::ffi::c_void) -> *mut core::ffi::c_void {
                        let get: unsafe extern "system" fn(RjcJniEnv, *mut core::ffi::c_void, *mut u8) -> *mut core::ffi::c_void =
                            unsafe { core::mem::transmute((**env)[222]) };
                        unsafe { get(env, array, core::ptr::null_mut()) }
                    }

                    // Safety: elements is what __rjc_jni_pin returned for this array. keep is false for an array
                    // that was only read (mode JNI_ABORT).
                    unsafe fn __rjc_jni_unpin(env: RjcJniEnv, array: *mut core::ffi::c_void, elements: *mut core::ffi::c_void, keep: bool) {
                        let release: unsafe extern "system" fn(RjcJniEnv, *mut core::ffi::c_void, *mut core::ffi::c_void, i32) =
                            unsafe { core::mem::transmute((**env)[223]) };
                        unsafe { release(env, array, elements, if keep { 0 } else { 2 }) };
                    }
                    """);
        }
        String owner = "Java_" + mangle(packageName.isEmpty() ? binding : packageName + "." + binding) + "_";
        for (var export : exports) {
            String name = owner + mangle("n_" + export.method());
            if (export.hasSlices()) {
                code.append(sliceFunction(name, export));
                continue;
            }
            int arity = export.slices().size();
            String passed = IntStream.range(0, arity).mapToObj(index -> "a" + index).collect(Collectors.joining(", "));
            String call = "unsafe { " + export.symbol() + "(" + passed + ") }";
            code.append("\n// Safety: called by the JVM as the native method `n_").append(export.method())
                    .append("`, with the arguments its binding passes to the exported function.\n")
                    .append("#[no_mangle]\n#[allow(unused_variables, unused_unsafe)]\npub unsafe extern \"system\" fn ")
                    .append(name).append("(env: RjcJniEnv, class: *mut core::ffi::c_void")
                    .append(IntStream.range(0, arity).mapToObj(index -> ", a" + index + ": " + export.carrier()).collect(Collectors.joining()))
                    .append(") -> ").append(export.carrier()).append(" {\n    ")
                    .append(export.checked() ? "unsafe { __rjc_jni_result(env, " + call + ") }" : call).append("\n}\n");
        }
        return code.toString();
    }

    /**
     * The JNI function of an exported function with slice parameters. With lend the Java arrays
     * are used in place for the whole call; otherwise each is copied to native memory first and a
     * writable one is copied back, so that the arrays are held only while they are copied.
     */
    private static String sliceFunction(String name, Export export) {
        var parameters = new StringBuilder();
        var prepare = new StringBuilder();
        var copyIn = new StringBuilder();
        var pinAll = new StringBuilder();
        var failed = new ArrayList<String>();
        var unpinAll = new StringBuilder();
        var copyOut = new StringBuilder();
        var passed = new ArrayList<String>();
        for (int index = 0; index < export.slices().size(); index++) {
            var slice = export.slices().get(index);
            if (slice == null) {
                parameters.append(", a").append(index).append(": i64");
                passed.add("a" + index);
                continue;
            }
            String type = slice.element();
            parameters.append(", array").append(index).append(": *mut core::ffi::c_void, offset").append(index)
                    .append(": i64, len").append(index).append(": i64");
            // A slice of no elements is passed without an address; the exported function does not use it.
            prepare.append("        let mut copy").append(index).append(": Vec<").append(type).append("> = Vec::new();\n")
                    .append("        let mut pin").append(index).append(": *mut core::ffi::c_void = core::ptr::null_mut();\n");
            copyIn.append("            if len").append(index).append(" > 0 {\n")
                    .append("                let elements = __rjc_jni_pin(env, array").append(index).append(");\n")
                    .append("                if elements.is_null() { return 0; }\n")
                    .append("                copy").append(index).append(".extend_from_slice(core::slice::from_raw_parts((elements as *const ")
                    .append(type).append(").add(offset").append(index).append(" as usize), len").append(index).append(" as usize));\n")
                    .append("                __rjc_jni_unpin(env, array").append(index).append(", elements, false);\n            }\n");
            pinAll.append("            if len").append(index).append(" > 0 { pin").append(index).append(" = __rjc_jni_pin(env, array")
                    .append(index).append("); }\n");
            failed.add("len" + index + " > 0 && pin" + index + ".is_null()");
            unpinAll.insert(0, "            if !pin" + index + ".is_null() { __rjc_jni_unpin(env, array" + index + ", pin" + index
                    + ", " + slice.mutable() + "); }\n");
            if (slice.mutable()) {
                copyOut.append("            if len").append(index).append(" > 0 {\n")
                        .append("                let elements = __rjc_jni_pin(env, array").append(index).append(");\n")
                        .append("                if !elements.is_null() {\n")
                        .append("                    core::ptr::copy_nonoverlapping(copy").append(index).append(".as_ptr(), (elements as *mut ")
                        .append(type).append(").add(offset").append(index).append(" as usize), len").append(index).append(" as usize);\n")
                        .append("                    __rjc_jni_unpin(env, array").append(index).append(", elements, true);\n")
                        .append("                }\n            }\n");
            }
            passed.add("if lend != 0 && len" + index + " > 0 { (pin" + index + " as *mut " + type + ").add(offset" + index
                    + " as usize) } else { copy" + index + ".as_mut_ptr() }");
            passed.add("len" + index);
        }
        String unpinned = unpinAll.toString();
        return "\n// Safety: called by the JVM as a native method. Its binding has checked that every array is\n"
                + "// not null, that offset and length lie inside it, and that a writable slice overlaps no other.\n"
                + "#[no_mangle]\n#[allow(unused_variables, unused_mut, unused_unsafe)]\npub unsafe extern \"system\" fn " + name
                + "(env: RjcJniEnv, class: *mut core::ffi::c_void, lend: i64" + parameters + ") -> i64 {\n    unsafe {\n"
                + prepare
                + "        if lend == 0 {\n" + copyIn + "        } else {\n" + pinAll
                + "            if " + String.join(" || ", failed) + " {\n" + unpinned.replace("            if", "                if")
                        .replaceAll(", (true|false)\\); }", ", false); }")
                + "                return 0;\n            }\n        }\n"
                + "        let result = " + export.symbol() + "(" + String.join(", ", passed) + ");\n"
                // Nothing of JNI is called while arrays are held: the fault becomes an exception after.
                + "        if lend == 0 {\n" + copyOut + "        } else {\n" + unpinned + "        }\n"
                + "        " + (export.checked() ? "__rjc_jni_result(env, result)" : "result") + "\n    }\n}\n";
    }

    /** The binding class: it loads the library and declares one `native` method per exported function. */
    static String bindings(RustKernelEmitter.Translation translation, String name) {
        exports(translation.bindings());
        var code = new StringBuilder();
        if (!translation.packageName().isEmpty()) code.append("package ").append(translation.packageName()).append(";\n");
        String runtime = dev.rjc.runtime.JniNative.class.getCanonicalName();
        String rules = dev.rjc.runtime.SliceRules.class.getCanonicalName();
        code.append("final class ").append(name).append(" {\n")
                .append("  static {\n    java.lang.System.load(").append(runtime).append(".extract(").append(name).append(".class));\n")
                .append("    ").append(runtime).append(".requireAbi(n_abi(), ").append(NativeSignature.ABI_VERSION).append("L);\n  }\n")
                .append("  private static native long n_abi();\n");
        for (var method : translation.bindings()) {
            if (method.signature() == NativeSignature.TWO_INTS) {
                code.append("  private static native int n_").append(method.name()).append("(int a0, int a1);\n")
                        .append("  static int call_").append(method.name()).append("(int a, int b) { return n_").append(method.name())
                        .append("(a, b); }\n");
                continue;
            }
            var parameters = method.scalar().parameters();
            var result = method.scalar().result() instanceof Primitive primitive ? primitive : null;
            boolean constructor = method.role().equals("new");
            String returned = constructor ? "long" : result == null ? "void" : result.javaType;
            String finish = constructor ? "return bits; " : result == null ? "" : "return " + NativeJarPackager.fromBits(result) + "; ";
            if (RustRegionSource.hasSlices(method.scalar())) {
                // A method of a native object has the address of the object before its own parameters.
                int leading = parameters.size() - method.arguments().size();
                var natives = new ArrayList<String>(List.of("long lend"));
                var declared = new ArrayList<String>();
                var passed = new ArrayList<String>();
                var checks = new StringBuilder();
                var lengths = new ArrayList<String>();
                var slices = new java.util.TreeMap<Integer, RustRegionSource.SliceParameter>();
                for (int index = 0; index < parameters.size(); index++) {
                    var slice = RustRegionSource.SliceParameter.of(parameters.get(index));
                    declared.add(method.javaTypes().get(index) + " arg" + index);
                    if (slice == null) {
                        natives.add("long a" + index);
                        passed.add(NativeJarPackager.toBits((Primitive) parameters.get(index), "arg" + index));
                        continue;
                    }
                    slices.put(index, slice);
                    natives.add("java.lang.Object array" + index + ", long offset" + index + ", long len" + index);
                    passed.add("arg" + index + ".data, arg" + index + ".offset, arg" + index + ".length");
                    lengths.add(rules + ".borrows(arg" + index + ".length)");
                    checks.append("    java.util.Objects.requireNonNull(arg").append(index).append(", \"")
                            .append(method.arguments().get(index - leading)).append("\");\n")
                            .append("    java.util.Objects.checkFromIndexSize(arg").append(index).append(".offset, arg").append(index)
                            .append(".length, arg").append(index).append(".data.length);\n");
                }
                // Rust's rule for a slice that may be written: nothing else refers to its elements.
                for (int first : slices.keySet()) {
                    for (int second : slices.tailMap(first, false).keySet()) {
                        if (!slices.get(first).mutable() && !slices.get(second).mutable()) continue;
                        checks.append("    ").append(rules).append(".exclusive(arg").append(first).append(".data, arg").append(first)
                                .append(".offset, arg").append(first).append(".length, arg").append(second).append(".data, arg")
                                .append(second).append(".offset, arg").append(second).append(".length);\n");
                    }
                }
                code.append("  private static native long n_").append(method.name()).append("(").append(String.join(", ", natives)).append(");\n")
                        .append("  static ").append(returned).append(" call_").append(method.name()).append("(")
                        .append(String.join(", ", declared)).append(") {\n").append(checks)
                        .append("    long bits = n_").append(method.name()).append("(").append(String.join(" && ", lengths))
                        .append(" ? 1L : 0L, ").append(String.join(", ", passed)).append(");\n    ").append(finish).append("\n  }\n");
                continue;
            }
            boolean receiver = method.role().equals("method");
            var declared = new ArrayList<String>();
            var passed = new ArrayList<String>();
            if (receiver) {
                declared.add("long handle");
                passed.add("handle");
            }
            for (int index = 0; index < parameters.size(); index++) {
                var type = (Primitive) parameters.get(index);
                declared.add((method.role().isEmpty() ? type.javaType : method.javaTypes().get(index)) + " arg" + index);
                passed.add(NativeJarPackager.toBits(type, "arg" + index));
            }
            int arity = parameters.size() + (receiver ? 1 : 0);
            code.append("  private static native long n_").append(method.name()).append("(")
                    .append(IntStream.range(0, arity).mapToObj(index -> "long a" + index).collect(Collectors.joining(", "))).append(");\n");
            code.append("  static ").append(returned).append(" call_")
                    .append(method.name()).append("(").append(String.join(", ", declared)).append(") { long bits = n_")
                    .append(method.name()).append("(").append(String.join(", ", passed)).append("); ").append(finish).append("}\n");
            if (constructor) {
                String close = method.name().substring(0, method.name().length() - 3) + "close";
                code.append("  private static native long n_").append(close).append("(long a0);\n")
                        .append("  static void call_").append(close).append("(long handle) { n_").append(close).append("(handle); }\n");
            }
        }
        return code.append("}\n").toString();
    }
}
