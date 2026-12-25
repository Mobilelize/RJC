package demo.nativejar.arrays;

/** A record with each size of primitive, padding between them, and a record in it. */
public record Mark(byte kind, long key, boolean seen, short small, char letter, Step step, float part, int last) {}
