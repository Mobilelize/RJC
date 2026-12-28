package demo.nativejar.pair.game;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.rust.Panic;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;

public final class PairApp {
    private PairApp() {}

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            // The program ends while native code of both JARs still runs.
            // Both libraries are loaded before that: a library cannot be loaded when the JVM is ending.
            Motion.speed(1);
            Thread busy = new Thread(() -> {
                while (true) Motion.speed(200_000_000);
            });
            busy.setDaemon(true);
            busy.start();
            Thread.sleep(300);
            System.out.println("ended");
            return;
        }
        System.out.println("speed " + Motion.speed(1000));
        System.out.println("mixed " + Double.doubleToLongBits(Motion.mixed(true, (byte) -128, (short) 32767, '\uffff', Integer.MAX_VALUE, Long.MIN_VALUE, 1.5f, -0.1))
                + " " + Motion.mixed(false, (byte) 1, (short) 2, 'a', -4, 1L << 40, Float.MIN_VALUE, 1e10));
        System.out.println("grades " + Motion.grades(5000, 2) + " " + Motion.grades(5, 3));
        int[] from = new int[300];
        for (int index = 0; index < from.length; index++) from[index] = index * 7;
        for (int kind = 0; kind < 5; kind++) {
            try {
                System.out.println("returned " + Motion.failing(kind, SliceI32.of(from)));
            } catch (RuntimeException thrown) {
                System.out.println("thrown " + said(thrown));
            }
        }
        int[] to = new int[300];
        System.out.println("arrays " + Motion.arrays(SliceI32.of(from), SliceMutI32.of(to)) + " " + java.util.Arrays.hashCode(to));
        System.out.println("plain " + Motion.plain(from, to, 4) + " " + java.util.Arrays.hashCode(to));
        StringBuilder longer = new StringBuilder();
        for (int index = 0; index < 5000; index++) longer.append((char) ('a' + index % 26)).append('\u00e9').append("\ud83d\ude00");
        System.out.println("titles " + Motion.title("Ada", 1) + " " + Motion.title("Ada", 2) + " " + Motion.title("Ada", 0)
                + " " + Motion.title(longer.toString(), 2).hashCode() + " " + Motion.title("", 1));
        try (SharedArray<Integer> values = SharedArray.of(Integer.class, 10)) {
            for (int index = 0; index < values.length(); index++) values.set(index, index);
            System.out.println("shared " + Motion.shared(values) + " " + values.get(9));
        }
        // Each thread has a text and a fault of its own.
        long[] sums = new long[4];
        Thread[] threads = new Thread[sums.length];
        for (int number = 0; number < threads.length; number++) {
            int own = number;
            threads[number] = new Thread(() -> {
                for (int round = 0; round < 2000; round++) {
                    sums[own] += Motion.title("t" + own + round, 2).hashCode();
                    try {
                        Motion.failing(round % 4, SliceI32.of(from));
                    } catch (RuntimeException thrown) {
                        sums[own] += said(thrown).hashCode();
                    }
                }
            });
            threads[number].start();
        }
        for (Thread thread : threads) thread.join();
        System.out.println("threads " + java.util.Arrays.toString(sums));
    }

    /** The library's own panic says more in native code than on the JVM. */
    private static String said(RuntimeException thrown) {
        return thrown instanceof Panic ? "panic" : ascii(thrown.toString());
    }

    private static String ascii(String text) {
        StringBuilder shown = new StringBuilder();
        for (char unit : text.toCharArray()) shown.append(unit >= ' ' && unit < 127 ? String.valueOf(unit) : "<" + (int) unit + ">");
        return shown.toString();
    }
}
