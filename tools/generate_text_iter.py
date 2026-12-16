"""Generate the iterators Rust returns for one char, one byte or a run of bytes, and slice::IterMut.

Source, rust-src 1.94.1:
- core/src/char/mod.rs (EscapeUnicode, EscapeDefault, EscapeDebug, ToLowercase, ToUppercase) and
  core/src/escape.rs 60-420: each holds its chars at once and walks them, so one Java shape serves
  all five. The case tables and the chars escape_debug writes as \\u{..} come from rustc
  (definitions/rust-unicode.tsv), not from the JVM, whose Unicode version differs by release.
- core/src/ascii.rs EscapeDefault (its items are u8) and core/src/slice/ascii.rs 143-283
  EscapeAscii, a FlatMap of it, with size_hint of flatten.rs 530-553.
- core/src/char/decode.rs: DecodeUtf16 and DecodeUtf16Error.
- core/src/str/lossy.rs: Utf8Chunks and Utf8Chunk.
- core/src/slice/iter.rs 190-340 and iter/macros.rs: IterMut.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_families as families
import rust_signature

JAVA = families.JAVA
TEST = families.TEST.with_name("RustTextIterTest.java")
VECTORS = families.VECTORS.with_name("rust-text-iter.tsv")
ITERATOR = "core::iter::Iterator"
BACK = "core::iter::DoubleEndedIterator"
EXACT = "core::iter::ExactSizeIterator"
ITEM = "Java has no associated type: the item type is the first type argument of Iterator"

# char function -> (class, Rust type, double-ended and TrustedLen)
CHAR_ITERATORS = {
    "to_lowercase": ("ToLowercase", "core::char::ToLowercase", True),
    "to_uppercase": ("ToUppercase", "core::char::ToUppercase", True),
    "escape_unicode": ("EscapeUnicode", "core::char::EscapeUnicode", False),
    "escape_default": ("EscapeDefault", "core::char::EscapeDefault", False),
    "escape_debug": ("EscapeDebug", "core::char::EscapeDebug", False),
}
RUST_TYPES = {
    **{java: rust for java, rust, _ in CHAR_ITERATORS.values()},
    "AsciiEscapeDefault": "core::ascii::EscapeDefault", "EscapeAscii": "core::slice::EscapeAscii",
    "DecodeUtf16": "core::char::DecodeUtf16", "DecodeUtf16Error": "core::char::DecodeUtf16Error",
    "Utf8Chunks": "core::str::Utf8Chunks", "Utf8Chunk": "core::str::Utf8Chunk",
}
ITER_MUT = "core::slice::IterMut"
PLACE = "a &mut T is a Place over the element: Java has no reference into an array"


def iter_mut_class(element):
    return f"IterMut{element.java_class}"


def method(tag, declaration, body, part="", adapted="", override=False):
    """One tagged Java method."""
    values = f'"{tag}"' if not part and not adapted else f'value = "{tag}"' \
        + (f', part = "{part}"' if part else "") + (f', adapted = "{adapted}"' if adapted else "")
    return (f"    /**\n     * {{@code {tag}}}{f' for {{@code {part}}}' if part else ''}.\n     */\n    @Rust({values})\n"
            f"    {'@Override ' if override else ''}{declaration} {{\n        {body}\n    }}\n")


def trusted(name="trustedLen"):
    trait = {"trustedLen": "TrustedLen", "trustedRandomAccess": "TrustedRandomAccess"}[name]
    return (f"    /** Whether Rust's {{@code core::iter::{trait}}} holds for this iterator. Not a Rust function. */\n"
            f"    @Override public boolean {name}() {{\n        return true;\n    }}\n")


HEAD = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;
"""
HINT = "public Tuple2<Long, Option<Long>> sizeHint()"


# ---- the chars of one char --------------------------------------------------------------------------

def numbers(values, indent="            ", row=12):
    texts = [f"{value:#x}" if value >= 0 else str(value) for value in values]
    return ",\n".join(indent + ", ".join(texts[index:index + row]) for index in range(0, len(texts), row))


CASE_BODY = """
    /**
     * The chars of the mapping, from rustc's tables: runs of chars that map to one char at the
     * same distance, and the chars that map to several. Not a Rust function.
     */
    public static int[] mapped(int self) {
        if (self < 0x80) return new int[] {self >= 'ASCII_LOW' && self <= 'ASCII_HIGH' ? self ^ 0x20 : self};
        int[] several = Several.CHARS;
        for (int low = 0, high = several.length / 4 - 1; low <= high; ) {
            int middle = (low + high) >>> 1;
            int at = several[4 * middle];
            if (at == self) {
                int second = several[4 * middle + 2], third = several[4 * middle + 3];
                return third != 0 ? new int[] {several[4 * middle + 1], second, third} : new int[] {several[4 * middle + 1], second};
            }
            if (at < self) low = middle + 1;
            else high = middle - 1;
        }
        int[] runs = Runs.CHARS;
        for (int low = 0, high = runs.length / 4 - 1; low <= high; ) {
            int middle = (low + high) >>> 1;
            if (self < runs[4 * middle]) high = middle - 1;
            else if (self > runs[4 * middle + 1]) low = middle + 1;
            else return new int[] {(self - runs[4 * middle]) % runs[4 * middle + 2] == 0 ? self + runs[4 * middle + 3] : self};
        }
        return new int[] {self};
    }

    /** Runs of chars: the first, the last, the step between them and the distance to what each maps to. */
    private static final class Runs {
        static final int[] CHARS = {
RUNS
        };
    }

    /** The chars that map to two or three: the char and those, 0 for none. */
    private static final class Several {
        static final int[] CHARS = {
SEVERAL
        };
    }
"""
ESCAPES = {
    "escape_unicode": """
    /** The escape of a char: {@code \\\\u{NNNN}} without leading zeros (core/src/escape.rs, escape_unicode). Not a Rust function. */
    public static int[] escaped(int self) {
        String text = "\\\\u{" + Integer.toHexString(self) + "}";
        int[] chars = new int[text.length()];
        for (int index = 0; index < chars.length; index++) chars[index] = text.charAt(index);
        return chars;
    }
""",
    "escape_default": """
    /** The escape of a char (core/src/char/methods.rs 585-594). Not a Rust function. */
    public static int[] escaped(int self) {
        switch (self) {
            case '\\t': return new int[] {'\\\\', 't'};
            case '\\r': return new int[] {'\\\\', 'r'};
            case '\\n': return new int[] {'\\\\', 'n'};
            case '\\\\':
            case '\\'':
            case '"': return new int[] {'\\\\', self};
            default: return self >= 0x20 && self <= 0x7e ? new int[] {self} : EscapeUnicode.escaped(self);
        }
    }
""",
    "escape_debug": """
    /**
     * The escape of a char (core/src/char/methods.rs 469-492, all its arguments true). Which chars
     * are written as {@code \\\\u{NNNN}}, those Rust does not print and those that extend a grapheme,
     * is from rustc's tables. Not a Rust function.
     */
    public static int[] escaped(int self) {
        switch (self) {
            case 0: return new int[] {'\\\\', '0'};
            case '\\t': return new int[] {'\\\\', 't'};
            case '\\r': return new int[] {'\\\\', 'r'};
            case '\\n': return new int[] {'\\\\', 'n'};
            case '\\\\':
            case '\\'':
            case '"': return new int[] {'\\\\', self};
            default:
        }
        if (self >= 0x20 && self < 0x7f) return new int[] {self};
        int[] ranges = Escaped.RANGES;
        for (int low = 0, high = ranges.length / 2 - 1; low <= high; ) {
            int middle = (low + high) >>> 1;
            if (self < ranges[2 * middle]) high = middle - 1;
            else if (self > ranges[2 * middle + 1]) low = middle + 1;
            else return EscapeUnicode.escaped(self);
        }
        return new int[] {self};
    }

    /** The chars escape_debug writes by their number, from rustc: the first and last of each range. */
    private static final class Escaped {
        static final int[] RANGES = {
TABLE
        };
    }
""",
}


