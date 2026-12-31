package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeMirror;

/**
 * The types of Java collections of which one collection may have several names: those that are in another collection or in a
 * record, and those that some variable gets from another variable. In native code their values are counted references (RjcShared), so that a
 * change through one name is seen through all, as in Java. It is decided for a type in the whole program, so that no value ever
 * changes its form; a collection of any other type has one owner and no count.
 */
final class JavaShared {
    private final Set<String> shared = new HashSet<>();

    /** Whether values of the type are counted references. */
    boolean contains(TypeMirror type) {
        return !shared.isEmpty() && collection(type) && shared.contains(key(type));
    }

    private static boolean collection(TypeMirror type) {
        return type instanceof DeclaredType declared && declared.asElement() instanceof TypeElement element
                && JavaCollections.type(element.getQualifiedName().toString()) instanceof NativeIr.RustValue rust && JavaCollections.kind(rust) != null;
    }

    /** What two types have in common that are one in native code: List and ArrayList. */
    private static String key(TypeMirror type) {
        type = RustKernelEmitter.Lowering.bound(type);
        if (!(type instanceof DeclaredType declared) || !(declared.asElement() instanceof TypeElement element)) return String.valueOf(type);
        String name = element.getQualifiedName().toString();
        var known = JavaCollections.type(name);
        var arguments = declared.getTypeArguments().stream().map(JavaShared::key).toList();
        if (known == null) return arguments.isEmpty() ? name : name + arguments;
        String rust = known.rust();
        for (int index = 0; index < arguments.size(); index++) rust = rust.replace("{" + index + "}", arguments.get(index));
        return rust;
    }

    /** The collections in the arguments of a type, and in theirs. */
    private void inside(TypeMirror type) {
        type = RustKernelEmitter.Lowering.bound(type);
        if (!(type instanceof DeclaredType declared)) return;
        for (var argument : declared.getTypeArguments()) {
            var item = RustKernelEmitter.Lowering.bound(argument);
            if (collection(item)) shared.add(key(item));
            inside(item);
        }
    }

    /** Reads one class of native code. */
    void scan(Tree type, Function<Tree, Element> element, Function<Tree, TypeMirror> types) {
        new TreeScanner<Void, Void>() {
            private void type(TypeMirror mirror) {
                if (mirror != null) inside(mirror);
            }

            /** A variable gets the collection that another one has. */
            private void given(TypeMirror wanted, ExpressionTree value, boolean returned) {
                if (value == null || wanted == null || !collection(wanted)) return;
                switch (value) {
                    case ParenthesizedTree grouped -> given(wanted, grouped.getExpression(), returned);
                    case ConditionalExpressionTree choice -> {
                        given(wanted, choice.getTrueExpression(), returned);
                        given(wanted, choice.getFalseExpression(), returned);
                    }
                    case AssignmentTree write -> shared.add(key(wanted));
                    default -> {
                        boolean named = value instanceof IdentifierTree || JavaScalarControlFlow.thisField(value);
                        // A method gives its own variable away: that name ends there.
                        if (named && !(returned && element.apply(value) instanceof Element one && one.getKind() == ElementKind.LOCAL_VARIABLE)) shared.add(key(wanted));
                    }
                }
            }

            @Override public Void visitVariable(VariableTree variable, Void ignored) {
                var symbol = element.apply(variable);
                if (symbol != null) {
                    type(symbol.asType());
                    given(symbol.asType(), variable.getInitializer(), false);
                    // A record is copied, and its copies have one collection.
                    if (symbol.getEnclosingElement() != null && symbol.getEnclosingElement().getKind() == ElementKind.RECORD && collection(symbol.asType())) shared.add(key(symbol.asType()));
                }
                return super.visitVariable(variable, ignored);
            }

            @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                given(types.apply(write.getVariable()), write.getExpression(), false);
                return super.visitAssignment(write, ignored);
            }

            @Override public Void visitMethod(MethodTree method, Void ignored) {
                if (method.getReturnType() != null && element.apply(method) instanceof javax.lang.model.element.ExecutableElement symbol) type(symbol.getReturnType());
                return super.visitMethod(method, ignored);
            }

            @Override public Void visitReturn(ReturnTree result, Void ignored) {
                if (result.getExpression() != null) given(types.apply(result.getExpression()), result.getExpression(), true);
                return super.visitReturn(result, ignored);
            }

            @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Void ignored) {
                if (lambda.getBody() instanceof ExpressionTree value) given(types.apply(value), value, false);
                return super.visitLambdaExpression(lambda, ignored);
            }

            @Override public Void visitNewClass(NewClassTree creation, Void ignored) {
                type(types.apply(creation));
                return super.visitNewClass(creation, ignored);
            }

