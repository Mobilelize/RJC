package dev.rjc.runtime.task;

/**
 * Counts and times of all tasks so far: {@link Tasks#totals}. Cheap to keep, so a program can log it now and then, and look at
 * single {@link Report reports} only when something is slow. Times are in nanoseconds; the sums and the largest count the tasks
 * that began.
 *
 * @param offered tasks offered, also those refused
 * @param refused refused for lack of room, or because a task before them was
 * @param done ended without a failure
 * @param failed whose work threw
 * @param cancelled that never began
 * @param waited the waits for other tasks, summed
 * @param mostWaited the longest of them
 * @param queued the waits for a thread, summed
 * @param mostQueued the longest of them
 * @param ran the work, summed
 * @param mostRan the longest
 */
public record Totals(long offered, long refused, long done, long failed, long cancelled, long waited, long mostWaited, long queued,
                     long mostQueued, long ran, long mostRan) {
    /** In one line, for a log. */
    @Override
    public String toString() {
        long began = done + failed;
        return offered + " tasks: " + done + " done, " + failed + " failed, " + cancelled + " cancelled, " + refused + " refused"
                + (began == 0 ? "" : "; mean wait for tasks " + Report.millis(waited / began) + " (most " + Report.millis(mostWaited)
                + "), for a thread " + Report.millis(queued / began) + " (most " + Report.millis(mostQueued) + "), work "
                + Report.millis(ran / began) + " (most " + Report.millis(mostRan) + ")");
    }
}
