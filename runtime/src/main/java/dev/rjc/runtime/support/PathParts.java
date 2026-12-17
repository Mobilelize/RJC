package dev.rjc.runtime.support;

import dev.rjc.rust.Panic;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.std.ffi.OsStr;
import dev.rjc.rust.std.path.Component;
import dev.rjc.rust.std.path.Prefix;
import dev.rjc.rust.std.path.PrefixComponent;
import java.util.ArrayList;
import java.util.List;

/**
 * The walk over the components of a path and the changes of a path, as Rust's std/src/path.rs (Components, _push,
 * _set_extension) and std/src/sys/path/{windows_prefix,windows,unix}.rs define them. Every separator is ASCII, so that
 * the walk on the chars of a String finds what Rust's finds on the bytes. The rules of the system are a parameter: the
 * classes of the library use {@link #WINDOWS}, the tests both. Not a Rust item.
 */
public final class PathParts {
    /** Whether paths follow the rules of Windows here. */
    public static final boolean WINDOWS = System.getProperty("os.name", "").startsWith("Windows");

    private static final int PREFIX = 0, START_DIR = 1, BODY = 2, DONE = 3;       // Rust's State

    private final boolean windows;
    private final Prefix prefix;            // null: none
    private final int prefixLength;
    private final boolean physicalRoot;
    private String path;
    private int front;
    private int back = BODY;

    /** The components of a path on this system. */
    public PathParts(String path) {
        this(path, WINDOWS);
    }

    /** The components of a path with the rules of Windows or of Unix. */
    public PathParts(String path, boolean windows) {
        this.windows = windows;
        this.path = path;
        prefix = windows ? prefix(path) : null;
        prefixLength = prefix == null ? 0 : length(prefix);
        physicalRoot = path.length() > prefixLength && separator(path.charAt(prefixLength), windows);
        front = windows ? PREFIX : START_DIR;
    }

    /** A walk at the place of another. */
    public PathParts(PathParts other) {
        windows = other.windows;
        prefix = other.prefix;
        prefixLength = other.prefixLength;
        physicalRoot = other.physicalRoot;
        path = other.path;
        front = other.front;
        back = other.back;
    }

    /** Whether a char separates components. */
    public static boolean separator(int ch, boolean windows) {
        return ch == '/' || windows && ch == '\\';
    }

    // ---- the prefix of a path of Windows ----------------------------------------------------------------------------

    /** The prefix of a path, or null. */
    private static Prefix prefix(String path) {
        if (!starts(path, 0, "\\\\")) return path.length() >= 2 && letter(path.charAt(0)) && path.charAt(1) == ':' ? Prefix.disk(drive(path)) : null;
        if (starts(path, 2, "?\\") && path.lastIndexOf('/', 3) < 0) {
            if (starts(path, 4, "UNC\\")) {
                int server = end(path, 8, true), share = end(path, Math.min(server + 1, path.length()), true);
                return Prefix.verbatimUNC(part(path, 8, server), part(path, Math.min(server + 1, path.length()), share));
            }
            String rest = path.substring(4);
            if (rest.length() >= 2 && letter(rest.charAt(0)) && rest.charAt(1) == ':' && (rest.length() == 2 || separator(rest.charAt(2), true))) {
                return Prefix.verbatimDisk(drive(rest));
            }
            return Prefix.verbatim(part(path, 4, end(path, 4, true)));
        }
        if (starts(path, 2, ".\\")) return Prefix.deviceNS(part(path, 4, end(path, 4, false)));
        int server = end(path, 2, false), second = Math.min(server + 1, path.length()), share = end(path, second, false);
        return server > 2 && share > second ? Prefix.unc(part(path, 2, server), part(path, second, share)) : null;
    }

    /** Whether the text is there, where a slash stands for a backslash too. */
    private static boolean starts(String path, int at, String text) {
        if (path.length() < at + text.length()) return false;
        for (int index = 0; index < text.length(); index++) {
            char unit = path.charAt(at + index);
            if ((unit == '/' ? '\\' : unit) != text.charAt(index)) return false;
        }
        return true;
    }

    private static int end(String path, int from, boolean verbatim) {
        int at = from;
        while (at < path.length() && path.charAt(at) != '\\' && (verbatim || path.charAt(at) != '/')) at++;
        return at;
    }

    private static OsStr part(String path, int from, int to) {
        return new OsStr(path.substring(from, to));
    }

