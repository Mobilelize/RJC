package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Where Rust ends a handle by itself and a count could show it, the build fails; where nothing shows it, it does not. */
class CountedHandlesTest {
    @TempDir Path directory;

    private void translate(String body) throws IOException {
        var source = directory.resolve("Handles.java");
        Files.writeString(source, """
                import dev.rjc.rust.alloc.boxed.Box;
                import dev.rjc.rust.std.sync.Mutex;
                import dev.rjc.rust.std.sync.MutexGuard;
                import dev.rjc.rust.std.sync.OnceLock;
                import dev.rjc.rust.std.sync.PoisonError;
                import dev.rjc.rust.std.sync.RwLock;
                import dev.rjc.rust.std.sync.RwLockReadGuard;
                import dev.rjc.rust.std.sync.RwLockWriteGuard;
                import dev.rjc.rust.core.task.Poll;
                import dev.rjc.rust.alloc.rc.Rc;
                import dev.rjc.rust.alloc.rc.RcWeak;
                import dev.rjc.rust.alloc.vec.VecI32;
                import dev.rjc.rust.core.cell.Cell;
                import dev.rjc.rust.core.cell.LazyCell;
                import dev.rjc.rust.core.cell.OnceCell;
                import dev.rjc.rust.core.cell.BorrowError;
                import dev.rjc.rust.core.cell.Ref;
                import dev.rjc.rust.core.cell.RefCell;
                import dev.rjc.rust.core.cell.RefMut;
                import dev.rjc.rust.core.mem.Mem;
                import dev.rjc.rust.core.option.Option;
                import dev.rjc.rust.core.result.Result;
                import dev.rjc.rust.primitive.Tuple0;
                import dev.rjc.rust.alloc.vec.VecU8;
                import dev.rjc.rust.std.fs.File;
                import dev.rjc.rust.std.net.TcpListener;
                import dev.rjc.rust.std.process.Child;
                import dev.rjc.rust.std.process.ChildStdin;
                import dev.rjc.rust.std.process.Command;
                import dev.rjc.rust.std.net.TcpStream;
                import dev.rjc.rust.std.net.UdpSocket;
                import dev.rjc.rust.std.io.BufReader;
                import dev.rjc.rust.std.io.BufWriter;
                import dev.rjc.rust.std.io.LineWriter;
                public final class Handles {
                    private Handles() {}
                    public static long run(int x) {
                        Rc<Integer> a = new Rc<>(x);
                        %s
                    }
                    private static int helper(Rc<Integer> held, int x) {
                        Rc<Integer> more = held.clone();
                        int value = more.get() + x;
                        Mem.drop(more);
                        return value;
                    }
                    private static int read(RefCell<Integer> one, RefCell<Integer> two) {
                        Ref<Integer> first = one.borrow();
                        Ref<Integer> second = two.borrow();
                        int value = first.get() + second.get();
                        Mem.drop(second);
                        Mem.drop(first);
                        return value;
                    }
                    private static void write(RefCell<Integer> cell) { cell.getMut().set(1); }
                }
                """.formatted(body));
        RustKernelEmitter.translate(source, true, List.of());
    }

    private void refused(String reason, String body) {
        var failure = assertThrows(UnsupportedJava.class, () -> translate(body), body);
        assertTrue(failure.getMessage().contains(reason), failure.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "if (x > 0) { Rc<Integer> b = a.clone(); } return Rc.strongCount(a);",
            "if (x > 0) { Rc<Integer> b = a.clone(); if (x > 1) Mem.drop(b); } return Rc.strongCount(a);",
            "for (int i = 0; i < x; i++) { Rc<Integer> b = a.clone(); if (i == 2) continue; Mem.drop(b); } return Rc.strongCount(a);",
            "for (int i = 0; i < x; i++) { Option<RcWeak<Integer>> b = Option.some(Rc.downgrade(a)); if (b.isSome() && i > 1) Mem.drop(b); } return Rc.weakCount(a);",
            "int[] n = {x}; Cell<Integer> c = new Cell<>(1); c.update(v -> { Rc<Integer> b = a.clone(); return b.get(); }); return Rc.strongCount(a);",
    })
    void aHandleThatItsBlockEnds(String body) {
        refused("at the end of this block", body);
    }

