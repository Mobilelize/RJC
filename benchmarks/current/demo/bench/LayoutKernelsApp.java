package demo.bench;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import java.util.Random;

/** Times one loop in one layout per process, over several sizes: {@code <loop> <layout> <sizes...>}. */
public final class LayoutKernelsApp {
    private LayoutKernelsApp() {}

    private static final int FIELDS = 16;
    private static final float TIME = 0.001f;
    private static volatile float sink;

    private interface Work {
        float run();
    }

    /** An ordinary Java object with the same fields. */
    private static final class Plain {
        float x, y, z, vx, vy, vz, r, f7, f8, f9, f10, f11, f12, f13, f14, f15;
    }

    private static void oneObjects(Plain[] all, float time) {
        for (Plain e : all) e.x += e.vx * time;
    }

    private static void moveObjects(Plain[] all, float time) {
        for (Plain e : all) {
            e.x += e.vx * time;
            e.y += e.vy * time;
            e.z += e.vz * time;
        }
    }

    private static int insideObjects(Plain[] all, float low, float high) {
        int found = 0;
        for (Plain e : all) {
            if (e.x + e.r > low & e.x - e.r < high & e.y + e.r > low & e.y - e.r < high
                    & e.z + e.r > low & e.z - e.r < high) found++;
        }
        return found;
    }

    private static void fullObjects(Plain[] all, float time) {
        for (Plain e : all) {
            e.x = e.x * 0.999f + time;
            e.y = e.y * 0.999f + time;
            e.z = e.z * 0.999f + time;
            e.vx = e.vx * 0.999f + time;
            e.vy = e.vy * 0.999f + time;
            e.vz = e.vz * 0.999f + time;
            e.r = e.r * 0.999f + time;
            e.f7 = e.f7 * 0.999f + time;
            e.f8 = e.f8 * 0.999f + time;
            e.f9 = e.f9 * 0.999f + time;
            e.f10 = e.f10 * 0.999f + time;
            e.f11 = e.f11 * 0.999f + time;
            e.f12 = e.f12 * 0.999f + time;
            e.f13 = e.f13 * 0.999f + time;
            e.f14 = e.f14 * 0.999f + time;
            e.f15 = e.f15 * 0.999f + time;
        }
    }

    private static float lookupObjects(Plain[] all, int[] order) {
        float sum = 0;
        for (int at : order) {
            Plain e = all[at];
            sum += e.x + e.y + e.z + e.vx + e.vy + e.vz + e.r + e.f7 + e.f8 + e.f9 + e.f10 + e.f11 + e.f12 + e.f13 + e.f14 + e.f15;
        }
        return sum;
    }

    private static void oneArrays(float[] x, float[] vx, float time) {
        for (int i = 0; i < x.length; i++) x[i] += vx[i] * time;
    }

    private static void moveArrays(float[] x, float[] y, float[] z, float[] vx, float[] vy, float[] vz, float time) {
        for (int i = 0; i < x.length; i++) {
            x[i] += vx[i] * time;
            y[i] += vy[i] * time;
            z[i] += vz[i] * time;
        }
    }

    private static int insideArrays(float[] x, float[] y, float[] z, float[] r, float low, float high) {
        int found = 0;
        for (int i = 0; i < x.length; i++) {
            if (x[i] + r[i] > low & x[i] - r[i] < high & y[i] + r[i] > low & y[i] - r[i] < high
                    & z[i] + r[i] > low & z[i] - r[i] < high) found++;
        }
        return found;
    }

    private static void fullArrays(float[][] c, float time) {
        float[] x = c[0];
        float[] y = c[1];
        float[] z = c[2];
        float[] vx = c[3];
        float[] vy = c[4];
        float[] vz = c[5];
        float[] r = c[6];
        float[] f7 = c[7];
        float[] f8 = c[8];
        float[] f9 = c[9];
        float[] f10 = c[10];
        float[] f11 = c[11];
        float[] f12 = c[12];
        float[] f13 = c[13];
        float[] f14 = c[14];
        float[] f15 = c[15];
        for (int i = 0; i < x.length; i++) {
            x[i] = x[i] * 0.999f + time;
            y[i] = y[i] * 0.999f + time;
            z[i] = z[i] * 0.999f + time;
            vx[i] = vx[i] * 0.999f + time;
            vy[i] = vy[i] * 0.999f + time;
            vz[i] = vz[i] * 0.999f + time;
            r[i] = r[i] * 0.999f + time;
            f7[i] = f7[i] * 0.999f + time;
            f8[i] = f8[i] * 0.999f + time;
            f9[i] = f9[i] * 0.999f + time;
            f10[i] = f10[i] * 0.999f + time;
            f11[i] = f11[i] * 0.999f + time;
            f12[i] = f12[i] * 0.999f + time;
            f13[i] = f13[i] * 0.999f + time;
            f14[i] = f14[i] * 0.999f + time;
            f15[i] = f15[i] * 0.999f + time;
        }
    }

