package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeTarget;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * {@code rjc run App.java physics.rs}: builds the native JAR of the named files in a temporary folder and runs it. Rust files
 * are native code, Java files run on the JVM unless {@code --native} stands before them. One Rust file with a main and no Java
 * file is a program of its own.
 */
public final class RunCommand {
    static final String USAGE = """
            Usage: rjc run [options] files... [-- arguments of the program]
              App.java            runs on the JVM; the one with a main method is the program
              physics.rs          Rust: Java calls its public functions as Physics.name(...)
              --native Fast.java  a Java class that RJC compiles to native code; of several, JVM code calls the first
              physics.jar         a JAR that the program uses; native code calls the native methods of another RJC JAR directly
              --main demo.App     the class to run, when several have a main method
              --rustc path        the Rust compiler; otherwise rustup's stable one, or that of rjc install-rust
              --own-rust          that of rjc install-rust, also where rustup has one
              --fresh             builds again, also when nothing changed since the last run
              --windows-parts dir build for Windows without Microsoft's linker (docs/RUST-FILES-PLAN.md)
            One Rust file alone runs its own fn main.
            A Rust file may name crates of crates.io in its first line: // cargo-deps: regex="1"
            rjc install-rust [--yes]  fetches a Rust for RJC alone, for a computer without one
            rjc install-rust --target all  fetches what Rust needs to build for the other systems, or for a named one""";

    /** In the place of a path: the Rust of {@link RustInstall}. */
    static final String OWN = "--own-rust";

    private RunCommand() {}