def char_class(name, tables, maps):
    java, rust, double = CHAR_ITERATORS[name]
    part = rust.rsplit("::", 1)[1]
    if name in ("to_lowercase", "to_uppercase"):
        runs, several = maps[name]
        low, high = ("A", "Z") if name == "to_lowercase" else ("a", "z")
        extra = CASE_BODY.replace("ASCII_LOW", low).replace("ASCII_HIGH", high) \
            .replace("RUNS", numbers([number for run in runs for number in run])) \
            .replace("SEVERAL", numbers([number for entry in several for number in (entry + (0,))[:4]]))
        text = ("The chars one char becomes in the other case: one, or up to three. The mapping is that of the rustc\n"
                " * that generated this class and does not depend on a locale or on the chars around it.")
    else:
        extra = ESCAPES[name].replace("TABLE", numbers([bound for pair in tables["escape_debug_unicode"] for bound in pair])
                                      if name == "escape_debug" else "TABLE")
        text = "The chars of one char's escape."
    # core/src/escape.rs 258-268 and 386-398: to_char looks at alive.end only.
    shown = " A char that needs no escape\n     * is printed also after it was taken, as in Rust." if name == "escape_debug" else ""
    back = method(f"{BACK}::next_back", "public Option<Integer> nextBack()",
                  "return start == end ? Option.none() : Option.some(chars[--end]);", part, override=True) + "\n" + trusted() if double else ""
    return f"""{HEAD}
/**
 * Rust's {{@code {rust}}}, which {{@code char::{name}}} returns. {text}
 * A Rust {{@code char}} is carried as an {{@code int}} code point. {{@link #toString}} is Rust's Display:
 * the chars that are left.
 */
@Rust("{rust}")
public final class {java} implements {'DoubleEndedIterator' if double else 'Iterator'}<Integer, {java}> {{
    private final int[] chars;
    private int start;
    private int end;

    /** The iterator over the given chars. Not a Rust function. */
    public {java}(int[] chars) {{
        this.chars = chars;
        this.end = chars.length;
    }}
{extra}
{method(f"{ITERATOR}::next", "public Option<Integer> next()", "return start == end ? Option.none() : Option.some(chars[start++]);", part, override=True)}
{method(f"{EXACT}::len", "public long len()", "return end - start;", part)}
{method(f"{ITERATOR}::size_hint", HINT, "return SizeHint.exact(end - start);", part, override=True)}
{back}
    /** The chars that are left, as Rust's {{@code Display}} prints them.{shown} */
    @Override public String toString() {{
        return {'chars.length == 1 ? new String(chars, 0, 1) : ' if shown else ''}new String(chars, start, end - start);
    }}
}}
"""


# Rust's &mut self of a primitive is the Place that holds it: Java name -> Rust name.
MAKE_ASCII = {"makeAsciiUppercase": "make_ascii_uppercase", "makeAsciiLowercase": "make_ascii_lowercase"}
MAKE_NOTE = "a Java primitive has no reference; the &mut to it is the Place that holds it"


def make_methods(kind, box, items):
    """The functions of u8 and char that change the value itself, for the classes U8 and Char."""
    text = ""
    for java_name, name in MAKE_ASCII.items():
        identifier = f"{kind}::{name}"
        if not families.usable(items, identifier):
            raise ValueError(f"{identifier} has a rule but is not a stable function on every packaged target")
        text += "\n" + (f"    /**\n     * {{@code {identifier}}}: {{@code {items[identifier]['signature']}}}.\n     */\n"
                        f"    @Rust(value = \"#{name}\", adapted = \"{MAKE_NOTE}\")\n"
                        f"    public static void {java_name}(dev.rjc.runtime.Place<{box}> self) {{\n"
                        f"        self.set({java_name.replace('make', 'to', 1)}(self.get()));\n    }}\n")
    return text


def char_methods(items):
    """The functions of char that return an iterator, for the class Char."""
    text = ""
    for name, (java, _, _) in CHAR_ITERATORS.items():
        made = "mapped" if name.startswith("to_") else "escaped"
        text += "\n" + (f"    /**\n     * {{@code char::{name}}}: {{@code {items[f'char::{name}']['signature']}}}.\n     */\n    @Rust(\"#{name}\")\n"
                        f"    public static {java} {rust_signature.java_name(name)}(int self) {{\n"
                        f"        return new {java}({java}.{made}(scalar(self)));\n    }}\n")
    adapted = ("Java has no associated type: I is the iterator's class")
    for identifier, name in (("char::decode_utf16", "decodeUtf16"),):
        text += "\n" + (f"    /**\n     * {{@code {identifier}}}: {{@code {items[identifier]['signature']}}}. An unpaired surrogate is an Err.\n"
                        f"     * In native code the items are Rust's u16: an iterator of a slice needs copied(), as in Rust.\n     */\n"
                        f"    @Rust(value = {{\"#decode_utf16\", \"core::char::decode_utf16\"}}, adapted = \"{adapted}\")\n"
                        f"    public static <I extends Iterator<Character, I>> DecodeUtf16<I> {name}(IntoIterator<Character, I> iter) {{\n"
                        f"        return new DecodeUtf16<>(iter.intoIter());\n    }}\n")
    return text + make_methods("char", "Integer", items)


# ---- bytes --------------------------------------------------------------------------------------------

ASCII_ESCAPE = f"""{HEAD}
/**
 * Rust's {{@code core::ascii::EscapeDefault}}, which {{@code u8::escape_ascii}} returns: the bytes of one
 * byte's escape. Its name here tells it from {{@code core::char::EscapeDefault}}. {{@link #toString}} is
 * Rust's Display: the bytes that are left, which are ASCII.
 */
@Rust("core::ascii::EscapeDefault")
public final class AsciiEscapeDefault implements DoubleEndedIterator<Byte, AsciiEscapeDefault> {{
    private static final String HEX = "0123456789abcdef";
    private final byte[] bytes;
    private int start;
    private int end;

    /** The escape of one byte (core/src/escape.rs 61-143). Not a Rust function: U8.escapeAscii is Rust's. */
    public AsciiEscapeDefault(byte c) {{
        switch (c) {{
            case '\\t': bytes = new byte[] {{'\\\\', 't'}}; break;
            case '\\r': bytes = new byte[] {{'\\\\', 'r'}}; break;
            case '\\n': bytes = new byte[] {{'\\\\', 'n'}}; break;
            case '\\\\':
            case '\\'':
            case '"': bytes = new byte[] {{'\\\\', c}}; break;
            default:
                bytes = c >= 0x20 && c < 0x7f ? new byte[] {{c}}
                        : new byte[] {{'\\\\', 'x', (byte) HEX.charAt((c & 0xff) >> 4), (byte) HEX.charAt(c & 15)}};
        }}
        end = bytes.length;
    }}

{method(f"{ITERATOR}::next", "public Option<Byte> next()", "return start == end ? Option.none() : Option.some(bytes[start++]);", "ascii::EscapeDefault", override=True)}
{method(f"{BACK}::next_back", "public Option<Byte> nextBack()", "return start == end ? Option.none() : Option.some(bytes[--end]);", "ascii::EscapeDefault", override=True)}
{method(f"{EXACT}::len", "public long len()", "return end - start;", "ascii::EscapeDefault")}
{method(f"{ITERATOR}::size_hint", HINT, "return SizeHint.exact(end - start);", "ascii::EscapeDefault", override=True)}
    /** The bytes that are left, as Rust's {{@code Display}} prints them. */
    @Override public String toString() {{
        var text = new StringBuilder();
        for (int index = start; index < end; index++) text.append((char) bytes[index]);
        return text.toString();
    }}
}}
"""

