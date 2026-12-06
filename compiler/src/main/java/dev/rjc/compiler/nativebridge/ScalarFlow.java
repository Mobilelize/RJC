package dev.rjc.compiler.nativebridge;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import static dev.rjc.compiler.nativebridge.NativeIr.*;

/** Typed basic blocks for scalar Java statements. Checked expressions exit through the region's Rust Result. */
final class ScalarFlow {
    private ScalarFlow() {}

    record Store(Local destination, Expr value) {
        Store {
            if (destination.type() != value.type() || !(destination.type() instanceof Primitive)) {
                throw new IllegalArgumentException("scalar store requires a matching primitive local");
            }
        }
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

    record Block(List<Store> statements, Terminator terminator) {
        Block { statements = List.copyOf(statements); }

        boolean checksArithmetic() {
            if (statements.stream().anyMatch(store -> ScalarRegion.checksArithmetic(store.value()))) return true;
            return switch (terminator) {
                case Jump ignored -> false;
                case Branch branch -> ScalarRegion.checksArithmetic(branch.condition());
                case Return result -> ScalarRegion.checksArithmetic(result.value());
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

        @Override public boolean checksArithmetic() {
            return reachableBlocks().values().stream().anyMatch(Block::checksArithmetic);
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
