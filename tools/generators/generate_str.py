"""Generate the functions of Rust's primitive str, for the class Str, and the iterators they return.

A Java String stands for a `&str`, in native code as on the JVM, so each function is a static function
that takes the String first, as the functions of char are. Positions are Rust's: bytes of UTF-8.

Source, rust-src 1.94.1: core/src/str/mod.rs, core/src/str/iter.rs, core/src/str/pattern.rs and
alloc/src/str.rs 225-560. What the JVM bodies share is in dev.rjc.runtime.support.RustText.

A function that takes a Pattern has one Java form per kind of pattern, because the table of Rust
functions knows a Java member by its name and its number of parameters: `find` takes a String,
`findChar` a char (an int code point) and `findBy` a function of a char.

The test cases are a table (tools/generators/generate_cases.py), each case run over every text of TEXTS. Called by
tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families
import generate_text_iter as text_iter
import rust_signature

JAVA = families.JAVA
TEST = families.TEST.with_name("RustStrTest.java")
VECTORS = families.VECTORS.with_name("rust-str.tsv")
ITERATOR, BACK, EXACT = text_iter.ITERATOR, text_iter.BACK, text_iter.EXACT

OWNED = "an owned Rust String is a RustString"
RANGE = "Rust takes any SliceIndex<str>; here the pair of Bounds, which is one"
COPIED = "on the JVM a copy: a Java String has no UTF-8 bytes to view"
KINDS = {"": "the Pattern is a &str", "Char": "the Pattern is a char, an int code point", "By": "the Pattern is a function of a char"}
JAVA_PATTERN = {"": "String", "Char": "int", "By": "Predicate<Integer>"}

MISSING = {
    "#parse": "F is chosen by its type, which Java cannot pass; each type that Rust parses has fromStr, as I32.fromStr",
    "#as_ptr": "a raw pointer into the bytes", "#as_mut_ptr": "a raw pointer into the bytes",
    "#get_mut": "a &mut str: a Java String does not change", "#split_at_mut": "a &mut str: a Java String does not change",
    "#split_at_mut_checked": "a &mut str: a Java String does not change", "#from_utf8_mut": "a &mut str: a Java String does not change",
    "#make_ascii_lowercase": "a &mut str: a Java String does not change; toAsciiLowercase returns the changed text",
    "#make_ascii_uppercase": "a &mut str: a Java String does not change; toAsciiUppercase returns the changed text",
    "#into_boxed_bytes": "Box<str> has no Java form", "#into_string": "Box<str> has no Java form",
}

# Functions without a Pattern: (Rust items, part, adapted, Java declaration, body).
_PLAIN = [
    (["str::len"], "", "", "long len(String self)", "return RustText.length(self);"),
    (["str::is_empty"], "", "", "boolean isEmpty(String self)", "return checked(self).isEmpty();"),
    (["str::from_utf8", "core::str::from_utf8"], "", "", "Result<String, Utf8Error> fromUtf8(SliceU8 v)",
     "byte[] bytes = new byte[(int) v.len()];\n        for (int index = 0; index < bytes.length; index++) bytes[index] = v.index(index);\n"
     "        Utf8Error error = Utf8Error.check(bytes, bytes.length);\n"
     "        return error == null ? Result.ok(new String(bytes, StandardCharsets.UTF_8)) : Result.err(error);"),
    (["str::is_char_boundary"], "", "", "boolean isCharBoundary(String self, long index)", "return RustText.index(checked(self), index) >= 0;"),
    (["str::floor_char_boundary"], "", "", "long floorCharBoundary(String self, long index)", "return RustText.boundary(checked(self), index, false);"),
    (["str::ceil_char_boundary"], "", "", "long ceilCharBoundary(String self, long index)", "return RustText.boundary(checked(self), index, true);"),
    (["str::as_bytes"], "", COPIED, "SliceU8 asBytes(String self)",
     "byte[] bytes = NativeText.utf8(self, \"a str\").data;\n        return new SliceU8(bytes, 0, bytes.length);"),
    (["str::get"], "", RANGE, "Option<String> get(String self, Tuple2<Bound<Long>, Bound<Long>> i)",
     "return Option.fromNullable(RustText.range(checked(self), i._0(), i._1()));"),
    (["core::ops::Index::index"], "str", RANGE, "String index(String self, Tuple2<Bound<Long>, Bound<Long>> index)",
     "String part = RustText.range(checked(self), index._0(), index._1());\n"
     "        if (part == null) throw new Panic(\"the range is out of bounds or not at a char boundary\");\n        return part;"),
    (["str::split_at"], "", "", "Tuple2<String, String> splitAt(String self, long mid)",
     "Option<Tuple2<String, String>> parts = splitAtChecked(self, mid);\n"
     "        if (parts.isNone()) throw new Panic(\"failed to slice string\");\n        return parts.unwrap();"),
    (["str::split_at_checked"], "", "", "Option<Tuple2<String, String>> splitAtChecked(String self, long mid)",
     "int at = RustText.index(checked(self), mid);\n"
     "        return at < 0 ? Option.none() : Option.some(new Tuple2<>(self.substring(0, at), self.substring(at)));"),
    (["str::chars"], "", "", "StrChars chars(String self)", "return new StrChars(checked(self));"),
    (["str::char_indices"], "", "", "StrCharIndices charIndices(String self)", "return new StrCharIndices(checked(self));"),
    (["str::bytes"], "", "", "StrBytes bytes(String self)", "return new StrBytes(checked(self).getBytes(StandardCharsets.UTF_8));"),
    (["str::encode_utf16"], "", "", "StrEncodeUtf16 encodeUtf16(String self)", "return new StrEncodeUtf16(checked(self));"),
    (["str::lines"], "", "", "StrLines lines(String self)", "return new StrLines(new RustText.Split(new RustText.Searcher(self, '\\n'), false, true));"),
    (["str::split_whitespace"], "", "", "StrSplitWhitespace splitWhitespace(String self)",
     "return new StrSplitWhitespace(new RustText.Split(RustText.Searcher.whitespace(self), true, false));"),
    (["str::split_ascii_whitespace"], "", "", "StrSplitAsciiWhitespace splitAsciiWhitespace(String self)", "return new StrSplitAsciiWhitespace(checked(self));"),
    (["str::escape_debug"], "", "", "StrEscapeDebug escapeDebug(String self)", "return new StrEscapeDebug(checked(self));"),
    (["str::escape_default"], "", "", "StrEscapeDefault escapeDefault(String self)", "return new StrEscapeDefault(checked(self));"),
    (["str::escape_unicode"], "", "", "StrEscapeUnicode escapeUnicode(String self)", "return new StrEscapeUnicode(checked(self));"),
    (["str::trim"], "", "", "String trim(String self)", "return RustText.Searcher.whitespace(self).trim();"),
    (["str::trim_start"], "", "", "String trimStart(String self)", "return RustText.Searcher.whitespace(self).trimStart();"),
    (["str::trim_end"], "", "", "String trimEnd(String self)", "return RustText.Searcher.whitespace(self).trimEnd();"),
    (["str::trim_ascii"], "", "", "String trimAscii(String self)", "return new RustText.Searcher(self, Str::asciiSpace).trim();"),
    (["str::trim_ascii_start"], "", "", "String trimAsciiStart(String self)", "return new RustText.Searcher(self, Str::asciiSpace).trimStart();"),
    (["str::trim_ascii_end"], "", "", "String trimAsciiEnd(String self)", "return new RustText.Searcher(self, Str::asciiSpace).trimEnd();"),
    (["str::is_ascii"], "", "", "boolean isAscii(String self)",
     "checked(self);\n        for (int index = 0; index < self.length(); index++) if (self.charAt(index) >= 0x80) return false;\n        return true;"),
    (["str::eq_ignore_ascii_case"], "", "", "boolean eqIgnoreAsciiCase(String self, String other)",
     "return ascii(checked(self), 'A', 'Z').equals(ascii(checked(other), 'A', 'Z'));"),
    (["str::to_ascii_lowercase"], "", OWNED, "RustString toAsciiLowercase(String self)", "return ascii(self, 'A', 'Z', false);"),
    (["str::to_ascii_uppercase"], "", OWNED, "RustString toAsciiUppercase(String self)", "return ascii(self, 'a', 'z', false);"),
    (["str::to_lowercase"], "", OWNED, "RustString toLowercase(String self)",
     "RustString plain = ascii(self, 'A', 'Z', true);\n        if (plain != null) return plain;\n"
     "        RustString text = RustString.withCapacity(len(self));\n        int[] chars = self.codePoints().toArray();\n"
     "        for (int index = 0; index < chars.length; index++) {\n"
     "            if (chars[index] == 0x3A3) {\n"
     "                // The sigma at the end of a word has its own form (alloc/src/str.rs, map_uppercase_sigma).\n"
     "                text.push(casedAfter(chars, index, -1) && !casedAfter(chars, index, 1) ? 0x3C2 : 0x3C3);\n"
     "            } else {\n                for (int ch : ToLowercase.mapped(chars[index])) text.push(ch);\n            }\n        }\n        return text;"),
    (["str::to_uppercase"], "", OWNED, "RustString toUppercase(String self)",
     "RustString plain = ascii(self, 'a', 'z', true);\n        if (plain != null) return plain;\n"
     "        RustString text = RustString.withCapacity(len(self));\n        int[] chars = self.codePoints().toArray();\n"
     "        for (int held : chars) for (int ch : ToUppercase.mapped(held)) text.push(ch);\n        return text;"),
    (["str::repeat"], "", OWNED, "RustString repeat(String self, long n)",
     "long length = len(self);\n        if (length == 0) return new RustString();\n"
     "        if (n < 0 || n > Long.MAX_VALUE / length) throw new Panic(\"capacity overflow\");\n"
     "        RustString text = RustString.withCapacity(length * n);\n        for (long count = 0; count < n; count++) text.pushStr(self);\n        return text;"),
    (["alloc::borrow::ToOwned::to_owned"], "str", OWNED, "RustString toOwned(String self)",
     "return owned(NativeText.utf8(self, \"a str\").data);"),
    (["core::cmp::PartialEq::eq"], "str", "", "boolean eq(String self, String other)", "return checked(self).equals(checked(other));"),
    (["core::cmp::Ord::cmp"], "str", "", "Ordering cmp(String self, String other)",
     "int order = RustItems.partialCompare(checked(self), checked(other));\n"
     "        return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;"),
]
PAIR = "Option.some(new Tuple2<>(self.substring(0, pattern.start), self.substring(pattern.end)))"
# Functions with a Pattern: name -> (result, parameters with PAT for the pattern, body over `pattern`, the
# Searcher). A String has its own body where the Searcher has none.
PATTERNS = {
    "contains": ("boolean", "PAT pat", "return pattern.next();"),
    "starts_with": ("boolean", "PAT pat", "return pattern.prefix() >= 0;"),
    "ends_with": ("boolean", "PAT pat", "return pattern.suffix() >= 0;"),
    "find": ("Option<Long>", "PAT pat", "return pattern.next() ? Option.some(pattern.position()) : Option.none();"),
    "rfind": ("Option<Long>", "PAT pat", "return pattern.nextBack() ? Option.some(pattern.position()) : Option.none();"),
    "split_once": ("Option<Tuple2<String, String>>", "PAT delimiter", f"return pattern.next() ? {PAIR} : Option.none();"),
    "rsplit_once": ("Option<Tuple2<String, String>>", "PAT delimiter", f"return pattern.nextBack() ? {PAIR} : Option.none();"),
    "strip_prefix": ("Option<String>", "PAT prefix", "int at = pattern.prefix();\n        return at < 0 ? Option.none() : Option.some(self.substring(at));"),
    "strip_suffix": ("Option<String>", "PAT suffix", "int at = pattern.suffix();\n        return at < 0 ? Option.none() : Option.some(self.substring(0, at));"),
    "trim_matches": ("String", "PAT pat", "return pattern.trim();"),
    "trim_start_matches": ("String", "PAT pat", "return pattern.trimStart();"),
    "trim_end_matches": ("String", "PAT pat", "return pattern.trimEnd();"),
    "split": ("StrSplit", "PAT pat", "return new StrSplit(new RustText.Split(pattern, true, false));"),
    "rsplit": ("StrRSplit", "PAT pat", "return new StrRSplit(new RustText.Split(pattern, true, false));"),
    "split_terminator": ("StrSplitTerminator", "PAT pat", "return new StrSplitTerminator(new RustText.Split(pattern, false, false));"),
    "rsplit_terminator": ("StrRSplitTerminator", "PAT pat", "return new StrRSplitTerminator(new RustText.Split(pattern, false, false));"),
    "split_inclusive": ("StrSplitInclusive", "PAT pat", "return new StrSplitInclusive(new RustText.Split(pattern, false, true));"),
    "splitn": ("StrSplitN", "long n, PAT pat", "return new StrSplitN(new RustText.Split(pattern, true, false), n);"),
    "rsplitn": ("StrRSplitN", "long n, PAT pat", "return new StrRSplitN(new RustText.Split(pattern, true, false), n);"),
    "matches": ("StrMatches", "PAT pat", "return new StrMatches(pattern);"),
    "rmatches": ("StrRMatches", "PAT pat", "return new StrRMatches(pattern);"),
    "match_indices": ("StrMatchIndices", "PAT pat", "return new StrMatchIndices(pattern);"),
    "rmatch_indices": ("StrRMatchIndices", "PAT pat", "return new StrRMatchIndices(pattern);"),
    "replace": ("RustString", "PAT from, String to", "return joined(pattern, checked(to), -1, CAPACITY);"),
    "replacen": ("RustString", "PAT pat, String to, long count", "return joined(pattern, checked(to), count, 32);"),
}
TEXT_BODIES = {"trim_start_matches": "return RustText.trimStart(self, pat);", "trim_end_matches": "return RustText.trimEnd(self, pat);"}
# Rust's capacity of a replace: the text's length where the new part is not the shorter one.
CAPACITY = {"": "len(from) <= len(to) ? len(self) : 0", "Char": "Char.lenUtf8(from) <= len(to) ? len(self) : 0", "By": "0"}


def pattern_kinds(name):
    """A &str is searched from one end at a time, so trim_matches does not take one."""
    return ["Char", "By"] if name == "trim_matches" else list(KINDS)


def members():
    found = [Member(tuple(ids), f"public static {declaration}", body, adapted, part) for ids, part, adapted, declaration, body in _PLAIN]
    for name, (result, parameters, body) in PATTERNS.items():
        argument = parameters.split("PAT ")[1].split(",")[0]
        for kind in pattern_kinds(name):
            text = TEXT_BODIES.get(name) if kind == "" else None
            if text is None:
                text = f"RustText.Searcher pattern = new RustText.Searcher(self, {argument});\n        " + body.replace("CAPACITY", CAPACITY[kind])
            adapted = "; ".join(note for note in (KINDS[kind], OWNED if result == "RustString" else "") if note)
            found.append(Member((f"str::{name}",), f"public static {result} {rust_signature.java_name(name)}{kind}"
                                f"(String self, {parameters.replace('PAT', JAVA_PATTERN[kind])})", text, adapted))
    return found


TABLES = {}         # rustc's tables of chars (families.UNICODE_TABLES), which Generated is given


def ranges(name):
    return text_iter.numbers([bound for pair in TABLES.get(name, ()) for bound in pair])


HELPERS = """    private static String checked(String text) {
        return RustText.checked(text);
    }

    /** u8::is_ascii_whitespace, which has no vertical tab. */
    private static boolean asciiSpace(int ch) {
        return ch == ' ' || ch == '\\t' || ch == '\\n' || ch == '\\f' || ch == '\\r';
    }

    /** The text with the ASCII letters of one case in the other. */
    private static String ascii(String text, char first, char last) {
        char[] units = text.toCharArray();
        for (int index = 0; index < units.length; index++) if (units[index] >= first && units[index] <= last) units[index] ^= 0x20;
        return new String(units);
    }

    private static RustString owned(byte[] bytes) {
        RustString text = new RustString();
        text.hold(bytes, bytes.length);
        return text;
    }

    /** The same in UTF-8, where no byte of another char is a letter; {@code only}: null for a text with other chars than ASCII. */
    private static RustString ascii(String text, char first, char last, boolean only) {
        byte[] bytes = NativeText.utf8(text, "a str").data;
        if (only && bytes.length != text.length()) return null;
        for (int index = 0; index < bytes.length; index++) {
            byte held = bytes[index];
            bytes[index] = (byte) (held >= first && held <= last ? held ^ 0x20 : held);
        }
        return owned(bytes);
    }

    /** Whether the next char of a direction that is not case-ignorable has a case. */
    private static boolean casedAfter(int[] chars, int at, int step) {
        for (int index = at + step; index >= 0 && index < chars.length; index += step) {
            if (!within(CaseIgnorable.RANGES, chars[index])) return within(Cased.RANGES, chars[index]);
        }
        return false;
    }

    private static boolean within(int[] ranges, int value) {
        for (int low = 0, high = ranges.length / 2 - 1; low <= high; ) {
            int middle = (low + high) >>> 1;
            if (value < ranges[2 * middle]) high = middle - 1;
            else if (value > ranges[2 * middle + 1]) low = middle + 1;
            else return true;
        }
        return false;
    }

    /** The text with the first {@code count} matches replaced; -1 for all of them. */
    private static RustString joined(RustText.Searcher pattern, String to, long count, long capacity) {
        RustString text = RustString.withCapacity(capacity);
        int last = 0;
        for (long left = count; left != 0 && pattern.next(); left--) {
            text.append(pattern.text, last, pattern.start);
            text.pushStr(to);
            last = pattern.end;
        }
        text.append(pattern.text, last, pattern.text.length());
        return text;
    }