ESCAPE_ASCII = f"""{HEAD}
/**
 * Rust's {{@code core::slice::EscapeAscii}}, which {{@code escape_ascii}} of a {{@code &[u8]}} returns: the
 * escapes of the slice's bytes one after the other, read from either end as they are asked for.
 * {{@link #toString}} is Rust's Display: the bytes that are left, which are ASCII.
 */
@Rust("core::slice::EscapeAscii")
public final class EscapeAscii implements DoubleEndedIterator<Byte, EscapeAscii> {{
    private final byte[] data;
    private int start;
    private int end;
    private AsciiEscapeDefault front;      // the escape being read from the start; null for none
    private AsciiEscapeDefault back;       // the escape being read from the end

    /** The escapes of a range of a Java array. Not a Rust function. */
    public EscapeAscii(byte[] data, int start, int end) {{
        this.data = data;
        this.start = start;
        this.end = end;
    }}

{method(f"{ITERATOR}::next", "public Option<Byte> next()", '''while (true) {
            if (front != null) {
                Option<Byte> item = front.next();
                if (item.isSome()) return item;
                front = null;
            }
            if (start == end) break;
            front = new AsciiEscapeDefault(data[start++]);
        }
        if (back == null) return Option.none();
        Option<Byte> item = back.next();
        if (item.isNone()) back = null;
        return item;''', "EscapeAscii", override=True)}
{method(f"{BACK}::next_back", "public Option<Byte> nextBack()", '''while (true) {
            if (back != null) {
                Option<Byte> item = back.nextBack();
                if (item.isSome()) return item;
                back = null;
            }
            if (start == end) break;
            back = new AsciiEscapeDefault(data[--end]);
        }
        if (front == null) return Option.none();
        Option<Byte> item = front.nextBack();
        if (item.isNone()) front = null;
        return item;''', "EscapeAscii", override=True)}
{method(f"{ITERATOR}::size_hint", HINT, '''long known = (front == null ? 0 : front.len()) + (back == null ? 0 : back.len());
        return start == end ? SizeHint.exact(known) : SizeHint.of(known, Option.none());''', "EscapeAscii", override=True)}
    /** The bytes that are left, as Rust's {{@code Display}} prints them. */
    @Override public String toString() {{
        var text = new StringBuilder();
        if (front != null) text.append(front);
        for (int index = start; index < end; index++) text.append(new AsciiEscapeDefault(data[index]));
        if (back != null) text.append(back);
        return text.toString();
    }}
}}
"""

UTF8_CHUNKS = f"""{HEAD}
/**
 * Rust's {{@code core::str::Utf8Chunks}}, which {{@code utf8_chunks}} of a {{@code &[u8]}} returns: the runs of
 * valid UTF-8 in the bytes, each with the invalid bytes after it.
 */
@Rust("core::str::Utf8Chunks")
public final class Utf8Chunks implements Iterator<Utf8Chunk, Utf8Chunks> {{
    private final byte[] data;
    private int start;
    private final int end;

    /** The chunks of a range of a Java array. Not a Rust function. */
    public Utf8Chunks(byte[] data, int start, int end) {{
        this.data = data;
        this.start = start;
        this.end = end;
    }}

{method(f"{ITERATOR}::next", "public Option<Utf8Chunk> next()", '''if (start == end) return Option.none();
        Utf8Error error = Utf8Error.check(data, start, end);
        int invalid = error == null ? end : start + (int) error.validUpTo();
        // The bytes of a sequence that cannot be completed; the rest when the input ends inside one.
        int next = error == null ? end : error.errorLen().isSome() ? invalid + (int) (long) error.errorLen().unwrap() : end;
        Utf8Chunk chunk = new Utf8Chunk(new String(data, start, invalid - start, java.nio.charset.StandardCharsets.UTF_8),
                new SliceU8(data, invalid, next - invalid));
        start = next;
        return Option.some(chunk);''', "Utf8Chunks", override=True)}}}
"""

UTF8_CHUNK = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code core::str::Utf8Chunk}}, an item of {{@link Utf8Chunks}}: a run of valid UTF-8, which may be
 * empty, and the up to three invalid bytes that end it, empty only in the last chunk.
 */
@Rust("core::str::Utf8Chunk")
public final class Utf8Chunk {{
    private final String valid;
    private final SliceU8 invalid;

    /** A chunk of its parts. Not a Rust function. */
    public Utf8Chunk(String valid, SliceU8 invalid) {{
        this.valid = valid;
        this.invalid = invalid;
    }}

{method("#valid", "public String valid()", "return valid;")}
{method("#invalid", "public SliceU8 invalid()", "return invalid;")}
    @Override public boolean equals(Object other) {{
        return other instanceof Utf8Chunk && ((Utf8Chunk) other).valid.equals(valid) && ((Utf8Chunk) other).invalid.eq(invalid);
    }}

    @Override public int hashCode() {{
        return valid.hashCode();
    }}
}}
"""


def slice_methods(element, name, mutable, items):
    """The methods of the slice classes that return these iterators."""
    text = ""

    def add(function, result, body, adapted=""):
        nonlocal text
        tag = f'"#{function}"' if not adapted else f'value = "#{function}", adapted = "{adapted}"'
        text += (f"\n    /**\n     * {{@code slice::{function}}}: {{@code {items[f'slice::{function}']['signature']}}}.\n     */\n    @Rust({tag})\n"
                 f"    public {result} {rust_signature.java_name(function)}() {{\n        {body}\n    }}\n")

    if element.rust == "u8":
        add("escape_ascii", "EscapeAscii", "return new EscapeAscii(data, offset, offset + length);")
        add("utf8_chunks", "Utf8Chunks", "return new Utf8Chunks(data, offset, offset + length);")
    if mutable:
        made = f"return new {iter_mut_class(element)}(data, offset, offset + length);"
        add("iter_mut", iter_mut_class(element), made, PLACE)
        text += (f"\n    /**\n     * {{@code core::iter::IntoIterator::into_iter}} for {{@code &mut [{element.rust}]}}: the same iterator as {{@code iter_mut()}}.\n     */\n"
                 f"    @Rust(value = \"core::iter::IntoIterator::into_iter\", part = \"&mut [{element.rust}]\",\n"
                 f"            adapted = \"Java has no associated type: the iterator is the class of core::slice::IterMut\")\n"
                 f"    @Override public {iter_mut_class(element)} intoIter() {{\n        return iterMut();\n    }}\n")
    return text


def byte_method(items):
    """u8::escape_ascii and the functions that change a u8, for the class U8."""
    return ("\n    /**\n     * {@code u8::escape_ascii}: {@code " + items["u8::escape_ascii"]["signature"] + "}, also {@code core::ascii::escape_default}.\n     */\n"
            "    @Rust({\"#escape_ascii\", \"core::ascii::escape_default\"})\n    public static AsciiEscapeDefault escapeAscii(byte self) {\n"
            "        return new AsciiEscapeDefault(self);\n    }\n" + make_methods("u8", "Byte", items))


# ---- UTF-16 ---------------------------------------------------------------------------------------------

DECODE = f"""{HEAD}import dev.rjc.runtime.Result;

