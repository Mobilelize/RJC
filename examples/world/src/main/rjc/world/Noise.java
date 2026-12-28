package world;

/** Smooth random numbers. */
public final class Noise {
    private static final int[] PRIMES = {374761393, 668265263, 1274126177};
    private static final double SCALE = 1.0 / Integer.MAX_VALUE;

    private Noise() {}

    static double at(long seed, int x, int y) {
        int h = (int) seed ^ x * PRIMES[0] ^ y * PRIMES[1];
        h = (h ^ (h >>> 13)) * PRIMES[2];
        return ((h ^ (h >>> 16)) & Integer.MAX_VALUE) * SCALE;
    }

    /** Between 0 and 1, without jumps between neighbours. */
    public static double smooth(long seed, double x, double y) {
        int left = (int) Math.floor(x), top = (int) Math.floor(y);
        double fx = fade(x - left), fy = fade(y - top);
        double above = lerp(fx, at(seed, left, top), at(seed, left + 1, top));
        double below = lerp(fx, at(seed, left, top + 1), at(seed, left + 1, top + 1));
        return lerp(fy, above, below);
    }

    private static double fade(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }
}
