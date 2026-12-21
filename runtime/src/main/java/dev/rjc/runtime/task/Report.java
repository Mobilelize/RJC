package dev.rjc.runtime.task;

import java.util.Locale;

/**
 * What happened to one task, and why: {@link Task#report}. Times are in nanoseconds, and -1 for what did not happen (yet).
 *
 * @param version the number the task was offered with
 * @param state its state when the report was made
 * @param waitedFor the version of the task before it that finished last, which it waited for; -1 if it waited for none
 * @param why why it came after that task, or null
 * @param waited from the offer until nothing before it was open: the wait for other tasks
 * @param queued from then until a thread began it: the wait for a thread
 * @param ran how long its work ran
 * @param age from its end until the lender took it: how old its result was when used
 * @param thread the name of the thread that ran it, or null
 * @param reason why it was refused or cancelled, or what the work threw; null if it is done
 */
public record Report(long version, Task.State state, long waitedFor, Why why, long waited, long queued, long ran, long age, String thread,
                     String reason) {
    /** Why a task came after another. */
    public enum Why {
        /** It was named in after(...), and nothing else joined them. */
        ORDER("it was named in after(...)"),
        /** The task before it computed a value. */
        VALUE("it computes a value"),
        /** The memory this task writes was lent on from that task. */
        WROTE("it had the memory this one writes"),
        /** That task read memory this one writes. */
        READ("it read the memory this one writes"),
        /** That task wrote memory this one reads. */
        WRITER("it wrote the memory this one reads");

        private final String words;

        Why(String words) {
            this.words = words;
        }

        /** In words, for a log. */
        public String words() {
            return words;
        }
    }

    /** In one line, for a log. */
    @Override
    public String toString() {
        var line = new StringBuilder("task ").append(version).append(' ').append(state);
        if (waitedFor >= 0) {
            line.append(": waited ").append(millis(waited)).append(" for task ").append(waitedFor).append(" (").append(why.words()).append(')');
        } else if (waited >= 0) {
            line.append(": waited for no task");
        }
        if (queued >= 0) line.append(", for a thread ").append(millis(queued));
        if (ran >= 0) line.append(", ran ").append(millis(ran)).append(" on ").append(thread);
        if (age >= 0) line.append(", taken ").append(millis(age)).append(" after its end");
        if (reason != null) line.append(": ").append(reason);
        return line.toString();
    }

    static String millis(long nanos) {
        return String.format(Locale.ROOT, "%.3f ms", nanos / 1e6);
    }
}
