package dev.rjc.compiler.nativebridge;

import java.util.ArrayList;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The format text of String.format, a constant of the program, read by the compiler: every place becomes the call of a function
 * of rust/java_format.rs. java.util.Formatter itself judges whether the text fits the values.
 */
final class JavaFormat {
    private JavaFormat() {}

    /** A text as it is (value -1), or the value that a place shows. */
    record Piece(String text, int value, char conversion, int flags, int width, int precision) {
        /** Whether the place shows the value as + does. */
        boolean bare() { return flags == 0 && width < 0 && precision < 0; }
    }

    private static final Pattern PLACE = Pattern.compile("%(\\d+\\$)?([-#+ 0,(<]*)(\\d+)?(\\.\\d+)?([a-zA-Z%])");
    /** The order of the flags in rust/java_format.rs. */
    private static final String FLAGS = "-+ 0,(#";
    private static final int UPPER = 128;

    /** samples: a value of the type of each argument. */
    static List<Piece> read(String format, List<Object> samples) {
        try {
            String.format(Locale.ROOT, format, samples.toArray());
        } catch (IllegalFormatException wrong) {
            throw new IllegalArgumentException("the format text does not fit its values: " + wrong.getMessage());
        }
        var pieces = new ArrayList<Piece>();
        var place = PLACE.matcher(format);
        int done = 0, next = 0, last = -1;
        while (place.find()) {
            if (place.start() > done) pieces.add(text(format.substring(done, place.start())));
            done = place.end();
            char conversion = place.group(5).charAt(0);
            int width = place.group(3) == null ? -1 : Integer.parseInt(place.group(3)), precision = place.group(4) == null ? -1 : Integer.parseInt(place.group(4).substring(1));
            if (conversion == '%' || conversion == 'n') {
                if (width >= 0) throw new IllegalArgumentException("native code writes " + place.group() + " without a width");
                pieces.add(conversion == '%' ? text("%") : new Piece(null, -1, 'n', 0, -1, -1));
                continue;
            }
            if ("dxXofeEsScCbB".indexOf(conversion) < 0) throw new IllegalArgumentException("native code has no form for " + place.group() + " in a format text");
            int flags = Character.isUpperCase(conversion) ? UPPER : 0;
            for (char flag : place.group(2).toCharArray()) if (flag != '<') flags |= 1 << FLAGS.indexOf(flag);
            last = place.group(1) != null ? Integer.parseInt(place.group(1).replace("$", "")) - 1 : place.group(2).indexOf('<') >= 0 ? last : next++;
            pieces.add(new Piece(null, last, Character.toLowerCase(conversion), flags, width, precision));
        }
        if (done < format.length()) pieces.add(text(format.substring(done)));
        return pieces;
    }

    private static Piece text(String text) { return new Piece(text, -1, ' ', 0, -1, -1); }
}
