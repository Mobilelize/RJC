package dev.rjc.runtime.support.process;

import dev.rjc.rust.Panic;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.slice.SliceMutU8;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;
import java.util.function.Function;

/** A thread that carries the bytes between a child and a file or another child, until one of them ends. Not a Rust item. */
final class Relay extends Thread {
    private final Function<SliceMutU8, Result<Long, IoError>> from;
    private final Function<SliceU8, Result<Long, IoError>> to;
    private final Runnable end;
    private volatile long moved;

    Relay(Function<SliceMutU8, Result<Long, IoError>> from, Function<SliceU8, Result<Long, IoError>> to, Runnable end) {
        super("rjc-child-stream");
        this.from = from;
        this.to = to;
        this.end = end;
        setDaemon(true);
    }

    private static boolean again(Result<Long, IoError> result) {
        return result.isErr() && result.err().unwrap().kind() == ErrorKind.Interrupted;
    }

    @Override public void run() {
        byte[] bytes = new byte[1 << 15];
        try {
            while (true) {
                Result<Long, IoError> read = from.apply(SliceMutU8.of(bytes));
                if (again(read)) continue;
                if (read.isErr() || read.unwrap() == 0) return;
                int count = (int) (long) read.unwrap();
                for (int done = 0; done < count; ) {
                    Result<Long, IoError> written = to.apply(new SliceU8(bytes, done, count - done));
                    if (again(written)) continue;
                    if (written.isErr() || written.unwrap() == 0) return;
                    done += (int) (long) written.unwrap();
                }
                moved += count;
            }
        } catch (Panic dropped) {
            // The other end is gone.
        } finally {
            end.run();
        }
    }

    /** Waits until everything that the child wrote has arrived; not for a process that the child has left behind with its stream. */
    void finish() throws InterruptedException {
        for (long seen = -1; isAlive() && seen != moved; ) {
            seen = moved;
            join(200);
        }
    }
}
