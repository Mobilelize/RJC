package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.DeconstructionPatternTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeParameterTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.type.WildcardType;
import javax.lang.model.util.Types;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

/**
 * Types that are open in the source, written as closed ones in files of their own. It runs after {@link NestedTypes} and before
 * {@link JavaIdioms}, and works on Java text that javac has checked; javac checks each result again.
 *
 * <ul>
 * <li>A class inside a method, a class without a name and an inner class become a class that gets what they read around them:
 * their variables as fields of the same name, the object around them as {@code rjcOuter}.
 * <li>A function that is kept (in a list, in a field, as a result) becomes an object of a class with that one method. The interface
 * of Java's library that it has gets a twin in the program. Functions that are only handed on stay as they are, which is faster.
 * <li>A generic class or record becomes one class for each list of type arguments that the program uses, as rustc makes them.
 * </ul>
 */
final class OpenTypes {
    /** A first look without a parser. */
    private static final Pattern FORM = Pattern.compile("->|::|\\bnew\\s+Thread\\b|\\btry\\s*\\(|\\bLinkedList\\b|\\.\\s*(?:listI|i)terator\\s*\\(|\\[\\s*\\]|StringBuilder|\\bnew\\s+[\\w.$<>,?\\s]+\\([^;]*?\\)\\s*\\{|\\b(?:class|record|interface)\\s+[\\w$]+\\s*<|[{};]\\s*(?:final\\s+|static\\s+|private\\s+|protected\\s+|public\\s+|abstract\\s+)*(?:class|record|interface|enum)\\s+[\\w$]+");
    private static final String JVM = "dev.rjc.runtime.Jvm", OBJECT = "dev.rjc.runtime.NativeObject", TWIN = "RjcOf_", OUTER = "rjcOuter";
    private static final int MOST = 500;
    /** Ends the name of a class that stands for a generic one with type arguments. */
    private static final Pattern MADE = Pattern.compile("_rjc(?:\\d+|S)$");

    /** The other methods of Java's functional interfaces that a twin has. */
    private static final Map<String, String> MORE = Map.ofEntries(
            Map.entry("java.util.function.Function", "default <V> RjcOf_Function<T, V> andThen(RjcOf_Function<R, V> after) { return (T one) -> after.apply(apply(one)); } default <V> RjcOf_Function<V, R> compose(RjcOf_Function<V, T> before) { return (V one) -> apply(before.apply(one)); }"),
            Map.entry("java.util.function.Consumer", "default RjcOf_Consumer<T> andThen(RjcOf_Consumer<T> after) { return (T one) -> { accept(one); after.accept(one); }; }"),
            Map.entry("java.util.function.Predicate", "default RjcOf_Predicate<T> negate() { return (T one) -> !test(one); } default RjcOf_Predicate<T> and(RjcOf_Predicate<T> other) { return (T one) -> test(one) && other.test(one); } default RjcOf_Predicate<T> or(RjcOf_Predicate<T> other) { return (T one) -> test(one) || other.test(one); }"),
            Map.entry("java.util.function.IntPredicate", "default RjcOf_IntPredicate negate() { return (int one) -> !test(one); } default RjcOf_IntPredicate and(RjcOf_IntPredicate other) { return (int one) -> test(one) && other.test(one); } default RjcOf_IntPredicate or(RjcOf_IntPredicate other) { return (int one) -> test(one) || other.test(one); }"),
            Map.entry("java.util.function.IntUnaryOperator", "default RjcOf_IntUnaryOperator andThen(RjcOf_IntUnaryOperator after) { return (int one) -> after.applyAsInt(applyAsInt(one)); } default RjcOf_IntUnaryOperator compose(RjcOf_IntUnaryOperator before) { return (int one) -> applyAsInt(before.applyAsInt(one)); }"),
            Map.entry("java.util.function.DoubleUnaryOperator", "default RjcOf_DoubleUnaryOperator andThen(RjcOf_DoubleUnaryOperator after) { return (double one) -> after.applyAsDouble(applyAsDouble(one)); } default RjcOf_DoubleUnaryOperator compose(RjcOf_DoubleUnaryOperator before) { return (double one) -> applyAsDouble(before.applyAsDouble(one)); }"),
            Map.entry("java.util.Comparator", "default RjcOf_Comparator<T> reversed() { return (T one, T other) -> compare(other, one); } default RjcOf_Comparator<T> thenComparing(RjcOf_Comparator<T> next) { return (T one, T other) -> { int first = compare(one, other); return first != 0 ? first : next.compare(one, other); }; }"
                    + " static <T, U extends Comparable<U>> RjcOf_Comparator<T> comparing(RjcOf_Key<T, U> key) { return (T one, T other) -> key.apply(one).compareTo(key.apply(other)); }"
                    + " static <T, U> RjcOf_Comparator<T> comparing(RjcOf_Key<T, U> key, RjcOf_Comparator<U> order) { return (T one, T other) -> order.compare(key.apply(one), key.apply(other)); }"
                    + " static <T> RjcOf_Comparator<T> comparingInt(RjcOf_KeyInt<T> key) { return (T one, T other) -> Integer.compare(key.applyAsInt(one), key.applyAsInt(other)); }"
                    + " static <T> RjcOf_Comparator<T> comparingLong(RjcOf_KeyLong<T> key) { return (T one, T other) -> Long.compare(key.applyAsLong(one), key.applyAsLong(other)); }"
                    + " static <T> RjcOf_Comparator<T> comparingDouble(RjcOf_KeyDouble<T> key) { return (T one, T other) -> Double.compare(key.applyAsDouble(one), key.applyAsDouble(other)); }"
                    + " static <T extends Comparable<T>> RjcOf_Comparator<T> naturalOrder() { return (T one, T other) -> one.compareTo(other); }"
                    + " static <T extends Comparable<T>> RjcOf_Comparator<T> reverseOrder() { return (T one, T other) -> other.compareTo(one); }"
                    + " default <U extends Comparable<U>> RjcOf_Comparator<T> thenComparing(RjcOf_Key<T, U> key) { return (T one, T other) -> { int first = compare(one, other); return first != 0 ? first : key.apply(one).compareTo(key.apply(other)); }; }"
                    + " default RjcOf_Comparator<T> thenComparingInt(RjcOf_KeyInt<T> key) { return (T one, T other) -> { int first = compare(one, other); return first != 0 ? first : Integer.compare(key.applyAsInt(one), key.applyAsInt(other)); }; }"
                    + " default RjcOf_Comparator<T> thenComparingLong(RjcOf_KeyLong<T> key) { return (T one, T other) -> { int first = compare(one, other); return first != 0 ? first : Long.compare(key.applyAsLong(one), key.applyAsLong(other)); }; }"
                    + " default RjcOf_Comparator<T> thenComparingDouble(RjcOf_KeyDouble<T> key) { return (T one, T other) -> { int first = compare(one, other); return first != 0 ? first : Double.compare(key.applyAsDouble(one), key.applyAsDouble(other)); }; }"));

    /** What the twins need beside them. */
    private static final Map<String, Map<String, String>> BESIDE = Map.of(
            "java.util.Comparator", Map.of("Key", "public interface RjcOf_Key<T, U> { U apply(T one); }", "KeyInt", "public interface RjcOf_KeyInt<T> { int applyAsInt(T one); }",
                    "KeyLong", "public interface RjcOf_KeyLong<T> { long applyAsLong(T one); }", "KeyDouble", "public interface RjcOf_KeyDouble<T> { double applyAsDouble(T one); }"),
            "java.util.Iterator", Map.of(
                    // The iterator of a collection that a method gives. Java counts the changes; this sees one by the number of elements.
                    "ListIterator", "public final class RjcOf_ListIterator<E> implements RjcOf_Iterator<E> { private final java.util.List<E> on; private int next; private int size; private int last = -1; public RjcOf_ListIterator(java.util.List<E> on) { this.on = on; this.size = on.size(); }"
                            + " public boolean hasNext() { return next != on.size(); } public E next() { if (on.size() != size) throw new java.util.ConcurrentModificationException(); if (next >= size) throw new java.util.NoSuchElementException(); last = next; next++; return on.get(last); }"
                            + " public void remove() { if (last < 0) throw new IllegalStateException(); if (on.size() != size) throw new java.util.ConcurrentModificationException(); on.remove(last); next = last; last = -1; size--; } }",
                    "SetIterator", "public final class RjcOf_SetIterator<E> implements RjcOf_Iterator<E> { private final java.util.Set<E> on; private final java.util.List<E> all; private int next; private int size; private boolean given; public RjcOf_SetIterator(java.util.Set<E> on) { this.on = on; this.all = new java.util.ArrayList<>(on); this.size = on.size(); }"
                            + " public boolean hasNext() { return next < all.size(); } public E next() { if (on.size() != size) throw new java.util.ConcurrentModificationException(); if (next >= all.size()) throw new java.util.NoSuchElementException(); given = true; next++; return all.get(next - 1); }"
                            + " public void remove() { if (!given) throw new IllegalStateException(); if (on.size() != size) throw new java.util.ConcurrentModificationException(); on.remove(all.get(next - 1)); given = false; size--; } }"));

    private record Source(String text, List<String> places) {}

    /** A replacement; from: the place in the source that the text comes from, for the numbers of its lines. */
    private record Edit(int start, int end, String text) {}

    private OpenTypes() {}

    /** The name that a class has for the program: without what this pass put at its end. */
    static String said(String name) { return MADE.matcher(name).replaceFirst(""); }

    static JavaForms.Result of(Path source, List<Path> helpers, List<Path> additional, List<Path> jars, Path output) throws IOException {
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
        var original = new LinkedHashMap<String, Path>();
        for (Path path : all) {
            String text = Files.readString(path), place = path.toAbsolutePath().normalize().toString(), key = original.size() + "/" + path.getFileName();
            var places = new ArrayList<String>();
            for (int line = 1; line <= text.lines().count() + 1; line++) places.add(place + ":" + line);
            sources.put(key, new Source(text, places));
            original.put(key, path);
        }
        var ordinary = additional.stream().filter(path -> path.toString().endsWith(".java") && Files.isRegularFile(path)).toList();
        boolean found = false;
        for (int round = 0; ; round++) {
            var one = new Round(sources, ordinary, jars, round > 0);
            if (one.units.isEmpty()) return unchanged;
            if (round > MOST) throw new UnsupportedJava(source + ": native code makes a class of each function that is kept, and here it makes one after another");
            if (round == 0 && one.arrays(false) || one.open()) {
                found = true;
                continue;
            }
            if (one.generics()) {
                found = true;
                one = new Round(sources, ordinary, jars, true);
            }
            if (one.erased()) {
                found = true;
                one = new Round(sources, ordinary, jars, true);
            }
            found |= one.arrays(true);
            break;
        }
        if (!found) return unchanged;
        Path made = Files.createTempDirectory(Files.createDirectories(output.toAbsolutePath()), "types-");
        var lines = new HashMap<String, List<String>>();
        var paths = new ArrayList<Path>();
        int folder = 0;
        for (var entry : sources.entrySet()) {
            Path before = original.get(entry.getKey());
            if (before != null && Files.readString(before).equals(entry.getValue().text())) {
                paths.add(before);
                continue;
            }
            Path own = Files.createDirectories(made.resolve(String.valueOf(folder++)));
            Path policy = before == null ? null : before.toAbsolutePath().resolveSibling("package-info.java");
            if (policy != null && Files.isRegularFile(policy)) Files.copy(policy, own.resolve("package-info.java"));
            Path file = Files.writeString(own.resolve(Path.of(entry.getKey()).getFileName().toString()), entry.getValue().text());
            lines.put(file.toAbsolutePath().normalize().toString(), entry.getValue().places());
            paths.add(file);
        }
        return new JavaForms.Result(paths.getFirst(), paths.subList(1, paths.size()), additional, lines);
    }

    private static final class Round {
        private record Unit(String key, CompilationUnitTree tree, String text, ClassTree type, TypeElement symbol) {}

        private final Map<String, Source> sources;
        private final List<Unit> units = new ArrayList<>();
        private final Map<Element, Unit> owners = new HashMap<>();
        private Trees trees;
        private Types types;
        private javax.lang.model.util.Elements elements;
        private SourcePositions positions;

        Round(Map<String, Source> sources, List<Path> ordinary, List<Path> jars, boolean ours) throws IOException {
            this.sources = sources;
            var compiler = ToolProvider.getSystemJavaCompiler();
            if (compiler == null) throw new IllegalStateException("a JDK is required");
            var diagnostics = new DiagnosticCollector<JavaFileObject>();
            var keys = List.copyOf(sources.keySet());
            try (var files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
                var classPath = new ArrayList<>(List.of(Path.of(dev.rjc.runtime.Jvm.class.getProtectionDomain().getCodeSource().getLocation().toURI())));
                classPath.addAll(jars);
                files.setLocationFromPaths(StandardLocation.CLASS_PATH, classPath);
                files.setLocationFromPaths(StandardLocation.ANNOTATION_PROCESSOR_PATH, List.of());
                var given = new ArrayList<JavaFileObject>();
                for (String key : keys) {
                    given.add(new javax.tools.SimpleJavaFileObject(java.net.URI.create("mem:///" + key), JavaFileObject.Kind.SOURCE) {
                        @Override public CharSequence getCharContent(boolean ignored) { return sources.get(key).text(); }
                    });
                }
                files.getJavaFileObjectsFromPaths(ordinary).forEach(given::add);
                var task = (JavacTask) compiler.getTask(null, files, diagnostics, List.of("--release", "22", "-proc:none", "-sourcepath", ""), null, given);
                var parsed = new ArrayList<CompilationUnitTree>();
                task.parse().forEach(parsed::add);
                task.analyze();
                for (var problem : diagnostics.getDiagnostics()) {
                    if (problem.getKind() != javax.tools.Diagnostic.Kind.ERROR) continue;
                    // The pass after this one reports what is wrong in the program itself.
                    if (!ours) return;
                    String key = problem.getSource() == null ? "" : problem.getSource().toUri().getPath().substring(1);
                    var places = sources.containsKey(key) ? sources.get(key).places() : List.of("program");
                    throw new UnsupportedJava(places.get((int) Math.clamp(problem.getLineNumber() - 1, 0, places.size() - 1)) + ": native code has this function or generic type as a class of its own, and that class does not fit here: " + problem.getMessage(Locale.ROOT));
                }
                trees = Trees.instance(task);
                types = task.getTypes();
                elements = task.getElements();
                positions = trees.getSourcePositions();
                for (int index = 0; index < keys.size(); index++) {
                    var tree = parsed.get(index);
                    if (tree.getTypeDecls().size() != 1 || !(tree.getTypeDecls().getFirst() instanceof ClassTree type)) {
                        units.clear();
                        return;
                    }
                    var unit = new Unit(keys.get(index), tree, sources.get(keys.get(index)).text(), type, (TypeElement) trees.getElement(new TreePath(new TreePath(tree), type)));
                    units.add(unit);
                    owners.put(unit.symbol, unit);
                }
            } catch (java.net.URISyntaxException failure) {
                throw new IOException("could not locate the trusted RJC runtime", failure);
            }
        }

        // ---- What the tree says ----

        private int start(Unit unit, Tree tree) { return (int) positions.getStartPosition(unit.tree, tree); }
        private int end(Unit unit, Tree tree) { return (int) positions.getEndPosition(unit.tree, tree); }
        private String text(Unit unit, Tree tree) { return unit.text.substring(start(unit, tree), end(unit, tree)); }
        private String place(Unit unit, int at) { return sources.get(unit.key).places().get((int) unit.tree.getLineMap().getLineNumber(at) - 1); }

        private UnsupportedJava refused(Unit unit, Tree at, String why) {
            int start = start(unit, at);
            return new UnsupportedJava(place(unit, Math.max(start, 0)) + ": " + why);
        }

        private boolean jvm(ModifiersTree modifiers) { return modifiers.getAnnotations().stream().anyMatch(one -> one.getAnnotationType().toString().equals("Jvm") || one.getAnnotationType().toString().equals(JVM)); }
        private static ExpressionTree bare(ExpressionTree tree) { return tree instanceof ParenthesizedTree group ? bare(group.getExpression()) : tree; }
        private boolean nativeObject(TypeElement type) { return type.getInterfaces().stream().anyMatch(above -> above.toString().equals(OBJECT)); }
        private static boolean isStatic(Element element) { return element.getModifiers().contains(Modifier.STATIC); }

        /** The one method of an interface that a lambda implements; null for any other type. */
        private ExecutableElement single(TypeElement type) {
            if (type.getKind() != ElementKind.INTERFACE || type.getModifiers().contains(Modifier.SEALED)) return null;
            ExecutableElement found = null;
            for (var member : elements.getAllMembers(type)) {
                if (member.getKind() != ElementKind.METHOD || !member.getModifiers().contains(Modifier.ABSTRACT)) continue;
                String name = member.getSimpleName().toString();
                if (name.equals("equals") || name.equals("hashCode") || name.equals("toString")) continue;
                if (found != null) return null;
                found = (ExecutableElement) member;
            }
            return found;
        }

        private static TypeElement declared(TypeMirror type) { return type instanceof DeclaredType one && one.asElement() instanceof TypeElement element ? element : null; }

        /** A type as text that means the same in every file. */
        private String name(TypeMirror type) {
            return switch (type) {
                case ArrayType array -> name(array.getComponentType()) + "[]";
                case WildcardType wild -> name(bound(wild));
                case TypeVariable variable -> variable.asElement().getSimpleName().contentEquals("<captured wildcard>") || variable.toString().startsWith("capture") ? name(variable.getUpperBound()) : variable.asElement().getSimpleName().toString();
                case DeclaredType one -> declared(one).getQualifiedName() + (one.getTypeArguments().isEmpty() ? "" : one.getTypeArguments().stream().map(this::name).collect(Collectors.joining(", ", "<", ">")));
                default -> type.toString();
            };
        }