    /** {@code rjc install-rust}: asks, unless {@code --yes} says that somebody was asked. */
    public static int installRust(List<String> arguments, PrintStream out, PrintStream err) {
        if (arguments.size() == 2 && arguments.getFirst().equals("--target")) {
            try {
                var targets = BuildCommand.targets(arguments.getLast());
                if (targets.isEmpty()) return usage(err, "unknown target " + arguments.getLast() + ": use all or one of " + BuildCommand.triples());
                installTargets(targets, rustc(""), out);
                out.println("The parts for " + targets.stream().map(NativeTarget::triple).toList() + " are there");
                return 0;
            } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
                err.println(failure.getMessage());
                return 1;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return 1;
            }
        }
        if (!arguments.isEmpty() && !arguments.equals(List.of("--yes"))) return usage(err, "rjc install-rust takes only --yes or --target system");
        try {
            var install = RustInstall.here();
            if (install.installed()) {
                out.println("Rust " + install.release + " is there already: " + install.folder());
                return 0;
            }
            if (arguments.isEmpty() && !agreed(install, out)) {
                err.println("Nothing was installed. To agree without a question: rjc install-rust --yes");
                return 1;
            }
            install.install(out);
            out.println("Installed: " + install.folder() + ". To remove it, delete that folder");
            return 0;
        } catch (IOException | IllegalArgumentException failure) {
            err.println(failure.getMessage());
            return 1;
        }
    }

    /** Asks the person at the terminal; without one the answer is no. */
    private static boolean agreed(RustInstall install, PrintStream out) {
        var console = System.console();
        if (console == null || !console.isTerminal()) return false;
        out.println("RJC would install " + install.offer() + ".");
        String answer = console.readLine("Download it now? [y/N] ");
        return answer != null && List.of("y", "yes").contains(answer.strip().toLowerCase(java.util.Locale.ROOT));
    }

    /** Runs the command without its first word. The result is the exit status: 2 for wrong arguments, 1 for a failed build, else the program's. */
    public static int run(List<String> arguments, PrintStream out, PrintStream err) {
        var jvm = new ArrayList<Path>();
        var natives = new ArrayList<Path>();
        var jars = new ArrayList<Path>();
        var program = new ArrayList<String>();
        String main = "", rustc = "";
        boolean fresh = false;
        for (int index = 0; index < arguments.size(); index++) {
            String argument = arguments.get(index);
            if (argument.equals("--")) {
                program.addAll(arguments.subList(index + 1, arguments.size()));
                break;
            }
            if (argument.equals("--own-rust")) {
                rustc = OWN;
            } else if (argument.equals("--fresh")) {
                fresh = true;
            } else if (List.of("--native", "--main", "--rustc", "--windows-parts").contains(argument)) {
                if (++index == arguments.size()) return usage(err, argument + " needs a value");
                String value = arguments.get(index);
                if (argument.equals("--main")) main = value;
                else if (argument.equals("--rustc")) rustc = value;
                else if (argument.equals("--windows-parts")) System.setProperty(TargetParts.PROPERTY, value);
                else natives.add(Path.of(value));
            } else if (argument.endsWith(".rs")) {
                natives.add(Path.of(argument));
            } else if (argument.endsWith(".java")) {
                jvm.add(Path.of(argument));
            } else if (argument.endsWith(".jar")) {
                jars.add(Path.of(argument).toAbsolutePath());
            } else {
                return usage(err, argument + " is no .java, .rs or .jar file. Arguments of the program stand after --");
            }
        }
        for (var files : List.of(jvm, natives, jars)) {
            for (Path file : files) if (!Files.isRegularFile(file)) return usage(err, "there is no file " + file);
        }
        if (natives.isEmpty()) return usage(err, jvm.isEmpty() ? "no files" : "no native code: name a .rs file, or put --native before a .java file");
        // The JVM calls the first native source and the Rust files, so a Java class goes before those.
        natives.sort(Comparator.comparing(RustFile::is));
        Path work = null;
        try {
            work = Files.createTempDirectory("rjc-run-");
            List<String> command;
            if (jvm.isEmpty() && natives.size() == 1 && RustFile.is(natives.getFirst())) {
                command = new ArrayList<>(List.of(program(natives.getFirst(), rustc(rustc), work, fresh).toString()));
            } else {
                if (main.isEmpty()) main = mainClass(jvm);
                Path jar = build(natives, jvm, jars, main, rustc(rustc), work, fresh);
                command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                        "--enable-native-access=ALL-UNNAMED"));
                if (jars.isEmpty()) {
                    command.addAll(List.of("-jar", jar.toString()));
                } else {
                    var path = new StringBuilder(jar.toString());
                    for (Path other : jars) path.append(java.io.File.pathSeparator).append(other);
                    command.addAll(List.of("-cp", path.toString(), main));
                }
            }
            command.addAll(program);
            return new ProcessBuilder(command).inheritIO().start().waitFor();
        } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
            err.println(failure.getMessage());
            return 1;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            return 1;
        } finally {
            if (work != null) delete(work);
        }
    }

    private static Path build(List<Path> natives, List<Path> jvm, List<Path> jars, String main, String rustc, Path work, boolean fresh) throws IOException, InterruptedException {
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch"))
                .orElseThrow(() -> new IllegalArgumentException("RJC has no native target for this processor and system"));
        var sources = new ArrayList<>(natives);
        sources.addAll(jvm);
        sources.addAll(jars);
        sources.addAll(RustKernelEmitter.packagePolicies(natives));
        // The order of the files is part of the key: the first native one is the class that JVM code calls.
        var kept = KeptPrograms.of(RustInstall.home(), sources, List.of("jar", Integer.toString(natives.size()), main, rustc, said(List.of(rustc, "-Vv")),
                System.getProperty(TargetParts.PROPERTY, "")), "program.jar");
        Path before = fresh ? null : kept.find();
        if (before != null) return before;
        // What the packager says about its folders is of no use here; what it says when it fails is in the exception.
        var system = System.out;
        System.setOut(new PrintStream(new ByteArrayOutputStream(), false, StandardCharsets.UTF_8));
        try {
            Path jar = NativeJarPackager.build(natives.getFirst(), work, rustc, List.of(host), main, false,
                    natives.subList(1, natives.size()), jvm, NativeJarPackager.FFM, JniBoundary.RELEASE, ScopeConfig.standard(), null, NativeJarPackager.Profile.NONE, jars);
            var inputs = new ArrayList<Path>();
            for (Path file : natives) {
                if (!RustFile.is(file)) continue;
                var building = building(rustc, host);
                var crates = RustCrates.of(file, rustc, said(List.of(rustc, "-Vv")), building, "");
                var read = RustCrate.read(rustc, file, work, RustCrate.reading(building, crates));
                if (crates.folder() != null) inputs.add(RustCrates.lock(file));
                // env!("X") puts a variable of this moment into the program.
                if (!read.variables().isEmpty()) return jar;
                inputs.addAll(read.files());
            }
            return kept.keep(jar, inputs);
        } finally {
            System.setOut(system);
        }
    }

    /** One Rust file as a program, built as cargo builds a release. */
    private static Path program(Path source, String compiler, Path work, boolean fresh) throws IOException, InterruptedException {
        if (!Pattern.compile("\\bfn\\s+main\\s*\\(").matcher(Files.readString(source)).find()) {
            throw new IllegalArgumentException(source + " has no fn main to run. To call its functions, name a Java file too");
        }
        String name = System.getProperty("os.name").startsWith("Windows") ? "program.exe" : "program", version = said(List.of(compiler, "-Vv"));
        var kept = KeptPrograms.of(RustInstall.home(), List.of(source), List.of("program", compiler, version, System.getProperty(TargetParts.PROPERTY, "")), name);
        Path before = fresh ? null : kept.find();
        if (before != null) return before;
        Path program = work.resolve(name), read = work.resolve("program.d");
        var command = new ArrayList<>(List.of(compiler, "--edition=2021", "-O", "--emit=link=" + program + ",dep-info=" + read, source.toString()));
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch"));
        var crates = RustCrates.Built.NONE;
        if (host.isPresent()) {
            var building = building(compiler, host.get());
            crates = RustCrates.of(source, compiler, version, building, "");
            if (building.used() || crates.folder() != null) command.addAll(List.of("--target", building.triple()));
            command.addAll(building.arguments());
            command.addAll(crates.all());
            command.addAll(PlaceNames.ofRust(compiler, version, building));
        }
        command.addAll(PlaceNames.without(source.toAbsolutePath().normalize().getParent()));
        command.set(command.indexOf(source.toString()), source.toAbsolutePath().normalize().toString());
        said(command);
        var inputs = RustCrate.Read.of(Files.readString(read));
        var files = new ArrayList<>(inputs.files());
        if (crates.folder() != null) files.add(RustCrates.lock(source));
        return inputs.variables().isEmpty() ? kept.keep(program, files) : program;
    }

    private static TargetParts building(String rustc, NativeTarget target) throws IOException, InterruptedException {
        return TargetParts.of(target, said(List.of(rustc, "--print", "sysroot")).strip(), said(List.of(rustc, "-Vv")));
    }

    /** The compiler that was named, that of rustup's stable toolchain, or RJC's own, which is offered when there is none. */
    static String rustc(String named) throws IOException, InterruptedException {
        if (named.equals(OWN) || named.isEmpty() && Boolean.getBoolean("rjc.ownRust")) return own();
        if (!named.isEmpty()) return named;
        try {
            return said(List.of("rustup", "which", "--toolchain", "stable", "rustc")).strip();
        } catch (IOException | IllegalStateException missing) {
            return own();
        }
    }

    /** Downloads RJC's own Rust when neither rustup nor an earlier download gives one. The caller has the agreement for it. */
    static void installMissing(PrintStream out) throws IOException, InterruptedException {
        var install = RustInstall.here();
        if (install.installed()) return;
        if (Boolean.getBoolean("rjc.ownRust")) {
            install.install(out);
            return;
        }
        try {
            said(List.of("rustup", "which", "--toolchain", "stable", "rustc"));
        } catch (IOException | IllegalStateException missing) {
            install.install(out);
        }
    }

    /** Downloads what the build for other systems needs. The caller has the agreement for it. */
    static void installTargets(List<NativeTarget> targets, String rustc, PrintStream out) throws IOException, InterruptedException {
        SystemParts.install(SystemParts.missing(targets, rustc, said(List.of(rustc, "-Vv")), said(List.of(rustc, "--print", "sysroot")).strip()), out);
    }

    private static String own() throws IOException {
        var install = RustInstall.here();
        if (!install.installed()) {
            if (!agreed(install, System.err)) {
                throw new IllegalStateException("RJC needs a Rust compiler. One of these gives it one:\n  rjc install-rust    " + install.offer()
                        + "\n  https://rustup.rs   Rust for the whole computer\n  --rustc path        a compiler that is there");
            }
            install.install(System.err);
        }
        if (install.host.contains("-windows-")) System.setProperty(TargetParts.PROPERTY, install.folder().toString());
        return install.rustc().toString();
    }

    /** What a tool printed; its text is the message when it fails. */
    static String said(List<String> command) throws IOException, InterruptedException {
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        process.getOutputStream().close();
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (process.waitFor() != 0) throw new IllegalStateException(PlaceNames.whole(text.strip(), command));
        return text;
    }

    /** The class with the main method. Only its name is read here; that the class can run is found when it runs. */
    private static String mainClass(List<Path> sources) throws IOException {
        var found = new ArrayList<String>();
        for (Path source : sources) {
            String text = Files.readString(source);
            if (!Pattern.compile("\\bpublic\\s+static\\s+void\\s+main\\s*\\(\\s*(final\\s+)?String\\b").matcher(text).find()) continue;
            var declared = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;").matcher(text);
            String name = source.getFileName().toString();
            found.add((declared.find() ? declared.group(1) + "." : "") + name.substring(0, name.length() - ".java".length()));
        }
        if (found.size() == 1) return found.getFirst();
        throw new IllegalArgumentException(found.isEmpty() ? "no .java file that runs on the JVM has a public static void main(String[] args)"
                : "several classes have a main method: choose one with --main " + String.join(" or --main ", found));
    }

    /** Deletes a folder that this run made. */
    static void delete(Path folder) {
        if (!Files.exists(folder)) return;
        try (var walk = Files.walk(folder)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // What the system still holds stays in the temporary folder.
        }
    }

    private static int usage(PrintStream err, String reason) {
        err.println(reason);
        err.println(USAGE);
        return 2;
    }
}
