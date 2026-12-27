package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.BreakTree;
import com.sun.source.tree.CaseTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ContinueTree;
import com.sun.source.tree.DoWhileLoopTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.ForLoopTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.SwitchTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.WhileLoopTree;
import com.sun.source.tree.YieldTree;
import com.sun.source.util.TreeScanner;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeMirror;

/**
 * Keeps the counts of Rc, Arc and their Weak, and the borrows of a RefCell, the same in native code and
 * on the JVM.
 *
 * <p>Rust ends a handle at the end of its scope, and the count goes down; it ends a Ref or a RefMut there,
 * and the borrow with it. A JVM object has no such end: there only {@code Mem.drop} and the functions that
 * take the handle count. Where the sources read a count, or a result that depends on one, this class
 * refuses every handle that Rust would end by itself, and where they borrow a RefCell, every such guard,
 * because the next borrow shows it: one left in a nested block, a lambda, a helper or a method of an object; a value used
 * once and not kept; a variable that is written over; and a library function that may drop what it
 * takes. The local of the outer block of a static method lives until its result is made, so nothing
 * can see its end. The check is stricter than needed: it accepts only what it can follow.
 */
final class CountedHandles {
    private static final Set<String> HANDLES = Set.of("dev.rjc.rust.alloc.rc.Rc", "dev.rjc.rust.alloc.rc.RcWeak",
            "dev.rjc.rust.alloc.sync.Arc", "dev.rjc.rust.alloc.sync.ArcWeak");
    private static final String REFCELL = "dev.rjc.rust.core.cell.RefCell";
    private static final String MUTEX = "dev.rjc.rust.std.sync.Mutex", RWLOCK = "dev.rjc.rust.std.sync.RwLock",
            POISON = "dev.rjc.rust.std.sync.PoisonError", TRYLOCK = "dev.rjc.rust.std.sync.TryLockError";
    /** The borrows of a RefCell and the guards of a lock, which end as the handles do. */
    private static final Set<String> GUARDS = Set.of("dev.rjc.rust.core.cell.Ref", "dev.rjc.rust.core.cell.RefMut",
            "dev.rjc.rust.std.sync.MutexGuard", "dev.rjc.rust.std.sync.RwLockReadGuard", "dev.rjc.rust.std.sync.RwLockWriteGuard");
    /** The functions that make a guard, and the types that have them. */
    private static final Set<String> BORROWS = Set.of("borrow", "borrowMut", "tryBorrow", "tryBorrowMut", "lock", "tryLock", "read", "tryRead", "write", "tryWrite"),
            LENDERS = Set.of(REFCELL, MUTEX, RWLOCK);
    private static final String FILE = "dev.rjc.rust.std.fs.File", BUFFERED = "dev.rjc.rust.std.io.BufWriter", LINES = "dev.rjc.rust.std.io.LineWriter";
    /** The writers that pass on at their end what they hold: the end shows in what is written, after a method that Java calls too. */
    private static final Set<String> WRITERS = Set.of(BUFFERED, LINES);
    private static final String STREAM = "dev.rjc.rust.std.net.TcpStream";
    /** The sockets and the pipes of a child, whose end the other side sees. */
    private static final Set<String> SOCKETS = Set.of(STREAM, "dev.rjc.rust.std.net.TcpListener", "dev.rjc.rust.std.net.UdpSocket",
            "dev.rjc.rust.std.process.Child", "dev.rjc.rust.std.process.ChildStdin", "dev.rjc.rust.std.process.ChildStdout", "dev.rjc.rust.std.process.ChildStderr");
    /** The functions that lock a file, whose end gives the lock back. */
    private static final Set<String> LOCKS = Set.of("lock", "lockShared", "tryLock", "tryLockShared");
    /** The functions whose result depends on how many handles there are. */
    private static final Set<String> READERS = Set.of("strongCount", "weakCount", "tryUnwrap", "intoInner", "getMut", "upgrade");
    private static final String POLL = "dev.rjc.rust.core.task.Poll", BOX = "dev.rjc.rust.alloc.boxed.Box";
    /** The values made when they are first read, whose deref lends. */
    private static final Set<String> LAZY = Set.of("dev.rjc.rust.core.cell.LazyCell", "dev.rjc.rust.std.sync.LazyLock");
    private static final String OPTION = "dev.rjc.rust.core.option.Option", RESULT = "dev.rjc.rust.core.result.Result",
            CELL = "dev.rjc.rust.core.cell.Cell", ONCE = "dev.rjc.rust.core.cell.OnceCell", MEM = "dev.rjc.rust.core.mem.Mem";
    /** Functions that take a handle and pass it on, or end it on the JVM too. Any other may drop it unseen. */
    private static final Set<String> KEEPS = Set.of("dev.rjc.rust.std.process.Stdio.from", "dev.rjc.rust.std.process.Child.waitWithOutput", MEM + ".drop", MEM + ".replace", OPTION + ".some", OPTION + ".unwrap", OPTION + ".expect",
            RESULT + ".unwrap", RESULT + ".unwrapErr", RESULT + ".expect", RESULT + ".expectErr", CELL + ".replace", CELL + ".intoInner",
            ONCE + ".set", ONCE + ".intoInner", REFCELL + ".replace", REFCELL + ".intoInner",
            POLL + ".ready", POLL + ".readyValue", BOX + ".from", BOX + ".intoInner",
            MUTEX + ".from", MUTEX + ".intoInner", RWLOCK + ".from", RWLOCK + ".intoInner",
            "dev.rjc.rust.std.sync.MutexGuard.dropPanicking", "dev.rjc.rust.std.sync.RwLockWriteGuard.dropPanicking", "dev.rjc.rust.std.sync.RwLockWriteGuard.downgrade",
            "dev.rjc.rust.std.sync.OnceLock.from", "dev.rjc.rust.std.sync.OnceLock.set", "dev.rjc.rust.std.sync.OnceLock.intoInner", POISON + ".intoInner", TRYLOCK + ".from", TRYLOCK + ".poisonError");
    /** The functions of std::io that keep the reader or writer they take, or give it back. */
    private static final Set<String> IO_KEEPS = Set.of("intoInner", "intoParts", "chain", "take", "bytes", "lines", "split");

