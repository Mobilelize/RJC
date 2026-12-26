package dev.rjc.compiler.nativebridge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * A Rust file of the user whose public functions Java calls. RJC makes a Java class with one native method for each
 * {@code pub fn}; its body is a call to that function, so the boundary, the faults and the texts are those of every native
 * method. A public struct in a signature becomes a Java record, an enum without values a Java enum. Only signatures and those
 * types are read here. The generated call has the types that were read, so rustc refuses a wrong reading.
 */
final class RustFile {
    /** The module of a user's file in the generated library, and the functions that call its functions: with the class name after them. */
    private static final String MODULE = "__rjc_file_";
    private static final String CALL = "__rjc_call_";
    private static final String SLICES = "dev.rjc.rust.primitive.slice.";
    /** The private method of the class that copies Java records to shared memory. */
    static final String COPIES = "rjcShared";
    private static final String SHARED = "dev.rjc.runtime.bridge.Shared";

    /**
     * A Rust type at the edge: its Java type, the type RJC passes, and the Rust expression between that and the user's type.
     * array is the Java array that a second method takes in its place, or null. wire is the Java type that native code has when
     * it is another one, or null; pass is the Java expression into it, and for a result out of it.
     */
    record Edge(String java, String rust, String convert, String array, String wire, String pass) {
        Edge(String java, String rust, String convert, String array) {
            this(java, rust, convert, array, null, "%s");
        }

        /** Whether Java passes records in shared memory. */
        boolean shared() {
            return java.startsWith(SHARED);
        }

        String element() {
            return array.substring(0, array.length() - 2);
        }

        String crossing() {
            return wire == null ? java : wire;
        }
    }

    /**
     * A number, bool or char of Rust: the Java type and the Rust type that carry it, and the expressions into and out of the
     * user's type. Java has no unsigned types: as in the classes U8 to USize, the bits are the same. A char is its code point.
     */
    record Scalar(String java, String carrier, String in, String out, String box, String slice) {
        /** Whether an array that native Java lends has the carrier's elements, not the user's. */
        boolean twin(String rust) {
            return !carrier.equals(rust);
        }
    }

    /** A type whose values cross: a number, bool or char, a text, a struct or enum of the user, a list, or a value that may be missing. */
    sealed interface Type {
        record Num(String rust) implements Type {}
        record Text() implements Type {}
        record Named(Struct struct) implements Type {}
        record Many(Type element) implements Type {}
        record Maybe(Type value) implements Type {}
    }

    /** A field of a struct, or a value of an enum, which has no type. */
    record Field(String rust, String java, Type type) {}

    /** A public struct or enum that a public function names: a Java record or enum of the same name. */
    static final class Struct {
        final String name;
        final RustModule.Item item;
        final List<Field> fields = new ArrayList<>();
        /** The line of something that only its own crate sees, or 0. */
        private int limited;

        private Struct(RustModule.Item item) {
            this.name = item.name();
            this.item = item;
        }

        boolean isEnum() {
            return item.kind().equals("enum");
        }

        /** Whether its fields are numbers in the end: then it has a layout that native code and Java share. */
        boolean flat() {
            return !isEnum() && fields.stream().allMatch(field -> field.type() instanceof Type.Num || field.type() instanceof Type.Named named && named.struct().flat());
        }

        /** Whether a value of this struct is in the other without a list between them. */
        private boolean in(Struct other, Set<Struct> seen) {
            return seen.add(other) && other.fields.stream().anyMatch(field -> field.type() instanceof Type.Named named && (named.struct() == this || in(named.struct(), seen)));
        }
    }

    record Parameter(String name, Edge edge) {}

    /**
     * part is null when the public Java method is the native one. Else a private native method takes and gives what crosses, and the
     * public one is Java code around it: an Option of a number is an array of no element or one, an enum its place, a value with
     * texts its bytes. result has no Rust type when native code cannot have it. fails: the function gives a Result, whose Err is thrown.
     */
    record Function(String target, String rustName, String javaName, int line, List<Parameter> parameters, Edge result, Edge part, boolean fails) {
        /** The function that gives the part. */
        String partTarget() {
            return target + "_part";
        }

        /** The function to call from native code: another one when Java arrays are lent whose elements Rust knows as unsigned. */
        String target(boolean arrays) {
            return arrays && parameters.stream().anyMatch(parameter -> twin(parameter.edge())) ? target + "_arrays" : target;
        }

        /** The Java method that takes the part from native code. */
        String partName() {
            return "rjc" + Character.toUpperCase(javaName.charAt(0)) + javaName.substring(1);
        }

        /** Whether native Java code can call the function: with all values as they are. */
        boolean direct() {
            return part == null || result.rust() != null && !part.java().equals("String") && parameters.stream().allMatch(parameter -> parameter.edge().wire() == null);
        }

        /** Whether the function may change the elements of this array parameter. */
        boolean writes(int parameter) {
            return parameters.get(parameter).edge().rust().startsWith("&mut ");
        }
    }

    static final Map<String, Scalar> SCALARS = Map.ofEntries(
            Map.entry("bool", new Scalar("boolean", "bool", "%s", "%s", "Boolean", null)),
            Map.entry("i8", new Scalar("byte", "i8", "%s", "%s", "Byte", "I8")),
            Map.entry("i16", new Scalar("short", "i16", "%s", "%s", "Short", "I16")),
            Map.entry("i32", new Scalar("int", "i32", "%s", "%s", "Integer", "I32")),
            Map.entry("i64", new Scalar("long", "i64", "%s", "%s", "Long", "I64")),
            Map.entry("isize", new Scalar("long", "i64", "(%s as isize)", "(%s as i64)", "Long", "ISize")),
            Map.entry("u8", new Scalar("byte", "i8", "(%s as u8)", "(%s as i8)", "Byte", "U8")),
            Map.entry("u16", new Scalar("char", "u16", "%s", "%s", "Character", "U16")),
            Map.entry("u32", new Scalar("int", "i32", "(%s as u32)", "(%s as i32)", "Integer", "U32")),
            Map.entry("u64", new Scalar("long", "i64", "(%s as u64)", "(%s as i64)", "Long", "U64")),
            Map.entry("usize", new Scalar("long", "i64", "usize::try_from(%s).expect(\"a size is not negative\")",
                    "i64::try_from(%s).expect(\"the size is beyond a Java long\")", "Long", "USize")),
            Map.entry("char", new Scalar("int", "i32", "char::from_u32(%s as u32).expect(\"the int is not a Unicode scalar value\")", "(%s as i32)", "Integer", null)),
            Map.entry("f32", new Scalar("float", "f32", "%s", "%s", "Float", "F32")),
            Map.entry("f64", new Scalar("double", "f64", "%s", "%s", "Double", "F64")));
    /** Words that no Java method or parameter is named, and the methods of Object that a static method cannot hide. */
    private static final Set<String> OBJECT = Set.of("hashCode", "toString", "getClass", "notify", "notifyAll", "wait", "clone", "finalize", RustFile.COPIES);

