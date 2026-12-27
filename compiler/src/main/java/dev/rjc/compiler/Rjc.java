package dev.rjc.compiler;

import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import dev.rjc.compiler.frontend.JavaOwnershipControlFlow;
import dev.rjc.compiler.frontend.JavaSourceAudit;
import dev.rjc.compiler.frontend.ResultUseCheck;
import dev.rjc.compiler.frontend.RuntimeOwnershipContracts;
import dev.rjc.compiler.frontend.StrictSourcePolicy;
import dev.rjc.compiler.ir.OwnershipAnalysis;
import dev.rjc.compiler.jvm.IntArrayScalarReplacement;
import dev.rjc.compiler.jvm.IntResultScalarReplacement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.type.TypeKind;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

/** Command line entry point for the javac-backed Java compilation path. */
public final class Rjc {
    private Rjc() {}

    public enum CoverageState { VERIFIED, REJECTED, UNKNOWN }
    private record Verification(CoverageState state, List<String> diagnostics) {}

    public static void main(String[] args) { System.exit(run(args, System.out, System.err)); }

    static int run(String[] args, java.io.PrintStream out, java.io.PrintStream err) {
        if (args.length != 0 && args[0].equals("run")) {
            return dev.rjc.compiler.nativebridge.RunCommand.run(List.of(args).subList(1, args.length), out, err);
        }
        if (args.length != 0 && args[0].equals("build")) {
            return dev.rjc.compiler.nativebridge.BuildCommand.run(List.of(args).subList(1, args.length), out, err);
        }
        if (args.length != 0 && args[0].equals("sources")) {
            return dev.rjc.compiler.nativebridge.BuildCommand.sources(List.of(args).subList(1, args.length), err);
        }
        if (args.length != 0 && args[0].equals("install-rust")) {
            return dev.rjc.compiler.nativebridge.RunCommand.installRust(List.of(args).subList(1, args.length), out, err);
        }
        if (args.length == 0 || !List.of("audit", "check", "compile").contains(args[0])) {
            return usage(err);
        }
        String command = args[0], policy = "compatibility", memory = "managed", optimization = "off", classpath = null, target = null;
        boolean safetySelected = false;
        String resultUse = null;
        Path output = null;
        var sources = new ArrayList<Path>();
        for (int i = 1; i < args.length; i++) {
            switch (args[i]) {
                case "--policy", "--safety" -> {
                    if (safetySelected || ++i == args.length) return usage(err);
                    safetySelected = true;
                    policy = args[i];
                }
                case "--memory" -> { if (++i == args.length) return usage(err); memory = args[i]; }
                case "--result-use" -> { if (resultUse != null || ++i == args.length) return usage(err); resultUse = args[i]; }
                case "--optimization" -> { if (++i == args.length) return usage(err); optimization = args[i]; }
                case "--classpath" -> { if (++i == args.length) return usage(err); classpath = args[i]; }
                case "--target" -> { if (++i == args.length) return usage(err); target = args[i]; }
                case "--out" -> { if (++i == args.length) return usage(err); output = Path.of(args[i]); }
                default -> {
                    if (args[i].startsWith("-")) return usage(err);
                    sources.add(Path.of(args[i]));
                }
            }
        }
        if (sources.isEmpty() || !(policy.equals("strict") || policy.equals("auto") || policy.equals("compatibility") || policy.equals("compat"))) return usage(err);
        if (!(memory.equals("managed") || memory.equals("deterministic"))) return usage(err);
        if (resultUse != null && !List.of("off", "require").contains(resultUse)) return usage(err);
        boolean checkResults = "require".equals(resultUse);
        if (checkResults && command.equals("audit")) {
            err.println("--result-use require applies to check and compile");
            return 2;
        }
        boolean scalarizeArrays = optimization.equals("scalar-replace-int-arrays");
        boolean scalarizeResults = optimization.equals("scalar-replace-int-results");
        boolean optimize = scalarizeArrays || scalarizeResults;
        if (!optimization.equals("off") && !optimize) {
            err.println("optimization policy '" + optimization + "' is not implemented yet");
            return 2;
        }
        if (optimize && !command.equals("compile")) {
            err.println(optimization + " requires compile");
            return 2;
        }
        if (command.equals("compile") && output == null) { err.println("compile requires --out <directory>"); return 2; }
        if (!command.equals("compile") && output != null) { err.println("--out is only valid for compile"); return 2; }
        try {
            for (Path source : sources) if (!Files.isRegularFile(source)) throw new IllegalArgumentException("source file does not exist: " + source);
            if (memory.equals("deterministic")) {
                var inventory = JavaSourceAudit.scan(sources, classpath == null ? null : pathList(classpath), null, target);
                if (!inventory.errors().isEmpty()) {
                    inventory.errors().forEach(err::println);
                    return 1;
                }
                if (!inventory.allocations().isEmpty() || !inventory.effects().isEmpty()) {
                    inventory.allocations().forEach(site -> err.printf("%s:%d: deterministic memory requirement unresolved: allocation %s%n", site.file(), site.line(), site.syntax()));
                    inventory.effects().forEach(effect -> err.printf("%s:%d: deterministic memory requirement unresolved: effect %s (%s)%n", effect.file(), effect.line(), effect.syntax(), effect.reason()));
                    return 1;
                }
            }
            List<StrictSourcePolicy.Origin> strictOrigins = List.of();
            if (policy.equals("auto") || policy.equals("compatibility") || policy.equals("compat")) {
                strictOrigins = StrictSourcePolicy.findOrigins(sources, trustedRuntimeClasspath(pathList(classpath)), target);
            }
            if ((policy.equals("compatibility") || policy.equals("compat")) && !strictOrigins.isEmpty())
                throw new IllegalArgumentException("compatibility policy cannot weaken @RjcStrict from "
                        + String.join(", ", strictOrigins.stream().map(StrictSourcePolicy.Origin::describe).toList()));
            boolean strict = policy.equals("strict") || policy.equals("auto") && !strictOrigins.isEmpty();
            boolean requireVerifiedSubset = strict || memory.equals("deterministic");
            String compilerClasspath = classpath;
            if (requireVerifiedSubset) {
                if (sources.size() != 1) throw new IllegalArgumentException("strict subset accepts one compilation unit per invocation");
                List<Path> trustedClasspath = trustedRuntimeClasspath(pathList(classpath));
                compilerClasspath = trustedClasspath.stream().map(Path::toString).collect(java.util.stream.Collectors.joining(java.io.File.pathSeparator));
                Verification verification = verifyStrict(sources.getFirst(), trustedClasspath, target);
                if (verification.state() != CoverageState.VERIFIED) {
                    if (command.equals("audit")) out.println("coverage: " + verification.state());
                    verification.diagnostics().forEach(err::println);
                    return 1;
                }
            }
            if (command.equals("audit")) {
                if (strict) { out.println("coverage: VERIFIED subset: " + sources); return 0; }
                var audit = JavaSourceAudit.scan(sources, classpath == null ? null : pathList(classpath), null, target);
                audit.errors().forEach(err::println);
                audit.allocations().forEach(site -> out.printf("%s:%d: allocation unresolved: %s (%s)%n", site.file(), site.line(), site.syntax(), site.classification()));
                audit.effects().forEach(effect -> out.printf("%s:%d: effect unresolved: %s (%s)%n", effect.file(), effect.line(), effect.syntax(), effect.reason()));
                return audit.errors().isEmpty() ? 0 : 1;
            }
            Path parent = output == null ? Path.of(System.getProperty("java.io.tmpdir")) : output.toAbsolutePath().getParent();
            if (parent == null) throw new IllegalArgumentException("output directory must have a parent");
            Files.createDirectories(parent);
            if (output != null && Files.exists(output)) {
                try (var files = Files.list(output)) {
                    if (files.findAny().isPresent()) throw new IllegalArgumentException("output directory must be empty; refusing to mix or leave stale class files: " + output);
                }
            }
            Path staging = Files.createTempDirectory(parent, ".rjc-staging-");
            Path classes = Files.createDirectory(staging.resolve("classes"));
            try {
                boolean success = compileWithJavac(sources, classes, compilerClasspath, target,
                        requireVerifiedSubset || optimize || checkResults, checkResults, scalarizeResults, err);
                if (!success) return 1;
                if (command.equals("check")) {
                    out.println("Java compilation succeeded (class output discarded)");
                    return 0;
                }
                var replacements = scalarizeArrays ? IntArrayScalarReplacement.apply(classes)
                        : scalarizeResults ? IntResultScalarReplacement.apply(classes) : List.<String>of();
                if (Files.exists(output)) Files.delete(output); // It was confirmed empty before compilation.
                try { Files.move(classes, output.toAbsolutePath(), StandardCopyOption.ATOMIC_MOVE); }
                catch (java.nio.file.AtomicMoveNotSupportedException ignored) { Files.move(classes, output.toAbsolutePath()); }
                if (optimize) {
                    replacements.forEach(out::println);
                    out.println((scalarizeArrays ? "Scalar-replaced int[] allocations: " : "Scalar-replaced Result.Ok allocations: ")
                            + replacements.size());
                }
                out.println("Wrote class files to " + output.toAbsolutePath());
                return 0;
            } finally { deleteTree(staging); }
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            err.println("rjc: " + e.getMessage());
            return 1;
        }
    }

