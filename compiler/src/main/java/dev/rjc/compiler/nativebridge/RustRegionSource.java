package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.NativeSignature;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import static dev.rjc.compiler.nativebridge.NativeIr.*;

/** Renders checked region operations without inspecting Java syntax or javac symbols. */
final class RustRegionSource {
    private RustRegionSource() {}

    static final String CHECKED_RESULT = """

            #[repr(C)]
            pub struct RjcArithmeticResult {
                value: i64,
                status: i64,
            }
            """;

    static String scalarExport(NativeSignature abi, String method, String target, Signature signature) {
        int arity = signature.parameters().size();
        String arguments = IntStream.range(0, arity).mapToObj(i -> "bits" + i + ": i64").collect(Collectors.joining(", "));
        String call = target + "(" + IntStream.range(0, arity)
                .mapToObj(i -> fromBits((Primitive) signature.parameters().get(i), "bits" + i))
                .collect(Collectors.joining(", ")) + ")";
        var type = (Primitive) signature.result();
        boolean checked = abi == NativeSignature.CHECKED_SCALAR;
        String result = checked ? "RjcArithmeticResult" : "i64";
        String body = checked ? """
                    match %s {
                        Ok(value) => RjcArithmeticResult { value: %s, status: 0 },
                        Err(()) => RjcArithmeticResult { value: 0, status: 1 },
                    }
                """.formatted(call, toBits(type, "value")) : "    " + toBits(type, call) + "\n";
        return "\n#[no_mangle]\npub extern \"C\" fn " + abi.symbol(method) + "(" + arguments + ") -> "
                + result + " {\n" + body + "}\n";
    }

    private static String fromBits(Primitive type, String bits) {
        return switch (type) {
            case BOOL -> bits + " != 0";
            case F32 -> "f32::from_bits(" + bits + " as u32)";
            case F64 -> "f64::from_bits(" + bits + " as u64)";
            case I64 -> bits;
            default -> bits + " as " + type.rustType;
        };
    }

    private static String toBits(Primitive type, String value) {
        return switch (type) {
            case F32, F64 -> value + ".to_bits() as i64";
            case I64 -> value;
            default -> value + " as i64";
        };
    }

    static String type(Type type) {
        return switch (type) {
            case Primitive primitive -> primitive.rustType;
            case ValueRecord record -> record.name();
            case Slice slice -> "&[" + type(slice.element()) + "]";
            case OwnedArray array -> "Vec<" + type(array.element()) + ">";
        };
    }

    static String expression(Expr expression) {
        return expression(expression, null);
    }

    private static String expression(Expr expression, Set<String> checkedCalls) {
        return switch (expression) {
            case Constant constant -> literal(constant);
            case Read read -> place(read.place(), checkedCalls);
            case ArrayLength length -> "(" + length.array().name() + ".len() as i32)";
            case Borrow borrow -> "&" + expression(borrow.array(), checkedCalls);
            case Binary binary -> binary(binary, checkedCalls);
            case Unary unary -> unary(unary, checkedCalls);
            case Convert cast -> cast(cast, checkedCalls);
            case Select select -> "(if " + expression(select.condition(), checkedCalls) + " { "
                    + expression(select.onTrue(), checkedCalls) + " } else { "
                    + expression(select.onFalse(), checkedCalls) + " })";
            case StaticCall call -> call.target() + "(" + call.arguments().stream()
                    .map(arg -> expression(arg, checkedCalls)).collect(Collectors.joining(", ")) + ")"
                    + (checkedCalls != null && checkedCalls.contains(call.target()) ? "?" : "");
            case Construct record -> record.type().name() + " { " + IntStream.range(0, record.arguments().size())
                    .mapToObj(index -> "field" + index + ": " + expression(record.arguments().get(index), checkedCalls))
                    .collect(Collectors.joining(", ")) + " }";
        };
    }

    private static String place(Place place, Set<String> checkedCalls) {
        var rust = new StringBuilder(place.base().name());
        int fieldStart = 0;
        if (place.indexedPrimitiveRead()) {
            if (checkedCalls == null) throw new IllegalArgumentException("indexed reads require a checked region");
            rust.insert(0, "(*").append(".get(").append(index(place, checkedCalls)).append(").ok_or(())?)");
            fieldStart = 1;
        }
        for (var step : place.projections().subList(fieldStart, place.projections().size())) {
            var field = (Field) step;
            rust.append(".field").append(field.index());
        }
        return rust.toString();
    }

    private static String index(Place place, Set<String> checkedCalls) {
        var step = (Index) place.projections().getFirst();
        return "(" + expression(step.index(), checkedCalls) + ") as usize";
    }
    private static String literal(Constant constant) {
        return switch (constant.type()) {
            case BOOL -> constant.value().toString();
            case F32 -> "f32::from_bits(0x" + Integer.toHexString(Float.floatToRawIntBits((Float) constant.value())) + ")";
            case F64 -> "f64::from_bits(0x" + Long.toHexString(Double.doubleToRawLongBits((Double) constant.value())) + ")";
            case U16 -> (int) (Character) constant.value() + "_u16";
            default -> {
                var spelling = constant.value() + "_" + constant.type().rustType;
                yield ((Number) constant.value()).longValue() < 0 ? "(" + spelling + ")" : spelling;
            }
        };
    }

