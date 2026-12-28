package dev.rjc.compiler.nativebridge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.lang.model.element.ExecutableElement;

/**
 * The {@code @Jvm} methods that native code calls, and the three parts generated for each: the Rust function
 * {@code __rjc_java_n} that native code calls, and the method {@code java_n} of the binding class that Rust calls, one form
 * for a function pointer (Java 22 and later) and one for JNI. Values are primitives as 64 bits, and Strings as UTF-8.
 */
final class JavaMethodCalls {
    /** A method: parameters and result are primitives, or null for a String; result is absent for void. */
    record Called(int index, String owner, String method, List<Primitive> parameters, Primitive result, boolean isVoid) {
        String rustName() { return "__rjc_java_" + index; }
        boolean textResult() { return !isVoid && result == null; }
        /** What the binding calls, as javac reads it, given its arguments. */
        private String call(List<String> arguments) { return owner + "." + method + "(" + String.join(", ", arguments) + ")"; }
        private String shown() { return owner.substring(owner.lastIndexOf('.') + 1) + "." + method; }
    }

    private static final String RUNTIME = "dev.rjc.runtime.bridge.JavaCalls";
    private static final String TEXT = "dev.rjc.runtime.bridge.NativeText";

    private final Map<ExecutableElement, Called> methods = new LinkedHashMap<>();

    /** Whether native code calls this method and it stays on the JVM. */
    boolean contains(ExecutableElement method) { return methods.containsKey(method); }

    boolean isEmpty() { return methods.isEmpty(); }

    List<Called> all() { return List.copyOf(methods.values()); }

    Called add(ExecutableElement method, String owner, List<Primitive> parameters, Primitive result, boolean isVoid) {
        return methods.computeIfAbsent(method, ignored -> new Called(methods.size(), owner, method.getSimpleName().toString(), parameters, result, isVoid));
    }

    /** The native methods of {@code calls} that may run a Java method, themselves or through a method they call. */
    Set<ExecutableElement> callers(Map<? extends javax.lang.model.element.Element, List<ExecutableElement>> calls) {
        var callers = new HashSet<ExecutableElement>();
        for (int before = -1; before < callers.size(); ) {
            before = callers.size();
            for (var entry : calls.entrySet()) {
                if (entry.getValue().stream().anyMatch(callee -> contains(callee) || callers.contains(callee))) callers.add((ExecutableElement) entry.getKey());
            }
        }
        return callers;
    }

    /** The Rust functions, after the code they share. */
    String rust() {
        if (isEmpty()) return "";
        var code = new StringBuilder("\n").append(RustSources.text("stack")).append('\n').append(RustSources.text("java_call"));
        code.append("\nstatic RJC_JAVA_POINTERS: [core::sync::atomic::AtomicPtr<core::ffi::c_void>; ").append(methods.size())
                .append("] =\n    [const { core::sync::atomic::AtomicPtr::new(core::ptr::null_mut()) }; ").append(methods.size()).append("];\n")
                .append("""

                        /// The binding class gives the function pointer of each method once, before any native method runs.
                        #[no_mangle]
                        pub extern "C" fn rjc_java_bind(index: i64, function: *mut core::ffi::c_void) -> i64 {
                            match RJC_JAVA_POINTERS.get(index as usize) {
                                Some(pointer) => {
                                    pointer.store(function, core::sync::atomic::Ordering::Release);
                                    index
                                }
                                None => -1,
                            }
                        }
                        """);
        for (var called : methods.values()) rust(code, called);
        return code.toString();
    }

