package demo.nativejar.values;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;
import java.util.ConcurrentModificationException;
import java.util.NoSuchElementException;

/** Native code that throws: every exception it can make, and messages of every form. */
public final class Throws {
    private Throws() {}

    /** Every kind, with a message, or without one for a negative number. */
    public static int kind(int kind, boolean said) {
        switch (kind) {
            case 0: if (said) throw new RuntimeException("runtime"); else throw new RuntimeException();
            case 1: if (said) throw new IllegalArgumentException("argument"); else throw new IllegalArgumentException();
            case 2: if (said) throw new IllegalStateException("state"); else throw new IllegalStateException();
            case 3: if (said) throw new UnsupportedOperationException("operation"); else throw new UnsupportedOperationException();
            case 4: if (said) throw new IndexOutOfBoundsException("index"); else throw new IndexOutOfBoundsException();
            case 5: if (said) throw new ArrayIndexOutOfBoundsException("array"); else throw new ArrayIndexOutOfBoundsException();
            case 6: if (said) throw new StringIndexOutOfBoundsException("string"); else throw new StringIndexOutOfBoundsException();
            case 7: if (said) throw new NegativeArraySizeException("size"); else throw new NegativeArraySizeException();
            case 8: if (said) throw new ArithmeticException("arithmetic"); else throw new ArithmeticException();
            case 9: if (said) throw new NumberFormatException("number"); else throw new NumberFormatException();
            case 10: if (said) throw new NullPointerException("null pointer"); else throw new NullPointerException();
            case 11: if (said) throw new ClassCastException("cast"); else throw new ClassCastException();
            case 12: if (said) throw new NoSuchElementException("element"); else throw new NoSuchElementException();
            case 13: if (said) throw new ConcurrentModificationException("modification"); else throw new ConcurrentModificationException();
            case 14: if (said) throw new Error("error"); else throw new Error();
            case 15: if (said) throw new AssertionError("assertion"); else throw new AssertionError();
            default: return kind;
        }
    }

    /** A message of every type that native code can write, with sums of numbers and of chars before the first text. */
    public static int parts(byte b, short s, char c, int i, long l, boolean z, String text) {
        throw new IllegalArgumentException(b + s + " " + c + i + ' ' + l + (z ? " yes " : " no ") + z + 1 + 2 + (1 + 2) + text + (char) (c + 1) + 1.5f + "\u0000\u00e9\u20ac");
    }

    /** A throw in a switch expression, and in a helper. */
    public static int area(String shape, int size) {
        int side = checked(size, 1000);
        return switch (shape) {
            case "square" -> side * side;
            case "line" -> side;
            case "" -> throw new IllegalArgumentException("");
            default -> throw new UnsupportedOperationException("no area of '" + shape + "' (" + shape.length() + " chars)");
        };
    }

    private static int checked(int size, int most) throws IllegalArgumentException {
        if (size < 0 || size > most) throw new IllegalArgumentException("size " + size + " is not in 0.." + most);
        return size;
    }

    /** What the loop wrote before the throw stays written, and the quotient may fail before the exception is made. */
    public static int halve(SliceMutI32 values, int by) {
        int sum = 0;
        for (int i = 0; i < values.len(); i++) {
            int value = values.index(i);
            if (value < 0) throw new IllegalStateException("value " + value + " at " + i + ", " + 100 / by + " percent");
            values.set(i, value / 2);
            sum += value;
        }
        return sum;
    }

    /** From a lambda that Rust's sort calls. */
    public static int sorted(int n) {
        VecI32 values = new VecI32();
        for (int i = 0; i < 9; i++) values.push(i * 7 % 9);
        values.asMutSlice().sortByKey(x -> {
            if (x == n) throw new IllegalStateException("found " + x);
            return -x;
        });
        return values.asSlice().index(n & 7);
    }

    /** Only throws; javac asks for no return. */
    public static void never() {
        throw new UnsupportedOperationException("never");
    }
}
