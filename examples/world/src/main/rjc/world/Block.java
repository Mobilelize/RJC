package world;

/** What a tile is made of. */
public enum Block {
    AIR(' ', 1), GRASS('"', 2), STONE('#', 0), WATER('~', 5), GOLD('$', 1);

    private final char symbol;
    private final int cost;

    Block(char symbol, int cost) {
        this.symbol = symbol;
        this.cost = cost;
    }

    public char symbol() {
        return symbol;
    }

    /** The steps that walking over it takes; 0 where nobody can walk. */
    public int cost() {
        return cost;
    }

    public boolean solid() {
        return cost == 0;
    }
}
