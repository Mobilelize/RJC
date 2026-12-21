"""Generate the generic sets: HashSet<T> and BTreeSet<T> of any element, such as String, a tuple or a record.

The sets of primitive elements are one class each (tools/generators/generate_hash.py, generate_btree.py); these two are
the classes of the Rust types themselves, for every other element. Source, rust-src 1.94.1: std/src/collections/hash/set.rs
and alloc/src/collections/btree/set.rs, the same functions as the primitive classes.

- Equality and hashing of an element are its Java equals and hashCode, which are Rust's Eq and Hash for the library's values
  (String, the boxed numbers, Option, Result, tuples, records). The order of a BTreeSet is Rust's Ord, RustItems.partialCompare:
  a String by its UTF-8 bytes, an Option with None first, a tuple by its fields.
- The elements are the keys of a java.util.HashMap or TreeMap whose value is the stored element itself, so get, replace and
  take return the element the set holds, as Rust does, not the equal one given.
- capacity follows hashbrown (generate_hash.table) for an entry of 4 bytes or more, the size of every Rust type that a Java
  object stands for here; bool, u8 and () are smaller, and their sets give a larger smallest capacity in Rust.
- try_reserve is not here: its error reports the layout, which needs Rust's size of the element.

Iteration order of a HashSet is unspecified in Rust; the tests compare sorted contents.
Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families
import generate_hash

JAVA = families.JAVA
TEST = families.TEST.with_name("RustSetsTest.java")
VECTORS = families.VECTORS.with_name("rust-sets.tsv")
HASH, TREE = "std::collections::HashSet", "alloc::collections::BTreeSet"
BORROWED = "Rust takes any borrowed form Q of the element; here the element type itself"
SAME_HASH = "the other set is a HashSet of the same element type with the default hasher: this class"
SAME_TREE = "the other set is a BTreeSet of the same element type: this class"
RANDOM = "RandomState is the only hasher"
MOVED = "Rust moves the collection into the iterator; here it is left empty"
COMPARED = "Rust compares with any type whose elements compare; here with the same type"
SIZE = "an entry of 4 bytes or more, as every Rust type a Java object stands for here"


def hash_members():
    def own(name, declaration, body, adapted=""):
        return Member((f"{HASH}::{name}",), f"public {declaration}", body, adapted)

    def trait(identifier, declaration, body, adapted=""):
        return Member((identifier,), f"public {declaration}", body, adapted, HASH)

    walk = lambda kind, java: (f"var walk = SetWalk.hash{kind}(set.keySet(), other.set.keySet());\n"
                               f"        return new HashSet{java}<>(Ends.forward(walk), walk::lower, walk::upper);")
    return [
        own("new", "HashSet()", "// An empty set.", RANDOM),
        own("with_capacity", "static <T> HashSet<T> withCapacity(long capacity)", "var made = new HashSet<T>();\n        made.table(capacity);\n        return made;",
            f"{RANDOM}; the capacity is that of {SIZE}"),
        own("capacity", "long capacity()", "return set.size() + growthLeft;", f"that of {SIZE}"),
        own("len", "long len()", "return set.size();"),
        own("is_empty", "boolean isEmpty()", "return set.isEmpty();"),
        own("clear", "void clear()", "set.clear();\n        growthLeft = capacityOf(buckets);"),
        own("reserve", "void reserve(long additional)", "reserveFor(additional);"),
        own("shrink_to", "void shrinkTo(long minCapacity)", "shrinkFor(minCapacity);"),
        own("shrink_to_fit", "void shrinkToFit()", "shrinkFor(0);"),
        own("insert", "boolean insert(T value)", "Objects.requireNonNull(value);\n        reserveFor(1);\n        if (set.containsKey(value)) return false;\n"
            "        set.put(value, value);\n        growthLeft--;\n        return true;"),
        own("replace", "Option<T> replace(T value)", "Objects.requireNonNull(value);\n        reserveFor(1);\n        T old = set.remove(value);\n        set.put(value, value);\n"
            "        if (old != null) return Option.some(old);\n        growthLeft--;\n        return Option.none();"),
        own("contains", "boolean contains(T value)", "return set.containsKey(value);", BORROWED),
        own("get", "Option<T> get(T value)", "T held = set.get(value);\n        return held == null ? Option.none() : Option.some(held);", BORROWED),
        own("remove", "boolean remove(T value)", "return take(value).isSome();", BORROWED),
        own("take", "Option<T> take(T value)", "T held = set.remove(value);\n        if (held == null) return Option.none();\n        growthLeft++;\n        return Option.some(held);", BORROWED),
        own("retain", "void retain(Predicate<T> f)", "int before = set.size();\n        set.keySet().removeIf(value -> !f.test(value));\n        growthLeft += before - set.size();"),
        own("iter", "HashSetIter<T> iter()", "return new HashSetIter<>(Ends.counted(set.keySet().iterator(), null, set.size()));"),
        own("drain", "HashSetDrain<T> drain()", "var drained = new java.util.ArrayList<>(set.keySet());\n        clear();\n"
            "        return new HashSetDrain<>(Ends.counted(drained.iterator(), null, drained.size()));",
            "the allocator is the global one: Drain has no allocator parameter here"),
        own("union", "HashSetUnion<T> union(HashSet<T> other)", walk("Union", "Union"), SAME_HASH),
        own("intersection", "HashSetIntersection<T> intersection(HashSet<T> other)", walk("Intersection", "Intersection"), SAME_HASH),
        own("difference", "HashSetDifference<T> difference(HashSet<T> other)", walk("Difference", "Difference"), SAME_HASH),
        own("symmetric_difference", "HashSetSymmetricDifference<T> symmetricDifference(HashSet<T> other)", walk("SymmetricDifference", "SymmetricDifference"), SAME_HASH),
        own("is_disjoint", "boolean isDisjoint(HashSet<T> other)", "for (T value : other.set.keySet()) {\n            if (set.containsKey(value)) return false;\n        }\n        return true;", SAME_HASH),
        own("is_subset", "boolean isSubset(HashSet<T> other)", "return other.set.keySet().containsAll(set.keySet());", SAME_HASH),
        own("is_superset", "boolean isSuperset(HashSet<T> other)", "return set.keySet().containsAll(other.set.keySet());", SAME_HASH),
        trait("core::iter::IntoIterator::into_iter", "HashSetIntoIter<T> intoIter()",
              "var taken = set;\n        set = new java.util.HashMap<>();\n        growthLeft = capacityOf(buckets);\n"
              "        return new HashSetIntoIter<>(Ends.counted(taken.keySet().iterator(), null, taken.size()));", MOVED),
        trait("core::clone::Clone::clone", "HashSet<T> clone()",
              "var copy = new HashSet<T>();\n        for (T value : set.keySet()) {\n            T own = Counted.cloned(value);\n            copy.set.put(own, own);\n        }\n"
              "        copy.buckets = buckets;\n        copy.growthLeft = growthLeft;\n        return copy;",
              "the copy keeps the capacity, as Rust 1.94's"),
        trait("core::cmp::PartialEq::eq", "boolean eq(HashSet<T> other)", "return set.keySet().equals(other.set.keySet());", COMPARED),
        Member(("core::default::Default::default",), "public static <T> HashSet<T> default_()", "return new HashSet<>();", RANDOM, HASH),
    ]


def tree_members():
    def own(name, declaration, body, adapted=""):
        return Member((f"{TREE}::{name}",), f"public {declaration}", body, adapted)

    def trait(identifier, declaration, body, adapted=""):
        return Member((identifier,), f"public {declaration}", body, adapted, TREE)

    def popped(end):
        return f"var entry = set.poll{end}Entry();\n        return entry == null ? Option.none() : Option.some(entry.getKey());"

    walk = lambda kind: (f"var walk = SetWalk.{kind[0].lower() + kind[1:]}(set.navigableKeySet(), other.set.navigableKeySet());\n"
                         f"        return new BTreeSet{kind}<>(Ends.forward(walk), walk::lower, walk::upper);")
    return [
        own("new", "BTreeSet()", "// An empty set."),
        own("len", "long len()", "return set.size();"),
        own("is_empty", "boolean isEmpty()", "return set.isEmpty();"),
        own("clear", "void clear()", "set.clear();"),
        own("insert", "boolean insert(T value)", "Objects.requireNonNull(value);\n        if (set.containsKey(value)) return false;\n        set.put(value, value);\n        return true;"),
        own("replace", "Option<T> replace(T value)", "T old = set.remove(Objects.requireNonNull(value));\n        set.put(value, value);\n"
            "        return old == null ? Option.none() : Option.some(old);"),
        own("contains", "boolean contains(T value)", "return set.containsKey(value);", BORROWED),
        own("get", "Option<T> get(T value)", "T held = set.get(value);\n        return held == null ? Option.none() : Option.some(held);", BORROWED),
        own("remove", "boolean remove(T value)", "return set.remove(value) != null;", BORROWED),
        own("take", "Option<T> take(T value)", "T held = set.remove(value);\n        return held == null ? Option.none() : Option.some(held);", BORROWED),
        own("first", "Option<T> first()", "return set.isEmpty() ? Option.none() : Option.some(set.firstKey());"),
        own("last", "Option<T> last()", "return set.isEmpty() ? Option.none() : Option.some(set.lastKey());"),
        own("pop_first", "Option<T> popFirst()", popped("First")),
        own("pop_last", "Option<T> popLast()", popped("Last")),
        own("retain", "void retain(Predicate<T> f)", "set.keySet().removeIf(value -> !f.test(value));"),
        own("append", "void append(BTreeSet<T> other)", "if (other == this) throw new IllegalArgumentException(\"a set cannot be appended to itself\");\n"
            "        for (T value : other.set.keySet()) set.putIfAbsent(value, value);\n        other.set.clear();"),
        own("split_off", "BTreeSet<T> splitOff(T value)", "var tail = new BTreeSet<T>();\n        var part = set.tailMap(value, true);\n"
            "        tail.set.putAll(part);\n        part.clear();\n        return tail;", BORROWED),
        own("iter", "BTreeSetIter<T> iter()", "return new BTreeSetIter<>(Ends.counted(set.navigableKeySet().iterator(), set.descendingKeySet().iterator(), set.size()));"),
        own("union", "BTreeSetUnion<T> union(BTreeSet<T> other)", walk("Union"), SAME_TREE),
        own("intersection", "BTreeSetIntersection<T> intersection(BTreeSet<T> other)", walk("Intersection"), SAME_TREE),
        own("difference", "BTreeSetDifference<T> difference(BTreeSet<T> other)", walk("Difference"), SAME_TREE),
        own("symmetric_difference", "BTreeSetSymmetricDifference<T> symmetricDifference(BTreeSet<T> other)", walk("SymmetricDifference"), SAME_TREE),
        own("is_disjoint", "boolean isDisjoint(BTreeSet<T> other)", "for (T value : other.set.keySet()) {\n            if (set.containsKey(value)) return false;\n        }\n        return true;", SAME_TREE),
        own("is_subset", "boolean isSubset(BTreeSet<T> other)", "return other.set.keySet().containsAll(set.keySet());", SAME_TREE),
        own("is_superset", "boolean isSuperset(BTreeSet<T> other)", "return set.keySet().containsAll(other.set.keySet());", SAME_TREE),
        trait("core::iter::IntoIterator::into_iter", "BTreeSetIntoIter<T> intoIter()",
              "var taken = set;\n        set = new java.util.TreeMap<>(taken.comparator());\n"
              "        return new BTreeSetIntoIter<>(Ends.counted(taken.navigableKeySet().iterator(), taken.descendingKeySet().iterator(), taken.size()));", MOVED),
        trait("core::clone::Clone::clone", "BTreeSet<T> clone()",
              "var copy = new BTreeSet<T>();\n        for (T value : set.keySet()) {\n            T own = Counted.cloned(value);\n            copy.set.put(own, own);\n        }\n        return copy;"),
        trait("core::cmp::PartialEq::eq", "boolean eq(BTreeSet<T> other)", "return set.size() == other.set.size() && iter().eq(other.iter());", COMPARED),
        trait("core::cmp::Ord::cmp", "Ordering cmp(BTreeSet<T> other)", "return iter().cmp(other.iter());"),
        Member(("core::default::Default::default",), "public static <T> BTreeSet<T> default_()", "return new BTreeSet<>();", "", TREE),
    ]


def dropped(field):
    return f"""    /** The end of the set, which {{@link Mem#drop}} calls: it ends each element. Not a Rust function. */
    @Override public void dropped() {{
        for (T value : {field}.keySet()) Counted.drop(value);
        {field}.clear();
    }}
