"""Generate the addresses of core::net: Ipv4Addr, Ipv6Addr, IpAddr, SocketAddrV4, SocketAddrV6, SocketAddr
and AddrParseError.

Source, rust-src 1.94.1: core/src/net/ip_addr.rs, core/src/net/socket_addr.rs and core/src/net/parser.rs.

All are Copy types in Rust. A Java value of them does not change, so that a second variable is a copy
as in Rust; a function with `&mut self` takes the Place that holds the value. IpAddr and SocketAddr are
sealed interfaces with a record per variant, as Option is. The parser is the package-private class
AddrParser: Rust's accepts other texts than java.net's (no leading zeros, no names).

The test cases are a table (tools/generators/generate_cases.py). Called by tools/generate_families.py; it has
no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustNetTest.java")
VECTORS = families.VECTORS.with_name("rust-net.tsv")
NET = "core::net::"
TYPES = ("Ipv4Addr", "Ipv6Addr", "IpAddr", "SocketAddrV4", "SocketAddrV6", "SocketAddr")
PLACED = "the &mut self is the Place that holds the value"
NAMED = "Java cannot overload on u32 and i32, which are both an int: the source type is in the name"
OWNED = "an owned Rust String is a RustString; Java's toString returns a java.lang.String"
REFERENCE = "a reference to a Java value is the value"


def fixed(count):
    return f"if (octets.length != {count}) throw new Panic(\"the array does not have {count} elements\");\n        "


# Per Java class: (Rust name without the type, adapted, Java declaration, body).
_MEMBERS = {
    "Ipv4Addr": [
        ("new", "", "Ipv4Addr(byte a, byte b, byte c, byte d)", "this(a << 24 | (b & 0xff) << 16 | (c & 0xff) << 8 | d & 0xff);"),
        ("from_bits", "", "static Ipv4Addr fromBits(int bits)", "return new Ipv4Addr(bits);"),
        ("from_octets", "", "static Ipv4Addr fromOctets(byte[] octets)", fixed(4) + "return new Ipv4Addr(octets[0], octets[1], octets[2], octets[3]);"),
        ("to_bits", "", "int toBits()", "return bits;"),
        ("octets", "", "byte[] octets()", "return new byte[] {(byte) (bits >> 24), (byte) (bits >> 16), (byte) (bits >> 8), (byte) bits};"),
        ("is_unspecified", "", "boolean isUnspecified()", "return bits == 0;"),
        ("is_loopback", "", "boolean isLoopback()", "return bits >>> 24 == 127;"),
        ("is_private", "", "boolean isPrivate()", "return bits >>> 24 == 10 || bits >>> 20 == 0xac1 || bits >>> 16 == 0xc0a8;"),
        ("is_link_local", "", "boolean isLinkLocal()", "return bits >>> 16 == 0xa9fe;"),
        ("is_multicast", "", "boolean isMulticast()", "return bits >>> 28 == 0xe;"),
        ("is_broadcast", "", "boolean isBroadcast()", "return bits == -1;"),
        ("is_documentation", "", "boolean isDocumentation()", "return bits >>> 8 == 0xc00002 || bits >>> 8 == 0xc63364 || bits >>> 8 == 0xcb0071;"),
        ("to_ipv6_compatible", "", "Ipv6Addr toIpv6Compatible()", "return Ipv6Addr.fromBits(U128.ofParts(0, bits & 0xffffffffL));"),
        ("to_ipv6_mapped", "", "Ipv6Addr toIpv6Mapped()", "return Ipv6Addr.fromBits(U128.ofParts(0, 0xffff00000000L | bits & 0xffffffffL));"),
    ],
    "Ipv6Addr": [
        ("new", "", "Ipv6Addr(char a, char b, char c, char d, char e, char f, char g, char h)",
         "this((long) a << 48 | (long) b << 32 | (long) c << 16 | d, (long) e << 48 | (long) f << 32 | (long) g << 16 | h);"),
        ("from_bits", "", "static Ipv6Addr fromBits(U128 bits)", "return new Ipv6Addr(bits.high(), bits.low());"),
        ("from_octets", "", "static Ipv6Addr fromOctets(byte[] octets)", fixed(16) + "return fromBits(U128.fromBeBytes(octets));"),
        ("from_segments", "", "static Ipv6Addr fromSegments(char[] segments)",
         "if (segments.length != 8) throw new Panic(\"the array does not have 8 elements\");\n"
         "        return new Ipv6Addr(segments[0], segments[1], segments[2], segments[3], segments[4], segments[5], segments[6], segments[7]);"),
        ("to_bits", "", "U128 toBits()", "return U128.ofParts(high, low);"),
        ("octets", "", "byte[] octets()", "return U128.toBeBytes(toBits());"),
        ("segments", "", "char[] segments()",
         "char[] segments = new char[8];\n        for (int index = 0; index < 8; index++) segments[index] = (char) ((index < 4 ? high : low) >>> 48 - 16 * (index & 3));\n        return segments;"),
        ("is_unspecified", "", "boolean isUnspecified()", "return high == 0 && low == 0;"),
        ("is_loopback", "", "boolean isLoopback()", "return high == 0 && low == 1;"),
        ("is_unique_local", "", "boolean isUniqueLocal()", "return high >>> 57 == 0x7e;"),
        ("is_unicast_link_local", "", "boolean isUnicastLinkLocal()", "return high >>> 54 == 0x3fa;"),
        ("is_multicast", "", "boolean isMulticast()", "return high >>> 56 == 0xff;"),
        ("to_ipv4_mapped", "", "Option<Ipv4Addr> toIpv4Mapped()", "return high == 0 && low >>> 32 == 0xffff ? Option.some(Ipv4Addr.fromBits((int) low)) : Option.none();"),
        ("to_ipv4", "", "Option<Ipv4Addr> toIpv4()",
         "return high == 0 && (low >>> 32 == 0 || low >>> 32 == 0xffff) ? Option.some(Ipv4Addr.fromBits((int) low)) : Option.none();"),
        ("to_canonical", "", "IpAddr toCanonical()", "Option<Ipv4Addr> mapped = toIpv4Mapped();\n        return mapped.isSome() ? IpAddr.v4(mapped.unwrap()) : IpAddr.v6(this);"),
    ],
    "IpAddr": [
        ("is_ipv4", "", "boolean isIpv4()", "return this instanceof V4;"),
        ("is_ipv6", "", "boolean isIpv6()", "return this instanceof V6;"),
        *((name, "", f"boolean {java}()", f"return this instanceof V4 held ? held.value().{java}() : ((V6) this).value().{java}();")
          for name, java in (("is_unspecified", "isUnspecified"), ("is_loopback", "isLoopback"), ("is_multicast", "isMulticast"))),
        ("to_canonical", "", "IpAddr toCanonical()", "return this instanceof V6 held ? held.value().toCanonical() : this;"),
    ],
    "SocketAddrV4": [
        ("new", "", "SocketAddrV4(Ipv4Addr ip, char port)", "this.ip = java.util.Objects.requireNonNull(ip);\n        this.port = port;"),
        ("ip", REFERENCE, "Ipv4Addr ip()", "return ip;"),
        ("port", "", "char port()", "return port;"),
        ("set_ip", PLACED, "static void setIp(Place<SocketAddrV4> self, Ipv4Addr newIp)", "self.set(new SocketAddrV4(newIp, self.get().port));"),
        ("set_port", PLACED, "static void setPort(Place<SocketAddrV4> self, char newPort)", "self.set(new SocketAddrV4(self.get().ip, newPort));"),
    ],
    "SocketAddrV6": [
        ("new", "", "SocketAddrV6(Ipv6Addr ip, char port, int flowinfo, int scopeId)",
         "this.ip = java.util.Objects.requireNonNull(ip);\n        this.port = port;\n        this.flowinfo = flowinfo;\n        this.scopeId = scopeId;"),
        ("ip", REFERENCE, "Ipv6Addr ip()", "return ip;"),
        ("port", "", "char port()", "return port;"),
        ("flowinfo", "", "int flowinfo()", "return flowinfo;"),
        ("scope_id", "", "int scopeId()", "return scopeId;"),
        ("set_ip", PLACED, "static void setIp(Place<SocketAddrV6> self, Ipv6Addr newIp)",
         "SocketAddrV6 held = self.get();\n        self.set(new SocketAddrV6(newIp, held.port, held.flowinfo, held.scopeId));"),
        ("set_port", PLACED, "static void setPort(Place<SocketAddrV6> self, char newPort)",
         "SocketAddrV6 held = self.get();\n        self.set(new SocketAddrV6(held.ip, newPort, held.flowinfo, held.scopeId));"),
        ("set_flowinfo", PLACED, "static void setFlowinfo(Place<SocketAddrV6> self, int newFlowinfo)",
         "SocketAddrV6 held = self.get();\n        self.set(new SocketAddrV6(held.ip, held.port, newFlowinfo, held.scopeId));"),
        ("set_scope_id", PLACED, "static void setScopeId(Place<SocketAddrV6> self, int newScopeId)",
         "SocketAddrV6 held = self.get();\n        self.set(new SocketAddrV6(held.ip, held.port, held.flowinfo, newScopeId));"),
    ],
    "SocketAddr": [
        ("new", "", "static SocketAddr new_(IpAddr ip, char port)",
         "return ip instanceof IpAddr.V4 held ? v4(new SocketAddrV4(held.value(), port)) : v6(new SocketAddrV6(((IpAddr.V6) ip).value(), port, 0, 0));"),
        ("ip", "", "IpAddr ip()", "return this instanceof V4 held ? IpAddr.v4(held.value().ip()) : IpAddr.v6(((V6) this).value().ip());"),
        ("port", "", "char port()", "return this instanceof V4 held ? held.value().port() : ((V6) this).value().port();"),
        ("is_ipv4", "", "boolean isIpv4()", "return this instanceof V4;"),
        ("is_ipv6", "", "boolean isIpv6()", "return this instanceof V6;"),
        # A new address of the same kind keeps the flow and the scope; one of the other kind does not.
        ("set_ip", PLACED, "static void setIp(Place<SocketAddr> self, IpAddr newIp)",
         """if (self.get() instanceof V6 held && newIp instanceof IpAddr.V6 next) {
            self.set(v6(new SocketAddrV6(next.value(), held.value().port(), held.value().flowinfo(), held.value().scopeId())));
        } else {
            self.set(new_(newIp, self.get().port()));
        }"""),
        ("set_port", PLACED, "static void setPort(Place<SocketAddr> self, char newPort)",
         """if (self.get() instanceof V6 held) {
            self.set(v6(new SocketAddrV6(held.value().ip(), newPort, held.value().flowinfo(), held.value().scopeId())));
        } else {
            self.set(new_(self.get().ip(), newPort));
        }"""),
    ],
}
# The implementations of From: (the source type, as Rust writes it and as Java does, the body).
_FROM = {
    "Ipv4Addr": [("u32", "int", "U32", "return fromBits(value);")],
    "Ipv6Addr": [("u128", "U128", "U128", "return fromBits(value);")],
    "IpAddr": [("Ipv4Addr", "Ipv4Addr", "Ipv4Addr", "return v4(value);"), ("Ipv6Addr", "Ipv6Addr", "Ipv6Addr", "return v6(value);")],
    "SocketAddr": [("SocketAddrV4", "SocketAddrV4", "SocketAddrV4", "return v4(value);"), ("SocketAddrV6", "SocketAddrV6", "SocketAddrV6", "return v6(value);")],
}
PARSERS = {"Ipv4Addr": "ipv4", "Ipv6Addr": "ipv6", "IpAddr": "ip", "SocketAddrV4": "socketV4", "SocketAddrV6": "socketV6", "SocketAddr": "socket"}
KINDS = {"IpAddr": ("Ip", "IP address"), "Ipv4Addr": ("Ipv4", "IPv4 address"), "Ipv6Addr": ("Ipv6", "IPv6 address"),
         "SocketAddr": ("Socket", "socket address"), "SocketAddrV4": ("SocketV4", "IPv4 socket address"), "SocketAddrV6": ("SocketV6", "IPv6 socket address")}
BITS = {"bitand": ("BitAnd", "&"), "bitor": ("BitOr", "|")}


def members(java):
    """The members of one address class."""
    path = NET + java
    found = [Member((f"{path}::{name}",), f"public {declaration}", body, adapted) for name, adapted, declaration, body in _MEMBERS[java]]

    def trait(identifier, declaration, body, adapted="", instance=""):
        found.append(Member((identifier,), f"public {declaration}", body, adapted, path, instance))

    trait("core::str::FromStr::from_str", f"static Result<{java}, AddrParseError> fromStr(String s)",
          f"return AddrParser.parse(s, AddrParser::{PARSERS[java]}, \"{KINDS[java][0]}\");")
    for rust, parameter, suffix, body in _FROM.get(java, ()):
        trait("core::convert::From::from", f"static {java} from{suffix}({parameter} value)", body, NAMED, f"From<{rust}>")
    trait("core::cmp::PartialEq::eq", f"boolean eq({java} other)", "return equals(other);")
    trait("core::cmp::Ord::cmp", f"Ordering cmp({java} other)",
          "int order = compareTo(other);\n        return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;")
    trait("alloc::string::ToString::to_string", "RustString toRustString()", "return Str.toOwned(toString());", OWNED)
    if java in ("Ipv4Addr", "Ipv6Addr"):
        made = (lambda symbol: f"new Ipv4Addr(bits {symbol} rhs.bits)") if java == "Ipv4Addr" \
            else (lambda symbol: f"new Ipv6Addr(high {symbol} rhs.high, low {symbol} rhs.low)")
        for name, (owner, symbol) in BITS.items():
            trait(f"core::ops::{owner}::{name}", f"{java} {name}({java} rhs)", f"return {made(symbol)};")
        trait("core::ops::Not::not", f"{java} not()", "return new Ipv4Addr(~bits);" if java == "Ipv4Addr" else "return new Ipv6Addr(~high, ~low);")
    return found


# Per class: (about, fields and the private constructor, compareTo, equals, hashCode, toString).
VALUES = {
    "Ipv4Addr": ("an IPv4 address", ["int bits"], "Integer.compareUnsigned(bits, other.bits)",
                 'return (bits >>> 24) + "." + (bits >>> 16 & 0xff) + "." + (bits >>> 8 & 0xff) + "." + (bits & 0xff);'),
    "Ipv6Addr": ("an IPv6 address", ["long high", "long low"], "high == other.high ? Long.compareUnsigned(low, other.low) : Long.compareUnsigned(high, other.high)",
                 """Option<Ipv4Addr> mapped = toIpv4Mapped();
        if (mapped.isSome()) return "::ffff:" + mapped.unwrap();
        char[] segments = segments();
        // The first longest run of two or more zero segments is written "::".
        int start = 0, length = 1;
        for (int from = 0; from < 8; from++) {
            int to = from;
            while (to < 8 && segments[to] == 0) to++;
            if (to - from > length) {
                start = from;
                length = to - from;
            }
            if (to > from) from = to;
        }
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < 8; index++) {
            if (length > 1 && index == start) {
                text.append("::");
                index += length - 1;
                continue;
            }
            if (index > 0 && text.charAt(text.length() - 1) != ':') text.append(':');
            text.append(Integer.toHexString(segments[index]));
        }
        return text.toString();"""),
    "SocketAddrV4": ("an IPv4 address with a port", ["Ipv4Addr ip", "char port"], "ip.equals(other.ip) ? port - other.port : ip.compareTo(other.ip)",
                     'return ip + ":" + (int) port;'),
    "SocketAddrV6": ("an IPv6 address with a port, the flow information and the scope identifier of RFC 2553",
                     ["Ipv6Addr ip", "char port", "int flowinfo", "int scopeId"],
                     """!ip.equals(other.ip) ? ip.compareTo(other.ip) : port != other.port ? port - other.port
                : flowinfo != other.flowinfo ? Integer.compareUnsigned(flowinfo, other.flowinfo) : Integer.compareUnsigned(scopeId, other.scopeId)""",
                     'return "[" + ip + (scopeId == 0 ? "" : "%" + Integer.toUnsignedString(scopeId)) + "]:" + (int) port;'),
}
CONSTANTS = {
    "Ipv4Addr": {"BITS": ("int", "32", "the size of an address in bits"), "LOCALHOST": ("Ipv4Addr", "new Ipv4Addr(0x7f000001)", "127.0.0.1"),
                 "UNSPECIFIED": ("Ipv4Addr", "new Ipv4Addr(0)", "0.0.0.0"), "BROADCAST": ("Ipv4Addr", "new Ipv4Addr(-1)", "255.255.255.255")},
    "Ipv6Addr": {"BITS": ("int", "128", "the size of an address in bits"), "LOCALHOST": ("Ipv6Addr", "new Ipv6Addr(0, 1)", "::1"),
                 "UNSPECIFIED": ("Ipv6Addr", "new Ipv6Addr(0, 0)", "::")},
}
VARIANTS = {"IpAddr": ("an IP address, of either version", "Ipv4Addr", "Ipv6Addr"),
            "SocketAddr": ("an internet socket address: an IP address with a port", "SocketAddrV4", "SocketAddrV6")}
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"


def imports(text, names=("Option", "Place", "Result")):
    return "".join(f"import dev.rjc.runtime.{name};\n" for name in names if f"{name}<" in text or f"{name}." in text) + "import dev.rjc.upstream.Rust;\n"


def implementations(items, java):
    """The trait implementations the class shows; each must be in the snapshot."""
    traits = ["core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord", "core::fmt::Display", "core::str::FromStr"]
    if java in ("Ipv4Addr", "Ipv6Addr"):
        traits += ["core::ops::BitAnd", "core::ops::BitOr", "core::ops::Not"]
    found = [f"impl {trait} for {NET}{java}" for trait in traits] \
        + [f"impl core::convert::From<{rust}> for {NET}{java}" for rust, *_ in _FROM.get(java, ())]
    for identifier in found:
        if identifier not in items:
            raise ValueError(f"the Java class provides {identifier}, which is not in the snapshot")
    return found


def value_class(items, java):
    about, fields, order, shown = VALUES[java]
    names = [field.split()[-1] for field in fields]
    primitive = [field.split()[0] in ("int", "long", "char") for field in fields]
    constants = "".join(f"    /** {{@code {NET}{java}::{name}}}: {text}. */\n    @Rust(\"#{name}\")\n    public static final {kind} {name} = {value};\n\n"
                        for name, (kind, value, text) in CONSTANTS.get(java, {}).items())
    same = " && ".join(f"(({java}) other).{name} == {name}" if plain else f"(({java}) other).{name}.equals({name})" for name, plain in zip(names, primitive))
    hashed = {"Ipv4Addr": "bits", "Ipv6Addr": "Long.hashCode(high * 31 + low)", "SocketAddrV4": "ip.hashCode() * 31 + port",
              "SocketAddrV6": "((ip.hashCode() * 31 + port) * 31 + flowinfo) * 31 + scopeId"}[java]
    assigned = "".join(f"        this.{name} = {name if plain else f'java.util.Objects.requireNonNull({name})'};\n" for name, plain in zip(names, primitive))
    body = "".join(member.java() for member in members(java))
    private = "".join(f"    private final {field};\n" for field in fields)
    constructor = "" if java.startswith("Socket") else f"    private {java}({', '.join(fields)}) {{\n{assigned}    }}\n\n"
    unsigned = {"Ipv4Addr": "its octets are the bytes of an {@code int}", "Ipv6Addr": "its bits are a {@link U128}",
                "SocketAddrV4": "the port, a u16, is a {@code char}", "SocketAddrV6": "the port, a u16, is a {@code char}; the two u32 are {@code int}"}[java]
    return HEAD + imports(body) + f"""
