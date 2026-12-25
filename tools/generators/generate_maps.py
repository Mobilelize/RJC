"""Generate the generic maps: HashMap<K, V> and BTreeMap<K, V> of any key, such as String, a tuple or a record.

The maps of primitive keys are one class each (tools/generators/generate_hash.py, generate_btree.py); these two are the
classes of the Rust types themselves. Their bodies are those classes' rules (generate_hash.MAP_RULES,
generate_btree.MAP_RULES) with the key type K, so one definition serves both. Source, rust-src 1.94.1:
std/src/collections/hash/map.rs and alloc/src/collections/btree/map.rs.

What differs from the primitive keys, as for the generic sets (tools/generators/generate_sets.py):
- A key's equality and hash are its Java equals and hashCode; a BTreeMap orders by Rust's Ord (RustItems.partialCompare).
- get_key_value and remove_entry give the key the map holds, as Rust does: for a primitive key that is the key given.
  A java.util.HashMap does not give its key, so the HashMap finds it among the keys: O(n), where Rust's is a lookup.
- capacity is hashbrown's for an entry of 4 bytes or more; try_reserve is not here (it reports Rust's layout).
Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_btree
import generate_cases
from generate_cases import Case, Member
import generate_families as families
import generate_hash
import generate_traits

JAVA = families.JAVA
TEST = families.TEST.with_name("RustMapsTest.java")
VECTORS = families.VECTORS.with_name("rust-maps.tsv")
HASH, TREE = "std::collections::HashMap", "alloc::collections::BTreeMap"
BORROWED = "Rust takes any borrowed form Q of the key; here the key type itself"
RANDOM = "RandomState is the only hasher"
SIZE = "an entry of 4 bytes or more, as every Rust type a Java object stands for here"
FOUND = "the key the map holds, which the HashMap finds among its keys: O(n), where Rust's is a lookup"
MOVED = "Rust moves the map; here it is left empty"
COMPARED = "Rust compares with any type whose entries compare; here with the same type"


def hash_body(name):
    return (generate_hash.MAP_RULES[name].replace("{X}<V>", "HashMap<K, V>").replace("{X}", "HashMap").replace("{store}", "map").replace("map.fresh()", "new java.util.HashMap<>()")
            .replace("{W}", "K"))


def tree_body(name):
    return generate_btree.MAP_RULES[name].replace("{B}<V>", "BTreeMap<K, V>").replace("{B}", "BTreeMap")


# The Java declaration of each function the two maps share, by its parameter names in the rules.
SHARED = {
    "len": "long len()", "is_empty": "boolean isEmpty()", "clear": "void clear()",
    "get": "Option<V> get(K {k})", "contains_key": "boolean containsKey(K {k})", "remove": "Option<V> remove(K {k})",
    "get_mut": "Option<Place<V>> getMut(K {k})", "retain": "void retain(BiPredicate<K, Place<V>> f)",
    "iter": "{M}Iter<K, V> iter()", "keys": "{M}Keys<K, V> keys()", "values": "{M}Values<K, V> values()",
    "iter_mut": "{M}IterMut<K, V> iterMut()", "values_mut": "{M}ValuesMut<K, V> valuesMut()",
    "entry": "{M}Entry<K, V> entry(K key)", "into_keys": "{M}IntoKeys<K, V> intoKeys()", "into_values": "{M}IntoValues<K, V> intoValues()",
}


def shared(path, short, body, keys, adapted):
    members = []
    for name, declaration in SHARED.items():
        declaration = declaration.replace("{M}", short).replace("{k}", keys.get(name, "key"))
        note = "the &mut V is a Place over the value" if name == "retain" else adapted.get(name, "")
        members.append(Member((f"{path}::{name}",), f"public {declaration}", body(name), note))
    return members


def hash_members():
    def own(name, declaration, body, adapted=""):
        return Member((f"{HASH}::{name}",), f"public {declaration}", body, adapted)

    def trait(identifier, declaration, body, adapted=""):
        return Member((identifier,), f"public {declaration}", body, adapted, HASH)

    keys = {name: "k" for name in ("get", "contains_key", "remove", "get_mut")}
    adapted = {**{name: BORROWED for name in keys}, "into_keys": MOVED, "into_values": MOVED}
    return [
        own("new", "HashMap()", hash_body("new"), RANDOM),
        own("with_capacity", "static <K, V> HashMap<K, V> withCapacity(long capacity)", hash_body("with_capacity"), f"{RANDOM}; the capacity is that of {SIZE}"),
        own("capacity", "long capacity()", hash_body("capacity"), f"that of {SIZE}"),
        own("reserve", "void reserve(long additional)", hash_body("reserve")),
        own("shrink_to", "void shrinkTo(long minCapacity)", hash_body("shrink_to")),
        own("shrink_to_fit", "void shrinkToFit()", hash_body("shrink_to_fit")),
        own("insert", "Option<V> insert(K k, V v)", "Objects.requireNonNull(k);\n        " + hash_body("insert")),
        own("get_key_value", "Option<Tuple2<K, V>> getKeyValue(K k)", "return map.containsKey(k) ? Option.some(new Tuple2<>(held(k), map.get(k))) : Option.none();",
            f"{BORROWED}; {FOUND}"),
        own("remove_entry", "Option<Tuple2<K, V>> removeEntry(K k)",
            "if (!map.containsKey(k)) return Option.none();\n        K held = held(k);\n        growthLeft++;\n        return Option.some(new Tuple2<>(held, map.remove(k)));",
            f"{BORROWED}; {FOUND}"),
        own("extract_if", "HashMapExtractIf<K, V> extractIf(BiPredicate<K, Place<V>> pred)", hash_body("extract_if"),
            "ExtractIf is generic in the key and value only: the closure and allocator types are not part of the Java type"),
        own("drain", "HashMapDrain<K, V> drain()", hash_body("drain"), "the allocator is the global one: Drain has no allocator parameter here"),
        *shared(HASH, "HashMap", hash_body, keys, adapted),
        trait("core::iter::IntoIterator::into_iter", "HashMapIntoIter<K, V> intoIter()",
              "var taken = map;\n        map = new java.util.HashMap<>();\n        growthLeft = capacityOf(buckets);\n"
              "        return new HashMapIntoIter<>(Ends.counted(Ends.mapped(taken.entrySet().iterator(), HashMap::entry), null, taken.size()));",
              "Rust moves the collection into the iterator; here it is left empty"),
        trait("core::clone::Clone::clone", "HashMap<K, V> clone()",
              "var copy = new HashMap<K, V>();\n        for (var entry : map.entrySet()) copy.map.put(Counted.cloned(entry.getKey()), Counted.cloned(entry.getValue()));\n"
              "        copy.buckets = buckets;\n        copy.growthLeft = growthLeft;\n        return copy;", "the copy keeps the capacity, as Rust 1.94's"),
        trait("core::cmp::PartialEq::eq", "boolean eq(HashMap<K, V> other)", generate_traits.EQUALS["HashMap"], COMPARED),
        Member(("core::default::Default::default",), "public static <K, V> HashMap<K, V> default_()", "return new HashMap<>();", RANDOM, HASH),
    ]


def tree_members():
    def own(name, declaration, adapted="", body=None):
        return Member((f"{TREE}::{name}",), f"public {declaration}", body or tree_body(name), adapted or generate_btree.MAP_ADAPTED.get(name, ""))

    def trait(identifier, declaration, body, adapted=""):
        return Member((identifier,), f"public {declaration}", body, adapted, TREE)

    keys = {"get_mut": "key"}
    stored = "return map.containsKey(k) ? Option.some(new Tuple2<>(map.ceilingKey(k), map.get(k))) : Option.none();"
    return [
        own("new", "BTreeMap()"),
        own("insert", "Option<V> insert(K key, V value)", body="Objects.requireNonNull(key);\n        " + tree_body("insert")),
        own("get_key_value", "Option<Tuple2<K, V>> getKeyValue(K k)", body=stored),
        own("remove_entry", "Option<Tuple2<K, V>> removeEntry(K key)",
            body="if (!map.containsKey(key)) return Option.none();\n        K held = map.ceilingKey(key);\n        return Option.some(new Tuple2<>(held, map.remove(key)));"),
        own("first_key_value", "Option<Tuple2<K, V>> firstKeyValue()"),
        own("last_key_value", "Option<Tuple2<K, V>> lastKeyValue()"),
        own("pop_first", "Option<Tuple2<K, V>> popFirst()"),
        own("pop_last", "Option<Tuple2<K, V>> popLast()"),
        own("extract_if", "BTreeMapExtractIf<K, V> extractIf(Tuple2<Bound<K>, Bound<K>> range, BiPredicate<K, Place<V>> pred)",
            "Rust takes any RangeBounds of a borrowed form of the key; here the pair of Bounds of the key type, which is one; ExtractIf is generic "
            "in the key and value only: the range, closure and allocator types are not part of the Java type"),
        own("range", "BTreeMapRange<K, V> range(Tuple2<Bound<K>, Bound<K>> range)"),
        own("range_mut", "BTreeMapRangeMut<K, V> rangeMut(Tuple2<Bound<K>, Bound<K>> range)"),
        own("first_entry", "Option<BTreeMapOccupiedEntry<K, V>> firstEntry()"),
        own("last_entry", "Option<BTreeMapOccupiedEntry<K, V>> lastEntry()"),
        own("append", "void append(BTreeMap<K, V> other)"),
        own("split_off", "BTreeMap<K, V> splitOff(K key)"),
        *shared(TREE, "BTreeMap", tree_body, keys, generate_btree.MAP_ADAPTED),
        trait("core::iter::IntoIterator::into_iter", "BTreeMapIntoIter<K, V> intoIter()",
              "var taken = take();\n        return new BTreeMapIntoIter<>(Ends.counted(Ends.mapped(taken.entrySet().iterator(), BTreeMap::entry), "
              "Ends.mapped(taken.descendingMap().entrySet().iterator(), BTreeMap::entry), taken.size()));",
              "Rust moves the collection into the iterator; here it is left empty"),
        trait("core::clone::Clone::clone", "BTreeMap<K, V> clone()",
              "var copy = new BTreeMap<K, V>();\n        for (var entry : map.entrySet()) copy.map.put(Counted.cloned(entry.getKey()), Counted.cloned(entry.getValue()));\n        return copy;"),
        trait("core::cmp::PartialEq::eq", "boolean eq(BTreeMap<K, V> other)", "return map.size() == other.map.size() && iter().eq(other.iter());", COMPARED),
        trait("core::cmp::Ord::cmp", "Ordering cmp(BTreeMap<K, V> other)", "return iter().cmp(other.iter());"),
        Member(("core::default::Default::default",), "public static <K, V> BTreeMap<K, V> default_()", "return new BTreeMap<>();", "", TREE),
    ]


def helpers(kind):
    return f"""    private static <K, V> Tuple2<K, V> entry(java.util.Map.Entry<K, V> entry) {{
        return new Tuple2<>(entry.getKey(), entry.getValue());
    }}

    /** The value of a map entry as a &mut V. */
    private static <K, V> Place<V> place(java.util.Map.Entry<K, V> entry) {{
        return Place.of(entry::getValue, entry::setValue);
    }}

    private static <K, V> Tuple2<K, Place<V>> placed(java.util.Map.Entry<K, V> entry) {{
        return new Tuple2<>(entry.getKey(), place(entry));
    }}

    /** The entries in Rust's Debug form, in this map's order. */
    @Override public String toString() {{
        var text = new StringBuilder("{{");
        for (var entry : map.entrySet()) {{
            if (text.length() > 1) text.append(", ");
            text.append(dev.rjc.runtime.support.fmt.Shown.text(entry.getKey())).append(": ").append(dev.rjc.runtime.support.fmt.Shown.text(entry.getValue()));
        }}
        return text.append('}}').toString();
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof {kind} && map.equals((({kind}<?, ?>) other).map);
    }}

    @Override public int hashCode() {{
        return map.hashCode();
    }}

    /** The end of the map, which {{@link Mem#drop}} calls: it ends each key and value. Not a Rust function. */
    @Override public void dropped() {{
        for (var entry : map.entrySet()) {{
            Counted.drop(entry.getKey());
            Counted.drop(entry.getValue());
        }}
        map.clear();
    }}
