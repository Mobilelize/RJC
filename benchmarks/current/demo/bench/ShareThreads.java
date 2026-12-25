package demo.bench;

import dev.rjc.rust.alloc.sync.Arc;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.std.sync.Mutex;
import dev.rjc.rust.std.sync.MutexGuard;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * One Arc or one Mutex that 1 or 4 threads use at once, RJC on the JVM against Java's classes. It is in a static field, so the JIT cannot
 * remove its lock. Native code shares no such value with other threads. Prints: kernel, threads, wall ns per step of one thread, result.
 */
public final class ShareThreads {
    private ShareThreads() {}

    private static final int COUNT = 100_000;
    private static Arc<Long> arc = new Arc<>(7L);
    private static AtomicLong handles = new AtomicLong(1);
    private static Mutex<Long> mutex;
    private static ReentrantLock lock;
    private static long held;

    private static void arcs() {
        long total = 0;
        for (int index = 0; index < COUNT; index++) {
            Arc<Long> own = arc.clone();
            total += own.get();
            Mem.drop(own);
        }
        if (total != 7L * COUNT) throw new AssertionError(total);
    }

    private static void counts() {
        for (int index = 0; index < COUNT; index++) {
            handles.getAndIncrement();
            handles.getAndDecrement();
        }
    }

    private static void mutexes() {
        for (int index = 0; index < COUNT; index++) {
            MutexGuard<Long> guard = mutex.lock().unwrap();
            guard.set(guard.get() + index);
            Mem.drop(guard);
        }
    }

    private static void locks() {
        for (int index = 0; index < COUNT; index++) {
            lock.lock();
            try {
                held += index;
            } finally {
                lock.unlock();
            }
        }
    }

    private static double round(Runnable work, int threads) throws Exception {
        var gate = new CyclicBarrier(threads + 1);
        var all = new ArrayList<Thread>();
        for (int index = 0; index < threads; index++) {
            var thread = new Thread(() -> {
                try {
                    gate.await();
                    work.run();
                    gate.await();
                } catch (Exception broken) {
                    throw new IllegalStateException(broken);
                }
            });
            thread.start();
            all.add(thread);
        }
        gate.await();
        long start = System.nanoTime();
        gate.await();
        double taken = (System.nanoTime() - start) / (double) COUNT;
        for (var thread : all) thread.join();
        return taken;
    }

    private static void time(String name, Runnable work) throws Exception {
        for (int threads : new int[] {1, 4}) {
            var rounds = new ArrayList<Double>();
            long until = System.nanoTime() + 1_500_000_000L;
            while (rounds.size() < 21 || System.nanoTime() < until) {
                mutex = new Mutex<>(0L);
                lock = new ReentrantLock();
                held = 0;
                rounds.add(round(work, threads));
            }
            var last = rounds.subList(rounds.size() / 2, rounds.size());       // the first half warms up
            Collections.sort(last);
            long result = name.startsWith("arc") ? Arc.strongCount(arc) + handles.get() : mutex.lock().unwrap().get() + held;
            System.out.println(name + " " + threads + " " + String.format(Locale.ROOT, "%.3f", last.get(last.size() / 2)) + " " + result);
        }
    }

    public static void main(String[] args) throws Exception {
        boolean rjc = args[0].equals("rjc");
        time("arc", rjc ? ShareThreads::arcs : ShareThreads::counts);
        time("mutex", rjc ? ShareThreads::mutexes : ShareThreads::locks);
    }
}
