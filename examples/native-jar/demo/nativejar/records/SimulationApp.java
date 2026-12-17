package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedView;

/** A native object over shared arrays; a plain Java run prints the same. */
public final class SimulationApp {
    private SimulationApp() {}

    public static void main(String[] args) {
        StringBuilder text = new StringBuilder();
        Simulation first = new Simulation(9.5f);
        Simulation second = new Simulation(1.25f);
        for (int length : new int[] {0, 1, 7, 1000}) {
            try (SharedArray<Body> bodies = SharedArray.of(Body.class, length);
                 SharedArray<Integer> hits = SharedArray.of(int.class, length);
                 SharedArray<Float> masses = SharedArray.of(float.class, length)) {
                for (int index = 0; index < length; index++) {
                    bodies.set(index, new Body(new Position(index, index % 11, 0), index % 5 + 0.5f, index));
                    masses.set(index, (index * 37 % 101) / 7f);
                }
                for (int round = 0; round < 6; round++) {
                    text.append(first.step(bodies, 0.125f)).append(' ').append(second.step(bodies, 0.5f)).append(' ');
                }
                Settings settings = new Settings(0.25f, new Position(0, 0, 0), true);
                for (int tick = 1; tick < 4; tick++) text.append(second.stepWorld(new World(bodies, hits, settings, tick))).append(' ');
                try (SharedView<Float> view = masses.view()) {
                    text.append(first.heaviest(view)).append(' ').append(second.heaviest(view)).append(' ');
                }
                text.append(first.merge(second, hits)).append(' ');
                try {
                    first.mark(hits, length);
                    text.append("marked ");
                } catch (IndexOutOfBoundsException failure) {
                    text.append(failure.getClass().getSimpleName()).append(' ');
                }
                if (length > 0) first.mark(hits, length - 1);
                long sum = 0;
                for (int index = 0; index < length; index++) {
                    Body body = bodies.get(index);
                    sum = sum * 31 + Float.floatToIntBits(body.position().y()) + Float.floatToIntBits(body.position().z()) + hits.get(index);
                }
                text.append(sum).append(' ').append(first.summary()).append(' ').append(second.summary()).append('\n');
            }
        }
        first.close();
        second.close();
        System.out.print(text);
    }
}
