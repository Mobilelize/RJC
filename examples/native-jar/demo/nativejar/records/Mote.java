package demo.nativejar.records;

/** A particle of one of four kinds, which move in four ways: the fixture of grouping by key (MoteGroups). */
public record Mote(float x, float y, float vx, float vy, int kind) {}
