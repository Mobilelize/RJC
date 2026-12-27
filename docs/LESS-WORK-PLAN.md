# Doing less work: masks, compact storage and guarantees

Five plans of the owner, 2026-12-27, kept as written in part 2. **Status: ideas. Nothing of them is built as RJC features; `Selection` and the items under "Already there" existed before.**
Part 1 is a review (Claude, same day): opinions, not findings from a trial. Where they differ, part 1 holds. Order: after the list of what must be done before the release.

# Part 1: review

## The rule for data that others can change

The owner's concern: a value may be changed from outside and hold something larger, smaller or never defined. A fact about a value holds only as far as RJC controls who writes it.

| Who can write the data | What RJC may do |
|---|---|
| Native code alone | Prove the range once; no check after that |
| Java or mods, through RJC's methods | Check at every write. A value that does not fit moves the storage to a wider form; it is never cut off |
| Anyone, at any time | Assume nothing: copy and check the copy, or run the general code |

- A surprising value may make a program slower, never wrong. If a guarantee was asked for and cannot be proved, the build fails.
- A saved answer (a mask, a count, a mesh) holds the version of everything it was made from. A change makes it invalid.
- A check on data that another thread can still change proves nothing. Take ownership or a copy first.

## Already there

- `Selection` over a `SharedStore`: a range, a list of rows or a bitset, refused after the rows change (D-2026-12-22-09).
- Saved results with a version for each chunk: `ChunkResults` (D-2026-12-22-08).
- LLVM versions some loops itself: `@SameLength` removed the checks and gained nothing (D-2026-12-22-07). Measure before specializing by hand.
- Grouping by key was slower than a branch for each element in every case measured (D-2026-12-22-11).

## Order

1. [ ] Skip work before it is done: masks for the stages of one pass, on `Selection`.
2. [ ] Visit only what changed: compare two sets of bits and walk the difference. First trial: the three forms of the Anti-Xray flags with the same edits.
3. [ ] A special version of a loop for a fixed size, with one check at its start.
4. [ ] Compact storage that can grow: a palette, or a base with small offsets.
   Plan 4's `@Spatial`, `@BitPlane` and `@Bits` belong here: a dense block of flags with its position implied, Y contiguous. For few, scattered entries a sorted list of short positions is smaller than any plane.
5. [ ] `@Range`, checked at the boundary, once one of the above needs it. The other annotations one at a time, each with a measured use.

Only if the programmer asks for it: approximate mathematics. In the Minecraft plugin or the game, not in RJC's core: rays, meshes, render caches, culling.

## About the numbers

They are from C++ on a server processor, partly from an earlier discussion, and were not repeated here. `RJC-Mask-Test.cpp`, which the first plan names, is not in this repository. The first test only counts; a program
that then does something with each match gains less in proportion. One pass there saves about 13 to 20 microseconds, and a frame at 60 per second has 16,667.
Plan 4's factor of about 150 for bit planes is against a Java byte loop at 0.81 ns a position. Plan 1's C++ byte scan on the same processor model, of a similar condition, took about 0.05 ns (13.5 microseconds for 262,144) and its
planes 0.004. So most of that factor seems to be the byte loop, not the storage: about 12 times is left against well compiled code. To be measured: the plain loop through RJC. `PackedTrial.java` is not in this repository.
No speed is claimed for RJC until its own benchmark shows it, with the upkeep of the masks included.

Plan 5 (masks of bits) names its sources and says that nothing was measured. Its formulas for faces, thresholds, packed fields and the break-even point were read through and hold. One number does not: the
entity loop reads five masks (`active`, `visible`, `alive`, `inRange`, `occluded`), so 6,280 bytes, not 5,024. It fits steps 1 and 2 above, and its rule is the one to use: a kept mask pays when
queries x (time saved for each) is more than building plus updating it. `@Packed`, `@BitSliced` and `@BitMask` wait for a measured use, as the other annotations. The mesher belongs in the Minecraft plugin.

# Part 2: the owner's plans

## Plan 1: optimization research plan

RJC optimization research plan

Decision for the developer. Start with a fixed condition that several systems consume. Compare caching its answer with storing bit planes that support changing thresholds. Add a hierarchy only where entire groups are often empty. Keep ordinary Java as the reference implementation.

This is an experiment plan for RJC and its Minecraft client. No compiler or client changes have been made. The first experiment below ran locally. The linked projects supply design ideas, and their performance claims have not been independently reproduced.

1. Small experiment completed

Count slots satisfying eligible && level >= 6 over 262,144 slots with unsigned levels from 0 through 15. The four implementations share input columns and receive the same edits.

• Bytes scan two byte arrays using ordinary comparisons.
• Bit planes store one bit per slot for each of the four binary digits plus eligibility. For 64 slots at a time, compute eligible & (bit8 | (bit4 & bit2)) and count set bits. Values 8–15 qualify automatically, and 6–7 have both the 4 and 2 bits set.
• Hierarchy adds one summary bit per group of 64 slots indicating whether any slot is eligible. Traverse only nonempty groups. A summary word covers 4,096 slots.
• Cached answer maintains one bit per slot for the entire predicate at write time. Query by counting bits. If only the count is needed, a running counter is another baseline to test before adopting this design.

Timings

Microseconds per update-and-count pass, first run of the final four-way test. Lower is better. Edits include writes and index maintenance. Initial construction is excluded.

|Eligibility layout  |Edits per pass|Bytes |Bit planes|Hierarchy|Cached answer|
|--------------------|-------------:|-----:|---------:|--------:|------------:|
|One eligible per 64 |0             |13.562|1.112     |4.513    |**0.194**    |
|One eligible per 64 |262           |20.809|4.273     |6.290    |**0.730**    |
|One eligible per 64 |2,621         |20.304|25.864    |28.985   |**8.805**    |
|First 4,096 eligible|0             |16.455|1.111     |**0.100**|0.194        |
|First 4,096 eligible|262           |17.873|2.900     |2.421    |**0.705**    |
|First 4,096 eligible|2,621         |16.475|17.888    |20.173   |**5.750**    |
|Random half eligible|0             |12.317|1.111     |3.475    |**0.194**    |
|Random half eligible|262           |13.040|2.778     |6.048    |**0.709**    |
|Random half eligible|2,621         |15.883|17.593    |22.395   |**5.654**    |

What changed the outcome. Both sparse layouts have 4,096 eligible slots. Clustering leaves only 64 of 4,096 groups occupied. Spreading them evenly leaves every group occupied. Consequently the hierarchy took about 11 times less time than flat planes in the static clustered case but about four times as long in the static spread case. Measure occupied groups, not just the number of objects.

When caching paid off. The cached answer won eight of nine cases in both runs. With random half eligibility and 2,621 edits, it took 5.65 and 6.68 µs versus 15.88 and 17.75 µs for bytes. A threshold change could force a complete rebuild. A different threshold can reuse the same bit planes with a different Boolean expression.

