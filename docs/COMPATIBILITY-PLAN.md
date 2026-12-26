# Compatibility plugin: replacing the inside of Java classes

The owner's idea, 2026-12-26, kept as written in the second part. **Status: a proposal; nothing of it is built.** It is a project of its own beside RJC's core.
The first part is a review of it (Claude, same day): opinions and open decisions, not findings from a trial. Statements about Mixin and Minecraft are from general
knowledge and are to be checked against pinned sources before any design is fixed.

## Review

**Keep:** one authoritative copy of the data, errors instead of silent breakage, nothing about Minecraft in the core, a small test application first.

**Proposed change: keep the original class and replace its inside.** The class keeps its name and its objects; method bodies become short Java methods that call native code, and
fields move to native storage. Then `instanceof`, identity and most reflection stay as they are, and Mixin has the class it expects: injections at the start and end of a method,
cancelling, `@Overwrite`, `@Invoker` and `@Unique` should need little code of our own. To test first: RJC's change must come before Mixin's.
`@Gate` is then needed mostly for places inside a method.

**The hard limit: transformations of the middle of a method** (`@Redirect`, `@ModifyVariable` and others). They name a place in the old code that a new algorithm does not have.
For each such method, decided at startup:

1. the developer has put a gate there, or
2. the original Java method runs, on the native data: slower, and the mod works, or
3. an error that names the mod and the place.

**Owner decision needed:** the second choice runs Java where native code exists. RJC's rule is no JVM fallback, so the plugin would need its own explicit setting for it.

**Missing in the plan:**

- **Subclasses.** `class MyMob extends Mob` with its own `tick()`. The engine must know which objects have Java overrides and call Java for those. Probably larger than Mixin.
- **Direct field access** (`entity.x`) in other code means rewriting that code when it is loaded. `Unsafe` cannot be seen.
- **Fields that are objects.** A position that is a `Vec3` is a new object at each read, or needs a cache; identity is visible to the reader.
- **Many small calls.** A callback for each entity and tick needs batches: native code does all plain entities, Java the others.
- **Threads.** The simplest rule: other code runs between native phases, never during one.

**What RJC has and lacks:**

| Needed | State |
|---|---|
| Shared arrays, storage by id | There (SHARED-STORAGE-PLAN.md) |
| Native objects that Java holds | There for RJC's classes, and for types of Rust files (D-2026-12-26-07) |
| Native code that calls Java | There for static `@Jvm` methods with primitives and Strings (D-2026-12-26-08): 24 ns on Java 26, 77 on Java 21, 98 on Java 8 |
| Native code of one project calls native code of another | Through Java only, see below |

**Proposed order:**

1. [x] Rust types with private fields as Java objects (D-2026-12-26-07).
2. [x] Calls from native code to Java: exceptions, calls back into native code, the cost of one call (D-2026-12-26-08).
3. [ ] A small application: one class with its fields in shared arrays, one subclass with an override, one real Mixin at the start of a method.
4. [ ] Count which kinds of Mixin popular mods use, to know how often the hard limit is met.
5. [ ] Then the plugin: annotations, discovery, report.

Step 3 answers most of the questions in section 15.

### When another project also uses RJC

The owner's requirement, 2026-12-26: native code of two projects must be able to call each other.

**Built** (D-2026-12-26-09): the build names the other JAR, and a call goes directly from one library into the other. 1.1 ns a call, against 26 ns (Java 26) to 115 ns (Java 8) through Java.

1. B's JAR lists what other native code may call: class, method, types, and one fingerprint for each method.
2. A is compiled against that list. Its generated Rust calls through a function pointer with the same C interface that B has for Java.
3. When A is loaded, it asks B for the pointers and compares the fingerprints. **A difference is an error that names both JARs and the method.** It never goes through Java instead without saying so.

| Question | Answer |
|---|---|
| What can cross | Now: primitives, Strings, slices and shared arrays of primitives. Later: records, when their layout is the same |
| Native objects | Not yet. By address, but only B's functions may read, change or free them: each library has its own allocator |
| Exceptions and panics | As if Java had called B: A returns them unchanged |
| B calls Java during the call | Refused when A is built; go through a `@Jvm` method. Later: A holds its shared arrays alone, as in D-2026-12-26-08 |
| Two versions of RJC in one program | One `rjc-runtime.jar` for all (D-2026-12-26-10): the newest serves JARs of older versions too, and a test keeps that so. In one class loader the newest must stand first; otherwise an error names both JARs |
| Two class loaders | Work, tested, with one runtime for both and with one each: only numbers and addresses go from library to library |
| B is missing | An error when A is loaded. When A names B as optional: `NoClassDefFoundError` at the call, as in Java. To ask before, a `@Jvm` method looks for the class |

