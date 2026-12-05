package dev.rjc.compiler.frontend;

import dev.rjc.compiler.ir.OwnershipAnalysis;
import java.util.ArrayList;
import java.util.List;

/** Conservative inventory bridge, not a Java control-flow lowering. */
public final class AuditOwnershipBridge {
    private AuditOwnershipBridge() {}

    public static List<OwnershipAnalysis.Block> lower(JavaSourceAudit.Result audit) {
        if (!audit.errors().isEmpty()) throw new IllegalArgumentException("cannot lower Java with compiler errors");
        var ops = new ArrayList<OwnershipAnalysis.Op>();
        // A flat inventory cannot prove reachability or completeness. Keep the
        // graph rejected until a real Java control-flow frontend replaces it.
        ops.add(new OwnershipAnalysis.UnknownEffect("Java control flow and allocation coverage are incomplete", 0));
        for (var site : audit.allocations()) {
            ops.add(new OwnershipAnalysis.Allocation(site.file() + "@" + site.startOffset() + ": " + site.syntax(),
                    OwnershipAnalysis.AllocationKind.UNRESOLVED,
                    "explicit Java allocation syntax; storage and effects not verified", line(site.line())));
        }
        for (var effect : audit.effects()) {
            ops.add(new OwnershipAnalysis.UnknownEffect(effect.file() + "@" + effect.startOffset() + ": " + effect.reason()
                    + ": " + effect.syntax(), line(effect.line())));
        }
        ops.add(new OwnershipAnalysis.Exit(0));
        return List.of(new OwnershipAnalysis.Block(ops, List.of()));
    }

    private static int line(long line) {
        return line > 0 && line <= Integer.MAX_VALUE ? (int) line : 0;
    }
}
