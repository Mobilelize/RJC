package dev.rjc.runtime.support.fmt;

import dev.rjc.runtime.Place;
import dev.rjc.rust.Panic;
import dev.rjc.rust.alloc.boxed.Box;
import dev.rjc.rust.alloc.rc.Rc;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.sync.Arc;
import dev.rjc.rust.core.cell.Cell;
import dev.rjc.rust.core.cell.LazyCell;
import dev.rjc.rust.core.cell.OnceCell;
import dev.rjc.rust.core.cell.Ref;
import dev.rjc.rust.core.cell.RefCell;
import dev.rjc.rust.core.cell.RefMut;
import dev.rjc.rust.core.fmt.Alignment;
import dev.rjc.rust.core.fmt.Debug;
import dev.rjc.rust.core.fmt.Display;
import dev.rjc.rust.core.fmt.FmtError;
import dev.rjc.rust.core.fmt.Formatter;
import dev.rjc.rust.core.fmt.FormattingOptions;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.net.AddrParseError;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.core.ops.ControlFlow;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.task.Poll;
import dev.rjc.rust.core.time.Duration;
import dev.rjc.rust.primitive.Char;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.primitive.Tuple3;
import dev.rjc.rust.primitive.Tuple4;
import dev.rjc.rust.std.ffi.OsStr;
import dev.rjc.rust.std.ffi.OsString;
import dev.rjc.rust.std.path.Path;
import dev.rjc.rust.std.path.PathBuf;
import dev.rjc.rust.std.sync.LazyLock;
import dev.rjc.rust.std.sync.Mutex;
import dev.rjc.rust.std.sync.MutexGuard;
import dev.rjc.rust.std.sync.OnceLock;
import dev.rjc.rust.std.sync.RwLock;
import dev.rjc.rust.std.sync.RwLockReadGuard;
import dev.rjc.rust.std.sync.RwLockWriteGuard;
import dev.rjc.rust.std.sync.TryLockError;
import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * Prints any Java value as Rust's Debug or Display does: the JVM's side of {@code &dyn Debug} and {@code &dyn Display}.
 * Not a Rust item.
 *
 * <p>A class says how it is printed by {@link Debug} and {@link Display}. The values of the library have their text of
 * Rust. Of Java itself, a String is a {@code str}, an array or another Collection a list, a Set a set and a Map a map; any
 * other object is printed by its toString.
 */
public final class Shown {
    private static final String LIBRARY = "dev.rjc.rust.";
    private static final BigInteger SECOND = BigInteger.valueOf(1_000_000_000);

    private Shown() {}

    static Panic noForm(String what) {
        return new Panic("plain Java cannot print " + what);
    }

    /** Whether the options change nothing, so that a plain text can be written as it is. */
    static boolean plain(Formatter f) {
        return !f.alternate() && !f.signPlus() && f.width().isNone() && f.precision().isNone() && f.options().getDebugAsHex().isNone();
    }

    /** The plain Debug text of a value. */
    public static String text(Object value) {
        var text = new StringBuilder();
        Template.done(debug(value, new Formatter(Template.into(text), new FormattingOptions())));
        return text.toString();
    }

    /** {@code Debug for str}, whose quotes are written by themselves. */
    private static Result<Tuple0, FmtError> text(String text, Formatter f) {
        String quoted = Errors.quoted(text);
        return f.writeStr("\"").andThen(ok -> quoted.length() == 2 ? Result.ok(ok) : f.writeStr(quoted.substring(1, quoted.length() - 1))).andThen(ok -> f.writeStr("\""));
    }

    /** A char in its quotes, as {@code Debug for char}. */
    public static String letter(int c) {
        return c == '"' ? "'\"'" : c == '\'' ? "'\\''" : "'" + Char.escapeDebug(c) + "'";
    }

    /** {@code Debug::fmt} of the value. */
    public static Result<Tuple0, FmtError> debug(Object value, Formatter f) {
        if (value instanceof Debug shown) return shown.debug(f);
        if (value == null) return f.writeStr("null");
        if (value instanceof String text) return text(text, f);
        if (value instanceof Boolean bool) return f.pad(bool.toString());
        var whole = Numbers.whole(value);
        if (whole != null) return whole.debug(f);
        if (value instanceof Float number) return Numbers.floating(f, number, true, true);
        if (value instanceof Double number) return Numbers.floating(f, number, false, true);
        Object inner = inner(value);
        if (inner != null) return debug(inner, f);
        return value.getClass().getName().startsWith(LIBRARY) ? library(value, f) : java(value, f);
    }

