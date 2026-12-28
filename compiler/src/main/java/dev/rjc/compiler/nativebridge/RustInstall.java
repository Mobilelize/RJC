package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeTarget;
import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.tukaani.xz.XZInputStream;

/**
 * A Rust of RJC's own, for a computer without one: Rust's archives, of which this compiler knows size and SHA-256
 * ({@code rust-archives.tsv}), unpacked into {@code ~/.rjc/rust/<release>-<host>}. Nothing outside {@code ~/.rjc} changes, and
 * nothing in the archives is run. The folder appears only when all of it is there. On Windows it is the target of
 * {@link TargetParts}, which needs nothing of Microsoft; elsewhere the system's {@code cc} links.
 */
class RustInstall {
    /** The place of the folder {@code .rjc}, and another address with the same archives, for a mirror. */
    static final String HOME = "rjc.home", ADDRESS = "rjc.rustArchives";
    private static final int TRIES = 5;

    record Archive(String component, String host, long bytes, String sha256) {
        String file(String release) { return component + "-" + release + "-" + host + ".tar.xz"; }
    }

    final String release;
    final String host;
    final List<Archive> archives;
    final Path home;
    private final String address;

    RustInstall(String release, String host, List<Archive> archives, Path home, String address) {
        this.release = release;
        this.host = host;
        this.archives = archives;
        this.home = home;
        this.address = address;
    }

    /** The install for this computer. */
    static RustInstall here() throws IOException {
        var target = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch"))
                .orElseThrow(() -> new IllegalArgumentException("RJC has no native target for this processor and system"));
        String host = target.triple().replace("-msvc", "-gnullvm");
        String release = null;
        var archives = new ArrayList<Archive>();
        for (String line : table().lines().toList()) {
            String[] parts = line.split("\t");
            if (line.startsWith("#")) continue;
            if (parts[0].equals("release")) release = parts[1];
            else if (parts[1].equals(host)) archives.add(new Archive(parts[0], parts[1], Long.parseLong(parts[2]), parts[3]));
        }
        return new RustInstall(release, host, List.copyOf(archives), home(), address());
    }

    static String address() { return System.getProperty(ADDRESS, "https://static.rust-lang.org/dist"); }