"""


def str_class():
    tables = "".join(f"""
    /** {text} as rustc's to_lowercase shows them. In a class of its own, so it loads on first use. */
    private static final class {name} {{
        static final int[] RANGES = {{
{ranges(table)}
        }};
    }}
""" for name, table, text in (("Cased", "cased", "The chars that have a case and are not case-ignorable,"),
                              ("CaseIgnorable", "case_ignorable", "The case-ignorable chars,")))
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.RustItems;
import dev.rjc.runtime.bridge.NativeText;
import dev.rjc.runtime.support.RustText;
import dev.rjc.upstream.Rust;
import java.nio.charset.StandardCharsets;
import java.util.function.Predicate;

/**
 * The functions of Rust's {{@code str}}. A Java String stands for a {{@code &str}}, in native code too, so each
 * Rust method is a static method that takes the receiver first. An owned Rust String is a {{@link RustString}}.
 *
 * <p>A position is Rust's: it counts the bytes of the text's UTF-8, not the UTF-16 units that
 * {{@link String#length()}} and {{@link String#indexOf(int)}} count. A char is an {{@code int}} code point.
 *
 * <p>A function that takes a Pattern has a form for a text ({{@code find}}), one for a char ({{@code findChar}})
 * and one for a function of a char ({{@code findBy}}).
 *
 * <p>A String with an unpaired surrogate is no Rust {{@code str}} and is refused. The case of a letter and what
 * is white space come from the tables of the rustc that generated this class, not from the JVM's.
 */
{families.rust_tag(["str"], "", MISSING)}
public final class Str {{
    private Str() {{}}
{tables}
{HELPERS}{"".join(member.java() for member in members()).rstrip(chr(10))}
}}
"""


