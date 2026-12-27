package dev.rjc.runtime.support.net;

import dev.rjc.runtime.bridge.NativeCleaner;
import dev.rjc.runtime.support.net.NetErrors.Refused;
import dev.rjc.rust.Panic;
import dev.rjc.rust.core.net.Ipv4Addr;
import dev.rjc.rust.core.net.Ipv6Addr;
import dev.rjc.rust.core.net.SocketAddr;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.time.Duration;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.primitive.slice.SliceMutU8;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ProtocolFamily;
import java.net.SocketAddress;
import java.net.SocketOption;
import java.net.StandardProtocolFamily;
import java.net.StandardSocketOptions;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.channels.DatagramChannel;
import java.nio.channels.MembershipKey;
import java.nio.channels.NetworkChannel;
import java.nio.channels.SelectableChannel;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.AbstractMap;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * A socket, which every clone of a {@code TcpStream}, a {@code TcpListener} or a {@code UdpSocket} shares with its options.
 *
 * <p>Java's channel never blocks here. A call that finds nothing to do waits with a selector, one for each direction, so that one
 * thread reads while another writes, a time-out holds, and the socket can be changed while a thread waits. Java has no
 * {@code MSG_PEEK}: what is peeked at is kept here for the next read. Not a Rust item.
 */
public final class OpenSocket {
    private static final int PIECE = 1 << 18;        // Java copies through a buffer outside the heap as large as a transfer

    private final Held held;
    private final SelectableChannel channel;
    private final boolean six;
    private final NativeCleaner.Registration cleaner;
    private final ReentrantLock reading = new ReentrantLock(), writing = new ReentrantLock();
    private volatile boolean blocking = true, inputShut, outputShut;
    private volatile Duration readTimeout, writeTimeout;         // null: none
    private int sockets = 1;
    private byte[] peeked = {};                                  // of a stream
    private int peekedAt, peekedCount;
    private ByteBuffer datagram;                                 // of a UdpSocket: the last one, kept if peekedFrom is set
    private SocketAddress peekedFrom;
    private final Map<Object, MembershipKey> groups = new HashMap<>();

    private OpenSocket(Held held, boolean six) {
        this.held = held;
        this.channel = held.channel;
        this.six = six;
        cleaner = NativeCleaner.register(this, held);
    }

    /** What goes back to the system, also when a socket is forgotten. */
    private static final class Held implements Runnable {
        final SelectableChannel channel;
        final Waiter input, output;

        Held(SelectableChannel channel) throws IOException {
            this.channel = channel;
            input = new Waiter(channel);
            output = new Waiter(channel);
            channel.configureBlocking(false);
        }

        /** The selectors first: Java keeps a socket open as long as one knows it. */
        @Override public void run() {
            input.close();
            output.close();
            shut(channel);
        }
    }

    private static void shut(AutoCloseable resource) {
        try {
            if (resource != null) resource.close();
        } catch (Exception lost) {
            // As in Rust, which has nobody to tell when a socket is dropped.
        }
    }

    /** Waits for one direction of a channel. */
    private static final class Waiter {
        private final SelectableChannel channel;
        private Selector selector;
        private boolean closed;

        Waiter(SelectableChannel channel) {
            this.channel = channel;
        }

        private synchronized Selector selector() throws IOException {
            if (closed) throw new Panic("this socket was dropped");
            if (selector == null) selector = Selector.open();
            return selector;
        }

        /** Returns when the channel is ready, when someone woke this, or after the time, of which 0 has no end. */
        void await(int operation, long millis) throws IOException {
            Selector selector = selector();
            SelectionKey key = channel.keyFor(selector);
            if (key == null) channel.register(selector, operation);
            else key.interestOps(operation);
            selector.select(millis);
            selector.selectedKeys().clear();
            uninterrupted();
        }

        synchronized void wake() {
            if (selector != null) selector.wakeup();
        }

        synchronized void close() {
            closed = true;
            shut(selector);
        }
    }

    /** Java closes the socket under a thread that is interrupted. */
    private static void uninterrupted() {
        if (Thread.currentThread().isInterrupted()) throw new IllegalStateException("the thread was interrupted while it used a socket");
    }

    /** What may fail with an exception of Java. */
    private interface Action<T> {
        T run() throws IOException;
    }