"""


IMPORTS = """import dev.rjc.runtime.Place;
import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.support.Ends;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.BiPredicate;
"""


def hash_class(items):
    impls = families.impl_ids(items, HASH, ("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::default::Default", "core::iter::IntoIterator"))
    missing = {f"#{name}": "the class has no native form, and on the JVM the hasher is not used" for name in ("with_hasher", "with_capacity_and_hasher", "hasher")}
    missing["#try_reserve"] = "its error reports the table's layout, which needs Rust's size of the entry"
    missing["#get_disjoint_mut"] = generate_hash.NOT_PROVIDED["get_disjoint_mut"]
    return f"""{families.HEADER}package dev.rjc.rust;

{IMPORTS}import dev.rjc.runtime.support.HashTables;

/**
 * Rust's {{@code {HASH}}} of any key: equality and hashing are the key's equals and hashCode, Rust's Eq and Hash for the
 * library's values. The maps of primitive keys are their own classes, such as {{@code HashMapI32}}.
 */
{families.rust_tag([HASH] + impls, "", missing)}
public final class HashMap<K, V> implements IntoIterator<Tuple2<K, V>, HashMapIntoIter<K, V>>, dev.rjc.runtime.support.RustEq<HashMap<K, V>>, Counted {{
    private java.util.HashMap<K, V> map = new java.util.HashMap<>();

{generate_hash.table("map", generate_hash.MAP_ENTRY_SIZE)}
    /** The key this map holds that equals {{@code k}}, which is in the map. */
    private K held(K k) {{
        for (K key : map.keySet()) {{
            if (key.equals(k)) return key;
        }}
        throw new IllegalStateException("no such key");
    }}

{helpers("HashMap")}
{"".join(member.java() for member in hash_members())}}}
"""


def tree_class(items):
    impls = families.impl_ids(items, TREE, ("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord",
                                            "core::default::Default", "core::iter::IntoIterator"))
    return f"""{families.HEADER}package dev.rjc.rust;

