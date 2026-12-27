package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeImports;
import dev.rjc.runtime.bridge.NativeSignature;
import dev.rjc.runtime.bridge.RuntimeVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Native code of one JAR calls native code of another directly. Every native JAR lists the public native methods of its class
 * ({@link Entry}) and can say where they are; a build that gets that JAR compiles a call of one ({@link Import}) to a call
 * through a function pointer, with the C interface the method has for Java anyway. The pointers and the fingerprints are
 * exchanged when the calling JAR's binding class is loaded ({@link NativeImports}).
 */
final class NativeApi {
    /** Rust's name of the C function that takes a returned text, as an entry of its own. */
    private static final String TAKE = "<text>";

    /**
     * A method of the list. kind is plain (the function returns the bits), checked (an RjcResult) or ints (two i32 and an i32).
     * A method that native code of another JAR cannot call has a refusal instead of the rest.
     */
    record Entry(String name, String symbol, String kind, List<String> parameters, String result, String refusal) {
        static Entry refused(String name, String why) { return new Entry(name, "", "!", List.of(), "", why); }

        String line(String type) {
            String text = refusal != null ? name + "\t!\t" + refusal
                    : String.join("\t", name, symbol, kind, parameters.isEmpty() ? "-" : String.join(",", parameters), result);
            return text + "\t" + NativeJarPackager.sha256((RuntimeVersion.OLDEST + "\t" + type + "\t" + text).getBytes(StandardCharsets.UTF_8)).substring(0, 16);
        }

        static Entry of(String line) {
            String[] parts = line.split("\t");
            return parts[1].equals("!") ? refused(parts[0], parts[2])
                    : new Entry(parts[0], parts[1], parts[2], parts[3].equals("-") ? List.of() : List.of(parts[3].split(",")), parts[4], null);
        }
    }

    /** A function of another JAR that this one calls: the index-th pointer. */
    record Import(int index, String type, Entry entry, String fingerprint, boolean optional) {
        String rustName() { return "__rjc_import_" + index; }
        boolean text() { return entry.result().equals("str"); }
        boolean fallible() { return entry.kind().equals("checked") || text() || optional; }
    }

    private final List<Path> jars, optional;
    /** The classes that were found in an optional JAR only. */
    private final java.util.Set<String> optionalTypes = new java.util.HashSet<>();
    private final Map<String, Map<String, String>> lists = new LinkedHashMap<>();
    private final Map<String, Import> imports = new LinkedHashMap<>();
    /** The methods of each class, in the order of their positions in the library's table. */
    private final Map<String, List<Entry>> offered = new LinkedHashMap<>();

    /** The program always has the JARs, and may lack the optional ones. */
    NativeApi(List<Path> jars, List<Path> optional) {
        this.jars = jars;
        this.optional = optional;
    }

    List<Import> imports() { return List.copyOf(imports.values()); }

    /** How a parameter of this type crosses, or null when it does not. */
    static String token(NativeIr.Type type) {
        if (type instanceof Primitive primitive) return primitive.rustType;
        if (type instanceof NativeIr.Slice slice && slice.element() instanceof Primitive element) return "shared &" + (slice.mutable() ? "mut " : "") + "[" + element.rustType + "]";
        var slice = RustRegionSource.SliceParameter.of(type);
        return slice == null ? null : slice.text() ? "str" : "&" + (slice.mutable() ? "mut " : "") + "[" + slice.element() + "]";
    }

    /** type and name: the method in Java; the binding has the name of the export. */
    void offer(String type, String name, RustKernelEmitter.Binding binding, NativeIr.Signature signature) {
        var entries = offered.computeIfAbsent(type, ignored -> new ArrayList<>());
        if (binding.callsJava()) {
            entries.add(Entry.refused(name, "it may call Java"));
            return;
        }
        var kind = Map.of(NativeSignature.TWO_INTS, "ints", NativeSignature.SCALAR, "plain", NativeSignature.CHECKED_SCALAR, "checked").get(binding.signature());
        var parameters = signature == null ? List.<String>of() : signature.parameters().stream().map(NativeApi::token).toList();
        String result = signature == null || binding.slots() != 0 || RustRegionSource.arrayResult(signature) != null ? null
                : signature.result() instanceof Primitive primitive ? primitive.rustType : RustRegionSource.textResult(signature) ? "str"
                : signature.result() instanceof NativeIr.RustValue value && value.rust().equals("()") ? "()" : null;
        if (kind == null || result == null || parameters.contains(null)) {
            entries.add(Entry.refused(name, "native code of two JARs exchanges primitives, Strings, slices and shared arrays of primitives"));
        } else {
            entries.add(new Entry(name, binding.signature().symbol(binding.name()), kind, parameters, result, null));
        }
    }

