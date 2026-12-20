"""Generate the entry API of Rust's BTreeMap and HashMap: Entry, OccupiedEntry and VacantEntry.

Each Rust type is one Java class generic in K and V, as Rust's is: BTreeMapEntry<K, V> is a sealed
interface with a record per variant (Vacant, Occupied), like Option. An entry holds the map's
java.util map and its key. A `&mut V` an entry gives out is a dev.rjc.runtime.Place over that map
value (rust_signature.Translator.places).

HashMap's entry follows hashbrown 0.16.1 src/rustc_entry.rs: rustc_entry (34-53) reserves one place
before it returns a vacant entry, and a vacant insert (512) uses that place without growing. The
map class passes the entry what to do to its capacity count when an entry inserts or removes.

Rust functions not written: Entry::or_default, declared in MISSING (V: Default; Java cannot make a
V without a function, which or_insert_with already takes).

The map classes' entry, first_entry and last_entry are rules of their generators; the tests here
run every entry function from states and keys built as the Rust program builds them.

Called by tools/generate_families.py and the map generators; no command line of its own.
"""

import re

import generate_families as families

JAVA = families.JAVA
KINDS = {"BTreeMap": "alloc::collections::btree_map", "HashMap": "std::collections::hash_map"}
ENTRY_RULES = {
    "key": "return this instanceof Occupied<K, V> occupied ? occupied.entry().key() : ((Vacant<K, V>) this).entry().key();",
    "or_insert": "return this instanceof Occupied<K, V> occupied ? occupied.entry().intoMut() : ((Vacant<K, V>) this).entry().insert({a0});",
    "or_insert_with": "return this instanceof Occupied<K, V> occupied ? occupied.entry().intoMut() : ((Vacant<K, V>) this).entry().insert({a0}.get());",
    "or_insert_with_key": """if (this instanceof Occupied<K, V> occupied) return occupied.entry().intoMut();
        var vacant = ((Vacant<K, V>) this).entry();
        return vacant.insert({a0}.apply(vacant.key()));""",
    "and_modify": """if (this instanceof Occupied<K, V> occupied) {a0}.accept(occupied.entry().getMut());
        return this;""",
    "insert_entry": """if (!(this instanceof Occupied<K, V> occupied)) return ((Vacant<K, V>) this).entry().insertEntry({a0});
        occupied.entry().insert({a0});
        return occupied.entry();""",
}
OCCUPIED_RULES = {
    "key": "return key;",
    "get": "return map.get(key);",
    "get_mut": "return Place.of(() -> map.get(key), value -> map.put(key, value));",
    "into_mut": "return getMut();",
    "insert": "return map.put(key, {a0});",
    "remove": """removed.run();
        return map.remove(key);""",
    "remove_entry": """removed.run();
        return new Tuple2<>(key, map.remove(key));""",
}
VACANT_RULES = {
    "key": "return key;",
    "into_key": "return key;",
    "insert": """map.put(key, {a0});
        inserted.run();
        return Place.of(() -> map.get(key), written -> map.put(key, written));""",
    "insert_entry": """map.put(key, {a0});
        inserted.run();
        return new {P}OccupiedEntry<>(map, key, inserted, removed);""",
}
TYPES = {"Entry": ENTRY_RULES, "OccupiedEntry": OCCUPIED_RULES, "VacantEntry": VACANT_RULES}
ADAPTED = {"Entry::key": "Rust gives &K; here the key", "OccupiedEntry::key": "Rust gives &K; here the key",
           "VacantEntry::key": "Rust gives &K; here the key"}
# Not provided yet: name -> what it waits for (written into Entry's @Rust(missing)).
MISSING = {"#or_default": "V: Default; Java cannot make a value of a type parameter, so the JVM body has no Default of V; "
                          "or_insert_with takes the function"}


def java_class(prefix, name):
    return prefix + name


def normalized(text):
    return re.sub(r"'\w+,?\s*", "", text)


def add_instances(rules):
    """Teach a translator the entry types, generic and for every key type."""
    for prefix, module in KINDS.items():
        for name in TYPES:
            for path in (f"{module}::{name}", name if prefix == "BTreeMap" else None):
                if path is None:
                    continue
                for rest in ("", ", A"):
                    rules.instances.setdefault(f"{path}<K, V{rest}>", f"{java_class(prefix, name)}<K, V>")
                    for t in families.ELEMENTS:
                        rules.instances.setdefault(f"{path}<{t.rust}, V{rest}>", f"{java_class(prefix, name)}<{t.wrapper}, V>")
    return rules


