package demo.nativejar.slices;

import dev.rjc.rust.Panic;
import dev.rjc.rust.primitive.slice.SliceF64;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceI64;
import dev.rjc.rust.primitive.slice.SliceMutF64;
import dev.rjc.rust.primitive.slice.SliceMutI32;
import dev.rjc.rust.primitive.slice.SliceU8;
import java.util.Arrays;
import java.util.function.LongSupplier;

/**
 * Prints the results of RustSlices and what it left in the arrays; the test compares a plain Java
 * run with the native run. The sizes lie on both sides of the limit up to which an array is lent.
 */
public final class RustSlicesApp {
    private RustSlicesApp() {}

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("overlap")) {
            // Allowed on the JVM, not in Rust: the native binding must refuse it.
            int[] shared = new int[8];
            System.out.println(RustSlices.copy(new SliceMutI32(shared, 0, 4), new SliceI32(shared, 2, 4)));
            return;
        }
        if (args.length == 1 && args[0].equals("unequal")) {
            // @SameLength: the JVM does not check it, native code refuses the call.
            int[] values = {1, 2, 3, 4};
            System.out.println(RustSlices.weighted(new SliceI32(values, 0, 3), new SliceI32(values, 0, 4)));
            return;
        }
        var text = new StringBuilder();
        for (int size : new int[] {0, 1, 7, 4096, 4097, 20000}) {
            int[] ints = new int[size + 2];
            long[] longs = new long[size];
            double[] doubles = new double[size];
            byte[] bytes = new byte[size / 2 + 1];
            for (int index = 0; index < size; index++) {
                ints[index + 1] = (index * 0x9E3779B9) >> 7;
                longs[index] = (long) index * index - 40;
                doubles[index] = index * 0.5 - 3;
            }
            for (int index = 0; index < bytes.length; index++) bytes[index] = (byte) (index * 7);
            int[] target = new int[size];
            // The slices leave out the first and the last element, which must stay as they are.
            ints[0] = 111;
            ints[size + 1] = 222;
            text.append(size).append(": ")
                    .append(guard(() -> RustSlices.total(new SliceI32(ints, 1, size)))).append(' ')
                    .append(guard(() -> RustSlices.copy(new SliceMutI32(target, 0, size), new SliceI32(ints, 1, size)))).append(' ')
                    .append(guard(() -> RustSlices.sort(new SliceMutI32(ints, 1, size)))).append(' ')
                    .append(guard(() -> RustSlices.scale(new SliceMutF64(doubles, 0, size), 1.5))).append(' ')
                    .append(guard(() -> RustSlices.mixed(new SliceI64(longs, 0, size), 3, new SliceU8(bytes, 0, bytes.length)))).append(' ')
                    .append(guard(() -> RustSlices.copy(new SliceMutI32(target, 0, size), new SliceI32(ints, 0, size + 1)))).append(' ')
                    .append(guard(() -> RustSlices.at(new SliceF64(doubles, 0, size), size / 2))).append(' ')
                    .append(guard(() -> RustSlices.at(new SliceF64(doubles, 0, size), size))).append(' ')
                    // The same array twice: two shared slices may overlap.
                    .append(guard(() -> RustSlices.weighted(new SliceI32(ints, 1, size), new SliceI32(ints, 1, size)))).append(' ')
                    .append(guard(() -> RustSlices.weighted(new SliceI32(ints, 0, size), new SliceI32(ints, 2, size)))).append(" | ")
                    .append(Arrays.hashCode(ints)).append(' ').append(Arrays.hashCode(target)).append(' ')
                    .append(Arrays.hashCode(doubles)).append(' ').append(ints[0]).append(' ').append(ints[size + 1]).append('\n');
        }
        System.out.print(text);
    }

    private static String guard(LongSupplier body) {
        try {
            return String.valueOf(body.getAsLong());
        } catch (Panic panic) {
            return "panic";
        }
    }
}