    /** The classes whose methods native code of other JARs can ask for. */
    java.util.Set<String> types() { return offered.keySet(); }

    /** The list as the JAR holds it: a line for each function whose address the library gives, by its position after {@link #first}. */
    List<String> lines(String type) { return table(type).stream().map(entry -> entry.line(type)).toList(); }

    private List<Entry> table(String type) {
        var entries = new ArrayList<>(offered.get(type));
        if (entries.stream().anyMatch(entry -> entry.result().equals("str"))) entries.add(take());
        return entries;
    }

    /** The position of the first function of the class in the table of the library. */
    private int first(String type) {
        int first = 0;
        for (String before : offered.keySet()) {
            if (before.equals(type)) return first;
            first += table(before).size();
        }
        throw new IllegalArgumentException(type);
    }

    private static Entry take() { return new Entry(TAKE, "rjc_text_take", "take", List.of(), "", null); }

    /** Whether the code calls native methods of another JAR. */
    boolean calls() { return !imports.isEmpty(); }

    /** Whether one of the JARs has native methods of this class. */
    boolean has(String type) { return !list(type).isEmpty(); }

    private Map<String, String> list(String type) {
        return lists.computeIfAbsent(type, ignored -> {
            var found = new LinkedHashMap<String, String>();
            for (Path jar : java.util.stream.Stream.concat(jars.stream(), optional.stream()).toList()) {
                try (var file = new java.util.jar.JarFile(jar.toFile())) {
                    var entry = file.getJarEntry(NativeImports.LIST + type);
                    if (entry == null) continue;
                    new String(file.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8).lines().forEach(line -> found.put(line.substring(0, line.indexOf('\t')), line));
                    if (!jars.contains(jar)) optionalTypes.add(type);
                    return found;
                } catch (IOException unreadable) {
                    throw new IllegalArgumentException("could not read the native JAR " + jar + ": " + unreadable.getMessage(), unreadable);
                }
            }
            return found;
        });
    }

    /** The entry of a method, or null when its JAR lists none of that name. */
    Entry entry(String type, String method) {
        String line = list(type).get(method);
        return line == null ? null : Entry.of(line);
    }

    /** The entry of a method that can be called, as an import of this library. */
    Import use(String type, String method) {
        String key = type + "#" + method, line = list(type).get(method);
        var made = imports.get(key);
        if (made != null) return made;
        var entry = Entry.of(line);
        // Its library gives a returned text through a function of its own.
        if (entry.result().equals("str")) add(type + "#" + TAKE, type, list(type).get(TAKE));
        return add(key, type, line);
    }

    private Import add(String key, String type, String line) {
        return imports.computeIfAbsent(key, ignored -> new Import(imports.size(), type, Entry.of(line), line.substring(line.lastIndexOf('\t') + 1), optionalTypes.contains(type)));
    }

    // ---- What the build writes

