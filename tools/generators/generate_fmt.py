"""Generate core::fmt: Formatter, the builders DebugStruct, DebugTuple, DebugList, DebugSet and DebugMap, and what they need.

Source, rust-src 1.94.1: core/src/fmt/mod.rs, core/src/fmt/builders.rs and alloc/src/fmt.rs.

A Java class says how it is printed by the interfaces Debug and Display. Rust calls both methods `fmt`; a Java class can have
only one of a name, so they are `debug` and `display`. What a value of Java or of the library prints is in the handwritten
runtime/support/fmt, as are numbers and the text of `format!`, which Java reads when it runs.

FormattingOptions, Sign, DebugAsHex and the `_with` functions are unstable in Rust: the JVM has them, native code does not.
A native `Shown` is a value that is only read: the compiler lends what is not Copy as `&`, and Debug of a reference is that of the
value (RustIntrinsic.shares). In native code a Formatter is what a lambda or a helper method is given, as `&mut Formatter`.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case
from generate_forms import Forms
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustFmtTest.java")
VECTORS = families.VECTORS.with_name("rust-fmt.tsv")
BUILDERS = ("DebugStruct", "DebugTuple", "DebugList", "DebugSet", "DebugMap")
FMT = Forms("core::fmt::", {"Formatter": "Formatter", "FmtWrite": "Write", "Debug": "Debug", "Display": "Display", "FmtError": "Error", "Alignment": "Alignment",
                            "FmtFromFn": "FromFn", **{name: name for name in BUILDERS}})
MODULE = Forms("core::fmt::", {"Fmt": "Fmt"})
R, NATIVE_R = "Result<Tuple0, FmtError>", "core::result::Result<(), std::fmt::Error>"
WITH = f"Function<Formatter, {R}>"
F = "a0: &mut std::fmt::Formatter<'_>"
ANY = "&dyn Debug is any object: one that implements Debug, a value of the library or of Java"
TEMPLATE = "Rust's format_args! is the format text and its values, which Java reads when it runs"
NAMES = "Rust calls the method fmt, as that of the other formatting traits"
UNSTABLE = "Unstable in Rust: native code has no form of it."


def formatter():
    add = FMT.add

    def has(rust, java, result, body, native, code):
        add("Formatter", rust, f"{result} {java}()", body, (["a0: &std::fmt::Formatter<'_>"], native, code), fallible=False)

    add("Formatter", "write_str", f"{R} writeStr(String data)", "return buf.writeStr(data);", ([F, "a1: &str"], NATIVE_R, "a0.write_str(a1)"), fallible=False)
    add("Formatter", "core::fmt::Write::write_char", f"{R} writeChar(int c)", "return buf.writeChar(c);",
        ([F, "a1: i32"], NATIVE_R, "std::fmt::Write::write_char(a0, char::from_u32(a1 as u32).expect(\"the int is not a Unicode scalar value\"))"))
    add("Formatter", "write_fmt", f"{R} writeFmt(String fmt, Object... args)", "return Template.write(buf, fmt, args);", adapted=TEMPLATE)
    add("Formatter", "pad", f"{R} pad(String s)", """if (width < 0 && precision < 0) return buf.writeStr(s);
        int length = s.codePointCount(0, s.length());
        if (precision >= 0 && precision < length) {
            s = s.substring(0, s.offsetByCodePoints(0, precision));
            length = precision;
        }
        return padded("", s, length, Alignment.Left);""", ([F, "a1: &str"], NATIVE_R, "a0.pad(a1)"), fallible=False)
    add("Formatter", "pad_integral", f"{R} padIntegral(boolean isNonnegative, String prefix, String buf)", """String head = (!isNonnegative ? "-" : signPlus() ? "+" : "") + (alternate() ? prefix : "");
        long length = Str.len(buf) + head.codePointCount(0, head.length());
        if (length >= width || !signAwareZeroPad()) return padded(head, buf, length, Alignment.Right);
        StringBuilder all = new StringBuilder(head);
        for (long missing = width - length; missing > 0; missing--) all.append('0');
        return this.buf.writeStr(all.append(buf).toString());""", ([F, "a1: bool", "a2: &str", "a3: &str"], NATIVE_R, "a0.pad_integral(a1, a2, a3)"), fallible=False)
    has("width", "width", "Option<Long>", "return width < 0 ? Option.none() : Option.some((long) width);", "Option<i64>", "a0.width().map(|n| n as i64)")
    has("precision", "precision", "Option<Long>", "return precision < 0 ? Option.none() : Option.some((long) precision);", "Option<i64>", "a0.precision().map(|n| n as i64)")
    has("fill", "fill", "int", "return options.getFill();", "i32", "a0.fill() as i32")
    has("align", "align", "Option<Alignment>", "return options.getAlign();", "Option<std::fmt::Alignment>", "a0.align()")
    has("alternate", "alternate", "boolean", "return options.getAlternate();", "bool", "a0.alternate()")
    has("sign_plus", "signPlus", "boolean", "return options.getSign().isSomeAnd(sign -> sign == Sign.Plus);", "bool", "a0.sign_plus()")
    has("sign_minus", "signMinus", "boolean", "return options.getSign().isSomeAnd(sign -> sign == Sign.Minus);", "bool", "a0.sign_minus()")
    has("sign_aware_zero_pad", "signAwareZeroPad", "boolean", "return options.getSignAwareZeroPad();", "bool", "a0.sign_aware_zero_pad()")
    for kind, named in (("struct", True), ("tuple", True), ("list", False), ("set", False), ("map", False)):
        java = f"Debug{kind.title()}"
        add("Formatter", f"debug_{kind}", f"{java} debug{kind.title()}({'String name' if named else ''})", f"return new {java}(this{', name' if named else ''});",
            (["a0: &'a mut std::fmt::Formatter<'b>"] + (["a1: &str"] if named else []), f"std::fmt::{java}<'a, 'b>", f"a0.debug_{kind}({'a1' if named else ''})"),
            generics=["'a", "'b: 'a"], fallible=False)


def builders():
    def builder(java, name, parameters, body, native, generics=(), adapted="", moves=False, types=""):
        """A function that gives the builder back."""
        chained = f"&'a mut std::fmt::{java}<'b, 'c>"
        FMT.add(java, name, f"{types}{java} {families.rust_signature.java_name(name)}({parameters})", f"{body}\n        return this;",
                ([f"a0: {chained}"] + native[0], chained, native[1]), generics=["'a", "'b", "'c", *generics], adapted=adapted, moves=moves)

    def unstable(java, name, parameters, body):
        FMT.plain(java, f"    /**\n     * Rust's {{@code {java}::{name}}}: a lambda prints the value.\n     * <p>{UNSTABLE}\n     */\n"
                        f"    public {java} {families.rust_signature.java_name(name)}({parameters}) {{\n        {body}\n        return this;\n    }}\n")

    shown = "shown -> Shown.debug(value, shown)"
    builder("DebugStruct", "field", "String name, Object value", f"fieldWith(name, {shown});", (["a1: &str", "a2: Shown"], "a0.field(a1, &a2)"), ["Shown: std::fmt::Debug"], ANY)
    unstable("DebugStruct", "field_with", f"String name, {WITH} valueFmt", """result = result.andThen(ok -> {
            if (!fmt.alternate()) {
                return fmt.writeStr(hasFields ? ", " : " { ").andThen(next -> fmt.writeStr(name)).andThen(next -> fmt.writeStr(": ")).andThen(next -> valueFmt.apply(fmt));
            }
            return (hasFields ? result : fmt.writeStr(" {\\n")).andThen(next -> {
                Formatter writer = PadAdapter.wrap(fmt);
                return writer.writeStr(name).andThen(more -> writer.writeStr(": ")).andThen(more -> valueFmt.apply(writer)).andThen(more -> writer.writeStr(",\\n"));
            });
        });
        hasFields = true;""")
    builder("DebugTuple", "field", "Object value", f"fieldWith({shown});", (["a1: Shown"], "a0.field(&a1)"), ["Shown: std::fmt::Debug"], ANY)
    unstable("DebugTuple", "field_with", f"{WITH} valueFmt", """result = result.andThen(ok -> {
            if (!fmt.alternate()) return fmt.writeStr(fields == 0 ? "(" : ", ").andThen(next -> valueFmt.apply(fmt));
            return (fields > 0 ? result : fmt.writeStr("(\\n")).andThen(next -> {
                Formatter writer = PadAdapter.wrap(fmt);
                return valueFmt.apply(writer).andThen(more -> writer.writeStr(",\\n"));
            });
        });
        fields++;""")
    for java in ("DebugList", "DebugSet"):
        builder(java, "entry", "Object entry", "entryWith(shown -> Shown.debug(entry, shown));", (["a1: Shown"], "a0.entry(&a1)"), ["Shown: std::fmt::Debug"], ANY)
        unstable(java, "entry_with", f"{WITH} entryFmt", """result = result.andThen(ok -> {
            if (!fmt.alternate()) return (hasFields ? fmt.writeStr(", ") : result).andThen(next -> entryFmt.apply(fmt));
            return (hasFields ? result : fmt.writeStr("\\n")).andThen(next -> {
                Formatter writer = PadAdapter.wrap(fmt);
                return entryFmt.apply(writer).andThen(more -> writer.writeStr(",\\n"));
            });
        });
        hasFields = true;""")
        builder(java, "entries", "IntoIterator<D, I> entries", "I all = entries.intoIter();\n        for (Option<D> next = all.next(); next.isSome(); next = all.next()) entry(next.unwrap());",
                (["a1: I"], "a0.entries(a1)"), ["T: std::fmt::Debug", "I: IntoIterator<Item = T>"], moves="rest", types="<D, I extends Iterator<D, I>> ")
    builder("DebugMap", "entry", "Object key, Object value", "key(key).value(value);", (["a1: Shown", "a2: Shown2"], "a0.entry(&a1, &a2)"), ["Shown: std::fmt::Debug", "Shown2: std::fmt::Debug"], ANY)
    builder("DebugMap", "key", "Object key", "keyWith(shown -> Shown.debug(key, shown));", (["a1: Shown"], "a0.key(&a1)"), ["Shown: std::fmt::Debug"], ANY)
    builder("DebugMap", "value", "Object value", f"valueWith({shown});", (["a1: Shown"], "a0.value(&a1)"), ["Shown: std::fmt::Debug"], ANY)
    unstable("DebugMap", "key_with", f"{WITH} keyFmt", """result = result.andThen(ok -> {
            if (hasKey) throw new Panic("attempted to begin a new map entry without completing the previous one");
            Result<Tuple0, FmtError> written;
            if (fmt.alternate()) {
                written = (hasFields ? result : fmt.writeStr("\\n")).andThen(next -> {
                    entry = PadAdapter.wrap(fmt);       // the value is written with it too
                    return keyFmt.apply(entry).andThen(more -> entry.writeStr(": "));
                });
            } else {
                written = (hasFields ? fmt.writeStr(", ") : result).andThen(next -> keyFmt.apply(fmt)).andThen(next -> fmt.writeStr(": "));
            }
            hasKey |= written.isOk();
            return written;
        });""")
    unstable("DebugMap", "value_with", f"{WITH} valueFmt", """result = result.andThen(ok -> {
            if (!hasKey) throw new Panic("attempted to format a map value before its key");
            Result<Tuple0, FmtError> written = fmt.alternate() ? valueFmt.apply(entry).andThen(next -> entry.writeStr(",\\n")) : valueFmt.apply(fmt);
            hasKey &= written.isErr();
            return written;
        });
        hasFields = true;""")
    builder("DebugMap", "entries", "IntoIterator<Tuple2<K, V>, I> entries",
            "I all = entries.intoIter();\n        for (Option<Tuple2<K, V>> next = all.next(); next.isSome(); next = all.next()) entry(next.unwrap()._0(), next.unwrap()._1());",
            (["a1: I"], "a0.entries(a1)"), ["K: std::fmt::Debug", "V: std::fmt::Debug", "I: IntoIterator<Item = (K, V)>"], moves="rest", types="<K, V, I extends Iterator<Tuple2<K, V>, I>> ")

    partial = 'if (hasKey) throw new Panic("attempted to finish a map with a partial entry");\n            '
    for java, closer, empty in (("DebugStruct", "}", " { .. }"), ("DebugTuple", ")", "(..)"), ("DebugList", "]", "..]"), ("DebugSet", "}", "..}"), ("DebugMap", "}", "..}")):
        some = "fields > 0" if java == "DebugTuple" else "hasFields"
        check = partial if java == "DebugMap" else ""
        more = ", .. }" if java == "DebugStruct" else f", ..{closer}"
        # Rust's DebugList does not keep the result here; a second finish shows it.
        keep = "return " if java == "DebugList" else "result = "
        native = ([f"a0: &mut std::fmt::{java}<'_, '_>"], NATIVE_R)
        FMT.add(java, "finish_non_exhaustive", f"{R} finishNonExhaustive()", f"""{keep}result.andThen(ok -> {{
            {check}if (!{f'({some})' if ' ' in some else some}) return fmt.writeStr("{empty}");
            return fmt.alternate() ? PadAdapter.wrap(fmt).writeStr("..\\n").andThen(next -> fmt.writeStr("{closer}")) : fmt.writeStr("{more}");
        }});""" + ("" if java == "DebugList" else "\n        return result;"), (*native, "a0.finish_non_exhaustive()"))
        if java == "DebugStruct":
            body = 'if (hasFields) result = result.andThen(ok -> fmt.writeStr(fmt.alternate() ? "}" : " }"));\n        return result;'
        elif java == "DebugTuple":
            body = 'if (fields > 0) result = result.andThen(ok -> fmt.writeStr(fields == 1 && emptyName && !fmt.alternate() ? ",)" : ")"));\n        return result;'
        elif java == "DebugMap":
            body = f"result = result.andThen(ok -> {{\n            {partial}return fmt.writeStr(\"}}\");\n        }});\n        return result;"
        else:
            body = f'result = result.andThen(ok -> fmt.writeStr("{closer}"));\n        return result;'
        FMT.add(java, "finish", f"{R} finish()", body, (*native, "a0.finish()"))


def module():
    text = "String"
    MODULE.add("Fmt", "core::fmt::from_fn", f"static FmtFromFn fromFn({WITH} f)", "return new FmtFromFn(f);",
               (["a0: F"], "std::fmt::FromFn<F>", "std::fmt::from_fn(a0)"), generics=[f"F: Fn(&mut std::fmt::Formatter<'_>) -> {NATIVE_R}"], adapted="a Java class has no type parameter for its lambda")
    MODULE.add("Fmt", "core::fmt::write", f"static {R} write(FmtWrite output, String fmt, Object... args)", "return Template.write(output, fmt, args);", adapted=TEMPLATE)
    MODULE.add("Fmt", "alloc::fmt::format", "static RustString format(String fmt, Object... args)",
               "StringBuilder text = new StringBuilder();\n        Template.done(Template.write(Template.into(text), fmt, args));\n        return Str.toOwned(text.toString());", adapted=TEMPLATE)
    for name, rust, about in (("debug", "{:?}", "The plain Debug text of any value"), ("debugPretty", "{:#?}", "The Debug text of any value over several lines"), ("display", "{}", "The Display text of any value")):
        MODULE.plain("Fmt", f"""
    /** {about}: Rust's {{@code format!("{rust}", value)}}. */
    public static RustString {name}(Object value) {{
        return format("{rust}", value);
    }}
