package dev.rjc.compiler.ir;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rjc.compiler.ir.MoveAnalysis.*;

class MoveAnalysisTest {
    @Test void branchMoveInvalidatesJoin() {
        var graph = List.of(new Block(List.of(), List.of(1, 2)),
                new Block(List.of(new Move("x", 2)), List.of(3)),
                new Block(List.of(), List.of(3)),
                new Block(List.of(new Use("x", 4)), List.of()));
        assertEquals(List.of(new Diagnostic(3, 4, "x")), analyze(graph));
    }

    @Test void unaffectedPlaceRemainsUsable() {
        assertTrue(analyze(List.of(new Block(List.of(new Move("x", 1), new Use("y", 2)), List.of()))).isEmpty());
    }

    @Test void loopFindsRepeatedMove() {
        assertEquals(List.of(new Diagnostic(1, 2, "x")), analyze(List.of(
                new Block(List.of(), List.of(1)), new Block(List.of(new Move("x", 2)), List.of(1)))));
    }

    @Test void unreachableMoveDoesNotPolluteEntry() {
        assertTrue(analyze(List.of(new Block(List.of(new Use("x", 1)), List.of()),
                new Block(List.of(new Move("x", 2)), List.of(0)))).isEmpty());
    }

    @Test void rejectsInvalidEdges() {
        assertThrows(IllegalArgumentException.class, () -> analyze(List.of(new Block(List.of(), List.of(1)))));
    }
}
