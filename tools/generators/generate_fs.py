"""Generate the files of std::fs: File, OpenOptions, the metadata, the directories and the functions of the module.

Source, rust-src 1.94.1: std/src/fs.rs, std/src/sys/fs/{mod,windows,unix}.rs and std/src/sys/fs/windows/remove_dir_all.rs.

On the JVM the work is done by runtime/support/Disk.java and OpenFile.java over java.nio.file, and DiskErrors.java finds the
code of the system for Java's exceptions. Native code calls Rust's own functions. The functions that take what is AsRef<Path>
have a form for a String and one for a Path; the two-path functions take both as the same.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_forms import AS_PATH, AS_PATHS, Forms, result
from generate_stream import IO
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustFilesTest.java")
VECTORS = families.VECTORS.with_name("rust-files.tsv")
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
FS = Forms("std::fs::", {"File": "File", "OpenOptions": "OpenOptions", "Metadata": "Metadata", "FileType": "FileType", "Permissions": "Permissions", "FileTimes": "FileTimes",
                         "DirBuilder": "DirBuilder", "DirEntry": "DirEntry", "ReadDir": "ReadDir", "FileTryLockError": "TryLockError"})
MODULE = Forms("std::fs::", {"Fs": "Fs"})
EQ, CLONE, NEXT, FROM = "core::cmp::PartialEq::eq", "core::clone::Clone::clone", "core::iter::Iterator::next", "core::convert::From::from"
OVERRIDE = "@Override public "
UNIT, LONG = "Result<Tuple0, IoError>", "Result<Long, IoError>"
PATH = "S: AsRef<std::path::Path>"
TRIED = "core::result::Result<(), std::fs::TryLockError>"
BY_PATH = "Java has no handle of the system: the file is found again by the path that it was opened with"
OPEN_LOCK = "Java locks a file for one alone only if it is open for writing; otherwise the error is Unsupported"


def file():
    add = FS.add

    def opens(name, java, adapted=""):
        add("File", name, f"static Result<File, IoError> {java}(String path)", f"return {OPENED[name]}.open(path);", (["a0: S"], result("std::fs::File"), f"std::fs::File::{name}(a0)"),
            generics=[PATH], adapted=AS_PATH, overloads=[("Path path", "path.text()")])

    opens("open", "open")
    opens("create", "create")
    opens("create_new", "createNew")
    add("File", "options", "static OpenOptions options()", "return new OpenOptions();", ([], "std::fs::OpenOptions", "std::fs::File::options()"), fallible=False)
    lent = "a0: &std::fs::File"
    for name, java, flag in (("sync_all", "syncAll", "true"), ("sync_data", "syncData", "false")):
        add("File", name, f"{UNIT} {java}()", f"return open.sync({flag});", ([lent], result(), f"a0.{name}()"))
    for name, java, shared in (("lock", "lock", "false"), ("lock_shared", "lockShared", "true")):
        add("File", name, f"{UNIT} {java}()", f"var taken = open.lock({shared}, true);\n        return taken.isErr() ? Result.err(taken.unwrapErr()) : Result.ok(Tuple0.UNIT);",
            ([lent], result(), f"a0.{name}()"), adapted=OPEN_LOCK if shared == "false" else "")
    for name, java, shared in (("try_lock", "tryLock", "false"), ("try_lock_shared", "tryLockShared", "true")):
        add("File", name, f"Result<Tuple0, FileTryLockError> {java}()", f"""var taken = open.lock({shared}, false);
        if (taken.isErr()) return Result.err(FileTryLockError.error(taken.unwrapErr()));
        return taken.unwrap() ? Result.ok(Tuple0.UNIT) : Result.err(FileTryLockError.WouldBlock);""", ([lent], TRIED, f"a0.{name}()"), adapted=OPEN_LOCK if shared == "false" else "")
    add("File", "unlock", f"{UNIT} unlock()", "return open.unlock();", ([lent], result(), "a0.unlock()"))
    add("File", "set_len", f"{UNIT} setLen(long size)", "return open.length(size);", ([lent, "a1: i64"], result(), "a0.set_len(a1 as u64)"))
    add("File", "metadata", "Result<Metadata, IoError> metadata()", "return open.attributes().map(Metadata::new);", ([lent], result("std::fs::Metadata"), "a0.metadata()"), adapted=BY_PATH)
    add("File", "try_clone", "Result<File, IoError> tryClone()", "return Result.ok(new File(open.shared()));", ([lent], result("std::fs::File"), "a0.try_clone()"))
    add("File", "set_permissions", f"{UNIT} setPermissions(Permissions perm)", "return open.permissions(perm.mode());", ([lent, "a1: std::fs::Permissions"], result(), "a0.set_permissions(a1)"),
        adapted=BY_PATH, moves="rest")
    add("File", "set_times", f"{UNIT} setTimes(FileTimes times)", "return times.set(open);", ([lent, "a1: std::fs::FileTimes"], result(), "a0.set_times(a1)"), adapted=BY_PATH)
    add("File", "set_modified", f"{UNIT} setModified(SystemTime time)", "return new FileTimes().setModified(time).set(open);", ([lent, "a1: std::time::SystemTime"], result(), "a0.set_modified(a1)"), adapted=BY_PATH)

    def own(trait, name, declaration, body):
        add("File", f"std::io::{trait}::{name}", declaration, body, part="std::fs::File", visibility=OVERRIDE)
        FS.same("File", trait, declaration.split("(")[0].split()[-1], rows=IO.rows)

    own("Read", "read", f"{LONG} read(SliceMutU8 buf)", "return open.read(buf);")
    own("Read", "read_to_end", f"{LONG} readToEnd(VecU8 buf)", """long rest = open.rest();
        var grown = buf.tryReserve(Math.max(rest, 0));
        return grown.isErr() ? Result.err(IoError.fromTryReserveError(grown.unwrapErr())) : Streams.readToEnd(this, buf, rest);""")
    own("Read", "read_to_string", f"{LONG} readToString(RustString buf)", """long rest = open.rest();
        var grown = buf.tryReserve(Math.max(rest, 0));
        return grown.isErr() ? Result.err(IoError.fromTryReserveError(grown.unwrapErr())) : Streams.appendTo(buf, bytes -> Streams.readToEnd(this, bytes, rest));""")
    own("Write", "write", f"{LONG} write(SliceU8 buf)", "return open.write(buf);")
    own("Write", "flush", f"{UNIT} flush()", "return Result.ok(Tuple0.UNIT);")
    own("Seek", "seek", f"{LONG} seek(SeekFrom pos)", "return open.seek(pos);")
    FS.plain("File", """
    /** This file itself. Not a Rust function. */
    @Override public File self() {
        return this;
    }

    /** This file, lent, as {@code by_ref} of {@code Read} and of {@code Write}: the end of what is given here closes nothing. */
    @Override public File byRef() {
        return new File(open, true);
    }

    /** The end of this file: the last of its clones closes it. */
    @Override public void dropped() {
        if (!gone && !lent) open.close();
        gone = true;
    }
