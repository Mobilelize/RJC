"""Generate std::io's Error and ErrorKind.

Source, rust-src 1.94.1: std/src/io/error.rs; std/src/sys/io/error/windows.rs and unix.rs (the kind of each code of the
system), whose constants are those of std/src/sys/pal/windows/c/windows_sys.rs and of the crate libc 0.2.178.

Java names: java.lang has Error, so Rust's io::Error is IoError. It is a value, as every error of a Result here, and no
Throwable.

Rust's argument `E: Into<Box<dyn Error + Send + Sync>>` is a str or a value whose type implements the trait Error. Java has no
such trait, so that any object counts as an error: its toString is the trait's Display, and the getCause of a Throwable its
source. An error of a type T is an instance of the class of T, so that a sealed interface stands for a Rust enum.

The text that the system has for a code (FormatMessageW, strerror_r) cannot be asked for in plain Java: toString has the text
of the kind in its place. The same goes for the thread's last code, so last_os_error is missing.

The test cases are a table (tools/generators/generate_cases.py). Called by tools/generate_families.py; it has
no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustIoTest.java")
VECTORS = families.VECTORS.with_name("rust-io.tsv")
ERROR, KIND = "std::io::Error", "std::io::ErrorKind"
TYPES = {"IoError": ERROR, "ErrorKind": KIND}
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
OBJECT = "any object is an error; its toString is Rust's Display"
CODE = "RawOsError is an i32 on every packaged system"

# The kinds in Rust's order, with their text. Those of UNSTABLE have no public name in stable Rust, yet kind() returns them.
KINDS = (
    ("NotFound", "entity not found"), ("PermissionDenied", "permission denied"), ("ConnectionRefused", "connection refused"),
    ("ConnectionReset", "connection reset"), ("HostUnreachable", "host unreachable"), ("NetworkUnreachable", "network unreachable"),
    ("ConnectionAborted", "connection aborted"), ("NotConnected", "not connected"), ("AddrInUse", "address in use"),
    ("AddrNotAvailable", "address not available"), ("NetworkDown", "network down"), ("BrokenPipe", "broken pipe"),
    ("AlreadyExists", "entity already exists"), ("WouldBlock", "operation would block"), ("NotADirectory", "not a directory"),
    ("IsADirectory", "is a directory"), ("DirectoryNotEmpty", "directory not empty"),
    ("ReadOnlyFilesystem", "read-only filesystem or storage medium"), ("FilesystemLoop", "filesystem loop or indirection limit (e.g. symlink loop)"),
    ("StaleNetworkFileHandle", "stale network file handle"), ("InvalidInput", "invalid input parameter"), ("InvalidData", "invalid data"),
    ("TimedOut", "timed out"), ("WriteZero", "write zero"), ("StorageFull", "no storage space"), ("NotSeekable", "seek on unseekable file"),
    ("QuotaExceeded", "quota exceeded"), ("FileTooLarge", "file too large"), ("ResourceBusy", "resource busy"),
    ("ExecutableFileBusy", "executable file busy"), ("Deadlock", "deadlock"), ("CrossesDevices", "cross-device link or rename"),
    ("TooManyLinks", "too many links"), ("InvalidFilename", "invalid filename"), ("ArgumentListTooLong", "argument list too long"),
    ("Interrupted", "operation interrupted"), ("Unsupported", "unsupported"), ("UnexpectedEof", "unexpected end of file"),
    ("OutOfMemory", "out of memory"), ("InProgress", "in progress"), ("Other", "other error"), ("Uncategorized", "uncategorized error"),
)
UNSTABLE = ("FilesystemLoop", "InProgress", "Uncategorized")
STABLE = [name for name, _ in KINDS if name not in UNSTABLE]

# The codes of a system by kind; every other code is Uncategorized. The test runs all of Windows' codes against rustc.
CODES = {
    "Windows": {
        "NotFound": (2, 3, 15, 53, 67), "PermissionDenied": (5, 10013), "OutOfMemory": (8, 14), "CrossesDevices": (17,), "ReadOnlyFilesystem": (19,),
        "StorageFull": (39, 112), "AlreadyExists": (80, 183), "InvalidInput": (87, 10022), "BrokenPipe": (109, 232), "Unsupported": (120,),
        "TimedOut": (121, 258, 594, 995, 1053, 1121, 1460, 5910, 7012, 7040, 8014, 8226, 9705, 10060, 13805, 15402, 15403),
        "InvalidFilename": (123, 161, 206), "NotSeekable": (132,), "DirectoryNotEmpty": (145,), "ResourceBusy": (170,), "FileTooLarge": (223,),
        "NotADirectory": (267,), "IsADirectory": (336,), "Deadlock": (1131,), "TooManyLinks": (1142,), "NetworkUnreachable": (1231, 10051),
        "HostUnreachable": (1232, 10065), "QuotaExceeded": (1295, 10069), "FilesystemLoop": (1921,), "WouldBlock": (10035,), "AddrInUse": (10048,),
        "AddrNotAvailable": (10049,), "NetworkDown": (10050,), "ConnectionAborted": (10053,), "ConnectionReset": (10054,), "NotConnected": (10057,),
        "ConnectionRefused": (10061,),
    },
    "Linux": {
        "PermissionDenied": (1, 13), "NotFound": (2,), "Interrupted": (4,), "ArgumentListTooLong": (7,), "WouldBlock": (11,), "OutOfMemory": (12,),
        "ResourceBusy": (16,), "AlreadyExists": (17,), "CrossesDevices": (18,), "NotADirectory": (20,), "IsADirectory": (21,), "InvalidInput": (22,),
        "ExecutableFileBusy": (26,), "FileTooLarge": (27,), "StorageFull": (28,), "NotSeekable": (29,), "ReadOnlyFilesystem": (30,), "TooManyLinks": (31,),
        "BrokenPipe": (32,), "Deadlock": (35,), "InvalidFilename": (36,), "Unsupported": (38, 95), "DirectoryNotEmpty": (39,), "FilesystemLoop": (40,),
        "AddrInUse": (98,), "AddrNotAvailable": (99,), "NetworkDown": (100,), "NetworkUnreachable": (101,), "ConnectionAborted": (103,),
        "ConnectionReset": (104,), "NotConnected": (107,), "TimedOut": (110,), "ConnectionRefused": (111,), "HostUnreachable": (113,),
        "InProgress": (115,), "StaleNetworkFileHandle": (116,), "QuotaExceeded": (122,),
    },
    "macOS": {
        "PermissionDenied": (1, 13), "NotFound": (2,), "Interrupted": (4,), "ArgumentListTooLong": (7,), "Deadlock": (11,), "OutOfMemory": (12,),
        "ResourceBusy": (16,), "AlreadyExists": (17,), "CrossesDevices": (18,), "NotADirectory": (20,), "IsADirectory": (21,), "InvalidInput": (22,),
        "ExecutableFileBusy": (26,), "FileTooLarge": (27,), "StorageFull": (28,), "NotSeekable": (29,), "ReadOnlyFilesystem": (30,), "TooManyLinks": (31,),
        "BrokenPipe": (32,), "WouldBlock": (35,), "InProgress": (36,), "AddrInUse": (48,), "AddrNotAvailable": (49,), "NetworkDown": (50,),
        "NetworkUnreachable": (51,), "ConnectionAborted": (53,), "ConnectionReset": (54,), "NotConnected": (57,), "TimedOut": (60,),
        "ConnectionRefused": (61,), "FilesystemLoop": (62,), "InvalidFilename": (63,), "HostUnreachable": (65,), "DirectoryNotEmpty": (66,),
        "QuotaExceeded": (69,), "StaleNetworkFileHandle": (70,), "Unsupported": (78, 102),
    },
}


def function(name, declaration, body, adapted=""):
    return Member((f"{ERROR}::{name}",), f"public {declaration}", body, adapted)


def trait(identifier, owner, declaration, body, adapted="", instance=""):
    return Member((identifier,), f"public {declaration}", body, adapted, owner, instance)


FROM = "core::convert::From::from"
MEMBERS = {
    "ErrorKind": [
        trait("core::cmp::PartialEq::eq", KIND, "boolean eq(ErrorKind other)", "return this == other;"),
        trait("core::cmp::Ord::cmp", KIND, "Ordering cmp(ErrorKind other)",
              "int order = compareTo(other);\n        return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;"),
    ],
    "IoError": [
        function("new", "<E> IoError(ErrorKind kind, E error)", "this(Objects.requireNonNull(kind), 0, Objects.requireNonNull(error));", OBJECT),
        function("other", "static <E> IoError other(E error)", "return new IoError(ErrorKind.Other, error);", OBJECT),
        function("from_raw_os_error", "static IoError fromRawOsError(int code)", "return new IoError(null, code, null);", CODE),
        function("raw_os_error", "Option<Integer> rawOsError()", "return kind == null ? Option.some(code) : Option.none();", CODE),
        function("kind", "ErrorKind kind()", "return kind == null ? kindOf(code) : kind;"),
        function("get_ref", "Option<Object> getRef()", "return Option.fromNullable(error);", OBJECT),
        function("get_mut", "Option<Object> getMut()", "return Option.fromNullable(error);", OBJECT),
        function("into_inner", "Option<Object> intoInner()", "return Option.fromNullable(error);", OBJECT),
        function("downcast", "<E> Result<E, IoError> downcast(Class<E> type)",
                 "return type.isInstance(error) ? Result.ok(type.cast(error)) : Result.err(this);",
                 "the class is the type argument, and an instance of it is an error of that type"),
        trait("core::error::Error::source", ERROR, "Option<Object> source()",
              "if (error instanceof IoError held) return held.source();\n"
              "        return error instanceof Throwable thrown ? Option.fromNullable(thrown.getCause()) : Option.none();",
              "the source of the error inside; only an IoError and a Throwable, whose cause it is, can have one"),
        trait(FROM, ERROR, "static IoError from(ErrorKind kind)", "return new IoError(Objects.requireNonNull(kind), 0, null);", instance="From<ErrorKind>"),
        trait(FROM, ERROR, "static IoError fromTryReserveError(TryReserveError error)", "Objects.requireNonNull(error);\n        return from(ErrorKind.OutOfMemory);",
              "named after its argument, as from takes a kind", "From<alloc::collections::TryReserveError>"),
        trait(FROM, ERROR, "static IoError fromNulError(NulError error)", "Objects.requireNonNull(error);\n        return simple(ErrorKind.InvalidInput, \"data provided contains a nul byte\");",
              "named after its argument, as from takes a kind", "From<NulError>"),
    ],
}


def body(name):
    return "".join(member.java() for member in MEMBERS[name]).rstrip("\n")


def constant(name, text):
    if name in UNSTABLE:
        return f'    /** Has no name in stable Rust, where only {{@link IoError#kind}} gives it. Native code cannot name it either. */\n    {name}("{text}")'
    return f'    /** {{@code {KIND}::{name}}}. */\n    @Rust("#{name}")\n    {name}("{text}")'


def decoder(system):
    arms = "".join(f"            case {', '.join(map(str, codes))} -> ErrorKind.{kind};\n" for kind, codes in CODES[system].items())
    return f"""    private static ErrorKind {system.lower()}(int code) {{
        return switch (code) {{
{arms}            default -> ErrorKind.Uncategorized;
        }};
    }}
