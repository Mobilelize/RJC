package dev.rjc.compiler.nativebridge;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Whether the objects, collections and texts of Java code are counted for several threads or for one. This is decided when the program is
 * compiled, and nothing is tested when it runs.
 *
 * <p>Java code that is native starts no thread. What one call makes stays in the thread of that call, unless something keeps it for the next
 * call, which may come from another thread: a field of a native object, or a static field. A program that keeps nothing counted there has
 * plain counters (rust/java_alone.rs), and any other has atomic ones (rust/java_sync.rs). The plain ones are not Send, so rustc refuses a
 * program in which Rust code gives one to a thread. Native objects are the one place that rustc does not see, because Java holds them as a number.
 */
final class Counting {
    private Counting() {}

    private static final Pattern STRUCT = Pattern.compile("(?m)^(?:pub )?struct (Rjc(?:Object|Record)\\w*) \\{([^}]*)}");
    private static final Pattern NAME = Pattern.compile("\\bRjc\\w+");
    /** The bounds that java_list.rs, java_map.rs, java_queue.rs and java_ref.rs write for objects that several threads may reach. */
    private static final Pattern BOUNDS = Pattern.compile("(type RjcOrder<T> = Option<rjc_sync::Arc<dyn Fn\\(T, T\\) -> i32|\\border: impl Fn\\((?:T, T|K, K)\\) -> i32"
            + "|\\btrait RjcClass: Sized|\\btype Cell: Default|\\bimpl<T: Clone(?=[^>]*> RjcHold)) \\+ Send \\+ Sync");
    /** Names in a field that hold no counter themselves. Any other name may hold one: a map or a queue has its Comparator counted. */
    private static final Set<String> PLAIN = Set.of("RjcList", "RjcBox", "RjcBuilder");

    /** Adds the module that the support code names, when it does. */
    static void write(StringBuilder generated) {
        if (generated.indexOf("rjc_sync::") < 0) return;
        if (!alone(generated)) {
            generated.append(RustSources.text("java_sync"));
            return;
        }
        // Only in RJC's own types: a function of Rust's library may ask for Send too, and keeps that.
        String program = BOUNDS.matcher(generated).replaceAll("$1");
        generated.setLength(0);
        generated.append(program).append(RustSources.text("java_alone"));
    }

    static boolean alone(CharSequence program) {
        if (Pattern.compile("static CELL: std::sync::LazyLock<(?!std::sync::atomic::)|\\bthread::(spawn|scope|Builder)").matcher(program).find()) return false;
        Map<String, String> structs = new HashMap<>();
        for (var found = STRUCT.matcher(program); found.find(); ) structs.put(found.group(1), found.group(2));
        // An object whose fields were not read here.
        if (Pattern.compile("\\bstruct RjcObject").matcher(program).results().count() != structs.keySet().stream().filter(name -> name.startsWith("RjcObject")).count()) return false;
        return structs.keySet().stream().filter(name -> name.startsWith("RjcObject")).noneMatch(name -> keeps(name, structs));
    }

    /** Whether a struct holds a counter; a record holds no record of its own kind. */
    private static boolean keeps(String struct, Map<String, String> structs) {
        if (Pattern.compile("\\b(dyn|impl)\\b").matcher(structs.get(struct)).find()) return true;
        return NAME.matcher(structs.get(struct)).results().map(java.util.regex.MatchResult::group)
                .anyMatch(name -> !PLAIN.contains(name) && !name.equals(struct) && (!structs.containsKey(name) || keeps(name, structs)));
    }
}