""")
        trait = "Display" if name == "display" else "Debug"
        MODULE.row("Fmt", name, ["a0: Shown"], text, f'format!("{rust}", a0)', 1, False, generics=[f"Shown: std::fmt::{trait}"])
    MODULE.plain("Fmt", """
    /** A value that prints as a Rust char, with {@link Debug} in quotes: to Java's int it is a number. Not a Rust function. */
    public static FmtFromFn ofChar(int c) {
        String text = new String(Character.toChars(Char.fromU32(c).expect("the int is not a Unicode scalar value")));
        return new FmtFromFn(f -> f.writeStr(Shown.letter(c)), f -> f.pad(text));
    }

    /** An int that prints as a u32. Not a Rust function: Java has no unsigned type. */
    public static FmtFromFn unsigned(int value) {
        return unsigned(value & 0xffffffffL);
    }

    /** A long that prints as a u64. Not a Rust function: Java has no unsigned type. */
    public static FmtFromFn unsigned(long value) {
        return new FmtFromFn(f -> f.padIntegral(true, "", Long.toUnsignedString(value)));
    }
""")


formatter()
builders()
module()
FMT.add("FmtWrite", "write_str", f"{R} writeStr(String s)", None, visibility="")
FMT.add("FmtWrite", "write_char", f"default {R} writeChar(int c)", "return writeStr(new String(Character.toChars(c)));", visibility="")
FMT.add("FmtWrite", "write_fmt", f"default {R} writeFmt(String args, Object... values)", "return Template.write(this, args, values);", adapted=TEMPLATE, visibility="")
FMT.plain("FmtWrite", """
    /** Rust's {@code impl Write for String}: what is written is appended to the text. */
    static FmtWrite to(RustString text) {
        return s -> {
            text.pushStr(s);
            return Result.ok(Tuple0.UNIT);
        };
    }
