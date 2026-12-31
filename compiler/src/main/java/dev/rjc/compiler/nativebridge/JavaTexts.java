package dev.rjc.compiler.nativebridge;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import dev.rjc.compiler.nativebridge.NativeIr.RustValue;

/**
 * Java's text classes in native code: String, StringBuilder, StringBuffer, StringJoiner, Character, and the texts of numbers. The
 * one definition of what each of their methods calls (rust/java_text.rs). Some methods of String and the functions of numbers
 * have their row elsewhere: RustIntrinsic and JavaLibrary.
 *
 * <p>Lengths and indexes count UTF-16 units and the exceptions have Java's messages. Two things are part of the contract of
 * native code: the default Locale is Locale.ROOT, and the default Charset is UTF-8, as it is in Java since 18.
 *
 * <p>Every public method of a class here has a row or a reason; JavaTextsTest compares the table with the JDK it runs on.
 */
final class JavaTexts {
    private JavaTexts() {}

    static final RustValue BUILDER = new RustValue("RjcBuilder", "RjcBuilder::new()", RustValue.Access.OWNED);
    static final RustValue JOINER = new RustValue("RjcJoiner", "RjcJoiner::default()", RustValue.Access.OWNED);
    /** String[]: a Vec in which null is None. */
    static final RustValue ARRAY = new RustValue("RjcTexts", "RjcTexts::new()", RustValue.Access.OWNED);

    /** What a loop has seen of a String whose characters it reads by their index: it finds the next one without a new search. */
    static final RustValue SEEN = new RustValue("RjcSeen", "RjcSeen::default()");
    /** The methods of String that look for a place in the text, with their functions. */
    private static final Map<String, String> PLACES = Map.of("charAt", "char_at", "length", "length", "substring", "part", "codePointAt", "point_at");

    /** The function for a method of a String whose text is watched, or null. */
    static String place(String method, int arguments) {
        String name = PLACES.get(method);
        return name == null ? null : "RjcSeen::" + name + (name.equals("part") && arguments == 1 ? "_from" : "");
    }

    static RustValue type(String javaClass) {
        return switch (javaClass) {
            case "java.lang.StringBuilder" -> BUILDER;
            // A builder with several names: the source passes give this class to those that a field or a collection holds.
            case "java.lang.StringBuffer" -> JavaShared.of(BUILDER.rust());
            case "java.util.StringJoiner" -> JOINER;
            default -> null;
        };
    }

    /** A StringBuilder or StringJoiner, also one that a helper method received or a chain gives. */
    static boolean builds(NativeIr.Type type) {
        return type instanceof RustValue value && (bare(value).equals("RjcBuilder") || bare(value).equals("RjcJoiner"));
    }

    static boolean array(NativeIr.Type type) { return type instanceof RustValue value && bare(value).equals("RjcTexts"); }

    static String bare(RustValue value) { return value.rust().replaceFirst("^&(mut )?", ""); }

    /** The builder itself as a chain gives it: b.append(x) is b. */
    static RustValue lent(RustValue builder) { return new RustValue("&mut " + bare(builder), RustValue.ASSIGNED, RustValue.Access.REBORROW); }

    static boolean imported(String javaClass) {
        return Set.of("java.util.StringJoiner", "java.util.Locale", "java.nio.charset.StandardCharsets").contains(javaClass);
    }

    private static final Map<String, String> OWNERS = Map.ofEntries(Map.entry("java.lang.String", "String"), Map.entry("java.lang.StringBuilder", "StringBuilder"),
            Map.entry("java.lang.StringBuffer", "StringBuilder"), Map.entry("java.util.StringJoiner", "StringJoiner"), Map.entry("java.lang.Character", "Character"),
            Map.entry("java.lang.Integer", "Integer"), Map.entry("java.lang.Long", "Long"), Map.entry("java.lang.Short", "Short"), Map.entry("java.lang.Byte", "Byte"),
            Map.entry("java.lang.Boolean", "Boolean"), Map.entry("java.lang.Double", "Double"), Map.entry("java.lang.Float", "Float"));

    /** The name of a class in the table, or null. */
    static String owner(String javaClass) { return OWNERS.get(javaClass); }

    /** What a function gives: a view of a text it received, a new text, the builder it changed, or what the Java method's type says. */
    enum Gives { VIEW, TEXT, SELF, VALUE }

