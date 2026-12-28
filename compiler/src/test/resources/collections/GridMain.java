package shapes;

public final class GridMain {
    interface Run { Object run(); }
    static void show(String name, Run run) {
        try { System.out.println(name + " " + run.run()); } catch (Throwable thrown) { System.out.println(name + " " + thrown.getClass().getName()); }
    }
    public static void main(String[] args) {
        for (int size = 3; size < 9; size++) {
            Grid grid = new Grid(size), other = new Grid(4);
            show("last", grid::last);
            for (int i = 0; i < size; i++) { grid.set(i, Grid.Block.STONE); if (i % 2 == 0) grid.set(i, i, Grid.Block.WATER); }
            for (int x = -1; x <= size; x++) { int n = x; show("get", () -> grid.get(n, 1)); show("get", () -> grid.get(n, 2)); }
            show("null", () -> { grid.set(0, 0, null); return 1; });
            show("outside", () -> { grid.set(size(grid), 40, Grid.Block.AIR); return 1; });
            show("fill", () -> grid.fill(1, 0, Grid.Block.AIR, Grid.Block.STONE));
            show("fill", () -> grid.fill(1, 0, Grid.Block.STONE, null));
            show("solid", grid::solid); show("changes", grid::changes); show("last", grid::last);
            show("compare", () -> grid.compare(other));
        }
        show("deep", () -> new Grid(1000).fill(0, 0, Grid.Block.AIR, Grid.Block.STONE) > 5);
    }
    static int size(Grid grid) { return 40; }
}