"""


def hash_class(items):
    impls = families.impl_ids(items, HASH, ("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::default::Default", "core::iter::IntoIterator"))
    missing = {f"#{name}": "the class has no native form, and on the JVM the hasher is not used" for name in ("with_hasher", "with_capacity_and_hasher", "hasher")}
    missing["#try_reserve"] = "its error reports the table's layout, which needs Rust's size of the element"
    missing["#extract_if"] = "not yet for the generic set"
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.support.HashTables;
import dev.rjc.runtime.support.SetWalk;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Rust's {{@code {HASH}}} of any element: equality and hashing are the element's equals and hashCode, Rust's Eq and Hash
 * for the library's values. The sets of primitive elements are their own classes, such as {{@code HashSetI32}}.
 */
{families.rust_tag([HASH] + impls, "", missing)}
public final class HashSet<T> implements IntoIterator<T, HashSetIntoIter<T>>, dev.rjc.runtime.support.RustEq<HashSet<T>>, Counted {{
    private java.util.HashMap<T, T> set = new java.util.HashMap<>();    // each element maps to itself

{generate_hash.table("set", 8)}
    /** The elements in Rust's Debug form, in this set's order. */
    @Override public String toString() {{
        var text = new StringBuilder("{{");
        for (T value : set.keySet()) {{
            if (text.length() > 1) text.append(", ");
            text.append(value);
        }}
        return text.append('}}').toString();
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof HashSet && set.keySet().equals(((HashSet<?>) other).set.keySet());
    }}

    @Override public int hashCode() {{
        return set.keySet().hashCode();
    }}

{dropped("set")}
{"".join(member.java() for member in hash_members())}}}
"""


