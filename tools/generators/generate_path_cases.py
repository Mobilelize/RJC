"""The test cases of std::path and of the names of std::ffi. tools/generators/generate_path.py uses them.

Many of the paths are those of Rust's own tests (library/std/tests/path.rs). The rules of Windows and of Unix differ, so the
expected values are those of the system they were made on; runtime's PathPartsTest has the results that Rust's tests expect on Unix.
"""

from generate_cases import Case


def rust_text(text):
    return '"' + "".join(f"\\u{{{ord(ch):x}}}" if ord(ch) > 126 else {"\\": "\\\\", '"': '\\"', "\0": "\\0"}.get(ch, ch) for ch in text) + '"'


def java_text(text):
    units = text.encode("utf-16-be")
    made = ""
    for index in range(0, len(units), 2):
        unit = units[index] << 8 | units[index + 1]
        made += f"\\u{unit:04x}" if unit > 126 or unit == 0 else {"\\": "\\\\", '"': '\\"'}.get(chr(unit), chr(unit))
    return f'"{made}"'


PATHS = ["", "a", "/", "\\", "a/b", "a\\b", "a//b/", "a/./b", "./a", "./", ".", "..", "../a", "a/..", "a/../b", "/a/b", "//a/b", "///a", "/.", "/..", "a/.", "a/..a", "./.", "foo.txt", "a/foo.tar.gz",
         ".bashrc", "a/.config.toml", "foo.", "foo..", "..foo", "...", "a b/c d.e f", "caf\u00e9/\U0001f600.\u4e2d", "a.b/c",
         "C:", "C:a", "C:a\\b", "c:\\", "C:\\", "C:/", "C:\\a\\b.c", "C:/a/./b", "C:.", "C:\\.", "C:..\\a", "1:\\a", "CC:\\a", "\\\\server\\share", "\\\\server\\share\\", "\\\\server\\share\\a\\b", "//server/share/a",
         "\\\\server", "\\\\server\\", "\\\\a\\b\\..\\c", "\\\\?\\C:\\a\\b", "\\\\?\\C:", "\\\\?\\C:/a", "\\\\?\\C:a", "\\\\?\\UNC\\server\\share\\a", "\\\\?\\UNC\\server", "\\\\?\\UNC\\", "\\\\?\\foo\\bar", "\\\\?\\foo/bar\\..\\.\\c",
         "\\\\?\\", "//?/C:\\a", "\\\\.\\COM1", "\\\\.\\foo\\bar", "\\\\./foo/bar", "\\a\\.\\b\\", "a\\.\\.\\", "a/\\/b"]
PAIRS = [("", "foo"), ("foo", "bar"), ("foo/", "bar"), ("foo//", "bar"), ("foo/.", "bar"), ("foo", ""), ("foo", "."), ("foo", ".."), ("foo", "/"), ("/foo/bar", "/baz"), ("/foo/bar", "./baz"),
         ("/foo/bar", ".\\baz"), ("c:\\", "windows"), ("c:", "windows"), ("a\\b", "\\c\\d"), ("a\\b", "C:a.txt"), ("a\\b", "C:\\a.txt"), ("C:\\a\\b\\c", "C:d"), ("C:", "..\\a"), ("C:\\a", "\\b"), ("C:a", "/b"),
         ("\\\\server\\share\\foo", "bar"), ("\\\\server\\share\\foo", "\\bar"), ("\\\\server\\share", "bar"), ("\\\\?\\C:\\a\\b", "C:c\\d"), ("\\\\?\\foo\\bar", "baz"), ("\\\\?\\UNC\\server\\share\\foo", "bar"),
         ("\\\\?\\UNC\\server", "foo"), ("\\\\.\\foo", "..\\bar"), ("\\\\?\\C:", "foo"), ("\\\\?\\C:\\bar", "../foo"), ("\\\\?\\C:\\bar", "../../foo"), ("\\\\?\\C:\\", "../foo"), ("\\\\?\\A:\\x\\y", "/foo"),
         ("\\\\?\\A:", "..\\foo\\."), ("\\\\?\\A:\\x\\y", ".\\foo\\."), ("\\\\?\\A:\\x\\y", ""), ("\\\\?\\A:\\x\\y", "c.d/e"),
         ("a/b/c", "a/b"), ("a/b/c", "b/c"), ("a/b", "a/b/"), ("a/b", "a//./b"), ("a/b", "a/b/c"), ("foo.txt", "foo"), ("a/foo", "foo"), ("C:\\a", "c:\\A"), ("C:\\a", "c:/a"), ("C:\\a\\b", "C:"), ("C:\\a\\b", "a\\b"),
         ("\\\\server\\share\\a", "\\\\server\\share"), ("\\\\?\\C:\\a", "C:\\a"), ("a/b-c", "a/b/c"), ("a/b", "a-b"), ("a/b/../c", "a/c"), ("ab", "a/b"), ("./a", "a"), ("/a", "\\a"), ("/a", "a"), ("\uff5e", "\U0001f600"), ("a", "b"),
         ("a/b.c", "a/b.c.d")]
