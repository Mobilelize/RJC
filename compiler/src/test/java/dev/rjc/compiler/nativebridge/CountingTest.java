package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Which programs count their objects for one thread (Counting), and which methods borrow them (Lending). */
class CountingTest {
    private static final String POINT = "static class P { int v; P next; P(int v) { this.v = v; } } ";

    @TempDir Path directory;

    /** What one call makes stays in its thread. */
    @ParameterizedTest @ValueSource(strings = {
            POINT + "public static int f(int x) { P p = new P(x); p.next = new P(2); return p.v + p.next.v; }",
            POINT + "static int made; static double part = 1.5; public static int f(int x) { made++; part *= 2; return new P(x).v + made; }",
            "public static int f(int x) { List<Integer> a = new ArrayList<>(), b = a; b.add(x); Map<String, List<Integer>> m = new HashMap<>(); m.put(\"a\", a); return m.get(\"a\").size(); }",
    })
    void oneThread(String members) throws Exception {
        assertEquals("alone", form(members));
    }

    /** What the next call finds again may be used by another thread. */
    @ParameterizedTest @ValueSource(strings = {
            POINT + "static P last; public static int f(int x) { P old = last; last = new P(x); return old == null ? 0 : old.v; }",
            POINT + "static final List<P> ALL = new ArrayList<>(); public static int f(int x) { ALL.add(new P(x)); return ALL.size(); }",
            "static final Map<String, Integer> COUNTS = new HashMap<>(); public static int f(int x) { COUNTS.merge(\"a\", x, Integer::sum); return COUNTS.get(\"a\"); }",
    })
    void severalThreads(String members) throws Exception {
        assertEquals("sync", form(members));
    }

    /** rustc does not see that Java may use a native object in several threads. Only names known to hold no counter are taken for plain. */
    @Test void fieldsOfNativeObjects() {
        assertTrue(Counting.alone("\npub struct RjcObject {\n    count: i32,\n    names: RjcList<i32>,\n    text: String,\n}\n"));
        assertTrue(Counting.alone("\npub struct RjcObject {\n    at: RjcRecord0,\n}\nstruct RjcRecord0 {\n    x: i32,\n}\n"));
        for (String type : new String[] {"RjcRef<RjcClass0>", "RjcBox<RjcRef<RjcClass0>>", "RjcList<RjcShared<RjcList<i32>>>", "RjcMap<i32, i32>", "RjcText", "RjcFarBack<i32>", "RjcLater", "Box<dyn Fn(i32) -> i32>"}) {
            assertFalse(Counting.alone("\npub struct RjcObject1 {\n    count: i32,\n    held: " + type + ",\n}\n"), type);
        }
        assertFalse(Counting.alone("\npub struct RjcObject {\n    at: RjcRecord0,\n}\nstruct RjcRecord0 {\n    name: RjcText,\n}\n"));
        assertFalse(Counting.alone("\npub struct RjcObject<T>(T);\n"), "a form that is not read");
        assertFalse(Counting.alone("fn f() { std::thread::spawn(|| {}); }"));
    }

    /** std::io::Error::new asks for Send, whatever the objects of the program are. */
    @Test void boundsOfRustStay() {
        var program = new StringBuilder(RustSources.text("java_list") + RustSources.text("java_map") + RustSources.text("java_queue") + RustSources.text("java_ref") + "fn made<E: Into<Box<dyn std::error::Error + Send + Sync>>>(error: E) {}\n");
        Counting.write(program);
        String rust = program.substring(0, program.indexOf("mod rjc_sync {"));
        assertEquals(rust.indexOf("+ Send + Sync"), rust.lastIndexOf("+ Send + Sync"), "only the bound of made is left");
        assertTrue(rust.contains("std::error::Error + Send + Sync"));
    }

    /** A method that only looks at an object borrows it, one that assigns the parameter has its own. */
    @Test void onlyReadersBorrow() throws Exception {
        // They call themselves, so that they stay methods and are not expanded where they are used.
        String rust = rust(POINT + "static int look(P p, int n) { return n == 0 ? p.v : look(p, n - 1) + 1; }"
                + " static int walk(P p, int n) { int sum = n > 0 ? walk(p, n - 1) : 0; while (p != null) { sum += p.v; p = p.next; } return sum; }"
                + " static int maybe(P p, int n) { return p == null ? 0 : n == 0 ? p.v : maybe(p, n - 1) + 1; }"
                + " public static int f(int x) { P p = new P(x); return look(p, 2) + walk(p, 2) + maybe(p, 2) + maybe(p.next, 2); }");
        assertTrue(rust.contains("(arg0: &RjcRef<RjcClass"), rust);
        assertTrue(rust.contains("(arg0: RjcBox<&RjcRef<RjcClass"), rust);
        assertTrue(rust.contains("(arg0: &mut RjcBox<RjcRef<RjcClass"), rust);
    }

    private String form(String members) throws Exception {
        String rust = rust(members);
        boolean alone = rust.contains("std::rc::Rc as Arc"), sync = rust.contains("pub use std::sync::{atomic, Arc");
        return alone == sync ? "neither" : alone ? "alone" : "sync";
    }

    private String rust(String members) throws Exception {
        Path source = Files.writeString(directory.resolve("K.java"), "import java.util.*;\npublic final class K {\n" + members + "\n}\n");
        return SameProgram.translated(source, directory);
    }
}
