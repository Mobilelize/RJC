package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.BindingPatternTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.CaseTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.DeconstructionPatternTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.InstanceOfTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.PatternCaseLabelTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.SwitchExpressionTree;
import com.sun.source.tree.SwitchTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.YieldTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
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
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

/**
 * Generic methods, methods of records and sealed interfaces of native code, written as Java that has none of them. It runs before
 * RustKernelEmitter, whose javac checks the result again: a place that this class missed is a type error there, not another program.
 *
 * <ul>
 * <li>A generic static method becomes one method for each list of types that native code calls it with, as Rust's generics do. A box
 * that a type parameter stands for becomes the primitive: native code has no null.
 * <li>A method of a record becomes a static method with the record as its first parameter. The record keeps its own for JVM code.
 * <li>A sealed interface whose classes are records becomes a record of a number, which says the class, and of the components: classes
 * share a component of the same type. A call through the interface is a switch over that number.
 * <li>An enum becomes an int: 0 is null, the first constant is 1. Its fields and methods become static methods with a switch over
 * that number. A record that holds an enum has a twin that holds the number.
 * </ul>
 *
 * Lines stay where they are; {@link Result#original} finds the line that a line of a copy came from.
 */
final class JavaForms {
    /** The generated class with the methods of the records and interfaces. */
    static final String FORMS = "RjcForms";
    private static final String SELF = "self__", ENTRY = "__native", JVM = "dev.rjc.runtime.Jvm";
    private static final int MOST_COPIES = 2000, MOST_NESTED = 20;

    /** The sources to compile in place of those given. lines: for a generated file, the place that each line came from. */
    record Result(Path source, List<Path> helpers, List<Path> additional, Map<String, List<String>> lines) {
        private static final Pattern PLACE = Pattern.compile("(?m)^(.*?\\.java):(\\d+)(?=: )");

        /** The message with the user's files and lines in it. */
        String original(String message) {
            String placed = PLACE.matcher(message).replaceAll(found -> {
                var known = lines.get(found.group(1));
                int line = Integer.parseInt(found.group(2));
                return Matcher.quoteReplacement(known == null || line < 1 || line > known.size() ? found.group() : known.get(line - 1));
            });
            for (var file : lines.entrySet()) placed = placed.replace(file.getKey() + ": ", file.getValue().getFirst().replaceFirst(":\\d+$", "") + ": ");
            return placed;
        }
    }

    private record Unit(Path path, CompilationUnitTree tree, String text, ClassTree type, TypeElement symbol, List<MethodTree> authored) {}

    /** For the text of a value inside a collection: each record with its parts and the places that they have; a star when it writes its own text. */
    private static String kinds(Choice choice) {
        return choice.records.stream().map(record -> (record.getEnclosedElements().stream().anyMatch(member -> member instanceof ExecutableElement method && method.getSimpleName().contentEquals("toString") && !isGiven(method)) ? "*" : "")
                + OpenTypes.said(record.getSimpleName().toString().substring(record.getSimpleName().toString().lastIndexOf('$') + 1))
                + java.util.stream.IntStream.range(0, record.getRecordComponents().size()).mapToObj(index -> " " + record.getRecordComponents().get(index).getSimpleName() + ":" + choice.places.get(record).get(index)).collect(Collectors.joining()))
                .collect(Collectors.joining(";", "/* rjc kinds " + choice.name + "=", " */ "));
    }

    private static boolean isGiven(ExecutableElement method) { return method.getModifiers().contains(Modifier.FINAL); }
    private record Edit(int start, int end, String text) {}
    private record Chunk(String text, List<String> lines) {}

    /** A sealed interface: its records in the order of its permits clause, and the components of the record that stands for it. */
    private record Choice(TypeElement type, String name, List<TypeElement> records, List<TypeMirror> slots, Map<TypeElement, List<Integer>> places) {}

    /** What a pattern variable stands for: the whole value (null record), a record of it, or one component. */
    private record Bound(String operand, Choice choice, TypeElement record, int component) {}

    private final Trees trees;
    private final Types types;
    private final Elements elements;
    private final SourcePositions positions;
    private final List<Unit> natives = new ArrayList<>();
    private final Map<Element, Unit> owners = new HashMap<>();
    private final Map<Element, MethodTree> authored = new HashMap<>();
    private final Map<Element, Choice> choices = new LinkedHashMap<>();
    /** Public methods with an interface in their signature: the JVM calls a form that converts. */
    private final Set<Element> converted = new HashSet<>();
    /** What native code calls a method whose name is that of another one, or of the form that Java calls. */
    private final Map<Element, String> renamed = new HashMap<>();
    private final Map<String, String> copies = new LinkedHashMap<>();
    private final Set<String> names = new HashSet<>();
    private final ArrayDeque<Runnable> waiting = new ArrayDeque<>();
    private final Map<Unit, List<Chunk>> appended = new HashMap<>();
    private final List<Chunk> forms = new ArrayList<>();
    private final Set<Element> used = new HashSet<>();

    private JavaForms(Trees trees, Types types, Elements elements) {
        this.trees = trees;
        this.types = types;
        this.elements = elements;
        this.positions = trees.getSourcePositions();
    }