NAMES = [("a/b.c", "d"), ("a/b.c", "d/e"), ("a/b.c/", "d"), ("/", "d"), ("", "d"), ("a/..", "d"), ("C:\\", "d"), ("C:a", "d"), ("\\\\server\\share\\a", "d"), ("\\\\?\\C:\\a", "d"), ("a", "/d")]
EXTENSIONS = [("a/b.c", "d"), ("a/b.c", ""), ("a/b.c", "tar.gz"), ("a/b", "d"), ("a/b/", "d"), ("a/b//", "d"), ("a/b/.", "d"), ("a/.b", "d"), ("a/b.", "d"), ("a/b..", "x"), ("a/..", "d"), ("/", "d"), ("", "d"), ("a/b.c/", "x"),
              ("C:a.b", "c"), ("a/b.c.d", "e"), ("caf\u00e9.\u4e2d", "\U0001f600"), ("a/b.c", "d/e"), ("a/b.c", "d\\e"), ("a/b.c", ".")]
ABSOLUTE = ["", "C:\\path\\to\\file", "C:\\path\\to\\file\\", "C:/a/b", "c:\\a\\.\\b\\..\\c", "C:\\..\\..\\a", "C:\\", "C:\\a\\..", "C:\\a\\..\\", "C:\\path..\\to.\\file.", "C:\\a. .\\b . .", "C:\\a\\...", "C:\\a\\\\b\\",
            "\\\\server\\share\\to\\file", "\\\\server.\\share.\\to\\file", "//server/share/../../a", "\\\\.\\PIPE\\name", "\\\\.\\C:\\path\\to\\COM1", "\\\\?\\C:\\path\\to\\file", "\\\\?\\path.\\to/file..", "COM1", "nul", "a\0b", "\\\\?\\a\0"]
UNDER = ["a\\b", "a/b/", ".", "x\\..\\a", "./a/../b", "a.", "a ", "\\a\\b", "/", "con.txt", "..\\..\\..\\..\\..\\..\\..\\..\\..\\a"]
NAMED = ["", "abc", "ABC xyz", "caf\u00e9 \u00c9", "\u4e2d\U0001f600", "a\u0000b"]
# UTF-16 units that are no text: halves of pairs.
WIDE = [[0xD800], [0x61, 0xDC00, 0x62], [0xD83D, 0xDE00], [0xDE00, 0xD83D], [0xD83D, 0xD83D, 0xDE00, 0x61], [0x7A, 0xDBFF]]

