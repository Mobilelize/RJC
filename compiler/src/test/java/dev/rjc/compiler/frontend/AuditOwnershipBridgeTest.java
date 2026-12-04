package dev.rjc.compiler.frontend;

import dev.rjc.compiler.ir.OwnershipAnalysis;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AuditOwnershipBridgeTest {
    @TempDir Path dir;
    @Test void unresolvedAllocationAndConstructorReachAnalysis() throws Exception {
        Path source = dir.resolve("Example.java");
        Files.writeString(source, "class Example { Object x = new Object(); }");
        var diagnostics = OwnershipAnalysis.analyzeComplete(AuditOwnershipBridge.lower(JavaSourceAudit.scan(source)));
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
