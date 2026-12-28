package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.bridge.NativeTarget;
import dev.rjc.runtime.bridge.Thrown;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Java's own collections in native code: the same program as plain Java and as native code gives the same lines. */
class JavaCollectionsTest {
    @TempDir Path directory;

    /** Of each class every public method of this JDK has a row or a reason. */
    @Test void everyMethodOfACollectionHasARowOrAReason() {
        var missing = new TreeSet<String>();
        for (var type : List.of(ArrayList.class, List.class, java.util.Iterator.class, java.util.ListIterator.class, java.util.HashMap.class, LinkedHashMap.class,
                java.util.TreeMap.class, Map.class, java.util.SortedMap.class, java.util.NavigableMap.class, java.util.HashSet.class, java.util.LinkedHashSet.class, TreeSet.class,
                java.util.Set.class, java.util.SortedSet.class, java.util.NavigableSet.class, java.util.ArrayDeque.class, java.util.Deque.class, java.util.Queue.class,
                java.util.LinkedList.class, java.util.PriorityQueue.class, Map.Entry.class)) {
            String owner = JavaCollections.owner(type.getCanonicalName());
            for (var method : type.getMethods()) {
                // List.of takes any number of elements; Object's methods that no list changes are not collection methods.
                if (method.isSynthetic() || method.getDeclaringClass() == Object.class || method.getName().equals("of")) continue;
                var parameters = Arrays.stream(method.getParameterTypes()).map(Class::getSimpleName).toList();
                if (JavaCollections.find(owner, method.getName(), parameters) == null) missing.add(type.getSimpleName() + "." + method.getName() + parameters);
            }
            for (var constructor : type.getConstructors()) {
                var parameters = Arrays.stream(constructor.getParameterTypes()).map(Class::getSimpleName).toList();
                if (JavaCollections.find(type.getSimpleName(), "<init>", parameters) == null) missing.add("new " + type.getSimpleName() + parameters);
            }
        }
        assertEquals(new TreeSet<>(), missing);
    }

    /** java_list.rs names positions of the list of exceptions. */
    @Test void theKindsInRustAreThoseOfThrown() {
        String rust = RustSources.text("java_list");
        for (var kind : Map.of("ILLEGAL_ARGUMENT", Thrown.ILLEGAL_ARGUMENT, "ILLEGAL_STATE", Thrown.ILLEGAL_STATE, "UNSUPPORTED", Thrown.UNSUPPORTED_OPERATION,
                "BAD_INDEX", Thrown.INDEX_OUT_OF_BOUNDS, "BAD_ARRAY_INDEX", Thrown.ARRAY_INDEX_OUT_OF_BOUNDS, "NO_ELEMENT", Thrown.NO_SUCH_ELEMENT,
                "CONCURRENT", Thrown.CONCURRENT_MODIFICATION, "NULL", Thrown.NULL_POINTER).entrySet()) {
            assertTrue(rust.contains("const RJC_" + kind.getKey() + ": u8 = " + kind.getValue().ordinal() + ";"), kind.getKey());
        }
    }

    @Test void listsGiveTheResultsAndExceptionsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        same("Lists", "ListsMain");
    }

    /** Maps, sets and queues of all kinds: contents, the order in which each gives its elements, exceptions and their messages. */
    @Test void mapsSetsAndQueuesGiveTheResultsAndExceptionsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        same("Maps", "shapes.MapsMain");
    }

    /** Values that may be null, enums and records in collections, a record's own order, and collections in helper methods. */
    @Test void nullsAndTheOrderOfRecordsGiveTheResultsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        same("Nulls", "shapes.NullsMain");
    }

    /** Collections as the fields of a native object. */
    @Test void collectionsInANativeObjectGiveTheResultsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        same("Store", "shapes.StoreMain");
    }

    @Test void nestedTypesAndListsOfRecordsGiveTheResultsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        same("Records", "shapes.RecordsMain");
    }

    /** An enum is a number in native code, and an enum for Java code; its fields, methods and constants with a body too. */
    @Test void enumsGiveTheResultsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        same("Enums", "shapes.EnumsMain");
    }

    /** Constant arrays, which are one table of the native library, and those of another class. */
    @Test void constantArraysGiveTheResultsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        same("Tables", "shapes.TablesMain");
    }

    /** Assignments and steps inside expressions run where Java evaluates them. */
    @Test void theBasicsOfJavaGiveTheResultsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        same("Basics", "shapes.BasicsMain");
    }

    /** Methods of one name, any number of arguments, and recursion up to the end of small and large stacks. */
    @Test void callsGiveTheResultsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        same("Calls", "shapes.CallsMain");
    }

    /** All of these in a native object, whose fields have first values. */
    @Test void aNativeObjectGivesTheResultsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        same("Grid", "shapes.GridMain");
    }

    /**
     * everyday-java.txt: what ordinary Java code uses, a line each, with whether native code takes it. A case that is taken now
     * needs its mark changed, so that the file always says how far native code is; the count is the measure of that work.
     */
    @Test void everydayJavaIsTakenAsTheFileSays() throws Exception {
        String text;
        try (var in = JavaCollectionsTest.class.getResourceAsStream("/everyday-java.txt")) {
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r", "");
        }
        var wrong = java.util.Arrays.stream(text.split("\n(?=(?:ok|no)\\|)")).parallel().map(line -> line.split("\\|", 3)).map(parts -> {
            try {
                Path folder = Files.createDirectories(directory.resolve(parts[1].replaceAll("\\W", "_")));
                Path file = Files.writeString(folder.resolve("K.java"), "package k; public final class K { " + parts[2] + " }\n");
                var nested = NestedTypes.of(file, List.of(), List.of(), folder);
                var forms = JavaForms.of(nested.source(), nested.helpers(), nested.additional(), List.of(), List.of(), folder);
                RustKernelEmitter.translate(forms.source(), true, forms.helpers(), forms.additional());
                return parts[0].equals("ok") ? "" : parts[1] + " is taken now";
            } catch (UnsupportedJava refused) {
                return parts[0].equals("no") ? "" : parts[1] + ": " + refused.getMessage();
            } catch (Exception failed) {
                return parts[1] + " fails: " + failed;
            }
        }).filter(line -> !line.isEmpty()).toList();
        assertEquals(List.of(), wrong);
    }

    /** An error in a nested type names the user's own file and line. */
    @Test void anErrorInANestedTypeNamesItsPlace() throws Exception {
        var cases = Map.of("Place.java:3: Step is also the name of a type inside", "record Step(int a) {} static int run(int Step) { return Step; }",
                "Place.java:4: ", "record Step(int a) {\n int bad() { return \"text\"; } }");
        for (var entry : cases.entrySet()) {
            Path source = Files.writeString(directory.resolve("Place.java"), "package p;\npublic final class Place { public static int f(int x) { return x; }\n"
                    + entry.getValue() + " }");
            var failure = assertThrows(IllegalArgumentException.class, () -> build(source, "Place"));
            assertTrue(failure.getMessage().contains(directory.resolve("Place.java").toString()) && failure.getMessage().contains(entry.getKey()), failure.getMessage());
        }
    }

    /** Java code of another package, compiled against the JAR, finds a public nested type inside its class; reflection too. */
    @Test void javaCodeFindsAPublicNestedTypeInItsClass() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        Path jar = build(Files.writeString(directory.resolve("Ground.java"), """
                package shapes;
                public final class Ground {
                    public enum Block { AIR, STONE; public boolean solid() { return this == STONE; } }
                    public record Spot(int x, Block block) { public Spot moved() { return new Spot(x + 1, block); } }
                    public static Spot step(Spot spot) { return spot.moved(); }
                    public static boolean solid(Block block) { return block.solid(); }
                }
                """), "Ground");
        Path user = Files.writeString(directory.resolve("User.java"), """
                package other;
                import shapes.Ground;
                import shapes.Ground.Block;
                public final class User {
                    public static void main(String[] args) {
                        Ground.Spot spot = Ground.step(new Ground.Spot(4, Block.STONE));
                        System.out.print(spot + " " + Ground.solid(Block.AIR) + Ground.solid(spot.block()) + " " + Block.class.getDeclaringClass().getSimpleName() + Ground.class.getDeclaredClasses().length);
                    }
                }
                """);
        Path app = Files.createDirectories(directory.resolve("user"));
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "-cp", jar.toString(), "-d", app.toString(), user.toString()));
        assertEquals("Spot[x=5, block=STONE] falsetrue Ground2", run(List.of(ProcessHandle.current().info().command().orElseThrow(), "--enable-native-access=ALL-UNNAMED",
                "-cp", jar + System.getProperty("path.separator") + app, "other.User")));
    }

    /** What native code cannot do as Java does is an error of the build, never another result. */
    @Test void whatHasNoNativeFormFailsTheBuildWithTheReason() throws Exception {
        var cases = new LinkedHashMap<String, String>();
        cases.put("List<Integer> a = new ArrayList<>(); return (int) a.stream().count();", "no streams in native code yet");
        cases.put("List<Integer> a = new ArrayList<>(); return a.subList(0, 0).size();", "a second view of one list");
        cases.put("List<Integer> a = new ArrayList<>(); return a.contains(5L) ? 1 : 0;", "another type than the elements");
        cases.put("List<Integer> a = List.of(300, 300); return a.get(0) == a.get(1) ? 1 : 0;", "native operators require primitive operands");
        cases.put("List<Integer> a = new ArrayList<>(); a.addAll(a); return 1;", "one list is given twice");
        cases.put("List<Integer> a = new ArrayList<>(); a.add(null); return 1;", "never null");
        cases.put("Map<Integer, Integer> m = new TreeMap<>(); int n = 0; for (Map.Entry<Integer, Integer> e : m.entrySet()) { Map.Entry<Integer, Integer> k = e; n += k.getKey(); } return n;", "not kept or given away");
        cases.put("TreeMap<Integer, Integer> m = new TreeMap<>(); return m.headMap(3).size();", "a second view of one collection");
        cases.put("Map<Integer, Integer> m = new HashMap<>(); Set<Integer> k = m.keySet(); return k.size();", "a view of the map");
        cases.put("PriorityQueue<Integer> q = new PriorityQueue<>((a, b) -> (a - b) * x); q.add(1); return q.size();", "keeps this comparator");
        cases.put("Map<Integer, List<Integer>> m = new HashMap<>(); return m.size();", "numbers, booleans, chars, Strings and records");
        cases.put("Deque<Integer> q = new ArrayDeque<>(); return q.stream().mapToInt(i -> i).sum();", "no streams in native code yet");
        cases.put("Map<Integer, Integer> m = new LinkedHashMap<>(4, 0.75f, true); return m.size();", "put it again");
        cases.put("Set<R> s = new TreeSet<>(); s.add(new R(x)); return s.size();", "no compareTo in native code");
        for (var entry : cases.entrySet()) {
            Path source = Files.writeString(directory.resolve("Refused.java"), "import java.util.*;\n"
                    + "public final class Refused { record R(int a) {} public static int run(int x) { " + entry.getKey() + " } }");
            var failure = assertThrows(IllegalArgumentException.class, () -> {
                var nested = NestedTypes.of(source, List.of(), List.of(), directory);
                var forms = JavaForms.of(nested.source(), nested.helpers(), nested.additional(), List.of(), List.of(), directory);
                RustKernelEmitter.translate(forms.source(), true, forms.helpers(), forms.additional());
            }, entry.getKey());
            assertTrue(failure.getMessage().contains(entry.getValue()), entry.getKey() + ": " + failure.getMessage());
        }
    }

    /** Enums, constant arrays and assignments that native code cannot have as Java has them. */
    @Test void whatTheBasicsCannotDoFailsTheBuildWithTheReason() throws Exception {
        var cases = new LinkedHashMap<String, String>();
        cases.put("enum E { A; int n = 1; } public static int run(int x) { return E.A.n; }", "Make it final");
        cases.put("enum E { A(1); final int n; E(int n) { if (n > 0) n = 2; this.n = n; } } public static int run(int x) { return E.A.n; }", "only gives the fields their values");
        cases.put("enum E { A } public static int run(int x) { return E.A.hashCode(); }", "in Java it is another number in every run");
        cases.put("private static final int[] T = {1}; public static int run(int x) { T[0] = x; return T[0]; }", "array assignment requires");
        cases.put("private static final int[] T = {1}; static void set(int[] a) { a[0] = 2; } public static int run(int x) { set(T); return T[0]; }", "lent only to be read");
        cases.put("private static final int[] T = {1}; @dev.rjc.runtime.Jvm static void set() { T[0] = 2; } public static int run(int x) { return T[0]; }", "Java's array of that name is another one");
        cases.put("private static final int[] T = {1}; @dev.rjc.runtime.Jvm static int[] get() { return T; } public static int run(int x) { return T[0]; }", "Java's array of that name is another one");
        cases.put("private static final long[] T = {System.nanoTime()}; public static int run(int x) { return (int) T[0]; }", "native");
        cases.put("public static int run(int x) { String s = \"\"; s += x; return (s = \"y\").length() + s.length(); }", "one owner in native code");
        for (var entry : cases.entrySet()) {
            Path source = Files.writeString(directory.resolve("Refused.java"), "public final class Refused { " + entry.getKey() + " }");
            var failure = assertThrows(IllegalArgumentException.class, () -> {
                var nested = NestedTypes.of(source, List.of(), List.of(), directory);
                var forms = JavaForms.of(nested.source(), nested.helpers(), nested.additional(), List.of(), List.of(), directory);
                RustKernelEmitter.translate(forms.source(), true, forms.helpers(), forms.additional());
            }, entry.getKey());
            assertTrue(failure.getMessage().contains(entry.getValue()), entry.getKey() + ": " + failure.getMessage());
        }
    }

    /** A second name for a list: in Java a change through one is seen through the other, so native code must not copy or move it silently. */
    @Test void aSecondNameForAListFailsTheBuild() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        Path source = Files.writeString(directory.resolve("Second.java"), "import java.util.ArrayList;\nimport java.util.List;\n"
                + "public final class Second { public static int run(int x) { List<Integer> a = new ArrayList<>(); List<Integer> b = a; b.add(x); return a.size(); } }");
        assertThrows(RuntimeException.class, () -> build(source, "Second"));
    }

    private Path build(Path source, String name) throws Exception {
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        return NativeJarPackager.build(source, directory.resolve(name + "-native"), System.getProperty("rjc.rustc", ""), List.of(host), "",
                false, List.of(), List.of(), NativeJarPackager.BOTH, 21);
    }

    /** Runs a program of resources/collections as plain Java and with the class as native code. */
    private void same(String kernel, String main) throws Exception {
        String file = main.substring(main.lastIndexOf('.') + 1);
        for (String name : List.of(kernel, file)) {
            try (var in = JavaCollectionsTest.class.getResourceAsStream("/collections/" + name + ".java")) {
                Files.write(directory.resolve(name + ".java"), in.readAllBytes());
            }
        }
        Path plain = Files.createDirectories(directory.resolve("plain")), app = Files.createDirectories(directory.resolve("app"));
        var compiler = javax.tools.ToolProvider.getSystemJavaCompiler();
        assertEquals(0, compiler.run(null, null, null, "-d", plain.toString(), directory.resolve(kernel + ".java").toString(), directory.resolve(file + ".java").toString()));
        String java = ProcessHandle.current().info().command().orElseThrow(), separator = System.getProperty("path.separator");
        String expected = run(List.of(java, "-cp", plain + separator + Path.of(dev.rjc.runtime.NativeObject.class.getProtectionDomain().getCodeSource().getLocation().toURI()), main));
        Path jar = build(directory.resolve(kernel + ".java"), kernel);
        // Without the plain class beside it, so that only the native one can answer.
        assertEquals(0, compiler.run(null, null, null, "-cp", jar.toString(), "-d", app.toString(), directory.resolve(file + ".java").toString()));
        assertEquals(expected, run(List.of(java, "--enable-native-access=ALL-UNNAMED", "-cp", jar + separator + app, main)));
        assertTrue(expected.lines().count() > 100, expected);
    }

    private String run(List<String> command) throws Exception {
        Path output = Files.createTempFile(directory, "run", ".txt");
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        assertTrue(process.waitFor(60, TimeUnit.SECONDS), "the program ends");
        String text = Files.readString(output, StandardCharsets.UTF_8);
        assertEquals(0, process.exitValue(), text);
        return text;
    }
}
