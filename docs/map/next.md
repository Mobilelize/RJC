# Next: one ordered list across all areas

Written by hand. The rounds I would do next, in order, with the map codes they clear. Change the order when the user names a goal
(port, platforms or speed). Marks: see [INDEX](INDEX.md#marks).

1. [x] T1 `Iterator` comparing functions on every iterator, item order for unsigned sources (D-2026-12-18-03). Open pairs 4,693 → 2,701.
1b. [x] T1b Double-ended adapters: `rev`, `next_back` on 15 adapters (D-2026-12-19-01). Left: Zip.
2. [x] T2 Copying, comparing, ordering of whole values (D-2026-12-19-02).
2b. [x] T2b `Hash`, `DefaultHasher`, `Clone` of iterators, `cycle` (D-2026-12-19-05). Left: clone of native chains with a lambda; `Default` of iterators, locks and atomics; `Hash` of paths.
2c. [x] C17 Native maps of vectors and other owned values (D-2026-12-19-03). C18, `values` and `iter` over them: done (D-2026-12-19-04).
2d. [x] Shared storage (owner, 2026-12-20): [plan](../SHARED-STORAGE-PLAN.md). Steps 1 (measurement, D-2026-12-20-01) and 2 (`SharedColumns`, D-2026-12-20-02) and 3 (`SharedStore`, `Id`, D-2026-12-20-03) and 4 (`@Columnar`, `each`, D-2026-12-20-04) and 5 (spark fountain, D-2026-12-20-05) are done, `destroyRows` (D-2026-12-20-06), methods on two objects (D-2026-12-20-07), growing (D-2026-12-20-08), keys in native code (D-2026-12-20-09) and a view of columns (D-2026-12-20-10). Nothing planned is left.
2e. [~] Task graph (owner, 2026-12-21): [plan](../TASK-GRAPH-PLAN.md). Steps 1 (measurement, D-2026-12-21-05) 2 (`Tasks`, D-2026-12-21-06), 3 (order, D-2026-12-21-07) 4 (reading at once, D-2026-12-21-08) 4b (`Later`, D-2026-12-21-09) 5 (frames, D-2026-12-21-10) and 6 (reports, D-2026-12-21-11) done: the plan is complete. Copy for may-work measured (D-2026-12-21-12), `skippable`/`live` checked at the offer (D-2026-12-21-13), reserve of room for must-work (D-2026-12-21-14), must-work first in the queue (D-2026-12-21-15); copy of only the visible sparks slower, also in hand-written Rust (D-2026-12-21-16); `withdraw` of a waiting picture (D-2026-12-21-17). Next: its "Later" list, each only with a measurement or a real use.
2f. [~] Information-driven compiler (owner, 2026-12-22): [plan](../INFORMATION-DRIVEN-PLAN.md). Steps 1 to 7 done (report D-2026-12-22-05, optimized guarantees -06, `@SameLength` -07, no gain measured, chunk results -08, selections -09, profile-guided build -10, groups by key -11, slower than a branch per element). Step 8 surveyed (D-2026-12-22-12): no item of parts 2 and 3 has a finding yet; it stays open as a rule for new kernels. The burnt-out spark search by masks of 64, 1.8 times as fast (D-2026-12-22-13). At 1M sparks: adding 1.5 times as fast, removing and moving at the memory's pace (D-2026-12-22-14). `replaceRows`: removing and adding 1.15 to 1.25 times as fast (D-2026-12-22-15). Sparks in 16 bits: faster only beyond the cache; casts of floats to ints are scalar code in vector loops (D-2026-12-22-16); now vector code, 4.3 to 4.6 times as fast in vector loops (D-2026-12-22-17).
3. [x] B04 s `as_deref`/`as_deref_mut` of Option and Result, on the JVM (D-2026-12-20-11; native form left) ([port-core-small](port-core-small.md)).
4. [~] B03 m Java classes for the generic forms the reach list names: Pin (D-2026-12-20-12), MaybeUninit, Waker, Cow (D-2026-12-20-13), generic HashSet/BTreeSet (D-2026-12-20-14), generic HashMap/BTreeMap (D-2026-12-21-01), Backtrace (D-2026-12-21-18) done; Args has no JVM form (D-2026-12-21-18) ([INDEX](INDEX.md#order-rules-that-unlock-most)).
5. [ ] F03..F06 m Run the CI workflow for Linux and macOS (needs the user's OK to push) ([platforms](platforms.md)).
6. [~] S10 m First benchmark family: collections native vs Java, done 2026-12-21 ([speed](speed.md)). Next S18, what it showed (hasher and VecDeque done; left: small blocks, boxed keys); then S11 iterators, S12 text.
7. [x] C01 m Arrays of records and arrays as results (D-2026-12-21-19) ([compiler](compiler.md)). Left in C01: arrays of arrays, arrays as object fields.
8. [~] L  m A polish round over [limits](limits.md): C02, C06, C08, C09, C10, C12 done (D-2026-12-21-20); String methods (D-2026-12-21-21), `charAt` (D-2026-12-21-22), `substring` (D-2026-12-22-02). Next: the decision limits in [limits](limits.md), cheapest first.
9. [ ] B02 l Raw pointers: decide the Java form (an opaque handle) with the user, then the as_ptr/from_raw pairs.
10. [ ] B01 l Unsafe functions: only where Rust offers no safe form and a proof is practical.

Done recently: faster native example tests (D-2026-12-18-01); this map (2026-12-18).
