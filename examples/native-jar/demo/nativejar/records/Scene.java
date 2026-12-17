package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedView;

/** What one thread works on: it reads everything and writes its own part. */
public record Scene(SharedView<Position> before, SharedView<Float> masses, SharedArray<Position> after, int start) {}
