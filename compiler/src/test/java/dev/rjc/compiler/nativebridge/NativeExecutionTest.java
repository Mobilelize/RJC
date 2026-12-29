package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.bridge.NativeTarget;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Compiles each example with rustc, packages it without a JVM fallback, and compares the packaged
 * run with plain javac output. This is the local gate's evidence that generated native code runs;
 * tests that only inspect generated Rust text do not provide it.
 *
 * A missing Rust toolchain fails the test. {@code -PrjcSkipNative=true} skips it visibly.
 */
@org.junit.jupiter.api.Order(1)
@org.junit.jupiter.api.parallel.Execution(org.junit.jupiter.api.parallel.ExecutionMode.CONCURRENT)
class NativeExecutionTest {
    private static final Path EXAMPLES = Path.of(System.getProperty("rjc.projectRoot"), "examples", "native-jar", "demo", "nativejar");

    /** The generated examples, one native library each, so that these large ones build beside each other. */
    private static Stream<Example> generated() {
        return RustIntrinsic.EXAMPLE_FUNCTIONS.keySet().stream().sorted().map(name -> new Example("values/" + name + ".java",
                "demo.nativejar.values." + name + "App", List.of(), List.of("values/" + name + "App.java"), false));
    }
    private static final String RUST_SLICES = "slices/RustSlices.java";
    private static final String PARTICLES = "Particles.java";
    /** Its source needs Java 21, so it has no plain classes for an older JVM: the output of the plain run here is expected there. */
    private static final String PATTERNS = "arrays/Patterns.java", SHAPES = "shapes/Shapes.java";
    /** With patterns of Java 21, which javac does not compile as plain Java for 17. */
    private static final java.util.Set<String> NEWER = java.util.Set.of(PATTERNS, SHAPES);
    private static final String CALLS = "calls/Calls.java";
    private static final String CHUNK_SUMS = "records/ChunkSums.java";

    record Example(String source, String main, List<String> helpers, List<String> application, boolean allocates) {
        @Override public String toString() { return source; }
    }

