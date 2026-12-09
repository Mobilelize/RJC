"""Generate Rust's BTreeSet<T> for every primitive element type that is Ord, with tests against real Rust.

One Java class per element type: BTreeSet<i32> is BTreeSetI32. A BTreeSet shows nothing of its
nodes: what Rust lets a caller see is the set of elements in their order, and the order is the
element type's Ord (unsigned for the unsigned types). The Java class keeps the elements in a
java.util.TreeSet ordered by that Ord; the boxed representation is a first form, to be replaced if
measurement shows it matters. Functions that visit elements (retain) visit them in ascending
order, as Rust does.

The tests share the collection machinery of tools/generate_deque.py: each state is built by
inserts in both languages, and the result and the set (as Debug prints it) are compared after
every call.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_deque as deque
import generate_families as families
import generate_slice
import generate_vec

JAVA = families.JAVA
TEST = families.TEST.with_name("RustBTreeSetTest.java")
VECTORS = families.VECTORS.with_name("rust-btreeset.tsv")
SET = "alloc::collections::BTreeSet"


def class_name(t):
    return "BTreeSet" + t.java_class


RULES = {
    "new": "return new {B}();",
    "len": "return set.size();",
    "is_empty": "return set.isEmpty();",
    "clear": "set.clear();",
    "insert": "return set.add(value);",
    # Equal elements of a primitive type are the same value: the one replaced is the one given.
    "replace": """boolean had = set.contains(value);
        set.add(value);
        return had ? Option.some(value) : Option.none();""",
    "contains": "return set.contains(value);",
    "get": "return set.contains(value) ? Option.some(value) : Option.none();",
    "remove": "return set.remove(value);",
    "take": "return set.remove(value) ? Option.some(value) : Option.none();",
    "first": "return set.isEmpty() ? Option.none() : Option.some(set.first());",
    "last": "return set.isEmpty() ? Option.none() : Option.some(set.last());",
    "pop_first": """{W} value = set.pollFirst();
        return value == null ? Option.none() : Option.some(value);""",
    "pop_last": """{W} value = set.pollLast();
        return value == null ? Option.none() : Option.some(value);""",
    "retain": "set.removeIf(value -> !f.test(value));",
    "append": """if (other == this) throw new IllegalArgumentException("a set cannot be appended to itself");
        set.addAll(other.set);
        other.set.clear();""",
    "split_off": """var tail = new {B}();
        var part = set.tailSet(value, true);
        tail.set.addAll(part);
        part.clear();
        return tail;""",
    "is_disjoint": """for ({W} value : other.set) {
            if (set.contains(value)) return false;
        }
        return true;""",
    "is_subset": "return other.set.containsAll(set);",
    "is_superset": "return set.containsAll(other.set);",
}
NOT_PROVIDED = {name: "needs an iterator class" for name in
                ("iter", "range", "union", "intersection", "difference", "symmetric_difference", "extract_if")}


def body(t, name):
    return RULES[name].replace("{B}", class_name(t)).replace("{W}", t.wrapper)


SET_ADAPTED = {name: "Rust takes any borrowed form Q of the element; here the element type itself"
               for name in ("contains", "get", "remove", "take", "split_off")}
SET_ADAPTED.update({name: "the other set is a BTreeSet of the same element type: this class"
                    for name in ("is_disjoint", "is_subset", "is_superset")})
STATES = [(0, 0, []), (0, 0, [5]), (0, 0, [1, 2, 3]), (0, 0, [7, 9, 4, 1]), (0, 0, [3, 1, 2, 8, 6])]


class SetMember(deque.Member):
    PATH, SHORT = SET, "BTreeSet"

    @staticmethod
    def class_of(t):
        return class_name(t)

    @staticmethod
    def body_of(t, name):
        return body(t, name)

    @staticmethod
    def adapted(name):
        return SET_ADAPTED.get(name)

    @staticmethod
    def states_of(t, other):
        return STATES[:4] if other else STATES

    @staticmethod
    def fixed_of(t):
        return {"Q": t.rust}


RUST = """fn make_btreeset<T: Ord + Copy>(_capacity: usize, _pops: usize, items: &[T], _filler: T) -> BTreeSet<T> {
    items.iter().copied().collect()
}

fn state_btreeset<T: Debug>(set: &BTreeSet<T>) -> String {
    format!("{:?}", set)
}