    /** {@code Display::fmt} of the value. */
    public static Result<Tuple0, FmtError> display(Object value, Formatter f) {
        if (value instanceof Display shown) return shown.display(f);
        if (value == null) return f.pad("null");
        if (value instanceof String || value instanceof Boolean || value instanceof RustString) return f.pad(value.toString());
        var whole = Numbers.whole(value);
        if (whole != null) return whole.decimal(f);
        if (value instanceof Float number) return Numbers.floating(f, number, true, false);
        if (value instanceof Double number) return Numbers.floating(f, number, false, false);
        Object inner = inner(value);
        if (inner != null) return display(inner, f);
        String type = value.getClass().getName(), name = value.getClass().getSimpleName(), text = value.toString();
        if (type.startsWith(LIBRARY)) {
            if (NUMBER.contains(name.replaceAll("\\d+$|Size$", ""))) return Replay.write(text, value.getClass(), f);
            if (!type.startsWith(LIBRARY + "core.net.") && !Errors.DISPLAY.contains(name) && !Errors.variant(value)) {
                throw noForm("a " + name + " with {}: Rust has no Display for it");
            }
        }
        return f.pad(text);
    }

    /** The classes of one integer, without its bits. */
    private static final Set<String> NUMBER = Errors.set("I", "U", "NonZeroI", "NonZeroU", "WrappingI", "WrappingU", "SaturatingI", "SaturatingU");

    /** {@code LowerHex::fmt} and the like. {@code type}: x, X, o, b, e or E. */
    static Result<Tuple0, FmtError> number(Object value, char type, Formatter f) {
        var whole = Numbers.whole(value);
        boolean upper = Character.isUpperCase(type), exponent = type == 'e' || type == 'E';
        if (whole != null) return exponent ? whole.exponent(f, upper) : whole.radix(f, type == 'o' ? 8 : type == 'b' ? 2 : 16, upper);
        if (exponent && value instanceof Float number) return Numbers.exponent(f, number, true, upper);
        if (exponent && value instanceof Double number) return Numbers.exponent(f, number, false, upper);
        throw new IllegalArgumentException("{:" + type + "} is for a number, not for " + (value == null ? "null" : "a " + value.getClass().getSimpleName()));
    }

    /** The value behind a pointer or a guard, which prints as the value; null for anything else. */
    private static Object inner(Object value) {
        if (value instanceof Box<?> held) return held.get();
        if (value instanceof Rc<?> held) return held.get();
        if (value instanceof Arc<?> held) return held.get();
        if (value instanceof Ref<?> held) return held.get();
        if (value instanceof RefMut<?> held) return held.get();
        if (value instanceof MutexGuard<?> held) return held.get();
        if (value instanceof RwLockReadGuard<?> held) return held.get();
        if (value instanceof RwLockWriteGuard<?> held) return held.get();
        return value instanceof Place<?> held ? held.get() : null;
    }

    private static Result<Tuple0, FmtError> java(Object value, Formatter f) {
        if (value instanceof Map<?, ?> map) {
            var shown = f.debugMap();
            for (var entry : map.entrySet()) shown.entry(entry.getKey(), entry.getValue());
            return shown.finish();
        }
        if (value instanceof Set<?> set) {
            var shown = f.debugSet();
            for (Object entry : set) shown.entry(entry);
            return shown.finish();
        }
        if (value instanceof Collection<?> list) {
            var shown = f.debugList();
            for (Object entry : list) shown.entry(entry);
            return shown.finish();
        }
        if (value.getClass().isArray()) {
            var shown = f.debugList();
            for (int index = 0, length = Array.getLength(value); index < length; index++) shown.entry(Array.get(value, index));
            return shown.finish();
        }
        var record = record(value, f);
        if (record != null) return record;
        return f.writeStr(value instanceof Enum<?> constant ? constant.name() : value.toString());
    }

