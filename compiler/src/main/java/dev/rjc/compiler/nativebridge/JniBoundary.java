package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeSignature;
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
 * ThrowNew 14, RegisterNatives 215, GetPrimitiveArrayCritical 222, ReleasePrimitiveArrayCritical
 * 223 (OpenJDK jni.h, struct JNINativeInterface_).
 *
 * <p>An x86-64 JAR carries two libraries, as on the other boundary. The JVM finds a native method
 * in the first loaded library that has it, which is the baseline one. The library built for
 * x86-64-v3 therefore has one function more, {@code n___rjc_adopt}, which gives the JVM its own
 * functions for the binding class (RegisterNatives); the binding class calls it after it loaded
 * that library, and then requires that {@code n___rjc_built} answers from it.
 */
final class JniBoundary {
    /** The Java release of a JNI native JAR unless the build names another. */
    static final int RELEASE = 21;
    /** The Java releases a JNI native JAR can be built for. The runtime classes it carries are compiled for the lowest. */
    static final List<Integer> RELEASES = List.of(8, 11, 17, 21);
    /** The lowest release javac compiles the sources of a native JAR for; below it the class files are rewritten. */
    static final int COMPILED_RELEASE = 17;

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

        /** The JNI descriptor of the native method, as the JNI function takes its arguments. */
        String descriptor() {
            String carried = carrier.equals("i32") ? "I" : "J";
            if (!hasSlices()) return "(" + carried.repeat(slices.size()) + ")" + carried;
            return "(J" + slices.stream().map(slice -> slice == null ? "J" : "Ljava/lang/Object;JJ").collect(Collectors.joining()) + ")J";
        }
    }

    /** The boundary's own functions are named __rjc_..., so that a method of the program can have any ordinary name. */
    private static List<Export> exports(RustKernelEmitter.Translation translation) {
        var bindings = translation.bindings();
        var exports = new ArrayList<Export>();
        exports.add(new Export("__rjc_abi", NativeSignature.ABI_VERSION_EXPORT, 0, false, "i64"));
        exports.add(new Export("__rjc_cpu", NativeSignature.CPU_LEVEL_EXPORT, 0, false, "i64"));
        for (var method : bindings) {
            if (method.signature() == NativeSignature.TWO_INTS) {
                // Two int values in, one out, without a fault: passed as they are.
                exports.add(new Export(method.name(), method.signature().symbol(method.name()), 2, false, "i32"));
                continue;
            }
            if (method.signature() == NativeSignature.READ_ONLY_INTS) {
                // One int[] that native code reads: the exported function takes its address and length.
                exports.add(new Export(method.name(), method.signature().symbol(method.name()), false, "i64",
                        List.of(new RustRegionSource.SliceParameter("i32", Integer.BYTES, false))));
                continue;
            }
            if (method.signature() == NativeSignature.OWNED_INT_ARRAY) {
                // The length of an array that native code makes and frees itself; the result may be a fault.
                exports.add(new Export(method.name(), method.signature().symbol(method.name()), 1, true, "i64"));
                continue;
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
        if (!translation.api().types().isEmpty()) exports.add(new Export("__rjc_api", "rjc_api", 2, false, "i64"));
        if (!translation.api().imports().isEmpty()) exports.add(new Export("__rjc_import", "rjc_import", 2, false, "i64"));
        if (hasText(bindings)) {
            // rjc_text_take(dest, len) has the shape of a function with one writable u8 slice.
            exports.add(new Export(TEXT, "rjc_text_take", false, "i64",
                    List.of(new RustRegionSource.SliceParameter("u8", 1, true))));
        }
        return exports;
    }

    /** The native method that takes the UTF-8 of a String result. */
    private static final String TEXT = "__rjc_text";

    private static boolean hasText(List<RustKernelEmitter.Binding> bindings) {
        return bindings.stream().anyMatch(method -> method.scalar() != null && RustRegionSource.handedResult(method.scalar()));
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
    static String rust(RustKernelEmitter.Translation translation, String binding) {
        var exports = exports(translation);
        var bindings = translation.bindings();
        String packageName = translation.packageName();
        var callers = bindings.stream().filter(RustKernelEmitter.Binding::callsJava).map(RustKernelEmitter.Binding::name).collect(Collectors.toSet());
        var code = new StringBuilder("\n" + RustSources.text("jni_env")).append(RustSources.style(translation.rust()));
        if (exports.stream().anyMatch(Export::checked)) {
            code.append(RustSources.faultText(translation.rust() + code)).append("\n" + RustSources.thrownClasses() + RustSources.text("jni_result"));
        }
        if (exports.stream().anyMatch(Export::hasSlices)) {
            code.append("\n" + RustSources.text("jni_pin"));
        }
        String owner = "Java_" + mangle(packageName.isEmpty() ? binding : packageName + "." + binding) + "_";
        for (var export : exports) {
            String name = owner + mangle("n_" + export.method());
            if (export.hasSlices()) {
                code.append(sliceFunction(name, export, callers.contains(export.method())));
                continue;
            }
            int arity = export.slices().size();
            // An exported function may take an int where the JNI function carries a long.
            String passed = IntStream.range(0, arity).mapToObj(index -> "a" + index + " as _").collect(Collectors.joining(", "));
            String call = "unsafe { " + export.symbol() + "(" + passed + ") }";
            if (callers.contains(export.method())) call = CALLS_JAVA.formatted(call);
            code.append("\n// Safety: called by the JVM as the native method `n_").append(export.method())
                    .append("`, with the arguments its binding passes to the exported function.\n")
                    .append("#[no_mangle]\n#[allow(unused_variables, unused_unsafe)]\npub unsafe extern \"system\" fn ")
                    .append(name).append("(env: RjcJniEnv, class: *mut core::ffi::c_void")
                    .append(IntStream.range(0, arity).mapToObj(index -> ", a" + index + ": " + export.carrier()).collect(Collectors.joining()))
                    .append(") -> ").append(export.carrier()).append(" {\n    ")
                    .append(export.checked() ? "unsafe { __rjc_jni_result(env, " + call + ") }" : call).append("\n}\n");
        }
        String built = owner + mangle("n___rjc_built");
        String styled = owner + mangle("n___rjc_style");
        code.append("""

                // The processor level this library was built for: 3 for x86-64-v3, else 1.
                // Safety: called by the JVM as the native method `n___rjc_built`.
                #[no_mangle]
                #[allow(unused_variables)]
                pub unsafe extern "system" fn %s(env: RjcJniEnv, class: *mut core::ffi::c_void) -> i64 {
                    if cfg!(all(target_arch = "x86_64", target_feature = "avx2")) { 3 } else { 1 }
                }

                // Safety: called by the JVM as the native method `n___rjc_style`.
                #[no_mangle]
                #[allow(unused_variables)]
                pub unsafe extern "system" fn %s(env: RjcJniEnv, class: *mut core::ffi::c_void, style: i64) -> i64 {
                    RJC_JNI_STYLE.store(style, core::sync::atomic::Ordering::Relaxed);
                    0
                }
                """.formatted(built, styled));
        boolean slices = exports.stream().anyMatch(Export::hasSlices);
        String time = owner + mangle("n___rjc_time");
        if (slices) {
            code.append("""

                    // Safety: called by the JVM as the native method `n___rjc_time`, with 0 or 1.
                    #[no_mangle]
                    #[allow(unused_variables)]
                    pub unsafe extern "system" fn %s(env: RjcJniEnv, class: *mut core::ffi::c_void, which: i64) -> i64 {
                        RJC_JNI_TIMES.with(|times| times.get())[(which & 1) as usize]
                    }
                    """.formatted(time));
        }
        var table = new StringBuilder();
        for (var export : exports) {
            table.append("        RjcJniMethod { name: ").append(bytes("n_" + export.method())).append(", signature: ")
                    .append(bytes(export.descriptor())).append(", function: ").append(owner).append(mangle("n_" + export.method()))
                    .append(" as *const core::ffi::c_void },\n");
        }
        table.append("        RjcJniMethod { name: ").append(bytes("n___rjc_built")).append(", signature: ").append(bytes("()J"))
                .append(", function: ").append(built).append(" as *const core::ffi::c_void },\n")
                .append("        RjcJniMethod { name: ").append(bytes("n___rjc_style")).append(", signature: ").append(bytes("(J)J"))
                .append(", function: ").append(styled).append(" as *const core::ffi::c_void },\n");
        if (slices) {
            table.append("        RjcJniMethod { name: ").append(bytes("n___rjc_time")).append(", signature: ").append(bytes("(J)J"))
                    .append(", function: ").append(time).append(" as *const core::ffi::c_void },\n");
        }
        code.append("""

                // Only the library built for x86-64-v3 has this function. The JVM has bound the native methods of
                // the binding class to the baseline library, or will on their first call; this gives it the
                // functions of this library instead. Entry 215 of the JNI table is RegisterNatives; RjcJniMethod is
                // JNINativeMethod of jni.h. Returns what RegisterNatives returns: 0, or a negative value with an
                // exception pending.
                // Safety: called by the JVM as the static native method `n___rjc_adopt` of the binding class, so class
                // is that class; every function in the table has the descriptor written beside it.
                #[cfg(all(target_arch = "x86_64", target_feature = "avx2"))]
                #[no_mangle]
                pub unsafe extern "system" fn %s(env: RjcJniEnv, class: *mut core::ffi::c_void) -> i64 {
                    #[repr(C)]
                    struct RjcJniMethod {
                        name: *const core::ffi::c_char,
                        signature: *const core::ffi::c_char,
                        function: *const core::ffi::c_void,
                    }
                    let methods = [
                %s    ];
                    let register: unsafe extern "system" fn(RjcJniEnv, *mut core::ffi::c_void, *const RjcJniMethod, i32) -> i32 =
                        unsafe { core::mem::transmute((**env)[215]) };
                    unsafe { register(env, class, methods.as_ptr(), methods.len() as i32) as i64 }
                }
                """.formatted(owner + mangle("n___rjc_adopt"), table));
        return code.toString();
    }

    /** The call of an export that may call Java: that code finds the environment, and an exception of it is thrown again here. */
    private static final String CALLS_JAVA = "{\n        let before = __rjc_java_enter(env, class);\n        let result = %s;\n"
            + "        if unsafe { __rjc_java_leave(env, before, result.status) } { return 0; }\n        result\n    }";

    /** A Rust expression for the text as a C string in the encoding JNI names use (modified UTF-8). */
    private static String bytes(String text) {
        var encoded = new java.io.ByteArrayOutputStream();
        try {
            new java.io.DataOutputStream(encoded).writeUTF(text);
        } catch (java.io.IOException failure) {
            throw new IllegalArgumentException("name too long for JNI: " + text, failure);
        }
        var literal = new StringBuilder("b\"");
        byte[] all = encoded.toByteArray();
        // writeUTF puts the length in the first two bytes.
        for (int index = 2; index < all.length; index++) {
            int value = all[index] & 0xff;
            if (value < 128 && (Character.isLetterOrDigit(value) || "_()/;$".indexOf(value) >= 0)) literal.append((char) value);
            else literal.append(String.format("\\x%02x", value));
        }
        return literal.append("\\0\".as_ptr() as *const core::ffi::c_char").toString();
    }

    /**
     * The JNI function of an exported function with slice parameters. With lend the Java arrays
     * are used in place for the whole call; otherwise each is copied to native memory first and a
     * writable one is copied back, so that the arrays are held only while they are copied. The
     * second bit of lend asks for the times of the copying and of the call, which n___rjc_time gives.
     */
    private static String sliceFunction(String name, Export export, boolean callsJava) {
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
            passed.add("len" + index + " as _");
        }
        String unpinned = unpinAll.toString();
        return "\n// Safety: called by the JVM as a native method. Its binding has checked that every array is\n"
                + "// not null, that offset and length lie inside it, and that a writable slice overlaps no other.\n"
                + "#[no_mangle]\n#[allow(unused_variables, unused_mut, unused_unsafe, clippy::unnecessary_cast)]\npub unsafe extern \"system\" fn " + name
                + "(env: RjcJniEnv, class: *mut core::ffi::c_void, lend: i64" + parameters + ") -> i64 {\n    unsafe {\n"
                + prepare
                + "        let clock = || if lend & 2 != 0 { Some(std::time::Instant::now()) } else { None };\n        let lend = lend & 1;\n"
                + "        if lend == 0 {\n            let from = clock();\n" + copyIn + "            __rjc_jni_time(from, 0);\n        } else {\n" + pinAll
                + "            if " + String.join(" || ", failed) + " {\n" + unpinned.replace("            if", "                if")
                        .replaceAll(", (true|false)\\); }", ", false); }")
                + "                return 0;\n            }\n        }\n"
                + "        let from = clock();\n" + (callsJava ? "        let before = __rjc_java_enter(env, class);\n" : "") + "        let result = " + export.symbol() + "(" + String.join(", ", passed) + ");\n        __rjc_jni_time(from, 1);\n"
                // Nothing of JNI is called while arrays are held: the fault becomes an exception after.
                + "        if lend == 0 {\n" + copyOut + "        } else {\n" + unpinned + "        }\n"
                + (callsJava ? "        if __rjc_java_leave(env, before, result.status) { return 0; }\n" : "")
                + "        " + (export.checked() ? "__rjc_jni_result(env, result)" : "result") + "\n    }\n}\n";
    }

    /** The binding class: it loads the library and declares one `native` method per exported function. */
    static String bindings(RustKernelEmitter.Translation translation, String name) {
        exports(translation);
        var code = new StringBuilder();
        if (!translation.packageName().isEmpty()) code.append("package ").append(translation.packageName()).append(";\n");
        String runtime = dev.rjc.runtime.bridge.JniNative.class.getCanonicalName();
        String rules = dev.rjc.runtime.support.SliceRules.class.getCanonicalName();
        code.append("final class ").append(name).append(" {\n").append(NativeJarPackager.runtimeCheck(name))
                .append("  static {\n    java.lang.System.load(").append(runtime).append(".extract(").append(name).append(".class));\n")
                .append("    ").append(runtime).append(".requireAbi(n___rjc_abi(), ").append(NativeSignature.ABI_VERSION).append("L);\n")
                // The baseline library says what the processor has. The second library takes over every
                // native method of this class, and n___rjc_built then answers from it. n___rjc_built is called
                // before too, so that the load fails if the JVM kept a method it had already bound.
                .append("    long built = n___rjc_built();\n")
                .append("    java.lang.String advanced = ").append(runtime).append(".advanced(").append(name).append(".class, n___rjc_cpu());\n")
                .append("    if (advanced != null) {\n      java.lang.System.load(advanced);\n")
                .append("      ").append(runtime).append(".requireAdopted(n___rjc_adopt(), built = n___rjc_built());\n")
                .append("      ").append(runtime).append(".requireAbi(n___rjc_abi(), ").append(NativeSignature.ABI_VERSION).append("L);\n    }\n")
                .append("    ").append(runtime).append(".loaded(built);\n    n___rjc_style(").append(dev.rjc.runtime.bridge.JvmFaults.class.getCanonicalName()).append(".style());\n  }\n")
                .append("  private static native long n___rjc_abi();\n")
                .append("  private static native long n___rjc_cpu();\n")
                .append("  private static native long n___rjc_built();\n")
                .append("  private static native long n___rjc_adopt();\n")
                .append("  private static native long n___rjc_style(long a0);\n");
        if (hasText(translation.bindings())) {
            // The UTF-8 of a String result, taken by the same pinned or copied byte[] path as a slice.
            code.append("  private static native long n_").append(TEXT).append("(long lend, java.lang.Object array0, long offset0, long len0);\n")
                    .append("  static java.lang.String __rjc_text(long length) {\n")
                    .append("    byte[] bytes = new byte[java.lang.Math.toIntExact(length)];\n")
                    .append("    long copied = n_").append(TEXT).append("(").append(rules)
                    .append(".borrows(bytes.length) ? 1L : 0L, bytes, 0L, bytes.length);\n")
                    .append("    if (copied != length) throw new java.lang.IllegalStateException(\"RJC native string was not waiting\");\n")
                    .append("    return new java.lang.String(bytes, java.nio.charset.StandardCharsets.UTF_8);\n  }\n");
            // An array result: its bytes in the machine's order, read into the new array.
            for (var element : Primitive.values()) {
                String type = element.javaType;
                code.append("  static ").append(type).append("[] __rjc_array_").append(type).append("(long count) {\n")
                        .append("    byte[] bytes = new byte[java.lang.Math.toIntExact(count * ").append(element.bytes).append(")];\n")
                        .append("    if (n_").append(TEXT).append("(").append(rules).append(".borrows(bytes.length) ? 1L : 0L, bytes, 0L, bytes.length) != bytes.length)")
                        .append(" throw new java.lang.IllegalStateException(\"RJC native array was not waiting\");\n")
                        .append("    ").append(type).append("[] values = new ").append(type).append("[java.lang.Math.toIntExact(count)];\n");
                switch (element) {
                    case BOOL -> code.append("    for (int index = 0; index < values.length; index++) values[index] = bytes[index] != 0;\n");
                    case I8 -> code.append("    java.lang.System.arraycopy(bytes, 0, values, 0, values.length);\n");
                    default -> code.append("    java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.nativeOrder()).as")
                            .append(switch (element) { case I16 -> "Short"; case U16 -> "Char"; case I32 -> "Int"; case I64 -> "Long"; case F32 -> "Float"; default -> "Double"; })
                            .append("Buffer().get(values);\n");
                }
                code.append("    return values;\n  }\n");
            }
        }
        code.append(JavaMethodCalls.jni(translation.javaMethods()));
        if (!translation.api().types().isEmpty()) code.append("  private static native long n___rjc_api(long a0, long a1);\n");
        if (!translation.api().imports().isEmpty()) code.append("  private static native long n___rjc_import(long a0, long a1);\n");
        code.append(translation.api().binding(name, "n___rjc_api(index, 0L)",
                "if (n___rjc_import(%1$s, %2$s) != %1$s) throw new java.lang.IllegalStateException(\"the RJC library has no import %1$s\")"));
        int meters = 0;
        for (var method : translation.bindings()) {
            if (method.signature() == NativeSignature.TWO_INTS) {
                code.append("  private static native int n_").append(method.name()).append("(int a0, int a1);\n")
                        .append("  static int call_").append(method.name()).append("(int a, int b) { return n_").append(method.name())
                        .append("(a, b); }\n");
                continue;
            }
            if (method.signature() == NativeSignature.READ_ONLY_INTS) {
                code.append("  private static native long n_").append(method.name())
                        .append("(long lend, java.lang.Object array0, long offset0, long len0);\n")
                        .append("  static int call_").append(method.name())
                        .append("(int[] values) { java.util.Objects.requireNonNull(values, \"array argument\"); return ")
                        .append(runtime).append(".sliceResult(n_").append(method.name()).append("(").append(rules)
                        .append(".borrows(values.length) ? 1L : 0L, values, 0L, values.length)); }\n");
                continue;
            }
            if (method.signature() == NativeSignature.OWNED_INT_ARRAY) {
                String budget = dev.rjc.runtime.bridge.NativeMemoryBudget.class.getCanonicalName();
                code.append("  private static native long n_").append(method.name()).append("(long a0);\n")
                        .append("  static int call_").append(method.name()).append("(int size) {\n    long bytes = ").append(budget)
                        .append(".admitArray(size, ").append(method.elementBytes()).append(");\n")
                        .append("    try { return java.lang.Math.toIntExact(n_").append(method.name())
                        .append("(size)); } finally { ").append(budget).append(".releaseArray(bytes); }\n  }\n");
                continue;
            }
            var parameters = method.scalar().parameters();
            var result = method.scalar().result() instanceof Primitive primitive ? primitive : null;
            boolean constructor = method.role().equals("new");
            boolean text = RustRegionSource.handedResult(method.scalar());
            String returned = constructor ? "long" : RustRegionSource.javaResult(method.scalar());
            String finish = constructor ? "return bits; " : text || result != null
                    ? "return " + NativeJarPackager.resultFromBits(method.scalar()) + "; " : "";
            if (RustRegionSource.hasSlices(method.scalar())) {
                // A method of a native object has the address of the object before its own parameters.
                int leading = parameters.size() - method.arguments().size();
                String meter = "METERS[" + meters++ + "]";
                var natives = new ArrayList<String>(List.of("long lend"));
                var declared = new ArrayList<String>();
                var passed = new ArrayList<String>();
                var checks = new StringBuilder();
                var lengths = new ArrayList<String>();
                var slices = new java.util.TreeMap<Integer, RustRegionSource.SliceParameter>();
                for (int index = 0; index < parameters.size(); index++) {
                    var slice = RustRegionSource.SliceParameter.of(parameters.get(index));
                    declared.add(slice != null && slice.text() ? "java.lang.String text" + index : method.javaTypes().get(index) + " arg" + index);
                    if (slice != null) {
                        checks.append(NativeJarPackager.textArgument(slice, index, method.arguments().get(index - leading)));
                    }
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
                            .append(NativeJarPackager.argumentName(method.arguments().get(index - leading))).append("\");\n")
                            .append("    ").append(rules).append(".inside(arg").append(index).append(".offset, arg").append(index)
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
                        .append("    long bits;\n");
                if (method.callsJava()) {
                    // Held arrays forbid every other call of JNI, so this one works on copies.
                    code.append("    bits = n_").append(method.name()).append("(0L, ").append(String.join(", ", passed)).append(");\n    ").append(finish).append("\n  }\n");
                    continue;
                }
                code.append("    if (").append(String.join(" && ", lengths)).append(") bits = n_").append(method.name())
                        .append("(1L, ").append(String.join(", ", passed)).append(");\n    else {\n      long elements = ")
                        .append(slices.keySet().stream().map(index -> "(long) arg" + index + ".length").collect(Collectors.joining(" + ")))
                        .append(";\n      boolean lend = ").append(meter).append(".lends(elements);\n      bits = n_").append(method.name())
                        .append("(lend ? 3L : 2L, ").append(String.join(", ", passed)).append(");\n      if (!lend) ").append(meter)
                        .append(".copied(elements, n___rjc_time(0L));\n      ").append(meter).append(".took(elements, n___rjc_time(1L));\n    }\n    ")
                        .append(finish).append("\n  }\n");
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
        // The library registers n___rjc_time where any of its functions takes an array, also an int[] or the bytes of a result.
        if (exports(translation).stream().anyMatch(Export::hasSlices)) code.append("  private static native long n___rjc_time(long a0);\n");
        if (meters > 0) code.append(NativeJarPackager.meters(meters));
        return code.append("}\n").toString();
    }
}
