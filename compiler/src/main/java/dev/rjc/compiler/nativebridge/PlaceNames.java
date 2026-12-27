package dev.rjc.compiler.nativebridge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The names of files in a native library. Rust puts the place of every possible panic into the code, with the folders of the computer
 * that built it, so with the name of its user. RJC has rustc write Rust's own files as Rust's archives name them, {@code /rustc/<commit>/library/..}, and other files
 * without the folder. An error of rustc gets the whole name back.
 */
final class PlaceNames {
    private static final String OPTION = "--remap-path-prefix";
    private static final Pattern PLACE = Pattern.compile("(?m)^(\\s*(?:-->|:::) )(.+?)(:\\d+:\\d+)$");
    private static final Map<String, String> SYSROOTS = new ConcurrentHashMap<>();

    private PlaceNames() {}

    /** The arguments for Rust's own files. They are on the computer when the toolchain has the component rust-src. */
    static List<String> ofRust(String rustc, String rustcVersion, WindowsParts building) throws IOException, InterruptedException {
        String name = "=/rustc/" + RustToolchain.require(rustcVersion).commit();
        var arguments = new ArrayList<>(List.of(OPTION, sources(sysroot(rustc)) + name));
        int parts = building.arguments().indexOf("--sysroot");
        if (parts >= 0) arguments.addAll(List.of(OPTION, sources(building.arguments().get(parts + 1)) + name));
        return arguments;
    }

    /**
     * The arguments for the files in these folders. For rustc a later folder counts before an earlier one, so one inside another stands
     * after it; an error names a file in the first folder that has it, so the user's own stands before a copy.
     */
    static List<String> without(Path... folders) {
        var arguments = new ArrayList<String>();
        for (Path folder : folders) arguments.addAll(List.of(OPTION, folder + "="));
        return arguments;
    }

    /** What of an argument decides the result: not a folder whose name is left out of it. */
    static String key(String before, String argument) {
        return before.equals(OPTION) ? argument.substring(argument.lastIndexOf('=')) : argument;
    }

    /** What rustc said, with the folders of the files that are there. */
    static String whole(String said, List<String> arguments) {
        var folders = new ArrayList<Path>();
        for (int index = 1; index < arguments.size(); index++) {
            String argument = arguments.get(index);
            if (arguments.get(index - 1).equals(OPTION) && argument.endsWith("=")) folders.add(Path.of(argument.substring(0, argument.length() - 1)));
        }
        return PLACE.matcher(said).replaceAll(found -> {
            String name = found.group(2);
            try {
                for (Path folder : folders) {
                    if (!Files.isRegularFile(folder.resolve(name))) continue;
                    name = folder.resolve(name).toString();
                    break;
                }
            } catch (java.nio.file.InvalidPathException noFile) {
                // Something else that looks like a place.
            }
            return Matcher.quoteReplacement(found.group(1) + name + found.group(3));
        });
    }

    private static Path sources(String sysroot) {
        return Path.of(sysroot, "lib", "rustlib", "src", "rust");
    }

    private static String sysroot(String rustc) throws IOException, InterruptedException {
        String known = SYSROOTS.get(rustc);
        if (known != null) return known;
        var process = new ProcessBuilder(rustc, "--print", "sysroot").redirectErrorStream(true).start();
        process.getOutputStream().close();
        String said = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        if (process.waitFor() != 0) throw new IllegalStateException(said);
        SYSROOTS.put(rustc, said);
        return said;
    }
}
