package demo.nativejar.files;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.std.env.Env;
import dev.rjc.rust.std.env.SplitPaths;
import dev.rjc.rust.std.ffi.OsStr;
import dev.rjc.rust.std.ffi.OsString;
import dev.rjc.rust.std.path.Component;
import dev.rjc.rust.std.path.Components;
import dev.rjc.rust.std.path.Path;
import dev.rjc.rust.std.path.PathBuf;

/** Rust's paths in native code: taken apart, put together and compared. */
public final class PathForms {
    private PathForms() {}

    public static int components(String text) {
        Components all = new Path(text).components();
        int sum = 0;
        for (Option<Component> next = all.next(); next.isSome(); next = all.next()) {
            Component one = next.unwrap();
            sum = sum * 10 + (one.isRootDir() ? 2 : one.isCurDir() ? 3 : one.isParentDir() ? 4 : one.asOsStr().len() == 2 ? 5 : 1);
        }
        return sum;
    }

    public static boolean moves(String text, String next) {
        PathBuf path = PathBuf.from(text);
        path.push(next);
        boolean popped = path.pop();
        path.setExtension("txt");
        return popped && path.asPath().extension().isSome() && path.asPath().endsWith("x.txt") == (Str.len(next) == 0);
    }

    /** The length of the file's name, its stem and its extension. */
    public static long names(String text) {
        Path path = new Path(text);
        Option<OsStr> name = path.fileName(), stem = path.fileStem(), extension = path.extension();
        long sum = name.isSome() ? name.unwrap().len() : 100;
        sum = sum * 1000 + (stem.isSome() ? stem.unwrap().len() : 100);
        return sum * 1000 + (extension.isSome() ? extension.unwrap().len() : 100);
    }

    /** The path as bytes, so that Java can show it. */
    public static void shown(String base, String name, dev.rjc.rust.primitive.slice.SliceMutU8 out) {
        PathBuf path = new Path(base).join(name);
        dev.rjc.rust.primitive.slice.SliceU8 bytes = Str.asBytes(path.asPath().display());
        for (long index = 0; index < bytes.len() && index < out.len(); index++) out.set(index, bytes.index(index));
    }

    public static long split(String paths) {
        SplitPaths all = Env.splitPaths(paths);
        long sum = 0;
        for (Option<PathBuf> next = all.next(); next.isSome(); next = all.next()) sum = sum * 10 + next.unwrap().asPath().asOsStr().len();
        return sum;
    }

    public static boolean environment() {
        OsString path = Env.varOs("PATH").unwrap();
        RustString text = Env.var("PATH").unwrap();
        return path.asOsStr().len() == text.len() && Env.var("RJC_IS_NOT_SET").isErr() && Env.currentDir().unwrap().asPath().isAbsolute() && Env.tempDir().asPath().isDir();
    }
}
