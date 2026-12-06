package dev.rjc.compiler.frontend;

import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import dev.rjc.compiler.ir.OwnershipAnalysis;
import dev.rjc.compiler.ir.OwnershipPlace;
import dev.rjc.compiler.ir.TypedControlFlow;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import javax.tools.StandardLocation;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.type.TypeKind;

/** Builds an incomplete control-flow graph for one Java method; not a safety proof. */
public final class JavaOwnershipControlFlow {
    private JavaOwnershipControlFlow() {}

    public static void main(String[] args) {
        int status = run(args, System.out, System.err);
        if (status != 0) System.exit(status);
    }

    static int run(String[] args, java.io.PrintStream out, java.io.PrintStream err) {
        boolean deterministic = args.length > 0 && args[0].equals("--deterministic");
        if (deterministic) args = java.util.Arrays.copyOfRange(args, 1, args.length);
        if (args.length < 2 || args.length > 3) {
            err.println("Usage: JavaOwnershipControlFlow [--deterministic] <source.java> <method-name> [classpath]");
            return 2;
        }
        try {
            List<Path> classpath = null;
            if (args.length == 3) {
                String[] paths = args[2].split(java.util.regex.Pattern.quote(java.io.File.pathSeparator), -1);
                if (java.util.Arrays.stream(paths).anyMatch(String::isEmpty))
                    throw new IllegalArgumentException("classpath entries must not be empty");
                classpath = java.util.Arrays.stream(paths).map(Path::of).toList();
            }
            Result result = lower(Path.of(args[0]), args[1], classpath);
            if (!result.errors().isEmpty()) {
                for (String error : result.errors()) err.println(error);
                return 1;
            }
            String sourceText = java.nio.file.Files.readString(Path.of(args[0]));
            var findings = new ArrayList<>(deterministic ? OwnershipAnalysis.analyzeDeterministic(result.blocks())
                    : OwnershipAnalysis.analyzeComplete(result.blocks()));
            findings.sort(java.util.Comparator.comparingInt(OwnershipAnalysis.Diagnostic::line)
                    .thenComparing(OwnershipAnalysis.Diagnostic::message));
            for (var diagnostic : findings)
                out.printf("%s:%d: %s%n", args[0], diagnostic.line(), explainPlaces(diagnostic.message(), sourceText));
            // The incomplete-flow marker always produces a diagnostic until the frontend is complete.
            return 1;
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            err.println("ownership analysis failed: " + e.getMessage());
            return 1;
        }
    }

