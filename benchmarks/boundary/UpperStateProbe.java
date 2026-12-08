import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Arena;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/**
 * Shows that the same native loop over the same Java array runs at two speeds, depending on the
 * JIT-compiled code that calls it: with the heap segment made once, or made for every call.
 * Needs Java 22 or later. Argument: the library built from upper_state.rs.
 */
public final class UpperStateProbe {
    interface Body { long run() throws Throwable; }

    public static void main(String[] args) throws Throwable {
        var library = SymbolLookup.libraryLookup(Path.of(args[0]), Arena.global());
        var type = FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG);
        for (String export : new String[] {"sum", "sum_cleared"}) {
            MethodHandle sum = Linker.nativeLinker().downcallHandle(library.find(export).orElseThrow(), type,
                    Linker.Option.critical(true));
            int length = 65536;
            int rounds = 600;
            int[] values = new int[length];
            for (int i = 0; i < length; i++) values[i] = i * 31 ^ 5;
            MemorySegment whole = MemorySegment.ofArray(values);
            Body once = () -> { long s = 0; for (int r = 0; r < rounds; r++)
                s = s * 31 + (long) sum.invokeExact(whole, (long) length); return s; };
            Body each = () -> { long s = 0; for (int r = 0; r < rounds; r++)
                s = s * 31 + (long) sum.invokeExact(MemorySegment.ofArray(values), (long) length); return s; };
            report(export + ", segment made once", (long) length * rounds, once);
            report(export + ", segment made per call", (long) length * rounds, each);
            report(export + ", segment made once, again", (long) length * rounds, once);
        }
    }

    private static void report(String name, long units, Body body) throws Throwable {
        long checksum = 0;
        for (int warm = 0; warm < 6; warm++) checksum = body.run();
        long[] times = new long[9];
        for (int run = 0; run < times.length; run++) {
            long start = System.nanoTime();
            if (body.run() != checksum) throw new AssertionError(name);
            times[run] = System.nanoTime() - start;
        }
        Arrays.sort(times);
        System.out.printf(Locale.ROOT, "%-42s best %6.3f  median %6.3f ns/element  checksum %d%n",
                name, (double) times[0] / units, (double) times[4] / units, checksum);
    }
}
