"""Generate the channels of std::sync::mpsc: Sender, SyncSender, Receiver, their errors and iterators.

Source, rust-src 1.94.1: std/src/sync/mpsc.rs and what it uses, std/src/sync/mpmc/ (list.rs without a bound, array.rs
with one, zero.rs for the bound 0, where a send ends when the value is received).

The Java classes are written over one package-private class Channel with a lock, not over Rust's lock-free lists. What a
program sees is the same: the order of one sender's values, when a call waits, and when a channel is closed.

A channel closes when its last Sender or its Receiver ends. The JVM sees no end of a variable, so Mem.drop says it, as for
Rc and the locks; a Receiver whose senders were left alone waits for ever.

There are no native forms: a channel would live in one call of native code, which starts no threads, so nobody is at the
other end. A wait is not ended by Thread.interrupt, which Rust does not have: the thread keeps its interrupt for later.

The test cases are a table (tools/generators/generate_cases.py). Called by tools/generate_families.py; it has
no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families
from generate_lock import HEAD
from generate_sync import THREADS

JAVA = families.JAVA
TEST = families.TEST.with_name("RustMpscTest.java")
VECTORS = families.VECTORS.with_name("rust-mpsc.tsv")
MPSC = "std::sync::mpsc::"
# Java class -> Rust item. The iterators have the name of their collection, as those of the other collections.
TYPES = {**{name: name for name in ("Sender", "SyncSender", "Receiver", "SendError", "RecvError", "TryRecvError", "RecvTimeoutError", "TrySendError")},
         "ReceiverIter": "Iter", "ReceiverTryIter": "TryIter", "ReceiverIntoIter": "IntoIter"}
ITEM = "Java has no associated type: the item type is the type parameter T"
HUGE = "a bound that Rust could not allocate is accepted here, as the queue grows with its values"


def function(owner, name, declaration, body, adapted=""):
    return Member((f"{MPSC}{owner}::{name}" if owner else MPSC + name,), f"public {declaration}", body, adapted)


def trait(identifier, owner, declaration, body, instance="", adapted=""):
    return Member((identifier,), declaration, body, adapted, MPSC + owner, instance)


CLONE, EQ, FROM, NEXT, INTO = ("core::clone::Clone::clone", "core::cmp::PartialEq::eq", "core::convert::From::from",
                               "core::iter::Iterator::next", "core::iter::IntoIterator::into_iter")


def sender(java):
    tried = [function(java, "try_send", "Result<Tuple0, TrySendError<T>> trySend(T t)", "return held().trySend(t);")]
    return [
        function(java, "send", "Result<Tuple0, SendError<T>> send(T t)",
                 "return held().send(t) ? Result.ok(Tuple0.UNIT) : Result.err(new SendError<>(t));"),
        *(tried if java == "SyncSender" else []),
        trait(CLONE, java, f"public {java}<T> clone()", f"Channel<T> shared = held();\n        shared.senderAdded();\n        return new {java}<>(shared);"),
    ]


def same(owner):
    return trait(EQ, owner, f"public boolean eq({owner} other)", "return this == other;")


def closed(owner):
    return trait(FROM, owner, f"public static {owner} from(RecvError err)", "return Disconnected;", "From<RecvError>")


def following(java, call):
    return [trait(NEXT, TYPES[java], "@Override public Option<T> next()", f"return receiver.{call}().ok();")]


MEMBERS = {
    "Mpsc": [
        function("", "channel", "static <T> Tuple2<Sender<T>, Receiver<T>> channel()",
                 "Channel<T> made = new Channel<>(-1);\n        return new Tuple2<>(new Sender<>(made), new Receiver<>(made));"),
        function("", "sync_channel", "static <T> Tuple2<SyncSender<T>, Receiver<T>> syncChannel(long bound)",
                 "if (Long.compareUnsigned(bound, Long.MAX_VALUE / 16) > 0) throw new Panic(\"capacity overflow\");\n"
                 "        Channel<T> made = new Channel<>(bound);\n        return new Tuple2<>(new SyncSender<>(made), new Receiver<>(made));", HUGE),
    ],
    "Sender": sender("Sender"),
    "SyncSender": sender("SyncSender"),
    "Receiver": [
        function("Receiver", "try_recv", "Result<T, TryRecvError> tryRecv()",
                 "return held().receive(0, TryRecvError.Empty, TryRecvError.Disconnected);"),
        function("Receiver", "recv", "Result<T, RecvError> recv()", "return held().receive(-1, RecvError.INSTANCE, RecvError.INSTANCE);"),
        function("Receiver", "recv_timeout", "Result<T, RecvTimeoutError> recvTimeout(Duration timeout)",
                 "return held().receive(Waits.nanos(timeout), RecvTimeoutError.Timeout, RecvTimeoutError.Disconnected);"),
        function("Receiver", "iter", "ReceiverIter<T> iter()", "held();\n        return new ReceiverIter<>(this);"),
        function("Receiver", "try_iter", "ReceiverTryIter<T> tryIter()", "held();\n        return new ReceiverTryIter<>(this);"),
        trait(INTO, "Receiver", "@Override public ReceiverIntoIter<T> intoIter()",
              "Receiver<T> moved = new Receiver<>(held());\n        channel = null;\n        return new ReceiverIntoIter<>(moved);", adapted=ITEM),
    ],
    "SendError": [
        trait(CLONE, "SendError", "public SendError<T> clone()", "return new SendError<>(Counted.cloned(_0));"),
        trait(EQ, "SendError", "@Override public boolean eq(SendError<T> other)", "return RustItems.equal(_0, other._0);"),
    ],
    "RecvError": [same("RecvError")],
    "TryRecvError": [same("TryRecvError"), closed("TryRecvError")],
    "RecvTimeoutError": [same("RecvTimeoutError"), closed("RecvTimeoutError")],
    "TrySendError": [
        trait(FROM, "TrySendError", "static <T> TrySendError<T> from(SendError<T> err)", "return new Disconnected<>(err._0());", "From<SendError<T>>"),
        trait(EQ, "TrySendError", "@Override default boolean eq(TrySendError<T> other)",
              "return isFull() == other.isFull() && RustItems.equal(value(), other.value());"),
    ],
    "ReceiverIter": following("ReceiverIter", "recv"),
    "ReceiverTryIter": following("ReceiverTryIter", "tryRecv"),
    "ReceiverIntoIter": following("ReceiverIntoIter", "recv"),
}


def body(name):
    return "".join(member.java() for member in MEMBERS[name]).rstrip("\n")


CHANNEL = HEAD + """import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.Counted;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Objects;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/** What the two ends of a channel share. Every field is used with the lock held. Not a Rust item. */
final class Channel<T> {
    /** A value whose sender waits until it is received, in a channel with the bound 0. */
    private static final class Offer<T> {
        final T value;
        boolean taken;

