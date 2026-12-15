package demo.bench;

/** A native call that returns a record, and one that returns a number. */
public final class RecordCall {
    private RecordCall() {}

    public static Particle make(float x, int id) {
        return new Particle(x, x * 2, x * 3, id);
    }

    public static Hit hit(float x, int id) {
        return new Hit(x * 2, id + 1);
    }

    public static float one(float x, int id) {
        return x * 2 + id;
    }
}
