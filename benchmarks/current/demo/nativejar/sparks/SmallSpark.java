package demo.nativejar.sparks;

import dev.rjc.runtime.Columnar;

/**
 * A spark as {@link Spark}, with its numbers in 16 bits: fixed point, 1/1024 of a unit, so -32 to 32. The fountain's sparks
 * stay well inside that (x from -5 to 25, y up to 7.4, speeds up to 12, life up to 5.05). 14 bytes a spark instead of 24.
 */
@Columnar
public final class SmallSpark {
    private static final float GRAVITY = -9.8f;
    private static final float UNIT = 1024f;
    private short x, y, vx, vy, life;
    private int color;

    public SmallSpark(float x, float y, float vx, float vy, float life, int color) {
        // As fixed, written out: the constructor runs on the JVM, where native helpers have no body.
        this.x = (short) (Float.floatToRawIntBits(x * UNIT + ROUNDER) - ROUNDER_BITS);
        this.y = (short) (Float.floatToRawIntBits(y * UNIT + ROUNDER) - ROUNDER_BITS);
        this.vx = (short) (Float.floatToRawIntBits(vx * UNIT + ROUNDER) - ROUNDER_BITS);
        this.vy = (short) (Float.floatToRawIntBits(vy * UNIT + ROUNDER) - ROUNDER_BITS);
        this.life = (short) (Float.floatToRawIntBits(life * UNIT + ROUNDER) - ROUNDER_BITS);
        this.color = color;
    }

    /** 1.5 * 2^23: added to a float of less than 2^22, its whole part lands in the low bits, rounded to even. */
    private static final float ROUNDER = 12582912f;
    private static final int ROUNDER_BITS = 0x4B400000;

    /**
     * To the nearest unit, halves to even, for |value| below 4096 units. Neither Math.round nor a cast to int: their saturating
     * conversion is scalar code on x86 even in a vectorized loop and made the move 15 to 25 times slower (D-2026-12-22-16).
     */
    private static short fixed(float value) {
        return (short) (Float.floatToRawIntBits(value * UNIT + ROUNDER) - ROUNDER_BITS);
    }

    public void step(float time) {
        float vx = this.vx / UNIT, vy = this.vy / UNIT + GRAVITY * time;
        float x = this.x / UNIT + vx * time, y = this.y / UNIT + vy * time;
        // It jumps off the floor and loses speed.
        if (y < 0) {
            y = -y;
            vy = -vy * 0.6f;
            vx *= 0.8f;
        }
        this.x = fixed(x);
        this.y = fixed(y);
        this.vx = fixed(vx);
        this.vy = fixed(vy);
        this.life = fixed(this.life / UNIT - time);
    }

    public boolean out() { return life <= 0; }
    public float x() { return x / UNIT; }
    public float y() { return y / UNIT; }
    public float life() { return life / UNIT; }
    public int color() { return color; }
}