# ---- the iterators ----------------------------------------------------------------------------------------
#
# Java class -> (Rust type, item type, about, constructor parameters, native start value, next, back, more).
UNASSIGNED = "<assigned before use>"
ONE_WAY = "for a Pattern that is a text Rust has no next_back, and native code refuses it; on the JVM it is a Panic after a next"


def split_like(rust, about, forward, back, pattern=True):
    return (f"core::str::{rust}<'_{', _' if pattern else ''}>", "String", about, "RustText.Split parts", UNASSIGNED,
            f"return Option.fromNullable(parts.{forward});", back and f"return Option.fromNullable(parts.{back});", "")


def searching(rust, item, about, forward, back):
    made = "new Tuple2<>(pattern.position(), pattern.part())" if "Tuple2" in item else "pattern.part()"
    return (f"core::str::{rust}<'_, _>", item, about, "RustText.Searcher pattern", UNASSIGNED,
            *(f"return pattern.{step}() ? Option.some({made}) : Option.none();" for step in (forward, back)), "")


def counted(rust, about, step):
    return (f"core::str::{rust}<'_, _>", "String", about, "RustText.Split parts, long count", UNASSIGNED,
            f"""if (count == 0) return Option.none();
        return Option.fromNullable(--count == 0 ? parts.rest() : parts.{step}());""", None, "")


def hint(body, part):
    return "\n" + text_iter.method(f"{ITERATOR}::size_hint", text_iter.HINT, body, part, override=True)


CHARS_HINT = "long bytes = RustText.bytes(text, front, back);\n        return SizeHint.of((bytes + 3) / 4, Option.some(bytes));"
CHARS_COUNT = "\n" + text_iter.method(f"{ITERATOR}::count", "public long count()", """int from = front;
        front = back;
        return text.codePointCount(from, back);""", "str::Chars", override=True)