    private static int usage(java.io.PrintStream err) {
        err.println("Usage: rjc <audit|check|compile> <source.java> [--safety compatibility|strict|auto] [--memory managed|deterministic] [--result-use off|require] [--optimization off|scalar-replace-int-arrays|scalar-replace-int-results] [--classpath paths] [--target N] [--out directory]");
        err.println("       rjc run App.java physics.rs [-- arguments]   (rjc run alone tells more)\n       rjc build --out native.jar src/main/rjc   (rjc build alone tells more)\n       rjc sources --out folder src/main/rjc   (the Java classes of the Rust files, for an IDE)");
        return 2;
    }

    private static List<Path> pathList(String classpath) {
        if (classpath == null || classpath.isBlank()) return List.of();
        String[] entries = classpath.split(java.util.regex.Pattern.quote(java.io.File.pathSeparator), -1);
        if (java.util.Arrays.stream(entries).anyMatch(String::isEmpty)) throw new IllegalArgumentException("classpath entries must not be empty");
        return java.util.Arrays.stream(entries).map(Path::of).toList();
    }

    private static List<Path> trustedRuntimeClasspath(List<Path> requested) {
        var result = new ArrayList<Path>();
        try {
            Path trusted = Path.of(dev.rjc.runtime.RjcOwnedBuffer.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toAbsolutePath().normalize();
            result.add(trusted);
            for (Path entry : requested) {
                Path normalized = entry.toAbsolutePath().normalize();
                if (!normalized.equals(trusted)) result.add(entry);
            }
            return List.copyOf(result);
        } catch (java.net.URISyntaxException | NullPointerException e) {
            throw new IllegalStateException("compiler runtime implementation location is unavailable", e);
        }
    }

    private static Verification verifyStrict(Path source, List<Path> classpath, String target) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) return new Verification(CoverageState.REJECTED, List.of("a JDK is required (javac not available)"));
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, null, null)) {
            if (!classpath.isEmpty()) files.setLocationFromPaths(StandardLocation.CLASS_PATH, classpath);
            List<String> options = target == null ? List.of("-proc:none") : List.of("-proc:none", "--release", target);
            var task = (JavacTask) compiler.getTask(null, files, diagnostics, options, null,
                    files.getJavaFileObjectsFromPaths(List.of(source)));
            var units = new ArrayList<CompilationUnitTree>();
            task.parse().forEach(units::add);
            task.analyze();
            var errors = javacErrors(diagnostics);
            if (!errors.isEmpty()) return new Verification(CoverageState.REJECTED, errors);
            if (units.size() != 1) return new Verification(CoverageState.REJECTED, List.of("strict subset requires exactly one compilation unit"));
            Trees trees = Trees.instance(task);
            var contracts = RuntimeOwnershipContracts.resolve(task.getElements(), trees, files);
            var validator = new StrictSubsetValidator(trees, units.getFirst(), contracts);
            validator.validate();
            if (!validator.errors.isEmpty()) return new Verification(validator.state, List.copyOf(validator.errors));
        }
        var lowered = JavaOwnershipControlFlow.lowerVerifiedSubset(source, "main", classpath, target);
        if (!lowered.errors().isEmpty()) return new Verification(CoverageState.REJECTED, lowered.errors());
        var findings = OwnershipAnalysis.analyzeComplete(lowered.blocks());
        if (findings.isEmpty()) return new Verification(CoverageState.VERIFIED, List.of());
        CoverageState state = findings.stream().anyMatch(d -> d.message().startsWith("unresolved effect:"))
                ? CoverageState.UNKNOWN : CoverageState.REJECTED;
        return new Verification(state, findings.stream().map(d -> source + ":" + d.line() + ": " + d.message()).toList());
    }

    private static List<String> javacErrors(DiagnosticCollector<JavaFileObject> diagnostics) {
        return diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                .map(d -> d.getSource() + ":" + d.getLineNumber() + ":" + d.getColumnNumber() + ": " + d.getMessage(Locale.ROOT)).toList();
    }

    private static boolean compileWithJavac(List<Path> sources, Path output, String classpath, String target, boolean disableProcessors,
                                             boolean checkResults, boolean scalarizeResults, java.io.PrintStream err) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required (javac not available)");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, null, null)) {
            var options = new ArrayList<String>(List.of("-d", output.toString()));
            if (classpath != null) { options.add("-classpath"); options.add(classpath); }
            if (target != null) { options.add("--release"); options.add(target); }
            if (disableProcessors) options.add("-proc:none");
            var task = (JavacTask) compiler.getTask(null, files, diagnostics, options, null,
                    files.getJavaFileObjectsFromPaths(sources));
            if (scalarizeResults && !IntResultScalarReplacement.matchesRuntime(files)) {
                err.println("scalar-replace-int-results requires the matching RJC runtime Result and Result.Ok on the source classpath");
                return false;
            }
            boolean ok;
            if (checkResults) {
                var units = new ArrayList<CompilationUnitTree>();
                task.parse().forEach(units::add);
                task.analyze();
                if (javacErrors(diagnostics).isEmpty()) ResultUseCheck.check(task, units);
                if (javacErrors(diagnostics).isEmpty()) task.generate();
                ok = javacErrors(diagnostics).isEmpty();
            } else {
                ok = Boolean.TRUE.equals(task.call());
            }
            javacErrors(diagnostics).forEach(err::println);
            return ok;
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    /** Source-unit whitelist. Anything outside the accounted class shape fails closed. */
    private static final class StrictSubsetValidator extends TreePathScanner<Void, Void> {
        private final Trees trees;
        private final CompilationUnitTree unit;
        private final List<String> errors = new ArrayList<>();
        private ClassTree program;
        private MethodTree main;
        private CoverageState state = CoverageState.VERIFIED;

        private final RuntimeOwnershipContracts contracts;

        StrictSubsetValidator(Trees trees, CompilationUnitTree unit, RuntimeOwnershipContracts contracts) {
            this.trees = trees;
            this.unit = unit;
            this.contracts = contracts;
        }
        void validate() {
            if (unit.getPackageAnnotations().stream().anyMatch(annotation -> !strictPolicyAnnotation(annotation)))
                errors.add(unit.getSourceFile() + ": package annotations are outside the strict subset");
            if (unit.getPackageName() != null && (unit.getPackageName() + ".").startsWith("dev.rjc.runtime."))
                error(program == null ? unit.getPackageName() : program, "strict source cannot declare classes inside the trusted runtime package");
            for (Tree declaration : unit.getTypeDecls()) {
                if (!(declaration instanceof ClassTree type) || program != null) { error(declaration, "strict subset permits one top-level class"); continue; }
                program = type;
            }
            if (program == null) { errors.add(unit.getSourceFile() + ": strict subset requires a top-level class"); return; }
            if (program.getModifiers().getAnnotations().stream().anyMatch(annotation -> !strictPolicyAnnotation(annotation)) || !program.getTypeParameters().isEmpty()
                    || program.getExtendsClause() != null || !program.getImplementsClause().isEmpty()) error(program, "class annotations, generics and inheritance are outside the strict subset");
            for (Tree member : program.getMembers()) {
                if (!(member instanceof MethodTree method)) { error(member, "fields, initializers, constructors and nested types are outside the strict subset"); continue; }
                if (harmlessDefaultConstructor(method)) continue;
                if (main != null || !method.getName().contentEquals("main")) { error(method, "strict subset permits only one main method (found " + method.getName() + ")"); continue; }
                main = method;
            }
            if (main == null || main.getBody() == null) { error(program, "strict subset requires a main method body"); return; }
            Element symbol = trees.getElement(TreePaths.of(unit, main));
            var allowedModifiers = java.util.Set.of(javax.lang.model.element.Modifier.PUBLIC,
                    javax.lang.model.element.Modifier.STATIC);
            boolean validSignature = symbol instanceof ExecutableElement method
                    && method.getModifiers().containsAll(allowedModifiers)
                    && allowedModifiers.containsAll(method.getModifiers())
                    && method.getReturnType().getKind() == TypeKind.VOID && method.getParameters().size() == 1
                    && method.getParameters().getFirst().asType().toString().equals("java.lang.String[]")
                    && method.getThrownTypes().isEmpty() && main.getTypeParameters().isEmpty();
            if (!validSignature) error(main, "main must be static void main(String[]) without a throws clause");
            if (main.getModifiers().getAnnotations().stream().anyMatch(annotation -> !strictPolicyAnnotation(annotation))
                    || main.getParameters().stream().anyMatch(parameter -> !parameter.getModifiers().getAnnotations().isEmpty()))
                error(main, "method and parameter annotations are outside the strict subset");
            scan(new TreePath(TreePaths.of(unit, main), main.getBody()), null);
        }
        private boolean strictPolicyAnnotation(AnnotationTree annotation) {
            TreePath typePath = TreePaths.of(unit, annotation.getAnnotationType());
            Element type = typePath == null ? null : trees.getElement(typePath);
            return type != null && type.toString().equals("dev.rjc.runtime.RjcStrict");
        }
        private void error(Tree tree, String message) {
            error(tree, message, CoverageState.REJECTED);
        }
        private void error(Tree tree, String message, CoverageState status) {
            if (status == CoverageState.UNKNOWN || state == CoverageState.VERIFIED) state = status;
            long position = trees.getSourcePositions().getStartPosition(unit, tree);
            long line = position < 0 ? 0 : unit.getLineMap().getLineNumber(position);
            errors.add(status + " " + unit.getSourceFile() + ":" + line + ": " + message);
        }
        private Element element(Tree tree) { var path = TreePaths.of(unit, tree); return path == null ? null : trees.getElement(path); }
        private boolean harmlessDefaultConstructor(MethodTree method) {
            if (!method.getName().contentEquals("<init>") || !method.getParameters().isEmpty()
                    || method.getBody() == null || !method.getModifiers().getAnnotations().isEmpty()
                    || !method.getThrows().isEmpty()) return false;
            var statements = method.getBody().getStatements();
            if (statements.isEmpty()) return true;
            if (statements.size() != 1 || !(statements.getFirst() instanceof ExpressionStatementTree statement)
                    || !(statement.getExpression() instanceof MethodInvocationTree call)
                    || !(call.getMethodSelect() instanceof IdentifierTree select) || !select.getName().contentEquals("super")
                    || !call.getArguments().isEmpty()) return false;
            Element constructor = element(call);
            return constructor instanceof ExecutableElement e && e.getEnclosingElement().toString().equals("java.lang.Object");
        }
        private boolean primitive(ExpressionTree expression) {
            if (expression instanceof LiteralTree literal) return literal.getValue() instanceof Number || literal.getValue() instanceof Boolean || literal.getValue() instanceof Character;
            if (expression instanceof IdentifierTree) { Element e = element(expression); return e != null && e.getKind() == ElementKind.LOCAL_VARIABLE && e.asType().getKind().isPrimitive(); }
            if (expression instanceof ParenthesizedTree p) return primitive(p.getExpression());
            if (expression instanceof UnaryTree u) return primitive(u.getExpression()) && u.getExpression() != null;
            if (expression instanceof BinaryTree b) return primitive(b.getLeftOperand()) && primitive(b.getRightOperand());
            return false;
        }
        private String type(Tree tree) {
            var path = TreePaths.of(unit, tree); var mirror = path == null ? null : trees.getTypeMirror(path);
            return mirror == null ? "" : mirror.toString();
        }
        @Override public Void visitVariable(VariableTree node, Void unused) {
            Element e = element(node);
            String t = e == null ? "" : e.asType().toString();
            if (e != null && e.getKind() != ElementKind.PARAMETER && e.getKind() != ElementKind.EXCEPTION_PARAMETER
                    && !e.asType().getKind().isPrimitive() && !t.equals("dev.rjc.runtime.RjcOwnedBuffer")
                    && !t.equals("dev.rjc.runtime.RjcOwnedBuffer.View")) error(node, "local type is outside the strict subset: " + t);
            if (node.getInitializer() != null && e != null && e.asType().getKind().isPrimitive() && !primitive(node.getInitializer())
                    && !(node.getInitializer() instanceof MethodInvocationTree call && (isRuntimeRead(call) || isConsumingRead(call))))
                error(node.getInitializer(), "primitive initializer is not a supported primitive expression or verified buffer read");
            return super.visitVariable(node, unused);
        }
        private boolean isRuntimeRead(MethodInvocationTree call) {
            return call.getMethodSelect() instanceof MemberSelectTree select &&
                    ((method(call, "dev.rjc.runtime.RjcOwnedBuffer", "readInt") && type(select.getExpression()).equals("dev.rjc.runtime.RjcOwnedBuffer"))
                     || (method(call, "dev.rjc.runtime.RjcOwnedBuffer.View", "readInt") && type(select.getExpression()).equals("dev.rjc.runtime.RjcOwnedBuffer.View")));
        }
        private boolean isConsumingRead(MethodInvocationTree call) {
            return contracts.consumedBuffer(call, this::element) != null;
        }
        private boolean method(MethodInvocationTree call, String owner, String name) {
            Element e = element(call);
            return e instanceof ExecutableElement m && m.getSimpleName().contentEquals(name) && m.getEnclosingElement().toString().equals(owner);
        }
        @Override public Void visitMethodInvocation(MethodInvocationTree node, Void unused) {
            Element e = element(node);
            boolean allowed = isConsumingRead(node);
            if (e instanceof ExecutableElement m && m.getEnclosingElement().toString().equals("dev.rjc.runtime.RjcConsole")
                    && m.getSimpleName().contentEquals("printInt") && m.getModifiers().contains(javax.lang.model.element.Modifier.STATIC)
                    && node.getArguments().size() == 1 && (primitive(node.getArguments().getFirst())
                    || node.getArguments().getFirst() instanceof MethodInvocationTree read && isRuntimeRead(read))) allowed = true;
            if (node.getMethodSelect() instanceof MemberSelectTree select && e instanceof ExecutableElement m) {
                String owner = m.getEnclosingElement().toString(), name = m.getSimpleName().toString(), receiver = type(select.getExpression());
                if (owner.equals("dev.rjc.runtime.RjcOwnedBuffer") && receiver.equals(owner)
                        && List.of("readInt", "writeInt", "move", "borrow", "close").contains(name)
                        && node.getArguments().stream().allMatch(this::primitive)) allowed = true;
                if (owner.equals("dev.rjc.runtime.RjcOwnedBuffer.View") && receiver.equals(owner)
                        && List.of("readInt", "writeInt", "borrow", "close").contains(name)
                        && node.getArguments().stream().allMatch(this::primitive)) allowed = true;
            }
            if (!allowed) error(node, "call has no verified strict-subset contract: " + (e == null ? node : e), CoverageState.UNKNOWN);
            return super.visitMethodInvocation(node, unused);
        }
        @Override public Void visitNewClass(NewClassTree node, Void unused) {
            Element e = element(node);
            if (!(e instanceof ExecutableElement constructor) || !constructor.getEnclosingElement().toString().equals("dev.rjc.runtime.RjcOwnedBuffer")
                    || !node.getArguments().stream().allMatch(this::primitive) || node.getClassBody() != null)
                error(node, "only RjcOwnedBuffer construction with primitive arguments is in the strict subset");
            return super.visitNewClass(node, unused);
        }
        @Override public Void visitMemberSelect(MemberSelectTree node, Void unused) {
            Element e = element(node);
            if (e != null && e.getKind() == ElementKind.FIELD) error(node, "field access is outside the strict subset");
            return super.visitMemberSelect(node, unused);
        }
        @Override public Void visitAnnotation(AnnotationTree node, Void unused) { error(node, "annotations are outside the strict subset"); return super.visitAnnotation(node, unused); }
        @Override public Void visitLambdaExpression(LambdaExpressionTree node, Void unused) { error(node, "lambdas are outside the strict subset"); return null; }
        @Override public Void visitMemberReference(MemberReferenceTree node, Void unused) { error(node, "method references are outside the strict subset"); return null; }
    }
}
