package demo.bench;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.StringTokenizer;
import java.util.function.LongSupplier;

/** Times TextKernels ({@code rjc}) or the same work on Java's String ({@code java}): kernel, letters, ns per letter, result. */
public final class TextKernelsApp {
    private TextKernelsApp() {}

    /** Only the kernels whose name contains this: the second argument. */
    private static String only = "";

    /** The median round after the warm-up; a round of a small text makes many calls. */
    private static void time(String name, int count, LongSupplier work) {
        if (!name.contains(only)) return;
        int calls = Math.max(1, 200_000 / count);
        long result = 0;
        long warm = System.nanoTime() + 200_000_000L;
        for (int round = 0; round < 3 || System.nanoTime() < warm; round++) {
            for (int call = 0; call < calls; call++) result = work.getAsLong();
        }
        ArrayList<Double> rounds = new ArrayList<>();
        long until = System.nanoTime() + 100_000_000L;
        while (rounds.size() < 5 || System.nanoTime() < until) {
            long start = System.nanoTime();
            for (int call = 0; call < calls; call++) result = work.getAsLong();
            rounds.add((System.nanoTime() - start) / ((double) calls * count));
        }
        Collections.sort(rounds);
        System.out.println(name + " " + count + " " + String.format(Locale.ROOT, "%.3f", rounds.get(rounds.size() / 2)) + " " + result);
    }

    private static final String[] WORDS = {"the", "quick", "brown", "fox", "jumps", "over", "a", "lazy", "dog", "again"};

    private static String prose(int count) {
        StringBuilder text = new StringBuilder();
        for (int index = 0, next = 1; text.length() < count; index++) {
            next = next * 1103515245 + 12345;
            text.append(WORDS[(next >>> 16) % WORDS.length]).append(' ');
        }
        return text.substring(0, count);
    }

    private static String digits(int count) {
        StringBuilder text = new StringBuilder();
        int next = 1;
        while (text.length() < count) {
            next = next * 1103515245 + 12345;
            text.append((next >>> 8) % 100_000).append(',');
        }
        return text.append('7').toString();
    }

    private static long sum(String text) {
        return text.length() * 31L + text.charAt(text.length() / 2);
    }

    private static long javaNumbers(String text) {
        long total = 0;
        int from = 0;
        for (int at = text.indexOf(','); at >= 0; at = text.indexOf(',', from)) {
            total += Integer.parseInt(text.substring(from, at));
            from = at + 1;
        }
        return total + Integer.parseInt(text.substring(from));
    }

    private static String javaBuilt(int count) {
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < count / 8; index++) text.append("item ").append((char) ('a' + index % 26)).append(", ");
        return text.toString();
    }

    private static long javaFormat(int count) {
        long total = 0;
        for (int index = 0; index < count / 24; index++) {
            total += String.format(Locale.ROOT, "row %6d: %.2f [%d]", index, index * 0.37, index % 7).length();
        }
        return total;
    }

    public static void main(String[] args) {
        boolean rjc = args[0].equals("rjc");
        if (args.length > 1) only = args[1];
        for (int count : new int[] {30, 1_000, 100_000}) {
            String text = prose(count);
            String numbers = digits(count);
            String piece = "cat again";
            if (rjc) {
                time("handed", count, () -> TextKernels.handed(text));
                time("letters", count, () -> TextKernels.letters(text));
                time("find", count, () -> TextKernels.find(text, piece));
                time("words", count, () -> TextKernels.words(text));
                time("numbers", count, () -> TextKernels.numbers(numbers));
                time("upper", count, () -> sum(TextKernels.upper(text)));
                time("replace", count, () -> sum(TextKernels.replace(text, "fox", "wolf")));
                time("built", count, () -> sum(TextKernels.built(count)));
                time("format", count, () -> TextKernels.format(count));
            } else {
                time("handed", count, () -> text.length());
                time("letters", count, () -> text.codePointCount(0, text.length()));
                time("find", count, () -> text.indexOf(piece));
                time("words", count, () -> new StringTokenizer(text).countTokens());
                time("numbers", count, () -> javaNumbers(numbers));
                time("upper", count, () -> sum(text.toUpperCase(Locale.ROOT)));
                time("replace", count, () -> sum(text.replace("fox", "wolf")));
                time("built", count, () -> sum(javaBuilt(count)));
                time("format", count, () -> javaFormat(count));
            }
        }
    }
}
