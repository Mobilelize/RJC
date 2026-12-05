package dev.rjc.compiler.ir;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rjc.compiler.ir.BorrowAnalysis.*;

class BorrowAnalysisTest {
    @Test void conservativeAnalysisTreatsDistinctNamesAsPotentialAliases() {
        var graph = List.of(new Block(List.of(new Borrow("a", "x", Kind.SHARED, 1),
                new Borrow("b", "y", Kind.EXCLUSIVE, 2)), List.of()));
        assertTrue(analyze(graph).isEmpty());
        assertEquals(List.of(new Diagnostic(0, 2, "b", "a")), analyzeConservative(graph));
    }
    @Test void conservativeAnalysisAllowsSharedLoansAndEndedLoans() {
        var graph = List.of(new Block(List.of(new Borrow("a", "x", Kind.SHARED, 1),
                new Borrow("b", "y", Kind.SHARED, 2), new End("a", 3), new End("b", 4),
                new Borrow("c", "z", Kind.EXCLUSIVE, 5), new End("c", 6)), List.of()));
        assertTrue(analyzeConservative(graph).isEmpty());
    }
    @Test void conservativeAliasConflictSurvivesBranchJoin() {
        var graph = List.of(new Block(List.of(), List.of(1, 2)),
                new Block(List.of(new Borrow("a", "x", Kind.EXCLUSIVE, 1)), List.of(3)),
                new Block(List.of(), List.of(3)),
                new Block(List.of(new Borrow("b", "y", Kind.SHARED, 2)), List.of()));
        assertEquals(List.of(new Diagnostic(3, 2, "b", "a")), analyzeConservative(graph));
    }
    @Test void conditionalLoanCannotBeUnconditionallyEnded() {
        var graph = List.of(new Block(List.of(), List.of(1, 2)),
                new Block(List.of(new Borrow("a", "x", Kind.SHARED, 1)), List.of(3)),
                new Block(List.of(), List.of(3)), new Block(List.of(new End("a", 4)), List.of()));
        assertEquals(List.of(new Diagnostic(3, 4, "a", "a", Reason.MAY_NOT_BE_ACTIVE)), analyze(graph));
    }
    @Test void repeatedEndIsRejected() {
        var graph = List.of(new Block(List.of(new Borrow("a", "x", Kind.SHARED, 1),
                new End("a", 2), new End("a", 3)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 3, "a", "a", Reason.MAY_NOT_BE_ACTIVE)), analyze(graph));
    }
    @Test void loanCanEndAfterAllBranchesPreserveIt() {
        var graph = List.of(new Block(List.of(new Borrow("a", "x", Kind.SHARED, 1)), List.of(1, 2)),
                new Block(List.of(), List.of(3)), new Block(List.of(), List.of(3)),
                new Block(List.of(new End("a", 4)), List.of()));
        assertTrue(analyze(graph).isEmpty());
    }
    @Test void sharedLoanCannotBeRecreatedWhileItsPreviousInstanceIsLive() {
        var graph = List.of(new Block(List.of(), List.of(1)),
                new Block(List.of(new Borrow("a", "x", Kind.SHARED, 2)), List.of(1)));
        assertEquals(List.of(new Diagnostic(1, 2, "a", "a")), analyze(graph));
    }
    @Test void sharedLoanCanBeRecreatedAfterEndingEachIteration() {
        var graph = List.of(new Block(List.of(), List.of(1)),
                new Block(List.of(new Borrow("a", "x", Kind.SHARED, 2), new End("a")), List.of(1)));
        assertTrue(analyze(graph).isEmpty());
    }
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
