package demo.nativejar.slices;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.primitive.F32;
import dev.rjc.rust.primitive.F64;
import dev.rjc.rust.primitive.I128;
import dev.rjc.rust.primitive.I16;
import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.I64;
import dev.rjc.rust.primitive.I8;
import dev.rjc.rust.primitive.ISize;
import dev.rjc.rust.primitive.U128;
import dev.rjc.rust.primitive.U16;
import dev.rjc.rust.primitive.U32;
import dev.rjc.rust.primitive.U64;
import dev.rjc.rust.primitive.U8;
import dev.rjc.rust.primitive.USize;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;
import dev.rjc.rust.primitive.slice.SliceU8;

/** Small Java arrays in native code, which are Rust's {@code [T; N]}: the bytes of a number, tables and scratch space. */
public final class ByteArrays {
    private ByteArrays() {}

    /** An order-sensitive sum of the bytes. */
    private static long mix(byte[] bytes, long seed) {
        long hash = seed;
        for (int index = 0; index < bytes.length; index++) hash = hash * 31 + bytes[index];
        return hash;
    }

    /** to_be_bytes, to_le_bytes and to_ne_bytes of the integers. */
    public static long integers(long x) {
        long hash = mix(I8.toBeBytes((byte) x), 1L);
        hash = mix(U8.toLeBytes((byte) x), hash);
        hash = mix(I16.toBeBytes((short) x), hash);
        hash = mix(U16.toLeBytes((char) x), hash);
        hash = mix(I32.toNeBytes((int) x), hash);
        hash = mix(U32.toBeBytes((int) x), hash);
        hash = mix(I64.toBeBytes(x), hash);
        hash = mix(U64.toLeBytes(x), hash);
        hash = mix(ISize.toBeBytes(x), hash);
        return mix(USize.toNeBytes(x), hash);
    }

    /** 128-bit integers and floats, and back with the other byte order. */
    public static long wide(long high, long low) {
        byte[] big = U128.toBeBytes(U128.ofParts(high, low));
        U128 swapped = U128.fromLeBytes(big);
        I128 same = I128.fromBeBytes(I128.toBeBytes(I128.ofParts(high, low)));
        return mix(big, swapped.high() * 7 + swapped.low()) + same.high() * 3 + same.low();
    }

    public static double floats(double x) {
        byte[] bytes = F64.toLeBytes(x);
        bytes[7] ^= (byte) 0x80;
        float half = F32.fromBeBytes(F32.toBeBytes((float) x));
        return F64.fromLeBytes(bytes) + half;
    }

    /** Element reads and writes, compound ones too, the length, and a copy that does not follow the original. */
    public static int edited(int x) {
        byte[] bytes = U32.toBeBytes(x);
        byte[] before = bytes.clone();
        bytes[0] = bytes[3];
        bytes[1]++;
        bytes[2] += 5;
        int result = U32.fromBeBytes(bytes) ^ U32.fromLeBytes(before);
        return result * 31 + bytes.length + before[0];
    }

    /** Java's exception for an index outside the array. */
    public static int at(int x, int index) {
        byte[] bytes = U32.toBeBytes(x);
        return bytes[index];
    }

    public static int put(int x, int index) {
        byte[] bytes = U32.toBeBytes(x);
        bytes[index] = 1;
        return U32.fromBeBytes(bytes);
    }

    /** An array of another length than the number's: a panic, as the Java body throws. */
    public static int wrongLength(int x) {
        byte[] bytes = U16.toBeBytes((char) x);
        return U32.fromBeBytes(bytes);
    }

    /** A table, a scratch array and for-each over both, with break and continue. */
    public static long tables(int count) {
        final int SLOTS = 8;
        int[] primes = {2, 3, 5, 7, 11, 13};
        long[] slots = new long[SLOTS];
        for (int round = 0; round < count; round++) {
            for (int prime : primes) {
                if (prime == 7) continue;
                if (round % 4 == 3 && prime > 10) break;
                slots[(round * prime) % SLOTS] += prime + round;
            }
        }
        long sum = 0;
        for (long slot : slots) sum = sum * 17 + slot;
        for (byte part : U32.toLeBytes(count)) sum += part;
        return sum;
    }

    public static double choice(int index) {
        double[] weights = new double[] {0.5, 1.5, index};
        return weights[index];
    }

    /** A new array for each round of the loop, and one variable that gets another array. */
    public static int rounds(int count) {
        int[] best = {0, 0};
        for (int round = 0; round < count; round++) {
            int[] next = new int[2];
            next[0] += round;
            next[1] = best[0] + 1;
            if (next[0] % 3 != 1) best = new int[] {next[0], next[1] + best[1]};
        }
        return best[0] * 1000 + best[1];
    }

    /** An array parameter as a slice. */
    private static int crc(byte[] bytes, int seed) {
        SliceU8 view = SliceU8.of(bytes);
        int sum = seed;
        for (byte value : bytes) sum = sum * 7 + value;
        return sum + view.first().unwrap() * 3 + view.iter().map(value -> value + 1).fold(0, (total, value) -> total + value);
    }

    /** Lambdas read the arrays of their method, and have arrays of their own. */
    public static long lambdas(int x) {
        int[] steps = {1, 10, 100};
        VecI32 values = new VecI32();
        for (int index = 0; index < 3; index++) values.push(index);
        long sum = values.asSlice().iter().map(index -> {
            int[] pair = {steps[index], x};
            pair[1] += index;
            return pair[0] * pair[1];
        }).fold(0, (total, value) -> total + value);
        return sum * 31 + crc(I32.toBeBytes(x), 5);
    }

    /** A view of an array is a slice: the bytes go into a vector, and the slice functions work on an array. */
    public static long views(int x) {
        VecU8 out = new VecU8();
        out.extendFromSlice(SliceU8.of(U32.toBeBytes(x)));
        byte[] tail = U16.toLeBytes((char) x);
        out.extendFromSlice(SliceU8.of(tail));
        long hash = out.len();
        for (long index = 0; index < out.len(); index++) hash = hash * 31 + out.asSlice().get(index).unwrap();
        int[] values = {x, 4, -x, 9, 1};
        SliceMutI32 view = SliceMutI32.of(values);
        view.sort();
        view.reverse();
        for (int value : values) hash = hash * 31 + value;
        SliceI32 fresh = SliceI32.of(x, x + 1, 7);
        VecI32 copied = new VecI32();
        copied.extendFromSlice(fresh);
        copied.extendFromSlice(SliceI32.of(x, 3));
        copied.extendFromSlice(SliceI32.of());
        return hash * 31 + copied.asSlice().iter().map(value -> value * values[0]).fold(0, (sum, value) -> sum * 31 + value);
    }
}
