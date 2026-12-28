package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeParameterTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import javax.lang.model.element.Modifier;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;

/**
 * Records, interfaces, enums and static classes written inside a class of native code, each given a file of its own, as the rest of
 * the compiler has them. {@code record Step} in World becomes the class {@code World$Step}, which is the name javac gives its class
 * file: it meets no other class of the program. It runs before {@link JavaForms} and only reads the syntax; javac checks the result.
 *
 * <p>Lines of the outer class stay where they are, and {@link JavaForms.Result#original} names the place of every other line.
 * Java code finds the type inside its class as before: ordinary sources of the same build get the new name too, and
 * {@link #nest} gives the finished class files the entries that javac writes for a nested type.
 */
final class NestedTypes {
    private NestedTypes() {}

    /** A first look without a parser. */
    private static final Pattern FORM = Pattern.compile("\\{[^\"]*\\b(record|interface|enum|class)\\s+\\w+", Pattern.DOTALL);

    private record Edit(int start, int end, String text) {}
    private record Source(String text, List<String> places) {}

    static JavaForms.Result of(Path source, List<Path> helpers, List<Path> additional, Path output) throws IOException {
        var unchanged = new JavaForms.Result(source, helpers, additional, Map.of());
        var all = new ArrayList<>(List.of(source));
        all.addAll(helpers);
        boolean may = false;
        for (Path path : all) {
            if (!Files.isRegularFile(path)) return unchanged;
            may |= FORM.matcher(Files.readString(path)).find();
        }
        if (!may) return unchanged;
        var sources = new LinkedHashMap<String, Source>();
        var original = new HashMap<String, Path>();
        for (Path path : all) {
            String text = Files.readString(path), place = path.toAbsolutePath().normalize().toString();
            var places = new ArrayList<String>();
            for (int line = 1; line <= text.lines().count() + 1; line++) places.add(place + ":" + line);
            String key = original.containsKey(path.getFileName().toString()) ? path.toString() : path.getFileName().toString();
            sources.put(key, new Source(text, places));
            original.put(key, path);
        }
        // Ordinary Java of the same build: nothing is taken out of it, but it may name what is.
        var ordinary = new java.util.LinkedHashMap<String, Path>();
        for (Path path : additional) {
            if (!path.toString().endsWith(".java") || !Files.isRegularFile(path)) continue;
            String key = "ordinary/" + ordinary.size(), text = Files.readString(path), place = path.toAbsolutePath().normalize().toString();
            sources.put(key, new Source(text, java.util.stream.IntStream.rangeClosed(1, (int) text.lines().count() + 1).mapToObj(line -> place + ":" + line).toList()));
            ordinary.put(key, path);
        }
        // Each round takes one level out: a type within a nested type is in its file then.
        boolean found = false;
        for (boolean more = true; more; found |= more) {
            var round = new Round(sources);
            more = round.lift();
        }
        if (!found) return unchanged;
        Path made = Files.createTempDirectory(Files.createDirectories(output.toAbsolutePath()), "nested-");
        var lines = new HashMap<String, List<String>>();
        var paths = new ArrayList<Path>();
        int folder = 0;
        var others = new ArrayList<>(additional);
        for (var entry : sources.entrySet()) {
            Path given = ordinary.get(entry.getKey());
            if (given != null) {
                if (Files.readString(given).equals(entry.getValue().text())) continue;
                Path file = Files.writeString(Files.createDirectories(made.resolve(String.valueOf(folder++))).resolve(given.getFileName()), entry.getValue().text());
                lines.put(file.toAbsolutePath().normalize().toString(), entry.getValue().places());
                others.set(others.indexOf(given), file);
                continue;
            }
            Path before = original.get(entry.getKey());
            if (before != null && Files.readString(before).equals(entry.getValue().text())) {
                paths.add(before);
                continue;
            }
            // Files of two packages may have one name, and the policy of a package is a file beside them.
            Path own = Files.createDirectories(made.resolve(String.valueOf(folder++)));
            Path policy = before == null ? null : before.toAbsolutePath().resolveSibling("package-info.java");
            if (policy != null && Files.isRegularFile(policy)) Files.copy(policy, own.resolve("package-info.java"));
            Path file = Files.writeString(own.resolve(Path.of(entry.getKey()).getFileName().toString()), entry.getValue().text());
            lines.put(file.toAbsolutePath().normalize().toString(), entry.getValue().places());
            paths.add(file);
        }
        return new JavaForms.Result(paths.getFirst(), paths.subList(1, paths.size()), others, lines);
    }

