"""Generate Rust's LinkedList<T> for every primitive element type, with tests against real Rust.

One Java class per element type, as for VecDeque: LinkedList<i32> is LinkedListI32. It is a doubly
linked list of nodes, as Rust's is, so the costs Rust gives match: push and pop at either end,
append, and the removal of a visited node in extract_if take constant time; split_off walks from the
nearer end. rust-src 1.94.1 alloc/src/collections/linked_list.rs: split_off_before_node 337-377,
append 481-498, clear 685, contains 717-722, split_off 997-1030, extract_if 1166-1175, ExtractIf::next
1965-1991. Nothing of the list's layout is observable, so only the order of the elements is compared.

extract_if is lazy, as Rust's: an element is tested and unlinked only when next reaches it, and an
iterator dropped early leaves the elements it has not reached in place. Rust's ExtractIf has no Drop,
so nothing remains to be done when it is dropped, and the Java class needs no settle step.

The tests build each starting state by pushes at the back in both languages and compare the result
and the elements after every call.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_deque as deque
import generate_families as families
import generate_slice
import generate_vec
import generate_walks as walks

JAVA = families.JAVA
TEST = families.TEST.with_name("RustLinkedTest.java")
VECTORS = families.VECTORS.with_name("rust-linked.tsv")
LIST = "alloc::collections::LinkedList"


def class_name(t):
    return "LinkedList" + t.java_class


def panic(message):
    return f'throw new Panic("{message}")'


# Rust function -> Java body. {C} carrier, {W} wrapper, {L} class.
RULES = {
    "new": "// An empty list: no nodes.",
    "len": "return length;",
    "is_empty": "return length == 0;",
    "clear": """head = null;
        tail = null;
        length = 0;""",
    "front": "return head == null ? Option.none() : Option.some(head.value);",
    "back": "return tail == null ? Option.none() : Option.some(tail.value);",
    "front_mut": "return head == null ? Option.none() : Option.some(place(head));",
    "back_mut": "return tail == null ? Option.none() : Option.some(place(tail));",
    "push_front": """Node node = new Node(elt);
        node.next = head;
        if (head == null) tail = node;
        else head.prev = node;
        head = node;
        length++;""",
    "push_back": """Node node = new Node(elt);
        node.prev = tail;
        if (tail == null) head = node;
        else tail.next = node;
        tail = node;
        length++;""",
    "pop_front": """if (head == null) return Option.none();
        Node node = head;
        unlink(node);
        return Option.some(node.value);""",
    "pop_back": """if (tail == null) return Option.none();
        Node node = tail;
        unlink(node);
        return Option.some(node.value);""",
    "contains": """for (Node node = head; node != null; node = node.next) {
            if (node.value == x) return true;
        }
        return false;""",
    # Rust swaps the lists when this one is empty, and otherwise links the other's nodes after the tail.
    "append": """if (other == this) throw new IllegalArgumentException("a list cannot be appended to itself");
        if (other.head == null) return;
        if (tail == null) head = other.head;
        else {
            tail.next = other.head;
            other.head.prev = tail;
        }
        tail = other.tail;
        length += other.length;
        other.head = null;
        other.tail = null;
        other.length = 0;""",
    # This list keeps [0, at) and the result takes [at, len); Rust walks from the nearer end.
    "split_off": f"""if (Long.compareUnsigned(at, length) > 0) {panic('Cannot split off at a nonexistent index')};
        {{L}} other = new {{L}}();
        if (at == length) return other;
        Node first = head;
        if (at - 1 <= length - at) {{
            for (long index = 0; index < at; index++) first = first.next;
        }} else {{
            first = tail;
            for (long index = length - 1; index > at; index--) first = first.prev;
        }}
        other.head = first;
        other.tail = tail;
        other.length = length - at;
        tail = first.prev;
        if (tail == null) head = null;
        else tail.next = null;
        first.prev = null;
        length = at;
        return other;""",
    "iter": "return new LinkedListIter<>(Ends.counted(Ends.mapped(forward(head), node -> node.value), Ends.mapped(backward(tail), node -> node.value), length));",
    "iter_mut": "return new LinkedListIterMut<>(Ends.counted(Ends.mapped(forward(head), {L}::place), Ends.mapped(backward(tail), {L}::place), length));",
    # Rust's ExtractIf::next: the next node is read before the filter runs, and a matching node is
    # unlinked at once. Ends calls hasNext only where Rust calls next, so the walk is as lazy.
    # size_hint is (0, Some(old_len - idx)), the nodes not yet visited (linked_list.rs 1988).
    "extract_if": """long oldLength = length;
        var walk = new java.util.Iterator<{W}>() {
            private Node it = head;
            private Node found;
            private long visited;

            @Override public boolean hasNext() {
                while (found == null && it != null) {
                    Node node = it;
                    it = node.next;
                    visited++;
                    if (filter.test(place(node))) {
                        unlink(node);
                        found = node;
                    }
                }
                return found != null;
            }

            @Override public {W} next() {
                if (!hasNext()) throw new java.util.NoSuchElementException();
                Node node = found;
                found = null;
                return node.value;
            }
        };
        return new LinkedListExtractIf<>(Ends.forward(walk), () -> oldLength - walk.visited);""",
}
ADAPTED = {
    "split_off": "the allocator is the global one, so the A: Clone bound has nothing to clone",
}


def body(t, name):
    return RULES[name].replace("{C}", t.carrier).replace("{W}", t.wrapper).replace("{L}", class_name(t))


# capacity and pops are not used: a list has no capacity, and pushes at the back build every state.
STATES = [(0, 0, []), (0, 0, [5]), (0, 0, [1, 2, 3]), (0, 0, [7, 7, 9, 4, 1]), (0, 0, [3, 1, 2, 2, 8, 6, 9, 9])]
FLOAT_STATES = [(0, 0, ["NaN", -0.0, 0.0, 2.5])]


class ListMember(deque.Member):
    PATH, SHORT = LIST, "LinkedList"

    @staticmethod
    def class_of(t):
        return class_name(t)

    @staticmethod
    def body_of(t, name):
        return body(t, name)

    @staticmethod
    def adapted(name):
        return ADAPTED.get(name)

    @staticmethod
    def states_of(t, other):
        if other:
            return STATES[:3]
        return STATES + (FLOAT_STATES if families.is_float(t) else [])


RUST = """fn make_linkedlist<T: Copy>(_capacity: usize, _pops: usize, items: &[T], _filler: T) -> LinkedList<T> {
    let mut list = LinkedList::new();
    for &item in items { list.push_back(item); }
    list
}

