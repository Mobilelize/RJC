"""Generate std::env: the variables of the environment, the lists of paths in them, the directories of the process and its constants.

Source, rust-src 1.94.1: std/src/env.rs, std/src/sys/env_consts.rs and std/src/sys/pal/{windows,unix}/os.rs.

The arguments are those of the JVM, which Java does not tell in full (on Windows not at all), and the current directory of a Java
program never changes: those functions have no form, for the reasons in the class comment. current_exe is the JVM's program, which
Java 9 and later tell. set_var and remove_var are unsafe in Rust.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case
from generate_forms import AS_OS, Forms, result
from generate_path_cases import java_text, rust_text
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustEnvTest.java")
VECTORS = families.VECTORS.with_name("rust-env.tsv")
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
ENV = Forms("std::env::", {"SplitPaths": "SplitPaths", "JoinPathsError": "JoinPathsError", "Vars": "Vars", "VarsOs": "VarsOs", "VarError": "VarError"})
MODULE = Forms("std::env::", {"Env": "Env"})
NAMED = "S: AsRef<std::ffi::OsStr>"
OS, BUF, PB = "std::ffi::OsString", "std::env::", "std::path::PathBuf"


def members():
    def add(name, *arguments, **more):
        MODULE.add("Env", f"std::env::{name}", *arguments, **more)

    also = [("OsStr key", "key.text()")]
    add("var", "static Result<RustString, VarError> var(String key)", """var found = varOs(key);
        if (found.isNone()) return Result.err(VarError.NotPresent);
        var text = found.unwrap().intoString();
        return text.isOk() ? Result.ok(text.unwrap()) : Result.err(VarError.notUnicode(text.unwrapErr()));""",
        (["a0: S"], "core::result::Result<String, std::env::VarError>", "std::env::var(a0)"), generics=[NAMED], adapted=AS_OS, overloads=also)
    add("var_os", "static Option<OsString> varOs(String key)", """String value = key.isEmpty() || key.indexOf('=') >= 0 || key.indexOf(0) >= 0 ? null : System.getenv(key);
        return value == null ? Option.none() : Option.some(OsString.from(value));""", (["a0: S"], f"Option<{OS}>", "std::env::var_os(a0)"), generics=[NAMED], adapted=AS_OS, overloads=also)
    add("vars", "static Vars vars()", "return new Vars(varsOs());", ([], "std::env::Vars", "std::env::vars()"))
    add("vars_os", "static VarsOs varsOs()", "return new VarsOs(System.getenv().entrySet().iterator());", ([], "std::env::VarsOs", "std::env::vars_os()"))
    add("split_paths", "static SplitPaths splitPaths(String unparsed)", "return new SplitPaths(unparsed);", (["a0: &'a S"], "std::env::SplitPaths<'a>", "std::env::split_paths(a0)"),
        generics=["'a", f"{NAMED} + ?Sized"], adapted=AS_OS, overloads=[("OsStr unparsed", "unparsed.text()")])
    add("join_paths", "static <T, S extends Iterator<T, S>> Result<OsString, JoinPathsError> joinPaths(IntoIterator<T, S> paths)", """var joined = new OsString();
        S all = paths.intoIter();
        boolean first = true;
        for (Option<T> next = all.next(); next.isSome(); next = all.next()) {
            if (!first) joined.push(SEPARATOR);
            first = false;
            String path = OsText.of(next.unwrap());
            if (path.contains(WINDOWS ? "\\"" : SEPARATOR)) return Result.err(new JoinPathsError());
            joined.push(path.contains(SEPARATOR) ? '"' + path + '"' : path);
        }
        // Rust makes the text at once.
        joined.shrinkToFit();
        return Result.ok(joined);""", (["a0: I"], f"core::result::Result<{OS}, std::env::JoinPathsError>", "std::env::join_paths(a0)"), generics=["T: AsRef<std::ffi::OsStr>", "I: IntoIterator<Item = T>"],
        adapted="an item is a Path, PathBuf, OsStr, OsString, RustString or String, which are AsRef<OsStr> in Rust", moves=True)
    add("current_dir", "static Result<PathBuf, IoError> currentDir()", "return Result.ok(PathBuf.from(AbsolutePath.currentDirectory()));", ([], result(PB), "std::env::current_dir()"))
    add("current_exe", "static Result<PathBuf, IoError> currentExe()", """var program = Launch.program();
        return program.isPresent() ? Result.ok(PathBuf.from(program.get())) : Result.err(new IoError(ErrorKind.Unsupported, "the JVM does not tell which program it runs"));""",
        ([], result(PB), "std::env::current_exe()"), adapted="the program is the JVM's, java with its path; Java 8 does not tell it, and then it is an error")
    add("home_dir", "static Option<PathBuf> homeDir()", """var own = varOs(WINDOWS ? "USERPROFILE" : "HOME");
        String home = own.isSome() && !own.unwrap().asOsStr().isEmpty() ? own.unwrap().asOsStr().text() : System.getProperty("user.home");
        return home == null || home.isEmpty() ? Option.none() : Option.some(PathBuf.from(home));""", ([], f"Option<{PB}>", "std::env::home_dir()"))
    add("temp_dir", "static PathBuf tempDir()", """if (WINDOWS || System.getProperty("os.name", "").startsWith("Mac")) return PathBuf.from(System.getProperty("java.io.tmpdir"));
        var set = varOs("TMPDIR");
        return PathBuf.from(set.isSome() ? set.unwrap().asOsStr().text() : "/tmp");""", ([], PB, "std::env::temp_dir()"))

    item = "core::iter::Iterator::next"
    for java, rust, kind, body in (("SplitPaths", "SplitPaths", "PathBuf", """boolean due = more;
        more = false;
        var part = new StringBuilder();
        boolean quoted = false;
        while (at < text.length()) {
            char unit = text.charAt(at++);
            if (unit == '"' && Env.WINDOWS) {
                quoted = !quoted;
            } else if (unit == Env.SEPARATOR.charAt(0) && !quoted) {
                more = true;
                break;
            } else {
                part.append(unit);
            }
        }
        return !due && part.length() == 0 ? Option.none() : Option.some(PathBuf.from(part.toString()));"""),
                                   ("VarsOs", "VarsOs", "Tuple2<OsString, OsString>", """if (!entries.hasNext()) return Option.none();
        var entry = entries.next();
        return Option.some(new Tuple2<>(OsString.from(entry.getKey()), OsString.from(entry.getValue())));"""),
                                   ("Vars", "Vars", "Tuple2<RustString, RustString>", "return inner.next().map(pair -> new Tuple2<>(pair._0().intoString().unwrap(), pair._1().intoString().unwrap()));")):
        ENV.add(java, item, f"Option<{kind}> next()", body, part=f"std::env::{rust}", visibility="@Override public ")
        ENV.rows.append(families.Row(f"dev.rjc.rust.{java}", "next", 0, True, True, "__rjc_str_iter_next", "", False))
    ENV.add("VarError", "core::cmp::PartialEq::eq", "boolean eq(VarError other)", "return equals(other);", (["a0: &std::env::VarError", "a1: &std::env::VarError"], "bool", "a0 == a1"), fallible=False)


members()
CONSTANTS = (("ARCH", 'arch(System.getProperty("os.arch", ""))', "the processor, as {@code x86_64}"), ("FAMILY", 'WINDOWS ? "windows" : "unix"', "the family of the system"),
             ("OS", 'WINDOWS ? "windows" : MAC ? "macos" : "linux"', "the system"), ("DLL_PREFIX", 'WINDOWS ? "" : "lib"', "what the name of a library starts with"),
             ("DLL_SUFFIX", 'WINDOWS ? ".dll" : MAC ? ".dylib" : ".so"', "what the name of a library ends with"), ("DLL_EXTENSION", 'WINDOWS ? "dll" : MAC ? "dylib" : "so"', "that without its dot"),
             ("EXE_SUFFIX", 'WINDOWS ? ".exe" : ""', "what the name of a program ends with"), ("EXE_EXTENSION", 'WINDOWS ? "exe" : ""', "that without its dot"))


def classes(items):
    def tag(java, *traits, **more):
        rust = ENV.rust(java)
        return families.rust_tag([rust] + families.impl_ids(items, rust, traits, required=traits), **more)

    def walk(java, kind, about, fields):
        return HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/** Rust's {{@code {ENV.rust(java)}}}: {about} */
{tag(java, "core::iter::Iterator", adapted="Java has no associated type: the item type is the first type argument of Iterator")}
public final class {java} implements Iterator<{kind}, {java}> {{
{fields}
{ENV.body(java)}
}}
"""

    constants = "".join(f'    /** {{@code std::env::consts::{name}}}: {about}. */\n    @Rust("std::env::consts::{name}")\n    public static final String {name} = {value};\n\n' for name, value, about in CONSTANTS)
    return {
        "Env": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.AbsolutePath;
import dev.rjc.runtime.support.OsText;
import dev.rjc.runtime.support.process.Launch;
import dev.rjc.upstream.Rust;

/**
 * The functions and constants of Rust's module {{@code std::env}}. The environment is as it was when the JVM started, and so is the
 * current directory, as Java has them.
 *
 * <p>{{@code args}} and {{@code args_os}} have no form: Rust's are the JVM's command line, which Java does not tell (on Windows
 * {{@code ProcessHandle}} gives no arguments, and {{@code sun.java.command}} loses quotes); take the arguments from {{@code main}}.
 * {{@code current_exe}} is the JVM's program, {{@code java}}. {{@code set_current_dir}} has none because Java's files would not follow it, and
 * {{@code set_var}} and {{@code remove_var}} are unsafe in Rust.
 */
public final class Env {{
    static final boolean WINDOWS = System.getProperty("os.name", "").startsWith("Windows");
    private static final boolean MAC = System.getProperty("os.name", "").startsWith("Mac");
    static final String SEPARATOR = WINDOWS ? ";" : ":";

{constants}    private Env() {{}}

    private static String arch(String name) {{
        return name.equals("amd64") || name.equals("x86_64") ? "x86_64" : name.equals("arm64") ? "aarch64" : name.matches("i[3-6]86|x86") ? "x86" : name;
    }}

{MODULE.body("Env")}
}}
""",
        "SplitPaths": walk("SplitPaths", "PathBuf", "the paths in a text such as {@code PATH}, which {@link Env#splitPaths} gives.",
                           "    private final String text;\n    private int at;\n    private boolean more = true;\n\n    SplitPaths(String text) {\n        this.text = java.util.Objects.requireNonNull(text);\n    }\n"),
        "VarsOs": walk("VarsOs", "Tuple2<OsString, OsString>", "the variables of the environment, which {@link Env#varsOs} gives. Their order is that of Java, not of the system.",
                       "    private final java.util.Iterator<java.util.Map.Entry<String, String>> entries;\n\n    VarsOs(java.util.Iterator<java.util.Map.Entry<String, String>> entries) {\n        this.entries = entries;\n    }\n"),
        "Vars": walk("Vars", "Tuple2<RustString, RustString>", "the variables of the environment as texts, which {@link Env#vars} gives; one that is no Unicode is a {@link Panic}.",
                     "    private final VarsOs inner;\n\n    Vars(VarsOs inner) {\n        this.inner = inner;\n    }\n"),
        "JoinPathsError": HEAD + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code std::env::JoinPathsError}}: a path has the character that stands between two of them. */
{tag("JoinPathsError", "core::fmt::Display")}
public final class JoinPathsError {{
    JoinPathsError() {{}}

    /** As Rust's {{@code Display}} prints it. */
    @Override public String toString() {{
        return Env.WINDOWS ? "path segment contains `\\"`" : "path segment contains separator `:`";
    }}
}}
""",
        "VarError": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/** Rust's {{@code std::env::VarError}}: why {{@link Env#var}} has no text. */
{tag("VarError", "core::cmp::PartialEq", "core::cmp::Eq", "core::fmt::Display")}
public final class VarError {{
    /** The variable is not set. */
    @Rust("std::env::VarError::NotPresent")
    public static final VarError NotPresent = new VarError(null);

    private final OsString value;

    private VarError(OsString value) {{
        this.value = value;
    }}

    static VarError notUnicode(OsString value) {{
        return new VarError(value);
    }}

    /** The value in Rust's variant {{@code NotUnicode}}, if it is that one. Not a Rust function. */
    public Option<OsString> notUnicode() {{
        return value == null ? Option.none() : Option.some(value);
    }}

{ENV.body("VarError")}

    @Override public boolean equals(Object other) {{
        return other instanceof VarError && java.util.Objects.equals(((VarError) other).value, value);
    }}

    @Override public int hashCode() {{
        return java.util.Objects.hashCode(value);
    }}

    /** As Rust's {{@code Display}} prints it. */
    @Override public String toString() {{
        return value == null ? "environment variable not found" : "environment variable was not valid unicode: \\"" + value + '"';
    }}
}}
""",
    }


# ---- native forms ------------------------------------------------------------------------------------------

LATER = "<assigned before use>"
NATIVE_TYPES = tuple((f"dev.rjc.rust.{java}", (f"std::env::{rust}", initial, "owned")) for java, rust, initial in (
    ("SplitPaths", "SplitPaths<'_>", 'std::env::split_paths("")'), ("VarsOs", "VarsOs", LATER), ("Vars", "Vars", LATER), ("JoinPathsError", "JoinPathsError", LATER), ("VarError", "VarError", "std::env::VarError::NotPresent")))
# PathBuf is the item of SplitPaths.
ITEMS = (PB, OS)
for constant, *_ in CONSTANTS:
    MODULE.row("Env", constant, [], "&'static str", f"std::env::consts::{constant}", -1, False, fallible=False)
ENV.row("VarError", "NotPresent", [], "std::env::VarError", "std::env::VarError::NotPresent", -1, False, fallible=False)


# ---- tests ---------------------------------------------------------------------------------------------------

LISTS = ("", ";", "a", "a;b", ";a;;b;", "\"a;b\";c", "a\"b\"c;d", "\"a", "\"\"", "C:\\x y;D:/z;", "\u00e9;\U0001f600")
JOINS = (("",), ("a",), ("a", "b"), ("a;b", "c"), ("a\"b",), ("", ""), ("a", "", "C:\\x y"), ("a", "b\"", "c"))
RUST_PRELUDE = "use std::env;\nuse std::path::{Path, PathBuf};\nuse std::ffi::OsString;\n\nfn all(i: env::SplitPaths) -> String { i.map(|p| format!(\"[{}]\", p.display())).collect() }\n\n"
HELPERS = """
    private static String all(SplitPaths i) {
        var out = new StringBuilder();
        for (var p = i.next(); p.isSome(); p = i.next()) out.append('[').append(p.unwrap()).append(']');
        return out.toString();
    }
"""


def cases():
    found = []

    def add(item, label, rust, java):
        found.append(Case(item if "::" in item else f"std::env::{item}", label, rust, java))

    for index, text in enumerate(LISTS):
        add("split_paths", f"Windows {index}", f"all(env::split_paths({rust_text(text)}))", f"return all(Env.splitPaths({java_text(text)}));")
        add("join_paths", f"Windows split {index}", f"match env::join_paths(env::split_paths({rust_text(text)}).map(|p| p.join(\"x\"))) {{ Ok(s) => format!(\"{{}} {{}}\", s.display(), s.capacity() >= s.len()), Err(e) => e.to_string() }}",
            f"var s = Env.joinPaths(Env.splitPaths({java_text(text)}).map(p -> p.asPath().join(\"x\"))); return s.isOk() ? s.unwrap() + \" \" + (s.unwrap().capacity() >= s.unwrap().asOsStr().len()) : s.unwrapErr().toString();")
    for index, parts in enumerate(JOINS):
        # A text without quotes splits at a byte that no case has.
        joined = "\u0001".join(parts)
        add("join_paths", f"Windows {index}", f"match env::join_paths({rust_text(joined)}.split('\\u{{1}}')) {{ Ok(s) => format!(\"[{{}}]\", s.display()), Err(e) => e.to_string() }}",
            f"var s = Env.joinPaths(Str.split({java_text(joined)}, \"\\u0001\")); return s.isOk() ? \"[\" + s.unwrap() + \"]\" : s.unwrapErr().toString();")
    for name in ("RJC_IS_NOT_SET", "", "a=b", "a\0b"):
        label = {"": "an empty name", "a\0b": "a NUL"}.get(name, name)
        add("var", label, f"let e = env::var({rust_text(name)}).unwrap_err(); format!(\"{{e}} {{}}\", e == env::VarError::NotPresent)", f"var e = Env.var({java_text(name)}).unwrapErr(); return e + \" \" + e.eq(VarError.NotPresent);")
        add("var_os", label, f"env::var_os({rust_text(name)}).is_none().to_string()", f"return String.valueOf(Env.varOs({java_text(name)}).isNone());")
    add("var", "Windows any case", "format!(\"{} {}\", env::var(\"path\").unwrap() == env::var(\"PATH\").unwrap(), env::var(\"PATH\").unwrap().is_empty())",
        "return Env.var(\"path\").unwrap().asStr().equals(Env.var(\"PATH\").unwrap().asStr()) + \" \" + Env.var(\"PATH\").unwrap().isEmpty();")
    add("vars", "has PATH", "let n = env::vars().filter(|(k, v)| k.eq_ignore_ascii_case(\"path\") && *v == env::var(\"PATH\").unwrap()).count(); format!(\"{n} {}\", env::vars_os().count() == env::vars().count())",
        "var all = Env.vars(); int n = 0, m = 0, o = 0; for (var v = all.next(); v.isSome(); v = all.next()) { m++; if (v.unwrap()._0().asStr().equalsIgnoreCase(\"path\") && v.unwrap()._1().asStr().equals(Env.var(\"PATH\").unwrap().asStr())) n++; } "
        "var os = Env.varsOs(); while (os.next().isSome()) o++; return n + \" \" + (m == o);")
    for name, rust, java in (("current_dir", "env::current_dir().unwrap()", "Env.currentDir().unwrap()"), ("home_dir", "env::home_dir().unwrap()", "Env.homeDir().unwrap()"), ("temp_dir", "env::temp_dir()", "Env.tempDir()")):
        add(name, "a directory", f"let d = {rust}; format!(\"{{}} {{}}\", d.is_absolute(), d.is_dir())", f"var d = {java}.asPath(); return d.isAbsolute() + \" \" + d.isDir();")
    # Rust's is this test's program, the JVM's java: both a file that ends in .exe. Java 8 does not tell it (an error, said in the class).
    add("current_exe", "Windows a program", "let p = env::current_exe().unwrap(); format!(\"{} {} {}\", p.is_absolute(), p.is_file(), p.display().to_string().ends_with(\".exe\"))",
        "var r = Env.currentExe(); if (r.isErr() && System.getProperty(\"java.specification.version\").equals(\"1.8\")) return r.unwrapErr().kind() == ErrorKind.Unsupported ? \"true true true\" : \"not unsupported\"; "
        "var p = r.unwrap().asPath(); return p.isAbsolute() + \" \" + p.isFile() + \" \" + p.toString().endsWith(\".exe\");")
    add("temp_dir", "Windows the end", "env::temp_dir().display().to_string().ends_with('\\\\').to_string()", "return String.valueOf(Env.tempDir().toString().endsWith(\"\\\\\"));")
    add("var_os", "Windows constants", "use env::consts::*; [FAMILY, OS, DLL_PREFIX, DLL_SUFFIX, DLL_EXTENSION, EXE_SUFFIX, EXE_EXTENSION].join(\" \")", "return String.join(\" \", Env.FAMILY, Env.OS, Env.DLL_PREFIX, Env.DLL_SUFFIX, Env.DLL_EXTENSION, Env.EXE_SUFFIX, Env.EXE_EXTENSION);")
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs std::env (tools/generators/generate_env.py).", rust_prelude=RUST_PRELUDE, java_helpers=HELPERS, parts=1, system="Windows")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = ENV.members + MODULE.members
        generate_cases.check_usable(items, everything)
        texts = classes(items)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in texts.items()}}
        self.rust_types = {**{java: ENV.rust(java) for java in ENV.types}, "Env": "std::env::Env"}
        self.count = self.rules = len(everything)
        self.classes = len(texts)
        self.rows, self.types = ENV.rows + MODULE.rows, NATIVE_TYPES

    def rust_program(self):
        return TABLE.rust_programs()
