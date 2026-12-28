package world;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Ordinary Java around the native world. */
public final class Main {
    public static void main(String[] args) throws IOException {
        try (World world = new World(64, 18, 7)) {
            System.out.print(world.draw());
            Pos start = world.free(0, 0), end = world.free(40, 15);
            List<Pos> path = world.path(start, end);
            System.out.println("from " + start + " to " + end + ": " + path.size() + " steps, " + world.reachable(start) + " tiles in reach");
            world.set(start.x(), start.y(), Block.GOLD);
            System.out.println(world.changes() + " change, " + world.count().get(Block.GOLD) + " gold, " + world.get(start.x(), start.y()));
            System.out.println(Game.run(world, start, 12, 40));
            Path file = Files.createTempFile("world", ".txt");
            Files.writeString(file, Save.pack(world.draw()));
            System.out.println(Files.size(file) + " bytes saved, same: " + Save.unpack(Files.readString(file)).equals(world.draw()) + ", " + Save.letters(world.draw()));
            Files.delete(file);
        }
    }
}
