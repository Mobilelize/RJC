package dev.rjc.compiler.frontend;

import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class JavaSourceAuditTest {
    @TempDir Path dir;
    @Test void flagsBoxingInSwitchExpressionResults() throws Exception {
        Path source = dir.resolve("SwitchBoxing.java");
        String text = "class SwitchBoxing { void f(int n) { Object a = switch(n) { case 0 -> 1; case 1 -> { yield 2; } default -> \"x\"; }; int b = switch(n) { case 0 -> 5; default -> 6; }; Object c = switch(n) { case 0 -> switch(n) { case 1 -> 3; default -> 4; }; default -> \"x\"; }; } }";
        Files.writeString(source, text);
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var boxed = result.effects().stream().filter(e -> e.reason().equals("boxing allocation unknown")).toList();
        assertEquals(java.util.List.of("1", "2", "3", "4"), boxed.stream()
                .map(e -> text.substring((int) e.startOffset(), (int) e.endOffset())).toList());
    }
    @Test void flagsResolvedVolatileFieldsWithoutFlaggingShadowingLocals() throws Exception {
        Path source = dir.resolve("Volatiles.java");
        String text = "class Volatiles { volatile int v; static volatile int s; int plain; void f(Volatiles other, int v) { int local = v; int a = this.v; this.v = local; other.v++; s = a; Volatiles.s += 1; plain++; } }";
        Files.writeString(source, text);
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var accesses = result.effects().stream().filter(e -> e.reason().equals("volatile field access effects unknown")).toList();
        assertEquals(5, accesses.size());
        assertEquals(java.util.List.of("this.v", "this.v", "other.v", "s", "Volatiles.s"),
                accesses.stream().map(e -> text.substring((int) e.startOffset(), (int) e.endOffset())).toList());
    }
    @Test void flagsSynchronizedBlocksAndMethods() throws Exception {
        Path source = dir.resolve("Monitors.java");
        String text = "class Monitors { synchronized void f(Object lock) { synchronized (lock) { synchronized (this) {} } } static synchronized void g() {} void h() {} }";
        Files.writeString(source, text);
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var monitors = result.effects().stream().filter(e -> e.reason().equals("monitor synchronization effects unknown")).toList();
        assertEquals(4, monitors.size());
        assertTrue(monitors.stream().allMatch(e -> e.startOffset() >= 0 && e.endOffset() > e.startOffset()));
        assertEquals(2, monitors.stream().filter(e -> text.substring((int) e.startOffset(), (int) e.endOffset()).startsWith("synchronized (" )).count());
    }
    @Test void flagsBoxingOfPrimitiveArrayElementsInEnhancedLoops() throws Exception {
        Path source = dir.resolve("ArrayLoops.java");
        Files.writeString(source, "class ArrayLoops { void f(int[] a, Integer[] b) { for (Integer x : a) {} for (Number x : a) {} for (Object x : a) {} for (int x : a) {} for (long x : a) {} for (var x : a) {} for (int x : b) {} for (Object x : b) {} } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var boxes = result.effects().stream().filter(e -> e.reason().equals("boxing allocation unknown")).toList();
        assertEquals(3, boxes.size());
        assertTrue(boxes.stream().allMatch(e -> e.syntax().startsWith("for (")));
        assertEquals(0, result.effects().stream().filter(e -> e.reason().equals("implicit iterator call effects unknown")).count());
    }
    @Test void flagsAssertionsAsPotentialImplicitConstruction() throws Exception {
        Path source = dir.resolve("Assertions.java");
        String text = "class Assertions { void f(boolean ok) { assert ok; assert ok : message(); assert true; } String message() { return \"bad\"; } }";
        Files.writeString(source, text);
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        var assertions = result.effects().stream().filter(e -> e.reason().equals("assertion failure allocation and constructor effects unknown")).toList();
        assertEquals(3, assertions.size());
        assertEquals("assert ok;", text.substring((int) assertions.get(0).startOffset(), (int) assertions.get(0).endOffset()));
        assertEquals(1, result.effects().stream().filter(e -> e.reason().equals("unknown call effects")).count());
    }
    @Test void flagsImplicitIteratorAndResourceCloseCalls() throws Exception {
        Path source = dir.resolve("ImplicitCalls.java");
        Files.writeString(source, "class ImplicitCalls { void f(Iterable<String> values, String[] array, AutoCloseable a, AutoCloseable b) throws Exception { for (String x : values) {} for (String x : array) {} try (a; b) {} try {} finally {} } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertEquals(1, result.effects().stream().filter(e -> e.reason().equals("implicit iterator call effects unknown")).count());
        assertEquals(2, result.effects().stream().filter(e -> e.reason().equals("implicit resource close effects unknown")).count());
    }
    @Test void flagsBoxedUpdatesAndStringCompoundConcatenation() throws Exception {
        Path source = dir.resolve("Updates.java");
        Files.writeString(source, "class Updates { void f(Integer boxed, int primitive, String text) { boxed++; --boxed; boxed += 2; primitive++; primitive += 2; text += primitive; } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertEquals(3, result.effects().stream().filter(e -> e.reason().equals("boxing allocation unknown")).count());
        assertEquals(1, result.effects().stream().filter(e -> e.reason().equals("string concatenation allocation unknown")).count());
    }
    @Test void rejectsEmptyClasspathAndModulePathEntries() throws Exception {
        Path source = dir.resolve("Empty.java");
        Files.writeString(source, "class Empty {} ");
        var output = new java.io.ByteArrayOutputStream();
        var errors = new java.io.ByteArrayOutputStream();
        try (var out = new java.io.PrintStream(output); var err = new java.io.PrintStream(errors)) {
            for (String option : java.util.List.of("--classpath=" + dir + java.io.File.pathSeparator,
                    "--modulepath=" + java.io.File.pathSeparator + dir)) {
                errors.reset();
                assertEquals(1, JavaSourceAudit.run(new String[]{option, source.toString()}, out, err));
                assertTrue(errors.toString().contains("path list must not contain empty entries"));
            }
        }
    }
    @Test void identicalAllocationsOnSameLineHaveDistinctSourceOffsets() throws Exception {
        Path source = dir.resolve("SameLine.java");
        String text = "class SameLine { Object a = new Object(), b = new Object(); }";
        Files.writeString(source, text);
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(2, result.allocations().size());
        var first = result.allocations().get(0);
        var second = result.allocations().get(1);
        assertEquals(first.line(), second.line());
        assertTrue(first.startOffset() < second.startOffset());
        assertEquals("new Object()", text.substring((int) first.startOffset(), (int) first.endOffset()));
        assertEquals("new Object()", text.substring((int) second.startOffset(), (int) second.endOffset()));
    }
    @Test void flagsBoxingInReferenceArrayInitializers() throws Exception {
        Path source = dir.resolve("ArrayBoxing.java");
        Files.writeString(source, "class ArrayBoxing { void f(int n) { Object[] a = { n, 2, \"x\" }; int[] b = { n, 2 }; Integer[] c = new Integer[]{ n }; } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(3, result.effects().stream().filter(e -> e.reason().equals("boxing allocation unknown")).count());
    }
    @Test void resolvesRequiredModuleFromModulePath() throws Exception {
        Path moduleSource = Files.createDirectory(dir.resolve("module-source"));
        Path moduleInfo = moduleSource.resolve("module-info.java");
        Path api = moduleSource.resolve("Api.java");
        Files.writeString(moduleInfo, "module dep.module { exports dep.api; }");
        Files.writeString(api, "package dep.api; public class Api {} ");
        Path modules = Files.createDirectory(dir.resolve("modules"));
        Path compiled = Files.createDirectory(modules.resolve("dep.module"));
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-d", compiled.toString(), moduleInfo.toString(), api.toString()));
        Path app = Files.createDirectory(dir.resolve("app"));
        Path appInfo = app.resolve("module-info.java");
        Path source = app.resolve("Use.java");
        Files.writeString(appInfo, "module app.module { requires dep.module; }");
        Files.writeString(source, "package app; class Use { dep.api.Api value = new dep.api.Api(); }");
        assertFalse(JavaSourceAudit.scan(java.util.List.of(appInfo, source)).errors().isEmpty());
        var result = JavaSourceAudit.scan(java.util.List.of(appInfo, source), null, java.util.List.of(modules));
        assertTrue(result.errors().isEmpty(), result.errors().toString());
        assertEquals(1, result.allocations().size());
    }
    @Test void resolvesDependencyFromExplicitClasspath() throws Exception {
        Path dependency = dir.resolve("Dependency.java");
        Path classes = Files.createDirectory(dir.resolve("classes"));
        Files.writeString(dependency, "package lib; public class Dependency {} ");
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-d", classes.toString(), dependency.toString()));
        Path source = dir.resolve("UsesDependency.java");
        Files.writeString(source, "class UsesDependency { lib.Dependency x = new lib.Dependency(); }");
        assertFalse(JavaSourceAudit.scan(source).errors().isEmpty());
        var result = JavaSourceAudit.scan(java.util.List.of(source), java.util.List.of(classes));
        assertTrue(result.errors().isEmpty());
        assertEquals(1, result.allocations().size());
    }
    @Test void resolvesMultipleSourceFilesTogether() throws Exception {
        Path first = dir.resolve("First.java");
        Path second = dir.resolve("Second.java");
        Files.writeString(first, "class First { Second f() { return new Second(); } }");
        Files.writeString(second, "class Second { Object x = new Object(); }");
        var result = JavaSourceAudit.scan(java.util.List.of(first, second));
        assertTrue(result.errors().isEmpty());
        assertEquals(2, result.allocations().size());
        assertTrue(result.allocations().stream().anyMatch(a -> a.file().endsWith("Second.java")));
    }
    @Test void rejectsEmptySourceList() {
        assertThrows(IllegalArgumentException.class, () -> JavaSourceAudit.scan(java.util.List.of()));
    }
    @Test void detectsExplicitObjectsAndArrays() throws Exception {
        Path source = dir.resolve("Example.java");
        Files.writeString(source, "class Example {\n Object a = new Object();\n int[] b = new int[2];\n}");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(2, result.allocations().size());
        assertEquals(2, result.allocations().get(0).line());
        assertEquals(3, result.allocations().get(1).line());
        assertTrue(result.allocations().stream().allMatch(a -> a.classification().equals("unresolved")));
        assertEquals(1, result.effects().stream().filter(e -> e.reason().equals("unknown constructor effects")).count());
    }
    @Test void reportsInvalidJava() throws Exception {
        Path source = dir.resolve("Broken.java");
        Files.writeString(source, "class Broken { Missing value; }");
        assertFalse(JavaSourceAudit.scan(source).errors().isEmpty());
    }
    @Test void flagsUnknownCallsAndLambdaWithoutInventingAllocations() throws Exception {
        Path source = dir.resolve("Effects.java");
        Files.writeString(source, "class Effects { void f() { Runnable r = () -> System.gc(); r.run(); } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertTrue(result.allocations().isEmpty());
        assertEquals(3, result.effects().size());
        assertTrue(result.effects().stream().anyMatch(e -> e.reason().contains("lambda")));
        assertEquals(2, result.effects().stream().filter(e -> e.reason().contains("call")).count());
    }
    @Test void identifiesStringConcatenationWithoutFlaggingIntegerAddition() throws Exception {
        Path source = dir.resolve("Concat.java");
        Files.writeString(source, "class Concat { String f(int x) { return \"v=\" + x; } int g(int x) { return x + 1; } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(1, result.effects().stream().filter(e -> e.reason().contains("concatenation")).count());
    }
    @Test void flagsVarargsCallsConservatively() throws Exception {
        Path source = dir.resolve("Varargs.java");
        Files.writeString(source, "class Varargs { void f(String... x) {} void g(String[] a) { f(); f(\"x\"); f(a); } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(2, result.effects().stream().filter(e -> e.reason().contains("varargs")).count());
    }
    @Test void flagsVarargsConstructorsAndIgnoresOrdinaryConstructors() throws Exception {
        Path source = dir.resolve("Constructors.java");
        Files.writeString(source, "class Constructors { Constructors(String... s) {} void f(String[] a) { new Constructors(); new Constructors(\"x\"); new Constructors(a); new Object(); } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(4, result.allocations().size());
        assertEquals(4, result.effects().stream().filter(e -> e.reason().equals("unknown constructor effects")).count());
        assertEquals(2, result.effects().stream().filter(e -> e.reason().contains("varargs constructor")).count());
    }
    @Test void conservativelyKeepsVarargsWarningForNullAndSubtypeArray() throws Exception {
        Path source = dir.resolve("Uncertain.java");
        Files.writeString(source, "class Uncertain { void f(Object... x) {} void g(String[] a) { f((Object[])null); f(a); } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(1, result.effects().stream().filter(e -> e.reason().contains("varargs")).count());
    }
    @Test void flagsBoxingInInitializersAndAssignments() throws Exception {
        Path source = dir.resolve("Boxing.java");
        Files.writeString(source, "class Boxing { void f(int n) { Integer a = n; Object b = n; int c = n; a = n; a = Integer.valueOf(n); } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(3, result.effects().stream().filter(e -> e.reason().contains("boxing")).count());
    }
    @Test void flagsBoxingOnMethodReturnsWithoutUsingEnclosingMethodForLambda() throws Exception {
        Path source = dir.resolve("Returns.java");
        Files.writeString(source, "class Returns { Integer f(int n) { return n; } Object g() { return 1; } int h() { return 1; } Object lambda() { java.util.function.IntSupplier x = () -> { return 1; }; return x; } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(2, result.effects().stream().filter(e -> e.reason().equals("boxing allocation unknown")).count());
    }
    @Test void flagsBoxingInFixedMethodArguments() throws Exception {
        Path source = dir.resolve("Arguments.java");
        Files.writeString(source, "class Arguments { void take(Object x, int y) {} void f(int n) { take(n, n); take(Integer.valueOf(n), n); } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(1, result.effects().stream().filter(e -> e.reason().contains("boxing")).count());
    }
    @Test void flagsConstructorBoxingWithOverloadsAndGenerics() throws Exception {
        Path source = dir.resolve("ConstructorBoxing.java");
        Files.writeString(source, "class ConstructorBoxing<T> { ConstructorBoxing(T x) {} static class C { C(int n) {} C(Object n, int x) {} } void f(int n) { new C(n); new C(n, n); new ConstructorBoxing<Integer>(n); } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(2, result.effects().stream().filter(e -> e.reason().contains("boxing")).count());
    }
    @Test void flagsOnlyPrimitiveElementsForReferenceVarargs() throws Exception {
        Path source = dir.resolve("VarargBoxing.java");
        Files.writeString(source, "class VarargBoxing { VarargBoxing(Object... x) {} void f(Object... x) {} void p(int... x) {} void g(int n, Object[] a) { f(n, 2); f(a); p(n); new VarargBoxing(n); new VarargBoxing(a); } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(3, result.effects().stream().filter(e -> e.reason().contains("boxing")).count());
    }
    @Test void identifiesCastAndConditionalBoxing() throws Exception {
        Path source = dir.resolve("Expressions.java");
        Files.writeString(source, "class Expressions { Object f(boolean b, int n, Object x) { Object a = (Object)n; int k = (int)n; return b ? n : x; } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(2, result.effects().stream().filter(e -> e.reason().contains("boxing")).count());
    }
    @Test void flagsPrimitiveLambdaResultsAsUnresolvedWithoutClaimingBoxing() throws Exception {
        Path source = dir.resolve("LambdaReturns.java");
        Files.writeString(source, "class LambdaReturns { void f() { java.util.function.Supplier<Integer> a = () -> 1; java.util.function.IntSupplier b = () -> { return 2; }; java.util.function.Supplier<String> c = () -> \"ok\"; } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(1, result.effects().stream().filter(e -> e.reason().equals("boxing allocation unknown")).count());
        assertEquals(0, result.effects().stream().filter(e -> e.reason().equals("lambda return boxing unresolved")).count());
    }
}