RUST_PRELUDE = r"""use std::ffi::{OsStr, OsString};
use std::path::{Component, Path, PathBuf, Prefix, absolute};
#[cfg(windows)]
use std::os::windows::ffi::OsStringExt;

fn o(text: Option<&OsStr>) -> String {
    text.map_or("None".to_string(), |text| format!("Some({})", text.display()))
}

fn prefix(of: Prefix) -> String {
    match of {
        Prefix::Verbatim(a) => format!("Verbatim {}", a.display()),
        Prefix::VerbatimUNC(a, b) => format!("VerbatimUNC {} {}", a.display(), b.display()),
        Prefix::VerbatimDisk(a) => format!("VerbatimDisk {a}"),
        Prefix::DeviceNS(a) => format!("DeviceNS {}", a.display()),
        Prefix::UNC(a, b) => format!("UNC {} {}", a.display(), b.display()),
        Prefix::Disk(a) => format!("Disk {a}"),
    }
}

fn c(part: Component) -> String {
    match part {
        Component::Prefix(held) => format!("<{} is {} {}>", held.as_os_str().display(), prefix(held.kind()), held.kind().is_verbatim()),
        Component::Normal(name) => format!("[{}]", name.display()),
        other => format!("({})", other.as_os_str().display()),
    }
}

fn walk(path: &str) -> String {
    let path = Path::new(path);
    let mut out = String::new();
    let mut parts = path.components();
    while let Some(part) = parts.next() { out += &format!("{}{} ", c(part), parts.as_path().display()); }
    out += "/ ";
    let mut parts = path.components();
    while let Some(part) = parts.next_back() { out += &format!("{}{} ", c(part), parts.as_path().display()); }
    out += "/ ";
    let mut parts = path.components();
    loop {
        let Some(first) = parts.next() else { break };
        out += &c(first);
        let Some(last) = parts.next_back() else { break };
        out += &format!("{}{} ", c(last), parts.as_path().display());
    }
    out
}

fn kept(path: PathBuf) -> String {
    format!("{} {}", path.display(), path.capacity())
}

fn seen(path: PathBuf) -> String {
    path.display().to_string().replace(&std::env::current_dir().unwrap().display().to_string(), "<here>")
}

fn under(text: &str) -> String {
    let here = std::env::current_dir().unwrap().display().to_string();
    let made = absolute(text).unwrap().display().to_string();
    match made.strip_prefix(&here) {
        Some(rest) => format!("<here>{rest}"),
        None => made.strip_prefix(&here[..2]).map_or(made.clone(), |rest| format!("<disk>{rest}")),
    }
}

#[cfg(windows)]
fn wide(units: &[u16]) -> OsString {
    OsString::from_wide(units)
}

"""