    final Path path;
    private String digest;
    final String packageName;
    final String className;
    final List<Function> functions;
    /** For a function with a list of structs that it only reads: the same with the Java arrays as bytes, by the Java name. */
    private final Map<String, Function> packed = new LinkedHashMap<>();
    /** The structs that the functions name, and those in their fields, by name. */
    private final Map<String, Struct> structs = new LinkedHashMap<>();
    private final RustModule root;
    private final RustPack pack;
    /** Whether the source is compiled as a crate of its own (RustCrate). */
    private final boolean crate;

    private RustFile(Path path, String text, String packageName, String className) {
        this.path = path;
        this.digest = NativeJarPackager.sha256(text.getBytes(StandardCharsets.UTF_8));
        this.packageName = packageName;
        this.className = className;
        this.root = RustModule.root(path, text);
        this.pack = new RustPack(this);
        this.functions = functions();
        for (var function : functions) if (packs(function)) packed.put(function.javaName(), packed(function));
        this.crate = root.needsCrate() || structs.values().stream().anyMatch(struct -> struct.item.module() != root);
        for (var struct : structs.values()) {
            if (crate && struct.limited != 0) {
                throw new UnsupportedJava(struct.item.module().file + ":" + struct.limited + ": " + struct.name + " and its fields need pub, not pub(crate) or pub(super):"
                        + " the source is a crate of its own, and Java is outside");
            }
        }
    }

    boolean isCrate() {
        return crate;
    }

    /** The digest of all files, for a source of several. */
    void digest(String all) {
        digest = all;
    }

    /** What the copy of a crate's root has at its end: the types that Java has too, which may be in private modules. */
    String names() {
        return "\n// SHA-256 " + digest + "\n#[doc(hidden)]\npub mod " + RustCrate.TYPES + " {\n" + structs.values().stream().map(struct -> "    pub use crate::"
                + (struct.item.module().path.isEmpty() ? "" : struct.item.module().path + "::") + struct.name + ";\n").collect(Collectors.joining()) + "}\n";
    }

    /** The user's struct or enum in generated Rust code. */
    String user(Struct struct) {
        return (crate ? RustCrate.name(className) + "::" + RustCrate.TYPES : MODULE + className) + "::" + struct.name;
    }

    java.util.Collection<Struct> types() {
        return structs.values();
    }

    static boolean is(Path source) {
        return source.getFileName().toString().endsWith(".rs");
    }

    /** Reads a Rust file. Its Java class is in the package of the Java files beside it. */
    static RustFile read(Path source, List<Path> javaSources) throws IOException {
        Path path = source.toAbsolutePath().normalize();
        String text = Files.readString(path);
        String file = path.getFileName().toString();
        String name = camel(file.substring(0, file.length() - 3), true);
        if (!javaName(name)) throw new UnsupportedJava(path + ": the file name gives the Java class its name, and " + name + " is not one");
        return new RustFile(path, text, packageBeside(path, javaSources), name);
    }

    private static String packageBeside(Path path, List<Path> javaSources) throws IOException {
        var found = new TreeSet<String>();
        for (Path beside : javaSources) {
            Path file = beside.toAbsolutePath().normalize();
            if (!path.getParent().equals(file.getParent()) || !file.toString().endsWith(".java")) continue;
            var declared = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;").matcher(Files.readString(file));
            found.add(declared.find() ? declared.group(1) : "");
        }
        if (found.size() > 1) throw new UnsupportedJava(path + ": the Java files beside it are in different packages: " + found);
        return found.isEmpty() ? "" : found.first();
    }

    Function function(String javaName) {
        return java.util.stream.Stream.concat(functions.stream(), packed.values().stream()).filter(function -> function.javaName().equals(javaName) || function.part() != null && function.partName().equals(javaName))
                .findFirst().orElseThrow();
    }

