package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.rust.std.process.Command;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** Every argument comes to a child as it was given, whatever Java does to the command line. */
class ChildArgumentsTest {
    /** The child: prints the units of its arguments. */
    static final class Echo {
        public static void main(String[] arguments) {
            StringBuilder out = new StringBuilder();
            for (String argument : arguments) out.append(shown(argument)).append('\n');
            System.out.print(out);
        }
    }

    private static String shown(String text) {
        StringBuilder out = new StringBuilder("[");
        for (char unit : text.toCharArray()) out.append((int) unit).append(' ');
        return out.append(']').toString();
    }

    @Test void argumentsStayAsTheyAre() {
        String[] given = {"plain", "", " ", "a b", "a\tb", "\"", "a\"b", "\"a\"", "\"a b\"", "a b\"", "\\", "a\\", "a b\\", "a b\\\\", "\\ \\", " \\\"", "a\\\"b", "a b\\\"c\\", "\"\"", "\" \"", "a b", "a\nb", "%PATH%", "a&b|c>d^e",
            "'"};
        Command command = new Command(System.getProperty("java.home") + "/bin/java").arg("-cp").arg(System.getProperty("java.class.path")).arg(Echo.class.getName());
        StringBuilder wanted = new StringBuilder();
        for (String argument : given) {
            command.arg(argument);
            wanted.append(shown(argument)).append('\n');
        }
        dev.rjc.rust.std.process.Output output = command.output().unwrap();
        dev.rjc.rust.primitive.slice.SliceU8 out = output.stdout();
        assertEquals(wanted.toString(), new String(out.data, out.offset, out.length, StandardCharsets.UTF_8).replace("\r", ""), output.toString());
        assertTrue(output.status().success());
    }
}
