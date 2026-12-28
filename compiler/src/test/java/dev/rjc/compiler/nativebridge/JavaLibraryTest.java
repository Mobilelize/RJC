package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.bridge.NativeTarget;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Every row of JavaLibrary, run as native code and compared with the method of this JVM. */
class JavaLibraryTest {
    private static final Map<Primitive, String> JAVA = Map.of(Primitive.I32, "int", Primitive.I64, "long", Primitive.F32, "float",
            Primitive.F64, "double", Primitive.I16, "short", Primitive.I8, "byte", Primitive.U16, "char", Primitive.BOOL, "boolean");
    private static final Map<Primitive, String> BOX = Map.of(Primitive.I32, "Integer", Primitive.I64, "Long", Primitive.F32, "Float",
            Primitive.F64, "Double", Primitive.I16, "Short", Primitive.I8, "Byte", Primitive.U16, "Character", Primitive.BOOL, "Boolean");

    @TempDir Path directory;

    @Test
    void everyMethodOfMathHasARowOrAReason() {
        for (var method : Math.class.getMethods()) {
            if (method.getDeclaringClass() != Math.class || !Modifier.isStatic(method.getModifiers())) continue;
            var parameters = Arrays.stream(method.getParameterTypes()).map(type -> JAVA.entrySet().stream()
                    .filter(entry -> entry.getValue().equals(type.getName())).findFirst().orElseThrow().getKey()).toList();
            boolean row = JavaLibrary.find("java.lang.Math", method.getName(), parameters) != null;
            assertTrue(row || JavaLibrary.MISSING.containsKey(method.getName()), method.toString());
        }
    }