HELPERS = r"""
    private static String o(Option<OsStr> text) {
        return d(text);
    }

    private static String prefix(Prefix of) {
        if (of.asVerbatim().isSome()) return "Verbatim " + of.asVerbatim().unwrap().display();
        if (of.asVerbatimUNC().isSome()) return "VerbatimUNC " + of.asVerbatimUNC().unwrap()._0().display() + " " + of.asVerbatimUNC().unwrap()._1().display();
        if (of.asVerbatimDisk().isSome()) return "VerbatimDisk " + of.asVerbatimDisk().unwrap();
        if (of.asDeviceNS().isSome()) return "DeviceNS " + of.asDeviceNS().unwrap().display();
        if (of.asUNC().isSome()) return "UNC " + of.asUNC().unwrap()._0().display() + " " + of.asUNC().unwrap()._1().display();
        return "Disk " + of.asDisk().unwrap();
    }

    private static String c(Component part) {
        if (part.asPrefix().isSome()) {
            PrefixComponent held = part.asPrefix().unwrap();
            return "<" + held.asOsStr().display() + " is " + prefix(held.kind()) + " " + held.kind().isVerbatim() + ">";
        }
        return part.asNormal().isSome() ? "[" + part.asNormal().unwrap().display() + "]" : "(" + part.asOsStr().display() + ")";
    }

    private static String walk(String text) {
        Path path = new Path(text);
        StringBuilder out = new StringBuilder();
        Components parts = path.components();
        for (Option<Component> part = parts.next(); part.isSome(); part = parts.next()) out.append(c(part.unwrap())).append(parts.asPath().display()).append(' ');
        out.append("/ ");
        parts = path.components();
        for (Option<Component> part = parts.nextBack(); part.isSome(); part = parts.nextBack()) out.append(c(part.unwrap())).append(parts.asPath().display()).append(' ');
        out.append("/ ");
        parts = path.components();
        while (true) {
            Option<Component> first = parts.next();
            if (first.isNone()) return out.toString();
            out.append(c(first.unwrap()));
            Option<Component> last = parts.nextBack();
            if (last.isNone()) return out.toString();
            out.append(c(last.unwrap())).append(parts.asPath().display()).append(' ');
        }
    }

    private static String kept(PathBuf path) {
        return path + " " + path.capacity();
    }

    private static String under(String text) {
        String here = System.getProperty("user.dir"), made = Paths.absolute(text).unwrap().toString();
        if (made.startsWith(here)) return "<here>" + made.substring(here.length());
        return made.startsWith(here.substring(0, 2)) ? "<disk>" + made.substring(2) : made;
    }

    private static OsStr wide(int... units) {
        StringBuilder text = new StringBuilder();
        for (int unit : units) text.append((char) unit);
        return new OsStr(text.toString());
    }

    private static <T, S extends Iterator<T, S>> String list(S it) {
        StringBuilder out = new StringBuilder();
        for (Option<T> next = it.next(); next.isSome(); next = it.next()) out.append('[').append(next.unwrap()).append(']');
        return out.toString();
    }

    /** The path of a program is not java.nio.file.Path, and a missing text is refused at once. */
    @org.junit.jupiter.api.Test void nullIsRefused() {
        org.junit.jupiter.api.Assertions.assertThrows(NullPointerException.class, () -> new Path((String) null));
        org.junit.jupiter.api.Assertions.assertThrows(NullPointerException.class, () -> new OsStr(null));
    }
"""

PATH, BUF, OS, STRING = "std::path::Path", "std::path::PathBuf", "std::ffi::OsStr", "std::ffi::OsString"


