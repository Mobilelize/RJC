"""The test cases of std::net's sockets. tools/generators/generate_socket.py uses them.

Every case makes its own sockets on this computer, at ports that the system chooses. The codes of the errors differ between the
systems, so that the cases that print one hold for Windows alone.
"""

from generate_cases import Case
from generate_path_cases import java_text, rust_text

RUST_PRELUDE = r"""use std::io::{self, BufRead, BufReader, BufWriter, Read, Write};
use std::net::{Ipv4Addr, Ipv6Addr, Shutdown, SocketAddr, TcpListener, TcpStream, ToSocketAddrs, UdpSocket};
use std::time::{Duration, Instant};

fn pair() -> (TcpStream, TcpStream) {
    let l = TcpListener::bind("127.0.0.1:0").unwrap();
    let a = TcpStream::connect(l.local_addr().unwrap()).unwrap();
    (a, l.accept().unwrap().0)
}

fn udp() -> UdpSocket { UdpSocket::bind("127.0.0.1:0").unwrap() }

fn e<T: std::fmt::Debug>(result: io::Result<T>) -> String {
    match result { Ok(value) => format!("{value:?}"), Err(error) => format!("<{:?} {:?} {}>", error.kind(), error.raw_os_error(), if error.raw_os_error().is_some() { String::new() } else { error.to_string() }) }
}

fn o<T>(result: io::Result<T>) -> String { e(result.map(|_| ())) }

fn ms(n: u64) -> Option<Duration> { Some(Duration::from_millis(n)) }

fn time(result: io::Result<Option<Duration>>) -> String { e(result.map(|time| time.map(|time| time.as_secs() * 1000 + time.subsec_millis() as u64))) }

fn nap(n: u64) { std::thread::sleep(Duration::from_millis(n)) }

"""

HELPERS = r"""
    private static Tuple2<TcpStream, TcpStream> pair() {
        var l = TcpListener.bind("127.0.0.1:0").unwrap();
        var a = TcpStream.connect(l.localAddr().unwrap()).unwrap();
        var b = l.accept().unwrap()._0();
        close(l);
        return new Tuple2<>(a, b);
    }

    private static UdpSocket udp() {
        return UdpSocket.bind("127.0.0.1:0").unwrap();
    }

    private static String e(Result<?, IoError> result) {
        if (result.isOk() && result.unwrap() == Tuple0.UNIT) return "()";
        if (result.isOk()) return result.unwrap() instanceof Option ? d(result.unwrap()) : String.valueOf(result.unwrap());
        var error = result.unwrapErr();
        return "<" + error.kind().name() + " " + d(error.rawOsError()) + " " + (error.rawOsError().isSome() ? "" : error) + ">";
    }

    private static String o(Result<?, IoError> result) {
        return result.isOk() ? "()" : e(result);
    }

    private static String time(Result<Option<Duration>, IoError> result) {
        return e(result.map(time -> time.map(given -> given.asSecs() * 1000 + given.subsecMillis())));
    }

    private static Option<Duration> ms(long n) {
        return Option.some(Duration.fromMillis(n));
    }

    private static void nap(long n) {
        try {
            Thread.sleep(n);
        } catch (InterruptedException stopped) {
            throw new IllegalStateException(stopped);
        }
    }

    private static Thread spawn(Runnable work) {
        var thread = new Thread(work);
        thread.start();
        return thread;
    }

    private static void join(Thread thread) {
        try {
            thread.join();
        } catch (InterruptedException stopped) {
            throw new IllegalStateException(stopped);
        }
    }

    private static SliceU8 lent(String text) {
        return Str.asBytes(text);
    }

    private static SliceMutU8 room(int size) {
        return SliceMutU8.of(new byte[size]);
    }

    private static void close(Object... values) {
        for (Object value : values) dev.rjc.rust.Mem.drop(value);
    }
"""

STREAM, LISTENER, UDP = "std::net::TcpStream::", "std::net::TcpListener::", "std::net::UdpSocket::"
TO = "std::net::ToSocketAddrs::to_socket_addrs"
PAIR, JPAIR = "let (mut a, mut b) = pair(); ", "var both = pair(); TcpStream a = both._0(), b = both._1(); "
END = " close(a, b); return out;"


