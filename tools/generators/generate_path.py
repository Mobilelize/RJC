"""Generate the names and the paths of std::ffi and std::path: OsStr, OsString, Path, PathBuf, Component and the iterators.

Source, rust-src 1.94.1: std/src/ffi/os_str.rs, std/src/path.rs, std/src/sys/path/{windows,windows_prefix,unix}.rs and
alloc/src/wtf8/mod.rs.

Both classes of names hold a Java String. On Windows a name is UTF-16, half of a surrogate pair alone included, so that the
String holds every name; len() and the capacities count the bytes that Rust has for it (WTF-8). On Unix a name is bytes, and
one that is not UTF-8 has no Java String: plain Java cannot hold it either.

A path follows the rules of the system it is on, in Rust and here: C:\\a and \\\\server\\share are only known on Windows. The walk
over the components is runtime/support/PathParts.java, which takes the rules as a parameter, so that a test on one system
checks both.

The functions that take what is AsRef<Path> have a form for a String and one for a Path. Called by
tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_forms import AS_OS, AS_PATH, Forms, LOSSY, result
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustPathTest.java")
VECTORS = families.VECTORS.with_name("rust-path.tsv")
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
FFI = Forms("std::ffi::", {"OsStr": "OsStr", "OsString": "OsString"})
PATH = Forms("std::path::", {"Path": "Path", "PathBuf": "PathBuf", "Component": "Component", "Components": "Components", "PathIter": "Iter",
                             "Ancestors": "Ancestors", "Prefix": "Prefix", "PrefixComponent": "PrefixComponent", "StripPrefixError": "StripPrefixError"})
PATHS = Forms("std::path::", {"Paths": "Paths"})        # the functions of the module
ITEM = "Java has no associated type: the item type is the first type argument of Iterator"
NAMED = "the table of native functions knows a function by its name and parameter count: the parameter is in the name"
EQ, CMP, CLONE, FROM = "core::cmp::PartialEq::eq", "core::cmp::Ord::cmp", "core::clone::Clone::clone", "core::convert::From::from"
NEXT, BACK = "core::iter::Iterator::next", "core::iter::DoubleEndedIterator::next_back"
OS, BUF, P, PB = "&std::ffi::OsStr", "std::ffi::OsString", "&std::path::Path", "std::path::PathBuf"
RESERVED = "core::result::Result<(), std::collections::TryReserveError>"
ORDER = "return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;"
STORED = "{{ *text_store = {}; text_store.as_str() }}"
ORDERING = "core::cmp::Ordering"


def lent(kind):
    """The first parameter and the result have one lifetime."""
    return kind.replace("&", "&'a ", 1)


def os_str():
    add = FFI.add
    add("OsStr", "new", "OsStr(String s)", "text = Objects.requireNonNull(s);", (["a0: &'a S"], lent(OS), "std::ffi::OsStr::new(a0)"),
        generics=["'a", "S: AsRef<std::ffi::OsStr> + ?Sized"], fallible=False, adapted=AS_OS)
    FFI.plain("OsStr", """
    /** The text itself. On Windows it may hold half of a surrogate pair. Not a Rust function. */
    public String text() {
        return text;
    }
