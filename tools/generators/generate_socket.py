"""Generate the sockets of std::net: TcpStream, TcpListener, UdpSocket, Shutdown and ToSocketAddrs.

Source, rust-src 1.94.1: std/src/net/{tcp,udp,socket_addr,mod}.rs, std/src/sys/net/connection/mod.rs and
std/src/sys/net/connection/socket/{mod,windows,unix}.rs. The addresses themselves are core::net: generate_net.py.

On the JVM the work is done by runtime/support/net over Java's channels; native code calls Rust's own functions. Rust closes a
socket when its variable ends, which the other side sees: the compiler (CountedHandles) wants each one ended by Mem.drop.

Called by tools/generate_families.py; it has no command line of its own.
"""

import re

import generate_cases
from generate_forms import Forms, result
from generate_stream import IO, VECTORED, FORMATTED
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustSocketTest.java")
VECTORS = families.VECTORS.with_name("rust-socket.tsv")
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
TYPES = {"TcpStream": "TcpStream", "TcpListener": "TcpListener", "UdpSocket": "UdpSocket", "Incoming": "Incoming", "Shutdown": "Shutdown"}
NET = Forms("std::net::", TYPES)
TRAIT = Forms("std::net::", {"ToSocketAddrs": "ToSocketAddrs", "SocketAddrs": "IntoIter"})
TRAIT_IDS = {"SocketAddrs": "alloc::vec::IntoIter"}
OVERRIDE = "@Override public "
UNIT, LONG = "Result<Tuple0, IoError>", "Result<Long, IoError>"
ADDRESS, DURATION = "core::net::SocketAddr", "core::time::Duration"
TO = "A: std::net::ToSocketAddrs"
AS_ADDRESS = "Rust takes every type that is ToSocketAddrs: a String, a SocketAddr, or the name of a host and a port here, and no slice of several"
NO_TTL = "Java's sockets do not have this option: the JVM gives the error Unsupported, native code does it"
NO_ERROR = "Java gives an error of the socket to the next call that uses it and keeps none: always Ok(None) on the JVM"


def addressed(java, name, java_name, kind, rust, use, code, before=(), java_before="", passed=""):
    """A function that takes what is ToSocketAddrs, as three Java methods. `use` is the work for one address."""
    lent, count = list(before), len(before)
    static = "" if before else "static "
    body = f"return NetAddress.each({{}}, one -> {use});"
    rust = result(rust)
    comma = ", " if java_before else ""
    common = dict(generics=[TO], adapted=AS_ADDRESS)
    NET.add(java, name, f"{static}Result<{kind}, IoError> {java_name}({java_before}{comma}String addr)", body.format("NetAddress.resolve(addr)"),
            ([*lent, f"a{count}: A"], rust, code.format(f"a{count}")), **common)
    NET.plain(java, f"""
    /** As the other {java_name}. */
    public {static}Result<{kind}, IoError> {java_name}({java_before}{comma}SocketAddr addr) {{
        {body.format("Result.ok(NetAddress.one(addr))")}
    }}

    /** As the other {java_name}, with the name or the address of a host and a port. */
    public {static}Result<{kind}, IoError> {java_name}({java_before}{comma}String host, char port) {{
        {body.format("NetAddress.resolve(host, port)")}
    }}
""")
    NET.row(java, java_name, [*lent, f"a{count}: &str", f"a{count + 1}: u16"], rust, code.format(f"(a{count}, a{count + 1})"), count + (2 if static else 1), not static)


