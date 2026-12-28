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
 * method. A public struct in a signature becomes a Java record, an enum a Java enum, or a sealed interface with a
 * record for each value when these have fields. Methods of those types become methods in Java. A type with private fields is an object that Java holds and closes. Only signatures and those types are read here. The generated call has the types that were read, so rustc refuses a wrong reading.
 */
final class RustFile {
    /** The module of a user's file in the generated library, and the functions that call its functions: with the class name after them. */
    private static final String MODULE = "__rjc_file_";
    private static final String CALL = "__rjc_call_";
    private static final String SLICES = "dev.rjc.rust.primitive.slice.";
    /** The private method of the class that copies Java records to shared memory. No method of a Rust function has an underscore. */
    static final String COPIES = "rjc_shared";
    private static final String SHARED = "dev.rjc.runtime.bridge.Shared";

    /**
     * A Rust type at the edge: its Java type, the type RJC passes, and the Rust expression between that and the user's type.
     * array is the Java array that a second method takes in its place, or null. wire is the Java type that native code has when
     * it is another one, or null; pass is the Java expression into it, and for a result out of it. held is null, or how Rust has an
     * object of Java for the call: OWN, or lent with & or &mut.
     */
    record Edge(String java, String rust, String convert, String array, String wire, String pass, String held) {
        Edge(String java, String rust, String convert, String array, String wire, String pass) {
            this(java, rust, convert, array, wire, pass, null);
        }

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

    /**
     * A type whose values cross: a number, bool or char, a text, a struct or enum of the user, a list, a value that may be missing,
     * a value in a Box, an array of a fixed length, a tuple, and a map or set of the standard library (value is null for a set).
     */
    sealed interface Type {
        record Num(String rust) implements Type {}
        record Text() implements Type {}
        record Named(Struct struct) implements Type {}
        record Many(Type element) implements Type {}
        record Maybe(Type value) implements Type {}
        record Boxed(Type value) implements Type {}
        record Row(Type element, int count) implements Type {}
        record Tuple(List<Type> parts) implements Type {}
        record Table(String rust, Type key, Type value) implements Type {}
    }

    /** A field of a struct, or a value of an enum, which has no type but may have fields: parts is null when it is only a name. */
    record Field(String rust, String java, Type type, List<Field> parts, List<String> doc) {}

    /** A public struct or enum that a public function names: a Java record or enum of the same name. */
    static final class Struct {
        final String name;
        final RustModule.Item item;
        final List<Field> fields = new ArrayList<>();
        /** The functions of its impl blocks that Java can call. */
        final List<Function> methods = new ArrayList<>();
        /** Why it is an object, whose value stays in Rust, and no record or enum; null when it is one of these. */
        private String object;
        /** The line of something that only its own crate sees, or 0. */
        private int limited;

        private Struct(RustModule.Item item) {
            this.name = item.name();
            this.item = item;
        }

        /** Whether it is an enum in Java too. */
        boolean isEnum() {
            return item.kind().equals("enum") && !isChoice() && !isObject();
        }

        boolean isObject() {
            return object != null;
        }

        /** Whether it is an enum with fields in its values. */
        boolean isChoice() {
            return fields.stream().anyMatch(field -> field.parts() != null);
        }

        /** All fields, those of an enum's values too. */
        private java.util.stream.Stream<Field> all() {
            return fields.stream().flatMap(field -> field.parts() != null ? field.parts().stream() : field.type() == null ? java.util.stream.Stream.empty() : java.util.stream.Stream.of(field));
        }

        /** Whether its fields are numbers in the end: then it has a layout that native code and Java share. */
        boolean flat() {
            return item.kind().equals("struct") && !isObject() && fields.stream().allMatch(field -> field.type() instanceof Type.Num || field.type() instanceof Type.Named named && named.struct().flat());
        }

        /** Whether a value of this struct is in the other without a list between them. */
        private boolean in(Struct other, Set<Struct> seen) {
            return seen.add(other) && other.all().anyMatch(field -> field.type() instanceof Type.Named named && (named.struct() == this || in(named.struct(), seen)));
        }
    }

    record Parameter(String name, Edge edge) {}

    /**
     * part is null when the public Java method is the native one. Else a private native method takes and gives what crosses, and the
     * public one is Java code around it: an Option of a number is an array of no element or one, an enum its place, a value with
     * texts its bytes. result has no Rust type when native code cannot have it. fails: the function gives a Result, whose Err is thrown.
     * owner is the type of a method; self says how the method takes a value of it, and is empty when it takes none.
     */
    record Function(String target, String rustName, String javaName, int line, List<Parameter> parameters, Edge result, Edge part, boolean fails, Struct owner, String self, List<String> doc) {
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
    /** Why Java does not have a method or type, by the names that Java would use. */
    private final Map<String, String> skipped = new LinkedHashMap<>();
    /** What Self is in the declaration that is read. */
    private Struct self;
    /** Whether the source is compiled as a crate of its own (RustCrate). */
    private final boolean crate;
    /** Whether it names crates of others (RustCrates). */
    final boolean usesCrates;