    /**
     * A record as Rust's {@code #[derive(Debug)]} prints a struct: {@code Point { x: 1, y: 2 }}. Its components are read by
     * reflection: from Java 16 on those of the record (by name, as Java 8 has no such method), else those a rewrite for
     * Java 8 named ({@link Components}). Null for another object.
     */
    private static Result<Tuple0, FmtError> record(Object value, Formatter f) {
        Class<?> type = value.getClass();
        Components named = type.getAnnotation(Components.class);
        boolean record = type.getSuperclass() != null && type.getSuperclass().getName().equals("java.lang.Record");
        if (named == null && !record) return null;
        try {
            var struct = f.debugStruct(type.getSimpleName());
            if (named != null) {
                for (String name : named.value()) {
                    var field = type.getDeclaredField(name);
                    field.setAccessible(true);
                    struct.field(name, field.get(value));
                }
                return struct.finish();
            }
            for (Object component : (Object[]) Class.class.getMethod("getRecordComponents").invoke(type)) {
                var accessor = (java.lang.reflect.Method) component.getClass().getMethod("getAccessor").invoke(component);
                accessor.setAccessible(true);
                struct.field((String) component.getClass().getMethod("getName").invoke(component), accessor.invoke(value));
            }
            return struct.finish();
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (e instanceof Panic panic) throw panic;
            throw noForm("the record " + type.getSimpleName() + ": its components cannot be read (" + e + ")");
        }
    }

    private static Result<Tuple0, FmtError> tuple(Formatter f, String name, Object... fields) {
        var tuple = f.debugTuple(name);
        for (Object field : fields) tuple.field(field);
        return tuple.finish();
    }

    /** The records of the library, with their own Debug: a record of another class in its package is one of the program (a test). */
    private static final Set<String> LIBRARY_RECORDS = Errors.set("BTreeMapEntry", "IpAddr", "SocketAddr", "Bound", "ControlFlow", "Option", "Result", "Poll",
            "Tuple0", "Tuple2", "Tuple3", "Tuple4", "HashMapEntry", "Component", "Prefix", "TrySendError", "TryLockError");

    private static Result<Tuple0, FmtError> library(Object value, Formatter f) {
        Class<?> outer = value.getClass();
        while (outer.getEnclosingClass() != null) outer = outer.getEnclosingClass();
        if (!LIBRARY_RECORDS.contains(outer.getSimpleName())) {
            var record = record(value, f);
            if (record != null) return record;
        }
        if (value instanceof Tuple0) return f.pad("()");
        if (value instanceof Option.Some<?> some) return tuple(f, "Some", some.value());
        if (value instanceof Option.None<?>) return f.writeStr("None");
        if (value instanceof Result.Ok<?, ?> ok) return tuple(f, "Ok", ok.value());
        if (value instanceof Result.Err<?, ?> err) return tuple(f, "Err", err.error());
        if (value instanceof Tuple2<?, ?> all) return tuple(f, "", all._0(), all._1());
        if (value instanceof Tuple3<?, ?, ?> all) return tuple(f, "", all._0(), all._1(), all._2());
        if (value instanceof Tuple4<?, ?, ?, ?> all) return tuple(f, "", all._0(), all._1(), all._2(), all._3());
        if (value instanceof Poll.Ready<?> ready) return tuple(f, "Ready", ready.value());
        if (value instanceof Poll.Pending<?>) return f.writeStr("Pending");
        if (value instanceof ControlFlow.Continue<?, ?> flow) return tuple(f, "Continue", flow.value());
        if (value instanceof ControlFlow.Break<?, ?> flow) return tuple(f, "Break", flow.value());
        if (value instanceof Bound.Included<?> bound) return tuple(f, "Included", bound.value());
        if (value instanceof Bound.Excluded<?> bound) return tuple(f, "Excluded", bound.value());
        if (value instanceof Bound.Unbounded<?>) return f.writeStr("Unbounded");
        if (value instanceof Duration time) return duration(time, f);
        if (value instanceof RustString || value instanceof OsStr || value instanceof OsString || value instanceof Path || value instanceof PathBuf) {
            return text(value.toString(), f);
        }
        var cell = cell(value, f);
        if (cell != null) return cell;
        if (value.getClass().getName().startsWith(LIBRARY + "core.net.") && !(value instanceof AddrParseError)) return f.pad(value.toString());
        String name = value.getClass().getSimpleName(), error = Errors.debug(value, name);
        if (error != null) return Replay.write(error, value.getClass(), f);
        if (value instanceof Enum<?> constant) return f.writeStr(constant.name());
        if (Errors.DISPLAY.contains(name) || Errors.OPAQUE.contains(name) || !prints(value.getClass())) throw noForm("a " + name + " as Rust's Debug does");
        return Replay.write(value.toString(), value.getClass(), f);
    }