def tree_class(items):
    impls = families.impl_ids(items, TREE, ("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord",
                                            "core::default::Default", "core::iter::IntoIterator"))
    missing = {"#range": "not yet for the generic set", "#extract_if": "not yet for the generic set"}
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.support.RustItems;
import dev.rjc.runtime.support.SetWalk;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Rust's {{@code {TREE}}} of any element, in Rust's order of the element (Ord): a String by its UTF-8 bytes, an Option with
 * None first, a tuple by its fields; a class of the program by its {{@code RustOrder}} or {{@code Comparable}}. The sets of
 * primitive elements are their own classes, such as {{@code BTreeSetI32}}.
 */
{families.rust_tag([TREE] + impls, "", missing)}
public final class BTreeSet<T> implements IntoIterator<T, BTreeSetIntoIter<T>>, dev.rjc.runtime.support.RustEq<BTreeSet<T>>, Counted {{
    private java.util.TreeMap<T, T> set = new java.util.TreeMap<>(BTreeSet::order);    // each element maps to itself

    private static int order(Object left, Object right) {{
        int order = RustItems.partialCompare(left, right);
        if (order == RustItems.UNORDERED) throw new IllegalArgumentException("a BTreeSet's elements need a total order: " + left + " and " + right + " have none");
        return order;
    }}

