package demo.nativejar;

import java.util.concurrent.atomic.AtomicInteger;

public final class MixedBoundary {
    private MixedBoundary() {}

    public static int apply(AtomicInteger score, int bonus) {
        int next = calculate(score.get(), bonus);
        score.set(next);
        return next;
    }

    public static int calculate(int score, int bonus) {
        return score * 2 + bonus;
    }
}
