package dev.rjc.compiler.nativebridge;

import dev.rjc.compiler.nativebridge.RustFile.Struct;
import dev.rjc.compiler.nativebridge.RustFile.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The values of a Rust file that cross as bytes, because native code and Java have no common layout for them: those with texts,
 * lists, enums or Options in them. Makes the Java class that writes and reads them (with dev.rjc.runtime.bridge.RustBytes) and
 * the Rust code of the other side, which takes nothing on trust: a length beyond the end is a panic.
 */
final class RustPack {
    private final RustFile file;
    /** The types that need a method of their own; its number is the place here. */
    private final List<Type> types = new ArrayList<>();
    private boolean used;

    RustPack(RustFile file) {
        this.file = file;
    }

    boolean isEmpty() {
        return !used;
    }

    String className() {
        return "Rjc" + file.className;
    }

    /** The state to go back to when a declaration turns out to be nothing for Java. */
    int mark() {
        return used ? types.size() : -1;
    }

    void reset(int mark) {
        used = mark >= 0;
        types.subList(Math.max(mark, 0), types.size()).clear();
    }

    private int number(Type type) {
        used = true;
        if (!types.contains(type)) types.add(type);
        return types.indexOf(type);
    }

    /** The expression that makes the bytes of the value %s. */
    String writes(Type type) {
        return className() + ".pack" + number(type) + "(%s)";
    }

    /** The expression that makes the value of the bytes %s. */
    String reads(Type type) {
        return className() + ".open" + number(type) + "(%s)";
    }

    /** The Java value of an enum at a place. */
    String value(Struct struct, String place) {
        used = true;
        return className() + "." + values(struct) + "[" + place + "]";
    }

    private static String values(Struct struct) {
        return "VALUES_" + struct.name;
    }

    /** The Java type. */
    static String java(Type type) {
        return switch (type) {
            case Type.Num number -> RustFile.SCALARS.get(number.rust()).java();
            case Type.Text text -> "String";
            case Type.Named named -> named.struct().name;
            case Type.Many many -> java(many.element()) + "[]";
            case Type.Maybe maybe -> RustFile.OPTION + "<" + boxed(maybe.value()) + ">";
            case Type.Boxed box -> java(box.value());
            case Type.Row row -> java(row.element()) + "[]";
            case Type.Tuple tuple -> tuple(tuple) + tuple.parts().stream().map(RustPack::boxed).collect(Collectors.joining(", ", "<", ">"));
            case Type.Table table -> table.value() == null ? "java.util.Set<" + boxed(table.key()) + ">" : "java.util.Map<" + boxed(table.key()) + ", " + boxed(table.value()) + ">";
        };
    }

    private static String tuple(Type.Tuple tuple) {
        return "dev.rjc.rust.primitive.Tuple" + tuple.parts().size();
    }

    private static String boxed(Type type) {
        return type instanceof Type.Boxed box ? boxed(box.value()) : type instanceof Type.Num number ? RustFile.SCALARS.get(number.rust()).box() : java(type);
    }

    /** The Rust type, owned. */
    String rust(Type type) {
        return switch (type) {
            case Type.Num number -> number.rust();
            case Type.Text text -> "String";
            case Type.Named named -> file.conversion("own", named.struct().name);
            case Type.Many many -> "Vec<" + rust(many.element()) + ">";
            case Type.Maybe maybe -> "Option<" + rust(maybe.value()) + ">";
            case Type.Boxed box -> "Box<" + rust(box.value()) + ">";
            case Type.Row row -> "[" + rust(row.element()) + "; " + row.count() + "]";
            case Type.Tuple tuple -> tuple.parts().stream().map(this::rust).collect(Collectors.joining(", ", "(", ")"));
            case Type.Table table -> "std::collections::" + table.rust() + "<" + rust(table.key()) + (table.value() == null ? "" : ", " + rust(table.value())) + ">";
        };
    }

