package dev.rjc.compiler.nativebridge;

import dev.rjc.compiler.nativebridge.CompiledEffects.Effect;
import dev.rjc.runtime.Guarantee.Mode;
import dev.rjc.runtime.Guarantee.Profile;
import dev.rjc.runtime.Guarantee.Property;
import dev.rjc.runtime.Guarantee.Stage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides the properties that {@code @Guarantee} requires, from the effects of the compiled Rust
 * functions ({@link CompiledEffects}) and the faults that the emitter writes into them.
 */
final class GuaranteeCheck {
    /**
     * What a declaration requires. A property required twice has the stricter mode and the stricter stage: optimized holds
     * the properties that every annotation requiring them asks to prove on optimized code ({@link Stage#OPTIMIZED}).
     */
    record Requirement(Map<Property, Mode> properties, boolean critical, boolean infer, Set<Property> optimized, boolean pure) {
        static final Requirement NONE = new Requirement(Map.of(), false, false);

        Requirement {
            properties = Map.copyOf(properties);
            optimized = Set.copyOf(optimized);
        }

        Requirement(Map<Property, Mode> properties, boolean critical, boolean infer) {
            this(properties, critical, infer, Set.of(), false);
        }

        boolean empty() { return properties.isEmpty() && !infer; }

        Requirement and(Requirement other) {
            var merged = new EnumMap<Property, Mode>(Property.class);
            merged.putAll(properties);
            other.properties.forEach((property, mode) -> merged.merge(property, mode, (a, b) -> a == Mode.STRICT ? a : b));
            var stage = new HashSet<Property>();
            for (var property : merged.keySet()) {
                if ((!properties.containsKey(property) || optimized.contains(property))
                        && (!other.properties.containsKey(property) || other.optimized.contains(property))) stage.add(property);
            }
            return new Requirement(merged, critical || other.critical, infer || other.infer, stage, pure || other.pure);
        }

        static Requirement of(Set<Property> properties, Set<Profile> profiles, Mode mode) {
            return of(properties, profiles, mode, Stage.SOURCE);
        }

        static Requirement of(Set<Property> properties, Set<Profile> profiles, Mode mode, Stage stage) {
            var all = new EnumMap<Property, Mode>(Property.class);
            for (var property : properties) all.put(property, mode);
            for (var profile : profiles) for (var property : GuaranteeCheck.properties(profile)) all.put(property, mode);
            return mode == Mode.INFER ? new Requirement(Map.of(), false, true)
                    : new Requirement(all, profiles.contains(Profile.NATIVE_CRITICAL), false,
                            stage == Stage.OPTIMIZED ? all.keySet() : Set.of(), profiles.contains(Profile.PURE));
        }
    }

    /**
     * A native method. The root is the Rust function with its body; the export is the function the
     * JVM calls, when it takes only primitives and cannot fail, else null; the entry is the function
     * the JVM calls in any case, or null for a method that only native code calls. The fault names an
     * operation written into the body that returns a Java exception, or is null.
     */
    record Method(String name, String location, String root, String export, List<String> callees, String fault,
                  Requirement requirement, String entry, String javaMethod) {
        Method(String name, String location, String root, String export, List<String> callees, String fault, Requirement requirement) {
            this(name, location, root, export, callees, fault, requirement, null, null);
        }

        Method withRequirement(Requirement other) {
            return new Method(name, location, root, export, callees, fault, other, entry, javaMethod);
        }
    }

    enum Status { PROVEN, VIOLATED, UNKNOWN }

    record Finding(Status status, List<String> path) {}

    /** The most instructions, before optimization, of a call that may hold off the garbage collector. */
    static final long CRITICAL_INSTRUCTIONS = 2_000;
    /**
     * The limit for a method that does not ask for a critical call. Measured (docs/GUARANTEES.md):
     * such a call saved about a nanosecond for methods of up to 60 instructions and nothing for one
     * of 74, and a garbage collection has to wait for it.
     */
    static final long INFERRED_INSTRUCTIONS = 64;

