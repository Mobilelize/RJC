package demo.nativejar;

import java.util.Locale;

public final class OwnedArrayBench {
    private enum Payload { INTS, RECORDS, NESTED }

    private static long batch(int size, int iterations, Payload payload) {
        long checksum = 0;
        for (int i = 0; i < iterations; i++) {
            int length = size + (i & 3);
            checksum += switch (payload) {
                case INTS -> Arithmetic.calculate(length);
                case RECORDS -> Arithmetic.recordBatch(length);
                case NESTED -> Arithmetic.nestedRecordBatch(length);
            };
        }
        return checksum;
    }

    public static void main(String[] args) {
        int size = Integer.parseInt(args[0]);
        int iterations = Integer.parseInt(args[1]);
        var payload = args.length > 2 ? Payload.valueOf(args[2].toUpperCase(Locale.ROOT)) : Payload.INTS;
        long first = System.nanoTime();
        long firstValue = batch(size, 1, payload);
        System.out.printf(Locale.ROOT, "first-call-ms=%.3f result=%d%n", (System.nanoTime() - first) / 1e6, firstValue);
        for (int i = 0; i < 5; i++) batch(size, iterations, payload);
        for (int i = 0; i < 7; i++) {
            long start = System.nanoTime();
            long checksum = batch(size, iterations, payload);
            System.out.printf(Locale.ROOT, "checksum=%d ns/op=%.3f%n",
                    checksum, (double) (System.nanoTime() - start) / iterations);
        }
        if (args.length > 3 && args[3].equals("memory")) profileMemory(size, iterations, payload);
    }

    private static void profileMemory(int size, int iterations, Payload payload) {
        var management = java.lang.management.ManagementFactory.getThreadMXBean();
        if (management instanceof com.sun.management.ThreadMXBean threads && threads.isThreadAllocatedMemoryEnabled()) {
            long id = Thread.currentThread().threadId();
            long before = threads.getThreadAllocatedBytes(id);
            long checksum = batch(size, iterations, payload);
            long allocated = threads.getThreadAllocatedBytes(id) - before;
            System.out.printf(Locale.ROOT, "jvm-thread-bytes/op=%.1f checksum=%d%n",
                    (double) allocated / iterations, checksum);
        }
        try {
            System.out.println(Class.forName("dev.rjc.runtime.bridge.NativeMemoryBudget").getMethod("snapshot").invoke(null));
        } catch (ClassNotFoundException ignored) {
            // The ordinary javac benchmark runs without the RJC runtime.
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("could not inspect native memory accounting", failure);
        }
    }
}