    /** The Rust functions that call the imports, and the two exports that give and take addresses. */
    String rust() {
        var code = new StringBuilder();
        if (!offered.isEmpty()) {
            var functions = offered.keySet().stream().flatMap(type -> table(type).stream())
                    .map(entry -> entry.refusal() != null ? "core::ptr::null()" : entry.symbol() + " as *const ()").toList();
            code.append("\nstruct RjcApi([*const (); ").append(functions.size()).append("]);\n// Safety: addresses of functions, which never change.\nunsafe impl Sync for RjcApi {}\n")
                    .append("static RJC_API: RjcApi = RjcApi([\n    ").append(String.join(",\n    ", functions)).append(",\n]);\n")
                    .append("""

                            /// Where the index-th method of the list in this JAR is, for native code of another JAR; 0 when there is none.
                            #[no_mangle]
                            pub extern "C" fn rjc_api(index: i64, _unused: i64) -> i64 {
                                RJC_API.0.get(index as usize).map_or(0, |function| *function as usize as i64)
                            }
                            """);
        }
        if (imports.isEmpty()) return code.toString();
        code.append("\nstatic RJC_IMPORTS: [core::sync::atomic::AtomicUsize; ").append(imports.size()).append("] = [const { core::sync::atomic::AtomicUsize::new(0) }; ").append(imports.size()).append("];\n")
                .append("""

                        /// The binding class gives the address of each function of another RJC library, before any native method of this one runs.
                        #[no_mangle]
                        pub extern "C" fn rjc_import(index: i64, address: i64) -> i64 {
                            match RJC_IMPORTS.get(index as usize) {
                                Some(function) if address != 0 => {
                                    function.store(address as usize, core::sync::atomic::Ordering::Release);
                                    index
                                }
                                _ => -1,
                            }
                        }
                        """);
        for (var called : imports.values()) if (!called.entry().name().equals(TAKE)) rust(code, called);
        return code.toString();
    }

    private void rust(StringBuilder code, Import called) {
        var entry = called.entry();
        var parameters = new ArrayList<String>();
        var types = new ArrayList<String>();
        var passed = new ArrayList<String>();
        boolean ints = entry.kind().equals("ints");
        for (int index = 0; index < entry.parameters().size(); index++) {
            String token = entry.parameters().get(index), name = "a" + index;
            var primitive = primitive(token);
            boolean shared = token.startsWith("shared "), text = token.equals("str");
            String type = text ? "&str" : shared ? token.substring("shared ".length()) : token;
            parameters.add(name + ": " + type);
            if (primitive != null) {
                types.add(ints ? "i32" : "i64");
                passed.add(ints ? name : RustRegionSource.toBits(primitive, name));
                continue;
            }
            boolean writes = type.startsWith("&mut ");
            String element = text ? "u8" : type.substring(type.indexOf('[') + 1, type.length() - 1);
            types.addAll(List.of(shared ? "i64" : (writes ? "*mut " : "*const ") + element, "i64"));
            passed.add(name + (writes ? ".as_mut_ptr()" : ".as_ptr()") + (shared ? " as i64" : ""));
            passed.add("n" + index);
        }
        String result = called.text() ? "String" : entry.result();
        var made = primitive(entry.result());
        String value = called.text() ? null : entry.result().equals("()") ? "()" : ints ? "bits" : RustRegionSource.fromBits(made, "bits");
        code.append("\n// ").append(called.type()).append('.').append(entry.name()).append("\n#[allow(clippy::all, unused_variables)]\n#[inline]\nfn ").append(called.rustName()).append("(")
                .append(String.join(", ", parameters)).append(") -> ").append(called.fallible() ? "Result<" + result + ", JavaFault>" : result).append(" {\n");
        for (int index = 0; index < parameters.size(); index++) {
            if (primitive(entry.parameters().get(index)) == null) code.append("    let n").append(index).append(" = a").append(index).append(".len() as i64;\n");
        }
        if (called.optional()) {
            code.append("    if RJC_IMPORTS[").append(called.index()).append("].load(core::sync::atomic::Ordering::Acquire) == 0 {\n        return Err(__rjc_thrown(")
                    .append(dev.rjc.runtime.bridge.Thrown.NO_CLASS_DEF_FOUND.ordinal()).append(", Some(&[&\"").append(called.type().replace('.', '/')).append("\"])));\n    }\n");
        }
        code.append("    // Safety: the binding class gave the address before this library ran, of a function with this fingerprint; its library stays loaded.\n")
                .append("    let function: unsafe extern \"C\" fn(").append(String.join(", ", types)).append(") -> ")
                .append(entry.kind().equals("checked") ? "RjcResult" : ints ? "i32" : "i64").append(" =\n        unsafe { core::mem::transmute(RJC_IMPORTS[")
                .append(called.index()).append("].load(core::sync::atomic::Ordering::Acquire)) };\n");
        String call = "unsafe { function(" + String.join(", ", passed) + ") }";
        if (entry.kind().equals("checked")) {
            code.append("    let result = ").append(call).append(";\n    if result.status != RJC_STATUS_OK {\n        return Err(JavaFault::Other(result.value, result.status));\n    }\n")
                    .append("    let bits = result.value;\n");
        } else {
            code.append("    let bits = ").append(call).append(";\n");
        }
        if (called.text()) {
            code.append("    let mut text = vec![0u8; bits as usize];\n    // Safety: as above; it writes at most the length that is given.\n")
                    .append("    let take: unsafe extern \"C\" fn(*mut u8, i64) -> i64 = unsafe { core::mem::transmute(RJC_IMPORTS[")
                    .append(imports.get(called.type() + "#" + TAKE).index()).append("].load(core::sync::atomic::Ordering::Acquire)) };\n")
                    .append("    unsafe { take(text.as_mut_ptr(), bits) };\n    String::from_utf8(text).map_err(|_| JavaFault::Panic)\n}\n");
        } else {
            code.append("    ").append(called.fallible() ? "Ok(" + value + ")" : value).append("\n}\n");
        }
    }

