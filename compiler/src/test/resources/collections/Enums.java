package shapes;

import java.util.ArrayList;
import java.util.List;

/** Enums as ordinary Java writes them. The answers of native code are compared with those of Java. */
public final class Enums {
    enum Side { NORTH, EAST, SOUTH, WEST;
        Side next() { return values()[(ordinal() + 1) % values().length]; }
        Side opposite() {
            return switch (this) { case NORTH -> SOUTH; case SOUTH -> NORTH; case EAST -> WEST; case WEST -> EAST; };
        }
        static Side of(int number) { return values()[Math.floorMod(number, 4)]; }
        boolean isNorth() { return this == NORTH; }
    }

    enum Block {
        AIR(0, false, "air"), STONE(3, true, "stone"), WATER(1, false, "water"), LAMP(2, true, "lamp") {
            @Override int light(int depth) { return 15 - depth; }
            @Override public String toString() { return "Lamp!"; }
        };

        private final int weight;
        final boolean solid;
        private final String label;
        private final int twice;
        private final Side front = Side.EAST;

        Block(int weight, boolean solid, String label) {
            this.weight = weight;
            this.solid = solid;
            this.label = label;
            this.twice = weight * 2 + LIFT;
        }

        static final int LIFT = 7;

        int weight() { return weight; }
        String label() { return this.label; }
        int light(int depth) { return depth > 3 ? 0 : 4 - depth; }
        boolean heavier(Block other) { return weight > other.weight; }
        int score() { return twice + front.ordinal() + light(1); }
    }

    record Cell(int x, Block block, Side side) {
        int worth() { return x * block.weight() + side.ordinal(); }
    }

    public static String walk(int n) {
        Side side = Side.of(n);
        String out = "";
        for (int step = 0; step < 5; step++) {
            out += side + ":" + side.ordinal() + side.opposite() + side.isNorth() + " ";
            side = side.next();
        }
        return out;
    }

    public static String blocks(int depth) {
        String out = "";
        for (Block block : Block.values()) {
            out += block + "/" + block.name() + "/" + block.label() + "/" + block.weight() + "/" + block.solid + "/" + block.light(depth) + "/" + block.score() + "/" + block.heavier(Block.WATER) + " ";
        }
        return out;
    }

    public static int statement(int n) {
        Block block = Block.values()[n];
        int sum = 0;
        switch (block) {
            case AIR: sum += 1;
            case STONE: sum += 10; break;
            case WATER: return -5;
            default: sum += 100;
        }
        return sum;
    }

    public static String lists(int n) {
        List<Side> sides = new ArrayList<>();
        for (int i = 0; i < n; i++) sides.add(Side.of(i * 3));
        int north = 0;
        for (Side side : sides) if (side == Side.NORTH) north++;
        boolean first = n > 0 && sides.get(0) == Side.NORTH, same = n > 5 && sides.get(1) == sides.get(5);
        return north + " " + first + same + sides.contains(Side.WEST) + sides.indexOf(Side.SOUTH) + " " + sides.size();
    }

    public static int cells(int n) {
        List<Cell> cells = new ArrayList<>();
        for (int i = 0; i < n; i++) cells.add(new Cell(i, Block.values()[i % 4], Side.of(i)));
        int sum = 0;
        for (Cell cell : cells) {
            if (cell.block() == Block.WATER) continue;
            sum += cell.worth() + (cell.side() == Side.WEST ? 1000 : 0);
        }
        return sum;
    }

    public static String nothing(int n) {
        Side side = n == 0 ? null : Side.WEST;
        String out = "side " + side + (side == null) + String.valueOf(side);
        if (n > 1) side = null;
        return out + side.name();
    }

    public static int nullSwitch(int n) {
        Side side = n == 0 ? null : Side.SOUTH;
        return switch (side) { case SOUTH -> 1; default -> 2; };
    }

    public static int nullOrdinal(int n) { Side side = n == 0 ? null : Side.SOUTH; return side.ordinal(); }

    public static String named(String name) { return Side.valueOf(name).next().toString(); }

    public static int compare(int a, int b) {
        Side left = Side.of(a), right = Side.of(b);
        return left.compareTo(right) * 10 + (left.equals(right) ? 1 : 0) + (left.equals(null) ? 5 : 0);
    }

    // Enums between Java and native code.
    public static Side turned(Side side, int times) {
        for (int i = 0; i < times; i++) side = side.next();
        return side;
    }

    public static Block heavier(Block left, Block right) { return left == null ? right : left.heavier(right) ? left : right; }

    public static Cell moved(Cell cell, Side side) { return new Cell(cell.x() + 1, cell.block(), side); }
}
