package dev.rjc.compiler.nativebridge;

import static dev.rjc.compiler.nativebridge.NativeIr.*;
import static dev.rjc.compiler.nativebridge.Primitive.*;

/** Java primitive semantics on attributed operands. Reference conversions stay out of this layer. */
final class PrimitiveSemantics {
    private PrimitiveSemantics() {}

    static Primitive primitive(Expr value) {
        if (value.type() instanceof Primitive primitive) return primitive;
        throw new IllegalArgumentException("expected a primitive operand");
    }

    static Expr convert(Expr value, Primitive target) {
        return value.type() == target ? value : new Convert(target, value);
    }

    static Primitive promote(Primitive value) {
        return value.promotionRank == 0 ? I32 : value;
    }

    static Binary binary(PrimitiveOperator operator, Expr left, Expr right) {
        var a = primitive(left);
        var b = primitive(right);
        if (a == BOOL || b == BOOL) return new Binary(operator, left, right);
        if (operator.family == PrimitiveOperator.Family.SHIFT) {
            return new Binary(operator, convert(left, promote(a)), convert(right, promote(b)));
        }
        var promoted = promote(a.promotionRank >= b.promotionRank ? a : b);
        return new Binary(operator, convert(left, promoted), convert(right, promoted));
    }

    static Primitive binaryResult(PrimitiveOperator operator, Expr left, Expr right) {
        var a = primitive(left);
        var b = primitive(right);
        if (a == BOOL && b == BOOL) {
            if (operator.family == PrimitiveOperator.Family.EQUALITY || operator.family == PrimitiveOperator.Family.LOGICAL
                    || operator.family == PrimitiveOperator.Family.BITWISE) return BOOL;
        } else if (a != BOOL && b != BOOL && a == promote(a) && b == promote(b)) {
            if (operator.family == PrimitiveOperator.Family.SHIFT && integer(a) && integer(b)) return a;
            if (a == b) {
                switch (operator.family) {
                    case ARITHMETIC -> { return a; }
                    case RELATIONAL, EQUALITY -> { return BOOL; }
                    case BITWISE -> { if (integer(a)) return a; }
                    default -> { }
                }
            }
        }
        throw new IllegalArgumentException("invalid promoted operands for " + operator);
    }

    static Primitive unaryResult(PrimitiveOperator operator, Expr operand) {
        var value = primitive(operand);
        if (operator.family == PrimitiveOperator.Family.NOT && value == BOOL) return BOOL;
        if (value != BOOL && value == promote(value)
                && (operator.family == PrimitiveOperator.Family.SIGN
                    || operator.family == PrimitiveOperator.Family.COMPLEMENT && integer(value))) return value;
        throw new IllegalArgumentException("invalid promoted operand for " + operator);
    }

    static boolean integer(Primitive value) {
        return value.family == Primitive.Family.INTEGRAL;
    }

    static boolean needsZeroCheck(PrimitiveOperator operator, Expr left, Expr right) {
        return operator.integerZeroCheck && integer(primitive(left)) && !nonzero(right);
    }

    private static boolean nonzero(Expr value) {
        return switch (value) {
            case Constant literal -> literal.value() instanceof Number number && number.longValue() != 0;
            case Unary unary when unary.operator().family == PrimitiveOperator.Family.SIGN -> nonzero(unary.operand());
            case Convert cast when cast.type() == I64 && integer(primitive(cast.operand())) -> nonzero(cast.operand());
            default -> false;
        };
    }
}
