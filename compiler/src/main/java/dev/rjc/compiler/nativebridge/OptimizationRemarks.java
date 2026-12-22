package dev.rjc.compiler.nativebridge;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The optimization report: what LLVM's loop vectorizer did with each loop of the generated Rust, mapped to the Java method
 * and loop it came from. rustc on stable passes LLVM's remark options through {@code -C llvm-args} and prints the remarks
 * as text; the YAML output of LLVM ({@code -pass-remarks-output}) and rustc's {@code -Z remark-dir} are not available there.
 * A remark names the line of the instruction, which can be inside Rust library code that was inlined; such a remark is
 * reported as from the library. A remark says what one pass did; it proves nothing about the final machine code.
 */
final class OptimizationRemarks {
    private OptimizationRemarks() {}

    /** The passes reported. The loop vectorizer first; others can be added here. */
    static final List<String> PASSES = List.of("loop-vectorize");

    /** The arguments for one more rustc run that prints the remarks: line tables, and each pass's remarks of all three kinds. */
    static List<String> arguments() {
        var arguments = new ArrayList<>(List.of("-C", "debuginfo=line-tables-only", "--cap-lints", "allow"));
        String passes = String.join("|", PASSES);
        for (String kind : List.of("pass-remarks", "pass-remarks-missed", "pass-remarks-analysis")) {
            arguments.addAll(List.of("-C", "llvm-args=-" + kind + "=" + passes));
        }
        return arguments;
    }

    enum Kind { DONE, MISSED, NOTE }

    /**
     * One remark. javaFile and method are those of the generated function (its {@code rjc-origin}), loop the Java line of the
     * innermost loop around the remark's line (0 when none is known); library is the Rust library file:line when the remark
     * is in library code, else null.
     */
    record Remark(Kind kind, String message, String javaFile, int method, int loop, int rustLine, String library) {
        String where() {
            if (library != null) return "Rust library " + library;
            if (javaFile == null) return "generated line " + rustLine;
            return Path.of(javaFile).getFileName() + ":" + (loop > 0 ? loop + " (loop)" : method + " (method)");
        }
    }

    private static final Pattern REMARK = Pattern.compile("^remark: (.*):(\\d+):\\d+: (.*)$");
    private static final Pattern ORIGIN = Pattern.compile("^// rjc-origin (.*):(\\d+)$");
    private static final Pattern LOOP = Pattern.compile("^(\\s*)// rjc-loop (\\d+)$");

    /** The remarks rustc printed for this generated source (written at rustFile), mapped to Java. */
    static List<Remark> read(String rust, Path rustFile, String printed) {
        String[] lines = rust.split("\n", -1);
        // For each line of the generated source: its function's origin and its innermost loop.
        var origins = new String[lines.length + 2];
        var methods = new int[lines.length + 2];
        var loops = new int[lines.length + 2];
        String origin = null;
        int method = 0;
        var open = new ArrayList<int[]>();      // {indent, java line} of the loops around the line
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index];
            Matcher found = ORIGIN.matcher(line);
            if (found.matches()) {
                origin = found.group(1);
                method = Integer.parseInt(found.group(2));
                open.clear();
            }
            if (!open.isEmpty() && line.equals(" ".repeat(open.getLast()[0]) + "}")) open.removeLast();
            Matcher loop = LOOP.matcher(line);
            if (loop.matches()) open.add(new int[] {loop.group(1).length(), Integer.parseInt(loop.group(2))});
            origins[index + 1] = origin;
            methods[index + 1] = method;
            loops[index + 1] = open.isEmpty() ? 0 : open.getLast()[1];
        }
        String file = rustFile.getFileName().toString();
        var remarks = new ArrayList<Remark>();
        for (String line : printed.split("\\R")) {
            Matcher found = REMARK.matcher(line.strip());
            if (!found.matches()) continue;
            String path = found.group(1), message = found.group(3);
            int at = Integer.parseInt(found.group(2));
            Kind kind = message.startsWith("vectorized loop") ? Kind.DONE : message.startsWith("loop not vectorized") ? Kind.MISSED : Kind.NOTE;
            Remark remark;
            if (Path.of(path).getFileName().toString().equals(file) && at < origins.length) {
                remark = new Remark(kind, message, origins[at], methods[at], loops[at], at, null);
            } else {
                String library = path.replace('\\', '/');
                int src = library.lastIndexOf("/library/");
                remark = new Remark(kind, message, null, 0, 0, 0, (src >= 0 ? library.substring(src + "/library/".length()) : library) + ":" + at);
            }
            if (!remarks.contains(remark)) remarks.add(remark);
        }
        // "loop not vectorized" alone is left out where the same place has the reason too.
        remarks.removeIf(remark -> remark.message().equals("loop not vectorized") && remarks.stream().anyMatch(other -> other != remark
                && other.kind() == Kind.MISSED && other.where().equals(remark.where()) && other.rustLine() == remark.rustLine()));
        return List.copyOf(remarks);
    }

    /** The report as text: the remarks in Java code by file and line first, then those in Rust library code. */
    static String render(List<Remark> remarks) {
        var text = new StringBuilder("RJC optimization report (LLVM " + String.join(", ", PASSES)
                + "; what one pass did, not proof of the final code)\n");
        Map<Boolean, List<Remark>> parts = new LinkedHashMap<>();
        parts.put(false, new ArrayList<>());
        parts.put(true, new ArrayList<>());
        remarks.forEach(remark -> parts.get(remark.library() != null).add(remark));
        parts.get(false).sort(java.util.Comparator.comparing((Remark remark) -> String.valueOf(remark.javaFile()))
                .thenComparingInt(remark -> remark.loop() > 0 ? remark.loop() : remark.method()));
        for (var remark : parts.get(false)) {
            text.append(String.format("%-7s %s: %s (Rust line %d)%n", remark.kind().name().toLowerCase(java.util.Locale.ROOT),
                    remark.where(), remark.message(), remark.rustLine()));
        }
        if (!parts.get(true).isEmpty()) {
            text.append("In Rust library code that was inlined (the Java place is not known):\n");
            for (var remark : parts.get(true)) {
                text.append(String.format("%-7s %s: %s%n", remark.kind().name().toLowerCase(java.util.Locale.ROOT), remark.where(), remark.message()));
            }
        }
        return text.toString();
    }
}