    /** The Java class. The bodies of its native methods are replaced as those of every native method. */
    String java() {
        var code = new StringBuilder("// Generated by RJC from " + path.getFileName() + ", SHA-256 " + digest + "\n");
        if (!packageName.isEmpty()) code.append("package ").append(packageName).append(";\n\n");
        code.append("/** The public functions of ").append(path.getFileName()).append(". */\npublic final class ").append(className)
                .append(" {\n    private ").append(className).append("() {}\n");
        for (var function : functions) {
            String declared = function.parameters().stream().map(parameter -> parameter.edge().java() + " " + parameter.name()).collect(Collectors.joining(", "));
            var part = function.part();
            if (part == null) {
                code.append("\n    public static ").append(function.result().java()).append(' ').append(function.javaName()).append('(').append(declared)
                        .append(") {\n        throw new IllegalStateException();\n    }\n");
            } else {
                code.append("\n    private static ").append(part.java()).append(' ').append(function.partName()).append('(').append(function.parameters().stream()
                        .map(parameter -> parameter.edge().crossing() + " " + parameter.name()).collect(Collectors.joining(", ")))
                        .append(") {\n        throw new IllegalStateException();\n    }\n\n    @dev.rjc.runtime.Jvm\n    public static ").append(function.result().java())
                        .append(' ').append(function.javaName()).append('(').append(declared).append(") {\n        ")
                        .append(part.java().equals("void") ? "" : part.java() + " rjcPart = ").append(function.partName()).append('(')
                        .append(function.parameters().stream().map(parameter -> parameter.edge().pass().formatted(parameter.name())).collect(Collectors.joining(", ")))
                        .append(");\n").append(part.java().equals("void") ? "" : "        return " + part.pass().replace("%s", "rjcPart") + ";\n").append("    }\n");
            }
            if (function.parameters().stream().allMatch(parameter -> parameter.edge().array() == null)) continue;
            // The same with Java arrays: a slice borrows one, records are written as bytes, or copied to shared memory and back when Rust may change them.
            var bytes = packed.get(function.javaName());
            if (bytes != null) {
                code.append("\n    private static ").append(bytes.part().java()).append(' ').append(bytes.partName()).append('(').append(bytes.parameters().stream()
                        .map(parameter -> parameter.edge().crossing() + " " + parameter.name()).collect(Collectors.joining(", "))).append(") {\n        throw new IllegalStateException();\n    }\n");
            }
            String call = (bytes == null ? function.javaName() : bytes.partName()) + "(" + (bytes == null ? function : bytes).parameters().stream().map(parameter -> parameter.edge().array() == null
                    ? bytes == null ? parameter.name() : parameter.edge().pass().formatted(parameter.name())
                    : parameter.edge().shared() ? "rjc_" + parameter.name() : parameter.edge().java() + ".of(" + parameter.name() + ")")
                    .collect(Collectors.joining(", ")) + ");";
            code.append("\n    @dev.rjc.runtime.Jvm\n    public static ").append(function.result().java()).append(' ').append(function.javaName())
                    .append('(').append(function.parameters().stream().map(parameter -> (parameter.edge().array() == null
                            ? parameter.edge().java() : parameter.edge().array()) + " " + parameter.name()).collect(Collectors.joining(", ")))
                    .append(") {\n        ");
            var ends = new StringBuilder();
            for (int index = 0; index < function.parameters().size(); index++) {
                var parameter = function.parameters().get(index);
                if (!parameter.edge().shared() || !function.writes(index)) continue;
                String name = "rjc_" + parameter.name(), element = parameter.edge().element();
                code.append("try (").append(SHARED).append("Array<").append(element).append("> ").append(name).append(" = rjcShared(").append(element).append(".class, ")
                        .append(parameter.name()).append(")) { try { ");
                ends.insert(0, " } finally { for (int rjcAt = 0; rjcAt < " + parameter.name() + ".length; rjcAt++) " + parameter.name() + "[rjcAt] = " + name + ".get(rjcAt); } }");
            }
            boolean nothing = function.result().java().equals("void");
            if (bytes == null || nothing) code.append(nothing ? "" : "return ").append(call);
            else code.append(bytes.part().java()).append(" rjcPart = ").append(call).append(" return ").append(bytes.part().pass().replace("%s", "rjcPart")).append(';');
            code.append(ends).append("\n    }\n");
        }
        if (functions.stream().anyMatch(function -> IntStream.range(0, function.parameters().size()).anyMatch(index -> function.parameters().get(index).edge().shared() && function.writes(index)))) {
            code.append("\n    @dev.rjc.runtime.Jvm\n    private static <T> ").append(SHARED).append("Array<T> rjcShared(Class<T> type, T[] values) {\n        ")
                    .append(SHARED).append("Array<T> shared = ").append(SHARED).append("Array.of(type, values.length);\n")
                    .append("        for (int index = 0; index < values.length; index++) shared.set(index, values[index]);\n        return shared;\n    }\n");
        }
        return code.append("}\n").toString();
    }

    /** The Java source of the record or enum for each struct and enum, by its name: those that native code has too, or the others. */
    Map<String, String> records(boolean flat) {
        var result = new LinkedHashMap<String, String>();
        for (var struct : structs.values()) {
            if (struct.flat() != flat) continue;
            result.put(struct.name, head() + "/** The " + struct.item.kind() + " {@code " + struct.name + "} of " + struct.item.module().file.getFileName() + ". */\npublic "
                    + (struct.isEnum() ? "enum " + struct.name + " { " + struct.fields.stream().map(Field::java).collect(Collectors.joining(", ")) + " }\n"
                    : "record " + struct.name + "(" + struct.fields.stream().map(field -> RustPack.java(field.type()) + " " + field.java()).collect(Collectors.joining(", ")) + ") {}\n"));
        }
        return result;
    }

    private String head() {
        return "// Generated by RJC from " + path.getFileName() + ", SHA-256 " + digest + "\n" + (packageName.isEmpty() ? "" : "package " + packageName + ";\n\n");
    }

    /** The name and the Java source of the class that writes and reads values as bytes; null when none cross so. */
    Map.Entry<String, String> packing() {
        return pack.isEmpty() ? null : Map.entry(pack.className(), head() + pack.java());
    }

    String conversion(String kind, String struct) {
        return "__rjc_" + kind + "_" + className + "_" + struct;
    }