    private static String kind(Type.Num number) {
        String java = RustFile.SCALARS.get(number.rust()).java();
        return Character.toUpperCase(java.charAt(0)) + java.substring(1);
    }

    private String put(Type type, String value) {
        return switch (type) {
            case Type.Num number -> "out.put" + kind(number) + "(" + value + ");";
            case Type.Text text -> "out.putText(" + value + ");";
            case Type.Named named when named.struct().isEnum() -> "out.putInt(" + value + ".ordinal());";
            case Type.Many many when many.element() instanceof Type.Num -> "out.putAll(" + value + ");";
            case Type.Boxed box -> put(box.value(), value);
            default -> "put" + number(type) + "(out, " + value + ");";
        };
    }

    private String get(Type type) {
        return switch (type) {
            case Type.Num number -> "in.get" + kind(number) + "()";
            case Type.Text text -> "in.getText()";
            case Type.Named named when named.struct().isEnum() -> values(named.struct()) + "[in.getInt()]";
            case Type.Many many when many.element() instanceof Type.Num number -> "in.get" + kind(number) + "s()";
            case Type.Boxed box -> get(box.value());
            case Type.Row row -> get(new Type.Many(row.element()));
            default -> "get" + number(type) + "(in)";
        };
    }

    private static final String BYTES = "dev.rjc.runtime.bridge.RustBytes";