    private static float lookupArrays(float[][] c, int[] order) {
        float[] x = c[0];
        float[] y = c[1];
        float[] z = c[2];
        float[] vx = c[3];
        float[] vy = c[4];
        float[] vz = c[5];
        float[] r = c[6];
        float[] f7 = c[7];
        float[] f8 = c[8];
        float[] f9 = c[9];
        float[] f10 = c[10];
        float[] f11 = c[11];
        float[] f12 = c[12];
        float[] f13 = c[13];
        float[] f14 = c[14];
        float[] f15 = c[15];
        float sum = 0;
        for (int at : order) sum += x[at] + y[at] + z[at] + vx[at] + vy[at] + vz[at] + r[at] + f7[at] + f8[at] + f9[at] + f10[at] + f11[at] + f12[at] + f13[at] + f14[at] + f15[at];
        return sum;
    }

    /** The start value of a field of an element, the same in every layout. */
    private static float value(int element, int field) {
        if (field < 3) return (element * 31L + field * 7919L) % 2000 - 1000;
        return field == 6 ? 1 + element % 3 : 1 + (element + field) % 5;
    }

    private static void time(String loop, String layout, int count, Work work) {
        int calls = Math.max(1, 2_000_000 / count);
        double best = Double.MAX_VALUE;
        float result = 0;
        for (int round = 0; round < 25; round++) {
            long start = System.nanoTime();
            for (int call = 0; call < calls; call++) result = work.run();
            double ns = (System.nanoTime() - start) / (double) calls / count;
            sink = result;
            if (round > 9) best = Math.min(best, ns);
        }
        System.out.printf(java.util.Locale.ROOT, "%s %s %d %.3f %s%n", loop, layout, count, best, result);
    }

    public static void main(String[] args) {
        for (int size = 2; size < args.length; size++) run(args[0], args[1], Integer.parseInt(args[size]));
    }

