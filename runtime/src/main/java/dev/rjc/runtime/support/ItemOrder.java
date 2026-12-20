package dev.rjc.runtime.support;

import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Tuple2;

/**
 * The order of the items of an iterator, as Rust orders its item type: what {@code Iterator.cmp}, {@code lt}, {@code max}
 * and the other comparing functions use on the JVM. Java carries an unsigned Rust integer (u8 to u64, usize) in a signed
 * box, so an iterator learns from where its items come whether a box is signed: from its source (a vector of u32, the keys
 * of a map of u32), passed on by the adapters that keep the items (filter, take, rev, ...). Items that Java code made (the
 * results of map's function) are Java values, whose own order is Rust's order of the Java type. Not a Rust item.
 */
public abstract class ItemOrder {
    /** Rust's order of the Java value of each item: {@link RustItems#partialCompare}. */
    public static final ItemOrder JAVA = new ItemOrder() {
        @Override public int partial(Object left, Object right) {
            return RustItems.partialCompare(left, right);
        }
    };

    /** Boxed integers that carry unsigned Rust integers: u8 in a Byte, u16 in a Short, u32 in an Integer, u64 and usize in a Long. */
    public static final ItemOrder UNSIGNED = new ItemOrder() {
        @Override public int partial(Object left, Object right) {
            if (left instanceof Byte && right instanceof Byte) return Integer.signum(Integer.compare((Byte) left & 0xff, (Byte) right & 0xff));
            if (left instanceof Short && right instanceof Short) return Integer.signum(Integer.compare((Short) left & 0xffff, (Short) right & 0xffff));
            if (left instanceof Integer && right instanceof Integer) return Integer.signum(Long.compare((Integer) left & 0xffffffffL, (Integer) right & 0xffffffffL));
            if (left instanceof Long && right instanceof Long) return Integer.signum(Long.compare((Long) left ^ Long.MIN_VALUE, (Long) right ^ Long.MIN_VALUE));
            return RustItems.partialCompare(left, right);
        }
    };

    /** -1, 0 or 1, or {@link RustItems#UNORDERED}: Rust's {@code partial_cmp}. */
    public abstract int partial(Object left, Object right);

    /**
     * Rust's {@code cmp}, for the functions that need {@code Ord} (cmp, max, min). Rust refuses a float item when it compiles;
     * the JVM refuses it here, when the first two items meet.
     */
    public final int total(Object left, Object right) {
        refuseFloat(left);
        refuseFloat(right);
        int order = partial(left, right);
        if (order == RustItems.UNORDERED) throw new IllegalArgumentException("these items have no total order");
        return order;
    }

    /** Rust has no Ord for a float, nor for a tuple, Option or Result that holds one. */
    private static void refuseFloat(Object value) {
        if (value instanceof Float || value instanceof Double) {
            throw new IllegalArgumentException("Rust's cmp, max and min need Ord, which " + (value instanceof Float ? "f32" : "f64")
                    + " does not have: use partialCmp, maxBy or a key of a total order");
        }
        if (value instanceof Tuple2) {
            refuseFloat(((Tuple2<?, ?>) value)._0());
            refuseFloat(((Tuple2<?, ?>) value)._1());
        } else if (value instanceof Option) {
            if (((Option<?>) value).isSome()) refuseFloat(((Option<?>) value).unwrap());
        } else if (value instanceof Result) {
            Result<?, ?> result = (Result<?, ?>) value;
            refuseFloat(result.isOk() ? result.ok().unwrap() : result.err().unwrap());
        }
    }

    /** A pair whose halves have these orders, compared as Rust compares a tuple: the first half, then the second. */
    public static ItemOrder pair(ItemOrder first, ItemOrder second) {
        if (first == JAVA && second == JAVA) return JAVA;
        return new ItemOrder() {
            @Override public int partial(Object left, Object right) {
                if (!(left instanceof Tuple2) || !(right instanceof Tuple2)) return RustItems.partialCompare(left, right);
                Tuple2<?, ?> a = (Tuple2<?, ?>) left, b = (Tuple2<?, ?>) right;
                int order = first.partial(a._0(), b._0());
                return order != 0 ? order : second.partial(a._1(), b._1());
            }
        };
    }
}
