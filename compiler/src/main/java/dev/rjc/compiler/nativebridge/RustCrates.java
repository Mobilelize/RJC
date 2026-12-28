package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeTarget;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The crates that a user's Rust file names in a comment at its start, in the form of the tool rust-script, so that rustc and editors take
 * the file as it is:
 *
 * <pre>
 * //! ```cargo
 * //! [dependencies]
 * //! regex = "1"
 * //! ```
 * </pre>
 *
 * or in one line, {@code // cargo-deps: regex="1", either="1"}. Cargo itself chooses the versions, downloads, checks and builds them; RJC
 * asks it which libraries came out and gives those to its own calls of rustc. The versions stay in a lock file beside the source.
 * What was built is kept in {@code crates} of RJC's folder, named by the digest of everything it was made of.
 */
final class RustCrates {
    /** The folder of cargo's downloads and settings, when it is not cargo's own choice. */
    static final String CARGO_HOME = "rjc.cargoHome";
    /** The builds that stay; the one unused for longest goes first. */
    private static final int MOST = 20;
    private static final String DONE = "done", ROOT = "rjc-crates";
    private static final Pattern LINE = Pattern.compile("//\\s*(?i:cargo-deps):(.*)"), SECTION = Pattern.compile("\\[\\s*dependencies\\s*(\\.\\s*[\\w\"'-]+\\s*)?](\\s*#.*)?");
    private static final Pattern PLACE = Pattern.compile("(^|[{,\\s])path\\s*=");
    private static final Pattern LICENSE = Pattern.compile("(?i)(licen[sc]e|copying|copyright|notice|unlicense).*");

    /**
     * What rustc needs to use the crates. externs: --extern for each crate that the file names; search: where these find theirs, which
     * the library that calls the file needs too. folder has the licenses, or is null without crates.
     */
    record Built(List<String> externs, List<String> search, Path folder) {
        static final Built NONE = new Built(List.of(), List.of(), null);

        List<String> all() {
            var all = new ArrayList<>(externs);
            all.addAll(search);
            return all;
        }
    }

    private RustCrates() {}

    /** The dependency tables of the file, or an empty text. */
    static String named(Path path, String text) {
        var lines = text.lines().toList();
        int first = !lines.isEmpty() && lines.getFirst().startsWith("#!") && !lines.getFirst().startsWith("#![") ? 1 : 0;
        while (first < lines.size() && lines.get(first).isBlank()) first++;
        if (first == lines.size()) return "";
        var line = LINE.matcher(lines.get(first).strip());
        if (line.matches()) {
            return "[dependencies]\n" + parts(line.group(1)).stream().map(part -> part.contains("=") ? part : part + " = \"*\"").collect(Collectors.joining("\n")) + "\n";
        }
        var found = new StringBuilder();
        boolean inside = false;
        for (int index = first; index < lines.size() && lines.get(index).startsWith("//!"); index++) {
            String said = lines.get(index).substring(3).strip();
            if (!inside) {
                inside = said.equals("```cargo");
                continue;
            }
            if (said.equals("```")) return found.toString();
            if (said.startsWith("[") && !SECTION.matcher(said).matches()) {
                throw new UnsupportedJava(path + ":" + (index + 1) + ": RJC reads only [dependencies] here, not " + said);
            }
            if (PLACE.matcher(said).find()) throw new UnsupportedJava(path + ":" + (index + 1) + ": a crate of a folder is not supported; put its files beside this one and use mod");
            found.append(said).append('\n');
        }
        if (inside) throw new UnsupportedJava(path + ": the block ```cargo has no end ```");
        return "";
    }

    /** The parts between the commas that are in no text, list or table. */
    private static List<String> parts(String line) {
        var parts = new ArrayList<String>();
        var part = new StringBuilder();
        int depth = 0;
        boolean quoted = false;
        for (char c : (line + ",").toCharArray()) {
            if (c == '"') quoted = !quoted;
            else if (!quoted && (c == '{' || c == '[')) depth++;
            else if (!quoted && (c == '}' || c == ']')) depth--;
            if (c == ',' && !quoted && depth == 0) {
                if (!part.toString().isBlank()) parts.add(part.toString().strip());
                part.setLength(0);
            } else {
                part.append(c);
            }
        }
        return parts;
    }

    /** The file with the versions, beside the source: {@code words.lock} for {@code words.rs}. */
    static Path lock(Path source) {
        String name = source.getFileName().toString();
        return source.toAbsolutePath().normalize().resolveSibling(name.substring(0, name.length() - 3) + ".lock");
    }

    /**
     * Builds the crates of a file, or finds what an earlier build made of the same. cpu is empty or a processor level for rustc. host is
     * the target of rustc itself.
     */
    static Built of(Path source, String rustc, String rustcVersion, TargetParts building, String cpu) throws IOException, InterruptedException {
        String named = named(source, Files.readString(source));
        if (named.isEmpty()) return Built.NONE;
        // Build scripts and macros run on this computer. Without Microsoft's linker they need the same arguments as the program, and cargo
        // gives both the same only when no target is named. Then the higher level would be theirs too, which this processor may not have.
        boolean oneForBoth = building.minGW() && building.triple().equals(RustToolchain.host(rustcVersion));
        if (oneForBoth) cpu = "";
        Path home = Files.createDirectories(RustInstall.home().resolve("crates").toAbsolutePath().normalize());
        String manifest = "[package]\nname = \"" + ROOT + "\"\nversion = \"0.0.0\"\nedition = \"2021\"\n\n[lib]\npath = \"lib.rs\"\n\n[workspace]\n\n" + named;
        var options = new ArrayList<>(building.arguments());
        if (!cpu.isEmpty()) options.addAll(List.of("-C", "target-cpu=" + cpu));
        var names = PlaceNames.ofRust(rustc, rustcVersion, building);
        String made = "names left out\n" + rustcVersion + "\n" + building.triple() + "\n" + String.join("\n", options) + "\n" + manifest + "\n";
        Path lock = lock(source);
        String versions = Files.isRegularFile(lock) ? Files.readString(lock).replace("\r\n", "\n") : "";
        Path folder = home.resolve(key(made, versions));
        if (!Files.isRegularFile(folder.resolve(DONE))) {
            Path cargo = Path.of(rustc).resolveSibling(rustc.endsWith(".exe") ? "cargo.exe" : "cargo");
            if (!Files.isRegularFile(cargo)) {
                throw new IllegalStateException(source + " names crates, and this Rust has no cargo beside " + rustc + ". rustup has one, and so has: rjc install-rust");
            }
            Path staged = Files.createTempDirectory(home, "staged-");
            Object metadata;
            try {
                write(staged, manifest, versions);
                var asked = List.of(cargo.toString(), "metadata", "--format-version=1", "--filter-platform=" + building.triple(), "--manifest-path", staged.resolve("Cargo.toml").toString());
                metadata = Json.read(run(source, asked, staged, rustc, List.of()));
                String chosen = Files.readString(staged.resolve("Cargo.lock")).replace("\r\n", "\n");
                if (!chosen.equals(versions)) Files.writeString(lock, chosen);
                versions = chosen;
            } finally {
                RunCommand.delete(staged);
            }
            folder = home.resolve(key(made, versions));
            if (!Files.isRegularFile(folder.resolve(DONE))) {
                write(Files.createDirectories(folder), manifest, versions);
                build(source, cargo, rustc, folder, metadata, oneForBoth ? "" : building.triple(), options, names);
            }
        }
        Files.setLastModifiedTime(folder.resolve(DONE), FileTime.from(Instant.now()));
        forget(home, folder);
        var externs = new ArrayList<String>();
        var search = new ArrayList<String>();
        for (String line : Files.readAllLines(folder.resolve(DONE))) {
            var to = line.startsWith("--extern\t") ? externs : search;
            to.addAll(List.of(line.split("\t", 2)));
        }
        return new Built(externs, search, folder);
    }

    private static String key(String made, String versions) {
        return NativeJarPackager.sha256((made + versions).getBytes(StandardCharsets.UTF_8));
    }

    private static void write(Path folder, String manifest, String versions) throws IOException {
        Files.writeString(folder.resolve("Cargo.toml"), manifest);
        Files.writeString(folder.resolve("lib.rs"), "");
        if (!versions.isEmpty()) Files.writeString(folder.resolve("Cargo.lock"), versions);
    }

    private static void build(Path source, Path cargo, String rustc, Path folder, Object metadata, String triple, List<String> options, List<String> names) throws IOException, InterruptedException {
        System.err.println("RJC builds the crates of " + source.getFileName() + (options.contains("target-cpu=" + NativeTarget.ADVANCED_LEVEL) ? " for newer processors too" : ", once for these versions"));
        Path target = folder.resolve("target");
        var command = new ArrayList<>(List.of(cargo.toString(), "build", "--release", "--locked", "--message-format=json-render-diagnostics",
                "--manifest-path", folder.resolve("Cargo.toml").toString(), "--target-dir", target.toString()));
        if (!triple.isEmpty()) command.addAll(List.of("--target", triple));
        // Places in panic messages: not the folders of whoever builds.
        var flags = new ArrayList<>(options);
        flags.addAll(names);
        flags.addAll(List.of("--remap-path-prefix", folder + "=/crates"));
        // The folders that hold the crates' own: one for a registry, so few.
        var places = new java.util.TreeSet<String>();
        for (Object crate : Json.list(metadata, "packages")) {
            Path place = Path.of(String.valueOf(Json.at(crate, "manifest_path"))).getParent().getParent();
            if (!Json.at(crate, "id").equals(Json.at(metadata, "resolve", "root")) && place != null) places.add(place.toString());
        }
        for (String place : places) flags.addAll(List.of("--remap-path-prefix", place + "=/crates"));
        var libraries = new HashMap<String, LinkedHashSet<String>>();
        var search = new LinkedHashSet<String>();
        for (String line : run(source, command, folder, rustc, flags).lines().toList()) {
            if (!line.startsWith("{")) continue;
            Object message = Json.read(line);
            String reason = String.valueOf(Json.at(message, "reason")), of = String.valueOf(Json.at(message, "package_id"));
            if (reason.equals("build-script-executed")) {
                for (Object path : Json.list(message, "linked_paths")) search.add(String.valueOf(path));
            } else if (reason.equals("compiler-artifact")) {
                boolean macro = Json.list(message, "target", "kind").contains("proc-macro");
                for (Object file : Json.list(message, "filenames")) {
                    String name = String.valueOf(file);
                    boolean wanted = macro ? name.endsWith(".dll") || name.endsWith(".so") || name.endsWith(".dylib")
                            : name.endsWith(".rlib") && (triple.isEmpty() || Path.of(name).startsWith(target.resolve(triple)));
                    if (wanted || name.endsWith(".rlib")) search.add("dependency=" + Path.of(name).getParent());
                    if (wanted) libraries.computeIfAbsent(of, id -> new LinkedHashSet<>()).add(name);
                }
            }
        }
        var lines = new ArrayList<String>();
        Object root = Json.at(metadata, "resolve", "root");
        for (Object node : Json.list(metadata, "resolve", "nodes")) {
            if (!root.equals(Json.at(node, "id"))) continue;
            for (Object dependency : Json.list(node, "deps")) {
                var made = libraries.getOrDefault(String.valueOf(Json.at(dependency, "pkg")), new LinkedHashSet<>());
                String name = String.valueOf(Json.at(dependency, "name"));
                if (made.size() != 1) {
                    throw new IllegalStateException(source + ": cargo built " + (made.isEmpty() ? "no library" : "several libraries") + " for the crate " + name);
                }
                lines.add("--extern\t" + name + "=" + made.getFirst());
            }
        }
        for (String path : search) lines.add("-L\t" + path);
        prune(target);
        licenses(folder, metadata, root);
        Path staged = Files.write(folder.resolve(DONE + ".new"), lines);
        Files.move(staged, folder.resolve(DONE), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** Deletes what only cargo needs for a later build: a kept build is read by rustc alone. What build scripts wrote stays, libraries of C may be there. */
    private static void prune(Path target) throws IOException {
        try (var files = Files.walk(target)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String name = file.getFileName().toString();
                boolean library = file.getParent().endsWith("deps") && (name.endsWith(".rlib") || name.endsWith(".dll") || name.endsWith(".so") || name.endsWith(".dylib"));
                boolean written = false;
                for (Path part : target.relativize(file)) written |= part.toString().equals("out");
                if (!library && !written) Files.deleteIfExists(file);
            }
        }
    }

    /** The licenses of all crates, for the JAR that has their code: a list, and the texts that the crates bring. */
    private static void licenses(Path folder, Object metadata, Object root) throws IOException {
        var list = new java.util.TreeSet<String>();
        for (Object crate : Json.list(metadata, "packages")) {
            if (root.equals(Json.at(crate, "id"))) continue;
            String name = Json.at(crate, "name") + "-" + Json.at(crate, "version");
            Object license = Json.at(crate, "license"), from = Json.at(crate, "repository");
            list.add(name + "\t" + (license == null ? "no license named" : license) + "\t" + (from == null ? "" : from));
            Path to = folder.resolve("licenses").resolve(name);
            try (var files = Files.list(Path.of(String.valueOf(Json.at(crate, "manifest_path"))).getParent())) {
                for (Path file : files.filter(Files::isRegularFile).filter(file -> LICENSE.matcher(file.getFileName().toString()).matches()).toList()) {
                    Files.createDirectories(to);
                    Files.write(to.resolve(file.getFileName().toString()), Files.readAllBytes(file));
                }
            }
        }
        Files.createDirectories(folder.resolve("licenses"));
        Files.write(folder.resolve("licenses").resolve("crates.txt"), list);
    }

    /** Copies the licenses into the classes of a JAR. */
    static void license(Built built, Path classes) throws IOException {
        if (built.folder() == null) return;
        Path from = built.folder().resolve("licenses"), to = classes.resolve("META-INF").resolve("licenses").resolve("crates");
        try (var files = Files.walk(from)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Path place = to.resolve(from.relativize(file).toString());
                Files.createDirectories(place.getParent());
                if (!file.getFileName().toString().equals("crates.txt") || !Files.exists(place)) {
                    Files.write(place, Files.readAllBytes(file));
                    continue;
                }
                var both = new java.util.TreeSet<>(Files.readAllLines(place));
                both.addAll(Files.readAllLines(file));
                Files.write(place, both);
            }
        }
    }

    private static Path cargoHome() {
        String named = System.getProperty(CARGO_HOME, "");
        if (named.isEmpty() && System.getenv("CARGO_HOME") != null) named = System.getenv("CARGO_HOME");
        return named.isEmpty() ? Path.of(System.getProperty("user.home"), ".cargo") : Path.of(named).toAbsolutePath().normalize();
    }

    /** What cargo prints to its output. What it says to a person is the message when it fails. */
    private static String run(Path source, List<String> command, Path folder, String rustc, List<String> flags) throws IOException, InterruptedException {
        Path said = Files.createTempFile(folder, "cargo-", ".log");
        try {
            var builder = new ProcessBuilder(command).directory(folder.toFile()).redirectError(said.toFile());
            Map<String, String> environment = builder.environment();
            environment.put("RUSTC", rustc);
            environment.put("CARGO_HOME", cargoHome().toString());
            environment.put("CARGO_TERM_COLOR", "never");
            environment.remove("RUSTFLAGS");
            environment.put("CARGO_ENCODED_RUSTFLAGS", String.join("\u001f", flags));
            SystemParts.environment(environment, flags);
            var process = builder.start();
            process.getOutputStream().close();
            String printed = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (process.waitFor() != 0) {
                throw new IllegalStateException("cargo could not " + command.get(1).replace("metadata", "resolve") + " the crates of " + source + ":\n" + Files.readString(said).strip());
            }
            return printed;
        } finally {
            Files.deleteIfExists(said);
        }
    }

    /** Deletes the builds unused for longest. */
    private static void forget(Path home, Path used) throws IOException {
        record Aged(Path path, FileTime time) {}
        var aged = new ArrayList<Aged>();
        try (var all = Files.list(home)) {
            for (Path path : all.toList()) {
                Path done = path.resolve(DONE);
                if (Files.isRegularFile(done)) aged.add(new Aged(path, Files.getLastModifiedTime(done)));
            }
        }
        aged.stream().sorted(Comparator.comparing(Aged::time).reversed()).skip(MOST).filter(old -> !old.path().equals(used)).forEach(old -> RunCommand.delete(old.path()));
    }
}
