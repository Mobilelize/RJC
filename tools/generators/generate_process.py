"""Generate std::process: Command, Child and its pipes, Stdio, Output, ExitStatus, ExitCode and the functions of the module.

Source, rust-src 1.94.1: std/src/process.rs, std/src/sys/process/{env,windows}.rs, std/src/sys/process/unix/common.rs and
std/src/sys/args/windows.rs.

On the JVM runtime/support/process does the work over Java's ProcessBuilder; native code calls Rust's own functions. Rust closes a
pipe when its variable ends, and the child sees it: the compiler (CountedHandles) wants a Child and each pipe ended by Mem.drop.

Called by tools/generate_families.py; it has no command line of its own.
"""

import re

import generate_cases
from generate_forms import AS_OS, AS_PATH, Forms, result
from generate_stream import FORMATTED, IO, VECTORED
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustProcessTest.java")
VECTORS = families.VECTORS.with_name("rust-process.tsv")
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
TYPES = ("Command", "CommandArgs", "CommandEnvs", "Child", "ChildStdin", "ChildStdout", "ChildStderr", "Stdio", "Output", "ExitStatus", "ExitCode")
RUN = Forms("std::process::", {name: name for name in TYPES})
MODULE = Forms("std::process::", {"Processes": "Processes", "Termination": "Termination"})
OVERRIDE = "@Override public "
UNIT, LONG = "Result<Tuple0, IoError>", "Result<Long, IoError>"
COMMAND, CHILD, STATUS, OUTPUT = (f"std::process::{name}" for name in ("Command", "Child", "ExitStatus", "Output"))
NAMED, PATH, INTO = "S: AsRef<std::ffi::OsStr>", "S: AsRef<std::path::Path>", "T: Into<std::process::Stdio>"
EQ, CLONE, FROM, DEFAULT, NEXT = ("core::cmp::PartialEq::eq", "core::clone::Clone::clone", "core::convert::From::from", "core::default::Default::default", "core::iter::Iterator::next")
TEXTS = "Rust takes every type that is AsRef<OsStr>: a String, an OsStr or a Path here"
ITEM = "an item is a String, RustString, OsStr, OsString, Path or PathBuf, which are AsRef<OsStr> in Rust"
INTO_STDIO = "Rust takes every type that is Into<Stdio>: call Stdio.from here"
SIGNAL = "Java tells the end of a child by a signal of Unix as a code of 128 and more, where Rust has none"


