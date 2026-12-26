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
            case Type.Maybe maybe -> RustFile.OPTION + "<" + (maybe.value() instanceof Type.Num number ? RustFile.SCALARS.get(number.rust()).box() : java(maybe.value())) + ">";
        };
    }

    /** The Rust type, owned. */
    String rust(Type type) {
        return switch (type) {
            case Type.Num number -> number.rust();
            case Type.Text text -> "String";
            case Type.Named named -> file.conversion("own", named.struct().name);
            case Type.Many many -> "Vec<" + rust(many.element()) + ">";
            case Type.Maybe maybe -> "Option<" + rust(maybe.value()) + ">";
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
            default -> "put" + number(type) + "(out, " + value + ");";
        };
    }

    private String get(Type type) {
        return switch (type) {
            case Type.Num number -> "in.get" + kind(number) + "()";
            case Type.Text text -> "in.getText()";
            case Type.Named named when named.struct().isEnum() -> values(named.struct()) + "[in.getInt()]";
            case Type.Many many when many.element() instanceof Type.Num number -> "in.get" + kind(number) + "s()";
            default -> "get" + number(type) + "(in)";
        };
    }

    private static final String BYTES = "dev.rjc.runtime.bridge.RustBytes";

    /** The class, after its package. */
    String java() {
        var code = new StringBuilder("/** Writes and reads what crosses as bytes. */\n@SuppressWarnings(\"unchecked\")\nfinal class ").append(className()).append(" {\n    private ").append(className()).append("() {}\n");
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
            if (!put(type, "").startsWith("put")) continue;
            var put = new StringBuilder();
            String get;
            switch (type) {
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
                    String array = base.contains("<") ? "(" + java + ") new " + base.substring(0, base.indexOf('<')) + "<?>[size]" + dimensions : "new " + base + "[size]" + dimensions;
                    get = "        int size = in.getInt();\n        " + java + " value = " + array + ";\n        for (int index = 0; index < size; index++) value[index] = " + get(many.element())
                            + ";\n        return value;\n";
                }
                case Type.Maybe maybe -> {
                    put.append("        out.putBoolean(value.isSome());\n        if (value.isSome()) ").append(put(maybe.value(), "value.unwrap()")).append('\n');
                    get = "        return in.getBoolean() ? " + RustFile.OPTION + ".some(" + get(maybe.value()) + ") : " + RustFile.OPTION + ".none();\n";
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
            String user = file.user(struct);
            code.append("impl __RjcPack for ").append(user).append(" {\n    #[inline]\n    fn pack(&self, out: &mut Vec<u8>) {\n");
            if (struct.isEnum()) code.append("        __RjcPack::pack(&").append(file.conversion("out", struct.name)).append("(self), out);\n");
            else for (var field : struct.fields) code.append("        __RjcPack::pack(&self.").append(field.rust()).append(", out);\n");
            code.append("    }\n}\nimpl __RjcUnpack for ").append(user).append(" {\n    #[inline]\n    fn unpack(from: &mut &[u8]) -> Self {\n        ");
            if (struct.isEnum()) code.append(file.conversion("in", struct.name)).append("(__RjcUnpack::unpack(from))");
            else code.append(user).append(" { ").append(struct.fields.stream().map(field -> field.rust() + ": __RjcUnpack::unpack(from)").collect(Collectors.joining(", "))).append(" }");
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