""")
FMT.add("Debug", "fmt", f"{R} debug(Formatter f)", None, adapted=NAMES, visibility="")
FMT.add("Display", "fmt", f"{R} display(Formatter f)", None, adapted=NAMES, visibility="")
FMT.add("FmtError", "core::cmp::PartialEq::eq", "boolean eq(FmtError other)", "return true;", (["a0: &std::fmt::Error", "a1: &std::fmt::Error"], "bool", "a0 == a1"), fallible=False)
FMT.row("FmtError", "<init>", [], "std::fmt::Error", "std::fmt::Error", 0, False, fallible=False)
for variant in ("Left", "Right", "Center"):
    FMT.row("Alignment", variant, [], "std::fmt::Alignment", f"std::fmt::Alignment::{variant}", -1, False, fallible=False)

LATER = "<assigned before use>"
NATIVE_TYPES = (("dev.rjc.rust.Formatter", ("std::fmt::Formatter<'_>", LATER, "owned")), ("dev.rjc.rust.FmtError", ("std::fmt::Error", "std::fmt::Error", "copy")),
                ("dev.rjc.rust.Alignment", ("std::fmt::Alignment", "std::fmt::Alignment::Left", "copy")), ("dev.rjc.rust.FmtFromFn", ("std::fmt::FromFn<_>", LATER, "owned")),
                *((f"dev.rjc.rust.{name}", (f"std::fmt::{name}<'_, '_>", LATER, "owned")) for name in BUILDERS))


# ---- classes -------------------------------------------------------------------------------------------------

IMPORTS = ("dev.rjc.runtime.Option", "dev.rjc.runtime.Result", "dev.rjc.runtime.support.fmt.PadAdapter", "dev.rjc.runtime.support.fmt.Shown", "dev.rjc.runtime.support.fmt.Template",
           "dev.rjc.rust.Panic", "dev.rjc.upstream.Rust", "java.util.function.Function")

OPTIONS = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;

/**
 * Rust's {{@code core::fmt::FormattingOptions}}: what stands after the colon in {{@code {{:>+8.2}}}}. Each setter changes this
 * object and gives it back.
 *
 * <p>{UNSTABLE}
 */
public final class FormattingOptions {{
    /** Every value written makes options and copies them: without these, None was most of what formatting allocates (D-2026-12-25-03). */
    private static final Option<Sign> NO_SIGN = Option.none();
    private static final Option<Alignment> NO_ALIGNMENT = Option.none();
    private static final Option<DebugAsHex> NO_DEBUGASHEX = Option.none();
    private boolean signAwareZeroPad, alternate;
    private int fill = ' ';
    int width = -1, precision = -1;                             // -1: none; Formatter reads them
    private Option<Sign> sign = NO_SIGN;
    private Option<Alignment> align = NO_ALIGNMENT;
    private Option<DebugAsHex> debugAsHex = NO_DEBUGASHEX;

    public FormattingOptions() {{}}

SETTERS
    /** A formatter that writes into {{@code write}} with these options. */
    public Formatter createFormatter(FmtWrite write) {{
        return new Formatter(write, this);
    }}

    private static int count(int value) {{
        if (value < 0 || value > 65535) throw new IllegalArgumentException("a width or precision is a u16");
        return value;
    }}

    @Override public FormattingOptions clone() {{
        FormattingOptions copy = new FormattingOptions();
        copy.signAwareZeroPad = signAwareZeroPad;
        copy.alternate = alternate;
        copy.fill = fill;
        copy.width = width;
        copy.precision = precision;
        copy.sign = sign;
        copy.align = align;
        copy.debugAsHex = debugAsHex;
        return copy;
    }}

    private java.util.List<Object> all() {{
        return java.util.Arrays.asList(signAwareZeroPad, alternate, fill, width, precision, sign, align, debugAsHex);
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof FormattingOptions && ((FormattingOptions) other).all().equals(all());
    }}

    @Override public int hashCode() {{
        return all().hashCode();
    }}
}}
"""