    private static final Map<Property, List<Effect>> VIOLATIONS = new EnumMap<>(Map.of(
            Property.NO_ALLOCATION, List.of(Effect.ALLOCATE), Property.NO_FREE, List.of(Effect.FREE),
            Property.NO_RECURSION, List.of(Effect.RECURSION), Property.NO_EXCEPTIONS, List.of(Effect.EXCEPTION),
            Property.NO_ATOMICS, List.of(Effect.ATOMIC), Property.NO_INDIRECT_CALLS, List.of(Effect.INDIRECT)));
    /** Effects that leave a property open, besides a function without a body and a call through a pointer. */
    private static final Map<Property, List<Effect>> DOUBTS = new EnumMap<>(Map.of(
            Property.NO_LOCKING, List.of(Effect.ATOMIC), Property.NO_BLOCKING, List.of(Effect.ATOMIC),
            Property.NO_UNBOUNDED_LOOPS, List.of(Effect.LOOP, Effect.RECURSION)));

    static Set<Property> properties(Profile profile) {
        return switch (profile) {
            case NATIVE_CRITICAL -> java.util.EnumSet.complementOf(java.util.EnumSet.of(Property.NO_ATOMICS));
            case REALTIME -> Set.of(Property.NO_ALLOCATION, Property.NO_FREE, Property.NO_RECURSION, Property.NO_LOCKING,
                    Property.NO_BLOCKING, Property.NO_IO, Property.NO_UNBOUNDED_LOOPS);
            case HOT_PATH -> Set.of(Property.NO_ALLOCATION, Property.NO_RECURSION, Property.NO_BLOCKING, Property.NO_INDIRECT_CALLS);
            case PURE -> PURE;
        };
    }

    /** What {@link Profile#PURE} requires of the compiled code; the arguments are checked by the emitter. */
    static final Set<Property> PURE = Set.of(Property.NO_IO, Property.NO_ATOMICS, Property.NO_LOCKING, Property.NO_BLOCKING);

    private final List<Method> methods;
    /** Methods asking for PURE that some library did not prove so. */
    private final Set<String> notPure = new HashSet<>();
    private final Map<String, Method> byRoot = new LinkedHashMap<>();
    private final StringBuilder report = new StringBuilder();
    private final Set<String> notCritical = new HashSet<>();
    private final String compiler;
    private final boolean infer;
    private final StringBuilder calls = new StringBuilder();
    private final Set<String> notInferred = new HashSet<>();

    /** With infer, also looks for methods that may be critical calls without asking for it. */
    GuaranteeCheck(List<Method> methods, String compiler, boolean infer) {
        this.methods = methods;
        this.compiler = compiler;
        this.infer = infer;
        for (var method : methods) byRoot.put(method.root(), method);
    }

    /** Whether a method requires something, so that the build depends on the result. */
    boolean required() {
        return methods.stream().anyMatch(method -> !method.requirement().empty());
    }

    /** Whether a property is to be proven on optimized code: the library is then built from {@link #source}, in one unit. */
    boolean optimized() {
        return methods.stream().anyMatch(method -> !method.requirement().optimized().isEmpty());
    }

    boolean needed() {
        return required() || methods.stream().anyMatch(this::candidate);
    }

    private boolean candidate(Method method) {
        return infer && method.export() != null && !method.requirement().critical();
    }

    /** Makes no critical call of a method that did not ask for one: the analysis did not finish. */
    void stopInferring() {
        for (var method : methods) if (candidate(method)) notInferred.add(method.root());
    }

    /** The first property of a critical call that the method is not proven to have, or null. */
    private String missing(Method method, Set<Property> properties, Map<String, CompiledEffects.Reach> reached) {
        for (var property : properties) {
            var finding = decide(method, property, reached, new HashSet<>());
            if (finding.status() != Status.PROVEN) return property + ": " + String.join(" -> ", finding.path());
        }
        return null;
    }

