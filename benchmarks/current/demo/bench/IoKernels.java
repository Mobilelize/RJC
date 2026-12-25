package demo.bench;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.std.fs.File;
import dev.rjc.rust.std.io.BufReader;
import dev.rjc.rust.std.io.BufWriter;
import dev.rjc.rust.std.io.Io;
import dev.rjc.rust.std.io.IoError;
import dev.rjc.rust.std.io.IoLines;
import dev.rjc.rust.std.net.TcpListener;
import dev.rjc.rust.std.net.TcpStream;

/**
 * Files and sockets with Rust's functions. Compiled by javac this is RJC on the JVM; packaged, native code. IoKernelsApp has the same work
 * with Java's streams, io.rs in Rust.
 */
public final class IoKernels {
    private IoKernels() {}

    public static long writeLines(String path, int count) {
        BufWriter<File> writer = new BufWriter<>(File.create(path).unwrap());
        for (int index = 0; index < count; index++) writer.writeAll(Str.asBytes(index % 2 == 0 ? "a line of some length\n" : "and a shorter one\n")).unwrap();
        writer.flush().unwrap();
        Mem.drop(writer);
        return count;
    }

    public static long readLines(String path) {
        IoLines<BufReader<File>> lines = new BufReader<>(File.open(path).unwrap()).lines();
        long total = 0;
        for (Option<Result<RustString, IoError>> line = lines.next(); line.isSome(); line = lines.next()) total += line.unwrap().unwrap().len();
        Mem.drop(lines);
        return total;
    }

    /** The same with one text for all lines, which keeps its memory. */
    public static long reuseLine(String path) {
        BufReader<File> reader = new BufReader<>(File.open(path).unwrap());
        RustString line = new RustString();
        long total = 0;
        while (reader.readLine(line).unwrap() != 0) {
            total += line.len() - 1;
            line.clear();
        }
        Mem.drop(reader);
        return total;
    }

    public static long readAll(String path) {
        File file = File.open(path).unwrap();
        VecU8 bytes = new VecU8();
        long count = file.readToEnd(bytes).unwrap();
        Mem.drop(file);
        return count * 10 + bytes.asSlice().index(count / 2) % 10;
    }

    /** Each read asks the system for a few bytes. */
    public static long smallReads(String path, int count) {
        File file = File.open(path).unwrap();
        VecU8 room = new VecU8();
        room.resize(64, (byte) 0);
        long total = 0;
        for (int index = 0; index < count; index++) total += file.read(room.asMutSlice()).unwrap() + room.asSlice().index(5);
        Mem.drop(file);
        return total;
    }

    public static long open(String path, int count) {
        long total = 0;
        for (int index = 0; index < count; index++) {
            File file = File.open(path).unwrap();
            total += file.metadata().unwrap().len();
            Mem.drop(file);
        }
        return total;
    }

    public static long copy(String from, String to) {
        File source = File.open(from).unwrap();
        File target = File.create(to).unwrap();
        long count = Io.copy(source, target).unwrap();
        Mem.drop(source);
        Mem.drop(target);
        return count;
    }

    /** Both ends of a connection in one thread: a message goes there and back. */
    public static long echo(int count, int size) {
        TcpListener listener = TcpListener.bind("127.0.0.1:0").unwrap();
        TcpStream one = TcpStream.connect(listener.localAddr().unwrap()).unwrap();
        TcpStream other = listener.accept().unwrap()._0();
        one.setNodelay(true).unwrap();
        other.setNodelay(true).unwrap();
        VecU8 message = new VecU8();
        message.resize(size, (byte) 1);
        long total = 0;
        for (int index = 0; index < count; index++) {
            one.writeAll(message.asSlice()).unwrap();
            other.readExact(message.asMutSlice()).unwrap();
            message.asMutSlice().set(0, (byte) (index & 7));
            other.writeAll(message.asSlice()).unwrap();
            one.readExact(message.asMutSlice()).unwrap();
            total += message.asSlice().index(0);
        }
        Mem.drop(one);
        Mem.drop(other);
        Mem.drop(listener);
        return total;
    }
}