/**
 * Rust's {{@code {NET}{java}}}: {about}. A value does not change, as Rust copies it; {unsigned}.
 */
{families.rust_tag([NET + java] + implementations(items, java))}
public final class {java} implements Comparable<{java}> {{
{constants}{private}
{constructor}{body}    /** Rust's order, as {{@link #cmp}}. */
    @Override public int compareTo({java} other) {{
        return {order};
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof {java} && {same};
    }}

    @Override public int hashCode() {{
        return {hashed};
    }}

    /** The text, as Rust's {{@code Display}} and {{@code Debug}} print it. */
    @Override public String toString() {{
        {shown}
    }}
}}
"""


def variant_class(items, java):
    about, first, second = VARIANTS[java]
    body = "".join(member.java().replace("    public static", "    static").replace("    public ", "    default ") for member in members(java))
    records = "".join(f"""    /** {{@code {NET}{java}::{name}}}. */
    @Rust("#{name}")
    record {name}({held} value) implements {java} {{
        public {name} {{
            java.util.Objects.requireNonNull(value, "value");
        }}

        /** The text, as Rust's {{@code Display}} and {{@code Debug}} print it. */
        @Override public String toString() {{
            return value.toString();
        }}
    }}

    /** The variant {name}. */
    static {java} {name.lower()}({held} value) {{
        return new {name}(value);
    }}

    /** The address, if it is one of version {name[1]}. Not a Rust function: Rust matches on the variant. */
    default Option<{held}> as{name}() {{
        return this instanceof {name} held ? Option.some(held.value()) : Option.none();
    }}

