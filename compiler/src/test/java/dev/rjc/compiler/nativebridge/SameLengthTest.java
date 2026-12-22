package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What {@code @SameLength} writes into the native function, and what the build refuses. Running it: RustSlices. */
class SameLengthTest {
    @TempDir Path directory;

    private String rust(String annotation, String parameters) throws Exception {
        Path source = Files.writeString(directory.resolve("Kernel.java"), """
                import dev.rjc.runtime.SameLength;
                import dev.rjc.rust.primitive.slice.SliceI32;
                import dev.rjc.rust.primitive.slice.SliceMutF64;
                public final class Kernel {
                    %s
                    public static long run(%s) { long total = 0; for (long i = 0; i < a.len(); i++) total += a.index(i); return total; }
                }
                """.formatted(annotation, parameters));
        return RustKernelEmitter.translate(source, true).rust();
    }

    @Test
    void comparesEachLengthWithTheFirstWhereTheFunctionStarts() throws Exception {
        String rust = rust("@SameLength({\"a\", \"b\", \"c\"})", "SliceI32 a, int n, SliceI32 b, SliceMutF64 c");
        assertTrue(rust.contains("""
                    if arg2.len() != arg0.len() {
                        __rjc_same_length("a, b, c", arg0.len(), arg2.len());
                    }
                    if arg3.len() != arg0.len() {
                        __rjc_same_length("a, b, c", arg0.len(), arg3.len());
                    }
                """), rust);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            @SameLength({"a"})          | SliceI32 a, SliceI32 b | at least two different parameters
            @SameLength({"a", "a"})     | SliceI32 a, SliceI32 b | at least two different parameters
            @SameLength({"a", "z"})     | SliceI32 a, SliceI32 b | names z, which is not a slice parameter of run
            @SameLength({"a", "n"})     | SliceI32 a, int n      | names n, which is not a slice parameter of run
            @SameLength({"a", "s"})     | SliceI32 a, String s   | names s, which is not a slice parameter of run
            """)
    void refusesWhatIsNotTwoSliceParameters(String annotation, String parameters, String reason) {
        var failure = assertThrows(UnsupportedJava.class, () -> rust(annotation, parameters));
        assertTrue(failure.getMessage().contains("@SameLength " + reason) || failure.getMessage().contains(reason), failure::getMessage);
    }
}