    /** The class, after its package. */
    String java() {
        var code = new StringBuilder("/** Writes and reads what crosses as bytes. */\n@SuppressWarnings({\"unchecked\", \"rawtypes\"})\nfinal class ").append(className()).append(" {\n    private ").append(className()).append("() {}\n");
        for (var struct : file.types()) {
            if (struct.isEnum()) code.append("\n    static final ").append(struct.name).append("[] ").append(values(struct)).append(" = ").append(struct.name).append(".values();\n");
        }
        // Writing a method may add types to the list.
        for (int index = 0; index < types.size(); index++) {
            var type = types.get(index);
            String java = java(type);
            code.append("\n    static dev.rjc.rust.primitive.slice.SliceU8 pack").append(index).append("(").append(java).append(" value) {\n        ").append(BYTES).append(" out = new ").append(BYTES).append("();\n        ")
                    .append(put(type, "value")).append("\n        return out.slice();\n    }\n\n    static ").append(java).append(" open").append(index)
                    .append("(byte[] bytes) {\n        ").append(BYTES).append(" in = new ").append(BYTES).append("(bytes);\n        return ").append(get(type)).append(";\n    }\n");
            if (type instanceof Type.Boxed || !put(type, "").startsWith("put")) continue;
            var put = new StringBuilder();
            String get;
            switch (type) {
                case Type.Named named when named.struct().isChoice() -> {
                    var made = new StringBuilder("        switch (in.getInt()) {\n");
                    int place = 0;
                    for (var value : named.struct().fields) {
                        var parts = value.parts() == null ? List.<RustFile.Field>of() : value.parts();
                        String of = java + "." + value.java();
                        put.append(place == 0 ? "        " : " else ").append("if (value instanceof ").append(of).append(" one) {\n            out.putInt(").append(place).append(");\n");
                        for (var part : parts) put.append("            ").append(put(part.type(), "one." + part.java() + "()")).append('\n');
                        put.append("        }");
                        made.append("            case ").append(place++).append(": return new ").append(of).append(parts.stream().map(part -> get(part.type())).collect(Collectors.joining(", ", "(", ")"))).append(";\n");
                    }
                    put.append(" else {\n            throw new NullPointerException(\"a ").append(java).append(" is null\");\n        }\n");
                    get = made + "            default: throw new IllegalStateException(\"no value of " + java + "\");\n        }\n";
                }
                case Type.Named named -> {
                    for (var field : named.struct().fields) put.append("        ").append(put(field.type(), "value." + field.java() + "()")).append('\n');
                    get = "        return new " + java + "(" + named.struct().fields.stream().map(field -> get(field.type())).collect(Collectors.joining(", ")) + ");\n";
                }
                case Type.Many many -> {
                    String element = java(many.element()), base = element;
                    if (many.element() instanceof Type.Named named && named.struct().flat()) put.append("        out.expect(value.length, ").append(bytes(named.struct())).append(");\n");
                    put.append("        out.putInt(value.length);\n        for (").append(element).append(" each : value) ").append(put(many.element(), "each")).append('\n');
                    var dimensions = new StringBuilder();
                    while (base.endsWith("[]")) {
                        base = base.substring(0, base.length() - 2);
                        dimensions.append("[]");
                    }
                    // Java makes no array of a type with arguments.
                    String array = base.contains("<") ? "(" + java + ") new " + base.substring(0, base.indexOf('<')) + "[size]" + dimensions : "new " + base + "[size]" + dimensions;
                    get = "        int size = in.getInt();\n        " + java + " value = " + array + ";\n        for (int index = 0; index < size; index++) value[index] = " + get(many.element())
                            + ";\n        return value;\n";
                }
                case Type.Maybe maybe -> {
                    put.append("        out.putBoolean(value.isSome());\n        if (value.isSome()) ").append(put(maybe.value(), "value.unwrap()")).append('\n');
                    get = "        return in.getBoolean() ? " + RustFile.OPTION + ".some(" + get(maybe.value()) + ") : " + RustFile.OPTION + ".none();\n";
                }
                case Type.Row row -> {
                    put.append("        if (value.length != ").append(row.count()).append(") throw new IllegalArgumentException(\"an array of ").append(row.count())
                            .append(" elements is needed, not of \" + value.length);\n        ").append(put(new Type.Many(row.element()), "value")).append('\n');
                    get = "        return " + get(type) + ";\n";
                }
                case Type.Tuple tuple -> {
                    var parts = new ArrayList<String>();
                    for (var part : tuple.parts()) {
                        put.append("        ").append(put(part, "value._" + parts.size() + "()")).append('\n');
                        parts.add(get(part));
                    }
                    get = "        return new " + tuple(tuple) + "<>(" + String.join(", ", parts) + ");\n";
                }
                case Type.Table table -> {
                    boolean set = table.value() == null;
                    // The order is that of Rust, and stays.
                    put.append("        out.putInt(value.size());\n        for (var each : value").append(set ? "" : ".entrySet()").append(") {\n            ").append(put(table.key(), set ? "each" : "each.getKey()"))
                            .append(set ? "" : "\n            " + put(table.value(), "each.getValue()")).append("\n        }\n");
                    get = "        int size = in.getInt();\n        " + java + " value = new java.util.LinkedHash" + (set ? "Set" : "Map") + "<>();\n        for (int index = 0; index < size; index++) value."
                            + (set ? "add(" + get(table.key()) : "put(" + get(table.key()) + ", " + get(table.value())) + ");\n        return value;\n";
                }
                default -> throw new IllegalStateException("no method for " + type);
            }
            code.append("\n    static void put").append(index).append("(").append(BYTES).append(" out, ").append(java).append(" value) {\n").append(put).append("    }\n\n    static ")
                    .append(java).append(" get").append(index).append("(").append(BYTES).append(" in) {\n").append(get).append("    }\n");
        }
        return code.append("}\n").toString();
    }

