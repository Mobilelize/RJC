package dev.rjc.compiler.ir;

import java.util.*;

/** Experimental analysis for explicit ownership operations and checked integer slots. */
public final class OwnershipAnalysis {
    private OwnershipAnalysis() {}
    public enum Kind { SHARED, EXCLUSIVE }
    public enum AccessKind { READ, READ_EXCLUSIVE, WRITE, MOVE, RELEASE }
    public sealed interface Op permits Access, Borrow, Reborrow, End, MayThrow, Declare, Own, Initialize, Input, Exit, Transfer, TransferInto, CloseIfOwned, LoanAccess, UnknownEffect, Allocation {}
    public record Access(OwnershipPlace location, AccessKind kind, int line) implements Op {
        public Access {
            Objects.requireNonNull(location, "location");
            Objects.requireNonNull(kind, "access kind");
            if (location instanceof OwnershipPlace.IntSlot && (kind == AccessKind.MOVE || kind == AccessKind.RELEASE)) {
                throw new IllegalArgumentException("ownership transfer and release require a whole place");
            }
        }
        public Access(String place, AccessKind kind, int line) { this(new OwnershipPlace.Whole(place), kind, line); }
        public String place() { return location.base(); }
    }
    public record Borrow(String id, OwnershipPlace location, Kind kind, int line) implements Op {
        public Borrow { requireName(id); Objects.requireNonNull(location, "location"); Objects.requireNonNull(kind, "borrow kind"); }
        public Borrow(String id, String place, Kind kind, int line) { this(id, new OwnershipPlace.Whole(place), kind, line); }
        public String place() { return location.base(); }
    }
    public record Reborrow(String id, String parent, Kind kind, int line) implements Op {
        public Reborrow { requireName(id); requireName(parent); Objects.requireNonNull(kind, "borrow kind"); }
    }
    public enum LoanAccessKind { READ, WRITE }
    public record LoanAccess(String id, LoanAccessKind kind, int line) implements Op {
        public LoanAccess { requireName(id); Objects.requireNonNull(kind, "loan access kind"); }
    }
    public enum EndOrigin { EXPLICIT, INFERRED }
    public record End(String id, int line, EndOrigin origin) implements Op {
        public End { requireName(id); Objects.requireNonNull(origin, "end origin"); }
        public End(String id, int line) { this(id, line, EndOrigin.EXPLICIT); }
        public End(String id) { this(id, 0, EndOrigin.EXPLICIT); }
    }
    /** Exceptional transfer occurs at this point, before subsequent operations. */
    public record MayThrow(int cleanupBlock) implements Op {}
    /** Introduces a fresh, explicitly tracked ownership obligation. */
    public record Own(String place, int line) implements Op { public Own { requireName(place); } }
    /** Declares a tracked place without giving it an owned value. */
    public record Declare(String place, int line) implements Op { public Declare { requireName(place); } }
    /** Initializes a previously declared whole place after its prior ownership ended. */
    public record Initialize(String place, int line) implements Op { public Initialize { requireName(place); } }
    /** A borrowed input without a local cleanup obligation; its caller contract remains unverified. */
    public record Input(String place, int line) implements Op { public Input { requireName(place); } }
    public record Transfer(String source, String destination, int line) implements Op {
        public Transfer { requireName(source); requireName(destination); }
    }
    /** Moves an owned value into an existing place whose previous value is gone. */
    public record TransferInto(String source, String destination, int line) implements Op {
        public TransferInto { requireName(source); requireName(destination); }
    }
    /** Closes an owner handle if it still owns a resource; moved and closed handles are no-ops. */
    public record CloseIfOwned(String place, int line) implements Op { public CloseIfOwned { requireName(place); } }
    private static void requireName(String name) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("IR name must not be null or blank");
    }
    /** A source operation whose ownership, allocation or other effects are not verified. */
    public record UnknownEffect(String description, int line) implements Op {}
    public enum AllocationKind { DETERMINISTIC, MANAGED, ELIMINATED, UNRESOLVED }
    /** Classification is a claim, not proof; evidence verification is not yet implemented. */
    public record Allocation(String site, AllocationKind kind, String evidence, int line) implements Op {
        public Allocation {
            Objects.requireNonNull(site);
            Objects.requireNonNull(kind);
            if (site.isBlank() || evidence == null || evidence.isBlank())
                throw new IllegalArgumentException("allocation site and evidence are required");
        }
    }
    /** Checks obligations on a terminal normal or exceptional exit. */
    public record Exit(int line) implements Op {}
    public record Block(List<Op> operations, List<Integer> successors) {
        public Block { operations = List.copyOf(operations); successors = List.copyOf(successors); }
    }
    public record Diagnostic(int block, int line, String message) {}

    /** Conservative experiment: no claimed allocation classification is trusted yet. */
    public static List<Diagnostic> analyzeDeterministic(List<Block> blocks) {
        var diagnostics = new ArrayList<>(analyzeConservativeComplete(blocks));
        var visited = new HashSet<Integer>();
        var queue = new ArrayDeque<Integer>();
        queue.add(0);
        while (!queue.isEmpty()) {
            int index = queue.remove();
            if (!visited.add(index)) continue;
            Block block = blocks.get(index);
            for (int target : block.successors()) queue.add(target);
            for (Op op : block.operations()) {
                if (op instanceof MayThrow t) queue.add(t.cleanupBlock());
                else if (op instanceof Allocation a) {
                    String message = switch (a.kind()) {
                        case MANAGED -> "managed allocation not permitted: ";
                        case UNRESOLVED -> "unresolved allocation: ";
                        case DETERMINISTIC, ELIMINATED -> "allocation classification not verified: ";
                    };
                    diagnostics.add(new Diagnostic(index, a.line(), message + a.site()));
                }
            }
        }
        diagnostics.sort(Comparator.comparingInt(Diagnostic::block).thenComparingInt(Diagnostic::line).thenComparing(Diagnostic::message));
        return List.copyOf(diagnostics);
    }

    /** Analyze a complete graph, requiring every reachable terminal block to have an explicit exit. */
    public static List<Diagnostic> analyzeComplete(List<Block> blocks) {
        return analyzeComplete(blocks, false);
    }

    /** Require complete-graph checks while assuming distinct place names may overlap. */
    public static List<Diagnostic> analyzeConservativeComplete(List<Block> blocks) {
        return analyzeComplete(blocks, true);
    }

    private static List<Diagnostic> analyzeComplete(List<Block> blocks, boolean unknownPlacesMayOverlap) {
        var diagnostics = new ArrayList<>(analyze(blocks, unknownPlacesMayOverlap));
        Set<String> declared = new HashSet<>();
        for (int index = 0; index < blocks.size(); index++) for (Op op : blocks.get(index).operations()) {
            String introduced = null;
            int line = 0;
            if (op instanceof Declare declaration) { introduced = declaration.place(); line = declaration.line(); }
            else if (op instanceof Own owner) { introduced = owner.place(); line = owner.line(); }
            else if (op instanceof Input input) { introduced = input.place(); line = input.line(); }
            else if (op instanceof Transfer transfer) { introduced = transfer.destination(); line = transfer.line(); }
            if (introduced != null && !declared.add(introduced))
                diagnostics.add(new Diagnostic(index, line, "duplicate owner introduction: " + introduced));
        }
        var visited = new HashSet<Integer>();
        var queue = new ArrayDeque<Integer>();
        queue.add(0);
        while (!queue.isEmpty()) {
            int index = queue.remove();
            if (!visited.add(index)) continue;
            Block block = blocks.get(index);
            for (int target : block.successors()) queue.add(target);
            for (Op op : block.operations()) {
                if (op instanceof MayThrow t) queue.add(t.cleanupBlock());
                else if (op instanceof UnknownEffect effect)
                    diagnostics.add(new Diagnostic(index, effect.line(), "unresolved effect: " + effect.description()));
                else if (op instanceof Input input)
                    diagnostics.add(new Diagnostic(index, input.line(), "unverified input contract: " + input.place()));
                else if (op instanceof Access a && !declared.contains(a.place()))
                    diagnostics.add(new Diagnostic(index, a.line(), "untracked owner: " + a.place()));
                else if (op instanceof Access a && a.kind() == AccessKind.MOVE)
                    diagnostics.add(new Diagnostic(index, a.line(), "unverified ownership escape: " + a.place()));
                else if (op instanceof Borrow b && !declared.contains(b.place()))
                    diagnostics.add(new Diagnostic(index, b.line(), "untracked owner: " + b.place()));
                else if (op instanceof Initialize init && !declared.contains(init.place()))
                    diagnostics.add(new Diagnostic(index, init.line(), "untracked owner: " + init.place()));
                else if (op instanceof CloseIfOwned close && !declared.contains(close.place()))
                    diagnostics.add(new Diagnostic(index, close.line(), "untracked owner: " + close.place()));
                else if (op instanceof Transfer t && !declared.contains(t.source()))
                    diagnostics.add(new Diagnostic(index, t.line(), "untracked owner: " + t.source()));
                else if (op instanceof TransferInto t) {
                    if (!declared.contains(t.source())) diagnostics.add(new Diagnostic(index, t.line(), "untracked owner: " + t.source()));
                    if (!declared.contains(t.destination())) diagnostics.add(new Diagnostic(index, t.line(), "untracked owner: " + t.destination()));
                }
            }
            if (block.successors().isEmpty()
                    && (block.operations().isEmpty() || !(block.operations().get(block.operations().size() - 1) instanceof Exit))) {
                diagnostics.add(new Diagnostic(index, 0, "reachable terminal block lacks explicit exit"));
            }
        }
        diagnostics.sort(Comparator.comparingInt(Diagnostic::block).thenComparingInt(Diagnostic::line).thenComparing(Diagnostic::message));
        return List.copyOf(diagnostics);
    }
    private record State(Set<String> moved, Set<String> released, Set<String> loans, Set<String> absentLoans, Set<String> obligations, Set<String> absentOwners, Set<String> uninitialized) {
        State(Set<String> allLoans, Set<String> owners) { this(new HashSet<>(), new HashSet<>(), new HashSet<>(), new HashSet<>(allLoans), new HashSet<>(), new HashSet<>(owners), new HashSet<>(owners)); }
        State copy() { return new State(new HashSet<>(moved), new HashSet<>(released), new HashSet<>(loans), new HashSet<>(absentLoans), new HashSet<>(obligations), new HashSet<>(absentOwners), new HashSet<>(uninitialized)); }
        boolean join(State other) {
            boolean changed = moved.addAll(other.moved);
            return uninitialized.addAll(other.uninitialized) | absentOwners.addAll(other.absentOwners) | obligations.addAll(other.obligations) | released.addAll(other.released) | absentLoans.addAll(other.absentLoans) | loans.addAll(other.loans) | changed;
        }
    }

    public static List<Diagnostic> analyze(List<Block> blocks) {
        return analyze(blocks, false);
    }

    private static boolean ancestorOf(String ancestor, String descendant, Map<String, String> parents) {
        for (String current = parents.get(descendant); current != null; current = parents.get(current))
            if (current.equals(ancestor)) return true;
        return false;
    }

    private static List<Diagnostic> analyze(List<Block> blocks, boolean unknownPlacesMayOverlap) {
        if (blocks.isEmpty()) throw new IllegalArgumentException("missing entry block");
        Map<String, Borrow> definitions = new HashMap<>();
        Map<String, Reborrow> unresolved = new HashMap<>();
        Map<String, String> parents = new HashMap<>();
        Set<String> loanIds = new HashSet<>();
        Set<String> owners = new HashSet<>();
        Set<String> inputs = new HashSet<>();
        for (Block block : blocks) {
            for (Op op : block.operations()) {
                if (op instanceof Declare d) owners.add(d.place());
                if (op instanceof Own o) owners.add(o.place());
                if (op instanceof Input input) { owners.add(input.place()); inputs.add(input.place()); }
                if (op instanceof Transfer t) { owners.add(t.source()); owners.add(t.destination()); }
            }
            for (int i = 0; i < block.operations().size(); i++)
                if (block.operations().get(i) instanceof Exit && (i != block.operations().size() - 1 || !block.successors().isEmpty()))
                    throw new IllegalArgumentException("exit must terminate a block");
            for (int successor : block.successors())
                if (successor < 0 || successor >= blocks.size()) throw new IllegalArgumentException("invalid successor");
            for (Op op : block.operations())
                if (op instanceof Borrow b) {
                    if (!loanIds.add(b.id())) throw new IllegalArgumentException("duplicate loan: " + b.id());
                    definitions.put(b.id(), b);
                } else if (op instanceof Reborrow r) {
                    if (!loanIds.add(r.id())) throw new IllegalArgumentException("duplicate loan: " + r.id());
                    unresolved.put(r.id(), r);
                    parents.put(r.id(), r.parent());
                }
                else if (op instanceof MayThrow t && (t.cleanupBlock() < 0 || t.cleanupBlock() >= blocks.size()))
                    throw new IllegalArgumentException("invalid cleanup block");
        }
        while (!unresolved.isEmpty()) {
            boolean progress = false;
            for (var iterator = unresolved.values().iterator(); iterator.hasNext();) {
                Reborrow r = iterator.next();
                Borrow parent = definitions.get(r.parent());
                if (parent != null) {
                    definitions.put(r.id(), new Borrow(r.id(), parent.location(), r.kind(), r.line()));
                    iterator.remove();
                    progress = true;
                }
            }
            if (!progress) throw new IllegalArgumentException("unknown or cyclic reborrow parent");
        }
        for (Block block : blocks) for (Op op : block.operations())
            if (op instanceof End e && !definitions.containsKey(e.id())) throw new IllegalArgumentException("unknown loan: " + e.id());
            else if (op instanceof LoanAccess a && !definitions.containsKey(a.id())) throw new IllegalArgumentException("unknown loan: " + a.id());

        Map<Integer, State> incoming = new HashMap<>();
        incoming.put(0, new State(definitions.keySet(), owners));
        var queue = new ArrayDeque<Integer>();
        queue.add(0);
        Set<Diagnostic> errors = new HashSet<>();
        while (!queue.isEmpty()) {
            int index = queue.remove();
            State state = incoming.get(index).copy();
            for (Op op : blocks.get(index).operations()) {
                if (op instanceof Access a) {
                    if (inputs.contains(a.place()) && a.kind() != AccessKind.READ && a.kind() != AccessKind.READ_EXCLUSIVE)
                        errors.add(new Diagnostic(index, a.line(), "read-only input does not permit " + a.kind() + ": " + a.place()));
                    if (owners.contains(a.place()) && state.uninitialized().contains(a.place()))
                        errors.add(new Diagnostic(index, a.line(), "owner may not be initialized: " + a.place()));
                    if (state.moved().contains(a.place())) errors.add(new Diagnostic(index, a.line(), "use of possibly moved " + a.place()));
                    if (state.released().contains(a.place())) errors.add(new Diagnostic(index, a.line(), "use of possibly released " + a.place()));
                    for (String id : state.loans()) {
                        Borrow b = definitions.get(id);
                        boolean overlap = a.kind() == AccessKind.READ_EXCLUSIVE
                                ? b.location().overlapsWhole(a.place(), unknownPlacesMayOverlap)
                                : b.location().overlaps(a.location(), unknownPlacesMayOverlap);
                        if (overlap && (a.kind() != AccessKind.READ || b.kind() == Kind.EXCLUSIVE))
                            errors.add(new Diagnostic(index, a.line(), a.kind() + " conflicts with loan " + id));
                    }
                    if (a.kind() == AccessKind.MOVE) state.moved().add(a.place());
                    if (a.kind() == AccessKind.RELEASE) state.released().add(a.place());
                    if (a.kind() == AccessKind.MOVE || a.kind() == AccessKind.RELEASE) {
                        state.obligations().remove(a.place());
                        if (owners.contains(a.place())) state.absentOwners().add(a.place());
                    }
                } else if (op instanceof CloseIfOwned close) {
                    if (inputs.contains(close.place()))
                        errors.add(new Diagnostic(index, close.line(), "read-only input does not permit RELEASE: " + close.place()));
                    if (owners.contains(close.place()) && state.uninitialized().contains(close.place()))
                        errors.add(new Diagnostic(index, close.line(), "owner may not be initialized: " + close.place()));
                    for (String id : state.loans())
                        if (definitions.get(id).location().overlapsWhole(close.place(), unknownPlacesMayOverlap))
                            errors.add(new Diagnostic(index, close.line(), "RELEASE conflicts with loan " + id));
                    state.obligations().remove(close.place());
                    state.absentOwners().add(close.place());
                    state.released().add(close.place());
                } else if (op instanceof Borrow b) {
                    if (inputs.contains(b.place()) && b.kind() == Kind.EXCLUSIVE)
                        errors.add(new Diagnostic(index, b.line(), "exclusive borrow of read-only input: " + b.place()));
                    if (owners.contains(b.place()) && state.uninitialized().contains(b.place()))
                        errors.add(new Diagnostic(index, b.line(), "owner may not be initialized: " + b.place()));
                    if (state.moved().contains(b.place())) errors.add(new Diagnostic(index, b.line(), "borrow of possibly moved " + b.place()));
                    if (state.released().contains(b.place())) errors.add(new Diagnostic(index, b.line(), "borrow of possibly released " + b.place()));
                    for (String id : state.loans()) {
                        Borrow other = definitions.get(id);
                        if (id.equals(b.id()) || (b.location().overlaps(other.location(), unknownPlacesMayOverlap)
                                && (b.kind() == Kind.EXCLUSIVE || other.kind() == Kind.EXCLUSIVE)))
                            errors.add(new Diagnostic(index, b.line(), "loan " + b.id() + " conflicts with loan " + id));
                    }
                    state.loans().add(b.id());
                    state.absentLoans().remove(b.id());
                } else if (op instanceof Reborrow r) {
                    Borrow parent = definitions.get(r.parent());
                    Borrow child = definitions.get(r.id());
                    if (state.absentLoans().contains(r.parent()))
                        errors.add(new Diagnostic(index, r.line(), "parent loan may not be active: " + r.parent()));
                    if (r.kind() == Kind.EXCLUSIVE && parent.kind() != Kind.EXCLUSIVE)
                        errors.add(new Diagnostic(index, r.line(), "cannot mutably reborrow shared loan: " + r.parent()));
                    for (String id : state.loans()) {
                        if (id.equals(r.parent()) || ancestorOf(id, r.parent(), parents)) continue;
                        Borrow other = definitions.get(id);
                        if (id.equals(r.id()) || (child.location().overlaps(other.location(), unknownPlacesMayOverlap)
                                && (child.kind() == Kind.EXCLUSIVE || other.kind() == Kind.EXCLUSIVE)))
                            errors.add(new Diagnostic(index, r.line(), "loan " + r.id() + " conflicts with loan " + id));
                    }
                    state.loans().add(r.id());
                    state.absentLoans().remove(r.id());
                } else if (op instanceof LoanAccess a) {
                    if (state.absentLoans().contains(a.id()))
                        errors.add(new Diagnostic(index, a.line(), "loan may not be active: " + a.id()));
                    if (a.kind() == LoanAccessKind.WRITE && definitions.get(a.id()).kind() != Kind.EXCLUSIVE)
                        errors.add(new Diagnostic(index, a.line(), "cannot write through shared loan: " + a.id()));
                    for (String id : state.loans()) if (ancestorOf(a.id(), id, parents))
                        errors.add(new Diagnostic(index, a.line(), "loan access conflicts with reborrow " + id));
                } else if (op instanceof End e) {
                    if (state.absentLoans().contains(e.id()))
                        errors.add(new Diagnostic(index, e.line(), "loan may not be active: " + e.id()));
                    for (String id : state.loans()) if (ancestorOf(e.id(), id, parents))
                        errors.add(new Diagnostic(index, e.line(), "loan end conflicts with reborrow " + id));
                    state.loans().remove(e.id());
                    state.absentLoans().add(e.id());
                }
                else if (op instanceof MayThrow t) propagate(t.cleanupBlock(), state, incoming, queue);
                else if (op instanceof Input input) {
                    if (!state.absentOwners().contains(input.place()))
                        errors.add(new Diagnostic(index, input.line(), "input may already be initialized: " + input.place()));
                    state.absentOwners().remove(input.place());
                    state.uninitialized().remove(input.place());
                } else if (op instanceof Own o) {
                    if (state.obligations().contains(o.place())) errors.add(new Diagnostic(index, o.line(), "ownership may already be active: " + o.place()));
                    if (unknownPlacesMayOverlap) for (String other : state.obligations())
                        if (!other.equals(o.place()))
                            errors.add(new Diagnostic(index, o.line(), "ownership may overlap: " + o.place() + " and " + other));
                    if (state.moved().contains(o.place()) || state.released().contains(o.place()))
                        errors.add(new Diagnostic(index, o.line(), "reinitialization is not supported: " + o.place()));
                    state.obligations().add(o.place());
                    state.absentOwners().remove(o.place());
                    state.uninitialized().remove(o.place());
                } else if (op instanceof Initialize init) {
                    if (inputs.contains(init.place()))
                        errors.add(new Diagnostic(index, init.line(), "cannot initialize read-only input: " + init.place()));
                    if (state.obligations().contains(init.place()))
                        errors.add(new Diagnostic(index, init.line(), "ownership may already be active: " + init.place()));
                    if (unknownPlacesMayOverlap) for (String other : state.obligations())
                        if (!other.equals(init.place()))
                            errors.add(new Diagnostic(index, init.line(), "ownership may overlap: " + init.place() + " and " + other));
                    for (String id : state.loans())
                        if (definitions.get(id).location().overlapsWhole(init.place(), unknownPlacesMayOverlap))
                            errors.add(new Diagnostic(index, init.line(), "initialization conflicts with loan " + id));
                    state.moved().remove(init.place());
                    state.released().remove(init.place());
                    state.obligations().add(init.place());
                    state.absentOwners().remove(init.place());
                    state.uninitialized().remove(init.place());
                } else if (op instanceof Transfer t) {
                    if (inputs.contains(t.source())) errors.add(new Diagnostic(index, t.line(), "cannot transfer read-only input: " + t.source()));
                    if (t.source().equals(t.destination())) errors.add(new Diagnostic(index, t.line(), "transfer source equals destination"));
                    if (state.absentOwners().contains(t.source())) errors.add(new Diagnostic(index, t.line(), "source may not be owned: " + t.source()));
                    if (state.obligations().contains(t.destination()) || state.moved().contains(t.destination()) || state.released().contains(t.destination()))
                        errors.add(new Diagnostic(index, t.line(), "destination is not fresh: " + t.destination()));
                    for (String id : state.loans()) if (definitions.get(id).location().overlapsWhole(t.source(), unknownPlacesMayOverlap)
                            || definitions.get(id).location().overlapsWhole(t.destination(), unknownPlacesMayOverlap))
                        errors.add(new Diagnostic(index, t.line(), "transfer conflicts with loan " + id));
                    state.obligations().remove(t.source());
                    state.absentOwners().add(t.source());
                    state.moved().add(t.source());
                    state.obligations().add(t.destination());
                    state.absentOwners().remove(t.destination());
                    state.uninitialized().remove(t.destination());
                } else if (op instanceof TransferInto t) {
                    if (inputs.contains(t.source())) errors.add(new Diagnostic(index, t.line(), "cannot transfer read-only input: " + t.source()));
                    if (inputs.contains(t.destination())) errors.add(new Diagnostic(index, t.line(), "cannot initialize read-only input: " + t.destination()));
                    if (t.source().equals(t.destination())) errors.add(new Diagnostic(index, t.line(), "transfer source equals destination"));
                    if (state.absentOwners().contains(t.source())) errors.add(new Diagnostic(index, t.line(), "source may not be owned: " + t.source()));
                    if (state.obligations().contains(t.destination())) errors.add(new Diagnostic(index, t.line(), "ownership may already be active: " + t.destination()));
                    for (String id : state.loans())
                        if (definitions.get(id).location().overlapsWhole(t.source(), unknownPlacesMayOverlap)
                                || definitions.get(id).location().overlapsWhole(t.destination(), unknownPlacesMayOverlap))
                            errors.add(new Diagnostic(index, t.line(), "transfer conflicts with loan " + id));
                    state.obligations().remove(t.source());
                    state.absentOwners().add(t.source());
                    state.moved().add(t.source());
                    state.moved().remove(t.destination());
                    state.released().remove(t.destination());
                    state.obligations().add(t.destination());
                    state.absentOwners().remove(t.destination());
                    state.uninitialized().remove(t.destination());
                } else if (op instanceof Exit e) {
                    for (String place : state.obligations()) errors.add(new Diagnostic(index, e.line(), "resource may remain owned at exit: " + place));
                    for (String loan : state.loans()) errors.add(new Diagnostic(index, e.line(), "loan may remain active at exit: " + loan));
                }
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
