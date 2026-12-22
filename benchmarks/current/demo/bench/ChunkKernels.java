package demo.bench;

import dev.rjc.runtime.Guarantee;
import dev.rjc.runtime.bridge.SharedColumnsView;

/** The work of ChunkKernelsApp: the sum of x over some rows, proven pure. */
public final class ChunkKernels {
    private ChunkKernels() {}

    @Guarantee(profile = Guarantee.Profile.PURE)
    public static double sumX(SharedColumnsView<Particle> rows, int from, int to) {
        double sum = 0;
        for (int row = from; row < to; row++) sum += rows.get(row).x();
        return sum;
    }
}
