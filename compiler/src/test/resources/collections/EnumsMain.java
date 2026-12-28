package shapes;

public final class EnumsMain {
    interface Run { Object run(); }
    static void show(String name, Run run) {
        try { System.out.println(name + " " + run.run()); } catch (Throwable thrown) { System.out.println(name + " " + thrown.getClass().getName() + (thrown instanceof NullPointerException ? "" : thrown.getMessage())); }
    }
    public static void main(String[] args) {
        for (int x = 0; x < 9; x++) {
            int n = x;
            show("walk " + n, () -> Enums.walk(n));
            show("blocks " + n, () -> Enums.blocks(n));
            show("statement " + n, () -> Enums.statement(n));
            show("lists " + n, () -> Enums.lists(n));
            show("cells " + n, () -> Enums.cells(n * 5));
            show("nothing " + n, () -> Enums.nothing(n));
            show("switch " + n, () -> Enums.nullSwitch(n));
            show("ordinal " + n, () -> Enums.nullOrdinal(n));
            for (int y = 0; y < 4; y++) { int m = y; show("compare", () -> Enums.compare(n, m)); }
        }
        for (String name : new String[] {"NORTH", "WEST", "north", "", "Side"}) show("named " + name, () -> Enums.named(name));
        for (var side : Enums.Side.values()) show("turned " + side, () -> Enums.turned(side, 3));
        show("turned null", () -> Enums.turned(null, 0));
        show("turned null", () -> Enums.turned(null, 1));
        for (var left : Enums.Block.values()) for (var right : Enums.Block.values()) show("heavier", () -> Enums.heavier(left, right));
        show("heavier", () -> Enums.heavier(null, Enums.Block.LAMP));
        show("moved", () -> Enums.moved(new Enums.Cell(4, Enums.Block.LAMP, null), Enums.Side.WEST));
        show("moved", () -> Enums.moved(new Enums.Cell(4, null, Enums.Side.EAST), null));
    }
}
