package dev.rjc.compiler.nativebridge;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import static dev.rjc.compiler.nativebridge.NativeIr.*;

/** Typed basic blocks for scalar Java statements. Checked expressions exit through the region's Rust Result. */
final class ScalarFlow {
    private ScalarFlow() {}

    sealed interface Statement permits Store, WriteElement {
        Local destination();
        boolean mayFail();
    }

    record Store(Local destination, Expr value) implements Statement {
        Store {
            if (destination.type() != value.type() || !(destination.type() instanceof Primitive)) {
                throw new IllegalArgumentException("scalar store requires a matching primitive local");
            }
        }
        @Override public boolean mayFail() { return ScalarRegion.mayFail(value); }
    }

    /** The optional previous-value local is scoped to evaluation of the compound assignment. */
    record WriteElement(Place target, Local previous, Expr value) implements Statement {
        WriteElement {
            if (!target.ownedPrimitiveElement() || target.type() != value.type()
                    || previous != null && previous.type() != target.type()) {
                throw new IllegalArgumentException("element write requires a matching primitive element in owned storage");
            }
        }
        @Override public Local destination() { return target.base(); }
        @Override public boolean mayFail() { return true; }
    }

    sealed interface Terminator permits Jump, Branch, Return {
        List<Integer> successors();
    }

    record Jump(int target) implements Terminator {
        @Override public List<Integer> successors() { return List.of(target); }
    }

    record Branch(Expr condition, int onTrue, int onFalse) implements Terminator {
        Branch {
            if (condition.type() != Primitive.BOOL) throw new IllegalArgumentException("branch requires boolean");
        }
        @Override public List<Integer> successors() { return List.of(onTrue, onFalse); }
    }

    record Return(Expr value) implements Terminator {
        @Override public List<Integer> successors() { return List.of(); }
    }

    record Block(List<Statement> statements, Terminator terminator) {
        Block { statements = List.copyOf(statements); }

        boolean mayFail() {
            if (statements.stream().anyMatch(Statement::mayFail)) return true;
            return switch (terminator) {
                case Jump ignored -> false;
                case Branch branch -> ScalarRegion.mayFail(branch.condition());
                case Return result -> ScalarRegion.mayFail(result.value());
            };
        }
    }

    record Graph(Signature signature, List<Local> parameters, List<Local> locals, int entry, List<Block> blocks)
            implements ScalarBody {
        Graph {
            parameters = List.copyOf(parameters);
            locals = List.copyOf(locals);
            blocks = List.copyOf(blocks);
            if (!signature.parameters().equals(parameters.stream().map(Local::type).toList())) {
                throw new IllegalArgumentException("parameter locals must match the signature");
            }
            var known = new HashSet<>(parameters);
            known.addAll(locals);
            for (var block : blocks) {
                if (block.statements().stream().anyMatch(store -> !known.contains(store.destination()))) {
                    throw new IllegalArgumentException("store to an unknown scalar local");
                }
                if (block.terminator() instanceof Return output && output.value().type() != signature.result()) {
                    throw new IllegalArgumentException("return must match the scalar signature");
                }
            }
            reachable(entry, blocks);
        }

        Map<Integer, Block> reachableBlocks() { return reachable(entry, blocks); }

        @Override public boolean mayFail() {
            return reachableBlocks().values().stream().anyMatch(Block::mayFail);
        }
    }

    private static Map<Integer, Block> reachable(int entry, List<Block> blocks) {
        var reachable = new TreeMap<Integer, Block>();
        var pending = new ArrayDeque<Integer>();
        pending.add(entry);
        while (!pending.isEmpty()) {
            int target = pending.removeFirst();
            if (target < 0 || target >= blocks.size()) {
                throw new IllegalArgumentException("scalar path reaches the end without returning a result");
            }
            var block = blocks.get(target);
            if (reachable.putIfAbsent(target, block) == null) pending.addAll(block.terminator().successors());
        }
        return reachable;
    }
}