            @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                type(types.apply(call));
                // A field is a second name for what it gets and gives.
                if (element.apply(call) instanceof javax.lang.model.element.ExecutableElement target && target.getEnclosingElement().toString().equals("dev.rjc.runtime.bridge.Fields")) {
                    for (var argument : call.getTypeArguments()) if (collection(types.apply(argument))) shared.add(key(types.apply(argument)));
                }
                return super.visitMethodInvocation(call, ignored);
            }
        }.scan(type, null);
    }

    /** The program's types, for a message. */
    @Override public String toString() { return shared.stream().sorted().collect(Collectors.joining(", ", "shared: ", "")); }

    // Objects of plain classes (JavaIdioms), whose values are counted references too.

    /** A class to the number of its family: classes and interfaces that one variable can hold have one Rust struct. */
    private final java.util.Map<String, String> families = new java.util.HashMap<>();
    /** The fields of the structs, by their name, with the Rust type of the cell. */
    private final java.util.Map<String, java.util.Map<String, String>> fields = new java.util.TreeMap<>();

    void family(String type, String number) {
        families.put(type, number);
        fields.computeIfAbsent(number, ignored -> new java.util.TreeMap<>());
    }

    NativeIr.RustValue object(TypeMirror type) {
        if (families.isEmpty() || !(type instanceof DeclaredType declared)) return null;
        String number = families.get(((TypeElement) declared.asElement()).getQualifiedName().toString());
        return number == null ? null : new NativeIr.RustValue("RjcRef<RjcClass" + number + ">", NativeIr.RustValue.ASSIGNED);
    }

    /** The cell of a field that holds values of a Rust type. */
    static String cell(NativeIr.Type type) {
        return !(type instanceof Primitive primitive) ? "rjc_sync::RjcSlot<" + RustRegionSource.type(type) + ">" : "rjc_sync::atomic::Atomic" + switch (primitive) {
            case BOOL -> "Bool";
            case F32 -> "U32";
            case F64 -> "U64";
            default -> RustRegionSource.type(type).toUpperCase(java.util.Locale.ROOT);
        };
    }

    void field(String rust, String field, String cell) {
        fields.get(rust.replaceAll("\\D", "")).put(field, cell);
    }

    /** The structs. methods: the Rust call for equals, hashCode, compareTo and toString of a family, null for one that has none. */
    void structs(StringBuilder generated, java.util.function.Function<String, String> methods) {
        fields.forEach((number, members) -> {
            String name = "RjcClass" + number;
            generated.append("\n#[allow(non_snake_case, dead_code)]\n#[derive(Default)]\nstruct ").append(name).append(" {\n    kind: i32,\n");
            members.forEach((field, cell) -> generated.append("    ").append(field).append(": ").append(cell).append(",\n"));
            generated.append("}\nimpl RjcClass for ").append(name).append(" {\n");
            for (String method : List.of("Equals", "Hash", "Order", "Text")) {
                String call = methods.apply("rjc" + method + "_" + number);
                if (call == null) continue;
                generated.append("    fn ").append(switch (method) {
                    case "Equals" -> "equal(one: &RjcRef<Self>, other: &RjcRef<Self>) -> bool";
                    case "Hash" -> "hash(one: &RjcRef<Self>) -> i32";
                    case "Order" -> "order(one: &RjcRef<Self>, other: &RjcRef<Self>) -> std::cmp::Ordering";
                    default -> "text(one: &RjcRef<Self>) -> String";
                }).append(" { ").append(call).append(" }\n");
            }
            generated.append("}\n");
            var held = members.entrySet().stream().filter(field -> field.getValue().contains("RjcRef<") || field.getValue().contains("RjcShared<")).map(java.util.Map.Entry::getKey).toList();
            if (held.isEmpty()) return;
            generated.append("impl Drop for ").append(name).append(" {\n    fn drop(&mut self) {\n")
                    // A leaf ends here, without the list of those that wait.
                    .append(held.stream().allMatch(field -> members.get(field).startsWith("rjc_sync::RjcSlot<")) ? "        if " + held.stream().map(field -> "self." + field + ".empty()").collect(Collectors.joining(" && ")) + " {\n            return;\n        }\n" : "")
                    .append("        __rjc_last(Box::new((").append(held.stream().map(field -> "std::mem::take(&mut self." + field + "),").collect(Collectors.joining(" "))).append(")));\n    }\n}\n");
        });
    }

    /** The start of the name of a use of a field: what is done, the field, and how the object is given (place, box or value). */
    static final String FIELD = "__rjc_field ";

    /** Writes a use of a field. object: the place of the object without a borrow. */
    static String field(NativeIr.StaticCall call, java.util.function.IntFunction<String> text, String object) {
        var parts = call.target().split(" ", 5);
        String work = parts[1], field = parts[2], one = switch (parts[3]) {
            case "box" -> "__rjc_held(&" + object + ")?.0";
            case "place" -> object + ".0";
            default -> "one.0";
        };
        boolean two = work.endsWith("2");
        if (two) work = work.substring(0, work.length() - 1);
        int first = 1, count = call.arguments().size();
        var block = new StringBuilder("{ ");
        if (parts[3].equals("value")) block.append("let one = ").append(object).append("; ");
        for (int index = first; index < count; index++) if (!work.equals("fill") && !work.equals("back") || two && index == first) block.append("let given").append(index).append(" = ").append(text.apply(index)).append("; ");
        String cell = one + "." + field;
        block.append(switch (work) {
            case "kind" -> one + ".kind";
            case "get" -> "<" + parts[4] + " as RjcHold>::read(&" + cell + ")";
            case "set" -> "<" + parts[4] + " as RjcHold>::write(&" + cell + ", given1)";
            case "length" -> cell + (count > 1 ? ".at(given1, |row| row.with(|items| Ok(items.len() as i32)))?" : ".with(|items| Ok(items.len() as i32))?");
            case "at" -> cell + (two ? ".at(given1, |row| row.at(given2, |item| Ok(<" + parts[4] + " as RjcHold>::read(item))))?" : ".at(given1, |item| Ok(<" + parts[4] + " as RjcHold>::read(item)))?");
            case "put" -> cell + (two ? ".at(given1, |row| row.at(given2, |item| Ok(<" + parts[4] + " as RjcHold>::write(item, given3))))?" : ".at(given1, |item| Ok(<" + parts[4] + " as RjcHold>::write(item, given2)))?");
            case "fresh" -> two ? "{ " + cell + ".fresh(given1)?; " + cell + ".with(|rows| rows.iter().try_for_each(|row| row.fresh(given2)))? }" : cell + ".fresh(given1)?";
            case "fill" -> two ? "let values = " + (text.apply(2).startsWith("&") ? "" : "&") + text.apply(2) + "; " + cell + ".at(given1, |row| { row.fill(values); Ok(()) })?" : cell + ".fill(" + (text.apply(1).startsWith("&") ? "" : "&") + text.apply(1) + ")";
            case "back" -> cell + ".back(" + (text.apply(1).startsWith("&") ? "" : "&") + text.apply(1) + ")?";
            case "lockOf" -> "if given1 { " + cell + ".enter() } else { " + cell + ".leave() }";
            case "copy" -> two ? cell + ".at(given1, |row| row.copy::<" + parts[4] + ">())?" : cell + ".copy::<" + parts[4] + ">()?";
            default -> throw new IllegalStateException(work);
        });
        return block.append(" }").toString();
    }

    // How a call on such a collection is written.

    /** The start of the name of a call with a collection that is counted: the function, then for each argument how it is given. */
    static final String CALL = "__rjc_shared ";
    private static final List<String> VIEWS = List.of("RjcMap::keys", "RjcMap::values", "RjcMap::entries");

    static boolean is(NativeIr.Type type) { return type instanceof NativeIr.RustValue value && (value.rust().startsWith("RjcShared<") || value.rust().startsWith("RjcRef<")); }

    /** The counted form of a collection. */
    static NativeIr.RustValue of(String rust) {
        String kind = rust.contains("<") ? rust.substring(0, rust.indexOf('<')) : rust;
        String first = switch (kind) {
            case "RjcList" -> "RjcList::new()";
            case "RjcMap" -> "RjcMap::hash()";
            case "RjcBuilder" -> "RjcBuilder::new()";
            default -> "RjcQueue::array()";
        };
        return new NativeIr.RustValue("RjcShared<" + rust + ">", "RjcShared::of(" + first + ")");
    }

    /** The collection in it. */
    static NativeIr.RustValue inside(NativeIr.Type type) {
        var value = (NativeIr.RustValue) type;
        return new NativeIr.RustValue(value.rust().substring("RjcShared<".length(), value.rust().length() - 1), value.initial().substring("RjcShared::of(".length(), value.initial().length() - 1),
                NativeIr.RustValue.Access.OWNED);
    }

    static NativeIr.Expr made(NativeIr.Expr whole) {
        var type = of(((NativeIr.RustValue) whole.type()).rust());
        return new NativeIr.StaticCall("RjcShared::of", new NativeIr.Signature(type, List.of(whole.type())), List.of(whole), false, NativeIr.StaticCall.Moves.ALL);
    }

    /** Whether an argument is a counted collection, or a view of one. */
    static boolean part(NativeIr.Expr argument) {
        return is(argument.type()) || argument instanceof NativeIr.StaticCall view && VIEWS.contains(view.target()) && is(view.arguments().getFirst().type());
    }

    /**
     * A call of which some collection is counted. Java evaluates the arguments first; then each collection is opened for the one
     * call. A call that changes its first collection gets copies of the others, which may be the same one.
     */
    static NativeIr.StaticCall call(String rustName, NativeIr.Type result, List<NativeIr.Expr> arguments, boolean fallible, java.util.function.IntPredicate collections, java.util.function.IntPredicate reads) {
        boolean changes = collections.test(0) && !reads.test(0);
        var ways = new StringBuilder();
        var given = new java.util.ArrayList<NativeIr.Expr>();
        for (int index = 0; index < arguments.size(); index++) {
            var argument = arguments.get(index);
            if (!collections.test(index)) {
                ways.append('v');
            } else if (argument instanceof NativeIr.StaticCall view && VIEWS.contains(view.target())) {
                argument = view.arguments().getFirst();
                ways.append(is(argument.type()) ? changes ? 'C' : 'L' : 'R').append(VIEWS.indexOf(view.target()));
            } else if (is(argument.type())) {
                ways.append(index == 0 && changes ? 'w' : changes ? 'c' : 'l');
            } else {
                ways.append(index == 0 && changes ? 'm' : 'r');
            }
            given.add(argument);
        }
        return new NativeIr.StaticCall(CALL + rustName + " " + (fallible ? "?" : "=") + ways, new NativeIr.Signature(result, given.stream().map(NativeIr.Expr::type).toList()), given, true, NativeIr.StaticCall.Moves.ALL);
    }

    /** A method of a counted builder that gives the builder itself. */
    static NativeIr.StaticCall chain(String rustName, List<NativeIr.Expr> arguments, boolean fallible) {
        return new NativeIr.StaticCall(CALL + rustName + " " + (fallible ? ">" : "<") + "w" + "v".repeat(arguments.size() - 1), new NativeIr.Signature(arguments.getFirst().type(), arguments.stream().map(NativeIr.Expr::type).toList()), arguments, true, NativeIr.StaticCall.Moves.ALL);
    }

    /** Writes such a call. text: an argument that is a value; place: an argument that is a collection, without a borrow. */
    static String write(NativeIr.StaticCall call, java.util.function.IntFunction<String> text, java.util.function.IntFunction<String> place) {
        var parts = call.target().split(" ");
        String ways = parts[2].substring(1);
        var block = new StringBuilder("{ ");
        var passed = new java.util.ArrayList<String>();
        String closes = "";
        for (int index = 0, at = 0; index < call.arguments().size(); index++, at++) {
            char way = ways.charAt(at);
            String name = "part" + index;
            if (way == 'v') {
                if (call.arguments().get(index) instanceof NativeIr.Closure) {
                    passed.add(text.apply(index));
                    continue;
                }
                String given = text.apply(index);
                if (given.contains("__rjc_shown(")) {
                    // The text of a value lives until the call is done.
                    block.append("match ").append(given).append(" { ").append(name).append(" => { ");
                    closes += " } }";
                } else block.append("let ").append(name).append(" = ").append(given).append("; ");
                passed.add(name);
                continue;
            }
            // The copy is made before the collection that changes is open: it may be the same one.
            boolean copied = Character.toLowerCase(way) == 'c';
            block.append("let ").append(name).append(way == 'm' ? " = &mut " : copied ? " = " : " = &").append(place.apply(index)).append(copied ? ".copy()?; " : "; ");
            String whole = switch (Character.toLowerCase(way)) {
                case 'w' -> "&mut *" + name + ".change()?";
                case 'c' -> "&" + name;
                case 'l' -> "&*" + name + ".look()?";
                case 'm' -> "&mut *" + name;
                default -> "&*" + name;
            };
            passed.add(Character.isUpperCase(way) ? "&" + VIEWS.get(ways.charAt(++at) - '0') + "(" + whole + ")" : whole);
        }
        if (parts[2].startsWith(">") || parts[2].startsWith("<")) return block.append(parts[1]).append("(").append(String.join(", ", passed)).append(parts[2].startsWith(">") ? ")?" : ")").append("; RjcShared::clone(part0) }" + closes).toString();
        return block.append("let made = ").append(parts[1]).append("(").append(String.join(", ", passed)).append(parts[2].startsWith("?") ? ")?" : ")").append("; made }" + closes).toString();
    }
}