Next here: records and native objects across JARs.

### When an object is not what the code expects

A mod or a packet may give any object: another subclass, another type, or `null`. In Java the cast fails, and (from general knowledge, to be checked) Minecraft then ends the connection
with "Network Protocol Error". Rules, so that it is never worse than in Java:

1. **A Java object never enters native code.** Native code has numbers, texts and ids. So a wrong object cannot damage memory; at worst a value is wrong.
2. **The type is checked once, in Java, where the object arrives.** A wrong one gives the exception that Java gives, before native code sees anything. Tried: an `Integer` or `StringBuilder`
   for a `String` is a `ClassCastException`, `null` a `NullPointerException`, and both pass through the native code to the caller. So the handler that Java has for it still works.
3. **A subclass is not an error.** The exact class decides: the known class is done by native code, any other subclass of it by a call into Java, so its overrides run.
4. **An unknown type where any is allowed** stays in a table on the Java side; native code has its id and gives it back untouched.
5. **Values are checked too:** native code keeps its index checks, and ids are looked up, not trusted.
6. **Check first, then change.** A batch is converted completely before native code changes the world, so an error leaves nothing half done. RJC does not do that by itself: after an exception in the
   middle, what was written stays written, as in Java.
7. **The message says who.** Expected type, received type, the place and the JAR the object's class came from, instead of "Network Protocol Error". Whether to drop the packet, skip the
   object or stop is the application's setting, never a guess of RJC.

Rules 1, 2 and 5 hold in RJC today. Rules 3, 4, 6 and 7 are work for the plugin.

## The plan

### 1. Overview

Create an optional RJC plugin that allows developers to replace the underlying implementation and data structure of Java classes while preserving their original external structure and behavior.

The purpose is to allow applications to be completely redesigned and optimized without requiring existing libraries, mods or other integrations to be rewritten.

For example, a Minecraft client could replace its entity storage, world representation, rendering and simulation systems with native implementations while existing Fabric mods continue interacting with the original Minecraft classes.

The plugin should be general-purpose and not exclusively designed for Minecraft.

### 2. Design principles

* Automation first: Developers should not need to manually maintain thousands of compatibility adapters or mapping files.
* Annotation-driven: Annotations define replacements, compatibility gates and any additional requirements.
* Single authoritative implementation: Each original class can have only one registered replacement.
* Single source of truth: External code should interact with the actual replacement data rather than unnecessary duplicate data.
* Minimal overhead: Compatibility mechanisms should only introduce overhead where they are required.
* Strict validation: Unsupported or unresolved compatibility requirements must never be silently ignored.
* Separation: Application-specific compatibility features should remain outside RJC’s core.

### 3. Annotation-based class replacement

Developers identify which original class their implementation represents through an annotation.

```java
@Compatibility("net.minecraft.world.entity.Entity")
public class NativeEntity {
    private int entityId;
    // Completely redesigned implementation
}
```

The plugin should automatically inspect the original class and discover its:

* Methods and constructors.
* Fields and access modifiers.
* Inheritance and implemented interfaces.
* Method signatures and return types.
* Annotations and class metadata.
* External transformations and access requirements.

The original class becomes a compatibility reference rather than a restriction on how the replacement must be implemented.

Developers should be free to change the internal memory layout, storage system, algorithms and execution model while the plugin generates the necessary external structure.

### 4. Compatibility gates

Gates represent controlled points through which external code can interact with a replacement implementation.

```java
@Compatibility("net.minecraft.world.entity.Entity")
public class NativeEntity {
    @Gate
    public void tick() {
        // Optimized implementation
    }
    @Gate
    public double getX() {
        return EntityStorage.x(entityId);
    }
}
```

The plugin should automatically determine what external code requires from each gate and generate the necessary connections.

A gate could provide access to a method, field, return value, argument, callback or internal operation.