{IMPORTS}import dev.rjc.runtime.support.RustItems;
import java.util.TreeMap;

/**
 * Rust's {{@code {TREE}}} of any key, in Rust's order of the key (Ord): a String by its UTF-8 bytes, an Option with None
 * first, a tuple by its fields; a class of the program by its {{@code RustOrder}} or {{@code Comparable}}. The maps of
 * primitive keys are their own classes, such as {{@code BTreeMapI32}}.
 */
{families.rust_tag([TREE] + impls)}
public final class BTreeMap<K, V> implements IntoIterator<Tuple2<K, V>, BTreeMapIntoIter<K, V>>, dev.rjc.runtime.support.RustEq<BTreeMap<K, V>>, Counted {{
    private TreeMap<K, V> map = new TreeMap<>(BTreeMap::order);

    private static int order(Object left, Object right) {{
        int order = RustItems.partialCompare(left, right);
        if (order == RustItems.UNORDERED) throw new IllegalArgumentException("a BTreeMap's keys need a total order: " + left + " and " + right + " have none");
        return order;
    }}

    private java.util.NavigableMap<K, V> view(Tuple2<Bound<K>, Bound<K>> range) {{
        K from = Bound.endpoint(range._0()), to = Bound.endpoint(range._1());
        boolean fromIncluded = range._0() instanceof Bound.Included, toIncluded = range._1() instanceof Bound.Included;
        // An empty tree has no root to search, and Rust checks the bounds only while searching.
        if (map.isEmpty()) return map;
        if (from != null && to != null) {{
            int order = order(from, to);
            if (order == 0 && !fromIncluded && !toIncluded) throw new Panic("range start and end are equal and excluded in BTreeMap");
            if (order > 0) throw new Panic("range start is greater than range end in BTreeMap");
            return map.subMap(from, fromIncluded, to, toIncluded);
        }}
        if (from != null) return map.tailMap(from, fromIncluded);
        if (to != null) return map.headMap(to, toIncluded);
        return map;
    }}