def command():
    add = RUN.add
    chained, lent = f"&mut {COMMAND}", f"a0: &{COMMAND}"
    also = [("OsStr {0}", "{0}.text()"), ("Path {0}", "{0}.text()")]

    def texts(name):
        return [(parameters.format(name), arguments.format(name)) for parameters, arguments in also]

    add("Command", "new", "Command(String program)", "this.program = text(program);", (["a0: S"], COMMAND, f"{COMMAND}::new(a0)"), generics=[NAMED], adapted=TEXTS, overloads=texts("program"))
    add("Command", "arg", "Command arg(String arg)", "arguments.add(text(arg));\n        return this;", ([f"a0: {chained}", "a1: S"], chained, "a0.arg(a1)"), generics=[NAMED], adapted=TEXTS, overloads=texts("arg"))
    add("Command", "args", "<T, S extends Iterator<T, S>> Command args(IntoIterator<T, S> args)", """S all = args.intoIter();
        for (Option<T> next = all.next(); next.isSome(); next = all.next()) arg(OsText.of(next.unwrap()));
        return this;""", ([f"a0: {chained}", "a1: I"], chained, "a0.args(a1)"), generics=["T: AsRef<std::ffi::OsStr>", "I: IntoIterator<Item = T>"], adapted=ITEM, moves="rest")
    add("Command", "env", "Command env(String key, String val)", "variables.set(key, val);\n        return this;", ([f"a0: {chained}", "a1: K", "a2: V"], chained, "a0.env(a1, a2)"),
        generics=["K: AsRef<std::ffi::OsStr>", "V: AsRef<std::ffi::OsStr>"], adapted=TEXTS,
        overloads=[("OsStr key, OsStr val", "key.text(), val.text()"), ("String key, OsStr val", "key, val.text()"), ("String key, Path val", "key, val.text()")])
    add("Command", "envs", "<K, V, S extends Iterator<Tuple2<K, V>, S>> Command envs(IntoIterator<Tuple2<K, V>, S> vars)", """S all = vars.intoIter();
        for (Option<Tuple2<K, V>> next = all.next(); next.isSome(); next = all.next()) env(OsText.of(next.unwrap()._0()), OsText.of(next.unwrap()._1()));
        return this;""", ([f"a0: {chained}", "a1: I"], chained, "a0.envs(a1)"), generics=["K: AsRef<std::ffi::OsStr>", "V: AsRef<std::ffi::OsStr>", "I: IntoIterator<Item = (K, V)>"], adapted=ITEM, moves="rest")
    add("Command", "env_remove", "Command envRemove(String key)", "variables.remove(key);\n        return this;", ([f"a0: {chained}", "a1: S"], chained, "a0.env_remove(a1)"), generics=[NAMED], adapted=AS_OS,
        overloads=[("OsStr key", "key.text()")])
    add("Command", "env_clear", "Command envClear()", "variables.clear();\n        return this;", ([f"a0: {chained}"], chained, "a0.env_clear()"),
        adapted="Java gives a child of Windows the variable SystemRoot also then")
    add("Command", "current_dir", "Command currentDir(String dir)", "directory = text(dir);\n        return this;", ([f"a0: {chained}", "a1: S"], chained, "a0.current_dir(a1)"), generics=[PATH], adapted=AS_PATH,
        overloads=[("Path dir", "dir.text()")])
    for name in ("stdin", "stdout", "stderr"):
        add("Command", name, f"Command {name}(Stdio cfg)", f"if ({name} != null) {name}.dropped();\n        {name} = cfg.source;\n        return this;",
            ([f"a0: {chained}", "a1: T"], chained, f"a0.{name}(a1)"), generics=[INTO], adapted=INTO_STDIO, moves="rest")
    start = "Launch.start(program, arguments, variables, directory, stdin, stdout, stderr, StreamSource.{}, {})"
    add("Command", "spawn", "Result<Child, IoError> spawn()", f"return {start.format('INHERIT', 'true')}.map(Child::new);", ([f"a0: {chained}"], result(CHILD), "a0.spawn()"))
    add("Command", "status", "Result<ExitStatus, IoError> status()", f"""return {start.format('INHERIT', 'true')}.map(started -> {{
            if (started.stdin != null) started.stdin.close();
            int code = started.await();
            if (started.stdout != null) started.stdout.close();
            if (started.stderr != null) started.stderr.close();
            return new ExitStatus(code);
        }});""", ([f"a0: {chained}"], result(STATUS), "a0.status()"))
    add("Command", "output", "Result<Output, IoError> output()", f"return {start.format('PIPED', 'false')}.map(Child::new).andThen(Child::waitWithOutput);", ([f"a0: {chained}"], result(OUTPUT), "a0.output()"))
    add("Command", "get_program", "OsStr getProgram()", "return new OsStr(program);", ([f"a0: &'a {COMMAND}"], "&'a std::ffi::OsStr", "a0.get_program()"), generics=["'a"], fallible=False)
    add("Command", "get_args", "CommandArgs getArgs()", "return new CommandArgs(arguments);", ([f"a0: &'a {COMMAND}"], "std::process::CommandArgs<'a>", "a0.get_args()"), generics=["'a"], fallible=False)
    add("Command", "get_envs", "CommandEnvs getEnvs()", "return new CommandEnvs(variables.changes());", ([f"a0: &'a {COMMAND}"], "std::process::CommandEnvs<'a>", "a0.get_envs()"), generics=["'a"], fallible=False)
    add("Command", "get_current_dir", "Option<Path> getCurrentDir()", "return directory == null ? Option.none() : Option.some(new Path(directory));",
        ([f"a0: &'a {COMMAND}"], "Option<&'a std::path::Path>", "a0.get_current_dir()"), generics=["'a"], fallible=False)
    RUN.plain("Command", """
    /** Unix shows and passes on this text for one that its functions cannot take; the start of the child then fails. */
    private static String text(String given) {
        return WINDOWS || given.indexOf(0) < 0 ? given : "<string-with-nul>\\0";
    }

    /** The end of this Command and of what it holds for the streams of its children. */
    @Override public void dropped() {
        for (StreamSource source : new StreamSource[] {stdin, stdout, stderr}) if (source != null) source.dropped();
        stdin = stdout = stderr = null;
    }

    /** As Rust's {@code Debug} prints it: the program and its arguments. */
    @Override public String toString() {
        return Shown.command(program, arguments, variables, directory);
    }
""")
    for java, item, kind, body in (("CommandArgs", "OsStr", "&std::ffi::OsStr", "return at == arguments.size() ? Option.none() : Option.some(new OsStr(arguments.get(at++)));"),
                                   ("CommandEnvs", "Tuple2<OsStr, Option<OsStr>>", "", """if (!left.hasNext()) return Option.none();
        var next = left.next();
        length--;
        return Option.some(new Tuple2<>(new OsStr(next.getKey()), next.getValue() == null ? Option.none() : Option.some(new OsStr(next.getValue()))));""")):
        rust = f"std::process::{java}"
        add(java, NEXT, f"Option<{item}> next()", body, part=rust, visibility=OVERRIDE)
        RUN.rows.append(families.Row(f"dev.rjc.rust.{java}", "next", 0, True, True, "__rjc_str_iter_next", "", False))
        add(java, "core::iter::ExactSizeIterator::len", "long len()", "return arguments.size() - at;" if java == "CommandArgs" else "return length;",
            ([f"a0: &{rust}<'_>"], "i64", "a0.len() as i64"), part=rust, fallible=False)


