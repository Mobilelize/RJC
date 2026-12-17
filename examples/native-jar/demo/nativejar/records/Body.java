package demo.nativejar.records;

/** One record is the layout on both sides: a Rust struct in native code, and the same bytes read and written by Java. */
public record Body(Position position, float speed, int id) {}