class EntryFunction:
    """One function of an entry type, translated from its snapshot row."""

    def __init__(self, prefix, type_name, name, items, rules):
        self.prefix, self.type_name, self.name = prefix, type_name, name
        self.path = f"{KINDS[prefix]}::{type_name}::{name}"
        self.item = items[self.path]
        own = f"{java_class(prefix, type_name)}<K, V>"
        self.translation = rules.translate(self.path, self.item, "", own)
        if self.translation.reasons:
            raise ValueError(f"{self.path} has no Java signature: {'; '.join(self.translation.reasons)}")

    def java(self):
        import rust_signature
        body = TYPES[self.type_name][self.name].replace("{P}", self.prefix)
        for index, (name, _) in enumerate(self.translation.parameters):
            body = body.replace(f"{{a{index}}}", name)
        reasons = [ADAPTED.get(f"{self.type_name}::{self.name}")]
        reasons += [note for note in self.translation.notes if note == rust_signature.Translator.PLACE_NOTE]
        adapted = f', adapted = "{"; ".join(reason for reason in reasons if reason)}"' if any(reasons) else ""
        modifier = "default " if self.type_name == "Entry" else "public "
        return (f"    /**\n     * {{@code {self.path}}}: {{@code {self.item['signature']}}}.\n     */\n"
                f'    @Rust(value = "#{self.name}"{adapted})\n'
                f"    {modifier}{self.translation.java(java_class(self.prefix, self.type_name))} {{\n        {body}\n    }}\n")


def entry_file(prefix, functions):
    module = KINDS[prefix]
    entry, occupied, vacant = (java_class(prefix, name) for name in TYPES)
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Rust's {{@code {module}::Entry}}: a key's place in a map, vacant or occupied, one record per
 * variant. The map's {{@code entry}} gives it; the entry keeps the map from changing meanwhile, as
 * Rust's borrow does.
 */
@Rust(value = "{module}::Entry", adapted = "one record per variant; the allocator is the global one"{families.missing_tag(MISSING)})
public sealed interface {entry}<K, V> permits {entry}.Vacant, {entry}.Occupied {{
    /** {{@code {module}::Entry::Vacant}}. */
    @Rust("#Vacant")
    record Vacant<K, V>({vacant}<K, V> entry) implements {entry}<K, V> {{}}

    /** {{@code {module}::Entry::Occupied}}. */
    @Rust("#Occupied")
    record Occupied<K, V>({occupied}<K, V> entry) implements {entry}<K, V> {{}}

{chr(10).join(function.java() for function in functions)}}}
"""


def slot_file(prefix, type_name, functions):
    module, name = KINDS[prefix], java_class(prefix, type_name)
    what = "an occupied entry: a key in the map and its value" if type_name == "OccupiedEntry" \
        else "a vacant entry: a key not in the map, and its place"
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {module}::{type_name}}}: {what}. It reads and writes the map it came from, which does
 * not change meanwhile, as Rust's borrow keeps it.
 */
@Rust(value = "{module}::{type_name}", adapted = "holds the map and the key; the allocator is the global one")
public final class {name}<K, V> {{
    private final java.util.Map<K, V> map;
    private final K key;
    private final Runnable inserted;
    private final Runnable removed;

    /**
     * The entry of {{@code key}} in {{@code map}}; {{@code inserted}} and {{@code removed}} tell the map's
     * class that an entry function added or took away an entry. Not a Rust function.
     */
    public {name}(java.util.Map<K, V> map, K key, Runnable inserted, Runnable removed) {{
        this.map = map;
        this.key = key;
        this.inserted = inserted;
        this.removed = removed;
    }}

{chr(10).join(function.java() for function in functions)}}}
"""


# ---- tests ----------------------------------------------------------------------------------------

def rust_shown_result(kind, t, prefix):
    """Rust that shows the result `r` of an entry function, or None."""
    shown = lambda expression: families.rust_shown(t, expression)
    kind = normalized(kind)
    module = KINDS[prefix]
    std = module.replace("alloc::", "std::")       # the path a program outside alloc writes
    if kind in ("&K",):
        return shown("*r")
    if kind == "K":
        return shown("r")
    if kind in ("&V", "V"):
        return "r.to_string()"
    if kind == "&mut V":
        return "{ let s = r.to_string(); *r = 5; s }"
    if kind == "(K, V)":
        return f'format!("{{}}|{{}}", {shown("r.0")}, r.1)'
    if kind == "Self" or kind.split("<")[0] in (f"{module}::Entry", "Entry"):
        return (f'match &r {{ {std}::Entry::Occupied(o) => format!("occupied {{}}|{{}}", {shown("*o.key()")}, o.get()), '
                f'{std}::Entry::Vacant(e) => format!("vacant {{}}", {shown("*e.key()")}) }}')
    if kind.split("<")[0] in (f"{module}::OccupiedEntry", "OccupiedEntry"):
        return f'format!("{{}}|{{}}", {shown("*r.key()")}, r.get())'
    if kind.startswith("Option<") and "OccupiedEntry" in kind:
        return f'match r {{ Some(r) => format!("{{}}|{{}}", {shown("*r.key()")}, r.get()), None => String::from("none") }}'
    return None


