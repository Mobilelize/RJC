package demo.nativejar.slices;

import dev.rjc.rust.Panic;

/** Runs {@link SliceArrays}. */
public final class SliceArraysApp {
    private SliceArraysApp() {}

    public static void main(String[] args) {
        for (int count : new int[] {0, 1, 2, 3, 4, 5, 8, 13, 100}) {
            System.out.println(count + " " + SliceArrays.chunks(count) + " " + SliceArrays.chunksMut(count) + " " + SliceArrays.windows(count)
                    + " " + SliceArrays.cursorMut(count));
            for (int at : new int[] {-1, 0, 1, 3, 12, 99}) {
                String selected;
                try {
                    selected = String.valueOf(SliceArrays.select(count, at));
                } catch (Panic panic) {
                    selected = "Panic";
                }
                System.out.println(count + " " + at + " " + selected + " " + SliceArrays.element(count, at) + " " + SliceArrays.cursor(count, at)
                        + " " + SliceArrays.taken(at, count));
            }
        }
    }
}
