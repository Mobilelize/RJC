import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Locale;

/** Compares allocations for javac and RJC builds of the same local result calculation. */
public final class LocalResultAllocationProbe {
    private static long run(int iterations) {
        long checksum = 0;
        for (int i = 0; i < iterations; i++) {
            checksum += LocalResult.calculate(Integer.rotateLeft(i * 0x9e3779b9, 11));
        }
        return checksum;
    }

    public static void main(String[] args) {
        int iterations = 1_000_000;
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        for (int i = 0; i < 5; i++) run(iterations);
        long before = bean.getCurrentThreadAllocatedBytes();
        long checksum = run(iterations);
        long allocated = bean.getCurrentThreadAllocatedBytes() - before;
        System.out.printf(Locale.ROOT, "checksum=%d, allocated=%d bytes (%.3f B/op)%n",
                checksum, allocated, (double) allocated / iterations);
    }
}
