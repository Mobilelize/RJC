import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.nio.file.Path;

public final class NativeInterop {
    public static void main(String[] args) throws Throwable {
        try (var library = Arena.ofConfined()) {
            var symbols = SymbolLookup.libraryLookup(Path.of(args[0]).toAbsolutePath(), library);
            var linker = java.lang.foreign.Linker.nativeLinker();
            var descriptor = FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT);
            var add = linker.downcallHandle(symbols.find("rjc_add").orElseThrow(), descriptor);
            var combine = linker.downcallHandle(symbols.find("rjc_combine").orElseThrow(), descriptor);
            var vectorLookup = linker.downcallHandle(symbols.find("__rjc_vectorLookup_vec").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
            for (int[] pair : new int[][]{{0, 0}, {1, -2}, {Integer.MAX_VALUE, 1}, {Integer.MIN_VALUE, -1}}) {
                int observed = (int) add.invokeExact(pair[0], pair[1]);
                int expected = NativeKernels.add(pair[0], pair[1]);
                if (observed != expected) throw new AssertionError(observed + " != " + expected);
                int combined = (int) combine.invokeExact(pair[0], pair[1]);
                if (combined != NativeKernels.combine(pair[0], pair[1])) throw new AssertionError("native helper graph");
                long lookedUp = (long) vectorLookup.invokeExact(pair[0], pair[1]);
                if (lookedUp == (1L << 32)) throw new OutOfMemoryError("native vector reservation failed");
                if (Math.toIntExact(lookedUp) != NativeKernels.vectorLookup(pair[0], pair[1])) {
                    throw new AssertionError("native Vec lookup");
                }
            }
            System.out.println("FFM scalar checks passed");
        }
    }
}
