package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeTarget;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * {@code rjc build src/main/rjc --out build/native.jar}: all Java and Rust files of the folders are native code, and JVM code calls the
 * public methods of every class. The Gradle plugin runs this command.
 */
public final class BuildCommand {
    static final String USAGE = """
            Usage: rjc build [options] --out native.jar folders or files...
              every .java and .rs file is native code; JVM code calls the public static methods of all classes
              --java-release n    the lowest Java version that runs the JAR: 8, 11, 17, 21 (default) or 22
              --jar other.jar     a JAR that the native code uses; native methods of another RJC JAR are called directly
              --target system     a system to build for, instead of this one: a name such as x86_64-unknown-linux-gnu,
                                  host or all; may be repeated
              --config rjc.toml   the policy of the native code
              --rustc path        the Rust compiler; otherwise rustup's stable one, or that of rjc install-rust
              --own-rust          that of rjc install-rust, also where rustup has one
              --install-rust      downloads it when there is no Rust, without a question
              --install-targets   downloads what Rust needs for the other systems, without a question
              --windows-parts dir build for Windows without Microsoft's linker""";

    private BuildCommand() {}

    /** The systems that a word names; none when it is unknown. */
    static List<NativeTarget> targets(String word) {
        if (word.equals("all")) return List.of(NativeTarget.values());
        if (word.equals("host")) {
            return List.of(NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch"))
                    .orElseThrow(() -> new IllegalArgumentException("RJC has no native target for this processor and system")));
        }
        return java.util.Arrays.stream(NativeTarget.values()).filter(target -> target.triple().equals(word)).toList();
    }

    static List<String> triples() { return java.util.Arrays.stream(NativeTarget.values()).map(NativeTarget::triple).toList(); }