    /** The entries, which leave this map empty: what Rust moves out of a map it consumes. */
    private TreeMap<K, V> take() {{
        var taken = map;
        map = new TreeMap<>(taken.comparator());
        return taken;
    }}

    private static <K, V> Option<Tuple2<K, V>> pair(java.util.Map.Entry<K, V> entry) {{
        return entry == null ? Option.none() : Option.some(new Tuple2<>(entry.getKey(), entry.getValue()));
    }}

{helpers("BTreeMap")}
{"".join(member.java() for member in tree_members())}}}
"""


HELPERS = """
    private static <T> String listed(Iterator<T, ?> it) {
        var found = new java.util.ArrayList<String>();
        for (var next = it.next(); next.isSome(); next = it.next()) found.add(d(next.unwrap()));
        return found.toString();
    }

    private static <T> String sorted(Iterator<T, ?> it) {
        var found = new java.util.ArrayList<String>();
        for (var next = it.next(); next.isSome(); next = it.next()) found.add(d(next.unwrap()));
        java.util.Collections.sort(found);
        return found.toString();
    }

    private static HashMap<String, Integer> hashed(String... keys) {
        var map = new HashMap<String, Integer>();
        for (int i = 0; i < keys.length; i++) map.insert(keys[i], i);
        return map;
    }

    private static BTreeMap<String, Integer> tree(String... keys) {
        var map = new BTreeMap<String, Integer>();
        for (int i = 0; i < keys.length; i++) map.insert(keys[i], i);
        return map;
    }
