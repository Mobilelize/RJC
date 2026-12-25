package demo.bench;

import dev.rjc.rust.primitive.slice.SliceI32;
import java.util.Arrays;
import java.util.function.LongSupplier;

/**
 * {@code cheap|heavy <count> <allocating threads> <milliseconds>}: calls LendKernels again and again while other threads make garbage.
 * Prints the median ns of a call and the result, then how long an allocation of those threads stood still where it took over
 * 50 us: how many, median, p99 and longest, in ns, the collection itself included. -Xlog:safepoint has the waits for a safepoint.
 */
public final class LendKernelsApp {
    private static volatile boolean done;
    private static volatile Object kept;
    private static final java.util.concurrent.ConcurrentLinkedQueue<Long> STALLS = new java.util.concurrent.ConcurrentLinkedQueue<>();

    private LendKernelsApp() {}

    public static void main(String[] args) throws InterruptedException {
        int count = Integer.parseInt(args[1]);
        int[] numbers = new int[count];
        for (int index = 0, next = 1; index < count; index++) {
            next = next * 1103515245 + 12345;
            numbers[index] = next >>> 12;
        }
        SliceI32 values = SliceI32.of(numbers);
        LongSupplier work = args[0].equals("cheap") ? () -> LendKernels.cheap(values) : () -> LendKernels.heavy(values);
        Thread[] others = new Thread[Integer.parseInt(args[2])];
        for (int index = 0; index < others.length; index++) {
            others[index] = new Thread(() -> {
                long before = System.nanoTime();
                while (!done) {
                    try {
                        kept = new byte[2048];
                    } catch (OutOfMemoryError failure) {
                        System.out.println("out of memory");
                    }
                    long now = System.nanoTime();
                    if (now - before > 50_000) STALLS.add(now - before);
                    before = now;
                }
            });
            others[index].setDaemon(true);
            others[index].start();
        }
        long[] times = new long[1 << 20];
        int calls = 0;
        long result = 0;
        long end = System.nanoTime() + Long.parseLong(args[3]) * 1_000_000L;
        for (long start = System.nanoTime(); start < end; ) {
            result = work.getAsLong();
            long now = System.nanoTime();
            times[calls++ & times.length - 1] = now - start;
            start = now;
        }
        done = true;
        int kept = Math.min(calls, times.length);
        Arrays.sort(times, 0, kept);
        System.out.println("call " + times[kept / 2] + " " + result);
        long[] stalls = STALLS.stream().mapToLong(Long::longValue).sorted().toArray();
        if (stalls.length > 0) {
            System.out.println("stall " + stalls.length + " " + stalls[stalls.length / 2] + " " + stalls[(int) (stalls.length * 0.99)]
                    + " " + stalls[stalls.length - 1]);
        }
    }
}