    /** The elements in order as Rust's {{@code Debug}} prints the set. */
    @Override public String toString() {{
        var text = new StringBuilder("{{");
        for (T value : set.keySet()) {{
            if (text.length() > 1) text.append(", ");
            text.append(value);
        }}
        return text.append('}}').toString();
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof BTreeSet && set.keySet().equals(((BTreeSet<?>) other).set.keySet());
    }}

    @Override public int hashCode() {{
        return set.keySet().hashCode();
    }}

{dropped("set")}
{"".join(member.java() for member in tree_members())}}}
"""


HELPERS = """
    private static <T> java.util.List<String> items(Iterator<T, ?> it) {
        var found = new java.util.ArrayList<String>();
        for (var next = it.next(); next.isSome(); next = it.next()) found.add(d(next.unwrap()));
        return found;
    }

    private static <T> String listed(Iterator<T, ?> it) {
        return items(it).toString();
    }

    private static <T> String sorted(Iterator<T, ?> it) {
        var found = items(it);
        java.util.Collections.sort(found);
        return found.toString();
    }

    private static HashSet<String> hashed(String... all) {
        var set = new HashSet<String>();
        for (String one : all) set.insert(one);
        return set;
    }

    private static BTreeSet<String> tree(String... all) {
        var set = new BTreeSet<String>();
        for (String one : all) set.insert(one);
        return set;
    }
"""

RUST_PRELUDE = r"""use std::{collections::{BTreeSet, HashSet}, rc::Rc};