fn state_linkedlist<T: Debug>(list: &LinkedList<T>) -> String {
    format!("{}:{:?}", list.len(), list)
}

"""


def java_make(t):
    return f"""        var made = new {class_name(t)}();
        if (!parts[2].isEmpty()) {{
            for (String element : parts[2].split(";")) made.pushBack({families.java_parse(t.carrier, "element")});
        }}
        return made;"""


def java_state(t):
    return 'return made.len() + ":" + made;'


SPEC = deque.Spec("LinkedList", ListMember, "RustLinkedTest", "rust-linked.tsv", RUST, java_make, java_state)


def list_class(t, group):
    name, c, w = class_name(t), t.carrier, t.wrapper
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;
import java.util.function.Predicate;

/**
 * Rust's {{@code LinkedList<{t.rust}>}}: a doubly linked list of {{@code {c}}}. Java generics cannot hold a
 * primitive, so each element type has its own class.
 *
 * <p>The nodes are linked as Rust links them, so each function takes the time Rust's takes: constant
 * at the ends and for append, a walk from the nearer end for split_off. Where Rust panics, these
 * methods throw {{@link Panic}}.
 */
@Rust(value = "{LIST}", instance = "LinkedList<{t.rust}>", part = "LinkedList<{t.rust}>")
public final class {name}{walks.into_clause("LinkedList", t)} {{
    private static final class Node {{
        {c} value;
        Node prev;
        Node next;

        Node({c} value) {{
            this.value = value;
        }}
    }}

    private Node head;
    private Node tail;
    private long length;

    /** A &mut to the element of a node. */
    private static Place<{w}> place(Node node) {{
        return Place.of(() -> node.value, value -> node.value = value);
    }}

    /** Rust's unlink_node: takes a node out of the list; the node keeps its own links. */
    private void unlink(Node node) {{
        if (node.prev == null) head = node.next;
        else node.prev.next = node.next;
        if (node.next == null) tail = node.prev;
        else node.next.prev = node.prev;
        length--;
    }}

    /** The nodes from {{@code start}} towards the tail. */
    private static java.util.Iterator<Node> forward(Node start) {{
        return new java.util.Iterator<Node>() {{
            private Node next = start;

            @Override public boolean hasNext() {{
                return next != null;
            }}

            @Override public Node next() {{
                Node node = next;
                next = node.next;
                return node;
            }}
        }};
    }}

    /** The nodes from {{@code start}} towards the head. */
    private static java.util.Iterator<Node> backward(Node start) {{
        return new java.util.Iterator<Node>() {{
            private Node next = start;

            @Override public boolean hasNext() {{
                return next != null;
            }}

            @Override public Node next() {{
                Node node = next;
                next = node.prev;
                return node;
            }}
        }};
    }}

    /** The elements in order as Rust's {{@code Debug}} prints them. */
    @Override public String toString() {{
        var text = new StringBuilder("[");
        for (Node node = head; node != null; node = node.next) {{
            if (node != head) text.append(", ");
            text.append({generate_vec.shown(t, "node.value")});
        }}
        return text.append(']').toString();
    }}

{chr(10).join(member.java() for member in group if member.java())}}}
"""