"""


def classes(items):
    def tag(java, *traits, **more):
        return families.rust_tag([TYPES[java]] + families.impl_ids(items, TYPES[java], traits, required=traits), **more)

    return {
        "ErrorKind": HEAD + f"""import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {KIND}}}: what went wrong in an {{@link IoError}}. The constants are in Rust's declaration order.
 * Rust may add kinds, so a switch should have a default.
 */
{tag("ErrorKind", "core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord", "core::hash::Hash", "core::fmt::Debug", "core::fmt::Display")}
public enum ErrorKind {{
{(","+chr(10)).join(constant(name, text) for name, text in KINDS)};

    private final String text;

    ErrorKind(String text) {{
        this.text = text;
    }}

    /** The position of the variant in Rust's declaration, from 0. Not a Rust function: Java's ordinal. */
    public int variant() {{
        return ordinal();
    }}

{body("ErrorKind")}

    /** The text of the kind, as Rust's {{@code Display}}; {{@link #name}} is that of its {{@code Debug}}. */
    @Override public String toString() {{
        return text;
    }}
}}
""",
        "IoError": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;
import java.util.Objects;

/**
 * Rust's {{@code {ERROR}}}: why something with a file, the network or a thread failed. It is a code of the system, a kind alone, or
 * a kind with an error of the program, which may be a String. As in Rust it is a value in a Result, not something thrown.
 */
{tag("IoError", "core::error::Error", "core::fmt::Display", adapted="toString of a code of the system has the text of its kind, not that of the system", missing={"#last_os_error": "plain Java cannot read the last code of the system"})}
public final class IoError {{
    private static final String SYSTEM = System.getProperty("os.name");

    private final ErrorKind kind;       // null: a code of the system
    private final int code;
    private final Object error;         // null: none
    private final String message;       // null: none; a message of the library itself, which is no error inside

    private IoError(ErrorKind kind, int code, Object error) {{
        this(kind, code, error, null);
    }}

    private IoError(ErrorKind kind, int code, Object error, String message) {{
        this.kind = kind;
        this.code = code;
        this.error = error;
        this.message = message;
    }}

    /** An error of the library itself: a kind with a fixed message, as Rust's internal {{@code const_error!}} makes it. Not a Rust function. */
    public static IoError simple(ErrorKind kind, String message) {{
        return new IoError(kind, 0, null, message);
    }}

    /** The kind of a code of the system this runs on, as Rust's {{@code decode_error_kind}}. */
    private static ErrorKind kindOf(int code) {{
        return SYSTEM.startsWith("Windows") ? windows(code) : SYSTEM.startsWith("Linux") ? linux(code) : macos(code);
    }}

{chr(10).join(decoder(system) for system in CODES)}
{body("IoError")}

    /** The message, as Rust's {{@code Display}}; that of a code of the system has the text of its kind, not that of the system. */
    @Override public String toString() {{
        return error != null ? error.toString() : message != null ? message : kind != null ? kind.toString() : kindOf(code) + " (os error " + code + ")";
    }}
}}
""",
    }


