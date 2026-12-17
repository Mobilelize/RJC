package dev.rjc.runtime.support;

import dev.rjc.runtime.bridge.NativeCleaner;
import dev.rjc.rust.Panic;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.primitive.slice.SliceMutU8;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;
import dev.rjc.rust.std.io.SeekFrom;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An open file, which every clone of a {@code File} shares, its position and its lock too. Java gives no handle of the system:
 * what a channel cannot do, as the metadata and the times, is done by the path that the file was opened with. Not a Rust item.
 */
public final class OpenFile {
    private static final int PIECE = 1 << 20;        // the channel keeps a buffer outside the heap as large as a transfer

    private final Path path;
    private final FileChannel channel;
    private final boolean readable, writable, append;
    private long ended;                              // the position of a file that is only appended to
    private int files = 1;
    private final NativeCleaner.Registration cleaner;

    OpenFile(Path path, FileChannel channel, boolean readable, boolean writable, boolean append) {
        this.path = path;
        this.channel = channel;
        this.readable = readable;
        this.writable = writable;
        this.append = append;
        cleaner = NativeCleaner.register(this, () -> closed(channel));      // also for a file that is forgotten
    }

    /** What may fail with an exception of Java. */
    private interface Action<T> {
        T run() throws IOException;
    }

    private synchronized <T> Result<T, IoError> attempt(Action<T> action) {
        if (files == 0) throw new Panic("this File was dropped");
        try {
            return Result.ok(action.run());
        } catch (IOException thrown) {
            return Result.err(DiskErrors.of(thrown, path));
        }
    }

    private static void needs(boolean allowed, int code) throws IOException {
        if (!allowed) throw new DiskErrors.Refused(code);
    }

    /** Windows changes a file only through one that was opened for it. */
    private void writes() throws IOException {
        if (DiskErrors.WINDOWS) needs(writable || append, 5);
    }

    /** One more {@code File}. */
    public synchronized OpenFile shared() {
        if (files == 0) throw new Panic("this File was dropped");
        files++;
        return this;
    }

    /** One {@code File} fewer; the last closes the file and ends its lock. */
    public synchronized void close() {
        if (files == 0 || --files > 0) return;
        Locks.release(this);
        cleaner.clean();
    }

    private static void closed(FileChannel channel) {
        try {
            channel.close();
        } catch (IOException lost) {
            // As in Rust, which has nobody to tell when a File is dropped.
        }
    }

    /** {@code Read::read}. */
    public Result<Long, IoError> read(SliceMutU8 to) {
        return attempt(() -> {
            needs(readable, DiskErrors.NOT_OPEN_SO);
            int done = 0;
            while (done < to.length) {
                int wanted = Math.min(to.length - done, PIECE), count = channel.read(ByteBuffer.wrap(to.data, to.offset + done, wanted));
                if (count > 0) done += count;
                if (count < wanted) break;
            }
            return (long) done;
        });
    }

    /** {@code Write::write}. */
    public Result<Long, IoError> write(SliceU8 from) {
        return attempt(() -> {
            needs(writable || append, DiskErrors.NOT_OPEN_SO);
            if (append && readable) channel.position(channel.size());
            for (int done = 0; done < from.length; ) done += channel.write(ByteBuffer.wrap(from.data, from.offset + done, Math.min(from.length - done, PIECE)));
            if (onlyAppends()) ended = channel.size();
            return (long) from.length;
        });
    }

    /** Java's channel that appends says that it is at the end, always; the position of the system moves with the writes. */
    private boolean onlyAppends() {
        return append && !readable;
    }

    private long position() throws IOException {
        return onlyAppends() ? ended : channel.position();
    }

    /** {@code Seek::seek}. */
    public Result<Long, IoError> seek(SeekFrom to) {
        return attempt(() -> {
            long base = to.isStart() ? 0 : to.isEnd() ? channel.size() : position(), next = base + to.offset();
            needs(next >= 0, DiskErrors.WINDOWS ? 131 : 22);
            if (onlyAppends()) ended = next;
            else channel.position(next);
            return next;
        });
    }

    /** How many bytes are after the position, or -1. */
    public long rest() {
        Result<Long, IoError> rest = attempt(() -> Math.max(channel.size() - position(), 0));
        return rest.isOk() ? rest.unwrap() : -1;
    }

