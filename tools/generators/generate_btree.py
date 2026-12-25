"""Generate Rust's BTreeSet<T> for every primitive element type that is Ord, with tests against real Rust.

One Java class per element type: BTreeSet<i32> is BTreeSetI32. A BTreeSet shows nothing of its
nodes: what Rust lets a caller see is the set of elements in their order, and the order is the
element type's Ord (unsigned for the unsigned types). The Java class keeps the elements in an
OrderedSet (dev.rjc.runtime.support.tree), a tree with primitive keys, and the map in an OrderedMap.
Functions that visit elements (retain) visit them in ascending
order, as Rust does.

The tests share the collection machinery of tools/generators/generate_deque.py: each state is built by
inserts in both languages, and the result and the set (as Debug prints it) are compared after
every call.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_deque as deque
import generate_families as families
import generate_slice
import generate_walks as walks
import generate_vec

JAVA = families.JAVA
TEST = families.TEST.with_name("RustBTreeSetTest.java")
VECTORS = families.VECTORS.with_name("rust-btreeset.tsv")
SET = "alloc::collections::BTreeSet"


def class_name(t):
    return "BTreeSet" + t.java_class


RULES = {
    "new": "// An empty set.",
    "len": "return set.size();",
    "is_empty": "return set.isEmpty();",
    "clear": "set.clear();",
    "insert": "return set.add(value);",
    # Equal elements of a primitive type are the same value: the one replaced is the one given.
    "replace": """return !set.add(value) ? Option.some(value) : Option.none();""",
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
    # Rust starts at the lower bound of the range's start and tests the end on each element
    # (btree/map.rs 1476-1504, 2039-2075): no pair of bounds panics, unlike range. size_hint is
    # (0, Some(the set's length)), visited elements included (map.rs 2077-2084).
    "extract_if": """var from = Bound.endpoint(range._0());
        var view = from == null ? set : set.tailSet(from, range._0() instanceof Bound.Included);
        return new BTreeSetExtractIf<>(Ends.forward(Ends.extracting(view.iterator(), value -> Bound.past(range._1(), value, set.comparator()),
            pred, value -> value, () -> { })), () -> (long) set.size());""",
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
    "iter": "return new BTreeSetIter<>(Ends.counted(set.iterator(), set.descendingIterator(), set.size()));",
    "range": """var view = view(range);
        return new BTreeSetRange<>(Ends.meeting(view.iterator(), view.descendingIterator()));""",
    # Rust's algorithms, chosen at construction and taken step by step (SetWalk), so that size_hint
    # is Rust's after every item.
    "union": """var walk = SetWalk.union(set, other.set);
        return new BTreeSetUnion<>(Ends.forward(walk), walk::lower, walk::upper);""",
    "intersection": """var walk = SetWalk.intersection(set, other.set);
        return new BTreeSetIntersection<>(Ends.forward(walk), walk::lower, walk::upper);""",
    "difference": """var walk = SetWalk.difference(set, other.set);
        return new BTreeSetDifference<>(Ends.forward(walk), walk::lower, walk::upper);""",
    "symmetric_difference": """var walk = SetWalk.symmetricDifference(set, other.set);
        return new BTreeSetSymmetricDifference<>(Ends.forward(walk), walk::lower, walk::upper);""",
}
NOT_PROVIDED = {}
KEY_RANGE = "Rust takes any RangeBounds of a borrowed form of the key; here the pair of Bounds of the key type, which is one"


def key_bounds(t):
    return f"(core::ops::Bound<{t.rust}>, core::ops::Bound<{t.rust}>)"


def view(t, kind, store, head, tail, sub):
    """The part of an OrderedSet or OrderedMap a range selects, with Rust's panics (btree/search.rs 108-121),
    which an empty tree does not reach (map.rs range: no root, no search)."""
    w = t.wrapper
    return f"""    private {kind}<{w}{', V' if 'Map' in kind else ''}>.Part view(Tuple2<Bound<{w}>, Bound<{w}>> range) {{
        {w} from = Bound.endpoint(range._0()), to = Bound.endpoint(range._1());
        boolean fromIncluded = range._0() instanceof Bound.Included, toIncluded = range._1() instanceof Bound.Included;
        // An empty tree has no root to search, and Rust checks the bounds only while searching.
        if ({'set' if 'Set' in kind else 'map'}.isEmpty()) return {'set' if 'Set' in kind else 'map'}.whole();
        if (from != null && to != null) {{
            int order = {t.compare('from', 'to')};
            if (order == 0 && !fromIncluded && !toIncluded) throw new Panic("range start and end are equal and excluded in {store}");
            if (order > 0) throw new Panic("range start is greater than range end in {store}");
            return {sub};
        }}
        if (from != null) return {tail};
        if (to != null) return {head};
        return {'set' if 'Set' in kind else 'map'}.whole();
    }}
