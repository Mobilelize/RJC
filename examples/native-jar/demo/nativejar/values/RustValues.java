package demo.nativejar.values;

import dev.rjc.rust.core.num.nonzero.NonZeroI32;
import dev.rjc.rust.core.num.nonzero.NonZeroU32;
import dev.rjc.rust.core.num.saturating.SaturatingI32;
import dev.rjc.rust.core.num.wrapping.WrappingI32;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.F64;
import dev.rjc.rust.primitive.I64;
import dev.rjc.rust.core.cmp.Ordering;
import dev.rjc.rust.primitive.Tuple2;

/**
 * Native methods that keep Rust library values in locals, pass them between Rust functions and
 * build them from their variants. Every value is reduced to a primitive before the method returns.
 */
public final class RustValues {
    private RustValues() {}

    /** A checked sum of three values: an Option in a local, read twice, across a branch. */
    public static int checkedSum(int a, int b, int c) {
        Option<Integer> first = I32.checkedAdd(a, b);
        if (first.isNone()) return -1;
        Option<Integer> second = I32.checkedAdd(first.unwrap(), c);
        return second.unwrapOr(-2);
    }

    /** Variant constructors, and a local assigned on both branches. */
    public static int choose(int value, boolean present) {
        Option<Integer> chosen;
        if (present) {
            chosen = Option.some(value);
        } else {
            chosen = Option.none();
        }
        Option<Integer> other = Option.some(7);
        return chosen.xor(other).or(Option.some(-1)).unwrap();
    }

    /** Two Options zipped to an Option of a tuple. */
    public static int zipped(int a, int b) {
        Option<Tuple2<Integer, Integer>> pair = I32.checkedMul(a, b).zip(I32.checkedSub(a, b));
        if (pair.isNone()) return 0;
        Tuple2<Integer, Integer> both = pair.unwrap();
        return both._0() ^ both._1();
    }

    /** An Ordering compared with an enum constant through its methods, and chained. */
    public static int ordered(int a, int b, int c) {
        Ordering order = I32.cmp(a, b).then(I32.cmp(b, c)).reverse();
        Ordering fallback = order.isEq() ? Ordering.Less : order;
        return fallback.isLt() ? -1 : fallback.isGt() ? 1 : 0;
    }

    /** An Option turned into a Result and back. */
    public static int resulted(int a, int b) {
        Result<Integer, Integer> result = I32.checkedDiv(a, b).okOr(-9);
        if (result.isErr()) return result.err().unwrap();
        return result.ok().unwrapOr(0) + result.unwrapOr(0);
    }

    /** Unwrapping None panics in Rust; the JVM receives dev.rjc.rust.Panic. */
    public static int unwrapped(int a, int b) {
        return I32.checkedRem(a, b).unwrap();
    }

    /**
     * Saturating<i32> and NonZero<i32>: structs around an integer. In native code they are the Rust
     * values; a function is the integer's function on the value inside.
     */
    public static int wrapped(int a, int b) {
        SaturatingI32 power = new SaturatingI32(a).abs().pow(3);
        // Rust's operators are functions of traits: x + y is Add::add(x, y), -x is Neg::neg(x).
        SaturatingI32 sum = power.add(new SaturatingI32(b)).mul(new SaturatingI32(a)).sub(power.neg()).bitxor(power.not());
        Option<NonZeroI32> nonZero = NonZeroI32.tryNew(b);
        if (nonZero.isNone()) return power._0() ^ sum._0();
        NonZeroI32 value = nonZero.unwrap();
        NonZeroI32 product = value.saturatingMul(value).wrappingNeg();
        NonZeroU32 ones = product.countOnes();
        return power.signum()._0() + sum.div(new SaturatingI32(b))._0() + product.get() / 3 + ones.get() + value.leadingZeros() + (value.checkedAbs().isSome() ? 1000 : 0);
    }

    /**
     * Wrapping<i32>, the comparison traits and From. Rust's a < b is PartialOrd::lt(&a, &b) and
     * i64::from(x) is From<i32>::from(x), which Java names by the source type.
     */
    public static int converted(int a, int b) {
        WrappingI32 mixed = new WrappingI32(a).add(new WrappingI32(b)).mul(new WrappingI32(a)).shl(3L).neg();
        long wide = I64.fromI32(mixed._0()) + I64.fromBool(I32.lt(a, b));
        Option<Ordering> order = F64.partialCmp(F64.fromI32(a), F64.fromI32(b));
        int rank = order.isSome() && order.unwrap().isLt() ? 1 : 0;
        return (int) (wide ^ (wide >>> 32)) + rank + (mixed.gt(WrappingI32.default_()) ? 7 : 0) + I32.clone(b);
    }
}