""")
    add("OsStr", "to_str", "Option<String> toStr()", "return OsText.unicode(text) ? Option.some(text) : Option.none();", ([f"a0: {OS}"], "Option<&str>", "a0.to_str()"), fallible=False)
    texts(FFI, "OsStr", OS)
    add("OsStr", "to_os_string", "OsString toOsString()", "return new OsString(new OsText(text));", ([f"a0: {OS}"], BUF, "a0.to_os_string()"))
    add("OsStr", "is_empty", "boolean isEmpty()", "return text.isEmpty();", ([f"a0: {OS}"], "bool", "a0.is_empty()"), fallible=False)
    add("OsStr", "len", "long len()", "return OsText.length(text);", ([f"a0: {OS}"], "i64", "a0.len() as i64"), fallible=False)
    add("OsStr", "as_encoded_bytes", "SliceU8 asEncodedBytes()", "return SliceU8.of(OsText.encode(text));", ([f"a0: {OS}"], "&[u8]", "a0.as_encoded_bytes()"), fallible=False)
    for name, java, upper in (("to_ascii_lowercase", "toAsciiLowercase", "false"), ("to_ascii_uppercase", "toAsciiUppercase", "true")):
        add("OsStr", name, f"OsString {java}()", f"return new OsString(new OsText(OsText.ascii(text, {upper})));", ([f"a0: {OS}"], BUF, f"a0.{name}()"))
    add("OsStr", "is_ascii", "boolean isAscii()", "return OsText.length(text) == text.length();", ([f"a0: {OS}"], "bool", "a0.is_ascii()"), fallible=False)
    add("OsStr", "eq_ignore_ascii_case", "boolean eqIgnoreAsciiCase(String other)", "return OsText.ascii(text, false).equals(OsText.ascii(other, false));",
        ([f"a0: {OS}", "a1: S"], "bool", "a0.eq_ignore_ascii_case(a1)"), generics=["S: AsRef<std::ffi::OsStr>"], fallible=False, adapted=AS_OS,
        overloads=[("OsStr other", "other.text()")])
    order(FFI, "OsStr", OS)
    buffer("OsString", FFI, BUF, "text")
    add("OsString", "as_os_str", "OsStr asOsStr()", "return new OsStr(text.text);", ([f"a0: &'a {BUF}"], lent(OS), "a0.as_os_str()"), generics=["'a"], fallible=False)
    add("OsString", "into_encoded_bytes", "VecU8 intoEncodedBytes()", "return SliceU8.of(OsText.encode(text.text)).toVec();", ([f"a0: {BUF}"], "Vec<u8>", "a0.into_encoded_bytes()"), moves=True, fallible=False)
    add("OsString", "into_string", "Result<RustString, OsString> intoString()",
        "if (!OsText.unicode(text.text)) return Result.err(this);\n        RustString made = RustString.withCapacity(text.capacity);\n        made.pushStr(text.text);\n        return Result.ok(made);",
        ([f"a0: {BUF}"], f"core::result::Result<String, {BUF}>", "a0.into_string()"), moves=True, fallible=False)
    add("OsString", "push", "void push(String s)", "text.push(s);", ([f"a0: &mut {BUF}", "a1: S"], "()", "a0.push(a1)"), generics=["S: AsRef<std::ffi::OsStr>"], adapted=AS_OS,
        overloads=[("OsStr s", "s.text()")])
    for name, java, upper in (("make_ascii_lowercase", "makeAsciiLowercase", "false"), ("make_ascii_uppercase", "makeAsciiUppercase", "true")):
        add("OsString", f"std::ffi::OsStr::{name}", f"void {java}()", f"text.text = OsText.ascii(text.text, {upper});", ([f"a0: &mut {BUF}"], "()", f"a0.{name}()"), fallible=False,
            adapted="an OsStr does not change in Java: the OsString that owns the text has the function, as by Rust's deref")
    add("OsString", FROM, "static OsString from(String s)", "return new OsString(new OsText(Objects.requireNonNull(s)));",
        (["a0: S"], BUF, f"{BUF}::from(&a0)"), generics=["S: AsRef<std::ffi::OsStr>"], adapted=AS_OS, instance="From<&T>", overloads=[("OsStr s", "s.text()")])
    add("OsString", FROM, "static OsString fromString(RustString s)", "return new OsString(new OsText(s.asStr(), s.capacity()));",
        (["a0: String"], BUF, f"{BUF}::from(a0)"), moves=True, fallible=False, adapted=NAMED, instance="From<String>")
    order(FFI, "OsString", f"&{BUF}")
    add("OsString", CLONE, "OsString clone()", "return new OsString(new OsText(text.text));", ([f"a0: &{BUF}"], BUF, "a0.clone()"))


def texts(forms, java, rust):
    """to_string_lossy and display, whose text native code keeps in a variable beside the call."""
    for name, java_name, adapted in (("to_string_lossy", "toStringLossy", LOSSY), ("display", "display", "Rust returns a value that prints the text; here it is the text")):
        forms.add(java, name, f"String {java_name}()", "return OsText.lossy(text);",
                  ([f"a0: {lent(rust)}", "text_store: &'a mut String"], "&'a str", STORED.format("a0.to_string_lossy().into_owned()")), generics=["'a"], adapted=adapted)


def order(forms, java, rust, start="", visibility="public "):
    """Equality and order of two values of one class."""
    two = [f"a0: {rust}", f"a1: {rust}"]
    forms.add(java, EQ, f"{start}boolean eq({java} other)", "return equals(other);", (two, "bool", "a0 == a1"), fallible=False, visibility=visibility)
    forms.add(java, CMP, f"{start}Ordering cmp({java} other)", f"int order = compareTo(other);\n        {ORDER}",
              (two, ORDERING, "core::cmp::Ord::cmp(a0, a1)" if rust.startswith("&") else "core::cmp::Ord::cmp(&a0, &a1)"), fallible=False, visibility=visibility)


def buffer(java, forms, rust, field):
    """The functions of a growable text."""
    add = forms.add
    add(java, "new", f"{java}()", 'this(new OsText("", 0));', ([], rust, f"{rust}::new()"), fallible=False)
    add(java, "with_capacity", f"static {java} withCapacity(long capacity)",
        f'OsText made = new OsText("", 0);\n        made.reserveExact(capacity);\n        return new {java}(made);', (["a0: i64"], rust, f"{rust}::with_capacity(a0 as usize)"))
    add(java, "capacity", "long capacity()", f"return {field}.capacity;", ([f"a0: &{rust}"], "i64", "a0.capacity() as i64"), fallible=False)
    add(java, "clear", "void clear()", f"{field}.cut(0);", ([f"a0: &mut {rust}"], "()", "a0.clear()"), fallible=False)
    for name, name_java in (("reserve", "reserve"), ("reserve_exact", "reserveExact")):
        add(java, name, f"void {name_java}(long additional)", f"{field}.{name_java}(additional);", ([f"a0: &mut {rust}", "a1: i64"], "()", f"a0.{name}(a1 as usize)"))
    for name, name_java, exact in (("try_reserve", "tryReserve", "false"), ("try_reserve_exact", "tryReserveExact", "true")):
        add(java, name, f"Result<Tuple0, TryReserveError> {name_java}(long additional)", f"return {field}.tryReserve(additional, {exact});",
            ([f"a0: &mut {rust}", "a1: i64"], RESERVED, f"a0.{name}(a1 as usize)"))
    add(java, "shrink_to_fit", "void shrinkToFit()", f"{field}.shrinkTo(0);", ([f"a0: &mut {rust}"], "()", "a0.shrink_to_fit()"))
    add(java, "shrink_to", "void shrinkTo(long minCapacity)", f"{field}.shrinkTo(minCapacity);", ([f"a0: &mut {rust}", "a1: i64"], "()", "a0.shrink_to(a1 as usize)"))


def path():
    add = PATH.add
    taken = ["S: AsRef<std::path::Path>"]
    named = ["S: AsRef<std::ffi::OsStr>"]

    def also(name):
        return [(f"Path {name}", f"{name}.text()")]

    def name_also(name):
        return [(f"OsStr {name}", f"{name}.text()")]

    add("Path", "new", "Path(String s)", "text = Objects.requireNonNull(s);", (["a0: &'a S"], lent(P), "std::path::Path::new(a0)"),
        generics=["'a", "S: AsRef<std::ffi::OsStr> + ?Sized"], fallible=False, adapted=AS_OS, overloads=name_also("s"))
    PATH.plain("Path", """
    /** The text itself. On Windows it may hold half of a surrogate pair. Not a Rust function. */
    public String text() {
        return text;
    }

    private String name() {
        return PathParts.fileName(text, PathParts.WINDOWS);
    }