    static String table() throws IOException {
        try (var text = RustInstall.class.getResourceAsStream("rust-archives.tsv")) {
            return new String(text.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The folder of everything that RJC keeps for the user. */
    static Path home() { return Path.of(System.getProperty(HOME, System.getProperty("user.home") + "/.rjc")); }

    Path folder() { return home.resolve("rust").resolve(release + "-" + host); }

    Path rustc() { return folder().resolve("bin").resolve(host.contains("-windows-") ? "rustc.exe" : "rustc"); }

    boolean installed() { return Files.isRegularFile(rustc()); }

    /** What is made beside the unpacked files, before the folder appears. */
    void finish(Path staged) throws IOException {}

    /** What a person agrees to. */
    String offer() {
        long bytes = archives.stream().mapToLong(Archive::bytes).sum();
        return "Rust " + release + " (" + (bytes + 500_000) / 1_000_000 + " MB to download from " + address + ", five to six times that on disk) into " + folder();
    }

    /** Fetches, checks and unpacks what is missing. An interrupted download goes on where it stopped. */
    void install(PrintStream out) throws IOException {
        if (installed()) return;
        Path downloads = Files.createDirectories(home.resolve("rust").resolve("downloads"));
        var files = new ArrayList<Path>();
        for (Archive archive : archives) {
            // Named by its digest: another release never goes on with this file.
            Path file = downloads.resolve(archive.sha256());
            download(archive, file, out);
            files.add(file);
        }
        Path staged = Files.createTempDirectory(home.resolve("rust"), "staged-");
        try {
            for (int index = 0; index < files.size(); index++) {
                out.println("Unpacking " + archives.get(index).component());
                try (var input = new BufferedInputStream(new XZInputStream(new BufferedInputStream(Files.newInputStream(files.get(index)), 1 << 16)), 1 << 16)) {
                    unpack(input, staged, archives.get(index).component());
                }
            }
            finish(staged);
            try {
                Files.move(staged, folder(), StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException failure) {
                // Another run of RJC was faster.
                if (!installed()) throw failure;
            }
        } finally {
            RunCommand.delete(staged);
        }
        for (Path file : files) Files.deleteIfExists(file);
    }

    static void requireSafe(URI from) {
        if (!from.getScheme().equals("https") && !List.of("localhost", "127.0.0.1").contains(from.getHost())) {
            throw new IllegalArgumentException("RJC fetches Rust over https only, not from " + from);
        }
    }

    private void download(Archive archive, Path file, PrintStream out) throws IOException {
        URI from = URI.create(address + "/" + archive.file(release));
        requireSafe(from);
        long have = Files.exists(file) ? Files.size(file) : 0;
        int failures = 0;
        while (have < archive.bytes()) {
            long before = have;
            IOException failed = null;
            try {
                have = more(from, archive, file, have, out);
            } catch (IOException failure) {
                failed = failure;
                have = Files.exists(file) ? Files.size(file) : 0;
            }
            failures = have > before ? 0 : failures + 1;
            if (failures == TRIES) throw new IOException("could not download " + from + (failed == null ? "" : ": " + failed), failed);
        }
        String found = digest(file);
        if (have != archive.bytes() || !found.equals(archive.sha256())) {
            Files.delete(file);
            throw new IOException(from + " is not the file that RJC knows: its SHA-256 is " + found + " and not " + archive.sha256() + ". Nothing was installed");
        }
    }

    /** Reads on from byte {@code have}; the result is the size of the file then. */
    private static long more(URI from, Archive archive, Path file, long have, PrintStream out) throws IOException {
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
            try (var input = connection.getInputStream();
                    var output = Files.newOutputStream(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                            have == 0 ? StandardOpenOption.TRUNCATE_EXISTING : StandardOpenOption.APPEND)) {
                byte[] buffer = new byte[1 << 16];
                for (int count; (count = input.read(buffer)) > 0; ) {
                    if (have + count > archive.bytes()) throw new IOException("the server sent more than the " + archive.bytes() + " bytes of the file");
                    output.write(buffer, 0, count);
                    long tenth = have * 10 / archive.bytes();
                    have += count;
                    if (have * 10 / archive.bytes() != tenth) {
                        out.println(archive.component() + ": " + have * 10 / archive.bytes() * 10 + "% of " + (archive.bytes() + 500_000) / 1_000_000 + " MB");
                    }
                }
            }
            return have;
        } finally {
            connection.disconnect();
        }
    }

    private static String digest(Path file) throws IOException {
        try (var input = new DigestInputStream(Files.newInputStream(file), MessageDigest.getInstance("SHA-256"))) {
            input.transferTo(java.io.OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(input.getMessageDigest().digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * The files of a tar of Rust: {@code <name>/<component>/<path>} goes to {@code <path>}, and the licenses in {@code <name>} to
     * {@code licenses/<component>}. A path that leaves the folder, a link or a device is refused.
     */
    static void unpack(InputStream tar, Path folder, String component) throws IOException {
        byte[] header = new byte[512];
        String longName = null;
        while (tar.readNBytes(header, 0, 512) == 512 && header[0] != 0) {
            long size = number(header, 124, 12);
            String name = longName != null ? longName : text(header, 0, 100);
            // ustar keeps the front of a long path apart; GNU tar uses that place for other things.
            if (longName == null && text(header, 257, 8).equals("ustar") && header[263] == '0' && header[345] != 0) name = text(header, 345, 155) + "/" + name;
            longName = null;
            char type = (char) header[156];
            if (type == 'L' || type == 'x') {
                if (size > 1 << 16) throw new IOException("a name of " + size + " bytes in the archive");
                byte[] content = tar.readNBytes((int) size);
                String said = new String(content, StandardCharsets.UTF_8);
                longName = type == 'L' ? said.replace("\0", "") : path(said);
            } else if (type == '0' || type == 0) {
                Path to = place(name, folder, component);
                if (to == null) {
                    tar.skipNBytes(size);
                } else {
                    Files.createDirectories(to.getParent());
                    try (var output = Files.newOutputStream(to, StandardOpenOption.CREATE_NEW)) {
                        copy(tar, output, size);
                    }
                    if ((number(header, 100, 8) & 0b001_000_000) != 0) to.toFile().setExecutable(true, false);
                }
            } else if (type != '5' && type != 'g') {
                throw new IOException("the archive has an entry of type " + type + ": " + name);
            } else {
                tar.skipNBytes(size);
            }
            tar.skipNBytes((512 - size % 512) % 512);
        }
    }

    /** Where a file goes, or null for one that is not needed. */
    private static Path place(String name, Path folder, String component) throws IOException {
        String[] parts = name.split("/", 3);
        String inside;
        if (parts.length == 2 && (parts[1].startsWith("LICENSE") || parts[1].startsWith("COPYRIGHT"))) inside = "licenses/" + component + "/" + parts[1];
        else if (parts.length == 3 && !parts[2].equals("manifest.in")) inside = parts[2];
        else return null;
        Path to = folder.resolve(inside).normalize();
        if (inside.contains("\\") || inside.contains(":") || !to.startsWith(folder) || to.equals(folder)) throw new IOException("the archive has a path outside its folder: " + name);
        return to;
    }

    private static void copy(InputStream from, java.io.OutputStream to, long size) throws IOException {
        byte[] buffer = new byte[1 << 16];
        while (size > 0) {
            int count = from.read(buffer, 0, (int) Math.min(buffer.length, size));
            if (count < 0) throw new EOFException("the archive ends within a file");
            to.write(buffer, 0, count);
            size -= count;
        }
    }

    /** The path of a pax header, lines of {@code <length> <key>=<value>}. */
    private static String path(String records) {
        return records.lines().filter(line -> line.contains(" path=")).map(line -> line.substring(line.indexOf(" path=") + " path=".length())).findFirst().orElse(null);
    }

    private static String text(byte[] header, int start, int length) {
        int end = start;
        while (end < start + length && header[end] != 0) end++;
        return new String(header, start, end - start, StandardCharsets.UTF_8);
    }

    private static long number(byte[] header, int start, int length) throws IOException {
        String digits = text(header, start, length).strip();
        if (!digits.matches("[0-7]*")) throw new IOException("the archive has a number that is not octal");
        return digits.isEmpty() ? 0 : Long.parseLong(digits, 8);
    }
}
