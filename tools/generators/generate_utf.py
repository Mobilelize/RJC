"""Rust's UTF-8 and UTF-16 conversion errors: core::str::Utf8Error, alloc::string::FromUtf8Error and
alloc::string::FromUtf16Error, for String::from_utf8 and String::from_utf16 (tools/generators/generate_vec.py).

Source, rust-src 1.94.1:
- core/src/str/validations.rs 126-250, run_utf8_validation: the error's valid_up_to is the start
  of the first bad sequence; error_len is Some(1..=3), the bytes of a sequence that cannot be
  completed, or None when the input ends inside a sequence that could be.
- core/src/str/error.rs 44-124: Utf8Error derives Copy, Eq, PartialEq, Clone, Debug; its Display.
- alloc/src/string.rs 388-413 (the error types), 560-565 (from_utf8), 716-727 (from_utf16),
  755-759 (from_utf16_lossy), 2329-2340 (their Display).
"""
import generate_families as families

UTF8_ERROR = "core::str::Utf8Error"
FROM_UTF8_ERROR = "alloc::string::FromUtf8Error"
FROM_UTF16_ERROR = "alloc::string::FromUtf16Error"
CLASSES = {"Utf8Error": UTF8_ERROR, "FromUtf8Error": FROM_UTF8_ERROR, "FromUtf16Error": FROM_UTF16_ERROR}


def method(identifier, part, declaration, body):
    return (f"    /**\n     * {{@code {identifier}}}.\n     */\n"
            f'    @Rust(value = "{identifier}"{f", part = {chr(34)}{part}{chr(34)}" if part else ""})\n'
            f"    {declaration} {{\n        {body}\n    }}\n")


