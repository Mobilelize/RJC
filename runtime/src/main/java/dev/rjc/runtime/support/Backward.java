package dev.rjc.runtime.support;

import dev.rjc.rust.core.iter.DoubleEndedIterator;
import dev.rjc.rust.core.iter.Iterator;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.Tuple2;

/**
 * What an adapter needs of its inner iterator to be walked from the back. Rust makes {@code Map<I, F>} a
 * DoubleEndedIterator where I is one, and {@code Skip}, {@code Take}, {@code Enumerate} and {@code StepBy} where I is also
 * an ExactSizeIterator; it refuses the rest when it compiles. A Java class cannot implement an interface on such a
 * condition, so these adapters always declare {@code nextBack}, and the JVM refuses here, when it is called on an inner
 * iterator that has no back or no exact length. Native code is checked by rustc. Not a Rust item.
 */
public final class Backward {
    private Backward() {}

    /** The inner iterator as a double-ended one, or the refusal that rustc gives when it compiles. */
    public static <T> DoubleEndedIterator<T, ?> of(Iterator<T, ?> inner) {
        if (inner instanceof DoubleEndedIterator) return (DoubleEndedIterator<T, ?>) inner;
        throw new IllegalArgumentException("the inner iterator " + inner.getClass().getSimpleName()
                + " is not double-ended in Java: Rust needs DoubleEndedIterator for this");
    }

    /** ExactSizeIterator::len of the inner iterator: its size_hint when both bounds are equal; else the refusal. */
    public static long exact(Iterator<?, ?> inner) {
        Tuple2<Long, Option<Long>> hint = inner.sizeHint();
        if (hint._1().isSome() && hint._1().unwrap().longValue() == hint._0().longValue()) return hint._0();
        throw new IllegalArgumentException("the inner iterator " + inner.getClass().getSimpleName()
                + " has no exact length: Rust needs ExactSizeIterator for this");
    }

    /** usize's saturating_sub. */
    public static long minus(long left, long right) {
        return Long.compareUnsigned(left, right) <= 0 ? 0 : left - right;
    }
}