AS_STR = "\n" + text_iter.method("#as_str", "public String asStr()", "return text.substring(front, back);")
NOT_EMPTY = """Option<String> part = Option.fromNullable(parts.{0}());
        while (part.isSome() && part.unwrap().isEmpty()) part = Option.fromNullable(parts.{0}());
        return part;"""
LINE = """String line = parts.{0}();
        if (line == null) return Option.none();
        if (!line.endsWith("\\n")) return Option.some(line);
        return Option.some(line.substring(0, line.length() - (line.endsWith("\\r\\n") ? 2 : 1)));"""


def escape_iterator(name, about, escaped, more=""):
    part = f"str::{name}"
    return (f"core::str::{name}<'_>", "Integer", about, "String text", f"\"\".escape_{name[6:].lower()}()",
            f"""if (held == null || taken == held.length) {{
            if (at == text.length()) return Option.none();
            int ch = text.codePointAt(at);
            held = {escaped};
            taken = 0;
            at += Character.charCount(ch);
        }}
        return Option.some(held[taken++]);""", None,
            hint("""long known = held == null ? 0 : held.length - taken;
        return at == text.length() ? SizeHint.exact(known) : SizeHint.of(known, Option.none());""", part) + f"""
    /** The chars that are left, as Rust's {{@code Display}} prints them. */
    @Override public String toString() {{
        StringBuilder shown = new StringBuilder();
        {f"Str{name}"} rest = new {f"Str{name}"}(text);
        rest.at = at;
        rest.held = held;
        rest.taken = taken;
        for (Option<Integer> ch = rest.next(); ch.isSome(); ch = rest.next()) shown.appendCodePoint(ch.unwrap());
        return shown.toString();
    }}
""" + more)


def iterators():
    return {
        "StrChars": ("core::str::Chars<'_>", "Integer", "{@code chars} returns: the chars of a text", "String text", "\"\".chars()",
                     """if (front == back) return Option.none();
        int ch = text.codePointAt(front);
        front += Character.charCount(ch);
        return Option.some(ch);""", """if (front == back) return Option.none();
        int ch = text.codePointBefore(back);
        back -= Character.charCount(ch);
        return Option.some(ch);""", hint(CHARS_HINT, "str::Chars") + CHARS_COUNT + AS_STR),
        "StrCharIndices": ("core::str::CharIndices<'_>", "Tuple2<Long, Integer>", "{@code char_indices} returns: the chars of a text, each with its byte position",
                           "String text", "\"\".char_indices()", """if (front == back) return Option.none();
        int ch = text.codePointAt(front);
        long at = offset;
        int next = front + Character.charCount(ch);
        offset += RustText.bytes(text, front, next);
        front = next;
        return Option.some(new Tuple2<>(at, ch));""", """if (front == back) return Option.none();
        if (last < 0) last = offset + RustText.bytes(text, front, back);
        int ch = text.codePointBefore(back);
        int next = back - Character.charCount(ch);
        last -= RustText.bytes(text, next, back);
        back = next;
        return Option.some(new Tuple2<>(last, ch));""", hint(CHARS_HINT, "str::CharIndices") + AS_STR
                           + "\n" + text_iter.method("#offset", "public long offset()", "return offset;")),
        "StrBytes": ("core::str::Bytes<'_>", "Byte", "{@code bytes} returns: the bytes of a text's UTF-8", "byte[] text", "\"\".bytes()",
                     "return front == back ? Option.none() : Option.some(text[front++]);", "return front == back ? Option.none() : Option.some(text[--back]);",
                     hint("return SizeHint.exact(back - front);", "str::Bytes")
                     + "\n" + text_iter.method(f"{EXACT}::len", "public long len()", "return back - front;", "str::Bytes") + "\n" + text_iter.trusted()),
        "StrEncodeUtf16": ("core::str::EncodeUtf16<'_>", "Character", "{@code encode_utf16} returns: the UTF-16 units of a text, which are those of the Java String",
                           "String text", "\"\".encode_utf16()", "return at == text.length() ? Option.none() : Option.some(text.charAt(at++));", None,
                           hint("""int extra = at < text.length() && Character.isLowSurrogate(text.charAt(at)) ? 1 : 0;
        long bytes = RustText.bytes(text, at + extra, text.length());
        return SizeHint.of((bytes + 2) / 3 + extra, Option.some(bytes + extra));""", "str::EncodeUtf16")),
        "StrLines": ("core::str::Lines<'_>", "String", "{@code lines} returns: the lines of a text without their ends, {@code \\n} or {@code \\r\\n}",
                     "RustText.Split parts", "\"\".lines()", LINE.format("next"), LINE.format("nextBack"), ""),
        "StrSplitWhitespace": ("core::str::SplitWhitespace<'_>", "String", "{@code split_whitespace} returns: the parts of a text between white space",
                               "RustText.Split parts", "\"\".split_whitespace()", NOT_EMPTY.format("next"), NOT_EMPTY.format("nextBack"), ""),
        "StrSplitAsciiWhitespace": ("core::str::SplitAsciiWhitespace<'_>", "String", "{@code split_ascii_whitespace} returns: the parts of a text between ASCII white space",
                                    "String text", "\"\".split_ascii_whitespace()", """while (!finished) {
            int at = front;
            while (at < back && !space(at)) at++;
            String part = text.substring(front, at);
            if (at == back) finished = true;
            else front = at + 1;
            if (!part.isEmpty()) return Option.some(part);
        }
        return Option.none();""", """while (!finished) {
            int at = back;
            while (at > front && !space(at - 1)) at--;
            String part = text.substring(at, back);
            if (at == front) finished = true;
            else back = at - 1;
            if (!part.isEmpty()) return Option.some(part);
        }
        return Option.none();""", hint("return SizeHint.of(0, Option.some(finished ? 0 : RustText.bytes(text, front, back) + 1));", "str::SplitAsciiWhitespace") + """
    private boolean space(int at) {
        char unit = text.charAt(at);
        return unit == ' ' || unit == '\\t' || unit == '\\n' || unit == '\\f' || unit == '\\r';
    }
"""),
        "StrEscapeDebug": escape_iterator("EscapeDebug", "{@code escape_debug} returns: the chars of a text, escaped as in Rust's Debug", "escaped(ch)", f"""
    /** A char that extends a grapheme is escaped only at the start of the text. */
    private int[] escaped(int ch) {{
        if (at > 0) {{
            int[] ranges = GraphemeExtend.RANGES;
            for (int low = 0, high = ranges.length / 2 - 1; low <= high; ) {{
                int middle = (low + high) >>> 1;
                if (ch < ranges[2 * middle]) high = middle - 1;
                else if (ch > ranges[2 * middle + 1]) low = middle + 1;
                else return new int[] {{ch}};
            }}
        }}
        return EscapeDebug.escaped(ch);
    }}

    /** Those chars, as rustc's escape_debug shows them: the first and last of each range. */
    private static final class GraphemeExtend {{
        static final int[] RANGES = {{
{ranges("grapheme_extend")}
        }};
    }}
"""),
        "StrEscapeDefault": escape_iterator("EscapeDefault", "{@code escape_default} returns: the chars of a text, escaped to ASCII", "EscapeDefault.escaped(ch)"),
        "StrEscapeUnicode": escape_iterator("EscapeUnicode", "{@code escape_unicode} returns: the escapes of a text's chars by their numbers", "EscapeUnicode.escaped(ch)"),
        "StrSplit": split_like("Split", "{@code split} returns: the parts of a text between the matches of a pattern", "next()", "nextBack()"),
        "StrRSplit": split_like("RSplit", "{@code rsplit} returns: the parts of {@link StrSplit} from the last", "nextBack()", "next()"),
        "StrSplitTerminator": split_like("SplitTerminator", "{@code split_terminator} returns: the parts of a text that the matches of a pattern end", "next()", "nextBack()"),
        "StrRSplitTerminator": split_like("RSplitTerminator", "{@code rsplit_terminator} returns: the parts of {@link StrSplitTerminator} from the last", "nextBack()", "next()"),
        "StrSplitInclusive": split_like("SplitInclusive", "{@code split_inclusive} returns: the parts of a text, each with the match that ends it", "next()", "nextBack()"),
        "StrSplitN": counted("SplitN", "{@code splitn} returns: at most n parts of a text, the last with what is left", "next"),
        "StrRSplitN": counted("RSplitN", "{@code rsplitn} returns: at most n parts of a text from the last, the final one with what is left", "nextBack"),
        "StrMatches": searching("Matches", "String", "{@code matches} returns: the matches of a pattern", "next", "nextBack"),
        "StrRMatches": searching("RMatches", "String", "{@code rmatches} returns: the matches of a pattern from the last", "nextBack", "next"),
        "StrMatchIndices": searching("MatchIndices", "Tuple2<Long, String>", "{@code match_indices} returns: the matches of a pattern, each with its byte position", "next", "nextBack"),
        "StrRMatchIndices": searching("RMatchIndices", "Tuple2<Long, String>", "{@code rmatch_indices} returns: the matches of {@link StrMatchIndices} from the last", "nextBack", "next"),
    }