Memory. Beyond the original 512 KiB of input columns, each strategy logically requires 160 KiB for flat planes, 160.5 KiB for hierarchical planes, or 32 KiB for a cached answer. The test allocates a shared structure with room for all strategies but touches only the relevant indexes during timing.

Reproduction and limits

Use the accompanying RJC-Mask-Test.cpp on a GCC-compatible Linux system.

g++ -std=c++17 -O3 -march=native RJC-Mask-Test.cpp -o mask-test
./mask-test

Output columns are layout (0 spread, 1 clustered, 2 random), edit count, bytes, planes, hierarchy and cached answer. AMD EPYC 9V74, GCC 14.2, one thread, seed 42. Each result is the median of 11 trials after one warm-up, with shuffled strategy order and 100 passes per trial. A second process run preserved all nine winners. Timings fluctuated, so avoid treating individual ratios as universal.

The test checks aggregate counts across each trial and verifies individual plane results and hierarchy summaries before and after hierarchical runs. Random writes can repeat slots. The sparse layouts retain their eligibility pattern while levels change. The random layout resamples eligibility on each write. This is a warm count query. It does not measure gathering IDs, processing entities, fluctuating camera thresholds, thread contention, Java/native transitions or game FPS.

2. Implementation sequence

|Stage|Project and idea                                                                                                                           |Smallest useful prototype                                                                                                                                       |Decision criterion                                                                                          |
|-----|-------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------|
|A    |[BitSliceIndex](https://github.com/lemire/BitSliceIndex) — numeric bit planes                                                              |Generate comparison expressions for all 16 thresholds. Compare bytes, packed nibbles, planes and cached masks. Include a running count for count-only consumers.|Verify all 256 value/threshold pairs. Measure rebuild cost and break-even query reuse.                      |
|A    |[hibit_tree](https://github.com/tower120/hibit_tree) and [hi_sparse_bitset](https://github.com/tower120/hi_sparse_bitset) — group summaries|Add a summary over the cached result itself. Test first insertion, last removal, scattered IDs and moving clusters.                                             |Keep summaries only when avoided scans repay updates and traversal.                                         |
|B    |[RuFuS](https://github.com/blackwer/RuFuS) — function specialization                                                                       |Generate ahead-of-time Rust variants for hot fixed thresholds and width 16. Bind at batch creation or initialization. Keep one generic implementation.          |Inspect assembly and compare code size, startup and full pass time. Avoid an extra dispatch per object.     |
|B    |[prefetch](https://github.com/Aiden2207/prefetch) — retrieving data early                                                                  |Gather positions from surviving IDs. Compare linear, page-ordered and irregular access with prefetch distances 0, 4, 8 and 16.                                  |Retain explicit prefetch only if it beats simple ordering across representative CPUs.                       |
|C    |[bitmask_renderer](https://github.com/Zephiyl/bitmask_renderer) — empty-space skipping                                                     |Build independent collision and occlusion masks for 16³ sections. Test rays through caves, solid terrain and partial blocks.                                    |Match reference hits after edits. Count skipped cells and include mask rebuild time.                        |
|C    |[cuStreamComp](https://github.com/knotman90/cuStreamComp) — survivor compaction                                                            |Compare fixed ray slots with compacting survivors between expensive stages. Preserve original ray IDs.                                                          |Measure compaction and scatter costs together with traversal. Start on CPU before a GPU port.               |
|C    |[VoxelRT](https://github.com/dubiousconst282/VoxelRT) — divergent ray paths                                                                |Compare original order with batches grouped by spatial origin and direction. Test coherent camera rays and scattered interaction rays separately.               |Include sorting and result restoration. Verify the same nearest hit, face and distance.                     |
|D    |[ray-vox](https://github.com/log2bits/ray-vox) — persistent render data                                                                    |Cache a prepared section mesh with version, resource, mod, neighbor and lighting dependencies. Rebuild on mismatch.                                             |Compare cold build, warm load, one-block edit and resource reload including disk, validation and GPU upload.|

3. Compiler and engine responsibilities

RJC should prove field ranges, purity, ordering and ownership before transforming a predicate. Keep Java short-circuit semantics, exceptions, volatile effects and observable calls. Reject a requested strict guarantee if it cannot be proved. Use build profiles to choose candidates and limit generated variants.

The client should own domain facts such as which shapes occlude, when a section becomes dirty, and which camera changes invalidate results. A missing or stale summary must never hide a real collision. Recompute final state on writes. XOR is useful for finding changed bits, but duplicate events can break blind toggling.

Concurrency starts with one writer per page and a consistent snapshot for readers. Update summaries when a word crosses between empty and nonempty. Verify slot reuse, partial words and mod callbacks before parallelizing. Never reorder observable game actions merely to improve locality.

4. Next developer review

1. Pick one real repeated query and record how often the threshold, eligibility, and values change. Record the fraction of occupied words and the number of downstream consumers.
2. Extend the supplied test to return IDs and perform a real component update. Compare ordinary guarded execution, a cached answer, hierarchical cached answers and bit planes under identical edits.
3. Run the winning designs on a warmed JVM and through RJC. Include index creation, native handoff, updates, downstream work and memory. Report median and p95 frame time alongside correctness differences.
4. Advance to ray traversal only after the CPU experiment explains when each representation pays off. Treat persistent rendering caches as a separate startup experiment.

First decision to settle: does the consumer need a count, a set of IDs, or a reusable result for several systems? That answer determines which baseline is fair.

## Plan 2: avoiding expensive work in conditional execution

RJC — Avoiding expensive work in conditional execution

Developer discussion draft · December 26, 2026

First experiment to build: compare ordinary early exits with staged bitmask filtering on the same batch of voxel rays. Count how many expensive operations each version actually executes. A final mask can select a result cheaply, but it cannot recover time already spent computing it.

Where should the decision happen?

|Placement               |How it works                                               |When to try it                                               |Main cost                                             |
|------------------------|-----------------------------------------------------------|-------------------------------------------------------------|------------------------------------------------------|
|Before work             |Combine eligibility flags, then visit only selected objects|Many objects skip costly work                                |Building masks and gathering scattered data           |
|Between stages          |Remove completed or rejected items after each stage        |Ray traversal, visibility, collision                         |Tracking survivors and partially occupied SIMD vectors|
|After work              |Compute a candidate and select it or the old value         |Both values already exist, or the candidate is cheap and safe|Every candidate is computed                           |
|After independent checks|OR failure bits and inspect the result once                |Most checks pass, or diagnostics need every failure          |Loses short-circuit savings                           |
|At batch entry          |Prove shared conditions once and call a specialized loop   |Stable lengths, known layouts, uniform states                |Extra code and proof invalidation                     |

For 10,000 objects with 2,000 eligible, both an ordinary guarded loop and a correct prefilter call the heavy operation 2,000 times. An unconditional calculation followed by selection calls it 10,000 times. The prefilter must beat an already competent baseline.

Three ways to use bits

1. Select work before it runs

Each bit names the same slot in every column. Clear unused bits in the last word.

long active = alive & visible & loaded & enabled & validSlots;
while (active != 0L) {
    int lane = Long.numberOfTrailingZeros(active);
    expensiveCalculation(base + lane);
    active &= active - 1; // Clear the lowest set bit.
}

Skip empty words. For a full word, try a contiguous loop over all 64 slots. For mixed words, compare the loop above against ordinary vectorized conditions. If visibility itself requires a raycast, charge its computation to the pipeline. A cached visibility mask is only useful while valid.

2. Select an already computed result

int mask = -enabled01; // Requires exactly 0 or 1.
int selected = oldValue ^ ((oldValue ^ candidate) & mask);

Zero keeps the old value. All ones select the candidate. Compare with a plain Java conditional because the backend may already generate equivalent instructions. This expression does not suppress exceptions, writes or allocation during candidate evaluation. Even storing the old value can be observable for shared or volatile memory.

3. Collect failure information

Assign one bit per reason when all checks must run. For example, use 1 for invalid position, 2 for collision and 4 for insufficient light. OR the results. Zero means success, and 5 identifies two failures. Keep this separate from a mask where each bit represents an object. If one cheap failure makes a raycast unnecessary, exit before tracing.

Proposed ray traversal experiment

1. Group up to 64 rays and initialize the valid-lane mask. Each ray owns its origin, direction, distance limit, traversal position and result.
2. Reject rays that provably miss the target bounds. Use conservative bounds so a possible hit survives.
3. Traverse voxel cells or skip a region known to be empty. Test precise shapes only for remaining candidates. A partially filled block needs a shape test.
4. Record the nearest valid hit before clearing its lane. Clear misses when traversal leaves the allowed interval. An empty cell alone does not finish a ray.
5. Update with active &= ~finished. Repeat until zero. Compare compacting survivors with keeping their original slots. Preserve the input-to-output mapping.

Use AND-NOT for removal. XOR would reactivate an already inactive lane if given a repeated completion event. A 64-bit mask tracks 64 rays but does not imply 64 simultaneous intersection calculations.

For camera visibility, test whole chunk sections against the frustum first. A section entirely inside can skip per-object frustum tests for objects contained within it. Occlusion and line of sight still need independent evidence.

What RJC could generate

• Prove the answer early. Use ranges, monotonic bounds and shared calculations. Stop a nonnegative sum once it exceeds a threshold only if overflow and skipped effects cannot change the answer. Preserve Java rounding when simplifying distance checks.
• Specialize once. For width 16, generate a fixed-width loop and handle edges separately where useful. Keep a general path for other widths. Limit variants to avoid excessive code size.
• Normalize cheap operands. In private integer arrays, frozen movement can contribute zero and a disabled multiplier can contribute one. Maintain the original value separately if needed. XOR toggling between zero and a value requires an unchanged source and exactly one event per transition.
• Invalidate locally. Use (oldFlags ^ newFlags) & dependencies to detect relevant flag changes. Track numeric inputs, camera changes, world edits and slot reuse separately. Equal flags alone cannot validate a cached ray hit.
• Choose storage by workload. Compare packed columns, per-page masks and sparse active IDs. Swap-and-pop changes order. Packed writes share a word, so assign one writer per word or synchronize updates. Include maintenance costs.
• Preserve observable behavior. Require proof before reordering calls or removing guards. Respect short-circuit evaluation, exceptions, mod callbacks, floating-point edge cases and concurrent mutations. If proof fails, retain Java behavior. For an explicit strict guarantee, report the failed proof.

Evidence from earlier exploratory tests

Reported C++ timings from the discussion, in microseconds per pass. These are separate synthetic workloads on an AMD EPYC 9V74 with GCC optimization enabled. They do not predict Minecraft frame rates.

|Workload                                    |Baseline|Alternative                             |Interpretation                                             |
|--------------------------------------------|-------:|---------------------------------------:|-----------------------------------------------------------|
|65,536 neighbor updates, runtime width 16   |44.84   |11.64 specialized                       |A single width guard enabled further compiler optimizations|
|Same size, width already known              |13.55   |12.86 separated edges                   |Little consistent benefit once the compiler knew the width |
|262,144 block pairs, count exposed faces    |11.69   |0.57 prepacked, 142.09 including packing|Rebuilding masks erased the gain                           |
|65,536 integer movement updates, no toggles |5.46    |4.67 cached velocity                    |Modest benefit for stable inputs                           |
|Same movement test, 10% toggled             |8.99    |17.32 cached velocity                   |Maintenance cost outweighed savings                        |
|1,048,576 light values, saturating decrement|25.30   |11.66 packed                            |Bulk arithmetic benefited from compact storage             |
|Same light array, 1% random writes          |6.54    |18.96 packed                            |Individual packed updates were expensive                   |

The ray pipeline, final XOR selection for expensive candidates and accumulated failure flags remain unbenchmarked. The earlier XOR movement test measured state toggling, a different operation.

Benchmark and decision criteria

• Compare ordinary early exit, unconditional final selection where legal, accumulated failures, initial filtering, staged masks and specialized batches. Use identical inputs and result requirements.
• Vary eligible fraction, early rejection rate, clustered versus scattered survivors, ray length, scene density and state churn. Include all-pass, all-fail and partial final words.
• Report total time including mask construction, updates, synchronization and compaction. Also record expensive calls, cells visited, exact intersections, memory use and median and p95 frame time.
• Verify per-ray hit identity, distance, face and miss status against the reference. Cover axis-aligned rays, boundary starts, corner ties, rays starting inside blocks and edits between frames.
• Test single-threaded first, then independent pages with explicit ownership. Inspect generated instructions. Repeat on the RJC native backend and warmed JVM before adopting a compiler rule.

Decision for the developer: start with a hand-written reference kernel and a staged variant. Promote a transformation into RJC only when its preconditions are provable and the complete workload improves. Keep a simple loop when the cost of maintaining eligibility exceeds the work saved.

Relevant implementations and reading

• OpenJDK HotSpot loop optimizations — moving checks to loop entry.
• LLVM loop unswitching — specializing loops and limiting code growth.
• Linux static keys — shifting costs to rare configuration changes.
• Binary Greedy Meshing — reusing voxel occupancy masks for face culling.
• Premultiplied alpha — storing a value already prepared for a repeated operation.

## Plan 3: optimization research guide

RJC optimization research guide

Start with the information the answer requires

The Anti-Xray example gives us a useful first experiment. If the only question is “should this block be hidden?”, one bit per block can hold the answer. If the next operation asks which blocks changed, XOR two snapshots and visit only the set bits. The same representation saves memory and removes most of the work when changes are rare.

This guide separates published techniques from proposed RJC features. The Anti-Xray implementation is reconstructed from memory because its source was unavailable. All size estimates below describe payloads. No RJC speedups have been measured for this proposal.

1. Reconstruct the packed chunk

A 16 × 16 layer has 256 positions. A 16 × 16 × 16 section has 4,096. A full vertical chunk may contain many sections. One byte can describe eight independent flags, or a summary of a larger region. A single packed object can contain many bytes.

|Bits per position|Bytes per section|MiB per 10,000 sections|Values per 64-bit word without crossing|
|----------------:|----------------:|----------------------:|--------------------------------------:|
|1                |512              |4.88                   |64                                     |
|2                |1,024            |9.77                   |32                                     |
|3                |1,536            |14.65                  |21                                     |
|4                |2,048            |19.53                  |16                                     |
|5                |2,560            |24.41                  |12                                     |
|8                |4,096            |39.06                  |8                                      |
|16               |8,192            |78.13                  |4                                      |
|32               |16,384           |156.25                 |2                                      |
|64               |32,768           |312.50                 |1                                      |

Sizes assume continuous packing. For three bits, a layout that keeps values within words needs 196 words or 1,568 bytes. That extra 32 bytes may simplify random reads. Include headers, padding, palettes and indexes when measuring actual memory.

Java reference layout

Use X as the fastest changing coordinate, followed by Z and Y. All three local coordinates must be in 0–15. Validate at the boundary or prove the range before entering this code.

```
final class HiddenSection {
    private final long[] hidden = new long[64];

    static int index(int x, int y, int z) {
        return (y << 8) | (z << 4) | x;
    }

    boolean get(int i) {
        return (hidden[i >>> 6] & (1L << (i & 63))) != 0;
    }

    void set(int i, boolean value) {
        int word = i >>> 6;
        long bit = 1L << (i & 63);
        if (value) hidden[word] |= bit;
        else hidden[word] &= ~bit;
    }
}
```

Decode with x = i & 15, z = (i >>> 4) & 15 and y = i >>> 8. For signed world X, x >> 4 gives the floor-divided section coordinate and x & 15 the local coordinate. At −1 the result is section −1, local 15. Java integer division by 16 would truncate toward zero.

A layer needs four longs. A section needs 64. To find changed positions in one word, use the following loop.

long changed = previous[word] ^ current[word];
while (changed != 0) {
    int i = (word << 6) + Long.numberOfTrailingZeros(changed);
    processChange(i);
    changed &= changed - 1;
}

Only skip work if the bit captures every relevant dependency. A material change can require a new mesh even when opacity stays unchanged. For Anti-Xray, account for player-specific visibility and neighboring block edits before reusing a shared mask.

2. Choose storage from the data

|Observed property           |Candidate layout               |Cost to watch                   |
|----------------------------|-------------------------------|--------------------------------|
|One repeated value          |Store a single default         |First edit may need allocation  |
|Few differences             |Default plus indexed exceptions|Lookup overhead and growth      |
|Few distinct values         |Local palette plus packed IDs  |Palette search and repacking    |
|Nearby integers             |Base plus unsigned offsets     |New extremes may force a rebuild|
|Known bounded values        |Fixed-width fields             |Extraction and masked writes    |
|Frequent batch predicates   |Separate bit planes            |Maintaining derived flags       |
|Frequent unpredictable edits|Direct primitive arrays        |Higher memory traffic           |

For an inclusive integer range, store the minimum once and use the bit length of maximum minus minimum for each offset. Compute the difference in a wider type. A uniform range needs zero per-item bits.

• Four block types need two-bit local IDs, or 1 KiB per section plus the palette. With 8, 16, 32 or 256 types, the tightly packed IDs occupy 1.5, 2, 2.5 or 4 KiB.
• For 4,096 integers spanning at most 16 consecutive values, four-bit offsets and a 32-bit base take 2,052 bytes versus 16,384. Reconstruction is exact.
• A possible block record uses four bits each for light and sunlight, one each for solid, transparent and exposed, and five for state. The total is 16 bits. If a pass reads only exposure, a separate bit plane may be faster.

Prefer a fixed layout when bounds are known at build time. For variable data, test adaptive storage at section creation or rebuild. Promote when capacity is exhausted. Delay shrinking until savings justify conversion so repeated edits near a threshold do not trigger constant repacking. Dispatch once per batch where possible.

Protect concurrent writes

Two threads modifying different bits in one word can lose updates. Give each task exclusive words, combine local masks in a defined order, or use atomic operations. Publish rebuilt palettes and their IDs together. Include generation numbers when entity slots can be reused. Keep Java-visible objects synchronized with native storage at defined ownership boundaries.

3. Work directly on packed data

A 64-byte cache line holds 16 integers or 512 flags. For 10,000 entities, one boolean plane needs 1,250 bytes tightly packed or 1,256 bytes in 157 longs. Clear unused tail bits after complementing masks.

long renderCandidates = alive[w] & visible[w] & changed[w] & ~sleeping[w];

Use visibility only for work that genuinely depends on visibility. Offscreen simulation may still be required. Measure mask maintenance together with iteration. Wider SIMD can operate on multiple words, but vector width alone cannot predict throughput.

• Binary Greedy Meshing builds opacity masks, culls 64 potential faces at once and checks material compatibility before merging. For adjacent aligned rows, exposed faces are solid & ~neighbor. For shifted rows, supply boundary bits from neighboring rows or sections. A blind shift can create seams.
• 0 FPS voxel lighting uses SWAR, or SIMD within a register, for packed comparisons, maxima and saturating decrements. Eight four-bit values fit in 32 bits. Guard bits and masks isolate carries and borrows. Ordinary subtraction across the entire word can corrupt adjacent values.
• Bitboards store sets of positions. Bit slicing groups corresponding bits across values. De Bruijn multiplication can locate an isolated set bit using a small table. Benchmark against built-in trailing-zero operations first. Morton encoding interleaves coordinate bits to preserve spatial locality. Compare it with linear indexing for the actual traversal order.

4. Skip work using guarantees

|Technique       |Published example                                                                                                        |RJC experiment                                                             |
|----------------|-------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------|
|Range analysis  |[Godot Voxel Tools](https://voxel-tools.readthedocs.io/en/latest/performance/) reduces the local operation graph         |Bound density over a region and evaluate only ambiguous regions            |
|Inherited checks|[Cesium plane masking](https://cesium.com/blog/2015/08/04/fast-hierarchical-culling) passes unresolved planes to children|Remove checks implied by a containing parent bound                         |
|Group rejection |[meshoptimizer](https://github.com/zeux/meshoptimizer) uses meshlet bounds and normal cones                              |Group cube faces by six directions and reject guaranteed back-facing groups|
|Loop fusion     |[FastNoise2](https://github.com/Auburn/FastNoise2) combines noise stages in SIMD registers                               |Fuse independent per-element stages and avoid temporary arrays             |
|Faster rebuilds |[Sector’s Edge](https://vercidium.com/blog/voxel-world-optimisations/) uses runs of blocks                               |Compare simple initial meshes with background greedy refinement            |

If solid means density above zero, a conservative interval of [5, 90] proves solid and [−80, −2] proves empty. An interval of [−10, 15] requires subdivision or individual evaluation. Occupancy alone does not determine material, lighting or exact surface shape.

The Sector’s Edge follow-up reports 0.89 ms falling to 0.48 ms per chunk, about 46% less elapsed time across several changes. Test per-column height limits, contiguous iteration and precomputed offsets separately. For background refinement, discard stale results after edits and keep the last valid mesh until replacement. Include distant simplified meshes in the comparison.

For RJC, carry range, non-null, bounds and ownership facts through calls. An integer in 0–15 multiplied by one in 1–5 stays in 0–75. A subsequent branch above 100 is unreachable. Invalidate facts after unknown writes or callbacks. Preserve exceptions, dependencies, aliasing and observable ordering when fusing loops. A prediction can choose which check runs first. Only a proof or a validated condition can remove it.

5. Replace expensive mathematics

The famous magic constant

The remembered trick matches Quake III Arena’s Q_rsqrt. The Mario 64 attribution remains unconfirmed. The following Java version illustrates the idea for positive normal floats.

static float estimateInverseSqrt(float x) {
    int bits = Float.floatToRawIntBits(x);
    float y = Float.intBitsToFloat(0x5F3759DF - (bits >>> 1));
    return y * (1.5f - 0.5f * x * y * y);
}

The floating-point bit pattern roughly tracks a scaled base-two logarithm. In log space, taking the reciprocal square root multiplies by −½. The shift halves the integer representation, subtraction reverses its direction, and the constant compensates for the encoding bias and approximation error. One Newton step improves the estimate. Compare with ordinary square root and division and hardware reciprocal-square-root estimates at equal accuracy. Define behavior separately for zero, negatives, subnormals, infinities and NaNs.

Other candidates

• libdivide prepares a multiplier and shifts for a divisor reused across many inputs. Count preparation time. Preserve Java division by zero and signed overflow semantics, including MIN_VALUE divided by −1.
• Daniel Lemire’s direct remainder technique targets cases where only the remainder matters. Verify width and signedness before applying it.
• Minimax sine and cosine and approximate exponential illustrate bounded-domain approximation. Include range reduction and rounding in the error budget. Keep approximations opt-in for effects such as fog and distant animation.
• Fixed-point arithmetic can encode a known resolution. Check intermediate overflow and rounding. Compare branchless selection with predictable branches, especially when one side is expensive.
• A six-neighbor occupancy rule has 64 binary configurations. Two independent four-bit inputs give 256 combinations. Generate a lookup table for a pure expensive function only when the key captures every dependency. At one byte per result, 12, 16, 20 and 24 input bits require 4 KiB, 64 KiB, 1 MiB and 16 MiB respectively. Measure the cost of forming the key and loading the result.

Use an estimate to make an exact decision

For the predicate exact(x) > 100, suppose the estimate has a proven absolute error no greater than 5 over all accepted inputs.

double e = estimate(x);
if (e > 105) return true;
if (e <= 95) return false;
return exact(x) > 100;

At 105 the exact answer could equal 100, so the upper check must be strict. At 95 the answer cannot exceed 100. Handle unsupported inputs before estimating. Preserve observable side effects and exceptions. For general thresholds, round bounds conservatively.

If estimation costs 5% of the original and 2% of cases fall back at average cost, the idealized cost is 7%, or about 14.3× faster for this predicate. This model excludes overhead and is not a benchmark. Measure fallback frequency and cost on real inputs clustered around the threshold.

6. Proposed RJC compiler support

All annotations below are design sketches. Prefer inference, then verified declarations. Keep exact semantics and fixed native code as defaults. An explicit adaptive container can change its storage without changing whether the method executes natively.

|Proposed annotations                                              |Intended use                                          |
|------------------------------------------------------------------|------------------------------------------------------|
|`@Range`, `@Normalized`, `@Finite`, `@NonZero`, `@Monotonic`      |Establish numerical facts with explicit scope         |
|`@Bits`, `@Packed`, `@BitPlane`, `@Lossless`                      |Select widths and layouts with exact reconstruction   |
|`@Palette`, `@Relative`, `@Uniform`, `@Sparse`, `@AdaptiveStorage`|Select container representations                      |
|`@ConstantDuring`, `@Pure`, `@Deterministic`, `@Precompute`       |Hoist repeated work or generate tables                |
|`@Independent`, `@NoAlias`, `@Reads`, `@Writes`                   |Prove safe batching, fusion and task scheduling       |
|`@BoundedIterations`, `@NoAllocation`, `@NoRecursion`             |Enforce execution constraints                         |
|`@Approximate`, `@MaxRelativeError`                               |Specify permitted error, domain and handling near zero|

A strict build should reject unproven mandatory guarantees with a diagnostic identifying the invalidating operation. Never silently truncate an out-of-range write. Avoid changing externally observable Java layouts, identity or mutable aliases without a compatible adapter.

Offline search for new constants

Start with small pure kernels. Generate candidate shifts, masks, multiplication constants, polynomial coefficients and refinement steps. Compare against optimized JVM and native baselines. Exhaustively verify small finite domains. For larger domains use sound bounds or proofs where a guarantee is required. Sampling can reject bad candidates but cannot certify a universal error bound. Record the target CPU, compiler flags, valid domain and verification result alongside generated code. Keep search costs out of gameplay.

7. Benchmark plan

|Order|Experiment                                               |What would justify adoption                                     |
|----:|---------------------------------------------------------|----------------------------------------------------------------|
|1    |Byte flags versus packed words versus XOR change scans   |Lower combined update and scan time at realistic edit rates     |
|2    |Direct IDs versus palette, relative and sparse storage   |Lower resident bytes without unacceptable rebuild spikes        |
|3    |Scalar lighting versus packed SWAR and SIMD              |Identical channels and faster propagation including mask upkeep |
|4    |Region bounds, inherited planes and directional rejection|Fewer evaluations with zero incorrectly rejected objects        |
|5    |Separate versus fused passes                             |Lower memory traffic and elapsed time including native transfers|
|6    |Division, remainder, tables and approximate predicates   |Improvement after preparation, lookup and fallback costs        |
|7    |Run meshes versus greedy and background refinement       |Better frame-time tails while respecting GPU and memory budgets |

Use empty, uniform, cave-like, checkerboard and random sections. Include burst edits, section borders, negative coordinates, moving cameras and several writers. Sweep change density through 0%, 1%, 10%, 50% and 100%. Test sequential and random access both inside and beyond cache.

For correctness, round-trip all 4,096 coordinates, compare every output with a simple reference, stress word boundaries and palette growth, and check masks after slot reuse. Compare mesh face coverage and materials even when triangle counts differ. Test numerical boundaries and exceptional values separately.

For timing, warm up the JVM, use optimized native builds, repeat independent runs and consume results. Record CPU, flags, data seed, memory, bytes allocated, median and p95/p99 latency, fallback counts and time spent maintaining metadata. Use hardware counters where available. Separate isolated kernel time from whole-frame time. Report regressions alongside wins.

First prototype: build the three Anti-Xray flag variants from experiment 1 around the same edit trace. Compare scanning for all hidden positions with finding only changed positions as separate tasks. This distinguishes the benefit of compact storage from the benefit of asking a narrower question.

## Plan 4: packed storage, measurements and compiler plan

RJC packed storage | Measurements and compiler plan

First implementation: generate a 16-bit local coordinate for lists and a Y-contiguous bit plane for dense column queries. Keep five-per-long packing optional. It saved about 20% of the short array payload but took 40% longer per random lookup. Separate planes and a single slab were close enough that allocation strategy should remain a separate choice.

Results

Lower is better. The last column compares each method with the first method in its group. For filters, separate planes also beat the arithmetic byte baseline by roughly 134× in this count-only workload. Confirm this unusually large ratio with independent JVM benchmarks and generated assembly before extrapolating.

|Test            |Unit      |Median ns|Process median range, ns|Relative throughput|
|----------------|----------|--------:|-----------------------:|------------------:|
|filterByte      |position  |0.81057  |0.78334–0.82376         |1.00×              |
|filterBranchless|position  |0.72160  |0.69588–0.73302         |1.12×              |
|filterPlanes    |position  |0.00538  |0.00536–0.00540         |150.66×            |
|filterSlab      |position  |0.00518  |0.00502–0.00538         |156.48×            |
|topByte         |column    |8.56024  |8.31428–8.86801         |1.00×              |
|topBits         |column    |0.56265  |0.55581–0.59856         |15.21×             |
|readByte        |read      |1.10408  |1.10184–1.10544         |1.00×              |
|readBits        |read      |0.68064  |0.67987–0.68360         |1.62×              |
|flipByte        |flip      |0.73554  |0.71917–0.77914         |1.00×              |
|flipBits        |flip      |0.64110  |0.63585–0.64191         |1.15×              |
|xyzInt          |XYZ lookup|11.21486 |10.16046–11.88175       |1.00×              |
|xyzShort        |XYZ lookup|5.94667  |5.75912–6.06992         |1.89×              |
|xyzFive         |XYZ lookup|8.32076  |7.85574–8.59186         |1.35×              |

What the measurements cover

These are hand-written Java versions of code that RJC could generate. No compiler changes, Minecraft runtime, real chunk snapshots, native calls or plugin timings are included. The tests isolate storage and access. They cannot establish an FPS improvement or remove an upstream snapshot cost.

The machine reported AMD EPYC 9V74 and OpenJDK 21.0.13.1. Run the following three times from the directory containing the source.

java -Xbatch -Xms256m -Xmx256m PackedTrial.java

The program prints test name, round and nanoseconds per unit. PackedTrial.csv adds a process number. Each fresh JVM uses seed 42, ten warmup rounds and eleven measured rounds in shuffled order. Each timing batches 16 passes, except the byte column scan uses four. Tables use the median of 33 samples per method. Process ranges show the smallest and largest of three process medians. This is an exploratory harness on a shared host. Repeat with JMH and production traces before setting defaults.

• Filters count matches over 1,048,576 positions with five independent random flags per byte. Four flags participate in the predicate. The byte variants compare the low nibble with 9 or count zeros after XOR with 9 using arithmetic. The packed variants combine four words and count set bits across 64 positions. Per-position cost amortizes bulk work. It does not measure fetching an individual block or emitting a list of matches.
• Columns find the highest set Y in 65,536 columns of height 16. The byte scan searches downward. The packed version extracts four columns per long and counts leading zeros. Empty columns return −1.
• Random access uses the same 131,072 precomputed indices, including repeats. Flips are single-threaded read-modify-write operations. The byte baseline holds five properties together. The bit variant touches only one 128 KiB plane, so cache footprint differs.
• XYZ uses 1,048,576 random local positions with one shared origin (29,999,984, −64, −24,000,000). Each random lookup reconstructs three world coordinates into a weighted checksum. This represents many records sharing one base. Real multi-section queries may require an additional base lookup.

Payload accounting

|Representation                      |Bytes for 4,096 entries|Useful when                                              |
|------------------------------------|----------------------:|---------------------------------------------------------|
|Three world-coordinate ints         |49,152                 |Arbitrary positions without shared locality              |
|One local short                     |8,192                  |Random access to a sparse list inside a known section    |
|Five 12-bit positions per long      |6,560                  |Compact lists with simple independent word loads         |
|Continuous 12-bit stream            |6,144                  |Smallest of these lists, with some entries crossing words|
|Dense implicit XYZ                  |0 coordinate bytes     |Each slot corresponds to a fixed location                |
|Five flags in one byte per slot     |4,096                  |Read several properties for one object                   |
|Five separate bit planes or one slab|2,560                  |Count or combine conditions over many slots              |

Add 12 bytes for a shared three-int base when needed, plus headers, alignment, references and indexing structures. Five positions per long leave four unused bits per full word. The continuous stream is a size calculation only. Implicit coordinates require a known dense order and cannot encode an arbitrary list with duplicates.

How the Anti-Xray layout fits

The screenshots show a sparse index. ChunkKey combines signed chunk X and Z in one long. Inside a chunk, local X occupies bits 13–16, local Z bits 9–12 and Y relative to world minimum bits 0–8. HiddenChunk allocates a section array and individual primitive-key maps on demand. Section and cell masks summarize which containers exist. BlockData remains separate. This differs from a dense flag array.

For a 384-high chunk with assumed 4 × 4 horizontal cells per section, each cell contains 4 × 4 × 16 positions. Section and cell already identify the high coordinate bits. The remaining local key fits in eight bits.

int section = yOffset >>> 4;
int cell = (x >>> 2) * 4 + (z >>> 2);
int key = ((x & 3) << 6) | ((z & 3) << 4) | (yOffset & 15);

The trial verifies uniqueness across all 98,304 positions with this assumed geometry. It also checks all 4,096 dense section indices, all 65,536 column patterns, packed position round trips, flag matches, checksums and flip results. It does not benchmark the plugin maps. A Java byte key needs unsigned conversion when indexing. Reject invalid coordinates before masking, since masking can silently alias another position.

For sparse cells compare the original int map, a byte-key map and four occupancy words plus a compact value array. In the last layout, check membership first, then count set bits before the requested slot to obtain the value index. Insertion can shift the remaining values. Measure actual retained memory and update costs before selecting it. Clear parent masks when the last entry disappears if they promise nonempty contents.

Compiler roadmap

1. Declare the shape and prove the bounds

Proposed Java syntax, subject to the RJC frontend design.

@Spatial(dimensions = {16, 16, 16}, fastestAxis = Axis.Y)
@ImplicitCoordinates
@SharedStorage
class SectionBlock {
    @BitPlane boolean solid;
    @BitPlane boolean liquid;
    @BitPlane boolean transparent;
    @BitPlane boolean modified;
    @BitPlane boolean emittingLight;
    @Bits(4) int light;
}

The example adds a light level beyond the five measured flags. Let one spatial annotation select defaults when field types suffice. Require explicit bounds for narrower integers. Keep the layout fixed at build time. In strict mode, report unproven bounds, escaped mutable references or incompatible identity requirements at the source location. Use checked adapters at public boundaries. Preserve Java overflow, signed coordinates and exception behavior. Fix base ownership for the lifetime of each batch.

2. Generate indexing and field access

• Dense Y-first order uses i = (x << 8) | (z << 4) | y. A column starts at bit 16 * ((x << 4) | z). Generate a word index and bit offset. Mask shift counts explicitly when lowering Java to Rust.
• Generate one array per plane or a slab with constant offsets. Keep fields read together as bytes when appropriate. Derive world coordinates only when requested.
• For arbitrary lists in one section, emit a short array first. Offer five-per-long via word index i / 5 and shift 12 * (i % 5). Cross-section movement must rebase or relocate records. Validate the last partial word.
• Give writers disjoint words, merge local changes, or use atomic updates. Two tasks can race even when their logical blocks differ. Publish payloads and masks consistently.

3. Recognize whole operations

Lower pure counts to bitwise filters and population counts. Lower highest-Y searches to leading-zero counts with an empty sentinel. For enumerating matches, repeatedly extract and clear the lowest set bit. XOR snapshots only when all relevant dependencies are represented. Keep a scalar reference implementation for differential tests. Verify emitted native code and include Java/native transfer costs.

4. Test in the client and plugin

1. Profile snapshot acquisition, conversion, filtering, dispatch and allocation separately. Record p50, p95 and p99 and retained bytes. The reported snapshot bottleneck remains unverified here. If acquisition dominates, investigate a versioned cache with deltas, neighbor invalidation and a full refresh after missed events.
2. Repeat at 0%, 1%, 10%, 50% and 100% occupancy, including clustered terrain, negative coordinates, section edges and random movement. Test hot and cold caches, growing sparse maps, concurrent writes and multiple base coordinates.
3. Compare hand-written Java, generated JVM code and generated Rust with identical traces. Include packing and unpacking, dirty-mask maintenance, snapshot copying and real output consumption. Test every target CPU family.
4. Enable a default only after exact differential checks and a repeatable end-to-end improvement within the memory budget. Keep density-dependent palette or sparse conversions opt-in at rebuild boundaries. Avoid a per-access runtime selector.

## Plan 5: bit-parallel optimization for RJC and Minecraft

Bit-parallel optimization for RJC and Minecraft

Research notes and proposed experiments · December 2026

Start with a maintained occupancy mask for one 16 × 16 × 16 section. A single 512-byte mask can answer which blocks are opaque, which rows are empty and which full cubes border air. Measure how often those answers get reused before the next edit. That determines whether keeping the mask pays for itself.

The timings below come from project authors. No RJC or Minecraft benchmarks were run for this document. The annotations and compiler behavior are proposals.

1. When bits help

A CPU already adds binary numbers in hardware. For one integer addition, keep a + b. A loop that uses XOR for the sum and shifts the carry repeatedly adds dependencies. The same XOR and AND become useful when each bit belongs to a different calculation.

|Workload                               |Representation to try                                             |Main cost to measure            |
|---------------------------------------|------------------------------------------------------------------|--------------------------------|
|One ordinary number                    |Native integer arithmetic                                         |Dependencies between operations |
|Many independent numeric values        |Contiguous arrays and SIMD                                        |Memory bandwidth and conversion |
|Many yes/no decisions                  |One bit per item in a mask                                        |Keeping masks current           |
|Small bounded values                   |Packed fields in a word, also called SWAR or broadword programming|Preventing carry between fields |
|Repeated comparisons across many values|Bit slicing, one mask per bit position                            |Updating several masks per write|
|Mostly empty regions                   |Hierarchical bitmaps with one summary bit per nonempty word       |Maintaining the summaries       |
|Sequential storage or transfer         |Block compression with bit packing                                |Encode, decode and random access|

A 64-bit word holds 64 flags or 16 four-bit fields. A 256-bit vector holds 256 flags or 64 four-bit fields. Those are capacities. Actual instruction counts depend on the operation, CPU and available vector instructions.

2. Projects worth reading

Binary greedy meshing in C++ and Rust

The C++ implementation builds opaque occupancy masks, culls 64 potential faces together and merges compatible faces into larger quads. The Rust implementation adds transparent block support and exposes a path that accepts precomputed masks.

|Author-reported case                       |Approximate time per chunk|
|-------------------------------------------|-------------------------:|
|Rust author’s comparison with block-mesh-rs|3,000 µs                  |
|Rust mesh                                  |700 µs                    |
|Rust fast_mesh with masks supplied         |100 µs                    |
|C++ screenshot scene, single thread        |74 µs                     |

The Rust benchmark used a Ryzen 5 5500 and 62³ interior voxels padded to 64³. The C++ example used a Ryzen 3800X. Geometry changes the result. The roughly 7× gap between the two Rust paths excludes the ongoing cost of maintaining masks on the fast path. The roughly 30× comparison uses a different baseline. Neither ratio predicts frame rate.

Packed voxel lighting

0 FPS — Voxel Lighting shows how to compare packed four-bit channels, select their component-wise maximum and decrement each channel with a floor of zero. The article packs lighting coefficients for a voxel. RJC could also test packing the same channel across adjacent voxels.

A plain subtraction can borrow from the next field. For example, decrementing the two nibbles of 0x10 independently with saturation should yield 0x00. Subtracting 0x11 with eight-bit wraparound yields 0xFF. The article isolates alternating fields and uses guard bits to contain the borrow. Compare this approach with SIMD over unpacked bytes, including the cost of converting layouts.

Bit-sliced queries in Java

BitSliceIndex contains experiments with bitmap comparisons, thresholds and top-k queries. For a four-bit unsigned value, store bit 0 of 64 items in one long, bit 1 in another and so on. Here are two exact queries over the same four planes.

long atLeastEight = active & bit3;
long atLeastSix = active & (bit3 | (bit2 & bit1));

Values 6 and 7 have both middle bits set. Values 8 through 15 have the top bit set. The active mask excludes unused slots. This works for the specified unsigned range. A wider value needs additional high planes. Use a genuinely bounded field such as a light level. Converting arbitrary modded health values to four bits would lose information.

Two simulations using wide integers

NetGOL stores 64 × 64 regions in bitsets and uses shifted neighbors and half-adders. lifegen explores computing a generation of Conway’s Game of Life with wide integer operations.

long low = a ^ b;
long high = a & b;

At each position, the count of two Boolean inputs is the low bit plus twice the high bit. Keep both planes aligned so a carry never enters the neighboring cell. Combine more inputs in stages to count neighbors. For Minecraft, start with detecting blocks adjacent to a change. Preserve ordered callbacks, randomness and scheduled ticks when processing the resulting candidates.

Fast integer compression

FastPFOR combines integer compression with vectorized decoding. The project reports at least four billion integers decoded per second on many x64 systems. That measures decode throughput. A client also pays for locating blocks, allocating output and consuming it.

Eight values in the range 0–7 need 24 payload bits instead of 256 bits in eight 32-bit integers. That saves 90.625% before headers and alignment. For an existing packed palette, compare against its actual width. The savings relative to an already packed three-bit stream could be zero.

3. First implementation for Minecraft

Section occupancy and face culling

Use one bit per full opaque cube. Group four 16-block X rows into each Java long. For a section with 4,096 cells, this takes 64 longs. Keep material IDs separately. With bit positions increasing along X, the following computes faces toward positive X for the simple solid-versus-air case.

// eastBoundary has one bit at position 15 of each row.
// Each bit comes from x=0 of the adjacent section.
long rowEnds = 0x8000800080008000L;
long east = ((solid >>> 1) & ~rowEnds) | (eastBoundary & rowEnds);
long facesEast = solid & ~east;

Without the row-end mask, the first block of the next row would hide a face in the preceding row. Test all six directions and invalidate both affected sections after border changes. If a neighbor is unavailable, follow the client’s existing policy and rebuild when it arrives.

For partial shapes, glass, fluids and modded models, route uncertain pairs through the existing visibility rules. Merge faces only when material, orientation, texture mapping, lighting and ambient occlusion remain equivalent. Validate by expanding quads back into covered unit faces and comparing attributes with a reference mesher.

A second-level 64-bit summary can flag which of the 64 occupancy words contain blocks. Update the summary when a word crosses between empty and nonempty. An empty local word can still matter when testing a neighboring solid face.

Filtering 10,000 entities

Four masks of 157 longs each use 5,024 payload bytes. A scalar word loop visits 157 groups. The last group has only 16 valid slots. Keep an active mask that clears deleted slots and padding.

for (int w = 0; w < active.length; w++) {
    long bits = active[w] & visible[w] & alive[w]
              & inRange[w] & ~occluded[w];
    while (bits != 0) {
        int slot = (w << 6) + Long.numberOfTrailingZeros(bits);
        emitCandidate(slot);
        bits &= bits - 1;
    }
}

The loop still emits every survivor. It helps most when many entities fail or multiple passes reuse the same masks. A camera movement can invalidate range and occlusion results even when every entity stands still. Benchmark those updates separately. Preserve the original draw order when required, especially for translucent objects.

4. Compression and ZIP files

Try reversible transformations on the original data before compression. A transformation can expose patterns while leaving the number of bits unchanged.

|Transformation                          |Good candidate                           |Information needed to reverse it |
|----------------------------------------|-----------------------------------------|---------------------------------|
|Store a shared prefix once              |Similar IDs                              |Prefix, width and count          |
|XOR each value with its predecessor     |Slowly changing snapshots                |First value and traversal order  |
|Bitshuffle, grouping equal bit positions|Fixed-width records with stable high bits|Width, count and tail layout     |
|Run-length encoding                     |Long uniform voxel rows                  |Run lengths and values           |
|Frame of reference                      |Coordinates near a common origin         |Base, offset width and exceptions|

For a first experiment, divide data into independently decodable blocks. Compare raw storage, ordinary compression, XOR followed by compression and bitshuffle followed by compression. Include mode tags, offsets and padding when choosing the smallest result. Verify byte-for-byte reconstruction, including incomplete final blocks.

An existing ZIP may contain little exploitable redundancy. Test it separately from its extracted contents. Repacking extracted files may change the archive bytes. If exact ZIP recovery matters, compare the reconstructed archive directly with the original. A custom transform also needs a decoder before ordinary ZIP software can interpret the original data.

5. Proposed RJC compiler support

// Illustrative syntax only
@Packed @Range(min = 0, max = 15) int lightLevel;
@BitSliced @Range(min = 0, max = 15) int priority;
@BitMask boolean visible;

1. Prove the range and access rules. Trace initialization, writes, aliases and external access. Reject unproven strict layouts with a diagnostic identifying the write or call. Never silently truncate.
2. Choose a layout at build time. Prefer masks for flags, planes for repeated threshold scans and ordinary arrays for frequent independent writes. Record the chosen layout and reason in the compiler report.
3. Preserve Java behavior. Batch only pure predicates whose evaluation can move safely. Short-circuiting may guard an exception or a mod callback. Keep the original evaluation order when it matters.
4. Control ownership. Two threads changing distinct bits of one word can lose updates. Partition work by whole words or use synchronized updates. Publish related masks as one consistent snapshot. Check slot generations before consuming deferred work.
5. Cross the Java–Rust boundary in batches. Pass whole sections or groups of words. Include copying, pinning and synchronization in the measurement. Avoid native calls per block.
6. Expose diagnostics. Report bytes per section, mask rebuilds, changed words, survivors, skipped groups and time spent maintaining each derived field.

6. Benchmark plan and decision criteria

|Priority|Experiment      |Compare                                           |Stress cases                                         |
|--------|----------------|--------------------------------------------------|-----------------------------------------------------|
|1       |Face culling    |Scalar, rebuilt masks, maintained masks           |Empty, solid, caves, checkerboard, border edits      |
|2       |Entity filtering|Scalar arrays, SIMD, masks, bit planes            |1%, 50%, 99% survivors and moving camera             |
|3       |Lighting        |Scalar bytes, SIMD bytes, packed fields           |Zero, maximum, mixed lanes, cross-section propagation|
|4       |Sparse traversal|Flat masks and summary masks                      |Sparse and dense sections, repeated edits            |
|5       |Compression     |Existing format, packed blocks, transformed blocks|Real chunk data, random bytes and ZIP archives       |

Find the break-even point. Over the same interval, let B be initial mask construction time, U total update time, S scalar time per query and M masked time per query. Maintaining the mask wins when queries × (S − M) > B + U. If S is no greater than M, reuse alone cannot repay construction.

For example, if building and updating costs 120 µs and each query saves 15 µs, eight queries break even and the ninth produces a net saving. These numbers illustrate the calculation only.

• Verify against a scalar reference first. Exhaust all 256 pairs of four-bit inputs and vary adjacent fields to catch cross-field interference. Test entity counts of 0, 1, 63, 64, 65 and 10,000.
• Use identical recorded workloads for every variant. Warm up the JVM, run multiple fresh processes, consume outputs and record CPU, compiler flags, JVM version and enabled instruction sets.
• Report median and p95 elapsed time, allocations, peak bytes, update cost and end-to-end frame time. Include both stationary scenes and rapid edits.
• Adopt a transformation only after matching reference output and improving the target workload within the client’s memory and frame-time budgets.

First deliverable for the RJC team: a Java reference mesher and a maintained-mask prototype for one section, driven by the same replay of edits and queries. Use the measured break-even point to decide whether the compiler should generalize the layout.
