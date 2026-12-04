package dev.rjc.compiler.frontend;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.Tree;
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

/** Read-only exploratory inventory of explicit Java allocation syntax. */
public final class JavaSourceAudit {
    private JavaSourceAudit() {}
    public record Allocation(String file, long line, String syntax, String classification) {}
    public record Effect(String file, long line, String syntax, String reason) {}
    public record Result(List<Allocation> allocations, List<Effect> effects, List<String> errors) {
        public Result { allocations = List.copyOf(allocations); effects = List.copyOf(effects); errors = List.copyOf(errors); }
    }

    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("Usage: JavaSourceAudit <source.java>");
            System.exit(2);
        }
        try {
            Result result = scan(Path.of(args[0]));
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
        } catch (IOException | IllegalStateException e) {
            System.err.println("audit failed: " + e.getMessage());
            System.exit(1);
        }
    }

    public static Result scan(Path source) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, null, null)) {
            var units = files.getJavaFileObjectsFromPaths(List.of(source));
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
                        record(node); return super.visitNewClass(node, unused);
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
                    private boolean exactArrayArgument(ExecutableElement executable, List<? extends com.sun.source.tree.ExpressionTree> arguments) {
                        var params = executable.getParameters();
                        if (arguments.size() != params.size() || params.isEmpty()) return false;
                        var formal = params.get(params.size() - 1).asType();
                        var actual = trees.getTypeMirror(new TreePath(getCurrentPath(), arguments.get(arguments.size() - 1)));
                        return actual != null && actual.getKind() == javax.lang.model.type.TypeKind.ARRAY
                                && task.getTypes().isSameType(actual, formal);
                    }
                    @Override public Void visitNewClass(NewClassTree node, Void unused) {
                        var element = trees.getElement(getCurrentPath());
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
                    .map(d -> d.getLineNumber() + ": " + d.getMessage(java.util.Locale.ROOT))
                    .toList();
            return new Result(allocations, effects, errors);
        }
    }
}