# The fields beside the constructor's: what a class has read so far.
FIELDS = {
    "StrChars": "private int front;\n    private int back;", "StrBytes": "private int front;\n    private int back;",
    "StrCharIndices": "private int front;\n    private int back;\n    private long offset;\n    private long last = -1;      // the byte position of back; -1: not counted yet",
    "StrEncodeUtf16": "private int at;",
    "StrSplitAsciiWhitespace": "private int front;\n    private int back;\n    private boolean finished;",
    **{f"StrEscape{name}": "private int at;\n    private int[] held;      // the escape being read\n    private int taken;" for name in ("Debug", "Default", "Unicode")},
}


def iterator_class(java, row):
    rust, item, about, parameters, _, following, back, more = row
    path = rust.split("<")[0]
    part = path.removeprefix("core::")
    fields = "".join(f"    private {'final ' if 'count' not in parameter else ''}{parameter};\n" for parameter in parameters.split(", "))
    fields += f"    {FIELDS[java]}\n" if java in FIELDS else ""
    assigned = "".join(f"        this.{name} = {name};\n" for name in (parameter.split()[-1] for parameter in parameters.split(", ")))
    if "back;" in FIELDS.get(java, ""):
        assigned += f"        this.back = text.length{'' if java == 'StrBytes' else '()'};\n"
    one_way = ONE_WAY if back and "_>" in rust.replace("'_>", "") else ""
    text = text_iter.method(f"{ITERATOR}::next", f"public Option<{item}> next()", following, part, override=True)
    if back:
        text += "\n" + text_iter.method(f"{BACK}::next_back", f"public Option<{item}> nextBack()", back, part, one_way, override=True)
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
{"import dev.rjc.runtime.support.RustText;" + chr(10) if "RustText" in parameters + following + (back or "") + more else ""}import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {path}}}, which {about}.
 */