def child():
    add, lent = RUN.add, f"a0: &mut {CHILD}"
    for name, java in (("stdin", "ChildStdin"), ("stdout", "ChildStdout"), ("stderr", "ChildStderr")):
        add("Child", name, f"Place<Option<{java}>> {name}()", f"return Place.of(() -> {name}, next -> {name} = next);",
            ([f"a0: &'a mut {CHILD}"], f"&'a mut Option<std::process::{java}>", f"&mut a0.{name}"), generics=["'a"], fallible=False, adapted="a field of Rust: Option.take(child.%s()) takes the pipe" % name)
    add("Child", "id", "int id()", "return started.id();", ([f"a0: &{CHILD}"], "i32", "a0.id() as i32"), adapted="Java 8 does not know it on Windows and throws UnsupportedOperationException")
    add("Child", "kill", f"{UNIT} kill()", "started.kill();\n        return Result.ok(Tuple0.UNIT);", ([lent], result(), "a0.kill()"))
    add("Child", "wait", "Result<ExitStatus, IoError> wait_()", "Counted.drop(Option.take(stdin()));\n        return Result.ok(new ExitStatus(started.await()));", ([lent], result(STATUS), "a0.wait()"),
        adapted="Java has a wait of its own in every object")
    add("Child", "try_wait", "Result<Option<ExitStatus>, IoError> tryWait()", "return Result.ok(started.ended().map(ExitStatus::new));", ([lent], result(f"Option<{STATUS}>"), "a0.try_wait()"))
    add("Child", "wait_with_output", "Result<Output, IoError> waitWithOutput()", """Counted.drop(Option.take(stdin()));
        Option<ChildStdout> out = Option.take(stdout());
        Option<ChildStderr> err = Option.take(stderr());
        VecU8 outBytes = new VecU8(), errBytes = new VecU8();
        Runnable one = () -> err.unwrap().readToEnd(errBytes).unwrap(), other = () -> out.unwrap().readToEnd(outBytes).unwrap();
        if (out.isSome() && err.isSome()) Launch.both(one, other);
        else if (err.isSome()) one.run();
        else if (out.isSome()) other.run();
        Counted.drop(out);
        Counted.drop(err);
        return wait_().map(status -> new Output(status, outBytes, errBytes));""", ([f"a0: {CHILD}"], result(OUTPUT), "a0.wait_with_output()"), moves=True)
    RUN.plain("Child", """
    /** The end of this Child: its pipes close. The process goes on, as in Rust. */
    @Override public void dropped() {
        Counted.drop(Option.take(stdin()));
        Counted.drop(Option.take(stdout()));
        Counted.drop(Option.take(stderr()));
    }

    private static String shown(Option<?> pipe, String name) {
        return pipe.isSome() ? "Some(" + name + " { .. })" : "None";
    }

    /** As Rust's {@code Debug} prints it. */
    @Override public String toString() {
        return "Child { stdin: " + shown(stdin, "ChildStdin") + ", stdout: " + shown(stdout, "ChildStdout") + ", stderr: " + shown(stderr, "ChildStderr") + ", .. }";
    }
""")

    def own(java, trait, name, declaration, body):
        add(java, f"std::io::{trait}::{name}", declaration, body, part=f"std::process::{java}", visibility=OVERRIDE)
        RUN.same(java, trait, declaration.split("(")[0].split()[-1], rows=IO.rows)

    own("ChildStdin", "Write", "write", f"{LONG} write(SliceU8 buf)", "return end.write(buf);")
    own("ChildStdin", "Write", "flush", f"{UNIT} flush()", "return Result.ok(Tuple0.UNIT);")
    for java in ("ChildStdout", "ChildStderr"):
        own(java, "Read", "read", f"{LONG} read(SliceMutU8 buf)", "return end.read(buf);")
    for java in ("ChildStdin", "ChildStdout", "ChildStderr"):
        RUN.plain(java, f"""
    /** This pipe itself. Not a Rust function. */
    @Override public {java} self() {{
        return this;
    }}

    /** The end of this pipe, which the child sees. */
    @Override public void dropped() {{
        end.close();
    }}

    /** As Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        return "{java} {{ .. }}";
    }}
""")


