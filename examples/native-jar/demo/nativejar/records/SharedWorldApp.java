package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import java.util.ArrayList;

/** Whole records at the boundary, and several threads on one array; a plain Java run prints the same. */
public final class SharedWorldApp {
    private SharedWorldApp() {}

    public static void main(String[] args) throws Exception {
        var text = new StringBuilder();
        var settings = new Settings(0.5f, new Position(1.5f, -0.25f, 8), true);
        text.append(SharedWorld.strength(settings, 3)).append(' ')
                .append(SharedWorld.strength(new Settings(7, settings.wind(), false), 3)).append('\n');
        for (int length : new int[] {0, 1, 5, 1000}) {
            try (var bodies = SharedArray.of(Body.class, length); var hits = SharedArray.of(int.class, length)) {
                for (int index = 0; index < length; index++) bodies.set(index, new Body(new Position(index, 0, 0), index % 7, index));
                for (int tick = 1; tick < 5; tick++) text.append(SharedWorld.step(new World(bodies, hits, settings, tick))).append(' ');
                // The same step, by threads of our own, each with a part of both arrays.
                for (int tick = 5; tick < 9; tick++) text.append(threads(bodies, hits, settings, tick)).append(' ');
                text.append(sum(bodies, hits)).append('\n');
            }
        }
        try (var numbers = SharedArray.of(int.class, 100_003)) {
            for (int parts : new int[] {1, 2, 7, 64}) numbers.parallel(parts, part -> SharedWorld.number(part, part.start()));
            numbers.parallel(part -> SharedWorld.number(part, part.start()));
            long sum = 0;
            for (int index = 0; index < numbers.length(); index++) sum = sum * 31 + numbers.get(index);
            text.append(sum).append('\n');
            // Every part runs; the failure of the first part that failed is thrown, and the array is whole again.
            text.append(attempt(() -> numbers.parallel(4, part -> SharedWorld.below(part, part.start(), 50_001)))).append('\n')
                    .append(numbers.get(0)).append(' ').append(numbers.get(25_000)).append(' ').append(numbers.get(50_001)).append('\n');
        }
        try (var array = SharedArray.of(int.class, 10)) {
            var parts = array.split(3);
            for (var part : parts) text.append(part.start()).append('+').append(part.length()).append(' ');
            text.append(attempt(() -> array.get(0))).append('\n').append(attempt(array::claim)).append('\n')
                    .append(attempt(array::close)).append('\n').append(attempt(() -> SharedWorld.number(array, 0))).append('\n');
            parts.get(1).claim();
            text.append(attempt(() -> parts.get(1).get(3))).append('\n');
            // A part of a part.
            for (var small : parts.get(1).split(2)) {
                small.claim();
                SharedWorld.number(small, small.start());
                small.close();
            }
            for (var part : parts) part.close();
            array.claim();
            for (int index = 0; index < 10; index++) text.append(array.get(index)).append(' ');
            text.append('\n');
        }
        System.out.print(text);
    }

    private static int threads(SharedArray<Body> bodies, SharedArray<Integer> hits, Settings settings, int tick) throws Exception {
        int count = 3;
        var bodyParts = bodies.split(count);
        var hitParts = hits.split(count);
        var left = new int[count];
        var workers = new ArrayList<Thread>();
        for (int index = 0; index < count; index++) {
            int mine = index;
            var worker = new Thread(() -> {
                try (var body = bodyParts.get(mine); var hit = hitParts.get(mine)) {
                    body.claim();
                    hit.claim();
                    left[mine] = SharedWorld.step(new World(body, hit, settings, tick));
                }
            });
            worker.start();
            workers.add(worker);
        }
        for (var worker : workers) worker.join();
        bodies.claim();
        hits.claim();
        return left[0] + left[1] * 7 + left[2] * 49;
    }

    private static long sum(SharedArray<Body> bodies, SharedArray<Integer> hits) {
        long sum = 0;
        for (int index = 0; index < bodies.length(); index++) {
            Body body = bodies.get(index);
            sum = sum * 31 + Float.floatToIntBits(body.position().x()) + Float.floatToIntBits(body.position().y()) + hits.get(index);
        }
        return sum;
    }

    private static String attempt(Runnable action) {
        try {
            action.run();
            return "done";
        } catch (RuntimeException failure) {
            return failure.toString();
        }
    }
}
