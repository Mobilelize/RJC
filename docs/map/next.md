# Next: one ordered list across all areas

Written by hand. The rounds I would do next, in order, with the map codes they clear. Change the order when the user names a goal
(port, platforms or speed). Marks: see [INDEX](INDEX.md#marks).

1. [x] T1 `Iterator` comparing functions on every iterator, item order for unsigned sources (D-2026-12-18-03). Open pairs 4,693 → 2,701.
1b. [ ] T1b m Double-ended adapters: `rev`, `next_back` on Map, Filter, Skip, ... where Rust has them (86 types).
2. [ ] T2 m `Clone`, `PartialEq`, `PartialOrd`, `Ord`, `Hash`, `Default` per class: ~1,300 pairs, one rule per trait.
3. [ ] B04 s `as_deref`/`as_deref_mut` of Option and Result, through Deref targets ([port-core-small](port-core-small.md)).
4. [ ] B03 m Java classes for the generic forms the reach list names: Pin, MaybeUninit, Cow, Waker, Backtrace, Args ([INDEX](INDEX.md#order-rules-that-unlock-most)).
5. [ ] F03..F06 m Run the CI workflow for Linux and macOS (needs the user's OK to push) ([platforms](platforms.md)).
6. [ ] S10 m First benchmark family: collections native vs Java ([speed](speed.md)). Then S11 iterators, S12 text.
7. [ ] C01 m Arrays of records and arrays as results ([compiler](compiler.md)).
8. [ ] L  m A polish round over [limits](limits.md): the cheap ones first (C08, C10, C12).
9. [ ] B02 l Raw pointers: decide the Java form (an opaque handle) with the user, then the as_ptr/from_raw pairs.
10. [ ] B01 l Unsafe functions: only where Rust offers no safe form and a proof is practical.

Done recently: faster native example tests (D-2026-12-18-01); this map (2026-12-18).