def values():
    add = RUN.add
    for name, source in (("piped", "PIPED"), ("inherit", "INHERIT"), ("null", "NULL")):
        java = "null_" if name == "null" else name
        add("Stdio", name, f"static Stdio {java}()", f"return new Stdio(StreamSource.{source});", ([], "std::process::Stdio", f"std::process::Stdio::{name}()"), fallible=False,
            adapted="null is a word of Java" if name == "null" else "")
    for kind, source in (("File", "of(value)"), ("ChildStdin", "of(value)"), ("ChildStdout", "of(value)"), ("ChildStderr", "of(value)"), ("PipeReader", "of(value)"), ("PipeWriter", "of(value)"),
                         ("Stdout", "OUT"), ("Stderr", "ERR")):
        add("Stdio", FROM, f"static Stdio from({kind} value)", f"return new Stdio(StreamSource.{source});", instance=f"From<{kind}>")
    RUN.row("Stdio", "from", ["a0: T"], "std::process::Stdio", "a0.into()", 1, False, moves=True, fallible=False, generics=[INTO])
    RUN.plain("Stdio", """
    /** The end of a Stdio that no Command has. */
    @Override public void dropped() {
        source.dropped();
    }

    /** As Rust's {@code Debug} prints it. */
    @Override public String toString() {
        return "Stdio { .. }";
    }
""")
    field = "a field of Rust"
    add("Output", "status", "ExitStatus status()", "return status;", ([f"a0: &{OUTPUT}"], STATUS, "a0.status"), fallible=False, adapted=field)
    for name in ("stdout", "stderr"):
        add("Output", name, f"SliceU8 {name}()", f"return {name}.asSlice();", ([f"a0: &'a {OUTPUT}"], "&'a [u8]", f"&a0.{name}[..]"), generics=["'a"], fallible=False,
            adapted=f"{field}, lent: into{name.title()} gives the vector itself")
        RUN.plain("Output", f"""
    /** The vector {{@code {name}}}, moved out of this Output. */
    public VecU8 into{name.title()}() {{
        return {name};
    }}
""")
        RUN.row("Output", f"into{name.title()}", [f"a0: {OUTPUT}"], "Vec<u8>", f"a0.{name}", 0, True, moves=True, fallible=False)
    add("Output", CLONE, "Output clone()", "return new Output(status, stdout.clone(), stderr.clone());", ([f"a0: &{OUTPUT}"], OUTPUT, "a0.clone()"), fallible=False)
    add("Output", EQ, "boolean eq(Output other)", "return equals(other);", ([f"a0: &{OUTPUT}", f"a1: &{OUTPUT}"], "bool", "a0 == a1"), fallible=False)
    add("ExitStatus", "success", "boolean success()", "return code == 0;", ([f"a0: &{STATUS}"], "bool", "a0.success()"), fallible=False)
    add("ExitStatus", "code", "Option<Integer> code()", "return Option.some(code);", ([f"a0: &{STATUS}"], "Option<i32>", "a0.code()"), fallible=False, adapted=SIGNAL)
    add("ExitStatus", EQ, "boolean eq(ExitStatus other)", "return code == other.code;", ([f"a0: &{STATUS}", f"a1: &{STATUS}"], "bool", "a0 == a1"), fallible=False)
    add("ExitStatus", DEFAULT, "static ExitStatus default_()", "return new ExitStatus(0);", ([], STATUS, f"{STATUS}::default()"), fallible=False)
    add("ExitCode", FROM, "static ExitCode from(byte code)", "return new ExitCode(code & 255);", instance="From<u8>")
    add("ExitCode", EQ, "boolean eq(ExitCode other)", "return code == other.code;")
    add("ExitCode", DEFAULT, "static ExitCode default_()", "return SUCCESS;")

    add = MODULE.add
    add("Processes", "std::process::id", "static int id()", "return Launch.own();", ([], "i32", "std::process::id() as i32"))
    never = "it never returns, and its result fits where a value must stand"
    add("Processes", "std::process::exit", "static <R> R exit(int code)", "System.exit(code);\n        throw new IllegalStateException();", adapted=f"{never}; Java's shutdown hooks run")
    add("Processes", "std::process::abort", "static <R> R abort()", "Runtime.getRuntime().halt(PathParts.WINDOWS ? 0xC0000409 : 134);\n        throw new IllegalStateException();", adapted=f"{never}; Java's shutdown hooks do not run")
    report, BY = "std::process::Termination::report", "the value is the parameter: main of Java gives nothing back"
    add("Termination", report, "static ExitCode report(ExitCode self)", "return self;", part="std::process::ExitCode", adapted=BY)
    add("Termination", report, "static ExitCode report(Tuple0 self)", "return ExitCode.SUCCESS;", part="unit", adapted=BY)
    add("Termination", report, "static <T, E> ExitCode report(Result<T, E> self)", """if (self.isErr()) {
            Object error = self.unwrapErr();
            System.err.println("Error: " + (error instanceof String ? Shown.debug((String) error) : String.valueOf(error)));
            return ExitCode.FAILURE;
        }
        Object value = self.unwrap();
        if (value instanceof ExitCode) return (ExitCode) value;
        if (value instanceof Result) return report((Result<?, ?>) value);
        if (value instanceof Tuple0) return ExitCode.SUCCESS;
        throw new UnsupportedOperationException(value.getClass().getName() + " is not Termination: Rust does not compile this call");""", part="core::result::Result",
        adapted=BY + "; an error is printed by its toString")