""")
    add("Path", "as_os_str", "OsStr asOsStr()", "return new OsStr(text);", ([f"a0: {P}"], OS, "a0.as_os_str()"), fallible=False)
    add("Path", "to_str", "Option<String> toStr()", "return asOsStr().toStr();", ([f"a0: {P}"], "Option<&str>", "a0.to_str()"), fallible=False)
    texts(PATH, "Path", P)
    add("Path", "to_path_buf", "PathBuf toPathBuf()", "return new PathBuf(asOsStr().toOsString());", ([f"a0: {P}"], PB, "a0.to_path_buf()"))
    for name, java, body in (("is_absolute", "isAbsolute", "return new PathParts(text).isAbsolute();"), ("is_relative", "isRelative", "return !isAbsolute();"),
                             ("has_root", "hasRoot", "return new PathParts(text).hasRoot();")):
        add("Path", name, f"boolean {java}()", body, ([f"a0: {P}"], "bool", f"a0.{name}()"), fallible=False)
    add("Path", "parent", "Option<Path> parent()", "String parent = PathParts.parent(text, PathParts.WINDOWS);\n        return parent == null ? Option.none() : Option.some(new Path(parent));",
        ([f"a0: {P}"], f"Option<{P}>", "a0.parent()"), fallible=False)
    add("Path", "ancestors", "Ancestors ancestors()", "return new Ancestors(this);", ([f"a0: {P}"], "std::path::Ancestors<'_>", "a0.ancestors()"), fallible=False)
    for name, java, body in (
            ("file_name", "fileName", "return PathParts.text(name());"),
            ("file_stem", "fileStem", "String name = name();\n        return PathParts.text(name == null ? null : name.substring(0, PathParts.stem(name)));"),
            ("file_prefix", "filePrefix", "String name = name();\n        return PathParts.text(name == null ? null : PathParts.filePrefix(name));"),
            ("extension", "extension", "String name = name();\n        int dot = name == null ? 0 : PathParts.stem(name);\n        return PathParts.text(name == null || dot == name.length() ? null : name.substring(dot + 1));")):
        add("Path", name, f"Option<OsStr> {java}()", body, ([f"a0: {P}"], f"Option<{OS}>", f"a0.{name}()"), fallible=False)
    add("Path", "strip_prefix", "Result<Path, StripPrefixError> stripPrefix(String base)",
        "String rest = PathParts.stripPrefix(text, base, PathParts.WINDOWS);\n        return rest == null ? Result.err(StripPrefixError.INSTANCE) : Result.ok(new Path(rest));",
        ([f"a0: {lent(P)}", "a1: S"], f"core::result::Result<{lent(P)}, std::path::StripPrefixError>", "a0.strip_prefix(a1)"), generics=["'a", *taken], fallible=False, adapted=AS_PATH, overloads=also("base"))
    add("Path", "starts_with", "boolean startsWith(String base)", "return PathParts.stripPrefix(text, base, PathParts.WINDOWS) != null;",
        ([f"a0: {P}", "a1: S"], "bool", "a0.starts_with(a1)"), generics=taken, fallible=False, adapted=AS_PATH, overloads=also("base"))
    add("Path", "ends_with", "boolean endsWith(String child)", "return PathParts.endsWith(text, child, PathParts.WINDOWS);",
        ([f"a0: {P}", "a1: S"], "bool", "a0.ends_with(a1)"), generics=taken, fallible=False, adapted=AS_PATH, overloads=also("child"))
    add("Path", "join", "PathBuf join(String path)", "PathBuf joined = toPathBuf();\n        joined.push(path);\n        return joined;",
        ([f"a0: {P}", "a1: S"], PB, "a0.join(a1)"), generics=taken, adapted=AS_PATH, overloads=also("path"))
    add("Path", "with_file_name", "PathBuf withFileName(String fileName)", "PathBuf changed = toPathBuf();\n        changed.setFileName(fileName);\n        return changed;",
        ([f"a0: {P}", "a1: S"], PB, "a0.with_file_name(a1)"), generics=named, adapted=AS_OS, overloads=name_also("fileName"))
    add("Path", "with_extension", "PathBuf withExtension(String extension)", "return new PathBuf(new OsString(PathParts.withExtension(text, extension, PathParts.WINDOWS)));",
        ([f"a0: {P}", "a1: S"], PB, "a0.with_extension(a1)"), generics=named, adapted=AS_OS, overloads=name_also("extension"))
    add("Path", "with_added_extension", "PathBuf withAddedExtension(String extension)", "PathBuf changed = toPathBuf();\n        changed.addExtension(extension);\n        return changed;",
        ([f"a0: {P}", "a1: S"], PB, "a0.with_added_extension(a1)"), generics=named, adapted=AS_OS, overloads=name_also("extension"))
    add("Path", "components", "Components components()", "return new Components(new PathParts(text));", ([f"a0: {P}"], "std::path::Components<'_>", "a0.components()"), fallible=False)
    add("Path", "iter", "PathIter iter()", "return new PathIter(components());", ([f"a0: {P}"], "std::path::Iter<'_>", "a0.iter()"), fallible=False)
    on_disk(add)
    order(PATH, "Path", P)

    buffer("PathBuf", PATH, PB, "text()")
    PATH.plain("PathBuf", """
    private OsText text() {
        return inner.held();
    }
