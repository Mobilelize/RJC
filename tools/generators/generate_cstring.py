"""Generate the strings of C: core::ffi::CStr, alloc::ffi::CString and their errors.

Source, rust-src 1.94.1: core/src/ffi/c_str.rs, alloc/src/ffi/c_str.rs and core/src/bstr/mod.rs (the Debug text of bytes).

A pointer has no form: plain Java has no address, and to read one needs the caller's word that it is good. Java gives a C function
the bytes with their nul, which toBytesWithNul has.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case
from generate_forms import Forms, LOSSY
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustCStringTest.java")
VECTORS = families.VECTORS.with_name("rust-cstring.tsv")
CORE = Forms("core::ffi::", {name: name for name in ("CStr", "FromBytesWithNulError", "FromBytesUntilNulError")})
ALLOC = Forms("alloc::ffi::", {name: name for name in ("CString", "NulError", "FromVecWithNulError", "IntoStringError")})
CSTR, CSTRING = "std::ffi::CStr", "std::ffi::CString"
EQ, CMP, CLONE, DEFAULT = "core::cmp::PartialEq::eq", "core::cmp::Ord::cmp", "core::clone::Clone::clone", "core::default::Default::default"
INTO = "Rust takes every type that is Into<Vec<u8>>: a String, a SliceU8, a RustString or a VecU8 here"
ORDERING = "core::cmp::Ordering"


def value(forms, java, rust, lent):
    """Equality and clone of a class that has equals."""
    forms.add(java, EQ, f"boolean eq({java} other)", "return equals(other);", ([f"a0: &{rust}", f"a1: &{rust}"], "bool", "a0 == a1"), fallible=False)
    if not lent:
        copy = {"CString": "new CString(bytes.clone())", "FromBytesWithNulError": "this", "FromBytesUntilNulError": "this"}.get(java)
        forms.add(java, CLONE, f"{java} clone()", f"return {copy};", ([f"a0: &{rust}"], rust, "a0.clone()"))


def functions():
    add, lent = CORE.add, f"a0: &'a {CSTR}"
    life = ["'a"]
    add("CStr", "from_bytes_with_nul", "static Result<CStr, FromBytesWithNulError> fromBytesWithNul(SliceU8 bytes)", """long nul = nul(bytes);
        if (nul == bytes.length - 1L && nul >= 0) return Result.ok(new CStr(bytes));
        return Result.err(new FromBytesWithNulError(nul));""", (["a0: &'a [u8]"], f"core::result::Result<&'a {CSTR}, core::ffi::FromBytesWithNulError>", f"{CSTR}::from_bytes_with_nul(a0)"), generics=life, fallible=False)
    add("CStr", "from_bytes_until_nul", "static Result<CStr, FromBytesUntilNulError> fromBytesUntilNul(SliceU8 bytes)", """long nul = nul(bytes);
        return nul < 0 ? Result.err(new FromBytesUntilNulError()) : Result.ok(new CStr(new SliceU8(bytes.data, bytes.offset, (int) nul + 1)));""",
        (["a0: &'a [u8]"], f"core::result::Result<&'a {CSTR}, core::ffi::FromBytesUntilNulError>", f"{CSTR}::from_bytes_until_nul(a0)"), generics=life, fallible=False)
    add("CStr", "count_bytes", "long countBytes()", "return bytes.length - 1;", ([lent], "i64", "a0.count_bytes() as i64"), generics=life, fallible=False)
    add("CStr", "is_empty", "boolean isEmpty()", "return bytes.length == 1;", ([lent], "bool", "a0.is_empty()"), generics=life, fallible=False)
    add("CStr", "to_bytes", "SliceU8 toBytes()", "return new SliceU8(bytes.data, bytes.offset, bytes.length - 1);", ([lent], "&'a [u8]", "a0.to_bytes()"), generics=life, fallible=False)
    add("CStr", "to_bytes_with_nul", "SliceU8 toBytesWithNul()", "return bytes;", ([lent], "&'a [u8]", "a0.to_bytes_with_nul()"), generics=life, fallible=False)
    add("CStr", "to_str", "Result<String, Utf8Error> toStr()", "return Str.fromUtf8(toBytes());", ([lent], "core::result::Result<&'a str, core::str::Utf8Error>", "a0.to_str()"), generics=life, fallible=False)
    CORE.plain("CStr", f"""
    /**
     * Rust's {{@code CStr::to_string_lossy}}, which alloc adds to this type of core.
     * <p>{LOSSY}.
     */
    public String toStringLossy() {{
        return RustString.fromUtf8Lossy(toBytes());
    }}
