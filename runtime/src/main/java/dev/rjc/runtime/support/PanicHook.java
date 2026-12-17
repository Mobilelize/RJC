package dev.rjc.runtime.support;

import java.lang.ref.WeakReference;

/** What the panics and the threads of the library share of the panic hook. Not a Rust item. */
public final class PanicHook {
    private static final ThreadLocal<Boolean> RUNNING = new ThreadLocal<>();
    private static final ThreadLocal<WeakReference<Throwable>> RESUMED = new ThreadLocal<>();

    private PanicHook() {}

    /** Whether this thread is in the hook, where Rust says that it panics. */
    public static boolean running() {
        return RUNNING.get() != null;
    }

    /** Runs a hook. */
    public static void run(Runnable hook) {
        boolean outer = running();
        RUNNING.set(true);
        try {
            hook.run();
        } finally {
            if (!outer) RUNNING.remove();
        }
    }

    /** This thread throws something again that the hook has heard of. */
    public static void resumed(Throwable thrown) {
        RESUMED.set(new WeakReference<>(thrown));
    }

    /** Tells the hook what this thread caught: its UncaughtExceptionHandler. What that throws is ignored, as the JVM does. */
    public static void tell(Throwable thrown) {
        WeakReference<Throwable> resumed = RESUMED.get();
        RESUMED.remove();
        if (resumed != null && resumed.get() == thrown) return;
        Thread thread = Thread.currentThread();
        try {
            run(() -> thread.getUncaughtExceptionHandler().uncaughtException(thread, thrown));
        } catch (Throwable ignored) {
            // The one who catches the panic still has it.
        }
    }
}
