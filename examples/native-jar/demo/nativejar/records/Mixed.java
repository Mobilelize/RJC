package demo.nativejar.records;

/** Every primitive type, in an order that needs padding. */
public record Mixed(byte small, double wide, boolean flag, char letter, short half, long big, float real, int whole) {}
