package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;

/** Records returned by native methods; a plain Java run prints the same. */
public final class RecordResultsApp {
    private RecordResultsApp() {}

    public static void main(String[] args) {
        StringBuilder text = new StringBuilder();
        for (int length : new int[] {0, 1, 9, 1000}) {
            try (SharedArray<Body> bodies = SharedArray.of(Body.class, length)) {
                for (int index = 0; index < length; index++) {
                    bodies.set(index, new Body(new Position(index, index % 13, -index * 0.5f), index % 4, index));
                }
                text.append(RecordResults.centre(bodies)).append('\n');
            }
        }
        for (int seed : new int[] {0, 1, 25, -7, 1000, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            text.append(RecordResults.mixed(seed, true)).append(' ').append(RecordResults.mixed(seed, false)).append('\n');
        }
        text.append(RecordResults.settings(0.75f, true)).append(' ').append(RecordResults.settings(-0f, false)).append('\n');
        try (SharedArray<Integer> values = SharedArray.of(int.class, 3)) {
            values.set(1, 40);
            text.append(RecordResults.divided(9, 1, values)).append('\n');
            for (int by : new int[] {0, 3, -1}) {
                try {
                    text.append(RecordResults.divided(9, by, values)).append('\n');
                } catch (RuntimeException failure) {
                    text.append(failure.getClass().getSimpleName()).append('\n');
                }
            }
        }
        RecordResults sums = new RecordResults(0.5f);
        for (int index = 0; index < 20; index++) {
            Position total = sums.add(new Body(new Position(index, -index, index * 0.25f), index % 3, index));
            if (index % 5 == 0) text.append(total).append(' ').append(sums.summary(index)).append('\n');
        }
        text.append(sums.average()).append('\n');
        sums.close();
        // Many threads at once: each has its own slots.
        Thread[] threads = new Thread[4];
        final long[] sums2 = new long[threads.length];
        for (int t = 0; t < threads.length; t++) {
            final int id = t;
            threads[t] = new Thread(() -> {
                long sum = 0;
                for (int seed = 0; seed < 20_000; seed++) {
                    Mixed value = RecordResults.mixed(seed * (id + 1), seed % 2 == 0);
                    sum = sum * 31 + value.big() + value.whole() + value.letter() + (value.flag() ? 1 : 0) + Double.doubleToLongBits(value.wide());
                }
                sums2[id] = sum;
            });
            threads[t].start();
        }
        for (Thread thread : threads) {
            try {
                thread.join();
            } catch (InterruptedException failure) {
                throw new IllegalStateException(failure);
            }
        }
        for (long sum : sums2) text.append(sum).append(' ');
        System.out.println(text);
    }
}