class ExtractFirstCase:
    """extract_if dropped after one next: Rust leaves the elements not yet reached in place, so the
    state afterwards shows that the walk is lazy. Tested with the list's functions."""

    def __init__(self, t):
        self.t = t
        self.identifier = f"LinkedList<{t.rust}>::extract_if.first"

    def java(self):
        return ""

    def rust_cases(self):
        t = self.t
        literal = lambda value: families.element_literal(t, value)
        rows = ", ".join(f'("{deque.state_text(t, s)}", {s[0]}usize, {s[1]}usize, &[{", ".join(literal(e) for e in s[2])}] as &[{t.rust}])'
                         for s in ListMember.states_of(t, False))
        kind_type = deque.FN_TYPES["pred_mut"].replace("T", t.rust)
        closures = ", ".join(f'("{label}", ({rust}) as {kind_type})' for label, rust, _ in deque.closures(t, "pred_mut"))
        return (f"    for &(t_v, c_v, p_v, i_v) in &[{rows}] {{\n"
                f"    for &(t_f, f) in &[{closures}] {{\n"
                f"        let out = catch_unwind(AssertUnwindSafe(|| {{\n"
                f"            let mut v = make_linkedlist::<{t.rust}>(c_v, p_v, i_v, {literal(deque.GUARD)});\n"
                f"            let text = {{ let mut it = v.extract_if(f); match it.next() {{ Some(x) => {families.rust_shown(t, 'x')}, "
                f'None => String::from("none") }} }};\n'
                f"            [text, state_linkedlist(&v)].join(\"~\")\n"
                f"        }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                f"        println!(\"{self.identifier}\\t{{}}\\t{{}}\", [t_v, t_f].join(\",\"), out);\n    }}\n    }}\n")

    def java_case(self):
        j = self.t.java_class
        return (f'            case "{self.identifier}" -> guard(() -> {{ {class_name(self.t)} v = make{j}(a[0]); '
                f'var x = v.extractIf(pred_mut{j}(a[1])).next(); String text = x.isNone() ? "none" : show(x.unwrap()); '
                f'return String.join("~", text, state(v)); }});\n')


def translator(items):
    rules = generate_slice.translator(items)
    for t in families.ELEMENTS:
        rules.instances[f"LinkedList<{t.rust}>"] = class_name(t)
        rules.instances[f"LinkedList<{t.rust}, A>"] = class_name(t)
    return walks.add_instances(rules)


# The native form of LinkedList (tools/generators/generate_deque.py NativeForm).
# Its nodes are allocated inside std with no fallible form, so an allocation failure aborts the
# process, as in Rust (owner decision 2026-12-10, D-2026-12-10-15): no reservation is made first.
deque.NATIVE_FORMS[LIST] = deque.NativeForm(
    "std::collections::LinkedList", {}, {}, {}, deque.NATIVE_RESULTS + ("LinkedList<T, A>",))


class Generated:
    """Everything these rules produce, for tools/generate_families.py."""

    def __init__(self, items):
        rules = translator(items)
        for name in RULES:
            if not families.usable(items, f"{LIST}::{name}"):
                raise ValueError(f"{LIST}::{name} has a rule but is not a stable function on every packaged target")
        self.groups = {t.rust: [ListMember(t, name, items, rules) for name in RULES] + [walks.IntoIterMember(ListMember, t), ExtractFirstCase(t)]
                       for t in families.ELEMENTS}
        self.files = {JAVA / f"{class_name(families.ELEMENT[rust])}.java": list_class(families.ELEMENT[rust], group)
                      for rust, group in self.groups.items()}
        self.files[TEST] = deque.test_class(self.groups, SPEC)
        self.rust_types = {class_name(families.ELEMENT[rust]): LIST for rust in self.groups}
        self.count = sum(1 for group in self.groups.values() for member in group if member.java())
        self.rules = len(RULES) + 1
        self.classes = len(self.groups)
        self.rows = deque.native_rows(self.groups)
        self.types = deque.native_types(self.groups, class_name, deque.NATIVE_FORMS[LIST])

    def rust_program(self):
        return deque.rust_program(self.groups, SPEC)
