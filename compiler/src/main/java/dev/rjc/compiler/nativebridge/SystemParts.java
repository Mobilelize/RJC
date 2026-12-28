package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeTarget;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Libraries for a system other than the one that builds, linked by the {@code rust-lld} of every Rust. The folder
 * {@code ~/.rjc/rust/parts-<release>-<target>} has Rust's own std for the target and, in place of the system's libraries, what a
 * linker reads of them: names, and for Linux their versions ({@code tools/system_names.py}). There is no code of the system in it, and
 * nothing of an SDK: Apple's may be used on its own computers only.
 *
 * <p>A name that is not in the lists is an error of the build, not of the program that loads the library.
 */
final class SystemParts {
    /** Changes when the files that are made here do; they are made again then, without another download. */
    private static final int EDITION = 2;
    /** Set for a JAR for all systems: then a library for Linux is not linked to the newer glibc of the computer that builds. */
    static final String EVERYWHERE = "rjc.everywhere";
    private static final Map<String, String> SONAMES = Map.of("libc", "libc.so.6", "libpthread", "libpthread.so.0", "libm", "libm.so.6",
            "libdl", "libdl.so.2", "librt", "librt.so.1", "libutil", "libutil.so.1", "libgcc_s", "libgcc_s.so.1");

    private SystemParts() {}

    /** Whether the target is built with these parts: another system, unless a linker for it was named, or Linux in a JAR for all. */
    static boolean usedFor(NativeTarget target, String host) {
        if (host.isEmpty() || linker(target) != null) return false;
        boolean own = target.triple().replaceFirst("-(msvc|gnu)$", "").equals(host.replaceFirst("-(msvc|gnu|gnullvm)$", ""));
        return !own || target.triple().contains("-linux-") && Boolean.getBoolean(EVERYWHERE);
    }

    /** The linker that the user named for a target. */
    static String linker(NativeTarget target) {
        String named = System.getenv(variable(target.triple()));
        return named == null || named.isBlank() ? null : named;
    }

    static String variable(NativeTarget target) { return variable(target.triple()); }

    static String variable(String triple) { return "RJC_LINKER_" + triple.replace('-', '_').toUpperCase(java.util.Locale.ROOT); }

    static TargetParts of(NativeTarget target, String release, String sysroot, String host) {
        String triple = triple(target);
        Path parts = folder(triple, release);
        if (!done(parts, triple, release)) {
            throw new IllegalArgumentException("Rust's parts for " + triple + " are not on this computer. Download them with  rjc install-rust --target " + target.triple());
        }
        if (triple.contains("-windows-")) {
            var windows = TargetParts.windows(triple, parts, sysroot, host);
            var all = new ArrayList<>(windows.arguments());
            all.addAll(List.of("-C", "strip=debuginfo"));
            return new TargetParts(triple, all, true);
        }
        var arguments = new ArrayList<>(List.of("--sysroot", parts.toString(), "-C", "linker=" + TargetParts.linker(sysroot, host)));
        if (triple.contains("-apple-")) {
            arguments.addAll(List.of("-C", "linker-flavor=ld64.lld"));
        } else {
            arguments.addAll(List.of("-C", "linker-flavor=ld.lld", "-L", "native=" + parts.resolve("names"),
                    "-C", "link-arg=" + parts.resolve("names/nonshared.o"), "-C", "link-arg=--as-needed", "-C", "link-arg=" + parts.resolve("names/ld.so"),
                    // A name that no library has is an error here. The usual cc leaves it to the program that loads the library.
                    "-C", "link-arg=-z", "-C", "link-arg=defs", "-C", "strip=debuginfo"));
        }
        return new TargetParts(triple, arguments, true);
    }

    /** Rust's target. Windows is built without Microsoft's libraries, which are not free to pass on. */
    static String triple(NativeTarget target) { return target.triple().replace("-msvc", "-gnullvm"); }

    private static final String DONE = "parts.txt";

    private static Path folder(String triple, String release) {
        return RustInstall.home().toAbsolutePath().normalize().resolve("rust").resolve("parts-" + release + "-" + triple);
    }

    private static String made(String triple, String release) { return release + " " + triple + " " + EDITION + "\n"; }

    private static boolean done(Path folder, String triple, String release) {
        try {
            return Files.readString(folder.resolve(DONE)).equals(made(triple, release));
        } catch (IOException missing) {
            return false;
        }
    }

