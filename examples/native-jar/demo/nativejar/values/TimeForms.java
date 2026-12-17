package demo.nativejar.values;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.time.Duration;
import dev.rjc.rust.std.thread.Threads;
import dev.rjc.rust.std.time.Instant;
import dev.rjc.rust.std.time.SystemTime;
import dev.rjc.rust.std.time.SystemTimeError;

/** Native methods with Rust's clocks. A clock never gives the same value twice, so they answer with what always holds. */
public final class TimeForms {
    private TimeForms() {}

    /** Measures a piece of work: the clock has not gone back. */
    public static long measured(int rounds) {
        Instant start = Instant.now();
        VecI32 items = new VecI32();
        for (int index = 0; index < rounds; index++) items.push(index ^ rounds);
        Duration took = start.elapsed();
        Instant end = Instant.now();
        long seen = took.asSecs() < 100 ? 1 : 0;
        seen = seen * 10 + (end.cmp(start).isGe() ? 1 : 0);
        return seen * 1000 + items.len();
    }

    /** The difference of two instants is what was added. */
    public static long shifted(long seconds, int nanos) {
        Instant now = Instant.now();
        Instant later = now.add(new Duration(seconds, nanos));
        Duration between = later.durationSince(now);
        long seen = between.asSecs() * 1000 + between.subsecMillis();
        seen = seen * 10 + (later.sub(between).eq(now) ? 1 : 0);
        seen = seen * 10 + (now.checkedDurationSince(later).isNone() ? 1 : 0);
        return seen * 10 + (now.saturatingDurationSince(later).isZero() ? 1 : 0);
    }

    public static boolean reaches(long seconds) {
        Option<Instant> later = Instant.now().checkedAdd(Duration.fromSecs(seconds));
        return later.isSome();
    }

    /** Dates are counted from 1970: here the year 2001 and back. */
    public static long dated(long seconds, int nanos) {
        SystemTime date = SystemTime.UNIX_EPOCH.add(new Duration(seconds, nanos));
        Duration since = date.durationSince(SystemTime.UNIX_EPOCH).unwrap();
        Result<Duration, SystemTimeError> back = SystemTime.UNIX_EPOCH.durationSince(date);
        long seen = back.isErr() ? back.unwrapErr().duration().asSecs() : -1;
        return seen * 1_000_000_000 + since.subsecNanos();
    }

    /** A thread that sleeps wakes when the time is over, not before. */
    public static boolean rested(int millis) {
        Instant start = Instant.now();
        Threads.sleep(Duration.fromMillis(millis));
        Threads.yieldNow();
        return start.elapsed().cmp(Duration.fromMillis(millis)).isGe() && !Threads.panicking();
    }

    public static boolean plausible() {
        SystemTime now = SystemTime.now();
        long seconds = now.durationSince(SystemTime.UNIX_EPOCH).unwrap().asSecs();
        return seconds > 1_577_000_000L && now.sub(Duration.fromSecs(50)).elapsed().unwrap().asSecs() >= 40;
    }

    /** Past the last moment of an Instant. */
    public static boolean failing(int value) {
        Instant last = Instant.now().add(new Duration(-value, 0));
        return last.eq(last);
    }
}
