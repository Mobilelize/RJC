"""Generate core::any: the name and the identity of a type, TypeId, for a class or a value.

Source, rust-src 1.94.1: core/src/any.rs.

Rust gives these functions a type, type_name::<i32>(). A class stands for it, as for Layout: Types.typeName(int.class). The
classes are those of generate_layout.py whose class alone says the type. rustc computes the names in the test, so a wrong
one is found there. Any other class, such as one of the program, has its Java name.

Classes that stand for one Rust type have one TypeId: int.class, Integer.class and I32.class are i32. A class with type
parameters has none, because Rc<Integer> and Rc<String> are one class in Java and two types in Rust.

In native code a class literal is a PhantomData<T>, and the trait RjcType holds for the types of the table alone.

The test cases are a table (tools/generators/generate_cases.py). Called by tools/generate_families.py; it has
no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families
import generate_layout

JAVA = families.JAVA
TEST = families.TEST.with_name("RustAnyTest.java")
VECTORS = families.VECTORS.with_name("rust-any.tsv")
ID = "core::any::TypeId"
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
CLASS = "the class stands for Rust's type argument: int.class is i32, VecI32.class is Vec<i32>"
VALUE = "a String, a slice, an array or a Place stands for what it refers to"

# Where a public type is declared, which its name says.
DECLARED = (("core::alloc::", "core::alloc::layout::"), ("core::net::Ip", "core::net::ip_addr::Ip"), ("core::net::Socket", "core::net::socket_addr::Socket"),
            ("core::ops::Range", "core::ops::range::Range"), ("std::collections::BinaryHeap", "alloc::collections::binary_heap::BinaryHeap"),
            ("std::collections::HashSet", "std::collections::hash::set::HashSet"), ("std::collections::BTreeSet", "alloc::collections::btree::set::BTreeSet"),
            ("core::num::NonZero", "core::num::nonzero::NonZero"), ("core::num::Wrapping", "core::num::wrapping::Wrapping"),
            ("core::num::Saturating", "core::num::saturating::Saturating"), ("Vec<", "alloc::vec::Vec<"), ("std::collections::VecDeque", "alloc::collections::vec_deque::VecDeque"),
            ("std::collections::LinkedList", "alloc::collections::linked_list::LinkedList"), ("String", "alloc::string::String"))
# (Java classes, Rust type as a program writes it, its name)
NAMED = [(classes, rust, next((name + rust[len(path):] for path, name in DECLARED if rust.startswith(path)), rust))
         for classes, rust, _, _, _, generics in generate_layout.KNOWN if not generics]

MEMBERS = {
    "Types": [
        Member(("core::any::type_name",), "public static <T> String typeName(Class<T> type)",
               "String name = rust(type);\n        return name == null ? type.getTypeName() : name;", CLASS + "; a class that stands for no Rust type has its Java name"),
        Member(("core::any::type_name_of_val",), "public static <T> String typeNameOfVal(T val)",
               "return val instanceof Place<?> place ? typeNameOfVal(place.get()) : typeName(val.getClass());", VALUE),
        Member(("core::any::Any::type_id",), "public static <T> TypeId typeId(T self)",
               "return self instanceof Place<?> place ? typeId(place.get()) : TypeId.of(self.getClass());", VALUE),
    ],
    "TypeId": [
        Member((f"{ID}::of",), "public static <T> TypeId of(Class<T> type)",
               "String name = Types.rust(type);\n        if (name != null) return new TypeId(name);\n"
               "        if (type.getTypeParameters().length != 0) throw new IllegalArgumentException(type.getName() + \" does not say its type arguments\");\n"
               "        return new TypeId(type);", CLASS + "; a class with type parameters is refused"),
        Member(("core::clone::Clone::clone",), "public TypeId clone()", "return this;", "", ID),
        Member(("core::cmp::PartialEq::eq",), "public boolean eq(TypeId other)", "return type.equals(other.type);", "", ID),
    ],
}


def body(name):
    return "".join(member.java() for member in MEMBERS[name]).rstrip("\n")


def classes(items):
    names = "".join("            case " + ", ".join(f'"{name}"' for name in found) + f' -> "{name}";\n' for found, _, name in NAMED)
    traits = ("core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq", "core::hash::Hash")
    tag = families.rust_tag([ID] + [identifier for of in traits for identifier in families.impl_ids(items, ID, (of,), (of,))])
    return {
        "Types": HEAD + f"""import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;

/**
 * Functions of Rust's module {{@code core::any}}: the name of a type and its {{@link TypeId}}. The names are for people to read:
 * Rust does not promise them, and another version may have others.
 */