    /**
     * The struct of each record that RJC generated ({@code layouts}, by the record's name) and the user's struct, each made from
     * the other field by field. Where rustc gives both the same layout, a slice of the one is lent as a slice of the other.
     */
    private void structs(StringBuilder code, Map<String, String> layouts) {
        for (var struct : structs.values()) {
            String name = struct.name, record = conversion("type", name), user = user(struct);
            code.append("type ").append(conversion("own", name)).append(" = ").append(user).append(";\n");
            if (struct.isEnum()) {
                code.append("#[inline]\nfn ").append(conversion("in", name)).append("(place: i32) -> ").append(user).append(" {\n    match place {\n");
                for (int index = 0; index < struct.fields.size(); index++) code.append("        ").append(index).append(" => ").append(user).append("::").append(struct.fields.get(index).rust()).append(",\n");
                code.append("        _ => unreachable!(\"no value of ").append(name).append("\"),\n    }\n}\n#[inline]\nfn ").append(conversion("out", name)).append("(value: &").append(user)
                        .append(") -> i32 {\n    match value {\n");
                for (int index = 0; index < struct.fields.size(); index++) code.append("        ").append(user).append("::").append(struct.fields.get(index).rust()).append(" => ").append(index).append(",\n");
                code.append("    }\n}\n");
            }
            if (!struct.flat()) continue;
            var in = new ArrayList<String>();
            var out = new ArrayList<String>();
            var same = new ArrayList<>(List.of("core::mem::size_of::<" + user + ">() == core::mem::size_of::<" + record + ">()",
                    "core::mem::align_of::<" + user + ">() == core::mem::align_of::<" + record + ">()"));
            for (int index = 0; index < struct.fields.size(); index++) {
                var field = struct.fields.get(index);
                var scalar = field.type() instanceof Type.Num number ? SCALARS.get(number.rust()) : null;
                String nested = field.type() instanceof Type.Named named ? named.struct().name : null;
                in.add(field.rust() + ": " + (scalar == null ? conversion("in", nested) + "(value.field" + index + ")" : scalar.in().formatted("value.field" + index)));
                out.add("field" + index + ": " + (scalar == null ? conversion("out", nested) + "(&value." + field.rust() + ")" : scalar.out().formatted("value." + field.rust())));
                same.add("core::mem::offset_of!(" + user + ", " + field.rust() + ") == core::mem::offset_of!(" + record + ", field" + index + ")");
                // Not every int is a char, and a size is checked: Java's bits are not read as those in place.
                if (scalar == null) same.add(conversion("SAME", nested));
                else if (!inPlace(field.type())) same.add("false");
            }
            code.append("type ").append(record).append(" = ").append(layouts.get(name)).append(";\n#[allow(non_upper_case_globals)]\nconst ")
                    .append(conversion("SAME", name)).append(": bool = ").append(String.join("\n    && ", same)).append(";\n#[inline]\nfn ")
                    .append(conversion("in", name)).append("(value: ").append(record).append(") -> ").append(user).append(" {\n    ").append(user).append(" { ")
                    .append(String.join(", ", in)).append(" }\n}\n#[inline]\nfn ").append(conversion("out", name)).append("(value: &").append(user).append(") -> ")
                    .append(record).append(" {\n    ").append(record).append(" { ").append(String.join(", ", out)).append(" }\n}\n#[inline]\nfn ")
                    .append(conversion("lent", name)).append("(values: &[").append(record).append("]) -> __RjcLent<'_, ").append(user).append("> {\n    if ")
                    .append(conversion("SAME", name)).append(" {\n        // SAFETY: size, alignment and the place of every field are equal, and all bits of the fields are values.\n")
                    .append("        __RjcLent::Same(unsafe { core::slice::from_raw_parts(values.as_ptr().cast(), values.len()) })\n    } else {\n")
                    .append("        __RjcLent::Made(values.iter().map(|value| ").append(conversion("in", name)).append("(*value)).collect())\n    }\n}\n");
            if (functions.stream().anyMatch(function -> function.parameters().stream().anyMatch(parameter -> parameter.edge().rust().equals("&mut [" + record + "]")))) {
                code.append("const _: () = assert!(").append(conversion("SAME", name)).append(", \"write #[repr(C)] before struct ").append(name)
                        .append(": Rust changes the elements in place, so they need the layout that Java has\");\n#[inline]\nfn ").append(conversion("lent_mut", name))
                        .append("(values: &mut [").append(record).append("]) -> &mut [").append(user).append("] {\n")
                        .append("    // SAFETY: as above, and every value of the user's struct is one of the record's.\n")
                        .append("    unsafe { core::slice::from_raw_parts_mut(values.as_mut_ptr().cast(), values.len()) }\n}\n");
            }
        }
    }

    private static boolean inPlace(Type type) {
        return !(type instanceof Type.Num number) || !Set.of("char", "usize").contains(number.rust());
    }

    /** What the calls of every file use. */
    static String support(java.util.Collection<RustFile> files) {
        var code = new StringBuilder();
        if (files.stream().anyMatch(file -> file.structs.values().stream().anyMatch(Struct::flat))) {
            code.append("""
                    #[allow(dead_code)]
                    enum __RjcLent<'a, T> {
                        Same(&'a [T]),
                        Made(Vec<T>),
                    }
                    impl<T> core::ops::Deref for __RjcLent<'_, T> {
                        type Target = [T];
                        #[inline]
                        fn deref(&self) -> &[T] {
                            match self {
                                __RjcLent::Same(values) => values,
                                __RjcLent::Made(values) => values,
                            }
                        }
                    }
                    """);
        }
        if (files.stream().anyMatch(file -> !file.pack.isEmpty())) code.append(RustPack.support());
        // A Java array of native code has the signed type, the user's slice its own.
        for (var entry : new java.util.TreeMap<>(SCALARS).entrySet()) {
            String type = entry.getKey(), carrier = entry.getValue().carrier();
            if (files.stream().flatMap(file -> file.functions.stream()).flatMap(function -> function.parameters().stream())
                    .noneMatch(parameter -> twin(parameter.edge()) && parameter.edge().rust().endsWith("[" + type + "]"))) continue;
            code.append("""
                    const _: () = assert!(core::mem::size_of::<%1$s>() == core::mem::size_of::<%2$s>() && core::mem::align_of::<%1$s>() == core::mem::align_of::<%2$s>());
                    #[inline]
                    fn __rjc_bits_%1$s(values: &[%2$s]) -> &[%1$s] {
                        // SAFETY: integers of one size, checked above.
                        unsafe { core::slice::from_raw_parts(values.as_ptr().cast(), values.len()) }
                    }
                    #[inline]
                    fn __rjc_bits_mut_%1$s(values: &mut [%2$s]) -> &mut [%1$s] {
                        // SAFETY: as above.
                        unsafe { core::slice::from_raw_parts_mut(values.as_mut_ptr().cast(), values.len()) }
                    }
                    """.formatted(type, carrier));
        }
        return code.toString();
    }

    /** Whether the parameter is a slice whose elements native Java has under a signed type. */
    private static boolean twin(Edge edge) {
        return edge.array() != null && !edge.shared() && SCALARS.values().stream().noneMatch(scalar -> edge.rust().endsWith("[" + scalar.carrier() + "]"));
    }

