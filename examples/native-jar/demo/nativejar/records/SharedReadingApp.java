package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;

/** Many threads read one array and each writes a part of another; a plain Java run prints the same. */
public final class SharedReadingApp {
    private SharedReadingApp() {}

    public static void main(String[] args) throws Exception {
        var text = new StringBuilder();
        for (int length : new int[] {0, 1, 300}) {
            try (var first = SharedArray.of(Position.class, length); var second = SharedArray.of(Position.class, length);
                    var weights = SharedArray.of(float.class, length)) {
                for (int index = 0; index < length; index++) {
                    first.set(index, new Position(index % 17, index % 5, index));
                    weights.set(index, 1f + index % 3);
                }
                SharedArray<Position> now = first;
                SharedArray<Position> next = second;
                try (var masses = weights.view()) {
                    for (int step = 0; step < 6; step++) {
                        try (var before = now.view()) {
                            next.parallel(1 + step, part -> SharedReading.pull(new Scene(before, masses, part, part.start()), 0.01f));
                        }
                        var swap = now;
                        now = next;
                        next = swap;
                    }
                }
                long sum = 0;
                for (int index = 0; index < length; index++) {
                    Position at = now.get(index);
                    sum = sum * 31 + Float.floatToIntBits(at.x()) * 7L + Float.floatToIntBits(at.y()) + (long) at.z();
                }
                text.append(sum).append('\n');
            }
        }
        try (var numbers = SharedArray.of(int.class, 5); var result = SharedArray.of(int.class, 4)) {
            for (int index = 0; index < 5; index++) numbers.set(index, index / 2);
            var view = numbers.view();
            text.append(view.length()).append(' ').append(view.get(4)).append(' ').append(SharedReading.compare(view, view, result, 1)).append('\n')
                    .append(attempt(() -> SharedReading.compare(view, view, result, 2))).append('\n')
                    .append(attempt(() -> view.get(5))).append('\n')
                    .append(attempt(() -> numbers.get(0))).append('\n')
                    .append(attempt(() -> numbers.set(0, 1))).append('\n')
                    .append(attempt(numbers::close)).append('\n')
                    .append(attempt(numbers::view)).append('\n');
            view.close();
            view.close();
            numbers.set(0, 9);
            text.append(numbers.get(0)).append(' ').append(attempt(() -> view.get(0))).append('\n')
                    .append(attempt(() -> SharedReading.compare(view, view, result, 1))).append('\n');
            // Closed by another thread, the view leaves the array to whoever claims it.
            var other = numbers.view();
            var closer = new Thread(other::close);
            closer.start();
            closer.join();
            text.append(attempt(() -> numbers.get(0)).contains("claim()")).append(' ');
            numbers.claim();
            text.append(numbers.get(0)).append('\n');
        }
        System.out.print(text);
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
