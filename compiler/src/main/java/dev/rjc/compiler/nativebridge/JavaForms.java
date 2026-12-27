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
        for (Path path : all) may |= !Files.isRegularFile(path) || FORM.matcher(Files.readString(path)).find();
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
    private static final Pattern FORM = Pattern.compile("\\b(interface|record)\\b|\\bstatic\\b[^;{}(]*<[^;{}()]*>[^;{}(]*\\(");

    private static boolean form(ClassTree type) {
        if (type.getKind() == Tree.Kind.INTERFACE) return true;
        boolean record = type.getKind() == Tree.Kind.RECORD;
        return record && !type.getImplementsClause().isEmpty() || type.getMembers().stream().anyMatch(member -> member instanceof MethodTree method
                && !jvm(method) && method.getReturnType() != null && (record || !method.getTypeParameters().isEmpty()));
    }

    private static boolean jvm(MethodTree method) {
        return method.getModifiers().getAnnotations().stream().anyMatch(annotation -> Set.of("Jvm", JVM).contains(annotation.getAnnotationType().toString()));
    }

    private Result run(List<Path> additional, List<CompilationUnitTree> jvmUnits, Path output) throws IOException {
        var main = natives.getFirst();
        for (var unit : natives) if (unit.type.getKind() == Tree.Kind.INTERFACE) declare(unit);
        for (var unit : natives) {
            if (unit.type.getKind() != Tree.Kind.RECORD && unit.type.getKind() != Tree.Kind.CLASS) continue;
            for (var method : unit.authored) {
                var symbol = symbol(unit, method);
                if (!jvm(method) && symbol.getModifiers().contains(Modifier.PUBLIC) && unit.type.getKind() == Tree.Kind.CLASS && method.getTypeParameters().isEmpty()
                        && (choice(symbol.getReturnType()) != null || symbol.getParameters().stream().anyMatch(parameter -> choice(parameter.asType()) != null))) {
                    if (!unit.type.getImplementsClause().isEmpty() || !symbol.getModifiers().contains(Modifier.STATIC)) {
                        throw unsupported(unit, method, "a public method or constructor of a native object takes and returns no interface: use a private method, or a static method of the primary source");
                    }
                    converted.add(symbol);
                }
            }
        }
        var rewritten = new LinkedHashMap<Unit, List<Edit>>();
        for (var unit : natives) {
            if (unit.type.getKind() == Tree.Kind.INTERFACE) continue;
            var edits = new ArrayList<Edit>();
            if (unit.type.getKind() == Tree.Kind.RECORD) record(unit, edits);
            else if (unit.type.getKind() == Tree.Kind.CLASS) body(unit, edits);
            rewritten.put(unit, edits);
        }
        while (!waiting.isEmpty()) waiting.remove().run();
        for (var unit : natives) {
            for (var method : unit.authored) {
                if (method.getTypeParameters().isEmpty() || jvm(method)) continue;
                if (unit.type.getKind() == Tree.Kind.CLASS && !used.contains(symbol(unit, method))) {
                    throw unsupported(unit, method, "no native code calls the generic method " + method.getName() + ", so there are no types to compile it for: call it, or mark it @" + JVM);
                }
            }
        }
        for (var unit : jvmUnits) fromJvm(unit, unit);
        for (var unit : natives) for (var method : unit.authored) if (jvm(method)) fromJvm(unit.tree, method);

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
        if (!forms.isEmpty()) {
            sources.add(write(made.resolve(FORMS + ".java"), header + "/** Generated: methods of records and interfaces for native code. */ final class " + FORMS
                    + " { private " + FORMS + "() {} ", forms, "}\n", new ArrayList<>(List.of(place(main, main.type))), lines));
        }
        var others = new ArrayList<>(additional);
        natives.stream().filter(unit -> unit.type.getKind() == Tree.Kind.INTERFACE).map(Unit::path).forEach(others::add);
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
        var text = new StringBuilder("/** Generated: a value of ").append(choice.type.getSimpleName()).append(" in native code. */ ").append(open).append("record ").append(choice.name).append("(int kind");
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
        // The compiler of native code refuses such a component, with its place.
        if (record == null) return "null";
        return record.getRecordComponents().stream().map(component -> zero(component.asType())).collect(Collectors.joining(", ", "new " + record.getQualifiedName() + "(", ")"));
    }

    /** The function of the forms that makes the interface's value of a record. */
    private String wrap(Choice choice, TypeElement record) {
        names.add(choice.name);
        return FORMS + "." + form("of " + choice.name + record, choice.type.getSimpleName() + "_of_" + record.getSimpleName(), name -> () -> generated(choice.type,
                "static " + choice.name + " " + name + "(" + record.getQualifiedName() + " given) { return " + made(choice, record, "given") + "; }"));
    }

    private String unwrap(Choice choice, TypeElement record) {
        names.add(choice.name);
        return FORMS + "." + form("as " + choice.name + record, choice.type.getSimpleName() + "_as_" + record.getSimpleName(), name -> () -> generated(choice.type,
                "static " + record.getQualifiedName() + " " + name + "(" + choice.name + " given) { return " + taken(choice, record, "given") + "; }"));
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
            String self = record == null ? "" : record.getQualifiedName() + " " + SELF + (parameters.isEmpty() ? "" : ", ");
            String annotations = tree.getModifiers().getAnnotations().stream().map(Object::toString).filter(annotation -> !annotation.contains("Override")).map(annotation -> annotation + " ")
                    .collect(Collectors.joining());
            String text = annotations + "static " + flatten(copy.text(start(unit, tree.getReturnType()), end(unit, tree.getReturnType()))) + " " + name + "(" + self + parameters + ") "
                    + copy.text(start(unit, tree.getBody()), end(unit, tree.getBody()));
            forms.add(new Chunk(text, places(unit, tree.getBody())));
        });
    }

    private static String flatten(String text) {
        return text.replaceAll("//[^\n]*\n", " ").replaceAll("\\s+", " ");
    }

    /** A record: its methods are the JVM's, and native code has copies of them. */
    private void record(Unit unit, List<Edit> edits) {
        for (var method : unit.authored) {
            if (jvm(method) || method.getReturnType() == null) continue;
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
        for (var member : unit.type.getMembers()) {
            if (member instanceof MethodTree method) {
                if (!unit.authored.contains(method) || jvm(method)) continue;
                if (!method.getTypeParameters().isEmpty()) {
                    if (!symbol(unit, method).getModifiers().contains(Modifier.STATIC)) throw unsupported(unit, method, "a generic method of native code is static");
                    edits.add(new Edit(start(unit, method), end(unit, method), ""));
                    continue;
                }
            }
            var copy = new Copy(unit, Map.of(), null, false, trees.getElement(new TreePath(type, member)));
            copy.scan(new TreePath(type, member), null);
            edits.addAll(copy.edits);
            if (member instanceof MethodTree method && converted.contains(symbol(unit, method))) convert(unit, method, edits);
        }
    }

    /** {@code public static R f(Shape s)}: Java calls it as it is, and it calls the native method, which has the record that stands for a Shape. */
    private void convert(Unit unit, MethodTree method, List<Edit> edits) {
        var symbol = symbol(unit, method);
        String call = method.getName() + ENTRY + symbol.getParameters().stream().map(parameter -> choice(parameter.asType()) instanceof Choice given
                ? given.name + ".of(" + parameter.getSimpleName() + ")" : parameter.getSimpleName().toString()).collect(Collectors.joining(", ", "(", ")"));
        var result = choice(symbol.getReturnType());
        String text = "@" + JVM + " public static " + symbol.getReturnType() + " " + method.getName() + symbol.getParameters().stream()
                .map(parameter -> parameter.asType() + " " + parameter.getSimpleName()).collect(Collectors.joining(", ", "(", ")"))
                + " { " + (symbol.getReturnType().getKind() == TypeKind.VOID ? "" : "return ") + (result == null ? call : result.name + ".value(" + call + ")") + "; } ";
        edits.add(new Edit(start(unit, method), start(unit, method), text));
        int name = named(unit, method);
        edits.add(new Edit(name, name + method.getName().length(), method.getName() + ENTRY));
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
            if (modifiers.find()) copy.edits.add(new Edit(modifiers.start(), modifiers.end(), ""));
            appended.computeIfAbsent(unit, ignored -> new ArrayList<>()).add(new Chunk(copy.text(start(unit, tree), end(unit, tree)), places(unit, tree)));
        });
    }

    // ---- Types ----

    private TypeMirror substitute(TypeMirror type, Map<Element, TypeMirror> bound) {
        return switch (type) {
            case null -> null;
            case TypeVariable variable when bound.containsKey(variable.asElement()) -> bound.get(variable.asElement());
            case ArrayType array -> types.getArrayType(substitute(array.getComponentType(), bound));
            case DeclaredType declared when !declared.getTypeArguments().isEmpty() -> types.getDeclaredType((TypeElement) declared.asElement(),
                    declared.getTypeArguments().stream().map(argument -> substitute(argument, bound)).toArray(TypeMirror[]::new));
            default -> type;
        };
    }

    /** What each type parameter in the declared type stands for in the actual one. */
    private void unify(TypeMirror declared, TypeMirror actual, Map<Element, TypeMirror> found) {
        if (declared instanceof TypeVariable variable && variable.asElement() instanceof TypeParameterElement) {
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

    /** The type as native code has it; argument: as the argument of another type, where a primitive is its box. */
    private String name(TypeMirror type, boolean argument) {
        if (choice(type) instanceof Choice choice) {
            names.add(choice.name);
            return choice.name;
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
        for (var edit : ordered) {
            if (edit.start < at) throw new IllegalStateException("two changes of one place: " + edit);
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
            if (given == null || given.getKind() == TypeKind.NULL) throw refused(value, "native code has no null: a " + choice.type.getSimpleName() + " is always one of its records");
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

        @Override public Void visitNewClass(NewClassTree creation, Void ignored) {
            scan(creation.getIdentifier(), null);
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
            if (binary.getKind() == Tree.Kind.EQUAL_TO || binary.getKind() == Tree.Kind.NOT_EQUAL_TO) {
                for (var side : List.of(binary.getLeftOperand(), binary.getRightOperand())) {
                    var declared = trees.getTypeMirror(new TreePath(getCurrentPath(), side));
                    if (declared instanceof TypeVariable || choice(declared) != null) {
                        throw refused(binary, "== of two objects asks whether they are one object, and native code has values: compare them with a method");
                    }
                }
            }
            return super.visitBinary(binary, ignored);
        }

        @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
            var element = trees.getElement(getCurrentPath());
            if (element == null) return null;
            if (patterns.get(element) instanceof Bound pattern) {
                replace(name, value(pattern));
            } else if (bound.containsKey(element)) {
                var above = getCurrentPath().getParentPath().getLeaf();
                replace(name, name(bound.get(element), above instanceof ParameterizedTypeTree));
            } else if (choices.containsKey(element)) {
                replace(name, name(element.asType(), false));
            } else if (self != null && name.getName().contentEquals("this")) {
                replace(name, SELF);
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
            if (choices.containsKey(element)) {
                replace(select, name(element.asType(), false));
                return null;
            }
            if (element instanceof TypeElement type) {
                if (moved) replace(select, type.getQualifiedName().toString());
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
                    && (!target.getTypeParameters().isEmpty() || owners.get(target.getEnclosingElement()).type.getKind() != Tree.Kind.CLASS || converted.contains(target))) {
                throw refused(reference, "native code calls " + target.getSimpleName() + " in a lambda, not through a method reference: x -> ...");
            }
            return super.visitMemberReference(reference, ignored);
        }

        @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
            var chosen = call.getMethodSelect();
            if (!(trees.getElement(getCurrentPath()) instanceof ExecutableElement target)) return super.visitMethodInvocation(call, ignored);
            var tree = authored.get(target);
            var receiver = chosen instanceof MemberSelectTree select ? select.getExpression() : null;
            if (target.getModifiers().contains(Modifier.STATIC)) {
                if (tree != null && !jvm(tree)) {
                    var owner = (TypeElement) target.getEnclosingElement();
                    String prefix = moved || !owner.equals(unit.symbol) ? owner.getQualifiedName() + "." : "";
                    if (!target.getTypeParameters().isEmpty() && owners.get(owner).type.getKind() == Tree.Kind.CLASS) replace(chosen, prefix + copy(target, inferred(call, target)));
                    else if (owners.get(owner).type.getKind() != Tree.Kind.CLASS) replace(chosen, method(null, target));
                    else if (converted.contains(target)) replace(chosen, prefix + target.getSimpleName() + ENTRY);
                    else if (moved) replace(chosen, prefix + target.getSimpleName());
                    else scan(chosen, null);
                } else if (moved && receiver == null) {
                    replace(chosen, ((TypeElement) target.getEnclosingElement()).getQualifiedName() + "." + target.getSimpleName());
                } else {
                    scan(chosen, null);
                }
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
            for (int index = 0; index < call.getArguments().size(); index++) {
                give(call.getArguments().get(index), !target.isVarArgs() && index < at.size() ? at.get(index) : null);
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

        /** The text of the tested value: a variable that keeps its value, since the names of a pattern are read from it later. */
        private String operand(ExpressionTree tested, boolean binds) {
            while (tested instanceof ParenthesizedTree grouped) tested = grouped.getExpression();
            if (tested instanceof IdentifierTree name && name.getName().contentEquals("this") && self != null) return null;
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
            var choice = choice(type(test.getExpression()));
            var tested = test.getPattern() != null ? test.getPattern() : test.getType();
            if (choice == null) return super.visitInstanceOf(test, ignored);
            String operand = operand(test.getExpression(), binds(tested));
            if (operand == null) throw refused(test, "this record is known here");
            // The answer needs no value then, but Java still evaluates what is tested.
            boolean whole = test.getPattern() instanceof BindingPatternTree all ? choice(trees.getTypeMirror(new TreePath(new TreePath(getCurrentPath(), all), all.getVariable()))) != null
                    : test.getPattern() == null && recordOf(type(tested)) == null;
            if (whole && !steady(test.getExpression())) throw refused(test, "this is always true: give the value a variable of its own");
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
            } else {
                scan(selector, null);
            }
            for (var one : cases) {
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
                if (choice == null) scan(one.getLabels(), null);
            }
        }
    }
}