    /** The user's file as a module, and for each function the call of it. A panic unwinds to the guard of the exported function. */
    String rust(Map<String, String> layouts) {
        var code = new StringBuilder("\n// SHA-256 ").append(digest).append('\n');
        if (!crate) {
            code.append("#[allow(dead_code)]\n#[path = r#\"").append(path.toString().replace('\\', '/')).append("\"#]\nmod ").append(MODULE).append(className).append(";\n");
        }
        structs(code, layouts);
        if (!pack.isEmpty()) code.append(pack.rust());
        for (var function : functions) {
            called(code, function, false);
            if (packed.containsKey(function.javaName())) called(code, packed.get(function.javaName()), false);
            if (function.parameters().stream().anyMatch(parameter -> twin(parameter.edge()))) called(code, function, true);
        }
        return code.toString();
    }

    /** arrays: the slices are Java arrays that native code lends. */
    private void called(StringBuilder code, Function function, boolean arrays) {
        var passed = new ArrayList<String>();
        var declared = new ArrayList<String>();
        for (var parameter : function.parameters()) {
            var edge = parameter.edge();
            String name = "a" + passed.size(), type = edge.rust();
            if (arrays && twin(edge)) {
                String element = type.substring(type.indexOf('[') + 1, type.length() - 1);
                declared.add(name + ": " + type.replace("[" + element + "]", "[" + SCALARS.get(element).carrier() + "]"));
                name = (type.startsWith("&mut ") ? "__rjc_bits_mut_" : "__rjc_bits_") + element + "(" + name + ")";
            } else {
                declared.add(name + ": " + type);
            }
            passed.add(edge.convert().formatted(name));
        }
        String call = (crate ? RustCrate.name(className) : MODULE + className) + "::" + function.rustName() + "(" + String.join(", ", passed) + ")", parameters = String.join(", ", declared);
        if (function.part() == null || function.direct()) called(code, arrays ? function.target(true) : function.target(), parameters, function.result(), call, function.fails());
        if (function.part() != null && !arrays) called(code, function.partTarget(), parameters, function.part(), call, function.fails());
    }

    private static void called(StringBuilder code, String name, String parameters, Edge result, String call, boolean fails) {
        code.append("#[inline]\nfn ").append(name).append('(').append(parameters).append(") -> Result<").append(result.rust()).append(", JavaFault> {\n    ");
        // Converted inside: the value may borrow from what the call was given.
        if (fails) code.append("__rjc_catch(move || ").append(call).append(".map(|value| ").append(result.convert().formatted("value")).append("))?.map_err(__rjc_failed)");
        else code.append("__rjc_catch(move || ").append(result.convert().formatted(call)).append(')');
        code.append("\n}\n");
    }

    private List<Function> functions() {
        var result = new ArrayList<Function>();
        var names = new HashMap<String, Integer>();
        for (int index : root.outer()) {
            // pub(crate) and other limited functions are not for Java.
            if (!RustModule.at(root.tokens, index).equals("fn") || !open(root, index)) continue;
            result.add(function(root, index, RustModule.at(root.tokens, index + 1), names));
        }
        for (var passed : root.passedOn().entrySet()) result.add(function(passed.getValue().module(), passed.getValue().index(), passed.getKey(), names));
        if (result.isEmpty()) throw new UnsupportedJava(path + ": no pub fn that Java could call");
        return List.copyOf(result);
    }

    private static boolean packs(Function function) {
        return IntStream.range(0, function.parameters().size()).anyMatch(index -> function.parameters().get(index).edge().shared() && !function.writes(index));
    }

    /** Shared memory for one call would cost more than the copy: closing it stops the threads of the JVM for a moment. */
    private Function packed(Function function) {
        var parameters = new ArrayList<Parameter>();
        for (int index = 0; index < function.parameters().size(); index++) {
            var parameter = function.parameters().get(index);
            var edge = parameter.edge();
            if (edge.shared() && !function.writes(index)) {
                var list = new Type.Many(new Type.Named(structs.get(edge.element())));
                String made = "__rjc_unpacked::<" + pack.rust(list) + ">(%s)";
                edge = new Edge(edge.array(), "&[u8]", (edge.convert().startsWith("&") ? "&" : "") + made, null, SLICES + "SliceU8", pack.writes(list));
            }
            parameters.add(new Parameter(parameter.name(), edge));
        }
        return new Function(function.target() + "_packed", function.rustName(), function.javaName() + "_packed", function.line(), parameters,
                function.result(), function.part() == null ? function.result() : function.part(), function.fails());
    }

    private static boolean open(RustModule module, int fn) {
        int start = module.start(fn);
        return RustModule.at(module.tokens, start).equals("pub") && !RustModule.at(module.tokens, start + 1).equals("(");
    }

