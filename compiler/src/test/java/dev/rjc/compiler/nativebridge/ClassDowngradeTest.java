package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

/**
 * Class files rewritten for Java 8 and 11 against the classes javac wrote: the same program run
 * from both must print the same. That the rewritten classes load on a real Java 8 JVM is what
 * {@link NativeExecutionTest} shows.
 */
class ClassDowngradeTest {
    private static final String PROGRAM = """
            package sample;
            public final class Program {
                sealed interface Shape permits Circle, Box, Empty {}
                record Circle(double radius, String name) implements Shape {}
                record Box(int width, long height, boolean solid, char mark, float weight, short low, byte tiny, int[] cells)
                        implements Shape {}
                record Empty() implements Shape {}
                private int counter = 7;
                private int bump(int by) { counter += by; return counter; }
                private static String label(Shape shape) { return shape instanceof Circle circle ? "circle " + circle.name() : "other"; }
                final class Inner {
                    int reach() { return bump(3) + counter; }
                }
                public static String run() {
                    var text = new StringBuilder();
                    int[] cells = {1, 2};
                    Shape[] shapes = {new Circle(1.5, "a"), new Circle(1.5, "a"), new Circle(-0.0, null), new Circle(0.0, null),
                            new Circle(Double.NaN, "n"), new Circle(Double.NaN, "n"),
                            new Box(1, 2L, true, 'x', 2.5f, (short) 3, (byte) 4, cells),
                            new Box(1, 2L, true, 'x', 2.5f, (short) 3, (byte) 4, cells),
                            new Box(1, 2L, false, 'x', Float.NaN, (short) 3, (byte) 4, null), new Empty(), new Empty()};
                    for (Shape left : shapes) {
                        text.append(left instanceof Box box && box.cells() != null ? "Box with cells" : left.toString())
                                .append(' ').append(left.hashCode() == left.hashCode()).append(' ').append(label(left));
                        for (Shape right : shapes) text.append(left.equals(right) ? '=' : '.');
                        text.append(left.equals("text")).append(left.equals(null)).append('\\n');
                    }
                    text.append(new Circle(2.0, "b").hashCode()).append(' ').append(new Empty().hashCode()).append(' ')
                            .append(new Box(1, 2L, true, 'x', 2.5f, (short) 3, (byte) 4, null).hashCode()).append('\\n');
                    text.append(new Program().new Inner().reach()).append('\\n');
                    java.util.function.IntUnaryOperator twice = value -> value * 2;
                    return text.append(twice.applyAsInt(21)).toString();
                }
            }
            """;

    @Test
    void rewrittenClassesBehaveAsTheClassesOfJavac(@TempDir Path directory) throws Exception {
        var compiled = compile(directory, "sample/Program.java", PROGRAM, true);
        String expected = run(compiled);
        assertTrue(expected.contains("Circle[radius=1.5, name=a]"), expected);
        for (int release : ClassDowngrade.RELEASES) {
            var lowered = ClassDowngrade.apply(compiled, release);
            assertEquals(expected, run(lowered), "Java " + release);
            for (var bytes : lowered.values()) {
                var node = new ClassNode();
                new ClassReader(bytes).accept(node, 0);
                assertEquals(release == 8 ? 52 : 55, node.version, node.name);
                assertFalse("java/lang/Record".equals(node.superName), node.name);
                assertTrue(node.permittedSubclasses == null, node.name);
                if (release == 8) assertTrue(node.nestHostClass == null && node.nestMembers == null, node.name);
            }
            try (var api = JavaApi.of(release)) {
                assertEquals(List.of(), api.missing(lowered), "Java " + release);
            }
        }
    }

    /** Before the rewrite the classes need what Java 8 lacks; the check names it. */
    @Test
    void twoRecordsThatMeetAreObjects(@TempDir Path directory) throws Exception {
        var compiled = compile(directory, "sample/Program.java", """
                package sample;
                public final class Program {
                    interface Shape {}
                    record Circle(int radius) implements Shape {}
                    record Square(int side) implements Shape {}
                    static Shape shape(int x) { return x > 0 ? new Circle(x) : new Square(-x); }
                    public static Object run() {
                        var text = new StringBuilder();
                        for (int x : new int[] {-2, 3}) {
                            var either = x > 0 ? new Circle(x) : new Square(-x);
                            java.util.function.IntFunction<Shape> made = i -> i == 0 ? new Circle(i) : new Square(i);
                            text.append(either.toString()).append(either.hashCode() == 0).append(made.apply(x)).append(shape(x)).append(";");
                        }
                        return text.toString();
                    }
                }
                """, true);
        String expected = run(compiled);
        for (int release : ClassDowngrade.RELEASES) {
            var lowered = ClassDowngrade.apply(compiled, release);
            assertEquals(expected, run(lowered), "Java " + release);
            for (var entry : lowered.entrySet()) {
                assertFalse(new String(entry.getValue(), java.nio.charset.StandardCharsets.ISO_8859_1).contains("java/lang/Record"), entry.getKey());
            }
        }
    }

