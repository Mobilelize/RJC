package dev.rjc.gradle;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.zip.ZipInputStream;

/**
 * A Java of RJC's own for its compiler: an archive of Eclipse Temurin, of which this plugin knows size and SHA-256
 * ({@code java-archives.tsv}), unpacked into {@code ~/.rjc/java/<name of the archive>}. Neither the project nor the computer uses
 * it for anything else. The folder appears only when all of it is there. The compiler does the same for Rust (RustInstall).
 */
record JavaInstall(Path home, String address, long bytes, String sha256) {
    /** The place of the folder .rjc, as for the compiler. */
    static final String HOME = "rjc.home";
    private static final int TRIES = 5;

    /** The archive for this computer; empty for a system that has none. */
    static Optional<JavaInstall> here() {
        String system = System.getProperty("os.name").toLowerCase(Locale.ROOT), processor = System.getProperty("os.arch");
        String os = system.startsWith("windows") ? "windows" : system.startsWith("mac") ? "mac" : system;
        String arch = processor.equals("amd64") || processor.equals("x86_64") ? "x64" : processor;
        Path home = Path.of(System.getProperty(HOME, System.getProperty("user.home") + "/.rjc"));
        try (var table = JavaInstall.class.getResourceAsStream("java-archives.tsv")) {
            return new String(table.readAllBytes(), StandardCharsets.UTF_8).lines().filter(line -> !line.startsWith("#")).map(line -> line.split("\t"))
                    .filter(parts -> parts[0].equals(os) && parts[1].equals(arch)).findFirst()
                    .map(parts -> new JavaInstall(home, parts[2], Long.parseLong(parts[3]), parts[4]));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private String name() { return address.substring(address.lastIndexOf('/') + 1); }

    Path folder() { return home.resolve("java").resolve(name().replaceFirst("\\.(zip|tar\\.gz)$", "")); }

    /** The java command, or empty when it is not installed. */
    Optional<String> java() {
        for (String place : List.of("bin/java.exe", "bin/java", "Contents/Home/bin/java")) {
            Path java = folder().resolve(place);
            if (Files.isRegularFile(java)) return Optional.of(java.toString());
        }
        return Optional.empty();
    }

    String offer() { return "Eclipse Temurin (" + (bytes + 500_000) / 1_000_000 + " MB to download, about two and a half times that on disk) into " + folder(); }

    /** Fetches, checks and unpacks it unless it is there. An interrupted download goes on where it stopped. */
    String install(Consumer<String> says) throws IOException, InterruptedException {
        if (java().isPresent()) return java().get();
        Path all = Files.createDirectories(home.resolve("java"));
        // Two projects of one build, or two builds, may want it at the same time.
        try (var channel = FileChannel.open(all.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE); var lock = lock(channel)) {
            if (java().isPresent()) return java().get();
            // Named by its digest: another version never goes on with this file.
            Path file = Files.createDirectories(all.resolve("downloads")).resolve(sha256);
            says.accept("RJC downloads a Java for its compiler: " + offer());
            download(file);
            Path staged = Files.createTempDirectory(all, "staged-");
            try {
                if (name().endsWith(".zip")) unzip(file, staged);
                else untar(file, staged);
                // The archive has one folder with everything in it.
                List<Path> inside;
                try (var entries = Files.list(staged)) {
                    inside = entries.toList();
                }
                if (inside.size() != 1 || !Files.isDirectory(inside.get(0))) throw new IOException(name() + " does not hold one folder");
                Files.move(inside.get(0), folder(), StandardCopyOption.ATOMIC_MOVE);
            } finally {
                delete(staged);
            }
            Files.delete(file);
            return java().orElseThrow(() -> new IOException("there is no java command in " + folder()));
        }
    }

    private static FileLock lock(FileChannel channel) throws IOException, InterruptedException {
        while (true) {
            try {
                return channel.lock();
            } catch (OverlappingFileLockException other) {
                // Another task of this JVM has it.
                Thread.sleep(200);
            }
        }
    }

    private void download(Path file) throws IOException {
        URI from = URI.create(address);
        if (!from.getScheme().equals("https") && !List.of("localhost", "127.0.0.1").contains(from.getHost())) {
            throw new IOException("RJC fetches Java over https only, not from " + from);
        }
        int failures = 0;
        while (size(file) < bytes) {
            long before = size(file);
            IOException failed = null;
            try {
                more(from, file, before);
            } catch (IOException failure) {
                failed = failure;
            }
            failures = size(file) > before ? 0 : failures + 1;
            if (failures == TRIES) throw new IOException("could not download " + from + (failed == null ? "" : ": " + failed), failed);
        }
        String found = digest(file);
        if (size(file) != bytes || !found.equals(sha256)) {
            Files.delete(file);
            throw new IOException(from + " is not the file that RJC knows: its SHA-256 is " + found + " and not " + sha256 + ". Nothing was installed");
        }
    }

    private void more(URI from, Path file, long have) throws IOException {
        var connection = (HttpURLConnection) from.toURL().openConnection();
        connection.setConnectTimeout(30_000);
        connection.setReadTimeout(30_000);
        connection.setRequestProperty("User-Agent", "rjc");
        if (have > 0) connection.setRequestProperty("Range", "bytes=" + have + "-");
        try {
            int status = connection.getResponseCode();
            if (status != 200 && status != 206) throw new IOException("the server answered " + status);
            // A server that does not know ranges sends all of it again.
            if (status == 200) have = 0;
            try (var input = connection.getInputStream(); var output = Files.newOutputStream(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    have == 0 ? StandardOpenOption.TRUNCATE_EXISTING : StandardOpenOption.APPEND)) {
                byte[] buffer = new byte[1 << 16];
                for (int count; (count = input.read(buffer)) > 0; ) {
                    have += count;
                    if (have > bytes) throw new IOException("the server sent more than the " + bytes + " bytes of the file");
                    output.write(buffer, 0, count);
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    private static long size(Path file) throws IOException { return Files.exists(file) ? Files.size(file) : 0; }

    private static String digest(Path file) throws IOException {
        try (var input = new DigestInputStream(Files.newInputStream(file), MessageDigest.getInstance("SHA-256"))) {
            input.transferTo(OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(input.getMessageDigest().digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void unzip(Path file, Path folder) throws IOException {
        try (InputStream input = new BufferedInputStream(Files.newInputStream(file), 1 << 16); var zip = new ZipInputStream(input)) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                Path to = folder.resolve(entry.getName()).normalize();
                if (!to.startsWith(folder)) throw new IOException("the archive has a path outside its folder: " + entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(to);
                } else {
                    Files.createDirectories(to.getParent());
                    Files.copy(zip, to);
                }
            }
        }
    }

    /** With the tar of the system: the archive has links and permissions, and every Linux and Mac has it. */
    private static void untar(Path file, Path folder) throws IOException, InterruptedException {
        var process = new ProcessBuilder("tar", "-xzf", file.toString(), "-C", folder.toString()).redirectErrorStream(true).start();
        String said = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (process.waitFor() != 0) throw new IOException("tar could not unpack " + file + ": " + said.strip());
    }

    private static void delete(Path folder) throws IOException {
        try (var files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
        }
    }
}
