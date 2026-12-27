package demo.nativejar.values;

import dev.rjc.rust.Panic;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;

/** Native code that catches what it throws: every order of try, catch and finally. */
public final class Catches {
    private Catches() {}

    /** The first catch that fits, for the exceptions of Throws, of Java's own checks and of Rust. */
    public static int caught(int kind, boolean said) {
        try {
            return kind < 20 ? Throws.kind(kind, said) : checks(kind);
        } catch (ArrayIndexOutOfBoundsException | NumberFormatException e) {
            return -1;
        } catch (IndexOutOfBoundsException e) {
            return -2;
        } catch (IllegalArgumentException e) {
            return -3;
        } catch (ArithmeticException e) {
            return -4;
        } catch (Panic e) {
            return -5;
        } catch (RuntimeException e) {
            return -6;
        } catch (Throwable e) {
            return -7;
        }
    }

    private static int checks(int kind) {
        int[] values = {1, 2, 3};
        switch (kind) {
            case 20: return values[kind];
            case 21: return kind / (kind - 21);
            case 22:
                int[] less = new int[21 - kind];
                return less.length;
            case 23: return Math.addExact(Integer.MAX_VALUE, kind);
            case 24: return "text".charAt(kind);
            case 25: return "text".substring(kind).length();
            case 26: return VecI32.withCapacity(2).asSlice().index(kind);
            default: return kind;
        }
    }

    /** What the body wrote before it failed stays; the loop goes on. */
    public static long loops(SliceMutI32 values, int by) {
        long seen = 0;
        rows:
        for (int i = 0; i < 12; i++) {
            try {
                if (i == 2) continue;
                if (i == 9) break;
                if (i == 7 && by == 5) break rows;
                seen = seen * 3 + i;
                values.set(i % values.len(), values.index(i % values.len()) / (i % by));
                seen += 100;
            } catch (ArithmeticException e) {
                seen += 7;
                if (by == 3 && i == 6) break;
                continue;
            } finally {
                seen += 1000;
            }
            seen++;
        }
        return seen;
    }

    /** An exit of the finally wins over that of the body. */
    @SuppressWarnings("finally")
    public static int last(int n) {
        int steps = 0;
        for (int i = 0; i < 5; i++) {
            try {
                if (n == 1) return 100 + steps;
                if (n == 2) throw new IllegalStateException("lost");
                steps += 10;
            } finally {
                steps++;
                if (n == 2 && i < 3) continue;
                if (n == 2) break;
                if (n == 3) return steps;
            }
        }
        return steps;
    }

    /** Not caught here: it arrives with its message, although the finally makes and catches another one. */
    public static int passes(int n, SliceMutI32 log) {
        try {
            if (n > 3) throw new IllegalArgumentException("n is " + n);
            return 12 / n;
        } finally {
            log.set(0, log.index(0) + 1);
            try {
                if (n != 2) throw new IllegalStateException("inside " + n);
            } catch (IllegalStateException e) {
                log.set(1, log.index(1) + e.getMessage().length());
            }
        }
    }

    /** Nested, thrown again, and replaced by another one with a message made of the first. */
    public static String said(int n) {
        String text = "start";
        try {
            try {
                text = "tried " + n;
                if (n == 0) throw new IllegalArgumentException("zero");
                if (n == 1) throw new IllegalStateException("one \u00e9\u20ac");
                if (n == 2) throw new UnsupportedOperationException("two");
                text += "!";
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("because of " + e.getMessage());
            } catch (UnsupportedOperationException e) {
                text += " again";
                throw e;
            }
        } catch (IllegalStateException e) {
            String message = e.getMessage();
            return text + ": " + message;
        }
        return text;
    }

    /** Values made in the body and used after it, and one that ends with it. */
    public static int made(int n) {
        int[] values;
        int total = 0;
        try {
            var own = VecI32.default_();
            for (int i = 0; i < n; i++) own.push(i * i);
            values = new int[n - 2];
            for (int i = 0; i < values.length; i++) values[i] = own.asSlice().index(i + 2);
            total = own.asSlice().index(4);
        } catch (NegativeArraySizeException e) {
            values = new int[] {n, 5};
        } catch (Panic e) {
            values = new int[] {7};
        }
        for (int value : values) total += value;
        return total;
    }