    /** Reads the function at a fn. exported is its name in the root of the source. */
    private Function function(RustModule module, int fn, String exported, Map<String, Integer> names) {
        var tokens = module.tokens;
        var place = tokens.get(fn);
        String name = RustModule.at(tokens, fn + 1);
        for (int index = module.start(fn) + 1; index < fn; index++) {
            String word = RustModule.at(tokens, index);
            if (word.equals("unsafe")) throw refused(module, place, "pub unsafe fn " + name + ": Java cannot promise what it asks of its caller. " + PRIVATE);
            if (!word.equals("const")) throw refused(module, place, "pub " + word + " fn " + name + " is not a function that Java can call. " + PRIVATE);
        }
        int position = fn + 2;
        if (RustModule.at(tokens, position).equals("<")) {
            // Lifetimes are no types to choose.
            while (!RustModule.at(tokens, ++position).equals(">")) {
                String token = RustModule.at(tokens, position);
                if (!token.startsWith("'") && !Set.of(",", ":", "+").contains(token)) throw refused(module, place, name + " is generic: Java needs one type for each parameter. " + PRIVATE);
            }
            position++;
        }
        position++;
        String java = camel(exported, false);
        if (!javaName(java) || OBJECT.contains(java)) throw refused(module, place, exported + " has no Java name: " + java + " is taken in Java. " + PRIVATE);
        if (names.put(java, place.line()) != null) throw refused(module, place, "two functions would have the Java name " + java);
        var parameters = new ArrayList<Parameter>();
        var used = new HashSet<String>();
        while (!RustModule.at(tokens, position).equals(")")) {
            while (RustModule.at(tokens, position).equals("#")) position = RustModule.group(module.file, tokens, position + 1) + 1;
            int colon = position;
            while (!RustModule.at(tokens, colon).equals(":")) {
                colon = Set.of("(", "[", "{").contains(RustModule.at(tokens, colon)) ? RustModule.group(module.file, tokens, colon) + 1 : colon + 1;
                if (colon >= tokens.size()) throw refused(module, place, "the parameters of " + name + " could not be read");
            }
            int end = RustModule.type(module.file, tokens, colon + 1);
            String type = RustModule.join(tokens, colon + 1, end), parameter = camel(RustModule.at(tokens, colon - 1), false);
            if (!javaName(parameter) || !used.add(parameter)) used.add(parameter = "arg" + parameters.size());
            boolean kept = tokens.subList(colon + 1, end).stream().anyMatch(token -> token.text().equals("'static"));
            var edge = kept ? null : parameter(type, module, tokens.get(colon + 1));
            if (edge == null) {
                throw refused(module, tokens.get(colon + 1), "a parameter of " + name + " has the type " + (kept ? type.replace("&", "&'static ") : type) + ". Java can pass " + PASSED + ". " + PRIVATE);
            }
            parameters.add(new Parameter(parameter, edge));
            position = RustModule.at(tokens, end).equals(",") ? end + 1 : end;
        }
        Edge returned = new Edge("void", "()", "%s", null);
        Edge part = null;
        boolean fails = false;
        if (RustModule.at(tokens, position + 1).equals("->")) {
            var line = tokens.get(position + 2);
            String type = RustModule.join(tokens, position + 2, RustModule.type(module.file, tokens, position + 2));
            // Result<T, E>, and an alias of it with the error left out, as std::io::Result<T>.
            if (type.matches("(.*::)?Result<.*>")) {
                fails = true;
                int inner = position + 2;
                while (!RustModule.at(tokens, inner).equals("<")) inner++;
                type = RustModule.join(tokens, inner + 1, RustModule.type(module.file, tokens, inner + 1));
            }
            String value = inside(type, "Option<", ">");
            part = value == null ? null : part(value, module, line);
            returned = part != null ? option(value, module, line) : result(type, module, line);
            if (returned == null) {
                var whole = received(type, module, line);
                if (whole == null) throw refused(module, line, name + " returns " + type + ". Java can receive " + RECEIVED + ". " + PRIVATE);
                part = new Edge("byte[]", "Vec<i8>", "__rjc_packed(&%s)", null, null, pack.reads(whole));
                returned = new Edge(RustPack.java(whole), null, null, null);
            } else if (returned.wire() != null) {
                part = new Edge(returned.wire(), returned.rust(), returned.convert(), null, null, returned.pass());
                returned = new Edge(returned.java(), null, null, null);
            }
        }
        if (part == null && parameters.stream().anyMatch(parameter -> parameter.edge().wire() != null)) part = returned;
        return new Function(CALL + className + "_" + exported, exported, java, place.line(), List.copyOf(parameters), returned, part, fails);
    }

    private static UnsupportedJava refused(RustModule module, RustModule.Token place, String reason) {
        return RustModule.refused(module.file, place, reason);
    }

    private static final String PRIVATE = "If Java does not need it, write pub(crate) fn or fn.";
    private static final String VALUES = "bool, char, i8 to i64, u8 to u64, isize, usize, f32, f64, String, a pub struct of the source, an enum of it whose values have no fields,"
            + " and Vec<T> and Option<T> of all these";
    private static final String PASSED = VALUES + ", each also as &T, &[T] for a Vec<T>, &str, Option<&str>, &[&str], and &mut [T] of numbers and of structs with only numbers";
    private static final String RECEIVED = "nothing, " + VALUES + ", also borrowed, and Result of all these";

    /** The Java name of the type when it is a struct of numbers, or null. */
    private String flat(String type, RustModule module, RustModule.Token place) {
        return read(type, module, place) instanceof Type.Named named && named.struct().flat() ? named.struct().name : null;
    }

    private Edge parameter(String type, RustModule module, RustModule.Token place) {
        var scalar = SCALARS.get(type);
        if (scalar != null) return new Edge(scalar.java(), scalar.carrier(), scalar.in(), null);
        if (type.equals("&str")) return new Edge("String", "&str", "%s", null);
        if (type.equals("String")) return new Edge("String", "&str", "String::from(%s)", null);
        String lent = type.startsWith("&") && !type.startsWith("&mut ") ? "&" : "", value = type.substring(lent.length());
        if (read(value, module, place) instanceof Type.Named named && (named.struct().flat() || named.struct().isEnum())) {
            String name = named.struct().name, convert = lent + conversion("in", name) + "(%s)";
            return named.struct().isEnum() ? new Edge(name, "i32", convert, null, "int", "%s.ordinal()") : new Edge(name, conversion("type", name), convert, null);
        }
        for (String[] form : new String[][] {{"&[", "]", "&[", "%s"}, {"&mut [", "]", "&mut [", "%s"}, {"Vec<", ">", "&[", "Vec::from(%s)"}}) {
            String element = inside(type, form[0], form[1]);
            if (element == null) continue;
            var number = SCALARS.get(element);
            boolean writes = !form[2].equals("&[");
            if (number != null && number.slice() != null) {
                return new Edge(SLICES + (writes ? "SliceMut" : "Slice") + number.slice(), form[2] + element + "]", form[3], number.java() + "[]");
            }
            String flat = flat(element, module, place);
            if (flat == null) break;
            if (writes && !changed(structs.get(flat))) {
                throw refused(module, place, flat + " has a char or usize in it, and not every Java value is one: Rust cannot change these elements in place. "
                        + "Return a Vec<" + flat + ">, or use u32 or u64 in the struct");
            }
            return new Edge(SHARED + (writes ? "Array<" : "View<") + flat + ">", form[2] + conversion("type", flat) + "]",
                    writes ? conversion("lent_mut", flat) + "(%s)" : form[0].equals("Vec<") ? "%s.iter().map(|value| " + conversion("in", flat) + "(*value)).collect()"
                            : "&" + conversion("lent", flat) + "(%s)", flat + "[]");
        }
        // As bytes. A borrow is one of the value that is made of them.
        String list = inside(type, "&[", "]");
        var whole = type.equals("&[&str]") ? new Type.Many(new Type.Text()) : type.equals("Option<&str>") ? new Type.Maybe(new Type.Text())
                : list != null ? read("Vec<" + list + ">", module, place) : read(value, module, place);
        if (whole == null) return null;
        String made = "__rjc_unpacked::<" + pack.rust(whole) + ">(%s)";
        return new Edge(RustPack.java(whole), "&[u8]", type.equals("&[&str]") ? "&" + made + ".iter().map(String::as_str).collect::<Vec<_>>()"
                : type.equals("Option<&str>") ? made + ".as_deref()" : (lent.isEmpty() ? "" : "&") + made, null, SLICES + "SliceU8", pack.writes(whole));
    }

