package demo.nativejar.records;

import dev.rjc.runtime.Columnar;

/** Runs after another one, which it knows by its key in the store. */
@Columnar
public final class Chaser {
    private float x, y;
    private float speed;
    private int lost;
    private long target;

    public Chaser(float x, float y, float speed, long target) {
        this.x = x;
        this.y = y;
        this.speed = speed;
        this.target = target;
    }

    public void follow(Chaser other, float time) {
        x += (other.x - x) * speed * time;
        y += (other.y - y) * speed * time;
    }

    public void aim(long key) { target = key; }

    public void lose() {
        target = 0;
        lost++;
    }

    public long target() { return target; }
    public int lost() { return lost; }
    public float x() { return x; }
    public float y() { return y; }
}