public final class Types {{
    private static final String SLICE = "dev.rjc.rust.primitive.slice.Slice";

    private Types() {{}}

    /** The name of the Rust type that a class stands for; null if its class does not say one. */
    static String rust(Class<?> type) {{
        if (type == String.class) return "str";
        String name = type.getName(), items = null;
        if (type.isArray()) items = known(type.getComponentType().getName());
        else if (!name.startsWith(SLICE)) return known(name);
        else items = known("dev.rjc.rust.primitive." + name.substring(SLICE.length() + (name.startsWith("Mut", SLICE.length()) ? 3 : 0)));
        return items == null ? null : "[" + items + "]";
    }}

    /** By name, so that no class is loaded for it. */
    private static String known(String name) {{
        return switch (name) {{
{names}            default -> null;
        }};
    }}

{body("Types")}
}}
""",
        "TypeId": HEAD + f"""import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {ID}}}: which type something is. The classes that stand for one Rust type have one id: {{@code int.class}},
 * {{@code Integer.class}} and {{@code I32.class}}. Rust's order of two ids, which it does not define, is not here.
 */
{tag}
public final class TypeId {{
    private final Object type;          // the name of a Rust type, or a class that stands for none

    private TypeId(Object type) {{
        this.type = type;
    }}

{body("TypeId")}

    @Override public boolean equals(Object other) {{
        return other instanceof TypeId && eq((TypeId) other);
    }}

    @Override public int hashCode() {{
        return type.hashCode();
    }}