    /** Whether all fields of the struct can be changed where Java has them. */
    private static boolean changed(Struct struct) {
        return struct.fields.stream().allMatch(field -> field.type() instanceof Type.Named named ? changed(named.struct()) : inPlace(field.type()));
    }

    /** A result that crosses as it is; an enum has a wire type. */
    private Edge result(String type, RustModule module, RustModule.Token place) {
        if (type.equals("()")) return new Edge("void", "()", "%s", null);
        var scalar = SCALARS.get(type);
        if (scalar != null) return new Edge(scalar.java(), scalar.carrier(), scalar.out(), null);
        if (type.equals("&str")) return new Edge("String", "String", "String::from(%s)", null);
        if (type.equals("String")) return new Edge("String", "String", "%s", null);
        boolean lent = type.startsWith("&");
        if (read(lent ? type.substring(1) : type, module, place) instanceof Type.Named named && (named.struct().flat() || named.struct().isEnum())) {
            String name = named.struct().name, convert = conversion("out", name) + (lent ? "(%s)" : "(&%s)");
            return named.struct().isEnum() ? new Edge(name, "i32", convert, null, "int", pack.value(named.struct(), "%s")) : new Edge(name, conversion("type", name), convert, null);
        }
        String owned = inside(type, "Vec<", ">");
        String element = owned != null ? owned : inside(type, "&[", "]");
        if (element == null) return null;
        var number = SCALARS.get(element);
        if (number != null && number.slice() != null) {
            return new Edge(number.java() + "[]", "Vec<" + number.carrier() + ">", !number.twin(element) ? owned != null ? "%s" : "Vec::from(%s)"
                    : owned != null ? "%s.into_iter().map(|value| " + number.out().formatted("value") + ").collect()"
                    : "%s.iter().map(|value| " + number.out().formatted("*value") + ").collect()", null);
        }
        String flat = flat(element, module, place);
        return flat == null ? null : new Edge(flat + "[]", "Vec<" + conversion("type", flat) + ">", "%s.iter().map(" + conversion("out", flat) + ").collect()", null);
    }

    static final String OPTION = "dev.rjc.rust.core.option.Option";
    private static final String FIRST = "rjcPart.length == 0 ? " + OPTION + ".none() : " + OPTION + ".some(rjcPart[0])";

    /** What crosses for an Option of this type, and null when it crosses as bytes. */
    private Edge part(String type, RustModule module, RustModule.Token place) {
        var scalar = SCALARS.get(type);
        if (scalar != null) return type.equals("bool") ? null : new Edge(scalar.java() + "[]", "Vec<" + scalar.carrier() + ">", "%s" + mapped(scalar) + ".into_iter().collect()", null, null, FIRST);
        if (type.equals("String") || type.equals("&str")) {
            return new Edge("String", "String", "%s.map_or(String::new(), |text| format!(\"+{text}\"))", null, null, "rjcPart.isEmpty() ? " + OPTION + ".none() : " + OPTION + ".some(rjcPart.substring(1))");
        }
        String flat = flat(type, module, place);
        return flat == null ? null : new Edge(flat + "[]", "Vec<" + conversion("type", flat) + ">", "%s.iter().map(" + conversion("out", flat) + ").collect()", null, null, FIRST);
    }

    private static String mapped(Scalar scalar) {
        return scalar.out().equals("%s") ? "" : ".map(|value| " + scalar.out().formatted("value") + ")";
    }

    private Edge option(String type, RustModule module, RustModule.Token place) {
        var scalar = SCALARS.get(type);
        if (scalar != null) return new Edge(OPTION + "<" + scalar.box() + ">", "Option<" + scalar.carrier() + ">", "%s" + mapped(scalar), null);
        String flat = flat(type, module, place);
        if (flat != null) return new Edge(OPTION + "<" + flat + ">", "Option<" + conversion("type", flat) + ">", "%s.as_ref().map(" + conversion("out", flat) + ")", null);
        return new Edge(OPTION + "<String>", "Option<String>", "%s.map(String::from)", null);
    }

    private static String inside(String type, String open, String close) {
        return type.startsWith(open) && type.endsWith(close) ? type.substring(open.length(), type.length() - close.length()) : null;
    }

    /** A result that crosses as bytes, where a borrowed value is written as an owned one is; or null. */
    private Type received(String type, RustModule module, RustModule.Token place) {
        if (type.equals("str")) return new Type.Text();
        if (type.startsWith("&") && !type.startsWith("&mut ")) return received(type.substring(1), module, place);
        String list = inside(type, "Vec<", ">");
        if (list == null) list = inside(type, "[", "]");
        var element = list == null ? null : received(list, module, place);
        if (list != null) return element == null ? null : new Type.Many(element);
        String value = inside(type, "Option<", ">");
        var held = value == null ? null : received(value, module, place);
        if (value != null) return held == null ? null : new Type.Maybe(held);
        return read(type, module, place);
    }