    private static String binary(Binary binary, Set<String> checkedCalls) {
        String left = expression(binary.left(), checkedCalls);
        String right = expression(binary.right(), checkedCalls);
        var operator = binary.operator();
        if (operator.family == PrimitiveOperator.Family.SHIFT) {
            if (operator == PrimitiveOperator.UNSIGNED_RIGHT_SHIFT) {
                var type = binary.type();
                return "((" + left + " as " + (type == Primitive.I32 ? "u32" : "u64")
                        + ").wrapping_shr(" + right + " as u32) as " + type.rustType + ")";
            }
            return left + "." + operator.wrappingMethod + "(" + right + " as u32)";
        }
        if (!operator.wrappingMethod.isEmpty() && PrimitiveSemantics.integer(PrimitiveSemantics.primitive(binary.left()))) {
            if (binary.checksZero()) {
                if (checkedCalls == null) {
                    throw new IllegalArgumentException("exceptional integer arithmetic requires a scalar region");
                }
                return "({ let lhs = " + left + "; let rhs = " + right
                        + "; if rhs == 0 { return Err(()); } lhs." + operator.wrappingMethod + "(rhs) })";
            }
            return left + "." + operator.wrappingMethod + "(" + right + ")";
        }
        return "(" + left + " " + operator.rustToken + " " + right + ")";
    }

    private static String unary(Unary unary, Set<String> checkedCalls) {
        String value = expression(unary.operand(), checkedCalls);
        if (unary.operator() == PrimitiveOperator.POSITIVE) return value;
        if (unary.operator() == PrimitiveOperator.NEGATE && PrimitiveSemantics.integer(unary.type())) {
            return value + ".wrapping_neg()";
        }
        return "(" + unary.operator().rustToken + value + ")";
    }

    private static String cast(Convert cast, Set<String> checkedCalls) {
        String value = expression(cast.operand(), checkedCalls);
        var source = PrimitiveSemantics.primitive(cast.operand());
        if (cast.type() == source) return value;
        if (source.family == Primitive.Family.FLOAT && cast.type().promotionRank == 0) value += " as i32";
        return "(" + value + " as " + cast.type().rustType + ")";
    }

    static String scalar(String declaration, ScalarRegion region, Set<String> checkedCalls, boolean checked) {
        var code = new StringBuilder(declaration).append(" {\n");
        for (var local : region.locals()) {
            code.append("    let ").append(local.local().name()).append(": ").append(type(local.local().type()))
                    .append(" = ").append(expression(local.value(), checkedCalls)).append(";\n");
        }
        String result = expression(region.result(), checkedCalls);
        return code.append("    ").append(checked ? "Ok(" + result + ")" : result).append("\n}\n").toString();
    }

    static String flow(String declaration, ScalarFlow.Graph graph, Set<String> checkedCalls, boolean checked) {
        var blocks = graph.reachableBlocks();
        var assigned = blocks.values().stream().flatMap(block -> block.statements().stream())
                .map(ScalarFlow.Statement::destination).collect(Collectors.toSet());
        var code = new StringBuilder(declaration).append(" {\n");
        for (var parameter : graph.parameters()) {
            if (assigned.contains(parameter)) {
                code.append("    let mut ").append(parameter.name()).append(" = ").append(parameter.name()).append(";\n");
            }
        }
        for (var local : graph.locals()) {
            code.append(assigned.contains(local) ? "    let mut " : "    let ").append(local.name())
                    .append(": ").append(type(local.type())).append(" = ")
                    .append(zero((Primitive) local.type())).append(";\n");
        }
        code.append("    enum Block { ").append(blocks.keySet().stream().map(id -> "B" + id).collect(Collectors.joining(", ")))
                .append(" }\n    let mut pc = Block::B").append(graph.entry()).append(";\n    loop {\n        match pc {\n");
        for (var block : blocks.entrySet()) {
            code.append("            Block::B").append(block.getKey()).append(" => {\n");
            for (var statement : block.getValue().statements()) {
                switch (statement) {
                    case ScalarFlow.Store store -> code.append("                ").append(store.destination().name())
                            .append(" = ").append(expression(store.value(), checkedCalls)).append(";\n");
                    case ScalarFlow.WriteElement write -> writeElement(code, write, checkedCalls);
                }
            }
            switch (block.getValue().terminator()) {
                case ScalarFlow.Jump jump -> code.append("                pc = Block::B").append(jump.target()).append(";\n");
                case ScalarFlow.Branch branch -> code.append("                pc = if ")
                        .append(expression(branch.condition(), checkedCalls)).append(" { Block::B")
                        .append(branch.onTrue()).append(" } else { Block::B").append(branch.onFalse()).append(" };\n");
                case ScalarFlow.Return ret -> {
                    var result = expression(ret.value(), checkedCalls);
                    code.append("                return ").append(checked ? "Ok(" + result + ")" : result).append(";\n");
                }
            }
            code.append("            }\n");
        }
        return code.append("        }\n    }\n}\n").toString();
    }