    @Test void aHandleUsedOnce() {
        refused("ends at once", "return Rc.strongCount(a.clone());");
        refused("ends at once", "a.clone(); return Rc.strongCount(a);");
        refused("ends at once", "RcWeak<Integer> w = Rc.downgrade(a); return w.upgrade().isSome() ? 1 : 0;");
    }

    @Test void aHandleThatIsWrittenOver() {
        refused("the handle that was there before", "Rc<Integer> b = a.clone(); b = new Rc<>(1); return Rc.strongCount(a);");
        assertDoesNotThrow(() -> translate("Rc<Integer> b = a.clone(); Mem.drop(b); b = new Rc<>(1); return Rc.strongCount(a) + b.get();"));
    }

    @Test void aLibraryFunctionThatMayEndAHandle() {
        refused("map may end a handle", "return Option.some(a.clone()).map(b -> b.get()).unwrapOr(1) + Rc.strongCount(a);");
        refused("set may end a handle", "Cell<Rc<Integer>> c = new Cell<>(a.clone()); c.set(a.clone()); return Rc.strongCount(a);");
    }

    @Test void theWeakOfNewCyclicIsLent() {
        refused("lent to this lambda", "OnceCell<RcWeak<Integer>> k = new OnceCell<>(); Rc<Integer> b = Rc.newCyclic(w -> {"
                + " Result<Tuple0, RcWeak<Integer>> r = k.set(w); Mem.drop(r); return 1; }); return Rc.weakCount(b);");
    }

    @Test void theValueIsLentToOneReader() {
        refused("only reads it", "Rc<VecI32> v = new Rc<>(new VecI32()); v.asRef().push(1); return 1;");
        refused("only reads it", "return a.asRef() + 1;");
    }

    @Test void aBorrowOfARefCellThatEndsUnseen() {
        String cell = "RefCell<Integer> c = new RefCell<>(x); ";
        refused("at the end of this block", cell + "if (x > 0) { Ref<Integer> r = c.borrow(); } return 1;");
        refused("at the end of this block", cell + "for (int i = 0; i < x; i++) { RefMut<Integer> m = c.borrowMut(); m.set(i); } return 1;");
        refused("at the end of this block", cell + "for (int i = 0; i < x; i++) { Result<Ref<Integer>, BorrowError> r = c.tryBorrow(); if (r.isOk()) continue; Mem.drop(r); } return 1;");
        refused("ends at once", cell + "return c.borrow().get();");
        refused("the handle that was there before", cell + "RefMut<Integer> m = c.borrowMut(); m = c.borrowMut(); return m.get();");
        refused("only reads it", "Rc<RefCell<Integer>> c = new Rc<>(new RefCell<>(x)); write(c.asRef()); return 1;");
    }

    @Test void aBorrowThatIsEnded() {
        String cell = "RefCell<Integer> c = new RefCell<>(x); ";
        assertDoesNotThrow(() -> translate(cell + "for (int i = 0; i < x; i++) { RefMut<Integer> m = c.borrowMut(); m.set(m.get() + i); Mem.drop(m); } return c.intoInner();"));
        assertDoesNotThrow(() -> translate(cell + "if (x > 1) { Result<Ref<Integer>, BorrowError> r = c.tryBorrow(); if (r.isOk()) { Ref<Integer> g = r.unwrap(); Mem.drop(g); } } return 1;"));
        assertDoesNotThrow(() -> translate(cell + "write(c); Ref<Integer> r = c.borrow(); return read(c, c) + r.get();"));
        // A borrow does not make the rules of the counts apply: no count is read here.
        assertDoesNotThrow(() -> translate(cell + "if (x > 0) { Rc<Integer> b = a.clone(); } Ref<Integer> r = c.borrow(); return r.get();"));
    }

