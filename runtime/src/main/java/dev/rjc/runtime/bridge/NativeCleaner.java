package dev.rjc.runtime.bridge;

import java.lang.ref.PhantomReference;
import java.lang.ref.ReferenceQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs an action once: when it is asked to, or after its holder became unreachable. This is what
 * java.lang.ref.Cleaner (Java 9) does, written with what Java 8 has: phantom references, a queue
 * and one daemon thread.
 */
public final class NativeCleaner {
    private static final ReferenceQueue<Object> QUEUE = new ReferenceQueue<>();
    /** Keeps the references themselves reachable until they are cleaned. */
    private static final Set<Registration> LIVE = ConcurrentHashMap.newKeySet();
    private static volatile boolean stopped;

    static {
        var thread = new Thread(NativeCleaner::drain, "rjc-native-cleaner");
        thread.setDaemon(true);
        thread.start();
    }

    private NativeCleaner() {}

    /** One registered action. The action must not refer to the holder. */
    public static final class Registration extends PhantomReference<Object> {
        private final Runnable action;

        private Registration(Object holder, Runnable action) {
            super(holder, QUEUE);
            this.action = action;
        }

        /** Runs the action unless it has run. */
        public void clean() {
            clean(action);
        }

        /** Runs another action in place of the registered one, for a holder that is closed while it is in use. */
        void clean(Runnable action) {
            if (LIVE.remove(this)) {
                // Before Java 9 a phantom reference keeps its referent until it is cleared.
                clear();
                action.run();
            }
        }
    }

    public static Registration register(Object holder, Runnable action) {
        var registration = new Registration(java.util.Objects.requireNonNull(holder, "holder"),
                java.util.Objects.requireNonNull(action, "action"));
        LIVE.add(registration);
        return registration;
    }

    /** The JVM ends and the native library is unloaded: what is still held goes back to the system with the process. */
    static void stop() {
        stopped = true;
    }

    private static void drain() {
        while (!stopped) {
            try {
                ((Registration) QUEUE.remove()).clean();
            } catch (InterruptedException ignored) {
                // The thread has nothing else to do; it goes on waiting.
            } catch (RuntimeException | Error failure) {
                if (!stopped) System.err.println("RJC could not free a native object: " + failure);
            }
        }
    }
}