    /** Without a result. */
    public static void fill(SliceMutI32 values, int from) {
        try {
            for (int i = 0; ; i++) values.set(i, from / ((int) values.len() - 1 - i));
        } catch (ArithmeticException e) {
            values.set(values.len() - 1, -1);
        }
    }

    /** Texts that leave the body, by a return, by an exception and in a variable. */
    public static String text(String given, int n) {
        String s;
        String kept = given;
        try {
            s = given + n;
            kept = s;
            if (n == 1) return s;
            if (n == 2) throw new Error(s);
            s = given.substring(n);
        } catch (StringIndexOutOfBoundsException e) {
            s = "short";
        } catch (Error e) {
            s = e.getMessage() + kept;
        }
        return s + kept;
    }

    /** A try inside a catch, which throws the outer exception again and reads it after. */
    public static int inCatch(int n) {
        try {
            throw new IllegalArgumentException("a");
        } catch (IllegalArgumentException e) {
            try {
                if (n == 0) throw e;
                if (n == 1) throw new Error("b" + e.getMessage());
                return n / (n - 2);
            } catch (Error inner) {
                return inner.getMessage().length() + e.getMessage().length() * 10;
            }
        }
    }

    /** Exits of a try in a try in a try. */
    public static int deep(int n) {
        int at = 0;
        outer:
        for (int i = 0; i < 3; i++) {
            try {
                try {
                    try {
                        at += 1;
                        if (n == 0) break outer;
                        if (n == 1) continue outer;
                        if (n == 2) return at;
                        if (n == 3) throw new IllegalStateException("three");
                    } finally {
                        at += 10;
                    }
                    at += 100;
                } catch (NullPointerException e) {
                    at = -1;
                } finally {
                    at += 1000;
                }
            } catch (RuntimeException e) {
                at += e.getMessage().length() * 10000;
            }
        }
        return at;
    }

    /** The finally reads the text that the body returns, and changes the variable. */
    public static String keptText(int n, SliceMutI32 log) {
        String s = "t" + n;
        try {
            if (n > 1) return s;
            s += "more";
            return s + 10 / n;
        } finally {
            log.set(0, s.length());
            s = "gone";
        }
    }

    private static int[] row(int n) {
        int[] made = {n, n + 1, n + 2};
        try {
            made[n] = 9;
            return made;
        } catch (ArrayIndexOutOfBoundsException e) {
            return new int[n + 5];
        }
    }

    /** An array out of the closure of a helper. */
    public static int rows(int n) {
        try {
            int[] r = row(n);
            int sum = r.length * 1000;
            for (int x : r) sum += x;
            return sum;
        } finally {
            n = 0;
        }
    }

    /** Returns without a value. */
    public static void early(SliceMutI32 v, int n) {
        for (int i = 0; i < 4; i++) {
            try {
                if (i == n) return;
                v.set(i, 9 / (n - 2));
            } catch (ArithmeticException e) {
                v.set(i, -9);
                if (i == 1) return;
            }
        }
    }

    /** The messages of Java's own checks are those of the JVM that runs this. */
    public static String checked(int kind) {
        int[] row = {1, 2, 3};
        try {
            switch (kind) {
                case 0: return "" + 1 / kind;
                case 1: return "" + row[kind + 5];
                case 2: return "" + "ab\u0100".charAt(kind + 1);
                case 3: return "" + "abc".charAt(kind);
                case 4: return "abc".substring(kind);
                case 5: return "abcdef".substring(kind, 2);
                case 6: return "" + Math.multiplyExact(kind * 1000000000L, 1L << 40);
                default: return "" + VecI32.withCapacity(0).remove(kind);
            }
        } catch (RuntimeException e) {
            return e.getMessage();
        }
    }
}
