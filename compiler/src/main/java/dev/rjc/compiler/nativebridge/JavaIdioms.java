package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.AssertTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;
import dev.rjc.compiler.TreePaths;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.IntersectionType;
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
 * Streams, Optional, functions in variables and the few calls of the JVM that every program has, written as Java that has none of
 * them. It runs before JavaForms, on what NestedTypes gives, and javac checks its result again.
 *
 * <ul>
 * <li>A stream with its last operation becomes a method with a loop. Its steps run for each element in the order of Java, and as
 * few times: {@code limit} and {@code findFirst} leave the loop.
 * <li>An Optional becomes its value or null. The compiler follows null through the program (NullFlow).
 * <li>A variable that holds a lambda is gone, and each call through it calls a method with the body. A method that takes a function
 * becomes one method for each lambda that it is given, as Rust does it.
 * <li>System.out.println and the clock are calls of Java methods.
 * </ul>
 *
 * Lines stay where they are; the methods that this adds stand after the last line, and {@link JavaForms.Result#original} finds the line of each.
 */
final class JavaIdioms {
    private static final Pattern FORM = Pattern.compile("\\bArrays\\b|\\bObjects\\b|\\barraycopy\\b|\\bsynchronized\\b|\\bstatic\\b[^(){}]*[;=]|->|::|\\b\\w*Stream\\b|\\.stream\\s*\\(|\\.chars\\s*\\(|\\bOptional|\\bSystem\\s*\\.\\s*(out|err|lineSeparator|nanoTime|currentTimeMillis)\\b|\\bMath\\s*\\.\\s*random\\b|\\bassert\\b|\\bthrows?\\b|\\bpublic\\s[^;{}=]*\\(");
    private static final String JVM = "dev.rjc.runtime.Jvm", STREAMS = "java.util.stream.";
    private static final int MOST = 500;
    /** The methods that this makes from a stream: their one caller gave them what they read. */
    static final String MADE = "rjcStream_";
    /** A stream of mappings that changes no map, and of which no mapping is kept. */
    static final String NOW = "rjcStreamNow_";

    private record Unit(Path path, CompilationUnitTree tree, String text, ClassTree type, TypeElement symbol, List<String> added, List<Integer> lines, Set<String> jvm) {}
    private record Edit(int start, int end, String text) {}

    /** A lambda or method reference, and what the names in it stand for where it is written. */
    private record Fn(ExpressionTree tree, Unit unit, Scope scope, int id) {}

    /** What stands for a variable of the source in the text that is written: another name, or a function. */
    private record Scope(Map<Element, String> names, Map<Element, Fn> functions, MethodTree method, TypeElement self) {
        Scope(Map<Element, String> names, Map<Element, Fn> functions, MethodTree method) { this(names, functions, method, null); }

        Scope with(Element variable, String name) {
            var all = new HashMap<>(names);
            all.put(variable, name);
            return new Scope(all, functions, method, self);
        }
    }

    private final Trees trees;
    private final Types types;
    private final javax.lang.model.util.Elements elements;
    private final List<Unit> units = new ArrayList<>();
    private final Map<Element, Unit> owners = new HashMap<>();
    private final Map<Tree, Fn> functions = new java.util.IdentityHashMap<>();
    private final Map<String, String> special = new HashMap<>();
    /** Optionals whose text is being written. */
    private final Set<Tree> shown = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    /** The type that a type parameter has in the form that is being written. */
    private final Map<Element, String> standing = new HashMap<>();
    private int count;
    /** The sources that only Java has. */
    private List<CompilationUnitTree> others = List.of();

    private JavaIdioms(JavacTask task) {
        trees = Trees.instance(task);
        types = task.getTypes();
        elements = task.getElements();
    }

    static JavaForms.Result of(Path source, List<Path> helpers, List<Path> additional, List<Path> jars, java.util.Collection<RustFile> rustFiles, Path output) throws IOException {
        var unchanged = new JavaForms.Result(source, helpers, additional, Map.of());
        var all = new ArrayList<>(List.of(source));
        all.addAll(helpers);
        int natives = all.size();
        boolean may = false;
        for (Path path : all) {
            if (!Files.isRegularFile(path)) return unchanged;
            may |= FORM.matcher(Files.readString(path)).find();
        }
        may |= natives > 1;
        if (!may) return unchanged;
        all.addAll(additional);
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            var classPath = new ArrayList<>(List.of(Path.of(dev.rjc.runtime.Jvm.class.getProtectionDomain().getCodeSource().getLocation().toURI())));
            classPath.addAll(jars);
            files.setLocationFromPaths(StandardLocation.CLASS_PATH, classPath);
            files.setLocationFromPaths(StandardLocation.ANNOTATION_PROCESSOR_PATH, List.of());
            var task = (JavacTask) compiler.getTask(null, files, diagnostics, List.of("--release", "22", "-proc:none", "-sourcepath", ""), null,
                    files.getJavaFileObjectsFromPaths(all.stream().map(path -> path.toAbsolutePath().normalize()).toList()));
            var parsed = new ArrayList<CompilationUnitTree>();
            task.parse().forEach(parsed::add);
            if (parsed.size() != all.size()) return unchanged;
            for (var unit : parsed.subList(0, natives)) {
                if (unit.getTypeDecls().size() != 1 || !(unit.getTypeDecls().getFirst() instanceof ClassTree)) return unchanged;
            }
            task.analyze();
            RustKernelEmitter.requireValidJava(diagnostics, rustFiles);
            var pass = new JavaIdioms(task);
            for (int index = 0; index < natives; index++) {
                var tree = parsed.get(index);
                var type = (ClassTree) tree.getTypeDecls().getFirst();
                var symbol = (TypeElement) pass.trees.getElement(new TreePath(new TreePath(tree), type));
                var unit = new Unit(all.get(index), tree, tree.getSourceFile().getCharContent(true).toString(), type, symbol, new ArrayList<>(), new ArrayList<>(), new HashSet<>());
                pass.units.add(unit);
                pass.owners.put(symbol, unit);
            }
            pass.others = parsed.subList(natives, parsed.size());
            return pass.run(unchanged, output);
        } catch (java.net.URISyntaxException failure) {
            throw new IOException("could not locate the trusted RJC runtime", failure);
        }
    }

    private JavaForms.Result run(JavaForms.Result unchanged, Path output) throws IOException {
        var texts = new LinkedHashMap<Unit, String>();
        var functional = new ArrayList<Unit>();
        for (var unit : units) thrown(unit);
        findClasses();
        for (var unit : units) {
            if (throwable(unit.symbol.asType())) {
                // Java makes the exception; native code has its number.
                functional.add(unit);
                continue;
            }
            if (plain.containsKey(unit.symbol)) continue;
            // An interface with one method: its lambdas are written into the methods that call them, and Java keeps the interface.
            if (unit.type.getKind() == Tree.Kind.INTERFACE && !unit.symbol.getModifiers().contains(Modifier.SEALED) && single(unit.symbol) != null) {
                functional.add(unit);
                continue;
            }
            if (jvm(unit.type.getModifiers()) || plain.containsKey(unit.symbol)) continue;
            var edits = new ArrayList<Edit>();
            for (var member : unit.type.getMembers()) member(unit, member, edits);
            if (!edits.isEmpty() || !unit.added.isEmpty()) texts.put(unit, applied(unit.text, 0, edits));
        }
        for (var type : plain.values()) write(type);
        for (var unit : units) if (!unit.added.isEmpty()) texts.putIfAbsent(unit, unit.text);
        if (plain.isEmpty() && texts.isEmpty() && (functional.isEmpty() || functional.contains(units.getFirst()))) return unchanged;
        Path made = Files.createTempDirectory(Files.createDirectories(output.toAbsolutePath()), "idioms-");
        var lines = new HashMap<String, List<String>>();
        var paths = new ArrayList<Path>();
        var additional = new ArrayList<>(unchanged.additional());
        int folder = 0;
        for (var unit : units) {
            if (functional.contains(unit) && unit != units.getFirst()) {
                additional.add(unit.path);
                continue;
            }
            if (plain.get(unit.symbol) instanceof Plain type) {
                Path own = Files.createDirectories(made.resolve(String.valueOf(folder++)));
                additional.add(unit.symbol.getQualifiedName().contentEquals("dev.rjc.lib.RjcRandom") || named(unit.symbol, others) ? unit.path : Files.writeString(own.resolve(unit.path.getFileName().toString()), stub(unit)));
                var whole = new StringBuilder();
                var from = new ArrayList<String>();
                String place = unit.path.toAbsolutePath().normalize().toString();
                if (unit.tree.getPackageName() != null) whole.append("package ").append(unit.tree.getPackageName()).append(";\n");
                unit.tree.getImports().forEach(imported -> whole.append(imported.toString().strip()).append("\n"));
                whole.append("public final class ").append(type.holder.substring(type.holder.lastIndexOf('.') + 1)).append(" {\n");
                whole.toString().lines().forEach(line -> from.add(place + ":1"));
                for (int index = 0; index < type.made.added.size(); index++) {
                    whole.append(type.made.added.get(index)).append('\n');
                    for (int line = 0; line <= type.made.added.get(index).chars().filter(letter -> letter == '\n').count(); line++) from.add(place + ":" + type.made.lines.get(index));
                }
                whole.append("}\n");
                from.add(place + ":1");
                Path file = Files.writeString(own.resolve(type.holder.substring(type.holder.lastIndexOf('.') + 1) + ".java"), near(unit, whole.toString()));
                lines.put(file.toAbsolutePath().normalize().toString(), from);
                paths.add(file);
                continue;
            }
            String text = texts.get(unit);
            if (text == null) {
                paths.add(unit.path);
                continue;
            }
            Path own = Files.createDirectories(made.resolve(String.valueOf(folder++)));
            Path policy = unit.path.toAbsolutePath().resolveSibling("package-info.java");
            if (Files.isRegularFile(policy)) Files.copy(policy, own.resolve("package-info.java"));
            String place = unit.path.toAbsolutePath().normalize().toString();
            var from = new ArrayList<String>();
            int close = text.lastIndexOf('}');
            var whole = new StringBuilder(text.substring(0, close));
            int before = (int) whole.chars().filter(letter -> letter == '\n').count() + 1;
            for (int line = 1; line <= before; line++) from.add(place + ":" + line);
            for (int index = 0; index < unit.added.size(); index++) {
                whole.append('\n').append(unit.added.get(index));
                for (int line = 0; line <= unit.added.get(index).chars().filter(letter -> letter == '\n').count(); line++) from.add(place + ":" + unit.lines.get(index));
            }
            whole.append('\n').append(text.substring(close));
            from.add(place + ":" + before);
            from.add(place + ":" + before);
            Path file = Files.writeString(own.resolve(unit.path.getFileName().toString()), near(unit, whole.toString()));
            lines.put(file.toAbsolutePath().normalize().toString(), from);
            paths.add(file);
        }
        for (var one : named.entrySet()) additional.add(Files.writeString(Files.createDirectories(made.resolve(String.valueOf(folder++))).resolve(one.getKey() + ".java"), one.getValue()));
        return new JavaForms.Result(paths.getFirst(), paths.subList(1, paths.size()), additional, lines);
    }

    private static boolean jvm(com.sun.source.tree.ModifiersTree modifiers) {
        return modifiers.getAnnotations().stream().anyMatch(annotation -> Set.of("Jvm", JVM).contains(annotation.getAnnotationType().toString()));
    }

    // ---- Text ----

    private int start(Unit unit, Tree tree) { return Math.toIntExact(trees.getSourcePositions().getStartPosition(unit.tree, tree)); }

    private int end(Unit unit, Tree tree) { return Math.toIntExact(trees.getSourcePositions().getEndPosition(unit.tree, tree)); }

    private int line(Unit unit, Tree tree) { return Math.toIntExact(unit.tree.getLineMap().getLineNumber(start(unit, tree))); }

    private Element element(Unit unit, Tree tree) { return trees.getElement(TreePaths.of(unit.tree, tree)); }

    private TypeMirror typeOf(Unit unit, Tree tree) { return trees.getTypeMirror(TreePaths.of(unit.tree, tree)); }

    private IllegalArgumentException refused(Unit unit, Tree at, String message) {
        return new UnsupportedJava(unit.path.toAbsolutePath().normalize() + ":" + line(unit, at) + ": " + message);
    }

    private static String applied(String text, int offset, List<Edit> edits) {
        var all = new ArrayList<>(edits);
        all.sort(java.util.Comparator.comparingInt(Edit::start));
        var made = new StringBuilder();
        int at = 0;
        for (var edit : all) {
            made.append(text, at, edit.start - offset).append(edit.text);
            at = edit.end - offset;
        }
        return made.append(text.substring(at)).toString();
    }

    /** The source of a tree with everything in it written as native code has it. */
    private String text(Unit unit, Tree tree, Scope scope) {
        var edits = new ArrayList<Edit>();
        collect(unit, tree, scope, edits);
        return applied(unit.text.substring(start(unit, tree), end(unit, tree)), start(unit, tree), edits);
    }

    /** The same on one line, for a method that is added. */
    private String flat(Unit unit, Tree tree, Scope scope) {
        String text = text(unit, tree, scope);
        return text.contains("\"\"\"") ? text + "\n" : withoutComments(text).replaceAll("\\s*\\R\\s*", " ");
    }

    private static String withoutComments(String text) {
        if (!text.contains("//") && !text.contains("/*")) return text;
        // A literal stays; a comment is a space.
        return Pattern.compile("(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|//[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL).matcher(text).replaceAll(found -> java.util.regex.Matcher.quoteReplacement(found.group(1) == null ? " " : found.group(1)));
    }

    private void member(Unit unit, Tree member, List<Edit> edits) {
        if (member instanceof MethodTree method) {
            if (jvm(method.getModifiers()) || method.getBody() == null) return;
            if (method.getReturnType() == null && making(unit) instanceof Making making && making.all.contains(method)) {
                if (method == making.all.getFirst()) constructors(unit, making);
                edits.add(new Edit(start(unit, method), end(unit, method), "\n".repeat((int) unit.text.substring(start(unit, method), end(unit, method)).chars().filter(letter -> letter == '\n').count())));
                return;
            }
            if (method.getParameters().stream().anyMatch(parameter -> function(element(unit, parameter).asType()) != null)) {
                // Native code calls the forms with a lambda. Nothing else can call it.
                if (method.getReturnType() == null) throw refused(unit, method, "a constructor of native code takes no function");
                edits.add(new Edit(start(unit, method), end(unit, method), kept(unit, method)));
                return;
            }
            if (forJava((ExecutableElement) element(unit, method))) {
                forJava(unit, method, edits);
                return;
            }
        }
        if (making(unit) instanceof Making making && making.first.contains(member)) {
            if (making.all.isEmpty() && member == making.first.getFirst()) constructors(unit, making);
            int from = member instanceof VariableTree field ? unit.text.lastIndexOf('=', start(unit, field.getInitializer())) : start(unit, member), to = member instanceof VariableTree field ? end(unit, field.getInitializer()) : end(unit, member);
            edits.add(new Edit(from, to, "\n".repeat((int) unit.text.substring(from, to).chars().filter(letter -> letter == '\n').count())));
            return;
        }
        if (member instanceof BlockTree block && block.isStatic()) {
            if (!arrays(unit, block)) about(unit, block);
            edits.add(new Edit(start(unit, member), end(unit, member), "\n".repeat((int) unit.text.substring(start(unit, member), end(unit, member)).chars().filter(letter -> letter == '\n').count())));
            return;
        }
        if (member instanceof VariableTree field && stored(element(unit, field)) && unit.type.getKind() != Tree.Kind.ENUM) {
            if (element(unit, field).asType().toString().equals("java.lang.Object") || used((VariableElement) element(unit, field))) {
                edits.add(new Edit(start(unit, member), end(unit, member), "\n".repeat((int) unit.text.substring(start(unit, member), end(unit, member)).chars().filter(letter -> letter == '\n').count())));
            }
            return;
        }
        if (member instanceof MethodTree method && method.getModifiers().getFlags().contains(Modifier.SYNCHRONIZED)) {
            if (!method.getModifiers().getFlags().contains(Modifier.STATIC)) throw refused(unit, method, "one thread at a time uses a native object: it needs no synchronized method");
            var word = Pattern.compile("\\bsynchronized\\b").matcher(unit.text).region(start(unit, method), end(unit, method));
            if (word.find()) edits.add(new Edit(word.start(), word.end(), ""));
            String lock = lock(unit, method, "class");
            int open = start(unit, method.getBody()), close = end(unit, method.getBody());
            edits.add(new Edit(open, open, "{ " + lock + "(true); try "));
            edits.add(new Edit(close, close, " finally { " + lock + "(false); } }"));
        }
        if (member instanceof MethodTree method && !method.getThrows().isEmpty()) edits.add(new Edit(unit.text.lastIndexOf("throws", start(unit, method.getThrows().getFirst())), end(unit, method.getThrows().getLast()), ""));
        if (member instanceof MethodTree method) {
            var parts = new ArrayList<Tree>(method.getParameters());
            if (method.getReturnType() != null) parts.add(method.getReturnType());
            if (method.getBody() != null) parts.add(method.getBody());
            for (var part : parts) collect(unit, part, new Scope(Map.of(), Map.of(), method), edits);
            return;
        }
        collect(unit, member, new Scope(Map.of(), Map.of(), null), edits);
    }

    /** Whether native code uses a static field; one that only Java code has stays. */
    private boolean used(VariableElement field) {
        boolean[] found = {false};
        for (var unit : units) {
            for (var member : unit.type.getMembers()) {
                if (member instanceof MethodTree method && jvm(method.getModifiers())) continue;
                new TreeScanner<Void, Void>() {
                    @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                        found[0] |= field.equals(element(unit, name));
                        return null;
                    }

                    @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
                        found[0] |= field.equals(element(unit, select));
                        return super.visitMemberSelect(select, ignored);
                    }
                }.scan(member, null);
            }
        }
        return found[0];
    }

    /** A method that takes a function: its forms are other methods. Java code of the class cannot call it. */
    private String kept(Unit unit, MethodTree method) {
        return "\n".repeat((int) unit.text.substring(start(unit, method), end(unit, method)).chars().filter(letter -> letter == '\n').count());
    }

    private void collect(Unit unit, Tree tree, Scope scope, List<Edit> edits) {
        new TreeScanner<Void, Void>() {
            @Override public Void scan(Tree node, Void ignored) {
                if (node == null) return null;
                String made = replaced(unit, node, scope);
                if (made == null) return super.scan(node, ignored);
                int start = start(unit, node), end = end(unit, node);
                // An implicit part of a lambda or of a var has no place of its own.
                if (end <= start) return null;
                // The lines after it stay where they are.
                long lost = unit.text.substring(start, end).chars().filter(letter -> letter == '\n').count() - made.chars().filter(letter -> letter == '\n').count();
                edits.add(new Edit(start, end, made + "\n".repeat((int) Math.max(0, lost))));
                return null;
            }
        }.scan(tree, null);
    }

    /** What stands for a tree in native code; null for one that stays, whose parts are looked at then. */
    private String replaced(Unit unit, Tree tree, Scope scope) {
        // "" + optional
        if (tree instanceof ExpressionTree part && !shown.contains(tree) && !(tree instanceof ParenthesizedTree) && TreePaths.of(unit.tree, tree).getParentPath().getLeaf() instanceof com.sun.source.tree.BinaryTree both
                && both.getKind() == Tree.Kind.PLUS && optionalOf(typeOf(unit, tree)) != null) {
            shown.add(tree);
            return optionalCall(unit, tree, "toString", null, flat(unit, tree, scope), typeOf(unit, tree), List.of(), scope, part);
        }
        if (tree instanceof ExpressionTree part && !(tree instanceof ParenthesizedTree) && !shown.contains(tree) && (plain(typeOf(unit, tree)) != null || !enumeration(typeOf(unit, tree)) && deep(typeOf(unit, tree), new HashSet<>()) || tree instanceof MethodInvocationTree view && view.getArguments().isEmpty() && view.getMethodSelect().toString().matches("(?s).*\\.(keySet|values|entrySet)")) && texted(unit, tree)) {
            shown.add(tree);
            try {
                return said(unit, part, scope);
            } finally {
                shown.remove(tree);
            }
        }
        if (tree instanceof ExpressionTree || tree instanceof StatementTree) {
            copies(unit, tree, scope);
            if (object(unit, tree, scope) instanceof String made) return made;
        }
        switch (tree) {
            case IdentifierTree name -> {
                var symbol = element(unit, name);
                if (symbol instanceof TypeElement) return optionalType(unit, tree);
                if (caught.containsKey(symbol)) return caught.get(symbol);
                if (scope.names.containsKey(symbol)) return scope.names.get(symbol).equals(name.getName().toString()) ? null : scope.names.get(symbol);
                if (held(unit, name, scope) instanceof Fn function) return flatFunction(function);
                return optionalType(unit, tree);
            }
            case com.sun.source.tree.ParameterizedTypeTree type -> { return optionalType(unit, tree); }
            case MemberSelectTree select when bare(select.getExpression()) instanceof IdentifierTree name && element(unit, select) instanceof VariableElement field && field.getKind() == ElementKind.FIELD
                    && (caught.containsKey(element(unit, name)) || name.getName().contentEquals("this") && scope.names.containsKey(field)) -> {
                return caught.get(element(unit, name)) instanceof String error ? errorField(unit, tree, field) + "(" + error + ".getMessage())" : scope.names.get(field);
            }
            case MemberSelectTree select when optionalType(unit, tree) instanceof String type -> { return type; }
            case VariableTree variable -> {
                var symbol = element(unit, variable);
                if (symbol == null) return null;
                if (symbol.getKind() == ElementKind.LOCAL_VARIABLE && function(symbol.asType()) != null && holds(unit, variable)) return "{}";
                return null;
            }
            case ExpressionStatementTree statement when statement.getExpression() instanceof MethodInvocationTree call -> {
                String output = output(unit, call, scope);
                if (output != null) return output + ";";
                String optional = optional(unit, call, scope, true);
                return optional == null ? null : optional + ";";
            }
            case MemberReferenceTree reference when element(unit, reference.getQualifierExpression()) instanceof VariableElement output && output.getEnclosingElement().toString().equals("java.lang.System") -> {
                String given = fresh("p");
                return given + " -> " + apply(unit, reference, reference, List.of(given), scope);
            }
            case NewClassTree made when made.getClassBody() == null && exceptions.contains(typeElement(typeOf(unit, made))) -> { return "new " + ERROR + "(" + exception(unit, made, scope) + ")"; }
            case com.sun.source.tree.TryTree attempt when !exceptions.isEmpty() && !attempt.getCatches().isEmpty() -> { return attempt(unit, attempt, scope); }
            case AssertTree checked -> { return "{}"; }          // As Java runs it without -ea.
            case MethodInvocationTree call -> {
                var target = element(unit, call) instanceof ExecutableElement method ? method : null;
                if (target == null) return null;
                String owner = target.getEnclosingElement().toString();
                if (call.getMethodSelect() instanceof MemberSelectTree select && bare(select.getExpression()) instanceof IdentifierTree name && caught.get(element(unit, name)) instanceof String error && owners.containsKey(target.getEnclosingElement())) {
                    return errorMethod(unit, call, target) + "(" + java.util.stream.Stream.concat(java.util.stream.Stream.of(error + ".getMessage()"), given(unit, call, target, call.getArguments(), scope).stream()).collect(Collectors.joining(", ")) + ")";
                }
                if (call.getMethodSelect() instanceof MemberSelectTree select && bare(select.getExpression()) instanceof IdentifierTree name && caught.get(element(unit, name)) instanceof String error) {
                    if (!Set.of("getMessage", "getLocalizedMessage").contains(target.getSimpleName().toString())) throw refused(unit, call, "native code asks a caught exception for its getMessage() and nothing else");
                    if (unit.jvm.add("rjcMessage")) {
                        add(unit, call, "private static String rjcMessage(String text) { int one = text.indexOf(';'), two = text.indexOf(';', one + 1), end = text.indexOf(';', two + 1), length = Integer.parseInt(text.substring(two + 1, end)); "
                                + "return length < 0 ? null : text.substring(end + 1, end + 1 + length); }");
                    }
                    return "rjcMessage(" + error + ".getMessage())";
                }
                if (output(unit, call, scope) instanceof String output) return output;
                if (objectCall(unit, call, target, scope) instanceof String made) return made;
                if (owner.equals("java.lang.Math") && target.getSimpleName().contentEquals("clamp")) return clamp(unit, call, target, scope);
                if (owner.equals("java.util.Objects") && objects(unit, call, target, scope) instanceof String made) return made;
                if ((owner.equals("java.util.Arrays") || owner.equals("java.lang.System") && target.getSimpleName().contentEquals("arraycopy")) && arrays(unit, call, target, scope) instanceof String made) return made;
                if (target.getSimpleName().contentEquals("toString") && target.getParameters().isEmpty() && call.getMethodSelect() instanceof MemberSelectTree select && !(typeOf(unit, select.getExpression()) instanceof DeclaredType value && writes(value) != null && authored((TypeElement) value.asElement()))
                        && !enumeration(typeOf(unit, select.getExpression())) && plain(typeOf(unit, select.getExpression())) == null && deep(typeOf(unit, select.getExpression()), new HashSet<>())) {
                    return view(unit, select.getExpression(), scope) instanceof String view ? view : say(unit, call, typeOf(unit, select.getExpression()), flat(unit, select.getExpression(), scope));
                }
                if (owner.equals("java.lang.String") && target.getSimpleName().contentEquals("valueOf") && plain(typeOf(unit, call.getArguments().getFirst())) != null) return said(unit, call.getArguments().getFirst(), scope);
                if (combines(unit, call)) return flatFunction(held(unit, call, scope));
                if (owner.startsWith(STREAMS)) return stream(unit, call, scope);
                if (owner.startsWith("java.util.Optional")) return optional(unit, call, scope, false);
                if (owner.equals("java.lang.System") && target.getSimpleName().contentEquals("lineSeparator")) return "java.lang.String.format(\"%n\")";
                if (owner.equals("java.lang.System") && Set.of("nanoTime", "currentTimeMillis").contains(target.getSimpleName().toString()) || owner.equals("java.lang.Math") && target.getSimpleName().contentEquals("random")) {
                    return java(unit, call, "rjcJava_" + target.getSimpleName(), target.getReturnType().toString(), "", owner + "." + target.getSimpleName() + "()") + "()";
                }
                // g.applyAsInt(x), where g is a variable with a lambda.
                if (call.getMethodSelect() instanceof MemberSelectTree select && function(typeOf(unit, select.getExpression())) instanceof ExecutableElement single && target.equals(single)
                        && held(unit, select.getExpression(), scope) instanceof Fn function) {
                    return called(unit, call, function, call.getArguments().stream().map(argument -> flat(unit, argument, scope)).toList(), scope);
                }
                // A method of the program that takes a function.
                if (owners.containsKey(target.getEnclosingElement()) && target.getParameters().stream().anyMatch(parameter -> function(parameter.asType()) != null)) return specialized(unit, call, target, scope);
                if (forJava(target)) {
                    int name = end(unit, call.getMethodSelect());
                    var edits = new ArrayList<Edit>();
                    edits.add(new Edit(name, name, INSIDE));
                    if (call.getMethodSelect() instanceof MemberSelectTree select) collect(unit, select.getExpression(), scope, edits);
                    call.getArguments().forEach(argument -> collect(unit, argument, scope, edits));
                    return applied(unit.text.substring(start(unit, call), end(unit, call)), start(unit, call), edits);
                }
                return null;
            }
            default -> { return null; }
        }
    }

    // ---- Plain classes ----

    /** Whether this pass wrote a class: Java code does not call it. */
    static boolean written(Element type) { return type.getSimpleName().toString().startsWith("Rjc_"); }

    /** The start of the name of the Java method whose parameters are the classes of one family; the number of the family follows. */
    static final String KINDS = "rjcKinds_";
    private static final String FIELDS = "dev.rjc.runtime.bridge.Fields", SELF = "rjcSelf";

    /** A class with fields, or an interface or class above one: native code has a counted object for it. holder: the class with its methods. */
    private record Plain(Unit unit, String holder, Family family, Unit made) {}

    /** The types that one variable can hold: they have one struct, with the fields of all. */
    private static final class Family {
        final int number;
        final List<TypeElement> types = new ArrayList<>();
        final Set<String> made = new HashSet<>();
        Family(int number) { this.number = number; }
    }

    private final Map<Element, Plain> plain = new LinkedHashMap<>();
    /** The classes that have objects; the place of one is its kind. */
    private final List<TypeElement> kinds = new ArrayList<>();
    /** The variables of patterns, which are another name of what was tested. */
    private final Map<Element, String> bindings = new HashMap<>();

    private Plain plain(TypeMirror type) { return type instanceof DeclaredType declared ? plain.get(declared.asElement()) : null; }

    private boolean nativeObject(Unit unit) {
        return unit.type.getImplementsClause().stream().anyMatch(type -> type.toString().endsWith("NativeObject")) || unit.type.getModifiers().getAnnotations().stream().anyMatch(annotation -> annotation.getAnnotationType().toString().endsWith("Columnar"));
    }

    private void findClasses() {
        var found = new ArrayList<Unit>();
        for (var unit : units.subList(1, units.size())) {
            if (unit.type.getKind() != Tree.Kind.CLASS || nativeObject(unit) || jvm(unit.type.getModifiers()) || throwable(unit.symbol.asType())) continue;
            boolean objects = unit.type.getExtendsClause() != null || !unit.type.getImplementsClause().isEmpty() || unit.symbol.getEnclosedElements().stream().anyMatch(member -> !member.getModifiers().contains(Modifier.STATIC)
                    && (member.getKind() == ElementKind.FIELD || member.getKind() == ElementKind.METHOD || member.getKind() == ElementKind.CONSTRUCTOR && !((ExecutableElement) member).getParameters().isEmpty()));
            boolean marker = unit.symbol.getEnclosedElements().stream().allMatch(member -> member.getKind() == ElementKind.CONSTRUCTOR && !member.getModifiers().contains(Modifier.PRIVATE));
            if (objects || marker) found.add(unit);
        }
        // Records with a part that may be null and is no reference in Java's record of native code: Integer and the like.
        for (var unit : units) {
            if (unit.type.getKind() == Tree.Kind.RECORD && !nativeObject(unit) && !jvm(unit.type.getModifiers()) && (unit.symbol.getRecordComponents().isEmpty() || unit.symbol.getRecordComponents().stream().anyMatch(part -> box(part)))) found.add(unit);
        }
        for (var unit : units) {
            if (unit.symbol.getSimpleName().toString().startsWith("RjcOf_") && !found.contains(unit)) found.add(unit);
            // A record with a collection of enums: the enum is a number in it, which Java's record is not made from.
            if (unit.type.getKind() == Tree.Kind.RECORD && !nativeObject(unit) && !jvm(unit.type.getModifiers()) && !found.contains(unit) && unit.symbol.getRecordComponents().stream().anyMatch(part -> {
                var inside = new ArrayList<TypeElement>();
                named(part.asType(), inside);
                return inside.size() > 1 && inside.stream().anyMatch(type -> type.getKind() == ElementKind.ENUM);
            })) found.add(unit);
        }
        // Records that hold themselves, and records behind an interface that is not sealed: values of these have no fixed size.
        for (var unit : units) {
            if (unit.type.getKind() == Tree.Kind.RECORD && !nativeObject(unit) && !jvm(unit.type.getModifiers()) && reaches(unit.symbol, unit.symbol, new HashSet<>())) found.add(unit);
            if (unit.type.getKind() == Tree.Kind.INTERFACE && !unit.symbol.getModifiers().contains(Modifier.SEALED) && !jvm(unit.type.getModifiers()) && !records(unit.symbol).isEmpty() && variable(unit.symbol)) found.add(unit);
        }
        if (found.isEmpty()) return;
        // An interface or a class above one of them is of its family, and so is all that implements it.
        for (int index = 0; index < found.size(); index++) {
            // A record that holds an object is one.
            var type = found.get(index).symbol;
            for (var unit : units) if (unit.type.getKind() == Tree.Kind.RECORD && !found.contains(unit) && unit.symbol.getRecordComponents().stream().anyMatch(part -> part.asType() instanceof DeclaredType of && of.asElement().equals(type))) found.add(unit);
            for (var above : types.directSupertypes(found.get(index).symbol.asType())) {
                var unit = owners.get(((DeclaredType) above).asElement());
                if (unit != null && !found.contains(unit)) found.add(unit);
            }
            if (found.get(index).type.getKind() == Tree.Kind.INTERFACE) for (var record : records(found.get(index).symbol)) if (!found.contains(record)) found.add(record);
        }
        var families = new ArrayList<Family>();
        for (var unit : found) {
            if (!unit.symbol.getTypeParameters().isEmpty()) throw refused(unit, unit.type, "a class with type parameters has no native form yet: write it for the type that it is used with, or use a collection of java.util");
            var family = families.stream().filter(one -> one.types.stream().anyMatch(type -> types.isSubtype(type.asType(), unit.symbol.asType()) || types.isSubtype(unit.symbol.asType(), type.asType()))).toList();
            Family own = family.isEmpty() ? new Family(families.size()) : family.getFirst();
            if (family.isEmpty()) families.add(own);
            own.types.add(unit.symbol);
            for (var other : family.subList(family.isEmpty() ? 0 : 1, family.size())) {
                own.types.addAll(other.types);
                other.types.clear();
            }
        }
        for (var family : families) {
            for (var type : family.types) {
                var unit = owners.get(type);
                String simple = "Rjc_" + type.getSimpleName().toString().replace('$', '_');
                var made = new Unit(unit.path, unit.tree, unit.text, unit.type, unit.symbol, new ArrayList<>(), new ArrayList<>(), new HashSet<>());
                plain.put(type, new Plain(unit, (elements.getPackageOf(type).isUnnamed() ? "" : elements.getPackageOf(type).getQualifiedName() + ".") + simple, family, made));
                if ((type.getKind() == ElementKind.CLASS || type.getKind() == ElementKind.RECORD) && !type.getModifiers().contains(Modifier.ABSTRACT)) kinds.add(type);
            }
        }
    }

    private static boolean box(Element part) { return part.asType() instanceof DeclaredType && part.asType().toString().matches("java\\.lang\\.(Integer|Long|Short|Byte|Character|Boolean|Float|Double)"); }

    private List<Unit> records(TypeElement type) { return units.stream().filter(unit -> unit.type.getKind() == Tree.Kind.RECORD && types.isSubtype(types.erasure(unit.symbol.asType()), types.erasure(type.asType()))).toList(); }

    /** Whether a value of a record holds one of another record. */
    private boolean reaches(TypeElement from, TypeElement to, Set<Element> seen) {
        if (!seen.add(from)) return false;
        for (var component : from.getRecordComponents()) {
            var inside = new ArrayList<TypeElement>();
            named(component.asType(), inside);
            for (var type : inside) {
                if (type.equals(to)) return true;
                if (type.getKind() == ElementKind.RECORD && owners.containsKey(type) && reaches(type, to, seen)) return true;
                if (type.getKind() == ElementKind.INTERFACE && owners.containsKey(type)) for (var record : records(type)) if (record.symbol.equals(to) || reaches(record.symbol, to, seen)) return true;
            }
        }
        return false;
    }

    private void named(TypeMirror type, List<TypeElement> found) {
        if (type instanceof ArrayType array) named(array.getComponentType(), found);
        if (!(type instanceof DeclaredType declared)) return;
        found.add((TypeElement) declared.asElement());
        declared.getTypeArguments().forEach(argument -> named(argument, found));
    }

    /** Whether something of native code has a type: a variable, a component or what a method gives. */
    private boolean variable(TypeElement type) {
        boolean[] found = {false};
        for (var unit : units) {
            for (var member : unit.type.getMembers()) {
                if (member instanceof MethodTree method && jvm(method.getModifiers())) continue;
                new TreeScanner<Void, Void>() {
                    private void has(TypeMirror one) {
                        var inside = new ArrayList<TypeElement>();
                        named(one, inside);
                        found[0] |= inside.contains(type);
                    }

                    @Override public Void visitVariable(VariableTree variable, Void ignored) {
                        if (element(unit, variable) != null) has(element(unit, variable).asType());
                        return super.visitVariable(variable, ignored);
                    }

                    @Override public Void visitMethod(MethodTree method, Void ignored) {
                        if (element(unit, method) instanceof ExecutableElement symbol) has(symbol.getReturnType());
                        return super.visitMethod(method, ignored);
                    }
                }.scan(member, null);
            }
        }
        return found[0];
    }

    private Scope bodyOf(MethodTree method, TypeElement self) { return new Scope(Map.of(), Map.of(), method, self); }

    private String selfName(Scope scope) { return scope.names.getOrDefault(scope.self, SELF); }

    /** The methods of a class, as static ones that take the object. */
    private void write(Plain type) {
        var unit = type.unit;
        var made = type.made;
        if (type.family.types.getFirst().equals(unit.symbol)) {
            add(made, unit.type, "@" + JVM + " static void " + KINDS + type.family.number + "(" + type.family.types.stream().map(one -> one.getQualifiedName() + " a" + type.family.types.indexOf(one)).collect(Collectors.joining(", ")) + ") {}");
            // Collections and texts of the family's objects use these.
            for (String work : List.of("Equals", "Hash", "Order", "Text")) {
                try {
                    common(unit, unit.type, type, work);
                } catch (UnsupportedJava none) {
                    // A part has no such method; what asks for it says so.
                    type.family.made.remove(work);
                }
            }
        }
        if (unit.type.getKind() == Tree.Kind.RECORD) {
            for (var component : unit.symbol.getRecordComponents()) {
                if (authored(component.getAccessor()) || component.asType() instanceof ArrayType) continue;
                add(made, unit.type, "static " + name(component.asType()) + " " + methodName(component.getAccessor()) + "(" + unit.symbol.getQualifiedName() + " " + SELF + ") { return " + get(unit, unit.type, new Place(field(component), SELF, List.of(), null), List.of()) + "; }");
            }
        }
        for (var member : unit.type.getMembers()) {
            if (member instanceof MethodTree method && method.getReturnType() != null && !method.getModifiers().getFlags().contains(Modifier.ABSTRACT) && !authored((ExecutableElement) element(unit, method))) continue;
            switch (member) {
                case VariableTree field when element(unit, field) instanceof VariableElement variable && variable.getModifiers().contains(Modifier.STATIC) -> {
                    if (ConstantTables.field(field)) add(made, field, "static final " + name(variable.asType()) + " " + variable.getSimpleName() + " = " + flat(unit, field.getInitializer(), new Scope(Map.of(), Map.of(), null, null)) + ";");
                }
                case MethodTree method -> {
                    var symbol = (ExecutableElement) element(unit, method);
                    if (jvm(method.getModifiers())) throw refused(unit, method, "a class whose objects native code has runs there whole: a @Jvm method stands in the class that calls it");
                    if (symbol.getKind() == ElementKind.CONSTRUCTOR) constructor(type, symbol, method);
                    else if (method.getBody() != null && symbol.getParameters().stream().noneMatch(parameter -> function(parameter.asType()) != null)) {
                        boolean fixed = symbol.getModifiers().contains(Modifier.STATIC);
                        var parameters = new ArrayList<String>();
                        if (!fixed) parameters.add(unit.symbol.getQualifiedName() + " " + SELF);
                        symbol.getParameters().forEach(parameter -> parameters.add((equalsOf(symbol) ? root(type.family, unit, method) : name(parameter.asType())) + " " + parameter.getSimpleName()));
                        String body = flat(unit, method.getBody(), bodyOf(method, fixed ? null : unit.symbol));
                        if (symbol.getModifiers().contains(Modifier.SYNCHRONIZED)) {
                            if (fixed) body = "{ " + lock(made, method, "class") + "(true); try " + body + " finally { " + lock(made, method, "class") + "(false); } }";
                            else body = "{ " + FIELDS + ".lockOf(" + SELF + ", true); try " + body + " finally { " + FIELDS + ".lockOf(" + SELF + ", false); } }";
                        }
                        add(made, method, "static " + (method.getTypeParameters().isEmpty() ? "" : method.getTypeParameters().stream().map(Object::toString).collect(Collectors.joining(", ", "<", "> "))) + name(symbol.getReturnType()) + " " + methodName(symbol) + "(" + String.join(", ", parameters) + ") " + body);
                    }
                }
                default -> { }
            }
        }
    }

    private static VariableElement field(javax.lang.model.element.RecordComponentElement component) {
        return (VariableElement) component.getEnclosingElement().getEnclosedElements().stream().filter(member -> member.getKind() == ElementKind.FIELD && !member.getModifiers().contains(Modifier.STATIC) && member.getSimpleName().equals(component.getSimpleName()))
                .findFirst().orElseThrow();
    }

    /** Whether a method has a body in the source: a record has more methods than those. */
    private boolean authored(ExecutableElement method) { return trees.getTree(method) instanceof MethodTree tree && tree.getBody() != null; }

    private static boolean equalsOf(ExecutableElement method) {
        return method.getSimpleName().contentEquals("equals") && method.getParameters().size() == 1 && method.getParameters().getFirst().asType().toString().equals("java.lang.Object");
    }

    /** The one type above all of a family. */
    private String root(Family family, Unit unit, Tree at) {
        return family.types.stream().filter(type -> family.types.stream().allMatch(other -> types.isSubtype(other.asType(), type.asType()))).findFirst()
                .orElseThrow(() -> refused(unit, at, "the classes and interfaces that belong together here have no single one above all of them, which equals, hashCode, toString and compareTo need in native code")).getQualifiedName().toString();
    }

    private static String methodName(ExecutableElement method) {
        return method.getModifiers().contains(Modifier.STATIC) ? method.getSimpleName().toString() : "rjc_" + method.getSimpleName() + "_" + method.getEnclosingElement().getEnclosedElements().indexOf(method);
    }

    private String called(ExecutableElement method) { return plain.get(method.getEnclosingElement()).holder + "." + methodName(method); }

    private void constructor(Plain type, ExecutableElement symbol, MethodTree method) {
        var unit = type.unit;
        int number = unit.symbol.getEnclosedElements().indexOf(symbol);
        boolean authored = elements.getOrigin(symbol) == javax.lang.model.util.Elements.Origin.EXPLICIT;
        var scope = bodyOf(method, unit.symbol);
        var parameters = symbol.getParameters().stream().map(parameter -> name(parameter.asType()) + " " + parameter.getSimpleName()).collect(Collectors.toCollection(ArrayList::new));
        var body = new StringBuilder("{ ");
        var statements = authored ? method.getBody().getStatements() : List.<StatementTree>of();
        boolean calls = !statements.isEmpty() && statements.getFirst() instanceof ExpressionStatementTree first && first.getExpression() instanceof MethodInvocationTree call && Set.of("this", "super").contains(call.getMethodSelect().toString());
        var firstCall = calls ? (MethodInvocationTree) ((ExpressionStatementTree) statements.getFirst()).getExpression() : null;
        var above = plain(unit.symbol.getSuperclass());
        if (above == null && unit.type.getKind() != Tree.Kind.RECORD && unit.symbol.getSuperclass() instanceof DeclaredType other && !other.toString().equals("java.lang.Object")) throw refused(unit, unit.type, "native code has no form of the class " + other + ", which this one extends");
        if (calls && (above != null || firstCall.getMethodSelect().toString().equals("this"))) {
            var target = (ExecutableElement) element(unit, firstCall);
            body.append(initial(target)).append("(").append(SELF);
            for (var argument : firstCall.getArguments()) body.append(", ").append(flat(unit, argument, scope));
            body.append("); ");
        } else if (above != null) {
            var target = above.unit.symbol.getEnclosedElements().stream().filter(member -> member.getKind() == ElementKind.CONSTRUCTOR && ((ExecutableElement) member).getParameters().isEmpty()).findFirst()
                    .orElseThrow(() -> refused(unit, method, "no constructor without parameters above this one"));
            body.append(initial((ExecutableElement) target)).append("(").append(SELF).append("); ");
        }
        if (!calls || !firstCall.getMethodSelect().toString().equals("this")) {
            for (var member : unit.type.getMembers()) {
                if (member instanceof BlockTree block && !block.isStatic()) body.append(flat(unit, block, scope)).append(" ");
                if (member instanceof VariableTree field && field.getInitializer() != null && element(unit, field) instanceof VariableElement variable && !variable.getModifiers().contains(Modifier.STATIC)) {
                    body.append(set(unit, field, new Place(variable, SELF, List.of(), null), field.getInitializer(), scope)).append("; ");
                }
            }
        }
        for (var statement : statements.subList(calls ? 1 : 0, statements.size())) body.append(flat(unit, statement, scope)).append(" ");
        var all = new ArrayList<>(List.of(unit.symbol.getQualifiedName() + " " + SELF));
        all.addAll(parameters);
        if (unit.type.getKind() == Tree.Kind.RECORD && (!authored || elements.isCompactConstructor(symbol))) {
            for (int index = 0; index < symbol.getParameters().size(); index++) {
                var component = unit.symbol.getRecordComponents().get(index);
                if (component.asType() instanceof ArrayType) throw refused(unit, unit.type, "a record that native code has as an object has no array: use a List");
                body.append(put(unit, unit.type, new Place(field(component), SELF, List.of(), null), List.of(), component.getSimpleName().toString())).append("; ");
            }
        }
        add(type.made, authored ? method : unit.type, "static void rjcInit_" + number + "(" + String.join(", ", all) + ") " + body + "}");
        if (!kinds.contains(unit.symbol)) return;
        add(type.made, authored ? method : unit.type, "static " + unit.symbol.getQualifiedName() + " rjcNew_" + number + "(" + String.join(", ", parameters) + ") { " + unit.symbol.getQualifiedName() + " " + SELF + " = " + FIELDS + ".<"
                + unit.symbol.getQualifiedName() + ">make(" + kinds.indexOf(unit.symbol) + "); rjcInit_" + number + "(" + SELF + symbol.getParameters().stream().map(parameter -> ", " + parameter.getSimpleName()).collect(Collectors.joining()) + "); return " + SELF + "; }");
    }

    private String initial(ExecutableElement constructor) { return plain.get(constructor.getEnclosingElement()).holder + ".rjcInit_" + constructor.getEnclosingElement().getEnclosedElements().indexOf(constructor); }

    /** The class that Java has where only native code uses it: a name for its type. */
    private String stub(Unit unit) {
        String text = unit.text.substring(0, start(unit, unit.type));
        boolean type = unit.type.getKind() == Tree.Kind.CLASS;
        var above = unit.symbol.getInterfaces().stream().map(TypeMirror::toString).collect(Collectors.joining(", "));
        return text + (unit.symbol.getModifiers().contains(Modifier.PUBLIC) ? "public " : "") + (type ? "abstract class " : "interface ") + unit.symbol.getSimpleName()
                + (type && !unit.symbol.getSuperclass().toString().equals("java.lang.Object") ? " extends " + unit.symbol.getSuperclass() : "") + (above.isEmpty() ? "" : (type ? " implements " : " extends ") + above) + " {}\n";
    }

    /** Whether Java code names a class. */
    private boolean named(TypeElement type, List<CompilationUnitTree> others) {
        boolean[] found = {false};
        for (var unit : units) {
            for (var member : unit.type.getMembers()) {
                if (member instanceof MethodTree method && jvm(method.getModifiers())) {
                    new TreeScanner<Void, Void>() {
                        @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                            var symbol = element(unit, name);
                            found[0] |= type.equals(symbol) || symbol instanceof VariableElement variable && variable.asType().toString().contains(type.getQualifiedName());
                            return null;
                        }

                        @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                            found[0] |= String.valueOf(typeOf(unit, call)).contains(type.getQualifiedName());
                            return super.visitMethodInvocation(call, ignored);
                        }
                    }.scan(method, null);
                }
            }
        }
        for (var other : others) found[0] |= other.toString().contains(type.getSimpleName().toString());
        return found[0];
    }

    // ---- Fields and static fields ----

    /** A field of an object, an element of an array that a field holds, or a static field. */
    private record Place(VariableElement field, String object, List<ExpressionTree> at, ExpressionTree tree) {}

    private static boolean instance(Element element) { return element instanceof VariableElement variable && variable.getKind() == ElementKind.FIELD && !variable.getModifiers().contains(Modifier.STATIC); }

    /** A static field that is no constant. */
    private boolean stored(Element element) {
        return element instanceof VariableElement variable && variable.getKind() == ElementKind.FIELD && variable.getModifiers().contains(Modifier.STATIC) && variable.getConstantValue() == null && owners.get(variable.getEnclosingElement()) instanceof Unit unit
                && !nativeObject(unit) && !throwable(unit.symbol.asType()) && trees.getTree(variable) instanceof VariableTree tree && !ConstantTables.field(tree);
    }

    /** Classes of the same package without its name, which a variable may have too. */
    private static String near(Unit unit, String text) {
        return unit.tree.getPackageName() == null ? text : text.replaceAll("(?<![\\w.$])" + Pattern.quote(unit.tree.getPackageName().toString()) + "\\.(?=(Rjc_\\w+|[\\w$]+)\\.rjc)", "");
    }

    private Place place(Unit unit, Tree tree, Scope scope) {
        if (tree instanceof ExpressionTree named && element(unit, named) instanceof Element symbol && scope.names.containsKey(symbol)) return null;
        if (tree instanceof ParenthesizedTree grouped) return place(unit, grouped.getExpression(), scope);
        if (tree instanceof com.sun.source.tree.ArrayAccessTree access) {
            var array = place(unit, access.getExpression(), scope);
            if (array == null || array.object == null) return null;
            var at = new ArrayList<>(array.at);
            at.add(access.getIndex());
            return new Place(array.field, array.object, at, array.tree);
        }
        if (tree instanceof IdentifierTree name) {
            var symbol = element(unit, name);
            if (stored(symbol)) return new Place((VariableElement) symbol, whole((VariableElement) symbol, scope), List.of(), null);
            return instance(symbol) && plain.containsKey(symbol.getEnclosingElement()) && scope.self != null && !Set.of("this", "super").contains(name.getName().toString()) ? new Place((VariableElement) symbol, selfName(scope), List.of(), null) : null;
        }
        if (tree instanceof MemberSelectTree select) {
            var symbol = element(unit, select);
            if (stored(symbol)) return new Place((VariableElement) symbol, whole((VariableElement) symbol, scope), List.of(), null);
            if (instance(symbol) && plain.containsKey(symbol.getEnclosingElement())) return new Place((VariableElement) symbol, object(unit, select.getExpression(), scope), List.of(), select.getExpression());
        }
        return null;
    }

    /** The class whose object has a field. The static arrays of a class are the fields of one object. */
    private String holderOf(VariableElement field) {
        if (!field.getModifiers().contains(Modifier.STATIC)) return ((TypeElement) field.getEnclosingElement()).getQualifiedName().toString();
        var type = (TypeElement) field.getEnclosingElement();
        return (elements.getPackageOf(type).isUnnamed() ? "" : elements.getPackageOf(type).getQualifiedName() + ".") + "Rjc_" + type.getSimpleName().toString().replace('$', '_') + "_all";
    }

    /** Sources of classes that only name a type. */
    private final Map<String, String> named = new LinkedHashMap<>();

    /** The object with the static arrays of a class; null for another static field. */
    private String whole(VariableElement field, Scope scope) {
        if (!(field.asType() instanceof ArrayType)) return null;
        if (scope.names.get(field.getEnclosingElement()) instanceof String inside) return inside;
        var owner = owners.get(field.getEnclosingElement());
        var type = plain.get(field.getEnclosingElement());
        var made = type == null ? owner : type.made;
        String holder = holderOf(field);
        if (made.jvm.add("rjcAll")) {
            String simple = holder.substring(holder.lastIndexOf('.') + 1);
            named.put(simple, (simple.equals(holder) ? "" : "package " + holder.substring(0, holder.lastIndexOf('.')) + ";\n") + "public final class " + simple + " { private " + simple + "() {} }\n");
            var inside = new Scope(Map.of(owner.symbol, "rjcAll"), Map.of(), null, null);
            var body = new StringBuilder("{ " + holder + " rjcAll = " + FIELDS + ".<" + holder + ">make(0); ");
            for (var member : owner.type.getMembers()) {
                if (member instanceof VariableTree array && element(owner, array) instanceof VariableElement one && stored(one) && one.asType() instanceof ArrayType) {
                    for (var unit : units) usedByJava(unit, one);
                    if (array.getInitializer() != null) body.append(set(owner, array, new Place(one, "rjcAll", List.of(), null), array.getInitializer(), inside)).append("; ");
                }
                if (member instanceof BlockTree block && block.isStatic() && arrays(owner, block)) body.append(flat(owner, block, inside).replaceFirst("^static\\s*", "")).append(" ");
            }
            add(owner, owner.type, "@" + JVM + " static void " + KINDS + (1000 + units.indexOf(owner)) + "(" + holder + " a) {}");
            add(owner, owner.type, "static " + holder + " rjcMade() " + body + "return rjcAll; }");
            add(owner, owner.type, "static " + holder + " rjcAll() { return " + FIELDS + ".<" + holder + ">only(rjcMade()); }");
        }
        return (type != null ? type.holder : owner.symbol.getQualifiedName().toString()) + ".rjcAll()";
    }

    /** Whether a static block gives values to static arrays. */
    private boolean arrays(Unit unit, BlockTree block) {
        boolean[] found = {false, false};
        new TreeScanner<Void, Void>() {
            @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                if (stored(element(unit, name))) found[element(unit, name).asType() instanceof ArrayType ? 0 : 1] = true;
                return null;
            }
        }.scan(block, null);
        if (found[0] && found[1]) throw refused(unit, block, "a static block of native code gives values to static arrays or to one other static field: write a block for each");
        return found[0];
    }

    private String object(Unit unit, ExpressionTree tree, Scope scope) {
        tree = bare(tree);
        return tree instanceof IdentifierTree name && Set.of("this", "super").contains(name.getName().toString()) ? selfName(scope) : flat(unit, tree, scope);
    }

    private static String key(VariableElement field) { return field.getEnclosingElement().getSimpleName().toString().replaceAll("\\W|\\$", "_") + "_" + field.getSimpleName(); }

    private boolean enumeration(TypeMirror type) { return type instanceof DeclaredType declared && declared.asElement().getKind() == ElementKind.ENUM; }

    /** The start of a call for a field: the type that it holds is in its name or its type argument. */
    private String use(Unit unit, Tree at, String work, TypeMirror type, boolean rows) {
        type = bound(type);
        String two = rows ? "2" : "";
        if (type.getKind().isPrimitive()) return FIELDS + "." + work + title(type.toString()) + two;
        if (enumeration(type)) {
            if (work.equals("get")) return FIELDS + ".<" + name(type) + ">constant";
            if (work.equals("set")) return FIELDS + ".<" + name(type) + ">setConstant";
            throw refused(unit, at, "a field with an array of enums has no native form yet: use a List");
        }
        if (type instanceof ArrayType) throw refused(unit, at, "an array in a field of native code is used where it is: read and write its elements, or copy it with clone()");
        return FIELDS + ".<" + name(type) + ">" + work + two;
    }

    private static TypeMirror part(TypeMirror type, int depth) {
        for (int index = 0; index < depth; index++) type = ((ArrayType) type).getComponentType();
        return type;
    }

    private String get(Unit unit, Tree at, Place place, Scope scope) { return get(unit, at, place, place.at.stream().map(index -> flat(unit, index, scope)).toList()); }

    private String get(Unit unit, Tree at, Place place, List<String> indexes) {
        if (place.object == null) return shared(unit, at, place.field) + "(" + (place.field.getModifiers().contains(Modifier.FINAL) ? "" : "false, " + zero(place.field.asType())) + ")";
        var type = part(place.field.asType(), indexes.size());
        if (indexes.isEmpty()) return use(unit, at, "get", type, false) + "(" + place.object + ", \"" + key(place.field) + "\")";
        return use(unit, at, "at", type, indexes.size() == 2) + "(" + place.object + ", \"" + key(place.field) + "\", " + String.join(", ", indexes) + ")";
    }

    private String put(Unit unit, Tree at, Place place, List<String> indexes, String value) {
        if (place.object == null) return shared(unit, at, place.field) + "(true, " + value + ")";
        var type = part(place.field.asType(), indexes.size());
        return use(unit, at, indexes.isEmpty() ? "set" : "put", type, indexes.size() == 2) + "(" + place.object + ", \"" + key(place.field) + "\", " + String.join("", indexes.stream().map(index -> index + ", ").toList()) + value + ")";
    }

    private static String zero(TypeMirror type) { return type.getKind() == TypeKind.BOOLEAN ? "false" : type.getKind().isPrimitive() ? "(" + type + ") 0" : "null"; }

    /** A field gets a value. */
    private String set(Unit unit, Tree at, Place place, ExpressionTree value, Scope scope) {
        var type = part(place.field.asType(), place.at.size());
        if (type instanceof ArrayType array && place.object != null) return row(unit, at, place, array, value, scope);
        return put(unit, at, place, place.at.stream().map(index -> flat(unit, index, scope)).toList(), flat(unit, value, scope));
    }

    /** A field gets an array: its elements belong to the field from here on. */
    private String row(Unit unit, Tree at, Place place, ArrayType type, ExpressionTree value, Scope scope) {
        value = bare(value);
        if (!place.at.isEmpty()) {
            boolean own = value instanceof com.sun.source.tree.NewArrayTree || value instanceof MethodInvocationTree;
            if (!own || place.at.size() != 1 || type.getComponentType() instanceof ArrayType) throw refused(unit, at, "a row of an array in a field gets a new array in native code: give it a copy with clone()");
            return use(unit, at, "fill", type.getComponentType(), true) + "(" + place.object + ", \"" + key(place.field) + "\", " + flat(unit, place.at.getFirst(), scope) + ", "
                    + (value instanceof com.sun.source.tree.NewArrayTree made && made.getType() == null ? "new " + name(type.getComponentType()) + "[] " : "") + flat(unit, value, scope) + ")";
        }
        String start = "(" + place.object + ", \"" + key(place.field) + "\", ";
        var part = type.getComponentType();
        if (value instanceof com.sun.source.tree.NewArrayTree made && made.getInitializers() == null) {
            boolean rows = part instanceof ArrayType;
            // new int[rows][]: the rows are empty until each gets its array.
            if (rows && made.getDimensions().size() == 1 && !(((ArrayType) part).getComponentType() instanceof ArrayType)) return use(unit, at, "fresh", ((ArrayType) part).getComponentType(), true) + start + flat(unit, made.getDimensions().getFirst(), scope) + ", 0)";
            if (rows && (made.getDimensions().size() != 2 || ((ArrayType) part).getComponentType() instanceof ArrayType)) throw refused(unit, at, "an array of arrays in a field is made with both lengths in native code: new int[rows][columns]");
            return use(unit, at, "fresh", rows ? ((ArrayType) part).getComponentType() : part, rows) + start + made.getDimensions().stream().map(size -> flat(unit, size, scope)).collect(Collectors.joining(", ")) + ")";
        }
        if (part instanceof ArrayType) throw refused(unit, at, "a field gets an array of arrays in native code as new int[rows][columns], and then its elements");
        boolean fresh = value instanceof com.sun.source.tree.NewArrayTree || value instanceof MethodInvocationTree;
        if (!fresh) throw refused(unit, at, "two names for one array have no native form: give the field a copy with clone()");
        if (!part.getKind().isPrimitive() && !part.toString().equals("java.lang.String")) throw refused(unit, at, "a field gets an array of objects in native code as new " + part + "[length], and then its elements");
        return use(unit, at, "fill", part, false) + start + (value instanceof com.sun.source.tree.NewArrayTree made && made.getType() == null ? "new " + name(part) + "[] " : "") + flat(unit, value, scope) + ")";
    }

    /** Whether a place only reads the array: a method of Java's library, or a loop over it. */
    private boolean copies(Unit unit, Tree tree) {
        var above = TreePaths.of(unit.tree, tree).getParentPath().getLeaf();
        if (above instanceof com.sun.source.tree.EnhancedForLoopTree loop) return loop.getExpression() == tree;
        if (above instanceof MemberSelectTree select) return select.getIdentifier().contentEquals("clone");
        if (above instanceof NewClassTree made) return typeOf(unit, made).toString().equals("java.lang.String");
        return above instanceof MethodInvocationTree call && element(unit, call) instanceof ExecutableElement target && switch (target.getEnclosingElement() + "." + target.getSimpleName()) {
            case "java.util.Arrays.toString", "java.util.Arrays.hashCode", "java.util.Arrays.equals", "java.util.Arrays.stream", "java.util.Arrays.copyOf", "java.util.Arrays.copyOfRange", "java.lang.String.valueOf", "java.lang.String.copyValueOf", "java.lang.String.join" -> true;
            default -> false;
        };
    }

    /** The arguments of a call as the method takes them: those of a variable number in one array. */
    private List<String> given(Unit unit, Tree call, ExecutableElement target, List<? extends ExpressionTree> arguments, Scope scope) {
        var all = arguments.stream().map(argument -> flat(unit, argument, scope)).collect(Collectors.toCollection(ArrayList::new));
        if (!target.isVarArgs()) return all;
        int last = target.getParameters().size() - 1;
        var type = target.getParameters().get(last).asType();
        if (arguments.size() == last + 1 && typeOf(unit, arguments.get(last)) instanceof ArrayType given && types.isAssignable(given, types.erasure(type))) return all;
        var made = new ArrayList<>(all.subList(0, last));
        made.add("new " + name(type) + " {" + String.join(", ", all.subList(last, all.size())) + "}");
        return made;
    }

    /** What a Comparator gives for two values: a lambda, or Comparator.comparingInt and its relatives. */
    private String compared(Unit unit, Tree at, ExpressionTree order, String one, String other, Scope scope) {
        if (bare(order) instanceof MethodInvocationTree call && element(unit, call) instanceof ExecutableElement target && target.getEnclosingElement().toString().equals("java.util.Comparator")) {
            String name = target.getSimpleName().toString();
            var given = call.getArguments();
            String box = switch (name) {
                case "comparingInt" -> "Integer";
                case "comparingLong" -> "Long";
                case "comparingDouble" -> "Double";
                default -> null;
            };
            if (box != null) return box + ".compare(" + apply(unit, at, given.getFirst(), List.of(one), scope) + ", " + apply(unit, at, given.getFirst(), List.of(other), scope) + ")";
            if (name.equals("comparing") && given.size() == 1) return "((Comparable<" + name(((DeclaredType) typeOf(unit, given.getFirst())).getTypeArguments().get(1)).replaceAll("^\\? (super|extends) ", "") + ">) " + apply(unit, at, given.getFirst(), List.of(one), scope) + ").compareTo(" + apply(unit, at, given.getFirst(), List.of(other), scope) + ")";
            if (call.getMethodSelect() instanceof MemberSelectTree select && name.equals("reversed")) return compared(unit, at, select.getExpression(), other, one, scope);
            throw refused(unit, order, "native code sorts rows with a lambda, comparingInt, comparingLong or comparingDouble");
        }
        return apply(unit, at, order, List.of(one, other), scope);
    }

    /** The method that has a static field. */
    private String shared(Unit from, Tree at, VariableElement field) {
        var owner = owners.get(field.getEnclosingElement());
        var type = plain.get(field.getEnclosingElement());
        var made = type == null ? owner : type.made;
        String name = "rjcStatic_" + field.getSimpleName();
        if (made.jvm.add(name)) {
            var tree = (VariableTree) trees.getTree(field);
            boolean last = field.getModifiers().contains(Modifier.FINAL);
            if (enumeration(field.asType())) throw refused(from, at, "a static field with an enum has no native form yet: keep its ordinal()");
            for (var unit : units) usedByJava(unit, field);
            var scope = new Scope(Map.of(), Map.of(), null, null);
            String first = null, kind = name(field.asType());
            if (tree.getInitializer() != null || last) {
                first = "rjcFirst_" + field.getSimpleName() + "()";
                // static { TABLE.put(...); }: part of the first value, when the block is about this one field.
                var blocks = new ArrayList<BlockTree>();
                for (var member : owner.type.getMembers()) if (member instanceof BlockTree block && block.isStatic() && !arrays(owner, block) && field.equals(about(owner, block))) blocks.add(block);
                var body = new StringBuilder();
                String value = tree.getInitializer() == null ? null : flat(owner, tree.getInitializer(), scope);
                if (blocks.isEmpty()) body.append("return ").append(value).append(";");
                else {
                    body.append(kind).append(" rjc_first").append(value == null ? "" : " = " + value).append("; ");
                    for (var block : blocks) body.append(flat(owner, block, scope.with(field, "rjc_first")).replaceFirst("^static\\s*", "")).append(" ");
                    body.append("return rjc_first;");
                }
                add(made, tree, "static " + kind + " " + first + " { " + body + " }");
            }
            boolean primitive = field.asType().getKind().isPrimitive();
            if (last) add(made, tree, "static " + kind + " " + name + "() { return " + (primitive ? FIELDS + ".shared" + title(kind) + "(false, " + zero(field.asType()) : FIELDS + ".<" + kind + ">only(" + first) + (primitive ? ", " + first : "") + "); }");
            else {
                if (first != null && !primitive) {
                    // The first value of a field that may hold null.
                    add(made, tree, "static " + kind + " rjcBegin_" + field.getSimpleName() + "() { if (rjcNever()) return null; return " + first + "; }");
                    if (made.jvm.add("rjcNever")) add(made, tree, "static boolean rjcNever() { return false; }");
                    first = "rjcBegin_" + field.getSimpleName() + "()";
                }
                add(made, tree, "static " + kind + " " + name + "(boolean write, " + kind + " value) { return " + FIELDS + "." + (primitive ? "shared" + title(kind) : "<" + kind + ">shared") + "(write, value, " + (first == null ? zero(field.asType()) : first) + "); }");
            }
        }
        return (type != null ? type.holder + "." : owner == from ? "" : owner.symbol.getQualifiedName() + ".") + name;
    }

    /** The one static field that a static block writes or changes. */
    private Element about(Unit unit, BlockTree block) {
        var found = new java.util.LinkedHashSet<Element>();
        new TreeScanner<Void, Void>() {
            @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                if (stored(element(unit, name))) found.add(element(unit, name));
                return null;
            }
        }.scan(block, null);
        if (found.size() != 1) throw refused(unit, block, "a static block of native code gives one static field its value");
        return found.getFirst();
    }

    private void usedByJava(Unit unit, VariableElement field) {
        for (var member : unit.type.getMembers()) {
            if (!(member instanceof MethodTree method) || !jvm(method.getModifiers())) continue;
            new TreeScanner<Void, Void>() {
                @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                    if (field.equals(element(unit, name))) throw refused(unit, name, "native code and Java code both use the static field " + field.getSimpleName() + ", and native code has its own: give Java a native method that reads or writes it");
                    return null;
                }
            }.scan(method, null);
        }
    }

    /** The method that takes and gives back a lock. */
    private String lock(Unit made, Tree at, String name) {
        if (made.jvm.add("rjcLock_" + name)) add(made, at, "static void rjcLock_" + name + "(boolean enter) { " + FIELDS + ".lock(enter); }");
        return "rjcLock_" + name;
    }

    /** Whether evaluating an expression twice is the same as once. */
    private boolean simple(Unit unit, Tree tree) {
        if (tree == null) return true;
        boolean[] simple = {true};
        new TreeScanner<Void, Void>() {
            @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) { simple[0] = false; return null; }
            @Override public Void visitNewClass(NewClassTree made, Void ignored) { simple[0] = false; return null; }
            @Override public Void visitAssignment(AssignmentTree write, Void ignored) { simple[0] = false; return null; }
            @Override public Void visitCompoundAssignment(CompoundAssignmentTree write, Void ignored) { simple[0] = false; return null; }
            @Override public Void visitUnary(UnaryTree one, Void ignored) {
                simple[0] &= !one.getKind().name().contains("CREMENT");
                return super.visitUnary(one, ignored);
            }
        }.scan(tree, null);
        return simple[0];
    }

    /** An assignment to a field, also with an operation; null when it is to something else. value: null for a step. */
    private String write(Unit unit, ExpressionTree whole, ExpressionTree to, String operation, ExpressionTree value, boolean before, Scope scope) {
        var place = place(unit, to, scope);
        if (place == null) return null;
        boolean statement = TreePaths.of(unit.tree, whole).getParentPath().getLeaf() instanceof ExpressionStatementTree;
        var type = part(place.field.asType(), place.at.size());
        if (statement && operation == null) return set(unit, whole, place, value, scope);
        String cast = type.getKind().isPrimitive() ? "(" + type + ") " : "";
        boolean box = !type.getKind().isPrimitive() && unboxed(type);
        if (box) cast = "(" + types.unboxedType(type) + ") ";
        if (place.object == null && operation == null) return put(unit, whole, place, List.of(), flat(unit, value, scope));
        boolean again = simple(unit, place.tree) && place.at.stream().allMatch(index -> simple(unit, index));
        String given = value == null ? "1" : "(" + flat(unit, value, scope) + ")";
        if (statement && again) {
            var indexes = place.at.stream().map(index -> flat(unit, index, scope)).toList();
            return put(unit, whole, place, indexes, cast + "(" + get(unit, whole, place, indexes) + " " + operation + " " + given + ")");
        }
        if (operation != null && value != null && !simple(unit, value)) throw refused(unit, whole, "the value of this assignment runs code between reading and writing the field: give it a variable first");
        if (type instanceof ArrayType) throw refused(unit, whole, "an array is given to a field in a statement of its own in native code");
        // A method does it, which gets the object and the places once.
        String name = "rjcWrite_" + count++, kind = name(type);
        var parameters = new ArrayList<String>();
        var arguments = new ArrayList<String>();
        var indexes = new ArrayList<String>();
        String object = place.object == null ? null : "object";
        if (object != null) {
            parameters.add(holderOf(place.field) + " object");
            arguments.add(place.object);
        }
        for (var index : place.at) {
            indexes.add("at" + indexes.size());
            parameters.add("int at" + (indexes.size() - 1));
            arguments.add(flat(unit, index, scope));
        }
        if (value != null) {
            var takes = operation == null ? type : typeOf(unit, value);
            parameters.add((takes.getKind() == TypeKind.NULL ? kind : name(takes)) + " value");
            arguments.add(flat(unit, value, scope));
        }
        var inside = new Place(place.field, object, List.of(), null);
        String body = operation == null ? put(unit, whole, inside, indexes, "value") + "; return value;"
                : kind + " old = " + get(unit, whole, inside, indexes) + "; " + kind + " now = " + cast + "(old " + operation + " " + (value == null ? "1" : "value") + "); " + put(unit, whole, inside, indexes, "now") + "; return " + (before ? "old" : "now") + ";";
        return helperOf(unit, whole, "static " + kind + " " + name + "(" + String.join(", ", parameters) + ") { " + body + " }", name) + "(" + String.join(", ", arguments) + ")";
    }

    /** Adds a method to the class whose text is being written. */
    private String helperOf(Unit unit, Tree at, String method, String name) {
        add(unit, at, method);
        return name;
    }

    // ---- Calls on objects ----

    /** The method that runs for an object of a class. */
    private ExecutableElement implementation(TypeElement type, ExecutableElement method) {
        for (var at = type; at != null; at = at.getSuperclass() instanceof DeclaredType above ? (TypeElement) above.asElement() : null) {
            for (var member : at.getEnclosedElements()) {
                if (member instanceof ExecutableElement one && one.getKind() == ElementKind.METHOD && !one.getModifiers().contains(Modifier.ABSTRACT) && (one.equals(method) || elements.overrides(one, method, type))) return one;
            }
        }
        for (var above : interfaces(type.asType())) {
            for (var member : above.getEnclosedElements()) {
                if (member instanceof ExecutableElement one && one.isDefault() && (one.equals(method) || elements.overrides(one, method, type))) return one;
            }
        }
        return method.getModifiers().contains(Modifier.ABSTRACT) ? null : method;
    }

    private List<TypeElement> interfaces(TypeMirror type) {
        var found = new ArrayList<TypeElement>();
        for (var above : types.directSupertypes(type)) {
            var element = (TypeElement) ((DeclaredType) above).asElement();
            if (element.getKind() == ElementKind.INTERFACE) found.add(element);
            found.addAll(interfaces(above));
        }
        return found;
    }

    private List<TypeElement> objects(TypeMirror type) { return kinds.stream().filter(kind -> types.isSubtype(kind.asType(), types.erasure(type))).toList(); }

    /** What a call of a method on an object of a static type calls. */
    private String dispatch(Unit unit, Tree at, TypeElement type, ExecutableElement method) {
        var chosen = new LinkedHashMap<ExecutableElement, List<TypeElement>>();
        for (var kind : objects(type.asType())) chosen.computeIfAbsent(implementation(kind, method), ignored -> new ArrayList<>()).add(kind);
        if (chosen.isEmpty()) {
            // Only null has this type.
            var own = plain.get(type);
            String name = "rjcNone_" + type.getSimpleName().toString().replace('$', '_') + "_" + method.getEnclosingElement().getEnclosedElements().indexOf(method);
            if (own.made.jvm.add(name)) {
                add(own.made, at, "static " + name(method.getReturnType()) + " " + name + "(" + type.getQualifiedName() + " " + SELF + method.getParameters().stream().map(parameter -> ", " + name(parameter.asType()) + " " + parameter.getSimpleName()).collect(Collectors.joining()) + ") { throw new NullPointerException(); }");
            }
            return own.holder + "." + name;
        }
        for (var one : chosen.keySet()) if (one == null || !plain.containsKey(one.getEnclosingElement())) throw refused(unit, at, "native code has no form of " + method.getSimpleName() + " here");
        if (chosen.size() == 1 && types.isSubtype(type.asType(), chosen.keySet().iterator().next().getEnclosingElement().asType())) return called(chosen.keySet().iterator().next());
        var own = plain.get(type);
        String name = "rjcDyn_" + ((TypeElement) method.getEnclosingElement()).getSimpleName().toString().replace('$', '_') + "_" + method.getSimpleName() + "_" + method.getEnclosingElement().getEnclosedElements().indexOf(method);
        if (own.made.jvm.add(name)) {
            boolean gives = method.getReturnType().getKind() != TypeKind.VOID;
            var text = new StringBuilder("static " + name(method.getReturnType()) + " " + name + "(" + type.getQualifiedName() + " " + SELF
                    + method.getParameters().stream().map(parameter -> ", " + (equalsOf(method) ? root(own.family, unit, at) : name(parameter.asType())) + " " + parameter.getSimpleName()).collect(Collectors.joining()) + ") { int kind = " + FIELDS + ".kind(" + SELF + "); ");
            var last = new ArrayList<>(chosen.keySet()).getLast();
            chosen.forEach((one, kinds) -> {
                String call = called(one) + "(" + FIELDS + ".<" + ((TypeElement) one.getEnclosingElement()).getQualifiedName() + ">as(" + SELF + ")" + method.getParameters().stream().map(parameter -> ", " + parameter.getSimpleName()).collect(Collectors.joining()) + ")";
                String test = one == last ? "" : "if (" + is(kinds) + ") ";
                text.append(test).append("{ ").append(gives ? "return " + call + ";" : call + "; return;").append(" } ");
            });
            add(own.made, at, text.append("}").toString());
        }
        return own.holder + "." + name;
    }

    private String is(List<TypeElement> chosen) { return chosen.stream().map(kind -> "kind == " + kinds.indexOf(kind)).collect(Collectors.joining(" || ")); }

    /** equals, hashCode, toString or compareTo of a family, for all of its classes; null when no class has its own. */
    private String common(Unit unit, Tree at, Plain type, String work) {
        var family = type.family;
        String method = switch (work) {
            case "Equals" -> "equals";
            case "Hash" -> "hashCode";
            case "Text" -> "toString";
            default -> "compareTo";
        };
        var own = new HashMap<TypeElement, ExecutableElement>();
        for (var kind : objects(family)) {
            for (var above = kind; above != null && plain.containsKey(above) && !own.containsKey(kind); above = above.getSuperclass() instanceof DeclaredType up ? (TypeElement) up.asElement() : null) {
                for (var member : above.getEnclosedElements()) {
                    if (member instanceof ExecutableElement one && one.getSimpleName().contentEquals(method) && one.getParameters().size() == (work.equals("Equals") || work.equals("Order") ? 1 : 0) && (!work.equals("Equals") || equalsOf(one))
                            && !one.getModifiers().contains(Modifier.ABSTRACT) && authored(one)) own.put(kind, one);
                }
            }
        }
        var records = work.equals("Order") ? List.<TypeElement>of() : objects(family).stream().filter(kind -> kind.getKind() == ElementKind.RECORD && !own.containsKey(kind)).toList();
        if (own.isEmpty() && records.isEmpty()) return null;
        var holder = plain.get(family.types.getFirst());
        String name = "rjc" + work + "_" + family.number;
        if (family.made.add(work)) {
            String root = root(family, unit, at);
            boolean two = work.equals("Equals") || work.equals("Order");
            var text = new StringBuilder("static " + (work.equals("Equals") ? "boolean " : work.equals("Text") ? "String " : "int ") + name + "(" + root + " one" + (two ? ", " + root + " other" : "") + ") { int kind = " + FIELDS + ".kind(one); ");
            own.forEach((kind, one) -> text.append("if (kind == ").append(kinds.indexOf(kind)).append(") return ").append(called(one)).append("(").append(FIELDS).append(".<").append(((TypeElement) one.getEnclosingElement()).getQualifiedName()).append(">as(one)")
                    .append(two ? work.equals("Order") ? ", " + FIELDS + ".<" + name(one.getParameters().getFirst().asType()) + ">as(other)" : ", other" : "").append("); "));
            for (var kind : records) {
                String of = name(kind.asType()), given = plain.get(kind).holder + ".rjcGiven" + work;
                text.append("if (kind == ").append(kinds.indexOf(kind)).append(") return ").append(two ? is(unit, at, kind.asType(), "other") + " && " : "").append(given).append("(").append(as(kind.asType(), "one")).append(two ? ", " + as(kind.asType(), "other") : "").append("); ");
                var parts = new ArrayList<String>();
                String hash = "0";
                for (var component : kind.getRecordComponents()) {
                    String value = get(unit, at, new Place(field(component), "one", List.of(), null), List.of()), other = get(unit, at, new Place(field(component), "other", List.of(), null), List.of());
                    var type1 = component.asType();
                    if (work.equals("Equals")) parts.add(enumeration(type1) ? "(" + value + " == " + other + ")" : same(plain.get(kind).made, at, type1, value, other));
                    if (work.equals("Hash")) hash = "(31 * " + hash + " + " + (enumeration(type1) ? value + ".ordinal()" : hash(plain.get(kind).made, at, type1, value)) + ")";
                    if (work.equals("Text")) parts.add("\"" + (parts.isEmpty() ? "" : ", ") + component.getSimpleName() + "=\" + " + say(plain.get(kind).made, at, type1, value));
                }
                String simple = kind.getSimpleName().toString();
                simple = OpenTypes.said(simple.substring(simple.lastIndexOf('$') + 1));
                add(plain.get(kind).made, at, "static " + (work.equals("Equals") ? "boolean" : work.equals("Text") ? "String" : "int") + " rjcGiven" + work + "(" + of + " one" + (two ? ", " + of + " other" : "") + ") { return "
                        + (work.equals("Equals") ? parts.isEmpty() ? "true" : String.join(" && ", parts) : work.equals("Hash") ? hash : "\"" + simple + "[\" + " + String.join(" + ", parts) + (parts.isEmpty() ? "" : " + ") + "\"]\"") + "; }");
            }
            text.append(switch (work) {
                case "Equals" -> "return one == other;";
                case "Text" -> "throw new UnsupportedOperationException(\"the text of an object without a toString() of its own\");";
                case "Hash" -> "return System.identityHashCode(one);".isEmpty() ? "" : "return " + (own.size() + records.size() == objects(family).size() ? "0" : "kind") + ";";
                default -> "throw new ClassCastException();";
            });
            add(holder.made, at, text + " }");
        }
        return holder.holder + "." + name;
    }

    private List<TypeElement> objects(Family family) { return kinds.stream().filter(family.types::contains).toList(); }

    /** The text of an object, as + gives it. */
    private String said(Unit unit, ExpressionTree tree, Scope scope) {
        var type = plain(typeOf(unit, tree));
        if (type != null) return said(unit, tree, type, object(unit, tree, scope));
        return view(unit, tree, scope) instanceof String view ? view : say(unit, tree, typeOf(unit, tree), flat(unit, tree, scope));
    }

    /** Whether Java writes the text of a value at this place. */
    private boolean texted(Unit unit, Tree tree) {
        var path = TreePaths.of(unit.tree, tree).getParentPath();
        while (path.getLeaf() instanceof ParenthesizedTree) path = path.getParentPath();
        return switch (path.getLeaf()) {
            case com.sun.source.tree.BinaryTree both -> both.getKind() == Tree.Kind.PLUS;
            case com.sun.source.tree.CompoundAssignmentTree write -> write.getKind() == Tree.Kind.PLUS_ASSIGNMENT && within(write.getExpression(), tree);
            case MethodInvocationTree call when element(unit, call) instanceof ExecutableElement target && call.getArguments().stream().anyMatch(argument -> within(argument, tree)) ->
                    switch (target.getEnclosingElement() + "." + target.getSimpleName()) {
                        case "java.lang.StringBuilder.append", "java.lang.StringBuffer.append", "java.lang.AbstractStringBuilder.append", "java.lang.String.valueOf", "java.lang.String.format", "java.lang.String.formatted",
                             "java.io.PrintStream.println", "java.io.PrintStream.print", "java.io.PrintStream.printf", "java.io.PrintStream.format" -> true;
                        default -> false;
                    };
            default -> false;
        };
    }

    private static boolean within(Tree around, Tree tree) { return around == tree || around instanceof ParenthesizedTree group && within(group.getExpression(), tree); }

    /** The record whose text is more than javac's for numbers and Strings; null for every other type. */
    private TypeElement writes(TypeMirror type) {
        return type instanceof DeclaredType declared && declared.asElement() instanceof TypeElement record && record.getKind() == ElementKind.RECORD && owners.containsKey(record) && !plain.containsKey(record) && hard(record, new HashSet<>()) ? record : null;
    }

    private boolean authored(TypeElement record) { return record.getEnclosedElements().stream().anyMatch(member -> member instanceof ExecutableElement method && method.getSimpleName().contentEquals("toString") && method.getParameters().isEmpty() && authored(method)); }

    private boolean hard(TypeElement record, Set<Element> seen) {
        if (!seen.add(record)) return true;
        if (authored(record)) return true;
        for (var component : record.getRecordComponents()) {
            var type = component.asType();
            if (type.getKind().isPrimitive() || type.toString().equals("java.lang.String")) continue;
            if (type instanceof DeclaredType declared && declared.asElement() instanceof TypeElement nested && nested.getKind() == ElementKind.RECORD && owners.containsKey(nested) && !hard(nested, seen)) continue;
            return true;
        }
        return false;
    }

    /** The method that writes the text of a record. */
    private String textOf(Unit unit, Tree at, TypeElement record) {
        String simple = record.getSimpleName().toString().substring(record.getSimpleName().toString().lastIndexOf('$') + 1), name = "rjcRecord_" + record.getSimpleName().toString().replace('$', '_');
        if (unit.jvm.add(name)) {
            String body;
            if (authored(record)) body = "one.toString()";
            else {
                var parts = new ArrayList<String>();
                for (var component : record.getRecordComponents()) {
                    String value = "one." + component.getSimpleName() + "()";
                    parts.add("\"" + (parts.isEmpty() ? "" : ", ") + component.getSimpleName() + "=\" + " + say(unit, at, component.asType(), value));
                }
                body = "\"" + OpenTypes.said(simple) + "[\" + " + String.join(" + ", parts) + (parts.isEmpty() ? "" : " + ") + "\"]\"";
            }
            add(unit, at, "private static String " + name + "(" + record.getQualifiedName() + " one) { return one == null ? \"null\" : " + body + "; }");
        }
        return name;
    }

    /** The text of a value: + in native code writes numbers, Strings, objects and collections of these; the others have a method here. */
    private String say(Unit unit, Tree at, TypeMirror type, String value) {
        if (plain(type) != null) return said(unit, at, plain(type), value);
        if (writes(type) instanceof TypeElement record) return textOf(unit, at, record) + "(" + value + ")";
        if (!(type instanceof DeclaredType declared) || !deep(type, new HashSet<>())) return value;
        var element = (TypeElement) declared.asElement();
        if (element.getKind() == ElementKind.ENUM) return value;
        String shown = name(type), name = "rjcWritten_" + word(shown);
        if (element.getKind() == ElementKind.INTERFACE && owners.containsKey(element)) {
            if (unit.jvm.add(name)) {
                var text = new StringBuilder("private static String " + name + "(" + shown + " one) { ");
                for (var record : records(element)) text.append("if (one instanceof ").append(record.symbol.getQualifiedName()).append(" it) return \"\" + ").append(say(unit, at, record.symbol.asType(), "it")).append("; ");
                add(unit, at, text.append("return \"null\"; }").toString());
            }
            return name + "(" + value + ")";
        }
        if (!collection(type)) return value;
        if (unit.jvm.add(name)) {
            boolean map = types.isSubtype(types.erasure(type), types.erasure(elements.getTypeElement("java.util.Map").asType()));
            add(unit, at, "private static String " + name + "(" + shown + " all) { java.util.StringJoiner text = new java.util.StringJoiner(\", \", \"" + (map ? "{" : "[") + "\", \"" + (map ? "}" : "]") + "\"); " + (map
                    ? "for (java.util.Map.Entry<" + name(declared.getTypeArguments().get(0)) + ", " + name(declared.getTypeArguments().get(1)) + "> one : all.entrySet()) text.add(\"\" + " + say(unit, at, bound(declared.getTypeArguments().get(0)), "one.getKey()") + " + \"=\" + " + say(unit, at, bound(declared.getTypeArguments().get(1)), "one.getValue()") + "); "
                    : "for (" + name(declared.getTypeArguments().getFirst()) + " one : all) text.add(\"\" + " + say(unit, at, bound(declared.getTypeArguments().getFirst()), "one") + "); ") + "return text.toString(); }");
        }
        return name + "(" + value + ")";
    }

    private boolean collection(TypeMirror type) {
        return type instanceof DeclaredType declared && !declared.getTypeArguments().isEmpty() && ((TypeElement) declared.asElement()).getQualifiedName().toString().startsWith("java.util.")
                && (types.isSubtype(types.erasure(type), types.erasure(elements.getTypeElement("java.util.Collection").asType())) || types.isSubtype(types.erasure(type), types.erasure(elements.getTypeElement("java.util.Map").asType())));
    }

    /** Whether the text of a value has an enum or a record with a text of its own somewhere inside. */
    private boolean deep(TypeMirror type, Set<Element> seen) {
        if (!(type instanceof DeclaredType declared) || plain(type) != null) return false;
        var element = (TypeElement) declared.asElement();
        if (element.getKind() == ElementKind.ENUM) return true;
        if (element.getKind() == ElementKind.RECORD && owners.containsKey(element)) return hard(element, seen);
        if (element.getKind() == ElementKind.INTERFACE && owners.containsKey(element)) return records(element).stream().anyMatch(record -> hard(record.symbol, seen));
        return collection(type) && declared.getTypeArguments().stream().anyMatch(argument -> deep(bound(argument), seen));
    }

    /** The text of m.keySet() or m.values(), which are no collections of their own in native code. */
    private String view(Unit unit, ExpressionTree tree, Scope scope) {
        if (!(bare(tree) instanceof MethodInvocationTree call) || !(call.getMethodSelect() instanceof MemberSelectTree select) || !call.getArguments().isEmpty() || !Set.of("keySet", "values", "entrySet").contains(select.getIdentifier().toString())
                || !(typeOf(unit, select.getExpression()) instanceof DeclaredType map) || !collection(map) || map.getTypeArguments().size() != 2 || !deep(map, new HashSet<>()) && bare(select.getExpression()) instanceof IdentifierTree local && element(unit, local).getKind() != ElementKind.FIELD) return null;
        String what = select.getIdentifier().toString(), name = "rjcWritten_" + what + "_" + word(name(map)), key = name(map.getTypeArguments().get(0)), value = name(map.getTypeArguments().get(1));
        if (unit.jvm.add(name)) {
            String first = say(unit, tree, bound(map.getTypeArguments().get(0)), "one.getKey()"), second = say(unit, tree, bound(map.getTypeArguments().get(1)), "one.getValue()");
            add(unit, tree, "private static String " + name + "(" + name(map) + " all) { java.util.StringJoiner text = new java.util.StringJoiner(\", \", \"[\", \"]\"); for (java.util.Map.Entry<" + key + ", " + value + "> one : all.entrySet()) text.add(\"\" + "
                    + (what.equals("keySet") ? first : what.equals("values") ? second : first + " + \"=\" + " + second) + "); return text.toString(); }");
        }
        return name + "(" + flat(unit, select.getExpression(), scope) + ")";
    }

    private String said(Unit unit, Tree tree, Plain type, String value) {
        String method = common(unit, tree, type, "Text");
        if (method == null) throw refused(unit, tree, "this class has no toString(): Java writes a number that is another one in every run");
        String name = "rjcSaid_" + type.family.number;
        var holder = plain.get(type.family.types.getFirst());
        if (holder.made.jvm.add(name)) add(holder.made, tree, "static String " + name + "(" + root(type.family, unit, tree) + " one) { return one == null ? \"null\" : " + method + "(one); }");
        return holder.holder + "." + name + "(" + value + ")";
    }

    private String cast(Unit unit, com.sun.source.tree.TypeCastTree cast, Scope scope) {
        var type = plain(typeOf(unit, cast.getType()));
        if (type == null) return null;
        String name = "rjcCast_" + type.unit.symbol.getSimpleName().toString().replace('$', '_'), root = root(type.family, unit, cast), wanted = type.unit.symbol.getQualifiedName().toString();
        if (type.made.jvm.add(name)) {
            add(type.made, cast, "static " + wanted + " " + name + "(" + root + " one) { if (one == null) return null; int kind = " + FIELDS + ".kind(one); if (!(" + is(objects(type.unit.symbol.asType())) + ")) throw new ClassCastException(\"class "
                    + objects(type.family).getFirst().getQualifiedName() + " cannot be cast to class " + wanted + "\"); return " + FIELDS + ".<" + wanted + ">as(one); }");
        }
        return type.holder + "." + name + "(" + object(unit, cast.getExpression(), scope) + ")";
    }

    /** object.getClass().getSimpleName(): the name of the class that the object has. */
    private String className(Unit unit, MethodInvocationTree call, ExecutableElement target, Scope scope) {
        String name = target.getSimpleName().toString();
        if (!target.getEnclosingElement().toString().equals("java.lang.Class") || !Set.of("getSimpleName", "getName", "getTypeName").contains(name) || !(call.getMethodSelect() instanceof MemberSelectTree select)
                || !(bare(select.getExpression()) instanceof MethodInvocationTree inner) || !(element(unit, inner) instanceof ExecutableElement of) || !of.getSimpleName().contentEquals("getClass")) return null;
        var on = inner.getMethodSelect() instanceof MemberSelectTree member ? member.getExpression() : null;
        var type = on == null ? scope.self == null ? null : plain.get(scope.self) : plain(typeOf(unit, on));
        if (type == null) return null;
        boolean simple = name.equals("getSimpleName");
        String made = "rjcClass" + (simple ? "Simple_" : "_") + type.family.number;
        if (unit.jvm.add(made)) {
            var text = new StringBuilder("private static String " + made + "(" + root(type.family, unit, call) + " one) { int kind = " + FIELDS + ".kind(one); ");
            for (var one : objects(type.family)) {
                String full = OpenTypes.said(one.getQualifiedName().toString()), last = full.substring(Math.max(full.lastIndexOf('$'), full.lastIndexOf('.')) + 1);
                text.append("if (").append(is(List.of(one))).append(") return \"").append(simple ? last.matches("\\d+") ? "" : last : full.replaceAll("\\$(\\d+)\\$", "\\$$1")).append("\"; ");
            }
            add(unit, call, text + "throw new IllegalStateException(); }");
        }
        return made + "(" + (on == null ? selfName(scope) : object(unit, on, scope)) + ")";
    }

    /** A call of a method of a plain class, or on an object of one; null for another call. */
    private String objectCall(Unit unit, MethodInvocationTree call, ExecutableElement target, Scope scope) {
        if (className(unit, call, target, scope) instanceof String known) return known;
        var select = call.getMethodSelect() instanceof MemberSelectTree member ? member : null;
        String name = target.getSimpleName().toString();
        // The clone of an array in a field is the copy that every reading of it whole gives.
        if (select != null && name.equals("clone") && typeOf(unit, select.getExpression()) instanceof ArrayType && place(unit, bare(select.getExpression()), scope) instanceof Place place && place.object != null) return flat(unit, select.getExpression(), scope);
        if (target.getModifiers().contains(Modifier.STATIC)) {
            if (!plain.containsKey(target.getEnclosingElement()) || target.getParameters().stream().anyMatch(parameter -> function(parameter.asType()) != null)) return null;
            var arguments = call.getArguments().stream().map(argument -> flat(unit, argument, scope)).collect(Collectors.toCollection(ArrayList::new));
            return plain.get(target.getEnclosingElement()).holder + "." + name + "(" + String.join(", ", arguments) + ")";
        }
        var type = select == null ? scope.self != null && plain.containsKey(target.getEnclosingElement()) || scope.self != null && target.getEnclosingElement().toString().equals("java.lang.Object") ? plain.get(scope.self) : null : plain(typeOf(unit, select.getExpression()));
        if (type == null) {
            // equals(Object o): o is one of the family.
            return null;
        }
        if (plain.containsKey(target.getEnclosingElement()) && target.getParameters().stream().anyMatch(parameter -> function(parameter.asType()) != null)) return objectForm(unit, call, target, type, select, scope);
        var arguments = given(unit, call, target, call.getArguments(), scope);
        String object = select == null ? selfName(scope) : object(unit, select.getExpression(), scope);
        if (select != null && select.getExpression().toString().equals("super")) {
            if (!plain.containsKey(target.getEnclosingElement())) {
                if (name.equals("equals")) return "(" + object + " == " + arguments.getFirst() + ")";
                throw refused(unit, call, "super." + name + "() of Object has no native form");
            }
            arguments.addFirst(object);
            return called(target) + "(" + String.join(", ", arguments) + ")";
        }
        if (name.equals("getClass") && TreePaths.of(unit.tree, call).getParentPath().getLeaf() instanceof MemberSelectTree) throw refused(unit, call, "of a class native code knows getSimpleName() and getName()");
        if (name.equals("getClass")) return FIELDS + ".kind(" + object + ")";
        String work = name.equals("equals") && target.getParameters().size() == 1 && equalsOf(target) ? "Equals" : name.equals("hashCode") && arguments.isEmpty() ? "Hash" : name.equals("toString") && arguments.isEmpty() ? "Text" : null;
        if (work != null) {
            String method = common(unit, call, type, work);
            if (method == null) {
                if (work.equals("Equals")) return "(" + object + " == " + arguments.getFirst() + ")";
                throw refused(unit, call, "this class has no " + name + "() of its own: Java gives a number that is another one in every run");
            }
            arguments.addFirst(object);
            return method + "(" + String.join(", ", arguments) + ")";
        }
        arguments.addFirst(object);
        return dispatch(unit, call, type.unit.symbol, target) + "(" + String.join(", ", arguments) + ")";
    }

    /** The form of an object's method for the functions that a call gives it. */
    private String objectForm(Unit unit, MethodInvocationTree call, ExecutableElement target, Plain type, MemberSelectTree select, Scope scope) {
        var chosen = objects(type.unit.symbol.asType()).stream().map(kind -> implementation(kind, target)).distinct().toList();
        if (target.isVarArgs() || chosen.size() != 1 || chosen.getFirst() == null) throw refused(unit, call, "a method that takes a function and that several classes have is not written for each function yet");
        var real = chosen.getFirst();
        var owner = plain.get(real.getEnclosingElement());
        var method = trees.getTree(real);
        var given = new LinkedHashMap<Element, Fn>();
        var key = new StringBuilder("object " + real.getEnclosingElement() + "." + real);
        var arguments = new ArrayList<String>();
        arguments.add(select == null ? selfName(scope) : object(unit, select.getExpression(), scope));
        for (int index = 0; index < call.getArguments().size(); index++) {
            var argument = call.getArguments().get(index);
            if (function(real.getParameters().get(index).asType()) == null) {
                arguments.add(flat(unit, argument, scope));
                continue;
            }
            var function = held(unit, argument, scope);
            if (function == null) throw refused(unit, argument, "native code makes a form of the method for each function: give it a lambda, a method reference or a variable that has one");
            given.put(real.getParameters().get(index), function);
            key.append(' ').append(function.id);
        }
        var captured = new Captured();
        for (var function : given.values()) captured.read(function.unit, function.tree, function.scope);
        if (captured.instance) throw refused(unit, call, "a lambda that uses the object is not given to a method in native code yet: give the values that it needs");
        String name = special.get(key.toString());
        if (name == null) {
            name = "rjcForm_" + real.getSimpleName() + "_" + count++;
            special.put(key.toString(), name);
            var renamed = new HashMap<Element, String>();
            var parameters = new ArrayList<String>(List.of(owner.unit.symbol.getQualifiedName() + " " + SELF));
            for (var parameter : real.getParameters()) if (!given.containsKey(parameter)) parameters.add(name(parameter.asType()) + " " + parameter.getSimpleName());
            for (var variable : captured.variables.keySet()) {
                String fresh = "rjc_c" + count++;
                renamed.put(variable, fresh);
                parameters.add(name(variable.asType()) + " " + fresh);
            }
            var functions = new HashMap<Element, Fn>();
            given.forEach((parameter, function) -> {
                var names = new HashMap<>(function.scope.names);
                names.putAll(renamed);
                functions.put(parameter, new Fn(function.tree, function.unit, new Scope(names, function.scope.functions, function.scope.method, function.scope.self), function.id));
            });
            var names = new HashMap<Element, String>(renamed);
            names.remove(owner.unit.symbol);
            String body = flat(owner.unit, method.getBody(), new Scope(names, functions, method, owner.unit.symbol));
            add(owner.made, call, "static " + name(real.getReturnType()) + " " + name + "(" + String.join(", ", parameters) + ") " + body);
        }
        for (var entry : captured.variables.entrySet()) arguments.add(entry.getValue());
        return owner.holder + "." + name + "(" + String.join(", ", arguments) + ")";
    }

    /** What stands for the parts of a program that name fields and objects; null for another tree. */
    private String object(Unit unit, Tree tree, Scope scope) {
        switch (tree) {
            case IdentifierTree name when scope.self != null && name.getName().contentEquals("this") -> { return selfName(scope); }
            case MemberReferenceTree reference when element(unit, reference) instanceof ExecutableElement target && plain.containsKey(target.getEnclosingElement()) && function(typeOf(unit, reference)) instanceof ExecutableElement wanted -> {
                var names = wanted.getParameters().stream().map(parameter -> fresh("a")).toList();
                boolean typed = target.getKind() == ElementKind.METHOD && !target.getModifiers().contains(Modifier.STATIC) && names.size() == 1 && target.getParameters().isEmpty();
                return "(" + (typed ? name(typeOf(unit, reference.getQualifierExpression())) + " " : "") + String.join(", ", names) + ") -> " + apply(unit, reference, reference, names, scope);
            }
            case IdentifierTree name when bindings.containsKey(element(unit, name)) -> { return bindings.get(element(unit, name)); }
            case AssignmentTree write -> { return write(unit, write, write.getVariable(), null, write.getExpression(), false, scope); }
            case CompoundAssignmentTree write -> {
                String sign = switch (write.getKind()) {
                    case PLUS_ASSIGNMENT -> "+";
                    case MINUS_ASSIGNMENT -> "-";
                    case MULTIPLY_ASSIGNMENT -> "*";
                    case DIVIDE_ASSIGNMENT -> "/";
                    case REMAINDER_ASSIGNMENT -> "%";
                    case AND_ASSIGNMENT -> "&";
                    case OR_ASSIGNMENT -> "|";
                    case XOR_ASSIGNMENT -> "^";
                    case LEFT_SHIFT_ASSIGNMENT -> "<<";
                    case RIGHT_SHIFT_ASSIGNMENT -> ">>";
                    default -> ">>>";
                };
                return write(unit, write, write.getVariable(), sign, write.getExpression(), false, scope);
            }
            case UnaryTree one when one.getKind().name().contains("CREMENT") -> { return write(unit, one, one.getExpression(), one.getKind().name().contains("INCREMENT") ? "+" : "-", null, one.getKind().name().startsWith("POSTFIX"), scope); }
            case com.sun.source.tree.InstanceOfTree test -> { return instanceOf(unit, test, scope); }
            case com.sun.source.tree.TypeCastTree cast -> { return cast(unit, cast, scope); }
            case com.sun.source.tree.YieldTree given when yields.contains(given) -> { return "return " + flat(unit, given.getValue(), scope) + ";"; }
            case com.sun.source.tree.SwitchExpressionTree choice when plain(typeOf(unit, bare(choice.getExpression()))) != null -> { return choose(unit, choice, scope); }
            case com.sun.source.tree.SwitchTree choice when plain(typeOf(unit, bare(choice.getExpression()))) != null -> { return choose(unit, choice, scope); }
            case NewClassTree made when making(unit, made, scope) instanceof String text -> { return text; }
            case NewClassTree made when plain(typeOf(unit, made)) instanceof Plain type -> {
                if (made.getClassBody() != null) throw refused(unit, made, "a class without a name has no native form: give it one");
                return type.holder + ".rjcNew_" + type.unit.symbol.getEnclosedElements().indexOf(element(unit, made)) + "(" + (element(unit, made) instanceof ExecutableElement target ? given(unit, made, target, made.getArguments(), scope) : List.<String>of()).stream().collect(Collectors.joining(", ")) + ")";
            }
            case com.sun.source.tree.EnhancedForLoopTree loop when place(unit, loop.getExpression(), scope) instanceof Place place && place.object != null && part(place.field.asType(), place.at.size()) instanceof ArrayType array -> {
                String at = fresh("i"), object = place.object, before = "";
                if (!simple(unit, place.tree)) {
                    before = plain.get(place.field.getEnclosingElement()).unit.symbol.getQualifiedName() + " " + (object = fresh("o")) + " = " + place.object + "; ";
                }
                var indexes = new ArrayList<>(place.at.stream().map(index -> flat(unit, index, scope)).toList());
                String size = FIELDS + ".length(" + object + ", \"" + key(place.field) + "\"" + indexes.stream().map(index -> ", " + index).collect(Collectors.joining()) + ")";
                if (array.getComponentType() instanceof ArrayType row && place.at.isEmpty() && !(row.getComponentType() instanceof ArrayType)) {
                    // for (int[] row : rows): a copy of the row, which the loop only reads.
                    var variable = element(unit, loop.getVariable());
                    new TreeScanner<Void, Void>() {
                        @Override public Void visitIdentifier(IdentifierTree use, Void ignored) {
                            if (!variable.equals(element(unit, use))) return null;
                            var path = TreePaths.of(unit.tree, use).getParentPath();
                            boolean reads = copies(unit, use) || path.getLeaf() instanceof MemberSelectTree select && select.getIdentifier().contentEquals("length")
                                    || path.getLeaf() instanceof com.sun.source.tree.ArrayAccessTree access && access.getExpression() == use && !(path.getParentPath().getLeaf() instanceof AssignmentTree write && write.getVariable() == access)
                                            && !(path.getParentPath().getLeaf() instanceof com.sun.source.tree.CompoundAssignmentTree set && set.getVariable() == access)
                                            && !(path.getParentPath().getLeaf() instanceof UnaryTree one && one.getKind().name().matches("(PRE|POST)FIX_.*"));
                            if (!reads) throw refused(unit, use, "a loop over the rows of an array in a field only reads them in native code: go over them with an index");
                            return null;
                        }
                    }.scan(loop.getStatement(), null);
                    return "{ " + before + "for (int " + at + " = 0; " + at + " < " + size + "; " + at + "++) { " + name(row) + " " + loop.getVariable().getName() + " = " + use(unit, loop, "copy", row.getComponentType(), true) + "(" + object + ", \"" + key(place.field) + "\", " + at + "); "
                            + flat(unit, loop.getStatement(), scope) + " } }";
                }
                indexes.add(at);
                return "{ " + before + "for (int " + at + " = 0; " + at + " < " + size + "; " + at + "++) { " + name(element(unit, loop.getVariable()).asType()) + " " + loop.getVariable().getName() + " = " + get(unit, loop, new Place(place.field, object, List.of(), null), indexes) + "; "
                        + flat(unit, loop.getStatement(), scope) + " } }";
            }
            case com.sun.source.tree.SynchronizedTree lock -> {
                var on = bare(lock.getExpression());
                String body = flat(unit, lock.getBlock(), scope);
                if (plain(typeOf(unit, on)) != null) {
                    if (!simple(unit, on)) throw refused(unit, on, "the object of synchronized has a variable of its own in native code");
                    String object = object(unit, on, scope);
                    return "{ " + FIELDS + ".lockOf(" + object + ", true); try " + body + " finally { " + FIELDS + ".lockOf(" + object + ", false); } }";
                }
                Element field = on instanceof IdentifierTree || on instanceof MemberSelectTree ? element(unit, on) : null;
                boolean type = on instanceof MemberSelectTree select && select.getIdentifier().contentEquals("class");
                if (!type && !(field instanceof VariableElement variable && stored(variable) && variable.getModifiers().contains(Modifier.FINAL))) {
                    throw refused(unit, on, "native code synchronizes on a static final field, a class or an object of a plain class");
                }
                if (field instanceof VariableElement variable && !type) for (var one : units) usedByJava(one, variable);
                var owner = type ? (TypeElement) ((DeclaredType) typeOf(unit, ((MemberSelectTree) on).getExpression())).asElement() : (TypeElement) field.getEnclosingElement();
                var holder = plain.get(owner);
                var made = holder != null ? holder.made : owners.get(owner);
                if (made == null) throw refused(unit, on, "native code synchronizes on its own classes only");
                String name = (holder != null ? holder.holder : owner.getQualifiedName().toString()) + "." + lock(made, lock, type ? "class" : field.getSimpleName().toString());
                return "{ " + name + "(true); try " + body + " finally { " + name + "(false); } }";
            }
            case MemberSelectTree select when select.getIdentifier().contentEquals("length") && place(unit, select.getExpression(), scope) instanceof Place place && place.object != null && part(place.field.asType(), place.at.size()) instanceof ArrayType -> {
                return FIELDS + ".length(" + place.object + ", \"" + key(place.field) + "\"" + place.at.stream().map(index -> ", " + flat(unit, index, scope)).collect(Collectors.joining()) + ")";
            }
            case ExpressionTree part when part instanceof IdentifierTree || part instanceof MemberSelectTree || part instanceof com.sun.source.tree.ArrayAccessTree -> {
                if (element(unit, part) instanceof VariableElement constant && constant.getConstantValue() != null && plain.containsKey(constant.getEnclosingElement())) return "(" + elements.getConstantExpression(constant.getConstantValue()) + ")";
                if (element(unit, part) instanceof VariableElement table && table.getKind() == ElementKind.FIELD && table.getModifiers().contains(Modifier.STATIC) && plain.containsKey(table.getEnclosingElement()) && !stored(table)) return plain.get(table.getEnclosingElement()).holder + "." + table.getSimpleName();
                var place = place(unit, part, scope);
                if (place == null) return null;
                if (place.object != null && part(place.field.asType(), place.at.size()) instanceof ArrayType array) {
                    if (place.at.isEmpty() && array.getComponentType() instanceof ArrayType row && !(row.getComponentType() instanceof ArrayType) && TreePaths.of(unit.tree, part).getParentPath().getLeaf() instanceof MethodInvocationTree call
                            && element(unit, call) instanceof ExecutableElement target && target.getEnclosingElement().toString().equals("java.util.Arrays") && target.getSimpleName().toString().startsWith("deep")) {
                        // The whole of an array of arrays, which the call only reads.
                        String whole = "rjcWhole_" + count++, key = "\"" + key(place.field) + "\"";
                        add(unit, part, "private static " + name(array) + " " + whole + "(" + holderOf(place.field) + " object) { int rows = " + FIELDS + ".length(object, " + key + "); " + name(array) + " all = new " + name(row.getComponentType()) + "[rows][]; for (int i = 0; i < rows; i++) all[i] = "
                                + use(unit, part, "copy", row.getComponentType(), true) + "(object, " + key + ", i); return all; }");
                        return whole + "(" + place.object + ")";
                    }
                    if (place.at.size() == 1 && !(array.getComponentType() instanceof ArrayType) && !shown.contains(part) && copies(unit, part)) {
                        return use(unit, part, "copy", array.getComponentType(), true) + "(" + place.object + ", \"" + key(place.field) + "\", " + flat(unit, place.at.getFirst(), scope) + ")";
                    }
                    if (!place.at.isEmpty() || array.getComponentType() instanceof ArrayType) throw refused(unit, part, "a row of an array in a field is read and written by its elements in native code");
                    return use(unit, part, "copy", array.getComponentType(), false) + "(" + place.object + ", \"" + key(place.field) + "\")";
                }
                return get(unit, part, place, scope);
            }
            default -> { return null; }
        }
    }

    /** Whether an array of a field that is copied here is only read. */
    private void copies(Unit unit, Tree tree, Scope scope) {
        if (!(tree instanceof IdentifierTree || tree instanceof MemberSelectTree) || !(place(unit, tree, scope) instanceof Place place) || place.object == null || !(place.field.asType() instanceof ArrayType)) return;
        var above = TreePaths.of(unit.tree, tree).getParentPath();
        while (above.getLeaf() instanceof ParenthesizedTree) above = above.getParentPath();
        boolean reads = switch (above.getLeaf()) {
            case MethodInvocationTree call -> element(unit, call) instanceof ExecutableElement target && reads(target, call.getArguments().indexOf(tree));
            case MemberSelectTree select -> Set.of("clone", "length").contains(select.getIdentifier().toString());
            case NewClassTree made -> typeOf(unit, made).toString().equals("java.lang.String");
            case com.sun.source.tree.ArrayAccessTree access -> true;
            case com.sun.source.tree.EnhancedForLoopTree loop -> true;
            case AssignmentTree write -> write.getVariable() == tree;
            default -> false;
        };
        if (!reads) throw refused(unit, tree, "two names for one array have no native form: use the field where it is, or copy it with clone()");
    }

    private boolean reads(ExecutableElement target, int argument) {
        String owner = target.getEnclosingElement().toString();
        if (owners.get(target.getEnclosingElement()) instanceof Unit unit && trees.getTree(target) instanceof MethodTree method && argument >= 0 && argument < target.getParameters().size()) return !changes(unit, method, target.getParameters().get(argument));
        return owner.equals("java.lang.String") || owner.equals("java.lang.System") && argument == 0 || owner.equals("java.util.Arrays") && !WRITING.contains(target.getSimpleName().toString());
    }

    // ---- java.util.Arrays, java.util.Objects and System.arraycopy ----

    private static final Set<String> WRITING = Set.of("sort", "parallelSort", "fill", "setAll", "parallelSetAll");

    private static String word(String type) { return type.replaceAll("[^A-Za-z0-9]+", "_"); }

    /** Adds a method once for a class and gives its name. */
    private String once(Unit unit, Tree at, String name, java.util.function.Supplier<String> method) {
        if (unit.jvm.add(name)) add(unit, at, method.get());
        return name;
    }

    private String same(Unit unit, Tree at, TypeMirror type, String one, String other) {
        if (type instanceof ArrayType) return arrays(unit, at, "equals", type) + "(" + one + ", " + other + ")";
        return switch (type.getKind()) {
            case DOUBLE -> "(Double.compare(" + one + ", " + other + ") == 0)";
            case FLOAT -> "(Float.compare(" + one + ", " + other + ") == 0)";
            case BOOLEAN, BYTE, SHORT, CHAR, INT, LONG -> "(" + one + " == " + other + ")";
            default -> objects(unit, at, "equals", type) + "(" + one + ", " + other + ")";
        };
    }

    private String hash(Unit unit, Tree at, TypeMirror type, String value) {
        if (type instanceof ArrayType) return arrays(unit, at, "hashCode", type) + "(" + value + ")";
        return type.getKind().isPrimitive() ? types.boxedClass((javax.lang.model.type.PrimitiveType) type).getQualifiedName() + ".hashCode(" + value + ")" : objects(unit, at, "hashCode", type) + "(" + value + ")";
    }

    /** A method of Objects for one type. */
    private String objects(Unit unit, Tree at, String work, TypeMirror type) {
        String kind = name(type);
        if (work.equals("hashCode") && plain(type) != null && common(unit, at, plain(type), "Hash") == null) throw refused(unit, at, "this class has no hashCode() of its own: Java gives a number that is another one in every run");
        return once(unit, at, "rjcObjects_" + work + "_" + word(kind), () -> switch (work) {
            case "equals" -> "private static boolean rjcObjects_equals_" + word(kind) + "(" + kind + " one, " + kind + " other) { if (one == null) return other == null; if (other == null) return false; return " + (plain(type) != null && common(unit, at, plain(type), "Equals") instanceof String own ? own + "(one, other)"
                    : plain(type) != null ? "one == other" : "one.equals(other)") + "; }";
            default -> "private static int rjcObjects_hashCode_" + word(kind) + "(" + kind + " one) { if (one == null) return 0; return " + (plain(type) != null && common(unit, at, plain(type), "Hash") instanceof String own ? own + "(one)" : "one.hashCode()") + "; }";
        });
    }

    /** A call of a method of Objects; null for one that native code has. */
    private String objects(Unit unit, MethodInvocationTree call, ExecutableElement target, Scope scope) {
        var given = call.getArguments();
        String name = target.getSimpleName().toString();
        Function<Integer, String> text = index -> flat(unit, given.get(index), scope);
        Function<Integer, TypeMirror> type = index -> bound(typeOf(unit, given.get(index)));
        switch (name) {
            case "isNull": return "(" + text.apply(0) + " == null)";
            case "nonNull": return "(" + text.apply(0) + " != null)";
            case "equals", "deepEquals": {
                var one = type.apply(0);
                var other = type.apply(1);
                if (one.getKind() == TypeKind.NULL) return "(" + text.apply(1) + " == null)";
                if (other.getKind() == TypeKind.NULL) return "(" + text.apply(0) + " == null)";
                var left = boxed(one);
                var right = boxed(other);
                if (!types.isSameType(types.erasure(left), types.erasure(right)) && !(types.isSubtype(left, right) || types.isSubtype(right, left))) throw refused(unit, call, "Objects.equals of a " + one + " and a " + other + " is always false");
                if (one.getKind().isPrimitive() && other.getKind().isPrimitive()) return same(unit, call, one, text.apply(0), text.apply(1));
                return same(unit, call, types.isSubtype(left, right) ? right : left, text.apply(0), text.apply(1));
            }
            case "hashCode": return hash(unit, call, type.apply(0), text.apply(0));
            case "hash": {
                String made = "1";
                if (given.size() == 1 && type.apply(0) instanceof ArrayType) throw refused(unit, call, "Objects.hash of an array: write Arrays.hashCode");
                for (int index = 0; index < given.size(); index++) made = "(31 * " + made + " + " + hash(unit, call, type.apply(index), text.apply(index)) + ")";
                return made;
            }
            case "toString": {
                String first = "(\"\" + " + said(unit, given.getFirst(), scope) + ")";
                if (given.size() == 1) return first;
                String kind = box(type.apply(0));
                String method = once(unit, call, "rjcObjects_toString_" + word(kind), () -> "private static String rjcObjects_toString_" + word(kind) + "(" + kind + " one, String none) { if (one == null) return none; return \"\" + one; }");
                return method + "(" + text.apply(0) + ", " + text.apply(1) + ")";
            }
            case "requireNonNullElse": {
                String kind = name(typeOf(unit, call));
                String method = once(unit, call, "rjcObjects_else_" + word(kind), () -> "private static " + kind + " rjcObjects_else_" + word(kind) + "(" + kind + " one, " + kind + " other) { if (one != null) return one; if (other == null) throw new NullPointerException(\"defaultObj\"); return other; }");
                return method + "(" + text.apply(0) + ", " + text.apply(1) + ")";
            }
            case "requireNonNull": {
                if (given.size() != 2) return null;
                String kind = box(type.apply(0));
                if (!type.apply(1).toString().equals("java.lang.String")) throw refused(unit, call, "requireNonNull takes its message as a String in native code");
                String method = once(unit, call, "rjcObjects_need_" + word(kind), () -> "private static " + kind + " rjcObjects_need_" + word(kind) + "(" + kind + " one, String message) { if (one == null) throw new NullPointerException(message); return one; }");
                return method + "(" + text.apply(0) + ", " + text.apply(1) + ")";
            }
            default: return null;
        }
    }

    private String copyArray(Unit unit, Tree at, TypeMirror array) {
        if (!(((ArrayType) array).getComponentType().getKind().isPrimitive() || ((ArrayType) array).getComponentType().toString().equals("java.lang.String"))) {
            throw refused(unit, at, "an array of " + ((ArrayType) array).getComponentType() + " has no native copy of another length, whose new elements are null: use an ArrayList");
        }
        return name(((ArrayType) array).getComponentType());
    }

    private static final String RANGE = "if (from > to) throw new IllegalArgumentException(\"fromIndex(\" + from + \") > toIndex(\" + to + \")\"); if (from < 0) throw new ArrayIndexOutOfBoundsException(\"Array index out of range: \" + from); "
            + "if (to > a.length) throw new ArrayIndexOutOfBoundsException(\"Array index out of range: \" + to); ";

    /** The method for a method of Arrays with arrays of one type. */
    private String arrays(Unit unit, Tree at, String work, TypeMirror type) {
        var part = ((ArrayType) type).getComponentType();
        String kind = name(type), item = name(part), name = "rjcArrays_" + work + "_" + word(kind) + (type.toString().contains("[]") ? "_" + type.toString().chars().filter(letter -> letter == '[').count() : "");
        return once(unit, at, name, () -> "private static " + switch (work) {
            case "sort" -> "void " + name + "(" + kind + " a, int from, int to) { " + RANGE + FIELDS + ".sort(a, from, to); }";
            case "fill" -> "void " + name + "(" + kind + " a, int from, int to, " + item + " value) { " + RANGE + "for (int i = from; i < to; i++) a[i] = value; }";
            case "copyOf" -> kind + " " + name + "(" + kind + " a, int length) { " + copyArray(unit, at, type) + "[] made = new " + item + "[length]; int most = Math.min(length, a.length); for (int i = 0; i < most; i++) made[i] = a[i]; return made; }";
            case "copyOfRange" -> kind + " " + name + "(" + kind + " a, int from, int to) { if (from > to) throw new IllegalArgumentException(from + \" > \" + to); if (from < 0 || from > a.length) throw new ArrayIndexOutOfBoundsException(\"arraycopy: \" + (from < 0 ? \"source index \" + from"
                    + " + \" out of bounds for \" : \"length \" + (a.length - from) + \" is negative\") + (from < 0 ? \"" + (part.getKind().isPrimitive() ? item : "object array") + "[\" + a.length + \"]\" : \"\")); " + copyArray(unit, at, type) + "[] made = new " + item
                    + "[to - from]; int most = Math.min(to, a.length) - from; for (int i = 0; i < most; i++) made[i] = a[from + i]; return made; }";
            case "equals" -> "boolean " + name + "(" + kind + " a, " + kind + " b) { if (a.length != b.length) return false; for (int i = 0; i < a.length; i++) if (!" + same(unit, at, part, "a[i]", "b[i]") + ") return false; return true; }";
            case "hashCode" -> "int " + name + "(" + kind + " a) { int made = 1; for (int i = 0; i < a.length; i++) made = 31 * made + " + hash(unit, at, part, "a[i]") + "; return made; }";
            case "toString" -> "String " + name + "(" + kind + " a) { StringBuilder made = new StringBuilder(\"[\"); for (int i = 0; i < a.length; i++) { if (i > 0) made.append(\", \"); made.append(" + (part instanceof ArrayType ? arrays(unit, at, "toString", part) + "(a[i])" : part.getKind().isPrimitive() ? "a[i]" : "\"\" + a[i]")
                    + "); } return made.append(\"]\").toString(); }";
            case "mismatch" -> "int " + name + "(" + kind + " a, " + kind + " b) { int most = Math.min(a.length, b.length); for (int i = 0; i < most; i++) if (!" + same(unit, at, part, "a[i]", "b[i]") + ") return i; return a.length == b.length ? -1 : most; }";
            case "binarySearch" -> "int " + name + "(" + kind + " a, int from, int to, " + item + " key) { " + RANGE + "int low = from, high = to - 1; while (low <= high) { int middle = (low + high) >>> 1; int order = " + (part.getKind().isPrimitive()
                    ? types.boxedClass((javax.lang.model.type.PrimitiveType) part).getQualifiedName() + ".compare(a[middle], key)" : "a[middle].compareTo(key)") + "; if (order < 0) low = middle + 1; else if (order > 0) high = middle - 1; else return middle; } return -(low + 1); }";
            case "move" -> "void " + name + "(" + kind + " a, int from, int to, int length) { " + bounds("a", "a", part, item) + "if (from < to) for (int i = length - 1; i >= 0; i--) a[to + i] = a[from + i]; else for (int i = 0; i < length; i++) a[to + i] = a[from + i]; }";
            default -> "void " + name + "(" + kind + " a, int from, " + kind + " b, int to, int length) { " + bounds("a", "b", part, item) + "for (int i = 0; i < length; i++) b[to + i] = a[from + i]; }";
        });
    }

    private String clamp(Unit unit, MethodInvocationTree call, ExecutableElement target, Scope scope) {
        String kind = target.getReturnType().toString(), given = target.getParameters().getFirst().asType().toString(), name = "rjcClamp_" + given + "_" + kind;
        boolean parts = kind.equals("double") || kind.equals("float");
        String type = kind.equals("double") ? "Double" : "Float", start = "throw new IllegalArgumentException(";
        once(unit, call, name, () -> "private static " + kind + " " + name + "(" + given + " value, " + kind + " min, " + kind + " max) { "
                + (parts ? "if (!(min < max)) { if (" + type + ".isNaN(min)) " + start + "\"min is NaN\"); if (" + type + ".isNaN(max)) " + start + "\"max is NaN\"); if (" + type + ".compare(min, max) > 0) " + start + "min + \" > \" + max); } "
                : "if (min > max) " + start + "min + \" > \" + max); ") + "return (" + kind + ") Math.min(max, Math.max(value, min)); }");
        return name + "(" + call.getArguments().stream().map(argument -> flat(unit, argument, scope)).collect(Collectors.joining(", ")) + ")";
    }

    private static String bounds(String from, String to, TypeMirror part, String item) {
        String kind = part.getKind().isPrimitive() ? item : "object array", start = "throw new ArrayIndexOutOfBoundsException(\"arraycopy: ";
        return "if (from < 0) " + start + "source index \" + from + \" out of bounds for " + kind + "[\" + " + from + ".length + \"]\"); if (to < 0) " + start + "destination index \" + to + \" out of bounds for " + kind + "[\" + " + to + ".length + \"]\"); if (length < 0) " + start
                + "length \" + length + \" is negative\"); if ((long) from + length > " + from + ".length) " + start + "last source index \" + ((long) from + length) + \" out of bounds for " + kind + "[\" + " + from + ".length + \"]\"); if ((long) to + length > " + to + ".length) " + start
                + "last destination index \" + ((long) to + length) + \" out of bounds for " + kind + "[\" + " + to + ".length + \"]\"); ";
    }

    /** A call of a method of Arrays, or System.arraycopy. */
    private String arrays(Unit unit, MethodInvocationTree call, ExecutableElement target, Scope scope) {
        var given = call.getArguments();
        String name = target.getSimpleName().toString();
        if (name.equals("asList")) {
            if (given.size() == 1 && typeOf(unit, given.getFirst()) instanceof ArrayType array) {
                // A copy: right where nothing changes the array or the list afterwards.
                var above = TreePaths.of(unit.tree, call).getParentPath().getLeaf();
                if (!(above instanceof NewClassTree || above instanceof MethodInvocationTree || above instanceof MemberSelectTree || above instanceof com.sun.source.tree.EnhancedForLoopTree)) throw refused(unit, call, "Arrays.asList of an array is a second name for it, which native code has not: write new ArrayList<>(Arrays.asList(array))");
                String item = name(array.getComponentType()), method = once(unit, call, "rjcArrays_list_" + word(item), () -> "private static java.util.ArrayList<" + item + "> rjcArrays_list_" + word(item) + "(" + item + "[] a) { java.util.ArrayList<" + item + "> made = new java.util.ArrayList<>(); for (int i = 0; i < a.length; i++) made.add(a[i]); return made; }");
                return method + "(" + flat(unit, given.getFirst(), scope) + ")";
            }
            String item = name(((DeclaredType) typeOf(unit, call)).getTypeArguments().getFirst());
            return FIELDS + ".<" + item + ">list(new java.util.ArrayList<" + item + ">(java.util.List.<" + item + ">of(" + given.stream().map(argument -> flat(unit, argument, scope)).collect(Collectors.joining(", ")) + ")))";
        }
        if (name.equals("stream")) return null;
        // The array of a field: the method works on a copy, which the field gets then.
        int changed = name.equals("arraycopy") ? 2 : WRITING.contains(name) ? 0 : -1;
        if (changed >= 0 && place(unit, bare(given.get(changed)), scope) instanceof Place place && place.object != null && place.at.isEmpty()) {
            var part = ((ArrayType) place.field.asType()).getComponentType();
            if (part instanceof ArrayType) throw refused(unit, call, "native code changes the rows of an array in a field by their elements");
            String kind = name(part), made = "rjcVia_" + count++, key = "\"" + key(place.field) + "\"";
            boolean same = name.equals("arraycopy") && place(unit, bare(given.getFirst()), scope) instanceof Place other && place.field.equals(other.field) && place.object.equals(other.object);
            var parameters = new ArrayList<>(List.of(holderOf(place.field) + " object"));
            var arguments = new ArrayList<>(List.of(place.object));
            var passed = new ArrayList<String>();
            for (int index = 0; index < given.size(); index++) {
                if (index == changed || same && index == 0) {
                    passed.add("a");
                    continue;
                }
                if (function(target.getParameters().get(index).asType()) != null) throw refused(unit, call, "native code gives a function to the elements of an array in a field in a loop");
                parameters.add(name(typeOf(unit, given.get(index))) + " p" + index);
                arguments.add(flat(unit, given.get(index), scope));
                passed.add("p" + index);
            }
            add(unit, call, "private static void " + made + "(" + String.join(", ", parameters) + ") { " + kind + "[] a = " + use(unit, call, "copy", part, false) + "(object, " + key + "); " + arrays(unit, call, name, target, (ArrayType) typeOf(unit, given.get(changed)), passed, same, given.size() > 1 ? typeOf(unit, given.getLast()) : null)
                    + "; " + use(unit, call, "back", part, false) + "(object, " + key + ", a); }");
            return made + "(" + String.join(", ", arguments) + ")";
        }
        if (name.equals("setAll") || name.equals("parallelSetAll")) {
            if (!(bare(given.getFirst()) instanceof IdentifierTree array)) throw refused(unit, call, "setAll takes an array of a variable in native code");
            String at = fresh("i");
            return "for (int " + at + " = 0; " + at + " < " + array + ".length; " + at + "++) " + array + "[" + at + "] = " + apply(unit, call, given.get(1), List.of(at), scope);
        }
        if (!(typeOf(unit, given.getFirst()) instanceof ArrayType type)) return null;
        var part = type.getComponentType();
        var texts = given.stream().map(argument -> bare(argument) instanceof LambdaExpressionTree || bare(argument) instanceof MemberReferenceTree ? "" : flat(unit, argument, scope)).collect(Collectors.toCollection(ArrayList::new));
        if (name.equals("sort") && !part.getKind().isPrimitive()) {
            // Through a list, whose sort keeps the order of equal elements as Java's does.
            boolean compares = !given.isEmpty() && function(typeOf(unit, given.getLast())) != null || given.size() == 2 || given.size() == 4;
            var captured = new Captured();
            if (compares) captured.read(unit, given.getLast(), scope);
            if (part instanceof ArrayType row) {
                if (!compares || row.getComponentType() instanceof ArrayType) throw refused(unit, call, "native code sorts an array of arrays with a Comparator, and rows of numbers or Strings");
                if (given.size() <= 2 && !simple(unit, given.getFirst())) throw refused(unit, call, "sort takes an array of a variable in native code");
                // The order of the rows first, by merging as Java's sort, which keeps equal rows in their order; then the rows.
                String rows = "rjcRows_" + count++, line = name(part), more = captured.variables.isEmpty() ? "" : ", " + captured.parameters();
                add(unit, call, "private static " + generics(scope) + "void " + rows + "(" + line + "[] rjcA, int rjcFrom, int rjcTo" + more + ") { int from = rjcFrom; int to = rjcTo; " + RANGE.replace("a.length", "rjcA.length") + "int rjcN = rjcTo - rjcFrom; int[] rjcOrder = new int[rjcN]; int[] rjcNext = new int[rjcN]; for (int rjcI = 0; rjcI < rjcN; rjcI++) rjcOrder[rjcI] = rjcFrom + rjcI; "
                        + "for (int rjcW = 1; rjcW < rjcN && rjcW > 0; rjcW *= 2) { for (int rjcLow = 0; rjcLow < rjcN; rjcLow += 2 * rjcW) { int rjcMid = Math.min(rjcLow + rjcW, rjcN); int rjcHigh = Math.min(rjcLow + 2 * rjcW, rjcN); int rjcI = rjcLow; int rjcJ = rjcMid; "
                        + "for (int rjcK = rjcLow; rjcK < rjcHigh; rjcK++) { boolean rjcFirst = rjcJ >= rjcHigh; if (!rjcFirst && rjcI < rjcMid) { int rjcX = rjcOrder[rjcI]; int rjcY = rjcOrder[rjcJ]; rjcFirst = " + compared(unit, call, given.getLast(), "rjcA[rjcX]", "rjcA[rjcY]", scope) + " <= 0; } "
                        + "if (rjcFirst) { rjcNext[rjcK] = rjcOrder[rjcI]; rjcI++; } else { rjcNext[rjcK] = rjcOrder[rjcJ]; rjcJ++; } } } for (int rjcI = 0; rjcI < rjcN; rjcI++) rjcOrder[rjcI] = rjcNext[rjcI]; } "
                        + line + "[] rjcMoved = new " + name(row.getComponentType()) + "[rjcN][]; for (int rjcI = 0; rjcI < rjcN; rjcI++) rjcMoved[rjcI] = rjcA[rjcOrder[rjcI]].clone(); for (int rjcI = 0; rjcI < rjcN; rjcI++) rjcA[rjcFrom + rjcI] = rjcMoved[rjcI].clone(); }");
                String range = given.size() > 2 ? texts.get(1) + ", " + texts.get(2) : "0, " + texts.getFirst() + ".length";
                return rows + "(" + texts.getFirst() + ", " + range + (captured.variables.isEmpty() ? "" : ", " + captured.arguments()) + ")";
            }
            String item = name(part), made = "rjcSort_" + count++, more = captured.variables.isEmpty() ? "" : ", " + captured.parameters();
            add(unit, call, "private static " + generics(scope) + "void " + made + "(" + item + "[] a, int from, int to" + more + ") { " + RANGE + "java.util.ArrayList<" + item + "> all = new java.util.ArrayList<>(); for (int i = from; i < to; i++) all.add(a[i]); all.sort("
                    + (compares ? comparator(unit, given.getLast(), scope) : "null") + "); for (int i = from; i < to; i++) a[i] = all.get(i - from); }");
            String array = texts.getFirst(), range = given.size() > 2 ? texts.get(1) + ", " + texts.get(2) : "0, " + array + ".length";
            if (given.size() <= 2 && !simple(unit, given.getFirst())) throw refused(unit, call, "sort takes an array of a variable in native code");
            return made + "(" + array + ", " + range + (captured.variables.isEmpty() ? "" : ", " + captured.arguments()) + ")";
        }
        boolean same = name.equals("arraycopy") && given.get(0).toString().equals(given.get(2).toString());
        return arrays(unit, call, name, target, type, texts, same, given.size() > 1 ? typeOf(unit, given.getLast()) : null);
    }

    private String arrays(Unit unit, Tree call, String name, ExecutableElement target, ArrayType type, List<String> texts, boolean same, TypeMirror last) {
        String array = texts.getFirst();
        int many = texts.size();
        String all = String.join(", ", texts);
        return switch (name) {
            case "sort", "parallelSort" -> arrays(unit, call, "sort", type) + "(" + (many == 1 ? array + ", 0, " + array + ".length" : all) + ")";
            case "fill" -> arrays(unit, call, "fill", type) + "(" + (many == 2 ? array + ", 0, " + array + ".length, " + texts.get(1) : all) + ")";
            case "binarySearch" -> {
                if (many == 3) throw refused(unit, call, "binarySearch with a Comparator has no native form for an array yet: use Collections.binarySearch");
                yield arrays(unit, call, "binarySearch", type) + "(" + (many == 2 ? array + ", 0, " + array + ".length, " + texts.get(1) : all) + ")";
            }
            case "copyOf", "copyOfRange", "hashCode", "toString" -> arrays(unit, call, name, type) + "(" + all + ")";
            case "deepToString" -> arrays(unit, call, "toString", type) + "(" + all + ")";
            case "deepHashCode" -> arrays(unit, call, "hashCode", type) + "(" + all + ")";
            case "deepEquals", "equals", "mismatch" -> {
                if (many != 2) throw refused(unit, call, "Arrays." + name + " of parts of arrays has no native form yet: write the loop");
                yield arrays(unit, call, name.equals("deepEquals") ? "equals" : name, type) + "(" + all + ")";
            }
            case "arraycopy" -> same ? arrays(unit, call, "move", type) + "(" + array + ", " + texts.get(1) + ", " + texts.get(3) + ", " + texts.get(4) + ")" : arrays(unit, call, "copy", type) + "(" + all + ")";
            default -> throw refused(unit, call, "Arrays." + name + " has no native form yet: write the loop");
        };
    }

    // ---- Patterns and switch over objects ----

    /** The variables of patterns: the variable that was tested, which their text names. */
    private final Map<Element, Element> bases = new HashMap<>();
    /** The yield statements of a switch that is written as a method. */
    private final Set<Tree> yields = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /** The test whether a value is an object of a class. */
    private String is(Unit unit, Tree at, TypeMirror type, String value) {
        var holder = plain(type);
        if (holder == null) throw refused(unit, at, "native code knows the classes of its own objects only");
        String name = "rjcIs_" + holder.unit.symbol.getSimpleName().toString().replace('$', '_');
        if (holder.made.jvm.add(name)) add(holder.made, at, "static boolean " + name + "(" + root(holder.family, unit, at) + " one) { if (one == null) return false; int kind = " + FIELDS + ".kind(one); return " + is(objects(type)) + "; }");
        return holder.holder + "." + name + "(" + value + ")";
    }

    private String as(TypeMirror type, String value) { return FIELDS + ".<" + name(type) + ">as(" + value + ")"; }

    /** Collects what a pattern tests, and what its variables are. whole: the pattern matches every value of the static type, also null. */
    private void pattern(Unit unit, Tree pattern, TypeMirror given, String value, boolean nested, List<String> tests, Map<Element, String> found) {
        switch (pattern) {
            case com.sun.source.tree.BindingPatternTree one -> {
                var variable = element(unit, one.getVariable());
                var type = variable.asType();
                boolean every = types.isSameType(type, given) || types.isSubtype(types.erasure(type.getKind().isPrimitive() ? given : given), types.erasure(type));
                if (!nested || !every) {
                    tests.add(is(unit, pattern, type, value));
                    found.put(variable, as(type, value));
                } else found.put(variable, value);
            }
            case com.sun.source.tree.DeconstructionPatternTree parts -> {
                var type = typeOf(unit, parts.getDeconstructor());
                if (plain(type) == null) throw refused(unit, pattern, "a record pattern here is of a record that native code has as an object");
                tests.add(is(unit, pattern, type, value));
                var components = ((TypeElement) ((DeclaredType) type).asElement()).getRecordComponents();
                for (int index = 0; index < components.size(); index++) {
                    var component = components.get(index);
                    var field = (VariableElement) component.getEnclosingElement().getEnclosedElements().stream().filter(member -> member.getKind() == ElementKind.FIELD && !member.getModifiers().contains(Modifier.STATIC)
                            && member.getSimpleName().equals(component.getSimpleName())).findFirst().orElseThrow();
                    pattern(unit, parts.getNestedPatterns().get(index), component.asType(), component.asType() instanceof ArrayType ? "" : get(unit, pattern, new Place(field, as(type, value), List.of(), null), List.of()), true, tests, found);
                }
            }
            case com.sun.source.tree.AnyPatternTree any -> { }
            default -> throw refused(unit, pattern, "this pattern has no native form for an object");
        }
    }

    private String instanceOf(Unit unit, com.sun.source.tree.InstanceOfTree test, Scope scope) {
        var from = typeOf(unit, test.getExpression());
        if (plain(from) == null && !(bare(test.getExpression()) instanceof IdentifierTree given && from.toString().equals("java.lang.Object") && plain(testedType(unit, test)) != null)) return null;
        String object = object(unit, test.getExpression(), scope);
        if (test.getPattern() == null) return is(unit, test, typeOf(unit, test.getType()), object);
        if (!(bare(test.getExpression()) instanceof IdentifierTree name)) throw refused(unit, test, "the value that a pattern tests has a variable of its own in native code");
        var tests = new ArrayList<String>();
        var found = new HashMap<Element, String>();
        pattern(unit, test.getPattern(), from, object, false, tests, found);
        found.forEach((variable, text) -> {
            bindings.put(variable, "(" + text + ")");
            bases.put(variable, element(unit, name));
        });
        return "(" + String.join(" && ", tests) + ")";
    }

    private TypeMirror testedType(Unit unit, com.sun.source.tree.InstanceOfTree test) {
        return switch (test.getPattern()) {
            case null -> typeOf(unit, test.getType());
            case com.sun.source.tree.BindingPatternTree pattern -> element(unit, pattern.getVariable()).asType();
            case com.sun.source.tree.DeconstructionPatternTree pattern -> typeOf(unit, pattern.getDeconstructor());
            default -> null;
        };
    }

    /** The cases as a chain of tests. result: the switch is an expression, and an arm returns its value. */
    private String cases(Unit unit, Tree whole, List<? extends com.sun.source.tree.CaseTree> cases, TypeMirror type, String value, boolean result, Scope scope) {
        var text = new StringBuilder();
        String last = " else { throw new IllegalStateException(); }";
        boolean nothing = false;
        for (var one : cases) {
            var conditions = new ArrayList<String>();
            var found = new HashMap<Element, String>();
            boolean otherwise = false;
            for (var label : one.getLabels()) {
                switch (label) {
                    case com.sun.source.tree.PatternCaseLabelTree pattern -> {
                        var tests = new ArrayList<String>();
                        pattern(unit, pattern.getPattern(), type, value, false, tests, found);
                        conditions.add(tests.size() == 1 ? tests.getFirst() : "(" + String.join(" && ", tests) + ")");
                    }
                    case com.sun.source.tree.DefaultCaseLabelTree other -> otherwise = true;
                    case com.sun.source.tree.ConstantCaseLabelTree constant when constant.getConstantExpression().getKind() == Tree.Kind.NULL_LITERAL -> {
                        conditions.add(value + " == null");
                        nothing = true;
                    }
                    default -> throw refused(unit, label, "a case for an object of native code has a pattern");
                }
            }
            if (one.getGuard() != null) {
                found.forEach((variable, given) -> bindings.put(variable, "(" + given + ")"));
                conditions.set(0, conditions.getFirst() + " && (" + flat(unit, one.getGuard(), scope) + ")");
                found.keySet().forEach(bindings::remove);
            }
            var arm = new StringBuilder("{ ");
            found.forEach((variable, given) -> {
                if (!variable.getSimpleName().isEmpty()) arm.append(name(variable.asType())).append(" ").append(variable.getSimpleName()).append(" = ").append(given).append("; ");
            });
            if (one.getCaseKind() == com.sun.source.tree.CaseTree.CaseKind.RULE) {
                if (result && one.getBody() instanceof ExpressionTree answer) arm.append("return ").append(flat(unit, answer, scope)).append("; ");
                else arm.append(flat(unit, one.getBody(), scope)).append(one.getBody() instanceof ExpressionTree ? "; " : " ");
            } else {
                var statements = one.getStatements();
                if (statements.isEmpty()) throw refused(unit, one, "a case that goes on in the next one has no native form for objects: write case A, B");
                for (var statement : statements) if (!(statement == statements.getLast() && statement instanceof com.sun.source.tree.BreakTree)) arm.append(flat(unit, statement, scope)).append(" ");
            }
            arm.append("}");
            if (otherwise) last = conditions.isEmpty() ? " else " + arm : last;
            if (otherwise && !conditions.isEmpty()) {
                last = " else " + arm;
                continue;
            }
            if (!otherwise) text.append(text.isEmpty() ? "" : " else ").append("if (").append(String.join(" || ", conditions)).append(") ").append(arm);
        }
        String check = nothing ? "" : "if (" + value + " == null) throw new NullPointerException(); ";
        return check + (text.isEmpty() ? "if (true) " + last.substring(" else ".length()) : text + last);
    }

    /** Refuses a break that leaves the switch from the middle of a case, and finds the yields. */
    private void ends(Unit unit, Tree whole, List<? extends com.sun.source.tree.CaseTree> cases) {
        for (var one : cases) {
            var end = one.getStatements() == null || one.getStatements().isEmpty() ? null : one.getStatements().getLast();
            new TreeScanner<Void, Void>() {
                @Override public Void visitBreak(com.sun.source.tree.BreakTree leave, Void ignored) {
                    if (leave != end && leave.getLabel() == null) throw refused(unit, leave, "a break in the middle of a case has no native form for a switch over objects: use if and else");
                    return null;
                }

                @Override public Void visitYield(com.sun.source.tree.YieldTree given, Void ignored) {
                    yields.add(given);
                    return super.visitYield(given, ignored);
                }

                @Override public Void visitWhileLoop(com.sun.source.tree.WhileLoopTree loop, Void ignored) { return inside(loop); }
                @Override public Void visitDoWhileLoop(com.sun.source.tree.DoWhileLoopTree loop, Void ignored) { return inside(loop); }
                @Override public Void visitForLoop(com.sun.source.tree.ForLoopTree loop, Void ignored) { return inside(loop); }
                @Override public Void visitEnhancedForLoop(com.sun.source.tree.EnhancedForLoopTree loop, Void ignored) { return inside(loop); }
                @Override public Void visitSwitch(com.sun.source.tree.SwitchTree other, Void ignored) { return inside(other); }
                @Override public Void visitSwitchExpression(com.sun.source.tree.SwitchExpressionTree other, Void ignored) { return null; }

                /** A break in it is its own; a yield is not. */
                private Void inside(Tree loop) {
                    new TreeScanner<Void, Void>() {
                        @Override public Void visitYield(com.sun.source.tree.YieldTree given, Void ignored) {
                            yields.add(given);
                            return super.visitYield(given, ignored);
                        }

                        @Override public Void visitSwitchExpression(com.sun.source.tree.SwitchExpressionTree other, Void ignored) { return null; }
                    }.scan(loop, null);
                    return null;
                }
            }.scan(one, null);
        }
    }

    private String choose(Unit unit, com.sun.source.tree.SwitchExpressionTree choice, Scope scope) {
        var type = typeOf(unit, choice.getExpression());
        ends(unit, choice, choice.getCases());
        var captured = new Captured();
        for (var one : choice.getCases()) captured.read(unit, one, scope);
        String value = fresh("s"), name = "rjcSwitch_" + count++;
        var result = typeOf(unit, choice);
        String body = cases(unit, choice, choice.getCases(), type, value, true, scope);
        add(unit, choice, "private " + (captured.instance ? "" : "static ") + generics(scope) + name(result) + " " + name + "(" + name(type) + " " + value + (captured.variables.isEmpty() ? "" : ", " + captured.parameters()) + ") { " + body + " }");
        return name + "(" + object(unit, choice.getExpression(), scope) + (captured.variables.isEmpty() ? "" : ", " + captured.arguments()) + ")";
    }

    private String choose(Unit unit, com.sun.source.tree.SwitchTree choice, Scope scope) {
        var type = typeOf(unit, choice.getExpression());
        ends(unit, choice, choice.getCases());
        String value = fresh("s");
        return "{ " + name(type) + " " + value + " = " + object(unit, choice.getExpression(), scope) + "; " + cases(unit, choice, choice.getCases(), type, value, false, scope) + " }";
    }

    // ---- Constructors of native objects ----

    /** The constructors of a native object as one, when it has several or one with a value that has no form of its own at the border. Java keeps its constructors: each calls that one. */
    private record Making(List<MethodTree> all, List<ExecutableElement> symbols, List<Tree> first) {
        boolean several() { return all.size() > 1; }
        boolean renames() { return several() || !first.isEmpty(); }
    }

    private final Map<Element, java.util.Optional<Making>> making = new HashMap<>();

    private Making making(Unit unit) {
        return making.computeIfAbsent(unit.symbol, ignored -> {
            if (!nativeObject(unit) || unit.type.getModifiers().getAnnotations().stream().anyMatch(annotation -> annotation.getAnnotationType().toString().endsWith("Columnar"))) return java.util.Optional.empty();
            var all = new ArrayList<MethodTree>();
            for (var member : unit.type.getMembers()) {
                if (member instanceof MethodTree method && method.getReturnType() == null && method.getBody() != null && !jvm(method.getModifiers())
                        && elements.getOrigin(element(unit, method)) == javax.lang.model.util.Elements.Origin.EXPLICIT) all.add(method);
            }
            var made = new Making(all, all.stream().map(method -> (ExecutableElement) element(unit, method)).toList(), unit.type.getMembers().stream().filter(member -> member instanceof BlockTree block && !block.isStatic()
                    || member instanceof VariableTree field && field.getInitializer() != null && !element(unit, field).getModifiers().contains(Modifier.STATIC)).map(member -> (Tree) member).toList());
            boolean needed = !made.first.isEmpty() || all.size() > 1 || made.symbols.stream().anyMatch(symbol -> symbol.getParameters().stream().anyMatch(parameter -> encoded(made, parameter.asType())));
            return needed ? java.util.Optional.of(made) : java.util.Optional.empty();
        }).orElse(null);
    }

    /** Whether a value for a constructor goes as bytes: what only one of several gets needs a form for "none", which bytes have. */
    private boolean encoded(Making making, TypeMirror type) {
        if (carried(type, true) || enumeration(type)) return true;
        return making.several() && !type.getKind().isPrimitive() && !type.toString().equals("java.lang.String") && !(type instanceof ArrayType array && array.getComponentType().getKind().isPrimitive());
    }

    private static String given(Making making, int number, VariableElement parameter) { return making.renames() ? "rjc" + number + "_" + parameter.getSimpleName() : parameter.getSimpleName().toString(); }

    /** The arguments of the one constructor for a call of one of them. values: what the call gives, already as the one takes it. */
    private String passed(Making making, int number, List<String> values) {
        if (!making.several()) return String.join(", ", values);
        var all = new ArrayList<>(List.of(String.valueOf(number)));
        for (int index = 0; index < making.symbols.size(); index++) {
            if (index == number) {
                all.addAll(values);
                continue;
            }
            for (var parameter : making.symbols.get(index).getParameters()) {
                var type = parameter.asType();
                all.add(encoded(making, type) ? "new byte[0]" : type.getKind().isPrimitive() ? zero(type) : type instanceof ArrayType array ? "new " + array.getComponentType() + "[0]" : "\"\"");
            }
        }
        return String.join(", ", all);
    }

    private void constructors(Unit unit, Making making) {
        var takes = new ArrayList<String>();
        if (making.several()) takes.add("int rjcWhich");
        var body = new StringBuilder();
        String name = unit.symbol.getSimpleName().toString();
        for (int number = 0; number < making.all.size(); number++) {
            var method = making.all.get(number);
            var symbol = making.symbols.get(number);
            if (symbol.isVarArgs() || symbol.getParameters().stream().anyMatch(parameter -> function(parameter.asType()) != null || plain(parameter.asType()) != null)) {
                throw refused(unit, method, "a constructor of a native object takes no functions, objects of plain classes or a variable number of arguments");
            }
            var scope = new Scope(Map.of(), Map.of(), method);
            var first = new StringBuilder();
            var values = new ArrayList<String>();
            var java = new ArrayList<String>();
            for (var parameter : symbol.getParameters()) {
                String one = given(making, number, parameter), kind = name(parameter.asType()), plain = parameter.getSimpleName().toString();
                java.add(parameter.asType() + " " + plain);
                if (encoded(making, parameter.asType())) {
                    takes.add("byte[] " + one);
                    first.append(kind).append(" rjcOf_").append(one).append(" = ").append(CROSS).append(".<").append(kind).append(">given(").append(one).append("); ");
                    scope = scope.with(parameter, "rjcOf_" + one);
                    values.add(CROSS + ".bytes(" + plain + ", " + put(unit, method, parameter.asType()) + ")");
                } else {
                    takes.add(kind + " " + one);
                    if (making.renames()) scope = scope.with(parameter, one);
                    values.add(plain);
                }
            }
            first.append(body(unit, making, method, scope, 0));
            body.append(!making.several() ? first : (number == 0 ? "if (rjcWhich == 0) { " : number < making.all.size() - 1 ? "else if (rjcWhich == " + number + ") { " : "else { ") + first + "} ");
            String access = symbol.getModifiers().stream().filter(Set.of(Modifier.PUBLIC, Modifier.PROTECTED, Modifier.PRIVATE)::contains).map(modifier -> modifier + " ").collect(Collectors.joining());
            add(unit, method, "@" + JVM + " " + access + name + "(" + String.join(", ", java) + ") { this(" + (making.several() ? passed(making, number, values) : String.join(", ", values)) + "); }");
        }
        // The constructor that Java adds to a class without one.
        if (making.all.isEmpty()) body.append(start(unit, making, new Scope(Map.of(), Map.of(), null)));
        else if (!making.several() && making.symbols.getFirst().getParameters().stream().noneMatch(parameter -> encoded(making, parameter.asType()))) {
            // Its types are the same: Java calls it itself.
            unit.added.removeLast();
            unit.lines.removeLast();
        }
        String access = making.several() || making.symbols.stream().anyMatch(symbol -> symbol.getParameters().stream().anyMatch(parameter -> encoded(making, parameter.asType()))) ? ""
                : (making.all.isEmpty() ? unit.symbol : making.symbols.getFirst()).getModifiers().stream().filter(Set.of(Modifier.PUBLIC, Modifier.PROTECTED, Modifier.PRIVATE)::contains).map(modifier -> modifier + " ").collect(Collectors.joining());
        add(unit, making.all.isEmpty() ? unit.type : making.all.getFirst(), access + name + "(" + String.join(", ", takes) + ") { " + body + "}");
    }

    /** The first values of the fields, which Java gives them before the statements of a constructor. */
    private String start(Unit unit, Making making, Scope scope) {
        var text = new StringBuilder();
        for (var member : making.first) {
            if (member instanceof VariableTree field) {
                var value = field.getInitializer();
                String type = value instanceof com.sun.source.tree.NewArrayTree array && array.getType() == null ? "new " + name(element(unit, field).asType()) : "";
                text.append("this.").append(field.getName()).append(" = ").append(type).append(flat(unit, value, scope)).append("; ");
            } else text.append(flat(unit, member, scope)).append(" ");
        }
        return text.toString();
    }

    /** The statements of a constructor, with those of the one that it calls first. */
    private String body(Unit unit, Making making, MethodTree method, Scope scope, int depth) {
        var text = new StringBuilder();
        var statements = method.getBody().getStatements();
        if (statements.isEmpty() || !(statements.getFirst() instanceof ExpressionStatementTree one && one.getExpression() instanceof MethodInvocationTree call && call.getMethodSelect().toString().equals("this"))) text.append(start(unit, making, scope));
        for (var statement : statements) {
            if (statement == statements.getFirst() && statement instanceof ExpressionStatementTree one && one.getExpression() instanceof MethodInvocationTree call && Set.of("this", "super").contains(call.getMethodSelect().toString())) {
                if (call.getMethodSelect().toString().equals("super")) continue;
                int number = making.symbols.indexOf(element(unit, call));
                if (number < 0 || depth > 20) throw refused(unit, call, "a constructor of native code calls another one of native code");
                var other = new Scope(Map.of(), Map.of(), making.all.get(number));
                for (int index = 0; index < call.getArguments().size(); index++) {
                    var parameter = making.symbols.get(number).getParameters().get(index);
                    String local = fresh(parameter.getSimpleName() + "_");
                    text.append(name(parameter.asType())).append(" ").append(local).append(" = ").append(flat(unit, call.getArguments().get(index), scope)).append("; ");
                    other = other.with(parameter, local);
                }
                text.append(body(unit, making, making.all.get(number), other, depth + 1));
                continue;
            }
            text.append(flat(unit, statement, scope)).append(" ");
        }
        return text.toString();
    }

    /** A native object that native code makes. */
    private String making(Unit unit, NewClassTree made, Scope scope) {
        var type = typeOf(unit, made);
        if (!(type instanceof DeclaredType declared) || !(owners.get(declared.asElement()) instanceof Unit owner) || making(owner) == null) return null;
        var making = making(owner);
        int number = making.symbols.indexOf(element(unit, made));
        if (number < 0) return null;
        var values = new ArrayList<String>();
        for (int index = 0; index < made.getArguments().size(); index++) {
            var parameter = making.symbols.get(number).getParameters().get(index).asType();
            String value = flat(unit, made.getArguments().get(index), scope);
            if (encoded(making, parameter) && !enumeration(parameter) && !(parameter instanceof DeclaredType record && record.asElement().getKind() == ElementKind.RECORD && !carried(parameter, true))) {
                throw refused(unit, made, "a native object that native code makes gets no collection: its constructor has a copy of what Java gives. Use a plain class, which shares it");
            }
            values.add(encoded(making, parameter) ? CROSS + ".put(" + CROSS + ".none(), " + value + ")" : value);
        }
        return "new " + name(type) + "(" + passed(making, number, values) + ")";
    }

    // ---- Exceptions of the program ----

    private static final String ERROR = "dev.rjc.runtime.bridge.ProgramError";
    /** The classes that native code throws and that Thrown does not have; the place of one is its number. */
    private final List<TypeElement> exceptions = new ArrayList<>();
    /** What a caught exception is called where its message has the form of ProgramError. */
    private final Map<Element, String> caught = new HashMap<>();

    private static TypeElement typeElement(TypeMirror type) { return type instanceof DeclaredType declared ? (TypeElement) declared.asElement() : null; }

    private boolean throwable(TypeMirror type) { return type instanceof DeclaredType && types.isSubtype(type, elements.getTypeElement("java.lang.Throwable").asType()); }

    /** Finds the classes of exceptions that the native code of a class throws. */
    private void thrown(Unit unit) {
        if (throwable(unit.symbol.asType()) || jvm(unit.type.getModifiers())) return;
        var known = java.util.Arrays.stream(dev.rjc.runtime.bridge.Thrown.values()).map(kind -> kind.type().getName()).collect(Collectors.toSet());
        new TreeScanner<Void, Void>() {
            @Override public Void visitMethod(MethodTree method, Void ignored) { return jvm(method.getModifiers()) ? null : super.visitMethod(method, ignored); }

            @Override public Void visitNewClass(NewClassTree made, Void ignored) {
                var type = typeElement(typeOf(unit, made));
                if (type != null && throwable(type.asType()) && !known.contains(type.getQualifiedName().toString()) && !exceptions.contains(type)) exceptions.add(type);
                return super.visitNewClass(made, ignored);
            }
        }.scan(unit.type, null);
    }

    /** The message of a ProgramError for an exception that the program makes. */
    private String exception(Unit unit, NewClassTree made, Scope scope) {
        var constructor = (ExecutableElement) element(unit, made);
        var given = made.getArguments().stream().map(argument -> flat(unit, argument, scope)).toList();
        String number = String.valueOf(exceptions.indexOf(typeElement(typeOf(unit, made))));
        if (constructor.isVarArgs()) throw refused(unit, made, "native code calls a constructor of an exception without a variable number of arguments");
        var parameters = constructor.getParameters();
        String name = "rjcThrown_" + number + "_" + ((TypeElement) constructor.getEnclosingElement()).getEnclosedElements().indexOf(constructor);
        if (unit.jvm.add(name)) {
            var names = java.util.stream.IntStream.range(0, parameters.size()).mapToObj(index -> "a" + index).toList();
            String message = message(unit, made, constructor, names);
            var text = new StringBuilder("String text = " + message + "; return \"" + number + ";" + ((TypeElement) constructor.getEnclosingElement()).getEnclosedElements().indexOf(constructor) + ";\" + (text == null ? \"-1;\" : text.length() + \";\" + text)");
            for (int index = 0; index < parameters.size(); index++) {
                var type = parameters.get(index).asType();
                if (type.toString().equals("java.lang.String")) text.append(" + (a").append(index).append(" == null ? \"-1;\" : a").append(index).append(".length() + \";\" + a").append(index).append(")");
                else if (type.getKind().isPrimitive()) text.append(" + ").append(type.getKind() == TypeKind.CHAR ? "(int) " : "").append("a").append(index).append(" + \";\"");
                else if (enumeration(type)) text.append(" + a").append(index).append(".ordinal() + \";\"");
                else throw refused(unit, made, "the constructor of an exception that native code throws takes Strings, numbers and enums, and no " + type);
            }
            add(unit, made, "private static String " + name + "(" + java.util.stream.IntStream.range(0, parameters.size()).mapToObj(index -> name(parameters.get(index).asType()) + " a" + index).collect(Collectors.joining(", ")) + ") { " + text + "; }");
        }
        return name + "(" + String.join(", ", given) + ")";
    }

    /** The message that a constructor of an exception gives it. */
    private String message(Unit unit, Tree at, ExecutableElement constructor, List<String> arguments) {
        var owner = (TypeElement) constructor.getEnclosingElement();
        var source = owners.get(owner);
        if (source == null) {
            if (arguments.isEmpty()) return "null";
            if (constructor.getParameters().size() == 1 && constructor.getParameters().getFirst().asType().toString().equals("java.lang.String")) return arguments.getFirst();
            throw refused(unit, at, "native code makes a " + owner.getSimpleName() + " with a message or with nothing: a cause has no form there");
        }
        if (owner.getEnclosedElements().stream().anyMatch(member -> member.getSimpleName().contentEquals("getMessage"))) throw refused(unit, at, owner.getSimpleName() + " has a getMessage() of its own, which native code does not call: give the message to super(...)");
        if (!(trees.getTree(constructor) instanceof MethodTree tree) || tree.getBody() == null || tree.getBody().getStatements().isEmpty()
                || !(tree.getBody().getStatements().getFirst() instanceof ExpressionStatementTree first) || !(first.getExpression() instanceof MethodInvocationTree call)
                || !Set.of("super", "this").contains(call.getMethodSelect().toString())) return "null";
        var scope = new Scope(Map.of(), Map.of(), tree);
        for (int index = 0; index < constructor.getParameters().size(); index++) scope = scope.with(constructor.getParameters().get(index), arguments.get(index));
        var names = scope;
        return message(unit, at, (ExecutableElement) element(source, call), call.getArguments().stream().map(argument -> "(" + flat(source, argument, names) + ")").toList());
    }

    /** try with catch blocks of which some take exceptions of the program: one block takes them all and looks which it is. */
    private String attempt(Unit unit, com.sun.source.tree.TryTree attempt, Scope scope) {
        String error = fresh("t");
        var own = new StringBuilder();
        var others = new StringBuilder();
        var left = new ArrayList<>(exceptions);
        for (var handler : attempt.getCatches()) {
            var parameter = handler.getParameter();
            var given = parameter.getType() instanceof com.sun.source.tree.UnionTypeTree union ? union.getTypeAlternatives() : List.of(parameter.getType());
            var kept = given.stream().filter(type -> known(typeOf(unit, type))).map(type -> name(typeOf(unit, type))).toList();
            var taken = left.stream().filter(type -> given.stream().anyMatch(one -> types.isSubtype(type.asType(), typeOf(unit, one)))).toList();
            if (!taken.isEmpty()) {
                caught.put(element(unit, parameter), error);
                own.append(own.isEmpty() ? "" : " else ").append("if (").append(taken.stream().map(type -> number(unit, attempt) + "(" + error + ".getMessage()) == " + exceptions.indexOf(type)).collect(Collectors.joining(" || "))).append(") ")
                        .append(flat(unit, handler.getBlock(), scope));
                caught.remove(element(unit, parameter));
                left.removeAll(taken);
            }
            if (!kept.isEmpty()) others.append(" catch (").append(String.join(" | ", kept)).append(" ").append(parameter.getName()).append(") ").append(flat(unit, handler.getBlock(), scope));
        }
        var text = new StringBuilder("try ");
        if (!attempt.getResources().isEmpty()) throw refused(unit, attempt, "try with resources has no native form: close it in finally");
        text.append(text(unit, attempt.getBlock(), scope));
        if (!own.isEmpty()) text.append(" catch (").append(ERROR).append(" ").append(error).append(") { ").append(own).append(" else throw " + error + ";").append(" }");
        text.append(others);
        if (attempt.getFinallyBlock() != null) text.append(" finally ").append(text(unit, attempt.getFinallyBlock(), scope));
        else if (own.isEmpty() && others.isEmpty()) return text(unit, attempt.getBlock(), scope);
        return text.toString();
    }

    /** Whether native code itself can throw a class or one below it. */
    private boolean known(TypeMirror type) {
        return java.util.Arrays.stream(dev.rjc.runtime.bridge.Thrown.values()).filter(kind -> kind != dev.rjc.runtime.bridge.Thrown.PROGRAM).map(kind -> elements.getTypeElement(kind.type().getName())).anyMatch(kind -> kind != null && types.isSubtype(kind.asType(), type))
                || type.toString().equals("java.lang.OutOfMemoryError");
    }

    private String number(Unit unit, Tree at) {
        if (unit.jvm.add("rjcNumber")) add(unit, at, "private static int rjcNumber(String text) { return Integer.parseInt(text.substring(0, text.indexOf(';'))); }");
        return "rjcNumber";
    }

    /** A field of an exception of the program: its value comes from the arguments of the constructor, which the message has. */
    private String errorField(Unit unit, Tree at, VariableElement field) {
        String name = "rjcField_" + field.getEnclosingElement().getSimpleName().toString().replace('$', '_') + "_" + field.getSimpleName();
        if (unit.jvm.add(name)) {
            var text = new StringBuilder("private static " + name(field.asType()) + " " + name + "(String message) { int kind = " + number(unit, at) + "(message); int maker = rjcMaker(message); ");
            if (unit.jvm.add("rjcMaker")) {
                add(unit, at, "private static int rjcMaker(String text) { int from = text.indexOf(';') + 1; return Integer.parseInt(text.substring(from, text.indexOf(';', from))); }");
                add(unit, at, "private static int rjcPast(String text, int at) { int end = text.indexOf(';', at); int length = Integer.parseInt(text.substring(at, end)); return length < 0 ? end + 1 : end + 1 + length; }");
                add(unit, at, "private static String rjcWord(String text, int at) { return text.substring(at, text.indexOf(';', at)); }");
                add(unit, at, "private static String rjcText(String text, int at) { int length = Integer.parseInt(rjcWord(text, at)); int from = text.indexOf(';', at) + 1; return length < 0 ? null : text.substring(from, from + length); }");
            }
            for (var type : exceptions) {
                if (!types.isSubtype(type.asType(), field.getEnclosingElement().asType())) continue;
                for (var member : type.getEnclosedElements()) {
                    if (!(member instanceof ExecutableElement constructor) || constructor.getKind() != ElementKind.CONSTRUCTOR) continue;
                    var names = new ArrayList<String>();
                    text.append("if (kind == ").append(exceptions.indexOf(type)).append(" && maker == ").append(type.getEnclosedElements().indexOf(member)).append(") { int at = rjcPast(message, message.indexOf(';', message.indexOf(';') + 1) + 1); ");
                    for (var parameter : constructor.getParameters()) {
                        var part = parameter.asType();
                        boolean words = part.toString().equals("java.lang.String");
                        names.add("a" + names.size());
                        String word = "rjcWord(message, at)";
                        text.append(name(part)).append(" ").append(names.getLast()).append(" = ").append(words ? "rjcText(message, at)" : enumeration(part) ? name(part) + ".values()[Integer.parseInt(" + word + ")]" : read(part).replace("in.word()", word))
                                .append("; at = ").append(words ? "rjcPast(message, at)" : "message.indexOf(';', at) + 1").append("; ");
                    }
                    text.append("return ").append(errorValue(unit, at, constructor, field, names)).append("; } ");
                }
            }
            add(unit, at, text + "throw new IllegalStateException(); }");
        }
        return name;
    }

    /** What a constructor gives a field of an exception. */
    private String errorValue(Unit unit, Tree at, ExecutableElement constructor, VariableElement field, List<String> arguments) {
        var source = owners.get(constructor.getEnclosingElement());
        if (source == null) return zero(field.asType());
        var first = trees.getTree(constructor) instanceof MethodTree tree && tree.getBody() != null ? tree : null;
        var scope = new Scope(Map.of(), Map.of(), first);
        for (int index = 0; index < constructor.getParameters().size(); index++) scope = scope.with(constructor.getParameters().get(index), arguments.get(index));
        var names = scope;
        String value = null;
        if (first != null) {
            for (var statement : first.getBody().getStatements()) {
                if (!(statement instanceof ExpressionStatementTree one)) throw refused(source, statement, "the constructor of an exception sets fields in native code, and does nothing else");
                if (one.getExpression() instanceof MethodInvocationTree call && Set.of("super", "this").contains(call.getMethodSelect().toString())) {
                    if (!call.getMethodSelect().toString().equals("super") || !field.getEnclosingElement().equals(constructor.getEnclosingElement())) {
                        value = errorValue(unit, at, (ExecutableElement) element(source, call), field, call.getArguments().stream().map(argument -> "(" + flat(source, argument, names) + ")").toList());
                    }
                } else if (one.getExpression() instanceof AssignmentTree write && element(source, write.getVariable()) instanceof VariableElement set && set.getKind() == ElementKind.FIELD) {
                    if (set.equals(field)) value = flat(source, write.getExpression(), names);
                } else throw refused(source, statement, "the constructor of an exception sets fields in native code, and does nothing else");
            }
        }
        if (value != null) return value;
        var tree = (VariableTree) trees.getTree(field);
        return tree.getInitializer() != null ? flat(owners.get(field.getEnclosingElement()), tree.getInitializer(), new Scope(Map.of(), Map.of(), null)) : zero(field.asType());
    }

    /** A method of an exception of the program. */
    private String errorMethod(Unit unit, Tree at, ExecutableElement method) {
        String name = "rjcError_" + method.getEnclosingElement().getSimpleName().toString().replace('$', '_') + "_" + method.getSimpleName() + "_" + method.getEnclosingElement().getEnclosedElements().indexOf(method);
        if (unit.jvm.add(name)) {
            var text = new StringBuilder();
            for (var type : exceptions) {
                if (!types.isSubtype(type.asType(), method.getEnclosingElement().asType())) continue;
                var real = implementation(type, method);
                if (real == null || !(trees.getTree(real) instanceof MethodTree tree) || tree.getBody() == null) throw refused(unit, at, "native code does not find this method of the exception");
                var source = owners.get(real.getEnclosingElement());
                var scope = new Scope(Map.of(), Map.of(), tree);
                for (var above = (TypeElement) real.getEnclosingElement(); above != null && owners.containsKey(above); above = typeElement(above.getSuperclass())) {
                    for (var member : above.getEnclosedElements()) if (member instanceof VariableElement field && !field.getModifiers().contains(Modifier.STATIC)) scope = scope.with(field, errorField(unit, at, field) + "(rjcMessage)");
                }
                for (int index = 0; index < real.getParameters().size(); index++) scope = scope.with(real.getParameters().get(index), method.getParameters().get(index).getSimpleName().toString());
                String body = text(source, tree.getBody(), scope);
                text.append("if (").append(number(unit, at)).append("(rjcMessage) == ").append(exceptions.indexOf(type)).append(") ").append(body).append(" ");
            }
            add(unit, at, "private static " + name(method.getReturnType()) + " " + name + "(String rjcMessage" + method.getParameters().stream().map(parameter -> ", " + name(parameter.asType()) + " " + parameter.getSimpleName()).collect(Collectors.joining()) + ") { "
                    + text + (method.getReturnType().getKind() == TypeKind.VOID ? "" : "throw new IllegalStateException(); ") + "}");
        }
        return name;
    }

    /** The Java method that makes the exception for a ProgramError. */
    private String again(Unit unit, Tree at) {
        if (unit.jvm.add("rjcAgain")) {
            var text = new StringBuilder("@" + JVM + " private static Throwable rjcAgain(" + ERROR + " error) { " + ERROR + ".Reader in = new " + ERROR + ".Reader(error); String which = in.word() + \";\" + in.word(); in.text(); ");
            for (var type : exceptions) {
                for (var member : type.getEnclosedElements()) {
                    if (member.getKind() != ElementKind.CONSTRUCTOR || member.getModifiers().contains(Modifier.PRIVATE) || ((ExecutableElement) member).isVarArgs()) continue;
                    var parameters = ((ExecutableElement) member).getParameters();
                    if (!parameters.stream().allMatch(parameter -> parameter.asType().getKind().isPrimitive() || enumeration(parameter.asType()) || parameter.asType().toString().equals("java.lang.String"))) continue;
                    if (!owners.containsKey(type) && !member.getModifiers().contains(Modifier.PUBLIC)) continue;
                    text.append("if (which.equals(\"").append(exceptions.indexOf(type)).append(";").append(type.getEnclosedElements().indexOf(member)).append("\")) return new ").append(type.getQualifiedName()).append("(")
                            .append(parameters.stream().map(parameter -> enumeration(parameter.asType()) ? name(parameter.asType()) + ".values()[Integer.parseInt(in.word())]" : read(parameter.asType())).collect(Collectors.joining(", "))).append("); ");
                }
            }
            add(unit, at, text + "return error; }");
        }
        return "rjcAgain";
    }

    private static String read(TypeMirror type) {
        return switch (type.getKind()) {
            case INT, SHORT, BYTE -> "(" + type + ") Integer.parseInt(in.word())";
            case CHAR -> "(char) Integer.parseInt(in.word())";
            case LONG -> "Long.parseLong(in.word())";
            case DOUBLE -> "Double.parseDouble(in.word())";
            case FLOAT -> "Float.parseFloat(in.word())";
            case BOOLEAN -> "Boolean.parseBoolean(in.word())";
            default -> "in.text()";
        };
    }

    // ---- Methods that are added ----

    private String add(Unit unit, Tree at, String method) {
        // The methods of a plain class stand in a class of their own.
        if (plain.get(unit.symbol) instanceof Plain type) {
            unit = type.made;
            // Classes of other packages call them.
            if (method.startsWith("private static ")) method = method.substring("private ".length());
            if (method.startsWith("static ") && method.contains("(")) method = "public " + method;
            else if (method.startsWith("@" + JVM + " static ")) method = method.replaceFirst(" static ", " public static ");
        }
        if (unit.added.size() >= MOST) throw refused(unit, at, "this makes more than " + MOST + " methods of the functions and streams of one class");
        unit.added.add(method);
        unit.lines.add(line(unit, at));
        return method;
    }

    /** A Java method that native code calls. */
    private String java(Unit unit, Tree at, String name, String result, String parameters, String body) {
        if ((plain.get(unit.symbol) instanceof Plain type ? type.made : unit).jvm.add(name)) add(unit, at, "@" + JVM + " static " + result + " " + name + "(" + parameters + ") { " + (result.equals("void") ? "" : "return ") + body + "; }");
        return name;
    }

    /** System.out.println(x) and the others, as a call of a Java method; null for another statement. */
    private String output(Unit unit, MethodInvocationTree call, Scope scope) {
        if (!(call.getMethodSelect() instanceof MemberSelectTree select) || !(element(unit, select.getExpression()) instanceof VariableElement stream) || !stream.getEnclosingElement().toString().equals("java.lang.System")
                || !Set.of("out", "err").contains(stream.getSimpleName().toString())) return null;
        String name = select.getIdentifier().toString(), on = "System." + stream.getSimpleName();
        var given = call.getArguments();
        if (name.equals("flush")) return java(unit, call, "rjcJava_flush_" + stream.getSimpleName(), "void", "", on + ".flush()") + "()";
        if (name.equals("println") && given.isEmpty()) return java(unit, call, "rjcJava_println_" + stream.getSimpleName(), "void", "String text", on + ".println(text)") + "(\"\")";
        String text;
        if (name.equals("printf") || name.equals("format")) {
            text = "String.format(" + given.stream().map(argument -> flat(unit, argument, scope)).collect(Collectors.joining(", ")) + ")";
            name = "print";
        } else if (Set.of("println", "print").contains(name) && given.size() == 1) {
            var type = typeOf(unit, given.getFirst());
            text = said(unit, given.getFirst(), scope);
            if (type.toString().equals("char[]")) text = "new String(" + text + ")";
            else if (!type.toString().equals("java.lang.String") || given.getFirst().getKind() != Tree.Kind.STRING_LITERAL) text = "\"\" + (" + text + ")";
        } else {
            throw refused(unit, call, on + "." + name + " has no native form: print a text with println, print or printf");
        }
        return java(unit, call, "rjcJava_" + name + "_" + stream.getSimpleName(), "void", "String text", on + "." + name + "(text)") + "(" + text + ")";
    }

    /** The variables of the method around some code that the code reads, and whether it needs the object. */
    private final class Captured {
        final LinkedHashMap<Element, String> variables = new LinkedHashMap<>();
        boolean instance;
        private final Set<Tree> visited = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

        void read(Unit unit, Tree tree, Scope scope) {
            if (tree == null || !visited.add(tree)) return;
            var own = new HashSet<Element>();
            new TreeScanner<Void, Integer>() {
                @Override public Void visitVariable(VariableTree variable, Integer depth) {
                    own.add(element(unit, variable));
                    return super.visitVariable(variable, depth);
                }

                @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Integer depth) { return super.visitLambdaExpression(lambda, depth + 1); }

                @Override public Void visitIdentifier(IdentifierTree name, Integer depth) {
                    var symbol = element(unit, name);
                    if (symbol == null) return null;
                    if (scope.self != null && (name.getName().contentEquals("this") || name.getName().contentEquals("super") || (symbol.getKind() == ElementKind.FIELD || symbol.getKind() == ElementKind.METHOD) && !symbol.getModifiers().contains(Modifier.STATIC))) {
                        variables.putIfAbsent(scope.self, selfName(scope));
                        return null;
                    }
                    while (bindings.containsKey(symbol) && bases.containsKey(symbol)) symbol = bases.get(symbol);
                    if (bindings.containsKey(symbol)) throw refused(unit, name, "give the variable of the pattern a variable of its own for a function or a stream");
                    if (held(unit, name, scope) instanceof Fn function) {
                        read(function.unit, function.tree, function.scope);
                        return null;
                    }
                    switch (symbol.getKind()) {
                        case LOCAL_VARIABLE, PARAMETER, EXCEPTION_PARAMETER, BINDING_VARIABLE, RESOURCE_VARIABLE -> {
                            if (!own.contains(symbol)) variables.putIfAbsent(symbol, scope.names.getOrDefault(symbol, name.getName().toString()));
                        }
                        case FIELD, METHOD -> instance |= !symbol.getModifiers().contains(Modifier.STATIC) || name.getName().contentEquals("this") || name.getName().contentEquals("super");
                        default -> { }
                    }
                    return null;
                }

                private void written(ExpressionTree to, Integer depth) {
                    if (to instanceof IdentifierTree name && element(unit, name) instanceof VariableElement variable && variable.getKind() != ElementKind.FIELD && !own.contains(variable)) {
                        throw refused(unit, to, "this assigns a variable inside of a stream or a function, which native code writes as a method of its own: assign it before");
                    }
                }

                @Override public Void visitAssignment(AssignmentTree write, Integer depth) {
                    written(write.getVariable(), depth);
                    return super.visitAssignment(write, depth);
                }

                @Override public Void visitCompoundAssignment(CompoundAssignmentTree write, Integer depth) {
                    written(write.getVariable(), depth);
                    return super.visitCompoundAssignment(write, depth);
                }

                @Override public Void visitUnary(UnaryTree one, Integer depth) {
                    if (Set.of(Tree.Kind.PREFIX_INCREMENT, Tree.Kind.POSTFIX_INCREMENT, Tree.Kind.PREFIX_DECREMENT, Tree.Kind.POSTFIX_DECREMENT).contains(one.getKind())) written(one.getExpression(), depth);
                    return super.visitUnary(one, depth);
                }
            }.scan(tree, 0);
        }

        String parameters() { return variables.entrySet().stream().map(entry -> name(entry.getKey().asType()) + " " + entry.getValue()).collect(Collectors.joining(", ")); }

        String arguments() { return String.join(", ", variables.values()); }
    }

    /** The type parameters of the method around, for a method made of a part of it. */
    private String generics(Scope scope) {
        return scope.method == null || scope.method.getTypeParameters().isEmpty() || standing.keySet().stream().anyMatch(type -> trees.getTree(type.getEnclosingElement()) == scope.method) ? ""
                : scope.method.getTypeParameters().stream().map(Object::toString).collect(Collectors.joining(", ", "<", "> "));
    }

    /** Finds what the type parameters of a method are in a call of it. */
    private void unify(TypeMirror declared, TypeMirror given, Map<Element, String> found) {
        if (given == null) return;
        switch (declared) {
            case TypeVariable variable -> {
                if (bound(given).getKind() == TypeKind.DECLARED || bound(given).getKind() == TypeKind.ARRAY || bound(given).getKind() == TypeKind.TYPEVAR) found.putIfAbsent(variable.asElement(), name(given));
            }
            case ArrayType array when given instanceof ArrayType other -> unify(array.getComponentType(), other.getComponentType(), found);
            case WildcardType wildcard -> {
                var inner = wildcard.getExtendsBound() != null ? wildcard.getExtendsBound() : wildcard.getSuperBound();
                if (inner != null) unify(inner, bound(given), found);
            }
            case DeclaredType one when given instanceof DeclaredType other && one.getTypeArguments().size() == other.getTypeArguments().size() -> {
                for (int index = 0; index < one.getTypeArguments().size(); index++) unify(one.getTypeArguments().get(index), other.getTypeArguments().get(index), found);
            }
            default -> { }
        }
    }

    private Map<Element, String> standingAt(Unit unit, MethodInvocationTree call, ExecutableElement target) {
        var found = new LinkedHashMap<Element, String>();
        if (target.getTypeParameters().isEmpty() || !(typeOf(unit, call.getMethodSelect()) instanceof javax.lang.model.type.ExecutableType made)) return found;
        for (int index = 0; index < target.getParameters().size(); index++) unify(target.getParameters().get(index).asType(), made.getParameterTypes().get(index), found);
        unify(target.getReturnType(), made.getReturnType(), found);
        for (var type : target.getTypeParameters()) if (!found.containsKey(type)) throw refused(unit, call, "what " + type + " is in this call is not known: write it, as in K.<String>" + target.getSimpleName() + "(...)");
        return found;
    }

    private String helper(Unit unit, Tree at, String name, String result, Captured captured, Scope scope, String body) {
        name += count++;
        add(unit, at, "private " + (captured.instance ? "" : "static ") + generics(scope) + result + " " + name + "(" + captured.parameters() + ") { " + body + " }");
        return name + "(" + captured.arguments() + ")";
    }

    // ---- Functions ----

    /** The one method of an interface that a lambda implements; null for any other type. */
    private ExecutableElement single(TypeElement type) {
        if (type.getKind() != ElementKind.INTERFACE) return null;
        ExecutableElement found = null;
        for (var member : allMembers(type)) {
            if (member.getKind() != ElementKind.METHOD || !member.getModifiers().contains(Modifier.ABSTRACT)) continue;
            String name = member.getSimpleName().toString();
            if (name.equals("equals") || name.equals("hashCode") || name.equals("toString")) continue;
            if (found != null) return null;
            found = (ExecutableElement) member;
        }
        return found;
    }

    private static List<Element> allMembers(TypeElement type) {
        var all = new ArrayList<Element>(type.getEnclosedElements());
        for (var above : type.getInterfaces()) all.addAll(allMembers((TypeElement) ((DeclaredType) above).asElement()));
        return all;
    }

    private ExecutableElement function(TypeMirror type) {
        if (!(type instanceof DeclaredType declared) || !(declared.asElement() instanceof TypeElement element) || plain.containsKey(element)) return null;
        String name = element.getQualifiedName().toString();
        boolean known = name.startsWith("java.util.function.") || name.equals("java.lang.Runnable") || name.equals("java.util.Comparator") || name.equals("java.util.concurrent.Callable");
        return known || owners.containsKey(element) && owners.get(element).type.getKind() == Tree.Kind.INTERFACE && !element.getModifiers().contains(Modifier.SEALED) ? single(element) : null;
    }

    private static ExpressionTree bare(ExpressionTree expression) {
        while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
        return expression;
    }

    /** Whether a local variable has one lambda or method reference for its whole life. */
    private boolean holds(Unit unit, VariableTree variable) {
        if (!(variable.getInitializer() instanceof ExpressionTree given)) return false;
        given = bare(given);
        if (!(given instanceof LambdaExpressionTree || given instanceof MemberReferenceTree)) return false;
        var symbol = element(unit, variable);
        boolean[] assigned = {false};
        new TreeScanner<Void, Void>() {
            @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                assigned[0] |= symbol.equals(element(unit, write.getVariable()));
                return super.visitAssignment(write, ignored);
            }
        }.scan(unit.type, null);
        if (assigned[0]) throw refused(unit, variable, "a variable with a function keeps it in native code: use another variable, or an if where it is called");
        return true;
    }

    /** The lambda that an expression is or names. */
    private Fn held(Unit unit, ExpressionTree expression, Scope scope) {
        expression = bare(expression);
        if (expression instanceof LambdaExpressionTree || expression instanceof MemberReferenceTree) {
            var tree = expression;
            // In a form of a method the names in it stand for other things.
            return scope.names.isEmpty() && scope.functions.isEmpty() ? functions.computeIfAbsent(tree, ignored -> new Fn(tree, unit, scope, count++)) : new Fn(tree, unit, scope, count++);
        }
        if (expression instanceof MethodInvocationTree call && combines(unit, call)) {
            var tree = expression;
            return scope.names.isEmpty() && scope.functions.isEmpty() ? functions.computeIfAbsent(tree, ignored -> new Fn(tree, unit, scope, count++)) : new Fn(tree, unit, scope, count++);
        }
        if (!(expression instanceof IdentifierTree name) || !(element(unit, name) instanceof VariableElement variable) || function(variable.asType()) == null) return null;
        if (scope.functions.get(variable) instanceof Fn given) return given;
        if (variable.getKind() == ElementKind.LOCAL_VARIABLE && trees.getPath(variable) instanceof TreePath path && path.getLeaf() instanceof VariableTree declaration && holds(unit, declaration)) {
            return held(unit, declaration.getInitializer(), scope);
        }
        return null;
    }

    /** p.negate(), p.and(q), Function.identity() and the others that make a function of functions. */
    private boolean combines(Unit unit, MethodInvocationTree call) {
        return element(unit, call) instanceof ExecutableElement target && target.getEnclosingElement().toString().startsWith("java.util.function.") && function(typeOf(unit, call)) != null
                && Set.of("negate", "and", "or", "not", "identity", "andThen", "compose").contains(target.getSimpleName().toString());
    }

    private String flatFunction(Fn function) {
        if (function.tree instanceof MethodInvocationTree) {
            int many = single((TypeElement) ((DeclaredType) typeOf(function.unit, function.tree)).asElement()).getParameters().size();
            var names = java.util.stream.IntStream.range(0, many).mapToObj(index -> fresh("p")).toList();
            return "(" + String.join(", ", names) + ") -> " + apply(function.unit, function.tree, function.tree, names, function.scope);
        }
        return flat(function.unit, function.tree, function.scope); }

    /** A call of a function with a body of its own as a method. */
    private String called(Unit unit, Tree at, Fn function, List<String> arguments, Scope scope) {
        if (!(function.tree instanceof LambdaExpressionTree)) return apply(unit, at, function.tree, arguments, function.scope);
        var lambda = (LambdaExpressionTree) function.tree;
        String key = "fn" + function.id;
        var captured = new Captured();
        captured.read(function.unit, lambda, function.scope);
        String name = special.get(key);
        if (name == null) {
            name = "rjcFunction_" + count++;
            special.put(key, name);
            var parameters = new ArrayList<String>();
            var inside = function.scope;
            for (var parameter : lambda.getParameters()) {
                parameters.add(name(element(function.unit, parameter).asType()) + " " + parameter.getName());
                inside = inside.with(element(function.unit, parameter), parameter.getName().toString());
            }
            var result = resultOf(function.unit, lambda);
            if (!captured.variables.isEmpty()) parameters.add(captured.parameters());
            String body = lambda.getBody() instanceof BlockTree block ? flat(function.unit, block, inside)
                    : "{ " + (result.getKind() == TypeKind.VOID ? "" : "return ") + flat(function.unit, lambda.getBody(), inside) + "; }";
            add(function.unit, lambda, (owners.get(function.unit.symbol) == unit ? "private " : "") + (captured.instance ? "" : "static ") + generics(function.scope) + name(result) + " " + name + "(" + String.join(", ", parameters) + ") " + body);
        }
        var given = new ArrayList<>(arguments);
        // The names of what it captured, where the call is.
        for (var entry : captured.variables.entrySet()) given.add(scope.names.getOrDefault(entry.getKey(), entry.getValue()));
        return (function.unit == unit ? "" : function.unit.symbol.getQualifiedName() + ".") + name + "(" + String.join(", ", given) + ")";
    }

    /** What the method of the lambda's interface gives. */
    private TypeMirror resultOf(Unit unit, ExpressionTree function) {
        var type = (DeclaredType) typeOf(unit, function);
        var single = single((TypeElement) type.asElement());
        var plain = types.getDeclaredType((TypeElement) type.asElement(), type.getTypeArguments().stream().map(argument -> bound(argument)).toArray(TypeMirror[]::new));
        return ((javax.lang.model.type.ExecutableType) types.asMemberOf(plain, single)).getReturnType();
    }

    /** The form of a method for the functions that a call gives it. */
    private String specialized(Unit unit, MethodInvocationTree call, ExecutableElement target, Scope scope) {
        var owner = owners.get(target.getEnclosingElement());
        var method = trees.getTree(target);
        if (target.isVarArgs()) throw refused(unit, call, "a method that takes a function has no variable number of arguments in native code");
        if (method.getBody() == null) return null;
        var given = new LinkedHashMap<Element, Fn>();
        var types = standingAt(unit, call, target);
        var key = new StringBuilder(target.getEnclosingElement() + "." + target + types.values());
        var arguments = new ArrayList<String>();
        for (int index = 0; index < call.getArguments().size(); index++) {
            var parameter = target.getParameters().get(index);
            var argument = call.getArguments().get(index);
            if (function(parameter.asType()) == null) {
                arguments.add(flat(unit, argument, scope));
                continue;
            }
            var function = held(unit, argument, scope);
            if (function == null) throw refused(unit, argument, "native code makes a form of the method for each function: give it a lambda, a method reference or a variable that has one");
            given.put(parameter, function);
            key.append(' ').append(function.id);
        }
        var captured = new Captured();
        for (var function : given.values()) captured.read(function.unit, function.tree, function.scope);
        if (captured.instance) throw refused(unit, call, "a lambda that uses the object is not given to a method in native code yet: give the values that it needs");
        String name = special.get(key.toString());
        if (name == null) {
            name = "rjcForm_" + target.getSimpleName() + "_" + count++;
            special.put(key.toString(), name);
            var before = new HashMap<>(standing);
            var outer = captured.variables.keySet().stream().collect(Collectors.toMap(variable -> variable, variable -> name(variable.asType())));
            standing.putAll(types);
            // What the functions captured comes as parameters of their own, with names that the method does not have.
            var renamed = new HashMap<Element, String>();
            var parameters = new ArrayList<String>();
            for (var parameter : target.getParameters()) if (!given.containsKey(parameter)) parameters.add(name(parameter.asType()) + " " + parameter.getSimpleName());
            for (var variable : captured.variables.keySet()) {
                String fresh = "rjc_c" + count++;
                renamed.put(variable, fresh);
                parameters.add(outer.get(variable) + " " + fresh);
            }
            var functions = new HashMap<Element, Fn>();
            given.forEach((parameter, function) -> {
                var names = new HashMap<>(function.scope.names);
                names.putAll(renamed);
                functions.put(parameter, new Fn(function.tree, function.unit, new Scope(names, function.scope.functions, function.scope.method, function.scope.self), function.id));
            });
            var names = new HashMap<Element, String>(renamed);
            names.putAll(types);
            var inside = new Scope(names, functions, method);
            int place = owner.added.size();
            String body = flat(owner, method.getBody(), inside);
            owner.added.add(place, (target.getModifiers().contains(Modifier.STATIC) ? "static " : "private ") + generics(inside) + name(target.getReturnType()) + " " + name + "(" + String.join(", ", parameters) + ") " + body);
            owner.lines.add(place, line(owner, method));
            standing.clear();
            standing.putAll(before);
        }
        for (var entry : captured.variables.entrySet()) arguments.add(entry.getValue());
        String on = call.getMethodSelect() instanceof MemberSelectTree select ? flat(unit, select.getExpression(), scope) + "." : "";
        return on + name + "(" + String.join(", ", arguments) + ")";
    }

    /** What a function gives for the arguments, which are names or values without effects: written there, or a call of a method. */
    private String apply(Unit unit, Tree at, ExpressionTree function, List<String> arguments, Scope scope) {
        function = bare(function);
        if (function instanceof LambdaExpressionTree lambda) {
            if (lambda.getBody() instanceof BlockTree || assigns(unit, lambda)) return called(unit, at, new Fn(lambda, unit, scope, count++), arguments, scope);
            var inside = scope;
            for (int index = 0; index < lambda.getParameters().size(); index++) inside = inside.with(element(unit, lambda.getParameters().get(index)), arguments.get(index));
            return flat(unit, lambda.getBody(), inside);
        }
        if (function instanceof MemberReferenceTree reference) {
            var target = (ExecutableElement) element(unit, reference);
            var qualifier = reference.getQualifierExpression();
            if (reference.getMode() == MemberReferenceTree.ReferenceMode.NEW) {
                if (plain(typeOf(unit, qualifier)) instanceof Plain object) return object.holder + ".rjcNew_" + object.unit.symbol.getEnclosedElements().indexOf(target) + "(" + String.join(", ", arguments) + ")";
                if (typeOf(unit, qualifier) instanceof ArrayType array) return "new " + name(array.getComponentType()) + "[" + arguments.getFirst() + "]";
                String made = typeOf(unit, qualifier) instanceof DeclaredType type && !((TypeElement) type.asElement()).getTypeParameters().isEmpty() && type.getTypeArguments().isEmpty()
                        ? ((TypeElement) type.asElement()).getQualifiedName() + "<>" : name(typeOf(unit, qualifier));
                return "new " + made + "(" + String.join(", ", arguments) + ")";
            }
            String name = reference.getName().toString();
            boolean type = element(unit, qualifier) instanceof TypeElement;
            String owner = target.getEnclosingElement().toString();
            if (type && !target.getModifiers().contains(Modifier.STATIC)) {
                if (owner.startsWith("java.util.Optional")) return optionalCall(unit, at, name, target, arguments.getFirst(), typeOf(unit, qualifier), List.of(), scope, null);
                if (plain(typeOf(unit, qualifier)) instanceof Plain object) {
                    if (name.equals("toString") && common(unit, at, object, "Text") instanceof String text) return text + "(" + arguments.getFirst() + ")";
                    return dispatch(unit, at, object.unit.symbol, target) + "(" + String.join(", ", arguments) + ")";
                }
                return "(" + arguments.getFirst() + ")." + name + (forJava(target) ? INSIDE : "") + "(" + String.join(", ", arguments.subList(1, arguments.size())) + ")";
            }
            if (element(unit, qualifier) instanceof VariableElement output && output.getEnclosingElement().toString().equals("java.lang.System") && Set.of("println", "print").contains(name)) {
                String on = output.getSimpleName().toString();
                return java(unit, at, "rjcJava_" + name + "_" + on, "void", "String text", "System." + on + "." + name + "(text)") + "(\"\" + " + arguments.getFirst() + ")";
            }
            if (!type && !(qualifier instanceof IdentifierTree || JavaScalarControlFlow.thisField(qualifier))) throw refused(unit, qualifier, "Java evaluates this once, before the function is used: give it a variable");
            if (type && plain.containsKey(target.getEnclosingElement())) return called(target) + "(" + String.join(", ", arguments) + ")";
            if (!type && plain(typeOf(unit, qualifier)) instanceof Plain object) {
                return dispatch(unit, at, object.unit.symbol, target) + "(" + object(unit, qualifier, scope) + (arguments.isEmpty() ? "" : ", ") + String.join(", ", arguments) + ")";
            }
            return (type ? name(typeOf(unit, qualifier)).replaceFirst("<.*", "") : flat(unit, qualifier, scope)) + "." + name + (forJava(target) ? INSIDE : "") + "(" + String.join(", ", arguments) + ")";
        }
        if (function instanceof IdentifierTree && held(unit, function, scope) instanceof Fn given) return called(unit, at, given, arguments, scope);
        if (function instanceof MethodInvocationTree call && element(unit, call) instanceof ExecutableElement target) {
            if (target.getSimpleName().contentEquals("identity")) return arguments.getFirst();
            if (target.getSimpleName().contentEquals("not") && target.getEnclosingElement().toString().equals("java.util.function.Predicate")) return "!(" + apply(unit, at, call.getArguments().getFirst(), arguments, scope) + ")";
            if (call.getMethodSelect() instanceof MemberSelectTree select && function(typeOf(unit, select.getExpression())) != null) {
                String name = target.getSimpleName().toString();
                var other = call.getArguments().isEmpty() ? null : call.getArguments().getFirst();
                switch (name) {
                    case "negate" -> { return "!(" + apply(unit, at, select.getExpression(), arguments, scope) + ")"; }
                    case "and", "or" -> {
                        return "((" + apply(unit, at, select.getExpression(), arguments, scope) + ")" + (name.equals("and") ? " && " : " || ") + "(" + apply(unit, at, other, arguments, scope) + "))";
                    }
                    case "andThen" -> { return apply(unit, at, other, List.of(apply(unit, at, select.getExpression(), arguments, scope)), scope); }
                    case "compose" -> { return apply(unit, at, select.getExpression(), List.of(apply(unit, at, other, arguments, scope)), scope); }
                    default -> { }
                }
            }
        }
        throw refused(unit, function, "native code takes a function as a lambda, a method reference or a variable that has one");
    }

    private boolean assigns(Unit unit, LambdaExpressionTree lambda) {
        var own = new HashSet<Element>();
        lambda.getParameters().forEach(parameter -> own.add(element(unit, parameter)));
        boolean[] found = {false};
        new TreeScanner<Void, Void>() {
            @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                found[0] |= own.contains(element(unit, write.getVariable()));
                return super.visitAssignment(write, ignored);
            }

            @Override public Void visitUnary(UnaryTree one, Void ignored) {
                found[0] |= own.contains(element(unit, one.getExpression())) && one.getKind().name().contains("CREMENT");
                return super.visitUnary(one, ignored);
            }

            @Override public Void visitCompoundAssignment(CompoundAssignmentTree write, Void ignored) {
                found[0] |= own.contains(element(unit, write.getVariable()));
                return super.visitCompoundAssignment(write, ignored);
            }
        }.scan(lambda.getBody(), null);
        return found[0];
    }

    // ---- Types ----

    private static TypeMirror bound(TypeMirror type) {
        return switch (type) {
            case WildcardType wildcard -> wildcard.getSuperBound() != null ? bound(wildcard.getSuperBound()) : wildcard.getExtendsBound() != null ? bound(wildcard.getExtendsBound()) : type;
            case TypeVariable variable when variable.toString().startsWith("capture#") -> variable.getLowerBound().getKind() != TypeKind.NULL ? bound(variable.getLowerBound()) : bound(variable.getUpperBound());
            case IntersectionType both -> bound(both.getBounds().getFirst());
            default -> type;
        };
    }

    /** The type of the value of an Optional, else null. */
    private TypeMirror optionalOf(TypeMirror type) {
        if (!(type instanceof DeclaredType declared)) return null;
        return switch (declared.asElement().toString()) {
            case "java.util.Optional" -> declared.getTypeArguments().isEmpty() ? null : bound(declared.getTypeArguments().getFirst());
            case "java.util.OptionalInt" -> types.boxedClass(types.getPrimitiveType(TypeKind.INT)).asType();
            case "java.util.OptionalLong" -> types.boxedClass(types.getPrimitiveType(TypeKind.LONG)).asType();
            case "java.util.OptionalDouble" -> types.boxedClass(types.getPrimitiveType(TypeKind.DOUBLE)).asType();
            default -> null;
        };
    }

    private String name(TypeMirror type) {
        type = bound(type);
        if (optionalOf(type) instanceof TypeMirror value) return name(value);
        return switch (type) {
            case ArrayType array -> name(array.getComponentType()) + "[]";
            case DeclaredType declared when !declared.getTypeArguments().isEmpty() -> ((TypeElement) declared.asElement()).getQualifiedName()
                    + declared.getTypeArguments().stream().map(this::name).collect(Collectors.joining(", ", "<", ">"));
            case DeclaredType declared -> ((TypeElement) declared.asElement()).getQualifiedName().toString();
            case TypeVariable variable -> standing.getOrDefault(variable.asElement(), variable.toString());
            default -> type.toString();
        };
    }

    private TypeMirror boxed(TypeMirror type) { return type instanceof javax.lang.model.type.PrimitiveType primitive ? types.boxedClass(primitive).asType() : bound(type); }

    private String box(TypeMirror type) { return name(boxed(type)); }

    // ---- Optional ----

    /** Optional<T> as a type in the source: T. */
    private String optionalType(Unit unit, Tree tree) {
        if (!(tree instanceof IdentifierTree || tree instanceof MemberSelectTree || tree instanceof com.sun.source.tree.ParameterizedTypeTree)) return null;
        var path = TreePaths.of(unit.tree, tree);
        var base = tree instanceof com.sun.source.tree.ParameterizedTypeTree generic ? generic.getType() : tree;
        if (!(element(unit, base) instanceof TypeElement type) || !type.toString().startsWith("java.util.Optional")) return null;
        for (var above = path; above != null; above = above.getParentPath()) {
            if (above.getLeaf() instanceof com.sun.source.tree.ImportTree) return null;
        }
        if (path.getParentPath().getLeaf() instanceof MemberSelectTree) return null;
        if (path.getParentPath().getLeaf() instanceof com.sun.source.tree.ParameterizedTypeTree around && around.getTypeArguments().contains(tree)) {
            throw refused(unit, tree, "an Optional inside of a collection has no form in native code, which holds no null there: leave the empty ones out");
        }
        if (path.getParentPath().getLeaf() instanceof VariableTree field && element(unit, field) instanceof VariableElement variable
                && (variable.getKind() == ElementKind.FIELD || variable.getEnclosingElement().getKind() == ElementKind.RECORD)) {
            throw refused(unit, tree, "a field with an Optional has no form in native code yet: keep the value and a boolean");
        }
        var value = tree instanceof com.sun.source.tree.ParameterizedTypeTree generic ? typeOf(unit, generic.getTypeArguments().getFirst()) : optionalOf(typeOf(unit, tree));
        return value == null ? null : name(value);
    }

    /** The end of the name of a method in native code whose own name is the one that Java calls. */
    private static final String INSIDE = "_rjc";

    /** Whether this pass made the method, and only native code calls it: its values may be null. */
    static boolean inside(ExecutableElement method) { return method.getSimpleName().toString().endsWith(INSIDE); }

    private static final Set<String> QUEUES = Set.of("Queue", "Deque", "ArrayDeque", "PriorityQueue", "LinkedList");

    /** Whether values of a type go between Java and native code as the bytes of Crossing. given: of a parameter. */
    private boolean carried(TypeMirror type, boolean given) {
        return switch (type) {
            case ArrayType array -> array.getComponentType().getKind() == TypeKind.BOOLEAN || !array.getComponentType().getKind().isPrimitive()
                    && (given || array.getComponentType().toString().equals("java.lang.String") || carried(array.getComponentType(), false));
            case DeclaredType declared -> optionalOf(type) != null || types.isSubtype(types.erasure(type), collection("java.util.Collection")) || types.isSubtype(types.erasure(type), collection("java.util.Map")) || unboxed(type)
                    || declared.asElement().getKind() == ElementKind.RECORD && ((TypeElement) declared.asElement()).getRecordComponents().stream().anyMatch(part -> !part.asType().equals(type) && carried(part.asType(), given));
            default -> false;
        };
    }

    private TypeMirror collection(String name) { return types.erasure(elements.getTypeElement(name).asType()); }

    private boolean unboxed(TypeMirror type) {
        try {
            types.unboxedType(type);
            return true;
        } catch (IllegalArgumentException other) {
            return false;
        }
    }

    /** Whether a method may give null: it names null, or gives what a map or a queue gave it. */
    private boolean givesNull(Unit unit, MethodTree method) {
        boolean[] found = {false};
        new TreeScanner<Void, Void>() {
            @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Void ignored) { return null; }

            @Override public Void visitReturn(com.sun.source.tree.ReturnTree back, Void ignored) {
                gives(back.getExpression());
                return super.visitReturn(back, ignored);
            }

            @Override public Void visitVariable(VariableTree variable, Void ignored) {
                gives(variable.getInitializer());
                return super.visitVariable(variable, ignored);
            }

            @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                gives(write.getExpression());
                return super.visitAssignment(write, ignored);
            }

            private void gives(ExpressionTree value) {
                switch (value == null ? null : bare(value)) {
                    case null -> { }
                    // A field of an object that native code made is null until it gets a value.
                    case com.sun.source.tree.ArrayAccessTree access -> gives(access.getExpression());
                    case IdentifierTree name -> found[0] |= empty(element(unit, name));
                    case MemberSelectTree select -> found[0] |= empty(element(unit, select));
                    case com.sun.source.tree.LiteralTree literal -> found[0] |= literal.getKind() == Tree.Kind.NULL_LITERAL;
                    case com.sun.source.tree.ConditionalExpressionTree either -> {
                        gives(either.getTrueExpression());
                        gives(either.getFalseExpression());
                    }
                    case MethodInvocationTree call -> found[0] |= element(unit, call) instanceof ExecutableElement target && (target.getEnclosingElement().toString().startsWith("java.util.")
                            && Set.of("get", "put", "remove", "poll", "peek", "pollFirst", "pollLast", "peekFirst", "peekLast", "replace", "putIfAbsent", "merge", "compute", "computeIfPresent", "floorKey", "ceilingKey", "lowerKey",
                                    "higherKey", "floor", "ceiling", "lower", "higher", "getOrDefault").contains(target.getSimpleName().toString()) || owners.containsKey(target.getEnclosingElement()) && !target.equals(element(unit, method))
                            && trees.getTree(target) instanceof MethodTree other && other.getBody() != null && asked.add(other) && givesNull(owners.get(target.getEnclosingElement()), other));
                    default -> { }
                }
            }
        }.scan(method.getBody(), null);
        asked.remove(method);
        return found[0];
    }

    private boolean empty(Element element) {
        return element instanceof VariableElement field && field.getKind() == ElementKind.FIELD && !field.asType().getKind().isPrimitive() && field.getConstantValue() == null && field.getEnclosingElement().getKind() == ElementKind.CLASS
                && owners.get(field.getEnclosingElement()) instanceof Unit unit && !nativeObject(unit);
    }

    private final Set<Tree> asked = new HashSet<>();
    private final Map<Element, Boolean> forJava = new HashMap<>();

    /** A method that Java calls and whose values have no form of their own at the border: Java gets a method of the same name that writes them as bytes. */
    private boolean forJava(ExecutableElement symbol) {
        var known = forJava.get(symbol);
        if (known != null) return known;
        boolean anyway = !exceptions.isEmpty() && symbol.getModifiers().contains(Modifier.PUBLIC) || !symbol.getThrownTypes().isEmpty();
        boolean made = symbol.getKind() == ElementKind.METHOD && owners.get(symbol.getEnclosingElement()) instanceof Unit unit && unit.type.getKind() == Tree.Kind.CLASS && trees.getTree(symbol) instanceof MethodTree method
                && method.getBody() != null && !jvm(method.getModifiers()) && !symbol.getModifiers().contains(Modifier.PRIVATE) && method.getTypeParameters().isEmpty()
                && symbol.getParameters().stream().noneMatch(parameter -> function(parameter.asType()) != null)
                // Java has no objects of the types of native code alone.
                && java.util.stream.Stream.concat(java.util.stream.Stream.of(symbol.getReturnType()), symbol.getParameters().stream().map(VariableElement::asType)).noneMatch(type -> type.toString().matches(".*\\bRjcOf_\\w.*"))
                && (symbol.getModifiers().contains(Modifier.PUBLIC) || optionalOf(symbol.getReturnType()) != null || symbol.getParameters().stream().anyMatch(parameter -> optionalOf(parameter.asType()) != null))
                && (anyway || carried(symbol.getReturnType(), false) || symbol.getParameters().stream().anyMatch(parameter -> carried(parameter.asType(), true))
                    || symbol.getReturnType().getKind() == TypeKind.DECLARED && reference(symbol.getReturnType()) && givesNull(unit, method));
        forJava.put(symbol, made);
        return made;
    }

    /** A String or a record, for which null has no form at the border. */
    private static boolean reference(TypeMirror type) { return type.toString().equals("java.lang.String") || ((DeclaredType) type).asElement().getKind() == ElementKind.RECORD; }

    /** Whether a method may change a collection or an array that it got: it does more with it than to read it here. */
    private boolean changes(Unit unit, MethodTree method, VariableElement parameter) {
        if (parameter.asType().getKind() != TypeKind.ARRAY && !(parameter.asType() instanceof DeclaredType type && (types.isSubtype(types.erasure(type), collection("java.util.Collection")) || types.isSubtype(types.erasure(type), collection("java.util.Map"))))) return false;
        boolean nested = parameter.asType() instanceof ArrayType array ? array.getComponentType().getKind() == TypeKind.ARRAY : ((DeclaredType) parameter.asType()).getTypeArguments().stream().anyMatch(part -> bound(part) instanceof DeclaredType && carried(bound(part), true) && !unboxed(bound(part)));
        boolean[] found = {false};
        new TreeScanner<Void, Tree>() {
            @Override public Void scan(Tree tree, Tree above) {
                if (tree instanceof IdentifierTree name && parameter.equals(element(unit, name))) {
                    var path = TreePaths.of(unit.tree, tree).getParentPath();
                    Tree use = path.getLeaf(), next = path.getParentPath().getLeaf();
                    found[0] |= !switch (use) {
                        case MemberSelectTree select -> select.getIdentifier().contentEquals("length") || next instanceof MethodInvocationTree call && call.getMethodSelect() == use && (Set.of("size", "isEmpty", "contains", "containsKey",
                                "containsValue", "containsAll", "indexOf", "lastIndexOf", "equals", "hashCode", "toString", "stream", "parallelStream", "forEach").contains(select.getIdentifier().toString())
                                || !nested && Set.of("get", "getOrDefault", "getFirst", "getLast", "peek", "peekFirst", "peekLast", "element", "first", "last", "floor", "ceiling", "lower", "higher", "firstKey", "lastKey", "floorKey", "ceilingKey").contains(select.getIdentifier().toString()));
                        case com.sun.source.tree.EnhancedForLoopTree loop -> !nested && loop.getExpression() == tree;
                        case com.sun.source.tree.ArrayAccessTree access -> !nested && !(next instanceof AssignmentTree write && write.getVariable() == use || next instanceof CompoundAssignmentTree more && more.getVariable() == use
                                || next instanceof UnaryTree one && one.getKind().name().contains("CREMENT"));
                        case com.sun.source.tree.BinaryTree joined -> true;
                        case NewClassTree copy -> !nested && element(unit, copy.getIdentifier()).toString().startsWith("java.util.");
                        default -> false;
                    };
                }
                return super.scan(tree, above);
            }
        }.scan(method.getBody(), null);
        return found[0];
    }

    private static final String CROSS = "dev.rjc.runtime.bridge.Crossing", BYTES = "dev.rjc.runtime.bridge.RustBytes";

    private void forJava(Unit unit, MethodTree method, List<Edit> edits) {
        var symbol = (ExecutableElement) element(unit, method);
        if (symbol.isVarArgs()) throw refused(unit, method, "a method that Java calls with a variable number of these arguments has no native form: take an array");
        int name = unit.text.indexOf(method.getName().toString(), end(unit, method.getReturnType()));
        var inside = new Scope(Map.of(), Map.of(), method);
        collect(unit, method.getReturnType(), inside, edits);
        method.getParameters().forEach(parameter -> collect(unit, parameter, inside, edits));
        edits.add(new Edit(name + method.getName().length(), name + method.getName().length(), INSIDE));
        collect(unit, method.getBody(), inside, edits);
        // Only native code of the package calls it from here on.
        if (!method.getThrows().isEmpty()) edits.add(new Edit(unit.text.lastIndexOf("throws", start(unit, method.getThrows().getFirst())), end(unit, method.getThrows().getLast()), ""));
        var opened = java.util.regex.Pattern.compile("\\bpublic\\b").matcher(unit.text).region(start(unit, method), start(unit, method.getReturnType()));
        if (opened.find()) edits.add(new Edit(opened.start(), opened.end(), ""));

        boolean fixed = symbol.getModifiers().contains(Modifier.STATIC);
        String enter = "rjcEnter_" + method.getName() + "_" + count++, result = symbol.getReturnType().toString();
        List<String> javaTakes = new ArrayList<>(), javaGives = new ArrayList<>(), takes = new ArrayList<>(), gives = new ArrayList<>();
        var changed = new ArrayList<VariableElement>();
        var first = new StringBuilder();
        for (var parameter : symbol.getParameters()) {
            String one = parameter.getSimpleName().toString(), type = parameter.asType().toString();
            javaTakes.add(type + " " + one);
            if (!carried(parameter.asType(), true)) {
                takes.add(name(parameter.asType()) + " " + one);
                javaGives.add(one);
                gives.add(one);
            } else if (unboxed(parameter.asType())) {
                // Java unboxes it for the call.
                takes.add(types.unboxedType(parameter.asType()) + " " + one);
                javaGives.add(one);
                gives.add(one);
            } else if (optionalOf(parameter.asType()) instanceof TypeMirror value) {
                String get = type.startsWith("java.util.Optional<") ? "get" : "getAs" + type.substring("java.util.Optional".length());
                takes.add("boolean " + one + "_there");
                takes.add("byte[] " + one);
                javaGives.add(one + ".isPresent()");
                javaGives.add(one + ".isPresent() ? " + CROSS + ".bytes(" + one + "." + get + "(), " + put(unit, method, value) + ") : new byte[0]");
                first.append(box(value)).append(" rjc_").append(one).append(" = null; if (").append(one).append("_there) rjc_").append(one).append(" = ").append(CROSS).append(".<").append(box(value)).append(">given(").append(one).append("); ");
                gives.add("rjc_" + one);
            } else {
                takes.add("byte[] " + one);
                javaGives.add(CROSS + ".bytes(" + one + ", " + put(unit, method, parameter.asType()) + ")");
                first.append(name(parameter.asType())).append(" rjc_").append(one).append(" = ").append(CROSS).append(".<").append(name(parameter.asType())).append(">given(").append(one).append("); ");
                gives.add("rjc_" + one);
                if (changes(unit, method, parameter)) changed.add(parameter);
            }
        }
        boolean nothing = symbol.getReturnType().getKind() == TypeKind.VOID;
        boolean maybe = !nothing && !symbol.getReturnType().getKind().isPrimitive() && (optionalOf(symbol.getReturnType()) != null || givesNull(unit, method));
        String call = method.getName() + INSIDE + "(" + String.join(", ", gives) + ")", java = enter + "(" + String.join(", ", javaGives) + ")", text;
        if (!nothing && (maybe || carried(symbol.getReturnType(), false)) || !changed.isEmpty()) {
            Function<String, String> after = bytes -> {
                for (var one : changed) bytes = CROSS + ".put(" + bytes + ", rjc_" + one.getSimpleName() + ")";
                return bytes;
            };
            var optional = optionalOf(symbol.getReturnType());
            String kind = name(maybe ? boxed(optional == null ? symbol.getReturnType() : optional) : symbol.getReturnType());
            if (nothing) first.append(call).append("; return ").append(after.apply(CROSS + ".none()")).append(";");
            else {
                first.append(kind).append(" rjc_r = ").append(call).append("; ");
                if (maybe) first.append("if (rjc_r == null) return ").append(after.apply(CROSS + ".there(" + CROSS + ".none(), false)")).append("; ");
                first.append("return ").append(after.apply(CROSS + ".put(" + (maybe ? CROSS + ".there(" + CROSS + ".none(), true)" : CROSS + ".none()") + ", rjc_r)")).append(";");
            }
            add(unit, method, "public " + (fixed ? "static " : "") + "byte[] " + enter + "(" + String.join(", ", takes) + ") { " + first + " }");
            var back = new StringBuilder(BYTES + " rjc_in = new " + BYTES + "(" + java + "); ");
            if (!nothing) {
                var value = optional == null ? symbol.getReturnType() : optional;
                back.append(maybe ? name(boxed(value)) : result).append(" rjc_r = ").append(maybe ? "rjc_in.getBoolean() ? " : "").append(taken(unit, method, value)).append(maybe ? " : null" : "").append("; ");
            }
            for (var one : changed) back.append(CROSS).append(".again(").append(one.getSimpleName()).append(", ").append(taken(unit, method, one.asType())).append("); ");
            if (!nothing) back.append("return ").append(optional == null ? "rjc_r" : result.startsWith("java.util.Optional<") ? "java.util.Optional.ofNullable(rjc_r)" : "rjc_r == null ? " + result + ".empty() : " + result + ".of(rjc_r)").append(";");
            text = back.toString();
        } else {
            add(unit, method, "public " + (fixed ? "static " : "") + result + " " + enter + "(" + String.join(", ", takes) + ") { " + first + (nothing ? "" : "return ") + call + "; }");
            text = (nothing ? "" : "return ") + java + ";";
        }
        String modifiers = symbol.getModifiers().stream().map(Modifier::toString).collect(Collectors.joining(" "));
        String thrown = symbol.getThrownTypes().isEmpty() ? "" : " throws " + symbol.getThrownTypes().stream().map(TypeMirror::toString).collect(Collectors.joining(", "));
        if (!exceptions.isEmpty()) text = "try { " + text + " } catch (" + ERROR + " error) { throw " + ERROR + ".<RuntimeException>again(" + again(unit, method) + "(error)); }";
        add(unit, method, "@" + JVM + " " + modifiers + " " + result + " " + method.getName() + "(" + String.join(", ", javaTakes) + ")" + thrown + " { " + text + " }");
    }

    /** The Java function that writes a value of a type. */
    private String put(Unit unit, Tree at, TypeMirror type) {
        String out = fresh("o"), value = fresh("v");
        return "(" + out + ", " + value + ") -> " + written(unit, at, type, out, value);
    }

    private String get(Unit unit, Tree at, TypeMirror type) {
        String in = fresh("i");
        return in + " -> " + taken(unit, at, type, in);
    }

    private String taken(Unit unit, Tree at, TypeMirror type) { return taken(unit, at, type, "rjc_in"); }

    private static String title(String word) { return Character.toUpperCase(word.charAt(0)) + word.substring(1); }

    private boolean within(TypeMirror type, String collection) { return types.isSubtype(types.erasure(type), collection(collection)); }

    private boolean queue(DeclaredType type) { return type.asElement().getEnclosingElement().toString().equals("java.util") && QUEUES.contains(type.asElement().getSimpleName().toString()); }

    private String written(Unit unit, Tree at, TypeMirror type, String out, String value) {
        type = bound(type);
        if (type.getKind().isPrimitive() || unboxed(type)) return out + ".put" + title((type.getKind().isPrimitive() ? type : types.unboxedType(type)).toString()) + "(" + value + ")";
        if (type.toString().equals("java.lang.String")) return out + ".putText(" + value + ")";
        if (type instanceof ArrayType array) {
            var part = array.getComponentType();
            if (part.getKind().isPrimitive()) return out + ".putAll(" + value + ")";
            // Only a String[] holds null in native code.
            if (part.toString().equals("java.lang.String")) return CROSS + ".putArray(" + out + ", " + value + ", (" + out + "o, " + out + "v) -> " + CROSS + ".putMaybe(" + out + "o, " + out + "v, " + put(unit, at, part) + "))";
            return CROSS + ".putArray(" + out + ", " + value + ", " + put(unit, at, part) + ")";
        }
        if (type instanceof DeclaredType declared && declared.asElement() instanceof TypeElement element) {
            var parts = declared.getTypeArguments();
            if (queue(declared)) return CROSS + ".putQueue(" + out + ", " + value + ", " + put(unit, at, parts.getFirst()) + ")";
            if (within(type, "java.util.List")) return CROSS + ".putList(" + out + ", " + value + ", " + put(unit, at, parts.getFirst()) + ")";
            if (within(type, "java.util.Set")) return CROSS + ".putSet(" + out + ", " + value + ", " + put(unit, at, parts.getFirst()) + ")";
            if (within(type, "java.util.Map")) return CROSS + ".putMap(" + out + ", " + value + ", " + put(unit, at, parts.get(0)) + ", " + put(unit, at, parts.get(1)) + ")";
            if (element.getKind() == ElementKind.ENUM) return out + ".putInt(" + value + " == null ? 0 : " + value + ".ordinal() + 1)";
            if (element.getKind() == ElementKind.RECORD && element.getTypeParameters().isEmpty()) {
                String name = "rjcWrite_" + element.getQualifiedName().toString().replace('.', '_').replace('$', '_');
                if (unit.jvm.add(name)) {
                    add(unit, at, "@" + JVM + " static void " + name + "(" + BYTES + " out, " + element.getQualifiedName() + " value) { " + element.getRecordComponents().stream()
                            .map(part -> written(unit, at, part.asType(), "out", "value." + part.getSimpleName() + "()") + "; ").collect(Collectors.joining()) + "}");
                }
                return name + "(" + out + ", " + value + ")";
            }
        }
        throw refused(unit, at, "a " + type + " does not go between Java and native code yet: give its parts");
    }

    private String taken(Unit unit, Tree at, TypeMirror type, String in) {
        type = bound(type);
        if (type.getKind().isPrimitive() || unboxed(type)) return in + ".get" + title((type.getKind().isPrimitive() ? type : types.unboxedType(type)).toString()) + "()";
        if (type.toString().equals("java.lang.String")) return in + ".getText()";
        if (type instanceof ArrayType array) {
            var part = array.getComponentType();
            if (part.getKind().isPrimitive()) return in + ".get" + title(part.toString()) + "s()";
            String none = part.toString().replaceFirst("^([^\\[]*)(.*)$", "new $1[0]$2");
            if (part.toString().equals("java.lang.String")) return CROSS + ".getArray(" + in + ", new String[0], " + in + "s -> " + CROSS + ".getMaybe(" + in + "s, " + get(unit, at, part) + "))";
            return CROSS + ".getArray(" + in + ", " + none + ", " + get(unit, at, part) + ")";
        }
        if (type instanceof DeclaredType declared && declared.asElement() instanceof TypeElement element) {
            var parts = declared.getTypeArguments();
            String simple = element.getSimpleName().toString(), cast = Set.of("List", "Map", "Set", "Queue").contains(simple) ? "" : "(" + element.getQualifiedName()
                    + (parts.isEmpty() ? "" : parts.stream().map(this::name).collect(Collectors.joining(", ", "<", ">"))) + ") ";
            // The type arguments, which Java does not find through a cast.
            String of = cast.isEmpty() ? "" : parts.stream().map(this::name).collect(Collectors.joining(", ", "<", ">"));
            if (queue(declared)) return cast + CROSS + "." + of + "getQueue(" + in + ", " + get(unit, at, parts.getFirst()) + ")";
            if (within(type, "java.util.List")) return cast + CROSS + "." + of + "getList(" + in + ", " + get(unit, at, parts.getFirst()) + ")";
            if (within(type, "java.util.Set")) return cast + CROSS + "." + of + "getSet(" + in + ", " + get(unit, at, parts.getFirst()) + ")";
            if (within(type, "java.util.Map")) return cast + CROSS + "." + of + "getMap(" + in + ", " + get(unit, at, parts.get(0)) + ", " + get(unit, at, parts.get(1)) + ")";
            if (element.getKind() == ElementKind.ENUM) return CROSS + ".constant(" + in + ", " + element.getQualifiedName() + ".values())";
            if (element.getKind() == ElementKind.RECORD && element.getTypeParameters().isEmpty()) {
                String name = "rjcRead_" + element.getQualifiedName().toString().replace('.', '_').replace('$', '_');
                if (unit.jvm.add(name)) {
                    add(unit, at, "@" + JVM + " static " + element.getQualifiedName() + " " + name + "(" + BYTES + " in) { return new " + element.getQualifiedName() + "(" + element.getRecordComponents().stream()
                            .map(part -> taken(unit, at, part.asType(), "in")).collect(Collectors.joining(", ")) + "); }");
                }
                return name + "(" + in + ")";
            }
        }
        throw refused(unit, at, "a " + type + " does not go between Java and native code yet: give its parts");
    }

    /** A use of Optional; null for a call of something else. statement: nothing reads the result. */
    private String optional(Unit unit, MethodInvocationTree call, Scope scope, boolean statement) {
        if (!(element(unit, call) instanceof ExecutableElement target) || !target.getEnclosingElement().toString().startsWith("java.util.Optional")) return null;
        String name = target.getSimpleName().toString();
        if (target.getModifiers().contains(Modifier.STATIC)) {
            if (name.equals("empty")) return "null";
            var value = call.getArguments().getFirst();
            String text = flat(unit, value, scope);
            if (name.equals("ofNullable") || typeOf(unit, value).getKind().isPrimitive()) return "(" + text + ")";
            return "java.util.Objects.requireNonNull(" + text + ")";
        }
        if (!(call.getMethodSelect() instanceof MemberSelectTree select)) return null;
        var type = typeOf(unit, select.getExpression());
        return optionalCall(unit, call, name, target, flat(unit, select.getExpression(), scope), type, call.getArguments(), scope, select.getExpression());
    }

    private String optionalCall(Unit unit, Tree at, String name, ExecutableElement target, String on, TypeMirror type, List<? extends ExpressionTree> given, Scope scope, ExpressionTree receiver) {
        String value = "rjc_o" + count++;
        // The method gets the value first, and what its functions read.
        var captured = new Captured();
        given.forEach(argument -> captured.read(unit, argument, scope));
        BiFunction<String, String, String> method = (result, body) -> {
            String made = "rjcOptional_" + count++;
            add(unit, at, "private " + (captured.instance ? "" : "static ") + generics(scope) + result + " " + made + "(" + box(optionalOf(type)) + " " + value
                    + (captured.variables.isEmpty() ? "" : ", " + captured.parameters()) + ") { " + body + " }");
            return made + "(" + on + (captured.variables.isEmpty() ? "" : ", " + captured.arguments()) + ")";
        };
        String held = name(optionalOf(type)), thrown = "throw new java.util.NoSuchElementException(\"No value present\");";
        switch (name) {
            case "isPresent": return "(" + on + " != null)";
            case "isEmpty": return "(" + on + " == null)";
            case "get", "getAsInt", "getAsLong", "getAsDouble": return method.apply(held, "if (" + value + " == null) " + thrown + " return " + value + ";");
            case "orElseThrow":
                return method.apply(held, "if (" + value + " == null) " + (given.isEmpty() ? thrown : "throw " + apply(unit, at, given.getFirst(), List.of(), scope) + ";") + " return " + value + ";");
            case "orElse": {
                // The other value is evaluated always.
                if (given.getFirst().getKind() == Tree.Kind.NULL_LITERAL) return on;
                String made = "rjcOptional_" + count++, other = name(target.getParameters().getFirst().asType().getKind().isPrimitive() ? target.getParameters().getFirst().asType() : boxed(optionalOf(type)));
                add(unit, at, "private static " + generics(scope) + box(optionalOf(type)) + " " + made + "(" + box(optionalOf(type)) + " " + value + ", " + other + " other) { return " + value + " == null ? other : " + value + "; }");
                return made + "(" + on + ", " + flat(unit, given.getFirst(), scope) + ")";
            }
            case "orElseGet": return method.apply(held, "if (" + value + " == null) return " + apply(unit, at, given.getFirst(), List.of(), scope) + "; return " + value + ";");
            case "or": return method.apply(held, "if (" + value + " == null) return " + apply(unit, at, given.getFirst(), List.of(), scope) + "; return " + value + ";");
            case "ifPresent": return method.apply("void", "if (" + value + " != null) { " + apply(unit, at, given.getFirst(), List.of(value), scope) + "; }");
            case "ifPresentOrElse":
                return method.apply("void", "if (" + value + " != null) { " + apply(unit, at, given.get(0), List.of(value), scope) + "; } else { " + apply(unit, at, given.get(1), List.of(), scope) + "; }");
            case "filter": return method.apply(held, "if (" + value + " == null) return null; if (" + apply(unit, at, given.getFirst(), List.of(value), scope) + ") return " + value + "; return null;");
            case "map", "flatMap": {
                var result = optionalOf(typeOf(unit, at));
                return method.apply(name(result), "if (" + value + " == null) return null; return " + apply(unit, at, given.getFirst(), List.of(value), scope) + ";");
            }
            case "toString": {
                String kind = ((DeclaredType) type).asElement().getSimpleName().toString();
                return method.apply("String", "return " + value + " == null ? \"" + kind + ".empty\" : \"" + kind + "[\" + " + value + " + \"]\";");
            }
            default: throw refused(unit, at, "Optional." + name + " has no native form: ask isPresent() and get()");
        }
    }

    // ---- Streams ----

    /** What comes after a step: it writes the code for the element, whose name and type it gets. */
    private interface Next { String write(String element, TypeMirror type); }

    /** Writes the code that gives each element of a source to what comes after. */
    private interface Source { String write(Next next); }

    private static boolean ofStream(TypeMirror type) { return type instanceof DeclaredType declared && declared.asElement().toString().matches("java\\.util\\.stream\\.(Int|Long|Double)?Stream"); }

    private TypeMirror element(TypeMirror stream) {
        var declared = (DeclaredType) stream;
        return switch (declared.asElement().getSimpleName().toString()) {
            case "IntStream" -> types.getPrimitiveType(TypeKind.INT);
            case "LongStream" -> types.getPrimitiveType(TypeKind.LONG);
            case "DoubleStream" -> types.getPrimitiveType(TypeKind.DOUBLE);
            default -> bound(declared.getTypeArguments().getFirst());
        };
    }

    private String fresh(String kind) { return "rjc_" + kind + count++; }

    private static final Set<String> CHANGES = Set.of("put", "putAll", "putIfAbsent", "merge", "compute", "computeIfAbsent", "computeIfPresent", "remove", "removeIf", "clear", "replace", "replaceAll", "setValue", "pollFirstEntry", "pollLastEntry", "retainAll", "removeAll");

    /** Whether the mappings of a map end with the stream, which changes no map: then a copy of a mapping is as good as the mapping. */
    private boolean atOnce(Unit unit, MethodInvocationTree call) {
        if (name(typeOf(unit, call)).contains("Map.Entry")) {
            var path = TreePaths.of(unit.tree, call).getParentPath();
            boolean direct = false;
            while (!direct && path.getLeaf() instanceof MemberSelectTree select) {
                String name = select.getIdentifier().toString();
                if (Set.of("getKey", "getValue").contains(name)) direct = true;
                else if (!Set.of("get", "orElseThrow").contains(name)) return false;
                path = path.getParentPath().getParentPath();
            }
            if (!direct) return false;
        }
        return leaves(unit, call, new HashSet<>());
    }

    /** Whether code calls nothing that may change a map. */
    private boolean leaves(Unit unit, Tree code, Set<Element> seen) {
        var changes = new boolean[1];
        new TreeScanner<Void, Void>() {
            @Override public Void visitMethodInvocation(MethodInvocationTree one, Void ignored) {
                if (element(unit, one) instanceof ExecutableElement target) {
                    boolean own = owners.containsKey(target.getEnclosingElement());
                    if (!own && CHANGES.contains(target.getSimpleName().toString()) && !target.getEnclosingElement().toString().equals("java.lang.String")) changes[0] = true;
                    if (own && seen.add(target)) {
                        // Any class may have its own form of a method that is not final.
                        if (!(trees.getTree(target) instanceof MethodTree body) || body.getBody() == null || !leaves(owners.get(target.getEnclosingElement()), body.getBody(), seen)) changes[0] = true;
                        else if (!target.getModifiers().contains(Modifier.STATIC)) {
                            for (var other : units) for (var member : other.symbol.getEnclosedElements()) {
                                if (member instanceof ExecutableElement more && !more.equals(target) && elements.overrides(more, target, other.symbol) && (!(trees.getTree(more) instanceof MethodTree tree) || tree.getBody() != null && !leaves(other, tree.getBody(), seen))) changes[0] = true;
                            }
                        }
                    }
                }
                return super.visitMethodInvocation(one, ignored);
            }

            @Override public Void visitMemberReference(MemberReferenceTree one, Void ignored) {
                if (element(unit, one) instanceof ExecutableElement target && (owners.containsKey(target.getEnclosingElement()) && target.getKind() != ElementKind.CONSTRUCTOR || CHANGES.contains(target.getSimpleName().toString()))) changes[0] = true;
                return super.visitMemberReference(one, ignored);
            }
        }.scan(code, null);
        return !changes[0];
    }

    /** A stream with its last operation: a call of the method that this writes. */
    private String stream(Unit unit, MethodInvocationTree call, Scope scope) {
        var type = typeOf(unit, call);
        if (ofStream(type) || !(call.getMethodSelect() instanceof MemberSelectTree select) || !ofStream(typeOf(unit, select.getExpression()))) {
            throw refused(unit, call, "a stream has a native form where it is written with its last operation, in one expression: list.stream().filter(...).toList()");
        }
        var captured = new Captured();
        captured.read(unit, call, scope);
        return helper(unit, call, atOnce(unit, call) ? NOW : MADE, name(type), captured, scope, last(unit, call, next -> steps(unit, select.getExpression(), scope, next), element(typeOf(unit, select.getExpression())), scope));
    }

    /** The code of a stream without a last operation, which gives its elements to next. */
    private String steps(Unit unit, ExpressionTree stream, Scope scope, Next next) {
        stream = bare(stream);
        if (!(stream instanceof MethodInvocationTree call) || !(element(unit, call) instanceof ExecutableElement target)) {
            throw refused(unit, stream, "a stream is used where it is made in native code, and has no variable");
        }
        String name = target.getSimpleName().toString(), owner = target.getEnclosingElement().toString();
        var given = call.getArguments();
        if (target.getModifiers().contains(Modifier.STATIC) || !owner.startsWith(STREAMS)) return source(unit, call, target, name, owner, scope, next);
        var before = ((MemberSelectTree) call.getMethodSelect()).getExpression();
        var type = element(typeOf(unit, call));
        Function<Next, String> from = after -> steps(unit, before, scope, after);
        switch (name) {
            case "parallel", "sequential", "unordered", "onClose": return from.apply(next);
            case "filter": return from.apply((item, held) -> "if (" + apply(unit, call, given.getFirst(), List.of(item), scope) + ") { " + next.write(item, held) + " }");
            case "map", "mapToObj", "mapToInt", "mapToLong", "mapToDouble", "boxed", "asLongStream", "asDoubleStream":
                return from.apply((item, held) -> {
                    String made = fresh("v");
                    return name(type) + " " + made + " = " + (given.isEmpty() ? item : apply(unit, call, given.getFirst(), List.of(item), scope)) + "; " + next.write(made, type);
                });
            case "flatMap", "flatMapToInt", "flatMapToLong", "flatMapToDouble":
                return from.apply((item, held) -> inner(unit, given.getFirst(), item, scope, next));
            case "peek": return from.apply((item, held) -> apply(unit, call, given.getFirst(), List.of(item), scope) + "; " + next.write(item, held));
            case "distinct": {
                String seen = fresh("s");
                return "java.util.HashSet<" + box(type) + "> " + seen + " = new java.util.HashSet<>(); " + from.apply((item, held) -> "if (" + seen + ".add(" + item + ")) { " + next.write(item, held) + " }");
            }
            case "sorted": {
                String all = fresh("l"), item = fresh("v");
                return "java.util.ArrayList<" + box(type) + "> " + all + " = new java.util.ArrayList<>(); { " + from.apply((one, held) -> all + ".add(" + one + ");") + " } " + all + ".sort("
                        + (given.isEmpty() ? "null" : comparator(unit, given.getFirst(), scope)) + "); for (" + name(type) + " " + item + " : " + all + ") { " + next.write(item, type) + " }";
            }
            case "skip": {
                String most = fresh("n"), at = fresh("i");
                return "long " + most + " = " + flat(unit, given.getFirst(), scope) + ", " + at + " = 0; if (" + most + " < 0) throw new IllegalArgumentException(\"\" + " + most + "); "
                        + from.apply((item, held) -> "if (" + at + " < " + most + ") " + at + "++; else { " + next.write(item, held) + " }");
            }
            case "limit": {
                String most = fresh("n"), at = fresh("i"), out = fresh("b");
                return "long " + most + " = " + flat(unit, given.getFirst(), scope) + ", " + at + " = 0; if (" + most + " < 0) throw new IllegalArgumentException(\"\" + " + most + "); " + out + ": if (" + most + " > 0) { "
                        + from.apply((item, held) -> at + "++; { " + next.write(item, held) + " } if (" + at + " >= " + most + ") break " + out + ";") + " }";
            }
            case "takeWhile": {
                String out = fresh("b");
                return out + ": { " + from.apply((item, held) -> "if (!(" + apply(unit, call, given.getFirst(), List.of(item), scope) + ")) break " + out + "; " + next.write(item, held)) + " }";
            }
            case "dropWhile": {
                String began = fresh("f");
                return "boolean " + began + " = false; " + from.apply((item, held) -> "if (!" + began + " && !(" + apply(unit, call, given.getFirst(), List.of(item), scope) + ")) " + began + " = true; if (" + began + ") { "
                        + next.write(item, held) + " }");
            }
            default: throw refused(unit, call, "the stream operation " + name + " has no native form yet: write the loop");
        }
    }

    /** flatMap: the stream that the function gives for the element. */
    private String inner(Unit unit, ExpressionTree function, String item, Scope scope, Next next) {
        function = bare(function);
        if (function instanceof IdentifierTree && held(unit, function, scope) instanceof Fn given) return inner(given.unit, given.tree, item, given.scope, next);
        if (function instanceof LambdaExpressionTree lambda && lambda.getBody() instanceof ExpressionTree body) {
            return "{ " + steps(unit, body, scope.with(element(unit, lambda.getParameters().getFirst()), item), next) + " }";
        }
        if (function instanceof MemberReferenceTree reference && reference.getName().contentEquals("stream") && typeOf(unit, reference.getQualifierExpression()) instanceof DeclaredType type) {
            var part = element(resultOf(unit, reference));
            String one = fresh("v");
            return "for (" + name(part) + " " + one + " : " + item + ") { " + next.write(one, part) + " }";
        }
        throw refused(unit, function, "flatMap in native code takes a lambda that gives a stream: x -> x.items().stream()");
    }

    private String each(TypeMirror type, String over, Next next) {
        String item = fresh("v");
        return "for (" + name(type) + " " + item + " : " + over + ") { " + next.write(item, type) + " }";
    }

    private String source(Unit unit, MethodInvocationTree call, ExecutableElement target, String name, String owner, Scope scope, Next next) {
        var type = element(typeOf(unit, call));
        var given = call.getArguments();
        var texts = given.stream().map(argument -> bare(argument) instanceof LambdaExpressionTree || bare(argument) instanceof MemberReferenceTree || ofStream(typeOf(unit, argument)) ? "" : flat(unit, argument, scope)).toList();
        ExpressionTree on = call.getMethodSelect() instanceof MemberSelectTree select ? select.getExpression() : null;
        if (owner.startsWith("java.util.Optional")) {
            String value = fresh("v");
            return "{ " + box(type) + " " + value + " = " + flat(unit, on, scope) + "; if (" + value + " != null) { " + next.write(value, type) + " } }";
        }
        if (name.equals("stream") || name.equals("parallelStream")) {
            if (!owner.equals("java.util.Arrays")) return each(type, flat(unit, on, scope), next);
            if (given.size() == 1) return each(type, texts.getFirst(), next);
            String array = fresh("a"), from = fresh("i"), to = fresh("n"), item = fresh("v");
            // An array has one name in native code.
            boolean named = bare(given.getFirst()) instanceof IdentifierTree;
            if (named) array = texts.getFirst();
            return (named ? "" : name(typeOf(unit, given.getFirst())) + " " + array + " = " + texts.getFirst() + "; ") + "int " + from + " = " + texts.get(1) + ", " + to + " = " + texts.get(2) + "; if (" + from + " > " + to
                    + ") throw new ArrayIndexOutOfBoundsException(\"origin(\" + " + from + " + \") > fence(\" + " + to + " + \")\"); if (" + from + " < 0) throw new ArrayIndexOutOfBoundsException(\"Array index out of range: \" + " + from
                    + "); if (" + to + " > " + array + ".length) throw new ArrayIndexOutOfBoundsException(\"Array index out of range: \" + " + to + "); for (; " + from + " < " + to + "; " + from + "++) { "
                    + name(type) + " " + item + " = " + array + "[" + from + "]; " + next.write(item, type) + " }";
        }
        if (name.equals("chars")) {
            String text = fresh("t"), at = fresh("i"), item = fresh("v");
            return "String " + text + " = " + flat(unit, on, scope) + "; for (int " + at + " = 0; " + at + " < " + text + ".length(); " + at + "++) { int " + item + " = " + text + ".charAt(" + at + "); " + next.write(item, type) + " }";
        }
        if (!owner.startsWith(STREAMS)) throw refused(unit, call, "a stream of " + owner + "." + name + " has no native form yet: write the loop");
        switch (name) {
            case "empty": return "";
            case "of": {
                if (given.size() == 1 && typeOf(unit, given.getFirst()) instanceof ArrayType) return each(type, texts.getFirst(), next);
                return each(type, type.getKind().isPrimitive() ? "new " + type + "[] {" + String.join(", ", texts) + "}" : "java.util.List.<" + box(type) + ">of(" + String.join(", ", texts) + ")", next);
            }
            case "range", "rangeClosed": {
                String item = fresh("v"), to = fresh("n");
                String start = name(type) + " " + item + " = " + texts.get(0) + ", " + to + " = " + texts.get(1);
                // The last value may be the greatest that the type has.
                return name.equals("range") ? "for (" + start + "; " + item + " < " + to + "; " + item + "++) { " + next.write(item, type) + " }"
                        : start + "; for (boolean " + to + "m = " + item + " <= " + to + "; " + to + "m; ) { { " + next.write(item, type) + " } if (" + item + " == " + to + ") " + to + "m = false; else " + item + "++; }";
            }
            case "iterate", "generate": {
                String item = fresh("v"), go = fresh("g");
                var step = given.getLast();
                String test = given.size() == 3 ? "if (!(" + apply(unit, call, given.get(1), List.of(item), scope) + ")) break; " : "";
                if (name.equals("generate")) return "for (boolean " + go + " = true; " + go + "; ) { " + name(type) + " " + item + " = " + apply(unit, call, step, List.of(), scope) + "; " + next.write(item, type) + " }";
                return name(type) + " " + item + " = " + texts.getFirst() + "; for (boolean " + go + " = true; " + go + "; ) { " + test + "{ " + next.write(item, type) + " } " + item + " = " + apply(unit, call, step, List.of(item), scope) + "; }";
            }
            case "concat": return "{ " + steps(unit, given.get(0), scope, next) + " } { " + steps(unit, given.get(1), scope, next) + " }";
            default: throw refused(unit, call, "Stream." + name + " has no native form yet: write the loop");
        }
    }

    /** A Comparator that is given to a sort: written there, with the lambda of a variable in its place. */
    private String comparator(Unit unit, ExpressionTree given, Scope scope) {
        return held(unit, given, scope) instanceof Fn function && bare(given) instanceof IdentifierTree ? flatFunction(function) : flat(unit, given, scope);
    }

    /** The code of the last operation, which returns the result. */
    private String last(Unit unit, MethodInvocationTree call, Source source, TypeMirror type, Scope scope) {
        String name = ((ExecutableElement) element(unit, call)).getSimpleName().toString(), result = fresh("r");
        var given = call.getArguments();
        var gives = typeOf(unit, call);
        switch (name) {
            case "forEach", "forEachOrdered": return source.write((item, held) -> apply(unit, call, given.getFirst(), List.of(item), scope) + ";");
            case "anyMatch": return source.write((item, held) -> "if (" + apply(unit, call, given.getFirst(), List.of(item), scope) + ") return true;") + " return false;";
            case "allMatch": return source.write((item, held) -> "if (!(" + apply(unit, call, given.getFirst(), List.of(item), scope) + ")) return false;") + " return true;";
            case "noneMatch": return source.write((item, held) -> "if (" + apply(unit, call, given.getFirst(), List.of(item), scope) + ") return false;") + " return true;";
            case "findFirst", "findAny": return "for (boolean " + result + " = true; " + result + "; " + result + " = false) { " + source.write((item, held) -> "if (" + result + ") return " + item + ";") + " } return null;";
            case "count": return "long " + result + " = 0; " + source.write((item, held) -> result + "++;") + " return " + result + ";";
            case "sum": {
                if (type.getKind() == TypeKind.DOUBLE) return precise(source, scope, null, result) + " return " + result + ";";
                return name(type) + " " + result + " = 0; " + source.write((item, held) -> result + " += " + item + ";") + " return " + result + ";";
            }
            case "average": {
                String many = fresh("n");
                if (type.getKind() == TypeKind.DOUBLE) return "long[] " + many + " = {0}; " + precise(source, scope, many, result) + " if (" + many + "[0] == 0) return null; return " + result + " / " + many + "[0];";
                return "long " + result + " = 0, " + many + " = 0; " + source.write((item, held) -> result + " += " + item + "; " + many + "++;") + " if (" + many + " == 0) return null; return (double) " + result + " / " + many + ";";
            }
            case "min", "max": {
                if (given.isEmpty()) {
                    String any = fresh("f");
                    return "boolean " + any + " = false; " + name(type) + " " + result + " = 0; " + source.write((item, held) -> "if (!" + any + ") { " + any + " = true; " + result + " = " + item + "; } else " + result + " = Math." + name + "(" + result + ", " + item + ");")
                            + " if (!" + any + ") return null; return " + result + ";";
                }
                return "java.util.ArrayList<" + box(type) + "> " + result + " = new java.util.ArrayList<>(); " + source.write((item, held) -> result + ".add(" + item + ");") + " if (" + result + ".isEmpty()) return null; return java.util.Collections."
                        + name + "(" + result + ", " + comparator(unit, given.getFirst(), scope) + ");";
            }
            case "reduce": {
                if (given.size() == 1) {
                    String any = fresh("f");
                    String first = type.getKind().isPrimitive() ? name(type) + " " + result + " = 0; " : "java.util.ArrayList<" + box(type) + "> " + result + "l = new java.util.ArrayList<>(); ";
                    if (type.getKind().isPrimitive()) {
                        return "boolean " + any + " = false; " + first + source.write((item, held) -> "if (!" + any + ") { " + any + " = true; " + result + " = " + item + "; } else " + result + " = " + apply(unit, call, given.getFirst(), List.of(result, item), scope) + ";")
                                + " if (!" + any + ") return null; return " + result + ";";
                    }
                    return first + source.write((item, held) -> "if (" + result + "l.isEmpty()) " + result + "l.add(" + item + "); else { " + name(type) + " " + result + " = " + result + "l.get(0); " + result + "l.set(0, "
                            + apply(unit, call, given.getFirst(), List.of(result, item), scope) + "); }") + " if (" + result + "l.isEmpty()) return null; return " + result + "l.get(0);";
                }
                return name(gives) + " " + result + " = " + flat(unit, given.getFirst(), scope) + "; " + source.write((item, held) -> result + " = " + apply(unit, call, given.get(1), List.of(result, item), scope) + ";") + " return " + result + ";";
            }
            case "toList": return "java.util.ArrayList<" + box(type) + "> " + result + " = new java.util.ArrayList<>(); " + source.write((item, held) -> result + ".add(" + item + ");") + " return java.util.List.copyOf(" + result + ");";
            case "toArray": {
                var part = gives instanceof ArrayType array ? array.getComponentType() : type;
                if (part.toString().equals("java.lang.Object")) throw refused(unit, call, "toArray() gives an Object[]: write toArray(String[]::new)");
                String at = fresh("i"), array = fresh("a");
                return "java.util.ArrayList<" + box(type) + "> " + result + " = new java.util.ArrayList<>(); " + source.write((item, held) -> result + ".add(" + item + ");") + " " + name(part) + "[] " + array + " = new " + name(part) + "[" + result
                        + ".size()]; for (int " + at + " = 0; " + at + " < " + array + ".length; " + at + "++) " + array + "[" + at + "] = " + result + ".get(" + at + "); return " + array + ";";
            }
            case "collect": {
                if (given.size() == 3) return name(gives) + " " + result + " = " + apply(unit, call, given.getFirst(), List.of(), scope) + "; " + source.write((item, held) -> apply(unit, call, given.get(1), List.of(result, item), scope) + ";") + " return " + result + ";";
                var made = collected(unit, given.getFirst(), type, source, scope);
                return made.code + " return " + made.value + ";";
            }
            default: throw refused(unit, call, "the stream operation " + name + " has no native form yet: write the loop");
        }
    }

    /** DoubleStream.sum: the low bits that a sum loses are carried along (Kahan), as Java 17 and later do it. many: counts too. */
    private String precise(Source source, Scope scope, String many, String result) {
        String lost = fresh("d"), plain = fresh("d"), next = fresh("d"), sum = fresh("d");
        return "double " + result + " = 0, " + lost + " = 0, " + plain + " = 0; " + source.write((item, held) -> "{ double " + next + " = " + item + " - " + lost + ", " + sum + " = " + result + " + " + next + "; " + lost + " = (" + sum + " - " + result + ") - "
                + next + "; " + result + " = " + sum + "; " + plain + " += " + item + "; " + (many == null ? "" : many + "[0]++; ") + "}") + " " + result + " -= " + lost + "; if (Double.isNaN(" + result + ") && Double.isInfinite(" + plain + ")) " + result + " = " + plain + ";";
    }

    /** Code that makes a value, and the expression that has it. */
    private record Value(String code, String value, TypeMirror type) {}

    /** What a Collector makes of the elements. */
    private Value collected(Unit unit, ExpressionTree collector, TypeMirror type, Source source, Scope scope) {
        collector = bare(collector);
        if (!(collector instanceof MethodInvocationTree call) || !(element(unit, call) instanceof ExecutableElement target) || !target.getEnclosingElement().toString().equals("java.util.stream.Collectors")) {
            throw refused(unit, collector, "native code takes a collector of Collectors, written there");
        }
        String name = target.getSimpleName().toString(), result = fresh("r");
        var given = call.getArguments();
        var gives = bound(((DeclaredType) typeOf(unit, call)).getTypeArguments().getLast());
        Function<Integer, TypeMirror> argument = index -> bound(((DeclaredType) gives).getTypeArguments().get(index));
        switch (name) {
            case "toList", "toUnmodifiableList":
                return new Value("java.util.ArrayList<" + box(type) + "> " + result + " = new java.util.ArrayList<>(); " + source.write((item, held) -> result + ".add(" + item + ");"), name.equals("toList") ? result : "java.util.List.copyOf(" + result + ")", gives);
            case "toSet", "toUnmodifiableSet":
                return new Value("java.util.HashSet<" + box(type) + "> " + result + " = new java.util.HashSet<>(); " + source.write((item, held) -> result + ".add(" + item + ");"), name.equals("toSet") ? result : "java.util.Set.copyOf(" + result + ")", gives);
            case "toCollection":
                return new Value(name(gives) + " " + result + " = " + apply(unit, call, given.getFirst(), List.of(), scope) + "; " + source.write((item, held) -> result + ".add(" + item + ");"), result, gives);
            case "joining": {
                String parts = given.isEmpty() ? "\"\"" : given.stream().map(part -> flat(unit, part, scope)).collect(Collectors.joining(", "));
                return new Value("java.util.StringJoiner " + result + " = new java.util.StringJoiner(" + parts + "); " + source.write((item, held) -> result + ".add(" + item + ");"), result + ".toString()", gives);
            }
            case "counting": return new Value("long " + result + " = 0; " + source.write((item, held) -> result + "++;"), result, gives);
            case "summingInt", "summingLong": {
                String kind = name.equals("summingInt") ? "int" : "long";
                return new Value(kind + " " + result + " = 0; " + source.write((item, held) -> result + " += " + apply(unit, call, given.getFirst(), List.of(item), scope) + ";"), result, gives);
            }
            case "averagingInt", "averagingLong": {
                String many = fresh("n");
                return new Value("long " + result + " = 0, " + many + " = 0; " + source.write((item, held) -> result + " += " + apply(unit, call, given.getFirst(), List.of(item), scope) + "; " + many + "++;"),
                        "(" + many + " == 0 ? 0.0 : (double) " + result + " / " + many + ")", gives);
            }
            case "summingDouble", "averagingDouble": {
                String many = name.equals("averagingDouble") ? fresh("n") : null;
                Source numbers = next -> source.write((item, held) -> {
                    String number = fresh("v");
                    return "double " + number + " = " + apply(unit, call, given.getFirst(), List.of(item), scope) + "; " + next.write(number, types.getPrimitiveType(TypeKind.DOUBLE));
                });
                return new Value((many == null ? "" : "long[] " + many + " = {0}; ") + precise(numbers, scope, many, result), many == null ? result : "(" + many + "[0] == 0 ? 0.0 : " + result + " / " + many + "[0])", gives);
            }
            case "minBy", "maxBy": {
                String method = fresh("");
                return new Value("java.util.ArrayList<" + box(type) + "> " + result + " = new java.util.ArrayList<>(); " + source.write((item, held) -> result + ".add(" + item + ");"),
                        "(" + result + ".isEmpty() ? null : java.util.Collections." + name.substring(0, 3) + "(" + result + ", " + comparator(unit, given.getFirst(), scope) + "))", gives);
            }
            case "mapping", "filtering", "flatMapping": {
                boolean mapped = name.equals("mapping");
                var part = mapped ? bound(resultOf(unit, given.getFirst())) : name.equals("flatMapping") ? element(bound(resultOf(unit, given.getFirst()))) : type;
                return collected(unit, given.get(1), part, next -> source.write((item, held) -> {
                    if (name.equals("filtering")) return "if (" + apply(unit, call, given.getFirst(), List.of(item), scope) + ") { " + next.write(item, held) + " }";
                    if (!mapped) return inner(unit, given.getFirst(), item, scope, next);
                    String made = fresh("v");
                    return name(part) + " " + made + " = " + apply(unit, call, given.getFirst(), List.of(item), scope) + "; " + next.write(made, part);
                }), scope);
            }
            case "reducing": {
                if (given.size() == 1) throw refused(unit, call, "reducing without a first value has no native form in a collector: give the first value");
                return new Value(name(gives) + " " + result + " = " + flat(unit, given.getFirst(), scope) + "; " + source.write((item, held) -> result + " = "
                        + apply(unit, call, given.getLast(), List.of(result, given.size() == 2 ? item : apply(unit, call, given.get(1), List.of(item), scope)), scope) + ";"), result, gives);
            }
            case "collectingAndThen": {
                var inner = collected(unit, given.getFirst(), type, source, scope);
                String whole = fresh("w");
                return new Value(inner.code + " " + name(inner.type) + " " + whole + " = " + inner.value + ";", apply(unit, call, given.get(1), List.of(whole), scope), gives);
            }
            case "toMap", "toUnmodifiableMap": {
                String map = given.size() == 4 ? apply(unit, call, given.get(3), List.of(), scope) : "new java.util.HashMap<>()";
                String kind = given.size() == 4 ? name(gives) : "java.util.HashMap<" + name(argument.apply(0)) + ", " + name(argument.apply(1)) + ">";
                return new Value(kind + " " + result + " = " + map + "; " + source.write((item, held) -> {
                    String key = fresh("k"), value = fresh("v"), old = fresh("o");
                    String both = name(argument.apply(0)) + " " + key + " = " + apply(unit, call, given.get(0), List.of(item), scope) + "; " + name(argument.apply(1)) + " " + value + " = " + apply(unit, call, given.get(1), List.of(item), scope) + "; ";
                    if (given.size() > 2) return both + result + ".merge(" + key + ", " + value + ", " + comparator(unit, given.get(2), scope) + ");";
                    return both + name(argument.apply(1)) + " " + old + " = " + result + ".putIfAbsent(" + key + ", " + value + "); if (" + old + " != null) throw new IllegalStateException(\"Duplicate key \" + " + key
                            + " + \" (attempted merging values \" + " + old + " + \" and \" + " + value + " + \")\");";
                }), name.equals("toMap") ? result : "java.util.Map.copyOf(" + result + ")", gives);
            }
            case "groupingBy", "partitioningBy": {
                boolean two = name.equals("partitioningBy");
                String map = given.size() == 3 ? apply(unit, call, given.get(1), List.of(), scope) : "new java.util.HashMap<>()";
                String key = name(argument.apply(0)), kind = given.size() == 3 ? ((TypeElement) ((DeclaredType) gives).asElement()).getQualifiedName().toString() : "java.util.HashMap";
                String lists = fresh("l"), part = "java.util.List<" + box(type) + ">";
                String code = kind + "<" + key + ", " + part + "> " + lists + " = " + map + "; " + (two ? lists + ".put(false, new java.util.ArrayList<>()); " + lists + ".put(true, new java.util.ArrayList<>()); " : "")
                        + source.write((item, held) -> {
                            String of = fresh("k");
                            return key + " " + of + " = " + apply(unit, call, given.getFirst(), List.of(item), scope) + "; " + lists + ".computeIfAbsent(" + of + ", " + of + "n -> new java.util.ArrayList<>()).add(" + item + ");";
                        });
                var after = given.size() == 1 ? null : bare(given.getLast());
                if (after == null || after instanceof MethodInvocationTree plain && ((ExecutableElement) element(unit, plain)).getSimpleName().contentEquals("toList")) return new Value(code, lists, gives);
                // The lists first, then what the second collector makes of each.
                String each = fresh("e"), value = fresh("w");
                var inner = collected(unit, after, type, next -> {
                    String item = fresh("v");
                    return "for (" + box(type) + " " + item + " : " + each + "l) { " + next.write(item, type) + " }";
                }, scope);
                return new Value(code + " " + kind + "<" + key + ", " + name(argument.apply(1)) + "> " + result + " = " + map + "; for (" + key + " " + each + " : " + lists + ".keySet()) { " + part + " " + each + "l = " + lists + ".get(" + each + "); "
                        + inner.code + " " + name(inner.type) + " " + value + " = " + inner.value + "; " + result + ".put(" + each + ", " + value + "); }", result, gives);
            }
            default: throw refused(unit, call, "Collectors." + name + " has no native form yet: write the loop");
        }
    }
}
