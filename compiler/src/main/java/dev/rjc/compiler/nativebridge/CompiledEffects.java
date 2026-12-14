package dev.rjc.compiler.nativebridge;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The operations that compiled Rust functions can reach, read from the LLVM IR that rustc writes
 * before any LLVM optimization. At that stage every call is still there, with generic library code
 * and closures compiled for their types, so an operation that is absent cannot run. LLVM removes
 * calls later; it does not add an allocation, a lock or a call cycle.
 *
 * <p>The reader fails closed: a function without a body that is not on the lists below, inline
 * assembly, and a call it does not recognize are {@link Effect#UNKNOWN}.
 */
final class CompiledEffects {
    enum Effect { ALLOCATE, FREE, RECURSION, EXCEPTION, ATOMIC, INDIRECT, LOOP, BULK, UNKNOWN }

    /** A call: the function's symbol, or null for an effect of the instruction itself. */
    private record Site(String target, Effect effect, String text) {}

    /** The straight-line code under one label. */
    private static final class Block {
        final List<Site> sites = new ArrayList<>();
        int instructions;
    }

    private static final class Function {
        final String symbol;
        final String name;
        final boolean defined;
        final boolean noReturn;
        final List<Site> sites = new ArrayList<>();
        int instructions;

        Function(String symbol, String name, boolean defined, boolean noReturn) {
            this.symbol = symbol;
            this.name = name;
            this.defined = defined;
            this.noReturn = noReturn;
        }
    }

    /** What one function reaches: for each effect the calls that lead to it, outermost first. */
    record Reach(Map<Effect, List<String>> paths, long instructions) {}

    /** The largest instruction count this class reports; a count that reaches it has no known bound. */
    static final long UNBOUNDED = Long.MAX_VALUE;

    private static final Pattern HEADER = Pattern.compile("^(define|declare) .*?@(\"[^\"]*\"|[\\w.$]+)\\(");
    private static final Pattern CALLEE = Pattern.compile("([@%])(\"[^\"]*\"|[\\w.$]+)\\(");
    private static final Pattern CALL = Pattern.compile("(^|= |tail |musttail |notail )(call|invoke) ");
    private static final Pattern ATOMIC = Pattern.compile("^(%\\S+ = )?(load atomic|store atomic|cmpxchg|atomicrmw|fence) ");
    private static final Pattern LABEL = Pattern.compile("label %(\"[^\"]*\"|[\\w.$-]+)");
    private static final Pattern BLOCK = Pattern.compile("^(\"[^\"]*\"|[\\w.$-]+):");
    private static final Pattern VARIABLE_LENGTH = Pattern.compile("i(32|64) %");

    /** C library functions of memory and mathematics: they compute a value and touch only the memory they are given. */
    private static final Set<String> PURE = Set.of("memcmp", "bcmp", "memcpy", "memmove", "memset", "strlen",
            "acos", "asin", "atan", "atan2", "cbrt", "cosh", "expm1", "fdim", "hypot", "log1p", "sinh", "tan", "tanh",
            "acosf", "asinf", "atanf", "atan2f", "cbrtf", "coshf", "expm1f", "fdimf", "hypotf", "log1pf", "sinhf", "tanf", "tanhf",
            "fmod", "fmodf", "tgamma", "tgammaf", "erf", "erff", "erfc", "erfcf");
    private static final Set<String> MEMORY = Set.of("memcmp", "bcmp", "memcpy", "memmove", "memset", "strlen");
    private static final Map<String, List<Effect>> ALLOCATOR = Map.of(
            "__rustc::__rust_alloc", List.of(Effect.ALLOCATE),
            "__rustc::__rust_alloc_zeroed", List.of(Effect.ALLOCATE),
            "__rustc::__rust_realloc", List.of(Effect.ALLOCATE, Effect.FREE),
            "__rustc::__rust_dealloc", List.of(Effect.FREE),
            // An empty function that the linker uses to find a missing allocator.
            "__rustc::__rust_no_alloc_shim_is_unstable_v2", List.of());

    private final Map<String, Function> functions = new HashMap<>();
    private final Map<String, Function> byName = new HashMap<>();
    private final Map<String, Long> bounds = new HashMap<>();

    static CompiledEffects read(String llvmIr) {
        var module = new CompiledEffects();
        module.parse(llvmIr);
        return module;
    }

    private void parse(String text) {
        String name = null;
        String attributes = "";
        Function current = null;
        String block = null;
        var edges = new LinkedHashMap<String, List<String>>();
        var blocks = new LinkedHashMap<String, Block>();
        for (String raw : (Iterable<String>) text.lines()::iterator) {
            if (current == null) {
                if (raw.startsWith("; Function Attrs: ")) {
                    attributes = " " + raw.substring("; Function Attrs: ".length()) + " ";
                } else if (raw.startsWith("; ")) {
                    name = raw.substring(2).strip();
                } else if (raw.startsWith("define ") || raw.startsWith("declare ")) {
                    var header = HEADER.matcher(raw);
                    if (!header.find()) throw new IllegalStateException("unrecognized LLVM function: " + raw);
                    String symbol = unquote(header.group(2));
                    boolean defined = header.group(1).equals("define");
                    var function = new Function(symbol, name == null ? symbol : name, defined, attributes.contains(" noreturn "));
                    functions.put(symbol, function);
                    byName.put(function.name, function);
                    if (defined) {
                        if (!raw.endsWith("{")) throw new IllegalStateException("unrecognized LLVM function: " + raw);
                        current = function;
                        block = ENTRY;
                        edges.clear();
                        blocks.clear();
                    }
                    name = null;
                    attributes = "";
                } else if (raw.isBlank()) {
                    name = null;
                    attributes = "";
                }
                continue;
            }
            if (raw.equals("}")) {
                // rustc leaves the blocks of a branch it decided itself, such as an assertion about
                // the size of a type. No branch leads to them, so they cannot run.
                var reachable = reachable(edges);
                blocks.keySet().retainAll(reachable);
                for (var part : blocks.values()) {
                    current.sites.addAll(part.sites);
                    current.instructions += part.instructions;
                }
                if (cycle(List.of(ENTRY), node -> edges.getOrDefault(node, List.of())) != null) {
                    current.sites.add(new Site(null, Effect.LOOP, "a loop"));
                }
                current = null;
                continue;
            }
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith(";")) continue;
            var label = BLOCK.matcher(raw);
            if (label.find()) {
                String next = unquote(label.group(1));
                // The first block may have a label of its own; no branch can name the placeholder.
                if (edges.isEmpty() && block.equals(ENTRY)) edges.put(block, List.of(next));
                block = next;
                continue;
            }
            var targets = LABEL.matcher(line);
            while (targets.find()) edges.computeIfAbsent(block, ignored -> new ArrayList<>()).add(unquote(targets.group(1)));
            var code = blocks.computeIfAbsent(block, ignored -> new Block());
            code.instructions++;
            if (ATOMIC.matcher(line).find()) code.sites.add(new Site(null, Effect.ATOMIC, "an atomic operation"));
            if (CALL.matcher(line).find()) code.sites.addAll(call(line));
            // callbr and any other way to call that this reader does not know.
            else if (line.startsWith("callbr ") || line.contains(" callbr ")) {
                code.sites.add(new Site(null, Effect.UNKNOWN, "inline assembly"));
            }
        }
        if (current != null) throw new IllegalStateException("the LLVM IR ends inside " + current.name);
    }

    private static List<Site> call(String line) {
        var call = CALL.matcher(line);
        call.find();
        String rest = line.substring(call.end());
        var callee = CALLEE.matcher(rest);
        boolean found = callee.find();
        int assembly = rest.indexOf(" asm ");
        if (assembly >= 0 && (!found || assembly < callee.start())) {
            // core::hint::black_box is an empty template.
            return rest.substring(assembly).matches(" asm (sideeffect |alignstack |inteldialect |unwind )*\"\".*") ? List.of()
                    : List.of(new Site(null, Effect.UNKNOWN, "inline assembly"));
        }
        if (!found) return List.of(new Site(null, Effect.UNKNOWN, "an unrecognized call"));
        if (callee.group(1).equals("%")) return List.of(new Site(null, Effect.INDIRECT, "a call through a pointer"));
        String target = unquote(callee.group(2));
        if (target.startsWith("llvm.")) {
            boolean bulk = (target.startsWith("llvm.memcpy.") || target.startsWith("llvm.memmove.") || target.startsWith("llvm.memset."))
                    && VARIABLE_LENGTH.matcher(rest.substring(callee.end())).find();
            return bulk ? List.of(new Site(null, Effect.BULK, "a copy or fill of variable length")) : List.of();
        }
        return List.of(new Site(target, null, null));
    }

    private static String unquote(String name) {
        return name.startsWith("\"") ? name.substring(1, name.length() - 1) : name;
    }

    /** The name of the first block; no label can be spelled this way. */
    private static final String ENTRY = "<entry>";

    private static Set<String> reachable(Map<String, List<String>> edges) {
        var found = new HashSet<>(Set.of(ENTRY));
        var pending = new ArrayDeque<>(found);
        while (!pending.isEmpty()) {
            for (String next : edges.getOrDefault(pending.poll(), List.of())) if (found.add(next)) pending.add(next);
        }
        return found;
    }

    /**
     * A cycle of the graph, as its nodes in order with the first one repeated, or null. Depth-first
     * search without recursion, because a generated function may be long.
     */
    private static List<String> cycle(Iterable<String> roots, java.util.function.Function<String, List<String>> next) {
        var done = new HashSet<String>();
        var open = new LinkedHashMap<String, java.util.Iterator<String>>();
        for (String root : roots) {
            if (done.contains(root)) continue;
            var stack = new ArrayDeque<String>(List.of(root));
            open.put(root, next.apply(root).iterator());
            while (!stack.isEmpty()) {
                String node = stack.peek();
                var targets = open.get(node);
                if (!targets.hasNext()) {
                    done.add(stack.pop());
                    open.remove(node);
                    continue;
                }
                String target = targets.next();
                if (open.containsKey(target)) {
                    var path = new ArrayList<>(open.keySet());
                    var found = new ArrayList<>(path.subList(path.indexOf(target), path.size()));
                    found.add(target);
                    return found;
                }
                if (!done.contains(target)) {
                    stack.push(target);
                    open.put(target, next.apply(target).iterator());
                }
            }
        }
        return null;
    }

    /** The compiled function of a Rust path such as {@code rjc_kernel::rjc_add}, or of an unmangled symbol. */
    private Function find(String name) {
        var function = byName.get(name);
        if (function == null) function = functions.get(name.substring(name.lastIndexOf(':') + 1));
        return function != null && function.defined ? function : null;
    }

    /** Whether a call of the function ends the normal path: a panic, or a fault raised by a lambda. */
    private static boolean raises(Function function) {
        return function.name.endsWith("::__rjc_raise") || function.name.contains("::__rjc_raise::<")
                || function.noReturn && (!function.defined || library(function.name));
    }

    private static boolean library(String name) {
        return name.startsWith("core::") || name.startsWith("alloc::") || name.startsWith("std::") || name.startsWith("hashbrown::");
    }

    /** Everything the function can reach, or null when the module has no such function. */
    Reach reach(String name) {
        var root = find(name);
        if (root == null) return null;
        var paths = new EnumMap<Effect, List<String>>(Effect.class);
        var routes = new HashMap<String, List<String>>(Map.of(root.symbol, List.of()));
        var pending = new ArrayDeque<>(List.of(root));
        while (!pending.isEmpty()) {
            var function = pending.poll();
            var route = routes.get(function.symbol);
            for (var site : function.sites) {
                if (site.target() == null) {
                    paths.putIfAbsent(site.effect(), extended(route, site.text()));
                    continue;
                }
                var callee = functions.get(site.target());
                if (callee == null) {
                    paths.putIfAbsent(Effect.UNKNOWN, extended(route, site.target()));
                } else if (raises(callee)) {
                    paths.putIfAbsent(Effect.EXCEPTION, extended(route, callee.name));
                } else if (callee.defined) {
                    if (routes.putIfAbsent(callee.symbol, extended(route, callee.name)) == null) pending.add(callee);
                } else if (ALLOCATOR.containsKey(callee.name)) {
                    for (var effect : ALLOCATOR.get(callee.name)) paths.putIfAbsent(effect, extended(route, callee.name));
                } else if (PURE.contains(callee.symbol)) {
                    if (MEMORY.contains(callee.symbol)) paths.putIfAbsent(Effect.BULK, extended(route, callee.name));
                } else {
                    paths.putIfAbsent(Effect.UNKNOWN, extended(route, callee.name + " (no body to examine)"));
                }
            }
        }
        var cycle = cycle(List.of(root.symbol), this::callees);
        if (cycle != null) {
            var route = new ArrayList<>(routes.get(cycle.getFirst()));
            if (route.isEmpty()) route.add(root.name);
            cycle.subList(1, cycle.size()).forEach(symbol -> route.add(functions.get(symbol).name));
            paths.put(Effect.RECURSION, List.copyOf(route));
        }
        boolean bounded = cycle == null && !paths.containsKey(Effect.LOOP) && !paths.containsKey(Effect.UNKNOWN)
                && !paths.containsKey(Effect.INDIRECT);
        return new Reach(paths, bounded ? instructions(root) : UNBOUNDED);
    }

    private static List<String> extended(List<String> route, String next) {
        var path = new ArrayList<>(route);
        path.add(next);
        return List.copyOf(path);
    }

    private List<String> callees(String symbol) {
        var result = new ArrayList<String>();
        for (var site : functions.get(symbol).sites) {
            var callee = site.target() == null ? null : functions.get(site.target());
            if (callee != null && callee.defined && !raises(callee)) result.add(callee.symbol);
        }
        return result;
    }

    /** The instructions of the function and of every call in it. Without loops and cycles this bounds one call. */
    private long instructions(Function function) {
        Long known = bounds.get(function.symbol);
        if (known != null) return known;
        long total = function.instructions;
        for (String callee : callees(function.symbol)) {
            long added = total + instructions(functions.get(callee));
            total = added < 0 ? UNBOUNDED : added;
        }
        bounds.put(function.symbol, total);
        return total;
    }
}