def shared(java):
    """What all three sockets have."""
    lent = f"a0: &std::net::{java}"
    add = NET.add
    add(java, "local_addr", "Result<SocketAddr, IoError> localAddr()", "return open.local();", ([lent], result(ADDRESS), "a0.local_addr()"))
    add(java, "try_clone", f"Result<{java}, IoError> tryClone()", f"return Result.ok(new {java}(open.shared()));", ([lent], result(f"std::net::{java}"), "a0.try_clone()"))
    add(java, "set_nonblocking", f"{UNIT} setNonblocking(boolean nonblocking)", "return open.nonblocking(nonblocking);", ([lent, "a1: bool"], result(), "a0.set_nonblocking(a1)"))
    add(java, "ttl", "Result<Integer, IoError> ttl()", "return OpenSocket.noTtl();", ([lent], result("i32"), "a0.ttl().map(|n| n as i32)"), adapted=NO_TTL)
    add(java, "set_ttl", f"{UNIT} setTtl(int ttl)", "return OpenSocket.noTtl();", ([lent, "a1: i32"], result(), "a0.set_ttl(a1 as u32)"), adapted=NO_TTL)
    add(java, "take_error", "Result<Option<IoError>, IoError> takeError()", "return Result.ok(Option.none());", ([lent], result("Option<std::io::Error>"), "a0.take_error()"), adapted=NO_ERROR)
    if java != "TcpListener":
        add(java, "peer_addr", "Result<SocketAddr, IoError> peerAddr()", "return open.peer();", ([lent], result(ADDRESS), "a0.peer_addr()"))
        for way, flag in (("read", "true"), ("write", "false")):
            title = way.title()
            add(java, f"set_{way}_timeout", f"{UNIT} set{title}Timeout(Option<Duration> dur)", f"return open.timeout({flag}, dur);", ([lent, f"a1: Option<{DURATION}>"], result(), f"a0.set_{way}_timeout(a1)"))
            add(java, f"{way}_timeout", f"Result<Option<Duration>, IoError> {way}Timeout()", f"return open.timeout({flag});", ([lent], result(f"Option<{DURATION}>"), f"a0.{way}_timeout()"))
        add(java, "peek", f"{LONG} peek(SliceMutU8 buf)", "return open.peek(buf);" if java == "TcpStream" else "return open.receive(buf, true).map(Tuple2::_0);",
            ([lent, "a1: &mut [u8]"], result("i64"), "a0.peek(a1).map(|n| n as i64)"))
    NET.plain(java, f"""
    /** The end of this socket: the last of its clones closes it. */
    @Override public void dropped() {{
        if (!gone{" && !lent" if java == "TcpStream" else ""}) open.close();
        gone = true;
    }}
""")


def switch(java, name, java_name, option, of_six=None):
    """An option that is on or off."""
    lent = f"a0: &std::net::{java}"
    where = f"StandardSocketOptions.{option}" if of_six is None else f"{of_six}, StandardSocketOptions.{option}"
    set_name = "set" + java_name[0].upper() + java_name[1:]
    NET.add(java, f"set_{name}", f"{UNIT} {set_name}(boolean {java_name})", f"return open.set({where}, {java_name});", ([lent, "a1: bool"], result(), f"a0.set_{name}(a1)"))
    NET.add(java, name, f"Result<Boolean, IoError> {java_name}()", f"return open.get({where});", ([lent], result("bool"), f"a0.{name}()"))