/**
 * Rust's {{@code core::char::DecodeUtf16}}, which {{@code char::decode_utf16}} returns: the chars of UTF-16
 * units, with an Err for each surrogate that has no pair.
 */
@Rust(value = "core::char::DecodeUtf16", adapted = "{ITEM}")
public final class DecodeUtf16<I extends Iterator<Character, I>> implements Iterator<Result<Integer, DecodeUtf16Error>, DecodeUtf16<I>> {{
    private final I iter;
    private int buffered = -1;      // a unit read ahead; -1 for none

    /** The chars of the units of an iterator. Not a Rust function: Char.decodeUtf16 is Rust's. */
    public DecodeUtf16(I iter) {{
        this.iter = iter;
    }}

{method(f"{ITERATOR}::next", "public Option<Result<Integer, DecodeUtf16Error>> next()", '''int u = buffered;
        buffered = -1;
        if (u < 0) {
            Option<Character> unit = iter.next();
            if (unit.isNone()) return Option.none();
            u = unit.unwrap();
        }
        if (u < 0xD800 || u > 0xDFFF) return Option.some(Result.ok(u));
        if (u >= 0xDC00) return Option.some(Result.err(new DecodeUtf16Error((char) u)));
        Option<Character> second = iter.next();
        if (second.isNone()) return Option.some(Result.err(new DecodeUtf16Error((char) u)));
        int u2 = second.unwrap();
        if (u2 < 0xDC00 || u2 > 0xDFFF) {
            buffered = u2;
            return Option.some(Result.err(new DecodeUtf16Error((char) u)));
        }
        return Option.some(Result.ok(((u & 0x3FF) << 10 | (u2 & 0x3FF)) + 0x10000));''', "DecodeUtf16", override=True)}
{method(f"{ITERATOR}::size_hint", HINT, '''var hint = iter.sizeHint();
        long low = hint._0();
        Option<Long> high = hint._1();
        // decode.rs 90-117: the buffered unit is one more char, unless it may still pair with the next.
        boolean last = high.isSome() && high.unwrap() == 0;
        long more = buffered < 0 ? 0 : 1;
        long sure = buffered >= 0 && (buffered < 0xD800 || buffered > 0xDFFF || last) ? 1 : 0;
        return SizeHint.of((low >>> 1) + (low & 1) + sure, high.isSome() ? SizeHint.checkedAdd(high.unwrap(), more) : high);''', "DecodeUtf16", override=True)}}}
"""

DECODE_ERROR = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code core::char::DecodeUtf16Error}}: the surrogate that has no pair. {{@link #toString}} is Rust's
 * Display text and {{@link #debug}} its Debug text.
 */
@Rust("core::char::DecodeUtf16Error")
public final class DecodeUtf16Error {{
    private final char code;

    /** The error of one unit. Not a Rust function: Rust makes it only in DecodeUtf16. */
    public DecodeUtf16Error(char code) {{
        this.code = code;
    }}

{method("#unpaired_surrogate", "public char unpairedSurrogate()", "return code;")}
{method("core::cmp::PartialEq::eq", "public boolean eq(DecodeUtf16Error other)", "return equals(other);", "core::char::DecodeUtf16Error")}
{method("core::cmp::PartialEq::ne", "public boolean ne(DecodeUtf16Error other)", "return !equals(other);", "core::char::DecodeUtf16Error")}
{method("core::clone::Clone::clone", "public DecodeUtf16Error clone()", "return this;", "core::char::DecodeUtf16Error")}
    @Override public boolean equals(Object other) {{
        return other instanceof DecodeUtf16Error && ((DecodeUtf16Error) other).code == code;
    }}

    @Override public int hashCode() {{
        return code;
    }}

    /** The text of Rust's derived {{@code Debug}}. Not a Rust function. */
    public String debug() {{
        return "DecodeUtf16Error {{ code: " + (int) code + " }}";
    }}

    /** The message, as Rust's {{@code Display}} prints it (core/src/char/decode.rs 133-137). */
    @Override public String toString() {{
        return "unpaired surrogate found: " + Integer.toHexString(code);
    }}
}}
"""


# ---- IterMut ----------------------------------------------------------------------------------------------

def iter_mut_file(element, shared, mutable):
    name, carrier, wrapper = iter_mut_class(element), element.carrier, element.wrapper
    part = f"{ITER_MUT}<{element.rust}>"
    place = "Option.some(place({}))"
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code core::slice::IterMut<'_, {element.rust}>}}: the iterator that {{@code iter_mut()}} of a mutable slice
 * returns. An item is Rust's {{@code &mut {element.rust}}}, here a {{@code Place}}: {{@code place.set(place.get() * 2)}}
 * is {{@code *x *= 2}}. Rust's borrow rules are not enforced on the JVM.
 */
@Rust(value = "{ITER_MUT}", instance = "IterMut<{element.rust}>", adapted = "{PLACE}")
public final class {name} implements DoubleEndedIterator<Place<{wrapper}>, {name}> {{
    private final {carrier}[] data;
    private int start;
    private int end;

    /** The iterator over a range of a Java array. Not a Rust function. */
    public {name}({carrier}[] data, int start, int end) {{
        this.data = data;
        this.start = start;
        this.end = end;
    }}

