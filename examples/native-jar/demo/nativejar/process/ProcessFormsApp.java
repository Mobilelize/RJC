package demo.nativejar.process;

import dev.rjc.rust.std.env.Env;
import dev.rjc.rust.std.fs.Fs;
import java.io.IOException;

/** Starts itself again as the child of the native methods. */
public final class ProcessFormsApp {
    private ProcessFormsApp() {}

    private static void child(String what) throws IOException {
        if (what.equals("copy")) {
            byte[] bytes = new byte[1000];
            for (int count = System.in.read(bytes); count > 0; count = System.in.read(bytes)) System.out.write(bytes, 0, count);
            System.out.flush();
            return;
        }
        System.out.print(what + what);
        System.err.print("!");
        System.out.flush();
        System.exit(what.length());
    }

    public static void main(String[] arguments) throws IOException {
        if (arguments.length == 1) {
            child(arguments[0]);
            return;
        }
        String java = System.getProperty("java.home") + "/bin/java", path = System.getProperty("java.class.path"), main = ProcessFormsApp.class.getName();
        String file = Env.tempDir().asPath().join("rjc-process-" + System.nanoTime()).toString();
        System.out.println(ProcessForms.run(java, path, main, "a \"b\" c\\"));
        System.out.println(ProcessForms.run("no-such-program", path, main, "") + " " + (ProcessForms.run("no/such/program", path, main, "") < 0));
        System.out.println(ProcessForms.talk(java, path, main) + " " + ProcessForms.stop(java, path, main));
        System.out.println(ProcessForms.file(java, path, main, file) + " " + ProcessForms.arguments("ab", "c"));
        System.out.println(ProcessForms.chain(java, path, main));
        Fs.removeFile(file).unwrap();
    }
}
