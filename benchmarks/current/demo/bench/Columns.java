package demo.bench;

import dev.rjc.runtime.bridge.SharedArray;

/** The fields of {@link Entity}, each in an array of its own. */
public record Columns(SharedArray<Float> x, SharedArray<Float> y, SharedArray<Float> z, SharedArray<Float> vx,
        SharedArray<Float> vy, SharedArray<Float> vz, SharedArray<Float> r, SharedArray<Float> f7,
        SharedArray<Float> f8, SharedArray<Float> f9, SharedArray<Float> f10, SharedArray<Float> f11,
        SharedArray<Float> f12, SharedArray<Float> f13, SharedArray<Float> f14, SharedArray<Float> f15) {}
