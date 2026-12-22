package dev.rjc.runtime.task;

import dev.rjc.runtime.bridge.ChunkResults;
import dev.rjc.runtime.bridge.Id;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which values a task may give to other threads: those that cannot change. A final class whose instance fields are all final and
 * of such classes, here and in its superclasses: records, also when they were rewritten for Java 8, and immutable classes of
 * one's own. Besides the primitives, their boxes, String, BigInteger, BigDecimal, enums, {@link Id} and {@link Later}, which
 * checks its own value, and the pending results of a {@link ChunkResults}, whose arrays nobody can reach and whose results are
 * checked here. Arrays, interfaces and classes that are not final could be changed, or replaced by such, and are refused.
 */
final class Values {
    private static final List<Class<?>> KNOWN = Arrays.asList(String.class, Boolean.class, Character.class, Byte.class, Short.class,
            Integer.class, Long.class, Float.class, Double.class, BigInteger.class, BigDecimal.class, Id.class, Later.class);

    /** Why a class is refused, or the empty text. */
    private static final ClassValue<String> REFUSED = new ClassValue<String>() {
        @Override
        protected String computeValue(Class<?> type) {
            return refusal(type, new HashSet<>());
        }
    };

    private Values() {}

    static <T> T checked(T value) {
        if (value == null) return null;
        if (value instanceof ChunkResults.Pending<?> pending) {
            for (Object result : pending.results()) checked(result);
            return value;
        }
        String refused = REFUSED.get(value.getClass());
        if (!refused.isEmpty()) throw new IllegalArgumentException("a value that other threads get must not change: " + refused);
        return value;
    }

    private static String refusal(Class<?> type, Set<Class<?>> seen) {
        if (type.isPrimitive() || KNOWN.contains(type) || type.isEnum() || type.getSuperclass() != null && type.getSuperclass().isEnum()) return "";
        if (type.isArray()) return type.getSimpleName() + " is an array";
        if (!Modifier.isFinal(type.getModifiers())) return type.getName() + " is not a final class";
        // A class that refers to itself is checked once.
        if (!seen.add(type)) return "";
        for (Class<?> level = type; level != null && level != Object.class; level = level.getSuperclass()) {
            for (Field field : level.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                String where = level.getName() + "." + field.getName();
                if (!Modifier.isFinal(field.getModifiers())) return where + " is not final";
                String inner = refusal(field.getType(), seen);
                if (!inner.isEmpty()) return where + ": " + inner;
            }
        }
        return "";
    }
}
