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
    public record End(String id, int line) implements Operation {
        public End(String id) { this(id, 0); }
    }
    public record Block(List<Operation> operations, List<Integer> successors) {
        public Block { operations = List.copyOf(operations); successors = List.copyOf(successors); }
    }
    public enum Reason { CONFLICT, MAY_NOT_BE_ACTIVE }
    public record Diagnostic(int block, int line, String loan, String conflictingLoan, Reason reason) {
        public Diagnostic(int block, int line, String loan, String conflictingLoan) {
            this(block, line, loan, conflictingLoan, Reason.CONFLICT);
        }
    }
    private record State(Set<String> active, Set<String> absent) {
        State copy() { return new State(new HashSet<>(active), new HashSet<>(absent)); }
        boolean join(State other) { return active.addAll(other.active) | absent.addAll(other.absent); }
    }

    /** Exact-name experiment only; different names are not proof of disjoint storage. */
    public static List<Diagnostic> analyze(List<Block> blocks) {
        return analyze(blocks, false);
    }

    /** Assume all place names may overlap; this does not infer or prove aliases. */
    public static List<Diagnostic> analyzeConservative(List<Block> blocks) {
        return analyze(blocks, true);
    }

    private static List<Diagnostic> analyze(List<Block> blocks, boolean unknownPlacesMayOverlap) {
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
        Map<Integer, State> incoming = new HashMap<>();
        incoming.put(0, new State(new HashSet<>(), new HashSet<>(definitions.keySet())));
        var queue = new ArrayDeque<Integer>();
        queue.add(0);
        Set<Diagnostic> errors = new HashSet<>();
        while (!queue.isEmpty()) {
            int index = queue.remove();
            State state = incoming.get(index).copy();
            for (Operation op : blocks.get(index).operations()) {
                if (op instanceof Borrow b) {
                    for (String id : state.active()) {
                        Borrow other = definitions.get(id);
                        if (id.equals(b.id()) || ((unknownPlacesMayOverlap || b.place().equals(other.place()))
                                && (b.kind() == Kind.EXCLUSIVE || other.kind() == Kind.EXCLUSIVE)))
                            errors.add(new Diagnostic(index, b.line(), b.id(), id));
                    }
                    state.active().add(b.id());
                    state.absent().remove(b.id());
                } else if (op instanceof End e) {
                    if (state.absent().contains(e.id()))
                        errors.add(new Diagnostic(index, e.line(), e.id(), e.id(), Reason.MAY_NOT_BE_ACTIVE));
                    state.active().remove(e.id());
                    state.absent().add(e.id());
                }
            }
            for (int target : blocks.get(index).successors()) {
                State previous = incoming.get(target);
                if (previous == null) { incoming.put(target, state.copy()); queue.add(target); }
                else if (previous.join(state)) queue.add(target);
            }
        }
        var result = new ArrayList<>(errors);
        result.sort(java.util.Comparator.comparingInt(Diagnostic::block).thenComparingInt(Diagnostic::line)
                .thenComparing(Diagnostic::loan).thenComparing(Diagnostic::conflictingLoan).thenComparing(Diagnostic::reason));
        return List.copyOf(result);
    }
}