""" for name, held in (("V4", first), ("V6", second)))
    return HEAD + imports(records + body) + f"""
/**
 * Rust's {{@code {NET}{java}}}: {about}. A value does not change, as Rust copies it.
 */
{families.rust_tag([NET + java] + implementations(items, java))}
public sealed interface {java} extends Comparable<{java}> permits {java}.V4, {java}.V6 {{
{records}{body}    /** Rust's order, as {{@link #cmp}}: an address of version 4 comes before one of version 6. */
    @Override default int compareTo({java} other) {{
        if (this instanceof V4 held) return other instanceof V4 next ? held.value().compareTo(next.value()) : -1;
        return other instanceof V6 next ? ((V6) this).value().compareTo(next.value()) : 1;
    }}
}}
"""


ERROR = HEAD + f"""import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {NET}AddrParseError}}: a text is not an address of the type that was asked for.
 */
@Rust({{"{NET}AddrParseError", "impl core::cmp::PartialEq for {NET}AddrParseError", "impl core::cmp::Eq for {NET}AddrParseError", "impl core::fmt::Display for {NET}AddrParseError"}})
public final class AddrParseError {{
    private final String kind;

    /** The error of Rust's private AddrKind. Not a Rust function. */
    AddrParseError(String kind) {{
        this.kind = kind;
    }}

