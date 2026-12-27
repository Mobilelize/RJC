"""The test cases of std::fs. tools/generators/generate_fs.py uses them.

Every case works in a new directory of its own below the temporary one, which `at(name)` names a file of and which is removed
after it. The codes of the errors differ between the systems, so the expected values are those of the system they were made on.
"""

from generate_cases import Case

RUST_PRELUDE = r"""use std::fs::{self, DirBuilder, File, FileTimes, OpenOptions};
use std::io::{self, BufRead, BufReader, BufWriter, ErrorKind, Read, Seek, SeekFrom, Write};
use std::path::{Path, PathBuf};
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use std::sync::atomic::{AtomicU32, Ordering::SeqCst};

struct Place(PathBuf);

static COUNT: AtomicU32 = AtomicU32::new(0);

fn place() -> Place {
    let made = std::env::temp_dir().join(format!("rjc-fs-{}-{}", std::process::id(), COUNT.fetch_add(1, SeqCst)));
    fs::create_dir(&made).unwrap();
    Place(made)
}

impl Place {
    fn at(&self, name: &str) -> PathBuf { self.0.join(name) }
    fn file(&self, name: &str, text: &str) -> PathBuf { let path = self.at(name); fs::write(&path, text).unwrap(); path }
    /// Everything below, with the sizes.
    fn all(&self) -> String { let mut out = Vec::new(); walk(&self.0, "", &mut out); out.sort(); out.join(" ") }
}

impl Drop for Place { fn drop(&mut self) { let _ = fs::remove_dir_all(&self.0); } }

fn walk(dir: &Path, before: &str, out: &mut Vec<String>) {
    for entry in fs::read_dir(dir).unwrap() {
        let entry = entry.unwrap();
        let name = format!("{before}{}", entry.file_name().display());
        if entry.file_type().unwrap().is_dir() { out.push(format!("{name}/")); walk(&entry.path(), &format!("{name}/"), out); }
        else { out.push(format!("{name}:{}", entry.metadata().unwrap().len())); }
    }
}

fn e<T: std::fmt::Debug>(result: io::Result<T>) -> String {
    match result { Ok(value) => format!("{value:?}"), Err(error) => format!("<{:?} {:?} {}>", error.kind(), error.raw_os_error(), if error.raw_os_error().is_some() { String::new() } else { error.to_string() }) }
}

fn o<T>(result: io::Result<T>) -> String { e(result.map(|_| ())) }

fn l(result: Result<(), fs::TryLockError>) -> String { match result { Ok(()) => "ok".into(), Err(error) => format!("{error}") } }

"""

HELPERS = r"""
    /** A directory for one case. */
    static final class Where implements AutoCloseable {
        private static final java.util.concurrent.atomic.AtomicInteger COUNT = new java.util.concurrent.atomic.AtomicInteger();
        final PathBuf root;

        Where() {
            root = new Path(System.getProperty("java.io.tmpdir")).join("rjc-fs-java-" + System.nanoTime() + "-" + COUNT.getAndIncrement());
            Fs.createDir(root.asPath()).unwrap();
        }

        Path at(String name) {
            return root.asPath().join(name).asPath();
        }

        Path file(String name, String text) {
            Path path = at(name);
            Fs.write(path, Str.asBytes(text)).unwrap();
            return path;
        }

        String all() {
            var out = new java.util.ArrayList<String>();
            walk(root.asPath(), "", out);
            java.util.Collections.sort(out);
            return String.join(" ", out);
        }

        @Override public void close() {
            Fs.removeDirAll(root.asPath());
        }
    }

    private static void walk(Path dir, String before, java.util.List<String> out) {
        var all = Fs.readDir(dir).unwrap();
        for (var next = all.next(); next.isSome(); next = all.next()) {
            var entry = next.unwrap().unwrap();
            String name = before + entry.fileName();
            if (entry.fileType().unwrap().isDir()) {
                out.add(name + "/");
                walk(entry.path().asPath(), name + "/", out);
            } else {
                out.add(name + ":" + entry.metadata().unwrap().len());
            }
        }
    }

    private static String e(Result<?, IoError> result) {
        if (result.isOk() && result.unwrap() == Tuple0.UNIT) return "()";
        if (result.isOk() && result.unwrap() instanceof RustString) return '"' + ((RustString) result.unwrap()).asStr() + '"';
        if (result.isOk()) return String.valueOf(result.unwrap());
        var error = result.unwrapErr();
        return "<" + error.kind().name() + " " + d(error.rawOsError()) + " " + (error.rawOsError().isSome() ? "" : error) + ">";
    }

    private static String o(Result<?, IoError> result) {
        return result.isOk() ? "()" : e(result);
    }

    private static String l(Result<Tuple0, FileTryLockError> result) {
        return result.isOk() ? "ok" : result.unwrapErr().toString();
    }

    private static SliceU8 lent(String text) {
        return Str.asBytes(text);
    }

    private static SliceMutU8 room(int size) {
        return SliceMutU8.of(new byte[size]);
    }

    private static void close(Object value) {
        dev.rjc.rust.Mem.drop(value);
    }

    /** Java 8 on macOS reads the time of a file in whole seconds (UnixNativeDispatcher.c, prepAttributes). */
    private static final boolean SECONDS = System.getProperty("java.version").startsWith("1.8") && System.getProperty("os.name").startsWith("Mac");

    private static SystemTime time(long secs, int nanos) {
        return SystemTime.UNIX_EPOCH.checkedAdd(new Duration(secs, nanos)).unwrap();
    }
"""

