"""Generate Rust's HashSet<T> and HashMap<K, V> for every primitive key type, with tests against real Rust.

One Java class per element (key) type; the map is generic in its value: HashSetI32, HashMapI32<V>.
The elements live in an IntegerSet or IntegerMap (dev.rjc.runtime.support.hash), tables with primitive keys. What Rust shows beyond the elements is the
capacity, which follows hashbrown 0.16.1 (the version std 1.94.1 pins, Cargo.toml line 23):
src/raw/mod.rs capacity_to_buckets 105, bucket_mask_to_capacity 184, shrink_to 889, reserve 955,
find_or_find_insert_index 1161 (insert reserves one place before it looks for the key),
reserve_rehash_inner 2781, clear_no_drop 3207, erase 3249. The class keeps hashbrown's bucket count
and growth_left; capacity() is items + growth_left.

Two limits, stated where they apply:
- The smallest table depends on hashbrown's group width, 16 with SSE2 on x86_64 and 8 elsewhere,
  and on the size of an entry. The Java class follows x86_64. A map's entry holds a Java reference
  for the value, so its smallest table is the one for entries of 4 bytes or more.
- After a removal Rust marks the slot empty or deleted depending on where the hashes put the
  neighbouring elements, and a deleted slot is not given back to growth_left. Rust's capacity after
  a removal is therefore not determined by the calls; the Java class gives the slot back, which is
  one of Rust's outcomes, and the tests compare the contents only after a removal.

Iteration order is unspecified in Rust; the tests compare sorted contents.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_deque as deque
import generate_disjoint
import generate_families as families
import generate_shrink
import generate_state
import generate_slice
import generate_walks as walks
import generate_vec

JAVA = families.JAVA
SET = "std::collections::HashSet"
MAP = "std::collections::HashMap"
SET_TEST = families.TEST.with_name("RustHashSetTest.java")
SET_VECTORS = families.VECTORS.with_name("rust-hashset.tsv")
MAP_TEST = families.TEST.with_name("RustHashMapTest.java")
MAP_VECTORS = families.VECTORS.with_name("rust-hashmap.tsv")
ELEMENTS = [t for t in families.ELEMENTS if not families.is_float(t)]


def set_class_name(t):
    return "HashSet" + t.java_class


def map_class_name(t):
    return "HashMap" + t.java_class


def table(store, entry_bytes):
    """hashbrown's bucket count and growth_left, for a class whose elements are in `store`."""
    return f"""    /** hashbrown's smallest capacity for an entry of this size, by the group width of this machine. */
    private static final int MIN_CAPACITY = HashTables.minCapacity({entry_bytes});

    /** hashbrown's bucket count, 0 for its empty singleton, and the places left before it grows. */
    private int buckets;
    private int growthLeft;

    /** hashbrown's bucket_mask_to_capacity. */
    private static int capacityOf(int buckets) {{
        if (buckets == 0) return 0;
        int mask = buckets - 1;
        return mask < 8 ? mask : buckets / 8 * 7;
    }}

    /** hashbrown's capacity_to_buckets. A table past what a Java array can index panics as an overflow. */
    private static int bucketsFor(long capacity) {{
        if (capacity < 0 || capacity > 1L << 28) throw new Panic("Hash table capacity overflow");
        if (capacity < 15) {{
            long smallest = Math.max(MIN_CAPACITY, capacity);
            return smallest < 4 ? 4 : smallest < 8 ? 8 : 16;
        }}
        long adjusted = capacity * 8 / 7;
        return (int) Long.highestOneBit(adjusted - 1) << 1;
    }}

    /** A table for the given capacity, holding the present elements: with_capacity and resize. */
    private void table(long capacity) {{
        if (capacity == 0) {{
            buckets = 0;
            growthLeft = 0;
            return;
        }}
        buckets = bucketsFor(capacity);
        growthLeft = capacityOf(buckets) - {store}.size();
    }}

    /** hashbrown's reserve: rehash in place when half the table is enough, otherwise grow. */
    private void reserveFor(long additional) {{
        if (Long.compareUnsigned(additional, growthLeft) <= 0) return;
        long items = {store}.size() + additional;
        if (items < 0) throw new Panic("Hash table capacity overflow");
        int full = capacityOf(buckets);
        if (items <= full / 2) growthLeft = full - {store}.size();
        else table(Math.max(items, full + 1L));
    }}

    /** hashbrown's shrink_to. */
    private void shrinkFor(long minCapacity) {{
        long least = Long.compareUnsigned(minCapacity, {store}.size()) > 0 ? minCapacity : {store}.size();
        if (least == 0) {{
            buckets = 0;
            growthLeft = 0;
            return;
        }}
        if (least < 0 || least > 1L << 28) return;
        if (bucketsFor(least) < buckets) table(least);
    }}
"""


