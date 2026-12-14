package dev.rjc.compiler.nativebridge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The execution, safety and memory policy of a native scope, read from {@code rjc.toml}.
 * The defaults are the project's mandatory policy. A setting that would weaken a guarantee, or
 * that asks for enforcement the compiler cannot perform yet, is rejected instead of ignored.
 */
record ScopeConfig(Map<String, String> values) {
    private static final Map<String, String> DEFAULTS = defaults();
    /** Settings with one accepted value. The compiler enforces exactly this behavior. */
    private static final Map<String, String> REQUIRED = Map.of(
            "execution.default", "native",
            "execution.fallback", "false",
            "execution.explicit_jvm_boundaries", "true",
            "safety.ownership", "required",
            "safety.lifetimes", "required",
            "safety.thread_safety", "required",
            "safety.external_contracts", "required",
            "memory.implicit_gc", "forbidden");
    /** Efficiency diagnostics. "error" needs an analysis that does not exist yet, so it is refused. */
    private static final Set<String> ADVISORY = Set.of(
            "memory.unbounded_growth", "memory.unnecessary_allocations", "memory.unnecessary_copies");

    /** Properties that every native method of the scope must have, as @Guarantee on each would require. */
    private static final String GUARANTEES = "guarantees.require";

    java.util.Set<dev.rjc.runtime.Guarantee.Property> guarantees() {
        var result = java.util.EnumSet.noneOf(dev.rjc.runtime.Guarantee.Property.class);
        for (String name : get(GUARANTEES).split(",")) {
            if (!name.isBlank()) result.add(dev.rjc.runtime.Guarantee.Property.valueOf(name));
        }
        return result;
    }

    /** Whether a short method of primitives is called without a thread transition by proof alone, or only where declared. */
    private static final String CRITICAL_CALLS = "execution.critical_calls";

    boolean infersCriticalCalls() {
        return get(CRITICAL_CALLS).equals("auto");
    }

    /** ["NO_ALLOCATION", "NO_LOCKING"] as the names separated by commas. */
    private static String properties(String name, int line, String value) {
        if (!value.startsWith("[") || !value.endsWith("]")) throw invalid(name, line, GUARANTEES + " must be an array of property names");
        var result = new java.util.ArrayList<String>();
        String content = value.substring(1, value.length() - 1).strip();
        for (String item : content.isEmpty() ? new String[0] : content.split(",", -1)) {
            String text = item.strip();
            if (text.length() < 2 || !text.startsWith("\"") || !text.endsWith("\"")) {
                throw invalid(name, line, GUARANTEES + " must be an array of quoted property names");
            }
            String property = text.substring(1, text.length() - 1);
            try {
                dev.rjc.runtime.Guarantee.Property.valueOf(property);
            } catch (IllegalArgumentException unknown) {
                throw invalid(name, line, "unknown property " + property + " in " + GUARANTEES);
            }
            result.add(property);
        }
        return String.join(",", result);
    }

    ScopeConfig {
        values = Map.copyOf(values);
    }

    static ScopeConfig standard() {
        return new ScopeConfig(DEFAULTS);
    }

    static ScopeConfig read(Path file) throws IOException {
        return parse(file.toString(), Files.readString(file));
    }

    static ScopeConfig parse(String name, String text) {
        var values = new LinkedHashMap<>(DEFAULTS);
        var seen = new java.util.HashSet<String>();
        String section = "";
        int number = 0;
        for (String raw : text.split("\n", -1)) {
            number++;
            String line = raw.strip();
            int comment = line.indexOf('#');
            if (comment >= 0) line = line.substring(0, comment).strip();
            if (line.isEmpty()) continue;
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length() - 1).strip();
                continue;
            }
            int equals = line.indexOf('=');
            if (equals <= 0 || section.isEmpty()) throw invalid(name, number, "expected key = value inside a section");
            String key = section + "." + line.substring(0, equals).strip();
            String value = line.substring(equals + 1).strip();
            if (key.equals(GUARANTEES)) {
                value = properties(name, number, value);
            } else if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length() - 1);
            } else if (!value.equals("true") && !value.equals("false")) {
                throw invalid(name, number, "value of " + key + " must be a quoted string, true or false");
            }
            if (!DEFAULTS.containsKey(key)) throw invalid(name, number, "unknown setting " + key);
            if (!seen.add(key)) throw invalid(name, number, "duplicate setting " + key);
            String required = REQUIRED.get(key);
            if (required != null && !required.equals(value)) {
                throw invalid(name, number, key + " must be " + required + ": " + reason(key));
            }
            if (key.equals(CRITICAL_CALLS) && !value.equals("auto") && !value.equals("declared")) {
                throw invalid(name, number, key + " must be \"auto\" or \"declared\"");
            }
            if (ADVISORY.contains(key)) {
                if (value.equals("error")) {
                    throw invalid(name, number, key + " = \"error\" cannot be enforced yet; the analysis is not implemented");
                }
                if (!value.equals("warning") && !value.equals("allow")) {
                    throw invalid(name, number, key + " must be \"warning\" or \"allow\"");
                }
            }
            values.put(key, value);
        }
        return new ScopeConfig(values);
    }

    String get(String key) {
        String value = values.get(key);
        if (value == null) throw new IllegalArgumentException("unknown setting " + key);
        return value;
    }

    private static String reason(String key) {
        return switch (key) {
            case "execution.default" -> "code in the scope is native unless it is marked @Jvm";
            case "execution.fallback" -> "native-designated code runs natively or fails; there is no JVM fallback";
            case "execution.explicit_jvm_boundaries" -> "the compiler never inserts a JVM boundary on its own";
            case "memory.implicit_gc" -> "native code does not allocate on the JVM heap";
            default -> "the native compiler rejects code whose guarantee it cannot prove";
        };
    }

    private static IllegalArgumentException invalid(String name, int line, String message) {
        return new IllegalArgumentException(name + ":" + line + ": " + message);
    }

    private static Map<String, String> defaults() {
        var values = new LinkedHashMap<String, String>();
        values.put("execution.default", "native");
        values.put("execution.fallback", "false");
        values.put("execution.explicit_jvm_boundaries", "true");
        values.put(CRITICAL_CALLS, "auto");
        values.put("safety.ownership", "required");
        values.put("safety.lifetimes", "required");
        values.put("safety.thread_safety", "required");
        values.put("safety.external_contracts", "required");
        values.put("memory.implicit_gc", "forbidden");
        values.put("memory.unbounded_growth", "warning");
        values.put("memory.unnecessary_allocations", "warning");
        values.put("memory.unnecessary_copies", "warning");
        values.put(GUARANTEES, "");
        return java.util.Collections.unmodifiableMap(values);
    }
}
