package dev.rjc.runtime.support;

import dev.rjc.rust.alloc.boxed.Box;
import dev.rjc.rust.alloc.rc.Rc;
import dev.rjc.rust.alloc.sync.Arc;
import dev.rjc.rust.core.cell.Cell;
import dev.rjc.rust.core.cell.OnceCell;
import dev.rjc.rust.core.cell.RefCell;
import dev.rjc.rust.core.ops.ControlFlow;
import dev.rjc.rust.core.task.Poll;
import dev.rjc.rust.std.sync.OnceLock;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.primitive.Tuple3;
import dev.rjc.rust.primitive.Tuple4;
import java.util.Objects;

/**
 * Rust's {@code PartialEq} and {@code PartialOrd} on the Java value of an item, for the functions of
 * {@code Iterator} that are written once for every item type ({@code eq}, {@code is_sorted_by_key}).
 *
 * <p>A float compares as Rust compares it, not as {@link Float#equals}: NaN equals nothing and has no
 * order, and {@code -0.0} equals {@code 0.0}. A tuple, an {@link Option} and a {@link Result} compare
 * their components this way, and a view of a slice compares its elements. Any other value compares by {@link Object#equals} and {@link Comparable#compareTo}. An unsigned integer is
 * carried by a signed Java type, whose order is not Rust's: the functions that order items are
 * therefore on the classes that know their element type, and only keys a caller computes reach
 * {@link #partialCompare}.
 */
public final class RustItems {
    private RustItems() {}

    /** What {@link #partialCompare} returns for two values without an order: Rust's {@code None}. */
    public static final int UNORDERED = 2;

