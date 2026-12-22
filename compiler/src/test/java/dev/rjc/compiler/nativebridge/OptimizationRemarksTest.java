package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.bridge.NativeTarget;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The optimization report: rustc's remarks mapped to the Java method and loop they come from. */
class OptimizationRemarksTest {
    @TempDir Path directory;

    /** The mapping alone, from text in the form rustc prints: origin, innermost loop by indent, library code, duplicates. */
    @Test void remarksAreMappedToTheInnermostJavaLoop() {
        String rust = String.join("\n",
                "// rjc-origin C:\\src\\Kernel.java:3",               // 1
                "fn rjc_run(arg0: &[i32]) -> i64 {",                   // 2
                "    // rjc-loop 5",                                   // 3
                "    'l0: loop {",                                     // 4
                "        // rjc-loop 6",                               // 5
                "        'l1: loop {",                                 // 6
                "            total += 1;",                             // 7
                "        }",                                           // 8
                "        after();",                                    // 9
                "    }",                                               // 10
                "    done()",                                          // 11
                "}",                                                   // 12
                "");
        String printed = String.join("\n",
                "remark: C:\\work\\kernels.rs:7:0: loop not vectorized: unsafe dependent memory operations in loop",
                "remark: C:\\work\\kernels.rs:7:0: loop not vectorized",
                "remark: C:\\work\\kernels.rs:9:0: vectorized loop (vectorization width: 4, interleaved count: 2)",
                "remark: C:\\work\\kernels.rs:11:0: the cost-model indicates that interleaving is not beneficial",
                "remark: C:\\rust\\lib\\rustlib\\src\\rust\\library\\core\\src\\slice\\index.rs:231:0: loop not vectorized: cannot identify array bounds",
                "warning: something else");
        var remarks = OptimizationRemarks.read(rust, Path.of("C:\\work\\kernels.rs"), printed);
        assertEquals(4, remarks.size(), remarks.toString());
        var inner = remarks.get(0);
        assertEquals(OptimizationRemarks.Kind.MISSED, inner.kind());
        assertEquals("Kernel.java:6 (loop)", inner.where());
        assertEquals("Kernel.java:5 (loop)", remarks.get(1).where());
        assertEquals(OptimizationRemarks.Kind.DONE, remarks.get(1).kind());
        assertEquals("Kernel.java:3 (method)", remarks.get(2).where());
        assertEquals(OptimizationRemarks.Kind.NOTE, remarks.get(2).kind());
        assertEquals("core/src/slice/index.rs:231", remarks.get(3).library());
        assertNull(remarks.get(3).javaFile());
        String text = OptimizationRemarks.render(remarks);
        assertTrue(text.indexOf("Kernel.java:5") < text.indexOf("Kernel.java:6"), text);
        assertTrue(text.contains("In Rust library code that was inlined"), text);
    }

    /** A real build: a histogram that LLVM cannot vectorize, found at its Java loop, and a sum that it vectorizes. */
    @Test void aPackagedBuildReportsItsLoops() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path source = Files.writeString(directory.resolve("Kernel.java"), """
                package demo;
                import dev.rjc.rust.primitive.slice.SliceI32;
                public final class Kernel {
                    public static long sum(SliceI32 values) {
                        long total = 0;
                        for (int i = 0; i < values.len(); i++) total += values.index(i);
                        return total;
                    }
                    public static int count(SliceI32 values) {
                        int[] counts = new int[8];
                        for (int i = 0; i < values.len(); i++) counts[values.index(i) & 7]++;
                        return counts[0] + counts[7];
                    }
                }
                """);
        Path report = directory.resolve("remarks.txt");
        NativeJarPackager.build(source, directory.resolve("packaged"), System.getProperty("rjc.rustc", ""), List.of(host),
                "", false, List.of(), List.of(), NativeJarPackager.FFM, JniBoundary.RELEASE, ScopeConfig.standard(), report);
        String text = Files.readString(report);
        // The histogram cannot be vectorized: its remark is at the Java loop.
        assertTrue(text.lines().anyMatch(line -> line.startsWith("missed  Kernel.java:11 (loop): loop not vectorized")), text);
        // The sum is vectorized, but LLVM places the remark at the inlined index of the slice, in Rust's library: the text
        // remarks of stable rustc name only the innermost place, so this one is listed under library code.
        assertTrue(text.lines().anyMatch(line -> line.startsWith("done    Rust library core/src/slice/index.rs")), text);
    }
}
