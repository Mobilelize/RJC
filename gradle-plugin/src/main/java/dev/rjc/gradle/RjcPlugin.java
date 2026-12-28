package dev.rjc.gradle;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import org.gradle.api.GradleException;
import org.gradle.api.JavaVersion;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.type.ArtifactTypeDefinition;
import org.gradle.api.attributes.Bundling;
import org.gradle.api.attributes.Category;
import org.gradle.api.attributes.LibraryElements;
import org.gradle.api.attributes.Usage;
import org.gradle.api.attributes.java.TargetJvmVersion;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.bundling.Jar;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.api.tasks.testing.Test;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.jvm.toolchain.JavaToolchainService;
import org.gradle.plugins.ide.eclipse.model.EclipseModel;
import org.gradle.process.CommandLineArgumentProvider;

/**
 * Native code of src/main/rjc for a Java project. Its classes are on the class paths of the project as its own are, and the
 * project's JAR has them, the library and the runtime, so that who uses that JAR needs nothing else.
 */
public final class RjcPlugin implements Plugin<Project> {
    /** The compiler reads newer class files and the foreign-function API. */
    static final int COMPILER_JAVA = 22;
    private static final List<Integer> RELEASES = List.of(8, 11, 17, 21, 22);

    @Override public void apply(Project project) {
        project.getPluginManager().apply(JavaPlugin.class);
        var layout = project.getLayout();
        var java = project.getExtensions().getByType(JavaPluginExtension.class);
        var settings = project.getExtensions().create("rjc", RjcExtension.class);
        settings.getSourceFolder().convention(layout.getProjectDirectory().dir("src/main/rjc"));
        settings.getTestSourceFolder().convention(layout.getProjectDirectory().dir("src/test/rjc"));
        settings.getTargets().convention(List.of("all"));
        settings.getInstallRust().convention(false);
        settings.getInstallJava().convention(false);
        var found = new CompilerJava(project, java);
        settings.getJavaRelease().convention(project.provider(() -> release(project)));

        var compiler = project.getConfigurations().create("rjcCompiler", made -> {
            made.setDescription("The RJC compiler that builds the native code.");
            made.setCanBeConsumed(false);
            made.setCanBeResolved(true);
            var objects = project.getObjects();
            made.getAttributes().attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_RUNTIME));
            made.getAttributes().attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
            made.getAttributes().attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.class, LibraryElements.JAR));
            made.getAttributes().attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.class, Bundling.EXTERNAL));
            made.getAttributes().attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, COMPILER_JAVA);
            made.defaultDependencies(all -> all.add(project.getDependencies().create("dev.rjc:compiler:" + version())));
        });
        // For IDEs: they complete and check native code as the Java that it is. Its class files are not used; those of rjcBuild are.
        var written = java.getSourceSets().create("rjc");
        project.getDependencies().addProvider(written.getCompileOnlyConfigurationName(), project.provider(() -> "dev.rjc:runtime:" + version()));
        // The same for the native code of the tests, which uses all that the other uses.
        var writtenForTests = java.getSourceSets().create("rjcTest");
        project.getDependencies().addProvider(writtenForTests.getCompileOnlyConfigurationName(), project.provider(() -> "dev.rjc:runtime:" + version()));
        // What native code uses, the Java code of the project uses too.
        var declared = project.getConfigurations().getByName(written.getImplementationConfigurationName());
        var declaredForTests = project.getConfigurations().getByName(writtenForTests.getImplementationConfigurationName());
        declaredForTests.extendsFrom(declared);
        var libraries = libraries(project, "rjcClasspath", declared);
        var librariesForTests = libraries(project, "rjcTestClasspath", declaredForTests);
        project.getConfigurations().named(JavaPlugin.IMPLEMENTATION_CONFIGURATION_NAME, made -> made.extendsFrom(declared));
        project.getConfigurations().named(JavaPlugin.TEST_IMPLEMENTATION_CONFIGURATION_NAME, made -> made.extendsFrom(declaredForTests));

        // Two projects of one program need two names: the generated class has that of the JAR.
        String plain = (project.getGroup() + "_" + project.getPath()).replaceAll("[^A-Za-z0-9]+", "_"), name = plain + ".jar";
        project.getTasks().withType(RjcBuild.class).configureEach(task -> {
            task.setGroup("build");
            task.getSourceFolder().convention(settings.getSourceFolder());
            task.getSources().from(task.getSourceFolder().map(folder -> project.fileTree(folder)));
            task.getCompiler().from(compiler);
            task.getJavaRelease().set(settings.getJavaRelease());
            task.getHost().set(System.getProperty("os.name").split(" ")[0] + " " + System.getProperty("os.arch"));
            task.getConfig().set(settings.getConfig());
            task.getInstallRust().set(settings.getInstallRust());
            task.getRustc().set(settings.getRustc());
            task.getRustVersion().set(project.getProviders().of(RustVersion.class, source -> source.getParameters().getRustc().set(settings.getRustc())));
            task.getJava().set(project.provider(found::command));
            task.getInstallJava().set(settings.getInstallJava());
            task.getOffline().set(project.getGradle().getStartParameter().isOffline());
        });
        var build = project.getTasks().register("rjcBuild", RjcBuild.class, task -> {
            task.setDescription("Compiles src/main/rjc to native code for this computer, to run and test the project.");
            task.getTargets().set(List.of("host"));
            task.getLibraries().from(libraries);
            task.getClasses().set(layout.getBuildDirectory().dir("rjc/classes"));
            task.getJar().set(layout.getBuildDirectory().file("rjc/" + name));
        });
        var release = project.getTasks().register("rjcBuildTargets", RjcBuild.class, task -> {
            task.setDescription("Compiles src/main/rjc to native code for all systems that the project's JAR is for.");
            task.getTargets().set(settings.getTargets());
            task.getLibraries().from(libraries);
            task.getClasses().set(layout.getBuildDirectory().dir("rjc/targets/classes"));
            task.getJar().set(layout.getBuildDirectory().file("rjc/targets/" + name));
        });
        // Nothing twice for a JAR that is for this computer only.
        var packed = settings.getTargets().flatMap(targets -> (targets.equals(List.of("host")) ? build : release).flatMap(RjcBuild::getClasses));
        var jar = project.files(build.flatMap(RjcBuild::getJar)).builtBy(build);
        var unpacked = build.flatMap(RjcBuild::getClasses);
        // A JAR of its own, for this computer: it is only on the class path of the tests, and calls the native code of the other JAR directly.
        var buildForTests = project.getTasks().register("rjcBuildTest", RjcBuild.class, task -> {
            task.setDescription("Compiles src/test/rjc, native code for the project's tests only, for this computer.");
            task.getSourceFolder().set(settings.getTestSourceFolder());
            task.getTargets().set(List.of("host"));
            task.getLibraries().from(librariesForTests, jar);
            task.getClasses().set(layout.getBuildDirectory().dir("rjc/test/classes"));
            task.getJar().set(layout.getBuildDirectory().file("rjc/test/" + plain + "_test.jar"));
        });
        var jarForTests = project.files(buildForTests.flatMap(RjcBuild::getJar)).builtBy(buildForTests);

        // The Java classes of the Rust files.
        project.getTasks().withType(RjcSources.class).configureEach(task -> {
            task.setGroup("build");
            task.getSources().from(task.getSourceFolder().map(folder -> project.fileTree(folder)));
            task.getCompiler().from(compiler);
            task.getJava().set(project.provider(found::command));
            task.getInstallJava().set(settings.getInstallJava());
        });
        var sources = project.getTasks().register("rjcSources", RjcSources.class, task -> {
            task.setDescription("Writes the Java classes of the Rust files in src/main/rjc as sources, for the IDE.");
            task.getSourceFolder().set(settings.getSourceFolder());
            task.getJavaFiles().set(layout.getBuildDirectory().dir("generated/sources/rjc"));
        });
        var sourcesForTests = project.getTasks().register("rjcTestSources", RjcSources.class, task -> {
            task.setDescription("Writes the Java classes of the Rust files in src/test/rjc as sources, for the IDE.");
            task.getSourceFolder().set(settings.getTestSourceFolder());
            task.getJavaFiles().set(layout.getBuildDirectory().dir("generated/sources/rjcTest"));
        });
        written.getJava().setSrcDirs(List.of(settings.getSourceFolder(), sources.flatMap(RjcSources::getJavaFiles)));
        writtenForTests.getJava().setSrcDirs(List.of(settings.getTestSourceFolder(), sourcesForTests.flatMap(RjcSources::getJavaFiles)));
        for (var set : List.of(written, writtenForTests)) project.getTasks().named(set.getCompileJavaTaskName(), JavaCompile.class, task -> {
            task.getOptions().getRelease().set(COMPILER_JAVA);
            // Without a toolchain that is new enough the task keeps that of the project: an IDE reads the settings, and builds do not run it.
            int version = found.toolchain();
            if (version != 0) task.getJavaCompiler().set(project.getExtensions().getByType(JavaToolchainService.class).compilerFor(wanted -> wanted.getLanguageVersion().set(JavaLanguageVersion.of(version))));
        });

        // IntelliJ makes a module of each source set and finds that a class path has the output of another: then completion, documentation
        // and "go to declaration" lead to the user's native sources, also before the first build. Eclipse and VS Code see all source folders as one.
        boolean ideaReads = project.getProviders().systemProperty("idea.sync.active").map(Boolean::parseBoolean).getOrElse(false);
        java.getSourceSets().matching(set -> set != written).configureEach(set -> {
            set.setCompileClasspath(set.getCompileClasspath().plus(ideaReads ? written.getOutput() : jar));
            set.setRuntimeClasspath(set.getRuntimeClasspath().plus(jar));
            // Native objects and slices are types of the runtime. The native JAR has it inside, the output of the source set has not.
            if (set.getName().equals("test")) {
                set.setCompileClasspath(set.getCompileClasspath().plus(ideaReads ? writtenForTests.getOutput() : jarForTests));
                set.setRuntimeClasspath(set.getRuntimeClasspath().plus(jarForTests));
            }
            if (ideaReads && set != writtenForTests) project.getDependencies().addProvider(set.getCompileOnlyConfigurationName(), project.provider(() -> "dev.rjc:runtime:" + version()));
        });
        if (ideaReads) {
            var start = project.getGradle().getStartParameter();
            var tasks = new ArrayList<>(start.getTaskNames());
            for (String task : List.of(":rjcSources", ":rjcTestSources")) tasks.add((project.getPath().equals(":") ? "" : project.getPath()) + task);
            start.setTaskNames(tasks);
        }
        project.getPluginManager().withPlugin("eclipse", applied -> project.getExtensions().getByType(EclipseModel.class).synchronizationTasks(sources, sourcesForTests));
        project.getTasks().named(JavaPlugin.JAR_TASK_NAME, Jar.class, task -> {
            task.from(packed, files -> files.exclude("META-INF/MANIFEST.MF"));
            // The runtime finds the library and its digest through the manifest.
            var manifest = packed.map(folder -> folder.file("META-INF/MANIFEST.MF").getAsFile());
            task.doFirst("RJC manifest", new MergeManifest(manifest));
            task.getInputs().files(manifest).withPropertyName("rjcManifest").withPathSensitivity(org.gradle.api.tasks.PathSensitivity.NONE).optional();
        });
        // Another project that compiles against this one gets folders of classes, not the JAR.
        project.getConfigurations().named(JavaPlugin.API_ELEMENTS_CONFIGURATION_NAME, elements -> elements.getOutgoing().getVariants().matching(variant -> variant.getName().equals("classes"))
                .configureEach(variant -> variant.artifact(unpacked, artifact -> {
                    artifact.setType(ArtifactTypeDefinition.JVM_CLASS_DIRECTORY);
                    artifact.builtBy(build);
                })));
        project.getTasks().withType(Jar.class).matching(task -> task.getName().equals("sourcesJar")).configureEach(task -> task.from(settings.getSourceFolder(), sources));

        project.getTasks().withType(JavaExec.class).configureEach(task -> task.getJvmArgumentProviders().add(new NativeAccess(task.getJavaLauncher())));
        project.getTasks().withType(Test.class).configureEach(task -> task.getJvmArgumentProviders().add(new NativeAccess(task.getJavaLauncher())));
    }

    private static Configuration libraries(Project project, String name, Configuration declared) {
        return project.getConfigurations().create(name, made -> {
            made.setDescription("The JARs of " + declared.getName() + ".");
            made.setCanBeConsumed(false);
            made.setCanBeResolved(true);
            made.extendsFrom(declared);
            made.getAttributes().attribute(Usage.USAGE_ATTRIBUTE, project.getObjects().named(Usage.class, Usage.JAVA_RUNTIME));
            made.getAttributes().attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, project.getObjects().named(LibraryElements.class, LibraryElements.JAR));
        });
    }

    /** The version of the project's own classes, or the next lower one that a native JAR can have. */
    private static int release(Project project) {
        var compile = project.getTasks().named(JavaPlugin.COMPILE_JAVA_TASK_NAME, JavaCompile.class).get();
        int own = compile.getOptions().getRelease().isPresent() ? compile.getOptions().getRelease().get()
                : Integer.parseInt(JavaVersion.toVersion(compile.getTargetCompatibility()).getMajorVersion());
        return RELEASES.stream().filter(release -> release <= own).reduce((lower, higher) -> higher)
                .orElseThrow(() -> new GradleException("RJC's native code needs Java 8 or later, and this project is compiled for Java " + own));
    }

    private static String version() {
        var properties = new Properties();
        try (var input = RjcPlugin.class.getResourceAsStream("version.properties")) {
            properties.load(input);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return properties.getProperty("version");
    }

    /** Java 22 and later warn when a program calls native code that nobody allowed. Older ones may not know the option. Public for the configuration cache of Gradle 8. */
    public record NativeAccess(Provider<JavaLauncher> launcher) implements CommandLineArgumentProvider {
        @Override public Iterable<String> asArguments() {
            int version = launcher.isPresent() ? launcher.get().getMetadata().getLanguageVersion().asInt() : Runtime.version().feature();
            return version >= COMPILER_JAVA ? List.of("--enable-native-access=ALL-UNNAMED") : List.of();
        }
    }
}
