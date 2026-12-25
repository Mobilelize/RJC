package dev.rjc.runtime.support;

import dev.rjc.rust.Panic;
import dev.rjc.rust.alloc.boxed.Box;
import dev.rjc.rust.alloc.rc.Rc;
import dev.rjc.rust.alloc.rc.RcWeak;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.sync.Arc;
import dev.rjc.rust.alloc.sync.ArcWeak;
import dev.rjc.rust.core.cell.Cell;
import dev.rjc.rust.core.cell.LazyCell;
import dev.rjc.rust.core.cell.OnceCell;
import dev.rjc.rust.core.cell.RefCell;
import dev.rjc.rust.core.ops.ControlFlow;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.task.Poll;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.primitive.Tuple3;
import dev.rjc.rust.primitive.Tuple4;
import dev.rjc.rust.std.sync.Mutex;
import dev.rjc.rust.std.sync.LazyLock;
import dev.rjc.rust.std.sync.OnceLock;
import dev.rjc.rust.std.sync.PoisonError;
import dev.rjc.rust.std.sync.RwLock;
import dev.rjc.rust.std.sync.TryLockError;
import dev.rjc.rust.std.sync.mpsc.SendError;
import dev.rjc.rust.std.sync.mpsc.TrySendError;
import java.lang.reflect.InvocationTargetException;

/**
 * A value whose end other values see: Rust's {@code Rc}, {@code Arc} and their {@code Weak}, which a count
 * knows, {@code Ref} and {@code RefMut}, which borrow a {@code RefCell}, and the guards of {@code Mutex} and
 * {@code RwLock}, which hold the lock, the ends of a channel, which closes with them, and the handle of a thread. The JVM sees no end of a variable, so {@code Mem.drop} tells the value that it ends. A {@code Box} ends the value that it holds. Not a Rust item.
 */
public interface Counted {
    /** The end of this handle: the count goes down or the borrow ends, and any later use is a Panic. */
    void dropped();

    /** Ends the handles in a value that is dropped: the value itself, and what a value of the library holds. */
    static void drop(Object value) {
        // Small, so that the JIT puts it into the caller: then it sees where a guard ends and needs no object for it.
        if (value instanceof Counted) ((Counted) value).dropped();
        else Parts.drop(value);
    }

    /** What a value that is no handle itself holds. A class of its own, as an interface of Java 8 has no private method. */
    final class Parts {
        private Parts() {}

        private static void drop(Object value) {
            if (value instanceof Option) {
                if (((Option<?>) value).isSome()) Counted.drop(((Option<?>) value).unwrap());
            } else if (value instanceof Result) {
                Result<?, ?> result = (Result<?, ?>) value;
                Counted.drop(result.isOk() ? result.ok().unwrap() : result.err().unwrap());
            } else if (value instanceof Poll) {
                Counted.drop(((Poll<?>) value).readyValue());
            } else if (value instanceof ControlFlow) {
                Counted.drop(((ControlFlow<?, ?>) value).breakValue());
                Counted.drop(((ControlFlow<?, ?>) value).continueValue());
            } else if (value instanceof Cell) {
                Counted.drop(((Cell<?>) value).get());
            } else if (value instanceof OnceCell) {
                Counted.drop(((OnceCell<?>) value).get());
            } else if (value instanceof OnceLock) {
                Counted.drop(((OnceLock<?>) value).intoInner());
            } else if (value instanceof LazyCell) {
                Counted.drop(LazyCell.get((LazyCell<?>) value));
            } else if (value instanceof LazyLock) {
                Counted.drop(LazyLock.get((LazyLock<?>) value));
            } else if (value instanceof RefCell) {
                Counted.drop(((RefCell<?>) value).intoInner());
            } else if (value instanceof Mutex) {
                Counted.drop(((Mutex<?>) value).intoInner());
            } else if (value instanceof RwLock) {
                Counted.drop(((RwLock<?>) value).intoInner());
            } else if (value instanceof PoisonError) {
                Counted.drop(((PoisonError<?>) value).intoInner());
            } else if (value instanceof TryLockError) {
                Counted.drop(((TryLockError<?>) value).poisonError());
            } else if (value instanceof SendError) {
                Counted.drop(((SendError<?>) value)._0());
            } else if (value instanceof TrySendError) {
                Counted.drop(((TrySendError<?>) value).value());
            } else if (value instanceof Tuple2) {
                Counted.drop(((Tuple2<?, ?>) value)._0());
                Counted.drop(((Tuple2<?, ?>) value)._1());
            } else if (value instanceof Tuple3) {
                Counted.drop(((Tuple3<?, ?, ?>) value)._0());
                Counted.drop(((Tuple3<?, ?, ?>) value)._1());
                Counted.drop(((Tuple3<?, ?, ?>) value)._2());
            } else if (value instanceof Tuple4) {
                Counted.drop(((Tuple4<?, ?, ?, ?>) value)._0());
                Counted.drop(((Tuple4<?, ?, ?, ?>) value)._1());
                Counted.drop(((Tuple4<?, ?, ?, ?>) value)._2());
                Counted.drop(((Tuple4<?, ?, ?, ?>) value)._3());
            }
        }
    }

