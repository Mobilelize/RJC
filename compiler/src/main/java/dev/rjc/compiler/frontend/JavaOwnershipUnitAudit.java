package dev.rjc.compiler.frontend;

import dev.rjc.compiler.ir.OwnershipAnalysis;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/** Reports ownership findings in explicit source methods without certifying a class. */
public final class JavaOwnershipUnitAudit {
    private JavaOwnershipUnitAudit() {}

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, java.io.PrintStream out, java.io.PrintStream err) {
        if (args.length < 1 || args.length > 2) {
            err.println("Usage: JavaOwnershipUnitAudit <source.java> [classpath]");
            return 2;
        }
        try {
            List<Path> classpath = null;
            if (args.length == 2) {
                String[] paths = args[1].split(java.util.regex.Pattern.quote(java.io.File.pathSeparator), -1);
                if (Arrays.stream(paths).anyMatch(String::isEmpty)) throw new IllegalArgumentException("classpath entries must not be empty");
                classpath = Arrays.stream(paths).map(Path::of).toList();
            }
            var result = JavaOwnershipControlFlow.lowerAll(Path.of(args[0]), classpath);
            for (String error : result.errors()) err.println(error);
            if (!result.errors().isEmpty()) return 1;
            for (var method : result.methods()) {
                out.printf("%s:%d: %s%n", args[0], method.line(), method.name());
                for (var finding : OwnershipAnalysis.analyzeComplete(method.blocks()))
                    out.printf("%s:%d: %s%n", args[0], finding.line(), finding.message());
            }
            for (var issue : result.issues()) out.printf("%s:%d: unresolved: %s%n", args[0], issue.line(), issue.message());
            for (String limitation : result.limitations()) out.println(limitation);
            return 1; // Whole-unit safety and loaded bytecode remain unverified.
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            err.println("ownership unit audit failed: " + e.getMessage());
            return 1;
        }
    }
}
