package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeTarget;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Combines native JARs built from identical Java outputs on separate hosts. */
public final class NativeJarAssembler {
    private NativeJarAssembler() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: NativeJarAssembler output.jar target.jar [target.jar ...]");
            System.exit(2);
        }
        try {
            assemble(Path.of(args[0]), Arrays.stream(args).skip(1).map(Path::of).toList());
            System.out.println("Combined native JAR: " + Path.of(args[0]).toAbsolutePath());
        } catch (IOException | IllegalArgumentException failure) {
            System.err.println(failure.getMessage());
            System.exit(1);
        }
    }

    static void assemble(Path output, List<Path> inputs) throws IOException {
        if (inputs.isEmpty()) throw new IllegalArgumentException("no native JAR inputs");
        var manifest = new Manifest();
        Map<String, byte[]> javaEntries = null;
        var nativeEntries = new LinkedHashMap<String, byte[]>();
        // One system's library can have parts of others' work that another's has not.
        var licenses = new java.util.TreeMap<String, byte[]>();
        var knownNative = Arrays.stream(NativeTarget.values())
                .flatMap(target -> java.util.stream.Stream.of(target.resource(), target.advancedResource()))
                .filter(java.util.Objects::nonNull).toList();
        for (Path input : inputs) {
            try (var jar = new JarFile(input.toFile())) {
                var source = jar.getManifest();
                String format = source == null ? null : source.getMainAttributes().getValue("RJC-Format");
                if (!"scalar-1".equals(format) && !"native-2".equals(format)) {
                    throw new IllegalArgumentException("not a supported RJC native JAR: " + input);
                }
                var declaredNative = source.getEntries().keySet().stream()
                        .filter(name -> name.startsWith("META-INF/rjc/native/")).toList();
                if (declaredNative.isEmpty()) {
                    throw new IllegalArgumentException("no declared native libraries in " + input);
                }
                for (String name : declaredNative) {
                    var entry = jar.getJarEntry(name);
                    if (!knownNative.contains(name) || entry == null || entry.isDirectory()) {
                        throw new IllegalArgumentException("missing or unknown declared native library " + name + " in " + input);
                    }
                }
                var currentJava = new LinkedHashMap<String, byte[]>();
                for (var entry : jar.stream().filter(file -> !file.isDirectory()).toList()) {
                    String name = entry.getName();
                    if (name.equals(JarFile.MANIFEST_NAME)) continue;
                    byte[] bytes;
                    try (var stream = jar.getInputStream(entry)) { bytes = stream.readAllBytes(); }
                    if (name.startsWith("META-INF/licenses/")) {
                        byte[] known = licenses.putIfAbsent(name, bytes);
                        if (known == null || Arrays.equals(known, bytes)) continue;
                        if (!name.endsWith("/crates.txt")) throw new IllegalArgumentException("different texts of the license " + name + " in " + input);
                        var lines = new java.util.TreeSet<>(new String(known, StandardCharsets.UTF_8).lines().toList());
                        lines.addAll(new String(bytes, StandardCharsets.UTF_8).lines().toList());
                        licenses.put(name, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
                        continue;
                    }
                    if (!name.startsWith("META-INF/rjc/native/")) {
                        currentJava.put(name, bytes);
                        continue;
                    }
                    var attrs = source.getAttributes(name);
                    if (!knownNative.contains(name) || attrs == null
                            || !NativeJarPackager.sha256(bytes).equals(attrs.getValue("RJC-SHA-256"))) {
                        throw new IllegalArgumentException("invalid packaged native entry " + name + " in " + input);
                    }
                    byte[] previous = nativeEntries.putIfAbsent(name, bytes);
                    if (previous != null && !Arrays.equals(previous, bytes)) {
                        throw new IllegalArgumentException("different libraries for the same native target: " + name);
                    }
                    manifest.getEntries().put(name, new Attributes(attrs));
                }
                if (javaEntries == null) {
                    javaEntries = currentJava;
                    manifest.getMainAttributes().putAll(source.getMainAttributes());
                } else if (!manifest.getMainAttributes().equals(source.getMainAttributes())
                        || !javaEntries.keySet().equals(currentJava.keySet())
                        || differs(currentJava, javaEntries)) {
                    throw new IllegalArgumentException("different Java classes or build policy in " + input);
                }
            }
        }
        if (nativeEntries.isEmpty()) throw new IllegalArgumentException("no native libraries to assemble");
        Path destination = output.toAbsolutePath();
        Files.createDirectories(destination.getParent());
        Path staged = Files.createTempFile(destination.getParent(), "rjc-combined-", ".jar");
        try {
            try (var jar = new JarOutputStream(Files.newOutputStream(staged), manifest)) {
                write(jar, javaEntries);
                write(jar, licenses);
                write(jar, nativeEntries);
            }
            try {
                Files.move(staged, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(staged, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static boolean differs(Map<String, byte[]> current, Map<String, byte[]> reference) {
        return current.entrySet().stream().anyMatch(entry -> !Arrays.equals(entry.getValue(), reference.get(entry.getKey())));
    }

    private static void write(JarOutputStream jar, Map<String, byte[]> entries) throws IOException {
        for (var entry : entries.entrySet()) {
            jar.putNextEntry(new JarEntry(entry.getKey()));
            jar.write(entry.getValue());
            jar.closeEntry();
        }
    }
}
