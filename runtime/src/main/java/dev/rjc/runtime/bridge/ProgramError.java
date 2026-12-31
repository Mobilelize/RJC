package dev.rjc.runtime.bridge;

/**
 * An exception class of the program, or another one that the runtime does not know, on its way out of native code. The message is
 * {@code number;length;message} and after it the arguments of the constructor, each as {@code value;} or for a String as
 * {@code length;text}; a length of -1 is null. The compiler gives each class a number and generates the Java method that makes the exception from it.
 */
public final class ProgramError extends Error {
    private static final long serialVersionUID = 1;

    public ProgramError(String message) { super(message, null, false, false); }

    /** Reads what the message holds. */
    public static final class Reader {
        private final String text;
        private int at;

        public Reader(ProgramError error) { text = error.getMessage(); }

        public String word() {
            int end = text.indexOf(';', at);
            String word = text.substring(at, end);
            at = end + 1;
            return word;
        }

        public String text() {
            int length = Integer.parseInt(word());
            if (length < 0) return null;
            at += length;
            return text.substring(at - length, at);
        }
    }

    /** Throws an exception that the method around does not have to name: it is one of its throws clause. */
    @SuppressWarnings("unchecked")
    public static <E extends Throwable> RuntimeException again(Throwable exception) throws E { throw (E) exception; }
}
