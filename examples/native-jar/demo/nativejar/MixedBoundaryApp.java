package demo.nativejar;

import java.util.concurrent.atomic.AtomicInteger;

public final class MixedBoundaryApp {
    private MixedBoundaryApp() {}

    public static void main(String[] args) {
        var score = new AtomicInteger(Integer.MAX_VALUE);
        if (MixedBoundary.apply(score, 7) != 5 || score.get() != 5) {
            throw new AssertionError("expected Java integer overflow and a JVM-side update");
        }
        try {
            MixedBoundary.apply(null, 7);
            throw new AssertionError("expected the JVM-side read to fail");
        } catch (NullPointerException expected) {
            System.out.println("Mixed boundary verified");
        }
    }
}