    /** Rust's {@code ==} on two item values. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean equal(Object left, Object right) {
        if (left instanceof Float && right instanceof Float) return (Float) left == ((Float) right).floatValue();
        if (left instanceof Double && right instanceof Double) return (Double) left == ((Double) right).doubleValue();
        if (left instanceof Tuple2 && right instanceof Tuple2) {
            Tuple2<?, ?> a = (Tuple2<?, ?>) left, b = (Tuple2<?, ?>) right;
            return equal(a._0(), b._0()) && equal(a._1(), b._1());
        }
        if (left instanceof Tuple3 && right instanceof Tuple3) {
            Tuple3<?, ?, ?> a = (Tuple3<?, ?, ?>) left, b = (Tuple3<?, ?, ?>) right;
            return equal(a._0(), b._0()) && equal(a._1(), b._1()) && equal(a._2(), b._2());
        }
        if (left instanceof Tuple4 && right instanceof Tuple4) {
            Tuple4<?, ?, ?, ?> a = (Tuple4<?, ?, ?, ?>) left, b = (Tuple4<?, ?, ?, ?>) right;
            return equal(a._0(), b._0()) && equal(a._1(), b._1()) && equal(a._2(), b._2()) && equal(a._3(), b._3());
        }
        if (left instanceof Option && right instanceof Option) {
            Option<?> a = (Option<?>) left, b = (Option<?>) right;
            return a.isSome() ? b.isSome() && equal(a.unwrap(), b.unwrap()) : b.isNone();
        }
        if (left instanceof Result && right instanceof Result) {
            Result<?, ?> a = (Result<?, ?>) left, b = (Result<?, ?>) right;
            if (a.isOk() != b.isOk()) return false;
            return a.isOk() ? equal(a.ok().unwrap(), b.ok().unwrap()) : equal(a.err().unwrap(), b.err().unwrap());
        }
        if (left instanceof ControlFlow && right instanceof ControlFlow) {
            ControlFlow<?, ?> a = (ControlFlow<?, ?>) left, b = (ControlFlow<?, ?>) right;
            return equal(a.breakValue(), b.breakValue()) && equal(a.continueValue(), b.continueValue());
        }
        if (left instanceof Poll && right instanceof Poll) return equal(((Poll<?>) left).readyValue(), ((Poll<?>) right).readyValue());
        if (left instanceof Cell && right instanceof Cell) return equal(((Cell<?>) left).get(), ((Cell<?>) right).get());
        if (left instanceof OnceLock && right instanceof OnceLock) return equal(((OnceLock<?>) left).get(), ((OnceLock<?>) right).get());
        if (left instanceof OnceCell && right instanceof OnceCell) return equal(((OnceCell<?>) left).get(), ((OnceCell<?>) right).get());
        if (left instanceof RefCell && right instanceof RefCell) return ((RefCell<Object>) left).eq((RefCell<Object>) right);
        if (left instanceof RustEq && right != null && left.getClass() == right.getClass()) return ((RustEq) left).eq(right);
        return Objects.equals(left, right);
    }

    /** Rust's {@code partial_cmp} on two values: -1, 0 or 1, or {@link #UNORDERED}. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static int partialCompare(Object left, Object right) {
        if (left instanceof Float && right instanceof Float) {
            float a = (Float) left, b = (Float) right;
            return a < b ? -1 : a > b ? 1 : a == b ? 0 : UNORDERED;
        }
        if (left instanceof Double && right instanceof Double) {
            double a = (Double) left, b = (Double) right;
            return a < b ? -1 : a > b ? 1 : a == b ? 0 : UNORDERED;
        }
        if (left instanceof Tuple2 && right instanceof Tuple2) {
            Tuple2<?, ?> a = (Tuple2<?, ?>) left, b = (Tuple2<?, ?>) right;
            return lexicographic(new Object[] {a._0(), a._1()}, new Object[] {b._0(), b._1()});
        }
        if (left instanceof Tuple3 && right instanceof Tuple3) {
            Tuple3<?, ?, ?> a = (Tuple3<?, ?, ?>) left, b = (Tuple3<?, ?, ?>) right;
            return lexicographic(new Object[] {a._0(), a._1(), a._2()}, new Object[] {b._0(), b._1(), b._2()});
        }
        if (left instanceof Tuple4 && right instanceof Tuple4) {
            Tuple4<?, ?, ?, ?> a = (Tuple4<?, ?, ?, ?>) left, b = (Tuple4<?, ?, ?, ?>) right;
            return lexicographic(new Object[] {a._0(), a._1(), a._2(), a._3()}, new Object[] {b._0(), b._1(), b._2(), b._3()});
        }
        if (left instanceof String && right instanceof String) return compareText((String) left, (String) right);
        // An enum's variants come in the order in which Rust declares them, then their values.
        if (left instanceof Option && right instanceof Option) {
            Option<?> a = (Option<?>) left, b = (Option<?>) right;
            if (a.isSome() != b.isSome()) return a.isSome() ? 1 : -1;
            return a.isSome() ? partialCompare(a.unwrap(), b.unwrap()) : 0;
        }
        if (left instanceof Result && right instanceof Result) {
            Result<?, ?> a = (Result<?, ?>) left, b = (Result<?, ?>) right;
            if (a.isOk() != b.isOk()) return a.isOk() ? -1 : 1;
            return a.isOk() ? partialCompare(a.ok().unwrap(), b.ok().unwrap()) : partialCompare(a.err().unwrap(), b.err().unwrap());
        }
        if (left instanceof Poll && right instanceof Poll) {
            Poll<?> a = (Poll<?>) left, b = (Poll<?>) right;
            if (a.isReady() != b.isReady()) return a.isReady() ? -1 : 1;
            return a.isReady() ? partialCompare(a.readyValue().unwrap(), b.readyValue().unwrap()) : 0;
        }
        if (left instanceof Cell && right instanceof Cell) return partialCompare(((Cell<?>) left).get(), ((Cell<?>) right).get());
        if (left instanceof RefCell && right instanceof RefCell) return ((RefCell<Object>) left).cmp((RefCell<Object>) right).ordinal() - 1;
        if (left instanceof Box && right instanceof Box) return partialCompare(((Box<?>) left).asRef(), ((Box<?>) right).asRef());
        if (left instanceof Rc && right instanceof Rc) return partialCompare(((Rc<?>) left).asRef(), ((Rc<?>) right).asRef());
        if (left instanceof Arc && right instanceof Arc) return partialCompare(((Arc<?>) left).asRef(), ((Arc<?>) right).asRef());
        if (left instanceof RustOrder && right != null && left.getClass() == right.getClass()) return RustOrder.code(((RustOrder) left).partialCmp(right));
        if (left instanceof Comparable) return Integer.signum(((Comparable) left).compareTo(right));
        throw new IllegalArgumentException("no order for " + (left == null ? "null" : left.getClass().getName()));
    }

    /** The order of Rust's str, by its UTF-8 bytes, which is that of its chars; String.compareTo orders UTF-16 units. */
    private static int compareText(String left, String right) {
        int length = Math.min(left.length(), right.length());
        for (int index = 0; index < length; index++) {
            char a = left.charAt(index), b = right.charAt(index);
            if (a == b) continue;
            // A surrogate is half of a char above U+FFFF, so it comes after every other unit.
            if (Character.isSurrogate(a) != Character.isSurrogate(b)) return Character.isSurrogate(a) ? 1 : -1;
            return a < b ? -1 : 1;
        }
        return Integer.compare(left.length(), right.length());
    }

    private static int lexicographic(Object[] left, Object[] right) {
        for (int index = 0; index < left.length; index++) {
            int order = partialCompare(left[index], right[index]);
            if (order != 0) return order;
        }
        return 0;
    }
}
