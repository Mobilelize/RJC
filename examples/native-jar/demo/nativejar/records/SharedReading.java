package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedView;

/** Native methods that read an array which other threads read at the same time. */
public final class SharedReading {
    private SharedReading() {}

    /** Pulls each position of this thread's part towards all others. */
    public static void pull(Scene scene, float time) {
        SharedView<Position> before = scene.before();
        for (int index = 0; index < scene.after().length(); index++) {
            Position at = before.get(scene.start() + index);
            float x = 0;
            float y = 0;
            for (int other = 0; other < before.length(); other++) {
                Position there = before.get(other);
                float aside = there.x() - at.x();
                float up = there.y() - at.y();
                float pull = weight(scene.masses(), other) / (1 + aside * aside + up * up);
                x += aside * pull;
                y += up * pull;
            }
            scene.after().set(index, new Position(at.x() + x * time, at.y() + y * time, at.z()));
        }
    }

    private static float weight(SharedView<Float> masses, int index) {
        return masses.get(index);
    }

    /** One view twice, beside an array. */
    public static int compare(SharedView<Integer> left, SharedView<Integer> right, SharedArray<Integer> result, int shift) {
        int equal = 0;
        for (int index = 0; index < result.length(); index++) {
            int difference = left.get(index) - right.get(index + shift);
            if (difference == 0) equal++;
            result.set(index, difference);
        }
        return equal;
    }
}
