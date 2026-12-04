package dev.rjc.compiler.ir;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Experimental whole-place borrow conflict analysis with explicit loan ends. */
public final class BorrowAnalysis {
    private BorrowAnalysis() {}
    public enum Kind { SHARED, EXCLUSIVE }
    public sealed interface Operation permits Borrow, End {}
    public record Borrow(String id, String place, Kind kind, int line) implements Operation {}
    public record End(String id) implements Operation {}
    public record Block(List<Operation> operations, List<Integer> successors) {
        public Block { operations = List.copyOf(operations); successors = List.copyOf(successors); }
    }
    public record Diagnostic(int block, int line, String loan, String conflictingLoan) {}

    /** Loans active on any incoming path are conservatively retained at joins. */
    public static List<Diagnostic> analyze(List<Block> blocks) {
        if (blocks.isEmpty()) throw new IllegalArgumentException("missing entry block");
        Map<String, Borrow> definitions = new HashMap<>();
        for (Block block : blocks) {
            for (int target : block.successors()) {
                if (target < 0 || target >= blocks.size()) throw new IllegalArgumentException("invalid successor");
            }
            for (Operation op : block.operations()) {
                if (op instanceof Borrow b && definitions.putIfAbsent(b.id(), b) != null)
                    throw new IllegalArgumentException("duplicate loan id: " + b.id());
            }
        }
        for (Block block : blocks) for (Operation op : block.operations()) {
            if (op instanceof End e && !definitions.containsKey(e.id()))
                throw new IllegalArgumentException("unknown loan id: " + e.id());
        }
        Map<Integer, Set<String>> incoming = new HashMap<>();
        incoming.put(0, new HashSet<>());
        var queue = new ArrayDeque<Integer>();
        queue.add(0);
        Set<Diagnostic> errors = new HashSet<>();
        while (!queue.isEmpty()) {
            int index = queue.remove();
            Set<String> active = new HashSet<>(incoming.get(index));
            for (Operation op : blocks.get(index).operations()) {
                if (op instanceof Borrow b) {
                    for (String id : active) {
                        Borrow other = definitions.get(id);
                        if (b.place().equals(other.place()) && (b.kind() == Kind.EXCLUSIVE || other.kind() == Kind.EXCLUSIVE))
                            errors.add(new Diagnostic(index, b.line(), b.id(), id));
                    }
                    active.add(b.id());
                } else if (op instanceof End e) active.remove(e.id());
            }
            for (int target : blocks.get(index).successors()) {
                Set<String> previous = incoming.get(target);
                if (previous == null) { incoming.put(target, new HashSet<>(active)); queue.add(target); }
                else if (previous.addAll(active)) queue.add(target);
            }
        }
        var result = new ArrayList<>(errors);
        result.sort(java.util.Comparator.comparingInt(Diagnostic::block).thenComparingInt(Diagnostic::line)
                .thenComparing(Diagnostic::loan).thenComparing(Diagnostic::conflictingLoan));
        return List.copyOf(result);
    }
}