    /** rust: null with a reason. */
    record Method(String rust, Gives gives, boolean fallible, String reason) {
        /** A method that takes a pattern. */
        boolean pattern() { return rust != null && rust.startsWith("pattern:"); }
    }

    /**
     * {@code Owner.method(parameters) = [view|text|self] function[?]}, where {@code ?} may throw, or {@code - reason}. A name
     * with {@code (*)} stands for every form of the method that has no row of its own.
     */
    private static final String TABLE = """
            String.String() = text String::new
            String.String(String) = text String::from
            String.String(StringBuilder) = text String::from
            String.String(StringBuffer) = text String::from
            String.String(char[]) = text __rjc_t_of_chars
            String.String(char[],int,int) = text __rjc_t_of_chars_part?
            String.String(int[],int,int) = text __rjc_t_of_points_part?
            String.String(byte[]) = text __rjc_t_of_bytes
            String.String(byte[],Charset) = text __rjc_t_of_bytes
            String.String(*) - native code reads the bytes of a String as UTF-8: new String(bytes, StandardCharsets.UTF_8)
            String.toString() = view __rjc_t_same
            String.intern() = view __rjc_t_same
            String.trim() = view __rjc_t_trim
            String.strip() = view __rjc_t_strip
            String.stripLeading() = view __rjc_t_strip_leading
            String.stripTrailing() = view __rjc_t_strip_trailing
            String.isBlank() = __rjc_t_blank
            String.toUpperCase() = text __rjc_t_upper
            String.toUpperCase(Locale) = text __rjc_t_upper
            String.toLowerCase() = text __rjc_t_lower
            String.toLowerCase(Locale) = text __rjc_t_lower
            String.contains(CharSequence) = __rjc_t_contains
            String.contentEquals(CharSequence) = __rjc_t_content
            String.contentEquals(StringBuffer) = __rjc_t_content
            String.startsWith(String,int) = __rjc_t_starts_at
            String.indexOf(String,int) = __rjc_t_find_from
            String.indexOf(String,int,int) = __rjc_t_find_within?
            String.indexOf(int) = __rjc_t_find_point
            String.indexOf(int,int) = __rjc_t_find_point_from
            String.indexOf(int,int,int) = __rjc_t_find_point_within?
            String.lastIndexOf(String) = __rjc_t_rfind
            String.lastIndexOf(String,int) = __rjc_t_rfind_from
            String.lastIndexOf(int) = __rjc_t_rfind_point
            String.lastIndexOf(int,int) = __rjc_t_rfind_point_from
            String.codePointAt(int) = __rjc_t_point_at?
            String.codePointBefore(int) = __rjc_t_point_before?
            String.codePointCount(int,int) = __rjc_t_point_count?
            String.offsetByCodePoints(int,int) = __rjc_t_point_offset?
            String.equalsIgnoreCase(String) = __rjc_t_equal_case
            String.compareToIgnoreCase(String) = __rjc_t_compare_case
            String.regionMatches(int,String,int,int) = __rjc_t_region
            String.regionMatches(boolean,int,String,int,int) = __rjc_t_region_case
            String.repeat(int) = text __rjc_t_repeat?
            String.replace(CharSequence,CharSequence) = text __rjc_t_replace
            String.replace(char,char) = text __rjc_t_replace_char
            String.concat(String) = text join
            String.indent(int) = text __rjc_t_indent
            String.toCharArray() = __rjc_t_chars
            String.getBytes() = __rjc_t_bytes
            String.getBytes(Charset) = __rjc_t_bytes
            String.getBytes(*) - native code gives the bytes of a String as UTF-8: getBytes(StandardCharsets.UTF_8)
            String.getChars(int,int,char[],int) = __rjc_t_get_chars?
            String.valueOf(Object) = text join
            String.valueOf(char[]) = text __rjc_t_of_chars
            String.valueOf(char[],int,int) = text __rjc_t_of_chars_part?
            String.copyValueOf(char[]) = text __rjc_t_of_chars
            String.copyValueOf(char[],int,int) = text __rjc_t_of_chars_part?
            String.join(CharSequence,CharSequence[]) = text __rjc_texts_join
            String.join(CharSequence,Iterable) = text __rjc_texts_join_all
            String.format(String,Object[]) = text format
            String.format(Locale,String,Object[]) = text format
            String.formatted(Object[]) = text format
            String.matches(String) = pattern:matches
            String.replaceAll(String,String) = text pattern:all?
            String.replaceFirst(String,String) = text pattern:first?
            String.split(String) = pattern:split?
            String.split(String,int) = pattern:split?
            String.splitWithDelimiters(String,int) - split gives the parts; go over the text with indexOf for what is between them
            String.subSequence(int,int) - it gives a CharSequence: use substring
            String.chars() - no streams in native code yet: write a loop with charAt
            String.codePoints() - no streams in native code yet: write a loop with codePointAt
            String.lines() - no streams in native code yet: use split with the line break
            String.stripIndent() - Java's compiler does this for a text block; it has no form for a text that is made when the program runs
            String.translateEscapes() - Java's compiler does this for a text block; it has no form for a text that is made when the program runs
            String.transform(Function) - call the function with the text
            String.describeConstable() - it describes a constant for class files
            String.resolveConstantDesc(Lookup) - it describes a constant for class files

            StringBuilder.StringBuilder() = RjcBuilder::new
            StringBuilder.StringBuilder(int) = RjcBuilder::sized?
            StringBuilder.StringBuilder(String) = RjcBuilder::of?
            StringBuilder.StringBuilder(CharSequence) = RjcBuilder::of?
            StringBuilder.append(String) = self RjcBuilder::append?
            StringBuilder.append(CharSequence) = self RjcBuilder::append?
            StringBuilder.append(StringBuffer) = self RjcBuilder::append?
            StringBuilder.append(Object) = self RjcBuilder::append?
            StringBuilder.append(CharSequence,int,int) = self RjcBuilder::append_part?
            StringBuilder.append(boolean) = self RjcBuilder::append?
            StringBuilder.append(char) = self RjcBuilder::append_char?
            StringBuilder.append(int) = self RjcBuilder::append?
            StringBuilder.append(long) = self RjcBuilder::append?
            StringBuilder.append(float) = self RjcBuilder::append?
            StringBuilder.append(double) = self RjcBuilder::append?
            StringBuilder.append(char[]) = self RjcBuilder::append_units?
            StringBuilder.append(char[],int,int) = self RjcBuilder::append_units_part?
            StringBuilder.appendCodePoint(int) = self RjcBuilder::append_point?
            StringBuilder.repeat(int,int) = self RjcBuilder::repeat_point?
            StringBuilder.repeat(CharSequence,int) = self RjcBuilder::repeat_text?
            StringBuilder.insert(int,String) = self RjcBuilder::insert_text?
            StringBuilder.insert(int,CharSequence) = self RjcBuilder::insert_text?
            StringBuilder.insert(int,Object) = self RjcBuilder::insert?
            StringBuilder.insert(int,CharSequence,int,int) = self RjcBuilder::insert_part?
            StringBuilder.insert(int,boolean) = self RjcBuilder::insert?
            StringBuilder.insert(int,char) = self RjcBuilder::insert_char?
            StringBuilder.insert(int,int) = self RjcBuilder::insert?
            StringBuilder.insert(int,long) = self RjcBuilder::insert?
            StringBuilder.insert(int,float) = self RjcBuilder::insert?
            StringBuilder.insert(int,double) = self RjcBuilder::insert?
            StringBuilder.insert(int,char[]) = self RjcBuilder::insert_units?
            StringBuilder.insert(int,char[],int,int) = self RjcBuilder::insert_units_part?
            StringBuilder.delete(int,int) = self RjcBuilder::delete?
            StringBuilder.deleteCharAt(int) = self RjcBuilder::delete_char?
            StringBuilder.replace(int,int,String) = self RjcBuilder::replace?
            StringBuilder.reverse() = self RjcBuilder::reverse
            StringBuilder.setLength(int) = RjcBuilder::set_length?
            StringBuilder.setCharAt(int,char) = RjcBuilder::set_char?
            StringBuilder.ensureCapacity(int) = RjcBuilder::ensure?
            StringBuilder.trimToSize() = RjcBuilder::trim
            StringBuilder.length() = RjcBuilder::length
            StringBuilder.isEmpty() = RjcBuilder::is_empty
            StringBuilder.charAt(int) = RjcBuilder::char_at?
            StringBuilder.codePointAt(int) = RjcBuilder::point_at?
            StringBuilder.codePointBefore(int) = RjcBuilder::point_before?
            StringBuilder.codePointCount(int,int) = RjcBuilder::point_count?
            StringBuilder.offsetByCodePoints(int,int) = RjcBuilder::point_offset?
            StringBuilder.indexOf(String) = RjcBuilder::find
            StringBuilder.indexOf(String,int) = RjcBuilder::find_from
            StringBuilder.lastIndexOf(String) = RjcBuilder::rfind
            StringBuilder.lastIndexOf(String,int) = RjcBuilder::rfind_from
            StringBuilder.getChars(int,int,char[],int) = RjcBuilder::get_chars?
            StringBuilder.compareTo(StringBuilder) = RjcBuilder::compare
            StringBuilder.compareTo(StringBuffer) = RjcBuilder::compare
            StringBuilder.compareTo(Object) = RjcBuilder::compare
            StringBuilder.substring(int) = text RjcBuilder::part_from?
            StringBuilder.substring(int,int) = text RjcBuilder::part?
            StringBuilder.toString() = text RjcBuilder::text
            StringBuilder.subSequence(int,int) - it gives a CharSequence: use substring
            StringBuilder.capacity() - a Rust String grows by another rule than Java's, so the number would differ
            StringBuilder.equals(Object) - it asks whether two names are one object: compare the texts, a.compareTo(b) == 0
            StringBuilder.hashCode() - it is the identity of an object, which a builder in native code has not
            StringBuilder.chars() - no streams in native code yet: write a loop with charAt
            StringBuilder.codePoints() - no streams in native code yet: write a loop with codePointAt

            StringJoiner.StringJoiner(CharSequence) = RjcJoiner::new
            StringJoiner.StringJoiner(CharSequence,CharSequence,CharSequence) = RjcJoiner::with
            StringJoiner.add(CharSequence) = self RjcJoiner::add
            StringJoiner.merge(StringJoiner) = self RjcJoiner::merge
            StringJoiner.setEmptyValue(CharSequence) = self RjcJoiner::empty_value
            StringJoiner.length() = RjcJoiner::length
            StringJoiner.toString() = text RjcJoiner::text

            Character.isLetter(char) = __rjc_c_letter_char
            Character.isLetter(int) = __rjc_c_letter
            Character.isDigit(char) = __rjc_c_digit_char
            Character.isDigit(int) = __rjc_c_digit
            Character.isLetterOrDigit(char) = __rjc_c_letter_digit_char
            Character.isLetterOrDigit(int) = __rjc_c_letter_digit
            Character.isDefined(char) = __rjc_c_defined_char
            Character.isDefined(int) = __rjc_c_defined
            Character.isTitleCase(char) = __rjc_c_title_char
            Character.isTitleCase(int) = __rjc_c_title
            Character.isSpaceChar(char) = __rjc_c_space_char_char
            Character.isSpaceChar(int) = __rjc_c_space_char
            Character.isISOControl(char) = __rjc_c_control_char
            Character.isISOControl(int) = __rjc_c_control
            Character.isWhitespace(char) = __rjc_c_white_char
            Character.isWhitespace(int) = __rjc_c_white
            Character.isUpperCase(char) = __rjc_c_is_upper_char
            Character.isUpperCase(int) = __rjc_c_is_upper
            Character.isLowerCase(char) = __rjc_c_is_lower_char
            Character.isLowerCase(int) = __rjc_c_is_lower
            Character.isAlphabetic(int) = __rjc_c_alphabetic
            Character.isValidCodePoint(int) = __rjc_c_valid
            Character.isBmpCodePoint(int) = __rjc_c_bmp
            Character.isSupplementaryCodePoint(int) = __rjc_c_supplementary
            Character.isHighSurrogate(char) = __rjc_c_high_char
            Character.isLowSurrogate(char) = __rjc_c_low_char
            Character.isSurrogate(char) = __rjc_c_surrogate_char
            Character.isSurrogatePair(char,char) = __rjc_c_pair
            Character.getType(char) = __rjc_c_type_char
            Character.getType(int) = __rjc_c_type
            Character.toUpperCase(char) = __rjc_c_upper_char
            Character.toUpperCase(int) = __rjc_c_upper
            Character.toLowerCase(char) = __rjc_c_lower_char
            Character.toLowerCase(int) = __rjc_c_lower
            Character.digit(char,int) = __rjc_c_value_char
            Character.digit(int,int) = __rjc_c_value
            Character.forDigit(int,int) = __rjc_c_for_digit
            Character.charCount(int) = __rjc_c_count
            Character.toCodePoint(char,char) = __rjc_c_join
            Character.highSurrogate(int) = __rjc_c_high_of
            Character.lowSurrogate(int) = __rjc_c_low_of
            Character.toString(int) = text __rjc_c_text?
            Character.toChars(int) = __rjc_c_units?
            Character.codePointAt(CharSequence,int) = __rjc_t_point_at?
            Character.codePointBefore(CharSequence,int) = __rjc_t_point_before?
            Character.codePointCount(CharSequence,int,int) = __rjc_t_point_count?
            Character.offsetByCodePoints(CharSequence,int,int) = __rjc_t_point_offset?
            Character.hashCode(char) = i32::from
            Character.codePointAt(*) - make a String of the chars and ask that
            Character.codePointBefore(*) - make a String of the chars and ask that
            Character.codePointCount(*) - make a String of the chars and ask that
            Character.offsetByCodePoints(*) - make a String of the chars and ask that
            Character.toChars(*) - make a String of the chars and ask that
            Character.codePointOf(*) - it needs a table of Unicode that native code does not have
            Character.getDirectionality(*) - it needs a table of Unicode that native code does not have
            Character.getName(*) - it needs a table of Unicode that native code does not have
            Character.getNumericValue(*) - it needs a table of Unicode that native code does not have
            Character.isEmoji(*) - it needs a table of Unicode that native code does not have
            Character.isEmojiComponent(*) - it needs a table of Unicode that native code does not have
            Character.isEmojiModifier(*) - it needs a table of Unicode that native code does not have
            Character.isEmojiModifierBase(*) - it needs a table of Unicode that native code does not have
            Character.isEmojiPresentation(*) - it needs a table of Unicode that native code does not have
            Character.isExtendedPictographic(*) - it needs a table of Unicode that native code does not have
            Character.isIdentifierIgnorable(*) - it needs a table of Unicode that native code does not have
            Character.isIdeographic(*) - it needs a table of Unicode that native code does not have
            Character.isJavaIdentifierPart(*) - it needs a table of Unicode that native code does not have
            Character.isJavaIdentifierStart(*) - it needs a table of Unicode that native code does not have
            Character.isJavaLetter(*) - it needs a table of Unicode that native code does not have
            Character.isJavaLetterOrDigit(*) - it needs a table of Unicode that native code does not have
            Character.isMirrored(*) - it needs a table of Unicode that native code does not have
            Character.isSpace(*) - it needs a table of Unicode that native code does not have
            Character.isUnicodeIdentifierPart(*) - it needs a table of Unicode that native code does not have
            Character.isUnicodeIdentifierStart(*) - it needs a table of Unicode that native code does not have
            Character.toTitleCase(*) - it needs a table of Unicode that native code does not have

            Integer.parseInt(String) = __rjc_n_int?
            Integer.valueOf(String) = __rjc_n_int?
            Integer.parseInt(String,int) = __rjc_n_int_radix?
            Integer.valueOf(String,int) = __rjc_n_int_radix?
            Integer.parseInt(*) - take the part with substring
            Integer.toString(int,int) = text __rjc_n_radix_int
            Integer.toHexString(int) = text __rjc_n_hex
            Integer.toOctalString(int) = text __rjc_n_octal
            Integer.toBinaryString(int) = text __rjc_n_binary
            Integer.toUnsignedString(int) = text __rjc_n_unsigned

            Long.parseLong(String) = __rjc_n_long?
            Long.valueOf(String) = __rjc_n_long?
            Long.parseLong(String,int) = __rjc_n_long_radix?
            Long.valueOf(String,int) = __rjc_n_long_radix?
            Long.parseLong(*) - take the part with substring
            Long.toString(long,int) = text __rjc_n_radix
            Long.toHexString(long) = text __rjc_n_hex_long
            Long.toOctalString(long) = text __rjc_n_octal_long
            Long.toBinaryString(long) = text __rjc_n_binary_long
            Long.toUnsignedString(long) = text __rjc_n_unsigned_long

            Short.parseShort(String) = __rjc_n_short?
            Short.valueOf(String) = __rjc_n_short?
            Short.parseShort(String,int) - use Integer.parseInt with the radix and test the range
            Short.valueOf(String,int) - use Integer.parseInt with the radix and test the range

            Byte.parseByte(String) = __rjc_n_byte?
            Byte.valueOf(String) = __rjc_n_byte?
            Byte.parseByte(String,int) - use Integer.parseInt with the radix and test the range
            Byte.valueOf(String,int) - use Integer.parseInt with the radix and test the range

            Double.parseDouble(String) = __rjc_n_double?
            Double.valueOf(String) = __rjc_n_double?

            Float.parseFloat(String) = __rjc_n_float?
            Float.valueOf(String) = __rjc_n_float?

            Boolean.parseBoolean(String) = __rjc_n_boolean
            Boolean.valueOf(String) = __rjc_n_boolean
            Boolean.getBoolean(String) - a property of the JVM: read it in @Jvm code
            Integer.parseUnsignedInt(*) - use Long.parseLong and test the range
            Integer.toUnsignedString(*) - without a sign native code writes the radixes 2, 8, 10 and 16: toBinaryString, toOctalString, toUnsignedString(x), toHexString
            Integer.getInteger(*) - a property of the JVM: read it in @Jvm code
            Long.parseUnsignedLong(*) - use Long.parseLong and test the range
            Long.toUnsignedString(*) - without a sign native code writes the radixes 2, 8, 10 and 16: toBinaryString, toOctalString, toUnsignedString(x), toHexString
            Long.getLong(*) - a property of the JVM: read it in @Jvm code
            Double.toHexString(*) - native code writes no hexadecimal floating point number
            Float.toHexString(*) - native code writes no hexadecimal floating point number
            Integer.decode(String) - use parseInt or parseLong with the radix
            Long.decode(String) - use parseInt or parseLong with the radix
            Short.decode(String) - use parseInt or parseLong with the radix
            Byte.decode(String) - use parseInt or parseLong with the radix
            Character.describeConstable() - it describes a constant for class files
            Integer.describeConstable() - it describes a constant for class files
            Long.describeConstable() - it describes a constant for class files
            Short.describeConstable() - it describes a constant for class files
            Byte.describeConstable() - it describes a constant for class files
            Boolean.describeConstable() - it describes a constant for class files
            Double.describeConstable() - it describes a constant for class files
            Float.describeConstable() - it describes a constant for class files
            Integer.resolveConstantDesc(Lookup) - it describes a constant for class files
            Long.resolveConstantDesc(Lookup) - it describes a constant for class files
            Double.resolveConstantDesc(Lookup) - it describes a constant for class files
            Float.resolveConstantDesc(Lookup) - it describes a constant for class files
            """;

