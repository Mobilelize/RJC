import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/**
 * What the JVM-to-native call costs and how a Java int[] can reach native code: copied, or as a
 * heap segment of a critical call. Needs Java 22 or later. Argument: the path of the library
 * built from boundary.rs.
 */
public final class BoundaryBench {
    interface Body { long run() throws Throwable; }

    public static void main(String[] args) throws Throwable {
        var arena = Arena.global();
        var library = SymbolLookup.libraryLookup(Path.of(args[0]), arena);
        var linker = Linker.nativeLinker();
        var smallType = FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG);
        var sumType = FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG);
        MethodHandle small = linker.downcallHandle(library.find("small").orElseThrow(), smallType);
        MethodHandle smallCritical = linker.downcallHandle(library.find("small").orElseThrow(), smallType,
                Linker.Option.critical(false));
        MethodHandle sum = linker.downcallHandle(library.find("sum").orElseThrow(), sumType);
        MethodHandle sumCritical = linker.downcallHandle(library.find("sum").orElseThrow(), sumType,
                Linker.Option.critical(false));
        MethodHandle sumHeap = linker.downcallHandle(library.find("sum").orElseThrow(), sumType,
                Linker.Option.critical(true));

        int calls = 5_000_000;
        report("small java", calls, () -> { long s = 0; for (int i = 0; i < calls; i++) s += javaSmall(i, s); return s; });
        report("small downcall", calls, () -> { long s = 0; for (int i = 0; i < calls; i++) s += (long) small.invokeExact((long) i, s); return s; });
        report("small critical", calls, () -> { long s = 0; for (int i = 0; i < calls; i++) s += (long) smallCritical.invokeExact((long) i, s); return s; });

        for (int length : new int[] {16, 256, 4096, 65536, 1 << 20}) {
            int[] values = new int[length];
            for (int i = 0; i < length; i++) values[i] = i * 31 ^ 5;
            int rounds = Math.max(4, 40_000_000 / length);
            long units = (long) rounds * length;
            MemorySegment offHeap = arena.allocate(ValueLayout.JAVA_INT, length);
            MemorySegment.copy(values, 0, offHeap, ValueLayout.JAVA_INT, 0, length);
            MemorySegment scratch = arena.allocate(ValueLayout.JAVA_INT, length);
            String at = " n=" + length;
            report("java loop" + at, units, () -> { long s = 0; for (int r = 0; r < rounds; r++) s = s * 31 + javaSum(values); return s; });
            report("copy, new arena" + at, units, () -> { long s = 0; for (int r = 0; r < rounds; r++) {
                try (var local = Arena.ofConfined()) {
                    MemorySegment data = local.allocate(ValueLayout.JAVA_INT, length);
                    MemorySegment.copy(values, 0, data, ValueLayout.JAVA_INT, 0, length);
                    s = s * 31 + (long) sum.invokeExact(data, (long) length);
                } } return s; });
            report("copy, reused" + at, units, () -> { long s = 0; for (int r = 0; r < rounds; r++) {
                MemorySegment.copy(values, 0, scratch, ValueLayout.JAVA_INT, 0, length);
                s = s * 31 + (long) sum.invokeExact(scratch, (long) length); } return s; });
            report("heap, critical" + at, units, () -> { long s = 0; for (int r = 0; r < rounds; r++)
                s = s * 31 + (long) sumHeap.invokeExact(MemorySegment.ofArray(values), (long) length); return s; });
            report("off-heap" + at, units, () -> { long s = 0; for (int r = 0; r < rounds; r++)
                s = s * 31 + (long) sum.invokeExact(offHeap, (long) length); return s; });
            report("off-heap, critical" + at, units, () -> { long s = 0; for (int r = 0; r < rounds; r++)
                s = s * 31 + (long) sumCritical.invokeExact(offHeap, (long) length); return s; });
        }
    }

    private static long javaSmall(long a, long b) { return (a ^ (b << 7)) + 3; }

    private static long javaSum(int[] values) { long s = 0; for (int v : values) s += v; return s; }

    private static long first = Long.MIN_VALUE;
    private static String group = "";

    /** Six warm-up runs, then the best and the median of nine, per unit. Rows of one size must agree. */
    private static void report(String name, long units, Body body) throws Throwable {
        long checksum = 0;
        for (int warm = 0; warm < 6; warm++) checksum = body.run();
        long[] times = new long[9];
        for (int run = 0; run < times.length; run++) {
            long start = System.nanoTime();
            long result = body.run();
            times[run] = System.nanoTime() - start;
            if (result != checksum) throw new AssertionError(name + " is not deterministic");
        }
        String key = name.startsWith("small") ? "small" : name.substring(name.indexOf(" n="));
        if (!key.equals(group)) { group = key; first = checksum; }
        if (checksum != first) throw new AssertionError(name + " differs from the first row of its group");
        Arrays.sort(times);
        System.out.printf(Locale.ROOT, "%-30s best %8.3f  median %8.3f ns/unit%n",
                name, (double) times[0] / units, (double) times[times.length / 2] / units);
    }
}
