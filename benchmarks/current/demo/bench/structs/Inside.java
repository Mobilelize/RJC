package demo.bench.structs;

/** Native Java code that calls Rust in a loop: from the same crate, and from one of its own. */
public final class Inside {
    private Inside() {}

    public static double same(int rounds) {
        double sum = 0;
        for (int round = 0; round < rounds; round++) sum = Calls.number(sum * 0.5);
        return sum;
    }

    public static double apart(int rounds) {
        double sum = 0;
        for (int round = 0; round < rounds; round++) sum = Apart.number(sum * 0.5);
        return sum;
    }
}
