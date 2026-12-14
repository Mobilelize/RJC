package demo.nativejar;

import dev.rjc.runtime.SharedArray;
import dev.rjc.runtime.SharedView;

/** What one thread works on: it reads everything and writes its own part. */
public record Scene(SharedView<Position> before, SharedView<Float> masses, SharedArray<Position> after, int start) {}
