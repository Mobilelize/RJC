package dev.rjc.compiler.nativebridge;

import java.math.BigInteger;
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
    private record Site(String target, Effect effect, String text, long times) {
        Site(String target, Effect effect, String text) { this(target, effect, text, 1); }

        /** The same call in a block that runs this many times. */
        Site repeated(long count) { return new Site(target, effect, text, count); }
    }

    /** The straight-line code under one label. */
    private static final class Block {
        final List<Site> sites = new ArrayList<>();
        int instructions;
        /** How often the block runs at most in one call of the function. */
        long times = 1;
    }

    private static final class Function {
        final String symbol;
        final String name;
        final boolean defined;
        final boolean noReturn;
        final List<Site> sites = new ArrayList<>();
        /** The most instructions that one call runs, without those of the functions it calls. */
        long instructions;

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
    /**
     * Where a function that must not unwind sends a panic of a function it calls. They run only after
     * that panic, which is an effect itself, so alone they are no exception. rustc puts them around
     * every call in an extern "C" function whose callee it did not inline.
     */
    private static final Set<String> AFTERMATH = Set.of("core::panicking::panic_cannot_unwind", "core::panicking::panic_in_cleanup");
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
        return read(llvmIr, "");
    }

    /**
     * The LLVM passes for {@link #read(String, String)}: they inline calls, turn variables into
     * values and give loops one shape, and then print what LLVM's scalar evolution knows about each
     * loop. No pass here removes a loop or replaces it by a formula (indvars, loop-deletion and
     * loop-idiom do), because the library that is shipped need not have had that done to it.
     */
    static final String LOOP_PASSES = "cgscc(inline),function(sroa,early-cse,instcombine<no-verify-fixpoint>,simplifycfg,"
            + "loop-simplify,loop(loop-rotate),instcombine<no-verify-fixpoint>,simplifycfg,loop-simplify,lcssa),"
            + "function(print<scalar-evolution>)";

    private static final Pattern ANALYZED = Pattern.compile("^Printing analysis 'Scalar Evolution Analysis' for function '(.*)':$");
    private static final Pattern COUNTED = Pattern.compile(
            "^Loop %(\"[^\"]*\"|[\\w.$-]+): (constant|symbolic) max backedge-taken count is (?:i(\\d+) (true|false|-?\\d+)$)?.*");

    /**
     * Reads a module that went through {@link #LOOP_PASSES}, with what they printed. A loop is an
     * effect only when LLVM has no count for it. A count may depend on an argument, such as the length
     * of a slice; what matters is that it is known when the loop starts.
     */
    static CompiledEffects read(String llvmIr, String analysis) {
        var module = new CompiledEffects();
        Map<String, BigInteger> most = Map.of();
        var symbolic = new HashSet<String>();
        String function = null;
        for (String line : (Iterable<String>) analysis.lines()::iterator) {
            var analyzed = ANALYZED.matcher(line);
            if (analyzed.matches()) {
                function = analyzed.group(1);
                most = module.repetitions.computeIfAbsent(function, ignored -> new HashMap<>());
                continue;
            }
            var counted = COUNTED.matcher(line);
            if (function == null || !counted.matches()) continue;
            String loop = unquote(counted.group(1));
            if (counted.group(2).equals("symbolic")) {
                symbolic.add(function + " " + loop);
            } else if (counted.group(3) != null) {
                // LLVM prints an unsigned count as a signed number, and one bit as true or false.
                var count = switch (counted.group(4)) {
                    case "true" -> BigInteger.ONE;
                    case "false" -> BigInteger.ZERO;
                    default -> new BigInteger(counted.group(4));
                };
                if (count.signum() < 0) count = count.add(BigInteger.ONE.shiftLeft(Integer.parseInt(counted.group(3))));
                most.put(loop, count.add(BigInteger.ONE));
            }
        }
        module.repetitions.forEach((name, loops) -> loops.keySet().removeIf(loop -> !symbolic.contains(name + " " + loop)));
        module.parse(llvmIr);
        return module;
    }

    /** Function symbol -> the first block of each counted loop -> how often it runs at most per entry of the loop. */
    private final Map<String, Map<String, BigInteger>> repetitions = new HashMap<>();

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
                if (!weigh(reachable, edges, ENTRY, 1, blocks, repetitions.getOrDefault(current.symbol, Map.of()))) {
                    current.sites.add(new Site(null, Effect.LOOP, "a loop whose number of steps is not known when it starts"));
                }
                for (var part : blocks.values()) {
                    for (var site : part.sites) current.sites.add(site.repeated(part.times));
                    current.instructions = sum(current.instructions, product(part.instructions, part.times));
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
     * Sets how often each block of a part of a function runs, and says whether every cycle in it is
     * a counted loop. Each cycle must be entered at one block only, the first of a loop that LLVM
     * counted; without the edges back to that block the rest of the cycle is examined the same way.
     */
    private static boolean weigh(Set<String> part, Map<String, List<String>> edges, String entry, long times,
                                 Map<String, Block> blocks, Map<String, BigInteger> counts) {
        boolean counted = true;
        for (var cycle : cycles(part, edges)) {
            var entries = new HashSet<String>();
            if (cycle.contains(entry)) entries.add(entry);
            for (String from : part) {
                if (cycle.contains(from)) continue;
                for (String to : edges.getOrDefault(from, List.of())) if (cycle.contains(to)) entries.add(to);
            }
            String first = entries.size() == 1 ? entries.iterator().next() : null;
            var count = first == null ? null : counts.get(first);
            if (count == null) {
                counted = false;
                continue;
            }
            long inner = product(times, count.bitLength() < Long.SIZE ? count.longValue() : UNBOUNDED);
            for (String block : cycle) if (blocks.containsKey(block)) blocks.get(block).times = inner;
            var rest = new HashMap<String, List<String>>();
            for (String from : cycle) {
                rest.put(from, edges.getOrDefault(from, List.of()).stream().filter(to -> !to.equals(first)).toList());
            }
            counted &= weigh(cycle, rest, first, inner, blocks, counts);
        }
        return counted;
    }

    /** The strongly connected parts of the graph that have a cycle, by Kosaraju's algorithm without recursion. */
    private static List<Set<String>> cycles(Set<String> part, Map<String, List<String>> edges) {
        var finished = new ArrayList<String>();
        var seen = new HashSet<String>();
        var back = new HashMap<String, List<String>>();
        for (String from : part) {
            for (String to : edges.getOrDefault(from, List.of())) {
                if (part.contains(to)) back.computeIfAbsent(to, ignored -> new ArrayList<>()).add(from);
            }
        }
        for (String root : part) {
            if (!seen.add(root)) continue;
            var stack = new ArrayDeque<Map.Entry<String, java.util.Iterator<String>>>();
            stack.push(Map.entry(root, edges.getOrDefault(root, List.of()).iterator()));
            while (!stack.isEmpty()) {
                var node = stack.peek();
                if (!node.getValue().hasNext()) {
                    finished.add(stack.pop().getKey());
                    continue;
                }
                String next = node.getValue().next();
                if (part.contains(next) && seen.add(next)) {
                    stack.push(Map.entry(next, edges.getOrDefault(next, List.of()).iterator()));
                }
            }
        }
        var result = new ArrayList<Set<String>>();
        var placed = new HashSet<String>();
        for (String root : finished.reversed()) {
            if (!placed.add(root)) continue;
            var found = new HashSet<>(Set.of(root));
            var pending = new ArrayDeque<>(found);
            while (!pending.isEmpty()) {
                for (String from : back.getOrDefault(pending.poll(), List.of())) {
                    if (placed.add(from)) {
                        found.add(from);
                        pending.add(from);
                    }
                }
            }
            if (found.size() > 1 || edges.getOrDefault(root, List.of()).contains(root)) result.add(found);
        }
        return result;
    }

    /** Arithmetic on counts; a result that is too large is UNBOUNDED. */
    private static long product(long left, long right) {
        if (left == 0 || right == 0) return 0;
        return left > UNBOUNDED / right ? UNBOUNDED : left * right;
    }

    private static long sum(long left, long right) {
        return left > UNBOUNDED - right ? UNBOUNDED : left + right;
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

    /** Whether a call of the function ends the normal path: a panic, a throw, or a fault raised by a lambda or a refused allocation. */
    private static boolean raises(Function function) {
        return function.name.endsWith("::__rjc_refuse") || function.name.endsWith("::__rjc_thrown") || function.name.endsWith("::__rjc_raise") || function.name.contains("::__rjc_raise::<")
                || function.noReturn && (!function.defined || library(function.name));
    }

    private static boolean library(String name) {
        return name.startsWith("core::") || name.startsWith("alloc::") || name.startsWith("std::") || name.startsWith("hashbrown::");
    }

    /** Everything the function can reach, or null when the module has no such function. */
    Reach reach(String name) {
        return reach(name, Set.of());
    }

    /** What the function can reach without entering the functions named stops (Rust paths, as for {@link #reach(String)}). */
    Reach reach(String name, Set<String> stops) {
        var root = find(name);
        if (root == null) return null;
        var stopped = new HashSet<String>();
        for (String stop : stops) {
            var function = find(stop);
            if (function != null) stopped.add(function.symbol);
        }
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
                if (callee != null && stopped.contains(callee.symbol)) continue;
                if (callee == null) {
                    paths.putIfAbsent(Effect.UNKNOWN, extended(route, site.target()));
                } else if (raises(callee)) {
                    if (!AFTERMATH.contains(callee.name)) paths.putIfAbsent(Effect.EXCEPTION, extended(route, callee.name));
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
        var cycle = cycle(List.of(root.symbol), symbol -> callees(symbol).stream().filter(callee -> !stopped.contains(callee)).toList());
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

    /** The most instructions of one call with the calls in it. Only for code without a call cycle or an uncounted loop. */
    private long instructions(Function function) {
        Long known = bounds.get(function.symbol);
        if (known != null) return known;
        long total = function.instructions;
        for (var site : function.sites) {
            var callee = site.target() == null ? null : functions.get(site.target());
            if (callee != null && callee.defined && !raises(callee)) total = sum(total, product(site.times(), instructions(callee)));
        }
        bounds.put(function.symbol, total);
        return total;
    }
}
