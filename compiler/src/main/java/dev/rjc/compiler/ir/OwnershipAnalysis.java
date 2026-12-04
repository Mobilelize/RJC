package dev.rjc.compiler.ir;

import java.util.*;

/** Experimental analysis for explicit whole-place operations; not a Java borrow checker. */
public final class OwnershipAnalysis {
    private OwnershipAnalysis() {}
    public enum Kind { SHARED, EXCLUSIVE }
    public enum AccessKind { READ, WRITE, MOVE }
    public sealed interface Op permits Access, Borrow, End, MayThrow {}
    public record Access(String place, AccessKind kind, int line) implements Op {}
    public record Borrow(String id, String place, Kind kind, int line) implements Op {}
    public record End(String id, int line) implements Op {
        public End(String id) { this(id, 0); }
    }
    /** Exceptional transfer occurs at this point, before subsequent operations. */
    public record MayThrow(int cleanupBlock) implements Op {}
    public record Block(List<Op> operations, List<Integer> successors) {
        public Block { operations = List.copyOf(operations); successors = List.copyOf(successors); }
    }
    public record Diagnostic(int block, int line, String message) {}
    private record State(Set<String> moved, Set<String> loans, Set<String> absentLoans) {
        State(Set<String> allLoans) { this(new HashSet<>(), new HashSet<>(), new HashSet<>(allLoans)); }
        State copy() { return new State(new HashSet<>(moved), new HashSet<>(loans), new HashSet<>(absentLoans)); }
        boolean join(State other) {
            boolean changed = moved.addAll(other.moved);
            return absentLoans.addAll(other.absentLoans) | loans.addAll(other.loans) | changed;
        }
    }

    public static List<Diagnostic> analyze(List<Block> blocks) {
        if (blocks.isEmpty()) throw new IllegalArgumentException("missing entry block");
        Map<String, Borrow> definitions = new HashMap<>();
        for (Block block : blocks) {
            for (int successor : block.successors())
                if (successor < 0 || successor >= blocks.size()) throw new IllegalArgumentException("invalid successor");
            for (Op op : block.operations())
                if (op instanceof Borrow b && definitions.putIfAbsent(b.id(), b) != null)
                    throw new IllegalArgumentException("duplicate loan: " + b.id());
                else if (op instanceof MayThrow t && (t.cleanupBlock() < 0 || t.cleanupBlock() >= blocks.size()))
                    throw new IllegalArgumentException("invalid cleanup block");
        }
        for (Block block : blocks) for (Op op : block.operations())
            if (op instanceof End e && !definitions.containsKey(e.id())) throw new IllegalArgumentException("unknown loan: " + e.id());

        Map<Integer, State> incoming = new HashMap<>();
        incoming.put(0, new State(definitions.keySet()));
        var queue = new ArrayDeque<Integer>();
        queue.add(0);
        Set<Diagnostic> errors = new HashSet<>();
        while (!queue.isEmpty()) {
            int index = queue.remove();
            State state = incoming.get(index).copy();
            for (Op op : blocks.get(index).operations()) {
                if (op instanceof Access a) {
                    if (state.moved().contains(a.place())) errors.add(new Diagnostic(index, a.line(), "use of possibly moved " + a.place()));
                    for (String id : state.loans()) {
                        Borrow b = definitions.get(id);
                        if (b.place().equals(a.place()) && (a.kind() != AccessKind.READ || b.kind() == Kind.EXCLUSIVE))
                            errors.add(new Diagnostic(index, a.line(), a.kind() + " conflicts with loan " + id));
                    }
                    if (a.kind() == AccessKind.MOVE) state.moved().add(a.place());
                } else if (op instanceof Borrow b) {
                    if (state.moved().contains(b.place())) errors.add(new Diagnostic(index, b.line(), "borrow of possibly moved " + b.place()));
                    for (String id : state.loans()) {
                        Borrow other = definitions.get(id);
                        if (b.place().equals(other.place()) && (b.kind() == Kind.EXCLUSIVE || other.kind() == Kind.EXCLUSIVE))
                            errors.add(new Diagnostic(index, b.line(), "loan " + b.id() + " conflicts with loan " + id));
                    }
                    state.loans().add(b.id());
                    state.absentLoans().remove(b.id());
                } else if (op instanceof End e) {
                    if (state.absentLoans().contains(e.id()))
                        errors.add(new Diagnostic(index, e.line(), "loan may not be active: " + e.id()));
                    state.loans().remove(e.id());
                    state.absentLoans().add(e.id());
                }
                else if (op instanceof MayThrow t) propagate(t.cleanupBlock(), state, incoming, queue);
            }
            for (int successor : blocks.get(index).successors()) {
                propagate(successor, state, incoming, queue);
            }
        }
        var result = new ArrayList<>(errors);
        result.sort(Comparator.comparingInt(Diagnostic::block).thenComparingInt(Diagnostic::line).thenComparing(Diagnostic::message));
        return List.copyOf(result);
    }

    private static void propagate(int target, State state, Map<Integer, State> incoming, ArrayDeque<Integer> queue) {
        State previous = incoming.get(target);
        if (previous == null) { incoming.put(target, state.copy()); queue.add(target); }
        else if (previous.join(state)) queue.add(target);
    }
}
