package demo.bench;

import dev.rjc.runtime.Columnar;

/** The fields of {@link Entity} in a class with methods. */
@Columnar
public final class Thing {
    private float x, y, z, vx, vy, vz, r, f7, f8, f9, f10, f11, f12, f13, f14, f15;

    public Thing(float x, float y, float z, float vx, float vy, float vz, float r, float f7, float f8, float f9, float f10, float f11, float f12, float f13, float f14, float f15) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.r = r;
        this.f7 = f7;
        this.f8 = f8;
        this.f9 = f9;
        this.f10 = f10;
        this.f11 = f11;
        this.f12 = f12;
        this.f13 = f13;
        this.f14 = f14;
        this.f15 = f15;
    }

    public void one(float time) {
        x += vx * time;
    }

    public void move(float time) {
        x += vx * time;
        y += vy * time;
        z += vz * time;
    }

    /** A branch that most things do not take. */
    public void bounce(float time) {
        x += vx * time;
        if (x > 1000) {
            x = 1000;
            vx = -vx;
        }
    }

    public float x() { return x; }
}
