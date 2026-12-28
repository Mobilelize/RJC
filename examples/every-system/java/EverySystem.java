/** Uses the native JAR that another system may have built: .github/workflows/every-system.yml. Any difference ends it with an exception. */
public final class EverySystem {
    private EverySystem() {}

    private static void same(Object expected, Object found) {
        if (!expected.equals(found)) throw new AssertionError("expected " + expected + ", found " + found);
    }

    public static void main(String[] args) {
        same(333833500L, Loops.sumOfSquares(1000));
        same(5.0, Loops.diagonal(3, 4));
        same(6, Machine.words("one two three two one two"));
        same("gr\u00fc\u00dfe", Machine.echo("gr\u00fc\u00dfe"));
        same(true, Math.abs(Machine.wave(2) - (Math.sin(2) * 2 + Math.pow(2, 1.5))) < 1e-12);
        same(7, Machine.odd(7));
        try {
            Machine.odd(8);
            throw new AssertionError("no exception");
        } catch (RuntimeException panic) {
            same(true, panic.getMessage().contains("8 is even"));
        }
        System.out.println("The native code works on " + System.getProperty("os.name") + " " + System.getProperty("os.arch") + ", Java " + System.getProperty("java.version"));
    }
}
