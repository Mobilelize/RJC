package demo.nativejar.values;

import dev.rjc.runtime.NativeObject;

/** A native object that refuses: in its constructor, in its methods, and through a private method. */
public final class Purse implements NativeObject {
    private final int[] coins;
    private long total;

    public Purse(int kinds, long total) {
        if (kinds <= 0) throw new IllegalArgumentException("a purse for " + kinds + " kinds of coins");
        coins = new int[kinds];
        this.total = total;
        if (total < 0) throw new IllegalStateException("a debt of " + -total);
    }

    /** Counts the call before it may fail, as Java does. */
    public long take(long amount) {
        coins[0]++;
        if (amount > total) throw new IllegalStateException("only " + total + " left, not " + amount + " (call " + coins[0] + ")");
        total -= positive(amount);
        return total;
    }

    private long positive(long amount) {
        if (amount >= 0) return amount;
        throw new IllegalArgumentException("amount " + amount);
    }

    public int calls() {
        return coins[0];
    }
}