Where possible, gates should be resolved automatically based on the original class definition and matching replacement members. Developers should only need to provide additional information when automatic resolution is impossible.

#### Gate execution

| Situation | Behavior |
|---|---|
| No external code uses the gate | No compatibility callback required |
| External code reads a value | Provide the current authoritative value |
| External code modifies a value | Apply the modification to the replacement storage |
| External code injects before execution | Execute the callback before continuing |
| External code injects after execution | Execute the callback after the operation |
| External code cancels execution | Respect cancellation when supported |
| External code modifies a return value | Return the modified result |
| Gate cannot be resolved | Produce an explicit compatibility error |

Gate requirements should preferably be resolved during compilation or application startup rather than repeatedly checked during execution.

### 5. Automatic Mixin integration

The plugin should utilize SpongePowered Mixin’s existing infrastructure wherever possible instead of implementing an entirely separate Mixin system.

The intention is to implement support for each general Mixin behavior once, rather than implementing compatibility separately for every Minecraft class.

The plugin should investigate automatic support for:

| Mixin feature | Intended behavior |
|---|---|
| `@Inject` | Generate the required execution callback |
| `@Accessor` | Generate access to the replacement field |
| `@Invoker` | Generate access to the replacement method |
| `@Shadow` | Resolve the corresponding member |
| `@Unique` | Preserve additional mod-defined members |
| `@Overwrite` | Respect replacement method behavior |
| `@Redirect` | Redirect the corresponding operation |
| `@ModifyArg` | Allow argument modification |
| `@ModifyVariable` | Allow modification of available local values |
| `@ModifyConstant` | Support modification of corresponding constants |
| MixinExtras | Investigate additional injection and wrapping behaviors |

These are intended capabilities, not guarantees that every arbitrary Mixin can automatically be supported.

If an original operation no longer exists in the replacement implementation, the plugin must either resolve an equivalent gate or explicitly report the incompatibility.

### 6. Automatic compatibility workflow

Original application classes

Reference structure and behavior

Annotated replacement classes

Developer-defined implementation

External transformations

Mixins, accessors and other modifications

Compatibility automation

Discover requirements and generate gates, wrappers and connections

Validation and specialization

Resolve compatibility and remove unnecessary overhead

Application execution

Native implementation with required Java compatibility

The entire process should be automated after the developer defines the replacement class and any necessary gates.

Generated compatibility code should not require manual maintenance. When the original application updates or the installed mods change, the plugin should regenerate the affected compatibility infrastructure.

### 7. Native-to-Java communication

Since replacement implementations may execute entirely in native code, RJC must provide a general-purpose mechanism for native code to invoke Java code.

For example, when a native method reaches a gate containing a Mixin callback, execution could behave as follows:

Native execution begins

Compatibility gate

Provide required arguments and data

Java callback executes

Mod reads, modifies or cancels the operation

Resolve callback results

Apply modifications to authoritative data

Native execution continues

Native execution must wait for Java callbacks when the original behavior requires synchronous execution.

Asynchronous execution should only be permitted when it does not change the expected behavior.

The system should avoid converting entire objects when only a few values are required. Shared memory, native references and generated accessors should be preferred wherever safe and practical.

### 8. Virtual fields and objects

The plugin should allow an original Java class to expose fields even when the replacement implementation stores its data completely differently.

For example, the original class may store individual position fields:

```java
class Entity {
    double x;
    double y;
    double z;
}
```

The replacement may instead store all entity positions in shared arrays:

```java
class EntityStorage {
    double[] x;
    double[] y;
    double[] z;
}
```

The compatibility plugin should generate the necessary access mechanisms so that external code can continue interacting with the original entity representation.

Reading an entity’s position should retrieve its current value from the replacement storage. Writing to its position should modify that same storage.

Direct field access may require bytecode transformation because ordinary Java fields cannot automatically redirect reads and writes.

The objective is to avoid maintaining two independent copies of the same information while preserving object identity and expected behavior wherever possible.

### 9. Performance requirements

Compatibility should not become a bottleneck for the replacement implementation.

The native engine should be able to operate directly on its own data without constantly passing through Java compatibility classes.

External Java code

Compatibility gates

Access through generated bridges

Native engine code

Direct access without compatibility overhead

Authoritative native implementation and storage

