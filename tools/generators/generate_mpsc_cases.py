"""The test cases of std::sync::mpsc: (Rust item, label, Rust code, Java code). tools/generators/generate_mpsc.py uses them.

A channel that a case leaves open in Java is harmless: no thread waits on it.
"""

CLONE, EQ, FROM, INTO = ("core::clone::Clone::clone", "core::cmp::PartialEq::eq", "core::convert::From::from",
                         "core::iter::IntoIterator::into_iter")
DROP = "core::ops::Drop::drop"
PAIR = "let (s, r) = channel::<i32>(); "
JPAIR = "var c = Mpsc.<Integer>channel(); var s = c._0(); var r = c._1(); "


def bound(size):
    return f"let (s, r) = sync_channel::<i32>({size}); "


def jbound(size):
    return f"var c = Mpsc.<Integer>syncChannel({size}); var s = c._0(); var r = c._1(); "


# Four threads send 500 values each; every thread's values come in its order.
RUST_FOUR = "for t in 0..4 { let s = s.clone(); std::thread::spawn(move || for i in 0..500 { s.send(t * 1000 + i).unwrap(); }); } drop(s); ordered(%s)"
JAVA_FOUR = ("for (int t = 0; t < 4; t++) { int from = t * 1000; var mine = s.clone(); new Thread(() -> { "
             "for (int i = 0; i < 500; i++) mine.send(from + i).unwrap(); Mem.drop(mine); }).start(); } Mem.drop(s); return ordered(%s);")
# A send that waits gets its value back when the receiver goes.
RUST_GOES = "let t = std::thread::spawn(move || s.send(2).unwrap_err().0); std::thread::sleep(Duration::from_millis(20)); drop(r); t.join().unwrap().to_string()"
JAVA_GOES = ("int[] back = {0}; var t = new Thread(() -> back[0] = s.send(2).unwrapErr()._0()); t.start(); pause(20); Mem.drop(r); joined(t); "
             "return String.valueOf(back[0]);")

