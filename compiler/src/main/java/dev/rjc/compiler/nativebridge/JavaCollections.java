package dev.rjc.compiler.nativebridge;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import dev.rjc.compiler.nativebridge.NativeIr.RustValue;
import dev.rjc.compiler.nativebridge.NativeIr.StaticCall;

/**
 * Java's own collections in native code: the one definition of which class stands for which Rust type and of what each of its
 * methods calls. A program uses them as in any Java code; the Rust collections (VecI32 and the others) stay beside them.
 *
 * <p>The Rust types (rust/java_list.rs) keep Java's rules, also the exceptions and their messages. What they do not have is
 * Java's sharing: a list has one owner in native code, and a second name for it does not compile.
 *
 * <p>Every public method of a class here has a row or a reason; JavaCollectionsTest compares the table with the JDK it runs on.
 */
final class JavaCollections {
    private JavaCollections() {}

    /** Java class to its Rust type; {@code {0}} is the element. */
    static final Map<String, RustValue> TYPES = Map.of(
            "java.util.List", new RustValue("RjcList<{0}>", "RjcList::new()", RustValue.Access.OWNED),
            "java.util.ArrayList", new RustValue("RjcList<{0}>", "RjcList::new()", RustValue.Access.OWNED),
            "java.util.Iterator", new RustValue("RjcCursor<'_, {0}>", RustValue.ASSIGNED, RustValue.Access.OWNED),
            "java.util.ListIterator", new RustValue("RjcCursor<'_, {0}>", RustValue.ASSIGNED, RustValue.Access.OWNED));

    /** Classes that native code may import: those above, and those with static methods only. */
    static final Set<String> IMPORTS = Set.of("java.util.List", "java.util.ArrayList", "java.util.Iterator", "java.util.ListIterator",
            "java.util.Collections", "java.util.Comparator");

    /**
     * What a call becomes. rust: the function, null for a method that has none; reads: it takes a shared receiver; natural: the
     * function for a comparator that is null; reason: why there is none.
     */
    record Method(String rust, boolean isStatic, boolean reads, boolean fallible, String natural, String reason) {}

    /**
     * {@code Class.method(erased parameter types) = function}, with {@code &} for a receiver that is only read and {@code ?} for
     * a function that may throw; {@code | f} names the function for a null comparator. {@code static} starts a static method,
     * whose first list counts as its receiver. {@code - text} is a reason.
     */
    private static final String TABLE = """
            List.<init>() = static RjcList::new
            List.<init>(int) = static RjcList::sized?
            List.<init>(Collection) = static& RjcList::copied?
            List.size() = &RjcList::size
            List.isEmpty() = &RjcList::is_empty
            List.get(int) = &RjcList::get?
            List.set(int,Object) = RjcList::set?
            List.add(Object) = RjcList::add?
            List.add(int,Object) = RjcList::insert?
            List.addFirst(Object) = RjcList::add_first?
            List.addLast(Object) = RjcList::add_last?
            List.addAll(Collection) = RjcList::add_all?
            List.addAll(int,Collection) = RjcList::insert_all?
            List.remove(int) = RjcList::remove_at?
            List.remove(Object) = RjcList::remove?
            List.removeFirst() = RjcList::remove_first?
            List.removeLast() = RjcList::remove_last?
            List.getFirst() = &RjcList::first?
            List.getLast() = &RjcList::last?
            List.clear() = RjcList::clear?
            List.contains(Object) = &RjcList::contains
            List.containsAll(Collection) = &RjcList::contains_all
            List.indexOf(Object) = &RjcList::index_of
            List.lastIndexOf(Object) = &RjcList::last_index_of
            List.equals(Object) = &RjcList::same_list
            List.hashCode() = &RjcList::list_hash
            List.removeAll(Collection) = RjcList::remove_all?
            List.retainAll(Collection) = RjcList::retain_all?
            List.removeIf(Predicate) = RjcList::remove_if?
            List.replaceAll(UnaryOperator) = RjcList::replace_all?
            List.forEach(Consumer) = &RjcList::for_each?
            List.sort(Comparator) = RjcList::sort_with? | RjcList::sort
            List.ensureCapacity(int) = RjcList::ensure_capacity?
            List.trimToSize() = RjcList::trim_to_size
            List.iterator() = RjcList::iterator
            List.listIterator() = RjcList::iterator
            List.listIterator(int) = RjcList::iterator_at?
            List.copyOf(Collection) = static& RjcList::copy_of?
            List.toString() - no text of a list in native code yet: join its elements in a loop
            List.stream() - no streams in native code yet: write the loop
            List.parallelStream() - no streams in native code yet: write the loop
            List.spliterator() - no streams in native code yet: write the loop
            List.subList(int,int) - a second view of one list, which its one owner in native code excludes: copy the part with a loop
            List.reversed() - a second view of one list, which its one owner in native code excludes: copy it and use Collections.reverse
            List.clone() - it gives an Object: write new ArrayList<>(list)
            List.toArray() - native code has no array of Object: write a loop into an array
            List.toArray(Object[]) - native code has no array of Object: write a loop into an array
            List.toArray(IntFunction) - native code has no array of Object: write a loop into an array

            Iterator.hasNext() = &RjcCursor::has_next
            Iterator.next() = RjcCursor::next?
            Iterator.remove() = RjcCursor::remove?
            Iterator.forEachRemaining(Consumer) = RjcCursor::rest?
            Iterator.hasPrevious() = &RjcCursor::has_previous
            Iterator.previous() = RjcCursor::previous?
            Iterator.nextIndex() = &RjcCursor::next_index
            Iterator.previousIndex() = &RjcCursor::previous_index
            Iterator.set(Object) = RjcCursor::set?
            Iterator.add(Object) = RjcCursor::add?

            Collections.sort(List) = static RjcList::sort?
            Collections.sort(List,Comparator) = static RjcList::sort_with? | RjcList::sort
            Collections.reverse(List) = static RjcList::reverse?
            Collections.swap(List,int,int) = static RjcList::swap?
            Collections.fill(List,Object) = static RjcList::fill?
            Collections.rotate(List,int) = static RjcList::rotate?
            Collections.replaceAll(List,Object,Object) = static RjcList::replace?
            Collections.frequency(Collection,Object) = static& RjcList::frequency
            Collections.disjoint(Collection,Collection) = static& RjcList::disjoint
            Collections.max(Collection) = static& RjcList::most?
            Collections.max(Collection,Comparator) = static& RjcList::most_with? | RjcList::most
            Collections.min(Collection) = static& RjcList::least?
            Collections.min(Collection,Comparator) = static& RjcList::least_with? | RjcList::least
            Collections.binarySearch(List,Object) = static& RjcList::search?
            Collections.binarySearch(List,Object,Comparator) = static& RjcList::search_with? | RjcList::search
            Collections.nCopies(int,Object) = static RjcList::copies?
            """;

