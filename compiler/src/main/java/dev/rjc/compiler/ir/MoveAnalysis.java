package dev.rjc.compiler.ir;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Experimental may-move analysis over an explicitly supplied control-flow graph. */
public final class MoveAnalysis {
    private MoveAnalysis() {}

    public sealed interface Operation permits Move, Use {}
    public record Move(String place, int line) implements Operation {}
    public record Use(String place, int line) implements Operation {}
    public record Block(List<Operation> operations, List<Integer> successors) {
        public Block {
            operations = List.copyOf(operations);
            successors = List.copyOf(successors);
        }
    }
    public record Diagnostic(int block, int line, String place) {}

    /** Returns uses or repeated moves that may occur after a move on any path. */
    public static List<Diagnostic> analyze(List<Block> blocks) {
        if (blocks.isEmpty()) throw new IllegalArgumentException("missing entry block");
        for (Block block : blocks) {
            for (int successor : block.successors()) {
                if (successor < 0 || successor >= blocks.size()) {
                    throw new IllegalArgumentException("invalid successor " + successor);
                }
            }
        }
        Map<Integer, Set<String>> incoming = new HashMap<>();
        incoming.put(0, new HashSet<>());
        var queue = new ArrayDeque<Integer>();
        queue.add(0);
        Set<Diagnostic> errors = new HashSet<>();
        while (!queue.isEmpty()) {
            int index = queue.remove();
            Set<String> moved = new HashSet<>(incoming.get(index));
            for (Operation op : blocks.get(index).operations()) {
                String place = op instanceof Move m ? m.place() : ((Use) op).place();
                int line = op instanceof Move m ? m.line() : ((Use) op).line();
                if (moved.contains(place)) errors.add(new Diagnostic(index, line, place));
                if (op instanceof Move) moved.add(place);
            }
            for (int successor : blocks.get(index).successors()) {
                Set<String> previous = incoming.get(successor);
                if (previous == null) {
                    incoming.put(successor, new HashSet<>(moved));
                    queue.add(successor);
                } else if (previous.addAll(moved)) {
                    queue.add(successor);
                }
            }
        }
        var result = new ArrayList<>(errors);
        result.sort(java.util.Comparator.comparingInt(Diagnostic::block)
                .thenComparingInt(Diagnostic::line).thenComparing(Diagnostic::place));
        return List.copyOf(result);
    }
}
