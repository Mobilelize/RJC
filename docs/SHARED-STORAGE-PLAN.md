# Shared storage: stores with columns and durable IDs

Added 2026-12-20. Part 1 is the working plan. Part 2 is the owner's text, unchanged. Where they differ, part 1
holds (D-2026-12-20-01). Implemented so far: "Already there" and the ticked steps.

# Part 1: working plan

## Already there

- `SharedArray<T>`: one memory, records in Java and `&mut [T]` in Rust, no copy (D-2026-12-14-06).
- One owner, `release`/`claim`, `split`, `parallel`, `view` (D-2026-12-14-08 to -10): most of the leases of part 2.
- Nested records inside shared memory, and `@Guarantee` proven on LLVM IR ([GUARANTEES](GUARANTEES.md)).

## Differences from part 2

1. **Native memory from the start**, in one block that holds all columns. Separate Java arrays would be copied
   past the lending limit. Scans run in native code; Java reads and writes single elements.
2. **Columns start at different cache offsets.** Measured: 16 columns in 16 allocations took 8.6 to 10.2 ns per
   element at 1,000,000, in one block 2.6 to 2.7 ns.
3. **The layout is chosen per store**, not always columns: rows win when a loop uses the whole element or looks
   elements up by ID ([numbers](BENCHMARK-RESULTS.md#rows-and-columns-2026-12-20)).
4. **rustc proves `SELF_ONLY` and `NO_STRUCTURAL_CHANGE`.** The generated row function receives only references to
   the fields of its row, and never the store. Version 1 refuses parameters of the element's own class.
5. **A general API** instead of a generated `MotionStore`: `SharedStore<Motion>`, `Id<Motion>`,
   `store.spawn(new Motion(...))`. An IDE knows these types without an RJC plugin. Names are provisional.
6. **Records first**, classes with mutable fields and instance methods later.
7. **Less bookkeeping:** free slots live in the unused tail of `slotOfRow`, generations are unsigned `int`:
   12 instead of 20 bytes per element. Retired slots need a place in that scheme; the model test covers it.
8. **The checks ship with the generator**, not one milestone after it (AGENTS: reject unverified transformations).
9. **First application: particles** owned by RJC, outside the compiler and runtime core. Entity culling later.
10. **Also decided:** Java 8 is the floor; version 1 has a fixed capacity (growing: D-2026-12-20-08); the store counts against
    `rjc.native.memoryBudgetBytes` (64 MB unless set).

## Steps

1. [x] Measure rows against columns without a compiler change (2026-12-20).
2. [x] Column layout (`SharedColumns<T>`, D-2026-12-20-02): one block, staggered columns, the same Java source as for rows.
   Done when the loops of `LayoutKernels` reach the hand-written columns within the noise, and unused fields are
   neither read nor written.
3. [x] `SharedStore` with IDs over either layout (D-2026-12-20-03): spawn, read, destroy, close; randomized model test against a map;
   stale, foreign, reused and exhausted IDs; also on Java 8.
   Growing followed in D-2026-12-20-08, ids that native code resolves, for elements that refer to others, in D-2026-12-20-09.
4. [x] `@Columnar` classes with instance methods (D-2026-12-20-04), with negative tests for aliases, escapes and structural changes.
   Operations on a pair of elements followed in D-2026-12-20-07. A read-only view of columns for many threads followed in D-2026-12-20-10.
5. [x] Particle demo with parallel scans (D-2026-12-20-05): `examples/native-jar/demo/nativejar/sparks`.

Later, each only with a measurement: dirty tracking (per chunk done, D-2026-12-22-08; per row open), hot and cold fields,
loop fusion (measured for the fountain, D-2026-12-22-14), blocked layouts. A spatial
grid is a library on top, not compiler work.

# Part 2: the owner's plan

## RJC shared storage design and implementation plan

**Decision proposed for review** — Let a developer write one ordinary instance method. RJC owns the field layout, proves which instances the method may touch, and emits a loop that operates directly on arrays. Start with RJC-owned data and a single writer. All API names are provisional.

**The central rule** — An ID answers “which object?” A row answers “where is it now?” A borrow answers “what may this code do?” Keep these independent. Only objects that need a durable reference pay for identity. A temporary calculation or embedded vector can disappear into the surrounding row.

### 1. Developer experience

~~~java
@Columnar
final class Motion {
    private double x, y, z;
    private double vx, vy, vz;

    @Guarantee({SELF_ONLY, NO_ALLOCATION, NO_STRUCTURAL_CHANGE})
    void advance(double dt) {
        x += vx * dt;
        y += vy * dt;
        z += vz * dt;
    }
}
~~~

Proposed generated API for the owner of one world. The six spawn arguments below follow an explicitly declared constructor or generated named factory schema. Production tooling should show parameter names in the IDE.

~~~java
MotionStore motions = new MotionStore(10_000);
MotionId a = motions.spawn(10, 64, 20, 1, 0, 0);
motions.advanceAll(0.05);
double x = motions.readX(a);
motions.destroy(a);
~~~

Use the class annotation once. Infer field reads and writes from method bodies. Reuse the existing RJC Guarantee proposal for required properties. Allow a package default for strict checks on opted-in types. New guarantee names here are proposals. Developers should never maintain a second list of fields or remember to update a reverse map.

Initially the class is a schema with methods. Construction goes through the generated store. Restrict raw new expressions to verified factories until RJC can prove the destination store and lifetime. A future compiler pass may rewrite ordinary construction inside an explicit world scope. Never guess a global current world.

**Generated loop, simplified**

~~~java
for (int r = 0; r < count; r++) {
    x[r] += vx[r] * dt;
    y[r] += vy[r] * dt;
    z[r] += vz[r] * dt;
}
~~~

One individual read resolves one ID. A full scan already knows the valid row range. It needs no ID lookups, temporary Motion instances, or per-row callbacks. Check access once at entry and keep the layout fixed until exit. JVM bounds-check elimination and vectorization remain measurement questions.

### 2. Identity and lifetime

Give each store a unique opaque token for its lifetime. A typed MotionId contains that token and a local long with the slot in the low 32 bits and generation in the high 32. Java array indexing limits v1 to nonnegative int slots below capacity. Start generations at 1. The full identity includes the token. A bare long is usable only within its proven store scope.

| Private data | Purpose |
| --- | --- |
| rowOfSlot[s] | Current dense row, or −1 if dead |
| generation[s] | Unsigned 32-bit version, held in a long in the demo |
| slotOfRow[r] | Reverse lookup to repair moves |
| free[] | Available slots, excluding retired slots |
| x[], y[], z[], vx[], vy[], vz[] | Dense columns with active range [0, count) |

#### Worked example

| Action | Dense rows in order | Effect on references |
| --- | --- | --- |
| Spawn A, B, C | A, B, C | Slots 0, 1, 2 at generation 1 |
| Remove B | A, C | C moves to row 1 and keeps slot 2, generation 1 |
| Spawn D | A, C, D | D takes slot 1, generation 2 at row 2 |
| Delayed update for B | A, C, D | Reject generation 1 before any write |

1. **Create** under exclusive structural access. Reserve space, initialize every column including defaults, then publish the mappings and count. Roll back uncommitted reservations on failure. Never expose a partly built receiver.
2. **Resolve** under an active borrow. Validate owner, token, slot bounds, liveness and generation before accessing the row. A strict lookup fails on stale IDs. A separate tryRead operation can explicitly report absence for delayed events.
3. **Destroy** under exclusive access. Move the last row into the gap across every column, repair both maps, clear obsolete references and flags, invalidate the removed slot and increment its generation. Retire it permanently on exhaustion. If no capacity remains, report exhaustion. Never wrap.
4. **Close** after workers finish. Reject all later access. Give the next world a fresh token even if it loads identical data. Keep network IDs, UUIDs and save identifiers in a separate mapping. Rebuild local IDs when loading.

A handle is unique per lifetime, although many references can name that lifetime. Never serialize raw rows. Never accept a client-supplied long as authority. A durable Java handle may allocate. For internal relationships in one verified store, pack local keys in a long array and keep the token with the enclosing batch. Avoid a global atomic ID increment in the hot loop.

### 3. Preventing accidental cross-entity access

Grant the store owner structural operations. Give systems narrower generated views. The default instance method sees only its receiver and primitive arguments. A method with SELF_ONLY may neither read nor write another row, even through a helper.

| Requested operation | Enforcement |
| --- | --- |
| Change this.x | Resolve the implicit receiver to the current row |
| Read another entity | Require an explicit read view or immutable snapshot outside SELF_ONLY |
| Change two entities | Require a separate pair operation with two live, distinct handles and exclusive access to both |
| Store a borrowed view in a field, task or closure | Reject escape at compilation |
| Pass a raw column to arbitrary code | Reject the call |
| Spawn, destroy, compact or resize inside a scan | Reject or issue an explicit deferred command outside the pure kernel |
| Read a valid ID from another store | Reject on token mismatch even when its bits match |

Java private fields alone allow access to another instance from inside the same class. RJC must track receiver provenance across assignments, method calls, aliases and captured values.

~~~java
@Guarantee(SELF_ONLY)
void bad(Motion other) {
    Motion alias = other;
    alias.x = x;
}
~~~

Proposed diagnostic — RJC-S104 at alias.x. Write targets parameter other through alias. SELF_ONLY permits only this. Move the operation into a verified pair system.

**Proof boundary.** Resolve dynamic handles while holding the borrow. A successful check followed by concurrent removal would be unsafe. In v1 use one owner thread and no reentrant callbacks. Later use shared read leases or exclusive write leases over declared columns and row ranges. Structural changes require all leases to end. Reject overlapping reads and writes unless ordered. Never expose the store owner inside an unprivileged kernel.

The guarantee covers verified code and trusted generated accessors. Arbitrary code with invasive reflection, bytecode rewriting, unsafe memory access or native pointers lies outside that boundary. Keep the arrays private and reject unverifiable entry points in strict builds. A same-process mod is not a security sandbox.

### 4. Compiler implementation

1. **Resolve** symbols and types with javac. Accept final, RJC-owned classes with private primitive fields and a restricted constructor. Reject unsupported inheritance, volatile fields, synchronization, escaping this, reflection-dependent field access, object identity operations and unknown virtual calls in the transformed region.
2. **Infer effects** for each method and transitively for helpers. Track read/write columns, receiver origin, allocation, escape, structural mutation, external calls, possible exceptions and order dependence. Unknown effects fail required guarantees. Cache summaries by method body, dependency summaries and compiler version.
3. **Lower** to typed IR with distinct operations for checked handle resolution, scoped row access, column load/store and structural mutation. A raw integer cannot become a row through a source-level cast. Verify again after transformations.
4. **Generate** fields, initialization, moves, cleanup, diagnostics and kernels from one deterministic schema. Include a schema fingerprint in generated bindings. Reject mismatched native layouts at load. Keep source locations for every lowered access.
5. **Preserve semantics** including evaluation order, wrapping integer arithmetic, floating-point behavior and observable exceptions. Reject reordering across callbacks, reductions, early exits or possibly throwing operations until equivalent behavior is proven. Dense iteration order changes after deletion. Use it only where order is unspecified or proven irrelevant.
6. **Choose the backend at build time.** Start with JVM arrays. For verified native batches, generate one Rust call per batch with bounded, lifetime-checked slices and disjoint mutable ranges. Prefer native-owned storage for consecutive native passes. Include any conversion, binding and synchronization costs. Never assume that separate Java arrays can be borrowed together without copying. A required native build must fail if unsupported.

Example build report for advanceAll, illustrative only

~~~text
Reads       x y z vx vy vz dt
Writes      x y z on current row
Proven      self only, no allocation in loop, stable structure
Order       independent rows
Backend     JVM, six double columns
Unknown     SIMD width and elapsed time until measured
~~~

### 5. Distant entities and distant memory

A position of 30 million uses the same column space as a position of 3. Never allocate an array indexed by world coordinates or by a sparse external entity number.

- **Full-world operations** scan dense columns directly. Entities far apart in the world can be neighbors in memory.
- **Nearby operations** use a separate sparse grid keyed by occupied cells. Compute floor(x / cellSize) on each axis, including negative coordinates. Enumerate intersecting cells, then apply exact distance or bounds tests. Keep stable handles in long-lived buckets. Resolve to temporary rows only while a lease prevents relocation.
- **Large objects** need conservative bounds. Index all overlapped cells and deduplicate candidates, or keep an oversized-object list. If moving between frames matters, use swept bounds. Test teleports, negative boundaries and clustered crowds against brute force.
- **Update costs** matter. Update membership only on cell changes, publish the index for the correct simulation version, and include maintenance time in measurements. For dense crowds a linear pass may win. If scattered lookups dominate, group candidate rows by page under a lease when order allows.
- **Rendering** can skip invisible work when the result is equivalent. Distance alone does not authorize skipping gameplay ticks, networking or events.

For 10,000 entities, six double columns have 480,000 bytes of payload. The demo's three int metadata arrays and one long generation array add 200,000 bytes at capacity 10,000. This excludes headers, stores, external handles and spatial indexes. A tiny class with many random accesses may cost more than ordinary objects.

### 6. Additional RJC features, in priority order

| Priority | Feature | When to use it | Guardrail |
| --- | --- | --- | --- |
| 1 | Automatic field access report | Identify fields used together and unused loads | Report measured frequencies separately from static effects |
| 2 | Embedded value flattening | Expand an immutable Vec3 into x, y, z columns | Preserve nullability and reject observable reference identity |
| 3 | Dirty tracking | Refresh render data only for changed rows | Cover all writes, moves and deletions. Track consumer versions independently |
| 4 | Hot and cold field separation | Keep inventory and labels out of movement passes | Compare added indirection and memory retention |
| 5 | Loop fusion | Combine compatible position and derived-bounds passes | Prove equivalent ordering, exceptions and dependencies |
| 6 | Parallel scheduling | Split contiguous ranges among workers | Require disjoint writes, stable reads and a join before mutation |
| 7 | Blocked layouts | Compare small blocks of columns with full columns and packed records | Choose from repeatable workload data at build time |
| 8 | Deferred interactions | Gather contacts, then apply changes in a defined order | Revalidate generations and define duplicate and stale command handling |

A useful future extension is identity elision. If the compiler proves no external reference survives a batch, omit the slot table for that temporary collection entirely. Keep durable IDs for entities that can be targeted later.

### 7. Minecraft integration and release gates

**First target** — A client-side visibility candidate pass over conservative render bounds. Keep vanilla entities authoritative. At a defined extraction point copy only required bounds and identifiers into an RJC-owned snapshot. Keep a mapping back to vanilla entities for the relevant frame. Preserve special rendering rules, interpolation, custom bounds, callbacks and ordering. Use the original path for entities outside the approved scope by explicit integration design. Do not silently bypass required guarantees.

| Milestone | Deliverable | Pass condition |
| --- | --- | --- |
| M0 | Reference store and randomized model test | Stale, foreign and reused handles cannot access replacements. Every move preserves values |
| M1 | Compiler-generated JVM store for Motion | Generated code matches a plain Java reference across creation, updates, removal and constructor failure |
| M2 | Effect checker and negative compilation suite | Aliases, escaped borrows, unknown helpers, structural changes and cross-row writes fail with source locations |
| M3 | Visibility pass running alongside vanilla | Zero missed visible entities on recorded camera paths. Verify world changes, teleports, despawns and modded bounds |
| M4 | Benchmark and choose layout | Measure end-to-end cost including extraction and index upkeep. Keep an optimization only with repeatable benefit |
| M5 | Parallel and native variants | Differential results match JVM semantics. Stress cancellation, worker failure, close and stale commands |

**Benchmark matrix.** Use JMH for isolated JVM tests with warmup, multiple forks, consumed results and identical input seeds. Compare ordinary objects, packed primitive records, dense columns, columns accessed by ID and columns plus grid. Test 100, 1,000, 10,000 and 100,000 rows. Include selective reads, random targets, full scans, crowded cells and 0%, 1% and 20% churn. Separate cold startup from warm runs. Report ns per entity, total bytes, allocations, GC pauses, median and p95/p99 frame time. Measure CPU and GPU separately in the client. Compare extraction plus culling plus downstream rendering against the same scene and camera path. Never infer an FPS gain from an addition loop.

**Companion program** — Run `java RjcStorageDemo.java` with JDK 21. It models a single-owner store, two columns, swap removal, generation retirement and checked reads. It passed 100,000 seeded randomized operations against a map plus targeted edge cases. The demo deliberately exposes a simple record for testing malformed IDs. It contains no compiler plugin, borrow checker, spatial index, Minecraft integration or speed measurement.

### Research and design precedents

- [Rust slotmap](https://docs.rs/slotmap/latest/slotmap/) explains versioned keys, dense iteration, extra indirection and wraparound. RJC adds explicit store scope and retires exhausted slots.
- [Unity Entities archetypes](https://docs.unity.cn/Packages/com.unity.entities@1.0/manual/concepts-archetypes.html) describes packed component arrays and moving the last row to fill a hole. Begin with a single layout per class to avoid frequent migration.
- [Bevy Query](https://docs.rs/bevy_ecs/latest/bevy_ecs/system/struct.Query.html#disjoint-queries) illustrates conflicting mutable access and disjoint queries. RJC should reject statically provable conflicts at build time.
- [Clang function effect analysis](https://clang.llvm.org/docs/FunctionEffectAnalysis.html) provides a precedent for checking effects through calls. RJC would add receiver and column provenance.
- [NVIDIA GPU Gems, chapter 32](https://developer.nvidia.com/gpugems/gpugems3/part-v-physics-simulation/chapter-32-broad-phase-collision-detection-cuda) discusses spatial subdivision and duplicate candidates. The proposed grid can start on the CPU.
- [OpenJDK JMH](https://github.com/openjdk/jmh) provides the JVM benchmark harness. Use an in-client replay for total frame cost.
