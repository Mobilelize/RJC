package dev.rjc.compiler.nativebridge;

import dev.rjc.compiler.TreePaths;
import com.sun.source.tree.ArrayAccessTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.ForLoopTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TryTree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.WhileLoopTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;
import dev.rjc.runtime.bridge.NativeSignature;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.RecordComponentElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import static dev.rjc.compiler.nativebridge.NativeIr.*;

/** Emits Rust source for a deliberately small, checked set of native kernels. */
public final class RustKernelEmitter {
    /** Why a local cannot be what a builder gives back ({@code Command.arg}). */
    static final String LENT_RECEIVER = "this call gives back its receiver, which Rust lends: put the new value in a local first and call the function on it";

    private RustKernelEmitter() {}

    public static void main(String[] args) {
        if (args.length != 2 || !args[1].endsWith(".rs")) {
            System.err.println("Usage: RustKernelEmitter <source.java> <output.rs>");
            System.exit(2);
        }
        try {
            String rust = emit(Path.of(args[0]));
            Path output = Path.of(args[1]).toAbsolutePath();
            Files.createDirectories(output.getParent());
            Files.writeString(output, rust);
        } catch (IOException | IllegalArgumentException | IllegalStateException error) {
            System.err.println(error.getMessage());
            System.exit(1);
        }
    }

    static String emit(Path source) throws IOException {
        var translation = translate(source, false);
        // This entry point writes Rust text and never runs rustc, so it can prove nothing.
        for (var method : translation.methods()) {
            if (!method.requirement().empty()) {
                throw new UnsupportedJava(method.location() + ": @Guarantee is checked when a native JAR is packaged, not here");
            }
        }
        return translation.rust();
    }

    /** A native method with a JVM-callable binding. The body range covers the braces of the authored method. */
    /**
     * record is the Java expression that builds a returned record from the slots of
     * dev.rjc.runtime.bridge.NativeResult {@code __rjc_out}, of which it reads slots; null for other results.
     */
    record Binding(String name, NativeSignature signature, List<String> arguments, int insertionOffset, int bodyEnd,
                   int elementBytes, Signature scalar, List<String> javaTypes, String role, String owner, String record, int slots, boolean callsJava) {
        /** A record result packed into the long the export returns ({@code __rjc_bits}), not written into slots. */
        static final int PACKED = -1;
        /** An array of records or of arrays, as bytes ({@code __rjc_bytes}); record holds the statements that make it and return it. */
        static final int ENCODED = -2;

        Binding(String name, NativeSignature signature, List<String> arguments, int insertionOffset, int bodyEnd,
                int elementBytes, Signature scalar, List<String> javaTypes, String role, String owner) {
            this(name, signature, arguments, insertionOffset, bodyEnd, elementBytes, scalar, javaTypes, role, owner, null, 0);
        }

        Binding(String name, NativeSignature signature, List<String> arguments, int insertionOffset, int bodyEnd,
                int elementBytes, Signature scalar, List<String> javaTypes, String role, String owner, String record, int slots) {
            this(name, signature, arguments, insertionOffset, bodyEnd, elementBytes, scalar, javaTypes, role, owner, record, slots, false);
        }

        /** The same for a method that may run a {@code @Jvm} method: what it is lent, it has alone, and no array of the Java heap is lent. */
        Binding callingJava() {
            return new Binding(name, signature, arguments, insertionOffset, bodyEnd, elementBytes, scalar, javaTypes, role, owner, record, slots, true);
        }
    }
    /** The braces of a native method that has no JVM binding. Its authored body must not run on the JVM. */
    record NativeBody(String name, int start, int end) {}
    /** A helper source in the native scope with the method bodies that the packager replaces. */
    record HelperUnit(Path path, String java, List<NativeBody> nativeBodies, List<SourceEdit> edits, String className) {}
    /** A native object class: its Rust struct, the prefix of its exported names, and `this` with its fields. */
    record ObjectClass(String struct, String prefix, Map<Element, Local> members, boolean columnar) {}
    record Translation(String rust, String java, String packageName, String className, List<Binding> bindings,
                       List<NativeBody> nativeBodies, List<HelperUnit> helpers, List<SourceEdit> edits,
                       List<GuaranteeCheck.Method> methods, List<SharedLayout> shared, List<JavaMethodCalls.Called> javaMethods, NativeApi api) {}
    /** The generated class that reads and writes one record in shared memory on the JVM. */
    record SharedLayout(String className, String java) {}
    /** A change to the primary source of a native object: its fields go, its handle comes. */
    record SourceEdit(int start, int end, String text) {}

    /** The Rust names and paths in {@code text} from {@code start} on that are followed by an opening parenthesis. */
    static Set<String> calledNames(CharSequence text, int start) {
        var names = new HashSet<String>();
        int index = start;
        while (index < text.length()) {
            char character = text.charAt(index);
            if (!Character.isLetter(character) && character != '_') {
                index++;
                continue;
            }
            int begin = index;
            // A path is one name, as a table entry names it: RjcItem::java.
            while (index < text.length() && (Character.isLetterOrDigit(text.charAt(index)) || text.charAt(index) == '_'
                    || text.charAt(index) == ':')) index++;
            int end = index;
            // name::<4>(...): a call with const or type arguments is a call of name.
            if (index + 1 < text.length() && text.charAt(index) == '<' && text.charAt(index - 1) == ':'
                    && text.charAt(index - 2) == ':') {
                int depth = 0, scan = index;
                for (; scan < text.length(); scan++) {
                    if (text.charAt(scan) == '<') depth++;
                    else if (text.charAt(scan) == '>' && --depth == 0) break;
                }
                if (scan + 1 < text.length() && text.charAt(scan + 1) == '(') {
                    end = index - 2;
                    index = scan + 1;
                }
            }
            if (index < text.length() && text.charAt(index) == '(') {
                String name = text.subSequence(begin, end).toString();
                names.add(name);
                // and each shorter path that ends the name: a::b::c also calls b::c and c
                for (int separator = name.indexOf("::"); separator >= 0; separator = name.indexOf("::", separator + 2)) {
                    names.add(name.substring(separator + 2));
                }
            }
        }
        return names;
    }

    static final String SHARED_ARRAY = "dev.rjc.runtime.bridge.SharedArray";
    static final String SHARED_VIEW = "dev.rjc.runtime.bridge.SharedView";
    static final String SHARED_COLUMNS = "dev.rjc.runtime.bridge.SharedColumns";
    static final String SHARED_COLUMNS_VIEW = "dev.rjc.runtime.bridge.SharedColumnsView";
    static final String SHARED_IDS = "dev.rjc.runtime.bridge.SharedIds";
    /** A SharedIds is its two tables, as a record of two views would be. */
    private static final Bundle IDS = new Bundle("shared ids", List.of(new Slice(Primitive.I64, true, false), new Slice(Primitive.I64, true, false)));

    /** Whether a record has a SharedArray among its components or theirs. */
    private static boolean holdsShared(Element element, Set<Element> seen) {
        return element instanceof TypeElement type && type.getKind() == ElementKind.RECORD && seen.add(type) && type.getRecordComponents().stream()
                .anyMatch(component -> sharedArray(component.asType()) || sharedIds(component.asType())
                        || component.asType() instanceof DeclaredType nested && holdsShared(nested.asElement(), seen));
    }

    /** Whether the type is SharedArray, SharedView, SharedColumns or SharedColumnsView. */
    static boolean sharedArray(TypeMirror mirror) {
        return mirror instanceof DeclaredType declared && declared.asElement() instanceof TypeElement type && sharedClass(type) || sharedColumns(mirror);
    }

    /** SharedColumns, or the view of them, whose Rust slices are not mutable. */
    private static boolean sharedColumns(TypeMirror mirror) {
        return mirror instanceof DeclaredType declared && declared.asElement() instanceof TypeElement type
                && (type.getQualifiedName().contentEquals(SHARED_COLUMNS) || columnsView(mirror));
    }

    private static boolean columnsView(TypeMirror mirror) {
        return ((TypeElement) ((DeclaredType) mirror).asElement()).getQualifiedName().contentEquals(SHARED_COLUMNS_VIEW);
    }

    static boolean sharedIds(TypeMirror mirror) {
        return mirror instanceof DeclaredType declared && declared.asElement() instanceof TypeElement type
                && type.getQualifiedName().contentEquals(SHARED_IDS);
    }

    private static boolean sharedClass(TypeElement type) {
        return type.getQualifiedName().contentEquals(SHARED_ARRAY) || type.getQualifiedName().contentEquals(SHARED_VIEW);
    }

    /** Whether the element is the method of SharedArray or SharedView with this name; any of their methods for a null name. */
    /** {@code array.each(lambda)} and {@code array.pair(i, j, lambda)} on a shared array or shared columns: native code has the lambda in place. */
    static boolean sharedWork(Element element) {
        return element instanceof ExecutableElement && Set.of("each", "pair").contains(element.getSimpleName().toString())
                && sharedArray(element.getEnclosingElement().asType());
    }

    static boolean sharedArray(Element element, String method) {
        return element instanceof ExecutableElement && element.getEnclosingElement() instanceof TypeElement type
                && sharedClass(type) && (method == null || element.getSimpleName().contentEquals(method));
    }

    static final String JVM = "dev.rjc.runtime.Jvm";
    static final String NATIVE_ONLY = "dev.rjc.runtime.NativeOnly";
    static final String GUARANTEE = "dev.rjc.runtime.Guarantee";
    static final String COLUMNAR = "dev.rjc.runtime.Columnar";
    static final String SAME_LENGTH = "dev.rjc.runtime.SameLength";
    /** The nested types of the annotation, whose constants a source may import statically. */
    private static final Set<String> GUARANTEE_TYPES = Set.of(GUARANTEE, GUARANTEE + ".Property", GUARANTEE + ".Profile",
            GUARANTEE + ".Mode");

    /** Everything the declaration and those around it require. Nothing is relaxed. */
    private static GuaranteeCheck.Requirement requirement(Element element) {
        return requirement(element, true);
    }

    private static GuaranteeCheck.Requirement requirement(Element element, boolean ofPackage) {
        var result = GuaranteeCheck.Requirement.NONE;
        for (Element current = element; current != null; current = current.getEnclosingElement()) {
            if (!ofPackage && current.getKind() == ElementKind.PACKAGE) continue;
            for (var mirror : current.getAnnotationMirrors()) {
                if (!((TypeElement) mirror.getAnnotationType().asElement()).getQualifiedName().contentEquals(GUARANTEE)) continue;
                var properties = new HashSet<dev.rjc.runtime.Guarantee.Property>();
                var profiles = new HashSet<dev.rjc.runtime.Guarantee.Profile>();
                var mode = dev.rjc.runtime.Guarantee.Mode.STRICT;
                var stage = dev.rjc.runtime.Guarantee.Stage.SOURCE;
                for (var entry : mirror.getElementValues().entrySet()) {
                    var value = entry.getValue().getValue();
                    switch (entry.getKey().getSimpleName().toString()) {
                        case "value" -> constants(value).forEach(name -> properties.add(dev.rjc.runtime.Guarantee.Property.valueOf(name)));
                        case "profile" -> constants(value).forEach(name -> profiles.add(dev.rjc.runtime.Guarantee.Profile.valueOf(name)));
                        case "mode" -> mode = dev.rjc.runtime.Guarantee.Mode.valueOf(((VariableElement) value).getSimpleName().toString());
                        case "stage" -> stage = dev.rjc.runtime.Guarantee.Stage.valueOf(((VariableElement) value).getSimpleName().toString());
                        default -> throw new InvalidIr("unknown element of @Guarantee: " + entry.getKey());
                    }
                }
                if (properties.isEmpty() && profiles.isEmpty() && mode != dev.rjc.runtime.Guarantee.Mode.INFER) {
                    throw new UnsupportedJava("@Guarantee on " + current + " names no property and no profile");
                }
                result = result.and(GuaranteeCheck.Requirement.of(properties, profiles, mode, stage));
            }
        }
        return result;
    }

    private static List<String> constants(Object value) {
        return ((List<?>) value).stream().map(item -> ((VariableElement) ((javax.lang.model.element.AnnotationValue) item)
                .getValue()).getSimpleName().toString()).toList();
    }

    /**
     * An operation in the Rust text of one method that returns a fault, or null. The text is the
     * emitter's own: a check it writes names JavaFault, and a wrapper of a Rust library function
     * returns a fault of its own only where it says more than "run this and report its panic".
     */
    private static String fault(String text) {
        if (text.contains("__rjc_java_")) return "a call of a @Jvm method";
        if (text.contains("return Err(__rjc_thrown(")) return "a throw statement";
        if (text.contains("JavaFault::")) return "a checked operation (a division or an array index)";
        if (text.contains("__rjc_import_")) return "a call of native code of another JAR";
        var called = calledNames(text, 0);
        for (var method : JavaLibrary.values()) {
            if (method.fallible() && called.contains(method.rustName())) {
                return method.owner().substring("java.lang.".length()) + "." + method.name() + " (it may throw an ArithmeticException)";
            }
        }
        for (var intrinsic : RustIntrinsic.values()) {
            if (!intrinsic.fallible || !called.contains(intrinsic.rustName)) continue;
            String body = intrinsic.rustSource.replace("JavaFault>", "");
            boolean plain = !body.contains("JavaFault") && !body.contains("?") && !body.contains("Err(")
                    && calledNames(body, 0).stream().allMatch(name -> !name.startsWith("__rjc_")
                            || name.equals("__rjc_catch") || name.equals(intrinsic.rustName));
            if (!plain) {
                return intrinsic.javaOwner.substring(intrinsic.javaOwner.lastIndexOf('.') + 1) + "." + intrinsic.javaName
                        + " (it may report that memory or an argument was refused)";
            }
        }
        return null;
    }

    /** The nearest declaration decides: method, then enclosing types, then package. */
    static boolean annotated(Element element, String annotation) {
        for (Element current = element; current != null; current = current.getEnclosingElement()) {
            for (var mirror : current.getAnnotationMirrors()) {
                if (((TypeElement) mirror.getAnnotationType().asElement()).getQualifiedName().contentEquals(annotation)) return true;
            }
        }
        return false;
    }

    /** A record, or a Columnar class, whose components are its fields: a value with a layout. */
    private record NativeRecord(ValueRecord layout, List<? extends Element> components) {
        boolean columnar() { return !(components.getFirst() instanceof RecordComponentElement); }

        /** Whether the method is the accessor that a record has for the component. */
        boolean accessor(int index, Element method) {
            return components.get(index) instanceof RecordComponentElement component && component.getAccessor().equals(method);
        }

        /** The call that reads the component in generated Java. */
        String read(int index) { return (columnar() ? "__rjc_" : "") + components.get(index).getSimpleName() + "()"; }

        /** The start of the expression that makes a value in a generated subclass of SharedArray. */
        String made(String type) { return "new " + type + "(" + (columnar() ? "this, " : ""); }
    }
    private record ArrayParameter(int index, Type element) {}
    private static boolean crosses(ValueRecord record) {
        return record.fields().stream().allMatch(field -> field instanceof ValueRecord nested ? crosses(nested) : field instanceof Primitive || field.equals(ValueRecord.TEXT) || JavaShared.is(field));
    }

    private record Kernel(Lowering owner, MethodTree method, ExecutableElement symbol, boolean entry, String specialized,
                          ScalarBody scalar, OwnedRegion owned) {
        Kernel(Lowering owner, MethodTree method, ExecutableElement symbol, boolean entry,
               String specialized, ScalarBody scalar) {
            this(owner, method, symbol, entry, specialized, scalar, null);
        }

        boolean ownedFlow() {
            return scalar instanceof ScalarFlow.Graph graph
                    && graph.parameters().stream().anyMatch(parameter -> parameter.type() instanceof OwnedArray);
        }

        boolean stableSliceHelper() {
            return scalar != null && scalar.parameters().stream()
                    .anyMatch(parameter -> parameter.type() instanceof Slice slice && slice.stableStorage());
        }
    }

    static Translation translate(Path source, boolean packaged) throws IOException {
        return translate(source, packaged, List.of());
    }

    static Translation translate(Path source, boolean packaged, List<Path> helpers) throws IOException {
        return translate(source, packaged, helpers, List.of());
    }

    /**
     * Each package-info.java beside a native source that names a guarantee. It belongs to the build
     * without being listed, because leaving it out would drop the requirement without a word.
     */
    static Set<Path> packagePolicies(List<Path> nativeSources) throws IOException {
        var result = new java.util.LinkedHashSet<Path>();
        for (Path source : nativeSources) {
            Path file = source.resolveSibling("package-info.java");
            if (java.nio.file.Files.isRegularFile(file) && java.nio.file.Files.readString(file).contains("Guarantee")) result.add(file);
        }
        return result;
    }

    /**
     * Compiles the native scope: the primary source and its helpers. Every method in the scope is
     * native unless {@code @Jvm} applies to it, and a native method that cannot be lowered fails
     * the translation. JVM sources are attributed with the scope so that calls across the boundary
     * are checked; they are never compiled to native code.
     */
    static Translation translate(Path source, boolean packaged, List<Path> helpers, List<Path> jvmSources) throws IOException {
        return translate(source, packaged, helpers, jvmSources, Map.of());
    }

    /** The same; rustFiles are those whose generated classes are among the native sources, by the path of the class. */
    static Translation translate(Path source, boolean packaged, List<Path> helpers, List<Path> jvmSources, Map<Path, RustFile> rustFiles) throws IOException {
        return translate(source, packaged, helpers, jvmSources, rustFiles, List.of());
    }

    /** The same, with other JARs on the class path: Java code uses their classes, and native code calls the native methods that they list. */
    static Translation translate(Path source, boolean packaged, List<Path> helpers, List<Path> jvmSources, Map<Path, RustFile> rustFiles,
                                 List<Path> jars) throws IOException {
        return translate(source, packaged, helpers, jvmSources, rustFiles, jars, List.of());
    }

    /** The same; the program may lack the optional JARs when it runs. */
    static Translation translate(Path source, boolean packaged, List<Path> helpers, List<Path> jvmSources, Map<Path, RustFile> rustFiles,
                                 List<Path> jars, List<Path> optional) throws IOException {
        return translate(source, packaged, helpers, jvmSources, rustFiles, jars, optional, false);
    }

    /** everyClass: JVM code calls the public static methods of all native classes, not of the primary one alone. */
    static Translation translate(Path source, boolean packaged, List<Path> helpers, List<Path> jvmSources, Map<Path, RustFile> rustFiles,
                                 List<Path> jars, List<Path> optional, boolean everyClass) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            try {
                var classPath = new ArrayList<>(List.of(Path.of(dev.rjc.runtime.Jvm.class.getProtectionDomain().getCodeSource().getLocation().toURI())));
                classPath.addAll(jars);
                classPath.addAll(optional);
                files.setLocationFromPaths(StandardLocation.CLASS_PATH, classPath);
                // javac looks for plugins here, else on the class path, through a class loader that it never closes:
                // the JARs would stay open, and a JAR of the class path could run code in the compiler.
                files.setLocationFromPaths(StandardLocation.ANNOTATION_PROCESSOR_PATH, List.of());
            } catch (java.net.URISyntaxException failure) {
                throw new IOException("could not locate the trusted RJC runtime", failure);
            }
            var sources = new ArrayList<>(List.of(source.toAbsolutePath().normalize()));
            helpers.stream().map(path -> path.toAbsolutePath().normalize()).forEach(sources::add);
            int nativeUnits = sources.size();
            jvmSources.stream().map(path -> path.toAbsolutePath().normalize()).forEach(sources::add);
            if (new HashSet<>(sources).size() != sources.size()) {
                throw new IllegalArgumentException("duplicate source in native packaging inputs");
            }
            for (Path policy : packagePolicies(sources.subList(0, nativeUnits))) if (!sources.contains(policy)) sources.add(policy);
            var task = (JavacTask) compiler.getTask(null, files, diagnostics,
                    List.of("--release", "22", "-proc:none", "-sourcepath", ""), null,
                    files.getJavaFileObjectsFromPaths(sources));
            var units = new ArrayList<CompilationUnitTree>();
            task.parse().forEach(units::add);
            requireValidJava(diagnostics, rustFiles.values());
            // javac inserts an implicit constructor during analysis. Retain the authored methods.
            var types = new ArrayList<ClassTree>();
            for (int index = 0; index < nativeUnits; index++) {
                types.add(kernelType(units.get(index), packaged && index != 0, true));
            }
            // The methods of a record are Java's: kernelType wants @Jvm on them.
            var methods = types.stream().map(type -> type.getKind() == Tree.Kind.RECORD ? List.<MethodTree>of() : type.getMembers().stream()
                    .filter(MethodTree.class::isInstance).map(MethodTree.class::cast).toList()).toList();
            task.analyze();
            requireValidJava(diagnostics, rustFiles.values());
            var unit = units.getFirst();
            var trees = Trees.instance(task);
            for (int index = 0; index < nativeUnits; index++) {
                if (types.get(index).getImplementsClause().isEmpty() && types.get(index).getKind() == Tree.Kind.CLASS && !columnar(types.get(index))) requireConstants(units.get(index), types.get(index), trees);
            }
            var emitter = new Lowering(trees, unit, new LinkedHashMap<>(), new LinkedHashMap<>(),
                    new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), packaged ? new JavaMethodCalls() : null, new NativeApi(jars, optional), new TextJoins(), new HashSet<>(), new ConstantTables(), new NullFlow(), new LinkedHashMap<>(), new JavaShared());
            for (int index = 0; index < nativeUnits; index++) {
                for (var method : methods.get(index)) {
                    if (!method.getName().toString().startsWith(JavaIdioms.KINDS)) continue;
                    for (var parameter : method.getParameters()) emitter.shared().family(emitter.in(units.get(index)).typeOf(parameter.getType()).toString(), method.getName().toString().substring(JavaIdioms.KINDS.length()));
                }
            }
            for (int index = 0; index < nativeUnits; index++) emitter.shared().scan(types.get(index), emitter.in(units.get(index))::element, emitter.in(units.get(index))::typeOf);
            emitter.tables().maker(field -> {
                var path = trees.getPath(field);
                if (path == null || !ConstantTables.field(path.getLeaf()) || !(field.asType() instanceof ArrayType array)) return null;
                var owner = emitter.in(path.getCompilationUnit());
                var creation = (NewArrayTree) ((VariableTree) path.getLeaf()).getInitializer();
                var element = owner.elementType(array.getComponentType());
                if (element == null) throw owner.unsupported(path.getLeaf(), "a constant array of native code has primitives, or rows of them");
                return emitter.tables().make(creation, element, (value, type) -> PrimitiveSemantics.convert(owner.scalar(value, Map.of(), new ArrayList<>()), type), owner::unsupported);
            });
            for (int index = 0; index < nativeUnits; index++) {
                var file = rustFiles.get(sources.get(index));
                if (file == null) continue;
                if (!file.packageName.equals(java.util.Objects.toString(unit.getPackageName(), ""))) {
                    throw new UnsupportedJava(file.path + ": a Rust file belongs beside the primary native source, in the same package");
                }
                for (var method : methods.get(index)) {
                    if (method.getReturnType() == null || method.getName().contentEquals(RustFile.COPIES)) continue;
                    emitter.files().put(emitter.in(units.get(index)).element(method), file.function(method.getName().toString()));
                }
            }
            if (everyClass) {
                // Bindings and files are found by the simple name of their class.
                var simple = new HashSet<String>();
                for (int index = 0; index < nativeUnits; index++) {
                    if (!simple.add(types.get(index).getSimpleName().toString())) {
                        throw emitter.in(units.get(index)).unsupported(types.get(index), "two native classes have the name " + types.get(index).getSimpleName() + ": the packages of one build do not tell them apart");
                    }
                }
            }
            emitter.nulls().sources(() -> {
                var all = new ArrayList<NullFlow.Source>();
                for (int index = 0; index < nativeUnits; index++) {
                    var owner = emitter.in(units.get(index));
                    for (var method : methods.get(index)) {
                        if (method.getBody() == null || !(owner.element(method) instanceof ExecutableElement symbol) || annotated(symbol, JVM)) continue;
                        // Java has no objects of the plain classes of native code.
                        boolean own = emitter.shared().object(symbol.getReturnType()) != null || symbol.getParameters().stream().anyMatch(parameter -> emitter.shared().object(parameter.asType()) != null);
                        boolean called = !own && !JavaIdioms.inside(symbol) && !symbol.getModifiers().contains(Modifier.PRIVATE) && (index == 0 || emitter.entries().contains(symbol)) || owner.ofObject(symbol) && !JavaIdioms.inside(symbol) && !symbol.getModifiers().contains(Modifier.PRIVATE);
                        all.add(new NullFlow.Source(method, symbol, owner::element, owner::typeOf, owner::givesNull, type -> owner.boxType(type) != null, called));
                    }
                }
                return all;
            });
            var unitEdits = new ArrayList<List<SourceEdit>>();
            // Every object class is known before the fields of any are read: a field may hold another object.
            for (int index = 0; index < nativeUnits; index++) {
                if (!object(types.get(index))) continue;
                emitter.in(units.get(index)).registerObject(types.get(index),
                        index == 0 ? "RjcObject" : "RjcObject" + index, index == 0 ? "" : types.get(index).getSimpleName().toString().replace('$', '_') + "_");
            }
            // Records are known before the fields of an object are read: a field may hold one.
            var recordDeclarations = new LinkedHashMap<Element, ClassTree>();
            for (int index = 1; index < nativeUnits; index++) {
                if (types.get(index).getKind() == Tree.Kind.RECORD) {
                    recordDeclarations.put(emitter.in(units.get(index)).element(types.get(index)), types.get(index));
                }
            }
            for (var declaration : recordDeclarations.keySet()) {
                if (!holdsShared(declaration, new HashSet<>())) emitter.resolveRecord(declaration, recordDeclarations, new HashSet<>());
            }
            var columnar = new ArrayList<List<SourceEdit>>();
            for (int index = 0; index < nativeUnits; index++) {
                columnar.add(columnar(types.get(index)) ? emitter.in(units.get(index)).declareColumnar(types.get(index), methods.get(index)) : List.of());
            }
            for (var declaration : recordDeclarations.keySet()) {
                if (holdsShared(declaration, new HashSet<>())) emitter.resolveBundle(declaration, recordDeclarations, new HashSet<>());
            }
            for (int index = 0; index < nativeUnits; index++) {
                unitEdits.add(new ArrayList<>(columnar.get(index)));
                if (!object(types.get(index))) continue;
                if (!java.util.Objects.toString(units.get(index).getPackageName()).equals(java.util.Objects.toString(unit.getPackageName()))) {
                    throw emitter.in(units.get(index)).unsupported(types.get(index),
                            "a native object class is in the package of the primary native source");
                }
                emitter.in(units.get(index)).declareObject(types.get(index), unitEdits.get(index));
            }
            for (int index = 0; index < nativeUnits; index++) {
                if (object(types.get(index))) emitter.in(units.get(index)).checkNesting(types.get(index));
            }
            for (int index = 0; index < nativeUnits; index++) {
                var owner = emitter.in(units.get(index));
                if (emitter.objects().values().stream().anyMatch(ObjectClass::columnar)) {
                    new ColumnarUses(owner::element, owner::typeOf, owner::columnar, type -> owner.record(type) != null, owner::unsupported).scan(types.get(index), null);
                }
            }
            boolean object = object(types.getFirst());
            var objectEdits = unitEdits.getFirst();
            var generated = new StringBuilder("// Generated by RJC's experimental Java-to-Rust backend.\n");
            if (packaged) {
                // The loader compares this with the runtime before it binds any method.
                generated.append("#[no_mangle]\npub extern \"C\" fn ").append(NativeSignature.ABI_VERSION_EXPORT)
                        .append("() -> i64 {\n    ").append(NativeSignature.ABI_VERSION).append("\n}\n");
                // The loader asks the baseline library before it loads the one built for x86-64-v3.
                generated.append("""
                        #[no_mangle]
                        pub extern "C" fn %s() -> i64 {
                            #[cfg(target_arch = "x86_64")]
                            if std::is_x86_feature_detected!("avx") && std::is_x86_feature_detected!("avx2")
                                && std::is_x86_feature_detected!("bmi1") && std::is_x86_feature_detected!("bmi2")
                                && std::is_x86_feature_detected!("f16c") && std::is_x86_feature_detected!("fma")
                                && std::is_x86_feature_detected!("lzcnt") && std::is_x86_feature_detected!("movbe")
                            {
                                return 3;
                            }
                            1
                        }
                        """.formatted(NativeSignature.CPU_LEVEL_EXPORT));
            }
            var bindings = new ArrayList<Binding>();
            var names = new HashSet<String>();
            var exports = new HashSet<ExecutableElement>();
            var pending = new ArrayList<ExecutableElement>();
            int dependency = 0;
            // Native is the default inside the scope. @Jvm is the only way to keep a method on the JVM.
            var jvmMethods = new LinkedHashMap<ExecutableElement, MethodTree>();
            var nativeMethods = new LinkedHashMap<ExecutableElement, MethodTree>();
            boolean mixed = false;
            for (var method : methods.getFirst()) {
                var symbol = (ExecutableElement) emitter.element(method);
                String name = method.getName().toString();
                boolean jvm = annotated(symbol, JVM);
                if (jvm && annotated(symbol, NATIVE_ONLY)) {
                    throw emitter.unsupported(method, "@Jvm and @NativeOnly cannot both apply to " + name);
                }
                if (jvm) {
                    jvmMethods.put(symbol, method);
                    mixed = true;
                } else if (symbol.getKind() != javax.lang.model.element.ElementKind.METHOD) {
                    if (object) {
                        // The constructor of a native object builds the Rust value.
                        if (!names.add("new")) throw emitter.unsupported(method, "a native object has one constructor");
                        emitter.rustNames().put(symbol, "rjc_new");
                        nativeMethods.put(symbol, method);
                        exports.add(symbol);
                        pending.add(symbol);
                    } else if (!emptyConstructor(method)) {
                        throw emitter.unsupported(method, "constructors with a body are not compiled to native code; mark it @Jvm");
                    }
                } else {
                    if (object && name.equals("close")) {
                        throw emitter.unsupported(method, "close() of a native object is generated: it frees the object");
                    }
                    if (!names.add(name)) throw emitter.unsupported(method, "overloaded kernel names");
                    emitter.rustNames().put(symbol, "rjc_" + name);
                    nativeMethods.put(symbol, method);
                    if (symbol.getModifiers().contains(Modifier.PUBLIC) || emitter.files().containsKey(symbol)) exports.add(symbol);
                    pending.add(symbol);
                }
            }
            for (int index = 0; index < units.size(); index++) {
                emitter.in(units.get(index)).requireNativeGuarantees(units.get(index), jvmMethods.keySet(), index >= nativeUnits);
            }
            for (int index = 1; index < nativeUnits; index++) {
                var helper = emitter.in(units.get(index));
                var type = types.get(index);
                boolean helperObject = object(type);
                boolean elements = columnar(type);
                var helperNames = new HashSet<String>();
                for (var method : methods.get(index)) {
                    var symbol = (ExecutableElement) helper.element(method);
                    if (annotated(symbol, JVM)) {
                        if (annotated(symbol, NATIVE_ONLY)) {
                            throw helper.unsupported(method, "@Jvm and @NativeOnly cannot both apply to " + method.getName());
                        }
                        jvmMethods.put(symbol, method);
                    } else if (elements && !symbol.getModifiers().contains(Modifier.STATIC)) {
                        // Native code calls the Rust function. JVM code has Java objects of the class, with their methods.
                        emitter.rustNames().put(symbol, "__rjc_helper_" + dependency++);
                        if (symbol.getKind() == ElementKind.METHOD && annotated(symbol, NATIVE_ONLY)) nativeMethods.put(symbol, method);
                        if (packaged) pending.add(symbol);
                    } else if (symbol.getKind() == javax.lang.model.element.ElementKind.METHOD) {
                        if (helperObject && method.getName().contentEquals("close")) {
                            throw helper.unsupported(method, "close() of a native object is generated: it frees the object");
                        }
                        if (helperObject && !helperNames.add(method.getName().toString())) {
                            throw helper.unsupported(method, "overloaded kernel names");
                        }
                        emitter.rustNames().put(symbol, "__rjc_helper_" + dependency++);
                        nativeMethods.put(symbol, method);
                        // JVM code calls the functions of a Rust file, and the public methods of a native object, in whichever source they are.
                        if (emitter.files().containsKey(symbol)) exports.add(symbol);
                        if (everyClass && !elements && !type.getSimpleName().contentEquals(JavaForms.FORMS) && !type.getSimpleName().toString().startsWith("Rjc_")
                                && symbol.getModifiers().containsAll(Set.of(Modifier.PUBLIC, Modifier.STATIC))) {
                            if (!helperObject && !helperNames.add(method.getName().toString())) throw helper.unsupported(method, "overloaded kernel names");
                            exports.add(symbol);
                            emitter.entries().add(symbol);
                        }
                        if (helperObject && symbol.getModifiers().contains(Modifier.PUBLIC)
                                && !symbol.getModifiers().contains(Modifier.STATIC)) exports.add(symbol);
                        if (packaged) pending.add(symbol);
                    } else if (helperObject) {
                        if (!helperNames.add("new")) throw helper.unsupported(method, "a native object has one constructor");
                        emitter.rustNames().put(symbol, "__rjc_helper_" + dependency++);
                        nativeMethods.put(symbol, method);
                        exports.add(symbol);
                        if (packaged) pending.add(symbol);
                    } else if (!emptyConstructor(method)) {
                        throw helper.unsupported(method, "constructors with a body are not compiled to native code; mark it @Jvm");
                    }
                }
                if (helperObject && !helperNames.contains("new")) {
                    throw helper.unsupported(type, "a native object needs a constructor: it creates the Rust value");
                }
            }
            for (var entry : emitter.records().entrySet()) {
                var record = entry.getValue();
                generated.append(RustRegionSource.record(record.layout()));
                // Debug as Rust derives it, which Fmt.debug of the record on the JVM prints too.
                generated.append(RustRegionSource.recordDebug(record.layout(), entry.getKey().getSimpleName().toString(),
                        record.components().stream().map(component -> component.getSimpleName().toString()).toList()));
            }
            if (object && !names.contains("new")) {
                throw emitter.unsupported(types.getFirst(), "a native object needs a constructor: it creates the Rust value");
            }
            for (var declared : emitter.objects().values()) generated.append(emitter.objectStruct(declared));
            emitter.texts().entries(exports);
            var kernels = new LinkedHashMap<ExecutableElement, Kernel>();
            boolean handles = false;
            var tracked = new HashSet<String>();
            for (int index = 0; index < nativeUnits; index++) {
                if (!CountedHandles.uses(units.get(index).getSourceFile().getCharContent(true))) continue;
                handles = true;
                CountedHandles.track(units.get(index), emitter.in(units.get(index))::element, tracked);
            }
            for (int index = 0; index < pending.size(); index++) {
                var symbol = pending.get(index);
                if (packaged && emitter.onJvm().contains(symbol)) continue;
                if (emitter.calls().putIfAbsent(symbol, new ArrayList<>()) != null) continue;
                var path = emitter.trees().getPath(symbol);
                var method = (MethodTree) path.getLeaf();
                var owner = emitter.in(path.getCompilationUnit());
                boolean entry = exports.contains(symbol);
                try {
                    if (handles) {
                        new CountedHandles(owner::element, owner::typeOf, owner::unsupported, type -> emitter.trees().getPath(type) != null, owner::reads, tracked)
                                .check(method, entry && symbol.getModifiers().contains(Modifier.STATIC));
                    }
                    var function = emitter.files().get(symbol);
                    kernels.put(symbol, function != null ? owner.fileMethod(method, symbol, function) : owner.method(method, packaged, entry));
                } catch (UnsupportedJava unsupported) {
                    // Native-designated code compiles to native code or the build fails. Nothing moves to the JVM silently.
                    throw new UnsupportedJava(unsupported.getMessage() + "\n  " + symbol.getEnclosingElement().getSimpleName()
                            + "." + symbol.getSimpleName() + " is native by default and could not be compiled to native code."
                            + "\n  Fix: use constructs the native compiler supports, or mark the method @" + JVM
                            + " to run it on the JVM explicitly.");
                } catch (InvalidIr invalid) {
                    throw new InvalidIr(owner.unsupported(method, "internal error: native lowering of "
                            + symbol.getSimpleName() + " built an invalid operation (" + invalid.getMessage()
                            + "); the frontend is missing a source check").getMessage(), invalid);
                }
                pending.addAll(emitter.calls().get(symbol));
            }
            emitter.verifySliceOrigins(kernels, packaged);
            var checked = emitter.checkedEffects(kernels, packaged);
            var checkedNames = checked.stream().map(emitter.rustNames()::get).collect(Collectors.toCollection(HashSet::new));
            for (var method : checked) {
                if (method.getKind() == javax.lang.model.element.ElementKind.CONSTRUCTOR) checkedNames.add(emitter.rustNames().get(method) + "_make");
            }
            if (!emitter.objects().isEmpty() || !checked.isEmpty() || !emitter.recursive().isEmpty() || kernels.values().stream().anyMatch(kernel -> kernel.owned() != null || kernel.ownedFlow())) {
                generated.append(RustRegionSource.FAULTS);
            }
            var methodsInRust = new ArrayList<GuaranteeCheck.Method>();
            var callers = packaged ? emitter.onJvm().callers(emitter.calls()) : Set.<ExecutableElement>of();
            for (var caller : callers) {
                if (!annotated(caller, NATIVE_ONLY)) continue;
                var path = emitter.trees().getPath(caller);
                throw emitter.in(path.getCompilationUnit()).unsupported(path.getLeaf(), "@NativeOnly method " + caller.getSimpleName() + " calls a @Jvm method, itself or through another method");
            }
            for (var kernel : kernels.values()) {
                if (!CountedHandles.tries(kernel.method())) continue;
                if (callers.contains(kernel.symbol()) || emitter.others().calls()) {
                    throw kernel.owner().unsupported(kernel.method(), kernel.symbol().getSimpleName() + " has a try, and its code reaches a @Jvm method or native code of another JAR: only the JVM knows"
                            + " the class of their exceptions. Put the try into a @Jvm method, or that call outside of the method with the try");
                }
            }
            var recursive = emitter.recursive();
            var unwinding = emitter.unwinding();
            if (!recursive.isEmpty() && (!packaged || emitter.onJvm().isEmpty())) generated.append('\n').append(RustSources.text("stack"));
            for (var kernel : kernels.values()) {
                int start = generated.length();
                int bound = bindings.size();
                kernel.owner().emitMethod(generated, kernel, checkedNames, packaged, bindings, !recursive.contains(kernel.symbol()) ? "" : checked.contains(kernel.symbol()) ? "    __rjc_deeper()?;\n" : "    __rjc_deeper_or_unwind();\n",
                        unwinding.contains(kernel.symbol()));
                if (callers.contains(kernel.symbol())) {
                    for (int index = bound; index < bindings.size(); index++) {
                        if (bindings.get(index).role().equals("new") && !kernel.symbol().getParameters().stream().allMatch(parameter -> parameter.asType().getKind().isPrimitive()
                                || parameter.asType().toString().equals("java.lang.String"))) {
                            throw kernel.owner().unsupported(kernel.method(), "a constructor that calls a @Jvm method takes primitives and Strings only");
                        }
                        bindings.set(index, bindings.get(index).callingJava());
                    }
                }
                if (bindings.size() > bound && (emitter.entries().contains(kernel.symbol()) || kernel.symbol().getEnclosingElement().equals(emitter.element(types.getFirst()))) && kernel.symbol().getEnclosingElement().getModifiers().contains(Modifier.PUBLIC)
                        && kernel.symbol().getModifiers().containsAll(Set.of(Modifier.PUBLIC, Modifier.STATIC))) {
                    emitter.others().offer(((TypeElement) kernel.symbol().getEnclosingElement()).getQualifiedName().toString(), kernel.symbol().getSimpleName().toString(), bindings.getLast(), emitter.crossing(kernel));
                }
                methodsInRust.add(kernel.owner().guaranteed(kernel, generated.substring(start), emitter.calls().get(kernel.symbol()),
                        checkedNames.contains(emitter.rustNames().get(kernel.symbol())) || unwinding.contains(kernel.symbol())));
            }
            // Wrappers for the Rust library functions the kernels call, in table order. The names
            // called are collected in one pass: a search of the whole text for each of the thousands
            // of table entries took most of the packaging time of a large source.
            var called = calledNames(generated, 0);
            // A wrapper may call another one, before or after it in the table, so the table is read
            // again until a pass adds none.
            var written = new HashSet<RustIntrinsic>();
            for (int before = -1; before < written.size(); ) {
                before = written.size();
                for (var intrinsic : RustIntrinsic.values()) {
                    if (called.contains(intrinsic.rustName) && written.add(intrinsic)) {
                        int start = generated.length();
                        generated.append(intrinsic.rustSource);
                        called.addAll(calledNames(generated, start));
                    }
                }
            }
            // The maps' hasher is a type that a local may name without a call.
            // Without a FastState it is Rust's own: a choice for each hash makes those maps slower.
            boolean fast = generated.indexOf("RjcFastState") >= 0;
            if (fast || generated.indexOf("RjcHash") >= 0) {
                for (var intrinsic : RustIntrinsic.values()) {
                    if (intrinsic.javaName.equals(fast ? "<state>" : "<plain>")) generated.append(intrinsic.rustSource);
                }
            }
            JavaLibrary.write(generated, called);
            FormatTexts.write(generated, called);
            TextJoins.write(generated, called);
            emitter.tables().write(generated);
            if (generated.indexOf("RjcText,") >= 0) generated.append(RustSources.text("record_text"));
            JavaTexts.write(generated);
            if (generated.indexOf("trait RjcJoined") >= 0) {
                if (generated.indexOf("struct RjcText(") >= 0) generated.append(RustSources.text("record_text_join"));
                for (var entry : emitter.records().entrySet()) {
                    if (entry.getValue().columnar()) continue;
                    String name = entry.getKey().getSimpleName().toString();
                    String kinds = kinds(emitter.trees(), entry.getKey());
                    if (kinds != null) {
                        if (!kinds.contains("*")) generated.append(RustRegionSource.kindJoin(entry.getValue().layout(), kinds));
                        continue;
                    }
                    generated.append(RustRegionSource.recordJoin(entry.getValue().layout(), OpenTypes.said(name.substring(name.lastIndexOf('$') + 1)),
                            entry.getValue().components().stream().map(component -> component.getSimpleName().toString()).toList()));
                }
            }
            emitter.shared().structs(generated, name -> {
                var method = nativeMethods.keySet().stream().filter(one -> one.getSimpleName().contentEquals(name)).findFirst().orElse(null);
                if (method == null) return null;
                String call = emitter.rustNames().get(method) + "(one.clone()" + (method.getParameters().size() > 1 ? emitter.nulls().contains(method.getParameters().getLast()) ? ", Some(other.clone())" : ", other.clone()" : "") + ")";
                if (checkedNames.contains(emitter.rustNames().get(method))) call = "__rjc_raise(" + call + ")";
                return name.startsWith("rjcOrder") ? call + ".cmp(&0)" : call;
            });
            if (generated.indexOf("__rjc_cross_") >= 0) {
                generated.append(RustSources.text("java_cross"));
                if (generated.indexOf("struct RjcText(") >= 0) generated.append(RustSources.text("java_cross_text"));
                emitter.records().values().stream().filter(record -> !record.columnar() && crosses(record.layout())).forEach(record -> generated.append(RustRegionSource.recordCross(record.layout())));
            }
            if (generated.indexOf("enum JavaFault") < 0 && java.util.regex.Pattern.compile("\\bRjc(Hold|Ref|Monitor)\\b").matcher(generated).find()) generated.append(RustRegionSource.FAULTS);
            JavaCollections.write(generated, emitter.records().values().stream().filter(record -> !record.columnar())
                    .map(record -> {
                        var compare = emitter.order(record.layout());
                        if (compare == null) return JavaCollections.item(record.layout(), null);
                        String call = emitter.rustNames().get(compare) + "(self.clone(), " + (emitter.nulls().contains(compare.getParameters().getLast()) ? "Some(other.clone())" : "other.clone()") + ")";
                        return JavaCollections.item(record.layout(), checkedNames.contains(emitter.rustNames().get(compare)) ? "__rjc_raise(" + call + ")" : call);
                    }).toList());
            Lending.apply(generated);
            SharedSlices.write(generated, called);
            for (var columns : emitter.columnLayouts().values()) columns.write(generated, called);
            Counting.write(generated);
            // JVM code may enter native code only through a generated binding. A call to any other
            // native method would run its authored body on the JVM, so it is an error.
            var bound = new HashSet<ExecutableElement>(packaged ? exports : nativeMethods.keySet());
            for (var entry : jvmMethods.entrySet()) {
                emitter.in(emitter.trees().getPath(entry.getKey()).getCompilationUnit())
                        .requireBoundNativeCalls(entry.getValue(), nativeMethods.keySet(), bound);
            }
            for (int index = nativeUnits; index < units.size(); index++) {
                emitter.in(units.get(index)).requireBoundNativeCalls(units.get(index), nativeMethods.keySet(), bound);
            }
            var nativeBodies = new LinkedHashMap<CompilationUnitTree, List<NativeBody>>();
            for (var entry : nativeMethods.entrySet()) {
                if (packaged && exports.contains(entry.getKey())) continue;
                var owner = emitter.trees().getPath(entry.getKey()).getCompilationUnit();
                var positions = emitter.trees().getSourcePositions();
                nativeBodies.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(new NativeBody(
                        entry.getValue().getName().toString(),
                        Math.toIntExact(positions.getStartPosition(owner, entry.getValue().getBody())),
                        Math.toIntExact(positions.getEndPosition(owner, entry.getValue().getBody()))));
            }
            var helperUnits = new ArrayList<HelperUnit>();
            for (int index = 1; index < nativeUnits; index++) {
                helperUnits.add(new HelperUnit(Path.of(units.get(index).getSourceFile().toUri()),
                        units.get(index).getSourceFile().getCharContent(false).toString(),
                        nativeBodies.getOrDefault(units.get(index), List.of()), unitEdits.get(index),
                        types.get(index).getSimpleName().toString()));
            }
            String packageName = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
            var type = types.getFirst();
            String className = type.getSimpleName().toString();
            String bindingName = "__RjcNative_" + className;
            if (mixed && unit.getImports().stream().anyMatch(imported -> imported.isStatic() && !policyImport(imported)
                    || imported.getQualifiedIdentifier().toString().endsWith("." + bindingName))) {
                throw emitter.unsupported(type, "static imports and imports of the generated binding name are unsupported in the primary source");
            }
            if (packaged && nativeMethods.isEmpty()) {
                throw emitter.unsupported(type, "the native source has no native method: @Jvm applies to every method of "
                        + className + ". Remove the source from the native scope or remove @Jvm from a method");
            }
            if (packaged && (bindings.isEmpty()
                    || !mixed && !unit.getImports().stream().allMatch(imported -> policyImport(imported) || emitter.others().has(imported.getQualifiedIdentifier().toString()))
                    || !asciiIdentifier(className)
                    || !packageName.isEmpty() && !java.util.Arrays.stream(packageName.split("\\.")).allMatch(RustKernelEmitter::asciiIdentifier))) {
                throw emitter.unsupported(type, "native JAR requires ASCII class and package names and public kernels; "
                        + "imports in the primary source require a @Jvm method that uses them");
            }
            if (generated.indexOf("__rjc_clear_upper();") >= 0) generated.append(RustRegionSource.CLEAR_UPPER);
            if (generated.indexOf("__rjc_find(") >= 0) generated.append(RustRegionSource.SEARCH);
            if (generated.indexOf("RjcFlow::") >= 0) generated.append(RustRegionSource.TRY).append(RustSources.faultText(generated));
            if (generated.indexOf("__rjc_view") >= 0) generated.append(RustRegionSource.VIEW);
            if (generated.indexOf("__rjc_array_") >= 0) generated.append(RustRegionSource.ARRAYS);
            if (generated.indexOf("__rjc_text_put(") >= 0 || generated.indexOf("__rjc_array_put(") >= 0
                    || generated.indexOf("__rjc_rows_put(") >= 0 || generated.indexOf("__rjc_items_put(") >= 0) generated.append(RustRegionSource.TEXT);
            if (packaged) generated.append(emitter.onJvm().rust()).append(emitter.others().rust());
            // Last: the user's names are not searched for the library functions that generated code calls.
            if (!rustFiles.isEmpty()) {
                var recordNames = new java.util.HashMap<String, String>();
                emitter.records().forEach((element, record) -> recordNames.put(element.getSimpleName().toString(), record.layout().name()));
                generated.append(RustFile.support(rustFiles.values()));
                for (var file : rustFiles.values()) generated.append(file.rust(recordNames));
            }
            if (generated.indexOf("enum JavaFault") < 0 && java.util.regex.Pattern.compile("\\bJavaFault\\b").matcher(generated).find()) generated.append(RustRegionSource.FAULTS);
            return new Translation(generated.toString(), unit.getSourceFile().getCharContent(false).toString(),
                    packageName, className, bindings.stream().sorted(java.util.Comparator.comparingInt(Binding::insertionOffset)).toList(),
                    nativeBodies.getOrDefault(unit, List.of()), helperUnits, objectEdits, methodsInRust,
                    java.util.stream.Stream.concat(emitter.layouts().values().stream(), emitter.columnLayouts().values().stream()
                            .map(ColumnLayout::accessors).filter(java.util.Objects::nonNull)).toList(), packaged ? emitter.onJvm().all() : List.of(), emitter.others());
        }
    }

    /**
     * {@code static final int N = 10;}: a constant of the class, which javac folds into every use (JLS 13.1), so native code has
     * no static storage for it. Its form is checked here; after attribution, that javac computed its value ({@link #requireConstants}).
     */
    private static boolean constantField(Tree member) {
        return ConstantTables.field(member) || member instanceof VariableTree field && field.getInitializer() != null
                && field.getModifiers().getFlags().containsAll(Set.of(Modifier.STATIC, Modifier.FINAL))
                && field.getModifiers().getAnnotations().isEmpty()
                && (field.getType() instanceof com.sun.source.tree.PrimitiveTypeTree || field.getType().toString().equals("String")
                        || field.getType().toString().equals("java.lang.String"));
    }

    /** Every static field of a native class has a compile-time constant value; any other would be shared state. */
    private static void requireConstants(CompilationUnitTree unit, ClassTree type, Trees trees) {
        for (var member : type.getMembers()) {
            if (!(member instanceof VariableTree field) || !field.getModifiers().getFlags().contains(Modifier.STATIC) || ConstantTables.field(member)) continue;
            if (!(trees.getElement(TreePaths.of(unit, field)) instanceof VariableElement variable) || variable.getConstantValue() == null) {
                throw new UnsupportedJava(unit.getSourceFile().getName() + ": the static field " + field.getName() + " of a native class needs a value that"
                        + " javac computes (a compile-time constant, JLS 15.29): native code has no static storage that it would change");
            }
        }
    }

    /** Whether kernelType found the class of a native object: the only class that implements something. */
    private static boolean object(ClassTree type) {
        return type.getKind() == Tree.Kind.CLASS && !type.getImplementsClause().isEmpty();
    }

    private static ClassTree kernelType(CompilationUnitTree unit, boolean allowRecord, boolean primary) {
        if (unit.getTypeDecls().size() != 1 || !(unit.getTypeDecls().getFirst() instanceof ClassTree type)
                || type.getExtendsClause() != null || !type.getTypeParameters().isEmpty()
                || !columnar(type) && !policyAnnotationsOnly(type.getModifiers())) {
            throw new UnsupportedJava(unit.getSourceFile().getName()
                    + ": native kernels require one class without fields, initializers, or inheritance");
        }
        if (columnar(type)) {
            if (!allowRecord || type.getKind() != Tree.Kind.CLASS || !type.getImplementsClause().isEmpty()
                    || !type.getModifiers().getFlags().contains(Modifier.FINAL)
                    || !type.getModifiers().getAnnotations().stream().map(annotation -> annotation.getAnnotationType().toString())
                            .allMatch(name -> Set.of("Columnar", COLUMNAR, "Jvm", "NativeOnly", "Guarantee", JVM, NATIVE_ONLY, GUARANTEE).contains(name))
                    || !type.getMembers().stream().allMatch(member -> member instanceof MethodTree || member instanceof VariableTree)) {
                throw new UnsupportedJava(unit.getSourceFile().getName() + ": a @Columnar class is a final class with fields and methods that"
                        + " implements nothing and is listed beside the primary native source, not as it");
            }
            return type;
        }
        // A native object: the primary class implements NativeObject and may have fields.
        boolean object = primary && type.getKind() == Tree.Kind.CLASS && type.getImplementsClause().size() == 1
                && Set.of("NativeObject", "dev.rjc.runtime.NativeObject").contains(type.getImplementsClause().getFirst().toString());
        // The interfaces of a record say nothing that native code reads (JavaForms has taken their methods out).
        if (!type.getImplementsClause().isEmpty() && !object && !(allowRecord && type.getKind() == Tree.Kind.RECORD)) {
            throw new UnsupportedJava(unit.getSourceFile().getName()
                    + ": a native class implements nothing, or dev.rjc.runtime.NativeObject alone when it is the primary source");
        }
        if (type.getKind() == Tree.Kind.CLASS && type.getMembers().stream()
                .allMatch(member -> member instanceof MethodTree || object && member instanceof VariableTree || !object && constantField(member))) {
            return type;
        }
        if (allowRecord && type.getKind() == Tree.Kind.RECORD && type.getMembers().stream()
                .allMatch(member -> member instanceof MethodTree method && method.getModifiers().getAnnotations().stream()
                        .anyMatch(annotation -> Set.of("Jvm", JVM).contains(annotation.getAnnotationType().toString())) || constantField(member) || member instanceof VariableTree component
                        && !component.getModifiers().getFlags().contains(Modifier.STATIC)
                        && component.getModifiers().getAnnotations().isEmpty())) {
            return type;
        }
        throw new UnsupportedJava(unit.getSourceFile().getName()
                + ": native kernels require a class without fields or initializers, or an enrolled record with only default members and @Jvm methods."
                + " A class with fields becomes a Rust struct when it implements dev.rjc.runtime.NativeObject");
    }

    private static boolean columnar(ClassTree type) {
        return type.getModifiers().getAnnotations().stream().anyMatch(annotation -> Set.of("Columnar", COLUMNAR).contains(annotation.getAnnotationType().toString()));
    }

    /** A native declaration may carry the annotations of the execution policy, and those of Java that only its compiler reads. */
    private static boolean policyAnnotationsOnly(com.sun.source.tree.ModifiersTree modifiers) {
        return modifiers.getAnnotations().stream().map(annotation -> annotation.getAnnotationType().toString())
                .allMatch(name -> Set.of("SuppressWarnings", "Deprecated", "Jvm", "NativeOnly", "Guarantee", "SameLength", JVM, NATIVE_ONLY, GUARANTEE, SAME_LENGTH).contains(name));
    }

    /** javac adds the implicit super() call to an empty constructor body. */
    private static boolean emptyConstructor(MethodTree constructor) {
        return constructor.getBody() == null || constructor.getBody().getStatements().stream().allMatch(statement ->
                statement instanceof com.sun.source.tree.ExpressionStatementTree call
                        && call.getExpression() instanceof MethodInvocationTree invocation
                        && invocation.getArguments().isEmpty()
                        && invocation.getMethodSelect().toString().equals("super"));
    }

    private static boolean policyImport(com.sun.source.tree.ImportTree imported) {
        // Policy annotations, the generated Rust library classes, which are packaged with every JAR, and what native code throws.
        String name = imported.getQualifiedIdentifier().toString();
        // The classes that JavaIdioms replaces, and those that only JVM code of the source uses.
        if (!imported.isStatic() && name.startsWith("java.")) return true;
        if (GUARANTEE_TYPES.contains(imported.isStatic() ? name.substring(0, name.lastIndexOf('.')) : name)) return true;
        if (imported.isStatic() && JavaLibrary.covers(name.substring(0, name.lastIndexOf('.')))) return true;
        return !imported.isStatic() && (Set.of(JVM, NATIVE_ONLY, COLUMNAR, SAME_LENGTH, SHARED_ARRAY, SHARED_VIEW, SHARED_COLUMNS, SHARED_COLUMNS_VIEW, SHARED_IDS, "dev.rjc.runtime.NativeObject").contains(name)
                || RustIntrinsic.OWNERS.contains(name) || RustIntrinsic.TYPES.containsKey(name) || JavaCollections.imported(name) || JavaTexts.imported(name)
                || java.util.Arrays.stream(dev.rjc.runtime.bridge.Thrown.values()).anyMatch(thrown -> thrown.type().getName().equals(name)));
    }

    /** Whether a method returns a java.lang.String: an entry of native code may, and returns its UTF-8. */
    private static boolean textResult(ExecutableElement symbol) {
        return symbol.getReturnType() instanceof javax.lang.model.type.DeclaredType declared
                && declared.asElement() instanceof javax.lang.model.element.TypeElement type
                && type.getQualifiedName().contentEquals("java.lang.String");
    }

    /** Whether the value a method returns waits in the thread's slot for Java: a String or an array of primitives. */
    /** Refuses a second name for a library value that a method received to change it. One that is only read (&T) may have several. */
    static void requireOwnName(Expr value, Type wanted, Tree at, java.util.function.BiFunction<Tree, String, ? extends IllegalArgumentException> diagnostic) {
        if (wanted instanceof RustValue owned && owned.owned() && value.type() instanceof RustValue held && held.access() == RustValue.Access.REBORROW
                && held.rust().equals("&mut " + owned.rust())) {
            throw diagnostic.apply(at, "a value that the method received has one name in native code: use the parameter itself");
        }
    }

    private static boolean asciiIdentifier(String name) {
        return name.matches("[A-Za-z_][A-Za-z_0-9]*");
    }

    static void requireValidJava(DiagnosticCollector<JavaFileObject> diagnostics, java.util.Collection<RustFile> rustFiles) {
        for (var diagnostic : diagnostics.getDiagnostics()) {
            if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                String file = diagnostic.getSource() == null ? "<javac>" : diagnostic.getSource().getName();
                String message = diagnostic.getMessage(Locale.ROOT);
                throw new UnsupportedJava(file + ":" + diagnostic.getLineNumber() + ": " + message
                        + rustFiles.stream().map(rust -> rust.missing(message)).collect(java.util.stream.Collectors.joining()));
            }
        }
    }

    /** What JavaForms wrote beside the record that stands for the values of a sealed interface; null for any other. */
    private static String kinds(Trees trees, Element record) {
        try {
            var path = trees.getPath(record);
            if (path == null) return null;
            var found = java.util.regex.Pattern.compile("/\\* rjc kinds " + java.util.regex.Pattern.quote(record.getSimpleName().toString()) + "=(.*?) \\*/").matcher(path.getCompilationUnit().getSourceFile().getCharContent(true));
            return found.find() ? found.group(1) : null;
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    /** Starts the name of the macro that copies a struct of a Columnar class field by field. */
    static final String COPY = "__rjc_copy_";

    /** Starts the name of the bundle that the columns of a record are. */
    private static final String COLUMNS_OF = "the columns of ";

    /** The layout whose fields are in these columns. */
    static ValueRecord columnElement(Bundle columns) {
        return new ValueRecord(columns.name().substring(COLUMNS_OF.length()), columns.fields().stream()
                .map(field -> field instanceof Bundle nested ? (Type) columnElement(nested) : ((Slice) field).element()).toList());
    }

    /** Columns that an expression reads, and the call of get that names the element. */
    private record ColumnAccess(Local columns, MethodInvocationTree get) {}

    /**
     * A record whose fields native code has in columns: the generated JVM class, null for a record that is only a
     * part of such a one, and the Rust functions that read and write a whole element.
     */
    private record ColumnLayout(SharedLayout accessors, ValueRecord layout, Bundle columns) {
        static String read(ValueRecord layout) { return "__rjc_columns_get_" + layout.name(); }

        static String write(ValueRecord layout) { return "__rjc_columns_set_" + layout.name(); }

        /** Both find every column's element before they use one, so an index out of range changes nothing. */
        void write(StringBuilder generated, Collection<String> called) {
            var leaves = Bundle.flat(List.of(new Local("column", columns)));
            String first = leaves.getFirst().name();
            if (called.contains(read(layout))) {
                generated.append("\n#[inline(always)]\nfn ").append(read(layout)).append("(").append(parameters(leaves, "&")).append("position: i32) -> Result<")
                        .append(layout.name()).append(", JavaFault> {\n    let length = ").append(first).append(".len() as i32;\n    Ok(")
                        .append(value(layout, "column")).append(")\n}\n");
            }
            if (called.contains(write(layout))) {
                generated.append("\n#[inline(always)]\nfn ").append(write(layout)).append("(").append(parameters(leaves, "&mut ")).append("position: i32, value: ")
                        .append(layout.name()).append(") -> Result<(), JavaFault> {\n    let length = ").append(first).append(".len() as i32;\n");
                for (var leaf : leaves) {
                    generated.append("    let ").append(leaf.name()).append(" = ").append(leaf.name())
                            .append(".get_mut(position as usize).ok_or(JavaFault::IndexOutOfBounds(position, length))?;\n");
                }
                writes(generated, layout, "column", "value");
                generated.append("    Ok(())\n}\n");
            }
        }

        private static String parameters(List<Local> leaves, String borrow) {
            return leaves.stream().map(leaf -> leaf.name() + ": " + borrow + "[" + RustRegionSource.type(((Slice) leaf.type()).element()) + "], ")
                    .collect(Collectors.joining());
        }

        private static String value(ValueRecord layout, String name) {
            var fields = new ArrayList<String>();
            for (int index = 0; index < layout.fields().size(); index++) {
                String column = name + "_" + index;
                fields.add("field" + index + ": " + (layout.fields().get(index) instanceof ValueRecord nested ? value(nested, column)
                        : "*" + column + ".get(position as usize).ok_or(JavaFault::IndexOutOfBounds(position, length))?"));
            }
            return layout.name() + " { " + String.join(", ", fields) + " }";
        }

        private static void writes(StringBuilder generated, ValueRecord layout, String name, String value) {
            for (int index = 0; index < layout.fields().size(); index++) {
                String column = name + "_" + index;
                String field = value + ".field" + index;
                if (layout.fields().get(index) instanceof ValueRecord nested) {
                    writes(generated, nested, column, field);
                } else {
                    generated.append("    *").append(column).append(" = ").append(field).append(";\n");
                }
            }
        }
    }

    /** matched: what stands for an expression that its statement evaluated before (JavaScalarControlFlow.matched). */
    record Lowering(Trees trees, CompilationUnitTree unit, Map<Element, List<ExecutableElement>> calls,
                            Map<Element, String> rustNames, Map<Element, NativeRecord> records,
                            Map<Element, ObjectClass> objects, Map<Element, SharedLayout> layouts, Map<Element, Bundle> bundles,
                            Map<Element, ColumnLayout> columnLayouts, Map<Tree, Expr> matched, Map<Element, RustFile.Function> files, JavaMethodCalls onJvm, NativeApi others, TextJoins texts, Set<Element> entries, ConstantTables tables, NullFlow nulls, Map<Element, Local> loops, JavaShared shared) {
        Lowering in(CompilationUnitTree source) {
            return new Lowering(trees, source, calls, rustNames, records, objects, layouts, bundles, columnLayouts, matched, files, onJvm, others, texts, entries, tables, nulls, loops, shared);
        }

        /**
         * The elements of a SharedArray parameter, as {@code &mut [T]}, or of a SharedView, as {@code &[T]}; null for another type, and
         * for an array of something other than a primitive or a record of the native scope.
         */
        private Slice sharedElements(TypeMirror mirror) {
            if (!(mirror instanceof DeclaredType declared) || !(declared.asElement() instanceof TypeElement type)
                    || !sharedClass(type) || trees.getPath(type) != null
                    || declared.getTypeArguments().size() != 1) return null;
            boolean writable = type.getQualifiedName().contentEquals(SHARED_ARRAY);
            if (valueType(declared.getTypeArguments().getFirst()) instanceof Primitive primitive) return new Slice(primitive, true, writable);
            var element = record(declared.getTypeArguments().getFirst());
            // Java reads an element with the constructor of the record, native code without it.
            if (element == null || element.layout().texts() || RecordConstructors.within(trees, declared.getTypeArguments().getFirst())) return null;
            var symbol = (TypeElement) ((DeclaredType) declared.getTypeArguments().getFirst()).asElement();
            layouts.computeIfAbsent(symbol, ignored -> sharedLayout(symbol, element));
            return new Slice(element.layout(), true, writable);
        }

        /** The type of a parameter that the binding carries as several values: a shared array or a record; else null. */
        private Type carriedType(TypeMirror mirror) {
            var shared = sharedElements(mirror);
            if (shared != null) return shared;
            return bundle(mirror) != null ? bundle(mirror) : record(mirror) != null ? record(mirror).layout() : null;
        }

        /** The most fields of columns: each takes four of the 255 slots that a Java method has for its arguments. */
        private static final int MAX_COLUMNS = 32;

        /**
         * The columns of a SharedColumns parameter: a slice for each field, and for a field that is a record the
         * columns of that one. They are Rust parameters of their own, as the parts of a record of shared arrays, so
         * rustc borrows each by itself. Null for another type.
         */
        private Bundle columns(TypeMirror mirror) {
            if (!sharedColumns(mirror) || ((DeclaredType) mirror).getTypeArguments().size() != 1) return null;
            var element = ((DeclaredType) mirror).getTypeArguments().getFirst();
            var representation = record(element);
            if (representation == null) return null;
            var columns = columns(representation, true);
            var symbol = ((DeclaredType) element).asElement();
            if (columnLayouts.get(symbol) == null || columnLayouts.get(symbol).accessors() == null) {
                int count = Bundle.flat(List.of(new Local("column", columns))).size();
                if (count > MAX_COLUMNS) throw new UnsupportedJava(symbol + " has " + count + " fields: shared columns have at most " + MAX_COLUMNS);
                columnLayouts.put(symbol, new ColumnLayout(columnLayout((TypeElement) symbol, representation), representation.layout(), columns));
            }
            return columnsView(mirror) ? columns(representation, false) : columns;
        }

        private Bundle columns(NativeRecord representation, boolean writable) {
            if (representation.layout().texts()) throw new InvalidIr("a record with a String has no columns");
            if (!representation.columnar() && RecordConstructors.within(trees, representation.components().getFirst().getEnclosingElement().asType())) {
                throw new InvalidIr("a record that writes its constructor has no columns");
            }
            var fields = new ArrayList<Type>();
            for (int index = 0; index < representation.components().size(); index++) {
                var component = representation.components().get(index).asType();
                var nested = record(component);
                fields.add(nested != null ? columns(nested, writable) : new Slice(representation.layout().fields().get(index), true, writable));
                // Native code may read the nested record alone.
                if (nested != null) {
                    columnLayouts.putIfAbsent(((DeclaredType) component).asElement(), new ColumnLayout(null, nested.layout(), columns(nested, true)));
                }
            }
            return new Bundle(COLUMNS_OF + representation.layout().name(), fields);
        }

        /** The generated JVM side of shared columns: as {@link #sharedLayout}, with each field at its row of its column. */
        private SharedLayout columnLayout(TypeElement type, NativeRecord representation) {
            String name = type.getSimpleName() + "__RjcColumns";
            String qualified = type.getQualifiedName().toString();
            String packageName = qualified.contains(".") ? qualified.substring(0, qualified.lastIndexOf('.')) : "";
            var writes = new StringBuilder();
            var leaves = new ArrayList<Primitive>();
            String read = columnFields(qualified, "value", representation, leaves, writes);
            var starts = new StringBuilder();
            var moves = new StringBuilder();
            var copies = new StringBuilder();
            int bytes = 0;
            for (int index = 0; index < leaves.size(); index++) {
                starts.append("  private final int c").append(index).append(" = column(").append(index).append(", ").append(bytes).append(");\n");
                copies.append("    copyColumn(larger, ").append(index).append(", ").append(bytes).append(", ").append(size(leaves.get(index))).append(", count);\n");
                bytes += size(leaves.get(index));
                String kind = leaves.get(index) == Primitive.BOOL ? "" : accessor(leaves.get(index));
                moves.append("    for (int i = 0; i < count; i++) memory.put").append(kind).append("(c").append(index).append(" + to[i] * ").append(size(leaves.get(index)))
                        .append(", memory.get").append(kind).append("(c").append(index).append(" + from[i] * ").append(size(leaves.get(index))).append("));\n");
            }
            return new SharedLayout(name, (packageName.isEmpty() ? "" : "package " + packageName + ";\n") + """
                    /** Generated by RJC: the fields of %1$s in columns shared with native code. */
                    public final class %2$s extends %3$s<%1$s> {
                    %7$s  public %2$s(int length) { super(%1$s.class, length, %4$d, %8$d); }
                      private %2$s(%3$s<%1$s> whole, int start, int length) { super(whole, start, length); }
                      @Override protected %3$s<%1$s> part(int start, int length) { return new %2$s(this, start, length); }
                      @Override public %1$s get(int index) {
                        int row = row(index);
                        %1$s value = %5$s;
                        keep();
                        return value;
                      }
                      @Override public void set(int index, %1$s value) {
                        int row = row(index);
                        java.util.Objects.requireNonNull(value, "element");
                    %6$s    keep();
                      }
                      @Override protected void move(int[] from, int[] to, int count) {
                        if (count > 0) row(0);
                    %9$s    keep();
                      }
                      @Override protected void copyTo(%3$s<%1$s> larger, int count) {
                    %10$s  }
                    }
                    """.formatted(qualified, name, SHARED_ARRAY, bytes, read, writes, starts, leaves.size(), moves, copies));
        }

        /** The expression that reads an element of columns; adds its fields to leaves and the statements that write one to writes. */
        private String columnFields(String type, String value, NativeRecord representation, List<Primitive> leaves, StringBuilder writes) {
            var reads = new ArrayList<String>();
            for (int index = 0; index < representation.components().size(); index++) {
                var component = representation.components().get(index);
                String field = value + "." + representation.read(index);
                var nested = record(component.asType());
                if (nested != null) {
                    reads.add(columnFields(component.asType().toString(), field, nested, leaves, writes));
                    continue;
                }
                var primitive = (Primitive) representation.layout().fields().get(index);
                String at = "(c" + leaves.size() + " + row * " + size(primitive);
                reads.add("memory.get" + (primitive == Primitive.BOOL ? at + ") != 0" : accessor(primitive) + at + ")"));
                writes.append("    memory.put").append(accessor(primitive)).append(at).append(", ")
                        .append(primitive == Primitive.BOOL ? "(byte) (" + field + " ? 1 : 0)" : field).append(");\n");
                leaves.add(primitive);
            }
            return representation.made(type) + String.join(", ", reads) + ")";
        }

        /** The columns behind {@code columns.get(index)} and accessors after it, with the call of get; null for any other expression. */
        private ColumnAccess columnAccess(ExpressionTree expression, Map<Element, Local> names) {
            while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
            if (!(expression instanceof MethodInvocationTree call) || !(call.getMethodSelect() instanceof MemberSelectTree select)) return null;
            if (element(select.getExpression()) instanceof TypeElement) return null;
            if (sharedColumns(typeOf(select.getExpression()))) {
                if (!select.getIdentifier().contentEquals("get")) return null;
                var columns = sharedLocal(select.getExpression(), names);
                if (columns == null) throw unsupported(call, "shared columns are used through the parameter that received them");
                return new ColumnAccess(columns, call);
            }
            var representation = call.getArguments().isEmpty() ? record(typeOf(select.getExpression())) : null;
            var holder = representation == null ? null : columnAccess(select.getExpression(), names);
            if (holder == null) return null;
            for (int index = 0; index < representation.components().size(); index++) {
                if (representation.accessor(index, element(call))) {
                    return new ColumnAccess(Bundle.part(holder.columns(), index), holder.get());
                }
            }
            return null;
        }

        private Expr columnIndex(MethodInvocationTree call, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            return PrimitiveSemantics.convert(scalar(call.getArguments().getFirst(), names, callees), Primitive.I32);
        }

        /** A call of the generated function that reads or writes a whole element: the columns, the index and, to write, the value. */
        private Expr columnCall(String name, Local columns, Expr index, Expr value, Type result) {
            var arguments = new ArrayList<Expr>();
            for (var column : Bundle.flat(List.of(columns))) arguments.add(new Read(column));
            arguments.add(index);
            if (value != null) arguments.add(value);
            return new StaticCall(name, new Signature(result, arguments.stream().map(Expr::type).toList()), arguments, true, StaticCall.Moves.NONE);
        }

        /** Whether the type is a Columnar class of the native scope. */
        private boolean columnar(TypeMirror type) {
            return type instanceof DeclaredType declared && objects.get(declared.asElement()) != null && objects.get(declared.asElement()).columnar();
        }

        /** An object of a Columnar class that becomes an element: the local that holds it, a new one, or a copy of another element. */
        private Expr columnarValue(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
            return expression instanceof IdentifierTree && names.get(element(expression)) != null ? new Read(names.get(element(expression)))
                    : scalar(expression, names, callees);
        }

        /** length and set of shared columns; get of a whole element is a record value, and get of one field a place. */
        private Expr columnMethod(MethodInvocationTree call, MemberSelectTree select, Map<Element, Local> names,
                                  Collection<ExecutableElement> callees) {
            var columns = sharedLocal(select.getExpression(), names);
            if (columns != null && select.getIdentifier().contentEquals("length")) {
                return new ArrayLength(Bundle.flat(List.of(columns)).getFirst());
            }
            if (columns != null && select.getIdentifier().contentEquals("set")) {
                var representation = record(((DeclaredType) typeOf(select.getExpression())).getTypeArguments().getFirst());
                // Java evaluates the index and the value and then checks the index.
                return columnCall(ColumnLayout.write(representation.layout()), columns, columnIndex(call, names, callees),
                        representation.columnar() ? JavaScalarControlFlow.element(columnarValue(call.getArguments().get(1), names, callees), representation.layout())
                                : recordValue(call.getArguments().get(1), representation, names, callees), UNIT);
            }
            throw unsupported(call, "native code uses shared columns through their parameter, with get, length and the statement set");
        }

        /**
         * Rust that gives all columns of a parameter the length of its first one, which they have: LLVM then
         * needs one check for an index, not one for each column, and can use vector instructions. Only for a function
         * that may fail, so that another one gets no failing path.
         */
        private String columnLengths(ExecutableElement symbol, boolean fallible) {
            var code = new StringBuilder();
            for (int index = 0; fallible && index < symbol.getParameters().size(); index++) {
                var mirror = symbol.getParameters().get(index).asType();
                if (bundle(mirror) != null) columnLengths(new Local("arg" + index, bundle(mirror)), mirror, code);
            }
            return code.toString();
        }

        private void columnLengths(Local parameter, TypeMirror mirror, StringBuilder code) {
            if (!(parameter.type() instanceof Bundle)) return;
            if (!sharedColumns(mirror)) {
                var components = ((TypeElement) ((DeclaredType) mirror).asElement()).getRecordComponents();
                for (int index = 0; index < components.size(); index++) columnLengths(Bundle.part(parameter, index), components.get(index).asType(), code);
                return;
            }
            var columns = Bundle.flat(List.of(parameter));
            for (var column : columns.subList(1, columns.size())) {
                code.append("    let Some(").append(column.name()).append(") = ").append(column.name()).append(((Slice) column.type()).mutable() ? ".get_mut(.." : ".get(..")
                        .append(columns.getFirst().name()).append(".len()) else { return Err(JavaFault::IndexOutOfBounds(0, 0)) };\n");
            }
        }

        /**
         * The comparison {@code @SameLength} asks for, at the start of the function, so that every caller passes it: from the
         * JVM and from other native methods. After it LLVM knows that an index below the first length is below the others.
         */
        private String sameLengths(MethodTree method, ExecutableElement symbol, List<Local> parameters) {
            var names = sameLength(symbol);
            if (names.isEmpty()) return "";
            if (names.size() < 2 || new HashSet<>(names).size() != names.size()) {
                throw unsupported(method, "@SameLength names at least two different parameters");
            }
            var slices = new ArrayList<String>();
            for (String name : names) {
                int index = -1;
                for (int at = 0; at < symbol.getParameters().size(); at++) {
                    if (symbol.getParameters().get(at).getSimpleName().contentEquals(name)) index = at;
                }
                final String rust = "arg" + index;
                var parameter = parameters.stream().filter(local -> local.name().equals(rust)).findFirst().orElse(null);
                var slice = parameter == null ? null : RustRegionSource.SliceParameter.of(parameter.type());
                if (index < 0 || slice == null || slice.text()) {
                    throw unsupported(method, "@SameLength names " + name + ", which is not a slice parameter of " + symbol.getSimpleName()
                            + " (such as SliceI32 or SliceMutF64)");
                }
                slices.add(rust);
            }
            var code = new StringBuilder();
            String shown = String.join(", ", names).replace("\\", "\\\\").replace("\"", "\\\"");
            for (String other : slices.subList(1, slices.size())) {
                code.append("    if ").append(other).append(".len() != ").append(slices.getFirst()).append(".len() {\n        __rjc_same_length(\"")
                        .append(shown).append("\", ").append(slices.getFirst()).append(".len(), ").append(other).append(".len());\n    }\n");
            }
            return code.toString();
        }

        /** The parameter names of {@code @SameLength} on the method, or none. */
        private static List<String> sameLength(ExecutableElement symbol) {
            for (var mirror : symbol.getAnnotationMirrors()) {
                if (!((TypeElement) mirror.getAnnotationType().asElement()).getQualifiedName().contentEquals(SAME_LENGTH)) continue;
                for (var entry : mirror.getElementValues().entrySet()) {
                    return ((List<?>) entry.getValue().getValue()).stream()
                            .map(item -> (String) ((javax.lang.model.element.AnnotationValue) item).getValue()).toList();
                }
            }
            return List.of();
        }

        /** Puts the statements at the start of the body of a generated function. */
        private static String withPrologue(String function, String declaration, String statements) {
            if (statements.isEmpty()) return function;
            String start = declaration + " {\n";
            if (!function.startsWith(start)) throw new InvalidIr("a generated function starts with its declaration");
            return start + statements + function.substring(start.length());
        }

        /** Adds what the binding passes for one value of an entry method: a shared array is its address and its length. */
        private void carry(String value, TypeMirror mirror, List<String> passed, List<Type> carried, List<String> types) {
            var shared = sharedElements(mirror);
            if (shared != null) {
                passed.add((shared.mutable() ? NativeJarPackager.LEND : NativeJarPackager.READ) + value + ", " + ((DeclaredType) mirror).getTypeArguments().getFirst() + ".class, "
                        + size(shared.element()) + ")");
                passed.add(value + ".length()");
                carried.addAll(List.of(Primitive.I64, Primitive.I64));
                types.addAll(List.of("long", "long"));
            } else if (columns(mirror) != null) {
                // Each column crosses as a shared array of its own.
                var element = ((DeclaredType) mirror).getTypeArguments().getFirst();
                var sizes = Bundle.flat(List.of(new Local("column", columns(mirror)))).stream().map(leaf -> size(((Slice) leaf.type()).element())).toList();
                boolean view = columnsView(mirror);
                int before = 0;
                for (int index = 0; index < sizes.size(); index++) {
                    passed.add(index == 0 ? (view ? NativeJarPackager.READ + SHARED_COLUMNS_VIEW + ".rows(" + value + ")" : NativeJarPackager.LEND_COLUMNS + value)
                                    + ", " + element + ".class, "
                                    + sizes.stream().mapToInt(Integer::intValue).sum() + ", " + sizes.getFirst() + ")"
                            : (view ? SHARED_COLUMNS_VIEW : SHARED_COLUMNS) + ".column(" + value + ", " + index + ", " + before + ", " + sizes.get(index) + ")");
                    passed.add(value + ".length()");
                    carried.addAll(List.of(Primitive.I64, Primitive.I64));
                    types.addAll(List.of("long", "long"));
                    before += sizes.get(index);
                }
            } else if (sharedIds(mirror)) {
                for (String table : List.of("slots", "keys")) {
                    String view = SHARED_IDS + "." + table + "(" + value + ")";
                    passed.add(NativeJarPackager.READ + view + ", java.lang.Long.class, 8)");
                    passed.add(view + ".length()");
                    carried.addAll(List.of(Primitive.I64, Primitive.I64));
                    types.addAll(List.of("long", "long"));
                }
            } else if (carriedType(mirror) != null) {
                for (var component : ((TypeElement) ((DeclaredType) mirror).asElement()).getRecordComponents()) {
                    carry(value + "." + component.getSimpleName() + "()", component.asType(), passed, carried, types);
                }
            } else {
                passed.add(value);
                carried.add(valueType(mirror));
                types.add(mirror.toString());
            }
        }

        /** The JVM side of the layout: the offsets that the Rust struct asserts, with an accessor per field. */
        private SharedLayout sharedLayout(TypeElement type, NativeRecord representation) {
            String name = type.getSimpleName() + dev.rjc.runtime.bridge.SharedArray.LAYOUT_SUFFIX;
            String qualified = type.getQualifiedName().toString();
            String packageName = qualified.contains(".") ? qualified.substring(0, qualified.lastIndexOf('.')) : "";
            var writes = new StringBuilder();
            sharedWrites(writes, "value", representation, 0);
            return new SharedLayout(name, (packageName.isEmpty() ? "" : "package " + packageName + ";\n") + """
                    /** Generated by RJC: %1$s in memory shared with native code. */
                    public final class %2$s extends %3$s<%1$s> {
                      public %2$s(int length) { super(%1$s.class, length, %4$d); }
                      private %2$s(%3$s<%1$s> whole, int start, int length) { super(whole, start, length); }
                      @Override protected %3$s<%1$s> part(int start, int length) { return new %2$s(this, start, length); }
                      @Override public %1$s get(int index) {
                        int at = offset(index);
                        %1$s value = %5$s;
                        keep();
                        return value;
                      }
                      @Override public void set(int index, %1$s value) {
                        int at = offset(index);
                        java.util.Objects.requireNonNull(value, "element");
                    %6$s    keep();
                      }
                    }
                    """.formatted(qualified, name, SHARED_ARRAY, representation.layout().bytes(), sharedRead(qualified, representation, 0), writes));
        }

        private String sharedRead(String type, NativeRecord representation, int start) {
            var fields = new ArrayList<String>();
            for (int index = 0; index < representation.components().size(); index++) {
                int offset = start + NativeIr.offset(representation.layout(), index);
                var component = representation.components().get(index).asType();
                var nested = record(component);
                fields.add(nested != null ? sharedRead(component.toString(), nested, offset)
                        : representation.layout().fields().get(index) == Primitive.BOOL ? "memory.get(at + " + offset + ") != 0"
                        : "memory.get" + accessor((Primitive) representation.layout().fields().get(index)) + "(at + " + offset + ")");
            }
            return representation.made(type) + String.join(", ", fields) + ")";
        }

        private void sharedWrites(StringBuilder code, String value, NativeRecord representation, int start) {
            for (int index = 0; index < representation.components().size(); index++) {
                int offset = start + NativeIr.offset(representation.layout(), index);
                String field = value + "." + representation.read(index);
                var nested = record(representation.components().get(index).asType());
                if (nested != null) {
                    sharedWrites(code, field, nested, offset);
                } else {
                    var primitive = (Primitive) representation.layout().fields().get(index);
                    code.append("    memory.put").append(primitive == Primitive.BOOL ? "" : accessor(primitive)).append("(at + ").append(offset)
                            .append(", ").append(primitive == Primitive.BOOL ? "(byte) (" + field + " ? 1 : 0)" : field).append(");\n");
                }
            }
        }

        /** The part of ByteBuffer's getLong, putLong and so on that names the type; empty for a byte. */
        private static String accessor(Primitive type) {
            return switch (type) {
                case I8, BOOL -> "";
                case I16 -> "Short";
                case U16 -> "Char";
                case I32 -> "Int";
                case I64 -> "Long";
                case F32 -> "Float";
                case F64 -> "Double";
            };
        }

        private Bundle bundle(TypeMirror type) {
            if (sharedColumns(type)) return columns(type);
            if (sharedIds(type)) return IDS;
            return type instanceof DeclaredType declared ? bundles.get(declared.asElement()) : null;
        }

        private Bundle resolveBundle(Element element, Map<Element, ClassTree> declarations, Set<Element> active) {
            var resolved = bundles.get(element);
            if (resolved != null) return resolved;
            var tree = declarations.get(element);
            var owner = in(trees.getPath(element).getCompilationUnit());
            if (!active.add(element)) throw owner.unsupported(tree, "a record cannot hold shared arrays through itself");
            var fields = new ArrayList<Type>();
            for (var component : ((TypeElement) element).getRecordComponents()) {
                var mirror = component.asType();
                Type type = sharedIds(mirror) ? IDS : sharedColumns(mirror) ? owner.columns(mirror) : sharedArray(mirror) ? owner.sharedElements(mirror)
                        : mirror instanceof DeclaredType nested && declarations.containsKey(nested.asElement())
                                && holdsShared(nested.asElement(), new HashSet<>())
                        ? resolveBundle(nested.asElement(), declarations, active) : inlineType(mirror);
                if (type == null) {
                    throw owner.unsupported(tree, "a record that holds shared arrays has components that are primitives, records of the"
                            + " native scope, or a SharedArray of these; " + component.getSimpleName() + " is not");
                }
                fields.add(type);
            }
            var bundle = new Bundle(element.getSimpleName().toString(), fields);
            bundles.put(element, bundle);
            return bundle;
        }

        /**
         * The parameter an expression names: one of the method, a local that is another name for a
         * shared array, or a component of a record that holds shared arrays. Null for anything else.
         */
        private Local component(ExpressionTree expression, Map<Element, Local> names) {
            if (expression instanceof ParenthesizedTree grouped) return component(grouped.getExpression(), names);
            if (expression instanceof IdentifierTree) return names.get(element(expression));
            if (!(expression instanceof MethodInvocationTree call) || !call.getArguments().isEmpty()
                    || !(call.getMethodSelect() instanceof MemberSelectTree select) || bundle(typeOf(select.getExpression())) == null) return null;
            var holder = component(select.getExpression(), names);
            if (holder == null) return null;
            var components = ((TypeElement) ((DeclaredType) typeOf(select.getExpression())).asElement()).getRecordComponents();
            for (int index = 0; index < components.size(); index++) {
                if (components.get(index).getAccessor().equals(element(call))) return Bundle.part(holder, index);
            }
            return null;
        }

        /** The shared array an expression names. */
        private Local sharedLocal(ExpressionTree expression, Map<Element, Local> names) {
            var local = component(expression, names);
            return local != null && sharedArray(typeOf(expression)) ? local : null;
        }

        /** {@code array.get(index)}, as a place that is checked when it is read; null for any other expression. */
        private Place sharedElement(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (!(expression instanceof MethodInvocationTree call) || !sharedArray(element(call), "get")
                    || !(call.getMethodSelect() instanceof MemberSelectTree select)) return null;
            var array = sharedLocal(select.getExpression(), names);
            if (array == null) throw unsupported(call, "a shared array is used through the parameter that received it");
            return new Place(array).project(new Index(PrimitiveSemantics.convert(scalar(call.getArguments().getFirst(), names, callees), Primitive.I32)));
        }

        /** A value of a record of the native scope: a local or part of one, an element, or a new record. */
        private Expr recordValue(ExpressionTree expression, NativeRecord representation, Map<Element, Local> names,
                                 Collection<ExecutableElement> callees) {
            while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
            if (required(expression) instanceof ExpressionTree given) return recordValue(given, representation, names, callees);
            if (matched.get(expression) instanceof Expr before) return value(before);
            if (holdsBox(expression)) return value(boxed(expression, names, callees));
            // condition ? a : b of a record: Rust's if, which evaluates the chosen arm only, as Java does.
            if (expression instanceof ConditionalExpressionTree select) {
                return new Select(PrimitiveSemantics.convert(scalar(select.getCondition(), names, callees), Primitive.BOOL),
                        recordValue(select.getTrueExpression(), representation, names, callees),
                        recordValue(select.getFalseExpression(), representation, names, callees));
            }
            if (expression instanceof ArrayAccessTree access && freshArray(access.getExpression(), names, callees) instanceof Expr made
                    && ((OwnedArray) made.type()).element().equals(representation.layout())) {
                var index = PrimitiveSemantics.convert(scalar(access.getIndex(), names, callees), Primitive.I32);
                return new StaticCall("__rjc_at", new Signature(representation.layout(), List.of(made.type(), Primitive.I32)), List.of(made, index), true, StaticCall.Moves.ALL);
            }
            var place = recordProjection(expression, names, callees);
            if (place != null && place.type().equals(representation.layout())
                    && (place.projections().stream().noneMatch(Index.class::isInstance) || place.indexedRead())) return new Read(place);
            var column = columnAccess(expression, names);
            if (column != null) {
                return columnCall(ColumnLayout.read(representation.layout()), column.columns(), columnIndex(column.get(), names, callees), null, representation.layout());
            }
            var helper = helperCall(expression, names, callees);
            if (helper != null && helper.type().equals(representation.layout())) return helper;
            // A record that a method of a native object returns.
            if (expression instanceof MethodInvocationTree call && element(call) instanceof ExecutableElement target
                    && rustNames.containsKey(target) && ofObject(target)) return scalar(expression, names, callees);
            // An element of a Java list.
            var element = javaCollection(expression, names, callees);
            if (element != null && element.type().equals(representation.layout())) return element;
            // f(x).name(): a record in a record that has no name.
            if (expression instanceof MethodInvocationTree call && call.getArguments().isEmpty() && call.getMethodSelect() instanceof MemberSelectTree select
                    && record(typeOf(select.getExpression())) instanceof NativeRecord whole) {
                for (int index = 0; index < whole.components().size(); index++) {
                    if (whole.accessor(index, element(call)) && whole.layout().fields().get(index).equals(representation.layout())) {
                        return new StaticCall("(|value: " + whole.layout().name() + "| value.field" + index + ")", new Signature(representation.layout(), List.of(whole.layout())),
                                List.of(recordValue(select.getExpression(), whole, names, callees)));
                    }
                }
            }
            return constructRecord(expression, representation, names, callees);
        }

        /**
         * The native type of a parameter or result of a helper method: the elements of a shared
         * array and a record besides the Rust library values of {@link #helperValue}. A record is
         * copied, as Java copies the reference to an immutable value.
         */
        private Type helperType(TypeMirror mirror, boolean parameter) {
            if (textArray(mirror)) return helperValue(mirror, parameter);
            // A helper reads the arrays it receives, or writes their elements for its caller.
            if (parameter && mirror instanceof ArrayType array) return elementType(array.getComponentType()) instanceof Type element ? new Slice(element, true) : null;
            // An array that a helper makes and returns: the Vec moves to the caller.
            if (!parameter && mirror instanceof ArrayType array && elementType(array.getComponentType()) instanceof Type element) {
                return new OwnedArray(element);
            }
            var shared = sharedElements(mirror);
            if (shared != null) return parameter ? shared : null;
            if (bundle(mirror) != null) return parameter ? bundle(mirror) : null;
            var value = record(mirror);
            if (mirror instanceof DeclaredType boxed && BOXES.get(boxed.asElement().toString()) instanceof Primitive primitive) return primitive;
            if (parameter && placeParameter(mirror) != null) return placeParameter(mirror);
            if (parameter && !columnar(mirror) && objectReference(mirror) != null) return objectReference(mirror);
            return value != null ? value.layout() : helperValue(mirror, parameter);
        }

        /**
         * {@code other.field}: a field of another object of a native object class, which Java lets the
         * class's own code name. It is the place behind the local, parameter or field that holds the
         * object, as {@code this.field} is the place behind {@code this}. Null for any other expression.
         */
        private Local objectField(ExpressionTree expression, Map<Element, Local> names) {
            if (!(expression instanceof MemberSelectTree select) || JavaScalarControlFlow.thisField(expression)
                    || !(element(expression) instanceof VariableElement field) || field.getModifiers().contains(Modifier.STATIC)) return null;
            var object = objects.get(field.getEnclosingElement());
            var member = object == null ? null : object.members().get(field);
            if (member == null) return null;
            ExpressionTree holder = select.getExpression();
            while (holder instanceof ParenthesizedTree grouped) holder = grouped.getExpression();
            var local = holder instanceof IdentifierTree || JavaScalarControlFlow.thisField(holder) ? names.get(element(holder)) : null;
            var type = field.getEnclosingElement().asType();
            if (local == null || !local.type().equals(valueType(type)) && !local.type().equals(objectReference(type))) {
                throw unsupported(expression, "a field of another native object is used through the local, parameter or field that holds the object");
            }
            if (!(member.type() instanceof Primitive || member.type() instanceof ValueRecord)) {
                throw unsupported(expression, "a field of another native object that holds a Rust value or an object is used through the methods of that object");
            }
            return new Local(local.name() + "." + member.name().substring("this.".length()), member.type());
        }

        /** A Rust slice function on a shared array (SharedSlices), as a statement; null for another method. */
        private Expr sharedSlice(MethodInvocationTree call, Local array, Slice elements, Map<Element, Local> names,
                                 Collection<ExecutableElement> callees) {
            String name = element(call).getSimpleName().toString();
            String kind = elements.element() instanceof Primitive primitive ? primitive.rustType : "";
            Closure key = null;
            if (name.equals("sortByKey")) {
                // javac gives the lambda the type Function<Element, Key>, which has a native form.
                key = closure(call.getArguments().getFirst(), typeOf(call.getArguments().getFirst()), names, callees);
                if (key == null || !(key.result() instanceof Primitive keyType)) {
                    throw unsupported(call, "sortByKey takes a lambda or method reference whose key is a number, a char or a boolean");
                }
                kind = keyType.rustType;
            }
            Expr searched = null;
            if (name.equals("binarySearchByKey")) {
                // Java's arguments are (key, function), as Rust's: the key is evaluated first.
                var keyArgument = call.getArguments().getFirst();
                searched = scalar(keyArgument, names, callees);
                key = closure(call.getArguments().get(1), typeOf(call.getArguments().get(1)), names, callees);
                if (key == null || !(key.result() instanceof Primitive keyType)) {
                    throw unsupported(call, "binarySearchByKey takes a lambda or method reference whose key is a number, a char or a boolean");
                }
                // On the JVM a key of another box (2 for a float key) fails to compare; here it is refused.
                if (!keyType.equals(searched.type())) {
                    throw unsupported(keyArgument, "the key searched for has another type than the function's key: write it as a "
                            + keyType.rustType + " value");
                }
                kind = keyType.rustType;
            }
            if (name.equals("partitionPoint")) {
                key = closure(call.getArguments().getFirst(), typeOf(call.getArguments().getFirst()), names, callees);
                if (key == null) throw unsupported(call, "partitionPoint takes a lambda or method reference written at the call");
                kind = "";
            }
            if (name.equals("sortBy")) {
                // javac gives the lambda the type Comparator<Element>: two elements to an int.
                key = closure(call.getArguments().getFirst(), typeOf(call.getArguments().getFirst()), names, callees);
                if (key == null) throw unsupported(call, "sortBy takes a lambda or method reference written at the call");
                kind = "";
            }
            var method = SharedSlices.find(name, kind);
            if (method == null) return null;
            if (!elements.mutable() && !SharedSlices.readOnly(name)) {
                throw unsupported(call, "a view is read-only: it has Rust's functions of &[T], not " + name);
            }
            Type result = switch (name) {
                case "contains", "isSorted", "startsWith", "endsWith" -> Primitive.BOOL;
                case "binarySearch", "binarySearchByKey", "partitionPoint" -> Primitive.I32;
                default -> UNIT;
            };
            if (SharedSlices.readOnly(name) && !name.equals("partitionPoint") && !name.equals("binarySearchByKey")
                    && !(elements.element() instanceof Primitive)) {
                throw unsupported(call, "records are not compared in native code: Rust compares them with derived traits; "
                        + "use partitionPoint or a loop over the fields");
            }
            if (name.equals("sortUnstable") && !(elements.element() instanceof Primitive)) {
                throw unsupported(call, "a record has no order: Rust sorts records with sort_unstable_by, which native code does not take yet");
            }
            var arguments = new ArrayList<Expr>(List.of(new Read(array)));
            var parameters = new ArrayList<Type>(List.of(array.type()));
            if (searched != null) {
                arguments.add(searched);
                parameters.add(searched.type());
            }
            if (key != null) {
                arguments.add(key);
                parameters.add(key.type());
                return new StaticCall(method.rustName(), new Signature(result, parameters), arguments, method.panics(), StaticCall.Moves.NONE);
            }
            for (var argument : call.getArguments()) {
                Expr value;
                if (name.equals("startsWith") || name.equals("endsWith")) {
                    var other = sharedLocal(argument, names);
                    if (other == null) throw unsupported(argument, name + " takes a shared array or view that the method received");
                    if (other.name().equals(array.name())) throw unsupported(argument, "an array always " + name + " itself");
                    if (!((Slice) other.type()).element().equals(elements.element())) {
                        throw unsupported(argument, "the other array has another element type");
                    }
                    value = new Read(other);
                } else if (name.equals("copyFromSlice")) {
                    var source = sharedLocal(argument, names);
                    if (source == null) throw unsupported(argument, "copyFromSlice takes a shared array or view that the method received");
                    if (source.name().equals(array.name())) {
                        throw unsupported(argument, "an array is not copied onto itself: Rust lends it once; use copyWithin");
                    }
                    if (!((Slice) source.type()).element().equals(elements.element())) {
                        throw unsupported(argument, "the source has another element type");
                    }
                    value = new Read(source);
                } else if (name.equals("fill") || name.equals("contains") || name.equals("binarySearch")) {
                    value = scalar(argument, names, callees);
                    if (elements.element() instanceof Primitive primitive) value = PrimitiveSemantics.convert(value, primitive);
                    if (!value.type().equals(elements.element())) throw unsupported(argument, "the value disagrees with the array's element type");
                } else {
                    value = PrimitiveSemantics.convert(scalar(argument, names, callees), Primitive.I32);
                }
                arguments.add(value);
                parameters.add(value.type());
            }
            return new StaticCall(method.rustName(), new Signature(result, parameters), arguments, method.panics(), StaticCall.Moves.NONE);
        }

        /** The layout of a record that a native method returns to the JVM; null for another type and a record of shared arrays. */
        private ValueRecord recordResult(TypeMirror mirror) {
            return bundle(mirror) == null && record(mirror) != null ? record(mirror).layout() : null;
        }

        /** The Java expression that builds a returned record from the long {@code __rjc_bits}: RustRegionSource.recordPacked. */
        private String javaPacked(TypeMirror mirror, int[] offset) {
            var type = (TypeElement) ((DeclaredType) mirror).asElement();
            var parts = new ArrayList<String>();
            for (var component : type.getRecordComponents()) {
                if (!component.asType().getKind().isPrimitive()) {
                    parts.add(javaPacked(component.asType(), offset));
                    continue;
                }
                var primitive = Primitive.from(component.asType().getKind());
                String bits = offset[0] == 0 ? "__rjc_bits" : "(__rjc_bits >>> " + offset[0] + ")";
                offset[0] += RustRegionSource.width(primitive);
                parts.add(switch (primitive) {
                    case BOOL -> "((" + bits + " & 1L) != 0L)";
                    case I8 -> "(byte) " + bits;
                    case I16 -> "(short) " + bits;
                    case U16 -> "(char) " + bits;
                    case I32 -> "(int) " + bits;
                    case F32 -> "java.lang.Float.intBitsToFloat((int) " + bits + ")";
                    case F64 -> "java.lang.Double.longBitsToDouble(" + bits + ")";
                    case I64 -> bits;
                });
            }
            return "new " + type.getQualifiedName() + "(" + String.join(", ", parts) + ")";
        }

        /** The Java expression that builds a returned record from the slots of {@code __rjc_out}, in their order. */
        private String javaRecord(TypeMirror mirror, int[] next) {
            var type = (TypeElement) ((DeclaredType) mirror).asElement();
            var parts = new ArrayList<String>();
            for (var component : type.getRecordComponents()) {
                if (!component.asType().getKind().isPrimitive()) {
                    parts.add(javaRecord(component.asType(), next));
                    continue;
                }
                String slot = "__rjc_out.slot(" + next[0]++ + ")";
                parts.add(switch (component.asType().getKind()) {
                    case BOOLEAN -> "(" + slot + " != 0L)";
                    case BYTE -> "(byte) " + slot;
                    case SHORT -> "(short) " + slot;
                    case CHAR -> "(char) " + slot;
                    case INT -> "(int) " + slot;
                    case FLOAT -> "java.lang.Float.intBitsToFloat((int) " + slot + ")";
                    case DOUBLE -> "java.lang.Double.longBitsToDouble(" + slot + ")";
                    default -> slot;
                });
            }
            return "new " + type.getQualifiedName() + "(" + String.join(", ", parts) + ")";
        }

        /** A native object that a method receives: an exclusive reference, as `this` is. */
        private RustValue objectReference(Element type) {
            var object = objects.get(type);
            return object == null ? null : new RustValue("&mut " + object.struct(), "<this>", RustValue.Access.REBORROW);
        }

        private RustValue objectReference(TypeMirror type) {
            return type instanceof DeclaredType declared ? objectReference(declared.asElement()) : null;
        }

        /** A method or the constructor of a native object, as opposed to a static method. */
        private boolean ofObject(ExecutableElement symbol) {
            return objects.containsKey(symbol.getEnclosingElement()) && !symbol.getModifiers().contains(Modifier.STATIC);
        }

        /**
         * Reads the fields of a native object class. Each becomes a field of the Rust struct and,
         * in a method, a place behind {@code this}. The edits remove the fields from the class the
         * JVM sees, which holds a handle instead. The prefix keeps the exported names of two
         * classes apart.
         */
        void registerObject(ClassTree type, String struct, String prefix) {
            objects.put(element(type), new ObjectClass(struct, prefix, new LinkedHashMap<>(), false));
        }

        /**
         * A Columnar class: the struct of a record with its fields, and a native object whose methods change such a
         * struct. The edits give the class the JVM sees what the generated layouts read and make elements with.
         */
        List<SourceEdit> declareColumnar(ClassTree type, List<MethodTree> authored) {
            var symbol = (TypeElement) element(type);
            if (!annotated(symbol, COLUMNAR)) throw unsupported(type, "only the RJC runtime's Columnar annotation has a native form");
            var constructors = authored.stream().filter(method -> method.getReturnType() == null).toList();
            if (constructors.size() > 1) throw unsupported(constructors.get(1), "a @Columnar class has one constructor");
            var fields = new ArrayList<VariableElement>();
            var layout = new ArrayList<Type>();
            var held = new HashSet<Element>();
            for (var member : type.getMembers()) {
                if (!(member instanceof VariableTree declaration)) continue;
                var field = (VariableElement) element(declaration);
                if (field.getModifiers().contains(Modifier.STATIC) && (field.getConstantValue() != null || ConstantTables.field(member))) continue;
                var value = inlineType(field.asType());
                if (!field.getModifiers().equals(Set.of(Modifier.PRIVATE)) || declaration.getInitializer() != null
                        || !declaration.getModifiers().getAnnotations().isEmpty() || value == null
                        || !asciiIdentifier(field.getSimpleName().toString()) || field.getSimpleName().toString().startsWith("__rjc")) {
                    throw unsupported(declaration, "a field of a @Columnar class is private and neither static nor final, has no initializer,"
                            + " and holds a primitive or a record of primitives of the native scope");
                }
                if (value instanceof ValueRecord) held.add(field);
                fields.add(field);
                layout.add(value);
            }
            if (fields.isEmpty()) throw unsupported(type, "a @Columnar class has a field");
            requireRecordsFirst(type, constructors, symbol, held);
            NativeRecord representation;
            try {
                representation = new NativeRecord(new ValueRecord("RjcRecord" + records.size(), layout), fields);
            } catch (InvalidIr invalid) {
                throw unsupported(type, invalid.getMessage());
            }
            records.put(symbol, representation);
            var members = new LinkedHashMap<Element, Local>();
            objects.put(symbol, new ObjectClass(representation.layout().name(), type.getSimpleName() + "_", members, true));
            members.put(symbol, new Local("this", objectReference(symbol)));
            for (int index = 0; index < fields.size(); index++) members.put(fields.get(index), new Local("this.field" + index, layout.get(index)));
            var code = new StringBuilder(" ").append(type.getSimpleName()).append("(").append(SHARED_ARRAY).append("<?> __rjc");
            for (var field : fields) code.append(", ").append(field.asType()).append(" ").append(field.getSimpleName());
            code.append(") {");
            for (var field : fields) code.append(" this.").append(field.getSimpleName()).append(" = ").append(field.getSimpleName()).append(";");
            code.append(" }");
            for (var field : fields) {
                code.append(" ").append(field.asType()).append(" __rjc_").append(field.getSimpleName()).append("() { return this.").append(field.getSimpleName()).append("; }");
            }
            // The constructor that Java adds to a class without one.
            if (constructors.isEmpty()) code.append(symbol.getModifiers().contains(Modifier.PUBLIC) ? " public " : " ").append(type.getSimpleName()).append("() {}");
            try {
                String source = unit.getSourceFile().getCharContent(false).toString();
                int brace = source.indexOf('{', Math.toIntExact(trees.getSourcePositions().getEndPosition(unit, type.getModifiers())));
                return List.of(new SourceEdit(brace + 1, brace + 1, code.toString()));
            } catch (IOException failure) {
                throw new java.io.UncheckedIOException(failure);
            }
        }

        /**
         * A field that holds a record is null in Java until it is assigned, and zeros in Rust. So the constructor
         * assigns these fields first, from values that do not involve the object, and nobody sees the difference.
         */
        private void requireRecordsFirst(ClassTree type, List<MethodTree> constructors, Element owner, Set<Element> held) {
            if (held.isEmpty()) return;
            var missing = new HashSet<>(held);
            for (var statement : constructors.isEmpty() ? List.<com.sun.source.tree.StatementTree>of() : constructors.getFirst().getBody().getStatements()) {
                if (missing.isEmpty()) break;
                if (!(statement instanceof com.sun.source.tree.ExpressionStatementTree operation)) break;
                if (operation.getExpression() instanceof MethodInvocationTree call && call.getMethodSelect().toString().equals("super")) continue;
                if (!(operation.getExpression() instanceof com.sun.source.tree.AssignmentTree assignment)) break;
                boolean[] own = {false};
                new com.sun.source.util.TreeScanner<Void, Void>() {
                    @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                        var used = element(name);
                        own[0] |= name.getName().contentEquals("this") || used != null && owner.equals(used.getEnclosingElement())
                                && !used.getModifiers().contains(Modifier.STATIC);
                        return null;
                    }
                }.scan(assignment.getExpression(), null);
                if (own[0]) break;
                missing.remove(element(assignment.getVariable()));
            }
            if (!missing.isEmpty()) {
                throw unsupported(type, "the constructor of a @Columnar class first assigns the fields that hold a record ("
                        + missing.stream().map(field -> field.getSimpleName().toString()).sorted().collect(Collectors.joining(", "))
                        + "), each from its parameters: until then Java has null there");
            }
        }

        /** A struct that held itself, directly or through another, would have no size. */
        void checkNesting(ClassTree type) {
            var seen = new HashSet<String>();
            var open = new ArrayList<>(List.of(objects.get(element(type))));
            String struct = open.getFirst().struct();
            while (!open.isEmpty()) {
                for (var field : open.removeLast().members().values()) {
                    if (field.name().equals("this") || !(field.type() instanceof RustValue value)) continue;
                    if (value.rust().equals(struct)) {
                        throw unsupported(type, "a native object cannot hold an object of its own class, directly or through a field");
                    }
                    for (var other : objects.values()) {
                        if (other.struct().equals(value.rust()) && seen.add(other.struct())) open.add(other);
                    }
                }
            }
        }

        /**
         * An array field is null in Java until it is assigned, and an empty Vec in Rust. So each constructor assigns every
         * array field in a statement of its own, and before that it neither reads the field nor calls a method of the object,
         * nor returns.
         */
        private void requireArraysFirst(ClassTree type, Set<Element> arrays) {
            if (arrays.isEmpty()) return;
            int constructors = 0;
            for (var member : type.getMembers()) {
                if (!(member instanceof MethodTree constructor) || constructor.getReturnType() != null || constructor.getBody() == null || annotated(element(constructor), JVM)) continue;
                constructors++;
                var missing = new java.util.LinkedHashSet<>(arrays);
                requireArraysFirst(constructor.getBody().getStatements(), missing);
                if (!missing.isEmpty()) throw arraysFirst(constructor, missing);
            }
            if (constructors == 0) throw arraysFirst(type, arrays);
        }

        private void requireArraysFirst(List<? extends com.sun.source.tree.StatementTree> statements, Set<Element> missing) {
                for (var statement : statements) {
                    if (missing.isEmpty()) break;
                    // The constructors of the source, which JavaIdioms wrote as one.
                    if (statement instanceof com.sun.source.tree.IfTree which && which.getCondition().toString().startsWith("(rjcWhich ==")) {
                        for (com.sun.source.tree.StatementTree part = which; part != null; ) {
                            var branch = part instanceof com.sun.source.tree.IfTree choice ? choice.getThenStatement() : part;
                            var left = new java.util.LinkedHashSet<>(missing);
                            requireArraysFirst(((com.sun.source.tree.BlockTree) branch).getStatements(), left);
                            if (!left.isEmpty()) throw arraysFirst(branch, left);
                            part = part instanceof com.sun.source.tree.IfTree choice ? choice.getElseStatement() : null;
                        }
                        missing.clear();
                        break;
                    }
                    if (statement instanceof ExpressionStatementTree call && call.getExpression() instanceof MethodInvocationTree invocation
                            && invocation.getMethodSelect().toString().equals("super")) continue;
                    var assignment = statement instanceof ExpressionStatementTree operation && operation.getExpression() instanceof AssignmentTree given
                            && missing.contains(element(given.getVariable())) ? given : null;
                    Tree code = assignment == null ? statement : assignment.getExpression();
                    boolean[] early = {JavaScalarControlFlow.ownCall(code, this::element)};
                    new com.sun.source.util.TreeScanner<Void, Void>() {
                        @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                            early[0] |= missing.contains(element(name));
                            return null;
                        }

                        @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
                            early[0] |= missing.contains(element(select));
                            return super.visitMemberSelect(select, ignored);
                        }

                        @Override public Void visitReturn(ReturnTree exit, Void ignored) {
                            early[0] = true;
                            return null;
                        }
                    }.scan(code, null);
                    if (early[0]) throw arraysFirst(statement, missing);
                    if (assignment != null) missing.remove(element(assignment.getVariable()));
                }
        }

        private UnsupportedJava arraysFirst(Tree at, Set<Element> missing) {
            return unsupported(at, "the constructor of a native object gives every array field its array, and a String, a builder or a collection its value, in a statement of its own ("
                    + missing.stream().map(field -> field.getSimpleName().toString()).collect(Collectors.joining(", "))
                    + "), before it reads the field, calls a method of the object or returns: until then Java has null there");
        }

        void declareObject(ClassTree type, List<SourceEdit> edits) {
            String struct = objects.get(element(type)).struct();
            var members = objects.get(element(type)).members();
            // The object itself, for a method that calls another method of it.
            members.put(element(type), new Local("this", objectReference(element(type))));
            int count = 0;
            var positions = trees.getSourcePositions();
            var arrays = new java.util.LinkedHashSet<Element>();
            for (var member : type.getMembers()) {
                if (!(member instanceof VariableTree declaration)) continue;
                var symbol = (VariableElement) element(declaration);
                // A constant belongs to the class, not to an object.
                if (symbol.getModifiers().contains(Modifier.STATIC) && (symbol.getConstantValue() != null || ConstantTables.field(declaration))) continue;
                // A record of plain values is a struct field, as in Rust.
                Type value = recordResult(symbol.asType()) != null ? recordResult(symbol.asType()) : valueType(symbol.asType());
                if (symbol.asType() instanceof ArrayType array && elementType(array.getComponentType()) instanceof Type element) {
                    value = new OwnedArray(element);
                    arrays.add(symbol);
                }
                // null until the constructor gives it a value, which native code cannot tell from an empty one.
                if (symbol.asType().toString().equals("java.lang.String")) value = RustRegionSource.TEXT_RESULT;
                if (textArray(symbol.asType()) || symbol.asType() instanceof DeclaredType held && (JavaTexts.owner(held.asElement().toString()) != null && !BOXES.containsKey(held.asElement().toString())
                        || JavaCollections.owner(held.asElement().toString()) != null)) arrays.add(symbol);
                boolean stored = value instanceof Primitive || value instanceof ValueRecord || value instanceof OwnedArray
                        || value instanceof RustValue rust && rust.access() != RustValue.Access.REBORROW && !rust.rust().startsWith("&");
                if (!symbol.getModifiers().contains(Modifier.PRIVATE) || symbol.getModifiers().contains(Modifier.STATIC)
                        || !Set.of(Modifier.PRIVATE, Modifier.FINAL).containsAll(symbol.getModifiers())
                        || declaration.getInitializer() != null || !declaration.getModifiers().getAnnotations().isEmpty() || !stored) {
                    throw unsupported(declaration, "a field of a native object is private, not static, has no initializer, "
                            + "and holds a primitive, a record of plain values, an array of these or of such arrays, a String, a Java collection, a Rust library value that owns its data (such as VecF64) or a native object");
                }
                if (value instanceof RustValue unmade && unmade.inferred() && !unmade.initial().startsWith("RjcShared::of(")) {
                    throw unsupported(declaration, "a field of a native object holds a value before the constructor runs, and a "
                            + symbol.asType() + " has none: keep it in a local of the method that uses it");
                }
                members.put(symbol, new Local("this.f" + count++, value));
                int start = Math.toIntExact(positions.getStartPosition(unit, declaration));
                // private int width, height: both have the place of the first.
                if (!edits.isEmpty() && edits.getLast().start() == start) edits.removeLast();
                edits.add(new SourceEdit(start, Math.toIntExact(positions.getEndPosition(unit, declaration)), ""));
            }
            requireArraysFirst(type, arrays);
            String source;
            try {
                source = unit.getSourceFile().getCharContent(false).toString();
            } catch (IOException failure) {
                throw new java.io.UncheckedIOException(failure);
            }
            int brace = source.indexOf('{', Math.toIntExact(positions.getEndPosition(unit, type.getImplementsClause().getFirst())));
            edits.add(new SourceEdit(brace + 1, brace + 1, " final dev.rjc.runtime.bridge.NativeHandle __rjc;"
                    + " @Override public void close() { __rjc.close(); }"));
        }

        /** The text of a value that is copied field by field. */
        private static String copied(Type type, String value) {
            return !(type instanceof ValueRecord record) ? value : record.name() + " { " + IntStream.range(0, record.fields().size())
                    .mapToObj(index -> "field" + index + ": " + copied(record.fields().get(index), value + ".field" + index)).collect(Collectors.joining(", ")) + " }";
        }

        /** The Rust struct of a native object and the export that frees one. */
        String objectStruct(ObjectClass object) {
            if (object.columnar()) {
                var initial = object.members().values().stream().filter(field -> !field.name().equals("this"))
                        .map(field -> field.name().substring("this.".length()) + ": " + RustRegionSource.initial(field.type())).collect(Collectors.joining(", "));
                var parts = object.members().values().stream().filter(field -> !field.name().equals("this"))
                        .map(field -> field.name().substring("this.".length()) + ": " + copied(field.type(), "value" + field.name().substring("this".length()))).collect(Collectors.joining(", "));
                return "\n/** An element that becomes an object: see JavaScalarControlFlow.object. */\n#[allow(unused_macros)]\nmacro_rules! " + COPY + object.struct()
                        + " {\n    ($value:expr) => {{ let value = $value; " + object.struct() + " { " + parts + " } }};\n}\n"
                        + "\nimpl " + object.struct() + " {\n    /** The fields before the constructor runs. */\n    #[allow(dead_code)]\n    fn rjc_initial() -> Self {\n        "
                        + object.struct() + " { " + initial + " }\n    }\n}\n";
            }
            var code = new StringBuilder("\npub struct ").append(object.struct()).append(" {\n");
            for (var field : object.members().values()) {
                if (field.name().equals("this")) continue;
                code.append("    ").append(field.name().substring("this.".length())).append(": ")
                        .append(RustRegionSource.type(field.type())).append(",\n");
            }
            code.append("}\n\nimpl ").append(object.struct()).append(" {\n    /** The fields before the constructor runs. */\n")
                    .append("    fn rjc_initial() -> Self {\n        ").append(object.struct()).append(" { ");
            for (var field : object.members().values()) {
                if (field.name().equals("this")) continue;
                code.append(field.name().substring("this.".length())).append(": ").append(RustRegionSource.initial(field.type())).append(", ");
            }
            return code.append("""
                    }
                        }
                    }

                    // Safety: the handle is the address a constructor returned, and the binding passes it here once.
                    #[no_mangle]
                    """).append("pub unsafe extern \"C\" fn ").append(NativeSignature.SCALAR.symbol(object.prefix() + "close"))
                    .append("(handle: i64) -> i64 {\n    drop(unsafe { Box::from_raw(handle as *mut ").append(object.struct())
                    .append(") });\n    0\n}\n").toString();
        }

        /** Whether a throws clause may name the type: an exception that Java lets any method throw. */
        private static boolean unchecked(TypeMirror type) {
            while (type instanceof DeclaredType declared && declared.asElement() instanceof TypeElement named) {
                if (Set.of("java.lang.RuntimeException", "java.lang.Error").contains(named.getQualifiedName().toString())) return true;
                type = named.getSuperclass();
            }
            return false;
        }

        /** A constructor or an instance method of the native object: the fields are in scope as places. */
        private Kernel objectMethod(MethodTree method, ExecutableElement symbol, boolean exported) {
            texts.scan(method, this::element, this::typeOf);
            boolean constructor = symbol.getKind() == javax.lang.model.element.ElementKind.CONSTRUCTOR;
            var returned = symbol.getReturnType();
            if (!Set.of(Modifier.PUBLIC, Modifier.PRIVATE, Modifier.FINAL).containsAll(symbol.getModifiers())
                    || !policyAnnotationsOnly(method.getModifiers()) || !method.getTypeParameters().isEmpty()
                    || !symbol.getThrownTypes().stream().allMatch(Lowering::unchecked) || method.getBody() == null || symbol.isVarArgs()
                    || !constructor && !asciiIdentifier(method.getName().toString())
                    || !constructor && !nulls.contains(symbol) && returned.getKind() != TypeKind.VOID && Primitive.from(returned.getKind()) == null
                            && recordResult(returned) == null && !textResult(symbol) && (exported ? !handedResult(symbol) : ownResult(returned) == null)
                    || symbol.getParameters().stream().anyMatch(parameter -> Primitive.from(parameter.asType().getKind()) == null && !nulls.contains(parameter)
                            && !(constructor && (TextJoins.text(parameter.asType()) || record(parameter.asType()) != null && bundle(parameter.asType()) == null || parameter.asType() instanceof ArrayType && lentArray(parameter.asType())
                                    || carriedType(parameter.asType()) instanceof Primitive))
                            && !(!constructor && (!exported || lentArray(parameter.asType())) && parameter.asType() instanceof ArrayType && helperType(parameter.asType(), true) != null)
                            && (constructor || objectReference(parameter.asType()) == null && carriedType(parameter.asType()) == null
                                    && RustRegionSource.SliceParameter.of(valueType(parameter.asType())) == null))) {
                throw unsupported(method, "a method of a native object takes primitives, native objects, shared arrays and views, "
                        + "records, arrays of numbers or char and slices of primitives; its constructor primitives, Strings and records; a public method returns a primitive, a String, an array, a record or nothing, "
                        + "a private one also a Rust library value that it made, and takes arrays too");
            }
            if (exported && symbol.getParameters().stream().anyMatch(parameter -> record(parameter.asType()) != null && record(parameter.asType()).layout().texts())
                    && symbol.getParameters().stream().anyMatch(parameter -> objectReference(parameter.asType()) != null)) {
                throw unsupported(method, "a method of a native object that Java gives a record with a String takes no other native object: pass the parts of the record");
            }
            boolean slices = symbol.getParameters().stream()
                    .anyMatch(parameter -> exported && lentArray(parameter.asType()) || RustRegionSource.SliceParameter.of(valueType(parameter.asType())) != null);
            if (slices && symbol.getParameters().stream().anyMatch(parameter -> objectReference(parameter.asType()) != null
                    || carriedType(parameter.asType()) != null && recordResult(parameter.asType()) == null)) {
                throw unsupported(method, "a method of a native object that takes a String, an array or a slice (such as int[] or SliceI32) takes no native object, "
                        + "shared array or record of shared arrays: use a SharedArray instead");
            }
            var names = tables.names(objects.get(symbol.getEnclosingElement()).members());
            for (int index = 0; index < symbol.getParameters().size(); index++) {
                var parameter = symbol.getParameters().get(index);
                var received = objectReference(parameter.asType());
                names.put(parameter, new Local("arg" + index, nulls.contains(parameter) ? boxType(parameter.asType()) : parameter.asType().getKind().isPrimitive()
                        ? Primitive.from(parameter.asType().getKind()) : received != null ? received
                        : parameter.asType() instanceof ArrayType ? parameterType(parameter)
                        : carriedType(parameter.asType()) != null ? carriedType(parameter.asType()) : valueType(parameter.asType())));
            }
            Type result = constructor || returned.getKind() == TypeKind.VOID ? UNIT : nulls.contains(symbol) ? boxType(returned)
                    : textResult(symbol) ? RustRegionSource.TEXT_RESULT
                    : exported && handedResult(symbol) ? helperType(returned, false)
                    : returned.getKind().isPrimitive() ? Primitive.from(returned.getKind()) : recordResult(returned) != null ? recordResult(returned) : ownResult(returned);
            requireSameValues(method, names);
            var callees = calls.get(symbol);
            // javac puts the call of Object's constructor first; it has nothing to do in native code.
            var statements = method.getBody().getStatements().stream().filter(statement ->
                    !(statement instanceof com.sun.source.tree.ExpressionStatementTree call
                            && call.getExpression() instanceof MethodInvocationTree invocation
                            && invocation.getMethodSelect().toString().equals("super"))).toList();
            var body = new JavaScalarControlFlow(names, this::element,
                    (expression, bindings) -> scalar(expression, bindings, callees), this::unsupported,
                    result, this::localType, "").lines(this::line).writers(this::writesArray).replacing(this::replacesField).matched(matched, this::typeOf).elements(this::elementOf).boxes(boxes(callees), loops).texts(texts::owns).lower(statements);
            return new Kernel(this, method, symbol, exported, null, body);
        }

        private void emitObjectMethod(StringBuilder generated, Kernel kernel, Set<String> checked, boolean fallible,
                                      boolean packaged, List<Binding> bindings, String first) {
            var method = kernel.method();
            var symbol = kernel.symbol();
            var graph = (ScalarFlow.Graph) kernel.scalar();
            boolean constructor = symbol.getKind() == javax.lang.model.element.ElementKind.CONSTRUCTOR;
            var own = graph.parameters().stream().filter(parameter -> !RustRegionSource.member(parameter)).toList();
            String result = RustRegionSource.type(graph.signature().result());
            String rustName = rustNames.get(symbol);
            var object = objects.get(symbol.getEnclosingElement());
            String declaration = "#[allow(unused_variables)]\nfn " + rustName + "(this: &mut " + object.struct() + own.stream()
                    .map(parameter -> ", " + parameter.name() + ": " + (ownedBox(parameter.type()) ? "&mut " : "") + RustRegionSource.type(parameter.type())).collect(Collectors.joining())
                    + ") -> " + (fallible ? "Result<" + result + ", JavaFault>" : result);
            generated.append(withPrologue(RustRegionSource.flow(declaration, graph, checked, fallible), declaration, first + received(own) + columnLengths(symbol, fallible)));
            if (constructor) {
                // `new` in native code: the object is a value, owned by the local or field it is assigned to.
                String passed = own.stream().map(parameter -> ", " + parameter.name()).collect(Collectors.joining());
                generated.append("\n#[allow(dead_code)]\nfn ").append(rustName).append("_make(").append(own.stream()
                        .map(parameter -> parameter.name() + ": " + RustRegionSource.type(parameter.type())).collect(Collectors.joining(", ")))
                        .append(") -> ").append(fallible ? "Result<" + object.struct() + ", JavaFault>" : object.struct())
                        .append(" {\n    let mut value = ").append(object.struct()).append("::rjc_initial();\n    ")
                        .append(rustName).append("(&mut value").append(passed).append(")").append(fallible ? "?" : "")
                        .append(";\n    ").append(fallible ? "Ok(value)" : "value").append("\n}\n");
            }
            if (!kernel.entry()) return;
            requireSameAgain(method, symbol.getReturnType());
            String name = object.prefix() + (constructor ? "new" : method.getName().toString());
            var abi = constructor || fallible ? NativeSignature.CHECKED_SCALAR : NativeSignature.SCALAR;
            // A native object crosses the boundary as its address; a shared array as its address and length,
            // a record as its primitives. own has the Rust parameters, in which a record of shared arrays is in parts.
            var structs = new ArrayList<String>();
            var carried = new ArrayList<Type>();
            for (var parameter : own) {
                var java = symbol.getParameters().get(Integer.parseInt(parameter.name().replaceAll("^arg(\\d+).*", "$1")));
                var received = parameter.name().equals("arg" + symbol.getParameters().indexOf(java)) ? objectReference(java.asType()) : null;
                structs.add(received == null ? null : received.rust().substring("&mut ".length()));
                carried.add(received != null ? Primitive.I64 : lentSlice(java) != null ? lentSlice(java) : parameter.type());
            }
            var signature = new Signature(graph.signature().result(), carried);
            boolean encodes = encodes(symbol);
            boolean parts = inParts(signature) || encodes && signature.result() instanceof ValueRecord;
            if (parts) {
                RustRegionSource.inParts(generated, rustName + "_parts", rustName, signature, own.stream().map(Local::type).toList(), encodes, fallible, object.struct());
                rustName += "_parts";
                signature = RustRegionSource.inParts(signature, encodes);
                while (structs.size() < signature.parameters().size()) structs.add(null);
            }
            String initial = !constructor ? null : object.struct() + "::rjc_initial()";
            var passedArguments = new ArrayList<String>();
            var bindingTypes = new ArrayList<Type>();
            var passedTypes = new ArrayList<String>();
            for (var parameter : symbol.getParameters()) {
                String argument = parameter.getSimpleName().toString();
                if (objectReference(parameter.asType()) != null) {
                    passedArguments.add(argument + ".__rjc.use()");
                    bindingTypes.add(Primitive.I64);
                    passedTypes.add("long");
                } else {
                    carry(parameter, passedArguments, bindingTypes, passedTypes);
                }
            }
            boolean record = signature.result() instanceof ValueRecord;
            if (!RustRegionSource.hasSlices(signature) && (RustRegionSource.carriesParts(signature) || record)) {
                String target = rustName;
                String javaRecord = null;
                int slots = 0;
                if (record && RustRegionSource.packed((ValueRecord) signature.result())) {
                    // A small record comes back as the long that the export returns.
                    target = rustName + "_packed";
                    slots = Binding.PACKED;
                    javaRecord = javaPacked(symbol.getReturnType(), new int[1]);
                    RustRegionSource.recordPacked(generated, target, rustName,
                            new Signature(signature.result(), own.stream().map(Local::type).toList()), fallible, object.struct());
                    signature = new Signature(Primitive.I64, carried);
                } else if (record) {
                    // The export calls a function that writes the record into the thread's slots.
                    target = rustName + "_out";
                    slots = RustRegionSource.slots((ValueRecord) signature.result());
                    javaRecord = javaRecord(symbol.getReturnType(), new int[1]);
                    var rust = RustRegionSource.recordOut(generated, target, rustName,
                            new Signature(signature.result(), own.stream().map(Local::type).toList()), fallible, object.struct());
                    var exported = new ArrayList<>(carried);
                    exported.add(rust.parameters().getLast());
                    structs.add(null);
                    signature = new Signature(UNIT, exported);
                    outSlots(passedArguments, bindingTypes, passedTypes);
                }
                if (bindingTypes.size() + 1 > NativeSignature.MAX_SCALAR_PARAMETERS) throw unsupported(method, "too many native parameters");
                generated.append(RustRegionSource.objectExport(abi, name, target, signature, fallible, initial, object.struct(), structs));
                if (!packaged) return;
                checkArgumentNames(method, symbol);
                int start = Math.toIntExact(trees.getSourcePositions().getStartPosition(unit, method.getBody()));
                int end = Math.toIntExact(trees.getSourcePositions().getEndPosition(unit, method.getBody()));
                bindings.add(new Binding(name, abi, passedArguments, start + 1, end, 0, new Signature(signature.result(), bindingTypes),
                        List.copyOf(passedTypes), constructor ? "new" : "method", symbol.getEnclosingElement().getSimpleName().toString(),
                        encoded(symbol) ? decoded(symbol.getReturnType()) : javaRecord, encoded(symbol) ? Binding.ENCODED : slots));
                return;
            }
            boolean named = RustRegionSource.hasSlices(signature) && (parts || signature.parameters().stream().anyMatch(ValueRecord.class::isInstance));
            var javaTypes = named ? new ArrayList<>(passedTypes) : new ArrayList<>(IntStream.range(0, own.size()).mapToObj(index -> structs.get(index) == null
                    ? lentSlice(symbol.getParameters().get(index)) instanceof RustValue lent ? sliceClass(lent) : symbol.getParameters().get(index).asType().toString() : "long").toList());
            if (RustRegionSource.hasSlices(signature)) {
                // The address of the object goes first, as one more primitive, and the arrays follow the slice rules.
                if (!constructor) {
                    abi = fallible ? NativeSignature.CHECKED_SCALAR : NativeSignature.SCALAR;
                    var withHandle = new ArrayList<Type>(List.of(Primitive.I64));
                    withHandle.addAll(signature.parameters());
                    signature = new Signature(signature.result(), withHandle);
                    javaTypes.addFirst("long");
                }
                generated.append(RustRegionSource.sliceExport(abi, name, rustName, signature, object.struct(), initial, fallible));
            } else {
                generated.append(RustRegionSource.objectExport(abi, name, rustName, signature, fallible, initial, object.struct(), structs));
            }
            if (!packaged) return;
            var arguments = named ? passedArguments : new ArrayList<>(symbol.getParameters().stream().map(parameter -> parameter.getSimpleName().toString()).toList());
            checkArgumentNames(method, symbol);
            if (named) {
                var withHandle = new ArrayList<Type>(constructor ? List.of() : List.of(Primitive.I64));
                withHandle.addAll(bindingTypes);
                signature = new Signature(signature.result(), withHandle);
                if (withHandle.size() > NativeSignature.MAX_SCALAR_PARAMETERS) throw unsupported(method, "too many native parameters");
            }
            // The class the JVM sees passes the handle of each object, checked as its own is.
            for (int index = 0; !named && index < arguments.size(); index++) {
                if (structs.get(index) != null) arguments.set(index, arguments.get(index) + ".__rjc.use()");
                else if (lentSlice(symbol.getParameters().get(index)) instanceof RustValue lent) arguments.set(index, sliceOf(lent, arguments.get(index)));
            }
            int start = Math.toIntExact(trees.getSourcePositions().getStartPosition(unit, method.getBody()));
            int end = Math.toIntExact(trees.getSourcePositions().getEndPosition(unit, method.getBody()));
            bindings.add(new Binding(name, abi, arguments, start + 1, end, 0, signature, List.copyOf(javaTypes),
                    constructor ? "new" : "method", symbol.getEnclosingElement().getSimpleName().toString(),
                    encoded(symbol) ? decoded(symbol.getReturnType()) : null, encoded(symbol) ? Binding.ENCODED : 0));
        }

        private void checkArgumentNames(MethodTree method, ExecutableElement symbol) {
            if (symbol.getParameters().stream().map(parameter -> parameter.getSimpleName().toString())
                    .anyMatch(argument -> !asciiIdentifier(argument) || argument.startsWith("__rjc"))) {
                throw unsupported(method, "native-JAR parameter names must be ASCII and outside the generated binding namespace");
            }
        }

        /** The line of the source at which a tree starts. */
        int line(Tree tree) {
            return (int) unit.getLineMap().getLineNumber(trees.getSourcePositions().getStartPosition(unit, tree));
        }

        void emitMethod(StringBuilder generated, Kernel kernel, Set<String> checked, boolean packaged, List<Binding> bindings, String first, boolean unwinds) {
            var method = kernel.method();
            long offset = trees.getSourcePositions().getStartPosition(unit, method);
            generated.append("\n// rjc-origin ").append(Path.of(unit.getSourceFile().toUri())).append(':')
                    .append(unit.getLineMap().getLineNumber(offset)).append('\n');
            var symbol = kernel.symbol();
            String rustName = rustNames.get(symbol);
            boolean fallible = checked.contains(rustName);
            if (ofObject(symbol)) {
                if (!sameLength(symbol).isEmpty()) throw unsupported(method, "@SameLength is for static methods");
                emitObjectMethod(generated, kernel, checked, fallible, packaged, bindings, first);
                return;
            }
            NativeSignature abi;
            if (kernel.owned() != null) {
                abi = NativeSignature.OWNED_INT_ARRAY;
                generated.append(RustRegionSource.ownedArray(abi.rustDeclaration(exportName(symbol), "size"),
                        kernel.owned(), checked, fallible));
            } else if (kernel.scalar() == null) {
                boolean lent = packaged && kernel.entry();
                abi = !lent ? NativeSignature.READ_ONLY_INTS : fallible ? NativeSignature.CHECKED_SCALAR : NativeSignature.SCALAR;
                generated.append(kernel.specialized());
                if (lent) generated.append(RustRegionSource.sliceExport(abi, exportName(symbol), rustName, crossing(kernel)));
            } else if (kernel.ownedFlow()) {
                abi = NativeSignature.OWNED_INT_ARRAY;
                generated.append(RustRegionSource.ownedFlow(abi.rustDeclaration(exportName(symbol), "size"),
                        rustName, (ScalarFlow.Graph) kernel.scalar(), checked, fallible));
            } else {
                var region = kernel.scalar();
                var sliceEntry = copiedArrayEntry(kernel, packaged);
                unwinds &= kernel.entry() && !fallible;
                abi = sliceEntry ? NativeSignature.READ_ONLY_INTS : unwinds ? NativeSignature.CHECKED_SCALAR : !fallible && signature(symbol) == NativeSignature.TWO_INTS
                        // The function is its own export in this form, so that both names must be one.
                        && rustName.equals(NativeSignature.TWO_INTS.symbol(exportName(symbol)))
                        ? NativeSignature.TWO_INTS : fallible ? NativeSignature.CHECKED_SCALAR : NativeSignature.SCALAR;
                boolean compact = kernel.entry() && abi == NativeSignature.TWO_INTS;
                var params = region.parameters().stream()
                        .map(param -> param.name() + ": " + (ownedBox(param.type()) ? "&mut " : "") + RustRegionSource.type(param.type())).collect(Collectors.joining(", "));
                String result = RustRegionSource.type(region.signature().result());
                String declaration = (compact ? "#[no_mangle]\npub extern \"C\" " : "") + declaration(rustName, params, result, fallible);
                String lengths = sameLengths(method, symbol, region.parameters());
                if (!lengths.isEmpty() && !(region instanceof ScalarFlow.Graph)) {
                    throw unsupported(method, "@SameLength needs a body of statements, such as a loop: a method that only returns one expression is compiled another way");
                }
                generated.append(switch (region) {
                    case ScalarRegion simple -> withPrologue(RustRegionSource.scalar(declaration, simple, checked, fallible), declaration, first + received(region.parameters()));
                    case ScalarFlow.Graph flow -> withPrologue(RustRegionSource.flow(declaration, flow, checked, fallible), declaration,
                            first + received(region.parameters()) + lengths + columnLengths(symbol, fallible));
                });
                if (sliceEntry) {
                    generated.append(sliceBridge(method.getName().toString(), rustName));
                    if (packaged && kernel.entry()) addBinding(kernel, abi, bindings);
                    return;
                }
                if (unwinds) {
                    // The entry catches what unwinds.
                    generated.append("\nfn ").append(rustName).append("_guarded(").append(params).append(") -> Result<").append(result).append(", JavaFault> {\n    Ok(").append(rustName).append("(")
                            .append(region.parameters().stream().map(Local::name).collect(Collectors.joining(", "))).append("))\n}\n");
                    rustName += "_guarded";
                    fallible = true;
                }
                var crossing = kernel.entry() && packaged ? crossing(symbol, region.signature()) : region.signature();
                if (kernel.entry() && inParts(crossing)) {
                    RustRegionSource.inParts(generated, rustName + "_parts", rustName, crossing, crossing.parameters(), false, fallible, null);
                    rustName += "_parts";
                    crossing = RustRegionSource.inParts(crossing, false);
                }
                if (kernel.entry() && crossing.result() instanceof ValueRecord returned && RustRegionSource.packed(returned)) {
                    var packed = RustRegionSource.recordPacked(generated, rustName + "_packed", rustName, crossing, fallible, null);
                    generated.append(RustRegionSource.hasSlices(packed) || RustRegionSource.carriesParts(packed)
                            ? RustRegionSource.sliceExport(abi, exportName(symbol), rustName + "_packed", packed)
                            : RustRegionSource.scalarExport(abi, exportName(symbol), rustName + "_packed", packed));
                } else if (kernel.entry() && crossing.result() instanceof ValueRecord) {
                    var out = RustRegionSource.recordOut(generated, rustName + "_out", rustName, crossing, fallible, null);
                    generated.append(RustRegionSource.sliceExport(abi, exportName(symbol), rustName + "_out", out));
                } else if (kernel.entry() && !compact) {
                    generated.append(RustRegionSource.hasSlices(crossing) || RustRegionSource.carriesParts(crossing)
                            ? RustRegionSource.sliceExport(abi, exportName(symbol), rustName, crossing)
                            : RustRegionSource.scalarExport(abi, exportName(symbol), rustName, crossing));
                }
            }
            if (packaged && kernel.entry()) addBinding(kernel, abi, bindings);
        }

        /** The method as GuaranteeCheck sees it. The text is what emitMethod wrote for it. */
        private GuaranteeCheck.Method guaranteed(Kernel kernel, String text, List<ExecutableElement> callees, boolean fallible) {
            var symbol = kernel.symbol();
            String name = symbol.getEnclosingElement().getSimpleName() + "." + (symbol.getKind() == ElementKind.CONSTRUCTOR
                    ? "new" : symbol.getSimpleName().toString());
            String rustName = rustNames.get(symbol);
            boolean function = text.contains("fn " + rustName + "(") || text.contains("fn " + rustName + "<");
            // A region over an owned array or a reduction is written inside its export.
            String root = function ? rustName : exported(text, rustName);
            boolean primitives = !ofObject(symbol) && !fallible && kernel.entry() && kernel.scalar() != null && !kernel.ownedFlow()
                    && (kernel.scalar().signature().result() instanceof Primitive || kernel.scalar().signature().result() instanceof ValueRecord whole && !whole.texts())
                    && kernel.scalar().signature().parameters().stream().allMatch(Primitive.class::isInstance);
            long start = trees.getSourcePositions().getStartPosition(unit, kernel.method());
            return new GuaranteeCheck.Method(name, unit.getSourceFile().getName() + ":" + unit.getLineMap().getLineNumber(start),
                    root, primitives ? exported(text, rustName) : null, callees.stream().map(rustNames::get).filter(java.util.Objects::nonNull).distinct().toList(),
                    fault(text), requirement(symbol), kernel.entry() && text.contains("extern \"C\" fn ") ? exported(text, rustName) : null,
                    requirement(symbol).pure() ? pureMethod(kernel.method(), symbol) : null);
        }

        /**
         * The class and JVM descriptor of a method that asks for PURE, after checking that it can only read: a static method
         * of primitives, read-only shared memory and read-only slices that returns a primitive.
         */
        private String pureMethod(MethodTree method, ExecutableElement symbol) {
            if (!symbol.getModifiers().contains(Modifier.STATIC)) throw unsupported(method, "PURE is for static methods");
            var descriptor = new StringBuilder("(");
            for (var parameter : symbol.getParameters()) {
                var mirror = parameter.asType();
                String type = mirror instanceof DeclaredType declared
                        ? ((TypeElement) declared.asElement()).getQualifiedName().toString() : "";
                boolean slice = type.startsWith("dev.rjc.rust.primitive.slice.Slice") && !type.startsWith("dev.rjc.rust.primitive.slice.SliceMut");
                if (!mirror.getKind().isPrimitive() && !Set.of(SHARED_VIEW, SHARED_COLUMNS_VIEW, "java.lang.String").contains(type) && !slice) {
                    throw unsupported(method, "PURE needs arguments that native code can only read (primitives, SharedView, "
                            + "SharedColumnsView, read-only slices): " + parameter.getSimpleName() + " is " + mirror);
                }
                descriptor.append(jvmType(mirror));
            }
            if (!symbol.getReturnType().getKind().isPrimitive()) throw unsupported(method, "PURE needs a primitive result");
            return binaryName((TypeElement) symbol.getEnclosingElement()) + "#" + symbol.getSimpleName() + descriptor + ")"
                    + jvmType(symbol.getReturnType());
        }

        private static String binaryName(TypeElement type) {
            if (type.getEnclosingElement() instanceof TypeElement outer) return binaryName(outer) + "$" + type.getSimpleName();
            return type.getQualifiedName().toString();
        }

        private static String jvmType(TypeMirror mirror) {
            return switch (mirror.getKind()) {
                case BOOLEAN -> "Z";
                case BYTE -> "B";
                case SHORT -> "S";
                case CHAR -> "C";
                case INT -> "I";
                case LONG -> "J";
                case FLOAT -> "F";
                case DOUBLE -> "D";
                case VOID -> "V";
                case ARRAY -> "[" + jvmType(((ArrayType) mirror).getComponentType());
                default -> "L" + binaryName((TypeElement) ((DeclaredType) mirror).asElement()).replace('.', '/') + ";";
            };
        }

        /** The name of the extern function in the text of one method. */
        private static String exported(String text, String rustName) {
            var match = java.util.regex.Pattern.compile("extern \"C\" fn (\\w+)").matcher(text);
            if (!match.find()) throw new InvalidIr("no compiled function for " + rustName);
            return match.group(1);
        }

        /**
         * Refuses a guarantee on code that runs on the JVM, where nothing is checked. One of the
         * package is for its native methods: the same package usually has JVM code too.
         */
        void requireNativeGuarantees(CompilationUnitTree source, Set<ExecutableElement> jvmMethods, boolean jvmUnit) {
            new com.sun.source.util.TreeScanner<Void, Void>() {
                @Override public Void visitMethod(MethodTree method, Void ignored) {
                    if (element(method) instanceof ExecutableElement symbol && (jvmUnit || jvmMethods.contains(symbol))
                            && !requirement(symbol, false).empty()) {
                        throw unsupported(method, "@Guarantee applies to " + method.getName() + ", which runs on the JVM. Only native"
                                + " code can be checked: move the annotation to the native methods");
                    }
                    return super.visitMethod(method, ignored);
                }
            }.scan(source, null);
        }

        /** The name of a method in the names of its export and its binding: of a Rust file beside another source, with its class. */
        private String exportName(ExecutableElement method) {
            String name = method.getSimpleName().toString();
            return (files.containsKey(method) || entries.contains(method)) && !rustNames.get(method).equals("rjc_" + name) ? method.getEnclosingElement().getSimpleName().toString().replace('$', '_') + "_" + name : name;
        }

        /** Whether a record with a String goes between Java and the method, which is then called through a function that takes its parts. */
        private static boolean inParts(Signature signature) {
            return signature.result() instanceof ValueRecord record && record.texts() || signature.parameters().stream().anyMatch(RustRegionSource::texts);
        }

        /** Java makes a record that native code gives it again, with its constructor. */
        private void requireSameAgain(MethodTree method, TypeMirror given) {
            var changing = RecordConstructors.changing(trees, given);
            if (changing != null) throw unsupported(method, changing.getSimpleName() + RecordConstructors.CHANGES);
        }

        void addBinding(Kernel kernel, NativeSignature abi, List<Binding> bindings) {
            var method = kernel.method();
            requireSameAgain(method, kernel.symbol().getReturnType());
            var arguments = kernel.symbol().getParameters().stream().map(parameter -> parameter.getSimpleName().toString()).toList();
            if (arguments.stream().anyMatch(name -> !asciiIdentifier(name) || name.startsWith("__RjcNative_"))) {
                throw unsupported(method, "native-JAR parameter names must be ASCII and outside the generated binding namespace");
            }
            boolean encoded = encoded(kernel.symbol());
            int offset = Math.toIntExact(trees.getSourcePositions().getStartPosition(unit, method.getBody()));
            int elementBytes = 0;
            if (abi == NativeSignature.OWNED_INT_ARRAY) {
                var local = (VariableTree) method.getBody().getStatements().getFirst();
                var array = (ArrayType) element(local).asType();
                elementBytes = size(inlineType(array.getComponentType()));
            }
            int end = Math.toIntExact(trees.getSourcePositions().getEndPosition(unit, method.getBody()));
            var types = kernel.symbol().getParameters().stream().map(parameter -> parameter.asType().toString()).toList();
            var signature = abi == NativeSignature.OWNED_INT_ARRAY || abi == NativeSignature.READ_ONLY_INTS ? null : crossing(kernel);
            String record = null;
            int slots = 0;
            if (signature != null && (RustRegionSource.carriesParts(signature) || signature.result() instanceof ValueRecord
                    || kernel.symbol().getParameters().stream().anyMatch(parameter -> lentArray(parameter.asType())))) {
                var passed = new ArrayList<String>();
                var carried = new ArrayList<Type>();
                var carriedTypes = new ArrayList<String>();
                for (var parameter : kernel.symbol().getParameters()) {
                    carry(parameter, passed, carried, carriedTypes);
                }
                Type result = RustRegionSource.inParts(signature, false).result();
                if (result instanceof ValueRecord returned && RustRegionSource.packed(returned)) {
                    slots = Binding.PACKED;
                    record = javaPacked(kernel.symbol().getReturnType(), new int[1]);
                    result = Primitive.I64;
                } else if (result instanceof ValueRecord returned) {
                    slots = RustRegionSource.slots(returned);
                    record = javaRecord(kernel.symbol().getReturnType(), new int[1]);
                    outSlots(passed, carried, carriedTypes);
                    result = UNIT;
                }
                if (passed.size() > NativeSignature.MAX_SCALAR_PARAMETERS) throw unsupported(method, "too many native parameters");
                arguments = passed;
                types = carriedTypes;
                signature = new Signature(result, carried);
            }
            bindings.add(new Binding(exportName(kernel.symbol()), abi, arguments, offset + 1, end, elementBytes, signature, types, "",
                    kernel.symbol().getEnclosingElement().getSimpleName().toString(), encoded ? decoded(kernel.symbol().getReturnType()) : record, encoded ? Binding.ENCODED : slots));
        }

        /** The slots of a record result: the address and the length of the thread's NativeResult. */
        private static void outSlots(List<String> passed, List<Type> carried, List<String> types) {
            passed.addAll(List.of("__rjc_out.address()", "__rjc_out.length()"));
            carried.addAll(List.of(Primitive.I64, Primitive.I64));
            types.addAll(List.of("long", "long"));
        }

        private static NativeSignature signature(ExecutableElement method) {
            var parameters = method.getParameters();
            if (method.getReturnType().getKind() != TypeKind.INT) return null;
            if (parameters.size() == 1 && parameters.getFirst().asType() instanceof ArrayType array
                    && array.getComponentType().getKind() == TypeKind.INT) return NativeSignature.READ_ONLY_INTS;
            if (parameters.size() == 2 && parameters.stream().allMatch(p -> p.asType().getKind() == TypeKind.INT)) {
                return NativeSignature.TWO_INTS;
            }
            return null;
        }

        private static boolean unaryInt(ExecutableElement method) {
            var parameters = method.getParameters();
            return parameters.size() == 1 && parameters.getFirst().asType().getKind() == TypeKind.INT;
        }

        private boolean ownedArrayEntry(MethodTree method, ExecutableElement symbol, boolean packaged, boolean entry) {
            return packaged && entry && unaryInt(symbol) && method.getBody() != null
                    && symbol.getReturnType().getKind() == TypeKind.INT
                    && !method.getBody().getStatements().isEmpty()
                    && method.getBody().getStatements().getFirst() instanceof VariableTree local
                    && sizedBy(local, symbol.getParameters().getFirst());
        }

        /** {@code T[] name = new T[length]}, where the length is a parameter: the array of an owned-array entry. */
        private boolean sizedBy(VariableTree local, Element length) {
            return local.getInitializer() instanceof NewArrayTree creation && creation.getDimensions().size() == 1
                    && !(valueType(element(local).asType()) instanceof RustValue)
                    && !(((ArrayType) element(local).asType()).getComponentType() instanceof ArrayType)
                    && reference(creation.getDimensions().getFirst(), length);
        }

        private NativeRecord record(TypeMirror type) {
            return type instanceof DeclaredType declared ? records.get(declared.asElement()) : null;
        }

        private NativeRecord resolveRecord(Element element, Map<Element, ClassTree> declarations, Set<Element> active) {
            var resolved = records.get(element);
            if (resolved != null) return resolved;
            var tree = declarations.get(element);
            var owner = in(trees.getPath(element).getCompilationUnit());
            if (!active.add(element)) throw owner.unsupported(tree, "recursive record layout requires reference storage");
            var components = ((TypeElement) element).getRecordComponents();
            if (components.isEmpty()) throw owner.unsupported(tree, "native records require a value component");
            var fields = new ArrayList<Type>();
            for (var component : components) {
                var primitive = Primitive.from(component.asType().getKind());
                if (primitive != null) {
                    fields.add(primitive);
                } else if (component.asType() instanceof DeclaredType nested && declarations.containsKey(nested.asElement())) {
                    fields.add(resolveRecord(nested.asElement(), declarations, active).layout());
                } else if (TextJoins.text(component.asType())) {
                    fields.add(ValueRecord.TEXT);
                } else if (owner.valueType(component.asType()) instanceof RustValue held && JavaShared.is(held)) {
                    fields.add(held);
                } else {
                    throw owner.unsupported(tree, "native record fields require a primitive, a String, a collection or an enrolled value record");
                }
            }
            active.remove(element);
            try {
                var representation = new NativeRecord(new ValueRecord("RjcRecord" + records.size(), fields), components);
                records.put(element, representation);
                return representation;
            } catch (InvalidIr invalid) {
                // Record layout limits are checked by the type itself; this is the one place that reports them as source errors.
                throw owner.unsupported(tree, invalid.getMessage());
            }
        }

        private ArrayParameter arrayParameter(ExecutableElement method) {
            ArrayParameter parameter = null;
            for (int index = 0; index < method.getParameters().size(); index++) {
                var type = method.getParameters().get(index).asType();
                if (type instanceof ArrayType array) {
                    var component = array.getComponentType() instanceof ArrayType ? elementType(array.getComponentType()) : inlineType(array.getComponentType());
                    if (component == null || parameter != null) return null;
                    parameter = new ArrayParameter(index, component);
                } else if (Primitive.from(type.getKind()) == null) {
                    return null;
                }
            }
            return parameter;
        }

        private static boolean copiedArrayEntry(Kernel kernel, boolean packaged) {
            return signature(kernel.symbol()) == NativeSignature.READ_ONLY_INTS && !packaged;
        }

        /** An array that Java may pass to a native method. The foreign-function API lends no boolean[]. */
        private static boolean lentArray(TypeMirror type) {
            return type instanceof ArrayType array && array.getComponentType().getKind().isPrimitive() && array.getComponentType().getKind() != TypeKind.BOOLEAN;
        }

        /** How such an array crosses: as the slice of all its elements, which the binding makes. Null for another parameter. */
        private RustValue lentSlice(VariableElement parameter) {
            if (!lentArray(parameter.asType())) return null;
            var slice = (Slice) parameterType(parameter);
            return new RustValue((slice.mutable() ? "&mut [" : "&[") + RustRegionSource.type(slice.element()) + "]", "&" + (slice.mutable() ? "mut " : "") + "[]",
                    slice.mutable() ? RustValue.Access.REBORROW : RustValue.Access.COPY);
        }

        /** The class of that slice in Java. */
        private static String sliceClass(RustValue slice) {
            boolean mutable = slice.rust().startsWith("&mut ");
            String element = slice.rust().substring(mutable ? 6 : 2, slice.rust().length() - 1);
            return "dev.rjc.rust.primitive.slice.Slice" + (mutable ? "Mut" : "") + element.toUpperCase(Locale.ROOT);
        }

        private static String sliceOf(RustValue slice, String array) {
            return sliceClass(slice) + ".of(java.util.Objects.requireNonNull(" + array + ", \"" + array + "\"))";
        }

        /** The signature of a method as its export has it, that of a sum over an int[] included. Null for the older forms. */
        private Signature crossing(Kernel kernel) {
            if (kernel.scalar() != null) return crossing(kernel.symbol(), kernel.scalar().signature());
            return kernel.owned() != null ? null : crossing(kernel.symbol(), new Signature(Primitive.I32, List.of(new Slice(Primitive.I32, true))));
        }

        /** The signature of a method as its export has it. */
        private Signature crossing(ExecutableElement symbol, Signature signature) {
            if (symbol.getParameters().stream().noneMatch(parameter -> lentArray(parameter.asType()))) return signature;
            var types = new ArrayList<Type>();
            int at = 0;
            for (var parameter : symbol.getParameters()) {
                int parts = carriedType(parameter.asType()) instanceof Type carried ? Bundle.flat(List.of(new Local("part", carried))).size() : 1;
                var lent = lentSlice(parameter);
                if (lent != null) types.add(lent);
                else types.addAll(signature.parameters().subList(at, at + parts));
                at += parts;
            }
            return new Signature(signature.result(), types);
        }

        private void carry(VariableElement parameter, List<String> passed, List<Type> carried, List<String> types) {
            var lent = lentSlice(parameter);
            if (lent == null) {
                carry(parameter.getSimpleName().toString(), parameter.asType(), passed, carried, types);
                return;
            }
            passed.add(sliceOf(lent, parameter.getSimpleName().toString()));
            carried.add(lent);
            types.add(sliceClass(lent));
        }

        /** Whether Java receives the result of an entry through the thread's slot: a String or an array. */
        private boolean handedResult(ExecutableElement symbol) {
            return textResult(symbol) || receives(symbol.getReturnType());
        }

        /** An array that Java can receive: of primitives or records, or an array of these. */
        private boolean receives(TypeMirror type) {
            if (!(type instanceof ArrayType array)) return false;
            var element = array.getComponentType() instanceof ArrayType row ? row.getComponentType() : array.getComponentType();
            return !(element instanceof ArrayType) && elementType(element) != null;
        }

        private boolean encoded(ExecutableElement symbol) {
            if (record(symbol.getReturnType()) instanceof NativeRecord record) return record.layout().texts() || encodes(symbol);
            return receives(symbol.getReturnType()) && !((ArrayType) symbol.getReturnType()).getComponentType().getKind().isPrimitive();
        }

        /** A method of a native object that takes a String, also in a record, or an array gives any record as bytes: its export has the form for slices. */
        private boolean encodes(ExecutableElement symbol) {
            return ofObject(symbol) && symbol.getParameters().stream().anyMatch(parameter -> record(parameter.asType()) != null && record(parameter.asType()).layout().texts()
                    || lentArray(parameter.asType()) || RustRegionSource.SliceParameter.of(valueType(parameter.asType())) != null);
        }

        /** The Java expression that reads a value, with the texts in it, from the RustBytes {@code __rjc_read}. */
        private String readElement(TypeMirror type) {
            if (type.toString().equals("java.lang.String")) return "__rjc_read.getText()";
            if (Primitive.from(type.getKind()) instanceof Primitive primitive) {
                return "__rjc_read.get" + Character.toUpperCase(primitive.javaType.charAt(0)) + primitive.javaType.substring(1) + "()";
            }
            return record(type).made(type.toString()) + record(type).components().stream().map(component -> readElement(component.asType())).collect(Collectors.joining(", ")) + ")";
        }

        /** The Java statements that make an array of records or of arrays from the bytes of RustRegionSource.resultBits; null for another result. */
        private String decoded(TypeMirror type) {
            String reader = "dev.rjc.runtime.bridge.RustBytes __rjc_read = new dev.rjc.runtime.bridge.RustBytes(__rjc_bytes); ";
            if (record(type) != null) return reader + (record(type).layout().texts() ? "__rjc_read.getLong(); " : "") + "return " + readElement(type) + ";";
            if (type instanceof ArrayType texts && RustRegionSource.texts(elementType(texts))) {
                boolean nested = texts.getComponentType() instanceof ArrayType;
                var one = nested ? ((ArrayType) texts.getComponentType()).getComponentType() : texts.getComponentType();
                String each = one + "[] __rjc_each = new " + one + "[__rjc_read.getInt()]; for (int __rjc_i = 0; __rjc_i < __rjc_each.length; __rjc_i++) { __rjc_each[__rjc_i] = " + readElement(one) + "; } ";
                return reader + (nested ? one + "[][] __rjc_all = new " + one + "[__rjc_read.getInt()][]; for (int __rjc_row = 0; __rjc_row < __rjc_all.length; __rjc_row++) { "
                        + each + "__rjc_all[__rjc_row] = __rjc_each; } return __rjc_all;" : "__rjc_read.getInt(); " + each + "return __rjc_each;");
            }
            if (!receives(type) || ((ArrayType) type).getComponentType().getKind().isPrimitive()) return null;
            var component = ((ArrayType) type).getComponentType();
            boolean rows = component instanceof ArrayType;
            var element = rows ? ((ArrayType) component).getComponentType() : component;
            int[] bytes = {0};
            String read = decodedElement(element, bytes);
            String fill = "for (int __rjc_i = 0; __rjc_i < __rjc_each.length; __rjc_i++) { __rjc_each[__rjc_i] = " + read + "; __rjc_at += " + bytes[0] + "; }";
            return "java.nio.ByteBuffer __rjc_memory = java.nio.ByteBuffer.wrap(__rjc_bytes).order(java.nio.ByteOrder.nativeOrder()); "
                    + (rows ? "int __rjc_at = 4; " + element + "[][] __rjc_all = new " + element + "[__rjc_memory.getInt(0)][]; "
                            + "for (int __rjc_row = 0; __rjc_row < __rjc_all.length; __rjc_row++) { " + element + "[] __rjc_each = new " + element
                            + "[__rjc_memory.getInt(__rjc_at)]; __rjc_at += 4; " + fill + " __rjc_all[__rjc_row] = __rjc_each; } return __rjc_all;"
                    : "int __rjc_at = 0; " + element + "[] __rjc_each = new " + element + "[__rjc_bytes.length / " + bytes[0] + "]; " + fill + " return __rjc_each;");
        }

        private String decodedElement(TypeMirror type, int[] offset) {
            if (Primitive.from(type.getKind()) instanceof Primitive primitive) {
                String read = "__rjc_memory.get" + accessor(primitive) + "(__rjc_at + " + offset[0] + ")";
                offset[0] += primitive.bytes;
                return primitive == Primitive.BOOL ? "(" + read + " != 0)" : read;
            }
            var parts = new ArrayList<String>();
            for (var component : record(type).components()) parts.add(decodedElement(component.asType(), offset));
            return record(type).made(type.toString()) + String.join(", ", parts) + ")";
        }

        /** An array of library values, with each value given or made by the loop that must follow; null when the elements are no such values. */
        private Expr itemArray(NewArrayTree creation, ArrayType type, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (!(valueType(type.getComponentType()) instanceof RustValue element) || !element.owned() || element.rust().contains("&")) return null;
            var form = RustRegionSource.items(element);
            if (creation.getInitializers() == null) {
                if (creation.getDimensions().size() != 1) return null;
                requireFilled(creation);
                if (!element.initial().endsWith("::new()") && !element.initial().endsWith("::default()")) {
                    throw unsupported(creation, "native code has no first value for these elements: write them out, new T[] {a, b}");
                }
                return new StaticCall("__rjc_new_items", new Signature(form, List.of(Primitive.I32)),
                        List.of(PrimitiveSemantics.convert(scalar(creation.getDimensions().getFirst(), names, callees), Primitive.I32)), true);
            }
            var values = new ArrayList<Expr>();
            for (var value : creation.getInitializers()) {
                var local = ownedLocal(value, names);
                if (local != null && RustRegionSource.member(local)) throw unsupported(value, "a value that a field holds stays with its object");
                var given = local != null ? new Read(local) : scalar(value, names, callees);
                if (!element.equals(given.type())) {
                    throw unsupported(value, "an array of library values takes values that this method made: one that it received has one owner in native code");
                }
                values.add(given);
            }
            return new StaticCall("vec!", new Signature(form, values.stream().map(Expr::type).toList()), values, false, StaticCall.Moves.ALL);
        }

        /** Whether a body needs the lowering by statements: for a record pattern, a switch, or an array of library values. */
        private boolean statementsOnly(BlockTree body) {
            boolean[] found = {false};
            new com.sun.source.util.TreeScanner<Void, Void>() {
                @Override public Void visitInstanceOf(com.sun.source.tree.InstanceOfTree test, Void ignored) {
                    found[0] = true;
                    return null;
                }

                @Override public Void visitSwitchExpression(com.sun.source.tree.SwitchExpressionTree choice, Void ignored) {
                    found[0] = true;
                    return null;
                }

                @Override public Void visitAssignment(com.sun.source.tree.AssignmentTree assignment, Void ignored) {
                    found[0] = true;
                    return null;
                }

                @Override public Void visitCompoundAssignment(com.sun.source.tree.CompoundAssignmentTree assignment, Void ignored) {
                    found[0] = true;
                    return null;
                }

                @Override public Void visitUnary(UnaryTree unary, Void ignored) {
                    found[0] |= assigns(unary);
                    return super.visitUnary(unary, ignored);
                }

                // Its body is lowered on its own.
                @Override public Void visitLambdaExpression(com.sun.source.tree.LambdaExpressionTree lambda, Void ignored) { return null; }

                @Override public Void visitNewArray(NewArrayTree creation, Void ignored) {
                    if (creation.getType() != null || creation.getInitializers() != null) {
                        found[0] |= typeOf(creation) instanceof ArrayType type && valueType(type) instanceof RustValue items && !items.rust().contains("&");
                    }
                    return super.visitNewArray(creation, ignored);
                }
            }.scan(body, null);
            return found[0];
        }

        /** The element of an array: a value, or for an array of arrays the row, a Vec. Null for another type. */
        private Type elementType(TypeMirror mirror) {
            if (mirror instanceof ArrayType row) return elementType(row.getComponentType()) instanceof Type element ? new OwnedArray(element) : null;
            return columnar(mirror) ? null : inlineType(mirror);
        }

        private Type inlineType(TypeMirror mirror) {
            var primitive = Primitive.from(mirror.getKind());
            if (primitive != null) return primitive;
            var value = record(mirror);
            return value == null ? null : value.layout();
        }

        /** A method of the class made for a Rust file: a call of the file's function. */
        Kernel fileMethod(MethodTree method, ExecutableElement symbol, RustFile.Function function) {
            var parameters = new ArrayList<Local>();
            for (var parameter : symbol.getParameters()) {
                parameters.add(new Local("arg" + parameters.size(), carriedType(parameter.asType()) != null ? carriedType(parameter.asType()) : valueType(parameter.asType())));
            }
            if (parameters.size() > NativeSignature.MAX_SCALAR_PARAMETERS) throw unsupported(method, "too many native parameters");
            Type result = textResult(symbol) ? RustRegionSource.TEXT_RESULT
                    : symbol.getReturnType().getKind() == TypeKind.VOID ? UNIT : symbol.getReturnType().getKind().isPrimitive()
                    ? Primitive.from(symbol.getReturnType().getKind()) : helperType(symbol.getReturnType(), false);
            var signature = new Signature(result, parameters.stream().map(Local::type).toList());
            var call = new StaticCall(function.part() == null ? function.target() : function.partTarget(), signature, parameters.stream().<Expr>map(Read::new).toList(), true);
            return new Kernel(this, method, symbol, true, null, new ScalarRegion(signature, parameters, List.of(), call));
        }

        /** A sum over the one int[] that Java passes keeps its own form, which reads each element without a check. */
        Kernel method(MethodTree method, boolean packaged, boolean exported) {
            if (!exported || !packaged || !(element(method) instanceof ExecutableElement symbol) || ofObject(symbol)
                    || signature(symbol) != NativeSignature.READ_ONLY_INTS) return method(method, packaged, exported, true);
            try {
                var kernel = method(method, true, true, true);
                if (kernel.scalar() == null) return kernel;
            } catch (UnsupportedJava ignored) {
                // Compiled as any other method then.
            }
            calls.get(symbol).clear();
            return method(method, true, true, false);
        }

        private Kernel method(MethodTree method, boolean packaged, boolean exported, boolean reduction) {
            if (element(method) instanceof ExecutableElement member && ofObject(member)) {
                return objectMethod(method, member, exported);
            }
            if (exported && element(method) instanceof ExecutableElement returning && bundle(returning.getReturnType()) != null) {
                throw unsupported(method, "a native method returns no record that holds a shared array: the array is only lent to the call");
            }
            if (element(method) instanceof ExecutableElement made && made.getReturnType().getKind() == TypeKind.DECLARED
                    && !(exported && textResult(made)) && record(made.getReturnType()) == null && valueType(made.getReturnType()) instanceof RustValue) {
                if (exported) {
                    throw unsupported(method, "a native method that Java calls returns a primitive, a String, a record or nothing:"
                            + " only a private helper method returns another value of Rust's library");
                }
                if (!nulls.contains(made) && helperType(made.getReturnType(), false) == null) throw unsupported(method, BORROWED_HELPER);
            }
            if (!(element(method) instanceof ExecutableElement symbol)
                    || Primitive.from(symbol.getReturnType().getKind()) == null && !(exported && textResult(symbol))
                            && !(exported && receives(symbol.getReturnType()))
                            && !(exported && recordResult(symbol.getReturnType()) != null)
                            && symbol.getReturnType().getKind() != TypeKind.VOID
                            && !(!exported && (nulls.contains(symbol) || helperType(symbol.getReturnType(), false) != null))
                    || !symbol.getModifiers().contains(Modifier.STATIC)
                    || !Set.of(Modifier.PUBLIC, Modifier.PRIVATE, Modifier.STATIC, Modifier.FINAL).containsAll(symbol.getModifiers())
                    || !policyAnnotationsOnly(method.getModifiers()) || !method.getTypeParameters().isEmpty()
                    || !symbol.getThrownTypes().stream().allMatch(Lowering::unchecked) || method.getBody() == null || symbol.isVarArgs()
                    || !asciiIdentifier(method.getName().toString())) {
                throw unsupported(method, "expected a static primitive kernel with a supported signature");
            }
            texts.scan(method, this::element, this::typeOf);
            String rustName = rustNames.get(symbol);
            var parameters = symbol.getParameters();
            var signature = signature(symbol);
            if (reduction && signature == NativeSignature.READ_ONLY_INTS) {
                try {
                    return arrayBody(method, symbol, rustName, packaged, exported);
                } catch (UnsupportedJava unsupportedReduction) {
                    if (exported || !packaged) throw unsupportedReduction;
                    calls.get(symbol).clear();
                }
            }
            var array = arrayParameter(symbol);
            if (array != null && !(array.element() instanceof OwnedArray) && packaged && !exported && parameters.size() == 1 && signature == null
                    && symbol.getReturnType().getKind() == TypeKind.INT) {
                try {
                    return new Kernel(this, method, symbol, false,
                            sum(method, parameters.getFirst(), rustName, true, array.element(), calls.get(symbol)), null);
                } catch (UnsupportedJava unsupportedReduction) {
                    calls.get(symbol).clear();
                }
            }
            if (ownedArrayEntry(method, symbol, packaged, exported)) {
                var region = ownedArray(method, symbol);
                if (region != null) return region;
            }
            boolean stableHelper = packaged && !exported && array != null;
            for (var parameter : parameters) {
                if (parameter.asType().toString().matches("java\\.(util\\.Collection|lang\\.Iterable)<.*")) {
                    throw unsupported(method, "a Collection or an Iterable may be any class, and native code has one form for each: take a List, a Set or a Queue");
                }
            }
            if (!stableHelper && parameters.stream().anyMatch(p -> Primitive.from(p.asType().getKind()) == null
                    && !(exported && packaged && lentArray(p.asType()))
                    && RustRegionSource.SliceParameter.of(valueType(p.asType())) == null
                    && !nulls.contains(p) && (exported ? carriedType(p.asType()) : helperType(p.asType(), true)) == null)) {
                throw unsupported(method, exported
                        ? "a native method takes primitives, arrays of numbers or char (such as int[]) and slices of them (such as SliceI32, SliceMutF64), a SharedView or SharedArray"
                                + " of a primitive or of a record, and records of these, all with their source in the native scope"
                        : "a native helper takes primitives, slices, records, shared arrays and Rust library values");
            }
            if (exported && parameters.size() > NativeSignature.MAX_SCALAR_PARAMETERS) {
                throw unsupported(method, "too many native scalar parameters for the FFM binding");
            }
            if (exported && method.getBody().getStatements().isEmpty()) {
                throw unsupported(method, "expected a supported scalar or int[] kernel");
            }
            var statements = method.getBody().getStatements();
            var names = tables.names();
            for (int index = 0; index < parameters.size(); index++) {
                var parameter = parameters.get(index);
                Type type = nulls.contains(parameter) ? boxType(parameter.asType()) : stableHelper && index == array.index() ? new Slice(array.element(), true, writesArray(parameter))
                        : parameter.asType().getKind().isPrimitive() ? Primitive.from(parameter.asType().getKind())
                        : exported && lentArray(parameter.asType()) ? parameterType(parameter)
                        : carriedType(parameter.asType()) != null ? carriedType(parameter.asType())
                        : RustRegionSource.SliceParameter.of(valueType(parameter.asType())) != null || exported
                        ? valueType(parameter.asType()) : parameterType(parameter);
                names.put(parameter, new Local("arg" + index, type));
            }
            var parameterLocals = Bundle.flat(names.values());
            var callees = calls.get(symbol);
            // A String result is an owned Rust String, made from the returned &str while the locals it
            // may borrow still live; the export hands its UTF-8 to the binding.
            Type resultType = nulls.contains(symbol) ? boxType(symbol.getReturnType()) : textResult(symbol) && (exported || givesText(symbol)) ? RustRegionSource.TEXT_RESULT
                    : symbol.getReturnType().getKind().isPrimitive() ? Primitive.from(symbol.getReturnType().getKind())
                    : symbol.getReturnType().getKind() == TypeKind.VOID ? UNIT : helperType(symbol.getReturnType(), false);
            ScalarBody body;
            boolean owned = resultType != RustRegionSource.TEXT_RESULT && resultType instanceof RustValue given && given.owned()     // a value given away: the other lowering moves it
                    || resultType instanceof OwnedArray;
            if (!owned && !JavaCollections.boxed(resultType) && !holdsNull(method) && !statementsOnly(method.getBody()) && !statements.isEmpty() && statements.getLast() instanceof ReturnTree ret && statements.subList(0, statements.size() - 1).stream()
                    .allMatch(statement -> statement instanceof VariableTree local && local.getInitializer() != null
                            && !(element(local).asType() instanceof ArrayType && !(local.getInitializer() instanceof NewArrayTree || local.getInitializer() instanceof MethodInvocationTree)))) {
                var locals = lowerLocals(statements, names, callees);
                var value = scalar(ret.getExpression(), names, callees);
                var result = resultType instanceof Primitive primitive ? PrimitiveSemantics.convert(value, primitive)
                        : resultType == RustRegionSource.TEXT_RESULT ? RustRegionSource.ownText(value)
                        : resultType.equals(value.type()) ? value : null;
                if (result == null) throw unsupported(ret, resultType == RustRegionSource.TEXT_RESULT
                        ? "a native method that returns a String returns a string" : "the returned value must have the method's type");
                var typedSignature = new Signature(resultType, parameterLocals.stream().map(Local::type).toList());
                body = new ScalarRegion(typedSignature, parameterLocals, locals, result);
            } else {
                body = new JavaScalarControlFlow(names, this::element,
                        (expression, bindings) -> scalar(expression, bindings, callees), this::unsupported,
                        resultType, this::localType, "").lines(this::line).writers(this::writesArray).replacing(this::replacesField).matched(matched, this::typeOf).elements(this::elementOf).boxes(boxes(callees), loops).texts(texts::owns).lower(method.getBody());
            }
            return new Kernel(this, method, symbol, exported, null, body);
        }

        /** The entry that makes one array of its length parameter; null for an array of records it does not fill as this form needs. */
        private Kernel ownedArray(MethodTree method, ExecutableElement symbol) {
            var statements = method.getBody().getStatements();
            var length = symbol.getParameters().getFirst();
            var local = (VariableTree) statements.getFirst();
            var creation = (NewArrayTree) local.getInitializer();
            if (creation.getDimensions().size() != 1 || !reference(creation.getDimensions().getFirst(), length)
                    || !(element(local).asType() instanceof ArrayType array)) {
                throw unsupported(local, "expected a single fresh array sized by the entry parameter");
            }
            var storage = element(local);
            Type component = inlineType(array.getComponentType());
            if (component == null) throw unsupported(local, "native array requires an inline value type");
            var size = new Local("size", Primitive.I32);
            var values = new Local("values", new OwnedArray(component));
            try {
                var callees = new ArrayList<ExecutableElement>();
                var fast = completeArray(method, storage, length, size, values, record(array.getComponentType()), callees);
                calls.get(symbol).addAll(callees);
                return new Kernel(this, method, symbol, true, null, null, fast);
            } catch (UnsupportedJava unsupportedFill) {
                // An array of records is lowered as any other method, which proves that it is filled before it is read.
                if (!(component instanceof Primitive)) return null;
            }
            var graph = new JavaScalarControlFlow(orderedInputs(length, size, storage, values), this::element,
                    (expression, names) -> scalar(expression, names, calls.get(symbol)), this::unsupported,
                    Primitive.I32, this::localType).lines(this::line).writers(this::writesArray).replacing(this::replacesField).matched(matched, this::typeOf).elements(this::elementOf).boxes(boxes(calls.get(symbol)), loops).texts(texts::owns).lower(statements.subList(1, statements.size()));
            return new Kernel(this, method, symbol, true, null, graph);
        }

        private static Map<Element, Local> orderedInputs(Element length, Local size, Element storage, Local values) {
            var inputs = new LinkedHashMap<Element, Local>();
            inputs.put(length, size);
            inputs.put(storage, values);
            return inputs;
        }

        private OwnedRegion completeArray(MethodTree method, Element storage, Element length, Local size, Local values,
                                     NativeRecord representation, Collection<ExecutableElement> callees) {
            var statements = method.getBody().getStatements();
            if ((statements.size() != 2 && statements.size() != 3) || !(statements.getLast() instanceof ReturnTree result)
                    || !(result.getExpression() instanceof MethodInvocationTree call)
                    || !(element(call) instanceof ExecutableElement consumer)) {
                throw unsupported(method, "expected a fresh length-sized array, optional full-array fill, and one return through a read-only array helper");
            }
            Type component = ((OwnedArray) values.type()).element();
            var parameter = arrayParameter(consumer);
            if (parameter == null || writesArray(consumer.getParameters().get(parameter.index())) || !component.equals(parameter.element())
                    || !reference(call.getArguments().get(parameter.index()), storage)
                    || component instanceof ValueRecord && statements.size() != 3) {
                throw unsupported(method, "native arrays require a matching read-only helper and a complete fill for records");
            }
            // The complete fill writes each element before any code can read the array.
            Initialization initialize = statements.size() == 2 ? Zeroed.PRIMITIVES
                    : arrayFill(statements.get(1), length, size, storage, values, representation, callees);
            return new OwnedRegion(size, values, initialize, scalar(call, Map.of(storage, values, length, size), callees));
        }

        private FullFill arrayFill(Tree statement, Element length, Local size, Element storage, Local values, NativeRecord representation,
                                   Collection<ExecutableElement> callees) {
            if (!(statement instanceof ForLoopTree loop)
                    || loop.getInitializer().size() != 1 || !(loop.getInitializer().getFirst() instanceof VariableTree counter)
                    || element(counter).asType().getKind() != TypeKind.INT
                    || !(counter.getInitializer() instanceof LiteralTree zero) || !Integer.valueOf(0).equals(zero.getValue())
                    || !(loop.getCondition() instanceof BinaryTree bound) || bound.getKind() != Tree.Kind.LESS_THAN
                    || !reference(bound.getLeftOperand(), element(counter)) || !reference(bound.getRightOperand(), length)
                    || loop.getUpdate().size() != 1 || !increment(loop.getUpdate().getFirst().getExpression(), element(counter), true)) {
                throw unsupported(statement, "expected a fill loop that visits exactly indices 0 through length - 1");
            }
            Tree body = loop.getStatement();
            if (body instanceof BlockTree block && block.getStatements().size() == 1) body = block.getStatements().getFirst();
            if (!(body instanceof ExpressionStatementTree expression) || !(expression.getExpression() instanceof AssignmentTree assignment)
                    || !(assignment.getVariable() instanceof ArrayAccessTree access)
                    || !reference(access.getExpression(), storage) || !reference(access.getIndex(), element(counter))) {
                throw unsupported(body, "expected a single write to the fresh array at the loop index");
            }
            var index = new Local("index", Primitive.I32);
            var names = Map.of(length, size, element(counter), index);
            var target = new Place(values).project(new Index(new Read(index)));
            Expr value = representation == null
                    ? PrimitiveSemantics.convert(scalar(assignment.getExpression(), names, callees), (Primitive) target.type())
                    : constructRecord(assignment.getExpression(), representation, names, callees);
            return new FullFill(target, value);
        }

        private Kernel arrayBody(MethodTree method, ExecutableElement symbol, String rustName, boolean packaged, boolean exported) {
            var input = symbol.getParameters().getFirst();
            var statements = method.getBody().getStatements();
            if (!statements.isEmpty() && statements.getLast() instanceof ReturnTree ret
                    && statements.subList(0, statements.size() - 1).stream().allMatch(tree -> tree instanceof VariableTree)) {
                var callees = calls.get(symbol);
                var names = new LinkedHashMap<Element, Local>();
                names.put(input, new Local("values", new Slice(Primitive.I32)));
                var locals = lowerLocals(statements, names, callees);
                Expr expression = PrimitiveSemantics.convert(scalar(ret.getExpression(), names, callees), Primitive.I32);
                if (callees.stream().filter(target -> signature(target) == NativeSignature.READ_ONLY_INTS).count() > 1) {
                    throw unsupported(ret, "native region may traverse its input array only once");
                }
                var parameter = names.get(input);
                var region = new ScalarRegion(new Signature(Primitive.I32, List.of(parameter.type())),
                        List.of(parameter), locals, expression);
                return new Kernel(this, method, symbol, exported, null, region);
            }
            String code = sum(method, input, rustName, packaged, Primitive.I32, calls.get(symbol));
            return new Kernel(this, method, symbol, exported,
                    !packaged ? code + sliceBridge(method.getName().toString(), rustName) : code, null);
        }

        private List<Let> lowerLocals(List<? extends Tree> statements, Map<Element, Local> names,
                                      Collection<ExecutableElement> callees) {
            var locals = new ArrayList<Let>();
            for (int index = 0; index < statements.size() - 1; index++) {
                if (!(statements.get(index) instanceof VariableTree local) || local.getInitializer() == null
                        || !local.getModifiers().getAnnotations().isEmpty()) {
                    throw unsupported(statements.get(index), "expected an initialized local before the native return");
                }
                var symbol = element(local);
                if (sharedArray(symbol.asType())) {
                    var array = sharedLocal(local.getInitializer(), names);
                    if (array == null) throw unsupported(local, "a local shared array names one that the method received");
                    names.put(symbol, array);
                    continue;
                }
                var representation = record(symbol.asType());
                var type = inlineType(symbol.asType());
                if (type == null) type = localType(symbol.asType());
                if (type == null) {
                    throw unsupported(local, "native locals require a primitive, a Rust library value or a fresh enrolled record");
                }
                var binding = new Local("local" + index, type);
                Expr value = type instanceof Primitive primitive
                        ? PrimitiveSemantics.convert(scalar(local.getInitializer(), names, callees), primitive)
                        : type instanceof RustValue || type instanceof OwnedArray ? scalar(local.getInitializer(), names, callees)
                        : recordValue(local.getInitializer(), representation, names, callees);
                requireOwnName(value, type, local.getInitializer(), this::unsupported);
                if (value instanceof Borrow borrow && !(borrow.array() instanceof Read)) {
                    // SliceI32.of(a, b): the array without a name gets a local, which outlives the slice's.
                    var array = new Local("array" + index, borrow.array().type());
                    locals.add(new Let(array, borrow.array()));
                    value = new Borrow(new Read(array), borrow.type());
                }
                var text = RustRegionSource.unnamedText(value);
                if (text != null) {
                    // The same for the text of a String without a name.
                    var string = new Local("string" + index, text.type());
                    locals.add(new Let(string, text));
                    value = RustRegionSource.textOf(new Read(string));
                }
                // Java's type does not tell an iterator from a reborrow of one (byRef): the value does.
                if (value instanceof StaticCall call && RustIntrinsic.chained(call.target())) throw unsupported(local, LENT_RECEIVER);
                if (value.type() instanceof RustValue given && !given.equals(type) && (given.reborrows(type) || given.lentFrom(type))) binding = new Local(binding.name(), given);
                // An array local has the form of its array: [T; N] or a Vec.
                if (type instanceof OwnedArray && value.type() instanceof OwnedArray made) binding = new Local(binding.name(), made);
                locals.add(new Let(binding, value));
                names.put(symbol, binding);
            }
            return locals;
        }

        /** A component of a record: a String is seen where it is. */
        private static Expr component(Place place) {
            return !place.type().equals(ValueRecord.TEXT) ? new Read(place)
                    : new StaticCall("RjcText::view", new Signature(NativeIr.Text.TYPE, List.of(ValueRecord.TEXT)), List.of(new Read(place)), false, StaticCall.Moves.ALL);
        }

        /** The equals, hashCode and toString that Java gives a record (JavaForms.given); null for any other expression. */
        private Expr recordMethod(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (!(expression instanceof MethodInvocationTree call) || !(call.getMethodSelect() instanceof MemberSelectTree select)
                    || !(record(typeOf(select.getExpression())) instanceof NativeRecord whole)) return null;
            var layout = whole.layout();
            String name = select.getIdentifier().toString();
            if (name.equals("equals") && call.getArguments().size() == 1) {
                var other = call.getArguments().getFirst();
                if (record(typeOf(other)) != whole) throw unsupported(call, "this is false in Java for every value: " + typeOf(other) + " is another type than " + typeOf(select.getExpression()));
                if (mayBeNull(other)) throw unsupported(other, "native code compares with a value here, and this may be null: test for null first");
                return new StaticCall("(|one: " + layout.name() + ", other: " + layout.name() + "| RjcElement::same(&one, &other))", new Signature(Primitive.BOOL, List.of(layout, layout)),
                        List.of(recordValue(select.getExpression(), whole, names, callees), recordValue(other, whole, names, callees)));
            }
            if (!call.getArguments().isEmpty()) return null;
            if (name.equals("hashCode")) {
                return new StaticCall("(|one: " + layout.name() + "| RjcElement::hash_code(&one))", new Signature(Primitive.I32, List.of(layout)), List.of(recordValue(select.getExpression(), whole, names, callees)));
            }
            return name.equals("toString") ? TextJoins.join(List.of(recordValue(select.getExpression(), whole, names, callees))) : null;
        }

        private Construct constructRecord(ExpressionTree expression, NativeRecord representation, Map<Element, Local> names,
                                       Collection<ExecutableElement> callees) {
            if (!(expression instanceof NewClassTree creation) || creation.getClassBody() != null
                    || creation.getEnclosingExpression() != null || !(element(creation) instanceof ExecutableElement constructor)
                    || record(constructor.getEnclosingElement().asType()) != representation
                    || creation.getArguments().size() != representation.components().size()) {
                throw unsupported(expression, "expected a fresh record constructed with its default canonical constructor");
            }
            var fields = new ArrayList<Expr>();
            for (int index = 0; index < creation.getArguments().size(); index++) {
                var argument = creation.getArguments().get(index);
                var nested = record(representation.components().get(index).asType());
                if (representation.layout().fields().get(index).equals(ValueRecord.TEXT)) {
                    if (TextJoins.bare(argument).getKind() == Tree.Kind.NULL_LITERAL || mayBeNull(argument)) {
                        throw unsupported(argument, "the String of a record is never null in native code: test for null first, and give another text");
                    }
                    var text = scalar(argument, names, callees);
                    fields.add(new StaticCall("RjcText::from", new Signature(ValueRecord.TEXT, List.of(text.type())), List.of(text)));
                    continue;
                }
                if (JavaShared.is(representation.layout().fields().get(index))) {
                    if (TextJoins.bare(argument).getKind() == Tree.Kind.NULL_LITERAL || mayBeNull(argument)) throw unsupported(argument, "the collection of a record is never null in native code: give an empty one");
                    fields.add(scalar(argument, names, callees));
                    continue;
                }
                fields.add(nested == null
                        ? PrimitiveSemantics.convert(scalar(argument, names, callees), (Primitive) representation.layout().fields().get(index))
                        : recordValue(argument, nested, names, callees));
            }
            return new Construct(representation.layout(), fields);
        }

        private String sum(MethodTree method, Element input, String rustName, boolean packaged, Type component,
                           Collection<ExecutableElement> callees) {
            var statements = method.getBody().getStatements();
            if ((statements.size() != 3 && statements.size() != 4) || !(statements.getFirst() instanceof VariableTree accumulator)
                    || !(accumulator.getInitializer() instanceof LiteralTree zero) || !Integer.valueOf(0).equals(zero.getValue())
                    || element(accumulator).asType().getKind() != TypeKind.INT
                    || !(statements.getLast() instanceof ReturnTree result) || !reference(result.getExpression(), element(accumulator))) {
                throw unsupported(method, "expected a zero-initialized sum over the array parameter");
            }
            var item = new Local("value", component);
            var loop = statements.get(statements.size() - 2);
            Expr contribution;
            if (statements.size() == 3 && loop instanceof EnhancedForLoopTree enhanced) {
                var variable = element(enhanced.getVariable());
                if (!reference(enhanced.getExpression(), input) || !component.equals(inlineType(variable.asType()))) {
                    throw unsupported(loop, "expected an element local with the array's component type");
                }
                var value = accumulatorAddition(enhanced.getStatement(), element(accumulator));
                if (component == Primitive.I32 && !reference(value, variable)) throw unsupported(loop, "expected accumulator += element");
                contribution = scalar(value, Map.of(variable, item), callees);
                if (contribution.type() != Primitive.I32) {
                    throw unsupported(value, "native int reduction requires an int contribution");
                }
            } else {
                if (component != Primitive.I32) throw unsupported(loop, "this array requires an enhanced-for traversal");
                checkIndexedReduction(statements, loop, input, element(accumulator));
                contribution = new Read(item);
            }
            return RustRegionSource.reduce(rustName, packaged, new Reduction(new Local("values", new Slice(component)), item, contribution));
        }

        private ExpressionTree accumulatorAddition(Tree body, Element accumulator) {
            if (body instanceof BlockTree block && block.getStatements().size() == 1) body = block.getStatements().getFirst();
            if (!(body instanceof ExpressionStatementTree statement)
                    || !(statement.getExpression() instanceof CompoundAssignmentTree addition)
                    || addition.getKind() != Tree.Kind.PLUS_ASSIGNMENT
                    || !reference(addition.getVariable(), accumulator)) {
                throw unsupported(body, "expected one wrapping addition to the accumulator");
            }
            return addition.getExpression();
        }

        private void checkIndexedReduction(List<? extends Tree> statements, Tree loop, Element input, Element accumulator) {
            VariableTree counter;
            ExpressionTree condition;
            ExpressionTree increment;
            Tree body;
            boolean whileLoop = loop instanceof WhileLoopTree;
            if (statements.size() == 3 && loop instanceof ForLoopTree indexed && indexed.getInitializer().size() == 1
                    && indexed.getInitializer().getFirst() instanceof VariableTree declared && indexed.getUpdate().size() == 1) {
                counter = declared;
                condition = indexed.getCondition();
                increment = indexed.getUpdate().getFirst().getExpression();
                body = indexed.getStatement();
            } else if (statements.size() == 4 && loop instanceof WhileLoopTree indexed
                    && statements.get(1) instanceof VariableTree declared) {
                counter = declared;
                condition = indexed.getCondition();
                increment = null;
                body = indexed.getStatement();
            } else {
                throw unsupported(loop, "expected a complete forward array traversal");
            }
            var index = element(counter);
            while (condition instanceof ParenthesizedTree grouped) condition = grouped.getExpression();
            if (index.asType().getKind() != TypeKind.INT || !(counter.getInitializer() instanceof LiteralTree zero)
                    || !Integer.valueOf(0).equals(zero.getValue())
                    || !(condition instanceof BinaryTree bound) || bound.getKind() != Tree.Kind.LESS_THAN
                    || !reference(bound.getLeftOperand(), index) || !(bound.getRightOperand() instanceof MemberSelectTree length)
                    || !length.getIdentifier().contentEquals("length") || !reference(length.getExpression(), input)) {
                throw unsupported(loop, "expected an index from zero up to the same array length");
            }
            if (!(accumulatorAddition(body, accumulator) instanceof ArrayAccessTree access)
                    || !reference(access.getExpression(), input)
                    || !(whileLoop ? increment(access.getIndex(), index, false)
                            : reference(access.getIndex(), index) && increment(increment, index, true))) {
                throw unsupported(loop, "expected one read at the current index and one increment per iteration");
            }
        }

        private boolean increment(ExpressionTree expression, Element index, boolean allowPrefix) {
            return expression instanceof UnaryTree step && reference(step.getExpression(), index)
                    && (step.getKind() == Tree.Kind.POSTFIX_INCREMENT
                            || allowPrefix && step.getKind() == Tree.Kind.PREFIX_INCREMENT);
        }

        private String sliceBridge(String method, String rustName) {
            return """

                    // Safety: the caller owns one initialized, read-only-for-this-call allocation
                    // containing len native-endian i32s. It keeps that allocation live until return.
                    #[no_mangle]
                    pub unsafe extern "C" %s {
                        const INVALID: i64 = %d;
                        if len == 0 {
                            return i64::from(%s(&[]));
                        }
                        let Ok(count) = usize::try_from(len) else { return INVALID };
                        let Some(bytes) = count.checked_mul(core::mem::size_of::<i32>()) else { return INVALID };
                        if data.is_null() || !data.is_aligned() || bytes > isize::MAX as usize
                            || data.addr().checked_add(bytes).is_none() {
                            return INVALID;
                        }
                        // The Java binding holds the confined allocation and exposes no segment aliases.
                        let values = unsafe { core::slice::from_raw_parts(data, count) };
                        i64::from(%s(values))
                    }
                    """.formatted(NativeSignature.READ_ONLY_INTS.rustDeclaration(method, "data", "len"),
                            NativeSignature.INVALID_SLICE, rustName, rustName);
        }

        private Place recordProjection(ExpressionTree expression, Map<Element, Local> names,
                                       Collection<ExecutableElement> callees) {
            if (expression instanceof ParenthesizedTree grouped) return recordProjection(grouped.getExpression(), names, callees);
            if (expression instanceof IdentifierTree || JavaScalarControlFlow.thisField(expression)) {
                var local = names.get(element(expression));
                return local != null && local.type() instanceof ValueRecord ? new Place(local) : null;
            }
            var otherField = objectField(expression, names);
            if (otherField != null) return otherField.type() instanceof ValueRecord ? new Place(otherField) : null;
            if (expression instanceof ArrayAccessTree access
                    && record(trees.getTypeMirror(TreePaths.of(unit, access))) != null) {
                return indexedPlace(access, names, callees);
            }
            var element = sharedElement(expression, names, callees);
            if (element != null) return element;
            var column = columnAccess(expression, names);
            if (column != null) {
                return column.columns().type() instanceof Slice ? new Place(column.columns()).project(new Index(columnIndex(column.get(), names, callees))) : null;
            }
            var component = component(expression, names);
            if (component != null) return component.type() instanceof ValueRecord ? new Place(component) : null;
            if (expression instanceof MethodInvocationTree call && call.getMethodSelect() instanceof MemberSelectTree select
                    && call.getArguments().isEmpty()) {
                var representation = record(trees.getTypeMirror(TreePaths.of(unit, select.getExpression())));
                if (representation == null) return null;
                var target = element(call);
                for (int index = 0; index < representation.components().size(); index++) {
                    if (representation.accessor(index, target)) {
                        var receiver = recordProjection(select.getExpression(), names, callees);
                        return receiver == null ? null : receiver.project(new Field(index));
                    }
                }
            }
            return null;
        }

        private Expr scalar(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (expression instanceof ParenthesizedTree grouped) return scalar(grouped.getExpression(), names, callees);
            if (required(expression) instanceof ExpressionTree given) return scalar(given, names, callees);
            if (crossing(expression, names, callees) instanceof Expr crossed) return crossed;
            if (field(expression, names, callees) instanceof Expr read) return value(read);
            if (matched.get(expression) instanceof Expr before) return value(before);
            // An element of a String[] is only looked at: no copy of it.
            if (expression instanceof ArrayAccessTree access && textArray(typeOf(access.getExpression()))) return javaText(expression, names, callees);
            if (expression instanceof IdentifierTree name && loops.containsKey(element(name))) return keptEntry(name, names);
            if (holdsBox(expression)) return value(boxed(expression, names, callees));
            if (expression instanceof com.sun.source.tree.SwitchExpressionTree) {
                throw unsupported(expression, "a switch expression is used in native code in an if, a return, an assignment or a declaration, not in a loop's condition or a lambda without a block");
            }
            // get of a Columnar element: the same struct, which from here on is an object with methods.
            if (expression instanceof MethodInvocationTree && columnar(typeOf(expression))) {
                return JavaScalarControlFlow.object(recordValue(expression, record(typeOf(expression)), names, callees), valueType(typeOf(expression)));
            }
            if (expression instanceof MethodInvocationTree call && call.getMethodSelect() instanceof MemberSelectTree select && TextJoins.bare(select.getExpression()) instanceof IdentifierTree name
                    && names.get(element(name)) instanceof Local caught && JavaScalarControlFlow.caught(caught)) {
                if (!select.getIdentifier().contentEquals("getMessage")) {
                    throw unsupported(call, "native code can throw a caught exception again (throw e;) and read its getMessage(), nothing else of it");
                }
                return RustRegionSource.textOf(new StaticCall("__rjc_caught_message", new Signature(RustRegionSource.TEXT_RESULT, List.of(caught.type())), List.of(new Read(caught)), true));
            }
            if (TextJoins.joins(expression, this::typeOf)) return joined(expression, names, callees);
            if (expression instanceof MethodInvocationTree call && element(call) instanceof ExecutableElement target && TextJoins.converts(target)) {
                var given = PrimitiveSemantics.convert(scalar(call.getArguments().getFirst(), names, callees), Primitive.from(target.getParameters().getFirst().asType().getKind()));
                return TextJoins.join(List.of(given));
            }
            var ofText = javaText(expression, names, callees);
            if (ofText != null) return ofText;
            if (expression instanceof LiteralTree literal && literal.getKind() == Tree.Kind.STRING_LITERAL) {
                try {
                    return new Text((String) literal.getValue());
                } catch (InvalidIr invalid) {
                    throw unsupported(expression, invalid.getMessage());
                }
            }
            // An array that a private method of an object made is the result of a call as any other, below.
            boolean ownMethod = expression instanceof MethodInvocationTree own && element(own) instanceof ExecutableElement given && rustNames.containsKey(given) && ofObject(given);
            if (!ownMethod && typeOf(expression) instanceof ArrayType array) {
                if (!(valueType(array) instanceof RustValue)) return arrayValue(expression, array, names, callees);
                var made = expression instanceof NewArrayTree creation ? itemArray(creation, array, names, callees) : rustLibrary(expression, names, callees);
                if (made == null && textArray(array)) made = helperCall(expression, names, callees);
                // A String[] that this method received goes on to the next one.
                if (made == null && textArray(array) && (expression instanceof IdentifierTree || JavaScalarControlFlow.thisField(expression)) && names.get(element(expression)) instanceof Local held && JavaTexts.array(held.type())) made = new Read(held);
                if (made != null) return made;
                throw unsupported(expression, "an array of library values, Places or slices has one local in native code: read its elements, but do not copy the reference");
            }
            // An element or the length of an array of references (getDisjointMut).
            if (expression instanceof ArrayAccessTree access && referenceArray(access.getExpression(), names) instanceof Local array) {
                return RustRegionSource.arrayElement(array, valueType(typeOf(access)),
                        PrimitiveSemantics.convert(scalar(access.getIndex(), names, callees), Primitive.I32));
            }
            if (expression instanceof MemberSelectTree select && select.getIdentifier().contentEquals("length")
                    && referenceArray(select.getExpression(), names) instanceof Local array) {
                return RustRegionSource.arrayLength(array);
            }
            var otherField = objectField(expression, names);
            if (otherField != null) return new Read(otherField);
            if (expression instanceof IdentifierTree || JavaScalarControlFlow.thisField(expression)) {
                var symbol = element(expression);
                var local = names.get(symbol);
                if (local != null && local.type() instanceof Primitive type && symbol instanceof VariableElement variable) {
                    var constant = variable.getConstantValue();
                    if (constant != null) return new Constant(type, constant);
                }
                if (local != null && local.type().equals(RustRegionSource.TEXT_RESULT) && TextJoins.text(symbol.asType())) return RustRegionSource.textOf(new Read(local));
                if (local != null && local.type() instanceof RustValue value && value.owned()) {
                    throw unsupported(expression, "an owned Rust value such as a Vec has one local in native code: "
                            + "call its methods or return it from a helper method, but do not copy or compare it");
                }
                if (local != null && (local.type() instanceof Primitive || local.type() instanceof RustValue
                        || sharedArray(typeOf(expression)))) return new Read(local);
            }
            // A compile-time constant field of any class (JLS 4.12.4, 13.1: javac folds it into the
            // reader, so no class is loaded and nothing runs): Double.NaN, Integer.MAX_VALUE, a
            // String constant. javac's attribution gives the value, typed as the field.
            if ((expression instanceof IdentifierTree || expression instanceof MemberSelectTree)
                    && element(expression) instanceof VariableElement field && field.getKind() == ElementKind.FIELD
                    && field.getModifiers().contains(Modifier.STATIC) && field.getModifiers().contains(Modifier.FINAL)
                    && field.getConstantValue() != null) {
                var type = Primitive.from(field.asType().getKind());
                try {
                    if (type != null) return new Constant(type, field.getConstantValue());
                    if (field.getConstantValue() instanceof String text) return new Text(text);
                } catch (InvalidIr invalid) {
                    throw unsupported(expression, invalid.getMessage());
                }
            }
            if (expression instanceof MethodInvocationTree) {
                var component = component(expression, names);
                if (component != null && (component.type() instanceof Primitive || component.type() instanceof Slice
                        || sharedColumns(typeOf(expression)))) return new Read(component);
            }
            if (expression instanceof MethodInvocationTree call && call.getMethodSelect() instanceof MemberSelectTree select
                    && element(call) instanceof ExecutableElement method && sharedColumns(method.getEnclosingElement().asType())
                    && !select.getIdentifier().contentEquals("get")) {
                return columnMethod(call, select, names, callees);
            }
            if (expression instanceof MethodInvocationTree call && element(call) instanceof ExecutableElement method
                    && sharedIds(method.getEnclosingElement().asType())) {
                var ids = call.getMethodSelect() instanceof MemberSelectTree select ? component(select.getExpression(), names) : null;
                boolean row = method.getSimpleName().contentEquals("row");
                if (ids == null || !row && !method.getSimpleName().contentEquals("key")) {
                    throw unsupported(call, "native code uses shared ids through the parameter that received them, with row and key");
                }
                var table = Bundle.part(ids, row ? 0 : 1);
                Type given = row ? Primitive.I64 : Primitive.I32;
                return new StaticCall(row ? "__rjc_ids_row" : "__rjc_ids_key", new Signature(row ? Primitive.I32 : Primitive.I64, List.of(table.type(), given)),
                        List.of(new Read(table), PrimitiveSemantics.convert(scalar(call.getArguments().getFirst(), names, callees), (Primitive) given)), !row);
            }
            if (expression instanceof MethodInvocationTree call && sharedArray(element(call), null) && !sharedArray(element(call), "get")) {
                var array = call.getMethodSelect() instanceof MemberSelectTree select ? sharedLocal(select.getExpression(), names) : null;
                if (array != null && sharedArray(element(call), "length")) return new ArrayLength(array);
                if (array != null && array.type() instanceof Slice elements) {
                    var slice = sharedSlice(call, array, elements, names, callees);
                    if (slice != null) return slice;
                }
                throw unsupported(call, "native code uses a shared array through its parameter, with get, length, the statement set, "
                        + "and Rust's slice functions " + SharedSlices.names());
            }
            // An element of a primitive array: javac types it as the box, but it is never null.
            var shared = sharedElement(expression, names, callees);
            if (shared != null && shared.type() instanceof Primitive) return new Read(shared);
            var library = rustLibrary(expression, names, callees);
            if (library != null) return library;
            var collection = javaCollection(expression, names, callees);
            if (collection != null) return value(collection);
            var java = javaLibrary(expression, names, callees);
            if (java != null) return java;
            var helper = helperCall(expression, names, callees);
            if (helper != null) return helper;
            if (shared().contains(typeOf(expression)) && recordProjection(expression, names, callees) instanceof Place whole && JavaShared.is(whole.type())) return new Read(whole);
            if (TextJoins.text(typeOf(expression)) && recordProjection(expression, names, callees) instanceof Place text && text.type().equals(ValueRecord.TEXT)) return component(text);
            var ofRecord = recordMethod(expression, names, callees);
            if (ofRecord != null) return ofRecord;
            // f(x).a(): a component of a record that has no name.
            if (expression instanceof MethodInvocationTree call && call.getArguments().isEmpty() && call.getMethodSelect() instanceof MemberSelectTree select
                    && record(typeOf(select.getExpression())) instanceof NativeRecord whole && recordProjection(expression, names, callees) == null) {
                for (int index = 0; index < whole.components().size(); index++) {
                    if (!whole.accessor(index, element(call))) continue;
                    if (whole.layout().fields().get(index).equals(ValueRecord.TEXT)) {
                        return RustRegionSource.textOf(new StaticCall("(|value: " + whole.layout().name() + "| String::from(value.field" + index + ".view()))",
                                new Signature(RustRegionSource.TEXT_RESULT, List.of(whole.layout())), List.of(recordValue(select.getExpression(), whole, names, callees))));
                    }
                    var component = whole.layout().fields().get(index);
                    if (!(component instanceof Primitive) && !JavaShared.is(component)) continue;
                    return new StaticCall("(|value: " + whole.layout().name() + "| value.field" + index + ")", new Signature(component, List.of(whole.layout())),
                            List.of(recordValue(select.getExpression(), whole, names, callees)));
                }
            }
            // `new` of a native object class in native code.
            if (expression instanceof NewClassTree creation && element(creation) instanceof ExecutableElement constructor
                    && objects.containsKey(constructor.getEnclosingElement()) && rustNames.containsKey(constructor)) {
                if (creation.getClassBody() != null || creation.getEnclosingExpression() != null) {
                    throw unsupported(creation, "a native object is created with its constructor and no class body");
                }
                var arguments = new ArrayList<Expr>();
                var parameters = new ArrayList<Type>();
                for (int index = 0; index < creation.getArguments().size(); index++) {
                    var type = Primitive.from(constructor.getParameters().get(index).asType().getKind());
                    if (type == null) {
                        var parameter = constructor.getParameters().get(index);
                        var declared = parameter.asType();
                        var argument = creation.getArguments().get(index);
                        if (mayBeNull(argument)) throw unsupported(argument, NULL_OUTSIDE);
                        var wanted = declared instanceof ArrayType ? parameterType(parameter) : carriedType(declared) != null ? carriedType(declared) : valueType(declared);
                        var value = wanted instanceof Slice slice ? arrayArgument(argument, slice, names, callees)
                                : scalar(argument, names, callees);
                        if (value.type() == RustRegionSource.TEXT_RESULT) value = RustRegionSource.textOf(value);
                        if (!value.type().equals(wanted) && !(TextJoins.text(declared) && value.type() instanceof RustValue)) throw unsupported(argument, "the argument must have the parameter's type");
                        arguments.add(value);
                        parameters.add(value.type());
                        continue;
                    }
                    arguments.add(PrimitiveSemantics.convert(scalar(creation.getArguments().get(index), names, callees), type));
                    parameters.add(type);
                }
                callees.add(constructor);
                return new StaticCall(rustNames.get(constructor) + "_make",
                        new Signature(valueType(constructor.getEnclosingElement().asType()), parameters), arguments);
            }
            // A method of a native object: of this one (the object is passed on) or of one held in a local or field.
            var ofObject = objectCall(expression, names, callees);
            if (ofObject != null) return ofObject;
            // map.get(x ? "a" : "b"): the choice has the type of the parameter, which is Object.
            if (expression instanceof ConditionalExpressionTree select && (valueType(typeOf(expression)) instanceof RustValue
                    || TextJoins.text(typeOf(select.getTrueExpression())) && TextJoins.text(typeOf(select.getFalseExpression())))) {
                var chosen = new Select(scalar(select.getCondition(), names, callees),
                        scalar(select.getTrueExpression(), names, callees), scalar(select.getFalseExpression(), names, callees));
                // A new String on one side: a String on both, which outlives the choice.
                return RustRegionSource.unnamedText(chosen) instanceof Expr text ? RustRegionSource.textOf(text) : chosen;
            }
            // condition ? a : b of a box type (two Integer lambda parameters): the value of the chosen
            // arm. Each arm is lowered by this method, which has no form for null.
            if (expression instanceof ConditionalExpressionTree select && typeOf(expression) instanceof DeclaredType
                    && valueType(typeOf(expression)) instanceof Primitive unboxed) {
                return new Select(scalar(select.getCondition(), names, callees),
                        PrimitiveSemantics.convert(scalar(select.getTrueExpression(), names, callees), unboxed),
                        PrimitiveSemantics.convert(scalar(select.getFalseExpression(), names, callees), unboxed));
            }
            var representation = record(typeOf(expression));
            if (representation != null) return recordValue(expression, representation, names, callees);
            var primitive = primitiveOf(expression);
            if (primitive == null) throw unsupported(expression, "native expression requires a primitive type without boxing");
            if (expression instanceof com.sun.source.tree.InstanceOfTree test) {
                throw unsupported(test, "instanceof on a record is used in native code in an if, a return, an assignment or a declaration, not in a loop's condition or a lambda");
            }
            if (expression instanceof BinaryTree comparison) {
                var left = typeOf(comparison.getLeftOperand());
                var right = typeOf(comparison.getRightOperand());
                // Java unboxes for arithmetic, and a Rust library result is never null. But == on two
                // boxes compares references, and + on a String concatenates: neither is a value operation.
                boolean nothing = left.getKind() == TypeKind.NULL || right.getKind() == TypeKind.NULL;
                var asked = left.getKind() == TypeKind.NULL ? comparison.getRightOperand() : comparison.getLeftOperand();
                if (nothing && holdsBox(asked) && Set.of(Tree.Kind.EQUAL_TO, Tree.Kind.NOT_EQUAL_TO).contains(comparison.getKind())) {
                    var box = boxed(asked, names, callees);
                    var none = new StaticCall(((RustValue) box.type()).owned() ? "__rjc_none_in" : "__rjc_none", new Signature(Primitive.BOOL, List.of(box.type())), List.of(box));
                    return comparison.getKind() == Tree.Kind.EQUAL_TO ? none : new Unary(PrimitiveOperator.NOT, none);
                }
                // No value that reaches it is null (NullFlow). What Java code gives is not known here.
                if (nothing && Set.of(Tree.Kind.EQUAL_TO, Tree.Kind.NOT_EQUAL_TO).contains(comparison.getKind())) {
                    boolean unequal = comparison.getKind() == Tree.Kind.NOT_EQUAL_TO;
                    if (TextJoins.bare(asked) instanceof IdentifierTree name && element(name) instanceof VariableElement variable && variable.getKind() != ElementKind.FIELD && !nulls.fixed(variable)) return new Constant(Primitive.BOOL, unequal);
                    if (TextJoins.bare(asked) instanceof MethodInvocationTree call && element(call) instanceof ExecutableElement target && rustNames.containsKey(target) && !files.containsKey(target)) {
                        var value = scalar(asked, names, callees);
                        return new StaticCall("(|_: " + RustRegionSource.type(value.type()) + "| " + unequal + ")", new Signature(Primitive.BOOL, List.of(value.type())), List.of(value), false, StaticCall.Moves.ALL);
                    }
                }
                boolean references = !left.getKind().isPrimitive() && !right.getKind().isPrimitive()
                        && Set.of(Tree.Kind.EQUAL_TO, Tree.Kind.NOT_EQUAL_TO).contains(comparison.getKind());
                if (references && !(valueType(left) instanceof Primitive) && !(valueType(right) instanceof Primitive)) {
                    boolean equal = comparison.getKind() == Tree.Kind.EQUAL_TO;
                    if (left instanceof DeclaredType one && one.asElement().getKind() == ElementKind.ENUM && right instanceof DeclaredType other
                            && other.asElement().equals(one.asElement()) && valueType(left) instanceof RustValue constants && constants.access() == RustValue.Access.COPY) {
                        var same = new StaticCall("__rjc_same", new Signature(Primitive.BOOL, List.of(constants, constants)),
                                List.of(scalar(comparison.getLeftOperand(), names, callees), scalar(comparison.getRightOperand(), names, callees)));
                        return equal ? same : new Unary(PrimitiveOperator.NOT, same);
                    }
                    if (nothing) {
                        throw unsupported(comparison, "a value in native code is never null: remove the comparison, or use an Option");
                    }
                    if ((shared().contains(left) || shared().object(left) != null) && (shared().contains(right) || shared().object(right) != null)) {
                        var one = scalar(comparison.getLeftOperand(), names, callees);
                        var other = scalar(comparison.getRightOperand(), names, callees);
                        if (JavaShared.is(one.type()) && one.type().equals(other.type())) {
                            var same = new StaticCall("(|one: " + RustRegionSource.type(one.type()) + ", other: " + RustRegionSource.type(one.type()) + "| one.is(&other))", new Signature(Primitive.BOOL, List.of(one.type(), one.type())), List.of(one, other), false, StaticCall.Moves.ALL);
                            return equal ? same : new Unary(PrimitiveOperator.NOT, same);
                        }
                    }
                    throw unsupported(comparison, "== on objects asks in Java whether they are one object, which native values cannot answer: "
                            + "compare what they hold (the fields of a record, eq or cmp of a library value)");
                }
                if (references || valueType(left) instanceof Primitive == false || valueType(right) instanceof Primitive == false) {
                    throw unsupported(comparison, "native operators require primitive operands; assign a Rust library result to a primitive first");
                }
            }
            if (expression instanceof ArrayAccessTree access && freshArray(access.getExpression(), names, callees) instanceof Expr made) {
                // f(x)[i]: the array without a name is taken by the check of the index, after the index, as Java evaluates them.
                var index = PrimitiveSemantics.convert(scalar(access.getIndex(), names, callees), Primitive.I32);
                var element = ((OwnedArray) made.type()).element();
                return new StaticCall("__rjc_at", new Signature(element, List.of(made.type(), Primitive.I32)), List.of(made, index), true, StaticCall.Moves.ALL);
            }
            if (expression instanceof ArrayAccessTree access) {
                return new Read(indexedPlace(access, names, callees));
            }
            if (expression instanceof MemberSelectTree select && select.getIdentifier().contentEquals("length") && TextJoins.bare(select.getExpression()) instanceof MethodInvocationTree made
                    && typeOf(made) instanceof ArrayType && !textArray(typeOf(made)) && scalar(made, names, callees) instanceof Expr whole && whole.type() instanceof OwnedArray) {
                // f().length: the array has no other use.
                return new StaticCall("(|whole: " + RustRegionSource.type(whole.type()) + "| whole.len() as i32)", new Signature(Primitive.I32, List.of(whole.type())), List.of(whole), false, StaticCall.Moves.ALL);
            }
            if (expression instanceof MemberSelectTree select && select.getIdentifier().contentEquals("length")
                    && trees.getTypeMirror(TreePaths.of(unit, select.getExpression())).getKind() == TypeKind.ARRAY) {
                if (freshArray(select.getExpression(), names, callees) instanceof Expr made) {
                    return new StaticCall("__rjc_length", new Signature(Primitive.I32, List.of(made.type())), List.of(made), false, StaticCall.Moves.ALL);
                }
                return new ArrayLength(arrayPlace(select.getExpression(), names, callees));
            }
            if (expression instanceof LiteralTree literal) {
                return new Constant(primitive, literal.getValue());
            }
            var projection = recordProjection(expression, names, callees);
            if (projection != null && projection.type() == primitive) return new Read(projection);
            var operator = PrimitiveOperator.from(expression.getKind());
            if (expression instanceof BinaryTree binary && operator != null) {
                var result = PrimitiveSemantics.binary(operator, scalar(binary.getLeftOperand(), names, callees),
                        scalar(binary.getRightOperand(), names, callees));
                if (result.type() != primitive) throw unsupported(binary, "primitive promotion disagrees with javac");
                return result;
            }
            if (expression instanceof UnaryTree unary && operator != null) {
                var input = scalar(unary.getExpression(), names, callees);
                var result = new Unary(operator, PrimitiveSemantics.convert(input,
                        PrimitiveSemantics.promote(PrimitiveSemantics.primitive(input))));
                if (result.type() != primitive) throw unsupported(unary, "primitive promotion disagrees with javac");
                return result;
            }
            if (expression instanceof ConditionalExpressionTree select) {
                return new Select(scalar(select.getCondition(), names, callees),
                        PrimitiveSemantics.convert(scalar(select.getTrueExpression(), names, callees), primitive),
                        PrimitiveSemantics.convert(scalar(select.getFalseExpression(), names, callees), primitive));
            }
            if (expression instanceof TypeCastTree cast) {
                return PrimitiveSemantics.convert(scalar(cast.getExpression(), names, callees), primitive);
            }
            if (expression instanceof MethodInvocationTree call && element(call) instanceof ExecutableElement target
                    && rustNames.containsKey(target) && target.getModifiers().contains(Modifier.STATIC) && !target.isVarArgs()
                    && (call.getMethodSelect() instanceof IdentifierTree
                        || call.getMethodSelect() instanceof MemberSelectTree select
                            && element(select.getExpression()) instanceof TypeElement)) {
                var arguments = new ArrayList<Expr>();
                var parameters = new ArrayList<Type>();
                var array = arrayParameter(target);
                if (array == null) {
                    if (!(trees.getTree(target) instanceof MethodTree declaration) || declaration.getBody() == null
                            || ownedArrayEntry(declaration, target, true, true)) {
                        throw unsupported(call, "native scalar dependency must return a supported primitive expression");
                    }
                }
                for (int index = 0; index < call.getArguments().size(); index++) {
                    var argument = call.getArguments().get(index);
                    Expr value;
                    if (array != null && index == array.index()) {
                        value = arrayArgument(argument, new Slice(array.element(), true, writesArray(target.getParameters().get(index))), names, callees);
                    } else {
                        var declared = target.getParameters().get(index).asType();
                        var type = Primitive.from(declared.getKind());
                        if (type != null) {
                            value = PrimitiveSemantics.convert(scalar(argument, names, callees), type);
                        } else {
                            // A slice is passed as it is; rustc checks that it is not used twice mutably.
                            var slice = valueType(declared);
                            if (RustRegionSource.SliceParameter.of(slice) == null) {
                                throw unsupported(call, "a native method takes primitives and slices of primitives");
                            }
                            value = scalar(argument, names, callees);
                            if (!slice.equals(value.type())) {
                                throw unsupported(argument, "the argument must have the parameter's slice type");
                            }
                        }
                    }
                    arguments.add(value);
                    parameters.add(value.type());
                }
                callees.add(target);
                return new StaticCall(rustNames.get(target), new Signature(primitive, parameters), arguments);
            }
            if (expression instanceof MethodInvocationTree call) {
                if (element(call) instanceof ExecutableElement target && annotated(target, JVM)) {
                    throw unsupported(expression, "native code calls @Jvm method " + target.getSimpleName()
                            + "; it can call static methods of the sources of a native JAR, not methods of an object");
                }
                // What the method is called on may have no native form, and a reason of its own.
                if (call.getMethodSelect() instanceof MemberSelectTree select && select.getExpression() instanceof MethodInvocationTree before) scalar(before, names, callees);
                throw unsupported(expression, "native call requires a static method in a selected native source");
            }
            throw unsupported(expression, "unsupported primitive expression");
        }

        /**
         * A fresh Java array in native code, a Rust {@code [T; N]}: an array creation whose length is a
         * compile-time constant, the result of a Rust library function, or a clone of such an array.
         * The name of an array is refused: Java would give the array a second name.
         */
        private Expr arrayValue(ExpressionTree expression, ArrayType type, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            var element = Primitive.from(type.getComponentType().getKind());
            var record = record(type.getComponentType());
            if (expression instanceof ArrayAccessTree access) {
                // A row: lent to the call, the loop or the local that uses it.
                return new Borrow(new Read(indexedPlace(access, names, callees)));
            }
            if (elementType(type.getComponentType()) != null && expression instanceof MethodInvocationTree call
                    && call.getMethodSelect() instanceof MemberSelectTree select && select.getIdentifier().contentEquals("clone")
                    && typeOf(select.getExpression()) instanceof ArrayType) {
                var place = arrayPlace(select.getExpression(), names, callees);
                var owned = place.type() instanceof OwnedArray array ? array : new OwnedArray(((Slice) place.type()).element());
                if (owned.element() instanceof OwnedArray) {
                    throw unsupported(call, "clone() of an array of arrays gives the rows a second name: clone each row");
                }
                // [T; N] is Copy: passing it by value copies the elements.
                if (owned.fixed()) return new StaticCall("core::convert::identity", new Signature(owned, List.of(owned)), List.of(new Read(place)));
                var lent = place.type() instanceof Slice ? new Read(place) : new Borrow(new Read(place));
                return new StaticCall("__rjc_clone_array", new Signature(owned, List.of(lent.type())), List.of(lent), true);
            }
            if (type.getComponentType() instanceof ArrayType rows && elementType(rows) instanceof Type row) return arrayOfArrays(expression, rows, (OwnedArray) row, names, callees);
            if (element == null && record != null && !columnar(type.getComponentType())) return recordArray(expression, record, names, callees);
            if (element == null) throw unsupported(expression, "a native array has primitive elements or records");
            if (expression instanceof NewArrayTree creation) {
                var values = new ArrayList<Expr>();
                int length;
                if (creation.getInitializers() != null) {
                    for (var value : creation.getInitializers()) values.add(PrimitiveSemantics.convert(scalar(value, names, callees), element));
                    length = values.size();
                } else if (scalar(creation.getDimensions().getFirst(), names, callees) instanceof Constant fixed
                        && fixed.value() instanceof Number count && count.intValue() >= 0
                        && (long) count.intValue() * element.bytes <= OwnedArray.MAX_FIXED_BYTES) {
                    length = count.intValue();
                } else {
                    // A length known when it runs, or too long for the stack: a Vec, with Java's checks of the length and the memory.
                    var size = PrimitiveSemantics.convert(scalar(creation.getDimensions().getFirst(), names, callees), Primitive.I32);
                    return newArray(size, element);
                }
                return arrayOf(creation, element, length, values);
            }
            if (expression instanceof MethodInvocationTree call) {
                var made = rustLibrary(expression, names, callees);
                if (made != null) return made;
                // A native helper that makes an array gives it away: the caller's local is its only name.
                var helper = helperCall(expression, names, callees);
                if (helper != null) return helper;
            }
            throw unsupported(expression, "an array has one local in native code: read and write its elements, or pass it to a method, "
                    + "but do not copy the reference or choose between arrays; clone() copies the elements");
        }

        /**
         * An array of arrays, a Vec of Vecs: {@code new int[r][c]}, {@code {{1, 2}, {3}}}, or {@code new int[n][]} that the
         * next statement fills. Java's rows are references: here each row is a new array that only its place in the array
         * names, so two rows are never the same one.
         */
        private Expr arrayOfArrays(ExpressionTree expression, ArrayType rows, OwnedArray row, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (expression instanceof NewArrayTree creation && creation.getInitializers() != null) {
                var values = new ArrayList<Expr>();
                for (var value : creation.getInitializers()) {
                    var made = JavaScalarControlFlow.vector(arrayValue(value, rows, names, callees), row);
                    if (!made.type().equals(row)) throw unsupported(value, "a row of an array of arrays is a new array, not another name for one: clone() copies it");
                    values.add(made);
                }
                return new StaticCall("vec!", new Signature(new OwnedArray(row), values.stream().map(Expr::type).toList()), values, false, StaticCall.Moves.ALL);
            }
            if (expression instanceof NewArrayTree creation && creation.getDimensions().size() == 1) {
                requireFilled(creation);
                return newArray(PrimitiveSemantics.convert(scalar(creation.getDimensions().getFirst(), names, callees), Primitive.I32), row);
            }
            if (expression instanceof NewArrayTree creation && creation.getDimensions().size() == 2 && row.element() instanceof Primitive element) {
                var sizes = creation.getDimensions().stream().map(size -> PrimitiveSemantics.convert(scalar(size, names, callees), Primitive.I32)).toList();
                return new StaticCall("__rjc_new_rows", new Signature(new OwnedArray(row), List.of(Primitive.I32, Primitive.I32, element)),
                        List.of(sizes.get(0), sizes.get(1), zero(element)), true);
            }
            if (expression instanceof MethodInvocationTree && helperCall(expression, names, callees) instanceof Expr made) return made;
            throw unsupported(expression, "an array of arrays is made with new int[r][c], with {{...}, {...}}, or with new int[n][] whose rows the next statement makes"
                    + " (records: the last two), and has one name in native code");
        }

        /** {@code new T[size]}, a Vec of zeros: Java's checks of the length and the memory happen first. */
        private static StaticCall newArray(Expr size, Type element) {
            var zero = zero(element);
            return new StaticCall("__rjc_new_array", new Signature(new OwnedArray(element), List.of(Primitive.I32, element)), List.of(size, zero), true);
        }

        /** The zero of a type: a primitive's, or a record of zeros. */
        private static Expr zero(Type type) {
            return switch (type) {
                case Primitive primitive -> new Constant(primitive, switch (primitive) {
                    case BOOL -> false;
                    case I8 -> (byte) 0;
                    case I16 -> (short) 0;
                    case U16 -> (char) 0;
                    case I32 -> 0;
                    case I64 -> 0L;
                    case F32 -> 0f;
                    case F64 -> 0d;
                });
                case ValueRecord record -> new Construct(record, record.fields().stream().map(Lowering::zero).toList());
                // A row that the fill replaces before anything reads it.
                case OwnedArray row -> new StaticCall("Vec::new", new Signature(row, List.of()), List.of());
                default -> throw new InvalidIr("only primitives and records have a zero");
            };
        }

        /**
         * An array of records, a Vec: {@code new P[] {a, b}}, or {@code new P[n]} that the next statement fills
         * completely. Java's elements of a new P[n] are null until they are written, and native records are never
         * null: so every element is written before any can be read, and the zeros it starts with are never seen.
         */
        private Expr recordArray(ExpressionTree expression, NativeRecord record, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            var layout = record.layout();
            if (expression instanceof NewArrayTree creation && creation.getInitializers() != null) {
                var values = new ArrayList<Expr>();
                for (var value : creation.getInitializers()) values.add(recordValue(value, record, names, callees));
                return new StaticCall("vec!", new Signature(new OwnedArray(layout), values.stream().map(Expr::type).toList()), values);
            }
            if (expression instanceof NewArrayTree creation && creation.getDimensions().size() == 1) {
                requireFilled(creation);
                return newArray(PrimitiveSemantics.convert(scalar(creation.getDimensions().getFirst(), names, callees), Primitive.I32), layout);
            }
            if (expression instanceof MethodInvocationTree) {
                var helper = helperCall(expression, names, callees);
                if (helper != null) return helper;
            }
            throw unsupported(expression, "an array of records has one local in native code: make it with new P[] {...}, or with new P[n] "
                    + "and fill it in the next statement, read and write its elements, or pass it to a method");
        }

        /**
         * {@code P[] all = new P[n];} followed by {@code for (int i = 0; i < n; i++) all[i] = value;}, with n a local or
         * a parameter, or all.length. The value does not read the array and assigns nothing, so the bound stays and each
         * index is written once. A fault in the value leaves the native call: no code sees the array half filled.
         */
        private void requireFilled(NewArrayTree creation) {
            final String needed = "an array of records, arrays or library values starts with null elements in Java, which native code does not have: "
                    + "declare it as P[] all = new P[n]; and write every element in the next statement, "
                    + "for (int i = 0; i < n; i++) all[i] = ...; with a value that does not read the array";
            // P[] all = new P[n]; or all = new P[n]; for a local variable.
            var path = TreePaths.of(unit, creation);
            var place = path == null ? null : path.getParentPath();
            Element array = place != null && place.getLeaf() instanceof VariableTree declared && declared.getInitializer() == creation ? element(declared)
                    : place != null && place.getLeaf() instanceof AssignmentTree given && given.getExpression() == creation && given.getVariable() instanceof IdentifierTree
                            && element(given.getVariable()) instanceof VariableElement variable && variable.getKind() == ElementKind.LOCAL_VARIABLE ? variable : null;
            if (array != null && place.getLeaf() instanceof AssignmentTree) place = place.getParentPath();
            if (array == null || !(place.getParentPath().getLeaf() instanceof BlockTree block)) throw unsupported(creation, needed);
            int at = block.getStatements().indexOf(place.getLeaf());
            if (at + 1 >= block.getStatements().size() || !(block.getStatements().get(at + 1) instanceof ForLoopTree loop)) throw unsupported(creation, needed);
            var dimension = creation.getDimensions().getFirst();
            while (dimension instanceof ParenthesizedTree grouped) dimension = grouped.getExpression();
            boolean fixedLength = dimension instanceof IdentifierTree && element(dimension) instanceof VariableElement size
                    && (size.getKind() == ElementKind.LOCAL_VARIABLE || size.getKind() == ElementKind.PARAMETER);
            Tree body = loop.getStatement();
            if (body instanceof BlockTree inner && inner.getStatements().size() == 1) body = inner.getStatements().getFirst();
            if (loop.getInitializer().size() != 1 || !(loop.getInitializer().getFirst() instanceof VariableTree counter)
                    || element(counter).asType().getKind() != TypeKind.INT
                    || !(counter.getInitializer() instanceof LiteralTree zero) || !Integer.valueOf(0).equals(zero.getValue())
                    || !(loop.getCondition() instanceof BinaryTree bound) || bound.getKind() != Tree.Kind.LESS_THAN
                    || !reference(bound.getLeftOperand(), element(counter))
                    || !(bound.getRightOperand() instanceof MemberSelectTree length && length.getIdentifier().contentEquals("length")
                            && reference(length.getExpression(), array)
                        || dimension instanceof LiteralTree count && bound.getRightOperand() instanceof LiteralTree end && count.getValue().equals(end.getValue())
                        || fixedLength && reference(bound.getRightOperand(), element(dimension)))
                    || loop.getUpdate().size() != 1 || !increment(loop.getUpdate().getFirst().getExpression(), element(counter), true)
                    || !(body instanceof ExpressionStatementTree statement) || !(statement.getExpression() instanceof AssignmentTree write)
                    || !(write.getVariable() instanceof ArrayAccessTree target) || !reference(target.getExpression(), array)
                    || !reference(target.getIndex(), element(counter)) || readsOrAssigns(write.getExpression(), array)) {
                throw unsupported(creation, needed);
            }
        }

        /** Whether an expression names the array or assigns anything. */
        private boolean readsOrAssigns(ExpressionTree value, Element array) {
            var found = new boolean[1];
            new com.sun.source.util.TreeScanner<Void, Void>() {
                @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                    if (array.equals(element(name))) found[0] = true;
                    return null;
                }

                @Override public Void visitAssignment(AssignmentTree assignment, Void ignored) {
                    found[0] = true;
                    return null;
                }

                @Override public Void visitCompoundAssignment(com.sun.source.tree.CompoundAssignmentTree assignment, Void ignored) {
                    found[0] = true;
                    return null;
                }

                @Override public Void visitUnary(UnaryTree unary, Void ignored) {
                    if (Set.of(Tree.Kind.PREFIX_INCREMENT, Tree.Kind.POSTFIX_INCREMENT, Tree.Kind.PREFIX_DECREMENT, Tree.Kind.POSTFIX_DECREMENT)
                            .contains(unary.getKind())) found[0] = true;
                    return super.visitUnary(unary, ignored);
                }
            }.scan(value, null);
            return found[0];
        }

        /**
         * An array without a name that native code makes for one use, as f(x) in f(x)[0] or f(x).length: the call of a helper or
         * of a Rust library function that returns an owned array. Null for a name, which the place of the array reads.
         */
        private Expr freshArray(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
            if (!(expression instanceof MethodInvocationTree) || !(typeOf(expression) instanceof ArrayType array)) return null;
            var made = scalar(expression, names, callees);
            return made.type() instanceof OwnedArray owned && (owned.element() instanceof Primitive || owned.element() instanceof ValueRecord) ? made : null;
        }

        private ArrayValue arrayOf(Tree use, Primitive element, int length, List<Expr> values) {
            try {
                return new ArrayValue(element, length, values);
            } catch (InvalidIr invalid) {
                throw unsupported(use, invalid.getMessage());
            }
        }

        /** An array argument of a Rust library function, as the given slice of it: a named array or a fresh one. */
        private Expr arraySlice(ExpressionTree argument, Primitive element, Type slice, Map<Element, Local> names,
                                Collection<ExecutableElement> callees) {
            while (argument instanceof ParenthesizedTree grouped) argument = grouped.getExpression();
            var local = argument instanceof IdentifierTree || JavaScalarControlFlow.thisField(argument) ? names.get(element(argument)) : null;
            if (local != null && local.type().equals(slice)) return new Read(local);
            Expr array = local != null && (local.type() instanceof OwnedArray || local.type() instanceof Slice) ? new Read(local) : scalar(argument, names, callees);
            if (array instanceof Borrow row) array = row.array();
            try {
                return new Borrow(array, slice);
            } catch (InvalidIr invalid) {
                throw unsupported(argument, "this array cannot be lent as a slice of " + element.rustType + ": " + invalid.getMessage());
            }
        }

        /**
         * {@code SliceI32.of(array)} and {@code SliceI32.of(a, b, c)}: the view of a Java array is Rust's
         * borrow of a native one. rustc refuses a use of the array that overlaps a mutable view.
         * Null for any other call.
         */
        private Expr sliceOf(MethodInvocationTree call, ExecutableElement target, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (!target.getSimpleName().contentEquals("of") || !target.isVarArgs() || target.getParameters().size() != 1
                    || RustRegionSource.SliceParameter.of(valueType(target.getReturnType())) == null
                    || !(target.getParameters().getFirst().asType() instanceof ArrayType type)) return null;
            var element = Primitive.from(type.getComponentType().getKind());
            var slice = valueType(target.getReturnType());
            var given = call.getArguments();
            if (given.size() == 1 && typeOf(given.getFirst()) instanceof ArrayType) return arraySlice(given.getFirst(), element, slice, names, callees);
            var values = new ArrayList<Expr>();
            for (var value : given) values.add(PrimitiveSemantics.convert(scalar(value, names, callees), element));
            return new Borrow(arrayOf(call, element, values.size(), values), slice);
        }

        /** The local that holds an array of Rust values, when the expression names one; else null. */
        private Local referenceArray(ExpressionTree expression, Map<Element, Local> names) {
            var local = ownedLocal(expression, names);
            return local != null && (((RustValue) local.type()).array() || typeOf(expression) instanceof ArrayType) ? local : null;
        }

        /**
         * Java's varargs of a Rust library function, which are Rust's {@code [I; N]}: the values
         * given one by one, or an array of them made at the call. Primitives may also be an array local.
         */
        private Expr variable(MethodInvocationTree call, TypeMirror component, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            List<? extends ExpressionTree> given = call.getArguments();
            var primitive = Primitive.from(component.getKind());
            if (given.size() == 1 && typeOf(given.getFirst()) instanceof ArrayType array) {
                ExpressionTree whole = given.getFirst();
                if (primitive != null && whole instanceof IdentifierTree && names.get(element(whole)) instanceof Local local
                        && local.type() instanceof OwnedArray owned && owned.fixed()) return new Read(local);
                if (primitive != null) return arrayValue(whole, array, names, callees);
                if (!(whole instanceof NewArrayTree made) || made.getInitializers() == null) {
                    throw unsupported(whole, "write the ranges at the call: native code has no local for an array of them");
                }
                given = made.getInitializers();
            }
            var values = new ArrayList<Expr>();
            if (primitive != null) {
                for (var value : given) values.add(PrimitiveSemantics.convert(scalar(value, names, callees), primitive));
                return arrayOf(call, primitive, values.size(), values);
            }
            if (!(valueType(component) instanceof RustValue item)) throw unsupported(call, "this parameter type has no native form");
            for (var value : given) {
                var local = ownedLocal(value, names);
                var element = local != null ? new Read(local) : scalar(value, names, callees);
                if (!item.equals(element.type())) throw unsupported(value, "argument type disagrees with the Rust library parameter");
                values.add(element);
            }
            return new StaticCall(RustRegionSource.ARRAY_OF, new Signature(new RustValue("[" + item.rust() + "; _]", RustValue.ASSIGNED, RustValue.Access.OWNED),
                    values.stream().map(Expr::type).toList()), values, false, StaticCall.Moves.ALL);
        }

        /**
         * The result type of a call on a reborrowed iterator. javac's type names the iterator
         * itself (Take of a Range); the Rust value holds the reborrow (Take of &mut Range).
         */
        private Type reborrowed(Type result, TypeMirror declared, Type actual, boolean receiver) {
            if (!(result instanceof RustValue value) || !value.owned() || !(actual instanceof RustValue held) || !held.rust().contains(RustValue.BY_REF)
                    || !(valueType(declared) instanceof RustValue named)) return result;
            int at = receiver ? value.rust().indexOf(named.rust()) : value.rust().lastIndexOf(named.rust());
            return at < 0 ? result : new RustValue(value.rust().substring(0, at) + held.rust() + value.rust().substring(at + named.rust().length()),
                    RustValue.ASSIGNED, value.access());
        }

        private Primitive primitiveOf(ExpressionTree expression) {
            return Primitive.from(typeOf(expression).getKind());
        }

        private TypeMirror typeOf(Tree tree) {
            return trees.getTypeMirror(TreePaths.of(unit, tree));
        }

        private static final Map<String, Primitive> BOXES = Map.of("java.lang.Byte", Primitive.I8, "java.lang.Short", Primitive.I16,
                "java.lang.Character", Primitive.U16, "java.lang.Integer", Primitive.I32, "java.lang.Long", Primitive.I64,
                "java.lang.Float", Primitive.F32, "java.lang.Double", Primitive.F64, "java.lang.Boolean", Primitive.BOOL);

        /**
         * The native type of a Java type: a primitive, or a Copy value of a generated Rust library
         * type. A box is its primitive, because a Rust library function never yields null. Null when
         * the type has no native form.
         */
        private Type valueType(TypeMirror mirror) {
            var primitive = Primitive.from(mirror.getKind());
            if (primitive != null) return primitive;
            if (mirror.getKind() == TypeKind.VOID) return UNIT;
            if (textArray(mirror)) return JavaTexts.ARRAY;
            // Rust's [&mut T; N]: the array of Places, slices or Options of a Place that a library function made.
            if (mirror instanceof ArrayType array) {
                return valueType(array.getComponentType()) instanceof RustValue part && part.access() != RustValue.Access.COPY
                        ? new RustValue("[" + part.rust() + "; _]", RustValue.ASSIGNED, RustValue.Access.OWNED) : null;
            }
            if (!(mirror instanceof DeclaredType declared) || !(declared.asElement() instanceof TypeElement type)) return null;
            String name = type.getQualifiedName().toString();
            // A native object held by native code is a value: its struct, owned where it is stored.
            var object = objects.get(type);
            if (object != null) return new RustValue(object.struct(), object.struct() + "::rjc_initial()", RustValue.Access.OWNED);
            if (BOXES.containsKey(name)) return BOXES.get(name);
            if (shared.object(mirror) instanceof RustValue counted) return counted;
            if (JavaTexts.type(name) != null) return JavaTexts.type(name);
            var java = JavaCollections.type(name);
            if (java != null) {
                if (declared.getTypeArguments().size() != type.getTypeParameters().size()) return null;
                String rust = java.rust();
                var access = java.access();
                for (int index = 0; index < declared.getTypeArguments().size(); index++) {
                    var item = element(bound(declared.getTypeArguments().get(index)));
                    if (item == null) return null;
                    if (item instanceof RustValue value && value.access() != RustValue.Access.COPY || JavaShared.is(item) || item instanceof ValueRecord record && record.texts()) access = RustValue.Access.OWNED;
                    rust = rust.replace("{" + index + "}", RustRegionSource.type(item));
                }
                return shared.contains(mirror) ? JavaShared.of(rust) : new RustValue(rust, java.initial(), access);
            }
            var rust = RustIntrinsic.TYPES.get(name);
            if (rust == null || trees.getPath(type) != null || declared.getTypeArguments().size() != type.getTypeParameters().size()) return null;
            String text = rust[0], initial = rust[1];
            var access = RustValue.Access.valueOf(rust[2].toUpperCase(Locale.ROOT));
            boolean unassigned = false;
            for (int index = 0; index < declared.getTypeArguments().size(); index++) {
                var argument = valueType(declared.getTypeArguments().get(index));
                if (argument == null) return null;
                text = text.replace("{" + index + "}", RustRegionSource.type(argument));
                if (argument instanceof RustValue value) {
                    // A value that holds an owned value (a Result of a String) is owned too: it is
                    // lent as &mut and moved where Rust moves it, never copied.
                    // So is one that holds a &mut (an Option of a Place): a &mut is not Copy.
                    // A class literal only names its type: PhantomData is Copy for every type.
                    if (access == RustValue.Access.COPY && !name.equals("java.lang.Class") && (value.owned() || value.access() == RustValue.Access.REBORROW)) {
                        access = RustValue.Access.OWNED;
                    }
                    unassigned |= value.initial().equals(RustValue.ASSIGNED);
                }
                if (!unassigned) initial = initial.replace("{" + index + "}", RustRegionSource.initial(argument));
            }
            // A part with no first value leaves the whole without one: the local starts unassigned.
            return new RustValue(text, unassigned ? RustValue.ASSIGNED : initial, access);
        }

        /**
         * Whether a class is one of the generated Rust library classes. Only the class from the RJC
         * runtime on the restricted javac class path is trusted: a source file with the same name
         * could give its methods any body, so it is an error.
         */
        private boolean rustClass(TypeElement type, Tree use) {
            String name = type.getQualifiedName().toString();
            if (!RustIntrinsic.OWNERS.contains(name) && !RustIntrinsic.TYPES.containsKey(name)) return false;
            if (trees.getPath(type) != null) {
                throw unsupported(use, name + " is declared by a source file; only the RJC runtime's class is the Rust library");
            }
            return true;
        }

        /** A call of a static method of java.lang that has a Rust form; see JavaLibrary. Null for any other expression. */
        private Expr javaLibrary(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (!(expression instanceof MethodInvocationTree call) || !(element(call) instanceof ExecutableElement target)
                    || !target.getModifiers().contains(Modifier.STATIC) || !(target.getEnclosingElement() instanceof TypeElement owner)
                    || trees.getPath(owner) != null || !JavaLibrary.covers(owner.getQualifiedName().toString())) return null;
            String type = owner.getQualifiedName().toString(), name = target.getSimpleName().toString();
            var parameters = target.getParameters().stream().map(parameter -> Primitive.from(parameter.asType().getKind())).toList();
            var method = parameters.contains(null) ? null : JavaLibrary.find(type, name, parameters);
            if (method == null) throw unsupported(call, JavaLibrary.refusal(type, name));
            var arguments = new ArrayList<Expr>();
            for (int index = 0; index < parameters.size(); index++) {
                arguments.add(PrimitiveSemantics.convert(scalar(call.getArguments().get(index), names, callees), parameters.get(index)));
            }
            return new StaticCall(method.rustName(), new Signature(method.result(), List.copyOf(parameters)), arguments, method.fallible());
        }

        /** The result of a Rust function that returns nothing. */
        private static final RustValue UNIT = new RustValue("()", "()");

        private static final String TUPLE = "dev.rjc.rust.primitive.Tuple";

        /** Whether a method is the accessor of a tuple component: {@code _0}, {@code _1}, ... */
        private static boolean tupleAccessor(ExecutableElement method) {
            return method.getEnclosingElement() instanceof TypeElement owner && owner.getQualifiedName().toString().startsWith(TUPLE)
                    && method.getParameters().isEmpty() && method.getSimpleName().toString().matches("_[0-9]");
        }

        /**
         * A component of a tuple local that is not Copy (one that holds a Place or a mutable slice), as
         * a place of its own: {@code pair._0()} and {@code pair._1()} are Rust's {@code pair.0} and
         * {@code pair.1}, which may be borrowed at the same time. Null for any other expression.
         */
        private Place tuplePlace(ExpressionTree expression, Map<Element, Local> names) {
            if (expression instanceof ParenthesizedTree grouped) return tuplePlace(grouped.getExpression(), names);
            if (!(expression instanceof MethodInvocationTree call) || !(element(call) instanceof ExecutableElement method) || !tupleAccessor(method)
                    || !rustClass((TypeElement) method.getEnclosingElement(), expression)
                    || !(call.getMethodSelect() instanceof MemberSelectTree select)) return null;
            var local = ownedLocal(select.getExpression(), names);
            var tuple = local != null ? new Place(local) : tuplePlace(select.getExpression(), names);
            if (tuple == null || !(tuple.type() instanceof RustValue value) || !value.owned()) return null;
            var type = valueType(typeOf(call));
            if (type == null) throw unsupported(call, "this tuple component has no native form");
            return tuple.project(new Component(method.getSimpleName().charAt(1) - '0', component(value, method, type)));
        }

        /** The type of a tuple's component: Java's, or the reference that a lent tuple holds. */
        private static Type component(RustValue tuple, ExecutableElement accessor, Type type) {
            if (!(type instanceof RustValue value)) return type;
            var lent = RustValue.lent(RustValue.parts(tuple.rust()).get(accessor.getSimpleName().charAt(1) - '0'));
            return lent.lentFrom(value) ? lent : type;
        }

        /** The local that holds an owned Rust value, when the expression names one; else null. */
        private Local ownedLocal(ExpressionTree expression, Map<Element, Local> names) {
            // A String variable that owns its text is read as a view of it, as any other String.
            if (TextJoins.text(typeOf(expression))) return null;
            if (expression instanceof ParenthesizedTree grouped) return ownedLocal(grouped.getExpression(), names);
            var local = expression instanceof IdentifierTree || JavaScalarControlFlow.thisField(expression)
                    ? names.get(element(expression)) : null;
            return local != null && local.type() instanceof RustValue value && value.owned() ? local : null;
        }

        /**
         * The native type of a Rust library value that a helper method (one native code calls, not
         * an entry) takes or returns, or null. A Copy value (an Option of a primitive, a Bound, a
         * tuple of them) is passed and returned by value, as Java passes its reference to an
         * immutable object. An owned value (a Vec, a Result with an error) as a parameter is lent as
         * {@code &mut}: Java passes the reference, and the callee's changes are the caller's, as
         * they are through the borrow; rustc refuses keeping it. As a result it is moved out: the
         * helper gives away a value it made. One that it received is still the caller's, which the
         * lowering of the return statement refuses. A text is a result too, with the lifetime of the
         * text parameters ({@link #declaration}). Any other borrow (a slice, an iterator of a
         * collection) is no result: its lifetime would have to be named.
         */
        private RustValue helperValue(TypeMirror mirror, boolean parameter) {
            if (mirror.getKind().isPrimitive() || !(valueType(mirror) instanceof RustValue value) || value.inferred() && (parameter ? UNNAMED : BORROWED_RESULT).matcher(value.rust()).find()) return null;
            // A borrow (a str, a slice) as a result would need a lifetime the signature does not name.
            if (value.access() == RustValue.Access.COPY && (parameter || !value.rust().startsWith("&") || value.rust().equals("&str"))) return value;
            if (!parameter && value.owned() && !BORROWED.matcher(value.rust()).find()) return value;
            if (parameter && value.owned()) return new RustValue("&mut " + value.rust(), "<borrowed parameter>", RustValue.Access.REBORROW);
            return null;
        }

        /** What a private method of a native object returns besides primitives and records: a Rust library value without a borrow. */
        private Type ownResult(TypeMirror mirror) {
            if (mirror instanceof ArrayType) return helperType(mirror, false);
            return record(mirror) == null && helperValue(mirror, false) instanceof RustValue value && !value.rust().contains("&") ? value : null;
        }

        /** A part of a type that only rustc knows: a signature cannot name it. */
        private static final java.util.regex.Pattern UNNAMED = java.util.regex.Pattern.compile("(?<![\\w:'])_(?!\\w)");
        /** In a result also a borrow of something else, whose lifetime would have to be named. */
        private static final java.util.regex.Pattern BORROWED_RESULT = java.util.regex.Pattern.compile("(?<![\\w:])_(?!\\w)");

        private static final String BORROWED_HELPER = "a native helper returns no slice, iterator or guard of a collection: make it where it is used";

        /** A borrow in an owned value that is not of a text, or a part without a name. */
        private static final java.util.regex.Pattern BORROWED = java.util.regex.Pattern.compile("&(?!str\\b)|'_|(?<![\\w:'])_(?!\\w)");

        /**
         * The head of a helper, {@code fn name(parameters) -> result}. A text in the result lives as long as the
         * texts that the helper received, and a constant text longer than that: all of them have the lifetime 'a.
         */
        private static String declaration(String name, String parameters, String result, boolean fallible) {
            boolean text = result.contains("&str");
            if (text) {
                parameters = parameters.replace("&str", "&'a str");
                result = result.replace("&str", "&'a str");
            }
            return "fn " + name + (text ? "<'a>" : "") + "(" + parameters + ") -> " + (fallible ? "Result<" + result + ", JavaFault>" : result);
        }

        /** The Rust types that change through a shared reference, or that several handles share. */
        private static final Set<String> SHARED_TYPES = Set.of("dev.rjc.rust.core.cell.Cell", "dev.rjc.rust.core.cell.OnceCell", "dev.rjc.rust.core.cell.RefCell",
                "dev.rjc.rust.alloc.rc.Rc", "dev.rjc.rust.alloc.rc.RcWeak", "dev.rjc.rust.alloc.sync.Arc", "dev.rjc.rust.alloc.sync.ArcWeak",
                "dev.rjc.rust.std.sync.Mutex", "dev.rjc.rust.std.sync.RwLock", "dev.rjc.rust.std.sync.OnceLock");

        /** The native type of a helper's parameter: {@code &T} for a library value that the helper only reads. */
        private Type parameterType(VariableElement parameter) {
            if (nulls.contains(parameter)) return boxType(parameter.asType());
            if (helperType(parameter.asType(), true) instanceof Slice slice && parameter.asType() instanceof ArrayType) return new Slice(slice.element(), true, writesArray(parameter));
            return helperType(parameter.asType(), true) instanceof RustValue value && value.rust().startsWith("&mut ") && objectReference(parameter.asType()) == null && reads(parameter)
                    ? new RustValue("&" + value.rust().substring("&mut ".length()), value.initial(), value.access()) : helperType(parameter.asType(), true);
        }

        /**
         * Whether a helper only reads its parameter, a library value: the caller may then hold other borrows of it, as a
         * guard of a RefCell, or lend it twice to one call. rustc checks the result. A collection is only read when every
         * use of its name is a call that takes {@code &self} or {@code &T}; any other use counts as a change.
         */
        boolean reads(VariableElement parameter) {
            return reads(parameter, new HashSet<>());
        }

        private boolean reads(VariableElement parameter, Set<Element> seen) {
            if (!(parameter.asType() instanceof DeclaredType declared) || !(declared.asElement() instanceof TypeElement type)
                    || !SHARED_TYPES.contains(type.getQualifiedName().toString()) && !RustIntrinsic.TYPES.containsKey(type.getQualifiedName().toString())
                    && JavaCollections.owner(type.getQualifiedName().toString()) == null
                    || !(parameter.getEnclosingElement() instanceof ExecutableElement method) || trees.getPath(method) == null) return false;
            if (!seen.add(parameter)) return true;
            var path = trees.getPath(method);
            var owner = in(path.getCompilationUnit());
            boolean[] reads = {true};
            boolean collection = !SHARED_TYPES.contains(type.getQualifiedName().toString());
            new com.sun.source.util.TreeScanner<Void, Void>() {
                /** A use that visitMethodInvocation did not judge. */
                @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                    if (collection && parameter.equals(owner.element(name))) reads[0] = false;
                    return null;
                }

                @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                    if (owner.element(call) instanceof ExecutableElement target && target.getEnclosingElement() instanceof TypeElement library) {
                        var intrinsic = RustIntrinsic.find(library.getQualifiedName().toString(), target.getSimpleName().toString(), target.getParameters().size());
                        int first = intrinsic != null && intrinsic.receiver ? 1 : 0;
                        if (first == 1 && call.getMethodSelect() instanceof MemberSelectTree select && given(select.getExpression())) reads[0] &= RustIntrinsic.shares(intrinsic.rustName, 0);
                        for (int index = 0; index < call.getArguments().size(); index++) {
                            if (!given(call.getArguments().get(index))) continue;
                            reads[0] &= intrinsic != null ? RustIntrinsic.shares(intrinsic.rustName, index + first)
                                    : index < target.getParameters().size() && reads(target.getParameters().get(index), seen);
                        }
                        if (!(first == 1 && call.getMethodSelect() instanceof MemberSelectTree judged && given(judged.getExpression()))) scan(call.getMethodSelect(), ignored);
                        for (var argument : call.getArguments()) {
                            if (!given(argument)) scan(argument, ignored);
                        }
                        return null;
                    }
                    return super.visitMethodInvocation(call, ignored);
                }

                /** A loop over it reads it. */
                @Override public Void visitEnhancedForLoop(EnhancedForLoopTree loop, Void ignored) {
                    var over = loop.getExpression();
                    if (over instanceof MethodInvocationTree call && call.getArguments().isEmpty() && call.getMethodSelect() instanceof MemberSelectTree select && Set.of("keySet", "values", "entrySet").contains(select.getIdentifier().toString())) over = select.getExpression();
                    if (!given(over)) return super.visitEnhancedForLoop(loop, ignored);
                    return scan(loop.getStatement(), ignored);
                }

                private boolean given(ExpressionTree expression) {
                    while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
                    return expression instanceof IdentifierTree && parameter.equals(owner.element(expression));
                }
            }.scan(path.getLeaf(), null);
            return reads[0];
        }

        /** The {@code &mut T} of a Place parameter of a helper method, which the caller reborrows; else null. */
        private RustValue placeParameter(TypeMirror mirror) {
            return mirror instanceof DeclaredType declared && declared.asElement() instanceof TypeElement type
                    && type.getQualifiedName().contentEquals("dev.rjc.runtime.Place")
                    && valueType(mirror) instanceof RustValue value && value.access() == RustValue.Access.REBORROW ? value : null;
        }

        /** A local may hold a primitive or a Rust value, but not a box: a box could be null. */
        private Type localType(TypeMirror mirror) {
            if (record(mirror) != null && !columnar(mirror)) return record(mirror).layout();
            if (mirror instanceof ArrayType array) {
                var element = Primitive.from(array.getComponentType().getKind());
                // An array of records or of arrays is a Vec of them.
                if (element == null && elementType(array.getComponentType()) instanceof Type inner) return new OwnedArray(inner);
                return element == null ? valueType(mirror) : new OwnedArray(element, true);
            }
            // A box is its primitive: nothing here is null, and == on two boxes is refused.
            return valueType(mirror);
        }

        /** The element type of a Java collection: a box as its primitive, or a record. */
        private Type element(TypeMirror mirror) {
            var type = record(mirror) != null && !columnar(mirror) ? record(mirror).layout() : valueType(mirror);
            return NativeIr.Text.TYPE.equals(type) ? RustRegionSource.TEXT_RESULT : type instanceof RustValue value && !JavaShared.is(type) && !value.rust().startsWith("RjcEntry<") ? null : type;
        }

        /** Whether a type is String[]. */
        private static boolean textArray(TypeMirror type) {
            return type instanceof ArrayType array && TextJoins.text(array.getComponentType());
        }

        private static Expr textCall(String rustName, Type result, List<Expr> arguments, boolean fallible) {
            return new StaticCall(rustName, new Signature(result, arguments.stream().map(Expr::type).toList()), arguments, fallible);
        }

        /** A String[] that is read or written: its variable, or a new one without a name. */
        private Expr textItems(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
            var local = expression instanceof IdentifierTree || JavaScalarControlFlow.thisField(expression) ? names.get(element(expression)) : null;
            return local != null && JavaTexts.array(local.type()) ? new Read(local) : scalar(expression, names, callees);
        }

        /**
         * A use of one of Java's text classes (JavaTexts) or of a String[]. Null for any other expression, and for a method that has
         * its form elsewhere.
         */
        private Expr javaText(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (expression instanceof ArrayAccessTree access && textArray(typeOf(access.getExpression()))) {
                var array = textItems(access.getExpression(), names, callees);
                if (!(array instanceof Read)) return value(textBox(access, names, callees));
                return textCall("__rjc_texts_get", NativeIr.Text.TYPE, List.of(array, PrimitiveSemantics.convert(scalar(access.getIndex(), names, callees), Primitive.I32)), true);
            }
            if (expression instanceof MemberSelectTree select && select.getIdentifier().contentEquals("length") && textArray(typeOf(select.getExpression()))) {
                return textCall("__rjc_texts_length", Primitive.I32, List.of(textItems(select.getExpression(), names, callees)), false);
            }
            if (expression instanceof NewArrayTree creation && textArray(typeOf(creation))) return newTexts(creation, names, callees);
            if (expression instanceof MethodInvocationTree call && call.getMethodSelect() instanceof MemberSelectTree select && matched.get(select.getExpression()) instanceof Read seen
                    && seen.type().equals(JavaTexts.SEEN)) {
                var local = names.get(element(select.getExpression()));
                var arguments = new ArrayList<Expr>(List.of(seen, local.type().equals(RustRegionSource.TEXT_RESULT) ? RustRegionSource.textOf(new Read(local)) : new Read(local)));
                for (var given : call.getArguments()) arguments.add(PrimitiveSemantics.convert(scalar(given, names, callees), Primitive.I32));
                String method = select.getIdentifier().toString();
                return textCall(JavaTexts.place(method, call.getArguments().size()), method.equals("substring") ? NativeIr.Text.TYPE : method.equals("charAt") ? Primitive.U16 : Primitive.I32,
                        arguments, !method.equals("length"));
            }
            if (expression instanceof ConditionalExpressionTree choice && textArray(typeOf(choice))) {
                return new Select(scalar(choice.getCondition(), names, callees), scalar(choice.getTrueExpression(), names, callees), scalar(choice.getFalseExpression(), names, callees));
            }
            return textUse(expression, false, names, callees);
        }

        /** An element of a String[] that may be null. */
        private Expr textBox(ArrayAccessTree access, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            return textCall("__rjc_texts_box", JavaCollections.box(RustRegionSource.TEXT_RESULT), List.of(textItems(access.getExpression(), names, callees),
                    PrimitiveSemantics.convert(scalar(access.getIndex(), names, callees), Primitive.I32)), true);
        }

        private Expr newTexts(NewArrayTree creation, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (creation.getInitializers() == null) {
                return textCall("__rjc_texts_new", JavaTexts.ARRAY, List.of(PrimitiveSemantics.convert(scalar(creation.getDimensions().getFirst(), names, callees), Primitive.I32)), true);
            }
            var values = new ArrayList<Expr>();
            for (var value : creation.getInitializers()) values.add(boxed(value, JavaCollections.box(RustRegionSource.TEXT_RESULT), names, callees));
            return new StaticCall("vec!", new Signature(JavaTexts.ARRAY, values.stream().map(Expr::type).toList()), values, false, StaticCall.Moves.ALL);
        }

        private String textOwner(ExpressionTree expression) {
            if (expression instanceof NewClassTree creation && element(creation) instanceof ExecutableElement constructor) {
                return JavaTexts.owner(constructor.getEnclosingElement().toString());
            }
            if (!(expression instanceof MethodInvocationTree call) || !(element(call) instanceof ExecutableElement target)) return null;
            if (target.getModifiers().contains(Modifier.STATIC)) return JavaTexts.owner(target.getEnclosingElement().toString());
            // The class of the receiver: StringBuilder inherits length from a class that is not public.
            return call.getMethodSelect() instanceof MemberSelectTree select && typeOf(select.getExpression()) instanceof DeclaredType type ? JavaTexts.owner(type.asElement().toString()) : null;
        }

        /**
         * A constructor or a method of a text class. A builder's methods give the builder, so a chain is one call inside the next, in
         * Java's order.
         *
         * @param chained whether the next method of a chain changes or reads what this gives
         */
        private Expr textUse(ExpressionTree expression, boolean chained, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            String owner = textOwner(expression);
            if (owner == null) return null;
            var target = (ExecutableElement) element(expression);
            boolean created = target.getKind() == ElementKind.CONSTRUCTOR, isStatic = target.getModifiers().contains(Modifier.STATIC);
            String name = created ? owner : target.getSimpleName().toString();
            var erased = target.getParameters().stream().map(parameter -> erasure(parameter.asType())).toList();
            boolean builds = owner.equals("StringBuilder") || owner.equals("StringJoiner");
            var method = JavaTexts.find(owner, name, erased);
            if (method == null && !builds) return !created && !isStatic && !owner.equals("String") ? boxUse((MethodInvocationTree) expression, name, names, callees) : null;
            if (method == null || method.reason() != null) {
                throw unsupported(expression, (created ? "new " : "") + owner + (created ? "" : "." + name) + "(" + String.join(", ", erased) + ") has no native form"
                        + (method == null ? " yet; call it from @Jvm code" : ": " + method.reason()));
            }
            if (created && ((NewClassTree) expression).getClassBody() != null) throw unsupported(expression, "native code has no subclass of a Java text class");
            var given = expression instanceof NewClassTree creation ? creation.getArguments() : ((MethodInvocationTree) expression).getArguments();
            var receiver = created || isStatic ? null : ((MemberSelectTree) ((MethodInvocationTree) expression).getMethodSelect()).getExpression();
            if (method.rust().equals("format")) return formatted(expression, receiver, given, erased.getFirst().equals("Locale"), names, callees);
            if (name.equals("join") && !textArray(typeOf(given.getLast())) && erased.getLast().equals("CharSequence[]")) return joinedList(given, names, callees);
            var arguments = new ArrayList<Expr>();
            Local root = null;
            if (receiver != null) {
                var on = builds ? textBuilder(receiver, names, callees) : scalar(receiver, names, callees);
                if (builds) root = rootOf(on);
                arguments.add(on);
            }
            boolean shows = name.equals("append") || name.equals("insert") || name.equals("valueOf");
            for (int index = 0; index < given.size(); index++) {
                var argument = builds && name.equals("compareTo") ? textBuilder(given.get(index), names, callees) : textArgument(given.get(index), erased.get(index), shows, name.equals("getChars"), names, callees);
                if (argument == null) continue;
                if (root != null && !(arguments.getFirst() instanceof Read) && RustRegionSource.reads(argument, root)) {
                    throw unsupported(expression, "this chain changes the builder and then reads it in an argument: write the two parts as two statements");
                }
                arguments.add(argument);
            }
            if (method.pattern()) return patternUse(expression, method, given.getFirst(), arguments);
            if (method.rust().equals("join")) return TextJoins.join(arguments);
            String called = method.rust();
            if (called.equals("String::new")) return new NativeIr.Text("");
            if (called.equals("String::from")) return arguments.getFirst();         // another object with the same text, and native code compares texts only
            if (called.equals("RjcBuilder::append") && arguments.getLast().type() == Primitive.U16) called = "RjcBuilder::append_char";
            if (called.equals("RjcBuilder::insert") && arguments.getLast().type() == Primitive.U16) called = "RjcBuilder::insert_char";
            if (called.equals("RjcBuilder::insert_text") && !arguments.getLast().type().equals(NativeIr.Text.TYPE)) called = "RjcBuilder::insert";
            if (called.equals("__rjc_texts_join_all") && JavaShared.part(arguments.get(1))) {
                return RustRegionSource.textOf(JavaShared.call(called, RustRegionSource.TEXT_RESULT, arguments, false, index -> index == 1, index -> true));
            }
            boolean shared = receiver != null && builds && JavaShared.is(arguments.getFirst().type()) || name.equals("compareTo") && JavaShared.is(arguments.getLast().type());
            if (shared && method.gives() != JavaTexts.Gives.SELF) {
                var type = target.getReturnType();
                var result = method.gives() == JavaTexts.Gives.TEXT ? RustRegionSource.TEXT_RESULT : type.getKind() == TypeKind.VOID ? UNIT : valueType(type);
                boolean changes = List.of("RjcBuilder::set_length", "RjcBuilder::set_char", "RjcBuilder::ensure", "RjcBuilder::trim").contains(called);
                var made = JavaShared.call(called, result, arguments, method.fallible(), index -> index == 0 || name.equals("compareTo"), index -> !changes);
                return method.gives() == JavaTexts.Gives.TEXT ? RustRegionSource.textOf(made) : made;
            }
            return switch (method.gives()) {
                case VIEW -> textCall(called, NativeIr.Text.TYPE, arguments, method.fallible());
                case TEXT -> RustRegionSource.textOf(textCall(called, RustRegionSource.TEXT_RESULT, arguments, method.fallible()));
                case SELF -> {
                    var kind = owner.equals("StringBuilder") ? JavaTexts.BUILDER : JavaTexts.JOINER;
                    var made = textCall(called, JavaTexts.lent(kind), arguments, method.fallible());
                    // The end of a chain on a new builder: the builder itself.
                    if (shared) yield JavaShared.chain(called, arguments, method.fallible());
                    yield chained || root != null ? made : new StaticCall("std::mem::take", new Signature(kind, List.of(made.type())), List.of(made));
                }
                case VALUE -> {
                    if (created && target.getEnclosingElement().toString().equals("java.lang.StringBuffer")) yield JavaShared.made(textCall(called, JavaTexts.BUILDER, arguments, method.fallible()));
                    if (created) {
                        var kind = owner.equals("StringBuilder") ? JavaTexts.BUILDER : JavaTexts.JOINER;
                        yield chained ? textCall("&mut " + called, JavaTexts.lent(kind), arguments, method.fallible()) : textCall(called, kind, arguments, method.fallible());
                    }
                    var type = target.getReturnType();
                    var result = type.getKind() == TypeKind.VOID ? UNIT : textArray(type) ? JavaTexts.ARRAY
                            : type instanceof ArrayType array ? new OwnedArray(Primitive.from(array.getComponentType().getKind())) : valueType(type);
                    yield textCall(called, result, arguments, method.fallible());
                }
            };
        }

        /** The builder that a method is called on: a variable, a new one, or what the rest of a chain gives. */
        private Expr textBuilder(ExpressionTree receiver, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            while (receiver instanceof ParenthesizedTree grouped) receiver = grouped.getExpression();
            var local = receiver instanceof IdentifierTree || JavaScalarControlFlow.thisField(receiver) ? names.get(element(receiver)) : null;
            if (local != null && JavaTexts.builds(local.type())) return new Read(local);
            var chain = textUse(receiver, true, names, callees);
            var on = chain != null ? chain : scalar(receiver, names, callees);
            if (!JavaTexts.builds(on.type()) && !JavaTexts.type("java.lang.StringBuffer").equals(on.type())) throw unsupported(receiver, "native code knows no builder here: give it a variable");
            return on;
        }

        /** The variable at the start of a chain; null for a new builder. */
        private static Local rootOf(Expr builder) {
            while (builder instanceof StaticCall call && call.type() instanceof RustValue value && !value.owned() && !call.arguments().isEmpty()
                    && JavaTexts.builds(call.arguments().getFirst().type())) builder = call.arguments().getFirst();
            return builder instanceof Read read ? read.place().base() : null;
        }

        /** An argument of a text method; null for one that only says what native code does anyway. */
        private Expr textArgument(ExpressionTree argument, String erased, boolean shows, boolean written, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            // (Object) text chooses the method, and changes no value.
            while (argument instanceof ParenthesizedTree || argument instanceof com.sun.source.tree.TypeCastTree cast && !typeOf(cast).getKind().isPrimitive()
                    && !typeOf(cast.getExpression()).getKind().isPrimitive()) {
                argument = argument instanceof ParenthesizedTree grouped ? grouped.getExpression() : ((com.sun.source.tree.TypeCastTree) argument).getExpression();
            }
            var type = typeOf(argument);
            switch (erased) {
                case "Locale" -> {
                    if (!Set.of("Locale.ROOT", "Locale.ENGLISH", "Locale.US").contains(shortName(argument))) throw unsupported(argument, "native code knows Locale.ROOT, Locale.ENGLISH and Locale.US");
                    return null;
                }
                case "Charset" -> {
                    if (!shortName(argument).equals("StandardCharsets.UTF_8")) throw unsupported(argument, "native code reads and writes the bytes of a String as UTF-8: StandardCharsets.UTF_8");
                    return null;
                }
                case "char[]", "int[]", "byte[]" -> {
                    var element = Primitive.from(((ArrayType) type).getComponentType().getKind());
                    var local = argument instanceof IdentifierTree ? names.get(element(argument)) : null;
                    if (local != null && local.type() instanceof Slice lent && (lent.mutable() || !written)) return new Read(local);
                    if (local != null && local.type() instanceof Slice) throw unsupported(argument, "native code writes to an array that this method makes, or that a helper method receives");
                    return arraySlice(argument, element, new Slice(element, true, written), names, callees);
                }
                case "CharSequence[]" -> { return textItems(argument, names, callees); }
                case "Iterable" -> {
                    var from = collection(argument, true, new java.util.HashMap<>(), names, callees);
                    if (!bare(from.type()).contains("<String")) throw unsupported(argument, "String.join in native code takes a collection of Strings");
                    return from;
                }
                case "StringJoiner" -> { return textBuilder(argument, names, callees); }
                default -> { }
            }
            if (type.getKind().isPrimitive() && Primitive.from(typeKind(erased)) instanceof Primitive wanted) return PrimitiveSemantics.convert(scalar(argument, names, callees), wanted);
            if (Primitive.from(typeKind(erased)) instanceof Primitive wanted) return PrimitiveSemantics.convert(scalar(argument, names, callees), wanted);
            if (type instanceof DeclaredType declared && JavaTexts.type(declared.asElement().toString()) != null) return shownBuilder(argument, names, callees);
            if (argument.getKind() == Tree.Kind.NULL_LITERAL) throw unsupported(argument, "write the text \"null\", or leave it out");
            var part = shows ? shown(argument, names, callees) : scalar(argument, names, callees);
            if (JavaCollections.boxed(part.type()) && ((RustValue) part.type()).owned()) part = TextJoins.join(List.of(part));
            if (shows && (JavaCollections.kind(part.type()) != null || bare(part.type()).startsWith("RjcEntry<"))) part = TextJoins.join(List.of(JavaCollections.shown(part)));
            if (!part.type().equals(NativeIr.Text.TYPE) && !(erased.equals("Object") && part.type() instanceof Primitive) && !(shows && (JavaCollections.boxed(part.type()) || part.type() instanceof ValueRecord))) {
                throw unsupported(argument, "native code takes a String, a StringBuilder, a number, a char or a boolean here, not " + type);
            }
            return part;
        }

        private static TypeKind typeKind(String erased) {
            return switch (erased) {
                case "int" -> TypeKind.INT;
                case "long" -> TypeKind.LONG;
                case "char" -> TypeKind.CHAR;
                case "boolean" -> TypeKind.BOOLEAN;
                case "float" -> TypeKind.FLOAT;
                case "double" -> TypeKind.DOUBLE;
                case "short" -> TypeKind.SHORT;
                case "byte" -> TypeKind.BYTE;
                default -> TypeKind.DECLARED;
            };
        }

        /** The class and name of a static field. */
        private String shortName(ExpressionTree expression) {
            return element(expression) instanceof VariableElement field && field.getEnclosingElement() instanceof TypeElement owner ? owner.getSimpleName() + "." + field.getSimpleName() : "";
        }

        /** The text of a builder, as toString() gives it. */
        private Expr shownBuilder(ExpressionTree builder, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            var on = textBuilder(builder, names, callees);
            if (JavaShared.is(on.type())) return RustRegionSource.textOf(JavaShared.call("RjcBuilder::text", RustRegionSource.TEXT_RESULT, List.of(on), false, index -> true, index -> true));
            return RustRegionSource.textOf(textCall(JavaTexts.bare((RustValue) on.type()) + "::text", RustRegionSource.TEXT_RESULT, List.of(on), false));
        }

        /** Whether the evaluation of an expression a second time, or not at all, is the same. */
        private static boolean still(ExpressionTree expression) {
            while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
            return expression instanceof LiteralTree || expression instanceof IdentifierTree;
        }

        /** String.join(between, a, b, c). */
        private Expr joinedList(List<? extends ExpressionTree> given, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (!still(given.getFirst()) && given.size() > 3) throw unsupported(given.getFirst(), "String.join in native code takes its delimiter from a variable or a constant");
            var parts = new ArrayList<Expr>();
            for (int index = 1; index < given.size(); index++) {
                if (index > 1) parts.add(textArgument(given.getFirst(), "CharSequence", false, false, names, callees));
                parts.add(textArgument(given.get(index), "CharSequence", true, false, names, callees));
            }
            if (given.size() == 3 && !still(given.getFirst()) && !still(given.get(1))) throw unsupported(given.getFirst(), "String.join in native code takes its delimiter from a variable or a constant");
            return TextJoins.join(parts);
        }

        /** matches, replaceAll, replaceFirst and split with a pattern that is a constant. */
        private Expr patternUse(ExpressionTree expression, JavaTexts.Method method, ExpressionTree pattern, List<Expr> arguments) {
            if (!(arguments.get(1) instanceof NativeIr.Text constant)) throw unsupported(pattern, "the pattern is a constant in native code: the compiler reads it");
            arguments.remove(1);
            String kind = method.rust().substring("pattern:".length()), plain = JavaRegex.plain(constant.value());
            boolean split = kind.equals("split");
            if (split && arguments.size() == 1) arguments.add(new Constant(Primitive.I32, 0));
            if (plain != null && !plain.isEmpty()) {
                if (split) return textCall("__rjc_t_split", JavaTexts.ARRAY, List.of(arguments.getFirst(), new NativeIr.Text(plain), arguments.getLast()), false);
                if (kind.equals("all") && arguments.getLast() instanceof NativeIr.Text by && by.value().indexOf('$') < 0 && by.value().indexOf('\\') < 0) {
                    return RustRegionSource.textOf(textCall("__rjc_t_replace", RustRegionSource.TEXT_RESULT, List.of(arguments.getFirst(), new NativeIr.Text(plain), by), false));
                }
            }
            JavaRegex.Program program;
            try {
                program = JavaRegex.read(constant.value());
            } catch (JavaRegex.Refused refused) {
                throw unsupported(expression, refused.getMessage());
            }
            String steps = program.rust() + ", " + program.slots();
            return switch (kind) {
                case "matches" -> textCall("(|text: &str| __rjc_r_match(" + steps + ", text, 0, true).is_some())", Primitive.BOOL, arguments, false);
                case "split" -> textCall("(|text: &str, limit: i32| __rjc_r_split(" + steps + ", text, limit))", JavaTexts.ARRAY, arguments, true);
                default -> RustRegionSource.textOf(textCall("(|text: &str, by: &str| __rjc_r_replace(" + steps + ", " + program.groups() + ", text, by, " + kind.equals("all") + "))",
                        RustRegionSource.TEXT_RESULT, arguments, true));
            };
        }

        /** String.format with a constant text: each place of it becomes a part of a joined text. */
        private Expr formatted(ExpressionTree expression, ExpressionTree receiver, List<? extends ExpressionTree> given, boolean locale,
                               Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (locale) textArgument(given.getFirst(), "Locale", false, false, names, callees);
            int first = (locale ? 1 : 0) + (receiver == null ? 1 : 0);
            var text = receiver != null ? receiver : given.get(first - 1);
            // "%-" + width + "s": the numbers in the text are values, and the rest is a constant.
            var numbers = new ArrayList<ExpressionTree>();
            NativeIr.Text constant = formatText(text, numbers, names, callees);
            if (constant == null) throw unsupported(text, "the format text is a constant in native code: the compiler reads it");
            var values = given.subList(first, given.size());
            var samples = new ArrayList<Object>();
            for (var value : values) {
                var type = typeOf(value);
                if (type instanceof ArrayType) throw unsupported(value, "native code gives the values of a format one by one");
                var primitive = Primitive.from(type.getKind());
                if (primitive == null && type instanceof DeclaredType box) primitive = BOXES.get(box.asElement().toString());
                samples.add(primitive == null ? "a" : switch (primitive) {
                    case I8 -> (Object) (byte) 65;
                    case I16 -> (short) 65;
                    case I32 -> 65;
                    case I64 -> 65L;
                    case U16 -> 'a';
                    case F32 -> 1f;
                    case F64 -> 1d;
                    case BOOL -> true;
                    default -> throw unsupported(value, "native code has no form for this value in a format");
                });
            }
            List<JavaFormat.Piece> pieces;
            try {
                pieces = JavaFormat.read(constant.value(), samples);
            } catch (IllegalArgumentException wrong) {
                throw unsupported(expression, wrong.getMessage());
            }
            if (numbers.size() != pieces.stream().mapToInt(piece -> (piece.width() > NUMBERS ? 1 : 0) + (piece.precision() > NUMBERS ? 1 : 0)).sum()) {
                throw unsupported(text, "the format text is a constant in native code, or has numbers only as a width or a precision: the compiler reads it");
            }
            if (!numbers.isEmpty() && !(numbers.stream().allMatch(Lowering::quiet))) throw unsupported(text, "a width in a format text has no call in native code: give it a variable");
            var used = pieces.stream().map(JavaFormat.Piece::value).filter(value -> value >= 0).toList();
            if (!used.equals(java.util.stream.IntStream.range(0, values.size()).boxed().toList()) && !values.stream().allMatch(Lowering::still)) {
                throw unsupported(expression, "a format that shows its values in another order, twice or not at all takes variables and constants in native code");
            }
            var parts = new ArrayList<Expr>();
            for (var piece : pieces) {
                if (piece.text() != null) parts.add(new NativeIr.Text(piece.text()));
                else if (piece.conversion() == 'n') parts.add(textCall("__rjc_f_line", NativeIr.Text.TYPE, List.of(), false));
                else parts.add(place(values.get(piece.value()), piece, numbers, names, callees));
            }
            return TextJoins.join(parts);
        }

        /** A width or a precision above this one is the place of a number of the program. */
        private static final int NUMBERS = 900000;

        /** The format text with a number for each value in it; null if it is no such text. */
        private NativeIr.Text formatText(ExpressionTree text, List<ExpressionTree> numbers, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            while (text instanceof ParenthesizedTree grouped) text = grouped.getExpression();
            if (TextJoins.text(typeOf(text))) {
                if (text instanceof BinaryTree both && both.getKind() == Tree.Kind.PLUS && !(scalar(text, names, callees) instanceof NativeIr.Text)) {
                    var left = formatText(both.getLeftOperand(), numbers, names, callees);
                    var right = left == null ? null : formatText(both.getRightOperand(), numbers, names, callees);
                    return right == null ? null : new NativeIr.Text(left.value() + right.value());
                }
                return scalar(text, names, callees) instanceof NativeIr.Text constant ? constant : null;
            }
            if (typeOf(text).getKind() != TypeKind.INT) return null;
            numbers.add(text);
            return new NativeIr.Text(String.valueOf(NUMBERS + numbers.size()));
        }

        /** A value without a call, which may be read at any time. */
        private static boolean quiet(ExpressionTree value) {
            return switch (value) {
                case ParenthesizedTree grouped -> quiet(grouped.getExpression());
                case BinaryTree both -> quiet(both.getLeftOperand()) && quiet(both.getRightOperand());
                case ArrayAccessTree access -> quiet(access.getExpression()) && quiet(access.getIndex());
                default -> still(value);
            };
        }

        private Expr number(int written, List<ExpressionTree> numbers, int least, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (written <= NUMBERS) return new Constant(Primitive.I32, written);
            return textCall("__rjc_f_size", Primitive.I32, List.of(PrimitiveSemantics.convert(scalar(numbers.get(written - NUMBERS - 1), names, callees), Primitive.I32), new Constant(Primitive.I32, least)), true);
        }

        private Expr place(ExpressionTree value, JavaFormat.Piece piece, List<ExpressionTree> numbers, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            var flags = new Constant(Primitive.I32, piece.flags());
            var width = number(piece.width(), numbers, 1, names, callees);
            var precision = number(piece.precision(), numbers, 0, names, callees);
            char conversion = piece.conversion();
            if (conversion != 's' && mayBeNull(value)) throw unsupported(value, "a value of a format that may be null has %s in native code");
            Expr given;
            if (conversion == 's' || conversion == 'c' || conversion == 'b') {
                given = textArgument(value, "Object", true, false, names, callees);
                if (conversion == 'c' && given.type() != Primitive.U16) {
                    given = RustRegionSource.textOf(textCall("__rjc_f_char", RustRegionSource.TEXT_RESULT, List.of(PrimitiveSemantics.convert(given, Primitive.I32)), true));
                } else if (conversion == 'b' && given.type() != Primitive.BOOL) {
                    throw unsupported(value, "%b shows a boolean in native code");
                }
                if (piece.bare()) return given;
                given = TextJoins.join(List.of(given));
                return RustRegionSource.textOf(textCall("__rjc_f_text", RustRegionSource.TEXT_RESULT, List.of(given, flags, width, precision), false));
            }
            given = scalar(value, names, callees);
            int bytes = ((Primitive) given.type()).bytes;
            boolean point = conversion == 'f' || conversion == 'e';
            given = PrimitiveSemantics.convert(given, point ? Primitive.F64 : Primitive.I64);
            return RustRegionSource.textOf(switch (conversion) {
                case 'd' -> textCall("__rjc_f_integer", RustRegionSource.TEXT_RESULT, List.of(given, flags, width), false);
                case 'f' -> textCall("__rjc_f_fixed", RustRegionSource.TEXT_RESULT, List.of(given, flags, width, precision), false);
                case 'e' -> textCall("__rjc_f_power", RustRegionSource.TEXT_RESULT, List.of(given, flags, width, precision), false);
                default -> textCall("__rjc_f_bits", RustRegionSource.TEXT_RESULT, List.of(given, new Constant(Primitive.I32, bytes), new Constant(Primitive.I32, conversion == 'x' ? 16 : 8), flags, width), false);
            });
        }

        /** A method of a box, which is its primitive here. Null for one that has no form yet. */
        private Expr boxUse(MethodInvocationTree call, String name, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            var receiver = ((MemberSelectTree) call.getMethodSelect()).getExpression();
            if (!(typeOf(receiver) instanceof DeclaredType type) || !(BOXES.get(type.asElement().toString()) instanceof Primitive own)) return null;
            var wanted = switch (name) {
                case "intValue" -> Primitive.I32;
                case "longValue" -> Primitive.I64;
                case "shortValue" -> Primitive.I16;
                case "byteValue" -> Primitive.I8;
                case "floatValue" -> Primitive.F32;
                case "doubleValue" -> Primitive.F64;
                case "charValue", "booleanValue" -> own;
                default -> null;
            };
            if (wanted != null) return PrimitiveSemantics.convert(scalar(receiver, names, callees), wanted);
            if (name.equals("toString")) return TextJoins.join(List.of(scalar(receiver, names, callees)));
            String owner = type.asElement().toString();
            if (name.equals("equals")) {
                var other = call.getArguments().getFirst();
                var compared = typeOf(other);
                var its = compared.getKind().isPrimitive() ? Primitive.from(compared.getKind()) : BOXES.get(compared.toString());
                if (its != own) throw unsupported(call, "this is false in Java for every value: " + compared + " is another type than " + type);
                if (mayBeNull(other)) throw unsupported(other, "native code compares with a value here, and this may be null: test for null first");
                var method = JavaLibrary.find(owner, "compare", List.of(own, own));
                return PrimitiveSemantics.binary(PrimitiveOperator.EQUAL, textCall(method.rustName(), method.result(),
                        List.of(scalar(receiver, names, callees), scalar(other, names, callees)), method.fallible()), new Constant(0));
            }
            if (name.equals("hashCode") && own == Primitive.U16) return PrimitiveSemantics.convert(scalar(receiver, names, callees), Primitive.I32);
            if (name.equals("isNaN") || name.equals("isInfinite")) {
                var method = JavaLibrary.find(owner, name, List.of(own));
                return textCall(method.rustName(), method.result(), List.of(scalar(receiver, names, callees)), false);
            }
            if (name.equals("compareTo") || name.equals("hashCode")) {
                boolean two = name.equals("compareTo");
                var method = JavaLibrary.find(owner, two ? "compare" : "hashCode", two ? List.of(own, own) : List.of(own));
                if (method == null) return null;
                var arguments = new ArrayList<Expr>(List.of(scalar(receiver, names, callees)));
                if (two) arguments.add(scalar(call.getArguments().getFirst(), names, callees));
                return textCall(method.rustName(), method.result(), arguments, method.fallible());
            }
            return null;
        }

        /**
         * A use of one of Java's own collections (JavaCollections): a constructor, a static method or a method of a list. Null for
         * any other expression.
         */
        private Expr javaCollection(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            ExpressionTree receiver = null;
            List<? extends ExpressionTree> given;
            String owner;
            TypeMirror held = null;                 // the collection whose elements the arguments are
            if (expression instanceof com.sun.source.tree.NewClassTree creation && element(creation) instanceof ExecutableElement constructor) {
                owner = JavaCollections.owner(((TypeElement) constructor.getEnclosingElement()).getQualifiedName().toString());
                if (owner != null) owner = constructor.getEnclosingElement().getSimpleName().toString();
                given = creation.getArguments();
                if (owner != null && creation.getClassBody() != null) throw unsupported(creation, "native code has no subclass of a Java collection");
            } else if (expression instanceof MethodInvocationTree call && element(call) instanceof ExecutableElement target) {
                given = call.getArguments();
                if (target.getModifiers().contains(Modifier.STATIC)) {
                    owner = JavaCollections.owner(((TypeElement) target.getEnclosingElement()).getQualifiedName().toString());
                } else if (call.getMethodSelect() instanceof MemberSelectTree select && typeOf(select.getExpression()) instanceof DeclaredType type) {
                    // The class of the receiver, not the one that declares the method: List inherits forEach from Iterable.
                    receiver = select.getExpression();
                    held = type;
                    var view = JavaCollections.view(receiver, this::typeOf);
                    owner = view != null ? view.owner() : JavaCollections.owner(((TypeElement) type.asElement()).getQualifiedName().toString());
                    if (view != null) receiver = view.map();
                    // The variable of a loop over entrySet().
                    if ("Entry".equals(owner) && receiver instanceof IdentifierTree name && loops.containsKey(element(name))) owner = "At";
                } else {
                    return null;
                }
            } else {
                return null;
            }
            if (owner == null) {
                // list.stream().count(): the reason belongs to stream().
                if (receiver != null && typeOf(receiver).toString().startsWith("java.util.")) javaCollection(receiver, names, callees);
                return null;
            }
            var target = (ExecutableElement) element(expression);
            if (target.getSimpleName().contentEquals("toString") && given.isEmpty() && !owner.equals("Iterator")) {
                var shown = owner.equals("At") ? scalar(receiver, names, callees) : collection(receiver, true, new java.util.HashMap<>(), names, callees);
                if (Set.of("KeySet", "Values", "EntrySet").contains(owner)) throw unsupported(expression, "copy the view for its text: new ArrayList<>(map.keySet()).toString()");
                return TextJoins.join(List.of(JavaCollections.shown(shown)));
            }
            boolean created = target.getKind() == ElementKind.CONSTRUCTOR;
            String name = target.getSimpleName().toString(), shown = owner + "." + name;
            boolean listed = Set.of("List.of", "Set.of", "Map.of", "Collections.emptyList", "Collections.singletonList", "Collections.emptyMap", "Collections.emptySet",
                    "Collections.singletonMap", "Collections.singleton").contains(shown);
            var erased = target.getParameters().stream().map(parameter -> erasure(parameter.asType())).toList();
            var method = listed ? null : JavaCollections.find(owner, name, erased);
            if (!listed && (method == null || method.reason() != null)) {
                throw unsupported(expression, shown + "(" + String.join(", ", erased) + ") has no native form"
                        + (method == null ? " yet; call it from @Jvm code" : ": " + method.reason()));
            }
            var result = created || typeOf(expression).getKind() != TypeKind.VOID ? collectionType(typeOf(expression)) : UNIT;
            if (result == null) {
                throw unsupported(expression, "the elements of a Java collection in native code are numbers, booleans, chars, Strings and records so far, and "
                        + typeOf(expression) + " has others");
            }
            if (NativeIr.Text.TYPE.equals(result)) result = RustRegionSource.TEXT_RESULT;
            if (listed) return listOf(expression, target, given, result, names, callees);
            var arguments = new ArrayList<Expr>();
            var lent = new java.util.HashMap<Local, Boolean>();        // -> whether only to read it
            if (receiver != null && owner.equals("At")) {
                var map = loops.get(element(receiver));
                lent.put(map, method.reads());
                arguments.add(new Read(map));
                arguments.add(new Read(names.get(element(receiver))));
            } else if (receiver != null) {
                arguments.add(collection(receiver, method.reads(), lent, names, callees));
            }
            var types = expression instanceof MethodInvocationTree call ? ((javax.lang.model.type.ExecutableType) typeOf(call.getMethodSelect())).getParameterTypes()
                    : target.getParameters().stream().map(VariableElement::asType).toList();
            String called = method.rust();
            boolean moves = false;
            for (int index = 0; index < given.size(); index++) {
                var argument = given.get(index);
                while (argument instanceof ParenthesizedTree grouped) argument = grouped.getExpression();
                if (erased.get(index).equals("Comparator")) {
                    if (method.natural() != null && argument.getKind() == Tree.Kind.NULL_LITERAL) {
                        called = method.natural();
                        continue;
                    }
                    var ordered = created ? created(typeOf(expression)) : elementOf(receiver != null ? typeOf(receiver) : typeOf(given.getFirst()));
                    var order = comparator(argument, ordered, names, callees);
                    // A TreeMap or a PriorityQueue keeps the function.
                    if (created) requireNoCapture(argument);
                    arguments.add(order);
                    continue;
                }
                if (argument.getKind() == Tree.Kind.NULL_LITERAL) throw unsupported(argument, "a value in a collection of native code is never null");
                var function = collectionClosure(argument, types.get(index), JavaCollections.NULLS.get(called), names, callees);
                if (function != null) {
                    arguments.add(function);
                    continue;
                }
                var primitive = Primitive.from(types.get(index).getKind());
                if (primitive != null) {
                    arguments.add(PrimitiveSemantics.convert(scalar(argument, names, callees), primitive));
                } else if (JavaCollections.COLLECTIONS.contains(erased.get(index)) || name.equals("equals")) {
                    // The first list of a static method is what it changes.
                    var other = collection(argument, method.reads() || index > 0 || receiver != null, lent, names, callees);
                    if (name.equals("equals") && !bare(other.type()).equals(bare(arguments.getFirst().type()))) {
                        throw unsupported(argument, "equals of two collections in native code compares two of the same kind and elements");
                    }
                    arguments.add(other);
                } else {
                    var wanted = wanted(target, index, receiver == null ? null : held, owner, name);
                    if (receiver == null && !shown.equals("Map.entry")) wanted = given.getFirst() == argument || !(typeOf(given.getFirst()) instanceof DeclaredType) ? null : elementOf(typeOf(given.getFirst()));
                    // Collections.nCopies, Map.entry: the element says what the collection holds.
                    if (wanted == null) wanted = element(typeOf(argument).getKind().isPrimitive() ? types.get(index) : typeOf(argument));
                    if (wanted == null) throw unsupported(argument, "this value has no native form as an element of a collection");
                    boolean refuses = Set.of("Queue", "LinkedList").contains(owner) && !held.toString().startsWith("java.util.LinkedList");
                    arguments.add(item(argument, wanted, refuses, names, callees));
                    moves |= wanted instanceof RustValue;
                }
            }
            if ((called.endsWith("::sort") || Set.of("RjcList::most", "RjcList::least", "RjcList::search").contains(called))) {
                requireOrder(expression, elementOf(typeOf(receiver != null ? receiver : given.getFirst())), callees);
            } else if (created && Set.of("RjcMap::tree", "RjcMap::tree_copy", "RjcMap::tree_set", "RjcQueue::heap", "RjcQueue::heap_sized", "RjcQueue::heap_copy").contains(called)) {
                requireOrder(expression, created(typeOf(expression)), callees);
            }
            Type gives = method.gives() ? JavaCollections.box(result) : result;
            if ((called.endsWith("cursor") || called.startsWith("RjcList::iterator")) && JavaShared.is(arguments.getFirst().type())) {
                // The collection has other names, which may change it between two steps.
                var item = RustRegionSource.type(elementOf(typeOf(expression)));
                boolean list = called.startsWith("RjcList::");
                String type = list ? "RjcFarList<" + item + ">" : called.endsWith("back_cursor") ? "RjcFarBack<" + item + ">" : "RjcFar<" + item + ", " + RustRegionSource.type(JavaShared.inside(arguments.getFirst().type())) + ">";
                String start = list ? "(|list| RjcFarList::over(list, 0))" : called.endsWith("back_cursor") ? "RjcFarBack::over" : "(|on| RjcFar::over(on, |whole: &mut " + RustRegionSource.type(JavaShared.inside(arguments.getFirst().type())) + "| whole." + called.substring(called.indexOf("::") + 2) + "()))";
                if (called.equals("RjcList::iterator_at")) start = "RjcFarList::over";
                return new StaticCall(start, new Signature(new RustValue(type, RustValue.ASSIGNED, RustValue.Access.OWNED), arguments.stream().map(Expr::type).toList()), arguments, true, StaticCall.Moves.ALL);
            }
            if (called.endsWith("cursor") && arguments.getFirst().type() instanceof RustValue on) {
                String over = bare(on);
                var item = RustRegionSource.type(elementOf(typeOf(expression)));
                gives = new RustValue(called.endsWith("back_cursor") ? "RjcBackward<'_, " + item + ">" : "RjcWalker<'_, " + item + ", " + over + ">", RustValue.ASSIGNED, RustValue.Access.OWNED);
            }
            // An iterator over a map, a set or a queue is another one than that of a list.
            if (called.startsWith("RjcCursor::") && arguments.getFirst().type() instanceof RustValue walker && !walker.rust().contains("RjcCursor<")) {
                called = (walker.rust().contains("RjcFar") ? walker.rust().replaceFirst("^&(mut )?", "").replaceFirst("<.*", "") : walker.rust().contains("RjcWalker<") ? "RjcWalker" : "RjcBackward") + called.substring("RjcCursor".length());
            }
            return JavaCollections.call(called, gives, arguments, method.fallible() && !Set.of("RjcMap::tree", "RjcQueue::heap").contains(called),
                    !moves ? StaticCall.Moves.NONE : receiver != null || JavaCollections.kind(arguments.getFirst().type()) != null ? StaticCall.Moves.REST : StaticCall.Moves.ALL);
        }

        private static String bare(Type type) {
            return type instanceof RustValue value ? value.rust().replaceFirst("^&(mut )?", "") : RustRegionSource.type(type);
        }

        /** What a new sorted collection sorts: its first type argument. */
        private Type created(TypeMirror collection) {
            return element(bound(((DeclaredType) collection).getTypeArguments().getFirst()));
        }

        /** The type of an argument that is an element, a key or a value. */
        private Type wanted(ExecutableElement target, int index, TypeMirror held, String owner, String name) {
            if (!(held instanceof DeclaredType type) || type.getTypeArguments().isEmpty()) return null;
            int value = type.getTypeArguments().size() - 1;
            boolean second = value == 1 && (index > 0 || name.equals("containsValue") || owner.equals("At") || owner.equals("Entry"));
            return element(bound(type.getTypeArguments().get(second ? 1 : 0)));
        }

        private static final String NO_ORDER = "this record has no compareTo in native code: implement Comparable of the record itself, or give a comparator";

        /** The static form of the compareTo of a record (JavaForms), or null. */
        private ExecutableElement order(ValueRecord record) {
            for (var named : rustNames.keySet()) {
                if (named instanceof ExecutableElement method && method.getSimpleName().toString().endsWith("_compareTo") && method.getEnclosingElement().getSimpleName().contentEquals(JavaForms.FORMS) && method.getParameters().size() == 2
                        && method.getParameters().stream().allMatch(parameter -> records.get(((DeclaredType) parameter.asType()).asElement()) instanceof NativeRecord one && one.layout().equals(record))) return method;
            }
            return null;
        }

        private void requireOrder(Tree at, Type item, Collection<ExecutableElement> callees) {
            if (item instanceof ValueRecord record && order(record) instanceof ExecutableElement compare) callees.add(compare);
            else if (item instanceof ValueRecord) throw unsupported(at, NO_ORDER);
        }

        /** A function that a collection keeps may read nothing of the method: the method ends before it. */
        private void requireNoCapture(ExpressionTree function) {
            var own = new HashSet<Element>();
            new com.sun.source.util.TreeScanner<Void, Void>() {
                @Override public Void visitVariable(VariableTree variable, Void ignored) {
                    own.add(element(variable));
                    return super.visitVariable(variable, ignored);
                }

                @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                    if (element(name) instanceof VariableElement variable && variable.getKind() != ElementKind.FIELD && variable.getConstantValue() == null && !own.contains(variable)) {
                        throw unsupported(name, "a collection keeps this comparator, which must not read variables of the method in native code: put what it compares by into the elements");
                    }
                    return null;
                }
            }.scan(function, null);
        }

        /** A Comparator: a lambda, a method reference, or one that the methods of Comparator make. */
        private Closure comparator(ExpressionTree given, Type item, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (item == null) throw unsupported(given, "the elements that this compares have no native form");
            String depth = "lambda" + names.size() + "_";
            var parameters = List.of(new Local(depth + "0", item), new Local(depth + "1", item));
            if (given instanceof MethodInvocationTree) return new Closure(parameters, compared(given, parameters.get(0), parameters.get(1), names, callees));
            if (given instanceof com.sun.source.tree.LambdaExpressionTree || given instanceof com.sun.source.tree.MemberReferenceTree) return collectionClosure(given, typeOf(given), null, names, callees);
            throw unsupported(given, "native code takes a comparator as a lambda, a method reference or a call of Comparator written here");
        }

        private Expr compared(ExpressionTree comparator, Local one, Local two, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            while (comparator instanceof ParenthesizedTree grouped) comparator = grouped.getExpression();
            if (comparator instanceof com.sun.source.tree.MemberReferenceTree reference) {
                return PrimitiveSemantics.convert(referenced(reference, List.of(one, two), names, callees), Primitive.I32);
            }
            if (comparator instanceof com.sun.source.tree.LambdaExpressionTree lambda && lambda.getParameters().size() == 2 && lambda.getBody() instanceof ExpressionTree body) {
                var scope = ConstantTables.copy(names);
                scope.put(element(lambda.getParameters().get(0)), one);
                scope.put(element(lambda.getParameters().get(1)), two);
                return PrimitiveSemantics.convert(scalar(body, scope, callees), Primitive.I32);
            }
            if (!(comparator instanceof MethodInvocationTree call) || !(element(call) instanceof ExecutableElement target)) {
                throw unsupported(comparator, "native code takes a comparator as a lambda, a method reference or a call of Comparator written here");
            }
            String name = target.getSimpleName().toString();
            var given = call.getArguments();
            var receiver = target.getModifiers().contains(Modifier.STATIC) || !(call.getMethodSelect() instanceof MemberSelectTree select) ? null : select.getExpression();
            switch (name) {
                case "naturalOrder" -> { return natural(comparator, new Read(one), new Read(two), callees); }
                case "reverseOrder" -> { return given.isEmpty() ? natural(comparator, new Read(two), new Read(one), callees) : compared(given.getFirst(), two, one, names, callees); }
                case "reversed" -> { return compared(receiver, two, one, names, callees); }
                case "comparingByKey", "comparingByValue" -> {
                    // An entry is a copy, and so is what it gives.
                    boolean key = name.equals("comparingByKey");
                    var parts = new ArrayList<Expr>();
                    for (var local : List.of(one, two)) {
                        var type = JavaCollections.boxed(local.type()) ? null : unboxed(RustValue.parts(RustRegionSource.type(local.type())).get(key ? 0 : 1));
                        if (type == null) throw unsupported(comparator, "the entries that this compares have no native form");
                        parts.add(JavaCollections.call(key ? "RjcEntry::key" : "RjcEntry::value", type, List.of(new Read(local)), false, StaticCall.Moves.NONE));
                    }
                    if (given.isEmpty()) {
                        requireOrder(comparator, parts.getFirst().type(), callees);
                        return new StaticCall("__rjc_natural", new Signature(Primitive.I32, List.of(parts.get(0).type(), parts.get(1).type())), parts, false, StaticCall.Moves.ALL);
                    }
                    var order = comparator(given.getFirst(), parts.getFirst().type(), names, callees);
                    return new StaticCall("__rjc_by", new Signature(Primitive.I32, List.of(parts.get(0).type(), parts.get(1).type(), order.type())), List.of(parts.get(0), parts.get(1), order), true, StaticCall.Moves.ALL);
                }
                case "comparing", "comparingInt", "comparingLong", "comparingDouble" -> { return keys(call, one, two, names, callees); }
                case "thenComparing", "thenComparingInt", "thenComparingLong", "thenComparingDouble" -> {
                    boolean whole = given.size() == 1 && erasure(target.getParameters().getFirst().asType()).equals("Comparator");
                    var next = whole ? compared(given.getFirst(), one, two, names, callees) : keys(call, one, two, names, callees);
                    var later = new Closure(List.of(), next);
                    var first = compared(receiver, one, two, names, callees);
                    return new StaticCall("__rjc_then", new Signature(Primitive.I32, List.of(Primitive.I32, later.type())), List.of(first, later), true, StaticCall.Moves.ALL);
                }
                default -> throw unsupported(comparator, "Comparator." + name + " has no native form yet: write a lambda");
            }
        }

        private Expr natural(Tree at, Expr one, Expr two, Collection<ExecutableElement> callees) {
            requireOrder(at, one.type(), callees);
            boolean text = one.type().equals(RustRegionSource.TEXT_RESULT);
            return new StaticCall("__rjc_natural", new Signature(Primitive.I32, List.of(one.type(), two.type())), text ? List.of(RustRegionSource.copyText(RustRegionSource.textOf(one)),
                    RustRegionSource.copyText(RustRegionSource.textOf(two))) : List.of(one, two), false, StaticCall.Moves.ALL);
        }

        /** Comparator.comparing(key) and the like: the keys of both, compared. */
        private Expr keys(MethodInvocationTree call, Local one, Local two, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            var function = call.getArguments().getFirst();
            var type = (DeclaredType) typeOf(function);
            var primitive = switch (type.asElement().getSimpleName().toString()) {
                case "ToIntFunction" -> Primitive.I32;
                case "ToLongFunction" -> Primitive.I64;
                case "ToDoubleFunction" -> Primitive.F64;
                default -> null;
            };
            var keys = new ArrayList<Expr>();
            for (var local : List.of(one, two)) {
                Expr key;
                if (function instanceof com.sun.source.tree.MemberReferenceTree reference) {
                    key = referenced(reference, List.of(local), names, callees);
                } else if (function instanceof com.sun.source.tree.LambdaExpressionTree lambda && lambda.getBody() instanceof ExpressionTree body) {
                    var scope = ConstantTables.copy(names);
                    scope.put(element(lambda.getParameters().getFirst()), local);
                    key = scalar(body, scope, callees);
                } else {
                    throw unsupported(function, "native code takes the key of a comparator as a method reference or a lambda with one expression");
                }
                var wanted = primitive != null ? primitive : element(bound(type.getTypeArguments().get(1)));
                if (wanted instanceof Primitive number) key = PrimitiveSemantics.convert(key, number);
                else if (wanted == RustRegionSource.TEXT_RESULT) key = RustRegionSource.copyText(key);
                keys.add(key);
            }
            if (call.getArguments().size() == 1) return natural(call, keys.get(0), keys.get(1), callees);
            var order = comparator(call.getArguments().get(1), keys.getFirst().type(), names, callees);
            return new StaticCall("__rjc_by", new Signature(Primitive.I32, List.of(keys.get(0).type(), keys.get(1).type(), order.type())), List.of(keys.get(0), keys.get(1), order), true, StaticCall.Moves.ALL);
        }

        /** The result of a method of a collection: void has none, a record is its layout. */
        private Type collectionType(TypeMirror mirror) {
            var element = mirror instanceof DeclaredType ? element(mirror) : null;
            return element != null ? element : valueType(mirror);
        }

        private Type elementOf(TypeMirror collection) {
            return collection instanceof DeclaredType type && !type.getTypeArguments().isEmpty() ? element(bound(type.getTypeArguments().getFirst())) : null;
        }

        /** The simple name of a parameter's class, as JavaCollections has it: Object for a type parameter. */
        static String erasure(TypeMirror mirror) {
            if (mirror instanceof javax.lang.model.type.TypeVariable) return "Object";
            if (mirror instanceof ArrayType array) return erasure(array.getComponentType()) + "[]";
            return mirror instanceof DeclaredType declared ? declared.asElement().getSimpleName().toString() : mirror.toString();
        }

        /** An element given to a collection. Java compares it with equals, where an Integer never equals a Long. */
        private Expr item(ExpressionTree given, Type wanted, boolean refuses, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            // Some collections refuse null with an exception. The others hold it in Java, and here end with a message.
            if (holdsBox(given) && !typeOf(given).getKind().isPrimitive()) {
                var box = boxed(given, names, callees);
                var inner = unboxed(((RustValue) box.type()).rust().substring("RjcBox<".length(), ((RustValue) box.type()).rust().length() - 1));
                if (!inner.equals(wanted)) throw unsupported(given, "this value has another type than the elements, which Java's equals never finds");
                return new StaticCall(refuses ? "__rjc_unbox" : "__rjc_not_null", new Signature(wanted, List.of(box.type())), List.of(box), refuses, StaticCall.Moves.ALL);
            }
            // Integer.valueOf(x) and (Integer) x choose remove(Object): here both are the value.
            if (given instanceof TypeCastTree cast && typeOf(cast) instanceof DeclaredType && element(typeOf(cast)) instanceof Primitive) given = cast.getExpression();
            else if (given instanceof MethodInvocationTree call && element(call) instanceof ExecutableElement target && target.getSimpleName().contentEquals("valueOf")
                    && call.getArguments().size() == 1 && element(typeOf(call)) instanceof Primitive boxed && boxed.equals(element(typeOf(call.getArguments().getFirst())))) {
                given = call.getArguments().getFirst();
            }
            if (wanted instanceof ValueRecord layout && record(typeOf(given)) instanceof NativeRecord record && record.layout().equals(layout)) {
                return recordValue(given, record, names, callees);
            }
            var value = scalar(given, names, callees);
            if (wanted == RustRegionSource.TEXT_RESULT && value.type().equals(NativeIr.Text.TYPE)) value = RustRegionSource.copyText(value);
            if (!value.type().equals(wanted)) throw unsupported(given, "this value has another type than the elements, which Java's equals never finds");
            return value;
        }

        /** A collection given to a function, lent for the call. */
        private Expr collection(ExpressionTree given, boolean reads, Map<Local, Boolean> lent, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            var view = JavaCollections.view(given, this::typeOf);
            if (view != null) {
                if (view.owner().equals("EntrySet")) requireUnchanged(given, view.map());
                if (!reads) throw unsupported(given, "keySet(), values() and entrySet() are only read here");
                var map = collection(view.map(), true, lent, names, callees);
                String kind = view.owner().equals("KeySet") ? "RjcKeys" : view.owner().equals("Values") ? "RjcValues" : "RjcEntries";
                var type = new RustValue(kind + "<'_, " + String.join(", ", RustValue.parts(JavaShared.is(map.type()) ? JavaShared.inside(map.type()).rust() : bare(map.type()))) + ">", RustValue.ASSIGNED, RustValue.Access.OWNED);
                return new StaticCall(kind.equals("RjcKeys") ? "RjcMap::keys" : kind.equals("RjcValues") ? "RjcMap::values" : "RjcMap::entries", new Signature(type, List.of(map.type())), List.of(map));
            }
            var local = ownedLocal(given, names);
            var value = local != null ? new Read(local) : scalar(given, names, callees);
            // A collection that may be null: Java's exception when it is.
            if (JavaCollections.boxed(value.type())) value = value(value);
            if (!(value.type() instanceof RustValue held) || !COLLECTION.matcher(held.rust()).find()) {
                throw unsupported(given, "native code takes a collection of its own here");
            }
            if (value instanceof Read read && !JavaShared.is(value.type())) {
                var before = lent.put(read.place().base(), reads);
                if (before != null && !(before && reads)) throw unsupported(given, "one list is given twice to a call that changes it: copy it first with new ArrayList<>(list)");
            }
            return value;
        }

        private static final String KEPT = "a mapping that is kept is a copy of its key and value in native code, and Java's shows what the map gets later: ";
        /** The methods of a map that leave it as it is. */
        private static final Set<String> LOOKS = Set.of("get", "getOrDefault", "containsKey", "containsValue", "size", "isEmpty", "keySet", "values", "entrySet", "forEach", "equals", "hashCode", "toString",
                "firstKey", "lastKey", "floorKey", "lowerKey", "ceilingKey", "higherKey", "navigableKeySet");

        /** The mapping of a loop as a value, which is a copy: nothing may change the map while the copy may be read. */
        private Expr keptEntry(IdentifierTree name, Map<Element, Local> names) {
            var entry = element(name);
            for (var path = TreePaths.of(unit, name); path != null; path = path.getParentPath()) {
                if (path.getLeaf() instanceof EnhancedForLoopTree repeat && entry.equals(element(repeat.getVariable()))) requireUnchanged(name, JavaCollections.view(repeat.getExpression(), this::typeOf).map());
            }
            var map = loops.get(entry);
            return JavaCollections.call("RjcMap::entry_at", valueType(typeOf(name)), List.of(new Read(map), new Read(names.get(entry))), true, StaticCall.Moves.NONE);
        }

        private void requireUnchanged(Tree kept, ExpressionTree map) {
            while (map instanceof ParenthesizedTree grouped) map = grouped.getExpression();
            for (var path = TreePaths.of(unit, kept); path != null; path = path.getParentPath()) if (path.getLeaf() instanceof MethodTree found && found.getName().toString().startsWith(JavaIdioms.NOW)) return;
            if (!(map instanceof IdentifierTree name) || !(element(name) instanceof VariableElement variable) || variable.getKind() == ElementKind.FIELD) {
                throw unsupported(kept, KEPT + "give the map a local variable, which nothing changes after this");
            }
            if (shared.contains(variable.asType())) throw unsupported(kept, KEPT + "this map has other names, which may change it");
            Tree start = kept;
            MethodTree method = null;
            for (var path = TreePaths.of(unit, kept); path != null && method == null; path = path.getParentPath()) {
                if (path.getLeaf() instanceof MethodTree found) method = found;
                else if (path.getLeaf() instanceof EnhancedForLoopTree || path.getLeaf() instanceof com.sun.source.tree.ForLoopTree || path.getLeaf() instanceof com.sun.source.tree.WhileLoopTree
                        || path.getLeaf() instanceof com.sun.source.tree.DoWhileLoopTree) start = path.getLeaf();
            }
            // A stream of which the caller uses the mapping at once, and that changes no map.
            if (method == null || method.getName().toString().startsWith(JavaIdioms.NOW)) return;
            if (variable.getKind() == ElementKind.PARAMETER && String.valueOf(typeOf(method.getReturnType())).contains("java.util.Map.Entry")) {
                throw unsupported(kept, KEPT + "this method gives them back while its caller may change the map");
            }
            long from = trees.getSourcePositions().getStartPosition(unit, start);
            new com.sun.source.util.TreeScanner<Void, Void>() {
                private boolean map(ExpressionTree value) { return value instanceof IdentifierTree one && variable.equals(element(one)) && trees.getSourcePositions().getStartPosition(unit, one) >= from; }

                private IllegalArgumentException refused(Tree at) { return unsupported(at, KEPT + "this may change the map while such a copy is in use"); }

                @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                    if (call.getMethodSelect() instanceof MemberSelectTree select) {
                        String called = select.getIdentifier().toString();
                        if (map(select.getExpression()) && !LOOKS.contains(called)) throw refused(call);
                        if (select.getExpression() instanceof MethodInvocationTree view && view.getMethodSelect() instanceof MemberSelectTree on && map(on.getExpression())
                                && (called.startsWith("remove") || called.startsWith("retain") || called.equals("clear") || called.equals("iterator"))) throw refused(call);
                        if (called.equals("setValue") && trees.getSourcePositions().getStartPosition(unit, call) >= from) throw refused(call);
                    }
                    for (var argument : call.getArguments()) {
                        if (map(argument) && element(call) instanceof ExecutableElement target && trees.getPath(target) != null) {
                            int index = call.getArguments().indexOf(argument);
                            if (index >= target.getParameters().size() || !reads(target.getParameters().get(index))) throw refused(call);
                        }
                    }
                    return super.visitMethodInvocation(call, ignored);
                }

                @Override public Void visitAssignment(com.sun.source.tree.AssignmentTree write, Void ignored) {
                    if (JavaScalarControlFlow.thisField(write.getVariable()) && String.valueOf(typeOf(write.getVariable())).contains("java.util.Map.Entry")) throw refused(write);
                    return super.visitAssignment(write, ignored);
                }
            }.scan(method.getBody(), null);
        }

        private static final java.util.regex.Pattern COLLECTION = java.util.regex.Pattern.compile("^&?(mut )?Rjc(Shared|List|Map|Queue|Cursor|Walker|Backward|Far\\w*|Entry)<");

        /** List.of(a, b, ...): the elements in their order, then no change. */
        private Expr listOf(ExpressionTree call, ExecutableElement target, List<? extends ExpressionTree> given, Type result, Map<Element, Local> names,
                            Collection<ExecutableElement> callees) {
            if (target.isVarArgs() && given.size() == 1 && typeOf(given.getFirst()) instanceof ArrayType) {
                throw unsupported(call, "give the elements one by one, not as an array");
            }
            var wanted = elementOf(typeOf(call));
            String kind = JavaCollections.kind(result);
            var whole = result;
            if (JavaShared.is(result)) result = JavaShared.inside(result);
            Expr list = JavaCollections.call(kind.equals("RjcMap") ? "RjcMap::linked" : "RjcList::new", result, List.of(), false, StaticCall.Moves.NONE);
            boolean map = typeOf(call) instanceof DeclaredType type && type.getTypeArguments().size() == 2;
            for (int index = 0; index < given.size(); index += map ? 2 : 1) {
                var parts = new ArrayList<Expr>(List.of(list, item(given.get(index), wanted, true, names, callees)));
                if (map) parts.add(item(given.get(index + 1), element(bound(((DeclaredType) typeOf(call)).getTypeArguments().get(1))), true, names, callees));
                list = JavaCollections.call(kind + (kind.equals("RjcMap") && !map ? "::with_key" : "::with"), result, parts, true, StaticCall.Moves.ALL);
            }
            return JavaCollections.call(kind + "::fixed", whole, List.of(list), false, StaticCall.Moves.ALL);
        }

        /**
         * A use of a generated Rust library class: a method, a variant constructor, an enum constant
         * or a tuple component. Native code calls the Rust function itself. Null when the
         * expression is not such a use.
         */
        private Expr rustLibrary(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            // int.class stands for Rust's type i32: a PhantomData<i32>, from which rustc infers a type argument.
            if (expression instanceof MemberSelectTree literal && literal.getIdentifier().contentEquals("class")) {
                if (!(valueType(typeOf(expression)) instanceof RustValue type)) throw unsupported(expression, "this class stands for no Rust type in native code");
                return new StaticCall("__rjc_class::" + type.rust().substring(type.rust().indexOf('<')), new Signature(type, List.of()), List.of());
            }
            if ((expression instanceof IdentifierTree || expression instanceof MemberSelectTree)
                    && element(expression) instanceof VariableElement field
                    && field.getEnclosingElement() instanceof TypeElement owner && rustClass(owner, expression)) {
                var constant = RustIntrinsic.find(owner.getQualifiedName().toString(), field.getSimpleName().toString(), -1);
                if (constant == null) return null;
                return new StaticCall(constant.rustName, new Signature(valueType(field.asType()), List.of()), List.of());
            }
            if (expression instanceof com.sun.source.tree.NewClassTree creation && element(creation) instanceof ExecutableElement constructor
                    && constructor.getEnclosingElement() instanceof TypeElement created && rustClass(created, expression)) {
                var intrinsic = RustIntrinsic.find(created.getQualifiedName().toString(), "<init>", creation.getArguments().size());
                if (intrinsic == null || creation.getClassBody() != null) {
                    throw unsupported(creation, "this constructor of " + created.getSimpleName() + " has no native form yet");
                }
                // javac's type of the creation, with the type arguments it inferred (Tuple2<Bound<Long>, ...>).
                var made = valueType(typeOf(creation));
                if (made == null) throw unsupported(creation, "the type of this value has no native form");
                var arguments = new ArrayList<Expr>();
                var parameters = new ArrayList<Type>();
                for (int index = 0; index < creation.getArguments().size(); index++) {
                    var given = creation.getArguments().get(index);
                    var declared = constructor.getParameters().get(index).asType();
                    var primitive = Primitive.from(declared.getKind());
                    if (primitive != null) {
                        arguments.add(PrimitiveSemantics.convert(scalar(given, names, callees), primitive));
                        parameters.add(primitive);
                        continue;
                    }
                    // new LazyCell<>(() -> 5): a function, with the types that javac gave it.
                    var function = closure(given, typeOf(given), names, callees);
                    if (function != null) {
                        arguments.add(function);
                        parameters.add(function.type());
                        continue;
                    }
                    // A type parameter of a generic value (a tuple's component): the Rust function is
                    // generic too, so the argument's own type, as javac attributed it, is the parameter's.
                    var expected = valueType(declared.getKind() == TypeKind.TYPEVAR ? typeOf(given) : declared);
                    // A constructor with a type parameter of its own (new Layout(int.class)): the argument says it.
                    if (expected == null && !constructor.getTypeParameters().isEmpty()) expected = valueType(typeOf(given));
                    if (expected == null) throw unsupported(creation, "this constructor parameter type has no native form");
                    var passed = intrinsic.moves.moves(index) ? ownedLocal(given, names) : null;
                    var value = passed != null ? new Read(passed) : scalar(given, names, callees);
                    if (intrinsic.moves.moves(index) && lent(expected, value.type())) throw consumesParameter(given);
                    if (!expected.equals(value.type())) throw unsupported(given, "this constructor argument has no native form");
                    arguments.add(value);
                    parameters.add(expected);
                }
                return new StaticCall(intrinsic.rustName, new Signature(made, parameters), arguments, intrinsic.fallible, intrinsic.moves);
            }
            if (!(expression instanceof MethodInvocationTree call) || !(element(call) instanceof ExecutableElement target)
                    || !(target.getEnclosingElement() instanceof TypeElement library) || !rustClass(library, expression)) return null;
            var component = tuplePlace(expression, names);
            if (component != null) return new Read(component);
            var view = sliceOf(call, target, names, callees);
            if (view != null) return view;
            boolean writer = target.getSimpleName().contentEquals("writeFmt") && library.getQualifiedName().contentEquals("dev.rjc.rust.core.fmt.Formatter");
            if (writer || target.getSimpleName().contentEquals("format") && library.getQualifiedName().contentEquals("dev.rjc.rust.core.fmt.Fmt")) {
                return formatCall(call, writer, names, callees);
            }
            // Overloads that differ only in the element type of their varargs are named with it.
            var variable = target.isVarArgs() ? ((ArrayType) target.getParameters().getLast().asType()).getComponentType() : null;
            var intrinsic = RustIntrinsic.find(library.getQualifiedName().toString(), target.getSimpleName() + (variable == null ? ""
                    : "<" + (variable instanceof DeclaredType declared ? declared.asElement().getSimpleName() : variable.toString()) + ">"),
                    target.getParameters().size());
            // A function of an interface can have a row of its own for one class: count<Filter>.
            if (intrinsic != null && library.getKind() == ElementKind.INTERFACE && call.getMethodSelect() instanceof MemberSelectTree select
                    && typeOf(select.getExpression()) instanceof DeclaredType given) {
                var own = RustIntrinsic.find(library.getQualifiedName().toString(), target.getSimpleName() + "<" + given.asElement().getSimpleName() + ">",
                        target.getParameters().size());
                if (own != null) intrinsic = own;
            }
            if (intrinsic == null) {
                throw unsupported(call, library.getSimpleName() + "." + target.getSimpleName()
                        + " has no native form yet; call it from @Jvm code");
            }
            // javac's type of the method at this call, with the type arguments it inferred.
            if (!(typeOf(call.getMethodSelect()) instanceof javax.lang.model.type.ExecutableType method)) {
                throw unsupported(call, "javac gave no method type for this Rust library call");
            }
            var result = typeOf(call) instanceof ArrayType ? localType(typeOf(call)) : valueType(typeOf(call));
            if (result == null) throw unsupported(call, "the result type of this Rust library call has no native form");
            var arguments = new ArrayList<Expr>();
            var parameters = new ArrayList<Type>();
            var borrowed = new java.util.HashMap<Local, Boolean>();        // -> whether only to read it
            // Rust's const N (first_chunk::<N>): the first Java argument, a compile-time constant.
            String called = intrinsic.rustName;
            int constant = intrinsic.constArgument() ? 0 : -1;
            List<String> item = null;               // of an iterator that lends: as Java names it, as Rust gives it
            if (constant == 0) {
                var given = call.getArguments().get(0);
                Long value = scalar(given, names, callees) instanceof Constant fixed && fixed.value() instanceof Number number
                        && fixed.type() != Primitive.F32 && fixed.type() != Primitive.F64 ? number.longValue() : null;
                if (value == null || value < 0 || value > Integer.MAX_VALUE) {
                    throw unsupported(given, "Rust's N of " + library.getSimpleName() + "." + target.getSimpleName()
                            + " is a const generic: native code needs a compile-time constant from 0 to 2147483647 here");
                }
                called = intrinsic.rustName + "::<" + value + ">";
            }
            if (intrinsic.receiver) {
                if (!(call.getMethodSelect() instanceof MemberSelectTree select)) {
                    throw unsupported(call, "a Rust library method needs an explicit receiver");
                }
                var owner = ownedLocal(select.getExpression(), names);
                var receiver = owner != null ? new Read(owner) : scalar(select.getExpression(), names, callees);
                if (owner != null) borrowed.put(owner, RustIntrinsic.shares(called, 0));
                if (!(receiver.type() instanceof RustValue held)) throw unsupported(select, "the receiver is not a Rust library value");
                if (intrinsic.moves.moves(0) && lent(valueType(typeOf(select.getExpression())), held)) throw consumesParameter(select);
                arguments.add(receiver);
                parameters.add(receiver.type());
                if (BY_REFS.contains(intrinsic.rustName)) {
                    String iterator = held.rust();
                    for (String borrow : List.of(RustValue.BY_REF, "&mut ")) if (iterator.startsWith(borrow)) iterator = iterator.substring(borrow.length());
                    result = new RustValue(RustValue.BY_REF + iterator, RustValue.ASSIGNED, RustValue.Access.REBORROW);
                } else {
                    result = reborrowed(result, typeOf(select.getExpression()), held, true);
                }
                var byReference = RustIntrinsic.find(library.getQualifiedName().toString(), target.getSimpleName() + "<ref>", target.getParameters().size());
                if (byReference != null && owns(typeOf(call))) {
                    called = byReference.rustName;
                    result = RustValue.lent(RustValue.read(((RustValue) result).rust()));
                }
                var named = valueType(typeOf(select.getExpression()));
                if (!held.equals(named) && held.lentFrom(named)) {
                    if (held.access() == RustValue.Access.REBORROW && !RustIntrinsic.shares(called, 0) && !intrinsic.moves.moves(0)) throw unsupported(call, LENT_VALUE);
                    if (held.access() == RustValue.Access.COPY && !LENT_OPTION.contains(target.getSimpleName().toString())) throw unsupported(call, LENT_VALUE);
                    // unwrap and expect give the reference on; the others answer about the Option. A tuple gives its component.
                    if (held.access() == RustValue.Access.COPY && result instanceof RustValue) {
                        result = RustValue.lent(RustValue.parts(held.rust()).getFirst());
                    } else if (tupleAccessor(target) && result instanceof RustValue) {
                        result = component(held, target, result);
                    }
                }
                item = RustValue.lentItem(held.rust());
                if (item != null && result instanceof RustValue given && given.rust().equals("Option<" + item.get(0) + ">")) {
                    result = RustValue.lent("Option<" + item.get(1) + ">");
                }
            }
            if (variable != null) {
                var values = variable(call, variable, names, callees);
                arguments.add(values);
                parameters.add(values.type());
            }
            for (int index = 0; index < call.getArguments().size() && variable == null; index++) {
                if (index == constant) continue;           // given as ::<N>, not as an argument
                var function = closure(call.getArguments().get(index), method.getParameterTypes().get(index), item,
                        ACCUMULATING.contains(target.getSimpleName().toString()), names, callees);
                if (function != null) {
                    arguments.add(function);
                    parameters.add(function.type());
                    continue;
                }
                // Rust's IntoIterator is a bound, not a type: the Rust function is generic over what it
                // is given (a vector, a slice, an iterator), so the argument's own type is the parameter's.
                var declaredParameter = method.getParameterTypes().get(index);
                boolean anyIterable = declaredParameter instanceof DeclaredType bound && bound.asElement() instanceof TypeElement into
                        && into.getQualifiedName().contentEquals(INTO_ITERATOR);
                if (declaredParameter instanceof ArrayType array && Primitive.from(array.getComponentType().getKind()) instanceof Primitive element) {
                    var lent = arraySlice(call.getArguments().get(index), element, new Slice(element, true), names, callees);
                    arguments.add(lent);
                    parameters.add(lent.type());
                    continue;
                }
                // The same for Object, which stands for &dyn Debug: rustc checks that the type prints.
                boolean any = anyIterable || declaredParameter instanceof DeclaredType bound && bound.asElement() instanceof TypeElement object
                        && object.getQualifiedName().contentEquals("java.lang.Object") && !call.getArguments().get(index).getKind().equals(Tree.Kind.NULL_LITERAL);
                var givenType = any ? typeOf(call.getArguments().get(index)) : declaredParameter;
                var expected = givenType.getKind().isPrimitive() ? Primitive.from(givenType.getKind()) : any && record(givenType) != null ? record(givenType).layout() : valueType(givenType);
                if (expected == null) throw unsupported(call.getArguments().get(index), "this parameter type has no native form");
                var passed = ownedLocal(call.getArguments().get(index), names);
                boolean reads = RustIntrinsic.shares(called, arguments.size());
                Boolean before = passed == null ? null : borrowed.put(passed, reads);
                if (before != null && !(before && reads)) {
                    throw unsupported(call.getArguments().get(index), "an owned Rust value is passed twice to one call that changes it");
                }
                var value = passed != null ? new Read(passed) : scalar(call.getArguments().get(index), names, callees);
                if (expected instanceof Primitive primitive && value.type() instanceof Primitive
                        && target.getParameters().get(index).asType().getKind().isPrimitive()) {
                    value = PrimitiveSemantics.convert(value, primitive);
                }
                // A helper's own parameter is already a reference to the value; it is passed on.
                boolean passedOn = lent(expected, value.type());
                if (anyIterable && value.type() instanceof RustValue iterator && iterator.reborrows(expected)) {
                    result = reborrowed(result, typeOf(call.getArguments().get(index)), iterator, false);
                    expected = iterator;
                }
                if (passedOn && intrinsic.moves.moves(arguments.size())) throw consumesParameter(call.getArguments().get(index));
                if (!passedOn && !expected.equals(value.type())) {
                    throw unsupported(call.getArguments().get(index), "argument type disagrees with the Rust library parameter");
                }
                arguments.add(value);
                parameters.add(passedOn ? value.type() : expected);
            }
            if (target.getSimpleName().contentEquals("fromIter") && arguments.size() == 1 && ownBuffer(result, parameters.getFirst())) {
                var own = RustIntrinsic.find(library.getQualifiedName().toString(), "fromIter<own>", 1);
                if (own != null) called = own.rustName;
            }
            // Only an owned value is moved in (Place.set, HashMap.insert): for the others the arguments are evaluated before the receiver is borrowed.
            var moves = intrinsic.moves == StaticCall.Moves.REST && arguments.stream().skip(1).noneMatch(argument -> argument.type() instanceof RustValue value && value.owned())
                    ? StaticCall.Moves.NONE : intrinsic.moves;
            // sort_by_key, max_by_key and the others take a key that is Ord, which Rust's floats are not (rustc's E0277).
            if (arguments.stream().anyMatch(argument -> argument instanceof Closure function && (function.result() == Primitive.F32 || function.result() == Primitive.F64))
                    && ORD_BOUND.matcher(intrinsic.rustSource).find()) {
                throw unsupported(call, "a float or double key has no order in Rust (f32 and f64 are not Ord): compare with the _by form and "
                        + "F64.totalCmp, or make the key an integer");
            }
            // The component of a tuple that another call made: the tuple is given by value.
            return new StaticCall(called, new Signature(result, parameters), arguments, intrinsic.fallible,
                    tupleAccessor(target) ? StaticCall.Moves.ALL : moves);
        }

        /**
         * {@code Fmt.format(text, values)} or {@code formatter.writeFmt(text, values)}: Rust's format! or write! with the
         * constant text, in a function of its own (FormatTexts). Each value is lent, and rustc checks that it prints.
         */
        private Expr formatCall(MethodInvocationTree call, boolean writer, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            var given = call.getArguments();
            if (!(scalar(given.getFirst(), names, callees) instanceof Text text)) {
                throw unsupported(given.getFirst(), "native code takes a constant format text: Rust reads it when it compiles");
            }
            var values = given.subList(1, given.size());
            if (values.size() == 1 && typeOf(values.getFirst()) instanceof ArrayType) throw unsupported(values.getFirst(), "give the values one by one, not as an array");
            String name;
            try {
                name = FormatTexts.function(text.value(), values.size(), writer);
            } catch (IllegalArgumentException wrong) {
                throw unsupported(given.getFirst(), "the format text: " + wrong.getMessage());
            }
            var arguments = new ArrayList<Expr>();
            var parameters = new ArrayList<Type>();
            if (writer) {
                if (!(call.getMethodSelect() instanceof MemberSelectTree select)) throw unsupported(call, "a Rust library method needs an explicit receiver");
                var receiver = scalar(select.getExpression(), names, callees);
                arguments.add(receiver);
                parameters.add(receiver.type());
            }
            for (var value : values) {
                if (value.getKind() == Tree.Kind.NULL_LITERAL) throw unsupported(value, "Rust has no null to print");
                var javaType = typeOf(value);
                Type expected = javaType.getKind().isPrimitive() ? Primitive.from(javaType.getKind()) : record(javaType) != null ? record(javaType).layout() : valueType(javaType);
                if (expected == null) throw unsupported(value, "this value has no native form");
                var passed = ownedLocal(value, names);
                var made = passed != null ? new Read(passed) : scalar(value, names, callees);
                boolean passedOn = lent(expected, made.type());
                if (!passedOn && !expected.equals(made.type())) throw unsupported(value, "this value has no native form");
                arguments.add(made);
                parameters.add(passedOn ? made.type() : expected);
            }
            var result = valueType(typeOf(call));
            if (result == null) throw unsupported(call, "the result type of this call has no native form");
            return new StaticCall(name, new Signature(result, parameters), arguments, true, StaticCall.Moves.NONE);
        }

        /**
         * Whether fromIter of a Vec or a VecDeque gets such a collection, or the iterator that owns one, of the
         * same Rust element: Rust then keeps the buffer, which an adapter in between would hide.
         */
        private static boolean ownBuffer(Type collection, Type given) {
            if (!(collection instanceof RustValue made) || !(given instanceof RustValue value) || !made.rust().endsWith(">")) return false;
            String element = made.rust().substring(made.rust().indexOf('<'));
            return value.rust().equals(made.rust()) || value.rust().equals("Vec" + element) || value.rust().equals("std::vec::IntoIter" + element)
                || value.rust().equals("std::collections::vec_deque::IntoIter" + element);
        }

        /** Whether the value is a helper's own parameter: the caller's value of this owned type, lent as {@code &mut}. */
        private static boolean lent(Type type, Type value) {
            return type instanceof RustValue owned && owned.owned() && value instanceof RustValue held
                    && held.access() == RustValue.Access.REBORROW && (held.rust().equals("&mut " + owned.rust()) || held.sharedOf(owned));
        }

        private UnsupportedJava consumesParameter(Tree tree) {
            return unsupported(tree, "this call uses up a value that the caller of this method still owns; make the call where the value is created");
        }

        /** The functions by_ref of Iterator, Read and Write: the result borrows its receiver. */
        private static final Set<String> BY_REFS = Set.of("__rjc_iterator_byref", "__rjc_read_byref", "__rjc_write_byref");
        private static final Set<String> LENT_OPTION = Set.of("isSome", "isNone", "unwrap", "expect");
        private static final String LENT_VALUE = "this value is lent only to be read: on an Option of it use isSome, isNone, unwrap or expect; getMut and entry give a Place to change the value";

        /** Whether the type is an Option of a value that Rust does not copy. */
        private boolean owns(TypeMirror type) {
            return type instanceof DeclaredType option && option.getTypeArguments().size() == 1
                    && valueType(option.getTypeArguments().getFirst()) instanceof RustValue value && value.owned();
        }

        private static final String INTO_ITERATOR = "dev.rjc.rust.core.iter.IntoIterator", ITERATOR = "dev.rjc.rust.core.iter.Iterator";

        /**
         * A call of a static helper method of the native sources whose result or a parameter is a
         * Rust library value (helperValue); null for any other expression, and for a helper of
         * primitives only, which the primitive path lowers. An owned local is lent as &mut, not
         * read: it stays the caller's.
         */
        /** A type parameter bound by Ord in the source of a library function; PartialOrd is not. */
        private static final java.util.regex.Pattern ORD_BOUND = java.util.regex.Pattern.compile("[:+] ?Ord\\b");

        /**
         * A call of a {@code @Jvm} static method of the sources: native code leaves for Java and comes back. Values are primitives and
         * Strings, which are copied. An exception of the method ends the native code and reaches the Java code that called it.
         */
        private Expr javaCall(MethodInvocationTree call, ExecutableElement target, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            String name = target.getEnclosingElement().getSimpleName() + "." + target.getSimpleName();
            var owner = (TypeElement) target.getEnclosingElement();
            boolean near = trees.getPath(target).getCompilationUnit().getPackageName() == null ? unit.getPackageName() == null
                    : trees.getPath(target).getCompilationUnit().getPackageName().toString().equals(String.valueOf(unit.getPackageName()));
            boolean open = target.getModifiers().contains(Modifier.PUBLIC) && owner.getModifiers().contains(Modifier.PUBLIC);
            if (target.getModifiers().contains(Modifier.PRIVATE) || owner.getModifiers().contains(Modifier.PRIVATE) || !near && !open) {
                throw unsupported(call, "native code calls the @Jvm method " + name + " through a generated class of the package, which cannot see it: it must not be private"
                        + (near ? "" : ", and in another package it is public in a public class"));
            }
            if (target.isVarArgs() || !target.getTypeParameters().isEmpty()) {
                throw unsupported(call, "native code calls a @Jvm method without type parameters and without a variable number of arguments: " + name);
            }
            var arguments = new ArrayList<Expr>();
            var types = new ArrayList<Primitive>();
            for (int index = 0; index < target.getParameters().size(); index++) {
                var declared = target.getParameters().get(index).asType();
                var argument = call.getArguments().get(index);
                var primitive = Primitive.from(declared.getKind());
                if (primitive == null && !declared.toString().equals("java.lang.String")) throw unsupported(argument, JAVA_VALUES.formatted(name, declared));
                var value = scalar(argument, names, callees);
                if (primitive != null) value = PrimitiveSemantics.convert(value, primitive);
                else if (!value.type().equals(NativeIr.Text.TYPE)) throw unsupported(argument, "native code gives a String (or RustString.asStr()) to " + name);
                arguments.add(value);
                types.add(primitive);
            }
            var returned = target.getReturnType();
            boolean isVoid = returned.getKind() == TypeKind.VOID;
            var result = Primitive.from(returned.getKind());
            if (!isVoid && result == null && !returned.toString().equals("java.lang.String")) throw unsupported(call, JAVA_VALUES.formatted(name, returned));
            // Two address words and up to two words for an argument: the JVM has 255 slots, of which a long takes two.
            if (types.size() > 40) throw unsupported(call, "native code gives a @Jvm method at most 40 arguments");
            callees.add(target);
            var called = onJvm.add(target, owner.getQualifiedName().toString(), java.util.Collections.unmodifiableList(types), result, isVoid);
            var made = new StaticCall(called.rustName(), new Signature(isVoid ? UNIT : result != null ? result : RustRegionSource.TEXT_RESULT,
                    arguments.stream().map(Expr::type).toList()), arguments, true);
            return called.textResult() ? RustRegionSource.textOf(made) : made;
        }

        /** A call of a native method of another JAR: its C function, through the address that its library gives when this one is loaded. */
        private Expr otherCall(MethodInvocationTree call, ExecutableElement target, String type, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            String name = type + "." + target.getSimpleName();
            var entry = others.entry(type, target.getSimpleName().toString());
            if (entry == null) throw unsupported(call, name + " is no native method of its JAR. Call it from a @Jvm method");
            if (entry.refusal() != null) throw unsupported(call, "native code of this JAR cannot call " + name + " directly: " + entry.refusal() + ". Call it from a @Jvm method");
            var expected = new ArrayList<Type>();
            for (var parameter : target.getParameters()) {
                // Only the list says whether the other method writes the array.
                boolean writes = expected.size() < entry.parameters().size() && entry.parameters().get(expected.size()).startsWith("&mut ");
                expected.add(parameter.asType() instanceof DeclaredType && sharedElements(parameter.asType()) instanceof Slice slice ? slice
                        : lentArray(parameter.asType()) ? new RustValue((writes ? "&mut [" : "&[") + RustRegionSource.type(elementType(((ArrayType) parameter.asType()).getComponentType())) + "]",
                                writes ? "&mut []" : "&[]", writes ? RustValue.Access.REBORROW : RustValue.Access.COPY)
                        : valueType(parameter.asType()));
            }
            if (!expected.stream().map(NativeApi::token).toList().equals(entry.parameters())) {
                throw unsupported(call, "the list of native methods and the class " + type + " in its JAR disagree about " + target.getSimpleName() + ": rebuild that JAR");
            }
            var arguments = new ArrayList<Expr>();
            var lent = new java.util.HashMap<Local, Boolean>();           // -> whether only to read it
            for (int index = 0; index < expected.size(); index++) {
                var argument = call.getArguments().get(index);
                var wanted = expected.get(index);
                if (wanted instanceof Primitive primitive) {
                    arguments.add(PrimitiveSemantics.convert(scalar(argument, names, callees), primitive));
                    continue;
                }
                if (target.getParameters().get(index).asType() instanceof ArrayType listed) {
                    var slice = new Slice(elementType(listed.getComponentType()), true, entry.parameters().get(index).startsWith("&mut "));
                    var given = arrayArgument(argument, slice, names, callees);
                    if (given instanceof Read read && read.type() instanceof Slice copied && !copied.stableStorage()) {
                        throw unsupported(argument, "stable native array required; copied JVM input can reach this method");
                    }
                    var array = given instanceof Read read ? read.place().base() : given instanceof Borrow borrow && borrow.array() instanceof Read read ? read.place().base() : null;
                    Boolean before = array == null ? null : lent.put(array, !slice.mutable());
                    if (before != null && (slice.mutable() || !before)) throw unsupported(argument, "one array is lent twice to a call that writes it: native code has one name for an array that changes");
                    arguments.add(given);
                    continue;
                }
                var local = argument instanceof IdentifierTree ? names.get(element(argument)) : null;
                var value = local != null ? new Read(local) : scalar(argument, names, callees);
                boolean writes = entry.parameters().get(index).contains("&mut ");
                boolean matches = wanted instanceof Slice shared ? value.type() instanceof Slice given && given.element().equals(shared.element()) && (given.mutable() || !writes)
                        : value.type().equals(wanted) || wanted instanceof RustValue reference && reference.sharedOf(value.type());
                if (!matches) throw unsupported(argument, "the argument must have the parameter type of " + name);
                Boolean before = local == null || wanted.equals(NativeIr.Text.TYPE) ? null : lent.put(local, !writes);
                if (before != null && (writes || !before)) throw unsupported(argument, "one array is lent twice to a call that writes it: native code has one name for an array that changes");
                arguments.add(value);
            }
            var called = others.use(type, target.getSimpleName().toString());
            var result = called.text() ? RustRegionSource.TEXT_RESULT : valueType(target.getReturnType());
            var made = new StaticCall(called.rustName(), new Signature(result, arguments.stream().map(Expr::type).toList()), arguments, called.fallible());
            return called.text() ? RustRegionSource.textOf(made) : made;
        }

        private static final String JAVA_VALUES = "native code and the @Jvm method %s exchange primitives and Strings, not %s: "
                + "pass what native code needs of it, or let the method look the object up from an id";

        /** Texts that + joins: a new String, read as its text. */
        private Expr joined(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            return TextJoins.join(TextJoins.parts(expression, part -> shown(part, names, callees),
                    part -> part instanceof IdentifierTree || JavaScalarControlFlow.thisField(part) ? names.get(element(part)) : null, this::typeOf, this::unsupported));
        }

        /** Whether a method of the program gives a String of its own, not a view of one that it received. */
        private boolean givesText(ExecutableElement target) {
            if (!textResult(target)) return false;
            if (texts.entry(target) || ofObject(target)) return true;
            var path = trees.getPath(target);
            if (path == null || !(path.getLeaf() instanceof MethodTree body)) return false;
            var owner = in(path.getCompilationUnit());
            // A variable that may be null holds its text; what a test for null leaves of it is copied for the caller.
            boolean[] tested = {false};
            new com.sun.source.util.TreeScanner<Void, Void>() {
                @Override public Void visitReturn(ReturnTree exit, Void ignored) {
                    tested[0] |= exit.getExpression() != null && owner.holdsBox(exit.getExpression());
                    return super.visitReturn(exit, ignored);
                }

                @Override public Void visitLambdaExpression(com.sun.source.tree.LambdaExpressionTree lambda, Void ignored) { return null; }
            }.scan(body.getBody(), null);
            return tested[0] || texts.gives(target, body, owner::element, owner::typeOf);
        }

        private boolean fields(ExpressionTree expression) {
            return expression instanceof MethodInvocationTree call && element(call) instanceof ExecutableElement target && target.getEnclosingElement().toString().equals("dev.rjc.runtime.bridge.Fields");
        }

        /** The calls of Fields that JavaIdioms writes for objects of plain classes and for static fields. Null for any other expression. */
        private Expr field(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (!fields(expression)) return null;
            var call = (MethodInvocationTree) expression;
            var target = (ExecutableElement) element(call);
            var given = call.getArguments();
            String name = target.getSimpleName().toString();
            if (name.equals("as")) return scalar(given.getFirst(), names, callees);
            if (name.equals("make")) {
                var type = (RustValue) valueType(typeOf(call));
                var kind = scalar(given.getFirst(), names, callees);
                return new StaticCall("(|kind: i32| { let mut made = " + type.rust().substring("RjcRef<".length(), type.rust().length() - 1) + "::default(); made.kind = kind; RjcRef::of(made) })", new Signature(type, List.of(kind.type())), List.of(kind));
            }
            if (name.equals("sort")) {
                var part = Primitive.from(((ArrayType) typeOf(given.getFirst())).getComponentType().getKind());
                var values = arrayArgument(given.getFirst(), new Slice(part, true, true), names, callees);
                var from = PrimitiveSemantics.convert(scalar(given.get(1), names, callees), Primitive.I32);
                var to = PrimitiveSemantics.convert(scalar(given.get(2), names, callees), Primitive.I32);
                String rust = RustRegionSource.type(part);
                // Double.compare: -0.0 before 0.0, and every NaN last.
                String order = part == Primitive.F32 || part == Primitive.F64 ? "sort_unstable_by(|one, other| one.is_nan().cmp(&other.is_nan()).then_with(|| if one.is_nan() { std::cmp::Ordering::Equal } else { one.total_cmp(other) }))" : "sort_unstable()";
                return new StaticCall("(|values: &mut [" + rust + "], from: i32, to: i32| values[from as usize..to as usize]." + order + ")", new Signature(UNIT, List.of(values.type(), from.type(), to.type())), List.of(values, from, to));
            }
            if (name.equals("list")) {
                var type = (RustValue) valueType(typeOf(call));
                var items = scalar(given.getFirst(), names, callees);
                boolean counted = JavaShared.is(items.type());
                return new StaticCall(counted ? "(|list: " + RustRegionSource.type(items.type()) + "| { list.change().map(|mut list| list.sized = true).ok(); list })" : "(|mut list: " + RustRegionSource.type(items.type()) + "| { list.sized = true; list })",
                        new Signature(type, List.of(items.type())), List.of(items), false, StaticCall.Moves.ALL);
            }
            if (name.equals("lock")) {
                return new StaticCall("(|enter: bool| { static LOCK: RjcMonitor = RjcMonitor::new(); if enter { LOCK.enter() } else { LOCK.leave() } })", new Signature(UNIT, List.of(Primitive.BOOL)), List.of(scalar(given.getFirst(), names, callees)));
            }
            // What the type of the field is in native code: the type argument, or the primitive that the name ends with.
            var primitive = java.util.Arrays.stream(Primitive.values()).filter(one -> one.javaType != null && name.replace("2", "").endsWith(Character.toUpperCase(one.javaType.charAt(0)) + one.javaType.substring(1))).findFirst().orElse(null);
            String work = primitive == null ? name : name.replace(Character.toUpperCase(primitive.javaType.charAt(0)) + primitive.javaType.substring(1), "");
            Type type = primitive;
            if (work.equals("setConstant")) {
                type = Primitive.I32;
                work = "set";
            } else if (work.equals("constant")) {
                type = Primitive.I32;
                work = "get";
            } else if (primitive == null && !work.equals("kind") && !work.equals("length") && !work.equals("lockOf")) {
                if (work.equals("only")) type = helperType(typeOf(call), false);
                else type = boxType(typeOf(call.getTypeArguments().getFirst()));
                if (type == null) throw unsupported(call, "a field of the type " + (call.getTypeArguments().isEmpty() ? typeOf(call) : call.getTypeArguments().getFirst()) + " has no form in native code");
            }
            if (work.equals("only") || work.equals("shared")) {
                var first = given.getLast();
                String made = "-";
                if (first instanceof MethodInvocationTree maker && element(maker) instanceof ExecutableElement method && rustNames.containsKey(method)) {
                    callees.add(method);
                    made = rustNames.get(method);
                    // The maker gives the value itself, a field that may be null a box.
                    if (JavaCollections.boxed(type) && !nulls.contains(method)) throw unsupported(call, "internal error: a static field that may be null starts with a value that is never null");
                }
                var arguments = new ArrayList<Expr>();
                if (work.equals("shared")) {
                    arguments.add(scalar(given.get(0), names, callees));
                    arguments.add(primitive != null ? PrimitiveSemantics.convert(scalar(given.get(1), names, callees), primitive) : boxed(given.get(1), (RustValue) type, names, callees));
                }
                return new StaticCall("__rjc_static " + work + " " + made + " " + RustRegionSource.type(type), new Signature(type, arguments.stream().map(Expr::type).toList()), arguments, false, StaticCall.Moves.ALL);
            }
            var arguments = new ArrayList<Expr>();
            var object = given.getFirst();
            while (object instanceof ParenthesizedTree || fields(object) && ((ExecutableElement) element(object)).getSimpleName().contentEquals("as")) {
                object = object instanceof ParenthesizedTree grouped ? grouped.getExpression() : ((MethodInvocationTree) object).getArguments().getFirst();
            }
            var local = object instanceof IdentifierTree named ? names.get(element(named)) : null;
            Expr one = local != null ? new Read(local) : scalar(object, names, callees);
            String how = local == null ? "value" : JavaCollections.boxed(local.type()) ? "box" : "place";
            arguments.add(one);
            String struct = ((RustValue) one.type()).rust(), field = given.size() < 2 || work.equals("lockOf") ? "-" : (String) ((LiteralTree) given.get(1)).getValue();
            boolean two = work.endsWith("2");
            String plain = two ? work.substring(0, work.length() - 1) : work;
            for (int index = work.equals("lockOf") ? 1 : 2; index < given.size(); index++) {
                var argument = given.get(index);
                boolean last = index == given.size() - 1;
                if (plain.equals("lockOf")) arguments.add(scalar(argument, names, callees));
                else if (last && (plain.equals("fill") || plain.equals("back"))) arguments.add(textArray(typeOf(argument)) ? textItems(argument, names, callees) : arrayArgument(argument, new Slice(primitive != null ? primitive : elementType(typeOf(call.getTypeArguments().getFirst())), true), names, callees));
                else if (last && (plain.equals("set") || plain.equals("put"))) {
                    arguments.add(primitive != null ? PrimitiveSemantics.convert(scalar(argument, names, callees), primitive) : type == Primitive.I32 ? scalar(argument, names, callees) : boxed(argument, (RustValue) type, names, callees));
                } else arguments.add(PrimitiveSemantics.convert(scalar(argument, names, callees), Primitive.I32));
            }
            if (type != null) {
                String cell = JavaShared.cell(type);
                if (Set.of("at", "put", "fresh", "fill", "back", "copy").contains(plain)) shared.field(struct, field, two ? "RjcRow<RjcRow<" + cell + ">>" : "RjcRow<" + cell + ">");
                else if (!plain.equals("kind")) shared.field(struct, field, cell);
            }
            if (plain.equals("lockOf")) {
                field = "rjc_lock";
                shared.field(struct, field, "RjcMonitor");
            }
            Type result = switch (plain) {
                case "get", "at" -> type;
                case "kind", "length" -> Primitive.I32;
                case "copy" -> primitive != null ? new OwnedArray(primitive) : JavaTexts.ARRAY;
                default -> UNIT;
            };
            boolean fails = !how.equals("place") || !Set.of("get", "set", "kind", "lockOf").contains(plain);
            return new StaticCall(JavaShared.FIELD + work + " " + field + " " + how + " " + (type == null ? "" : RustRegionSource.type(type)), new Signature(result, arguments.stream().map(Expr::type).toList()), arguments, fails, StaticCall.Moves.ALL);
        }

        /** The calls of Crossing that JavaIdioms writes: a value that goes between Java and native code as bytes. Null for any other expression. */
        private Expr crossing(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (!(expression instanceof MethodInvocationTree call) || !(element(call) instanceof ExecutableElement target)
                    || !target.getEnclosingElement().toString().equals("dev.rjc.runtime.bridge.Crossing")) return null;
            var bytes = new OwnedArray(Primitive.I8);
            if (target.getSimpleName().contentEquals("none")) return new StaticCall("Vec::<i8>::new", new Signature(bytes, List.of()), List.of());
            if (target.getSimpleName().contentEquals("given")) {
                var type = typeOf(call);
                Type result = boxType(type) != null && !(boxType(type) instanceof RustValue) ? boxType(type) : type.toString().equals("java.lang.String") ? RustRegionSource.TEXT_RESULT : helperType(type, false);
                if (result == null) throw unsupported(call, "Java cannot give native code a " + type + ": it holds a type without a form in native code");
                var given = arrayArgument(call.getArguments().getFirst(), new Slice(Primitive.I8, true), names, callees);
                return new StaticCall("__rjc_cross_given::<" + RustRegionSource.type(result) + ">", new Signature(result, List.of(given.type())), List.of(given));
            }
            var before = crossing(call.getArguments().getFirst(), names, callees);
            var tree = call.getArguments().get(1);
            if (TextJoins.bare(tree) instanceof IdentifierTree name && names.get(element(name)) instanceof Local local && local.type() instanceof RustValue whole && whole.owned()) {
                return new StaticCall(JavaCollections.boxed(whole) ? "__rjc_cross_some" : "__rjc_cross_put", new Signature(bytes, List.of(bytes, whole)), List.of(before, new Read(local)), false, StaticCall.Moves.ALL);
            }
            var value = !tree.getKind().equals(Tree.Kind.BOOLEAN_LITERAL) && typeOf(tree) instanceof ArrayType && !textArray(typeOf(tree)) ? helperOrLocal(tree, names, callees) : scalar(tree, names, callees);
            boolean text = RustRegionSource.TEXT_RESULT.equals(value.type()) || NativeIr.Text.TYPE.equals(value.type());
            return new StaticCall(text ? "__rjc_cross_text" : "__rjc_cross_put", new Signature(bytes, List.of(bytes, value.type())), List.of(before, value), false, StaticCall.Moves.ALL);
        }

        private Expr helperOrLocal(ExpressionTree tree, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (TextJoins.bare(tree) instanceof IdentifierTree name && names.get(element(name)) instanceof Local local) return new Read(local);
            return arrayValue(tree, (ArrayType) typeOf(tree), names, callees);
        }

        private Expr helperCall(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (crossing(expression, names, callees) instanceof Expr crossed) return crossed;
            if (field(expression, names, callees) instanceof Expr read) return read;
            // A function of a Rust file is called itself, also through the form with Java arrays, which only JVM code runs.
            var file = expression instanceof MethodInvocationTree named ? files.get(element(named)) : null;
            if (onJvm != null && file == null && expression instanceof MethodInvocationTree out && element(out) instanceof ExecutableElement method && annotated(method, JVM)
                    && method.getModifiers().contains(Modifier.STATIC) && trees.getPath(method) != null) {
                return javaCall(out, method, names, callees);
            }
            if (file == null && expression instanceof MethodInvocationTree out && element(out) instanceof ExecutableElement method && method.getModifiers().contains(Modifier.STATIC)
                    && trees.getPath(method) == null && method.getEnclosingElement() instanceof TypeElement type && others.has(type.getQualifiedName().toString())) {
                return otherCall(out, method, type.getQualifiedName().toString(), names, callees);
            }
            if (!(expression instanceof MethodInvocationTree call) || !(element(call) instanceof ExecutableElement target)
                    || file == null && !rustNames.containsKey(target) || !target.getModifiers().contains(Modifier.STATIC) || target.isVarArgs()
                    || ofObject(target) || file == null && arrayParameter(target) != null && target.getReturnType().getKind().isPrimitive()
                    || !(call.getMethodSelect() instanceof IdentifierTree || call.getMethodSelect() instanceof MemberSelectTree select
                            && element(select.getExpression()) instanceof TypeElement)) return null;
            boolean valued = !target.getReturnType().getKind().isPrimitive() && target.getReturnType().getKind() != TypeKind.VOID;
            if (file == null && !valued && target.getReturnType().getKind() != TypeKind.VOID && target.getParameters().stream().allMatch(parameter -> parameter.asType().getKind().isPrimitive()
                    || !nulls.contains(parameter) && RustRegionSource.SliceParameter.of(valueType(parameter.asType())) != null)) return null;
            Type result = nulls.contains(target) ? boxType(target.getReturnType()) : file != null && textResult(target) || givesText(target) ? RustRegionSource.TEXT_RESULT : valued ? helperType(target.getReturnType(), false)
                    : target.getReturnType().getKind() == TypeKind.VOID ? UNIT : Primitive.from(target.getReturnType().getKind());
            if (file != null && !file.direct()) {
                throw unsupported(call, "native Java code cannot pass or receive all values of " + file.rustName() + " of the Rust file: it has no enums, no structs with texts or"
                        + " lists, and no Option of a text. Mark the calling method @Jvm, or write that step in Rust too");
            }
            if (result == null && file != null && file.part() != null) {
                throw unsupported(call, "native code does not take the Option of a struct from a Rust file: give a Vec of none or one");
            }
            if (result == null) throw unsupported(call, BORROWED_HELPER);
            var arguments = new ArrayList<Expr>();
            var parameters = new ArrayList<Type>();
            var lent = new java.util.HashMap<Local, Boolean>();           // -> whether only to read it
            for (int index = 0; index < call.getArguments().size(); index++) {
                var argument = call.getArguments().get(index);
                var declared = target.getParameters().get(index).asType();
                if (bundle(declared) != null) {
                    var given = component(argument, names);
                    if (given == null) throw unsupported(argument, "a record that holds shared arrays is passed on as the method received it");
                    for (var part : Bundle.flat(List.of(given))) {
                        arguments.add(new Read(part));
                        parameters.add(part.type());
                    }
                    continue;
                }
                if (declared instanceof ArrayType listed && (file != null ? new Slice(elementType(listed.getComponentType()), true, file.writes(index))
                        : parameterType(target.getParameters().get(index))) instanceof Slice wanted) {
                    var given = arrayArgument(argument, wanted, names, callees);
                    // The array of an entry that Java calls is a copy, which only reductions read.
                    if (given instanceof Read read && read.type() instanceof Slice slice && !slice.stableStorage()) {
                        throw unsupported(argument, "stable native array required; copied JVM input can reach this helper");
                    }
                    var array = given instanceof Read read ? read.place().base() : given instanceof Borrow borrow && borrow.array() instanceof Read read ? read.place().base() : null;
                    Boolean before = array == null ? null : lent.put(array, !wanted.mutable());
                    if (before != null && !(before && !wanted.mutable())) {
                        throw unsupported(argument, "one array is lent twice to a call that writes it: native code has one name for an array that changes");
                    }
                    arguments.add(given);
                    parameters.add(given.type());
                    continue;
                }
                if (file == null && !columnar(declared) && objectReference(declared) != null) {
                    arguments.add(lentObject(argument, declared, null, arguments, names, callees));
                    parameters.add(arguments.getLast().type());
                    continue;
                }
                if (nulls.contains(target.getParameters().get(index))) {
                    var given = boxed(argument, declared, names, callees);
                    arguments.add(given);
                    parameters.add(given.type());
                    continue;
                }
                if (nulls.fixed(target.getParameters().get(index)) && !declared.getKind().isPrimitive() && mayBeNull(argument)) throw unsupported(argument, NULL_OUTSIDE);
                Expr value;
                var primitive = helperType(declared, true) instanceof Primitive box ? box : Primitive.from(declared.getKind());
                var owner = ownedLocal(argument, names);
                if (primitive != null) {
                    value = PrimitiveSemantics.convert(scalar(argument, names, callees), primitive);
                } else if (owner != null && !(JavaCollections.boxed(owner.type()) && (record(declared) != null || JavaShared.is(valueType(declared))))) {
                    boolean reads = reads(target.getParameters().get(index));
                    Boolean before = lent.put(owner, reads);
                    if (before != null && !(before && reads)) throw unsupported(argument, "an owned Rust value is lent twice to one call");
                    value = new Read(owner);
                } else {
                    value = scalar(argument, names, callees);
                }
                var expected = primitive != null ? primitive : RustRegionSource.SliceParameter.of(valueType(declared)) != null
                        ? valueType(declared) : parameterType(target.getParameters().get(index));
                boolean shared = expected instanceof RustValue reference && reference.sharedOf(value.type());
                boolean matches = expected != null && (expected.equals(value.type()) || shared
                        || expected instanceof RustValue borrowed && borrowed.access() == RustValue.Access.REBORROW
                                && value.type() instanceof RustValue held && (("&mut " + held.rust()).equals(borrowed.rust())
                                        // An element of an array of library values is lent already.
                                        || held.access() == RustValue.Access.REBORROW && held.rust().equals(borrowed.rust())));
                if (!matches) throw unsupported(argument, "the argument must have the helper's parameter type");
                arguments.add(value);
                parameters.add(shared ? expected : value.type());
            }
            if (file != null) {
                var made = new StaticCall(file.target(target.getParameters().stream().anyMatch(parameter -> parameter.asType() instanceof ArrayType)), new Signature(result, parameters), arguments, true);
                return result != RustRegionSource.TEXT_RESULT ? made : RustRegionSource.textOf(made);
            }
            callees.add(target);
            var made = new StaticCall(rustNames.get(target), new Signature(result, parameters), arguments);
            return result == RustRegionSource.TEXT_RESULT ? RustRegionSource.textOf(made) : made;
        }

        private static final String NULL_OUTSIDE = "null goes to or comes from a method that Java code calls, which has no form for it yet: test for null and give another value";

        /** RjcBox of what the type is in native code; null where a value of the type has no form for null. */
        private RustValue boxType(TypeMirror mirror) {
            if (!(mirror instanceof DeclaredType declared) || columnar(mirror)) return null;
            boolean entry = declared.asElement() instanceof TypeElement type && type.getQualifiedName().contentEquals("java.util.Map.Entry");
            var inner = entry ? valueType(mirror) : element(mirror);
            return inner == null || !entry && !(inner instanceof Primitive || inner instanceof ValueRecord || JavaShared.is(inner) || inner == RustRegionSource.TEXT_RESULT) ? null : JavaCollections.box(inner);
        }

        /** A box without a value where a null may be, for an expression that this knows to be one. */
        /** Whether an expression has the form of a value that may be null (RjcBox), also where a test shows that it is not. */
        private boolean holdsBox(ExpressionTree expression) {
            return expression.getKind() != Tree.Kind.NULL_LITERAL && nulls.boxed(expression, this::element, this::typeOf, this::givesNull);
        }

        private boolean mayBeNull(ExpressionTree expression) {
            return expression.getKind() != Tree.Kind.NULL_LITERAL && nulls.value(expression, this::element, this::typeOf, this::givesNull);
        }

        /** Whether a call is of a method of a Java collection that gives null at times. */
        private boolean givesNull(MethodInvocationTree call) {
            if (fields(call)) return Set.of("get", "at", "at2", "shared").contains(((ExecutableElement) element(call)).getSimpleName().toString());
            var method = collectionMethod(call);
            return method != null && method.gives();
        }

        private boolean holdsNull(MethodTree method) {
            boolean[] found = {element(method) instanceof ExecutableElement gives && nulls.contains(gives)};
            new com.sun.source.util.TreeScanner<Void, Void>() {
                @Override public Void visitVariable(VariableTree variable, Void ignored) {
                    var symbol = element(variable);
                    found[0] |= symbol != null && (nulls.contains(symbol) || symbol.asType() instanceof DeclaredType type && type.asElement() instanceof TypeElement one
                            && JavaCollections.owner(one.getQualifiedName().toString()) != null);
                    return super.visitVariable(variable, ignored);
                }
            }.scan(method.getBody(), null);
            return found[0];
        }

        /** The value of Objects.requireNonNull(value): each use of a value that may be null has that test. Null for another expression. */
        private ExpressionTree required(ExpressionTree expression) {
            if (expression instanceof MethodInvocationTree call && fields(call) && ((ExecutableElement) element(call)).getSimpleName().contentEquals("as")) return call.getArguments().getFirst();
            if (!(expression instanceof MethodInvocationTree call) || !(element(call) instanceof ExecutableElement target) || !target.getSimpleName().contentEquals("requireNonNull")
                    || !target.getEnclosingElement().toString().equals("java.util.Objects")) return null;
            return needed(call);
        }

        private ExpressionTree needed(MethodInvocationTree call) {
            var value = call.getArguments().getFirst();
            if (value.getKind() == Tree.Kind.NULL_LITERAL) throw unsupported(call, "null is null: throw the exception");
            if (call.getArguments().size() == 2 && (mayBeNull(value) || !(call.getArguments().get(1).getKind() == Tree.Kind.STRING_LITERAL))) {
                throw unsupported(call, "requireNonNull with a message has a native form only for a value that is never null, and with a text written there: test for null with if, and throw the exception");
            }
            return value;
        }

        /** A String, or a record with one, that may be null: a method receives a copy. */
        private static boolean ownedBox(Type type) { return JavaCollections.boxed(type) && ((RustValue) type).owned(); }

        /** Takes the copies out of the parameters that receive them. */
        private static String received(List<Local> parameters) {
            return parameters.stream().filter(parameter -> ownedBox(parameter.type())).map(parameter -> "    #[allow(unused_mut, unused_variables)]\n    let mut " + parameter.name() + " = " + parameter.name()
                    + ".take();\n").collect(Collectors.joining());
        }

        /** What a box holds, with Java's NullPointerException when it is empty; any other value as it is. */
        private Expr value(Expr given) {
            if (given.type().equals(RustRegionSource.TEXT_RESULT) && given instanceof StaticCall) return RustRegionSource.textOf(given);
            if (!JavaCollections.boxed(given.type())) return given;
            var box = (RustValue) given.type();
            String inner = box.rust().substring("RjcBox<".length(), box.rust().length() - 1);
            boolean text = inner.equals("String");
            // A local keeps what it holds.
            if (box.owned() && given instanceof Read && (unboxed(inner) instanceof ValueRecord || JavaShared.is(unboxed(inner)))) {
                return new StaticCall("__rjc_held_copy", new Signature(unboxed(inner), List.of(box)), List.of(given), true);
            }
            if (box.owned() && given instanceof Read) {
                return new StaticCall(text ? "__rjc_held_text" : "__rjc_held", new Signature(text ? NativeIr.Text.TYPE : new RustValue("&" + inner, RustValue.ASSIGNED, RustValue.Access.REBORROW), List.of(box)), List.of(given), true);
            }
            var type = unboxed(inner);
            var held = new StaticCall("__rjc_unbox", new Signature(type, List.of(box)), List.of(given), true, StaticCall.Moves.ALL);
            return text ? RustRegionSource.textOf(held) : held;
        }

        private Type unboxed(String rust) {
            if (rust.equals("String")) return RustRegionSource.TEXT_RESULT;
            for (var primitive : BOXES.values()) if (RustRegionSource.type(primitive).equals(rust)) return primitive;
            for (var record : records.values()) if (record.layout().name().equals(rust)) return record.layout();
            if (rust.startsWith("RjcRef<")) return new RustValue(rust, RustValue.ASSIGNED);
            if (rust.startsWith("RjcShared<")) return JavaShared.of(rust.substring("RjcShared<".length(), rust.length() - 1));
            return new RustValue(rust, RustValue.ASSIGNED, rust.contains("String") || rust.contains("RjcShared<") || rust.contains("RjcRef<") || records.values().stream().anyMatch(record -> record.layout().texts() && rust.matches(".*\\b" + record.layout().name() + "\\b.*")) ? RustValue.Access.OWNED : RustValue.Access.COPY);
        }

        /** An expression as a box of its own type. */
        private Expr boxed(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            return boxed(expression, typeOf(expression), names, callees);
        }

        /** An expression as a box: null, a value that may be null, or any other value. */
        private Expr boxed(ExpressionTree expression, TypeMirror wanted, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
            var box = boxType(wanted);
            if (box == null) throw unsupported(expression, "null has no form in native code for a value of the type " + wanted);
            return boxed(expression, box, names, callees);
        }

        private Expr boxed(ExpressionTree expression, RustValue box, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
            if (expression.getKind() == Tree.Kind.NULL_LITERAL) {
                return new StaticCall(box.rust().replaceFirst("<", "::<") + "::default", new Signature(box, List.of()), List.of());
            }
            if (matched.get(expression) instanceof Expr before && JavaCollections.boxed(before.type())) return before;
            if (holdsBox(expression)) {
                if (expression instanceof ConditionalExpressionTree choice) {
                    return new Select(PrimitiveSemantics.convert(scalar(choice.getCondition(), names, callees), Primitive.BOOL),
                            boxed(choice.getTrueExpression(), box, names, callees), boxed(choice.getFalseExpression(), box, names, callees));
                }
                Expr given = expression instanceof IdentifierTree name && names.get(element(name)) instanceof Local local ? new Read(local)
                        : expression instanceof ArrayAccessTree access && textArray(typeOf(access.getExpression())) ? textBox(access, names, callees)
                        : expression instanceof MethodInvocationTree ? javaCollection(expression, names, callees) : null;
                if (given == null && expression instanceof MethodInvocationTree) given = helperCall(expression, names, callees);
                if (given == null) given = objectCall(expression, names, callees);
                if (given == null || !JavaCollections.boxed(given.type())) throw unsupported(expression, "native code cannot follow where this null comes from");
                if (!given.type().equals(box)) throw unsupported(expression, "this value that may be null has another type than what it is given to");
                return box.owned() && given instanceof Read ? new StaticCall("__rjc_copied", new Signature(box, List.of(box)), List.of(given)) : given;
            }
            var inner = unboxed(box.rust().substring("RjcBox<".length(), box.rust().length() - 1));
            var value = scalar(expression, names, callees);
            if (inner instanceof Primitive primitive) value = PrimitiveSemantics.convert(value, primitive);
            else if (inner == RustRegionSource.TEXT_RESULT) value = RustRegionSource.ownText(value);
            if (value == null || !value.type().equals(inner)) throw unsupported(expression, "this value has another type than what it is given to");
            return new StaticCall("__rjc_box", new Signature(box, List.of(inner)), List.of(value), false, StaticCall.Moves.ALL);
        }

        /** What the lowering of statements needs of values that may be null. */
        private JavaScalarControlFlow.Boxes boxes(Collection<ExecutableElement> callees) {
            return new JavaScalarControlFlow.Boxes() {
                @Override public Type variable(Element variable) { return nulls.contains(variable) ? boxType(variable.asType()) : null; }
                @Override public boolean may(ExpressionTree value) { return mayBeNull(value); }
                @Override public Expr boxed(ExpressionTree value, RustValue box, Map<Element, Local> names) {
                    return box == null ? Lowering.this.boxed(value, names, callees) : Lowering.this.boxed(value, box, names, callees);
                }
                @Override public Expr shown(ExpressionTree part, Map<Element, Local> names) { return Lowering.this.shown(part, names, callees); }
            };
        }

        /** A part of a joined text: null is shown as Java shows it. */
        private Expr shown(ExpressionTree part, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (typeOf(part) instanceof DeclaredType declared && JavaTexts.type(declared.asElement().toString()) != null) return shownBuilder(part, names, callees);
            if (!holdsBox(part)) {
                return JavaCollections.type(String.valueOf(typeOf(part)).replaceFirst("<.*", "")) instanceof RustValue whole && JavaCollections.kind(whole) != null && JavaCollections.view(part, this::typeOf) == null
                        ? JavaCollections.shown(collection(part, true, new java.util.HashMap<>(), names, callees)) : scalar(part, names, callees);
            }
            var box = boxed(part, names, callees);
            if (!((RustValue) box.type()).owned()) return box;
            // The text of a record, or null.
            if (record(typeOf(part)) != null || JavaShared.is(valueType(typeOf(part)))) return box instanceof Read ? new StaticCall("__rjc_copied", new Signature(box.type(), List.of(box.type())), List.of(box)) : box;
            if (!(box instanceof Read) && !(box instanceof StaticCall copy && copy.target().equals("__rjc_copied"))) {
                return RustRegionSource.textOf(new StaticCall("__rjc_shown", new Signature(RustRegionSource.TEXT_RESULT, List.of(box.type())), List.of(box), false, StaticCall.Moves.ALL));
            }
            var local = box instanceof Read ? box : ((StaticCall) box).arguments().getFirst();
            return new StaticCall("__rjc_box_view", new Signature(new RustValue("RjcBox<&str>", "None"), List.of(box.type())), List.of(local));
        }

        /**
         * A native object that is lent for a call: from a local, a parameter, a field, or this. Rust allows one exclusive reference, so it is not
         * the receiver, not part of the receiver, and not passed twice.
         */
        private Expr lentObject(ExpressionTree given, TypeMirror declared, Expr receiver, List<Expr> before, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            while (given instanceof ParenthesizedTree grouped) given = grouped.getExpression();
            boolean own = given instanceof IdentifierTree name && name.getName().contentEquals("this");
            var local = own ? names.values().stream().filter(one -> one.name().equals("this")).findFirst().orElse(null)
                    : given instanceof IdentifierTree || JavaScalarControlFlow.thisField(given) ? names.get(element(given)) : null;
            // all.get(i) of a Columnar class: a copy without a name, which only this call sees.
            boolean unnamed = local == null && columnar(declared) && (given instanceof NewClassTree || given instanceof MethodInvocationTree);
            if (!unnamed && (local == null || !local.type().equals(valueType(declared)) && !local.type().equals(objectReference(declared)))) {
                throw unsupported(given, "a native object is passed from a local, a parameter or a field that holds it");
            }
            var lent = new ArrayList<>(before);
            if (receiver != null) lent.add(receiver);
            if (!unnamed && lent.stream().anyMatch(other -> other instanceof Read read && (read.place().base().name().equals(local.name())
                    || read.place().base().name().equals("this") && local.name().startsWith("this.") || own && read.place().base().name().startsWith("this.")))) {
                throw unsupported(given, "one native object cannot be passed twice to a call, or be passed to a method of the object that holds it");
            }
            return unnamed ? scalar(given, names, callees) : new Read(local);
        }

        /** A call of a method of a native object, or null. */
        private Expr objectCall(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            if (expression instanceof MethodInvocationTree call && element(call) instanceof ExecutableElement target
                    && rustNames.containsKey(target) && ofObject(target)
                    && target.getKind() == javax.lang.model.element.ElementKind.METHOD && !target.isVarArgs()) {
                Expr receiver;
                if (call.getMethodSelect() instanceof IdentifierTree || JavaScalarControlFlow.thisField(call.getMethodSelect())) {
                    var self = names.values().stream().filter(local -> local.name().equals("this")).findFirst().orElse(null);
                    if (self == null || !self.type().equals(objects.get(target.getEnclosingElement()).members().values().iterator().next().type())) {
                        throw unsupported(call, "a static method has no native object to call this method on");
                    }
                    receiver = new Read(self);
                } else {
                    var holder = ((MemberSelectTree) call.getMethodSelect()).getExpression();
                    while (holder instanceof ParenthesizedTree grouped) holder = grouped.getExpression();
                    var local = holder instanceof IdentifierTree || JavaScalarControlFlow.thisField(holder) ? names.get(element(holder)) : null;
                    // all.get(i).x(): a copy that has no name, so nothing sees it after the call.
                    boolean unnamed = local == null && columnar(typeOf(holder)) && (holder instanceof NewClassTree || holder instanceof MethodInvocationTree);
                    if (!unnamed && (local == null || !local.type().equals(valueType(target.getEnclosingElement().asType()))
                            && !local.type().equals(objectReference(target.getEnclosingElement())))) {
                        throw unsupported(call, "a method of a native object is called on a local or a field that holds the object");
                    }
                    receiver = unnamed ? scalar(holder, names, callees) : new Read(local);
                }
                var arguments = new ArrayList<Expr>(List.of(receiver));
                var parameters = new ArrayList<Type>(List.of(receiver.type()));
                for (int index = 0; index < call.getArguments().size(); index++) {
                    var declared = target.getParameters().get(index).asType();
                    var type = Primitive.from(declared.getKind());
                    Expr value;
                    if (nulls.fixed(target.getParameters().get(index)) && type == null && mayBeNull(call.getArguments().get(index))) throw unsupported(call.getArguments().get(index), NULL_OUTSIDE);
                    if (nulls.contains(target.getParameters().get(index))) {
                        value = boxed(call.getArguments().get(index), declared, names, callees);
                    } else if (type != null) {
                        value = PrimitiveSemantics.convert(scalar(call.getArguments().get(index), names, callees), type);
                    } else if (declared instanceof ArrayType && parameterType(target.getParameters().get(index)) instanceof Slice wanted) {
                        value = arrayArgument(call.getArguments().get(index), wanted, names, callees);
                        var held = value instanceof Read read ? read.place().base() : value instanceof Borrow borrow && borrow.array() instanceof Read read ? read.place().base() : null;
                        if (held != null && RustRegionSource.member(held) && receiver instanceof Read self && self.place().base().name().equals("this")) {
                            throw unsupported(call.getArguments().get(index), "a method of the object uses the array of its field by itself: "
                                    + "pass an array of a local, or make the method static");
                        }
                    } else if (objectReference(declared) != null) {
                        value = lentObject(call.getArguments().get(index), declared, receiver, arguments, names, callees);
                    } else if (bundle(declared) != null) {
                        // A record of shared arrays goes on in parts, as to a static helper.
                        var given = component(call.getArguments().get(index), names);
                        if (given == null) throw unsupported(call.getArguments().get(index), "a record that holds shared arrays is passed on as the method received it");
                        for (var part : Bundle.flat(List.of(given))) {
                            arguments.add(new Read(part));
                            parameters.add(part.type());
                        }
                        continue;
                    } else if (carriedType(declared) != null) {
                        // A shared array, a view or a record: rustc checks that a shared array is not lent twice.
                        var lent = sharedElements(declared) != null ? sharedLocal(call.getArguments().get(index), names) : null;
                        value = lent != null ? new Read(lent) : scalar(call.getArguments().get(index), names, callees);
                        if (!carriedType(declared).equals(value.type())) {
                            throw unsupported(call.getArguments().get(index), "the argument must have the parameter's type");
                        }
                    } else {
                        var slice = valueType(declared);
                        value = scalar(call.getArguments().get(index), names, callees);
                        if (RustRegionSource.SliceParameter.of(slice) == null || !slice.equals(value.type())) {
                            throw unsupported(call.getArguments().get(index), "the argument must have the parameter's slice type");
                        }
                    }
                    arguments.add(value);
                    parameters.add(value.type());
                }
                if (!textResult(target) && !target.getModifiers().contains(Modifier.PRIVATE) && handedResult(target)) {
                    throw unsupported(call, "a method of a native object that returns an array gives it to Java: "
                            + "native code calls a private method that returns the Vec or array itself");
                }
                var returned = target.getReturnType().getKind();
                Type result = nulls.contains(target) ? boxType(target.getReturnType()) : returned == TypeKind.VOID ? UNIT : returned.isPrimitive() ? Primitive.from(returned)
                        : textResult(target) ? RustRegionSource.TEXT_RESULT
                        : recordResult(target.getReturnType()) != null ? recordResult(target.getReturnType()) : ownResult(target.getReturnType());
                if (result == null) throw unsupported(call, "a method of a native object returns a primitive, a record or nothing, a private one also a Rust library value that it made");
                callees.add(target);
                var made = new StaticCall(rustNames.get(target), new Signature(result, parameters), arguments);
                return textResult(target) && !nulls.contains(target) ? RustRegionSource.textOf(made) : made;
            }
            return null;
        }

        /** The row of the table for a call on a Java collection, or null. */
        private JavaCollections.Method collectionMethod(ExpressionTree expression) {
            if (!(expression instanceof MethodInvocationTree call) || !(element(call) instanceof ExecutableElement target)) return null;
            String owner;
            if (target.getModifiers().contains(Modifier.STATIC)) {
                owner = target.getEnclosingElement() instanceof TypeElement type ? JavaCollections.owner(type.getQualifiedName().toString()) : null;
            } else if (call.getMethodSelect() instanceof MemberSelectTree select && typeOf(select.getExpression()) instanceof DeclaredType type) {
                var view = JavaCollections.view(select.getExpression(), this::typeOf);
                owner = view != null ? view.owner() : JavaCollections.owner(((TypeElement) type.asElement()).getQualifiedName().toString());
            } else {
                return null;
            }
            return owner == null ? null : JavaCollections.find(owner, target.getSimpleName().toString(), target.getParameters().stream().map(parameter -> erasure(parameter.asType())).toList());
        }

        /** Java's function types a Rust library function takes: the type arguments that are parameters, then the result. */
        private static final Map<String, int[]> FUNCTIONS = Map.of("java.util.function.Predicate", new int[] {0, -1},
                "java.util.function.Function", new int[] {0, 1}, "java.util.function.BiFunction", new int[] {0, 1, 2},
                "java.util.function.Consumer", new int[] {0, -2}, "java.util.function.Supplier", new int[] {0},
                "java.util.function.BiPredicate", new int[] {0, 1, -1},
                "java.util.function.UnaryOperator", new int[] {0, 0}, "java.util.function.BinaryOperator", new int[] {0, 0, 0}, "java.util.Comparator", new int[] {0, 0, -3},
                "java.util.function.BiConsumer", new int[] {0, 1, -2});

        /** {@code ? super T} and {@code ? extends T} of a function type: the T that javac inferred. */
        static TypeMirror bound(TypeMirror argument) {
            if (!(argument instanceof javax.lang.model.type.WildcardType wildcard)) return argument;
            return wildcard.getSuperBound() != null ? wildcard.getSuperBound() : wildcard.getExtendsBound() != null ? wildcard.getExtendsBound() : argument;
        }

        /** The type of the value a lambda or a method reference yields, from its body. */
        private Type yielded(ExpressionTree function) {
            if (function instanceof com.sun.source.tree.MemberReferenceTree reference) {
                return element(reference) instanceof ExecutableElement target ? valueType(target.getReturnType()) : null;
            }
            var body = ((com.sun.source.tree.LambdaExpressionTree) function).getBody();
            if (body instanceof ExpressionTree value) return valueType(typeOf(value));
            var returned = new ArrayList<ExpressionTree>();
            new com.sun.source.util.TreeScanner<Void, Void>() {
                @Override public Void visitLambdaExpression(com.sun.source.tree.LambdaExpressionTree inner, Void ignored) { return null; }
                @Override public Void visitReturn(com.sun.source.tree.ReturnTree statement, Void ignored) {
                    if (statement.getExpression() != null) returned.add(statement.getExpression());
                    return null;
                }
            }.scan(body, null);
            return returned.isEmpty() ? null : valueType(typeOf(returned.getFirst()));
        }

        /**
         * A lambda or method reference passed to a Rust library function, as a Rust closure. Null
         * when the parameter is not a function. A lambda may read locals of the method: Java
         * requires them to be effectively final, and rustc checks the borrow. A fault in the body
         * ends the method with that fault, as the Java exception would.
         */
        private Closure closure(ExpressionTree argument, TypeMirror parameter, Map<Element, Local> names,
                                Collection<ExecutableElement> callees) {
            return closure(argument, parameter, null, false, null, false, names, callees);
        }

        /**
         * A function for a Java collection, which gives it a String of its own. With nulls the lambda may give null, and when it is
         * true its second parameter may be null.
         */
        private Closure collectionClosure(ExpressionTree argument, TypeMirror parameter, Boolean nulls, Map<Element, Local> names,
                                Collection<ExecutableElement> callees) {
            return closure(argument, parameter, null, false, nulls, true, names, callees);
        }

        private Closure closure(ExpressionTree argument, TypeMirror parameter, List<String> lent, boolean lastOnly, Map<Element, Local> names,
                                Collection<ExecutableElement> callees) {
            return closure(argument, parameter, lent, lastOnly, null, false, names, callees);
        }

        /** The functions of Iterator whose lambda takes the accumulated value first and the item last. */
        private static final Set<String> ACCUMULATING = Set.of("fold", "rfold", "tryFold", "tryRfold", "scan");

        private static boolean assigns(ExpressionTree expression) { return JavaScalarControlFlow.assigns(expression); }

        /** The expression as a statement of its own. */
        private static com.sun.source.tree.ExpressionStatementTree statement(ExpressionTree expression) {
            return new com.sun.source.tree.ExpressionStatementTree() {
                @Override public ExpressionTree getExpression() { return expression; }
                @Override public Kind getKind() { return Kind.EXPRESSION_STATEMENT; }
                @Override public <R, D> R accept(com.sun.source.tree.TreeVisitor<R, D> visitor, D data) { return visitor.visitExpressionStatement(this, data); }
            };
        }

        /** With the item of the iterator that calls the function, when it lends its items: such a parameter is a reference. */
        private Closure closure(ExpressionTree argument, TypeMirror parameter, List<String> lent, boolean lastOnly, Boolean nulls, boolean own, Map<Element, Local> names,
                                Collection<ExecutableElement> callees) {
            if (!(parameter instanceof DeclaredType declared) || !(declared.asElement() instanceof TypeElement type)
                    || !FUNCTIONS.containsKey(type.getQualifiedName().toString())) return null;
            while (argument instanceof ParenthesizedTree grouped) argument = grouped.getExpression();
            int[] shape = FUNCTIONS.get(type.getQualifiedName().toString());
            if (declared.getTypeArguments().size() != type.getTypeParameters().size()) {
                throw unsupported(argument, "javac gave no complete type for this function");
            }
            var locals = new ArrayList<Local>();
            for (int index = 0; index < shape.length - 1; index++) {
                var parameterType = bound(declared.getTypeArguments().get(shape[index]));
                // A record of plain values is a Copy struct, which the closure receives by value.
                Type item = valueType(parameterType) != null ? valueType(parameterType) : recordResult(parameterType);
                if (item == null) throw unsupported(argument, "a parameter type of this function has no native form");
                // Rust gives a formatter to a function only as &mut: the lambda has what a helper method would have.
                if (item instanceof RustValue formatter && formatter.rust().startsWith("std::fmt::Formatter")) item = helperValue(parameterType, true);
                if (lent != null && item instanceof RustValue value && value.rust().equals(lent.get(0)) && (!lastOnly || index == shape.length - 2)) {
                    item = RustValue.lent(lent.get(1));
                }
                if (own && NativeIr.Text.TYPE.equals(item)) item = RustRegionSource.TEXT_RESULT;
                if (Boolean.TRUE.equals(nulls) && index == 1) item = JavaCollections.box(item);
                locals.add(new Local("lambda" + names.size() + "_" + index, item));
            }
            int last = shape[shape.length - 1];
            Type result = last == -1 ? Primitive.BOOL : last == -2 ? UNIT : last == -3 ? Primitive.I32
                    : collectionType(bound(declared.getTypeArguments().get(last)));
            // A function of the Rust library gives a view of a text; only a Java collection keeps a String of its own.
            if (!own && last >= 0 && NativeIr.Text.TYPE.equals(valueType(bound(declared.getTypeArguments().get(last))))) result = NativeIr.Text.TYPE;
            // flatMap's function yields any IntoIterator: the type is that of the value it yields.
            if (result == null && bound(declared.getTypeArguments().get(last)) instanceof DeclaredType yields
                    && ((TypeElement) yields.asElement()).getQualifiedName().contentEquals(INTO_ITERATOR)
                    && (argument instanceof com.sun.source.tree.MemberReferenceTree || argument instanceof com.sun.source.tree.LambdaExpressionTree)) {
                result = yielded(argument);
            }
            if (result == null) throw unsupported(argument, "the result type of this function has no native form");
            var box = nulls != null ? JavaCollections.box(result) : null;
            if (argument instanceof com.sun.source.tree.MemberReferenceTree reference) {
                if (Boolean.TRUE.equals(nulls)) throw unsupported(argument, "a value that may be null goes to this function: write a lambda that asks for null");
                var made = yielding(reference, value(referenced(reference, locals, names, callees)), result);
                return new Closure(locals, box == null ? made : new StaticCall("__rjc_box", new Signature(box, List.of(result)), List.of(made), false, StaticCall.Moves.ALL));
            }
            if (!(argument instanceof com.sun.source.tree.LambdaExpressionTree lambda) || lambda.getParameters().size() != locals.size()) {
                throw unsupported(argument, "native code takes a function only as a lambda or a method reference written at the call");
            }
            if (result instanceof RustValue value && value.owned()) refuseChangedArray(lambda);
            var scope = ConstantTables.copy(names);
            for (int index = 0; index < locals.size(); index++) scope.put(element(lambda.getParameters().get(index)), locals.get(index));
            // v -> total[0] += v: the assignment is a statement.
            var statements = lambda.getBody() instanceof BlockTree block ? block.getStatements()
                    : result.equals(UNIT) && lambda.getBody() instanceof ExpressionTree work && assigns(work) ? List.of(statement(work)) : null;
            if (statements != null) {
                // The statements are lowered as a method body is. Locals get their own names:
                // a Rust closure reads the method's locals by name.
                return new Closure(locals, new JavaScalarControlFlow(scope, this::element,
                        (expression, bindings) -> scalar(expression, bindings, callees), this::unsupported, box != null ? box : result,
                        this::localType, "lambda" + names.size() + "_").lines(this::line).writers(this::writesArray).replacing(this::replacesField).matched(matched, this::typeOf).elements(this::elementOf).boxes(boxes(callees), loops).texts(texts::owns).lower(statements));
            }
            if (box != null) return new Closure(locals, boxed((ExpressionTree) lambda.getBody(), box, scope, callees));
            if (last >= 0 && result instanceof Primitive && holdsBox((ExpressionTree) lambda.getBody())) throw unsupported(lambda, "this function gives a value that may be null to a collection, which holds none in native code");
            var body = scalar((ExpressionTree) lambda.getBody(), scope, callees);
            return new Closure(locals, yielding(lambda, result == RustRegionSource.TEXT_RESULT ? RustRegionSource.copyText(body) : body, result));
        }

        /**
         * A lambda that yields an iterator: a lambda inside it may outlive the body and takes what it
         * reads by value (RustRegionSource.escaping). For an array that is a copy, which is right only
         * while nothing changes the array.
         */
        private void refuseChangedArray(com.sun.source.tree.LambdaExpressionTree outer) {
            var inside = new HashSet<Element>();
            var changed = new HashSet<Element>();
            new com.sun.source.util.TreeScanner<Void, Integer>() {
                @Override public Void visitLambdaExpression(com.sun.source.tree.LambdaExpressionTree inner, Integer depth) {
                    return super.visitLambdaExpression(inner, depth + 1);
                }

                @Override public Void visitArrayAccess(ArrayAccessTree access, Integer depth) {
                    return array(access.getExpression()) == null ? super.visitArrayAccess(access, depth) : read(access.getExpression(), depth, access.getIndex());
                }

                @Override public Void visitMemberSelect(MemberSelectTree select, Integer depth) {
                    return select.getIdentifier().contentEquals("length") && array(select.getExpression()) != null
                            ? read(select.getExpression(), depth, null) : super.visitMemberSelect(select, depth);
                }

                @Override public Void visitAssignment(com.sun.source.tree.AssignmentTree tree, Integer depth) {
                    written(tree.getVariable());
                    return super.visitAssignment(tree, depth);
                }

                @Override public Void visitCompoundAssignment(com.sun.source.tree.CompoundAssignmentTree tree, Integer depth) {
                    written(tree.getVariable());
                    return super.visitCompoundAssignment(tree, depth);
                }

                @Override public Void visitUnary(com.sun.source.tree.UnaryTree tree, Integer depth) {
                    written(tree.getExpression());
                    return super.visitUnary(tree, depth);
                }

                // Any other use may lend the array to something that writes it.
                @Override public Void visitIdentifier(IdentifierTree name, Integer depth) {
                    if (array(name) != null) {
                        changed.add(array(name));
                        if (depth > 0) inside.add(array(name));
                    }
                    return null;
                }

                private Void read(Tree name, int depth, Tree index) {
                    if (depth > 0) inside.add(array(name));
                    return index == null ? null : scan(index, depth);
                }

                private void written(Tree target) {
                    while (target instanceof ParenthesizedTree grouped) target = grouped.getExpression();
                    if (target instanceof ArrayAccessTree access && array(access.getExpression()) != null) changed.add(array(access.getExpression()));
                }

                private Element array(Tree tree) {
                    return tree instanceof IdentifierTree name && element(name) instanceof VariableElement variable
                            && variable.asType().getKind() == TypeKind.ARRAY ? variable : null;
                }
            }.scan(outer.getBody(), 0);
            inside.retainAll(changed);
            if (!inside.isEmpty()) {
                throw unsupported(outer, "a lambda inside this one reads the array " + inside.iterator().next().getSimpleName()
                        + " and may run later, while the array changes: keep the value in a Cell");
            }
        }

        /** The value of a function's body as the result type the Rust function expects. */
        private Expr yielding(Tree function, Expr body, Type result) {
            // Java lets a lambda that yields nothing be one call that has a value (v -> total.fetchAdd(v, ..)): the value is dropped.
            if (result.equals(UNIT) && !body.type().equals(UNIT)) {
                return new StaticCall("core::mem::drop", new Signature(UNIT, List.of(body.type())), List.of(body), false, StaticCall.Moves.ALL);
            }
            if (result instanceof Primitive primitive && body.type() instanceof Primitive) body = PrimitiveSemantics.convert(body, primitive);
            if (result.equals(NativeIr.Text.TYPE) && RustRegionSource.unnamedText(body) != null) throw unsupported(function, JavaScalarControlFlow.NEW_TEXT);
            if (!result.equals(body.type())) {
                throw unsupported(function, "the function's value disagrees with the result type the Rust function expects");
            }
            return body;
        }

        /**
         * The call a method reference stands for, with the function's parameters as arguments:
         * a static method of the program ({@code Maths::twice}), a static function of the Rust
         * library ({@code I32::cmp}), or a method of a Rust library value held by a local
         * ({@code out::push}).
         */
        private Expr referenced(com.sun.source.tree.MemberReferenceTree reference, List<Local> locals, Map<Element, Local> names,
                                Collection<ExecutableElement> callees) {
            if (reference.getMode() != com.sun.source.tree.MemberReferenceTree.ReferenceMode.INVOKE
                    || !(element(reference) instanceof ExecutableElement target) || target.isVarArgs()
                    || !(target.getEnclosingElement() instanceof TypeElement owner)) {
                throw unsupported(reference, "this method reference has no native form; write a lambda");
            }
            boolean onType = element(reference.getQualifierExpression()) instanceof TypeElement;
            boolean isStatic = target.getModifiers().contains(Modifier.STATIC);
            // Record::component, as Body::speed: the component of the function's record parameter.
            var accessed = onType && locals.size() == 1 && locals.getFirst().type() instanceof ValueRecord ? record(owner.asType()) : null;
            if (accessed != null && accessed.layout().equals(locals.getFirst().type())) {
                for (int index = 0; index < accessed.components().size(); index++) {
                    if (accessed.accessor(index, target)) {
                        return component(new Place(locals.getFirst()).project(new Field(index)));
                    }
                }
            }
            var arguments = new ArrayList<Expr>();
            var parameters = new ArrayList<Type>();
            if (rustNames.containsKey(target) && isStatic && onType) {
                if (arrayParameter(target) != null || target.getParameters().size() != locals.size()
                        || !(trees.getTree(target) instanceof MethodTree declaration) || declaration.getBody() == null
                        || ownedArrayEntry(declaration, target, true, true)) {
                    throw unsupported(reference, "native scalar dependency must return a supported primitive expression");
                }
                var returned = Primitive.from(target.getReturnType().getKind());
                if (returned == null) throw unsupported(reference, "the referenced method must return a primitive");
                for (int index = 0; index < locals.size(); index++) {
                    var expected = Primitive.from(target.getParameters().get(index).asType().getKind());
                    if (expected == null || !(locals.get(index).type() instanceof Primitive)) {
                        throw unsupported(reference, "native scalar call requires primitive parameters");
                    }
                    arguments.add(PrimitiveSemantics.convert(new Read(locals.get(index)), expected));
                    parameters.add(expected);
                }
                callees.add(target);
                return new StaticCall(rustNames.get(target), new Signature(returned, parameters), arguments);
            }
            // Integer::sum, Math::max: the parameters may be boxes, which Java unboxes.
            if (isStatic && onType && trees.getPath(owner) == null && JavaLibrary.covers(owner.getQualifiedName().toString())) {
                String type = owner.getQualifiedName().toString(), name = target.getSimpleName().toString();
                var taken = target.getParameters().stream().map(parameter -> Primitive.from(parameter.asType().getKind())).toList();
                var method = taken.contains(null) ? null : JavaLibrary.find(type, name, taken);
                if (method == null) throw unsupported(reference, JavaLibrary.refusal(type, name));
                if (taken.size() != locals.size() || !locals.stream().allMatch(local -> local.type() instanceof Primitive)) {
                    throw unsupported(reference, "this method reference does not take the function's parameters");
                }
                for (int index = 0; index < taken.size(); index++) arguments.add(PrimitiveSemantics.convert(new Read(locals.get(index)), taken.get(index)));
                return new StaticCall(method.rustName(), new Signature(method.result(), List.copyOf(taken)), arguments, method.fallible());
            }
            if (!rustClass(owner, reference)) {
                throw unsupported(reference, "a method reference in native code names a static method of the program or a Rust library function");
            }
            var intrinsic = RustIntrinsic.find(owner.getQualifiedName().toString(), target.getSimpleName().toString(),
                    target.getParameters().size());
            if (intrinsic == null || intrinsic.receiver == isStatic) {
                throw unsupported(reference, owner.getSimpleName() + "." + target.getSimpleName() + " has no native form yet");
            }
            if (intrinsic.constArgument()) {
                throw unsupported(reference, "Rust's N of " + owner.getSimpleName() + "." + target.getSimpleName()
                        + " is a const generic: call it with a compile-time constant, not through a method reference");
            }
            if (intrinsic.receiver) {
                // Type::method, where the function's first parameter is the receiver, is not provided.
                var held = !onType && reference.getQualifierExpression() instanceof IdentifierTree name ? names.get(element(name)) : null;
                if (held == null) throw unsupported(reference, "a method reference to a method of a value needs a local: local::method");
                Expr receiver = new Read(held);
                if (!(receiver.type() instanceof RustValue)) throw unsupported(reference, "the receiver is not a Rust library value");
                arguments.add(receiver);
                parameters.add(receiver.type());
            }
            if (target.getParameters().size() != locals.size()) {
                throw unsupported(reference, "this method reference does not take the function's parameters");
            }
            for (int index = 0; index < target.getParameters().size(); index++) {
                // The declared type: a type parameter of the method or its class has no native form here.
                var expected = valueType(target.getParameters().get(index).asType());
                Expr value = new Read(locals.get(index));
                if (expected instanceof Primitive primitive && value.type() instanceof Primitive) value = PrimitiveSemantics.convert(value, primitive);
                if (expected == null || !expected.equals(value.type())) {
                    throw unsupported(reference, "a parameter of the referenced Rust function is generic or of another type; write a lambda");
                }
                arguments.add(value);
                parameters.add(expected);
            }
            var returned = valueType(target.getReturnType());
            if (returned == null) throw unsupported(reference, "the result of the referenced Rust function is generic; write a lambda");
            return new StaticCall(intrinsic.rustName, new Signature(returned, parameters), arguments, intrinsic.fallible, intrinsic.moves);
        }

        /**
         * An array lent to a helper, as {@code &[T]}, or as {@code &mut [T]} to one that writes it: a variable that holds the
         * array, a row of an array of arrays, or a new array, which lives until the call returns.
         */
        private Expr arrayArgument(ExpressionTree argument, Slice wanted, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            while (argument instanceof ParenthesizedTree grouped) argument = grouped.getExpression();
            var local = argument instanceof IdentifierTree || JavaScalarControlFlow.thisField(argument) ? names.get(element(argument)) : null;
            Expr value;
            boolean writable = true;
            if (local != null && local.type() instanceof Slice held) {
                value = new Read(local);
                writable = held.mutable();
            } else if (local != null && local.type() instanceof OwnedArray owned) {
                value = owned.element().equals(wanted.element()) ? new Borrow(new Read(local), wanted) : new Borrow(new Read(local));
            } else if (argument instanceof ArrayAccessTree access && typeOf(access) instanceof ArrayType) {
                var row = indexedPlace(access, names, callees);
                writable = !(row.base().type() instanceof Slice held) || held.mutable();
                value = row.type() instanceof OwnedArray owned && owned.element().equals(wanted.element()) ? new Borrow(new Read(row), wanted) : new Borrow(new Read(row));
            } else if (local == null && wanted.element() instanceof Primitive element) {
                value = arraySlice(argument, element, wanted, names, callees);
            } else {
                // What another method made lives until the call returns.
                var made = scalar(argument, names, callees);
                if (!(made.type() instanceof OwnedArray owned)) throw unsupported(argument, "array helper must receive the current array directly");
                value = new Borrow(made, owned.element().equals(wanted.element()) ? wanted : new Slice(owned.element(), true, wanted.mutable()));
            }
            if (!((Slice) value.type()).element().equals(wanted.element())) {
                throw unsupported(argument, "borrowed array element layout does not match the helper");
            }
            if (wanted.mutable() && !writable) throw unsupported(argument, "the helper writes this array, which is lent only to be read here");
            return value;
        }

        /**
         * Whether a method that the code calls, or one that it calls, assigns the field, of any object of the class; for a
         * field with an array of arrays, whether it assigns any row.
         */
        private boolean replacesField(Tree code, Element field) {
            boolean rows = field.asType() instanceof ArrayType array && array.getComponentType() instanceof ArrayType;
            return !(field.getModifiers().contains(Modifier.FINAL) && !rows) && replacesField(code, field, rows, new HashSet<>());
        }

        private boolean replacesField(Tree code, Element field, boolean rows, Set<Element> seen) {
            boolean[] found = {false};
            new com.sun.source.util.TreeScanner<Void, Void>() {
                @Override public Void visitAssignment(AssignmentTree assignment, Void ignored) {
                    ExpressionTree target = assignment.getVariable();
                    while (target instanceof ParenthesizedTree grouped) target = grouped.getExpression();
                    found[0] |= field.equals(element(target)) || rows && target instanceof ArrayAccessTree && typeOf(target) instanceof ArrayType;
                    return super.visitAssignment(assignment, ignored);
                }

                @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                    called(element(call));
                    return super.visitMethodInvocation(call, ignored);
                }

                @Override public Void visitMemberReference(com.sun.source.tree.MemberReferenceTree reference, Void ignored) {
                    called(element(reference));
                    return super.visitMemberReference(reference, ignored);
                }

                private void called(Element target) {
                    if (!(target instanceof ExecutableElement method) || trees.getPath(method) == null || !seen.add(method)) return;
                    var path = trees.getPath(method);
                    if (path.getLeaf() instanceof MethodTree tree && tree.getBody() != null) {
                        found[0] |= in(path.getCompilationUnit()).replacesField(tree.getBody(), field, rows, seen);
                    }
                }
            }.scan(code, null);
            return found[0];
        }

        /**
         * A call on a value that a field holds, or with one as an argument: Java takes the value before it evaluates the
         * later arguments; native code evaluates those first, to lend the value after them.
         */
        private void requireSameValues(MethodTree method, Map<Element, Local> names) {
            new com.sun.source.util.TreeScanner<Void, Void>() {
                @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                    ExpressionTree receiver = call.getMethodSelect();
                    // The value at the start of a chain: v of v.asSlice().index(next()).
                    while (!JavaScalarControlFlow.thisField(receiver) && !(receiver instanceof IdentifierTree)) {
                        if (receiver instanceof MemberSelectTree select) receiver = select.getExpression();
                        else if (receiver instanceof MethodInvocationTree inner) receiver = inner.getMethodSelect();
                        else if (receiver instanceof ParenthesizedTree grouped) receiver = grouped.getExpression();
                        else break;
                    }
                    if (element(receiver) instanceof VariableElement field && names.get(field) instanceof Local local) {
                        for (var argument : call.getArguments()) requireSame(local, field, argument);
                    }
                    for (int index = 0; index < call.getArguments().size(); index++) requireSameArray(call, index, names);
                    return super.visitMethodInvocation(call, ignored);
                }

                private void requireSame(Local local, Element field, Tree code) {
                    JavaScalarControlFlow.requireSameArray(local, field, code, Lowering.this::replacesField, Lowering.this::unsupported);
                }
            }.scan(method.getBody(), null);
        }

        /** Java passes the array that a field holds before it evaluates the later arguments, which must not replace it. */
        private void requireSameArray(MethodInvocationTree call, int argument, Map<Element, Local> names) {
            Tree array = call.getArguments().get(argument);
            while (array instanceof ArrayAccessTree || array instanceof ParenthesizedTree) {
                array = array instanceof ArrayAccessTree access ? access.getExpression() : ((ParenthesizedTree) array).getExpression();
            }
            var field = element(array);
            if (field == null || !(names.get(field) instanceof Local local)) return;
            for (var later : call.getArguments().subList(argument + 1, call.getArguments().size())) {
                JavaScalarControlFlow.requireSameArray(local, field, later, this::replacesField, this::unsupported);
            }
        }

        /** Whether a helper writes the array that it receives: itself, through a name of a row, or through another helper. */
        private boolean writesArray(VariableElement parameter) {
            return writesArray(parameter, new HashSet<>());
        }

        private boolean writesArray(VariableElement parameter, Set<Element> seen) {
            var file = files.get(parameter.getEnclosingElement());
            if (parameter.getEnclosingElement().getEnclosingElement().toString().equals("dev.rjc.runtime.bridge.Fields")) return parameter.getEnclosingElement().getSimpleName().contentEquals("sort");
            if (file != null) return file.writes(((ExecutableElement) parameter.getEnclosingElement()).getParameters().indexOf(parameter));
            // A native method of another JAR: its list says it.
            if (parameter.getEnclosingElement() instanceof ExecutableElement other && other.getEnclosingElement() instanceof TypeElement type && trees.getPath(other) == null
                    && others.has(type.getQualifiedName().toString())) {
                var entry = others.entry(type.getQualifiedName().toString(), other.getSimpleName().toString());
                int index = other.getParameters().indexOf(parameter);
                return entry != null && entry.refusal() == null && index < entry.parameters().size() && entry.parameters().get(index).startsWith("&mut ");
            }
            if (!(parameter.getEnclosingElement() instanceof ExecutableElement method) || !rustNames.containsKey(method)
                    || trees.getPath(method) == null || !seen.add(parameter)) return false;
            var path = trees.getPath(method);
            return path.getLeaf() instanceof MethodTree tree && tree.getBody() != null && JavaScalarControlFlow.written(tree.getBody().getStatements(), parameter,
                    in(path.getCompilationUnit())::element, given -> writesArray(given, seen));
        }

        private Place indexedPlace(ArrayAccessTree access, Map<Element, Local> names,
                                   Collection<ExecutableElement> callees) {
            var array = arrayPlace(access.getExpression(), names, callees);
            if (RustRegionSource.member(array.base())) {
                Tree field = access.getExpression();
                while (field instanceof ArrayAccessTree || field instanceof ParenthesizedTree) {
                    field = field instanceof ArrayAccessTree inner ? inner.getExpression() : ((ParenthesizedTree) field).getExpression();
                }
                JavaScalarControlFlow.requireSameArray(array.base(), element(field), access.getIndex(), this::replacesField, this::unsupported);
            }
            var index = PrimitiveSemantics.convert(scalar(access.getIndex(), names, callees), Primitive.I32);
            return array.project(new Index(index));
        }

        /** The place of an array: a variable that holds it, or a row of an array of arrays. */
        private Place arrayPlace(ExpressionTree expression, Map<Element, Local> names, Collection<ExecutableElement> callees) {
            while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
            return expression instanceof ArrayAccessTree access ? indexedPlace(access, names, callees) : new Place(stableStorage(expression, names));
        }

        private Local stableStorage(ExpressionTree expression, Map<Element, Local> names) {
            if (expression instanceof ParenthesizedTree grouped) return stableStorage(grouped.getExpression(), names);
            var local = names.get(element(expression));
            if (!(expression instanceof IdentifierTree || JavaScalarControlFlow.thisField(expression)) || local == null
                    || !(local.type() instanceof OwnedArray || local.type() instanceof Slice slice && slice.stableStorage())) {
                throw unsupported(expression, "array access requires fresh owned storage or a verified stable borrow: a local or a parameter that holds the array");
            }
            return local;
        }

        private void verifySliceOrigins(Map<ExecutableElement, Kernel> kernels, boolean packaged) {
            // Kernels admit at most one array input. An array-parameter call from such a kernel
            // can only forward that input, since native array allocation is confined to length-only entries.
            var copied = new HashSet<ExecutableElement>();
            var pending = new ArrayList<ExecutableElement>();
            for (var kernel : kernels.values()) {
                if (copiedArrayEntry(kernel, packaged)) pending.add(kernel.symbol());
            }
            for (int index = 0; index < pending.size(); index++) {
                var method = pending.get(index);
                if (!copied.add(method)) continue;
                var kernel = kernels.get(method);
                if (kernel.stableSliceHelper()) {
                    throw kernel.owner().unsupported(kernel.method(), "stable native array required; copied JVM input can reach this helper");
                }
                for (var callee : calls.get(method)) {
                    if (arrayParameter(callee) != null && kernels.containsKey(callee)) pending.add(callee);
                }
            }
        }

        private Set<ExecutableElement> checkedEffects(Map<ExecutableElement, Kernel> kernels, boolean packaged) {
            var visiting = new HashSet<Element>();
            var effects = new LinkedHashMap<ExecutableElement, Boolean>();
            // A method that can call itself ends with an exception when the stack does.
            for (var method : recursive()) {
                var kernel = kernels.get(method);
                if (kernel == null) continue;
                if (kernel.scalar() == null || kernel.ownedFlow() && !ofObject(kernel.symbol())) throw kernel.owner().unsupported(kernel.method(), "a method with this loop over an array cannot call itself in native code: put the loop into a method of its own");
                // A static method with no other exception stays a plain function, which LLVM can turn into a loop: its exception unwinds.
                if (ofObject(kernel.symbol())) effects.put(kernel.symbol(), true);
            }
            for (var method : unwinding()) {
                var kernel = kernels.get(method);
                if (kernel != null && (ofObject(kernel.symbol()) || kernel.scalar() == null || kernel.ownedFlow())) effects.put(kernel.symbol(), true);
            }
            for (var method : kernels.keySet()) checkedEffect(method, kernels, visiting, effects, packaged);
            // In a circle the answer above came before all of its methods were known.
            for (boolean more = true; more; ) {
                more = false;
                for (var kernel : kernels.values()) {
                    if (effects.get(kernel.symbol()) || calls.get(kernel.symbol()).stream().noneMatch(callee -> Boolean.TRUE.equals(effects.get(callee)))) continue;
                    effects.put(kernel.symbol(), more = true);
                }
            }
            return effects.entrySet().stream().filter(Map.Entry::getValue).map(Map.Entry::getKey).collect(Collectors.toSet());
        }

        /** The methods that call themselves, and those that call them: a StackOverflowError unwinds through them. */
        private Set<Element> unwinding() {
            var found = recursive();
            for (boolean more = !found.isEmpty(); more; ) {
                more = false;
                for (var entry : calls.entrySet()) if (!found.contains(entry.getKey()) && entry.getValue().stream().anyMatch(found::contains)) more |= found.add(entry.getKey());
            }
            return found;
        }

        /** The methods that call themselves, directly or through others. */
        private Set<Element> recursive() {
            // What calls nothing that is left is in no circle.
            var left = new LinkedHashMap<Element, Set<Element>>();
            calls.forEach((method, callees) -> left.put(method, new HashSet<>(callees)));
            for (boolean changed = true; changed; ) {
                left.values().forEach(callees -> callees.retainAll(left.keySet()));
                changed = left.values().removeIf(Set::isEmpty);
            }
            var found = new java.util.LinkedHashSet<Element>();
            for (var start : left.keySet()) {
                var seen = new HashSet<Element>();
                var next = new java.util.ArrayDeque<Element>(left.get(start));
                while (!next.isEmpty() && !seen.contains(start)) if (seen.add(next.peek())) next.addAll(left.get(next.remove())); else next.remove();
                if (seen.contains(start)) found.add(start);
            }
            return found;
        }

        private boolean checkedEffect(ExecutableElement method, Map<ExecutableElement, Kernel> kernels,
                                         Set<Element> visiting, Map<ExecutableElement, Boolean> effects, boolean packaged) {
            var known = effects.get(method);
            if (known != null) return known;
            // A method that calls itself: whether it may fail is what the others in the circle and it do besides.
            if (!visiting.add(method)) return false;
            var kernel = kernels.get(method);
            boolean checked = kernel.scalar() != null && kernel.scalar().mayFail()
                    || kernel.owned() != null && kernel.owned().mayFail();
            for (var target : calls.get(method)) checked |= packaged && onJvm.contains(target) || checkedEffect(target, kernels, visiting, effects, packaged);
            if (checked && (copiedArrayEntry(kernel, packaged) || kernel.scalar() == null && kernel.owned() == null)) {
                throw kernel.owner().unsupported(kernel.method(), "exceptional scalar calls are not modeled in this array region");
            }
            visiting.remove(method);
            effects.put(method, checked);
            return checked;
        }

        /** Rejects JVM code that calls a native method without a binding. */
        private void requireBoundNativeCalls(Tree jvmCode, Set<ExecutableElement> nativeMethods, Set<ExecutableElement> bound) {
            new com.sun.source.util.TreeScanner<Void, Void>() {
                @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                    check(call);
                    return super.visitMethodInvocation(call, ignored);
                }
                @Override public Void visitMemberReference(com.sun.source.tree.MemberReferenceTree reference, Void ignored) {
                    check(reference);
                    return super.visitMemberReference(reference, ignored);
                }
                private void check(Tree use) {
                    var target = element(use);
                    if (target instanceof ExecutableElement method && nativeMethods.contains(method) && !bound.contains(method)) {
                        throw unsupported(use, "JVM code calls native method " + method.getEnclosingElement().getSimpleName()
                                + "." + method.getSimpleName() + ", which has no JVM binding. Call a public method of the primary"
                                + " native class (of any native class with rjc build and the Gradle plugin), or mark the target @" + JVM);
                    }
                }
            }.scan(jvmCode, null);
        }

        private boolean reference(ExpressionTree expression, Element expected) {
            return expression instanceof IdentifierTree && expected.equals(element(expression));
        }

        private Element element(Tree tree) {
            return trees.getElement(TreePaths.of(unit, tree));
        }

        private UnsupportedJava unsupported(Tree tree, String reason) {
            long start = trees.getSourcePositions().getStartPosition(unit, tree);
            return new UnsupportedJava(unit.getSourceFile().getName() + ":" + unit.getLineMap().getLineNumber(start)
                    + ": " + reason);
        }
    }
}