def utf8_error_class(items):
    impls = families.impl_ids(items, UTF8_ERROR, ["core::cmp::PartialEq", "core::clone::Clone", "core::fmt::Debug", "core::fmt::Display"],
                              required=["core::cmp::PartialEq", "core::clone::Clone", "core::fmt::Debug", "core::fmt::Display"])
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {UTF8_ERROR}}}: where a byte sequence stops being UTF-8. {{@link #toString}} is
 * Rust's Display text and {{@link #debug}} its Debug text.
 */
{families.rust_tag([UTF8_ERROR] + impls)}
public final class Utf8Error {{
    private final long validUpTo;
    /** The length of the bad sequence, 1 to 3; 0 when the input ends inside a sequence (None). */
    private final int errorLen;

    private Utf8Error(long validUpTo, int errorLen) {{
        this.validUpTo = validUpTo;
        this.errorLen = errorLen;
    }}

    /** The width of the char that a lead byte starts, as core's utf8_char_width: 0 for no lead byte. */
    private static int width(int first) {{
        return first < 0x80 ? 1 : first < 0xC2 ? 0 : first < 0xE0 ? 2 : first < 0xF0 ? 3 : first < 0xF5 ? 4 : 0;
    }}

    /** Whether a byte continues a sequence: Rust's {{@code b as i8 < -64}}. */
    private static boolean continuation(int b) {{
        return (b & 0xC0) == 0x80;
    }}

    /**
     * The first error of the first {{@code length}} bytes, or null when they are UTF-8: Rust's
     * run_utf8_validation (core/src/str/validations.rs 126-250) without its word-at-a-time ASCII
     * skip, which finds the same error. Not a Rust function.
     */
    public static Utf8Error check(byte[] v, int length) {{
        return check(v, 0, length);
    }}

    /**
     * The first error of the bytes from {{@code from}} to {{@code length}}, its valid_up_to counted
     * from {{@code from}}, or null when they are UTF-8. Not a Rust function.
     */
    public static Utf8Error check(byte[] v, int from, int length) {{
        int index = from;
        while (index < length) {{
            int start = index - from, first = v[index] & 0xFF;
            if (first < 0x80) {{
                index++;
                continue;
            }}
            int w = width(first);
            if (w == 0) return new Utf8Error(start, 1);
            if (++index >= length) return new Utf8Error(start, 0);
            int second = v[index] & 0xFF;
            boolean ok = switch (w) {{
                case 2 -> continuation(second);
                case 3 -> first == 0xE0 ? second >= 0xA0 && second <= 0xBF
                        : first == 0xED ? second >= 0x80 && second <= 0x9F : continuation(second);
                default -> first == 0xF0 ? second >= 0x90 && second <= 0xBF
                        : first == 0xF4 ? second >= 0x80 && second <= 0x8F : continuation(second);
            }};
            if (!ok) return new Utf8Error(start, 1);
            for (int at = 2; at < w; at++) {{
                if (++index >= length) return new Utf8Error(start, 0);
                if (!continuation(v[index] & 0xFF)) return new Utf8Error(start, at);
            }}
            index++;
        }}
        return null;
    }}

{method("#valid_up_to", "", "public long validUpTo()", "return validUpTo;")}
{method("#error_len", "", "public Option<Long> errorLen()", "return errorLen == 0 ? Option.none() : Option.some((long) errorLen);")}
    @Override public boolean equals(Object other) {{
        return other instanceof Utf8Error && ((Utf8Error) other).validUpTo == validUpTo && ((Utf8Error) other).errorLen == errorLen;
    }}

    @Override public int hashCode() {{
        return Long.hashCode(validUpTo) * 31 + errorLen;
    }}

{method("core::cmp::PartialEq::eq", UTF8_ERROR, "public boolean eq(Utf8Error other)", "return equals(other);")}
{method("core::cmp::PartialEq::ne", UTF8_ERROR, "public boolean ne(Utf8Error other)", "return !equals(other);")}
{method("core::clone::Clone::clone", UTF8_ERROR, "public Utf8Error clone()", "return this;")}
    /** The text of Rust's derived {{@code Debug}}. Not a Rust function. */
    public String debug() {{
        return "Utf8Error {{ valid_up_to: " + validUpTo + ", error_len: " + (errorLen == 0 ? "None" : "Some(" + errorLen + ")") + " }}";
    }}

    /** The message, as Rust's {{@code Display}} prints it (core/src/str/error.rs 112-124). */
    @Override public String toString() {{
        return errorLen == 0 ? "incomplete utf-8 byte sequence from index " + validUpTo
                : "invalid utf-8 sequence of " + errorLen + " bytes from index " + validUpTo;
    }}
}}
"""


def from_utf8_error_class(items):
    impls = families.impl_ids(items, FROM_UTF8_ERROR, ["core::fmt::Debug", "core::fmt::Display"],
                              required=["core::fmt::Debug", "core::fmt::Display"])
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {FROM_UTF8_ERROR}}}: the bytes {{@link RustString#fromUtf8}} could not take, and
 * where they stop being UTF-8. {{@link #toString}} is Rust's Display text and {{@link #debug}} its
 * Debug text.
 */
{families.rust_tag([FROM_UTF8_ERROR] + impls)}
public final class FromUtf8Error {{
    private final VecU8 bytes;
    private final Utf8Error error;

    /** The error of the given bytes, which it owns. Not a Rust function. */
    public FromUtf8Error(VecU8 bytes, Utf8Error error) {{
        this.bytes = bytes;
        this.error = error;
    }}

{method("#as_bytes", "", "public SliceU8 asBytes()", "return bytes.asSlice();")}
{method("#into_bytes", "", "public VecU8 intoBytes()", "return bytes;")}
{method("#utf8_error", "", "public Utf8Error utf8Error()", "return error;")}
    /** The text of Rust's derived {{@code Debug}}. Not a Rust function. */
    public String debug() {{
        return "FromUtf8Error {{ bytes: " + bytes.asSlice() + ", error: " + error.debug() + " }}";
    }}

    /** The message, as Rust's {{@code Display}} prints it: the Utf8Error's. */
    @Override public String toString() {{
        return error.toString();
    }}
}}
"""


def from_utf16_error_class(items):
    impls = families.impl_ids(items, FROM_UTF16_ERROR, ["core::fmt::Debug", "core::fmt::Display"],
                              required=["core::fmt::Debug", "core::fmt::Display"])
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {FROM_UTF16_ERROR}}}: {{@link RustString#fromUtf16}} met a surrogate without its
 * pair. It carries nothing else. {{@link #toString}} is Rust's Display text and {{@link #debug}} its
 * Debug text.
 */
{families.rust_tag([FROM_UTF16_ERROR] + impls)}
public final class FromUtf16Error {{
    /** The one value. Not a Rust function: Rust makes it only in from_utf16. */
    public static final FromUtf16Error ERROR = new FromUtf16Error();

    private FromUtf16Error() {{
    }}

    /** The text of Rust's derived {{@code Debug}}. Not a Rust function. */
    public String debug() {{
        return "FromUtf16Error(())";
    }}

    /** The message, as Rust's {{@code Display}} prints it (alloc/src/string.rs 2336-2340). */
    @Override public String toString() {{
        return "invalid utf-16: lone surrogate found";
    }}
}}
"""


def files(items, java):
    return {java / "Utf8Error.java": utf8_error_class(items), java / "FromUtf8Error.java": from_utf8_error_class(items),
            java / "FromUtf16Error.java": from_utf16_error_class(items)}


# ---- String functions ----------------------------------------------------------------------------

STRING_RULES = {
    # Rust moves the Vec into the String, which keeps its capacity (string.rs 560-565). Here the
    # bytes are copied into a buffer of that capacity, and the Vec is left empty.
    "from_utf8": """SliceU8 slice = vec.asSlice();
        int count = (int) slice.len();
        byte[] bytes = new byte[count];
        for (int index = 0; index < count; index++) bytes[index] = slice.get(index).unwrap();
        Utf8Error error = Utf8Error.check(bytes, count);
        if (error != null) return Result.err(new FromUtf8Error(vec, error));
        RustString string = new RustString(checked(vec.capacity()));
        System.arraycopy(bytes, 0, string.data, 0, count);
        string.length = count;
        vec.clear();
        vec.shrinkTo(0);
        return Result.ok(string);""",
    # with_capacity of the unit count, then a push per char (string.rs 716-727).
    "from_utf16": """int count = (int) v.len();
        RustString string = new RustString(checked(count));
        for (int index = 0; index < count; ) {
            int u = v.get(index++).unwrap();
            if (u >= 0xD800 && u <= 0xDFFF) {
                if (u >= 0xDC00 || index == count) return Result.err(FromUtf16Error.ERROR);
                int u2 = v.get(index).unwrap();
                if (u2 < 0xDC00 || u2 > 0xDFFF) return Result.err(FromUtf16Error.ERROR);
                index++;
                u = ((u & 0x3FF) << 10 | (u2 & 0x3FF)) + 0x10000;
            }
            string.push(u);
        }
        return Result.ok(string);""",
    # Utf8Chunks: each chunk's valid text, then U+FFFD for its invalid bytes, error_len of them or
    # the rest when the input ends inside a sequence (string.rs 619-645, core/src/str/lossy.rs).
    "from_utf8_lossy": """int count = (int) v.len();
        byte[] bytes = new byte[count];
        for (int index = 0; index < count; index++) bytes[index] = v.get(index).unwrap();
        StringBuilder text = new StringBuilder();
        for (int at = 0; at < count; ) {
            Utf8Error error = Utf8Error.check(bytes, at, count);
            if (error == null) {
                text.append(new String(bytes, at, count - at, StandardCharsets.UTF_8));
                break;
            }
            int valid = (int) error.validUpTo();
            text.append(new String(bytes, at, valid, StandardCharsets.UTF_8)).append('\uFFFD');
            at += valid + (error.errorLen().isSome() ? (int) (long) error.errorLen().unwrap() : count - at - valid);
        }
        return text.toString();""",
    # collect: String::new, reserve of DecodeUtf16's lower bound, the units rounded up by half
    # (core/src/char/decode.rs 76-105), then a push per char, U+FFFD for each unpaired surrogate.
    "from_utf16_lossy": """int count = (int) v.len();
        RustString string = new RustString(0);
        string.reserve((count + 1) / 2);
        for (int index = 0; index < count; ) {
            int u = v.get(index++).unwrap();
            if (u >= 0xD800 && u <= 0xDFFF) {
                int u2 = u < 0xDC00 && index < count ? v.get(index).unwrap() : 0;
                if (u2 >= 0xDC00 && u2 <= 0xDFFF) {
                    index++;
                    u = ((u & 0x3FF) << 10 | (u2 & 0x3FF)) + 0x10000;
                } else {
                    u = 0xFFFD;
                }
            }
            string.push(u);
        }
        return string;""",
}
# The String inside each Result is the owned Rust String, RustString (generate_vec.OWNED_STRING).
OWNED = "an owned Rust String is a RustString; java.lang.String stands for a borrowed str"
ADAPTED = {"from_utf8": OWNED + "; Rust moves the Vec into the String, here its bytes are copied into a buffer of its capacity and the Vec is left empty",
           "from_utf16": OWNED,
           "from_utf8_lossy": "Rust returns a Cow, borrowed when the bytes are UTF-8 and owned otherwise; either is the text, a Java String here"}
NOT_NATIVE = {}
# from_utf8 allocates nothing: the String takes the Vec's buffer, or the error takes the Vec.
NATIVE_RESULTS = {"core::result::Result<String, FromUtf8Error>": "Result<String, std::string::FromUtf8Error>",
                  "core::result::Result<String, FromUtf16Error>": "Result<String, std::string::FromUtf16Error>"}
# Java class -> (Rust type, a local's first value, access). Only a Vec makes a FromUtf8Error and only
# from_utf16 a FromUtf16Error, so a local of either starts unassigned (NativeIr.RustValue.ASSIGNED).
NATIVE_TYPES = (("dev.rjc.rust.Utf8Error", ("core::str::Utf8Error", "core::str::from_utf8(&[0xFF_u8]).unwrap_err()", "copy")),
                ("dev.rjc.rust.FromUtf8Error", ("std::string::FromUtf8Error", "<assigned before use>", "owned")),
                ("dev.rjc.rust.FromUtf16Error", ("std::string::FromUtf16Error", "<assigned before use>", "owned")))
# (Java class, Java name, Rust function, receiver, result, body, moves the receiver).
NATIVE_METHODS = [
    ("Utf8Error", "validUpTo", "valid_up_to", "core::str::Utf8Error", "i64", "a0.valid_up_to() as i64", False),
    ("Utf8Error", "errorLen", "error_len", "core::str::Utf8Error", "Option<i64>", "a0.error_len().map(|n| n as i64)", False),
    ("FromUtf8Error", "asBytes", "as_bytes", "&mut std::string::FromUtf8Error", "&[u8]", "a0.as_bytes()", False),
    ("FromUtf8Error", "utf8Error", "utf8_error", "&mut std::string::FromUtf8Error", "core::str::Utf8Error", "a0.utf8_error()", False),
    ("FromUtf8Error", "intoBytes", "into_bytes", "std::string::FromUtf8Error", "Vec<u8>", "a0.into_bytes()", True),
]


def native_rows():
    """The native rows of the error types' functions. None of them panics or allocates."""
    rows = []
    for java, java_name, rust, receiver, result, body, moves in NATIVE_METHODS:
        name = f"__rjc_{java.lower()}_{rust}"
        rows.append(families.Row(f"dev.rjc.rust.{java}", java_name, 0, True, False, name,
                                 families.wrapper(name, [], [f"a0: {receiver}"], result, body, False), moves))
    # Utf8Error is Copy, so native code gives both values and not references.
    for name, parameters, inputs, result, body in (("eq", 1, ["a0", "a1"], "bool", "a0 == a1"), ("ne", 1, ["a0", "a1"], "bool", "a0 != a1"),
                                                   ("clone", 0, ["a0"], "core::str::Utf8Error", "a0")):
        rust = f"__rjc_utf8error_{name}"
        rows.append(families.Row("dev.rjc.rust.Utf8Error", name, parameters, True, False, rust, families.wrapper(
            rust, [], [f"{value}: core::str::Utf8Error" for value in inputs], result, body, False)))
    return rows
# Native: the same steps, each growth reserved first by the rule String::push grows by.
NATIVE_BODIES = {
    "from_utf16_lossy": ("let mut string = String::new();\n"
                         "    __rjc_reserve_string(&mut string, a0.len().div_ceil(2), false)?;\n"
                         "    for c in char::decode_utf16(a0.iter().cloned()) {\n"
                         "        let c = c.unwrap_or(char::REPLACEMENT_CHARACTER);\n"
                         "        __rjc_reserve_string(&mut string, c.len_utf8(), false)?;\n"
                         "        string.push(c);\n"
                         "    }\n    Ok(string)"),
    # string.rs 719-731. Only std makes a FromUtf16Error, from units that are not UTF-16: one lone
    # surrogate, for which std allocates one byte, after the larger buffer here was given back.
    "from_utf16": ("let mut string = String::new();\n"
                   "    __rjc_reserve_string(&mut string, a0.len(), true)?;\n"
                   "    for c in char::decode_utf16(a0.iter().cloned()) {\n"
                   "        let Ok(c) = c else {\n"
                   "            drop(string);\n"
                   "            return Ok(String::from_utf16(&[0xD800]));\n"
                   "        };\n"
                   "        __rjc_reserve_string(&mut string, c.len_utf8(), false)?;\n"
                   "        string.push(c);\n"
                   "    }\n    Ok(Ok(string))"),
}
# Rust's Cow: borrowed text is the bytes themselves; owned text is written to a String of the calling
# method, which the compiler declares for this call (RustRegionSource.textStores).
NATIVE_LOSSY = """#[inline]
fn __rjc_rust_string_from_utf8_lossy<'a>(a0: &'a [u8], text_store: &'a mut String) -> Result<&'a str, JavaFault> {
    if let Ok(text) = core::str::from_utf8(a0) { return Ok(text); }
    text_store.clear();
    __rjc_reserve_string(text_store, a0.len(), true)?;
    for chunk in a0.utf8_chunks() {
        __rjc_reserve_string(text_store, chunk.valid().len() + 3, false)?;
        text_store.push_str(chunk.valid());
        if !chunk.invalid().is_empty() { text_store.push(char::REPLACEMENT_CHARACTER); }
    }
    Ok(text_store)
}
"""

# Test inputs: bytes as hex, ':' between; UTF-16 units as hex, ';' between; "-" for none (an empty field is no argument).
BYTES = ["-", "61:62:63", "c3:a9", "e2:82:ac", "f0:9f:98:80", "80", "c0:80", "c2", "e2:82", "e0:80:80", "e0:a0:80",
         "ed:a0:80", "ed:9f:bf", "f4:90:80:80", "f4:8f:bf:bf", "f5", "f0:9f:98", "f0:9f:41", "61:ff:62:fe", "e2:28:a1",
         "61:62:63:64:65:66:67:68:69:6a:6b:6c:6d:6e:6f:70:71:c3", "c3:a9:e2:82:ac:f0:9f:98:80:61"]
UNITS = ["-", "61", "e9;20ac", "d83d;de00", "d83d", "de00", "d83d;61", "61;d800;dc00;dbff;dfff", "dc00;d800",
         "61;62;63;64;65", "d800;d800;dc00", "41;d83d;de00;42;d83d"]
FROM_UTF8_RESULT = "core::result::Result<String, FromUtf8Error>"
FROM_UTF16_RESULT = "core::result::Result<String, FromUtf16Error>"

RUST_HELPERS = """
fn make_bytes(text: &str) -> Vec<u8> {
    let bytes: Vec<u8> = if text == "-" { Vec::new() } else { text.split(':').map(|b| u8::from_str_radix(b, 16).unwrap()).collect() };
    let mut vec = Vec::with_capacity(bytes.len() + 3);
    vec.extend_from_slice(&bytes);
    vec
}

fn make_units(text: &str) -> Vec<u16> {
    if text == "-" { Vec::new() } else { text.split(';').map(|u| u16::from_str_radix(u, 16).unwrap()).collect() }
}
"""


def rust_result(kind):
    if kind == "Cow<'_, str>":
        return "r.to_string()"
    if kind == FROM_UTF8_RESULT:
        return ('match r { Ok(s) => format!("ok {}", string_state(&s)), Err(e) => { let u = e.utf8_error(); '
                'let text = format!("err {}|{:?}|{}|{:?}|{:?}|", e, e, u.valid_up_to(), u.error_len(), e.as_bytes()); '
                'format!("{}{}", text, e.into_bytes().capacity()) } }')
    if kind == FROM_UTF16_RESULT:
        return 'match r { Ok(s) => format!("ok {}", string_state(&s)), Err(e) => format!("err {}|{:?}", e, e) }'
    return None


JAVA_HELPERS = """
    private static VecU8 makeBytes(String text) {
        String[] parts = text.equals("-") ? new String[0] : text.split(":");
        VecU8 vec = VecU8.withCapacity(parts.length + 3);
        for (String part : parts) vec.push((byte) Integer.parseInt(part, 16));
        return vec;
    }

    private static SliceU16 units(String text) {
        String[] parts = text.equals("-") ? new String[0] : text.split(";");
        char[] values = new char[parts.length];
        for (int index = 0; index < parts.length; index++) values[index] = (char) Integer.parseInt(parts[index], 16);
        return new SliceU16(values, 0, values.length);
    }

    private static String fromUtf8(Result<RustString, FromUtf8Error> r) {
        if (r.isOk()) return "ok " + state(r.unwrap());
        FromUtf8Error e = r.unwrapErr();
        Utf8Error u = e.utf8Error();
        Option<Long> length = u.errorLen();
        return "err " + e + "|" + e.debug() + "|" + u.validUpTo() + "|" + (length.isSome() ? "Some(" + length.unwrap() + ")" : "None")
                + "|" + e.asBytes() + "|" + e.intoBytes().capacity();
    }

    private static String fromUtf16(Result<RustString, FromUtf16Error> r) {
        return r.isOk() ? "ok " + state(r.unwrap()) : "err " + r.unwrapErr() + "|" + r.unwrapErr().debug();
    }
"""