    private static void rust(StringBuilder code, Called called) {
        var parameters = new ArrayList<String>();
        var values = new ArrayList<String>();
        var words = new ArrayList<String>();
        var signature = new StringBuilder("(");
        for (int index = 0; index < called.parameters().size(); index++) {
            var type = called.parameters().get(index);
            String name = "a" + index;
            parameters.add(name + ": " + (type == null ? "&str" : type.rustType));
            values.add(type == null ? "RjcJavaValue::Text(" + name + ")" : "RjcJavaValue::Bits(" + RustRegionSource.toBits(type, name) + ")");
            words.addAll(type == null ? List.of(name + ".as_ptr() as i64", name + ".len() as i64") : List.of(RustRegionSource.toBits(type, name)));
            signature.append(type == null ? "[B" : "J");
        }
        signature.append(called.textResult() ? ")[B" : ")J");
        String result = called.isVoid() ? "()" : called.textResult() ? "String" : called.result().rustType;
        String made = called.isVoid() ? "" : RustRegionSource.fromBits(called.textResult() ? Primitive.I64 : called.result(), "bits");
        code.append("\n// ").append(called.shown()).append("\n#[allow(clippy::all, unused_variables)]\n#[inline(never)]\nfn ").append(called.rustName())
                .append("(").append(String.join(", ", parameters)).append(") -> Result<").append(result).append(", JavaFault> {\n")
                .append("    let caller = RJC_JAVA.with(|caller| caller.get());\n    if !caller.env.is_null() {\n")
                .append("        static ID: core::sync::atomic::AtomicPtr<core::ffi::c_void> = core::sync::atomic::AtomicPtr::new(core::ptr::null_mut());\n")
                .append("        // Safety: this thread runs the JNI function of the caller, whose class declares the method.\n")
                .append("        let bits = unsafe { __rjc_java_jni(caller, &ID, c\"java_").append(called.index()).append("\", c\"").append(signature).append("\", [")
                .append(String.join(", ", values)).append("], ").append(called.textResult()).append(")? };\n        return ")
                .append(called.textResult() ? "unsafe { __rjc_java_bytes(caller.env, bits) }" : "Ok(" + (called.isVoid() ? "()" : made) + ")").append(";\n    }\n")
                .append("    let pointer = __rjc_java_pointer(&RJC_JAVA_POINTERS[").append(called.index()).append("])?;\n")
                .append("    // Safety: the binding class made the pointer for these arguments; no exception leaves it.\n")
                .append("    let call: unsafe extern \"C\" fn(*mut i64").append(", i64".repeat(words.size())).append(") -> i64 = unsafe { core::mem::transmute(pointer) };\n")
                .append("    let mut out = [0i64; 2];\n    let bits = unsafe { call(out.as_mut_ptr()")
                .append(words.stream().map(word -> ", " + word).collect(Collectors.joining())).append(") };\n")
                .append("    if out[0] != 0 {\n        return Err(JavaFault::Java);\n    }\n");
        if (called.textResult()) {
            code.append("    // Safety: the method left the text at this address, where it stays until the thread's next one.\n")
                    .append("    let text = unsafe { core::slice::from_raw_parts(out[1] as *const u8, bits as usize) };\n")
                    .append("    String::from_utf8(text.to_vec()).map_err(|_| JavaFault::Panic)\n}\n");
        } else {
            code.append("    Ok(").append(called.isVoid() ? "()" : made).append(")\n}\n");
        }
    }

    /** The members of the binding class that uses function pointers. */
    static String pointers(List<Called> methods) {
        var code = new StringBuilder();
        if (methods.isEmpty()) return "";
        code.append("  static {\n");
        for (var called : methods) {
            code.append("    ").append(RUNTIME).append(".bind(LIB, java.lang.invoke.MethodHandles.lookup(), ").append(called.index()).append(", \"java_")
                    .append(called.index()).append("\", ").append(called.parameters().stream().mapToInt(type -> type == null ? 2 : 1).sum()).append(");\n");
        }
        code.append("  }\n");
        for (var called : methods) {
            var declared = new ArrayList<String>(List.of("long out"));
            var passed = new ArrayList<String>();
            for (int index = 0; index < called.parameters().size(); index++) {
                var type = called.parameters().get(index);
                declared.add("long a" + index);
                if (type == null) declared.add("long n" + index);
                passed.add(type == null ? RUNTIME + ".text(a" + index + ", n" + index + ")" : fromBits(type, "a" + index));
            }
            code.append("  private static long java_").append(called.index()).append("(").append(String.join(", ", declared)).append(") {\n    try { ")
                    .append(result(called, passed, RUNTIME + ".give(out, %s, \"" + called.shown() + "\")"))
                    .append(" }\n    catch (java.lang.Throwable thrown) { return ").append(RUNTIME).append(".threw(out, thrown); }\n  }\n");
        }
        return code.toString();
    }

    /** The members of the binding class that uses JNI, where an exception waits in the JNI environment. */
    static String jni(List<Called> methods) {
        var code = new StringBuilder();
        for (var called : methods) {
            String declared = IntStream.range(0, called.parameters().size()).mapToObj(index ->
                    (called.parameters().get(index) == null ? "byte[] a" : "long a") + index).collect(Collectors.joining(", "));
            var passed = IntStream.range(0, called.parameters().size()).mapToObj(index -> called.parameters().get(index) == null
                    ? "new java.lang.String(a" + index + ", java.nio.charset.StandardCharsets.UTF_8)" : fromBits(called.parameters().get(index), "a" + index)).toList();
            code.append("  private static ").append(called.textResult() ? "byte[]" : "long").append(" java_").append(called.index()).append("(").append(declared)
                    .append(") throws java.lang.Throwable { ").append(result(called, passed, TEXT + ".given(%s, \"" + called.shown() + "\")")).append(" }\n");
        }
        return code.toString();
    }

    private static String result(Called called, List<String> passed, String text) {
        String call = called.call(passed);
        if (called.isVoid()) return call + "; return 0L;";
        return "return " + (called.textResult() ? text.formatted(call) : NativeJarPackager.toBits(called.result(), call)) + ";";
    }

    private static String fromBits(Primitive type, String word) {
        return "(" + NativeJarPackager.fromBits(type).replaceAll("\\bbits\\b", word) + ")";
    }
}
