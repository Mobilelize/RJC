"""The test cases of std::process. tools/generators/generate_process.py uses them.

On Unix they are sh and grep. On Windows the children are programs that every Windows has: the command prompt, whose echo prints the command line as it came, so that the
quotes of each argument are compared, and findstr and sort, which read. Files are in a directory of the case's own.
"""

import re

from generate_cases import Case
from generate_path_cases import java_text, rust_text

RUST_PRELUDE = r"""use std::ffi::OsStr;
use std::fs::{self, File, OpenOptions};
use std::io::{self, BufRead, BufReader, Read, Write};
use std::path::{Path, PathBuf};
use std::process::{self, Child, Command, ExitCode, ExitStatus, Output, Stdio};
use std::time::Duration;

fn e<T: std::fmt::Debug>(result: io::Result<T>) -> String {
    match result { Ok(value) => format!("{value:?}"), Err(error) => format!("<{:?} {:?} {}>", error.kind(), error.raw_os_error(), if error.raw_os_error().is_some() { String::new() } else { error.to_string() }) }
}

fn o<T>(result: io::Result<T>) -> String { e(result.map(|_| ())) }

fn cmd(line: &[&str]) -> Command { let mut c = Command::new("cmd"); c.arg("/d").arg("/c").args(line); c }

fn sh(line: &[&str]) -> Command { let mut c = Command::new("sh"); c.arg("-c").args(line); c }

fn text(output: io::Result<Output>) -> String { e(output) }

fn at(name: &str) -> PathBuf {
    let root = std::env::temp_dir().join(format!("rjc-process-{}", process::id()));
    fs::create_dir_all(&root).unwrap();
    root.join(name)
}

fn gone() { let _ = fs::remove_dir_all(at("")); }

"""

HELPERS = r"""
    private static String e(Result<?, IoError> result) {
        if (result.isOk()) return result.unwrap() == Tuple0.UNIT ? "()" : result.unwrap() instanceof Option ? d(result.unwrap()) : String.valueOf(result.unwrap());
        var error = result.unwrapErr();
        return "<" + error.kind().name() + " " + d(error.rawOsError()) + " " + (error.rawOsError().isSome() ? "" : error) + ">";
    }

    private static String o(Result<?, IoError> result) {
        return result.isOk() ? "()" : e(result);
    }

    private static Command cmd(String... line) {
        var c = new Command("cmd").arg("/d").arg("/c");
        for (String one : line) c.arg(one);
        return c;
    }

    private static Command sh(String... line) {
        var c = new Command("sh").arg("-c");
        for (String one : line) c.arg(one);
        return c;
    }

    private static String text(Result<Output, IoError> output) {
        return e(output);
    }

    private static final String ROOT = "rjc-process-java-" + System.nanoTime();

    private static PathBuf at(String name) {
        var root = Env.tempDir().asPath().join(ROOT);
        Fs.createDirAll(root.asPath()).unwrap();
        return root.asPath().join(name);
    }

    private static void gone() {
        Fs.removeDirAll(at("").asPath());
    }

    private static SliceU8 lent(String text) {
        return Str.asBytes(text);
    }

    private static void nap(long n) {
        try {
            Thread.sleep(n);
        } catch (InterruptedException stopped) {
            throw new IllegalStateException(stopped);
        }
    }

    private static void close(Object... values) {
        for (Object value : values) dev.rjc.rust.Mem.drop(value);
    }
"""

C, P = "std::process::Command::", "std::process::Child::"
WRITE, READ = "std::io::Write::write", "std::io::Read::read"
ARGUMENTS = ("plain", "", " ", "a b", "a\tb", "\"", "a\"b", "\"a\"", "\"a b\"", "a b\"", "\\", "a\\", "a\\\\b", "a\\\"b", "a b\\\"c", "c:\\x y\\z", "-x=\"1 2\"", "a'b", "/?x", "a,b;c=d", "*.txt", "\\\\a\\b", "a\\\\\"")
BATCH = ("plain", "", "a b", "a\\", "a\"b", "%PATH%", "100%", "a&b", "a|b", "a>b", "^", "a\"&echo x", "(x)", "!x!", "a,b", "$#*+-./:?@_", "a b\\")