""")
    CORE.row("CStr", "toStringLossy", [lent, "text_store: &'a mut String"], "&'a str", "{ *text_store = a0.to_string_lossy().into_owned(); text_store.as_str() }", 0, True, generics=life)
    add("CStr", "alloc::borrow::ToOwned::to_owned", "CString toOwned()", "return new CString(Arrays.copyOfRange(bytes.data, bytes.offset, bytes.offset + bytes.length));", ([lent], CSTRING, "a0.to_owned()"), generics=life, adapted="ToOwned::Owned of a CStr is a CString")
    add("CStr", "core::ops::Index::index", "CStr index(long start)", """if (Long.compareUnsigned(start, bytes.length) >= 0) {
            throw new Panic("index out of bounds: the len is " + bytes.length + " but the index is " + Long.toUnsignedString(start));
        }
        return new CStr(new SliceU8(bytes.data, bytes.offset + (int) start, bytes.length - (int) start));""", ([lent, "a1: i64"], f"&'a {CSTR}", "&a0[a1 as usize..]"), generics=life,
        adapted="Rust's index is the range from start")
    add("CStr", DEFAULT, "static CStr default_()", "return new CStr(SliceU8.of((byte) 0));", ([], f"&'static {CSTR}", "Default::default()"), fallible=False, part="&core::ffi::CStr")
    value(CORE, "CStr", CSTR, True)
    add("CStr", CMP, "Ordering cmp(CStr other)", "int order = compareTo(other);\n        return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;", ([f"a0: &{CSTR}", f"a1: &{CSTR}"], ORDERING, "a0.cmp(a1)"), fallible=False)
    with_nul = "core::ffi::FromBytesWithNulError"
    CORE.plain("FromBytesWithNulError", f"""
    /** The position of a nul before the end, or none if the error is the other variant. */
    @Rust(value = "{with_nul}::InteriorNul", adapted = "a variant of Rust's enum, asked for by a function")
    public Option<Long> interiorNul() {{
        return position < 0 ? Option.none() : Option.some(position);
    }}

    /** Whether there was no nul at all. */
    @Rust(value = "{with_nul}::NotNulTerminated", adapted = "a variant of Rust's enum, asked for by a function")
    public boolean isNotNulTerminated() {{
        return position < 0;
    }}