"""


def ordered(t):
    """Whether the keys have the unsigned order, as a Java constant."""
    return "false" if t.signed else "true"


def body(t, name):
    return RULES[name].replace("{B}", class_name(t)).replace("{W}", t.wrapper)


SET_ADAPTED = {name: "Rust takes any borrowed form Q of the element; here the element type itself"
               for name in ("contains", "get", "remove", "take", "split_off")}
SET_ADAPTED.update({name: "the other set is a BTreeSet of the same element type: this class"
                    for name in ("is_disjoint", "is_subset", "is_superset", "union", "intersection", "difference", "symmetric_difference")})
SET_ADAPTED["range"] = KEY_RANGE
SET_ADAPTED["extract_if"] = KEY_RANGE + "; ExtractIf is generic in the element only: the range, closure and allocator types are not part of the Java type"
STATES = [(0, 0, []), (0, 0, [5]), (0, 0, [1, 2, 3]), (0, 0, [7, 9, 4, 1]), (0, 0, [3, 1, 2, 8, 6])]
# The other set of a two-set function. A set of 19 makes BTreeSet's difference and intersection
# search instead of stitch (16 times the length, set.rs 326); [1] and [3, 5, 9] meet [1, 2, 3] at its
# smallest and largest element, where Rust iterates or answers directly.
OTHER_STATES = STATES[:4] + [(0, 0, [1]), (0, 0, [3, 5, 9]), (0, 0, list(range(1, 20)))]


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
        return OTHER_STATES if other else STATES + [(0, 0, list(range(1, 20)))]

    @staticmethod
    def fixed_of(t):
        return {"Q": t.rust, "K": t.rust, "R": key_bounds(t)}


RUST = """fn make_btreeset<T: Ord + Copy>(_capacity: usize, _pops: usize, items: &[T], _filler: T) -> BTreeSet<T> {
    items.iter().copied().collect()
}

fn state_btreeset<T: Debug>(set: &BTreeSet<T>) -> String {
    format!("{:?}", set)
}

"""


def java_make(t):
    return f"""        var made = new {class_name(t)}();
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

import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.support.SetWalk;
import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;
import dev.rjc.runtime.support.KeyKind;
import dev.rjc.runtime.support.tree.OrderedSet;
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
public final class {name}{walks.into_clause("BTreeSet", t)} {{
    private OrderedSet<{w}> set = new OrderedSet<>({ordered(t)}, KeyKind.{t.carrier.upper()});

{view(t, "OrderedSet", "BTreeSet", "set.headSet(to, toIncluded)", "set.tailSet(from, fromIncluded)", "set.subSet(from, fromIncluded, to, toIncluded)")}

