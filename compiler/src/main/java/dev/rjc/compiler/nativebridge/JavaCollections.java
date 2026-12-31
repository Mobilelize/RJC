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

    private static final RustValue LIST = new RustValue("RjcList<{0}>", "RjcList::new()", RustValue.Access.OWNED);
    private static final RustValue MAP = new RustValue("RjcMap<{0}, {1}>", "RjcMap::hash()", RustValue.Access.OWNED);
    private static final RustValue SET = new RustValue("RjcMap<{0}, ()>", "RjcMap::hash()", RustValue.Access.OWNED);
    private static final RustValue QUEUE = new RustValue("RjcQueue<{0}>", "RjcQueue::array()", RustValue.Access.OWNED);
    private static final RustValue CURSOR = new RustValue("RjcCursor<'_, {0}>", RustValue.ASSIGNED, RustValue.Access.OWNED);
    private static final RustValue ENTRY = new RustValue("RjcEntry<{0}, {1}>", RustValue.ASSIGNED);

    /** Where a loop over entrySet() is: its variable has no copy of the mapping. */
    static final RustValue AT = new RustValue("RjcAt", "RjcAt::default()");

    private record Known(String owner, RustValue type) {}

    /** Java class to its rows in the table and its Rust type; {@code {0}} and {@code {1}} are the type arguments. */
    private static final Map<String, Known> KNOWN = Map.ofEntries(
            Map.entry("java.util.List", new Known("List", LIST)), Map.entry("java.util.ArrayList", new Known("List", LIST)),
            Map.entry("java.util.Map", new Known("Map", MAP)), Map.entry("java.util.HashMap", new Known("Map", MAP)),
            Map.entry("java.util.LinkedHashMap", new Known("Map", MAP)), Map.entry("java.util.TreeMap", new Known("Map", MAP)),
            Map.entry("java.util.SortedMap", new Known("Map", MAP)), Map.entry("java.util.NavigableMap", new Known("Map", MAP)),
            Map.entry("java.util.Set", new Known("Set", SET)), Map.entry("java.util.HashSet", new Known("Set", SET)),
            Map.entry("java.util.LinkedHashSet", new Known("Set", SET)), Map.entry("java.util.TreeSet", new Known("Set", SET)),
            Map.entry("java.util.SortedSet", new Known("Set", SET)), Map.entry("java.util.NavigableSet", new Known("Set", SET)),
            Map.entry("java.util.Queue", new Known("Queue", QUEUE)), Map.entry("java.util.Deque", new Known("Queue", QUEUE)),
            Map.entry("java.util.ArrayDeque", new Known("Queue", QUEUE)), Map.entry("java.util.PriorityQueue", new Known("Queue", QUEUE)),
            Map.entry("java.util.LinkedList", new Known("LinkedList", QUEUE)),
            Map.entry("java.util.Iterator", new Known("Iterator", CURSOR)), Map.entry("java.util.ListIterator", new Known("Iterator", CURSOR)),
            Map.entry("java.util.Map.Entry", new Known("Entry", ENTRY)), Map.entry("java.util.Collections", new Known("Collections", null)));

    static RustValue type(String javaClass) {
        var known = KNOWN.get(javaClass);
        return known == null ? null : known.type;
    }

    /** Classes that native code may import: those above, and those with static methods only. */
    static boolean imported(String javaClass) {
        return KNOWN.containsKey(javaClass) || javaClass.equals("java.util.Comparator") || javaClass.equals("java.util.Collection");
    }

    /** keySet(), values() or entrySet() of a map: the rows that its methods have, which are called on the map. */
    record View(String owner, com.sun.source.tree.ExpressionTree map) {}

    private static final Map<String, String> VIEWS = Map.of("keySet", "KeySet", "sequencedKeySet", "KeySet", "navigableKeySet", "KeySet",
            "values", "Values", "sequencedValues", "Values", "entrySet", "EntrySet", "sequencedEntrySet", "EntrySet");

    static View view(com.sun.source.tree.ExpressionTree expression, java.util.function.Function<com.sun.source.tree.Tree, javax.lang.model.type.TypeMirror> types) {
        while (expression instanceof com.sun.source.tree.ParenthesizedTree grouped) expression = grouped.getExpression();
        if (!(expression instanceof com.sun.source.tree.MethodInvocationTree call) || !call.getArguments().isEmpty()
                || !(call.getMethodSelect() instanceof com.sun.source.tree.MemberSelectTree select)
                || !(types.apply(select.getExpression()) instanceof javax.lang.model.type.DeclaredType type)) return null;
        String owner = VIEWS.get(select.getIdentifier().toString());
        return owner != null && "Map".equals(owner(((javax.lang.model.element.TypeElement) type.asElement()).getQualifiedName().toString())) ? new View(owner, select.getExpression()) : null;
    }

    /**
     * What a call becomes. rust: the function, null for a method that has none; reads: it takes a shared receiver; natural: the
     * function for a comparator that is null; gives: the result may be null; reason: why there is none.
     */
    record Method(String rust, boolean isStatic, boolean reads, boolean fallible, boolean gives, String natural, String reason) {}

    /**
     * {@code Class.method(erased parameter types) = function}, with {@code &} for a receiver that is only read and {@code ?} for
     * a function that may throw, {@code !} for one whose result may be null; {@code | f} names the function for a null comparator. {@code static} starts a static method,
     * whose first list counts as its receiver. {@code - text} is a reason.
     */
    private static final String TABLE = """
            ArrayList.<init>() = static RjcList::new
            ArrayList.<init>(int) = static RjcList::sized?
            ArrayList.<init>(Collection) = static& RjcList::copied?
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
            List.toString() = &RjcList::whole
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

            HashMap.<init>() = static RjcMap::hash
            HashMap.<init>(int) = static RjcMap::hash_sized?
            HashMap.<init>(int,float) = static RjcMap::hash_loaded?
            HashMap.<init>(Map) = static& RjcMap::hash_copy?
            Map.newHashMap(int) = static RjcMap::hash_for?
            LinkedHashMap.<init>() = static RjcMap::linked
            LinkedHashMap.<init>(int) = static RjcMap::linked_sized?
            LinkedHashMap.<init>(int,float) = static RjcMap::linked_loaded?
            LinkedHashMap.<init>(Map) = static& RjcMap::linked_copy?
            LinkedHashMap.<init>(int,float,boolean) - the order of the last use is of use only with a subclass, which native code has not: remove the key and put it again
            Map.newLinkedHashMap(int) = static RjcMap::linked_for?
            TreeMap.<init>() = static RjcMap::tree
            TreeMap.<init>(Comparator) = static RjcMap::tree_with? | RjcMap::tree
            TreeMap.<init>(Map) = static& RjcMap::tree_copy?
            TreeMap.<init>(SortedMap) = static& RjcMap::tree_like?
            Map.copyOf(Map) = static& RjcMap::copy_of?
            Map.entry(Object,Object) = static RjcEntry::of
            Map.ofEntries(Entry[]) - write Map.of or put the mappings into a new map
            Map.size() = &RjcMap::size
            Map.isEmpty() = &RjcMap::is_empty
            Map.get(Object) = &RjcMap::get?!
            Map.getOrDefault(Object,Object) = &RjcMap::get_or?
            Map.containsKey(Object) = &RjcMap::has_key?
            Map.containsValue(Object) = &RjcMap::has_value
            Map.put(Object,Object) = RjcMap::put?!
            Map.putAll(Map) = RjcMap::put_all?
            Map.putIfAbsent(Object,Object) = RjcMap::put_if_absent?!
            Map.remove(Object) = RjcMap::remove?!
            Map.remove(Object,Object) = RjcMap::remove_pair?
            Map.replace(Object,Object) = RjcMap::replace?!
            Map.replace(Object,Object,Object) = RjcMap::replace_pair?
            Map.computeIfAbsent(Object,Function) = RjcMap::compute_if_absent?!
            Map.computeIfPresent(Object,BiFunction) = RjcMap::compute_if_present?!
            Map.compute(Object,BiFunction) = RjcMap::compute?!
            Map.merge(Object,Object,BiFunction) = RjcMap::merge?!
            Map.clear() = RjcMap::clear?
            Map.forEach(BiConsumer) = &RjcMap::for_each?
            Map.replaceAll(BiFunction) = RjcMap::replace_all?
            Map.equals(Object) = &RjcMap::same_map
            Map.hashCode() = &RjcMap::map_hash
            Map.firstEntry() = &RjcMap::first_entry!
            Map.lastEntry() = &RjcMap::last_entry!
            Map.pollFirstEntry() = RjcMap::poll_first_entry?!
            Map.pollLastEntry() = RjcMap::poll_last_entry?!
            Map.firstKey() = &RjcMap::first_key?
            Map.lastKey() = &RjcMap::last_key?
            Map.floorKey(Object) = &RjcMap::floor_key?!
            Map.lowerKey(Object) = &RjcMap::lower_key?!
            Map.ceilingKey(Object) = &RjcMap::ceiling_key?!
            Map.higherKey(Object) = &RjcMap::higher_key?!
            Map.floorEntry(Object) = &RjcMap::floor_entry?!
            Map.lowerEntry(Object) = &RjcMap::lower_entry?!
            Map.ceilingEntry(Object) = &RjcMap::ceiling_entry?!
            Map.higherEntry(Object) = &RjcMap::higher_entry?!
            Map.putFirst(Object,Object) = RjcMap::put_first?!
            Map.putLast(Object,Object) = RjcMap::put_last?!
            Map.comparator() - native code keeps no function in a variable
            Map.keySet() - a view of the map, which its one owner in native code excludes: call the method on it at once, go over it in a loop, or copy it into a new collection
            Map.values() - a view of the map, which its one owner in native code excludes: call the method on it at once, go over it in a loop, or copy it into a new collection
            Map.entrySet() - a view of the map, which its one owner in native code excludes: call the method on it at once, go over it in a loop, or copy it into a new collection
            Map.navigableKeySet() - a view of the map, which its one owner in native code excludes: call the method on it at once, go over it in a loop, or copy it into a new collection
            Map.sequencedKeySet() - a view of the map, which its one owner in native code excludes: call the method on it at once, go over it in a loop, or copy it into a new collection
            Map.sequencedValues() - a view of the map, which its one owner in native code excludes: call the method on it at once, go over it in a loop, or copy it into a new collection
            Map.sequencedEntrySet() - a view of the map, which its one owner in native code excludes: call the method on it at once, go over it in a loop, or copy it into a new collection
            Map.descendingKeySet() - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Map.descendingMap() - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Map.reversed() - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Map.headMap(Object) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Map.headMap(Object,boolean) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Map.tailMap(Object) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Map.tailMap(Object,boolean) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Map.subMap(Object,Object) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Map.subMap(Object,boolean,Object,boolean) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Map.toString() = &RjcMap::whole
            Map.clone() - it gives an Object: write a new collection from this one
            HashSet.<init>() = static RjcMap::hash
            HashSet.<init>(int) = static RjcMap::hash_sized?
            HashSet.<init>(int,float) = static RjcMap::hash_loaded?
            HashSet.<init>(Collection) = static& RjcMap::hash_set?
            Set.newHashSet(int) = static RjcMap::hash_for?
            LinkedHashSet.<init>() = static RjcMap::linked
            LinkedHashSet.<init>(int) = static RjcMap::linked_sized?
            LinkedHashSet.<init>(int,float) = static RjcMap::linked_loaded?
            LinkedHashSet.<init>(Collection) = static& RjcMap::linked_set?
            Set.newLinkedHashSet(int) = static RjcMap::linked_for?
            TreeSet.<init>() = static RjcMap::tree
            TreeSet.<init>(Comparator) = static RjcMap::tree_with? | RjcMap::tree
            TreeSet.<init>(Collection) = static& RjcMap::tree_set?
            TreeSet.<init>(SortedSet) = static& RjcMap::tree_like?
            Set.copyOf(Collection) = static& RjcMap::set_copy_of?
            Set.add(Object) = RjcMap::add?
            Set.addAll(Collection) = RjcMap::add_all?
            Set.first() = &RjcMap::first_key?
            Set.last() = &RjcMap::last_key?
            Set.getFirst() = &RjcMap::first_key?
            Set.getLast() = &RjcMap::last_key?
            Set.floor(Object) = &RjcMap::floor_key?!
            Set.lower(Object) = &RjcMap::lower_key?!
            Set.ceiling(Object) = &RjcMap::ceiling_key?!
            Set.higher(Object) = &RjcMap::higher_key?!
            Set.pollFirst() = RjcMap::poll_first?!
            Set.pollLast() = RjcMap::poll_last?!
            Set.removeFirst() = RjcMap::remove_first?
            Set.removeLast() = RjcMap::remove_last?
            Set.addFirst(Object) = RjcMap::add_first?
            Set.addLast(Object) = RjcMap::add_last?
            Set.equals(Object) = &RjcMap::same_map
            Set.comparator() - native code keeps no function in a variable
            Set.descendingSet() - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Set.descendingIterator() - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Set.reversed() - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Set.headSet(Object) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Set.headSet(Object,boolean) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Set.tailSet(Object) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Set.tailSet(Object,boolean) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Set.subSet(Object,Object) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Set.subSet(Object,boolean,Object,boolean) - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Set.size() = &RjcMap::size
            Set.isEmpty() = &RjcMap::is_empty
            Set.contains(Object) = &RjcMap::has_key?
            Set.containsAll(Collection) = &RjcMap::holds_all?
            Set.remove(Object) = RjcMap::drop_key?
            Set.removeAll(Collection) = RjcMap::drop_keys?
            Set.retainAll(Collection) = RjcMap::keep_keys?
            Set.removeIf(Predicate) = RjcMap::drop_keys_if?
            Set.forEach(Consumer) = &RjcMap::each_key?
            Set.clear() = RjcMap::clear?
            Set.hashCode() = &RjcMap::keys_hash
            Set.iterator() = RjcMap::key_cursor
            Set.stream() - no streams in native code yet: write the loop
            Set.parallelStream() - no streams in native code yet: write the loop
            Set.spliterator() - no streams in native code yet: write the loop
            Set.toArray() - native code has no array of Object: write a loop into an array
            Set.toArray(Object[]) - native code has no array of Object: write a loop into an array
            Set.toArray(IntFunction) - native code has no array of Object: write a loop into an array
            Set.toString() = &RjcMap::whole
            Set.clone() - it gives an Object: write a new collection from this one
            KeySet.size() = &RjcMap::size
            KeySet.isEmpty() = &RjcMap::is_empty
            KeySet.contains(Object) = &RjcMap::has_key?
            KeySet.containsAll(Collection) = &RjcMap::holds_all?
            KeySet.remove(Object) = RjcMap::drop_key?
            KeySet.removeAll(Collection) = RjcMap::drop_keys?
            KeySet.retainAll(Collection) = RjcMap::keep_keys?
            KeySet.removeIf(Predicate) = RjcMap::drop_keys_if?
            KeySet.forEach(Consumer) = &RjcMap::each_key?
            KeySet.clear() = RjcMap::clear?
            KeySet.hashCode() = &RjcMap::keys_hash
            KeySet.iterator() = RjcMap::key_cursor
            KeySet.stream() - no streams in native code yet: write the loop
            KeySet.parallelStream() - no streams in native code yet: write the loop
            KeySet.spliterator() - no streams in native code yet: write the loop
            KeySet.toArray() - native code has no array of Object: write a loop into an array
            KeySet.toArray(Object[]) - native code has no array of Object: write a loop into an array
            KeySet.toArray(IntFunction) - native code has no array of Object: write a loop into an array
            KeySet.toString() - copy the keys: new ArrayList<>(map.keySet()).toString()
            KeySet.clone() - it gives an Object: write a new collection from this one
            Values.size() = &RjcMap::size
            Values.isEmpty() = &RjcMap::is_empty
            Values.contains(Object) = &RjcMap::has_value
            Values.containsAll(Collection) = &RjcMap::all_values
            Values.remove(Object) = RjcMap::drop_value?
            Values.removeAll(Collection) = RjcMap::drop_values?
            Values.retainAll(Collection) = RjcMap::keep_values?
            Values.removeIf(Predicate) = RjcMap::drop_values_if?
            Values.forEach(Consumer) = &RjcMap::each_value?
            Values.clear() = RjcMap::clear?
            Values.iterator() = RjcMap::value_cursor
            EntrySet.size() = &RjcMap::size
            EntrySet.isEmpty() = &RjcMap::is_empty
            EntrySet.clear() = RjcMap::clear?
            EntrySet.hashCode() = &RjcMap::map_hash
            EntrySet.iterator() - an entry here is the mapping of a loop: write for (Map.Entry<K, V> e : map.entrySet())
            EntrySet.removeIf(Predicate) - an entry here is the mapping of a loop: use keySet().removeIf or values().removeIf
            EntrySet.forEach(Consumer) - an entry here is the mapping of a loop: use map.forEach((key, value) -> ...)
            Entry.getKey() = &RjcEntry::key
            Entry.getValue() = &RjcEntry::value
            Entry.setValue(Object) = &RjcEntry::set_value?
            Entry.equals(Object) = &RjcEntry::same_entry
            Entry.hashCode() = &RjcEntry::entry_hash
            Entry.toString() = &RjcEntry::whole
            Entry.comparingByKey() - native code sorts no mappings yet: sort the keys
            Entry.comparingByKey(Comparator) - native code sorts no mappings yet: sort the keys
            Entry.comparingByValue() - native code sorts no mappings yet: sort the keys by map.get
            Entry.comparingByValue(Comparator) - native code sorts no mappings yet: sort the keys by map.get
            Entry.copyOf(Entry) - keep the key and the value
            At.getKey() = &RjcMap::key_at?
            At.getValue() = &RjcMap::value_at?
            At.setValue(Object) = RjcMap::set_at?
            ArrayDeque.<init>() = static RjcQueue::array
            ArrayDeque.<init>(int) = static RjcQueue::array_sized?
            ArrayDeque.<init>(Collection) = static& RjcQueue::array_copy?
            LinkedList.<init>() = static RjcQueue::linked
            LinkedList.<init>(Collection) = static& RjcQueue::linked_copy?
            PriorityQueue.<init>() = static RjcQueue::heap
            PriorityQueue.<init>(int) = static RjcQueue::heap_sized?
            PriorityQueue.<init>(Comparator) = static RjcQueue::heap_with? | RjcQueue::heap
            PriorityQueue.<init>(int,Comparator) = static RjcQueue::heap_sized_with? | RjcQueue::heap_sized
            PriorityQueue.<init>(Collection) = static& RjcQueue::heap_copy?
            PriorityQueue.<init>(PriorityQueue) = static& RjcQueue::heap_copy?
            PriorityQueue.<init>(SortedSet) = static& RjcQueue::heap_copy?
            Queue.size() = &RjcQueue::size
            Queue.isEmpty() = &RjcQueue::is_empty
            Queue.add(Object) = RjcQueue::offer?
            Queue.offer(Object) = RjcQueue::offer?
            Queue.offerLast(Object) = RjcQueue::offer?
            Queue.offerFirst(Object) = RjcQueue::offer_first?
            Queue.addFirst(Object) = RjcQueue::add_first?
            Queue.push(Object) = RjcQueue::add_first?
            Queue.addLast(Object) = RjcQueue::add_last?
            Queue.poll() = RjcQueue::poll?!
            Queue.pollFirst() = RjcQueue::poll?!
            Queue.pollLast() = RjcQueue::poll_last?!
            Queue.peek() = &RjcQueue::peek!
            Queue.peekFirst() = &RjcQueue::peek!
            Queue.peekLast() = &RjcQueue::peek_last!
            Queue.element() = &RjcQueue::element?
            Queue.getFirst() = &RjcQueue::element?
            Queue.getLast() = &RjcQueue::last?
            Queue.remove() = RjcQueue::remove_first?
            Queue.removeFirst() = RjcQueue::remove_first?
            Queue.pop() = RjcQueue::remove_first?
            Queue.removeLast() = RjcQueue::remove_last?
            Queue.remove(Object) = RjcQueue::remove?
            Queue.removeFirstOccurrence(Object) = RjcQueue::remove?
            Queue.removeLastOccurrence(Object) = RjcQueue::remove_last_of?
            Queue.contains(Object) = &RjcQueue::contains
            Queue.containsAll(Collection) = &RjcQueue::contains_all
            Queue.clear() = RjcQueue::clear
            Queue.addAll(Collection) = RjcQueue::add_all?
            Queue.removeAll(Collection) = RjcQueue::remove_all?
            Queue.retainAll(Collection) = RjcQueue::retain_all?
            Queue.removeIf(Predicate) = RjcQueue::remove_if?
            Queue.forEach(Consumer) = &RjcQueue::for_each?
            Queue.iterator() = RjcQueue::cursor
            Queue.descendingIterator() = RjcQueue::back_cursor
            Queue.comparator() - native code keeps no function in a variable
            Queue.equals(Object) - it asks in Java whether they are one object, which native values cannot answer
            Queue.hashCode() - in Java it is another number for each object
            LinkedList.get(int) = &RjcQueue::get?
            LinkedList.set(int,Object) = RjcQueue::set?
            LinkedList.add(int,Object) = RjcQueue::insert?
            LinkedList.addAll(int,Collection) = RjcQueue::insert_all?
            LinkedList.remove(int) = RjcQueue::remove_at?
            LinkedList.indexOf(Object) = &RjcQueue::index_of
            LinkedList.lastIndexOf(Object) = &RjcQueue::last_index_of
            LinkedList.equals(Object) = &RjcQueue::same_list
            LinkedList.hashCode() = &RjcQueue::list_hash
            LinkedList.replaceAll(UnaryOperator) = RjcQueue::replace_all?
            LinkedList.sort(Comparator) = RjcQueue::sort_with? | RjcQueue::sort
            LinkedList.listIterator() - use iterator(), or an ArrayList
            LinkedList.listIterator(int) - use iterator(), or an ArrayList
            LinkedList.subList(int,int) - a second view of one list, which its one owner in native code excludes: copy the part with a loop
            Queue.reversed() - a second view of one collection, which its one owner in native code excludes: go over all of it and test the element
            Queue.stream() - no streams in native code yet: write the loop
            Queue.parallelStream() - no streams in native code yet: write the loop
            Queue.spliterator() - no streams in native code yet: write the loop
            Queue.toArray() - native code has no array of Object: write a loop into an array
            Queue.toArray(Object[]) - native code has no array of Object: write a loop into an array
            Queue.toArray(IntFunction) - native code has no array of Object: write a loop into an array
            Queue.toString() = &RjcQueue::whole
            Queue.clone() - it gives an Object: write a new collection from this one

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

    private static final Pattern ROW = Pattern.compile("(\\S+\\(.*?\\)) (?:- (.+)|= (static)?(&)? ?([\\w:]+)(\\?)?(!)?(?: \\| ([\\w:]+))?)");
    private static final Map<String, Method> METHODS = new HashMap<>();
    /** The arguments that are only read, as function#position: a receiver, and every list that is not the first. */
    private static final Set<String> READING = new java.util.HashSet<>(Set.of("RjcList::changes#0", "RjcList::size#0", "RjcList::step#0",
            "RjcEntry::whole#0", "RjcMap::keys#0", "RjcMap::values#0", "RjcMap::key_at#1", "RjcMap::value_at#1", "RjcMap::set_at#1", "RjcList::whole#0", "RjcMap::whole#0", "RjcQueue::whole#0", "RjcMap::entries#0", "RjcMap::entry_at#0", "RjcMap::entry_at#1", "__rjc_held#0", "__rjc_held_text#0", "__rjc_copied#0", "__rjc_box_view#0", "__rjc_none_in#0"));

    static {
        for (String type : List.of("RjcMap", "RjcQueue")) {
            for (String name : List.of("changes", "start", "more", "after", "step", "step_key", "step_value", "step_entry")) READING.add(type + "::" + name + "#0");
        }
    }

    /** The parameters of the table that are a collection, which a function only reads when it is not the first. */
    static final Set<String> COLLECTIONS = Set.of("Collection", "List", "Map", "SortedMap", "SortedSet", "PriorityQueue");

    static {
        for (String line : TABLE.lines().filter(line -> !line.isBlank()).toList()) {
            var row = ROW.matcher(line);
            if (!row.matches()) throw new IllegalStateException("not a row: " + line);
            var method = new Method(row.group(5), row.group(3) != null, row.group(4) != null, row.group(6) != null, row.group(7) != null, row.group(8), row.group(2));
            if (METHODS.put(row.group(1), method) != null) throw new IllegalStateException("two rows: " + line);
            if (method.rust == null) continue;
            if (method.reads) READING.add(method.rust + "#0");
            if (method.reads && method.natural != null) READING.add(method.natural + "#0");
            String signature = row.group(1);
            var parameters = signature.substring(signature.indexOf('(') + 1, signature.length() - 1).split(",");
            for (int index = 0, receiver = method.isStatic ? 0 : 1; index < parameters.length; index++) {
                boolean list = COLLECTIONS.contains(parameters[index]) || signature.contains(".equals(");
                if (list && index + receiver > 0) READING.add(method.rust + "#" + (index + receiver));
            }
        }
    }

    /** The name in the table of a class with methods here, or null. */
    static String owner(String javaClass) {
        var known = KNOWN.get(javaClass);
        return known == null ? null : known.owner;
    }

    static Method find(String owner, String name, List<String> parameters) {
        String signature = "." + name + "(" + String.join(",", parameters) + ")";
        var method = METHODS.get(owner + signature);
        // A LinkedList is a Queue with the methods of a List.
        return method == null && owner.equals("LinkedList") ? METHODS.get("Queue" + signature) : method;
    }

    /** Whether the function is one of these, and the argument a list that it only reads. */
    static boolean shares(String rustName, int argument) {
        return rustName.startsWith("Rjc") && READING.contains(rustName + "#" + argument);
    }

    /** The Rust type of a collection without its arguments, also of one that a helper method received; null for any other type. */
    static String kind(NativeIr.Type type) {
        if (!(type instanceof RustValue value)) return null;
        String rust = value.rust().replaceFirst("^&(mut )?", "").replaceFirst("^RjcShared<", "");
        for (String kind : List.of("RjcList", "RjcMap", "RjcQueue")) if (rust.startsWith(kind + "<")) return kind;
        return null;
    }

    /** RjcBox of a type: a reference that may be null. */
    static RustValue box(NativeIr.Type type) {
        return new RustValue("RjcBox<" + RustRegionSource.type(type) + ">", "None",
                type instanceof RustValue value && value.access() != RustValue.Access.COPY || JavaShared.is(type) || type instanceof NativeIr.ValueRecord record && record.texts() ? RustValue.Access.OWNED : RustValue.Access.COPY);
    }

    static boolean boxed(NativeIr.Type type) {
        return type instanceof RustValue value && value.rust().startsWith("RjcBox<");
    }

    /** The functions whose lambda may give null, and with true those whose second parameter may be null. */
    static final Map<String, Boolean> NULLS = Map.of("RjcMap::compute", true, "RjcMap::compute_if_absent", false, "RjcMap::compute_if_present", false, "RjcMap::merge", false);

    /** The call of a function without a receiver of its own, or on a collection. */
    static StaticCall call(String rustName, NativeIr.Type result, List<NativeIr.Expr> arguments, boolean fallible, StaticCall.Moves moves) {
        if (JavaShared.is(result) && MADE.matcher(rustName).matches()) {
            return (StaticCall) JavaShared.made(call(rustName, JavaShared.inside(result), arguments, fallible, moves));
        }
        if (arguments.stream().anyMatch(JavaShared::part)) {
            String function = rustName;
            java.util.function.IntPredicate reads = index -> READING.contains(function + "#" + index);
            java.util.function.IntPredicate collections = index -> reads.test(index) && index > 0 && !arguments.get(index).type().equals(AT) || index == 0 && !arguments.isEmpty() && kind(arguments.getFirst().type()) != null
                    && (function.startsWith(kind(arguments.getFirst().type()) + "::") || reads.test(0)) || index == 0 && reads.test(0);
            if (java.util.stream.IntStream.range(0, arguments.size()).anyMatch(index -> collections.test(index) && JavaShared.part(arguments.get(index)))) {
                return JavaShared.call(rustName, result, arguments, fallible, collections, reads);
            }
        }
        // Where nothing else says it (new ArrayList<Integer>().size()), rustc needs the type of the elements.
        if (kind(result) != null && ((RustValue) result).owned() && rustName.startsWith(kind(result) + "::") && (arguments.isEmpty() || kind(arguments.getFirst().type()) == null)) {
            rustName = rustName.replace("::", "::" + ((RustValue) result).rust().substring(kind(result).length()) + "::");
        }
        return new StaticCall(rustName, new NativeIr.Signature(result, arguments.stream().map(NativeIr.Expr::type).toList()), arguments, fallible, moves);
    }

    /** The functions that give a new collection. */
    private static final Pattern MADE = Pattern.compile("Rjc(List|Map|Queue)::(new|sized|copied|copy_of|copies|fixed|hash\\w*|linked\\w*|tree\\w*|set_copy_of|array\\w*|heap\\w*)");

    /** A collection as a part of a joined text. */
    static NativeIr.Expr shown(NativeIr.Expr part) {
        String kind = kind(part.type());
        if (kind == null || JavaShared.is(part.type())) return part;
        String rust = ((RustValue) part.type()).rust().replaceFirst("^&(mut )?", "");
        return call(kind + "::whole", new RustValue("&" + rust, RustValue.ASSIGNED, RustValue.Access.REBORROW), List.of(part), false, StaticCall.Moves.NONE);
    }

    /** null in a joined text. */
    private static final String JOINED = """

            impl<T: RjcJoined> RjcJoined for RjcBox<T> {
                fn most(&self) -> usize { self.as_ref().map_or(4, |value| value.most()) }
                fn join(&self, text: &mut String) {
                    match self {
                        Some(value) => value.join(text),
                        None => text.push_str("null"),
                    }
                }
            }
            """;

    /** The Rust behind the types, when the library names one of them. */
    static void write(StringBuilder generated, List<String> items) {
        var used = Pattern.compile("\\bRjc(Element|Ref|Hold|Monitor|Shared|List|Cursor|Map|Entry|Queue|Box|Walker|Backward)\\b").matcher(generated).results().map(java.util.regex.MatchResult::group).collect(java.util.stream.Collectors.toSet());
        if (used.isEmpty()) return;
        boolean joins = generated.indexOf("trait RjcJoined") >= 0;
        generated.append(RustSources.text("java_list"));
        if (used.contains("RjcMap") || used.contains("RjcEntry")) generated.append(RustSources.text("java_map"));
        if (used.contains("RjcQueue")) generated.append(RustSources.text("java_queue"));
        if (used.contains("RjcRef") || used.contains("RjcHold") || used.contains("RjcMonitor")) generated.append(RustSources.text("java_ref"));
        boolean counted = used.contains("RjcShared"), maps = used.contains("RjcMap") || used.contains("RjcEntry"), queues = used.contains("RjcQueue");
        if (counted) {
            generated.append(RustSources.text("java_shared"));
            if (maps) generated.append(RustSources.text("java_shared_map"));
            if (queues) generated.append(RustSources.text("java_shared_queue"));
            if (generated.indexOf("RjcShared<RjcBuilder>") >= 0) generated.append(RustSources.text("java_shared_text"));
        }
        if (joins) {
            generated.append(JOINED).append(RustSources.text("java_said"));
            if (maps) generated.append(RustSources.text("java_said_map"));
            if (queues) generated.append(RustSources.text("java_said_queue"));
            if (counted) generated.append(RustSources.text("java_said_shared"));
            if (generated.indexOf("RjcShared<RjcBuilder>") >= 0) generated.append("\nimpl<'a> RjcJoined for &'a RjcBuilder {\n    fn most(&self) -> usize { 16 }\n    fn join(&self, text: &mut String) { text.push_str(&self.text()); }\n}\n");
            if (used.contains("RjcRef")) generated.append("\nimpl<C: RjcClass> RjcJoined for RjcRef<C> {\n    fn most(&self) -> usize { 16 }\n    fn join(&self, text: &mut String) { text.push_str(&C::text(self)); }\n}\n");
        }
        if (generated.indexOf("__rjc_cross_") >= 0) {
            generated.append(RustSources.text("java_cross_list"));
            if (maps) generated.append(RustSources.text("java_cross_map"));
            if (queues) generated.append(RustSources.text("java_cross_queue"));
            if (counted) generated.append(RustSources.text("java_cross_shared"));
        }
        items.forEach(generated::append);
        if (generated.indexOf("struct RjcText(") >= 0) generated.append(RustSources.text("record_text_item"));
    }

    /** A record as an element: equal when its components are, as the equals that Java gives a record; hashCode as OpenJDK computes it. */
    /** order: the call of the record's compareTo on self and other, null for a record without an order. */
    static String item(NativeIr.ValueRecord record, String order) {
        var same = new StringBuilder();
        var hash = new StringBuilder("0_i32");
        for (int index = 0; index < record.fields().size(); index++) {
            String field = "self.field" + index;
            same.append(index == 0 ? "" : " && ").append("RjcElement::same(&").append(field).append(", &other.field").append(index).append(")");
            hash.append(".wrapping_mul(31).wrapping_add(RjcElement::hash_code(&").append(field).append("))");
        }
        return "impl RjcElement for " + record.name() + " {\n    fn same(&self, other: &Self) -> bool { " + same
                + " }\n    fn hash_code(&self) -> i32 { " + hash + " }\n"
                + (order == null ? "" : "    fn natural(&self, other: &Self) -> std::cmp::Ordering { (" + order + ").cmp(&0) }\n") + "}\n";
    }
}
