package dev.rjc.compiler.frontend;

import dev.rjc.compiler.ir.OwnershipAnalysis;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Reads Stage 1 compiler-emitted operations; it does not prove exception coverage. */
public final class Stage1OwnershipIr {
    private Stage1OwnershipIr() {}

    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("Usage: Stage1OwnershipIr <operations.ir>");
            System.exit(2);
        }
        try {
            for (var diagnostic : OwnershipAnalysis.analyzeDeterministic(read(Path.of(args[0]))))
                System.out.printf("%s:%d: %s%n", args[0], diagnostic.line(), diagnostic.message());
            // Incomplete cleanup and allocation evidence always prevent certification.
            System.exit(1);
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("ownership IR analysis failed: " + e.getMessage());
            System.exit(1);
        }
    }

    public static List<OwnershipAnalysis.Block> read(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !lines.get(0).equals("rjc-stage1-ir\t1"))
            throw new IllegalArgumentException("invalid Stage 1 IR header");
        var operations = new ArrayList<OwnershipAnalysis.Op>();
        operations.add(new OwnershipAnalysis.UnknownEffect("Stage 1 generated cleanup and exceptional edges are not yet lowered", 0));
        boolean exited = false;
        for (int index = 1; index < lines.size(); index++) {
            String[] fields = lines.get(index).split("\t", -1);
            if (fields.length < 2 || exited) throw new IllegalArgumentException("invalid IR record at line " + (index + 1));
            int line;
            try { line = Integer.parseInt(fields[1]); }
            catch (NumberFormatException e) { throw new IllegalArgumentException("invalid source line in IR record " + (index + 1), e); }
            if (line <= 0) throw new IllegalArgumentException("invalid source line in IR record " + (index + 1));
            switch (fields[0]) {
                case "own" -> {
                    requireFields(fields, 3, index);
                    operations.add(new OwnershipAnalysis.Allocation(fields[2] + "@" + line,
                            OwnershipAnalysis.AllocationKind.UNRESOLVED, "Stage 1 allocation classification is unverified", line));
                    operations.add(new OwnershipAnalysis.Own(fields[2], line));
                }
                case "transfer" -> { requireFields(fields, 4, index); operations.add(new OwnershipAnalysis.Transfer(fields[2], fields[3], line)); }
                case "transfer-into" -> { requireFields(fields, 4, index); operations.add(new OwnershipAnalysis.TransferInto(fields[2], fields[3], line)); }
                case "initialize" -> {
                    requireFields(fields, 3, index);
                    operations.add(new OwnershipAnalysis.Allocation(fields[2] + "@" + line,
                            OwnershipAnalysis.AllocationKind.UNRESOLVED, "Stage 1 allocation classification is unverified", line));
                    operations.add(new OwnershipAnalysis.Initialize(fields[2], line));
                }
                case "borrow", "reborrow" -> {
                    requireFields(fields, 5, index);
                    var kind = switch (fields[4]) {
                        case "readonly" -> OwnershipAnalysis.Kind.SHARED;
                        case "mutable" -> OwnershipAnalysis.Kind.EXCLUSIVE;
                        default -> throw new IllegalArgumentException("invalid borrow kind in IR record " + (index + 1));
                    };
                    operations.add(new OwnershipAnalysis.Allocation("borrow view " + fields[2] + "@" + line,
                            OwnershipAnalysis.AllocationKind.UNRESOLVED, "Stage 1 borrow wrapper allocation is unverified", line));
                    if (fields[0].equals("reborrow"))
                        operations.add(new OwnershipAnalysis.Reborrow(fields[2], fields[3], kind, line));
                    else operations.add(new OwnershipAnalysis.Borrow(fields[2], fields[3], kind, line));
                }
                case "read", "write", "release" -> {
                    requireFields(fields, 3, index);
                    var kind = switch (fields[0]) {
                        case "read" -> OwnershipAnalysis.AccessKind.READ;
                        case "write" -> OwnershipAnalysis.AccessKind.WRITE;
                        default -> OwnershipAnalysis.AccessKind.RELEASE;
                    };
                    operations.add(new OwnershipAnalysis.Access(fields[2], kind, line));
                }
                case "loan-read", "loan-write" -> {
                    requireFields(fields, 3, index);
                    operations.add(new OwnershipAnalysis.LoanAccess(fields[2], fields[0].equals("loan-read")
                            ? OwnershipAnalysis.LoanAccessKind.READ : OwnershipAnalysis.LoanAccessKind.WRITE, line));
                }
                case "end", "end-inferred" -> {
                    requireFields(fields, 3, index);
                    operations.add(new OwnershipAnalysis.End(fields[2], line, fields[0].equals("end-inferred")
                            ? OwnershipAnalysis.EndOrigin.INFERRED : OwnershipAnalysis.EndOrigin.EXPLICIT));
                }
                case "exit" -> { requireFields(fields, 2, index); operations.add(new OwnershipAnalysis.Exit(line)); exited = true; }
                default -> throw new IllegalArgumentException("unknown Stage 1 IR operation at line " + (index + 1));
            }
        }
        if (!exited) throw new IllegalArgumentException("Stage 1 IR has no exit");
        return List.of(new OwnershipAnalysis.Block(operations, List.of()));
    }

    private static void requireFields(String[] fields, int count, int index) {
        if (fields.length != count) throw new IllegalArgumentException("invalid IR record at line " + (index + 1));
    }
}
