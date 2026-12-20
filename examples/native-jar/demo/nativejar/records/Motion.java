package demo.nativejar.records;

import dev.rjc.runtime.Columnar;

/** A moving thing: an ordinary class whose objects are rows of columns. */
@Columnar
public final class Motion {
    private static final float FLOOR = -50;
    private Position at;
    private double speed;
    private int steps;
    private boolean stopped;

    public Motion(float x, double speed) {
        at = new Position(x, 0, 1);
        this.speed = speed;
    }

    public void advance(float time) {
        if (stopped) return;
        at = new Position(at.x() + (float) speed * time, at.y() - time, at.z());
        steps++;
        if (low()) land();
    }

    private boolean low() {
        return this.at.y() < FLOOR;
    }

    private void land() {
        at = new Position(at.x(), FLOOR, at.z());
        stopped = true;
        speed = 0;
    }

    public void push(Position by, int parts) {
        speed += by.x() / (100 / parts);
    }

    public float x() { return at.x(); }
    public Position at() { return at; }
    public double speed() { return speed; }
    public int steps() { return steps; }
    public boolean stopped() { return stopped; }
}
