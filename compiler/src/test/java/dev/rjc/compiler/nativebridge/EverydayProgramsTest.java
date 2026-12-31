package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * everyday-programs.txt: small programs of ordinary Java, a line each: a name and the members of a class with a method f(int). Many of
 * them are one native library, where the types of one program meet those of the others; f(0) to f(3) give what plain Java gives.
 */
class EverydayProgramsTest {
    private static final int GROUPS = 4;

    @TempDir Path directory;

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3})
    void giveTheResultsOfJava(int group) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        List<String[]> programs;
        try (var in = EverydayProgramsTest.class.getResourceAsStream("/everyday-programs.txt")) {
            var lines = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            programs = java.util.stream.IntStream.range(0, lines.size()).filter(index -> index % GROUPS == group).mapToObj(index -> lines.get(index).split("\\|", 2)).toList();
        }
        Path sources = Files.createDirectories(directory.resolve("src/k"));
        var files = new ArrayList<String>();
        for (var program : programs) {
            files.add(Files.writeString(sources.resolve(program[0] + ".java"), "package k;\nimport java.util.*;\nimport java.util.function.*;\nimport java.util.stream.*;\npublic final class " + program[0] + " {\n"
                    + program[1].replaceAll("\\bK\\b(?=\\.)", program[0]) + "\n}\n").toString());
        }
        Path main = Files.writeString(directory.resolve("Main.java"), """
                package k;
                public final class Main {
                    interface Program { Object of(int x) throws Throwable; }
                    static void run(String name, Program program) {
                        for (int x = 0; x < 4; x++) {
                            try {
                                System.out.println(name + " " + program.of(x));
                            } catch (Throwable thrown) {
                                System.out.println(name + " " + thrown.getClass().getName());
                            }
                        }
                    }
                    public static void main(String[] args) throws Exception {
                        System.setOut(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, "UTF-8"));
                """ + programs.stream().map(program -> "run(\"" + program[0] + "\", x -> " + program[0] + ".f(x));\n").collect(Collectors.joining()) + "}\n}\n");
        String java = ProcessHandle.current().info().command().orElseThrow(), separator = System.getProperty("path.separator");
        String runtime = Path.of(dev.rjc.runtime.NativeObject.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        Path plain = Files.createDirectories(directory.resolve("plain")), app = Files.createDirectories(directory.resolve("app")), jar = directory.resolve("programs.jar");
        files.add(main.toString());
        compile(plain, runtime, files);
        var arguments = new ArrayList<>(List.of("--out", jar.toString()));
        if (!System.getProperty("rjc.rustc", "").isEmpty()) arguments.addAll(List.of("--rustc", System.getProperty("rjc.rustc")));
        arguments.add(directory.resolve("src").toString());
        var said = new ByteArrayOutputStream();
        assertEquals(0, BuildCommand.run(arguments, new PrintStream(said, true, StandardCharsets.UTF_8), new PrintStream(said, true, StandardCharsets.UTF_8)), () -> said.toString(StandardCharsets.UTF_8));
        compile(app, jar.toString(), List.of(main.toString()));
        String expected = SameProgram.run(directory, List.of(java, "-cp", plain + separator + runtime, "k.Main"));
        assertEquals(expected, SameProgram.run(directory, List.of(java, "--enable-native-access=ALL-UNNAMED", "-cp", jar + separator + app, "k.Main")));
        assertEquals(4L * programs.size(), expected.lines().filter(line -> programs.stream().anyMatch(program -> line.startsWith(program[0] + " "))).count());
    }

    private static void compile(Path output, String classes, List<String> files) {
        var arguments = new ArrayList<>(List.of("-nowarn", "-Xlint:none", "-d", output.toString(), "-cp", classes));
        arguments.addAll(files);
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, new ByteArrayOutputStream(), null, arguments.toArray(String[]::new)));
    }
}
