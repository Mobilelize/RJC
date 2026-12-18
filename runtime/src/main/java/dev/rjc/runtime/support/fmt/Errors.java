package dev.rjc.runtime.support.fmt;

import dev.rjc.rust.alloc.collections.TryReserveError;
import dev.rjc.rust.alloc.ffi.NulError;
import dev.rjc.rust.alloc.string.FromUtf16Error;
import dev.rjc.rust.alloc.string.FromUtf8Error;
import dev.rjc.rust.core.char_.DecodeUtf16Error;
import dev.rjc.rust.core.ffi.FromBytesUntilNulError;
import dev.rjc.rust.core.ffi.FromBytesWithNulError;
import dev.rjc.rust.core.num.ParseIntError;
import dev.rjc.rust.core.str.Utf8Error;
import dev.rjc.rust.std.env.VarError;
import dev.rjc.rust.std.io.IoError;
import dev.rjc.rust.std.sync.TryLockError;
import dev.rjc.rust.std.sync.mpsc.TrySendError;
import dev.rjc.rust.std.time.SystemTimeError;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** The Debug texts of Rust's errors, whose toString is their Display. Not a Rust item. */
final class Errors {
    private Errors() {}

    /** The classes whose toString is Rust's Display. */
    static final Set<String> DISPLAY = set("AccessError", "BorrowError", "BorrowMutError", "LayoutError", "PoisonError", "RecvError", "RecvTimeoutError",
            "SendError", "TryRecvError", "AddrParseError", "ParseBoolError", "ParseCharError", "ParseFloatError", "ParseIntError", "StripPrefixError",
            "TryFromFloatSecsError", "TryFromIntError", "FileTryLockError", "FromBytesUntilNulError", "FromBytesWithNulError", "FromVecWithNulError",
            "IntoInnerError", "IntoStringError", "JoinPathsError", "NulError", "VarError", "WriterPanicked", "ExitStatus", "SystemTimeError",
            "TryReserveError", "FromUtf16Error", "FromUtf8Error", "DecodeUtf16Error", "Utf8Error", "Location", "ErrorKind", "IoError", "PanicHookInfo",
            "EscapeDefault", "EscapeUnicode", "EscapeDebug", "StrEscapeDebug", "StrEscapeDefault", "StrEscapeUnicode", "ToLowercase", "ToUppercase",
            "AsciiEscapeDefault", "EscapeAscii");
    /** The classes whose toString is neither Rust's Display nor its Debug. */
    static final Set<String> OPAQUE = set("TypeId", "PrefixComponent", "ThreadScope");

    static Set<String> set(String... names) {
        return new HashSet<>(Arrays.asList(names));
    }

    /** An error that is an interface with a class for each variant. */
    static boolean variant(Object value) {
        return value instanceof TryLockError || value instanceof TrySendError;
    }

    /** A text in quotes, with Rust's escapes. */
    static String quoted(String text) {
        return dev.rjc.runtime.support.process.Shown.debug(text);
    }

    /** Rust's Debug text of an error; null for another class, or one whose parts plain Java does not have. */
    static String debug(Object value, String name) {
        if (value instanceof TryReserveError error) return error.debug();
        if (value instanceof FromUtf16Error error) return error.debug();
        if (value instanceof FromUtf8Error error) return error.debug();
        if (value instanceof DecodeUtf16Error error) return error.debug();
        if (value instanceof Utf8Error error) return error.debug();
        if (value instanceof ParseIntError error) return "ParseIntError { kind: " + error.kind().name() + " }";
        if (value instanceof FromBytesWithNulError error) {
            return error.isNotNulTerminated() ? "NotNulTerminated" : "InteriorNul { position: " + Long.toUnsignedString(error.interiorNul().unwrap()) + " }";
        }
        if (value instanceof FromBytesUntilNulError) return "FromBytesUntilNulError(())";
        if (value instanceof NulError error) return "NulError(" + Long.toUnsignedString(error.nulPosition()) + ", " + error.intoVec() + ")";
        if (value instanceof SystemTimeError error) return "SystemTimeError(" + error.duration() + ")";
        if (value instanceof VarError error) return error.notUnicode().isNone() ? "NotPresent" : "NotUnicode(" + quoted(error.notUnicode().unwrap().toString()) + ")";
        if (value instanceof IoError error) return io(error);
        if (value instanceof TryLockError<?> error) return error.isWouldBlock() ? "WouldBlock" : "Poisoned(..)";
        if (value instanceof TrySendError<?>) return name + "(..)";
        String text = value.toString();
        return switch (name) {
            case "AccessError", "RecvError", "BorrowError", "BorrowMutError", "LayoutError", "ParseBoolError" -> name;
            case "PoisonError", "SendError" -> name + " { .. }";
            case "StripPrefixError", "TryFromIntError" -> name + "(())";
            case "ParseFloatError" -> name + " { kind: " + (text.contains("empty") ? "Empty" : "Invalid") + " }";
            case "ParseCharError" -> text.contains("empty") ? name + " { kind: EmptyString }" : name + " { kind: TooManyChars }";
            case "TryFromFloatSecsError" -> name + " { kind: " + (text.contains("negative") ? "Negative" : "OverflowOrNan") + " }";
            case "AddrParseError" -> name + "(" + (text.contains("IPv4 socket") ? "SocketV4" : text.contains("IPv6 socket") ? "SocketV6" : text.contains("socket") ? "Socket"
                    : text.contains("IPv4") ? "Ipv4" : text.contains("IPv6") ? "Ipv6" : "Ip") + ")";
            default -> null;
        };
    }

    private static String io(IoError error) {
        if (error.rawOsError().isSome()) {
            String text = error.toString();
            return "Os { code: " + error.rawOsError().unwrap() + ", kind: " + error.kind().name() + ", message: " + quoted(text.substring(0, text.lastIndexOf(" (os error "))) + " }";
        }
        if (error.getRef().isSome()) return "Custom { kind: " + error.kind().name() + ", error: " + Shown.text(error.getRef().unwrap()) + " }";
        return error.toString().equals(error.kind().toString()) ? "Kind(" + error.kind().name() + ")"
                : "Error { kind: " + error.kind().name() + ", message: " + quoted(error.toString()) + " }";
    }
}
