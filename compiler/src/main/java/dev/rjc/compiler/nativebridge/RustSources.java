package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeSignature;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.Collectors;

/**
 * The Rust that does not depend on the Java being compiled: helpers, the result of an export and the fixed parts
 * of the JNI boundary, kept as {@code .rs} files beside this class (resources {@code dev/rjc/compiler/nativebridge/rust}),
 * where rustfmt, clippy and Rust's own tests can read them. Rust that depends on the input is still written by the
 * compiler. A file starts with {@code //!} lines that say what it is; they are not part of the text.
 */
final class RustSources {
    private RustSources() {}

    /** The text of {@code rust/<name>.rs} without its leading {@code //!} lines and the blank line after them. */
    static String text(String name) {
        String path = "rust/" + name + ".rs";
        try (InputStream in = RustSources.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("missing compiler resource " + path);
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
            int start = 0;
            while (text.startsWith("//!", start)) start = text.indexOf('\n', start) + 1;
            if (start > 0 && text.startsWith("\n", start)) start++;
            return text.substring(start);
        } catch (IOException failed) {
            throw new UncheckedIOException(path, failed);
        }
    }

    /** The text of {@code java/<name>.java}: a class of Java's library as a source that native code has compiled. */
    static String java(String name) {
        String path = "java/" + name + ".java";
        try (InputStream in = RustSources.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("missing compiler resource " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException failed) {
            throw new UncheckedIOException(path, failed);
        }
    }

    /**
     * {@code const RJC_STATUS_OK: i64 = 0;} and the others: every {@code STATUS_} constant of {@link NativeSignature},
     * their one definition, in the order of their values. result.rs and jni_result.rs use them by name.
     */
    static String statuses() {
        return Arrays.stream(NativeSignature.class.getFields())
                .filter(field -> field.getName().startsWith("STATUS_") && field.getType() == long.class
                        && Modifier.isStatic(field.getModifiers()))
                .sorted(Comparator.comparingLong(RustSources::value))
                .map(field -> "#[allow(dead_code)]\nconst RJC_" + field.getName() + ": i64 = " + value(field) + ";\n")
                .collect(Collectors.joining());
    }

    /** The classes of {@link dev.rjc.runtime.bridge.Thrown} by position, as JNI names them. */
    static String thrownClasses() {
        return Arrays.stream(dev.rjc.runtime.bridge.Thrown.values()).map(thrown -> "\"" + thrown.type().getName().replace('.', '/') + "\"")
                .collect(Collectors.joining(", ", "const RJC_THROWN_CLASSES: [&str; " + dev.rjc.runtime.bridge.Thrown.values().length + "] = [", "];\n"));
    }

    /** The number of the forms of messages, for a library that has none yet. */
    static String style(CharSequence library) {
        return library.toString().contains("static RJC_JNI_STYLE") ? "" : "\n" + text("jvm_style");
    }

    /** fault_text.rs with what it reads, for a library that has none yet. */
    static String faultText(CharSequence library) {
        return library.toString().contains("fn __rjc_fault_text(") ? "" : style(library) + "\n" + text("fault_text");
    }

    private static long value(Field field) {
        try {
            return field.getLong(null);
        } catch (IllegalAccessException failed) {
            throw new IllegalStateException(failed);
        }
    }
}