    private static Primitive primitive(String token) {
        for (var primitive : Primitive.values()) if (primitive.rustType.equals(token)) return primitive;
        return null;
    }

    /** The members of a binding class: with a function pointer or JNI, the library is asked and told by {@code ask} and {@code give}. */
    String binding(String binding, String ask, String give) {
        var code = new StringBuilder();
        if (!offered.isEmpty()) code.append("  static long api(long index) { return ").append(ask).append("; }\n");
        if (imports.isEmpty()) return code.toString();
        var types = imports.values().stream().collect(Collectors.groupingBy(Import::type, LinkedHashMap::new, Collectors.toList()));
        String runtime = NativeImports.class.getName();
        code.append("  private static final java.lang.Class<?>[] IMPORTED = new java.lang.Class<?>[").append(types.size()).append("];\n")
                .append("  static {\n    long[] found;\n");
        int at = 0;
        for (var type : types.entrySet()) {
            var used = type.getValue();
            code.append("    IMPORTED[").append(at).append("] = ").append(runtime).append(used.getFirst().optional() ? ".optional(" : ".type(").append(binding).append(".class, \"").append(type.getKey()).append("\");\n");
            if (used.getFirst().optional()) code.append("    if (IMPORTED[").append(at).append("] != null) {\n");
            code.append("    found = ").append(runtime).append(".addresses(").append(binding).append(".class, IMPORTED[").append(at).append("], \"").append(type.getKey()).append("\", new java.lang.String[] {")
                    .append(used.stream().map(one -> '"' + one.entry().name() + '"').collect(Collectors.joining(", "))).append("}, new java.lang.String[] {")
                    .append(used.stream().map(one -> '"' + one.fingerprint() + '"').collect(Collectors.joining(", "))).append("});\n");
            IntStream.range(0, used.size()).forEach(index -> code.append("    ").append(give.formatted(used.get(index).index() + "L", "found[" + index + "]")).append(";\n"));
            if (used.getFirst().optional()) code.append("    }\n");
            at++;
        }
        return code.append("  }\n").toString();
    }

    /** The public class through which another JAR asks for addresses. */
    String source(String packageName, String className, String binding) {
        String type = (packageName.isEmpty() ? "" : packageName + ".") + className;
        return (packageName.isEmpty() ? "" : "package " + packageName + ";\n") + "/** Generated: gives native code of another JAR the native methods of " + className + ". */\n"
                + "public final class " + className + NativeImports.SUFFIX + " {\n  private " + className + NativeImports.SUFFIX + "() {}\n"
                + "  public static long address(long index) { return " + binding + ".api(index" + (first(type) == 0 ? "" : " + " + first(type)) + "); }\n}\n";
    }
}
