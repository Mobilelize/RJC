package dev.rjc.runtime.bridge;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Serializable;
import java.lang.invoke.SerializedLambda;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * One result for each chunk of a {@link SharedStore}'s rows, computed again only for the chunks that changed since:
 *
 * <pre>{@code
 * bodies.trackChunks(1024);
 * var mass = ChunkResults.columns(bodies, Physics::mass);   // native: long mass(SharedColumnsView<Body>, int from, int to)
 * long total = 0;
 * for (long part : mass.refresh()) total += part;          // the second time, only changed chunks run
 * }</pre>
 *
 * <p>A result is reused only when the compiler proved the work pure: a static native method with
 * {@code @Guarantee(profile = Guarantee.Profile.PURE)}, named by a method reference. Its result then depends on nothing
 * but the rows it reads. Any other work, a lambda or a method on the JVM, runs for every chunk at every refresh: the
 * results are the same, and nothing is reused ({@link #reuses}).
 *
 * <p>A result belongs to one store: one that replaced it, even with equal elements and equal versions, takes none.
 * {@link #compute} lets a task compute from a view on another thread; {@link #commit} takes its results afterwards only
 * if no chunk it read changed meanwhile, and refuses them for a store that was closed. Nothing here waits. Memory: one
 * result and one version per chunk, and what a pending computation holds until it is committed or dropped.
 *
 * <p>One thread at a time uses it, the one that holds the store; {@link #compute} may run on the thread of a view.
 */
public final class ChunkResults<T, A, R> {
    /** The work for one chunk: its rows from {@code from} up to {@code to}. A method reference, to be proven pure. */
    @FunctionalInterface
    public interface ChunkWork<A, R> extends Serializable {
        R apply(A rows, int from, int to);
    }

    /** Results computed from a view, to {@link #commit}. */
    public static final class Pending<R> {
        private final ChunkResults<?, ?, R> owner;
        private final long identity;
        private final long[] versions;
        private final Object[] results;

        private Pending(ChunkResults<?, ?, R> owner, long identity, long[] versions, Object[] results) {
            this.owner = owner;
            this.identity = identity;
            this.versions = versions;
            this.results = results;
        }

        /** The results, one for each chunk, as the view saw them. */
        @SuppressWarnings("unchecked")
        public List<R> results() {
            return (List<R>) Collections.unmodifiableList(Arrays.asList(results));
        }
    }

    private final SharedStore<T, ?> store;
    private final long identity;
    private final ChunkWork<A, R> work;
    private final Function<SharedStoreView<T>, A> part;
    private final boolean reuses;
    private long[] versions = new long[0];
    private Object[] results = new Object[0];
    private long computed;

    private ChunkResults(SharedStore<T, ?> store, ChunkWork<A, R> work, Function<SharedStoreView<T>, A> part, boolean reuses) {
        if (store.rowsPerChunk() == 0) throw new IllegalStateException("the store keeps no chunk versions: trackChunks");
        this.store = store;
        this.identity = store.identity();
        this.work = work;
        this.part = part;
        this.reuses = reuses;
    }

    /** For a store of columns: the work reads the chunk from a {@link SharedColumnsView}. */
    public static <T, R> ChunkResults<T, SharedColumnsView<T>, R> columns(SharedStore<T, SharedColumns<T>> store,
                                                                          ChunkWork<SharedColumnsView<T>, R> work) {
        Objects.requireNonNull(work, "work");
        return new ChunkResults<>(Objects.requireNonNull(store, "store"), work, SharedStoreView::columns, proven(work));
    }

    /** For a store of rows: the work reads the chunk from a {@link SharedView}. */
    public static <T, R> ChunkResults<T, SharedView<T>, R> rows(SharedStore<T, SharedArray<T>> store, ChunkWork<SharedView<T>, R> work) {
        Objects.requireNonNull(work, "work");
        return new ChunkResults<>(Objects.requireNonNull(store, "store"), work, SharedStoreView::rows, proven(work));
    }

    /** For tests of this package: the work counts as proven pure, or not. */
    static <T, R> ChunkResults<T, SharedColumnsView<T>, R> columnsTrusted(SharedStore<T, SharedColumns<T>> store,
                                                                          ChunkWork<SharedColumnsView<T>, R> work, boolean pure) {
        return new ChunkResults<>(store, work, SharedStoreView::columns, pure);
    }

    /** For tests of this package: the same for a store of rows. */
    static <T, R> ChunkResults<T, SharedView<T>, R> rowsTrusted(SharedStore<T, SharedArray<T>> store, ChunkWork<SharedView<T>, R> work,
                                                                boolean pure) {
        return new ChunkResults<>(store, work, SharedStoreView::rows, pure);
    }

    /** Whether results are reused: the compiler proved the work pure. Else every chunk is computed at every refresh. */
    public boolean reuses() {
        return reuses;
    }

    /** How many chunks were computed so far, by refresh and compute. */
    public synchronized long computed() {
        return computed;
    }

    /**
     * The results, one for each chunk of the living elements, computed again where a chunk changed. The thread holds the
     * store, which is read through a view meanwhile: a store that is lent or read already is refused, as for any use.
     */
    public List<R> refresh() {
        try (var view = store.view()) {
            var pending = compute(view);
            commit(pending);
            return pending.results();
        }
    }

    /**
     * Computes from a view of the store, on any thread that may read it, and gives the results to {@link #commit}. Chunks
     * that did not change since the last commit keep their results, if the work is pure.
     */
    public Pending<R> compute(SharedStoreView<T> view) {
        Objects.requireNonNull(view, "view");
        if (view.store() != store) throw new IllegalArgumentException("a view of another store");
        long[] now = store.versions();
        long[] known;
        Object[] before;
        synchronized (this) {
            known = versions;
            before = results;
        }
        int rows = view.size();
        int chunk = store.rowsPerChunk();
        var made = new Object[now.length];
        A elements = part.apply(view);
        int ran = 0;
        for (int index = 0; index < now.length; index++) {
            if (reuses && index < known.length && known[index] == now[index]) {
                made[index] = before[index];
                continue;
            }
            int from = index * chunk;
            made[index] = work.apply(elements, from, Math.min(rows, from + chunk));
            ran++;
        }
        synchronized (this) {
            computed += ran;
        }
        return new Pending<>(this, identity, now, made);
    }

    /**
     * Takes the results of a computation, on the thread that holds the store. Refused, with false, for results of another
     * store or of this one before a chunk changed, and once the store is closed: they stay the pending's, and are not used.
     */
    public boolean commit(Pending<R> pending) {
        Objects.requireNonNull(pending, "pending");
        if (pending.owner != this || pending.identity != identity || store.closed()) return false;
        if (!Arrays.equals(pending.versions, store.versions())) return false;
        synchronized (this) {
            versions = pending.versions;
            results = pending.results;
        }
        return true;
    }

    /**
     * Whether the compiler proved the work pure: a method reference to a static method that the packager listed in
     * {@code META-INF/rjc/pure/<class>} of the class's own loader, proven in every library of the JAR.
     */
    static boolean proven(ChunkWork<?, ?> work) {
        SerializedLambda lambda;
        try {
            var replace = work.getClass().getDeclaredMethod("writeReplace");
            replace.setAccessible(true);
            if (!(replace.invoke(work) instanceof SerializedLambda serialized)) return false;
            lambda = serialized;
        } catch (ReflectiveOperationException | RuntimeException notALambda) {
            return false;
        }
        // invokeStatic: a static method named directly, not a lambda body (lambda$...) or a method of an object.
        if (lambda.getImplMethodKind() != java.lang.invoke.MethodHandleInfo.REF_invokeStatic || lambda.getImplMethodName().startsWith("lambda$")) {
            return false;
        }
        String owner = lambda.getImplClass().replace('/', '.');
        var loader = work.getClass().getClassLoader();
        if (loader == null) return false;
        try (var input = loader.getResourceAsStream("META-INF/rjc/pure/" + owner)) {
            if (input == null) return false;
            var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            var names = new ArrayList<String>();
            for (String line; (line = reader.readLine()) != null; ) names.add(line.trim());
            return names.contains(lambda.getImplMethodName() + lambda.getImplMethodSignature());
        } catch (IOException unreadable) {
            return false;
        }
    }
}
