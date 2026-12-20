package demo.bench;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;

/**
 * The same loops over whole records in one array (rows) and over one array per field (columns).
 * The column loops take the smallest length first, so that one comparison covers every index.
 */
public final class LayoutKernels {
    private LayoutKernels() {}

    public static void oneRows(SharedArray<Entity> all, float time) {
        for (int i = 0; i < all.length(); i++) {
            Entity e = all.get(i);
            all.set(i, new Entity(e.x() + e.vx() * time, e.y(), e.z(), e.vx(), e.vy(), e.vz(), e.r(), e.f7(), e.f8(), e.f9(), e.f10(), e.f11(), e.f12(), e.f13(), e.f14(), e.f15()));
        }
    }

    public static void oneColumns(SharedArray<Float> x, SharedArray<Float> vx, float time) {
        int count = Math.min(x.length(), vx.length());
        for (int i = 0; i < count; i++) x.set(i, x.get(i) + vx.get(i) * time);
    }

    public static void moveRows(SharedArray<Entity> all, float time) {
        for (int i = 0; i < all.length(); i++) {
            Entity e = all.get(i);
            all.set(i, new Entity(e.x() + e.vx() * time, e.y() + e.vy() * time, e.z() + e.vz() * time, e.vx(), e.vy(), e.vz(), e.r(), e.f7(), e.f8(), e.f9(), e.f10(), e.f11(), e.f12(), e.f13(), e.f14(), e.f15()));
        }
    }

    public static void moveColumns(SharedArray<Float> x, SharedArray<Float> y, SharedArray<Float> z,
            SharedArray<Float> vx, SharedArray<Float> vy, SharedArray<Float> vz, float time) {
        int count = Math.min(Math.min(Math.min(x.length(), y.length()), z.length()), Math.min(Math.min(vx.length(), vy.length()), vz.length()));
        for (int i = 0; i < count; i++) {
            x.set(i, x.get(i) + vx.get(i) * time);
            y.set(i, y.get(i) + vy.get(i) * time);
            z.set(i, z.get(i) + vz.get(i) * time);
        }
    }

    /** How many touch a box: four fields read, none written. */
    public static int insideRows(SharedArray<Entity> all, float low, float high) {
        int found = 0;
        for (int i = 0; i < all.length(); i++) {
            Entity e = all.get(i);
            if (e.x() + e.r() > low & e.x() - e.r() < high & e.y() + e.r() > low & e.y() - e.r() < high
                    & e.z() + e.r() > low & e.z() - e.r() < high) found++;
        }
        return found;
    }

    public static int insideColumns(SharedArray<Float> x, SharedArray<Float> y, SharedArray<Float> z, SharedArray<Float> r, float low, float high) {
        int count = Math.min(Math.min(x.length(), y.length()), Math.min(z.length(), r.length()));
        int found = 0;
        for (int i = 0; i < count; i++) {
            if (x.get(i) + r.get(i) > low & x.get(i) - r.get(i) < high & y.get(i) + r.get(i) > low & y.get(i) - r.get(i) < high
                    & z.get(i) + r.get(i) > low & z.get(i) - r.get(i) < high) found++;
        }
        return found;
    }

    /** Every field read and written: columns have nothing to skip. */
    public static void fullRows(SharedArray<Entity> all, float time) {
        for (int i = 0; i < all.length(); i++) {
            Entity e = all.get(i);
            all.set(i, new Entity(e.x() * 0.999f + time, e.y() * 0.999f + time, e.z() * 0.999f + time, e.vx() * 0.999f + time, e.vy() * 0.999f + time, e.vz() * 0.999f + time, e.r() * 0.999f + time, e.f7() * 0.999f + time, e.f8() * 0.999f + time, e.f9() * 0.999f + time, e.f10() * 0.999f + time, e.f11() * 0.999f + time, e.f12() * 0.999f + time, e.f13() * 0.999f + time, e.f14() * 0.999f + time, e.f15() * 0.999f + time));
        }
    }