# ---- native forms ------------------------------------------------------------------------------------------

def native_rows():
    rows = []
    payload = ["E: Into<std::boxed::Box<dyn core::error::Error + Send + Sync>>"]

    def add(java, name, inputs, result, code, receiver=False, generics=(), fallible=False):
        rust = f"__rjc_{java.lower()}_{name.lower().strip('<>')}"
        rows.append(families.Row(f"dev.rjc.rust.{java}", name, len(inputs) - receiver, receiver, fallible, rust,
                                 families.wrapper(rust, list(generics), inputs, result, code, fallible), not inputs[0].startswith("a0: &")))

    for name in STABLE:
        rust = f"__rjc_errorkind_{name.lower()}"
        rows.append(families.Row("dev.rjc.rust.ErrorKind", name, -1, False, False, rust, families.wrapper(rust, [], [], KIND, f"{KIND}::{name}", False)))
    add("ErrorKind", "variant", [f"a0: {KIND}"], "i32", "a0 as i32", True)
    add("ErrorKind", "eq", [f"a0: {KIND}", f"a1: {KIND}"], "bool", "a0 == a1", True)
    add("ErrorKind", "cmp", [f"a0: {KIND}", f"a1: {KIND}"], "core::cmp::Ordering", "core::cmp::Ord::cmp(&a0, &a1)", True)
    add("IoError", "<init>", [f"a0: {KIND}", "a1: E"], ERROR, f"{ERROR}::new(a0, a1)", generics=payload, fallible=True)
    add("IoError", "other", ["a0: E"], ERROR, f"{ERROR}::other(a0)", generics=payload, fallible=True)
    add("IoError", "fromRawOsError", ["a0: i32"], ERROR, f"{ERROR}::from_raw_os_error(a0)")
    add("IoError", "rawOsError", [f"a0: &{ERROR}"], "Option<i32>", "a0.raw_os_error()", True)
    add("IoError", "kind", [f"a0: &{ERROR}"], KIND, "a0.kind()", True)
    add("IoError", "downcast", [f"a0: {ERROR}", "_a1: core::marker::PhantomData<E>"], f"core::result::Result<E, {ERROR}>", "a0.downcast::<E>()", True,
        ["E: core::error::Error + Send + Sync + 'static"])
    add("IoError", "from", [f"a0: {KIND}"], ERROR, f"{ERROR}::from(a0)")
    add("IoError", "fromTryReserveError", ["a0: std::collections::TryReserveError"], ERROR, f"{ERROR}::from(a0)")
    add("IoError", "fromNulError", ["a0: std::ffi::NulError"], ERROR, f"{ERROR}::from(a0)")
    return rows


