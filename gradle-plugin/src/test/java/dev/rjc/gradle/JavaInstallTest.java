package dev.rjc.gradle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** RJC's own Java, with a made-up archive from a server on this computer. */
class JavaInstallTest {
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");

    @TempDir Path home;
    private HttpServer server;
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private volatile byte[] served;

    @BeforeEach void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String range = exchange.getRequestHeaders().getFirst("Range");
            asked.add(range == null ? "all" : range);
            int from = range == null ? 0 : Integer.parseInt(range.replaceAll("\\D", ""));
            int length = served.length - from;
            exchange.sendResponseHeaders(from == 0 ? 200 : 206, length);
            try (var body = exchange.getResponseBody()) {
                body.write(served, from, length);
            }
            exchange.close();
        });
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
    }

    @AfterEach void stop() { server.stop(0); }

    private static byte[] zip(String... names) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(name.getBytes(StandardCharsets.UTF_8));
            }
        }
        return bytes.toByteArray();
    }

    private JavaInstall install(byte[] archive, String name) throws Exception {
        served = archive;
        return new JavaInstall(home, "http://127.0.0.1:" + server.getAddress().getPort() + "/" + name, archive.length,
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(archive)));
    }

    @Test void oneDownloadForSeveralAtOnce() throws Exception {
        var install = install(zip("jdk-1/bin/java.exe", "jdk-1/lib/modules"), "java-1.zip");
        assertTrue(install.java().isEmpty());
        var threads = Executors.newFixedThreadPool(3);
        try {
            var all = new ArrayList<java.util.concurrent.Future<String>>();
            for (int count = 0; count < 3; count++) all.add(threads.submit(() -> install.install(text -> {})));
            for (var one : all) assertEquals(home.resolve("java/java-1/bin/java.exe").toString(), one.get());
        } finally {
            threads.shutdown();
        }
        assertEquals(List.of("all"), asked);
        assertEquals("jdk-1/lib/modules", Files.readString(home.resolve("java/java-1/lib/modules")));
        try (var left = Files.list(home.resolve("java/downloads"))) {
            assertEquals(0, left.count());
        }
    }

    @Test void aBrokenDownloadGoesOn() throws Exception {
        byte[] archive = zip("jdk-1/bin/java.exe");
        // The first connection ends after 100 bytes of the file; the server of the other tests never ends one early.
        try (var socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            var answers = new Thread(() -> {
                try {
                    for (int time = 0; time < 2; time++) {
                        try (var connection = socket.accept()) {
                            var lines = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.US_ASCII));
                            String range = "all";
                            for (String line = lines.readLine(); !line.isEmpty(); line = lines.readLine()) if (line.startsWith("Range: ")) range = line.substring("Range: ".length());
                            asked.add(range);
                            int from = time == 0 ? 0 : 100, to = time == 0 ? 100 : archive.length;
                            var output = connection.getOutputStream();
                            output.write(("HTTP/1.1 " + (time == 0 ? "200 OK" : "206 Partial Content") + "\r\nContent-Length: " + (archive.length - from) + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                            output.write(archive, from, to - from);
                        }
                    }
                } catch (IOException failure) {
                    asked.add(failure.toString());
                }
            });
            answers.start();
            var install = new JavaInstall(home, "http://127.0.0.1:" + socket.getLocalPort() + "/java-1.zip", archive.length, install(archive, "x").sha256());
            assertTrue(Files.isRegularFile(Path.of(install.install(text -> {}))));
            answers.join();
        }
        assertEquals(List.of("all", "bytes=100-"), asked);
    }

    @Test void anotherFileIsNotInstalled() throws Exception {
        byte[] right = zip("jdk-1/bin/java.exe"), wrong = right.clone();
        var install = install(right, "java-1.zip");
        wrong[40] ^= 1;
        served = wrong;
        assertTrue(assertThrows(IOException.class, () -> install.install(text -> {})).getMessage().contains("is not the file that RJC knows"));
        assertFalse(Files.exists(install.folder()));
        var outside = install(zip("../../bad"), "java-2.zip");
        assertTrue(assertThrows(IOException.class, () -> outside.install(text -> {})).getMessage().contains("outside its folder"));
        assertFalse(Files.exists(home.resolve("bad")));
        var plain = new JavaInstall(home, "http://example.org/java-1.zip", 1, "00");
        assertTrue(assertThrows(IOException.class, () -> plain.install(text -> {})).getMessage().contains("https only"));
    }

    @Test void anArchiveOfLinuxOrMac() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(WINDOWS, "Windows has a zip");
        Path java = home.resolve("in/jdk-1/Contents/Home/bin/java");
        Files.createDirectories(java.getParent());
        Files.writeString(java, "#!/bin/sh\necho works\n");
        assertTrue(java.toFile().setExecutable(true));
        Path archive = home.resolve("in.tar.gz");
        assertEquals(0, new ProcessBuilder("tar", "-czf", archive.toString(), "-C", home.resolve("in").toString(), "jdk-1").inheritIO().start().waitFor());
        String installed = install(Files.readAllBytes(archive), "java-1.tar.gz").install(text -> {});
        assertEquals("works", new String(new ProcessBuilder(installed).start().getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip());
    }

    @Test void theTableHasAnArchiveForThisComputer() {
        var install = JavaInstall.here().orElseThrow();
        assertTrue(install.address().startsWith("https://github.com/adoptium/"));
        assertTrue(install.sha256().matches("[0-9a-f]{64}"));
        assertEquals(WINDOWS, install.address().endsWith(".zip"));
    }
}