""")
    CORE.row("FromBytesWithNulError", "interiorNul", [f"a0: &{with_nul}"], "Option<i64>", f"match a0 {{ {with_nul}::InteriorNul {{ position }} => Some(*position as i64), _ => None }}", 0, True, fallible=False)
    CORE.row("FromBytesWithNulError", "isNotNulTerminated", [f"a0: &{with_nul}"], "bool", f"matches!(a0, {with_nul}::NotNulTerminated)", 0, True, fallible=False)
    value(CORE, "FromBytesWithNulError", with_nul, False)
    value(CORE, "FromBytesUntilNulError", "core::ffi::FromBytesUntilNulError", False)

    add, lent = ALLOC.add, f"a0: &'a {CSTRING}"
    nul = "std::ffi::NulError"
    add("CString", "new", "static Result<CString, NulError> tryNew(SliceU8 t)", """long nul = CStr.nul(t);
        return nul < 0 ? Result.ok(new CString(Arrays.copyOf(Arrays.copyOfRange(t.data, t.offset, t.offset + t.length), t.length + 1))) : Result.err(new NulError(nul, t.toVec()));""",
        (["a0: T"], f"core::result::Result<{CSTRING}, {nul}>", f"{CSTRING}::new(a0)"), generics=["T: Into<Vec<u8>>"], moves=True, adapted=f"{INTO}. A constructor of Java gives no Result",
        overloads=[("String t", "Str.asBytes(t)"), ("VecU8 t", "t.asSlice()"), ("RustString t", "t.asBytes()")])
    add("CString", "core::str::FromStr::from_str", "static Result<CString, NulError> fromStr(String s)", "return tryNew(s);", (["a0: &str"], f"core::result::Result<{CSTRING}, {nul}>", f"a0.parse::<{CSTRING}>()"))
    add("CString", "from_vec_with_nul", "static Result<CString, FromVecWithNulError> fromVecWithNul(VecU8 v)", """Result<CStr, FromBytesWithNulError> read = CStr.fromBytesWithNul(v.asSlice());
        return read.isErr() ? Result.err(new FromVecWithNulError(read.unwrapErr(), v)) : Result.ok(read.unwrap().toOwned());""",
        (["a0: Vec<u8>"], f"core::result::Result<{CSTRING}, std::ffi::FromVecWithNulError>", f"{CSTRING}::from_vec_with_nul(a0)"), moves=True)
    add("CString", "into_string", "Result<RustString, IntoStringError> intoString()", """Result<String, Utf8Error> text = asCStr().toStr();
        return text.isOk() ? Result.ok(Str.toOwned(text.unwrap())) : Result.err(new IntoStringError(this, text.unwrapErr()));""",
        ([f"a0: {CSTRING}"], "core::result::Result<String, std::ffi::IntoStringError>", "a0.into_string()"), moves=True)
    add("CString", "into_bytes", "VecU8 intoBytes()", "return asBytes().toVec();", ([f"a0: {CSTRING}"], "Vec<u8>", "a0.into_bytes()"), moves=True)
    add("CString", "into_bytes_with_nul", "VecU8 intoBytesWithNul()", "return asBytesWithNul().toVec();", ([f"a0: {CSTRING}"], "Vec<u8>", "a0.into_bytes_with_nul()"), moves=True)
    add("CString", "as_bytes", "SliceU8 asBytes()", "return new SliceU8(bytes, 0, bytes.length - 1);", ([lent], "&'a [u8]", "a0.as_bytes()"), generics=life, fallible=False)
    add("CString", "as_bytes_with_nul", "SliceU8 asBytesWithNul()", "return SliceU8.of(bytes);", ([lent], "&'a [u8]", "a0.as_bytes_with_nul()"), generics=life, fallible=False)
    add("CString", "as_c_str", "CStr asCStr()", "return new CStr(SliceU8.of(bytes));", ([lent], f"&'a {CSTR}", "a0.as_c_str()"), generics=life, fallible=False)
    add("CString", DEFAULT, "static CString default_()", "return new CString(new byte[1]);", ([], CSTRING, f"{CSTRING}::default()"))
    value(ALLOC, "CString", CSTRING, False)
    add("CString", CMP, "Ordering cmp(CString other)", "return asCStr().cmp(other.asCStr());", ([f"a0: &{CSTRING}", f"a1: &{CSTRING}"], ORDERING, "a0.cmp(a1)"), fallible=False)
    add("NulError", "nul_position", "long nulPosition()", "return position;", ([f"a0: &{nul}"], "i64", "a0.nul_position() as i64"), fallible=False)
    add("NulError", "into_vec", "VecU8 intoVec()", "return bytes;", ([f"a0: {nul}"], "Vec<u8>", "a0.into_vec()"), moves=True, fallible=False)
    from_vec, into = "std::ffi::FromVecWithNulError", "std::ffi::IntoStringError"
    add("FromVecWithNulError", "as_bytes", "SliceU8 asBytes()", "return bytes.asSlice();", ([f"a0: &'a {from_vec}"], "&'a [u8]", "a0.as_bytes()"), generics=life, fallible=False)
    add("FromVecWithNulError", "into_bytes", "VecU8 intoBytes()", "return bytes;", ([f"a0: {from_vec}"], "Vec<u8>", "a0.into_bytes()"), moves=True, fallible=False)
    add("IntoStringError", "into_cstring", "CString intoCstring()", "return inner;", ([f"a0: {into}"], CSTRING, "a0.into_cstring()"), moves=True, fallible=False)
    add("IntoStringError", "utf8_error", "Utf8Error utf8Error()", "return error;", ([f"a0: &{into}"], "core::str::Utf8Error", "a0.utf8_error()"), fallible=False)


functions()


# ---- classes -------------------------------------------------------------------------------------------------

IMPORTS = ("dev.rjc.runtime.Option", "dev.rjc.runtime.Result", "dev.rjc.rust.Panic", "dev.rjc.upstream.Rust", "java.util.Arrays")
POINTER = "Java has no address, and to read one needs the caller's word that it is good"
UNCHECKED = "it takes the caller's word for the bytes; the checked function does the same"
BOXED = "a Box of a type without a size has no Java form: CString owns the bytes"


def classes(items):
    def made(forms, java, about, fields, traits, missing=None, extends=""):
        rust = forms.rust(java)
        tag = families.rust_tag([rust] + families.impl_ids(items, rust, traits), missing=missing)
        body = f"{fields}{forms.body(java)}"
        imports = "".join(f"import {name};\n" for name in IMPORTS if f"{name.rsplit('.', 1)[1]}" in body or name.endswith("Rust"))
        return f"{families.HEADER}package dev.rjc.rust;\n\n{imports}\n/**\n * {about}\n */\n{tag}\npublic final class {java}{extends} {{\n{body}\n}}\n"

    order = ("core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord", "core::hash::Hash", "core::fmt::Debug")
    error = ("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::fmt::Debug", "core::fmt::Display")
    display = "    /** As Rust's {@code Display} prints it. */\n    @Override public String toString() {\n        return TEXT;\n    }\n\n"
    same = """    @Override public boolean equals(Object other) {
        return other instanceof NAME && ((NAME) other).FIELD == FIELD;
    }

    @Override public int hashCode() {
        return Long.hashCode(FIELD);
    }