    /**
     * Rust's {@code T::clone} of a value. A value that does not change is its own clone. A class that this
     * does not know has no clone: sharing it would let one owner see what the other writes.
     */
    @SuppressWarnings("unchecked")
    static <T> T cloned(T value) {
        return (T) copy(value);
    }

    /** {@link #cloned} without a type. */
    static Object copy(Object value) {
        if (value instanceof Number || value instanceof Boolean || value instanceof Character || value instanceof String || value instanceof Enum) return value;
        if (value instanceof Rc) return ((Rc<?>) value).clone();
        if (value instanceof RcWeak) return ((RcWeak<?>) value).clone();
        if (value instanceof Arc) return ((Arc<?>) value).clone();
        if (value instanceof ArcWeak) return ((ArcWeak<?>) value).clone();
        if (value instanceof OnceLock) return ((OnceLock<?>) value).clone();
        if (value instanceof RefCell) return ((RefCell<?>) value).clone();
        if (value instanceof Box) return ((Box<?>) value).clone();
        if (value instanceof Option) return ((Option<?>) value).isSome() ? Option.some(copy(((Option<?>) value).unwrap())) : value;
        if (value instanceof Result) {
            Result<?, ?> result = (Result<?, ?>) value;
            return result.isOk() ? Result.ok(copy(result.ok().unwrap())) : Result.err(copy(result.err().unwrap()));
        }
        if (value instanceof Poll) return ((Poll<?>) value).isReady() ? Poll.ready(copy(((Poll<?>) value).readyValue().unwrap())) : value;
        if (value instanceof ControlFlow) {
            ControlFlow<?, ?> flow = (ControlFlow<?, ?>) value;
            return flow.isBreak() ? ControlFlow.break_(copy(flow.breakValue().unwrap())) : ControlFlow.continue_(copy(flow.continueValue().unwrap()));
        }
        if (value instanceof Cell) return new Cell<>(copy(((Cell<?>) value).get()));
        if (value instanceof OnceCell) {
            OnceCell<Object> made = new OnceCell<>();
            if (((OnceCell<?>) value).get().isSome()) made.set(copy(((OnceCell<?>) value).get().unwrap()));
            return made;
        }
        if (value instanceof Tuple2) return new Tuple2<>(copy(((Tuple2<?, ?>) value)._0()), copy(((Tuple2<?, ?>) value)._1()));
        if (value instanceof Tuple3) {
            Tuple3<?, ?, ?> held = (Tuple3<?, ?, ?>) value;
            return new Tuple3<>(copy(held._0()), copy(held._1()), copy(held._2()));
        }
        if (value instanceof Tuple4) {
            Tuple4<?, ?, ?, ?> held = (Tuple4<?, ?, ?, ?>) value;
            return new Tuple4<>(copy(held._0()), copy(held._1()), copy(held._2()), copy(held._3()));
        }
        if (value instanceof TrySendError) {
            Object held = copy(((TrySendError<?>) value).value());
            return ((TrySendError<?>) value).isFull() ? new TrySendError.Full<>(held) : new TrySendError.Disconnected<>(held);
        }
        if (value instanceof RustString) return Str.toOwned(((RustString) value).asStr());
        String name = value.getClass().getName();
        if (name.startsWith("dev.rjc.rust.core.net.")) return value;
        if (name.startsWith("dev.rjc.rust.")) {
            try {
                return value.getClass().getMethod("clone").invoke(value);
            } catch (InvocationTargetException thrown) {
                if (thrown.getCause() instanceof RuntimeException) throw (RuntimeException) thrown.getCause();
                throw new IllegalStateException(thrown.getCause());
            } catch (ReflectiveOperationException none) {
                // Falls through: this class has no clone.
            }
        }
        throw new Panic(name + " has no clone in Java");
    }
}