    /** An owned type, as a field has it, or null. */
    private Type read(String type, RustModule module, RustModule.Token place) {
        if (SCALARS.containsKey(type)) return new Type.Num(type);
        if (type.equals("String")) return new Type.Text();
        for (boolean many : new boolean[] {true, false}) {
            String inner = inside(type, many ? "Vec<" : "Option<", ">");
            if (inner == null) continue;
            var element = read(inner, module, place);
            return element == null ? null : many ? new Type.Many(element) : new Type.Maybe(element);
        }
        if (!type.matches("\\w+(::\\w+)*")) return null;
        var item = module.find(List.of(type.split("::")));
        return item == null || item.kind().equals("fn") ? null : new Type.Named(struct(item, module, place));
    }

    /** Reads a struct or enum, with the types of its fields. One that Java cannot have is refused, not taken for another type. */
    private Struct struct(RustModule.Item item, RustModule from, RustModule.Token place) {
        String name = item.name();
        var known = structs.get(name);
        var tokens = item.module().tokens;
        int index = item.index();
        var line = tokens.get(index);
        String what = item.kind() + " " + name;
        if (known != null) {
            if (known.item.module() == item.module() && known.item.index() == index) return known;
            throw refused(item.module(), line, "there are two types with the name " + name + ", and Java would have one: the other is in " + known.item.module().file);
        }
        var struct = new Struct(item);
        String before = RustModule.at(tokens, index - 1);
        if (!before.equals("pub") && !before.equals(")")) throw refused(item.module(), line, what + " is not pub, and Java sees it through " + from.file.getFileName() + ":" + place.line());
        if (before.equals(")")) struct.limited = line.line();
        if (!RustModule.at(tokens, index + 2).equals("{")) {
            throw refused(item.module(), line, struct.isEnum() ? what + " has type parameters" : what + " is no Java record: one has named fields, and no lifetimes or type parameters");
        }
        if (!javaName(name) || name.equals(className) || name.equals(pack.className()) || known(name)) throw refused(item.module(), line, what + " has no Java name: " + name + " is taken in Java");
        structs.put(name, struct);
        var used = new HashSet<String>();
        int position = index + 3;
        while (!RustModule.at(tokens, position).equals("}")) {
            while (RustModule.at(tokens, position).equals("#")) position = RustModule.group(item.module().file, tokens, position + 1) + 1;
            var start = tokens.get(position);
            if (struct.isEnum()) {
                String java = start.text().replaceAll("(?<=[a-z0-9])(?=[A-Z])", "_").toUpperCase(Locale.ROOT);
                if (Set.of("(", "{").contains(RustModule.at(tokens, position + 1))) throw refused(item.module(), start, "the value " + start.text() + " of " + name + " has fields, and a Java enum has none");
                if (!java.matches("[A-Z][A-Z0-9_]*") || !used.add(java)) throw refused(item.module(), start, "the value " + start.text() + " of " + name + " has no Java name of its own: " + java);
                struct.fields.add(new Field(start.text(), java, null));
                // Its number, if it has one, stays in Rust.
                while (!Set.of(",", "}").contains(RustModule.at(tokens, position))) {
                    position = Set.of("(", "[", "{").contains(RustModule.at(tokens, position)) ? RustModule.group(item.module().file, tokens, position) + 1 : position + 1;
                }
                if (RustModule.at(tokens, position).equals(",")) position++;
                continue;
            }
            if (!start.text().equals("pub")) {
                throw refused(item.module(), start, "the field " + start.text() + " of " + name + " is not pub, and Java makes and reads whole records");
            }
            position++;
            if (RustModule.at(tokens, position).equals("(")) {
                struct.limited = start.line();
                position = RustModule.group(item.module().file, tokens, position) + 1;
            }
            String field = RustModule.at(tokens, position), java = camel(field, false);
            if (!RustModule.at(tokens, position + 1).equals(":")) throw refused(item.module(), start, "the fields of " + name + " could not be read");
            if (!javaName(java) || OBJECT.contains(java)) throw refused(item.module(), start, "the field " + field + " of " + name + " has no Java name: " + java + " is taken in Java");
            if (!used.add(java)) throw refused(item.module(), start, "two fields of " + name + " would have the Java name " + java);
            int end = RustModule.at(tokens, position + 2).equals("}") ? position + 2 : field(item.module(), position + 2);
            String type = RustModule.join(tokens, position + 2, end);
            var read = read(type, item.module(), start);
            if (read == null) throw refused(item.module(), start, "the field " + field + " of " + name + " has the type " + type + ". A field that Java has too is one of: " + VALUES);
            struct.fields.add(new Field(field, java, read));
            position = RustModule.at(tokens, end).equals(",") ? end + 1 : end;
        }
        if (struct.fields.isEmpty()) throw refused(item.module(), line, what + " has no " + (struct.isEnum() ? "values" : "fields") + ": there is nothing to pass");
        if (struct.in(struct, new HashSet<>())) throw refused(item.module(), line, what + " holds itself");
        return struct;
    }

    /** The place after the type of a field: its comma, or the brace of the struct. */
    private static int field(RustModule module, int start) {
        int angle = 0;
        for (int index = start; index < module.tokens.size(); index++) {
            String token = RustModule.at(module.tokens, index);
            if (angle == 0 && Set.of(",", "}").contains(token)) return index;
            if (token.equals("<")) angle++;
            else if (token.equals(">")) angle--;
            else if (token.equals("(") || token.equals("[")) index = RustModule.group(module.file, module.tokens, index);
        }
        throw refused(module, module.tokens.get(start), "a type has no end");
    }

    /** Whether Java, or the generated class, means something else by this name. */
    private static boolean known(String name) {
        try {
            Class.forName("java.lang." + name, false, null);
            return true;
        } catch (ClassNotFoundException | LinkageError free) {
            return false;
        }
    }

    /** snake_case as Java writes it: kinetic_energy is kineticEnergy, and for a class KineticEnergy. */
    private static String camel(String name, boolean type) {
        String joined = Arrays.stream(name.split("[_-]")).filter(part -> !part.isEmpty())
                .map(part -> Character.toUpperCase(part.charAt(0)) + part.substring(1)).collect(Collectors.joining());
        return type || joined.isEmpty() ? joined : Character.toLowerCase(joined.charAt(0)) + joined.substring(1);
    }

    private static boolean javaName(String name) {
        return name.matches("[A-Za-z][A-Za-z0-9]*") && !javax.lang.model.SourceVersion.isKeyword(name);
    }
}
