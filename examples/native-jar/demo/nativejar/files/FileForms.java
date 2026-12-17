package demo.nativejar.files;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.std.fs.DirEntry;
import dev.rjc.rust.std.fs.File;
import dev.rjc.rust.std.fs.Fs;
import dev.rjc.rust.std.fs.OpenOptions;
import dev.rjc.rust.std.fs.ReadDir;
import dev.rjc.rust.std.io.BufReader;
import dev.rjc.rust.std.io.BufWriter;
import dev.rjc.rust.std.io.IoError;
import dev.rjc.rust.std.io.IoLines;
import dev.rjc.rust.std.io.SeekFrom;
import dev.rjc.rust.std.path.Path;

/** Rust's files in native code: every call goes to the system without Java. */
public final class FileForms {
    private FileForms() {}

    /** Writes numbers, one in a line, and gives the length of the file, or the code of the system, negative. */
    public static long write(String path, int count) {
        Result<File, IoError> created = File.create(path);
        if (created.isErr()) return -created.unwrapErr().rawOsError().unwrapOr(1);
        BufWriter<File> writer = new BufWriter<>(created.unwrap());
        RustString line = new RustString();
        for (int index = 0; index < count; index++) {
            line.clear();
            line.pushStr(index % 2 == 0 ? "even\n" : "odd\n");
            writer.writeAll(line.asBytes()).unwrap();
        }
        Mem.drop(writer);
        return Fs.metadata(path).unwrap().len();
    }

    public static long count(String path, String wanted) {
        Result<File, IoError> opened = File.open(path);
        if (opened.isErr()) return -opened.unwrapErr().rawOsError().unwrapOr(1);
        IoLines<BufReader<File>> lines = new BufReader<>(opened.unwrap()).lines();
        long found = 0;
        for (Option<Result<RustString, IoError>> line = lines.next(); line.isSome(); line = lines.next()) {
            RustString one = line.unwrap().unwrap();
            if (Str.eq(one.asStr(), wanted)) found++;
        }
        Mem.drop(lines);
        return found;
    }

    /** Writes in the middle of a file and reads it back. */
    public static int patch(String path, long at) {
        File file = new OpenOptions().read(true).write(true).open(path).unwrap();
        file.seek(SeekFrom.start(at)).unwrap();
        file.writeAll(Str.asBytes("XY")).unwrap();
        file.rewind().unwrap();
        VecU8 bytes = new VecU8();
        file.readToEnd(bytes).unwrap();
        Mem.drop(file);
        return bytes.asSlice().index(at) * 1000 + bytes.asSlice().index(at + 2);
    }

    /** Makes directories and files below a path, counts them and removes them. */
    public static long tree(String root) {
        Path base = new Path(root);
        Fs.createDirAll(base.join("a/b/c").asPath()).unwrap();
        Fs.write(base.join("a/one").asPath(), Str.asBytes("1")).unwrap();
        Fs.write(base.join("a/two").asPath(), Str.asBytes("22")).unwrap();
        Fs.rename(base.join("a/two").asPath(), base.join("a/b/two").asPath()).unwrap();
        long copied = Fs.copy(base.join("a/b/two").asPath(), base.join("a/three").asPath()).unwrap();
        ReadDir all = Fs.readDir(base.join("a").asPath()).unwrap();
        long files = 0, directories = 0;
        for (Option<Result<DirEntry, IoError>> next = all.next(); next.isSome(); next = all.next()) {
            DirEntry entry = next.unwrap().unwrap();
            if (entry.fileType().unwrap().isDir()) directories++;
            else files++;
        }
        Mem.drop(all);
        Fs.removeDirAll(base.join("a").asPath()).unwrap();
        return copied * 100 + files * 10 + directories + (base.join("a").asPath().exists() ? 1000 : 0);
    }

    public static boolean locks(String path) {
        File first = File.options().read(true).write(true).open(path).unwrap();
        File second = File.options().read(true).write(true).open(path).unwrap();
        first.lock().unwrap();
        boolean refused = second.tryLock().isErr();
        Mem.drop(first);
        boolean taken = second.tryLock().isOk();
        Mem.drop(second);
        return refused && taken;
    }
}
