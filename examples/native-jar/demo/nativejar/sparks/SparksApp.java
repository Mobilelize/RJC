package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.task.Later;
import dev.rjc.runtime.task.Tasks;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * A fountain of sparks. Without an argument it checks itself against plain Java objects and prints the result.
 * {@code window [count]} shows it; {@code bench <objects|store> <threads> <count...>} measures one step in time.
 */
public final class SparksApp {
    private static final float TIME = 1 / 60f;

    private SparksApp() {}

    /** The same fountain with the sparks as Java objects in a list. */
    private static final class Plain {
        final ArrayList<Spark> sparks = new ArrayList<>();
        private final Random random = new Random(42);
        private final int threads;

        Plain(int count, int threads) {
            this.threads = threads;
            while (sparks.size() < count) sparks.add(Fountain.spark(random));
        }

        int step(float time) {
            int count = sparks.size();
            if (threads == 1) {
                for (int i = 0; i < count; i++) sparks.get(i).step(time);
            } else {
                IntStream.range(0, threads).parallel().forEach(part -> {
                    int end = (int) ((long) count * (part + 1) / threads);
                    for (int i = (int) ((long) count * part / threads); i < end; i++) sparks.get(i).step(time);
                });
            }
            int out = 0;
            for (int i = count - 1; i >= 0; i--) {
                if (!sparks.get(i).out()) continue;
                sparks.set(i, sparks.get(sparks.size() - 1));
                sparks.remove(sparks.size() - 1);
                out++;
            }
            for (int i = 0; i < out; i++) sparks.add(Fountain.spark(random));
            return out;
        }
    }

    private static void check() {
        Plain plain = new Plain(5000, 1);
        try (Fountain one = new Fountain(5000, 1); Fountain many = new Fountain(5000, 4); var pixels = SharedArray.of(int.class, 320 * 200)) {
            int replaced = 0;
            for (int step = 0; step < 400; step++) {
                int expected = plain.step(TIME);
                if (one.step(TIME) != expected || many.step(TIME) != expected) throw new AssertionError("step " + step);
                replaced += expected;
            }
            double sum = 0;
            for (int row = 0; row < 5000; row++) {
                Spark spark = plain.sparks.get(row);
                for (Fountain fountain : new Fountain[] {one, many}) {
                    Spark other = fountain.sparks.get(fountain.sparks.idAt(row));
                    if (spark.x() != other.x() || spark.y() != other.y() || spark.life() != other.life() || spark.color() != other.color()) {
                        throw new AssertionError("spark " + row);
                    }
                }
                sum += spark.x() + spark.y();
            }
            one.sparks.scan(all -> Sparks.draw(all, pixels, 320, 200));
            drawInBackground(one, pixels);
            moveAndDrawInBackground(one, many);
            readTogether(one, many);
            int lit = 0;
            long colors = 0;
            for (int i = 0; i < pixels.length(); i++) {
                if (pixels.get(i) != 0) lit++;
                colors = colors * 31 + pixels.get(i);
            }
            System.out.println("replaced " + replaced + ", sum " + sum + ", lit " + lit + ", colors " + colors);
        }
    }

    /** Another thread draws the same sparks, which are lent to it, and the picture is the same. */
    private static void drawInBackground(Fountain fountain, SharedArray<Integer> expected) {
        try (var picture = SharedArray.of(int.class, expected.length()); var tasks = new Tasks(1, 1)) {
            for (int frame = 0; frame < 20; frame++) {
                picture.fill(-1);
                var drawing = tasks.offer(frame, picture,
                        pixels -> fountain.sparks.scan(all -> Sparks.draw(all, pixels, 320, 200)), fountain.sparks);
                while (!drawing.finished()) Thread.yield();
                drawing.take();
                for (int i = 0; i < expected.length(); i++) {
                    if (!expected.get(i).equals(picture.get(i))) throw new AssertionError("pixel " + i);
                }
            }
        }
    }

    /** One task moves the sparks and the next one draws them; the other fountain does the same here. */
    private static void moveAndDrawInBackground(Fountain there, Fountain here) {
        try (var picture = SharedArray.of(int.class, 320 * 200); var expected = SharedArray.of(int.class, 320 * 200); var tasks = new Tasks(2, 4)) {
            for (int frame = 0; frame < 20; frame++) {
                var moved = tasks.offer(frame, there.sparks, sparks -> sparks.scan(all -> Sparks.step(all, TIME)));
                var drawn = tasks.after(moved).offer(frame, picture,
                        pixels -> there.sparks.scan(all -> Sparks.draw(all, pixels, 320, 200)), there.sparks);
                here.sparks.scan(all -> Sparks.step(all, TIME));
                here.sparks.scan(all -> Sparks.draw(all, expected, 320, 200));
                while (!drawn.finished()) Thread.yield();
                drawn.take();
                for (int i = 0; i < expected.length(); i++) {
                    if (!expected.get(i).equals(picture.get(i))) throw new AssertionError("frame " + frame + ", pixel " + i);
                }
            }
        }
    }

