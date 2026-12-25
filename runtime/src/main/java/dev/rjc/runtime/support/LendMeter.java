package dev.rjc.runtime.support;

/**
 * What a method took for each element, so that a long array is lent only where the call is expected to be short: a garbage
 * collection waits for a call that was lent an array. It waits for the copying of one too, so a call that takes no longer
 * than the copy is lent its array too, up to 20 times the budget. The first long call copies and is measured. The fields are read and
 * written by several threads without order; a lost value only makes a copy or a loan more, never another result.
 */
public final class LendMeter {
    private final long budget;
    /** Nanoseconds for each element: a slower call counts at once, a faster one by half. */
    private float rate = Float.POSITIVE_INFINITY;
    /** Nanoseconds for each element of a copy: a faster one counts at once, a slower one, which may have waited for a collection, by half. */
    private float copying;
    /** The most elements of a measured call. A method can take more than twice as long for twice as many, so no loan goes far beyond it. */
    private long largest;

    LendMeter(long budget) {
        this.budget = budget;
    }

    /**
     * One for each native method with slices: whether its long arrays are lent (D-2026-12-24-02). An array, as a field for each
     * would grow the initializer of a binding class with thousands of methods past the 64 KB that Java allows.
     */
    public static LendMeter[] meters(int count) {
        LendMeter[] meters = new LendMeter[count];
        for (int index = 0; index < count; index++) meters[index] = new LendMeter(SliceRules.LEND_NANOS);
        return meters;
    }

    public boolean lends(long elements) {
        float expected = rate * elements;
        return budget > 0 && elements <= 2 * largest && (expected <= budget || rate <= copying && expected <= 20f * budget);
    }

    public void copied(long elements, long nanos) {
        float now = (float) nanos / elements;
        copying = copying == 0 || now < copying ? now : (copying + now) / 2;
    }

    public void took(long elements, long nanos) {
        float now = (float) nanos / elements;
        float before = rate;
        rate = now >= before || before == Float.POSITIVE_INFINITY ? now : (before + now) / 2;
        if (elements > largest) largest = elements;
    }
}
