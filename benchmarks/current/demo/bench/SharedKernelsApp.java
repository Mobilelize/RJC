package demo.bench;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedView;
import dev.rjc.rust.primitive.slice.SliceMutF32;
import dev.rjc.rust.primitive.slice.SliceMutI32;

/** Times one case per process: {@code <records> <case>}. */
public final class SharedKernelsApp {
    private SharedKernelsApp() {}

    private static void javaShared(SharedArray<Particle> particles, float time) {
        for (int i = 0; i < particles.length(); i++) {
            Particle p = particles.get(i);
            particles.set(i, new Particle(p.x() + p.y() * time, p.y(), p.z(), p.id()));
        }
    }

    private static void javaHeavy(SharedArray<Particle> particles, float time) {
        for (int i = 0; i < particles.length(); i++) {
            Particle p = particles.get(i);
            float x = p.x();
            float y = p.y();
            for (int round = 0; round < 32; round++) {
                float next = x + y * time;
                y = y - x * time;
                x = next;
            }
            particles.set(i, new Particle(x, y, p.z(), p.id()));
        }
    }

    private static void javaNeighbours(SharedView<Particle> all, SharedArray<Particle> part, int start) {
        for (int i = 0; i < part.length(); i++) {
            Particle p = all.get(start + i);
            float pull = 0;
            for (int j = 0; j < all.length(); j++) {
                float away = all.get(j).x() - p.x();
                pull += away / (1 + away * away);
            }
            part.set(i, new Particle(p.x(), pull, p.z(), p.id()));
        }
    }

    private static void javaNeighbours(Particle[] all, Particle[] next) {
        for (int i = 0; i < next.length; i++) {
            Particle p = all[i];
            float pull = 0;
            for (Particle other : all) {
                float away = other.x() - p.x();
                pull += away / (1 + away * away);
            }
            next[i] = new Particle(p.x(), pull, p.z(), p.id());
        }
    }

    private static float javaSum(SharedArray<Particle> particles) {
        float sum = 0;
        for (int i = 0; i < particles.length(); i++) sum += particles.get(i).x();
        return sum;
    }

    private static void javaObjects(Particle[] particles, float time) {
        for (int i = 0; i < particles.length; i++) {
            Particle p = particles[i];
            particles[i] = new Particle(p.x() + p.y() * time, p.y(), p.z(), p.id());
        }
    }

    private static void javaFloats(float[] values, float time) {
        for (int i = 0; i < values.length; i += 4) values[i] += values[i + 1] * time;
    }

    private static void javaNumbers(SharedArray<Integer> values) {
        for (int i = 0; i < values.length(); i++) values.set(i, values.get(i) * 31 + 1);
    }

    private static void javaArray(int[] values) {
        for (int i = 0; i < values.length; i++) values[i] = values[i] * 31 + 1;
    }

    private static void time(String name, int count, Runnable work) {
        int calls = Math.max(1, (name.startsWith("neighbours") ? 10_000_000 / count : 10_000_000) / count);
        double best = Double.MAX_VALUE;
        for (int round = 0; round < 20; round++) {
            long start = System.nanoTime();
            for (int call = 0; call < calls; call++) work.run();
            double ns = (System.nanoTime() - start) / (double) calls / count;
            if (round > 6) best = Math.min(best, ns);
        }
        System.out.printf("%d %s %.3f ns/record%n", count, name, best);
    }

    public static void main(String[] args) {
        int count = Integer.parseInt(args[0]);
        var shared = SharedArray.of(Particle.class, count);
        var objects = new Particle[count];
        var floats = new float[4 * count];
        var numbers = SharedArray.of(int.class, count);
        var array = new int[count];
        for (int i = 0; i < count; i++) {
            objects[i] = new Particle(i, 1, 2, i);
            shared.set(i, objects[i]);
            floats[4 * i] = i;
            floats[4 * i + 1] = 1;
        }
        switch (args[1]) {
            case "native-shared" -> time(args[1], count, () -> SharedKernels.step(shared, 0.1f));
            case "native-shared-sum" -> time(args[1], count, () -> SharedKernels.sum(shared));
            case "native-slice" -> time(args[1], count, () -> SharedKernels.stepSlice(new SliceMutF32(floats, 0, floats.length), 0.1f));
            case "java-shared" -> time(args[1], count, () -> javaShared(shared, 0.1f));
            case "java-shared-sum" -> time(args[1], count, () -> javaSum(shared));
            case "java-floats" -> time(args[1], count, () -> javaFloats(floats, 0.1f));
            case "java-objects" -> time(args[1], count, () -> javaObjects(objects, 0.1f));
            case "neighbours-java-objects" -> {
                var next = new Particle[count];
                time(args[1], count, () -> javaNeighbours(objects, next));
            }
            case "neighbours-java-view", "neighbours-native", "view-call" -> {
                int threads = args.length > 2 ? Integer.parseInt(args[2]) : 1;
                var next = SharedArray.of(Particle.class, count);
                var all = shared.view();
                if (args[1].equals("view-call")) {
                    time(args[1], count, () -> SharedKernels.touch(all));
                } else if (args[1].equals("neighbours-java-view")) {
                    time(args[1], count, () -> javaNeighbours(all, next, 0));
                } else if (threads == 1) {
                    time(args[1], count, () -> SharedKernels.neighbours(all, next, 0));
                } else {
                    time(args[1] + "-" + threads, count, () -> next.parallel(threads, part -> SharedKernels.neighbours(all, part, part.start())));
                }
            }
            case "heavy-native" -> time(args[1], count, () -> SharedKernels.heavy(shared, 0.001f));
            case "heavy-java" -> time(args[1], count, () -> javaHeavy(shared, 0.001f));
            case "heavy-native-parallel" -> {
                int threads = Integer.parseInt(args[2]);
                time(args[1] + "-" + threads, count, () -> shared.parallel(threads, part -> SharedKernels.heavy(part, 0.001f)));
            }
            case "step-native-parallel" -> {
                int threads = Integer.parseInt(args[2]);
                time(args[1] + "-" + threads, count, () -> shared.parallel(threads, part -> SharedKernels.step(part, 0.1f)));
            }
            case "numbers-native-shared" -> time(args[1], count, () -> SharedKernels.numbers(numbers));
            case "numbers-native-slice" -> time(args[1], count, () -> SharedKernels.numbersSlice(new SliceMutI32(array, 0, count)));
            case "numbers-java-shared" -> time(args[1], count, () -> javaNumbers(numbers));
            case "numbers-java-array" -> time(args[1], count, () -> javaArray(array));
            default -> throw new IllegalArgumentException(args[1]);
        }
    }
}
