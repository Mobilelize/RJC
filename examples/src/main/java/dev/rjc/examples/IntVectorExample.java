package dev.rjc.examples;

import dev.rjc.runtime.RjcIntVector;

public final class IntVectorExample {
    public static void main(String[] args) {
        try (var values = new RjcIntVector()) {
            values.push(5);
            values.push(8);
            values.push(13);
            try (var split = values.splitAtMutable(1)) {
                try (var left = split.left().borrow(0, 1, true)) {
                    left.set(0, 6);
                }
                split.right().set(0, 9);
            }
            System.out.println(values.get(0) + values.get(1) + values.pop());
            values.extendFrom(new int[]{ 2, 3 }, 0, 2);
            int[] copy = new int[values.size()];
            values.copyInto(copy, 0);
            System.out.println(java.util.Arrays.toString(copy));
        }
    }
}
