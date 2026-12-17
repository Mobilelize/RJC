package demo.nativejar.files;

import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.std.env.Env;
import dev.rjc.rust.std.fs.Fs;
import dev.rjc.rust.std.path.PathBuf;

public final class FileFormsApp {
    private FileFormsApp() {}

    public static void main(String[] arguments) {
        PathBuf root = Env.tempDir().asPath().join("rjc-files-" + System.nanoTime());
        Fs.createDirAll(root.asPath()).unwrap();
        try {
            String file = root.asPath().join("numbers").toString(), none = root.asPath().join("no").asPath().join("file").toString();
            System.out.println(FileForms.write(file, 5001) + " " + FileForms.count(file, "odd") + " " + FileForms.count(file, "even"));
            System.out.println((FileForms.write(none, 1) < 0) + " " + (FileForms.count(none, "") < 0));
            System.out.println(FileForms.patch(file, 4) + " " + FileForms.tree(root.toString()) + " " + FileForms.locks(file));
            Fs.write(file, Str.asBytes("from Java")).unwrap();
            System.out.println(FileForms.count(file, "from Java") + " " + Fs.exists(none).unwrap());
        } finally {
            Fs.removeDirAll(root.asPath()).unwrap();
        }
        System.out.println(root.asPath().exists());
    }
}
