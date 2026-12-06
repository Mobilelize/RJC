package dev.rjc.compiler.nativebridge;

import java.util.stream.Collectors;
import java.util.stream.IntStream;
import static dev.rjc.compiler.nativebridge.NativeIr.*;

/** Renders checked region operations without inspecting Java syntax or javac symbols. */
final class RustRegionSource {
    private RustRegionSource() {}

    static String type(Type type) {
        return switch (type) {
            case Int ignored -> "i32";
            case ValueRecord record -> record.name();
            case Slice slice -> "&[" + type(slice.element()) + "]";
            case OwnedArray array -> "Vec<" + type(array.element()) + ">";
        };
    }

    static String expression(Expr expression) {
        return switch (expression) {
            case Constant constant -> constant.value() < 0 ? "(" + constant.value() + "_i32)" : constant.value() + "_i32";
            case Read read -> read.local().name();
            case Borrow borrow -> "&" + expression(borrow.array());
            case IntBinary binary -> expression(binary.left()) + "." + switch (binary.operator()) {
                case ADD -> "wrapping_add";
                case SUBTRACT -> "wrapping_sub";
                case MULTIPLY -> "wrapping_mul";
                case DIVIDE -> "wrapping_div";
            } + "(" + expression(binary.right()) + ")";
            case StaticCall call -> call.target() + "(" + call.arguments().stream()
                    .map(RustRegionSource::expression).collect(Collectors.joining(", ")) + ")";
            case TakeField field -> expression(field.receiver()) + ".field" + field.index();
            case Construct record -> record.type().name() + " { " + IntStream.range(0, record.arguments().size())
                    .mapToObj(index -> "field" + index + ": " + expression(record.arguments().get(index)))
                    .collect(Collectors.joining(", ")) + " }";
        };
    }

    static String local(Let local) {
        return "    let " + local.local().name() + ": " + type(local.local().type()) + " = "
                + expression(local.value()) + ";\n";
    }

    static String record(ValueRecord record) {
        var fields = new StringBuilder("\nstruct ").append(record.name()).append(" {\n");
        for (int index = 0; index < record.fields().size(); index++) {
            fields.append("    field").append(index).append(": ").append(type(record.fields().get(index))).append(",\n");
        }
        return fields.append("}\nconst _: () = assert!(core::mem::size_of::<").append(record.name())
                .append(">() == ").append(record.bytes()).append(");\n").toString();
    }

    static String reduce(String name, boolean packaged, Reduction loop) {
        String binding = (loop.item().type() == Int.I32 ? "&" : "") + loop.item().name();
        return (packaged ? "fn " : "#[inline(never)]\npub fn ") + name + "(" + loop.input().name() + ": "
                + type(loop.input().type()) + ") -> i32 {\n"
                + "    let mut sum = 0_i32;\n"
                + "    for " + binding + " in " + loop.input().name() + " {\n"
                + "        sum = sum.wrapping_add(" + expression(loop.contribution()) + ");\n"
                + "    }\n    sum\n}\n";
    }

    static String ownedArray(String declaration, OwnedRegion region, int maxLength, long retry) {
        String length = region.length().name();
        String array = region.array().name();
        String initialization = switch (region.initialization()) {
            case Zeroed ignored -> array + ".resize(count, 0_i32);";
            case FullFill fill -> array + ".extend((0.." + length + ").map(|" + fill.index().name() + "| "
                    + expression(fill.value()) + "));";
        };
        return """
                #[no_mangle]
                pub extern "C" %s {
                    const RETRY_ON_JVM: i64 = %d;
                    if !(0..=%d).contains(&%s) {
                        return RETRY_ON_JVM;
                    }
                    let count = %s as usize;
                    let mut %s = Vec::<%s>::new();
                    if %s.try_reserve_exact(count).is_err() {
                        return RETRY_ON_JVM;
                    }
                    %s
                    i64::from(%s)
                }
                """.formatted(declaration, retry, maxLength, length, length, array,
                type(((OwnedArray) region.array().type()).element()), array, initialization, expression(region.result()));
    }
}