"""


def java_make(t):
    return f"""        var made = {class_name(t)}.new_();
        if (!parts[2].isEmpty()) {{
            for (String element : parts[2].split(";")) made.insert({families.java_parse(t.carrier, "element")});
        }}
        return made;"""


def java_state(t):
    return "return made.toString();"


SPEC = deque.Spec("BTreeSet", SetMember, "RustBTreeSetTest", "rust-btreeset.tsv", RUST, java_make, java_state)


def set_class(t, group):
    name, w = class_name(t), t.wrapper
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Rust's {{@code BTreeSet<{t.rust}>}}: an ordered set of {{@code {t.carrier}}}. Java generics cannot hold
 * a primitive, so each element type has its own class.
 *
 * <p>The elements are kept in {{@code {t.rust}}}'s order (unsigned for an unsigned type), which is the
 * order Rust shows them in; Rust's B-tree nodes are not visible to a caller and are not copied.
 * Where Rust panics, these methods throw {{@link Panic}}.
 */
@Rust(value = "{SET}", instance = "BTreeSet<{t.rust}>", part = "BTreeSet<{t.rust}>")
public final class {name} {{
    private final TreeSet<{w}> set = new TreeSet<>((a, b) -> {t.compare('a', 'b')});

    private {name}() {{
    }}

    /** The elements in order as Rust's {{@code Debug}} prints the set. */
    @Override public String toString() {{
        var text = new StringBuilder("{{");
        for ({w} value : set) {{
            if (text.length() > 1) text.append(", ");
            text.append({generate_vec.shown(t, "value")});
        }}
        return text.append('}}').toString();
    }}

{chr(10).join(member.java() for member in group)}}}
"""


def translator(items):
    rules = generate_slice.translator(items)
    for t in families.ELEMENTS:
        for form in (f"BTreeSet<{t.rust}>", f"BTreeSet<{t.rust}, A>"):
            rules.instances[form] = class_name(t)
    return rules


ELEMENTS = [t for t in families.ELEMENTS if not families.is_float(t)]


class Generated:
    """Everything these rules produce, for tools/generate_families.py."""

    def __init__(self, items):
        rules = translator(items)
        for name in RULES:
            if not families.usable(items, f"{SET}::{name}"):
                raise ValueError(f"{SET}::{name} has a rule but is not a stable function on every packaged target")
        self.groups = {t.rust: [SetMember(t, name, items, rules) for name in RULES] for t in ELEMENTS}
        self.files = {JAVA / f"{class_name(families.ELEMENT[rust])}.java": set_class(families.ELEMENT[rust], group)
                      for rust, group in self.groups.items()}
        self.files[TEST] = deque.test_class(self.groups, SPEC)
        self.rust_types = {class_name(families.ELEMENT[rust]): SET for rust in self.groups}
        self.count = sum(len(group) for group in self.groups.values())
        self.rules = len(RULES)
        self.classes = len(self.groups)
        self.rows, self.types = [], ()

    def rust_program(self):
        return deque.rust_program(self.groups, SPEC)


# ---- BTreeMap<K, V>: one class per key type, generic in the value -------------------------------

MAP = "alloc::collections::BTreeMap"
MAP_TEST = families.TEST.with_name("RustBTreeMapTest.java")
MAP_VECTORS = families.VECTORS.with_name("rust-btreemap.tsv")


def map_class_name(t):
    return "BTreeMap" + t.java_class


MAP_RULES = {
    "new": "return new {B}<>();",
    "len": "return map.size();",
    "is_empty": "return map.isEmpty();",
    "clear": "map.clear();",
    "insert": """boolean had = map.containsKey(key);
        V old = map.put(key, value);
        return had ? Option.some(old) : Option.none();""",
    "get": "return map.containsKey(key) ? Option.some(map.get(key)) : Option.none();",
    "get_key_value": "return map.containsKey(k) ? Option.some(new Tuple2<>(k, map.get(k))) : Option.none();",
    "contains_key": "return map.containsKey(key);",
    "remove": "return map.containsKey(key) ? Option.some(map.remove(key)) : Option.none();",
    "remove_entry": "return map.containsKey(key) ? Option.some(new Tuple2<>(key, map.remove(key))) : Option.none();",
    "first_key_value": "return pair(map.firstEntry());",
    "last_key_value": "return pair(map.lastEntry());",
    "pop_first": "return pair(map.pollFirstEntry());",
    "pop_last": "return pair(map.pollLastEntry());",
    "retain": "map.entrySet().removeIf(entry -> !f.test(entry.getKey(), entry.getValue()));",
    # A key of other already in this map takes other's value, as in Rust.
    "append": """if (other == this) throw new IllegalArgumentException("a map cannot be appended to itself");
        map.putAll(other.map);
        other.map.clear();""",
    "split_off": """var tail = new {B}<V>();
        var part = map.tailMap(key, true);
        tail.map.putAll(part);
        part.clear();
        return tail;""",
}
BORROWED = "Rust takes any borrowed form Q of the key; here the key type itself"
MAP_ADAPTED = {"retain": "the predicate reads the value; Rust's may change it through &mut V",
               **{name: BORROWED for name in ("get", "get_key_value", "contains_key", "remove", "remove_entry", "split_off")},
               "new": "a static method of a class generic in the value V declares V itself",
               "append": "the other map has the same key and value types: this class with V"}
MAP_NOT_PROVIDED = {
    **{name: "needs an iterator class" for name in ("iter", "iter_mut", "keys", "values", "values_mut", "into_keys",
                                                    "into_values", "range", "range_mut", "extract_if")},
    **{name: "gives &mut V or an entry" for name in ("get_mut", "entry", "first_entry", "last_entry")},
}
MAP_STATES = [(0, 0, []), (0, 0, [5]), (0, 0, [1, 2, 3]), (0, 0, [7, 9, 4, 1]), (0, 0, [3, 1, 2, 8, 6])]


