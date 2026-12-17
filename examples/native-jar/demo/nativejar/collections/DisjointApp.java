package demo.nativejar.collections;

import dev.rjc.rust.Panic;

/** Runs {@link Disjoint}. */
public final class DisjointApp {
    private DisjointApp() {}

    public static void main(String[] args) {
        for (int count : new int[] {0, 3, 5, 9}) {
            for (long first = 0; first < 4; first++) {
                for (long second = 1; second < 6; second += 2) {
                    System.out.println(count + " " + first + " " + second + " " + Disjoint.elements(count, first, second, 4)
                            + " " + Disjoint.ranges(count, first, second, 5));
                    try {
                        System.out.println(Disjoint.keys(count, (int) first, (int) second));
                    } catch (Panic panic) {
                        System.out.println("Panic");
                    }
                }
            }
        }
        for (int index : new int[] {0, 1, 2, -1}) {
            try {
                System.out.println(Disjoint.outside(index));
            } catch (ArrayIndexOutOfBoundsException failure) {
                System.out.println("out of bounds");
            }
        }
    }
}