        Offer(T value) {
            this.value = value;
        }
    }

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition sent = lock.newCondition(), received = lock.newCondition();
    private final ArrayDeque<T> items = new ArrayDeque<>();
    private final ArrayDeque<Offer<T>> offers = new ArrayDeque<>();
    private final long bound;           // below zero: none
    private long senders = 1;
    private boolean receiving = true;
    private int hungry;                 // the threads that wait for a value; with the bound 0, items has no more values than these

    Channel(long bound) {
        this.bound = bound;
    }

    /** Whether a value can be added now without a wait. */
    private boolean room() {
        return bound < 0 || items.size() < (bound == 0 ? hungry : bound);
    }

    private void add(T value) {
        items.add(value);
        sent.signal();
    }

    /** Sends the value, after a wait for room; false if the receiver is gone. */
    boolean send(T value) {
        Objects.requireNonNull(value);
        lock.lock();
        try {
            if (bound == 0 && receiving && !room()) {
                Offer<T> offer = new Offer<>(value);
                offers.add(offer);
                sent.signal();
                while (!offer.taken && receiving) received.awaitUninterruptibly();
                return offer.taken;
            }
            while (receiving && !room()) received.awaitUninterruptibly();
            if (receiving) add(value);
            return receiving;
        } finally {
            lock.unlock();
        }
    }

    Result<Tuple0, TrySendError<T>> trySend(T value) {
        Objects.requireNonNull(value);
        lock.lock();
        try {
            if (!receiving) return Result.err(new TrySendError.Disconnected<>(value));
            if (!room()) return Result.err(new TrySendError.Full<>(value));
            add(value);
            return Result.ok(Tuple0.UNIT);
        } finally {
            lock.unlock();
        }
    }

    /** The next value, or null if there is none now. */
    private T take() {
        T value = items.poll();
        if (value != null) {
            if (bound > 0) received.signal();
            return value;
        }
        Offer<T> offer = offers.poll();
        if (offer == null) return null;
        offer.taken = true;
        received.signalAll();           // every sender waits for its own offer
        return offer.value;
    }