NATIVE_TYPES = (("dev.rjc.rust.ErrorKind", (KIND, f"{KIND}::NotFound", "copy")), ("dev.rjc.rust.IoError", (ERROR, "<assigned before use>", "owned")))


# ---- tests ---------------------------------------------------------------------------------------------------

SEEN = "let seen = |e: &Error| format!(\"{e} {:?} {:?} {:?} {:?}\", e.kind(), e.raw_os_error(), e.get_ref(), std::error::Error::source(e).map(|s| s.to_string()));"


def cases():
    found = []

    def add(item, label, rust, java):
        found.append(Case(item, label, rust, java))

    for name in STABLE:
        add(f"{KIND}::{name}", "text and order", f"let k = ErrorKind::{name}; format!(\"{{k}} {{k:?}} {{}} {{:?}}\", k as i32, k.cmp(&ErrorKind::TimedOut))",
            f"var k = ErrorKind.{name}; return k + \" \" + k.name() + \" \" + k.variant() + \" \" + k.cmp(ErrorKind.TimedOut);")
        add(FROM, f"of {name}", f"let e = Error::from(ErrorKind::{name}); seen(&e)", f"return seen(IoError.from(ErrorKind.{name}));")
    add("core::cmp::PartialEq::eq", "kinds", "format!(\"{} {}\", ErrorKind::Other == ErrorKind::Other, ErrorKind::Other == ErrorKind::NotFound)",
        "return ErrorKind.Other.eq(ErrorKind.Other) + \" \" + ErrorKind.Other.eq(ErrorKind.NotFound);")
    add("core::cmp::Ord::cmp", "in a Box", "format!(\"{:?} {}\", Box::new(ErrorKind::Other).cmp(&Box::new(ErrorKind::NotFound)), Box::new(ErrorKind::Other) == Box::new(ErrorKind::Other))",
        "return new Box<>(ErrorKind.Other).cmp(new Box<>(ErrorKind.NotFound)) + \" \" + new Box<>(ErrorKind.Other).eq(new Box<>(ErrorKind.Other));")
    add(FROM, "a failed reservation", "let e = Error::from(Vec::<i32>::new().try_reserve(usize::MAX).unwrap_err()); seen(&e)",
        "return seen(IoError.fromTryReserveError(new VecI32().tryReserve(-1).unwrapErr()));")
    # Rust's private StringError prints as its text, as Java's String does here.
    add(f"{ERROR}::new", "a text", "seen(&Error::new(ErrorKind::InvalidData, \"no header\"))", "return seen(new IoError(ErrorKind.InvalidData, \"no header\"));")
    add(f"{ERROR}::new", "an empty text", "seen(&Error::new(ErrorKind::NotFound, \"\"))", "return seen(new IoError(ErrorKind.NotFound, \"\"));")
    add(f"{ERROR}::other", "a text", "seen(&Error::other(\"oh no!\"))", "return seen(IoError.other(\"oh no!\"));")
    add(f"{ERROR}::other", "an error of the library", "let e = Error::other(\"x\".parse::<i32>().unwrap_err()); format!(\"{e} {:?} {}\", e.kind(), e.get_ref().unwrap())",
        "var e = IoError.other(I32.fromStr(\"x\").unwrapErr()); return e + \" \" + e.kind().name() + \" \" + e.getRef().unwrap();")
    add(f"{ERROR}::other", "an error in an error", "let e = Error::other(Error::new(ErrorKind::TimedOut, \"late\")); format!(\"{e} {:?} {:?} {}\", e.kind(), e.raw_os_error(), e.get_ref().unwrap())",
        "var e = IoError.other(new IoError(ErrorKind.TimedOut, \"late\")); return e + \" \" + e.kind().name() + \" \" + d(e.rawOsError()) + \" \" + e.getRef().unwrap();")
    add("core::error::Error::source", "with a cause", "#[derive(Debug)] struct Own(Error); impl std::fmt::Display for Own { fn fmt(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result { f.write_str(\"own\") } } "
        "impl std::error::Error for Own { fn source(&self) -> Option<&(dyn std::error::Error + 'static)> { Some(&self.0) } } let e = Error::other(Error::other(Own(Error::other(\"deep\")))); "
        "format!(\"{e} {}\", std::error::Error::source(&e).unwrap())",
        "var e = IoError.other(IoError.other(new Own(IoError.other(\"deep\")))); return e + \" \" + ((Deep) e.source().unwrap()).error;")
    for item, what, rust, java in (("get_mut", "changed through it", "if let Some(inner) = e.get_mut() { inner.downcast_mut::<Count>().unwrap().0 += 1; }", "((Count) e.getMut().unwrap()).number++;"),):
        add(f"{ERROR}::{item}", what, f"let mut e = Error::other(Count(1)); {rust} format!(\"{{e}} {{}}\", Error::from(ErrorKind::Other).get_mut().is_none())",
            f"var e = IoError.other(new Count(1)); {java} return e + \" \" + IoError.from(ErrorKind.Other).getMut().isNone();")
    add(f"{ERROR}::into_inner", "each form", "format!(\"{:?} {:?} {:?}\", Error::other(\"a\").into_inner(), Error::from(ErrorKind::Other).into_inner(), Error::from_raw_os_error(2).into_inner())",
        "return d(IoError.other(\"a\").intoInner()) + \" \" + d(IoError.from(ErrorKind.Other).intoInner()) + \" \" + d(IoError.fromRawOsError(2).intoInner());")
    add(f"{ERROR}::downcast", "the type inside", "Error::new(ErrorKind::NotFound, Count(3)).downcast::<Count>().unwrap().to_string()",
        "return new IoError(ErrorKind.NotFound, new Count(3)).downcast(Count.class).unwrap().toString();")
    add(f"{ERROR}::downcast", "another type", "let e = Error::new(ErrorKind::NotFound, Count(3)).downcast::<std::num::ParseIntError>().unwrap_err(); format!(\"{e} {:?}\", e.kind())",
        "var e = new IoError(ErrorKind.NotFound, new Count(3)).downcast(ParseIntError.class).unwrapErr(); return e + \" \" + e.kind().name();")
    add(f"{ERROR}::downcast", "nothing inside", "let e = Error::from_raw_os_error(2).downcast::<Count>().unwrap_err(); format!(\"{:?}\", e.raw_os_error())",
        "return d(IoError.fromRawOsError(2).downcast(Count.class).unwrapErr().rawOsError());")
    for code in (0, 2, -1, 2147483647, -2147483648):
        add(f"{ERROR}::raw_os_error", str(code), f"let e = Error::from_raw_os_error({code}); format!(\"{{:?}} {{}}\", e.raw_os_error(), e.get_ref().is_none())",
            f"var e = IoError.fromRawOsError({code}); return d(e.rawOsError()) + \" \" + e.getRef().isNone();")
    add(f"{ERROR}::kind", "the codes of the system", "(-20..70000).map(|c| (c, Error::from_raw_os_error(c).kind())).filter(|(_, k)| format!(\"{k:?}\") != \"Uncategorized\").map(|(c, k)| format!(\"{c}:{k:?}\")).collect::<Vec<_>>().join(\" \")",
        "var all = new java.util.ArrayList<String>(); for (int c = -20; c < 70000; c++) { var k = IoError.fromRawOsError(c).kind(); if (k != ErrorKind.Uncategorized) all.add(c + \":\" + k.name()); } return String.join(\" \", all);")
    add(f"{ERROR}::kind", "an unknown code", "format!(\"{:?} {}\", Error::from_raw_os_error(-1).kind(), Error::from_raw_os_error(-1).kind())",
        "return IoError.fromRawOsError(-1).kind().name() + \" \" + IoError.fromRawOsError(-1).kind();")
    return [Case(case.item, case.label, f"{SEEN} {case.rust}" if "seen(" in case.rust else case.rust, case.java) for case in found]