COMMON = {
    "with_capacity": """var made = new {X}();
        made.table(capacity);
        return made;""",
    "capacity": "return {store}.size() + growthLeft;",
    "len": "return {store}.size();",
    "is_empty": "return {store}.isEmpty();",
    "clear": """{store}.clear();
        growthLeft = capacityOf(buckets);""",
    "reserve": "reserveFor(additional);",
    "shrink_to": "shrinkFor(minCapacity);",
    "shrink_to_fit": "shrinkFor(0);",
}
SET_RULES = {
    "new": "// An empty set.",
    **COMMON,
    "insert": """reserveFor(1);
        if (!set.add(value)) return false;
        growthLeft--;
        return true;""",
    # Equal elements of a primitive type are the same value: the one replaced is the one given.
    "replace": """reserveFor(1);
        if (set.contains(value)) return Option.some(value);
        set.add(value);
        growthLeft--;
        return Option.none();""",
    "contains": "return set.contains(value);",
    "get": "return set.contains(value) ? Option.some(value) : Option.none();",
    "remove": """if (!set.remove(value)) return false;
        growthLeft++;
        return true;""",
    "take": "return remove(value) ? Option.some(value) : Option.none();",
    "retain": """int before = set.size();
        set.removeIf(value -> !f.test(value));
        growthLeft += before - set.size();""",
    # hashbrown's ExtractIf removes an element when next reaches it and has no Drop.
    # size_hint is (0, the items the raw table iterator has not visited) (hash/set.rs 1851-1854).
    "extract_if": """long total = set.size();
        long[] visited = {0};
        return new HashSetExtractIf<>(Ends.forward(Ends.extracting(set.iterator(), value -> false, value -> {
            visited[0]++;
            return pred.test(value);
        }, value -> value, () -> growthLeft++)), () -> total - visited[0]);""",
    # hashbrown's try_reserve and reserve_rehash with Fallibility::Fallible (raw/mod.rs 975-987, 999,
    # 2781), capacity_to_buckets 105-165 and TableLayout::calculate_layout_for 218-237, for an entry of
    # {Z} bytes and the control groups of this machine (HashTables.GROUP_WIDTH, at least every entry's
    # alignment, so it is also the table's alignment). A table a Java array cannot index (more than 2^28 buckets)
    # is refused as AllocError with Rust's layout.
    "try_reserve": """if (Long.compareUnsigned(additional, growthLeft) <= 0) return Result.ok(Tuple0.UNIT);
        long items = {store}.size() + additional;
        if (Long.compareUnsigned(items, {store}.size()) < 0) return Result.err(TryReserveError.capacityOverflow());
        int full = capacityOf(buckets);
        if (items <= full / 2 && items >= 0) {
            growthLeft = full - {store}.size();
            return Result.ok(Tuple0.UNIT);
        }
        long capacity = Long.compareUnsigned(items, full + 1L) > 0 ? items : full + 1L;
        long count;
        if (Long.compareUnsigned(capacity, 15) < 0) count = bucketsFor(capacity);
        else if (Long.compareUnsigned(capacity, Long.divideUnsigned(-1L, 8)) > 0) return Result.err(TryReserveError.capacityOverflow());
        else count = Long.highestOneBit(Long.divideUnsigned(capacity * 8, 7) - 1) << 1;
        if (Long.compareUnsigned(count, Long.divideUnsigned(-1L, {Z})) > 0) return Result.err(TryReserveError.capacityOverflow());
        long width = HashTables.GROUP_WIDTH;
        long offset = count * {Z} + width - 1 & -width, size = offset + count + width;
        if (offset < 0 || size < 0 || size > Long.MAX_VALUE - (width - 1)) return Result.err(TryReserveError.capacityOverflow());
        if (count > 1L << 28) return Result.err(TryReserveError.allocError(size, width));
        table(capacity);
        return Result.ok(Tuple0.UNIT);""",
    "is_disjoint": """for ({W} value : other.set) {
            if (set.contains(value)) return false;
        }
        return true;""",
    "is_subset": "return other.set.containsAll(set);",
    "is_superset": "return set.containsAll(other.set);",
    "iter": "return new HashSetIter<>(Ends.counted(set.iterator(), null, set.size()));",
    # Rust's drain empties the table as clear does (hashbrown RawDrain's drop: clear_no_drop).
    "drain": """var drained = new java.util.ArrayList<>(set);
        clear();
        return new HashSetDrain<>(Ends.counted(drained.iterator(), null, drained.size()));""",
    # std's own set operations (hash/set.rs 651-748), taken step by step (SetWalk) for size_hint.
    "union": """var walk = SetWalk.hashUnion(set, other.set);
        return new HashSetUnion<>(Ends.forward(walk), walk::lower, walk::upper);""",
    "intersection": """var walk = SetWalk.hashIntersection(set, other.set);
        return new HashSetIntersection<>(Ends.forward(walk), walk::lower, walk::upper);""",
    "difference": """var walk = SetWalk.hashDifference(set, other.set);
        return new HashSetDifference<>(Ends.forward(walk), walk::lower, walk::upper);""",
    "symmetric_difference": """var walk = SetWalk.hashSymmetricDifference(set, other.set);
        return new HashSetSymmetricDifference<>(Ends.forward(walk), walk::lower, walk::upper);""",
}
MAP_RULES = {
    "new": "// An empty map.",
    "try_reserve": SET_RULES["try_reserve"],
    **{name: body.replace("new {X}()", "new {X}<V>()") for name, body in COMMON.items()},
    "insert": """reserveFor(1);
        int before = map.size();
        V old = map.put(k, v);
        if (map.size() == before) return Option.some(old);
        growthLeft--;
        return Option.none();""",
    "get": "V held = map.get(k);\n        return held != null || map.containsKey(k) ? Option.some(held) : Option.none();",
    "get_key_value": "return map.containsKey(k) ? Option.some(new Tuple2<>(k, map.get(k))) : Option.none();",
    "contains_key": "return map.containsKey(k);",
    "remove": """if (!map.containsKey(k)) return Option.none();
        growthLeft++;
        return Option.some(map.remove(k));""",
    "remove_entry": "return remove(k).map(value -> new Tuple2<>(k, value));",
    "retain": """int before = map.size();
        map.entrySet().removeIf(entry -> !f.test(entry.getKey(), Place.of(entry::getValue, entry::setValue)));
        growthLeft += before - map.size();""",
    "extract_if": """long total = map.size();
        long[] visited = {0};
        return new HashMapExtractIf<>(Ends.forward(Ends.extracting(map.entrySet().iterator(), entry -> false, entry -> {
            visited[0]++;
            return pred.test(entry.getKey(), Place.of(entry::getValue, entry::setValue));
        }, {X}::entry, () -> growthLeft++)), () -> total - visited[0]);""",
    "iter": "return new HashMapIter<>(Ends.counted(Ends.mapped(map.entrySet().iterator(), {X}::entry), null, map.size()));",
    "keys": "return new HashMapKeys<>(Ends.counted(map.keySet().iterator(), null, map.size()));",
    "get_mut": "return map.containsKey(k) ? Option.some(Place.of(() -> map.get(k), value -> map.put(k, value))) : Option.none();",
    "iter_mut": "return new HashMapIterMut<>(Ends.counted(Ends.mapped(map.entrySet().iterator(), {X}::placed), null, map.size()));",
    "values_mut": "return new HashMapValuesMut<>(Ends.counted(Ends.mapped(map.entrySet().iterator(), {X}::place), null, map.size()));",
    # hashbrown's rustc_entry reserves one place before it returns a vacant entry (rustc_entry.rs 45).
    "entry": """if (map.containsKey(key)) return new HashMapEntry.Occupied<>(new HashMapOccupiedEntry<>(map, key, () -> growthLeft--, () -> growthLeft++));
        reserveFor(1);
        return new HashMapEntry.Vacant<>(new HashMapVacantEntry<>(map, key, () -> growthLeft--, () -> growthLeft++));""",
    "values": "return new HashMapValues<>(Ends.counted(map.values().iterator(), null, map.size()));",
    "into_keys": """var taken = map;
        map = map.fresh();
        return new HashMapIntoKeys<>(Ends.counted(taken.keySet().iterator(), null, taken.size()));""",
    "into_values": """var taken = map;
        map = map.fresh();
        return new HashMapIntoValues<>(Ends.counted(taken.values().iterator(), null, taken.size()));""",
    "drain": """var drained = new java.util.ArrayList<Tuple2<{W}, V>>();
        for (var entry : map.entrySet()) drained.add(entry(entry));
        clear();
        return new HashMapDrain<>(Ends.counted(drained.iterator(), null, drained.size()));""",
}
REMOVING = ("remove", "take", "retain", "remove_entry", "extract_if")
BORROWED = "Rust takes any borrowed form Q of the key; here the key type itself"
SET_ADAPTED = {**{name: BORROWED for name in ("contains", "get", "remove", "take")},
               **{name: "the other set is a HashSet of the same element type with the default hasher: this class"
                  for name in ("is_disjoint", "is_subset", "is_superset")},
               "new": "the hasher is no part of the Java type: here RandomState", "with_capacity": "the hasher is no part of the Java type: here RandomState",
               "drain": "the allocator is the global one: Drain has no allocator parameter here",
               "try_reserve": "a table a Java array cannot index (more than 2^28 buckets) is refused as AllocError, where Rust's allocator may give it",
               "extract_if": "ExtractIf is generic in the element only: the closure and allocator types are not part of the Java type",
               **{name: "the other set is a HashSet of the same element type with the default hasher: this class"
                  for name in ("union", "intersection", "difference", "symmetric_difference")}}