    /** {@code File::set_len}. */
    public Result<Tuple0, IoError> length(long size) {
        return attempt(() -> {
            needs(DiskErrors.WINDOWS ? writable && !append : writable || append, DiskErrors.WINDOWS ? 5 : 22);
            needs(size >= 0, DiskErrors.WINDOWS ? 87 : 22);
            if (onlyAppends()) {
                try (FileChannel other = FileChannel.open(path, StandardOpenOption.WRITE)) {
                    resize(other, size);
                }
            } else {
                long position = channel.position();
                resize(channel, size);
                channel.position(position);
            }
            return Tuple0.UNIT;
        });
    }

    private static void resize(FileChannel channel, long size) throws IOException {
        if (size <= channel.size()) channel.truncate(size);
        else channel.write(ByteBuffer.allocate(1), size - 1);
    }

    /** {@code File::sync_all}, {@code File::sync_data}. */
    public Result<Tuple0, IoError> sync(boolean metadata) {
        return attempt(() -> {
            writes();
            channel.force(metadata);
            return Tuple0.UNIT;
        });
    }

    /** {@code File::metadata}, by the path. */
    public Result<Disk.Attributes, IoError> attributes() {
        return attempt(() -> Disk.read(path, true));
    }

    /** {@code File::set_permissions}, by the path. */
    public Result<Tuple0, IoError> permissions(int mode) {
        return attempt(() -> {
            writes();
            Disk.mode(path, mode);
            return Tuple0.UNIT;
        });
    }

    /** {@code File::set_times}, by the path; null leaves a time as it is. */
    public Result<Tuple0, IoError> times(FileTime modified, FileTime accessed) {
        return attempt(() -> {
            writes();
            Files.getFileAttributeView(path, BasicFileAttributeView.class).setTimes(modified, accessed, null);
            return Tuple0.UNIT;
        });
    }

    /** {@code File::lock} and its relatives: false is a lock of another file or process, where the caller does not wait. */
    public Result<Boolean, IoError> lock(boolean shared, boolean wait) {
        while (true) {
            Result<Boolean, IoError> taken = attempt(() -> Locks.take(this, shared));
            if (taken.isErr() || taken.unwrap() || !wait) return taken;
            try {
                Thread.sleep(1);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("the thread was interrupted while it waited for the lock of a file", interrupted);
            }
        }
    }

    /** {@code File::unlock}; that there is no lock is an error of Windows alone. */
    public Result<Tuple0, IoError> unlock() {
        return attempt(() -> {
            needs(Locks.release(this) || !DiskErrors.WINDOWS, 158);
            return Tuple0.UNIT;
        });
    }

    /**
     * The locks of this program. Java refuses a second lock of a file that the program has locked already, shared or not; here the
     * files of the program agree among themselves, and one of them holds the lock of the system against the other programs.
     */
    private static final class Locks {
        private static final Map<Object, Locks> HELD = new HashMap<>();

        private final Map<OpenFile, Boolean> holders = new LinkedHashMap<>();   // -> shared
        private FileLock system;

        static boolean take(OpenFile file, boolean shared) throws IOException {
            synchronized (HELD) {
                Object key = Disk.key(file.path);
                Locks held = HELD.computeIfAbsent(key, ignored -> new Locks());
                for (Map.Entry<OpenFile, Boolean> holder : held.holders.entrySet()) if (holder.getKey() != file && !(shared && holder.getValue())) return false;
                try {
                    if (held.holders.containsKey(file)) held.give(file);
                    if (held.system == null && (!shared || file.readable)) {
                        // Java wants a file that is open for writing for a lock of one alone.
                        if (!shared && !file.writable && !file.append) throw new DiskErrors.Refused(ErrorKind.Unsupported, "Java locks a file for one alone only if it is open for writing");
                        held.system = file.channel.tryLock(0, Long.MAX_VALUE, shared);
                        if (held.system == null) return false;
                    }
                    held.holders.put(file, shared);
                    return true;
                } catch (OverlappingFileLockException other) {
                    return false;
                } finally {
                    if (held.holders.isEmpty()) HELD.remove(key);
                }
            }
        }

        /** Whether the file had a lock. */
        static boolean release(OpenFile file) {
            synchronized (HELD) {
                boolean[] found = {false};
                HELD.values().removeIf(held -> {
                    if (held.holders.containsKey(file)) {
                        held.give(file);
                        found[0] = true;
                    }
                    return held.holders.isEmpty();
                });
                return found[0];
            }
        }

        private void give(OpenFile file) {
            holders.remove(file);
            if (system == null || system.channel() != file.channel) return;
            try {
                system.release();
                system = null;
                for (OpenFile next : holders.keySet()) if (next.readable && system == null) system = next.channel.tryLock(0, Long.MAX_VALUE, true);
            } catch (IOException | OverlappingFileLockException lost) {
                system = null;
            }
        }
    }
}