    /** The internal names of the classes that {@link #of} took out of their class. */
    static List<String> names(JavaForms.Result nested) throws IOException {
        var names = new ArrayList<String>();
        for (String file : nested.lines().keySet()) {
            String name = Path.of(file).getFileName().toString();
            if (!name.contains("$")) continue;
            var declared = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;").matcher(Files.readString(Path.of(file)));
            names.add((declared.find() ? declared.group(1).replace('.', '/') + "/" : "") + name.substring(0, name.length() - ".java".length()));
        }
        return names;
    }

    /** Writes into the class files what javac writes for a type inside a class (JVMS 4.7.6), so that Java code and reflection find it there. */
    static void nest(List<String> names, Path classes) throws IOException {
        var parts = new LinkedHashMap<String, java.util.TreeSet<String>>();
        for (String name : names) {
            if (!Files.isRegularFile(classes.resolve(name + ".class"))) continue;
            // A type within a nested type: its class file names each of the types around it.
            for (String inner = name; names.contains(inner); inner = inner.substring(0, inner.lastIndexOf('$'))) {
                parts.computeIfAbsent(name, key -> new java.util.TreeSet<>()).add(inner);
                parts.computeIfAbsent(inner.substring(0, inner.lastIndexOf('$')), key -> new java.util.TreeSet<>()).add(inner);
            }
        }
        var access = new HashMap<String, Integer>();
        for (String name : names) {
            Path file = classes.resolve(name + ".class");
            if (Files.isRegularFile(file)) access.put(name, new org.objectweb.asm.ClassReader(Files.readAllBytes(file)).getAccess());
        }
        for (var entry : parts.entrySet()) {
            Path file = classes.resolve(entry.getKey() + ".class");
            if (!Files.isRegularFile(file)) continue;
            var node = new org.objectweb.asm.tree.ClassNode();
            new org.objectweb.asm.ClassReader(Files.readAllBytes(file)).accept(node, 0);
            for (String inner : entry.getValue()) {
                int last = inner.lastIndexOf('$');
                node.innerClasses.add(new org.objectweb.asm.tree.InnerClassNode(inner, inner.substring(0, last), inner.substring(last + 1),
                        access.get(inner) & ~org.objectweb.asm.Opcodes.ACC_SUPER | org.objectweb.asm.Opcodes.ACC_STATIC));
            }
            var writer = new org.objectweb.asm.ClassWriter(0);
            node.accept(writer);
            Files.write(file, writer.toByteArray());
        }
    }

    private static final class Round {
        private final Map<String, Source> sources;
        private final List<CompilationUnitTree> units = new ArrayList<>();
        private final List<String> keys;
        private SourcePositions positions;

        Round(Map<String, Source> sources) throws IOException {
            this.sources = sources;
            this.keys = List.copyOf(sources.keySet());
            var compiler = ToolProvider.getSystemJavaCompiler();
            if (compiler == null) throw new IllegalStateException("a JDK is required");
            var diagnostics = new DiagnosticCollector<JavaFileObject>();
            var given = keys.stream().map(key -> (JavaFileObject) new javax.tools.SimpleJavaFileObject(java.net.URI.create("mem:///" + keys.indexOf(key) + ".java"), JavaFileObject.Kind.SOURCE) {
                @Override public CharSequence getCharContent(boolean ignored) { return sources.get(key).text(); }
            }).toList();
            try (var files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
                var task = (JavacTask) compiler.getTask(null, files, diagnostics, List.of("--release", "22", "-proc:none"), null, given);
                task.parse().forEach(units::add);
                positions = Trees.instance(task).getSourcePositions();
            }
            // A file that does not parse is reported by the pass that attributes it, with the user's own text.
            if (diagnostics.getDiagnostics().stream().anyMatch(problem -> problem.getKind() == javax.tools.Diagnostic.Kind.ERROR)) units.clear();
        }

        private static boolean lifted(Tree member) {
            return member instanceof ClassTree type && (Set.of(Tree.Kind.RECORD, Tree.Kind.INTERFACE, Tree.Kind.ENUM).contains(type.getKind())
                    || type.getKind() == Tree.Kind.CLASS && type.getModifiers().getFlags().contains(Modifier.STATIC));
        }