def stream():
    add, lent = NET.add, "a0: &std::net::TcpStream"
    addressed("TcpStream", "connect", "connect", "TcpStream", "std::net::TcpStream", "OpenSocket.connect(one, null).map(TcpStream::new)", "std::net::TcpStream::connect({})")
    add("TcpStream", "connect_timeout", "static Result<TcpStream, IoError> connectTimeout(SocketAddr addr, Duration timeout)", "return OpenSocket.connect(addr, timeout).map(TcpStream::new);",
        ([f"a0: {ADDRESS}", f"a1: {DURATION}"], result("std::net::TcpStream"), "std::net::TcpStream::connect_timeout(&a0, a1)"))
    add("TcpStream", "shutdown", f"{UNIT} shutdown(Shutdown how)", "return open.shutdown(how != Shutdown.Write, how != Shutdown.Read);", ([lent, "a1: std::net::Shutdown"], result(), "a0.shutdown(a1)"))
    switch("TcpStream", "nodelay", "nodelay", "TCP_NODELAY")
    shared("TcpStream")

    def own(trait, name, declaration, body):
        add("TcpStream", f"std::io::{trait}::{name}", declaration, body, part="std::net::TcpStream", visibility=OVERRIDE)
        NET.same("TcpStream", trait, declaration.split("(")[0].split()[-1], rows=IO.rows)

    own("Read", "read", f"{LONG} read(SliceMutU8 buf)", "return open.read(buf);")
    own("Write", "write", f"{LONG} write(SliceU8 buf)", "return open.write(buf);")
    own("Write", "flush", f"{UNIT} flush()", "return Result.ok(Tuple0.UNIT);")
    NET.plain("TcpStream", """
    /** This stream itself. Not a Rust function. */
    @Override public TcpStream self() {
        return this;
    }

    /** This stream, lent, as {@code by_ref} of {@code Read} and of {@code Write}: the end of what is given here closes nothing. */
    @Override public TcpStream byRef() {
        return new TcpStream(open, true);
    }
""")
    NET.same("TcpStream", "Read", "byRef", rows=IO.rows)


def listener():
    add, lent = NET.add, "a0: &std::net::TcpListener"
    addressed("TcpListener", "bind", "bind", "TcpListener", "std::net::TcpListener", "OpenSocket.listen(one).map(TcpListener::new)", "std::net::TcpListener::bind({})")
    add("TcpListener", "accept", "Result<Tuple2<TcpStream, SocketAddr>, IoError> accept()", "return open.accept().map(pair -> new Tuple2<>(new TcpStream(pair._0()), pair._1()));",
        ([lent], result(f"(std::net::TcpStream, {ADDRESS})"), "a0.accept()"))
    add("TcpListener", "incoming", "Incoming incoming()", "return new Incoming(this);", (["a0: &'a std::net::TcpListener"], "std::net::Incoming<'a>", "a0.incoming()"), generics=["'a"], fallible=False)
    shared("TcpListener")
    add("Incoming", "core::iter::Iterator::next", "Option<Result<TcpStream, IoError>> next()", "return Option.some(listener.accept().map(Tuple2::_0));", part="std::net::Incoming", visibility=OVERRIDE)
    NET.rows.append(families.Row("dev.rjc.rust.Incoming", "next", 0, True, True, "__rjc_str_iter_next", "", False))