    /** The element at an index of the array, to read and write. */
    private Place<{wrapper}> place(int index) {{
        return Place.of(() -> data[index], value -> data[index] = value);
    }}

{method("#as_slice", f"public {shared} asSlice()", f"return new {shared}(data, start, end - start);")}
{method("#into_slice", f"public {mutable} intoSlice()", f'''{mutable} rest = new {mutable}(data, start, end - start);
        start = end;
        return rest;''', adapted="Rust moves the iterator; here it is left empty")}
{method(f"{ITERATOR}::next", f"public Option<Place<{wrapper}>> next()", f"return start == end ? Option.none() : {place.format('start++')};", part, PLACE, True)}
{method(f"{ITERATOR}::nth", f"public Option<Place<{wrapper}>> nth(long n)", f'''if (Long.compareUnsigned(n, end - start) >= 0) {{
            start = end;
            return Option.none();
        }}
        start += (int) n;
        return {place.format('start++')};''', part, PLACE, True)}
{method(f"{EXACT}::len", "public long len()", "return end - start;", part)}
{method(f"{ITERATOR}::size_hint", HINT, "return SizeHint.exact(end - start);", part, override=True)}
{method(f"{BACK}::next_back", f"public Option<Place<{wrapper}>> nextBack()", f"return start == end ? Option.none() : {place.format('--end')};", part, PLACE, True)}
{method(f"{BACK}::nth_back", f"public Option<Place<{wrapper}>> nthBack(long n)", f'''if (Long.compareUnsigned(n, end - start) >= 0) {{
            end = start;
            return Option.none();
        }}
        end -= (int) n;
        return {place.format('--end')};''', part, PLACE, True)}
{trusted()}
{trusted("trustedRandomAccess")}
    /** The remaining elements as Rust's {{@code Debug}} prints the iterator. */
    @Override public String toString() {{
        return "IterMut(" + asSlice() + ")";
    }}
}}
"""


# ---- native form --------------------------------------------------------------------------------------------

SCALAR = 'char::from_u32(a0 as u32).expect("the int is not a Unicode scalar value")'
# What an item of these iterators is as a Java value, beyond generate_iter.ITEM_TRAIT.
ITEM_IMPLS = """impl<'a> RjcItem for core::str::Utf8Chunk<'a> { type Java = Self; #[inline] fn java(self) -> Self { self } }
impl RjcItem for Result<char, core::char::DecodeUtf16Error> { type Java = Result<i32, core::char::DecodeUtf16Error>; #[inline] fn java(self) -> Self::Java { self.map(|c| c as i32) } }
"""


def native_rows():
    import generate_iter
    rows = []

    def add(java, java_name, parameters, generics, inputs, result, body, receiver=True, fallible=True, moves=False):
        name = f"__rjc_{java.lower()}_{java_name.lower()}"
        rows.append(families.Row(f"dev.rjc.rust.{java}", java_name, parameters, receiver, fallible, name,
                                 families.wrapper(name, generics, inputs, result, body, fallible), moves))

    for name, (_, rust, _) in CHAR_ITERATORS.items():
        add("Char", rust_signature.java_name(name), 1, [], ["a0: i32"], rust, f"{SCALAR}.{name}()", receiver=False)
    add("Char", "decodeUtf16", 1, ["I: IntoIterator<Item = u16>"], ["a0: I"], "core::char::DecodeUtf16<I::IntoIter>",
        "char::decode_utf16(a0)", receiver=False, moves=True)
    add("U8", "escapeAscii", 1, [], ["a0: i8"], "core::ascii::EscapeDefault", "(a0 as u8).escape_ascii()", receiver=False)
    for java, carrier, value, kind in (("U8", "i8", "*a0 as u8", "u8"), ("Char", "i32", SCALAR.replace("a0", "*a0"), "char")):
        for java_name, name in MAKE_ASCII.items():
            add(java, java_name, 1, [], [f"a0: &mut {carrier}"], "()",
                f"{{ let mut value = {value}; {kind}::{name}(&mut value); *a0 = value as {carrier}; }}", receiver=False)
    for java, kind in (("SliceU8", "&[u8]"), ("SliceMutU8", "&mut [u8]")):
        add(java, "escapeAscii", 0, [], [f"a0: {kind}"], "core::slice::EscapeAscii<'_>", "<[u8]>::escape_ascii(a0)")
        add(java, "utf8Chunks", 0, [], [f"a0: {kind}"], "core::str::Utf8Chunks<'_>", "<[u8]>::utf8_chunks(a0)")
    double = {java for java, _, ends in CHAR_ITERATORS.values() if ends} | {"AsciiEscapeDefault", "EscapeAscii"}
    exact = {java for java, _, _ in CHAR_ITERATORS.values()} | {"AsciiEscapeDefault"}
    for java in RUST_TYPES:
        if java in ("DecodeUtf16Error", "Utf8Chunk"):
            continue
        parameters, moves, generics, inputs, result, body = generate_iter.NATIVE_ITERATOR["next"]
        add(java, "next", parameters, generics, inputs, result, body)
        if java in double:
            parameters, moves, generics, inputs, result, body = generate_iter.NATIVE_DOUBLE_ENDED["nextBack"]
            add(java, "nextBack", parameters, generics, inputs, result, body)
        if java in exact:
            add(java, "len", 0, ["I: ExactSizeIterator"], ["a0: &I"], "i64", "a0.len() as i64")
    add("Utf8Chunk", "valid", 0, ["'a"], ["a0: &core::str::Utf8Chunk<'a>"], "&'a str", "a0.valid()", fallible=False)
    add("Utf8Chunk", "invalid", 0, ["'a"], ["a0: &core::str::Utf8Chunk<'a>"], "&'a [u8]", "a0.invalid()", fallible=False)
    for name, parameters in (("eq", 1), ("ne", 1), ("clone", 0)):
        rows.append(families.Row("dev.rjc.rust.DecodeUtf16Error", name, parameters, True, False, f"__rjc_{name}", ""))
    add("DecodeUtf16Error", "unpairedSurrogate", 0, [], ["a0: &core::char::DecodeUtf16Error"], "u16", "a0.unpaired_surrogate()", fallible=False)
    # slice::IterMut: one generic Rust function each, which every element's class names.
    own = {java: (f"__rjc_itermut_{java.lower()}", *rule) for java, rule in {
        "next": generate_iter.NATIVE_ITERATOR["next"], "nth": generate_iter.NATIVE_ITERATOR["nth"],
        "nextBack": generate_iter.NATIVE_DOUBLE_ENDED["nextBack"], "nthBack": generate_iter.NATIVE_DOUBLE_ENDED["nthBack"],
        "len": (0, False, ["I: ExactSizeIterator"], ["a0: &I"], "i64", "a0.len() as i64"),
        "asSlice": (0, False, ["'b", "T"], [f"a0: &'b mut {ITER_MUT}<'_, T>"], "&'b [T]", "a0.as_slice()"),
        "intoSlice": (0, True, ["'a", "T"], [f"a0: {ITER_MUT}<'a, T>"], "&'a mut [T]", "a0.into_slice()")}.items()}
    made = families.wrapper("__rjc_slice_iter_mut", ["T"], ["a0: &mut [T]"], f"{ITER_MUT}<'_, T>", "a0.iter_mut()", True)
    for index, element in enumerate(families.ELEMENTS):
        for position, java in enumerate(("iterMut", "intoIter")):
            rows.append(families.Row(f"dev.rjc.rust.SliceMut{element.java_class}", java, 0, True, True, "__rjc_slice_iter_mut",
                                     made if index + position == 0 else "", False))
        for java, (name, parameters, moves, generics, inputs, result, body) in own.items():
            rows.append(families.Row(f"dev.rjc.rust.{iter_mut_class(element)}", java, parameters, True, True, name,
                                     families.wrapper(name, generics, inputs, result, body, True) if index == 0 else "", moves))
    return rows


def native_types():
    unassigned = "<assigned before use>"
    return tuple((f"dev.rjc.rust.{java}", entry) for java, entry in {
        **{java: (rust, f"'a'.{name}()", "owned") for name, (java, rust, _) in CHAR_ITERATORS.items()},
        "AsciiEscapeDefault": ("core::ascii::EscapeDefault", "b'a'.escape_ascii()", "owned"),
        "EscapeAscii": ("core::slice::EscapeAscii<'_>", "<[u8]>::escape_ascii(&[])", "owned"),
        "Utf8Chunks": ("core::str::Utf8Chunks<'_>", "<[u8]>::utf8_chunks(&[])", "owned"),
        "Utf8Chunk": ("core::str::Utf8Chunk<'_>", unassigned, "owned"),
        "DecodeUtf16": ("core::char::DecodeUtf16<{0}>", unassigned, "owned"),
        "DecodeUtf16Error": ("core::char::DecodeUtf16Error", unassigned, "owned"),
        **{iter_mut_class(element): (f"{ITER_MUT}<'_, {element.rust}>", unassigned, "owned") for element in families.ELEMENTS},
    }.items())


# ---- tests ----------------------------------------------------------------------------------------------------

# Chars with more than one mapped char, chars that extend a grapheme, unassigned and private ones.
CHARS = families.CHAR_VALUES + [0x22, 0x27, 0x5c, 0x0a, 0x0d, 0xad, 0xdf, 0x130, 0x131, 0x149, 0x1f0, 0x300, 0x390, 0x3a3, 0x587,
                                0x1c4, 0x1c6, 0x1e9e, 0x1f80, 0x1fb7, 0x200b, 0x200d, 0xd55c, 0xe0001, 0xe000, 0xfb03, 0x10400, 0x1f1e6, 0xe0100, 0x378]
BYTES = ["-", "61:62:63", "c3:a9", "e2:82:ac", "f0:9f:98:80", "80", "c0:80", "c2", "e2:82", "e0:80:80", "ed:a0:80", "f4:90:80:80", "f5",
         "f0:9f:98", "f0:9f:41", "61:ff:62:fe", "e2:28:a1", "0:9:a:d:22:27:5c:7e:7f:80:ff", "20:41:0"]
UNITS = ["-", "61", "e9;20ac", "d83d;de00", "d83d", "de00", "d83d;61", "61;d800;dc00;dbff;dfff", "dc00;d800", "61;62;63;64;65",
         "d800;d800;dc00", "41;d83d;de00;42;d83d", "d800;d800;d800"]
# f: next, b: next_back, 1: nth(1), 2: nth_back(1); each writes 9 through the &mut it gets.
SCRIPTS = ["f", "b", "fb", "ffffff", "bbbbbb", "1", "2", "12", "1f", "2b", "f1b", "fbfbfb"]
MUT_STATES = [[], [5], [1, 2, 3], [3, 1, 2, 2], [7, 6, 5, 4, 3, 2, 1]]
ROUNDS = 4000       # byte strings from one generator in both programs


def rust_program():
    program = """#![allow(unused_mut, unused_variables)]
use std::fmt::Display;

fn hex(value: &impl Display) -> String {
    value.to_string().chars().map(|c| format!("{:x}", c as u32)).collect::<Vec<_>>().join(".")
}

fn hint(value: (usize, Option<usize>)) -> String { format!("{:?}", value) }

/// Every item of an iterator over one char or byte, with what is left after each.
fn walk<I: ExactSizeIterator + Display>(mut it: I, code: fn(I::Item) -> u32) -> String {
    let mut out = format!("{} {} {}", hex(&it), it.len(), hint(it.size_hint()));
    while let Some(c) = it.next() { out += &format!("|{:x} {} {}", code(c), hex(&it), it.len()); }
    out + &format!("|{}", it.next().is_none())
}

/// From both ends in turn, the end first.
fn ends<I: DoubleEndedIterator + Display>(mut it: I, code: fn(I::Item) -> u32) -> String {
    let mut out = format!("{} {}", hex(&it), hint(it.size_hint()));
    let mut back = true;
    while let Some(c) = if back { it.next_back() } else { it.next() } {
        out += &format!("|{:x} {} {}", code(c), hex(&it), hint(it.size_hint()));
        back = !back;
    }
    out + &format!("|{} {}", it.next().is_none(), it.next_back().is_none())
}

fn bytes(text: &str) -> Vec<u8> {
    if text == "-" { Vec::new() } else { text.split(':').map(|b| u8::from_str_radix(b, 16).unwrap()).collect() }
}

fn chunks(data: &[u8]) -> String {
    let mut it = data.utf8_chunks();
    let mut out = hint(it.size_hint());
    while let Some(chunk) = it.next() {
        out += &format!("|{} {:?} {}", hex(&chunk.valid()), chunk.invalid(), chunk == chunk.clone());
    }
    out
}

macro_rules! iter_mut {
    ($kind:ident, $nine:expr, $($value:expr),*) => {
        let start: Vec<$kind> = vec![$($value),*];
        for script in SCRIPTS {
            let mut data = start.clone();
            let mut out = String::new();
            {
                let mut it = data.iter_mut();
                for op in script.chars() {
                    let item = match op { 'f' => it.next(), 'b' => it.next_back(), '1' => it.nth(1), _ => it.nth_back(1) };
                    match item {
                        Some(place) => { out += &format!("{:?}", [*place]); *place = $nine; }
                        None => out += "none",
                    }
                    out += &format!(" {:?} {:?} {} {}|", it, it.as_slice(), it.len(), hint(it.size_hint()));
                }
                let rest = it.into_slice();
                if let Some(first) = rest.first_mut() { *first = $nine; }
                out += &format!("{:?}", rest);
            }
            println!("iter_mut {}\\t{};{}\\t{}|{:?}", stringify!($kind), start.len(), script, out, data);
        }
    };
}

SCRIPT_LIST
fn main() {
"""
    program = program.replace("SCRIPT_LIST", f"const SCRIPTS: [&str; {len(SCRIPTS)}] = [{', '.join(f'{chr(34)}{script}{chr(34)}' for script in SCRIPTS)}];\n")
    for name, (_, _, double) in CHAR_ITERATORS.items():
        program += f"    for c in [{', '.join(f'{chr(39)}{chr(92)}u{{{value:x}}}{chr(39)}' for value in CHARS)}] {{\n"
        program += f'        println!("{name}\\t{{:x}}\\t{{}}", c as u32, walk(c.{name}(), |c| c as u32));\n'
        if double:
            program += f'        println!("{name} ends\\t{{:x}}\\t{{}}", c as u32, ends(c.{name}(), |c| c as u32));\n'
        program += "    }\n"
        # Every char there is, as one number: the generated tables hold no mistake.
        program += (f"    {{ let mut sum = 0u64; for c in '\\0'..=char::MAX {{ for item in c.{name}() {{ "
                    f"sum = sum.wrapping_mul(31).wrapping_add(item as u64); }} sum = sum.wrapping_mul(31).wrapping_add(1); }}\n"
                    f'      println!("{name} all\\t-\\t{{}}", sum as i64); }}\n')
    for name in MAKE_ASCII.values():
        program += (f"    {{ let mut sum = 0u64; for c in '\\0'..=char::MAX {{ let mut made = c; made.{name}(); "
                    f"sum = sum.wrapping_mul(31).wrapping_add(made as u64); }}\n"
                    f'      println!("{name} all\\t-\\t{{}}", sum as i64); }}\n')
    program += """    for byte in 0..=255u8 {
        println!("escape_byte\\t{:x}\\t{}", byte, walk(byte.escape_ascii(), |b| b as u32));
        println!("escape_byte ends\\t{:x}\\t{}", byte, ends(byte.escape_ascii(), |b| b as u32));
        let (mut upper, mut lower) = (byte, byte);
        upper.make_ascii_uppercase();
        lower.make_ascii_lowercase();
        println!("make_ascii_byte\\t{:x}\\t{:x} {:x}", byte, upper, lower);
    }
"""
    program += f"    for text in [{', '.join(f'{chr(34)}{text}{chr(34)}' for text in BYTES)}] {{\n"
    program += """        let data = bytes(text);
        println!("escape_ascii ends\\t{}\\t{}", text, ends(data.escape_ascii(), |b| b as u32));
        let mut it = data.escape_ascii();
        let mut out = String::new();
        while let Some(b) = it.next() { out += &format!("{:x} {} {}|", b, it, hint(it.size_hint())); }
        println!("escape_ascii\\t{}\\t{}", text, out);
        println!("utf8_chunks\\t{}\\t{}", text, chunks(&data));
    }
"""
    program += f"    for text in [{', '.join(f'{chr(34)}{text}{chr(34)}' for text in UNITS)}] {{\n"
    program += """        let units: Vec<u16> = if text == "-" { Vec::new() } else { text.split(';').map(|u| u16::from_str_radix(u, 16).unwrap()).collect() };
        let mut it = char::decode_utf16(units.iter().copied());
        let mut out = hint(it.size_hint());
        while let Some(item) = it.next() {
            out += &match item {
                Ok(c) => format!("|ok {:x} ", c as u32),
                Err(e) => format!("|err {} {:?} {:x} {} ", e, e, e.unpaired_surrogate(), e == e.clone()),
            };
            out += &hint(it.size_hint());
        }
        println!("decode_utf16\\t{}\\t{}", text, out);
    }
    // Byte strings made of the bytes at the edges of UTF-8's rules, compared as one number per 100.
    let alphabet: [u8; 24] = ALPHABET;
    let (mut state, mut sum) = (1u32, 0u64);
    let mut next = move || { state = state.wrapping_mul(1664525).wrapping_add(1013904223); (state >> 16) as usize };
    for round in 1..=ROUNDSu32 {
        let length = next() % 9;
        let data: Vec<u8> = (0..length).map(|_| alphabet[next() % 24]).collect();
        for b in chunks(&data).bytes() { sum = sum.wrapping_mul(31).wrapping_add(b as u64); }
        if round % 100 == 0 { println!("utf8_chunks random\\t{}\\t{}", round, sum as i64); }
    }
""".replace("ALPHABET", str(ALPHABET)).replace("ROUNDSu32", f"{ROUNDS}u32")
    for element in families.ELEMENTS:
        for state in MUT_STATES:
            values = ", ".join(families.element_literal(element, value) for value in [9] + state)
            program += f"    {{ iter_mut!({element.rust}, {values}{'' if state else ','}); }}\n"
    return program + "}\n"


ALPHABET = [0x00, 0x41, 0x7f, 0x80, 0x8f, 0x90, 0x9f, 0xa0, 0xbf, 0xc1, 0xc2, 0xdf, 0xe0, 0xe1, 0xec, 0xed, 0xee, 0xef, 0xf0, 0xf1, 0xf3, 0xf4, 0xf5, 0xff]


def families_value(element, value):
    """A small number as the test value of an element type: a float's values are its bits."""
    if not families.is_float(element):
        return value
    import struct
    return struct.unpack("<I" if element.width == 32 else "<Q", struct.pack("<f" if element.width == 32 else "<d", float(value)))[0]


def test_class():
    chars = "".join(f"""            case "{name}" -> walk(Char.{rust_signature.java_name(name)}(code(argument)), Char.{rust_signature.java_name(name)}(code(argument))::len);
""".replace(f", Char.{rust_signature.java_name(name)}(code(argument))::len", "") + (f"""            case "{name} ends" -> ends(Char.{rust_signature.java_name(name)}(code(argument)));
""" if double else "") + f"""            case "{name} all" -> all(Char::{rust_signature.java_name(name)});
""" for name, (_, _, double) in CHAR_ITERATORS.items())
    dispatch = "".join(f'            case "iter_mut {element.rust}" -> iterMut{element.java_class}(argument);\n' for element in families.ELEMENTS)
    lengths = "".join(f"        if (it instanceof {java}) return (({java}) it).len();\n"
                      for java in [java for java, _, _ in CHAR_ITERATORS.values()] + ["AsciiEscapeDefault"])
    muts = ""
    for element in families.ELEMENTS:
        literal = lambda value: families.java_literal(element, families_value(element, value))
        states = ", ".join("{" + ", ".join(literal(value) for value in state) + "}" for state in MUT_STATES)
        name, carrier = iter_mut_class(element), element.carrier
        muts += f"""
    private static String iterMut{element.java_class}(String argument) {{
        {carrier}[][] states = {{{states}}};
        int length = Integer.parseInt(argument.substring(0, argument.indexOf(';')));
        {carrier}[] data = null;
        for ({carrier}[] state : states) if (state.length == length) data = state.clone();
        StringBuilder out = new StringBuilder();
        {name} it = SliceMut{element.java_class}.of(data).iterMut();
        for (char op : argument.substring(argument.indexOf(';') + 1).toCharArray()) {{
            Option<Place<{element.wrapper}>> item = op == 'f' ? it.next() : op == 'b' ? it.nextBack() : op == '1' ? it.nth(1) : it.nthBack(1);
            if (item.isSome()) {{
                out.append(Slice{element.java_class}.of(item.unwrap().get()));
                item.unwrap().set({literal(9)});
            }} else {{
                out.append("none");
            }}
            out.append(' ').append(it).append(' ').append(it.asSlice()).append(' ').append(it.len()).append(' ').append(SizeHint.debug(it.sizeHint())).append('|');
        }}
        SliceMut{element.java_class} rest = it.intoSlice();
        assertEquals(0, it.len(), "into_slice moves the iterator");
        if (rest.len() != 0) rest.data[rest.offset] = {literal(9)};
        return out.append(rest).append('|').append(Slice{element.java_class}.of(data)).toString();
    }}
"""
    cases = len(CHARS) * sum(1 + double for _, _, double in CHAR_ITERATORS.values()) + len(CHAR_ITERATORS) + len(MAKE_ASCII) + 768 + 3 * len(BYTES) + len(UNITS) \
        + ROUNDS // 100 + len(families.ELEMENTS) * len(MUT_STATES) * len(SCRIPTS)
    return f"""{families.HEADER}package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Compares the iterators over a char, a byte, bytes and UTF-16 units, and slice::IterMut, with
 * Rust: every step from either end with what is left, and every char there is for the five
 * functions of char. The expected values in rust-text-iter.tsv were printed by a program compiled
 * with rustc.
 */
class RustTextIterTest {{
    @Test void everyIteratorAgreesWithRust() throws Exception {{
        int cases = 0;
        try (var reader = new BufferedReader(new InputStreamReader(
                RustTextIterTest.class.getResourceAsStream("rust-text-iter.tsv"), StandardCharsets.UTF_8))) {{
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {{
                String[] fields = line.split("\\t", -1);
                assertEquals(fields[2], run(fields[0], fields[1]), line);
                cases++;
            }}
        }}
        assertEquals({cases}, cases);
    }}

    @Test void anIntThatIsNoCharIsRefused() {{
        assertThrows(Panic.class, () -> Char.toLowercase(0xD800));
        assertThrows(Panic.class, () -> Char.escapeDebug(0x110000));
        assertThrows(Panic.class, () -> Char.escapeUnicode(-1));
    }}

    private static String run(String name, String argument) {{
        return switch (name) {{
{chars}            case "escape_byte" -> walk(U8.escapeAscii((byte) code(argument)));
            case "escape_byte ends" -> ends(U8.escapeAscii((byte) code(argument)));
            case "escape_ascii" -> escapes(bytes(argument));
            case "escape_ascii ends" -> ends(bytes(argument).escapeAscii());
            case "make_ascii_byte" -> madeAscii((byte) code(argument));
            case "make_ascii_uppercase all" -> allMade(Char::makeAsciiUppercase);
            case "make_ascii_lowercase all" -> allMade(Char::makeAsciiLowercase);
            case "utf8_chunks" -> chunks(bytes(argument));
            case "utf8_chunks random" -> random(Integer.parseInt(argument));
            case "decode_utf16" -> decoded(argument);
{dispatch}            default -> throw new AssertionError("no test for " + name);
        }};
    }}

    private static int code(String hex) {{
        return Integer.parseInt(hex, 16);
    }}

    private static String hex(Object shown) {{
        return shown.toString().codePoints().mapToObj(Integer::toHexString).collect(Collectors.joining("."));
    }}

    private static long len(Object it) {{
{lengths}        throw new AssertionError("no len for " + it.getClass());
    }}

    private static String item(Object value) {{
        return Integer.toHexString(value instanceof Byte ? (Byte) value & 0xff : (Integer) value);
    }}

    private static <T, I extends Iterator<T, I>> String walk(I it) {{
        var out = new StringBuilder(hex(it) + " " + len(it) + " " + SizeHint.debug(it.sizeHint()));
        for (Option<T> c = it.next(); c.isSome(); c = it.next()) out.append('|').append(item(c.unwrap())).append(' ').append(hex(it)).append(' ').append(len(it));
        return out.append('|').append(it.next().isNone()).toString();
    }}

    private static <T, I extends DoubleEndedIterator<T, I>> String ends(I it) {{
        var out = new StringBuilder(hex(it) + " " + SizeHint.debug(it.sizeHint()));
        boolean back = true;
        for (Option<T> c = it.nextBack(); c.isSome(); c = back ? it.nextBack() : it.next()) {{
            out.append('|').append(item(c.unwrap())).append(' ').append(hex(it)).append(' ').append(SizeHint.debug(it.sizeHint()));
            back = !back;
        }}
        return out.append('|').append(it.next().isNone()).append(' ').append(it.nextBack().isNone()).toString();
    }}

    /** The items of every char, as the Rust program sums them. */
    private static <I extends Iterator<Integer, I>> String all(IntFunction<I> function) {{
        long sum = 0;
        for (int c = 0; c <= 0x10FFFF; c++) {{
            if (c == 0xD800) c = 0xE000;
            I it = function.apply(c);
            for (Option<Integer> item = it.next(); item.isSome(); item = it.next()) sum = sum * 31 + item.unwrap();
            sum = sum * 31 + 1;
        }}
        return String.valueOf(sum);
    }}

    private static String madeAscii(byte value) {{
        Place<Byte> upper = Place.holding(value), lower = Place.holding(value);
        U8.makeAsciiUppercase(upper);
        U8.makeAsciiLowercase(lower);
        return item(upper.get()) + " " + item(lower.get());
    }}

    /** Every char after a function changed it, as the Rust program sums them. */
    private static String allMade(java.util.function.Consumer<Place<Integer>> function) {{
        long sum = 0;
        for (int c = 0; c <= 0x10FFFF; c++) {{
            if (c == 0xD800) c = 0xE000;
            Place<Integer> made = Place.holding(c);
            function.accept(made);
            sum = sum * 31 + made.get();
        }}
        return String.valueOf(sum);
    }}

    /** The bytes inside a larger array, so that a wrong offset shows. */
    private static SliceU8 bytes(String text) {{
        String[] parts = text.equals("-") ? new String[0] : text.split(":");
        byte[] values = new byte[parts.length + 3];
        values[0] = values[1] = values[parts.length + 2] = 0x61;
        for (int index = 0; index < parts.length; index++) values[index + 2] = (byte) code(parts[index]);
        return new SliceU8(values, 2, parts.length);
    }}

    private static String escapes(SliceU8 data) {{
        var out = new StringBuilder();
        EscapeAscii it = data.escapeAscii();
        for (Option<Byte> b = it.next(); b.isSome(); b = it.next()) out.append(item(b.unwrap())).append(' ').append(it).append(' ').append(SizeHint.debug(it.sizeHint())).append('|');
        return out.toString();
    }}

    private static String chunks(SliceU8 data) {{
        Utf8Chunks it = data.utf8Chunks();
        var out = new StringBuilder(SizeHint.debug(it.sizeHint()));
        for (Option<Utf8Chunk> item = it.next(); item.isSome(); item = it.next()) {{
            Utf8Chunk chunk = item.unwrap();
            out.append('|').append(hex(chunk.valid())).append(' ').append(chunk.invalid()).append(' ')
                    .append(chunk.equals(new Utf8Chunk(chunk.valid(), chunk.invalid())));
        }}
        return out.toString();
    }}

    private static final int[] ALPHABET = {{{', '.join(map(str, ALPHABET))}}};
    private static int state;

    private static int next() {{
        state = state * 1664525 + 1013904223;
        return state >>> 16;
    }}

    private static String random(int rounds) {{
        state = 1;
        long sum = 0;
        for (int round = 1; round <= rounds; round++) {{
            byte[] data = new byte[next() % 9];
            for (int index = 0; index < data.length; index++) data[index] = (byte) ALPHABET[next() % 24];
            for (char b : chunks(SliceU8.of(data)).toCharArray()) sum = sum * 31 + b;
        }}
        return String.valueOf(sum);
    }}

    private static String decoded(String argument) {{
        String[] parts = argument.equals("-") ? new String[0] : argument.split(";");
        char[] units = new char[parts.length];
        for (int index = 0; index < parts.length; index++) units[index] = (char) code(parts[index]);
        var it = Char.decodeUtf16(SliceU16.of(units).iter().copied());
        var out = new StringBuilder(SizeHint.debug(it.sizeHint()));
        for (Option<Result<Integer, DecodeUtf16Error>> item = it.next(); item.isSome(); item = it.next()) {{
            Result<Integer, DecodeUtf16Error> value = item.unwrap();
            if (value.isOk()) {{
                out.append("|ok ").append(Integer.toHexString(value.unwrap())).append(' ');
            }} else {{
                DecodeUtf16Error e = value.unwrapErr();
                out.append("|err ").append(e).append(' ').append(e.debug()).append(' ').append(Integer.toHexString(e.unpairedSurrogate())).append(' ')
                        .append(e.eq(e.clone())).append(' ');
            }}
            out.append(SizeHint.debug(it.sizeHint()));
        }}
        return out.toString();
    }}
{muts}}}
"""


class Generated:
    """Everything these rules produce, for tools/generate_families.py."""

    def __init__(self, items, slices, tables, maps):
        """`tables` and `maps` are rustc's Unicode tables, as generate_families.load_unicode read them."""
        for identifier in [*(f"char::{name}" for name in CHAR_ITERATORS), "char::decode_utf16", "core::char::decode_utf16", "u8::escape_ascii",
                           "core::ascii::escape_default", "slice::escape_ascii", "slice::utf8_chunks", "slice::iter_mut", f"{ITER_MUT}::as_slice",
                           f"{ITER_MUT}::into_slice", "core::str::Utf8Chunk::valid", "core::str::Utf8Chunk::invalid",
                           "core::char::DecodeUtf16Error::unpaired_surrogate", *RUST_TYPES.values(), ITER_MUT]:
            if not families.usable(items, identifier):
                raise ValueError(f"{identifier} has a rule but is not stable on every packaged target")
        self.files = {JAVA / f"{java}.java": char_class(name, tables, maps) for name, (java, _, _) in CHAR_ITERATORS.items()}
        self.files.update({JAVA / "AsciiEscapeDefault.java": ASCII_ESCAPE, JAVA / "EscapeAscii.java": ESCAPE_ASCII,
                           JAVA / "Utf8Chunks.java": UTF8_CHUNKS, JAVA / "Utf8Chunk.java": UTF8_CHUNK,
                           JAVA / "DecodeUtf16.java": DECODE, JAVA / "DecodeUtf16Error.java": DECODE_ERROR, TEST: test_class()})
        self.rust_types = dict(RUST_TYPES)
        for element in families.ELEMENTS:
            self.files[JAVA / f"{iter_mut_class(element)}.java"] = iter_mut_file(element, slices.shared_class(element), slices.mut_class(element))
            self.rust_types[iter_mut_class(element)] = ITER_MUT
        self.rows, self.types = native_rows(), native_types()
        self.classes = len(self.rust_types)
        self.count = sum(text.count("    @Rust(") for path, text in self.files.items() if path != TEST)
        self.rules = self.count - sum(text.count("    @Rust(") for path, text in self.files.items() if path.name.startswith("IterMut")) \
            + self.files[JAVA / "IterMutI32.java"].count("    @Rust(")

    def rust_program(self):
        return rust_program()
