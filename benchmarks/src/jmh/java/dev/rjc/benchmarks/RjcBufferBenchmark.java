package dev.rjc.benchmarks;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import dev.rjc.runtime.RjcBuffer;

@State(Scope.Thread)
public class RjcBufferBenchmark {
    private int[] javaArray;
    private RjcBuffer nativeBuffer;
    private int index;

    @Setup
    public void setUp() {
        javaArray = new int[256];
        nativeBuffer = new RjcBuffer(256L * Integer.BYTES);
        index = 0;
    }

    @TearDown
    public void tearDown() {
        nativeBuffer.close();
    }

    @Benchmark
    public int javaArrayReadModifyWrite() {
        int element = index++ & 255;
        int value = javaArray[element] + 1;
        javaArray[element] = value;
        return value;
    }

    @Benchmark
    public int ownedBufferReadModifyWrite() {
        int byteOffset = (index++ & 255) * Integer.BYTES;
        int value = nativeBuffer.readInt(byteOffset) + 1;
        nativeBuffer.writeInt(byteOffset, value);
        return value;
    }
}
