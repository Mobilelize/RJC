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
    public record Allocation(String file, long line, String syntax, String classification) {}
    public record Effect(String file, long line, String syntax, String reason) {}
    public record Result(List<Allocation> allocations, List<Effect> effects, List<String> errors) {
        public Result { allocations = List.copyOf(allocations); effects = List.copyOf(effects); errors = List.copyOf(errors); }
    }

    public static void main(String[] args) {
        if (args.length == 0) {
            System.err.println("Usage: JavaSourceAudit [--classpath=<paths>] [--modulepath=<paths>] <source.java> [source.java ...]");
            System.exit(2);
        }
        try {
            int sourceStart = 0;
            List<Path> classpath = null;
            List<Path> modulepath = null;
            while (sourceStart < args.length && args[sourceStart].startsWith("--")) {
                String option = args[sourceStart++];
                if (option.startsWith("--classpath=") && classpath == null) classpath = pathList(option.substring("--classpath=".length()));
                else if (option.startsWith("--modulepath=") && modulepath == null) modulepath = pathList(option.substring("--modulepath=".length()));
                else throw new IllegalArgumentException("unknown or duplicate option: " + option);
            }
            if (sourceStart == args.length) throw new IllegalArgumentException("at least one source is required");
            Result result = scan(java.util.Arrays.stream(args).skip(sourceStart).map(Path::of).toList(), classpath, modulepath);
            for (Allocation allocation : result.allocations()) {
                System.out.printf("%s:%d: %s allocation: %s%n", allocation.file(),
                        allocation.line(), allocation.classification(), allocation.syntax());
            }
            for (Effect effect : result.effects()) {
                System.out.printf("%s:%d: unresolved effect (%s): %s%n", effect.file(),
                        effect.line(), effect.reason(), effect.syntax());
            }
            for (String error : result.errors()) System.err.println(error);
            if (!result.errors().isEmpty()) System.exit(1);
        } catch (IOException | IllegalStateException | IllegalArgumentException e) {
            System.err.println("audit failed: " + e.getMessage());
            System.exit(1);
        }
    }

    private static List<Path> pathList(String value) {
        if (value.isEmpty()) throw new IllegalArgumentException("path list must not be empty");
        return java.util.Arrays.stream(value.split(java.util.regex.Pattern.quote(java.io.File.pathSeparator), -1))
                .map(Path::of).toList();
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
        if (sources.isEmpty()) throw new IllegalArgumentException("at least one source is required");
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, null, null)) {
            if (classpath != null) files.setLocationFromPaths(javax.tools.StandardLocation.CLASS_PATH, classpath);
            if (modulepath != null) files.setLocationFromPaths(javax.tools.StandardLocation.MODULE_PATH, modulepath);
            var units = files.getJavaFileObjectsFromPaths(sources);
            var task = (JavacTask) compiler.getTask(null, files, diagnostics,
                    List.of("-proc:none"), null, units);
            Iterable<? extends CompilationUnitTree> parsed = task.parse();
            Trees trees = Trees.instance(task);
            var allocations = new ArrayList<Allocation>();
            var effects = new ArrayList<Effect>();
            for (CompilationUnitTree unit : parsed) {
                new TreePathScanner<Void, Void>() {
                    private void record(com.sun.source.tree.Tree node) {
                        long pos = trees.getSourcePositions().getStartPosition(unit, node);
                        long line = pos < 0 ? -1 : unit.getLineMap().getLineNumber(pos);
                        allocations.add(new Allocation(unit.getSourceFile().getName(), line,
                                node.toString(), "unresolved"));
                    }
                    private void effect(com.sun.source.tree.Tree node, String reason) {
                        long pos = trees.getSourcePositions().getStartPosition(unit, node);
                        long line = pos < 0 ? -1 : unit.getLineMap().getLineNumber(pos);
                        effects.add(new Effect(unit.getSourceFile().getName(), line, node.toString(), reason));
                    }
                    @Override public Void visitNewClass(NewClassTree node, Void unused) {
                        record(node);
                        effect(node, "unknown constructor effects");
                        return super.visitNewClass(node, unused);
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
                    @Override public Void visitNewArray(NewArrayTree node, Void unused) {
                        var type = trees.getTypeMirror(getCurrentPath());
                        if (type instanceof javax.lang.model.type.ArrayType array && node.getInitializers() != null) {
                            var component = array.getComponentType().getKind();
                            if (component == TypeKind.DECLARED || component == TypeKind.TYPEVAR) {
                                for (ExpressionTree item : node.getInitializers()) {
                                    var value = trees.getTypeMirror(new TreePath(getCurrentPath(), item));
                                    long pos = trees.getSourcePositions().getStartPosition(unit, item);
                                    if (pos >= 0 && value != null && value.getKind().isPrimitive())
                                        effects.add(new Effect(unit.getSourceFile().getName(), unit.getLineMap().getLineNumber(pos),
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
                        effects.add(new Effect(unit.getSourceFile().getName(), unit.getLineMap().getLineNumber(pos),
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
                                    unit.getLineMap().getLineNumber(pos), value.toString(),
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
                                    effects.add(new Effect(unit.getSourceFile().getName(), unit.getLineMap().getLineNumber(pos),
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
                                            unit.getLineMap().getLineNumber(pos), node.getExpression().toString(),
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
                                effects.add(new Effect(unit.getSourceFile().getName(), unit.getLineMap().getLineNumber(pos),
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
                                            unit.getLineMap().getLineNumber(argumentPos), argument.toString(),
                                            "boxing allocation unknown"));
                                }
                            }
                        }
                        long pos = trees.getSourcePositions().getStartPosition(unit, node);
                        long end = trees.getSourcePositions().getEndPosition(unit, node);
                        if (pos >= 0 && end >= 0 && element instanceof ExecutableElement constructor && constructor.isVarArgs()
                                && !exactArrayArgument(constructor, node.getArguments())) {
                            effects.add(new Effect(unit.getSourceFile().getName(),
                                    unit.getLineMap().getLineNumber(pos), node.toString(),
                                    "varargs constructor array allocation unknown"));
                        }
                        return super.visitNewClass(node, unused);
                    }
                    @Override public Void visitMethodInvocation(MethodInvocationTree node, Void unused) {
                        var element = trees.getElement(getCurrentPath());
                        var selectedType = trees.getTypeMirror(new TreePath(getCurrentPath(), node.getMethodSelect()));
                        if (element instanceof ExecutableElement method && selectedType instanceof ExecutableType signature) {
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
                                            unit.getLineMap().getLineNumber(argumentPos), argument.toString(),
                                            "boxing allocation unknown"));
                                }
                            }
                        }
                        long pos = trees.getSourcePositions().getStartPosition(unit, node);
                        long end = trees.getSourcePositions().getEndPosition(unit, node);
                        if (pos >= 0 && end >= 0 && element instanceof ExecutableElement method && method.isVarArgs()
                                && !exactArrayArgument(method, node.getArguments())) {
                            effects.add(new Effect(unit.getSourceFile().getName(),
                                    unit.getLineMap().getLineNumber(pos), node.toString(),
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
                                    unit.getLineMap().getLineNumber(pos), node.toString(),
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
}