    private synchronized void open() {
        if (sockets == 0) throw new Panic("this socket was dropped");
    }

    private static <T> Result<T, IoError> attempt(Action<T> action) {
        try {
            return Result.ok(action.run());
        } catch (IOException thrown) {
            return Result.err(NetErrors.of(thrown));
        }
    }

    private <T> Result<T, IoError> use(Action<T> action) {
        open();
        return attempt(action);
    }

    /** An action of one direction, which one thread does at a time. */
    private <T> Result<T, IoError> one(ReentrantLock direction, Action<T> action) {
        open();
        uninterrupted();
        return attempt(() -> {
            if (blocking) direction.lock();
            else if (!direction.tryLock()) throw new Refused(NetErrors.WOULD_BLOCK);
            try {
                return action.run();
            } finally {
                direction.unlock();
            }
        });
    }

    /** Waits until the socket is ready, or throws what Rust returns. */
    private void ready(Waiter waiter, int operation, long end, Duration timeout) throws IOException {
        if (!blocking) throw new Refused(NetErrors.WOULD_BLOCK);
        long millis = 0;
        if (timeout != null) {
            millis = left(end);
            if (millis <= 0) throw new Refused(NetErrors.TIMED_OUT);
        }
        waiter.await(operation, millis);
    }

    private static long left(long end) {
        return (end - System.nanoTime() + 999_999) / 1_000_000;
    }

    /** The time of the clock when a time-out is over; at most a century from now, which nobody waits for. */
    private static long end(Duration timeout) {
        if (timeout == null) return 0;
        long secs = timeout.asSecs();
        return System.nanoTime() + (secs < 0 || secs > 3_000_000_000L ? TimeUnit.SECONDS.toNanos(3_000_000_000L) : secs * 1_000_000_000 + timeout.subsecNanos());
    }

    // ---- one socket, several owners -------------------------------------------------------------------------

    /** One more owner. */
    public synchronized OpenSocket shared() {
        open();
        sockets++;
        return this;
    }

    /** One owner fewer; the last closes the socket. */
    public synchronized void close() {
        if (sockets > 0 && --sockets == 0) cleaner.clean();
    }

    // ---- opening --------------------------------------------------------------------------------------------

    /** A channel of one version of the addresses, as Rust opens it; Java before 15 has streams and listeners of both alone. */
    private static <C> C channel(Class<C> type, boolean six, Action<C> both) throws IOException {
        try {
            return type.cast(type.getMethod("open", ProtocolFamily.class).invoke(null, six ? StandardProtocolFamily.INET6 : StandardProtocolFamily.INET));
        } catch (InvocationTargetException thrown) {
            if (thrown.getCause() instanceof IOException) throw (IOException) thrown.getCause();
            if (thrown.getCause() instanceof UnsupportedOperationException) throw new Refused(NetErrors.code(10047, 97, 47));
            throw new IllegalStateException(thrown.getCause());
        } catch (ReflectiveOperationException old) {
            return both.run();
        }
    }

    /** Windows sends nothing to the address that stands for all; Java would take this computer. */
    private static InetSocketAddress target(SocketAddr address) throws IOException {
        if (NetErrors.WINDOWS && (address.port() == 0 || address.ip().isUnspecified())) throw new Refused(NetErrors.NOT_AVAILABLE);
        return NetAddress.java(address);
    }

    /** Whether the socket has an address of version 6 that is not the one for all, which makes it one of version 6 alone on Linux (inet6_bind). */
    private boolean sixAlone() throws IOException {
        return six && !((InetSocketAddress) ((NetworkChannel) channel).getLocalAddress()).getAddress().isAnyLocalAddress();
    }

    /** The address for a datagram, refused as the system refuses one of the other version. */
    private InetSocketAddress destination(SocketAddr address) throws IOException {
        if (!NetErrors.WINDOWS && address.isIpv4() && sixAlone()) throw new Refused(NetErrors.code(0, 101, 22));
        if (address.isIpv6() && !six) throw new Refused(NetErrors.code(10047, 97, 65));
        if (NetErrors.WINDOWS && address.isIpv4() && six) throw new Refused(10014);
        if (NetErrors.WINDOWS && address.ip().isUnspecified() || address.port() == 0 && (NetErrors.LINUX || NetErrors.MAC && address.isIpv6())) throw new Refused(NetErrors.code(10049, 22, 49));
        return NetAddress.java(address);
    }

