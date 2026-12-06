package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.ArrayAccessTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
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
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TryTree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;
import dev.rjc.runtime.RjcIntVector;
import dev.rjc.runtime.NativeSignature;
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

    record Binding(String name, NativeSignature signature, List<String> arguments, int insertionOffset) {}
    record Translation(String rust, String java, String packageName, String className, List<Binding> bindings) {}

    static Translation translate(Path source, boolean packaged) throws IOException {
        return translate(source, packaged, List.of());
    }

    static Translation translate(Path source, boolean packaged, List<Path> helpers) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            try {
                files.setLocationFromPaths(StandardLocation.CLASS_PATH, List.of(Path.of(
                        RjcIntVector.class.getProtectionDomain().getCodeSource().getLocation().toURI())));
            } catch (java.net.URISyntaxException failure) {
                throw new IOException("could not locate the trusted RJC runtime", failure);
            }
            var sources = new ArrayList<>(List.of(source.toAbsolutePath().normalize()));
            helpers.stream().map(path -> path.toAbsolutePath().normalize()).forEach(sources::add);
            if (new HashSet<>(sources).size() != sources.size()) {
                throw new IllegalArgumentException("duplicate native source");
            }
            var task = (JavacTask) compiler.getTask(null, files, diagnostics, List.of("--release", "22", "-proc:none"), null,
                    files.getJavaFileObjectsFromPaths(sources));
            var units = new ArrayList<CompilationUnitTree>();
            task.parse().forEach(units::add);
            requireValidJava(diagnostics);
            // javac inserts an implicit constructor during analysis. Retain the authored methods.
            var types = units.stream().map(RustKernelEmitter::kernelClass).toList();
            var methods = types.stream().map(type -> type.getMembers().stream().map(MethodTree.class::cast).toList()).toList();
            task.analyze();
            requireValidJava(diagnostics);
            var unit = units.getFirst();
            var emitter = new Lowering(Trees.instance(task), unit, new LinkedHashMap<>(), new LinkedHashMap<>());
            var generated = new StringBuilder("// Generated by RJC's experimental Java-to-Rust backend.\n");
            var bindings = new ArrayList<Binding>();
            var names = new HashSet<String>();
            var pending = new ArrayList<ExecutableElement>();
            for (var method : methods.getFirst()) {
                if (!names.add(method.getName().toString())) throw emitter.unsupported(method, "overloaded kernel names");
                var symbol = (ExecutableElement) emitter.element(method);
                emitter.rustNames().put(symbol, "rjc_" + method.getName());
                if (!packaged || symbol.getModifiers().contains(Modifier.PUBLIC)) pending.add(symbol);
            }
            int dependency = 0;
            for (int index = 1; index < units.size(); index++) {
                var helper = emitter.in(units.get(index));
                for (var method : methods.get(index)) {
                    emitter.rustNames().put(helper.element(method), "__rjc_helper_" + dependency++);
                }
            }
            for (int index = 0; index < pending.size(); index++) {
                var symbol = pending.get(index);
                if (emitter.calls().putIfAbsent(symbol, new ArrayList<>()) != null) continue;
                var path = emitter.trees().getPath(symbol);
                var method = (MethodTree) path.getLeaf();
                var owner = emitter.in(path.getCompilationUnit());
                boolean entry = owner.unit() == unit && symbol.getModifiers().contains(Modifier.PUBLIC);
                if (packaged && entry) owner.addBinding(method, bindings);
                owner.emitMethod(generated, method, packaged, entry);
                pending.addAll(emitter.calls().get(symbol));
            }
            emitter.rejectCallCycles();
            String packageName = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
            var type = types.getFirst();
            String className = type.getSimpleName().toString();
            if (packaged && (bindings.isEmpty() || !unit.getImports().isEmpty()
                    || !asciiIdentifier(className)
                    || !packageName.isEmpty() && !java.util.Arrays.stream(packageName.split("\\.")).allMatch(RustKernelEmitter::asciiIdentifier))) {
                throw emitter.unsupported(type, "native JAR requires a plain class with an ASCII name and public kernels, without imports");
            }
            return new Translation(generated.toString(), unit.getSourceFile().getCharContent(false).toString(),
                    packageName, className, bindings.stream().sorted(java.util.Comparator.comparingInt(Binding::insertionOffset)).toList());
        }
    }

    private static ClassTree kernelClass(CompilationUnitTree unit) {
        if (unit.getTypeDecls().size() != 1 || !(unit.getTypeDecls().getFirst() instanceof ClassTree type)
                || type.getKind() != Tree.Kind.CLASS || type.getExtendsClause() != null
                || !type.getImplementsClause().isEmpty() || !type.getTypeParameters().isEmpty()
                || !type.getModifiers().getAnnotations().isEmpty()
                || type.getMembers().stream().anyMatch(member -> !(member instanceof MethodTree))) {
            throw new IllegalArgumentException(unit.getSourceFile().getName()
                    + ": native kernels require one class without fields, initializers, or inheritance");
        }
        return type;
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

    private record Lowering(Trees trees, CompilationUnitTree unit, Map<Element, List<ExecutableElement>> calls,
                            Map<Element, String> rustNames) {
        Lowering in(CompilationUnitTree source) {
            return new Lowering(trees, source, calls, rustNames);
        }

        void emitMethod(StringBuilder generated, MethodTree method, boolean packaged, boolean entry) {
            long offset = trees.getSourcePositions().getStartPosition(unit, method);
            generated.append("\n// rjc-origin ").append(Path.of(unit.getSourceFile().toUri())).append(':')
                    .append(unit.getLineMap().getLineNumber(offset)).append('\n')
                    .append(method(method, packaged, entry));
        }

        void addBinding(MethodTree method, List<Binding> bindings) {
            var symbol = (ExecutableElement) element(method);
            if (symbol.getModifiers().contains(Modifier.PUBLIC)) {
                var signature = unaryInt(symbol) ? NativeSignature.OWNED_INT_ARRAY : signature(symbol);
                if (signature == null || method.getBody() == null) {
                    throw unsupported(method, "native export requires two int parameters, one int[] parameter, or an int length for a native-owned array");
                }
                var arguments = symbol.getParameters().stream().map(parameter -> parameter.getSimpleName().toString()).toList();
                if (arguments.stream().anyMatch(name -> !asciiIdentifier(name) || name.startsWith("__RjcNative_"))) {
                    throw unsupported(method, "native-JAR parameter names must be ASCII and outside the generated binding namespace");
                }
                int offset = Math.toIntExact(trees.getSourcePositions().getStartPosition(unit, method.getBody()));
                bindings.add(new Binding(method.getName().toString(), signature, arguments, offset + 1));
            }
        }

        private static NativeSignature signature(ExecutableElement method) {
            var parameters = method.getParameters();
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

        String method(MethodTree method, boolean packaged, boolean exported) {
            if (!(element(method) instanceof ExecutableElement symbol)
                    || symbol.getReturnType().getKind() != TypeKind.INT
                    || !symbol.getModifiers().contains(Modifier.STATIC)
                    || !Set.of(Modifier.PUBLIC, Modifier.PRIVATE, Modifier.STATIC, Modifier.FINAL).containsAll(symbol.getModifiers())
                    || !method.getModifiers().getAnnotations().isEmpty() || !method.getTypeParameters().isEmpty()
                    || !method.getThrows().isEmpty() || method.getBody() == null || symbol.isVarArgs()
                    || !asciiIdentifier(method.getName().toString())) {
                throw unsupported(method, "expected a static int kernel with a supported signature");
            }
            String rustName = rustNames.get(symbol);
            var parameters = symbol.getParameters();
            var signature = signature(symbol);
            if (signature == NativeSignature.READ_ONLY_INTS) {
                String code = arrayBody(method, symbol, rustName, packaged);
                return exported || !packaged ? code + sliceBridge(method.getName().toString(), rustName) : code;
            }
            if (packaged && exported && unaryInt(symbol)) return ownedArray(method, symbol);
            boolean unaryHelper = !exported && unaryInt(symbol);
            if (signature != NativeSignature.TWO_INTS && !unaryHelper
                    || method.getBody().getStatements().size() != 1) {
                throw unsupported(method, "expected a supported scalar or int[] kernel");
            }
            Tree body = method.getBody().getStatements().getFirst();
            if (!packaged && signature == NativeSignature.TWO_INTS && body instanceof TryTree resources) {
                return vector(resources, parameters, rustName);
            }
            if (!(body instanceof ReturnTree ret)) throw unsupported(body, "expected a scalar return or a local vector");
            String declaration = exported ? "#[no_mangle]\npub extern \"C\" "
                    + signature.rustDeclaration(method.getName().toString(), "arg0", "arg1")
                    : "fn " + rustName + (unaryHelper ? "(arg0: i32)" : "(arg0: i32, arg1: i32)") + " -> i32";
            return declaration + " {\n    "
                    + scalar(ret.getExpression(), scalarParameters(parameters), calls.get(symbol)) + "\n}\n";
        }

        private String ownedArray(MethodTree method, ExecutableElement symbol) {
            var statements = method.getBody().getStatements();
            var length = symbol.getParameters().getFirst();
            if ((statements.size() != 2 && statements.size() != 3)
                    || !(statements.getFirst() instanceof VariableTree local)
                    || !(local.getInitializer() instanceof NewArrayTree creation)
                    || creation.getDimensions().size() != 1 || !reference(creation.getDimensions().getFirst(), length)
                    || !(element(local).asType() instanceof ArrayType array)
                    || array.getComponentType().getKind() != TypeKind.INT
                    || !(statements.getLast() instanceof ReturnTree result)
                    || !(result.getExpression() instanceof MethodInvocationTree call)
                    || !(element(call) instanceof ExecutableElement consumer)
                    || signature(consumer) != NativeSignature.READ_ONLY_INTS
                    || call.getArguments().size() != 1 || !reference(call.getArguments().getFirst(), element(local))) {
                throw unsupported(method, "expected a fresh int[length], optional full-array fill, and one return through a read-only array helper");
            }

            var callees = calls.get(symbol);
            var storage = element(local);
            // The complete fill writes each element before any code can read the array.
            String initialize = statements.size() == 2 ? "values.resize(count, 0_i32);"
                    : arrayFill(statements.get(1), length, storage, callees);
            String value = scalar(call, Map.of(storage, "&values"), callees);
            return """
                    #[no_mangle]
                    pub extern "C" %s {
                        const RETRY_ON_JVM: i64 = %d;
                        if !(0..=%d).contains(&size) {
                            return RETRY_ON_JVM;
                        }
                        let count = size as usize;
                        let mut values = Vec::<i32>::new();
                        if values.try_reserve_exact(count).is_err() {
                            return RETRY_ON_JVM;
                        }
                        %s
                        i64::from(%s)
                    }
                    """.formatted(NativeSignature.OWNED_INT_ARRAY.rustDeclaration(method.getName().toString(), "size"),
                            NativeSignature.RETRY_ARRAY_ON_JVM, NativeSignature.MAX_NATIVE_ARRAY_LENGTH, initialize, value);
        }

        private String arrayFill(Tree statement, Element length, Element storage, Collection<ExecutableElement> callees) {
            if (!(statement instanceof ForLoopTree loop)
                    || loop.getInitializer().size() != 1 || !(loop.getInitializer().getFirst() instanceof VariableTree counter)
                    || element(counter).asType().getKind() != TypeKind.INT
                    || !(counter.getInitializer() instanceof LiteralTree zero) || !Integer.valueOf(0).equals(zero.getValue())
                    || !(loop.getCondition() instanceof BinaryTree bound) || bound.getKind() != Tree.Kind.LESS_THAN
                    || !reference(bound.getLeftOperand(), element(counter)) || !reference(bound.getRightOperand(), length)
                    || loop.getUpdate().size() != 1 || !(loop.getUpdate().getFirst().getExpression() instanceof UnaryTree step)
                    || (step.getKind() != Tree.Kind.POSTFIX_INCREMENT && step.getKind() != Tree.Kind.PREFIX_INCREMENT)
                    || !reference(step.getExpression(), element(counter))) {
                throw unsupported(statement, "expected a fill loop that visits exactly indices 0 through length - 1");
            }
            Tree body = loop.getStatement();
            if (body instanceof BlockTree block && block.getStatements().size() == 1) body = block.getStatements().getFirst();
            if (!(body instanceof ExpressionStatementTree expression) || !(expression.getExpression() instanceof AssignmentTree assignment)
                    || !(assignment.getVariable() instanceof ArrayAccessTree access)
                    || !reference(access.getExpression(), storage) || !reference(access.getIndex(), element(counter))) {
                throw unsupported(body, "expected a single write to the fresh array at the loop index");
            }
            var names = Map.of(length, "size", element(counter), "index");
            return "values.extend((0..size).map(|index| " + scalar(assignment.getExpression(), names, callees) + "));";
        }

        private static Map<Element, String> scalarParameters(List<? extends Element> parameters) {
            var names = new LinkedHashMap<Element, String>();
            for (int index = 0; index < parameters.size(); index++) names.put(parameters.get(index), "arg" + index);
            return names;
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
                code.append("    values.push(").append(scalar(argument, scalarParameters(parameters), Set.of())).append(");\n");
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

        private String arrayBody(MethodTree method, ExecutableElement symbol, String rustName, boolean packaged) {
            var input = symbol.getParameters().getFirst();
            var statements = method.getBody().getStatements();
            if (!statements.isEmpty() && statements.getLast() instanceof ReturnTree ret
                    && statements.subList(0, statements.size() - 1).stream().allMatch(tree -> tree instanceof VariableTree)) {
                var callees = calls.get(symbol);
                var names = new LinkedHashMap<Element, String>();
                names.put(input, "values");
                var code = new StringBuilder("fn ").append(rustName).append("(values: &[i32]) -> i32 {\n");
                for (int index = 0; index < statements.size() - 1; index++) {
                    var local = (VariableTree) statements.get(index);
                    var localSymbol = element(local);
                    if (localSymbol.asType().getKind() != TypeKind.INT || local.getInitializer() == null
                            || !local.getModifiers().getAnnotations().isEmpty()) {
                        throw unsupported(local, "expected an initialized int local in the native region");
                    }
                    String value = scalar(local.getInitializer(), names, callees);
                    String name = "local" + index;
                    code.append("    let ").append(name).append(": i32 = ").append(value).append(";\n");
                    names.put(localSymbol, name);
                }
                String expression = scalar(ret.getExpression(), names, callees);
                if (callees.stream().filter(target -> signature(target) == NativeSignature.READ_ONLY_INTS).count() > 1) {
                    throw unsupported(ret, "native region may traverse its input array only once");
                }
                return code.append("    ").append(expression).append("\n}\n").toString();
            }
            return sum(method, input, rustName, packaged);
        }

        private String sum(MethodTree method, Element input, String rustName, boolean packaged) {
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
            return (packaged ? "fn " : "#[inline(never)]\npub fn ") + rustName + "(values: &[i32]) -> i32 {\n"
                    + "    let mut sum = 0_i32;\n"
                    + "    for &value in values {\n        sum = sum.wrapping_add(value);\n    }\n"
                    + "    sum\n}\n";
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

        private String scalar(ExpressionTree expression, Map<Element, String> names, Collection<ExecutableElement> callees) {
            if (expression instanceof ParenthesizedTree grouped) return scalar(grouped.getExpression(), names, callees);
            if (expression instanceof IdentifierTree) {
                var symbol = element(expression);
                if (names.containsKey(symbol) && symbol.asType().getKind() == TypeKind.INT) return names.get(symbol);
            }
            if (expression instanceof LiteralTree literal && literal.getValue() instanceof Integer value) {
                return value < 0 ? "(" + value + "_i32)" : value + "_i32";
            }
            if (expression instanceof BinaryTree binary && trees.getTypeMirror(TreePath.getPath(unit, binary)).getKind() == TypeKind.INT) {
                String operation = switch (binary.getKind()) {
                    case PLUS -> "wrapping_add";
                    case MINUS -> "wrapping_sub";
                    case MULTIPLY -> "wrapping_mul";
                    case DIVIDE -> {
                        if (!(binary.getRightOperand() instanceof LiteralTree literal)
                                || !(literal.getValue() instanceof Integer divisor) || divisor == 0) {
                            throw unsupported(binary, "native int division requires a nonzero literal divisor");
                        }
                        yield "wrapping_div";
                    }
                    default -> throw unsupported(binary, "unsupported native int operator");
                };
                return scalar(binary.getLeftOperand(), names, callees) + "." + operation
                        + "(" + scalar(binary.getRightOperand(), names, callees) + ")";
            }
            if (expression instanceof MethodInvocationTree call && element(call) instanceof ExecutableElement target
                    && rustNames.containsKey(target) && target.getModifiers().contains(Modifier.STATIC) && !target.isVarArgs()
                    && (call.getMethodSelect() instanceof IdentifierTree
                        || call.getMethodSelect() instanceof MemberSelectTree select
                            && element(select.getExpression()) instanceof TypeElement)) {
                var arguments = new ArrayList<String>();
                if (signature(target) == NativeSignature.READ_ONLY_INTS) {
                    var argument = call.getArguments().getFirst();
                    String slice = argument instanceof IdentifierTree ? names.get(element(argument)) : null;
                    if (slice == null) {
                        throw unsupported(call, "array helper must receive the current int[] parameter directly");
                    }
                    arguments.add(slice);
                } else {
                    if (!(trees.getTree(target) instanceof MethodTree declaration) || declaration.getBody() == null
                            || declaration.getBody().getStatements().size() != 1
                            || !(declaration.getBody().getStatements().getFirst() instanceof ReturnTree)) {
                        throw unsupported(call, "native scalar dependency must return a supported int expression");
                    }
                    for (var argument : call.getArguments()) arguments.add(scalar(argument, names, callees));
                }
                callees.add(target);
                return rustNames.get(target) + "(" + String.join(", ", arguments) + ")";
            }
            if (expression instanceof MethodInvocationTree) {
                throw unsupported(expression, "native call requires a static method in a selected native source");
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
            if (!visiting.add(method)) {
                var path = trees.getPath(method);
                throw in(path.getCompilationUnit()).unsupported(path.getLeaf(), "recursive native calls are not supported");
            }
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
