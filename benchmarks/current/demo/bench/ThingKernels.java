package demo.bench;

import dev.rjc.runtime.bridge.SharedColumns;

/** Methods of a Columnar class in native loops, and the same loops over records. */
public final class ThingKernels {
    private ThingKernels() {}

    public static void one(SharedColumns<Thing> all, float time) {
        all.each(t -> t.one(time));
    }

    public static void move(SharedColumns<Thing> all, float time) {
        all.each(t -> t.move(time));
    }

    public static void bounce(SharedColumns<Thing> all, float time) {
        all.each(t -> t.bounce(time));
    }

    public static void oneRecord(SharedColumns<Entity> all, float time) {
        for (int i = 0; i < all.length(); i++) {
            Entity e = all.get(i);
            all.set(i, new Entity(e.x() + e.vx() * time, e.y(), e.z(), e.vx(), e.vy(), e.vz(), e.r(), e.f7(), e.f8(), e.f9(), e.f10(), e.f11(), e.f12(), e.f13(), e.f14(), e.f15()));
        }
    }

    public static void moveRecord(SharedColumns<Entity> all, float time) {
        for (int i = 0; i < all.length(); i++) {
            Entity e = all.get(i);
            all.set(i, new Entity(e.x() + e.vx() * time, e.y() + e.vy() * time, e.z() + e.vz() * time, e.vx(), e.vy(), e.vz(), e.r(), e.f7(), e.f8(), e.f9(), e.f10(), e.f11(), e.f12(), e.f13(), e.f14(), e.f15()));
        }
    }
}
