package demo.bench;

/** A wide element, 16 floats in 64 bytes: most loops need only a few of its fields. */
public record Entity(float x, float y, float z, float vx, float vy, float vz, float r, float f7,
        float f8, float f9, float f10, float f11, float f12, float f13, float f14, float f15) {}