HELPERS = """
    private static String seen(IoError error) {
        return error + " " + error.kind().name() + " " + d(error.rawOsError()) + " " + d(error.getRef()) + " " + d(error.source());
    }

    private static final class Count {
        int number;

        Count(int number) {
            this.number = number;
        }

        @Override public String toString() {
            return "count " + number;
        }
    }

    private static final class Deep extends Exception {
        final IoError error;

        Deep(IoError error) {
            this.error = error;
        }
    }

    private static final class Own extends Exception {
        Own(IoError error) {
            super(new Deep(error));
        }

        @Override public String toString() {
            return "own";
        }
    }

    /** The text of a code has the kind's words here; Rust asks the system for its own. */
    @org.junit.jupiter.api.Test void textOfACode() {
        assertEquals("entity not found (os error 2)", IoError.fromRawOsError(2).toString());
        assertEquals("uncategorized error (os error -1)", IoError.fromRawOsError(-1).toString());
        org.junit.jupiter.api.Assertions.assertThrows(NullPointerException.class, () -> IoError.other(null));
    }
"""
TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs std::io's Error and ErrorKind (tools/generators/generate_io.py).", java_helpers=HELPERS, system="Windows",
                             rust_prelude="""use std::io::{Error, ErrorKind};

#[derive(Debug)]
struct Count(i32);

impl std::fmt::Display for Count {
    fn fmt(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
        write!(f, "count {}", self.0)
    }
}

impl std::error::Error for Count {}

""")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for members in MEMBERS.values() for member in members]
        generate_cases.check_usable(items, everything)
        declared = [name for name, _, _ in families.variants(KIND, items)]
        if declared != [name for name, _ in KINDS if name != "Uncategorized"]:        # which is hidden in Rust's documentation
            raise ValueError(f"{KIND} has other variants than tools/generators/generate_io.py: {declared}")
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in classes(items).items()}}
        self.rust_types = dict(TYPES)
        self.count = self.rules = len(everything)
        self.classes = len(TYPES)
        self.rows, self.types = native_rows(), NATIVE_TYPES

    def rust_program(self):
        return TABLE.rust_programs()
