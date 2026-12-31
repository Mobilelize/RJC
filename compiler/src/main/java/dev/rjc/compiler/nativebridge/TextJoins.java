package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.ArrayAccessTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.type.TypeMirror;

import dev.rjc.compiler.nativebridge.NativeIr.Constant;
import dev.rjc.compiler.nativebridge.NativeIr.Expr;
import dev.rjc.compiler.nativebridge.NativeIr.Local;
import dev.rjc.compiler.nativebridge.NativeIr.Read;
import dev.rjc.compiler.nativebridge.NativeIr.RustValue;
import dev.rjc.compiler.nativebridge.NativeIr.Signature;
import dev.rjc.compiler.nativebridge.NativeIr.StaticCall;
import dev.rjc.compiler.nativebridge.NativeIr.Text;

/**
 * Java's {@code +} on Strings. A joined text is a new Rust String, made in one allocation from its parts (text_join.rs).
 *
 * <p>A Java String is a {@code &str} in native code, a view of a text that something else owns. A variable that is assigned a new
 * text later, as {@code s} in {@code s += x}, has no such owner: it is a Rust String itself. This class finds those variables,
 * and the methods that give a new text back. When in doubt a variable owns its text, which costs a copy and is never wrong;
 * rustc checks every view.
 */
final class TextJoins {
    /** The prefix of the functions; the number of parts follows. */
    static final String JOIN = "__rjc_join_", APPEND = "__rjc_append_";
    private static final String STRING = "java.lang.String", RUST_STRING = "dev.rjc.rust.alloc.string.RustString";

    /** Variables of which some value is a new text, and of those the ones that own their text. */
    private final Set<Element> fresh = new HashSet<>(), owned = new HashSet<>();
    private final Set<Tree> scanned = new HashSet<>();
    private final Map<ExecutableElement, Boolean> gives = new HashMap<>();
    /** The methods that Java calls: they give a String of their own. */
    private Set<ExecutableElement> entries = Set.of();

    void entries(Set<ExecutableElement> entries) { this.entries = entries; }

    boolean entry(ExecutableElement method) { return entries.contains(method); }

    static boolean text(TypeMirror type) { return type != null && type.toString().equals(STRING); }

    /** Whether the variable of a method that was scanned is a Rust String, not a view. */
    boolean owns(Element variable) { return owned.contains(variable); }

