import dev.rjc.runtime.bridge.NativeSignature;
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
            var add = NativeSignature.TWO_INTS.bind(symbols, "add");
            var combine = NativeSignature.TWO_INTS.bind(symbols, "combine");
            // A method that uses a Vec may fail: it returns the result structure.
            var vectorLookup = linker.downcallHandle(symbols.find(NativeSignature.CHECKED_SCALAR.symbol("vectorLookup")).orElseThrow(),
                    FunctionDescriptor.of(NativeSignature.RESULT_LAYOUT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG));
            for (int[] pair : new int[][]{{0, 0}, {1, -2}, {Integer.MAX_VALUE, 1}, {Integer.MIN_VALUE, -1}}) {
                int observed = (int) add.invokeExact(pair[0], pair[1]);
                int expected = NativeKernels.add(pair[0], pair[1]);
                if (observed != expected) throw new AssertionError(observed + " != " + expected);
                int combined = (int) combine.invokeExact(pair[0], pair[1]);
                if (combined != NativeKernels.combine(pair[0], pair[1])) throw new AssertionError("native helper graph");
                var result = (java.lang.foreign.MemorySegment) vectorLookup.invokeExact(
                        (java.lang.foreign.SegmentAllocator) library, (long) pair[0], (long) pair[1]);
                if (result.get(ValueLayout.JAVA_LONG, Long.BYTES) != NativeSignature.STATUS_OK) {
                    throw new AssertionError("native Vec lookup reported status " + result.get(ValueLayout.JAVA_LONG, Long.BYTES));
                }
                long lookedUp = result.get(ValueLayout.JAVA_LONG, 0);
                if (Math.toIntExact(lookedUp) != NativeKernels.vectorLookup(pair[0], pair[1])) {
                    throw new AssertionError("native Vec lookup");
                }
            }
            System.out.println("FFM scalar checks passed");
        }
    }
}