# The cases that start no child, and those whose child has a twin among the programs of Unix.
EVERYWHERE = ("in order", "and the rest", "its Debug text", "Debug", "and others", "of each", "of this program")
TWINS = ("both streams", "reads nothing", "writes and reads", "ends its input", "after a write", "to a child that has ended", "line by line", "a file for the output, twice",
         "a file for the input, from its middle", "one child reads another", "both streams in one file", "takes everything")


def unix(code):
    """The case with grep for findstr and sh for the command prompt."""
    return re.sub(r'cmd\((&\[)?"(.*?)"', lambda found: f'sh({found.group(1) or ""}"{found.group(2).replace("& ", "; ")}"', code).replace('"findstr"', '"grep"')


def cases():
    found = []

    def add(item, label, rust, java):
        found.append(Case(item, label if label in EVERYWHERE else f"Windows {label}", rust, java))
        if label in TWINS:
            found.append(Case(item, f"Unix {label}", unix(rust), unix(java)))

    def alone(item, label, rust, java):
        found.append(Case(item, f"Unix {label}", rust, java))

    # ---- arguments, as the command prompt prints them
    for index, text in enumerate(ARGUMENTS):
        add(C + "arg", f"{index}", f"text(cmd(&[\"echo\", {rust_text(text)}, \"end\"]).output())", f"return text(cmd(\"echo\", {java_text(text)}, \"end\").output());")
    for index, text in enumerate(BATCH):
        script = "@echo off\\r\\necho [%1] [%~2] %*\\r\\nexit /b 3\\r\\n"
        add(C + "arg", f"of a batch file {index}", f'let p = at("a b.bat"); fs::write(&p, "{script}").unwrap(); let out = text(Command::new(&p).arg({rust_text(text)}).arg("second").output()); gone(); out',
            f'var p = at("a b.bat"); Fs.write(p.asPath(), lent("{script}")).unwrap(); var out = text(new Command(p.asPath()).arg({java_text(text)}).arg("second").output()); gone(); return out;')
    add(C + "arg", "a line break for a batch file", 'let p = at("c.cmd"); fs::write(&p, "@echo 1\\r\\n").unwrap(); let out = text(Command::new(&p).arg("a\\nb").output()) + &text(Command::new(&p).output()); gone(); out',
        'var p = at("c.cmd"); Fs.write(p.asPath(), lent("@echo 1\\r\\n")).unwrap(); var out = text(new Command(p.asPath()).arg("a\\nb").output()) + text(new Command(p.asPath()).output()); gone(); return out;')
    add(C + "args", "an iterator", 'text(Command::new("cmd").args("/d /c echo a b".split(\' \')).args(["c d"]).output())', 'return text(new Command("cmd").args(Str.split("/d /c echo a b", " ")).args(Str.split("c d", "-")).output());')
    for label, text in (("an argument", "cmd(&[\"a\\0b\"])"), ("a program", "Command::new(\"a\\0b\")"), ("a directory", "cmd(&[\"ver\"]).current_dir(\"a\\0b\")"), ("a name", "cmd(&[\"ver\"]).env(\"a\\0b\", \"c\")"), ("a value", "cmd(&[\"ver\"]).env(\"a\", \"c\\0\")")):
        java = text.replace("cmd(&[", "cmd(").replace("])", ")").replace("Command::new(", "new Command(").replace("current_dir", "currentDir")
        add(C + "output", f"a NUL in {label}", f"text({text}.output())", f"return text({java}.output());")

    # ---- the program
    for text in ("no-such-program", "", "a\\", "a/", ".", "no\\such", "no\\such.exe", "cmd", "CMD.EXE", "cmd.com", "cmd.ex", "where", "C:\\Windows\\System32\\where", "C:\\Windows\\System32\\drivers\\etc\\hosts"):
        add(C + "new", text.replace("\\", "-").replace("/", "_") or "nothing", f'let mut c = Command::new({rust_text(text)}); c.arg("/?"); match c.output() {{ Ok(x) => x.status.to_string(), Err(x) => o::<()>(Err(x)) }}',
            f'var r = new Command({java_text(text)}).arg("/?").output(); return r.isOk() ? r.unwrap().status().toString() : o(r);')
    add(C + "new", "found by the PATH of the child", 'let p = at("mine.bat"); fs::write(&p, "@echo found\\r\\n").unwrap(); let d = at(""); let a = text(Command::new("mine.bat").env("PATH", &d).output()); let b = o(Command::new("mine.bat").output()); gone(); a + &b',
        'var p = at("mine.bat"); Fs.write(p.asPath(), lent("@echo found\\r\\n")).unwrap(); var d = at(""); var a = text(new Command("mine.bat").env("PATH", d.asPath()).output()); var b = o(new Command("mine.bat").output()); gone(); return a + b;')

    # ---- variables and directory
    add(C + "env", "set, changed and removed", 'text(cmd(&["echo", "%RJC_A%", "%RJC_B%", "%RJC_C%"]).env("RJC_A", "x y").env("rjc_b", "1").env("RJC_B", "2").env("RJC_C", "3").env_remove("rjc_c").output())',
        'return text(cmd("echo", "%RJC_A%", "%RJC_B%", "%RJC_C%").env("RJC_A", "x y").env("rjc_b", "1").env("RJC_B", "2").env("RJC_C", "3").envRemove("rjc_c").output());')
    add(C + "env", "a child without a variable of this program", 'text(cmd(&["echo", "%OS%", "%PATHEXT%"]).env_remove("os").env("pathext", "e").output())', 'return text(cmd("echo", "%OS%", "%PATHEXT%").envRemove("os").env("pathext", "e").output());')
    add(C + "env_clear", "nothing but one", 'text(cmd(&["echo", "%OS%", "%RJC_A%", "%RJC_B%"]).env("RJC_A", "1").env_clear().env("RJC_B", "2").output())', 'return text(cmd("echo", "%OS%", "%RJC_A%", "%RJC_B%").env("RJC_A", "1").envClear().env("RJC_B", "2").output());')
    add(C + "envs", "pairs", 'let v = vec![("RJC_A", "1"), ("RJC_B", "2")]; text(cmd(&["echo", "%RJC_A%%RJC_B%"]).envs(v).output())',
        'return text(cmd("echo", "%RJC_A%%RJC_B%").envs(Str.split("RJC_A=1,RJC_B=2", ",").map(pair -> new Tuple2<>(pair.substring(0, 5), pair.substring(6)))).output());')
    add(C + "current_dir", "another", 'text(cmd(&["cd"]).current_dir("C:\\\\Windows").output()) + &o(cmd(&["cd"]).current_dir("C:\\\\no such").output()) + &o(cmd(&["cd"]).current_dir("").output())',
        'return text(cmd("cd").currentDir("C:\\\\Windows").output()) + o(cmd("cd").currentDir("C:\\\\no such").output()) + o(cmd("cd").currentDir("").output());')
    add(C + "get_envs", "in order", 'let mut c = cmd(&[]); c.env("b", "1").env("A", "2").env("_", "3").env("B", "4").env_remove("c"); let mut s = format!("{}", c.get_envs().len()); for (k, v) in c.get_envs() { s += &format!(" {}={:?}", k.display(), v.map(|v| v.len())); } '
        'c.env_clear(); c.env_remove("x"); s + &format!(" {}", c.get_envs().len())',
        'var c = cmd(); c.env("b", "1").env("A", "2").env("_", "3").env("B", "4").envRemove("c"); var all = c.getEnvs(); var s = "" + all.len(); for (var v = all.next(); v.isSome(); v = all.next()) s += " " + v.unwrap()._0() + "=" + d(v.unwrap()._1().map(OsStr::len)); '
        'c.envClear(); c.envRemove("x"); return s + " " + c.getEnvs().len();')
    add(C + "get_args", "and the rest", 'let mut c = Command::new("p q"); c.arg("a").arg("b c"); let mut i = c.get_args(); i.next(); let s = format!("{} {} {:?}", i.len(), i.next().unwrap().display(), i.next().is_none()); let d = c.get_current_dir().is_none(); c.current_dir("x\\\\y"); '
        'format!("{s} {} {d} {}", c.get_program().display(), c.get_current_dir().unwrap().display())',
        'var c = new Command("p q"); c.arg("a").arg("b c"); var i = c.getArgs(); i.next(); var s = i.len() + " " + i.next().unwrap() + " " + i.next().isNone(); var d = c.getCurrentDir().isNone(); c.currentDir("x\\\\y"); return s + " " + c.getProgram() + " " + d + " " + c.getCurrentDir().unwrap();')
    add(C + "new", "its Debug text", 'let mut c = Command::new("a\'b\\\\c"); c.arg("d \\"e\\"").arg("\\n\\u{e9}\\u{301}\\u{1f600}").env("x", "y").current_dir("z"); format!("{c:?}")',
        'return new Command("a\'b\\\\c").arg("d \\"e\\"").arg("\\n\\u00e9\\u0301\\ud83d\\ude00").env("x", "y").currentDir("z").toString();')

    # ---- how it ends
    for code in ("0", "1", "255", "256", "-1", "-1073741510", "2147483647"):
        add(C + "status", f"code {code}", f'let s = cmd(&["exit", "{code}"]).status().unwrap(); format!("{{s}} {{:?}} {{}} {{}}", s.code(), s.success(), s == ExitStatus::default())',
            f'var s = cmd("exit", "{code}").status().unwrap(); return s + " " + d(s.code()) + " " + s.success() + " " + s.eq(ExitStatus.default_());')
    add(C + "output", "both streams", 'let x = cmd(&["echo out& echo err>&2& exit 5"]).output().unwrap(); format!("{x:?} {} {}", x == x.clone(), x.stdout.len())', 'var x = cmd("echo out& echo err>&2& exit 5").output().unwrap(); return x + " " + x.eq(x.clone()) + " " + x.stdout().length;')
    add(C + "output", "no text", 'let p = at("b"); fs::write(&p, [65u8, 200, 10]).unwrap(); let out = text(cmd(&["type"]).arg(&p).output()); gone(); out', 'var p = at("b"); Fs.write(p.asPath(), SliceU8.of((byte) 65, (byte) 200, (byte) 10)).unwrap(); var out = text(cmd("type").arg(p.asPath()).output()); gone(); return out;')
    add(C + "output", "much of both", 'let x = cmd(&["for /l %i in (1,1,3000) do @(echo 0123456789012345678901234567890123456789& echo 01234567890123456789>&2)"]).output().unwrap(); format!("{} {}", x.stdout.len(), x.stderr.len())',
        'var x = cmd("for /l %i in (1,1,3000) do @(echo 0123456789012345678901234567890123456789& echo 01234567890123456789>&2)").output().unwrap(); return x.intoStdout().len() + " " + x.intoStderr().len();')
    add(C + "output", "reads nothing", 'text(Command::new("findstr").arg("x").output())', 'return text(new Command("findstr").arg("x").output());')

    # ---- a child with pipes
    piped, jpiped = "Command::new(\"findstr\").arg(\"b\").stdin(Stdio::piped()).stdout(Stdio::piped()).stderr(Stdio::null())", "new Command(\"findstr\").arg(\"b\").stdin(Stdio.piped()).stdout(Stdio.piped()).stderr(Stdio.null_())"
    add(C + "spawn", "writes and reads", f'let mut c = {piped}.spawn().unwrap(); let s = format!("{{c:?}}"); let mut w = c.stdin.take().unwrap(); w.write_all(b"abc\\nxyz\\nb\\n").unwrap(); drop(w); let mut x = String::new(); c.stdout.take().unwrap().read_to_string(&mut x).unwrap(); let t = c.wait().unwrap(); format!("{{s}} {{}} {{t}} {{c:?}}", x.replace("\\r", "").replace("\\n", "/"))',
        f'var c = {jpiped}.spawn().unwrap(); var s = c.toString(); var w = Option.take(c.stdin()).unwrap(); w.writeAll(lent("abc\\nxyz\\nb\\n")).unwrap(); close(w); var x = new RustString(); var r = Option.take(c.stdout()).unwrap(); r.readToString(x).unwrap(); var t = c.wait_().unwrap(); close(r); '
        f'return s + " " + x.asStr().replace("\\r", "").replace("\\n", "/") + " " + t + " " + c;')
    add(P + "wait", "ends its input", f'let mut c = {piped}.spawn().unwrap(); c.stdin.as_mut().unwrap().write_all(b"q").unwrap(); let s = c.wait().unwrap(); format!("{{s}} {{}} {{}}", c.stdin.is_none(), c.wait().unwrap())',
        f'var c = {jpiped}.spawn().unwrap(); c.stdin().get().unwrap().writeAll(lent("q")).unwrap(); var s = c.wait_().unwrap(); var out = s + " " + c.stdin().get().isNone() + " " + c.wait_().unwrap(); close(c); return out;')
    add(P + "wait_with_output", "after a write", f'let mut c = {piped}.spawn().unwrap(); c.stdin.as_mut().unwrap().write_all(b"abc\\n").unwrap(); text(c.wait_with_output())', f'var c = {jpiped}.spawn().unwrap(); c.stdin().get().unwrap().writeAll(lent("abc\\n")).unwrap(); return text(c.waitWithOutput());')
    add(P + "try_wait", "then kill", f'let mut c = {piped}.spawn().unwrap(); let a = e(c.try_wait().map(|s| s.map(|s| s.code()))); let k = e(c.kill()); let s = c.wait().unwrap(); format!("{{a}} {{k}} {{s}} {{}} {{:?}} {{}}", e(c.kill()), c.try_wait().unwrap().map(|s| s.code()), c.id() > 0)',
        f'var c = {jpiped}.spawn().unwrap(); var a = e(c.tryWait().map(s -> s.map(ExitStatus::code))); var k = e(c.kill()); var s = c.wait_().unwrap(); var out = a + " " + k + " " + s + " " + e(c.kill()) + " " + d(c.tryWait().unwrap().map(ExitStatus::code)) + " " + true; close(c); return out;')
    add(WRITE, "to a child that has ended", 'let mut c = cmd(&["exit 0"]).stdin(Stdio::piped()).spawn().unwrap(); let mut w = c.stdin.take().unwrap(); c.wait().unwrap(); o(w.write_all(&[7; 100_000]))',
        'var c = cmd("exit 0").stdin(Stdio.piped()).spawn().unwrap(); var w = Option.take(c.stdin()).unwrap(); c.wait_().unwrap(); var out = o(w.writeAll(SliceU8.of(new byte[100_000]))); close(w, c); return out;')
    add(READ, "line by line", 'let mut c = cmd(&["echo a& echo b"]).stdout(Stdio::piped()).spawn().unwrap(); let n: Vec<String> = BufReader::new(c.stdout.take().unwrap()).lines().map(|l| l.unwrap()).collect(); c.wait().unwrap(); n.join("+")',
        'var c = cmd("echo a& echo b").stdout(Stdio.piped()).spawn().unwrap(); var all = new BufReader<>(Option.take(c.stdout()).unwrap()).lines(); var n = new java.util.ArrayList<String>(); for (var l = all.next(); l.isSome(); l = all.next()) n.add(l.unwrap().unwrap().asStr()); c.wait_().unwrap(); close(all, c); return String.join("+", n);')

    # ---- files and other children
    add("core::convert::From::from", "a file for the output, twice", 'let p = at("log"); let mut f = File::create(&p).unwrap(); f.write_all(b"start\\n").unwrap(); let mut c = cmd(&["echo out& echo err>&2"]); c.stdout(f.try_clone().unwrap()).stderr(Stdio::null()); c.status().unwrap(); c.status().unwrap(); drop(c); f.write_all(b"end").unwrap(); drop(f); '
        'let s = fs::read_to_string(&p).unwrap(); gone(); s.replace("\\r\\n", "/").replace("\\n", "|")',
        'var p = at("log"); var f = File.create(p.asPath()).unwrap(); f.writeAll(lent("start\\n")).unwrap(); var c = cmd("echo out& echo err>&2"); c.stdout(Stdio.from(f.tryClone().unwrap())).stderr(Stdio.null_()); c.status().unwrap(); c.status().unwrap(); close(c); f.writeAll(lent("end")).unwrap(); close(f); '
        'var s = Fs.readToString(p.asPath()).unwrap(); gone(); return s.asStr().replace("\\r\\n", "/").replace("\\n", "|");')
    add("core::convert::From::from", "a file for the input, from its middle", 'let p = at("in"); fs::write(&p, "ab\\ncb\\nb\\n").unwrap(); let mut f = File::open(&p).unwrap(); f.read_exact(&mut [0; 3]).unwrap(); let out = text(Command::new("findstr").arg("b").stdin(f).output()); gone(); out',
        'var p = at("in"); Fs.write(p.asPath(), lent("ab\\ncb\\nb\\n")).unwrap(); var f = File.open(p.asPath()).unwrap(); f.readExact(SliceMutU8.of(new byte[3])).unwrap(); var c = new Command("findstr").arg("b").stdin(Stdio.from(f)); var out = text(c.output()); close(c); gone(); return out;')
    add("core::convert::From::from", "one child reads another", 'let mut a = cmd(&["echo b1& echo c& echo b2"]).stdout(Stdio::piped()).spawn().unwrap(); let out = text(Command::new("findstr").arg("b").stdin(a.stdout.take().unwrap()).output()); out + &a.wait().unwrap().to_string()',
        'var a = cmd("echo b1& echo c& echo b2").stdout(Stdio.piped()).spawn().unwrap(); var out = text(new Command("findstr").arg("b").stdin(Stdio.from(Option.take(a.stdout()).unwrap())).output()); out += a.wait_().unwrap(); close(a); return out;')
    add("core::convert::From::from", "both streams in one file", 'let p = at("all"); let f = File::create(&p).unwrap(); let g = f.try_clone().unwrap(); cmd(&["echo out"]).stdout(f).stderr(g).status().unwrap(); let n = fs::read(&p).unwrap().len(); gone(); n.to_string()',
        'var p = at("all"); var f = File.create(p.asPath()).unwrap(); var g = f.tryClone().unwrap(); var c = cmd("echo out").stdout(Stdio.from(f)).stderr(Stdio.from(g)); c.status().unwrap(); close(c); var n = Fs.read(p.asPath()).unwrap().len(); gone(); return String.valueOf(n);')
    add("std::process::Stdio::null", "takes everything", 'cmd(&["echo lost& echo lost>&2& exit 4"]).stdin(Stdio::null()).stdout(Stdio::null()).stderr(Stdio::null()).status().unwrap().to_string()', 'return cmd("echo lost& echo lost>&2& exit 4").stdin(Stdio.null_()).stdout(Stdio.null_()).stderr(Stdio.null_()).status().unwrap().toString();')
    add("std::process::Stdio::piped", "Debug", 'format!("{:?} {:?}", Stdio::piped(), Stdio::inherit())', 'return Stdio.piped() + " " + Stdio.inherit();')

    # ---- the programs of Unix. Java does not tell a child's end by a signal from a code of 128 and more (ExitStatus says so): no case has one.
    for index, text in enumerate((*ARGUMENTS, "a\nb", "$HOME", "caf\u00e9")):
        alone(C + "arg", f"{index}", f"text(sh(&[\"printf '[%s]' \\\"$@\\\"\", \"sh\", {rust_text(text)}, \"end\"]).output())", f"return text(sh(\"printf '[%s]' \\\"$@\\\"\", \"sh\", {java_text(text)}, \"end\").output());".replace("\n", "\\n"))
    for label, text in (("an argument", "sh(&[\"a\\0b\"])"), ("a program", "Command::new(\"a\\0b\")"), ("a directory", "sh(&[\"pwd\"]).current_dir(\"a\\0b\")"), ("a name", "sh(&[\"pwd\"]).env(\"a\\0b\", \"c\")"), ("a value", "sh(&[\"pwd\"]).env(\"a\", \"c\\0\")")):
        java = text.replace("sh(&[", "sh(").replace("])", ")").replace("Command::new(", "new Command(").replace("current_dir", "currentDir")
        alone(C + "output", f"a NUL in {label}", f"text({text}.output())", f"return text({java}.output());")
    for text in ("no-such-program", "", "a/", ".", "/", "no/such", "/bin/sh", "sh", "/etc/hosts", "/etc/hosts/x"):
        alone(C + "new", text.replace("/", "_") or "nothing", f'match Command::new("{text}").arg("-c").arg("exit 3").output() {{ Ok(x) => x.status.to_string(), Err(x) => o::<()>(Err(x)) }}',
            f'var r = new Command("{text}").arg("-c").arg("exit 3").output(); return r.isOk() ? r.unwrap().status().toString() : o(r);')
    alone(C + "new", "found by the PATH of the child", 'let d = at(""); let a = o(Command::new("sh").arg("-c").arg("exit 0").env("PATH", &d).output()); gone(); a + &o(Command::new("sh").arg("-c").arg("exit 0").env("PATH", "/no such:/bin").output())',
        'var d = at(""); var a = o(new Command("sh").arg("-c").arg("exit 0").env("PATH", d.asPath()).output()); gone(); return a + o(new Command("sh").arg("-c").arg("exit 0").env("PATH", "/no such:/bin").output());')
    show = "echo \\\"$RJC_A,$RJC_B,$RJC_C,$rjc_b\\\""
    alone(C + "env", "set, changed and removed", f'text(sh(&["{show}"]).env("RJC_A", "x y").env("rjc_b", "1").env("RJC_B", "2").env("RJC_C", "3").env_remove("RJC_C").output())',
        f'return text(sh("{show}").env("RJC_A", "x y").env("rjc_b", "1").env("RJC_B", "2").env("RJC_C", "3").envRemove("RJC_C").output());')
    alone(C + "env", "a child without a variable of this program", 'text(sh(&["echo ${HOME-none}"]).env_remove("HOME").output())', 'return text(sh("echo ${HOME-none}").envRemove("HOME").output());')
    alone(C + "env_clear", "nothing but one", f'text(sh(&["{show}; echo ${{HOME-none}}"]).env("RJC_A", "1").env_clear().env("RJC_B", "2").output())', f'return text(sh("{show}; echo ${{HOME-none}}").env("RJC_A", "1").envClear().env("RJC_B", "2").output());')
    alone(C + "envs", "pairs", f'let v = vec![("RJC_A", "1"), ("RJC_B", "2")]; text(sh(&["{show}"]).envs(v).output())',
        f'return text(sh("{show}").envs(Str.split("RJC_A=1,RJC_B=2", ",").map(pair -> new Tuple2<>(pair.substring(0, 5), pair.substring(6)))).output());')
    alone(C + "current_dir", "another", 'text(sh(&["pwd"]).current_dir("/usr").output()) + &o(sh(&["pwd"]).current_dir("/no such").output()) + &o(sh(&["pwd"]).current_dir("").output()) + &o(sh(&["pwd"]).current_dir("/etc/hosts").output())',
        'return text(sh("pwd").currentDir("/usr").output()) + o(sh("pwd").currentDir("/no such").output()) + o(sh("pwd").currentDir("").output()) + o(sh("pwd").currentDir("/etc/hosts").output());')
    for code in ("0", "1", "3", "127", "255"):
        alone(C + "status", f"code {code}", f'let s = sh(&["exit {code}"]).status().unwrap(); format!("{{s}} {{:?}} {{}} {{}}", s.code(), s.success(), s == ExitStatus::default())',
            f'var s = sh("exit {code}").status().unwrap(); return s + " " + d(s.code()) + " " + s.success() + " " + s.eq(ExitStatus.default_());')
    alone(C + "output", "no text", 'text(sh(&["printf \'A\\\\310\\\\n\'"]).output())', 'return text(sh("printf \'A\\\\310\\\\n\'").output());')
    much = "i=0; while [ $i -lt 3000 ]; do echo 0123456789012345678901234567890123456789; echo 01234567890123456789 >&2; i=$((i+1)); done"
    alone(C + "output", "much of both", f'let x = sh(&["{much}"]).output().unwrap(); format!("{{}} {{}}", x.stdout.len(), x.stderr.len())', f'var x = sh("{much}").output().unwrap(); return x.intoStdout().len() + " " + x.intoStderr().len();')
    alone(P + "try_wait", "then kill", f'let mut c = {unix(piped)}.spawn().unwrap(); let a = e(c.try_wait().map(|s| s.map(|s| s.code()))); let k = e(c.kill()); let s = c.wait().unwrap(); format!("{{a}} {{k}} {{}} {{}} {{}}", s.success(), e(c.kill()), c.try_wait().unwrap().is_some())',
        f'var c = {unix(jpiped)}.spawn().unwrap(); var a = e(c.tryWait().map(s -> s.map(ExitStatus::code))); var k = e(c.kill()); var s = c.wait_().unwrap(); var out = a + " " + k + " " + s.success() + " " + e(c.kill()) + " " + c.tryWait().unwrap().isSome(); close(c); return out;')

    # ---- codes
    add("std::process::ExitCode::SUCCESS", "and others", 'format!("{:?} {:?} {:?} {}", ExitCode::SUCCESS, ExitCode::FAILURE, ExitCode::from(200), ExitCode::default() == ExitCode::SUCCESS)', 'return ExitCode.SUCCESS + " " + ExitCode.FAILURE + " " + ExitCode.from((byte) 200) + " " + ExitCode.default_().eq(ExitCode.SUCCESS);')
    add("std::process::Termination::report", "of each", 'use std::process::Termination; format!("{:?} {:?} {:?}", ().report(), ExitCode::from(3).report(), Ok::<(), String>(()).report())', 'return Termination.report(Tuple0.UNIT) + " " + Termination.report(ExitCode.from((byte) 3)) + " " + Termination.report(Result.<Tuple0, String>ok(Tuple0.UNIT));')
    add("std::process::id", "of this program", '(process::id() == process::id() && process::id() > 0).to_string()', 'return String.valueOf(Processes.id() == Processes.id() && Processes.id() > 0);')
    return found