    /** The elements in order as Rust's {{@code Debug}} prints the set. */
    @Override public String toString() {{
        var text = new StringBuilder("{{");
        for ({w} value : set) {{
            if (text.length() > 1) text.append(", ");
            text.append({generate_vec.shown(t, "value")});
        }}
        return text.append('}}').toString();
    }}

{chr(10).join(member.java() for member in group if member.java())}}}
"""


def translator(items):
    rules = generate_slice.translator(items)
    for t in families.ELEMENTS:
        for form in (f"BTreeSet<{t.rust}>", f"BTreeSet<{t.rust}, A>"):
            rules.instances[form] = class_name(t)
    return walks.add_instances(rules)


ELEMENTS = [t for t in families.ELEMENTS if not families.is_float(t)]


# The native form of BTreeSet (tools/generators/generate_deque.py NativeForm).
# Its nodes are allocated inside std with no fallible form, so an allocation failure aborts the
# process, as in Rust (owner decision 2026-12-10, D-2026-12-10-15): no reservation is made first.
deque.NATIVE_FORMS[SET] = deque.NativeForm(
    "std::collections::BTreeSet", {}, {}, {}, deque.NATIVE_RESULTS + ("BTreeSet<T>",),
    ("T", "&Q", "&mut Self", "&BTreeSet<T, A>", "&'a BTreeSet<T, A>", "R"))


class Generated:
    """Everything these rules produce, for tools/generate_families.py."""

    def __init__(self, items):
        rules = translator(items)
        for name in RULES:
            if not families.usable(items, f"{SET}::{name}"):
                raise ValueError(f"{SET}::{name} has a rule but is not a stable function on every packaged target")
        self.groups = {t.rust: [SetMember(t, name, items, rules) for name in RULES] + [walks.IntoIterMember(SetMember, t)] for t in ELEMENTS}
        self.files = {JAVA / f"{class_name(families.ELEMENT[rust])}.java": set_class(families.ELEMENT[rust], group)
                      for rust, group in self.groups.items()}
        self.files[TEST] = deque.test_class(self.groups, SPEC)
        self.rust_types = {class_name(families.ELEMENT[rust]): SET for rust in self.groups}
        self.count = sum(len(group) for group in self.groups.values())
        self.rules = len(RULES)
        self.classes = len(self.groups)
        self.rows = deque.native_rows(self.groups)
        self.types = deque.native_types(self.groups, class_name, deque.NATIVE_FORMS[SET])

    def rust_program(self):
        return deque.rust_program(self.groups, SPEC)


# ---- BTreeMap<K, V>: one class per key type, generic in the value -------------------------------

MAP = "alloc::collections::BTreeMap"
MAP_TEST = families.TEST.with_name("RustBTreeMapTest.java")
MAP_VECTORS = families.VECTORS.with_name("rust-btreemap.tsv")


def map_class_name(t):
    return "BTreeMap" + t.java_class


MAP_RULES = {
    "new": "// An empty map.",
    "len": "return map.size();",
    "is_empty": "return map.isEmpty();",
    "clear": "map.clear();",
    "insert": """int before = map.size();
        V old = map.put(key, value);
        return map.size() == before ? Option.some(old) : Option.none();""",
    "get": "V held = map.get(key);\n        return held != null || map.containsKey(key) ? Option.some(held) : Option.none();",
    "get_key_value": "return get(k).map(value -> new Tuple2<>(k, value));",
    "contains_key": "return map.containsKey(key);",
    "remove": """int before = map.size();
        V old = map.remove(key);
        return map.size() == before ? Option.none() : Option.some(old);""",
    "remove_entry": "return remove(key).map(value -> new Tuple2<>(key, value));",
    "first_key_value": "return pair(map.firstEntry());",
    "last_key_value": "return pair(map.lastEntry());",
    "pop_first": "return pair(map.pollFirstEntry());",
    "pop_last": "return pair(map.pollLastEntry());",
    "retain": "map.entrySet().removeIf(entry -> !f.test(entry.getKey(), Place.of(entry::getValue, entry::setValue)));",
    "extract_if": """var from = Bound.endpoint(range._0());
        var view = from == null ? map : map.tailMap(from, range._0() instanceof Bound.Included);
        return new BTreeMapExtractIf<>(Ends.forward(Ends.extracting(view.entrySet().iterator(), entry -> Bound.past(range._1(), entry.getKey(), map.comparator()),
            entry -> pred.test(entry.getKey(), Place.of(entry::getValue, entry::setValue)), {B}::entry, () -> { })), () -> (long) map.size());""",
    "get_mut": "return map.containsKey(key) ? Option.some(Place.of(() -> map.get(key), value -> map.put(key, value))) : Option.none();",
    "iter_mut": "return new BTreeMapIterMut<>(Ends.counted(Ends.mapped(map.entrySet().iterator(), {B}::placed), Ends.mapped(map.descendingMap().entrySet().iterator(), {B}::placed), map.size()));",
    "values_mut": "return new BTreeMapValuesMut<>(Ends.counted(Ends.mapped(map.entrySet().iterator(), {B}::place), Ends.mapped(map.descendingMap().entrySet().iterator(), {B}::place), map.size()));",
    "range_mut": """var view = view(range);
        return new BTreeMapRangeMut<>(Ends.meeting(view.entrySet().iterator(), view.descendingMap().entrySet().iterator(), {B}::placed));""",
    "entry": """return map.containsKey(key) ? new BTreeMapEntry.Occupied<>(new BTreeMapOccupiedEntry<>(map, key, () -> { }, () -> { }))
            : new BTreeMapEntry.Vacant<>(new BTreeMapVacantEntry<>(map, key, () -> { }, () -> { }));""",
    "first_entry": "return map.isEmpty() ? Option.none() : Option.some(new BTreeMapOccupiedEntry<>(map, map.firstKey(), () -> { }, () -> { }));",
    "last_entry": "return map.isEmpty() ? Option.none() : Option.some(new BTreeMapOccupiedEntry<>(map, map.lastKey(), () -> { }, () -> { }));",
    # A key of other already in this map takes other's value, as in Rust.
    "append": """if (other == this) throw new IllegalArgumentException("a map cannot be appended to itself");
        map.putAll(other.map);
        other.map.clear();""",
    "split_off": """var tail = new {B}<V>();
        var part = map.tailMap(key, true);
        tail.map.putAll(part);
        part.clear();
        return tail;""",
    "iter": "return new BTreeMapIter<>(Ends.counted(Ends.mapped(map.entrySet().iterator(), {B}::entry), Ends.mapped(map.descendingMap().entrySet().iterator(), {B}::entry), map.size()));",
    "keys": "return new BTreeMapKeys<>(Ends.counted(map.keySet().iterator(), map.descendingKeySet().iterator(), map.size()));",
    "values": "return new BTreeMapValues<>(Ends.counted(map.values().iterator(), map.descendingMap().values().iterator(), map.size()));",
    "into_keys": """var taken = take();
        return new BTreeMapIntoKeys<>(Ends.counted(taken.keySet().iterator(), taken.descendingKeySet().iterator(), taken.size()));""",
    "into_values": """var taken = take();
        return new BTreeMapIntoValues<>(Ends.counted(taken.values().iterator(), taken.descendingMap().values().iterator(), taken.size()));""",
    "range": """var view = view(range);
        return new BTreeMapRange<>(Ends.meeting(Ends.mapped(view.entrySet().iterator(), {B}::entry), Ends.mapped(view.descendingMap().entrySet().iterator(), {B}::entry)));""",
}
BORROWED = "Rust takes any borrowed form Q of the key; here the key type itself"
MAP_ADAPTED = {"get_mut": BORROWED, "range_mut": KEY_RANGE,
               **{name: BORROWED for name in ("get", "get_key_value", "contains_key", "remove", "remove_entry", "split_off")},
               "append": "the other map has the same key and value types: this class with V",
               "into_keys": "Rust moves the map; here it is left empty", "into_values": "Rust moves the map; here it is left empty",
               "range": KEY_RANGE}
MAP_NOT_PROVIDED = {}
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
        return walks.pairs(MAP_RULES[name]).replace("{B}", map_class_name(t))

    @staticmethod
    def adapted(name):
        return MAP_ADAPTED.get(name)

    @staticmethod
    def states_of(t, other):
        return MAP_STATES[:4] if other else MAP_STATES

    @staticmethod
    def fixed_of(t):
        return {"Q": t.rust, "T": t.rust, "R": key_bounds(t)}


# A state's values are 10 times the position of the key in the list: keys 7;9 give {7: 0, 9: 10}.
MAP_RUST = """fn make_btreemap<K: Ord + Copy>(_capacity: usize, _pops: usize, items: &[K], _filler: K) -> BTreeMap<K, i32> {
    items.iter().enumerate().map(|(index, &key)| (key, index as i32 * 10)).collect()
}

