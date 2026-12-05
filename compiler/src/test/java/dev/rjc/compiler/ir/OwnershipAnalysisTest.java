package dev.rjc.compiler.ir;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rjc.compiler.ir.OwnershipAnalysis.*;

class OwnershipAnalysisTest {
    @Test void conservativeCompleteRejectsPotentialAliasAccessAndBorrow() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new Own("y", 2),
                new Borrow("a", "x", Kind.EXCLUSIVE, 3), new Access("y", AccessKind.READ, 4),
                new Borrow("b", "y", Kind.SHARED, 5), new End("b", 6), new End("a", 7),
                new Access("y", AccessKind.RELEASE, 8), new Access("x", AccessKind.RELEASE, 9), new Exit(10)), List.of()));
        assertTrue(analyzeComplete(graph).isEmpty());
        assertEquals(List.of(new Diagnostic(0, 2, "ownership may overlap: y and x"),
                new Diagnostic(0, 4, "READ conflicts with loan a"),
                new Diagnostic(0, 5, "loan b conflicts with loan a")), analyzeConservativeComplete(graph));
        assertEquals(analyzeConservativeComplete(graph), analyzeDeterministic(graph));
    }
    @Test void conservativeCompleteRejectsTransferWhileAnyLoanMayAlias() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new Own("y", 2),
                new Borrow("a", "x", Kind.SHARED, 3), new Transfer("y", "z", 4), new End("a", 5),
                new Access("z", AccessKind.RELEASE, 6), new Access("x", AccessKind.RELEASE, 7), new Exit(8)), List.of()));
        assertTrue(analyzeComplete(graph).isEmpty());
        assertEquals(List.of(new Diagnostic(0, 2, "ownership may overlap: y and x"),
                new Diagnostic(0, 4, "transfer conflicts with loan a")), analyzeConservativeComplete(graph));
    }
    @Test void conservativeCompleteAllowsSharedReadsAcrossPossibleAliases() {
        var graph = List.of(new Block(List.of(new Own("x", 1),
                new Borrow("a", "x", Kind.SHARED, 3), new Access("x", AccessKind.READ, 4),
                new End("a", 5), new Access("x", AccessKind.RELEASE, 7), new Exit(8)), List.of()));
        assertTrue(analyzeConservativeComplete(graph).isEmpty());
    }
    @Test void conservativeCompleteRejectsPotentialOverlappingOwnersWithoutLoans() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new Own("y", 2),
                new Access("x", AccessKind.RELEASE, 3), new Access("y", AccessKind.RELEASE, 4),
                new Exit(5)), List.of()));
        assertTrue(analyzeComplete(graph).isEmpty());
        assertEquals(List.of(new Diagnostic(0, 2, "ownership may overlap: y and x")), analyzeDeterministic(graph));
    }
    @Test void malformedOperationKindsAreRejected() {
        assertThrows(NullPointerException.class, () -> new Access("x", null, 1));
        assertThrows(NullPointerException.class, () -> new Borrow("b", "x", null, 1));
        assertThrows(NullPointerException.class, () -> new LoanAccess("b", null, 1));
    }
    @Test void ownerAndLoanIdentifiersMustBePresent() {
        assertThrows(IllegalArgumentException.class, () -> new Own(null, 1));
        assertThrows(IllegalArgumentException.class, () -> new Access(" ", AccessKind.READ, 1));
        assertThrows(IllegalArgumentException.class, () -> new Borrow("", "x", Kind.SHARED, 1));
        assertThrows(IllegalArgumentException.class, () -> new Borrow("b", " ", Kind.SHARED, 1));
        assertThrows(IllegalArgumentException.class, () -> new End(null, 1));
        assertThrows(IllegalArgumentException.class, () -> new LoanAccess("", LoanAccessKind.READ, 1));
        assertThrows(IllegalArgumentException.class, () -> new Transfer("x", "", 1));
    }
    @Test void repeatedSharedLoanInstanceIsRejected() {
        var graph = List.of(new Block(List.of(new Own("x", 1)), List.of(1)),
                new Block(List.of(new Borrow("b", "x", Kind.SHARED, 2)), List.of(1)));
        assertTrue(analyzeComplete(graph).stream().anyMatch(d -> d.message().equals("loan b conflicts with loan b")));
    }
    @Test void completeGraphRejectsBareMoveButAcceptsTrackedTransfer() {
        var escape = List.of(new Block(List.of(new Own("x", 1), new Access("x", AccessKind.MOVE, 2),
                new Exit(3)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 2, "unverified ownership escape: x")), analyzeComplete(escape));
        var transfer = List.of(new Block(List.of(new Own("x", 1), new Transfer("x", "y", 2),
                new Access("y", AccessKind.RELEASE, 3), new Exit(4)), List.of()));
        assertTrue(analyzeComplete(transfer).isEmpty());
    }
    @Test void completeGraphChecksEscapesOnExceptionalPathsOnlyWhenReachable() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new MayThrow(1),
                new Access("x", AccessKind.RELEASE, 2), new Exit(3)), List.of()),
                new Block(List.of(new Access("x", AccessKind.MOVE, 4), new Exit(5)), List.of()),
                new Block(List.of(new Access("x", AccessKind.MOVE, 6), new Exit(7)), List.of()));
        assertEquals(List.of(new Diagnostic(1, 4, "unverified ownership escape: x")), analyzeComplete(graph));
        assertEquals(analyzeComplete(graph), analyzeDeterministic(graph));
    }
    @Test void sharedLoanCanBeReusedAfterEndEachIteration() {
        var graph = List.of(new Block(List.of(new Own("x", 1)), List.of(1)),
                new Block(List.of(new Borrow("b", "x", Kind.SHARED, 2), new End("b", 3)), List.of(1)));
        assertTrue(analyzeComplete(graph).isEmpty());
    }
    @Test void exceptionsBeforeAndAfterTransferCleanUpCorrectOwner() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new MayThrow(1),
                new Transfer("x", "y", 2), new MayThrow(2),
                new Access("y", AccessKind.RELEASE, 3), new Exit(4)), List.of()),
                new Block(List.of(new Access("x", AccessKind.RELEASE, 5), new Exit(6)), List.of()),
                new Block(List.of(new Access("y", AccessKind.RELEASE, 7), new Exit(8)), List.of()));
        assertTrue(analyzeComplete(graph).isEmpty());
    }
    @Test void sharedCleanupCannotAssumeTransferOccurred() {
        var graph = List.of(new Block(List.of(new Own("x", 1), new MayThrow(1),
                new Transfer("x", "y", 2), new MayThrow(1),
                new Access("y", AccessKind.RELEASE, 3), new Exit(4)), List.of()),
                new Block(List.of(new Access("y", AccessKind.RELEASE, 5), new Exit(6)), List.of()));
        var diagnostics = analyzeComplete(graph);
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().equals("owner may not be initialized: y")));
        assertTrue(diagnostics.stream().anyMatch(d -> d.message().equals("resource may remain owned at exit: x")));
    }
    @Test void deterministicAnalysisRejectsUnverifiedClaimsAndManagedAllocations() {
        var graph = List.of(new Block(List.of(
                new Allocation("a", AllocationKind.DETERMINISTIC, "asserted", 1),
                new Allocation("b", AllocationKind.MANAGED, "known heap", 2),
                new Allocation("c", AllocationKind.ELIMINATED, "asserted", 3),
                new Allocation("d", AllocationKind.UNRESOLVED, "not analyzed", 4), new Exit(5)), List.of()));
        assertEquals(List.of(new Diagnostic(0, 1, "allocation classification not verified: a"),
                new Diagnostic(0, 2, "managed allocation not permitted: b"),
                new Diagnostic(0, 3, "allocation classification not verified: c"),
                new Diagnostic(0, 4, "unresolved allocation: d")), analyzeDeterministic(graph));
    }
    @Test void deterministicAnalysisChecksExceptionalButNotUnreachableAllocations() {
        var graph = List.of(new Block(List.of(new MayThrow(1), new Exit(1)), List.of()),
                new Block(List.of(new Allocation("cleanup", AllocationKind.UNRESOLVED, "unknown", 2), new Exit(3)), List.of()),
                new Block(List.of(new Allocation("dead", AllocationKind.MANAGED, "heap", 4), new Exit(5)), List.of()));
        assertEquals(List.of(new Diagnostic(1, 2, "unresolved allocation: cleanup")), analyzeDeterministic(graph));
    }
    @Test void allocationRequiresEvidence() {
        assertThrows(IllegalArgumentException.class, () -> new Allocation("x", AllocationKind.ELIMINATED, "", 1));
    }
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