        private TypeMirror bound(WildcardType wild) {
            return wild.getExtendsBound() != null ? wild.getExtendsBound() : wild.getSuperBound() != null ? wild.getSuperBound() : elements.getTypeElement("java.lang.Object").asType();
        }

        /** Visits the native code of a unit: not the members that Java has. */
        private abstract class Reader extends TreePathScanner<Void, Void> {
            final Unit unit;

            Reader(Unit unit) { this.unit = unit; }

            void read() { if (!jvm(unit.type.getModifiers())) scan(new TreePath(new TreePath(unit.tree), unit.type), null); }
            void read(Tree part) { scan(TreePath.getPath(unit.tree, part), null); }

            Element element(Tree tree) { return trees.getElement(TreePath.getPath(getCurrentPath(), tree) instanceof TreePath path ? path : TreePath.getPath(unit.tree, tree)); }
            TypeMirror type(Tree tree) { return trees.getTypeMirror(TreePath.getPath(getCurrentPath(), tree) instanceof TreePath path ? path : TreePath.getPath(unit.tree, tree)); }

            @Override public Void visitMethod(MethodTree method, Void ignored) {
                // What javac wrote has no place in the source.
                return jvm(method.getModifiers()) || end(unit, method) < 0 || elements.getOrigin(element(method)) == javax.lang.model.util.Elements.Origin.MANDATED && method.getBody() == null ? null : super.visitMethod(method, ignored);
            }
        }

        // ---- Files ----

        /** Text with the places of its lines. */
        private final class Writer {
            final StringBuilder text = new StringBuilder();
            final List<String> places = new ArrayList<>();
            private String place = "";

            /** Text that was written for a place of a unit. */
            void put(String more, String at) {
                place = at;
                if (places.isEmpty()) places.add(at);
                for (int index = 0; index < more.length(); index++) {
                    text.append(more.charAt(index));
                    if (more.charAt(index) == '\n') places.add(place);
                }
            }

            /** A part of a unit with replacements. */
            void copy(Unit unit, int from, int to, List<Edit> edits) {
                int at = from;
                for (var edit : edits.stream().distinct().sorted(Comparator.comparingInt(Edit::start).thenComparing(edit -> -edit.end)).toList()) {
                    if (edit.start < at || edit.end < edit.start || edit.end > to) continue;
                    lines(unit, at, edit.start);
                    put(edit.text, Round.this.place(unit, edit.start));
                    at = edit.end;
                }
                lines(unit, at, to);
            }

            private void lines(Unit unit, int from, int to) {
                for (int at = from; at < to; ) {
                    int next = unit.text.indexOf('\n', at);
                    int stop = next < 0 || next >= to ? to : next + 1;
                    if (places.isEmpty()) places.add(Round.this.place(unit, at));
                    text.append(unit.text, at, stop);
                    if (stop == next + 1) places.add(stop < unit.text.length() ? Round.this.place(unit, stop) : Round.this.place(unit, at));
                    at = stop;
                }
            }

            Source source() {
                places.add(places.getLast());
                return new Source(text.toString(), List.copyOf(places));
            }
        }

        private String write(Unit unit, int from, int to, List<Edit> edits) {
            var writer = new Writer();
            writer.copy(unit, from, to, edits);
            return writer.text.toString();
        }

        private void change(Unit unit, List<Edit> edits) {
            var writer = new Writer();
            writer.copy(unit, 0, unit.text.length(), edits);
            sources.put(unit.key, writer.source());
        }

        /** The package and the imports of a unit on one line. */
        private String head(Unit unit) {
            var head = new StringBuilder(unit.tree.getPackageName() == null ? "" : "package " + unit.tree.getPackageName() + "; ");
            for (var one : unit.tree.getImports()) head.append(text(unit, one).replaceAll("\\s+", " ")).append(' ');
            return head.toString();
        }

        private String packaged(Unit unit, String simple) { return unit.tree.getPackageName() == null ? simple : unit.tree.getPackageName() + "." + simple; }

        /** Members that a class of its own reads have no word private. */
        private void open(Set<Element> members, Map<Unit, List<Edit>> edits) {
            for (var member : members) {
                if (!member.getModifiers().contains(Modifier.PRIVATE) || !(owners.get(member.getEnclosingElement()) instanceof Unit unit)) continue;
                var tree = trees.getTree(member);
                var modifiers = tree instanceof MethodTree method ? method.getModifiers() : tree instanceof VariableTree variable ? variable.getModifiers() : null;
                if (modifiers == null || start(unit, modifiers) < 0) continue;
                if (member.getKind() == ElementKind.FIELD && nativeObject(unit.symbol)) continue;
                var word = Pattern.compile("\\bprivate\\b").matcher(unit.text);
                if (word.find(start(unit, modifiers)) && word.end() <= end(unit, modifiers)) edits.computeIfAbsent(unit, key -> new ArrayList<>()).add(new Edit(word.start(), word.end(), ""));
            }
        }

        private String fresh(Unit unit, String simple) {
            for (int number = 1; ; number++) {
                String name = unit.symbol.getSimpleName() + "$" + number + (simple.isEmpty() ? "" : "$" + simple), file = name + ".java";
                if (sources.keySet().stream().noneMatch(key -> key.endsWith("/" + file)) && !taken.contains(name)) {
                    taken.add(name);
                    return name;
                }
            }
        }

        private final Set<String> taken = new HashSet<>();
        private int folder;

        private void put(String simple, Source source) {
            while (sources.keySet().stream().anyMatch(key -> key.startsWith("t" + folder + "/"))) folder++;
            sources.put("t" + folder + "/" + simple + ".java", source);
        }

        // ---- Arrays that are kept ----

        /** What stands for all arrays that a collection holds. */
        private static final Object KEPT = new Object();
        private static final String ARRAY = TWIN + "ArrayOf";
        private final Map<Object, Object> joined = new HashMap<>();

        private Object group(Object one) {
            Object above = joined.getOrDefault(one, one);
            return above.equals(one) ? one : group(above);
        }

        private void join(Object one, Object other) {
            one = group(one);
            other = group(other);
            if (!one.equals(other)) joined.put(one.equals(KEPT) ? other : one, one.equals(KEPT) ? one : other);
        }

        private boolean kept(Object one) { return one != null && group(one) == KEPT; }

        /** Whether this round is about arrays of objects, which a Rust variable does not hold. */
        private boolean objects;

        private static boolean builder(TypeMirror type) { return type != null && type.toString().equals("java.lang.StringBuilder"); }

        /** An array of numbers or Strings with one dimension, or a builder; in the second round an array of objects. */
        private boolean flat(TypeMirror type) {
            if (!objects && builder(type)) return true;
            if (!(type instanceof ArrayType array)) return false;
            var part = array.getComponentType();
            if (!objects && part instanceof ArrayType row) part = row.getComponentType();
            if (!objects) return part.getKind().isPrimitive() || part.toString().equals("java.lang.String");
            while (part instanceof ArrayType inner) part = inner.getComponentType();
            if (!(part instanceof DeclaredType) || !(declared(part) instanceof TypeElement element)) return false;
            String name = element.getQualifiedName().toString();
            if (owners.containsKey(element)) return element.getKind() == ElementKind.CLASS || element.getKind() == ElementKind.INTERFACE;
            return name.startsWith("java.util.") || Set.of("java.lang.Integer", "java.lang.Long", "java.lang.Double", "java.lang.Character", "java.lang.Boolean").contains(name);
        }

        /** Whether Java code may call the method: its arrays stay arrays. */
        private boolean outside(ExecutableElement method) {
            if (owners.containsKey(method.getEnclosingElement()) && (method.getKind() == ElementKind.CONSTRUCTOR && !nativeObject((TypeElement) method.getEnclosingElement()) || trees.getTree(method) == null && method.getEnclosingElement().getKind() == ElementKind.RECORD)) return false;
            return trees.getTree(method) == null || !owners.containsKey(method.getEnclosingElement()) && !(method.getEnclosingElement() instanceof TypeElement inner && inner.getSimpleName().isEmpty()) || method.getAnnotationMirrors().stream().anyMatch(one -> one.getAnnotationType().toString().equals(JVM))
                    || method.getModifiers().contains(Modifier.PUBLIC) && !method.getEnclosingElement().getSimpleName().toString().contains("$") && (isStatic(method) || nativeObject((TypeElement) method.getEnclosingElement())) && !method.getEnclosingElement().getSimpleName().toString().startsWith(TWIN);
        }