    private final Function<Tree, Element> element;
    private final Function<Tree, TypeMirror> type;
    private final BiFunction<Tree, String, UnsupportedJava> unsupported;
    private final Predicate<TypeElement> ofProgram;
    /** Whether a helper method only reads a parameter. */
    private final Predicate<VariableElement> reads;
    /** The types whose end shows: the handles if the sources read a count, the guards if they borrow. */
    private final Set<String> tracked;

    CountedHandles(Function<Tree, Element> element, Function<Tree, TypeMirror> type, BiFunction<Tree, String, UnsupportedJava> unsupported,
                   Predicate<TypeElement> ofProgram, Predicate<VariableElement> reads, Set<String> tracked) {
        this.element = element;
        this.type = type;
        this.unsupported = unsupported;
        this.ofProgram = ofProgram;
        this.reads = reads;
        this.tracked = tracked;
    }

    /** Whether a method has a try. */
    static boolean tries(MethodTree method) {
        boolean[] found = {false};
        new TreeScanner<Void, Void>() {
            @Override public Void visitTry(com.sun.source.tree.TryTree attempt, Void ignored) {
                found[0] = true;
                return null;
            }
        }.scan(method, null);
        return found[0];
    }

    /** Whether a source may use the handles, the guards or the writers at all, by their packages and that of Box, which lends as they do. */
    static boolean uses(CharSequence source) {
        String text = source.toString();
        return text.contains("alloc.rc.") || text.contains("alloc.sync.") || text.contains("core.cell.") || text.contains("alloc.boxed.") || text.contains("std.sync.")
                || text.contains("std.io.") || text.contains("std.fs.") || text.contains("std.net.") || text.contains("std.process.");
    }

