package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.rjc.rust.core.time.Duration;
import dev.rjc.rust.std.time.Instant;
import dev.rjc.rust.std.time.SystemTime;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * The clocks of systems other than Windows, in a JVM that is told it runs on Linux. The expected values follow from
 * Timespec in std/src/sys/pal/unix/time.rs (rust-src 1.94.1); rustc computes those of the system it runs on
 * (RustTimeTest), so these are not compared with it.
 */
class ClockSystemsTest {
    private static final String EXPECTED = String.join("\n",
            "SystemTime { tv_sec: 0, tv_nsec: 0 }",
            "SystemTime { tv_sec: 5, tv_nsec: 250 }",               // nothing is rounded to 100 ns
            "SystemTime { tv_sec: -1, tv_nsec: 999999999 }",        // before 1970 the nanoseconds count up
            "0 1", "-0 1", "1 0",
            "SystemTime { tv_sec: -20000000000, tv_nsec: 0 }",      // before 1601
            "SystemTime { tv_sec: 9223372036854775807, tv_nsec: 999999999 }",
            "none", "none",
            "SystemTime { tv_sec: -9223372036854775808, tv_nsec: 0 }",
            "none", "none",
            "18446744073709551615 999999999",                       // from the first to the last moment
            "true", "true", "none", "true");

    @Test void aSystemOtherThanWindowsCountsSecondsAndNanoseconds() throws Exception {
        String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
        Process process = new ProcessBuilder(java, "-Dos.name=Linux", "-cp", System.getProperty("java.class.path"), Other.class.getName())
                .redirectErrorStream(true).start();
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        byte[] part = new byte[4096];
        try (InputStream output = process.getInputStream()) {
            for (int count = output.read(part); count >= 0; count = output.read(part)) text.write(part, 0, count);
        }
        assertEquals(true, process.waitFor(60, TimeUnit.SECONDS));
        assertEquals(EXPECTED, text.toString("UTF-8").trim().replace("\r\n", "\n"));
    }

    static final class Other {
        private static String text(Duration value) {
            return Long.toUnsignedString(value.asSecs()) + " " + value.subsecNanos();
        }

        private static void show(Object value) {
            System.out.println(value);
        }

        public static void main(String[] args) {
            SystemTime epoch = SystemTime.UNIX_EPOCH;
            Duration tiny = new Duration(0, 1);
            SystemTime before = epoch.sub(tiny);
            show(epoch);
            show(epoch.add(new Duration(5, 250)));
            show(before);
            show(text(epoch.durationSince(before).unwrap()));
            show("-" + text(before.durationSince(epoch).unwrapErr().duration()));
            show(text(before.add(new Duration(1, 0)).durationSince(before).unwrap()));
            show(epoch.sub(new Duration(20_000_000_000L, 0)));
            SystemTime last = epoch.add(new Duration(Long.MAX_VALUE, 999_999_999));
            show(last);
            show(last.checkedAdd(tiny).isNone() ? "none" : "some");
            show(epoch.checkedAdd(new Duration(Long.MIN_VALUE, 0)).isNone() ? "none" : "some");
            SystemTime first = epoch.sub(new Duration(Long.MIN_VALUE, 0));
            show(first);
            show(first.checkedSub(tiny).isNone() ? "none" : "some");
            show(epoch.checkedSub(new Duration(Long.MIN_VALUE, 1)).isNone() ? "none" : "some");
            show(text(last.durationSince(first).unwrap()));
            // An Instant goes below zero, and one nanosecond later is later.
            Instant now = Instant.now();
            show(now.checkedSub(new Duration(1_000_000_000_000L, 0)).isSome());
            show(now.checkedDurationSince(now.add(tiny)).isNone());
            show(now.checkedAdd(new Duration(-1L, 0)).isNone() ? "none" : "some");
            show(now.add(tiny).sub(tiny).eq(now));
        }
    }
}
