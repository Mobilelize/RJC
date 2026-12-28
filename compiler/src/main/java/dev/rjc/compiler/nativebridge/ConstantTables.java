package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import dev.rjc.compiler.nativebridge.NativeIr.Binary;
import dev.rjc.compiler.nativebridge.NativeIr.Constant;
import dev.rjc.compiler.nativebridge.NativeIr.Convert;
import dev.rjc.compiler.nativebridge.NativeIr.Expr;
import dev.rjc.compiler.nativebridge.NativeIr.Local;
import dev.rjc.compiler.nativebridge.NativeIr.OwnedArray;
import dev.rjc.compiler.nativebridge.NativeIr.Slice;
import dev.rjc.compiler.nativebridge.NativeIr.Type;
import dev.rjc.compiler.nativebridge.NativeIr.Unary;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.lang.model.element.Element;
import javax.lang.model.element.Modifier;

/**
 * {@code static final int[] STEPS = {1, 2, 4};} of a native class: one table in the native library that all calls and all threads
 * read. Native code has it as a borrow that nothing writes, so an assignment to an element is refused where it stands. Its values
 * are constants, so it makes no difference that Java fills its array when it initializes the class. {@link JavaForms} makes sure
 * that Java code cannot write its array either.
 */
final class ConstantTables {
    /** A table by the field, and its Rust text. */
    private final Map<Element, Local> tables = new LinkedHashMap<>();
    private final StringBuilder rust = new StringBuilder();
    /** From a field to its table, null for every other element. */
    private Function<Element, Local> maker = element -> null;

    static boolean field(Tree member) {
        return member instanceof VariableTree field && field.getInitializer() instanceof NewArrayTree creation && creation.getInitializers() != null
                && field.getModifiers().getFlags().containsAll(java.util.Set.of(Modifier.STATIC, Modifier.FINAL));
    }

    void maker(Function<Element, Local> maker) { this.maker = maker; }

    Local of(Object element) {
        if (!(element instanceof Element field) || !field.getModifiers().contains(Modifier.STATIC) || !field.getKind().isField()) return null;
        var known = tables.get(field);
        if (known != null) return known;
        var made = maker.apply(field);
        if (made != null) tables.put(field, made);
        return made;
    }

    /** The table with these values; value: from an element's source to its lowered form, of the type of the element. */
    Local make(NewArrayTree creation, Type element, BiFunction<ExpressionTree, Primitive, Expr> value, BiFunction<Tree, String, UnsupportedJava> refused) {
        String name = "__rjc_table_" + tables.size(), type = "&'static [" + RustRegionSource.type(element) + "]";
        rust.append("\n/// A constant array of the program.\n");
        if (element instanceof Primitive primitive) {
            rust.append("static ").append(name).append(": ").append(type).append(" = &").append(row(creation, primitive, value, refused)).append(";\n");
            return new Local(name, new Slice(element, true));
        }
        if (!(element instanceof OwnedArray rows) || !(rows.element() instanceof Primitive primitive)) {
            throw refused.apply(creation, "a constant array of native code has primitives, or rows of them");
        }
        // A row is a Vec in native code, which only a running program can make.
        rust.append("static ").append(name).append(": std::sync::LazyLock<").append(type).append("> = std::sync::LazyLock::new(|| Box::leak(Box::new([")
                .append(creation.getInitializers().stream().map(one -> {
                    if (!(one instanceof NewArrayTree row) || row.getInitializers() == null) throw refused.apply(one, "a row of a constant array is written with its values");
                    return "vec!" + row(row, primitive, value, refused);
                }).collect(Collectors.joining(", "))).append("])));\n");
        return new Local("(*" + name + ")", new Slice(element, true));
    }

    private static String row(NewArrayTree row, Primitive element, BiFunction<ExpressionTree, Primitive, Expr> value, BiFunction<Tree, String, UnsupportedJava> refused) {
        return row.getInitializers().stream().map(one -> {
            var made = value.apply(one, element);
            if (!constant(made)) throw refused.apply(one, "the values of a constant array are numbers, constants and what operators make of them: native code has no code that runs when a class is initialized");
            return RustRegionSource.expression(made);
        }).collect(Collectors.joining(", ", "[", "]"));
    }

    private static boolean constant(Expr value) {
        return !NativeIr.ScalarRegion.mayFail(value) && switch (value) {
            case Constant ignored -> true;
            case Unary unary -> constant(unary.operand());
            case Convert cast -> constant(cast.operand());
            case Binary binary -> constant(binary.left()) && constant(binary.right());
            default -> false;
        };
    }

    void write(StringBuilder generated) { generated.append(rust); }

    Map<Element, Local> names() { return new Names(this, Map.of()); }

    Map<Element, Local> names(Map<Element, Local> first) { return new Names(this, first); }

    /** A copy that still knows the tables. */
    static Map<Element, Local> copy(Map<Element, Local> names) {
        return names instanceof Names known ? new Names(known.tables, known) : new LinkedHashMap<>(names);
    }

    /** The variables of a method. The tables are found by their field, and are none of the variables. */
    private static final class Names extends LinkedHashMap<Element, Local> {
        private final transient ConstantTables tables;

        Names(ConstantTables tables, Map<Element, Local> first) {
            super(first);
            this.tables = tables;
        }

        @Override public Local get(Object element) {
            var local = super.get(element);
            return local != null ? local : tables.of(element);
        }
    }
}
