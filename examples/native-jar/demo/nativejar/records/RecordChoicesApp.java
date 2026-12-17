package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;

/** Prints the records of RecordChoices; the same on the JVM and in native code. */
public final class RecordChoicesApp {
    private RecordChoicesApp() {}

    public static void main(String[] args) {
        StringBuilder text = new StringBuilder();
        try (SharedArray<Body> bodies = SharedArray.of(Body.class, 6)) {
            for (int index = 0; index < 6; index++) {
                bodies.set(index, new Body(new Position(index - 2.5f, index * 2, -index), index * 0.75f, index));
            }
            for (int a = 0; a < 6; a++) {
                for (int b = 0; b < 6; b += 2) text.append(RecordChoices.closer(bodies, a, b, (a + b) % 3)).append(' ');
            }
            text.append('\n');
            try {
                RecordChoices.closer(bodies, 1, 9, 0);
            } catch (IndexOutOfBoundsException failure) {
                text.append("IndexOutOfBoundsException ");
            }
            RecordChoices.reset(bodies, 2);
            for (int index = 0; index < 6; index++) text.append(bodies.get(index)).append(' ');
            text.append('\n');
        }
        text.append(RecordChoices.settle(0.5f, true)).append(' ').append(RecordChoices.settle(0.5f, false)).append('\n');
        text.append(RecordChoices.divided(3, 2)).append(' ').append(RecordChoices.divided(9, 2)).append(' ');
        try {
            RecordChoices.divided(1, 0);
        } catch (ArithmeticException failure) {
            text.append("ArithmeticException ");
        }
        for (float x : new float[] {-1, -0f, 0f, 2, Float.NaN}) {
            for (float y : new float[] {-1, 0f, 3}) text.append(RecordChoices.quadrant(x, y).x()).append(',').append(RecordChoices.quadrant(x, y).y()).append(' ');
        }
        text.append('\n');
        for (float a : new float[] {-1, 0, Float.NaN, 5}) {
            for (float b : new float[] {-1, 2, Float.NaN}) text.append(RecordChoices.ordered(a, b)).append(' ');
        }
        text.append('\n');
        try (RecordChoices choices = new RecordChoices(1.5f)) {
            for (int step = 0; step < 5; step++) text.append(choices.clamp(2.75f)).append(' ');
        }
        System.out.println(text);
    }
}