    private static final Pattern ROW = Pattern.compile("(\\S+\\(.*?\\)) (?:- (.+)|= (?:(view|text|self) )?([\\w:]+)(\\?)?)");
    private static final Map<String, Method> METHODS = new HashMap<>();
    /** The arguments that are only read, as function#position. */
    private static final Set<String> READING = new HashSet<>(Set.of("__rjc_texts_get#0", "__rjc_texts_box#0", "__rjc_texts_length#0", "__rjc_texts_shown#0",
            "__rjc_texts_join#1", "__rjc_texts_join_all#1", "RjcBuilder::compare#1", "RjcJoiner::merge#1", "RjcSeen::char_at#0", "RjcSeen::length#0", "RjcSeen::part#0", "RjcSeen::part_from#0", "RjcSeen::point_at#0"));
    /** The methods of a builder that change it and give nothing. */
    private static final Set<String> CHANGES = Set.of("setLength", "setCharAt", "ensureCapacity", "trimToSize");

    static {
        for (String line : TABLE.lines().filter(line -> !line.isBlank()).toList()) {
            var row = ROW.matcher(line);
            if (!row.matches()) throw new IllegalStateException("not a row: " + line);
            var gives = row.group(3) == null ? Gives.VALUE : Gives.valueOf(row.group(3).toUpperCase(Locale.ROOT));
            String signature = row.group(1), rust = row.group(4);
            if (METHODS.put(signature, new Method(rust, gives, row.group(5) != null, row.group(2))) != null) throw new IllegalStateException("two rows: " + line);
            String name = signature.substring(signature.indexOf('.') + 1, signature.indexOf('('));
            boolean created = signature.startsWith(name + ".");
            if (rust != null && rust.startsWith("Rjc") && !created && gives != Gives.SELF && !CHANGES.contains(name)) READING.add(rust + "#0");
        }
    }