""")
    add("PathBuf", "as_path", "Path asPath()", "return new Path(text().text);", ([f"a0: &'a {PB}"], lent(P), "a0.as_path()"), generics=["'a"], fallible=False)
    add("PathBuf", "as_mut_os_string", "OsString asMutOsString()", "return inner;", ([f"a0: &'a mut {PB}"], "&'a mut std::ffi::OsString", "a0.as_mut_os_string()"), generics=["'a"], fallible=False, adapted="the OsString that this path has inside: a change of it changes the path")
    add("PathBuf", "into_os_string", "OsString intoOsString()", "return inner;", ([f"a0: {PB}"], BUF, "a0.into_os_string()"), moves=True, fallible=False)
    add("PathBuf", "push", "void push(String path)", "PathParts.push(text(), path, PathParts.WINDOWS);", ([f"a0: &mut {PB}", "a1: S"], "()", "a0.push(a1)"), generics=taken, adapted=AS_PATH, overloads=also("path"))
    add("PathBuf", "pop", "boolean pop()", "return PathParts.pop(text(), PathParts.WINDOWS);", ([f"a0: &mut {PB}"], "bool", "a0.pop()"), fallible=False)
    add("PathBuf", "set_file_name", "void setFileName(String fileName)", "PathParts.setFileName(text(), fileName, PathParts.WINDOWS);",
        ([f"a0: &mut {PB}", "a1: S"], "()", "a0.set_file_name(a1)"), generics=named, adapted=AS_OS, overloads=name_also("fileName"))
    for name, java, added in (("set_extension", "setExtension", "false"), ("add_extension", "addExtension", "true")):
        add("PathBuf", name, f"boolean {java}(String extension)", f"return PathParts.extension(text(), extension, {added}, PathParts.WINDOWS);",
            ([f"a0: &mut {PB}", "a1: S"], "bool", f"a0.{name}(a1)"), generics=named, adapted=AS_OS, overloads=name_also("extension"))
    add("PathBuf", FROM, "static PathBuf from(String s)", "return new PathBuf(OsString.from(s));", (["a0: S"], PB, f"{PB}::from(&a0)"), generics=named, adapted=AS_OS, instance="From<&T>",
        overloads=[("OsStr s", "s.text()"), ("Path s", "s.text()")])
    add("PathBuf", FROM, "static PathBuf fromOsString(OsString s)", "return new PathBuf(s);", ([f"a0: {BUF}"], PB, f"{PB}::from(a0)"), moves=True, fallible=False, adapted=NAMED, instance="From<std::ffi::OsString>")
    add("PathBuf", FROM, "static PathBuf fromString(RustString s)", "return new PathBuf(OsString.fromString(s));", (["a0: String"], PB, f"{PB}::from(a0)"), moves=True, fallible=False, adapted=NAMED, instance="From<String>")
    paths = "the items are Paths; Rust takes all that is AsRef<Path>"
    add("PathBuf", "core::iter::FromIterator::from_iter", "static <S extends Iterator<Path, S>> PathBuf fromIter(IntoIterator<Path, S> iter)",
        "PathBuf made = new PathBuf();\n        made.extend(iter);\n        return made;", (["a0: I"], PB, "a0.into_iter().collect()"),
        generics=["T: AsRef<std::path::Path>", "I: IntoIterator<Item = T>"], moves=True, adapted=paths, instance="FromIterator<P>")
    add("PathBuf", "core::iter::Extend::extend", "<S extends Iterator<Path, S>> void extend(IntoIterator<Path, S> iter)",
        "S parts = iter.intoIter();\n        for (Option<Path> part = parts.next(); part.isSome(); part = parts.next()) push(part.unwrap());", ([f"a0: &mut {PB}", "a1: I"], "()", "a0.extend(a1)"),
        generics=["T: AsRef<std::path::Path>", "I: IntoIterator<Item = T>"], moves="rest", adapted=paths, instance="Extend<P>")
    order(PATH, "PathBuf", f"&{PB}")
    add("PathBuf", CLONE, "PathBuf clone()", "return new PathBuf(inner.clone());", ([f"a0: &{PB}"], PB, "a0.clone()"))


def on_disk(add):
    """The functions of Path that ask the system: those of std::fs."""
    for name, java, kind, rust in (("metadata", "metadata", "Metadata", "std::fs::Metadata"), ("symlink_metadata", "symlinkMetadata", "Metadata", "std::fs::Metadata"),
                                   ("canonicalize", "canonicalize", "PathBuf", PB), ("read_link", "readLink", "PathBuf", PB), ("read_dir", "readDir", "ReadDir", "std::fs::ReadDir")):
        add("Path", name, f"Result<{kind}, IoError> {java}()", f"return Fs.{java}(this);", ([f"a0: {P}"], result(rust), f"a0.{name}()"))
    add("Path", "try_exists", "Result<Boolean, IoError> tryExists()", "return Fs.exists(this);", ([f"a0: {P}"], result("bool"), "a0.try_exists()"))
    add("Path", "exists", "boolean exists()", "return metadata().isOk();", ([f"a0: {P}"], "bool", "a0.exists()"))
    for name, java, ask in (("is_file", "isFile", "metadata"), ("is_dir", "isDir", "metadata"), ("is_symlink", "isSymlink", "symlinkMetadata")):
        add("Path", name, f"boolean {java}()", f"Result<Metadata, IoError> found = {ask}();\n        return found.isOk() && found.unwrap().{java}();", ([f"a0: {P}"], "bool", f"a0.{name}()"))


# Variant, the name of its Java function, what it holds, how it is written.
PREFIXES = (("Verbatim", "verbatim", ("OsStr",), "\\\\?\\name, taken as it is"), ("VerbatimUNC", "verbatimUNC", ("OsStr", "OsStr"), "\\\\?\\UNC\\server\\share"),
            ("VerbatimDisk", "verbatimDisk", ("byte",), "\\\\?\\C:"), ("DeviceNS", "deviceNS", ("OsStr",), "\\\\.\\name, a device"),
            ("UNC", "unc", ("OsStr", "OsStr"), "\\\\server\\share"), ("Disk", "disk", ("byte",), "C:"))


def parts():
    add = PATH.add
    c = "std::path::Component<'a>"
    add("Component", "as_os_str", "default OsStr asOsStr()",
        'if (this instanceof Prefix held) return held._0().asOsStr();\n        if (this instanceof Normal held) return held._0();\n        return new OsStr(isRootDir() ? Paths.MAIN_SEPARATOR_STR : isCurDir() ? "." : "..");',
        ([f"a0: {c}"], lent(OS), "a0.as_os_str()"), generics=["'a"], fallible=False, visibility="")
    for variant in ("RootDir", "CurDir", "ParentDir"):
        small = variant[0].lower() + variant[1:]
        PATH.plain("Component", f"""
    /** The variant {variant}. */
    static Component {small}() {{
        return {variant}.INSTANCE;
    }}

    /** Whether this is the variant {variant}. Not a Rust function: Rust matches on the variant. */
    default boolean is{variant}() {{
        return this instanceof {variant};
    }}