    private static boolean letter(char unit) {
        return unit >= 'a' && unit <= 'z' || unit >= 'A' && unit <= 'Z';
    }

    private static byte drive(String path) {
        return (byte) (path.charAt(0) & ~0x20);
    }

    /** The chars of the path that a prefix stands for. */
    private static int length(Prefix prefix) {
        if (prefix instanceof Prefix.Verbatim) return 4 + chars(((Prefix.Verbatim) prefix)._0());
        if (prefix instanceof Prefix.VerbatimUNC) return 8 + shared(((Prefix.VerbatimUNC) prefix)._0(), ((Prefix.VerbatimUNC) prefix)._1());
        if (prefix instanceof Prefix.VerbatimDisk) return 6;
        if (prefix instanceof Prefix.DeviceNS) return 4 + chars(((Prefix.DeviceNS) prefix)._0());
        if (prefix instanceof Prefix.UNC) return 2 + shared(((Prefix.UNC) prefix)._0(), ((Prefix.UNC) prefix)._1());
        return 2;
    }

    private static int shared(OsStr server, OsStr share) {
        return chars(server) + (chars(share) > 0 ? 1 + chars(share) : 0);
    }

    private static int chars(OsStr text) {
        return text.text().length();
    }

    // ---- the walk ---------------------------------------------------------------------------------------------------

    private boolean verbatim() {
        return prefix != null && prefix.isVerbatim();
    }

    private boolean drive() {
        return prefix instanceof Prefix.Disk;
    }

    private boolean parts(char unit) {
        return verbatim() ? unit == '\\' : separator(unit, windows);
    }

    private int prefixRemaining() {
        return front == PREFIX ? prefixLength : 0;
    }

    private int beforeBody() {
        return prefixRemaining() + (front <= START_DIR && (physicalRoot || currentDir()) ? 1 : 0);
    }

    private boolean finished() {
        return front == DONE || back == DONE || front > back;
    }

    /** Rust's {@code has_root}. */
    public boolean hasRoot() {
        return physicalRoot || prefix != null && !drive();
    }

    /** Rust's {@code is_absolute}. */
    public boolean isAbsolute() {
        return hasRoot() && (!windows || prefix != null);
    }

    private boolean currentDir() {
        if (hasRoot()) return false;
        int at = prefixRemaining();
        return path.length() > at && path.charAt(at) == '.' && (path.length() == at + 1 || parts(path.charAt(at + 1)));
    }

    private Component single(String part) {
        if (part.equals(".")) return verbatim() ? Component.curDir() : null;
        if (part.equals("..")) return Component.parentDir();
        return part.isEmpty() ? null : Component.normal(new OsStr(part));
    }

    private int firstEnd() {
        int at = 0;
        while (at < path.length() && !parts(path.charAt(at))) at++;
        return at;
    }

    private int lastStart(int from) {
        int at = path.length();
        while (at > from && !parts(path.charAt(at - 1))) at--;
        return at;
    }

    /** Rust's {@code next}; null at the end. */
    public Component next() {
        while (!finished()) {
            if (front == BODY) {
                if (path.isEmpty()) {
                    front = DONE;
                    continue;
                }
                int end = firstEnd();
                Component part = single(path.substring(0, end));
                path = path.substring(Math.min(end + 1, path.length()));
                if (part != null) return part;
            } else if (front == START_DIR) {
                boolean current = currentDir();
                front = BODY;
                if (physicalRoot || prefix == null && current) {
                    path = path.substring(1);
                    return physicalRoot ? Component.rootDir() : Component.curDir();
                }
                if (prefix != null && !drive() && !verbatim()) return Component.rootDir();
            } else {
                front = START_DIR;
                if (prefixLength == 0) continue;
                String raw = path.substring(0, prefixLength);
                path = path.substring(prefixLength);
                return Component.prefix(new PrefixComponent(new OsStr(raw), prefix));
            }
        }
        return null;
    }

