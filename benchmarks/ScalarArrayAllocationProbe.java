import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;

/** Measures thread allocation for classes emitted with and without the RJC pass. */
public class ScalarArrayAllocationProbe {
    private static long run(int iterations) {
        long checksum = 0;
        for (int i = 0; i < iterations; i++) {
            checksum += Calculator.calculate(Integer.rotateLeft(i * 0x9e3779b9, 11));
        }
        return checksum;
    }

    public static void main(String[] args) {
        int iterations = 1_000_000;
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemorySupported()) throw new IllegalStateException("Allocation counters unavailable");
        bean.setThreadAllocatedMemoryEnabled(true);
        for (int i = 0; i < 5; i++) run(iterations);
        long before = bean.getCurrentThreadAllocatedBytes();
        long checksum = run(iterations);
        long allocated = bean.getCurrentThreadAllocatedBytes() - before;
        System.out.printf(java.util.Locale.ROOT, "iterations=%d checksum=%d allocated=%d bytes (%.3f B/op)%n",
                iterations, checksum, allocated, (double) allocated / iterations);
    }
}
