package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.bridge.NativeTarget;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Windows target without Microsoft's linker: its mathematics gives the bits of the usual target, and its JAR has the notice. */
class WindowsPartsTest {
    private static final Path PARTS = Path.of(System.getProperty("rjc.projectRoot"), "build", "windows-parts");

    @TempDir Path directory;

    /** One hash per function over many arguments, large ones too: another C library had a wrong sin and cos there. */
    private static final String VALUES = """
            pub fn hashes() -> String {
                let functions: [(&str, fn(f64, f64) -> f64); 24] = [
                    ("sin", |x, _| x.sin()), ("cos", |x, _| x.cos()), ("both", |x, _| x.sin() + 3.0 * x.cos()), ("tan", |x, _| x.tan()),
                    ("asin", |x, _| x.asin()), ("acos", |x, _| x.acos()), ("atan", |x, _| x.atan()), ("atan2", f64::atan2),
                    ("sinh", |x, _| x.sinh()), ("cosh", |x, _| x.cosh()), ("tanh", |x, _| x.tanh()), ("exp", |x, _| x.exp()),
                    ("exp_m1", |x, _| x.exp_m1()), ("ln", |x, _| x.ln()), ("ln_1p", |x, _| x.ln_1p()), ("log10", |x, _| x.log10()),
                    ("cbrt", |x, _| x.cbrt()), ("hypot", f64::hypot), ("powf", |x, y| x.abs().powf(y)), ("fma", |x, y| x.mul_add(y, 0.1)),
                    ("rem", |x, y| x % y), ("sinf", |x, _| (x as f32).sin() as f64), ("cosf", |x, _| (x as f32).cos() as f64),
                    ("powff", |x, y| (x as f32).abs().powf(y as f32) as f64)];
                let mut hashes = [0_u64; 24];
                let mut bits = 1_u64;
                for i in 0..50_000 {
                    bits ^= bits << 13;
                    bits ^= bits >> 7;
                    bits ^= bits << 17;
                    let part = (bits >> 11) as f64;
                    let x = [f64::from_bits(bits), part / 9e15, (part / 9e15 - 0.5) * 1400.0, part * 1e3][i % 4];
                    let y = (bits >> 50) as f64 * 0.25 - 100.0;
                    for (hash, (_, function)) in hashes.iter_mut().zip(&functions) {
                        let value = function(std::hint::black_box(x), std::hint::black_box(y));
                        *hash = hash.rotate_left(5) ^ if value.is_nan() { 7 } else { value.to_bits() };
                        *hash = hash.wrapping_mul(0x9e37_79b9_7f4a_7c15);
                    }
                }
                hashes.iter().zip(&functions).map(|(hash, (name, _))| format!("{name} {hash:x}\\n")).collect()
            }
            pub fn odd(x: i32) -> i32 { if x % 2 == 1 { x } else { panic!("{x} is even") } }
            """;

    private String run(String program, String... options) throws Exception {
        var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), "dev.rjc.compiler.Rjc", "run"));
        if (!System.getProperty("rjc.rustc", "").isEmpty()) command.addAll(List.of("--rustc", System.getProperty("rjc.rustc")));
        command.addAll(List.of(options));
        command.addAll(List.of(program, "values.rs"));
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        process.getOutputStream().close();
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), text);
        return text.replace("\r\n", "\n");
    }

    @Test
    void itsMathematicsGivesTheBitsOfTheUsualTarget() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        if (!Files.isDirectory(PARTS)) {
            System.out.println("NOT RUN: the comparison of the two Windows targets, as " + PARTS + " is not there");
            return;
        }
        Files.writeString(directory.resolve("values.rs"), VALUES);
        Files.writeString(directory.resolve("App.java"), """
                public final class App {
                    public static void main(String[] args) throws Exception {
                        System.out.print(Values.hashes());
                        try { Values.odd(4); } catch (RuntimeException panic) { System.out.println(panic); }
                        System.out.println("notice " + (App.class.getResource("/META-INF/licenses/MinGW-w64-runtime.txt") != null));
                    }
                }
                """);
        String usual = run("App.java");
        assertEquals(26, usual.lines().count(), usual);
        assertTrue(usual.endsWith("dev.rjc.rust.Panic: 4 is even\nnotice false\n"), usual);
        assertEquals(usual.replace("notice false", "notice true"), run("App.java", "--windows-parts", PARTS.toString()));
    }

    @Test
    void otherTargetsAreRusts() {
        for (NativeTarget target : NativeTarget.values()) {
            if (target.triple().contains("-windows-") && !System.getProperty(WindowsParts.PROPERTY, "").isEmpty()) continue;
            assertEquals(new WindowsParts(target.triple(), List.of(), false), WindowsParts.of(target, "", ""));
        }
    }
}