    private static String explainPlaces(String message, String source) {
        var matcher = java.util.regex.Pattern.compile("([\\p{javaJavaIdentifierPart}]+)@(\\d+)").matcher(message);
        var result = new StringBuilder();
        while (matcher.find()) {
            long offset;
            try { offset = Long.parseLong(matcher.group(2)); }
            catch (NumberFormatException e) { continue; }
            if (offset < 0 || offset > source.length()) continue;
            int line = 1;
            for (int i = 0; i < offset; i++) if (source.charAt(i) == '\n') line++;
            matcher.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(matcher.group(1) + " (declared at line " + line + ")"));
        }
        return matcher.appendTail(result).toString();
    }

    public record Result(List<OwnershipAnalysis.Block> blocks, List<String> errors) {
        public Result { blocks = List.copyOf(blocks); errors = List.copyOf(errors); }
    }

    public record MethodGraph(String name, int line, List<OwnershipAnalysis.Block> blocks) {
        public MethodGraph { blocks = List.copyOf(blocks); }
    }
    public record UnitIssue(int line, String message) {}
    public record UnitResult(List<MethodGraph> methods, List<String> errors, List<String> limitations, List<UnitIssue> issues) {
        public UnitResult { methods = List.copyOf(methods); errors = List.copyOf(errors); limitations = List.copyOf(limitations); issues = List.copyOf(issues); }
    }

    /** Analyzes explicit source method bodies; other unit-level effects remain unresolved. */
    public static UnitResult lowerAll(Path source, List<Path> classpath) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, null, null)) {
            if (classpath != null) files.setLocationFromPaths(StandardLocation.CLASS_PATH, classpath);
            var task = (JavacTask) compiler.getTask(null, files, diagnostics, List.of("-proc:none"), null,
                    files.getJavaFileObjectsFromPaths(List.of(source)));
            var units = task.parse();
            task.analyze();
            var errors = diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                    .map(d -> d.getLineNumber() + ": " + d.getMessage(Locale.ROOT)).toList();
            if (!errors.isEmpty()) return new UnitResult(List.of(), errors, List.of(), List.of());
            Trees trees = Trees.instance(task);
            var contracts = RuntimeOwnershipContracts.resolve(task.getElements(), trees, files);
            var methods = new ArrayList<MethodGraph>();
            var issues = new ArrayList<UnitIssue>();
            for (CompilationUnitTree unit : units) new TreePathScanner<Void, Void>() {
                private void unresolved(Tree node, String message) {
                    long start = trees.getSourcePositions().getStartPosition(unit, node);
                    long end = trees.getSourcePositions().getEndPosition(unit, node);
                    if (start >= 0 && end >= 0) issues.add(new UnitIssue((int) unit.getLineMap().getLineNumber(start), message));
                }
                @Override public Void visitMethod(MethodTree node, Void ignored) {
                    long start = trees.getSourcePositions().getStartPosition(unit, node);
                    long end = trees.getSourcePositions().getEndPosition(unit, node);
                    if (node.getBody() != null && start >= 0 && end >= 0) {
                        Element method = trees.getElement(getCurrentPath());
                        String name = method == null ? node.getName().toString() : method.getEnclosingElement() + "." + method;
                        methods.add(new MethodGraph(name, (int) unit.getLineMap().getLineNumber(start),
                                new Builder(trees, unit, contracts).build(node)));
                    } else if (node.getBody() == null) unresolved(node, "method body unavailable: " + node.getName());
                    return super.visitMethod(node, ignored);
                }
                @Override public Void visitVariable(VariableTree node, Void ignored) {
                    var parent = getCurrentPath().getParentPath();
                    if (parent != null && parent.getLeaf() instanceof ClassTree)
                        unresolved(node, node.getInitializer() == null ? "field ownership unresolved: " + node.getName()
                                : "field ownership and initializer unresolved: " + node.getName());
                    return super.visitVariable(node, ignored);
                }
                @Override public Void visitBlock(BlockTree node, Void ignored) {
                    var parent = getCurrentPath().getParentPath();
                    if (parent != null && parent.getLeaf() instanceof ClassTree)
                        unresolved(node, node.isStatic() ? "static initializer unresolved" : "instance initializer unresolved");
                    return super.visitBlock(node, ignored);
                }
                @Override public Void visitLambdaExpression(LambdaExpressionTree node, Void ignored) {
                    unresolved(node, "lambda capture and body unresolved");
                    return super.visitLambdaExpression(node, ignored);
                }
                @Override public Void visitMemberReference(MemberReferenceTree node, Void ignored) {
                    unresolved(node, "method reference effects unresolved");
                    return super.visitMemberReference(node, ignored);
                }
            }.scan(unit, null);
            return new UnitResult(methods, List.of(), List.of(
                    "unit coverage incomplete: field and initializer effects, implicit members, external bodies, lambdas and class loading are not verified"), issues);
        }
    }

    /** Requires a unique method name. Unsupported operations remain explicit unknown effects. */
    public static Result lower(Path source, String methodName) throws IOException {
        return lower(source, methodName, null);
    }

    public static Result lower(Path source, String methodName, List<Path> classpath) throws IOException {
        return lower(source, methodName, classpath, false, null);
    }

    /** Used only after a separate source-unit checker has proved its deliberately small subset. */
    public static Result lowerVerifiedSubset(Path source, String methodName, List<Path> classpath) throws IOException {
        return lowerVerifiedSubset(source, methodName, classpath, null);
    }

    public static Result lowerVerifiedSubset(Path source, String methodName, List<Path> classpath, String target) throws IOException {
        return lower(source, methodName, classpath, true, target);
    }

    private static Result lower(Path source, String methodName, List<Path> classpath, boolean verifiedSubset,
                                String target) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, null, null)) {
            if (classpath != null) files.setLocationFromPaths(StandardLocation.CLASS_PATH, classpath);
            List<String> options = target == null ? List.of("-proc:none") : List.of("-proc:none", "--release", target);
            var task = (JavacTask) compiler.getTask(null, files, diagnostics, options, null,
                    files.getJavaFileObjectsFromPaths(List.of(source)));
            var units = task.parse();
            task.analyze();
            var errors = diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                    .map(d -> d.getLineNumber() + ": " + d.getMessage(Locale.ROOT)).toList();
            if (!errors.isEmpty()) return new Result(List.of(), errors);
            Trees trees = Trees.instance(task);
            var matches = new ArrayList<TreePath>();
            for (CompilationUnitTree unit : units) new TreePathScanner<Void, Void>() {
                @Override public Void visitMethod(MethodTree node, Void ignored) {
                    if (node.getName().contentEquals(methodName) && node.getBody() != null) matches.add(getCurrentPath());
                    return super.visitMethod(node, ignored);
                }
            }.scan(unit, null);
            if (matches.size() != 1) return new Result(List.of(), List.of("expected exactly one method named " + methodName));
            var methodPath = matches.get(0);
            var method = (MethodTree) methodPath.getLeaf();
            var contracts = RuntimeOwnershipContracts.resolve(task.getElements(), trees, files);
            var builder = new Builder(trees, methodPath.getCompilationUnit(), contracts);
            return new Result(builder.build(method, verifiedSubset), List.of());
        }
    }

    private static final class Builder {
        private final Trees trees;
        private final CompilationUnitTree unit;
        private final RuntimeOwnershipContracts contracts;
        private final ArrayList<OwnershipAnalysis.Block> blocks = new ArrayList<>();
        private final java.util.Map<Element, String> owners = new java.util.HashMap<>();
        private final java.util.Map<Element, String> loans = new java.util.HashMap<>();
        private final java.util.Set<Element> aliases = new java.util.HashSet<>();
        private final java.util.Set<Element> loanAliases = new java.util.HashSet<>();
        private final java.util.Set<Element> reboundLocals = new java.util.HashSet<>();
        private final java.util.Map<Element, Element> assignedAliases = new java.util.HashMap<>();
        private final java.util.Map<Element, Element> assignedLoanAliases = new java.util.HashMap<>();
        private TypeKind returnKind;

        Builder(Trees trees, CompilationUnitTree unit, RuntimeOwnershipContracts contracts) {
            this.trees = trees;
            this.unit = unit;
            this.contracts = contracts;
        }
        private int line(Tree tree) {
            long pos = trees.getSourcePositions().getStartPosition(unit, tree);
            return pos < 0 ? 0 : (int) unit.getLineMap().getLineNumber(pos);
        }
        private int endLine(Tree tree) {
            long pos = trees.getSourcePositions().getEndPosition(unit, tree);
            return pos <= 0 ? line(tree) : (int) unit.getLineMap().getLineNumber(pos - 1);
        }
        private int add(List<OwnershipAnalysis.Op> ops, List<Integer> successors) {
            int id = blocks.size(); blocks.add(new OwnershipAnalysis.Block(ops, successors)); return id;
        }
        private int add(TypedControlFlow.Block block) {
            int id = blocks.size();
            blocks.add(block.toOwnershipBlock());
            return id;
        }
        private TreePath path(Tree tree) { return TreePath.getPath(unit, tree); }
        private Element element(Tree tree) { var path = path(tree); return path == null ? null : trees.getElement(path); }
        private String name(Element variable, Tree declaration) {
            return variable.getSimpleName() + "@" + trees.getSourcePositions().getStartPosition(unit, declaration);
        }
        private boolean stable(Element variable) {
            return variable != null && (variable.getKind() == ElementKind.LOCAL_VARIABLE || variable.getKind() == ElementKind.RESOURCE_VARIABLE
                    || variable.getKind() == ElementKind.PARAMETER)
                    && !reboundLocals.contains(variable);
        }
        private boolean purePrimitive(ExpressionTree expression) {
            if (expression instanceof ParenthesizedTree p) return purePrimitive(p.getExpression());
            if (expression instanceof LiteralTree literal)
                return literal.getValue() instanceof Number || literal.getValue() instanceof Boolean || literal.getValue() instanceof Character;
            if (expression instanceof IdentifierTree) {
                var e = element(expression);
                return e != null && (e.getKind() == ElementKind.PARAMETER || e.getKind() == ElementKind.LOCAL_VARIABLE)
                        && e.asType().getKind().isPrimitive();
            }
            if (expression instanceof UnaryTree unary) return switch (expression.getKind()) {
                case LOGICAL_COMPLEMENT, UNARY_PLUS, UNARY_MINUS, BITWISE_COMPLEMENT -> purePrimitive(unary.getExpression());
                default -> false;
            };
            if (expression instanceof BinaryTree binary) return switch (expression.getKind()) {
                case CONDITIONAL_AND, CONDITIONAL_OR, AND, OR, XOR, EQUAL_TO, NOT_EQUAL_TO,
                        LESS_THAN, LESS_THAN_EQUAL, GREATER_THAN, GREATER_THAN_EQUAL,
                        PLUS, MINUS, MULTIPLY, LEFT_SHIFT, RIGHT_SHIFT, UNSIGNED_RIGHT_SHIFT ->
                        purePrimitive(binary.getLeftOperand()) && purePrimitive(binary.getRightOperand());
                default -> false;
            };
            return false;
        }
        private boolean booleanCondition(ExpressionTree expression) {
            var p = path(expression);
            var type = p == null ? null : trees.getTypeMirror(p);
            return type != null && type.getKind() == TypeKind.BOOLEAN && purePrimitive(expression);
        }
        private boolean primitiveLocal(Element variable) {
            return variable != null && (variable.getKind() == ElementKind.LOCAL_VARIABLE || variable.getKind() == ElementKind.PARAMETER)
                    && variable.asType().getKind().isPrimitive();
        }
        private boolean purePrimitiveArguments(List<? extends ExpressionTree> args) {
            return args.stream().allMatch(this::purePrimitive);
        }
        private boolean arrayTransferArguments(List<? extends ExpressionTree> args) {
            if (args.isEmpty() || !(args.get(0) instanceof IdentifierTree)) return false;
            Element array = element(args.get(0));
            if (array == null || (array.getKind() != ElementKind.LOCAL_VARIABLE && array.getKind() != ElementKind.PARAMETER)
                    || !(array.asType() instanceof javax.lang.model.type.ArrayType type)
                    || type.getComponentType().getKind() != TypeKind.INT) return false;
            return purePrimitiveArguments(args.subList(1, args.size()));
        }
        private boolean methodIs(MethodInvocationTree call, String owner, String name) {
            return element(call) instanceof ExecutableElement method
                    && method.getSimpleName().contentEquals(name)
                    && method.getEnclosingElement().toString().equals(owner);
        }
        private boolean trustedNoThrowClose(MethodInvocationTree call) {
            return contracts.closesWithoutThrowWhenValid(element(call));
        }
        private boolean trustedNoThrowClose(Element resource) {
            if (resource == null || !(resource.asType() instanceof javax.lang.model.type.DeclaredType declared)) return false;
            Element type = declared.asElement();
            return type.getEnclosedElements().stream().anyMatch(contracts::closesWithoutThrowWhenValid);
        }
        private boolean ownerType(String type) {
            return type.equals("dev.rjc.runtime.RjcBuffer") || type.equals("dev.rjc.runtime.RjcOwnedBuffer") || type.equals("dev.rjc.runtime.RjcIntVector");
        }
        private boolean loanType(String type) {
            return type.equals("dev.rjc.runtime.RjcBuffer.View") || type.equals("dev.rjc.runtime.RjcOwnedBuffer.View") || type.equals("dev.rjc.runtime.RjcIntVector.Slice")
                    || type.equals("dev.rjc.runtime.RjcIntVector.Split");
        }
        private boolean ownerClose(MethodInvocationTree call) {
            return methodIs(call, "dev.rjc.runtime.RjcBuffer", "close") || methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer", "close") || methodIs(call, "dev.rjc.runtime.RjcIntVector", "close");
        }
        private boolean loanClose(MethodInvocationTree call) {
            return methodIs(call, "dev.rjc.runtime.RjcBuffer.View", "close") || methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer.View", "close") || methodIs(call, "dev.rjc.runtime.RjcIntVector.Slice", "close")
                    || methodIs(call, "dev.rjc.runtime.RjcIntVector.Split", "close");
        }
        private String loanReceiver(ExpressionTree expression) {
            Element direct = element(expression);
            if (loans.containsKey(direct)) return loans.get(direct);
            if (expression instanceof MethodInvocationTree half && half.getArguments().isEmpty()
                    && (methodIs(half, "dev.rjc.runtime.RjcIntVector.Split", "left")
                        || methodIs(half, "dev.rjc.runtime.RjcIntVector.Split", "right"))
                    && half.getMethodSelect() instanceof MemberSelectTree select) {
                Element split = element(select.getExpression());
                if (split != null && split.asType().toString().equals("dev.rjc.runtime.RjcIntVector.Split")) return loans.get(split);
            }
            return null;
        }
        private OwnershipAnalysis.Access bufferAccess(Element receiver, MethodInvocationTree call,
                                                       OwnershipAnalysis.AccessKind kind, int line) {
            String base = owners.get(receiver);
            if (stable(receiver) && trees.getTree(receiver) instanceof VariableTree declaration
                    && declaration.getInitializer() instanceof NewClassTree created
                    && element(created) instanceof ExecutableElement constructor
                    && element(call) instanceof ExecutableElement method
                    && constructor.getEnclosingElement().equals(method.getEnclosingElement())
                    && trees.getPath(constructor) == null
                    && created.getArguments().size() == 1 && !call.getArguments().isEmpty()) {
                Long size = integralLiteral(created.getArguments().getFirst());
                Long offset = integralLiteral(call.getArguments().getFirst());
                if (size != null && offset != null && OwnershipPlace.IntSlot.fits(size, offset)) {
                    return new OwnershipAnalysis.Access(new OwnershipPlace.IntSlot(base, size, offset), kind, line);
                }
            }
            return new OwnershipAnalysis.Access(base, kind, line);
        }

        private Long integralLiteral(ExpressionTree expression) {
            while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
            if (!(expression instanceof LiteralTree literal)) return null;
            if (literal.getValue() instanceof Integer value) return value.longValue();
            if (literal.getValue() instanceof Long value) return value;
            return null;
        }

        private OwnershipAnalysis.Op readOperation(ExpressionTree expression, int location) {
            if (!(expression instanceof MethodInvocationTree call)
                    || !(call.getMethodSelect() instanceof MemberSelectTree select)
                    || !purePrimitiveArguments(call.getArguments())) return null;
            Element receiver = element(select.getExpression());
            if (owners.containsKey(receiver) && (methodIs(call, "dev.rjc.runtime.RjcBuffer", "readInt") || methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer", "readInt")))
                return bufferAccess(receiver, call, OwnershipAnalysis.AccessKind.READ_EXCLUSIVE, location);
            if (loans.containsKey(receiver) && (methodIs(call, "dev.rjc.runtime.RjcBuffer.View", "readInt") || methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer.View", "readInt")))
                return new OwnershipAnalysis.LoanAccess(loans.get(receiver), OwnershipAnalysis.LoanAccessKind.READ, location);
            if (owners.containsKey(receiver) && (methodIs(call, "dev.rjc.runtime.RjcIntVector", "get")
                    || methodIs(call, "dev.rjc.runtime.RjcIntVector", "size") || methodIs(call, "dev.rjc.runtime.RjcIntVector", "capacity")))
                return new OwnershipAnalysis.Access(owners.get(receiver), OwnershipAnalysis.AccessKind.READ_EXCLUSIVE, location);
            if (owners.containsKey(receiver) && (methodIs(call, "dev.rjc.runtime.RjcIntVector", "pop")
                    || methodIs(call, "dev.rjc.runtime.RjcIntVector", "remove")))
                return new OwnershipAnalysis.Access(owners.get(receiver), OwnershipAnalysis.AccessKind.WRITE, location);
            if (loanReceiver(select.getExpression()) != null && (methodIs(call, "dev.rjc.runtime.RjcIntVector.Slice", "get")
                    || methodIs(call, "dev.rjc.runtime.RjcIntVector.Slice", "size")))
                return new OwnershipAnalysis.LoanAccess(loanReceiver(select.getExpression()), OwnershipAnalysis.LoanAccessKind.READ, location);
            return null;
        }
        private List<OwnershipAnalysis.Op> newOwner(NewClassTree created, String place, int location) {
            if (!purePrimitiveArguments(created.getArguments()) || !(element(created) instanceof ExecutableElement constructor)
                    || !ownerType(constructor.getEnclosingElement().toString())) return null;
            return List.of(new OwnershipAnalysis.Allocation("resource construction at offset " + trees.getSourcePositions().getStartPosition(unit, created),
                            OwnershipAnalysis.AllocationKind.UNRESOLVED, "resource object and payload placement not verified", location),
                    new OwnershipAnalysis.Own(place, location));
        }
        private List<OwnershipAnalysis.Op> operation(StatementTree tree) {
            int location = line(tree);
            if (tree instanceof VariableTree variable && primitiveLocal(element(variable))
                    && (variable.getInitializer() == null || purePrimitive(variable.getInitializer()))) return List.of();
            if (tree instanceof VariableTree variable && variable.getInitializer() == null
                    && (assignedAliases.containsKey(element(variable)) || assignedLoanAliases.containsKey(element(variable))))
                return List.of();
            if (tree instanceof VariableTree variable && variable.getInitializer() == null && owners.containsKey(element(variable)))
                return List.of(new OwnershipAnalysis.Declare(owners.get(element(variable)), location));
            if (tree instanceof VariableTree variable && variable.getInitializer() != null) {
                Element target = element(variable);
                OwnershipAnalysis.Op read = readOperation(variable.getInitializer(), location);
                if (target != null && target.asType().getKind().isPrimitive() && read != null) return List.of(read);
            }
            if (tree instanceof ExpressionStatementTree statement && statement.getExpression() instanceof AssignmentTree assignment) {
                Element target = element(assignment.getVariable());
                if (assignedAliases.containsKey(target) && assignedAliases.get(target).equals(element(assignment.getExpression())))
                    return List.of(new OwnershipAnalysis.Access(owners.get(target), OwnershipAnalysis.AccessKind.READ, location));
                if (assignedLoanAliases.containsKey(target) && assignedLoanAliases.get(target).equals(element(assignment.getExpression())))
                    return List.of(new OwnershipAnalysis.LoanAccess(loans.get(target), OwnershipAnalysis.LoanAccessKind.READ, location));
                OwnershipAnalysis.Op read = readOperation(assignment.getExpression(), location);
                if (target != null && (target.getKind() == ElementKind.LOCAL_VARIABLE || target.getKind() == ElementKind.PARAMETER)
                        && target.asType().getKind().isPrimitive() && read != null) return List.of(read);
                if (primitiveLocal(target) && assignment.getVariable() instanceof IdentifierTree
                        && purePrimitive(assignment.getExpression())) return List.of();
            }
            if (tree instanceof ExpressionStatementTree statement && statement.getExpression() instanceof UnaryTree unary
                    && unary.getExpression() instanceof IdentifierTree && primitiveLocal(element(unary.getExpression()))) {
                if (switch (unary.getKind()) {
                    case PREFIX_INCREMENT, PREFIX_DECREMENT, POSTFIX_INCREMENT, POSTFIX_DECREMENT -> true;
                    default -> false;
                }) return List.of();
            }
            if (tree instanceof VariableTree variable && aliases.contains(element(variable)))
                return List.of(new OwnershipAnalysis.Access(owners.get(element(variable)), OwnershipAnalysis.AccessKind.READ, location));
            if (tree instanceof VariableTree variable && loanAliases.contains(element(variable)))
                return List.of(new OwnershipAnalysis.LoanAccess(loans.get(element(variable)), OwnershipAnalysis.LoanAccessKind.READ, location));
            if (tree instanceof VariableTree variable && variable.getInitializer() instanceof NewClassTree created
                    && owners.containsKey(element(variable))) {
                var initialized = newOwner(created, owners.get(element(variable)), location);
                if (initialized != null) return initialized;
            }
            if (tree instanceof ExpressionStatementTree statement && statement.getExpression() instanceof AssignmentTree assignment
                    && assignment.getExpression() instanceof NewClassTree created && owners.containsKey(element(assignment.getVariable()))) {
                Element target = element(assignment.getVariable());
                String place = owners.get(target);
                var initialized = newOwner(created, place, location);
                if (initialized != null) {
                    Tree declaration = trees.getTree(target);
                    if (declaration instanceof VariableTree variable && (variable.getInitializer() == null || variable.getInitializer() instanceof NewClassTree))
                        return List.of(initialized.get(0), new OwnershipAnalysis.Initialize(place, location));
                    return initialized;
                }
            }
            if (tree instanceof ExpressionStatementTree statement && statement.getExpression() instanceof AssignmentTree assignment
                    && assignment.getVariable() instanceof IdentifierTree
                    && assignment.getExpression() instanceof MethodInvocationTree call
                    && call.getMethodSelect() instanceof MemberSelectTree select && select.getExpression() instanceof IdentifierTree
                    && methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer", "move") && call.getArguments().isEmpty()
                    && owners.containsKey(element(assignment.getVariable())) && owners.containsKey(element(select.getExpression())))
                return List.of(new OwnershipAnalysis.Allocation("moved handle at offset " + trees.getSourcePositions().getStartPosition(unit, call),
                                OwnershipAnalysis.AllocationKind.UNRESOLVED, "moved handle allocation is unverified", location),
                        new OwnershipAnalysis.TransferInto(owners.get(element(select.getExpression())), owners.get(element(assignment.getVariable())), location));
            if (tree instanceof VariableTree variable && variable.getInitializer() instanceof MethodInvocationTree call
                    && owners.containsKey(element(variable)) && call.getMethodSelect() instanceof MemberSelectTree select
                    && methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer", "move") && call.getArguments().isEmpty()
                    && owners.containsKey(element(select.getExpression())))
                return List.of(new OwnershipAnalysis.Allocation("moved handle at offset " + trees.getSourcePositions().getStartPosition(unit, call),
                                OwnershipAnalysis.AllocationKind.UNRESOLVED, "moved handle allocation is unverified", location),
                        new OwnershipAnalysis.Transfer(owners.get(element(select.getExpression())), owners.get(element(variable)), location));
            if (tree instanceof VariableTree variable && variable.getInitializer() instanceof MethodInvocationTree call
                    && loans.containsKey(element(variable)) && call.getMethodSelect() instanceof MemberSelectTree select
                    && (methodIs(call, "dev.rjc.runtime.RjcBuffer", "borrow") || methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer", "borrow"))
                    && call.getArguments().size() == 1 && call.getArguments().get(0) instanceof LiteralTree literal
                    && literal.getValue() instanceof Boolean mutable && owners.containsKey(element(select.getExpression())))
                return List.of(new OwnershipAnalysis.Allocation("borrow view at offset " + trees.getSourcePositions().getStartPosition(unit, call),
                                OwnershipAnalysis.AllocationKind.UNRESOLVED, "borrow wrapper allocation not verified", location),
                        new OwnershipAnalysis.Borrow(loans.get(element(variable)), owners.get(element(select.getExpression())),
                                mutable ? OwnershipAnalysis.Kind.EXCLUSIVE : OwnershipAnalysis.Kind.SHARED, location));
            if (tree instanceof VariableTree variable && variable.getInitializer() instanceof MethodInvocationTree call
                    && loans.containsKey(element(variable)) && call.getMethodSelect() instanceof MemberSelectTree select
                    && methodIs(call, "dev.rjc.runtime.RjcIntVector", "splitAtMutable")
                    && call.getArguments().size() == 1 && purePrimitiveArguments(call.getArguments())
                    && owners.containsKey(element(select.getExpression())))
                return List.of(new OwnershipAnalysis.Allocation("vector split at offset " + trees.getSourcePositions().getStartPosition(unit, call),
                                OwnershipAnalysis.AllocationKind.UNRESOLVED, "split wrapper allocations not verified", location),
                        new OwnershipAnalysis.Borrow(loans.get(element(variable)), owners.get(element(select.getExpression())),
                                OwnershipAnalysis.Kind.EXCLUSIVE, location));
            if (tree instanceof VariableTree variable && variable.getInitializer() instanceof MethodInvocationTree call
                    && loans.containsKey(element(variable)) && call.getMethodSelect() instanceof MemberSelectTree select
                    && (methodIs(call, "dev.rjc.runtime.RjcBuffer.View", "borrow") || methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer.View", "borrow"))
                    && call.getArguments().size() == 1 && call.getArguments().get(0) instanceof LiteralTree literal
                    && literal.getValue() instanceof Boolean mutable && loans.containsKey(element(select.getExpression())))
                return List.of(new OwnershipAnalysis.Allocation("reborrow view at offset " + trees.getSourcePositions().getStartPosition(unit, call),
                                OwnershipAnalysis.AllocationKind.UNRESOLVED, "reborrow wrapper allocation not verified", location),
                        new OwnershipAnalysis.Reborrow(loans.get(element(variable)), loans.get(element(select.getExpression())),
                                mutable ? OwnershipAnalysis.Kind.EXCLUSIVE : OwnershipAnalysis.Kind.SHARED, location));
            if (tree instanceof VariableTree variable && variable.getInitializer() instanceof MethodInvocationTree call
                    && loans.containsKey(element(variable)) && call.getMethodSelect() instanceof MemberSelectTree select
                    && methodIs(call, "dev.rjc.runtime.RjcIntVector", "borrow") && call.getArguments().size() == 3
                    && purePrimitiveArguments(call.getArguments()) && call.getArguments().get(2) instanceof LiteralTree literal
                    && literal.getValue() instanceof Boolean mutable && owners.containsKey(element(select.getExpression())))
                return List.of(new OwnershipAnalysis.Allocation("vector slice at offset " + trees.getSourcePositions().getStartPosition(unit, call),
                                OwnershipAnalysis.AllocationKind.UNRESOLVED, "slice wrapper allocation not verified", location),
                        new OwnershipAnalysis.Borrow(loans.get(element(variable)), owners.get(element(select.getExpression())),
                                mutable ? OwnershipAnalysis.Kind.EXCLUSIVE : OwnershipAnalysis.Kind.SHARED, location));
            if (tree instanceof VariableTree variable && variable.getInitializer() instanceof MethodInvocationTree call
                    && loans.containsKey(element(variable)) && call.getMethodSelect() instanceof MemberSelectTree select
                    && methodIs(call, "dev.rjc.runtime.RjcIntVector.Slice", "borrow") && call.getArguments().size() == 3
                    && purePrimitiveArguments(call.getArguments()) && call.getArguments().get(2) instanceof LiteralTree literal
                    && literal.getValue() instanceof Boolean mutable && loanReceiver(select.getExpression()) != null)
                return List.of(new OwnershipAnalysis.Allocation("slice reborrow at offset " + trees.getSourcePositions().getStartPosition(unit, call),
                                OwnershipAnalysis.AllocationKind.UNRESOLVED, "reborrow wrapper allocation not verified", location),
                        new OwnershipAnalysis.Reborrow(loans.get(element(variable)), loanReceiver(select.getExpression()),
                                mutable ? OwnershipAnalysis.Kind.EXCLUSIVE : OwnershipAnalysis.Kind.SHARED, location));
            if (tree instanceof VariableTree variable && owners.containsKey(element(variable))
                    && variable.getInitializer() instanceof IdentifierTree identifier && owners.containsKey(element(identifier)))
                return List.of(new OwnershipAnalysis.UnknownEffect("reference alias requires verified immutable bindings", location));
            if (tree instanceof ExpressionStatementTree statement && statement.getExpression() instanceof MethodInvocationTree call
                    && call.getMethodSelect() instanceof MemberSelectTree select && owners.containsKey(element(select.getExpression()))
                    && arrayTransferArguments(call.getArguments())
                    && (methodIs(call, "dev.rjc.runtime.RjcIntVector", "extendFrom") || methodIs(call, "dev.rjc.runtime.RjcIntVector", "copyInto"))) {
                boolean extending = methodIs(call, "dev.rjc.runtime.RjcIntVector", "extendFrom");
                return List.of(new OwnershipAnalysis.Access(owners.get(element(select.getExpression())), extending
                                ? OwnershipAnalysis.AccessKind.WRITE : OwnershipAnalysis.AccessKind.READ_EXCLUSIVE, location),
                        new OwnershipAnalysis.Allocation("array segment wrapper at offset " + trees.getSourcePositions().getStartPosition(unit, call),
                                OwnershipAnalysis.AllocationKind.UNRESOLVED, "managed array wrapper and transfer effects are unverified", location),
                        new OwnershipAnalysis.UnknownEffect("managed array transfer effects unresolved", location));
            }
            if (tree instanceof ExpressionStatementTree statement && statement.getExpression() instanceof MethodInvocationTree call
                    && call.getMethodSelect() instanceof MemberSelectTree select && purePrimitiveArguments(call.getArguments())) {
                Element receiver = element(select.getExpression());
                if (owners.containsKey(receiver)) {
                    String place = owners.get(receiver);
                    if (ownerClose(call) && call.getArguments().isEmpty())
                        return List.of(methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer", "close")
                                ? new OwnershipAnalysis.CloseIfOwned(place, location)
                                : new OwnershipAnalysis.Access(place, OwnershipAnalysis.AccessKind.RELEASE, location));
                    if (methodIs(call, "dev.rjc.runtime.RjcBuffer", "writeInt") || methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer", "writeInt"))
                        return List.of(bufferAccess(receiver, call, OwnershipAnalysis.AccessKind.WRITE, location));
                    if (methodIs(call, "dev.rjc.runtime.RjcBuffer", "readInt") || methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer", "readInt"))
                        return List.of(bufferAccess(receiver, call, OwnershipAnalysis.AccessKind.READ_EXCLUSIVE, location));
                    if (methodIs(call, "dev.rjc.runtime.RjcIntVector", "push") || methodIs(call, "dev.rjc.runtime.RjcIntVector", "pop")
                            || methodIs(call, "dev.rjc.runtime.RjcIntVector", "set") || methodIs(call, "dev.rjc.runtime.RjcIntVector", "clear")
                            || methodIs(call, "dev.rjc.runtime.RjcIntVector", "reserve") || methodIs(call, "dev.rjc.runtime.RjcIntVector", "insert")
                            || methodIs(call, "dev.rjc.runtime.RjcIntVector", "remove") || methodIs(call, "dev.rjc.runtime.RjcIntVector", "truncate"))
                        return List.of(new OwnershipAnalysis.Access(place, OwnershipAnalysis.AccessKind.WRITE, location));
                    if (methodIs(call, "dev.rjc.runtime.RjcIntVector", "get") || methodIs(call, "dev.rjc.runtime.RjcIntVector", "size")
                            || methodIs(call, "dev.rjc.runtime.RjcIntVector", "capacity"))
                        return List.of(new OwnershipAnalysis.Access(place, OwnershipAnalysis.AccessKind.READ_EXCLUSIVE, location));
                }
                if (loans.containsKey(receiver)) {
                    String id = loans.get(receiver);
                    if (loanClose(call) && call.getArguments().isEmpty())
                        return List.of(new OwnershipAnalysis.End(id, location));
                    if (methodIs(call, "dev.rjc.runtime.RjcBuffer.View", "writeInt") || methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer.View", "writeInt"))
                        return List.of(new OwnershipAnalysis.LoanAccess(id, OwnershipAnalysis.LoanAccessKind.WRITE, location));
                    if (methodIs(call, "dev.rjc.runtime.RjcBuffer.View", "readInt") || methodIs(call, "dev.rjc.runtime.RjcOwnedBuffer.View", "readInt"))
                        return List.of(new OwnershipAnalysis.LoanAccess(id, OwnershipAnalysis.LoanAccessKind.READ, location));
                    if (methodIs(call, "dev.rjc.runtime.RjcIntVector.Slice", "set"))
                        return List.of(new OwnershipAnalysis.LoanAccess(id, OwnershipAnalysis.LoanAccessKind.WRITE, location));
                    if (methodIs(call, "dev.rjc.runtime.RjcIntVector.Slice", "get") || methodIs(call, "dev.rjc.runtime.RjcIntVector.Slice", "size"))
                        return List.of(new OwnershipAnalysis.LoanAccess(id, OwnershipAnalysis.LoanAccessKind.READ, location));
                }
                String splitLoan = loanReceiver(select.getExpression());
                if (splitLoan != null && !loans.containsKey(receiver)) {
                    if (methodIs(call, "dev.rjc.runtime.RjcIntVector.Slice", "set"))
                        return List.of(new OwnershipAnalysis.LoanAccess(splitLoan, OwnershipAnalysis.LoanAccessKind.WRITE, location));
                    if (methodIs(call, "dev.rjc.runtime.RjcIntVector.Slice", "get") || methodIs(call, "dev.rjc.runtime.RjcIntVector.Slice", "size"))
                        return List.of(new OwnershipAnalysis.LoanAccess(splitLoan, OwnershipAnalysis.LoanAccessKind.READ, location));
                }
            }
            if (tree instanceof ExpressionStatementTree statement && statement.getExpression() instanceof MethodInvocationTree)
                return List.of(new OwnershipAnalysis.UnknownEffect("unverified Java call effects", location));
            return List.of(new OwnershipAnalysis.UnknownEffect("unmodeled Java " + tree.getKind(), location));
        }
        List<OwnershipAnalysis.Block> build(MethodTree method) { return build(method, false); }
        List<OwnershipAnalysis.Block> build(MethodTree method, boolean verifiedSubset) {
            Element methodElement = element(method);
            returnKind = methodElement instanceof ExecutableElement executable ? executable.getReturnType().getKind() : TypeKind.ERROR;
            var inputOperations = new ArrayList<OwnershipAnalysis.Op>();
            for (VariableTree parameter : method.getParameters()) {
                Element e = element(parameter);
                if (e != null && ownerType(e.asType().toString())) {
                    String place = name(e, parameter);
                    owners.put(e, place);
                    inputOperations.add(new OwnershipAnalysis.Input(place, line(parameter)));
                }
            }
            var assignments = new java.util.HashMap<Element, java.util.List<AssignmentTree>>();
            new TreePathScanner<Void, Void>() {
                @Override public Void visitAssignment(AssignmentTree node, Void ignored) {
                    Element target = element(node.getVariable());
                    if (target != null && (target.getKind() == ElementKind.LOCAL_VARIABLE || target.getKind() == ElementKind.PARAMETER))
                        reboundLocals.add(target);
                    if (target != null) assignments.computeIfAbsent(target, ignoredTarget -> new ArrayList<>()).add(node);
                    return super.visitAssignment(node, ignored);
                }
                @Override public Void visitClass(ClassTree node, Void ignored) { return null; }
                @Override public Void visitLambdaExpression(LambdaExpressionTree node, Void ignored) { return null; }
            }.scan(path(method.getBody()), null);
            new TreePathScanner<Void, Void>() {
                @Override public Void visitVariable(VariableTree node, Void ignored) {
                    Element e = trees.getElement(getCurrentPath());
                    if (e != null && (e.getKind() == ElementKind.LOCAL_VARIABLE || e.getKind() == ElementKind.RESOURCE_VARIABLE)) {
                        if (ownerType(e.asType().toString())) {
                            Element source = node.getInitializer() instanceof IdentifierTree ? element(node.getInitializer()) : null;
                            if (source != null && owners.containsKey(source) && stable(e) && stable(source)) {
                                owners.put(e, owners.get(source));
                                aliases.add(e);
                            } else owners.put(e, name(e, node));
                        }
                        else if (loanType(e.asType().toString())) {
                            Element source = node.getInitializer() instanceof IdentifierTree ? element(node.getInitializer()) : null;
                            if (source != null && loans.containsKey(source) && stable(e) && stable(source)) {
                                loans.put(e, loans.get(source));
                                loanAliases.add(e);
                            } else loans.put(e, name(e, node));
                        }
                    }
                    return super.visitVariable(node, ignored);
                }
                @Override public Void visitClass(ClassTree node, Void ignored) { return null; }
                @Override public Void visitLambdaExpression(LambdaExpressionTree node, Void ignored) { return null; }
            }.scan(path(method.getBody()), null);
            for (var item : assignments.entrySet()) {
                Element target = item.getKey();
                if (item.getValue().size() != 1 || target.getKind() != ElementKind.LOCAL_VARIABLE) continue;
                Tree declaration = trees.getTree(target);
                AssignmentTree assignment = item.getValue().get(0);
                if (!(declaration instanceof VariableTree variable) || variable.getInitializer() != null
                        || !(assignment.getVariable() instanceof IdentifierTree) || !(assignment.getExpression() instanceof IdentifierTree)) continue;
                Element source = element(assignment.getExpression());
                if (source != null && stable(source) && owners.containsKey(target) && owners.containsKey(source)) {
                    assignedAliases.put(target, source);
                    owners.put(target, owners.get(source));
                } else if (source != null && stable(source) && loans.containsKey(target) && loans.containsKey(source)) {
                    assignedLoanAliases.put(target, source);
                    loans.put(target, loans.get(source));
                }
            }
            int entry = add(List.of(), List.of());
            int line = endLine(method.getBody());
            int exit = add(new TypedControlFlow.Block(List.of(), new TypedControlFlow.Exit(TypedControlFlow.ExitKind.FALLTHROUGH, line)));
            int returning = add(new TypedControlFlow.Block(List.of(), new TypedControlFlow.Exit(TypedControlFlow.ExitKind.RETURN, line)));
            int exceptional = add(new TypedControlFlow.Block(List.of(), new TypedControlFlow.Exit(TypedControlFlow.ExitKind.THROW, line)));
            int body = statements(method.getBody().getStatements(), exit, returning, exceptional, -1, -1);
            if (!verifiedSubset) inputOperations.add(new OwnershipAnalysis.UnknownEffect(
                    "Java ownership, implicit effects and exceptional control flow are incomplete", line(method)));
            blocks.set(entry, new OwnershipAnalysis.Block(inputOperations, List.of(body)));
            return sanitizeUnresolvedLoans();
        }
        private List<OwnershipAnalysis.Block> sanitizeUnresolvedLoans() {
            var known = new java.util.HashSet<String>();
            var pending = new ArrayList<OwnershipAnalysis.Reborrow>();
            for (var block : blocks) for (var op : block.operations()) {
                if (op instanceof OwnershipAnalysis.Borrow borrow) known.add(borrow.id());
                else if (op instanceof OwnershipAnalysis.Reborrow reborrow) pending.add(reborrow);
            }
            boolean changed;
            do {
                changed = false;
                for (var reborrow : pending)
                    if (known.contains(reborrow.parent())) changed |= known.add(reborrow.id());
            } while (changed);
            var result = new ArrayList<OwnershipAnalysis.Block>();
            for (var block : blocks) {
                var ops = new ArrayList<OwnershipAnalysis.Op>();
                for (var op : block.operations()) {
                    if (op instanceof OwnershipAnalysis.LoanAccess access && !known.contains(access.id()))
                        ops.add(new OwnershipAnalysis.UnknownEffect("unresolved loan reference: " + access.id(), access.line()));
                    else if (op instanceof OwnershipAnalysis.End end && !known.contains(end.id()))
                        ops.add(new OwnershipAnalysis.UnknownEffect("unresolved loan reference: " + end.id(), end.line()));
                    else if (op instanceof OwnershipAnalysis.Reborrow reborrow && !known.contains(reborrow.id()))
                        ops.add(new OwnershipAnalysis.UnknownEffect("unresolved reborrow parent: " + reborrow.parent(), reborrow.line()));
                    else ops.add(op);
                }
                result.add(new OwnershipAnalysis.Block(ops, block.successors()));
            }
            return List.copyOf(result);
        }
        private int statements(List<? extends StatementTree> statements, int next, int returning, int exceptional,
                               int breaking, int continuing) {
            int current = next;
            for (int i = statements.size() - 1; i >= 0; i--)
                current = statement(statements.get(i), current, returning, exceptional, breaking, continuing);
            return current;
        }
        private int statement(StatementTree tree, int next, int returning, int exceptional, int breaking, int continuing) {
            if (tree instanceof BlockTree block) return statements(block.getStatements(), next, returning, exceptional, breaking, continuing);
            if (tree instanceof EmptyStatementTree) return next;
            if (tree instanceof IfTree branch) {
                int yes = statement(branch.getThenStatement(), next, returning, exceptional, breaking, continuing);
                int no = branch.getElseStatement() == null ? next : statement(branch.getElseStatement(), next, returning, exceptional, breaking, continuing);
                var effects = booleanCondition(branch.getCondition()) ? List.<OwnershipAnalysis.Op>of()
                        : List.<OwnershipAnalysis.Op>of(new OwnershipAnalysis.MayThrow(exceptional), new OwnershipAnalysis.UnknownEffect("unmodeled branch condition", line(branch.getCondition())));
                return add(effects, List.of(yes, no));
            }
            if (tree instanceof WhileLoopTree loop) {
                int condition = add(List.of(), List.of());
                int body = statement(loop.getStatement(), condition, returning, exceptional, next, condition);
                var effects = booleanCondition(loop.getCondition()) ? List.<OwnershipAnalysis.Op>of()
                        : List.<OwnershipAnalysis.Op>of(new OwnershipAnalysis.MayThrow(exceptional), new OwnershipAnalysis.UnknownEffect("unmodeled loop condition", line(loop.getCondition())));
                blocks.set(condition, new OwnershipAnalysis.Block(effects, List.of(body, next)));
                return condition;
            }
            if (tree instanceof DoWhileLoopTree loop) {
                int condition = add(List.of(), List.of());
                int body = statement(loop.getStatement(), condition, returning, exceptional, next, condition);
                var effects = booleanCondition(loop.getCondition()) ? List.<OwnershipAnalysis.Op>of()
                        : List.<OwnershipAnalysis.Op>of(new OwnershipAnalysis.MayThrow(exceptional), new OwnershipAnalysis.UnknownEffect("unmodeled loop condition", line(loop.getCondition())));
                blocks.set(condition, new OwnershipAnalysis.Block(effects, List.of(body, next)));
                return body;
            }
            if (tree instanceof ForLoopTree loop) {
                int condition = add(List.of(), List.of());
                int update = statements(loop.getUpdate(), condition, returning, exceptional, next, condition);
                int body = statement(loop.getStatement(), update, returning, exceptional, next, update);
                var effects = loop.getCondition() == null || booleanCondition(loop.getCondition()) ? List.<OwnershipAnalysis.Op>of()
                        : List.<OwnershipAnalysis.Op>of(new OwnershipAnalysis.MayThrow(exceptional), new OwnershipAnalysis.UnknownEffect("unmodeled loop condition", line(loop.getCondition())));
                blocks.set(condition, new OwnershipAnalysis.Block(effects, List.of(body, next)));
                return statements(loop.getInitializer(), condition, returning, exceptional, breaking, continuing);
            }
            if (tree instanceof SwitchTree choice) {
                var targets = new ArrayList<Integer>();
                int fallthrough = next;
                var cases = choice.getCases();
                for (int i = cases.size() - 1; i >= 0; i--) {
                    CaseTree branch = cases.get(i);
                    int caseEntry;
                    if (branch.getCaseKind() == CaseTree.CaseKind.STATEMENT)
                        caseEntry = statements(branch.getStatements(), fallthrough, returning, exceptional, next, continuing);
                    else if (branch.getBody() instanceof StatementTree body)
                        caseEntry = statement(body, next, returning, exceptional, next, continuing);
                    else
                        caseEntry = add(List.of(new OwnershipAnalysis.MayThrow(exceptional),
                                new OwnershipAnalysis.UnknownEffect("unmodeled switch rule body", line(branch))), List.of(next));
                    targets.add(caseEntry);
                    fallthrough = caseEntry;
                }
                targets.add(next); // Conservative no-match path, even when a default exists.
                return add(List.of(new OwnershipAnalysis.MayThrow(exceptional),
                        new OwnershipAnalysis.UnknownEffect("switch selector and labels unresolved", line(choice))), targets);
            }
            if (tree instanceof BreakTree jump && jump.getLabel() == null && breaking >= 0)
                return add(List.of(), List.of(breaking));
            if (tree instanceof ContinueTree jump && jump.getLabel() == null && continuing >= 0)
                return add(List.of(), List.of(continuing));
            if (tree instanceof TryTree attempt && (attempt.getFinallyBlock() == null || simpleFinally(attempt.getFinallyBlock()))
                    && resources(attempt) != null) {
                var cleanup = attempt.getFinallyBlock() == null ? List.<StatementTree>of() : attempt.getFinallyBlock().getStatements();
                int normalCleanup = statements(cleanup, next, returning, exceptional, breaking, continuing);
                int returnCleanup = statements(cleanup, returning, returning, exceptional, breaking, continuing);
                int exceptionalCleanup = statements(cleanup, exceptional, returning, exceptional, breaking, continuing);
                int breakCleanup = breaking < 0 ? -1 : statements(cleanup, breaking, returning, exceptional, breaking, continuing);
                int continueCleanup = continuing < 0 ? -1 : statements(cleanup, continuing, returning, exceptional, breaking, continuing);
                int throwTarget = exceptionalCleanup;
                if (!attempt.getCatches().isEmpty()) {
                    var targets = new ArrayList<Integer>();
                    for (CatchTree handler : attempt.getCatches())
                        targets.add(statement(handler.getBlock(), normalCleanup, returnCleanup, exceptionalCleanup, breakCleanup, continueCleanup));
                    targets.add(exceptionalCleanup);
                    throwTarget = add(List.of(new OwnershipAnalysis.UnknownEffect("exception type and catch selection unresolved", line(attempt))), targets);
                }
                var resourceList = resources(attempt);
                var cache = new java.util.HashMap<CleanupKey, Integer>();
                int last = resourceList.size() - 1;
                int normalClose = closeResources(resourceList, last, normalCleanup, throwTarget, cache);
                int returnClose = closeResources(resourceList, last, returnCleanup, throwTarget, cache);
                int throwClose = closeResources(resourceList, last, throwTarget, throwTarget, cache);
                int breakClose = breaking < 0 ? -1 : closeResources(resourceList, last, breakCleanup, throwTarget, cache);
                int continueClose = continuing < 0 ? -1 : closeResources(resourceList, last, continueCleanup, throwTarget, cache);
                int current = statement(attempt.getBlock(), normalClose, returnClose, throwClose, breakClose, continueClose);
                for (int i = last; i >= 0; i--) {
                    var resource = resourceList.get(i);
                    int initializationFailure = closeResources(resourceList, i - 1, throwTarget, throwTarget, cache);
                    current = add(new TypedControlFlow.Block(List.of(),
                            new TypedControlFlow.Invoke(current, initializationFailure, resource.initialization())));
                }
                return current;
            }
            if (tree instanceof ThrowTree thrown)
                return add(List.of(new OwnershipAnalysis.MayThrow(exceptional),
                        new OwnershipAnalysis.UnknownEffect("unmodeled thrown expression", line(thrown))), List.of(exceptional));
            if (tree instanceof ReturnTree ret) {
                var ops = new ArrayList<OwnershipAnalysis.Op>();
                if (ret.getExpression() != null) {
                    boolean pureReturn = purePrimitive(ret.getExpression()) && returnKind.isPrimitive();
                    if (!pureReturn) ops.add(new OwnershipAnalysis.MayThrow(exceptional));
                    Element value = element(ret.getExpression());
                    OwnershipAnalysis.Op read = readOperation(ret.getExpression(), line(ret));
                    if (read != null) {
                        ops.add(read);
                        if (!returnKind.isPrimitive())
                            ops.add(new OwnershipAnalysis.UnknownEffect("return conversion and boxing unresolved", line(ret)));
                    }
                    else if (!pureReturn) ops.add(new OwnershipAnalysis.UnknownEffect(owners.containsKey(value) || loans.containsKey(value)
                            ? "returned ownership or lifetime is not verified"
                            : purePrimitive(ret.getExpression()) ? "return conversion and boxing unresolved" : "unmodeled return value", line(ret)));
                }
                return add(ops, List.of(returning));
            }
            if (tree instanceof ExpressionStatementTree statement
                    && statement.getExpression() instanceof MethodInvocationTree call
                    && methodIs(call, "dev.rjc.runtime.RjcConsole", "printInt")
                    && call.getArguments().size() == 1) {
                var effects = new ArrayList<OwnershipAnalysis.Op>();
                effects.add(new OwnershipAnalysis.MayThrow(exceptional));
                OwnershipAnalysis.Op read = readOperation(call.getArguments().getFirst(), line(call));
                if (read != null) effects.add(read);
                else if (!purePrimitiveArguments(call.getArguments()))
                    effects.add(new OwnershipAnalysis.UnknownEffect("unverified strict console argument", line(call)));
                effects.add(new OwnershipAnalysis.MayThrow(exceptional));
                return add(effects, List.of(next));
            }
            ExpressionTree consumedExpression = switch (tree) {
                case VariableTree variable when primitiveLocal(element(variable)) -> variable.getInitializer();
                case ExpressionStatementTree statement -> statement.getExpression();
                default -> null;
            };
            IdentifierTree consumed = contracts.consumedBuffer(consumedExpression, this::element);
            if (consumed != null && owners.containsKey(element(consumed))
                    && consumedExpression instanceof MethodInvocationTree call
                    && purePrimitive(call.getArguments().get(1))) {
                String place = owners.get(element(consumed));
                // Failure before entry leaves the obligation with the caller. A read failure
                // after entry closes the buffer before unwinding to the caller.
                return add(List.of(new OwnershipAnalysis.MayThrow(exceptional),
                        new OwnershipAnalysis.Access(place, OwnershipAnalysis.AccessKind.RELEASE, line(call)),
                        new OwnershipAnalysis.MayThrow(exceptional)), List.of(next));
            }
            var lowered = operation(tree);
            // A declaration with no initializer has no expression to evaluate.
            boolean verifiedClose = tree instanceof ExpressionStatementTree expression
                    && expression.getExpression() instanceof MethodInvocationTree call && trustedNoThrowClose(call);
            if (!lowered.isEmpty() && !(lowered.size() == 1 && lowered.get(0) instanceof OwnershipAnalysis.Declare) && !verifiedClose) {
                return add(new TypedControlFlow.Block(List.of(), new TypedControlFlow.Invoke(next, exceptional, lowered)));
            }
            return add(new TypedControlFlow.Block(lowered, new TypedControlFlow.Goto(next)));
        }
        private boolean simpleFinally(BlockTree block) {
            for (StatementTree tree : block.getStatements()) {
                if (!(tree instanceof ExpressionStatementTree statement)
                        || !(statement.getExpression() instanceof MethodInvocationTree call)
                        || !(call.getMethodSelect() instanceof MemberSelectTree select)
                        || !call.getArguments().isEmpty()) return false;
                Element receiver = element(select.getExpression());
                if (!(owners.containsKey(receiver) && ownerClose(call))
                        && !(loans.containsKey(receiver) && loanClose(call))) return false;
            }
            return true;
        }

        private record Resource(List<OwnershipAnalysis.Op> initialization, OwnershipAnalysis.Op close, boolean closeCannotFailWhenValid) {}
        private record CleanupKey(int index, int normal, int exceptional) {}

        /** Returns null if a resource cannot be modeled using the known runtime operations. */
        private List<Resource> resources(TryTree tree) {
            var resources = new ArrayList<Resource>();
            for (Tree resource : tree.getResources()) {
                Element variable = element(resource);
                int location = line(resource);
                List<OwnershipAnalysis.Op> initialization;
                if (resource instanceof VariableTree declaration) {
                    initialization = operation(declaration);
                    if (initialization.isEmpty() || initialization.stream().anyMatch(OwnershipAnalysis.UnknownEffect.class::isInstance)) return null;
                } else if (resource instanceof IdentifierTree && owners.containsKey(variable)) {
                    initialization = List.of(new OwnershipAnalysis.Access(owners.get(variable), OwnershipAnalysis.AccessKind.READ, location));
                } else if (resource instanceof IdentifierTree && loans.containsKey(variable)) {
                    initialization = List.of(new OwnershipAnalysis.LoanAccess(loans.get(variable), OwnershipAnalysis.LoanAccessKind.READ, location));
                } else return null;
                OwnershipAnalysis.Op close;
                if (owners.containsKey(variable)) close = variable.asType().toString().equals("dev.rjc.runtime.RjcOwnedBuffer")
                        ? new OwnershipAnalysis.CloseIfOwned(owners.get(variable), location)
                        : new OwnershipAnalysis.Access(owners.get(variable), OwnershipAnalysis.AccessKind.RELEASE, location);
                else if (loans.containsKey(variable)) close = new OwnershipAnalysis.End(loans.get(variable), location);
                else return null;
                resources.add(new Resource(initialization, close, trustedNoThrowClose(variable)));
            }
            return resources;
        }

        private int closeResources(List<Resource> resources, int index, int normal, int exceptional,
                                   java.util.Map<CleanupKey, Integer> cache) {
            if (index < 0) return normal;
            var key = new CleanupKey(index, normal, exceptional);
            Integer existing = cache.get(key);
            if (existing != null) return existing;
            int next = closeResources(resources, index - 1, normal, exceptional, cache);
            int failure = closeResources(resources, index - 1, exceptional, exceptional, cache);
            var resource = resources.get(index);
            var close = List.of(resource.close());
            int block = resource.closeCannotFailWhenValid()
                    ? add(new TypedControlFlow.Block(close, new TypedControlFlow.Goto(next)))
                    : add(new TypedControlFlow.Block(List.of(), new TypedControlFlow.Invoke(next, failure, close)));
            cache.put(key, block);
            return block;
        }
    }
}
