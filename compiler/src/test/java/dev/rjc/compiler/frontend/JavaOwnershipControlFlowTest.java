package dev.rjc.compiler.frontend;

import dev.rjc.compiler.ir.OwnershipAnalysis;
import dev.rjc.compiler.ir.OwnershipPlace;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class JavaOwnershipControlFlowTest {
    @TempDir Path dir;

    private java.util.List<Path> runtimeClasspath() throws Exception {
        return java.util.List.of(Path.of(dev.rjc.runtime.RjcBuffer.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
    }

    @Test void rejectsCopiedContractAnnotationsOnShadowRuntimeBytecode() throws Exception {
        Path fake = Files.writeString(dir.resolve("RjcOwnedBuffer.java"), """
                package dev.rjc.runtime;
                public final class RjcOwnedBuffer implements AutoCloseable {
                    public RjcOwnedBuffer(long size) {}
                    @RjcRuntimeContract("rjc.owned-buffer.read-int-and-close.v1")
                    public static int readIntAndClose(RjcOwnedBuffer owner, long offset) { return 0; }
                    @RjcRuntimeContract("rjc.owned-buffer.close.valid.v1")
                    @Override public void close() { throw new IllegalStateException(); }
                }
                """);
        var runtime = runtimeClasspath().getFirst();
        Path shadow = Files.createDirectory(dir.resolve("shadow"));
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-proc:none", "-classpath", runtime.toString(), "-d", shadow.toString(), fake.toString()));
        Path application = Files.writeString(dir.resolve("Application.java"), """
                import dev.rjc.runtime.RjcOwnedBuffer;
                class Application {
                    static void run() {
                        var owner = new RjcOwnedBuffer(4);
                        int value = RjcOwnedBuffer.readIntAndClose(owner, 0);
                    }
                }
                """);
        var valid = JavaOwnershipControlFlow.lower(application, "run", java.util.List.of(runtime));
        assertTrue(valid.errors().isEmpty(), valid.errors().toString());
        assertTrue(valid.blocks().stream().flatMap(block -> block.operations().stream()).anyMatch(op ->
                op instanceof OwnershipAnalysis.Access access && access.kind() == OwnershipAnalysis.AccessKind.RELEASE));
        var forged = JavaOwnershipControlFlow.lower(application, "run", java.util.List.of(shadow, runtime));
        assertTrue(forged.errors().isEmpty(), forged.errors().toString());
        assertTrue(forged.blocks().stream().flatMap(block -> block.operations().stream())
                .anyMatch(OwnershipAnalysis.UnknownEffect.class::isInstance));
        assertFalse(forged.blocks().stream().flatMap(block -> block.operations().stream()).anyMatch(op ->
                op instanceof OwnershipAnalysis.Access access && access.kind() == OwnershipAnalysis.AccessKind.RELEASE));
    }

    @Test void projectsOnlyProvenBufferSlotsAndPreservesWholeBufferBorrowChecks() throws Exception {
        Path source = dir.resolve("Slots.java");
        Files.writeString(source, """
                import dev.rjc.runtime.RjcBuffer;
                class Slots {
                    void f(long offset) {
                        try (var buffer = new RjcBuffer(8L)) {
                            buffer.writeInt(4, 7);
                            buffer.writeInt(2, 7);
                            buffer.writeInt(8, 7);
                            buffer.writeInt(offset, 7);
                            try (var view = buffer.borrow(false)) {
                                buffer.readInt(0);
                            }
                        }
                    }
                }
                """);
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var accesses = result.blocks().stream().flatMap(block -> block.operations().stream())
                .filter(OwnershipAnalysis.Access.class::isInstance).map(OwnershipAnalysis.Access.class::cast).toList();
        var writes = accesses.stream().filter(access -> access.kind() == OwnershipAnalysis.AccessKind.WRITE).toList();
        assertEquals(4, writes.size());
        assertEquals(3, writes.stream().filter(access -> access.location() instanceof OwnershipPlace.Whole).count());
        assertTrue(writes.stream().anyMatch(access -> access.location() instanceof OwnershipPlace.IntSlot slot
                && slot.byteOffset() == 4 && slot.byteSize() == 8));
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream()
                .anyMatch(finding -> finding.message().contains("READ_EXCLUSIVE conflicts with loan")));
    }

    @Test void primitiveExpressionsPreserveBufferOwnershipChecks() throws Exception {
        Path source = dir.resolve("BufferExpressions.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcOwnedBuffer; class BufferExpressions { void f(int offset, int value) { var x = new RjcOwnedBuffer(4 + 4); var view = x.borrow(false); x.writeInt(offset + 4, value * 2); view.close(); x.close(); x.readInt(offset); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("WRITE conflicts with loan")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("use of possibly released x@")), findings.toString());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("unmodeled Java EXPRESSION_STATEMENT")), findings.toString());
    }

    @Test void sideEffectingArgumentsRemainUnresolved() throws Exception {
        Path source = dir.resolve("SideEffects.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class SideEffects { void f(int offset) { var x = new RjcBuffer(4); x.writeInt(offset++, 3); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("unverified Java call effects")));
    }

    @Test void unitAuditAnalyzesOverloadsConstructorsAndNestedMethods() throws Exception {
        Path source = dir.resolve("WholeUnit.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcOwnedBuffer; class WholeUnit { WholeUnit() {} void f() { var x = new RjcOwnedBuffer(4); var y = x.move(); x.readInt(0); y.close(); } void f(int n) {} static class Inner { void g() {} } }");
        var result = JavaOwnershipControlFlow.lowerAll(source, runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertEquals(4, result.methods().size(), result.methods().toString());
        assertEquals(2, result.methods().stream().filter(m -> m.name().contains(".f(")).count());
        var findings = result.methods().stream().flatMap(m -> OwnershipAnalysis.analyzeComplete(m.blocks()).stream()).toList();
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("use of possibly moved x@")), findings.toString());
        assertTrue(result.limitations().stream().anyMatch(s -> s.contains("field and initializer")));
    }

    @Test void unitAuditFailsClosedEvenWithoutMethods() throws Exception {
        Path source = dir.resolve("NoMethods.java");
        Files.writeString(source, "class NoMethods { static int x = 1; }");
        var out = new java.io.ByteArrayOutputStream();
        var err = new java.io.ByteArrayOutputStream();
        int status = JavaOwnershipUnitAudit.run(new String[]{source.toString()}, new java.io.PrintStream(out), new java.io.PrintStream(err));
        assertEquals(1, status);
        assertTrue(out.toString().contains("unit coverage incomplete"), out.toString());
    }

    @Test void unitAuditLocatesFieldsInitializersLambdasAndExternalBodies() throws Exception {
        Path source = dir.resolve("UnresolvedUnit.java");
        Files.writeString(source, "abstract class UnresolvedUnit {\n"
                + " int value = 1;\n"
                + " static { System.out.println(1); }\n"
                + " { value++; }\n"
                + " abstract void external();\n"
                + " void f() { Runnable r = () -> System.out.println(value); }\n"
                + "}\n");
        var result = JavaOwnershipControlFlow.lowerAll(source, runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var issues = result.issues();
        assertTrue(issues.stream().anyMatch(i -> i.line() == 2 && i.message().contains("field ownership and initializer")), issues.toString());
        assertTrue(issues.stream().anyMatch(i -> i.line() == 3 && i.message().contains("static initializer")), issues.toString());
        assertTrue(issues.stream().anyMatch(i -> i.line() == 4 && i.message().contains("instance initializer")), issues.toString());
        assertTrue(issues.stream().anyMatch(i -> i.line() == 5 && i.message().contains("method body unavailable")), issues.toString());
        assertTrue(issues.stream().anyMatch(i -> i.line() == 6 && i.message().contains("lambda capture")), issues.toString());
    }

    @Test void explicitJavaOwnerMoveLowersToTransferAndDetectsUseAfterMove() throws Exception {
        Path source = dir.resolve("OwnedMove.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcOwnedBuffer; class OwnedMove { void f() { var x = new RjcOwnedBuffer(4); var y = x.move(); x.readInt(0); y.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(result.blocks().stream().flatMap(b -> b.operations().stream()).anyMatch(OwnershipAnalysis.Transfer.class::isInstance));
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("use of possibly moved x@")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("incomplete")), findings.toString());
    }

    @Test void explicitJavaOwnerMoveWithLiveViewIsDiagnosed() throws Exception {
        Path source = dir.resolve("OwnedBorrow.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcOwnedBuffer; class OwnedBorrow { void f() { var x = new RjcOwnedBuffer(4); var view = x.borrow(false); var y = x.move(); view.close(); y.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("transfer conflicts with loan")), findings.toString());
    }

    @Test void explicitJavaOwnerNestedBorrowChecksParentSuspension() throws Exception {
        Path source = dir.resolve("OwnedNestedBorrow.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcOwnedBuffer; class OwnedNestedBorrow { void f() { var x = new RjcOwnedBuffer(4); var parent = x.borrow(true); var child = parent.borrow(false); parent.writeInt(0, 1); child.close(); parent.close(); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(result.blocks().stream().flatMap(b -> b.operations().stream()).anyMatch(OwnershipAnalysis.Reborrow.class::isInstance));
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("loan access conflicts with reborrow child@")), findings.toString());
    }

    @Test void javaAliasObservesMovedOwnerState() throws Exception {
        Path source = dir.resolve("OwnedAlias.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcOwnedBuffer; class OwnedAlias { void f() { var x = new RjcOwnedBuffer(4); var alias = x; var y = x.move(); alias.readInt(0); y.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("use of possibly moved x@")), findings.toString());
    }

    @Test void separatelyAssignedAliasObservesMoveAndDoesNotCreateOwner() throws Exception {
        Path source = dir.resolve("AssignedAlias.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcOwnedBuffer; class AssignedAlias { void f() { var x = new RjcOwnedBuffer(4); RjcOwnedBuffer alias; alias = x; var y = x.move(); alias.readInt(0); y.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("use of possibly moved x@")), findings.toString());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("untracked owner: alias@") || d.message().contains("unverified Java call effects")), findings.toString());
    }

    @Test void separatelyAssignedAliasToInputRetainsReadOnlyContract() throws Exception {
        Path source = dir.resolve("AssignedInputAlias.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class AssignedInputAlias { void f(RjcBuffer x) { RjcBuffer alias; alias = x; alias.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("read-only input does not permit RELEASE: x@")), findings.toString());
    }

    @Test void separatelyAssignedViewAliasSharesTheLoanState() throws Exception {
        Path source = dir.resolve("AssignedViewAlias.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class AssignedViewAlias { void f() { var x = new RjcBuffer(4); var view = x.borrow(false); RjcBuffer.View alias; alias = view; alias.close(); view.readInt(0); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("loan may not be active: view@")), findings.toString());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("unresolved loan reference: alias@")), findings.toString());
    }

    @Test void repeatedlyAssignedAliasRemainsUnresolved() throws Exception {
        Path source = dir.resolve("RepeatedAlias.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class RepeatedAlias { void f(boolean condition) { var x = new RjcBuffer(4); RjcBuffer alias; alias = x; if (condition) alias = x; alias.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("unmodeled Java EXPRESSION_STATEMENT")), findings.toString());
    }

    @Test void tryWithResourcesCanCloseMovedFromOwnerHandle() throws Exception {
        Path source = dir.resolve("MovedCleanup.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcOwnedBuffer; class MovedCleanup { void f() { try (var x = new RjcOwnedBuffer(4)) { var alias = x; try (var y = x.move()) { y.readInt(0); } } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(result.blocks().stream().flatMap(b -> b.operations().stream()).anyMatch(OwnershipAnalysis.CloseIfOwned.class::isInstance));
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("use of possibly moved x@")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("incomplete")));
    }

    @Test void closingMovedAliasDoesNotCloseDestination() throws Exception {
        Path source = dir.resolve("MovedAliasCleanup.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcOwnedBuffer; class MovedAliasCleanup { void f() { var x = new RjcOwnedBuffer(4); var alias = x; var y = x.move(); alias.close(); y.readInt(0); y.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("use of possibly moved x@") || d.message().contains("use of possibly released y@")), findings.toString());
    }

    @Test void explicitMoveIntoReleasedJavaBindingLowersToTransferInto() throws Exception {
        Path source = dir.resolve("OwnedMoveInto.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcOwnedBuffer; class OwnedMoveInto { void f() { var x = new RjcOwnedBuffer(4); x.close(); var y = new RjcOwnedBuffer(4); x = y.move(); x.readInt(0); y.readInt(0); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(result.blocks().stream().flatMap(b -> b.operations().stream()).anyMatch(OwnershipAnalysis.TransferInto.class::isInstance));
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("use of possibly moved y@")), findings.toString());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("use of possibly released x@") || d.message().contains("ownership may already be active: x@")), findings.toString());
    }

    @Test void explicitMoveIntoLiveJavaBindingAndBorrowedSourceIsDiagnosed() throws Exception {
        Path source = dir.resolve("OwnedMoveConflict.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcOwnedBuffer; class OwnedMoveConflict { void f() { var x = new RjcOwnedBuffer(4); var y = new RjcOwnedBuffer(4); var view = y.borrow(false); x = y.move(); view.close(); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("ownership may already be active: x@")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("transfer conflicts with loan")), findings.toString());
    }

    @Test void readOnlyBufferParameterDoesNotCreateLocalCleanupObligation() throws Exception {
        Path source = dir.resolve("ReadParameter.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class ReadParameter { int f(RjcBuffer x) { return x.readInt(0); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("resource may remain owned")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("incomplete")), findings.toString());
    }

    @Test void bufferParameterMutationAndReleaseNeedAContract() throws Exception {
        Path source = dir.resolve("WriteParameter.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class WriteParameter { void f(RjcBuffer x) { x.writeInt(0, 2); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("read-only input does not permit WRITE")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("read-only input does not permit RELEASE")), findings.toString());
    }

    @Test void exclusiveBorrowOfBufferParameterNeedsAContract() throws Exception {
        Path source = dir.resolve("BorrowParameter.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class BorrowParameter { void f(RjcBuffer x) { var v = x.borrow(true); v.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("exclusive borrow of read-only input")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("unverified input contract")), findings.toString());
    }

    @Test void stableParameterAliasKeepsReadOnlyInputPolicy() throws Exception {
        Path source = dir.resolve("ParameterAlias.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class ParameterAlias { void f(RjcBuffer x) { var alias = x; alias.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("read-only input does not permit RELEASE: x@")), findings.toString());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("reference alias requires")), findings.toString());
    }

    @Test void analysisLeavesOrdinaryJavaSourceAndExecutionUnchanged() throws Exception {
        Path source = dir.resolve("Compatibility.java");
        String text = "import dev.rjc.runtime.RjcBuffer; public class Compatibility { static int work() { try (var x = new RjcBuffer(4)) { x.writeInt(0, 42); return x.readInt(0); } } public static void main(String[] args) { System.out.println(work()); } }";
        Files.writeString(source, text);
        Path classes = dir.resolve("classes");
        Files.createDirectories(classes);
        var compile = new ProcessBuilder("javac", "-cp", runtimeClasspath().get(0).toString(), "-d", classes.toString(), source.toString())
                .redirectErrorStream(true).start();
        String compileOutput = new String(compile.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, compile.waitFor(), compileOutput);
        String classpath = classes + java.io.File.pathSeparator + runtimeClasspath().get(0);
        var before = new ProcessBuilder("java", "-Xverify:all", "-cp", classpath, "Compatibility").redirectErrorStream(true).start();
        String beforeOutput = new String(before.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, before.waitFor(), beforeOutput);
        var result = JavaOwnershipControlFlow.lower(source, "work", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertEquals(text, Files.readString(source));
        var after = new ProcessBuilder("java", "-Xverify:all", "-cp", classpath, "Compatibility").redirectErrorStream(true).start();
        String afterOutput = new String(after.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, after.waitFor(), afterOutput);
        assertEquals("42\n", beforeOutput.replace("\r\n", "\n"));
        assertEquals(beforeOutput, afterOutput);
    }

    private Path fixture(String name) throws Exception {
        var output = dir.resolve(name);
        try (var input = getClass().getResourceAsStream("/stage2/" + name + ".txt")) {
            assertNotNull(input);
            Files.copy(input, output);
        }
        return output;
    }

    @Test void rustComparableBorrowFixturesHaveExpectedConflictResults() throws Exception {
        var invalid = JavaOwnershipControlFlow.lower(fixture("BorrowConflict.java"), "f", runtimeClasspath());
        var valid = JavaOwnershipControlFlow.lower(fixture("BorrowSequence.java"), "f", runtimeClasspath());
        assertTrue(invalid.errors().isEmpty(), invalid.errors().toString());
        assertTrue(valid.errors().isEmpty(), valid.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(invalid.blocks()).stream().anyMatch(d -> d.message().contains("conflicts with loan")));
        assertFalse(OwnershipAnalysis.analyzeComplete(valid.blocks()).stream().anyMatch(d -> d.message().contains("conflicts with loan")));
        assertTrue(OwnershipAnalysis.analyzeComplete(valid.blocks()).stream().anyMatch(d -> d.message().contains("incomplete")));
    }

    @Test void lowersFinallyForExceptionalAndReturnPaths() throws Exception {
        Path source = dir.resolve("Cleanup.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class Cleanup { void f(boolean flag) { var x = new RjcBuffer(4); try { if (flag) return; x.writeInt(0, 1); } finally { x.close(); } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var blocks = result.blocks();
        var write = blocks.stream().filter(b -> b.operations().stream().anyMatch(op -> op instanceof OwnershipAnalysis.Access a
                && a.kind() == OwnershipAnalysis.AccessKind.WRITE)).findFirst().orElseThrow();
        var edge = write.operations().stream().filter(OwnershipAnalysis.MayThrow.class::isInstance)
                .map(OwnershipAnalysis.MayThrow.class::cast).findFirst().orElseThrow();
        assertTrue(blocks.get(edge.cleanupBlock()).operations().stream().anyMatch(op -> op instanceof OwnershipAnalysis.Access a
                && a.kind() == OwnershipAnalysis.AccessKind.RELEASE));
        assertTrue(blocks.stream().filter(b -> b.operations().stream().anyMatch(op -> op instanceof OwnershipAnalysis.Access a
                && a.kind() == OwnershipAnalysis.AccessKind.RELEASE)).count() >= 3);
        assertTrue(OwnershipAnalysis.analyzeComplete(blocks).stream().anyMatch(d -> d.message().contains("incomplete")));
    }

    @Test void finallyRunsOnBreakAndContinueEdges() throws Exception {
        Path source = dir.resolve("LoopCleanup.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class LoopCleanup { void f(boolean flag) { var x = new RjcBuffer(4); while (flag) { try { if (flag) break; continue; } finally { x.close(); } } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var cleanupBlocks = result.blocks().stream().filter(b -> b.operations().stream().anyMatch(op ->
                op instanceof OwnershipAnalysis.Access a && a.kind() == OwnershipAnalysis.AccessKind.RELEASE)).toList();
        assertEquals(5, cleanupBlocks.size());
        assertTrue(cleanupBlocks.stream().map(b -> b.successors().get(0)).distinct().count() >= 4);
    }

    @Test void tryWithResourcesClosesViewsBeforeOwnersOnFailure() throws Exception {
        Path source = dir.resolve("Resources.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class Resources { void f() { try (var owner = new RjcBuffer(4); var view = owner.borrow(false)) { view.readInt(0); } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var blocks = result.blocks();
        var read = blocks.stream().filter(b -> b.operations().stream().anyMatch(op -> op instanceof OwnershipAnalysis.LoanAccess a
                && a.kind() == OwnershipAnalysis.LoanAccessKind.READ)).findFirst().orElseThrow();
        var exceptional = read.operations().stream().filter(OwnershipAnalysis.MayThrow.class::isInstance)
                .map(OwnershipAnalysis.MayThrow.class::cast).findFirst().orElseThrow();
        var closeView = blocks.get(exceptional.cleanupBlock());
        assertTrue(closeView.operations().stream().anyMatch(OwnershipAnalysis.End.class::isInstance));
        var closeOwner = blocks.get(closeView.successors().get(0));
        assertTrue(closeOwner.operations().stream().anyMatch(op -> op instanceof OwnershipAnalysis.Access a
                && a.kind() == OwnershipAnalysis.AccessKind.RELEASE));
        var closeFailure = closeView.operations().stream().filter(OwnershipAnalysis.MayThrow.class::isInstance)
                .map(OwnershipAnalysis.MayThrow.class::cast).findFirst().orElseThrow();
        assertTrue(blocks.get(closeFailure.cleanupBlock()).operations().stream().anyMatch(op ->
                op instanceof OwnershipAnalysis.Access a && a.kind() == OwnershipAnalysis.AccessKind.RELEASE));
        assertTrue(OwnershipAnalysis.analyzeComplete(blocks).stream().anyMatch(d -> d.message().contains("incomplete")));
    }

    @Test void failingLaterResourceInitializationClosesEarlierResource() throws Exception {
        Path source = dir.resolve("PartialResources.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class PartialResources { void f() { try (var first = new RjcBuffer(4); var second = new RjcBuffer(4)) {} } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var blocks = result.blocks();
        var second = blocks.stream().filter(b -> b.operations().stream().anyMatch(op -> op instanceof OwnershipAnalysis.Own own
                && own.place().startsWith("second@"))).findFirst().orElseThrow();
        var exceptional = second.operations().stream().filter(OwnershipAnalysis.MayThrow.class::isInstance)
                .map(OwnershipAnalysis.MayThrow.class::cast).findFirst().orElseThrow();
        assertTrue(blocks.get(exceptional.cleanupBlock()).operations().stream().anyMatch(op -> op instanceof OwnershipAnalysis.Access a
                && a.kind() == OwnershipAnalysis.AccessKind.RELEASE && a.place().startsWith("first@")));
    }

    @Test void unknownTryResourcesRemainUnresolved() throws Exception {
        Path source = dir.resolve("UnknownResources.java");
        Files.writeString(source, "class UnknownResources { void f(AutoCloseable x) throws Exception { try (x) {} } }");
        var result = JavaOwnershipControlFlow.lower(source, "f");
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("unmodeled Java TRY")));
    }

    @Test void catchSelectionRemainsUnresolved() throws Exception {
        Path source = dir.resolve("Catch.java");
        Files.writeString(source, "class Catch { void f() { try { throw new IllegalStateException(); } catch (Exception e) {} } }");
        var result = JavaOwnershipControlFlow.lower(source, "f");
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("catch selection unresolved")));
    }

    @Test void exceptionalOperationCanReachCatchAndFinally() throws Exception {
        Path source = dir.resolve("CaughtCleanup.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class CaughtCleanup { void f() { var x = new RjcBuffer(4); try { x.writeInt(0, 1); } catch (RuntimeException ex) { x.writeInt(0, 2); } finally { x.close(); } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var blocks = result.blocks();
        var dispatch = blocks.stream().filter(b -> b.operations().stream().anyMatch(op ->
                op instanceof OwnershipAnalysis.UnknownEffect u && u.description().contains("catch selection unresolved"))).findFirst().orElseThrow();
        assertEquals(2, dispatch.successors().size());
        assertTrue(dispatch.successors().stream().map(blocks::get).anyMatch(b -> b.operations().stream().anyMatch(op ->
                op instanceof OwnershipAnalysis.Access a && a.kind() == OwnershipAnalysis.AccessKind.WRITE)));
        assertTrue(dispatch.successors().stream().map(blocks::get).anyMatch(b -> b.operations().stream().anyMatch(op ->
                op instanceof OwnershipAnalysis.Access a && a.kind() == OwnershipAnalysis.AccessKind.RELEASE)));
    }

    @Test void cliReportsOwnershipDiagnosticAndIncompleteCoverage() throws Exception {
        Path source = dir.resolve("Cli.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class Cli { void f() { var x = new RjcBuffer(4); x.close(); x.readInt(0); } }");
        var output = new java.io.ByteArrayOutputStream();
        var errors = new java.io.ByteArrayOutputStream();
        try (var out = new java.io.PrintStream(output); var err = new java.io.PrintStream(errors)) {
            assertEquals(1, JavaOwnershipControlFlow.run(new String[]{source.toString(), "f", runtimeClasspath().get(0).toString()}, out, err));
            assertTrue(output.toString().contains("use of possibly released x (declared at line 1)"), output.toString());
            assertTrue(output.toString().contains("exceptional control flow are incomplete"), output.toString());
            output.reset();
            assertEquals(1, JavaOwnershipControlFlow.run(new String[]{"--deterministic", source.toString(), "f", runtimeClasspath().get(0).toString()}, out, err));
            assertTrue(output.toString().contains("unresolved allocation"), output.toString());
        }
    }

    @Test void lowersRealBufferOperationsAcrossJavaBranches() throws Exception {
        Path source = dir.resolve("Resources.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class Resources { void f(boolean flag) { RjcBuffer x = new RjcBuffer(4); if (flag) { x.close(); } x.writeInt(0, 1); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var diagnostics = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("use of possibly released x@")), diagnostics.toString());
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("exceptional control flow are incomplete")));
    }

    @Test void lowersRealBorrowOperationsAndRejectsConflicts() throws Exception {
        Path source = dir.resolve("Borrows.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class Borrows { void f() { var x = new RjcBuffer(4); var a = x.borrow(false); var b = x.borrow(true); a.close(); b.close(); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var diagnostics = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("conflicts with loan")), diagnostics.toString());
        var allocations = result.blocks().stream().flatMap(b -> b.operations().stream())
                .filter(OwnershipAnalysis.Allocation.class::isInstance).map(OwnershipAnalysis.Allocation.class::cast).toList();
        assertEquals(3, allocations.size());
        assertTrue(allocations.stream().allMatch(a -> a.kind() == OwnershipAnalysis.AllocationKind.UNRESOLVED));
        assertEquals(3, OwnershipAnalysis.analyzeDeterministic(result.blocks()).stream()
                .filter(d -> d.message().contains("unresolved allocation")).count());
    }

    @Test void vectorSharedSliceBlocksDirectOwnerReadsAndWrites() throws Exception {
        Path source = dir.resolve("VectorBorrow.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcIntVector; class VectorBorrow { void f() { var v = new RjcIntVector(); v.push(1); var s = v.borrow(0, 1, false); v.get(0); v.push(2); s.close(); v.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var diagnostics = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("READ_EXCLUSIVE conflicts with loan s@")), diagnostics.toString());
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("WRITE conflicts with loan s@")), diagnostics.toString());
        assertFalse(diagnostics.stream().anyMatch(d -> d.message().contains("unmodeled Java VARIABLE")), diagnostics.toString());
    }

    @Test void vectorStructuralMutationDuringBorrowIsRejected() throws Exception {
        Path source = dir.resolve("VectorMutation.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcIntVector; class VectorMutation { void f() { var v = new RjcIntVector(); v.push(1); var s = v.borrow(0, 1, false); int removed = v.remove(0); s.close(); v.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("WRITE conflicts with loan s@")));
    }

    @Test void vectorArrayTransfersPreserveBorrowChecksAndUnknownEffects() throws Exception {
        Path source = dir.resolve("VectorTransfer.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcIntVector; class VectorTransfer { void f(int[] a) { var v = new RjcIntVector(); var s = v.borrow(0, 0, false); v.extendFrom(a, 0, 0); v.copyInto(a, 0); s.close(); v.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("WRITE conflicts with loan s@")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("READ_EXCLUSIVE conflicts with loan s@")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("managed array transfer effects unresolved")), findings.toString());
        assertEquals(2, OwnershipAnalysis.analyzeDeterministic(result.blocks()).stream()
                .filter(d -> d.message().contains("unresolved allocation: array segment wrapper")).count());
    }

    @Test void vectorSharedSliceRejectsMutationAndTracksCleanup() throws Exception {
        Path source = dir.resolve("VectorSlice.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcIntVector; class VectorSlice { void f() { try (var v = new RjcIntVector(); var s = v.borrow(0, 0, false)) { s.set(0, 1); } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var diagnostics = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("cannot write through shared loan: s@")), diagnostics.toString());
        assertFalse(diagnostics.stream().anyMatch(d -> d.message().contains("unmodeled Java TRY")), diagnostics.toString());
    }

    @Test void vectorSliceReborrowSuspendsItsParent() throws Exception {
        Path source = dir.resolve("NestedVectorSlice.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcIntVector; class NestedVectorSlice { void f() { try (var v = new RjcIntVector(); var p = v.borrow(0, 0, true); var c = p.borrow(0, 0, false)) { p.size(); } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("loan access conflicts with reborrow c@")), findings.toString());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("unmodeled Java TRY")), findings.toString());
    }

    @Test void reborrowOfSplitHalfIsConnectedToGroupedLoan() throws Exception {
        Path source = dir.resolve("SplitReborrow.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcIntVector; class SplitReborrow { void f() { try (var v = new RjcIntVector(); var s = v.splitAtMutable(0); var c = s.left().borrow(0, 0, true)) { c.size(); } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var reborrow = result.blocks().stream().flatMap(b -> b.operations().stream())
                .filter(OwnershipAnalysis.Reborrow.class::isInstance).map(OwnershipAnalysis.Reborrow.class::cast).findFirst().orElseThrow();
        assertTrue(reborrow.parent().startsWith("s@"));
        assertDoesNotThrow(() -> OwnershipAnalysis.analyzeComplete(result.blocks()));
    }

    @Test void vectorSplitTracksOneExclusiveGroupedLoan() throws Exception {
        Path source = dir.resolve("VectorSplit.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcIntVector; class VectorSplit { void f() { var v = new RjcIntVector(); try (var s = v.splitAtMutable(0)) { s.left().size(); s.right().size(); v.get(0); } v.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("READ_EXCLUSIVE conflicts with loan s@")), findings.toString());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("unmodeled Java VARIABLE")), findings.toString());
    }

    @Test void individualSplitHalfCloseRemainsUnresolved() throws Exception {
        Path source = dir.resolve("HalfClose.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcIntVector; class HalfClose { void f() { var v = new RjcIntVector(); var s = v.splitAtMutable(0); s.left().close(); s.close(); v.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("unverified Java call effects")), findings.toString());
    }

    @Test void directSplitHalfWritesUseTheGroupedLoan() throws Exception {
        Path source = dir.resolve("SplitWrites.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcIntVector; class SplitWrites { void f() { var v = new RjcIntVector(); v.push(1); v.push(2); try (var s = v.splitAtMutable(1)) { s.left().set(0, 3); s.right().set(0, 4); } v.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        long writes = result.blocks().stream().flatMap(b -> b.operations().stream())
                .filter(op -> op instanceof OwnershipAnalysis.LoanAccess a && a.kind() == OwnershipAnalysis.LoanAccessKind.WRITE).count();
        assertEquals(2, writes);
        assertFalse(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("unverified Java call effects")));
    }

    @Test void vectorParameterReadIsNotMistakenForMutation() throws Exception {
        Path source = dir.resolve("VectorParameter.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcIntVector; class VectorParameter { int f(RjcIntVector v) { return v.get(0); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("unverified input contract")), findings.toString());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("read-only input does not permit")), findings.toString());
    }

    @Test void unknownReturnedViewProducesDiagnosticsInsteadOfAnAnalyzerFailure() throws Exception {
        Path source = dir.resolve("UnknownView.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class UnknownView { RjcBuffer.View obtain() { return null; } void f() { var v = obtain(); v.readInt(0); v.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = assertDoesNotThrow(() -> OwnershipAnalysis.analyzeComplete(result.blocks()));
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("unresolved loan reference: v@")), findings.toString());
    }

    @Test void sourceLoopCarriesPossiblyLiveLoansAcrossIterations() throws Exception {
        Path source = dir.resolve("LoopBorrow.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class LoopBorrow { void f(boolean flag) { var x = new RjcBuffer(4); while (flag) { var v = x.borrow(true); continue; } x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("conflicts with loan")));
    }

    @Test void sourceLoopCanReborrowAfterClosingEachView() throws Exception {
        Path source = dir.resolve("LoopSafe.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class LoopSafe { void f(boolean flag) { var x = new RjcBuffer(4); while (flag) { var v = x.borrow(true); v.close(); continue; } x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertFalse(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("conflicts with loan")));
    }

    @Test void forLoopContinueRunsUpdatesBeforeRechecking() throws Exception {
        Path source = dir.resolve("ForLoop.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class ForLoop { void f(boolean flag) { var x = new RjcBuffer(4); for (; flag; x.writeInt(0, 1)) { x.close(); continue; } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("use of possibly released x@")));
    }

    @Test void doWhileBodyRunsBeforeItsCondition() throws Exception {
        Path source = dir.resolve("DoLoop.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class DoLoop { void f(boolean flag) { var x = new RjcBuffer(4); do { x.close(); } while (flag); x.readInt(0); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("use of possibly released x@")));
    }

    @Test void switchFallthroughCarriesReleaseIntoNextCase() throws Exception {
        Path source = dir.resolve("Fallthrough.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class Fallthrough { void f(int n) { var x = new RjcBuffer(4); switch (n) { case 0: x.close(); case 1: x.readInt(0); break; default: break; } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("use of possibly released x@")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("switch selector and labels unresolved")), findings.toString());
    }

    @Test void switchRulesDoNotFallThrough() throws Exception {
        Path source = dir.resolve("SwitchRules.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class SwitchRules { void f(int n) { var x = new RjcBuffer(4); switch (n) { case 0 -> x.close(); case 1 -> x.readInt(0); default -> {} } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("use of possibly released x@")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("switch selector and labels unresolved")));
    }

    @Test void lowersSeparateDeclarationAndInitialization() throws Exception {
        Path source = dir.resolve("Initialization.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class Initialization { void f() { RjcBuffer x; x = new RjcBuffer(4); x.close(); x.readInt(0); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var diagnostics = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("use of possibly released x@")), diagnostics.toString());
        assertFalse(diagnostics.stream().anyMatch(d -> d.message().contains("unmodeled Java VARIABLE")), diagnostics.toString());
    }

    @Test void uninitializedDeclarationDoesNotCreateAnExceptionalExit() throws Exception {
        Path source = dir.resolve("DeclarationFlow.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class DeclarationFlow { void f() { RjcBuffer x; x = new RjcBuffer(4); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var declaration = result.blocks().stream().filter(b -> b.operations().stream().anyMatch(OwnershipAnalysis.Declare.class::isInstance)).findFirst().orElseThrow();
        assertFalse(declaration.operations().stream().anyMatch(OwnershipAnalysis.MayThrow.class::isInstance));
        var initialization = result.blocks().stream().filter(b -> b.operations().stream().anyMatch(OwnershipAnalysis.Initialize.class::isInstance)).findFirst().orElseThrow();
        assertTrue(initialization.operations().stream().anyMatch(OwnershipAnalysis.MayThrow.class::isInstance));
    }

    @Test void lowersAlternativeInitializationsOfOneJavaLocal() throws Exception {
        Path source = dir.resolve("BranchInitialization.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class BranchInitialization { void f(boolean c) { RjcBuffer x; if (c) x = new RjcBuffer(4); else x = new RjcBuffer(8); x.readInt(0); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var ops = result.blocks().stream().flatMap(b -> b.operations().stream()).toList();
        assertEquals(1, ops.stream().filter(OwnershipAnalysis.Declare.class::isInstance).count());
        assertEquals(2, ops.stream().filter(OwnershipAnalysis.Initialize.class::isInstance).count());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("duplicate owner introduction") || d.message().contains("owner may not be initialized") || d.message().contains("ownership may already be active")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("incomplete")));
    }

    @Test void rejectsRepeatedInitializationRatherThanLosingPriorOwnership() throws Exception {
        Path source = dir.resolve("Reinitialization.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class Reinitialization { void f() { RjcBuffer x = new RjcBuffer(4); x = new RjcBuffer(4); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("ownership may already be active")));
    }

    @Test void lowersNewBufferAfterExplicitRelease() throws Exception {
        Path source = dir.resolve("ReinitializeAfterClose.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class ReinitializeAfterClose { void f() { RjcBuffer x = new RjcBuffer(4); x.close(); x = new RjcBuffer(4); x.writeInt(0, 7); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(result.blocks().stream().flatMap(b -> b.operations().stream()).anyMatch(OwnershipAnalysis.Initialize.class::isInstance));
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("use of possibly released") || d.message().contains("ownership may already be active")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("incomplete")), findings.toString());
    }

    @Test void referenceAssignmentDoesNotSilentlyBecomeAMove() throws Exception {
        Path source = dir.resolve("Aliases.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class Aliases { void f() { var x = new RjcBuffer(4); RjcBuffer y = x; y.close(); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var diagnostics = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("use of possibly released x@")), diagnostics.toString());
        assertFalse(diagnostics.stream().anyMatch(d -> d.message().contains("reference alias requires verified immutable bindings")), diagnostics.toString());
    }

    @Test void reboundLocalAliasesRemainUnresolved() throws Exception {
        Path source = dir.resolve("ReboundAlias.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class ReboundAlias { void f() { var x = new RjcBuffer(4); RjcBuffer y = x; y = new RjcBuffer(4); y.close(); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream()
                .anyMatch(d -> d.message().contains("reference alias requires verified immutable bindings")));
    }

    @Test void finalReferenceAliasesShareTheSameOwnerState() throws Exception {
        Path source = dir.resolve("FinalAliases.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class FinalAliases { void f() { final RjcBuffer x = new RjcBuffer(4); final RjcBuffer y = x; y.close(); x.readInt(0); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var diagnostics = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("use of possibly released x@")), diagnostics.toString());
        assertFalse(diagnostics.stream().anyMatch(d -> d.message().contains("unmodeled Java VARIABLE")), diagnostics.toString());
    }

    @Test void aliasAccessConflictsWithExclusiveLoanOnOriginal() throws Exception {
        Path source = dir.resolve("BorrowAliases.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class BorrowAliases { void f() { final RjcBuffer x = new RjcBuffer(4); final RjcBuffer y = x; var loan = x.borrow(true); y.readInt(0); loan.close(); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("READ_EXCLUSIVE conflicts with loan")));
    }

    @Test void finalViewAliasesShareLoanState() throws Exception {
        Path source = dir.resolve("ViewAliases.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class ViewAliases { void f() { var x = new RjcBuffer(4); final var v = x.borrow(false); final RjcBuffer.View alias = v; alias.close(); v.readInt(0); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var diagnostics = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("loan may not be active: v@")), diagnostics.toString());
        assertFalse(diagnostics.stream().anyMatch(d -> d.message().contains("unmodeled Java VARIABLE")), diagnostics.toString());
    }

    @Test void javaReborrowSuspendsParentAndKeepsAllocationUnresolved() throws Exception {
        Path source = dir.resolve("Reborrow.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class Reborrow { void f() { var x = new RjcBuffer(4); var parent = x.borrow(true); var child = parent.borrow(false); parent.readInt(0); child.close(); parent.close(); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(result.blocks().stream().flatMap(b -> b.operations().stream()).anyMatch(OwnershipAnalysis.Reborrow.class::isInstance));
        var findings = OwnershipAnalysis.analyzeDeterministic(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("loan access conflicts with reborrow child@")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("unresolved allocation: reborrow view")), findings.toString());
    }

    @Test void tryWithResourcesLowersNestedViewsInReverseOrder() throws Exception {
        Path source = dir.resolve("NestedResources.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class NestedResources { void f() { try (var x = new RjcBuffer(4); var p = x.borrow(true); var c = p.borrow(false)) { c.readInt(0); } } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var blocks = result.blocks();
        var read = blocks.stream().filter(b -> b.operations().stream().anyMatch(op -> op instanceof OwnershipAnalysis.LoanAccess a
                && a.id().startsWith("c@"))).findFirst().orElseThrow();
        var throwEdge = read.operations().stream().filter(OwnershipAnalysis.MayThrow.class::isInstance)
                .map(OwnershipAnalysis.MayThrow.class::cast).findFirst().orElseThrow();
        var closeChild = blocks.get(throwEdge.cleanupBlock());
        assertTrue(closeChild.operations().stream().anyMatch(op -> op instanceof OwnershipAnalysis.End end && end.id().startsWith("c@")));
        var closeParent = blocks.get(closeChild.successors().get(0));
        assertTrue(closeParent.operations().stream().anyMatch(op -> op instanceof OwnershipAnalysis.End end && end.id().startsWith("p@")));
    }

    @Test void unknownCallsAndReturnedOwnersRemainUnverified() throws Exception {
        Path source = dir.resolve("Escape.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class Escape { void external(RjcBuffer x) {} RjcBuffer f() { var x = new RjcBuffer(4); external(x); return x; } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("unverified Java call effects")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("returned ownership or lifetime is not verified")), findings.toString());
    }

    @Test void readsInLocalInitializersAssignmentsAndReturnsAreChecked() throws Exception {
        Path source = dir.resolve("ReadValues.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class ReadValues { int f() { var x = new RjcBuffer(4); x.close(); int a = x.readInt(0); a = x.readInt(0); return x.readInt(0); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertEquals(3, OwnershipAnalysis.analyzeComplete(result.blocks()).stream()
                .filter(d -> d.message().contains("use of possibly released x@")).count());
    }

    @Test void returnedReadFromEndedViewIsRejected() throws Exception {
        Path source = dir.resolve("ReadView.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class ReadView { int f() { var x = new RjcBuffer(4); var view = x.borrow(false); view.close(); x.close(); return view.readInt(0); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("loan may not be active")));
    }

    @Test void boxedReadReturnKeepsConversionUnresolved() throws Exception {
        Path source = dir.resolve("BoxedReturn.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class BoxedReturn { Object f() { var x = new RjcBuffer(4); return x.readInt(0); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("return conversion and boxing unresolved")));
    }

    @Test void wrongTypeWithSimilarMethodNamesIsNotTreatedAsOwnedBuffer() throws Exception {
        Path source = dir.resolve("Unrelated.java");
        Files.writeString(source, "class Unrelated { static class RjcBuffer { void close() {} } void f() { RjcBuffer x = new RjcBuffer(); x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f");
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("unmodeled Java VARIABLE")));
    }

    @Test void lowersBranchesAndEarlyReturnWithoutClaimingCompleteness() throws Exception {
        Path source = dir.resolve("Control.java");
        Files.writeString(source, "class Control { void f(boolean flag) { if (flag) return; else { flag = false; } flag = true; } }");
        var result = JavaOwnershipControlFlow.lower(source, "f");
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(result.blocks().stream().anyMatch(b -> b.successors().size() == 2));
        assertTrue(result.blocks().stream().filter(b -> b.operations().stream().anyMatch(OwnershipAnalysis.Exit.class::isInstance)).count() >= 2);
        var diagnostics = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("exceptional control flow are incomplete")));
        assertFalse(diagnostics.stream().anyMatch(d -> d.message().contains("unmodeled Java EXPRESSION_STATEMENT")));
    }

    @Test void pureBooleanCombinationsDoNotBecomeUnknownEffects() throws Exception {
        Path source = dir.resolve("Conditions.java");
        Files.writeString(source, "class Conditions { void f(boolean a, boolean b) { if (a && !b || a == b) return; } }");
        var result = JavaOwnershipControlFlow.lower(source, "f");
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var diagnostics = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertFalse(diagnostics.stream().anyMatch(d -> d.message().contains("unmodeled branch condition")));
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("incomplete")));
    }

    @Test void primitiveLoopCountersAndComparisonsAreRecognized() throws Exception {
        Path source = dir.resolve("CounterLoop.java");
        Files.writeString(source, "import dev.rjc.runtime.RjcBuffer; class CounterLoop { void f(int n) { var x = new RjcBuffer(4); for (int i = 0; i < n; i++) { x.writeInt(0, 1); } x.close(); } }");
        var result = JavaOwnershipControlFlow.lower(source, "f", runtimeClasspath());
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("unmodeled loop condition")), findings.toString());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("unmodeled Java VARIABLE")), findings.toString());
        assertFalse(findings.stream().anyMatch(d -> d.message().contains("unmodeled Java EXPRESSION_STATEMENT")), findings.toString());
    }

    @Test void fieldsAndThrowingArithmeticRemainUnresolved() throws Exception {
        Path source = dir.resolve("ImpureConditions.java");
        Files.writeString(source, "class ImpureConditions { volatile int n; void f(int x) { if (n > 0) {} int y = x / 2; } }");
        var result = JavaOwnershipControlFlow.lower(source, "f");
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var findings = OwnershipAnalysis.analyzeComplete(result.blocks());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("unmodeled branch condition")), findings.toString());
        assertTrue(findings.stream().anyMatch(d -> d.message().contains("unmodeled Java VARIABLE")), findings.toString());
    }

    @Test void primitiveLiteralReturnedAsObjectKeepsBoxingUnresolved() throws Exception {
        Path source = dir.resolve("BoxedLiteral.java");
        Files.writeString(source, "class BoxedLiteral { Object f() { return 42; } }");
        var result = JavaOwnershipControlFlow.lower(source, "f");
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertTrue(OwnershipAnalysis.analyzeComplete(result.blocks()).stream().anyMatch(d -> d.message().contains("return conversion and boxing unresolved")));
    }

    @Test void lowersLoopWithBackEdgeAndRejectsUnsupportedStatements() throws Exception {
        Path source = dir.resolve("Loop.java");
        Files.writeString(source, "class Loop { void f(boolean flag) { while (flag) { flag = false; } synchronized (this) {} } }");
        var result = JavaOwnershipControlFlow.lower(source, "f");
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var blocks = result.blocks();
        int condition = -1;
        for (int i = 0; i < blocks.size(); i++) if (blocks.get(i).successors().size() == 2) condition = i;
        assertTrue(condition >= 0);
        int loopId = condition;
        assertTrue(blocks.stream().anyMatch(b -> b.successors().contains(loopId)));
        assertTrue(OwnershipAnalysis.analyzeComplete(blocks).stream().anyMatch(d -> d.message().contains("unmodeled Java SYNCHRONIZED")));
    }

    @Test void rejectsCompilerErrorsAndAmbiguousMethodNames() throws Exception {
        Path broken = dir.resolve("Broken.java");
        Files.writeString(broken, "class Broken { Missing x; void f() {} }");
        assertFalse(JavaOwnershipControlFlow.lower(broken, "f").errors().isEmpty());
        Path overloaded = dir.resolve("Overloaded.java");
        Files.writeString(overloaded, "class Overloaded { void f() {} void f(int x) {} }");
        assertFalse(JavaOwnershipControlFlow.lower(overloaded, "f").errors().isEmpty());
    }
}
