package dev.rjc.compiler.ir;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rjc.compiler.ir.BorrowAnalysis.*;

class BorrowAnalysisTest {
    @Test void sharedLoansCanOverlap() {
        assertTrue(analyze(List.of(new Block(List.of(new Borrow("a", "x", Kind.SHARED, 1),
                new Borrow("b", "x", Kind.SHARED, 2)), List.of()))).isEmpty());
    }
    @Test void exclusiveConflictsAcrossBranch() {
        var blocks = List.of(new Block(List.of(), List.of(1, 2)),
                new Block(List.of(new Borrow("a", "x", Kind.SHARED, 1)), List.of(3)),
                new Block(List.of(), List.of(3)),
                new Block(List.of(new Borrow("b", "x", Kind.EXCLUSIVE, 3)), List.of()));
        assertEquals(List.of(new Diagnostic(3, 3, "b", "a")), analyze(blocks));
    }
    @Test void endingLoanAllowsExclusiveBorrow() {
        assertTrue(analyze(List.of(new Block(List.of(new Borrow("a", "x", Kind.SHARED, 1),
                new End("a"), new Borrow("b", "x", Kind.EXCLUSIVE, 3)), List.of()))).isEmpty());
    }
    @Test void loopDetectsOutstandingLoan() {
        assertEquals(List.of(new Diagnostic(1, 2, "a", "a")), analyze(List.of(
                new Block(List.of(), List.of(1)),
                new Block(List.of(new Borrow("a", "x", Kind.EXCLUSIVE, 2)), List.of(1)))));
    }
    @Test void unknownLoanEndIsInvalid() {
        assertThrows(IllegalArgumentException.class, () -> analyze(List.of(new Block(List.of(new End("x")), List.of()))));
    }
}
