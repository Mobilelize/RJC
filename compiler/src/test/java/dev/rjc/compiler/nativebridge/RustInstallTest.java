package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import dev.rjc.runtime.bridge.NativeTarget;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZOutputStream;

/** The Rust of RJC's own, from a server in this test: what is unpacked, and that nothing is installed when anything is wrong. */
class RustInstallTest {
    private static final String HOST = "x86_64-pc-windows-gnullvm";

    @TempDir Path home;
    private HttpServer server;
    private final Map<String, byte[]> served = new ConcurrentHashMap<>();
    private final List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());
    /** The most bytes of one answer: the connection breaks after them. */
    private volatile int most = Integer.MAX_VALUE;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", exchange -> {
            byte[] all = served.get(exchange.getRequestURI().getPath().substring(1));
            String range = exchange.getRequestHeaders().getFirst("Range");
            asked.add(String.valueOf(range));
            if (all == null) {
                exchange.sendResponseHeaders(404, -1);
            } else {
                int from = range == null ? 0 : Integer.parseInt(range.replaceAll("bytes=(\\d+)-", "$1"));
                exchange.sendResponseHeaders(range == null ? 200 : 206, all.length - from);
                exchange.getResponseBody().write(all, from, Math.min(most, all.length - from));
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() { server.stop(0); }

    private static byte[] entry(String name, char type, String mode, byte[] content) {
        byte[] header = new byte[512];
        put(header, 0, name);
        put(header, 100, mode);
        put(header, 124, String.format("%011o", content.length));
        header[156] = (byte) type;
        put(header, 257, "ustar\00000");
        var all = new ByteArrayOutputStream();
        all.writeBytes(header);
        all.writeBytes(content);
        all.writeBytes(new byte[(512 - content.length % 512) % 512]);
        return all.toByteArray();
    }

    private static void put(byte[] header, int at, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(bytes, 0, header, at, bytes.length);
    }

    private static byte[] file(String name, String content) { return entry(name, '0', "0000644", content.getBytes(StandardCharsets.UTF_8)); }

    private RustInstall.Archive serve(String component, byte[]... entries) throws IOException {
        var packed = new ByteArrayOutputStream();
        try (var output = new XZOutputStream(packed, new LZMA2Options(0))) {
            for (byte[] entry : entries) output.write(entry);
            output.write(new byte[1024]);
        }
        var archive = new RustInstall.Archive(component, HOST, packed.size(), NativeJarPackager.sha256(packed.toByteArray()));
        served.put(archive.file("9.9.9"), packed.toByteArray());
        return archive;
    }

    private RustInstall install(RustInstall.Archive... archives) {
        return new RustInstall("9.9.9", HOST, List.of(archives), home, "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static final PrintStream SILENT = new PrintStream(java.io.OutputStream.nullOutputStream());

    private List<String> files() throws IOException {
        try (var walk = Files.walk(home)) {
            return walk.filter(Files::isRegularFile).map(path -> home.relativize(path).toString().replace('\\', '/')).sorted().toList();
        }
    }

    @Test
    void theArchivesBecomeOneFolderAlsoOverABrokenConnection() throws Exception {
        String deep = "a".repeat(60) + "/" + "b".repeat(60) + ".rlib";
        String large = new java.util.Random(1).ints(60_000, 'a', 'z').mapToObj(Character::toString).collect(Collectors.joining());
        var compiler = serve("rustc", entry("rustc-9.9.9/", '5', "0000755", new byte[0]), file("rustc-9.9.9/LICENSE-MIT", "mit"),
                file("rustc-9.9.9/install.sh", "not needed"), file("rustc-9.9.9/rustc/manifest.in", "not needed"),
                entry("rustc-9.9.9/rustc/bin/rustc.exe", '0', "0000755", "compiler".getBytes()), file("rustc-9.9.9/rustc/lib/large", large));
        var std = serve("rust-std", entry("././@LongLink", 'L', "0000644", ("std/std/lib/" + deep + "\0").getBytes()), file("std/std/lib/short", "long name"),
                entry("PaxHeaders", 'x', "0000644", "30 path=std/std/lib/by-pax.txt\n".getBytes()), file("other", "pax"));
        most = 20_000;
        var install = install(compiler, std);
        assertFalse(install.installed());
        install.install(SILENT);
        assertTrue(install.installed());
        String folder = "rust/9.9.9-" + HOST + "/";
        assertEquals(List.of(folder + "bin/rustc.exe", folder + "lib/" + deep, folder + "lib/by-pax.txt", folder + "lib/large",
                folder + "licenses/rustc/LICENSE-MIT"), files());
        assertEquals(large, Files.readString(install.folder().resolve("lib/large")));
        assertTrue(asked.contains("bytes=20000-") && asked.size() >= 3, asked.toString());
        int requests = asked.size();
        install.install(SILENT);
        assertEquals(requests, asked.size(), "what is there is not fetched again");
    }

    @Test
    void anotherFileThanTheKnownOneIsRefused() throws Exception {
        var archive = serve("rustc", file("rustc-9.9.9/rustc/bin/rustc.exe", "compiler"));
        served.compute(archive.file("9.9.9"), (name, bytes) -> {
            byte[] changed = bytes.clone();
            changed[changed.length / 2] ^= 1;
            return changed;
        });
        var failure = assertThrows(IOException.class, () -> install(archive).install(SILENT));
        assertTrue(failure.getMessage().contains("is not the file that RJC knows") && failure.getMessage().endsWith("Nothing was installed"), failure.getMessage());
        assertEquals(List.of(), files());
    }

    @Test
    void aMissingFileAndALongerOneAreRefused() throws Exception {
        var archive = serve("rustc", file("rustc-9.9.9/rustc/bin/rustc.exe", "compiler"));
        String name = archive.file("9.9.9");
        served.put(name, Arrays.copyOf(served.get(name), served.get(name).length + 1));
        assertTrue(assertThrows(IOException.class, () -> install(archive).install(SILENT)).getMessage().contains("sent more than"));
        served.clear();
        assertTrue(assertThrows(IOException.class, () -> install(archive).install(SILENT)).getMessage().contains("answered 404"));
        assertFalse(install(archive).installed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"r/rustc/../../../../outside", "r/rustc//absolute", "r/rustc/C:/absolute", "r/rustc/..\\..\\outside", "r/rustc/a/../.."})
    void aPathOutsideTheFolderIsRefused(String path) throws Exception {
        var archive = serve("rustc", file("r/rustc/bin/rustc.exe", "compiler"), file(path, "outside"));
        assertTrue(assertThrows(IOException.class, () -> install(archive).install(SILENT)).getMessage().contains("path outside its folder"));
        assertEquals(List.of("rust/downloads/" + archive.sha256()), files());
    }

    @Test
    void aLinkIsRefused() throws Exception {
        var archive = serve("rustc", file("r/rustc/bin/rustc.exe", "compiler"), entry("r/rustc/bin/link", '2', "0000777", new byte[0]));
        assertTrue(assertThrows(IOException.class, () -> install(archive).install(SILENT)).getMessage().contains("entry of type 2"));
        assertFalse(install(archive).installed());
    }

    @Test
    void onlyHttpsLeavesTheComputer() {
        var install = new RustInstall("9.9.9", HOST, List.of(new RustInstall.Archive("rustc", HOST, 1, "")), home, "http://example.org");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> install.install(SILENT)).getMessage().contains("https only"));
    }

    /** The table has every target that RJC packages, and the release of definitions/toolchain.json. */
    @Test
    void theTableIsThatOfTheVerifiedRelease() throws Exception {
        String definition = Files.readString(Path.of(System.getProperty("rjc.projectRoot"), "definitions", "toolchain.json"));
        String table = RustInstall.table();
        String release = table.lines().filter(line -> line.startsWith("release\t")).findFirst().orElseThrow().split("\t")[1];
        assertTrue(definition.contains("\"release\": \"" + release + "\",\n") || definition.contains("\"release\": \"" + release + "\",\r\n"), release);
        for (NativeTarget target : NativeTarget.values()) {
            String host = target.triple().replace("-msvc", "-gnullvm");
            assertEquals(host.contains("-windows-") ? List.of("rustc", "rust-std", "cargo", "rust-mingw") : List.of("rustc", "rust-std", "cargo"),
                    table.lines().map(line -> line.split("\t")).filter(line -> line.length == 4 && line[1].equals(host) && line[3].matches("[0-9a-f]{64}"))
                            .map(line -> line[0]).toList(), host);
        }
    }

    /** Without a Rust and without a person to ask, rjc run says what to do and installs nothing. */
    @Test
    void withoutATerminalNothingIsFetched() throws Exception {
        Path solo = Files.writeString(home.resolve("solo.rs"), "fn main() {}\n");
        for (var arguments : List.of(List.of("run", solo.toString()), List.of("run", "--own-rust", solo.toString()), List.of("install-rust"))) {
            var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Drjc.home=" + home,
                    "-Drjc.rustArchives=http://127.0.0.1:" + server.getAddress().getPort(), "-cp", System.getProperty("java.class.path"), "dev.rjc.compiler.Rjc"));
            command.addAll(arguments);
            var builder = new ProcessBuilder(command).redirectErrorStream(true);
            // No rustup is found there.
            builder.environment().keySet().removeIf(name -> name.equalsIgnoreCase("PATH"));
            builder.environment().put("PATH", home.toString());
            var process = builder.start();
            process.getOutputStream().close();
            String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(1, process.waitFor(), text);
            assertTrue(text.contains("rjc install-rust"), text);
        }
        assertEquals(List.of("solo.rs"), files());
        assertEquals(List.of(), asked);
    }
}
