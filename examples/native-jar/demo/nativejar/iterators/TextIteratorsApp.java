package demo.nativejar.iterators;

/** Prints the same lines from plain Java and from native code. */
public final class TextIteratorsApp {
    private TextIteratorsApp() {}

    public static void main(String[] arguments) {
        for (int c : new int[] {'a', 'Z', '"', '\n', 0xDF, 0x130, 0x3A3, 0xFB03, 0x301, 0x1F600}) System.out.println(TextIterators.letters(c));
        for (int first : new int[] {'x', '\'', 0xC3, 0xFF}) System.out.println(TextIterators.bytes(first, 0xA9));
        System.out.println(TextIterators.units('a', 0xD83D, 0xDE00));
        System.out.println(TextIterators.units(0xD83D, 'a', 0xDE00));
        for (int count = 0; count < 5; count++) System.out.println(TextIterators.flattened(count));
        for (double seconds : new double[] {2.7, 0.5e-9, -1, Double.NaN, 1e30}) System.out.println(TextIterators.nanos(seconds));
        try {
            System.out.println(TextIterators.letters(0xD800));
        } catch (RuntimeException refused) {
            System.out.println("refused " + refused.getClass().getSimpleName());
        }
    }
}
