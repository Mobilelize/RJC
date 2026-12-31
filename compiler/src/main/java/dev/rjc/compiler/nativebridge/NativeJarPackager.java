package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeTarget;
import dev.rjc.runtime.bridge.NativeIntKernel;
import dev.rjc.runtime.bridge.NativeMemoryBudget;
import dev.rjc.runtime.bridge.NativeSignature;
import dev.rjc.runtime.bridge.PackagedNative;
import dev.rjc.runtime.bridge.RuntimeVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import javax.tools.ToolProvider;

/** Builds a distributable JAR for a selected class of Java kernels. */
public final class NativeJarPackager {
    private NativeJarPackager() {}

    public static void main(String[] args) {
        if (args.length >= 4 && args[3].equals("jvm")) {
            System.err.println("JVM fallback was removed: native-designated code runs natively or fails. "
                    + "Mark methods that must run on the JVM with @dev.rjc.runtime.Jvm.");
            System.exit(2);
        }
        if (args.length < 7 || !args[3].equals("none") || !List.of("true", "false").contains(args[6])) {
            System.err.println("Usage: NativeJarPackager source.java build-dir rustc-or-empty none targets|host|all main-class install-rust [--boundary=ffm|jni|both] [--java-release=8|11|17|21] [--config=rjc.toml] [--native-helper=helper.java] [--jar=other.jar] [--optional-jar=other.jar] [--runtime=own|separate] [--remarks=report.txt] [--profile-generate=dir|--profile-use=file.profdata] [jvm-source.java...]");
            System.exit(2);
        }
        try {
            var targets = new ArrayList<NativeTarget>();
            for (String word : args[4].split(",", -1)) {
                var named = BuildCommand.targets(word.strip());
                if (named.isEmpty()) throw new IllegalArgumentException("unsupported RJC native target: " + word.strip() + ": use host, all or some of " + BuildCommand.triples());
                named.stream().filter(target -> !targets.contains(target)).forEach(targets::add);
                if (word.strip().equals("all")) System.setProperty(SystemParts.EVERYWHERE, "true");
            }
            var helpers = new ArrayList<Path>();
            var additional = new ArrayList<Path>();
            var jars = new ArrayList<Path>();
            var optional = new ArrayList<Path>();
            boolean separate = false;
            Path remarks = null;
            Path profileGenerate = null;
            Path profileUse = null;
            String boundary = FFM;
            var config = ScopeConfig.standard();
            int release = JniBoundary.RELEASE;
            for (int index = 7; index < args.length; index++) {
                String arg = args[index];
                if (arg.startsWith("--jar=")) {
                    jars.add(Path.of(arg.substring("--jar=".length())));
                    continue;
                }
                if (arg.startsWith("--optional-jar=")) {
                    optional.add(Path.of(arg.substring("--optional-jar=".length())));
                    continue;
                }
                if (arg.startsWith("--runtime=")) {
                    String kind = arg.substring("--runtime=".length());
                    if (!List.of("own", "separate").contains(kind)) throw new IllegalArgumentException("unknown runtime " + kind + ": use own (in the JAR) or separate (" + RUNTIME_JAR + " beside it)");
                    separate = kind.equals("separate");
                    continue;
                }
                if (arg.startsWith("--java-release=")) {
                    release = Integer.parseInt(arg.substring("--java-release=".length()));
                    continue;
                }
                if (arg.startsWith("--remarks=")) {
                    remarks = Path.of(arg.substring("--remarks=".length()));
                    continue;
                }
                if (arg.startsWith("--profile-generate=")) {
                    profileGenerate = Path.of(arg.substring("--profile-generate=".length()));
                    continue;
                }
                if (arg.startsWith("--profile-use=")) {
                    profileUse = Path.of(arg.substring("--profile-use=".length()));
                    continue;
                }
                if (arg.startsWith("--boundary=")) {
                    boundary = arg.substring("--boundary=".length());
                    continue;
                }
                if (arg.startsWith("--native-method=")) {
                    throw new IllegalArgumentException("native method selection was removed: every method in the native "
                            + "source is native unless it is marked @dev.rjc.runtime.Jvm");
                } else if (arg.startsWith("--config=")) {
                    // Validation is the effect: a policy the compiler does not enforce is refused.
                    config = ScopeConfig.read(Path.of(arg.substring("--config=".length())));
                } else if (arg.startsWith("--native-helper=")) {
                    helpers.add(Path.of(arg.substring("--native-helper=".length())));
                } else {
                    additional.add(Path.of(arg));
                }
            }
            Path jar = build(Path.of(args[0]), Path.of(args[1]), args[2],
                    targets, args[5], Boolean.parseBoolean(args[6]), helpers, additional, boundary, release, config, remarks,
                    Profile.of(profileGenerate, profileUse), new Linked(jars, optional, separate));
            System.out.println("RJC native JAR: " + jar);
        } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
            System.err.println(failure.getMessage());
            System.exit(1);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            System.exit(1);
        }
    }

    /** The boundary of Java 22 and later: the foreign-function API. */
    static final String FFM = "ffm";
    /** The boundary for Java 21 and lower: JNI. */
    static final String JNI = "jni";
    /**
     * One JAR for both: a multi-release JAR whose binding class uses JNI, with a second binding
     * class under META-INF/versions/22 that uses the foreign-function API. The JVM picks by its
     * version when it loads the class; nothing is chosen per call.
     */
    static final String BOTH = "both";
    /** The first Java version of the foreign-function API, and of the versioned classes of a JAR for both. */
    static final int FFM_RELEASE = 22;

    static Path build(Path source, Path output, String rustc, List<NativeTarget> targets,
                      String main, boolean installRust, List<Path> helpers, List<Path> additional)
            throws IOException, InterruptedException {
        return build(source, output, rustc, targets, main, installRust, helpers, additional, FFM);
    }

    static Path build(Path source, Path output, String rustc, List<NativeTarget> targets,
                      String main, boolean installRust, List<Path> helpers, List<Path> additional, String boundary)
            throws IOException, InterruptedException {
        return build(source, output, rustc, targets, main, installRust, helpers, additional, boundary, JniBoundary.RELEASE);
    }

    /**
     * release is the lowest Java version of a JAR with the JNI boundary: its class files, and the
     * language level of the application sources compiled into it. A JAR for the foreign-function
     * boundary alone is always for Java 22.
     */
    static Path build(Path source, Path output, String rustc, List<NativeTarget> targets,
                      String main, boolean installRust, List<Path> helpers, List<Path> additional, String boundary, int release)
            throws IOException, InterruptedException {
        return build(source, output, rustc, targets, main, installRust, helpers, additional, boundary, release, ScopeConfig.standard());
    }

    /** The policy may require properties of every native method, besides those its annotations require. */
    static Path build(Path source, Path output, String rustc, List<NativeTarget> targets,
                      String main, boolean installRust, List<Path> helpers, List<Path> additional, String boundary, int release,
                      ScopeConfig config) throws IOException, InterruptedException {
        return build(source, output, rustc, targets, main, installRust, helpers, additional, boundary, release, config, null);
    }

    /** remarks: where to write the optimization report (OptimizationRemarks) of the first target, or null for none. */
    static Path build(Path source, Path output, String rustc, List<NativeTarget> targets,
                      String main, boolean installRust, List<Path> helpers, List<Path> additional, String boundary, int release,
                      ScopeConfig config, Path remarks) throws IOException, InterruptedException {
        return build(source, output, rustc, targets, main, installRust, helpers, additional, boundary, release, config, remarks, Profile.NONE);
    }

    /**
     * A profile-guided build (rustc's -Cprofile-generate and -Cprofile-use): the libraries are instrumented, for a training
     * run that writes profiles, or built with a merged profile. Only the libraries: the code that guarantees examine is the
     * same as without, except the optimized code of an optimized-stage guarantee, which is built with the same profile.
     */
    record Profile(Path generate, Path use, String useDigest) {
        static final Profile NONE = new Profile(null, null, null);

        static Profile of(Path generate, Path use) throws IOException {
            if (generate != null && use != null) throw new IllegalArgumentException("--profile-generate and --profile-use together");
            if (generate != null) return new Profile(generate.toAbsolutePath(), null, null);
            if (use == null) return NONE;
            if (!Files.isRegularFile(use)) throw new IllegalArgumentException("no profile at " + use + ": merge one with llvm-profdata merge");
            return new Profile(null, use.toAbsolutePath(), sha256(use));
        }

        /** For the library. */
        List<String> arguments() {
            if (generate != null) return List.of("-C", "profile-generate=" + generate);
            return use != null ? List.of("-C", "profile-use=" + use) : List.of();
        }

        /** For the library cache: a profile by its contents, an instrumented build by the folder it writes to. */
        List<String> key() {
            return use != null ? List.of("-C", "profile-use-sha256=" + useDigest) : arguments();
        }
    }

    static Path build(Path source, Path output, String rustc, List<NativeTarget> targets,
                      String main, boolean installRust, List<Path> helpers, List<Path> additional, String boundary, int release,
                      ScopeConfig config, Path remarks, Profile profile) throws IOException, InterruptedException {
        return build(source, output, rustc, targets, main, installRust, helpers, additional, boundary, release, config, remarks, profile, List.of());
    }

    /** jars: other JARs that the sources use. Native code calls the native methods of a native JAR among them directly (NativeApi). */
    static Path build(Path source, Path output, String rustc, List<NativeTarget> targets,
                      String main, boolean installRust, List<Path> helpers, List<Path> additional, String boundary, int release,
                      ScopeConfig config, Path remarks, Profile profile, List<Path> jars) throws IOException, InterruptedException {
        return build(source, output, rustc, targets, main, installRust, helpers, additional, boundary, release, config, remarks, profile, new Linked(jars, List.of(), false));
    }

    /**
     * What the JAR has beside it. jars: always there. optional: the program may lack them; a call of their native code then throws
     * NoClassDefFoundError, as in Java. separateRuntime: the JAR does not carry the runtime classes, which are in {@link #RUNTIME_JAR} beside it.
     * roots: the source folders of rjc build. JVM code then calls the public static methods of all native classes, not of the first one alone.
     */
    record Linked(List<Path> jars, List<Path> optional, boolean separateRuntime, List<Path> roots) {
        Linked(List<Path> jars, List<Path> optional, boolean separateRuntime) { this(jars, optional, separateRuntime, List.of()); }

        boolean everyClass() { return !roots.isEmpty(); }

        List<Path> all() { return java.util.stream.Stream.concat(jars.stream(), optional.stream()).toList(); }
    }

    static Path build(Path source, Path output, String rustc, List<NativeTarget> targets,
                      String main, boolean installRust, List<Path> helpers, List<Path> additional, String boundary, int release,
                      ScopeConfig config, Path remarks, Profile profile, Linked linked) throws IOException, InterruptedException {
        List<Path> jars = linked.all();
        for (Path jar : jars) if (!Files.isRegularFile(jar)) throw new IllegalArgumentException("there is no JAR " + jar);
        if (!boundary.equals(FFM) && !JniBoundary.RELEASES.contains(release)) {
            throw new IllegalArgumentException("unsupported Java release " + release + " for the JNI boundary: use one of "
                    + JniBoundary.RELEASES);
        }
        if (!List.of(FFM, JNI, BOTH).contains(boundary)) {
            throw new IllegalArgumentException("unknown boundary " + boundary + ": use ffm (Java 22 and later), jni (Java "
                    + JniBoundary.RELEASE + ") or both (one JAR that uses jni on Java " + JniBoundary.RELEASE
                    + " and ffm on Java 22 and later)");
        }
        boolean both = boundary.equals(BOTH);
        // A JAR for both is a JNI JAR with one more binding class.
        boolean jni = both || boundary.equals(JNI);
        // A Rust file, wherever it is listed, is native code: the class made for it takes its place.
        var files = new LinkedHashMap<Path, RustFile>();
        var crates = new LinkedHashMap<RustFile, RustCrate.Copy>();
        String compiler = null;
        var inputs = new ArrayList<>(List.of(source));
        inputs.addAll(helpers);
        inputs.addAll(additional);
        if (inputs.stream().anyMatch(RustFile::is)) {
            var beside = inputs.stream().filter(input -> !RustFile.is(input)).toList();
            Path made = Files.createTempDirectory(Files.createDirectories(output.toAbsolutePath()), "rust-file-");
            var classes = new LinkedHashMap<Path, Path>();
            var records = new ArrayList<Path>();
            var plain = new ArrayList<Path>();
            for (Path input : inputs) {
                if (!RustFile.is(input) || classes.containsKey(input)) continue;
                var file = RustFile.read(input, beside, linked.roots());
                if (file.isCrate()) {
                    if (installRust && !rustc.isBlank()) throw new IllegalArgumentException("rjcInstallRust downloads a Rust, and rjcRustc names one: use one of them");
                    if (compiler == null) compiler = rustc.isBlank() ? compiler(targets, installRust) : rustc;
                    List<String> crateArguments = List.of();
                    if (file.usesCrates) {
                        if (targets.isEmpty()) throw new IllegalArgumentException("at least one native target is required");
                        String version = asked(made, "rustc-version", compiler, "-Vv");
                        RustToolchain.require(version);
                        var building = TargetParts.of(targets.getFirst(), asked(made, "sysroot", compiler, "--print", "sysroot").strip(), version);
                        crateArguments = RustCrate.reading(building, RustCrates.of(file.path, compiler, version, building, ""));
                    }
                    var read = RustCrate.read(compiler, input, made, crateArguments);
                    file.digest(RustCrate.digest(file.path, read));
                    crates.put(file, RustCrate.copy(file, read, made.resolve("crate-" + file.className)));
                }
                Path java = made.resolve(file.className + ".java");
                if (Files.exists(java)) throw new IllegalArgumentException(input + ": another Rust file has the Java name " + file.className + " too");
                classes.put(input, Files.writeString(java, file.java()));
                files.put(java.toAbsolutePath().normalize(), file);
                // Native code has the records of numbers too; the other types are Java's alone.
                for (boolean flat : new boolean[] {true, false}) {
                    var declarations = file.records(flat);
                    if (!flat && file.packing() != null) declarations.put(file.packing().getKey(), file.packing().getValue());
                    for (var record : declarations.entrySet()) {
                        Path declared = made.resolve(record.getKey() + ".java");
                        if (Files.exists(declared)) throw new IllegalArgumentException(input + ": two Rust files give Java the name " + record.getKey());
                        (flat ? records : plain).add(Files.writeString(declared, record.getValue()));
                    }
                }
            }
            source = classes.getOrDefault(source, source);
            var nativeSources = new ArrayList<Path>();
            for (Path helper : helpers) nativeSources.add(classes.getOrDefault(helper, helper));
            additional.stream().filter(RustFile::is).map(classes::get).forEach(nativeSources::add);
            nativeSources.addAll(records);
            helpers = nativeSources;
            additional = java.util.stream.Stream.concat(additional.stream().filter(input -> !RustFile.is(input)), plain.stream()).toList();
        }
        var nested = NestedTypes.of(source, helpers, additional, output);
        JavaForms.Result closed, idioms, forms;
        try {
            closed = OpenTypes.of(nested.source(), nested.helpers(), nested.additional(), jars, output);
        } catch (UnsupportedJava unsupported) {
            throw new UnsupportedJava(nested.original(unsupported.getMessage()));
        }
        try {
            idioms = JavaIdioms.of(closed.source(), closed.helpers(), closed.additional(), jars, files.values(), output);
        } catch (UnsupportedJava unsupported) {
            throw nested.lines().isEmpty() && closed.lines().isEmpty() ? unsupported : new UnsupportedJava(nested.original(closed.original(unsupported.getMessage())));
        }
        try {
            forms = JavaForms.of(idioms.source(), idioms.helpers(), idioms.additional(), jars, files.values(), output);
        } catch (UnsupportedJava unsupported) {
            throw new UnsupportedJava(nested.original(closed.original(idioms.original(unsupported.getMessage()))));
        }
        source = forms.source();
        RustKernelEmitter.Translation translation;
        try {
            translation = RustKernelEmitter.translate(source, true, forms.helpers(), forms.additional(), files, linked.jars(), linked.optional(), linked.everyClass());
        } catch (UnsupportedJava unsupported) {
            throw forms.lines().isEmpty() && idioms.lines().isEmpty() && closed.lines().isEmpty() && nested.lines().isEmpty() ? unsupported : new UnsupportedJava(nested.original(closed.original(idioms.original(forms.original(unsupported.getMessage())))));
        }
        additional = forms.additional();
        String binding = "__RjcNative_" + translation.className();
        // Classes of other packages call it too when all native classes are entries.
        boolean open = false;
        if (linked.everyClass()) for (Path helper : forms.helpers()) open |= !packageOf(helper).equals(translation.packageName());
        String called = open && !translation.packageName().isEmpty() ? translation.packageName() + "." + binding : binding;
        if (targets.isEmpty()) throw new IllegalArgumentException("at least one native target is required");
        if (installRust && !rustc.isBlank()) {
            throw new IllegalArgumentException("rjcInstallRust downloads a Rust, and rjcRustc names one: use one of them");
        }
        Path root = Files.createDirectories(output.toAbsolutePath());
        Path work = Files.createTempDirectory(root, "work-");
        System.out.println("RJC generated build files: " + work);
        String whole = translation.rust() + (jni ? JniBoundary.rust(translation, binding) : "") + SmallBlocks.USE;
        Path rust = Files.writeString(work.resolve("kernels.rs"), inModules(whole));
        if (rustc.isBlank()) {
            rustc = compiler != null ? compiler : compiler(targets, installRust);
        }
        String rustcVersion = asked(work, "rustc-version", rustc, "-Vv");
        var toolchain = RustToolchain.require(rustcVersion);
        System.out.println("RJC Rust toolchain: " + toolchain.release() + " (" + toolchain.commit() + ")");
        var everywhere = GuaranteeCheck.Requirement.of(config.guarantees(), Set.of(), dev.rjc.runtime.Guarantee.Mode.STRICT);
        var check = new GuaranteeCheck(translation.methods().stream().map(method ->
                method.withRequirement(method.requirement().and(everywhere))).toList(), "rustc " + toolchain.release() + " (" + toolchain.commit() + ")",
                // JNI has no call without a thread transition.
                config.infersCriticalCalls() && !boundary.equals(JNI));
        Path checked = check.needed() ? Files.writeString(work.resolve("guarantees.rs"), check.source(whole)) : null;
        // A property proven on optimized code holds for the library only if the library is that code: the same source, in
        // one unit, as GuaranteeCheck examined it.
        Path librarySource = check.optimized() ? checked : rust;
        var libraries = new LinkedHashMap<String, Path>();
        var digests = new LinkedHashMap<String, String>();
        boolean windowsParts = false;
        var licensed = new java.util.LinkedHashSet<RustCrates.Built>();
        for (NativeTarget target : targets) {
            Path targetDir = Files.createDirectory(work.resolve(target.triple()));
            var building = TargetParts.of(target, asked(targetDir, "sysroot", rustc, "--print", "sysroot").strip(), rustcVersion);
            windowsParts |= building.minGW();
            Path targetLibs = building.used() ? null : Path.of(asked(targetDir, "target-libdir", rustc,
                    "--print", "target-libdir", "--target", target.triple()).strip());
            if (targetLibs != null && !hasTargetStd(targetLibs)) {
                throw new IllegalArgumentException("missing Rust std for " + target.triple()
                        + ". Install it with rustup target add --toolchain stable " + target.triple()
                        + (SystemParts.linker(target) == null ? "" : ", or unset " + SystemParts.variable(target) + " to build with RJC's own linking"));
            }
            Path library = targetDir.resolve(target.libraryName());
            var command = new ArrayList<>(List.of("--edition=2021", "--crate-type=cdylib", "--crate-name=rjc_kernel",
                    "-O", "--target", building.triple(), "-o", library.toString(), librarySource.toString()));
            command.addAll(building.arguments());
            var names = PlaceNames.ofRust(rustc, rustcVersion, building);
            command.addAll(names);
            for (var file : files.values()) if (!file.isCrate()) command.addAll(PlaceNames.without(file.path.getParent()));
            command.addAll(PlaceNames.without(work));
            // A library of macOS has a name of its own in it, else the path that it was linked to; and without -S a list for debuggers
            // of the files that it was linked from, with their folders.
            if (building.triple().contains("-apple-")) {
                if (building.used()) command.addAll(building.link("-install_name", "@rpath/" + target.libraryName(), "-S"));
                else command.addAll(building.link("-install_name,@rpath/" + target.libraryName(), "-S"));
            }
            // An error in the user's file is not to be sought among remarks on generated code.
            if (!files.isEmpty()) command.addAll(List.of("-A", "warnings"));
            // A Rust panic is caught at the library call and reported as a fault; that needs unwinding.
            command.addAll(List.of("-C", "panic=unwind"));
            // Integer overflow in Rust's own operators (I32.add, an iterator's sum) panics in every
            // build, and is not left to the optimization level. Java's operators are wrapping calls.
            command.addAll(List.of("-C", "overflow-checks=on"));
            // Rust's own choice is 16 parts at once. One makes some loops faster and the build of a large source
            // longer (docs/BENCHMARK-RESULTS.md).
            String units = check.optimized() ? "1" : System.getenv("RJC_CODEGEN_UNITS");
            if (units != null && !units.isBlank()) {
                if (!units.strip().matches("[1-9][0-9]{0,2}")) {
                    throw new IllegalArgumentException("RJC_CODEGEN_UNITS is a number from 1 to 999, not " + units);
                }
                command.addAll(List.of("-C", "codegen-units=" + units.strip()));
            }
            if (SmallBlocks.usedFor(target, toolchain)) {
                Path allocatorSource = Files.writeString(targetDir.resolve("small_blocks.rs"), RustSources.text("small_blocks"));
                Path allocator = targetDir.resolve("lib" + SmallBlocks.CRATE + ".rlib");
                var allocatorCommand = SmallBlocks.command(building, allocatorSource, allocator);
                allocatorCommand.addAll(names);
                allocatorCommand.addAll(PlaceNames.without(work));
                link(targetDir, "small-blocks", rustc, allocatorCommand, Profile.NONE, allocator,
                        allocatorSource, rustcVersion);
                command.addAll(SmallBlocks.arguments(allocator));
            }
            var libraryOf = new LinkedHashMap<RustFile, Path>();
            var search = new java.util.LinkedHashSet<List<String>>();
            for (var user : crates.entrySet()) {
                var used = RustCrates.of(user.getKey().path, rustc, rustcVersion, building, "");
                if (used.folder() != null) licensed.add(used);
                pairs(used.search(), search);
                Path made = targetDir.resolve("lib" + RustCrate.name(user.getKey().className) + ".rlib");
                var forUser = RustCrate.command(user.getKey(), user.getValue(), building, made, used);
                forUser.addAll(names);
                link(targetDir, RustCrate.name(user.getKey().className), rustc, forUser, profile, made,
                        user.getValue().root(), rustcVersion);
                libraryOf.put(user.getKey(), made);
                command.addAll(RustCrate.arguments(user.getKey(), made));
            }
            search.forEach(command::addAll);
            String linker = SystemParts.linker(target);
            if (linker != null) command.addAll(List.of("-C", "linker=" + linker));
            var builds = new ArrayList<>(List.of(new LibraryBuild(target.triple(), targetDir, command, library, profile)));
            // The JIT uses what the processor has; the baseline library uses SSE2 only. A second
            // library for x86-64-v3 is loaded where the processor has those features (measured:
            // docs/BENCHMARK-RESULTS.md). On the JNI boundary that library registers its functions
            // for the binding class (JniBoundary).
            if (target.advancedResource() != null) {
                Path advancedDir = Files.createDirectory(targetDir.resolve(NativeTarget.ADVANCED_LEVEL));
                Path advanced = advancedDir.resolve(target.libraryName());
                var advancedCommand = new ArrayList<>(command);
                advancedCommand.set(advancedCommand.indexOf(library.toString()), advanced.toString());
                advancedCommand.addAll(List.of("-C", "target-cpu=" + NativeTarget.ADVANCED_LEVEL));
                for (var pair : search) advancedCommand.subList(java.util.Collections.indexOfSubList(advancedCommand, pair), java.util.Collections.indexOfSubList(advancedCommand, pair) + 2).clear();
                var advancedSearch = new java.util.LinkedHashSet<List<String>>();
                for (var user : crates.entrySet()) {
                    var used = RustCrates.of(user.getKey().path, rustc, rustcVersion, building, NativeTarget.ADVANCED_LEVEL);
                    pairs(used.search(), advancedSearch);
                    Path made = advancedDir.resolve(libraryOf.get(user.getKey()).getFileName());
                    var forLevel = RustCrate.command(user.getKey(), user.getValue(), building, made, used);
                    forLevel.addAll(names);
                    forLevel.addAll(List.of("-C", "target-cpu=" + NativeTarget.ADVANCED_LEVEL));
                    link(advancedDir, RustCrate.name(user.getKey().className), rustc, forLevel, profile, made, user.getValue().root(), rustcVersion);
                    advancedCommand.set(advancedCommand.indexOf(RustCrate.arguments(user.getKey(), libraryOf.get(user.getKey())).getLast()),
                            RustCrate.arguments(user.getKey(), made).getLast());
                }
                advancedSearch.forEach(advancedCommand::addAll);
                builds.add(new LibraryBuild(target.triple() + " " + NativeTarget.ADVANCED_LEVEL, advancedDir, advancedCommand, advanced, profile));
            }
            checkAndLink(check, builds, rustc, librarySource, checked, rustcVersion);
            if (remarks != null && libraries.isEmpty()) remarks(work, rustc, command, library, librarySource, remarks);
            libraries.put(target.resource(), library);
            digests.put(target.resource(), sha256(library));
            if (target.advancedResource() != null) {
                Path advanced = builds.get(1).library();
                libraries.put(target.advancedResource(), advanced);
                digests.put(target.advancedResource(), sha256(advanced));
            }
        }

        Path generated = Files.createDirectory(work.resolve("generated-java"));
        Path classes = Files.createDirectory(work.resolve("classes"));
        for (var used : licensed) RustCrates.license(used, classes);
        // Whoever passes the JAR on needs these beside the code, and does not have to know it.
        Path licenses = Files.createDirectories(classes.resolve("META-INF").resolve("licenses"));
        var notices = new LinkedHashMap<>(NOTICES);
        if (windowsParts) notices.put(TargetParts.NOTICE, "MinGW-w64-runtime.txt");
        for (var notice : notices.entrySet()) {
            try (var text = NativeJarPackager.class.getResourceAsStream(notice.getValue())) {
                Files.writeString(licenses.resolve(notice.getKey()), new String(text.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n"));
            }
        }
        Path support = stagedRuntime(jni);
        Path primary = Files.writeString(generated.resolve(translation.className() + ".java"), facade(translation, called));
        Path helper = Files.writeString(generated.resolve(binding + ".java"),
                opened(open, jni ? JniBoundary.bindings(translation, binding) : bindings(translation, binding, check.criticalExports())));
        // Helper sources are in the native scope. Their native method bodies must not exist as JVM code.
        var application = new ArrayList<Path>();
        Path helperSources = Files.createDirectory(generated.resolve("helpers"));
        for (int index = 0; index < translation.helpers().size(); index++) {
            var unit = translation.helpers().get(index);
            Path directory = Files.createDirectory(helperSources.resolve(Integer.toString(index)));
            application.add(Files.writeString(directory.resolve(unit.path().getFileName().toString()),
                    // A native object in a helper source keeps its public methods, bound like the primary's.
                    replaceBodies(unit.java(), translation.bindings().stream()
                            .filter(method -> method.owner().equals(unit.className())).toList(),
                            unit.nativeBodies(), called, unit.edits())));
        }
        Path layouts = Files.createDirectory(generated.resolve("layouts"));
        for (var layout : translation.shared()) {
            application.add(Files.writeString(layouts.resolve(layout.className() + ".java"), layout.java()));
        }
        application.addAll(additional);
        int apis = 0;
        for (String type : translation.api().types()) {
            int dot = type.lastIndexOf('.');
            Path folder = Files.createDirectories(generated.resolve("api").resolve(Integer.toString(apis++)));
            application.add(Files.writeString(folder.resolve(type.substring(dot + 1) + dev.rjc.runtime.bridge.NativeImports.SUFFIX + ".java"),
                    translation.api().source(dot < 0 ? "" : type.substring(0, dot), type.substring(dot + 1), called)));
            Path list = classes.resolve(dev.rjc.runtime.bridge.NativeImports.LIST + type);
            Files.createDirectories(list.getParent());
            Files.writeString(list, String.join("\n", translation.api().lines(type)) + "\n");
        }
        var path = jars.toArray(Path[]::new);
        compileJava(primary, helper, application, classes, support, jni ? Math.max(release, JniBoundary.COMPILED_RELEASE) : FFM_RELEASE, path);
        NestedTypes.nest(NestedTypes.names(nested), classes);
        Path versioned = null;
        Path versionedSupport = null;
        if (both) {
            // The same binding class again, for Java 22 and later. Every class that calls it was
            // compiled against the JNI one, so the two must declare the same call methods.
            versioned = Files.createDirectory(work.resolve("classes-" + FFM_RELEASE));
            versionedSupport = stagedRuntime(false);
            Path ffmBinding = Files.writeString(Files.createDirectory(generated.resolve("ffm")).resolve(binding + ".java"),
                    opened(open, bindings(translation, binding, check.criticalExports())));
            // Native code calls methods of the classes that were just compiled.
            compileJava(List.of(ffmBinding), versioned, versionedSupport, FFM_RELEASE,
                    java.util.stream.Stream.concat(java.util.stream.Stream.of(classes), jars.stream()).toArray(Path[]::new));
            String bindingClass = (translation.packageName().isEmpty() ? "" : translation.packageName().replace('.', '/') + "/")
                    + binding + ".class";
            var jniCalls = callMethods(classes.resolve(bindingClass));
            var ffmCalls = callMethods(versioned.resolve(bindingClass));
            if (!jniCalls.equals(ffmCalls)) {
                var difference = new java.util.TreeSet<>(jniCalls);
                difference.addAll(ffmCalls);
                difference.removeIf(call -> jniCalls.contains(call) && ffmCalls.contains(call));
                throw new IllegalStateException("the two binding classes of " + translation.className()
                        + " declare different call methods: " + difference);
            }
        }
        // javac writes these sources for Java 17 at the lowest. For an older JVM the class files are
        // rewritten, and what they use of the Java library is checked against that release.
        // The runtime classes were rewritten once for this release (runtimeClasses): what one package does with its own
        // private members does not depend on the other.
        if (jni && release < JniBoundary.COMPILED_RELEASE) downgrade(release, List.of(classes));
        if (checked != null) {
            Path report = classes.resolve("META-INF").resolve("rjc").resolve("guarantees.json");
            Files.createDirectories(report.getParent());
            Files.writeString(report, check.report());
            // The methods proven PURE in every library, for ChunkResults: one file for each class, a line for each method.
            for (var pure : check.pureMethods().entrySet()) {
                Path listed = classes.resolve("META-INF").resolve("rjc").resolve("pure").resolve(pure.getKey());
                Files.createDirectories(listed.getParent());
                Files.writeString(listed, String.join("\n", pure.getValue()) + "\n");
            }
        }
        Path nativeJar = work.resolve("application.jar");
        var sourceDigests = new StringBuilder(sourceDigest(translation.java()));
        for (Path dependency : helpers) sourceDigests.append(sourceDigest(Files.readString(dependency)));
        for (Path applicationSource : additional) sourceDigests.append(sourceDigest(Files.readString(applicationSource)));
        String fingerprint = helpers.isEmpty() && additional.isEmpty() ? sourceDigests.toString()
                : sha256(sourceDigests.toString().getBytes(StandardCharsets.UTF_8));
        jar(nativeJar, classes, runtimeClasses(jni, jni ? release : FFM_RELEASE), libraries, digests, main, fingerprint, boundary,
                jni ? release : FFM_RELEASE, versioned, versioned == null ? null : runtimeClasses(false, FFM_RELEASE), linked.separateRuntime());
        if (linked.separateRuntime()) runtimeJar(root.resolve(RUNTIME_JAR));
        Path finalJar = root.resolve(translation.className() + ".jar");
        try {
            Files.move(nativeJar, finalJar, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(nativeJar, finalJar, StandardCopyOption.REPLACE_EXISTING);
        }
        return finalJar;
    }

    /**
     * The Java-facing class keeps its signatures. A bound native method's body becomes one call to
     * the generated binding; any other native method's body becomes a failure, because its code
     * exists only in the native library. No authored native body remains as JVM code.
     */
    static String facade(RustKernelEmitter.Translation translation, String binding) {
        return replaceBodies(translation.java(), translation.bindings().stream()
                .filter(method -> method.owner().equals(translation.className())).toList(),
                translation.nativeBodies(), binding, translation.edits());
    }

    /** The binding class with members that other packages may call. */
    private static String opened(boolean open, String source) {
        return open ? source.replaceFirst("(?m)^final class ", "public final class ").replaceAll("(?m)^  static (?!\\{)", "  public static ") : source;
    }

    static String packageOf(Path source) throws IOException {
        var declared = java.util.regex.Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;").matcher(Files.readString(source));
        return declared.find() ? declared.group(1) : "";
    }

    static String replaceBodies(String java, List<RustKernelEmitter.Binding> bindings,
                                List<RustKernelEmitter.NativeBody> nativeBodies, String binding) {
        return replaceBodies(java, bindings, nativeBodies, binding, List.of());
    }

    static String replaceBodies(String java, List<RustKernelEmitter.Binding> bindings,
                                List<RustKernelEmitter.NativeBody> nativeBodies, String binding,
                                List<RustKernelEmitter.SourceEdit> objectEdits) {
        record Edit(int start, int end, String text, boolean body) {
            Edit(int start, int end, String text) { this(start, end, text, true); }
        }
        var edits = new ArrayList<Edit>();
        for (var edit : objectEdits) edits.add(new Edit(edit.start(), edit.end(), edit.text(), false));
        for (var method : bindings) {
            String call = binding + ".call_" + method.name() + "(";
            String passed = String.join(", ", method.arguments());
            if (method.callsJava() && !method.role().equals("new")) {
                edits.add(new Edit(method.insertionOffset() - 1, method.bodyEnd(), alone(method, call)));
                continue;
            }
            edits.add(new Edit(method.insertionOffset() - 1, method.bodyEnd(), switch (method.role()) {
                // Only the object holds the handle: when both are unreachable and not closed, the Rust value is freed.
                case "new" -> "{ this.__rjc = dev.rjc.runtime.bridge.NativeHandle.open(" + call + passed + "), "
                        + binding + "::call_" + method.name().substring(0, method.name().length() - 3) + "close); }";
                // Shared arrays are lent for the call as to a static method, inside the use of the handles.
                case "method" -> withRecord(method, "{ " + distinct(method.arguments()) + "try "
                        + entry(method, call + "__rjc.use()" + (passed.isEmpty() ? "" : ", " + passed) + ")")
                        + " finally { " + handles(method.arguments()).stream()
                                .map(handle -> handle + ".done(); ").collect(Collectors.joining()) + "} }");
                default -> withRecord(method, entry(method, call + passed + ")"));
            }));
        }
        for (var body : nativeBodies) {
            edits.add(new Edit(body.start(), body.end(), "{ throw new java.lang.IllegalStateException(\"RJC: "
                    + body.name() + " runs only in native code and has no JVM binding\"); }"));
        }
        edits.sort((left, right) -> Integer.compare(right.start(), left.start()));
        var source = new StringBuilder(java);
        for (var edit : edits) {
            if (edit.start() < 0 || edit.end() > source.length() || edit.body() && (source.charAt(edit.start()) != '{'
                    || source.charAt(edit.end() - 1) != '}')) {
                throw new IllegalArgumentException("native JAR requires a literal method-body brace in the Java source");
            }
            // Keep the line count so that positions in the remaining JVM code are unchanged.
            long lines = source.substring(edit.start(), edit.end()).chars().filter(character -> character == '\n').count();
            source.replace(edit.start(), edit.end(), edit.text() + "\n".repeat((int) lines));
        }
        return source.toString();
    }

    /**
     * The body of a method that may run Java code: that code can hold the same shared arrays and native objects, so the call has them
     * alone. Each is taken in a statement of its own and given back only if that succeeded: a call inside this one that is
     * refused must not end the loan of this one.
     */
    private static String alone(RustKernelEmitter.Binding method, String call) {
        var arguments = new ArrayList<>(method.arguments());
        if (method.role().equals("method")) arguments.addFirst("__rjc.use()");
        var before = new StringBuilder();
        var after = new StringBuilder();
        for (int index = 0; index < arguments.size(); index++) {
            String argument = arguments.get(index);
            String taken;
            String back;
            if (argument.endsWith("__rjc.use()")) {
                String handle = argument.substring(0, argument.length() - "use()".length());
                taken = handle + "useAlone()";
                back = handle + "doneAlone()";
            } else if (argument.startsWith(LEND) || argument.startsWith(LEND_COLUMNS)) {
                taken = argument.replaceFirst("lend\\(", "lendAlone(");
                back = argument.substring(0, argument.indexOf(',')).replaceFirst("lend\\(", "returnedAlone(") + ")";
            } else if (argument.startsWith(READ)) {
                // Any number of calls may read a view, and its close waits for none of them: it fails.
                taken = argument;
                back = argument.substring(0, argument.indexOf(',')).replaceFirst("lend\\(", "returned(") + ")";
            } else {
                continue;
            }
            before.append("long __rjc_alone").append(index).append(" = ").append(taken).append("; try { ");
            after.insert(0, " } finally { " + back + "; }");
            arguments.set(index, "__rjc_alone" + index);
        }
        boolean returns = method.scalar() == null || method.scalar().result() instanceof Primitive || RustRegionSource.handedResult(method.scalar());
        String invoke = call + String.join(", ", arguments) + ")";
        if (method.record() == null) return "{ " + before + (returns ? "return " : "") + invoke + ";" + after + " }";
        return switch (method.slots()) {
            case RustKernelEmitter.Binding.PACKED -> "{ " + before + "long __rjc_bits = " + invoke + "; return " + method.record() + ";" + after + " }";
            case RustKernelEmitter.Binding.ENCODED -> "{ " + before + "byte[] __rjc_bytes = " + invoke + "; " + method.record() + after + " }";
            default -> "{ dev.rjc.runtime.bridge.NativeResult __rjc_out = dev.rjc.runtime.bridge.NativeResult.take(" + method.slots() + "); try { "
                    + before + invoke + "; return " + method.record() + ";" + after + " } finally { __rjc_out.back(); } }";
        };
    }

    /** Starts the argument that lends a shared array to a native call; its name follows. */
    static final String LEND = "dev.rjc.runtime.bridge.SharedArray.lend(";

    /** The same for shared columns. */
    static final String LEND_COLUMNS = "dev.rjc.runtime.bridge.SharedColumns.lend(";

    /** The same for a view of a shared array. */
    static final String READ = "dev.rjc.runtime.bridge.SharedView.lend(";

    /**
     * The body of an entry method: the call, and after it the return of every shared array that was
     * lent. A view counts its readers, so it is returned only if it was lent, whatever else failed.
     */
    private static String entry(RustKernelEmitter.Binding method, String call) {
        boolean returns = method.scalar() == null || method.scalar().result() instanceof Primitive || RustRegionSource.handedResult(method.scalar());
        var views = method.arguments().stream().filter(argument -> argument.startsWith(READ)).toList();
        for (int index = 0; index < views.size(); index++) {
            int at = call.indexOf(views.get(index));
            call = call.substring(0, at) + "__rjc_view" + index + call.substring(at + views.get(index).length());
        }
        String statement = method.record() != null && method.slots() == RustKernelEmitter.Binding.PACKED
                ? "__rjc_bits = " + call + "; " : method.slots() == RustKernelEmitter.Binding.ENCODED ? "__rjc_bytes = " + call + "; " : (returns ? "return " : "") + call + "; ";
        String after = method.arguments().stream().filter(argument -> argument.startsWith(LEND) || argument.startsWith(LEND_COLUMNS))
                .map(argument -> argument.substring(0, argument.indexOf(',')).replaceFirst("lend\\(", "returned(") + "); ")
                .collect(Collectors.joining());
        String body = after.isEmpty() ? "{ " + statement + "}" : "{ try { " + statement + "} finally { " + after + "} }";
        for (int index = views.size() - 1; index >= 0; index--) {
            String lend = views.get(index);
            body = "{ long __rjc_view" + index + " = " + lend + "; try " + body + " finally { dev.rjc.runtime.bridge.SharedView.returned("
                    + lend.substring(READ.length(), lend.indexOf(',')) + "); } }";
        }
        return body;
    }

    /** critical names the exports that are proven short enough to be called without a thread transition. */
    private static String bindings(RustKernelEmitter.Translation translation, String name, Set<String> critical) {
        var code = new StringBuilder();
        if (!translation.packageName().isEmpty()) code.append("package ").append(translation.packageName()).append(";\n");
        String runtime = PackagedNative.class.getCanonicalName();
        code.append("final class ").append(name).append(" {\n").append(runtimeCheck(name))
                .append("  private static final java.lang.foreign.SymbolLookup LIB = ").append(runtime)
                .append(".open(").append(name).append(".class);\n");
        if (translation.bindings().stream().anyMatch(method -> method.scalar() != null && RustRegionSource.handedResult(method.scalar()))) {
            code.append(FFM_TEXT).append(FFM_ARRAYS);
        }
        code.append(JavaMethodCalls.pointers(translation.javaMethods()));
        code.append(translation.api().binding(name, runtime + ".api(LIB, index)", runtime + ".give(LIB, %s, %s)"));
        int meters = 0;
        for (var method : translation.bindings()) {
            boolean scalar = method.signature() == NativeSignature.SCALAR || method.signature() == NativeSignature.CHECKED_SCALAR;
            if (!method.role().isEmpty()) {
                if (RustRegionSource.hasSlices(method.scalar())) sliceBinding(code, method, runtime, meters++);
                else objectBinding(code, method, runtime);
                continue;
            }
            if (scalar && RustRegionSource.hasSlices(method.scalar())) {
                sliceBinding(code, method, runtime, meters++);
                continue;
            }
            boolean direct = critical.contains(method.signature().symbol(method.name()));
            code.append("  private static final java.lang.invoke.MethodHandle handle_").append(method.name())
                    .append(" = ").append(runtime).append(direct ? ".bindCritical(LIB, " : scalar ? ".bindScalar(LIB, " : ".bind(LIB, ")
                    .append(NativeSignature.class.getCanonicalName()).append(".").append(method.signature().name())
                    .append(", \"").append(method.name()).append("\"");
            if (scalar || direct) code.append(", ").append(method.arguments().size());
            code.append(");\n");
            String result = switch (method.signature()) {
                case SCALAR, CHECKED_SCALAR -> RustRegionSource.javaResult(method.scalar());
                default -> "int";
            };
            code.append("  static ").append(result).append(" call_").append(method.name());
            switch (method.signature()) {
                case TWO_INTS -> code.append("(int a, int b) { return ").append(runtime)
                        .append(".invoke(handle_").append(method.name()).append(", a, b); }\n");
                case READ_ONLY_INTS -> code.append("(int[] values) { java.util.Objects.requireNonNull(values, \"array argument\"); return ").append(NativeIntKernel.class.getCanonicalName())
                        .append(".invokeCopied(handle_").append(method.name()).append(", values); }\n");
                case OWNED_INT_ARRAY -> code.append("(int size) { return ").append(runtime)
                        .append(".invokeOwnedArray(handle_").append(method.name()).append(", size, ")
                        .append(method.elementBytes()).append("); }\n");
                case SCALAR, CHECKED_SCALAR -> scalarBinding(code, method, runtime);
            }
        }
        if (meters > 0) {
            code.append(meters(meters));
        }
        return code.append("}\n").toString();
    }

    /** The binding of a constructor or a method of a native object; a method receives the address first. */
    /** Checks, before a call that receives native objects, that the receiver and they are different objects. */
    private static String distinct(List<String> arguments) {
        var handles = handles(arguments);
        var checks = new StringBuilder();
        for (int first = 0; first < handles.size(); first++) {
            for (int second = first + 1; second < handles.size(); second++) {
                checks.append("dev.rjc.runtime.bridge.NativeHandle.distinct(").append(handles.get(first)).append(", ")
                        .append(handles.get(second)).append("); ");
            }
        }
        return checks.toString();
    }

    /** A method that returns a record: native code writes it into the slots of the thread, read after the call. */
    private static String withRecord(RustKernelEmitter.Binding method, String body) {
        if (method.record() == null) return body;
        if (method.slots() == RustKernelEmitter.Binding.PACKED) {
            return "{ long __rjc_bits = 0L; " + body + " return " + method.record() + "; }";
        }
        if (method.slots() == RustKernelEmitter.Binding.ENCODED) {
            return "{ byte[] __rjc_bytes = null; " + body + " " + method.record() + " }";
        }
        return "{ dev.rjc.runtime.bridge.NativeResult __rjc_out = dev.rjc.runtime.bridge.NativeResult.of(" + method.slots() + "); "
                + body + " return " + method.record() + "; }";
    }

    /** The handles of a call of a native object's method: its own, then those of the objects it receives. */
    private static List<String> handles(List<String> arguments) {
        String suffix = ".__rjc.use()";
        var handles = new ArrayList<String>(List.of("__rjc"));
        for (String argument : arguments) {
            if (argument.endsWith(suffix)) handles.add(argument.substring(0, argument.length() - ".use()".length()));
        }
        return handles;
    }

    /** The binding that frees the object that the constructor name made. */
    private static void closeBinding(StringBuilder code, String name, String runtime) {
        String close = name.substring(0, name.length() - 3) + "close";
        code.append("  private static final java.lang.invoke.MethodHandle handle_").append(close).append(" = ").append(runtime)
                .append(".bindScalar(LIB, ").append(NativeSignature.class.getCanonicalName()).append(".SCALAR, \"").append(close)
                .append("\", 1);\n")
                .append("  static void call_").append(close).append("(long handle) {\n")
                .append("    try { long freed = (long) handle_").append(close).append(".invokeExact(handle); }\n")
                .append("    catch (java.lang.RuntimeException | java.lang.Error failure) { throw failure; }\n")
                .append("    catch (java.lang.Throwable failure) { throw dev.rjc.runtime.bridge.JavaCalls.unchecked(failure); }\n")
                .append("  }\n");
    }

    private static void objectBinding(StringBuilder code, RustKernelEmitter.Binding method, String runtime) {
        boolean constructor = method.role().equals("new");
        boolean checked = method.signature() == NativeSignature.CHECKED_SCALAR;
        var parameters = method.scalar().parameters();
        String name = method.name();
        code.append("  private static final java.lang.invoke.MethodHandle handle_").append(name).append(" = ").append(runtime)
                .append(".bindScalar(LIB, ").append(NativeSignature.class.getCanonicalName()).append('.').append(method.signature().name())
                .append(", \"").append(name).append("\", ").append(parameters.size() + (constructor ? 0 : 1)).append(");\n");
        var declared = new ArrayList<String>();
        var passed = new ArrayList<String>();
        if (checked) passed.add("(java.lang.foreign.SegmentAllocator) scratch");
        if (!constructor) {
            declared.add("long handle");
            passed.add("handle");
        }
        for (int index = 0; index < parameters.size(); index++) {
            declared.add(method.javaTypes().get(index) + " arg" + index);
            passed.add(toBits((Primitive) parameters.get(index), "arg" + index));
        }
        String type = constructor ? "long" : RustRegionSource.javaResult(method.scalar());
        String result = constructor ? "return bits;" : type.equals("void") ? "" : "return " + resultFromBits(method.scalar()) + ";";
        String invoke = "handle_" + name + ".invokeExact(" + String.join(", ", passed) + ")";
        code.append("  static ").append(type).append(" call_").append(name).append("(").append(String.join(", ", declared)).append(") {\n")
                .append(checked ? "    try (var scratch = " + dev.rjc.runtime.bridge.NativeSlices.class.getCanonicalName() + ".scratch(16L)) {\n"
                        + "      long bits = " + runtime + ".result((java.lang.foreign.MemorySegment) " + invoke + ");\n"
                        : "    try {\n      long bits = (long) " + invoke + ";\n")
                .append("      ").append(result).append("\n")
                .append("    } catch (java.lang.RuntimeException | java.lang.Error failure) { throw failure; }\n")
                .append("    catch (java.lang.Throwable failure) { throw dev.rjc.runtime.bridge.JavaCalls.unchecked(failure); }\n")
                .append("  }\n");
        if (constructor) closeBinding(code, name, runtime);
    }

    /**
     * The binding of a method with slice parameters. Arrays up to the borrow limit are lent to
     * native code in place, by a critical call that may read and write the Java heap; longer ones
     * are copied to native memory and, when native code may write them, copied back. A critical
     * call holds off every safepoint until it returns, so a long array is lent only where the
     * method's meter expects a short call.
     */
    private static void sliceBinding(StringBuilder code, RustKernelEmitter.Binding method, String runtime, int meter) {
        var parameters = method.scalar().parameters();
        var slices = new java.util.TreeMap<Integer, RustRegionSource.SliceParameter>();
        var shape = new StringBuilder();
        for (int index = 0; index < parameters.size(); index++) {
            var slice = RustRegionSource.SliceParameter.of(parameters.get(index));
            if (slice != null) slices.put(index, slice);
            shape.append(slice == null ? 'V' : 'S');
        }
        String name = method.name();
        String support = dev.rjc.runtime.bridge.NativeSlices.class.getCanonicalName();
        String signature = NativeSignature.class.getCanonicalName() + "." + method.signature().name();
        for (String kind : method.callsJava() ? List.of("handle") : List.of("handle", "borrow")) {
            code.append("  private static final java.lang.invoke.MethodHandle ").append(kind).append('_').append(name)
                    .append(" = ").append(runtime).append(".bindSlices(LIB, ").append(signature).append(", \"").append(name)
                    .append("\", \"").append(shape).append("\", ").append(kind.equals("borrow")).append(");\n");
        }
        boolean checked = method.signature() == NativeSignature.CHECKED_SCALAR;
        var result = method.scalar().result() instanceof Primitive primitive ? primitive : null;
        boolean text = RustRegionSource.handedResult(method.scalar());
        // A method of a native object has the address of the object before its own parameters.
        int leading = parameters.size() - method.arguments().size();
        boolean constructor = method.role().equals("new");
        code.append("  static ").append(constructor ? "long" : RustRegionSource.javaResult(method.scalar())).append(" call_").append(name).append("(")
                .append(IntStream.range(0, parameters.size()).mapToObj(i -> slices.containsKey(i) && slices.get(i).text()
                                ? "java.lang.String text" + i : method.javaTypes().get(i) + " arg" + i)
                        .collect(Collectors.joining(", "))).append(") {\n");
        for (var slice : slices.entrySet()) {
            code.append(textArgument(slice.getValue(), slice.getKey(), method.arguments().get(slice.getKey() - leading)));
        }
        for (int index : slices.keySet()) {
            code.append("    java.util.Objects.requireNonNull(arg").append(index).append(", \"")
                    .append(argumentName(method.arguments().get(index - leading))).append("\");\n");
        }
        // Rust's rule for a slice that may be written: nothing else refers to its elements.
        for (int first : slices.keySet()) {
            for (int second : slices.tailMap(first, false).keySet()) {
                if (!slices.get(first).mutable() && !slices.get(second).mutable()) continue;
                code.append("    ").append(support).append(".exclusive(arg").append(first).append(".data, arg").append(first)
                        .append(".offset, arg").append(first).append(".length, arg").append(second).append(".data, arg")
                        .append(second).append(".offset, arg").append(second).append(".length);\n");
            }
        }
        for (var slice : slices.entrySet()) {
            int index = slice.getKey();
            code.append("    var heap").append(index).append(" = java.lang.foreign.MemorySegment.ofArray(arg").append(index)
                    .append(".data).asSlice((long) arg").append(index).append(".offset * ").append(slice.getValue().bytes())
                    .append(", (long) arg").append(index).append(".length * ").append(slice.getValue().bytes()).append(");\n");
        }
        if (method.callsJava()) {
            // Java code runs during the call, so the JVM cannot lend it memory of its heap: a safepoint would have to wait for it.
            code.append("    boolean few = true;\n    long elements = 0, copying = 0;\n    try {\n      long bits;\n      {\n        try (var scratch = ").append(support).append(".scratch(16L")
                    .append(slices.keySet().stream().map(index -> " + heap" + index + ".byteSize() + 8").collect(Collectors.joining())).append(")) {\n");
        } else code.append("    boolean few = ").append(slices.keySet().stream()
                        .map(index -> support + ".borrows(arg" + index + ".length)").collect(Collectors.joining(" && "))).append(";\n")
                .append("    long elements = ").append(slices.keySet().stream().map(index -> "(long) arg" + index + ".length").collect(Collectors.joining(" + ")))
                .append(";\n    boolean borrow = few || METERS[").append(meter).append("].lends(elements);\n");
        String started = "long started = few ? 0 : java.lang.System.nanoTime(); ";
        String took = " if (!few) METERS[" + meter + "].took(elements, java.lang.System.nanoTime() - started);";
        // A lent call needs native memory only for a checked result; a copied call for the copies too.
        String lent = started + "bits = " + sliceInvoke("borrow_" + name, "heap", parameters, slices, checked, runtime) + ";" + took;
        if (!method.callsJava()) code.append("    try {\n      long bits;\n      if (borrow) {\n        ")
                .append(checked ? "try (var scratch = " + support + ".scratch(16L)) { " + lent + " }" : lent)
                .append("\n      } else {\n        try (var scratch = ").append(support).append(".scratch(16L")
                .append(slices.keySet().stream().map(index -> " + heap" + index + ".byteSize() + 8").collect(Collectors.joining()))
                .append(")) {\n          long copying = few ? 0 : java.lang.System.nanoTime();\n");
        for (int index : slices.keySet()) {
            code.append("          var copy").append(index).append(" = scratch.copy(heap").append(index).append(");\n");
        }
        code.append("          if (!few) METERS[").append(meter).append("].copied(elements, java.lang.System.nanoTime() - copying);\n");
        String copied = started + "bits = " + sliceInvoke("handle_" + name, "copy", parameters, slices, checked, runtime) + ";" + took;
        var written = slices.entrySet().stream().filter(slice -> slice.getValue().mutable()).map(java.util.Map.Entry::getKey).toList();
        if (written.isEmpty()) {
            code.append("          ").append(copied).append("\n");
        } else {
            // Also after a fault: lent memory would hold what native code wrote before it.
            code.append("          try {\n            ").append(copied).append("\n          } finally {\n");
            for (int index : written) {
                code.append("            heap").append(index).append(".copyFrom(copy").append(index).append(");\n");
            }
            code.append("          }\n");
        }
        code.append("        }\n      }\n      ").append(constructor ? "return bits;" : text || result != null ? "return " + resultFromBits(method.scalar()) + ";" : "").append("\n")
                .append("    } catch (java.lang.RuntimeException | java.lang.Error failure) { throw failure; }\n")
                .append("    catch (java.lang.Throwable failure) { throw dev.rjc.runtime.bridge.JavaCalls.unchecked(failure); }\n")
                .append("  }\n");
        if (constructor) closeBinding(code, name, runtime);
    }

    /** The meters of a binding class: METERS[n] says whether long arrays are lent to its n-th method with slices. */
    static String meters(int count) {
        String meter = dev.rjc.runtime.support.LendMeter.class.getCanonicalName();
        return "  private static final " + meter + "[] METERS = " + meter + ".meters(" + count + ");\n";
    }

    /** The name of a parameter for a message: of an array the binding has the expression that makes its slice, with the name in quotes. */
    static String argumentName(String argument) {
        return argument.contains("\"") ? argument.substring(argument.indexOf('"') + 1, argument.lastIndexOf('"')) : argument;
    }

    /** For a String argument (a text slice): the line that makes its UTF-8 bytes, named as the other slices are. */
    static String textArgument(RustRegionSource.SliceParameter slice, int index, String name) {
        return slice.text() ? "    var arg" + index + " = " + dev.rjc.runtime.bridge.NativeText.class.getCanonicalName()
                + ".utf8(text" + index + ", \"" + name + "\");\n" : "";
    }

    private static String sliceInvoke(String handle, String memory, List<NativeIr.Type> parameters,
                                      java.util.Map<Integer, RustRegionSource.SliceParameter> slices, boolean checked, String runtime) {
        var arguments = new ArrayList<String>();
        if (checked) arguments.add("(java.lang.foreign.SegmentAllocator) scratch");
        for (int index = 0; index < parameters.size(); index++) {
            if (slices.containsKey(index)) {
                arguments.add(memory + index);
                arguments.add("(long) arg" + index + ".length");
            } else {
                arguments.add(toBits((Primitive) parameters.get(index), "arg" + index));
            }
        }
        String call = handle + ".invokeExact(" + String.join(", ", arguments) + ")";
        return checked ? runtime + ".result((java.lang.foreign.MemorySegment) " + call + ")" : "(long) " + call;
    }

    private static void scalarBinding(StringBuilder code, RustKernelEmitter.Binding method, String runtime) {
        var parameters = method.scalar().parameters();
        String args = IntStream.range(0, parameters.size()).mapToObj(i -> ((Primitive) parameters.get(i)).javaType
                + " arg" + i).collect(Collectors.joining(", "));
        String carriers = IntStream.range(0, parameters.size()).mapToObj(i -> toBits((Primitive) parameters.get(i), "arg" + i))
                .collect(Collectors.joining(", "));
        code.append("(").append(args).append(") {\n");
        String invoke = "handle_" + method.name() + ".invokeExact";
        if (method.signature() == NativeSignature.CHECKED_SCALAR) {
            // The memory for the result structure is the thread's own; an arena per call cost 30 ns.
            code.append("    try (var scratch = ").append(dev.rjc.runtime.bridge.NativeSlices.class.getCanonicalName()).append(".scratch(16L)) {\n")
                    .append("      var result = (java.lang.foreign.MemorySegment) ").append(invoke)
                    .append("((java.lang.foreign.SegmentAllocator) scratch")
                    .append(carriers.isEmpty() ? "" : ", " + carriers).append(");\n")
                    .append("      long bits = ").append(runtime).append(".result(result);\n");
        } else {
            code.append("    try {\n      long bits = (long) ").append(invoke).append("(").append(carriers).append(");\n");
        }
        boolean returns = method.scalar().result() instanceof Primitive || RustRegionSource.handedResult(method.scalar());
        code.append(returns ? "      return " + resultFromBits(method.scalar()) + ";\n" : "")
                .append("    } catch (java.lang.RuntimeException | java.lang.Error failure) { throw failure; }\n")
                .append("    catch (java.lang.Throwable failure) { throw dev.rjc.runtime.bridge.JavaCalls.unchecked(failure); }\n")
                .append("  }\n");
    }

    /** The Java value of a result: a primitive from its bits, or a String whose UTF-8 has bits bytes. */
    static String resultFromBits(NativeIr.Signature signature) {
        if (RustRegionSource.arrayResult(signature) != null) return "__rjc_array_" + RustRegionSource.arrayResult(signature).javaType + "(bits)";
        return RustRegionSource.textResult(signature) ? "__rjc_text(bits)" : fromBits((Primitive) signature.result());
    }

    /**
     * For a binding class with an array result: a new Java array of the count that the export returned, into
     * which rjc_text_take copies the waiting bytes; a boolean[] through bytes, which a segment of it cannot be.
     */
    static final String FFM_ARRAYS = java.util.stream.Stream.of(Primitive.values()).map(element -> element == Primitive.BOOL ? """
              static boolean[] __rjc_array_boolean(long count) throws java.lang.Throwable {
                byte[] bytes = new byte[java.lang.Math.toIntExact(count)];
                if ((long) handle___rjc_text.invokeExact(java.lang.foreign.MemorySegment.ofArray(bytes), count) != count) throw new java.lang.IllegalStateException("RJC native array was not waiting");
                boolean[] values = new boolean[bytes.length];
                for (int index = 0; index < values.length; index++) values[index] = bytes[index] != 0;
                return values;
              }
            """ : """
              static %1$s[] __rjc_array_%1$s(long count) throws java.lang.Throwable {
                %1$s[] values = new %1$s[java.lang.Math.toIntExact(count)];
                if ((long) handle___rjc_text.invokeExact(java.lang.foreign.MemorySegment.ofArray(values), count * %2$d) != count * %2$d) throw new java.lang.IllegalStateException("RJC native array was not waiting");
                return values;
              }
            """.formatted(element.javaType, element.bytes)).collect(Collectors.joining());

    /**
     * For a binding class with a String result: takes the UTF-8 that the export left, by a critical
     * call that writes the new array in place, and decodes it.
     */
    static final String FFM_TEXT = """
              private static final java.lang.invoke.MethodHandle handle___rjc_text = java.lang.foreign.Linker.nativeLinker()
                  .downcallHandle(LIB.find("rjc_text_take").orElseThrow(() -> new java.lang.IllegalStateException("missing native export rjc_text_take")),
                      java.lang.foreign.FunctionDescriptor.of(java.lang.foreign.ValueLayout.JAVA_LONG, java.lang.foreign.ValueLayout.ADDRESS,
                          java.lang.foreign.ValueLayout.JAVA_LONG), java.lang.foreign.Linker.Option.critical(true));
              static java.lang.String __rjc_text(long length) throws java.lang.Throwable {
                byte[] bytes = new byte[java.lang.Math.toIntExact(length)];
                long copied = (long) handle___rjc_text.invokeExact(java.lang.foreign.MemorySegment.ofArray(bytes), length);
                if (copied != length) throw new java.lang.IllegalStateException("RJC native string was not waiting");
                return new java.lang.String(bytes, java.nio.charset.StandardCharsets.UTF_8);
              }
            """;

    static String toBits(Primitive type, String value) {
        return switch (type) {
            case BOOL -> "(" + value + " ? 1L : 0L)";
            case F32 -> "(long) java.lang.Float.floatToRawIntBits(" + value + ")";
            case F64 -> "java.lang.Double.doubleToRawLongBits(" + value + ")";
            default -> "(long) " + value;
        };
    }

    static String fromBits(Primitive type) {
        return switch (type) {
            case BOOL -> "bits == 1L";
            case F32 -> "java.lang.Float.intBitsToFloat((int) bits)";
            case F64 -> "java.lang.Double.longBitsToDouble(bits)";
            default -> "(" + type.javaType + ") bits";
        };
    }

    /**
     * The runtime classes a native JAR carries. With the JNI boundary none of them uses the
     * foreign-function API, so the JAR loads on Java 21.
     */
    static List<Class<?>> supportClasses(boolean jni) {
        return SUPPORT.computeIfAbsent(jni, key -> List.copyOf(withReferences(listedClasses(key))));
    }

    private static final Map<Boolean, List<Class<?>>> SUPPORT = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The classes, and every class of dev.rjc.runtime.support that one of them refers to: the JVM bodies of the library
     * classes run in the JAR too (a method marked @Jvm), and a missing helper would only show when such a body runs.
     */
    private static List<Class<?>> withReferences(List<Class<?>> listed) {
        var classes = new java.util.LinkedHashSet<>(listed);
        var pending = new java.util.ArrayDeque<>(listed);
        while (!pending.isEmpty()) {
            for (String name : references(pending.remove())) {
                try {
                    var found = Class.forName(name.replace('/', '.'), false, NativeJarPackager.class.getClassLoader());
                    if (classes.add(found)) pending.add(found);
                } catch (ClassNotFoundException missing) {
                    throw new IllegalStateException("the runtime lacks a support class", missing);
                }
            }
        }
        return new ArrayList<>(classes);
    }

    private static final java.util.regex.Pattern SUPPORT_NAME = java.util.regex.Pattern.compile("dev/rjc/runtime/support/[A-Za-z0-9_$/]+");

    /** The support classes that this class's file names: in its constant pool every reference, also one in a signature, is plain text. */
    static Set<String> references(Class<?> type) {
        var names = new java.util.TreeSet<String>();
        try (var input = type.getResourceAsStream("/" + type.getName().replace('.', '/') + ".class")) {
            if (input == null) throw new IllegalStateException("missing runtime class: " + type.getName());
            var found = SUPPORT_NAME.matcher(new String(input.readAllBytes(), StandardCharsets.ISO_8859_1));
            while (found.find()) names.add(found.group());
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
        return names;
    }

    private static List<Class<?>> listedClasses(boolean jni) {
        var classes = new ArrayList<Class<?>>();
        var helpers = new ArrayList<Class<?>>(List.of(NativeTarget.class, dev.rjc.runtime.bridge.NativeHandle.class,
                dev.rjc.runtime.NativeObject.class, dev.rjc.runtime.bridge.SharedArray.class, dev.rjc.runtime.bridge.SharedView.class, dev.rjc.runtime.bridge.SharedColumns.class, dev.rjc.runtime.bridge.SharedColumnsView.class,
                dev.rjc.runtime.bridge.Lendable.class, dev.rjc.runtime.task.Tasks.class, dev.rjc.runtime.task.Task.class,
                dev.rjc.runtime.task.Views.class, dev.rjc.runtime.task.Later.class, dev.rjc.runtime.task.Awaitable.class, dev.rjc.runtime.task.Report.class, dev.rjc.runtime.task.Totals.class, dev.rjc.runtime.bridge.SharedStoreView.class,
                dev.rjc.runtime.bridge.SharedStore.class, dev.rjc.runtime.bridge.ChunkResults.class, dev.rjc.runtime.bridge.Selection.class, dev.rjc.runtime.bridge.Groups.class, dev.rjc.runtime.bridge.SharedIds.class, dev.rjc.runtime.bridge.Id.class, dev.rjc.runtime.support.SliceRules.class, dev.rjc.runtime.bridge.NativeText.class, dev.rjc.runtime.bridge.NativeImports.class, RuntimeVersion.class, dev.rjc.runtime.support.Java8.class, dev.rjc.runtime.bridge.JvmFaults.class, NativeMemoryBudget.class, dev.rjc.runtime.Jvm.class, dev.rjc.runtime.NativeOnly.class, dev.rjc.runtime.Columnar.class, dev.rjc.runtime.SameLength.class,
                dev.rjc.runtime.Guarantee.class, dev.rjc.runtime.support.RustEq.class, dev.rjc.runtime.bridge.NativeResult.class,
                // Rust's &mut T of a collection value (an entry's or_insert, get_mut).
                dev.rjc.runtime.Place.class, dev.rjc.rust.RustException.class, dev.rjc.runtime.Try.class, dev.rjc.runtime.support.RustText.class, dev.rjc.runtime.support.Counted.class,
                dev.rjc.runtime.support.LendMeter.class, dev.rjc.runtime.support.OsText.class, dev.rjc.runtime.support.PathParts.class, dev.rjc.runtime.support.AbsolutePath.class, dev.rjc.runtime.support.Streams.class,
                dev.rjc.runtime.support.PipeBuffer.class, dev.rjc.runtime.support.DiskErrors.class, dev.rjc.runtime.support.OpenFile.class, dev.rjc.runtime.support.Disk.class,
                dev.rjc.runtime.support.net.NetAddress.class, dev.rjc.runtime.support.net.OpenSocket.class,
                dev.rjc.runtime.support.process.ChildEnd.class, dev.rjc.runtime.support.process.Launch.class, dev.rjc.runtime.support.process.Shown.class,
                dev.rjc.runtime.support.process.StreamSource.class, dev.rjc.runtime.support.process.Variables.class));
        helpers.addAll(jni ? List.of(dev.rjc.runtime.bridge.JniNative.class)
                : List.of(PackagedNative.class, NativeSignature.class, NativeIntKernel.class, dev.rjc.runtime.bridge.NativeSlices.class, dev.rjc.runtime.bridge.JavaCalls.class, dev.rjc.runtime.bridge.Thrown.class));
        for (Class<?> helper : helpers) {
            classes.add(helper);
            classes.addAll(List.of(helper.getDeclaredClasses()));
        }
        // The generated Rust library classes, for JVM code in the JAR, and the Option they return.
        try {
            classes.add(Class.forName("dev.rjc.runtime.bridge.NativeLibraryFile"));
            var cleaner = Class.forName("dev.rjc.runtime.bridge.NativeCleaner");
            classes.add(cleaner);
            classes.add(dev.rjc.runtime.bridge.RustBytes.class);
            classes.add(dev.rjc.runtime.bridge.Crossing.class);
            classes.add(dev.rjc.runtime.bridge.Fields.class);
            classes.add(dev.rjc.runtime.bridge.ProgramError.class);
            classes.addAll(List.of(dev.rjc.runtime.bridge.ProgramError.class.getDeclaredClasses()));
            classes.addAll(List.of(dev.rjc.runtime.bridge.Crossing.class.getDeclaredClasses()));
            classes.addAll(List.of(cleaner.getDeclaredClasses()));
            for (String name : List.of("CommandLine", "Programs", "Relay")) classes.add(Class.forName("dev.rjc.runtime.support.process." + name));
            var errors = Class.forName("dev.rjc.runtime.support.net.NetErrors");
            classes.add(errors);
            classes.addAll(List.of(errors.getDeclaredClasses()));
            var primitives = Class.forName("dev.rjc.runtime.bridge.SharedPrimitives");
            classes.add(primitives);
            classes.add(Class.forName("dev.rjc.runtime.bridge.SharedMemory"));
            classes.add(Class.forName("dev.rjc.runtime.task.Readers"));
            classes.add(Class.forName("dev.rjc.runtime.task.Values"));
            classes.add(Class.forName("dev.rjc.runtime.task.Values$1"));
            classes.addAll(List.of(primitives.getDeclaredClasses()));
            for (String name : RustIntrinsic.RUNTIME_CLASSES) {
                var generated = Class.forName(name);
                classes.add(generated);
                classes.addAll(List.of(generated.getDeclaredClasses()));
            }
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException("the runtime lacks a generated Rust library class", missing);
        }
        return classes;
    }

    /** The runtime classes of each boundary for javac, one JAR: written once in each JVM, and deleted when it ends. */
    private static final Map<Boolean, Path> STAGED = new java.util.concurrent.ConcurrentHashMap<>();
    /** The runtime classes of a boundary for a release, by JAR entry: read, and rewritten for an older release, once. */
    private static final Map<String, Map<String, byte[]>> RUNTIME = new java.util.concurrent.ConcurrentHashMap<>();

    /** The files in META-INF/licenses of every native JAR, and the resources with their texts. */
    static final Map<String, String> NOTICES = Map.of("RJC.txt", "RJC-license.txt", "Rust-std.txt", "Rust-std-license.txt");

    private static Path stagedRuntime(boolean jni) throws IOException {
        try {
            return STAGED.computeIfAbsent(jni, key -> {
                try {
                    Path support = Files.createTempFile("rjc-runtime-" + (jni ? "jni" : "ffm") + "-", ".jar");
                    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                        try {
                            Files.deleteIfExists(support);
                        } catch (IOException ignored) {
                            // A file the system still holds stays in the temporary directory.
                        }
                    }));
                    return classJar(support, runtimeClasses(jni, FFM_RELEASE));
                } catch (IOException failure) {
                    throw new java.io.UncheckedIOException(failure);
                }
            });
        } catch (java.io.UncheckedIOException failure) {
            throw failure.getCause();
        }
    }

    private static Map<String, byte[]> runtimeClasses(boolean jni, int release) throws IOException {
        try {
            return RUNTIME.computeIfAbsent(jni + "/" + release, key -> {
                try {
                    var classes = new LinkedHashMap<String, byte[]>();
                    for (Class<?> runtime : supportClasses(jni)) {
                        String name = runtime.getName().replace('.', '/') + ".class";
                        try (var input = runtime.getResourceAsStream("/" + name)) {
                            if (input == null) throw new IOException("missing runtime helper: " + name);
                            classes.put(name, input.readAllBytes());
                        }
                    }
                    if (release >= JniBoundary.COMPILED_RELEASE) return Map.copyOf(classes);
                    return Map.copyOf(lowered(release, classes));
                } catch (IOException failure) {
                    throw new java.io.UncheckedIOException(failure);
                }
            });
        } catch (java.io.UncheckedIOException failure) {
            throw failure.getCause();
        }
    }

    /** Class files as one JAR without compression: Windows takes seconds to make a thousand small files, and to read them again. */
    static Path classJar(Path output, Map<String, byte[]> classes) throws IOException {
        try (var jar = new java.util.zip.ZipOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(output), 1 << 16))) {
            for (var entry : new java.util.TreeMap<>(classes).entrySet()) {
                var stored = new java.util.zip.ZipEntry(entry.getKey());
                var sum = new java.util.zip.CRC32();
                sum.update(entry.getValue());
                stored.setMethod(java.util.zip.ZipEntry.STORED);
                stored.setSize(entry.getValue().length);
                stored.setCrc(sum.getValue());
                jar.putNextEntry(stored);
                jar.write(entry.getValue());
            }
        }
        return output;
    }

    /** Class files by JAR entry, rewritten and checked for a Java release below 17 as {@link #downgrade} does it on disk. */
    static Map<String, byte[]> lowered(int release, Map<String, byte[]> classes) throws IOException {
        var named = new LinkedHashMap<String, byte[]>();
        classes.forEach((entry, bytes) -> named.put(entry.substring(0, entry.length() - ".class".length()), bytes));
        var lowered = new LinkedHashMap<String, byte[]>();
        checked(release, ClassDowngrade.apply(named, release)).forEach((name, bytes) -> lowered.put(name + ".class", bytes));
        return lowered;
    }

    /**
     * Rewrites every class file under the roots, in place, for a Java release below 17, and fails
     * when the classes use a class, method or field of the Java library that the release lacks.
     */
    static void downgrade(int release, List<Path> roots) throws IOException {
        var classes = new LinkedHashMap<String, byte[]>();
        var files = new LinkedHashMap<String, Path>();
        for (Path root : roots) {
            try (var walk = Files.walk(root)) {
                for (Path file : walk.filter(path -> path.toString().endsWith(".class")).sorted().toList()) {
                    String relative = root.relativize(file).toString().replace('\\', '/');
                    String name = relative.substring(0, relative.length() - ".class".length());
                    if (files.put(name, file) != null) throw new IllegalArgumentException("class " + name + " exists twice");
                    classes.put(name, Files.readAllBytes(file));
                }
            }
        }
        var lowered = checked(release, ClassDowngrade.apply(classes, release));
        for (var entry : lowered.entrySet()) Files.write(files.get(entry.getKey()), entry.getValue());
    }

    /** The classes, after a check that they use nothing of the Java library that the release lacks. */
    private static Map<String, byte[]> checked(int release, Map<String, byte[]> lowered) throws IOException {
        try (var api = JavaApi.of(release)) {
            var missing = api.missing(lowered);
            if (!missing.isEmpty()) {
                throw new IllegalArgumentException("the program uses what Java " + release + " does not have:\n  "
                        + String.join("\n  ", missing));
            }
        }
        return lowered;
    }

    /** Adds a list of options with one value each to a set, where each is once. */
    private static void pairs(List<String> options, java.util.Set<List<String>> to) {
        for (int index = 0; index < options.size(); index += 2) to.add(List.copyOf(options.subList(index, index + 2)));
    }

    /** What rustc answers that does not depend on the program, asked once in each JVM. */
    private static final Map<List<String>, String> ANSWERS = new java.util.concurrent.ConcurrentHashMap<>();

    private static String asked(Path logs, String name, String rustc, String... arguments) throws IOException, InterruptedException {
        var key = new ArrayList<>(List.of(rustc));
        key.addAll(List.of(arguments));
        String known = ANSWERS.get(key);
        if (known != null) return known;
        String answer = rustCommand(logs, name, rustc, arguments);
        ANSWERS.put(List.copyOf(key), answer);
        return answer;
    }

    /** The name and descriptor of every method of a binding class that other classes call. */
    private static java.util.Set<String> callMethods(Path classFile) throws IOException {
        var node = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader(Files.readAllBytes(classFile)).accept(node, org.objectweb.asm.ClassReader.SKIP_CODE);
        var calls = new java.util.TreeSet<String>();
        for (var method : node.methods) {
            if (method.name.startsWith("call_")) calls.add(method.name + method.desc);
        }
        return calls;
    }

    private static void compileJava(Path primary, Path helper, List<Path> additional, Path classes, Path support, int release, Path... jars)
            throws IOException {
        var sources = new ArrayList<>(List.of(primary, helper));
        sources.addAll(additional);
        compileJava(sources, classes, support, release, jars);
    }

    private static void compileJava(List<Path> sources, Path classes, Path support, int release, Path... more) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required");
        try (var files = compiler.getStandardFileManager(null, null, java.nio.charset.StandardCharsets.UTF_8)) {
            // The names of parameters are for IDEs. Concatenation without a bootstrap method of Java 9, so that the classes can be rewritten for Java 8.
            var options = List.of("--release", Integer.toString(release), "-proc:none", "-parameters", "-XDstringConcat=inline",
                    "-classpath", java.util.stream.Stream.concat(java.util.stream.Stream.of(support), java.util.Arrays.stream(more)).map(Path::toString)
                            .collect(Collectors.joining(java.io.File.pathSeparator)), "-sourcepath", "", "-d", classes.toString());
            if (!compiler.getTask(null, files, null, options, null, files.getJavaFileObjectsFromPaths(sources)).call()) {
                throw new IllegalArgumentException("javac rejected generated bindings or application sources");
            }
        }
    }

    private static void jar(Path output, Path classes, Map<String, byte[]> support, Map<String, Path> libraries,
                            Map<String, String> digests, String main, String sourceDigest, String boundary,
                            int release, Path versioned, Map<String, byte[]> versionedSupport, boolean separate) throws IOException {
        boolean jni = !boundary.equals(FFM);
        var manifest = new Manifest();
        var attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.putValue("RJC-Format", "native-2");
        attributes.putValue("RJC-Boundary", boundary);
        attributes.putValue("RJC-Java-Release", Integer.toString(release));
        if (versioned != null) attributes.put(Attributes.Name.MULTI_RELEASE, "true");
        attributes.putValue(RUNTIME_VERSION, Long.toString(RuntimeVersion.ABI));
        // The JVM looks there too when this JAR is on the class path or run with -jar.
        if (separate) attributes.put(Attributes.Name.CLASS_PATH, RUNTIME_JAR);
        attributes.putValue("RJC-Source-SHA-256", sourceDigest);
        for (var entry : digests.entrySet()) {
            var nativeAttributes = new Attributes();
            nativeAttributes.putValue("RJC-SHA-256", entry.getValue());
            manifest.getEntries().put(entry.getKey(), nativeAttributes);
        }
        if (!main.isBlank()) {
            if (!main.matches("[A-Za-z_$][A-Za-z_0-9$]*(\\.[A-Za-z_$][A-Za-z_0-9$]*)*")
                    || !Files.isRegularFile(classes.resolve(main.replace('.', '/') + ".class"))) {
                throw new IllegalArgumentException("missing or invalid main class: " + main);
            }
            attributes.put(Attributes.Name.MAIN_CLASS, main);
            attributes.putValue("Enable-Native-Access", "ALL-UNNAMED");
        }
        try (var jar = new JarOutputStream(Files.newOutputStream(output), manifest);
             var sources = Files.walk(classes)) {
            for (Class<?> runtime : supportClasses(jni)) {
                String entry = runtime.getName().replace('.', '/') + ".class";
                if (Files.exists(classes.resolve(entry))) throw new IllegalArgumentException("source shadows packaged runtime: " + entry);
                if (!separate) add(jar, entry, support.get(entry));
            }
            for (Path file : sources.filter(Files::isRegularFile).sorted().toList()) {
                add(jar, classes.relativize(file).toString().replace('\\', '/'), file);
            }
            if (versioned != null) {
                // Seen only by Java 22 and later: the binding class over the foreign-function API and
                // the runtime classes it needs.
                String prefix = "META-INF/versions/" + FFM_RELEASE + "/";
                var base = supportClasses(true);
                for (Class<?> runtime : supportClasses(false)) {
                    if (separate || base.contains(runtime)) continue;
                    String entry = runtime.getName().replace('.', '/') + ".class";
                    add(jar, prefix + entry, versionedSupport.get(entry));
                }
                try (var bindings = Files.walk(versioned)) {
                    for (Path file : bindings.filter(Files::isRegularFile).sorted().toList()) {
                        add(jar, prefix + versioned.relativize(file).toString().replace('\\', '/'), file);
                    }
                }
            }
            for (var library : libraries.entrySet()) add(jar, library.getKey(), library.getValue());
        }
    }

    static final String RUNTIME_JAR = "rjc-runtime.jar", RUNTIME_VERSION = "RJC-Runtime-Version";

    /** The first thing a binding class does: it needs a runtime that serves the version it was built for. */
    static String runtimeCheck(String binding) {
        String owner = binding.substring(binding.startsWith("__RjcNative_") ? "__RjcNative_".length() : 0);
        return "  static {\n    try {\n      " + RuntimeVersion.class.getName() + ".require(" + RuntimeVersion.ABI + "L, " + binding + ".class);\n"
                + "    } catch (java.lang.NoClassDefFoundError missing) {\n      throw new java.lang.IllegalStateException(\"the native code of " + owner + " needs the RJC runtime, version "
                + RuntimeVersion.ABI + " or later: " + RUNTIME_JAR + " is not on the class path, or only an older one\", missing);\n    }\n  }\n";
    }

    /**
     * The runtime classes as a JAR of their own, for every native JAR of a program: Java 8 and later, with the foreign-function classes seen by Java
     * 22 and later. A newer one that is there stays, because it serves the JARs of this version too.
     */
    static void runtimeJar(Path output) throws IOException {
        if (Files.isRegularFile(output)) {
            try (var there = new java.util.jar.JarFile(output.toFile())) {
                String version = there.getManifest() == null ? null : there.getManifest().getMainAttributes().getValue(RUNTIME_VERSION);
                if (version == null) throw new IllegalArgumentException(output + " is there and is no RJC runtime: move it away");
                if (Long.parseLong(version) > RuntimeVersion.ABI) return;
            }
        }
        var manifest = new Manifest();
        var attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.put(Attributes.Name.MULTI_RELEASE, "true");
        attributes.putValue(RUNTIME_VERSION, Long.toString(RuntimeVersion.ABI));
        attributes.putValue("Automatic-Module-Name", "dev.rjc.runtime");
        var base = new java.util.TreeMap<>(runtimeClasses(true, JniBoundary.RELEASES.stream().mapToInt(Integer::intValue).min().orElseThrow()));
        var later = new java.util.TreeMap<>(runtimeClasses(false, FFM_RELEASE));
        later.keySet().removeAll(base.keySet());
        Path made = Files.createTempFile(output.getParent(), "rjc-runtime-", ".new");
        try {
            try (var jar = new JarOutputStream(Files.newOutputStream(made), manifest)) {
                for (var entry : base.entrySet()) add(jar, entry.getKey(), entry.getValue());
                for (var entry : later.entrySet()) add(jar, "META-INF/versions/" + FFM_RELEASE + "/" + entry.getKey(), entry.getValue());
            }
            Files.move(made, output, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(made);
        }
    }

    private static void add(JarOutputStream jar, String name, byte[] content) throws IOException {
        jar.putNextEntry(new JarEntry(name));
        jar.write(content);
        jar.closeEntry();
    }

    private static void add(JarOutputStream jar, String name, Path file) throws IOException {
        jar.putNextEntry(new JarEntry(name));
        Files.copy(file, jar);
        jar.closeEntry();
    }

    private static boolean hasTargetStd(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) return false;
        try (var entries = Files.newDirectoryStream(directory, "libstd-*.rlib")) {
            return entries.iterator().hasNext();
        }
    }

    static String sha256(Path path) throws IOException { return sha256(Files.readAllBytes(path)); }

    private static String sourceDigest(String source) {
        return sha256(source.replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8));
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 unavailable", failure);
        }
    }

    /** The compiler where none was named, chosen as every command of RJC does, and with leave what a build for these systems misses. */
    private static String compiler(List<NativeTarget> targets, boolean install) throws IOException, InterruptedException {
        if (install) RunCommand.installMissing(System.out);
        String compiler = RunCommand.rustc("");
        if (install) RunCommand.installTargets(targets, compiler, System.out);
        return compiler;
    }

    /**
     * Compiles one library with rustc. With {@code -Drjc.libraryCache=<directory>} a library that
     * rustc already made from the same source, the same arguments and the same compiler is copied
     * from there instead; the key is the SHA-256 of all three. Off unless the property is set.
     */
    private static void link(Path logs, String name, String rustc, List<String> command, Profile profile, Path library, Path rust, String rustcVersion)
            throws IOException, InterruptedException {
        var key = new ArrayList<>(command);
        key.addAll(profile.key());
        Path cached = cached(rustcVersion, rust, rust, library, key, library.getFileName().toString());
        if (cached != null && Files.isRegularFile(cached)) {
            Files.copy(cached, library);
            used(cached);
            System.out.println("RJC library cache: reused " + cached.getFileName());
            return;
        }
        var arguments = new ArrayList<>(command);
        arguments.addAll(profile.arguments());
        rustCommand(logs, name, rustc, arguments.toArray(String[]::new));
        if (cached != null) store(cached, Files.readAllBytes(library));
    }

    /** The cache file for what rustc makes of a source with these arguments, or null without a cache. */
    private static Path cached(String rustcVersion, Path content, Path source, Path output, List<String> command, String name)
            throws IOException {
        String directory = System.getProperty("rjc.libraryCache", "");
        if (directory.isBlank()) return null;
        var key = new StringBuilder(rustcVersion).append('\n').append(Files.readString(content));
        String before = "";
        for (String whole : command) {
            String argument = PlaceNames.key(before, whole);
            before = whole;
            key.append('\n').append(argument.equals(output.toString()) ? "<library>"
                    : argument.equals(source.toString()) ? "<source>" : SmallBlocks.key(RustCrate.key(argument)));
        }
        return Path.of(directory).resolve(sha256(key.toString().getBytes(StandardCharsets.UTF_8)) + "-" + name);
    }

    /** Marks a cache file as used now: the test task deletes those that were not used for days. */
    private static void used(Path cached) {
        try {
            Files.setLastModifiedTime(cached, java.nio.file.attribute.FileTime.from(java.time.Instant.now()));
        } catch (IOException ignored) {
            // Another build may be reading it; its age only decides when it is deleted.
        }
    }

    private static void store(Path cached, byte[] content) throws IOException {
        Files.createDirectories(cached.getParent());
        Path staged = Files.createTempFile(cached.getParent(), "staged-", ".tmp");
        Files.write(staged, content);
        try {
            Files.move(staged, cached, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException raced) {
            // Another build stored the same file first.
            Files.deleteIfExists(staged);
        }
    }

    /** One library of a target: the baseline one, or the one for newer processors. */
    private record LibraryBuild(String name, Path directory, List<String> command, Path library, Profile profile) {}

    /**
     * Links the libraries of one target at the same time. The code is examined before, when the
     * build depends on the result. When it decides only how a method is called, both run at once,
     * and a failure costs the faster call, not the build. rustc writes the code to examine for all
     * libraries at the same time; they are examined in order, so that the report does not depend on
     * which finishes first.
     */
    private static void checkAndLink(GuaranteeCheck check, List<LibraryBuild> builds, String rustc, Path rust, Path checked,
                                     String rustcVersion) throws IOException, InterruptedException {
        var codes = new ArrayList<java.util.concurrent.FutureTask<Compiled>>();
        if (checked != null) {
            for (var build : builds) {
                codes.add(started("rjc-code " + build.name(), () -> llvmIr(build, "guarantees", rustc, rust, checked, rustcVersion, false)));
            }
        }
        if (checked != null && check.required()) {
            Throwable failed = null;
            for (int index = 0; index < builds.size(); index++) {
                // Every rustc is waited for, also after a failure.
                try {
                    var code = result(codes.get(index));
                    if (failed == null) examine(check, builds.get(index), code, rustc, rust, checked, rustcVersion);
                } catch (IOException | InterruptedException | RuntimeException failure) {
                    if (failed == null) failed = failure;
                }
            }
            rethrow(failed);
        }
        var links = new ArrayList<java.util.concurrent.FutureTask<Void>>();
        for (var build : builds) {
            links.add(started("rjc-link " + build.name(), () -> {
                link(build.directory(), "link", rustc, build.command(), build.profile(), build.library(), rust, rustcVersion);
                return null;
            }));
        }
        if (checked != null && !check.required()) {
            for (int index = 0; index < builds.size(); index++) {
                try {
                    examine(check, builds.get(index), result(codes.get(index)), rustc, rust, checked, rustcVersion);
                } catch (IOException | RuntimeException failure) {
                    check.stopInferring();
                    System.err.println("RJC note: short methods use ordinary native calls, because their analysis failed: "
                            + String.valueOf(failure.getMessage()).lines().findFirst().orElse(""));
                }
            }
        }
        // Every link is waited for before the first failure is reported: no rustc outlives the build.
        Throwable failed = null;
        for (var link : links) {
            try {
                result(link);
            } catch (IOException | InterruptedException | RuntimeException failure) {
                if (failed == null) failed = failure;
            }
        }
        rethrow(failed);
    }

    private static <T> java.util.concurrent.FutureTask<T> started(String name, java.util.concurrent.Callable<T> work) {
        var task = new java.util.concurrent.FutureTask<>(work);
        var thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
        return task;
    }

    /** What the task made, or its own failure. */
    private static <T> T result(java.util.concurrent.FutureTask<T> task) throws IOException, InterruptedException {
        try {
            return task.get();
        } catch (java.util.concurrent.ExecutionException failure) {
            rethrow(failure.getCause());
            throw new IllegalStateException(failure);
        }
    }

    private static void rethrow(Throwable failed) throws IOException, InterruptedException {
        if (failed == null) return;
        if (failed instanceof IOException failure) throw failure;
        if (failed instanceof InterruptedException failure) throw failure;
        if (failed instanceof RuntimeException failure) throw failure;
        if (failed instanceof Error failure) throw failure;
        throw new IllegalStateException(failed);
    }

    /** Below this many exported functions the source stays one module, and rustc compiles it as before. */
    static final int MODULE_EXPORTS = 512;
    private static final int MODULES = 16;

    /**
     * Puts the exported functions of a large source into modules. rustc never divides a module
     * between its code generation units, so a source in one module is optimized on one processor:
     * 60 s for the 7,900 exports of the generated example, 16 s in 16 modules (measured,
     * docs/BENCHMARK-RESULTS.md). Export names do not contain the module.
     */
    static String inModules(String rust) {
        var root = new StringBuilder();
        var exports = new ArrayList<String>();
        var item = new StringBuilder();
        boolean exported = false;
        for (String line : rust.split("\n", -1)) {
            item.append(line).append('\n');
            exported |= line.equals("#[no_mangle]");
            if (!line.equals("}")) continue;
            if (exported) exports.add(item.toString());
            else root.append(item);
            item.setLength(0);
            exported = false;
        }
        root.append(item);
        if (exports.size() < MODULE_EXPORTS) return rust;
        int size = Math.ceilDiv(exports.size(), MODULES);
        for (int start = 0, module = 0; start < exports.size(); start += size, module++) {
            root.append("#[allow(unused_imports)]\nuse rjc_exports_").append(module).append("::*;\nmod rjc_exports_").append(module)
                    .append(" {\nuse super::*;\n");
            exports.subList(start, Math.min(exports.size(), start + size)).forEach(root::append);
            root.append("}\n");
        }
        return root.toString();
    }

    /** The LLVM IR rustc wrote, and what it printed. */
    private record Compiled(String code, String printed) {}

    private static void examine(GuaranteeCheck check, LibraryBuild build, Compiled compiled, String rustc, Path rust, Path checked,
                                String rustcVersion) throws IOException, InterruptedException {
        check.examine(build.name(), compiled.code(), () -> {
            var loops = llvmIr(build, "loops", rustc, rust, checked, rustcVersion, false, "-C", "passes=" + CompiledEffects.LOOP_PASSES);
            return CompiledEffects.read(loops.code(), loops.printed());
        }, () -> CompiledEffects.read(llvmIr(build, "optimized", rustc, rust, checked, rustcVersion, true).code()));
    }

    /**
     * What rustc makes of the checked source with the arguments of the library, before LLVM
     * optimizes it, or with optimized after: the arguments that choose the target and its features decide which library code
     * is used. It is kept in the library cache too, compressed, under the same kind of key.
     */
    private static Compiled llvmIr(LibraryBuild build, String name, String rustc, Path rust, Path checked, String rustcVersion,
                                   boolean optimized, String... more) throws IOException, InterruptedException {
        Path output = build.directory().resolve(name + ".ll");
        var arguments = new ArrayList<>(build.command());
        arguments.replaceAll(argument -> argument.equals(build.library().toString()) ? output.toString()
                : argument.equals(rust.toString()) ? checked.toString() : argument);
        arguments.addAll(optimized ? List.of("--emit=llvm-ir", "-C", "codegen-units=1")
                : List.of("--emit=llvm-ir", "-C", "no-prepopulate-passes", "-C", "codegen-units=1"));
        arguments.addAll(List.of(more));
        // The optimized code that a guarantee examines is that of the library, with its profile.
        var key = new ArrayList<>(arguments);
        if (optimized && build.profile().use() != null) {
            arguments.addAll(build.profile().arguments());
            key.addAll(build.profile().key());
        }
        Path cached = cached(rustcVersion, checked, checked, output, key, name + ".ll.gz");
        if (cached != null && Files.isRegularFile(cached)) {
            try (var input = new java.io.DataInputStream(new java.util.zip.GZIPInputStream(Files.newInputStream(cached), 1 << 16))) {
                byte[] printed = input.readNBytes(input.readInt());
                var kept = new Compiled(new String(input.readAllBytes(), StandardCharsets.UTF_8), new String(printed, StandardCharsets.UTF_8));
                used(cached);
                return kept;
            }
        }
        String printed = rustCommand(build.directory(), name, rustc, arguments.toArray(String[]::new));
        byte[] code = Files.readAllBytes(output);
        if (cached != null) {
            var bytes = new java.io.ByteArrayOutputStream();
            try (var packed = new java.io.DataOutputStream(new java.util.zip.GZIPOutputStream(bytes, 1 << 16) {{ def.setLevel(1); }})) {
                byte[] text = printed.getBytes(StandardCharsets.UTF_8);
                packed.writeInt(text.length);
                packed.write(text);
                packed.write(code);
            }
            store(cached, bytes.toByteArray());
        }
        return new Compiled(new String(code, StandardCharsets.UTF_8), printed);
    }

    /**
     * One more build of the first target's baseline library with LLVM's remarks (OptimizationRemarks), written to report.
     * The library it makes is not packaged.
     */
    private static void remarks(Path work, String rustc, List<String> command, Path library, Path rust, Path report)
            throws IOException, InterruptedException {
        var arguments = new ArrayList<>(command);
        arguments.set(arguments.indexOf(library.toString()), work.resolve("remarks-" + library.getFileName()).toString());
        arguments.addAll(OptimizationRemarks.arguments());
        String printed = rustCommand(work, "rustc-remarks", rustc, arguments.toArray(String[]::new));
        String text = OptimizationRemarks.render(OptimizationRemarks.read(Files.readString(rust), rust, printed));
        Path parent = report.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        System.out.println("RJC optimization report: " + Files.writeString(report, text).toAbsolutePath());
    }

    /** What helps when rustc is there and the linker that it calls is not. */
    static String linkerHelp(String said, List<String> arguments) {
        var missing = java.util.regex.Pattern.compile("linker `([^`]+)` not found").matcher(said);
        int named = arguments.indexOf("--target");
        if (!missing.find() || named < 0) return "";
        String target = arguments.get(named + 1).replace("-gnullvm", "-msvc"), variable = SystemParts.variable(target);
        String start = "\nRust has no linker for " + target + " here: it looked for " + missing.group(1) + ". ";
        if (arguments.contains("linker=" + missing.group(1))) return start + "That one is named in " + variable + ": correct it, or unset it for the usual one";
        return start + (target.endsWith("-msvc")
                ? "Install the C++ build tools of Visual Studio, or use RJC's own Rust, which needs none: run  rjc install-rust  and build with --own-rust (Gradle task: -PrjcOwnRust=true)"
                : target.contains("-apple-") ? "Install Apple's command line tools:  xcode-select --install" : "Install a C compiler, such as gcc")
                + ". Another linker can be named in " + variable;
    }

    private static String rustCommand(Path logs, String name, String executable, String... arguments)
            throws IOException, InterruptedException {
        var command = new ArrayList<>(List.of(executable));
        command.addAll(List.of(arguments));
        Path log = logs.resolve(name + ".txt");
        var builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile());
        SystemParts.environment(builder.environment(), command);
        var process = builder.start();
        int status = process.waitFor();
        String text = Files.readString(log);
        if (status != 0) throw new IllegalStateException("rustc " + name + " failed (" + log + "):\n" + PlaceNames.whole(text, List.of(arguments)) + linkerHelp(text, List.of(arguments)));
        return text;
    }
}
