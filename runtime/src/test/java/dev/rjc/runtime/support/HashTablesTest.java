package dev.rjc.runtime.support;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * hashbrown's group width by machine, and capacity_to_buckets' smallest capacities
 * (hashbrown 0.16.1 src/control/group/mod.rs 1-39, src/raw/mod.rs 133-138). The rustc-computed
 * collection tests check the width of the machine that runs them; this checks the other.
 */
class HashTablesTest {
    @Test void groupWidthFollowsTheMachine() {
        assertEquals(16, HashTables.groupWidth("amd64"));
        assertEquals(16, HashTables.groupWidth("x86_64"));
        assertEquals(16, HashTables.groupWidth("x86"));
        assertEquals(8, HashTables.groupWidth("aarch64"));
        assertEquals(8, HashTables.groupWidth("arm64"));
    }

    @Test void smallestCapacityByWidthAndEntrySize() {
        assertEquals(14, HashTables.minCapacity(16, 1));
        assertEquals(7, HashTables.minCapacity(16, 2));
        assertEquals(7, HashTables.minCapacity(16, 3));
        assertEquals(3, HashTables.minCapacity(16, 4));
        assertEquals(7, HashTables.minCapacity(8, 1));
        assertEquals(3, HashTables.minCapacity(8, 2));
        assertEquals(3, HashTables.minCapacity(8, 16));
    }
}
