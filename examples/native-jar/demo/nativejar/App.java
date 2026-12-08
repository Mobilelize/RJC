package demo.nativejar;

public final class App {
    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("heap-limit")) {
            try {
                Arithmetic.calculate(Integer.MAX_VALUE);
                throw new AssertionError("expected the JVM to reject the large allocation");
            } catch (OutOfMemoryError expected) {
                // Java heap exhaustion on the JVM; native memory budget refusal in a native JAR.
            }
            return;
        }
        if (Arithmetic.add(Integer.MAX_VALUE, 1) != Integer.MIN_VALUE
                || Arithmetic.add(Integer.MIN_VALUE, -1) != Integer.MAX_VALUE
                || Arithmetic.combine(8, 3) != 30) {
            throw new AssertionError("scalar integration");
        }
        expectBatch(new int[0], 0);
        expectBatch(new int[] { 4, -9, 2 }, -3);
        expectBatch(new int[] { Integer.MAX_VALUE, 1 }, Integer.MIN_VALUE);
        expectBatch(new int[] { Integer.MIN_VALUE, -1 }, Integer.MAX_VALUE);
        try {
            Arithmetic.process(null);
            throw new AssertionError("expected NullPointerException from the batch");
        } catch (NullPointerException expected) {
            // The exception type is the contract. A native JAR raises it at the boundary, so frames differ.
        }
        for (int size : new int[] { 0, 1, 17, 65_537, 1_048_576, 1_048_577 }) {
            if (Arithmetic.calculate(size) != size * (size - 1) || Arithmetic.zeroed(size) != 0) {
                throw new AssertionError("owned array result for length " + size);
            }
        }
        if (Arithmetic.pointValue(Integer.MAX_VALUE, 1) != Integer.MIN_VALUE) {
            throw new AssertionError("native record fields");
        }
        for (int size : new int[] { 0, 1, 17, 65_537, 524_288, 524_289 }) {
            if (Arithmetic.recordBatch(size) != (int) (3L * size * (size - 1) / 2)) {
                throw new AssertionError("native record array result for length " + size);
            }
        }
        for (int size : new int[] { 0, 1, 17, 65_537, 349_525, 349_526 }) {
            if (Arithmetic.nestedRecordBatch(size) != (int) (2L * size * (size - 1))) {
                throw new AssertionError("nested record array result for length " + size);
            }
        }
        var random = new java.util.Random(0x524a43L);
        for (int trial = 0; trial < 128; trial++) {
            int[] input = new int[random.nextInt(2048)];
            int sum = 0;
            for (int index = 0; index < input.length; index++) {
                input[index] = random.nextInt();
                sum += input[index];
            }
            expectBatch(input, sum);
        }
        try {
            Arithmetic.recordBatch(-1);
            throw new AssertionError("expected NegativeArraySizeException for records");
        } catch (NegativeArraySizeException expected) {
            if (!java.util.Objects.equals(negativeSizeMessage(-1), expected.getMessage())) throw expected;
        }
        try {
            Arithmetic.calculate(-1);
            throw new AssertionError("expected NegativeArraySizeException");
        } catch (NegativeArraySizeException expected) {
            if (!java.util.Objects.equals(negativeSizeMessage(-1), expected.getMessage())) throw expected;
        }
        // Shut down by hand: an executor is AutoCloseable only since Java 19, and this example also runs on Java 17.
        var executor = java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            var checks = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int worker = 0; worker < 4; worker++) {
                int value = worker - 2;
                checks.add(executor.submit(() -> {
                    var values = new int[65_536];
                    java.util.Arrays.fill(values, value);
                    for (int i = 0; i < 32; i++) {
                        expectBatch(values, value * values.length);
                        if (Arithmetic.calculate(i) != i * (i - 1)) throw new AssertionError("concurrent owned array");
                        if (Arithmetic.recordBatch(i) != 3 * i * (i - 1) / 2) {
                            throw new AssertionError("concurrent record array");
                        }
                    }
                }));
            }
            for (var check : checks) check.get();
        } finally {
            executor.shutdown();
        }
        System.out.println("Java calls verified");
    }

    private static void expectBatch(int[] values, int sum) {
        if (Arithmetic.sum(values) != sum || Arithmetic.sumIndexed(values) != sum
                || Arithmetic.sumWhile(values) != sum || Arithmetic.process(values) != sum / 2) {
            throw new AssertionError("batch integration for " + values.length + " values");
        }
    }
    /** What this JVM itself says for the size: Java 8 says nothing, later versions the size. */
    private static String negativeSizeMessage(int size) {
        try {
            return Integer.toString(new int[size].length);
        } catch (NegativeArraySizeException own) {
            return own.getMessage();
        }
    }
}
