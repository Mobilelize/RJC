package demo.nativejar.arrays;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.cmp.Ordering;
import dev.rjc.rust.primitive.I32;

/** Constants of library enums compared with ==, and arrays of library values. */
public final class Shelves {
    private Shelves() {}

    public static int order(int a, int b) {
        Ordering found = I32.cmp(a, b);
        if (found == Ordering.Less) return -7;
        return found != Ordering.Equal ? 7 : found == I32.cmp(b, a) ? 1 : 2;
    }

    /** Numbers put on shelves by their remainder. */
    public static long shelves(int count, int width) {
        VecI32[] all = new VecI32[width];
        for (int i = 0; i < width; i++) all[i] = new VecI32();
        for (int i = 0; i < count; i++) all[i % width].push(i * i);
        long sum = all.length;
        for (VecI32 shelf : all) {
            shelf.push(5);
            sum = sum * 31 + total(shelf);
        }
        all[count % width] = new VecI32();
        VecI32 first = all[0];
        first.push(count);
        for (int i = 0; i < all.length; i++) sum = sum * 31 + all[i].len();
        return sum;
    }

    private static long total(VecI32 shelf) {
        long sum = 0;
        for (long i = 0; i < shelf.len(); i++) sum += shelf.asSlice().get(i).unwrap();
        return sum;
    }

    private static void add(VecI32 shelf, int x) {
        shelf.push(x);
    }

    /** A value with a name goes into the array; an index may be out of bounds. */
    public static long given(int at) {
        VecI32 named = new VecI32();
        named.push(8);
        VecI32[] two = {named, new VecI32()};
        add(two[1], at);
        VecI32 other = new VecI32();
        other.push(1);
        other.push(2);
        two[at] = other;
        return total(two[0]) * 100 + total(two[1]) * 10 + two[at].len();
    }

    public static long texts(int count) {
        RustString[] words = new RustString[3];
        for (int i = 0; i < 3; i++) words[i] = new RustString();
        for (int i = 0; i < count; i++) words[i % 3].pushStr("ab");
        return words[0].len() * 100 + words[1].len() * 10 + words[2].len();
    }
}