fn state_btreemap<K: Debug>(map: &BTreeMap<K, i32>) -> String {
    format!("{:?}", map)
}

"""


def map_java_make(t):
    return f"""        var made = new {map_class_name(t)}<Integer>();
        if (!parts[2].isEmpty()) {{
            String[] keys = parts[2].split(";");
            for (int index = 0; index < keys.length; index++) made.insert({families.java_parse(t.carrier, "keys[index]")}, index * 10);
        }}
        return made;"""


MAP_SPEC = deque.Spec("BTreeMap", MapMember, "RustBTreeMapTest", "rust-btreemap.tsv", MAP_RUST, map_java_make, java_state)


def map_class(t, group):
    name, w = map_class_name(t), t.wrapper
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.support.SetWalk;
import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;
import dev.rjc.runtime.support.KeyKind;
import dev.rjc.runtime.support.tree.OrderedMap;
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
public final class {name}<V>{walks.into_clause("BTreeMap", t)} {{
    private OrderedMap<{w}, V> map = new OrderedMap<>({ordered(t)}, KeyKind.{t.carrier.upper()});

{view(t, "OrderedMap", "BTreeMap", "map.headMap(to, toIncluded)", "map.tailMap(from, fromIncluded)", "map.subMap(from, fromIncluded, to, toIncluded)")}
    private static <V> Tuple2<{w}, V> entry(java.util.Map.Entry<{w}, V> entry) {{
        return new Tuple2<>(entry.getKey(), entry.getValue());
    }}

    /** The value of a map entry as a &mut V. */
    private static <V> Place<V> place(java.util.Map.Entry<{w}, V> entry) {{
        return Place.of(entry::getValue, entry::setValue);
    }}

    private static <V> Tuple2<{w}, Place<V>> placed(java.util.Map.Entry<{w}, V> entry) {{
        return new Tuple2<>(entry.getKey(), place(entry));
    }}

    /** The entries, which leave this map empty: what Rust moves out of a map it consumes. */
    private OrderedMap<{w}, V> take() {{
        var taken = map;
        map = taken.fresh();
        return taken;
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
            text.append({generate_vec.shown(t, "key")}).append(": ").append(dev.rjc.runtime.support.fmt.Shown.text(entry.getValue()));
        }}
        return text.append('}}').toString();
    }}

{chr(10).join(member.java() for member in group if member.java())}}}
"""