command()
child()
values()


# ---- classes -------------------------------------------------------------------------------------------------

IMPORTS = """import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.support.OsText;
import dev.rjc.runtime.support.PathParts;
import dev.rjc.runtime.support.process.ChildEnd;
import dev.rjc.runtime.support.process.Launch;
import dev.rjc.runtime.support.process.Shown;
import dev.rjc.runtime.support.process.StreamSource;
import dev.rjc.runtime.support.process.Variables;
import dev.rjc.upstream.Rust;
import java.util.ArrayList;
import java.util.List;
"""


def classes(items):
    def made(java, about, head, fields="", forms=RUN, traits=(), missing=None, adapted="", tagged=True):
        tag = ""
        if tagged:
            rust = forms.rust(java)
            tag = families.rust_tag([rust] + families.impl_ids(items, rust, traits, required=traits), adapted=adapted, missing=missing) + "\n"
        text = f"""
/**
{"".join(f" * {line}".rstrip() + chr(10) for line in about.strip().splitlines())} */
{tag}public final class {head} {{
{fields}{forms.body(java)}
}}
"""
        return HEAD + "".join(f"{line}\n" for line in IMPORTS.splitlines() if re.search(rf"\b{line[:-1].rsplit('.', 1)[1]}\b", text)) + text

    iterator = "Java has no associated type: the item type is the first type argument of Iterator"
    walk = ("core::iter::Iterator", "core::iter::ExactSizeIterator")
    ends = "{@link Mem#drop} closes it, which the child sees. Native code must end it so."

    def pipe(java, trait, what):
        return made(java, f"Rust's {{@code std::process::{java}}}: {what}, which {{@link Child}} holds. {ends}", f"{java} implements {trait}<{java}>, Counted",
                    f"    private final ChildEnd end;\n\n    {java}(ChildEnd end) {{\n        this.end = end;\n    }}\n\n", traits=(f"std::io::{trait}", "core::fmt::Debug"),
                    missing={"#read_vectored": VECTORED} if trait == "Read" else {"#write_vectored": VECTORED, **FORMATTED})

    return {
        "Command": made("Command", """Rust's {@code std::process::Command}: a program to start, with its arguments, variables, directory and streams:
{@code new Command("git").arg("status").output()}. No shell reads the arguments; each comes to the program as it is given.

<p>{@link #output} collects what the program writes, {@link #status} waits for its end, {@link #spawn} does not wait.
A file or a pipe that the streams were given is closed with this Command, by {@link Mem#drop}; on the JVM a pipe goes to the first child.""", "Command implements Counted",
                        """    private static final boolean WINDOWS = PathParts.WINDOWS;

    private final String program;
    private final List<String> arguments = new ArrayList<>();
    private final Variables variables = new Variables();
    private String directory;
    private StreamSource stdin, stdout, stderr;

""", traits=("core::fmt::Debug",)),
        "CommandArgs": made("CommandArgs", "Rust's {@code std::process::CommandArgs}: the arguments of a {@link Command}.", "CommandArgs implements Iterator<OsStr, CommandArgs>",
                            "    private final List<String> arguments;\n    private int at;\n\n    CommandArgs(List<String> arguments) {\n        this.arguments = arguments;\n    }\n\n", traits=walk, adapted=iterator),
        "CommandEnvs": made("CommandEnvs", "Rust's {@code std::process::CommandEnvs}: the variables that a {@link Command} sets, and with None those that it removes.",
                            "CommandEnvs implements Iterator<Tuple2<OsStr, Option<OsStr>>, CommandEnvs>",
                            "    private final java.util.Iterator<java.util.Map.Entry<String, String>> left;\n    private int length;\n\n    CommandEnvs(java.util.Map<String, String> changes) {\n        left = changes.entrySet().iterator();\n"
                            "        length = changes.size();\n    }\n\n", traits=walk, adapted=iterator),
        "Child": made("Child", """Rust's {@code std::process::Child}: a program that {@link Command#spawn} has started.

<p>Its end stops no process; it closes the pipes that were not taken. Native code must end it by {@code Mem.drop} or {@link #waitWithOutput}.""", "Child implements Counted",
                      """    private final Launch started;
    private Option<ChildStdin> stdin;
    private Option<ChildStdout> stdout;
    private Option<ChildStderr> stderr;

    Child(Launch started) {
        this.started = started;
        stdin = started.stdin == null ? Option.none() : Option.some(new ChildStdin(started.stdin));
        stdout = started.stdout == null ? Option.none() : Option.some(new ChildStdout(started.stdout));
        stderr = started.stderr == null ? Option.none() : Option.some(new ChildStderr(started.stderr));
    }

""", traits=("core::fmt::Debug",)),
        "ChildStdin": pipe("ChildStdin", "Write", "what the child reads is written here"),
        "ChildStdout": pipe("ChildStdout", "Read", "what the child writes is read here"),
        "ChildStderr": pipe("ChildStderr", "Read", "the errors that the child writes are read here"),
        "Stdio": made("Stdio", "Rust's {@code std::process::Stdio}: what a child has for one of its streams: a new pipe, the stream of this program, nothing, a file, or the pipe of another child.\n\n"
                      "<p>The JVM carries the bytes of a file or another child by a thread, which ends with the JVM; {@code wait_} waits until a file has everything.", "Stdio implements Counted",
                      "    final StreamSource source;\n\n    private Stdio(StreamSource source) {\n        this.source = source;\n    }\n\n", traits=("core::fmt::Debug",)),
        "Output": made("Output", "Rust's {@code std::process::Output}: how a program ended and what it wrote.", "Output", """    private final ExitStatus status;
    private final VecU8 stdout, stderr;

    Output(ExitStatus status, VecU8 stdout, VecU8 stderr) {
        this.status = status;
        this.stdout = stdout;
        this.stderr = stderr;
    }

    @Override public boolean equals(Object other) {
        return other instanceof Output && ((Output) other).status.eq(status) && ((Output) other).stdout.eq(stdout) && ((Output) other).stderr.eq(stderr);
    }

    @Override public int hashCode() {
        return 31 * (31 * status.hashCode() + stdout.toString().hashCode()) + stderr.toString().hashCode();
    }

    /** As Rust's {@code Debug} prints it. */
    @Override public String toString() {
        int code = status.code().unwrap();
        String held = PathParts.WINDOWS ? "ExitStatus(" + Integer.toUnsignedString(code) + ")" : "unix_wait_status(" + (code << 8) + ")";
        return "Output { status: ExitStatus(" + held + "), stdout: " + Shown.debug(stdout) + ", stderr: " + Shown.debug(stderr) + " }";
    }

""", traits=("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::fmt::Debug")),
        "ExitStatus": made("ExitStatus", f"Rust's {{@code std::process::ExitStatus}}: how a program ended. {SIGNAL}.", "ExitStatus", """    private final int code;

    ExitStatus(int code) {
        this.code = code;
    }

    @Override public boolean equals(Object other) {
        return other instanceof ExitStatus && ((ExitStatus) other).code == code;
    }

    @Override public int hashCode() {
        return code;
    }

    /** As Rust's {@code Display} prints it. */
    @Override public String toString() {
        if (!PathParts.WINDOWS) return "exit status: " + code;
        return "exit code: " + (code < 0 ? "0x" + Integer.toHexString(code) : String.valueOf(code));
    }

""", traits=("core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq", "core::default::Default", "core::fmt::Display")),
        "ExitCode": made("ExitCode", "Rust's {@code std::process::ExitCode}: the code that a program ends with. Java's {@code main} returns nothing: {@link #exitProcess} ends the program with it.", "ExitCode",
                         """    /** The code of a program that did its work: 0. */
    @Rust("std::process::ExitCode::SUCCESS")
    public static final ExitCode SUCCESS = new ExitCode(0);

    /** The code of a program that failed: 1. */
    @Rust("std::process::ExitCode::FAILURE")
    public static final ExitCode FAILURE = new ExitCode(1);

    private final int code;

    private ExitCode(int code) {
        this.code = code;
    }

    /** Ends this program with the code. Rust's function of this name is not stable yet. */
    public <R> R exitProcess() {
        return Processes.exit(code);
    }

    @Override public boolean equals(Object other) {
        return other instanceof ExitCode && ((ExitCode) other).code == code;
    }

    @Override public int hashCode() {
        return code;
    }

    /** As Rust's {@code Debug} prints it. */
    @Override public String toString() {
        return (PathParts.WINDOWS ? "ExitCode(ExitCode(" : "ExitCode(unix_exit_status(") + code + "))";
    }

""", traits=("core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::default::Default", "core::fmt::Debug")),
        "Processes": made("Processes", "The functions of Rust's module {@code std::process}.", "Processes", "    private Processes() {}\n\n", forms=MODULE, tagged=False),
        "Termination": made("Termination", "Rust's trait {@code std::process::Termination}, as functions: the code for what a {@code main} gives back.", "Termination", "    private Termination() {}\n\n", forms=MODULE),
    }