FS, FILE, OPTIONS, PATH = "std::fs::", "std::fs::File::", "std::fs::OpenOptions::", "std::path::Path::"
SHOWN = ("read", "write", "append", "truncate", "create", "create_new")


def camel(name):
    head, *rest = name.split("_")
    return head + "".join(part.title() for part in rest)


def cases():
    found = []

    def add(item, label, rust, java):
        item = item if "::" in item else FS + item
        found.append(Case(item, label, f"let p = place(); {rust}", f"try (var p = new Where()) {{ {java} }}"))

    # Every way to open: a file that is there, one that is not and a directory.
    for bits in range(64):
        on = [name for index, name in enumerate(SHOWN) if bits >> index & 1]
        rust = "OpenOptions::new()" + "".join(f".{name}(true)" for name in on)
        java = "new OpenOptions()" + "".join(f".{camel(name)}(true)" for name in on)
        add(OPTIONS + "open", f"{'+'.join(on) or 'nothing'}", f'p.file("old", "hello"); fs::create_dir(p.at("dir")).unwrap(); let mut out = String::new(); for name in ["old", "new", "dir", "no/new"] {{ match {rust}.open(p.at(name)) {{ '
            'Err(x) => out += &e::<()>(Err(x)), Ok(mut f) => { let a = e(f.write(b"AB")); let b = e(f.stream_position()); let c = e(f.seek(SeekFrom::Start(1))); let d = e(f.write(b"C")); let g = e(f.stream_position()); '
            'f.rewind().unwrap(); let mut s = String::new(); let h = e(f.read_to_string(&mut s)); out += &format!("[{a} {b} {c} {d} {g} {h} {s} {} {} {} {}]", e(f.set_len(2)), e(f.stream_position()), o(f.sync_all()), '
            'o(f.set_modified(UNIX_EPOCH + Duration::from_secs(5)))); } } out += " "; } out + &p.all()',
            f'p.file("old", "hello"); Fs.createDir(p.at("dir")).unwrap(); String out = ""; for (String name : new String[] {{"old", "new", "dir", "no/new"}}) {{ var r = {java}.open(p.at(name)); '
            'if (r.isErr()) out += e(r); else { var f = r.unwrap(); var a = e(f.write(lent("AB"))); var b = e(f.streamPosition()); var c = e(f.seek(SeekFrom.start(1))); var d = e(f.write(lent("C"))); var g = e(f.streamPosition()); '
            'f.rewind().unwrap(); var s = new RustString(); var h = e(f.readToString(s)); out += "[" + a + " " + b + " " + c + " " + d + " " + g + " " + h + " " + s.asStr() + " " + e(f.setLen(2)) + " " + e(f.streamPosition()) + " " + o(f.syncAll()) + " " '
            '+ o(f.setModified(time(5, 0))) + "]"; close(f); } out += " "; } return out + p.all();')

    # One function of a path, over every kind of path.
    paths = ["old", "dir", "none", "no/none", "old/x", "dir/in", "a?b", "a<b", "dir/", "old.", "old ", "dir/../old", "./dir/./in", "a\\0b", "full"]
    setup = 'p.file("old", "hello"); fs::create_dir(p.at("dir")).unwrap(); p.file("dir/in", "abc"); fs::create_dir(p.at("empty")).unwrap(); p.file("full", ""); let mut out = String::new(); '
    jsetup = 'p.file("old", "hello"); Fs.createDir(p.at("dir")).unwrap(); p.file("dir/in", "abc"); Fs.createDir(p.at("empty")).unwrap(); p.file("full", ""); String out = ""; '
    shown = {"read": ("e(fs::read(x).map(|v| (v.len(), v.capacity())).map(|v| format!(\"{} {}\", v.0, v.1)))", "e(Fs.read(x).map(v -> \"\\\"\" + v.len() + \" \" + v.capacity() + \"\\\"\"))"),
             "read_to_string": ("e(fs::read_to_string(x))", "e(Fs.readToString(x))"), "write": ('e(fs::write(x, "new text"))', 'e(Fs.write(x, lent("new text")))'),
             "metadata": ('e(fs::metadata(x).map(|m| format!("{} {} {} {} {}", m.len(), m.is_dir(), m.is_file(), m.is_symlink(), m.permissions().readonly())))',
                          'e(Fs.metadata(x).map(m -> "\\"" + m.len() + " " + m.isDir() + " " + m.isFile() + " " + m.isSymlink() + " " + m.permissions().readonly() + "\\""))'),
             "symlink_metadata": ('e(fs::symlink_metadata(x).map(|m| m.file_type().is_dir()))', 'e(Fs.symlinkMetadata(x).map(m -> m.fileType().isDir()))'),
             "canonicalize": ('e(fs::canonicalize(x).map(|c| c.strip_prefix(fs::canonicalize(&p.0).unwrap()).unwrap().display().to_string().replace(\'\\\\\', "/")))',
                              'e(Fs.canonicalize(x).map(c -> "\\"" + c.asPath().stripPrefix(Fs.canonicalize(p.root.asPath()).unwrap().asPath()).unwrap().display().replace(\'\\\\\', \'/\') + "\\""))'),
             "read_dir": ("o(fs::read_dir(x))", "o(Fs.readDir(x))"), "exists": ("e(fs::exists(x))", "e(Fs.exists(x))"), "read_link": ("o(fs::read_link(x))", "o(Fs.readLink(x))")}
    for name in ("remove_file", "remove_dir", "remove_dir_all", "create_dir", "create_dir_all"):
        shown[name] = (f"e(fs::{name}(x))", f"e(Fs.{camel(name)}(x))")
    for name, (rust, java) in shown.items():
        for text in paths + (["empty", "new/deep/er", "dir/new/"] if "dir" in name else []):
            add(name, text.replace("\\0", "NUL").replace("\\", "/"), setup + f'let x = &p.at("{text}"); out += &{rust}; out + " " + &p.all()', jsetup + f'var x = p.at("{text}"); out += {java}; return out + " " + p.all();')
        add(name, "the empty path", f'let x = Path::new(""); {rust}', f'var x = new Path(""); return {java};')
    for name in ("rename", "copy", "hard_link"):
        for source in ("old", "dir", "none", "empty", "full"):
            for target in ("new", "old", "dir", "empty", "no/new", "dir/in", "full", "a?b"):
                add(name, f"{source} to {target}", setup + f'out += &e(fs::{name}(p.at("{source}"), p.at("{target}"))); out + " " + &p.all()', jsetup + f'out += e(Fs.{camel(name)}(p.at("{source}"), p.at("{target}"))); return out + " " + p.all();')
    for index, name in enumerate(("is_file", "is_dir", "is_symlink", "exists", "try_exists")):
        show = "e(x.try_exists())" if name == "try_exists" else f"x.{name}()"
        jshow = "e(x.tryExists())" if name == "try_exists" else f"x.{camel(name)}()"
        add(PATH + name, "all", setup + f'for n in ["old", "dir", "none", "dir/in", "old/x"] {{ let x = &p.at(n); out += &format!("{{}} ", {show}); }} out', jsetup + f'for (String n : new String[] {{"old", "dir", "none", "dir/in", "old/x"}}) {{ var x = p.at(n); out += {jshow} + " "; }} return out;')
    add(PATH + "metadata", "all", setup + 'let x = &p.at("old"); format!("{} {} {} {} {}", x.metadata().unwrap().len(), x.symlink_metadata().unwrap().len(), o(x.canonicalize()), o(x.read_link()), p.at("dir").read_dir().unwrap().count())',
        jsetup + 'var x = p.at("old"); return x.metadata().unwrap().len() + " " + x.symlinkMetadata().unwrap().len() + " " + o(x.canonicalize()) + " " + o(x.readLink()) + " " + p.at("dir").readDir().unwrap().count();')

    # What may not be written.
    lock = 'let x = &p.file("old", "hello"); let mut q = fs::metadata(x).unwrap().permissions(); q.set_readonly(true); let same = q == fs::metadata(x).unwrap().permissions(); fs::set_permissions(x, q.clone()).unwrap(); '
    jlock = 'var x = p.file("old", "hello"); var q = Fs.metadata(x).unwrap().permissions(); q.setReadonly(true); var same = q.eq(Fs.metadata(x).unwrap().permissions()); Fs.setPermissions(x, q.clone()).unwrap(); '
    for label, rust, java in (("opened", 'e(OpenOptions::new().write(true).open(x).map(|_| 0))', 'e(new OpenOptions().write(true).open(x).map(f -> 0))'), ("written", 'e(fs::write(x, "a"))', 'e(Fs.write(x, lent("a")))'),
                              ("removed", "e(fs::remove_file(x))", "e(Fs.removeFile(x))"), ("removed with its directory", "e(fs::remove_dir_all(&p.0))", "e(Fs.removeDirAll(p.root.asPath()))"),
                              ("copied", 'format!("{} {}", e(fs::copy(x, p.at("new"))), fs::metadata(p.at("new")).unwrap().permissions().readonly())', 'e(Fs.copy(x, p.at("new"))) + " " + Fs.metadata(p.at("new")).unwrap().permissions().readonly()'),
                              ("copied over", 'e(fs::copy(p.file("new", "other"), x))', 'e(Fs.copy(p.file("new", "other"), x))'), ("renamed over", 'e(fs::rename(p.file("new", "other"), x))', 'e(Fs.rename(p.file("new", "other"), x))'),
                              ("free again", '{ q.set_readonly(false); let a = e(fs::set_permissions(x, q)); a + &e(fs::write(x, "a")) }', 'e(free(x, q)) + e(Fs.write(x, lent("a")))')):
        add("set_permissions", label, lock + f'let a = {rust}; format!("{{same}} {{a}} {{}}", p.0.exists())', jlock + f'var a = {java}; return same + " " + a + " " + p.root.asPath().exists();')

    # A file that is open.
    text = "".join(f"line {number}\\n" for number in range(40))
    add(FILE + "try_clone", "shares the position", 'let mut f = File::options().read(true).write(true).create(true).open(p.at("a")).unwrap(); f.write_all(b"0123456789").unwrap(); let mut g = f.try_clone().unwrap(); g.seek(SeekFrom::Start(2)).unwrap(); let mut b = [0u8; 3]; '
        'f.read_exact(&mut b).unwrap(); drop(f); let c = format!("{b:?}"); format!("{c} {} {}", e(g.stream_position()), e(g.read(&mut b)))',
        'var f = File.options().read(true).write(true).create(true).open(p.at("a")).unwrap(); f.writeAll(lent("0123456789")).unwrap(); var g = f.tryClone().unwrap(); g.seek(SeekFrom.start(2)).unwrap(); var b = room(3); '
        'f.readExact(b).unwrap(); close(f); var out = b + " " + e(g.streamPosition()) + " " + e(g.read(b)); close(g); return out;')
    add(FILE + "open", "moves", 'p.file("a", "0123456789"); let mut f = File::open(p.at("a")).unwrap(); let mut out = String::new(); for s in [SeekFrom::End(-3), SeekFrom::Current(1), SeekFrom::Current(-20), SeekFrom::Start(50), SeekFrom::End(5), SeekFrom::Start(u64::MAX)] { '
        'out += &e(f.seek(s)); out += " "; } let mut v = Vec::new(); out += &e(f.read_to_end(&mut v)); f.seek(SeekFrom::Start(4)).unwrap(); out += &e(f.read_to_end(&mut v)); format!("{out} {v:?} {}", v.capacity())',
        'p.file("a", "0123456789"); var f = File.open(p.at("a")).unwrap(); String out = ""; for (var s : new SeekFrom[] {SeekFrom.end(-3), SeekFrom.current(1), SeekFrom.current(-20), SeekFrom.start(50), SeekFrom.end(5), SeekFrom.start(-1)}) '
        'out += e(f.seek(s)) + " "; var v = new VecU8(); out += e(f.readToEnd(v)); f.seek(SeekFrom.start(4)).unwrap(); out += e(f.readToEnd(v)); close(f); return out + " " + v + " " + v.capacity();')
    add(FILE + "create", "buffers", f'{{ let mut w = BufWriter::with_capacity(16, File::create(p.at("a")).unwrap()); for i in 0..40 {{ w.write_all(format!("line {{i}}\\n").as_bytes()).unwrap(); }} }} let r = BufReader::with_capacity(7, File::open(p.at("a")).unwrap()); '
        'let v: Vec<usize> = r.lines().map(|l| l.unwrap().len()).collect(); format!("{} {} {}", v.len(), v.iter().sum::<usize>(), fs::read_to_string(p.at("a")).unwrap().len())',
        'var w = new BufWriter<>(16, File.create(p.at("a")).unwrap()); for (int i = 0; i < 40; i++) w.writeAll(lent("line " + i + "\\n")).unwrap(); close(w); var it = new BufReader<>(7, File.open(p.at("a")).unwrap()).lines(); int n = 0; long sum = 0; '
        'for (var l = it.next(); l.isSome(); l = it.next()) { n++; sum += l.unwrap().unwrap().len(); } return n + " " + sum + " " + Fs.readToString(p.at("a")).unwrap().len();')
    add(FILE + "set_len", "grows and shrinks", 'let mut f = File::create_new(p.at("a")).unwrap(); f.write_all(b"hello").unwrap(); let a = e(f.set_len(8)); let b = fs::read(p.at("a")).unwrap(); f.set_len(2).unwrap(); let c = f.metadata().unwrap().len(); f.write_all(b"X").unwrap(); '
        'format!("{a} {b:?} {c} {:?} {} {}", fs::read(p.at("a")).unwrap(), e(f.sync_data()), o(File::create_new(p.at("a"))))',
        'var f = File.createNew(p.at("a")).unwrap(); f.writeAll(lent("hello")).unwrap(); var a = e(f.setLen(8)); var b = Fs.read(p.at("a")).unwrap(); f.setLen(2).unwrap(); var c = f.metadata().unwrap().len(); f.writeAll(lent("X")).unwrap(); '
        'var out = a + " " + b + " " + c + " " + Fs.read(p.at("a")).unwrap() + " " + e(f.syncData()) + " " + o(File.createNew(p.at("a"))); close(f); return out;')
    add(FILE + "set_times", "both", 'let x = &p.file("a", "x"); let f = OpenOptions::new().write(true).open(x).unwrap(); let t = UNIX_EPOCH + Duration::new(1_000_000_000, 123_456_000); let u = UNIX_EPOCH + Duration::new(1_100_000_000, 0); '
        'f.set_times(FileTimes::new().set_modified(t).set_accessed(u)).unwrap(); let m = fs::metadata(x).unwrap(); let a = m.modified().unwrap() == t && m.accessed().unwrap() == u; f.set_modified(u).unwrap(); format!("{a} {} {}", f.metadata().unwrap().modified().unwrap() == u, '
        'm.created().unwrap().elapsed().unwrap() < Duration::from_secs(600))',
        'var x = p.file("a", "x"); var f = new OpenOptions().write(true).open(x).unwrap(); var t = time(1_000_000_000, SECONDS ? 0 : 123_456_000); var u = time(1_100_000_000, 0); '
        'f.setTimes(new FileTimes().setModified(t).setAccessed(u)).unwrap(); var m = Fs.metadata(x).unwrap(); var a = m.modified().unwrap().eq(t) && m.accessed().unwrap().eq(u); f.setModified(u).unwrap(); var out = a + " " + f.metadata().unwrap().modified().unwrap().eq(u); close(f); '
        # The clock of Java 8 counts milliseconds: the time of a new file may lie after it.
        'return out + " " + (m.created().isErr() ? m.created().unwrapErr().kind() == dev.rjc.rust.std.io.ErrorKind.Unsupported : m.created().unwrap().elapsed().unwrapOr(new Duration(0, 0)).cmp(new Duration(600, 0)) == dev.rjc.rust.Ordering.Less);')
    add(FILE + "set_times", "zero", 'let x = &p.file("a", "x"); let f = OpenOptions::new().write(true).open(x).unwrap(); let z = UNIX_EPOCH - Duration::from_secs(11_644_473_600); format!("{} {}", e(f.set_modified(z)), e(f.set_times(FileTimes::new())))',
        'var x = p.file("a", "x"); var f = new OpenOptions().write(true).open(x).unwrap(); var z = SystemTime.UNIX_EPOCH.checkedSub(new Duration(11_644_473_600L, 0)).unwrap(); var out = e(f.setModified(z)) + " " + e(f.setTimes(new FileTimes())); close(f); return out;')
    open2 = 'p.file("a", "x"); let open = || OpenOptions::new().read(true).write(true).open(p.at("a")).unwrap(); let (f, g, h) = (open(), open(), open()); '
    jopen2 = 'p.file("a", "x"); var all = new File[3]; for (int i = 0; i < 3; i++) all[i] = new OpenOptions().read(true).write(true).open(p.at("a")).unwrap(); File f = all[0], g = all[1], h = all[2]; '
    add(FILE + "try_lock", "among files", open2 + 'let a = l(f.try_lock()); let b = l(g.try_lock()); let c = l(g.try_lock_shared()); let d = e(f.unlock()); let x = e(f.unlock()); let i = l(g.try_lock_shared()); let j = l(h.try_lock_shared()); let k = l(f.try_lock()); drop(g); let m = l(f.try_lock()); '
        'h.unlock().unwrap(); let n = l(f.try_lock()); drop(f); format!("{a} {b} {c} {d} {x} {i} {j} {k} {m} {n} {}", l(h.try_lock()))',
        jopen2 + 'var a = l(f.tryLock()); var b = l(g.tryLock()); var c = l(g.tryLockShared()); var d = e(f.unlock()); var x = e(f.unlock()); var i = l(g.tryLockShared()); var j = l(h.tryLockShared()); var k = l(f.tryLock()); close(g); var m = l(f.tryLock()); '
        'h.unlock().unwrap(); var n = l(f.tryLock()); close(f); var out = String.join(" ", a, b, c, d, x, i, j, k, m, n, l(h.tryLock())); close(h); return out;')
    add(FILE + "lock", "waits", open2 + 'f.lock().unwrap(); let t = std::thread::spawn(move || { let at = std::time::Instant::now(); g.lock_shared().unwrap(); at.elapsed() >= Duration::from_millis(20) }); std::thread::sleep(Duration::from_millis(60)); f.unlock().unwrap(); t.join().unwrap().to_string()',
        jopen2 + 'f.lock().unwrap(); boolean[] late = {false}; var t = new Thread(() -> { long at = System.nanoTime(); g.lockShared().unwrap(); late[0] = System.nanoTime() - at >= 20_000_000; }); t.start(); try { Thread.sleep(60); f.unlock().unwrap(); t.join(); } '
        'catch (InterruptedException stopped) { throw new IllegalStateException(stopped); } for (File one : all) close(one); return String.valueOf(late[0]);')
    add("std::convert::From::from".replace("std", "core", 1), "TryLockError", open2 + 'f.lock().unwrap(); let x = g.try_lock().unwrap_err(); let x: io::Error = x.into(); e::<()>(Err(x))',
        jopen2 + 'f.lock().unwrap(); var x = g.tryLock().unwrapErr().intoIoError(); for (File one : all) close(one); return e(Result.err(x));')
    add(FILE + "unlock", "a clone has the lock", open2 + 'let c = f.try_clone().unwrap(); f.lock().unwrap(); drop(f); let a = l(g.try_lock()); c.unlock().unwrap(); format!("{a} {}", l(g.try_lock()))',
        jopen2 + 'var c = f.tryClone().unwrap(); f.lock().unwrap(); close(f); var a = l(g.tryLock()); c.unlock().unwrap(); var out = a + " " + l(g.tryLock()); for (File one : new File[] {c, g, h}) close(one); return out;')
    add("std::fs::DirBuilder::create", "both ways", 'let a = e(DirBuilder::new().create(p.at("a/b"))); let b = e(DirBuilder::new().recursive(true).create(p.at("a/b"))); let c = e(DirBuilder::new().create(p.at("a/b"))); let d = e(DirBuilder::new().recursive(true).create(p.at("a/b"))); format!("{a} {b} {c} {d} {}", p.all())',
        'var a = e(new DirBuilder().create(p.at("a/b"))); var b = e(new DirBuilder().recursive(true).create(p.at("a/b"))); var c = e(new DirBuilder().create(p.at("a/b"))); var d = e(new DirBuilder().recursive(true).create(p.at("a/b"))); return a + " " + b + " " + c + " " + d + " " + p.all();')
    add("read_dir", "the paths", setup + 'let mut all: Vec<_> = fs::read_dir(&p.0).unwrap().map(|x| x.unwrap()).collect(); all.sort_by_key(|x| x.file_name()); for x in all { out += &format!("{} {} ", x.path().strip_prefix(&p.0).unwrap().display(), x.file_type().unwrap() == fs::metadata(p.at("old")).unwrap().file_type()); } out',
        jsetup + 'var it = Fs.readDir(p.root.asPath()).unwrap(); var all = new java.util.ArrayList<dev.rjc.rust.std.fs.DirEntry>(); for (var n = it.next(); n.isSome(); n = it.next()) all.add(n.unwrap().unwrap()); all.sort((a, b) -> a.fileName().toString().compareTo(b.fileName().toString())); for (var x : all) { out += x.path().asPath().stripPrefix(p.root.asPath()).unwrap() + " " + x.fileType().unwrap().eq(Fs.metadata(p.at("old")).unwrap().fileType()) + " "; } return out;')
    add("read_to_string", "not UTF-8", 'fs::write(p.at("a"), [97u8, 255]).unwrap(); let mut s = String::from("s"); let a = e(File::open(p.at("a")).unwrap().read_to_string(&mut s)); format!("{} {a} {s}", e(fs::read_to_string(p.at("a"))))',
        'Fs.write(p.at("a"), SliceU8.of((byte) 97, (byte) 255)).unwrap(); var s = Str.toOwned("s"); var f = File.open(p.at("a")).unwrap(); var a = e(f.readToString(s)); close(f); return e(Fs.readToString(p.at("a"))) + " " + a + " " + s.asStr();')
    add("read", "large", 'let v: Vec<u8> = (0..3_000_000u32).map(|i| (i * 7 >> 3) as u8).collect(); fs::write(p.at("a"), &v).unwrap(); let w = fs::read(p.at("a")).unwrap(); let mut f = File::open(p.at("a")).unwrap(); let mut b = vec![0u8; 2_500_000]; let n = f.read(&mut b).unwrap(); '
        'let c = io::copy(&mut f, &mut File::create(p.at("b")).unwrap()).unwrap(); format!("{} {} {n} {c} {}", v == w, w.capacity(), fs::read(p.at("b")).unwrap() == v[2_500_000..])',
        'var data = new byte[3_000_000]; for (int i = 0; i < data.length; i++) data[i] = (byte) (i * 7 >>> 3); var v = SliceU8.of(data); Fs.write(p.at("a"), v).unwrap(); var w = Fs.read(p.at("a")).unwrap(); var f = File.open(p.at("a")).unwrap(); var b = room(2_500_000); long n = f.read(b).unwrap(); '
        'var g = File.create(p.at("b")).unwrap(); long c = Io.copy(f, g).unwrap(); close(f); close(g); return v.eq(w.asSlice()) + " " + w.capacity() + " " + n + " " + c + " " + Fs.read(p.at("b")).unwrap().asSlice().eq(new SliceU8(data, 2_500_000, 500_000));')
    add("metadata", "the empty time", setup + 'let m = fs::metadata(p.at("old")).unwrap(); let n = m.clone(); format!("{} {}", n.len(), n.modified().unwrap() == m.modified().unwrap())', jsetup + 'var m = Fs.metadata(p.at("old")).unwrap(); var n = m.clone(); return n.len() + " " + n.modified().unwrap().eq(m.modified().unwrap());')
    add(OPTIONS + "new", "a clone", 'let mut a = OpenOptions::new(); a.write(true).create(true); let b = a.clone(); a.create(false); format!("{} {}", o(a.open(p.at("x"))), o(b.open(p.at("x"))))',
        'var a = new OpenOptions(); a.write(true).create(true); var b = a.clone(); a.create(false); var r = a.open(p.at("x")); var s = b.open(p.at("x")); var out = o(r) + " " + o(s); close(s); return out;')
    return found


HELPERS += """
    private static Result<Tuple0, IoError> free(Path path, Permissions permissions) {
        permissions.setReadonly(false);
        return Fs.setPermissions(path, permissions);
    }
"""