""")
        PATH.row("Component", small, [], "std::path::Component<'static>", f"std::path::Component::{variant}", 0, False, fallible=False)
        PATH.row("Component", f"is{variant}", ["a0: std::path::Component<'_>"], "bool", f"a0 == std::path::Component::{variant}", 0, True, fallible=False)
    for variant, held, rust in (("Prefix", "PrefixComponent", "std::path::PrefixComponent<'a>"), ("Normal", "OsStr", lent(OS))):
        holder("Component", variant, variant.lower(), (held,), [rust], rust, held, False)
    order(PATH, "Component", "std::path::Component<'_>", "default ", "")
    add("Prefix", "is_verbatim", "default boolean isVerbatim()", "return this instanceof Verbatim || this instanceof VerbatimUNC || this instanceof VerbatimDisk;",
        (["a0: std::path::Prefix<'_>"], "bool", "a0.is_verbatim()"), fallible=False, visibility="")
    for variant, small, held, _ in PREFIXES:
        rust = [lent(OS) if kind == "OsStr" else "i8" for kind in held]
        holder("Prefix", variant, small, held, rust, rust[0] if len(held) == 1 else f"({', '.join(rust)})", {1: {"byte": "Byte"}.get(held[0], held[0]), 2: "Tuple2<OsStr, OsStr>"}[len(held)], held[0] == "byte")
    order(PATH, "Prefix", "std::path::Prefix<'_>", "default ", "")
    pc = "std::path::PrefixComponent"
    add("PrefixComponent", "kind", "Prefix kind()", "return parsed;", ([f"a0: {pc}<'a>"], "std::path::Prefix<'a>", "a0.kind()"), generics=["'a"], fallible=False)
    add("PrefixComponent", "as_os_str", "OsStr asOsStr()", "return raw;", ([f"a0: {pc}<'a>"], lent(OS), "a0.as_os_str()"), generics=["'a"], fallible=False)
    order(PATH, "PrefixComponent", f"{pc}<'_>")
    error = "&std::path::StripPrefixError"
    add("StripPrefixError", EQ, "boolean eq(StripPrefixError other)", "return equals(other);", ([f"a0: {error}", f"a1: {error}"], "bool", "a0 == a1"), fallible=False)
    add("StripPrefixError", CLONE, "StripPrefixError clone()", "return this;", ([f"a0: {error}"], error[1:], "a0.clone()"), fallible=False)


def holder(java, variant, small, held, rust, taken, kind, byte):
    """The Java functions that make a variant with values and take them out again."""
    given = ", ".join(f"{name} _{index}" for index, name in enumerate(held))
    value = "held._0()" if len(held) == 1 else "new Tuple2<>(held._0(), held._1())"
    PATH.plain(java, f"""
    /** The variant {variant}. */
    static {java} {small}({given}) {{
        return new {variant}({', '.join(f'_{index}' for index in range(len(held)))});
    }}

    /** What the variant {variant} holds, if this is it. Not a Rust function: Rust matches on the variant. */
    default Option<{kind}> as{variant}() {{
        return this instanceof {variant} held ? Option.some({value}) : Option.none();
    }}
""")
    whole = f"std::path::{java}<'a>"
    names = ", ".join(f"held{index}" for index in range(len(held)))
    PATH.row(java, small, [f"a{index}: {name}" for index, name in enumerate(rust)], whole, f"std::path::{java}::{variant}({', '.join(f'a{index}' + (' as u8' if byte else '') for index in range(len(held)))})",
             len(held), False, fallible=False, generics=["'a"])
    PATH.row(java, f"as{variant}", [f"a0: {whole}"], f"Option<{taken}>",
             f"if let std::path::{java}::{variant}({names}) = a0 {{ Some({'held0 as i8' if byte else names if len(held) == 1 else f'({names})'}) }} else {{ None }}", 0, True, fallible=False, generics=["'a"])


def walks():
    add = PATH.add
    s, i = "std::path::Components", "std::path::Iter"
    add("Components", "as_path", "Path asPath()", "return new Path(parts.asPath());", ([f"a0: &{s}<'a>"], lent(P), "a0.as_path()"), generics=["'a"], fallible=False)
    add("Components", NEXT, "@Override public Option<Component> next()", "return Option.fromNullable(parts.next());", adapted=ITEM, visibility="")
    add("Components", BACK, "@Override public Option<Component> nextBack()", "return Option.fromNullable(parts.nextBack());", adapted=ITEM, visibility="")
    two = [f"a0: &{s}<'_>", f"a1: &{s}<'_>"]
    PATH.plain("Components", """
    /** {@code core::cmp::PartialEq::eq} of two walks: whether what is left of both is the same. Iterator has the name eq. */
    public boolean sameAs(Components other) {
        return equals(other);
    }

    /** {@code core::cmp::Ord::cmp} of two walks: the order of what is left of both. Iterator has the name cmp. */
    public Ordering compared(Components other) {
        int order = PathParts.compare(new PathParts(parts), new PathParts(other.parts));
        return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;
    }