def setters():
    made = ""
    for name, kind, about, write, read in (
            ("signAwareZeroPad", "boolean", "The {@code 0}: zeros between the sign and the digits fill the width", "", ""),
            ("alternate", "boolean", "The {@code #}: the other form, for Debug that over several lines", "", ""),
            ("fill", "int", "The char that fills the width, a space at first", 'Char.fromU32(fill).expect("the int is not a Unicode scalar value")', ""),
            ("sign", "Option<Sign>", "The {@code +} or {@code -}", "", ""),
            ("align", "Option<Alignment>", "The {@code <}, {@code ^} or {@code >}", "", ""),
            ("width", "Option<Integer>", "The smallest number of chars", "width.isSome() ? count(width.unwrap()) : -1", "width < 0 ? Option.none() : Option.some(width)"),
            ("precision", "Option<Integer>", "The largest number of chars, or the decimals of a float", "precision.isSome() ? count(precision.unwrap()) : -1", "precision < 0 ? Option.none() : Option.some(precision)"),
            ("debugAsHex", "Option<DebugAsHex>", "The {@code x?} or {@code X?}", "", "")):
        getter = "get" + name[0].upper() + name[1:]
        made += f"    /** {about}. */\n    public FormattingOptions {name}({kind} {name}) {{\n        this.{name} = {write or name};\n        return this;\n    }}\n\n"
        made += f"    /** As {{@link #{name}}} set it. */\n    public {kind} {getter}() {{\n        return {read or name};\n    }}\n\n"
    return made