    /**
     * {{@code core::cmp::PartialEq::eq}} for {{@code {NET}AddrParseError}}.
     */
    @Rust(value = "core::cmp::PartialEq::eq", part = "{NET}AddrParseError")
    public boolean eq(AddrParseError other) {{
        return equals(other);
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof AddrParseError && ((AddrParseError) other).kind.equals(kind);
    }}

    @Override public int hashCode() {{
        return kind.hashCode();
    }}

    /** The message, as Rust's {{@code Display}} prints it. */
    @Override public String toString() {{
        switch (kind) {{
{"".join(f'            case "{kind}": return "invalid {text} syntax";{chr(10)}' for kind, text in KINDS.values() if kind != "SocketV6")}            default: return "invalid IPv6 socket address syntax";
        }}
    }}
}}
"""

PARSER = HEAD + """import dev.rjc.runtime.bridge.NativeText;
import dev.rjc.runtime.Result;
import java.util.function.Function;

/**
 * Rust's private parser of addresses (core/src/net/parser.rs). Each function reads from {@code at}; one that
 * finds nothing returns null, or -1, and leaves {@code at} where it was. Not a Rust item.
 */
final class AddrParser {
    private final String text;
    private int at;
    private boolean embedded;      // the last groups() ended in an IPv4 address

    private AddrParser(String text) {
        this.text = text;
    }

    static <T> Result<T, AddrParseError> parse(String text, Function<AddrParser, T> read, String kind) {
        AddrParser parser = new AddrParser(NativeText.scalarValues(text, "s"));
        T value = read.apply(parser);
        return value != null && parser.at == text.length() ? Result.ok(value) : Result.err(new AddrParseError(kind));
    }

    private boolean given(char wanted) {
        if (at == text.length() || text.charAt(at) != wanted) return false;
        at++;
        return true;
    }

    private int digit(int radix) {
        char held = at < text.length() ? text.charAt(at) : ' ';
        return held < 0x80 ? Character.digit(held, radix) : -1;
    }

    /** A number up to {@code highest}, in at most {@code digits} digits; -1 for none. */
    private long number(int radix, int digits, boolean zeroPrefix, long highest) {
        int start = at;
        long value = 0;
        for (int digit = digit(radix); digit >= 0; digit = digit(radix)) {
            value = value * radix + digit;
            at++;
            if (at - start > digits || value > highest) return back(start);
        }
        return at == start || !zeroPrefix && at - start > 1 && text.charAt(start) == '0' ? back(start) : value;
    }

    private long back(int start) {
        at = start;
        return -1;
    }

    Ipv4Addr ipv4() {
        int start = at;
        int bits = 0;
        for (int index = 0; index < 4; index++) {
            long octet = index > 0 && !given('.') ? -1 : number(10, 3, false, 255);
            if (octet < 0) {
                at = start;
                return null;
            }
            bits = bits << 8 | (int) octet;
        }
        return Ipv4Addr.fromBits(bits);
    }

    /** Reads up to {@code limit} groups, the last two of which may be an IPv4 address; returns how many. */
    private int groups(char[] groups, int limit) {
        embedded = false;
        for (int index = 0; index < limit; index++) {
            int start = at;
            if (index > 0 && !given(':')) return index;
            if (index < limit - 1) {
                Ipv4Addr last = ipv4();
                if (last != null) {
                    groups[index] = (char) (last.toBits() >>> 16);
                    groups[index + 1] = (char) last.toBits();
                    embedded = true;
                    return index + 2;
                }
            }
            long group = number(16, 4, true, 0xffff);
            if (group < 0) {
                at = start;
                return index;
            }
            groups[index] = (char) group;
        }
        return limit;
    }

