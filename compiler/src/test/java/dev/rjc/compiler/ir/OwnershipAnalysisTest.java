package dev.rjc.compiler.ir;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rjc.compiler.ir.OwnershipAnalysis.*;

class OwnershipAnalysisTest {
    @Test void conditionalLoanCannotBeUnconditionallyEnded() {
        var graph = List.of(new Block(List.of(), List.of(1, 2)),
                new Block(List.of(new Borrow("b", "x", Kind.SHARED, 2)), List.of(3)),
                new Block(List.of(), List.of(3)),
                new Block(List.of(new End("b", 4)), List.of()));
        assertEquals(List.of(new Diagnostic(3, 4, "loan may not be active: b")), analyze(graph));
    }
    @Test void doubleEndIsRejected() {
        var graph = List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1),
                new End("b", 2), new End("b", 3)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 3, "loan may not be active: b")), analyze(graph));
    }
    @Test void exceptionTransfersStateBeforeLaterMove() {
        var blocks = List.of(new Block(List.of(new MayThrow(1), new Access("x", AccessKind.MOVE, 2)), List.of()),
                new Block(List.of(new Access("x", AccessKind.READ, 3)), List.of()));
        assertTrue(analyze(blocks).isEmpty());
    }
    @Test void cleanupSeesLoanActiveAtThrow() {
        var blocks = List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1), new MayThrow(1), new End("b")), List.of()),
                new Block(List.of(new Access("x", AccessKind.MOVE, 3)), List.of()));
        assertEquals(List.of(new Diagnostic(1, 3, "MOVE conflicts with loan b")), analyze(blocks));
    }
    @Test void cleanupCanEndLoanBeforeMove() {
        var blocks = List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1), new MayThrow(1)), List.of()),
                new Block(List.of(new End("b"), new Access("x", AccessKind.MOVE, 3)), List.of()));
        assertTrue(analyze(blocks).isEmpty());
    }
    @Test void invalidCleanupTargetIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> analyze(List.of(new Block(List.of(new MayThrow(1)), List.of()))));
    }
    @Test void moveWhileBorrowedIsRejected() {
        var errors = analyze(List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1), new Access("x", AccessKind.MOVE, 2)), List.of())));
        assertEquals(List.of(new Diagnostic(0, 2, "MOVE conflicts with loan b")), errors);
    }
    @Test void readSharedAndMoveAfterEndAreAllowed() {
        assertTrue(analyze(List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1), new Access("x", AccessKind.READ, 2), new End("b"), new Access("x", AccessKind.MOVE, 3)), List.of()))).isEmpty());
    }
    @Test void exclusiveBlocksOwnerReadAndWrite() {
        assertEquals(2, analyze(List.of(new Block(List.of(new Borrow("b", "x", Kind.EXCLUSIVE, 1), new Access("x", AccessKind.READ, 2), new Access("x", AccessKind.WRITE, 3)), List.of()))).size());
    }
    @Test void branchMovePreventsLaterBorrow() {
        var graph = List.of(new Block(List.of(), List.of(1, 2)), new Block(List.of(new Access("x", AccessKind.MOVE, 2)), List.of(3)), new Block(List.of(), List.of(3)), new Block(List.of(new Borrow("b", "x", Kind.SHARED, 4)), List.of()));
        assertEquals(List.of(new Diagnostic(3, 4, "borrow of possibly moved x")), analyze(graph));
    }
    @Test void loopCarriesLoanToMove() {
        var graph = List.of(new Block(List.of(), List.of(1)), new Block(List.of(new Access("x", AccessKind.MOVE, 2), new Borrow("b", "x", Kind.SHARED, 3)), List.of(1)));
        assertTrue(analyze(graph).stream().anyMatch(d -> d.message().equals("MOVE conflicts with loan b")));
    }
}