    @Test
    void theApiCheckNamesWhatTheReleaseLacks(@TempDir Path directory) throws Exception {
        var compiled = compile(directory, "sample/Program.java", PROGRAM, true);
        try (var api = JavaApi.of(8)) {
            var missing = api.missing(compiled);
            assertTrue(missing.stream().anyMatch(line -> line.startsWith("class java.lang.Record is not in Java 8")), missing::toString);
        }
        var later = compile(directory.resolve("later"), "sample/Later.java", """
                package sample;
                public final class Later {
                    public static Object run() { return java.util.List.of("a".repeat(2)).toString() + "x".isBlank(); }
                }
                """, true);
        try (var api = JavaApi.of(8)) {
            assertEquals(List.of(
                    "method java.lang.String.isBlank()Z is not in Java 8 (used by sample.Later.run)",
                    "method java.lang.String.repeat(I)Ljava/lang/String; is not in Java 8 (used by sample.Later.run)",
                    "method java.util.List.of(Ljava/lang/Object;)Ljava/util/List; is not in Java 8 (used by sample.Later.run)"),
                    api.missing(ClassDowngrade.apply(later, 8)));
        }
        try (var api = JavaApi.of(11)) {
            assertEquals(List.of(), api.missing(ClassDowngrade.apply(later, 11)));
        }
    }

    /** String concatenation through the bootstrap method of Java 9 has no form for Java 8: the rewrite refuses it. */
    @Test
    void concatenationThroughABootstrapMethodIsRefusedForJava8(@TempDir Path directory) throws Exception {
        var compiled = compile(directory, "sample/Joined.java", """
                package sample;
                public final class Joined {
                    public static String run(int value) { return "value " + value; }
                }
                """, false);
        var refused = assertThrows(IllegalArgumentException.class, () -> ClassDowngrade.apply(compiled, 8));
        assertTrue(refused.getMessage().contains("-XDstringConcat=inline"), refused::getMessage);
        assertEquals(1, ClassDowngrade.apply(compiled, 11).size());
    }

    @Test
    void anotherReleaseIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> ClassDowngrade.apply(Map.of(), 9));
    }

    private static Map<String, byte[]> compile(Path directory, String file, String source, boolean inline) throws IOException {
        Path sources = Files.createDirectories(directory.resolve("src"));
        Path classes = Files.createDirectories(directory.resolve("classes"));
        Path path = sources.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, source);
        var compiler = ToolProvider.getSystemJavaCompiler();
        var options = new ArrayList<>(List.of("--release", "17", "-proc:none", "-d", classes.toString()));
        if (inline) options.add("-XDstringConcat=inline");
        try (var files = compiler.getStandardFileManager(null, null, null)) {
            assertTrue(compiler.getTask(null, files, null, options, null, files.getJavaFileObjects(path)).call());
        }
        var result = new LinkedHashMap<String, byte[]>();
        try (var walk = Files.walk(classes)) {
            for (Path found : walk.filter(candidate -> candidate.toString().endsWith(".class")).sorted().toList()) {
                String name = classes.relativize(found).toString().replace('\\', '/');
                result.put(name.substring(0, name.length() - ".class".length()), Files.readAllBytes(found));
            }
        }
        return result;
    }

    /** Runs sample.Program.run from the given classes alone. A class file the JVM refuses fails here. */
    private static String run(Map<String, byte[]> classes) throws Exception {
        var loader = new ClassLoader(ClassDowngradeTest.class.getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = classes.get(name.replace('.', '/'));
                if (bytes == null) throw new ClassNotFoundException(name);
                return defineClass(name, bytes, 0, bytes.length);
            }
        };
        return (String) loader.loadClass("sample.Program").getMethod("run").invoke(null);
    }
}