    /** {@code TcpStream::connect} for one address, or with a time {@code connect_timeout}. */
    public static Result<OpenSocket, IoError> connect(SocketAddr address, Duration timeout) {
        uninterrupted();
        return attempt(() -> {
            SocketChannel stream = channel(SocketChannel.class, address.isIpv6(), SocketChannel::open);
            Held held = null;
            try {
                held = new Held(stream);
                if (!stream.connect(target(address))) {
                    if (timeout != null && timeout.isZero()) throw new Refused(ErrorKind.InvalidInput, "cannot set a 0 duration timeout");
                    long end = end(timeout);
                    while (!stream.finishConnect()) {
                        long millis = timeout == null ? 0 : left(end);
                        if (timeout != null && millis <= 0) throw new Refused(ErrorKind.TimedOut, "connection timed out");
                        held.output.await(SelectionKey.OP_CONNECT, millis);
                    }
                }
                return new OpenSocket(held, address.isIpv6());
            } catch (IOException | RuntimeException thrown) {
                if (held != null) held.run();
                shut(stream);
                throw thrown;
            }
        });
    }

    /** {@code TcpListener::bind} for one address. */
    public static Result<OpenSocket, IoError> listen(SocketAddr address) {
        return attempt(() -> {
            ServerSocketChannel listener = channel(ServerSocketChannel.class, address.isIpv6(), ServerSocketChannel::open);
            try {
                if (!NetErrors.WINDOWS) listener.setOption(StandardSocketOptions.SO_REUSEADDR, true);
                listener.bind(NetAddress.java(address), 128);
                return new OpenSocket(new Held(listener), address.isIpv6());
            } catch (IOException | RuntimeException thrown) {
                shut(listener);
                throw thrown;
            }
        });
    }

    /** {@code UdpSocket::bind} for one address. */
    public static Result<OpenSocket, IoError> datagrams(SocketAddr address) {
        return attempt(() -> {
            DatagramChannel socket = channel(DatagramChannel.class, address.isIpv6(), DatagramChannel::open);
            try {
                socket.bind(NetAddress.java(address));
                return new OpenSocket(new Held(socket), address.isIpv6());
            } catch (IOException | RuntimeException thrown) {
                shut(socket);
                throw thrown;
            }
        });
    }

    /** {@code TcpListener::accept}. */
    public Result<Tuple2<OpenSocket, SocketAddr>, IoError> accept() {
        return one(reading, () -> {
            while (true) {
                SocketChannel stream = ((ServerSocketChannel) channel).accept();
                if (stream != null) {
                    try {
                        OpenSocket accepted = new OpenSocket(new Held(stream), six);
                        // Linux alone gives a new stream that blocks whatever its listener does.
                        if (NetErrors.WINDOWS || NetErrors.MAC) accepted.blocking = blocking;
                        return new Tuple2<>(accepted, NetAddress.rust(stream.getRemoteAddress(), six));
                    } catch (IOException | RuntimeException thrown) {
                        shut(stream);
                        throw thrown;
                    }
                }
                ready(held.input, SelectionKey.OP_ACCEPT, 0, null);
            }
        });
    }

    // ---- streams --------------------------------------------------------------------------------------------

    /** Reads what is there, after waiting for the first byte if asked to; -1 at the end. */
    private int more(byte[] to, int offset, int length, boolean wait, long end, Duration timeout) throws IOException {
        for (int done = 0; ; ) {
            if (inputShut) return done > 0 ? done : -1;
            int wanted = Math.min(length - done, PIECE), count;
            try {
                count = ((SocketChannel) channel).read(ByteBuffer.wrap(to, offset + done, wanted));
            } catch (IOException thrown) {
                if (done > 0) return done;          // the next read tells
                if (inputShut) return -1;
                throw thrown;
            }
            if (count < 0) return done > 0 ? done : -1;
            done += count;
            if (done == length || count < wanted && (done > 0 || !wait)) return done;
            if (count == 0) ready(held.input, SelectionKey.OP_READ, end, timeout);
        }
    }

