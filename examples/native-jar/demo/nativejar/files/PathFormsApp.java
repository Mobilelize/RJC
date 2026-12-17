package demo.nativejar.files;

import dev.rjc.rust.primitive.slice.SliceMutU8;

public final class PathFormsApp {
    private PathFormsApp() {}

    public static void main(String[] arguments) {
        for (String text : new String[] {"", "a", "/usr/lib.so.1", "./a/../b/", "C:/x", "a//b/.hidden", ".."}) {
            byte[] out = new byte[24];
            PathForms.shown(text, "end", SliceMutU8.of(out));
            System.out.println(text + " " + PathForms.components(text) + " " + PathForms.names(text) + " " + PathForms.moves(text, "x.y") + " "
                    + new String(out, java.nio.charset.StandardCharsets.UTF_8).trim().replace('\\', '/'));
        }
        String separator = java.io.File.pathSeparator;
        System.out.println(PathForms.split("") + " " + PathForms.split("ab" + separator + separator + "abc") + " " + PathForms.environment());
    }
}
