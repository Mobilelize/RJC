package demo.nativejar.values;

import dev.rjc.runtime.NativeObject;
import dev.rjc.rust.alloc.vec.VecI32;

/** A native object whose constructor, methods and lambdas catch, and leave its fields as Java would. */
public final class Guarded implements NativeObject {
    private final VecI32 all;
    private int[] row;
    private int failed;

    public Guarded(int n) {
        all = VecI32.withCapacity(2);
        int made;
        try {
            made = 10 / n;
        } catch (ArithmeticException e) {
            made = 1;
            failed++;
        }
        row = new int[made + 2];
        if (n > 5) throw new IllegalArgumentException("big " + n);
    }

    public int add(int at, int value) {
        try {
            row[at] = value;
            all.push(check(value));
            return row[at + 1];
        } catch (ArrayIndexOutOfBoundsException e) {
            failed++;
            return -failed;
        } finally {
            all.push(at);
        }
    }

    private int check(int value) {
        if (value < 0) throw new IllegalStateException("negative " + value);
        return value;
    }

    public int sum(int by) {
        int sum = failed * 1000;
        try {
            for (int i = 0; i < all.len(); i++) sum += all.asSlice().index(i) / by;
        } catch (RuntimeException e) {
            failed += 10;
            row = new int[] {7};
            throw e;
        }
        return sum + row.length + row[0];
    }

    public int mapped(int by) {
        try {
            return all.asSlice().iter().map(x -> {
                try { return x / by; } catch (ArithmeticException e) { return e.getMessage().length() + x; }
            }).fold(0, (a, b) -> Math.addExact(a, b));
        } catch (ArithmeticException e) {
            return -1;
        }
    }
}
