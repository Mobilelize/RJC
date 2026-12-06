package dev.rjc.compiler.ir;

import java.util.List;
import org.junit.jupiter.api.Test;

import static dev.rjc.compiler.ir.TypedControlFlow.*;
import static org.junit.jupiter.api.Assertions.*;

class TypedControlFlowTest {
    @Test void constructorEffectsReachOnlyTheNormalEdge() {
        var construct = new Block(List.of(), new Invoke(1, 2, List.of(new OwnershipAnalysis.Own("buffer", 1))));
        var normal = new Block(List.of(release()), new Exit(ExitKind.RETURN, 2));
        var exceptional = new Block(List.of(), new Exit(ExitKind.THROW, 3));
        var lowered = construct.toOwnershipBlock();
        assertEquals(List.of(new OwnershipAnalysis.MayThrow(2), new OwnershipAnalysis.Own("buffer", 1)),
                lowered.operations());
        assertEquals(List.of(1), lowered.successors());
        assertTrue(OwnershipAnalysis.analyzeComplete(List.of(lowered, normal.toOwnershipBlock(),
                exceptional.toOwnershipBlock())).isEmpty());
    }

    @Test void cleanupFailureKeepsEarlierOwnershipVisible() {
        var close = new Block(List.of(new OwnershipAnalysis.Own("buffer", 1)), new Invoke(1, 2, List.of(release())));
        var normal = new Block(List.of(), new Exit(ExitKind.RETURN, 3));
        var exceptional = new Block(List.of(), new Exit(ExitKind.THROW, 4));
        var findings = OwnershipAnalysis.analyzeComplete(List.of(close.toOwnershipBlock(),
                normal.toOwnershipBlock(), exceptional.toOwnershipBlock()));
        assertEquals(1, findings.size(), findings.toString());
        assertEquals(2, findings.getFirst().block());
        assertTrue(findings.getFirst().message().contains("resource may remain owned"));
    }

    @Test void rejectsAnEdgeHiddenInsideEffects() {
        assertThrows(IllegalArgumentException.class,
                () -> new Block(List.of(new OwnershipAnalysis.MayThrow(1)), new Goto(2)));
        assertThrows(IllegalArgumentException.class, () -> new Invoke(1, -1, List.of()));
    }

    private static OwnershipAnalysis.Access release() {
        return new OwnershipAnalysis.Access("buffer", OwnershipAnalysis.AccessKind.RELEASE, 2);
    }
}