# ---- native forms ------------------------------------------------------------------------------------------

LATER = "<assigned before use>"
NATIVE_TYPES = tuple((f"dev.rjc.rust.{java}", (f"std::process::{rust}", initial, how)) for java, rust, initial, how in (
    ("Command", "Command", 'std::process::Command::new("")', "owned"), ("Child", "Child", LATER, "owned"), ("ChildStdin", "ChildStdin", LATER, "owned"), ("ChildStdout", "ChildStdout", LATER, "owned"),
    ("ChildStderr", "ChildStderr", LATER, "owned"), ("Stdio", "Stdio", LATER, "owned"), ("Output", "Output", LATER, "owned"), ("ExitStatus", "ExitStatus", "std::process::ExitStatus::default()", "copy"),
    ("CommandArgs", "CommandArgs<'_>", LATER, "owned"), ("CommandEnvs", "CommandEnvs<'_>", LATER, "owned")))
ITEMS = ("(&'a std::ffi::OsStr, Option<&'a std::ffi::OsStr>)",)


# ---- tests ---------------------------------------------------------------------------------------------------

from generate_process_cases import HELPERS, RUST_PRELUDE, cases      # noqa: E402  the table alone, as it is long

TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Starts programs by std::process (tools/generators/generate_process.py).", rust_prelude=RUST_PRELUDE, java_helpers=HELPERS, parts=2, system="Windows")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = RUN.members + MODULE.members
        generate_cases.check_usable(items, everything)
        texts = classes(items)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in texts.items()}}
        self.rust_types = {**{java: RUN.rust(java) for java in RUN.types}, "Processes": "std::process::Processes", "Termination": "std::process::Termination"}
        self.count = self.rules = len(everything)
        self.classes = len(texts)
        self.rows, self.types = RUN.rows + MODULE.rows, NATIVE_TYPES

    def rust_program(self):
        return TABLE.rust_programs()
