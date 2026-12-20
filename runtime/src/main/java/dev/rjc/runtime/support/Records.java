package dev.rjc.runtime.support;

import dev.rjc.runtime.support.fmt.Components;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The components of a record in order, read by reflection: from Java 16 on those of the record (by name, as Java 8 has no such
 * method), else those that a rewrite for Java 8 named ({@link Components}). What Rust derives for a struct reads them. Not a Rust item.
 */
public final class Records {
    private Records() {}

    /** Name to value; null for an object that is no record. */
    public static Map<String, Object> components(Object value) {
        Class<?> type = value.getClass();
        Components named = type.getAnnotation(Components.class);
        boolean record = type.getSuperclass() != null && type.getSuperclass().getName().equals("java.lang.Record");
        if (named == null && !record) return null;
        var components = new LinkedHashMap<String, Object>();
        try {
            if (named != null) {
                for (String name : named.value()) {
                    var field = type.getDeclaredField(name);
                    field.setAccessible(true);
                    components.put(name, field.get(value));
                }
                return components;
            }
            for (Object component : (Object[]) Class.class.getMethod("getRecordComponents").invoke(type)) {
                var accessor = (Method) component.getClass().getMethod("getAccessor").invoke(component);
                accessor.setAccessible(true);
                components.put((String) component.getClass().getMethod("getName").invoke(component), accessor.invoke(value));
            }
            return components;
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalArgumentException("the record " + type.getSimpleName() + ": its components cannot be read (" + e + ")");
        }
    }
}