    /** Adds the types whose end a source can see: it calls a function whose result depends on a count or a borrow. */
    static void track(CompilationUnitTree unit, Function<Tree, Element> element, Set<String> tracked) {
        new TreeScanner<Void, Void>() {
            @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                see(call);
                return super.visitMethodInvocation(call, ignored);
            }

            @Override public Void visitMemberReference(MemberReferenceTree reference, Void ignored) {
                see(reference);
                return super.visitMemberReference(reference, ignored);
            }

            @Override public Void visitNewClass(NewClassTree creation, Void ignored) {
                if (element.apply(creation) instanceof ExecutableElement made && WRITERS.contains(owner(made))) tracked.addAll(WRITERS);
                return super.visitNewClass(creation, ignored);
            }

            private void see(Tree use) {
                if (!(element.apply(use) instanceof ExecutableElement target)) return;
                String name = target.getSimpleName().toString();
                if (READERS.contains(name) && HANDLES.contains(owner(target))) tracked.addAll(HANDLES);
                if (BORROWS.contains(name) && LENDERS.contains(owner(target))) tracked.addAll(GUARDS);
                if (LOCKS.contains(name) && owner(target).equals(FILE)) tracked.add(FILE);
                if (SOCKETS.contains(owner(target)) || name.equals("spawn") && owner(target).equals("dev.rjc.rust.std.process.Command")) tracked.addAll(SOCKETS);
                if (name.equals("new") && WRITERS.contains(owner(target))) tracked.addAll(WRITERS);
            }
        }.scan(unit, null);
    }

    /**
     * Checks one native method. {@code ends} is whether nothing can read a count or borrow after it, as after a
     * static method that Java calls; a helper's caller and the next call on an object can.
     */
    void check(MethodTree method, boolean ends) {
        if (method.getBody() != null) new Uses(method.getBody(), ends).scan(method.getBody(), null);
    }

    /** {@code pair._0()} of a tuple whose other part has no end that shows: it gives away all that does. */
    private boolean part(ExecutableElement target, ExpressionTree tuple) {
        if (!owner(target).equals("dev.rjc.rust.primitive.Tuple2") || !(type.apply(plain(tuple)) instanceof DeclaredType pair) || pair.getTypeArguments().size() != 2) return false;
        String name = target.getSimpleName().toString();
        return name.equals("_0") && !handle(pair.getTypeArguments().get(1)) || name.equals("_1") && !handle(pair.getTypeArguments().get(0));
    }

    /** {@code stream.byRef()}: the stream lent, whose end closes nothing on the JVM either. */
    private boolean lends(ExpressionTree expression) {
        return expression instanceof MethodInvocationTree call && element.apply(call) instanceof ExecutableElement target
                && target.getSimpleName().contentEquals("byRef") && owner(target).equals(STREAM);
    }

    private static String owner(ExecutableElement target) {
        return target.getEnclosingElement() instanceof TypeElement type ? type.getQualifiedName().toString() : "";
    }

    /** Whether a value of this type holds a handle or a guard whose end shows. A Place is a borrow: its end ends nothing. */
    private boolean handle(TypeMirror mirror) {
        return holds(mirror, tracked, new HashSet<>());
    }

    /** Whether a value of this type holds a file or a writer whose end shows to the program after a method that Java calls. */
    private boolean lasting(TypeMirror mirror) {
        var found = new HashSet<>(tracked);
        found.removeAll(HANDLES);
        found.removeAll(GUARDS);
        return !found.isEmpty() && holds(mirror, found, new HashSet<>());
    }

    private boolean holds(TypeMirror mirror, Set<String> names, Set<Element> seen) {
        if (mirror instanceof ArrayType array) return holds(array.getComponentType(), names, seen);
        if (!(mirror instanceof DeclaredType declared) || !(declared.asElement() instanceof TypeElement held)) return false;
        String name = held.getQualifiedName().toString();
        if (names.contains(name)) return true;
        if (name.equals("dev.rjc.runtime.Place")) return false;
        if (declared.getTypeArguments().stream().anyMatch(argument -> holds(argument, names, seen))) return true;
        return ofProgram.test(held) && seen.add(held) && held.getEnclosedElements().stream()
                .anyMatch(member -> member.getKind() == ElementKind.FIELD && !member.getModifiers().contains(Modifier.STATIC) && holds(member.asType(), names, seen));
    }

    /** Whether the handles of a type are all in values of the library, which Mem.drop takes apart on the JVM. */
    private boolean handles(TypeMirror mirror) {
        return !(mirror instanceof DeclaredType declared) || !(declared.asElement() instanceof TypeElement held)
                || !ofProgram.test(held) && declared.getTypeArguments().stream().allMatch(this::handles);
    }

    private static ExpressionTree plain(ExpressionTree expression) {
        return expression instanceof ParenthesizedTree grouped ? plain(grouped.getExpression()) : expression;
    }

    private boolean names(ExpressionTree expression, Element local) {
        return plain(expression) instanceof IdentifierTree name && local.equals(element.apply(name));
    }

    /** {@code rc.asRef()}, {@code error.getRef()} or {@code lazy.deref()}: a borrow of the value, which Java writes as the value. */
    private boolean borrow(ExpressionTree expression) {
        return expression instanceof MethodInvocationTree call && element.apply(call) instanceof ExecutableElement target
                && (target.getSimpleName().contentEquals("getRef") && owner(target).equals(POISON)
                || target.getSimpleName().contentEquals("asRef") && (HANDLES.contains(owner(target)) || GUARDS.contains(owner(target)) || owner(target).equals(BOX))
                || target.getSimpleName().contentEquals("deref") && LAZY.contains(owner(target)));
    }

    /** The receiver (first, or null for a static method) and the arguments of a call. */
    private List<ExpressionTree> operands(MethodInvocationTree call, ExecutableElement target) {
        var operands = new java.util.ArrayList<ExpressionTree>();
        if (!target.getModifiers().contains(Modifier.STATIC) && call.getMethodSelect() instanceof MemberSelectTree select) operands.add(select.getExpression());
        operands.addAll(call.getArguments());
        return operands;
    }

    private boolean shares(ExecutableElement target, int operand) {
        var intrinsic = RustIntrinsic.find(owner(target), target.getSimpleName().toString(), target.getParameters().size());
        if (intrinsic != null) return RustIntrinsic.shares(intrinsic.rustName, operand);
        int parameter = operand - (target.getModifiers().contains(Modifier.STATIC) ? 0 : 1);
        return parameter >= 0 && parameter < target.getParameters().size() && reads.test(target.getParameters().get(parameter));
    }

    private static boolean takes(ExecutableElement target, int operand) {
        var intrinsic = RustIntrinsic.find(owner(target), target.getSimpleName().toString(), target.getParameters().size());
        return intrinsic != null && intrinsic.moves.moves(operand);
    }

    private static boolean keeps(ExecutableElement target) {
        return HANDLES.contains(owner(target)) || owner(target).startsWith("dev.rjc.rust.std.io.") && IO_KEEPS.contains(target.getSimpleName().toString())
                || KEEPS.contains(owner(target) + "." + target.getSimpleName())
                || owner(target).equals(RESULT) && target.getParameters().size() == 1
                        && Set.of("ok", "err").contains(target.getSimpleName().toString());
    }

    private final class Uses extends TreeScanner<Void, Void> {
        private final BlockTree outer;
        private final boolean ends;
        private final Set<Element> given = new HashSet<>();                                         // parameters of lambdas
        private final Set<Tree> lent = Collections.newSetFromMap(new IdentityHashMap<>());          // borrows in a place that only reads them
        private final Set<Tree> refilled = Collections.newSetFromMap(new IdentityHashMap<>());      // writes to a local that was given away before
        private int lambdas;

        Uses(BlockTree outer, boolean ends) {
            this.outer = outer;
            this.ends = ends;
        }

        @Override public Void visitBlock(BlockTree block, Void ignored) {
            statements(block.getStatements(), block == outer && ends);
            return super.visitBlock(block, ignored);
        }

        @Override public Void visitCase(CaseTree branch, Void ignored) {
            if (branch.getStatements() != null) statements(branch.getStatements(), false);
            return super.visitCase(branch, ignored);
        }

        /** Every handle declared here must be given away here, unless nothing can see its end. */
        private void statements(List<? extends StatementTree> statements, boolean unseen) {
            if (tracked.isEmpty()) return;
            for (int index = 0; index < statements.size(); index++) {
                if (statements.get(index) instanceof VariableTree local && handle(type.apply(local)) && (!unseen || lasting(type.apply(local)))
                        && !ended(statements, index + 1, element.apply(local))) {
                    if (lasting(type.apply(local))) {
                        throw unsupported.apply(local, "Rust ends " + local.getName() + " at the end of this block: it writes what it holds, gives back its lock or closes its socket or pipe, which the"
                                + " JVM does not: end it with Mem.drop(" + local.getName() + ") or intoInner() in this block, on every path");
                    }
                    throw unsupported.apply(local, "Rust ends " + local.getName() + " at the end of this block, and a count or a borrow with it, which the"
                            + " JVM does not see: end it with Mem.drop(" + local.getName() + ") in this block, on every path");
                }
                if (index > 0 && statements.get(index) instanceof ExpressionStatementTree statement && statement.getExpression() instanceof AssignmentTree write
                        && element.apply(write.getVariable()) instanceof Element local && given(statements.subList(0, index), local)) refilled.add(write);
            }
        }

        private boolean given(List<? extends StatementTree> before, Element local) {
            for (int index = before.size() - 1; index >= 0; index--) {
                if (before.get(index) instanceof ExpressionStatementTree statement && statement.getExpression() instanceof AssignmentTree write
                        && local.equals(element.apply(write.getVariable()))) return false;
                if (ended(before.get(index), local)) return true;
            }
            return false;
        }

        @Override public Void visitForLoop(ForLoopTree loop, Void ignored) {
            loop.getInitializer().forEach(this::header);
            return super.visitForLoop(loop, ignored);
        }

        @Override public Void visitEnhancedForLoop(EnhancedForLoopTree loop, Void ignored) {
            header(loop.getVariable());
            return super.visitEnhancedForLoop(loop, ignored);
        }

        private void header(StatementTree statement) {
            if (statement instanceof VariableTree local && handle(type.apply(local))) {
                throw unsupported.apply(local, "a loop variable that holds an Rc, an Arc, a Weak, a borrow of a RefCell, the guard of a lock, a writer, a socket or a child ends unseen by the JVM: declare it in the loop's body");
            }
        }

        @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Void ignored) {
            lambda.getParameters().forEach(parameter -> given.add(element.apply(parameter)));
            lambdas++;
            try {
                return super.visitLambdaExpression(lambda, ignored);
            } finally {
                lambdas--;
            }
        }

        @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
            // A final field or local is written once, so it held nothing before.
            boolean once = element.apply(write.getVariable()) instanceof Element written && written.getModifiers().contains(Modifier.FINAL);
            if (!once && handle(type.apply(write.getVariable())) && !refilled.contains(write)
                    && !(element.apply(write.getVariable()) instanceof Element local && taken(write.getExpression(), local))) {
                throw unsupported.apply(write, "this write ends the handle that was there before, which the JVM does not see: Mem.drop it in the statement before");
            }
            return super.visitAssignment(write, ignored);
        }

        @Override public Void visitExpressionStatement(ExpressionStatementTree statement, Void ignored) {
            var expression = plain(statement.getExpression());
            if (!(expression instanceof AssignmentTree) && handle(type.apply(expression))) throw once(expression);
            return super.visitExpressionStatement(statement, ignored);
        }

        @Override public Void visitNewClass(NewClassTree creation, Void ignored) {
            creation.getArguments().forEach(this::taken);
            return super.visitNewClass(creation, ignored);
        }

        @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
            if (!(element.apply(call) instanceof ExecutableElement target)) return super.visitMethodInvocation(call, ignored);
            if (borrow(call) && !lent.contains(call)) {
                throw unsupported.apply(call, target.getSimpleName() + "() lends the value to one function that only reads it: call that at once, as in shared.asRef().len();"
                        + " a primitive, a text and any other value that Rust copies is read with get(), by LazyCell.force(cell), or taken out");
            }
            if (target.getSimpleName().contentEquals("byRef") && !owner(target).equals(FILE) && !owner(target).equals(STREAM) && call.getMethodSelect() instanceof MemberSelectTree select
                    && holds(type.apply(select.getExpression()), Set.of(FILE, BUFFERED, LINES, STREAM), new HashSet<>())) {
                throw unsupported.apply(call, "the JVM does not tell this value from what byRef lends, so that the end of the one would close the file or the stream, or empty the writer of the other:"
                        + " give the value away and take it back with intoInner");
            }
            var operands = operands(call, target);
            for (int index = 0; index < operands.size(); index++) {
                var operand = plain(operands.get(index));
                boolean part = part(target, operand), moved = part || takes(target, index);
                if (borrow(operand) && !moved && shares(target, index)) lent.add(operand);
                if (operand instanceof LambdaExpressionTree || operand instanceof MemberReferenceTree || lends(operand) || !handle(type.apply(operand))) continue;
                if (!moved) {
                    boolean kept = operand instanceof IdentifierTree || operand instanceof MemberSelectTree || borrow(operand);
                    if (!kept) throw once(operand);
                } else {
                    taken(operand);
                    // The JVM's drop does not look into the fields of an object of the program.
                    if (!part && !keeps(target) || !handles(type.apply(operand))) {
                        throw unsupported.apply(call, target.getSimpleName() + " may end a handle of an Rc or an Arc, a borrow of a RefCell, the guard of a lock, a writer, a socket or a child, inside Rust, which the JVM does not see:"
                                + " take the value apart with isSome, isOk and unwrap, and end it with Mem.drop");
                    }
                }
            }
            return super.visitMethodInvocation(call, ignored);
        }

        /** A value that is given away: it may not be the parameter of a lambda, which only lends it. */
        private void taken(ExpressionTree operand) {
            if (plain(operand) instanceof IdentifierTree name && given.contains(element.apply(name)) && handle(type.apply(name))) {
                throw unsupported.apply(name, name.getName() + " is lent to this lambda: keep " + name.getName() + ".clone()");
            }
        }

        private UnsupportedJava once(Tree expression) {
            return unsupported.apply(expression, "this value holds an Rc, an Arc, a Weak, a borrow of a RefCell, the guard of a lock, a writer, a socket or a child that Rust ends at once, which the JVM does not see:"
                    + " keep it in a local and end it with Mem.drop");
        }

        /** Whether the statements from an index on give the local away before any of them leaves the block. */
        private boolean ended(List<? extends StatementTree> statements, int from, Element local) {
            for (int index = from; index < statements.size(); index++) {
                if (ended(statements.get(index), local)) return true;
                if (leaves(statements.get(index), local)) return false;
            }
            return false;
        }

        private boolean ended(StatementTree statement, Element local) {
            if (statement instanceof BlockTree block) return ended(block.getStatements(), 0, local);
            if (statement instanceof IfTree branch) {
                if (taken(branch.getCondition(), local)) return true;
                Boolean some = asks(branch.getCondition(), local);
                boolean then = ended(branch.getThenStatement(), local);
                boolean otherwise = branch.getElseStatement() != null && ended(branch.getElseStatement(), local);
                // The empty Option has no handle to end, and neither has a Result whose other value is the handle.
                return (then || Boolean.FALSE.equals(some)) && (otherwise || Boolean.TRUE.equals(some)) && (then || otherwise);
            }
            if (statement instanceof ExpressionStatementTree expression) return taken(expression.getExpression(), local);
            if (statement instanceof VariableTree other) return other.getInitializer() != null && (names(other.getInitializer(), local) || taken(other.getInitializer(), local));
            if (statement instanceof ReturnTree exit) return exit.getExpression() != null && (names(exit.getExpression(), local) || taken(exit.getExpression(), local));
            return false;
        }

        /**
         * Whether a condition asks an Option, a Poll or a Result for its handle: true for isSome, false for isNone, the same
         * for isReady and isPending, and for isOk and isErr where only one of the two values holds a handle, else null.
         */
        private Boolean asks(ExpressionTree condition, Element local) {
            var asked = plain(condition);
            if (asked instanceof UnaryTree not && not.getKind() == Tree.Kind.LOGICAL_COMPLEMENT) {
                var inner = asks(not.getExpression(), local);
                return inner == null ? null : !inner;
            }
            if (!(asked instanceof MethodInvocationTree call) || !(call.getMethodSelect() instanceof MemberSelectTree select) || !names(select.getExpression(), local)
                    || !(element.apply(call) instanceof ExecutableElement target)) return null;
            if (owner(target).equals(RESULT) && type.apply(select.getExpression()) instanceof DeclaredType result && result.getTypeArguments().size() == 2) {
                boolean ok = handle(result.getTypeArguments().get(0)), err = handle(result.getTypeArguments().get(1));
                if (ok == err || !Set.of("isOk", "isErr").contains(target.getSimpleName().toString())) return null;
                return target.getSimpleName().contentEquals("isOk") == ok;
            }
            if (owner(target).equals(POLL)) return target.getSimpleName().contentEquals("isReady") ? Boolean.TRUE : target.getSimpleName().contentEquals("isPending") ? Boolean.FALSE : null;
            if (!owner(target).equals(OPTION)) return null;
            return target.getSimpleName().contentEquals("isSome") ? Boolean.TRUE : target.getSimpleName().contentEquals("isNone") ? Boolean.FALSE : null;
        }

        /** Whether evaluating the expression gives the local away in every case. */
        private boolean taken(ExpressionTree expression, Element local) {
            boolean[] found = {false};
            new TreeScanner<Void, Void>() {
                @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Void ignored) {
                    return null;
                }

                @Override public Void visitConditionalExpression(ConditionalExpressionTree choice, Void ignored) {
                    found[0] |= (taken(choice.getTrueExpression(), local) || names(choice.getTrueExpression(), local))
                            && (taken(choice.getFalseExpression(), local) || names(choice.getFalseExpression(), local));
                    return scan(choice.getCondition(), ignored);
                }

                @Override public Void visitBinary(BinaryTree both, Void ignored) {
                    boolean lazy = both.getKind() == Tree.Kind.CONDITIONAL_AND || both.getKind() == Tree.Kind.CONDITIONAL_OR;
                    return lazy ? scan(both.getLeftOperand(), ignored) : super.visitBinary(both, ignored);
                }

                @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                    found[0] |= names(write.getExpression(), local);
                    return super.visitAssignment(write, ignored);
                }

                @Override public Void visitNewClass(NewClassTree creation, Void ignored) {
                    found[0] |= creation.getArguments().stream().anyMatch(argument -> names(argument, local));
                    return super.visitNewClass(creation, ignored);
                }

                @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                    if (element.apply(call) instanceof ExecutableElement target) {
                        var operands = operands(call, target);
                        for (int index = 0; index < operands.size(); index++) found[0] |= names(operands.get(index), local) && (part(target, operands.get(index)) || takes(target, index));
                    }
                    return super.visitMethodInvocation(call, ignored);
                }
            }.scan(expression, null);
            return found[0];
        }

        /** Whether a statement may leave the block it is in while the local still holds a handle. */
        private boolean leaves(StatementTree statement, Element local) {
            if (statement instanceof IfTree branch && Boolean.FALSE.equals(asks(branch.getCondition(), local)) && branch.getElseStatement() == null) return false;
            boolean[] found = {false};
            new TreeScanner<Void, Integer>() {
                @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Integer inside) {
                    return null;
                }

                @Override public Void visitClass(ClassTree type, Integer inside) {
                    return null;
                }

                @Override public Void visitReturn(ReturnTree exit, Integer inside) {
                    found[0] |= lambdas > 0 || !ends || lasting(local.asType());        // else nothing sees it any more
                    return null;
                }

                // As a return: the value is dropped with its block, and nothing of the method sees it any more.
                @Override public Void visitThrow(com.sun.source.tree.ThrowTree exit, Integer inside) {
                    found[0] |= lambdas > 0 || !ends || lasting(local.asType());
                    return null;
                }

                @Override public Void visitYield(YieldTree exit, Integer inside) {
                    found[0] = true;
                    return null;
                }

                @Override public Void visitBreak(BreakTree exit, Integer inside) {
                    found[0] |= inside == 0 || exit.getLabel() != null;
                    return null;
                }

                @Override public Void visitContinue(ContinueTree exit, Integer inside) {
                    found[0] |= inside == 0 || exit.getLabel() != null;
                    return null;
                }

                @Override public Void visitWhileLoop(WhileLoopTree loop, Integer inside) {
                    return super.visitWhileLoop(loop, inside + 1);
                }

                @Override public Void visitDoWhileLoop(DoWhileLoopTree loop, Integer inside) {
                    return super.visitDoWhileLoop(loop, inside + 1);
                }

                @Override public Void visitForLoop(ForLoopTree loop, Integer inside) {
                    return super.visitForLoop(loop, inside + 1);
                }

                @Override public Void visitEnhancedForLoop(EnhancedForLoopTree loop, Integer inside) {
                    return super.visitEnhancedForLoop(loop, inside + 1);
                }

                // A continue in a switch leaves the block around the switch, so the switch counts as no loop.
                @Override public Void visitSwitch(SwitchTree choice, Integer inside) {
                    return super.visitSwitch(choice, inside);
                }
            }.scan(statement, 0);
            return found[0];
        }
    }
}
