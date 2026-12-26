package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.RuntimeVersion;
import java.io.IOException;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;

/**
 * The record of what native JARs may use of the runtime classes, definitions/runtime-api.txt: a line for each public member with the version
 * (RuntimeVersion.ABI) it came with, and the one it went with. With it a runtime JAR can promise to serve the JARs of older versions.
 * {@code gradlew :compiler:rjcRuntimeApi} brings the file up to date; RuntimeApiTest fails when it is not, or when the promise is broken.
 *
 * <p>It covers dev.rjc.runtime, which generated code calls. The classes of the Rust library (dev.rjc.rust) are not in it.
 */
final class RuntimeApi {
    private RuntimeApi() {}

    /** since and gone are versions; gone is 0 for a member that is there. */
    record Line(long since, long gone, String member) {
        static Line of(String text) {
            String[] parts = text.split("\t", 2), versions = parts[0].split("-");
            return new Line(Long.parseLong(versions[0]), versions.length == 1 ? 0 : Long.parseLong(versions[1]), parts[1]);
        }

        @Override public String toString() { return since + (gone == 0 ? "" : "-" + gone) + "\t" + member; }
    }

    public static void main(String[] args) throws IOException {
        Path file = Path.of(args[0]);
        var lines = updated(Files.exists(file) ? read(file) : List.of(), members(), RuntimeVersion.ABI);
        Files.writeString(file, String.join("\n", lines.stream().map(Line::toString).toList()) + "\n");
        problems(lines, members(), RuntimeVersion.ABI, RuntimeVersion.OLDEST).forEach(System.err::println);
    }

    static List<Line> read(Path file) throws IOException {
        return Files.readAllLines(file).stream().filter(line -> !line.isBlank()).map(Line::of).toList();
    }

    /** The record with the members of now: a new one came with this version, a missing one went with it. */
    static List<Line> updated(List<Line> recorded, Collection<String> members, long version) {
        var lines = new ArrayList<Line>();
        var there = new TreeSet<String>();
        for (var line : recorded) {
            if (line.gone() == 0 && !members.contains(line.member())) {
                // What came and went within one version was in no other.
                if (line.since() < version) lines.add(new Line(line.since(), version, line.member()));
                continue;
            }
            lines.add(line);
            if (line.gone() == 0) there.add(line.member());
        }
        for (String member : members) if (!there.contains(member)) lines.add(new Line(version, 0, member));
        lines.sort(java.util.Comparator.comparing(Line::member).thenComparing(Line::since));
        return lines;
    }

    static List<String> problems(List<Line> recorded, Collection<String> members, long version, long oldest) {
        var problems = new ArrayList<String>();
        var there = new TreeSet<String>();
        for (var line : recorded) {
            if (line.gone() == 0) {
                there.add(line.member());
                if (!members.contains(line.member())) {
                    problems.add("gone from the runtime: " + line.member() + ". JARs of version " + line.since()
                            + " may use it. Put it back, or raise RuntimeVersion.ABI and OLDEST and run :compiler:rjcRuntimeApi");
                }
            } else if (line.gone() > oldest) {
                problems.add("version " + line.gone() + " lost " + line.member() + ", so RuntimeVersion.OLDEST must be at least " + line.gone());
            }
            if (Math.max(line.since(), line.gone()) > version) problems.add("RuntimeVersion.ABI must be at least " + Math.max(line.since(), line.gone()) + ": " + line.member());
        }
        for (String member : members) {
            if (!there.contains(member)) problems.add("new in the runtime: " + member + ". Raise RuntimeVersion.ABI if JARs of this version are in use, and run :compiler:rjcRuntimeApi");
        }
        return problems;
    }

    /** The public and protected members of the runtime's public classes; a constant with its value, an enum constant with its position. */
    static TreeSet<String> members() {
        var classes = new java.util.LinkedHashSet<>(NativeJarPackager.supportClasses(true));
        classes.addAll(NativeJarPackager.supportClasses(false));
        var members = new TreeSet<String>();
        for (Class<?> type : classes) {
            if (!type.getName().startsWith("dev.rjc.runtime.") || !visible(type)) continue;
            String name = type.getName().substring("dev.rjc.runtime.".length());
            members.add(name);
            for (var field : type.getDeclaredFields()) {
                if (open(field.getModifiers()) && !field.isSynthetic()) members.add(name + "." + field.getName() + " " + field.getType().descriptorString() + value(field));
            }
            for (var method : type.getDeclaredMethods()) {
                if (open(method.getModifiers()) && (!method.isSynthetic() || method.isBridge())) {
                    members.add(name + "." + method.getName() + MethodType.methodType(method.getReturnType(), method.getParameterTypes()).descriptorString()
                            + (Modifier.isStatic(method.getModifiers()) ? " static" : ""));
                }
            }
            for (var made : type.getDeclaredConstructors()) {
                if (open(made.getModifiers()) && !made.isSynthetic()) members.add(name + ".<init>" + MethodType.methodType(void.class, made.getParameterTypes()).descriptorString());
            }
        }
        return members;
    }

    private static boolean visible(Class<?> type) {
        for (Class<?> at = type; at != null; at = at.getEnclosingClass()) if (!open(at.getModifiers())) return false;
        return true;
    }

    private static boolean open(int modifiers) { return Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers); }

    /** The constants that javac copies into the classes that use them. Another static final field is read when it is used, and can differ by system. */
    private static java.util.Set<String> constants(Class<?> type) {
        var names = new java.util.HashSet<String>();
        try (var input = type.getResourceAsStream("/" + type.getName().replace('.', '/') + ".class")) {
            var node = new org.objectweb.asm.tree.ClassNode();
            new org.objectweb.asm.ClassReader(input).accept(node, org.objectweb.asm.ClassReader.SKIP_CODE);
            for (var field : node.fields) if (field.value != null) names.add(field.name);
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
        return names;
    }

    private static String value(Field field) {
        try {
            if (field.isEnumConstant()) return " = " + Arrays.asList(field.getType().getEnumConstants()).indexOf(field.get(null));
            if (!Modifier.isStatic(field.getModifiers())) return "";
            boolean version = field.getDeclaringClass() == RuntimeVersion.class || field.getName().equals("ABI_VERSION");
            return version || !constants(field.getDeclaringClass()).contains(field.getName()) ? " static" : " = " + field.get(null);
        } catch (IllegalAccessException closed) {
            throw new IllegalStateException(field.toString(), closed);
        }
    }
}