    static Stream<Example> examples() {
        // The longest first: the others run beside them.
        return Stream.concat(generated(), Stream.of(
                new Example("PrimitiveFamily.java", "demo.nativejar.PrimitiveFamilyApp", List.of(),
                        List.of("PrimitiveFamilyApp.java"), true),
                new Example("Arithmetic.java", "demo.nativejar.App", List.of("BatchMath.java", "Point.java", "TaggedPoint.java"),
                        List.of("App.java"), true),
                new Example("MixedBoundary.java", "demo.nativejar.MixedBoundaryApp", List.of(),
                        List.of("MixedBoundaryApp.java"), false),
                new Example("values/RustValues.java", "demo.nativejar.values.RustValuesApp", List.of(),
                        List.of("values/RustValuesApp.java"), false),
                new Example("collections/RustVectors.java", "demo.nativejar.collections.RustVectorsApp", List.of(),
                        List.of("collections/RustVectorsApp.java"), false),
                new Example("collections/RustCollections.java", "demo.nativejar.collections.RustCollectionsApp", List.of(),
                        List.of("collections/RustCollectionsApp.java"), false),
                new Example("iterators/RustIterators.java", "demo.nativejar.iterators.RustIteratorsApp", List.of(),
                        List.of("iterators/RustIteratorsApp.java"), false),
                new Example("Guarantees.java", "demo.nativejar.GuaranteesApp", List.of(),
                        List.of("GuaranteesApp.java"), false),
                new Example(RUST_SLICES, "demo.nativejar.slices.RustSlicesApp", List.of(),
                        List.of("slices/RustSlicesApp.java"), false),
                new Example("values/SharedNumbers.java", "demo.nativejar.values.SharedNumbersApp", List.of(), List.of("values/SharedNumbersApp.java"), true),
                new Example("values/FloatCasts.java", "demo.nativejar.values.FloatCastsApp", List.of(), List.of("values/FloatCastsApp.java"), true),
                new Example("records/SharedWorld.java", "demo.nativejar.records.SharedWorldApp",
                        List.of("records/World.java", "records/Settings.java", "records/Body.java", "records/Position.java"), List.of("records/SharedWorldApp.java"), true),
                new Example("records/SharedReading.java", "demo.nativejar.records.SharedReadingApp", List.of("records/Scene.java", "records/Position.java"),
                        List.of("records/SharedReadingApp.java"), true),
                new Example("records/Simulation.java", "demo.nativejar.records.SimulationApp",
                        List.of("records/World.java", "records/Settings.java", "records/Body.java", "records/Position.java"), List.of("records/SimulationApp.java"), true),
                new Example("records/RecordResults.java", "demo.nativejar.records.RecordResultsApp",
                        List.of("records/Mixed.java", "records/Settings.java", "records/Body.java", "records/Position.java"), List.of("records/RecordResultsApp.java"), true),
                new Example("records/RecordChoices.java", "demo.nativejar.records.RecordChoicesApp",
                        List.of("records/Body.java", "records/Position.java", "records/Settings.java", "records/Pair.java"), List.of("records/RecordChoicesApp.java"), true),
                new Example("slices/SliceMethods.java", "demo.nativejar.slices.SliceMethodsApp", List.of(), List.of("slices/SliceMethodsApp.java"), false),
                new Example("values/Places.java", "demo.nativejar.values.PlacesApp", List.of(), List.of("values/PlacesApp.java"), false),
                new Example("slices/LongSlices.java", "demo.nativejar.slices.LongSlicesApp", List.of(), List.of("slices/LongSlicesApp.java"), false),
                new Example("slices/ByteArrays.java", "demo.nativejar.slices.ByteArraysApp", List.of(), List.of("slices/ByteArraysApp.java"), false),
                new Example("collections/Shrinking.java", "demo.nativejar.collections.ShrinkingApp", List.of(), List.of("collections/ShrinkingApp.java"), false),
                new Example("collections/SetOperations.java", "demo.nativejar.collections.SetOperationsApp", List.of(), List.of("collections/SetOperationsApp.java"), false),
                new Example("collections/KeySearch.java", "demo.nativejar.collections.KeySearchApp", List.of(), List.of("collections/KeySearchApp.java"), false),
                new Example("collections/HeapVectors.java", "demo.nativejar.collections.HeapVectorsApp", List.of(), List.of("collections/HeapVectorsApp.java"), false),
                new Example("collections/Splicing.java", "demo.nativejar.collections.SplicingApp", List.of(), List.of("collections/SplicingApp.java"), false),
                new Example("collections/HeapTop.java", "demo.nativejar.collections.HeapTopApp", List.of(), List.of("collections/HeapTopApp.java"), false),
                new Example("iterators/IterForms.java", "demo.nativejar.iterators.IterFormsApp", List.of(), List.of("iterators/IterFormsApp.java"), false),
                new Example("values/TextForms.java", "demo.nativejar.values.TextFormsApp", List.of(), List.of("values/TextFormsApp.java"), false),
                new Example("values/NetForms.java", "demo.nativejar.values.NetFormsApp", List.of(), List.of("values/NetFormsApp.java"), false),
                new Example("values/RcForms.java", "demo.nativejar.values.RcFormsApp", List.of(), List.of("values/RcFormsApp.java"), false),
                new Example("values/RefCellForms.java", "demo.nativejar.values.RefCellFormsApp", List.of(), List.of("values/RefCellFormsApp.java"), false),
                new Example("values/BoxForms.java", "demo.nativejar.values.BoxFormsApp", List.of(), List.of("values/BoxFormsApp.java"), false),
                new Example("values/LockForms.java", "demo.nativejar.values.LockFormsApp", List.of(), List.of("values/LockFormsApp.java"), false),
                new Example("values/OnceForms.java", "demo.nativejar.values.OnceFormsApp", List.of(), List.of("values/OnceFormsApp.java"), false),
                new Example("values/TimeForms.java", "demo.nativejar.values.TimeFormsApp", List.of(), List.of("values/TimeFormsApp.java"), false),
                new Example("values/LayoutForms.java", "demo.nativejar.values.LayoutFormsApp", List.of(), List.of("values/LayoutFormsApp.java"), false),
                new Example("values/ErrorForms.java", "demo.nativejar.values.ErrorFormsApp", List.of(), List.of("values/ErrorFormsApp.java"), false),
                new Example("values/HelperResults.java", "demo.nativejar.values.HelperResultsApp", List.of(), List.of("values/HelperResultsApp.java"), false),
                new Example("files/PathForms.java", "demo.nativejar.files.PathFormsApp", List.of(), List.of("files/PathFormsApp.java"), false),
                new Example("files/StreamForms.java", "demo.nativejar.files.StreamFormsApp", List.of(), List.of("files/StreamFormsApp.java"), false),
                new Example("files/FileForms.java", "demo.nativejar.files.FileFormsApp", List.of(), List.of("files/FileFormsApp.java"), false),
                new Example("net/SocketForms.java", "demo.nativejar.net.SocketFormsApp", List.of(), List.of("net/SocketFormsApp.java"), false),
                new Example("process/ProcessForms.java", "demo.nativejar.process.ProcessFormsApp", List.of(), List.of("process/ProcessFormsApp.java"), false),
                new Example("values/LazyCStrings.java", "demo.nativejar.values.LazyCStringsApp", List.of(), List.of("values/LazyCStringsApp.java"), false),
                new Example("values/Printing.java", "demo.nativejar.values.PrintingApp", List.of(), List.of("values/PrintingApp.java"), false),
                new Example("records/RecordPrinting.java", "demo.nativejar.records.RecordPrintingApp", List.of("records/Pair.java", "records/Flags.java", "records/Tiny.java", "records/Inner.java", "records/Wide.java", "records/Real.java", "records/SmallRecords.java"), List.of("records/RecordPrintingApp.java"), false),
                new Example("iterators/OrderForms.java", "demo.nativejar.iterators.OrderFormsApp", List.of(), List.of("iterators/OrderFormsApp.java"), false),
                new Example("iterators/BackForms.java", "demo.nativejar.iterators.BackFormsApp", List.of(), List.of("iterators/BackFormsApp.java"), false),
                new Example("values/Compared.java", "demo.nativejar.values.ComparedApp", List.of(), List.of("values/ComparedApp.java"), false),
                new Example("values/Hashed.java", "demo.nativejar.values.HashedApp", List.of(), List.of("values/HashedApp.java"), false),
                new Example("collections/MapsOfValues.java", "demo.nativejar.collections.MapsOfValuesApp", List.of(), List.of("collections/MapsOfValuesApp.java"), false),
                new Example("collections/Hashers.java", "demo.nativejar.collections.HashersApp", List.of(), List.of("collections/HashersApp.java"), false),
                new Example("values/Atomics.java", "demo.nativejar.values.AtomicsApp", List.of(), List.of("values/AtomicsApp.java"), false),
                new Example("collections/Disjoint.java", "demo.nativejar.collections.DisjointApp", List.of(), List.of("collections/DisjointApp.java"), false),
                new Example("iterators/FunctionSources.java", "demo.nativejar.iterators.FunctionSourcesApp", List.of(), List.of("iterators/FunctionSourcesApp.java"), false),
                new Example("collections/Collected.java", "demo.nativejar.collections.CollectedApp", List.of(), List.of("collections/CollectedApp.java"), false),
                new Example("slices/SliceArrays.java", "demo.nativejar.slices.SliceArraysApp", List.of(), List.of("slices/SliceArraysApp.java"), false),
                new Example("iterators/TryFolds.java", "demo.nativejar.iterators.TryFoldsApp", List.of(), List.of("iterators/TryFoldsApp.java"), false),
                new Example("values/CoreForms.java", "demo.nativejar.values.CoreFormsApp", List.of(), List.of("values/CoreFormsApp.java"), false),
                new Example("iterators/TextIterators.java", "demo.nativejar.iterators.TextIteratorsApp", List.of(), List.of("iterators/TextIteratorsApp.java"), false),
                new Example("records/SmallRecords.java", "demo.nativejar.records.SmallRecordsApp",
                        List.of("records/Pair.java", "records/Flags.java", "records/Tiny.java", "records/Inner.java", "records/Wide.java", "records/Real.java"), List.of("records/SmallRecordsApp.java"), true),
                new Example("records/SliceSearch.java", "demo.nativejar.records.SliceSearchApp", List.of("records/Body.java", "records/Position.java"),
                        List.of("records/SliceSearchApp.java"), true),
                new Example("records/SliceFunctions.java", "demo.nativejar.records.SliceFunctionsApp", List.of("records/Body.java", "records/Position.java"),
                        List.of("records/SliceFunctionsApp.java"), true),
                new Example("records/SharedBodies.java", "demo.nativejar.records.SharedBodiesApp", List.of("records/Body.java", "records/Position.java", "records/Mixed.java"),
                        List.of("records/SharedBodiesApp.java"), true),
                new Example("sparks/Sparks.java", "demo.nativejar.sparks.SparksApp",
                        List.of("sparks/Spark.java"), List.of("sparks/SparksApp.java", "sparks/Fountain.java"), true),
                new Example("sparks/SparkSelections.java", "demo.nativejar.sparks.SparkSelectionsApp",
                        List.of("sparks/Spark.java"), List.of("sparks/SparkSelectionsApp.java"), true),
                new Example("records/MoteGroups.java", "demo.nativejar.records.MoteGroupsApp",
                        List.of("records/Mote.java"), List.of("records/MoteGroupsApp.java"), true),
                new Example("records/Chasers.java", "demo.nativejar.records.ChasersApp",
                        List.of("records/Chaser.java", "records/Chase.java", "records/Seen.java"), List.of("records/ChasersApp.java"), true),
                new Example("records/Balls.java", "demo.nativejar.records.BallsApp",
                        List.of("records/Ball.java"), List.of("records/BallsApp.java"), true),
                new Example("records/Motions.java", "demo.nativejar.records.MotionsApp",
                        List.of("records/Motion.java", "records/Position.java"), List.of("records/MotionsApp.java"), true),
                new Example("records/StoreBodies.java", "demo.nativejar.records.StoreBodiesApp",
                        List.of("records/Body.java", "records/Position.java"), List.of("records/StoreBodiesApp.java"), true),
                new Example(CHUNK_SUMS, "demo.nativejar.records.ChunkSumsApp",
                        List.of("records/Body.java", "records/Position.java"), List.of("records/ChunkSumsApp.java"), true),
                new Example("records/ColumnBodies.java", "demo.nativejar.records.ColumnBodiesApp",
                        List.of("records/Body.java", "records/Position.java", "records/Mixed.java", "records/ColumnWorld.java"), List.of("records/ColumnBodiesApp.java"), true),
                new Example("arrays/MadeArrays.java", "demo.nativejar.arrays.MadeArraysApp",
                        List.of("arrays/Step.java"), List.of("arrays/MadeArraysApp.java"), false),
                new Example("arrays/Grids.java", "demo.nativejar.arrays.GridsApp",
                        List.of("arrays/Step.java", "arrays/Waves.java"), List.of("arrays/GridsApp.java"), false),
                new Example("arrays/Lent.java", "demo.nativejar.arrays.LentApp",
                        List.of("arrays/Step.java"), List.of("arrays/LentApp.java"), false),
                new Example("arrays/Shelves.java", "demo.nativejar.arrays.ShelvesApp",
                        List.of(), List.of("arrays/ShelvesApp.java"), false),
                new Example("values/Switches.java", "demo.nativejar.values.SwitchesApp", List.of(), List.of("values/SwitchesApp.java"), false),
                new Example(CALLS, "demo.nativejar.calls.CallsApp",
                        List.of("calls/Counter.java", "calls/Place.java"), List.of("calls/CallsApp.java", "calls/Game.java"), true),
                new Example("values/Joins.java", "demo.nativejar.values.JoinsApp", List.of("values/Tag.java"), List.of("values/JoinsApp.java"), false),
                new Example("values/Throws.java", "demo.nativejar.values.ThrowsApp", List.of(), List.of("values/ThrowsApp.java"), false),
                new Example("values/Catches.java", "demo.nativejar.values.CatchesApp", List.of("values/Throws.java"), List.of("values/CatchesApp.java"), false),
                new Example("values/Guarded.java", "demo.nativejar.values.GuardedApp", List.of(), List.of("values/GuardedApp.java"), false),
                new Example("shapes/Pile.java", "demo.nativejar.shapes.PileApp", List.of("shapes/Shape.java", "shapes/Circle.java", "shapes/Box.java", "shapes/Dot.java"),
                        List.of("shapes/PileApp.java"), false),
                new Example(SHAPES, "demo.nativejar.shapes.ShapesApp", List.of("shapes/Shape.java", "shapes/Circle.java", "shapes/Box.java", "shapes/Dot.java"),
                        List.of("shapes/ShapesApp.java"), true),
                new Example("values/Desk.java", "demo.nativejar.values.DeskApp", List.of(), List.of("values/DeskApp.java"), false),
                new Example("values/Shop.java", "demo.nativejar.values.ShopApp", List.of(), List.of("values/ShopApp.java"), true),
                new Example("values/Purse.java", "demo.nativejar.values.PurseApp", List.of(), List.of("values/PurseApp.java"), false),
                new Example(PATTERNS, "demo.nativejar.arrays.PatternsApp",
                        List.of("arrays/Step.java", "arrays/Mark.java"), List.of("arrays/PatternsApp.java"), false),
                new Example("arrays/Handed.java", "demo.nativejar.arrays.HandedApp",
                        List.of("arrays/Step.java", "arrays/Mark.java", "arrays/Maze.java"), List.of("arrays/HandedApp.java"), false),
                new Example("arrays/Plain.java", "demo.nativejar.arrays.PlainApp",
                        List.of("arrays/Step.java", "arrays/Ledger.java"), List.of("arrays/PlainApp.java"), true),
                new Example(PARTICLES, "demo.nativejar.ParticlesApp", List.of("Tally.java"),
                        List.of("ParticlesApp.java"), false))
                // -PrjcExamples=Printing,MixedBoundary runs only the examples whose source names contain one of these words.
                .filter(example -> System.getProperty("rjc.examples", "").isBlank()
                        || java.util.Arrays.stream(System.getProperty("rjc.examples").split(",")).anyMatch(example.source()::contains)));
    }

