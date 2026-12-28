package world;

/** Walks to its target. */
public record Zombie(Pos pos, Pos target, int health) implements Mob {
    @Override public Mob step(World world, long tick) {
        int dx = Integer.signum(target.x() - pos.x()), dy = Integer.signum(target.y() - pos.y());
        Pos next = tick % 2 == 0 ? pos.plus(dx, 0) : pos.plus(0, dy);
        if (!world.inside(next.x(), next.y())) return this;
        return switch (world.get(next.x(), next.y())) {
            case STONE, GOLD -> new Zombie(pos, target, health - 1);
            case WATER -> new Zombie(next, target, health - 2);
            default -> new Zombie(next, target, health);
        };
    }
}