    private RustFile(Path path, String text, String packageName, String className) {
        this.path = path;
        this.digest = NativeJarPackager.sha256(text.getBytes(StandardCharsets.UTF_8));
        this.packageName = packageName;
        this.className = className;
        this.root = RustModule.root(path, text);
        this.pack = new RustPack(this);
        this.functions = functions();
        for (var function : functions) if (packs(function)) packed.put(function.javaName(), packed(function));
        this.usesCrates = !RustCrates.named(path, text).isEmpty();
        this.crate = usesCrates || root.needsCrate() || structs.values().stream().anyMatch(struct -> struct.item.module() != root);
        for (var struct : structs.values()) {
            for (var value : struct.fields) {
                if (packageName.isEmpty() && struct.isChoice() && structs.containsKey(value.java())) {
                    throw refused(struct.item.module(), struct.item.module().tokens.get(struct.item.index()), "the value " + value.rust() + " of " + struct.name
                            + " has the name of a type, and Java could not tell them apart. Put the Java files beside this one into a package");
                }
            }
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

    /** What to say after javac's message, when it misses something that this file has and Java does not get. */
    String missing(String message) {
        return !message.contains("cannot find symbol") && !message.contains("cannot be applied") ? "" : skipped.entrySet().stream().filter(entry -> Pattern.compile("\\b" + entry.getKey() + "\\b").matcher(message).find())
                .map(Map.Entry::getValue).distinct().map(reason -> "\n" + reason).collect(Collectors.joining());
    }

    java.util.Collection<Struct> types() {
        return structs.values();
    }

    static boolean is(Path source) {
        return source.getFileName().toString().endsWith(".rs");
    }

    /** Reads a Rust file. Its Java class is in the package of the Java files beside it. */
    static RustFile read(Path source, List<Path> javaSources) throws IOException { return read(source, javaSources, List.of()); }

    /** roots: source folders. A file in one that has no Java file beside it is in the package that its folder names. */
    static RustFile read(Path source, List<Path> javaSources, List<Path> roots) throws IOException {
        Path path = source.toAbsolutePath().normalize();
        String text = Files.readString(path);
        String file = path.getFileName().toString();
        String name = camel(file.substring(0, file.length() - 3), true);
        if (!javaName(name)) throw new UnsupportedJava(path + ": the file name gives the Java class its name, and " + name + " is not one");
        return new RustFile(path, text, packageBeside(path, javaSources, roots), name);
    }

    private static String packageBeside(Path path, List<Path> javaSources, List<Path> roots) throws IOException {
        var found = new TreeSet<String>();
        for (Path beside : javaSources) {
            Path file = beside.toAbsolutePath().normalize();
            if (!path.getParent().equals(file.getParent()) || !file.toString().endsWith(".java")) continue;
            var declared = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;").matcher(Files.readString(file));
            found.add(declared.find() ? declared.group(1) : "");
        }
        if (found.size() > 1) throw new UnsupportedJava(path + ": the Java files beside it are in different packages: " + found);
        if (!found.isEmpty()) return found.first();
        for (Path root : roots) {
            Path folder = root.toAbsolutePath().normalize();
            if (path.startsWith(folder)) return packageOf(folder, path);
        }
        return "";
    }

    static String packageOf(Path root, Path file) {
        return root.equals(file.getParent()) ? "" : root.relativize(file.getParent()).toString().replace('\\', '.').replace('/', '.');
    }

    Function function(String javaName) {
        for (var struct : structs.values()) if (free(struct).equals(javaName)) return new Function(CALL + className + "_" + javaName, null, javaName, 0, List.of(), null, null, false, struct, "", List.of());
        return java.util.stream.Stream.concat(functions.stream(), packed.values().stream()).filter(function -> function.javaName().equals(javaName) || function.part() != null && function.partName().equals(javaName))
                .findFirst().orElseThrow();
    }

    /** The native method that frees an object. */
    private static String free(Struct struct) {
        return "rjc_free_" + struct.name;
    }

    /**
     * Java code that calls the native part of a function and gives the result of the public method. Objects are lent, or
     * given away, for the time of the call; the other arguments are made before it, so that one that fails gives nothing away.
     */
    private static String calling(Function function, java.util.function.Function<Parameter, String> pass) {
        var part = function.part();
        var before = new StringBuilder();
        var after = new StringBuilder();
        var arguments = new ArrayList<String>();
        var objects = function.parameters().stream().filter(parameter -> parameter.edge().held() != null).toList();
        for (int one = 0; one < objects.size(); one++) {
            for (var other : objects.subList(one + 1, objects.size())) {
                if (objects.get(one).edge().held().equals("&") && other.edge().held().equals("&")) continue;
                before.append(HANDLE).append(".distinct(").append(objects.get(one).name()).append(".rjc, ").append(other.name()).append(".rjc);\n        ");
            }
        }
        for (var parameter : function.parameters()) {
            String passed = pass.apply(parameter);
            if (objects.isEmpty()) {
                arguments.add(passed);
                continue;
            }
            before.append(parameter.edge().crossing()).append(" rjcIn").append(arguments.size()).append(" = ").append(passed).append(";\n        ");
            arguments.add("rjcIn" + arguments.size());
        }
        for (var object : objects) after.append(' ').append(object.name()).append(".rjc.").append(object.edge().held().equals(OWN) ? "taken" : "done").append("();");
        boolean nothing = part.java().equals("void");
        String call = (nothing ? "" : part.java() + " rjcPart = ") + function.partName() + "(" + String.join(", ", arguments) + ");"
                + (!nothing ? " return " + part.pass().replace("%s", "rjcPart") + ";" : function.result().java().equals("void") ? "" : " return self;");
        return before + (objects.isEmpty() ? call : "try { " + call + " } finally {" + after + " }");
    }

    /** The Java class. The bodies of its native methods are replaced as those of every native method. */
    String java() {
        var code = new StringBuilder("// Generated by RJC from " + path.getFileName() + ", SHA-256 " + digest + "\n");
        if (!packageName.isEmpty()) code.append("package ").append(packageName).append(";\n\n");
        code.append(RustDocs.javadoc(RustDocs.of(path), "", "The public functions of " + path.getFileName() + ".")).append("public final class ").append(className)
                .append(" {\n    private ").append(className).append("() {}\n");
        for (var function : functions) {
            String declared = function.parameters().stream().map(parameter -> parameter.edge().java() + " " + parameter.name()).collect(Collectors.joining(", "));
            String doc = RustDocs.javadoc(function.doc(), "    ", "");
            String arrayDoc = doc;
            if (function.parameters().stream().anyMatch(parameter -> parameter.edge().array() != null)) {
                // Two methods of one name: say which one is meant for whom.
                var text = new ArrayList<>(function.doc());
                if (!text.isEmpty()) text.add("");
                text.add("This one is for native code. Ordinary Java calls the method of the same name that takes arrays.");
                doc = RustDocs.javadoc(text, "    ", "");
            }
            var part = function.part();
            if (part == null) {
                code.append('\n').append(doc).append("    public static ").append(function.result().java()).append(' ').append(function.javaName()).append('(').append(declared)
                        .append(") {\n        throw new IllegalStateException();\n    }\n");
            } else {
                code.append("\n    private static ").append(part.java()).append(' ').append(function.partName()).append('(').append(function.parameters().stream()
                        .map(parameter -> parameter.edge().crossing() + " " + parameter.name()).collect(Collectors.joining(", ")))
                        .append(") {\n        throw new IllegalStateException();\n    }\n\n").append(doc).append("    @dev.rjc.runtime.Jvm\n    public static ").append(function.result().java())
                        .append(' ').append(function.javaName()).append('(').append(declared).append(") {\n        ")
                        .append(calling(function, parameter -> parameter.edge().pass().formatted(parameter.name()))).append("\n    }\n");
            }
            if (function.parameters().stream().allMatch(parameter -> parameter.edge().array() == null)) continue;
            // The same with Java arrays: a slice borrows one, records are written as bytes, or copied to shared memory and back when Rust may change them.
            var bytes = packed.get(function.javaName());
            if (bytes != null) {
                code.append("\n    private static ").append(bytes.part().java()).append(' ').append(bytes.partName()).append('(').append(bytes.parameters().stream()
                        .map(parameter -> parameter.edge().crossing() + " " + parameter.name()).collect(Collectors.joining(", "))).append(") {\n        throw new IllegalStateException();\n    }\n");
            }
            java.util.function.Function<Parameter, String> pass = parameter -> parameter.edge().array() == null
                    ? bytes == null ? parameter.name() : parameter.edge().pass().formatted(parameter.name())
                    : parameter.edge().shared() ? "rjc_" + parameter.name() : parameter.edge().java() + ".of(" + parameter.name() + ")";
            code.append('\n').append(arrayDoc).append("    @dev.rjc.runtime.Jvm\n    public static ").append(function.result().java()).append(' ').append(function.javaName())
                    .append('(').append(function.parameters().stream().map(parameter -> (parameter.edge().array() == null
                            ? parameter.edge().java() : parameter.edge().array()) + " " + parameter.name()).collect(Collectors.joining(", ")))
                    .append(") {\n        ");
            var ends = new StringBuilder();
            for (int index = 0; index < function.parameters().size(); index++) {
                var parameter = function.parameters().get(index);
                if (!parameter.edge().shared() || !function.writes(index)) continue;
                String name = "rjc_" + parameter.name(), element = parameter.edge().element();
                code.append("try (").append(SHARED).append("Array<").append(element).append("> ").append(name).append(" = rjc_shared(").append(element).append(".class, ")
                        .append(parameter.name()).append(")) { try { ");
                ends.insert(0, " } finally { for (int rjcAt = 0; rjcAt < " + parameter.name() + ".length; rjcAt++) " + parameter.name() + "[rjcAt] = " + name + ".get(rjcAt); } }");
            }
            if (bytes != null) code.append(calling(bytes, pass));
            else code.append(function.result().java().equals("void") ? "" : "return ").append(function.javaName()).append(function.parameters().stream().map(pass).collect(Collectors.joining(", ", "(", ");")));
            code.append(ends).append("\n    }\n");
        }
        for (var struct : structs.values()) {
            if (struct.isObject()) code.append("\n    static void ").append(free(struct)).append("(long address, boolean own) {\n        throw new IllegalStateException();\n    }\n");
        }
        if (functions.stream().anyMatch(function -> IntStream.range(0, function.parameters().size()).anyMatch(index -> function.parameters().get(index).edge().shared() && function.writes(index)))) {
            code.append("\n    @dev.rjc.runtime.Jvm\n    private static <T> ").append(SHARED).append("Array<T> rjc_shared(Class<T> type, T[] values) {\n        ")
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
            String methods = methods(struct), body = methods.isEmpty() ? "}\n" : "\n" + methods + "}\n";
            result.put(struct.name, head() + RustDocs.javadoc(RustDocs.before(struct.item.module(), struct.item.index()), "",
                    "The " + struct.item.kind() + " {@code " + struct.name + "} of " + struct.item.module().file.getFileName() + ".", struct.isObject() || !struct.item.kind().equals("struct") ? Map.of() : docs(struct.fields)) + "public "
                    + (struct.isObject() ? "final class " + struct.name + " implements AutoCloseable {\n    final " + HANDLE + " rjc;\n\n    private " + struct.name + "(" + HANDLE + " rjc) {\n        this.rjc = rjc;\n    }\n\n"
                    + "    /** For the generated classes. The value is freed by its own thread, or by another one when Rust allows that. */\n    static " + struct.name + " rjc_open(long address) {\n"
                    + "        Thread owner = Thread.currentThread();\n        return new " + struct.name + "(" + HANDLE + ".open(address, freed -> " + className + "." + free(struct) + "(freed, Thread.currentThread() == owner)));\n    }\n\n"
                    + "    /** Frees the Rust value. A second call does nothing, and every other one fails then. */\n    @Override\n    public void close() {\n        rjc.close();\n    }\n" + methods + "}\n"
                    : struct.isEnum() ? "enum " + struct.name + (struct.fields.stream().allMatch(value -> value.doc().isEmpty())
                            ? " { " + struct.fields.stream().map(Field::java).collect(Collectors.joining(", ")) + (methods.isEmpty() ? " " : ";")
                            : " {\n" + struct.fields.stream().map(value -> RustDocs.javadoc(value.doc(), "    ", "") + "    " + value.java()).collect(Collectors.joining(",\n")) + (methods.isEmpty() ? "\n" : ";\n")) + body
                    : struct.isChoice() ? "sealed interface " + struct.name + " {\n" + struct.fields.stream().map(value -> RustDocs.javadoc(value.doc(), "    ", "", value.parts() == null ? Map.of() : docs(value.parts())) + "    record " + value.java()
                            + (value.parts() == null ? "()" : components(struct, value.parts())) + " implements " + struct.name + " {}\n").collect(Collectors.joining()) + methods + "}\n"
                    : "record " + struct.name + components(struct, struct.fields) + " {" + body));
        }
        return result;
    }

    /** All Java files of this source by their class: what Java code sees. The packager replaces the bodies of the native methods. */
    Map<String, String> declarations() {
        var result = new LinkedHashMap<>(Map.of(className, java()));
        result.putAll(records(true));
        result.putAll(records(false));
        if (packing() != null) result.put(packing().getKey(), packing().getValue());
        return result;
    }

    /** The comments of the fields that have one, by the names in Java. */
    private static Map<String, List<String>> docs(List<Field> fields) {
        var result = new LinkedHashMap<String, List<String>>();
        for (var field : fields) if (!field.doc().isEmpty()) result.put(field.java(), field.doc());
        return result;
    }

    private String components(Struct struct, List<Field> fields) {
        return fields.stream().map(field -> inside(struct, RustPack.java(field.type())) + " " + field.java()).collect(Collectors.joining(", ", "(", ")"));
    }

    private static final Pattern NAME = Pattern.compile("(?<![\\w.])[A-Z]\\w*");

    /** A Java type as it is written inside the Java type of a struct: the values of an enum hide other types of their names. */
    private String inside(Struct struct, String java) {
        if (!struct.isChoice()) return java;
        return NAME.matcher(java).replaceAll(found -> structs.containsKey(found.group())
                ? packageName.isEmpty() || found.group().equals(struct.name) ? found.group() : packageName + "." + found.group() : "java.lang." + found.group());
    }

    /** The methods that a Java type has for those of its Rust type: they call the class of the file. new is called of. */
    private String methods(Struct struct) {
        var code = new StringBuilder();
        var used = new HashSet<String>();
        for (var method : struct.methods) {
            boolean own = !method.self().isEmpty();
            String name = method.rustName().equals("new") ? "of" : camel(method.rustName(), false);
            var parameters = method.parameters().subList(own ? 1 : 0, method.parameters().size());
            // Some names are Java's. The method of the file's class is there for these.
            if (!javaName(name) || OBJECT.contains(name) || !used.add(name) || struct.isObject() && name.equals("close") && parameters.isEmpty() || struct.isEnum() && Set.of("values", "valueOf", "ordinal", "name", "compareTo", "describeConstable", "getDeclaringClass").contains(name)
                    || !struct.isChoice() && !struct.isEnum() && parameters.isEmpty() && struct.fields.stream().anyMatch(field -> field.java().equals(name))) continue;
            for (boolean arrays : new boolean[] {false, true}) {
                if (arrays && parameters.stream().allMatch(parameter -> parameter.edge().array() == null)) continue;
                code.append(RustDocs.javadoc(method.doc(), "    ", "")).append(struct.flat() ? "    @dev.rjc.runtime.Jvm\n" : "").append("    ").append(struct.isChoice() ? own ? "default " : "" : "public ").append(own ? "" : "static ")
                        .append(inside(struct, method.result().java())).append(' ').append(name).append('(').append(parameters.stream()
                                .map(parameter -> inside(struct, arrays && parameter.edge().array() != null ? parameter.edge().array() : parameter.edge().java()) + " " + parameter.name())
                                .collect(Collectors.joining(", "))).append(") {\n        ").append(method.result().java().equals("void") ? "" : "return ").append(packageName.isEmpty() ? "" : packageName + ".")
                        .append(className).append('.').append(method.javaName()).append('(').append(java.util.stream.Stream.concat(own ? java.util.stream.Stream.of("this") : java.util.stream.Stream.empty(),
                                parameters.stream().map(Parameter::name)).collect(Collectors.joining(", "))).append(");\n    }\n");
            }
        }
        return code.toString();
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
            if (struct.isObject()) {
                // A value that Rust does not let another thread have is not freed by the cleaner's: it stays until the program ends.
                code.append("#[inline]\nfn ").append(CALL).append(className).append('_').append(free(struct)).append("(address: i64, own: bool) -> Result<(), JavaFault> {\n    __rjc_catch(move || {\n")
                        .append("        if own || __RjcSend::<").append(user).append(">::SEND {\n            // SAFETY: from Box::into_raw, and the handle gives it up once.\n            drop(unsafe { Box::from_raw(address as *mut ")
                        .append(user).append(") });\n        }\n    })\n}\n");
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
        if (files.stream().anyMatch(file -> file.structs.values().stream().anyMatch(Struct::isObject))) {
            // The constant of the type itself comes before that of the trait, and is there only for a type that is Send.
            code.append("""
                    struct __RjcSend<T>(core::marker::PhantomData<T>);
                    #[allow(dead_code)]
                    impl<T: Send> __RjcSend<T> {
                        const SEND: bool = true;
                    }
                    trait __RjcNotSend {
                        const SEND: bool = false;
                    }
                    impl<T> __RjcNotSend for __RjcSend<T> {}
                    /** For a method that returns the object it was called on. */
                    #[allow(dead_code)]
                    fn __rjc_itself<T>(value: &T, own: i64) {
                        assert!(core::ptr::eq(value, own as *const T), "Java gets the object of the call, and this is another one");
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
        String path = (function.owner() != null ? user(function.owner()) : crate ? RustCrate.name(className) : MODULE + className) + "::" + function.rustName();
        String call = path + "(" + String.join(", ", passed) + ")";
        if (function.self().startsWith("&mut ") && !function.owner().isObject()) {
            // Java's value does not change: the changed one is the result, or a part of it.
            String own = passed.removeFirst();
            boolean nothing = function.self().equals(CHANGES);
            call = "({ let mut own = " + own + "; let value = " + path + "(" + String.join(", ", java.util.stream.Stream.concat(java.util.stream.Stream.of("&mut own"), passed.stream()).toList()) + "); "
                    + (function.fails() ? "value.map(|value| " + (nothing ? "{ let () = value; own }" : "(own, value)") + ")" : nothing ? "let () = value; own" : "(own, value)") + " })";
        }
        String parameters = String.join(", ", declared);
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
            if (!RustModule.at(root.tokens, index).equals("fn") || !root.open(root.start(index))) continue;
            result.add(function(root, index, RustModule.at(root.tokens, index + 1), names, null));
        }
        var passedOn = root.passedOn();
        passedOn.forEach((name, item) -> { if (item.kind().equals("fn")) result.add(function(item.module(), item.index(), name, names, null)); });
        // The methods of the types that the functions have, which may bring more types.
        for (int seen = 0; seen < structs.size(); seen++) methods(new ArrayList<>(structs.values()).get(seen), result, names);
        // A public type with methods needs no function that names it.
        var open = new ArrayList<RustModule.Item>();
        for (int index : root.outer()) {
            String kind = RustModule.at(root.tokens, index);
            if (Set.of("struct", "enum").contains(kind) && RustModule.at(root.tokens, index - 1).equals("pub")) open.add(new RustModule.Item(root, index, kind, RustModule.at(root.tokens, index + 1)));
        }
        passedOn.values().stream().filter(item -> Set.of("struct", "enum").contains(item.kind())).forEach(open::add);
        for (var item : open) {
            if (structs.containsKey(item.name()) || root.methods(item).isEmpty()) continue;
            int before = result.size();
            attempt(List.of(item.name()), names, () -> {
                int first = structs.size();
                struct(item, item.module(), item.module().tokens.get(item.index()));
                for (int seen = first; seen < structs.size(); seen++) methods(new ArrayList<>(structs.values()).get(seen), result, names);
                if (result.size() == before) throw new UnsupportedJava(path + ": " + item.name() + " has no method that Java can call");
            });
        }
        if (result.isEmpty()) throw new UnsupportedJava(path + ": no pub fn that Java could call" + skipped.values().stream().distinct().map(reason -> "\n" + reason).collect(Collectors.joining()));
        return List.copyOf(result);
    }

    private void methods(Struct struct, List<Function> result, Map<String, Integer> names) {
        for (var item : root.methods(struct.item)) {
            String own = camel(item.name(), false);
            attempt(List.of(item.name().equals("new") ? "of" : own, camel(struct.name + "_" + item.name(), false)), names, () -> {
                var method = function(item.module(), item.index(), item.name(), names, struct);
                struct.methods.add(method);
                result.add(method);
            });
        }
    }

    /** Reads something that a source may have although Java cannot; then everything is as before, and the reason is kept. */
    private void attempt(List<String> javaNames, Map<String, Integer> names, Runnable reading) {
        var types = new LinkedHashMap<>(structs);
        var used = new HashMap<>(names);
        int packs = pack.mark();
        var before = self;
        try {
            reading.run();
        } catch (UnsupportedJava reason) {
            structs.keySet().retainAll(types.keySet());
            names.keySet().retainAll(used.keySet());
            pack.reset(packs);
            for (String name : javaNames) skipped.put(name, reason.getMessage());
        } finally {
            self = before;
        }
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
                function.result(), function.part() == null ? function.result() : function.part(), function.fails(), function.owner(), function.self(), function.doc());
    }

    /** Reads the function at a fn. exported is its name in the root of the source, or that of a method of owner. */
    private Function function(RustModule module, int fn, String exported, Map<String, Integer> names, Struct owner) {
        self = owner;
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
        String java = camel(owner == null ? exported : owner.name + "_" + exported, false);
        if (!javaName(java) || OBJECT.contains(java)) throw refused(module, place, exported + " has no Java name: " + java + " is taken in Java. " + PRIVATE);
        if (names.put(java, place.line()) != null) throw refused(module, place, "two functions would have the Java name " + java);
        var parameters = new ArrayList<Parameter>();
        var used = new HashSet<String>();
        String taken = "";
        if (owner != null) {
            int end = position;
            while (!Set.of(",", ")", ":").contains(RustModule.at(tokens, end))) end++;
            if (RustModule.at(tokens, end - 1).equals("self")) {
                if (RustModule.at(tokens, end).equals(":")) throw refused(module, place, name + " takes self as another type than " + owner.name);
                taken = RustModule.join(tokens, position, end).equals("mutself") ? "self" : RustModule.join(tokens, position, end);
                parameters.add(new Parameter("self", parameter(owner.isObject() ? taken.replace("self", "Self") : taken.equals("&self") ? "&Self" : "Self", module, place)));
                used.add("self");
                position = RustModule.at(tokens, end).equals(",") ? end + 1 : end;
            }
        }
        boolean changes = taken.equals("&mut self") && !owner.isObject();
        while (!RustModule.at(tokens, position).equals(")")) {
            while (RustModule.at(tokens, position).equals("#")) position = RustModule.group(module.file, tokens, position + 1) + 1;
            int colon = position;
            while (!RustModule.at(tokens, colon).equals(":")) {
                colon = Set.of("(", "[", "{").contains(RustModule.at(tokens, colon)) ? RustModule.group(module.file, tokens, colon) + 1 : colon + 1;
                if (colon >= tokens.size()) throw refused(module, place, "the parameters of " + name + " could not be read");
            }
            int end = RustModule.type(module.file, tokens, colon + 1);
            String type = expand(RustModule.join(tokens, colon + 1, end), module, false, 0), parameter = camel(RustModule.at(tokens, colon - 1), false);
            if (!javaName(parameter) || !used.add(parameter)) used.add(parameter = "arg" + parameters.size());
            boolean kept = tokens.subList(colon + 1, end).stream().anyMatch(token -> token.text().equals("'static"));
            var edge = kept ? null : parameter(type, module, tokens.get(colon + 1));
            if (edge == null) {
                throw refused(module, tokens.get(colon + 1), "a parameter of " + name + " has the type " + (kept ? type.replace("&", "&'static ") : type) + ". Java can pass " + PASSED + ". " + PRIVATE);
            }
            parameters.add(new Parameter(parameter, edge));
            position = RustModule.at(tokens, end).equals(",") ? end + 1 : end;
        }
        if (parameters.stream().anyMatch(parameter -> OWN.equals(parameter.edge().held()))) {
            // The call itself would find a null or unpaired surrogate only after the object is given away.
            parameters.replaceAll(parameter -> !parameter.edge().java().equals("String") ? parameter : new Parameter(parameter.name(), new Edge("String", "&[u8]",
                    (parameter.edge().convert().equals("%s") ? "&" : "") + "__rjc_unpacked::<String>(%s)", null, SLICES + "SliceU8", pack.writes(new Type.Text()))));
        }
        Edge returned = new Edge("void", "()", "%s", null);
        Edge part = null;
        boolean fails = false;
        boolean arrow = RustModule.at(tokens, position + 1).equals("->"), nothing = !arrow;
        if (arrow || changes) {
            var line = arrow ? tokens.get(position + 2) : place;
            int after = arrow ? RustModule.type(module.file, tokens, position + 2) : 0;
            String type = arrow ? expand(RustModule.join(tokens, position + 2, after), module, false, 0) : "()";
            // Result<T, E>, and an alias of it with the error left out, as std::io::Result<T>.
            if (type.matches("(.*::)?Result<.*>")) {
                fails = true;
                type = split(type.substring(type.indexOf('<') + 1, type.length() - 1), ',').getFirst();
            }
            nothing = type.equals("()");
            if (changes) {
                for (int index = position + 2; index < after; index++) {
                    if (RustModule.at(tokens, index).equals("&") && !RustModule.at(tokens, index + 1).equals("'static")) {
                        throw refused(module, line, name + " changes its " + owner.name + " and returns a part of it, borrowed. Java gets the changed value as a result, and needs the other one owned");
                    }
                }
                type = nothing ? "Self" : "(Self," + type + ")";
            }
            String value = inside(type, "Option<", ">");
            boolean chained = owner != null && owner.isObject() && taken.startsWith("&") && type.matches("&(mut )?(Self|" + owner.name + ")");
            String lent = (value == null ? type : value).replaceFirst("^&(mut )?", "");
            if (!chained && lent.length() < (value == null ? type : value).length() && read(lent, module, line, true) instanceof Type.Named named && named.struct().isObject()) {
                throw refused(module, line, name + " lends a " + named.struct().name + " to its caller, and Java holds only objects of its own");
            }
            part = value == null ? null : part(value, module, line);
            if (chained) {
                // The method gives back what it was called on, to call the next one.
                part = new Edge("void", "()", "__rjc_itself(%s, a0)", null);
                returned = new Edge(owner.name, null, null, null);
            } else returned = part != null ? option(value, module, line) : result(type, module, line);
            if (returned == null) {
                var whole = read(type, module, line, true);
                if (whole == null) throw refused(module, line, name + " returns " + type + ". Java can receive " + RECEIVED + ". " + PRIVATE);
                part = new Edge("byte[]", "Vec<i8>", "__rjc_packed(&%s)", null, null, pack.reads(whole));
                returned = new Edge(RustPack.java(whole), null, null, null);
            } else if (returned.wire() != null) {
                part = new Edge(returned.wire(), returned.rust(), returned.convert(), null, null, returned.pass());
                returned = new Edge(returned.java(), null, null, null);
            }
        }
        if (part == null && parameters.stream().anyMatch(parameter -> parameter.edge().wire() != null)) part = returned;
        return new Function(CALL + className + "_" + (owner == null ? "" : owner.name + "__") + exported, exported, java, place.line(), List.copyOf(parameters), returned, part, fails, owner,
                changes && nothing ? CHANGES : taken, RustDocs.before(module, fn));
    }

    private static UnsupportedJava refused(RustModule module, RustModule.Token place, String reason) {
        return RustModule.refused(module.file, place, reason);
    }

    /** How a method takes self that gives nothing but its changes. */
    private static final String CHANGES = "&mut self -> ()";
    private static final String HANDLE = "dev.rjc.runtime.bridge.NativeHandle";
    /** Rust is given the object of Java. */
    private static final String OWN = "own";
    private static final String PRIVATE = "If Java does not need it, write pub(crate) fn or fn.";
    private static final String VALUES = "bool, char, i8 to i64, u8 to u64, isize, usize, f32, f64, String, a pub struct or enum of the source,"
            + " and Vec<T>, Option<T>, Box<T>, [T; 3], tuples of 2 to 4, HashMap, BTreeMap, HashSet and BTreeSet of all these";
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
        boolean changed = type.startsWith("&mut ");
        if (read(changed ? type.substring(5) : value, module, place) instanceof Type.Named named && named.struct().isObject()) {
            String own = conversion("own", named.struct().name);
            // SAFETY of the generated code: NativeHandle gives the address of a live value to its own thread, and passes no object twice.
            return new Edge(named.struct().name, "i64", changed ? "unsafe { &mut *(%s as *mut " + own + ") }" : lent.isEmpty() ? "*unsafe { Box::from_raw(%s as *mut " + own + ") }"
                    : "unsafe { &*(%s as *const " + own + ") }", null, "long", "%s.rjc.use()", changed ? "&mut" : lent.isEmpty() ? OWN : "&");
        }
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
                : list != null && split(list, ';').size() == 1 ? read("Vec<" + list + ">", module, place) : read(value, module, place);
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
        if (!lent && read(type, module, place) instanceof Type.Named named && named.struct().isObject()) {
            return new Edge(named.struct().name, "i64", "(Box::into_raw(Box::new(%s)) as i64)", null, "long", named.struct().name + ".rjc_open(%s)");
        }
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
        if (read(type, module, place) instanceof Type.Named named && named.struct().isObject()) {
            return new Edge("long", "i64", "%s.map_or(0, |value| Box::into_raw(Box::new(value)) as i64)", null, null, "%s == 0 ? " + OPTION + ".none() : " + OPTION + ".some(" + named.struct().name + ".rjc_open(%s))");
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
        if (read(type, module, place) instanceof Type.Named named) return new Edge(OPTION + "<" + named.struct().name + ">", null, null, null);
        return new Edge(OPTION + "<String>", "Option<String>", "%s.map(String::from)", null);
    }

    private static String inside(String type, String open, String close) {
        return type.startsWith(open) && type.endsWith(close) ? type.substring(open.length(), type.length() - close.length()) : null;
    }

    /**
     * The type with what its aliases and constants stand for. outside: the text comes from another module than the one that will
     * read it, so names are written from the root.
     */
    private String expand(String type, RustModule module, boolean outside, int steps) {
        var result = new StringBuilder();
        for (int index = 0; index < type.length(); ) {
            int start = index;
            while (index < type.length() && (Character.isUnicodeIdentifierPart(type.charAt(index)) || type.startsWith("::", index) || index > start && type.startsWith("::", index - 1))) index++;
            if (index == start || Character.isDigit(type.charAt(start)) || type.charAt(start) == ':') {
                result.append(type, start, index = Math.max(index, start + 1));
                continue;
            }
            String path = type.substring(start, index);
            var names = List.of(path.split("::"));
            var item = SCALARS.containsKey(path) ? null : module.find(names);
            String meant = item != null && steps < 8 && Set.of("type", "const").contains(item.kind()) ? null : path;
            if (item != null && meant == null) {
                var tokens = item.module().tokens;
                int position = item.index() + 2;
                if (item.kind().equals("const")) {
                    String number = RustModule.at(tokens, position + 3).replaceAll("_|usize$", "");
                    if (RustModule.at(tokens, position + 2).equals("=") && RustModule.at(tokens, position + 4).equals(";") && number.matches("[0-9]+")) meant = number;
                } else {
                    var given = new ArrayList<String>();
                    int end = index;
                    if (type.startsWith("<", index)) {
                        for (int depth = 0; ; end++) {
                            if (type.charAt(end) == '<') depth++;
                            if (type.charAt(end) == '>' && --depth == 0) break;
                        }
                        for (String one : split(type.substring(index + 1, end++), ',')) given.add(expand(one, module, outside, steps + 1));
                    }
                    var wanted = new ArrayList<String>();
                    if (RustModule.at(tokens, position).equals("<")) {
                        while (!RustModule.at(tokens, ++position).equals(">")) {
                            String token = RustModule.at(tokens, position);
                            if (!token.startsWith("'") && !token.equals(",")) wanted.add(token);
                        }
                        position++;
                    }
                    if (RustModule.at(tokens, position).equals("=") && wanted.size() == given.size()) {
                        int close = position + 1;
                        while (!RustModule.at(tokens, close).equals(";")) close = Set.of("(", "[", "{").contains(RustModule.at(tokens, close)) ? RustModule.group(item.module().file, tokens, close) + 1 : close + 1;
                        String body = expand(RustModule.join(tokens, position + 1, close), item.module(), true, steps + 1);
                        meant = Pattern.compile("(?<![\\w:])\\w+(?![\\w:])").matcher(body).replaceAll(found -> java.util.regex.Matcher.quoteReplacement(
                                wanted.contains(found.group()) ? given.get(wanted.indexOf(found.group())) : found.group()));
                        index = end;
                    }
                }
            }
            if (meant == null) meant = path;
            if (outside && meant.equals(path)) meant = item == null ? module.outside(names) : "crate::" + (item.module().path.isEmpty() ? "" : item.module().path + "::") + item.name();
            result.append(meant);
        }
        return result.toString();
    }

    /** The parts of a list of types, or of a type and a number. */
    private static List<String> split(String text, char sign) {
        var parts = new ArrayList<String>();
        int depth = 0, start = 0;
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if ("<([".indexOf(character) >= 0) depth++;
            if (">)]".indexOf(character) >= 0) depth--;
            if (depth == 0 && character == sign) {
                parts.add(text.substring(start, index));
                start = index + 1;
            }
        }
        // A comma may be after the last.
        if (start < text.length()) parts.add(text.substring(start));
        return parts;
    }

    private Type read(String type, RustModule module, RustModule.Token place) {
        return read(type, module, place, false);
    }

    private List<Type> all(List<String> types, RustModule module, RustModule.Token place, boolean result) {
        var read = new ArrayList<Type>();
        for (String type : types) {
            var one = read(type, module, place, result);
            if (one == null) return null;
            if (one instanceof Type.Named named && named.struct().isObject()) {
                throw refused(module, place, named.struct().name + " is an object in Java, which is a parameter or result, or in an Option or Result, and not in another value: " + named.struct().object);
            }
            read.add(one);
        }
        return read;
    }

    /** An owned type, as a field has it, or null. In a result a borrowed value is written as an owned one is. */
    private Type read(String type, RustModule module, RustModule.Token place, boolean result) {
        if (SCALARS.containsKey(type)) return new Type.Num(type);
        if (type.equals("String") || result && type.equals("str")) return new Type.Text();
        if (result && type.startsWith("&") && !type.startsWith("&mut ")) return read(type.substring(1), module, place, true);
        String row = inside(type, "[", "]");
        if (row != null) {
            var parts = split(row, ';');
            var element = all(parts.subList(0, 1), module, place, result);
            if (element == null || parts.size() == 1 && !result) return null;
            if (parts.size() == 1) return new Type.Many(element.getFirst());
            return parts.get(1).matches("[0-9]{1,9}") ? new Type.Row(element.getFirst(), Integer.parseInt(parts.get(1))) : null;
        }
        String tuple = inside(type, "(", ")");
        if (tuple != null) {
            var parts = all(split(tuple, ','), module, place, result);
            return parts == null || parts.size() < 2 || parts.size() > 4 ? null : new Type.Tuple(parts);
        }
        if (type.equals("Self") && self != null) return new Type.Named(self);
        int angle = type.indexOf('<');
        String path = angle < 0 ? type : type.substring(0, angle);
        if (!path.matches("\\w+(::\\w+)*")) return null;
        var names = List.of(path.split("::"));
        if (angle < 0) {
            var item = module.find(names);
            return item == null || !Set.of("struct", "enum").contains(item.kind()) ? null : new Type.Named(struct(item, module, place));
        }
        // A type of the user hides one of the library.
        String arguments = inside(type.substring(angle), "<", ">");
        if (arguments == null || module.find(names) != null) return null;
        var parts = all(split(arguments, ','), module, place, result);
        if (parts == null) return null;
        String known = module.outside(names).replaceFirst("^(std|alloc)::(vec|boxed|collections|collections::hash_map|collections::hash_set|collections::btree_map|collections::btree_set)::(?=\\w+$)|^(std|core)::option::", "");
        if (parts.size() == 1) {
            var only = parts.getFirst();
            switch (known) {
                case "Vec": return new Type.Many(only);
                case "Option": return new Type.Maybe(only);
                case "Box": return new Type.Boxed(only);
                case "HashSet", "BTreeSet": return new Type.Table(known, key(only, type, module, place), null);
                default: return null;
            }
        }
        return parts.size() == 2 && Set.of("HashMap", "BTreeMap").contains(known) ? new Type.Table(known, key(parts.getFirst(), type, module, place), parts.get(1)) : null;
    }

    /** A key of a Java map is found by equals, which does not look into arrays. */
    private static Type key(Type key, String type, RustModule module, RustModule.Token place) {
        if (!equal(key, new HashSet<>())) throw refused(module, place, "the keys of " + type + " have a list or map in them, and Java does not compare arrays by what is in them");
        return key;
    }

    private static boolean equal(Type type, Set<Struct> seen) {
        return switch (type) {
            case Type.Num number -> true;
            case Type.Text text -> true;
            case Type.Named named -> !named.struct().isObject() && !seen.add(named.struct()) || named.struct().all().allMatch(field -> equal(field.type(), seen));
            case Type.Maybe maybe -> equal(maybe.value(), seen);
            case Type.Boxed boxed -> equal(boxed.value(), seen);
            case Type.Tuple tuple -> tuple.parts().stream().allMatch(part -> equal(part, seen));
            case Type.Many many -> false;
            case Type.Row row -> false;
            case Type.Table table -> false;
        };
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
        boolean choice = item.kind().equals("enum");
        String bracket = RustModule.at(tokens, index + 2);
        if (!bracket.equals("{") && (choice || !Set.of("(", ";").contains(bracket))) {
            throw refused(item.module(), line, choice ? what + " has type parameters" : what + " has lifetimes or type parameters, and Java needs one type");
        }
        if (!javaName(name) || name.equals(className) || name.equals(pack.className()) || known(name)) throw refused(item.module(), line, what + " has no Java name: " + name + " is taken in Java");
        int types = structs.size();
        structs.put(name, struct);
        var outer = self;
        self = struct;
        if (choice) {
            var starts = new ArrayList<RustModule.Token>();
            int position = index + 3;
            while (!struct.isObject() && !RustModule.at(tokens, position).equals("}")) {
                while (RustModule.at(tokens, position).equals("#")) position = RustModule.group(item.module().file, tokens, position + 1) + 1;
                var start = tokens.get(position++);
                starts.add(start);
                boolean held = Set.of("(", "{").contains(RustModule.at(tokens, position));
                struct.fields.add(new Field(start.text(), start.text(), null, held ? fields(struct, position, start.text()) : null, RustDocs.before(item.module(), position - 1)));
                // Its number, if it has one, stays in Rust.
                while (!Set.of(",", "}").contains(RustModule.at(tokens, position))) {
                    position = Set.of("(", "[", "{").contains(RustModule.at(tokens, position)) ? RustModule.group(item.module().file, tokens, position) + 1 : position + 1;
                }
                if (RustModule.at(tokens, position).equals(",")) position++;
            }
            boolean records = struct.isChoice();
            var used = new HashSet<String>();
            for (int at = 0; at < starts.size() && !struct.isObject(); at++) {
                String value = starts.get(at).text(), java = records ? value : value.replaceAll("(?<=[a-z0-9])(?=[A-Z])", "_").toUpperCase(Locale.ROOT);
                if (!(records ? javaName(java) && !java.equals(name) : java.matches("[A-Z][A-Z0-9_]*")) || !used.add(java)) {
                    throw refused(item.module(), starts.get(at), "the value " + value + " of " + name + " has no Java name of its own: " + java);
                }
                struct.fields.set(at, new Field(value, java, null, struct.fields.get(at).parts(), struct.fields.get(at).doc()));
            }
        } else if (bracket.equals(";") || RustModule.group(item.module().file, tokens, index + 2) == index + 3) {
            struct.object = item.module().file + ":" + line.line() + ": " + name + " has no fields";
        } else {
            struct.fields.addAll(fields(struct, index + 2, null));
        }
        self = outer;
        if (struct.isObject()) {
            struct.fields.clear();
            // Types that only its fields name.
            for (String inner : new ArrayList<>(structs.keySet()).subList(types + 1, structs.size())) structs.remove(inner);
            skipped.put(name, struct.object + ". So " + name + " is an object in Java: Rust functions make it, and its fields stay in Rust");
            return struct;
        }
        if (struct.fields.isEmpty()) throw refused(item.module(), line, what + " has no " + (choice ? "values" : "fields") + ": there is nothing to pass");
        if (struct.in(struct, new HashSet<>())) throw refused(item.module(), line, what + " holds itself");
        return struct;
    }

    /**
     * The fields between the brackets at a place: of a struct, or of a value of an enum. Those without names are value, or value0
     * and so on. A field that Java cannot have makes the type an object.
     */
    private List<Field> fields(Struct struct, int open, String value) {
        var module = struct.item.module();
        var tokens = module.tokens;
        String name = value == null ? struct.name : struct.name + "::" + value;
        boolean named = RustModule.at(tokens, open).equals("{");
        int close = RustModule.group(module.file, tokens, open), position = open + 1;
        var result = new ArrayList<Field>();
        var used = new HashSet<String>();
        while (position < close) {
            while (RustModule.at(tokens, position).equals("#")) position = RustModule.group(module.file, tokens, position + 1) + 1;
            var start = tokens.get(position);
            var doc = RustDocs.before(module, position);
            boolean shown = start.text().equals("pub");
            if (shown) position++;
            if (value == null && (!shown || RustModule.at(tokens, position).equals("(") && Set.of("crate", "super", "self", "in").contains(RustModule.at(tokens, position + 1)))) {
                struct.object = refused(module, start, "a field of " + name + " is not pub").getMessage();
                return List.of();
            }
            String field = named ? RustModule.at(tokens, position) : Integer.toString(result.size()), java = named ? camel(field, false) : "value" + result.size();
            if (named) {
                if (!RustModule.at(tokens, position + 1).equals(":")) throw refused(module, start, "the fields of " + name + " could not be read");
                position += 2;
            }
            if (!javaName(java) || OBJECT.contains(java)) throw refused(module, start, "the field " + field + " of " + name + " has no Java name: " + java + " is taken in Java");
            if (!used.add(java)) throw refused(module, start, "two fields of " + name + " would have the Java name " + java);
            int end = field(module, position);
            String type = expand(RustModule.join(tokens, position, end), module, false, 0);
            Type read = null;
            String reason = "the field " + field + " of " + name + " has the type " + type;
            try {
                read = read(type, module, start);
            } catch (UnsupportedJava inner) {
                reason += " (" + inner.getMessage() + ")";
            }
            if (read == null || read instanceof Type.Named inner && inner.struct().isObject()) {
                struct.object = refused(module, start, reason).getMessage();
                return List.of();
            }
            result.add(new Field(field, java, read, null, doc));
            position = RustModule.at(tokens, end).equals(",") ? end + 1 : end;
        }
        return named || result.size() != 1 ? result : List.of(new Field("0", "value", result.getFirst().type(), null, result.getFirst().doc()));
    }

    /** The place after the type of a field: its comma, or the brace of the struct. */
    private static int field(RustModule module, int start) {
        int angle = 0;
        for (int index = start; index < module.tokens.size(); index++) {
            String token = RustModule.at(module.tokens, index);
            if (angle == 0 && Set.of(",", "}", ")").contains(token)) return index;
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
