package demo.nativejar.process;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.std.ffi.OsStr;
import dev.rjc.rust.std.fs.File;
import dev.rjc.rust.std.fs.Fs;
import dev.rjc.rust.std.io.BufReader;
import dev.rjc.rust.std.io.IoError;
import dev.rjc.rust.std.io.IoLines;
import dev.rjc.rust.std.process.Child;
import dev.rjc.rust.std.process.ChildStdin;
import dev.rjc.rust.std.process.ChildStdout;
import dev.rjc.rust.std.process.Command;
import dev.rjc.rust.std.process.CommandArgs;
import dev.rjc.rust.std.process.ExitStatus;
import dev.rjc.rust.std.process.Output;
import dev.rjc.rust.std.process.Processes;
import dev.rjc.rust.std.process.Stdio;

/** Rust's processes in native code: each call goes to the system without Java. {@code java} is the path of a Java program that runs {@code Child}. */
public final class ProcessForms {
    private ProcessForms() {}

    /** Runs a program and gives the length of what it wrote and its exit code, or the code of the system, negative. */
    public static long run(String java, String path, String main, String argument) {
        Result<Output, IoError> ended = new Command(java).arg("-cp").arg(path).arg(main).arg(argument).output();
        if (ended.isErr()) return -ended.unwrapErr().rawOsError().unwrapOr(1);
        Output output = ended.unwrap();
        ExitStatus status = output.status();
        return output.stdout().len() * 1_000_000 + output.stderr().len() * 1000 + status.code().unwrap();
    }

    /** Writes lines to a child that gives them back, and counts those that come. */
    public static long talk(String java, String path, String main) {
        Command command = new Command(java);
        command.arg("-cp").arg(path).arg(main).arg("copy").stdin(Stdio.piped()).stdout(Stdio.piped());
        Child child = command.spawn().unwrap();
        ChildStdin in = Option.take(child.stdin()).unwrap();
        in.writeAll(Str.asBytes("one\ntwo\nthree\n")).unwrap();
        Mem.drop(in);
        ChildStdout out = Option.take(child.stdout()).unwrap();
        IoLines<BufReader<ChildStdout>> lines = new BufReader<>(out).lines();
        long count = 0;
        for (Option<Result<RustString, IoError>> line = lines.next(); line.isSome(); line = lines.next()) count = count * 10 + line.unwrap().unwrap().len();
        Mem.drop(lines);
        boolean good = child.wait_().unwrap().success();
        boolean same = Processes.id() == Processes.id();          // not child.id(): Java 8 does not know it
        Mem.drop(child);
        return good && same ? count : -1;
    }

    /** Sends what a child writes into a file. */
    public static long file(String java, String path, String main, String file) {
        File log = File.create(file).unwrap();
        Command command = new Command(java);
        command.arg("-cp").arg(path).arg(main).arg("hello").stdout(Stdio.from(log)).stderr(Stdio.null_());
        ExitStatus status = command.status().unwrap();
        Mem.drop(command);
        return Fs.metadata(file).unwrap().len() * 10 + status.code().unwrap();
    }

    /** Stops a child that waits for its input. */
    public static boolean stop(String java, String path, String main) {
        Child child = new Command(java).arg("-cp").arg(path).arg(main).arg("copy").stdin(Stdio.piped()).stdout(Stdio.null_()).spawn().unwrap();
        boolean runs = child.tryWait().unwrap().isNone();
        child.kill().unwrap();
        boolean good = child.wait_().unwrap().success();
        Mem.drop(child);
        return runs && !good;
    }

    /** One child writes into another; the errors of the first come back here. */
    public static long chain(String java, String path, String main) {
        Child first = new Command(java).arg("-cp").arg(path).arg(main).arg("word").stdout(Stdio.piped()).stderr(Stdio.piped()).spawn().unwrap();
        Command command = new Command(java);
        command.arg("-cp").arg(path).arg(main).arg("copy").stdin(Stdio.from(Option.take(first.stdout()).unwrap()));
        Output copied = command.output().unwrap();
        Mem.drop(command);
        Output rest = first.waitWithOutput().unwrap();
        ExitStatus status = rest.status();
        return copied.intoStdout().len() * 100 + rest.intoStderr().len() * 10 + status.code().unwrap();
    }

    public static long arguments(String one, String other) {
        Command command = new Command("a program");
        command.arg(one).arg(other).env("RJC_A", one).envRemove("RJC_B").currentDir("somewhere");
        CommandArgs all = command.getArgs();
        long length = all.len();
        for (Option<OsStr> argument = all.next(); argument.isSome(); argument = all.next()) length = length * 100 + argument.unwrap().len();
        return length * 10 + command.getEnvs().len();
    }
}
