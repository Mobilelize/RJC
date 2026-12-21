package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedIds;

/** What a step needs. */
public record Chase(SharedColumns<Chaser> all, SharedIds<Chaser> ids, float time) {}