    /** How the user's types are written and read in Rust. */
    String rust() {
        var code = new StringBuilder();
        for (var struct : file.types()) {
            if (struct.isObject()) continue;
            String user = file.user(struct);
            code.append("impl __RjcPack for ").append(user).append(" {\n    #[inline]\n    fn pack(&self, out: &mut Vec<u8>) {\n");
            if (struct.isEnum()) code.append("        __RjcPack::pack(&").append(file.conversion("out", struct.name)).append("(self), out);\n");
            else if (struct.isChoice()) {
                code.append("        match self {\n");
                for (int place = 0; place < struct.fields.size(); place++) {
                    var value = struct.fields.get(place);
                    var parts = value.parts() == null ? List.<RustFile.Field>of() : value.parts();
                    code.append("            ").append(user).append("::").append(value.rust()).append(" { ").append(named(parts)).append(" } => {\n                __RjcPack::pack(&").append(place).append("i32, out);\n");
                    for (int part = 0; part < parts.size(); part++) code.append("                __RjcPack::pack(a").append(part).append(", out);\n");
                    code.append("            }\n");
                }
                code.append("        }\n");
            } else for (var field : struct.fields) code.append("        __RjcPack::pack(&self.").append(field.rust()).append(", out);\n");
            code.append("    }\n}\nimpl __RjcUnpack for ").append(user).append(" {\n    #[inline]\n    fn unpack(from: &mut &[u8]) -> Self {\n        ");
            if (struct.isEnum()) code.append(file.conversion("in", struct.name)).append("(__RjcUnpack::unpack(from))");
            else if (struct.isChoice()) {
                code.append("match <i32 as __RjcUnpack>::unpack(from) {\n");
                for (int place = 0; place < struct.fields.size(); place++) {
                    var value = struct.fields.get(place);
                    code.append("            ").append(place).append(" => ").append(user).append("::").append(value.rust()).append(" { ").append(value.parts() == null ? "" : unpacked(value.parts())).append(" },\n");
                }
                code.append("            _ => unreachable!(\"no value of ").append(struct.name).append("\"),\n        }");
            }
            else code.append(user).append(" { ").append(unpacked(struct.fields)).append(" }");
            code.append("\n    }\n");
            if (struct.flat()) {
                // One check for each element instead of one for each field.
                int bytes = bytes(struct);
                code.append("    fn unpack_all(from: &mut &[u8], count: usize) -> Vec<Self> {\n        __rjc_take(from, count.checked_mul(").append(bytes).append(").unwrap()).chunks_exact(")
                        .append(bytes).append(").map(|mut one| Self::unpack(&mut one)).collect()\n    }\n");
            }
            code.append("}\n");
        }
        return code.toString();
    }

    private static String unpacked(List<RustFile.Field> fields) {
        return fields.stream().map(field -> field.rust() + ": __RjcUnpack::unpack(from)").collect(Collectors.joining(", "));
    }

    private static String named(List<RustFile.Field> fields) {
        var names = new ArrayList<String>();
        for (var field : fields) names.add(field.rust() + ": a" + names.size());
        return String.join(", ", names);
    }

    /** The bytes of a struct of numbers: those of its fields, without gaps. */
    private static int bytes(Struct struct) {
        return struct.fields.stream().mapToInt(field -> field.type() instanceof Type.Named named ? bytes(named.struct()) : switch (RustFile.SCALARS.get(((Type.Num) field.type()).rust()).java()) {
            case "boolean", "byte" -> 1;
            case "short", "char" -> 2;
            case "int", "float" -> 4;
            default -> 8;
        }).sum();
    }