def datagrams():
    add, lent = NET.add, "a0: &std::net::UdpSocket"
    addressed("UdpSocket", "bind", "bind", "UdpSocket", "std::net::UdpSocket", "OpenSocket.datagrams(one).map(UdpSocket::new)", "std::net::UdpSocket::bind({})")
    addressed("UdpSocket", "connect", "connect", "Tuple0", "()", "open.connect(one)", "a0.connect({})", before=[lent])
    for name, java, peek in (("recv_from", "recvFrom", "false"), ("peek_from", "peekFrom", "true")):
        add("UdpSocket", name, f"Result<Tuple2<Long, SocketAddr>, IoError> {java}(SliceMutU8 buf)", f"return open.receive(buf, {peek});",
            ([lent, "a1: &mut [u8]"], result(f"(i64, {ADDRESS})"), f"a0.{name}(a1).map(|(n, from)| (n as i64, from))"))
    add("UdpSocket", "recv", f"{LONG} recv(SliceMutU8 buf)", "return open.receive(buf, false).map(Tuple2::_0);", ([lent, "a1: &mut [u8]"], result("i64"), "a0.recv(a1).map(|n| n as i64)"))
    add("UdpSocket", "send", f"{LONG} send(SliceU8 buf)", "return open.send(buf, null);", ([lent, "a1: &[u8]"], result("i64"), "a0.send(a1).map(|n| n as i64)"))
    first = """if (addresses.isErr()) return Result.err(addresses.unwrapErr());
        if (addresses.unwrap().isEmpty()) return Result.err(IoError.simple(ErrorKind.InvalidInput, "no addresses to send data to"));
        return open.send(buf, addresses.unwrap().get(0));"""
    add("UdpSocket", "send_to", f"{LONG} sendTo(SliceU8 buf, String addr)", "var addresses = NetAddress.resolve(addr);\n        " + first,
        ([lent, "a1: &[u8]", "a2: A"], result("i64"), "a0.send_to(a1, a2).map(|n| n as i64)"), generics=[TO], adapted=AS_ADDRESS + "; a connected UdpSocket of the JVM sends to its peer alone")
    NET.plain("UdpSocket", f"""
    /** As the other sendTo. */
    public {LONG} sendTo(SliceU8 buf, SocketAddr addr) {{
        return open.send(buf, addr);
    }}

    /** As the other sendTo, with the name or the address of a host and a port. */
    public {LONG} sendTo(SliceU8 buf, String host, char port) {{
        var addresses = NetAddress.resolve(host, port);
        {first}
    }}
""")
    NET.row("UdpSocket", "sendTo", [lent, "a1: &[u8]", "a2: &str", "a3: u16"], result("i64"), "a0.send_to(a1, (a2, a3)).map(|n| n as i64)", 3, True)
    switch("UdpSocket", "broadcast", "broadcast", "SO_BROADCAST")
    switch("UdpSocket", "multicast_loop_v4", "multicastLoopV4", "IP_MULTICAST_LOOP", "false")
    switch("UdpSocket", "multicast_loop_v6", "multicastLoopV6", "IP_MULTICAST_LOOP", "true")
    add("UdpSocket", "set_multicast_ttl_v4", f"{UNIT} setMulticastTtlV4(int multicastTtlV4)", "return open.set(false, StandardSocketOptions.IP_MULTICAST_TTL, multicastTtlV4);",
        ([lent, "a1: i32"], result(), "a0.set_multicast_ttl_v4(a1 as u32)"))
    add("UdpSocket", "multicast_ttl_v4", "Result<Integer, IoError> multicastTtlV4()", "return open.get(false, StandardSocketOptions.IP_MULTICAST_TTL);", ([lent], result("i32"), "a0.multicast_ttl_v4().map(|n| n as i32)"))
    for name, java, flag in (("join", "join", "true"), ("leave", "leave", "false")):
        add("UdpSocket", f"{name}_multicast_v4", f"{UNIT} {java}MulticastV4(Ipv4Addr multiaddr, Ipv4Addr interface_)", f"return open.group(multiaddr, interface_, {flag});",
            ([lent, "a1: core::net::Ipv4Addr", "a2: core::net::Ipv4Addr"], result(), f"a0.{name}_multicast_v4(&a1, &a2)"))
        add("UdpSocket", f"{name}_multicast_v6", f"{UNIT} {java}MulticastV6(Ipv6Addr multiaddr, int interface_)", f"return open.group(multiaddr, interface_, {flag});",
            ([lent, "a1: core::net::Ipv6Addr", "a2: i32"], result(), f"a0.{name}_multicast_v6(&a1, a2 as u32)"))
    shared("UdpSocket")


