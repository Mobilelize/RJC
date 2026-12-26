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
              --main demo.App     the class to run, when several have a main method
              --rustc path        the Rust compiler; otherwise rustup's stable one
              --windows-parts dir build for Windows without Microsoft's linker (docs/RUST-FILES-PLAN.md)
            One Rust file alone runs its own fn main.""";

    private RunCommand() {}

    /** Runs the command without its first word. The result is the exit status: 2 for wrong arguments, 1 for a failed build, else the program's. */
    public static int run(List<String> arguments, PrintStream out, PrintStream err) {
        var jvm = new ArrayList<Path>();
        var natives = new ArrayList<Path>();
        var program = new ArrayList<String>();
        String main = "", rustc = "";
        for (int index = 0; index < arguments.size(); index++) {
            String argument = arguments.get(index);
            if (argument.equals("--")) {
                program.addAll(arguments.subList(index + 1, arguments.size()));
                break;
            }
            if (List.of("--native", "--main", "--rustc", "--windows-parts").contains(argument)) {
                if (++index == arguments.size()) return usage(err, argument + " needs a value");
                String value = arguments.get(index);
                if (argument.equals("--main")) main = value;
                else if (argument.equals("--rustc")) rustc = value;
                else if (argument.equals("--windows-parts")) System.setProperty(WindowsParts.PROPERTY, value);
                else natives.add(Path.of(value));
            } else if (argument.endsWith(".rs")) {
                natives.add(Path.of(argument));
            } else if (argument.endsWith(".java")) {
                jvm.add(Path.of(argument));
            } else {
                return usage(err, argument + " is no .java or .rs file. Arguments of the program stand after --");
            }
        }
        for (var files : List.of(jvm, natives)) {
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
                command = new ArrayList<>(List.of(program(natives.getFirst(), rustc, work).toString()));
            } else {
                if (main.isEmpty()) main = mainClass(jvm);
                Path jar = build(natives, jvm, main, rustc, work);
                command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                        "--enable-native-access=ALL-UNNAMED", "-jar", jar.toString()));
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

    private static Path build(List<Path> natives, List<Path> jvm, String main, String rustc, Path work) throws IOException, InterruptedException {
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch"))
                .orElseThrow(() -> new IllegalArgumentException("RJC has no native target for this processor and system"));
        // What the packager says about its folders is of no use here; what it says when it fails is in the exception.
        var system = System.out;
        System.setOut(new PrintStream(new ByteArrayOutputStream(), false, StandardCharsets.UTF_8));
        try {
            return NativeJarPackager.build(natives.getFirst(), work, rustc(rustc), List.of(host), main, false,
                    natives.subList(1, natives.size()), jvm);
        } finally {
            System.setOut(system);
        }
    }

    /** One Rust file as a program, built as cargo builds a release. */
    private static Path program(Path source, String rustc, Path work) throws IOException, InterruptedException {
        if (!Pattern.compile("(?m)^\\s*(pub\\s+)?fn\\s+main\\s*\\(").matcher(Files.readString(source)).find()) {
            throw new IllegalArgumentException(source + " has no fn main to run. To call its functions, name a Java file too");
        }
        Path program = work.resolve(System.getProperty("os.name").startsWith("Windows") ? "program.exe" : "program");
        String compiler = rustc(rustc);
        var command = new ArrayList<>(List.of(compiler, "--edition=2021", "-O", "-o", program.toString(), source.toString()));
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch"));
        if (host.isPresent()) {
            var building = WindowsParts.of(host.get(), said(List.of(compiler, "--print", "sysroot")).strip(), RustToolchain.host(said(List.of(compiler, "-Vv"))));
            if (building.used()) command.addAll(List.of("--target", building.triple()));
            command.addAll(building.arguments());
        }
        said(command);
        return program;
    }

    /** The compiler that was named, or that of rustup's stable toolchain. */
    private static String rustc(String named) throws IOException, InterruptedException {
        if (!named.isEmpty()) return named;
        try {
            return said(List.of("rustup", "which", "--toolchain", "stable", "rustc")).strip();
        } catch (IOException | IllegalStateException missing) {
            throw new IllegalStateException("RJC found no Rust compiler. Install Rust from https://rustup.rs, or name one with --rustc", missing);
        }
    }

    /** What a tool printed; its text is the message when it fails. */
    private static String said(List<String> command) throws IOException, InterruptedException {
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        process.getOutputStream().close();
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (process.waitFor() != 0) throw new IllegalStateException(text.strip());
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

    /** Deletes the folder this run made. */
    private static void delete(Path folder) {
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