""")
    FS.same("File", "Read", "byRef", rows=IO.rows)


OPENED = {"open": "new OpenOptions().read(true)", "create": "new OpenOptions().write(true).create(true).truncate(true)", "create_new": "new OpenOptions().read(true).write(true).createNew(true)"}
OPTIONS = (("read", "read"), ("write", "write"), ("append", "append"), ("truncate", "truncate"), ("create", "create"), ("create_new", "createNew"))


def options():
    add = FS.add
    chained = "&mut std::fs::OpenOptions"
    add("OpenOptions", "new", "OpenOptions()", "", ([], "std::fs::OpenOptions", "std::fs::OpenOptions::new()"), fallible=False)
    for name, java in OPTIONS:
        add("OpenOptions", name, f"OpenOptions {java}(boolean {java})", f"this.{java} = {java};\n        return this;",
            ([f"a0: {chained}", "a1: bool"], chained, f"a0.{name}(a1)"), fallible=False)
    add("OpenOptions", "open", "Result<File, IoError> open(String path)", "return Disk.open(path, read, write, append, truncate, create, createNew).map(File::new);",
        (["a0: &std::fs::OpenOptions", "a1: S"], result("std::fs::File"), "a0.open(a1)"), generics=[PATH], adapted=AS_PATH, overloads=[("Path path", "path.text()")])
    add("OpenOptions", CLONE, "OpenOptions clone()", "return new OpenOptions().read(read).write(write).append(append).truncate(truncate).create(create).createNew(createNew);",
        (["a0: &std::fs::OpenOptions"], "std::fs::OpenOptions", "a0.clone()"), fallible=False)

    add("DirBuilder", "new", "DirBuilder()", "", ([], "std::fs::DirBuilder", "std::fs::DirBuilder::new()"), fallible=False)
    add("DirBuilder", "recursive", "DirBuilder recursive(boolean recursive)", "this.recursive = recursive;\n        return this;",
        (["a0: &mut std::fs::DirBuilder", "a1: bool"], "&mut std::fs::DirBuilder", "a0.recursive(a1)"), fallible=False)
    add("DirBuilder", "create", f"{UNIT} create(String path)", "return recursive ? Fs.createDirAll(path) : Fs.createDir(path);",
        (["a0: &std::fs::DirBuilder", "a1: S"], result(), "a0.create(a1)"), generics=[PATH], adapted=AS_PATH, overloads=[("Path path", "path.text()")])


def facts():
    add = FS.add
    data, kind, perm, times = "a0: &std::fs::Metadata", "a0: std::fs::FileType", "std::fs::Permissions", "std::fs::FileTimes"
    add("Metadata", "file_type", "FileType fileType()", "return new FileType(found.kind);", ([data], "std::fs::FileType", "a0.file_type()"), fallible=False)
    for name, java, test in (("is_dir", "isDir", "DIRECTORY"), ("is_file", "isFile", "FILE"), ("is_symlink", "isSymlink", "SYMLINK")):
        add("Metadata", name, f"boolean {java}()", f"return found.kind == Disk.{test};", ([data], "bool", f"a0.{name}()"), fallible=False)
        add("FileType", name, f"boolean {java}()", f"return kind == Disk.{test};", ([kind], "bool", f"a0.{name}()"), fallible=False)
    add("FileType", EQ, "boolean eq(FileType other)", "return equals(other);", ([kind, "a1: std::fs::FileType"], "bool", "a0 == a1"), fallible=False)
    add("Metadata", "len", "long len()", "return found.length;", ([data], "i64", "a0.len() as i64"), fallible=False)
    add("Metadata", "permissions", "Permissions permissions()", "return new Permissions(found.mode);", ([data], perm, "a0.permissions()"), fallible=False)
    for name in ("modified", "accessed", "created"):
        add("Metadata", name, f"Result<SystemTime, IoError> {name}()", ("" if name != "created" else "if (found.created == null) return Result.err(IoError.simple(dev.rjc.rust.std.io.ErrorKind.Unsupported, \"creation time is not available on this platform currently\")); ")
            + f"return Result.ok(SystemTime.of(found.{name}));", ([data], result("std::time::SystemTime"), f"a0.{name}()"),
            adapted="; ".join((["older versions of Java do not tell it on Linux, which is an error of the kind Unsupported; where only the disk keeps no such time Rust gives an error and Java the time of the last change"] if name == "created" else [])
                                 + ["Java 11 and older cut the time of a file to microseconds on Windows, and Java 8 to seconds on macOS"]))
    add("Metadata", CLONE, "Metadata clone()", "return this;", ([data], "std::fs::Metadata", "a0.clone()"), fallible=False)
    add("Permissions", "readonly", "boolean readonly()", "return (mode & 0222) == 0;", ([f"a0: &{perm}"], "bool", "a0.readonly()"), fallible=False)
    add("Permissions", "set_readonly", "void setReadonly(boolean readonly)", "mode = readonly ? mode & ~0222 : mode | 0222;", ([f"a0: &mut {perm}", "a1: bool"], "()", "a0.set_readonly(a1)"), fallible=False)
    add("Permissions", EQ, "boolean eq(Permissions other)", "return equals(other);", ([f"a0: &{perm}", f"a1: &{perm}"], "bool", "a0 == a1"), fallible=False)
    add("Permissions", CLONE, "Permissions clone()", "return new Permissions(mode);", ([f"a0: &{perm}"], perm, "a0.clone()"), fallible=False)
    add("FileTimes", "new", "FileTimes()", "this(null, null);", ([], times, f"{times}::new()"), fallible=False)
    for name, java, made in (("set_accessed", "setAccessed", "modified, t"), ("set_modified", "setModified", "t, accessed")):
        add("FileTimes", name, f"FileTimes {java}(SystemTime t)", f"return new FileTimes({made});", ([f"a0: {times}", "a1: std::time::SystemTime"], times, f"a0.{name}(a1)"), fallible=False)

    entry = "a0: &std::fs::DirEntry"
    add("DirEntry", "path", "PathBuf path()", "return root.join(name);", ([entry], "std::path::PathBuf", "a0.path()"))
    add("DirEntry", "file_name", "OsString fileName()", "return OsString.from(name);", ([entry], "std::ffi::OsString", "a0.file_name()"))
    add("DirEntry", "metadata", "Result<Metadata, IoError> metadata()", "return Fs.symlinkMetadata(path().asPath());", ([entry], result("std::fs::Metadata"), "a0.metadata()"))
    add("DirEntry", "file_type", "Result<FileType, IoError> fileType()", "return metadata().map(Metadata::fileType);", ([entry], result("std::fs::FileType"), "a0.file_type()"))
    add("ReadDir", NEXT, "Option<Result<DirEntry, IoError>> next()", "return at == names.size() ? Option.none() : Option.some(Result.ok(new DirEntry(root, names.get(at++))));",
        part="std::fs::ReadDir", visibility=OVERRIDE)
    FS.rows.append(families.Row("dev.rjc.rust.ReadDir", "next", 0, True, True, "__rjc_str_iter_next", "", False))
    add("FileTryLockError", FROM, "IoError intoIoError()", "return error == null ? IoError.from(ErrorKind.WouldBlock) : error;", (["a0: std::fs::TryLockError"], "std::io::Error", "a0.into()"),
        part="std::io::Error", instance="From<TryLockError>", moves=True, fallible=False, adapted="Rust converts into an io::Error by From")


def module():
    add, data = MODULE.add, "std::fs::Metadata"

    def one(name, java, kind, body, rust, code=None, generics=(), more=(), java_more="", passed=""):
        add("Fs", f"std::fs::{name}", f"static Result<{kind}, IoError> {java}(String path{java_more})", body, (["a0: S", *more], result(rust), code or f"std::fs::{name}(a0)"),
            generics=[PATH, *generics], adapted=AS_PATH, overloads=[(f"Path path{java_more}", f"path.text(){passed}")], moves="rest" if name == "set_permissions" else False)

    one("read", "read", "VecU8", """var opened = File.open(path);
        if (opened.isErr()) return Streams.failed(opened);
        File file = opened.unwrap();
        try {
            long size = file.size();
            var bytes = new VecU8();
            var grown = bytes.tryReserveExact(Math.max(size, 0));
            if (grown.isErr()) return Result.err(IoError.fromTryReserveError(grown.unwrapErr()));
            var read = Streams.readToEnd(file, bytes, size);
            return read.isErr() ? Streams.failed(read) : Result.ok(bytes);
        } finally {
            file.dropped();
        }""", "Vec<u8>")
    one("read_to_string", "readToString", "RustString", """var bytes = read(path);
        if (bytes.isErr()) return Streams.failed(bytes);
        var text = new RustString();
        VecU8 found = bytes.unwrap();
        if (Utf8Error.check(found.array(), (int) found.len()) != null) return Result.err(Streams.invalidUtf8());
        text.hold(found.array(), (int) found.len());
        return Result.ok(text);""", "String")
    one("write", "write", "Tuple0", """var created = File.create(path);
        if (created.isErr()) return Streams.failed(created);
        File file = created.unwrap();
        try {
            return file.writeAll(contents);
        } finally {
            file.dropped();
        }""", "()", "std::fs::write(a0, a1)", more=["a1: &[u8]"], java_more=", SliceU8 contents", passed=", contents")
    for name, java, call in (("remove_file", "removeFile", "removeFile"), ("remove_dir", "removeDir", "removeDir"), ("remove_dir_all", "removeDirAll", "removeAll"), ("create_dir", "createDir", "createDir")):
        one(name, java, "Tuple0", f"return Disk.{call}(path);", "()")
    one("create_dir_all", "createDirAll", "Tuple0", """Path whole = new Path(path);
        if (path.isEmpty() || whole.parent().isNone()) return Result.ok(Tuple0.UNIT);
        var missing = new ArrayList<Path>();
        for (Path one = whole; one != null; one = one.parent().isSome() ? one.parent().unwrap() : null) {
            if (one.text().isEmpty() || one.parent().isNone()) break;
            var made = createDir(one);
            if (made.isOk()) break;
            if (made.unwrapErr().kind() == ErrorKind.NotFound) missing.add(one);
            else if (made.unwrapErr().kind() == ErrorKind.AlreadyExists && one.isDir()) break;
            else return made;
        }
        for (int index = missing.size() - 1; index >= 0; index--) {
            var made = createDir(missing.get(index));
            if (made.isErr() && (made.unwrapErr().kind() != ErrorKind.AlreadyExists || !missing.get(index).isDir())) return made;
        }
        return Result.ok(Tuple0.UNIT);""", "()")
    one("metadata", "metadata", "Metadata", "return Disk.attributes(path, true).map(Metadata::new);", data)
    one("symlink_metadata", "symlinkMetadata", "Metadata", "return Disk.attributes(path, false).map(Metadata::new);", data)
    one("canonicalize", "canonicalize", "PathBuf", "return Disk.canonicalize(path).map(PathBuf::from);", "std::path::PathBuf")
    one("read_link", "readLink", "PathBuf", "return Disk.readLink(path).map(PathBuf::from);", "std::path::PathBuf")
    one("read_dir", "readDir", "ReadDir", "return Disk.list(path).map(names -> new ReadDir(new Path(path), names));", "std::fs::ReadDir")
    one("exists", "exists", "Boolean", "return Disk.exists(path);", "bool")
    one("set_permissions", "setPermissions", "Tuple0", "return Disk.permissions(path, perm.mode());", "()", "std::fs::set_permissions(a0, a1)", more=["a1: std::fs::Permissions"],
        java_more=", Permissions perm", passed=", perm")
    for name, java, kind, rust, body in (("rename", "rename", "Tuple0", "()", "return Disk.rename(from, to);"), ("copy", "copy", "Long", "i64", "return Disk.copy(from, to);"),
                                         ("hard_link", "hardLink", "Tuple0", "()", "return Disk.hardLink(from, to);"), ("soft_link", "softLink", "Tuple0", "()", "return Disk.softLink(from, to);")):
        code = "{ #[allow(deprecated)] std::fs::soft_link(a0, a1) }" if name == "soft_link" else f"std::fs::{name}(a0, a1)" + (".map(|n| n as i64)" if rust == "i64" else "")
        add("Fs", f"std::fs::{name}", f"static Result<{kind}, IoError> {java}(String from, String to)", body, (["a0: S", "a1: T"], result(rust), code),
            generics=[PATH, "T: AsRef<std::path::Path>"], adapted=AS_PATHS, overloads=[("Path from, Path to", "from.text(), to.text()")])


options()
file()
facts()
module()


# ---- classes -------------------------------------------------------------------------------------------------

IMPORTS = """import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.support.Disk;
import dev.rjc.runtime.support.OpenFile;
import dev.rjc.runtime.support.Streams;
import dev.rjc.upstream.Rust;
import java.util.ArrayList;
import java.util.List;
"""


def classes(items):
    import re

    def made(java, about, head, fields="", more="", forms=FS, traits=(), missing=None, adapted="", tagged=True):
        rust = forms.rust(java)
        tag = families.rust_tag([rust] + families.impl_ids(items, rust, traits, required=traits), adapted=adapted, missing=missing) + "\n" if tagged else ""
        text = f"""
