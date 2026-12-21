package demo.nativejar.records;

import dev.rjc.runtime.Columnar;

/** A ball on a table. Its methods may take another ball and change both. */
@Columnar
public final class Ball {
    private double x, y, vx, vy;
    private double radius;
    private int hits;

    public Ball(double x, double y, double vx, double vy, double radius) {
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
        this.radius = radius;
    }

    public void move(double time, double size) {
        x += vx * time;
        y += vy * time;
        if (x < radius && vx < 0 || x > size - radius && vx > 0) vx = -vx;
        if (y < radius && vy < 0 || y > size - radius && vy > 0) vy = -vy;
    }

    public boolean touches(Ball other) {
        double dx = other.x - x;
        double dy = other.y - y;
        double both = radius + other.radius;
        return dx * dx + dy * dy < both * both;
    }

    /** Two balls that come closer exchange their speeds along the line between them; the area is the mass. */
    public void bounce(Ball other) {
        double dx = other.x - x;
        double dy = other.y - y;
        double square = dx * dx + dy * dy;
        double closing = (other.vx - vx) * dx + (other.vy - vy) * dy;
        if (closing >= 0 || square == 0) return;
        double mass = radius * radius;
        double otherMass = other.radius * other.radius;
        double push = 2 * closing / ((mass + otherMass) * square);
        vx += push * otherMass * dx;
        vy += push * otherMass * dy;
        other.vx -= push * mass * dx;
        other.vy -= push * mass * dy;
        hits++;
        other.hit();
    }

    private void hit() { hits++; }

    public double energy() { return radius * radius * (vx * vx + vy * vy) / 2; }
    public double x() { return x; }
    public double y() { return y; }
    public int hits() { return hits; }
}
