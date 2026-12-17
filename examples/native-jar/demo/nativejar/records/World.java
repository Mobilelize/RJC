package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;

/** Everything a native method works on, as one record: like a Rust struct of slices and values. */
public record World(SharedArray<Body> bodies, SharedArray<Integer> hits, Settings settings, int tick) {}