        /** An Object[] of which each element is cast to one type is an array of that type: so are the elements of generic classes written. */
        private boolean erased() {
            var casts = new LinkedHashMap<Element, TypeMirror>();
            var mixed = new HashSet<Element>();
            for (var unit : units) new Reader(unit) {
                private Element array(ExpressionTree value) {
                    return bare(value) instanceof com.sun.source.tree.ArrayAccessTree access && element(bare(access.getExpression())) instanceof VariableElement variable && variable.asType().toString().equals("java.lang.Object[]") ? variable : null;
                }

                @Override public Void visitTypeCast(com.sun.source.tree.TypeCastTree cast, Void ignored) {
                    var array = array(cast.getExpression());
                    if (array != null && type(cast) instanceof DeclaredType to) {
                        var before = casts.putIfAbsent(array, to);
                        if (before != null && !types.isSameType(before, to)) mixed.add(array);
                    }
                    return super.visitTypeCast(cast, ignored);
                }
            }.read();
            for (var unit : units) new Reader(unit) {
                @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                    if (bare(write.getVariable()) instanceof com.sun.source.tree.ArrayAccessTree access && element(bare(access.getExpression())) instanceof Element array && casts.containsKey(array)
                            && write.getExpression().getKind() != Tree.Kind.NULL_LITERAL && !types.isAssignable(type(write.getExpression()), casts.get(array))) mixed.add(array);
                    return super.visitAssignment(write, ignored);
                }
            }.read();
            casts.keySet().removeAll(mixed);
            if (casts.isEmpty()) return false;
            var edits = new LinkedHashMap<Unit, List<Edit>>();
            for (var unit : units) {
                var list = new ArrayList<Edit>();
                new Reader(unit) {
                    private void made(ExpressionTree value, Element array) {
                        if (value != null && casts.containsKey(array) && bare(value) instanceof NewArrayTree made && made.getType() != null) list.add(new Edit(start(unit, made.getType()), end(unit, made.getType()), types.erasure(casts.get(array)).toString()));
                    }

                    @Override public Void visitVariable(VariableTree variable, Void ignored) {
                        if (casts.containsKey(element(variable)) && variable.getType() instanceof com.sun.source.tree.ArrayTypeTree array) list.add(new Edit(start(unit, array.getType()), end(unit, array.getType()), name(casts.get(element(variable)))));
                        made(variable.getInitializer(), element(variable));
                        return super.visitVariable(variable, ignored);
                    }

                    @Override public Void visitTypeCast(com.sun.source.tree.TypeCastTree cast, Void ignored) {
                        if (bare(cast.getExpression()) instanceof com.sun.source.tree.ArrayAccessTree access && casts.containsKey(element(bare(access.getExpression())))) list.add(new Edit(start(unit, cast), start(unit, cast.getExpression()), ""));
                        return super.visitTypeCast(cast, ignored);
                    }

                    @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                        made(write.getExpression(), element(bare(write.getVariable())));
                        return super.visitAssignment(write, ignored);
                    }
                }.read();
                if (!list.isEmpty()) edits.put(unit, list);
            }
            if (edits.isEmpty()) return false;
            edits.forEach(this::change);
            return true;
        }

        /**
         * An array in a collection, or one that two objects have, is one thing with several names, which a Rust array is not. Such arrays
         * become objects with the array in a field, in every variable that they reach. All others stay arrays.
         */
        private boolean arrays(boolean objects) {
            this.objects = objects;
            joined.clear();
            var seeds = new boolean[] {false};
            abstract class Arrays extends Reader {
                Arrays(Unit unit) { super(unit); }

                /** Whether a stream or a call goes over the rows of an array, which stay arrays. */
                private boolean rows(Tree tree) {
                    if (tree instanceof ParenthesizedTree group) return rows(group.getExpression());
                    if (!(tree instanceof MethodInvocationTree call)) return false;
                    for (var argument : call.getArguments()) if (type(argument) instanceof ArrayType array && flat(array.getComponentType())) return true;
                    return call.getMethodSelect() instanceof MemberSelectTree select && rows(select.getExpression());
                }

                /** Where an array comes from: a variable, a method, KEPT; null for a new one. */
                Object source(ExpressionTree value) {
                    value = bare(value);
                    return switch (value) {
                        case IdentifierTree name when element(name) instanceof VariableElement variable -> variable;
                        case MemberSelectTree select when element(select) instanceof VariableElement variable -> variable;
                        case AssignmentTree write -> source(write.getVariable());
                        case MethodInvocationTree call when builder(type(call)) && call.getMethodSelect() instanceof MemberSelectTree select && builder(type(select.getExpression())) -> source(select.getExpression());
                        case MethodInvocationTree call when element(call.getMethodSelect()) instanceof ExecutableElement target ->
                                target.getReturnType() instanceof TypeVariable ? rows(call) ? null : KEPT : outside(target) ? null : target;
                        default -> null;
                    };
                }

                /** Who gets the value. want: a variable, a method, KEPT; null for a place that takes a plain array. */
                abstract void gives(ExpressionTree value, Object want);

                private void give(ExpressionTree value, Object want) {
                    // An array that may be null is an object, which null has a form for.
                    if (value != null && bare(value).getKind() == Tree.Kind.NULL_LITERAL && want instanceof Element one && flat(one instanceof ExecutableElement method ? method.getReturnType() : one.asType())
                            && !(one.getKind() == ElementKind.FIELD && nativeObject((TypeElement) one.getEnclosingElement()))) {
                        join(KEPT, want);
                        seeds[0] = true;
                    }
                    if (value == null || !flat(type(value)) && value.getKind() != Tree.Kind.NULL_LITERAL && !(value instanceof NewArrayTree)) return;
                    if (bare(value) instanceof com.sun.source.tree.ConditionalExpressionTree choice) {
                        give(choice.getTrueExpression(), want);
                        give(choice.getFalseExpression(), want);
                    } else if (value.getKind() != Tree.Kind.NULL_LITERAL) gives(value, want);
                }

                private void arguments(ExecutableElement target, ExecutableType given, List<? extends ExpressionTree> arguments, Tree call) {
                    if (target == null || given == null) return;
                    // A static function of the Rust library, such as Mem.sizeOfVal, only looks at it.
                    boolean raw = call instanceof ExpressionTree && rows(call) || isStatic(target) && target.getEnclosingElement().toString().startsWith("dev.rjc.rust.");
                    for (int index = 0; index < arguments.size(); index++) {
                        int at = Math.min(index, target.getParameters().size() - 1);
                        if (!flat(type(arguments.get(index)))) continue;
                        var parameter = target.getParameters().get(at);
                        boolean many = target.isVarArgs() && at == target.getParameters().size() - 1;
                        if (parameter.asType() instanceof TypeVariable || many && ((ArrayType) parameter.asType()).getComponentType() instanceof TypeVariable && ((ArrayType) given.getParameterTypes().get(at)).getComponentType() instanceof ArrayType) give(arguments.get(index), raw ? null : KEPT);
                        else give(arguments.get(index), outside(target) || many ? null : parameter);
                    }
                }

                @Override public Void visitVariable(VariableTree variable, Void ignored) {
                    if (element(variable) instanceof VariableElement symbol && flat(symbol.asType())) give(variable.getInitializer(), symbol);
                    return super.visitVariable(variable, ignored);
                }

                @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                    if (flat(type(write.getVariable()))) {
                        if (bare(write.getVariable()) instanceof com.sun.source.tree.ArrayAccessTree) give(write.getExpression(), null);
                        else {
                            var to = source(write.getVariable());
                            var from = source(write.getExpression());
                            // A field that gets the array of a variable: both have it.
                            if (to instanceof VariableElement field && field.getKind() == ElementKind.FIELD && from instanceof VariableElement && !nativeObject((TypeElement) field.getEnclosingElement())) {
                                join(KEPT, to);
                                seeds[0] = true;
                            }
                            give(write.getExpression(), to);
                        }
                    }
                    return super.visitAssignment(write, ignored);
                }

                @Override public Void visitReturn(com.sun.source.tree.ReturnTree exit, Void ignored) {
                    if (exit.getExpression() != null) {
                        for (var path = getCurrentPath(); path != null; path = path.getParentPath()) {
                            if (path.getLeaf() instanceof LambdaExpressionTree lambda) {
                                give(exit.getExpression(), result(lambda));
                                break;
                            }
                            if (path.getLeaf() instanceof MethodTree method) {
                                var symbol = (ExecutableElement) trees.getElement(path);
                                give(exit.getExpression(), outside(symbol) ? null : symbol);
                                break;
                            }
                        }
                    }
                    return super.visitReturn(exit, ignored);
                }

                private Object result(LambdaExpressionTree lambda) {
                    if (!(type(lambda) instanceof DeclaredType function) || single(declared(function)) == null) return null;
                    return single(declared(function)).getReturnType() instanceof TypeVariable && !around(lambda) ? KEPT : null;
                }

                private boolean around(LambdaExpressionTree lambda) {
                    var path = TreePath.getPath(unit.tree, lambda).getParentPath();
                    while (path.getLeaf() instanceof ParenthesizedTree) path = path.getParentPath();
                    return rows(path.getLeaf());
                }

                @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Void ignored) {
                    if (type(lambda) instanceof DeclaredType function && single(declared(function)) instanceof ExecutableElement method) {
                        for (int index = 0; index < lambda.getParameters().size(); index++) {
                            var symbol = element(lambda.getParameters().get(index));
                            if (symbol == null || !flat(symbol.asType())) continue;
                            if (method.getParameters().get(index).asType() instanceof TypeVariable && !around(lambda)) join(KEPT, symbol);
                        }
                        if (lambda.getBody() instanceof ExpressionTree value) give(value, result(lambda));
                    }
                    return super.visitLambdaExpression(lambda, ignored);
                }

                @Override public Void visitEnhancedForLoop(com.sun.source.tree.EnhancedForLoopTree loop, Void ignored) {
                    var symbol = element(loop.getVariable());
                    if (flat(symbol.asType()) && !(type(loop.getExpression()) instanceof ArrayType)) join(KEPT, symbol);
                    if (flat(type(loop.getExpression()))) give(loop.getExpression(), null);
                    return super.visitEnhancedForLoop(loop, ignored);
                }

                @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                    // What Arrays does with a whole array of objects, the class of the array does.
                    if (objects && element(call.getMethodSelect()) instanceof ExecutableElement of && Set.of("java.util.Arrays", "java.util.List", "java.util.stream.Stream").contains(of.getEnclosingElement().toString()) && !call.getArguments().isEmpty()
                            && flat(type(call.getArguments().getFirst())) && source(call.getArguments().getFirst()) instanceof Object array && !kept(array)) join(KEPT, array);
                    if (element(call.getMethodSelect()) instanceof ExecutableElement target && type(call.getMethodSelect()) instanceof ExecutableType given) arguments(target, given, call.getArguments(), call);
                    return super.visitMethodInvocation(call, ignored);
                }

                @Override public Void visitNewClass(NewClassTree made, Void ignored) {
                    if (element(made) instanceof ExecutableElement target && made.getArguments().stream().anyMatch(argument -> flat(type(argument)))) {
                        for (int index = 0; index < made.getArguments().size(); index++) {
                            var parameter = target.getParameters().get(Math.min(index, target.getParameters().size() - 1));
                            if (flat(type(made.getArguments().get(index)))) give(made.getArguments().get(index), parameter.asType() instanceof TypeVariable ? KEPT : outside(target) || target.isVarArgs() ? null : parameter);
                        }
                    }
                    return super.visitNewClass(made, ignored);
                }

                @Override public Void visitArrayAccess(com.sun.source.tree.ArrayAccessTree access, Void ignored) {
                    if (flat(type(access.getExpression()))) give(access.getExpression(), null);
                    return super.visitArrayAccess(access, ignored);
                }

                @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
                    if (!(element(select.getExpression()) instanceof TypeElement) && type(select.getExpression()) instanceof ArrayType && flat(type(select.getExpression()))) give(select.getExpression(), null);
                    return super.visitMemberSelect(select, ignored);
                }
            }
            for (var unit : units) {
                for (var member : unit.symbol.getEnclosedElements()) {
                    // A builder in a field has the name of the field, and that of each variable that gets it.
                    if (member instanceof VariableElement field && builder(field.asType()) && !objects && (isStatic(field) || !nativeObject(unit.symbol))) join(KEPT, field);
                }
                // The array that a record gets, its component gives.
                for (var component : unit.symbol.getRecordComponents()) {
                    if (!flat(component.asType())) continue;
                    seeds[0] = true;
                    join(KEPT, component.getAccessor());
                    unit.symbol.getEnclosedElements().stream().filter(member -> member.getKind() == ElementKind.FIELD && member.getSimpleName().equals(component.getSimpleName())).forEach(field -> join(KEPT, field));
                    for (var member : unit.symbol.getEnclosedElements()) if (member instanceof ExecutableElement constructor && constructor.getKind() == ElementKind.CONSTRUCTOR && elements.isCanonicalConstructor(constructor)) join(KEPT, constructor.getParameters().get(unit.symbol.getRecordComponents().indexOf(component)));
                }
                new Arrays(unit) {
                    @Override void gives(ExpressionTree value, Object want) {
                        var from = source(value);
                        if (want == KEPT || from == KEPT) seeds[0] = true;
                        if (from != null && want != null) join(from, want);
                    }

                    @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                        // An array of the method in a function that is kept, or in a class in the method: both have it.
                        if (element(name) instanceof VariableElement variable && (variable.getKind() == ElementKind.LOCAL_VARIABLE || variable.getKind() == ElementKind.PARAMETER) && flat(variable.asType())) {
                            for (var path = getCurrentPath().getParentPath(); path != null; path = path.getParentPath()) {
                                var leaf = path.getLeaf();
                                boolean own = leaf instanceof LambdaExpressionTree lambda && !(path.getParentPath().getLeaf() instanceof MethodInvocationTree call && call.getArguments().contains(lambda) && !(element(call.getMethodSelect()) instanceof ExecutableElement target && owners.containsKey(target.getEnclosingElement()))) && !(path.getParentPath().getLeaf() instanceof VariableTree)
                                        || leaf instanceof ClassTree;
                                if (!own) continue;
                                var body = leaf;
                                var at = trees.getTree(variable) != null ? trees.getTree(variable) : null;
                                int from = at == null ? declaredAt(variable) : start(unit, at);
                                if (from >= 0 && (from < start(unit, body) || from > end(unit, body))) join(KEPT, variable);
                            }
                        }
                        return super.visitIdentifier(name, ignored);
                    }

                    private int declaredAt(Element variable) {
                        var found = new int[] {-1};
                        new Reader(unit) {
                            @Override public Void visitVariable(VariableTree one, Void ignored) {
                                if (variable.equals(element(one))) found[0] = start(unit, one);
                                return super.visitVariable(one, ignored);
                            }
                        }.read();
                        return found[0];
                    }

                    @Override public Void visitVariable(VariableTree variable, Void ignored) {
                        if (element(variable) instanceof VariableElement symbol && flat(symbol.asType())) {
                            if (objects && symbol.getKind() != ElementKind.FIELD && !(symbol.getEnclosingElement() instanceof ExecutableElement method && method.getParameters().contains(symbol) && outside(method))) join(KEPT, symbol);
                            if (builder(symbol.asType()) && variable.getInitializer() != null && source(variable.getInitializer()) != null) join(KEPT, symbol);
                        }
                        return super.visitVariable(variable, ignored);
                    }

                    @Override public Void visitMethod(MethodTree method, Void ignored) {
                        if (objects && element(method) instanceof ExecutableElement symbol && flat(symbol.getReturnType()) && !outside(symbol)) join(KEPT, symbol);
                        // A method and the one that it overrides have one form.
                        if (element(method) instanceof ExecutableElement symbol && symbol.getEnclosingElement() instanceof TypeElement type) {
                            for (var other : units) for (var member : other.symbol.getEnclosedElements()) {
                                if (!(member instanceof ExecutableElement one) || one.equals(symbol) || !elements.overrides(symbol, one, type)) continue;
                                if (flat(one.getReturnType())) join(one, symbol);
                                for (int index = 0; index < one.getParameters().size(); index++) if (flat(one.getParameters().get(index).asType())) join(one.getParameters().get(index), symbol.getParameters().get(index));
                            }
                        }
                        return super.visitMethod(method, ignored);
                    }
                }.read();
            }
            // A type argument alone, as in new ArrayList<int[]>().
            var used = new LinkedHashSet<String>();
            var wrappers = new LinkedHashMap<String, String>();
            var ordered = new HashSet<String>();
            var edits = new LinkedHashMap<Unit, List<Edit>>();
            for (var unit : units) {
                var list = new ArrayList<Edit>();
                new Arrays(unit) {
                    private String made(TypeMirror type) {
                        if (builder(type)) return "StringBuffer";
                        if (objects) {
                            String part = name(((ArrayType) type).getComponentType());
                            String simple = ARRAY + part.replaceAll("^.*\\.(?=\\w+$)", "").replaceAll("\\W+", "_");
                            wrappers.put(simple, part);
                            if (types.isSubtype(types.erasure(((ArrayType) type).getComponentType()), types.erasure(elements.getTypeElement("java.lang.Comparable").asType()))) ordered.add(simple);
                            return packaged(units.getFirst(), simple);
                        }
                        String part = ((ArrayType) type).getComponentType().toString();
                        used.add(part);
                        return packaged(units.getFirst(), ARRAY + part.substring(part.lastIndexOf('.') + 1).replace("[]", "2"));
                    }

                    @Override void gives(ExpressionTree value, Object want) {
                        var from = source(value);
                        boolean has = kept(from), wants = kept(want);
                        if (objects && calls(value, want)) return;
                        if (has == wants) return;
                        var type = want instanceof Element one ? one instanceof ExecutableElement method ? method.getReturnType() : one.asType() : type(value);
                        if (builder(type(value))) {
                            if (has) {
                                if (want != null) throw refused(unit, value, "native code has one name for this builder here: give the method its toString()");
                                return;
                            }
                            var start = bare(value);
                            while (start instanceof MethodInvocationTree call && call.getMethodSelect() instanceof MemberSelectTree select) start = bare(select.getExpression());
                            if (!(start instanceof NewClassTree creation)) throw refused(unit, value, "native code does not find where this builder is made");
                            list.add(new Edit(start(unit, creation.getIdentifier()), end(unit, creation.getIdentifier()), "StringBuffer"));
                            return;
                        }
                        if (has) {
                            list.add(new Edit(end(unit, value), end(unit, value), ".v"));
                            return;
                        }
                        if (from != null || bare(value) instanceof com.sun.source.tree.ArrayAccessTree) throw refused(unit, value, "native code has one name for this array: give the collection or the object a copy with clone()");
                        if (objects) {
                            if (!(bare(value) instanceof NewArrayTree array)) throw refused(unit, value, "native code makes an array of objects with new, clone() or Arrays.copyOf");
                            String of = made(type);
                            if (array.getInitializers() == null) {
                                var sizes = array.getDimensions();
                                if (sizes.size() <= 2) {
                                    list.add(new Edit(start(unit, value), start(unit, sizes.getFirst()), "new " + of + "("));
                                    if (sizes.size() == 2) list.add(new Edit(end(unit, sizes.getFirst()), start(unit, sizes.getLast()), ", "));
                                    list.add(new Edit(end(unit, sizes.getLast()), end(unit, value), ")"));
                                } else throw refused(unit, value, "an array of objects has at most two dimensions in native code");
                                return;
                            }
                            var parts = array.getInitializers();
                            if (parts.stream().anyMatch(part -> bare(part) instanceof NewArrayTree)) throw refused(unit, value, "native code fills an array of arrays of objects element by element");
                            int past = start(unit, value);
                            for (int index = 0; index < parts.size(); index++) {
                                list.add(new Edit(past, start(unit, parts.get(index)), (index == 0 ? "new " + of + "(" + parts.size() + ")" : ")") + ".rjcSet(" + index + ", "));
                                past = end(unit, parts.get(index));
                            }
                            list.add(new Edit(past, end(unit, value), parts.isEmpty() ? "new " + of + "(0)" : ")"));
                            return;
                        }
                        boolean braces = bare(value) instanceof NewArrayTree array && array.getType() == null;
                        list.add(new Edit(start(unit, value), start(unit, value), "new " + made(want instanceof Element one ? one instanceof ExecutableElement method ? method.getReturnType() : one.asType() : type(value)) + "(" + (braces ? "new " + name(want instanceof Element one ? one.asType() : type(value)) : "")));
                        list.add(new Edit(end(unit, value), end(unit, value), ")"));
                    }

                    /** clone, Arrays.copyOf and toArray, which the class of the array does. */
                    private boolean calls(ExpressionTree value, Object want) {
                        if (!kept(want) || !(bare(value) instanceof MethodInvocationTree call) || !(element(call.getMethodSelect()) instanceof ExecutableElement target)) return false;
                        String called = target.getSimpleName().toString(), owner = String.valueOf(target.getEnclosingElement());
                        var type = want instanceof Element one ? one instanceof ExecutableElement method ? method.getReturnType() : one.asType() : type(value);
                        if (call.getMethodSelect() instanceof MemberSelectTree select) {
                            if (called.equals("clone") && kept(source(select.getExpression()))) {
                                list.add(new Edit(end(unit, select.getExpression()), end(unit, value), ".rjcCopy(0, -1)"));
                                return true;
                            }
                            if (called.equals("toArray")) {
                                boolean stream = owner.startsWith("java.util.stream.");
                                list.add(new Edit(start(unit, value), start(unit, value), made(type) + ".rjcFrom(" + (stream ? "" : "new java.util.ArrayList<>(")));
                                list.add(new Edit(end(unit, select.getExpression()), end(unit, value), stream ? ".collect(java.util.stream.Collectors.toList()))" : "))"));
                                return true;
                            }
                        }
                        if (owner.equals("java.util.Arrays") && (called.equals("copyOf") || called.equals("copyOfRange")) && kept(source(call.getArguments().getFirst()))) {
                            list.add(new Edit(start(unit, value), start(unit, call.getArguments().get(1)), text(unit, call.getArguments().getFirst()) + ".rjcCopy(" + (called.equals("copyOf") ? "0, " : "")));
                            list.add(new Edit(end(unit, call.getArguments().getLast()), end(unit, value), ")"));
                            return true;
                        }
                        return false;
                    }

                    @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                        // What Arrays does with a whole array of objects goes through a list.
                        if (objects && element(call.getMethodSelect()) instanceof ExecutableElement target && !call.getArguments().isEmpty() && kept(source(call.getArguments().getFirst()))) {
                            var given = call.getArguments();
                            String array = text(unit, given.getFirst()), rest = given.stream().skip(1).map(one -> text(unit, one)).collect(Collectors.joining(", "));
                            String made = switch (target.getEnclosingElement() + "." + target.getSimpleName()) {
                                case "java.util.Arrays.sort" -> given.size() == 1 ? array + ".rjcSort()" : given.size() == 2 ? array + ".rjcSort(" + rest + ")" : null;
                                case "java.util.Arrays.stream" -> given.size() == 1 ? array + ".rjcList().stream()" : null;
                                case "java.util.stream.Stream.of" -> array + ".rjcList().stream()";
                                case "java.util.List.of", "java.util.Arrays.asList" -> given.size() == 1 && getCurrentPath().getParentPath().getLeaf() instanceof MethodInvocationTree || getCurrentPath().getParentPath().getLeaf() instanceof NewClassTree || getCurrentPath().getParentPath().getLeaf() instanceof MemberSelectTree
                                        || target.getEnclosingElement().toString().equals("java.util.List") ? array + ".rjcList()" : null;
                                default -> null;
                            };
                            if (made != null && given.size() > 1 && target.getSimpleName().contentEquals("sort")) {
                                // The function stays as it is written, for the edits in it.
                                list.add(new Edit(start(unit, call), start(unit, given.get(1)), array + ".rjcSort("));
                                scan(given.get(1), null);
                                return null;
                            }
                            if (made != null) {
                                list.add(new Edit(start(unit, call), end(unit, call), made));
                                return null;
                            }
                        }
                        return super.visitMethodInvocation(call, ignored);
                    }

                    private void typed(Tree tree, TypeMirror type, Object of, int before) {
                        if (tree == null || !kept(of) || start(unit, tree) < 0 || end(unit, tree) < 0 || end(unit, tree) > before || unit.text.substring(start(unit, tree), end(unit, tree)).equals("var")) return;
                        list.add(new Edit(start(unit, tree), end(unit, tree), made(type)));
                    }

                    @Override public Void visitVariable(VariableTree variable, Void ignored) {
                        if (element(variable) instanceof VariableElement symbol && flat(symbol.asType()) && kept(symbol)) {
                            if (symbol.getEnclosingElement() instanceof ExecutableElement method && method.getParameters().contains(symbol) && outside(method) && trees.getTree(method) != null) throw refused(unit, variable, "this method keeps an array that Java gives it: keep a copy with clone()");
                            typed(variable.getType(), symbol.asType(), symbol, end(unit, variable));
                        }
                        return super.visitVariable(variable, ignored);
                    }

                    @Override public Void visitMethod(MethodTree method, Void ignored) {
                        if (method.getReturnType() != null && element(method) instanceof ExecutableElement symbol && flat(symbol.getReturnType())) typed(method.getReturnType(), symbol.getReturnType(), symbol, end(unit, method));
                        return super.visitMethod(method, ignored);
                    }

                    @Override public Void visitParameterizedType(ParameterizedTypeTree one, Void ignored) {
                        for (var argument : one.getTypeArguments()) if (flat(type(argument)) && start(unit, argument) >= 0) list.add(new Edit(start(unit, argument), end(unit, argument), made(type(argument))));
                        return super.visitParameterizedType(one, ignored);
                    }
                }.read();
                if (!list.isEmpty()) edits.put(unit, list);
            }
            if (edits.isEmpty()) return false;
            edits.forEach(this::change);
            String home = units.getFirst().tree.getPackageName() == null ? "" : "package " + units.getFirst().tree.getPackageName() + "; ";
            wrappers.forEach((simple, part) -> {
                String raw = part.replaceAll("<.*>", ""), open = part.contains("<") ? "@SuppressWarnings(\"unchecked\") " : "";
                boolean two = part.endsWith("[]");
                String more = two ? "" : open + "public " + simple + " rjcCopy(int from, int to) { if (to < 0 && from == 0) to = v.length; if (from > to) throw new IllegalArgumentException(from + \" > \" + to); " + simple + " made = new " + simple + "(to - from); for (int i = from; i < to && i < v.length; i++) made.v[i - from] = v[i]; return made; } "
                        + "public java.util.ArrayList<" + part + "> rjcList() { java.util.ArrayList<" + part + "> all = new java.util.ArrayList<>(); for (int i = 0; i < v.length; i++) all.add(v[i]); return all; } "
                        + "public static " + simple + " rjcFrom(java.util.List<" + part + "> all) { " + simple + " made = new " + simple + "(all.size()); int i = 0; for (" + part + " one : all) made.v[i++] = one; return made; } "
                        + (!ordered.contains(simple) ? "" : "public void rjcSort() { java.util.ArrayList<" + part + "> all = rjcList(); java.util.Collections.sort(all); for (int i = 0; i < v.length; i++) v[i] = all.get(i); } ") + "public void rjcSort(java.util.Comparator<? super " + part + "> order) { java.util.ArrayList<" + part + "> all = rjcList(); all.sort(order); for (int i = 0; i < v.length; i++) v[i] = all.get(i); } ";
                String made = two ? open + "public " + simple + "(int rows, int length) { this.v = new " + raw.substring(0, raw.length() - 2) + "[rows][length]; } " : open + "public " + simple + "(int length) { this.v = new " + raw + "[length]; } ";
                put(simple, new Source(home + "public final class " + simple + " { public " + part + "[] v; " + made + (two ? "" : "public " + simple + " rjcSet(int at, " + part + " one) { v[at] = one; return this; } ") + more + "}\n", List.of(simple + ".java:1", simple + ".java:1")));
            });
            for (String part : used) {
                String simple = ARRAY + part.substring(part.lastIndexOf('.') + 1).replace("[]", "2");
                put(simple, new Source((units.getFirst().tree.getPackageName() == null ? "" : "package " + units.getFirst().tree.getPackageName() + "; ") + "public final class " + simple + " { public " + part + "[] v; public " + simple + "(" + part + "[] v) { " + (part.endsWith("[]") ? "this.v = new " + part.substring(0, part.length() - 2) + "[v.length][]; for (int i = 0; i < v.length; i++) this.v[i] = v[i].clone();" : part.equals("java.lang.String") ? "this.v = new String[v.length]; for (int i = 0; i < v.length; i++) this.v[i] = v[i];" : "this.v = v.clone();") + " } }\n",
                        List.of(simple + ".java:1", simple + ".java:1")));
            }
            return true;
        }

        // ---- Classes and functions inside of others ----

        /** What a part of a class reads of what stands around it. */
        private final class Around extends Reader {
            final Tree part;
            final LinkedHashMap<Element, TypeMirror> variables = new LinkedHashMap<>();
            final LinkedHashSet<TypeParameterElement> open = new LinkedHashSet<>();
            final List<Edit> edits = new ArrayList<>();
            final Set<Element> members = new HashSet<>();
            /** Reads of variables around it, by the place they stand at. */
            final Map<Integer, String> reads = new LinkedHashMap<>();
            private final Set<Element> own = new HashSet<>();
            boolean outer;

            Around(Unit unit, Tree part) {
                super(unit);
                this.part = part;
                new TreePathScanner<Void, Void>() {
                    @Override public Void visitVariable(VariableTree one, Void ignored) { own.add(trees.getElement(getCurrentPath())); return super.visitVariable(one, ignored); }
                    @Override public Void visitClass(ClassTree one, Void ignored) { own.add(trees.getElement(getCurrentPath())); return super.visitClass(one, ignored); }
                    @Override public Void visitMethod(MethodTree one, Void ignored) { own.add(trees.getElement(getCurrentPath())); return super.visitMethod(one, ignored); }
                    @Override public Void visitTypeParameter(TypeParameterTree one, Void ignored) { own.add(trees.getElement(getCurrentPath())); return super.visitTypeParameter(one, ignored); }
                }.scan(TreePath.getPath(unit.tree, part), null);
            }

            void type(TypeMirror type) {
                switch (type) {
                    case ArrayType array -> type(array.getComponentType());
                    case WildcardType wild -> type(bound(wild));
                    case TypeVariable variable when variable.asElement() instanceof TypeParameterElement parameter && !name(variable).contains(".") -> { if (!own.contains(parameter)) open.add(parameter); }
                    case DeclaredType one -> one.getTypeArguments().forEach(this::type);
                    case null, default -> { }
                }
            }

            /** Whether a class in the part has the member. */
            private boolean inside(Element member) {
                for (var path = getCurrentPath(); path != null; path = path.getParentPath()) {
                    if (path.getLeaf() instanceof ClassTree type) {
                        var symbol = (TypeElement) trees.getElement(path);
                        if (elements.getAllMembers(symbol).contains(member) || symbol.equals(member.getEnclosingElement()) || types.isSubtype(types.erasure(symbol.asType()), types.erasure(member.getEnclosingElement().asType()))) return true;
                    }
                    if (path.getLeaf() == part) return false;
                }
                return false;
            }

            private boolean within(int at) { return at >= start(unit, part) && at < end(unit, part); }

            @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                var symbol = element(name);
                if (symbol == null || !within(start(unit, name)) || !unit.text.startsWith(name.getName().toString(), start(unit, name))) return null;
                if (name.getName().contentEquals("this") || name.getName().contentEquals("super")) {
                    if (part instanceof ClassTree || part instanceof NewClassTree) return null;
                    for (var path = getCurrentPath(); path.getLeaf() != part; path = path.getParentPath()) if (path.getLeaf() instanceof ClassTree) return null;
                    if (name.getName().contentEquals("super")) throw refused(unit, name, "a function that is kept has no super in native code: call a method of your own that has it");
                    outer = true;
                    edits.add(new Edit(start(unit, name), end(unit, name), OUTER));
                    return null;
                }
                switch (symbol.getKind()) {
                    case LOCAL_VARIABLE, PARAMETER, EXCEPTION_PARAMETER, BINDING_VARIABLE, RESOURCE_VARIABLE -> {
                        if (own.contains(symbol)) return null;
                        variables.putIfAbsent(symbol, symbol.asType());
                        reads.put(start(unit, name), name.getName().toString());
                        type(symbol.asType());
                    }
                    case FIELD, METHOD -> {
                        if (inside(symbol) || own.contains(symbol) || symbol.getEnclosingElement() == null || !types.isSubtype(types.erasure(unit.symbol.asType()), types.erasure(symbol.getEnclosingElement().asType()))) return null;
                        members.add(symbol);
                        if (!isStatic(symbol)) outer = true;
                        edits.add(new Edit(start(unit, name), start(unit, name), (isStatic(symbol) ? packaged(unit, unit.symbol.getSimpleName().toString()) : OUTER) + "."));
                    }
                    case TYPE_PARAMETER -> type(symbol.asType());
                    default -> { }
                }
                return null;
            }

            @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
                if (select.getIdentifier().contentEquals("this")) {
                    if (!unit.symbol.equals(element(select.getExpression()))) return null;
                    outer = true;
                    edits.add(new Edit(start(unit, select), end(unit, select), OUTER));
                    return null;
                }
                if (element(select) instanceof Element member && (member.getKind() == ElementKind.FIELD || member.getKind() == ElementKind.METHOD)) members.add(member);
                return super.visitMemberSelect(select, ignored);
            }

            Around find() {
                read(part);
                if (outer) {
                    if (nativeObject(unit.symbol)) throw refused(unit, part, "a class or a function that is kept reads the native object around it: give the value to a variable first");
                    type(unit.symbol.asType());
                }
                return this;
            }

            String generics(boolean bounds) {
                if (open.isEmpty()) return "";
                return open.stream().map(one -> one.getSimpleName() + (!bounds || one.getBounds().stream().allMatch(bound -> bound.toString().equals("java.lang.Object")) ? "" : " extends " + one.getBounds().stream().map(Round.this::name).collect(Collectors.joining(" & "))))
                        .collect(Collectors.joining(", ", "<", ">"));
            }

            String fields() {
                return variables.entrySet().stream().map(one -> "final " + name(one.getValue()) + " " + one.getKey().getSimpleName() + "; ").collect(Collectors.joining()) + (outer ? "final " + name(unit.symbol.asType()) + " " + OUTER + "; " : "");
            }

            List<String> parameters() {
                var all = new ArrayList<String>();
                variables.forEach((variable, type) -> all.add(name(type) + " rjcGot_" + variable.getSimpleName()));
                if (outer) all.add(name(unit.symbol.asType()) + " rjcGot_" + OUTER);
                return all;
            }

            List<String> arguments() {
                var all = new ArrayList<String>();
                variables.keySet().forEach(variable -> all.add(variable.getSimpleName().toString()));
                if (outer) all.add("this");
                return all;
            }

            String stored() {
                return variables.keySet().stream().map(one -> "this." + one.getSimpleName() + " = rjcGot_" + one.getSimpleName() + "; ").collect(Collectors.joining()) + (outer ? "this." + OUTER + " = rjcGot_" + OUTER + "; " : "");
            }
        }

        /** Takes the next kind of open type out of the program; false when it has none. */
        boolean open() {
            if (lent()) return true;
            if (loops()) return true;
            if (classes()) return true;
            var kept = kept();
            if (twins(kept)) return true;
            if (references(kept)) return true;
            return functions(kept);
        }

        /** The default methods that the program names, and those that they call: any other would add classes to the choice of each call. */
        private String used(String members) {
            var all = Pattern.compile("(?=(?<= |^)(?:default|static) )").splitAsStream(members).filter(one -> !one.isBlank()).toList();
            var names = new ArrayList<Pattern>();
            for (String member : all) {
                var name = Pattern.compile("([\\w$]+)\\(").matcher(member);
                if (!name.find()) return members;
                names.add(Pattern.compile("\\b" + Pattern.quote(name.group(1)) + "\\b"));
            }
            var taken = new TreeSet<Integer>();
            for (int before = -1; before < taken.size(); ) {
                before = taken.size();
                for (int index = 0; index < all.size(); index++) {
                    var name = names.get(index);
                    if (units.stream().anyMatch(unit -> name.matcher(unit.text).find()) || taken.stream().anyMatch(other -> name.matcher(all.get(other)).find())) taken.add(index);
                }
            }
            return taken.stream().map(all::get).collect(Collectors.joining());
        }

        private int lends;

        /**
         * {@code public static int run(World world, int ticks)}: Java has no way to lend a native object to a static method, only to one of its own
         * methods. So the object gets a method that calls the static one, and Java's {@code run} calls that.
         */
        private boolean lent() {
            var edits = new LinkedHashMap<Unit, List<Edit>>();
            var renamed = new HashMap<Element, String>();
            for (var unit : units) {
                if (unit.type.getKind() != Tree.Kind.CLASS || jvm(unit.type.getModifiers())) continue;
                for (var member : unit.type.getMembers()) {
                    if (!(member instanceof MethodTree method) || method.getBody() == null || jvm(method.getModifiers()) || !method.getTypeParameters().isEmpty()
                            || !method.getModifiers().getFlags().containsAll(Set.of(Modifier.PUBLIC, Modifier.STATIC)) || !(trees.getElement(TreePath.getPath(unit.tree, method)) instanceof ExecutableElement symbol)) continue;
                    var object = symbol.getParameters().stream().filter(one -> declared(one.asType()) instanceof TypeElement type && nativeObject(type) && owners.containsKey(type)).findFirst().orElse(null);
                    if (object == null || !elements.getPackageOf(declared(object.asType())).equals(elements.getPackageOf(symbol))) continue;
                    var holder = owners.get(declared(object.asType()));
                    String name = symbol.getSimpleName() + "_" + lends + "_rjc", given = "rjcOn_" + unit.symbol.getSimpleName().toString().replace('$', '_') + "_" + symbol.getSimpleName() + "_" + lends++;
                    renamed.put(symbol, name);
                    var word = Pattern.compile("\\bpublic\\b").matcher(unit.text);
                    if (!word.find(start(unit, method.getModifiers()))) continue;
                    var list = edits.computeIfAbsent(unit, key -> new ArrayList<>());
                    list.add(new Edit(word.start(), word.end(), ""));
                    var named = Pattern.compile("\\b" + Pattern.quote(symbol.getSimpleName().toString()) + "\\s*\\(").matcher(unit.text);
                    if (!named.find(end(unit, method.getReturnType()))) continue;
                    list.add(new Edit(named.start(), named.start() + symbol.getSimpleName().length(), name));
                    boolean gives = symbol.getReturnType().getKind() != TypeKind.VOID;
                    String throwing = symbol.getThrownTypes().isEmpty() ? "" : " throws " + symbol.getThrownTypes().stream().map(this::name).collect(Collectors.joining(", "));
                    java.util.function.Function<Boolean, String> all = whole -> symbol.getParameters().stream().filter(one -> whole || one != object).map(one -> name(one.asType()) + " " + one.getSimpleName()).collect(Collectors.joining(", "));
                    list.add(new Edit(end(unit, method), end(unit, method), " @" + JVM + " public static " + name(symbol.getReturnType()) + " " + symbol.getSimpleName() + "(" + all.apply(true) + ")" + throwing + " { "
                            + (gives ? "return " : "") + object.getSimpleName() + "." + given + "(" + symbol.getParameters().stream().filter(one -> one != object).map(one -> one.getSimpleName().toString()).collect(Collectors.joining(", ")) + "); }"));
                    int close = end(holder, holder.type) - 1;
                    edits.computeIfAbsent(holder, key -> new ArrayList<>()).add(new Edit(close, close, " public " + name(symbol.getReturnType()) + " " + given + "(" + all.apply(false) + ")" + throwing + " { " + (gives ? "return " : "")
                            + unit.symbol.getSimpleName() + "." + name + "(" + symbol.getParameters().stream().map(one -> one == object ? "this" : one.getSimpleName().toString()).collect(Collectors.joining(", ")) + "); } "));
                }
            }
            if (renamed.isEmpty()) return false;
            for (var unit : units) {
                new Reader(unit) {
                    @Override public Void visitMethod(MethodTree method, Void ignored) { return jvm(method.getModifiers()) ? null : super.visitMethod(method, ignored); }

                    @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                        if (renamed.get(element(call.getMethodSelect())) instanceof String name) {
                            int to = end(unit, call.getMethodSelect());
                            edits.computeIfAbsent(unit, key -> new ArrayList<>()).add(new Edit(to - element(call.getMethodSelect()).getSimpleName().length(), to, name));
                        }
                        return super.visitMethodInvocation(call, ignored);
                    }
                }.scan(unit.tree, null);
            }
            edits.forEach(this::change);
            return true;
        }

        /** for (T one : own): the loop that Java writes for it. A value that a switch takes apart gets a variable. */
        private boolean loops() {
            var edits = new LinkedHashMap<Unit, List<Edit>>();
            for (var unit : units) {
                new Reader(unit) {
                    @Override public Void visitEnhancedForLoop(com.sun.source.tree.EnhancedForLoopTree loop, Void ignored) {
                        var type = type(loop.getExpression());
                        if (declared(type) == null || !owners.containsKey(declared(type))) return super.visitEnhancedForLoop(loop, ignored);
                        var iterator = elements.getAllMembers(declared(type)).stream().filter(member -> member instanceof ExecutableElement method && method.getSimpleName().contentEquals("iterator") && method.getParameters().isEmpty()).findFirst().orElseThrow();
                        var gives = ((ExecutableType) types.asMemberOf((DeclaredType) type, iterator)).getReturnType();
                        String each = "rjcEach" + start(unit, loop);
                        var list = edits.computeIfAbsent(unit, key -> new ArrayList<>());
                        list.add(new Edit(start(unit, loop), start(unit, loop.getExpression()), "for (" + (gives.toString().contains("capture") ? "var" : name(gives)) + " " + each + " = "));
                        int close = code(unit, end(unit, loop.getExpression()), ')');
                        var variable = loop.getVariable();
                        list.add(new Edit(end(unit, loop.getExpression()), close + 1, ".iterator(); " + each + ".hasNext(); ) { " + name(element(variable).asType()) + " " + variable.getName() + " = " + each + ".next(); "));
                        list.add(new Edit(end(unit, loop.getStatement()), end(unit, loop.getStatement()), " }"));
                        return super.visitEnhancedForLoop(loop, ignored);
                    }

                    /** try (Own r = make()) { ... }: what Java writes for it. An exception of the body goes on, and not one of close(). */
                    @Override public Void visitTry(com.sun.source.tree.TryTree one, Void ignored) {
                        var own = one.getResources().stream().filter(resource -> declared(type(resource instanceof VariableTree variable ? variable.getType() : resource)) instanceof TypeElement type && owners.containsKey(type) && !nativeObject(type)).toList();
                        if (own.isEmpty()) return super.visitTry(one, ignored);
                        var list = edits.computeIfAbsent(unit, key -> new ArrayList<>());
                        boolean more = !one.getCatches().isEmpty() || one.getFinallyBlock() != null;
                        var before = new StringBuilder(more ? "try { " : "{ ");
                        String after = "";
                        for (var resource : one.getResources()) {
                            String place = String.valueOf(start(unit, resource)), name;
                            if (resource instanceof VariableTree variable) {
                                name = variable.getName().toString();
                                before.append(name(element(variable).asType())).append(" ").append(name).append(" = ").append(text(unit, variable.getInitializer())).append("; ");
                            } else name = text(unit, resource);
                            before.append("boolean rjcBad").append(place).append(" = false; try { ");
                            String close = "if (" + name + " != null) " + name + ".close();";
                            after = " } catch (Exception rjcError" + place + ") { rjcBad" + place + " = true; throw rjcError" + place + "; } finally { if (rjcBad" + place + ") { try { " + close + " } catch (Exception rjcLost" + place + ") { } } else { " + close + " } }" + after;
                        }
                        list.add(new Edit(start(unit, one), start(unit, one.getBlock()), before.toString()));
                        list.add(new Edit(end(unit, one.getBlock()), end(unit, one.getBlock()), after + " }"));
                        scan(one.getBlock(), null);
                        scan(one.getCatches(), null);
                        scan(one.getFinallyBlock(), null);
                        return null;
                    }

                    @Override public Void visitNewClass(NewClassTree made, Void ignored) {
                        if (type(made) instanceof DeclaredType type && type.toString().startsWith("java.lang.Thread")) {
                            throw refused(unit, made, "native code starts no Java threads: start the thread in Java code, which may call native methods, or use RJC's own Rust threads");
                        }
                        return super.visitNewClass(made, ignored);
                    }

                    private void taken(Tree statement, ExpressionTree value) {
                        if (value == null || start(unit, statement) < 0) return;
                        var selector = bare(value) instanceof com.sun.source.tree.SwitchExpressionTree choice ? bare(choice.getExpression()) : null;
                        hoist(statement, selector);
                    }

                    private void hoist(Tree statement, ExpressionTree selector) {
                        if (selector == null || selector instanceof IdentifierTree || !(declared(type(selector)) instanceof TypeElement type) || !owners.containsKey(type) || type.getKind() != ElementKind.INTERFACE) return;
                        var above = getCurrentPath().getParentPath().getLeaf();
                        boolean block = above instanceof BlockTree;
                        if (!block && !(statement instanceof com.sun.source.tree.ReturnTree)) return;
                        String name = "rjcOf" + start(unit, selector);
                        var list = edits.computeIfAbsent(unit, key -> new ArrayList<>());
                        list.add(new Edit(start(unit, statement), start(unit, statement), (block ? "" : "{ ") + name(type(selector)) + " " + name + " = " + text(unit, selector) + "; "));
                        list.add(new Edit(start(unit, selector), end(unit, selector), name));
                        if (!block) list.add(new Edit(end(unit, statement), end(unit, statement), " }"));
                    }

                    @Override public Void visitReturn(com.sun.source.tree.ReturnTree one, Void ignored) { taken(one, one.getExpression()); return super.visitReturn(one, ignored); }
                    @Override public Void visitVariable(VariableTree one, Void ignored) {
                        taken(one, one.getInitializer());
                        if (element(one) instanceof VariableElement symbol) linked(symbol.asType(), one.getInitializer());
                        // Iterator<T> each = List.of(a, b).iterator(): the list gets a name, for as long as the iterator has it.
                        if (one.getInitializer() != null && bare(one.getInitializer()) instanceof MethodInvocationTree call && call.getMethodSelect() instanceof MemberSelectTree select && select.getIdentifier().toString().matches("iterator|listIterator|descendingIterator")
                                && getCurrentPath().getParentPath().getLeaf() instanceof BlockTree && start(unit, one) >= 0 && type(select.getExpression()) instanceof DeclaredType on && !owners.containsKey(on.asElement())
                                && (bare(select.getExpression()) instanceof NewClassTree || bare(select.getExpression()) instanceof MethodInvocationTree made && !(made.getMethodSelect() instanceof MemberSelectTree view && Set.of("keySet", "values", "entrySet").contains(view.getIdentifier().toString())))) {
                            String name = "rjcOver" + start(unit, one);
                            var list = edits.computeIfAbsent(unit, key -> new ArrayList<>());
                            list.add(new Edit(start(unit, one), start(unit, one), name(on) + " " + name + " = " + text(unit, select.getExpression()) + "; "));
                            list.add(new Edit(start(unit, select.getExpression()), end(unit, select.getExpression()), name));
                            return null;
                        }
                        return super.visitVariable(one, ignored);
                    }

                    /** A LinkedList that is only known as a List is a list as any other. */
                    private void linked(TypeMirror wanted, ExpressionTree value) {
                        if (value == null || !(bare(value) instanceof NewClassTree made) || !(declared(wanted) instanceof TypeElement type) || !type.getQualifiedName().toString().matches("java\\.util\\.(List|Collection)")
                                || !(declared(type(made)) instanceof TypeElement given) || !given.getQualifiedName().contentEquals("java.util.LinkedList") || made.getClassBody() != null) return;
                        var name = made.getIdentifier() instanceof ParameterizedTypeTree generic ? generic.getType() : made.getIdentifier();
                        edits.computeIfAbsent(unit, key -> new ArrayList<>()).add(new Edit(start(unit, name), end(unit, name), "java.util.ArrayList"));
                    }

                    @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                        linked(type(write.getVariable()), write.getExpression());
                        return super.visitAssignment(write, ignored);
                    }
                    private boolean steady(ExpressionTree value) {
                        value = bare(value);
                        return value instanceof IdentifierTree || value instanceof com.sun.source.tree.LiteralTree || value instanceof com.sun.source.tree.ArrayAccessTree access && steady(access.getExpression()) && steady(access.getIndex());
                    }

                    @Override public Void visitExpressionStatement(com.sun.source.tree.ExpressionStatementTree one, Void ignored) {
                        // grid[a][b] = grid[c][d] = value, as two statements.
                        if (one.getExpression() instanceof AssignmentTree write && bare(write.getVariable()) instanceof com.sun.source.tree.ArrayAccessTree access && type(access.getExpression()) instanceof ArrayType && bare(access.getExpression()) instanceof com.sun.source.tree.ArrayAccessTree
                                && bare(write.getExpression()) instanceof AssignmentTree inner && steady(write.getVariable()) && steady(inner.getVariable())) {
                            edits.computeIfAbsent(unit, key -> new ArrayList<>()).add(new Edit(start(unit, one), end(unit, one), "{ " + text(unit, inner) + "; " + text(unit, write.getVariable()) + " = " + text(unit, inner.getVariable()) + "; }"));
                            return null;
                        }
                        if (one.getExpression() instanceof AssignmentTree write && write.getVariable() instanceof IdentifierTree) taken(one, write.getExpression());
                        return super.visitExpressionStatement(one, ignored);
                    }
                    @Override public Void visitSwitch(com.sun.source.tree.SwitchTree one, Void ignored) { hoist(one, bare(one.getExpression())); return super.visitSwitch(one, ignored); }
                }.read();
            }
            edits.forEach(this::change);
            return !edits.isEmpty();
        }

        private record Place(Unit unit, ClassTree type, TypeElement symbol, boolean member) {}

        /** Classes with a name inside of a method, and inner classes. */
        private boolean classes() {
            var found = new ArrayList<Place>();
            for (var unit : units) {
                new Reader(unit) {
                    @Override public Void visitClass(ClassTree type, Void ignored) {
                        if (type == unit.type) return super.visitClass(type, ignored);
                        // What stands in a class that is taken out has its turn in the next round.
                        if (type.getSimpleName().isEmpty()) return super.visitClass(type, ignored);
                        boolean member = getCurrentPath().getParentPath().getLeaf() == unit.type;
                        if (getCurrentPath().getParentPath().getLeaf() instanceof ClassTree && !member) return null;
                        for (var above = getCurrentPath().getParentPath(); above.getLeaf() != unit.type; above = above.getParentPath()) {
                            if (above.getLeaf() instanceof ClassTree) return null;
                        }
                        found.add(new Place(unit, type, (TypeElement) trees.getElement(getCurrentPath()), member));
                        return null;
                    }
                }.read();
            }
            if (found.isEmpty()) return false;
            // One class at a time: the others name it.
            var one = found.getFirst();
            var unit = one.unit;
            var around = new Around(unit, one.type).find();
            boolean record = one.type.getKind() != Tree.Kind.CLASS;
            if (!around.open.isEmpty() && !one.type.getTypeParameters().isEmpty()) throw refused(unit, one.type, "a generic class inside of a generic method or class: make it static, or a class of its own");
            String own = one.type.getSimpleName().toString(), simple = one.member ? unit.symbol.getSimpleName() + "$" + own : fresh(unit, own), args = around.generics(false);
            var edits = new HashMap<Unit, List<Edit>>();
            open(around.members, edits);
            var outside = edits.computeIfAbsent(unit, key -> new ArrayList<>());
            var inside = new ArrayList<>(around.edits);
            int from = start(unit, one.type), to = end(unit, one.type);
            // Every use of the name.
            for (var other : units) {
                var list = edits.computeIfAbsent(other, key -> new ArrayList<>());
                new TreePathScanner<Void, Void>() {
                    private boolean here(Tree tree) { return other == unit && start(other, tree) >= from && end(other, tree) <= to; }

                    @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                        if (one.symbol.equals(trees.getElement(getCurrentPath())) && other.text.startsWith(own, start(other, name))) {
                            boolean plain = getCurrentPath().getParentPath().getLeaf() instanceof MemberSelectTree || getCurrentPath().getParentPath().getLeaf() instanceof ParameterizedTypeTree || getCurrentPath().getParentPath().getLeaf() instanceof MemberReferenceTree;
                            (here(name) ? inside : list).add(new Edit(start(other, name), end(other, name), packaged(unit, simple) + (plain ? "" : args)));
                        }
                        return null;
                    }

                    @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
                        if (!one.symbol.equals(trees.getElement(getCurrentPath()))) return super.visitMemberSelect(select, ignored);
                        (here(select) ? inside : list).add(new Edit(start(other, select), end(other, select), packaged(unit, simple) + args));
                        return null;
                    }

                    @Override public Void visitNewClass(NewClassTree made, Void ignored) {
                        boolean its = one.symbol.equals(trees.getElement(new TreePath(getCurrentPath(), made.getIdentifier()))) || made.getClassBody() != null && types.directSupertypes(trees.getTypeMirror(getCurrentPath())).stream().anyMatch(type -> one.symbol.equals(declared(type)));
                        if (!its || around.variables.isEmpty() && !around.outer) return super.visitNewClass(made, ignored);
                        int close = closing(other, made);
                        var given = new ArrayList<String>();
                        boolean self = here(made);
                        around.variables.keySet().forEach(variable -> given.add(variable.getSimpleName().toString()));
                        if (around.outer) {
                            if (made.getEnclosingExpression() == null) given.add(self ? OUTER : "this");
                            else {
                                given.add(text(other, made.getEnclosingExpression()));
                                (self ? inside : list).add(new Edit(start(other, made), end(other, made.getEnclosingExpression()) + 1, ""));
                            }
                        }
                        (self ? inside : list).add(new Edit(close, close, (made.getArguments().isEmpty() ? "" : ", ") + String.join(", ", given)));
                        return super.visitNewClass(made, ignored);
                    }
                }.scan(new TreePath(other.tree), null);
            }
            classHead(unit, one.type, simple, around.generics(true), inside);
            if (!around.variables.isEmpty() || around.outer) {
                if (record) throw refused(unit, one.type, "this type reads a variable around it");
                if (types.directSupertypes(one.symbol.asType()).stream().anyMatch(above -> declared(above) != null && declared(above).getNestingKind() == javax.lang.model.element.NestingKind.LOCAL)) {
                    throw refused(unit, one.type, "a class inside of a method extends another such class and reads variables around it: make them classes of their own");
                }
                given(unit, one.type, around, inside, List.of());
            }
            var writer = new Writer();
            writer.put(head(unit), place(unit, from));
            writer.copy(unit, from, to, inside);
            outside.add(new Edit(from, to, unit.text.substring(from, to).replaceAll("[^\\n]", "")));
            edits.forEach((other, list) -> { if (!list.isEmpty()) change(other, list); });
            put(simple, writer.source());
            return true;
        }

        /** The place of the bracket that ends the arguments of a new. */
        private int closing(Unit unit, NewClassTree made) {
            int at = made.getClassBody() != null ? unit.text.lastIndexOf(')', brace(unit, made.getClassBody())) : end(unit, made) - 1;
            if (unit.text.charAt(at) != ')') throw refused(unit, made, "native code did not find the arguments of this class");
            return at;
        }

        /** The place of the bracket that starts the body of a class. */
        private int brace(Unit unit, ClassTree type) {
            int at = Math.max(start(unit, type), Math.max(0, end(unit, type.getModifiers())));
            for (Tree part : parts(type)) at = Math.max(at, end(unit, part));
            return code(unit, at, '{');
        }

        private static List<Tree> parts(ClassTree type) {
            var parts = new ArrayList<Tree>(type.getTypeParameters());
            if (type.getExtendsClause() != null) parts.add(type.getExtendsClause());
            parts.addAll(type.getImplementsClause());
            parts.addAll(type.getPermitsClause());
            if (type.getKind() == Tree.Kind.RECORD) type.getMembers().stream().filter(member -> member instanceof VariableTree field && !field.getModifiers().getFlags().contains(Modifier.STATIC)).forEach(parts::add);
            return parts;
        }

        /** The next place of a character outside of comments. */
        private static int code(Unit unit, int from, char wanted) {
            String text = unit.text;
            for (int at = from; at < text.length(); at++) {
                if (text.startsWith("//", at)) at = text.indexOf('\n', at);
                else if (text.startsWith("/*", at)) at = text.indexOf("*/", at) + 1;
                else if (text.charAt(at) == wanted) return at;
            }
            throw new IllegalStateException("no " + wanted);
        }

        /** The words before the body: public, with its new name and type parameters. */
        private void classHead(Unit unit, ClassTree type, String simple, String parameters, List<Edit> edits) {
            int from = start(unit, type), after = Math.max(from, end(unit, type.getModifiers()));
            boolean open = false;
            for (var modifier : type.getModifiers().getFlags()) {
                var word = Pattern.compile("\\b" + modifier + "\\b").matcher(unit.text);
                open |= modifier == Modifier.PUBLIC;
                if (Set.of(Modifier.PRIVATE, Modifier.PROTECTED, Modifier.STATIC).contains(modifier) && word.find(from) && word.end() <= after) edits.add(new Edit(word.start(), word.end(), ""));
            }
            if (!open) edits.add(new Edit(from, from, "public "));
            var name = Pattern.compile("\\b(?:record|interface|enum|class)\\s+(" + Pattern.quote(type.getSimpleName().toString()) + ")").matcher(unit.text);
            if (!name.find(after == from ? from : after - 1)) throw refused(unit, type, "native code did not find the name of this class");
            edits.add(new Edit(name.start(1), name.end(1), simple + parameters));
            for (var member : type.getMembers()) {
                if (member instanceof MethodTree method && method.getReturnType() == null && method.getName().contentEquals("<init>") && end(unit, method) >= 0) {
                    var own = Pattern.compile("\\b" + Pattern.quote(type.getSimpleName().toString()) + "\\b").matcher(unit.text);
                    if (own.find(Math.max(start(unit, method), end(unit, method.getModifiers()))) && own.start() < end(unit, method)) edits.add(new Edit(own.start(), own.end(), simple));
                }
            }
        }

        private static MethodInvocationTree first(MethodTree method) {
            return method.getBody() != null && !method.getBody().getStatements().isEmpty() && method.getBody().getStatements().getFirst() instanceof com.sun.source.tree.ExpressionStatementTree statement
                    && statement.getExpression() instanceof MethodInvocationTree call && (call.getMethodSelect().toString().equals("super") || call.getMethodSelect().toString().equals("this")) ? call : null;
        }

        /** Gives a class what it reads around it: fields, and constructors that set them before anything else of the class runs. */
        private void given(Unit unit, ClassTree type, Around around, List<Edit> edits, List<TypeMirror> above) {
            for (var member : type.getMembers()) {
                if (member instanceof VariableTree field && around.variables.keySet().stream().anyMatch(one -> one.getSimpleName().equals(field.getName()))) {
                    throw refused(unit, field, "this field has the name of a variable that the class reads around it: give it another name");
                }
            }
            // The first values of fields and the blocks run after the constructor of the class above: they come after what is given.
            var values = new StringBuilder();
            for (var member : type.getMembers()) {
                if (end(unit, member) < 0) continue;
                if (member instanceof VariableTree field && field.getInitializer() != null && !field.getModifiers().getFlags().contains(Modifier.STATIC)) {
                    int from = start(unit, field.getInitializer()), to = end(unit, field.getInitializer());
                    String value = write(unit, from, to, edits);
                    if (field.getInitializer() instanceof NewArrayTree array && array.getType() == null) value = "new " + text(unit, field.getType()) + value;
                    values.append(field.getName()).append(" = ").append(value.replaceAll("//[^\\n]*", "").replace('\n', ' ')).append("; ");
                    edits.add(new Edit(unit.text.lastIndexOf('=', from), to, unit.text.substring(from, to).replaceAll("[^\\n]", "")));
                } else if (member instanceof BlockTree block && !block.isStatic()) {
                    values.append(write(unit, start(unit, block), end(unit, block), edits)).append(' ');
                    edits.add(new Edit(start(unit, block), end(unit, block), text(unit, block).replaceAll("[^\\n]", "")));
                }
            }
            boolean constructor = false;
            for (var member : type.getMembers()) {
                if (!(member instanceof MethodTree method) || !method.getName().contentEquals("<init>") || end(unit, method) < 0 || method.getBody() == null || start(unit, method) == start(unit, type)) continue;
                constructor = true;
                int open = method.getParameters().isEmpty() ? code(unit, code(unit, Math.max(start(unit, method), end(unit, method.getModifiers())), '(') + 1, ')') : end(unit, method.getParameters().getLast());
                edits.add(new Edit(open, open, (method.getParameters().isEmpty() ? "" : ", ") + String.join(", ", around.parameters())));
                var call = first(method);
                if (call != null && call.getMethodSelect().toString().equals("this")) {
                    int close = end(unit, call) - 1;
                    var names = new ArrayList<String>();
                    around.variables.keySet().forEach(one -> names.add("rjcGot_" + one.getSimpleName()));
                    if (around.outer) names.add("rjcGot_" + OUTER);
                    edits.add(new Edit(close, close, (call.getArguments().isEmpty() ? "" : ", ") + String.join(", ", names)));
                    continue;
                }
                int at = start(unit, method.getBody()) + 1;
                if (call != null) {
                    int from = start(unit, call), to = end(unit, call);
                    at = unit.text.indexOf(';', to) + 1;
                    around.reads.forEach((place, name) -> { if (place >= from && place < to) edits.add(new Edit(place, place + name.length(), "rjcGot_" + name)); });
                }
                edits.add(new Edit(at, at, " " + around.stored() + values));
            }
            int body = brace(unit, type) + 1;
            String more = around.fields();
            if (!constructor) more += "@@(" + String.join(", ", around.parameters()) + ") { " + around.stored() + values + "} ";
            else more = around.fields();
            String simple = edits.stream().filter(edit -> edit.start > start(unit, type) && edit.start < body && edit.text.contains("$")).map(Edit::text).findFirst().orElse("").replaceFirst("<.*", "");
            edits.add(new Edit(body, body, " " + more.replace("@@", simple)));
        }

        // ---- Functions that are kept ----

        /** The functional interfaces whose values are objects in this program. */
        private Set<TypeElement> kept() {
            var found = new LinkedHashSet<TypeElement>();
            for (var unit : units) {
                for (var above : types.directSupertypes(unit.symbol.asType())) if (declared(above) != null && single(declared(above)) != null && owners.containsKey(declared(above))) found.add(declared(above));
                if (unit.symbol.getSimpleName().toString().startsWith(TWIN) || single(unit.symbol) != null && unit.symbol.getEnclosedElements().stream().anyMatch(member -> member.getModifiers().contains(Modifier.DEFAULT))) found.add(unit.symbol);
                if (owners.containsKey(unit.symbol) && types.isSubtype(types.erasure(unit.symbol.asType()), types.erasure(elements.getTypeElement("java.util.Iterator").asType()))) found.add(elements.getTypeElement("java.util.Iterator"));
                new Reader(unit) {
                    private void has(TypeMirror type, boolean inside) {
                        if (type instanceof ArrayType array) has(array.getComponentType(), true);
                        if (!(declared(type) instanceof TypeElement element)) return;
                        if (inside && single(element) != null && !element.getQualifiedName().contentEquals("java.lang.Comparable") && !element.getQualifiedName().contentEquals("java.lang.Iterable") && !element.getQualifiedName().contentEquals("java.lang.AutoCloseable")) found.add(element);
                        for (var argument : ((DeclaredType) type).getTypeArguments()) has(argument instanceof WildcardType wild ? bound(wild) : argument, true);
                    }

                    @Override public Void visitParameterizedType(ParameterizedTypeTree one, Void ignored) {
                        if (type(one) instanceof TypeMirror type) has(type, false);
                        return super.visitParameterizedType(one, ignored);
                    }

                    @Override public Void visitVariable(VariableTree variable, Void ignored) {
                        if (element(variable) instanceof VariableElement symbol && end(unit, variable) >= 0) has(symbol.asType(), symbol.getKind() == ElementKind.FIELD);
                        return super.visitVariable(variable, ignored);
                    }

                    @Override public Void visitMethod(MethodTree method, Void ignored) {
                        if (method.getReturnType() != null && !jvm(method.getModifiers()) && element(method) instanceof ExecutableElement symbol) {
                            has(symbol.getReturnType(), true);
                            if (declared(symbol.getReturnType()) instanceof TypeElement gives && gives.getQualifiedName().contentEquals("java.util.Iterator")) found.add(gives);
                        }
                        return super.visitMethod(method, ignored);
                    }

                    @Override public Void visitNewClass(NewClassTree made, Void ignored) {
                        // A class without a name that has more than the one method, or itself, is an object.
                        if (made.getClassBody() != null && asLambda(unit, made, getCurrentPath()) == null) {
                            for (var above : types.directSupertypes(type(made))) if (declared(above) != null && single(declared(above)) != null) found.add(declared(above));
                        }
                        return super.visitNewClass(made, ignored);
                    }
                }.read();
            }
            return found;
        }

        /** Interfaces of Java's library get a twin in the program, and what goes to or comes from the library is fitted to it. */
        private boolean twins(Set<TypeElement> kept) {
            var library = kept.stream().filter(type -> !owners.containsKey(type) && trees.getTree(type) == null).collect(Collectors.toCollection(LinkedHashSet::new));
            // A twin that names another one needs that one too.
            for (var type : List.copyOf(library)) if (type.getQualifiedName().contentEquals("java.util.function.UnaryOperator")) library.add(elements.getTypeElement("java.util.function.UnaryOperator"));
            if (library.contains(elements.getTypeElement("java.util.Iterator"))) {
                var each = elements.getTypeElement("java.lang.Iterable");
                if (units.stream().anyMatch(unit -> types.isSubtype(types.erasure(unit.symbol.asType()), types.erasure(each.asType())))) library.add(each);
            }
            if (library.isEmpty()) return false;
            var edits = new LinkedHashMap<Unit, List<Edit>>();
            for (var unit : units) {
                var list = edits.computeIfAbsent(unit, key -> new ArrayList<>());
                var chains = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Tree, Boolean>());
                new Reader(unit) {
                    /** Comparator.comparing(...).reversed(), which the twin has too. */
                    private boolean chain(ExpressionTree value) {
                        if (!(bare(value) instanceof MethodInvocationTree call) || !(call.getMethodSelect() instanceof MemberSelectTree select) || !(element(select) instanceof ExecutableElement target)) return false;
                        if (!target.getEnclosingElement().toString().equals("java.util.Comparator") || !MORE.get("java.util.Comparator").contains(" " + target.getSimpleName() + "(")) return false;
                        return isStatic(target) || chain(select.getExpression());
                    }

                    @Override public Void visitImport(ImportTree one, Void ignored) { return null; }

                    @Override public Void visitVariable(VariableTree variable, Void ignored) {
                        // Iterator<T> each = list.iterator(): that is an iterator of the library.
                        if (declared(element(variable).asType()) instanceof TypeElement type && type.getQualifiedName().contentEquals("java.util.Iterator") && variable.getInitializer() != null && bare(variable.getInitializer()) instanceof MethodInvocationTree call
                                && element(call.getMethodSelect()) instanceof ExecutableElement target && !ours(target) && !(call.getMethodSelect() instanceof MemberSelectTree on && owners.containsKey(declared(type(on.getExpression()))))) return scan(variable.getInitializer(), null);
                        return super.visitVariable(variable, ignored);
                    }

                    @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                        type(name, name.getName().toString());
                        return null;
                    }

                    @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
                        return type(select, "") ? null : super.visitMemberSelect(select, ignored);
                    }

                    private boolean type(Tree tree, String word) {
                        if (!(element(tree) instanceof TypeElement symbol) || !library.contains(symbol) || start(unit, tree) < 0 || !unit.text.startsWith(word, start(unit, tree))) return false;
                        var above = getCurrentPath().getParentPath().getLeaf();
                        // Comparator.naturalOrder(): the class of the library.
                        if (above instanceof MemberSelectTree && !chains.contains(above)) return true;
                        list.add(new Edit(start(unit, tree), end(unit, tree), packaged(units.getFirst(), TWIN + symbol.getSimpleName())));
                        return true;
                    }

                    private boolean ours(ExecutableElement target) { return target != null && owners.containsKey(target.getEnclosingElement()); }

                    /** A value of the library's type. */
                    private boolean foreign(ExpressionTree value) {
                        value = bare(value);
                        return value instanceof MethodInvocationTree call && element(call.getMethodSelect()) instanceof ExecutableElement target && !ours(target) && declared(target.getReturnType()) instanceof TypeElement gives && single(gives) != null
                                || value instanceof MemberSelectTree select && element(select) instanceof VariableElement field && !owners.containsKey(field.getEnclosingElement());
                    }

                    private void arguments(ExecutableElement target, List<? extends ExpressionTree> arguments) {
                        if (ours(target) || target != null && library.contains(target.getEnclosingElement()) && MORE.getOrDefault(target.getEnclosingElement().toString(), "").contains(" " + target.getSimpleName() + "(") || target != null && target.getEnclosingElement().getKind() != ElementKind.CLASS && target.getEnclosingElement().getKind() != ElementKind.INTERFACE) return;
                        for (var argument : arguments) {
                            var value = bare(argument);
                            if (value instanceof LambdaExpressionTree || value instanceof MemberReferenceTree || foreign(value) || !(declared(type(value)) instanceof TypeElement given) || !library.contains(given)) continue;
                            // list.add(function) keeps it; list.sort(function) calls it.
                            int index = Math.min(arguments.indexOf(argument), target.getParameters().size() - 1);
                            if (!(declared(target.getParameters().get(index).asType()) instanceof TypeElement wanted) || single(wanted) == null) continue;
                            var method = single(given);
                            if (value instanceof IdentifierTree || value instanceof MemberSelectTree) {
                                list.add(new Edit(end(unit, argument), end(unit, argument), "::" + method.getSimpleName()));
                                continue;
                            }
                            // ops.get(name): the same one each time that it is asked.
                            if (!Pattern.compile("[\\w$.]+\\.(get|getValue|getKey|getFirst|getLast|\\w+)\\([\\w$.\"]*\\)").matcher(text(unit, value)).matches()) throw refused(unit, argument, "give this function a variable of its own");
                            var names = method.getParameters().stream().map(one -> "rjcA" + start(unit, argument) + "_" + method.getParameters().indexOf(one)).toList();
                            var wants = ((ExecutableType) types.asMemberOf((DeclaredType) type(value), method)).getParameterTypes();
                            list.add(new Edit(start(unit, argument), start(unit, argument), "(" + java.util.stream.IntStream.range(0, names.size()).mapToObj(at -> name(wants.get(at)) + " " + names.get(at)).collect(Collectors.joining(", ")) + ") -> "));
                            list.add(new Edit(end(unit, argument), end(unit, argument), "." + method.getSimpleName() + "(" + String.join(", ", names) + ")"));
                        }
                    }

                    @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                        if (chain(call) && (chains.contains(call) || declared(type(call)) instanceof TypeElement gives && library.contains(gives) && stays(call))) {
                            // The chain is of the twin from its first call on.
                            chains.add(call.getMethodSelect());
                            chains.add(bare(((MemberSelectTree) call.getMethodSelect()).getExpression()));
                            return super.visitMethodInvocation(call, ignored);
                        }
                        if (element(call.getMethodSelect()) instanceof ExecutableElement target) arguments(target, call.getArguments());
                        if (element(call.getMethodSelect()) instanceof ExecutableElement target && !ours(target) && target.getSimpleName().contentEquals("iterator") && !(call.getMethodSelect() instanceof MemberSelectTree on && owners.containsKey(declared(type(on.getExpression())))) && declared(type(call)) instanceof TypeElement gives && library.contains(gives)
                                && !(getCurrentPath().getParentPath().getLeaf() instanceof VariableTree) && !(getCurrentPath().getParentPath().getLeaf() instanceof MemberSelectTree) && kept(call)) {
                            var select = (MemberSelectTree) call.getMethodSelect();
                            var on = types.erasure(type(select.getExpression()));
                            String kind = types.isSubtype(on, types.erasure(elements.getTypeElement("java.util.List").asType())) ? "ListIterator" : types.isSubtype(on, types.erasure(elements.getTypeElement("java.util.Set").asType())) ? "SetIterator" : null;
                            if (kind == null) throw refused(unit, call, "a method that gives an iterator has one of a List or a Set in native code, or a class of its own");
                            list.add(new Edit(start(unit, call), start(unit, call), "new " + packaged(units.getFirst(), TWIN + kind) + "<" + name(((DeclaredType) type(call)).getTypeArguments().getFirst()) + ">("));
                            list.add(new Edit(end(unit, select.getExpression()), end(unit, call), ")"));
                            return scan(select.getExpression(), null);
                        }
                        if (foreign(call) && kept(call)) return lambda(call);
                        return super.visitMethodInvocation(call, ignored);
                    }

                    @Override public Void visitNewClass(NewClassTree made, Void ignored) {
                        if (element(made) instanceof ExecutableElement target && made.getClassBody() == null) arguments(target, made.getArguments());
                        return super.visitNewClass(made, ignored);
                    }

                    /** Whether the program keeps what the library gives. */
                    private boolean kept(ExpressionTree value) {
                        if (!(declared(type(value)) instanceof TypeElement gives) || !library.contains(gives)) return false;
                        // f.andThen(g): the twin has the method.
                        if (((MethodInvocationTree) value).getMethodSelect() instanceof MemberSelectTree select && element(select) instanceof ExecutableElement target && !isStatic(target)) {
                            if (MORE.getOrDefault(gives.getQualifiedName().toString(), "").contains(" " + target.getSimpleName() + "(")) return false;
                            if (!foreign(select.getExpression())) return true;
                        }
                        return stays(value);
                    }

                    private boolean stays(ExpressionTree value) {
                        var above = getCurrentPath().getParentPath().getLeaf();
                        if (above instanceof MemberSelectTree) return false;
                        // new PriorityQueue<>(order): the library calls it.
                        if (above instanceof NewClassTree made && made.getArguments().contains(value) && !owners.containsKey(declared(type(made))) && type(made).toString().startsWith("java.util.")) return !(element(made) instanceof ExecutableElement maker) || !(declared(maker.getParameters().get(made.getArguments().indexOf(value)).asType()) instanceof TypeElement wanted) || single(wanted) == null;
                        if (!(above instanceof MethodInvocationTree call && element(call.getMethodSelect()) instanceof ExecutableElement target && !ours(target))) return true;
                        // map.put(key, function) keeps it; list.sort(function) calls it.
                        for (int index = 0; index < call.getArguments().size(); index++) {
                            if (call.getArguments().get(index) == value) return !(declared(target.getParameters().get(Math.min(index, target.getParameters().size() - 1)).asType()) instanceof TypeElement wanted) || single(wanted) == null;
                        }
                        return false;
                    }

                    private Void lambda(ExpressionTree value) {
                        var type = (DeclaredType) type(value);
                        var method = single(declared(type));
                        var given = (ExecutableType) types.asMemberOf(type, method);
                        var parameters = new ArrayList<String>();
                        var names = new ArrayList<String>();
                        for (var parameter : given.getParameterTypes()) {
                            names.add("rjcA" + start(unit, value) + "_" + names.size());
                            parameters.add(name(parameter) + " " + names.getLast());
                        }
                        list.add(new Edit(start(unit, value), start(unit, value), "((" + String.join(", ", parameters) + ") -> "));
                        list.add(new Edit(end(unit, value), end(unit, value), "." + method.getSimpleName() + "(" + String.join(", ", names) + "))"));
                        return null;
                    }
                }.read();
            }
            edits.forEach((unit, list) -> { if (!list.isEmpty()) change(unit, list); });
            for (var type : library) {
                BESIDE.getOrDefault(type.getQualifiedName().toString(), Map.of()).entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(more -> put(TWIN + more.getKey(),
                        new Source((units.getFirst().tree.getPackageName() == null ? "" : "package " + units.getFirst().tree.getPackageName() + "; ") + more.getValue() + "\n", List.of(type.getQualifiedName() + ":1", type.getQualifiedName() + ":1"))));
                if (type.getQualifiedName().contentEquals("java.util.Iterator")) {
                    String own = units.getFirst().tree.getPackageName() == null ? "" : "package " + units.getFirst().tree.getPackageName() + "; ";
                    put(TWIN + "Iterator", new Source(own + "public interface " + TWIN + "Iterator<E> { boolean hasNext(); E next(); default void remove() { throw new UnsupportedOperationException(\"remove\"); } }\n", List.of("java.util.Iterator:1", "java.util.Iterator:1")));
                    continue;
                }
                if (type.getQualifiedName().contentEquals("java.lang.Iterable")) {
                    String own = units.getFirst().tree.getPackageName() == null ? "" : "package " + units.getFirst().tree.getPackageName() + "; ";
                    put(TWIN + "Iterable", new Source(own + "public interface " + TWIN + "Iterable<T> { " + TWIN + "Iterator<T> iterator(); }\n", List.of("java.lang.Iterable:1", "java.lang.Iterable:1")));
                    continue;
                }
                var method = single(type);
                var given = (ExecutableType) types.asMemberOf((DeclaredType) type.asType(), method);
                var parameters = new ArrayList<String>();
                for (var parameter : given.getParameterTypes()) parameters.add(name(parameter) + " a" + parameters.size());
                String generics = type.getTypeParameters().isEmpty() ? "" : type.getTypeParameters().stream().map(one -> one.getSimpleName().toString()).collect(Collectors.joining(", ", "<", ">"));
                put(TWIN + type.getSimpleName(), new Source((units.getFirst().tree.getPackageName() == null ? "" : "package " + units.getFirst().tree.getPackageName() + "; ") + "public interface " + TWIN + type.getSimpleName() + generics + " { " + name(given.getReturnType()) + " " + method.getSimpleName() + "(" + String.join(", ", parameters) + "); "
                        + used(MORE.getOrDefault(type.getQualifiedName().toString(), "")) + " }\n", List.of(type.getQualifiedName() + ":1", type.getQualifiedName() + ":1")));
            }
            return true;
        }

        private String parameter(TypeMirror type, String name) { return name(type) + " " + name; }

        /** A method reference that is kept, as the lambda that it means. */
        private boolean references(Set<TypeElement> kept) {
            var edits = new LinkedHashMap<Unit, List<Edit>>();
            for (var unit : units) {
                new Reader(unit) {
                    @Override public Void visitMemberReference(MemberReferenceTree reference, Void ignored) {
                        if (!(type(reference) instanceof DeclaredType type) || !kept.contains(declared(type))) return super.visitMemberReference(reference, ignored);
                        var wanted = (ExecutableType) types.asMemberOf(type, single(declared(type)));
                        var target = (ExecutableElement) element(reference);
                        var parameters = new ArrayList<String>();
                        var names = new ArrayList<String>();
                        for (var parameter : wanted.getParameterTypes()) {
                            names.add("rjcA" + start(unit, reference) + "_" + names.size());
                            parameters.add(parameter(parameter, names.getLast()));
                        }
                        String on = text(unit, reference.getQualifierExpression());
                        var qualifier = element(reference.getQualifierExpression());
                        boolean typed = qualifier instanceof TypeElement || type(reference.getQualifierExpression()) instanceof ArrayType && qualifier == null || reference.getQualifierExpression() instanceof ParameterizedTypeTree;
                        String call;
                        if (reference.getMode() == MemberReferenceTree.ReferenceMode.NEW) {
                            call = type(reference.getQualifierExpression()) instanceof ArrayType array ? "new " + name(array.getComponentType()) + "[" + names.getFirst() + "]"
                                    : "new " + on + (reference.getQualifierExpression() instanceof ParameterizedTypeTree || ((TypeElement) qualifier).getTypeParameters().isEmpty() ? "" : "<>") + "(" + String.join(", ", names) + ")";
                        } else if (!typed) {
                            if (!(bare(reference.getQualifierExpression()) instanceof IdentifierTree) && !(qualifier instanceof VariableElement field && isStatic(field))) {
                                throw refused(unit, reference, "native code keeps this function: give the value before :: a variable of its own");
                            }
                            call = on + "." + target.getSimpleName() + "(" + String.join(", ", names) + ")";
                        } else if (isStatic(target)) call = on + "." + target.getSimpleName() + "(" + String.join(", ", names) + ")";
                        else call = names.getFirst() + "." + target.getSimpleName() + "(" + String.join(", ", names.subList(1, names.size())) + ")";
                        edits.computeIfAbsent(unit, key -> new ArrayList<>()).add(new Edit(start(unit, reference), end(unit, reference), "(" + String.join(", ", parameters) + ") -> " + call));
                        return null;
                    }
                }.read();
            }
            edits.forEach(this::change);
            return !edits.isEmpty();
        }

        /** The lambda that a class without a name is when it has nothing but the one method of its interface; null for others. */
        private String asLambda(Unit unit, NewClassTree made, TreePath path) {
            var body = made.getClassBody();
            var members = body.getMembers().stream().filter(member -> !(member instanceof MethodTree method && method.getName().contentEquals("<init>"))).toList();
            var above = types.directSupertypes(trees.getTypeMirror(path)).stream().map(OpenTypes.Round::declared).filter(type -> type != null && type.getKind() == ElementKind.INTERFACE).toList();
            if (members.size() != 1 || !(members.getFirst() instanceof MethodTree method) || above.size() != 1 || single(above.getFirst()) == null || !method.getTypeParameters().isEmpty()
                    || !single(above.getFirst()).getSimpleName().equals(method.getName())) return null;
            boolean[] itself = {false};
            var inner = (TypeElement) trees.getElement(new TreePath(path, body));
            new TreePathScanner<Void, Void>() {
                @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                    var symbol = trees.getElement(getCurrentPath());
                    itself[0] |= name.getName().contentEquals("this") || name.getName().contentEquals("super")
                            || symbol != null && (symbol.getKind() == ElementKind.METHOD || symbol.getKind() == ElementKind.FIELD) && !isStatic(symbol) && elements.getAllMembers(inner).contains(symbol);
                    return null;
                }
            }.scan(new TreePath(new TreePath(path, body), method), null);
            if (itself[0]) return null;
            return "(" + method.getParameters().stream().map(one -> text(unit, one)).collect(Collectors.joining(", ")) + ") -> " + text(unit, method.getBody());
        }

        /** Lambdas that are kept and classes without a name, each as a class of its own. */
        private boolean functions(Set<TypeElement> kept) {
            var edits = new LinkedHashMap<Unit, List<Edit>>();
            var made = new LinkedHashMap<String, Source>();
            for (var unit : units) {
                new Reader(unit) {
                    @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Void ignored) {
                        if (!(type(lambda) instanceof DeclaredType type) || !kept.contains(declared(type))) return super.visitLambdaExpression(lambda, ignored);
                        var method = single(declared(type));
                        var around = new Around(unit, lambda);
                        around.type(type);
                        around.find();
                        var wanted = (ExecutableType) types.asMemberOf(type, method);
                        for (var parameter : wanted.getParameterTypes()) around.type(parameter);
                        String simple = fresh(unit, "");
                        var parameters = new ArrayList<String>();
                        for (int index = 0; index < lambda.getParameters().size(); index++) {
                            var one = lambda.getParameters().get(index);
                            parameters.add(parameter(wanted.getParameterTypes().get(index), one.getName().isEmpty() ? "rjcNone" + index : one.getName().toString()));
                        }
                        var writer = begin(simple, around, type, lambda);
                        writer.put("public " + name(wanted.getReturnType()) + " " + method.getSimpleName() + "(" + String.join(", ", parameters) + ") ", place(unit, start(unit, lambda)));
                        boolean value = lambda.getBody() instanceof ExpressionTree;
                        if (value) writer.put("{ " + (wanted.getReturnType().getKind() == TypeKind.VOID ? "" : "return "), place(unit, start(unit, lambda)));
                        writer.copy(unit, start(unit, lambda.getBody()), end(unit, lambda.getBody()), around.edits);
                        writer.put((value ? "; }" : "") + " }\n", place(unit, start(unit, lambda)));
                        finish(simple, around, writer, lambda, List.of());
                        return null;
                    }

                    private Writer begin(String simple, Around around, DeclaredType above, Tree at) {
                        var writer = new Writer();
                        writer.put(head(unit) + "public final class " + simple + around.generics(true) + (declared(above).getKind() == ElementKind.INTERFACE ? " implements " : " extends ") + name(above) + " { " + around.fields()
                                + (around.fields().isEmpty() ? "" : "public " + simple + "(" + String.join(", ", around.parameters()) + ") { " + around.stored() + "} "), place(unit, start(unit, at)));
                        return writer;
                    }

                    private void finish(String simple, Around around, Writer writer, Tree at, List<String> given) {
                        var arguments = new ArrayList<>(given);
                        arguments.addAll(around.arguments());
                        String lines = text(unit, at).replaceAll("[^\\n]", "");
                        edits.computeIfAbsent(unit, key -> new ArrayList<>()).add(new Edit(start(unit, at), end(unit, at), "new " + packaged(unit, simple) + around.generics(false) + "(" + String.join(", ", arguments) + ")" + lines));
                        open(around.members, edits);
                        made.put(simple, writer.source());
                    }

                    @Override public Void visitVariable(VariableTree variable, Void ignored) {
                        // The body of an enum constant is JavaForms' work.
                        return element(variable) instanceof Element symbol && symbol.getKind() == ElementKind.ENUM_CONSTANT ? null : super.visitVariable(variable, ignored);
                    }

                    @Override public Void visitNewClass(NewClassTree one, Void ignored) {
                        if (one.getClassBody() == null) return super.visitNewClass(one, ignored);
                        String lambda = asLambda(unit, one, getCurrentPath());
                        if (lambda != null) {
                            edits.computeIfAbsent(unit, key -> new ArrayList<>()).add(new Edit(start(unit, one), end(unit, one), lambda));
                            return null;
                        }
                        var body = one.getClassBody();
                        var symbol = (TypeElement) trees.getElement(new TreePath(getCurrentPath(), body));
                        var above = types.directSupertypes(symbol.asType()).stream().filter(type -> !type.toString().equals("java.lang.Object")).map(type -> (DeclaredType) type).findFirst().orElse(null);
                        if (above == null) throw refused(unit, one, "a class without a name that extends nothing has no type outside of this place");
                        if (one.getEnclosingExpression() != null) throw refused(unit, one, "a class without a name of an inner class of another object has no native form");
                        var around = new Around(unit, one);
                        around.type(above);
                        // Only the body is read there: the arguments are written here.
                        around.scan(new TreePath(getCurrentPath(), body), null);
                        if (around.outer) {
                            if (nativeObject(unit.symbol)) throw refused(unit, one, "a class without a name reads the native object around it: give the value to a variable first");
                            around.type(unit.symbol.asType());
                        }
                        String simple = fresh(unit, "");
                        var constructor = element(one) instanceof ExecutableElement target ? target.getParameters().stream().map(Element::asType).toList() : List.<TypeMirror>of();
                        var inside = new ArrayList<>(around.edits);
                        int from = brace(unit, body);
                        var values = new StringBuilder();
                        for (var member : body.getMembers()) {
                            if (end(unit, member) < 0) continue;
                            if (member instanceof VariableTree field) {
                                if (around.variables.keySet().stream().anyMatch(variable -> variable.getSimpleName().equals(field.getName()))) throw refused(unit, field, "this field has the name of a variable that the class reads around it: give it another name");
                                if (field.getInitializer() == null || field.getModifiers().getFlags().contains(Modifier.STATIC)) continue;
                                int first = start(unit, field.getInitializer()), last = end(unit, field.getInitializer());
                                String value = write(unit, first, last, around.edits);
                                if (field.getInitializer() instanceof NewArrayTree array && array.getType() == null) value = "new " + text(unit, field.getType()) + value;
                                values.append(field.getName()).append(" = ").append(value.replaceAll("//[^\\n]*", "").replace('\n', ' ')).append("; ");
                                inside.add(new Edit(unit.text.lastIndexOf('=', first), last, unit.text.substring(first, last).replaceAll("[^\\n]", "")));
                            } else if (member instanceof BlockTree block) {
                                values.append(write(unit, start(unit, block), end(unit, block), around.edits)).append(' ');
                                inside.add(new Edit(start(unit, block), end(unit, block), text(unit, block).replaceAll("[^\\n]", "")));
                            }
                        }
                        var parameters = new ArrayList<String>();
                        var names = new ArrayList<String>();
                        for (var type : constructor) {
                            names.add("rjcUp_" + names.size());
                            parameters.add(name(type) + " " + names.getLast());
                        }
                        parameters.addAll(around.parameters());
                        var writer = new Writer();
                        writer.put(head(unit) + "public final class " + simple + around.generics(true) + (declared(above).getKind() == ElementKind.INTERFACE ? " implements " : " extends ") + name(above) + " { " + around.fields()
                                + "public " + simple + "(" + String.join(", ", parameters) + ") { " + (names.isEmpty() ? "" : "super(" + String.join(", ", names) + "); ") + around.stored() + values + "} ", place(unit, start(unit, one)));
                        writer.copy(unit, from + 1, end(unit, body), inside);
                        writer.put("\n", place(unit, start(unit, one)));
                        if (!one.getArguments().isEmpty() && one.getArguments().stream().anyMatch(argument -> argument.toString().contains("->") || argument.toString().contains("new "))) {
                            for (var argument : one.getArguments()) if (bare(argument) instanceof LambdaExpressionTree) throw refused(unit, argument, "give this function a variable of its own");
                        }
                        finish(simple, around, writer, one, one.getArguments().stream().map(argument -> text(unit, argument)).toList());
                        return null;
                    }
                }.read();
            }
            if (edits.isEmpty()) return false;
            edits.forEach(this::change);
            made.forEach(this::put);
            return true;
        }

        // ---- Generic classes ----

        private record Copy(TypeElement type, List<String> names, List<TypeMirror> arguments) {
            @Override public boolean equals(Object other) { return other instanceof Copy copy && copy.type.equals(type) && copy.names.equals(names); }
            @Override public int hashCode() { return type.hashCode() * 31 + names.hashCode(); }
        }

        private final Set<TypeElement> generic = new LinkedHashSet<>();
        private final Set<ExecutableElement> methods = new HashSet<>();
        /** The classes that the program uses, in the order it names them. */
        private final Map<Copy, Integer> copies = new LinkedHashMap<>();
        /** The type arguments of generic methods, by name and number of parameters. */
        private final Map<String, Map<List<String>, List<TypeMirror>>> calls = new LinkedHashMap<>();
        private final List<List<String>> lists = new ArrayList<>();

        boolean generics() {
            var implemented = new HashSet<Element>();
            for (var unit : units) for (var above : types.directSupertypes(unit.symbol.asType())) if (declared(above) != null) implemented.add(declared(above));
            for (var unit : units) if (!unit.symbol.getTypeParameters().isEmpty() && !jvm(unit.type.getModifiers()) && (single(unit.symbol) == null || implemented.contains(unit.symbol) || unit.symbol.getSimpleName().toString().startsWith(TWIN))) generic.add(unit.symbol);
            // Generic methods that name a generic class, stand in a class with objects, or call such a method.
            var found = new LinkedHashMap<ExecutableElement, MethodTree>();
            for (var unit : units) for (var member : unit.type.getMembers()) {
                if (member instanceof MethodTree method && !method.getTypeParameters().isEmpty() && !jvm(method.getModifiers()) && !jvm(unit.type.getModifiers()) && trees.getElement(TreePath.getPath(unit.tree, method)) instanceof ExecutableElement symbol) found.put(symbol, method);
            }
            for (int before = -1; before < methods.size(); ) {
                before = methods.size();
                found.forEach((symbol, method) -> {
                    var unit = owners.get(symbol.getEnclosingElement());
                    boolean[] needs = {!isStatic(symbol) || generic.contains(symbol.getEnclosingElement())};
                    new Reader(unit) {
                        @Override public Void visitIdentifier(IdentifierTree name, Void ignored) { needs[0] |= generic.contains(element(name)) || methods.contains(element(name)); return null; }
                        @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) { needs[0] |= generic.contains(element(select)) || methods.contains(element(select)); return super.visitMemberSelect(select, ignored); }
                    }.read(method);
                    if (needs[0]) methods.add(symbol);
                });
            }
            if (generic.isEmpty() && methods.isEmpty()) return false;
            Map<String, Source> written;
            for (int before = -1; ; ) {
                written = new LinkedHashMap<>();
                before = size();
                for (var unit : units) {
                    if (!generic.contains(unit.symbol)) written.put(unit.key, copy(unit, null, false));
                    else if (statics(unit)) written.put("s" + units.indexOf(unit) + "/" + unit.symbol.getSimpleName() + "_rjcS.java", copy(unit, null, true));
                }
                for (var one : List.copyOf(copies.keySet())) {
                    var unit = owners.get(one.type);
                    written.put("c" + copies.get(one) + "/" + one.type.getSimpleName() + "_rjc" + copies.get(one) + ".java", copy(unit, one, false));
                    below(one);
                }
                if (size() > MOST) throw new UnsupportedJava(place(units.getFirst(), 0) + ": the generic types of this program lead to more than " + MOST + " classes");
                if (size() == before) break;
            }
            sources.clear();
            // The first source is the one that the program is named after.
            written.entrySet().stream().sorted(Comparator.comparing(entry -> entry.getKey().matches("[sc]\\d+/.*"))).forEach(entry -> sources.put(entry.getKey(), entry.getValue()));
            return true;
        }

        private int size() { return copies.size() + calls.values().stream().mapToInt(Map::size).sum(); }
        private static boolean statics(Unit unit) { return unit.type.getMembers().stream().anyMatch(Round::staticMember); }

        private static boolean staticMember(Tree member) {
            return member instanceof MethodTree method && method.getModifiers().getFlags().contains(Modifier.STATIC) || member instanceof BlockTree block && block.isStatic()
                    || member instanceof VariableTree field && field.getModifiers().getFlags().contains(Modifier.STATIC);
        }

        private int number(List<String> names) {
            int at = lists.indexOf(names);
            if (at < 0) {
                at = lists.size();
                lists.add(names);
            }
            return at;
        }

        /** The classes below a sealed interface: a switch over it names each. */
        private void below(Copy copy) {
            if (!copy.type.getModifiers().contains(Modifier.SEALED)) return;
            for (var unit : units) {
                if (!generic.contains(unit.symbol)) continue;
                var environment = under(unit.symbol, copy);
                if (environment != null && environment.size() == unit.symbol.getTypeParameters().size()) demand(unit.symbol, unit.symbol.getTypeParameters().stream().map(environment::get).toList());
            }
        }

        /** The type arguments with which a class is below a copy; null when it is not. */
        private Map<Element, TypeMirror> under(TypeElement type, Copy copy) {
            for (var above : types.directSupertypes(type.asType())) {
                if (!copy.type.equals(declared(above))) continue;
                var found = new HashMap<Element, TypeMirror>();
                boolean fits = true;
                for (int index = 0; index < copy.arguments.size(); index++) fits &= unify(((DeclaredType) above).getTypeArguments().get(index), copy.arguments.get(index), found);
                return fits ? found : null;
            }
            return null;
        }

        private boolean unify(TypeMirror open, TypeMirror closed, Map<Element, TypeMirror> found) {
            if (closed == null) return true;
            if (closed instanceof WildcardType wild) closed = bound(wild);
            if (open instanceof WildcardType wild) open = bound(wild);
            if (open instanceof TypeVariable variable) {
                if (closed.getKind() == TypeKind.NULL) return true;
                if (closed.getKind().isPrimitive()) closed = types.boxedClass((javax.lang.model.type.PrimitiveType) closed).asType();
                var before = found.putIfAbsent(variable.asElement(), closed);
                return before == null || types.isSameType(before, closed) || before instanceof TypeVariable;
            }
            if (open instanceof ArrayType one && closed instanceof ArrayType other) return unify(one.getComponentType(), other.getComponentType(), found);
            if (open instanceof DeclaredType one && closed instanceof DeclaredType other) {
                if (!declared(one).equals(declared(other))) {
                    for (var above : types.directSupertypes(other)) if (types.isSubtype(types.erasure(above), types.erasure(one))) return unify(one, above, found);
                    return false;
                }
                boolean fits = true;
                for (int index = 0; index < Math.min(one.getTypeArguments().size(), other.getTypeArguments().size()); index++) fits &= unify(one.getTypeArguments().get(index), other.getTypeArguments().get(index), found);
                return fits;
            }
            return types.isSameType(open, closed);
        }

        private TypeMirror closed(TypeMirror type, Map<Element, TypeMirror> environment) {
            return switch (type) {
                case ArrayType array -> types.getArrayType(closed(array.getComponentType(), environment));
                case WildcardType wild -> closed(bound(wild), environment);
                case TypeVariable variable when environment.containsKey(variable.asElement()) -> environment.get(variable.asElement());
                case TypeVariable variable when variable.toString().startsWith("capture") -> closed(variable.getLowerBound().getKind() != TypeKind.NULL ? variable.getLowerBound() : variable.getUpperBound(), environment);
                case DeclaredType one when !one.getTypeArguments().isEmpty() -> types.getDeclaredType(declared(one), one.getTypeArguments().stream().map(argument -> closed(argument, environment)).toArray(TypeMirror[]::new));
                default -> type;
            };
        }

        private String demand(TypeElement type, List<TypeMirror> arguments) {
            var copy = new Copy(type, arguments.stream().map(TypeMirror::toString).toList(), arguments);
            Integer known = copies.get(copy);
            if (known == null) copies.put(copy, known = copies.size());
            return packaged(owners.get(type), type.getSimpleName() + "_rjc" + known);
        }

        /** A closed type as text, with the class that stands for a generic one. */
        private String shown(TypeMirror type) {
            return switch (type) {
                case ArrayType array -> shown(array.getComponentType()) + "[]";
                case DeclaredType one when generic.contains(declared(one)) -> demand(declared(one), one.getTypeArguments().stream().map(argument -> (TypeMirror) argument).toList());
                case DeclaredType one -> declared(one).getQualifiedName() + (one.getTypeArguments().isEmpty() ? "" : one.getTypeArguments().stream().map(this::shown).collect(Collectors.joining(", ", "<", ">")));
                default -> name(type);
            };
        }

        private String key(ExecutableElement method) { return method.getSimpleName() + "/" + method.getTypeParameters().size(); }

        /** One class of the result. given: the type arguments; statics: only the static members of a generic class. */
        private Source copy(Unit unit, Copy given, boolean statics) {
            var environment = new HashMap<Element, TypeMirror>();
            if (given != null) for (int index = 0; index < given.arguments.size(); index++) environment.put(unit.symbol.getTypeParameters().get(index), given.arguments.get(index));
            var edits = new ArrayList<Edit>();
            boolean own = generic.contains(unit.symbol);
            String simple = unit.symbol.getSimpleName() + (statics ? "_rjcS" : given != null ? "_rjc" + copies.get(given) : "");
            if (own) {
                int after = Math.max(start(unit, unit.type), end(unit, unit.type.getModifiers()));
                var name = Pattern.compile("\\b(record|interface|class)\\s+" + Pattern.quote(unit.symbol.getSimpleName().toString()) + "\\s*").matcher(unit.text);
                if (!name.find(after == start(unit, unit.type) ? after : after - 1)) throw refused(unit, unit.type, "native code did not find the name of this class");
                int close = code(unit, end(unit, unit.type.getTypeParameters().getLast()), '>') + 1;
                if (statics) {
                    int from = Pattern.compile("\\b(sealed|non-sealed|abstract|final)\\s").matcher(unit.text.substring(start(unit, unit.type), name.start())).find() ? start(unit, unit.type) : name.start();
                    edits.add(new Edit(from, brace(unit, unit.type), (from == start(unit, unit.type) ? "public " : "") + "final class " + simple + " "));
                } else {
                    edits.add(new Edit(name.start(), close, name.group(1) + " " + simple));
                    if (unit.symbol.getModifiers().contains(Modifier.SEALED)) {
                        var below = new LinkedHashSet<String>();
                        for (var other : units) {
                            var with = under(other.symbol, given);
                            if (with == null) continue;
                            if (!generic.contains(other.symbol)) below.add(other.symbol.getQualifiedName().toString());
                            else for (var one : copies.keySet()) {
                                if (one.type.equals(other.symbol) && with.entrySet().stream().allMatch(entry -> types.isSameType(entry.getValue(), one.arguments.get(other.symbol.getTypeParameters().indexOf(entry.getKey()))))) below.add(shown(types.getDeclaredType(one.type, one.arguments.toArray(TypeMirror[]::new))));
                            }
                        }
                        int body = brace(unit, unit.type), from = unit.type.getPermitsClause().isEmpty() ? body : unit.text.lastIndexOf("permits", start(unit, unit.type.getPermitsClause().getFirst()));
                        edits.add(new Edit(from, body, below.isEmpty() ? "" : " permits " + String.join(", ", below) + " "));
                        if (below.isEmpty()) {
                            var word = Pattern.compile("\\bsealed\\b").matcher(unit.text);
                            if (word.find(start(unit, unit.type))) edits.add(new Edit(word.start(), word.end(), ""));
                        }
                    }
                }
            }
            for (var member : unit.type.getMembers()) {
                if (end(unit, member) < 0) continue;
                int from = start(unit, member), to = end(unit, member);
                if (own && (statics != staticMember(member)) && !(unit.type.getKind() == Tree.Kind.RECORD && member instanceof VariableTree)) {
                    if (from > brace(unit, unit.type)) edits.add(new Edit(from, to, unit.text.substring(from, to).replaceAll("[^\\n]", "")));
                    continue;
                }
                if (statics && !staticMember(member)) continue;
                var symbol = trees.getElement(TreePath.getPath(unit.tree, member));
                if (member instanceof MethodTree method && methods.contains(symbol)) {
                    var writer = new StringBuilder();
                    for (var arguments : List.copyOf(calls.getOrDefault(key((ExecutableElement) symbol), Map.of()).values())) {
                        var inner = new HashMap<>(environment);
                        for (int index = 0; index < arguments.size(); index++) inner.put(((ExecutableElement) symbol).getTypeParameters().get(index), arguments.get(index));
                        var changes = new ArrayList<Edit>();
                        int open = unit.text.lastIndexOf('<', start(unit, method.getTypeParameters().getFirst()));
                        changes.add(new Edit(open, code(unit, end(unit, method.getTypeParameters().getLast()), '>') + 1, ""));
                        var name = Pattern.compile("\\b" + Pattern.quote(method.getName().toString()) + "\\s*\\(").matcher(unit.text);
                        if (!name.find(end(unit, method.getReturnType()))) throw refused(unit, method, "native code did not find the name of this method");
                        changes.add(new Edit(name.start(), name.start() + method.getName().length(), method.getName() + "_rjc" + number(arguments.stream().map(TypeMirror::toString).toList())));
                        body(unit, method, inner, own, changes);
                        writer.append(write(unit, from, to, changes)).append(' ');
                    }
                    // Lines of the copies after the first count on: the method is one place for them.
                    edits.add(new Edit(from, to, writer.toString()));
                } else body(unit, member, environment, own, edits);
                if (own && member instanceof MethodTree method && method.getName().contentEquals("<init>")) {
                    var name = Pattern.compile("\\b" + Pattern.quote(unit.symbol.getSimpleName().toString()) + "(?![\\w$])").matcher(unit.text);
                    if (name.find(Math.max(from, end(unit, method.getModifiers()))) && name.start() < to) edits.add(new Edit(name.start(), name.end(), simple));
                }
            }
            if (!statics) for (Tree part : headers(unit.type)) body(unit, part, environment, own, edits);
            var writer = new Writer();
            writer.copy(unit, 0, unit.text.length(), edits);
            return writer.source();
        }

        private static List<Tree> headers(ClassTree type) {
            var all = new ArrayList<Tree>(type.getImplementsClause());
            if (type.getExtendsClause() != null) all.add(type.getExtendsClause());
            return all;
        }

        /** The changes in a member: types with their arguments, and the names of the methods made for them. */
        private void body(Unit unit, Tree member, Map<Element, TypeMirror> environment, boolean open, List<Edit> edits) {
            new Reader(unit) {
                private void put(Tree tree, TypeMirror type) {
                    var real = closed(type, environment);
                    if (free(real)) throw refused(unit, tree, "native code needs the type argument here: write it, as in Box<String>");
                    edits.add(new Edit(start(unit, tree), end(unit, tree), shown(real)));
                }

                private boolean free(TypeMirror type) {
                    return type instanceof TypeVariable variable && !(variable.asElement().getEnclosingElement() instanceof ExecutableElement method && !methods.contains(method) || variable.asElement().getEnclosingElement() instanceof TypeElement of && !generic.contains(of) && owners.containsKey(of)) || type instanceof ArrayType array && free(array.getComponentType())
                            || type instanceof DeclaredType one && (one.getTypeArguments().stream().anyMatch(this::free) || generic.contains(declared(one)) && one.getTypeArguments().isEmpty());
                }

                private boolean concerns(TypeMirror type) {
                    return switch (type) {
                        case ArrayType array -> concerns(array.getComponentType());
                        case WildcardType wild -> concerns(bound(wild));
                        case TypeVariable variable -> environment.containsKey(variable.asElement());
                        case DeclaredType one -> generic.contains(declared(one)) || one.getTypeArguments().stream().anyMatch(this::concerns);
                        case null, default -> false;
                    };
                }

                private boolean word(Tree tree) {
                    int at = start(unit, tree);
                    if (at < 0 || end(unit, tree) < 0) return false;
                    String text = unit.text.substring(at, end(unit, tree));
                    // The type of var has the place of the word.
                    return !text.equals("var") && !text.isEmpty() && (Character.isJavaIdentifierStart(text.charAt(0)));
                }

                /** The type arguments that a test leaves open are those of the value. */
                private TypeMirror tested(Tree tree, TypeMirror type) {
                    if (!(type instanceof DeclaredType one) || !generic.contains(declared(one)) || !one.getTypeArguments().isEmpty() && one.getTypeArguments().stream().noneMatch(argument -> argument instanceof WildcardType)) return type;
                    TypeMirror from = null;
                    for (var path = getCurrentPath(); path != null; path = path.getParentPath()) {
                        if (path.getLeaf() instanceof com.sun.source.tree.InstanceOfTree test) from = type(test.getExpression());
                        if (path.getLeaf() instanceof com.sun.source.tree.TypeCastTree cast) from = type(cast.getExpression());
                        if (path.getLeaf() instanceof com.sun.source.tree.SwitchTree choice) from = type(choice.getExpression());
                        if (path.getLeaf() instanceof com.sun.source.tree.SwitchExpressionTree choice) from = type(choice.getExpression());
                        if (from != null || path.getLeaf() == member) break;
                    }
                    var found = new HashMap<Element, TypeMirror>();
                    if (declared(from) != null) {
                        if (declared(from).equals(declared(one))) return from;
                        for (var above = declared(one).asType(); above != null; ) {
                            TypeMirror next = null;
                            for (var each : types.directSupertypes(above)) if (types.isSubtype(types.erasure(each), types.erasure(from))) next = each;
                            if (next == null || next.toString().equals("java.lang.Object")) break;
                            if (declared(next).equals(declared(from))) {
                                unify(next, closed(from, environment), found);
                                break;
                            }
                            above = next;
                        }
                        if (found.size() == declared(one).getTypeParameters().size()) return types.getDeclaredType(declared(one), declared(one).getTypeParameters().stream().map(found::get).toArray(TypeMirror[]::new));
                    }
                    // equals(Object other): another list of type arguments is another class.
                    if (declared(one).equals(unit.symbol) && !environment.isEmpty()) return unit.symbol.asType();
                    return type;
                }

                @Override public Void visitVariable(VariableTree variable, Void ignored) {
                    // The type that javac found for var, or for the parameter of a lambda, has no text.
                    int from = variable.getType() == null ? -1 : start(unit, variable.getType()), to = variable.getType() == null ? -1 : end(unit, variable.getType());
                    boolean written = from >= 0 && to > from && !variable.getName().isEmpty() && Pattern.compile("\\s*(\\.\\.\\.)?\\s*" + variable.getName() + "\\b.*", Pattern.DOTALL).matcher(unit.text.substring(to)).matches() && !unit.text.substring(from, to).equals("var");
                    if (written || variable.getName().isEmpty()) return super.visitVariable(variable, ignored);
                    return scan(variable.getInitializer(), null);
                }

                @Override public Void visitParameterizedType(ParameterizedTypeTree one, Void ignored) {
                    var type = tested(one, type(one));
                    if (!word(one) || !concerns(type)) return super.visitParameterizedType(one, ignored);
                    put(one, type);
                    return null;
                }

                @Override public Void visitDeconstructionPattern(DeconstructionPatternTree pattern, Void ignored) {
                    var type = type(pattern.getDeconstructor());
                    if (concerns(type)) {
                        put(pattern.getDeconstructor(), tested(pattern.getDeconstructor(), type));
                        pattern.getNestedPatterns().forEach(nested -> scan(nested, null));
                        return null;
                    }
                    return super.visitDeconstructionPattern(pattern, ignored);
                }

                @Override public Void visitTypeCast(com.sun.source.tree.TypeCastTree cast, Void ignored) {
                    // (T[]) new Object[n], (Node<K>[]) new Node[n]: Java's only way to make such an array.
                    if (bare(cast.getExpression()) instanceof NewArrayTree made && array(made, type(cast), start(unit, cast))) return null;
                    return super.visitTypeCast(cast, ignored);
                }

                @Override public Void visitNewArray(NewArrayTree made, Void ignored) {
                    var above = getCurrentPath().getParentPath().getLeaf();
                    var wanted = above instanceof VariableTree variable ? element(variable) instanceof Element symbol ? symbol.asType() : null : above instanceof AssignmentTree write ? type(write.getVariable()) : null;
                    if (made.getType() != null && wanted != null && array(made, wanted, start(unit, made))) return null;
                    return super.visitNewArray(made, ignored);
                }

                private boolean array(NewArrayTree made, TypeMirror wanted, int from) {
                    if (!(wanted instanceof ArrayType array) || made.getType() == null || made.getInitializers() != null || !concerns(array.getComponentType())) return false;
                    var real = closed(array.getComponentType(), environment);
                    if (free(real) || real instanceof ArrayType) return false;
                    String open = real instanceof DeclaredType one && !one.getTypeArguments().isEmpty() && !generic.contains(declared(one)) ? "(" + shown(real) + "[]) new " + types.erasure(real) : "new " + shown(real);
                    edits.add(new Edit(from, end(unit, made.getType()), open));
                    made.getDimensions().forEach(size -> scan(size, null));
                    return true;
                }

                @Override public Void visitNewClass(NewClassTree made, Void ignored) {
                    var type = type(made);
                    if (declared(type) != null && declared(type).getSimpleName().isEmpty()) type = null;
                    if (type == null || !concerns(type)) return super.visitNewClass(made, ignored);
                    put(made.getIdentifier(), type);
                    made.getArguments().forEach(argument -> scan(argument, null));
                    return null;
                }

                @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                    if (!word(name)) return null;
                    var symbol = element(name);
                    if (symbol instanceof TypeParameterElement) put(name, symbol.asType());
                    else if (symbol instanceof TypeElement type && generic.contains(type)) named(name, type);
                    else if (symbol != null && isStatic(symbol) && generic.contains(symbol.getEnclosingElement()) && !(member instanceof ClassTree)) {
                        edits.add(new Edit(start(unit, name), start(unit, name), statics((TypeElement) symbol.getEnclosingElement()) + "."));
                    }
                    return null;
                }

                private String statics(TypeElement type) { return packaged(owners.get(type), type.getSimpleName() + "_rjcS"); }

                private void named(Tree name, TypeElement type) {
                    var above = getCurrentPath().getParentPath().getLeaf();
                    if (above instanceof MemberSelectTree select) {
                        if (element(select) instanceof Element of && isStatic(of)) edits.add(new Edit(start(unit, name), end(unit, name), statics(type)));
                    } else if (above instanceof MemberReferenceTree reference) {
                        if (reference.getMode() == MemberReferenceTree.ReferenceMode.NEW && type(reference) instanceof DeclaredType function && single(declared(function)) != null) {
                            put(name, ((ExecutableType) types.asMemberOf(function, single(declared(function)))).getReturnType() instanceof TypeMirror gives && type.equals(declared(gives)) ? gives : type(name));
                        } else if (element(reference) instanceof Element of && isStatic(of)) edits.add(new Edit(start(unit, name), end(unit, name), statics(type)));
                        else throw refused(unit, name, "native code needs the type argument here: write a lambda");
                    } else put(name, tested(name, types.erasure(type.asType())));
                }

                @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
                    if (element(select) instanceof TypeElement type && generic.contains(type)) {
                        named(select, type);
                        return null;
                    }
                    return super.visitMemberSelect(select, ignored);
                }

                @Override public Void visitMemberReference(MemberReferenceTree reference, Void ignored) {
                    if (methods.contains(element(reference))) throw refused(unit, reference, "a generic method of a generic class has a lambda here in native code");
                    return super.visitMemberReference(reference, ignored);
                }

                @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                    if (!(element(call.getMethodSelect()) instanceof ExecutableElement target) || !methods.contains(target)) return super.visitMethodInvocation(call, ignored);
                    var found = new HashMap<Element, TypeMirror>();
                    if (!call.getTypeArguments().isEmpty()) {
                        for (int index = 0; index < call.getTypeArguments().size(); index++) found.put(target.getTypeParameters().get(index), type(call.getTypeArguments().get(index)));
                    } else {
                        var given = (ExecutableType) type(call.getMethodSelect());
                        var declared = (ExecutableType) target.asType();
                        for (int index = 0; index < declared.getParameterTypes().size(); index++) unify(declared.getParameterTypes().get(index), given.getParameterTypes().get(index), found);
                        unify(declared.getReturnType(), given.getReturnType(), found);
                        // Java 22's compiler leaves its own variables in the type of a method whose argument is a call with a lambda.
                        for (int index = -1; index < Math.min(declared.getParameterTypes().size(), call.getArguments().size()); index++) {
                            found.values().removeIf(one -> free(closed(one, environment)));
                            var seen = type(index < 0 ? call : call.getArguments().get(index));
                            if (seen != null) unify(index < 0 ? declared.getReturnType() : declared.getParameterTypes().get(index), seen, found);
                        }
                    }
                    var arguments = new ArrayList<TypeMirror>();
                    for (var parameter : target.getTypeParameters()) {
                        if (!found.containsKey(parameter)) throw refused(unit, call, "native code needs the type argument here: write it, as in Box.<String>of()");
                        arguments.add(closed(found.get(parameter), environment));
                        if (free(arguments.getLast())) throw refused(unit, call, "native code needs the type argument here: write it, as in Box.<String>of()");
                    }
                    var names = arguments.stream().map(TypeMirror::toString).toList();
                    calls.computeIfAbsent(key(target), key -> new LinkedHashMap<>()).putIfAbsent(names, arguments);
                    String name = target.getSimpleName() + "_rjc" + number(names);
                    var select = call.getMethodSelect();
                    int to = end(unit, select), from = to - target.getSimpleName().length();
                    if (select instanceof MemberSelectTree on) {
                        // Box.<String>of(): the type argument is in the name.
                        edits.add(new Edit(end(unit, on.getExpression()), to, "." + name));
                        scan(on, null);
                    } else edits.add(new Edit(from, to, (isStatic(target) && generic.contains(target.getEnclosingElement()) ? statics((TypeElement) target.getEnclosingElement()) + "." : "") + name));
                    call.getArguments().forEach(argument -> scan(argument, null));
                    return null;
                }
            }.read(member);
        }
    }
}
