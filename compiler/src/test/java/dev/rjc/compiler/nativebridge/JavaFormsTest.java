package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What JavaForms writes and refuses. That the result runs as plain Java does is NativeExecutionTest's, with the example shapes. */
class JavaFormsTest {
    @TempDir Path directory;

    private static final List<String> TYPES = List.of("sealed interface Shape permits Circle, Dot { double area(); }",
            "record Circle(double r) implements Shape { public double area() { return r * r; } }",
            "record Dot(int id) implements Shape { public double area() { return 0; } }",
            "interface Named { int name(); }");

    private JavaForms.Result forms(String members) throws Exception {
        var helpers = new ArrayList<Path>();
        for (String type : TYPES) {
            String name = type.replaceFirst("^.*?(?:interface|record) (\\w+).*$", "$1");
            helpers.add(Files.writeString(directory.resolve(name + ".java"), type));
        }
        Path source = Files.writeString(directory.resolve("Main.java"), "public final class Main {\n" + members + "\n}\n");
        return JavaForms.of(source, helpers, List.of(), List.of(), List.of(), directory.resolve("out"));
    }

    @Test void aSourceWithoutTheFormsStaysAsItIs() throws Exception {
        Path source = Files.writeString(directory.resolve("Plain.java"), "class Plain { static int run(int n) { return n < 2 ? 1 : (n > 3 ? 2 : 3); } }");
        List<Path> none = List.of();
        var result = JavaForms.of(source, none, none, List.of(), List.of(), directory.resolve("out"));
        assertSame(source, result.source());
        assertSame(none, result.helpers());
        assertFalse(Files.exists(directory.resolve("out")));
    }

    @Test void aLineKeepsItsNumberAndACopyKnowsItsOwn() throws Exception {
        var result = forms("""
                    static <T> T same(
                            T a) {
                        return a;
                    }
                    public static double run(int n) {
                        Shape s = n > 1 ? new Circle(n) : new Dot(n);
                        return s.area() + same(n);
                    }\
                """);
        var lines = Files.readAllLines(result.source());
        assertTrue(lines.get(6).contains("RjcShape s = n > 1 ? RjcForms.Shape_of_Circle(new Circle(n)) : RjcForms.Shape_of_Dot(new Dot(n));"), lines.toString());
        assertTrue(lines.get(7).contains("return RjcForms.Shape_area(s) + same__Integer(n);"), lines.toString());
        int copy = lines.indexOf(lines.stream().filter(line -> line.contains("same__Integer(") && line.contains("static")).findFirst().orElseThrow());
        assertTrue(lines.get(copy + 1).contains("int a)"), lines.toString());
        String message = result.original(result.source().toAbsolutePath().normalize() + ":" + (copy + 3) + ": no");
        assertEquals(directory.resolve("Main.java").toAbsolutePath().normalize() + ":4: no", message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            of the types double and int       | static <T, U> String f(boolean c, T a, U b) { return "" + (c ? a : b); } public static int run(int n) { return f(n > 1, n, 2.5).length(); }
            no native code calls              | static <T> T f(T a) { return a; }
            whether they are one object       | static <T> boolean f(T a, T b) { return a == b; } public static boolean run(int n) { return f(n, n); }
            whether they are one object       | public static boolean run(int n) { Shape s = new Dot(n); Shape t = s; return s == t; }
            finds no single native type       | static <T> T f(T a, T b) { return a; } public static void run(int n) { f(new Circle(n), new Dot(n)); }
            with instanceof or a switch       | public static int run(int n) { Shape s = new Dot(n); return ((Dot) s).id(); }
            native code has no null           | public static void run(int n) { Shape s = null; }
            write it as an if                 | public static int run(int n) { Shape s = new Dot(n); return switch (s) { case Dot d when n > 1 -> 1; default -> 0; }; }
            no toString of an interface       | public static int run(int n) { Shape s = new Dot(n); return s.toString().length(); }
            that is assigned once             | public static int run(int n) { Shape s = new Dot(n); s = new Circle(n); if (s instanceof Dot d) n = d.id(); return n; }
            compareTo, equals and intValue    | static <T> int f(T a) { return a.hashCode(); } public static int run(int n) { return f(n); }
            ever new types                    | static <T> int f(int n, T a) { return n == 0 ? 0 : f(n, dev.rjc.rust.core.option.Option.some(a)); } public static int run(int n) { return f(n, n); }
            Named is not sealed               | static int f(Named a) { return a.name(); } public static int run(int n) { return n; }
            JVM code calls the generic method | static <T> T f(T a) { return a; } public static int run(int n) { return f(n); } @dev.rjc.runtime.Jvm public static int j(int n) { return f(n); }
            this is always true               | static Shape f(int n) { return new Dot(n); } public static boolean run(int n) { return f(n) instanceof Shape; }
            in a lambda                       | public static int run(int n) { java.util.function.Function<Dot, Double> f = Dot::area; return n; }
            cannot find symbol                | static <T> T f(T a) { return a; } public static int run(int n) { return f(n) + unknown(n); }
            """)
    void refusesWithThePlace(String expected, String members) {
        var refused = assertThrows(UnsupportedJava.class, () -> forms(members));
        assertTrue(refused.getMessage().contains(expected), refused.getMessage());
        assertTrue(refused.getMessage().contains("Main.java:2: "), refused.getMessage());
    }
}
