package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;
import dev.rjc.runtime.RjcIntVector;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.TypeKind;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

/** Emits Rust source for a deliberately small, checked set of native kernels. */
public final class RustKernelEmitter {
    private static final String VECTOR = "dev.rjc.runtime.RjcIntVector";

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
        return translate(source, false).rust();
    }

    record Binding(String name, String first, String second, int insertionOffset) {}
    record Translation(String rust, String java, String packageName, String className, List<Binding> bindings) {}

    static Translation translate(Path source, boolean packageScalars) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
            try {
                files.setLocationFromPaths(StandardLocation.CLASS_PATH, List.of(Path.of(
                        RjcIntVector.class.getProtectionDomain().getCodeSource().getLocation().toURI())));
            } catch (java.net.URISyntaxException failure) {
                throw new IOException("could not locate the trusted RJC runtime", failure);
            }
            var task = (JavacTask) compiler.getTask(null, files, diagnostics, List.of("-proc:none"), null,
                    files.getJavaFileObjectsFromPaths(List.of(source)));
            var units = new ArrayList<CompilationUnitTree>();
            task.parse().forEach(units::add);
            requireValidJava(diagnostics);
            var unit = units.getFirst();
            if (unit.getTypeDecls().size() != 1 || !(unit.getTypeDecls().getFirst() instanceof ClassTree type)
                    || type.getKind() != Tree.Kind.CLASS || type.getExtendsClause() != null
                    || !type.getImplementsClause().isEmpty() || !type.getTypeParameters().isEmpty()
                    || !type.getModifiers().getAnnotations().isEmpty() || type.getMembers().isEmpty()
                    || type.getMembers().stream().anyMatch(member -> !(member instanceof MethodTree))) {
                throw new IllegalArgumentException(source + ": native kernels require one class containing only supported static methods");
            }
            // javac inserts an implicit constructor during analysis. Retain the authored methods.
            var methods = type.getMembers().stream().map(MethodTree.class::cast).toList();
            task.analyze();
            requireValidJava(diagnostics);
            var emitter = new Lowering(Trees.instance(task), unit, new LinkedHashMap<>());
            var generated = new StringBuilder("// Generated by RJC's experimental Java-to-Rust backend.\n");
            var bindings = new ArrayList<Binding>();
            var names = new HashSet<String>();
            for (var method : methods) {
                if (!names.add(method.getName().toString())) throw emitter.unsupported(method, "overloaded kernel names");
                emitter.calls().put(emitter.element(method), new HashSet<>());
            }
            for (var method : methods) {
                if (packageScalars) emitter.packageScalar(method, bindings);
                long offset = emitter.trees().getSourcePositions().getStartPosition(unit, method);
                generated.append("\n// rjc-origin ").append(source.toAbsolutePath()).append(':')
                        .append(unit.getLineMap().getLineNumber(offset)).append('\n')
                        .append(emitter.method(method));
            }
            emitter.rejectCallCycles();
            String packageName = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
            String className = type.getSimpleName().toString();
            if (packageScalars && (bindings.isEmpty() || !unit.getImports().isEmpty()
                    || !asciiIdentifier(className)
                    || !packageName.isEmpty() && !java.util.Arrays.stream(packageName.split("\\.")).allMatch(RustKernelEmitter::asciiIdentifier))) {
                throw emitter.unsupported(type, "native JAR requires a plain class with an ASCII name and public scalar kernels, without imports");
            }
            return new Translation(generated.toString(), unit.getSourceFile().getCharContent(false).toString(),
                    packageName, className, List.copyOf(bindings));
        }
    }

    private static boolean asciiIdentifier(String name) {
        return name.matches("[A-Za-z_][A-Za-z_0-9]*");
    }

    private static void requireValidJava(DiagnosticCollector<JavaFileObject> diagnostics) {
        for (var diagnostic : diagnostics.getDiagnostics()) {
            if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                String file = diagnostic.getSource() == null ? "<javac>" : diagnostic.getSource().getName();
                throw new IllegalArgumentException(file + ":" + diagnostic.getLineNumber()
                        + ": " + diagnostic.getMessage(Locale.ROOT));
            }
        }
    }

    private record Lowering(Trees trees, CompilationUnitTree unit, Map<Element, Set<Element>> calls) {
        void packageScalar(MethodTree method, List<Binding> bindings) {
            if (!(element(method) instanceof ExecutableElement symbol) || symbol.getParameters().size() != 2
                    || symbol.getParameters().stream().anyMatch(parameter -> parameter.asType().getKind() != TypeKind.INT)
                    || method.getBody() == null || method.getBody().getStatements().size() != 1
                    || !(method.getBody().getStatements().getFirst() instanceof ReturnTree)) {
                throw unsupported(method, "native JAR supports only two-int scalar methods");
            }
            if (symbol.getModifiers().contains(Modifier.PUBLIC)) {
                var first = symbol.getParameters().get(0).getSimpleName().toString();
                var second = symbol.getParameters().get(1).getSimpleName().toString();
                if (!asciiIdentifier(first) || !asciiIdentifier(second)
                        || first.startsWith("__RjcNative_") || second.startsWith("__RjcNative_")) {
                    throw unsupported(method, "native-JAR parameter names must be ASCII and outside the generated binding namespace");
                }
                int offset = Math.toIntExact(trees.getSourcePositions().getStartPosition(unit, method.getBody()));
                bindings.add(new Binding(method.getName().toString(), first, second, offset + 1));
            }
        }

        String method(MethodTree method) {
            if (!(element(method) instanceof ExecutableElement symbol)
                    || symbol.getReturnType().getKind() != TypeKind.INT
                    || !symbol.getModifiers().contains(Modifier.STATIC)
                    || !Set.of(Modifier.PUBLIC, Modifier.PRIVATE, Modifier.STATIC, Modifier.FINAL).containsAll(symbol.getModifiers())
                    || !method.getModifiers().getAnnotations().isEmpty() || !method.getTypeParameters().isEmpty()
                    || !method.getThrows().isEmpty() || method.getBody() == null || symbol.isVarArgs()
                    || !asciiIdentifier(method.getName().toString())) {
                throw unsupported(method, "expected a static int kernel with a supported signature");
            }
            String rustName = "rjc_" + method.getName();
            var parameters = symbol.getParameters();
            if (parameters.size() == 1 && parameters.getFirst().asType() instanceof ArrayType array
                    && array.getComponentType().getKind() == TypeKind.INT) {
                return sum(method, parameters.getFirst(), rustName);
            }
            if (parameters.size() != 2 || parameters.stream().anyMatch(parameter -> parameter.asType().getKind() != TypeKind.INT)
                    || method.getBody().getStatements().size() != 1) {
                throw unsupported(method, "expected an int-array sum or a supported two-int kernel");
            }
            Tree body = method.getBody().getStatements().getFirst();
            if (body instanceof TryTree resources) return vector(resources, parameters, rustName);
            if (!(body instanceof ReturnTree ret)) throw unsupported(body, "expected a scalar return or a local vector");
            String visibility = symbol.getModifiers().contains(Modifier.PUBLIC) ? "#[no_mangle]\npub extern \"C\" " : "";
            return visibility + "fn " + rustName + "(arg0: i32, arg1: i32) -> i32 {\n    "
                    + scalar(ret.getExpression(), parameters, calls.get(symbol)) + "\n}\n";
        }

        private String vector(TryTree scope, List<? extends Element> parameters, String rustName) {
            if (scope.getResources().size() != 1 || !scope.getCatches().isEmpty() || scope.getFinallyBlock() != null
                    || !(scope.getResources().getFirst() instanceof VariableTree vector)
                    || !(vector.getInitializer() instanceof com.sun.source.tree.NewClassTree creation)
                    || !creation.getArguments().isEmpty() || creation.getClassBody() != null
                    || !element(vector).asType().toString().equals(VECTOR)
                    || !(element(creation) instanceof ExecutableElement constructor)
                    || !constructor.getEnclosingElement().toString().equals(VECTOR)) {
                throw unsupported(scope, "expected one newly constructed local RjcIntVector resource");
            }
            var statements = scope.getBlock().getStatements();
            int pushes = statements.size() - 1;
            var code = new StringBuilder();
            for (int i = 0; i < pushes; i++) {
                if (!(statements.get(i) instanceof ExpressionStatementTree statement)
                        || !vectorCall(statement.getExpression(), element(vector), "push")
                        || !(statement.getExpression() instanceof MethodInvocationTree call)) {
                    throw unsupported(statements.get(i), "expected a push on the local vector");
                }
                var argument = call.getArguments().getFirst();
                if (!(argument instanceof LiteralTree literal && literal.getValue() instanceof Integer)
                        && parameters.stream().noneMatch(parameter -> reference(argument, parameter))) {
                    throw unsupported(argument, "expected an int parameter or literal");
                }
                code.append("    values.push(").append(scalar(argument, parameters, Set.of())).append(");\n");
            }
            if (pushes < 1 || !(statements.getLast() instanceof ReturnTree result)
                    || !vectorCall(result.getExpression(), element(vector), "get")
                    || !(result.getExpression() instanceof MethodInvocationTree get)
                    || !(get.getArguments().getFirst() instanceof LiteralTree literal)
                    || !(literal.getValue() instanceof Integer index) || index < 0 || index >= pushes) {
                throw unsupported(scope, "expected a final vector get with a proven in-bounds literal index");
            }
            return """
                    #[no_mangle]
                    pub extern "C" fn __%s_vec(arg0: i32, arg1: i32) -> i64 {
                        const RESOURCE_FAILURE: i64 = 1_i64 << 32;
                        let mut values = Vec::<i32>::new();
                        if values.try_reserve_exact(%d).is_err() {
                            return RESOURCE_FAILURE;
                        }
                    %s    values.get(%d).copied().map_or(RESOURCE_FAILURE, i64::from)
                    }
                    """.formatted(rustName, pushes, code, index);
        }

        private boolean vectorCall(ExpressionTree expression, Element owner, String name) {
            return expression instanceof MethodInvocationTree call && call.getArguments().size() == 1
                    && call.getMethodSelect() instanceof MemberSelectTree select && reference(select.getExpression(), owner)
                    && element(call) instanceof ExecutableElement target && !target.getModifiers().contains(Modifier.STATIC)
                    && target.getEnclosingElement().toString().equals(VECTOR)
                    && target.getSimpleName().contentEquals(name);
        }

        private String sum(MethodTree method, Element input, String rustName) {
            var statements = method.getBody().getStatements();
            if (statements.size() != 3 || !(statements.get(0) instanceof VariableTree accumulator)
                    || !(accumulator.getInitializer() instanceof LiteralTree zero) || !Integer.valueOf(0).equals(zero.getValue())
                    || element(accumulator).asType().getKind() != TypeKind.INT
                    || !(statements.get(1) instanceof EnhancedForLoopTree loop)
                    || !reference(loop.getExpression(), input)
                    || element(loop.getVariable()).asType().getKind() != TypeKind.INT
                    || !(statements.get(2) instanceof ReturnTree result) || !reference(result.getExpression(), element(accumulator))) {
                throw unsupported(method, "expected zero-initialized sum over the int[] parameter");
            }
            Tree body = loop.getStatement();
            if (body instanceof BlockTree block && block.getStatements().size() == 1) body = block.getStatements().getFirst();
            if (!(body instanceof ExpressionStatementTree statement)
                    || !(statement.getExpression() instanceof CompoundAssignmentTree addition)
                    || addition.getKind() != Tree.Kind.PLUS_ASSIGNMENT
                    || !reference(addition.getVariable(), element(accumulator))
                    || !reference(addition.getExpression(), element(loop.getVariable()))) {
                throw unsupported(loop, "expected accumulator += element");
            }
            return "#[inline(never)]\npub fn " + rustName + "(values: &[i32]) -> i32 {\n"
                    + "    let mut sum = 0_i32;\n"
                    + "    for &value in values {\n        sum = sum.wrapping_add(value);\n    }\n"
                    + "    sum\n}\n" + sliceBridge(rustName);
        }

        private String sliceBridge(String rustName) {
            return """

                    // Safety: the caller owns one initialized, read-only-for-this-call allocation
                    // containing len native-endian i32s. It keeps that allocation live until return.
                    #[no_mangle]
                    pub unsafe extern "C" fn __%s_slice(data: *const i32, len: i32) -> i64 {
                        const INVALID: i64 = 1_i64 << 32;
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
                    """.formatted(rustName, rustName, rustName);
        }

        private String scalar(ExpressionTree expression, List<? extends Element> parameters, Set<Element> callees) {
            if (expression instanceof ParenthesizedTree grouped) return scalar(grouped.getExpression(), parameters, callees);
            if (reference(expression, parameters.get(0))) return "arg0";
            if (reference(expression, parameters.get(1))) return "arg1";
            if (expression instanceof LiteralTree literal && literal.getValue() instanceof Integer value) {
                return value < 0 ? "(" + value + "_i32)" : value + "_i32";
            }
            if (expression instanceof BinaryTree binary && trees.getTypeMirror(TreePath.getPath(unit, binary)).getKind() == TypeKind.INT) {
                String operation = switch (binary.getKind()) {
                    case PLUS -> "wrapping_add";
                    case MINUS -> "wrapping_sub";
                    case MULTIPLY -> "wrapping_mul";
                    default -> throw unsupported(binary, "only int addition, subtraction and multiplication");
                };
                return scalar(binary.getLeftOperand(), parameters, callees) + "." + operation
                        + "(" + scalar(binary.getRightOperand(), parameters, callees) + ")";
            }
            if (expression instanceof MethodInvocationTree call && element(call) instanceof ExecutableElement target
                    && calls.containsKey(target) && call.getArguments().size() == 2
                    && trees.getTree(target) instanceof MethodTree declaration && declaration.getBody() != null
                    && declaration.getBody().getStatements().size() == 1
                    && declaration.getBody().getStatements().getFirst() instanceof ReturnTree
                    && (call.getMethodSelect() instanceof IdentifierTree
                        || call.getMethodSelect() instanceof MemberSelectTree select
                            && element(select.getExpression()) instanceof TypeElement)) {
                callees.add(target);
                return "rjc_" + target.getSimpleName() + "(" + scalar(call.getArguments().get(0), parameters, callees)
                        + ", " + scalar(call.getArguments().get(1), parameters, callees) + ")";
            }
            throw unsupported(expression, "unsupported int expression");
        }

        private void rejectCallCycles() {
            var visiting = new HashSet<Element>();
            var visited = new HashSet<Element>();
            for (Element method : calls.keySet()) visit(method, visiting, visited);
        }

        private void visit(Element method, Set<Element> visiting, Set<Element> visited) {
            if (visited.contains(method)) return;
            if (!visiting.add(method)) throw unsupported(trees.getTree(method), "recursive native calls are not supported");
            for (Element target : calls.get(method)) visit(target, visiting, visited);
            visiting.remove(method);
            visited.add(method);
        }

        private boolean reference(ExpressionTree expression, Element expected) {
            return expression instanceof IdentifierTree && expected.equals(element(expression));
        }

        private Element element(Tree tree) {
            return trees.getElement(TreePath.getPath(unit, tree));
        }

        private IllegalArgumentException unsupported(Tree tree, String reason) {
            long start = trees.getSourcePositions().getStartPosition(unit, tree);
            return new IllegalArgumentException(unit.getSourceFile().getName() + ":" + unit.getLineMap().getLineNumber(start)
                    + ": " + reason);
        }
    }
}
