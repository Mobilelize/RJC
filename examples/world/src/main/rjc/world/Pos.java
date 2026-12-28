package world;

/** A place in the world. */
public record Pos(int x, int y) {
    public Pos plus(int dx, int dy) {
        return new Pos(x + dx, y + dy);
    }

    public int distance(Pos other) {
        return Math.abs(x - other.x) + Math.abs(y - other.y);
    }
}
