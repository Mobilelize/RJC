package dev.rjc.runtime.support.hash;

import dev.rjc.rust.alloc.boxed.Box;
import dev.rjc.rust.alloc.rc.Rc;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.sync.Arc;
import dev.rjc.rust.core.cmp.Ordering;
import dev.rjc.rust.core.hash.Hash;
import dev.rjc.rust.core.hash.Hasher;
import dev.rjc.rust.core.iter.Iterator;
import dev.rjc.rust.core.net.IpAddr;
import dev.rjc.rust.core.net.Ipv4Addr;
import dev.rjc.rust.core.net.Ipv6Addr;
import dev.rjc.rust.core.net.SocketAddr;
import dev.rjc.rust.core.net.SocketAddrV4;
import dev.rjc.rust.core.net.SocketAddrV6;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.core.ops.ControlFlow;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.task.Poll;
import dev.rjc.rust.core.time.Duration;
import dev.rjc.rust.primitive.I128;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.primitive.Tuple3;
import dev.rjc.rust.primitive.Tuple4;
import dev.rjc.rust.primitive.U128;
import java.nio.charset.StandardCharsets;

/**
 * Rust's {@code Hash} of the values that Java code holds: what each type writes to a hasher, in the order of Rust 1.94.1, so
 * that a {@code DefaultHasher} gives Rust's number. An unsigned integer is carried by a signed Java one with the same bytes.
 * A record writes its components in order, as {@code #[derive(Hash)]} does. Not a Rust item.
 */
public final class Hashes {
    private Hashes() {}

    public static void hash(Object value, Hasher state) {
        if (value instanceof Hash) {
            ((Hash) value).hash(state);
        } else if (value instanceof Integer) {
            state.writeI32((Integer) value);
        } else if (value instanceof Long) {
            state.writeI64((Long) value);
        } else if (value instanceof Byte) {
            state.writeI8((Byte) value);
        } else if (value instanceof Short) {
            state.writeI16((Short) value);
        } else if (value instanceof Character) {
            state.writeU16((Character) value);
        } else if (value instanceof Boolean) {
            state.writeU8((byte) ((Boolean) value ? 1 : 0));
        } else if (value instanceof String || value instanceof RustString) {
            text(value.toString(), state);
        } else if (value instanceof I128) {
            state.writeI128((I128) value);
        } else if (value instanceof U128) {
            state.writeU128((U128) value);
        } else if (!library(value, state) && !record(value, state)) {
            throw new IllegalArgumentException(value == null ? "Rust has no null to hash" : value.getClass().getSimpleName()
                    + " has no Hash" + (value instanceof Number ? ": Rust does not hash a float" : " in Java: implement Hash"));
        }
    }

    /** str: its bytes and one that no text has. */
    private static void text(String text, Hasher state) {
        state.write(dev.rjc.rust.primitive.slice.SliceU8.of(text.getBytes(StandardCharsets.UTF_8)));
        state.writeU8((byte) 0xff);
    }

    /** The place of an enum's variant, then what it holds. */
    private static boolean variant(int place, Hasher state, Object... held) {
        state.writeIsize(place);
        for (Object one : held) hash(one, state);
        return true;
    }

    private static boolean all(Hasher state, Object... parts) {
        for (Object one : parts) hash(one, state);
        return true;
    }

