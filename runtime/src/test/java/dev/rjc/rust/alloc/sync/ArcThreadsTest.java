package dev.rjc.rust.alloc.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.rust.Panic;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.option.Option;
import java.util.ArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** The counts of an Arc while several threads change them. A value that is an Arc itself shows when it was dropped, and how often. */
class ArcThreadsTest {
    private static final int THREADS = 4;

    private interface Work {
        void run(int thread) throws Exception;
    }

    /** All threads start each round together. */
    private static void together(ExecutorService pool, Work work) throws Exception {
        var gate = new CyclicBarrier(THREADS);
        var all = new ArrayList<Future<?>>();
        for (int index = 0; index < THREADS; index++) {
            int thread = index;
            all.add(pool.submit(() -> {
                gate.await();
                work.run(thread);
                return null;
            }));
        }
        for (var each : all) each.get();
    }

    private static void withThreads(int rounds, Rounds body) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            for (int round = 0; round < rounds; round++) body.run(pool);
        } finally {
            pool.shutdownNow();
        }
    }

    private interface Rounds {
        void run(ExecutorService pool) throws Exception;
    }

    private static ArrayList<Arc<Arc<Integer>>> handles(Arc<Integer> probe) {
        var handles = new ArrayList<Arc<Arc<Integer>>>();
        handles.add(new Arc<>(probe.clone()));
        while (handles.size() < THREADS) handles.add(handles.get(0).clone());
        return handles;
    }

    @Test
    void countsComeBack() throws Exception {
        withThreads(20, pool -> {
            var probe = new Arc<>(5);
            var shared = new Arc<>(probe.clone());
            together(pool, thread -> {
                for (int step = 0; step < 5000; step++) {
                    var own = shared.clone();
                    var weak = Arc.downgrade(own);
                    var again = weak.clone();
                    var up = again.upgrade().unwrap();
                    assertEquals(5, up.get().get());
                    Mem.drop(up);
                    Mem.drop(own);
                    Mem.drop(weak);
                    Mem.drop(again);
                }
            });
            assertEquals(1, Arc.strongCount(shared));
            assertEquals(0, Arc.weakCount(shared));
            assertEquals(2, Arc.strongCount(probe));
            Mem.drop(shared);
            assertEquals(1, Arc.strongCount(probe));
        });
    }

    /** The last handle ends the value once; a Weak gives the value or nothing, never a value that is gone. */
    @Test
    void lastHandleAgainstUpgrades() throws Exception {
        withThreads(3000, pool -> {
            var probe = new Arc<>(5);
            var first = new Arc<>(probe.clone());
            var second = first.clone();
            var weak = Arc.downgrade(first);
            together(pool, thread -> {
                if (thread == 0) Mem.drop(first);
                else if (thread == 1) Mem.drop(second);
                else {
                    Option<Arc<Arc<Integer>>> up = weak.upgrade();
                    if (up.isSome()) {
                        assertEquals(5, up.unwrap().get().get());
                        Mem.drop(up.unwrap());
                    }
                }
            });
            assertTrue(weak.upgrade().isNone());
            assertEquals(1, Arc.strongCount(probe));
        });
    }

    /** Rust: of several calls that end all handles, exactly one gets the value. */
    @Test
    void oneIntoInnerGetsTheValue() throws Exception {
        withThreads(5000, pool -> {
            var probe = new Arc<>(5);
            var handles = handles(probe);
            var got = new AtomicInteger();
            together(pool, thread -> {
                var value = Arc.intoInner(handles.get(thread));
                if (value.isSome()) {
                    got.incrementAndGet();
                    Mem.drop(value);
                }
            });
            assertEquals(1, got.get());
            assertEquals(1, Arc.strongCount(probe));
        });
    }

    /** tryUnwrap gives the value at most once, and a handle it refuses is still one. */
    @Test
    void tryUnwrapAndMakeMut() throws Exception {
        withThreads(3000, pool -> {
            var probe = new Arc<>(5);
            var handles = handles(probe);
            var weak = Arc.downgrade(handles.get(0));
            together(pool, thread -> {
                var own = handles.get(thread);
                if (thread % 2 == 0) {
                    var result = Arc.tryUnwrap(own);
                    Mem.drop(result);
                } else {
                    assertEquals(5, Arc.makeMut(own).get().get());
                    assertEquals(1, Arc.strongCount(own));
                    Mem.drop(own);
                }
            });
            assertTrue(weak.upgrade().isNone());
            assertEquals(1, Arc.strongCount(probe));
        });
    }

    @Test
    void tooManyHandles() {
        var inner = new Arc.Inner<>(5, Arc.Inner.MOST - 1);
        var arc = new Arc<>(inner);
        var weak = new ArcWeak<>(inner);
        assertEquals(Arc.Inner.MOST, Arc.strongCount(weak.upgrade().unwrap()));
        assertThrows(Panic.class, arc::clone);
        assertThrows(Panic.class, weak::upgrade);
        assertEquals(Arc.Inner.MOST, Arc.strongCount(arc));
        assertEquals(0, Arc.weakCount(arc));
        inner.set(Arc.Inner.MOST * Arc.Inner.WEAK + 1);
        assertThrows(Panic.class, () -> Arc.downgrade(arc));
        assertThrows(Panic.class, weak::clone);
        assertEquals(1, Arc.strongCount(arc));
        assertEquals(Arc.Inner.MOST, Arc.weakCount(arc));
    }
}
