package demo.nativejar.values;

/** Runs {@link Joins}. */
public final class JoinsApp {
    private JoinsApp() {}

    public static void main(String[] args) {
        System.out.println(escaped(Joins.parts((byte) -3, (short) 7, 'q', -40, Long.MIN_VALUE, true, "é😀")));
        System.out.println(escaped(Joins.parts(Byte.MAX_VALUE, Short.MIN_VALUE, '字', Integer.MIN_VALUE, Long.MAX_VALUE, false, "")));
        double[] doubles = {0.0, 1, 10, 100, 0.001, 0.00099999, 0.01, 0.1, 123456.789, 9999999, 9999999.999, 1e7, 1.0E10, 1e21, 1e22, 1e23, 2e23, 5e-324, 1e-323, 2e-323, 2.2250738585072014E-308,
            Double.MAX_VALUE, Double.MIN_NORMAL, Double.NaN, Double.POSITIVE_INFINITY, 1.0 / 3, Math.PI, 9007199254740993.0, 4.35, 2.0E-3, 8.41E21, 1048576, 1234567, 12345678, 1.1E-5};
        for (double x : doubles) System.out.println(shown(x) + " " + shown((float) x));
        for (float x : new float[] {Float.MIN_VALUE, 3e-45f, Float.MAX_VALUE, Float.MIN_NORMAL, 16777216f, 3.4e10f, 0.3f, 1.0E-3f, 9999999f, 1.0E7f, 1.17549435E-38f}) System.out.println(shown(x));
        // Powers of two, where the values below are nearer than those above, and values of all sizes.
        int hash = 0;
        for (int power = -1074; power < 1024; power++) hash = hash * 31 + shown(Math.scalb(1.0, power)).hashCode() + shown(Math.nextUp(Math.scalb(1.0, power))).hashCode();
        for (int power = -149; power < 128; power++) hash = hash * 31 + shown(Math.scalb(1.0f, power)).hashCode();
        java.util.Random random = new java.util.Random(42);
        for (int i = 0; i < 20000; i++) {
            hash = hash * 31 + shown(Double.longBitsToDouble(random.nextLong())).hashCode();
            hash = hash * 31 + shown(Float.intBitsToFloat(random.nextInt())).hashCode();
            hash = hash * 31 + shown(random.nextInt(2000000) / 1000.0).hashCode();
        }
        System.out.println(hash);
        for (char unit : new char[] {'a', 0, 'é', '字', 0xD7FF, 0xE000, 0xFFFF}) System.out.print(escaped(Joins.half(unit)) + " ");
        // Half of a surrogate pair: Java keeps it, no Rust text holds it, so native code panics.
        try {
            System.out.println(Joins.half((char) 0xD83D).length() == 3 ? "half" : "other");
        } catch (dev.rjc.rust.Panic half) {
            System.out.println("half");
        }
        for (int n = 0; n < 12; n++) {
            System.out.println(escaped(Joins.list(n) + " " + Joins.grown("", n) + " " + Joins.grown("start", n * 3) + " " + Joins.kept("ab", n) + " " + Joins.kept("", n)));
            System.out.println(escaped(Joins.chosen("text", n) + " " + Joins.helpers("é", n) + " " + Joins.measured("a", n) + " " + Joins.measured("b", n) + " " + Joins.collected("no", n)));
        }
        System.out.println(escaped(Joins.values(-5, 1L << 40, 'é', false, 2.5, 1e10f)));
        for (double value : new double[] {1.0, 1.5, 1e300}) {
            try {
                System.out.println(Joins.checked(value));
            } catch (IllegalArgumentException thrown) {
                System.out.println(thrown.getMessage());
            }
        }
        try (Tag tag = new Tag(3)) {
            System.out.println(tag.next(4) + " " + tag.twice() + " " + tag.next(-20));
        }
        System.out.println(Joins.lines(1000) + " " + Joins.growing(5000));
    }

    /**
     * Java 8 to 18 write some values with more digits than needed (JDK-4511638), native code never: there the text is only read back.
     */
    private static final boolean SHORTEST = !System.getProperty("java.version").matches("(1\\.|9|1[0-8]).*");

    private static String shown(double x) {
        String text = Joins.doubles(x);
        String[] both = text.split("\\|");
        return SHORTEST ? text : Double.compare(Double.parseDouble(both[0]), x) + "|" + Double.compare(Double.parseDouble(both[1]), -x);
    }

    private static String shown(float x) {
        String text = Joins.floats(x);
        String[] both = text.split("\\|");
        return SHORTEST ? text : Float.compare(Float.parseFloat(both[0]), x) + "|" + Double.compare(Double.parseDouble(both[1]), x);
    }

    private static String escaped(String text) {
        StringBuilder out = new StringBuilder();
        for (char unit : text.toCharArray()) out.append(unit >= ' ' && unit < 127 ? String.valueOf(unit) : "\\" + (int) unit);
        return out.toString();
    }
}
