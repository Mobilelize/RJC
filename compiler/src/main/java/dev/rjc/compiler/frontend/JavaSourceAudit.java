package dev.rjc.compiler.frontend;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.TryTree;
import com.sun.source.tree.AssertTree;
import com.sun.source.tree.SynchronizedTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.CaseTree;
import com.sun.source.tree.SwitchExpressionTree;
import com.sun.source.tree.YieldTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import com.sun.source.util.TreePath;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.TypeKind;

/** Read-only exploratory inventory of explicit Java allocation syntax. */
public final class JavaSourceAudit {
    private JavaSourceAudit() {}
    public record Allocation(String file, long line, long startOffset, long endOffset, String syntax, String classification) {}
    public record Effect(String file, long line, long startOffset, long endOffset, String syntax, String reason) {}
    public record Result(List<Allocation> allocations, List<Effect> effects, List<String> errors) {
        public Result { allocations = List.copyOf(allocations); effects = List.copyOf(effects); errors = List.copyOf(errors); }
    }

    public static void main(String[] args) {
        int status = run(args, System.out, System.err);
        if (status != 0) System.exit(status);
    }

    static int run(String[] args, java.io.PrintStream out, java.io.PrintStream err) {
        if (args.length == 0) {
            err.println("Usage: JavaSourceAudit [--require-complete] [--classpath=<paths>] [--modulepath=<paths>] <source.java> [source.java ...]");
            return 2;
        }
        try {
            int sourceStart = 0;
            List<Path> classpath = null;
            List<Path> modulepath = null;
            boolean requireComplete = false;
            while (sourceStart < args.length && args[sourceStart].startsWith("--")) {
                String option = args[sourceStart++];
                if (option.startsWith("--classpath=") && classpath == null) classpath = pathList(option.substring("--classpath=".length()));
                else if (option.startsWith("--modulepath=") && modulepath == null) modulepath = pathList(option.substring("--modulepath=".length()));
                else if (option.equals("--require-complete") && !requireComplete) requireComplete = true;
                else throw new IllegalArgumentException("unknown or duplicate option: " + option);
            }
            if (sourceStart == args.length) throw new IllegalArgumentException("at least one source is required");
            Result result = scan(java.util.Arrays.stream(args).skip(sourceStart).map(Path::of).toList(), classpath, modulepath);
            for (Allocation allocation : result.allocations()) {
                out.printf("%s:%d: %s allocation: %s%n", allocation.file(),
                        allocation.line(), allocation.classification(), allocation.syntax());
            }
            for (Effect effect : result.effects()) {
                out.printf("%s:%d: unresolved effect (%s): %s%n", effect.file(),
                        effect.line(), effect.reason(), effect.syntax());
            }
            for (String error : result.errors()) err.println(error);
            if (!result.errors().isEmpty()) return 1;
            if (requireComplete) {
                var issues = dev.rjc.compiler.ir.OwnershipAnalysis.analyzeDeterministic(AuditOwnershipBridge.lower(result));
                for (var issue : issues) err.printf("IR:%d: %s%n", issue.line(), issue.message());
                if (!issues.isEmpty()) return 1;
            }
            return 0;
        } catch (IOException | IllegalStateException | IllegalArgumentException e) {
            err.println("audit failed: " + e.getMessage());
            return 1;
        }
    }

    private static List<Path> pathList(String value) {
        if (value.isEmpty()) throw new IllegalArgumentException("path list must not be empty");
        String[] entries = value.split(java.util.regex.Pattern.quote(java.io.File.pathSeparator), -1);
        if (java.util.Arrays.stream(entries).anyMatch(String::isEmpty))
            throw new IllegalArgumentException("path list must not contain empty entries");
        return java.util.Arrays.stream(entries).map(Path::of).toList();
    }

    public static Result scan(Path source) throws IOException {
        return scan(List.of(source));
    }

    public static Result scan(List<Path> sources) throws IOException {
        return scan(sources, null);
    }

