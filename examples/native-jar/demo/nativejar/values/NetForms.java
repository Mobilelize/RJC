package demo.nativejar.values;

import dev.rjc.runtime.Place;
import dev.rjc.rust.core.net.AddrParseError;
import dev.rjc.rust.core.net.IpAddr;
import dev.rjc.rust.core.net.Ipv4Addr;
import dev.rjc.rust.core.net.Ipv6Addr;
import dev.rjc.rust.core.net.SocketAddr;
import dev.rjc.rust.core.net.SocketAddrV4;
import dev.rjc.rust.core.net.SocketAddrV6;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.primitive.U128;

/** Native methods that read, compare and change internet addresses with the types of Rust's core::net. */
public final class NetForms {
    private NetForms() {}

    /** Which kinds of address an IPv4 address is, as bits, and its number. */
    public static long kinds(int bits) {
        Ipv4Addr ip = Ipv4Addr.fromBits(bits);
        int kinds = 0;
        if (ip.isUnspecified()) kinds |= 1;
        if (ip.isLoopback()) kinds |= 2;
        if (ip.isPrivate()) kinds |= 4;
        if (ip.isLinkLocal()) kinds |= 8;
        if (ip.isMulticast()) kinds |= 16;
        if (ip.isBroadcast()) kinds |= 32;
        if (ip.isDocumentation()) kinds |= 64;
        byte[] octets = ip.octets();
        Ipv4Addr turned = Ipv4Addr.new_(octets[3], octets[2], octets[1], octets[0]);
        if (!Ipv4Addr.fromOctets(octets).eq(ip)) return -1;
        return (long) kinds << 32 | turned.toBits() & 0xffffffffL;
    }

    /** Whether an address is in the network of a prefix length. */
    public static boolean inNetwork(String address, String network, int prefix) {
        Ipv4Addr mask = Ipv4Addr.fromU32(prefix == 0 ? 0 : -1 << Ipv4Addr.BITS - prefix);
        Ipv4Addr base = Ipv4Addr.fromStr(network).unwrap();
        Option<Ipv4Addr> ip = Ipv4Addr.fromStr(address).ok();
        return ip.isSome() && ip.unwrap().bitand(mask).eq(base.bitand(mask)) && !ip.unwrap().eq(base.bitor(mask.not()));
    }

    public static long version6(String text) {
        Result<Ipv6Addr, AddrParseError> read = Ipv6Addr.fromStr(text);
        if (read.isErr()) return -1;
        Ipv6Addr ip = read.unwrap();
        long sum = 0;
        char[] segments = ip.segments();
        for (int index = 0; index < segments.length; index++) sum = sum * 31 + segments[index];
        if (ip.isMulticast()) sum += 1;
        if (ip.isUniqueLocal()) sum += 2;
        if (ip.isUnicastLinkLocal()) sum += 4;
        if (ip.isLoopback() || ip.eq(Ipv6Addr.UNSPECIFIED)) sum += 8;
        Ipv6Addr next = Ipv6Addr.fromBits(U128.wrappingAdd(ip.toBits(), U128.ofParts(0, 1)));
        sum = sum * 31 + (next.cmp(ip).isGt() ? 1 : 0);
        return sum * 31 + ip.toIpv4().map(held -> held.toBits()).unwrapOr(7) + (Ipv6Addr.fromSegments(segments).eq(ip) ? 1 : 0);
    }

    /** Reads an address with a port, changes its parts, and prints it. */
    public static String moved(String text, String to, char port) {
        Result<SocketAddr, AddrParseError> read = SocketAddr.fromStr(text);
        if (read.isErr()) return Str.toUppercase("unread").asStr();
        SocketAddr before = read.unwrap();
        Place<SocketAddr> address = Place.holding(before);
        Option<IpAddr> ip = IpAddr.fromStr(to).ok();
        if (ip.isSome()) SocketAddr.setIp(address, ip.unwrap().toCanonical());
        SocketAddr.setPort(address, port);
        SocketAddr after = address.get();
        if (after.cmp(before).isLt()) return before.toRustString().asStr();
        return after.toRustString().asStr();
    }

    public static long parts(int bits, char port, int flow) {
        Place<SocketAddrV4> first = Place.holding(SocketAddrV4.new_(Ipv4Addr.LOCALHOST, port));
        SocketAddrV4.setIp(first, Ipv4Addr.fromBits(bits));
        Place<SocketAddrV6> second = Place.holding(SocketAddrV6.new_(first.get().ip().toIpv6Mapped(), port, flow, 1));
        SocketAddrV6.setPort(second, (char) (second.get().port() + 1));
        SocketAddrV6.setFlowinfo(second, second.get().flowinfo() * 3);
        SocketAddrV6.setScopeId(second, flow);
        SocketAddr either = flow > 0 ? SocketAddr.v4(first.get()) : SocketAddr.v6(second.get());
        long sum = either.port() * 31L + (either.isIpv6() ? 5 : 0) + (either.ip().isLoopback() ? 11 : 0);
        Option<SocketAddrV6> held = either.asV6();
        if (held.isSome()) sum = sum * 31 + held.unwrap().flowinfo() * 7L + held.unwrap().scopeId();
        return sum * 31 + (either.ip().toCanonical().eq(IpAddr.v4(first.get().ip())) ? 1 : 0);
    }
}
