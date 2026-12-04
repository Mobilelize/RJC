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
        assertEquals(2, result.effects().stream().filter(e -> e.reason().contains("varargs constructor")).count());
    }
    @Test void conservativelyKeepsVarargsWarningForNullAndSubtypeArray() throws Exception {
        Path source = dir.resolve("Uncertain.java");
        Files.writeString(source, "class Uncertain { void f(Object... x) {} void g(String[] a) { f((Object[])null); f(a); } }");
        var result = JavaSourceAudit.scan(source);
        assertTrue(result.errors().isEmpty());
        assertEquals(1, result.effects().stream().filter(e -> e.reason().contains("varargs")).count());
    }
}