def map_translator(items):
    rules = generate_slice.translator(items)
    for t in families.ELEMENTS:
        for form in (f"BTreeMap<{t.rust}, V>", f"BTreeMap<{t.rust}, V, A>"):
            rules.instances[form] = map_class_name(t) + "<V>"
    return walks.add_instances(rules)


# The native form of BTreeMap: as BTreeSet's (its nodes may abort on allocation failure, D-2026-12-10-15),
# keyed by the primitive, generic in a Copy value V.
deque.NATIVE_FORMS[MAP] = deque.NativeForm(
    "std::collections::BTreeMap", {}, {}, {},
    deque.MAP_RESULTS + ("BTreeMap<K, V>",), ("K", "V", "&Q", "&mut Self", "R"), valued=True)


class MapGenerated:
    """Everything the BTreeMap rules produce, for tools/generate_families.py."""

    def __init__(self, items):
        rules = map_translator(items)
        for name in MAP_RULES:
            if not families.usable(items, f"{MAP}::{name}"):
                raise ValueError(f"{MAP}::{name} has a rule but is not a stable function on every packaged target")
        import generate_entries
        self.groups = {t.rust: [MapMember(t, name, items, rules) for name in MAP_RULES] + [walks.IntoIterMember(MapMember, t)]
                       + generate_entries.generated(items).cases("BTreeMap", MapMember, t) for t in ELEMENTS}
        self.files = {JAVA / f"{map_class_name(families.ELEMENT[rust])}.java": map_class(families.ELEMENT[rust], group)
                      for rust, group in self.groups.items()}
        self.files[MAP_TEST] = deque.test_class(self.groups, MAP_SPEC)
        self.rust_types = {map_class_name(families.ELEMENT[rust]): MAP for rust in self.groups}
        self.count = sum(len(group) for group in self.groups.values())
        self.rules = len(MAP_RULES)
        self.classes = len(self.groups)
        self.rows = deque.native_rows(self.groups)
        self.types = deque.native_types(self.groups, map_class_name, deque.NATIVE_FORMS[MAP])

    def rust_program(self):
        return deque.rust_program(self.groups, MAP_SPEC)