fn listed<T: std::fmt::Debug>(it: impl Iterator<Item = T>) -> String {
    format!("[{}]", it.map(|x| format!("{:?}", x)).collect::<Vec<_>>().join(", "))
}

fn sorted<T: std::fmt::Debug>(it: impl Iterator<Item = T>) -> String {
    let mut v: Vec<String> = it.map(|x| format!("{:?}", x)).collect();
    v.sort();
    format!("[{}]", v.join(", "))
}

fn hashed(all: &[&str]) -> HashSet<String> {
    all.iter().map(|s| s.to_string()).collect()
}

fn tree(all: &[&str]) -> BTreeSet<String> {
    all.iter().map(|s| s.to_string()).collect()
}

"""


def cases():
    h, t = f"{HASH}::", f"{TREE}::"
    table = [
        (h + "insert", "String", "let mut s = HashSet::new(); let a = s.insert(\"a\".to_string()); let b = s.insert(\"a\".to_string()); format!(\"{} {} {} {}\", a, b, s.len(), s.contains(\"a\"))",
         "var s = new HashSet<String>(); var a = s.insert(\"a\"); var b = s.insert(\"a\"); return a + \" \" + b + \" \" + s.len() + \" \" + s.contains(\"a\");"),
        (h + "take", "String", "let mut s = hashed(&[\"a\", \"b\"]); let t = s.take(\"a\"); let u = s.take(\"z\"); let r = s.remove(\"b\"); format!(\"{:?} {:?} {} {}\", t, u, r, s.is_empty())",
         "var s = hashed(\"a\", \"b\"); var t = s.take(\"a\"); var u = s.take(\"z\"); var r = s.remove(\"b\"); return d(t) + \" \" + d(u) + \" \" + r + \" \" + s.isEmpty();"),
        (h + "replace", "String", "let mut s = hashed(&[\"a\"]); let r = s.replace(\"a\".to_string()); let n = s.replace(\"b\".to_string()); format!(\"{:?} {:?} {:?}\", r, n, s.get(\"b\"))",
         "var s = hashed(\"a\"); var r = s.replace(\"a\"); var n = s.replace(\"b\"); return d(r) + \" \" + d(n) + \" \" + d(s.get(\"b\"));"),
        (h + "capacity", "String", "let mut s: HashSet<String> = HashSet::new(); let a = s.capacity(); s.insert(\"x\".to_string()); let b = s.capacity(); "
         "let c = HashSet::<String>::with_capacity(10).capacity(); s.reserve(20); let d = s.capacity(); s.shrink_to_fit(); format!(\"{} {} {} {} {}\", a, b, c, d, s.capacity())",
         "var s = new HashSet<String>(); var a = s.capacity(); s.insert(\"x\"); var b = s.capacity(); var c = HashSet.<String>withCapacity(10).capacity(); "
         "s.reserve(20); var d = s.capacity(); s.shrinkToFit(); return a + \" \" + b + \" \" + c + \" \" + d + \" \" + s.capacity();"),
        (h + "union", "String", "let a = hashed(&[\"a\", \"b\"]); let b = hashed(&[\"b\", \"c\"]); format!(\"{} {} {} {}\", sorted(a.union(&b)), sorted(a.intersection(&b)), sorted(a.difference(&b)), sorted(a.symmetric_difference(&b)))",
         "var a = hashed(\"a\", \"b\"); var b = hashed(\"b\", \"c\"); return sorted(a.union(b)) + \" \" + sorted(a.intersection(b)) + \" \" + sorted(a.difference(b)) + \" \" + sorted(a.symmetricDifference(b));"),
        (h + "is_subset", "String", "let a = hashed(&[\"a\"]); let b = hashed(&[\"a\", \"b\"]); let c = hashed(&[\"c\"]); format!(\"{} {} {} {}\", a.is_subset(&b), b.is_superset(&a), a.is_disjoint(&c), a.is_disjoint(&b))",
         "var a = hashed(\"a\"); var b = hashed(\"a\", \"b\"); var c = hashed(\"c\"); return a.isSubset(b) + \" \" + b.isSuperset(a) + \" \" + a.isDisjoint(c) + \" \" + a.isDisjoint(b);"),
        (h + "retain", "String", "let mut s = hashed(&[\"a\", \"bb\", \"ccc\"]); s.retain(|x| x.len() != 2); let n = s.drain().count(); format!(\"{} {} {}\", n, s.len(), s.capacity())",
         "var s = hashed(\"a\", \"bb\", \"ccc\"); s.retain(x -> x.length() != 2); var n = s.drain().count(); return n + \" \" + s.len() + \" \" + s.capacity();"),
        ("core::cmp::PartialEq::eq", "HashSet String", "let a = hashed(&[\"a\", \"b\"]); let b = hashed(&[\"b\", \"a\"]); let mut c = a.clone(); c.insert(\"c\".to_string()); format!(\"{} {} {}\", a == b, a == c, a.len())",
         "var a = hashed(\"a\", \"b\"); var b = hashed(\"b\", \"a\"); var c = a.clone(); c.insert(\"c\"); return a.eq(b) + \" \" + a.eq(c) + \" \" + a.len();"),
        (h + "iter", "tuples", "let mut s = HashSet::new(); s.insert((1, \"a\".to_string())); s.insert((1, \"a\".to_string())); s.insert((2, \"a\".to_string())); sorted(s.iter())",
         "var s = new HashSet<Tuple2<Integer, String>>(); s.insert(new Tuple2<>(1, \"a\")); s.insert(new Tuple2<>(1, \"a\")); s.insert(new Tuple2<>(2, \"a\")); return sorted(s.iter());"),
        ("core::iter::IntoIterator::into_iter", "HashSet String", "let s = hashed(&[\"q\", \"p\"]); sorted(s.into_iter())", "var s = hashed(\"q\", \"p\"); return sorted(s.intoIter());"),
        (t + "insert", "UTF-8 order", r"""let s = tree(&["z", "\u{e9}", "Z", "\u{1F600}", "\u{FF61}", "a"]); listed(s.iter())""",
         "var s = tree(\"z\", \"\\u00e9\", \"Z\", \"\\ud83d\\ude00\", \"\\uff61\", \"a\"); return listed(s.iter());"),
        (t + "pop_first", "String", "let mut s = tree(&[\"b\", \"a\", \"c\"]); let f = format!(\"{:?} {:?}\", s.first(), s.last()); let p = s.pop_first(); let q = s.pop_last(); format!(\"{} {:?} {:?} {}\", f, p, q, listed(s.iter()))",
         "var s = tree(\"b\", \"a\", \"c\"); return d(s.first()) + \" \" + d(s.last()) + \" \" + d(s.popFirst()) + \" \" + d(s.popLast()) + \" \" + listed(s.iter());"),
        (t + "union", "String", "let a = tree(&[\"a\", \"b\"]); let b = tree(&[\"b\", \"c\"]); format!(\"{} {} {} {}\", listed(a.union(&b)), listed(a.intersection(&b)), listed(a.difference(&b)), listed(a.symmetric_difference(&b)))",
         "var a = tree(\"a\", \"b\"); var b = tree(\"b\", \"c\"); return listed(a.union(b)) + \" \" + listed(a.intersection(b)) + \" \" + listed(a.difference(b)) + \" \" + listed(a.symmetricDifference(b));"),
        (t + "split_off", "String", "let mut a = tree(&[\"a\", \"b\", \"c\"]); let mut b = a.split_off(\"b\"); let mut c = tree(&[\"x\"]); c.append(&mut b); format!(\"{} {} {}\", listed(a.iter()), b.len(), listed(c.iter()))",
         "var a = tree(\"a\", \"b\", \"c\"); var b = a.splitOff(\"b\"); var c = tree(\"x\"); c.append(b); return listed(a.iter()) + \" \" + b.len() + \" \" + listed(c.iter());"),
        (t + "replace", "String", "let mut s = tree(&[\"a\"]); let r = s.replace(\"a\".to_string()); let t = s.take(\"a\"); format!(\"{:?} {:?} {} {}\", r, t, s.contains(\"a\"), s.insert(\"a\".to_string()))",
         "var s = tree(\"a\"); var r = s.replace(\"a\"); var t = s.take(\"a\"); return d(r) + \" \" + d(t) + \" \" + s.contains(\"a\") + \" \" + s.insert(\"a\");"),
        (t + "iter", "Options", "let s: BTreeSet<Option<i32>> = [Some(3), None, Some(-1)].into_iter().collect(); format!(\"{} {}\", listed(s.iter()), listed(s.iter().rev()))",
         "var s = new BTreeSet<Option<Integer>>(); s.insert(Option.some(3)); s.insert(Option.none()); s.insert(Option.some(-1)); return listed(s.iter()) + \" \" + listed(s.iter().rev());"),
        (t + "iter", "tuples", "let s: BTreeSet<(i32, String)> = [(2, \"a\".to_string()), (1, \"b\".to_string()), (1, \"a\".to_string())].into_iter().collect(); listed(s.iter())",
         "var s = new BTreeSet<Tuple2<Integer, String>>(); s.insert(new Tuple2<>(2, \"a\")); s.insert(new Tuple2<>(1, \"b\")); s.insert(new Tuple2<>(1, \"a\")); return listed(s.iter());"),
        (t + "retain", "String", "let mut s = tree(&[\"a\", \"bb\", \"c\"]); s.retain(|x| x.len() == 1); format!(\"{} {}\", listed(s.iter()), s.is_subset(&tree(&[\"a\", \"c\", \"d\"])))",
         "var s = tree(\"a\", \"bb\", \"c\"); s.retain(x -> x.length() == 1); return listed(s.iter()) + \" \" + s.isSubset(tree(\"a\", \"c\", \"d\"));"),
        ("core::cmp::Ord::cmp", "BTreeSet String", "let a = tree(&[\"a\", \"b\"]); let b = tree(&[\"a\", \"c\"]); let c = a.clone(); format!(\"{:?} {:?} {} {}\", a.cmp(&b), b.cmp(&a), a == c, a < b)",
         "var a = tree(\"a\", \"b\"); var b = tree(\"a\", \"c\"); var c = a.clone(); return a.cmp(b) + \" \" + b.cmp(a) + \" \" + a.eq(c) + \" \" + a.lt(b);"),
        ("core::iter::IntoIterator::into_iter", "BTreeSet String", "let s = tree(&[\"q\", \"p\"]); listed(s.into_iter().rev())", "var s = tree(\"q\", \"p\"); return listed(s.intoIter().rev());"),
    ]
    for path, java in ((h, "HashSet"), (t, "BTreeSet")):
        # One clone per element, and one end per element.
        table.append(("core::clone::Clone::clone", f"{java} of Rc",
                      f"let r = Rc::new(1); let mut s = {java}::new(); s.insert(r.clone()); let c = s.clone(); let n = Rc::strong_count(&r); drop(c); let m = Rc::strong_count(&r); drop(s); format!(\"{{}} {{}} {{}}\", n, m, Rc::strong_count(&r))",
                      f"var r = new Rc<>(1); var s = new {java}<Rc<Integer>>(); s.insert(r.clone()); var c = s.clone(); var n = Rc.strongCount(r); Mem.drop(c); var m = Rc.strongCount(r); Mem.drop(s); return n + \" \" + m + \" \" + Rc.strongCount(r);"))
    # On equal elements append keeps the one of this set.
    table.append((t + "append", "keeps its own",
                  "let r = Rc::new(1); let mut a = BTreeSet::new(); a.insert(r.clone()); let mut b = BTreeSet::new(); b.insert(Rc::new(1)); a.append(&mut b); format!(\"{} {} {} {}\", a.len(), b.len(), Rc::ptr_eq(a.get(&r).unwrap(), &r), Rc::ptr_eq(a.first().unwrap(), &r))",
                  "var r = new Rc<>(1); var a = new BTreeSet<Rc<Integer>>(); a.insert(r.clone()); var b = new BTreeSet<Rc<Integer>>(); b.insert(new Rc<>(1)); a.append(b); return a.len() + \" \" + b.len() + \" \" + Rc.ptrEq(a.get(r).unwrap(), r) + \" \" + Rc.ptrEq(a.first().unwrap(), r);"))
    return [Case(*case) for case in table]


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs the generic sets (tools/generators/generate_sets.py).",
                             rust_prelude=RUST_PRELUDE, java_helpers=HELPERS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = hash_members() + tree_members()
        generate_cases.check_usable(items, everything)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), JAVA / "HashSet.java": hash_class(items), JAVA / "BTreeSet.java": tree_class(items)}
        self.rust_types = {"HashSet": HASH, "BTreeSet": TREE}
        self.count = self.rules = len(everything)
        self.classes = 2
        self.rows, self.types = [], ()

    def rust_program(self):
        return TABLE.rust_programs()
