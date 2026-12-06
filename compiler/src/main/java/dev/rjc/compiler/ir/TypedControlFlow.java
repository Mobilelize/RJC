package dev.rjc.compiler.ir;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** An explicit control-flow boundary for operations with ownership effects. */
public final class TypedControlFlow {
    private TypedControlFlow() {}

    public sealed interface Terminator permits Goto, Invoke, Exit {}

    public record Goto(int target) implements Terminator {
        public Goto { requireTarget(target); }
    }

    /** Effects of successful completion are applied only on the normal edge. */
    public record Invoke(int normal, int exceptional, List<OwnershipAnalysis.Op> normalEffects) implements Terminator {
        public Invoke {
            requireTarget(normal);
            requireTarget(exceptional);
            normalEffects = checkedEffects(normalEffects);
        }
    }

    public enum ExitKind { FALLTHROUGH, RETURN, THROW }

    public record Exit(ExitKind kind, int line) implements Terminator {
        public Exit { Objects.requireNonNull(kind, "exit kind"); }
    }

    public record Block(List<OwnershipAnalysis.Op> effects, Terminator terminator) {
        public Block {
            effects = checkedEffects(effects);
            Objects.requireNonNull(terminator, "terminator");
        }

        public OwnershipAnalysis.Block toOwnershipBlock() {
            var operations = new ArrayList<>(effects);
            var successors = switch (terminator) {
                case Goto go -> List.of(go.target());
                case Invoke invoke -> {
                    operations.add(new OwnershipAnalysis.MayThrow(invoke.exceptional()));
                    operations.addAll(invoke.normalEffects());
                    yield List.of(invoke.normal());
                }
                case Exit exit -> {
                    operations.add(new OwnershipAnalysis.Exit(exit.line()));
                    yield List.<Integer>of();
                }
            };
            return new OwnershipAnalysis.Block(operations, successors);
        }
    }

    private static List<OwnershipAnalysis.Op> checkedEffects(List<OwnershipAnalysis.Op> operations) {
        var effects = List.copyOf(operations);
        for (var effect : effects) {
            if (effect instanceof OwnershipAnalysis.MayThrow || effect instanceof OwnershipAnalysis.Exit) {
                throw new IllegalArgumentException("control flow belongs in the terminator");
            }
        }
        return effects;
    }

    private static void requireTarget(int target) {
        if (target < 0) throw new IllegalArgumentException("negative block target: " + target);
    }
}