""")
    PATH.row("Components", "sameAs", two, "bool", "a0 == a1", 1, True, fallible=False)
    PATH.row("Components", "compared", two, ORDERING, "core::cmp::Ord::cmp(a0, a1)", 1, True, fallible=False)
    add("Components", CLONE, "Components clone()", "return new Components(new PathParts(parts));", ([f"a0: &{s}<'a>"], f"{s}<'a>", "a0.clone()"), generics=["'a"], fallible=False)
    add("PathIter", "as_path", "Path asPath()", "return parts.asPath();", ([f"a0: &{i}<'a>"], lent(P), "a0.as_path()"), generics=["'a"], fallible=False)
    add("PathIter", NEXT, "@Override public Option<OsStr> next()", "return parts.next().map(Component::asOsStr);", adapted=ITEM, visibility="")
    add("PathIter", BACK, "@Override public Option<OsStr> nextBack()", "return parts.nextBack().map(Component::asOsStr);", adapted=ITEM, visibility="")
    add("PathIter", CLONE, "PathIter clone()", "return new PathIter(parts.clone());", ([f"a0: &{i}<'a>"], f"{i}<'a>", "a0.clone()"), generics=["'a"], fallible=False)
    add("Ancestors", NEXT, "@Override public Option<Path> next()", "Option<Path> found = next;\n        next = found.isSome() ? found.unwrap().parent() : found;\n        return found;", adapted=ITEM, visibility="")
    for java in ("Components", "PathIter", "Ancestors"):
        for name in ("next", "nextBack") if java != "Ancestors" else ("next",):
            PATH.rows.append(families.Row(f"dev.rjc.rust.{java}", name, 0, True, True, f"__rjc_str_iter_{name.lower()}", ""))


def functions():
    add = PATHS.add
    add("Paths", "std::path::is_separator", "static boolean isSeparator(int c)", "return PathParts.separator(c, PathParts.WINDOWS);",
        (["a0: i32"], "bool", "char::from_u32(a0 as u32).is_some_and(std::path::is_separator)"), fallible=False)
    PATHS.row("Paths", "MAIN_SEPARATOR_STR", [], "&'static str", "std::path::MAIN_SEPARATOR_STR", -1, False, fallible=False)
    PATHS.row("Paths", "MAIN_SEPARATOR", [], "i32", "std::path::MAIN_SEPARATOR as i32", -1, False, fallible=False)
    add("Paths", "std::path::absolute", "static Result<PathBuf, IoError> absolute(String path)", "return AbsolutePath.of(path);",
        (["a0: S"], result(PB), "std::path::absolute(a0)"), generics=["S: AsRef<std::path::Path>"], adapted=AS_PATH, overloads=[("Path path", "path.text()")])


os_str()
path()
parts()
walks()
functions()


def prefix_record(variant, _, held, about):
    return f"""    /** {{@code std::path::Prefix::{variant}}}: {about.replace(chr(92), '&#92;')}. */
    @Rust("#{variant}")
    record {variant}({', '.join(f'{kind} _{index}' for index, kind in enumerate(held))}) implements Prefix {{}}
"""


def compared(java, value):
    return f"""    /** The order, as Rust's {{@code Ord}}. */
    @Override public int compareTo({java} other) {{
        return {value};
    }}
"""


def iterator(java, item, kind, about, traits, fields):
    parts = "import dev.rjc.runtime.support.PathParts;\n" if "PathParts" in fields else ""
    return HEAD + f"""import dev.rjc.runtime.Option;
{parts}import dev.rjc.upstream.Rust;

/** Rust's {{@code {PATH.rust(java)}}}: {about} */
TAG
public final class {java} implements {kind}<{item}, {java}> {{
{fields}
{PATH.body(java)}
}}
""", ("core::iter::Iterator", *(["core::iter::DoubleEndedIterator"] if kind == "DoubleEndedIterator" else []), *traits)


def classes(items):
    def tag(forms, java, *traits, **more):
        rust = forms.rust(java)
        return families.rust_tag([rust] + families.impl_ids(items, rust, traits, required=traits), **more)

    values = ("core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord", "core::hash::Hash")
    display = "    /** The text, as Rust's {@code display} prints it. */\n    @Override public String toString() {\n        return display();\n    }\n"
    boxed = "a Box of a type without a size has no Java form: the owned value is the same there"
    leak = "Java has no memory to leak: a value lives as long as it is used"

    def walk(java, *arguments):
        text, traits = iterator(java, *arguments)
        return text.replace("TAG\n", tag(PATH, java, *traits, adapted=ITEM) + "\n", 1)

    return {
        "OsStr": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.support.OsText;
import dev.rjc.upstream.Rust;
import java.util.Objects;

/**
 * Rust's {{@code std::ffi::OsStr}}: a name as the system has it, of a file or of a variable of the environment. It does not change;
 * {{@link OsString}} is the one that grows. A name of Windows may hold half of a surrogate pair, which is no Unicode text.
 *
 * <p>On Unix a name is bytes. One that is not UTF-8 has no value here, as plain Java cannot hold it.
 */
{tag(FFI, "OsStr", *values, missing={"#into_os_string": boxed})}
public final class OsStr implements Comparable<OsStr> {{
    private final String text;

{FFI.body("OsStr")}

{compared("OsStr", "OsText.compare(text, other.text)")}
    @Override public boolean equals(Object other) {{
        return other instanceof OsStr held && held.text.equals(text);
    }}

    @Override public int hashCode() {{
        return text.hashCode();
    }}

    /** A reference is its own clone. Not a Rust function. */
    @Override public OsStr clone() {{
        return this;
    }}

{display}}}
""",
        "OsString": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.OsText;
import dev.rjc.upstream.Rust;
import java.util.Objects;

/** Rust's {{@code std::ffi::OsString}}: an {{@link OsStr}} that owns its text and grows. {{@link #asOsStr}} has the functions that only read. */
{tag(FFI, "OsString", "core::clone::Clone", "core::default::Default", *values, missing={"#into_boxed_os_str": boxed, "#leak": leak})}
public final class OsString implements Comparable<OsString> {{
    private final OsText text;

    /** The owner of a text. Not a Rust function. */
    public OsString(OsText text) {{
        this.text = text;
    }}

    /** The text, which {{@link PathBuf}} changes. Not a Rust function. */
    public OsText held() {{
        return text;
    }}

{FFI.body("OsString")}

{compared("OsString", "OsText.compare(text.text, other.text.text)")}
    @Override public boolean equals(Object other) {{
        return other instanceof OsString held && held.text.text.equals(text.text);
    }}

    @Override public int hashCode() {{
        return text.text.hashCode();
    }}