        /** The type that an import names, as Outer$Nested; null for every other import. */
        private static String imported(com.sun.source.tree.ImportTree tree, Map<String, Map<String, String>> nested) {
            if (tree.isStatic() || !(tree.getQualifiedIdentifier() instanceof MemberSelectTree type)) return null;
            String outer = type.getExpression() instanceof MemberSelectTree whole ? whole.getIdentifier().toString() : type.getExpression().toString();
            return nested.getOrDefault(outer, Map.of()).get(type.getIdentifier().toString());
        }

        boolean lift() {
            // Outer class -> its nested types by the name they have in the source.
            var nested = new HashMap<String, Map<String, String>>();
            for (var unit : units) {
                if (unit.getTypeDecls().size() != 1 || !(unit.getTypeDecls().getFirst() instanceof ClassTree outer)) continue;
                for (var member : outer.getMembers()) {
                    if (!lifted(member) || keys.get(units.indexOf(unit)).startsWith("ordinary/")) continue;
                    var type = (ClassTree) member;
                    nested.computeIfAbsent(outer.getSimpleName().toString(), name -> new LinkedHashMap<>())
                            .put(type.getSimpleName().toString(), outer.getSimpleName() + "$" + type.getSimpleName());
                }
            }
            if (nested.isEmpty()) return false;
            var made = new LinkedHashMap<String, Source>();
            for (int index = 0; index < units.size(); index++) {
                var unit = units.get(index);
                var source = sources.get(keys.get(index));
                var outer = unit.getTypeDecls().size() == 1 && unit.getTypeDecls().getFirst() instanceof ClassTree type ? type : null;
                var own = new HashMap<>(outer == null ? Map.<String, String>of() : nested.getOrDefault(outer.getSimpleName().toString(), Map.of()));
                for (var one : unit.getImports()) {
                    String type = imported(one, nested);
                    if (type != null) own.putIfAbsent(((MemberSelectTree) one.getQualifiedIdentifier()).getIdentifier().toString(), type);
                }
                var edits = names(unit, own, nested);
                if (outer != null) {
                    String head = head(unit, source.text(), edits);
                    for (var member : outer.getMembers()) {
                        if (!lifted(member) || keys.get(index).startsWith("ordinary/")) continue;
                        int start = (int) positions.getStartPosition(unit, member), end = (int) positions.getEndPosition(unit, member);
                        String name = outer.getSimpleName() + "$" + ((ClassTree) member).getSimpleName();
                        String text = head + apply(source.text(), start, end, edits.stream().filter(edit -> edit.start >= start && edit.end <= end).toList());
                        int first = (int) unit.getLineMap().getLineNumber(start);
                        var places = new ArrayList<String>();
                        for (long line = 0; line <= text.lines().count(); line++) places.add(source.places().get((int) Math.min(first - 1 + line, source.places().size() - 1)));
                        made.put(name + ".java", new Source(text + "\n", places));
                        edits.removeIf(edit -> edit.start >= start && edit.end <= end);
                        edits.add(new Edit(start, end, source.text().substring(start, end).replaceAll("[^\\n]", "")));
                    }
                }
                sources.put(keys.get(index), new Source(apply(source.text(), 0, source.text().length(), edits), source.places()));
            }
            sources.putAll(made);
            return true;
        }

        private String place(CompilationUnitTree unit, Tree tree) {
            var places = sources.get(keys.get(units.indexOf(unit))).places();
            return places.get((int) unit.getLineMap().getLineNumber(positions.getStartPosition(unit, tree)) - 1);
        }

        /** The package and the imports, on one line, so that the lines of the type count from the first. */
        private String head(CompilationUnitTree unit, String text, List<Edit> edits) {
            var head = new StringBuilder();
            if (unit.getPackageName() != null) head.append("package ").append(unit.getPackageName()).append("; ");
            for (var imported : unit.getImports()) {
                int start = (int) positions.getStartPosition(unit, imported), end = (int) positions.getEndPosition(unit, imported);
                head.append(apply(text, start, end, edits.stream().filter(edit -> edit.start >= start && edit.end <= end).toList())).append(' ');
            }
            return head.toString().replace('\n', ' ').replace('\r', ' ');
        }

