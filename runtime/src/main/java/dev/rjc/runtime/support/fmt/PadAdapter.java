package dev.rjc.runtime.support.fmt;

import dev.rjc.rust.core.fmt.FmtError;
import dev.rjc.rust.core.fmt.FmtWrite;
import dev.rjc.rust.core.fmt.Formatter;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Tuple0;

/** Rust's private {@code PadAdapter} (core/src/fmt/builders.rs): four spaces before each line of a pretty Debug text. */
public final class PadAdapter implements FmtWrite {
    private final FmtWrite buf;
    private boolean onNewline = true;

    private PadAdapter(FmtWrite buf) {
        this.buf = buf;
    }

    /** A formatter with the same options that writes into {@code fmt}, indented. */
    public static Formatter wrap(Formatter fmt) {
        return new Formatter(new PadAdapter(fmt), fmt.options());
    }

    @Override public Result<Tuple0, FmtError> writeStr(String s) {
        for (int from = 0; from < s.length(); ) {
            int line = s.indexOf('\n', from);
            int to = line < 0 ? s.length() : line + 1;
            if (onNewline) {
                var indented = buf.writeStr("    ");
                if (indented.isErr()) return indented;
            }
            onNewline = line >= 0;
            var written = buf.writeStr(s.substring(from, to));
            if (written.isErr()) return written;
            from = to;
        }
        return Result.ok(Tuple0.UNIT);
    }
}
