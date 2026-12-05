package dev.rjc.compiler.frontend;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.PackageTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.lang.model.element.Element;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

/** Resolves attributed strict markers and their filesystem package ancestry. */
public final class StrictSourcePolicy {
    private StrictSourcePolicy() {}

    public enum Scope { PACKAGE, TYPE, METHOD }

    public record Origin(Path file, long line, Scope scope, String declaration) {
        public String describe() {
            return file + ":" + line + " (" + scope.name().toLowerCase(java.util.Locale.ROOT) + " " + declaration + ")";
        }
    }

    public static List<Origin> findOrigins(List<Path> sources, List<Path> classpath, String target) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("a JDK is required (javac not available)");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        var origins = new LinkedHashSet<Origin>();
        var packageCandidates = new LinkedHashMap<Path, Set<String>>();
        List<String> options = target == null ? List.of("-proc:none") : List.of("-proc:none", "--release", target);
        try (var files = compiler.getStandardFileManager(diagnostics, null, null)) {
            files.setLocationFromPaths(StandardLocation.CLASS_PATH, classpath);
            var task = (JavacTask) compiler.getTask(null, files, diagnostics, options, null,
                    files.getJavaFileObjectsFromPaths(sources));
            var units = new ArrayList<CompilationUnitTree>();
            task.parse().forEach(units::add);
            task.analyze();
            Trees trees = Trees.instance(task);
            for (CompilationUnitTree unit : units) {
                Path source = Path.of(unit.getSourceFile().toUri()).toAbsolutePath().normalize();
                origins.addAll(markers(unit, trees, source));
                String packageName = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
                Path directory = source.getParent();
                while (directory != null && !packageName.isEmpty()) {
                    Path packageInfo = directory.resolve("package-info.java");
                    if (Files.isRegularFile(packageInfo)) {
                        packageCandidates.computeIfAbsent(packageInfo, unused -> new LinkedHashSet<>())
                                .add(packageName);
                    }
                    int parent = packageName.lastIndexOf('.');
                    packageName = parent < 0 ? "" : packageName.substring(0, parent);
                    directory = directory.getParent();
                }
            }
        }
        for (var candidate : packageCandidates.entrySet()) {
            origins.addAll(packageMarkers(candidate.getKey(), candidate.getValue(), classpath, options));
        }
        return List.copyOf(origins);
    }

    private static List<Origin> packageMarkers(Path source, Set<String> expectedPackages,
                                               List<Path> classpath, List<String> options) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, null, null)) {
            files.setLocationFromPaths(StandardLocation.CLASS_PATH, classpath);
            var task = (JavacTask) compiler.getTask(null, files, diagnostics, options, null,
                    files.getJavaFileObjectsFromPaths(List.of(source)));
            var units = task.parse();
            task.analyze();
            Trees trees = Trees.instance(task);
            for (var unit : units) {
                if (unit.getPackageName() != null && expectedPackages.contains(unit.getPackageName().toString())) {
                    return markers(unit, trees, source).stream().filter(origin -> origin.scope() == Scope.PACKAGE).toList();
                }
            }
            return List.of();
        }
    }

    private static List<Origin> markers(CompilationUnitTree unit, Trees trees, Path source) {
        var found = new ArrayList<Origin>();
        new TreePathScanner<Void, Void>() {
            @Override public Void visitAnnotation(AnnotationTree annotation, Void unused) {
                TreePath typePath = new TreePath(getCurrentPath(), annotation.getAnnotationType());
                Element type = trees.getElement(typePath);
                if (type != null && type.toString().equals("dev.rjc.runtime.RjcStrict")) {
                    TreePath declaration = getCurrentPath().getParentPath();
                    if (declaration.getLeaf() instanceof ModifiersTree) declaration = declaration.getParentPath();
                    Element symbol = trees.getElement(declaration);
                    Scope scope;
                    String name;
                    if (declaration.getLeaf() instanceof PackageTree pkg) {
                        scope = Scope.PACKAGE;
                        name = pkg.getPackageName().toString();
                    } else if (declaration.getLeaf() instanceof com.sun.source.tree.ClassTree tree) {
                        scope = Scope.TYPE;
                        name = symbol == null ? tree.getSimpleName().toString() : symbol.toString();
                    } else if (declaration.getLeaf() instanceof com.sun.source.tree.MethodTree method) {
                        scope = Scope.METHOD;
                        name = symbol == null ? method.getName().toString() : symbol.getEnclosingElement() + "." + symbol;
                    } else {
                        return super.visitAnnotation(annotation, unused);
                    }
                    long position = trees.getSourcePositions().getStartPosition(unit, annotation);
                    long line = position == -1 ? -1 : unit.getLineMap().getLineNumber(position);
                    found.add(new Origin(source, line, scope, name));
                }
                return super.visitAnnotation(annotation, unused);
            }
        }.scan(unit, null);
        return found;
    }
}
