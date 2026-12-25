package demo.bench;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.IntToLongFunction;

/** Times ShareKernels ({@code rjc}) or the same work with Java's classes ({@code java}): kernel, steps, ns per step, result. */
public final class ShareKernelsApp {
    private ShareKernelsApp() {}

    private static String only = "";
    private static final int COUNT = 10_000;

    /** The median round after the warm-up. */
    private static void time(String name, IntToLongFunction work) {
        if (!name.contains(only)) return;
        long result = 0;
        long warm = System.nanoTime() + 400_000_000L;
        while (System.nanoTime() < warm) result = work.applyAsLong(COUNT);
        ArrayList<Double> rounds = new ArrayList<>();
        long until = System.nanoTime() + 200_000_000L;
        while (rounds.size() < 5 || System.nanoTime() < until) {
            long start = System.nanoTime();
            result = work.applyAsLong(COUNT);
            rounds.add((System.nanoTime() - start) / (double) COUNT);
        }
        Collections.sort(rounds);
        System.out.println(name + " " + COUNT + " " + String.format(Locale.ROOT, "%.3f", rounds.get(rounds.size() / 2)) + " " + result);
    }

    /** What Java has for a shared mutable value: an object. Kept in a field, so that it stays one. */
    private static final class Held {
        long value;
        long handles;
    }

    private static Held shared;

    private static long field(int count) {
        Held held = shared = new Held();
        held.value = 1;
        for (int index = 0; index < count; index++) held.value = held.value * 31 + index;
        return held.value;
    }

    /** Java needs no counted handles; this counts them by hand. */
    private static long counted(int count) {
        Held held = shared = new Held();
        held.value = 1;
        for (int index = 0; index < count; index++) {
            held.handles++;
            held.value = held.value * 31 + index;
            held.handles--;
        }
        return held.value;
    }

    private static long countedAtomically(int count) {
        AtomicLong handles = new AtomicLong(1);
        long total = 1;
        for (int index = 0; index < count; index++) {
            handles.getAndIncrement();
            total = total * 31 + 7;
            handles.getAndDecrement();
        }
        return total;
    }

    private static long locked(int count) {
        ReentrantLock lock = new ReentrantLock();
        Held held = shared = new Held();
        held.value = 1;
        for (int index = 0; index < count; index++) {
            lock.lock();
            try {
                held.value = held.value * 31 + index;
            } finally {
                lock.unlock();
            }
        }
        return held.value;
    }

    private static long read(int count) {
        ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
        Held held = shared = new Held();
        held.value = 7;
        long total = 1;
        for (int index = 0; index < count; index++) {
            lock.readLock().lock();
            try {
                total = total * 31 + held.value;
            } finally {
                lock.readLock().unlock();
            }
        }
        return total;
    }

    private static long load(int count) {
        AtomicLong value = new AtomicLong(7);
        long total = 1;
        for (int index = 0; index < count; index++) total = total * 31 + value.get();
        return total;
    }

    private static long store(int count) {
        AtomicLong value = new AtomicLong(7);
        for (int index = 0; index < count; index++) value.lazySet(index);
        return value.get();
    }

    private static long add(int count) {
        AtomicLong value = new AtomicLong(7);
        long total = 1;
        for (int index = 0; index < count; index++) total = total * 31 + value.getAndAdd(index);
        return total;
    }

    private static long xor(int count) {
        AtomicLong value = new AtomicLong(7);
        long total = 1;
        for (int index = 0; index < count; index++) {
            long mask = index;
            total = total * 31 + value.getAndUpdate(held -> held ^ mask);
        }
        return total;
    }

    private static long exchange(int count) {
        AtomicLong value = new AtomicLong(0);
        long done = 0;
        for (int index = 0; index < count; index++) if (value.compareAndSet(index & 2, index & 3)) done++;
        return done * 10 + value.get();
    }

    private static long update(int count) {
        AtomicLong value = new AtomicLong(1);
        for (int index = 0; index < count; index++) {
            long step = index;
            value.getAndUpdate(held -> held * 31 + step);
        }
        return value.get();
    }

    public static void main(String[] args) {
        boolean rjc = args[0].equals("rjc");
        if (args.length > 1) only = args[1];
        time("cell", rjc ? ShareKernels::cell : ShareKernelsApp::field);
        time("refcell", rjc ? ShareKernels::refcell : ShareKernelsApp::field);
        time("rc", rjc ? ShareKernels::rc : ShareKernelsApp::counted);
        time("arc", rjc ? ShareKernels::arc : ShareKernelsApp::countedAtomically);
        time("mutex", rjc ? ShareKernels::mutex : ShareKernelsApp::locked);
        time("rwlock", rjc ? ShareKernels::rwlock : ShareKernelsApp::read);
        time("load", rjc ? ShareKernels::load : ShareKernelsApp::load);
        time("store", rjc ? ShareKernels::store : ShareKernelsApp::store);
        time("add", rjc ? ShareKernels::add : ShareKernelsApp::add);
        time("xor", rjc ? ShareKernels::xor : ShareKernelsApp::xor);
        time("exchange", rjc ? ShareKernels::exchange : ShareKernelsApp::exchange);
        time("update", rjc ? ShareKernels::update : ShareKernelsApp::update);
    }
}