def cases():
    found = []

    def add(item, label, rust, java):
        found.append(Case(item, label, rust, java))

    # ---- addresses
    for text in ("127.0.0.1:80", "[::1]:80", "[fe80::1%3]:9", "[::ffff:1.2.3.4]:1", "1.2.3.4:65535", "1.2.3.4:65536", "1.2.3.4", "1.2.3.4:", "", ":", "1.2.3.4:+7", "1.2.3.4:-7", "no port", "a:b:c",
                 "[::1]", "name:x", "a\0b:1", "[::1%x]:1"):
        label = text.replace("\0", "NUL") or "nothing"
        add(TO, label, f"match {rust_text(text)}.to_socket_addrs() {{ Ok(all) => all.map(|a| format!(\"{{a}} \")).collect(), Err(x) => e::<()>(Err(x)) }}",
            f"var all = ToSocketAddrs.toSocketAddrs({java_text(text)}); if (all.isErr()) return e(all); var out = \"\"; var it = all.unwrap(); for (var a = it.next(); a.isSome(); a = it.next()) out += a.unwrap() + \" \"; return out;")
    add(TO, "localhost", 'let v: Vec<_> = "localhost:81".to_socket_addrs().unwrap().collect(); format!("{} {}", v.iter().all(|a| a.ip().is_loopback() && a.port() == 81), v.iter().any(|a| a.is_ipv4()))',
        'var it = ToSocketAddrs.toSocketAddrs("localhost:81").unwrap(); boolean all = true, four = false; for (var a = it.next(); a.isSome(); a = it.next()) { all &= a.unwrap().ip().isLoopback() && a.unwrap().port() == 81; four |= a.unwrap().isIpv4(); } return all + " " + four;')
    for host in ("10.0.0.1", "::1", "1.2.3.4.5.invalid"):
        add(TO, f"{host} and a port", f'match ("{host}", 7u16).to_socket_addrs() {{ Ok(all) => all.map(|a| format!("{{a}} ")).collect(), Err(x) => e::<()>(Err(x)) }}',
            f'var all = ToSocketAddrs.toSocketAddrs("{host}", (char) 7); if (all.isErr()) return e(all); var out = ""; var it = all.unwrap(); for (var a = it.next(); a.isSome(); a = it.next()) out += a.unwrap() + " "; return out;')
    add(TO, "an address", 'let a: SocketAddr = "1.2.3.4:5".parse().unwrap(); format!("{:?}", a.to_socket_addrs().unwrap().next())', 'var a = SocketAddr.fromStr("1.2.3.4:5").unwrap(); return d(ToSocketAddrs.toSocketAddrs(a).unwrap().next());')

    # ---- connections
    add(STREAM + "connect", "an echo", 'let l = TcpListener::bind("127.0.0.1:0").unwrap(); let at = l.local_addr().unwrap(); let t = std::thread::spawn(move || { let (mut s, from) = l.accept().unwrap(); let mut v = Vec::new(); s.read_to_end(&mut v).unwrap(); v.reverse(); s.write_all(&v).unwrap(); from }); '
        'let mut s = TcpStream::connect(at).unwrap(); let me = s.local_addr().unwrap(); let peer = s.peer_addr().unwrap(); s.write_all(b"hello").unwrap(); s.shutdown(Shutdown::Write).unwrap(); let mut x = String::new(); let n = s.read_to_string(&mut x).unwrap(); format!("{n} {x} {} {}", t.join().unwrap() == me, peer == at)',
        'var l = TcpListener.bind("127.0.0.1:0").unwrap(); var at = l.localAddr().unwrap(); var from = new SocketAddr[1]; var t = spawn(() -> { var got = l.accept().unwrap(); from[0] = got._1(); var s = got._0(); var v = new VecU8(); s.readToEnd(v).unwrap(); v.asMutSlice().reverse(); s.writeAll(v.asSlice()).unwrap(); close(s); }); '
        'var s = TcpStream.connect(at).unwrap(); var me = s.localAddr().unwrap(); var peer = s.peerAddr().unwrap(); s.writeAll(lent("hello")).unwrap(); s.shutdown(Shutdown.Write).unwrap(); var x = new RustString(); var n = s.readToString(x).unwrap(); join(t); var out = n + " " + x.asStr() + " " + from[0].eq(me) + " " + peer.eq(at); close(s, l); return out;')
    # After both ends have finished, getpeername fails on Linux and macOS, so Rust has no peer there; Java keeps the address.
    add(STREAM + "connect", "Windows an echo, the peer asked after the end", 'let l = TcpListener::bind("127.0.0.1:0").unwrap(); let at = l.local_addr().unwrap(); let t = std::thread::spawn(move || { let (mut s, from) = l.accept().unwrap(); let mut v = Vec::new(); s.read_to_end(&mut v).unwrap(); v.reverse(); s.write_all(&v).unwrap(); from }); '
        'let mut s = TcpStream::connect(at).unwrap(); let me = s.local_addr().unwrap(); s.write_all(b"hello").unwrap(); s.shutdown(Shutdown::Write).unwrap(); let mut x = String::new(); let n = s.read_to_string(&mut x).unwrap(); format!("{n} {x} {} {}", t.join().unwrap() == me, s.peer_addr().unwrap() == at)',
        'var l = TcpListener.bind("127.0.0.1:0").unwrap(); var at = l.localAddr().unwrap(); var from = new SocketAddr[1]; var t = spawn(() -> { var got = l.accept().unwrap(); from[0] = got._1(); var s = got._0(); var v = new VecU8(); s.readToEnd(v).unwrap(); v.asMutSlice().reverse(); s.writeAll(v.asSlice()).unwrap(); close(s); }); '
        'var s = TcpStream.connect(at).unwrap(); var me = s.localAddr().unwrap(); s.writeAll(lent("hello")).unwrap(); s.shutdown(Shutdown.Write).unwrap(); var x = new RustString(); var n = s.readToString(x).unwrap(); join(t); var out = n + " " + x.asStr() + " " + from[0].eq(me) + " " + s.peerAddr().unwrap().eq(at); close(s, l); return out;')
    add(STREAM + "connect", "version 6", 'let l = TcpListener::bind("[::1]:0").unwrap(); let at = l.local_addr().unwrap(); let s = TcpStream::connect(("::1", at.port())).unwrap(); let (t, from) = l.accept().unwrap(); format!("{} {} {} {}", at.ip(), from == s.local_addr().unwrap(), t.local_addr().unwrap() == at, t.peer_addr().unwrap().ip())',
        'var l = TcpListener.bind("[::1]:0").unwrap(); var at = l.localAddr().unwrap(); var s = TcpStream.connect("::1", at.port()).unwrap(); var got = l.accept().unwrap(); var t = got._0(); var out = at.ip() + " " + got._1().eq(s.localAddr().unwrap()) + " " + t.localAddr().unwrap().eq(at) + " " + t.peerAddr().unwrap().ip(); close(l, s, t); return out;')
    add(STREAM + "connect", "refused", 'let l = TcpListener::bind("127.0.0.1:0").unwrap(); let at = l.local_addr().unwrap(); drop(l); o(TcpStream::connect(at))',
        'var l = TcpListener.bind("127.0.0.1:0").unwrap(); var at = l.localAddr().unwrap(); close(l); return o(TcpStream.connect(at));')
    for text in ("127.0.0.1:0", "0.0.0.0:80", "[::]:80", "1.2.3.4", "no such host.invalid:80"):
        add(STREAM + "connect", f"to {text}", f'o(TcpStream::connect("{text}"))', f'return o(TcpStream.connect("{text}"));')
    # Whether the late connect fails is left out: an address for documentation (RFC 5737) answered on a machine whose network
    # intercepts port 80 (2026-12-22), so the result depends on the network.
    add(STREAM + "connect_timeout", "zero and late", 'let at = "192.0.2.1:80".parse().unwrap(); let t = Instant::now(); let a = TcpStream::connect_timeout(&at, Duration::ZERO).unwrap_err(); let _ = TcpStream::connect_timeout(&at, Duration::from_millis(30)); format!("{:?} {a} {}", a.kind(), t.elapsed() < Duration::from_secs(15))',
        'var at = SocketAddr.fromStr("192.0.2.1:80").unwrap(); long t = System.nanoTime(); var a = TcpStream.connectTimeout(at, new Duration(0, 0)).unwrapErr(); TcpStream.connectTimeout(at, Duration.fromMillis(30)); return a.kind().name() + " " + a + " " + (System.nanoTime() - t < 15_000_000_000L);')

    # ---- what a stream does
    add(STREAM + "peek", "then read", PAIR + 'a.write_all(b"abcdef").unwrap(); nap(50); let mut x = [0u8; 2]; let mut y = [0u8; 4]; let mut z = [0u8; 9]; let p = e(b.peek(&mut x)); let q = e(b.peek(&mut y)); let r = e(b.read(&mut x)); a.write_all(b"gh").unwrap(); nap(50); let s = e(b.peek(&mut z)); let t = e(b.read(&mut z)); '
        'drop(a); format!("{p} {q} {r} {s} {t} {x:?} {y:?} {z:?} {} {}", e(b.peek(&mut x)), e(b.read(&mut x)))'.replace('{x:?} {y:?} {z:?} {} {}", e(b.peek(&mut x)), e(b.read(&mut x)))', '{} {y:?} {z:?} {} {}", format!("{x:?}"), e(b.peek(&mut [0; 2])), e(b.read(&mut [0; 2])))'),
        JPAIR + 'a.writeAll(lent("abcdef")).unwrap(); nap(50); var x = room(2); var y = room(4); var z = room(9); var p = e(b.peek(x)); var q = e(b.peek(y)); var r = e(b.read(x)); a.writeAll(lent("gh")).unwrap(); nap(50); var s = e(b.peek(z)); var t = e(b.read(z)); '
        'close(a); var out = p + " " + q + " " + r + " " + s + " " + t + " " + x + " " + y + " " + z + " " + e(b.peek(room(2))) + " " + e(b.read(room(2))); close(b); return out;')
    add(STREAM + "set_read_timeout", "is over", PAIR + 'let z = time(a.read_timeout()); a.set_read_timeout(ms(30)).unwrap(); let t = Instant::now(); let mut x = [0u8; 2]; let r = e(a.read(&mut x)); let p = e(a.peek(&mut x)); let late = t.elapsed() >= Duration::from_millis(50); b.write_all(b"q").unwrap(); format!("{z} {r} {p} {late} {} {} {}", e(a.read(&mut x)), time(a.read_timeout()), time(b.read_timeout()))',
        JPAIR + 'var z = time(a.readTimeout()); a.setReadTimeout(ms(30)).unwrap(); long t = System.nanoTime(); var x = room(2); var r = e(a.read(x)); var p = e(a.peek(x)); var late = System.nanoTime() - t >= 50_000_000; b.writeAll(lent("q")).unwrap(); var out = z + " " + r + " " + p + " " + late + " " + e(a.read(x)) + " " + time(a.readTimeout()) + " " + time(b.readTimeout());' + END)
    # Not the most on macOS, where Rust 1.94.1 itself panics when it reads that time back.
    for label, rust, java in (("zero", "Some(Duration::ZERO)", "Option.some(new Duration(0, 0))"), ("1 ns", "Some(Duration::from_nanos(1))", "Option.some(Duration.fromNanos(1))"), ("1500001 us", "Some(Duration::from_micros(1500001))", "Option.some(Duration.fromMicros(1500001))"),
                              ("a year", "Some(Duration::from_secs(31536000))", "Option.some(new Duration(31536000, 0))"), *((f"{system} the most", "Some(Duration::MAX)", "Option.some(Duration.MAX)") for system in ("Windows", "Linux")), ("none", "None", "Option.none()")):
        for item, make, jmake in ((STREAM, PAIR + "let _ = &mut b; let _ = &mut a; ", JPAIR), (UDP, "let a = udp(); ", "var a = udp(); var b = a; ")):
            add(item + "set_write_timeout", label, make + f"let x = e(a.set_write_timeout({rust})); let y = e(a.set_read_timeout({rust})); format!(\"{{x}} {{y}} {{}} {{}}\", time(a.write_timeout()), time(a.read_timeout()))",
                jmake + f'Option<Duration> given = {java}; var x = e(a.setWriteTimeout(given)); var y = e(a.setReadTimeout(given)); var out = x + " " + y + " " + time(a.writeTimeout()) + " " + time(a.readTimeout());' + END)
    add(STREAM + "set_nonblocking", "nothing there", PAIR + 'a.set_nonblocking(true).unwrap(); let mut x = [0u8; 4]; let r = e(a.read(&mut x)); let p = e(a.peek(&mut x)); b.write_all(b"abc").unwrap(); nap(50); let s = e(a.read(&mut x)); let c = a.try_clone().unwrap(); c.set_nonblocking(false).unwrap(); b.write_all(b"z").unwrap(); format!("{r} {p} {s} {}", e(a.read(&mut x)))',
        JPAIR + 'a.setNonblocking(true).unwrap(); var x = room(4); var r = e(a.read(x)); var p = e(a.peek(x)); b.writeAll(lent("abc")).unwrap(); nap(50); var s = e(a.read(x)); var c = a.tryClone().unwrap(); c.setNonblocking(false).unwrap(); b.writeAll(lent("z")).unwrap(); var out = r + " " + p + " " + s + " " + e(a.read(x)); close(c);' + END)
    add(STREAM + "nodelay", "both ways", PAIR + '{ let _ = &mut b; let _ = &mut a; } let x = e(a.nodelay()); a.set_nodelay(true).unwrap(); format!("{x} {} {} {}", e(a.nodelay()), e(b.nodelay()), o(a.take_error()))',
        JPAIR + 'var x = e(a.nodelay()); a.setNodelay(true).unwrap(); var out = x + " " + e(a.nodelay()) + " " + e(b.nodelay()) + " " + o(a.takeError());' + END)
    for how in ("Read", "Write", "Both"):
        add(STREAM + "shutdown", how, PAIR + f'let s = e(a.shutdown(Shutdown::{how})); let w = e(a.write(b"x")); let r = {"String::new()" if how == "Write" else "e(a.read(&mut [0; 3]))"}; nap(30); let o2 = {"String::new()" if how == "Read" else "e(b.read(&mut [0; 3]))"}; format!("{{s}} {{w}} {{r}} {{o2}} {{}}", e(a.shutdown(Shutdown::{how})))',
            JPAIR + f'var s = e(a.shutdown(Shutdown.{how})); var w = e(a.write(lent("x"))); var r = {QUOTES if how == "Write" else "e(a.read(room(3)))"}; nap(30); var o2 = {QUOTES if how == "Read" else "e(b.read(room(3)))"}; var out = s + " " + w + " " + r + " " + o2 + " " + e(a.shutdown(Shutdown.{how}));' + END)
    # On Windows a shutdown here does not wake a thread that already reads, as it does on Unix and on the JVM: no case of that.
    add(STREAM + "shutdown", "of the other side ends a wait", PAIR + 'let c = a.try_clone().unwrap(); let t = std::thread::spawn(move || a.read(&mut [0; 3]).unwrap()); nap(60); drop(c); b.shutdown(Shutdown::Write).unwrap(); let n = t.join().unwrap(); n.to_string()',
        JPAIR + 'var c = a.tryClone().unwrap(); long[] n = {9}; var t = spawn(() -> n[0] = a.read(room(3)).unwrap()); nap(60); close(c); b.shutdown(Shutdown.Write).unwrap(); join(t); var out = String.valueOf(n[0]);' + END)
    add(STREAM + "try_clone", "keeps it open", PAIR + 'let mut c = a.try_clone().unwrap(); drop(a); c.write_all(b"ab").unwrap(); drop(c); let mut v = Vec::new(); b.read_to_end(&mut v).unwrap(); format!("{v:?}")',
        JPAIR + 'var c = a.tryClone().unwrap(); close(a); c.writeAll(lent("ab")).unwrap(); close(c); var v = new VecU8(); b.readToEnd(v).unwrap(); close(b); return v.toString();')
    add(STREAM + "try_clone", "reads while it writes", PAIR + 'let mut c = a.try_clone().unwrap(); let t = std::thread::spawn(move || { let mut v = vec![0u8; 3_000_000]; b.read_exact(&mut v).unwrap(); b.write_all(&v).unwrap(); v.iter().map(|&x| x as u64).sum::<u64>() }); '
        'let u = std::thread::spawn(move || { let mut v = Vec::new(); a.read_to_end(&mut v).unwrap(); v.len() }); let v: Vec<u8> = (0..3_000_000u32).map(|i| (i % 251) as u8).collect(); c.write_all(&v).unwrap(); format!("{} {}", t.join().unwrap(), u.join().unwrap())',
        JPAIR + 'var c = a.tryClone().unwrap(); long[] got = new long[2]; var t = spawn(() -> { var v = room(3_000_000); b.readExact(v).unwrap(); b.writeAll(v.shared()).unwrap(); close(b); for (byte x : v.data) got[0] += x & 255; }); '
        'var u = spawn(() -> { var v = new VecU8(); got[1] = a.readToEnd(v).unwrap(); }); var v = new byte[3_000_000]; for (int i = 0; i < v.length; i++) v[i] = (byte) (i % 251); c.writeAll(SliceU8.of(v)).unwrap(); join(t); join(u); close(a, c); return got[0] + " " + got[1];')
    add(STREAM + "connect", "lines through buffers", PAIR + 'let t = std::thread::spawn(move || { let mut w = BufWriter::new(a); for i in 0..5000 { writeln!(w, "line {i}").unwrap(); } }); let r = BufReader::new(&mut b); let (mut n, mut s) = (0, 0); for l in r.lines() { n += 1; s += l.unwrap().len(); } t.join().unwrap(); format!("{n} {s}")',
        JPAIR + 'var t = spawn(() -> { var w = new BufWriter<>(a); for (int i = 0; i < 5000; i++) w.writeAll(lent("line " + i + "\\n")).unwrap(); close(w); }); var r = new BufReader<>(b).lines(); int n = 0; long s = 0; for (var l = r.next(); l.isSome(); l = r.next()) { n++; s += l.unwrap().unwrap().len(); } join(t); close(r); return n + " " + s;')
    add("std::io::Read::read", "nothing asked", PAIR + 'let _ = &mut b; format!("{} {}", e(a.write(&[])), e(a.flush()))', JPAIR + 'var out = e(a.write(lent(""))) + " " + e(a.flush());' + END)

    # ---- listeners
    for text in ("1.2.3.4:0", "127.0.0.1", "192.0.2.1:8080"):       # below 1024 Linux asks for a right first
        for item, java in ((LISTENER, "TcpListener"), (UDP, "UdpSocket")):
            add(item + "bind", text, f'o({java}::bind("{text}"))', f'return o({java}.bind("{text}"));')
    for item, java in ((LISTENER, "TcpListener"), (UDP, "UdpSocket")):
        add(item + "bind", "twice", f'let a = {java}::bind("127.0.0.1:0").unwrap(); o({java}::bind(a.local_addr().unwrap()))', f'var a = {java}.bind("127.0.0.1:0").unwrap(); var out = o({java}.bind(a.localAddr().unwrap())); close(a); return out;')
        for text in ("127.0.0.1:0", "[::1]:0"):      # never all addresses: the firewall of Windows asks the user then
            add(item + "local_addr", text, f'let a = {java}::bind("{text}").unwrap().local_addr().unwrap(); format!("{{}} {{}}", a.ip(), a.port() > 0)', f'var a = {java}.bind("{text}").unwrap(); var at = a.localAddr().unwrap(); close(a); return at.ip() + " " + (at.port() > 0);')
        add(item + "try_clone", "the same address", f'let a = {java}::bind("127.0.0.1:0").unwrap(); let b = a.try_clone().unwrap(); let x = a.local_addr().unwrap(); drop(a); (b.local_addr().unwrap() == x).to_string()',
            f'var a = {java}.bind("127.0.0.1:0").unwrap(); var b = a.tryClone().unwrap(); var x = a.localAddr().unwrap(); close(a); var out = String.valueOf(b.localAddr().unwrap().eq(x)); close(b); return out;')
    # Whether the new stream waits too differs: it does on Linux alone.
    add(LISTENER + "set_nonblocking", "nobody there", 'let l = TcpListener::bind("127.0.0.1:0").unwrap(); l.set_nonblocking(true).unwrap(); let x = o(l.accept()); let s = TcpStream::connect(l.local_addr().unwrap()).unwrap(); nap(50); let mut t = l.accept().unwrap().0; t.set_read_timeout(ms(200)).unwrap(); let at = Instant::now(); let y = e(t.read(&mut [0; 2])); drop(s); format!("{x} {y} {}", at.elapsed() > Duration::from_millis(100))',
        'var l = TcpListener.bind("127.0.0.1:0").unwrap(); l.setNonblocking(true).unwrap(); var x = o(l.accept()); var s = TcpStream.connect(l.localAddr().unwrap()).unwrap(); nap(50); var t = l.accept().unwrap()._0(); t.setReadTimeout(ms(200)).unwrap(); long at = System.nanoTime(); var y = e(t.read(room(2))); var late = System.nanoTime() - at > 100_000_000; close(s, t, l); return x + " " + y + " " + late;')
    add(LISTENER + "incoming", "three", 'let l = TcpListener::bind("127.0.0.1:0").unwrap(); let at = l.local_addr().unwrap(); let t = std::thread::spawn(move || for i in 0..3u8 { TcpStream::connect(at).unwrap().write_all(&[i + 1]).unwrap(); }); let mut n = 0; for s in l.incoming().take(3) { let mut b = [0u8]; s.unwrap().read_exact(&mut b).unwrap(); n = n * 10 + b[0] as u32; } t.join().unwrap(); n.to_string()',
        'var l = TcpListener.bind("127.0.0.1:0").unwrap(); var at = l.localAddr().unwrap(); var t = spawn(() -> { for (int i = 0; i < 3; i++) { var s = TcpStream.connect(at).unwrap(); s.writeAll(SliceU8.of((byte) (i + 1))).unwrap(); close(s); } }); int n = 0; var all = l.incoming().take(3); '
        'for (var s = all.next(); s.isSome(); s = all.next()) { var b = room(1); s.unwrap().unwrap().readExact(b).unwrap(); n = n * 10 + b.data[0]; } join(t); close(l); return String.valueOf(n);')

    # ---- datagrams
    two, jtwo = "let (a, b) = (udp(), udp()); ", "var a = udp(); var b = udp(); "
    add(UDP + "send_to", "and back", two + 'let at = b.local_addr().unwrap(); let n = e(a.send_to(b"hello", at)); let m = e(a.send_to(b"", ("127.0.0.1", at.port()))); let mut x = [0u8; 8]; let (p, pf) = b.peek_from(&mut x).unwrap(); let (q, qf) = b.recv_from(&mut x).unwrap(); let r = e(b.recv(&mut x)); '
        'format!("{n} {m} {p} {q} {r} {x:?} {}", pf == qf && qf == a.local_addr().unwrap())',
        jtwo + 'var at = b.localAddr().unwrap(); var n = e(a.sendTo(lent("hello"), at)); var m = e(a.sendTo(lent(""), "127.0.0.1", at.port())); var x = room(8); var p = b.peekFrom(x).unwrap(); var q = b.recvFrom(x).unwrap(); var r = e(b.recv(x)); '
        'var out = n + " " + m + " " + p._0() + " " + q._0() + " " + r + " " + x + " " + (p._1().eq(q._1()) && q._1().eq(a.localAddr().unwrap()));' + END)
    add(UDP + "recv_from", "too small", two + 'a.send_to(b"hello", b.local_addr().unwrap()).unwrap(); a.send_to(b"xy", b.local_addr().unwrap()).unwrap(); let mut x = [0u8; 3]; let p = o(b.peek_from(&mut x)); let q = o(b.recv_from(&mut x)); let c = format!("{x:?}"); let r = e(b.recv(&mut x)); format!("{p} {q} {c} {r} {x:?}")',
        jtwo + 'a.sendTo(lent("hello"), b.localAddr().unwrap()).unwrap(); a.sendTo(lent("xy"), b.localAddr().unwrap()).unwrap(); var x = room(3); var p = o(b.peekFrom(x)); var q = o(b.recvFrom(x)); var c = x.toString(); var r = e(b.recv(x)); var out = p + " " + q + " " + c + " " + r + " " + x;' + END)
    add(UDP + "connect", "to its peer", two + 'let x = e(a.send(b"x")); let y = o(a.peer_addr()); a.connect(b.local_addr().unwrap()).unwrap(); let z = a.peer_addr().unwrap() == b.local_addr().unwrap(); b.connect(a.local_addr().unwrap()).unwrap(); let n = e(a.send(b"abc")); let mut r = [0u8; 4]; format!("{x} {y} {z} {n} {} {} {r:?}", e(b.peek(&mut r.clone())), e(b.recv(&mut [0; 4])))',
        jtwo + 'var x = e(a.send(lent("x"))); var y = o(a.peerAddr()); a.connect(b.localAddr().unwrap()).unwrap(); var z = a.peerAddr().unwrap().eq(b.localAddr().unwrap()); b.connect(a.localAddr().unwrap()).unwrap(); var n = e(a.send(lent("abc"))); var r = room(4); var out = x + " " + y + " " + z + " " + n + " " + e(b.peek(room(4))) + " " + e(b.recv(room(4))) + " " + r;' + END)
    add(UDP + "connect", "hears its peer alone", "let (a, b, c) = (udp(), udp(), udp()); " + 'a.connect(b.local_addr().unwrap()).unwrap(); let at = a.local_addr().unwrap(); c.send_to(b"no", at).unwrap(); b.send_to(b"yes", at).unwrap(); let n = e(a.recv(&mut [0; 9])); a.connect(c.local_addr().unwrap()).unwrap(); c.send_to(b"four", a.local_addr().unwrap()).unwrap(); format!("{n} {}", e(a.recv(&mut [0; 9])))',
        'var a = udp(); var b = udp(); var c = udp(); a.connect(b.localAddr().unwrap()).unwrap(); var at = a.localAddr().unwrap(); c.sendTo(lent("no"), at).unwrap(); b.sendTo(lent("yes"), at).unwrap(); var n = e(a.recv(room(9))); a.connect(c.localAddr().unwrap()).unwrap(); c.sendTo(lent("four"), a.localAddr().unwrap()).unwrap(); var out = n + " " + e(a.recv(room(9))); close(c);' + END)
    add(UDP + "connect", "nobody there", two + 'a.connect(b.local_addr().unwrap()).unwrap(); drop(b); a.set_read_timeout(ms(500)).unwrap(); a.send(b"x").unwrap(); nap(50); e(a.recv(&mut [0; 3]))', jtwo + 'a.connect(b.localAddr().unwrap()).unwrap(); close(b); a.setReadTimeout(ms(500)).unwrap(); a.send(lent("x")).unwrap(); nap(50); var out = e(a.recv(room(3))); close(a); return out;')
    add(UDP + "send_to", "too long", two + 'let v = vec![0u8; 65508]; let at = b.local_addr().unwrap(); format!("{}", e(a.send_to(&v, at)))', jtwo + 'var v = new byte[65508]; var at = b.localAddr().unwrap(); var out = e(a.sendTo(SliceU8.of(v), at));' + END)
    # macOS sends 9216 bytes at most, unless the program asks for more room, which Java does.
    for system in ("Windows", "Linux"):
        add(UDP + "send_to", f"{system} the longest", two + 'let v = vec![0u8; 65508]; let at = b.local_addr().unwrap(); format!("{} {}", e(a.send_to(&v, at)), e(a.send_to(&v[1..], at)))', jtwo + 'var v = new byte[65508]; var at = b.localAddr().unwrap(); var out = e(a.sendTo(SliceU8.of(v), at)) + " " + e(a.sendTo(new SliceU8(v, 1, 65507), at));' + END)
    for text in ("127.0.0.1:0", "0.0.0.0:9", "nothing", "[::1]:9"):
        add(UDP + "send_to", f"to {text}", f'e(udp().send_to(b"x", "{text}"))', f'var a = udp(); var out = e(a.sendTo(lent("x"), "{text}")); close(a); return out;')
    # A port of 0, and an address of the other version.
    for at in ("127.0.0.1:0", "[::1]:0"):
        for to in ("127.0.0.1:0", "127.0.0.1:9", "[::1]:0", "[::1]:9", "0.0.0.0:9", "[::]:9"):
            if to.split("]:")[-1].endswith("0") and to.startswith("[") == at.startswith("["):       # Java connects to no port 0
                add(UDP + "send_to", f"{at} to {to}", f'let a = UdpSocket::bind("{at}").unwrap(); e(a.send_to(b"x", "{to}"))', f'var a = UdpSocket.bind("{at}").unwrap(); var out = e(a.sendTo(lent("x"), "{to}")); close(a); return out;')
                continue
            add(UDP + "connect", f"{at} to {to}", f'let a = UdpSocket::bind("{at}").unwrap(); let x = e(a.send_to(b"x", "{to}")); let y = e(a.connect("{to}")); format!("{{x}} {{y}} {{}}", o(a.peer_addr()))',
                f'var a = UdpSocket.bind("{at}").unwrap(); var x = e(a.sendTo(lent("x"), "{to}")); var y = e(a.connect("{to}")); var out = x + " " + y + " " + o(a.peerAddr()); close(a); return out;')
    add(UDP + "join_multicast_v6", "in and out", 'let a = UdpSocket::bind("[::1]:0").unwrap(); let b = udp(); let g = "ff02::1234".parse().unwrap(); let f = Ipv4Addr::new(239, 1, 2, 3); let mut s = String::new(); for r in [a.leave_multicast_v6(&g, 1), a.join_multicast_v6(&g, 1), a.join_multicast_v6(&g, 1), a.leave_multicast_v6(&g, 1), a.join_multicast_v6(&g, 9999), '
        'a.join_multicast_v6(&Ipv6Addr::LOCALHOST, 1), b.join_multicast_v6(&g, 1), b.leave_multicast_v6(&g, 1)] { s += &e(r); } s',
        'var a = UdpSocket.bind("[::1]:0").unwrap(); var b = udp(); var g = Ipv6Addr.fromStr("ff02::1234").unwrap(); var f = new Ipv4Addr((byte) 239, (byte) 1, (byte) 2, (byte) 3); var s = e(a.leaveMulticastV6(g, 1)) + e(a.joinMulticastV6(g, 1)) + e(a.joinMulticastV6(g, 1)) + e(a.leaveMulticastV6(g, 1)) + e(a.joinMulticastV6(g, 9999)) '
        '+ e(a.joinMulticastV6(Ipv6Addr.LOCALHOST, 1)) + e(b.joinMulticastV6(g, 1)) + e(b.leaveMulticastV6(g, 1)); close(a, b); return s;')
    add(UDP + "join_multicast_v6", "Windows in and out, a group of version 4 too", 'let a = UdpSocket::bind("[::1]:0").unwrap(); let b = udp(); let g = "ff02::1234".parse().unwrap(); let f = Ipv4Addr::new(239, 1, 2, 3); let mut s = String::new(); for r in [a.leave_multicast_v6(&g, 1), a.join_multicast_v6(&g, 1), a.join_multicast_v6(&g, 1), a.leave_multicast_v6(&g, 1), a.join_multicast_v6(&g, 9999), '
        'a.join_multicast_v6(&Ipv6Addr::LOCALHOST, 1), a.join_multicast_v4(&f, &Ipv4Addr::LOCALHOST), a.leave_multicast_v4(&f, &Ipv4Addr::LOCALHOST), b.join_multicast_v6(&g, 1), b.leave_multicast_v6(&g, 1)] { s += &e(r); } s',
        'var a = UdpSocket.bind("[::1]:0").unwrap(); var b = udp(); var g = Ipv6Addr.fromStr("ff02::1234").unwrap(); var f = new Ipv4Addr((byte) 239, (byte) 1, (byte) 2, (byte) 3); var s = e(a.leaveMulticastV6(g, 1)) + e(a.joinMulticastV6(g, 1)) + e(a.joinMulticastV6(g, 1)) + e(a.leaveMulticastV6(g, 1)) + e(a.joinMulticastV6(g, 9999)) '
        '+ e(a.joinMulticastV6(Ipv6Addr.LOCALHOST, 1)) + e(a.joinMulticastV4(f, Ipv4Addr.LOCALHOST)) + e(a.leaveMulticastV4(f, Ipv4Addr.LOCALHOST)) + e(b.joinMulticastV6(g, 1)) + e(b.leaveMulticastV6(g, 1)); close(a, b); return s;')
    add(UDP + "multicast_loop_v6", "of version 6", 'let a = UdpSocket::bind("[::1]:0").unwrap(); let mut s = e(a.broadcast()) + &e(a.multicast_loop_v6()); s += &(e(a.set_broadcast(true)) + &e(a.set_multicast_loop_v6(false))); s + &e(a.broadcast()) + &e(a.multicast_loop_v6())',
        'var a = UdpSocket.bind("[::1]:0").unwrap(); var s = e(a.broadcast()) + e(a.multicastLoopV6()); s += e(a.setBroadcast(true)) + e(a.setMulticastLoopV6(false)); s += e(a.broadcast()) + e(a.multicastLoopV6()); close(a); return s;')
    add(UDP + "set_nonblocking", "nothing there", 'let a = udp(); a.set_nonblocking(true).unwrap(); let x = o(a.recv_from(&mut [0; 3])); a.set_nonblocking(false).unwrap(); a.set_read_timeout(ms(20)).unwrap(); format!("{x} {}", o(a.peek(&mut [0; 3])))',
        'var a = udp(); a.setNonblocking(true).unwrap(); var x = o(a.recvFrom(room(3))); a.setNonblocking(false).unwrap(); a.setReadTimeout(ms(20)).unwrap(); var out = x + " " + o(a.peek(room(3))); close(a); return out;')
    for text in ("127.0.0.1:0", "[::1]:0"):
        # Unix has the options of version 4 for a socket of version 6 too, which Java refuses.
        add(UDP + "broadcast", f"{'Windows ' if '::' in text else ''}the options of {text}", f'let a = UdpSocket::bind("{text}").unwrap(); let mut s = format!("{{}} {{}} {{}} {{}}", e(a.broadcast()), e(a.multicast_loop_v4()), e(a.multicast_loop_v6()), e(a.multicast_ttl_v4())); '
            's += &format!(" {} {} {} {} {}", e(a.set_broadcast(true)), e(a.set_multicast_loop_v4(false)), e(a.set_multicast_loop_v6(false)), e(a.set_multicast_ttl_v4(7)), e(a.set_multicast_ttl_v4(256))); s + &format!(" {} {} {} {}", e(a.broadcast()), e(a.multicast_loop_v4()), e(a.multicast_loop_v6()), e(a.multicast_ttl_v4()))',
            f'var a = UdpSocket.bind("{text}").unwrap(); var s = e(a.broadcast()) + " " + e(a.multicastLoopV4()) + " " + e(a.multicastLoopV6()) + " " + e(a.multicastTtlV4()); '
            's += " " + e(a.setBroadcast(true)) + " " + e(a.setMulticastLoopV4(false)) + " " + e(a.setMulticastLoopV6(false)) + " " + e(a.setMulticastTtlV4(7)) + " " + e(a.setMulticastTtlV4(256)); s += " " + e(a.broadcast()) + " " + e(a.multicastLoopV4()) + " " + e(a.multicastLoopV6()) + " " + e(a.multicastTtlV4()); close(a); return s;')
    add(UDP + "join_multicast_v4", "in and out", 'let a = UdpSocket::bind("127.0.0.1:0").unwrap(); let (g, i) = (Ipv4Addr::new(239, 1, 2, 3), Ipv4Addr::LOCALHOST); let mut s = String::new(); for r in [a.leave_multicast_v4(&g, &i), a.join_multicast_v4(&g, &i), a.join_multicast_v4(&g, &i), a.leave_multicast_v4(&g, &i), a.leave_multicast_v4(&g, &i), a.join_multicast_v4(&i, &i), '
        'a.join_multicast_v4(&g, &Ipv4Addr::new(1, 2, 3, 4)), a.join_multicast_v6(&Ipv6Addr::LOCALHOST, 0)] { s += &e(r); } s',
        'var a = UdpSocket.bind("127.0.0.1:0").unwrap(); var g = new Ipv4Addr((byte) 239, (byte) 1, (byte) 2, (byte) 3); var i = Ipv4Addr.LOCALHOST; var s = e(a.leaveMulticastV4(g, i)) + e(a.joinMulticastV4(g, i)) + e(a.joinMulticastV4(g, i)) + e(a.leaveMulticastV4(g, i)) + e(a.leaveMulticastV4(g, i)) + e(a.joinMulticastV4(i, i)) '
        '+ e(a.joinMulticastV4(g, new Ipv4Addr((byte) 1, (byte) 2, (byte) 3, (byte) 4))) + e(a.joinMulticastV6(Ipv6Addr.LOCALHOST, 0)); close(a); return s;')
    return found


QUOTES = '""'