    private static void writeElement(StringBuilder code, ScalarFlow.WriteElement write, Set<String> checkedCalls) {
        var array = write.target().base().name();
        code.append("                let index = ").append(index(write.target(), checkedCalls)).append(";\n");
        if (write.previous() != null) {
            code.append("                let ").append(write.previous().name()).append(" = *").append(array)
                    .append(".get(index).ok_or(())?;\n");
        }
        code.append("                let value = ").append(expression(write.value(), checkedCalls)).append(";\n")
                .append("                *").append(array).append(".get_mut(index).ok_or(())? = value;\n");
    }

    static String record(ValueRecord record) {
        var fields = new StringBuilder("\n#[repr(C)]\nstruct ").append(record.name()).append(" {\n");
        for (int index = 0; index < record.fields().size(); index++) {
            fields.append("    field").append(index).append(": ").append(type(record.fields().get(index))).append(",\n");
        }
        return fields.append("}\nconst _: () = assert!(core::mem::size_of::<").append(record.name())
                .append(">() == ").append(record.bytes()).append(");\n").toString();
    }

    static String reduce(String name, boolean packaged, Reduction loop) {
        String binding = (loop.item().type() instanceof Primitive ? "&" : "") + loop.item().name();
        return (packaged ? "fn " : "#[inline(never)]\npub fn ") + name + "(" + loop.input().name() + ": "
                + type(loop.input().type()) + ") -> i32 {\n"
                + "    let mut sum = 0_i32;\n"
                + "    for " + binding + " in " + loop.input().name() + " {\n"
                + "        sum = sum.wrapping_add(" + expression(loop.contribution()) + ");\n"
                + "    }\n    sum\n}\n";
    }

    static String ownedArray(String declaration, OwnedRegion region, Set<String> checkedCalls, boolean checked) {
        String length = region.length().name();
        String array = region.array().name();
        var component = ((OwnedArray) region.array().type()).element();
        int maxLength = NativeSignature.MAX_NATIVE_ARRAY_BYTES / size(component);
        long retry = NativeSignature.RETRY_ARRAY_ON_JVM;
        if (checked) {
            var initialization = switch (region.initialization()) {
                case Zeroed ignored -> array + ".resize(count, " + zero((Primitive) component) + ");";
                case FullFill fill -> "for " + fill.index().name() + " in 0.." + length + " { "
                        + array + ".push(" + expression(fill.value(), checkedCalls) + "); }";
            };
            // The closure owns the allocation even when a checked fill or consumer exits early.
            var evaluate = "let evaluate = move || -> Result<i32, ()> {\n"
                    + "        let mut " + array + " = " + array + ";\n"
                    + "        " + initialization + "\n"
                    + "        Ok(" + expression(region.result(), checkedCalls) + ")\n    };";
            return ownedExport(declaration, length, array, component, maxLength, retry, evaluate,
                    "evaluate().map_or(RETRY_ON_JVM, i64::from)");
        }
        String initialization = switch (region.initialization()) {
            case Zeroed ignored -> array + ".resize(count, "
                    + zero((Primitive) component) + ");";
            case FullFill fill -> array + ".extend((0.." + length + ").map(|" + fill.index().name() + "| "
                    + expression(fill.value()) + "));";
        };
        return ownedExport(declaration, length, array, component,
                maxLength, retry, initialization, "i64::from(" + expression(region.result()) + ")");
    }

    static String ownedFlow(String declaration, String function, ScalarFlow.Graph graph, Set<String> checkedCalls, boolean checked) {
        var length = graph.parameters().getFirst();
        var array = graph.parameters().get(1);
        var component = ((OwnedArray) array.type()).element();
        var helper = "fn " + function + "(" + length.name() + ": i32, " + array.name() + ": " + type(array.type())
                + ") -> " + (checked ? "Result<i32, ()>" : "i32");
        String invoke = function + "(" + length.name() + ", " + array.name() + ")";
        String result = checked ? invoke + ".map_or(RETRY_ON_JVM, i64::from)" : "i64::from(" + invoke + ")";
        return flow(helper, graph, checkedCalls, checked)
                + ownedExport(declaration, length.name(), array.name(), component,
                        NativeSignature.MAX_NATIVE_ARRAY_BYTES / size(component), NativeSignature.RETRY_ARRAY_ON_JVM,
                        array.name() + ".resize(count, " + zero((Primitive) component) + ");", result);
    }

    private static String ownedExport(String declaration, String length, String array, Type component,
                                      int maxLength, long retry, String initialization, String result) {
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
                    %s
                }
                """.formatted(declaration, retry, maxLength, length, length, array,
                type(component), array, initialization, result);
    }

    private static String zero(Primitive type) {
        return switch (type) {
            case BOOL -> "false";
            case F32 -> "0.0_f32";
            case F64 -> "0.0_f64";
            default -> "0_" + type.rustType;
        };
    }
}