def addresses():
    """The trait, as functions of a class: String is a class of Java, which cannot implement it."""
    inner = "std::vec::IntoIter<core::net::SocketAddr>"
    use = "std::net::ToSocketAddrs::to_socket_addrs(&a0).map(|all| all.collect::<Vec<_>>().into_iter())"
    TRAIT.add("ToSocketAddrs", "std::net::ToSocketAddrs::to_socket_addrs", "static Result<SocketAddrs, IoError> toSocketAddrs(String addr)", "return NetAddress.resolve(addr).map(SocketAddrs::new);",
              (["a0: A"], result(inner), use), generics=[TO], adapted=AS_ADDRESS + "; the iterator of each type is SocketAddrs")
    TRAIT.plain("ToSocketAddrs", """
    /** As the other toSocketAddrs. */
    public static Result<SocketAddrs, IoError> toSocketAddrs(SocketAddr addr) {
        return Result.ok(new SocketAddrs(NetAddress.one(addr)));
    }

    /** As the other toSocketAddrs, with the name or the address of a host and a port. */
    public static Result<SocketAddrs, IoError> toSocketAddrs(String host, char port) {
        return NetAddress.resolve(host, port).map(SocketAddrs::new);
    }
""")
    TRAIT.row("ToSocketAddrs", "toSocketAddrs", ["a0: &str", "a1: u16"], result(inner), use.replace("&a0", "&(a0, a1)"), 2, False)
    TRAIT.add("SocketAddrs", "core::iter::Iterator::next", "Option<SocketAddr> next()", "return at == addresses.size() ? Option.none() : Option.some(addresses.get(at++));",
              part="alloc::vec::IntoIter", visibility=OVERRIDE)
    TRAIT.rows.append(families.Row("dev.rjc.rust.SocketAddrs", "next", 0, True, True, "__rjc_str_iter_next", "", False))


stream()
listener()
datagrams()
addresses()


# ---- classes -------------------------------------------------------------------------------------------------

IMPORTS = """import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.support.net.NetAddress;
import dev.rjc.runtime.support.net.OpenSocket;
import dev.rjc.upstream.Rust;
import java.net.StandardSocketOptions;
import java.util.List;
"""


def classes(items):
    def made(java, about, head, fields="", forms=NET, traits=(), missing=None, adapted=""):
        rust = TRAIT_IDS.get(java) or forms.rust(java)
        tag = families.rust_tag([rust] + families.impl_ids(items, rust, traits, required=traits), adapted=adapted, missing=missing) + "\n"
        text = f"""
/**
{"".join(f" * {line}".rstrip() + chr(10) for line in about.strip().splitlines())} */
{tag}public final class {head} {{
{fields}{forms.body(java)}
}}
"""
        return HEAD + "".join(f"{line}\n" for line in IMPORTS.splitlines() if re.search(rf"\b{line[:-1].rsplit('.', 1)[1]}\b", text)) + text

    def socket(java, lent=False):
        if not lent:
            return f"    private final OpenSocket open;\n    private boolean gone;\n\n    {java}(OpenSocket open) {{\n        this.open = open;\n    }}\n\n"
        return f"""    private final OpenSocket open;
    private final boolean lent;
    private boolean gone;

    {java}(OpenSocket open) {{
        this(open, false);
    }}

    private {java}(OpenSocket open, boolean lent) {{
        this.open = open;
        this.lent = lent;
    }}

"""

    ends = """<p>Rust closes a socket when its variable ends, and the other side sees it. The JVM sees no such end: {@link Mem#drop} closes it at once; one that
is forgotten is closed when the JVM collects it. Native code must end it by {@code Mem.drop}."""
    iterator = "Java has no associated type: the item type is the first type argument of Iterator"
    return {
        "TcpStream": made("TcpStream", f"""Rust's {{@code std::net::TcpStream}}: a connection, read and written. {{@link #connect}} makes one, or {{@link TcpListener#accept}}.

{ends}""", "TcpStream implements Read<TcpStream>, Write<TcpStream>, Counted", socket("TcpStream", True), traits=("std::io::Read", "std::io::Write"),
                          missing={"#read_vectored": VECTORED, "#write_vectored": VECTORED, **FORMATTED}),
        "TcpListener": made("TcpListener", f"""Rust's {{@code std::net::TcpListener}}: waits for connections at an address. The port 0 is a free one, which {{@link #localAddr}} tells.

<p>Before Java 15 the JVM has listeners of both versions of the addresses alone: one of {{@code 0.0.0.0}} gets connections of version 6 too.

{ends}""", "TcpListener implements Counted", socket("TcpListener")),
        "UdpSocket": made("UdpSocket", f"Rust's {{@code std::net::UdpSocket}}: sends and receives single messages.\n\n{ends}", "UdpSocket implements Counted", socket("UdpSocket")),
        "Incoming": made("Incoming", "Rust's {@code std::net::Incoming}, which {@link TcpListener#incoming} gives: every connection that comes, without an end.",
                         "Incoming implements Iterator<Result<TcpStream, IoError>, Incoming>", "    private final TcpListener listener;\n\n    Incoming(TcpListener listener) {\n        this.listener = listener;\n    }\n\n",
                         traits=("core::iter::Iterator",), adapted=iterator),
        "Shutdown": HEAD + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code std::net::Shutdown}}: which direction of a {{@link TcpStream}} ends. */
{families.rust_tag(["std::net::Shutdown"] + families.impl_ids(items, "std::net::Shutdown", ("core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq")))}
public enum Shutdown {{
    /** Nothing more is read. */
    @Rust("#Read") Read,
    /** Nothing more is written: the other side reads the end. */
    @Rust("#Write") Write,
    /** Both. */
    @Rust("#Both") Both
}}
""",
        "ToSocketAddrs": made("ToSocketAddrs", "Rust's trait {@code std::net::ToSocketAddrs}, as functions: the addresses behind a text. The JVM asks the system for the name of a host, in\nthe order and with the memory of {@link java.net.InetAddress}; native code asks it each time.",
                              "ToSocketAddrs", "    private ToSocketAddrs() {}\n\n", forms=TRAIT,),
        "SocketAddrs": made("SocketAddrs", "The addresses that {@link ToSocketAddrs} finds: Rust's {@code std::vec::IntoIter<SocketAddr>}.",
                            "SocketAddrs implements Iterator<SocketAddr, SocketAddrs>", """    private final List<SocketAddr> addresses;
    private int at;

    SocketAddrs(List<SocketAddr> addresses) {
        this.addresses = addresses;
    }