    Ipv6Addr ipv6() {
        int start = at;
        char[] head = new char[8];
        int read = groups(head, 8);
        if (read == 8) return Ipv6Addr.fromSegments(head);
        if (embedded || !given(':') || !given(':')) {
            at = start;
            return null;
        }
        char[] tail = new char[7];
        int more = groups(tail, 7 - read);
        System.arraycopy(tail, 0, head, 8 - more, more);
        return Ipv6Addr.fromSegments(head);
    }

    IpAddr ip() {
        Ipv4Addr first = ipv4();
        if (first != null) return IpAddr.v4(first);
        Ipv6Addr second = ipv6();
        return second == null ? null : IpAddr.v6(second);
    }

    private long port() {
        int start = at;
        long port = given(':') ? number(10, Integer.MAX_VALUE, true, 0xffff) : -1;
        return port < 0 ? back(start) : port;
    }

    SocketAddrV4 socketV4() {
        int start = at;
        Ipv4Addr ip = ipv4();
        long port = ip == null ? -1 : port();
        if (port >= 0) return new SocketAddrV4(ip, (char) port);
        at = start;
        return null;
    }

    SocketAddrV6 socketV6() {
        int start = at;
        Ipv6Addr ip = given('[') ? ipv6() : null;
        if (ip != null) {
            int before = at;
            long scope = given('%') ? number(10, Integer.MAX_VALUE, true, 0xffffffffL) : -1;
            if (scope < 0) at = before;
            long port = given(']') ? port() : -1;
            if (port >= 0) return new SocketAddrV6(ip, (char) port, 0, scope < 0 ? 0 : (int) scope);
        }
        at = start;
        return null;
    }