    static Method find(String owner, String name, List<String> parameters) {
        var method = METHODS.get(owner + "." + name + "(" + String.join(",", parameters) + ")");
        return method == null ? METHODS.get(owner + "." + name + "(*)") : method;
    }

    /** Whether a method of the JDK gives a new text, which no parameter of the caller owns. */
    static boolean makes(javax.lang.model.element.ExecutableElement method) {
        String owner = owner(method.getEnclosingElement().toString());
        if (owner == null) return false;
        var row = find(owner, method.getSimpleName().toString(), method.getParameters().stream().map(parameter -> RustKernelEmitter.Lowering.erasure(parameter.asType())).toList());
        return row != null && row.gives == Gives.TEXT;
    }

    /** Whether the argument of a function of this class is only read. */
    static boolean shares(String rustName, int argument) { return READING.contains(rustName + "#" + argument); }

    /** The Rust that the generated code uses. */
    static void write(StringBuilder generated) {
        var used = Pattern.compile("\\b(?:__rjc_([a-z]+)_\\w+|Rjc(?:Builder|Joiner|Seen|Texts|Step)\\b)").matcher(generated).results()
                .map(found -> found.group(1) == null ? found.group() : found.group(1)).collect(java.util.stream.Collectors.toSet());
        boolean patterns = used.contains("r"), formats = used.contains("f"), arrays = generated.indexOf("__rjc_r_split(") >= 0 || generated.indexOf("__rjc_t_split(") >= 0 || used.contains("texts") || used.contains("RjcTexts");
        if (!patterns && !formats && !arrays && !used.contains("t") && !used.contains("c") && !used.contains("n") && !used.contains("RjcBuilder") && !used.contains("RjcSeen") && !used.contains("RjcJoiner")) return;
        boolean splits = generated.indexOf("__rjc_r_split") >= 0 || generated.indexOf("__rjc_t_split") >= 0;
        if (generated.indexOf("trait RjcJoined") < 0) generated.append("\n").append(RustSources.text("text_join"));
        generated.append("\n").append(RustSources.text("java_text"));
        if (formats) generated.append("\n").append(RustSources.text("java_format"));
        if (patterns || splits) generated.append("\n").append(RustSources.text("java_regex"));
        if (arrays) generated.append("\n").append(RustSources.text("java_text_array"));
        if (splits) generated.append("\n").append(RustSources.text("java_regex_split"));
        generated.append(Tables.TEXT);
    }

