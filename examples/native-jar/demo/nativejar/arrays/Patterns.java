package demo.nativejar.arrays;

/**
 * Records taken apart by patterns, which javac has from Java 21 on. The native JAR runs them on Java 8 too: the
 * bodies are Rust.
 */
public final class Patterns {
    private Patterns() {}

    private static Mark mark(int x) {
        return new Mark((byte) x, x * 3L, x > 2, (short) (x + 1), 'q', new Step(x * 2, x / 2.0), x + 0.5f, -x);
    }

    /** Nested patterns, var, and a pattern on a value that has no name. */
    public static long apart(int x) {
        Mark mark = mark(x);
        double sum = 0;
        if (mark instanceof Mark(byte kind, long key, var seen, short small, char letter, Step(int at, double cost), float part, int last) && seen) {
            sum = kind + key + small + letter + at * cost + part + last;
        } else {
            sum = -1;
        }
        if (mark(x + 1) instanceof Mark m && m.last() < 0) sum += m.key() * 1000;
        if (!(mark.step() instanceof Step(int at, double cost))) return 0;
        return (long) ((sum * 10 + at - cost) * 8);
    }

    /** The record changes after the pattern read it, and in each round of the loop. */
    public static long rounds(int count) {
        Step step = new Step(1, 1);
        long sum = 0;
        for (int i = 0; i < count; i++) {
            if (i % 3 != 1 && step instanceof Step(int at, double cost) && at < 1000) {
                step = new Step(at * 2 + i, cost + 0.5);
                sum = sum * 7 + at + (long) (cost * 2);
            }
        }
        return step instanceof Step(int at, double cost) ? sum * 11 + at + (long) cost : -1;
    }

    /** A switch on a record: the first pattern whose guard is true. */
    public static long chosen(int x) {
        Mark mark = mark(x);
        long sum = switch (mark) {
            case Mark(byte kind, long key, var _, var _, char letter, Step(int at, double cost), float _, int last) when at > 9 && letter == 'q' -> key + last;
            case Mark m when m.seen() -> {
                if (m.last() == -3) yield 33;
                yield m.key() * 2;
            }
            case Mark(byte kind, long key, boolean seen, short small, char letter, Step step, float part, int last) -> small - kind;
        };
        boolean costly = mark.step() instanceof Step(int at, double cost) && cost > at / 4 + 1;
        if (costly) sum ^= 5;
        switch (mark.step()) {
            case Step(int at, double cost) when at < 0:
                sum += 1000;
                break;
            case Step(int at, double cost) when cost > 1:
                if (at > 90) break;
                return sum * 3 + at;
            default:
                sum += 7;
        }
        return sum;
    }
}
