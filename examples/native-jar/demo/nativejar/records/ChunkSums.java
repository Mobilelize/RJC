package demo.nativejar.records;

import dev.rjc.runtime.Guarantee;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedColumnsView;

/** A result for each chunk of a store, which ChunkResults computes again only where a chunk changed. */
public final class ChunkSums {
    private ChunkSums() {}

    /** The sum of x over rows from up to to. Proven pure: it reads only its arguments, so an unchanged chunk keeps its sum. */
    @Guarantee(profile = Guarantee.Profile.PURE)
    public static double sumX(SharedColumnsView<Body> bodies, int from, int to) {
        double sum = 0;
        for (int row = from; row < to; row++) sum += bodies.get(row).position().x();
        return sum;
    }

    /** Moves every body: a scan, which changes every chunk. */
    public static void push(SharedColumns<Body> bodies, float by) {
        for (int index = 0; index < bodies.length(); index++) {
            Body body = bodies.get(index);
            Position at = body.position();
            bodies.set(index, new Body(new Position(at.x() + by, at.y(), at.z()), body.speed(), body.id()));
        }
    }
}