@Rust("{path}")
public final class {java} implements {'DoubleEndedIterator' if back else 'Iterator'}<{item}, {java}> {{
{fields}
    /** Made by the functions of {{@link Str}}. Not a Rust function. */
    public {java}({parameters}) {{
{assigned}    }}

{text}{more}}}
"""


# ---- native forms -------------------------------------------------------------------------------------------

BOUNDS = "(core::ops::Bound<i64>, core::ops::Bound<i64>)"
USIZE = "(a1.0.map(|v| v as usize), a1.1.map(|v| v as usize))"
# Java name -> (generics, parameters, result, body, whether it may panic).
NATIVE_PLAIN = {
    "len": ([], ["a0: &str"], "i64", "a0.len() as i64", False), "isEmpty": ([], ["a0: &str"], "bool", "a0.is_empty()", False),
    "fromUtf8": ([], ["a0: &[u8]"], "core::result::Result<&str, core::str::Utf8Error>", "core::str::from_utf8(a0)", False),
    "isCharBoundary": ([], ["a0: &str", "a1: i64"], "bool", "a0.is_char_boundary(a1 as usize)", False),
    "floorCharBoundary": ([], ["a0: &str", "a1: i64"], "i64", "a0.floor_char_boundary(a1 as usize) as i64", False),
    "ceilCharBoundary": ([], ["a0: &str", "a1: i64"], "i64", "a0.ceil_char_boundary(a1 as usize) as i64", False),
    "asBytes": ([], ["a0: &str"], "&[u8]", "a0.as_bytes()", False),
    "get": ([], ["a0: &str", f"a1: {BOUNDS}"], "Option<&str>", f"a0.get({USIZE})", False),
    "index": ([], ["a0: &str", f"a1: {BOUNDS}"], "&str", f"&a0[{USIZE}]", True),
    "splitAt": ([], ["a0: &str", "a1: i64"], "(&str, &str)", "a0.split_at(a1 as usize)", True),
    "splitAtChecked": ([], ["a0: &str", "a1: i64"], "Option<(&str, &str)>", "a0.split_at_checked(a1 as usize)", False),
    "isAscii": ([], ["a0: &str"], "bool", "a0.is_ascii()", False),
    "eqIgnoreAsciiCase": ([], ["a0: &str", "a1: &str"], "bool", "a0.eq_ignore_ascii_case(a1)", False),
    "eq": ([], ["a0: &str", "a1: &str"], "bool", "a0 == a1", False),
    "cmp": ([], ["a0: &str", "a1: &str"], "core::cmp::Ordering", "a0.cmp(a1)", False),
    **{rust_signature.java_name(name): ([], ["a0: &str"], "&str", f"a0.{name}()", False)
       for name in ("trim", "trim_start", "trim_end", "trim_ascii", "trim_ascii_start", "trim_ascii_end")},
    **{rust_signature.java_name(name): ([], ["a0: &str"], f"core::str::{kind}<'_>", f"a0.{name}()", False)
       for name, kind in (("chars", "Chars"), ("char_indices", "CharIndices"), ("bytes", "Bytes"), ("encode_utf16", "EncodeUtf16"), ("lines", "Lines"),
                          ("split_whitespace", "SplitWhitespace"), ("split_ascii_whitespace", "SplitAsciiWhitespace"),
                          ("escape_debug", "EscapeDebug"), ("escape_default", "EscapeDefault"), ("escape_unicode", "EscapeUnicode"))},
}
# Functions that make a String ask for its memory first, as RustString's do: no memory is a Panic, not an abort.
NATIVE_OWNED = {
    "toOwned": (["a0: &str"], "Ok(text)"),
    "toAsciiLowercase": (["a0: &str"], "text.make_ascii_lowercase();\n    Ok(text)"),
    "toAsciiUppercase": (["a0: &str"], "text.make_ascii_uppercase();\n    Ok(text)"),
}
JOINED = """/// The text with the parts an iterator finds replaced, as str::replace makes it.
#[inline]
fn __rjc_str_joined<'a>(text: &str, parts: impl Iterator<Item = (usize, &'a str)>, to: &str, capacity: usize) -> Result<String, JavaFault> {
    let mut result = String::new();
    __rjc_reserve_string(&mut result, capacity, true)?;
    let mut last = 0;
    for (start, part) in parts {
        for piece in [&text[last..start], to] {
            __rjc_reserve_string(&mut result, piece.len(), false)?;
            result.push_str(piece);
        }
        last = start + part.len();
    }
    __rjc_reserve_string(&mut result, text.len() - last, false)?;
    result.push_str(&text[last..]);
    Ok(result)
}
"""
SIMPLE = {"contains": "bool", "starts_with": "bool", "ends_with": "bool", "find": "Option<i64>", "rfind": "Option<i64>",
          "split_once": "Option<(&'a str, &'a str)>", "rsplit_once": "Option<(&'a str, &'a str)>",
          "strip_prefix": "Option<&'a str>", "strip_suffix": "Option<&'a str>",
          "trim_matches": "&'a str", "trim_start_matches": "&'a str", "trim_end_matches": "&'a str"}


def native_rows():
    import generate_iter
    rows = []

    def add(java_class, java_name, count, receiver, fallible, name, source):
        rows.append(families.Row(f"dev.rjc.rust.{java_class}", java_name, count, receiver, fallible, name, source, False))

    def rust_function(java_name):
        return "__rjc_str_" + "".join("_" + c.lower() if c.isupper() else c for c in java_name)

    for java_name, (generics, inputs, result, body, fallible) in NATIVE_PLAIN.items():
        name = rust_function(java_name)
        add("Str", java_name, len(inputs), False, fallible, name, families.wrapper(name, generics, inputs, result, body, fallible))

    def fault(java_name, generics, inputs, statements):
        name = rust_function(java_name)
        add("Str", java_name, len(inputs), False, True, name,
            f"#[inline]\nfn {name}{generics}({', '.join(inputs)}) -> Result<String, JavaFault> {{\n    {statements}\n}}\n")

    for java_name, (inputs, end) in NATIVE_OWNED.items():
        fault(java_name, "", inputs, f"let mut text = String::new();\n    __rjc_reserve_string(&mut text, a0.len(), true)?;\n    text.push_str(a0);\n    {end}")
    # Rust's own function knows the final sigma; the memory it starts with is asked for, and given back, before.
    for java_name, name in (("toLowercase", "to_lowercase"), ("toUppercase", "to_uppercase")):
        fault(java_name, "", ["a0: &str"], f"__rjc_reserve_string(&mut String::new(), a0.len(), true)?;\n    __rjc_catch(move || a0.{name}())")
    fault("repeat", "", ["a0: &str", "a1: i64"], "let mut text = String::new();\n    __rjc_reserve_string(&mut text, a0.len().checked_mul(a1 as usize).ok_or(JavaFault::Panic)?, true)?;\n"
          "    if !a0.is_empty() { for _ in 0..a1 as usize { text.push_str(a0); } }\n    Ok(text)")
    for name in PATTERNS:
        for kind in pattern_kinds(name):
            at = 2 if name in ("splitn", "rsplitn") else 1
            generics = ["'a"] + (["F: FnMut(i32) -> bool + 'a"] if kind == "By" else [])
            pattern = {"": f"a{at}: &'a str", "Char": f"a{at}: i32", "By": f"mut a{at}: F"}[kind]
            value = {"": f"a{at}", "Char": text_iter.SCALAR.replace("a0", f"a{at}"), "By": f"move |c: char| a{at}(c as i32)"}[kind]
            held = {"": "&'a str", "Char": "char", "By": "impl FnMut(char) -> bool + 'a"}[kind]
            java_name = rust_signature.java_name(name) + kind
            inputs = ["a0: &'a str"] + (["a1: i64"] if at == 2 else []) + [pattern]
            if name in ("replace", "replacen"):
                capacity = "32" if name == "replacen" else {"": "if a1.len() <= a2.len() { a0.len() } else { 0 }", "By": "0",
                                                            "Char": f"if {value}.len_utf8() <= a2.len() {{ a0.len() }} else {{ 0 }}"}[kind]
                parts = f"a0.match_indices({value})" + (".take(a3 as usize)" if name == "replacen" else "")
                fault(java_name, f"<{', '.join(generics)}>", inputs + ["a2: &str"] + (["a3: i64"] if name == "replacen" else []),
                      f"__rjc_catch(move || __rjc_str_joined(a0, {parts}, a2, {capacity}))?")
                continue
            if name in SIMPLE:
                result, body = SIMPLE[name], f"a0.{name}({value})" + (".map(|at| at as i64)" if "find" in name else "")
            else:
                result = f"core::str::{PATTERNS[name][0].removeprefix('Str')}<'a, {held}>"
                body = f"a0.{name}({'a1 as usize, ' if at == 2 else ''}{value})"
            if java_name == "find":     # search.rs: std looks for a piece without vector code
                body = "__rjc_find(a0, a1, 0).map(|at| at as i64)"
            function = rust_function(java_name)
            add("Str", java_name, len(inputs), False, True, function, families.wrapper(function, generics, inputs, result, body, True))
    # A helper stands after the functions that call it: it is added when the code so far names it.
    add("Str", "<joined>", -2, False, False, "__rjc_str_joined", JOINED)
    # One generic Rust function each, which every iterator's class names.
    written = set()
    shared = {"next": generate_iter.NATIVE_ITERATOR["next"], "nextBack": generate_iter.NATIVE_DOUBLE_ENDED["nextBack"]}
    for java, row in iterators().items():
        for java_name, (count, _, generics, inputs, result, body) in shared.items():
            if java_name == "nextBack" and not row[6]:
                continue
            name = f"__rjc_str_iter_{java_name.lower()}"
            add(java, java_name, count, True, True, name, "" if name in written else families.wrapper(name, generics, inputs, result, body, True))
            written.add(name)
    for java, java_name, generics, kind, result, body in (
            ("StrChars", "asStr", ["'a"], "core::str::Chars<'a>", "&'a str", "a0.as_str()"),
            ("StrCharIndices", "asStr", ["'a"], "core::str::CharIndices<'a>", "&'a str", "a0.as_str()"),
            ("StrCharIndices", "offset", [], "core::str::CharIndices<'_>", "i64", "a0.offset() as i64"),
            ("StrBytes", "len", [], "core::str::Bytes<'_>", "i64", "a0.len() as i64")):
        name = f"__rjc_{java.lower()}_{java_name.lower()}"
        add(java, java_name, 0, True, False, name, families.wrapper(name, generics, [f"a0: &{kind}"], result, body, False))
    return rows


def native_types():
    return tuple((f"dev.rjc.rust.{java}", (row[0], row[4], "owned")) for java, row in iterators().items())


# ---- tests ----------------------------------------------------------------------------------------------------

TEXTS = ["", "a", "aaaaa", "ab,ab,,ab", ",a,", " a b\t\nc ", "é\U0001f600éa", "one\ntwo\r\n\r\nend\r", "\n", "\r\n", "Zz09\x7f\x00<a",
         "ΑΣ ΑΣΑ Σ ΌΣ'Σ. Α'Σ'", "ßİŉﬃǅ", "́á\"'\\​",
         "　x \x0b\x0cy ", "aXbXa", "\U0001f600a\U0001f600\U0001f600", "字字,字"]
PATTERN_VALUES = {
    "": ["", "a", "aa", "ab", ",", "é", "\r\n", "\U0001f600", "字,"],
    "Char": ["a", ",", "é", "\U0001f600", "\n", "字"],
    # a function: the chars it accepts
    "By": ["a,", "\U0001f600X ", "", "ab字\n"],
}


def rust_text(text):
    return '"' + "".join(c if " " <= c <= "~" and c not in '"\\' else f"\\u{{{ord(c):x}}}" for c in text) + '"'


def java_text(text):
    named = {'"': '\\"', "\\": "\\\\", "\n": "\\n", "\r": "\\r", "\t": "\\t", "\f": "\\f"}
    units = [int.from_bytes(text.encode("utf-16-be")[at:at + 2], "big") for at in range(0, 2 * len(text.encode("utf-16-be")) // 2, 2)]
    return '"' + "".join(named.get(chr(unit)) or (chr(unit) if 0x20 <= unit <= 0x7e else f"\\u{unit:04x}") for unit in units) + '"'


RUST_PRELUDE = f"""const TEXTS: [&str; {len(TEXTS)}] = [{", ".join(map(rust_text, TEXTS))}];
trait Show {{ fn show(&self) -> String; }}
impl Show for &str {{ fn show(&self) -> String {{
    self.chars().map(|c| if (' '..='~').contains(&c) && c != '<' {{ c.to_string() }} else {{ format!("<{{:x}}>", c as u32) }}).collect::<String>() + "." }} }}