    static Result of(Path source, List<Path> helpers, List<Path> additional, List<Path> jars, java.util.Collection<RustFile> rustFiles, Path output) throws IOException {
        var unchanged = new Result(source, helpers, additional, Map.of());
        var all = new ArrayList<>(List.of(source));
        all.addAll(helpers);
        int count = all.size();
        boolean may = false;
        for (Path path : all) may |= !Files.isRegularFile(path) || FORM.matcher(Files.readString(path)).find() || twice(Files.readString(path)) || Files.readString(path).contains("NativeObject");
        if (!may || !all.stream().allMatch(Files::isRegularFile)) return unchanged;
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
            var units = new ArrayList<CompilationUnitTree>();
            task.parse().forEach(units::add);
            // One type for each file, as the compiler of native code wants it; anything else is its to refuse.
            for (var unit : units.subList(0, Math.min(count, units.size()))) {
                if (unit.getTypeDecls().size() != 1 || !(unit.getTypeDecls().getFirst() instanceof ClassTree)) return unchanged;
            }
            if (units.size() != all.size() || units.subList(0, count).stream().noneMatch(unit -> form((ClassTree) unit.getTypeDecls().getFirst()))) return unchanged;
            var methods = units.subList(0, count).stream().map(unit -> ((ClassTree) unit.getTypeDecls().getFirst()).getMembers().stream()
                    .filter(MethodTree.class::isInstance).map(MethodTree.class::cast).toList()).toList();
            task.analyze();
            RustKernelEmitter.requireValidJava(diagnostics, rustFiles);
            var pass = new JavaForms(Trees.instance(task), task.getTypes(), task.getElements());
            for (int index = 0; index < count; index++) {
                var tree = units.get(index);
                var type = (ClassTree) tree.getTypeDecls().getFirst();
                var symbol = (TypeElement) pass.trees.getElement(new TreePath(new TreePath(tree), type));
                var unit = new Unit(all.get(index), tree, tree.getSourceFile().getCharContent(true).toString(), type, symbol, methods.get(index));
                pass.natives.add(unit);
                pass.owners.put(symbol, unit);
                for (var method : unit.authored) pass.authored.put(pass.trees.getElement(TreePath.getPath(tree, method)), method);
            }
            return pass.run(additional, units.subList(count, units.size()), output);
        } catch (java.net.URISyntaxException failure) {
            throw new IOException("could not locate the trusted RJC runtime", failure);
        }
    }

    /** A first look without a parser; most sources have none of the forms. */
    private static final Pattern FORM = Pattern.compile("\\b(interface|record|enum)\\b|\\bstatic\\b[^;{}(]*<[^;{}()]*>[^;{}(]*\\(|\\bstatic\\b[^;{}(]*\\[\\s*][^;{}(]*=|\\.\\.\\.");

    /** The classes whose methods write any object as a text. */
    private static final Set<String> WRITING = Set.of("java.lang.String", "java.lang.StringBuilder", "java.lang.StringBuffer", "java.lang.AbstractStringBuilder", "java.util.Objects");

    private static boolean form(ClassTree type) {
        if (type.getKind() == Tree.Kind.INTERFACE || type.getKind() == Tree.Kind.ENUM) return true;
        boolean record = type.getKind() == Tree.Kind.RECORD;
        return record && (!type.getImplementsClause().isEmpty() || type.getMembers().stream().anyMatch(member -> member instanceof MethodTree method && method.getReturnType() == null)) || again(type) || type.getMembers().stream().anyMatch(member -> started(type, member)) || type.getMembers().stream().anyMatch(member -> ConstantTables.field(member) || member instanceof MethodTree many && !jvm(many) && variable(many) || member instanceof MethodTree method
                && !jvm(method) && method.getReturnType() != null && (record || !method.getTypeParameters().isEmpty()));
    }

    /** {@code int n = 1;} in a native object. */
    private static boolean started(ClassTree type, Tree member) {
        return type.getKind() == Tree.Kind.CLASS && !type.getImplementsClause().isEmpty() && member instanceof VariableTree field && field.getInitializer() != null
                && !field.getModifiers().getFlags().contains(Modifier.STATIC);
    }

    /** Whether two native methods have one name. */
    private static boolean again(ClassTree type) {
        var names = new HashSet<String>();
        return type.getMembers().stream().anyMatch(member -> member instanceof MethodTree method && !jvm(method) && method.getReturnType() != null && !names.add(method.getName().toString()));
    }

    /** int f(int... values) */
    private static boolean variable(MethodTree method) {
        return !method.getParameters().isEmpty() && method.getParameters().getLast().toString().contains("...");
    }

    private static final Pattern DECLARED = Pattern.compile("\\b(\\w+)\\s*\\([^()]*\\)\\s*(?:throws[^{;]*)?\\{");

    /** Whether the text may hold two methods of one name; a loop looks like a method here. */
    private static boolean twice(String text) {
        var names = new HashSet<String>(Set.of());
        return DECLARED.matcher(text).results().map(found -> found.group(1)).filter(name -> !Set.of("if", "for", "while", "switch", "catch", "synchronized", "try").contains(name)).anyMatch(name -> !names.add(name));
    }

    private static boolean jvm(MethodTree method) {
        return method.getModifiers().getAnnotations().stream().anyMatch(annotation -> Set.of("Jvm", JVM).contains(annotation.getAnnotationType().toString()));
    }

    /** Whether Java runs the method: it says so, or its class does. */
    private static boolean jvm(Unit unit, MethodTree method) {
        return jvm(method) || unit.type.getModifiers().getAnnotations().stream().anyMatch(annotation -> Set.of("Jvm", JVM).contains(annotation.getAnnotationType().toString()));
    }

    private Result run(List<Path> additional, List<CompilationUnitTree> jvmUnits, Path output) throws IOException {
        var main = natives.getFirst();
        for (var unit : natives) {
            if (unit.type.getKind() == Tree.Kind.INTERFACE) declare(unit);
            if (unit.type.getKind() == Tree.Kind.ENUM) enumeration(unit);
        }
        for (var unit : natives) {
            if (unit.type.getKind() != Tree.Kind.RECORD && unit.type.getKind() != Tree.Kind.CLASS) continue;
            for (var method : unit.authored) {
                var symbol = symbol(unit, method);
                if (!jvm(unit, method) && symbol.getModifiers().contains(Modifier.PUBLIC) && !JavaIdioms.written(unit.symbol) && unit.type.getKind() == Tree.Kind.CLASS && method.getTypeParameters().isEmpty()
                        && (crosses(symbol.getReturnType()) || symbol.getParameters().stream().anyMatch(parameter -> crosses(parameter.asType())))) {
                    boolean interfaces = choice(symbol.getReturnType()) != null || symbol.getParameters().stream().anyMatch(parameter -> choice(parameter.asType()) != null);
                    if (method.getReturnType() == null || interfaces && (!unit.type.getImplementsClause().isEmpty() || !symbol.getModifiers().contains(Modifier.STATIC))) {
                        throw unsupported(unit, method, "a public method or constructor of a native object takes and returns no interface, and a constructor no enum: use a private method, or a static method of the primary source");
                    }
                    requireSameAgain(unit, method, symbol.getReturnType());
                    converted.add(symbol);
                }
            }
            if (unit.type.getKind() != Tree.Kind.CLASS) continue;
            var numbers = new HashMap<String, Integer>();
            for (var method : unit.authored) {
                if (jvm(unit, method) || method.getReturnType() == null || !method.getTypeParameters().isEmpty()) continue;
                var symbol = symbol(unit, method);
                int number = numbers.merge(method.getName().toString(), 1, Integer::sum);
                if (symbol.getModifiers().contains(Modifier.PUBLIC) && !JavaIdioms.written(unit.symbol) && (number > 1 || symbol.isVarArgs())) converted.add(symbol);
                String last = (converted.contains(symbol) ? ENTRY : number > 1 ? "__" : "") + (number > 1 ? number : "");
                if (!last.isEmpty()) renamed.put(symbol, method.getName() + last);
            }
        }
        var rewritten = new LinkedHashMap<Unit, List<Edit>>();
        for (var unit : natives) {
            if (forJava(unit)) continue;
            var edits = new ArrayList<Edit>();
            if (unit.type.getKind() == Tree.Kind.RECORD) record(unit, edits);
            else if (unit.type.getKind() == Tree.Kind.CLASS) body(unit, edits);
            rewritten.put(unit, edits);
        }
        while (!waiting.isEmpty()) waiting.remove().run();
        for (var unit : natives) {
            for (var method : unit.authored) {
                if (method.getTypeParameters().isEmpty() || jvm(unit, method)) continue;
                if (unit.type.getKind() == Tree.Kind.CLASS && !JavaIdioms.written(unit.symbol) && !used.contains(symbol(unit, method))) {
                    throw unsupported(unit, method, "no native code calls the generic method " + method.getName() + ", so there are no types to compile it for: call it, or mark it @" + JVM);
                }
            }
        }
        for (var unit : jvmUnits) tablesInJvm(unit, unit, null);
        for (var unit : natives) for (var method : unit.authored) if (jvm(unit, method)) tablesInJvm(unit.tree, method, unit.symbol);
        for (var unit : jvmUnits) fromJvm(unit, unit);
        for (var unit : natives) for (var method : unit.authored) if (jvm(unit, method)) fromJvm(unit.tree, method);

        Path made = Files.createTempDirectory(Files.createDirectories(output.toAbsolutePath()), "forms-");
        var lines = new HashMap<String, List<String>>();
        var sources = new ArrayList<Path>();
        for (var entry : rewritten.entrySet()) {
            var unit = entry.getKey();
            var edits = entry.getValue();
            var added = appended.getOrDefault(unit, List.of());
            Path policy = unit.path.toAbsolutePath().resolveSibling("package-info.java");
            boolean guarded = Files.isRegularFile(policy) && Files.readString(policy).contains("Guarantee");
            if (edits.isEmpty() && added.isEmpty() && !guarded) {
                sources.add(unit.path);
                continue;
            }
            if (!Objects.equals(Objects.toString(unit.tree.getPackageName()), Objects.toString(main.tree.getPackageName()))
                    && java.util.stream.Stream.concat(edits.stream().map(Edit::text), added.stream().map(Chunk::text))
                            .anyMatch(text -> text.contains(FORMS + ".") || choices.values().stream().anyMatch(choice -> text.contains(choice.name)))) {
                throw unsupported(unit, unit.type, "sealed interfaces and methods of records of native code are used in one package only, here " + main.tree.getPackageName());
            }
            int close = unit.text.lastIndexOf('}', end(unit, unit.type) - 1);
            String place = unit.path.toAbsolutePath().normalize().toString();
            String head = apply(unit.text.substring(0, close), 0, edits, true);
            var from = new ArrayList<String>();
            for (int line = 1; line <= head.lines().count() + 1; line++) from.add(place + ":" + line);
            Path folder = Files.createDirectories(made.resolve(Objects.toString(unit.tree.getPackageName(), "")));
            sources.add(write(folder.resolve(unit.path.getFileName().toString()), head, added, unit.text.substring(close), from, lines));
            if (guarded) Files.writeString(folder.resolve("package-info.java"), Files.readString(policy));
        }
        String header = main.tree.getPackageName() == null ? "" : "package " + main.tree.getPackageName() + "; ";
        for (var choice : choices.values()) {
            if (!names.contains(choice.name)) continue;
            Files.writeString(made.resolve(choice.name + ".java"), header + flat(choice));
            sources.add(made.resolve(choice.name + ".java"));
        }
        for (var unit : natives) {
            if (!twin(unit.symbol) || !names.contains(twinName(unit.symbol))) continue;
            Files.writeString(made.resolve(twinName(unit.symbol) + ".java"), header + twinText(unit));
            sources.add(made.resolve(twinName(unit.symbol) + ".java"));
        }
        if (!forms.isEmpty()) {
            sources.add(write(made.resolve(FORMS + ".java"), header + "/** Generated: methods of records and interfaces for native code. */ final class " + FORMS
                    + " { private " + FORMS + "() {} ", forms, "}\n", new ArrayList<>(List.of(place(main, main.type))), lines));
        }
        var others = new ArrayList<>(additional);
        natives.stream().filter(this::forJava).map(Unit::path).forEach(others::add);
        return new Result(sources.getFirst(), sources.subList(1, sources.size()), others, lines);
    }

    private static Path write(Path file, String head, List<Chunk> chunks, String tail, List<String> from, Map<String, List<String>> lines) throws IOException {
        var text = new StringBuilder(head);
        for (var chunk : chunks) {
            text.append('\n').append(chunk.text);
            from.addAll(chunk.lines);
        }
        text.append('\n').append(tail);
        while (from.size() < text.toString().lines().count()) from.add(from.getLast());
        lines.put(file.toAbsolutePath().normalize().toString(), from);
        return Files.writeString(file, text);
    }

    /** JVM code has Java's records and interfaces, and no copy of a generic method of native code. */
    private void fromJvm(CompilationUnitTree unit, Tree code) {
        new TreePathScanner<Void, Void>() {
            @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                check(call, trees.getElement(getCurrentPath()));
                return super.visitMethodInvocation(call, ignored);
            }

            @Override public Void visitMemberReference(MemberReferenceTree reference, Void ignored) {
                check(reference, trees.getElement(getCurrentPath()));
                return super.visitMemberReference(reference, ignored);
            }

            private void check(Tree tree, Element target) {
                var method = authored.get(target);
                if (method == null || method.getTypeParameters().isEmpty() || jvm(method) || owners.get(target.getEnclosingElement()).type.getKind() != Tree.Kind.CLASS) return;
                throw new UnsupportedJava(unit.getSourceFile().getName() + ":" + unit.getLineMap().getLineNumber(positions.getStartPosition(unit, tree))
                        + ": JVM code calls the generic method " + target.getSimpleName() + ", which only native code can: native code has one copy for each type that it uses. Mark the method @"
                        + JVM + ", or call a native method without type parameters");
            }
        }.scan(code instanceof CompilationUnitTree ? new TreePath(unit) : TreePath.getPath(unit, code), null);
    }

    // ---- Interfaces ----

    private void declare(Unit unit) {
        if (!unit.type.getTypeParameters().isEmpty()) throw unsupported(unit, unit.type, "an interface of native code has no type parameters");
        for (var method : unit.authored) if (!method.getTypeParameters().isEmpty() && !jvm(method)) throw unsupported(unit, method, GENERIC_MEMBER);
        // Any other interface only bounds type parameters: there the class is known.
        if (!unit.symbol.getModifiers().contains(Modifier.SEALED)) return;
        var records = new ArrayList<TypeElement>();
        for (var permitted : unit.symbol.getPermittedSubclasses()) {
            var type = (TypeElement) ((DeclaredType) permitted).asElement();
            if (type.getKind() != ElementKind.RECORD || !owners.containsKey(type)) {
                throw unsupported(unit, unit.type, type.getSimpleName() + " is no record in a file of its own among the native sources: a sealed interface of native code permits only those");
            }
            records.add(type);
        }
        var slots = new ArrayList<TypeMirror>();
        var places = new HashMap<TypeElement, List<Integer>>();
        for (var record : records) {
            var taken = new ArrayList<Integer>();
            for (var component : record.getRecordComponents()) {
                int slot = 0;
                while (slot < slots.size() && (taken.contains(slot) || !types.isSameType(slots.get(slot), component.asType()))) slot++;
                if (slot == slots.size()) slots.add(component.asType());
                taken.add(slot);
            }
            places.put(record, taken);
        }
        choices.put(unit.symbol, new Choice(unit.symbol, "Rjc" + unit.symbol.getSimpleName(), records, slots, places));
    }

    private static final String GENERIC_MEMBER = "a method of a record or an interface has no type parameters in native code: make it a static method of a class, or mark it @" + JVM;

    private Choice choice(TypeMirror type) {
        return type instanceof DeclaredType declared ? choices.get(declared.asElement()) : null;
    }

    private TypeElement recordOf(TypeMirror type) {
        return type instanceof DeclaredType declared && declared.asElement() instanceof TypeElement element && element.getKind() == ElementKind.RECORD && owners.containsKey(element) ? element : null;
    }

    private String flat(Choice choice) {
        String open = choice.type.getModifiers().contains(Modifier.PUBLIC) ? "public " : "", type = choice.type.getQualifiedName().toString();
        var text = new StringBuilder("/** Generated: a value of ").append(choice.type.getSimpleName()).append(" in native code. */ ").append(kinds(choice)).append(open).append("record ").append(choice.name).append("(int kind");
        for (int slot = 0; slot < choice.slots.size(); slot++) text.append(", ").append(choice.slots.get(slot)).append(" c").append(slot);
        text.append(") {\n  @").append(JVM).append(" static ").append(choice.name).append(" of(").append(type).append(" given) {\n    java.util.Objects.requireNonNull(given);\n");
        for (var record : choice.records) {
            text.append("    if (given instanceof ").append(record.getQualifiedName()).append(") {\n      ").append(record.getQualifiedName()).append(" one = (").append(record.getQualifiedName())
                    .append(") given;\n      return ").append(made(choice, record, "one")).append(";\n    }\n");
        }
        text.append("    throw new IncompatibleClassChangeError(given.getClass().getName());\n  }\n  @").append(JVM).append(" static ").append(type).append(" value(").append(choice.name)
                .append(" given) {\n    switch (given.kind()) {\n");
        for (int kind = 0; kind < choice.records.size(); kind++) {
            text.append("      ").append(kind == choice.records.size() - 1 ? "default" : "case " + kind).append(": return ").append(taken(choice, choice.records.get(kind), "given")).append(";\n");
        }
        return text.append("    }\n  }\n}\n").toString();
    }

    private String made(Choice choice, TypeElement record, String value) {
        var places = choice.places.get(record);
        var text = new StringBuilder("new " + choice.name + "(" + choice.records.indexOf(record));
        for (int slot = 0; slot < choice.slots.size(); slot++) {
            int component = places.indexOf(slot);
            text.append(", ").append(component >= 0 ? value + "." + record.getRecordComponents().get(component).getSimpleName() + "()" : zero(choice.slots.get(slot)));
        }
        return text.append(")").toString();
    }

    private static String taken(Choice choice, TypeElement record, String value) {
        return choice.places.get(record).stream().map(slot -> value + ".c" + slot + "()").collect(Collectors.joining(", ", "new " + record.getQualifiedName() + "(", ")"));
    }

    private String zero(TypeMirror type) {
        if (type.getKind() == TypeKind.BOOLEAN) return "false";
        if (type.getKind().isPrimitive()) return "(" + type + ") 0";
        var record = recordOf(type);
        // A String that this record does not have; nothing reads it.
        if (type.toString().equals("java.lang.String")) return "\"\"";
        // The compiler of native code refuses such a component, with its place.
        if (record == null) return "null";
        if (RecordConstructors.own(trees, record) instanceof MethodTree own) {
            throw unsupported(owners.get(record), own, "a sealed interface of native code has a place for this record also in the values without one, and this constructor may refuse the zeros there: use a static method in its place");
        }
        return record.getRecordComponents().stream().map(component -> zero(component.asType())).collect(Collectors.joining(", ", "new " + record.getQualifiedName() + "(", ")"));
    }

    /** The function of the forms that makes the interface's value of a record. */
    private String wrap(Choice choice, TypeElement record) {
        names.add(choice.name);
        return FORMS + "." + form("of " + choice.name + record, choice.type.getSimpleName() + "_of_" + record.getSimpleName(), name -> () -> generated(choice.type,
                "static " + choice.name + " " + name + "(" + name(record.asType(), false) + " given) { return " + made(choice, record, "given") + "; }"));
    }

    private String unwrap(Choice choice, TypeElement record) {
        names.add(choice.name);
        return FORMS + "." + form("as " + choice.name + record, choice.type.getSimpleName() + "_as_" + record.getSimpleName(), name -> () -> generated(choice.type,
                "static " + name(record.asType(), false) + " " + name + "(" + choice.name + " given) { return " + taken(choice, record, "given") + "; }"));
    }

    private void generated(TypeElement origin, String text) {
        var unit = owners.get(origin);
        forms.add(new Chunk(text, List.of(place(unit, unit.type))));
    }

    /** A call through the interface: the method of each record. */
    private String dispatch(Choice choice, ExecutableElement target) {
        names.add(choice.name);
        return FORMS + "." + form("call " + choice.name + target + target.getEnclosingElement(), choice.type.getSimpleName() + "_" + target.getSimpleName(), name -> () -> {
            String parameters = target.getParameters().stream().map(parameter -> ", " + name(parameter.asType(), false) + " " + parameter.getSimpleName()).collect(Collectors.joining());
            String arguments = target.getParameters().stream().map(parameter -> ", " + parameter.getSimpleName()).collect(Collectors.joining());
            boolean gives = target.getReturnType().getKind() != TypeKind.VOID;
            var text = new StringBuilder("static ").append(name(target.getReturnType(), false)).append(' ').append(name).append('(').append(choice.name).append(' ').append(SELF).append(parameters)
                    .append(") { switch (").append(SELF).append(".kind()) {");
            for (int kind = 0; kind < choice.records.size(); kind++) {
                var record = choice.records.get(kind);
                text.append(kind == choice.records.size() - 1 ? " default: " : " case " + kind + ": ").append(gives ? "return " : "");
                int accessor = accessor(record, target);
                if (accessor >= 0) {
                    text.append(SELF).append(".c").append(choice.places.get(record).get(accessor)).append("();");
                    continue;
                }
                var own = implementation(record, target);
                if (own == null) throw new UnsupportedJava(place(owners.get(record), owners.get(record).type) + ": " + record.getSimpleName() + "." + target.getSimpleName()
                        + " is not among the native methods, and native code calls it through " + choice.type.getSimpleName());
                String call = method(record, own) + "(" + unwrap(choice, record) + "(" + SELF + ")" + arguments + ")";
                var result = recordOf(own.getReturnType());
                var wanted = choice(target.getReturnType());
                text.append(result != null && wanted != null ? wrap(wanted, result) + "(" + call + ")" : call).append(gives ? ";" : "; break;");
            }
            generated(choice.type, text.append(" } }").toString());
        });
    }

    /** The name of a generated method, whose text is written once, later. */
    private String form(String key, String wanted, java.util.function.Function<String, Runnable> text) {
        String known = copies.get(key);
        if (known != null) return known;
        if (copies.size() >= MOST_COPIES) throw new UnsupportedJava(place(natives.getFirst(), natives.getFirst().type) + ": more than " + MOST_COPIES + " copies of generic methods and methods of records");
        // A nested type is Outer$Nested (NestedTypes); the name of a native method has no such sign.
        wanted = wanted.replace('$', '_');
        String name = wanted;
        for (int number = 2; !names.add("() " + name); number++) name = wanted + "_" + number;
        copies.put(key, name);
        waiting.add(text.apply(name));
        return name;
    }

    // ---- Methods of records ----

    private static int accessor(TypeElement record, ExecutableElement target) {
        if (!target.getParameters().isEmpty()) return -1;
        var components = record.getRecordComponents();
        for (int index = 0; index < components.size(); index++) if (components.get(index).getSimpleName().equals(target.getSimpleName())) return index;
        return -1;
    }

    /** The method that a call on the record runs: its own, or a default method of an interface. Null if native code has none. */
    private ExecutableElement implementation(TypeElement record, ExecutableElement target) {
        for (var member : elements.getAllMembers(record)) {
            if (!(member instanceof ExecutableElement method) || !method.getSimpleName().equals(target.getSimpleName())) continue;
            if (!method.equals(target) && !elements.overrides(method, target, record)) continue;
            var tree = authored.get(method);
            return tree == null || tree.getBody() == null || jvm(tree) ? null : method;
        }
        return null;
    }

    /**
     * Whether a method is the equals, hashCode or toString that Java gives a record, also for the records in it. An enum has a hash
     * and a name of its own, which its number in native code does not show.
     */
    private boolean given(TypeElement record, ExecutableElement target) {
        return given(record, target.getSimpleName().toString(), target.getParameters().size());
    }

    private boolean given(TypeElement record, String name, int parameters) {
        if (!Set.of("equals", "hashCode", "toString").contains(name) || parameters != (name.equals("equals") ? 1 : 0)) return false;
        for (var member : record.getEnclosedElements()) {
            if (member instanceof ExecutableElement method && method.getSimpleName().contentEquals(name) && authored.containsKey(method)
                    && method.getParameters().size() == parameters) return false;
        }
        return record.getRecordComponents().stream().map(component -> component.asType()).allMatch(type -> type.getKind().isPrimitive() || type.toString().equals("java.lang.String")
                || type instanceof DeclaredType whole && ((TypeElement) whole.asElement()).getQualifiedName().toString().startsWith("java.util.")
                || name.equals("equals") && enumOf(type) != null || recordOf(type) instanceof TypeElement nested && given(nested, name, parameters));
    }

    /** The static form of a method of a record or an interface; record: the class of this, null for a static method. */
    private String method(TypeElement record, ExecutableElement method) {
        var unit = owners.get(method.getEnclosingElement());
        var tree = authored.get(method);
        String of = (record == null ? method.getEnclosingElement() : record).getSimpleName().toString();
        return FORMS + "." + form("method " + of + method + method.getEnclosingElement(), of + "_" + method.getSimpleName(), name -> () -> {
            if (!method.getTypeParameters().isEmpty()) throw unsupported(unit, tree, GENERIC_MEMBER);
            var copy = new Copy(unit, Map.of(), record, true, method);
            var path = TreePath.getPath(unit.tree, tree);
            copy.scan(new TreePath(path, tree.getReturnType()), null);
            for (var parameter : tree.getParameters()) copy.scan(new TreePath(path, parameter), null);
            copy.scan(new TreePath(path, tree.getBody()), null);
            String parameters = tree.getParameters().isEmpty() ? "" : flatten(copy.text(start(unit, tree.getParameters().getFirst()), end(unit, tree.getParameters().getLast())));
            String self = record == null ? "" : name(record.asType(), false) + " " + SELF + (parameters.isEmpty() ? "" : ", ");
            String annotations = tree.getModifiers().getAnnotations().stream().map(Object::toString).filter(annotation -> !annotation.contains("Override")).map(annotation -> annotation + " ")
                    .collect(Collectors.joining());
            String text = annotations + "static " + flatten(copy.text(start(unit, tree.getReturnType()), end(unit, tree.getReturnType()))) + " " + name + "(" + self + parameters + ") "
                    + copy.text(start(unit, tree.getBody()), end(unit, tree.getBody()));
            forms.add(new Chunk(text, places(unit, tree.getBody())));
        });
    }

    /**
     * What makes a record: {@code new}, which gives the components their values and does nothing else in native code, or the static form of
     * the constructor that the record writes itself.
     */
    private String constructor(TypeElement record, ExecutableElement constructor) {
        var tree = authored.get(constructor);
        if (tree == null) return "new " + name(record.asType(), false);
        var unit = owners.get(record);
        if (jvm(tree)) throw unsupported(unit, tree, "native code makes values of this record, so its constructor cannot be @" + JVM);
        if (constructor.isVarArgs()) throw unsupported(unit, tree, "a constructor of a record with a variable number of arguments has no native form: use a static method");
        return FORMS + "." + form("new " + record + constructor, record.getSimpleName() + "_new", name -> () -> {
            var path = TreePath.getPath(unit.tree, tree);
            var body = new TreePath(path, tree.getBody());
            String type = name(record.asType(), false);
            var components = record.getRecordComponents().stream().map(component -> component.getSimpleName().toString()).toList();
            boolean compact = !unit.text.substring(start(unit, tree), start(unit, tree.getBody())).stripTrailing().endsWith(")") && tree.getThrows().isEmpty();
            boolean other = !compact && tree.getBody().getStatements().stream().anyMatch(statement -> statement.toString().startsWith("this("));
            var copy = new Copy(unit, Map.of(), null, true, constructor);
            copy.making = record;
            copy.canonical = !compact && !other;
            for (var statement : tree.getBody().getStatements()) {
                // javac writes super() and, after a compact constructor, this.name = name.
                if (statement.toString().replaceAll("[;\\s]", "").equals("super()") || compact && statement.toString().startsWith("this.")) continue;
                copy.scan(new TreePath(body, statement), null);
            }
            String parameters = constructor.getParameters().stream().map(parameter -> name(parameter.asType(), false) + " " + parameter.getSimpleName()).collect(Collectors.joining(", "));
            String text = copy.text(start(unit, tree.getBody()) + 1, end(unit, tree.getBody()) - 1);
            String first = compact || other ? "" : record.getRecordComponents().stream().map(component -> name(component.asType(), false) + " " + component.getSimpleName() + MADE + "; ").collect(Collectors.joining());
            String last = other ? MADE : "new " + type + components.stream().map(component -> compact ? component : component + MADE).collect(Collectors.joining(", ", "(", ")"));
            forms.add(new Chunk("static " + type + " " + name + "(" + parameters + ") { " + first + text + " return " + last + "; }", places(unit, tree.getBody())));
        });
    }

    /** Ends the name of the variable for a component that a constructor assigns; alone, the record that this(...) made. */
    private static final String MADE = "made__";

    /** Java makes a record that native code gives it again, with its constructor. */
    private void requireSameAgain(Unit unit, MethodTree method, TypeMirror given) {
        var changing = RecordConstructors.changing(trees, given);
        if (changing != null) throw unsupported(unit, method, changing.getSimpleName() + RecordConstructors.CHANGES);
    }

    private static String flatten(String text) {
        return text.replaceAll("//[^\n]*\n", " ").replaceAll("\\s+", " ");
    }

    /** A record: its methods are the JVM's, and native code has copies of them. */
    private void record(Unit unit, List<Edit> edits) {
        for (var method : unit.authored) {
            if (method.getReturnType() == null) {
                constructor(unit.symbol, symbol(unit, method));
                edits.add(new Edit(start(unit, method), start(unit, method), "@" + JVM + " "));
                continue;
            }
            if (jvm(method)) continue;
            var symbol = symbol(unit, method);
            if (accessor(unit.symbol, symbol) >= 0) throw unsupported(unit, method, "a record of native code keeps the accessor that Java gives it: " + method.getName() + " needs another name");
            if (!method.getTypeParameters().isEmpty()) throw unsupported(unit, method, GENERIC_MEMBER);
            edits.add(new Edit(start(unit, method), start(unit, method), "@" + JVM + " "));
            method(symbol.getModifiers().contains(Modifier.STATIC) ? null : unit.symbol, symbol);
        }
    }

    // ---- Classes ----

    private void body(Unit unit, List<Edit> edits) {
        var type = TreePath.getPath(unit.tree, unit.type);
        // Java gives the fields their first values at the start of the constructor, in the order of the source.
        var first = new StringBuilder();
        for (var member : unit.type.getMembers()) {
            if (!started(unit.type, member)) continue;
            var field = (VariableTree) member;
            var path = new TreePath(type, member);
            var copy = new Copy(unit, Map.of(), null, false, trees.getElement(path));
            copy.giveAt(path, field.getInitializer(), trees.getElement(path).asType());
            first.append(" this.").append(field.getName()).append(" = ");
            if (field.getInitializer() instanceof NewArrayTree values && values.getType() == null) first.append("new ").append(name(trees.getElement(path).asType(), false)).append(' ');
            first.append(flatten(copy.text(start(unit, field.getInitializer()), end(unit, field.getInitializer())))).append(';');
        }
        boolean constructed = false;
        for (var member : unit.type.getMembers()) {
            if (member instanceof MethodTree method) {
                if (!unit.authored.contains(method) || jvm(unit, method)) continue;
                if (!method.getTypeParameters().isEmpty()) {
                    if (!symbol(unit, method).getModifiers().contains(Modifier.STATIC)) throw unsupported(unit, method, "a generic method of native code is static");
                    edits.add(new Edit(start(unit, method), end(unit, method), ""));
                    continue;
                }
            }
            var copy = new Copy(unit, Map.of(), null, false, trees.getElement(new TreePath(type, member)));
            if (ConstantTables.field(member)) {
                // Java's array is another one than that of native code, so no other Java code may write it.
                var modifiers = ((VariableTree) member).getModifiers();
                if (!modifiers.getFlags().contains(Modifier.PRIVATE)) {
                    var word = Pattern.compile("\\b(public|protected)\\b").matcher(unit.text).region(start(unit, member), end(unit, modifiers));
                    var hidden = word.find() ? new Edit(word.start(), word.end(), "private") : new Edit(start(unit, member), start(unit, member), "private ");
                    // int[] a = ..., b = ...: one modifier for both.
                    if (!edits.contains(hidden)) edits.add(hidden);
                }
            }
            if (!first.isEmpty() && member instanceof MethodTree method && unit.authored.contains(method) && method.getReturnType() == null) {
                constructed = true;
                int open = start(unit, method.getBody()) + 1;
                edits.add(new Edit(open, open, first.toString()));
            }
            copy.scan(new TreePath(type, member), null);
            if (started(unit.type, member)) {
                // The value is in the constructor, and what the declaration had for it is gone.
                var value = ((VariableTree) member).getInitializer();
                int from = unit.text.lastIndexOf('=', start(unit, value));
                copy.edits.removeIf(edit -> edit.start >= from && edit.end <= end(unit, value));
                copy.edits.add(new Edit(from, end(unit, value), ""));
            }
            edits.addAll(copy.edits);
            if (!(member instanceof MethodTree method) || !unit.authored.contains(method)) continue;
            if (converted.contains(symbol(unit, method))) {
                convert(unit, method, edits);
            } else if (renamed.containsKey(symbol(unit, method))) {
                int name = named(unit, method);
                edits.add(new Edit(name, name + method.getName().length(), renamed.get(symbol(unit, method))));
            }
            if (symbol(unit, method).isVarArgs()) {
                int dots = unit.text.indexOf("...", start(unit, method.getParameters().getLast()));
                edits.add(new Edit(dots, dots + 3, "[]"));
            }
        }
        if (!first.isEmpty() && !constructed) {
            int close = unit.text.lastIndexOf('}', end(unit, unit.type) - 1);
            edits.add(new Edit(close, close, (unit.symbol.getModifiers().contains(Modifier.PUBLIC) ? "public " : "") + unit.symbol.getSimpleName() + "() {" + first + " } "));
        }
    }

    // ---- Conversions ----

    /** {@code public static R f(Shape s)}: Java calls it as it is, and it calls the native method, which has the record that stands for a Shape. */
    private void convert(Unit unit, MethodTree method, List<Edit> edits) {
        var symbol = symbol(unit, method);
        String call = renamed.get(symbol) + symbol.getParameters().stream().map(parameter -> toNative(parameter.asType(), parameter.getSimpleName().toString())).collect(Collectors.joining(", ", "(", ")"));
        String text = "@" + JVM + (symbol.getModifiers().contains(Modifier.STATIC) ? " public static " : " public ") + symbol.getReturnType() + " " + method.getName() + symbol.getParameters().stream()
                .map(parameter -> (symbol.isVarArgs() && parameter.equals(symbol.getParameters().getLast()) ? ((ArrayType) parameter.asType()).getComponentType() + "..." : parameter.asType()) + " " + parameter.getSimpleName()).collect(Collectors.joining(", ", "(", ")"))
                + " { " + (enumOf(symbol.getReturnType()) != null ? "int given__ = " + call + "; return " + toJava(symbol.getReturnType(), "given__")
                        : (symbol.getReturnType().getKind() == TypeKind.VOID ? "" : "return ") + toJava(symbol.getReturnType(), call)) + "; } ";
        edits.add(new Edit(start(unit, method), start(unit, method), text));
        int name = named(unit, method);
        edits.add(new Edit(name, name + method.getName().length(), renamed.get(symbol)));
    }

    private int named(Unit unit, MethodTree method) {
        var found = Pattern.compile("\\b" + Pattern.quote(method.getName().toString()) + "\\s*\\(").matcher(unit.text);
        if (!found.find(end(unit, method.getReturnType()))) throw unsupported(unit, method, "the name of this method was not found in its source");
        return found.start();
    }

    /** The copy of a generic method for these types. */
    private String copy(ExecutableElement method, Map<Element, TypeMirror> bound) {
        used.add(method);
        var unit = owners.get(method.getEnclosingElement());
        var tree = authored.get(method);
        String key = method.getTypeParameters().stream().map(parameter -> bound.get(parameter).toString()).collect(Collectors.joining(", "));
        String wanted = method.getSimpleName() + method.getTypeParameters().stream().map(parameter -> "__" + bound.get(parameter).toString().replaceAll("[\\w.]*\\.", "").replaceAll("\\W+", "_"))
                .collect(Collectors.joining());
        return form("generic " + method + method.getEnclosingElement() + key, wanted, name -> () -> {
            var copy = new Copy(unit, bound, null, false, method);
            var path = TreePath.getPath(unit.tree, tree);
            copy.scan(new TreePath(path, tree.getReturnType()), null);
            for (var parameter : tree.getParameters()) copy.scan(new TreePath(path, parameter), null);
            copy.scan(new TreePath(path, tree.getBody()), null);
            int open = unit.text.lastIndexOf('<', start(unit, tree.getTypeParameters().getFirst())), close = unit.text.indexOf('>', end(unit, tree.getTypeParameters().getLast()));
            copy.edits.add(new Edit(open, close + 1, ""));
            int named = named(unit, tree);
            copy.edits.add(new Edit(named, named + method.getSimpleName().length(), name));
            // Public would be a method that Java calls.
            var modifiers = Pattern.compile("\\bpublic\\b").matcher(unit.text).region(start(unit, tree), open);
            if (!JavaIdioms.written(unit.symbol) && modifiers.find()) copy.edits.add(new Edit(modifiers.start(), modifiers.end(), ""));
            appended.computeIfAbsent(unit, ignored -> new ArrayList<>()).add(new Chunk(copy.text(start(unit, tree), end(unit, tree)), places(unit, tree)));
        });
    }

    // ---- Types ----

    private TypeMirror substitute(TypeMirror type, Map<Element, TypeMirror> bound) {
        return switch (type) {
            case null -> null;
            case TypeVariable variable when bound.containsKey(variable.asElement()) -> bound.get(variable.asElement());
            case javax.lang.model.type.WildcardType wild when wild.getExtendsBound() != null || wild.getSuperBound() != null -> substitute(wild.getExtendsBound() != null ? wild.getExtendsBound() : wild.getSuperBound(), bound);
            case ArrayType array -> types.getArrayType(substitute(array.getComponentType(), bound));
            case DeclaredType declared when !declared.getTypeArguments().isEmpty() -> types.getDeclaredType((TypeElement) declared.asElement(),
                    declared.getTypeArguments().stream().map(argument -> substitute(argument, bound)).toArray(TypeMirror[]::new));
            default -> type;
        };
    }

    /** What each type parameter in the declared type stands for in the actual one. */
    private void unify(TypeMirror declared, TypeMirror actual, Map<Element, TypeMirror> found) {
        if (declared instanceof javax.lang.model.type.WildcardType wild) {
            // List<? extends T> of a List<Integer>: T is Integer.
            var part = wild.getExtendsBound() != null ? wild.getExtendsBound() : wild.getSuperBound();
            if (part != null && actual != null) unify(part, actual instanceof javax.lang.model.type.WildcardType other ? other.getExtendsBound() != null ? other.getExtendsBound() : other.getSuperBound() : actual, found);
        } else if (declared instanceof TypeVariable variable && variable.asElement() instanceof TypeParameterElement) {
            found.putIfAbsent(variable.asElement(), actual);
        } else if (declared instanceof ArrayType left && actual instanceof ArrayType right) {
            unify(left.getComponentType(), right.getComponentType(), found);
        } else if (declared instanceof DeclaredType left && actual instanceof DeclaredType right && left.getTypeArguments().size() == right.getTypeArguments().size()) {
            for (int index = 0; index < left.getTypeArguments().size(); index++) unify(left.getTypeArguments().get(index), right.getTypeArguments().get(index), found);
        }
    }

    private TypeMirror unboxed(TypeMirror type) {
        try {
            return types.unboxedType(type);
        } catch (IllegalArgumentException none) {
            return null;
        }
    }

    // ---- Constant arrays ----

    private boolean table(Element element) {
        return element instanceof VariableElement field && field.getKind() == ElementKind.FIELD && owners.containsKey(field.getEnclosingElement())
                && ConstantTables.field(trees.getTree(field));
    }

    /** The constant array of another class, for the class that this text goes to: nothing writes one, so a second one with its values is the same. */
    private String tableHere(VariableElement field, Unit to) {
        var owner = (TypeElement) field.getEnclosingElement();
        String key = "table " + owner + "." + field + " in " + (to == null ? FORMS : to.symbol);
        String known = copies.get(key);
        if (known != null) return known;
        String name = owner.getSimpleName().toString().replace('$', '_') + "__" + field.getSimpleName();
        copies.put(key, name);
        waiting.add(() -> {
            var unit = owners.get(owner);
            var path = trees.getPath(field);
            var values = ((VariableTree) path.getLeaf()).getInitializer();
            var copy = new Copy(unit, Map.of(), null, true, field);
            copy.scan(new TreePath(path, values), null);
            var chunk = new Chunk("private static final " + name(field.asType(), false) + " " + name + " = " + copy.text(start(unit, values), end(unit, values)) + ";", places(unit, values));
            if (to == null) forms.add(chunk);
            else appended.computeIfAbsent(to, ignored -> new ArrayList<>()).add(chunk);
        });
        return name;
    }

    /** JVM code reads the array of its own class, and nothing else: native code has another array, which would not change with it. */
    private void tablesInJvm(CompilationUnitTree unit, Tree code, TypeElement own) {
        new TreePathScanner<Void, Void>() {
            @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                check();
                return null;
            }

            @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
                check();
                return super.visitMemberSelect(select, ignored);
            }

            private void check() {
                var path = getCurrentPath();
                if (!(trees.getElement(path) instanceof VariableElement field) || !table(field)) return;
                var above = path.getParentPath();
                boolean read = above.getLeaf() instanceof MemberSelectTree
                        || above.getLeaf() instanceof com.sun.source.tree.EnhancedForLoopTree
                        || above.getLeaf() instanceof com.sun.source.tree.ArrayAccessTree access && access.getExpression() == path.getLeaf()
                                && trees.getTypeMirror(above).getKind().isPrimitive() && switch (above.getParentPath().getLeaf()) {
                            case AssignmentTree write -> write.getVariable() != access;
                            case CompoundAssignmentTree write -> write.getVariable() != access;
                            case UnaryTree update -> !Set.of(Tree.Kind.PREFIX_INCREMENT, Tree.Kind.PREFIX_DECREMENT, Tree.Kind.POSTFIX_INCREMENT, Tree.Kind.POSTFIX_DECREMENT).contains(update.getKind());
                            default -> true;
                        };
                if (read && field.getEnclosingElement().equals(own)) return;
                throw new UnsupportedJava(Path.of(unit.getSourceFile().toUri()).toAbsolutePath().normalize() + ":" + unit.getLineMap().getLineNumber(positions.getStartPosition(unit, path.getLeaf()))
                        + ": the constant array " + field.getSimpleName() + " belongs to native code, and Java's array of that name is another one: Java code reads its elements in the class itself, or calls a native method for them");
            }
        }.scan(code instanceof CompilationUnitTree ? new TreePath(unit) : TreePath.getPath(unit, code), null);
    }

    // ---- Enums ----

    /** The enum among the native sources, or null. */
    private TypeElement enumOf(TypeMirror type) {
        return type instanceof DeclaredType declared && declared.asElement() instanceof TypeElement element && element.getKind() == ElementKind.ENUM && owners.containsKey(element) ? element : null;
    }

    private static List<Element> constants(TypeElement type) {
        return type.getEnclosedElements().stream().filter(member -> member.getKind() == ElementKind.ENUM_CONSTANT).collect(Collectors.toList());
    }

    private static int number(Element constant) {
        return constants((TypeElement) constant.getEnclosingElement()).indexOf(constant) + 1;
    }

    /** Where the constants, fields and constructors of the enums are declared. */
    private final Map<Element, TreePath> declared = new HashMap<>();

    /** What an enum has to be for native code: its state is what its constants are made with. */
    private void enumeration(Unit unit) {
        for (var member : unit.type.getMembers()) {
            var path = new TreePath(TreePath.getPath(unit.tree, unit.type), member);
            if (trees.getElement(path) instanceof Element symbol) declared.put(symbol, path);
            if (member instanceof BlockTree) throw unsupported(unit, member, "an enum of native code has no initializer block");
            if (member instanceof VariableTree field && trees.getElement(path) instanceof VariableElement variable) {
                if (variable.getKind() == ElementKind.ENUM_CONSTANT) {
                    if (field.getInitializer() instanceof NewClassTree creation && creation.getClassBody() != null) {
                        var body = new TreePath(new TreePath(path, creation), creation.getClassBody());
                        owners.put(trees.getElement(body), unit);
                        for (var own : creation.getClassBody().getMembers()) {
                            if (own instanceof MethodTree method && method.getReturnType() != null) authored.put(trees.getElement(new TreePath(body, own)), method);
                            else if (!(own instanceof MethodTree)) throw unsupported(unit, own, "a constant of an enum has methods of its own in native code, no fields");
                        }
                    }
                } else if (!variable.getModifiers().contains(Modifier.FINAL)) {
                    throw unsupported(unit, field, "the field " + field.getName() + " of an enum can change, and all code would see it: native code has no such state. Make it final");
                }
            }
        }
    }

    private String checked(TypeElement type, String value) {
        if (value.matches("\\d+") || value.equals(SELF)) return value;
        return checkedName(type) + "(" + value + ")";
    }

    /** The function that gives its value back, or Java's exception for null. */
    private String checkedName(TypeElement type) {
        return FORMS + "." + form("checked " + type, type.getSimpleName() + "_given", name -> () -> generated(type,
                "static int " + name + "(int given) { if (given == 0) { throw new NullPointerException(); } return given; }"));
    }

    private String numbered(TypeElement type, java.util.function.Function<Element, String> value, String otherwise) {
        return "switch (given) { " + constants(type).stream().map(constant -> "case " + number(constant) + ": " + value.apply(constant) + " ").collect(Collectors.joining()) + "default: " + otherwise + " }";
    }

    private static final String NULL = "throw new NullPointerException();";

    private String nameOf(TypeElement type) {
        return FORMS + "." + form("name " + type, type.getSimpleName() + "_name", name -> () -> generated(type, "static String " + name + "(int given) { "
                + numbered(type, constant -> "return \"" + constant.getSimpleName() + "\";", NULL) + " }"));
    }

    /** What Java's + and String.valueOf write for it. */
    private String textOf(TypeElement type) {
        return FORMS + "." + form("text " + type, type.getSimpleName() + "_text", name -> () -> {
            var own = elements.getAllMembers(type).stream().filter(ExecutableElement.class::isInstance).map(ExecutableElement.class::cast)
                    .filter(method -> method.getSimpleName().contentEquals("toString") && method.getParameters().isEmpty()).findFirst().orElseThrow();
            generated(type, "static String " + name + "(int given) { if (given == 0) { return \"null\"; } return " + member(type, own) + "(given); }");
        });
    }

    private String valuesOf(TypeElement type) {
        return FORMS + "." + form("values " + type, type.getSimpleName() + "_values", name -> () -> generated(type, "static int[] " + name + "() { return new int[] {"
                + constants(type).stream().map(constant -> String.valueOf(number(constant))).collect(Collectors.joining(", ")) + "}; }"));
    }

    private String valueOf(TypeElement type) {
        // A nested type is Outer$Nested here, and Java's message has its canonical name.
        String canonical = type.getQualifiedName().toString().replace('$', '.');
        return FORMS + "." + form("valueOf " + type, type.getSimpleName() + "_valueOf", name -> () -> generated(type, "static int " + name + "(String given) { switch (given) { "
                + constants(type).stream().map(constant -> "case \"" + constant.getSimpleName() + "\": return " + number(constant) + "; ").collect(Collectors.joining())
                + "default: throw new IllegalArgumentException(\"No enum constant " + canonical + ".\" + given); } }"));
    }

    /** The static form of a method that an enum has: its own, one of each constant, or a default method of an interface. */
    private String member(TypeElement type, ExecutableElement target) {
        if (target.getEnclosingElement().toString().equals("java.lang.Enum")) {
            if (target.getSimpleName().contentEquals("toString")) return special(type, target) ? perConstant(type, target) : nameOf(type);
            return null;
        }
        if (special(type, target)) return perConstant(type, target);
        var own = implementation(type, target);
        return own == null ? null : method(type, own);
    }

    private ExecutableElement ofConstant(Element constant, ExecutableElement target) {
        var unit = owners.get(constant.getEnclosingElement());
        var path = declared.get(constant);
        if (!(path.getLeaf() instanceof VariableTree field) || !(field.getInitializer() instanceof NewClassTree creation) || creation.getClassBody() == null) return null;
        var body = (TypeElement) trees.getElement(new TreePath(new TreePath(path, creation), creation.getClassBody()));
        return body.getEnclosedElements().stream().filter(ExecutableElement.class::isInstance).map(ExecutableElement.class::cast)
                .filter(method -> method.getSimpleName().equals(target.getSimpleName()) && elements.overrides(method, target, body)).findFirst().orElse(null);
    }

    private boolean special(TypeElement type, ExecutableElement target) {
        return constants(type).stream().anyMatch(constant -> ofConstant(constant, target) != null);
    }

    private String perConstant(TypeElement type, ExecutableElement target) {
        return FORMS + "." + form("constants " + type + target + target.getEnclosingElement(), type.getSimpleName() + "_" + target.getSimpleName(), name -> () -> {
            String parameters = target.getParameters().stream().map(parameter -> ", " + name(parameter.asType(), false) + " " + parameter.getSimpleName()).collect(Collectors.joining());
            String arguments = target.getParameters().stream().map(parameter -> ", " + parameter.getSimpleName()).collect(Collectors.joining());
            boolean gives = target.getReturnType().getKind() != TypeKind.VOID, inherited = target.getEnclosingElement().toString().equals("java.lang.Enum");
            generated(type, "static " + name(target.getReturnType(), false) + " " + name + "(int given" + parameters + ") { " + numbered(type, constant -> {
                var own = ofConstant(constant, target);
                var shared = own != null || inherited ? null : implementation(type, target);
                if (own == null && shared == null && !inherited) throw new UnsupportedJava(place(owners.get(type), owners.get(type).type) + ": " + type.getSimpleName() + "." + target.getSimpleName() + " is no native method");
                String call = (own == null && inherited ? nameOf(type) : method(type, own != null ? own : shared)) + "(given" + arguments + ")";
                return gives ? "return " + call + ";" : call + "; return;";
            }, NULL) + " }");
        });
    }

    /** The static form of a field: what the constructor gives it, for each constant. */
    private String field(TypeElement type, VariableElement field) {
        var unit = owners.get(type);
        return FORMS + "." + form("field " + type + field, type.getSimpleName() + "_" + field.getSimpleName(), name -> () -> {
            var place = declared.get(field);
            if (field.asType() instanceof ArrayType || field.asType() instanceof DeclaredType given && enumOf(given) == null && recordOf(given) == null && unboxed(given) == null && !given.toString().equals("java.lang.String")) {
                throw unsupported(unit, place.getLeaf(), "a field of an enum in native code is a primitive, a String, an enum or a record: all code would share any other object");
            }
            var makers = new HashMap<Element, String>();
            String result = name(field.asType(), false);
            generated(type, "static " + result + " " + name + "(int given) { " + numbered(type, constant -> {
                var path = declared.get(constant);
                var creation = (NewClassTree) ((VariableTree) path.getLeaf()).getInitializer();
                var made = new TreePath(path, creation);
                var constructor = (ExecutableElement) trees.getElement(made);
                // The constructor that a constant with a body calls is that of the enum, behind the one javac writes.
                if (!constructor.getEnclosingElement().equals(type)) {
                    constructor = type.getEnclosedElements().stream().filter(member -> member.getKind() == ElementKind.CONSTRUCTOR).map(ExecutableElement.class::cast).toList() instanceof List<ExecutableElement> all && all.size() == 1
                            ? all.getFirst() : null;
                    if (constructor == null) throw unsupported(unit, path.getLeaf(), "an enum with several constructors and a constant that has a body: native code does not know which one it calls");
                }
                if (constructor.isVarArgs()) throw unsupported(unit, path.getLeaf(), "a constructor of an enum with a variable number of arguments has no native form");
                var chosen = constructor;
                String maker = makers.computeIfAbsent(chosen, one -> maker(unit, type, field, chosen, result));
                var copy = new Copy(unit, Map.of(), null, true, constant);
                var arguments = new ArrayList<String>();
                for (int index = 0; index < creation.getArguments().size(); index++) {
                    var argument = creation.getArguments().get(index);
                    copy.giveAt(made, argument, chosen.getParameters().get(index).asType());
                    arguments.add(flatten(copy.text(start(unit, argument), end(unit, argument))));
                }
                return "return " + maker + "(" + String.join(", ", arguments) + ");";
            }, NULL) + " }");
        });
    }

    /** The function from the arguments of a constructor to the value of one field. */
    private String maker(Unit unit, TypeElement type, VariableElement field, ExecutableElement constructor, String result) {
        return form("maker " + type + field + constructor, type.getSimpleName() + "_make_" + field.getSimpleName(), name -> () -> {
            var tree = authored.get(constructor);
            TreePath value = null;
            var place = declared.get(field);
            if (((VariableTree) place.getLeaf()).getInitializer() instanceof ExpressionTree given) value = new TreePath(place, given);
            if (tree != null) {
                var body = new TreePath(declared.get(constructor), tree.getBody());
                for (var statement : tree.getBody().getStatements()) {
                    if (statement.toString().replaceAll("[;\\s]", "").equals("super()")) continue;
                    if (!(statement instanceof com.sun.source.tree.ExpressionStatementTree one) || !(one.getExpression() instanceof AssignmentTree write)) {
                        throw unsupported(unit, statement, "a constructor of an enum in native code only gives the fields their values");
                    }
                    var path = new TreePath(new TreePath(body, statement), write);
                    if (field.equals(trees.getElement(new TreePath(path, write.getVariable())))) value = new TreePath(path, write.getExpression());
                }
            }
            if (value == null) throw unsupported(unit, place.getLeaf(), "no constructor gives this field its value in a way that native code reads");
            var copy = new Copy(unit, Map.of(), null, true, constructor);
            copy.giveAt(value.getParentPath(), value.getLeaf(), field.asType());
            String parameters = constructor.getParameters().stream().map(parameter -> name(parameter.asType(), false) + " " + parameter.getSimpleName()).collect(Collectors.joining(", "));
            generated(type, "static " + result + " " + name + "(" + parameters + ") { return " + flatten(copy.text(start(unit, value.getLeaf()), end(unit, value.getLeaf()))) + "; }");
        });
    }

    // ---- Records that hold an enum ----

    /** Whether the record has a twin for native code: one of its components is an enum, or a record with a twin. */
    private boolean twin(TypeElement record) {
        return record != null && record.getKind() == ElementKind.RECORD && owners.containsKey(record) && record.getRecordComponents().stream()
                .anyMatch(component -> enumOf(component.asType()) != null || recordOf(component.asType()) instanceof TypeElement inner && !inner.equals(record) && twin(inner));
    }

    private static String twinName(TypeElement record) { return "Rjc" + record.getSimpleName(); }

    private String twinText(Unit unit) {
        var record = unit.symbol;
        var components = record.getRecordComponents();
        String open = record.getModifiers().contains(Modifier.PUBLIC) ? "public " : "", type = record.getQualifiedName().toString(), name = twinName(record);
        return "/** Generated: a value of " + record.getSimpleName() + " in native code. */ " + open + "record " + name + "(" + components.stream()
                .map(component -> name(component.asType(), false) + " " + component.getSimpleName()).collect(Collectors.joining(", ")) + ") {\n  @" + JVM + " static " + name + " of(" + type
                + " given) { return new " + name + "(" + components.stream().map(component -> toNative(component.asType(), "given." + component.getSimpleName() + "()")).collect(Collectors.joining(", "))
                + "); }\n  @" + JVM + " static " + type + " value(" + name + " given) { return new " + type + "(" + components.stream()
                .map(component -> toJava(component.asType(), "given." + component.getSimpleName() + "()")).collect(Collectors.joining(", ")) + "); }\n}\n";
    }

    /** Whether a value of the type has another form in Java than in native code. */
    private boolean crosses(TypeMirror type) { return choice(type) != null || enumOf(type) != null || twin(recordOf(type)); }

    /** Sources that native code has another form of: Java keeps them as they are. */
    private boolean forJava(Unit unit) {
        return unit.type.getKind() == Tree.Kind.INTERFACE || unit.type.getKind() == Tree.Kind.ENUM || twin(unit.symbol);
    }

    private String toNative(TypeMirror type, String value) {
        if (choice(type) instanceof Choice choice) return choice.name + ".of(" + value + ")";
        if (twin(recordOf(type))) return name(type, false) + ".of(" + value + ")";
        return enumOf(type) == null ? value : "(" + value + " == null ? 0 : " + value + ".ordinal() + 1)";
    }

    private String toJava(TypeMirror type, String value) {
        if (choice(type) instanceof Choice choice) return choice.name + ".value(" + value + ")";
        if (twin(recordOf(type))) return name(type, false) + ".value(" + value + ")";
        return enumOf(type) == null ? value : "(" + value + " == 0 ? null : " + type + ".values()[" + value + " - 1])";
    }

    /** The type as native code has it; argument: as the argument of another type, where a primitive is its box. */
    private String name(TypeMirror type, boolean argument) {
        if (choice(type) instanceof Choice choice) {
            names.add(choice.name);
            return choice.name;
        }
        if (enumOf(type) != null) return argument ? "java.lang.Integer" : "int";
        if (twin(recordOf(type))) {
            names.add(twinName(recordOf(type)));
            return twinName(recordOf(type));
        }
        if (!argument && type instanceof DeclaredType && unboxed(type) instanceof TypeMirror primitive) return primitive.toString();
        return switch (type) {
            case ArrayType array -> name(array.getComponentType(), false) + "[]";
            case DeclaredType declared when !declared.getTypeArguments().isEmpty() -> ((TypeElement) declared.asElement()).getQualifiedName()
                    + declared.getTypeArguments().stream().map(one -> name(one, true)).collect(Collectors.joining(", ", "<", ">"));
            default -> type.toString();
        };
    }

    // ---- Positions ----

    private ExecutableElement symbol(Unit unit, MethodTree method) {
        return (ExecutableElement) trees.getElement(TreePath.getPath(unit.tree, method));
    }

    private int start(Unit unit, Tree tree) { return Math.toIntExact(positions.getStartPosition(unit.tree, tree)); }

    private int end(Unit unit, Tree tree) { return Math.toIntExact(positions.getEndPosition(unit.tree, tree)); }

    private String place(Unit unit, Tree tree) {
        return unit.path.toAbsolutePath().normalize() + ":" + unit.tree.getLineMap().getLineNumber(start(unit, tree));
    }

    private List<String> places(Unit unit, Tree tree) {
        long first = unit.tree.getLineMap().getLineNumber(start(unit, tree)), last = unit.tree.getLineMap().getLineNumber(end(unit, tree) - 1);
        var all = new ArrayList<String>();
        for (long line = first; line <= last; line++) all.add(unit.path.toAbsolutePath().normalize() + ":" + line);
        return all;
    }

    private UnsupportedJava unsupported(Unit unit, Tree tree, String message) {
        return new UnsupportedJava(place(unit, tree) + ": " + message);
    }

    /** The text with the edits made, those at one place in their order. Every line break stays, so that no line moves. */
    private static String apply(String text, int offset, List<Edit> edits, boolean all) {
        var ordered = new ArrayList<>(edits.stream().filter(edit -> all || edit.start >= offset && edit.end <= offset + text.length()).toList());
        ordered.sort(java.util.Comparator.comparingInt(Edit::start));
        var out = new StringBuilder();
        int at = offset;
        Edit last = null;
        for (var edit : ordered) {
            // Side a = ..., b = ...: javac gives both variables the one type.
            if (edit.equals(last)) continue;
            if (edit.end > edit.start) last = edit;
            if (edit.start < at) throw new IllegalStateException("two changes of one place: " + edit + " in " + text.substring(Math.max(0, edit.start - offset - 40), Math.min(text.length(), edit.end - offset + 40)));
            out.append(text, at - offset, edit.start - offset).append(edit.text);
            long lost = text.substring(edit.start - offset, edit.end - offset).chars().filter(c -> c == '\n').count() - edit.text.chars().filter(c -> c == '\n').count();
            out.append("\n".repeat((int) Math.max(0, lost)));
            at = edit.end;
        }
        return out.append(text, at - offset, text.length()).toString();
    }

    /** Collects the changes to one piece of native code. */
    private final class Copy extends TreePathScanner<Void, Void> {
        private final Unit unit;
        private final Map<Element, TypeMirror> bound;
        /** The class of this, in a method of a record that becomes a static one. */
        private final TypeElement self;
        /** Whether the text goes to another class, which has not the imports and the names of this one. */
        private final boolean moved;
        private final Element member;
        private final List<Edit> edits = new ArrayList<>();
        private final Map<Element, Bound> patterns = new HashMap<>();
        private Set<Element> assigned;
        /** The record of a constructor that becomes a static method; canonical: one that gives each component its value. */
        private TypeElement making;
        private boolean canonical;
        /** The types that a return and a yield give; an empty one for a lambda. */
        private final ArrayDeque<java.util.Optional<TypeMirror>> results = new ArrayDeque<>(), yields = new ArrayDeque<>();

        Copy(Unit unit, Map<Element, TypeMirror> bound, TypeElement self, boolean moved, Element member) {
            this.unit = unit;
            this.bound = bound;
            this.self = self;
            this.moved = moved;
            this.member = member;
            results.push(java.util.Optional.ofNullable(member instanceof ExecutableElement method ? method.getReturnType() : null));
        }

        String text(int start, int end) {
            return apply(unit.text.substring(start, end), start, edits, false);
        }

        private void replace(Tree tree, String text) { edits.add(new Edit(start(unit, tree), end(unit, tree), text)); }

        private void insert(int at, String text) { edits.add(new Edit(at, at, text)); }

        private UnsupportedJava refused(Tree tree, String message) { return unsupported(unit, tree, message); }

        private Element element(Tree tree) { return trees.getElement(new TreePath(getCurrentPath(), tree)); }

        /** The type of a part of the current tree, with the types of this copy in it. */
        private TypeMirror type(Tree tree) {
            if (tree instanceof IdentifierTree name && name.getName().contentEquals("this") && self != null) return self.asType();
            return substitute(trees.getTypeMirror(new TreePath(getCurrentPath(), tree)), bound);
        }

        /** Scans a value that goes to a place of the type: a record that goes to a place of its interface is wrapped. */
        private void give(Tree value, TypeMirror target) {
            var choice = choice(substitute(target, bound));
            if (value != null && enumOf(substitute(target, bound)) != null) {
                if (value.getKind() == Tree.Kind.NULL_LITERAL) {
                    replace(value, "0");
                    return;
                }
                if (value instanceof ParenthesizedTree || value instanceof ConditionalExpressionTree || value instanceof SwitchExpressionTree) wanted.put(value, target);
            }
            if (choice == null || value == null) {
                scan(value, null);
                return;
            }
            var path = new TreePath(getCurrentPath(), value);
            if (value instanceof ParenthesizedTree || value instanceof ConditionalExpressionTree || value instanceof SwitchExpressionTree) {
                wanted.put(value, target);
                scan(value, null);
                return;
            }
            var given = type(value);
            // The struct that stands for the interface may be null as any record may.
            if (given == null || given.getKind() == TypeKind.NULL) return;
            var record = recordOf(given);
            if (record == null || !choice.records.contains(record)) {
                scan(value, null);
                return;
            }
            insert(start(unit, path.getLeaf()), wrap(choice, record) + "(");
            scan(value, null);
            insert(end(unit, path.getLeaf()), ")");
        }

        private final Map<Tree, TypeMirror> wanted = new HashMap<>();

        /** give for a value below another tree than the current one. */
        private void giveAt(TreePath above, Tree value, TypeMirror target) {
            wanted.put(value, target);
            if (value.getKind() == Tree.Kind.NULL_LITERAL && enumOf(target) != null) replace(value, "0");
            else scan(new TreePath(above, value), null);
        }

        @Override public Void visitParenthesized(ParenthesizedTree grouped, Void ignored) {
            give(grouped.getExpression(), wanted.get(grouped));
            return null;
        }

        /**
         * Two values of which one is chosen. As boxes they keep their types; as primitives of two types Java would widen one, and 1 would become 1.0.
         */
        private void requireOneType(Tree whole, List<? extends ExpressionTree> values) {
            var found = new HashSet<String>();
            boolean open = false;
            for (var value : values) {
                var declared = trees.getTypeMirror(new TreePath(getCurrentPath(), value));
                open |= declared instanceof TypeVariable;
                if (declared != null) found.add(name(substitute(declared, bound), false));
            }
            if (open && found.size() > 1) throw refused(whole, "one of two values of the types " + String.join(" and ", new java.util.TreeSet<>(found)) + ": native code has no boxes that keep them apart. Give both the same type");
        }

        @Override public Void visitConditionalExpression(ConditionalExpressionTree choice, Void ignored) {
            requireOneType(choice, List.of(choice.getTrueExpression(), choice.getFalseExpression()));
            scan(choice.getCondition(), null);
            give(choice.getTrueExpression(), wanted.get(choice));
            give(choice.getFalseExpression(), wanted.get(choice));
            return null;
        }

        @Override public Void visitVariable(VariableTree variable, Void ignored) {
            var symbol = trees.getElement(getCurrentPath());
            // javac gives a var the position of its name.
            if (variable.getType() != null && !(end(unit, variable.getType()) < 0) && start(unit, variable.getType()) < end(unit, variable.getType())
                    && !unit.text.startsWith("var ", start(unit, variable))) scan(variable.getType(), null);
            give(variable.getInitializer(), symbol.asType());
            return null;
        }

        @Override public Void visitAssignment(AssignmentTree assignment, Void ignored) {
            scan(assignment.getVariable(), null);
            give(assignment.getExpression(), trees.getTypeMirror(new TreePath(getCurrentPath(), assignment.getVariable())));
            return null;
        }

        @Override public Void visitReturn(ReturnTree ret, Void ignored) {
            if (making != null && ret.getExpression() == null && results.size() == 1) throw refused(ret, "a constructor of a record in native code ends at its end: use else in place of return");
            give(ret.getExpression(), results.peek().orElse(null));
            return null;
        }

        @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Void ignored) {
            results.push(java.util.Optional.empty());
            for (var parameter : lambda.getParameters()) {
                // A parameter without a type has nothing to change.
                if (unit.text.substring(start(unit, parameter), end(unit, parameter)).trim().matches("\\w+")) continue;
                scan(parameter, null);
            }
            scan(lambda.getBody(), null);
            results.pop();
            return null;
        }

        @Override public Void visitNewArray(NewArrayTree creation, Void ignored) {
            scan(creation.getType(), null);
            scan(creation.getDimensions(), null);
            var type = trees.getTypeMirror(getCurrentPath());
            if (creation.getInitializers() != null) for (var value : creation.getInitializers()) give(value, type instanceof ArrayType array ? array.getComponentType() : null);
            return null;
        }

        /** A sorted collection asks its elements for their order: a record among them gives its compareTo a static form. */
        private void order(TypeMirror type) {
            if (!(substitute(type, bound) instanceof DeclaredType declared)) return;
            if (recordOf(declared) instanceof TypeElement record) {
                for (var member : record.getEnclosedElements()) {
                    if (member instanceof ExecutableElement method && method.getSimpleName().contentEquals("compareTo") && method.getParameters().size() == 1
                            && types.isSameType(method.getParameters().getFirst().asType(), record.asType()) && implementation(record, method) != null) method(record, method);
                }
            }
            for (var argument : declared.getTypeArguments()) order(argument);
        }

        private static final Set<String> SORTED = Set.of("java.util.TreeMap", "java.util.TreeSet", "java.util.PriorityQueue", "java.util.Collections", "java.util.Comparator");

        /** The types of what a call is given and gives, when it is one that sorts. */
        private void order(ExecutableElement target, ExpressionTree whole, List<? extends ExpressionTree> given) {
            if (target == null || !SORTED.contains(target.getEnclosingElement().toString()) && !target.toString().startsWith("sort(java.util.Comparator")) return;
            order(trees.getTypeMirror(getCurrentPath()));
            if (whole != null) order(trees.getTypeMirror(new TreePath(getCurrentPath(), whole)));
            for (var argument : given) order(trees.getTypeMirror(new TreePath(getCurrentPath(), argument)));
        }

        @Override public Void visitNewClass(NewClassTree creation, Void ignored) {
            if (trees.getElement(getCurrentPath()) instanceof ExecutableElement own && authored.containsKey(own) && recordOf(trees.getTypeMirror(getCurrentPath())) instanceof TypeElement record) {
                edits.add(new Edit(start(unit, creation), end(unit, creation.getIdentifier()), constructor(record, own)));
            } else {
                scan(creation.getIdentifier(), null);
            }
            order(trees.getElement(getCurrentPath()) instanceof ExecutableElement one ? one : null, null, creation.getArguments());
            var constructor = trees.getElement(getCurrentPath()) instanceof ExecutableElement one ? one : null;
            for (int index = 0; index < creation.getArguments().size(); index++) {
                give(creation.getArguments().get(index), constructor != null && !constructor.isVarArgs() && index < constructor.getParameters().size() ? constructor.getParameters().get(index).asType() : null);
            }
            scan(creation.getClassBody(), null);
            return null;
        }

        @Override public Void visitTypeCast(TypeCastTree cast, Void ignored) {
            var target = type(cast.getType());
            var source = trees.getTypeMirror(new TreePath(getCurrentPath(), cast.getExpression()));
            if (choice(target) != null) {
                edits.add(new Edit(start(unit, cast), start(unit, cast.getExpression()), ""));
                give(cast.getExpression(), target);
                return null;
            }
            if (choice(substitute(source, bound)) != null) throw refused(cast, "native code takes the record out of an interface with instanceof or a switch, not with a cast");
            if (trees.getTypeMirror(new TreePath(getCurrentPath(), cast.getType())) instanceof TypeVariable) throw refused(cast, "a cast to a type parameter is unchecked, and native code trusts no unchecked type");
            return super.visitTypeCast(cast, ignored);
        }

        @Override public Void visitBinary(BinaryTree binary, Void ignored) {
            var sides = List.of(binary.getLeftOperand(), binary.getRightOperand());
            boolean equality = binary.getKind() == Tree.Kind.EQUAL_TO || binary.getKind() == Tree.Kind.NOT_EQUAL_TO;
            if (equality && sides.stream().anyMatch(side -> enumOf(type(side)) != null)) {
                for (var side : sides) {
                    ExpressionTree inner = side;
                    while (inner instanceof ParenthesizedTree grouped) inner = grouped.getExpression();
                    if (inner.getKind() == Tree.Kind.NULL_LITERAL) {
                        replace(side, "0");
                    } else {
                        // An element of a list is a box here: == compares the numbers.
                        if (inner instanceof MethodInvocationTree) insert(start(unit, side), "(int) ");
                        scan(side, null);
                    }
                }
                return null;
            }
            if (binary.getKind() == Tree.Kind.PLUS && String.valueOf(trees.getTypeMirror(getCurrentPath())).equals("java.lang.String")) {
                sides.forEach(this::written);
                return null;
            }
            if (equality && binary.getLeftOperand().getKind() != Tree.Kind.NULL_LITERAL && binary.getRightOperand().getKind() != Tree.Kind.NULL_LITERAL) {
                for (var side : List.of(binary.getLeftOperand(), binary.getRightOperand())) {
                    var declared = trees.getTypeMirror(new TreePath(getCurrentPath(), side));
                    if (declared instanceof TypeVariable || choice(declared) != null) {
                        throw refused(binary, "== of two objects asks whether they are one object, and native code has values: compare them with a method");
                    }
                }
            }
            return super.visitBinary(binary, ignored);
        }

        /** The type of a value that becomes a text. javac calls a choice an Object where any object is taken. */
        private TypeMirror shown(ExpressionTree part) {
            while (part instanceof ParenthesizedTree grouped) part = grouped.getExpression();
            if (part instanceof SwitchExpressionTree && String.valueOf(type(part)).equals("java.lang.Object")) throw refused(part, "native code needs the type of this value: give it a variable of its own");
            if (!(part instanceof ConditionalExpressionTree choice)) return type(part);
            TypeMirror one = shown(choice.getTrueExpression()), two = shown(choice.getFalseExpression());
            boolean object = enumOf(one) != null || enumOf(two) != null || recordOf(one) != null || recordOf(two) != null;
            if (!object) return type(part);
            if (!types.isSameType(one, two)) throw refused(part, "native code makes a text of one type here, not of " + one + " or " + two + ": make a text of each");
            return one;
        }

        /** A part of a text: an enum gives its toString. */
        private void written(ExpressionTree part) {
            var shown = shown(part);
            var record = recordOf(shown);
            if (record != null && !given(record, "toString", 0)) {
                throw refused(part, "native code joins a record as Java writes it by itself, and not one with a toString of its own or with an enum: call a method that gives the text");
            }
            var type = enumOf(shown);
            if (type != null) insert(start(unit, part), textOf(type) + "(");
            scan(part, null);
            if (type != null) insert(end(unit, part), ")");
        }

        @Override public Void visitCompoundAssignment(CompoundAssignmentTree assignment, Void ignored) {
            scan(assignment.getVariable(), null);
            written(assignment.getExpression());
            return null;
        }

        @Override public Void visitWildcard(com.sun.source.tree.WildcardTree wild, Void ignored) {
            // ? extends T, where this copy knows T.
            if (wild.getBound() instanceof IdentifierTree name && bound.get(trees.getElement(new TreePath(getCurrentPath(), name))) instanceof TypeMirror type) {
                replace(wild, name(type, true));
                return null;
            }
            return super.visitWildcard(wild, ignored);
        }

        @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
            var element = trees.getElement(getCurrentPath());
            if (making != null && (name.getName().contentEquals("this") || element != null && making.equals(element.getEnclosingElement()) && element.getKind() == ElementKind.FIELD
                    && !element.getModifiers().contains(Modifier.STATIC))) {
                throw refused(name, "a constructor of a record in native code uses its parameters: the record is there when it has ended");
            }
            if (element == null) return null;
            if (patterns.get(element) instanceof Bound pattern) {
                replace(name, value(pattern));
            } else if (element.getKind() == ElementKind.ENUM_CONSTANT && owners.containsKey(element.getEnclosingElement())) {
                replace(name, String.valueOf(number(element)));
            } else if (element instanceof TypeElement type && (enumOf(type.asType()) != null || twin(recordOf(type.asType())))) {
                replace(name, name(type.asType(), getCurrentPath().getParentPath().getLeaf() instanceof ParameterizedTypeTree));
            } else if (self != null && self.getKind() == ElementKind.ENUM && declared.containsKey(element) && element instanceof VariableElement field
                    && !field.getModifiers().contains(Modifier.STATIC)) {
                replace(name, field(self, field) + "(" + SELF + ")");
            } else if (bound.containsKey(element)) {
                var above = getCurrentPath().getParentPath().getLeaf();
                replace(name, name(bound.get(element), above instanceof ParameterizedTypeTree || above instanceof com.sun.source.tree.WildcardTree));
            } else if (choices.containsKey(element)) {
                replace(name, name(element.asType(), false));
            } else if (self != null && name.getName().contentEquals("this")) {
                replace(name, SELF);
            } else if (table(element) && (moved || !element.getEnclosingElement().equals(unit.symbol))) {
                replace(name, tableHere((VariableElement) element, moved ? null : unit));
            } else if (moved && element.getKind() == ElementKind.FIELD) {
                var field = (VariableElement) element;
                if (field.getConstantValue() != null) replace(name, elements.getConstantExpression(field.getConstantValue()));
                else if (field.getModifiers().contains(Modifier.STATIC)) replace(name, ((TypeElement) field.getEnclosingElement()).getQualifiedName() + "." + name.getName());
                else if (self != null) replace(name, SELF + "." + name.getName() + "()");
            } else if (moved && element instanceof TypeElement type) {
                replace(name, type.getQualifiedName().toString());
            } else if (element.getKind() == ElementKind.INTERFACE && owners.containsKey(element)) {
                throw refused(name, element.getSimpleName() + " is not sealed, so native code does not know its classes: make it sealed, or use it as the bound of a type parameter");
            }
            return null;
        }

        private String value(Bound pattern) {
            if (pattern.record == null) return pattern.operand;
            if (pattern.component >= 0) return pattern.operand + ".c" + pattern.choice.places.get(pattern.record).get(pattern.component) + "()";
            return unwrap(pattern.choice, pattern.record) + "(" + pattern.operand + ")";
        }

        @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
            var element = trees.getElement(getCurrentPath());
            if (canonical && select.getExpression().toString().equals("this") && element instanceof VariableElement) {
                replace(select, select.getIdentifier() + MADE);
                return null;
            }
            if (choices.containsKey(element) || element instanceof TypeElement named && (enumOf(named.asType()) != null || twin(recordOf(named.asType())))) {
                replace(select, name(element.asType(), getCurrentPath().getParentPath().getLeaf() instanceof ParameterizedTypeTree));
                return null;
            }
            if (element != null && element.getKind() == ElementKind.ENUM_CONSTANT && owners.containsKey(element.getEnclosingElement())) {
                replace(select, String.valueOf(number(element)));
                return null;
            }
            if (element instanceof VariableElement field && field.getKind() == ElementKind.FIELD && !field.getModifiers().contains(Modifier.STATIC)
                    && field.getEnclosingElement() instanceof TypeElement type && enumOf(type.asType()) != null) {
                insert(start(unit, select), field(type, field) + "(");
                scan(select.getExpression(), null);
                edits.add(new Edit(end(unit, select.getExpression()), end(unit, select), ")"));
                return null;
            }
            if (element instanceof TypeElement type) {
                if (moved) replace(select, type.getQualifiedName().toString());
                return null;
            }
            if (table(element)) {
                boolean here = !moved && element.getEnclosingElement().equals(unit.symbol);
                replace(select, here ? element.getSimpleName().toString() : tableHere((VariableElement) element, moved ? null : unit));
                return null;
            }
            if (element instanceof VariableElement field && field.getKind() == ElementKind.FIELD) {
                if (field.getConstantValue() != null && owners.containsKey(field.getEnclosingElement())) {
                    replace(select, elements.getConstantExpression(field.getConstantValue()));
                    return null;
                }
                if (self != null && select.getExpression() instanceof IdentifierTree name && name.getName().contentEquals("this")) {
                    replace(select, SELF + "." + field.getSimpleName() + "()");
                    return null;
                }
                if (field.getEnclosingElement().getKind() == ElementKind.RECORD && !field.getModifiers().contains(Modifier.STATIC)) {
                    // other.x in the record itself: the field is private to it.
                    scan(select.getExpression(), null);
                    insert(end(unit, select), "()");
                    return null;
                }
            }
            return super.visitMemberSelect(select, ignored);
        }

        @Override public Void visitMemberReference(MemberReferenceTree reference, Void ignored) {
            if (trees.getElement(getCurrentPath()) instanceof ExecutableElement target && authored.containsKey(target) && !jvm(authored.get(target))
                    && (!target.getTypeParameters().isEmpty() || owners.get(target.getEnclosingElement()).type.getKind() != Tree.Kind.CLASS || target.isVarArgs())) {
                throw refused(reference, "native code calls " + target.getSimpleName() + " in a lambda, not through a method reference: x -> ...");
            }
            if (renamed.get(trees.getElement(getCurrentPath())) instanceof String name) edits.add(new Edit(end(unit, reference) - reference.getName().length(), end(unit, reference), name));
            return super.visitMemberReference(reference, ignored);
        }

        @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
            var chosen = call.getMethodSelect();
            if (!(trees.getElement(getCurrentPath()) instanceof ExecutableElement target)) return super.visitMethodInvocation(call, ignored);
            if (target.getSimpleName().contentEquals("requireNonNull") && target.getEnclosingElement().toString().equals("java.util.Objects") && enumOf(type(call.getArguments().getFirst())) instanceof TypeElement type) {
                if (target.getParameters().size() > 1) throw refused(call, "requireNonNull of an enum has no message in native code: test for null with if, and throw the exception");
                replace(call.getMethodSelect(), checkedName(type));
                scan(call.getArguments(), null);
                return null;
            }
            if (making != null && call.getMethodSelect().toString().equals("this")) {
                replace(call.getMethodSelect(), name(making.asType(), false) + " " + MADE + " = " + constructor(making, target));
                arguments(call, target);
                return null;
            }
            if (making != null && call.getMethodSelect() instanceof IdentifierTree && !target.getModifiers().contains(Modifier.STATIC)) {
                throw refused(call, "a constructor of a record in native code calls no method of the record that it makes: make " + target.getSimpleName() + " static");
            }
            var tree = authored.get(target);
            var receiver = chosen instanceof MemberSelectTree select ? select.getExpression() : null;
            order(target, target.getModifiers().contains(Modifier.STATIC) ? null : receiver, call.getArguments());
            if (target.getModifiers().contains(Modifier.STATIC)) {
                if (tree == null && enumOf(target.getEnclosingElement().asType()) instanceof TypeElement type) {
                    replace(chosen, target.getSimpleName().contentEquals("values") ? valuesOf(type) : valueOf(type));
                    arguments(call, target);
                    return null;
                }
                if (tree == null && target.getSimpleName().contentEquals("valueOf") && target.getEnclosingElement().toString().equals("java.lang.String")
                        && enumOf(type(call.getArguments().getFirst())) instanceof TypeElement type) {
                    replace(chosen, textOf(type));
                    scan(call.getArguments(), null);
                    return null;
                }
                if (tree != null && !jvm(tree)) {
                    var owner = (TypeElement) target.getEnclosingElement();
                    String prefix = moved || !owner.equals(unit.symbol) ? owner.getQualifiedName() + "." : "";
                    if (!target.getTypeParameters().isEmpty() && owners.get(owner).type.getKind() == Tree.Kind.CLASS) replace(chosen, prefix + copy(target, inferred(call, target)));
                    else if (owners.get(owner).type.getKind() != Tree.Kind.CLASS) replace(chosen, method(null, target));
                    else if (renamed.containsKey(target)) replace(chosen, prefix + renamed.get(target));
                    else if (moved) replace(chosen, prefix + target.getSimpleName());
                    else scan(chosen, null);
                } else if (moved && receiver == null) {
                    replace(chosen, ((TypeElement) target.getEnclosingElement()).getQualifiedName() + "." + target.getSimpleName());
                } else {
                    // Crossing.<List<Color>>given(bytes): what native code has for the types.
                    if (tree == null) for (var given : call.getTypeArguments()) replace(given, name(type(given), true));
                    scan(chosen, null);
                }
                arguments(call, target);
                return null;
            }
            if (renamed.get(target) instanceof String name) {
                // A method of a native object.
                if (receiver != null) scan(receiver(chosen), null);
                edits.add(new Edit(end(unit, chosen) - target.getSimpleName().length(), end(unit, chosen), name));
                arguments(call, target);
                return null;
            }
            if (receiver == null && self == null) {
                scan(chosen, null);
                arguments(call, target);
                return null;
            }
            var declared = receiver == null ? null : trees.getTypeMirror(new TreePath(getCurrentPath(), receiver));
            var type = receiver == null || receiver instanceof IdentifierTree name && name.getName().contentEquals("this") && self != null ? self.asType() : substitute(declared, bound);
            if (declared instanceof TypeVariable && unboxed(type) instanceof TypeMirror primitive) {
                box(call, target, receiver, type, primitive);
                return null;
            }
            if (enumOf(type) instanceof TypeElement enumeration) {
                enumCall(call, target, receiver, enumeration);
                return null;
            }
            var record = recordOf(type);
            var choice = choice(type);
            if (record != null && receiver instanceof IdentifierTree name && patterns.get(element(chosen, name)) instanceof Bound pattern && pattern.component < 0 && accessor(record, target) >= 0) {
                replace(call, value(new Bound(pattern.operand, pattern.choice, record, accessor(record, target))));
                return null;
            }
            if (record != null && accessor(record, target) >= 0) {
                if (receiver == null) replace(call, SELF + "." + target.getSimpleName() + "()");
                else scan(receiver(chosen), null);
                return null;
            }
            String called;
            // Shape.super.m(), and a private method of the interface: this method and no other.
            boolean above = receiver instanceof MemberSelectTree outer && outer.getIdentifier().contentEquals("super");
            if (above || self != null && tree != null && target.getModifiers().contains(Modifier.PRIVATE) && target.getEnclosingElement().getKind() == ElementKind.INTERFACE) {
                if (tree == null || tree.getBody() == null || jvm(tree)) throw refused(call, target.getSimpleName() + " is no native method of an interface among the native sources");
                called = method(self, target);
                replace(chosen, called);
                insert(unit.text.indexOf('(', end(unit, chosen)) + 1, (above || receiver == null ? SELF : text(receiver)) + (call.getArguments().isEmpty() ? "" : ", "));
                arguments(call, target);
                return null;
            }
            if (choice != null) {
                if (types.isSameType(target.getEnclosingElement().asType(), elements.getTypeElement("java.lang.Object").asType())) {
                    throw refused(call, "native code has no " + target.getSimpleName() + " of an interface: give the interface a method of its own for it");
                }
                called = dispatch(choice, target);
            } else {
                var own = record == null ? null : implementation(record, target);
                if (own == null && record != null && receiver != null && given(record, target)) {
                    // RustKernelEmitter compares, counts and writes the components.
                    scan(chosen, null);
                    arguments(call, target);
                    return null;
                }
                if (own == null) {
                    // A library value, or what the compiler of native code refuses with its reason.
                    if (record != null) throw refused(call, record.getSimpleName() + "." + target.getSimpleName() + " is no native method: write it in the record, without @" + JVM);
                    scan(chosen, null);
                    arguments(call, target);
                    return null;
                }
                called = method(record, own);
            }
            boolean none = call.getArguments().isEmpty();
            if (receiver == null) {
                replace(chosen, called);
                int open = unit.text.indexOf('(', end(unit, chosen));
                insert(open + 1, SELF + (none ? "" : ", "));
            } else {
                insert(start(unit, call), called + "(");
                scan(receiver(chosen), null);
                edits.add(new Edit(end(unit, receiver), none ? end(unit, call) : start(unit, call.getArguments().getFirst()), none ? ")" : ", "));
            }
            arguments(call, target);
            return null;
        }

        private void enumCall(MethodInvocationTree call, ExecutableElement target, ExpressionTree receiver, TypeElement type) {
            String called = member(type, target), name = target.getSimpleName().toString();
            if (called == null) {
                if (!target.getEnclosingElement().toString().equals("java.lang.Enum")) throw refused(call, type.getSimpleName() + "." + name + " is no native method: write it in the enum, without @" + JVM);
                String given = checked(type, receiver == null ? SELF : textBelow(call.getMethodSelect(), receiver));
                String other = call.getArguments().size() == 1 ? text(call.getArguments().getFirst()) : "";
                switch (name) {
                    case "name" -> replace(call, nameOf(type) + "(" + given + ")");
                    case "ordinal" -> replace(call, "(" + given + " - 1)");
                    case "compareTo" -> replace(call, "(" + given + " - " + checked(type, other) + ")");
                    case "equals" -> {
                        boolean none = call.getArguments().getFirst().getKind() == Tree.Kind.NULL_LITERAL;
                        if (!none && enumOf(type(call.getArguments().getFirst())) != type) throw refused(call, "equals of two different types");
                        replace(call, "(" + given + " == " + (none ? "0" : "(int) " + other) + ")");
                    }
                    default -> throw refused(call, "native code has no " + name + " of an enum" + (name.equals("hashCode") ? ": in Java it is another number in every run" : ""));
                }
                return;
            }
            boolean none = call.getArguments().isEmpty();
            if (receiver == null) {
                replace(call.getMethodSelect(), called);
                insert(unit.text.indexOf('(', end(unit, call.getMethodSelect())) + 1, SELF + (none ? "" : ", "));
            } else {
                // Java's exception for null, also where the method does not look at its enum.
                boolean known = element(call.getMethodSelect(), receiver) instanceof VariableElement constant && constant.getKind() == ElementKind.ENUM_CONSTANT;
                insert(start(unit, call), called + "(" + (known ? "" : checkedName(type) + "("));
                scan(receiver(call.getMethodSelect()), null);
                edits.add(new Edit(end(unit, receiver), none ? end(unit, call) : start(unit, call.getArguments().getFirst()), (known ? "" : ")") + (none ? ")" : ", ")));
            }
            arguments(call, target);
        }

        private String textBelow(Tree above, ExpressionTree tested) {
            var inner = new Copy(unit, bound, self, moved, member);
            inner.patterns.putAll(patterns);
            inner.scan(new TreePath(new TreePath(getCurrentPath(), above), tested), null);
            return inner.text(start(unit, tested), end(unit, tested));
        }

        /** The receiver under its select, so that the paths of its parts are right. */
        private Tree receiver(ExpressionTree chosen) {
            return ((MemberSelectTree) chosen).getExpression();
        }

        private Element element(Tree above, Tree tree) {
            return trees.getElement(new TreePath(new TreePath(getCurrentPath(), above), tree));
        }

        /** javac's types of the parameters at this call. */
        private void arguments(MethodInvocationTree call, ExecutableElement target) {
            var at = trees.getTypeMirror(new TreePath(getCurrentPath(), call.getMethodSelect())) instanceof ExecutableType method ? method.getParameterTypes() : List.<TypeMirror>of();
            boolean own = authored.containsKey(target);
            int last = target.getParameters().size() - 1;
            if (own && !jvm(authored.get(target)) && target.isVarArgs() && target.getParameters().get(last).asType() instanceof ArrayType many
                    && !(call.getArguments().size() == last + 1 && types.isAssignable(type(call.getArguments().get(last)), many))) {
                for (int index = 0; index < last; index++) give(call.getArguments().get(index), at.get(index));
                boolean none = call.getArguments().size() == last;
                String made = "new " + name(many.getComponentType(), false) + "[] {";
                if (none) {
                    insert(end(unit, call) - 1, (last > 0 ? ", " : "") + made + "}");
                    return;
                }
                insert(start(unit, call.getArguments().get(last)), made);
                for (var value : call.getArguments().subList(last, call.getArguments().size())) give(value, many.getComponentType());
                insert(end(unit, call.getArguments().getLast()), "}");
                return;
            }
            for (int index = 0; index < call.getArguments().size(); index++) {
                var argument = call.getArguments().get(index);
                if (!own && enumOf(type(argument)) instanceof TypeElement type && target.getSimpleName().contentEquals("of")) {
                    // List.of takes no null.
                    insert(start(unit, argument), checkedName(type) + "(");
                    scan(argument, null);
                    insert(end(unit, argument), ")");
                    continue;
                }
                if (!own && argument.getKind() == Tree.Kind.NULL_LITERAL) continue;
                // append(kind), String.valueOf(kind) and format("%s", kind) write its name, not its number.
                if (!own && WRITING.contains(target.getEnclosingElement().toString()) && !target.getSimpleName().toString().endsWith("quals")
                        && (enumOf(shown(argument)) != null || recordOf(shown(argument)) != null)) {
                    written(argument);
                    continue;
                }
                give(argument, !target.isVarArgs() && index < at.size() ? at.get(index) : null);
            }
        }

        private Map<Element, TypeMirror> inferred(MethodInvocationTree call, ExecutableElement target) {
            var found = new HashMap<Element, TypeMirror>();
            var given = call.getTypeArguments();
            for (int index = 0; index < given.size(); index++) found.put(target.getTypeParameters().get(index), type(given.get(index)));
            if (trees.getTypeMirror(new TreePath(getCurrentPath(), call.getMethodSelect())) instanceof ExecutableType at) {
                for (int index = 0; index < at.getParameterTypes().size(); index++) unify(target.getParameters().get(index).asType(), at.getParameterTypes().get(index), found);
                unify(target.getReturnType(), at.getReturnType(), found);
            }
            var result = new HashMap<Element, TypeMirror>();
            for (var parameter : target.getTypeParameters()) {
                var type = substitute(found.get(parameter), bound);
                boolean one = type instanceof ArrayType || type instanceof DeclaredType declared && type.getKind() == TypeKind.DECLARED && !Set.of("java.lang.Object", "java.lang.Number", "java.lang.Record", "java.lang.Comparable")
                        .contains(((TypeElement) declared.asElement()).getQualifiedName().toString());
                if (!one) {
                    throw refused(call, "javac finds no single native type for " + parameter + " of " + target.getSimpleName() + (type == null ? "" : ", but " + type) + ": give it, as in "
                            + target.getEnclosingElement().getSimpleName() + ".<Integer>" + target.getSimpleName() + "(...)");
                }
                if (type.toString().chars().filter(c -> c == '<').count() > MOST_NESTED) throw refused(call, "generic methods that call each other with ever new types, as " + parameter + " of " + target.getSimpleName());
                result.put(parameter, type);
            }
            return result;
        }

        /** A method of a type parameter that stands for a box, whose value is the primitive. */
        private void box(MethodInvocationTree call, ExecutableElement target, ExpressionTree receiver, TypeMirror type, TypeMirror primitive) {
            String name = target.getSimpleName().toString();
            var given = call.getArguments();
            int open = start(unit, call), after = end(unit, receiver), close = end(unit, call);
            if (name.endsWith("Value") && given.isEmpty()) {
                insert(open, "((" + name.substring(0, name.length() - "Value".length()) + ") ");
                scan(receiver(call.getMethodSelect()), null);
                edits.add(new Edit(after, close, ")"));
                return;
            }
            boolean equal = name.equals("equals");
            if (!name.equals("compareTo") && !equal || given.size() != 1) throw refused(call, "native code has compareTo, equals and intValue and the like of a type parameter that stands for " + type);
            if (equal && !types.isSameType(type, type(given.getFirst()))) throw refused(call, "equals of two different types");
            // Float and Double compare NaN and the zeros in their own way (JLS 4.2.3), which compare has too.
            // Boolean.compare is that of 1 and 0.
            boolean truth = primitive.getKind() == TypeKind.BOOLEAN;
            insert(open, (equal ? "(" : "") + (truth ? "((" : type + ".compare("));
            scan(receiver(call.getMethodSelect()), null);
            edits.add(new Edit(after, start(unit, given.getFirst()), truth ? " ? 1 : 0) - ((" : ", "));
            scan(given.getFirst(), null);
            if (truth) insert(close, " ? 1 : 0))");
            if (equal) insert(close, " == 0)");
        }

        // ---- Patterns ----

        private void collectAssigned() {
            if (assigned != null) return;
            assigned = new HashSet<>();
            var whole = getCurrentPath();
            while (!(whole.getLeaf() instanceof MethodTree) && whole.getParentPath() != null) whole = whole.getParentPath();
            new TreePathScanner<Void, Void>() {
                private void target(Tree tree) { assigned.add(trees.getElement(new TreePath(getCurrentPath(), tree))); }

                @Override public Void visitAssignment(AssignmentTree tree, Void ignored) {
                    target(tree.getVariable());
                    return super.visitAssignment(tree, ignored);
                }

                @Override public Void visitCompoundAssignment(CompoundAssignmentTree tree, Void ignored) {
                    target(tree.getVariable());
                    return super.visitCompoundAssignment(tree, ignored);
                }

                @Override public Void visitUnary(UnaryTree tree, Void ignored) {
                    target(tree.getExpression());
                    return super.visitUnary(tree, ignored);
                }
            }.scan(whole, null);
        }

        /** Whether the value is that of a variable that is assigned once. */
        private boolean steady(ExpressionTree tested) {
            collectAssigned();
            var element = tested instanceof IdentifierTree ? trees.getElement(new TreePath(getCurrentPath(), tested)) : null;
            return element != null && (element.getKind() == ElementKind.PARAMETER || element.getKind() == ElementKind.LOCAL_VARIABLE) && !assigned.contains(element);
        }

        /** The interface whose default method this copy is of, when the value is this. */
        private Choice around(ExpressionTree tested) {
            while (tested instanceof ParenthesizedTree grouped) tested = grouped.getExpression();
            return tested instanceof IdentifierTree name && name.getName().contentEquals("this") && self != null && member != null
                    && member.getEnclosingElement().getKind() == ElementKind.INTERFACE ? choice(member.getEnclosingElement().asType()) : null;
        }

        /** The text of the tested value: a variable that keeps its value, since the names of a pattern are read from it later. */
        private String operand(ExpressionTree tested, boolean binds) {
            while (tested instanceof ParenthesizedTree grouped) tested = grouped.getExpression();
            if (tested instanceof IdentifierTree name && name.getName().contentEquals("this") && self != null) {
                // A default method, copied for a record: this is the record there, which the interface's value holds.
                var choice = around(tested);
                return choice != null && choice.records.contains(self) ? wrap(choice, self) + "(" + SELF + ")" : null;
            }
            if (binds && !steady(tested)) {
                throw refused(tested, "native code reads the parts of an interface's value where they are used: give the value a variable of its own that is assigned once");
            }
            return text(tested);
        }

        private String text(ExpressionTree tested) {
            var inner = new Copy(unit, bound, self, moved, member);
            inner.patterns.putAll(patterns);
            inner.scan(new TreePath(getCurrentPath(), tested), null);
            return inner.text(start(unit, tested), end(unit, tested));
        }

        /** Notes what the names of a pattern stand for, and gives the record that it tests; null for the interface itself. */
        private TypeElement bind(TreePath path, Choice choice, String operand) {
            var pattern = path.getLeaf();
            if (pattern instanceof BindingPatternTree name) {
                var variable = new TreePath(path, name.getVariable());
                var type = trees.getTypeMirror(variable);
                var record = recordOf(type);
                if (record == null && choice(type) != choice || record != null && !choice.records.contains(record)) throw refused(pattern, "this pattern names no record of " + choice.type.getSimpleName());
                patterns.put(trees.getElement(variable), new Bound(operand, choice, record, -1));
                return record;
            }
            if (pattern instanceof DeconstructionPatternTree parts && recordOf(trees.getTypeMirror(path)) instanceof TypeElement record && choice.records.contains(record)) {
                for (int index = 0; index < parts.getNestedPatterns().size(); index++) {
                    var nested = parts.getNestedPatterns().get(index);
                    if (nested instanceof BindingPatternTree name) patterns.put(trees.getElement(new TreePath(new TreePath(path, nested), name.getVariable())), new Bound(operand, choice, record, index));
                    else if (nested instanceof DeconstructionPatternTree) throw refused(nested, "a pattern of native code takes one record apart: take the inner one apart in the body");
                }
                return record;
            }
            throw refused(pattern, "this pattern has no native form");
        }

        private static boolean binds(Tree pattern) {
            return pattern instanceof DeconstructionPatternTree || pattern instanceof BindingPatternTree name && !name.getVariable().getName().isEmpty();
        }

        @Override public Void visitInstanceOf(InstanceOfTree test, Void ignored) {
            var choice = around(test.getExpression()) instanceof Choice own ? own : choice(type(test.getExpression()));
            var tested = test.getPattern() != null ? test.getPattern() : test.getType();
            if (choice == null) return super.visitInstanceOf(test, ignored);
            String operand = operand(test.getExpression(), binds(tested));
            if (operand == null) throw refused(test, "this record is known here");
            // The answer needs no value then, but Java still evaluates what is tested.
            boolean whole = test.getPattern() instanceof BindingPatternTree all ? choice(trees.getTypeMirror(new TreePath(new TreePath(getCurrentPath(), all), all.getVariable()))) != null
                    : test.getPattern() == null && recordOf(type(tested)) == null;
            if (whole && !steady(test.getExpression()) && around(test.getExpression()) == null) throw refused(test, "this is always true: give the value a variable of its own");
            var record = test.getPattern() != null ? bind(new TreePath(getCurrentPath(), tested), choice, operand) : recordOf(type(tested));
            replace(test, record == null ? "true" : "(" + operand + ".kind() == " + choice.records.indexOf(record) + ")");
            return null;
        }

        @Override public Void visitSwitch(SwitchTree choice, Void ignored) {
            yields.push(java.util.Optional.empty());
            cases(choice.getExpression(), choice.getCases(), null);
            yields.pop();
            return null;
        }

        @Override public Void visitSwitchExpression(SwitchExpressionTree choice, Void ignored) {
            var target = wanted.get(choice);
            var values = new ArrayList<ExpressionTree>();
            new TreeScanner<Void, Void>() {
                @Override public Void visitCase(CaseTree one, Void none) {
                    if (one.getBody() instanceof ExpressionTree value) values.add(value);
                    return super.visitCase(one, none);
                }

                @Override public Void visitYield(YieldTree yield, Void none) {
                    values.add(yield.getValue());
                    return super.visitYield(yield, none);
                }
            }.scan(choice.getCases(), null);
            requireOneType(choice, values);
            yields.push(java.util.Optional.ofNullable(target));
            cases(choice.getExpression(), choice.getCases(), target);
            yields.pop();
            return null;
        }

        @Override public Void visitYield(YieldTree yield, Void ignored) {
            give(yield.getValue(), yields.isEmpty() ? null : yields.peek().orElse(null));
            return null;
        }

        private void cases(ExpressionTree selector, List<? extends CaseTree> cases, TypeMirror target) {
            ExpressionTree tested = selector;
            while (tested instanceof ParenthesizedTree grouped) tested = grouped.getExpression();
            var choice = choice(type(selector));
            String operand = null;
            boolean ended = false;
            if (choice != null) {
                boolean binds = cases.stream().flatMap(one -> one.getLabels().stream()).anyMatch(label -> label instanceof PatternCaseLabelTree pattern && binds(pattern.getPattern()));
                var statement = getCurrentPath().getLeaf();
                var above = getCurrentPath().getParentPath().getLeaf();
                if (binds && !steady(tested) && statement instanceof SwitchTree && (above instanceof BlockTree || above instanceof SwitchTree || above instanceof SwitchExpressionTree)) {
                    // The names of the patterns are read later, so the value gets a variable that nothing assigns.
                    operand = "chosen__" + start(unit, statement);
                    insert(start(unit, statement), name(choice.type.asType(), false) + " " + operand + " = " + text(tested) + "; ");
                } else {
                    operand = operand(tested, binds);
                }
                replace(tested, operand + ".kind()");
                ended = cases.stream().anyMatch(one -> one.getLabels().stream().anyMatch(label -> label instanceof com.sun.source.tree.DefaultCaseLabelTree));
            } else if (enumOf(type(selector)) instanceof TypeElement type) {
                insert(start(unit, tested), checkedName(type) + "(");
                scan(selector, null);
                insert(end(unit, tested), ")");
            } else {
                scan(selector, null);
            }
            // Java checked that the cases of the expression cover the enum: the last one needs no test.
            boolean covered = choice == null && enumOf(type(selector)) != null && getCurrentPath().getLeaf() instanceof SwitchExpressionTree
                    && cases.stream().noneMatch(one -> one.getLabels().stream().anyMatch(label -> label instanceof com.sun.source.tree.DefaultCaseLabelTree));
            for (var one : cases) {
                if (choice == null && enumOf(type(selector)) != null && one.getLabels().stream().anyMatch(label -> label instanceof com.sun.source.tree.ConstantCaseLabelTree given
                        && given.getConstantExpression().getKind() == Tree.Kind.NULL_LITERAL)) throw refused(one, "native code has no case null: test for null before the switch");
                var path = new TreePath(getCurrentPath(), one);
                if (choice != null) {
                    if (one.getGuard() != null) throw refused(one, "native code tests a when after the case: write it as an if in the case");
                    boolean whole = false;
                    var kinds = new ArrayList<String>();
                    for (var label : one.getLabels()) {
                        if (label instanceof com.sun.source.tree.DefaultCaseLabelTree) continue;
                        if (!(label instanceof PatternCaseLabelTree pattern)) throw refused(label, "native code has no null: a " + choice.type.getSimpleName() + " is always one of its records");
                        var record = bind(new TreePath(new TreePath(path, label), pattern.getPattern()), choice, operand);
                        whole |= record == null;
                        if (record != null) kinds.add(String.valueOf(choice.records.indexOf(record)));
                    }
                    // Java checked that the cases cover the interface, so the last one needs no test.
                    boolean last = whole || !ended && one == cases.getLast();
                    if (last || !kinds.isEmpty()) {
                        edits.add(new Edit(start(unit, one), end(unit, one.getLabels().getLast()), last ? "default" : "case " + String.join(", ", kinds)));
                    }
                }
                // Not by path: TreePathScanner forgets its own after such a scan.
                if (one.getBody() instanceof ExpressionTree value) give(value, target);
                else if (one.getBody() != null) scan(one.getBody(), null);
                else scan(one.getStatements(), null);
                if (covered && one == cases.getLast()) edits.add(new Edit(start(unit, one), end(unit, one.getLabels().getLast()), "default"));
                else if (choice == null) scan(one.getLabels(), null);
            }
        }
    }
}