    /** The text, as Rust's {{@code display}} prints it. */
    @Override public String toString() {{
        return OsText.lossy(text.text);
    }}
}}
""",
        "Path": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.OsText;
import dev.rjc.runtime.support.PathParts;
import dev.rjc.upstream.Rust;
import java.util.Objects;

/**
 * Rust's {{@code std::path::Path}}: the name of a file, by the rules of the system this runs on. It does not change; {{@link PathBuf}} is
 * the one that does. Two paths are equal if their components are, so that {{@code a/b}} equals {{@code a//b/}}.
 *
 * <p>It is not {{@link java.nio.file.Path}}, which rejects names that Rust passes on to the system.
 */
{tag(PATH, "Path", *values, missing={"#as_mut_os_str": "a Path does not change in Java: PathBuf.asMutOsString", "#into_path_buf": boxed})}
public final class Path implements Comparable<Path> {{
    private final String text;

{PATH.body("Path")}

{compared("Path", "PathParts.compare(new PathParts(text), new PathParts(other.text))")}
    @Override public boolean equals(Object other) {{
        return other instanceof Path held && (held.text.equals(text) || PathParts.equal(new PathParts(text), new PathParts(held.text)));
    }}

    @Override public int hashCode() {{
        int hash = 0;
        PathParts parts = new PathParts(text);
        for (Component part = parts.next(); part != null; part = parts.next()) hash = 31 * hash + part.hashCode();
        return hash;
    }}

    /** A reference is its own clone. Not a Rust function. */
    @Override public Path clone() {{
        return this;
    }}

{display}}}
""",
        "PathBuf": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.OsText;
import dev.rjc.runtime.support.PathParts;
import dev.rjc.upstream.Rust;

/** Rust's {{@code std::path::PathBuf}}: a {{@link Path}} that owns its text and changes. {{@link #asPath}} has the functions that only read. */
{tag(PATH, "PathBuf", "core::clone::Clone", "core::default::Default", *values, missing={"#into_boxed_path": boxed, "#leak": leak})}
public final class PathBuf implements Comparable<PathBuf> {{
    private final OsString inner;

    /** The path of a name that this path then owns. Not a Rust function: {{@link #fromOsString}}. */
    PathBuf(OsString inner) {{
        this.inner = inner;
    }}

    private PathBuf(OsText text) {{
        this(new OsString(text));
    }}

{PATH.body("PathBuf")}

{compared("PathBuf", "asPath().compareTo(other.asPath())")}
    @Override public boolean equals(Object other) {{
        return other instanceof PathBuf held && asPath().equals(held.asPath());
    }}

    @Override public int hashCode() {{
        return asPath().hashCode();
    }}

    /** The text, as Rust's {{@code display}} prints it. */
    @Override public String toString() {{
        return inner.toString();
    }}
}}
""",
        "Component": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/** Rust's {{@code std::path::Component}}: one part of a {{@link Path}}. Variants compare in the order of their declaration. */
{tag(PATH, "Component", "core::clone::Clone", "core::marker::Copy", *values)}
public sealed interface Component extends Comparable<Component> permits Component.Prefix, Component.RootDir, Component.CurDir, Component.ParentDir, Component.Normal {{
    /** {{@code std::path::Component::Prefix}}: the disk or the server of a path of Windows. */
    @Rust("#Prefix")
    record Prefix(PrefixComponent _0) implements Component {{}}

    /** {{@code std::path::Component::RootDir}}. */
    @Rust("#RootDir")
    record RootDir() implements Component {{
        static final RootDir INSTANCE = new RootDir();
    }}

    /** {{@code std::path::Component::CurDir}}: a dot at the start of a path. */
    @Rust("#CurDir")
    record CurDir() implements Component {{
        static final CurDir INSTANCE = new CurDir();
    }}

    /** {{@code std::path::Component::ParentDir}}. */
    @Rust("#ParentDir")
    record ParentDir() implements Component {{
        static final ParentDir INSTANCE = new ParentDir();
    }}

    /** {{@code std::path::Component::Normal}}. */
    @Rust("#Normal")
    record Normal(OsStr _0) implements Component {{}}

{PATH.body("Component")}

    /** The position of the variant in Rust's declaration, from 0. Not a Rust function. */
    default int variant() {{
        return this instanceof Prefix ? 0 : this instanceof RootDir ? 1 : this instanceof CurDir ? 2 : this instanceof ParentDir ? 3 : 4;
    }}

    /** The order, as Rust's {{@code Ord}}. */
    @Override default int compareTo(Component other) {{
        if (this instanceof Prefix held && other instanceof Prefix next) return held._0().compareTo(next._0());
        if (this instanceof Normal held && other instanceof Normal next) return held._0().compareTo(next._0());
        return Integer.compare(variant(), other.variant());
    }}
}}
""",
        "Prefix": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/** Rust's {{@code std::path::Prefix}}: what a path of Windows starts with. A disk is its letter, in upper case. */
{tag(PATH, "Prefix", "core::clone::Clone", "core::marker::Copy", *values)}
public sealed interface Prefix extends Comparable<Prefix> permits {', '.join(f'Prefix.{variant[0]}' for variant in PREFIXES)} {{
{chr(10).join(prefix_record(*entry) for entry in PREFIXES)}
{PATH.body("Prefix")}

    /** The position of the variant in Rust's declaration, from 0. Not a Rust function. */
    default int variant() {{
        return {' : '.join(f'this instanceof {variant[0]} ? {index}' for index, variant in enumerate(PREFIXES[:-1]))} : {len(PREFIXES) - 1};
    }}

