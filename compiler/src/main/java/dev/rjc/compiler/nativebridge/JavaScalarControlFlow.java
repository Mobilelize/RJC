package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.BreakTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ContinueTree;
import com.sun.source.tree.DoWhileLoopTree;
import com.sun.source.tree.EmptyStatementTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.ForLoopTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.WhileLoopTree;
import com.sun.source.util.TreeScanner;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import javax.lang.model.element.Element;
import static dev.rjc.compiler.nativebridge.NativeIr.*;
import static dev.rjc.compiler.nativebridge.ScalarFlow.*;

/** Lowers javac-attributed local statements. Javac has already checked definite assignment and reachability. */
final class JavaScalarControlFlow {
    private record Loop(int breakTo, int continueTo) {}

    private final List<Block> blocks = new ArrayList<>();
    private final Map<Element, Local> names;
    private final List<Local> locals = new ArrayList<>();
    private final Function<Tree, Element> element;
    private final BiFunction<ExpressionTree, Map<Element, Local>, Expr> scalar;
    private final BiFunction<Tree, String, IllegalArgumentException> diagnostic;
    private final Primitive resultType;

    JavaScalarControlFlow(Map<Element, Local> parameters, Function<Tree, Element> element,
                          BiFunction<ExpressionTree, Map<Element, Local>, Expr> scalar,
                          BiFunction<Tree, String, IllegalArgumentException> diagnostic, Primitive resultType) {
        names = new LinkedHashMap<>(parameters);
        this.element = element;
        this.scalar = scalar;
        this.diagnostic = diagnostic;
        this.resultType = resultType;
    }

    Graph lower(BlockTree body) {
        var parameters = List.copyOf(names.values());
        new TreeScanner<Void, Void>() {
            @Override public Void visitVariable(VariableTree declaration, Void ignored) {
                var symbol = element.apply(declaration);
                var type = Primitive.from(symbol.asType().getKind());
                if (type == null || !declaration.getModifiers().getAnnotations().isEmpty()) {
                    throw diagnostic.apply(declaration, "scalar control-flow locals require unannotated primitive types");
                }
                var local = new Local("local" + locals.size(), type);
                locals.add(local);
                names.put(symbol, local);
                return null;
            }
        }.scan(body, null);
        int entry = statements(body.getStatements(), -1, null);
        return new Graph(new Signature(resultType, parameters.stream().map(Local::type).toList()),
                parameters, locals, entry, blocks);
    }

    private int statements(List<? extends StatementTree> statements, int next, Loop loop) {
        int entry = next;
        for (var item : statements.reversed()) entry = statement(item, entry, loop);
        return entry;
    }

    private int statement(StatementTree statement, int next, Loop loop) {
        return switch (statement) {
            case BlockTree block -> statements(block.getStatements(), next, loop);
            case EmptyStatementTree ignored -> next;
            case VariableTree declaration -> declaration.getInitializer() == null ? next
                    : store(names.get(element.apply(declaration)), expression(declaration.getInitializer()), next);
            case ExpressionStatementTree operation -> assignment(operation.getExpression(), next);
            case ReturnTree ret -> add(new Return(PrimitiveSemantics.convert(expression(ret.getExpression()), resultType)));
            case IfTree branch -> {
                int onTrue = statement(branch.getThenStatement(), next, loop);
                int onFalse = branch.getElseStatement() == null ? next : statement(branch.getElseStatement(), next, loop);
                yield add(branch(expression(branch.getCondition()), onTrue, onFalse));
            }
            case WhileLoopTree repeat -> repeat(repeat.getCondition(), repeat.getStatement(), next, false);
            case DoWhileLoopTree repeat -> repeat(repeat.getCondition(), repeat.getStatement(), next, true);
            case ForLoopTree repeat -> forLoop(repeat, next);
            case BreakTree stop when loop != null && stop.getLabel() == null -> loop.breakTo();
            case ContinueTree again when loop != null && again.getLabel() == null -> loop.continueTo();
            default -> throw diagnostic.apply(statement, "unsupported primitive control-flow statement");
        };
    }

    private int repeat(ExpressionTree condition, StatementTree body, int next, boolean postTest) {
        int test = reserve();
        int start = statement(body, test, new Loop(next, test));
        blocks.set(test, new Block(List.of(), branch(expression(condition), start, next)));
        return postTest ? start : test;
    }

    private int forLoop(ForLoopTree loop, int next) {
        int test = reserve();
        int update = statements(loop.getUpdate(), test, null);
        int start = statement(loop.getStatement(), update, new Loop(next, update));
        var condition = loop.getCondition() == null ? new Constant(Primitive.BOOL, true) : expression(loop.getCondition());
        blocks.set(test, new Block(List.of(), branch(condition, start, next)));
        return statements(loop.getInitializer(), test, null);
    }

    private static Terminator branch(Expr condition, int yes, int no) {
        if (condition instanceof Constant constant && constant.value() instanceof Boolean known) return new Jump(known ? yes : no);
        return new Branch(condition, yes, no);
    }

    private int assignment(ExpressionTree statement, int next) {
        if (statement instanceof AssignmentTree assignment) {
            return store(destination(assignment.getVariable()), expression(assignment.getExpression()), next);
        }
        if (statement instanceof CompoundAssignmentTree assignment) {
            var local = destination(assignment.getVariable());
            var operator = PrimitiveOperator.fromAssignment(assignment.getKind());
            return store(local, PrimitiveSemantics.binary(operator, new Read(local), expression(assignment.getExpression())), next);
        }
        if (statement instanceof UnaryTree unary) {
            var operator = switch (unary.getKind()) {
                case PREFIX_INCREMENT, POSTFIX_INCREMENT -> PrimitiveOperator.ADD;
                case PREFIX_DECREMENT, POSTFIX_DECREMENT -> PrimitiveOperator.SUBTRACT;
                default -> null;
            };
            if (operator != null) {
                var local = destination(unary.getExpression());
                return store(local, PrimitiveSemantics.binary(operator, new Read(local), new Constant(1)), next);
            }
        }
        throw diagnostic.apply(statement, "expected a primitive local assignment or increment");
    }

    private Local destination(ExpressionTree expression) {
        if (expression instanceof ParenthesizedTree grouped) return destination(grouped.getExpression());
        var local = names.get(element.apply(expression));
        if (!(expression instanceof IdentifierTree) || local == null) {
            throw diagnostic.apply(expression, "assignment target must be a primitive local or parameter");
        }
        return local;
    }

    private Expr expression(ExpressionTree expression) { return scalar.apply(expression, names); }

    private int store(Local local, Expr value, int next) {
        int id = reserve();
        blocks.set(id, new Block(List.of(new Store(local, PrimitiveSemantics.convert(value, (Primitive) local.type()))),
                new Jump(next)));
        return id;
    }

    private int add(Terminator terminator) {
        int id = reserve();
        blocks.set(id, new Block(List.of(), terminator));
        return id;
    }

    private int reserve() {
        int id = blocks.size();
        blocks.add(null);
        return id;
    }
}