    /** Rust's {@code next_back}; null at the end. */
    public Component nextBack() {
        while (!finished()) {
            if (back == BODY) {
                int body = beforeBody();
                if (path.length() <= body) {
                    back = START_DIR;
                    continue;
                }
                int start = lastStart(body);
                Component part = single(path.substring(start));
                path = path.substring(0, Math.max(start - 1, body));
                if (part != null) return part;
            } else if (back == START_DIR) {
                boolean current = currentDir();
                back = windows ? PREFIX : DONE;
                if (physicalRoot || prefix == null && current) {
                    path = path.substring(0, path.length() - 1);
                    return physicalRoot ? Component.rootDir() : Component.curDir();
                }
                if (prefix != null && !drive() && !verbatim()) return Component.rootDir();
            } else {
                back = DONE;
                return prefixLength > 0 ? Component.prefix(new PrefixComponent(new OsStr(path), prefix)) : null;
            }
        }
        return null;
    }

    /** Rust's {@code as_path}: what the walk has left. */
    public String asPath() {
        String left = path;
        if (front == BODY) {
            for (int from = 0; !left.isEmpty(); ) {
                int end = from;
                while (end < left.length() && !parts(left.charAt(end))) end++;
                if (single(left.substring(from, end)) != null) break;
                left = left.substring(Math.min(end + 1, left.length()));
            }
        }
        if (back == BODY) {
            PathParts trimmed = new PathParts(this);
            trimmed.path = left;
            for (int body = trimmed.beforeBody(); trimmed.path.length() > body; body = trimmed.beforeBody()) {
                int start = trimmed.lastStart(body);
                if (single(trimmed.path.substring(start)) != null) break;
                trimmed.path = trimmed.path.substring(0, Math.max(start - 1, body));
            }
            left = trimmed.path;
        }
        return left;
    }

    // ---- questions about a whole path --------------------------------------------------------------------------------

    /** Rust's {@code compare_components}, on walks that this call ends. */
    public static int compare(PathParts left, PathParts right) {
        if (left.prefix == null && right.prefix == null && left.front == right.front) {
            int end = Math.min(left.path.length(), right.path.length()), at = 0;
            while (at < end && left.path.charAt(at) == right.path.charAt(at)) at++;
            if (at == end && left.path.length() == right.path.length()) return 0;
            while (at > 0 && !left.parts(left.path.charAt(at - 1))) at--;
            if (at > 0) {
                left.path = left.path.substring(at);
                right.path = right.path.substring(at);
                left.front = right.front = BODY;
            }
        }
        while (true) {
            Component first = left.next(), second = right.next();
            if (first == null || second == null) return first == second ? 0 : first == null ? -1 : 1;
            int order = first.compareTo(second);
            if (order != 0) return order;
        }
    }

    /** Rust's {@code ==} of two walks, which this call ends. */
    public static boolean equal(PathParts left, PathParts right) {
        while (true) {
            Component first = left.nextBack(), second = right.nextBack();
            if (first == null || second == null) return first == second;
            if (!first.equals(second)) return false;
        }
    }

    /** Rust's {@code parent}, or null. */
    public static String parent(String path, boolean windows) {
        PathParts parts = new PathParts(path, windows);
        Component last = parts.nextBack();
        return last == null || last.isRootDir() || last.asPrefix().isSome() ? null : parts.asPath();
    }

    /** Rust's {@code file_name}, or null. */
    public static String fileName(String path, boolean windows) {
        Component last = new PathParts(path, windows).nextBack();
        return last instanceof Component.Normal ? ((Component.Normal) last)._0().text() : null;
    }

    /** The end of the name without its extension: where its last dot is, or its length if it has no extension. */
    public static int stem(String name) {
        int dot = name.equals("..") ? -1 : name.lastIndexOf('.');
        return dot > 0 ? dot : name.length();
    }

    /** Rust's {@code file_prefix} of a name. */
    public static String filePrefix(String name) {
        int dot = name.equals("..") ? -1 : name.indexOf('.', 1);
        return dot < 0 ? name : name.substring(0, dot);
    }

    /** Rust's {@code strip_prefix}, or null if the path does not start with the other. */
    public static String stripPrefix(String path, String base, boolean windows) {
        PathParts parts = new PathParts(path, windows), wanted = new PathParts(base, windows);
        while (true) {
            PathParts before = new PathParts(parts);
            Component found = parts.next(), next = wanted.next();
            if (next == null) return before.asPath();
            if (!next.equals(found)) return null;
        }
    }

    /** Rust's {@code ends_with}. */
    public static boolean endsWith(String path, String child, boolean windows) {
        PathParts parts = new PathParts(path, windows), wanted = new PathParts(child, windows);
        while (true) {
            Component next = wanted.nextBack();
            if (next == null) return true;
            if (!next.equals(parts.nextBack())) return false;
        }
    }