    /** The order, as Rust's {{@code Ord}}. */
    @Override default int compareTo(Prefix other) {{
        if (this instanceof Verbatim held && other instanceof Verbatim next) return held._0().compareTo(next._0());
        if (this instanceof DeviceNS held && other instanceof DeviceNS next) return held._0().compareTo(next._0());
        if (this instanceof VerbatimDisk held && other instanceof VerbatimDisk next) return Integer.compare(held._0() & 0xff, next._0() & 0xff);
        if (this instanceof Disk held && other instanceof Disk next) return Integer.compare(held._0() & 0xff, next._0() & 0xff);
        if (this instanceof VerbatimUNC held && other instanceof VerbatimUNC next) {{
            int order = held._0().compareTo(next._0());
            return order != 0 ? order : held._1().compareTo(next._1());
        }}
        if (this instanceof UNC held && other instanceof UNC next) {{
            int order = held._0().compareTo(next._0());
            return order != 0 ? order : held._1().compareTo(next._1());
        }}
        return Integer.compare(variant(), other.variant());
    }}
}}
""",
        "PrefixComponent": HEAD + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code std::path::PrefixComponent}}: the prefix of a path of Windows as it is written and as it is read. Only what it means counts for equality and order. */
{tag(PATH, "PrefixComponent", "core::clone::Clone", "core::marker::Copy", *values)}
public final class PrefixComponent implements Comparable<PrefixComponent> {{
    private final OsStr raw;
    private final Prefix parsed;

    /** Made by the walk over a path. Not a Rust function. */
    public PrefixComponent(OsStr raw, Prefix parsed) {{
        this.raw = raw;
        this.parsed = parsed;
    }}

{PATH.body("PrefixComponent")}

{compared("PrefixComponent", "parsed.compareTo(other.parsed)")}
    @Override public boolean equals(Object other) {{
        return other instanceof PrefixComponent held && held.parsed.equals(parsed);
    }}

    @Override public int hashCode() {{
        return parsed.hashCode();
    }}

    /** The prefix as it is written. */
    @Override public String toString() {{
        return raw.toString();
    }}
}}
""",
        "StripPrefixError": HEAD + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code std::path::StripPrefixError}}: the path does not start with the other. */
{tag(PATH, "StripPrefixError", "core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::error::Error", "core::fmt::Display")}
public final class StripPrefixError {{
    static final StripPrefixError INSTANCE = new StripPrefixError();

    private StripPrefixError() {{}}

{PATH.body("StripPrefixError")}

    /** The message, as Rust's {{@code Display}} prints it. */
    @Override public String toString() {{
        return "prefix not found";
    }}
}}
""",
        "Components": walk("Components", "Component", "DoubleEndedIterator", "the parts of a {@link Path}, from both ends.",
                           ("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord"), """    private final PathParts parts;

    Components(PathParts parts) {
        this.parts = parts;
    }

    @Override public boolean equals(Object other) {
        return other instanceof Components held && PathParts.equal(new PathParts(parts), new PathParts(held.parts));
    }

    @Override public int hashCode() {
        return asPath().hashCode();
    }
"""),
        "PathIter": walk("PathIter", "OsStr", "DoubleEndedIterator", "the parts of a {@link Path} as names, from both ends.", ("core::clone::Clone",),
                         "    private final Components parts;\n\n    PathIter(Components parts) {\n        this.parts = parts;\n    }\n"),
        "Ancestors": walk("Ancestors", "Path", "Iterator", "a {@link Path}, its parent, the parent of that, and so on.", (),
                          "    private Option<Path> next;\n\n    Ancestors(Path path) {\n        next = Option.some(path);\n    }\n"),
        "Paths": HEAD + f"""import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.AbsolutePath;
import dev.rjc.runtime.support.PathParts;
import dev.rjc.upstream.Rust;

/** The functions and constants of Rust's module {{@code std::path}}. */
public final class Paths {{
    /** {{@code std::path::MAIN_SEPARATOR_STR}}: the separator of paths on this system. */
    @Rust("std::path::MAIN_SEPARATOR_STR")
    public static final String MAIN_SEPARATOR_STR = PathParts.WINDOWS ? "\\\\" : "/";

    /** {{@code std::path::MAIN_SEPARATOR}}: the separator of paths on this system, a char. */
    @Rust("std::path::MAIN_SEPARATOR")
    public static final int MAIN_SEPARATOR = PathParts.WINDOWS ? '\\\\' : '/';

    private Paths() {{}}

{PATHS.body("Paths")}
}}
""",
    }


# ---- native forms ------------------------------------------------------------------------------------------

NATIVE_TYPES = tuple((f"dev.rjc.rust.{java}", (rust, initial, access)) for java, rust, initial, access in (
    ("OsStr", OS, 'std::ffi::OsStr::new("")', "copy"), ("OsString", BUF, f"{BUF}::new()", "owned"),
    ("Path", P, 'std::path::Path::new("")', "copy"), ("PathBuf", PB, f"{PB}::new()", "owned"),
    ("Component", "std::path::Component<'_>", "std::path::Component::CurDir", "copy"), ("Prefix", "std::path::Prefix<'_>", "std::path::Prefix::Disk(0)", "copy"),
    ("PrefixComponent", "std::path::PrefixComponent<'_>", "<assigned before use>", "copy"), ("StripPrefixError", "std::path::StripPrefixError", "<assigned before use>", "owned"),
    ("Components", "std::path::Components<'_>", 'std::path::Path::new("").components()', "owned"), ("PathIter", "std::path::Iter<'_>", 'std::path::Path::new("").iter()', "owned"),
    ("Ancestors", "std::path::Ancestors<'_>", 'std::path::Path::new("").ancestors()', "owned")))
# The Java value of an item of these iterators is the item itself.
ITEMS = ("&'a std::ffi::OsStr", "&'a std::path::Path", "std::path::Component<'a>")


# ---- tests ---------------------------------------------------------------------------------------------------

from generate_path_cases import HELPERS, RUST_PRELUDE, cases      # noqa: E402  the table alone, as it is long

TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs std::path and the names of std::ffi (tools/generators/generate_path.py).", rust_prelude=RUST_PRELUDE, java_helpers=HELPERS, system="Windows")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = FFI.members + PATH.members + PATHS.members
        generate_cases.check_usable(items, everything)
        texts = classes(items)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in texts.items()}}
        self.rust_types = {**{java: FFI.rust(java) for java in FFI.types}, **{java: PATH.rust(java) for java in PATH.types}, "Paths": "std::path::Paths"}
        self.count = self.rules = len(everything)
        self.classes = len(texts)
        self.rows, self.types = FFI.rows + PATH.rows + PATHS.rows, NATIVE_TYPES

    def rust_program(self):
        return TABLE.rust_programs()
