package dev.rjc.compiler.nativebridge;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/**
 * The programs that {@code rjc run} built last, in {@code runs} of RJC's folder. One is named by the digest of everything it was made
 * of: the sources, the options, rustc, the JDK and RJC itself. A program that also read files which are found only by
 * building it has a list of them with their digests, and is used while they are the same.
 */
final class KeptPrograms {
    /** The programs that stay; the one unused for longest goes first. */
    static final int MOST = 20;
    private static final String INPUTS = "inputs";

    private final Path folder;
    private final Path entry;
    private final String name;

    private KeptPrograms(Path home, String key, String name) {
        this.folder = home.resolve("runs");
        this.entry = folder.resolve(key);
        this.name = name;
    }

    /** options is everything besides the contents of the files and RJC that decides what is built; name is that of the built file. */
    static KeptPrograms of(Path home, List<Path> sources, List<String> options, String name) throws IOException {
        var key = new StringBuilder(System.getProperty("java.home")).append('\n').append(System.getProperty("java.version")).append('\n');
        for (String part : System.getProperty("java.class.path").split(File.pathSeparator)) key.append(part).append('\t').append(state(Path.of(part))).append('\n');
        new TreeMap<>(System.getenv()).forEach((variable, value) -> {
            if (variable.startsWith("RJC_")) key.append(variable).append('=').append(value).append('\n');
        });
        for (String option : options) key.append(option.length()).append(':').append(option).append('\n');
        for (Path source : sources) key.append(source.toAbsolutePath().normalize()).append('\t').append(NativeJarPackager.sha256(source)).append('\n');
        return new KeptPrograms(home, NativeJarPackager.sha256(key.toString().getBytes(StandardCharsets.UTF_8)), name);
    }

    /** Which build of RJC a part of the class path is: size and time of a JAR, the newest time and the number of files of a folder. */
    private static String state(Path part) throws IOException {
        if (Files.isRegularFile(part)) return Files.size(part) + " " + Files.getLastModifiedTime(part);
        if (!Files.isDirectory(part)) return "none";
        try (var walk = Files.walk(part)) {
            long[] seen = {0, 0};
            for (var files = walk.filter(Files::isRegularFile).iterator(); files.hasNext(); seen[0]++) {
                seen[1] = Math.max(seen[1], Files.getLastModifiedTime(files.next()).toMillis());
            }
            return seen[0] + " " + seen[1];
        }
    }

    /** The kept file, or null. */
    Path find() {
        Path file = entry.resolve(name);
        try {
            if (!Files.isRegularFile(file) || !Files.isRegularFile(entry.resolve(INPUTS))) return null;
            for (String line : Files.readAllLines(entry.resolve(INPUTS))) {
                Path input = Path.of(line.substring(line.indexOf('\t') + 1));
                if (!Files.isRegularFile(input) || !NativeJarPackager.sha256(input).equals(line.substring(0, line.indexOf('\t')))) return null;
            }
            Files.setLastModifiedTime(entry, FileTime.from(Instant.now()));
            return file;
        } catch (IOException unreadable) {
            return null;
        }
    }

    /** Keeps a built file, and gives the place to run it from: where it was built, when it cannot be kept. inputs: files read besides the sources. */
    Path keep(Path built, List<Path> inputs) {
        try {
            Files.createDirectories(folder);
            Path staged = Files.createTempDirectory(folder, "staged-");
            try {
                Files.copy(built, staged.resolve(name), StandardCopyOption.COPY_ATTRIBUTES);
                var list = new ArrayList<String>();
                for (Path input : inputs) list.add(NativeJarPackager.sha256(input) + "\t" + input.toAbsolutePath().normalize());
                Files.write(staged.resolve(INPUTS), list);
                RunCommand.delete(entry);
                Files.move(staged, entry, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                RunCommand.delete(staged);
            }
            // A program that still runs keeps its file on Windows; it is deleted another time.
            try (var all = Files.list(folder)) {
                record Aged(Path path, FileTime time) {}
                var aged = new ArrayList<Aged>();
                for (Path path : all.toList()) aged.add(new Aged(path, Files.getLastModifiedTime(path)));
                aged.stream().sorted(Comparator.comparing(Aged::time).reversed()).skip(MOST).forEach(old -> RunCommand.delete(old.path()));
            }
            return entry.resolve(name);
        } catch (IOException notKept) {
            return Files.isRegularFile(built) ? built : entry.resolve(name);
        }
    }
}