    public static void fullColumns(Columns c, float time) {
        int count = c.x().length();
        count = Math.min(count, c.y().length());
        count = Math.min(count, c.z().length());
        count = Math.min(count, c.vx().length());
        count = Math.min(count, c.vy().length());
        count = Math.min(count, c.vz().length());
        count = Math.min(count, c.r().length());
        count = Math.min(count, c.f7().length());
        count = Math.min(count, c.f8().length());
        count = Math.min(count, c.f9().length());
        count = Math.min(count, c.f10().length());
        count = Math.min(count, c.f11().length());
        count = Math.min(count, c.f12().length());
        count = Math.min(count, c.f13().length());
        count = Math.min(count, c.f14().length());
        count = Math.min(count, c.f15().length());
        for (int i = 0; i < count; i++) {
            c.x().set(i, c.x().get(i) * 0.999f + time);
            c.y().set(i, c.y().get(i) * 0.999f + time);
            c.z().set(i, c.z().get(i) * 0.999f + time);
            c.vx().set(i, c.vx().get(i) * 0.999f + time);
            c.vy().set(i, c.vy().get(i) * 0.999f + time);
            c.vz().set(i, c.vz().get(i) * 0.999f + time);
            c.r().set(i, c.r().get(i) * 0.999f + time);
            c.f7().set(i, c.f7().get(i) * 0.999f + time);
            c.f8().set(i, c.f8().get(i) * 0.999f + time);
            c.f9().set(i, c.f9().get(i) * 0.999f + time);
            c.f10().set(i, c.f10().get(i) * 0.999f + time);
            c.f11().set(i, c.f11().get(i) * 0.999f + time);
            c.f12().set(i, c.f12().get(i) * 0.999f + time);
            c.f13().set(i, c.f13().get(i) * 0.999f + time);
            c.f14().set(i, c.f14().get(i) * 0.999f + time);
            c.f15().set(i, c.f15().get(i) * 0.999f + time);
        }
    }

    /** Whole elements in the order of a list: what a store does when it looks up one entity after the other. */
    public static float lookupRows(SharedArray<Entity> all, SharedArray<Integer> order) {
        float sum = 0;
        for (int i = 0; i < order.length(); i++) {
            Entity e = all.get(order.get(i));
            sum += e.x() + e.y() + e.z() + e.vx() + e.vy() + e.vz() + e.r() + e.f7() + e.f8() + e.f9() + e.f10() + e.f11() + e.f12() + e.f13() + e.f14() + e.f15();
        }
        return sum;
    }

    public static float lookupColumns(Columns c, SharedArray<Integer> order) {
        float sum = 0;
        for (int i = 0; i < order.length(); i++) {
            int at = order.get(i);
            sum += c.x().get(at) + c.y().get(at) + c.z().get(at) + c.vx().get(at) + c.vy().get(at) + c.vz().get(at) + c.r().get(at) + c.f7().get(at) + c.f8().get(at) + c.f9().get(at) + c.f10().get(at) + c.f11().get(at) + c.f12().get(at) + c.f13().get(at) + c.f14().get(at) + c.f15().get(at);
        }
        return sum;
    }

    // The source of the loops over rows, over SharedColumns.

    public static void oneStore(SharedColumns<Entity> all, float time) {
        for (int i = 0; i < all.length(); i++) {
            Entity e = all.get(i);
            all.set(i, new Entity(e.x() + e.vx() * time, e.y(), e.z(), e.vx(), e.vy(), e.vz(), e.r(), e.f7(), e.f8(), e.f9(), e.f10(), e.f11(), e.f12(), e.f13(), e.f14(), e.f15()));
        }
    }

    public static void moveStore(SharedColumns<Entity> all, float time) {
        for (int i = 0; i < all.length(); i++) {
            Entity e = all.get(i);
            all.set(i, new Entity(e.x() + e.vx() * time, e.y() + e.vy() * time, e.z() + e.vz() * time, e.vx(), e.vy(), e.vz(), e.r(), e.f7(), e.f8(), e.f9(), e.f10(), e.f11(), e.f12(), e.f13(), e.f14(), e.f15()));
        }
    }

    public static int insideStore(SharedColumns<Entity> all, float low, float high) {
        int found = 0;
        for (int i = 0; i < all.length(); i++) {
            Entity e = all.get(i);
            if (e.x() + e.r() > low & e.x() - e.r() < high & e.y() + e.r() > low & e.y() - e.r() < high
                    & e.z() + e.r() > low & e.z() - e.r() < high) found++;
        }
        return found;
    }

    public static void fullStore(SharedColumns<Entity> all, float time) {
        for (int i = 0; i < all.length(); i++) {
            Entity e = all.get(i);
            all.set(i, new Entity(e.x() * 0.999f + time, e.y() * 0.999f + time, e.z() * 0.999f + time, e.vx() * 0.999f + time, e.vy() * 0.999f + time, e.vz() * 0.999f + time, e.r() * 0.999f + time, e.f7() * 0.999f + time, e.f8() * 0.999f + time, e.f9() * 0.999f + time, e.f10() * 0.999f + time, e.f11() * 0.999f + time, e.f12() * 0.999f + time, e.f13() * 0.999f + time, e.f14() * 0.999f + time, e.f15() * 0.999f + time));
        }
    }

    public static float lookupStore(SharedColumns<Entity> all, SharedArray<Integer> order) {
        float sum = 0;
        for (int i = 0; i < order.length(); i++) {
            Entity e = all.get(order.get(i));
            sum += e.x() + e.y() + e.z() + e.vx() + e.vy() + e.vz() + e.r() + e.f7() + e.f8() + e.f9() + e.f10() + e.f11() + e.f12() + e.f13() + e.f14() + e.f15();
        }
        return sum;
    }
}