    private static final Pattern ROW = Pattern.compile("(\\S+\\(.*?\\)) (?:- (.+)|= (static)?(&)? ?([\\w:]+)(\\?)?(?: \\| ([\\w:]+))?)");
    private static final Map<String, Method> METHODS = new HashMap<>();
    /** The arguments that are only read, as function#position: a receiver, and every list that is not the first. */
    private static final Set<String> READING = new java.util.HashSet<>(Set.of("RjcList::changes#0", "RjcList::size#0", "RjcList::step#0"));

    static {
        for (String line : TABLE.lines().filter(line -> !line.isBlank()).toList()) {
            var row = ROW.matcher(line);
            if (!row.matches()) throw new IllegalStateException("not a row: " + line);
            var method = new Method(row.group(5), row.group(3) != null, row.group(4) != null, row.group(6) != null, row.group(7), row.group(2));
            if (METHODS.put(row.group(1), method) != null) throw new IllegalStateException("two rows: " + line);
            if (method.rust == null) continue;
            if (method.reads) READING.add(method.rust + "#0");
            if (method.reads && method.natural != null) READING.add(method.natural + "#0");
            String signature = row.group(1);
            var parameters = signature.substring(signature.indexOf('(') + 1, signature.length() - 1).split(",");
            for (int index = 0, receiver = method.isStatic ? 0 : 1; index < parameters.length; index++) {
                boolean list = Set.of("Collection", "List").contains(parameters[index]) || signature.contains(".equals(");
                if (list && index + receiver > 0) READING.add(method.rust + "#" + (index + receiver));
            }
        }
    }

    /** The name in the table of a class with methods here, or null. */
    static String owner(String javaClass) {
        return switch (javaClass) {
            case "java.util.List", "java.util.ArrayList" -> "List";
            case "java.util.Iterator", "java.util.ListIterator" -> "Iterator";
            case "java.util.Collections" -> "Collections";
            default -> null;
        };
    }

    static Method find(String owner, String name, List<String> parameters) {
        return METHODS.get(owner + "." + name + "(" + String.join(",", parameters) + ")");
    }

    /** Whether the function is one of these, and the argument a list that it only reads. */
    static boolean shares(String rustName, int argument) {
        return rustName.startsWith("Rjc") && READING.contains(rustName + "#" + argument);
    }

    /** Whether the type is a list, or a list that a helper method received. */
    static boolean list(NativeIr.Type type) {
        return type instanceof RustValue value && value.rust().replaceFirst("^&(mut )?", "").startsWith("RjcList<");
    }

    /** The call of a function without a receiver of its own, or on a list. */
    static StaticCall call(String rustName, NativeIr.Type result, List<NativeIr.Expr> arguments, boolean fallible, StaticCall.Moves moves) {
        // Where nothing else says it (new ArrayList<Integer>().size()), rustc needs the type of the elements.
        if (Set.of("RjcList::new", "RjcList::sized").contains(rustName)) {
            rustName = rustName.replace("::", "::" + ((RustValue) result).rust().substring("RjcList".length()) + "::");
        }
        return new StaticCall(rustName, new NativeIr.Signature(result, arguments.stream().map(NativeIr.Expr::type).toList()), arguments, fallible, moves);
    }

    /** The Rust behind the types, when the library names one of them. */
    static void write(StringBuilder generated, List<String> items) {
        if (generated.indexOf("RjcList") < 0 && generated.indexOf("RjcCursor") < 0) return;
        generated.append(RustSources.text("java_list"));
        items.forEach(generated::append);
    }

    /** A record as an element: equal when its components are, as the equals that Java gives a record; hashCode as OpenJDK computes it. */
    static String item(NativeIr.ValueRecord record) {
        var same = new StringBuilder();
        var hash = new StringBuilder("0_i32");
        for (int index = 0; index < record.fields().size(); index++) {
            String field = "self.field" + index;
            same.append(index == 0 ? "" : " && ").append("RjcItem::same(&").append(field).append(", &other.field").append(index).append(")");
            hash.append(".wrapping_mul(31).wrapping_add(RjcItem::hash_code(&").append(field).append("))");
        }
        return "impl RjcItem for " + record.name() + " {\n    fn same(&self, other: &Self) -> bool { " + same
                + " }\n    fn hash_code(&self) -> i32 { " + hash + " }\n}\n";
    }
}
