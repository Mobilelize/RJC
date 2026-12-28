package world;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Runs the mobs of a world. */
public final class Game {
    private Game() {}

    /** Runs all mobs for some ticks and tells what became of them. */
    public static String run(World world, Pos start, int zombies, int ticks) {
        List<Mob> mobs = new ArrayList<>();
        for (int i = 0; i < zombies; i++) mobs.add(new Zombie(new Pos(i * 3 % world.width(), 0), start, 10));
        mobs.add(new Fish(start, 1));
        for (long tick = 0; tick < ticks; tick++) {
            for (int i = 0; i < mobs.size(); i++) mobs.set(i, mobs.get(i).step(world, tick));
            mobs.removeIf(mob -> mob instanceof Zombie z && z.health() <= 0);
        }
        String symbols = "";
        for (Mob mob : mobs) symbols += mob.symbol();
        Optional<Mob> nearest = mobs.stream().min((a, b) -> Integer.compare(a.pos().distance(start), b.pos().distance(start)));
        int far = mobs.stream().mapToInt(mob -> mob.pos().distance(start)).max().orElse(0);
        return String.format("%d left (%s), nearest %d, farthest %d", mobs.size(), symbols, nearest.map(mob -> mob.pos().distance(start)).orElse(-1), far);
    }
}
