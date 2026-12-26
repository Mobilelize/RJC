package dev.rjc.compiler.nativebridge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A Rust file of the user whose public functions Java calls. RJC makes a Java class with one native method for each
 * {@code pub fn}; its body is a call to that function, so the boundary, the faults and the texts are those of every native
 * method. A public struct in a signature becomes a Java record. Only signatures and those structs are read here. The generated
 * call has the types that were read, so rustc refuses a wrong reading.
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
     * array is the Java array that a second method takes in its place, or null.
     */
    record Edge(String java, String rust, String convert, String array) {
        /** Whether Java passes records in shared memory. */
        boolean shared() {
            return java.startsWith(SHARED);
        }

        String element() {
            return array.substring(0, array.length() - 2);
        }
    }

    /**
     * A number, bool or char of Rust: the Java type and the Rust type that carry it, and the expressions into and out of the
     * user's type. Java has no unsigned types: as in the classes U8 to USize, the bits are the same. A char is its code point.
     */
    private record Scalar(String java, String carrier, String in, String out, String box, String slice) {
        /** Whether an array that native Java lends has the carrier's elements, not the user's. */
        boolean twin(String rust) {
            return !carrier.equals(rust);
        }
    }

    /** A field of a struct: its Java name, and its struct or its number. */
    private record Field(String rust, String java, String type) {}

    /** A public struct of the file that a public function names: a Java record of the same name. */
    private record Struct(String name, List<Field> fields) {}

    record Parameter(String name, Edge edge) {}

    /**
     * part is null but for an Option, which does not cross the boundary as it is: then it is what crosses, an array of no element or
     * one, or a text with a sign before it. fails: the function gives a Result, whose Err is thrown.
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

        /** Whether native code can have the Option itself. */
        boolean direct() {
            return part != null && !part.java().equals("String");
        }

        /** Whether the function may change the elements of this array parameter. */
        boolean writes(int parameter) {
            return parameters.get(parameter).edge().rust().startsWith("&mut ");
        }
    }

    private record Token(String text, int line) {}

    private static final Map<String, Scalar> SCALARS = Map.ofEntries(
            Map.entry("bool", new Scalar("boolean", "bool", "%s", "%s", null, null)),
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
    private final String digest;
    final String packageName;
    final String className;
    final List<Function> functions;
    /** The structs that the functions name, and those in their fields, by name. */
    private final Map<String, Struct> structs = new LinkedHashMap<>();
    private final List<Token> tokens;

    private RustFile(Path path, String text, String packageName, String className) {
        this.path = path;
        this.digest = NativeJarPackager.sha256(text.getBytes(StandardCharsets.UTF_8));
        this.packageName = packageName;
        this.className = className;
        this.tokens = tokens(path, text);
        this.functions = functions();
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
        return functions.stream().filter(function -> function.javaName().equals(javaName) || function.part() != null && function.partName().equals(javaName))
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
            code.append(part == null ? "\n    public static " : "\n    private static ").append(part == null ? function.result().java() : part.java()).append(' ')
                    .append(part == null ? function.javaName() : function.partName()).append('(').append(declared)
                    .append(") {\n        throw new IllegalStateException();\n    }\n");
            if (part != null) {
                code.append("\n    @dev.rjc.runtime.Jvm\n    public static ").append(function.result().java()).append(' ').append(function.javaName()).append('(')
                        .append(declared).append(") {\n        ").append(part.java()).append(" rjcPart = ").append(function.partName()).append('(')
                        .append(function.parameters().stream().map(Parameter::name).collect(Collectors.joining(", "))).append(");\n        return ")
                        .append(function.direct() ? "rjcPart.length == 0 ? " + OPTION + ".none() : " + OPTION + ".some(rjcPart[0])"
                                : "rjcPart.isEmpty() ? " + OPTION + ".none() : " + OPTION + ".some(rjcPart.substring(1))").append(";\n    }\n");
            }
            if (function.parameters().stream().allMatch(parameter -> parameter.edge().array() == null)) continue;
            // The same with Java arrays: a slice borrows one, records are copied to shared memory and back when Rust may change them.
            String call = function.javaName() + "(" + function.parameters().stream().map(parameter -> parameter.edge().array() == null ? parameter.name()
                    : parameter.edge().shared() ? "rjc_" + parameter.name() : parameter.edge().java() + ".of(" + parameter.name() + ")")
                    .collect(Collectors.joining(", ")) + ");";
            code.append("\n    @dev.rjc.runtime.Jvm\n    public static ").append(function.result().java()).append(' ').append(function.javaName())
                    .append('(').append(function.parameters().stream().map(parameter -> (parameter.edge().array() == null
                            ? parameter.edge().java() : parameter.edge().array()) + " " + parameter.name()).collect(Collectors.joining(", ")))
                    .append(") {\n        ");
            var ends = new StringBuilder();
            for (int index = 0; index < function.parameters().size(); index++) {
                var parameter = function.parameters().get(index);
                if (!parameter.edge().shared()) continue;
                String name = "rjc_" + parameter.name(), element = parameter.edge().element();
                boolean writes = function.writes(index);
                code.append("try (").append(SHARED).append("Array<").append(element).append("> ").append(name).append(writes ? "" : "_all")
                        .append(" = rjcShared(").append(element).append(".class, ").append(parameter.name()).append(")")
                        .append(writes ? ") { try { " : "; " + SHARED + "View<" + element + "> " + name + " = " + name + "_all.view()) { ");
                ends.insert(0, writes ? " } finally { for (int rjcAt = 0; rjcAt < " + parameter.name() + ".length; rjcAt++) " + parameter.name()
                        + "[rjcAt] = " + name + ".get(rjcAt); } }" : " }");
            }
            code.append(function.result().java().equals("void") ? "" : "return ").append(call).append(ends).append("\n    }\n");
        }
        if (functions.stream().flatMap(function -> function.parameters().stream()).anyMatch(parameter -> parameter.edge().shared())) {
            code.append("\n    @dev.rjc.runtime.Jvm\n    private static <T> ").append(SHARED).append("Array<T> rjcShared(Class<T> type, T[] values) {\n        ")
                    .append(SHARED).append("Array<T> shared = ").append(SHARED).append("Array.of(type, values.length);\n")
                    .append("        for (int index = 0; index < values.length; index++) shared.set(index, values[index]);\n        return shared;\n    }\n");
        }
        return code.append("}\n").toString();
    }

    /** The Java source of the record for each struct, by its name. */
    Map<String, String> records() {
        var result = new LinkedHashMap<String, String>();
        for (var struct : structs.values()) {
            result.put(struct.name(), "// Generated by RJC from " + path.getFileName() + ", SHA-256 " + digest + "\n"
                    + (packageName.isEmpty() ? "" : "package " + packageName + ";\n\n") + "/** The struct {@code " + struct.name() + "} of " + path.getFileName()
                    + ". */\npublic record " + struct.name() + "(" + struct.fields().stream().map(field -> (SCALARS.containsKey(field.type())
                            ? SCALARS.get(field.type()).java() : field.type()) + " " + field.java()).collect(Collectors.joining(", ")) + ") {}\n");
        }
        return result;
    }

    private String conversion(String kind, String struct) {
        return "__rjc_" + kind + "_" + className + "_" + struct;
    }

    /**
     * The struct of each record that RJC generated ({@code layouts}, by the record's name) and the user's struct, each made from
     * the other field by field. Where rustc gives both the same layout, a slice of the one is lent as a slice of the other.
     */
    private void structs(StringBuilder code, Map<String, String> layouts) {
        for (var struct : structs.values()) {
            String name = struct.name(), record = conversion("type", name), user = MODULE + className + "::" + name;
            var in = new ArrayList<String>();
            var out = new ArrayList<String>();
            var same = new ArrayList<>(List.of("core::mem::size_of::<" + user + ">() == core::mem::size_of::<" + record + ">()",
                    "core::mem::align_of::<" + user + ">() == core::mem::align_of::<" + record + ">()"));
            for (int index = 0; index < struct.fields().size(); index++) {
                var field = struct.fields().get(index);
                var scalar = SCALARS.get(field.type());
                in.add(field.rust() + ": " + (scalar == null ? conversion("in", field.type()) + "(value.field" + index + ")" : scalar.in().formatted("value.field" + index)));
                out.add("field" + index + ": " + (scalar == null ? conversion("out", field.type()) + "(&value." + field.rust() + ")" : scalar.out().formatted("value." + field.rust())));
                same.add("core::mem::offset_of!(" + user + ", " + field.rust() + ") == core::mem::offset_of!(" + record + ", field" + index + ")");
                // Not every int is a char, and a size is checked: Java's bits are not read as those in place.
                if (scalar == null) same.add(conversion("SAME", field.type()));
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

    private boolean inPlace(String type) {
        return !type.equals("char") && !type.equals("usize");
    }

    /** What the calls of every file use. */
    static String support(java.util.Collection<RustFile> files) {
        var code = new StringBuilder();
        if (files.stream().anyMatch(file -> !file.structs.isEmpty())) {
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
        var code = new StringBuilder("\n// SHA-256 ").append(digest).append("\n#[allow(dead_code)]\n#[path = r#\"")
                .append(path.toString().replace('\\', '/')).append("\"#]\nmod ").append(MODULE).append(className).append(";\n");
        structs(code, layouts);
        for (var function : functions) {
            called(code, function, false);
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
        String call = MODULE + className + "::" + function.rustName() + "(" + String.join(", ", passed) + ")", parameters = String.join(", ", declared);
        called(code, arrays ? function.target(true) : function.target(), parameters, function.result(), call, function.fails());
        if (function.part() != null && !arrays) called(code, function.partTarget(), parameters, function.part(), call, function.fails());
    }

    private static void called(StringBuilder code, String name, String parameters, Edge result, String call, boolean fails) {
        code.append("#[inline]\nfn ").append(name).append('(').append(parameters).append(") -> Result<").append(result.rust()).append(", JavaFault> {\n    ");
        if (fails) code.append("let value = __rjc_catch(move || ").append(call).append(")?.map_err(__rjc_failed)?;\n    Ok(").append(result.convert().formatted("value"));
        else code.append("__rjc_catch(move || ").append(result.convert().formatted(call));
        code.append(")\n}\n");
    }

    private List<Function> functions() {
        String call = CALL + className + "_";
        var result = new ArrayList<Function>();
        var names = new HashSet<String>();
        int depth = 0;
        for (int index = 0; index < tokens.size(); index++) {
            String token = tokens.get(index).text();
            if (Set.of("(", "[", "{").contains(token)) depth++;
            if (Set.of(")", "]", "}").contains(token)) depth--;
            if (token.equals("mod") && at(tokens, index + 2).equals(";")) {
                throw refused(path, tokens.get(index), "mod " + at(tokens, index + 1) + "; names another file: a Rust file that Java calls is one file so far");
            }
            if (Set.of("include", "include_str", "include_bytes").contains(token) && at(tokens, index + 1).equals("!")) {
                throw refused(path, tokens.get(index), token + "! reads another file: a Rust file that Java calls is one file so far");
            }
            // pub(crate) and other limited functions are not for Java.
            if (depth != 0 || !token.equals("pub") || at(tokens, index + 1).equals("(")) continue;
            int start = index + 1;
            var before = new ArrayList<String>();
            while (Set.of("const", "unsafe", "async", "extern", "safe").contains(at(tokens, start)) || at(tokens, start).startsWith("\"")) {
                before.add(at(tokens, start++));
            }
            if (!at(tokens, start).equals("fn")) continue;
            var place = tokens.get(start);
            String name = at(tokens, start + 1);
            for (String word : before) {
                if (word.equals("unsafe")) throw refused(path, place, "pub unsafe fn " + name + ": Java cannot promise what it asks of its caller. " + PRIVATE);
                if (!word.equals("const")) throw refused(path, place, "pub " + word + " fn " + name + " is not a function that Java can call. " + PRIVATE);
            }
            if (at(tokens, start + 2).equals("<")) throw refused(path, place, name + " is generic: Java needs one type for each parameter. " + PRIVATE);
            String java = camel(name, false);
            if (!javaName(java) || OBJECT.contains(java)) throw refused(path, place, name + " has no Java name: " + java + " is taken in Java. " + PRIVATE);
            if (!names.add(java)) throw refused(path, place, "two functions would have the Java name " + java);
            int position = start + 3;
            var parameters = new ArrayList<Parameter>();
            var used = new HashSet<String>();
            while (!at(tokens, position).equals(")")) {
                while (at(tokens, position).equals("#")) position = group(path, tokens, position + 1) + 1;
                int colon = position;
                while (!at(tokens, colon).equals(":")) {
                    colon = Set.of("(", "[", "{").contains(at(tokens, colon)) ? group(path, tokens, colon) + 1 : colon + 1;
                    if (colon >= tokens.size()) throw refused(path, place, "the parameters of " + name + " could not be read");
                }
                int end = type(path, tokens, colon + 1);
                String type = join(tokens, colon + 1, end);
                String parameter = camel(at(tokens, colon - 1), false);
                if (!javaName(parameter) || !used.add(parameter)) used.add(parameter = "arg" + parameters.size());
                var edge = parameter(type, tokens.get(colon + 1));
                if (edge == null) throw refused(path, tokens.get(colon + 1), "a parameter of " + name + " has the type " + type + ". Java can pass " + PASSED + ". " + PRIVATE);
                parameters.add(new Parameter(parameter, edge));
                position = at(tokens, end).equals(",") ? end + 1 : end;
            }
            Edge returned = new Edge("void", "()", "%s", null);
            Edge part = null;
            boolean fails = false;
            if (at(tokens, position + 1).equals("->")) {
                int end = type(path, tokens, position + 2);
                String type = join(tokens, position + 2, end);
                // Result<T, E>, and an alias of it with the error left out, as std::io::Result<T>.
                if (type.matches("(.*::)?Result<.*>")) {
                    fails = true;
                    int inner = position + 2;
                    while (!at(tokens, inner).equals("<")) inner++;
                    int stop = type(path, tokens, inner + 1);
                    type = join(tokens, inner + 1, stop);
                }
                if (type.startsWith("Option<")) {
                    String value = type.substring("Option<".length(), type.length() - 1);
                    part = part(value, tokens.get(position + 2));
                    returned = part == null ? null : option(value);
                } else {
                    returned = result(type, tokens.get(position + 2));
                }
                if (returned == null) throw refused(path, tokens.get(position + 2), name + " returns " + type + ". Java can receive " + RECEIVED + ". " + PRIVATE);
            }
            result.add(new Function(call + name, name, java, place.line(), List.copyOf(parameters), returned, part, fails));
            // The body, if any, is walked over by the loop, which counts its braces.
        }
        if (result.isEmpty()) throw new UnsupportedJava(path + ": no pub fn that Java could call");
        return List.copyOf(result);
    }

    private static final String PRIVATE = "If Java does not need it, write pub(crate) fn or fn.";
    private static final String PASSED = "bool, char, i8 to i64, u8 to u64, isize, usize, f32, f64, &str, String, &[T], &mut [T] or Vec<T> of these numbers,"
            + " and a pub struct S of the file as S, &S, &[S], &mut [S] or Vec<S>";
    private static final String RECEIVED = "nothing, bool, char, i8 to i64, u8 to u64, isize, usize, f32, f64, &str, String, &[T] or Vec<T> of these numbers,"
            + " a pub struct S of the file as S, &S, &[S] or Vec<S>, Option of a number, char, text or S, and Result of all these";

    private Edge parameter(String type, Token place) {
        var scalar = SCALARS.get(type);
        if (scalar != null) return new Edge(scalar.java(), scalar.carrier(), scalar.in(), null);
        if (type.equals("&str")) return new Edge("String", "&str", "%s", null);
        if (type.equals("String")) return new Edge("String", "&str", "String::from(%s)", null);
        if (struct(type, place)) return new Edge(type, conversion("type", type), conversion("in", type) + "(%s)", null);
        if (type.startsWith("&") && struct(type.substring(1), place)) {
            return new Edge(type.substring(1), conversion("type", type.substring(1)), "&" + conversion("in", type.substring(1)) + "(%s)", null);
        }
        for (String[] form : new String[][] {{"&[", "]", "&[", "%s"}, {"&mut [", "]", "&mut [", "%s"}, {"Vec<", ">", "&[", "Vec::from(%s)"}}) {
            String element = inside(type, form[0], form[1]);
            if (element == null) continue;
            var number = SCALARS.get(element);
            boolean writes = !form[2].equals("&[");
            if (number != null && number.slice() != null) {
                return new Edge(SLICES + (writes ? "SliceMut" : "Slice") + number.slice(), form[2] + element + "]", form[3], number.java() + "[]");
            }
            if (number != null || !struct(element, place)) return null;
            if (writes && !changed(element)) {
                throw refused(path, place, element + " has a char or usize in it, and not every Java value is one: Rust cannot change these elements in place. "
                        + "Return a Vec<" + element + ">, or use u32 or u64 in the struct");
            }
            return new Edge(SHARED + (writes ? "Array<" : "View<") + element + ">", form[2] + conversion("type", element) + "]",
                    writes ? conversion("lent_mut", element) + "(%s)" : form[0].equals("Vec<") ? "%s.iter().map(|value| " + conversion("in", element) + "(*value)).collect()"
                            : "&" + conversion("lent", element) + "(%s)", element + "[]");
        }
        return null;
    }

    /** Whether all fields of the struct can be changed where Java has them. */
    private boolean changed(String struct) {
        return structs.get(struct).fields().stream().allMatch(field -> SCALARS.containsKey(field.type()) ? inPlace(field.type()) : changed(field.type()));
    }

    private Edge result(String type, Token place) {
        if (type.equals("()")) return new Edge("void", "()", "%s", null);
        var scalar = SCALARS.get(type);
        if (scalar != null) return new Edge(scalar.java(), scalar.carrier(), scalar.out(), null);
        if (type.equals("&str")) return new Edge("String", "String", "String::from(%s)", null);
        if (type.equals("String")) return new Edge("String", "String", "%s", null);
        if (struct(type, place)) return new Edge(type, conversion("type", type), conversion("out", type) + "(&%s)", null);
        if (type.startsWith("&") && struct(type.substring(1), place)) return new Edge(type.substring(1), conversion("type", type.substring(1)), conversion("out", type.substring(1)) + "(%s)", null);
        String owned = inside(type, "Vec<", ">");
        String element = owned != null ? owned : inside(type, "&[", "]");
        if (element == null) return null;
        var number = SCALARS.get(element);
        if (number != null && number.slice() != null) {
            return new Edge(number.java() + "[]", "Vec<" + number.carrier() + ">", !number.twin(element) ? owned != null ? "%s" : "Vec::from(%s)"
                    : owned != null ? "%s.into_iter().map(|value| " + number.out().formatted("value") + ").collect()"
                    : "%s.iter().map(|value| " + number.out().formatted("*value") + ").collect()", null);
        }
        return number != null || !struct(element, place) ? null
                : new Edge(element + "[]", "Vec<" + conversion("type", element) + ">", "%s.iter().map(" + conversion("out", element) + ").collect()", null);
    }

    private static final String OPTION = "dev.rjc.rust.core.option.Option";

    /** What crosses for an Option of this type, and null when it has no form. */
    private Edge part(String type, Token place) {
        var scalar = SCALARS.get(type);
        if (scalar != null) return scalar.box() == null ? null : new Edge(scalar.java() + "[]", "Vec<" + scalar.carrier() + ">", "%s" + mapped(scalar) + ".into_iter().collect()", null);
        if (type.equals("String") || type.equals("&str")) return new Edge("String", "String", "%s.map_or(String::new(), |text| format!(\"+{text}\"))", null);
        return struct(type, place) ? new Edge(type + "[]", "Vec<" + conversion("type", type) + ">", "%s.iter().map(" + conversion("out", type) + ").collect()", null) : null;
    }

    private static String mapped(Scalar scalar) {
        return scalar.out().equals("%s") ? "" : ".map(|value| " + scalar.out().formatted("value") + ")";
    }

    private Edge option(String type) {
        var scalar = SCALARS.get(type);
        if (scalar != null) return new Edge(OPTION + "<" + scalar.box() + ">", "Option<" + scalar.carrier() + ">", "%s" + mapped(scalar), null);
        if (structs.containsKey(type)) return new Edge(OPTION + "<" + type + ">", "Option<" + conversion("type", type) + ">", "%s.as_ref().map(" + conversion("out", type) + ")", null);
        return new Edge(OPTION + "<String>", "Option<String>", "%s.map(String::from)", null);
    }

    private static String inside(String type, String open, String close) {
        return type.startsWith(open) && type.endsWith(close) ? type.substring(open.length(), type.length() - close.length()) : null;
    }

    /**
     * Whether the name is a struct of the file; then it is read, with those in its fields. A struct that no record can be is
     * refused, not taken for another type. Structs in modules are not the file's.
     */
    private boolean struct(String name, Token place) {
        if (structs.containsKey(name)) return true;
        int depth = 0;
        for (int index = 0; index < tokens.size(); index++) {
            String token = tokens.get(index).text();
            if (Set.of("(", "[", "{").contains(token)) depth++;
            if (Set.of(")", "]", "}").contains(token)) depth--;
            if (depth != 0 || !token.equals("struct") || !at(tokens, index + 1).equals(name)) continue;
            var line = tokens.get(index);
            String before = index == 0 ? "" : at(tokens, index - 1);
            if (!before.equals("pub") && !before.equals(")")) throw refused(path, line, "struct " + name + " is not pub, and a pub fn names it at line " + place.line());
            if (!at(tokens, index + 2).equals("{")) {
                throw refused(path, line, "struct " + name + " is no Java record: one has named fields, and no lifetimes or type parameters");
            }
            if (!javaName(name) || name.equals(className) || known(name)) throw refused(path, line, "struct " + name + " has no Java name: " + name + " is taken in Java");
            // Being read: a field that comes back here is a circle.
            structs.put(name, null);
            var fields = new ArrayList<Field>();
            var used = new HashSet<String>();
            int position = index + 3;
            while (!at(tokens, position).equals("}")) {
                while (at(tokens, position).equals("#")) position = group(path, tokens, position + 1) + 1;
                var start = tokens.get(position);
                if (!start.text().equals("pub")) {
                    throw refused(path, start, "the field " + start.text() + " of " + name + " is not pub, and Java makes and reads whole records");
                }
                position++;
                if (at(tokens, position).equals("(")) position = group(path, tokens, position) + 1;
                String field = at(tokens, position), java = camel(field, false);
                if (!at(tokens, position + 1).equals(":")) throw refused(path, start, "the fields of " + name + " could not be read");
                if (!javaName(java) || OBJECT.contains(java)) throw refused(path, start, "the field " + field + " of " + name + " has no Java name: " + java + " is taken in Java");
                if (!used.add(java)) throw refused(path, start, "two fields of " + name + " would have the Java name " + java);
                int end = position + 2;
                while (!Set.of(",", "}", "").contains(at(tokens, end))) end = Set.of("(", "[").contains(at(tokens, end)) ? group(path, tokens, end) + 1 : end + 1;
                String type = join(tokens, position + 2, end);
                if (structs.containsKey(type) && structs.get(type) == null) throw refused(path, start, "the struct " + type + " holds itself");
                if (!SCALARS.containsKey(type) && !struct(type, start)) {
                    throw refused(path, start, "the field " + field + " of " + name + " has the type " + type + ". A record that crosses has numbers, bool, char and pub structs of the file");
                }
                fields.add(new Field(field, java, type));
                position = at(tokens, end).equals(",") ? end + 1 : end;
            }
            if (fields.isEmpty()) throw refused(path, line, "struct " + name + " has no fields: there is nothing to pass");
            structs.put(name, new Struct(name, List.copyOf(fields)));
            return true;
        }
        return false;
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

    /** The place after a type: the comma, parenthesis, brace, where or semicolon that ends it. */
    private static int type(Path path, List<Token> tokens, int start) {
        int angle = 0;
        for (int index = start; index < tokens.size(); index++) {
            String token = tokens.get(index).text();
            if (angle == 0 && Set.of(",", ")", "{", "where", ";", ">").contains(token)) return index;
            if (token.equals("<")) angle++;
            else if (token.equals(">")) angle--;
            else if (token.equals("(") || token.equals("[")) index = group(path, tokens, index);
        }
        throw refused(path, tokens.get(Math.min(start, tokens.size() - 1)), "a type has no end");
    }

    /** The place of the bracket that closes the one at start. */
    private static int group(Path path, List<Token> tokens, int start) {
        int depth = 0;
        for (int index = start; index < tokens.size(); index++) {
            String token = tokens.get(index).text();
            if (Set.of("(", "[", "{").contains(token)) depth++;
            if (Set.of(")", "]", "}").contains(token) && --depth == 0) return index;
        }
        throw refused(path, tokens.get(Math.min(start, tokens.size() - 1)), "a bracket is not closed");
    }

    private static String at(List<Token> tokens, int index) {
        return index < tokens.size() ? tokens.get(index).text() : "";
    }

    private static String join(List<Token> tokens, int start, int end) {
        return tokens.subList(start, end).stream().map(Token::text).collect(Collectors.joining()).replace("&mut", "&mut ");
    }

    private static UnsupportedJava refused(Path path, Token place, String reason) {
        return new UnsupportedJava(path + ":" + place.line() + ": " + reason);
    }

    /** The words and signs of a Rust source, without comments. A string literal is one token that starts with a quote. */
    private static List<Token> tokens(Path path, String text) {
        var result = new ArrayList<Token>();
        int line = 1;
        int index = text.startsWith("\uFEFF") ? 1 : 0;
        while (index < text.length()) {
            char character = text.charAt(index);
            int start = index;
            if (Character.isWhitespace(character)) {
                index++;
            } else if (text.startsWith("//", index)) {
                while (index < text.length() && text.charAt(index) != '\n') index++;
            } else if (text.startsWith("/*", index)) {
                int depth = 0;
                do {
                    if (text.startsWith("/*", index)) {
                        depth++;
                        index += 2;
                    } else if (text.startsWith("*/", index)) {
                        depth--;
                        index += 2;
                    } else {
                        index++;
                    }
                } while (depth > 0 && index < text.length());
            } else if (rawString(text, index) >= 0) {
                int quote = rawString(text, index);
                String close = "\"" + "#".repeat(text.substring(index, quote).replaceAll("[^#]", "").length());
                int end = text.indexOf(close, quote + 1);
                index = end < 0 ? text.length() : end + close.length();
                result.add(new Token("\"raw\"", line));
            } else if (character == '"') {
                index = quoted(text, index);
                result.add(new Token("\"text\"", line));
            } else if (character == '\'') {
                // 'a' and '\n' are characters, 'a without a second quote is a lifetime.
                int letter = index + 1 < text.length() ? Character.charCount(text.codePointAt(index + 1)) : 1;
                if (index + 1 < text.length() && text.charAt(index + 1) == '\\' || text.startsWith("'", index + 1 + letter)) {
                    index = quoted(text, index);
                    result.add(new Token("'c'", line));
                } else {
                    index++;
                    while (index < text.length() && Character.isUnicodeIdentifierPart(text.charAt(index))) index++;
                    result.add(new Token(text.substring(start, index), line));
                }
            } else if (Character.isUnicodeIdentifierStart(character) || character == '_' || Character.isDigit(character)) {
                while (index < text.length() && (Character.isUnicodeIdentifierPart(text.charAt(index)) || text.charAt(index) == '_')) index++;
                result.add(new Token(text.substring(start, index), line));
            } else {
                index += text.startsWith("->", index) || text.startsWith("=>", index) ? 2 : 1;
                result.add(new Token(text.substring(start, index), line));
            }
            index = Math.min(index, text.length());
            for (int seen = start; seen < index; seen++) if (text.charAt(seen) == '\n') line++;
        }
        int depth = 0;
        for (var token : result) {
            if (Set.of("(", "[", "{").contains(token.text())) depth++;
            if (Set.of(")", "]", "}").contains(token.text()) && --depth < 0) throw refused(path, token, "a bracket is closed that was not opened");
        }
        if (depth != 0) throw new UnsupportedJava(path + ": a bracket is not closed");
        return result;
    }

    /** The quote of r"..", r#".."#, br".." or cr"..", which know no escapes; -1 at anything else. */
    private static int rawString(String text, int index) {
        if (text.charAt(index) == 'b' || text.charAt(index) == 'c') index++;
        if (index >= text.length() || text.charAt(index) != 'r') return -1;
        index++;
        while (index < text.length() && text.charAt(index) == '#') index++;
        return index < text.length() && text.charAt(index) == '"' ? index : -1;
    }

    private static int quoted(String text, int index) {
        char quote = text.charAt(index++);
        while (index < text.length() && text.charAt(index) != quote) index += text.charAt(index) == '\\' ? 2 : 1;
        return index + 1;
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
