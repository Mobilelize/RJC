package dev.rjc.compiler.frontend;

import dev.rjc.compiler.ir.OwnershipAnalysis;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class Stage1OwnershipIrTest {
    @TempDir Path dir;

    @Test void compilerEmitsTransferIntoPreviouslyMovedPlace() throws Exception {
        Path root = Path.of("..").toAbsolutePath().normalize();
        Path ir = dir.resolve("move-into.ir");
        String python = System.getProperty("os.name").startsWith("Windows") ? "python" : "python3";
        var process = new ProcessBuilder(python, root.resolve("compiler/rjc.py").toString(),
                root.resolve("examples/stage2_move_into.rjc").toString(), "-d", dir.resolve("classes").toString(),
                "--ownership-ir", ir.toString()).redirectErrorStream(true).start();
        String messages = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), messages);
        var graph = Stage1OwnershipIr.read(ir);
        assertTrue(graph.get(0).operations().stream().anyMatch(OwnershipAnalysis.TransferInto.class::isInstance));
        assertTrue(OwnershipAnalysis.analyze(graph).isEmpty(), OwnershipAnalysis.analyze(graph).toString());
    }

    @Test void compiledReinitializationReachesOwnershipAnalysis() throws Exception {
        Path root = Path.of("..").toAbsolutePath().normalize();
        Path ir = dir.resolve("reinitialize.ir");
        String python = System.getProperty("os.name").startsWith("Windows") ? "python" : "python3";
        var process = new ProcessBuilder(python, root.resolve("compiler/rjc.py").toString(),
                root.resolve("examples/stage2_reinitialize.rjc").toString(), "-d", dir.resolve("classes").toString(),
                "--ownership-ir", ir.toString()).redirectErrorStream(true).start();
        String messages = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), messages);
        var graph = Stage1OwnershipIr.read(ir);
        assertTrue(graph.get(0).operations().stream().anyMatch(OwnershipAnalysis.Initialize.class::isInstance));
        assertTrue(OwnershipAnalysis.analyze(graph).isEmpty(), OwnershipAnalysis.analyze(graph).toString());
        assertTrue(OwnershipAnalysis.analyzeDeterministic(graph).stream().anyMatch(d -> d.message().contains("unresolved allocation: first@4")));
    }

    @Test void compilerEmittedOperationsReachTheOwnershipAnalyzer() throws Exception {
        Path root = Path.of("..").toAbsolutePath().normalize();
        Path output = dir.resolve("classes");
        Path ir = dir.resolve("sample.ir");
        String python = System.getProperty("os.name").startsWith("Windows") ? "python" : "python3";
        var process = new ProcessBuilder(python, root.resolve("compiler/rjc.py").toString(),
                root.resolve("examples/stage1_move.rjc").toString(), "--class-name", "Stage1Move",
                "-d", output.toString(), "--ownership-ir", ir.toString()).redirectErrorStream(true).start();
        String messages = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), messages);
        var blocks = Stage1OwnershipIr.read(ir);
        assertTrue(blocks.get(0).operations().stream().anyMatch(OwnershipAnalysis.Transfer.class::isInstance));
        assertTrue(blocks.get(0).operations().stream().anyMatch(OwnershipAnalysis.Borrow.class::isInstance));
        assertTrue(OwnershipAnalysis.analyze(blocks).isEmpty());
        var diagnostics = OwnershipAnalysis.analyzeDeterministic(blocks);
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("exceptional edges are not yet lowered")));
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("unresolved allocation")));
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("unresolved allocation: borrow view")));
    }

    @Test void malformedAndIncompleteIrAreRejected() throws Exception {
        Path ir = dir.resolve("bad.ir");
        for (String text : java.util.List.of("wrong\n", "rjc-stage1-ir\t1\nown\t1\tx\n",
                "rjc-stage1-ir\t1\nbogus\t1\tx\nexit\t2\n",
                "rjc-stage1-ir\t1\nexit\t1\nown\t2\tx\n")) {
            Files.writeString(ir, text);
            assertThrows(IllegalArgumentException.class, () -> Stage1OwnershipIr.read(ir));
        }
    }

    @Test void rejectedStage1ProgramDoesNotEmitAnIrFile() throws Exception {
        Path root = Path.of("..").toAbsolutePath().normalize();
        Path ir = dir.resolve("rejected.ir");
        String python = System.getProperty("os.name").startsWith("Windows") ? "python" : "python3";
        var process = new ProcessBuilder(python, root.resolve("compiler/rjc.py").toString(),
                root.resolve("tests/negative/use_after_release.rjc").toString(), "-d", dir.resolve("classes").toString(),
                "--ownership-ir", ir.toString()).redirectErrorStream(true).start();
        String messages = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertNotEquals(0, process.waitFor(), messages);
        assertTrue(messages.contains("use of released buffer"), messages);
        assertFalse(Files.exists(ir));
    }

    @Test void inferredLoanEndsCanBeImportedIntoTheIr() throws Exception {
        Path root = Path.of("..").toAbsolutePath().normalize();
        Path source = dir.resolve("inferred.rjc");
        Files.writeString(source, "owned Buffer x = allocate(4);\nborrowed readonly BufferView v = x.borrow();\nprint(v.readInt(0));\nx.close();\n");
        Path ir = dir.resolve("inferred.ir");
        String python = System.getProperty("os.name").startsWith("Windows") ? "python" : "python3";
        var process = new ProcessBuilder(python, root.resolve("compiler/rjc.py").toString(), source.toString(),
                "-d", dir.resolve("classes").toString(), "--infer-view-lifetimes", "--ownership-ir", ir.toString())
                .redirectErrorStream(true).start();
        String messages = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), messages);
        assertTrue(Files.readString(ir).contains("end-inferred\t3\tv"));
        var graph = Stage1OwnershipIr.read(ir);
        assertTrue(OwnershipAnalysis.analyze(graph).isEmpty());
        assertTrue(graph.get(0).operations().stream().anyMatch(op -> op instanceof OwnershipAnalysis.End end
                && end.origin() == OwnershipAnalysis.EndOrigin.INFERRED && end.line() == 3));
        assertTrue(OwnershipAnalysis.analyzeComplete(graph).stream().anyMatch(d -> d.message().contains("exceptional edges are not yet lowered")));
    }

    @Test void nestedBorrowOperationsReachTheIr() throws Exception {
        Path root = Path.of("..").toAbsolutePath().normalize();
        Path ir = dir.resolve("nested.ir");
        String python = System.getProperty("os.name").startsWith("Windows") ? "python" : "python3";
        var process = new ProcessBuilder(python, root.resolve("compiler/rjc.py").toString(),
                root.resolve("examples/stage2_reborrow.rjc").toString(), "-d", dir.resolve("classes").toString(),
                "--ownership-ir", ir.toString()).redirectErrorStream(true).start();
        String messages = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), messages);
        var graph = Stage1OwnershipIr.read(ir);
        assertTrue(graph.get(0).operations().stream().anyMatch(OwnershipAnalysis.Reborrow.class::isInstance));
        assertTrue(OwnershipAnalysis.analyze(graph).isEmpty(), OwnershipAnalysis.analyze(graph).toString());
    }

    @Test void irOutputCannotOverwriteTheInputSource() throws Exception {
        Path root = Path.of("..").toAbsolutePath().normalize();
        Path source = dir.resolve("source.rjc");
        String contents = "owned Buffer x = allocate(4);\nx.close();\n";
        Files.writeString(source, contents);
        String python = System.getProperty("os.name").startsWith("Windows") ? "python" : "python3";
        var process = new ProcessBuilder(python, root.resolve("compiler/rjc.py").toString(), source.toString(),
                "-d", dir.resolve("classes").toString(), "--ownership-ir", source.toString()).redirectErrorStream(true).start();
        String messages = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertNotEquals(0, process.waitFor(), messages);
        assertTrue(messages.contains("conflicts with a source or generated file"), messages);
        assertEquals(contents, Files.readString(source));
    }
}