    /** A null classpath uses javac's default; an explicit list replaces it. */
    public static Result scan(List<Path> sources, List<Path> classpath) throws IOException {
        return scan(sources, classpath, null);
    }

    public static Result scan(List<Path> sources, List<Path> classpath, List<Path> modulepath) throws IOException {
        return scan(sources, classpath, modulepath, null);
    }

    public static Result scan(List<Path> sources, List<Path> classpath, List<Path> modulepath, String target) throws IOException {
        if (sources.isEmpty()) throw new IllegalArgumentException("at least one source is required");
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, null, null)) {
            if (classpath != null) files.setLocationFromPaths(javax.tools.StandardLocation.CLASS_PATH, classpath);
            if (modulepath != null) files.setLocationFromPaths(javax.tools.StandardLocation.MODULE_PATH, modulepath);
            var units = files.getJavaFileObjectsFromPaths(sources);
            List<String> options = target == null ? List.of("-proc:none") : List.of("-proc:none", "--release", target);
            var task = (JavacTask) compiler.getTask(null, files, diagnostics, options, null, units);
            Iterable<? extends CompilationUnitTree> parsed = task.parse();
            Trees trees = Trees.instance(task);
            var allocations = new ArrayList<Allocation>();
            var effects = new ArrayList<Effect>();
            for (CompilationUnitTree unit : parsed) {
                new TreePathScanner<Void, Void>() {
                    private void record(com.sun.source.tree.Tree node) {
                        long pos = trees.getSourcePositions().getStartPosition(unit, node);
                        long end = trees.getSourcePositions().getEndPosition(unit, node);
                        long line = pos < 0 ? -1 : unit.getLineMap().getLineNumber(pos);
                        allocations.add(new Allocation(unit.getSourceFile().getName(), line,
                                pos, end, node.toString(), "unresolved"));
                    }
                    private void effect(com.sun.source.tree.Tree node, String reason) {
                        long pos = trees.getSourcePositions().getStartPosition(unit, node);
                        long line = pos < 0 ? -1 : unit.getLineMap().getLineNumber(pos);
                        effects.add(new Effect(unit.getSourceFile().getName(), line, pos,
                                trees.getSourcePositions().getEndPosition(unit, node), node.toString(), reason));
                    }
                    @Override public Void visitNewClass(NewClassTree node, Void unused) {
                        record(node);
                        effect(node, "unknown constructor effects");
                        return super.visitNewClass(node, unused);
                    }
                    @Override public Void visitAssert(AssertTree node, Void unused) {
                        effect(node, "assertion failure allocation and constructor effects unknown");
                        return super.visitAssert(node, unused);
                    }
                    @Override public Void visitSynchronized(SynchronizedTree node, Void unused) {
                        effect(node, "monitor synchronization effects unknown");
                        return super.visitSynchronized(node, unused);
                    }
                    @Override public Void visitMethod(MethodTree node, Void unused) {
                        if (node.getModifiers().getFlags().contains(javax.lang.model.element.Modifier.SYNCHRONIZED))
                            effect(node, "monitor synchronization effects unknown");
                        return super.visitMethod(node, unused);
                    }
                    @Override public Void visitNewArray(NewArrayTree node, Void unused) {
                        record(node); return super.visitNewArray(node, unused);
                    }
                    @Override public Void visitMethodInvocation(MethodInvocationTree node, Void unused) {
                        effect(node, "unknown call effects"); return super.visitMethodInvocation(node, unused);
                    }
                    @Override public Void visitLambdaExpression(LambdaExpressionTree node, Void unused) {
                        effect(node, "lambda allocation and effects unknown"); return super.visitLambdaExpression(node, unused);
                    }
                    @Override public Void visitMemberReference(MemberReferenceTree node, Void unused) {
                        effect(node, "method reference allocation and effects unknown"); return super.visitMemberReference(node, unused);
                    }
                }.scan(unit, null);
            }
            task.analyze();
            for (CompilationUnitTree unit : parsed) {
                new TreePathScanner<Void, Void>() {
                    private void updateEffect(Tree node, String reason) {
                        long pos = trees.getSourcePositions().getStartPosition(unit, node);
                        if (pos >= 0) effects.add(new Effect(unit.getSourceFile().getName(),
                                unit.getLineMap().getLineNumber(pos), pos,
                                trees.getSourcePositions().getEndPosition(unit, node), node.toString(), reason));
                    }
                    private void checkSwitchResult(TreePath switchPath, TreePath expression) {
                        var target = trees.getTypeMirror(switchPath);
                        var value = trees.getTypeMirror(expression);
                        if (target != null && value != null && value.getKind().isPrimitive()
                                && (target.getKind() == TypeKind.DECLARED || target.getKind() == TypeKind.TYPEVAR))
                            updateEffect(expression.getLeaf(), "boxing allocation unknown");
                    }
                    @Override public Void visitCase(CaseTree node, Void unused) {
                        var parent = getCurrentPath().getParentPath();
                        if (parent != null && parent.getLeaf() instanceof SwitchExpressionTree
                                && node.getBody() instanceof ExpressionTree expression)
                            checkSwitchResult(parent, new TreePath(getCurrentPath(), expression));
                        return super.visitCase(node, unused);
                    }
                    @Override public Void visitYield(YieldTree node, Void unused) {
                        TreePath parent = getCurrentPath().getParentPath();
                        while (parent != null && !(parent.getLeaf() instanceof SwitchExpressionTree)) {
                            if (parent.getLeaf() instanceof LambdaExpressionTree || parent.getLeaf() instanceof ClassTree
                                    || parent.getLeaf() instanceof MethodTree) return super.visitYield(node, unused);
                            parent = parent.getParentPath();
                        }
                        if (parent != null) checkSwitchResult(parent, new TreePath(getCurrentPath(), node.getValue()));
                        return super.visitYield(node, unused);
                    }
                    private void checkVolatileAccess(Tree node) {
                        var element = trees.getElement(getCurrentPath());
                        if (element != null && element.getKind() == javax.lang.model.element.ElementKind.FIELD
                                && element.getModifiers().contains(javax.lang.model.element.Modifier.VOLATILE))
                            updateEffect(node, "volatile field access effects unknown");
                    }
                    @Override public Void visitIdentifier(IdentifierTree node, Void unused) {
                        checkVolatileAccess(node);
                        return super.visitIdentifier(node, unused);
                    }
                    @Override public Void visitMemberSelect(MemberSelectTree node, Void unused) {
                        checkVolatileAccess(node);
                        return super.visitMemberSelect(node, unused);
                    }
                    @Override public Void visitEnhancedForLoop(EnhancedForLoopTree node, Void unused) {
                        var type = trees.getTypeMirror(new TreePath(getCurrentPath(), node.getExpression()));
                        if (type instanceof javax.lang.model.type.ArrayType array) {
                            var variable = trees.getElement(new TreePath(getCurrentPath(), node.getVariable()));
                            if (array.getComponentType().getKind().isPrimitive()) {
                                if (variable == null || variable.asType().getKind() == TypeKind.ERROR)
                                    updateEffect(node, "enhanced loop element conversion unresolved");
                                else if (variable.asType().getKind() == TypeKind.DECLARED
                                        || variable.asType().getKind() == TypeKind.TYPEVAR)
                                    updateEffect(node, "boxing allocation unknown");
                            }
                        } else {
                            updateEffect(node, "implicit iterator call effects unknown");
                        }
                        return super.visitEnhancedForLoop(node, unused);
                    }
                    @Override public Void visitTry(TryTree node, Void unused) {
                        for (Tree resource : node.getResources())
                            updateEffect(resource, "implicit resource close effects unknown");
                        return super.visitTry(node, unused);
                    }
                    @Override public Void visitCompoundAssignment(CompoundAssignmentTree node, Void unused) {
                        var type = trees.getTypeMirror(new TreePath(getCurrentPath(), node.getVariable()));
                        if (type != null && type.getKind() == TypeKind.DECLARED) {
                            if (node.getKind() == Tree.Kind.PLUS_ASSIGNMENT && type.toString().equals("java.lang.String"))
                                updateEffect(node, "string concatenation allocation unknown");
                            else if (!type.toString().equals("java.lang.String"))
                                updateEffect(node, "boxing allocation unknown");
                        }
                        return super.visitCompoundAssignment(node, unused);
                    }
                    @Override public Void visitUnary(UnaryTree node, Void unused) {
                        switch (node.getKind()) {
                            case PREFIX_INCREMENT, PREFIX_DECREMENT, POSTFIX_INCREMENT, POSTFIX_DECREMENT -> {
                                var type = trees.getTypeMirror(new TreePath(getCurrentPath(), node.getExpression()));
                                if (type != null && type.getKind() == TypeKind.DECLARED)
                                    updateEffect(node, "boxing allocation unknown");
                            }
                            default -> { }
                        }
                        return super.visitUnary(node, unused);
                    }
                    @Override public Void visitNewArray(NewArrayTree node, Void unused) {
                        var type = trees.getTypeMirror(getCurrentPath());
                        if (type instanceof javax.lang.model.type.ArrayType array && node.getInitializers() != null) {
                            var component = array.getComponentType().getKind();
                            if (component == TypeKind.DECLARED || component == TypeKind.TYPEVAR) {
                                for (ExpressionTree item : node.getInitializers()) {
                                    var value = trees.getTypeMirror(new TreePath(getCurrentPath(), item));
                                    long pos = trees.getSourcePositions().getStartPosition(unit, item);
                                    if (pos >= 0 && value != null && value.getKind().isPrimitive())
                                        effects.add(new Effect(unit.getSourceFile().getName(), unit.getLineMap().getLineNumber(pos), pos,
                                                trees.getSourcePositions().getEndPosition(unit, item),
                                                item.toString(), "boxing allocation unknown"));
                                }
                            }
                        }
                        return super.visitNewArray(node, unused);
                    }
                    private void checkLambdaResult(TreePath lambda, TreePath expression) {
                        var value = trees.getTypeMirror(expression);
                        long pos = trees.getSourcePositions().getStartPosition(unit, expression.getLeaf());
                        if (pos < 0 || value == null || !value.getKind().isPrimitive()) return;
                        String reason = "lambda return boxing unresolved";
                        var target = trees.getTypeMirror(lambda);
                        if (target instanceof javax.lang.model.type.DeclaredType declared
                                && declared.asElement() instanceof javax.lang.model.element.TypeElement type
                                && task.getElements().isFunctionalInterface(type)) {
                            var abstractMethods = task.getElements().getAllMembers(type).stream()
                                    .filter(e -> e instanceof ExecutableElement
                                            && e.getModifiers().contains(javax.lang.model.element.Modifier.ABSTRACT)
                                            && !e.getModifiers().contains(javax.lang.model.element.Modifier.STATIC))
                                    .map(e -> (ExecutableElement) e).toList();
                            if (abstractMethods.size() == 1
                                    && task.getTypes().asMemberOf(declared, abstractMethods.get(0)) instanceof ExecutableType signature) {
                                var result = signature.getReturnType().getKind();
                                if (result.isPrimitive() || result == TypeKind.VOID) return;
                                if (result == TypeKind.DECLARED || result == TypeKind.TYPEVAR)
                                    reason = "boxing allocation unknown";
                            }
                        }
                        effects.add(new Effect(unit.getSourceFile().getName(), unit.getLineMap().getLineNumber(pos), pos,
                                trees.getSourcePositions().getEndPosition(unit, expression.getLeaf()),
                                expression.getLeaf().toString(), reason));
                    }
                    private void checkBoxing(Tree target, ExpressionTree value) {
                        if (target == null || value == null) return;
                        var targetType = trees.getTypeMirror(new TreePath(getCurrentPath(), target));
                        var valueType = trees.getTypeMirror(new TreePath(getCurrentPath(), value));
                        long pos = trees.getSourcePositions().getStartPosition(unit, value);
                        if (pos >= 0 && targetType != null && valueType != null
                                && valueType.getKind().isPrimitive()
                                && (targetType.getKind() == javax.lang.model.type.TypeKind.DECLARED
                                    || targetType.getKind() == javax.lang.model.type.TypeKind.TYPEVAR)) {
                            effects.add(new Effect(unit.getSourceFile().getName(),
                                    unit.getLineMap().getLineNumber(pos), pos, trees.getSourcePositions().getEndPosition(unit, value), value.toString(),
                                    "boxing allocation unknown"));
                        }
                    }
                    @Override public Void visitVariable(VariableTree node, Void unused) {
                        checkBoxing(node.getType(), node.getInitializer());
                        return super.visitVariable(node, unused);
                    }
                    @Override public Void visitAssignment(AssignmentTree node, Void unused) {
                        checkBoxing(node.getVariable(), node.getExpression());
                        return super.visitAssignment(node, unused);
                    }
                    @Override public Void visitTypeCast(TypeCastTree node, Void unused) {
                        checkBoxing(node.getType(), node.getExpression());
                        return super.visitTypeCast(node, unused);
                    }
                    @Override public Void visitConditionalExpression(ConditionalExpressionTree node, Void unused) {
                        var target = trees.getTypeMirror(getCurrentPath());
                        if (target != null && (target.getKind() == TypeKind.DECLARED || target.getKind() == TypeKind.TYPEVAR)) {
                            for (ExpressionTree branch : List.of(node.getTrueExpression(), node.getFalseExpression())) {
                                var type = trees.getTypeMirror(new TreePath(getCurrentPath(), branch));
                                long pos = trees.getSourcePositions().getStartPosition(unit, branch);
                                if (pos >= 0 && type != null && type.getKind().isPrimitive())
                                    effects.add(new Effect(unit.getSourceFile().getName(), unit.getLineMap().getLineNumber(pos), pos,
                                            trees.getSourcePositions().getEndPosition(unit, branch),
                                            branch.toString(), "boxing allocation unknown"));
                            }
                        }
                        return super.visitConditionalExpression(node, unused);
                    }
                    @Override public Void visitReturn(ReturnTree node, Void unused) {
                        if (node.getExpression() != null) {
                            TreePath parent = getCurrentPath().getParentPath();
                            while (parent != null && !(parent.getLeaf() instanceof MethodTree)
                                    && !(parent.getLeaf() instanceof LambdaExpressionTree)) parent = parent.getParentPath();
                            if (parent != null && parent.getLeaf() instanceof LambdaExpressionTree) {
                                checkLambdaResult(parent, new TreePath(getCurrentPath(), node.getExpression()));
                            }
                            if (parent != null && parent.getLeaf() instanceof MethodTree
                                    && trees.getElement(parent) instanceof ExecutableElement method) {
                                var resultType = method.getReturnType();
                                var valueType = trees.getTypeMirror(new TreePath(getCurrentPath(), node.getExpression()));
                                long pos = trees.getSourcePositions().getStartPosition(unit, node.getExpression());
                                if (pos >= 0 && valueType != null && valueType.getKind().isPrimitive()
                                        && (resultType.getKind() == javax.lang.model.type.TypeKind.DECLARED
                                            || resultType.getKind() == javax.lang.model.type.TypeKind.TYPEVAR)) {
                                    effects.add(new Effect(unit.getSourceFile().getName(),
                                            unit.getLineMap().getLineNumber(pos), pos, trees.getSourcePositions().getEndPosition(unit, node.getExpression()), node.getExpression().toString(),
                                            "boxing allocation unknown"));
                                }
                            }
                        }
                        return super.visitReturn(node, unused);
                    }
                    @Override public Void visitLambdaExpression(LambdaExpressionTree node, Void unused) {
                        if (node.getBody() instanceof ExpressionTree expression) {
                            checkLambdaResult(getCurrentPath(), new TreePath(getCurrentPath(), expression));
                        }
                        return super.visitLambdaExpression(node, unused);
                    }
                    private boolean exactArrayArgument(ExecutableElement executable, List<? extends com.sun.source.tree.ExpressionTree> arguments) {
                        var params = executable.getParameters();
                        if (arguments.size() != params.size() || params.isEmpty()) return false;
                        var formal = params.get(params.size() - 1).asType();
                        var actual = trees.getTypeMirror(new TreePath(getCurrentPath(), arguments.get(arguments.size() - 1)));
                        return actual != null && actual.getKind() == javax.lang.model.type.TypeKind.ARRAY
                                && task.getTypes().isSameType(actual, formal);
                    }
                    private void checkVarargsBoxing(ExecutableElement executable, ExecutableType signature, List<? extends ExpressionTree> arguments) {
                        if (!executable.isVarArgs() || signature.getParameterTypes().isEmpty()) return;
                        int fixed = signature.getParameterTypes().size() - 1;
                        var last = signature.getParameterTypes().get(fixed);
                        if (!(last instanceof javax.lang.model.type.ArrayType array)) return;
                        var component = array.getComponentType().getKind();
                        if (component != TypeKind.DECLARED && component != TypeKind.TYPEVAR) return;
                        for (int i = fixed; i < arguments.size(); i++) {
                            ExpressionTree argument = arguments.get(i);
                            var actual = trees.getTypeMirror(new TreePath(getCurrentPath(), argument));
                            long pos = trees.getSourcePositions().getStartPosition(unit, argument);
                            if (pos >= 0 && actual != null && actual.getKind().isPrimitive())
                                effects.add(new Effect(unit.getSourceFile().getName(), unit.getLineMap().getLineNumber(pos), pos,
                                        trees.getSourcePositions().getEndPosition(unit, argument),
                                        argument.toString(), "boxing allocation unknown"));
                        }
                    }
                    @Override public Void visitNewClass(NewClassTree node, Void unused) {
                        var element = trees.getElement(getCurrentPath());
                        var constructedType = trees.getTypeMirror(getCurrentPath());
                        if (element instanceof ExecutableElement constructor
                                && constructedType instanceof javax.lang.model.type.DeclaredType declared
                                && task.getTypes().asMemberOf(declared, constructor) instanceof ExecutableType signature) {
                            checkVarargsBoxing(constructor, signature, node.getArguments());
                            int fixed = constructor.isVarArgs() ? signature.getParameterTypes().size() - 1 : signature.getParameterTypes().size();
                            for (int i = 0; i < Math.min(fixed, node.getArguments().size()); i++) {
                                ExpressionTree argument = node.getArguments().get(i);
                                var actual = trees.getTypeMirror(new TreePath(getCurrentPath(), argument));
                                var formal = signature.getParameterTypes().get(i);
                                long argumentPos = trees.getSourcePositions().getStartPosition(unit, argument);
                                if (argumentPos >= 0 && actual != null && actual.getKind().isPrimitive()
                                        && (formal.getKind() == TypeKind.DECLARED || formal.getKind() == TypeKind.TYPEVAR)) {
                                    effects.add(new Effect(unit.getSourceFile().getName(),
                                            unit.getLineMap().getLineNumber(argumentPos), argumentPos, trees.getSourcePositions().getEndPosition(unit, argument), argument.toString(),
                                            "boxing allocation unknown"));
                                }
                            }
                        }
                        long pos = trees.getSourcePositions().getStartPosition(unit, node);
                        long end = trees.getSourcePositions().getEndPosition(unit, node);
                        if (pos >= 0 && end >= 0 && element instanceof ExecutableElement constructor && constructor.isVarArgs()
                                && !exactArrayArgument(constructor, node.getArguments())) {
                            effects.add(new Effect(unit.getSourceFile().getName(),
                                    unit.getLineMap().getLineNumber(pos), pos, end, node.toString(),
                                    "varargs constructor array allocation unknown"));
                        }
                        return super.visitNewClass(node, unused);
                    }
                    @Override public Void visitMethodInvocation(MethodInvocationTree node, Void unused) {
                        var element = trees.getElement(getCurrentPath());
                        var selectedType = trees.getTypeMirror(new TreePath(getCurrentPath(), node.getMethodSelect()));
                        if (element instanceof ExecutableElement method && selectedType instanceof ExecutableType signature) {
                            String outcome = outcomeVariant(method);
                            if (outcome != null) {
                                updateEffect(node, "RJC outcome " + outcome
                                        + " uses a managed record in the standard library; runtime allocation unresolved");
                            }
                            checkVarargsBoxing(method, signature, node.getArguments());
                            int fixed = method.isVarArgs() ? signature.getParameterTypes().size() - 1 : signature.getParameterTypes().size();
                            for (int i = 0; i < Math.min(fixed, node.getArguments().size()); i++) {
                                ExpressionTree argument = node.getArguments().get(i);
                                var actual = trees.getTypeMirror(new TreePath(getCurrentPath(), argument));
                                var formal = signature.getParameterTypes().get(i);
                                long argumentPos = trees.getSourcePositions().getStartPosition(unit, argument);
                                if (argumentPos >= 0 && actual != null && actual.getKind().isPrimitive()
                                        && (formal.getKind() == TypeKind.DECLARED || formal.getKind() == TypeKind.TYPEVAR)) {
                                    effects.add(new Effect(unit.getSourceFile().getName(),
                                            unit.getLineMap().getLineNumber(argumentPos), argumentPos, trees.getSourcePositions().getEndPosition(unit, argument), argument.toString(),
                                            "boxing allocation unknown"));
                                }
                            }
                        }
                        long pos = trees.getSourcePositions().getStartPosition(unit, node);
                        long end = trees.getSourcePositions().getEndPosition(unit, node);
                        if (pos >= 0 && end >= 0 && element instanceof ExecutableElement method && method.isVarArgs()
                                && !exactArrayArgument(method, node.getArguments())) {
                            effects.add(new Effect(unit.getSourceFile().getName(),
                                    unit.getLineMap().getLineNumber(pos), pos, end, node.toString(),
                                    "varargs array allocation unknown"));
                        }
                        return super.visitMethodInvocation(node, unused);
                    }
                    @Override public Void visitBinary(BinaryTree node, Void unused) {
                        var type = trees.getTypeMirror(getCurrentPath());
                        if (node.getKind() == Tree.Kind.PLUS && type != null
                                && type.toString().equals("java.lang.String")) {
                            long pos = trees.getSourcePositions().getStartPosition(unit, node);
                            if (pos >= 0) effects.add(new Effect(unit.getSourceFile().getName(),
                                    unit.getLineMap().getLineNumber(pos), pos, trees.getSourcePositions().getEndPosition(unit, node), node.toString(),
                                    "string concatenation allocation unknown"));
                        }
                        return super.visitBinary(node, unused);
                    }
                }.scan(unit, null);
            }
            var errors = diagnostics.getDiagnostics().stream()
                    .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                    .map(d -> (d.getSource() == null ? "<compiler>" : d.getSource().getName())
                            + ":" + d.getLineNumber() + ": " + d.getMessage(java.util.Locale.ROOT))
                    .toList();
            return new Result(allocations, effects, errors);
        }
    }

    /** Source-audit inventory of constructors exposed by the shipped outcome API. */
    private static String outcomeVariant(ExecutableElement method) {
        if (!method.getModifiers().contains(javax.lang.model.element.Modifier.STATIC)) return null;
        return switch (method.getEnclosingElement().toString()) {
            case "dev.rjc.rust.core.result.Result" -> switch (method.getSimpleName().toString()) {
                case "ok" -> "Result.Ok";
                case "err" -> "Result.Err";
                default -> null;
            };
            case "dev.rjc.rust.core.option.Option" -> switch (method.getSimpleName().toString()) {
                case "some" -> "Option.Some";
                case "none" -> "Option.None";
                default -> null;
            };
            case "dev.rjc.runtime.IntResult" -> switch (method.getSimpleName().toString()) {
                case "ok" -> "IntResult.Ok";
                case "err" -> "IntResult.Err";
                default -> null;
            };
            default -> null;
        };
    }
}
