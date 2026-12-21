package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedColumnsView;

/** What code may read and not change. */
public record Seen(SharedColumnsView<Chaser> all) {}
