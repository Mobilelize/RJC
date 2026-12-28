package shapes;

import dev.rjc.runtime.NativeObject;

/** Enums, constant arrays, overloads and recursion in a native object. */
public final class Grid implements NativeObject {
    enum Block { AIR, STONE, WATER; boolean solid() { return this == STONE; } }
    static final int[] DX = {1, 0, -1, 0}, DY = {0, 1, 0, -1};
    static final int EDGE = 2;

    private final int width;
    private final int[] cells;
    private int changes;
    private Block last = null;

    public Grid(int width) {
        this.width = width;
        this.cells = new int[width * width];
    }

    public Block get(int x, int y) { return x < 0 || y < 0 || x >= width || y >= width ? null : Block.values()[cells[x + y * width]]; }
    public void set(int x, int y, Block block) { cells[x + y * width] = block.ordinal(); last = block; changes++; }
    public void set(int x, Block block) { set(x, EDGE, block); }
    public Block last() { return last; }
    public int changes() { return changes; }

    public int fill(int x, int y, Block from, Block to) {
        if (get(x, y) != from || from == to) return 0;
        set(x, y, to);
        int all = 1;
        for (int d = 0; d < DX.length; d++) all += fill(x + DX[d], y + DY[d], from, to);
        return all;
    }

    public int solid() { int n = 0; for (int i = 0; i < cells.length;) if (Block.values()[cells[i++]].solid()) n++; return n; }
    public int compare(Grid other) { return solid() + other.solid() + (get(0, 0) == other.get(0, 0) ? 100 : 0); }
}