    private static void run(String loop, String layout, int count) {
        int[] order = new int[loop.equals("lookup") ? count : 0];
        Random random = new Random(1);
        for (int i = 0; i < order.length; i++) {
            int other = random.nextInt(i + 1);
            order[i] = order[other];
            order[other] = i;
        }
        switch (layout) {
            case "native-rows" -> {
                try (var all = SharedArray.of(Entity.class, count); var list = SharedArray.of(int.class, order.length)) {
                    for (int i = 0; i < order.length; i++) list.set(i, order[i]);
                    for (int i = 0; i < count; i++) all.set(i, new Entity(value(i, 0), value(i, 1), value(i, 2), value(i, 3), value(i, 4), value(i, 5), value(i, 6), value(i, 7), value(i, 8), value(i, 9), value(i, 10), value(i, 11), value(i, 12), value(i, 13), value(i, 14), value(i, 15)));
                    time(loop, layout, count, switch (loop) {
                        case "one" -> () -> { LayoutKernels.oneRows(all, TIME); return 0; };
                        case "move" -> () -> { LayoutKernels.moveRows(all, TIME); return 0; };
                        case "inside" -> () -> LayoutKernels.insideRows(all, -300, 300);
                        case "full" -> () -> { LayoutKernels.fullRows(all, TIME); return 0; };
                        default -> () -> LayoutKernels.lookupRows(all, list);
                    });
                    float sum = 0;
                    for (int i = 0; i < count; i++) { Entity e = all.get(i); sum += e.x() + e.y() + e.z() + e.f15(); }
                    check(loop, layout, count, sum);
                }
            }
            case "shared-columns" -> {
                try (var all = SharedColumns.of(Entity.class, count); var list = SharedArray.of(int.class, order.length)) {
                    for (int i = 0; i < order.length; i++) list.set(i, order[i]);
                    for (int i = 0; i < count; i++) all.set(i, new Entity(value(i, 0), value(i, 1), value(i, 2), value(i, 3), value(i, 4), value(i, 5), value(i, 6), value(i, 7), value(i, 8), value(i, 9), value(i, 10), value(i, 11), value(i, 12), value(i, 13), value(i, 14), value(i, 15)));
                    time(loop, layout, count, switch (loop) {
                        case "one" -> () -> { LayoutKernels.oneStore(all, TIME); return 0; };
                        case "move" -> () -> { LayoutKernels.moveStore(all, TIME); return 0; };
                        case "inside" -> () -> LayoutKernels.insideStore(all, -300, 300);
                        case "full" -> () -> { LayoutKernels.fullStore(all, TIME); return 0; };
                        default -> () -> LayoutKernels.lookupStore(all, list);
                    });
                    float sum = 0;
                    for (int i = 0; i < count; i++) { Entity e = all.get(i); sum += e.x() + e.y() + e.z() + e.f15(); }
                    check(loop, layout, count, sum);
                }
            }
            case "native-columns", "native-block" -> {
                @SuppressWarnings("unchecked")
                SharedArray<Float>[] a = new SharedArray[FIELDS];
                // One allocation per column, or all columns behind each other in one.
                var block = layout.equals("native-block") ? SharedArray.of(float.class, FIELDS * count) : null;
                var parts = block == null ? null : block.split(FIELDS);
                for (int field = 0; field < FIELDS; field++) {
                    a[field] = block == null ? SharedArray.of(float.class, count) : parts.get(field);
                    if (block != null) a[field].claim();
                    for (int i = 0; i < count; i++) a[field].set(i, value(i, field));
                }
                var c = new Columns(a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10], a[11], a[12], a[13], a[14], a[15]);
                try (var list = SharedArray.of(int.class, order.length)) {
                    for (int i = 0; i < order.length; i++) list.set(i, order[i]);
                    time(loop, layout, count, switch (loop) {
                        case "one" -> () -> { LayoutKernels.oneColumns(a[0], a[3], TIME); return 0; };
                        case "move" -> () -> { LayoutKernels.moveColumns(a[0], a[1], a[2], a[3], a[4], a[5], TIME); return 0; };
                        case "inside" -> () -> LayoutKernels.insideColumns(a[0], a[1], a[2], a[6], -300, 300);
                        case "full" -> () -> { LayoutKernels.fullColumns(c, TIME); return 0; };
                        default -> () -> LayoutKernels.lookupColumns(c, list);
                    });
                    float sum = 0;
                    for (int i = 0; i < count; i++) sum += a[0].get(i) + a[1].get(i) + a[2].get(i) + a[15].get(i);
                    check(loop, layout, count, sum);
                }
                for (var column : a) column.close();
                if (block != null) block.close();
            }
            case "java-columns" -> {
                var a = new float[FIELDS][count];
                for (int field = 0; field < FIELDS; field++) for (int i = 0; i < count; i++) a[field][i] = value(i, field);
                time(loop, layout, count, switch (loop) {
                    case "one" -> () -> { oneArrays(a[0], a[3], TIME); return 0; };
                    case "move" -> () -> { moveArrays(a[0], a[1], a[2], a[3], a[4], a[5], TIME); return 0; };
                    case "inside" -> () -> insideArrays(a[0], a[1], a[2], a[6], -300, 300);
                    case "full" -> () -> { fullArrays(a, TIME); return 0; };
                    default -> () -> lookupArrays(a, order);
                });
                float sum = 0;
                for (int i = 0; i < count; i++) sum += a[0][i] + a[1][i] + a[2][i] + a[15][i];
                check(loop, layout, count, sum);
            }
            case "java-objects" -> {
                var all = new Plain[count];
                for (int i = 0; i < count; i++) {
                    Plain e = all[i] = new Plain();
                    e.x = value(i, 0);
                    e.y = value(i, 1);
                    e.z = value(i, 2);
                    e.vx = value(i, 3);
                    e.vy = value(i, 4);
                    e.vz = value(i, 5);
                    e.r = value(i, 6);
                    e.f7 = value(i, 7);
                    e.f8 = value(i, 8);
                    e.f9 = value(i, 9);
                    e.f10 = value(i, 10);
                    e.f11 = value(i, 11);
                    e.f12 = value(i, 12);
                    e.f13 = value(i, 13);
                    e.f14 = value(i, 14);
                    e.f15 = value(i, 15);
                }
                time(loop, layout, count, switch (loop) {
                    case "one" -> () -> { oneObjects(all, TIME); return 0; };
                    case "move" -> () -> { moveObjects(all, TIME); return 0; };
                    case "inside" -> () -> insideObjects(all, -300, 300);
                    case "full" -> () -> { fullObjects(all, TIME); return 0; };
                    default -> () -> lookupObjects(all, order);
                });
                float sum = 0;
                for (Plain e : all) sum += e.x + e.y + e.z + e.f15;
                check(loop, layout, count, sum);
            }
            default -> throw new IllegalArgumentException(layout);
        }
    }

    /** The elements afterwards, to compare the layouts with each other. */
    private static void check(String loop, String layout, int count, float sum) {
        System.out.printf(java.util.Locale.ROOT, "check %s %s %d %s%n", loop, layout, count, sum);
    }
}