def rust_format(kind, t):
    """For the shared collection tests: the result of a map function that is an entry type."""
    for prefix, module in KINDS.items():
        if module in kind or (prefix == "BTreeMap" and re.match(r"(Option<)?(Occupied)?Entry<", normalized(kind))):
            return rust_shown_result(kind, t, prefix)
    return None


JAVA_SHOW = "".join(f"""        if (value instanceof {prefix}Entry.Occupied<?, ?> entry) return "occupied " + show(entry.entry().key()) + "|" + show(entry.entry().get());
        if (value instanceof {prefix}Entry.Vacant<?, ?> entry) return "vacant " + show(entry.entry().key());
        if (value instanceof {prefix}OccupiedEntry<?, ?> entry) return show(entry.key()) + "|" + show(entry.get());
""" for prefix in KINDS)


def closures(t):
    """(Rust, Java) of the closures the entry functions take, by Java type."""
    lit, java = (lambda value: families.element_literal(t, value)), (lambda value: families.element_java(t, value))
    return {
        "Supplier": ("|| 30", "() -> 30"),
        "Function": (f"|k: &{t.rust}| if *k == {lit(1)} {{ 1 }} else {{ 2 }}", f"k -> {t.compare('k', java(1))} == 0 ? 1 : 2"),
        "Consumer": ("|v: &mut i32| *v += 1", "p -> p.set(p.get() + 1)"),
    }


