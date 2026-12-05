package dev.rjc.compiler.frontend;

import dev.rjc.compiler.ir.OwnershipAnalysis;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AuditOwnershipBridgeTest {
    @TempDir Path dir;
    @Test void switchResultBoxingReachesDeterministicAnalysis() throws Exception {
        Path source = dir.resolve("SwitchBoxing.java");
        Files.writeString(source, "class SwitchBoxing { Object f(int n) { return switch(n) { default -> 42; }; } }");
        var diagnostics = OwnershipAnalysis.analyzeDeterministic(AuditOwnershipBridge.lower(JavaSourceAudit.scan(source)));
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("boxing allocation unknown")));
    }
    @Test void volatileEffectsReachDeterministicAnalysis() throws Exception {
        Path source = dir.resolve("Volatiles.java");
        Files.writeString(source, "class Volatiles { volatile int x; int f() { return x; } }");
        var diagnostics = OwnershipAnalysis.analyzeDeterministic(AuditOwnershipBridge.lower(JavaSourceAudit.scan(source)));
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("volatile field access effects unknown")));
    }
    @Test void monitorEffectsReachDeterministicAnalysis() throws Exception {
        Path source = dir.resolve("Monitors.java");
        Files.writeString(source, "class Monitors { synchronized void f() {} }");
        var diagnostics = OwnershipAnalysis.analyzeDeterministic(AuditOwnershipBridge.lower(JavaSourceAudit.scan(source)));
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("monitor synchronization effects unknown")));
    }
    @Test void arrayLoopBoxingReachesDeterministicAnalysis() throws Exception {
        Path source = dir.resolve("ArrayLoop.java");
        Files.writeString(source, "class ArrayLoop { void f(int[] a) { for (Integer x : a) {} } }");
        var diagnostics = OwnershipAnalysis.analyzeDeterministic(AuditOwnershipBridge.lower(JavaSourceAudit.scan(source)));
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("boxing allocation unknown")));
    }
    @Test void assertionEffectReachesDeterministicAnalysis() throws Exception {
        Path source = dir.resolve("Assertions.java");
        Files.writeString(source, "class Assertions { void f(boolean ok) { assert ok; } }");
        var diagnostics = OwnershipAnalysis.analyzeDeterministic(AuditOwnershipBridge.lower(JavaSourceAudit.scan(source)));
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("assertion failure allocation and constructor effects unknown")));
    }
    @Test void identicalCallsOnSameLineRemainDistinctInDiagnostics() throws Exception {
        Path source = dir.resolve("Calls.java");
        Files.writeString(source, "class Calls { void f() {} void g() { f(); f(); } }");
        var audit = JavaSourceAudit.scan(source);
        var calls = audit.effects().stream().filter(e -> e.reason().equals("unknown call effects")).toList();
        assertEquals(2, calls.size());
        assertTrue(calls.get(0).startOffset() < calls.get(1).startOffset());
        assertEquals("f()", Files.readString(source).substring((int) calls.get(0).startOffset(), (int) calls.get(0).endOffset()));
        var diagnostics = OwnershipAnalysis.analyzeDeterministic(AuditOwnershipBridge.lower(audit));
        assertEquals(2, diagnostics.stream().filter(d -> d.message().contains("unknown call effects: f()" )).count());
    }
    @Test void identicalSitesOnSameLineRemainDistinctInIr() throws Exception {
        Path source = dir.resolve("SameLine.java");
        Files.writeString(source, "class SameLine { Object a = new Object(), b = new Object(); }");
        var operations = AuditOwnershipBridge.lower(JavaSourceAudit.scan(source)).get(0).operations();
        var sites = operations.stream().filter(OwnershipAnalysis.Allocation.class::isInstance)
                .map(OwnershipAnalysis.Allocation.class::cast).toList();
        assertEquals(2, sites.size());
        assertNotEquals(sites.get(0).site(), sites.get(1).site());
    }
    @Test void cliRequiresCompleteCoverageWhenRequested() throws Exception {
        Path source = dir.resolve("Empty.java");
        Files.writeString(source, "class Empty {} ");
        var output = new java.io.ByteArrayOutputStream();
        var errors = new java.io.ByteArrayOutputStream();
        try (var out = new java.io.PrintStream(output); var err = new java.io.PrintStream(errors)) {
            assertEquals(0, JavaSourceAudit.run(new String[]{source.toString()}, out, err));
            assertEquals(1, JavaSourceAudit.run(new String[]{"--require-complete", source.toString()}, out, err));
            assertTrue(errors.toString().contains("coverage are incomplete"));
        }
    }
    @Test void unresolvedAllocationAndConstructorReachAnalysis() throws Exception {
        Path source = dir.resolve("Example.java");
        Files.writeString(source, "class Example { Object x = new Object(); }");
        var graph = AuditOwnershipBridge.lower(JavaSourceAudit.scan(source));
        var allocation = graph.get(0).operations().stream().filter(OwnershipAnalysis.Allocation.class::isInstance)
                .map(OwnershipAnalysis.Allocation.class::cast).findFirst().orElseThrow();
        assertEquals(OwnershipAnalysis.AllocationKind.UNRESOLVED, allocation.kind());
        assertTrue(allocation.evidence().contains("not verified"));
        assertEquals(1, allocation.line());
        var diagnostics = OwnershipAnalysis.analyzeDeterministic(graph);
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("coverage are incomplete")));
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("unresolved allocation")));
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().contains("unknown constructor effects")));
    }
    @Test void emptyInventoryStillCannotClaimSafety() throws Exception {
        Path source = dir.resolve("Empty.java");
        Files.writeString(source, "class Empty {} ");
        assertFalse(OwnershipAnalysis.analyzeComplete(AuditOwnershipBridge.lower(JavaSourceAudit.scan(source))).isEmpty());
    }
    @Test void rejectsCompilerErrors() throws Exception {
        Path source = dir.resolve("Broken.java");
        Files.writeString(source, "class Broken { Missing x; }");
        assertThrows(IllegalArgumentException.class, () -> AuditOwnershipBridge.lower(JavaSourceAudit.scan(source)));
    }
}