impl Show for String {{ fn show(&self) -> String {{ self.as_str().show() + &self.capacity().to_string() }} }}
impl Show for char {{ fn show(&self) -> String {{ (*self as u32).to_string() }} }}
impl Show for u8 {{ fn show(&self) -> String {{ (*self as i8).to_string() }} }}
impl Show for u16 {{ fn show(&self) -> String {{ self.to_string() }} }}
impl Show for usize {{ fn show(&self) -> String {{ self.to_string() }} }}
impl Show for bool {{ fn show(&self) -> String {{ self.to_string() }} }}
impl<T: Show> Show for Option<T> {{ fn show(&self) -> String {{ self.as_ref().map_or("None".to_string(), |v| v.show()) }} }}
impl<A: Show, B: Show> Show for (A, B) {{ fn show(&self) -> String {{ format!("({{}} {{}})", self.0.show(), self.1.show()) }} }}
fn all(f: impl Fn(&'static str) -> String) -> String {{
    TEXTS.iter().map(|x| catch_unwind(AssertUnwindSafe(|| f(x))).unwrap_or_else(|_| "panic".to_string())).collect::<Vec<_>>().join("|")
}}
/// The items and the size hint before each, from the start, or from both ends in turn.
fn walk<I: Iterator>(mut it: I) -> String where I::Item: Show {{
    let mut text = it.size_hint().show();
    while let Some(item) = it.next() {{ text += &item.show(); text += &it.size_hint().show(); }}
    text
}}
fn both<I: DoubleEndedIterator>(mut it: I) -> String where I::Item: Show {{
    let mut text = it.size_hint().show();
    loop {{
        match it.next() {{ Some(item) => text += &item.show(), None => break }}
        text += &it.size_hint().show();
        match it.next_back() {{ Some(item) => text += &item.show(), None => break }}
        text += &it.size_hint().show();
    }}
    text
}}

"""
JAVA_TEST_HELPERS = f"""
    private static final String[] TEXTS = {{{", ".join(map(java_text, TEXTS))}}};

    private static String show(Object value) {{
        if (value instanceof String text) {{
            var shown = new StringBuilder();
            text.codePoints().forEach(c -> {{
                if (c >= ' ' && c <= '~' && c != '<') shown.append((char) c);
                else shown.append('<').append(Integer.toHexString(c)).append('>');
            }});
            return shown.append('.').toString();
        }}
        if (value instanceof RustString text) return show(text.asStr()) + text.capacity();
        if (value instanceof Character unit) return String.valueOf((int) unit);
        if (value instanceof Option.Some<?> some) return show(some.value());
        if (value instanceof Option.None<?>) return "None";
        if (value instanceof Tuple2<?, ?> pair) return "(" + show(pair._0()) + " " + show(pair._1()) + ")";
        return String.valueOf(value);
    }}

    private static String all(java.util.function.Function<String, String> f) {{
        var results = new java.util.ArrayList<String>();
        for (String text : TEXTS) results.add(guard(() -> f.apply(text)));
        return String.join("|", results);
    }}

    private static <T, S extends Iterator<T, S>> String walk(S it) {{
        var text = new StringBuilder(show(it.sizeHint()));
        for (Option<T> item = it.next(); item.isSome(); item = it.next()) text.append(show(item.unwrap())).append(show(it.sizeHint()));
        return text.toString();
    }}

    private static <T, S extends DoubleEndedIterator<T, S>> String both(S it) {{
        var text = new StringBuilder(show(it.sizeHint()));
        while (true) {{
            Option<T> item = it.next();
            if (item.isNone()) break;
            text.append(show(item.unwrap())).append(show(it.sizeHint()));
            item = it.nextBack();
            if (item.isNone()) break;
            text.append(show(item.unwrap())).append(show(it.sizeHint()));
        }}
        return text.toString();
    }}

    private static Tuple2<Bound<Long>, Bound<Long>> range(Bound<Long> start, Bound<Long> end) {{
        return new Tuple2<>(start, end);
    }}
