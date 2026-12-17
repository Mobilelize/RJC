package dev.rjc.runtime.support.net;

import dev.rjc.rust.core.net.IpAddr;
import dev.rjc.rust.core.net.Ipv4Addr;
import dev.rjc.rust.core.net.Ipv6Addr;
import dev.rjc.rust.core.net.SocketAddr;
import dev.rjc.rust.core.net.SocketAddrV4;
import dev.rjc.rust.core.net.SocketAddrV6;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.U16;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;
import java.io.IOException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** The addresses of Rust and of Java, and the names of hosts. Not a Rust item. */
public final class NetAddress {
    private NetAddress() {}

    static InetSocketAddress java(SocketAddr address) throws IOException {
        if (address.isIpv4()) return new InetSocketAddress(ip(address.asV4().unwrap().ip()), address.port());
        SocketAddrV6 six = address.asV6().unwrap();
        return new InetSocketAddress(Inet6Address.getByAddress(null, six.ip().octets(), six.scopeId() == 0 ? -1 : six.scopeId()), address.port());
    }

    static InetAddress ip(Ipv4Addr address) throws IOException {
        return InetAddress.getByAddress(address.octets());
    }

    static InetAddress ip(Ipv6Addr address) throws IOException {
        return Inet6Address.getByAddress(null, address.octets(), -1);
    }

    /** Rust's address for one of Java, as a socket of version 6 or of version 4 shows it. */
    static SocketAddr rust(SocketAddress from, boolean six) {
        InetSocketAddress address = (InetSocketAddress) from;
        InetAddress ip = address.getAddress();
        char port = (char) address.getPort();
        byte[] octets = ip.getAddress();
        if (!six) return SocketAddr.v4(new SocketAddrV4(octets.length == 4 ? Ipv4Addr.fromOctets(octets) : Ipv4Addr.UNSPECIFIED, port));
        if (octets.length == 4) {
            if (ip.isAnyLocalAddress()) return SocketAddr.v6(new SocketAddrV6(Ipv6Addr.UNSPECIFIED, port, 0, 0));
            byte[] mapped = new byte[16];
            mapped[10] = mapped[11] = -1;
            System.arraycopy(octets, 0, mapped, 12, 4);
            octets = mapped;
        }
        return SocketAddr.v6(new SocketAddrV6(Ipv6Addr.fromOctets(octets), port, 0, ip instanceof Inet6Address ? ((Inet6Address) ip).getScopeId() : 0));
    }

    /** {@code str::to_socket_addrs}: an address, or a name and a port. */
    public static Result<List<SocketAddr>, IoError> resolve(String address) {
        var parsed = SocketAddr.fromStr(address);
        if (parsed.isOk()) return Result.ok(one(parsed.unwrap()));
        int at = address.lastIndexOf(':');
        if (at < 0) return Result.err(IoError.simple(ErrorKind.InvalidInput, "invalid socket address"));
        var port = U16.fromStr(address.substring(at + 1));
        if (port.isErr()) return Result.err(IoError.simple(ErrorKind.InvalidInput, "invalid port value"));
        return lookup(address.substring(0, at), port.unwrap());
    }

    /** {@code (&str, u16)::to_socket_addrs}. */
    public static Result<List<SocketAddr>, IoError> resolve(String host, char port) {
        var parsed = IpAddr.fromStr(host);
        return parsed.isOk() ? Result.ok(one(SocketAddr.of(parsed.unwrap(), port))) : lookup(host, port);
    }

    public static List<SocketAddr> one(SocketAddr address) {
        var one = new ArrayList<SocketAddr>();
        one.add(address);
        return one;
    }

    private static Result<List<SocketAddr>, IoError> lookup(String host, char port) {
        if (host.indexOf(0) >= 0) return Result.err(IoError.simple(ErrorKind.InvalidInput, "file name contained an unexpected NUL byte"));
        try {
            // Java takes brackets around an address, the system does not. No name at all is this computer, on Windows alone.
            if (host.startsWith("[") || host.isEmpty() && !NetErrors.WINDOWS) throw new UnknownHostException(host);
            var found = new ArrayList<SocketAddr>();
            for (InetAddress ip : InetAddress.getAllByName(host.isEmpty() ? InetAddress.getLocalHost().getHostName() : host)) {
                found.add(rust(new InetSocketAddress(ip, port), ip instanceof Inet6Address));
            }
            return Result.ok(found);
        } catch (IOException thrown) {
            return Result.err(NetErrors.of(thrown));
        }
    }

    /** Rust's {@code each_addr}: the first address that works, or the error of the last. */
    public static <T> Result<T, IoError> each(Result<List<SocketAddr>, IoError> addresses, Function<SocketAddr, Result<T, IoError>> use) {
        if (addresses.isErr()) return Result.err(addresses.unwrapErr());
        Result<T, IoError> last = Result.err(IoError.simple(ErrorKind.InvalidInput, "could not resolve to any addresses"));
        for (SocketAddr address : addresses.unwrap()) {
            last = use.apply(address);
            if (last.isOk()) return last;
        }
        return last;
    }
}