    private static final Set<Property> LOOPS = Set.of(Property.NO_UNBOUNDED_LOOPS);
    private static final Set<Property> BESIDES_LOOPS = without(properties(Profile.NATIVE_CRITICAL), Property.NO_UNBOUNDED_LOOPS);

    private static Set<Property> without(Set<Property> properties, Property one) {
        var result = java.util.EnumSet.copyOf(properties);
        result.remove(one);
        return result;
    }

    /**
     * The generated Rust with a reference to every native method, so that rustc compiles also those
     * that no export calls. A fault of a lambda stays a call of its own, so that it is recognized.
     */
    String source(String rust) {
        String code = rust.replace("fn __rjc_raise<T>(", "#[inline(never)]\nfn __rjc_raise<T>(");
        if (optimized()) code = apart(code);
        var text = new StringBuilder(code);
        text.append("\n#[no_mangle]\npub fn __rjc_guarantee_roots() -> Vec<usize> {\n    vec![");
        for (var method : methods) text.append(method.root()).append(" as *const () as usize, ");
        return text.append("]\n}\n").toString();
    }

    /**
     * Each native method with a property on optimized code a function of its own: optimized code is examined by function,
     * and the exported function the JVM calls must run the body that was examined, not a copy inlined into it and
     * optimized again with the crossing. A call from another native method then stays a call.
     */
    private String apart(String rust) {
        var lines = new ArrayList<>(List.of(rust.split("\n", -1)));
        for (var method : methods) {
            // Only methods with a property on optimized code: the others stay free to be inlined.
            if (method.requirement().optimized().isEmpty() || method.root().equals(method.entry())) continue;
            var definition = java.util.regex.Pattern.compile("^\\s*(pub(\\([^)]*\\))? )?(unsafe )?fn " + java.util.regex.Pattern.quote(method.root()) + "[(<]");
            for (int index = 0; index < lines.size(); index++) {
                if (!definition.matcher(lines.get(index)).find()) continue;
                int first = index;
                while (first > 0 && lines.get(first - 1).strip().startsWith("#[")) {
                    first--;
                    if (lines.get(first).strip().matches("#\\[inline(\\(always\\))?\\]")) {
                        lines.remove(first);
                        index--;
                    }
                }
                lines.add(index, "#[inline(never)]");
                break;
            }
        }
        return String.join("\n", lines);
    }

    private static final String CRATE = "rjc_kernel::";

    /** Runs rustc with {@link CompiledEffects#LOOP_PASSES}, or for the optimized code. */
    interface LoopAnalysis {
        CompiledEffects run() throws IOException, InterruptedException;
    }

    private Map<String, CompiledEffects.Reach> reached(CompiledEffects module) {
        var reached = new LinkedHashMap<String, CompiledEffects.Reach>();
        for (var method : methods) {
            var reach = module.reach(CRATE + method.root());
            if (reach == null) throw new IllegalStateException("rustc compiled no function for " + method.name());
            reached.put(method.root(), reach);
        }
        return reached;
    }

    /**
     * The optimized code of the methods that ask for it. A function LLVM merged with an identical one, or removed, has no
     * body of its own here: it is not proven.
     */
    private Map<String, CompiledEffects.Reach> optimizedReach(CompiledEffects module) {
        var reached = new LinkedHashMap<String, CompiledEffects.Reach>();
        for (var method : methods) {
            var reach = module.reach(CRATE + method.root());
            reached.put(method.root(), reach != null ? reach : new CompiledEffects.Reach(Map.of(CompiledEffects.Effect.UNKNOWN,
                    List.of(method.name() + " has no function of its own in the optimized code")), CompiledEffects.UNBOUNDED));
        }
        return reached;
    }