    /** Runs the command without its first word. The result is the exit status: 2 for wrong arguments, 1 for a failed build. */
    public static int run(List<String> arguments, PrintStream out, PrintStream err) {
        var inputs = new ArrayList<Path>();
        var jars = new ArrayList<Path>();
        var targets = new ArrayList<NativeTarget>();
        String rustc = "", release = "21";
        Path output = null, config = null;
        boolean install = false, installTargets = false;
        for (int index = 0; index < arguments.size(); index++) {
            String argument = arguments.get(index);
            switch (argument) {
                case "--own-rust" -> rustc = RunCommand.OWN;
                case "--install-rust" -> install = true;
                case "--install-targets" -> installTargets = true;
                case "--out", "--java-release", "--jar", "--target", "--config", "--rustc", "--windows-parts" -> {
                    if (++index == arguments.size()) return usage(err, argument + " needs a value");
                    String value = arguments.get(index);
                    switch (argument) {
                        case "--out" -> output = Path.of(value).toAbsolutePath();
                        case "--java-release" -> release = value;
                        case "--jar" -> jars.add(Path.of(value).toAbsolutePath());
                        case "--config" -> config = Path.of(value);
                        case "--rustc" -> rustc = value;
                        case "--windows-parts" -> System.setProperty(TargetParts.PROPERTY, value);
                        default -> {
                            var named = targets(value);
                            if (named.isEmpty()) return usage(err, "unknown target " + value + ": use host, all or one of " + triples());
                            named.stream().filter(target -> !targets.contains(target)).forEach(targets::add);
                            if (value.equals("all")) System.setProperty(SystemParts.EVERYWHERE, "true");
                        }
                    }
                }
                default -> {
                    if (argument.startsWith("--")) return usage(err, "unknown option " + argument);
                    inputs.add(Path.of(argument).toAbsolutePath().normalize());
                }
            }
        }
        if (output == null || !output.toString().endsWith(".jar")) return usage(err, "--out names the JAR to write");
        if (!List.of("8", "11", "17", "21", "22").contains(release)) return usage(err, "--java-release is 8, 11, 17, 21 or 22, not " + release);
        for (Path input : inputs) if (!Files.exists(input)) return usage(err, "there is no " + input);
        for (Path jar : jars) if (!Files.isRegularFile(jar)) return usage(err, "there is no JAR " + jar);
        Path work = null;
        try {
            var roots = inputs.stream().map(input -> Files.isDirectory(input) ? input : input.getParent()).distinct().toList();
            var sources = sources(inputs);
            if (sources.isEmpty()) return usage(err, "no .java or .rs file in " + inputs);
            if (targets.isEmpty()) {
                targets.addAll(targets("host"));
            }
            var policy = config == null ? ScopeConfig.standard() : ScopeConfig.read(config);
            if (install) RunCommand.installMissing(out);
            String compiler = RunCommand.rustc(rustc);
            if (installTargets) RunCommand.installTargets(targets, compiler, out);
            work = Files.createTempDirectory("rjc-build-");
            Path module = module(sources, roots, output, work);
            int number = Integer.parseInt(release);
            boolean old = number < NativeJarPackager.FFM_RELEASE;
            // What the packager says about its folders is of no use here; what it says when it fails is in the exception.
            var system = System.out;
            System.setOut(new PrintStream(new ByteArrayOutputStream(), false, StandardCharsets.UTF_8));
            Path jar;
            try {
                jar = NativeJarPackager.build(module, work.resolve("out"), compiler, targets, "", false, sources, List.of(),
                        old ? NativeJarPackager.BOTH : NativeJarPackager.FFM, old ? number : JniBoundary.RELEASE, policy, null,
                        NativeJarPackager.Profile.NONE, new NativeJarPackager.Linked(jars, List.of(), false, roots));
            } finally {
                System.setOut(system);
            }
            Files.createDirectories(output.getParent());
            Files.move(jar, output, StandardCopyOption.REPLACE_EXISTING);
            return 0;
        } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
            err.println(failure.getMessage());
            return 1;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            return 1;
        } finally {
            if (work != null) RunCommand.delete(work);
        }
    }

    static final String SOURCES_USAGE = """
            Usage: rjc sources --out folder folders or files...
              writes the Java classes of the .rs files, as Java code sees them, for IDEs and source JARs; needs no Rust compiler""";

    /** {@code rjc sources}. A Rust file that Java cannot have is left out with a message: an IDE shows the others while it is written. */
    public static int sources(List<String> arguments, PrintStream err) {
        var inputs = new ArrayList<Path>();
        Path output = null;
        for (int index = 0; index < arguments.size(); index++) {
            if (arguments.get(index).equals("--out") && index + 1 < arguments.size()) output = Path.of(arguments.get(++index)).toAbsolutePath();
            else inputs.add(Path.of(arguments.get(index)).toAbsolutePath().normalize());
        }
        if (output == null || inputs.isEmpty() || !inputs.stream().allMatch(Files::exists)) {
            err.println(SOURCES_USAGE);
            return 2;
        }
        try {
            var sources = sources(inputs);
            var java = sources.stream().filter(source -> !RustFile.is(source)).toList();
            for (Path source : sources) {
                if (!RustFile.is(source)) continue;
                try {
                    var file = RustFile.read(source, java, inputs.stream().filter(Files::isDirectory).toList());
                    Path folder = Files.createDirectories(output.resolve(file.packageName.replace('.', '/')));
                    for (var declared : file.declarations().entrySet()) Files.writeString(folder.resolve(declared.getKey() + ".java"), declared.getValue());
                } catch (IllegalArgumentException failure) {
                    err.println(failure.getMessage());
                }
            }
            return 0;
        } catch (IOException failure) {
            err.println(failure.getMessage());
            return 1;
        }
    }

    /** The native sources in the order of their names. A Rust file that another one names as its module is a part of that one. */
    static List<Path> sources(List<Path> inputs) throws IOException {
        var found = new TreeSet<Path>();
        for (Path input : inputs) {
            try (var walk = Files.walk(input)) {
                walk.filter(Files::isRegularFile).filter(file -> file.toString().endsWith(".java") || file.toString().endsWith(".rs"))
                        .filter(file -> !List.of("package-info.java", "module-info.java").contains(file.getFileName().toString())).forEach(found::add);
            }
        }
        var parts = new TreeSet<Path>();
        for (Path file : found) {
            if (!RustFile.is(file)) continue;
            String name = file.getFileName().toString();
            // physics.rs has the modules of its folder and of the folder physics; mod.rs those of its own folder.
            Path own = file.resolveSibling(name.substring(0, name.length() - ".rs".length()));
            var modules = Pattern.compile("(?m)^\\s*(?:pub(?:\\([^)]*\\))?\\s+)?mod\\s+(\\w+)\\s*;").matcher(Files.readString(file));
            while (modules.find()) {
                for (Path folder : List.of(file.getParent(), own)) {
                    parts.add(folder.resolve(modules.group(1) + ".rs"));
                    parts.add(folder.resolve(modules.group(1)).resolve("mod.rs"));
                }
            }
        }
        found.removeAll(parts);
        return List.copyOf(found);
    }

    /**
     * An empty class to hang the library on, in the package of the classes that must be beside it: native objects, Rust files and
     * sealed interfaces. Its name comes from that of the JAR, so that two JARs of a program differ.
     */
    private static Path module(List<Path> sources, List<Path> roots, Path output, Path work) throws IOException {
        var beside = new TreeSet<String>();
        var any = new TreeSet<String>();
        for (Path source : sources) {
            boolean rust = RustFile.is(source);
            String text = Files.readString(source);
            String name = rust ? RustFile.read(source, sources.stream().filter(one -> !RustFile.is(one)).toList(), roots).packageName : NativeJarPackager.packageOf(source);
            any.add(name);
            if (rust || Pattern.compile("\\bimplements\\b[^{]*\\bNativeObject\\b|\\bsealed\\s+interface\\b").matcher(text).find()) beside.add(name);
        }
        if (beside.size() > 1) {
            throw new IllegalArgumentException("native objects, Rust files and sealed interfaces of one build are in one package, not in " + String.join(" and ", beside)
                    + ". Classes with static methods and records may be in others");
        }
        String name = beside.isEmpty() ? any.first() : beside.first(), jar = output.getFileName().toString();
        String type = "RjcNative_" + jar.substring(0, jar.length() - ".jar".length()).replaceAll("[^A-Za-z0-9_]", "_");
        return Files.writeString(work.resolve(type + ".java"), (name.isEmpty() ? "" : "package " + name + ";\n")
                + "/** Generated: the native library of this JAR. */\nfinal class " + type + " {\n  private " + type + "() {}\n}\n");
    }

    private static int usage(PrintStream err, String reason) {
        err.println(reason);
        err.println(USAGE);
        return 2;
    }
}