    private static boolean prints(Class<?> type) {
        try {
            return type.getMethod("toString").getDeclaringClass() != Object.class;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    private static Result<Tuple0, FmtError> cell(Object value, Formatter f) {
        if (value instanceof Cell<?> cell) return f.debugStruct("Cell").field("value", cell.get()).finish();
        if (value instanceof OnceCell<?> cell) return made(f, "OnceCell", cell.get());
        if (value instanceof OnceLock<?> cell) return made(f, "OnceLock", cell.get());
        if (value instanceof LazyCell<?> cell) return made(f, "LazyCell", LazyCell.get(cell));
        if (value instanceof LazyLock<?> cell) return made(f, "LazyLock", LazyLock.get(cell));
        if (value instanceof Mutex<?> lock) return mutex(lock, f);
        if (value instanceof RwLock<?> lock) return rwLock(lock, f);
        if (!(value instanceof RefCell<?> cell)) return null;
        var borrow = cell.tryBorrow();
        var struct = f.debugStruct("RefCell");
        if (borrow.isErr()) return struct.fieldWith("value", inner -> inner.writeStr("<borrowed>")).finish();
        var guard = borrow.unwrap();
        var shown = struct.field("value", guard.get()).finish();
        Mem.drop(guard);
        return shown;
    }

    /** A value that may not be there yet. */
    private static Result<Tuple0, FmtError> made(Formatter f, String name, Option<?> value) {
        var tuple = f.debugTuple(name);
        if (value.isSome()) tuple.field(value.unwrap());
        else tuple.fieldWith(inner -> inner.writeStr("<uninit>"));
        return tuple.finish();
    }

    private static <T> Result<Tuple0, FmtError> mutex(Mutex<T> mutex, Formatter f) {
        var locked = mutex.tryLock();
        MutexGuard<T> guard = null;
        if (locked.isOk()) guard = locked.unwrap();
        else if (locked.unwrapErr() instanceof TryLockError.Poisoned<MutexGuard<T>> poisoned) guard = poisoned.error().intoInner();
        return lock(f, "Mutex", guard, guard == null ? null : guard.get(), mutex.isPoisoned());
    }

    private static <T> Result<Tuple0, FmtError> rwLock(RwLock<T> lock, Formatter f) {
        var locked = lock.tryRead();
        RwLockReadGuard<T> guard = null;
        if (locked.isOk()) guard = locked.unwrap();
        else if (locked.unwrapErr() instanceof TryLockError.Poisoned<RwLockReadGuard<T>> poisoned) guard = poisoned.error().intoInner();
        return lock(f, "RwLock", guard, guard == null ? null : guard.get(), lock.isPoisoned());
    }

    private static Result<Tuple0, FmtError> lock(Formatter f, String name, Object guard, Object value, boolean poisoned) {
        var struct = f.debugStruct(name);
        if (guard == null) {
            struct.fieldWith("data", inner -> inner.writeStr("<locked>"));
        } else {
            struct.field("data", value);
            Mem.drop(guard);
        }
        return struct.field("poisoned", poisoned).finishNonExhaustive();
    }

    /** {@code fmt_decimal} of core/src/time.rs: in the largest unit of which there is one. */
    private static Result<Tuple0, FmtError> duration(Duration time, Formatter f) {
        BigDecimal nanos = new BigDecimal(new BigInteger(Long.toUnsignedString(time.asSecs())).multiply(SECOND).add(BigInteger.valueOf(time.subsecNanos())));
        int places = nanos.precision() > 9 ? 9 : nanos.precision() > 6 ? 6 : nanos.precision() > 3 ? 3 : 0;
        BigDecimal value = nanos.movePointLeft(places);
        if (f.precision().isSome()) value = value.setScale((int) (long) f.precision().unwrap(), RoundingMode.HALF_EVEN);
        else value = value.signum() == 0 ? BigDecimal.ZERO : value.stripTrailingZeros();
        String unit = places == 9 ? "s" : places == 6 ? "ms" : places == 3 ? "\u00b5s" : "ns";
        return Numbers.padded(f, (f.signPlus() ? "+" : "") + value.toPlainString() + unit, Alignment.Left);
    }
}