    SocketAddr socket() {
        SocketAddrV4 first = socketV4();
        if (first != null) return SocketAddr.v4(first);
        SocketAddrV6 second = socketV6();
        return second == null ? null : SocketAddr.v6(second);
    }
}
"""


# ---- native forms ------------------------------------------------------------------------------------------

def octets(name, count, carrier="i8", made=".map(|byte| byte as u8)"):
    return f"<[{carrier}; {count}]>::try_from({name}).ok().expect(\"the array does not have {count} elements\"){made}"


def native_rows():
    rows = []

    def add(java, java_name, inputs, result, body, receiver=True, fallible=False, moves=False):
        name = f"__rjc_{java.lower()}_{java_name.lower().strip('_<>')}"
        rows.append(families.Row(f"dev.rjc.rust.{java}", java_name, len(inputs) - receiver, receiver, fallible, name,
                                 families.wrapper(name, [], inputs, result, body, fallible), moves))

    def constant(java, constant_name, result, value):
        name = f"__rjc_{java.lower()}_const_{constant_name.lower()}"
        rows.append(families.Row(f"dev.rjc.rust.{java}", constant_name, -1, False, False, name, families.wrapper(name, [], [], result, value, False)))

    def path(java):
        return NET + java

    for java, constants in CONSTANTS.items():
        for name, (kind, _, _) in constants.items():
            constant(java, name, "i32" if kind == "int" else path(java), f"{path(java)}::{name}" + (" as i32" if kind == "int" else ""))
    v4, v6 = path("Ipv4Addr"), path("Ipv6Addr")
    add("Ipv4Addr", "<init>", [f"a{index}: i8" for index in range(4)], v4, f"{v4}::new({', '.join(f'a{index} as u8' for index in range(4))})", False)
    add("Ipv4Addr", "fromBits", ["a0: i32"], v4, f"{v4}::from_bits(a0 as u32)", False)
    add("Ipv4Addr", "fromOctets", ["a0: &[i8]"], v4, f"{v4}::from_octets({octets('a0', 4)})", False, True)
    add("Ipv4Addr", "toBits", [f"a0: {v4}"], "i32", "a0.to_bits() as i32")
    add("Ipv4Addr", "octets", [f"a0: {v4}"], "[i8; 4]", "a0.octets().map(|byte| byte as i8)")
    add("Ipv6Addr", "<init>", [f"a{index}: u16" for index in range(8)], v6, f"{v6}::new({', '.join(f'a{index}' for index in range(8))})", False)
    add("Ipv6Addr", "fromBits", ["a0: u128"], v6, f"{v6}::from_bits(a0)", False)
    add("Ipv6Addr", "fromOctets", ["a0: &[i8]"], v6, f"{v6}::from_octets({octets('a0', 16)})", False, True)
    add("Ipv6Addr", "fromSegments", ["a0: &[u16]"], v6, f"{v6}::from_segments({octets('a0', 8, 'u16', '')})", False, True)
    add("Ipv6Addr", "toBits", [f"a0: {v6}"], "u128", "a0.to_bits()")
    add("Ipv6Addr", "octets", [f"a0: {v6}"], "[i8; 16]", "a0.octets().map(|byte| byte as i8)")
    add("Ipv6Addr", "segments", [f"a0: {v6}"], "[u16; 8]", "a0.segments()")
    results = {"boolean": "bool", "Ipv6Addr": v6, "IpAddr": path("IpAddr"), "Option<Ipv4Addr>": f"Option<{v4}>", "Ipv4Addr": v4, "char": "u16", "int": "i32"}
    for java in TYPES:
        done = {row.java_name for row in rows if row.java_class == f"dev.rjc.rust.{java}"}
        for name, _, declaration, _ in _MEMBERS[java]:
            if name == "new":
                continue
            result, java_name = declaration.split("(")[0].split()[-2:]
            if java_name in done or declaration.startswith("static"):
                continue
            body = f"a0.{name}()" + (" as i32" if result == "int" else "")
            add(java, java_name, [f"a0: {path(java)}"], results[result], f"*{body}" if name == "ip" and java != "SocketAddr" else body)
    s4, s6, s = path("SocketAddrV4"), path("SocketAddrV6"), path("SocketAddr")
    add("SocketAddrV4", "<init>", [f"a0: {v4}", "a1: u16"], s4, f"{s4}::new(a0, a1)", False)
    add("SocketAddrV6", "<init>", [f"a0: {v6}", "a1: u16", "a2: i32", "a3: i32"], s6, f"{s6}::new(a0, a1, a2 as u32, a3 as u32)", False)
    add("SocketAddr", "new_", [f"a0: {path('IpAddr')}", "a1: u16"], s, f"{s}::new(a0, a1)", False)
    for java, ip in (("SocketAddrV4", v4), ("SocketAddrV6", v6), ("SocketAddr", path("IpAddr"))):
        add(java, "setIp", [f"a0: &mut {path(java)}", f"a1: {ip}"], "()", "a0.set_ip(a1)", False)
        add(java, "setPort", [f"a0: &mut {path(java)}", "a1: u16"], "()", "a0.set_port(a1)", False)
    add("SocketAddrV6", "setFlowinfo", [f"a0: &mut {s6}", "a1: i32"], "()", "a0.set_flowinfo(a1 as u32)", False)
    add("SocketAddrV6", "setScopeId", [f"a0: &mut {s6}", "a1: i32"], "()", "a0.set_scope_id(a1 as u32)", False)
    for java in TYPES:
        own = path(java)
        add(java, "fromStr", ["a0: &str"], f"core::result::Result<{own}, {NET}AddrParseError>", f"<{own} as core::str::FromStr>::from_str(a0)", False)
        for rust, _, suffix, _ in _FROM.get(java, ()):
            kind, value = {"u32": ("i32", "a0 as u32"), "u128": ("u128", "a0")}.get(rust, (NET + rust, "a0"))
            add(java, f"from{suffix}", [f"a0: {kind}"], own, f"<{own} as core::convert::From<{rust if rust.startswith('u') else NET + rust}>>::from({value})", False)
        add(java, "eq", [f"a0: {own}", f"a1: {own}"], "bool", "a0 == a1")
        add(java, "cmp", [f"a0: {own}", f"a1: {own}"], "core::cmp::Ordering", "core::cmp::Ord::cmp(&a0, &a1)")
        add(java, "toRustString", [f"a0: {own}"], "String", "a0.to_string()", fallible=True)
        if java in ("Ipv4Addr", "Ipv6Addr"):
            add(java, "bitand", [f"a0: {own}", f"a1: {own}"], own, "a0 & a1")
            add(java, "bitor", [f"a0: {own}", f"a1: {own}"], own, "a0 | a1")
            add(java, "not", [f"a0: {own}"], own, "!a0")
        if java in VARIANTS:
            for name, held in zip(("V4", "V6"), VARIANTS[java][1:]):
                add(java, name.lower(), [f"a0: {path(held)}"], own, f"{own}::{name}(a0)", False)
                add(java, f"as{name}", [f"a0: {own}"], f"Option<{path(held)}>", f"if let {own}::{name}(held) = a0 {{ Some(held) }} else {{ None }}")
    add("AddrParseError", "eq", [f"a0: &{NET}AddrParseError", f"a1: &{NET}AddrParseError"], "bool", "a0 == a1")
    return rows


def native_types():
    v4, v6 = f"{NET}Ipv4Addr::UNSPECIFIED", f"{NET}Ipv6Addr::UNSPECIFIED"
    starts = {"Ipv4Addr": v4, "Ipv6Addr": v6, "IpAddr": f"{NET}IpAddr::V4({v4})", "SocketAddrV4": f"{NET}SocketAddrV4::new({v4}, 0)",
              "SocketAddrV6": f"{NET}SocketAddrV6::new({v6}, 0, 0, 0)", "SocketAddr": f"{NET}SocketAddr::V4({NET}SocketAddrV4::new({v4}, 0))"}
    return tuple((f"dev.rjc.rust.{java}", (NET + java, start, "copy")) for java, start in starts.items()) \
        + (("dev.rjc.rust.AddrParseError", (f"{NET}AddrParseError", f"\"\".parse::<{NET}Ipv4Addr>().unwrap_err()", "owned")),)


# ---- tests ---------------------------------------------------------------------------------------------------

V4 = [(0, 0, 0, 0), (127, 0, 0, 1), (10, 1, 2, 3), (172, 15, 0, 1), (172, 16, 0, 1), (172, 31, 255, 255), (172, 32, 0, 0), (192, 168, 1, 1), (192, 169, 0, 0),
      (169, 254, 3, 4), (223, 255, 255, 255), (224, 0, 0, 1), (239, 255, 255, 255), (240, 0, 0, 0), (255, 255, 255, 255), (192, 0, 2, 1), (198, 51, 100, 7), (203, 0, 113, 9), (1, 2, 3, 4)]
V6 = [(0,) * 8, (0, 0, 0, 0, 0, 0, 0, 1), (0, 0, 0, 0, 0, 0, 0, 2), (0, 0, 0, 0, 0, 0xffff, 0x0102, 0x0304), (0, 0, 0, 0, 0, 0, 0x0102, 0x0304), (0, 0, 0, 0, 1, 0xffff, 1, 2),
      (0xfe80, 0, 0, 0, 0, 0, 0, 1), (0xfebf, 1, 0, 0, 0, 0, 0, 0), (0xfec0, 0, 0, 0, 0, 0, 0, 0), (0xfc00, 0, 0, 0, 0, 0, 0, 0), (0xfdff, 0, 0, 1, 0, 0, 0, 1), (0xfe00, 0, 0, 0, 0, 0, 0, 1),
      (0xff02, 0, 0, 0, 0, 0, 0, 1), (0x2001, 0xdb8, 0, 0, 1, 0, 0, 1), (1, 0, 0, 2, 0, 0, 0, 3), (1, 2, 3, 4, 5, 6, 7, 8), (0, 1, 0, 1, 0, 1, 0, 1), (1, 0, 2, 3, 4, 5, 6, 7),
      (0, 0, 1, 2, 3, 4, 5, 6), (0xffff,) * 8]
TEXTS = ["", "1.2.3.4", "01.2.3.4", "0.0.0.0", "00.0.0.0", "1.2.3", "1.2.3.4.5", "256.1.1.1", "1.2.3.1000", "255.255.255.255", "1.2.3.4 ", " 1.2.3.4", "1..3.4", "a.2.3.4", "+1.2.3.4",
         "::", "::1", "1::", "1::2", ":1", "1:", ":::", "1::2::3", "1:2:3:4:5:6:7:8", "1:2:3:4:5:6:7", "1:2:3:4:5:6:7::", "::2:3:4:5:6:7:8", "1:2:3:4:5:6:7:8:9", "1:2:3:4::5:6:7:8",
         "FFFF::abCD", "0001::00ff", "00001::", "g::", "::ffff:1.2.3.4", "::1.2.3.4", "1:2:3:4:5:6:1.2.3.4", "1:2:3:4:5:6:7:1.2.3.4", "1.2.3.4::", "::1.2.3.4:5", "::1.2.3", "::01.2.3.4",
         "fe80::1%3", "1.2.3.4:80", "1.2.3.4:", "1.2.3.4:65535", "1.2.3.4:65536", "1.2.3.4:00080", "1.2.3.4:-1", "1.2.3.4:99999999999999999999", "[::1]:80", "[::1]", "[::1]:", "::1:80", "[::1%5]:80",
         "[::1%4294967295]:1", "[::1%4294967296]:1", "[::1%]:1", "[::1%x]:1", "[::1%007]:65535", "[1.2.3.4]:80", "[::1]:80x", "[::ffff:1.2.3.4%2]:9", "localhost:80", "١.2.3.4", "1:2:3:4:5:6:7:8::"]


def java_v4(octets_):
    return "v4(" + ", ".join(map(str, octets_)) + ")"


def java_v6(segments):
    return "v6(" + ", ".join(f"{segment:#x}" for segment in segments) + ")"


def rust_v4(octets_):
    return f"Ipv4Addr::new({', '.join(map(str, octets_))})"


def rust_v6(segments):
    return f"Ipv6Addr::new({', '.join(f'{segment:#x}' for segment in segments)})"


JAVA_HELPERS = """
    private static Ipv4Addr v4(int a, int b, int c, int d) {
        return new Ipv4Addr((byte) a, (byte) b, (byte) c, (byte) d);
    }

    private static Ipv6Addr v6(int a, int b, int c, int d, int e, int f, int g, int h) {
        return new Ipv6Addr((char) a, (char) b, (char) c, (char) d, (char) e, (char) f, (char) g, (char) h);
    }

    /** The parts of an address that a set function may change. */
    private static String parts(SocketAddr address) {
        return address + " " + address.ip() + " " + (int) address.port() + (address.asV6().isSome() ? " " + address.asV6().unwrap().flowinfo() : "");
    }
