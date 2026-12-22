package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeTarget;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The optimization report of native examples ({@code gradlew :compiler:rjcRemarks -PrjcExamples=Sparks}, or
 * {@code python tools/rjc_dev.py remarks Sparks}): each is packaged for the host with a report, and the report printed.
 */
public final class RemarksReport {
    private RemarksReport() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            System.err.println("Usage: RemarksReport <example name, or names separated by commas> <build directory>");
            System.exit(2);
        }
        Path examples = Path.of(System.getProperty("rjc.projectRoot", "."), "examples", "native-jar", "demo", "nativejar");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        var wanted = List.of(args[0].split(","));
        var chosen = NativeExecutionTest.examples().filter(example -> wanted.stream().anyMatch(name ->
                Path.of(example.source()).getFileName().toString().equals(name.strip() + ".java"))).toList();
        if (chosen.size() != wanted.size()) {
            System.err.println("unknown example among " + wanted + ": the names are those of NativeExecutionTest.examples(), such as Sparks");
            System.exit(2);
        }
        for (var example : chosen) {
            Path report = Files.createDirectories(Path.of(args[1])).resolve(Path.of(example.source()).getFileName().toString().replace(".java", "-remarks.txt"));
            NativeJarPackager.build(examples.resolve(example.source()), Path.of(args[1]).resolve("packaged"), System.getProperty("rjc.rustc", ""),
                    List.of(host), example.main(), false, example.helpers().stream().map(examples::resolve).toList(),
                    example.application().stream().map(examples::resolve).toList(), NativeJarPackager.FFM, 22, ScopeConfig.standard(), report);
            System.out.println("== " + example.source());
            System.out.print(Files.readString(report));
        }
    }
}