    /** The type; Rust's {{@code Debug}} prints a number, which is another one in each version. */
    @Override public String toString() {{
        return "TypeId(" + (type instanceof Class<?> of ? of.getTypeName() : type) + ")";
    }}
}}
""",
    }


# ---- native forms ------------------------------------------------------------------------------------------

TYPE, HELD = "a0: core::marker::PhantomData<T>", "a0: &T"
TRAIT = ("/// The types that a Java class names.\ntrait RjcType: 'static { fn named(_: Option<&Self>) {} }\nimpl RjcType for str {}\nimpl<T: RjcType> RjcType for [T] {}\n"
         + "".join(f"impl RjcType for {rust} {{}}\n" for _, rust, _ in NAMED))


def native_rows():
    rows = []

    def add(java, name, inputs, result, code, receiver=False, generics=()):
        rust = f"__rjc_{java.lower()}_{name.lower()}"
        code = f"{{ let _ = a0; RjcType::named(None::<&T>); {code} }}" if generics else code
        rows.append(families.Row(f"dev.rjc.rust.{java}", name, len(inputs) - receiver, receiver, False, rust,
                                 families.wrapper(rust, list(generics), inputs, result, code, False)))

    sized, held = ["T: RjcType"], ["T: RjcType + ?Sized"]
    add("Types", "typeName", [TYPE], "&'static str", "core::any::type_name::<T>()", generics=sized)
    add("Types", "typeNameOfVal", [HELD], "&'static str", "core::any::type_name_of_val(a0)", generics=held)
    add("Types", "typeId", [HELD], ID, f"{ID}::of::<T>()", generics=held)
    add("TypeId", "of", [TYPE], ID, f"{ID}::of::<T>()", generics=sized)
    add("TypeId", "clone", [f"a0: {ID}"], ID, "a0", True)
    add("TypeId", "eq", [f"a0: {ID}", f"a1: {ID}"], "bool", "a0 == a1", True)
    rows.append(families.Row("dev.rjc.rust.Types", "<type>", -2, False, False, "RjcType::named", TRAIT))
    return rows


# ---- tests ---------------------------------------------------------------------------------------------------

VALUES = (("i32", "&5i32", "5"), ("bool", "&true", "true"), ("u16", "&7u16", "'a'"), ("f64", "&1.0f64", "1.0"), ("str", "\"text\"", '"text"'), ("slice", "&[1i32, 2][..]", "SliceI32.of(1, 2)"),
          ("mutable slice", "&*&mut [1i16, 2][..]", "SliceMutI16.of(new short[] {1, 2})"), ("slice of u8", "&[1u8, 2][..]", "SliceU8.of((byte) 1, (byte) 2)"), ("array", "&[1i64, 2][..]", "new long[] {1, 2}"),
          ("&mut", "&*&mut 5i64", "cell(5L)"), ("Vec", "&vec![1i32]", "new VecI32()"), ("Duration", "&std::time::Duration::ZERO", "Duration.ZERO"), ("()", "&()", "Tuple0.UNIT"),
          ("TypeId of a Layout", "&std::alloc::Layout::new::<i32>()", "new Layout(int.class)"))


def cases():
    found = []
    for found_classes, rust, _ in NAMED:
        java = ", ".join(f"{name.removeprefix('java.lang.').removeprefix('dev.rjc.rust.')}.class" for name in found_classes)
        found.append(Case("core::any::type_name", found_classes[-1].split(".")[-1], f"type_name::<{rust}>().to_string()", f"return same({java});"))
    for label, rust, java in VALUES:
        found.append(Case("core::any::type_name_of_val", label, f"type_name_of_val({rust}).to_string()", f"return Types.typeNameOfVal({java});"))
        others = ("i32", "int.class"), ("bool", "Boolean.class"), ("str", "String.class"), ("[i32]", "int[].class"), ("[i64]", "long[].class"), ("i64", "I64.class"), ("u16", "char.class"), ("Vec<i32>", "VecI32.class"), ("()", "Tuple0.class")
        found.append(Case("core::any::Any::type_id", label, f"[{', '.join(f'TypeId::of::<{of}>()' for of, _ in others)}].map(|id| id == of({rust})).map(|same| same.to_string()).join(\" \")",
                          f"var all = new java.util.ArrayList<String>(); for (var of : new Class<?>[] {{{', '.join(of for _, of in others)}}}) all.add(String.valueOf(TypeId.of(of).eq(Types.typeId({java})))); return String.join(\" \", all);"))
    found.append(Case("core::cmp::PartialEq::eq", "TypeId", "let a = TypeId::of::<i32>(); let b = TypeId::of::<u32>(); format!(\"{} {}\", a == a.clone(), a == b)",
                      "var a = TypeId.of(int.class); var b = TypeId.of(U32.class); return a.equals(a.clone()) + \" \" + a.equals(b);"))
    found.append(Case(f"{ID}::of", "in a map", "let mut m = std::collections::HashMap::new(); m.insert(TypeId::of::<i32>(), 1); m.insert(TypeId::of::<f64>(), 2); m.insert(TypeId::of::<i32>(), 3); format!(\"{} {:?} {:?}\", m.len(), m.get(&TypeId::of::<i32>()), m.get(&TypeId::of::<u8>()))",
                      "var m = new java.util.HashMap<TypeId, Integer>(); m.put(TypeId.of(int.class), 1); m.put(TypeId.of(Double.class), 2); m.put(TypeId.of(I32.class), 3); return m.size() + \" \" + d(Option.fromNullable(m.get(TypeId.of(int.class)))) + \" \" + d(Option.fromNullable(m.get(TypeId.of(U8.class))));"))
    return found


HELPERS = """
    /** The name of the classes, which is one, as is their id. */
    private static String same(Class<?>... types) {
        for (Class<?> type : types) {
            assertEquals(Types.typeName(types[0]), Types.typeName(type));
            assertEquals(TypeId.of(types[0]), TypeId.of(type));
        }
        return Types.typeName(types[0]);
    }

    private record Own(int value) {}

    /** What has no Rust type: a class of the program is itself, and one with type parameters does not say which type it is. */
    @org.junit.jupiter.api.Test void otherClasses() {
        assertEquals(Own.class.getName(), Types.typeNameOfVal(new Own(1)));
        assertEquals(TypeId.of(Own.class), Types.typeId(new Own(1)));
        assertEquals(false, TypeId.of(Own.class).eq(TypeId.of(Object.class)));
        assertEquals(Rc.class.getName(), Types.typeNameOfVal(new Rc<>(1)));
        assertEquals("java.lang.String[]", Types.typeName(String[].class));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> TypeId.of(Rc.class));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> Types.typeId(Option.some(1)));
    }
"""
TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs core::any (tools/generators/generate_any.py).", java_helpers=HELPERS,
                             rust_prelude="use std::any::{type_name, type_name_of_val, TypeId};\n\nfn of<T: ?Sized + 'static>(_: &T) -> TypeId {\n    TypeId::of::<T>()\n}\n\n")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for members in MEMBERS.values() for member in members]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in classes(items).items()}}
        self.rust_types = {"Types": "core::any::Types", "TypeId": ID}
        self.count = self.rules = len(everything)
        self.classes = len(MEMBERS)
        self.rows, self.types = native_rows(), (("dev.rjc.rust.TypeId", (ID, f"{ID}::of::<()>()", "copy")),)

    def rust_program(self):
        return TABLE.rust_programs()
