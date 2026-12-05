package dev.rjc.benchmarks;

import dev.rjc.runtime.RjcIntVector;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;

/** Reuses capacity and appends then sums 256 integers per invocation. */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class RjcIntVectorBenchmark {
    private final int[] array = new int[256];
    private final int[] input = new int[256];
    private RjcIntVector vector;
    private int seed;

    @Setup public void setUp() { vector = new RjcIntVector(256); }
    @TearDown public void tearDown() { vector.close(); }

    @Benchmark public int javaArrayAppendAndSum() {
        int base = seed++;
        for (int i = 0; i < 256; i++) array[i] = base + i;
        int sum = 0;
        for (int i = 0; i < 256; i++) sum += array[i];
        return sum;
    }

    @Benchmark public int rjcVectorAppendAndSum() {
        int base = seed++;
        vector.clear();
        for (int i = 0; i < 256; i++) vector.push(base + i);
        int sum = 0;
        for (int i = 0; i < 256; i++) sum += vector.get(i);
        return sum;
    }

    @Benchmark public int javaArrayGrowAndSum() {
        int base = seed++;
        int[] values = new int[0];
        int size = 0;
        for (int i = 0; i < 256; i++) {
            if (size == values.length) values = java.util.Arrays.copyOf(values, Math.max(4, values.length * 2));
            values[size++] = base + i;
        }
        int sum = 0;
        for (int i = 0; i < size; i++) sum += values[i];
        return sum;
    }

    @Benchmark public int rjcVectorGrowAndSum() {
        int base = seed++;
        try (var values = new RjcIntVector()) {
            for (int i = 0; i < 256; i++) values.push(base + i);
            int sum = 0;
            for (int i = 0; i < 256; i++) sum += values.get(i);
            return sum;
        }
    }

    @Benchmark public int javaArrayBulkAndSum() {
        input[seed++ & 255]++;
        System.arraycopy(input, 0, array, 0, 256);
        int sum = 0;
        for (int value : array) sum += value;
        return sum;
    }

    @Benchmark public int rjcVectorBulkAndSum() {
        input[seed++ & 255]++;
        vector.clear();
        vector.extendFrom(input, 0, 256);
        int sum = 0;
        for (int i = 0; i < 256; i++) sum += vector.get(i);
        return sum;
    }
}
