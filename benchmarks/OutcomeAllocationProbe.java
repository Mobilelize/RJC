import com.sun.management.ThreadMXBean;
import dev.rjc.runtime.IntResult;
import dev.rjc.runtime.Result;
import java.lang.management.ManagementFactory;

/** Compares escape and allocation for equivalent JVM outcome types. */
public class OutcomeAllocationProbe {
    enum Failure { EVEN }
    sealed interface JavaOutcome permits JavaOk, JavaBoxedOk, JavaErr {}
    record JavaOk(int value) implements JavaOutcome {}
    record JavaBoxedOk(Integer value) implements JavaOutcome {}
    record JavaErr(Failure error) implements JavaOutcome {}

    private static volatile Object escape;

    private static long run(int iterations, String variant) {
        long checksum = 0;
        for (int index = 0; index < iterations; index++) {
            int input = 1000 + index;
            if (variant.equals("rjc")) {
                Result<Integer, Failure> outcome = (input & 1) != 0 ? Result.ok(input) : Result.err(Failure.EVEN);
                escape = outcome;
                checksum += switch (outcome) {
                    case Result.Ok(var value) -> value;
                    case Result.Err(var error) -> -1;
                };
            } else if (variant.equals("rjc-int")) {
                IntResult<Failure> outcome = (input & 1) != 0 ? IntResult.ok(input) : IntResult.err(Failure.EVEN);
                escape = outcome;
                checksum += switch (outcome) {
                    case IntResult.Ok(int value) -> value;
                    case IntResult.Err(var error) -> -1;
                };
            } else {
                JavaOutcome outcome = (input & 1) == 0 ? new JavaErr(Failure.EVEN)
                        : variant.equals("java-boxed") ? new JavaBoxedOk(input) : new JavaOk(input);
                escape = outcome;
                checksum += switch (outcome) {
                    case JavaOk(int value) -> value;
                    case JavaBoxedOk(var value) -> value;
                    case JavaErr(var error) -> -1;
                };
            }
        }
        return checksum;
    }

    public static void main(String[] args) {
        String variant = args[0];
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        int iterations = 1_000_000;
        for (int i = 0; i < 5; i++) run(iterations, variant);
        long before = bean.getCurrentThreadAllocatedBytes();
        long checksum = run(iterations, variant);
        long allocated = bean.getCurrentThreadAllocatedBytes() - before;
        System.out.printf(java.util.Locale.ROOT, "%s checksum=%d allocated=%d bytes (%.3f B/op)%n",
                args[0], checksum, allocated, (double) allocated / iterations);
    }
}