    /** Rust asks xcrun for Apple's SDK where a linker may need it; here the names are in its place. */
    static void environment(Map<String, String> environment, List<String> arguments) {
        int parts = arguments.indexOf("--sysroot");
        if (parts >= 0 && Files.isRegularFile(Path.of(arguments.get(parts + 1), "usr/lib/libSystem.tbd"))) environment.put("SDKROOT", arguments.get(parts + 1));
    }

    /** The downloads that a build for these targets misses. */
    static List<RustInstall> missing(List<NativeTarget> targets, String rustc, String rustcVersion, String sysroot) throws IOException {
        String host = RustToolchain.host(rustcVersion), release = RustToolchain.require(rustcVersion).release();
        var missing = new ArrayList<RustInstall>();
        for (NativeTarget target : targets) {
            if (!usedFor(target, host)) continue;
            String triple = triple(target);
            Path folder = folder(triple, release);
            if (done(folder, triple, release)) continue;
            // The folder appears only when its download is whole.
            boolean downloaded = Files.isDirectory(folder);
            String address = RustInstall.address();
            var archives = new ArrayList<RustInstall.Archive>();
            if (!downloaded) for (String component : triple.contains("-windows-") ? List.of("rust-std", "rust-mingw") : List.of("rust-std")) archives.add(archive(component, triple, release, address));
            Path linker = TargetParts.linker(sysroot, host);
            missing.add(new RustInstall(release, triple, archives, RustInstall.home(), address) {
                @Override Path folder() { return folder; }
                @Override boolean installed() { return done(folder, triple, release); }
                @Override String offer() { return downloaded ? null : super.offer(); }
                @Override void install(PrintStream out) throws IOException {
                    if (downloaded) finish(folder);
                    else super.install(out);
                }
                @Override void finish(Path staged) throws IOException {
                    if (triple.contains("-linux-")) linux(staged, triple, rustc, linker);
                    if (triple.contains("-apple-")) mac(staged, triple);
                    Files.writeString(staged.resolve(DONE), made(triple, release));
                }
            });
        }
        return missing;
    }

    /** One whose digest RJC knows, or for another release of Rust what Rust's server says of it, as rustup does. */
    private static RustInstall.Archive archive(String component, String triple, String release, String address) throws IOException {
        String known = null;
        for (String line : RustInstall.table().lines().toList()) {
            String[] parts = line.split("\t");
            if (parts[0].equals("release")) known = parts[1];
            else if (release.equals(known) && parts[0].equals(component) && parts[1].equals(triple)) return new RustInstall.Archive(component, triple, Long.parseLong(parts[2]), parts[3]);
        }
        var unknown = new RustInstall.Archive(component, triple, 0, "");
        URI from = URI.create(address + "/" + unknown.file(release));
        RustInstall.requireSafe(from);
        var asked = (HttpURLConnection) from.toURL().openConnection();
        asked.setRequestMethod("HEAD");
        asked.setRequestProperty("User-Agent", "rjc");
        asked.setConnectTimeout(30_000);
        asked.setReadTimeout(30_000);
        long bytes = asked.getResponseCode() == 200 ? asked.getContentLengthLong() : -1;
        asked.disconnect();
        if (bytes <= 0) throw new IOException("Rust has no " + from);
        var digest = (HttpURLConnection) URI.create(from + ".sha256").toURL().openConnection();
        digest.setRequestProperty("User-Agent", "rjc");
        digest.setConnectTimeout(30_000);
        digest.setReadTimeout(30_000);
        try (var text = digest.getInputStream()) {
            String said = new String(text.readNBytes(64), StandardCharsets.US_ASCII);
            if (!said.matches("[0-9a-f]{64}")) throw new IOException(from + ".sha256 is no digest");
            return new RustInstall.Archive(component, triple, bytes, said);
        }
    }

    private static List<String[]> table(String name) throws IOException {
        try (var lines = new BufferedReader(new InputStreamReader(SystemParts.class.getResourceAsStream(name), StandardCharsets.UTF_8))) {
            return lines.lines().filter(line -> !line.startsWith("#")).map(line -> line.split("\t")).toList();
        }
    }