    private static boolean library(Object value, Hasher state) {
        if (value instanceof Option) return ((Option<?>) value).isSome() ? variant(1, state, ((Option<?>) value).unwrap()) : variant(0, state);
        if (value instanceof Result) {
            Result<?, ?> result = (Result<?, ?>) value;
            return result.isOk() ? variant(0, state, result.ok().unwrap()) : variant(1, state, result.err().unwrap());
        }
        if (value instanceof Tuple0) return true;
        if (value instanceof Tuple2) return all(state, ((Tuple2<?, ?>) value)._0(), ((Tuple2<?, ?>) value)._1());
        if (value instanceof Tuple3) return all(state, ((Tuple3<?, ?, ?>) value)._0(), ((Tuple3<?, ?, ?>) value)._1(), ((Tuple3<?, ?, ?>) value)._2());
        if (value instanceof Tuple4) {
            Tuple4<?, ?, ?, ?> tuple = (Tuple4<?, ?, ?, ?>) value;
            return all(state, tuple._0(), tuple._1(), tuple._2(), tuple._3());
        }
        if (value instanceof Ordering) {                    // its values are of an i8
            state.writeI8((byte) (value == Ordering.Less ? -1 : value == Ordering.Equal ? 0 : 1));
            return true;
        }
        if (value instanceof Box) return all(state, ((Box<?>) value).asRef());
        if (value instanceof Rc) return all(state, ((Rc<?>) value).asRef());
        if (value instanceof Arc) return all(state, ((Arc<?>) value).asRef());
        if (value instanceof Bound.Included) return variant(0, state, ((Bound.Included<?>) value).value());
        if (value instanceof Bound.Excluded) return variant(1, state, ((Bound.Excluded<?>) value).value());
        if (value instanceof Bound.Unbounded) return variant(2, state);
        if (value instanceof Poll) return ((Poll<?>) value).isReady() ? variant(0, state, ((Poll<?>) value).readyValue().unwrap()) : variant(1, state);
        if (value instanceof ControlFlow.Continue) return variant(0, state, ((ControlFlow.Continue<?, ?>) value).value());
        if (value instanceof ControlFlow.Break) return variant(1, state, ((ControlFlow.Break<?, ?>) value).value());
        if (value instanceof Duration) {
            state.writeU64(((Duration) value).asSecs());
            state.writeU32(((Duration) value).subsecNanos());
            return true;
        }
        if (value instanceof Ipv4Addr) {                    // the octets as they lie in memory
            state.write(dev.rjc.rust.primitive.slice.SliceU8.of(((Ipv4Addr) value).octets()));
            return true;
        }
        if (value instanceof Ipv6Addr) {
            state.write(dev.rjc.rust.primitive.slice.SliceU8.of(((Ipv6Addr) value).octets()));
            return true;
        }
        if (value instanceof IpAddr.V4) return variant(0, state, ((IpAddr.V4) value).value());
        if (value instanceof IpAddr.V6) return variant(1, state, ((IpAddr.V6) value).value());
        if (value instanceof SocketAddr.V4) return variant(0, state, ((SocketAddr.V4) value).value());
        if (value instanceof SocketAddr.V6) return variant(1, state, ((SocketAddr.V6) value).value());
        if (value instanceof SocketAddrV4) return all(state, ((SocketAddrV4) value).ip(), ((SocketAddrV4) value).port());
        if (value instanceof SocketAddrV6) {
            SocketAddrV6 address = (SocketAddrV6) value;
            return all(state, address.ip(), address.port(), address.flowinfo(), address.scopeId());
        }
        return sequence(value, state);
    }

    /** A vector, a slice or an ordered collection: the length, then the items. Rust hashes no HashMap, HashSet or BinaryHeap. */
    private static boolean sequence(Object value, Hasher state) {
        String name = value.getClass().getSimpleName();
        if (!value.getClass().getName().startsWith("dev.rjc.rust.") || !name.matches("(?:Vec|Slice|SliceMut|VecDeque|LinkedList|BTreeSet|BTreeMap)(?:[IUF](?:8|16|32|64|Size))")) return false;
        if (name.contains("F")) throw new IllegalArgumentException("Rust does not hash a float");
        boolean vector = name.matches("Vec[IU].*");
        Iterator<?, ?> items = (Iterator<?, ?>) call(vector ? call(value, "asSlice") : value, "iter");
        state.writeUsize((Long) call(value, "len"));
        for (Option<?> item = items.next(); item.isSome(); item = items.next()) hash(item.unwrap(), state);
        return true;
    }

    private static Object call(Object value, String method) {
        try {
            return value.getClass().getMethod(method).invoke(value);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static boolean record(Object value, Hasher state) {
        var components = dev.rjc.runtime.support.Records.components(value);
        return components != null && all(state, components.values().toArray());
    }
}