        /** The names of nested types: own, inside their class, and Outer.Nested anywhere. */
        private List<Edit> names(CompilationUnitTree unit, Map<String, String> own, Map<String, Map<String, String>> nested) {
            var edits = new ArrayList<Edit>();
            new TreeScanner<Void, Void>() {
                @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                    String wanted = own.get(name.getName().toString());
                    if (wanted != null) edits.add(new Edit(start(name), end(name), wanted));
                    return null;
                }

                @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
                    var outer = select.getExpression();
                    String name = outer instanceof IdentifierTree simple ? simple.getName().toString() : outer instanceof MemberSelectTree whole ? whole.getIdentifier().toString() : "";
                    String wanted = nested.getOrDefault(name, Map.of()).get(select.getIdentifier().toString());
                    if (wanted == null) return super.visitMemberSelect(select, ignored);
                    edits.add(new Edit(end(outer) - name.length(), end(select), wanted));
                    return null;
                }

                @Override public Void visitVariable(VariableTree variable, Void ignored) {
                    refuse(variable, variable.getName().toString());
                    return super.visitVariable(variable, ignored);
                }

                @Override public Void visitTypeParameter(TypeParameterTree parameter, Void ignored) {
                    refuse(parameter, parameter.getName().toString());
                    return super.visitTypeParameter(parameter, ignored);
                }

                private void refuse(Tree tree, String name) {
                    if (own.containsKey(name)) throw new UnsupportedJava(place(unit, tree) + ": " + name + " is also the name of a type inside this class: give one of them another name");
                }

                @Override public Void visitClass(ClassTree type, Void ignored) {
                    if (own.containsKey(type.getSimpleName().toString()) && lifted(type)) {
                        // The words before the name that a class in a file of its own does not have, and the name.
                        int from = start(type);
                        String text = sources.get(keys.get(units.indexOf(unit))).text();
                        String modifiers = "";
                        for (var modifier : type.getModifiers().getFlags()) {
                            var word = Pattern.compile("\\b" + modifier + "\\b").matcher(text);
                            if (Set.of(Modifier.PRIVATE, Modifier.PROTECTED, Modifier.STATIC).contains(modifier) && word.find(from) && word.end() <= end(type.getModifiers())) {
                                edits.add(new Edit(word.start(), word.end(), modifiers));
                            }
                        }
                        // The members of an interface are public without the word.
                        if (unit.getTypeDecls().getFirst().getKind() == Tree.Kind.INTERFACE && !type.getModifiers().getFlags().contains(Modifier.PUBLIC)) edits.add(new Edit(from, from, "public "));
                        int after = Math.max(from, end(type.getModifiers()));
                        var name = Pattern.compile("\\b(?:record|interface|enum|class)\\s+(" + Pattern.quote(type.getSimpleName().toString()) + ")\\b").matcher(text);
                        if (name.find(after)) edits.add(new Edit(name.start(1), name.end(1), own.get(type.getSimpleName().toString())));
                    }
                    return super.visitClass(type, ignored);
                }

                @Override public Void visitMethod(com.sun.source.tree.MethodTree method, Void ignored) {
                    // A constructor of a nested type has the type's name; the canonical one of a record may be compact.
                    if (method.getReturnType() == null && method.getName().contentEquals("<init>") && positions.getEndPosition(unit, method) >= 0) {
                        String text = sources.get(keys.get(units.indexOf(unit))).text();
                        var name = Pattern.compile("\\b(\\w+)\\s*[({]").matcher(text);
                        int from = Math.max(start(method), end(method.getModifiers()));
                        if (name.find(from) && name.start() < end(method) && own.containsKey(name.group(1))) edits.add(new Edit(name.start(1), name.end(1), own.get(name.group(1))));
                    }
                    return super.visitMethod(method, ignored);
                }

                private int start(Tree tree) { return (int) positions.getStartPosition(unit, tree); }
                private int end(Tree tree) { return (int) positions.getEndPosition(unit, tree); }
            }.scan(unit, null);
            return edits;
        }

        private static String apply(String text, int from, int to, List<Edit> edits) {
            var made = new StringBuilder();
            int at = from;
            for (var edit : edits.stream().distinct().sorted(Comparator.comparingInt(Edit::start)).toList()) {
                // The names in an enum constant have no place: javac wrote them.
                if (edit.start < at || edit.end < edit.start) continue;
                made.append(text, at, edit.start).append(edit.text);
                at = edit.end;
            }
            return made.append(text, at, to).toString();
        }
    }
}