    /** The names in libSystem of a processor, as a C program has them after an underscore. */
    static List<String> macNames(String triple) throws IOException {
        String processor = triple.substring(0, triple.indexOf('-'));
        return table("mac-names.tsv").stream().filter(row -> row[1].equals("both") || row[1].equals(processor)).map(row -> row[0]).toList();
    }

    private static void mac(Path folder, String triple) throws IOException {
        String target = (triple.startsWith("aarch64") ? "arm64" : "x86_64") + "-macos";
        var names = new ArrayList<>(macNames(triple).stream().map(name -> "'" + name + "'").toList());
        names.add("'dyld_stub_binder'");
        String text = "--- !tapi-tbd\ntbd-version: 4\ntargets: [ " + target + " ]\ninstall-name: '/usr/lib/libSystem.B.dylib'\nexports:\n  - targets: [ "
                + target + " ]\n    symbols: [ " + String.join(", ", names) + " ]\n...\n";
        Path libraries = Files.createDirectories(folder.resolve("usr/lib"));
        // On macOS these are other names of the one library.
        for (String library : List.of("System", "c", "m", "pthread", "dl")) Files.writeString(libraries.resolve("lib" + library + ".tbd"), text);
    }

    private static void linux(Path folder, String triple, String rustc, Path linker) throws IOException {
        int column = triple.startsWith("x86_64") ? 3 : 4;
        Path names = Files.createDirectories(folder.resolve("names"));
        var libraries = new TreeMap<String, List<String[]>>();
        for (String[] row : table("linux-names.tsv")) {
            if (!row[column].equals("-")) libraries.computeIfAbsent(row[0], name -> new ArrayList<>()).add(row);
        }
        for (var library : libraries.entrySet()) {
            String name = library.getKey();
            // Symbols without contents, each with the version that the system's library gives it.
            var source = new StringBuilder("#![no_std]\ncore::arch::global_asm!(r#\"\n");
            var versions = new java.util.TreeSet<String>();
            int number = 0;
            for (String[] row : library.getValue()) {
                String symbol = "s" + number++;
                source.append(switch (row[2]) { case "T" -> ".section .tbss,\"awT\",%nobits"; case "D" -> ".data"; default -> ".text"; })
                        .append("\n.globl ").append(symbol).append("\n.type ").append(symbol).append(", ")
                        .append(switch (row[2]) { case "T" -> "%tls_object"; case "D" -> "%object"; default -> "%function"; })
                        .append('\n').append(symbol).append(": .zero 8\n.size ").append(symbol).append(", 8\n.symver ").append(symbol).append(", ")
                        .append(row[1]).append("@@").append(row[column]).append('\n');
                versions.add(row[column]);
            }
            Path object = object(names, name, source.append("\"#);\n").toString(), folder, triple, rustc);
            var script = new StringBuilder();
            for (String version : versions) script.append(version).append(" { };\n");
            Path versionScript = Files.writeString(names.resolve(name + ".map"), script);
            String loaded = name.equals("ld") ? triple.startsWith("x86_64") ? "ld-linux-x86-64.so.2" : "ld-linux-aarch64.so.1" : SONAMES.get(name);
            run(List.of(linker.toString(), "-flavor", "gnu", "-shared", "-soname", loaded, "--version-script", versionScript.toString(),
                    "-o", names.resolve(name + ".so").toString(), object.toString()));
            Files.delete(object);
            Files.delete(versionScript);
        }
        object(names, "nonshared", RustSources.text("linux_nonshared"), folder, triple, rustc);
    }

    private static Path object(Path names, String name, String source, Path sysroot, String triple, String rustc) throws IOException {
        Path file = Files.writeString(names.resolve(name + ".rs"), source), object = names.resolve(name + ".o");
        run(List.of(rustc, "--edition=2021", "--crate-type=lib", "--crate-name=names", "--emit=obj", "-O", "--target", triple, "--sysroot", sysroot.toString(),
                "-C", "panic=abort", "-C", "codegen-units=1", "-o", object.toString(), file.toString()));
        Files.delete(file);
        return object;
    }

    private static void run(List<String> command) throws IOException {
        try {
            RunCommand.said(command);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", interrupted);
        }
    }

    static void install(List<RustInstall> missing, PrintStream out) throws IOException {
        for (RustInstall one : missing) {
            if (one.offer() != null) out.println("RJC downloads " + one.offer());
            one.install(out);
        }
    }
}