    /** The rules for the types of Rust itself. A list of numbers is copied as a whole. */
    static String support() {
        var code = new StringBuilder("""
                trait __RjcPack {
                    fn pack(&self, out: &mut Vec<u8>);
                    fn pack_all(values: &[Self], out: &mut Vec<u8>) where Self: Sized {
                        for value in values {
                            value.pack(out);
                        }
                    }
                }
                trait __RjcUnpack: Sized {
                    fn unpack(from: &mut &[u8]) -> Self;
                    fn unpack_all(from: &mut &[u8], count: usize) -> Vec<Self> {
                        (0..count).map(|_| Self::unpack(from)).collect()
                    }
                }
                #[allow(dead_code)]
                fn __rjc_packed<T: __RjcPack>(value: &T) -> Vec<i8> {
                    let mut out = Vec::new();
                    value.pack(&mut out);
                    out.into_iter().map(|byte| byte as i8).collect()
                }
                #[allow(dead_code)]
                fn __rjc_unpacked<T: __RjcUnpack>(mut bytes: &[u8]) -> T {
                    T::unpack(&mut bytes)
                }
                #[inline]
                fn __rjc_take<'a>(from: &mut &'a [u8], count: usize) -> &'a [u8] {
                    let (taken, rest) = from.split_at(count);
                    *from = rest;
                    taken
                }
                fn __rjc_count(from: &mut &[u8]) -> usize {
                    <i32 as __RjcUnpack>::unpack(from) as usize
                }
                fn __rjc_put_count(count: usize, out: &mut Vec<u8>) {
                    i32::try_from(count).expect("a Java array or text has no such length").pack(out);
                }
                impl<T: __RjcPack> __RjcPack for &T {
                    fn pack(&self, out: &mut Vec<u8>) {
                        (**self).pack(out);
                    }
                }
                impl __RjcPack for &str {
                    fn pack(&self, out: &mut Vec<u8>) {
                        __rjc_put_count(self.len(), out);
                        out.extend_from_slice(self.as_bytes());
                    }
                }
                impl __RjcPack for String {
                    fn pack(&self, out: &mut Vec<u8>) {
                        self.as_str().pack(out);
                    }
                }
                impl __RjcUnpack for String {
                    fn unpack(from: &mut &[u8]) -> Self {
                        let count = __rjc_count(from);
                        core::str::from_utf8(__rjc_take(from, count)).expect("Java's text is UTF-8").to_owned()
                    }
                }
                impl<T: __RjcPack> __RjcPack for &[T] {
                    fn pack(&self, out: &mut Vec<u8>) {
                        __rjc_put_count(self.len(), out);
                        T::pack_all(self, out);
                    }
                }
                impl<T: __RjcPack> __RjcPack for Vec<T> {
                    fn pack(&self, out: &mut Vec<u8>) {
                        self.as_slice().pack(out);
                    }
                }
                impl<T: __RjcUnpack> __RjcUnpack for Vec<T> {
                    fn unpack(from: &mut &[u8]) -> Self {
                        let count = __rjc_count(from);
                        T::unpack_all(from, count)
                    }
                }
                impl<T: __RjcPack> __RjcPack for Option<T> {
                    fn pack(&self, out: &mut Vec<u8>) {
                        self.is_some().pack(out);
                        if let Some(value) = self {
                            value.pack(out);
                        }
                    }
                }
                impl<T: __RjcUnpack> __RjcUnpack for Option<T> {
                    fn unpack(from: &mut &[u8]) -> Self {
                        <bool as __RjcUnpack>::unpack(from).then(|| T::unpack(from))
                    }
                }
                impl<T: __RjcPack> __RjcPack for Box<T> {
                    fn pack(&self, out: &mut Vec<u8>) {
                        (**self).pack(out);
                    }
                }
                impl<T: __RjcUnpack> __RjcUnpack for Box<T> {
                    fn unpack(from: &mut &[u8]) -> Self {
                        Box::new(T::unpack(from))
                    }
                }
                impl<T: __RjcPack, const N: usize> __RjcPack for [T; N] {
                    fn pack(&self, out: &mut Vec<u8>) {
                        self.as_slice().pack(out);
                    }
                }
                impl<T: __RjcUnpack, const N: usize> __RjcUnpack for [T; N] {
                    fn unpack(from: &mut &[u8]) -> Self {
                        Vec::<T>::unpack(from).try_into().ok().expect("Java checked the length")
                    }
                }
                impl __RjcPack for bool {
                    fn pack(&self, out: &mut Vec<u8>) {
                        out.push(*self as u8);
                    }
                }
                impl __RjcUnpack for bool {
                    fn unpack(from: &mut &[u8]) -> Self {
                        __rjc_take(from, 1)[0] != 0
                    }
                }
                """);
        for (String names : List.of("A B", "A B C", "A B C D")) {
            var parts = List.of(names.split(" "));
            String all = String.join(", ", parts);
            code.append("impl<").append(String.join(": __RjcPack, ", parts)).append(": __RjcPack> __RjcPack for (").append(all).append(") {\n    fn pack(&self, out: &mut Vec<u8>) {\n");
            for (int part = 0; part < parts.size(); part++) code.append("        self.").append(part).append(".pack(out);\n");
            code.append("    }\n}\nimpl<").append(String.join(": __RjcUnpack, ", parts)).append(": __RjcUnpack> __RjcUnpack for (").append(all).append(") {\n    fn unpack(from: &mut &[u8]) -> Self {\n        (")
                    .append(parts.stream().map(part -> part + "::unpack(from)").collect(Collectors.joining(", "))).append(")\n    }\n}\n");
        }
        for (String table : List.of("HashMap", "BTreeMap", "HashSet", "BTreeSet")) {
            boolean map = table.endsWith("Map");
            String key = table.startsWith("Hash") ? "Eq + core::hash::Hash" : "Ord", type = "std::collections::" + table + (map ? "<K, V>" : "<K>");
            code.append("""
                    impl<K: __RjcPack%1$s> __RjcPack for %3$s {
                        fn pack(&self, out: &mut Vec<u8>) {
                            __rjc_put_count(self.len(), out);
                            for %4$s in self {
                                %5$s
                            }
                        }
                    }
                    impl<K: __RjcUnpack + %6$s%2$s> __RjcUnpack for %3$s {
                        fn unpack(from: &mut &[u8]) -> Self {
                            let count = __rjc_count(from);
                            (0..count).map(|_| %7$s).collect()
                        }
                    }
                    """.formatted(map ? ", V: __RjcPack" : "", map ? ", V: __RjcUnpack" : "", type, map ? "(key, value)" : "key", map ? "key.pack(out);\n            value.pack(out);" : "key.pack(out);", key,
                    map ? "(K::unpack(from), V::unpack(from))" : "K::unpack(from)"));
        }
        for (var entry : new java.util.TreeMap<>(RustFile.SCALARS).entrySet()) {
            var scalar = entry.getValue();
            if (scalar.carrier().equals("bool")) continue;
            code.append("""
                    impl __RjcPack for %1$s {
                        fn pack(&self, out: &mut Vec<u8>) {
                            out.extend_from_slice(&%3$s.to_le_bytes());
                        }
                        fn pack_all(values: &[Self], out: &mut Vec<u8>) {
                            const SIZE: usize = core::mem::size_of::<%2$s>();
                            let start = out.len();
                            out.resize(start + values.len() * SIZE, 0);
                            for (place, value) in out[start..].chunks_exact_mut(SIZE).zip(values) {
                                place.copy_from_slice(&%4$s.to_le_bytes());
                            }
                        }
                    }
                    impl __RjcUnpack for %1$s {
                        #[inline]
                        fn unpack(from: &mut &[u8]) -> Self {
                            const SIZE: usize = core::mem::size_of::<%2$s>();
                            let value = %2$s::from_le_bytes(__rjc_take(from, SIZE).try_into().unwrap());
                            %5$s
                        }
                        fn unpack_all(from: &mut &[u8], count: usize) -> Vec<Self> {
                            const SIZE: usize = core::mem::size_of::<%2$s>();
                            __rjc_take(from, count.checked_mul(SIZE).unwrap()).chunks_exact(SIZE).map(|bytes| {
                                let value = %2$s::from_le_bytes(bytes.try_into().unwrap());
                                %5$s
                            }).collect()
                        }
                    }
                    """.formatted(entry.getKey(), scalar.carrier(), scalar.out().formatted("(*self)"), scalar.out().formatted("(*value)"), scalar.in().formatted("value")));
        }
        return code.toString();
    }
}
