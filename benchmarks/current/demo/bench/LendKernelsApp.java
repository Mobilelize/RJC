package demo.bench;

import dev.rjc.rust.primitive.slice.SliceI32;
import java.util.Arrays;
import java.util.function.LongSupplier;

/**
 * {@code cheap|heavy <count> <allocating threads> <milliseconds>}: calls LendKernels again and again while other threads make garbage.
 * Prints the median ns of a call and the result; -Xlog:safepoint has the waits. "-" for the threads' work means none.
 */
public final class LendKernelsApp {
    private static volatile boolean done;
    private static volatile Object kept;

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
                while (!done) kept = new byte[2048];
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
    }
}