"""


def cases():
    found = []

    def add(item, label, rust, java, result="show"):
        rust_call = f"({rust}).show()" if result == "show" else f"{result}({rust})"
        java_call = f"show({java})" if result == "show" else f"{result}({java})"
        found.append(Case(item, label, f"all(|x| {rust_call})", f"return all(x -> {java_call});"))

    for name in ("len", "is_empty", "is_ascii", "trim", "trim_start", "trim_end", "trim_ascii", "trim_ascii_start", "trim_ascii_end",
                 "to_ascii_lowercase", "to_ascii_uppercase", "to_lowercase", "to_uppercase"):
        add(f"str::{name}", "texts", f"x.{name}()", f"Str.{rust_signature.java_name(name)}(x)")
    add("alloc::borrow::ToOwned::to_owned", "texts", "x.to_owned()", "Str.toOwned(x)")
    for name in ("chars", "char_indices", "bytes", "lines", "split_whitespace", "split_ascii_whitespace", "encode_utf16",
                 "escape_debug", "escape_default", "escape_unicode"):
        java = f"Str.{rust_signature.java_name(name)}(x)"
        add(f"str::{name}", "from the start", f"x.{name}()", java, "walk")
        if iterators()["Str" + "".join(part.title() for part in name.split("_"))][6]:
            add(f"str::{name}", "both ends", f"x.{name}()", java, "both")
            add(f"str::{name}", "from the end", f"x.{name}().rev()", f"{java}.rev()", "walk")
        else:
            if name.startswith("escape"):
                for taken in (0, 1, 3):
                    found.append(Case(f"str::{name}", f"Display after {taken}", f"all(|x| {{ let mut it = x.{name}(); for _ in 0..{taken} {{ it.next(); }} it.to_string().as_str().show() }})",
                                      f"return all(x -> {{ var it = {java}; for (int i = 0; i < {taken}; i++) it.next(); return show(it.toString()); }});"))
    for kind, more in (("chars", ""), ("char_indices", " + &it.offset().show()")):
        java_kind = rust_signature.java_name(kind)
        java_more = " + show(it.offset())" if more else ""
        found.append(Case(f"core::str::{'Chars' if kind == 'chars' else 'CharIndices'}::as_str", "after both ends",
                          f"all(|x| {{ let mut it = x.{kind}(); it.next(); it.next_back(); it.as_str().show(){more} }})",
                          f"return all(x -> {{ var it = Str.{java_kind}(x); it.next(); it.nextBack(); return show(it.asStr()){java_more}; }});"))
    for at in (0, 1, 2, 3, 4, 6, 9, -1):
        unsigned = f"{at}i64 as usize" if at < 0 else str(at)
        for name in ("is_char_boundary", "floor_char_boundary", "ceil_char_boundary", "split_at", "split_at_checked"):
            add(f"str::{name}", str(at), f"x.{name}({unsigned})", f"Str.{rust_signature.java_name(name)}(x, {at})")
        if at in (0, 1, 3):
            add("str::repeat", str(at), f"x.repeat({at})", f"Str.repeat(x, {at})")
    bounds = {"unbounded": ("core::ops::Bound::Unbounded", "Bound.unbounded()"),
              **{f"{kind} {value}": (f"core::ops::Bound::{kind}({value}i64 as usize)", f"Bound.{kind.lower()}({value}L)")
                 for kind in ("Included", "Excluded") for value in (0, 2, 5, -1)}}
    for first, (rust_first, java_first) in bounds.items():
        for last, (rust_last, java_last) in bounds.items():
            add("str::get", f"{first} to {last}", f"x.get(({rust_first}, {rust_last}))", f"Str.get(x, range({java_first}, {java_last}))")
        add("core::ops::Index::index", f"from {first}", f"&x[({rust_first}, core::ops::Bound::Unbounded)]", f"Str.index(x, range({java_first}, Bound.unbounded()))")
    for other in ("a", "AAAAA", "zZ09\x7f\x00<A", "É\U0001f600éa", "～"):
        label = "".join(c if c.isalnum() and c < "~" else f"u{ord(c):x}" for c in other)
        add("str::eq_ignore_ascii_case", label, f"x.eq_ignore_ascii_case({rust_text(other)})", f"Str.eqIgnoreAsciiCase(x, {java_text(other)})")
        add("core::cmp::PartialEq::eq", label, f"*x == *{rust_text(other)}", f"Str.eq(x, {java_text(other)})")
        found.append(Case("core::cmp::Ord::cmp", label, f"all(|x| format!(\"{{:?}}\", x.cmp({rust_text(other)})))", f"return all(x -> String.valueOf(Str.cmp(x, {java_text(other)})));"))
    for label, data in (("valid", "61:c3:a9"), ("invalid", "61:c3:28"), ("cut", "61:e2:82"), ("empty", "")):
        data = data.split(":") if data else []
        found.append(Case("str::from_utf8", label, f"match core::str::from_utf8(&[{', '.join('0x' + byte for byte in data)}]) {{ Ok(text) => text.show(), Err(e) => format!(\"{{}} {{}}\", e.valid_up_to(), e.error_len().is_some()) }}",
                          f"var r = Str.fromUtf8(SliceU8.of({', '.join('(byte) 0x' + byte for byte in data)})); "
                          "return r.isOk() ? show(r.unwrap()) : r.unwrapErr().validUpTo() + \" \" + r.unwrapErr().errorLen().isSome();"))
    found.append(Case("str::as_bytes", "texts", "all(|x| walk(x.as_bytes().iter().copied()))", "return all(x -> walk(Str.asBytes(x).iter()));"))
    for name in PATTERNS:
        java_name = rust_signature.java_name(name)
        for kind in pattern_kinds(name):
            for value in PATTERN_VALUES[kind]:
                label = kind + " " + " ".join(f"{ord(c):x}" for c in value)
                rust = {"": rust_text(value), "Char": f"'{rust_text(value)[1:-1]}'", "By": f"|c: char| {rust_text(value)}.contains(c)"}[kind]
                java = {"": java_text(value), "Char": str(ord(value[0])) if value else "", "By": f"c -> {java_text(value)}.codePoints().anyMatch(held -> held == c)"}[kind]
                item, call = f"str::{name}", f"Str.{java_name}{kind}(x, "
                if name in SIMPLE:
                    add(item, label, f"x.{name}({rust})", f"{call}{java})")
                elif name in ("replace", "replacen"):
                    for to in ("", "-", "é--"):
                        for count in ((0, 1, 2) if name == "replacen" else ("",)):
                            more = f", {count}" if name == "replacen" else ""
                            add(item, f"{label} by {len(to)}{more}", f"x.{name}({rust}, {rust_text(to)}{more})", f"{call}{java}, {java_text(to)}{more})")
                else:
                    for count in ((0, 1, 2, 3) if "splitn" in name else ("",)):
                        more = f"{count}, " if "splitn" in name else ""
                        add(item, f"{label} {more}from the start", f"x.{name}({more}{rust})", f"{call}{more}{java})", "walk")
                    if "splitn" not in name and kind:
                        add(item, f"{label} both ends", f"x.{name}({rust})", f"{call}{java})", "both")
                        add(item, f"{label} from the end", f"x.{name}({rust}).rev()", f"{call}{java}).rev()", "walk")
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs the functions of Str over a list of texts (tools/generators/generate_str.py).",
                             rust_prelude=RUST_PRELUDE, java_helpers=JAVA_TEST_HELPERS, parts=8)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items, tables):
        TABLES.update(tables)
        everything = members()
        generate_cases.check_usable(items, everything)
        shapes = iterators()
        self.files = {TEST: TABLE.test_class(), JAVA / "Str.java": str_class(),
                      **{JAVA / f"{java}.java": iterator_class(java, row) for java, row in shapes.items()}}
        self.rust_types = {"Str": "str", **{java: row[0].split("<")[0] for java, row in shapes.items()}}
        functions = {identifier for member in everything for identifier in member.ids}
        self.count = len(functions) + sum(1 + bool(row[6]) for row in shapes.values())
        self.rules = len(everything)
        self.classes = len(self.rust_types)
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return TABLE.rust_programs()