/**
{"".join(f" * {line}".rstrip() + chr(10) for line in about.strip().splitlines())} */
{tag}public final class {head} {{
{fields}{forms.body(java)}
{more and chr(10) + more}}}
"""
        return HEAD + "".join(f"{line}\n" for line in IMPORTS.splitlines() if re.search(rf"\b{line[:-1].rsplit('.', 1)[1]}\b", text)) + text

    def equal(java, field):
        return f"""    @Override public boolean equals(Object other) {{
        return other instanceof {java} && (({java}) other).{field} == {field};
    }}

    @Override public int hashCode() {{
        return {field};
    }}
"""

    same, copied, value = ("core::cmp::PartialEq", "core::cmp::Eq"), ("core::clone::Clone", "core::marker::Copy"), ("core::clone::Clone",)
    from generate_stream import FORMATTED, VECTORED
    return {
        "File": made("File", """Rust's {@code std::fs::File}: an open file, read and written at its position. {@link #open} reads one, {@link #create} writes one, and
{@link OpenOptions} does everything else.

<p>Rust closes a file when its variable ends. The JVM sees no such end: {@link Mem#drop} closes it at once, and its lock with it; a file that
is forgotten is closed when the JVM collects it.""", "File implements Read<File>, Write<File>, Seek, Counted", """    private final OpenFile open;
    private final boolean lent;
    private boolean gone;

    File(OpenFile open) {
        this(open, false);
    }

    private File(OpenFile open, boolean lent) {
        this.open = open;
        this.lent = lent;
    }

    /** The length of the file, or -1 if it is not known. */
    long size() {
        return open.rest();
    }

""", traits=("std::io::Read", "std::io::Write", "std::io::Seek"), missing={"#write_vectored": VECTORED}),
        "OpenOptions": made("OpenOptions", "Rust's {@code std::fs::OpenOptions}: how a file is opened: {@code new OpenOptions().append(true).create(true).open(\"log.txt\")}.", "OpenOptions",
                            "    private boolean read, write, append, truncate, create, createNew;\n\n", traits=value),
        "Metadata": made("Metadata", "Rust's {@code std::fs::Metadata}: what the system knows about a file, as it was when it was asked.", "Metadata",
                         "    private final Disk.Attributes found;\n\n    Metadata(Disk.Attributes found) {\n        this.found = found;\n    }\n\n", traits=value),
        "FileType": made("FileType", "Rust's {@code std::fs::FileType}: whether a name is a file, a directory or a link.", "FileType",
                         "    private final int kind;\n\n    FileType(int kind) {\n        this.kind = kind;\n    }\n\n", equal("FileType", "kind"), traits=same + copied + ("core::hash::Hash",)),
        "Permissions": made("Permissions", "Rust's {@code std::fs::Permissions}: who may do what with a file. All systems know whether it may be written.", "Permissions",
                            "    private int mode;\n\n    Permissions(int mode) {\n        this.mode = mode;\n    }\n\n    int mode() {\n        return mode;\n    }\n\n", equal("Permissions", "mode"), traits=same + value),
        "FileTimes": made("FileTimes", "Rust's {@code std::fs::FileTimes}: the times that {@link File#setTimes} sets. It does not change: each function gives a new value, as in Rust.", "FileTimes",
                          "    private final SystemTime modified, accessed;          // null: the time stays\n\n    private FileTimes(SystemTime modified, SystemTime accessed) {\n        this.modified = modified;\n        this.accessed = accessed;\n    }\n\n",
                          """    Result<Tuple0, IoError> set(OpenFile file) {
        for (SystemTime time : new SystemTime[] {accessed, modified}) {
            if (time != null && time.zero()) return Result.err(IoError.simple(ErrorKind.InvalidInput, "cannot set file timestamp to 0"));
        }
        return file.times(modified == null ? null : modified.fileTime(), accessed == null ? null : accessed.fileTime());
    }
""", traits=copied),
        "DirBuilder": made("DirBuilder", "Rust's {@code std::fs::DirBuilder}: makes directories, those above too if it is recursive.", "DirBuilder", "    private boolean recursive;\n\n"),
        "DirEntry": made("DirEntry", "Rust's {@code std::fs::DirEntry}: one name in a directory, which {@link ReadDir} gives.", "DirEntry",
                         "    private final Path root;\n    private final String name;\n\n    DirEntry(Path root, String name) {\n        this.root = root;\n        this.name = name;\n    }\n\n"),
        "ReadDir": made("ReadDir", "Rust's {@code std::fs::ReadDir}, which {@link Fs#readDir} gives: the names in a directory, in the order of the system. Here they are all read at once,\nso that nothing stays open.",
                        "ReadDir implements Iterator<Result<DirEntry, IoError>, ReadDir>", "    private final Path root;\n    private final List<String> names;\n    private int at;\n\n    ReadDir(Path root, List<String> names) {\n        this.root = root;\n        this.names = names;\n    }\n\n",
                        traits=("core::iter::Iterator",), adapted="Java has no associated type: the item type is the first type argument of Iterator"),
        "FileTryLockError": made("FileTryLockError", "Rust's {@code std::fs::TryLockError}: why {@link File#tryLock} got no lock. ({@link TryLockError} is that of a Mutex.)", "FileTryLockError", """    /** Another file or program has the lock. */
    @Rust("std::fs::TryLockError::WouldBlock")
    public static final FileTryLockError WouldBlock = new FileTryLockError(null);

    private final IoError error;

    private FileTryLockError(IoError error) {
        this.error = error;
    }

    static FileTryLockError error(IoError error) {
        return new FileTryLockError(error);
    }

    /** The error of the system in Rust's variant {@code Error}, if it is that one. Not a Rust function. */
    public Option<IoError> error() {
        return error == null ? Option.none() : Option.some(error);
    }

""", """    /** As Rust's {@code Display} prints it. */
    @Override public String toString() {
        return "lock acquisition failed " + (error == null ? "because the operation would block" : "due to I/O error");
    }
""", traits=("core::fmt::Display",)),
        "Fs": made("Fs", "The functions of Rust's module {@code std::fs}.", "Fs", "    private Fs() {}\n\n", forms=MODULE, tagged=False),
    }


# ---- native forms ------------------------------------------------------------------------------------------

LATER = "<assigned before use>"
NATIVE_TYPES = tuple((f"dev.rjc.rust.{java}", (f"std::fs::{FS.types[java]}", initial, access)) for java, initial, access in (
    ("File", LATER, "owned"), ("OpenOptions", "std::fs::OpenOptions::new()", "owned"), ("Metadata", LATER, "owned"), ("FileType", LATER, "copy"), ("Permissions", LATER, "owned"),
    ("FileTimes", "std::fs::FileTimes::new()", "copy"), ("DirBuilder", "std::fs::DirBuilder::new()", "owned"), ("DirEntry", LATER, "owned"), ("ReadDir", LATER, "owned"), ("FileTryLockError", LATER, "owned")))
ITEMS = ("Result<std::fs::DirEntry, std::io::Error>",)
# The error inside, and the variant without one.
FS.row("FileTryLockError", "WouldBlock", [], "std::fs::TryLockError", "std::fs::TryLockError::WouldBlock", -1, False, fallible=False)


# ---- tests ---------------------------------------------------------------------------------------------------

from generate_fs_cases import HELPERS, RUST_PRELUDE, cases      # noqa: E402  the table alone, as it is long

TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs std::fs on directories of its own (tools/generators/generate_fs.py).", rust_prelude=RUST_PRELUDE, java_helpers=HELPERS, system="Windows")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = FS.members + MODULE.members
        generate_cases.check_usable(items, everything)
        texts = classes(items)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in texts.items()}}
        self.rust_types = {**{java: FS.rust(java) for java in FS.types}, "Fs": "std::fs::Fs"}
        self.count = self.rules = len(everything)
        self.classes = len(texts)
        self.rows, self.types = FS.rows + MODULE.rows, NATIVE_TYPES

    def rust_program(self):
        return TABLE.rust_programs()
