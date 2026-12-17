package dev.rjc.runtime.support.process;

import dev.rjc.runtime.support.PathParts;
import java.util.Map;
import java.util.TreeMap;

/** The changes that a {@code Command} makes to the environment: {@code CommandEnv} of std/src/sys/process/env.rs. Not a Rust item. */
public final class Variables {
    private final TreeMap<String, String> changes = new TreeMap<>(Variables::order);        // null: removed
    private boolean clear, sawPath;

    /** Windows finds a name in any case; Unix orders the bytes of UTF-8. */
    private static int order(String one, String other) {
        for (int index = 0; index < Math.min(one.length(), other.length()); index++) {
            char first = one.charAt(index), second = other.charAt(index);
            if (PathParts.WINDOWS) {
                first = Character.toUpperCase(first);
                second = Character.toUpperCase(second);
            } else if (Character.isSurrogate(first) != Character.isSurrogate(second)) {
                return Character.isSurrogate(first) ? 1 : -1;
            }
            if (first != second) return first - second;
        }
        return one.length() - other.length();
    }

    private void saw(String key) {
        sawPath |= order(key, "PATH") == 0;
    }

    public void set(String key, String value) {
        saw(key);
        changes.put(key, value);
    }

    public void remove(String key) {
        saw(key);
        if (clear) changes.remove(key);
        else changes.put(key, null);
    }

    public void clear() {
        clear = true;
        changes.clear();
    }

    /** Whether the child starts without the variables of this program. */
    public boolean cleared() {
        return clear;
    }

    /** The changes in their order; a value that is null is a variable that is removed. */
    public Map<String, String> changes() {
        return changes;
    }

    /** The environment of the child, or null if it is the one of this program. */
    Map<String, String> capture() {
        if (!clear && changes.isEmpty()) return null;
        var all = new TreeMap<String, String>(Variables::order);
        if (!clear) all.putAll(System.getenv());
        for (var change : changes.entrySet()) {
            if (change.getValue() == null) all.remove(change.getKey());
            else all.put(change.getKey(), change.getValue());
        }
        return all;
    }

    /** Whether the child's PATH may be another one. */
    boolean changedPath() {
        return sawPath || clear;
    }
}
