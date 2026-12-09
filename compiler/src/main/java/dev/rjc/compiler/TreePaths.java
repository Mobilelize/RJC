package dev.rjc.compiler;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import java.lang.ref.SoftReference;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The path of a tree in its compilation unit, from an index built once per unit.
 *
 * <p>{@link TreePath#getPath(CompilationUnitTree, Tree)} searches the whole unit on every call, so a
 * pass that asks for the path of each node takes time quadratic in the size of the file: for the
 * generated native example (about 10,000 methods) it was most of the packaging time. The index maps
 * each node, by identity, to the first path a scan in source order finds for it, which is the path
 * {@code TreePath.getPath} returns. A node that is not in the index (a tree made after the index)
 * falls back to the search.
 *
 * <p>An index refers to its unit, so it is held softly: a weakly held unit whose value held it
 * strongly would never be collected, and a test JVM that compiles many sources ran out of memory.
 */
public final class TreePaths {
    private static final Map<CompilationUnitTree, SoftReference<Map<Tree, TreePath>>> INDEXES = new WeakHashMap<>();

    private TreePaths() {
    }

    /** The path of {@code tree} in {@code unit}, or null where the tree is not in the unit. */
    public static TreePath of(CompilationUnitTree unit, Tree tree) {
        if (unit == null || tree == null) return TreePath.getPath(unit, tree);
        Map<Tree, TreePath> index;
        synchronized (INDEXES) {
            var held = INDEXES.get(unit);
            index = held == null ? null : held.get();
            if (index == null) {
                index = index(unit);
                INDEXES.put(unit, new SoftReference<>(index));
            }
        }
        TreePath path = index.get(tree);
        return path != null ? path : TreePath.getPath(unit, tree);
    }

    private static Map<Tree, TreePath> index(CompilationUnitTree unit) {
        var index = new IdentityHashMap<Tree, TreePath>();
        var root = new TreePath(unit);
        index.put(unit, root);
        new TreePathScanner<Void, Void>() {
            @Override public Void scan(Tree tree, Void unused) {
                if (tree != null) index.putIfAbsent(tree, new TreePath(getCurrentPath(), tree));
                return super.scan(tree, unused);
            }
        }.scan(root, null);
        return index;
    }
}