def cases():
    found = []

    def add(item, label, rust, java):
        found.append(Case(item if "::" in item else f"{PATH}::{item}", label, rust, java))

    for index, text in enumerate(PATHS):
        r, j, label = rust_text(text), java_text(text), f"{index}"
        add("components", label, f"walk({r})", f"return walk({j});")
        add("iter", label, f"format!(\"{{}} {{}}\", Path::new({r}).iter().map(|p| format!(\"[{{}}]\", p.display())).collect::<String>(), o(Path::new({r}).iter().next_back()))",
            f"return list(new Path({j}).iter()) + \" \" + o(new Path({j}).iter().nextBack());")
        add("has_root", label, f"let p = Path::new({r}); format!(\"{{}} {{}} {{}}\", p.has_root(), p.is_absolute(), p.is_relative())",
            f"var p = new Path({j}); return p.hasRoot() + \" \" + p.isAbsolute() + \" \" + p.isRelative();")
        add("parent", label, f"o(Path::new({r}).parent().map(|p| p.as_os_str()))", f"return d(new Path({j}).parent());")
        add("ancestors", label, f"Path::new({r}).ancestors().map(|p| format!(\"[{{}}]\", p.display())).collect::<String>()", f"return list(new Path({j}).ancestors());")
        add("file_name", label, f"let p = Path::new({r}); format!(\"{{}} {{}} {{}} {{}}\", o(p.file_name()), o(p.file_stem()), o(p.file_prefix()), o(p.extension()))",
            f"var p = new Path({j}); return o(p.fileName()) + \" \" + o(p.fileStem()) + \" \" + o(p.filePrefix()) + \" \" + o(p.extension());")
        add(f"{BUF}::pop", label, f"let mut p = PathBuf::from({r}); format!(\"{{}} {{}}\", p.pop(), kept(p))", f"var p = PathBuf.from({j}); return p.pop() + \" \" + kept(p);")
    for index, (left, right) in enumerate(PAIRS):
        a, b, ja, jb, label = rust_text(left), rust_text(right), java_text(left), java_text(right), f"{index}"
        add("join", label, f"kept(Path::new({a}).join({b}))", f"return kept(new Path({ja}).join({jb}));")
        add("strip_prefix", label, f"let p = Path::new({a}); format!(\"{{}} {{}} {{}}\", p.strip_prefix({b}).map_or_else(|e| e.to_string(), |p| format!(\"[{{}}]\", p.display())), p.starts_with({b}), p.ends_with({b}))",
            f"var p = new Path({ja}); var s = p.stripPrefix({jb}); return (s.isOk() ? \"[\" + s.unwrap() + \"]\" : s.unwrapErr()) + \" \" + p.startsWith({jb}) + \" \" + p.endsWith({jb});")
        add("core::cmp::Ord::cmp", label, f"let (p, q) = (Path::new({a}), Path::new({b})); format!(\"{{:?}} {{:?}} {{}} {{:?}}\", p.cmp(q), q.cmp(p), p == q, p.components().cmp(q.components()))",
            f"Path p = new Path({ja}), q = new Path({jb}); if (p.eq(q) && p.hashCode() != q.hashCode()) return \"hash\"; return p.cmp(q) + \" \" + q.cmp(p) + \" \" + p.eq(q) + \" \" + p.components().compared(q.components());")
    for index, (text, name) in enumerate(NAMES):
        r, n, j, m = rust_text(text), rust_text(name), java_text(text), java_text(name)
        add("with_file_name", f"{index}", f"kept(Path::new({r}).with_file_name({n}))", f"return kept(new Path({j}).withFileName({m}));")
        add(f"{BUF}::set_file_name", f"{index}", f"let mut p = PathBuf::from({r}); p.set_file_name({n}); kept(p)", f"var p = PathBuf.from({j}); p.setFileName({m}); return kept(p);")
    for index, (text, name) in enumerate(EXTENSIONS):
        r, n, j, m = rust_text(text), rust_text(name), java_text(text), java_text(name)
        add("with_extension", f"{index}", f"kept(Path::new({r}).with_extension({n}))", f"return kept(new Path({j}).withExtension({m}));")
        add("with_added_extension", f"{index}", f"kept(Path::new({r}).with_added_extension({n}))", f"return kept(new Path({j}).withAddedExtension({m}));")
        add(f"{BUF}::set_extension", f"{index}", f"let mut p = PathBuf::from({r}); format!(\"{{}} {{}}\", p.set_extension({n}), kept(p))", f"var p = PathBuf.from({j}); return p.setExtension({m}) + \" \" + kept(p);")
        add(f"{BUF}::add_extension", f"{index}", f"let mut p = PathBuf::from({r}); format!(\"{{}} {{}}\", p.add_extension({n}), kept(p))", f"var p = PathBuf.from({j}); return p.addExtension({m}) + \" \" + kept(p);")
    for index, text in enumerate(ABSOLUTE):
        add("std::path::absolute", f"{index}", f"match absolute({rust_text(text)}) {{ Ok(p) => seen(p), Err(e) => format!(\"{{e}} {{:?}} {{}}\", e.kind(), e.get_ref().is_none()) }}",
            f"var p = Paths.absolute({java_text(text)}); if (p.isOk()) return p.unwrap().toString().replace(System.getProperty(\"user.dir\"), \"<here>\"); var e = p.unwrapErr(); return e + \" \" + e.kind().name() + \" \" + e.getRef().isNone();")
    for index, text in enumerate(UNDER):
        add("std::path::absolute", f"here {index}", f"under({rust_text(text)})", f"return under({java_text(text)});")
    add("std::path::is_separator", "all", "(0u32..300).filter_map(char::from_u32).filter(|c| std::path::is_separator(*c)).chain([std::path::MAIN_SEPARATOR]).collect::<String>() + std::path::MAIN_SEPARATOR_STR",
        "var all = new StringBuilder(); for (int c = 0; c < 300; c++) if (Paths.isSeparator(c)) all.append((char) c); return all.append((char) Paths.MAIN_SEPARATOR) + Paths.MAIN_SEPARATOR_STR;")
    add(f"{BUF}::new", "grows", "let mut p = PathBuf::new(); let mut out = kept(p.clone()); for i in 0..6 { p.push(\"abcde\"); out += &format!(\" {}\", p.capacity()); } p.shrink_to(40); out += &format!(\" {}\", p.capacity()); p.shrink_to_fit(); "
        "out += &format!(\" {}\", p.capacity()); p.clear(); out + &kept(p)",
        "var p = new PathBuf(); String out = kept(p.clone()); for (int i = 0; i < 6; i++) { p.push(\"abcde\"); out += \" \" + p.capacity(); } p.shrinkTo(40); out += \" \" + p.capacity(); p.shrinkToFit(); "
        "out += \" \" + p.capacity(); p.clear(); return out + kept(p);")
    add(f"{BUF}::with_capacity", "reserve", "let mut p = PathBuf::with_capacity(10); let a = p.capacity(); p.reserve(11); let b = p.capacity(); p.reserve_exact(50); format!(\"{a} {b} {} {:?} {}\", p.capacity(), p.try_reserve(usize::MAX), p.try_reserve_exact(60).is_ok())",
        "var p = PathBuf.withCapacity(10); long a = p.capacity(); p.reserve(11); long b = p.capacity(); p.reserveExact(50); return a + \" \" + b + \" \" + p.capacity() + \" Err(\" + p.tryReserve(-1).unwrapErr().debug() + \") \" + p.tryReserveExact(60).isOk();")
    add(f"{BUF}::reserve", "too much", "let mut p = PathBuf::from(\"a\"); p.reserve(usize::MAX); String::new()", "var p = PathBuf.from(\"a\"); p.reserve(-1); return \"\";")
    add("core::iter::FromIterator::from_iter", "ancestors", "Path::new(\"a/b/c\").ancestors().collect::<PathBuf>().display().to_string().replace('\\\\', \"/\")",
        "return PathBuf.fromIter(new Path(\"a/b/c\").ancestors()).toString().replace('\\\\', '/');")
    add("core::iter::Extend::extend", "ancestors", "let mut p = PathBuf::from(\"x\"); p.extend(Path::new(\"/a/b\").ancestors()); p.display().to_string()", "var p = PathBuf.from(\"x\"); p.extend(new Path(\"/a/b\").ancestors()); return p.toString();")
    add(f"{BUF}::into_os_string", "text", "let p = PathBuf::from(OsString::from(\"a/b\")); let mut p = PathBuf::from(p.into_os_string()); p.as_mut_os_string().push(\"!\"); format!(\"{} {}\", p.display(), PathBuf::from(String::from(\"s\")) == PathBuf::from(\"s\"))",
        "var p = PathBuf.fromOsString(OsString.from(\"a/b\")); p = PathBuf.fromOsString(p.intoOsString()); p.asMutOsString().push(\"!\"); return p + \" \" + PathBuf.fromString(Str.toOwned(\"s\")).eq(PathBuf.from(\"s\"));")

    for index, text in enumerate(NAMED):
        r, j = rust_text(text), java_text(text)
        add(f"{OS}::len", f"{index}", f"let s = OsStr::new({r}); format!(\"{{}} {{}} {{}} {{}} {{:?}}\", s.len(), s.is_empty(), s.is_ascii(), s.to_str() == Some({r}), s.as_encoded_bytes())",
            f"var s = new OsStr({j}); return s.len() + \" \" + s.isEmpty() + \" \" + s.isAscii() + \" \" + s.toStr().unwrap().equals({j}) + \" \" + unsigned(s.asEncodedBytes());")
        add(f"{OS}::to_ascii_uppercase", f"{index}", f"let s = OsStr::new({r}); let mut m = s.to_os_string(); m.make_ascii_lowercase(); let l = m.clone(); m.make_ascii_uppercase(); format!(\"{{}} {{}} {{}} {{}} {{}}\", s.to_ascii_uppercase().display(), "
            "s.to_ascii_lowercase().display(), m.display(), l.display(), s.eq_ignore_ascii_case(&l))",
            f"var s = new OsStr({j}); var m = s.toOsString(); m.makeAsciiLowercase(); var l = m.clone(); m.makeAsciiUppercase(); return s.toAsciiUppercase() + \" \" + s.toAsciiLowercase() + \" \" + m + \" \" + l + \" \" + s.eqIgnoreAsciiCase(l.asOsStr());")
    for index, units in enumerate(WIDE):
        w = ", ".join(f"0x{unit:x}" for unit in units)
        add(f"{OS}::to_string_lossy", f"Windows {index}", f"let s = wide(&[{w}]); format!(\"{{}} {{}} {{}} {{}} {{:?}} {{}}\", s.to_string_lossy(), s.len(), s.to_str().is_some(), s.is_ascii(), s.as_encoded_bytes(), s.clone().into_string().is_ok())",
            f"var s = wide({w}); return s.toStringLossy() + \" \" + s.len() + \" \" + s.toStr().isSome() + \" \" + s.isAscii() + \" \" + unsigned(s.asEncodedBytes()) + \" \" + s.toOsString().intoString().isOk();")
        for second, others in enumerate(WIDE + [[0xFFFD], [0x61], [0xE000]]):
            v = ", ".join(f"0x{unit:x}" for unit in others)
            add("core::cmp::Ord::cmp", f"Windows names {index} {second}", f"let (a, b) = (wide(&[{w}]), wide(&[{v}])); let mut j = a.clone(); j.push(&b); format!(\"{{:?}} {{}} {{}} {{:?}} {{}}\", a.cmp(&b), a == b, j.len(), j.as_encoded_bytes(), j.capacity() >= j.len())",
                f"OsStr a = wide({w}), b = wide({v}); var j = a.toOsString(); j.push(b); return a.cmp(b) + \" \" + a.eq(b) + \" \" + j.asOsStr().len() + \" \" + unsigned(j.intoEncodedBytes().asSlice()) + \" \" + (j.capacity() >= j.asOsStr().len());")
    add(f"{STRING}::into_string", "capacity", "let mut s = OsString::with_capacity(20); s.push(\"abc\"); let t = s.into_string().unwrap(); format!(\"{t} {} {}\", t.capacity(), OsString::from(t.clone()).capacity())",
        "var s = OsString.withCapacity(20); s.push(\"abc\"); var t = s.intoString().unwrap(); return t + \" \" + t.capacity() + \" \" + OsString.fromString(Str.toOwned(t.asStr())).capacity();")
    add(f"{STRING}::push", "grows", "let mut s = OsString::new(); let mut out = String::new(); for i in 0..7 { s.push(\"caf\\u{e9}\"); out += &format!(\"{} \", s.capacity()); } s.reserve(100); out + &s.capacity().to_string()",
        "var s = new OsString(); String out = \"\"; for (int i = 0; i < 7; i++) { s.push(\"caf\\u00e9\"); out += s.capacity() + \" \"; } s.reserve(100); return out + s.capacity();")
    return found


HELPERS += """
    private static String unsigned(SliceU8 bytes) {
        StringBuilder out = new StringBuilder("[");
        for (long index = 0; index < bytes.len(); index++) out.append(index == 0 ? "" : ", ").append(bytes.index(index) & 0xff);
        return out.append("]").toString();
    }
"""