# A Java value is a reference: the map's entry is laid out as (K, a pointer), 16 bytes aligned to 8 for
# every key type, which is Rust's layout for HashMap<K, Box<V>>; the tests compare with that map.
MAP_ENTRY_SIZE = 16
MAP_ADAPTED = {**{name: BORROWED for name in ("get", "get_key_value", "contains_key", "remove", "remove_entry")},
               "get_mut": BORROWED,
               "new": "the hasher is no part of the Java type: here RandomState",
               "with_capacity": "the hasher is no part of the Java type: here RandomState; a static method of a class generic in V declares V itself",
               "into_keys": "Rust moves the map; here it is left empty", "into_values": "Rust moves the map; here it is left empty",
               "try_reserve": "a Java value is a reference: the table's layout is that of (K, a pointer), as Rust's for HashMap<K, Box<V>>; "
                              "a table a Java array cannot index (more than 2^28 buckets) is refused as AllocError, where Rust's allocator may give it"}
NOT_PROVIDED = {
    "get_disjoint_mut": "an array of N borrowed keys: arrays of references have no rule yet",
    "get_disjoint_unchecked_mut": "unsafe",
}
# Not provided yet: name -> what it waits for (written into each class's @Rust(missing)).
MISSING = {"#hasher": "the hasher is no part of the Java type, and only native code hashes with it"}
STATES = [(0, 0, []), (0, 0, [5]), (2, 0, [1, 2, 3]), (0, 0, [7, 9, 4, 1]), (16, 0, [3, 1, 2, 8, 6])]


