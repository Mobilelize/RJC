package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.bridge.NativeTarget;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** A Rust file that Java calls: which functions are read and which are refused, and the example, run on both boundaries. */
class RustFileTest {
    private static final Path EXAMPLE = Path.of(System.getProperty("rjc.projectRoot"), "examples", "rust-file", "demo", "rustfile");

    @TempDir Path directory;

    private RustFile read(String rust) throws Exception {
        return RustFile.read(Files.writeString(directory.resolve("some_file.rs"), rust), List.of());
    }

    @Test
    void onlyPublicFunctionsOfTheFileAreRead() throws Exception {
        var file = read("""
                #![allow(unused)]
                /* pub fn a() {} /* nested */ pub fn b() {} */
                // pub fn c() {}
                const TEXT: &str = "} pub fn d() {} \\" {";
                const RAW: &str = r#"pub fn e() {} "}" {"#;
                const BRACE: char = '{';
                const QUOTE: char = '\\'';
                const WIDE: char = '\u00e9';
                static BYTES: &[u8] = b"{\\"";
                pub(crate) fn f<'a>(x: &'a str) -> &'a str { x }
                fn g() {}
                pub struct S { pub h: i32 }
                impl S { pub fn i(&self) -> u32 { 0 } }
                mod inner { pub fn j(x: u32) {} }
                #[inline]
                pub const fn two_words(mut first_one: i32, _: i64, class: bool) -> i32 { first_one }
                pub fn last(#[allow(unused)] values: &mut [ i16 ], ) where {}
                """);
        assertEquals("SomeFile", file.className);
        assertEquals("twoWords(firstOne,arg1,arg2) last(values) sI(self)", file.functions.stream().map(function -> function.javaName()
                + function.parameters().stream().map(parameter -> parameter.name()).collect(Collectors.joining(",", "(", ")")))
                .collect(Collectors.joining(" ")));
        assertEquals(16, file.functions.get(0).line());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
            "pub fn f(x: u128) {} | a parameter of f has the type u128",
            "pub fn f(x: &'static str) {} | has the type &'static str",
            "pub fn f(x: &mut [char]) {} | has the type &mut [char]",
            "pub fn f() -> Option<Vec<u128>> { None } | f returns Option<Vec<u128>>",
            "pub fn f() -> Result<u128, String> { Ok(1) } | f returns u128",
            "pub fn f() -> (i32, i32, u8, u8, u8) { todo!() } | f returns (i32,i32,u8,u8,u8)",
            "pub fn f(x: impl Fn(i32) -> i32) {} | has the type",
            "pub fn f<T>(x: T) {} | f is generic",
            "pub unsafe fn f() {} | Java cannot promise",
            "pub async fn f() {} | pub async fn f",
            "pub extern \"C\" fn f() {} | pub extern fn f",
            "pub fn new() {} | new is taken in Java",
            "pub fn to_string() {} | toString is taken in Java",
            "pub fn a_b() {} pub fn aB() {} | two functions would have the Java name aB",
                        "fn f() {} | no pub fn",
            "pub fn f() { | a bracket is not closed",
            "pub struct S { pub a: i32 } pub fn f(x: &mut S) {} | has the type &mut S",
            "struct S { pub a: i32 } pub fn f(x: S) {} | struct S is not pub",
            "pub struct S { a: i32 } pub fn f(x: Vec<S>) {} | S is an object in Java, which is a parameter or result, or in an Option or Result, and not in another value",
            "pub struct S { a: i32 } pub fn f(x: &[S]) {} | S is an object in Java",
            "pub struct S { a: i32 } pub fn f(x: &S) -> &S { x } | f lends a S to its caller",
            "pub struct S { a: i32 } pub fn f(x: &S) -> Option<&S> { None } | f lends a S to its caller",
            "pub struct S<T> { pub a: T } pub fn f(x: &[S]) {} | struct S has lifetimes or type parameters",
            "pub fn f(x: std::collections::HashMap<Vec<u8>, i32>) {} | Java does not compare arrays",
            "const N: usize = 2 + 1; pub fn f(x: [u8; N]) {} | has the type [u8;N]",
            "pub struct HashMap<K, V> { pub k: K, pub v: V } pub fn f(x: HashMap<i32, i32>) {} | has the type HashMap<i32,i32>",
            "pub struct S { pub a: T } pub struct T { pub b: S } pub fn f(x: S) {} | struct S holds itself",
            "pub struct S { pub class: i32 } pub fn f(x: S) {} | class is taken in Java",
            "pub struct S { pub a_b: i32, pub aB: i32 } pub fn f(x: S) {} | two fields of S would have the Java name aB",
            "pub struct Integer { pub a: i32 } pub fn f(x: Integer) {} | Integer is taken in Java",
            "pub struct SomeFile { pub a: i32 } pub fn f(x: SomeFile) {} | SomeFile is taken in Java",
            "pub struct S { pub a: char } pub fn f(x: &mut [S]) {} | S has a char or usize in it",
            "mod m { pub struct S { pub a: i32 } } pub fn f(x: S) {} | has the type S",
            "pub enum E { E(i32), B } pub fn f(x: E) {} | the value E of E has no Java name of its own",
            "pub struct C { pub a: i32 } pub enum E { C(C) } pub fn f() -> E { todo!() } | the value C of E has the name of a type",
            "pub enum E {} pub fn f(x: &E) {} | enum E has no values",
            "pub enum E { AB, Ab } pub fn f(x: E) {} | the value Ab of E has no Java name of its own: AB",
            "enum E { A } pub fn f(x: E) {} | enum E is not pub",
            "pub enum E { A } pub fn f(x: &mut E) {} | has the type &mut E",
            "pub struct S { pub a: String } pub fn f(x: &mut [S]) {} | has the type &mut [S]",
            "pub struct S { pub a: i32 } mod m { pub struct S { pub b: i32 } } use m::S as T; pub fn f(x: S, y: T) {} | there are two types with the name S",
            "mod m { pub(crate) struct S { pub a: i32 } } use m::S; pub fn f(x: S) {} | need pub, not pub(crate)",
            "use a::*; mod a { pub use super::*; } pub fn f(x: Lost) {} | has the type Lost",
            "} pub fn f() {} | a bracket is closed that was not opened"})
    void whatJavaCannotCallIsRefusedWithAReason(String rust, String reason) {
        var refused = assertThrows(UnsupportedJava.class, () -> read(rust));
        assertTrue(refused.getMessage().contains(reason) && refused.getMessage().contains("some_file.rs"), refused.getMessage());
    }

    /** The records of the structs that functions name, and of those in their fields; other structs are Rust's own. */
    @Test
    void structsBecomeRecords() throws Exception {
        var file = read("""
                /// Text
                #[derive(Clone)] #[repr(C)]
                pub struct Deep { #[allow(unused)] pub first_one: u8, pub b: char }
                pub struct Unused { x: std::collections::HashMap<String, i32> }
                pub struct Outer { pub deep: Deep, pub size: usize, }
                pub fn f(x: &[Outer]) -> Option<u16> { None }
                """);
        assertEquals(java.util.Set.of("Deep", "Outer"), file.records(true).keySet());
        assertEquals(java.util.Set.of(), file.records(false).keySet());
        assertFalse(file.isCrate());
        assertTrue(file.records(true).get("Deep").contains("public record Deep(byte firstOne, int b) {}"), file.records(true).get("Deep"));
        assertTrue(file.records(true).get("Outer").contains("public record Outer(Deep deep, long size) {}"), file.records(true).get("Outer"));
    }

    /** Where a name can come from, and the functions that a module of the source gives. */
    @Test
    void namesAreFoundThroughModules() throws Exception {
        var file = read("""
                mod shapes { pub mod round { pub struct Ball { pub size: f32, pub kind: super::Kind } pub fn roll(x: &Ball) {} pub(crate) fn hidden() {} pub fn spin() {} }
                    #[derive(Clone)] pub enum Kind { #[default] Soft, HardAsStone = 1 << 4, } pub use round::Ball as Sphere; }
                use shapes::{self as forms, round::{self, *}};
                pub use shapes::round::roll as push;
                pub use self::shapes::round::*;
                pub fn a(x: Ball, y: forms::Kind) -> Vec<crate::shapes::Sphere> { vec![] }
                pub fn b<'a, 'b: 'a>(x: &'a round::Ball, y: &'b str) -> &'a str { "" }
                """);
        assertEquals("a b push roll spin", file.functions.stream().map(RustFile.Function::javaName).collect(Collectors.joining(" ")));
        assertTrue(file.isCrate());
        assertTrue(file.records(false).get("Kind").contains("public enum Kind { SOFT, HARD_AS_STONE }"), file.records(false).get("Kind"));
        assertTrue(file.records(false).get("Ball").contains("public record Ball(float size, Kind kind) {}"), file.records(false).get("Ball"));
        assertTrue(file.names().contains("pub use crate::shapes::round::Ball;"), file.names());
    }

    @Test
    void theClassIsInThePackageOfTheJavaFilesBesideIt() throws Exception {
        Path rust = Files.writeString(directory.resolve("near.rs"), "pub fn f() {}");
        Path app = Files.writeString(directory.resolve("App.java"), "/** x */\npackage some.where;\nclass App {}");
        Path far = Files.writeString(Files.createDirectory(directory.resolve("far")).resolve("Far.java"), "package far;\nclass Far {}");
        assertEquals("some.where", RustFile.read(rust, List.of(app, far)).packageName);
        Path other = Files.writeString(directory.resolve("Other.java"), "class Other {}");
        assertThrows(UnsupportedJava.class, () -> RustFile.read(rust, List.of(app, other)));
    }

    /** rustc reads the user's file itself, so its message names the place there. */
    @Test
    void anErrorInTheFileNamesItsLine() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        Path rust = Files.writeString(directory.resolve("wrong.rs"), "pub fn f() -> i32 {\n    \"text\"\n}\n");
        var failed = assertThrows(IllegalStateException.class, () -> build(rust, "", List.of(), NativeJarPackager.FFM));
        assertTrue(failed.getMessage().contains("wrong.rs:2:5") && failed.getMessage().contains("mismatched types"), failed.getMessage());
        assertFalse(failed.getMessage().contains("warning"), failed.getMessage());
    }

    /** A JAR goes to others: no library in it names a folder of the computer that built it, which has the name of its user. */
    @Test
    void aLibraryNamesNoFolderOfItsBuilder() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        String body = "(values: &[i32], text: &str) -> String { let mut all: Vec<String> = values.iter().map(|v| (v / values[0]).to_string()).collect(); all.sort(); all.insert(1, text[1..].to_string()); all.join(\",\") }\n";
        Path alone = Files.writeString(directory.resolve("alone.rs"), "pub fn f" + body);
        Files.writeString(directory.resolve("deep.rs"), "pub fn g" + body);
        Path several = Files.writeString(directory.resolve("several.rs"), "mod deep;\npub use deep::g;\n");
        for (Path rust : List.of(alone, several)) {
            try (var jar = new java.util.jar.JarFile(build(rust, "", List.of(), NativeJarPackager.JNI).toFile())) {
                int libraries = 0;
                for (var entry : jar.stream().filter(entry -> !entry.isDirectory() && entry.getName().startsWith("META-INF/rjc/native/")).toList()) {
                    String bytes = new String(jar.getInputStream(entry).readAllBytes(), StandardCharsets.ISO_8859_1).replace('\\', '/');
                    for (Path folder : List.of(Path.of(System.getProperty("user.home")), directory, Path.of(System.getProperty("java.io.tmpdir")))) {
                        int at = bytes.indexOf(folder.toString().replace('\\', '/'));
                        assertTrue(at < 0, () -> entry.getName() + " names " + bytes.substring(at, Math.min(bytes.length(), at + 200)));
                    }
                    if (bytes.contains(rust == alone ? "alone.rs" : "deep.rs")) libraries++;
                }
                assertTrue(libraries > 0, "the places are still there, by the names of the files");
            }
        }
    }

    /** The user's crate is compiled from a copy; the message has the user's file. */
    @Test
    void anErrorInAModuleNamesItsFile() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        Path rust = Files.writeString(directory.resolve("outer.rs"), "mod inner;\npub fn f() -> i32 { inner::g() }\n");
        var lost = assertThrows(IllegalStateException.class, () -> build(rust, "", List.of(), NativeJarPackager.FFM));
        assertTrue(lost.getMessage().contains("file not found for module `inner`"), lost.getMessage());
        Path inner = Files.writeString(directory.resolve("inner.rs"), "\npub fn g() -> i32 { \"text\" }\n");
        var failed = assertThrows(IllegalStateException.class, () -> build(rust, "", List.of(), NativeJarPackager.FFM));
        assertTrue(failed.getMessage().contains(inner + ":2:21") && !failed.getMessage().contains("warning"), failed.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {NativeJarPackager.FFM, NativeJarPackager.JNI})
    void enumsWithFieldsMethodsMapsAndTuples(String boundary) throws Exception {
        Path market = EXAMPLE.resolveSibling("market");
        assertEquals("""
                Zo\u00eb {apples=Money[value=40], bread=Money[value=3]} Money[value=43] [0.5, 1.5]
                {APPLE=2} Zo\u00eb RED_PLUM
                {apples=Money[value=40]} Some[value=Money[value=3]] 2
                {} true Card[number=7, limit=100]
                RustException: Split(Card { number: "12", limit: 10 }, Cash) does not cover 43
                card 12
                Cash[]
                5.0 10.0 Point[x=4.0, y=2.0]
                {a=1, b=2} 5 [2]
                Some[value=Tuple2[_0=1.0, _1=5.0]] None[]
                RED_PLUM [3, 2, 1]
                IllegalArgumentException: an array of 3 elements is needed, not of 2
                NullPointerException: a Payment is null""", run(build(market.resolve("market.rs"), "demo.market.MarketApp",
                List.of(market.resolve("MarketApp.java")), boundary)));
    }

    /** Which methods a type gets, and what is said about those it does not get. */
    @Test
    void methodsOfPublicTypes() throws Exception {
        var file = read("""
                mod inner {
                    pub struct Ball<> { pub x: i32 }
                }
                mod size { impl super::Ball { pub fn wide(&self) -> bool { true } #[cfg(windows)] pub fn left(&self) {} pub(crate) fn hidden(&self) {} } }
                #[derive(Clone)] pub struct Ball { pub x: i32, pub y: Option<Box<Self>> }
                pub struct Lone { pub x: i64 }
                pub struct Shut { x: i64 }
                struct Own { pub x: i64 }
                impl Lone { pub fn new() -> Self { Lone { x: 1 } } pub fn x(&self) -> i64 { self.x } pub fn to_string(self) -> String { String::new() } }
                impl Shut { pub fn new() -> Self { Shut { x: 1 } } }
                impl Own { pub fn new() -> Self { Own { x: 1 } } }
                impl Clone for Lone { fn clone(&self) -> Self { Lone { x: 1 } } }
                impl Ball {
                    const MOST: i32 = 3;
                    pub fn kick(&mut self, others: &[f64]) -> Result<u8, String> { Ok(1) }
                    pub fn lend(&mut self) -> &i32 { &self.x }
                    pub fn each(&self, work: impl Fn(i32)) {}
                    pub fn shared(self: std::rc::Rc<Self>) {}
                    pub const fn none() -> Option<Self> { None }
                }
                pub fn ball() -> Ball { todo!() }
                """);
        assertEquals("ball ballKick ballNone ballWide loneNew loneX loneToString shutNew", file.functions.stream().map(RustFile.Function::javaName).collect(Collectors.joining(" ")));
        var records = new java.util.LinkedHashMap<>(file.records(false));
        records.putAll(file.records(true));
        assertEquals(java.util.Set.of("Ball", "Lone", "Shut"), records.keySet());
        String ball = records.get("Ball"), lone = records.get("Lone");
        assertTrue(ball.contains("public record Ball(int x, dev.rjc.rust.core.option.Option<Ball> y) {\n") && ball.contains("public boolean wide() {\n        return SomeFile.ballWide(this);")
                && ball.contains("public dev.rjc.rust.primitive.Tuple2<Ball, Byte> kick(double[] others) {") && ball.contains("public static dev.rjc.rust.core.option.Option<Ball> none() {"), ball);
        assertTrue(lone.contains("public static Lone of() {") && !lone.contains("long x() {") && !lone.contains("toString"), lone);
        assertEquals("", file.missing("cannot find symbol: method kicked()"));
        assertEquals("", file.missing("incompatible types: lend"));
        assertTrue(file.missing("cannot find symbol: method lend()").contains("lend changes its Ball and returns a part of it, borrowed"), file.missing("cannot find symbol: method lend()"));
        assertTrue(file.missing("cannot find symbol: method ballEach()").contains("has the type impl"), file.missing("cannot find symbol: method ballEach()"));
        assertTrue(file.missing("cannot find symbol: method shared()").contains("takes self as another type"));
        assertTrue(file.missing("constructor Shut in class Shut cannot be applied to given types").contains("a field of Shut is not pub. So Shut is an object in Java"));
    }

    /** What makes a type an object, and what its class has. */
    @Test
    void typesThatStayInRust() throws Exception {
        var file = read("""
                pub struct Unit;
                pub struct Half(pub i32, i32);
                pub struct Shared { pub a: std::rc::Rc<i32>, pub b: Inner }
                pub struct Inner { pub c: i32 }
                pub struct Outer { pub d: Unit }
                pub struct Near { pub(crate) e: i32 }
                pub enum Either { One(Half), Two }
                impl Unit { pub fn new() -> Self { Unit } pub fn close(&self) {} pub fn next(&mut self) -> Result<&mut Self, String> { Ok(self) } pub fn end(self, other: &Half) {} }
                pub fn f(a: &Unit, b: &mut Half, c: Shared, d: Outer, e: &Near) -> Option<Either> { None }
                """);
        var types = file.records(false);
        assertEquals("Unit Half Shared Outer Near Either", String.join(" ", types.keySet()));
        assertEquals(java.util.Set.of(), file.records(true).keySet());
        for (String type : types.values()) assertTrue(type.contains(" implements AutoCloseable {"), type);
        String unit = types.get("Unit"), java = file.java();
        assertTrue(unit.contains("public static Unit of() {") && unit.contains("public Unit next() {") && unit.contains("public void end(Half other) {") && unit.split("void close").length == 2, unit);
        assertTrue(java.contains("public static void unitClose(Unit self)") && java.contains("finally { self.rjc.taken(); other.rjc.done(); }"), java);
    }

    /** Aliases and constants of the source, also of another module, whose names mean something else here. */
    @Test
    void aliasesAreFollowed() throws Exception {
        var file = read("""
                use std::collections::HashMap as Map;
                mod ids { use std::collections::BTreeMap; pub struct Mark { pub id: Id } pub type Id = u32; pub const SIDES: usize = 1_0usize; pub type Marks<K> = BTreeMap<K, Mark>;
                    pub type Result<T, E = i32> = std::result::Result<T, E>; pub type Row<T> = [T; SIDES]; }
                struct Mark;
                type Pair<'a, A, B> = (B, A);
                type Text<'a> = &'a str;
                type Answer<T> = Result<T, String>;
                pub fn f(a: ids::Id, b: Text, c: &Map<String, ids::Id>) -> Answer<Pair<i64, ids::Marks<ids::Id>>> { todo!() }
                pub fn g(a: ids::Row<f64>) -> Vec<Text<'static>> { vec![] }
                """);
        String java = file.java();
        assertTrue(java.contains("public static dev.rjc.rust.primitive.Tuple2<java.util.Map<Integer, Mark>, Long> f(int a, String b, java.util.Map<String, Integer> c)"), java);
        assertTrue(java.contains("public static String[] g(double[] a)"), java);
    }

    @ParameterizedTest
    @ValueSource(strings = {NativeJarPackager.FFM, NativeJarPackager.JNI})
    void objectsWhoseFieldsStayInRust(String boundary) throws Exception {
        Path bank = EXAMPLE.resolveSibling("bank");
        assertEquals("""
                Ann 42 [30, 12] None[] [42, 42, 42]
                2 90 false false 93
                RustException: Ann has only 2
                IllegalArgumentException: a native object is passed twice to one native call
                NullPointerException: reason
                Panic: the money is gone
                0 None[] 2
                Bob 95 2
                IllegalStateException: the native object is closed
                IllegalArgumentException: a native object is passed twice to one native call
                a native object is used only by the thread that created it
                IllegalStateException: the native object is closed
                2 0
                RustException: no such ticket
                0""", run(build(bank.resolve("bank.rs"), "demo.bank.BankApp", List.of(bank.resolve("BankApp.java")), boundary)));
    }

    /** An argument that cannot be made gives no object away, and a value that is not Send is freed by no other thread. */
    @Test
    void objectsAreFreedOnce() throws Exception {
        Path rust = Files.writeString(directory.resolve("holds.rs"), """
                use std::sync::atomic::{AtomicI32, Ordering::SeqCst};
                static DROPS: AtomicI32 = AtomicI32::new(0);
                pub fn drops() -> i32 { DROPS.load(SeqCst) }
                pub struct Own { at: std::rc::Rc<i32> }
                impl Own { pub fn new() -> Self { Own { at: 5.into() } } pub fn at(&self) -> i32 { *self.at } pub fn give(self, to: String, bad: usize) -> usize { to.len() + bad } }
                impl Drop for Own { fn drop(&mut self) { DROPS.fetch_add(1, SeqCst); } }
                """);
        Path app = Files.writeString(directory.resolve("App.java"), """
                public final class App {
                    public static void main(String[] args) throws Exception {
                        Own own = Own.of();
                        try { own.give(null, 1); } catch (NullPointerException failure) { System.out.println("null " + own.at() + " " + Holds.drops()); }
                        System.out.println(own.give("abc", 1) + " " + Holds.drops());
                        try { own.at(); } catch (IllegalStateException failure) { System.out.println(failure.getMessage()); }
                        own.close();
                        for (int index = 0; index < 500; index++) Own.of();
                        for (int index = 0; index < 10; index++) { System.gc(); Thread.sleep(10); }
                        System.out.println(Holds.drops());
                    }
                }
                """);
        assertEquals("null 5 0\n4 1\nthe native object is closed\n1", run(build(rust, "App", List.of(app), NativeJarPackager.FFM)));
    }

    /** The values of an enum hide types of the same names in their interface. */
    @Test
    void aValueWithTheNameOfItsType() throws Exception {
        Path source = Files.writeString(directory.resolve("some_file.rs"), """
                pub struct Circle { pub r: f32 }
                pub enum Shape { Circle(Circle), String(String, #[allow(unused)] u8), Integer { some_id: Option<i32> }, None = 7 }
                impl Shape { pub fn text(&self, circle: Circle) -> String { String::new() } }
                pub fn f(x: Shape) {}
                """);
        String shape = RustFile.read(source, List.of(Files.writeString(directory.resolve("A.java"), "package a.b;\n"))).records(false).get("Shape");
        for (String part : List.of("public sealed interface Shape {", "record Circle(a.b.Circle value) implements Shape {}", "record String(java.lang.String value0, byte value1) implements Shape {}",
                "record Integer(dev.rjc.rust.core.option.Option<java.lang.Integer> someId) implements Shape {}", "record None() implements Shape {}",
                "default java.lang.String text(a.b.Circle circle) {\n        return a.b.SomeFile.shapeText(this, circle);")) assertTrue(shape.contains(part), part + " in " + shape);
    }

    /** Native code has the records of numbers, and calls their methods by the names in the file's class. */
    @Test
    void nativeJavaCallsMethods() throws Exception {
        Path rust = Files.writeString(directory.resolve("steps.rs"), """
                pub struct Step { pub at: i64, pub by: i64 }
                impl Step {
                    pub fn new(by: i64) -> Self { Step { at: 0, by } }
                    pub fn go(&mut self) { self.at += self.by; }
                    pub fn far(&self) -> bool { self.at > 20 }
                }
                """);
        Path source = Files.writeString(directory.resolve("Walk.java"), """
                public final class Walk {
                    public static long run(long by) {
                        Step step = Steps.stepNew(by);
                        while (!Steps.stepFar(step)) step = Steps.stepGo(step);
                        return step.at();
                    }
                }
                """);
        Path app = Files.writeString(directory.resolve("App.java"), """
                public final class App {
                    public static void main(String[] args) { System.out.println(Walk.run(7) + " " + Step.of(4).go().go()); }
                }
                """);
        assertEquals("21 Step[at=8, by=4]", run(build(source, "App", List.of(rust, app), NativeJarPackager.FFM)));
    }

    @ParameterizedTest
    @ValueSource(strings = {NativeJarPackager.FFM, NativeJarPackager.JNI})
    void aSourceOfSeveralFilesWithTextsAndEnums(String boundary) throws Exception {
        Path forest = EXAMPLE.resolveSibling("forest");
        assertEquals("""
                \u014cak \ud83c\udf33 OAK [1.5, 2.0] None[] 3 0
                \u014cak \ud83c\udf33 OAK [1.5, 2.0, 2.25] Some[value=little \u014cak \ud83c\udf33] 4 0
                \u014cak \ud83c\udf33 OAK [1.5, 2.0, 2.25, 3.25] Some[value=little \u014cak \ud83c\udf33] 5 0
                4 pine 1 PINE
                4 false
                2
                RustException: no tree elm
                [Birch, Lime]
                SUMMER DEEP_WINTER December to February
                DEEP_WINTER [SUMMER, DEEP_WINTER]
                RustException: rain is no season
                red 1024
                Panic: an oak has no leaves in winter
                a-\u00e9- a b
                [true, false, true] [127795, 97]
                [[], [Some[value=0], None[], Some[value=2]]]
                IllegalArgumentException: a string with an unpaired surrogate is not a Rust str: name
                Panic: a size is not negative: TryFromIntError(())""", run(build(forest.resolve("forest.rs"), "demo.forest.ForestApp",
                List.of(forest.resolve("ForestApp.java")), boundary)));
    }

    /** The packager compares what the classes use with the library of Java 8. */
    @ParameterizedTest
    @CsvSource({"market, MarketApp", "bank, BankApp"})
    void theSameForJava8(String example, String main) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        Path folder = EXAMPLE.resolveSibling(example);
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path jar = NativeJarPackager.build(folder.resolve(example + ".rs"), directory.resolve("out"), System.getProperty("rjc.rustc", ""), List.of(host),
                "demo." + example + "." + main, false, List.of(), List.of(folder.resolve(main + ".java")), NativeJarPackager.JNI, 8);
        assertTrue(Files.isRegularFile(jar));
    }

    @Test
    void nativeJavaDoesNotTakeWhatCrossesAsBytes() throws Exception {
        Files.writeString(directory.resolve("tint.rs"), "pub enum Tint { Dark, Light }\npub fn tint(x: i32) -> Tint { if x > 0 { Tint::Dark } else { Tint::Light } }\n");
        Path source = Files.writeString(directory.resolve("Painter.java"), "public final class Painter { public static int run(int x) { Tint.tint(x); return x; } }\n".replace("Tint.tint", "Colors.tint"));
        Path rust = Files.move(directory.resolve("tint.rs"), directory.resolve("colors.rs"));
        var refused = assertThrows(UnsupportedJava.class, () -> build(source, "", List.of(rust), NativeJarPackager.FFM));
        assertTrue(refused.getMessage().contains("native Java code cannot pass or receive all values of tint"), refused.getMessage());
    }

    /** Rust orders these fields by itself. A slice to read is copied then, one to change is refused, and #[repr(C)] helps. */
    @Test
    void elementsChangedInPlaceNeedTheLayoutOfJava() throws Exception {
        String struct = "pub struct Mixed { pub a: u8, pub b: u64, pub c: u8 }\npub fn read(x: &[Mixed]) -> u64 { x[1].b + x[1].c as u64 }\n";
        String change = "pub fn change(x: &mut [Mixed]) { x[1].b = 7; }\n";
        Path rust = directory.resolve("mixed_up.rs");
        Path app = Files.writeString(directory.resolve("App.java"), """
                public final class App {
                    public static void main(String[] args) {
                        System.out.println(MixedUp.read(new Mixed[] {new Mixed((byte) 1, 2, (byte) 3), new Mixed((byte) 4, 5, (byte) 200)}));
                    }
                }
                """);
        Files.writeString(rust, struct);
        assertEquals("205", run(build(rust, "App", List.of(app), NativeJarPackager.FFM)));
        Files.writeString(rust, struct + change);
        var failed = assertThrows(IllegalStateException.class, () -> build(rust, "App", List.of(app), NativeJarPackager.FFM));
        assertTrue(failed.getMessage().contains("write #[repr(C)] before struct Mixed"), failed.getMessage());
        Files.writeString(rust, "#[repr(C)]\n" + struct + change);
        assertEquals("205", run(build(rust, "App", List.of(app), NativeJarPackager.FFM)));
    }

    @ParameterizedTest
    @ValueSource(strings = {NativeJarPackager.FFM, NativeJarPackager.JNI})
    void structsUnsignedNumbersAndCharsCross(String boundary) throws Exception {
        assertEquals("""
                Shape[visible=true, centre=Point[x=1.0, y=2.0], mark=114, areaCovered=0.5, color=-16776961, parts=3] 4278190335
                Shape { visible: true, centre: Point { x: 1.0, y: 2.0 }, mark: 'r', area_covered: 0.5, color: 4278190335, parts: 3 }
                Shape { visible: false, centre: Point { x: -1.0, y: 0.5 }, mark: '\ud83c\udf31', area_covered: 2.0, color: 7, parts: 1 }
                Some[value=Point[x=1.0, y=1.0]] None[]
                [Point[x=1.0, y=1.0], Point[x=4.0, y=1.0], Point[x=1.0, y=4.0]]
                out of the world 999.0 1002.0 1.0
                Some[value=Point[x=10.0, y=20.0]]
                1.0 r\ud83c\udf31
                no shapes
                the int is not a Unicode scalar value
                200
                [-2, 55, -101]
                2147483647 9223372036854775807 -1
                Some[value=98] None[] 65535
                Point[x=10.0, y=10.0] 1.0
                18.0 508 5.0""", run(build(EXAMPLE.resolve("Meadow.java"), "demo.rustfile.ShapesApp",
                List.of(EXAMPLE.resolve("ShapesApp.java"), EXAMPLE.resolve("shapes.rs")), boundary)));
    }

    @ParameterizedTest
    @ValueSource(strings = {NativeJarPackager.FFM, NativeJarPackager.JNI})
    void javaCallsTheFile(String boundary) throws Exception {
        assertEquals("""
                14.0
                -0.0
                [1.5, 3.0, 4.5]
                [0.0, 0.25, 0.5, 0.75]
                stone|\u00e9\ud83d\ude00
                HELLO, ADA! Hello, Zo\u00eb.
                6 4 3
                panic: index out of bounds: the len is 3 but the index is 3
                panic: 7 is odd
                panic: a size is not negative: TryFromIntError(())
                5
                12 Some[value=3.0] None[] Some[value=2] None[]
                Some[value=] Some[value=\u00e9] None[]
                error: invalid digit found in string
                error: NaN has no root \ud83c\udf31
                error: negative""", run(build(EXAMPLE.resolve("physics.rs"), "demo.rustfile.PhysicsApp", List.of(EXAMPLE.resolve("PhysicsApp.java")), boundary)));
    }

    /** The Rust file is listed as any other source; native Java code calls its functions without the boundary. */
    @ParameterizedTest
    @ValueSource(strings = {NativeJarPackager.FFM, NativeJarPackager.JNI})
    void nativeJavaCallsTheFile(String boundary) throws Exception {
        assertEquals("""
                42.0 42.0
                5.0 5.5
                HELLO, ROSE! Hello, oak.
                5 20
                panic: 5 is odd
                116.0
                error: invalid digit found in string""", run(build(EXAMPLE.resolve("Garden.java"), "demo.rustfile.GardenApp",
                List.of(EXAMPLE.resolve("GardenApp.java"), EXAMPLE.resolve("physics.rs")), boundary)));
        try (var code = Files.walk(directory)) {
            String rust = Files.readString(code.filter(path -> path.endsWith("kernels.rs")).findFirst().orElseThrow());
            assertTrue(rust.contains("local0 + __rjc_call_Physics_kinetic_energy("), "a direct call");
        }
    }

    /** The message of a Panic is read where Rust keeps it, so native Java code throws none itself. */
    @Test
    void nativeJavaThrowsNoPanic() throws Exception {
        Path source = Files.writeString(directory.resolve("Thrower.java"), """
                import dev.rjc.rust.Panic;
                public final class Thrower {
                    public static int run(int x) { if (x > 1) throw new Panic("text"); return x; }
                }
                """);
        var refused = assertThrows(UnsupportedJava.class, () -> build(source, "", List.of(), NativeJarPackager.FFM));
        assertTrue(refused.getMessage().contains("native code cannot throw dev.rjc.rust.Panic"), refused.getMessage());
    }

    /** Two files with one function name, and texts and arrays of native code. */
    @Test
    void filesHaveTheirOwnNames() throws Exception {
        Files.writeString(directory.resolve("one_thing.rs"), """
                pub fn twice(x: i64) -> i64 { x * 2 }
                pub fn shout(s: &str) -> String { s.to_uppercase() }
                pub fn sum(v: &[i32]) -> i64 { v.iter().map(|x| *x as i64).sum() }
                """);
        Files.writeString(directory.resolve("other.rs"), "pub fn twice(x: i64) -> i64 { x * 20 }");
        Path mix = Files.writeString(directory.resolve("Mix.java"), """
                package mix;
                public final class Mix {
                    public static long both(long x) { return OneThing.twice(x) + Other.twice(x); }
                    public static long kept(String s) {
                        String loud = OneThing.shout(s);
                        for (int i = 0; i < 3; i++) loud = OneThing.shout(loud);
                        return dev.rjc.rust.primitive.Str.len(loud);
                    }
                    public static long arrays(int n) {
                        int[] a = new int[n];
                        for (int i = 0; i < n; i++) a[i] = i;
                        return OneThing.sum(a) + a.length;
                    }
                }
                """);
        Path app = Files.writeString(directory.resolve("App.java"), """
                package mix;
                public final class App {
                    public static void main(String[] args) {
                        System.out.println(Mix.both(1) + " " + Mix.kept("abc") + " " + Mix.arrays(5) + " " + Other.twice(2) + " " + OneThing.sum(new int[] {1, 2}));
                    }
                }
                """);
        assertEquals("22 3 15 40 3", run(build(mix, "mix.App", List.of(app, directory.resolve("one_thing.rs"), directory.resolve("other.rs")), NativeJarPackager.FFM)));
    }

    private static String run(Path jar) throws Exception {
        String java = ProcessHandle.current().info().command().orElse("java");
        var process = new ProcessBuilder(java, "--enable-native-access=ALL-UNNAMED", "-Dstdout.encoding=UTF-8", "-jar", jar.toString())
                .redirectErrorStream(true).start();
        String printed = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), printed);
        return printed.strip().replace("\r", "");
    }

    private Path build(Path source, String main, List<Path> application, String boundary) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        return NativeJarPackager.build(source, directory.resolve("out"), System.getProperty("rjc.rustc", ""), List.of(host), main,
                false, List.of(), application, boundary);
    }
}
