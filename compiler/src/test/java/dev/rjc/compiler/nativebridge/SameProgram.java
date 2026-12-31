package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.bridge.NativeTarget;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** A program of resources/collections as plain Java and as native code. */
final class SameProgram {
    private SameProgram() { }

    /** Runs the passes over one source and writes its Rust, without rustc. */
    static void translate(Path source, Path output) throws Exception {
        translated(source, output);
    }

    static String translated(Path source, Path output) throws Exception {
        var nested = NestedTypes.of(source, List.of(), List.of(), output);
        var closed = OpenTypes.of(nested.source(), nested.helpers(), nested.additional(), List.of(), output);
        var idioms = JavaIdioms.of(closed.source(), closed.helpers(), closed.additional(), List.of(), List.of(), output);
        var forms = JavaForms.of(idioms.source(), idioms.helpers(), idioms.additional(), List.of(), List.of(), output);
        return RustKernelEmitter.translate(forms.source(), true, forms.helpers(), forms.additional()).rust();
    }

    static Path build(Path directory, Path source, String name) throws Exception {
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        return NativeJarPackager.build(source, directory.resolve(name + "-native"), System.getProperty("rjc.rustc", ""), List.of(host), "",
                false, List.of(), List.of(), NativeJarPackager.BOTH, 21);
    }

    /** Both give the same lines, except as many as {@code halves} at most, in which native code refuses half of a surrogate pair. */
    static void compare(Path directory, String kernel, String main, int halves) throws Exception {
        String file = main.substring(main.lastIndexOf('.') + 1);
        for (String name : List.of(kernel, file)) {
            try (var in = SameProgram.class.getResourceAsStream("/collections/" + name + ".java")) {
                Files.write(directory.resolve(name + ".java"), in.readAllBytes());
            }
        }
        Path plain = Files.createDirectories(directory.resolve("plain")), app = Files.createDirectories(directory.resolve("app"));
        var compiler = javax.tools.ToolProvider.getSystemJavaCompiler();
        assertEquals(0, compiler.run(null, null, null, "-d", plain.toString(), directory.resolve(kernel + ".java").toString(), directory.resolve(file + ".java").toString()));
        String java = ProcessHandle.current().info().command().orElseThrow(), separator = System.getProperty("path.separator");
        String expected = run(directory, List.of(java, "-cp", plain + separator + Path.of(dev.rjc.runtime.NativeObject.class.getProtectionDomain().getCodeSource().getLocation().toURI()), main));
        Path jar = build(directory, directory.resolve(kernel + ".java"), kernel);
        // Without the plain class beside it, so that only the native one can answer.
        assertEquals(0, compiler.run(null, null, null, "-cp", jar.toString(), "-d", app.toString(), directory.resolve(file + ".java").toString()));
        String given = run(directory, List.of(java, "--enable-native-access=ALL-UNNAMED", "-cp", jar + separator + app, main));
        if (halves == 0) {
            assertEquals(expected, given);
        } else {
            List<String> wanted = expected.lines().toList(), found = given.lines().toList();
            assertEquals(wanted.size(), found.size());
            int refused = 0;
            for (int line = 0; line < wanted.size(); line++) {
                if (found.get(line).contains("dev.rjc.rust.Panic a text of native code cannot hold half of a surrogate pair")) refused++;
                else assertEquals(wanted.get(line), found.get(line));
            }
            assertTrue(refused <= halves, refused + " lines were refused");
        }
        assertTrue(expected.lines().count() > 100, expected);
    }

    static String run(Path directory, List<String> command) throws Exception {
        Path output = Files.createTempFile(directory, "run", ".txt");
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        assertTrue(process.waitFor(60, TimeUnit.SECONDS), "the program ends");
        String text = Files.readString(output, StandardCharsets.UTF_8);
        assertEquals(0, process.exitValue(), text);
        return text;
    }
}