Performance objectives include eliminating unused callbacks, avoiding unnecessary allocations, minimizing boundary crossings, preventing unnecessary data conversion and caching generated compatibility infrastructure.

The system should also preserve RJC’s strict execution model by resolving implementation choices ahead of time wherever possible.

### 10. Thread safety and ownership

External Java code may modify data that is currently being used by native threads.

The compatibility system must respect RJC’s ownership and concurrency guarantees when exposing native data to Java.

Gates should support appropriate read-only or mutable access. Unknown external code should not automatically be considered thread-safe.

The system must also account for Java callbacks that call back into native code, preventing conflicting access, invalid references and deadlocks.

General ownership and callback safety should be implemented within RJC itself, while the compatibility plugin determines how those mechanisms apply to external transformations.

### 11. Separation of responsibilities

| RJC Core | Compatibility Plugin |
|---|---|
| Native compilation | Class replacement annotations |
| Java-to-native communication | Original class discovery |
| Native-to-Java callbacks | Automatic compatibility gates |
| Shared memory | Mixin integration |
| Native object references | Virtual field generation |
| Ownership and borrowing | Compatibility adapter generation |
| Thread safety | Transformation analysis |
| Memory management | Compatibility validation |
| General compiler optimization | Compatibility specialization |

RJC should not need to understand Minecraft, Fabric or SpongePowered Mixin.

The plugin should use RJC’s general-purpose capabilities to provide additional compatibility features without making them mandatory for other RJC projects.

### 12. Dynamic transformations

Some applications may introduce new class transformations after startup.

Dynamic compatibility support could eventually allow the plugin to detect new transformations, regenerate affected gates and safely update the relevant implementation.

This should be considered a secondary feature. The initial implementation should focus on transformations that are known during application startup.

Dynamic transformations may require additional JVM instrumentation and safe native execution replacement mechanisms.

### 13. Validation and diagnostics

The plugin should automatically generate a compatibility report identifying which external requirements were discovered and how they were resolved.

Example output:

```text
Compatibility Report
--------------------------------
Replacement classes:        120
Discovered transformations: 847
Automatically resolved:     842
Unresolved:                   5
ERROR:
Entity.tick()
Required injection point could
not be resolved.
```

The numbers above are illustrative.

The report should identify the responsible mod or library, original class, targeted member and reason for failure wherever that information is available.

Compatibility errors should be detected as early as possible rather than appearing as unpredictable behavior during gameplay.

### 14. Initial development plan

| Phase | Objective |
|---|---|
| 1 | Implement class replacement annotations and original class discovery |
| 2 | Generate basic method bridges and compatibility wrappers |
| 3 | Implement automatic field access and virtual fields |
| 4 | Integrate general-purpose native-to-Java callbacks |
| 5 | Implement compatibility gates and automatic resolution |
| 6 | Integrate SpongePowered Mixin and test common transformations |
| 7 | Implement compatibility validation and diagnostics |
| 8 | Optimize unused gates, allocations and boundary crossings |
| 9 | Test with actual Minecraft classes and Fabric mods |
| 10 | Investigate dynamic transformations |

The initial prototype should use a small Java application rather than Minecraft itself. This will make it easier to isolate compatibility problems and verify that the system behaves correctly before applying it to thousands of classes.

### 15. Questions for discussion

* How much compatibility can be generated from a single class-level annotation?
* Can SpongePowered Mixin’s transformed bytecode be reused directly to simplify gate generation?
* Can gates be automatically generated without introducing runtime checks?
* How should the system handle fields whose original storage no longer exists?
* Can the plugin preserve reflection and object identity without unnecessary allocations?
* How should internal Mixin injection points be resolved when the original algorithm has been completely replaced?
* Can native callback paths be specialized for installed mods without significantly increasing startup time?
* Which general-purpose features should be implemented in RJC before developing the plugin?

The annotation names, implementation phases and specific resolution mechanisms are proposals for discussion, not finalized design decisions.

#### End goal

Allow developers to completely redesign the internal architecture of an existing Java application while preserving as much external compatibility as possible.

Developers should be able to focus on implementing better algorithms, memory layouts and execution systems rather than manually maintaining compatibility infrastructure.

The developer defines the replacement and its gates. The plugin automates compatibility. RJC handles compilation and execution.