    /** What Unicode says of the characters, by the JDK that runs the compiler: the same that Java code of the program gets there. */
    private static final class Tables {
        static final String TEXT = types() + shorts("RJC_SHORT_UPPER", true) + shorts("RJC_SHORT_LOWER", false);

        /** Each run of code points of one kind: its first one times 256, and the kind (__rjc_c_entry). */
        private static String types() {
            var runs = new java.util.ArrayList<String>();
            for (int point = 0, before = -1; point < 0x110000; point++) {
                int type = Character.getType(point) | (Character.isUpperCase(point) ? 32 : 0) | (Character.isLowerCase(point) ? 64 : 0) | (Character.isAlphabetic(point) ? 128 : 0);
                // The digits of each script stand alone, from 0 to 9.
                boolean zero = (type & 31) == Character.DECIMAL_DIGIT_NUMBER && Character.digit(point, 10) == 0;
                if (type != before || zero) runs.add(String.valueOf(point << 8 | type));
                before = type;
            }
            return "\n#[allow(dead_code)]\nstatic RJC_CHARACTER_TYPES: [u32; " + runs.size() + "] = [" + String.join(",", runs) + "];\n";
        }

        /** The characters of which a text in the other case has several, but Character.toUpperCase one. */
        private static String shorts(String name, boolean upper) {
            var pairs = new java.util.ArrayList<String>();
            for (int point = 128; point < 0x110000; point++) {
                int other = upper ? Character.toUpperCase(point) : Character.toLowerCase(point);
                if (other == point || point >= 0xD800 && point < 0xE000) continue;
                String text = Character.toString(point), all = upper ? text.toUpperCase(Locale.ROOT) : text.toLowerCase(Locale.ROOT);
                if (all.codePointCount(0, all.length()) != 1) pairs.add("(" + point + "," + other + ")");
            }
            return "#[allow(dead_code)]\nstatic " + name + ": &[(u32, u32)] = &[" + String.join(",", pairs) + "];\n";
        }
    }
}