"""
    return {
        "CStr": made(CORE, "CStr", """Rust's {@code core::ffi::CStr}: bytes that end with their only nul, as a function of C reads them. It lends the bytes;
 * {@link CString} owns some.""", """    private final SliceU8 bytes;

    /** Bytes that end with their only nul, which is not checked. Not a Rust function: {@link #fromBytesWithNul} checks it. */
    public CStr(SliceU8 bytes) {
        this.bytes = bytes;
    }

    /** Where the first nul is, or -1. Not a Rust function. */
    public static long nul(SliceU8 bytes) {
        for (int index = 0; index < bytes.length; index++) if (bytes.data[bytes.offset + index] == 0) return index;
        return -1;
    }

    /** The order of the bytes, as unsigned numbers. */
    @Override public int compareTo(CStr other) {
        int shared = Math.min(bytes.length, other.bytes.length);
        for (int index = 0; index < shared; index++) {
            int left = bytes.data[bytes.offset + index] & 0xff, right = other.bytes.data[other.bytes.offset + index] & 0xff;
            if (left != right) return left - right;
        }
        return 0;           // the shorter one has its nul where the other goes on
    }

    @Override public boolean equals(Object other) {
        return other instanceof CStr && compareTo((CStr) other) == 0;
    }

    @Override public int hashCode() {
        int hash = 1;
        for (int index = 0; index < bytes.length; index++) hash = 31 * hash + bytes.data[bytes.offset + index];
        return hash;
    }

    /** A reference is its own clone. Not a Rust function. */
    @Override public CStr clone() {
        return this;
    }

    /** As Rust's {@code Debug} prints it: the text in quotes, with each byte that is no UTF-8 as {@code \\\\xff}. */
    @Override public String toString() {
        StringBuilder text = new StringBuilder("\\"");
        SliceU8 left = toBytes();
        while (true) {
            Utf8Error error = Utf8Error.check(Arrays.copyOfRange(left.data, left.offset, left.offset + left.length), left.length);
            int good = error == null ? left.length : (int) error.validUpTo();
            new String(left.data, left.offset, good, java.nio.charset.StandardCharsets.UTF_8).codePoints().forEach(letter -> {
                if (letter < 128) escape(text, letter);
                else Char.escapeDebug(letter).forEach(one -> text.appendCodePoint(one));
            });
            if (error == null) return text.append('"').toString();
            int bad = (int) (long) error.errorLen().unwrapOr((long) (left.length - good));
            for (int index = 0; index < bad; index++) escape(text, left.data[left.offset + good + index] & 0xff);
            left = new SliceU8(left.data, left.offset + good + bad, left.length - good - bad);
        }
    }

    private static void escape(StringBuilder text, int letter) {
        if (letter == '\\t') text.append("\\\\t");
        else if (letter == '\\r') text.append("\\\\r");
        else if (letter == '\\n') text.append("\\\\n");
        else if (letter == '"' || letter == '\\'' || letter == '\\\\') text.append('\\\\').append((char) letter);
        else if (letter >= ' ' && letter < 127) text.append((char) letter);
        else text.append(String.format("\\\\x%02x", letter));
    }

""", order, {"#as_ptr": POINTER, "#from_ptr": POINTER, "#from_bytes_with_nul_unchecked": UNCHECKED, "#into_c_string": BOXED}, " implements Comparable<CStr>"),
        "CString": made(ALLOC, "CString", "Rust's {@code alloc::ffi::CString}: bytes that end with their only nul, for a function of C. It owns them; {@link #asCStr} lends them.", """    private final byte[] bytes;

    /** Bytes that end with their only nul, which this string then owns, not checked. Not a Rust function: {@link #tryNew} and {@link #fromVecWithNul} check them. */
    public CString(byte[] bytes) {
        this.bytes = bytes;
    }

    @Override public int compareTo(CString other) {
        return asCStr().compareTo(other.asCStr());
    }

    @Override public boolean equals(Object other) {
        return other instanceof CString && Arrays.equals(((CString) other).bytes, bytes);
    }

    @Override public int hashCode() {
        return Arrays.hashCode(bytes);
    }

    /** As Rust's {@code Debug} prints it. */
    @Override public String toString() {
        return asCStr().toString();
    }

""", order + ("core::clone::Clone", "core::default::Default"), {"#from_raw": POINTER, "#into_raw": POINTER, "#from_vec_unchecked": UNCHECKED, "#from_vec_with_nul_unchecked": UNCHECKED, "#into_boxed_c_str": BOXED},
                        " implements Comparable<CString>"),
        "FromBytesWithNulError": made(CORE, "FromBytesWithNulError", "Rust's {@code core::ffi::FromBytesWithNulError}: why bytes are no {@link CStr}: a nul before the end, or none at all.", """    private final long position;

    /** The place of a nul before the end, or -1 for no nul. */
    FromBytesWithNulError(long position) {
        this.position = position;
    }

""" + same.replace("NAME", "FromBytesWithNulError").replace("FIELD", "position")
                                      + display.replace("TEXT", 'position < 0 ? "data provided is not nul terminated" : "data provided contains an interior nul byte at byte position " + position'), error + ("core::marker::Copy",)),
        "FromBytesUntilNulError": made(CORE, "FromBytesUntilNulError", "Rust's {@code core::ffi::FromBytesUntilNulError}: bytes without a nul.", """    FromBytesUntilNulError() {}

    @Override public boolean equals(Object other) {
        return other instanceof FromBytesUntilNulError;
    }

    @Override public int hashCode() {
        return 1;
    }

""" + display.replace("TEXT", '"data provided does not contain a nul"'), error),
        "NulError": made(ALLOC, "NulError", "Rust's {@code alloc::ffi::NulError}: a nul in what was to be a {@link CString}.", """    private final long position;
    private final VecU8 bytes;

    NulError(long position, VecU8 bytes) {
        this.position = position;
        this.bytes = bytes;
    }

""" + display.replace("TEXT", '"nul byte found in provided data at position: " + position'), ("core::fmt::Debug", "core::fmt::Display")),
        "FromVecWithNulError": made(ALLOC, "FromVecWithNulError", "Rust's {@code alloc::ffi::FromVecWithNulError}: why a vector is no {@link CString}, with the vector.", """    private final FromBytesWithNulError kind;
    private final VecU8 bytes;

    FromVecWithNulError(FromBytesWithNulError kind, VecU8 bytes) {
        this.kind = kind;
        this.bytes = bytes;
    }

""" + display.replace("TEXT", 'kind.isNotNulTerminated() ? kind.toString() : "data provided contains an interior nul byte at pos " + kind.interiorNul().unwrap()'), ("core::fmt::Debug", "core::fmt::Display")),
        "IntoStringError": made(ALLOC, "IntoStringError", "Rust's {@code alloc::ffi::IntoStringError}: a {@link CString} that is not UTF-8, and where.", """    private final CString inner;
    private final Utf8Error error;

    IntoStringError(CString inner, Utf8Error error) {
        this.inner = inner;
        this.error = error;
    }

""" + display.replace("TEXT", '"C string contained non-utf8 bytes"'), ("core::fmt::Debug", "core::fmt::Display")),
    }


# ---- native forms ------------------------------------------------------------------------------------------

LATER = "<assigned before use>"
NATIVE_TYPES = (("dev.rjc.rust.CStr", (f"&{CSTR}", 'c""', "copy")), ("dev.rjc.rust.CString", (CSTRING, f"{CSTRING}::default()", "owned")),
                *((f"dev.rjc.rust.{name}", (f"std::ffi::{name}", LATER, "owned")) for name in ("FromBytesWithNulError", "FromBytesUntilNulError", "NulError", "FromVecWithNulError", "IntoStringError")))


# ---- tests ---------------------------------------------------------------------------------------------------

HELPERS = """
    private static SliceU8 bytes(int... all) {
        byte[] made = new byte[all.length];
        for (int index = 0; index < all.length; index++) made[index] = (byte) all[index];
        return SliceU8.of(made);
    }

    /** A value by its text, whichever side a Result has. */
    private static String r(Result<?, ?> result) {
        return result.isOk() ? "ok " + result.unwrap() : "err " + result.unwrapErr();
    }

    private static CString c(int... all) {
        return CString.tryNew(bytes(all)).unwrap();
    }
"""
PRELUDE = """use std::ffi::{CStr, CString};
fn r<T: std::fmt::Debug, E: std::fmt::Display>(x: Result<T, E>) -> String { match x { Ok(v) => format!("ok {v:?}"), Err(e) => format!("err {e}") } }
fn t<T: std::fmt::Display, E: std::fmt::Display>(x: Result<T, E>) -> String { match x { Ok(v) => format!("ok {v}"), Err(e) => format!("err {e}") } }
fn c(all: &[u8]) -> CString { CString::new(all).unwrap() }

"""
BYTES = ((), (0,), (97, 0), (97, 98), (97, 0, 98, 0), (0, 0), (97, 0, 98), (255, 0))
TEXTS = ((97, 98), (9, 10, 13, 34, 39, 92, 1, 127, 31), (0xC3, 0xA9, 0xCC, 0x81), (255, 97, 0xE4, 0xB8), (0xE4, 0xB8, 0xAD, 0xF0, 0x9F, 0x98, 0x80), (0xE4, 97, 0xB8), (0xC2, 0xA0, 0xC2, 0x80), ())


def cases():
    found = []

    def add(item, label, rust, java):
        found.append(Case(item, label, rust, java))

    S, O = "core::ffi::CStr::", "alloc::ffi::CString::"
    for given in BYTES:
        rust, java, label = f"&[{', '.join(map(str, given))}]" if given else "&[]", f"bytes({', '.join(map(str, given))})", " ".join(map(str, given)) or "nothing"
        add(S + "from_bytes_with_nul", label, f"r(CStr::from_bytes_with_nul({rust}))", f"return r(CStr.fromBytesWithNul({java}));")
        add(S + "from_bytes_until_nul", label, f"r(CStr::from_bytes_until_nul({rust}))", f"return r(CStr.fromBytesUntilNul({java}));")
        add(O + "new", label, f"let v: &[u8] = {rust}; r(CString::new(v)) + &r(CString::new(v.to_vec()))", f"return r(CString.tryNew({java})) + r(CString.tryNew({java}.toVec()));")
        add(O + "from_vec_with_nul", label, f"let v: &[u8] = {rust}; r(CString::from_vec_with_nul(v.to_vec()))", f"return r(CString.fromVecWithNul({java}.toVec()));")
    for given in TEXTS:
        rust, java, label = f"c(&[{', '.join(map(str, given))}])", f"c({', '.join(map(str, given))})", " ".join(map(str, given)) or "nothing"
        add("core::fmt::Debug::fmt", f"CString {label}", f"format!(\"{{:?}}\", {rust}).escape_default().to_string()", f"return Str.escapeDefault({java}.toString()).toString();")
        add(S + "to_str", label, f"let s = {rust}; t(s.to_str()).escape_default().to_string() + &s.to_string_lossy().escape_default().to_string()", f"var s = {java}; return Str.escapeDefault(r(s.asCStr().toStr())).toString() + Str.escapeDefault(s.asCStr().toStringLossy());")
        add(O + "into_string", label, f"t({rust}.into_string()).escape_default().to_string()", f"var s = {java}.intoString(); return Str.escapeDefault(s.isOk() ? \"ok \" + s.unwrap().asStr() : r(s)).toString();")
    add(S + "count_bytes", "and the bytes", 'let s = c(b"abc"); let l = s.as_c_str(); format!("{} {} {:?} {:?} {:?}", l.count_bytes(), l.is_empty(), l.to_bytes(), l.to_bytes_with_nul(), <&CStr>::default().is_empty())',
        'var l = c(97, 98, 99).asCStr(); return l.countBytes() + " " + l.isEmpty() + " " + l.toBytes() + " " + l.toBytesWithNul() + " " + CStr.default_().isEmpty();')
    for start in (0, 2, 3, 4, -1):
        add("core::ops::Index::index", f"CStr {start}", f'let s = c(b"abc"); format!("{{:?}}", &s.as_c_str()[{start}i64 as usize..])', f"return c(97, 98, 99).asCStr().index({start}).toString();")
    add("core::cmp::Ord::cmp", "CStr", 'let all = [c(b""), c(b"a"), c(b"ab"), c(b"b"), c(&[200])]; let mut s = String::new(); for x in &all { for y in &all { s += &format!("{:?}{} ", x.as_c_str().cmp(y.as_c_str()), x == y); } } s',
        'CString[] all = {c(), c(97), c(97, 98), c(98), c(200)}; var s = new StringBuilder(); for (var x : all) for (var y : all) s.append(x.asCStr().cmp(y.asCStr())).append(x.eq(y)).append(\' \'); return s.toString();')
    add(O + "into_bytes", "each", 'let s = c(b"ab"); format!("{:?} {:?} {:?} {:?} {:?}", s.as_bytes(), s.as_bytes_with_nul(), s.clone().into_bytes(), s.as_c_str().to_owned().into_bytes_with_nul(), CString::default())',
        'var s = c(97, 98); return s.asBytes() + " " + s.asBytesWithNul() + " " + s.clone().intoBytes() + " " + s.asCStr().toOwned().intoBytesWithNul() + " " + CString.default_();')
    add("core::str::FromStr::from_str", "CString", 'r("a b".parse::<CString>()) + &r("a\\0b".parse::<CString>()) + &r(CString::new(String::from("x")))', 'return r(CString.fromStr("a b")) + r(CString.fromStr("a\\0b")) + r(CString.tryNew(Str.toOwned("x")));')
    add("alloc::ffi::NulError::nul_position", "and the vector", 'let e = CString::new("ab\\0c\\0").unwrap_err(); format!("{} {:?}", e.nul_position(), e.into_vec())', 'var e = CString.tryNew("ab\\0c\\0").unwrapErr(); return e.nulPosition() + " " + e.intoVec();')
    add("alloc::ffi::FromVecWithNulError::as_bytes", "both", 'let e = CString::from_vec_with_nul(vec![1, 2]).unwrap_err(); format!("{:?} {:?}", e.as_bytes().to_vec(), e.into_bytes())', 'var e = CString.fromVecWithNul(bytes(1, 2).toVec()).unwrapErr(); return e.asBytes() + " " + e.intoBytes();')
    add("alloc::ffi::IntoStringError::utf8_error", "both", 'let e = c(&[97, 255]).into_string().unwrap_err(); format!("{} {:?}", e.utf8_error(), e.into_cstring())', 'var e = c(97, 255).intoString().unwrapErr(); return e.utf8Error() + " " + e.intoCstring();')
    add("core::ffi::FromBytesWithNulError::InteriorNul", "of each", 'let f = |v: &[u8]| { let e = CStr::from_bytes_with_nul(v).unwrap_err(); let p = match e { std::ffi::FromBytesWithNulError::InteriorNul { position } => Some(position), _ => None }; format!("{p:?} {}", e == e.clone()) }; f(&[1]) + &f(&[1, 0, 2, 0])',
        'var e = CStr.fromBytesWithNul(bytes(1)).unwrapErr(); var f = CStr.fromBytesWithNul(bytes(1, 0, 2, 0)).unwrapErr(); return d(e.interiorNul()) + " " + e.eq(e.clone()) + d(f.interiorNul()) + " " + f.eq(f.clone());')
    add("core::convert::From::from", "an io::Error of a NulError", 'let e = std::io::Error::from(CString::new("\\0").unwrap_err()); format!("{:?} {}", e.kind(), e)', 'var e = IoError.fromNulError(CString.tryNew("\\0").unwrapErr()); return e.kind().name() + " " + e;')
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs CStr and CString (tools/generators/generate_cstring.py).", rust_prelude=PRELUDE, java_helpers=HELPERS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = CORE.members + ALLOC.members
        generate_cases.check_usable(items, everything)
        texts = classes(items)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in texts.items()}}
        self.rust_types = {java: forms.rust(java) for forms in (CORE, ALLOC) for java in forms.types}
        self.count = self.rules = len(everything)
        self.classes = len(texts)
        self.rows, self.types = CORE.rows + ALLOC.rows, NATIVE_TYPES

    def rust_program(self):
        return TABLE.rust_programs()
