package dev.rjc.runtime.support;

import java.util.function.BiFunction;
import java.util.function.Predicate;

/** What the ending functions of an iterator do with each item: see dev.rjc.rust.core.iter.Iterator.each. */
public final class Steps {
    private Steps() {}

    /** Counts the items. */
    public static final class Count<T> implements Predicate<T> {
        public long count;

        @Override public boolean test(T item) {
            count++;
            return true;
        }
    }

    /** Puts the items together with a first value. */
    public static final class Fold<T, B> implements Predicate<T> {
        public B value;
        private final BiFunction<B, T, B> f;

        public Fold(B value, BiFunction<B, T, B> f) {
            this.value = value;
            this.f = f;
        }

        @Override public boolean test(T item) {
            value = f.apply(value, item);
            return true;
        }
    }
}
