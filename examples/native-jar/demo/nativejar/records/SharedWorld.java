package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;

/** Native methods that take whole records, and that several threads run on parts of one array. */
public final class SharedWorld {
    private SharedWorld() {}

    /** A record of plain values. */
    public static float strength(Settings settings, int times) {
        Position wind = settings.wind();
        return settings.bounce() ? (wind.x() + wind.y() + wind.z()) * times : settings.time();
    }

    /** Moves all bodies and counts which ones left the box. */
    public static int step(World world) {
        SharedArray<Body> bodies = world.bodies();
        int left = 0;
        for (int index = 0; index < bodies.length(); index++) {
            Body body = bodies.get(index);
            Position next = moved(body, world.settings());
            if (next.x() > 100) {
                SharedArray<Integer> hits = world.hits();
                hits.set(index, hits.get(index) + world.tick());
                if (world.settings().bounce()) next = new Position(0, next.y(), next.z());
                left++;
            }
            bodies.set(index, new Body(next, body.speed(), body.id()));
        }
        return left + marks(world, 0) + marks(world, bodies.length() - 1);
    }

    private static Position moved(Body body, Settings settings) {
        Position at = body.position();
        float way = body.speed() * settings.time();
        return new Position(at.x() + way + settings.wind().x(), at.y() + settings.wind().y(), at.z());
    }

    private static int marks(World world, int index) {
        return world.bodies().length() == 0 ? 0 : world.hits().get(index);
    }

    /** Work for one part: start is the index of its first element in the whole array. */
    public static void number(SharedArray<Integer> part, int start) {
        for (int index = 0; index < part.length(); index++) part.set(index, (start + index) * 3 + part.get(index));
    }

    /** Fails in the parts that begin at the limit or later. */
    public static void below(SharedArray<Integer> part, int start, int limit) {
        part.set(start < limit ? 0 : part.length(), start);
    }
}