    /** Examines one library before optimization alone. */
    void examine(String library, String llvmIr, LoopAnalysis loops) throws IOException, InterruptedException {
        examine(library, llvmIr, loops, null);
    }

    /**
     * Examines one library. Throws when a strict property is not proven. optimizedCode gives the optimized code of the
     * library when a property is to be proven on it ({@link #optimized()}).
     */
    void examine(String library, String llvmIr, LoopAnalysis loops, LoopAnalysis optimizedCode) throws IOException, InterruptedException {
        var module = CompiledEffects.read(llvmIr);
        var reached = reached(module);
        var optimizedReached = optimized() ? optimizedReach(optimizedCode.run()) : reached;
        // The loops are counted only when a requirement on them meets one.
        boolean counting = methods.stream().anyMatch(method -> reached.get(method.root()).paths().containsKey(Effect.LOOP)
                && (method.requirement().infer() || method.requirement().properties().containsKey(Property.NO_UNBOUNDED_LOOPS)
                        || candidate(method) && missing(method, BESIDES_LOOPS, reached) == null));
        var counted = counting ? loops.run() : module;
        var looped = counting ? reached(counted) : reached;
        var errors = new ArrayList<String>();
        for (var method : methods) {
            var requirement = method.requirement();
            if (candidate(method)) {
                String reason = missing(method, BESIDES_LOOPS, reached);
                if (reason == null) reason = missing(method, LOOPS, looped);
                if (reason == null) reason = critical(method, module, counted, INFERRED_INSTRUCTIONS);
                if (reason != null) notInferred.add(method.root());
                calls.append(calls.isEmpty() ? "" : ",\n").append("    {\"method\": ").append(quoted(method.name()))
                        .append(", \"library\": ").append(quoted(library)).append(", \"critical\": ").append(reason == null);
                if (reason != null) calls.append(", \"reason\": ").append(quoted(reason));
                calls.append('}');
            }
            if (requirement.empty()) continue;
            var results = new EnumMap<Property, Finding>(Property.class);
            for (var property : Property.values()) {
                if (requirement.infer() || requirement.properties().containsKey(property)) {
                    results.put(property, decide(method, property, property == Property.NO_UNBOUNDED_LOOPS ? looped
                            : requirement.optimized().contains(property) ? optimizedReached : reached, new HashSet<>()));
                }
            }
            String critical = requirement.critical() ? critical(method, module, counted, CRITICAL_INSTRUCTIONS) : null;
            if (critical != null) notCritical.add(method.root());
            record(library, method, results, requirement, critical, looped.get(method.root()).instructions(), boundary(module, method));
            if (requirement.pure() && PURE.stream().anyMatch(property -> results.get(property).status() != Status.PROVEN)) {
                notPure.add(method.root());
            }
            requirement.properties().forEach((property, mode) -> {
                var finding = results.get(property);
                if (finding.status() == Status.PROVEN) return;
                notCritical.add(method.root());
                String message = method.location() + ": " + property + " is "
                        + (finding.status() == Status.VIOLATED ? "violated" : "not proven") + " for " + method.name()
                        + "\n  " + method.name() + finding.path().stream().map(step -> "\n    -> " + step).reduce("", String::concat)
                        + "\n  Checked in " + library + ". Fix: remove the operation, or drop the property from @Guarantee.";
                if (mode == Mode.STRICT) errors.add(message);
                else System.err.println("RJC warning: " + message);
            });
            if (critical != null && requirement.properties().values().stream().allMatch(mode -> mode == Mode.STRICT)
                    && results.values().stream().allMatch(finding -> finding.status() == Status.PROVEN)) {
                errors.add(method.location() + ": NATIVE_CRITICAL is not proven for " + method.name() + ": " + critical
                        + "\n  Checked in " + library + ".");
            }
        }
        if (!errors.isEmpty()) throw new UnsupportedJava(String.join("\n", errors.stream().sorted().toList()));
    }