    /** {@code TcpStream::read}. */
    public Result<Long, IoError> read(SliceMutU8 to) {
        return one(reading, () -> {
            if (to.length == 0) return 0L;
            int done = Math.min(peekedCount, to.length);
            System.arraycopy(peeked, peekedAt, to.data, to.offset, done);
            peekedAt += done;
            peekedCount -= done;
            if (done == to.length) return (long) done;
            Duration timeout = readTimeout;
            boolean first = done == 0;
            try {
                int count = more(to.data, to.offset + done, to.length - done, first, end(timeout), timeout);
                return (long) done + Math.max(count, 0);
            } catch (IOException thrown) {
                if (first) throw thrown;
                return (long) done;
            }
        });
    }

    /** {@code TcpStream::peek}. */
    public Result<Long, IoError> peek(SliceMutU8 to) {
        return one(reading, () -> {
            if (to.length > peekedCount) {
                byte[] room = new byte[to.length];
                System.arraycopy(peeked, peekedAt, room, 0, peekedCount);
                peeked = room;
                peekedAt = 0;
                Duration timeout = readTimeout;
                try {
                    peekedCount += Math.max(more(room, peekedCount, to.length - peekedCount, peekedCount == 0, end(timeout), timeout), 0);
                } catch (IOException thrown) {
                    if (peekedCount == 0) throw thrown;
                }
            }
            int count = Math.min(peekedCount, to.length);
            System.arraycopy(peeked, peekedAt, to.data, to.offset, count);
            return (long) count;
        });
    }

    /** {@code TcpStream::write}: all bytes, unless the socket does not block or its time is over. */
    public Result<Long, IoError> write(SliceU8 from) {
        return one(writing, () -> {
            if (outputShut) throw new Refused(NetErrors.SHUT);
            Duration timeout = writeTimeout;
            long end = end(timeout);
            int done = 0;
            try {
                while (done < from.length) {
                    int wanted = Math.min(from.length - done, PIECE), count = ((SocketChannel) channel).write(ByteBuffer.wrap(from.data, from.offset + done, wanted));
                    done += count;
                    if (count == 0) ready(held.output, SelectionKey.OP_WRITE, end, timeout);
                }
            } catch (IOException thrown) {
                if (done == 0) throw thrown;
            }
            return (long) done;
        });
    }

    /** {@code TcpStream::shutdown}; a thread that waits for the direction goes on. */
    public Result<Tuple0, IoError> shutdown(boolean input, boolean output) {
        return use(() -> {
            SocketChannel stream = (SocketChannel) channel;
            // macOS alone tells that nothing was open any more.
            if (NetErrors.MAC && (!input || inputShut) && (!output || outputShut)) throw new Refused(NetErrors.NOT_CONNECTED);
            if (input) {
                inputShut = true;
                stream.shutdownInput();
                held.input.wake();
            }
            if (output) {
                outputShut = true;
                stream.shutdownOutput();
                held.output.wake();
            }
            return Tuple0.UNIT;
        });
    }

    // ---- datagrams -----------------------------------------------------------------------------------------

    /** {@code UdpSocket::recv_from} and {@code peek_from}. */
    public Result<Tuple2<Long, SocketAddr>, IoError> receive(SliceMutU8 to, boolean peek) {
        return one(reading, () -> {
            if (datagram == null) datagram = ByteBuffer.allocateDirect(1 << 16);
            SocketAddress from = peekedFrom;
            Duration timeout = readTimeout;
            long end = end(timeout);
            while (from == null) {
                ((Buffer) datagram).clear();          // Java 8 has it there alone
                from = ((DatagramChannel) channel).receive(datagram);
                if (from == null) ready(held.input, SelectionKey.OP_READ, end, timeout);
                else ((Buffer) datagram).flip();
            }
            peekedFrom = peek ? from : null;
            int count = Math.min(datagram.limit(), to.length);
            ((Buffer) datagram).position(0);
            datagram.get(to.data, to.offset, count);
            // Windows tells that the rest is lost.
            if (NetErrors.WINDOWS && datagram.limit() > to.length) throw new Refused(NetErrors.TOO_LONG);
            return new Tuple2<>((long) count, NetAddress.rust(from, six));
        });
    }

