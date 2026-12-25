package demo.nativejar.values;

import dev.rjc.rust.core.cmp.Ordering;
import dev.rjc.rust.primitive.I32;

/** Java's switch: statements that fall through, expressions with yield, on numbers, chars, Strings and enum constants. */
public final class Switches {
    private Switches() {}

    private static final int LIMIT = 40;

    /** The default in the middle, two values for one body, and bodies that run into the next. */
    public static int falling(int x) {
        int sum = 1;
        switch (x) {
            case 1:
                sum += 1;
            case 2:
                int more = x * 10;
                sum += more;
                break;
            default:
                sum *= 7;
            case 4:
            case -5:
                more = 3;
                sum += more;
                if (x > 50) return -sum;
            case LIMIT + 1:
                sum += 100;
        }
        return sum;
    }

    /** break leaves the switch, continue the loop round, and a label the loop. */
    public static long loops(int count) {
        long sum = 0;
        rounds:
        for (int i = 0; i < count; i++) {
            switch (i % 9) {
                case 0, 8 -> sum += i;
                case 1 -> {
                    if (sum % 2 == 0) break;
                    sum = sum * 3 + 1;
                }
                case 2 -> {
                    continue;
                }
                case 7 -> {
                    if (i > 60) break rounds;
                }
                default -> {
                    for (int j = 0; j < 5; j++) {
                        if (j == i % 4) break;
                        sum += j;
                    }
                }
            }
            sum ^= i;
        }
        return sum;
    }

    public static int valued(int x) {
        int part = switch (x) {
            case 0, 1 -> 10;
            case 'a' -> 11;
            case LIMIT -> {
                int half = x / 2;
                yield half + switch (half) {
                    case 20 -> 1000;
                    default -> 0;
                };
            }
            default -> x < 0 ? -1 : 100 / (x - 7);
        };
        int other = 1;
        part += switch (part % 3) {
            case 0:
                other += part;
            case 1:
                yield 5;
            default:
                yield 6;
        } * 2;
        return other + x * 2 - switch (part) { case 20 -> 1; default -> part; };
    }

    /** The element is written after the value; an index out of bounds comes last. */
    public static int element(int at, int x) {
        int[] all = {1, 2, 3};
        all[at + 1] = switch (x) {
            case 3 -> 30 / (x - 3);
            default -> x;
        };
        return all[0] * 100 + all[1] * 10 + all[2];
    }

    public static int small(int x) {
        char letter = (char) x;
        byte bits = (byte) x;
        int first = switch (letter) {
            case 'a', 'b' -> 1;
            case 99 -> 2;
            case 65535 -> 3;
            default -> 4;
        };
        short wide = switch (bits) {
            case -1 -> 300;
            case 'a' -> 301;
            case 127 -> 302;
            default -> 303;
        };
        return first * 1000 + wide;
    }

    public static int order(int a, int b) {
        int sum = switch (I32.cmp(a, b)) {
            case Less -> 1;
            case Equal -> 2;
            case Greater -> 3;
        };
        Ordering back = I32.cmp(b, a);
        switch (back) {
            case Less:
                sum += 10;
            case Equal:
                sum += 20;
                break;
            default:
        }
        return sum;
    }

    /** Strings, one of them the same hash as another in Java, and one outside the Basic Multilingual Plane. */
    public static int word(String word) {
        return switch (word) {
            case "Aa", "BB" -> 1;
            case "" -> 2;
            case "C#" -> 3;
            case "\uD83D\uDE00 \u00e9\n" -> 4;
            default -> 5;
        };
    }

    public static String name(int x) {
        return switch (x & 3) {
            case 0 -> "none";
            case 1 -> "one";
            default -> x > 100 ? "many" : "some";
        };
    }
}
