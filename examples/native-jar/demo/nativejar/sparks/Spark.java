package demo.nativejar.sparks;

import dev.rjc.runtime.Columnar;

/** One spark: an ordinary class whose objects are rows of columns. */
@Columnar
public final class Spark {
    private static final float GRAVITY = -9.8f;
    private float x, y, vx, vy;
    /** Seconds until it goes out. */
    private float life;
    private int color;

    public Spark(float x, float y, float vx, float vy, float life, int color) {
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
        this.life = life;
        this.color = color;
    }

    public void step(float time) {
        vy += GRAVITY * time;
        x += vx * time;
        y += vy * time;
        life -= time;
        // It jumps off the floor and loses speed.
        if (y < 0) {
            y = -y;
            vy = -vy * 0.6f;
            vx *= 0.8f;
        }
    }

    public boolean out() { return life <= 0; }
    public float x() { return x; }
    public float y() { return y; }
    public float life() { return life; }
    public int color() { return color; }
}