    /** {@code UdpSocket::send}, or with an address {@code send_to}. */
    public Result<Long, IoError> send(SliceU8 from, SocketAddr to) {
        return one(writing, () -> {
            DatagramChannel socket = (DatagramChannel) channel;
            InetSocketAddress target = to == null ? null : destination(to);
            SocketAddress connected = socket.getRemoteAddress();
            if (target == null && connected == null) throw new Refused(NetErrors.NO_DESTINATION);
            if (target != null && connected != null && !target.equals(connected)) {
                throw new Refused(ErrorKind.Unsupported, "Java sends from a connected UdpSocket to its peer alone");
            }
            // Windows and macOS send such a datagram, which nobody can get; Java refuses to.
            if (target != null && target.getPort() == 0) return (long) from.length;
            ByteBuffer bytes = ByteBuffer.wrap(from.data, from.offset, from.length);
            Duration timeout = writeTimeout;
            long end = end(timeout);
            while (true) {
                int count = target == null ? socket.write(bytes) : socket.send(bytes, target);
                if (count > 0 || from.length == 0) return (long) count;
                ready(held.output, SelectionKey.OP_WRITE, end, timeout);
            }
        });
    }

    /** {@code UdpSocket::connect} for one address. */
    public Result<Tuple0, IoError> connect(SocketAddr address) {
        return use(() -> {
            DatagramChannel socket = (DatagramChannel) channel;
            if (NetErrors.LINUX && address.isIpv4() && sixAlone()) throw new Refused(97);
            if (NetErrors.MAC && address.isIpv6() && !six) throw new Refused(22);
            InetSocketAddress target = destination(address);
            if (target.getPort() == 0) throw NetErrors.MAC ? new Refused(NetErrors.NOT_AVAILABLE) : new Refused(ErrorKind.Unsupported, "Java connects a UdpSocket to no port 0");
            if (socket.isConnected()) socket.disconnect();
            try {
                socket.connect(target);
            } catch (java.net.PortUnreachableException earlier) {
                // Older versions of Java read what had arrived once the socket is connected, and may find the answer to a datagram sent before.
                if (!socket.isConnected()) throw earlier;
            }
            return Tuple0.UNIT;
        });
    }

    /** {@code join_multicast_v4} and {@code leave_multicast_v4}; the unspecified interface is the choice of the system. */
    public Result<Tuple0, IoError> group(Ipv4Addr group, Ipv4Addr from, boolean join) {
        return use(() -> {
            if (six) throw new Refused(NetErrors.INVALID);
            InetAddress all = NetAddress.ip(group);
            return group(all, !all.isMulticastAddress() ? null : from.isUnspecified() ? route(all) : NetworkInterface.getByInetAddress(NetAddress.ip(from)), join);
        });
    }

    /** {@code join_multicast_v6} and {@code leave_multicast_v6}; the interface 0 is the choice of the system. */
    public Result<Tuple0, IoError> group(Ipv6Addr group, int from, boolean join) {
        return use(() -> {
            if (!six) throw new Refused(NetErrors.code(10049, 92, 22));
            InetAddress all = NetAddress.ip(group);
            return group(all, !all.isMulticastAddress() ? null : from == 0 ? route(all) : NetworkInterface.getByIndex(from), join);
        });
    }

    private Tuple0 group(InetAddress group, NetworkInterface by, boolean join) throws IOException {
        if (by == null) throw new Refused(NetErrors.code(10049, group.isMulticastAddress() ? 19 : 22, group.isMulticastAddress() ? 49 : 22));
        Object key = new AbstractMap.SimpleEntry<>(group, by.getIndex());
        synchronized (groups) {
            if (groups.containsKey(key) == join) throw new Refused(join ? NetErrors.code(10022, 98, 48) : NetErrors.NOT_AVAILABLE);
            if (join) groups.put(key, ((DatagramChannel) channel).join(group, by));
            else groups.remove(key).drop();
        }
        return Tuple0.UNIT;
    }

    /** The interface that the system would send to the group by. */
    private NetworkInterface route(InetAddress group) throws IOException {
        try (DatagramChannel asks = channel(DatagramChannel.class, six, DatagramChannel::open)) {
            asks.connect(new InetSocketAddress(group, 9));
            return NetworkInterface.getByInetAddress(((InetSocketAddress) asks.getLocalAddress()).getAddress());
        }
    }

    // ---- addresses and options ------------------------------------------------------------------------------

