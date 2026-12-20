package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;

/** Columns, rows and a value as one parameter. */
public record ColumnWorld(SharedColumns<Body> bodies, SharedArray<Integer> hits, float time) {}