    @ParameterizedTest
    @MethodSource("examples")
    void packagedNativeRunMatchesPlainJava(Example example, @TempDir Path directory) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path source = EXAMPLES.resolve(example.source());
        List<Path> helpers = example.helpers().stream().map(EXAMPLES::resolve).toList();
        List<Path> application = example.application().stream().map(EXAMPLES::resolve).toList();

        Path plain = Files.createDirectory(directory.resolve("plain"));
        String runtime = Path.of(dev.rjc.runtime.Jvm.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        var javac = new ArrayList<>(List.of(tool("javac"), "-cp", runtime, "-d", plain.toString(), source.toString()));
        helpers.forEach(path -> javac.add(path.toString()));
        application.forEach(path -> javac.add(path.toString()));
        compile(javac);
        String expected = run(directory, 0, List.of(tool("java"), "-Xverify:all", "-cp", plain + java.io.File.pathSeparator + runtime, example.main()));
        assertFalse(expected.isBlank(), "the example must report its own checks");

        // One JAR for both boundaries, built for Java 8, serves every run below: the JVM of this test
        // (Java 22 or later) binds it through the foreign-function API, the older JVMs through JNI.
        // Building it once per example keeps rustc to one compilation of each library.
        Path jar = NativeJarPackager.build(source, directory.resolve("packaged"), System.getProperty("rjc.rustc", ""),
                List.of(host), example.main(), false, helpers, application, NativeJarPackager.BOTH, 8);
        try (var packaged = new java.util.jar.JarFile(jar.toFile())) {
            assertTrue(packaged.stream().anyMatch(entry -> entry.getName().endsWith(host.libraryName())),
                    "the JAR must contain the host native library");
        }
        // The runs below are independent of each other: they start side by side.
        var checks = new Checks();
        try {
            checkRuns(example, directory, host, source, helpers, application, plain, runtime, expected, jar, checks);
        } finally {
            checks.finish();
        }
    }

    /** Checks that run beside each other on a few threads of their own; {@link #finish} waits for all and reports every failure. */
    private static final class Checks {
        private static final java.util.concurrent.ExecutorService THREADS = java.util.concurrent.Executors.newFixedThreadPool(
                Math.max(1, Runtime.getRuntime().availableProcessors() / 2), work -> {
                    var thread = new Thread(work, "example-run");
                    thread.setDaemon(true);
                    return thread;
                });
        private final List<java.util.concurrent.Future<?>> started = new ArrayList<>();

        void add(org.junit.jupiter.api.function.Executable check) {
            started.add(THREADS.submit(() -> {
                try {
                    check.execute();
                    return null;
                } catch (Error | Exception failure) {
                    throw failure;
                } catch (Throwable failure) {
                    throw new AssertionError(failure);
                }
            }));
        }

        void finish() {
            org.junit.jupiter.api.Assertions.assertAll(started.stream().map(check -> () -> {
                try {
                    check.get();
                } catch (java.util.concurrent.ExecutionException failure) {
                    throw failure.getCause();
                }
            }));
        }
    }