    @Test void aHandleInABoxOrAPoll() {
        refused("at the end of this block", "if (x > 0) { Box<Rc<Integer>> b = new Box<>(a.clone()); } return Rc.strongCount(a);");
        refused("set may end a handle", "Box<Rc<Integer>> b = new Box<>(a.clone()); b.set(new Rc<>(2)); return Rc.strongCount(a);");
        refused("only reads it", "Box<VecI32> b = new Box<>(new VecI32()); b.asRef().push(1); return 1;");
        assertDoesNotThrow(() -> translate("if (x > 0) { Box<Rc<Integer>> b = new Box<>(a.clone()); Mem.drop(b); } return Rc.strongCount(a);"));
        assertDoesNotThrow(() -> translate("if (x > 0) { Poll<Rc<Integer>> p = Poll.ready(a.clone()); if (p.isReady()) { Rc<Integer> b = p.readyValue().unwrap();"
                + " Mem.drop(b); } } return Rc.strongCount(a);"));
    }

    @Test void theGuardOfALock() {
        refused("at the end of this block", "Mutex<Integer> m = new Mutex<>(x); if (x > 0) { MutexGuard<Integer> g = m.lock().unwrap(); } return m.isPoisoned() ? 1 : 0;");
        refused("ends at once", "Mutex<Integer> m = new Mutex<>(x); return m.lock().unwrap().get();");
        refused("ends at once", "RwLock<Integer> m = new RwLock<>(x); m.read(); return 1;");
        refused("getRef() lends", "PoisonError<Integer> e = new PoisonError<>(x); int n = e.getRef(); return n;");
        assertDoesNotThrow(() -> translate("Mutex<Integer> m = new Mutex<>(x); if (x > 0) { MutexGuard<Integer> g = m.lock().unwrap(); g.dropPanicking(); } return m.isPoisoned() ? 1 : 0;"));
        assertDoesNotThrow(() -> translate("RwLock<Integer> m = new RwLock<>(x); if (x > 0) { RwLockWriteGuard<Integer> w = m.write().unwrap();"
                + " RwLockReadGuard<Integer> r = RwLockWriteGuard.downgrade(w); Mem.drop(r); } return 1;"));
    }