    @Test
    void aMethodWithoutARowFailsTheBuildWithTheReason() throws Exception {
        var cases = Map.of("Math.random()", "draws from a generator", "StrictMath.sin(x)", "use Math.sin", "Math.clamp(x, 0.0, 1.0)", "IllegalArgumentException",
                "Character.getName(65).length()", "it needs a table of Unicode");
        for (var entry : cases.entrySet()) {
            Path source = Files.writeString(directory.resolve("Refused.java"),
                    "public final class Refused { public static double run(double x) { return " + entry.getKey() + "; } }");
            var failure = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true));
            assertTrue(failure.getMessage().contains(entry.getValue()), failure.getMessage());
        }
    }

    @Test
    void staticImportsAndNestedCallsAreLowered() throws Exception {
        Path source = Files.writeString(directory.resolve("Distance.java"), """
                import static java.lang.Math.max;
                import static java.lang.Math.sqrt;
                public final class Distance {
                    public static double run(double x, int y) { return max(sqrt(x * x + y), Math.abs(y)); }
                }
                """);
        String rust = RustKernelEmitter.translate(source, true).rust();
        assertTrue(rust.contains("__rjc_java_Math_max_f64_f64(__rjc_java_Math_sqrt_f64("), rust);
        assertEquals(2, rust.split("fn __rjc_java_Math_max_f64_f64").length, "the function is written once");
        assertFalse(rust.contains("fn __rjc_java_Math_min"), rust);
    }

    @Test
    void everyRowGivesTheResultOfThisJvm() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var rows = new ArrayList<JavaLibrary.Method>();
        for (var row : JavaLibrary.values()) {
            // A method that is newer than this JVM has nothing to compare with.
            if (Arrays.stream(Class.forName(row.owner()).getMethods()).anyMatch(method -> method.getName().equals(row.name())
                    && Arrays.stream(method.getParameterTypes()).map(Class::getName).toList()
                            .equals(row.parameters().stream().map(JAVA::get).toList()))) rows.add(row);
        }
        assertTrue(rows.size() >= 180, "rows with a method in this JVM: " + rows.size());
        var kernel = new StringBuilder("import dev.rjc.runtime.bridge.SharedArray;\npublic final class Rows {\n");
        var app = new StringBuilder(CHECKS);
        for (int index = 0; index < rows.size(); index++) {
            var row = rows.get(index);
            String call = row.owner() + "." + row.name();
            var letters = List.of("a", "b", "c").subList(0, row.parameters().size());
            String scalars = join(row, letter -> letter);
            if (row.fallible()) {
                kernel.append("    public static ").append(JAVA.get(row.result())).append(" m").append(index).append("(")
                        .append(join(row, letter -> JAVA.get(type(row, letter)) + " " + letter)).append(") { return ").append(call)
                        .append("(").append(scalars).append("); }\n");
            } else {
                kernel.append("    public static void m").append(index).append("(")
                        .append(join(row, letter -> "SharedArray<" + BOX.get(type(row, letter)) + "> " + letter))
                        .append(", SharedArray<").append(BOX.get(row.result())).append("> out) {\n        for (int i = 0; i < out.length(); i++) out.set(i, ")
                        .append(call).append("(").append(join(row, letter -> letter + ".get(i)")).append("));\n    }\n");
            }
            String values = join(row, letter -> "SharedArray<" + BOX.get(type(row, letter)) + "> " + letter + " = values("
                    + JAVA.get(type(row, letter)) + ".class, " + letters.indexOf(letter) + ", " + letters.size() + ")").replace(", SharedArray", "; SharedArray");
            String at = "(" + join(row, letter -> letter + ".get(i)") + ")";
            app.append("    static void m").append(index).append("() {\n        try (").append(values).append("; SharedArray<").append(BOX.get(row.result()))
                    .append("> out = SharedArray.of(").append(JAVA.get(row.result())).append(".class, a.length())) {\n");
            if (!row.fallible()) app.append("            Rows.m").append(index).append("(").append(scalars).append(", out);\n");
            String native_ = row.fallible() ? "attempt(() -> Rows.m" + index + at + ")" : "out.get(i)";
            app.append("            for (int n = 0; n < a.length(); n++) { int i = n; check(\"").append(row.owner().substring(10)).append('.').append(row.name())
                    .append(row.parameters()).append("\", ").append(row.approximate() ? "StrictMath." + row.name() + at : "null").append(", ").append(native_).append(", ")
                    .append(row.fallible() ? "attempt(() -> " + call + at + ")" : call + at).append(", () -> ")
                    .append(join(row, letter -> letter + ".get(i)").replace(", ", " + \", \" + ")).append(" + \"\"); }\n        }\n    }\n");
        }
        kernel.append("}\n");
        app.append("    public static void main(String[] args) {\n");
        for (int index = 0; index < rows.size(); index++) app.append("        m").append(index).append("();\n");
        app.append("        finish();\n    }\n}\n");
        Path source = Files.writeString(directory.resolve("Rows.java"), kernel);
        Path main = Files.writeString(directory.resolve("RowsApp.java"), app);
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path jar = NativeJarPackager.build(source, directory.resolve("rows"), System.getProperty("rjc.rustc", ""), List.of(host), "RowsApp",
                false, List.of(), List.of(main), NativeJarPackager.BOTH, 21);
        String output = run(List.of(ProcessHandle.current().info().command().orElseThrow(), "--enable-native-access=ALL-UNNAMED", "-jar", jar.toString()));
        assertTrue(output.startsWith("wrong 0\n"), output);
        // The processors without x86-64-v3 have no instruction for floor or fma: another path in Rust's library.
        output = run(List.of(ProcessHandle.current().info().command().orElseThrow(), "--enable-native-access=ALL-UNNAMED",
                "-Drjc.native.cpuLevel=baseline", "-jar", jar.toString()));
        assertTrue(output.startsWith("wrong 0\n"), output);
        // The JNI boundary writes the messages of the exceptions itself.
        output = run(List.of(System.getProperty("rjc.java21"), "-jar", jar.toString()));
        assertTrue(output.startsWith("wrong 0\n"), output);
    }

    private static Primitive type(JavaLibrary.Method row, String letter) {
        return row.parameters().get("abc".indexOf(letter));
    }

    private static String join(JavaLibrary.Method row, java.util.function.UnaryOperator<String> text) {
        return List.of("a", "b", "c").subList(0, row.parameters().size()).stream().map(text).collect(Collectors.joining(", "));
    }

    private String run(List<String> given) throws Exception {
        // Without this the JIT throws a shared exception that has no message once a place has failed often.
        var command = new ArrayList<>(given);
        command.add(1, "-XX:-OmitStackTraceInFastThrow");
        Path output = Files.createTempFile(directory, "run", ".txt");
        var process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        assertTrue(process.waitFor(180, TimeUnit.SECONDS), "timed out: " + command);
        String text = Files.readString(output, StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertEquals(0, process.exitValue(), text);
        return text;
    }

    private static final String CHECKS = """
            import dev.rjc.runtime.bridge.SharedArray;
            import java.util.*;
            import java.util.function.Supplier;

            public final class RowsApp {
                static final double[] SPECIAL = {0.0, -0.0, 1, -1, 0.5, -0.5, 1.5, 2.5, -2.5, 0.49999999999999994, -0.49999999999999994, -0.5000000000000001,
                    0.49999997f, 8388607.5, 4503599627370495.5, -4503599627370495.5, 9007199254740991.0, 2147483647, 2147483647.5, -2147483648.5, 9.3e18, -9.3e18, 1e300, -1e300,
                    Math.PI, Math.PI / 2, 1e-5, 1e22, Double.MIN_VALUE, -Double.MIN_VALUE, Double.MIN_NORMAL, Double.MAX_VALUE, -Double.MAX_VALUE,
                    Float.MIN_VALUE, Float.MIN_NORMAL, Float.MAX_VALUE, 709.8, -745.2, -1.47e-8, 1.47e-8, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
                static final long[] WHOLE = {0, 1, -1, 2, -2, 3, -3, 7, -7, 10, 31, 32, 33, 63, 64, 65, 127, -128, 255, 32767, -32768, 65535, 46341, 1 << 30,
                    Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE + 1L, 1L << 31, 3037000500L, 1L << 62, Long.MAX_VALUE, Long.MIN_VALUE, Long.MIN_VALUE + 1,
                    1023, 1024, -1022, -1074, -1075, -2000, 2098, -150, 600, -600};
                static int wrong;
                static final Map<String, Long> WORST = new TreeMap<>();

                /** Every combination of special values, then random bits and random values of ordinary size. */
                @SuppressWarnings("unchecked")
                static <T> SharedArray<T> values(Class<T> type, int position, int count) {
                    boolean real = type == float.class || type == double.class;
                    int special = Math.max(SPECIAL.length, WHOLE.length), combinations = 1;
                    for (int i = 0; i < count; i++) combinations *= special;
                    SharedArray<T> array = SharedArray.of(type, combinations + 6000);
                    var random = new Random(42 + position);
                    for (int i = 0; i < array.length(); i++) {
                        int step = i;
                        for (int skip = 0; skip < position; skip++) step /= special;
                        double d = SPECIAL[step % special % SPECIAL.length];
                        long l = WHOLE[step % special % WHOLE.length];
                        if (i >= combinations) {
                            l = random.nextLong() >> random.nextInt(64);
                            d = i % 2 == 0 ? Double.longBitsToDouble(random.nextLong()) : (random.nextDouble() - 0.5) * Math.pow(10, random.nextInt(6) - 1);
                            if (type == float.class && i % 2 == 0) d = Float.intBitsToFloat(random.nextInt());
                        }
                        Object value = type == double.class ? (Object) d : type == float.class ? (Object) (float) d : type == long.class ? (Object) l
                                : type == int.class ? (Object) (int) l : type == short.class ? (Object) (short) l : type == byte.class ? (Object) (byte) l : type == boolean.class ? (Object) ((l & 1) != 0) : (Object) (char) l;
                        array.set(i, (T) value);
                    }
                    return array;
                }

                static Object attempt(Supplier<Object> call) {
                    try {
                        return call.get();
                    } catch (RuntimeException failure) {
                        return failure.toString();
                    }
                }

                static void check(String method, Double strict, Object found, Object expected, Supplier<String> arguments) {
                    // Double.equals compares the bits, with one NaN.
                    if (found.equals(expected)) return;
                    if (strict != null) {
                        // HotSpot's pow takes 4503599627370495.5 for an odd integer; StrictMath follows the specification.
                        if (found.equals(strict)) return;
                        double a = (Double) found, b = strict;
                        if (!Double.isNaN(a) && !Double.isNaN(b) && (a != 0 || b != 0)) {
                            long distance = Math.abs(Double.doubleToLongBits(a) - Double.doubleToLongBits(b));
                            WORST.merge(method, distance, Math::max);
                            // StrictMath is less than 1 ulp from the true result, and Java allows Math 1 ulp, or 2.5 for sinh, cosh and tanh.
                            if (distance >= 0 && distance <= (method.contains("h[") ? 3 : 2)) return;
                        }
                    }
                    if (wrong++ < 20) System.out.println(method + "(" + arguments.get() + ") is " + found + " and not " + expected);
                }

                static void finish() {
                    System.out.println("wrong " + wrong);
                    System.out.println("largest distance in units of the last place: " + WORST);
                }

            """;
}
