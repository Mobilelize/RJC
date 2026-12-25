package demo.nativejar.arrays;

import dev.rjc.runtime.NativeObject;

/** A native object whose private methods take and give arrays, and which gives Java copies of its arrays of arrays. */
public final class Maze implements NativeObject {
    private int[][] cells;
    private int steps;

    public Maze(int size) {
        cells = new int[size][size];
    }

    /** Uses the object besides the array that it writes. */
    private int number(int[] row, int start) {
        for (int i = 0; i < row.length; i++) row[i] = start + i + steps;
        steps++;
        return row.length;
    }

    private int[] numbered(int length, int start) {
        int[] row = new int[length];
        number(row, start);
        return row;
    }

    public int walk(int row) {
        int[] made = numbered(cells.length, row * 10);
        int[] more = {1, 2, 3};
        int count = number(more, 5);
        cells[row] = made;
        return count + more[2];
    }

    public int[][] cells() {
        int[][] all = new int[cells.length][];
        for (int i = 0; i < all.length; i++) all[i] = cells[i].clone();
        return all;
    }

    public Step[] steps() {
        Step[] all = new Step[steps];
        for (int i = 0; i < all.length; i++) all[i] = new Step(i, steps);
        return all;
    }
}