CASES = (
    ("channel", "in order", PAIR + "for i in 0..5 { s.send(i).unwrap(); } drop(s); let v: Vec<i32> = r.iter().collect(); format!(\"{:?} {:?}\", v, r.recv())",
     JPAIR + "for (int i = 0; i < 5; i++) s.send(i).unwrap(); Mem.drop(s); var v = all(r.iter()); return v + \" \" + e(r.recv());"),
    ("channel", "four threads", PAIR + RUST_FOUR % "r.iter()", JPAIR + JAVA_FOUR % "r.iter()"),
    ("sync_channel", "four threads", bound(2) + RUST_FOUR % "r.into_iter()", jbound(2) + JAVA_FOUR % "r.intoIter()"),
    ("sync_channel", "bound 0 four threads", bound(0) + RUST_FOUR % "r.into_iter()", jbound(0) + JAVA_FOUR % "r.intoIter()"),
    ("sync_channel", "too large", "let _ = sync_channel::<i32>(usize::MAX); String::new()", "Mpsc.<Integer>syncChannel(-1); return \"\";"),
    ("Sender::send", "receiver gone",
     PAIR + "let a = s.send(1).is_ok(); drop(r); let e = s.send(2).unwrap_err(); format!(\"{} {} {} {}\", a, e.0, e, e == SendError(2))",
     JPAIR + "var a = s.send(1).isOk(); Mem.drop(r); var e = s.send(2).unwrapErr(); return a + \" \" + e._0() + \" \" + e + \" \" + e.eq(new SendError<>(2));"),
    ("SyncSender::send", "waits for room",
     bound(1) + "s.send(1).unwrap(); let t = std::thread::spawn(move || { s.send(2).unwrap(); s.send(3).is_ok() }); std::thread::sleep(Duration::from_millis(5)); "
     "let v: Vec<i32> = (0..3).map(|_| r.recv().unwrap()).collect(); format!(\"{:?} {}\", v, t.join().unwrap())",
     jbound(1) + "s.send(1).unwrap(); boolean[] ok = {false}; var t = new Thread(() -> { s.send(2).unwrap(); ok[0] = s.send(3).isOk(); }); t.start(); pause(5); "
     "var v = all(r.iter().take(3)); joined(t); return v + \" \" + ok[0];"),
    ("SyncSender::send", "receiver goes while it waits", bound(1) + "s.send(1).unwrap(); " + RUST_GOES, jbound(1) + "s.send(1).unwrap(); " + JAVA_GOES),
    ("SyncSender::send", "bound 0 receiver goes", bound(0) + RUST_GOES, jbound(0) + JAVA_GOES),
    ("SyncSender::send", "bound 0 ends when received",
     bound(0) + "let n = std::sync::Arc::new(AtomicI32::new(0)); let m = n.clone(); let t = std::thread::spawn(move || { s.send(2).unwrap(); m.store(1, SeqCst); }); "
     "std::thread::sleep(Duration::from_millis(20)); let a = n.load(SeqCst); let v = r.recv().unwrap(); t.join().unwrap(); format!(\"{} {} {}\", a, v, n.load(SeqCst))",
     jbound(0) + "var n = new java.util.concurrent.atomic.AtomicInteger(); var t = new Thread(() -> { s.send(2).unwrap(); n.set(1); }); t.start(); pause(20); "
     "int a = n.get(); int v = r.recv().unwrap(); joined(t); return a + \" \" + v + \" \" + n.get();"),
    ("SyncSender::try_send", "full and gone",
     bound(2) + "let a = s.try_send(1).is_ok() && s.try_send(2).is_ok(); let f = s.try_send(3).unwrap_err(); r.recv().unwrap(); let b = s.try_send(4).is_ok(); "
     "let v: Vec<i32> = r.try_iter().collect(); drop(r); let g = s.try_send(5).unwrap_err(); "
     "format!(\"{} {} {} {:?} {} {} {} {}\", a, f, b, v, g, f == f, f == g, f == TrySendError::Full(3))",
     jbound(2) + "var a = s.trySend(1).isOk() && s.trySend(2).isOk(); var f = s.trySend(3).unwrapErr(); r.recv().unwrap(); var b = s.trySend(4).isOk(); "
     "var v = all(r.tryIter()); Mem.drop(r); var g = s.trySend(5).unwrapErr(); "
     "return a + \" \" + f + \" \" + b + \" \" + v + \" \" + g + \" \" + f.eq(f) + \" \" + f.eq(g) + \" \" + (f.isFull() && f.value() == 3);"),
    ("SyncSender::try_send", "bound 0",
     bound(0) + "let a = s.try_send(1).unwrap_err().to_string(); let t = std::thread::spawn(move || r.recv().unwrap()); "
     "while s.try_send(7).is_err() { std::thread::yield_now(); } format!(\"{} {}\", a, t.join().unwrap())",
     jbound(0) + "var a = s.trySend(1).unwrapErr().toString(); int[] got = {0}; var t = new Thread(() -> got[0] = r.recv().unwrap()); t.start(); "
     "while (s.trySend(7).isErr()) Thread.yield(); joined(t); return a + \" \" + got[0];"),
    ("Receiver::try_recv", "empty, value, closed",
     PAIR + "let a = r.try_recv(); s.send(1).unwrap(); let t = s.clone(); drop(s); let b = r.try_recv(); let c = r.try_recv(); t.send(2).unwrap(); drop(t); "
     "let d = r.try_recv(); let e = r.try_recv(); format!(\"{:?} {:?} {:?} {:?} {:?} {} {}\", a, b, c, d, e, a.unwrap_err(), e.unwrap_err())",
     JPAIR + "var v = r.tryRecv(); s.send(1).unwrap(); var t = s.clone(); Mem.drop(s); var w = r.tryRecv(); var x = r.tryRecv(); t.send(2).unwrap(); Mem.drop(t); "
     "var y = r.tryRecv(); var z = r.tryRecv(); return e(v) + \" \" + e(w) + \" \" + e(x) + \" \" + e(y) + \" \" + e(z) + \" \" + v.unwrapErr() + \" \" + z.unwrapErr();"),
    ("Receiver::recv", "waits",
     PAIR + "std::thread::spawn(move || { std::thread::sleep(Duration::from_millis(5)); s.send(7).unwrap(); }); let a = r.recv(); let b = r.recv(); "
     "format!(\"{:?} {:?} {}\", a, b, b.unwrap_err())",
     JPAIR + "new Thread(() -> { pause(5); s.send(7).unwrap(); Mem.drop(s); }).start(); var a = r.recv(); var b = r.recv(); "
     "return e(a) + \" \" + e(b) + \" \" + b.unwrapErr();"),
    ("Receiver::recv", "interrupted", "\"Ok(7) Ok(8) true\".to_string()",
     JPAIR + "Thread.currentThread().interrupt(); new Thread(() -> { pause(5); s.send(7).unwrap(); pause(5); s.send(8).unwrap(); }).start(); "
     "return e(r.recv()) + \" \" + e(r.recvTimeout(Duration.fromSecs(60))) + \" \" + Thread.interrupted();"),
    ("Receiver::recv_timeout", "each result",
     PAIR + "let a = r.recv_timeout(Duration::from_millis(3)); s.send(1).unwrap(); let b = r.recv_timeout(Duration::ZERO); let c = r.recv_timeout(Duration::ZERO); "
     "s.send(2).unwrap(); drop(s); let d = r.recv_timeout(Duration::MAX); let e = r.recv_timeout(Duration::MAX); "
     "format!(\"{:?} {:?} {:?} {:?} {:?} {} {}\", a, b, c, d, e, a.unwrap_err(), e.unwrap_err())",
     JPAIR + "var v = r.recvTimeout(Duration.fromMillis(3)); s.send(1).unwrap(); var w = r.recvTimeout(Duration.ZERO); var x = r.recvTimeout(Duration.ZERO); "
     "s.send(2).unwrap(); Mem.drop(s); var y = r.recvTimeout(Duration.MAX); var z = r.recvTimeout(Duration.MAX); "
     "return e(v) + \" \" + e(w) + \" \" + e(x) + \" \" + e(y) + \" \" + e(z) + \" \" + v.unwrapErr() + \" \" + z.unwrapErr();"),
    ("Receiver::recv_timeout", "a value comes, then the end",
     PAIR + "std::thread::spawn(move || { std::thread::sleep(Duration::from_millis(5)); s.send(7).unwrap(); std::thread::sleep(Duration::from_millis(5)); }); "
     "let a = r.recv_timeout(Duration::from_secs(60)); let b = r.recv_timeout(Duration::from_secs(60)); format!(\"{:?} {:?}\", a, b)",
     JPAIR + "new Thread(() -> { pause(5); s.send(7).unwrap(); pause(5); Mem.drop(s); }).start(); "
     "return e(r.recvTimeout(Duration.fromSecs(60))) + \" \" + e(r.recvTimeout(Duration.fromSecs(60)));"),
    ("Receiver::iter", "in parts",
     PAIR + "for i in 0..4 { s.send(i).unwrap(); } let a = r.iter().next(); let b: Vec<i32> = r.iter().take(2).collect(); drop(s); "
     "let c: Vec<i32> = r.iter().collect(); format!(\"{:?} {:?} {:?}\", a, b, c)",
     JPAIR + "for (int i = 0; i < 4; i++) s.send(i).unwrap(); var v = r.iter().next(); var w = all(r.iter().take(2)); Mem.drop(s); return d(v) + \" \" + w + \" \" + all(r.iter());"),
    ("Receiver::try_iter", "sender is there",
     PAIR + "let a = r.try_iter().count(); s.send(3).unwrap(); s.send(4).unwrap(); let b: Vec<i32> = r.try_iter().map(|v| v * 2).collect(); format!(\"{} {:?}\", a, b)",
     JPAIR + "var a = r.tryIter().count(); s.send(3).unwrap(); s.send(4).unwrap(); return a + \" \" + all(r.tryIter().map(v -> v * 2));"),
    (INTO, "Receiver", PAIR + "for i in 0..4 { s.send(i).unwrap(); } drop(s); let v: Vec<i32> = r.into_iter().skip(1).collect(); format!(\"{:?}\", v)",
     JPAIR + "for (int i = 0; i < 4; i++) s.send(i).unwrap(); Mem.drop(s); return all(r.intoIter().skip(1));"),
    (INTO, "Receiver used when taken", "panic!()", JPAIR + "r.intoIter(); r.tryRecv(); return \"\";"),
    (FROM, "errors of mpsc",
     "let a: TrySendError<i32> = SendError(3).into(); format!(\"{} {:?} {:?}\", a, TryRecvError::from(RecvError), RecvTimeoutError::from(RecvError))",
     "var a = TrySendError.from(new SendError<>(3)); return a + \" \" + TryRecvError.from(RecvError.INSTANCE).name() + \" \" + RecvTimeoutError.from(RecvError.INSTANCE).name();"),
    (EQ, "errors of mpsc",
     "let (a, b) = (SendError(f64::NAN), SendError(1.0)); format!(\"{} {} {} {} {}\", a == a, b == b, RecvError == RecvError, "
     "TryRecvError::Empty == TryRecvError::Disconnected, TrySendError::Full(0.0) == TrySendError::Full(-0.0))",
     "var a = new SendError<>(Double.NaN); var b = new SendError<>(1.0); return a.eq(a) + \" \" + b.eq(b) + \" \" + RecvError.INSTANCE.eq(RecvError.INSTANCE) + \" \" "
     "+ TryRecvError.Empty.eq(TryRecvError.Disconnected) + \" \" + new TrySendError.Full<>(0.0).eq(new TrySendError.Full<>(-0.0));"),
    (EQ, "Rc of a TrySendError",
     "let a = Rc::new(TrySendError::Full(f64::NAN)); let b = Rc::new(TrySendError::Full(0.0)); format!(\"{} {}\", a == a.clone(), b == Rc::new(TrySendError::Full(-0.0)))",
     "TrySendError<Double> x = new TrySendError.Full<>(Double.NaN), y = new TrySendError.Full<>(0.0), z = new TrySendError.Full<>(-0.0); "
     "var a = new Rc<>(x); return a.eq(a.clone()) + \" \" + new Rc<>(y).eq(new Rc<>(z));"),
    (CLONE, "SendError", "let a = SendError(vec![1]); let mut b = a.clone(); b.0.push(2); format!(\"{} {}\", a.0.len(), b.0.len())",
     "var v = new VecI32(); v.push(1); var a = new SendError<>(v); var b = a.clone(); b._0().push(2); return a._0().len() + \" \" + b._0().len();"),
    (CLONE, "Rc of a TrySendError",
     "let mut a = Rc::new(TrySendError::Full(vec![1])); let b = a.clone(); if let TrySendError::Full(v) = Rc::make_mut(&mut a) { v.push(2); } "
     "let len = |e: &TrySendError<Vec<i32>>| match e { TrySendError::Full(v) | TrySendError::Disconnected(v) => v.len() }; format!(\"{} {}\", len(&a), len(&b))",
     "var v = new VecI32(); v.push(1); TrySendError<VecI32> full = new TrySendError.Full<>(v); var a = new Rc<>(full); var b = a.clone(); "
     "Rc.makeMut(a).get().value().push(2); return a.asRef().value().len() + \" \" + b.asRef().value().len();"),
    (DROP, "Receiver with Rc values",
     "let a = Rc::new(1); let (s, r) = channel(); s.send(a.clone()).unwrap(); s.send(a.clone()).unwrap(); let x = r.recv().unwrap(); let n = Rc::strong_count(&a); "
     "drop(r); let m = Rc::strong_count(&a); drop(x); let e = s.send(a.clone()); let k = Rc::strong_count(&a); drop(e); format!(\"{} {} {} {}\", n, m, k, Rc::strong_count(&a))",
     "var a = new Rc<>(1); var c = Mpsc.<Rc<Integer>>channel(); c._0().send(a.clone()).unwrap(); c._0().send(a.clone()).unwrap(); var x = c._1().recv().unwrap(); "
     "var n = Rc.strongCount(a); Mem.drop(c._1()); var m = Rc.strongCount(a); Mem.drop(x); var e = c._0().send(a.clone()); var k = Rc.strongCount(a); Mem.drop(e); "
     "return n + \" \" + m + \" \" + k + \" \" + Rc.strongCount(a);"),
    (DROP, "ends of a channel inside values",
     PAIR + "let t = s.clone(); drop((s, 1)); let a = r.try_recv(); drop(r.into_iter()); format!(\"{:?} {}\", a, t.send(1).is_err())",
     JPAIR + "var t = s.clone(); Mem.drop(new Tuple2<>(s, 1)); var a = r.tryRecv(); Mem.drop(r.intoIter()); return e(a) + \" \" + t.send(1).isErr();"),
    (DROP, "Sender used when dropped", "panic!()", JPAIR + "Mem.drop(s); s.send(1); return \"\";"),
)
RUST_PRELUDE = """use std::{rc::Rc, time::Duration, sync::atomic::{AtomicI32, Ordering::SeqCst}};
use std::sync::mpsc::{channel, sync_channel, RecvError, RecvTimeoutError, SendError, TryRecvError, TrySendError};

/// How many values came, and whether each thread's came in its order.
fn ordered(values: impl Iterator<Item = i32>) -> String {
    let (mut next, mut count, mut ok) = ([0; 4], 0, true);
    for value in values {
        let thread = (value / 1000) as usize;
        ok &= value % 1000 == next[thread];
        next[thread] += 1;
        count += 1;
    }
    format!("{} {}", count, ok)
}

"""
HELPERS = """
    private static void joined(Thread thread) {
        try {
            thread.join();
        } catch (InterruptedException interrupted) {
            throw new AssertionError(interrupted);
        }
    }

    /** Rust's Debug text of a result whose error has no value. */
    private static String e(Result<?, ?> result) {
        if (result.isOk()) return "Ok(" + result.unwrap() + ")";
        return "Err(" + (result.unwrapErr() == RecvError.INSTANCE ? "RecvError" : ((Enum<?>) result.unwrapErr()).name()) + ")";
    }

    private static <I extends Iterator<Integer, I>> String all(I items) {
        var found = new java.util.ArrayList<Integer>();
        for (var item = items.next(); item.isSome(); item = items.next()) found.add(item.unwrap());
        return found.toString();
    }

    /** How many values came, and whether each thread's came in its order. */
    private static <I extends Iterator<Integer, I>> String ordered(I items) {
        int[] next = new int[4];
        int count = 0;
        boolean ok = true;
        for (var item = items.next(); item.isSome(); item = items.next()) {
            ok &= item.unwrap() % 1000 == next[item.unwrap() / 1000]++;
            count++;
        }
        return count + " " + ok;
    }
"""
