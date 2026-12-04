package dev.rjc.compiler.frontend;

import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class JavaSourceAuditTest {
    @TempDir Path dir;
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