""", forms=TRAIT, traits=("core::iter::Iterator",), adapted=iterator),
    }


# ---- native forms ------------------------------------------------------------------------------------------

LATER = "<assigned before use>"
NATIVE_TYPES = (("dev.rjc.rust.TcpStream", ("std::net::TcpStream", LATER, "owned")), ("dev.rjc.rust.TcpListener", ("std::net::TcpListener", LATER, "owned")),
                ("dev.rjc.rust.UdpSocket", ("std::net::UdpSocket", LATER, "owned")), ("dev.rjc.rust.Incoming", ("std::net::Incoming<'_>", LATER, "owned")),
                ("dev.rjc.rust.Shutdown", ("std::net::Shutdown", "std::net::Shutdown::Both", "copy")), ("dev.rjc.rust.SocketAddrs", ("std::vec::IntoIter<core::net::SocketAddr>", LATER, "owned")))
ITEMS = ("Result<std::net::TcpStream, std::io::Error>", ADDRESS)
for variant in ("Read", "Write", "Both"):
    NET.row("Shutdown", variant, [], "std::net::Shutdown", f"std::net::Shutdown::{variant}", -1, False, fallible=False)


# ---- tests ---------------------------------------------------------------------------------------------------

from generate_socket_cases import HELPERS, RUST_PRELUDE, cases      # noqa: E402  the table alone, as it is long

TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs std::net on this computer (tools/generators/generate_socket.py).", rust_prelude=RUST_PRELUDE, java_helpers=HELPERS, system="Windows")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = NET.members + TRAIT.members
        generate_cases.check_usable(items, everything)
        texts = classes(items)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in texts.items()}}
        self.rust_types = {**{java: NET.rust(java) for java in NET.types}, "ToSocketAddrs": "std::net::ToSocketAddrs", "SocketAddrs": "std::net::SocketAddrs"}
        self.count = self.rules = len(everything)
        self.classes = len(texts)
        self.rows, self.types = NET.rows + TRAIT.rows, NATIVE_TYPES

    def rust_program(self):
        return TABLE.rust_programs()
