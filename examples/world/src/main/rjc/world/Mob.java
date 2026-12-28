package world;

/** Something that moves. */
public sealed interface Mob permits Zombie, Fish {
    Pos pos();

    Mob step(World world, long tick);

    default char symbol() {
        return switch (this) {
            case Zombie z -> z.health() > 5 ? 'Z' : 'z';
            case Fish f -> 'f';
        };
    }
}