def enum(java, about, constants, tag="", extra=""):
    values = ",\n".join(f"    /** {text} */\n    {f'@Rust({chr(34)}#{name}{chr(34)}) ' if tag else ''}{name}" for name, text in constants)
    return f"{families.HEADER}package dev.rjc.rust;\n\n{'import dev.rjc.upstream.Rust;' + chr(10) + chr(10) if tag else ''}/**\n * {about}\n */\n{tag}public enum {java} {{\n{values}{extra}\n}}\n"


def classes(items):
    def made(forms, java, about, fields="", traits=(), missing=None, head="final class", extends="", adapted=""):
        rust = forms.rust(java)
        own = f"{rust}<'_, '_>" if java in BUILDERS else f"{rust}<'_>" if java == "Formatter" else f"{rust}<F>" if java == "FmtFromFn" else rust
        ids = [] if forms is MODULE else [rust] + families.impl_ids(items, own, traits)
        tag = families.rust_tag(ids, adapted, missing=missing) + "\n" if ids else ""
        body = f"{fields}{forms.body(java)}"
        imports = "".join(f"import {name};\n" for name in IMPORTS if families.re.search(rf"\b{name.rsplit('.', 1)[1]}\b", body + (tag and "@Rust")))
        return f"{families.HEADER}package dev.rjc.rust;\n\n{imports}\n/**\n * {about}\n */\n{tag}public {head} {java}{extends} {{\n{body}\n}}\n"

    def builder(java, about, fields, start, name=False, more=""):
        example = {"DebugStruct": 'f.debugStruct("Point").field("x", x).finish()', "DebugTuple": 'f.debugTuple("Id").field(id).finish()', "DebugList": "f.debugList().entry(a).entry(b).finish()",
                   "DebugSet": "f.debugSet().entry(a).finish()", "DebugMap": "f.debugMap().entry(key, value).finish()"}[java]
        return made(FMT, java, f"Rust's {{@code core::fmt::{java}}}: {about}, as {{@code {example}}}.", f"""    private final Formatter fmt;
    private {R} result;
{fields}
    {java}(Formatter fmt{", String name" if name else ""}) {{
        this.fmt = fmt;
        result = fmt.writeStr({start});{more}
    }}

""")

    has = "    private boolean hasFields;\n"
    same = ("core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq", "core::fmt::Debug")
    return {
        "Formatter": made(FMT, "Formatter", "Rust's {@code core::fmt::Formatter}: where a value is printed to, and how: the width, the sign and so on of {@code {:>+8.2}}.\n"
                          " * {@link Fmt} makes one and gives it to the value; its builders write the Debug text of a class.\n *\n"
                          " * <p>In native code a lambda or a helper method receives one; no local holds it.", f"""    private final FmtWrite buf;
    private final FormattingOptions options;
    private final int width, precision;         // -1: none

    /**
     * Rust's {{@code Formatter::new}}. The options are copied.
     * <p>{UNSTABLE}
     */
    public Formatter(FmtWrite write, FormattingOptions options) {{
        buf = write;
        this.options = options.clone();
        width = options.width;
        precision = options.precision;
    }}

    /**
     * Rust's {{@code Formatter::with_options}}: the same output with other options.
     * <p>{UNSTABLE}
     */
    public Formatter withOptions(FormattingOptions options) {{
        return new Formatter(buf, options);
    }}

    /**
     * Rust's {{@code Formatter::options}}: a copy.
     * <p>{UNSTABLE}
     */
    public FormattingOptions options() {{
        return options.clone();
    }}

    /** {{@code Formatter::padding}}: head and text with the fill around them that the width asks for. */
    private {R} padded(String head, String text, long length, Alignment otherwise) {{
        if (length >= width) return head.isEmpty() ? buf.writeStr(text) : buf.writeStr(head).andThen(ok -> buf.writeStr(text));
        Alignment align = align().unwrapOr(otherwise);
        long missing = width - length, before = align == Alignment.Left ? 0 : align == Alignment.Right ? missing : missing / 2;
        StringBuilder all = new StringBuilder();
        for (long index = 0; index < before; index++) all.appendCodePoint(fill());
        all.append(head).append(text);
        for (long index = before; index < missing; index++) all.appendCodePoint(fill());
        return buf.writeStr(all.toString());
    }}

""", ("core::fmt::Write",), {"#flags": "deprecated in Rust: signPlus, signMinus, alternate and signAwareZeroPad"}, extends=" implements FmtWrite"),
        "FmtWrite": made(FMT, "FmtWrite", "Rust's trait {@code core::fmt::Write}: a place for text. The {@code Write} of std::io takes bytes. A lambda that takes\n * a String is one.",
                         head="interface"),
        "Debug": made(FMT, "Debug", "Rust's trait {@code core::fmt::Debug}: a class that prints itself for {@code {:?}}, for the programmer.\n *\n"
                      " * <pre>{@code\n * public Result<Tuple0, FmtError> debug(Formatter f) {\n *     return f.debugStruct(\"Point\").field(\"x\", x).field(\"y\", y).finish();\n * }\n * }</pre>\n"
                      " * {@link Fmt#debug} then gives {@code Point { x: 1, y: 2 }}, and {@link Fmt#debugPretty} a line for each field.", head="interface"),
        "Display": made(FMT, "Display", "Rust's trait {@code core::fmt::Display}: a class that prints itself for {@code {}}, for the reader.", head="interface"),
        "FmtError": made(FMT, "FmtError", "Rust's {@code core::fmt::Error}: text could not be written. It says nothing more; a class prints itself without a failure of its own.", f"""    /** Rust's {{@code fmt::Error}}. */
    public FmtError() {{}}

    @Override public {R} debug(Formatter f) {{
        return f.writeStr("Error");
    }}

    @Override public {R} display(Formatter f) {{
        return f.pad(toString());
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof FmtError;
    }}

    @Override public int hashCode() {{
        return 1;
    }}

    /** The message, as Rust's {{@code Display}}. */
    @Override public String toString() {{
        return "an error occurred when formatting an argument";
    }}

""", ("core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq", "core::fmt::Debug", "core::fmt::Display"), extends=" implements Debug, Display"),
        "FmtFromFn": made(FMT, "FmtFromFn", "Rust's {@code core::fmt::FromFn}: a value that a lambda prints, for Debug and for Display. {@link Fmt#fromFn} makes it.", f"""    private final {WITH} debug, display;

    FmtFromFn({WITH} f) {{
        this(f, f);
    }}

    FmtFromFn({WITH} debug, {WITH} display) {{
        this.debug = debug;
        this.display = display;
    }}

    @Override public {R} debug(Formatter f) {{
        return debug.apply(f);
    }}

    @Override public {R} display(Formatter f) {{
        return display.apply(f);
    }}

    /** As Rust's {{@code Display}} prints it. */
    @Override public String toString() {{
        return Fmt.display(this).toString();
    }}
""", ("core::fmt::Debug", "core::fmt::Display"), extends=" implements Debug, Display"),
        "Fmt": made(MODULE, "Fmt", "The functions of Rust's {@code core::fmt} and {@code alloc::fmt}, and the macro {@code format!}.\n *\n"
                    " * <p>Native code has {@link #debug}, {@link #debugPretty}, {@link #display} and {@link #fromFn}; a format text is read on the JVM only.", "    private Fmt() {}\n\n"),
        "Alignment": enum("Alignment", "Rust's {@code core::fmt::Alignment}: where a text stands in its width.",
                          (("Left", "{@code <}"), ("Right", "{@code >}"), ("Center", "{@code ^}")), families.rust_tag(["core::fmt::Alignment"] + families.impl_ids(items, "core::fmt::Alignment", same)) + "\n"),
        "Sign": enum("Sign", f"Rust's {{@code core::fmt::Sign}}.\n *\n * <p>{UNSTABLE}", (("Plus", "{@code +}: also a positive number has its sign."), ("Minus", "{@code -}: no effect today."))),
        "DebugAsHex": enum("DebugAsHex", f"Rust's {{@code core::fmt::DebugAsHex}}: whether Debug prints a whole number in hexadecimal.\n *\n * <p>{UNSTABLE}", (("Lower", "{@code x?}"), ("Upper", "{@code X?}"))),
        "FormattingOptions": OPTIONS.replace("SETTERS\n", setters()),
        "DebugStruct": builder("DebugStruct", "prints a struct with named fields", has, "name", True),
        "DebugTuple": builder("DebugTuple", "prints a struct or tuple without names", "    private final boolean emptyName;\n    private int fields;\n", "name", True, "\n        emptyName = name.isEmpty();"),
        "DebugList": builder("DebugList", "prints a list", has, '"["'),
        "DebugSet": builder("DebugSet", "prints a set", has, '"{"'),
        "DebugMap": builder("DebugMap", "prints a map", has + "    private boolean hasKey;\n    private Formatter entry;        // of the pretty form: the key and its value are one line\n", '"{"'),
    }


from generate_fmt_cases import HELPERS, RUST_PRELUDE, cases      # noqa: E402  the table alone, as it is long

TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Prints values by core::fmt (tools/generators/generate_fmt.py).", rust_prelude=RUST_PRELUDE, java_helpers=HELPERS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = FMT.members + MODULE.members
        generate_cases.check_usable(items, everything)
        texts = classes(items)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in texts.items()}}
        self.rust_types = {**{java: FMT.rust(java) for java in FMT.types}, **{java: f"core::fmt::{java}" for java in ("Fmt", "Sign", "DebugAsHex", "FormattingOptions")}}
        self.count = self.rules = len(everything)
        self.classes = len(texts)
        self.rows, self.types = FMT.rows + MODULE.rows, NATIVE_TYPES

    def rust_program(self):
        return TABLE.rust_programs()