    /** The finding for a method. Its path names Java methods as far as they go, then Rust functions. */
    private Finding decide(Method method, Property property, Map<String, CompiledEffects.Reach> reached, Set<String> visited) {
        var effects = reached.get(method.root()).paths();
        var status = Status.PROVEN;
        Effect cause = null;
        for (var effect : VIOLATIONS.getOrDefault(property, List.of())) {
            if (cause == null && effects.containsKey(effect)) {
                cause = effect;
                status = Status.VIOLATED;
            }
        }
        String fault = property == Property.NO_EXCEPTIONS && cause == null ? method.fault() : null;
        if (fault != null) return new Finding(Status.VIOLATED, List.of(fault));
        for (String callee : method.callees()) {
            if (!visited.add(callee) || !byRoot.containsKey(callee)) continue;
            var inner = decide(byRoot.get(callee), property, reached, visited);
            // A fault is known only by method; any other effect of a callee is in this method's own effects too.
            if (inner.status() == Status.VIOLATED && (cause != null || property == Property.NO_EXCEPTIONS)
                    || inner.status() == Status.UNKNOWN && cause == null && property != Property.NO_EXCEPTIONS) {
                var path = new ArrayList<>(List.of(byRoot.get(callee).name()));
                path.addAll(inner.path());
                return new Finding(inner.status(), path);
            }
        }
        if (cause == null) {
            var doubts = new ArrayList<>(DOUBTS.getOrDefault(property, List.of()));
            doubts.addAll(List.of(Effect.UNKNOWN, Effect.INDIRECT));
            for (var effect : doubts) {
                if (cause == null && effects.containsKey(effect)) {
                    cause = effect;
                    status = Status.UNKNOWN;
                }
            }
        }
        return new Finding(status, cause == null ? List.of() : effects.get(cause).stream().map(GuaranteeCheck::shown).toList());
    }

    /**
     * What the exported function does besides calling the method, before optimization: converting the arguments, copying
     * arrays, catching a panic. No property covers it; the report lists it apart. Null for a method the JVM does not call,
     * or whose body is written inside its export.
     */
    private static Map<CompiledEffects.Effect, List<String>> boundary(CompiledEffects module, Method method) {
        if (method.entry() == null || method.entry().equals(method.root())) return null;
        var reach = module.reach(CRATE + method.entry(), Set.of(CRATE + method.root()));
        return reach == null ? null : reach.paths();
    }

    /** A Java name for a compiled method, else the Rust path. */
    private static String shown(String rust) {
        return rust.startsWith(CRATE) ? rust.substring(CRATE.length()) : rust;
    }

    /** Why the exported function may not be a critical call, beyond the properties; null when it may. */
    private static String critical(Method method, CompiledEffects module, CompiledEffects counted, long limit) {
        if (method.export() == null) {
            return "only a method that takes and returns primitives and has no checked operation is called without a thread transition";
        }
        var reach = module.reach(CRATE + method.export());
        if (reach == null) throw new IllegalStateException("rustc compiled no export for " + method.name());
        for (var effect : List.of(Effect.BULK, Effect.ALLOCATE, Effect.FREE, Effect.EXCEPTION, Effect.ATOMIC)) {
            if (reach.paths().containsKey(effect)) return "it has " + String.join(" -> ", reach.paths().get(effect));
        }
        long instructions = Math.min(reach.instructions(), counted.reach(CRATE + method.export()).instructions());
        if (instructions <= limit) return null;
        return "it may run " + (instructions == CompiledEffects.UNBOUNDED ? "any number of" : instructions)
                + " instructions; the limit is " + limit;
    }