"""
RUST_PRELUDE = """use std::net::*;
fn parts(address: SocketAddr) -> String {
    format!("{} {} {}", address, address.ip(), address.port()) + &(if let SocketAddr::V6(held) = address { format!(" {}", held.flowinfo() as i32) } else { String::new() })
}

"""


def cases():
    found = []

    def add(item, label, rust, java):
        found.append(Case(item, label, rust, f"return {java};"))

    for java, values, rust_value, java_value in (("Ipv4Addr", V4, rust_v4, java_v4), ("Ipv6Addr", V6, rust_v6, java_v6)):
        owner = NET + java
        for value in values:
            rust, made, label = rust_value(value), java_value(value), ".".join(f"{part:x}" for part in value)
            add(f"{owner}::new", label, f"{rust}.to_string()", f"{made}.toString()")
            add("alloc::string::ToString::to_string", f"{java} {label}", f"{{ let t = {rust}.to_string(); t.len().to_string() + &t }}", f"{made}.toRustString().len() + {made}.toRustString().asStr()")
            for name, _, declaration, _ in _MEMBERS[java]:
                if name == "new":
                    continue
                result, java_name = declaration.split("(")[0].split()[-2:]
                if name.startswith(("is_", "to_ip", "to_can")):
                    add(f"{owner}::{name}", label, f"format!(\"{{:?}}\", {rust}.{name}())", f"d({made}.{java_name}())")
            bits = "as i32" if java == "Ipv4Addr" else ""
            add(f"{owner}::to_bits", label, f"format!(\"{{}} {{}}\", {rust}.to_bits() {bits}, {owner}::from_bits({rust}.to_bits() ^ 5))".replace(" ,", ","),
                f"{made}.toBits() + \" \" + {java}.fromBits({made}.toBits() ^ 5)" if java == "Ipv4Addr"
                else f"{made}.toBits() + \" \" + Ipv6Addr.fromBits(U128.bitxor({made}.toBits(), U128.ofParts(0, 5)))")
            add(f"{owner}::octets", label, f"format!(\"{{:?}} {{}}\", {rust}.octets().map(|b| b as i8), {owner}::from_octets({rust}.octets()))",
                f"java.util.Arrays.toString({made}.octets()) + \" \" + {java}.fromOctets({made}.octets())")
            add("core::ops::Not::not", f"{java} {label}", f"(!{rust}).to_string()", f"{made}.not().toString()")
            other = values[4]
            for name, (owner_trait, symbol) in BITS.items():
                add(f"core::ops::{owner_trait}::{name}", f"{java} {label}", f"({rust} {symbol} {rust_value(other)}).to_string()", f"{made}.{name}({java_value(other)}).toString()")
            if java == "Ipv6Addr":
                add(f"{owner}::segments", label, f"format!(\"{{:?}} {{}}\", {rust}.segments(), {owner}::from_segments({rust}.segments()))",
                    f"java.util.Arrays.toString(new String({made}.segments()).chars().toArray()) + \" \" + Ipv6Addr.fromSegments({made}.segments())")
            for other in values[::3]:
                add("core::cmp::Ord::cmp", f"{java} {label} " + ".".join(f"{part:x}" for part in other), f"format!(\"{{:?}} {{}}\", {rust}.cmp(&{rust_value(other)}), {rust} == {rust_value(other)})",
                    f"{made}.cmp({java_value(other)}) + \" \" + {made}.eq({java_value(other)})")
            kind = f"V{java[3]}"
            for name, java_name in (("is_unspecified", "isUnspecified"), ("is_loopback", "isLoopback"), ("is_multicast", "isMulticast"), ("is_ipv4", "isIpv4"), ("is_ipv6", "isIpv6"), ("to_canonical", "toCanonical")):
                add(f"{NET}IpAddr::{name}", f"{java} {label}", f"format!(\"{{:?}}\", IpAddr::{kind}({rust}).{name}())", f"d(IpAddr.{kind.lower()}({made}).{java_name}())")
        for constant in ("LOCALHOST", "UNSPECIFIED", *(("BROADCAST",) if java == "Ipv4Addr" else ())):
            add(f"{owner}::new", constant, f"format!(\"{{}} {{}}\", {owner}::{constant}, {owner}::BITS)", f"{java}.{constant} + \" \" + {java}.BITS")
    addresses = [(f"IpAddr::V4({rust_v4(V4[2])})", f"IpAddr.fromIpv4Addr({java_v4(V4[2])})"), (f"IpAddr::V6({rust_v6(V6[6])})", f"IpAddr.fromIpv6Addr({java_v6(V6[6])})"),
                 (f"IpAddr::V4({rust_v4(V4[14])})", f"IpAddr.v4({java_v4(V4[14])})"), (f"IpAddr::V6({rust_v6(V6[0])})", f"IpAddr.v6({java_v6(V6[0])})")]
    sockets = [(f"SocketAddr::from(SocketAddrV4::new({rust_v4(V4[2])}, 80))", f"SocketAddr.fromSocketAddrV4(new SocketAddrV4({java_v4(V4[2])}, (char) 80))"),
               (f"SocketAddr::from(SocketAddrV6::new({rust_v6(V6[6])}, 65535, 7, 4294967295))", f"SocketAddr.fromSocketAddrV6(new SocketAddrV6({java_v6(V6[6])}, (char) 65535, 7, -1))"),
               (f"SocketAddr::from(SocketAddrV6::new({rust_v6(V6[6])}, 65535, 4294967295, 3))", f"SocketAddr.v6(new SocketAddrV6({java_v6(V6[6])}, (char) 65535, -1, 3))"),
               (f"SocketAddr::new({addresses[2][0]}, 0)", f"SocketAddr.new_({addresses[2][1]}, (char) 0)"),
               (f"SocketAddr::new({addresses[1][0]}, 65535)", f"SocketAddr.new_({addresses[1][1]}, (char) 65535)")]
    for index, (rust, java) in enumerate(addresses):
        for second, (rust_other, java_other) in enumerate(addresses):
            add("core::cmp::Ord::cmp", f"IpAddr {index} {second}", f"format!(\"{{:?}} {{}}\", {rust}.cmp(&{rust_other}), {rust} == {rust_other})", f"{java}.cmp({java_other}) + \" \" + {java}.eq({java_other})")
    for index, (rust, java) in enumerate(sockets):
        add(f"{NET}SocketAddr::new", str(index), f"parts({rust})", f"parts({java})")
        add(f"{NET}SocketAddr::is_ipv4", str(index), f"format!(\"{{}} {{}}\", {rust}.is_ipv4(), {rust}.is_ipv6())", f"{java}.isIpv4() + \" \" + {java}.isIpv6()")
        add(f"{NET}SocketAddr::set_port", str(index), f"let mut a = {rust}; a.set_port(99); parts(a)", "parts(changed)")
        found[-1] = Case(found[-1].item, found[-1].label, found[-1].rust, f"var a = cell({java}); SocketAddr.setPort(a, (char) 99); return parts(a.get());")
        for second, (rust_ip, java_ip) in enumerate(addresses):
            found.append(Case(f"{NET}SocketAddr::set_ip", f"{index} {second}", f"let mut a = {rust}; a.set_ip({rust_ip}); parts(a)", f"var a = cell({java}); SocketAddr.setIp(a, {java_ip}); return parts(a.get());"))
        for second, (rust_other, java_other) in enumerate(sockets):
            add("core::cmp::Ord::cmp", f"SocketAddr {index} {second}", f"format!(\"{{:?}} {{}}\", {rust}.cmp(&{rust_other}), {rust} == {rust_other})", f"{java}.cmp({java_other}) + \" \" + {java}.eq({java_other})")
    found.append(Case(f"{NET}SocketAddrV4::set_ip", "all", f"let mut a = SocketAddrV4::new({rust_v4(V4[2])}, 80); let b = a; a.set_ip({rust_v4(V4[1])}); a.set_port(81); format!(\"{{}} {{}} {{}} {{}}\", a, b, a.ip(), a.port())",
                      f"var a = cell(new SocketAddrV4({java_v4(V4[2])}, (char) 80)); var b = a.get(); SocketAddrV4.setIp(a, {java_v4(V4[1])}); SocketAddrV4.setPort(a, (char) 81); return a.get() + \" \" + b + \" \" + a.get().ip() + \" \" + (int) a.get().port();"))
    found.append(Case(f"{NET}SocketAddrV6::set_ip", "all", f"let mut a = SocketAddrV6::new({rust_v6(V6[6])}, 80, 1, 2); let b = a; a.set_ip({rust_v6(V6[1])}); a.set_port(81); a.set_flowinfo(4294967295); a.set_scope_id(9); format!(\"{{}} {{}} {{}} {{}} {{}} {{}}\", a, b, a.ip(), a.port(), a.flowinfo() as i32, a.scope_id())",
                      f"var a = cell(new SocketAddrV6({java_v6(V6[6])}, (char) 80, 1, 2)); var b = a.get(); SocketAddrV6.setIp(a, {java_v6(V6[1])}); SocketAddrV6.setPort(a, (char) 81); SocketAddrV6.setFlowinfo(a, -1); SocketAddrV6.setScopeId(a, 9); "
                      "return a.get() + \" \" + b + \" \" + a.get().ip() + \" \" + (int) a.get().port() + \" \" + a.get().flowinfo() + \" \" + a.get().scopeId();"))
    add("core::convert::From::from", "integers", "format!(\"{} {}\", Ipv4Addr::from(0xfffefdfcu32), Ipv6Addr::from(0x1_0000_0000_0000_0002u128))", "Ipv4Addr.fromU32(0xfffefdfc) + \" \" + Ipv6Addr.fromU128(U128.ofParts(1, 2))")
    for index, text in enumerate(TEXTS):
        java_text = "".join(c if c < "\x7f" else f"\\u{ord(c):04x}" for c in text)
        rust_text = "".join(c if c < "\x7f" else f"\\u{{{ord(c):x}}}" for c in text)
        for java in TYPES:
            add("core::str::FromStr::from_str", f"{java} {index}", f"match \"{rust_text}\".parse::<{java}>() {{ Ok(v) => v.to_string(), Err(e) => e.to_string() }}", f"parsed({java}.fromStr(\"{java_text}\"))")
    return found


JAVA_HELPERS += """
    private static String parsed(Result<?, AddrParseError> result) {
        return result.isOk() ? result.unwrap().toString() : result.unwrapErr().toString();
    }
"""
TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs the addresses of core::net (tools/generators/generate_net.py).",
                             rust_prelude=RUST_PRELUDE, java_helpers=JAVA_HELPERS, parts=8)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for java in TYPES for member in members(java)]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), JAVA / "AddrParseError.java": ERROR, JAVA / "AddrParser.java": PARSER,
                      **{JAVA / f"{java}.java": value_class(items, java) for java in VALUES},
                      **{JAVA / f"{java}.java": variant_class(items, java) for java in VARIANTS}}
        self.rust_types = {java: NET + java for java in (*TYPES, "AddrParseError", "AddrParser")}
        self.count = self.rules = len(everything) + 1
        self.classes = len(TYPES) + 1
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return TABLE.rust_programs()