class EntryCase:
    """The tests of one entry function for one key type, run from map states and keys."""

    def __init__(self, member_class, t, function):
        self.member_class, self.t, self.function = member_class, t, function
        self.short = member_class.SHORT
        self.identifier = f"{self.short}<{t.rust}>::{function.type_name}.{function.name}"

    def java(self):
        return ""

    def keys(self):
        return [1, 7, self.t.values()[-2]]

    def state_name(self):
        return "contents" if self.short == "HashMap" and self.function.name in ("remove", "remove_entry") else "state"

    def argument(self, index):
        kind = self.function.translation.parameters[index][1]
        rust, java = closures(self.t).get(kind.split("<")[0], ("30", "30"))
        return rust, java

    def rust_cases(self):
        import generate_deque as deque
        t, function, module = self.t, self.function, KINDS[self.short].replace("alloc::", "std::")
        literal = lambda value: families.element_literal(t, value)
        rows = ", ".join(f'("{deque.state_text(t, s)}", {s[0]}usize, {s[1]}usize, &[{", ".join(literal(e) for e in s[2])}] as &[{t.rust}])'
                         for s in self.member_class.states_of(t, False))
        keys = ", ".join(f'("{families.element_text(t, value)}", {literal(value)})' for value in self.keys())
        arguments = ", ".join(self.argument(index)[0] for index in range(len(function.translation.parameters)))
        shown = rust_shown_result(function.item["signature"].split("->")[-1].strip() if "->" in function.item["signature"] else "()", t, self.short)
        if function.type_name == "Entry":
            call = f"{{ let mut e = v.entry(k); let r = e.{function.name}({arguments}); {shown} }}"
        else:
            wanted, other = ("Occupied", "Vacant") if function.type_name == "OccupiedEntry" else ("Vacant", "Occupied")
            call = (f"match v.entry(k) {{ {module}::Entry::{wanted}(mut o) => {{ let r = o.{function.name}({arguments}); {shown} }}, "
                    f'{module}::Entry::{other}(_) => String::from("{other.lower()}") }}')
        return (f"    for &(t_v, c_v, p_v, i_v) in &[{rows}] {{\n"
                f"    for &(t_k, k) in &[{keys}] {{\n"
                f"        let out = catch_unwind(AssertUnwindSafe(|| {{\n"
                f"            let mut v = make_{self.short.lower()}::<{t.rust}>(c_v, p_v, i_v, {literal(deque.GUARD)});\n"
                f"            let text = {call};\n"
                f"            [text, {self.state_name()}_{self.short.lower()}(&v)].join(\"~\")\n"
                f"        }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                f"        println!(\"{self.identifier}\\t{{}},{{}}\\t{{}}\", t_v, t_k, out);\n    }}\n    }}\n")

    def java_case(self):
        t, function = self.t, self.function
        j, prefix = t.java_class, self.short
        key = families.java_parse(t.carrier, "a[1]")
        arguments = ", ".join(self.argument(index)[1] for index in range(len(function.translation.parameters)))
        call = f"{function.translation.name}({arguments})"
        head = f"{self.member_class.java_type_of(t)} v = make{j}(a[0]); var e = v.entry({key}); "
        if function.type_name == "Entry":
            body = f"var r = e.{call}; "
        else:
            wanted, other = ("Occupied", "vacant") if function.type_name == "OccupiedEntry" else ("Vacant", "occupied")
            body = (f'if (!(e instanceof {prefix}Entry.{wanted}<{t.wrapper}, Integer> found)) return String.join("~", "{other}", {self.state_name()}(v)); '
                    f"var r = found.entry().{call}; ")
        return (f'            case "{self.identifier}" -> guard(() -> {{ {head}{body}'
                f'return String.join("~", show(r), {self.state_name()}(v)); }});\n')


_GENERATED = {}


# ---- native form ----------------------------------------------------------------------------
# Rust's own entries in native code (D-2026-12-10-32). An entry holds the map's &mut: a local of
# one has Rust's type with its key and value inferred (the Java K is a carrier, Integer for a u32
# key) and starts unassigned, as a Drain does; rustc keeps the map unused while it lives. A key
# crosses to Java by RjcItem (generate_iter.py); a `&mut V` is a native Place (dev.rjc.runtime.Place,
# Rust's &mut V, whose V is the map's own native value type).
NATIVE_PATHS = {"HashMap": "std::collections::hash_map", "BTreeMap": "std::collections::btree_map"}
# Java method -> (Java parameters, moves the entry, Rust result, body); K and V are the wrapper's.
NATIVE_ENTRY = {
    "Entry": {
        "key": (0, False, "<K as RjcItem>::Java", "RjcItem::java(*a0.key())"),
        "orInsert": (1, True, "&'a mut V", "a0.or_insert(a1)"),
        "insertEntry": (1, True, "{P}::OccupiedEntry<'a, K, V>", "a0.insert_entry(a1)"),
    },
    "OccupiedEntry": {
        "key": (0, False, "<K as RjcItem>::Java", "RjcItem::java(*a0.key())"),
        "get": (0, False, "V", "*a0.get()"),
        "getMut": (0, False, "&'b mut V", "a0.get_mut()"),
        "intoMut": (0, True, "&'a mut V", "a0.into_mut()"),
        "insert": (1, False, "V", "a0.insert(a1)"),
        "remove": (0, True, "V", "a0.remove()"),
        "removeEntry": (0, True, "(<K as RjcItem>::Java, V)", "{ let (k, v) = a0.remove_entry(); (RjcItem::java(k), v) }"),
    },
    "VacantEntry": {
        "key": (0, False, "<K as RjcItem>::Java", "RjcItem::java(*a0.key())"),
        "intoKey": (0, True, "<K as RjcItem>::Java", "RjcItem::java(a0.into_key())"),
        "insert": (1, True, "&'a mut V", "a0.insert(a1)"),
        "insertEntry": (1, True, "{P}::OccupiedEntry<'a, K, V>", "a0.insert_entry(a1)"),
    },
}


# Entry functions that take a closure (Java parameters 1, the entry moves): Java name -> (the
# closure's bound, result, body). A fault in the closure ends the call with that fault.
NATIVE_ENTRY_CLOSURES = {
    "orInsertWith": ("F: FnOnce() -> V", "&'a mut V", "a0.or_insert_with(a1)"),
    # Rust's closure gets &K; Java's function gets the key's carrier.
    "orInsertWithKey": ("F: FnOnce(<K as RjcItem>::Java) -> V", "&'a mut V",
                        "a0.or_insert_with_key(|key| a1(RjcItem::java(*key)))"),
    # Java's function gets the Place of the value, Rust's closure the &mut V itself.
    "andModify": ("F: FnOnce(&mut V)", "{P}::Entry<'a, K, V>", "a0.and_modify(a1)"),
}


def native_types():
    types = tuple((f"dev.rjc.rust.{prefix}{name}", (f"{path}::{name}<'_, _, _>", "<assigned before use>", "owned"))
                  for prefix, path in NATIVE_PATHS.items() for name in NATIVE_ENTRY)
    # Rust's &mut T: read by get, written by set, reborrowed for each call.
    return types + (("dev.rjc.runtime.Place", ("&mut {0}", "<assigned before use>", "reborrow")),)


def native_rows():
    """Before the iterator rows in the table, whose <item> row is the RjcItem trait."""
    rows = []
    for prefix, path in NATIVE_PATHS.items():
        key_bound = "K: Ord + Copy" if prefix == "BTreeMap" else "K: Eq + core::hash::Hash + Copy"
        for name, functions in NATIVE_ENTRY.items():
            for java_name, (parameters, moves, result, body) in functions.items():
                rust = f"__rjc_{prefix.lower()}{name.lower()}_{java_name.lower()}"
                # The trait only where the body calls RjcItem::java: the compiler adds the trait's
                # source when the generated code calls that name, not when a bound names the trait.
                bound = key_bound + (" + RjcItem" if "RjcItem::java(" in body else "")
                entry = f"{path}::{name}<'a, K, V>"
                # A borrowed entry lends for 'b; a moved one gives what it holds for the map's 'a.
                receiver = f"a0: {entry}" if moves else f"a0: &'b mut {entry}"
                inputs = [receiver] + (["a1: V"] if parameters else [])
                value = "V: Copy" if body == "*a0.get()" else "V"         # the one that reads the value out
                source = (f"#[inline]\nfn {rust}<'a, {'' if moves else "'b, "}{bound}, {value}>({', '.join(inputs)}) -> {result.replace('{P}', path)} {{\n"
                          f"    {body}\n}}\n")
                rows.append(families.Row(f"dev.rjc.rust.{prefix}{name}", java_name, parameters, True, False, rust, source,
                                         True if moves else "rest" if parameters else False))
        for java_name, (closure, result, body) in NATIVE_ENTRY_CLOSURES.items():
            rust = f"__rjc_{prefix.lower()}entry_{java_name.lower()}"
            bound = key_bound + (" + RjcItem" if "RjcItem::java(" in body else "")
            rows.append(families.Row(f"dev.rjc.rust.{prefix}Entry", java_name, 1, True, True, rust,
                                     families.wrapper(rust, ["'a", bound, "V", closure],
                                                      [f"a0: {path}::Entry<'a, K, V>", "a1: F"],
                                                      result.replace("{P}", path), body, True), True))
    # The variable is a hidden local of the calling method (RustRegionSource.stores).
    rows.append(families.Row("dev.rjc.runtime.Place", "holding", 1, False, False, "__rjc_place_holding",
                             "#[inline]\nfn __rjc_place_holding<T>(a0: T, store: &mut Option<T>) -> &mut T {\n    store.insert(a0)\n}\n", True))
    rows.append(families.Row("dev.rjc.runtime.Place", "get", 0, True, False, "__rjc_place_get",
                             "#[inline]\nfn __rjc_place_get<T: Copy>(a0: &T) -> T {\n    *a0\n}\n"))
    rows.append(families.Row("dev.rjc.runtime.Place", "set", 1, True, False, "__rjc_place_set",
                             "#[inline]\nfn __rjc_place_set<T>(a0: &mut T, a1: T) {\n    *a0 = a1;\n}\n", "rest"))
    return rows


def generated(items):
    """The one Generated of a run: the map generators take their cases from it."""
    if id(items) not in _GENERATED:
        _GENERATED[id(items)] = Generated(items)
    return _GENERATED[id(items)]


class Generated:
    """The entry classes, and the cases each map's tests run, for tools/generate_families.py."""

    def __init__(self, items):
        import generate_slice
        import generate_walks
        rules = generate_walks.add_instances(generate_slice.translator(items))
        self.functions = {prefix: {type_name: [EntryFunction(prefix, type_name, name, items, rules) for name in table]
                                   for type_name, table in TYPES.items()} for prefix in KINDS}
        self.files = {}
        for prefix, by_type in self.functions.items():
            self.files[JAVA / f"{prefix}Entry.java"] = entry_file(prefix, by_type["Entry"])
            for type_name in ("OccupiedEntry", "VacantEntry"):
                self.files[JAVA / f"{prefix}{type_name}.java"] = slot_file(prefix, type_name, by_type[type_name])
        self.rust_types = {f"{prefix}{type_name}": f"{KINDS[prefix]}::{type_name}" for prefix in KINDS for type_name in TYPES}
        self.count = sum(len(functions) + (2 if type_name == "Entry" else 0)
                         for by_type in self.functions.values() for type_name, functions in by_type.items())
        self.rules = sum(len(table) for table in TYPES.values()) * len(KINDS)
        self.rows, self.types = native_rows(), native_types()
        self.classes = len(TYPES) * len(KINDS)

    def cases(self, prefix, member_class, t):
        return [EntryCase(member_class, t, function) for functions in self.functions[prefix].values() for function in functions]