"""

RUST_PRELUDE = r"""use std::{collections::{BTreeMap, HashMap}, rc::Rc};

fn listed<T: std::fmt::Debug>(it: impl Iterator<Item = T>) -> String {
    format!("[{}]", it.map(|x| format!("{:?}", x)).collect::<Vec<_>>().join(", "))
}

fn sorted<T: std::fmt::Debug>(it: impl Iterator<Item = T>) -> String {
    let mut v: Vec<String> = it.map(|x| format!("{:?}", x)).collect();
    v.sort();
    format!("[{}]", v.join(", "))
}

fn hashed(keys: &[&str]) -> HashMap<String, i32> {
    keys.iter().enumerate().map(|(i, k)| (k.to_string(), i as i32)).collect()
}

fn tree(keys: &[&str]) -> BTreeMap<String, i32> {
    keys.iter().enumerate().map(|(i, k)| (k.to_string(), i as i32)).collect()
}

"""


def cases():
    h, t = f"{HASH}::", f"{TREE}::"
    table = [
        (h + "insert", "String", "let mut m = HashMap::new(); let a = m.insert(\"a\".to_string(), 1); let b = m.insert(\"a\".to_string(), 2); format!(\"{:?} {:?} {:?} {} {}\", a, b, m.get(\"a\"), m.len(), m.contains_key(\"b\"))",
         "var m = new HashMap<String, Integer>(); var a = m.insert(\"a\", 1); var b = m.insert(\"a\", 2); return d(a) + \" \" + d(b) + \" \" + d(m.get(\"a\")) + \" \" + m.len() + \" \" + m.containsKey(\"b\");"),
        (h + "remove_entry", "String", "let mut m = hashed(&[\"a\", \"b\"]); let e = m.remove_entry(\"a\"); let k = format!(\"{:?}\", m.get_key_value(\"b\")); let r = m.remove(\"z\"); format!(\"{:?} {} {:?} {}\", e, k, r, m.len())",
         "var m = hashed(\"a\", \"b\"); var e = m.removeEntry(\"a\"); var k = m.getKeyValue(\"b\"); var r = m.remove(\"z\"); return d(e) + \" \" + d(k) + \" \" + d(r) + \" \" + m.len();"),
        (h + "entry", "counting", "let mut m: HashMap<String, i32> = HashMap::new(); for w in [\"x\", \"y\", \"x\", \"x\"] { *m.entry(w.to_string()).or_insert(0) += 1; } sorted(m.iter())",
         "var m = new HashMap<String, Integer>(); for (var w : new String[] {\"x\", \"y\", \"x\", \"x\"}) { var p = m.entry(w).orInsert(0); p.set(p.get() + 1); } return sorted(m.iter());"),
        (h + "get_mut", "String", "let mut m = hashed(&[\"a\", \"b\"]); *m.get_mut(\"b\").unwrap() += 10; for v in m.values_mut() { *v += 1; } m.retain(|_, v| *v > 1); sorted(m.iter())",
         "var m = hashed(\"a\", \"b\"); var p = m.getMut(\"b\").unwrap(); p.set(p.get() + 10); var it = m.valuesMut(); for (var v = it.next(); v.isSome(); v = it.next()) { var q = v.unwrap(); q.set(q.get() + 1); } m.retain((k, v) -> v.get() > 1); return sorted(m.iter());"),
        (h + "capacity", "String", "let mut m: HashMap<String, i32> = HashMap::new(); let a = m.capacity(); m.insert(\"x\".to_string(), 1); let b = m.capacity(); let c = HashMap::<String, i32>::with_capacity(10).capacity(); m.reserve(20); let d = m.capacity(); m.shrink_to_fit(); format!(\"{} {} {} {} {}\", a, b, c, d, m.capacity())",
         "var m = new HashMap<String, Integer>(); var a = m.capacity(); m.insert(\"x\", 1); var b = m.capacity(); var c = HashMap.<String, Integer>withCapacity(10).capacity(); m.reserve(20); var d = m.capacity(); m.shrinkToFit(); return a + \" \" + b + \" \" + c + \" \" + d + \" \" + m.capacity();"),
        (h + "keys", "String", "let m = hashed(&[\"b\", \"a\"]); format!(\"{} {}\", sorted(m.keys()), sorted(m.values()))",
         "var m = hashed(\"b\", \"a\"); return sorted(m.keys()) + \" \" + sorted(m.values());"),
        (h + "drain", "String", "let mut m = hashed(&[\"b\", \"a\"]); let n = m.drain().count(); let c = m.clone(); format!(\"{} {} {} {}\", n, m.len(), m.capacity(), c.capacity())",
         "var m = hashed(\"b\", \"a\"); var n = m.drain().count(); var c = m.clone(); return n + \" \" + m.len() + \" \" + m.capacity() + \" \" + c.capacity();"),
        ("core::cmp::PartialEq::eq", "HashMap String", "let a = hashed(&[\"a\", \"b\"]); let mut b = a.clone(); let s = a == b; b.insert(\"a\".to_string(), 7); format!(\"{} {}\", s, a == b)",
         "var a = hashed(\"a\", \"b\"); var b = a.clone(); var s = a.eq(b); b.insert(\"a\", 7); return s + \" \" + a.eq(b);"),
        ("core::iter::IntoIterator::into_iter", "HashMap tuples", "let mut m = HashMap::new(); m.insert((1, \"a\".to_string()), 7); m.insert((1, \"a\".to_string()), 8); m.insert((0, \"b\".to_string()), 9); sorted(m.into_iter())",
         "var m = new HashMap<Tuple2<Integer, String>, Integer>(); m.insert(new Tuple2<>(1, \"a\"), 7); m.insert(new Tuple2<>(1, \"a\"), 8); m.insert(new Tuple2<>(0, \"b\"), 9); return sorted(m.intoIter());"),
        (t + "insert", "UTF-8 order", r"""let m = tree(&["z", "\u{e9}", "Z", "\u{1F600}", "\u{FF61}", "a"]); format!("{} {:?}", listed(m.keys()), m)""",
         "var m = tree(\"z\", \"\\u00e9\", \"Z\", \"\\ud83d\\ude00\", \"\\uff61\", \"a\"); return listed(m.keys()) + \" \" + m;"),
        (t + "pop_first", "String", "let mut m = tree(&[\"b\", \"a\", \"c\"]); let f = format!(\"{:?} {:?}\", m.first_key_value(), m.last_key_value()); let p = m.pop_first(); let q = m.pop_last(); format!(\"{} {:?} {:?} {:?}\", f, p, q, m)",
         "var m = tree(\"b\", \"a\", \"c\"); var f = d(m.firstKeyValue()) + \" \" + d(m.lastKeyValue()); var p = m.popFirst(); var q = m.popLast(); return f + \" \" + d(p) + \" \" + d(q) + \" \" + m;"),
        (t + "range", "String", "let m = tree(&[\"a\", \"b\", \"c\", \"d\"]); format!(\"{} {}\", listed(m.range(\"b\".to_string()..\"d\".to_string())), listed(m.range(\"b\".to_string()..).rev()))",
         "var m = tree(\"a\", \"b\", \"c\", \"d\"); return listed(m.range(new Tuple2<>(Bound.included(\"b\"), Bound.excluded(\"d\")))) + \" \" + listed(m.range(new Tuple2<>(Bound.included(\"b\"), Bound.<String>unbounded())).rev());"),
        (t + "range", "backwards", "let m = tree(&[\"a\", \"b\"]); listed(m.range(\"b\".to_string()..\"a\".to_string()))",
         "var m = tree(\"a\", \"b\"); return listed(m.range(new Tuple2<>(Bound.included(\"b\"), Bound.excluded(\"a\"))));"),
        (t + "entry", "counting", "let mut m: BTreeMap<String, i32> = BTreeMap::new(); for w in [\"x\", \"y\", \"x\"] { *m.entry(w.to_string()).or_insert(0) += 1; } format!(\"{:?}\", m)",
         "var m = new BTreeMap<String, Integer>(); for (var w : new String[] {\"x\", \"y\", \"x\"}) { var p = m.entry(w).orInsert(0); p.set(p.get() + 1); } return m.toString();"),
        (t + "split_off", "String", "let mut a = tree(&[\"a\", \"b\", \"c\"]); let mut b = a.split_off(\"b\"); let mut c = tree(&[\"x\"]); c.append(&mut b); format!(\"{:?} {} {:?}\", a, b.len(), c)",
         "var a = tree(\"a\", \"b\", \"c\"); var b = a.splitOff(\"b\"); var c = tree(\"x\"); c.append(b); return a + \" \" + b.len() + \" \" + c;"),
        (t + "remove_entry", "String", "let mut m = tree(&[\"a\", \"b\"]); let e = m.remove_entry(\"a\"); let k = format!(\"{:?}\", m.get_key_value(\"b\")); let r = m.remove(\"z\"); format!(\"{:?} {} {:?} {}\", e, k, r, m.len())",
         "var m = tree(\"a\", \"b\"); var e = m.removeEntry(\"a\"); var k = m.getKeyValue(\"b\"); var r = m.remove(\"z\"); return d(e) + \" \" + d(k) + \" \" + d(r) + \" \" + m.len();"),
        (t + "iter", "Option keys", "let m: BTreeMap<Option<i32>, i32> = [(Some(3), 1), (None, 2), (Some(-1), 3)].into_iter().collect(); format!(\"{:?} {}\", m, listed(m.iter().rev()))",
         "var m = new BTreeMap<Option<Integer>, Integer>(); m.insert(Option.some(3), 1); m.insert(Option.none(), 2); m.insert(Option.some(-1), 3); return m + \" \" + listed(m.iter().rev());"),
        ("core::cmp::Ord::cmp", "BTreeMap String", "let a = tree(&[\"a\", \"b\"]); let b = tree(&[\"a\", \"c\"]); let c = a.clone(); format!(\"{:?} {:?} {} {}\", a.cmp(&b), b.cmp(&a), a == c, a < b)",
         "var a = tree(\"a\", \"b\"); var b = tree(\"a\", \"c\"); var c = a.clone(); return a.cmp(b) + \" \" + b.cmp(a) + \" \" + a.eq(c) + \" \" + a.lt(b);"),
        ("core::iter::IntoIterator::into_iter", "BTreeMap String", "let m = tree(&[\"q\", \"p\"]); listed(m.into_iter().rev())", "var m = tree(\"q\", \"p\"); return listed(m.intoIter().rev());"),
    ]
    for path, java in ((h, "HashMap"), (t, "BTreeMap")):
        table.append(("core::clone::Clone::clone", f"{java} of Rc",
                      f"let r = Rc::new(1); let mut s = {java}::new(); s.insert(r.clone(), r.clone()); let c = s.clone(); let n = Rc::strong_count(&r); drop(c); let m = Rc::strong_count(&r); drop(s); format!(\"{{}} {{}} {{}}\", n, m, Rc::strong_count(&r))",
                      f"var r = new Rc<>(1); var s = new {java}<Rc<Integer>, Rc<Integer>>(); s.insert(r.clone(), r.clone()); var c = s.clone(); var n = Rc.strongCount(r); Mem.drop(c); var m = Rc.strongCount(r); Mem.drop(s); return n + \" \" + m + \" \" + Rc.strongCount(r);"))
        # An equal key given later is not the key the map holds.
        table.append((path + "get_key_value", f"{java} holds its key",
                      f"let r = Rc::new(1); let mut m = {java}::new(); m.insert(r.clone(), 5); m.insert(Rc::new(1), 6); let same = Rc::ptr_eq(m.get_key_value(&Rc::new(1)).unwrap().0, &r); let e = m.remove_entry(&Rc::new(1)).unwrap(); format!(\"{{}} {{}} {{}}\", same, Rc::ptr_eq(&e.0, &r), e.1)",
                      f"var r = new Rc<>(1); var m = new {java}<Rc<Integer>, Integer>(); m.insert(r.clone(), 5); m.insert(new Rc<>(1), 6); var same = Rc.ptrEq(m.getKeyValue(new Rc<>(1)).unwrap()._0(), r); var e = m.removeEntry(new Rc<>(1)).unwrap(); return same + \" \" + Rc.ptrEq(e._0(), r) + \" \" + e._1();"))
    return [Case(*case) for case in table]


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs the generic maps (tools/generators/generate_maps.py).",
                             rust_prelude=RUST_PRELUDE, java_helpers=HELPERS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = hash_members() + tree_members()
        generate_cases.check_usable(items, everything)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), JAVA / "HashMap.java": hash_class(items), JAVA / "BTreeMap.java": tree_class(items)}
        self.rust_types = {"HashMap": HASH, "BTreeMap": TREE}
        self.count = self.rules = len(everything)
        self.classes = 2
        self.rows, self.types = [], ()

    def rust_program(self):
        return TABLE.rust_programs()
