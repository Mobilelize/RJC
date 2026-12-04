package dev.rjc.compiler.ir;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rjc.compiler.ir.OwnershipAnalysis.*;

class OwnershipAnalysisTest {
    @Test void completeGraphRejectsReachableUnknownEffect() {
        var graph = List.of(new Block(List.of(new UnknownEffect("external call", 2), new Exit(3)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 2, "unresolved effect: external call")), analyzeComplete(graph));
    }
    @Test void completeGraphIgnoresUnreachableUnknownEffect() {
        var graph = List.of(new Block(List.of(new Exit(1)), List.of()),
                new Block(List.of(new UnknownEffect("external call", 2), new Exit(3)), List.of()));
        assertTrue(analyzeComplete(graph).isEmpty());
    }
    @Test void completeGraphRejectsUnknownEffectOnExceptionalPath() {
        var graph = List.of(new Block(List.of(new MayThrow(1), new Exit(1)), List.of()),
                new Block(List.of(new UnknownEffect("cleanup call", 2), new Exit(3)), List.of()));
        assertEquals(List.of(new Diagnostic(1, 2, "unresolved effect: cleanup call")), analyzeComplete(graph));
    }
    @Test void completeGraphRejectsDuplicateIntroductionsAcrossBranches() {
        var graph = List.of(new Block(List.of(), List.of(1, 2)),
                new Block(List.of(new Own("x", 2), new Access("x", AccessKind.RELEASE, 3)), List.of(3)),
                new Block(List.of(new Own("x", 4), new Access("x", AccessKind.RELEASE, 5)), List.of(3)),
                new Block(List.of(new Exit(6)), List.of()));
        assertEquals(List.of(new Diagnostic(2, 4, "duplicate owner introduction: x")), analyzeComplete(graph));
    }
    @Test void completeGraphRejectsReusedTransferDestination() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new Own("y", 2),
                new Transfer("x", "z", 3), new Transfer("y", "z", 4), new Exit(5)), List.of()));
        assertTrue(analyzeComplete(graph).stream().anyMatch(d -> d.message().equals("duplicate owner introduction: z")));
    }
    @Test void completeGraphRejectsUntrackedOwnerAccessAndBorrow() {
        var graph = List.of(new Block(List.of(new Access("x", AccessKind.READ, 1),
                new Borrow("b", "y", Kind.SHARED, 2), new End("b", 3), new Exit(4)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 1, "untracked owner: x"),
                new Diagnostic(0, 2, "untracked owner: y")), analyzeComplete(graph));
    }
    @Test void completeGraphAcceptsTrackedOwner() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new Access("x", AccessKind.READ, 2),
                new Access("x", AccessKind.RELEASE, 3), new Exit(4)), List.of()));
        assertTrue(analyzeComplete(graph).isEmpty());
    }
    @Test void completeGraphRejectsMissingExceptionalExit() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new MayThrow(1),
                new Access("x", AccessKind.RELEASE, 2), new Exit(3)), List.of()),
                new Block(List.of(new Access("x", AccessKind.RELEASE, 4)), List.of()));
        assertEquals(List.of(new Diagnostic(1, 0, "reachable terminal block lacks explicit exit")), analyzeComplete(graph));
    }
    @Test void completeGraphAllowsUnreachableTerminalAndLoops() {
        assertTrue(analyzeComplete(List.of(new Block(List.of(), List.of(0)), new Block(List.of(), List.of()))).isEmpty());
    }
    @Test void completeGraphChecksExplicitExitObligations() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new Exit(2)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 2, "resource may remain owned at exit: x")), analyzeComplete(graph));
    }
    @Test void sharedLoanAllowsReadButRejectsWrite() {
        var graph = List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1),
                new LoanAccess("b", LoanAccessKind.READ, 2), new LoanAccess("b", LoanAccessKind.WRITE, 3), new End("b", 4)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 3, "cannot write through shared loan: b")), analyze(graph));
    }
    @Test void exclusiveLoanAllowsReadAndWrite() {
        var graph = List.of(new Block(List.of(new Borrow("b", "x", Kind.EXCLUSIVE, 1),
                new LoanAccess("b", LoanAccessKind.READ, 2), new LoanAccess("b", LoanAccessKind.WRITE, 3), new End("b", 4)), List.of()));
        assertTrue(analyze(graph).isEmpty());
    }
    @Test void loanUseAfterEndIsRejected() {
        var graph = List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1), new End("b", 2),
                new LoanAccess("b", LoanAccessKind.READ, 3)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 3, "loan may not be active: b")), analyze(graph));
    }
    @Test void loanUseAfterConditionalEndIsRejected() {
        var graph = List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1)), List.of(1, 2)),
                new Block(List.of(new End("b", 2)), List.of(3)), new Block(List.of(), List.of(3)),
                new Block(List.of(new LoanAccess("b", LoanAccessKind.READ, 4)), List.of()));
        assertEquals(List.of(new Diagnostic(3, 4, "loan may not be active: b")), analyze(graph));
    }
    @Test void activeLoanAtExitIsRejected() {
        var graph = List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1), new Exit(2)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 2, "loan may remain active at exit: b")), analyze(graph));
    }
    @Test void loanEndedOnEveryPathIsAllowed() {
        var graph = List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1)), List.of(1, 2)),
                new Block(List.of(new End("b", 2)), List.of(3)), new Block(List.of(new End("b", 3)), List.of(3)),
                new Block(List.of(new Exit(4)), List.of()));
        assertTrue(analyze(graph).isEmpty());
    }
    @Test void loanOnOneBranchRemainsPossibleAtExit() {
        var graph = List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1)), List.of(1, 2)),
                new Block(List.of(new End("b", 2)), List.of(3)), new Block(List.of(), List.of(3)),
                new Block(List.of(new Exit(4)), List.of()));
        assertEquals(List.of(new Diagnostic(3, 4, "loan may remain active at exit: b")), analyze(graph));
    }
    @Test void exceptionalExitChecksLoan() {
        var graph = List.of(new Block(List.of(new Borrow("b", "x", Kind.EXCLUSIVE, 1), new MayThrow(1),
                new End("b", 2), new Exit(3)), List.of()), new Block(List.of(new Exit(4)), List.of()));
        assertEquals(List.of(new Diagnostic(1, 4, "loan may remain active at exit: b")), analyze(graph));
    }
    @Test void conditionalDestinationCannotBeReleasedOrBorrowedAtJoin() {
        var graph = List.of(new Block(List.of(new Own("x", 1)), List.of(1, 2)),
                new Block(List.of(new Transfer("x", "y", 2)), List.of(3)),
                new Block(List.of(), List.of(3)),
                new Block(List.of(new Borrow("b", "y", Kind.SHARED, 4), new End("b", 5),
                        new Access("y", AccessKind.RELEASE, 6)), List.of()));
        assertEquals(List.of(new Diagnostic(3, 4, "owner may not be initialized: y"),
                new Diagnostic(3, 6, "owner may not be initialized: y")), analyze(graph));
    }
    @Test void exceptionalCleanupUsesTransferredOwner() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new Transfer("x", "y", 2), new MayThrow(1),
                new Access("y", AccessKind.RELEASE, 3), new Exit(4)), List.of()),
                new Block(List.of(new Access("y", AccessKind.RELEASE, 5), new Exit(6)), List.of()));
        assertTrue(analyze(graph).isEmpty());
    }
    @Test void transferMovesCleanupObligationToDestination() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new Transfer("x", "y", 2), new Exit(3)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 3, "resource may remain owned at exit: y")), analyze(graph));
    }
    @Test void transferredDestinationCanBeReleased() {
        assertTrue(analyze(List.of(new Block(List.of(new Own("x", 1), new Transfer("x", "y", 2),
                new Access("y", AccessKind.RELEASE, 3), new Exit(4)), List.of()))).isEmpty());
    }
    @Test void conditionalSourceCannotBeTransferred() {
        var graph = List.of(new Block(List.of(), List.of(1, 2)), new Block(List.of(new Own("x", 1)), List.of(3)),
                new Block(List.of(), List.of(3)), new Block(List.of(new Transfer("x", "y", 4)), List.of()));
        assertTrue(analyze(graph).stream().anyMatch(d -> d.message().equals("source may not be owned: x")));
    }
    @Test void transferWhileBorrowedIsRejected() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new Borrow("b", "x", Kind.SHARED, 2),
                new Transfer("x", "y", 3)), List.of()));
        assertTrue(analyze(graph).stream().anyMatch(d -> d.message().equals("transfer conflicts with loan b")));
    }
    @Test void releaseOnOnlyOneBranchLeavesPossibleObligation() {
        var graph = List.of(new Block(List.of(new Own("x", 1)), List.of(1, 2)),
                new Block(List.of(new Access("x", AccessKind.RELEASE, 2)), List.of(3)),
                new Block(List.of(), List.of(3)), new Block(List.of(new Exit(4)), List.of()));
        assertEquals(List.of(new Diagnostic(3, 4, "resource may remain owned at exit: x")), analyze(graph));
    }
    @Test void explicitExceptionalCleanupDischargesObligation() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new MayThrow(1), new Access("x", AccessKind.RELEASE, 2), new Exit(3)), List.of()),
                new Block(List.of(new Access("x", AccessKind.RELEASE, 4), new Exit(5)), List.of()));
        assertTrue(analyze(graph).isEmpty());
    }
    @Test void exceptionBeforeCleanupReportsObligation() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new MayThrow(1), new Access("x", AccessKind.RELEASE, 2), new Exit(3)), List.of()),
                new Block(List.of(new Exit(4)), List.of()));
        assertEquals(List.of(new Diagnostic(1, 4, "resource may remain owned at exit: x")), analyze(graph));
    }
    @Test void moveTransfersObligationOutOfModeledScope() {
        assertTrue(analyze(List.of(new Block(List.of(new Own("x", 1), new Access("x", AccessKind.MOVE, 2), new Exit(3)), List.of()))).isEmpty());
    }
    @Test void exitMustBeTerminal() {
        assertThrows(IllegalArgumentException.class, () -> analyze(List.of(new Block(List.of(new Exit(1)), List.of(0)))));
    }
    @Test void releaseOnOneBranchInvalidatesUseAndBorrow() {
        var graph = List.of(new Block(List.of(), List.of(1, 2)),
                new Block(List.of(new Access("x", AccessKind.RELEASE, 2)), List.of(3)),
                new Block(List.of(), List.of(3)),
                new Block(List.of(new Access("x", AccessKind.READ, 4), new Borrow("b", "x", Kind.SHARED, 5)), List.of()));
        assertEquals(List.of(new Diagnostic(3, 4, "use of possibly released x"),
                new Diagnostic(3, 5, "borrow of possibly released x")), analyze(graph));
    }
    @Test void releaseWhileBorrowedAndDoubleReleaseAreRejected() {
        var graph = List.of(new Block(List.of(new Borrow("b", "x", Kind.SHARED, 1),
                new Access("x", AccessKind.RELEASE, 2), new End("b", 3),
                new Access("x", AccessKind.RELEASE, 4)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 2, "RELEASE conflicts with loan b"),
                new Diagnostic(0, 4, "use of possibly released x")), analyze(graph));
    }
    @Test void exceptionCleanupCannotReleaseMovedValue() {
        var graph = List.of(new Block(List.of(new Access("x", AccessKind.MOVE, 1), new MayThrow(1)), List.of()),
                new Block(List.of(new Access("x", AccessKind.RELEASE, 2)), List.of()));
        assertEquals(List.of(new Diagnostic(1, 2, "use of possibly moved x")), analyze(graph));
    }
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