    private static void checkRuns(Example example, Path directory, NativeTarget host, Path source, List<Path> helpers,
                                  List<Path> application, Path plain, String runtime, String expected, Path jar, Checks checks)
            throws Exception {
        // There is no JVM fallback, so a native library that fails to load fails this run.
        checks.add(() -> assertEquals(expected, run(directory, 0, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-Xverify:all",
                "-jar", jar.toString()))));
        // The same program as one JAR for both boundaries. A Java 21 JVM, which has no foreign-function
        // API, uses the JNI binding class; a later JVM uses the one under META-INF/versions/22.
        String java21 = System.getProperty("rjc.java21", "");
        assertTrue(Files.isRegularFile(Path.of(java21)), "a Java 21 launcher is required for the JNI boundary: " + java21);
        {
            Path jni = jar;
            // The JAR is built for Java 8. On each older JVM the program is compared with itself on
            // that JVM without native code: the JDK's own text of a float changed in Java 19. The plain
            // classes are compiled for Java 17 and, for Java 8 and 11, rewritten as the packager does.
            Path plain17 = Files.createDirectory(directory.resolve("plain17"));
            var javac17 = new ArrayList<>(List.of(tool("javac"), "--release", "17", "-XDstringConcat=inline", "-cp", runtime,
                    "-d", plain17.toString(), source.toString()));
            helpers.forEach(path -> javac17.add(path.toString()));
            application.forEach(path -> javac17.add(path.toString()));
            boolean newer = NEWER.contains(example.source());
            if (!newer) compile(javac17);
            for (int version : List.of(8, 11, 17)) {
                checks.add(() -> {
                    String java = System.getProperty("rjc.java" + version, "");
                    if (java.equals("skip")) {
                        System.out.println("NOT RUN: Java " + version + " runs of " + example.source() + " skipped by -PrjcSkipJava" + version + "=true");
                        return;
                    }
                    assertTrue(Files.isRegularFile(Path.of(java)), "a Java " + version + " launcher is required for the JNI boundary: " + java);
                    Path plainThere = plain17;
                    if (version < 17 && !newer) {
                        plainThere = Files.createDirectory(directory.resolve("plain" + version));
                        copyClasses(plain17, plainThere);
                        NativeJarPackager.downgrade(version, List.of(plainThere));
                    }
                    String classPath = plainThere + PATH_SEPARATOR + runtimeFor(version, runtime);
                    String expectedThere = newer ? expected : run(directory, 0, List.of(java, "-Xverify:all", "-cp", classPath, example.main()));
                    assertFalse(expectedThere.isBlank());
                    String nativeThere = run(directory, 0, List.of(java, "-Xverify:all", "-Drjc.native.profileStartup=true", "-jar", jni.toString()));
                    assertTrue(nativeThere.contains("rjc-native-startup jni-library level=" + System.getProperty("rjc.expectedCpuLevel", "3")),
                            nativeThere);
                    assertEquals(expectedThere.lines().toList(),
                            nativeThere.lines().filter(line -> !line.startsWith("rjc-native-startup")).toList(), "Java " + version);
                    if (example.source().equals(PARTICLES)) {
                        // Before Java 19 there is no WrongThreadException.
                        assertEquals("java.lang.IllegalStateException: a native object is used only by the thread that created it",
                                run(directory, 0, List.of(java, "-jar", jni.toString(), "thread")).strip(), "Java " + version);
                        assertTrue(run(directory, 1, List.of(java, "-jar", jni.toString(), "closed"))
                                .contains("IllegalStateException: the native object is closed"), "Java " + version);
                    }
                });
            }
            try (var packaged = new java.util.jar.JarFile(jni.toFile())) {
                assertEquals("8", packaged.getManifest().getMainAttributes().getValue("RJC-Java-Release"));
                assertEquals("both", packaged.getManifest().getMainAttributes().getValue("RJC-Boundary"));
                assertEquals("true", packaged.getManifest().getMainAttributes().getValue("Multi-Release"));
                assertTrue(packaged.getEntry("dev/rjc/runtime/bridge/PackagedNative.class") == null,
                        "a Java 21 JVM sees no class that needs the foreign-function API");
                assertTrue(packaged.getEntry("META-INF/versions/22/dev/rjc/runtime/bridge/PackagedNative.class") != null);
            }
            // On the JVM of this test (Java 22 or later) the same JAR binds through the foreign-function API.
            checks.add(() -> {
                String later = run(directory, 0, List.of(tool("java"), "-Drjc.native.profileStartup=true", "-jar", jni.toString()));
                assertTrue(later.contains("rjc-native-startup library-load-and-ffm-lookup"), later);
                assertFalse(later.contains("jni-library"), later);
                assertEquals(expected.lines().toList(), later.lines().filter(line -> !line.startsWith("rjc-native-startup")).toList());
            });
            if (example.source().equals(CALLS)) {
                // Java that native code calls cannot use what that native code works on, with either boundary.
                for (String java : List.of(tool("java"), System.getProperty("rjc.java21"))) {
                    checks.add(() -> {
                        var lines = run(directory, 0, List.of(java, "-jar", jni.toString(), "misuse")).lines().toList();
                        assertEquals(16, lines.size(), lines::toString);
                        for (int kind = 1; kind <= 8; kind++) {
                            assertEquals(kind + " java.lang.IllegalStateException: a native call that is still running uses this "
                                    + (kind <= 3 ? "native object" : "shared array"), lines.get(2 * kind - 2));
                            assertEquals("then true true", lines.get(2 * kind - 1));
                        }
                    });
                }
                // The JVM checks every use of JNI. Java 21 has no complaints of its own.
                checks.add(() -> assertEquals(expected.lines().toList(),
                        run(directory, 0, List.of(System.getProperty("rjc.java21"), "-Xcheck:jni", "-jar", jni.toString())).lines().toList()));
            }
            if (example.source().equals("MixedBoundary.java")) {
                // A JAR for the foreign-function boundary alone, as the default build makes it.
                Path ffm = NativeJarPackager.build(source, directory.resolve("packaged-ffm-only"), System.getProperty("rjc.rustc", ""),
                        List.of(host), example.main(), false, helpers, application);
                try (var packaged = new java.util.jar.JarFile(ffm.toFile())) {
                    assertEquals("ffm", packaged.getManifest().getMainAttributes().getValue("RJC-Boundary"));
                    assertTrue(packaged.getEntry("dev/rjc/runtime/bridge/PackagedNative.class") != null);
                    assertTrue(packaged.getManifest().getMainAttributes().getValue("Multi-Release") == null);
                }
                checks.add(() -> assertEquals(expected, run(directory, 0, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-Xverify:all",
                        "-jar", ffm.toString()))));
                // A JAR for the JNI boundary alone has nothing of the other one.
                Path only = NativeJarPackager.build(source, directory.resolve("packaged-jni-only"), System.getProperty("rjc.rustc", ""),
                        List.of(host), example.main(), false, helpers, application, NativeJarPackager.JNI);
                try (var packaged = new java.util.jar.JarFile(only.toFile())) {
                    assertEquals("jni", packaged.getManifest().getMainAttributes().getValue("RJC-Boundary"));
                    assertTrue(packaged.stream().noneMatch(entry -> entry.getName().endsWith("PackagedNative.class")),
                            "a JNI native JAR carries no class that needs the foreign-function API");
                }
                checks.add(() -> assertEquals(expected, run(directory, 0, List.of(java21, "-Xverify:all", "-jar", only.toString()))));
            }
            checks.add(() -> assertEquals(expected, run(directory, 0, List.of(java21, "-Xverify:all", "-jar", jni.toString()))));
            if (host.advancedResource() != null) {
                // The run above used the library the processor allows. The binding class requires that
                // the x86-64-v3 library, once loaded, answers its calls; here the choice is reported.
                try (var packaged = new java.util.jar.JarFile(jni.toFile())) {
                    assertTrue(packaged.getJarEntry(host.advancedResource()) != null, "the JNI JAR must contain the x86-64-v3 library");
                }
                checks.add(() -> {
                    String chosen = run(directory, 0, List.of(java21, "-Drjc.native.profileStartup=true", "-jar", jni.toString()));
                    assertTrue(chosen.contains("rjc-native-startup jni-library level=" + System.getProperty("rjc.expectedCpuLevel", "3")), chosen);
                });
                checks.add(() -> {
                    String held = run(directory, 0, List.of(java21, "-Drjc.native.profileStartup=true", "-Drjc.native.cpuLevel=baseline",
                            "-jar", jni.toString()));
                    assertTrue(held.contains("rjc-native-startup jni-library level=1"), held);
                    assertEquals(expected.lines().toList(), held.lines().filter(line -> !line.startsWith("rjc-native-startup")).toList());
                });
            }
            if (example.source().equals("slices/LongSlices.java")) {
                for (String micros : List.of("1000000", "0")) {
                    checks.add(() -> assertEquals(expected, run(directory, 0, List.of(java21, "-Drjc.native.lendMicros=" + micros, "-jar", jni.toString()))));
                }
            }
            if (example.source().equals(RUST_SLICES) || example.source().equals(PARTICLES)) {
                // Arrays copied instead of lent.
                checks.add(() -> assertEquals(expected, run(directory, 0, List.of(java21, "-Drjc.native.borrowLimitElements=0", "-jar", jni.toString()))));
            }
            if (example.source().equals(RUST_SLICES)) {
                checks.add(() -> assertTrue(run(directory, 1, List.of(java21, "-jar", jni.toString(), "overlap"))
                        .contains("IllegalArgumentException: a slice that native code may write overlaps another slice argument")));
                checks.add(() -> assertTrue(run(directory, 1, List.of(java21, "-jar", jni.toString(), "unequal")).contains("dev.rjc.rust.Panic")));
            }
            if (example.source().equals(PARTICLES)) {
                checks.add(() -> assertTrue(run(directory, 1, List.of(java21, "-jar", jni.toString(), "closed"))
                        .contains("IllegalStateException: the native object is closed")));
                checks.add(() -> assertEquals("java.lang.WrongThreadException: a native object is used only by the thread that created it",
                        run(directory, 0, List.of(java21, "-jar", jni.toString(), "thread")).strip()));
                checks.add(() -> assertTrue(run(directory, 1, List.of(java21, "-jar", jni.toString(), "twice"))
                        .contains("IllegalArgumentException: a native object is passed twice to one native call")));
            }
        }
        if (example.source().equals("values/RustScalars.java")) {
            // An int that is no Rust char is refused on the JVM, and in native code before the Rust
            // function runs, through either boundary.
            var refused = java.util.Collections.nCopies(4, "panic panic");
            checks.add(() -> assertEquals(refused, run(directory, 0, List.of(tool("java"), "-cp", plain + java.io.File.pathSeparator + runtime,
                    example.main(), "nochar")).lines().toList()));
            checks.add(() -> assertEquals(refused, run(directory, 0, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-jar", jar.toString(),
                    "nochar")).lines().toList()));
            checks.add(() -> assertEquals(refused, run(directory, 0, List.of(java21, "-jar", jar.toString(), "nochar")).lines().toList()));
        }
        if (example.source().equals("values/RustIntegers.java")) {
            // A String with an unpaired surrogate is no Rust str: refused on the JVM, and by both
            // bindings before native code runs.
            var noStr = java.util.Collections.nCopies(4, "refused");
            checks.add(() -> assertEquals(noStr, run(directory, 0, List.of(tool("java"), "-cp", plain + java.io.File.pathSeparator + runtime,
                    example.main(), "nostr")).lines().toList()));
            checks.add(() -> assertEquals(noStr, run(directory, 0, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-jar", jar.toString(),
                    "nostr")).lines().toList()));
            checks.add(() -> assertEquals(noStr, run(directory, 0, List.of(java21, "-jar", jar.toString(), "nostr")).lines().toList()));
        }
        Integer probed = RustIntrinsic.EXAMPLE_FUNCTIONS.get(source.getFileName().toString().replace(".java", ""));
        if (probed != null) {
            // The native run above printed the same lines, so this compares native code with rustc's own results.
            var printed = expected.lines().toList();
            var functions = printed.stream().map(line -> line.substring(0, line.indexOf('\t'))).collect(java.util.stream.Collectors.toSet());
            var rustc = Files.readAllLines(Path.of(System.getProperty("rjc.projectRoot"),
                            "runtime/src/test/resources/dev/rjc/rust/rust-families.tsv")).stream()
                    .filter(line -> functions.contains(line.substring(0, line.indexOf('\t')))).toList();
            assertEquals(probed, functions.size(), "every probed native Rust function must run");
            assertEquals(rustc, printed);
        }
        if (host.advancedResource() != null) {
            // The run above chose the library by the processor; this one is held to the baseline library.
            try (var packaged = new java.util.jar.JarFile(jar.toFile())) {
                assertTrue(packaged.getJarEntry(host.advancedResource()) != null, "the JAR must contain the x86-64-v3 library");
            }
            checks.add(() -> assertEquals(expected, run(directory, 0, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED",
                    "-Drjc.native.cpuLevel=baseline", "-jar", jar.toString()))));
        }
        if (example.source().equals(PARTICLES)) {
            // A native object is gone after close() and belongs to the thread that made it. On the JVM
            // the same class is an ordinary object, so both calls answer.
            for (String rule : List.of("closed", "thread")) {
                checks.add(() -> assertEquals("3", run(directory, 0, List.of(tool("java"), "-cp", plain + java.io.File.pathSeparator + runtime,
                        example.main(), rule)).strip()));
            }
            checks.add(() -> assertTrue(run(directory, 1, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-jar", jar.toString(),
                    "closed")).contains("IllegalStateException: the native object is closed")));
            checks.add(() -> assertEquals("java.lang.WrongThreadException: a native object is used only by the thread that created it",
                    run(directory, 0, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-jar", jar.toString(),
                            "thread")).strip()));
        }
        if (example.source().equals(PARTICLES)) {
            // An object as its own argument: fine on the JVM, refused before native code runs.
            checks.add(() -> assertEquals("9", run(directory, 0, List.of(tool("java"), "-cp", plain + java.io.File.pathSeparator + runtime,
                    example.main(), "twice")).strip()));
            checks.add(() -> assertTrue(run(directory, 1, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-jar", jar.toString(),
                    "twice")).contains("IllegalArgumentException: a native object is passed twice to one native call")));
        }
        if (example.source().equals("slices/LongSlices.java")) {
            // Lent from the second long call on, and never lent when long: the same output as above.
            for (String micros : List.of("1000000", "0")) {
                checks.add(() -> assertEquals(expected, run(directory, 0, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED",
                        "-Drjc.native.lendMicros=" + micros, "-jar", jar.toString()))));
            }
        }
        if (example.source().equals(RUST_SLICES)) {
            // The run above lent the short arrays in place. With the limit at 0 every array is copied.
            checks.add(() -> assertEquals(expected, run(directory, 0, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED",
                    "-Drjc.native.borrowLimitElements=0", "-jar", jar.toString()))));
            // Two slices of one array, one of them writable: fine on the JVM, refused before native code runs.
            checks.add(() -> assertEquals("4", run(directory, 0, List.of(tool("java"), "-cp", plain + java.io.File.pathSeparator + runtime,
                    example.main(), "overlap")).strip()));
            checks.add(() -> assertTrue(run(directory, 1, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-jar", jar.toString(),
                    "overlap")).contains("IllegalArgumentException: a slice that native code may write overlaps another slice argument")));
            // Slices of different lengths for @SameLength: not checked on the JVM, refused where the native method starts.
            checks.add(() -> assertEquals("14", run(directory, 0, List.of(tool("java"), "-cp", plain + java.io.File.pathSeparator + runtime,
                    example.main(), "unequal")).strip()));
            checks.add(() -> assertTrue(run(directory, 1, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-jar", jar.toString(),
                    "unequal")).contains("dev.rjc.rust.Panic")));
        }
        if (example.source().equals(CHUNK_SUMS)) {
            // 10 chunks of 64 rows, 5 refreshes: natively an unchanged chunk keeps its sum (10 + 0 + 1 + 2 + 10); on the JVM the
            // work is not proven pure, and every chunk is computed every time.
            checks.add(() -> assertTrue(run(directory, 0, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-jar", jar.toString(),
                    "reuse")).contains("reuses true computed 23")));
            if (!java21.isBlank()) {
                checks.add(() -> assertTrue(run(directory, 0, List.of(java21, "-jar", jar.toString(), "reuse")).contains("reuses true computed 23")));
            }
            checks.add(() -> assertTrue(run(directory, 0, List.of(tool("java"), "-cp", plain + java.io.File.pathSeparator + runtime,
                    example.main(), "reuse")).contains("reuses false computed 50")));
        }
        // Without a native memory budget an allocating kernel fails. It does not run the authored Java body.
        for (var starved : List.of(
                List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-Drjc.native.memoryBudgetBytes=0", "-jar", jar.toString()),
                List.of(java21, "-Drjc.native.memoryBudgetBytes=0", "-jar", jar.toString()))) {
            if (example.allocates()) {
                checks.add(() -> assertTrue(run(directory, 1, starved).contains("java.lang.OutOfMemoryError: RJC native memory budget exceeded")));
            } else {
                checks.add(() -> assertEquals(expected, run(directory, 0, starved)));
            }
        }
    }

    /** A slice is a real borrow in native code: using it after the vector changed is rustc's error, and the build fails. */
    @org.junit.jupiter.api.Test
    void aViewUsedAfterItsVectorChangesFailsTheBuild(@TempDir Path directory) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path source = Files.writeString(directory.resolve("Stale.java"), """
                import dev.rjc.rust.primitive.slice.SliceI32;
                import dev.rjc.rust.alloc.vec.VecI32;
                public final class Stale {
                    public static long stale(int x) {
                        VecI32 values = new VecI32();
                        values.push(x);
                        SliceI32 view = values.asSlice();
                        values.push(x);
                        return view.len();
                    }
                }
                """);
        Path app = Files.writeString(directory.resolve("StaleApp.java"), """
                public final class StaleApp {
                    public static void main(String[] args) { System.out.println(Stale.stale(1)); }
                }
                """);
        var failure = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> NativeJarPackager.build(source, directory.resolve("packaged"), System.getProperty("rjc.rustc", ""),
                        List.of(host), "StaleApp", false, List.of(), List.of(app)));
        assertTrue(failure.getMessage().contains("E0502"), failure::getMessage);
    }

    /**
     * A map entry and its Place are real borrows of the map in native code: changing the map while
     * the Place lives is rustc's error, and the build fails.
     */
    @org.junit.jupiter.api.Test
    void aPlaceUsedAfterItsMapChangesFailsTheBuild(@TempDir Path directory) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path source = Files.writeString(directory.resolve("StaleEntry.java"), """
                import dev.rjc.runtime.Place;
                import dev.rjc.rust.std.collections.hash_map.HashMapI32;
                public final class StaleEntry {
                    public static long stale(int x) {
                        HashMapI32<Long> counts = new HashMapI32<>();
                        Place<Long> slot = counts.entry(x).orInsert(0L);
                        counts.insert(x + 1, 5L);
                        slot.set(slot.get() + 1);
                        return counts.len();
                    }
                }
                """);
        Path app = Files.writeString(directory.resolve("StaleEntryApp.java"), """
                public final class StaleEntryApp {
                    public static void main(String[] args) { System.out.println(StaleEntry.stale(1)); }
                }
                """);
        var failure = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> NativeJarPackager.build(source, directory.resolve("packaged"), System.getProperty("rjc.rustc", ""),
                        List.of(host), "StaleEntryApp", false, List.of(), List.of(app)));
        assertTrue(failure.getMessage().contains("E0499"), failure::getMessage);
    }

    /** A lambda that keeps a borrow of a vector while the vector is used is rustc's error. */
    @org.junit.jupiter.api.Test
    void aLambdaThatHoldsAVectorWhileItIsUsedFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                VecI32 out = new VecI32();
                var watched = values.asSlice().iter().inspect(v -> out.push(v));
                out.push(1);
                return watched.count() + out.len();""");
        assertTrue(failure.getMessage().contains("E0499"), failure::getMessage);
    }

    /** A vector changed while its ExtractIf, which borrows it and holds the function, still lives is rustc's error. */
    @org.junit.jupiter.api.Test
    void anExtractIfUsedAfterItsVectorChangesFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                dev.rjc.rust.alloc.vec.VecExtractIf<Integer> taken = values.extractIf(new dev.rjc.rust.primitive.Tuple2<>(
                        dev.rjc.rust.core.ops.Bound.unbounded(), dev.rjc.rust.core.ops.Bound.unbounded()), p -> p.get() > 0);
                values.push(3);
                return taken.next().unwrapOr(0) + values.len();""");
        assertTrue(failure.getMessage().contains("E0499"), failure::getMessage);
    }

    /** A lambda takes a copy of the array it reads when it may run after its method part: wrong once the array changes. */
    @org.junit.jupiter.api.Test
    void aLaterLambdaThatReadsAChangingArrayFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                int[] seen = {0};
                return values.asSlice().iter().flatMap(v -> {
                    seen[0]++;
                    return dev.rjc.rust.core.option.Option.some(v).iter().map(held -> held + seen[0]);
                }).count();""");
        assertTrue(failure.getMessage().contains("reads the array seen and may run later"), failure::getMessage);
    }

    /** A function held in a variable has no native form: native code has no function values. */
    @org.junit.jupiter.api.Test
    void aFunctionHeldInAVariableFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                java.util.function.Predicate<Integer> wanted = v -> v > 0;
                return values.asSlice().iter().filter(wanted).count();""");
        assertTrue(failure.getMessage().contains("could not be compiled to native code"), failure::getMessage);
    }

    /** A method reference to a method that is neither of the program nor of a library with native forms has none. */
    @org.junit.jupiter.api.Test
    void aMethodReferenceToAJdkMethodFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, "return values.asSlice().iter().map(java.util.Objects::hashCode).count();");
        assertTrue(failure.getMessage().contains("names a static method of the program or a Rust library function"), failure::getMessage);
    }

    /** Rust's skip takes the iterator. In native code the Java local is moved too: a later use is rustc's error. */
    @org.junit.jupiter.api.Test
    void anIteratorUsedAfterAnAdapterTookItFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                dev.rjc.rust.core.slice.iter.IterI32 items = values.asSlice().iter();
                long rest = items.skip(1L).count();
                return rest + items.count();""");
        assertTrue(failure.getMessage().contains("E0382"), failure::getMessage);
    }

    /** Rust's into_iter takes the vector. In native code a later use of the vector is rustc's error. */
    @org.junit.jupiter.api.Test
    void aVectorUsedAfterIntoIterTookItFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                dev.rjc.rust.alloc.vec.IntoIterI32 items = values.intoIter();
                return items.count() + values.len();""");
        assertTrue(failure.getMessage().contains("E0382"), failure::getMessage);
    }

    @org.junit.jupiter.api.Test
    void aStringUsedAfterIntoBytesTookItFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                var text = new dev.rjc.rust.alloc.string.RustString();
                text.push(x);
                var bytes = text.intoBytes();
                return bytes.len() + text.len();""");
        assertTrue(failure.getMessage().contains("E0382"), failure::getMessage);
    }

    @org.junit.jupiter.api.Test
    void aMapUsedAfterIntoValuesTookItFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                var map = new dev.rjc.rust.std.collections.hash_map.HashMapU32<Long>();
                map.insert(x, 4L);
                var items = map.intoValues();
                return items.len() + map.len();""");
        assertTrue(failure.getMessage().contains("E0382"), failure::getMessage);
    }

    @org.junit.jupiter.api.Test
    void aMutableChunkUsedAfterItsVectorChangesFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                var chunks = values.asMutSlice().chunksMut(1);
                var chunk = chunks.next().unwrap();
                values.push(3);
                chunk.set(0, x);
                return values.len();""");
        assertTrue(failure.getMessage().contains("E0499"), failure::getMessage);
    }

    @org.junit.jupiter.api.Test
    void anExactChunkIteratorUsedAfterIntoRemainderFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                var chunks = values.asMutSlice().rchunksExactMut(1);
                var remainder = chunks.intoRemainder();
                return chunks.count() + remainder.len();""");
        assertTrue(failure.getMessage().contains("E0382"), failure::getMessage);
    }

    /**
     * A slice iterator yields references and a range yields values. Java sees Integer for both;
     * Rust does not chain them, so the native build fails. copied() makes the items values.
     */
    @org.junit.jupiter.api.Test
    void chainingReferencesWithValuesFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory,
                "return values.asSlice().iter().chain(new dev.rjc.rust.core.ops.range.RangeI32(0, 3)).count();");
        assertTrue(failure.getMessage().contains("E0271"), failure::getMessage);
    }

    /** A Place is a real &mut in native code: what it points into may not change while it lives. */
    @org.junit.jupiter.api.Test
    void aPlaceOfAnElementUsedAfterItsVectorChangesFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                var first = values.asMutSlice().firstMut().unwrap();
                values.push(3);
                first.set(x);
                return values.len();""");
        assertTrue(failure.getMessage().contains("E0499"), failure::getMessage);
    }

    /** Rust's filter lends its closure a &Item; a Place is no Copy value that could be read out of it. */
    @org.junit.jupiter.api.Test
    void filteringPlacesFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, "return values.asMutSlice().iterMut().filter(place -> place.get() > 0).count();");
        assertTrue(failure.getMessage().contains("E0277"), failure::getMessage);
    }

    /** The two halves of split_at_mut are separate borrows; the same half twice is not. */
    @org.junit.jupiter.api.Test
    void oneHalfBorrowedTwiceFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                var halves = values.asMutSlice().splitAtMut(1);
                var left = halves._0();
                var again = halves._0();
                left.set(0, x);
                again.set(0, x);
                return values.len();""");
        assertTrue(failure.getMessage().contains("E0499"), failure::getMessage);
    }

    /** A mutable view of an array and the array itself are one storage: rustc refuses a use that overlaps. */
    @org.junit.jupiter.api.Test
    void anArrayWrittenBesideItsMutableViewFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                int[] own = {1, 2};
                var view = dev.rjc.rust.primitive.slice.SliceMutI32.of(own);
                own[0] = 5;
                view.set(0, x);
                return own[0];""");
        assertTrue(failure.getMessage().contains("E0499"), failure::getMessage);
    }

    @org.junit.jupiter.api.Test
    void aReplacedElementUsedByItsOldNameFailsTheBuild(@TempDir Path directory) {
        // Java's name still has the old vector; native code has dropped it.
        var replaced = iteratorBuildFailure(directory, """
                VecI32[] all = {new VecI32(), new VecI32()};
                VecI32 old = all[0];
                all[0] = new VecI32();
                old.push(x);
                return all.length;""");
        assertTrue(replaced.getMessage().contains("E0499"), replaced::getMessage);
        var given = iteratorBuildFailure(directory, """
                VecI32 named = new VecI32();
                VecI32[] all = {named};
                named.push(x);
                return all.length;""");
        assertTrue(given.getMessage().contains("E0382"), given::getMessage);
    }

    /** Java gives the array a second name; in native code the first one ends, so a use of both is rustc's error. */
    @org.junit.jupiter.api.Test
    void anArrayUsedAfterAnotherVariableTookItFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                int[] first = new int[x];
                int[] second = first;
                second[0] = 5;
                return first[0];""");
        assertTrue(failure.getMessage().contains("E0382"), failure::getMessage);
    }

    /** A local that names a row and writes it borrows the array of arrays: nothing else uses the array until its last use. */
    @org.junit.jupiter.api.Test
    void anArrayOfArraysUsedBesideAWrittenRowFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                int[][] all = new int[x][x];
                int[] row = all[0];
                all[0] = new int[] {7};
                row[0] = 5;
                return all[0][0];""");
        assertTrue(failure.getMessage().contains("E0499") || failure.getMessage().contains("E0506"), failure::getMessage);
    }

    /** A lazy iterator whose lambda reads an array borrows it; Java would show the iterator the later write. */
    @org.junit.jupiter.api.Test
    void anArrayWrittenWhileALambdaReadsItFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                int[] own = {x, 2};
                var items = values.asSlice().iter().map(value -> value + own[0]);
                own[0] = 50;
                return items.next().unwrap();""");
        assertTrue(failure.getMessage().contains("E0502") || failure.getMessage().contains("E0506"), failure::getMessage);
    }

    /** rustc accepts every function of the native table, also those that no example calls. */
    @org.junit.jupiter.api.Test
    void everyNativeRustFunctionCompiles(@TempDir Path directory) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        Path source = Files.writeString(directory.resolve("Nothing.java"),
                "public final class Nothing { public static long one(int x) { "
                + "var values = new dev.rjc.rust.alloc.vec.VecI32(); values.push(x); return values.len(); } }");
        String made = RustKernelEmitter.translate(source, true).rust();
        var rust = new StringBuilder(made).append(RustRegionSource.SEARCH);
        var written = new java.util.HashSet<String>();
        for (var row : RustIntrinsic.values()) {
            // The translation already holds what its method calls, and the item trait once.
            if (row.rustSource.isEmpty() || made.contains(row.rustSource.strip())) continue;
            // The hasher of a library without FastState has the names of the other, <state>: a library holds one of them.
            if (row.javaName.equals("<plain>")) continue;
            if (written.add(row.rustName)) rust.append(row.rustSource).append('\n');
        }
        assertTrue(written.size() > 8000, "the table is read");
        Path all = Files.writeString(directory.resolve("all.rs"), rust);
        String rustc = System.getProperty("rjc.rustc", "");
        if (rustc.isBlank()) rustc = run(directory, 0, List.of("rustup", "which", "--toolchain", "stable", "rustc")).strip();
        run(directory, 0, List.of(rustc, "--edition=2021", "--crate-type=lib", "--emit=metadata", "-A", "warnings",
                "-o", directory.resolve("all.rmeta").toString(), all.toString()));
    }

    /** A function that only reads takes a shared borrow, which a live iterator allows; a change does not. */
    @org.junit.jupiter.api.Test
    void aSetChangedWhileASetOperationReadsItFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                var left = new dev.rjc.rust.alloc.collections.btree_set.BTreeSetI32();
                var right = new dev.rjc.rust.alloc.collections.btree_set.BTreeSetI32();
                var union = left.union(right);
                long before = right.len();
                right.insert(x);
                return before + union.count();
                """);
        assertTrue(failure.getMessage().contains("E0502"), failure.getMessage());
        // The only error: reading right.len() beside the iterator is allowed.
        assertEquals(1, failure.getMessage().split("error\\[E", -1).length - 1, failure.getMessage());
    }

    /** into_vec takes the heap by value: the plain Java class leaves it empty, native code refuses a later use. */
    @org.junit.jupiter.api.Test
    void aHeapUsedAfterItBecameAVecFailsTheBuild(@TempDir Path directory) {
        var failure = iteratorBuildFailure(directory, """
                var heap = new dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapI32();
                heap.push(x);
                var moved = heap.intoVec();
                return moved.len() + heap.len();
                """);
        assertTrue(failure.getMessage().contains("E0382"), failure.getMessage());
    }

    /**
     * The shrinking functions against std's own: equal elements, capacity and, for a deque, halves.
     * With an allocator that refuses, they report it and the collection is as before; std aborts there.
     */
    @org.junit.jupiter.api.Test
    void shrinkingMatchesStdAndSurvivesAFailedAllocation(@TempDir Path directory) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        Path source = Files.writeString(directory.resolve("Nothing.java"), "public final class Nothing { "
                + "public static int one(int x) { return dev.rjc.rust.primitive.I32.add(x, 1); } }");
        var rust = new StringBuilder(RustKernelEmitter.translate(source, true).rust());
        var wanted = java.util.Set.of("__rjc_vecu16_shrink_to", "__rjc_vecdequei32_shrink_to", "__rjc_binaryheapu8_shrink_to",
                "__rjc_rust_string_shrink_to", "__rjc_hashsetu8_shrink_to", "__rjc_hashmapi64_shrink_to",
                "__rjc_shrink_vec", "__rjc_shrink_deque", "RjcPlainState",
                "__rjc_vecdequei32_push_back", "__rjc_vecdequei32_push_front", "__rjc_grow_deque");
        var found = new java.util.HashSet<String>();
        for (var row : RustIntrinsic.values()) {
            if (wanted.contains(row.rustName) && found.add(row.rustName)) rust.append(row.rustSource).append('\n');
        }
        assertEquals(wanted, found);
        try (var program = NativeExecutionTest.class.getResourceAsStream("/shrink_check.rs")) {
            rust.append(new String(program.readAllBytes(), StandardCharsets.UTF_8));
        }
        Path program = Files.writeString(directory.resolve("shrink.rs"), rust);
        String rustc = System.getProperty("rjc.rustc", "");
        if (rustc.isBlank()) rustc = run(directory, 0, List.of("rustup", "which", "--toolchain", "stable", "rustc")).strip();
        Path made = directory.resolve("shrink.exe");
        run(directory, 0, List.of(rustc, "--edition=2021", "-C", "debug-assertions=on", "-C", "opt-level=1", "-A", "warnings",
                "-o", made.toString(), program.toString()));
        assertEquals("equal", run(directory, 0, List.of(made.toString())).strip());
    }

    private static RuntimeException iteratorBuildFailure(Path directory, String body) {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        return org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class, () -> {
            Path source = Files.writeString(directory.resolve("Adapted.java"), """
                    import dev.rjc.rust.alloc.vec.VecI32;
                    public final class Adapted {
                        public static long adapted(int x) {
                            VecI32 values = new VecI32();
                            values.push(x);
                            values.push(x);
                            %s
                        }
                    }
                    """.formatted(body));
            Path app = Files.writeString(directory.resolve("AdaptedApp.java"), """
                    public final class AdaptedApp {
                        public static void main(String[] args) { System.out.println(Adapted.adapted(1)); }
                    }
                    """);
            NativeJarPackager.build(source, directory.resolve("packaged"), System.getProperty("rjc.rustc", ""),
                    List.of(host), "AdaptedApp", false, List.of(), List.of(app));
        });
    }

    /** The runtime classes for each older JVM in one JAR: rewritten below Java 17, once for all examples, the versions side by side. */
    private static final String PATH_SEPARATOR = java.io.File.pathSeparator;
    @TempDir
    static Path runtimes;
    private static final java.util.Map<Integer, java.util.concurrent.FutureTask<Path>> RUNTIMES = new java.util.concurrent.ConcurrentHashMap<>();

    private static Path runtimeFor(int version, String runtime) throws Exception {
        var made = new java.util.concurrent.FutureTask<Path>(() -> {
            var classes = classes(Path.of(runtime));
            return NativeJarPackager.classJar(runtimes.resolve("runtime" + version + ".jar"), version < 17 ? NativeJarPackager.lowered(version, classes) : classes);
        });
        var first = RUNTIMES.putIfAbsent(version, made);
        if (first == null) made.run();
        return (first == null ? made : first).get();
    }

    private static void copyClasses(Path from, Path to) throws IOException {
        for (var entry : classes(from).entrySet()) {
            Path target = to.resolve(entry.getKey());
            Files.createDirectories(target.getParent());
            Files.write(target, entry.getValue());
        }
    }

    /**
     * The class files of a directory or JAR that are for Java 17 or lower, by JAR entry; the runtime's
     * classes over the foreign-function API are for Java 22 and are left out.
     */
    private static java.util.Map<String, byte[]> classes(Path from) throws IOException {
        var classes = new java.util.LinkedHashMap<String, byte[]>();
        if (Files.isDirectory(from)) {
            try (var walk = Files.walk(from)) {
                for (Path file : walk.filter(path -> path.toString().endsWith(".class")).toList()) {
                    classes.put(from.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
                }
            }
        } else {
            try (var jar = new java.util.jar.JarFile(from.toFile())) {
                for (var entry : jar.stream().filter(file -> file.getName().endsWith(".class")).toList()) {
                    try (var input = jar.getInputStream(entry)) { classes.put(entry.getName(), input.readAllBytes()); }
                }
            }
        }
        classes.values().removeIf(bytes -> (((bytes[6] & 0xff) << 8) | (bytes[7] & 0xff)) > 61);
        return classes;
    }

    /** javac in this JVM, with the arguments after the tool's name: one process fewer to start. */
    private static void compile(List<String> command) {
        var output = new java.io.ByteArrayOutputStream();
        int status = javax.tools.ToolProvider.getSystemJavaCompiler().run(null, output, output,
                command.subList(1, command.size()).toArray(String[]::new));
        assertEquals(0, status, () -> command + "\n" + output.toString(StandardCharsets.UTF_8));
    }

    private static String tool(String name) {
        return Path.of(System.getProperty("java.home"), "bin", name).toString();
    }

    /**
     * The start of a JVM takes most of the processor time of these runs. Those of plain Java, which only say what is expected, and those that
     * have no native memory take the small collector and the first compiler: 0.22 instead of 0.39 s each. All others run as a user's do.
     */
    private static List<String> quick(List<String> command) {
        int path = command.indexOf("-cp");
        if (!(path > 0 && command.get(path + 1).contains("plain")) && !command.contains("-Drjc.native.memoryBudgetBytes=0")) return command;
        var quick = new ArrayList<>(command);
        quick.addAll(1, List.of("-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1"));
        return quick;
    }

    private static String run(Path directory, int status, List<String> given) throws IOException, InterruptedException {
        var command = quick(given);
        Path log = Files.createTempFile(directory, "process-", ".txt");
        var process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        if (!process.waitFor(5, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new AssertionError("timed out: " + command);
        }
        String output = Files.readString(log, StandardCharsets.UTF_8);
        assertEquals(status, process.exitValue(), () -> command + "\n" + output);
        return output;
    }
}