    /** {@code local_addr}. */
    public Result<SocketAddr, IoError> local() {
        return use(() -> NetAddress.rust(((NetworkChannel) channel).getLocalAddress(), six));
    }

    /** {@code peer_addr}. */
    public Result<SocketAddr, IoError> peer() {
        return use(() -> {
            SocketAddress peer = channel instanceof SocketChannel ? ((SocketChannel) channel).getRemoteAddress() : ((DatagramChannel) channel).getRemoteAddress();
            if (peer == null) throw new Refused(NetErrors.NOT_CONNECTED);
            return NetAddress.rust(peer, six);
        });
    }

    /** {@code set_nonblocking}. A thread that waits already goes on waiting, as in Rust. */
    public Result<Tuple0, IoError> nonblocking(boolean nonblocking) {
        return use(() -> {
            blocking = !nonblocking;
            return Tuple0.UNIT;
        });
    }

    /** {@code set_read_timeout} and {@code set_write_timeout}, rounded as the system does. */
    public Result<Tuple0, IoError> timeout(boolean read, Option<Duration> time) {
        return use(() -> {
            Duration rounded = null;
            if (time.isSome()) {
                Duration given = time.unwrap();
                if (given.isZero()) throw new Refused(ErrorKind.InvalidInput, "cannot set a 0 duration timeout");
                if (NetErrors.WINDOWS) {
                    long secs = given.asSecs(), millis = secs < 0 || secs > 4_294_967 ? 0xFFFF_FFFFL : Math.min(secs * 1000 + (given.subsecNanos() + 999_999) / 1_000_000, 0xFFFF_FFFFL);
                    rounded = new Duration(millis / 1000, (int) (millis % 1000) * 1_000_000);
                } else if (NetErrors.LINUX) {
                    // Linux counts in ticks and rounds up; a tick is taken as 1 ms, as it is in newer distributions. More than it can count is none.
                    long secs = given.asSecs(), millis = Math.max(1, (given.subsecNanos() / 1000 + 999) / 1000);
                    if (secs > 0 && given.subsecNanos() < 1000) millis = 0;
                    if (secs >= 0 && secs < Long.MAX_VALUE / 1000 - 1) rounded = new Duration(secs + millis / 1000, (int) (millis % 1000) * 1_000_000);
                } else {
                    int micros = given.subsecNanos() / 1000;
                    rounded = new Duration(given.asSecs(), (given.asSecs() == 0 && micros == 0 ? 1 : micros) * 1000);
                }
            }
            if (read) readTimeout = rounded;
            else writeTimeout = rounded;
            return Tuple0.UNIT;
        });
    }

    public Result<Option<Duration>, IoError> timeout(boolean read) {
        return use(() -> {
            Duration time = read ? readTimeout : writeTimeout;
            return time == null ? Option.none() : Option.some(time);
        });
    }

    /** An option that Java knows. */
    public <T> Result<Tuple0, IoError> set(SocketOption<T> option, T value) {
        return use(() -> {
            try {
                ((NetworkChannel) channel).setOption(option, value);
            } catch (IllegalArgumentException refused) {
                throw new Refused(NetErrors.INVALID);
            }
            return Tuple0.UNIT;
        });
    }

    public <T> Result<T, IoError> get(SocketOption<T> option) {
        return use(() -> ((NetworkChannel) channel).getOption(option));
    }

    /** An option of multicast, which is one of sockets of one version alone; Windows reads it for both. */
    public <T> Result<Tuple0, IoError> set(boolean ofSix, SocketOption<T> option, T value) {
        return ofSix == six || NetErrors.WINDOWS && ofSix ? set(option, value) : Result.err(IoError.fromRawOsError(NetErrors.WINDOWS ? NetErrors.INVALID : NetErrors.WRONG_OPTION));
    }

    public <T> Result<T, IoError> get(boolean ofSix, SocketOption<T> option) {
        return ofSix == six || NetErrors.WINDOWS ? get(option) : Result.err(IoError.fromRawOsError(NetErrors.LINUX && ofSix ? 95 : NetErrors.WRONG_OPTION));
    }

    /** IP_TTL, which Java's sockets do not have. */
    public static <T> Result<T, IoError> noTtl() {
        return Result.err(IoError.simple(ErrorKind.Unsupported, "Java's sockets have no option for the time to live; native code has"));
    }
}
