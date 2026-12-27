package dev.rjc.runtime.support.net;

import dev.rjc.runtime.support.PathParts;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;
import java.io.IOException;
import java.net.BindException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.PortUnreachableException;
import java.net.UnknownHostException;
import java.nio.channels.ClosedChannelException;

/**
 * The code of the system behind Java's exceptions of the network, as {@code DiskErrors} finds it for files: by the text, which
 * comes from the system or from Java, then by the class. Not a Rust item.
 */
final class NetErrors {
    static final boolean WINDOWS = PathParts.WINDOWS, MAC = System.getProperty("os.name", "").startsWith("Mac"), LINUX = !WINDOWS && !MAC;
    static final int WOULD_BLOCK = code(10035, 11, 35), TIMED_OUT = code(10060, 11, 35), SHUT = code(10058, 32, 32), NOT_CONNECTED = code(10057, 107, 57),
            NO_DESTINATION = code(10057, 89, 39), INVALID = code(10022, 22, 22), NOT_AVAILABLE = code(10049, 99, 49), TOO_LONG = code(10040, 90, 40),
            UNREACHABLE_PORT = code(10054, 111, 61), WRONG_OPTION = code(10042, 92, 22);
    private static final Object[] TEXTS = {"refused", code(10061, 111, 61), "reset", code(10054, 104, 54), "forcibly closed", code(10054, 104, 54), "aborted", code(10053, 103, 53),
            "already in use", code(10048, 98, 48), "Only one usage of each socket address", code(10048, 98, 48), "assign requested address", code(10049, 99, 49),
            "not valid in its context", code(10049, 99, 49), "Permission denied", code(10013, 13, 13), "forbidden by its access", code(10013, 13, 13),
            "etwork is unreachable", code(10051, 101, 51), "unreachable network", code(10051, 101, 51), "No route to host", code(10065, 113, 65), "unreachable host", code(10065, 113, 65),
            "timed out", code(10060, 110, 60), "did not properly respond", code(10060, 110, 60), "Broken pipe", code(10058, 32, 32), "larger than the", code(10040, 90, 40),
            "essage too long", code(10040, 90, 40), "nvalid argument", code(10022, 22, 22), "buffer space", code(10055, 105, 55), "Too many open files", code(10024, 24, 24)};

    private NetErrors() {}

    static int code(int windows, int linux, int mac) {
        return WINDOWS ? windows : MAC ? mac : linux;
    }

    /** An error that this library has made already, on its way through code that throws. */
    static final class Refused extends IOException {
        private static final long serialVersionUID = 1L;
        final transient IoError error;

        Refused(IoError error) {
            super(error.toString());
            this.error = error;
        }

        Refused(int code) {
            this(IoError.fromRawOsError(code));
        }

        Refused(ErrorKind kind, String message) {
            this(IoError.simple(kind, message));
        }
    }

    static IoError of(IOException thrown) {
        if (thrown instanceof Refused) return ((Refused) thrown).error;
        if (thrown instanceof UnknownHostException) {
            return WINDOWS ? IoError.fromRawOsError(11001) : IoError.simple(ErrorKind.Uncategorized, "failed to lookup address information: "
                    + (MAC ? "nodename nor servname provided, or not known" : "Name or service not known"));
        }
        if (thrown instanceof PortUnreachableException) return IoError.fromRawOsError(UNREACHABLE_PORT);
        if (thrown instanceof ClosedChannelException) return IoError.fromRawOsError(SHUT);
        String text = thrown.getMessage();
        for (int index = 0; text != null && index < TEXTS.length; index += 2) if (text.contains((String) TEXTS[index])) return IoError.fromRawOsError((Integer) TEXTS[index + 1]);
        if (thrown instanceof NoRouteToHostException) return IoError.fromRawOsError(code(10065, 113, 65));
        if (thrown instanceof ConnectException) return IoError.fromRawOsError(code(10061, 111, 61));
        if (thrown instanceof BindException) return IoError.fromRawOsError(code(10048, 98, 48));
        return IoError.other(text == null ? thrown.toString() : text);
    }
}