    /** Whether some text that the method returns is new, so that no parameter owns it. */
    boolean gives(ExecutableElement method, MethodTree body, Function<Tree, Element> element, Function<Tree, TypeMirror> types) {
        var known = gives.get(method);
        if (known != null) return known;
        scan(body, element, types);
        boolean[] found = {false};
        new TreeScanner<Void, Void>() {
            @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Void ignored) { return null; }
            @Override public Void visitReturn(ReturnTree result, Void ignored) {
                found[0] |= touches(result.getExpression(), fresh::contains, element, types);
                return super.visitReturn(result, ignored);
            }
        }.scan(body, null);
        gives.put(method, found[0]);
        return found[0];
    }

    void scan(MethodTree method, Function<Tree, Element> element, Function<Tree, TypeMirror> types) {
        if (!scanned.add(method)) return;
        var values = new LinkedHashMap<Element, List<ExpressionTree>>();
        var assigned = new HashSet<Element>();
        boolean[] writes = {false};
        new TreeScanner<Void, Void>() {
            private void value(Element variable, ExpressionTree value) {
                if (variable != null && text(variable.asType())) values.computeIfAbsent(variable, ignored -> new ArrayList<>()).add(value);
            }

            @Override public Void visitVariable(VariableTree declaration, Void ignored) {
                if (declaration.getInitializer() != null && !declaration.getName().isEmpty()) value(element.apply(declaration), declaration.getInitializer());
                return super.visitVariable(declaration, ignored);
            }

            @Override public Void visitEnhancedForLoop(com.sun.source.tree.EnhancedForLoopTree repeat, Void ignored) {
                // A text of an array that may be this method's own, or that a collection gives to one step of the loop.
                if (element.apply(repeat.getVariable()) instanceof Element each && text(each.asType())) fresh.add(element.apply(repeat.getVariable()));
                return super.visitEnhancedForLoop(repeat, ignored);
            }

            @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                writes[0] |= bare(write.getVariable()) instanceof ArrayAccessTree && (text(types.apply(write.getVariable())) || record(types.apply(write.getVariable())));
                if (JavaScalarControlFlow.thisField(bare(write.getVariable()))) assigned.add(element.apply(bare(write.getVariable())));
                if (bare(write.getVariable()) instanceof IdentifierTree name) {
                    assigned.add(element.apply(name));
                    value(element.apply(name), write.getExpression());
                }
                return super.visitAssignment(write, ignored);
            }

            @Override public Void visitCompoundAssignment(CompoundAssignmentTree write, Void ignored) {
                if (bare(write.getVariable()) instanceof IdentifierTree name && text(element.apply(name).asType())) {
                    assigned.add(element.apply(name));
                    fresh.add(element.apply(name));
                }
                return super.visitCompoundAssignment(write, ignored);
            }
        }.scan(method, null);
        for (int before = -1; before < fresh.size(); ) {
            before = fresh.size();
            values.forEach((variable, given) -> {
                if (given.stream().anyMatch(value -> touches(value, fresh::contains, element, types))) fresh.add(variable);
            });
        }
        assigned.stream().filter(fresh::contains).forEach(owned::add);
        // s = p.name(); p = other: the text of a record whose variable gets another one is a copy.
        values.forEach((variable, given) -> {
            if (given.stream().anyMatch(value -> reads(value, name -> name != null && record(name.asType()) && assigned.contains(name), element))) owned.add(variable);
        });
        // t = a[i]; a[i] = a[j]; a[j] = t: the text of an array whose elements change is a copy.
        if (writes[0]) {
            values.forEach((variable, given) -> {
                if (given.stream().anyMatch(TextJoins::ofArray)) owned.add(variable);
            });
        }
        // Another name for a text that changes later is a copy, as Java's name keeps the old text.
        for (int before = -1; before < owned.size(); ) {
            before = owned.size();
            values.forEach((variable, given) -> {
                if (given.stream().anyMatch(value -> reads(value, owned::contains, element))) owned.add(variable);
            });
        }
    }

    private static boolean record(TypeMirror type) {
        return type instanceof javax.lang.model.type.DeclaredType declared && declared.asElement().getKind() == javax.lang.model.element.ElementKind.RECORD;
    }

    /** An element of an array, or the text of a record in one. */
    private static boolean ofArray(ExpressionTree value) {
        boolean[] found = {false};
        new TreeScanner<Void, Void>() {
            @Override public Void visitArrayAccess(ArrayAccessTree access, Void ignored) {
                found[0] = true;
                return null;
            }
        }.scan(value, null);
        return found[0];
    }

    private static boolean reads(ExpressionTree value, Predicate<Element> variables, Function<Tree, Element> element) {
        boolean[] found = {false};
        new TreeScanner<Void, Void>() {
            @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                found[0] |= variables.test(element.apply(name));
                return null;
            }

            @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
                found[0] |= JavaScalarControlFlow.thisField(select) && variables.test(element.apply(select));
                return super.visitMemberSelect(select, ignored);
            }
        }.scan(value, null);
        return found[0];
    }

    /** Whether a new text is made anywhere in the value, or a variable that has one is read. */
    private static boolean touches(ExpressionTree value, Predicate<Element> variables, Function<Tree, Element> element, Function<Tree, TypeMirror> types) {
        if (value == null) return false;
        boolean[] found = {reads(value, variables, element)};
        new TreeScanner<Void, Void>() {
            @Override public Void visitBinary(BinaryTree both, Void ignored) {
                found[0] |= joins(both, types);
                return super.visitBinary(both, ignored);
            }

            // An element of a String[], which may be this method's own.
            @Override public Void visitArrayAccess(ArrayAccessTree access, Void ignored) {
                found[0] |= text(types.apply(access));
                return super.visitArrayAccess(access, ignored);
            }

            @Override public Void visitNewClass(com.sun.source.tree.NewClassTree creation, Void ignored) {
                found[0] |= text(types.apply(creation));
                return super.visitNewClass(creation, ignored);
            }

            @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                if (element.apply(call) instanceof ExecutableElement target && text(target.getReturnType())) {
                    found[0] |= JavaTexts.makes(target);
                    // The text of a collection, a record or a number.
                    found[0] |= target.getSimpleName().contentEquals("toString") && call.getMethodSelect() instanceof MemberSelectTree select && !text(types.apply(select.getExpression()));
                    String owner = target.getEnclosingElement().toString();
                    // A method of the program, of a Rust file or of another JAR; and the text of a RustString without a name.
                    found[0] |= !owner.startsWith("java.") && !owner.startsWith("dev.rjc.") || converts(target) || target.getSimpleName().contentEquals("getMessage")
                            || target.getSimpleName().contentEquals("asStr") && call.getMethodSelect() instanceof MemberSelectTree select
                                    && bare(select.getExpression()) instanceof MethodInvocationTree;
                }
                // A String that a collection gives away, or one of a collection that a field or a call gives: its place ends with the method.
                if (element.apply(call) instanceof ExecutableElement target && !text(target.getReturnType()) && text(types.apply(call)) && target.getEnclosingElement().toString().startsWith("java.util.")
                        && call.getMethodSelect() instanceof MemberSelectTree select) {
                    found[0] |= !(bare(select.getExpression()) instanceof IdentifierTree) || target.getSimpleName().toString().matches("(remove|poll|pop|put|replace|merge|compute).*");
                }
                return super.visitMethodInvocation(call, ignored);
            }
        }.scan(value, null);
        return found[0];
    }

    static ExpressionTree bare(ExpressionTree expression) {
        while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
        return expression;
    }

    /** A + that joins texts. */
    static boolean joins(Tree expression, Function<Tree, TypeMirror> types) {
        return expression instanceof BinaryTree both && both.getKind() == Tree.Kind.PLUS && text(types.apply(both));
    }

    /** {@code String.valueOf(x)}, {@code Integer.toString(x)} and the others of a primitive: the text that {@code "" + x} has. */
    static boolean converts(ExecutableElement target) {
        if (target.getParameters().size() != 1 || !target.getModifiers().contains(javax.lang.model.element.Modifier.STATIC)) return false;
        String given = target.getParameters().getFirst().asType().toString();
        return switch (target.getEnclosingElement() + "." + target.getSimpleName()) {
            case "java.lang.String.valueOf" -> Set.of("int", "long", "char", "boolean", "float", "double").contains(given);
            case "java.lang.Integer.toString", "java.lang.Long.toString", "java.lang.Short.toString", "java.lang.Byte.toString",
                    "java.lang.Character.toString", "java.lang.Boolean.toString", "java.lang.Float.toString", "java.lang.Double.toString" ->
                    // Character.toString(int) takes a code point.
                    !(target.getEnclosingElement().toString().equals("java.lang.Character") && given.equals("int"));
            default -> false;
        };
    }

    private static final Set<String> BOXES = Set.of("java.lang.Integer", "java.lang.Long", "java.lang.Short", "java.lang.Byte", "java.lang.Character",
            "java.lang.Boolean", "java.lang.Float", "java.lang.Double");
    private static final String NOT_JOINED = "+ joins Strings, RustStrings, numbers, chars, booleans, records and collections in native code, not %s: join what it holds, or use Fmt.format";

    /**
     * The parts that {@code +} joins, from left to right; constants beside each other become one.
     *
     * @param lower the value of an expression
     * @param local the local that an expression names, else null
     */
    static List<Expr> parts(ExpressionTree whole, Function<ExpressionTree, Expr> lower, Function<ExpressionTree, Local> local,
                            Function<Tree, TypeMirror> types, BiFunction<Tree, String, ? extends IllegalArgumentException> diagnostic) {
        var parts = new ArrayList<Expr>();
        var constant = new StringBuilder();
        var leaves = new ArrayList<ExpressionTree>();
        leaves(whole, types, leaves);
        for (var leaf : leaves) {
            if (leaf.getKind() == Tree.Kind.NULL_LITERAL) throw diagnostic.apply(leaf, "a text in native code is never null");
            // A char literal may be half of a pair whose other half is the next part.
            if (leaf.getKind() == Tree.Kind.CHAR_LITERAL) {
                constant.append(((com.sun.source.tree.LiteralTree) leaf).getValue());
                continue;
            }
            Expr part;
            var type = types.apply(leaf);
            if (type != null && !type.getKind().isPrimitive() && !text(type) && !type.toString().equals(RUST_STRING) && !BOXES.contains(type.toString()) && JavaTexts.type(type.toString()) == null
                    && !record(type) && !(type instanceof javax.lang.model.type.DeclaredType declared && JavaCollections.owner(declared.asElement().toString()) != null)) {
                throw diagnostic.apply(leaf, NOT_JOINED.formatted(type));
            }
            if (type != null && type.toString().equals(RUST_STRING)) {
                var named = local.apply(leaf);
                part = RustRegionSource.textOf(named != null ? new Read(named) : lower.apply(leaf));
            } else {
                part = lower.apply(leaf);
            }
            if (part instanceof Text own) {
                constant.append(own.value());
            } else if (part instanceof Constant own) {
                constant.append(own.type() == Primitive.U16 && own.value() instanceof Number unit ? String.valueOf((char) unit.intValue()) : String.valueOf(own.value()));
            } else {
                part = JavaCollections.shown(part);
                if (!part.type().equals(Text.TYPE) && !(part.type() instanceof RustValue held && held.rust().matches("&?Rjc(List|Map|Queue|Shared|Entry)<.*")) && !(part.type() instanceof Primitive) && !(part.type() instanceof NativeIr.ValueRecord) && !JavaCollections.boxed(part.type())) {
                    throw diagnostic.apply(leaf, NOT_JOINED.formatted(type));
                }
                constant(constant, parts, leaf, diagnostic);
                // name + next(): the method has the whole object, and may give the field another text.
                if (callsOwn(leaf)) parts.replaceAll(before -> ofField(before) ? RustRegionSource.textOf(RustRegionSource.copyText(before)) : before);
                parts.add(part);
            }
        }
        constant(constant, parts, whole, diagnostic);
        return parts;
    }

    /** Whether a part is the text in a field, looked at where it is. */
    private static boolean ofField(Expr part) {
        return part.type().equals(Text.TYPE) && part instanceof NativeIr.StaticCall view && view.arguments().size() == 1 && view.arguments().getFirst() instanceof Read read
                && RustRegionSource.member(read.place().base());
    }

    /** Whether an expression may call a method of the object that the code is in. */
    private static boolean callsOwn(ExpressionTree part) {
        boolean[] found = {false};
        new TreeScanner<Void, Void>() {
            @Override public Void visitMethodInvocation(com.sun.source.tree.MethodInvocationTree call, Void ignored) {
                found[0] |= call.getMethodSelect() instanceof IdentifierTree || JavaScalarControlFlow.thisField(call.getMethodSelect());
                return super.visitMethodInvocation(call, ignored);
            }
        }.scan(part, null);
        return found[0];
    }

    private static void constant(StringBuilder constant, List<Expr> parts, Tree at, BiFunction<Tree, String, ? extends IllegalArgumentException> diagnostic) {
        if (constant.isEmpty()) return;
        try {
            parts.add(new Text(constant.toString()));
        } catch (InvalidIr invalid) {
            throw diagnostic.apply(at, invalid.getMessage());
        }
        constant.setLength(0);
    }

    private static void leaves(ExpressionTree expression, Function<Tree, TypeMirror> types, List<ExpressionTree> leaves) {
        expression = bare(expression);
        if (joins(expression, types)) {
            leaves(((BinaryTree) expression).getLeftOperand(), types, leaves);
            leaves(((BinaryTree) expression).getRightOperand(), types, leaves);
        } else {
            leaves.add(expression);
        }
    }

    /** The joined text: a new String, or the only part when that is a text already. */
    static Expr join(List<Expr> parts) {
        if (parts.isEmpty()) return new Text("");
        if (parts.size() == 1 && parts.getFirst().type().equals(Text.TYPE)) return parts.getFirst();
        return RustRegionSource.textOf(new StaticCall(JOIN + parts.size(), new Signature(RustRegionSource.TEXT_RESULT, parts.stream().map(Expr::type).toList()), parts, true));
    }

    static final RustValue NOTHING = new RustValue("()", "()");

    /** Adds the parts to the end of the String that the local holds; null when a part reads that String, or there is none. */
    static StaticCall append(Local text, List<Expr> parts) {
        if (parts.isEmpty() || parts.stream().anyMatch(part -> RustRegionSource.reads(part, text))) return null;
        var arguments = new ArrayList<Expr>(List.of(new Read(text)));
        arguments.addAll(parts);
        return new StaticCall(APPEND + parts.size(), new Signature(NOTHING, arguments.stream().map(Expr::type).toList()), arguments, true);
    }

    /** Whether a function of this class is called: its arguments are written as they are, and it only reads them. */
    static boolean is(String target) { return target.startsWith(JOIN) || target.startsWith(APPEND); }

    /** The functions that the generated code calls. */
    static void write(StringBuilder generated, Set<String> called) {
        var names = called.stream().filter(TextJoins::is).sorted().toList();
        if (names.isEmpty()) return;
        generated.append("\n").append(RustSources.text("text_join"));
        for (String name : names) {
            boolean joins = name.startsWith(JOIN);
            int count = Integer.parseInt(name.substring((joins ? JOIN : APPEND).length()));
            java.util.function.BiFunction<Function<Integer, String>, String, String> each = (part, between) -> IntStream.range(0, count).boxed().map(part).collect(Collectors.joining(between));
            generated.append("\n#[inline]\nfn ").append(name).append("<").append(each.apply(index -> "P" + index + ": RjcJoined", ", ")).append(">(")
                    .append(joins ? "" : "text: &mut String, ").append(each.apply(index -> "p" + index + ": P" + index, ", ")).append(") -> Result<")
                    .append(joins ? "String" : "()").append(", JavaFault> {\n    __rjc_catch(move || {\n");
            if (joins) generated.append("        let mut joined = String::with_capacity(").append(each.apply(index -> "p" + index + ".most()", " + ")).append(");\n        let text = &mut joined;\n");
            generated.append(each.apply(index -> "        p" + index + ".join(text);\n", "")).append(joins ? "        joined\n" : "").append("    })\n}\n");
        }
    }
}