    /** The next value, after a wait of at most so many nanoseconds; below zero is no limit. */
    <E> Result<T, E> receive(long nanos, E empty, E closed) {
        long start = nanos > 0 ? System.nanoTime() : 0, left = nanos;
        boolean interrupted = false;
        lock.lock();
        try {
            while (true) {
                T value = take();
                if (value != null) return Result.ok(value);
                if (senders == 0) return Result.err(closed);
                if (nanos >= 0 && left <= 0) return Result.err(empty);
                hungry++;
                try {
                    if (nanos < 0) sent.awaitUninterruptibly();
                    else left = sent.awaitNanos(left);
                } catch (InterruptedException later) {
                    interrupted = true;
                    left = nanos - (System.nanoTime() - start);
                } finally {
                    hungry--;
                }
            }
        } finally {
            lock.unlock();
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    void senderAdded() {
        lock.lock();
        senders++;
        lock.unlock();
    }

    void senderEnds() {
        lock.lock();
        if (--senders == 0) sent.signalAll();
        lock.unlock();
    }

    /** The receiver ends, and with it the values that nobody received. */
    void receiverEnds() {
        lock.lock();
        receiving = false;
        ArrayList<T> left = new ArrayList<>(items);
        items.clear();
        offers.clear();                 // their senders get them back
        received.signalAll();
        lock.unlock();
        for (T value : left) Counted.drop(value);
    }
}
"""


def ending(java, ends):
    """The field of one end of the channel, and its end."""
    return f"""    private volatile Channel<T> channel;         // null: it was dropped or taken

    {java}(Channel<T> channel) {{
        this.channel = channel;
    }}

    private Channel<T> held() {{
        Channel<T> held = channel;
        if (held == null) throw new Panic("use of a moved value: the {java} was dropped or taken");
        return held;
    }}

    /** The end of this {java}, which {{@link Mem#drop}} calls. Not a Rust function. */
    @Override public void dropped() {{
        Channel<T> ended;
        synchronized (this) {{
            ended = held();
            channel = null;
        }}
        ended.{ends}();
    }}
"""


MESSAGE = """    /** The message, as Rust's {@code Display}. */
    @Override public String toString() {
        return %s;
    }
"""
COMPARED = ("core::cmp::PartialEq", "core::cmp::Eq", "core::fmt::Display")


def classes(items):
    def tag(name, *traits, adapted=""):
        path = MPSC + TYPES[name]
        found = [identifier for of in traits for identifier in families.impl_ids(items, path, (of,), (of,))]
        text = families.rust_tag([path] + found)
        return f'{text[:-1]}, adapted = "{adapted}")' if adapted else text

    def sender_class(java, about):
        return HEAD + f"""import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.Counted;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {MPSC}{java}}}: {about}
 * Each thread may have a {{@link #clone}}. The channel closes for the receiver when the last sender ends, which
 * {{@link Mem#drop}} says: the JVM does not see the end of a variable.
 */
{tag(java, "core::clone::Clone")}
public final class {java}<T> implements Counted {{
{ending(java, "senderEnds")}
{body(java)}

    /** The text, as Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        return "{java} {{ .. }}";
    }}
}}
"""

    def iterator(java, about, owns=False):
        ends = """    /** The end of the receiver inside, which {@link Mem#drop} calls. Not a Rust function. */
    @Override public void dropped() {
        receiver.dropped();
    }

""" if owns else ""
        return HEAD + "import dev.rjc.runtime.Option;\n" + ("import dev.rjc.runtime.support.Counted;\n" if owns else "") + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code {MPSC}{TYPES[java]}}}: {about} */
{tag(java, "core::iter::Iterator", adapted=ITEM)}
public final class {java}<T> implements Iterator<T, {java}<T>>{', Counted' if owns else ''} {{
    private final Receiver<T> receiver;

    {java}(Receiver<T> receiver) {{
        this.receiver = receiver;
    }}

{ends}{body(java)}
}}
"""

    def errors(java, about, constants):
        arms = ",\n".join((f'    /** {{@code {MPSC}{java}::{name}}}. */\n    @Rust("#{name}")\n' if name != "INSTANCE" else "    /** The only value. */\n")
                          + f'    {name}("{text}")' for name, text in constants)
        return HEAD + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code {MPSC}{java}}}: {about} */
{tag(java, "core::clone::Clone", "core::marker::Copy", *COMPARED)}
public enum {java} {{
{arms};

    private final String text;

    {java}(String text) {{
        this.text = text;
    }}

{body(java)}

{MESSAGE % "text"}}}
"""

    def variant(name, about, text):
        return f"""    /** {{@code {MPSC}TrySendError::{name}}}: {about} */
    @Rust("#{name}")
    record {name}<T>(T value) implements TrySendError<T> {{
        public {name} {{ Objects.requireNonNull(value, "value"); }}

        /** The message, as Rust's {{@code Display}}. */
        @Override public String toString() {{
            return "{text}";
        }}
    }}
"""

    return {
        "Channel": CHANNEL,
        "Mpsc": HEAD + f"""import dev.rjc.upstream.Rust;

/**
 * Functions of Rust's module {{@code std::sync::mpsc}}: a queue on which threads send values to one receiver. A channel without
 * a bound never makes a sender wait. One with a bound does when so many values are in it, and with the bound 0 a send
 * ends when its value is received.
 *
 * <p>Say with {{@link Mem#drop}} that a sender ends: a receiver waits as long as there is one.
 */
public final class Mpsc {{
    private Mpsc() {{}}

{body("Mpsc")}
}}
""",
        "Sender": sender_class("Sender", "the sending end of {@link Mpsc#channel}. It never waits."),
        "SyncSender": sender_class("SyncSender", "the sending end of {@link Mpsc#syncChannel}. {@link #send} waits for room."),
        "Receiver": HEAD + f"""import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.support.Waits;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {MPSC}Receiver}}: the receiving end of a channel. The values that were sent before the last sender ended are
 * still received. When this ends, which {{@link Mem#drop}} says, the values left in the channel end too, and every send fails.
 */
{tag("Receiver", "core::iter::IntoIterator")}
public final class Receiver<T> implements IntoIterator<T, ReceiverIntoIter<T>>, Counted {{
{ending("Receiver", "receiverEnds")}
{body("Receiver")}

    /** The text, as Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        return "Receiver {{ .. }}";
    }}
}}
""",
        "SendError": HEAD + f"""import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.support.RustEq;
import dev.rjc.runtime.support.RustItems;
import dev.rjc.upstream.Rust;
import java.util.Objects;

/** Rust's {{@code {MPSC}SendError}}: the receiver is gone. {{@link #_0}} is the value that was not sent. */
{tag("SendError", "core::clone::Clone", *COMPARED)}
public final class SendError<T> implements RustEq<SendError<T>> {{
    private final T _0;

    /** {{@code SendError(value)}}: Rust's tuple struct constructor. */
    public SendError(T value) {{
        this._0 = Objects.requireNonNull(value);
    }}

    /** The value: the field {{@code .0}} of Rust's tuple struct. */
    public T _0() {{
        return _0;
    }}

{body("SendError")}

{MESSAGE % '"sending on a closed channel"'}}}
""",
        "RecvError": errors("RecvError", "the channel is empty and every sender is gone.", (("INSTANCE", "receiving on a closed channel"),)),
        "TryRecvError": errors("TryRecvError", "there is no value now.",
                               (("Empty", "receiving on an empty channel"), ("Disconnected", "receiving on a closed channel"))),
        "RecvTimeoutError": errors("RecvTimeoutError", "no value came in time.",
                                   (("Timeout", "timed out waiting on channel"), ("Disconnected", "channel is empty and sending half is closed"))),
        "TrySendError": HEAD + f"""import dev.rjc.runtime.support.RustEq;
import dev.rjc.runtime.support.RustItems;
import dev.rjc.upstream.Rust;
import java.util.Objects;

/** Rust's {{@code {MPSC}TrySendError}}: the value was not sent, and is in here. */
{tag("TrySendError", *COMPARED)}
public sealed interface TrySendError<T> extends RustEq<TrySendError<T>> permits TrySendError.Full, TrySendError.Disconnected {{
{variant("Full", "the channel has as many values as it may have.", "sending on a full channel")}
{variant("Disconnected", "the receiver is gone.", "sending on a closed channel")}
    /** The value that was not sent. Not a Rust function: Rust writes a {{@code match}}. */
    T value();

    /** Whether there was no room. Not a Rust function: Rust writes a {{@code match}}. */
    default boolean isFull() {{
        return this instanceof Full;
    }}

{body("TrySendError")}
}}
""",
        "ReceiverIter": iterator("ReceiverIter", "waits for each value and ends when the channel is closed and empty."),
        "ReceiverTryIter": iterator("ReceiverTryIter", "the values that are there now; it never waits."),
        "ReceiverIntoIter": iterator("ReceiverIntoIter", "as {@link ReceiverIter}, and owns the receiver.", True),
    }


# ---- tests ---------------------------------------------------------------------------------------------------

from generate_mpsc_cases import CASES, HELPERS, RUST_PRELUDE     # noqa: E402  the table alone, as it is long

TABLE = generate_cases.Table(
    TEST, VECTORS, [Case(name if "core::" in name else MPSC + name, label, rust, java) for name, label, rust, java in CASES],
    "Runs the channels of std::sync::mpsc (tools/generators/generate_mpsc.py).", rust_prelude=RUST_PRELUDE, java_helpers=THREADS + HELPERS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for members in MEMBERS.values() for member in members]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in classes(items).items()}}
        self.rust_types = {"Mpsc": MPSC + "Mpsc", "Channel": MPSC + "Channel", **{java: MPSC + rust for java, rust in TYPES.items()}}
        self.count = self.rules = len(everything)
        self.classes = len(TYPES) + 1
        self.rows, self.types = [], ()

    def rust_program(self):
        return TABLE.rust_programs()
