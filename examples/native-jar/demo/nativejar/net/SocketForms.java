package demo.nativejar.net;

import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.net.SocketAddr;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.time.Duration;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.std.io.BufReader;
import dev.rjc.rust.std.io.IoError;
import dev.rjc.rust.std.io.IoLines;
import dev.rjc.rust.std.net.Incoming;
import dev.rjc.rust.std.net.Shutdown;
import dev.rjc.rust.std.net.TcpListener;
import dev.rjc.rust.std.net.TcpStream;
import dev.rjc.rust.std.net.UdpSocket;
import dev.rjc.rust.alloc.string.RustString;

/** Rust's sockets in native code. Threads of Java call these methods, and the two sides talk over the network of this computer. */
public final class SocketForms {
    private SocketForms() {}

    /** Serves a number of connections at a port that the system chooses and that it tells the listener at {@code control}; gives the sum of all bytes. */
    public static long serve(char control, int connections) {
        TcpListener listener = TcpListener.bind("127.0.0.1:0").unwrap();
        char port = listener.localAddr().unwrap().port();
        TcpStream tells = TcpStream.connect("127.0.0.1", control).unwrap();
        VecU8 number = new VecU8();
        number.push((byte) (port >> 8));
        number.push((byte) port);
        tells.writeAll(number.asSlice()).unwrap();
        Mem.drop(tells);
        long sum = 0;
        for (int index = 0; index < connections; index++) {
            Tuple2<TcpStream, SocketAddr> accepted = listener.accept().unwrap();
            TcpStream stream = accepted._0();
            VecU8 bytes = new VecU8();
            stream.readToEnd(bytes).unwrap();
            for (int at = 0; at < bytes.len(); at++) sum += bytes.asSlice().index(at) & 255;
            bytes.asMutSlice().reverse();
            stream.writeAll(bytes.asSlice()).unwrap();
            Mem.drop(stream);
        }
        Mem.drop(listener);
        return sum;
    }

    /** Sends a text and gives a hash of the answer, or the code of the system, negative. */
    public static long ask(char port, String text) {
        Result<TcpStream, IoError> connected = TcpStream.connect("127.0.0.1", port);
        if (connected.isErr()) return -connected.unwrapErr().rawOsError().unwrapOr(1);
        TcpStream stream = connected.unwrap();
        stream.setNodelay(true).unwrap();
        stream.writeAll(Str.asBytes(text)).unwrap();
        stream.shutdown(Shutdown.Write).unwrap();
        VecU8 answer = new VecU8();
        stream.readToEnd(answer).unwrap();
        Mem.drop(stream);
        long hash = answer.len();
        for (int at = 0; at < answer.len(); at++) hash = hash * 31 + answer.asSlice().index(at);
        return hash;
    }

    /** Counts the lines that come from a connection. */
    public static long lines(char port) {
        IoLines<BufReader<TcpStream>> lines = new BufReader<>(TcpStream.connect("127.0.0.1", port).unwrap()).lines();
        long count = 0;
        for (Option<Result<RustString, IoError>> line = lines.next(); line.isSome(); line = lines.next()) count += line.unwrap().unwrap().len();
        Mem.drop(lines);
        return count;
    }

    /** Both ends in one thread: what is sent waits in the system. */
    public static int alone() {
        TcpListener listener = TcpListener.bind("127.0.0.1:0").unwrap();
        TcpStream one = TcpStream.connect(listener.localAddr().unwrap()).unwrap();
        one.writeAll(Str.asBytes("abc")).unwrap();
        Mem.drop(one);
        Incoming all = listener.incoming();
        TcpStream other = all.next().unwrap().unwrap();
        VecU8 bytes = new VecU8();
        long count = other.readToEnd(bytes).unwrap();
        Mem.drop(other);
        Mem.drop(listener);
        return (int) count * 1000 + bytes.asSlice().index(2);
    }

    public static long datagrams(String text) {
        UdpSocket one = UdpSocket.bind("127.0.0.1:0").unwrap();
        UdpSocket other = UdpSocket.bind("127.0.0.1", (char) 0).unwrap();
        long sent = one.sendTo(Str.asBytes(text), other.localAddr().unwrap()).unwrap();
        VecU8 room = new VecU8();
        room.resize(100, (byte) 0);
        Tuple2<Long, SocketAddr> got = other.recvFrom(room.asMutSlice()).unwrap();
        boolean same = got._1().eq(one.localAddr().unwrap());
        other.setReadTimeout(Option.some(Duration.fromMillis(20))).unwrap();
        boolean late = other.recv(room.asMutSlice()).isErr();
        Mem.drop(one);
        Mem.drop(other);
        return sent * 1000 + got._0() * 10 + (same ? 1 : 0) + (late ? 2 : 0);
    }
}
