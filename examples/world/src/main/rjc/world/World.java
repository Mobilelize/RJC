package world;

import dev.rjc.runtime.NativeObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** The world: its tiles, and the ways through it. */
public final class World implements NativeObject {
    private static final int[] DX = {1, 0, -1, 0}, DY = {0, 1, 0, -1};

    private final int width, height;
    private final long seed;
    private final Block[] tiles;
    private int changes;

    public World(int width, int height, long seed) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("a world needs tiles: " + width + " x " + height);
        this.width = width;
        this.height = height;
        this.seed = seed;
        this.tiles = new Block[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) tiles[y * width + x] = made(x, y);
        }
    }

    private Block made(int x, int y) {
        double rock = Noise.smooth(seed, x / 6.0, y / 4.0);
        if (rock > 0.62) return Noise.at(seed + 1, x, y) > 0.93 ? Block.GOLD : Block.STONE;
        double wet = Noise.smooth(seed + 2, x / 9.0, y / 5.0);
        if (wet > 0.7) return Block.WATER;
        return wet > 0.45 ? Block.GRASS : Block.AIR;
    }

    public int width() { return width; }

    public int height() { return height; }

    public int changes() { return changes; }

    public boolean inside(int x, int y) {
        return x >= 0 && y >= 0 && x < width && y < height;
    }

    public Block get(int x, int y) {
        if (!inside(x, y)) throw new IndexOutOfBoundsException("no tile at " + x + ", " + y);
        return tiles[y * width + x];
    }

    public void set(int x, int y, Block block) {
        if (get(x, y) == block) return;
        tiles[y * width + x] = block;
        changes++;
    }

    public Map<Block, Integer> count() {
        Map<Block, Integer> counts = new HashMap<>();
        for (Block block : tiles) counts.merge(block, 1, Integer::sum);
        return counts;
    }

    /** The first tile from there on that one can stand on, or null. */
    public Pos free(int x, int y) {
        for (int at = y * width + x; at < tiles.length; at++) {
            if (!tiles[at].solid()) return new Pos(at % width, at / width);
        }
        return null;
    }

    private record Step(int at, int cost) implements Comparable<Step> {
        @Override public int compareTo(Step other) {
            return Integer.compare(cost, other.cost);
        }
    }

    /** The cheapest way between two places, or an empty list. */
    public List<Pos> path(Pos from, Pos to) {
        int start = from.y() * width + from.x(), goal = to.y() * width + to.x();
        int[] cost = new int[tiles.length], back = new int[tiles.length];
        java.util.Arrays.fill(cost, Integer.MAX_VALUE);
        PriorityQueue<Step> open = new PriorityQueue<>();
        cost[start] = 0;
        back[start] = -1;
        open.add(new Step(start, 0));
        while (!open.isEmpty()) {
            Step step = open.poll();
            if (step.at() == goal) break;
            if (step.cost() > cost[step.at()]) continue;
            int x = step.at() % width, y = step.at() / width;
            for (int i = 0; i < DX.length; i++) {
                int nx = x + DX[i], ny = y + DY[i];
                if (!inside(nx, ny)) continue;
                int next = ny * width + nx;
                if (tiles[next].solid()) continue;
                int total = step.cost() + tiles[next].cost();
                if (total < cost[next]) {
                    cost[next] = total;
                    back[next] = step.at();
                    open.add(new Step(next, total));
                }
            }
        }
        List<Pos> path = new ArrayList<>();
        if (cost[goal] == Integer.MAX_VALUE) return path;
        for (int at = goal; at != -1; at = back[at]) path.add(new Pos(at % width, at / width));
        java.util.Collections.reverse(path);
        return path;
    }

    /** How many tiles can be reached from there. */
    public int reachable(Pos from) {
        boolean[] seen = new boolean[tiles.length];
        ArrayDeque<Pos> open = new ArrayDeque<>();
        open.add(from);
        seen[from.y() * width + from.x()] = true;
        int count = 0;
        while (!open.isEmpty()) {
            Pos pos = open.poll();
            count++;
            for (int i = 0; i < DX.length; i++) {
                Pos next = pos.plus(DX[i], DY[i]);
                if (!inside(next.x(), next.y())) continue;
                int at = next.y() * width + next.x();
                if (seen[at] || tiles[at].solid()) continue;
                seen[at] = true;
                open.add(next);
            }
        }
        return count;
    }

    /** The world as text, a line for each row. */
    public String draw() {
        StringBuilder text = new StringBuilder(tiles.length + height);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) text.append(tiles[y * width + x].symbol());
            text.append('\n');
        }
        return text.toString();
    }
}