    // ---- changes of a path ------------------------------------------------------------------------------------------

    /** Rust's {@code push}. */
    public static void push(OsText buffer, String path, boolean windows) {
        String held = buffer.text;
        PathParts parts = new PathParts(held, windows), added = new PathParts(path, windows);
        boolean between = !held.isEmpty() && !separator(held.charAt(held.length() - 1), windows)
                && !(parts.drive() && parts.prefixLength == held.length());
        if (added.isAbsolute() || added.prefix != null) {
            buffer.cut(0);
        } else if (parts.verbatim() && !path.isEmpty()) {
            pushVerbatim(buffer, parts, added);
            return;
        } else if (added.hasRoot()) {
            buffer.cut(parts.prefixLength);
        } else if (between) {
            buffer.push(windows ? "\\" : "/");
        }
        buffer.push(path);
    }

    /** A path after {@code \\?\} is taken as it is, so that the dots and slashes of what is added are resolved here. */
    private static void pushVerbatim(OsText buffer, PathParts parts, PathParts added) {
        List<Component> all = new ArrayList<>();
        for (Component part = parts.next(); part != null; part = parts.next()) all.add(part);
        for (Component part = added.next(); part != null; part = added.next()) {
            if (part.isRootDir()) {
                while (all.size() > 1) all.remove(all.size() - 1);
                all.add(part);
            } else if (part.isParentDir()) {
                if (!all.isEmpty() && all.get(all.size() - 1) instanceof Component.Normal) all.remove(all.size() - 1);
            } else if (!part.isCurDir()) {
                all.add(part);
            }
        }
        OsText made = new OsText("");
        boolean between = false;
        for (Component part : all) {
            if (between && !part.isRootDir()) made.push("\\");
            made.push(part.isRootDir() ? "\\" : part.asOsStr().text());
            between = !part.isRootDir();
        }
        buffer.text = made.text;
        buffer.capacity = made.capacity;
    }

    /** Rust's {@code pop}. */
    public static boolean pop(OsText buffer, boolean windows) {
        String parent = parent(buffer.text, windows);
        if (parent == null) return false;
        buffer.cut(parent.length());
        return true;
    }

    /** Rust's {@code set_file_name}. */
    public static void setFileName(OsText buffer, String name, boolean windows) {
        if (fileName(buffer.text, windows) != null) pop(buffer, windows);
        push(buffer, name, windows);
    }

    /** Rust's {@code set_extension}, and {@code add_extension} with {@code add}. */
    public static boolean extension(OsText buffer, String extension, boolean add, boolean windows) {
        for (int index = 0; index < extension.length(); index++) {
            if (separator(extension.charAt(index), windows)) throw new Panic("extension cannot contain path separators: \"" + extension + "\"");
        }
        String name = fileName(buffer.text, windows);
        if (name == null) return false;
        if (add && extension.isEmpty()) return true;
        // The walk from the end leaves the path up to the name, and what follows the name is dropped.
        int at = nameStart(buffer.text, windows);
        buffer.cut(at + (add ? name.length() : stem(name)));
        if (!extension.isEmpty()) {
            buffer.reserveExact(OsText.length(extension) + 1L);
            buffer.push("." + extension);
        }
        return true;
    }

    private static int nameStart(String path, boolean windows) {
        PathParts parts = new PathParts(path, windows);
        int body = parts.beforeBody();
        while (true) {
            int start = parts.lastStart(body);
            if (parts.single(parts.path.substring(start)) != null) return start;
            parts.path = parts.path.substring(0, Math.max(start - 1, body));
        }
    }

    /** Rust's {@code with_extension}. */
    public static OsText withExtension(String path, String extension, boolean windows) {
        String name = fileName(path, windows);
        int dot = name == null ? 0 : stem(name);
        // Without an extension there is room for a dot and the new one; otherwise for the new one in place of the old.
        String old = name == null || dot == name.length() ? null : name.substring(dot + 1);
        String kept = old == null ? path : path.substring(0, path.length() - old.length());
        OsText made = new OsText("", (long) OsText.length(path) + OsText.length(extension) + (old == null ? 1 : -OsText.length(old)));
        made.push(kept);
        extension(made, extension, false, windows);
        return made;
    }

    /** The value as an Option: null is None. */
    public static Option<OsStr> text(String text) {
        return text == null ? Option.none() : Option.some(new OsStr(text));
    }
}
