package world;

/** Stays in the water. */
public record Fish(Pos pos, int direction) implements Mob {
    @Override public Mob step(World world, long tick) {
        Pos next = pos.plus(direction, 0);
        if (world.inside(next.x(), next.y()) && world.get(next.x(), next.y()) == Block.WATER) return new Fish(next, direction);
        return new Fish(pos, -direction);
    }
}