    @Test void aHandleInAOnceLock() {
        refused("at the end of this block", "if (x > 0) { OnceLock<Rc<Integer>> m = OnceLock.from(a.clone()); } return Rc.strongCount(a);");
        refused("has no native form", "OnceLock<Integer> m = new OnceLock<>(); return m.wait_();");
        assertDoesNotThrow(() -> translate("if (x > 0) { OnceLock<Rc<Integer>> m = OnceLock.from(a.clone()); Mem.drop(m); } return Rc.strongCount(a);"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "BufWriter<VecU8> w = new BufWriter<>(new VecU8()); w.flush().unwrap(); return 1;",
            "LineWriter<VecU8> w = new LineWriter<>(new VecU8()); if (x > 1) return 5; Mem.drop(w); return 1;",
            "BufWriter<VecU8> w = new BufWriter<>(new VecU8()); w = new BufWriter<>(new VecU8()); Mem.drop(w); return 1;",
            "BufWriter<VecU8> w = new BufWriter<>(new VecU8()); w.byRef().flush().unwrap(); Mem.drop(w); return 1;",
            "BufReader<File> r = new BufReader<>(File.open(\"a\").unwrap()); r.byRef().take(3); return 1;",
            "File f = File.open(\"a\").unwrap(); f.lockShared().unwrap(); return 1;"})
    void aWriterOrALockThatEndsUnseen(String body) {
        refused("JVM", body);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UdpSocket u = UdpSocket.bind(\"a\").unwrap(); return 1;",
            "UdpSocket u = UdpSocket.bind(\"a\").unwrap(); if (x > 1) return 5; Mem.drop(u); return 1;",
            "TcpListener l = TcpListener.bind(\"a\").unwrap(); l.accept().unwrap(); Mem.drop(l); return 1;",
            "TcpStream s = TcpStream.connect(\"a\").unwrap(); s = TcpStream.connect(\"b\").unwrap(); Mem.drop(s); return 1;",
            "BufReader<TcpStream> r = new BufReader<>(TcpStream.connect(\"a\").unwrap()); return 1;"})
    void aSocketThatEndsUnseen(String body) {
        refused("which the JVM does not", body);
    }

    @Test void aSocketThatIsEnded() {
        assertDoesNotThrow(() -> translate("TcpListener l = TcpListener.bind(\"a\").unwrap(); TcpStream s = l.accept().unwrap()._0(); Mem.drop(s); Mem.drop(l); return 1;"));
        assertDoesNotThrow(() -> translate("TcpStream s = TcpStream.connect(\"a\").unwrap(); s.byRef().flush().unwrap(); Mem.drop(s); return 1;"));
    }

    @Test void aLazyValueLends() {
        assertDoesNotThrow(() -> translate("LazyCell<Rc<Integer>> m = new LazyCell<>(() -> a.clone()); m.deref(); Mem.drop(m); return Rc.strongCount(a);".replace("m.deref();", "long n = Rc.strongCount(m.deref());")));
        refused("at the end of this block", "if (x > 0) { LazyCell<Rc<Integer>> m = new LazyCell<>(() -> a.clone()); } return Rc.strongCount(a);");
        refused("deref() lends", "LazyCell<Integer> m = new LazyCell<>(() -> x); return m.deref() + 1;");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Child c = new Command(\"p\").spawn().unwrap(); return 1;",
            "Child c = new Command(\"p\").spawn().unwrap(); ChildStdin w = Option.take(c.stdin()).unwrap(); c.wait_().unwrap(); Mem.drop(c); return 1;",
            "new Command(\"p\").spawn().unwrap().wait_().unwrap(); return 1;"})
    void aChildThatEndsUnseen(String body) {
        refused("which the JVM does not", body);
    }

    @Test void aChildThatIsEnded() {
        assertDoesNotThrow(() -> translate("Child c = new Command(\"p\").arg(\"q\").spawn().unwrap(); c.wait_().unwrap(); Mem.drop(c); return 1;"));
        assertDoesNotThrow(() -> translate("Child c = new Command(\"p\").spawn().unwrap(); return c.waitWithOutput().unwrap().status().success() ? 1 : 0;"));
        refused("put the new value in a local first", "Command c = new Command(\"p\").arg(\"q\"); return 1;");
        refused("put the new value in a local first", "if (x > 0) { Command c = new Command(\"p\").envClear(); } return 1;");
    }

    @Test void aWriterThatIsEnded() {
        assertDoesNotThrow(() -> translate("BufWriter<VecU8> w = new BufWriter<>(new VecU8()); w.flush().unwrap(); Mem.drop(w); return 1;"));
        assertDoesNotThrow(() -> translate("LineWriter<VecU8> w = new LineWriter<>(new VecU8()); VecU8 v = w.intoInner().unwrap(); return v.len();"));
        assertDoesNotThrow(() -> translate("File f = File.open(\"a\").unwrap(); return f.metadata().unwrap().len();"));
        assertDoesNotThrow(() -> translate("File f = File.open(\"a\").unwrap(); f.lockShared().unwrap(); Mem.drop(f); return 1;"));
    }

    @Test void whatNothingCanSee() {
        // No count is read; or the method ends; or every path gives the handle away.
        assertDoesNotThrow(() -> translate("if (x > 0) { Rc<Integer> b = a.clone(); return b.get(); } return helper(a, x);"));
        assertDoesNotThrow(() -> translate("Rc<Integer> b = a.clone(); if (x > 1) return b.get(); return Rc.strongCount(a);"));
        assertDoesNotThrow(() -> translate("if (x > 0) { Rc<Integer> b = a.clone(); if (x > 1) Mem.drop(b); else Rc.intoInner(b); } return Rc.strongCount(a) + helper(a, x);"));
        assertDoesNotThrow(() -> translate("RcWeak<Integer> w = Rc.downgrade(a); for (int i = 0; i < x; i++) { Option<Rc<Integer>> u = w.upgrade();"
                + " if (u.isNone()) break; Rc<Integer> b = u.unwrap(); Mem.drop(b); } return Rc.strongCount(a);"));
    }
}