class SetMember(deque.Member):
    PATH, SHORT = SET, "HashSet"
    CONTENTS_ONLY = REMOVING

    @staticmethod
    def class_of(t):
        return set_class_name(t)

    @staticmethod
    def body_of(t, name):
        return SET_RULES[name].replace("{X}", set_class_name(t)).replace("{W}", t.wrapper).replace("{store}", "set").replace("{Z}", str(t.width // 8))

    @staticmethod
    def adapted(name):
        return SET_ADAPTED.get(name)

    @staticmethod
    def states_of(t, other):
        return STATES[:4] if other else STATES

    @staticmethod
    def fixed_of(t):
        return {"Q": t.rust}


class MapMember(deque.Member):
    PATH, SHORT = MAP, "HashMap"
    RUST_ARGUMENTS = "{t}, i32"
    CONTENTS_ONLY = REMOVING

    def __init__(self, t, name, items, rules):
        super().__init__(t, name, items, rules)
        if self.translation.static:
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
        return MAP_RULES[name].replace("{X}", map_class_name(t)).replace("{store}", "map").replace("{W}", t.wrapper).replace("{Z}", str(MAP_ENTRY_SIZE))

    def rust_cases(self):
        code = super().rust_cases()
        # The Java value is a reference: Rust's map of boxed values has the same layout.
        return code.replace("make_hashmap::<", "make_hashmap_boxed::<") if self.name == "try_reserve" else code

    @staticmethod
    def adapted(name):
        return MAP_ADAPTED.get(name)

    @staticmethod
    def states_of(t, other):
        return STATES[:4] if other else STATES

    @staticmethod
    def fixed_of(t):
        return {"Q": t.rust}


# A state is capacity:0:elements: with_capacity, then the elements inserted in order.
SET_RUST = """fn make_hashset<T: std::hash::Hash + Eq + Copy>(capacity: usize, _pops: usize, items: &[T], _filler: T) -> HashSet<T> {
    let mut set = HashSet::with_capacity(capacity);
    for &item in items { set.insert(item); }
    set
}

fn contents_hashset<T: Debug + Ord>(set: &HashSet<T>) -> String {
    let mut items: Vec<&T> = set.iter().collect();
    items.sort();
    format!("{:?}", items)
}

fn state_hashset<T: Debug + Ord>(set: &HashSet<T>) -> String {
    format!("{}:{}", set.capacity(), contents_hashset(set))
}

"""
MAP_RUST = """fn make_hashmap<K: std::hash::Hash + Eq + Copy>(capacity: usize, _pops: usize, items: &[K], _filler: K) -> HashMap<K, i32> {
    let mut map = HashMap::with_capacity(capacity);
    for (index, &key) in items.iter().enumerate() { map.insert(key, index as i32 * 10); }
    map
}

fn make_hashmap_boxed<K: std::hash::Hash + Eq + Copy>(capacity: usize, _pops: usize, items: &[K], _filler: K) -> HashMap<K, Box<i32>> {
    let mut map = HashMap::with_capacity(capacity);
    for (index, &key) in items.iter().enumerate() { map.insert(key, Box::new(index as i32 * 10)); }
    map
}

fn contents_hashmap<K: Debug + Ord, V: std::fmt::Display + Ord>(map: &HashMap<K, V>) -> String {
    let mut items: Vec<(&K, &V)> = map.iter().collect();
    items.sort();
    let shown: Vec<String> = items.iter().map(|(key, value)| format!("{:?}: {}", key, value)).collect();
    format!("{{{}}}", shown.join(", "))
}

fn state_hashmap<K: Debug + Ord, V: std::fmt::Display + Ord>(map: &HashMap<K, V>) -> String {
    format!("{}:{}", map.capacity(), contents_hashmap(map))
}

"""


def set_make(t):
    return f"""        var made = {set_class_name(t)}.withCapacity(Long.parseLong(parts[0]));
        if (!parts[2].isEmpty()) {{
            for (String element : parts[2].split(";")) made.insert({families.java_parse(t.carrier, "element")});
        }}
        return made;"""


def map_make(t):
    return f"""        var made = {map_class_name(t)}.<Integer>withCapacity(Long.parseLong(parts[0]));
        if (!parts[2].isEmpty()) {{
            String[] keys = parts[2].split(";");
            for (int index = 0; index < keys.length; index++) made.insert({families.java_parse(t.carrier, "keys[index]")}, index * 10);
        }}
        return made;"""


SET_SPEC = deque.Spec("HashSet", SetMember, "RustHashSetTest", "rust-hashset.tsv", SET_RUST, set_make,
                      lambda t: 'return made.capacity() + ":" + made.sorted();', lambda t: "return made.sorted();")
MAP_SPEC = deque.Spec("HashMap", MapMember, "RustHashMapTest", "rust-hashmap.tsv", MAP_RUST, map_make,
                      lambda t: 'return made.capacity() + ":" + made.sorted();', lambda t: "return made.sorted();")


def set_class(t, group):
    name, w = set_class_name(t), t.wrapper
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.support.HashTables;
import dev.rjc.runtime.support.SetWalk;
import dev.rjc.runtime.support.KeyKind;
import dev.rjc.runtime.support.hash.IntegerSet;
import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;
import java.util.function.Predicate;

/**
 * Rust's {{@code HashSet<{t.rust}>}}: an unordered set of {{@code {t.carrier}}}. Java
 * generics cannot hold a primitive, so each element type has its own class.
 *
 * <p>The capacity follows hashbrown's tables (x86_64 group width); after a removal Rust may keep a
 * slot that this class gives back, which Rust allows. The order of the elements is unspecified, as
 * in Rust. Where Rust panics, these methods throw {{@link Panic}}.
 */
@Rust(value = "{SET}", instance = "HashSet<{t.rust}>", part = "HashSet<{t.rust}>"{families.missing_tag(MISSING)})
public final class {name}{walks.into_clause("HashSet", t)} {{
    private IntegerSet<{w}> set = new IntegerSet<>(KeyKind.{t.carrier.upper()});
{table("set", t.width // 8)}
    /** The elements in {{@code {t.rust}}}'s order, as a sorted Debug list. Not a Rust function. */
    public String sorted() {{
        var ordered = new java.util.ArrayList<>(set);
        ordered.sort((a, b) -> {t.compare('a', 'b')});
        var text = new StringBuilder("[");
        for ({w} value : ordered) {{
            if (text.length() > 1) text.append(", ");
            text.append({generate_vec.shown(t, "value")});
        }}
        return text.append(']').toString();
    }}

{chr(10).join(member.java() for member in group if member.java())}{generate_state.members("HashSet", t)}}}
"""


def map_class(t, group):
    name, w = map_class_name(t), t.wrapper
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.support.HashTables;
import dev.rjc.runtime.support.SetWalk;
import dev.rjc.runtime.support.KeyKind;
import dev.rjc.runtime.support.hash.IntegerMap;
import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;
import java.util.function.BiPredicate;

/**
 * Rust's {{@code HashMap<{t.rust}, V>}}: an unordered map from {{@code {t.carrier}}}
 * keys to values of any class. Java generics cannot hold a primitive key, so each key type has its
 * own class; the value is the type parameter.
 *
 * <p>The capacity follows hashbrown's tables (x86_64 group width, entries of 4 bytes or more);
 * after a removal Rust may keep a slot that this class gives back, which Rust allows. The order of
 * the entries is unspecified, as in Rust.
 */
@Rust(value = "{MAP}", instance = "HashMap<{t.rust}>", part = "HashMap<{t.rust}>"{families.missing_tag(MISSING)})
public final class {name}<V>{walks.into_clause("HashMap", t)} {{
    private IntegerMap<{w}, V> map = new IntegerMap<>(KeyKind.{t.carrier.upper()});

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
{table("map", MAP_ENTRY_SIZE)}
    /** The entries in the key type's order, as {{@code {{k: v, ...}}}}. Not a Rust function. */
    public String sorted() {{
        var keys = new java.util.ArrayList<>(map.keySet());
        keys.sort((a, b) -> {t.compare('a', 'b')});
        var text = new StringBuilder("{{");
        for ({w} key : keys) {{
            if (text.length() > 1) text.append(", ");
            text.append({generate_vec.shown(t, "key")}).append(": ").append(map.get(key));
        }}
        return text.append('}}').toString();
    }}

{chr(10).join(member.java() for member in group if member.java())}{generate_disjoint.map_members(t)}{generate_state.members("HashMap", t)}}}
"""


def translator(items):
    rules = generate_slice.translator(items)
    for t in families.ELEMENTS:
        for form in ("HashSet<{t}>", "HashSet<{t}, RandomState>", "HashSet<{t}, S, A>"):
            for prefix in ("", "std::collections::"):
                rules.instances[prefix + form.format(t=t.rust)] = set_class_name(t)
        for form in ("HashMap<{t}, V>", "HashMap<{t}, V, RandomState>", "HashMap<{t}, V, S, A>"):
            for prefix in ("", "std::collections::"):
                rules.instances[prefix + form.format(t=t.rust)] = map_class_name(t) + "<V>"
    return walks.add_instances(rules)


# The native form of HashSet (tools/generators/generate_deque.py NativeForm). hashbrown (0.16.1 src/raw/mod.rs
# insert: find, then `reserve(1)` when the slot found is EMPTY and growth_left is 0) allocates
# inside std, so the wrapper calls try_reserve(1) first when the value is absent: with growth left,
# that is a no-op, as in Rust; without, it is the reserve Rust makes. One difference: after removals
# Rust may put the value in a DELETED slot without reserving, where try_reserve(1) may resize. The
# capacity Rust leaves there is unspecified, and the JVM class already gives a slot back
# (CONTENTS_ONLY). with_capacity allocates inside std: here it is an empty set and try_reserve,
# which reaches the same bucket count (capacity_to_buckets of the same number). BTreeSet and
# LinkedList have no native form: their nodes are allocated inside std with no fallible form, and
# stable Rust cannot turn that failure into an error (set_alloc_error_hook and -Zoom=panic are unstable).
_SET_INSERT = ("let value = a1 as {{T}};\n"
               "    if !a0.contains(&value) {{ __rjc_reserved::<{{T}}>(a0.len(), 1, a0.try_reserve(1))?; }}\n"
               "    __rjc_catch(move || a0.{call})")
deque.NATIVE_FORMS[SET] = deque.NativeForm(
    "std::collections::HashSet",
    {"reserve": ("a1 as usize", False)},
    {"with_capacity": "let mut set = std::collections::HashSet::new();\n"
                      "    __rjc_reserved::<{T}>(0, a0 as usize, set.try_reserve(a0 as usize))?;\n    Ok(set)",
     "insert": _SET_INSERT.format(call="insert(value)"),
     "replace": _SET_INSERT.format(call="replace(value).map(|old| old as {C})"),
     **generate_shrink.SET_BODIES},
    deque.NOT_NATIVE, deque.NATIVE_RESULTS + ("std::collections::HashSet<T, RandomState>",),
    ("usize", "T", "&Q", "&std::collections::HashSet<T, S, A>", "&'a std::collections::HashSet<T, S, A>"))


# The native form of HashMap: as HashSet's, keyed by the primitive, generic in a Copy value V.
deque.NATIVE_FORMS[MAP] = deque.NativeForm(
    "std::collections::HashMap",
    {"reserve": ("a1 as usize", False)},
    {"with_capacity": "let mut map = std::collections::HashMap::new();\n"
                      "    __rjc_reserved::<({T}, V)>(0, a0 as usize, map.try_reserve(a0 as usize))?;\n    Ok(map)",
     "insert": "let key = a1 as {T};\n"
               "    if !a0.contains_key(&key) { __rjc_reserved::<({T}, V)>(a0.len(), 1, a0.try_reserve(1))?; }\n"
               "    __rjc_catch(move || a0.insert(key, a2))",
     # hashbrown 0.16.1 rustc_entry.rs 34-53: a missing key reserves one place before the vacant entry.
     "entry": "let key = a1 as {T};\n"
              "    if !a0.contains_key(&key) { __rjc_reserved::<({T}, V)>(a0.len(), 1, a0.try_reserve(1))?; }\n"
              "    __rjc_catch(move || a0.entry(key))",
     **generate_shrink.MAP_BODIES},
    deque.NOT_NATIVE,
    deque.MAP_RESULTS + ("std::collections::HashMap<K, V, RandomState>",),
    ("usize", "K", "V", "&Q"), valued=True)


class Generated:
    """Everything the HashSet or HashMap rules produce, for tools/generate_families.py."""

    def __init__(self, items, kind):
        rules = translator(items)
        path, table_rules, member, spec, naming, test, make = (
            (SET, SET_RULES, SetMember, SET_SPEC, set_class_name, SET_TEST, set_class) if kind == "set" else
            (MAP, MAP_RULES, MapMember, MAP_SPEC, map_class_name, MAP_TEST, map_class))
        for name in table_rules:
            if not families.usable(items, f"{path}::{name}"):
                raise ValueError(f"{path}::{name} has a rule but is not a stable function on every packaged target")
        self.spec = spec
        import generate_entries
        cases = (lambda t: generate_entries.generated(items).cases("HashMap", member, t)) if kind == "map" else (lambda t: [])
        self.groups = {t.rust: [member(t, name, items, rules) for name in table_rules] + [walks.IntoIterMember(member, t)] + cases(t)
                       for t in ELEMENTS}
        self.files = {JAVA / f"{naming(families.ELEMENT[rust])}.java": make(families.ELEMENT[rust], group)
                      for rust, group in self.groups.items()}
        self.files[test] = deque.test_class(self.groups, spec)
        self.rust_types = {naming(families.ELEMENT[rust]): path for rust in self.groups}
        self.count = sum(len(group) for group in self.groups.values())
        self.rules = len(table_rules)
        self.classes = len(self.groups)
        self.rows = deque.native_rows(self.groups)
        self.types = deque.native_types(self.groups, naming, deque.NATIVE_FORMS[path])

    def rust_program(self):
        return deque.rust_program(self.groups, self.spec)