    /**
     * The methods that asked for {@link Profile#PURE} and are proven so in every library examined: for each binary class name the
     * method names with their JVM descriptors, as {@code ChunkResults} finds them in {@code META-INF/rjc/pure/<class>}.
     */
    Map<String, List<String>> pureMethods() {
        var result = new java.util.TreeMap<String, List<String>>();
        for (var method : methods) {
            if (!method.requirement().pure() || notPure.contains(method.root()) || method.javaMethod() == null) continue;
            int split = method.javaMethod().indexOf('#');
            result.computeIfAbsent(method.javaMethod().substring(0, split), ignored -> new ArrayList<>()).add(method.javaMethod().substring(split + 1));
        }
        result.values().forEach(java.util.Collections::sort);
        return result;
    }

    /** Exported methods proven critical in every library that was examined. */
    Set<String> criticalExports() {
        var result = new HashSet<String>();
        for (var method : methods) {
            if (method.requirement().critical() && method.export() != null && !notCritical.contains(method.root())
                    || candidate(method) && !notInferred.contains(method.root())) {
                result.add(method.export());
            }
        }
        return result;
    }

    private void record(String library, Method method, Map<Property, Finding> results, Requirement requirement,
                        String critical, long instructions, Map<CompiledEffects.Effect, List<String>> boundary) {
        report.append(report.isEmpty() ? "" : ",\n").append("    {\"method\": ").append(quoted(method.name()))
                .append(", \"library\": ").append(quoted(library));
        if (instructions != CompiledEffects.UNBOUNDED) report.append(", \"maxInstructions\": ").append(instructions);
        if (requirement.critical()) report.append(", \"critical\": ").append(critical == null
                && results.values().stream().allMatch(finding -> finding.status() == Status.PROVEN));
        report.append(", \"properties\": {");
        String separator = "";
        for (var result : results.entrySet()) {
            report.append(separator).append('"').append(result.getKey()).append("\": {\"status\": \"")
                    .append(result.getValue().status()).append("\", \"stage\": \"").append(result.getKey() == Property.NO_UNBOUNDED_LOOPS ? "loops"
                            : requirement.optimized().contains(result.getKey()) ? "optimized" : "source").append('"');
            if (!result.getValue().path().isEmpty()) {
                report.append(", \"path\": [").append(String.join(", ", result.getValue().path().stream().map(GuaranteeCheck::quoted).toList()))
                        .append(']');
            }
            report.append('}');
            separator = ", ";
        }
        report.append('}');
        if (boundary != null) {
            report.append(", \"boundary\": {");
            separator = "";
            for (var effect : boundary.entrySet()) {
                report.append(separator).append('"').append(effect.getKey()).append("\": [")
                        .append(String.join(", ", effect.getValue().stream().map(GuaranteeCheck::shown).map(GuaranteeCheck::quoted).toList()))
                        .append(']');
                separator = ", ";
            }
            report.append('}');
        }
        report.append('}');
    }

    /** The findings, for the JAR. */
    String report() {
        return "{\n  \"format\": 2,\n  \"compiler\": " + quoted(compiler) + ",\n  \"stage\": \"LLVM IR before optimization\",\n"
                + "  \"optimized\": \"LLVM IR as optimized for the library, which is built from it in one unit\",\n"
                + "  \"loops\": \"counted by LLVM's scalar evolution after inlining\",\n"
                + "  \"boundary\": \"what the exported function does besides the method, before optimization; no property covers it\",\n"
                + "  \"assumes\": \"functions without a body that are on RJC's list (allocator, memory, mathematics) do what their name says\",\n"
                + "  \"methods\": [\n" + report + "\n  ],\n"
                + "  \"inferredCalls\": [\n" + calls + "\n  ]\n}\n";
    }

    private static String quoted(String text) {
        var result = new StringBuilder("\"");
        for (char character : text.toCharArray()) {
            if (character == '"' || character == '\\') result.append('\\').append(character);
            else if (character < ' ') result.append(String.format("\\u%04x", (int) character));
            else result.append(character);
        }
        return result.append('"').toString();
    }
}
