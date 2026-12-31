package dev.rjc.lib;

/**
 * java.util.Random for native code: the numbers that its documentation prescribes for a seed. Native sources that name Random get this
 * class (NestedTypes), which is compiled like a class of the program; Java code of those sources has it too.
 */
public final class RjcRandom {
    private static final long MULTIPLIER = 0x5DEECE66DL, MASK = (1L << 48) - 1;
    private static final RjcRandom HERE = new RjcRandom();

    private long seed;
    private double waiting;
    private boolean waits;

    public RjcRandom() { this(System.nanoTime() * 0x9E3779B97F4A7C15L); }

    public RjcRandom(long seed) { this.seed = (seed ^ MULTIPLIER) & MASK; }

    /** ThreadLocalRandom.current(). */
    public static RjcRandom current() { return HERE; }

    public void setSeed(long seed) {
        this.seed = (seed ^ MULTIPLIER) & MASK;
        waits = false;
    }

    private int next(int bits) {
        long now = (seed * MULTIPLIER + 0xBL) & MASK;
        seed = now;
        return (int) (now >>> (48 - bits));
    }

    public int nextInt() { return next(32); }

    public int nextInt(int bound) {
        if (bound <= 0) throw new IllegalArgumentException("bound must be positive");
        int bits = next(31);
        if ((bound & -bound) == bound) return (int) ((bound * (long) bits) >> 31);
        int made = bits % bound;
        while (bits - made + (bound - 1) < 0) {
            bits = next(31);
            made = bits % bound;
        }
        return made;
    }

    public int nextInt(int origin, int bound) {
        if (origin >= bound) throw new IllegalArgumentException("bound must be greater than origin");
        int made = next(32), size = bound - origin, most = size - 1;
        if ((size & most) == 0) return (made & most) + origin;
        if (size > 0) {
            int bits = made >>> 1;
            made = bits % size;
            while (bits + most - made < 0) {
                bits = next(32) >>> 1;
                made = bits % size;
            }
            return made + origin;
        }
        while (made < origin || made >= bound) made = next(32);
        return made;
    }

    public long nextLong() {
        long high = (long) next(32) << 32;
        return high + next(32);
    }

    public long nextLong(long bound) {
        if (bound <= 0) throw new IllegalArgumentException("bound must be positive");
        return below(bound);
    }

    public long nextLong(long origin, long bound) {
        if (origin >= bound) throw new IllegalArgumentException("bound must be greater than origin");
        long size = bound - origin;
        if (size > 0) return below(size) + origin;
        long made = nextLong();
        if (size == Long.MIN_VALUE) return (made & (size - 1)) + origin;
        while (made < origin || made >= bound) made = nextLong();
        return made;
    }

    private long below(long size) {
        long made = nextLong(), most = size - 1;
        if ((size & most) == 0L) return made & most;
        long bits = made >>> 1;
        made = bits % size;
        while (bits + most - made < 0L) {
            bits = nextLong() >>> 1;
            made = bits % size;
        }
        return made;
    }

    public boolean nextBoolean() { return next(1) != 0; }

    public float nextFloat() { return next(24) / 16777216.0f; }

    public double nextDouble() {
        long high = (long) next(26) << 27;
        return (high + next(27)) * 0x1.0p-53;
    }

    public double nextDouble(double bound) {
        if (!(bound > 0.0 && bound < Double.POSITIVE_INFINITY)) throw new IllegalArgumentException("bound must be finite and positive");
        double made = nextDouble() * bound;
        return made >= bound ? Math.nextDown(bound) : made;
    }

    public double nextDouble(double origin, double bound) {
        if (!(origin < bound && bound - origin < Double.POSITIVE_INFINITY)) throw new IllegalArgumentException("bound must be greater than origin");
        double made = nextDouble() * (bound - origin) + origin;
        return made >= bound ? Math.nextDown(bound) : made;
    }

    public void nextBytes(byte[] bytes) {
        int at = 0;
        while (at < bytes.length) {
            int made = next(32);
            for (int part = 0; part < 4 && at < bytes.length; part++) {
                bytes[at] = (byte) made;
                at++;
                made >>= 8;
            }
        }
    }

    /** Marsaglia's polar method, as the documentation gives it. */
    public double nextGaussian() {
        if (waits) {
            waits = false;
            return waiting;
        }
        double one = 0, other = 0, size = 0;
        while (size >= 1 || size == 0) {
            one = 2 * nextDouble() - 1;
            other = 2 * nextDouble() - 1;
            size = one * one + other * other;
        }
        double scale = Math.sqrt(-2 * log(size) / size);
        waiting = other * scale;
        waits = true;
        return one * scale;
    }

    /*
     * StrictMath.log of a normal positive number, after e_log.c of FDLIBM:
     *
     * Copyright (C) 1993 by Sun Microsystems, Inc. All rights reserved.
     * Developed at SunSoft, a Sun Microsystems, Inc. business.
     * Permission to use, copy, modify, and distribute this software is freely granted, provided that this notice is preserved.
     */
    static double log(double x) {
        long bits = Double.doubleToRawLongBits(x);
        int high = (int) (bits >>> 32), power = (high >> 20) - 1023;
        high &= 0x000fffff;
        int i = (high + 0x95f64) & 0x100000;
        x = Double.longBitsToDouble(((long) (high | (i ^ 0x3ff00000)) << 32) | (bits & 0xffffffffL));
        power += i >> 20;
        double f = x - 1.0, k = power;
        if ((0x000fffff & (2 + high)) < 3) {
            if (f == 0.0) return power == 0 ? 0.0 : k * 6.93147180369123816490e-01 + k * 1.90821492927058770002e-10;
            double r = f * f * (0.5 - 0.33333333333333333 * f);
            return power == 0 ? f - r : k * 6.93147180369123816490e-01 - ((r - k * 1.90821492927058770002e-10) - f);
        }
        double s = f / (2.0 + f), z = s * s, w = z * z;
        int j = 0x6b851 - high;
        i = (high - 0x6147a) | j;
        double t1 = w * (3.999999999940941908e-01 + w * (2.222219843214978396e-01 + w * 1.531383769920937332e-01));
        double t2 = z * (6.666666666666735130e-01 + w * (2.857142874366239149e-01 + w * (1.818357216161805012e-01 + w * 1.479819860511658591e-01)));
        double r = t2 + t1;
        if (i > 0) {
            double half = 0.5 * f * f;
            return power == 0 ? f - (half - s * (half + r)) : k * 6.93147180369123816490e-01 - ((half - (s * (half + r) + k * 1.90821492927058770002e-10)) - f);
        }
        return power == 0 ? f - s * (f - r) : k * 6.93147180369123816490e-01 - ((s * (f - r) - k * 1.90821492927058770002e-10) - f);
    }

    /** Collections.shuffle(list, random). */
    public static <T> void shuffle(java.util.List<T> list, RjcRandom random) {
        for (int size = list.size(); size > 1; size--) java.util.Collections.swap(list, size - 1, random.nextInt(size));
    }
}