class MapMember(deque.Member):
    PATH, SHORT = MAP, "BTreeMap"
    RUST_ARGUMENTS = "{t}, i32"

    def __init__(self, t, name, items, rules):
        super().__init__(t, name, items, rules)
        if self.translation.static:
            # A static method of a generic class declares the value type itself.
            self.translation.type_parameters = ["V"] + self.translation.type_parameters

    @staticmethod
    def class_of(t):
        return map_class_name(t)

    @classmethod
    def self_class_of(cls, t):
        return map_class_name(t) + "<V>"

    @classmethod
    def java_type_of(cls, t):
        return map_class_name(t) + "<Integer>"

    @staticmethod
    def body_of(t, name):
        return MAP_RULES[name].replace("{B}", map_class_name(t))

    @staticmethod
    def adapted(name):
        return MAP_ADAPTED.get(name)

    @staticmethod
    def states_of(t, other):
        return MAP_STATES[:4] if other else MAP_STATES

    @staticmethod
    def fixed_of(t):
        return {"Q": t.rust}


# A state's values are 10 times the position of the key in the list: keys 7;9 give {7: 0, 9: 10}.
MAP_RUST = """fn make_btreemap<K: Ord + Copy>(_capacity: usize, _pops: usize, items: &[K], _filler: K) -> BTreeMap<K, i32> {
    items.iter().enumerate().map(|(index, &key)| (key, index as i32 * 10)).collect()
}

fn state_btreemap<K: Debug>(map: &BTreeMap<K, i32>) -> String {
    format!("{:?}", map)
}

"""


def map_java_make(t):
    return f"""        var made = {map_class_name(t)}.<Integer>new_();
        if (!parts[2].isEmpty()) {{
            String[] keys = parts[2].split(";");
            for (int index = 0; index < keys.length; index++) made.insert({families.java_parse(t.carrier, "keys[index]")}, index * 10);
        }}
        return made;"""


MAP_SPEC = deque.Spec("BTreeMap", MapMember, "RustBTreeMapTest", "rust-btreemap.tsv", MAP_RUST, map_java_make, java_state)


def map_class(t, group):
    name, w = map_class_name(t), t.wrapper
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;
import java.util.TreeMap;
import java.util.function.BiPredicate;

/**
 * Rust's {{@code BTreeMap<{t.rust}, V>}}: an ordered map from {{@code {t.carrier}}} keys to values of any
 * class. Java generics cannot hold a primitive key, so each key type has its own class; the value
 * is the type parameter.
 *
 * <p>The entries are kept in the key type's order (unsigned for an unsigned type), which is the
 * order Rust shows them in; Rust's B-tree nodes are not visible to a caller and are not copied.
 */
@Rust(value = "{MAP}", instance = "BTreeMap<{t.rust}>", part = "BTreeMap<{t.rust}>")
public final class {name}<V> {{
    private final TreeMap<{w}, V> map = new TreeMap<>((a, b) -> {t.compare('a', 'b')});

    private {name}() {{
    }}

    private static <V> Option<Tuple2<{w}, V>> pair(java.util.Map.Entry<{w}, V> entry) {{
        return entry == null ? Option.none() : Option.some(new Tuple2<>(entry.getKey(), entry.getValue()));
    }}

    /** The entries in order as Rust's {{@code Debug}} prints the map. */
    @Override public String toString() {{
        var text = new StringBuilder("{{");
        for (var entry : map.entrySet()) {{
            if (text.length() > 1) text.append(", ");
            {w} key = entry.getKey();
            text.append({generate_vec.shown(t, "key")}).append(": ").append(entry.getValue());
        }}
        return text.append('}}').toString();
    }}

{chr(10).join(member.java() for member in group)}}}
"""


def map_translator(items):
    rules = generate_slice.translator(items)
    for t in families.ELEMENTS:
        for form in (f"BTreeMap<{t.rust}, V>", f"BTreeMap<{t.rust}, V, A>"):
            rules.instances[form] = map_class_name(t) + "<V>"
    return rules


class MapGenerated:
    """Everything the BTreeMap rules produce, for tools/generate_families.py."""

    def __init__(self, items):
        rules = map_translator(items)
        for name in MAP_RULES:
            if not families.usable(items, f"{MAP}::{name}"):
                raise ValueError(f"{MAP}::{name} has a rule but is not a stable function on every packaged target")
        self.groups = {t.rust: [MapMember(t, name, items, rules) for name in MAP_RULES] for t in ELEMENTS}
        self.files = {JAVA / f"{map_class_name(families.ELEMENT[rust])}.java": map_class(families.ELEMENT[rust], group)
                      for rust, group in self.groups.items()}
        self.files[MAP_TEST] = deque.test_class(self.groups, MAP_SPEC)
        self.rust_types = {map_class_name(families.ELEMENT[rust]): MAP for rust in self.groups}
        self.count = sum(len(group) for group in self.groups.values())
        self.rules = len(MAP_RULES)
        self.classes = len(self.groups)
        self.rows, self.types = [], ()

    def rust_program(self):
        return deque.rust_program(self.groups, MAP_SPEC)