    /** Two tasks read the sparks at once, and the next one moves them when both are done. */
    private static void readTogether(Fountain there, Fountain here) {
        try (var picture = SharedArray.of(int.class, 320 * 200); var expected = SharedArray.of(int.class, 320 * 200);
             var above = SharedArray.of(int.class, 12); var tasks = new Tasks(2, 8)) {
            // At most five wait at once: the move of the frame before, and the four of this one.
            var moved = tasks.offer(0, there.sparks, sparks -> sparks.scan(all -> Sparks.step(all, TIME)));
            for (int frame = 0; frame < 20; frame++) {
                var drawn = tasks.after(moved).reading(there.sparks).offer(frame, picture,
                        (pixels, views) -> Sparks.drawSeen(views.of(there.sparks).columns(), pixels, 320, 200));
                var counted = tasks.after(moved).reading(there.sparks).offer(frame, above,
                        (counts, views) -> Sparks.count(views.of(there.sparks).columns(), counts));
                // A value from what the count wrote; the picture does not wait for it.
                Later<Integer> low = tasks.after(counted).reading(above).compute(frame, views -> views.of(above).get(0) + views.of(above).get(1));
                moved = tasks.after(drawn, counted).offer(frame, there.sparks, sparks -> sparks.scan(all -> Sparks.step(all, TIME)));
                here.sparks.scan(all -> Sparks.step(all, TIME));
                here.sparks.scan(all -> Sparks.draw(all, expected, 320, 200));
                int[] counts = new int[above.length()];
                for (int row = 0; row < here.sparks.size(); row++) {
                    int meters = (int) here.sparks.get(here.sparks.idAt(row)).y();
                    if (meters >= 0 && meters < counts.length) counts[meters]++;
                }
                while (!drawn.finished() || !counted.finished() || !low.finished()) Thread.yield();
                drawn.take();
                counted.take();
                if (low.get() != counts[0] + counts[1]) throw new AssertionError("low " + low.get());
                for (int i = 0; i < expected.length(); i++) {
                    if (!expected.get(i).equals(picture.get(i))) throw new AssertionError("frame " + frame + ", pixel " + i);
                }
                for (int i = 0; i < counts.length; i++) if (counts[i] != above.get(i)) throw new AssertionError("meter " + i);
            }
        }
    }

    private interface Step {
        int run();
    }

    private static void bench(String name, int count, Step step) {
        int steps = Math.max(20, Math.min(2000, 30_000_000 / count));
        double best = Double.MAX_VALUE;
        long replaced = 0;
        for (int round = 0; round < 12; round++) {
            long start = System.nanoTime();
            for (int i = 0; i < steps; i++) replaced += step.run();
            double micros = (System.nanoTime() - start) / 1000.0 / steps;
            if (round > 3) best = Math.min(best, micros);
        }
        System.out.printf(Locale.ROOT, "%s %d %.1f us, replaced %.2f%%%n", name, count, best, replaced * 100.0 / (12.0 * steps) / count);
    }

    private static void window(int count) {
        int width = 1000;
        int height = 600;
        // Threads cost more than they save until the sparks no longer fit the processor's cache.
        Fountain fountain = new Fountain(count, count < 500_000 ? 1 : Runtime.getRuntime().availableProcessors());
        var pixels = SharedArray.of(int.class, width * height);
        BufferedImage picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        int[] row = new int[width];
        javax.swing.JLabel label = new javax.swing.JLabel(new javax.swing.ImageIcon(picture));
        javax.swing.JFrame frame = new javax.swing.JFrame();
        frame.add(label);
        frame.pack();
        frame.setDefaultCloseOperation(javax.swing.JFrame.EXIT_ON_CLOSE);
        frame.setVisible(true);
        // The store belongs to the thread that uses it. The window only reads the picture.
        while (frame.isVisible()) {
            long start = System.nanoTime();
            fountain.step(TIME);
            long moved = System.nanoTime();
            fountain.sparks.scan(all -> Sparks.draw(all, pixels, width, height));
            long drawn = System.nanoTime();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) row[x] = pixels.get(y * width + x);
                picture.setRGB(0, y, width, 1, row, 0, width);
            }
            label.repaint();
            frame.setTitle(String.format(Locale.ROOT, "%,d sparks: step %.2f ms, draw %.2f ms", count, (moved - start) / 1e6, (drawn - moved) / 1e6));
            long left = 16_666_667 - (System.nanoTime() - start);
            if (left > 0) java.util.concurrent.locks.LockSupport.parkNanos(left);
        }
    }

    public static void main(String[] args) {
        if (args.length == 0) {
            check();
        } else if (args[0].equals("window")) {
            window(args.length > 1 ? Integer.parseInt(args[1]) : 100_000);
        } else {
            int threads = Integer.parseInt(args[2]);
            for (int index = 3; index < args.length; index++) {
                int count = Integer.parseInt(args[index]);
                String name = args[1] + " " + threads;
                if (args[1].equals("objects")) {
                    Plain plain = new Plain(count, threads);
                    bench(name, count, () -> plain.step(TIME));
                } else {
                    try (Fountain fountain = new Fountain(count, threads)) {
                        bench(name, count, () -> fountain.step(TIME));
                    }
                }
            }
        }
    }
}
