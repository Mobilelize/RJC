package demo.nativejar;

import java.util.Locale;

public final class OwnedArrayBench {
    private static long batch(int size, int iterations, boolean records) {
        long checksum = 0;
        for (int i = 0; i < iterations; i++) {
            int length = size + (i & 3);
            checksum += records ? Arithmetic.recordBatch(length) : Arithmetic.calculate(length);
        }
        return checksum;
    }

    public static void main(String[] args) {
        int size = Integer.parseInt(args[0]);
        int iterations = Integer.parseInt(args[1]);
        boolean records = args.length > 2 && args[2].equals("records");
        long first = System.nanoTime();
        long firstValue = batch(size, 1, records);
        System.out.printf(Locale.ROOT, "first-call-ms=%.3f result=%d%n", (System.nanoTime() - first) / 1e6, firstValue);
        for (int i = 0; i < 5; i++) batch(size, iterations, records);
        for (int i = 0; i < 7; i++) {
            long start = System.nanoTime();
            long checksum = batch(size, iterations, records);
            System.out.printf(Locale.ROOT, "checksum=%d ns/op=%.3f%n",
                    checksum, (double) (System.nanoTime() - start) / iterations);
        }
        if (args.length > 3 && args[3].equals("memory")) profileMemory(size, iterations, records);
    }

    private static void profileMemory(int size, int iterations, boolean records) {
        var management = java.lang.management.ManagementFactory.getThreadMXBean();
        if (management instanceof com.sun.management.ThreadMXBean threads && threads.isThreadAllocatedMemoryEnabled()) {
            long id = Thread.currentThread().threadId();
            long before = threads.getThreadAllocatedBytes(id);
            long checksum = batch(size, iterations, records);
            long allocated = threads.getThreadAllocatedBytes(id) - before;
            System.out.printf(Locale.ROOT, "jvm-thread-bytes/op=%.1f checksum=%d%n",
                    (double) allocated / iterations, checksum);
        }
        try {
            System.out.println(Class.forName("dev.rjc.runtime.NativeMemoryBudget").getMethod("snapshot").invoke(null));
        } catch (ClassNotFoundException ignored) {
            // The ordinary javac benchmark runs without the RJC runtime.
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("could not inspect native memory accounting", failure);
        }
    }
}
