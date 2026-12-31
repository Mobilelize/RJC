# Research ledger

## 2026-12-14 — evidence for `@Guarantee`

Source: rustc 1.91.0 at `f8297e351a40c1439a467bbbb6879088047f50b3` (Apache-2.0 OR MIT)
and OpenJDK 25+36 (GPL-2.0 with Classpath Exception). Nothing is copied. The format of
the LLVM IR was read from the output of the build toolchain, 1.94.1.

- `-C no-prepopulate-passes` is a tracked codegen option
  (`rustc_session/src/options.rs:2118`) that reaches the LLVM module configuration
  (`rustc_codegen_ssa/src/back/write.rs:107,221`).
- `-C passes` is a stable codegen option (`rustc_session/src/options.rs:2138`). rustc joins its
  words with commas (`rustc_codegen_llvm/src/back/write.rs:664`) and appends them to the pipeline
  as LLVM's pass syntax (`rustc_llvm/llvm-wrapper/PassWrapper.cpp:1038-1045`). The printed trip
  counts were read from the output of rustc 1.94.1 on ten small functions.
- Generic code shared with the standard library would appear without a body. At `-O`
  (`OptLevel::Aggressive`) it is not shared (`rustc_session/src/config.rs:1508-1516`).
- The names in the IR are comments that rustc adds while printing the module
  (`rustc_codegen_llvm/src/back/write.rs:878-905`). A missing name is an unknown function.
- Allocator functions get `allockind` attributes (`rustc_codegen_llvm/src/attributes.rs:435-472`).
  RJC matches their names, so a renamed allocator function becomes unknown, not harmless.
- `Linker.Option.critical` asks for "an extremely short running time in all cases" and no
  call back into Java (`java/lang/foreign/Linker.java:894-919`).
- `impl PartialEq<[U]> for [T]`: `core/src/slice/cmp.rs:12,110`.

The owner's second file, `RJC-Research-Atlas`, is a survey of projects whose sources it did
not audit. Its leads are hypotheses until pinned here. Already covered by RJC: FFM and JNI
boundaries, shared ABI, borrowed heap arrays, native objects, no fallback. First leads to pin,
in this order: Clang's function effect analysis (inference across calls), Nalim and ART
`CriticalNative` (call cost below critical FFM), linker-plugin LTO.

## 2026-12-15 — the members of Vec that Java does not have

`ports --missing alloc::vec::Vec` listed 9 stable members of Rust 1.94.1's Vec without Java. Each
is classified from its snapshot signature (`rust_ports.outside_rules`, `classify_missing`):

| Member | Signature (snapshot) | Classification |
|---|---|---|
| `as_ptr`, `as_mut_ptr` | `-> *const T`, `-> *mut T` | incompatible: raw pointer, no unchecked memory access |
| `from_raw_parts`, `set_len` | `unsafe fn` | incompatible: safety conditions Java code cannot prove |
| `into_raw_parts` | `-> (*mut T, usize, usize)` | incompatible: raw pointer; the caller frees the storage by hand |
| `spare_capacity_mut` | `-> &mut [MaybeUninit<T>]` | incompatible: uninitialized memory |
| `leak` | `fn(self) -> &'a mut [T]` | incompatible: the storage is never freed |
| `into_flattened` | `Vec<[T; N]> -> Vec<T>` | pending: const generic parameters, no Java form of `[T; N]` |
| `into_boxed_slice` | `fn(self) -> Box<[T], A>` | pending, low value: no Java class for `Box<[T]>`; it would be a Vec that cannot grow |

Every safe stable member of Vec with a Java form is provided.

`ports --missing all` (2026-12-15) runs the same classification over every Rust type with a Java
class. 46 types have stable members without one, 346 members in all:

- Copies, cycle and hashes (D-2026-12-19-05), rust-src 1.94.1: core/src/iter/adapters/cycle.rs, core/src/hash/{mod,sip}.rs, std/src/hash/random.rs, core/src/net/ip_addr.rs (Hash).
- Iterators that lend (D-2026-12-19-04): no upstream source beyond the item types of std::collections iterators; rustc 1.94.1 checks the loans.
- Maps of owned values (D-2026-12-19-03): no upstream source beyond the signatures of std; rustc 1.94.1 checks the loans and moves (E0382, E0502, E0277).
- Copying and comparing (D-2026-12-19-02), rust-src 1.94.1: core/src/cmp.rs (what Ord and PartialOrd provide), core/src/clone.rs, alloc/src/collections/*, std/src/collections/hash/*; hashbrown 0.16.1 for the capacity of a cloned table.
- Adapters from the back (D-2026-12-19-01), rust-src 1.94.1: core/src/iter/adapters/{map,filter,filter_map,enumerate,skip,take,step_by,chain,fuse,peekable,copied,cloned,inspect,flatten}.rs.
- Comparing iterators (D-2026-12-18-03), rust-src 1.94.1: core/src/iter/traits/iterator.rs (`cmp`, `partial_cmp`, `lt`..`ge` through `iter_compare`, `is_sorted`, `max`/`min` as `max_by`/`min_by` with `Ord::cmp`: max keeps the last of equal items, min the first).
- Work map (D-2026-12-18-02): no upstream source; trait methods of a Java interface are inherited by its classes (read from the Java headers, `rust_ports.java_supertypes`).
- Faster native examples (D-2026-12-18-01): measured, no upstream source; why the runtime classes may be rewritten apart from the program: ClassDowngrade.apply (the set of shared private members is per nest).
- Printing (D-2026-12-17-07), rust-src 1.94.1: core/src/fmt/mod.rs, core/src/fmt/builders.rs, core/src/fmt/num.rs, core/src/fmt/float.rs, core/src/time.rs (fmt_decimal), alloc/src/fmt.rs.
- Lazy values and strings of C (D-2026-12-17-06), rust-src 1.94.1: core/src/cell/lazy.rs, std/src/sync/lazy_lock.rs, core/src/ffi/c_str.rs, alloc/src/ffi/c_str.rs, core/src/bstr/mod.rs.
- Starting programs (D-2026-12-17-05), rust-src 1.94.1: std/src/process.rs, std/src/sys/process/{env,windows}.rs, std/src/sys/process/unix/common.rs,
  std/src/sys/args/windows.rs. OpenJDK 8, 11, 22 and 26: ProcessImpl of Windows, for how Java quotes a command line.
- Sockets (D-2026-12-17-04), rust-src 1.94.1: std/src/net/{mod,tcp,udp,socket_addr}.rs, std/src/sys/net/connection/mod.rs (`each_addr`),
  std/src/sys/net/connection/socket/{mod,windows,unix}.rs.
- Paths, files, streams, environment (D-2026-12-17-03), rust-src 1.94.1: std/src/path.rs, std/src/sys/path/{windows,windows_prefix,unix}.rs,
  std/src/ffi/os_str.rs, std/src/io/{mod,cursor,util,copy}.rs, std/src/io/buffered/, std/src/fs.rs, std/src/sys/fs/{windows,unix}.rs, std/src/env.rs,
  std/src/sys/pal/{windows,unix}/os.rs. Values in `PathPartsTest` are from std/tests/path.rs (MIT or Apache-2.0).
- Results of helpers (D-2026-12-17-02): no upstream source used; rustc 1.94.1 checks the moves and the lifetime `'a` of a text (E0382, E0515, E0621).
- Errors of std::io (D-2026-12-17-01), rust-src 1.94.1: std/src/io/error.rs; std/src/sys/io/error/windows.rs and unix.rs (`decode_error_kind`); the
  constants of unix.rs from libc 0.2.178, MIT OR Apache-2.0: only the numbers are used.
- Types (D-2026-12-16-27), rust-src 1.94.1: core/src/any.rs; alloc/src/boxed/convert.rs (`downcast`).
- Panics (D-2026-12-16-26), rust-src 1.94.1: std/src/panic.rs; std/src/panicking.rs (`set_hook`, `take_hook`, `resume_unwind`, which skips the hook);
  core/src/panic/location.rs.
- Threads (D-2026-12-16-25), rust-src 1.94.1: std/src/thread/ lifecycle.rs (`Packet` and its drop), scoped.rs, local.rs
  (`initialize_with`); std/src/sys/sync/thread_parking/futex.rs; std/src/sys/thread_local/destructors/list.rs.
- Layout (D-2026-12-16-24), rust-src 1.94.1: core/src/alloc/layout.rs (`max_size_for_align`, `size_rounded_up_to_custom_align`, `array`),
  core/src/mem/mod.rs.
- Channels (D-2026-12-16-23), rust-src 1.94.1: std/src/sync/mpsc.rs over std/src/sync/mpmc/: list.rs and array.rs
  (`discard_all_messages` when the receiver ends), zero.rs (`try_send` succeeds only for a receiver that waits).
- Instant and SystemTime (D-2026-12-16-21), rust-src 1.94.1: std/src/time.rs; std/src/sys/pal/windows/time.rs (an Instant is
  a Duration, a SystemTime a FILETIME; `checked_sub_instant` takes one tick of the counter as no difference) and
  std/src/sys/pal/unix/time.rs (`Timespec`, i64 seconds and nanoseconds, for both).
- Once, OnceLock, Condvar and Barrier (D-2026-12-16-19), rust-src 1.94.1: std/src/sync/once.rs, once_lock.rs (`initialize`
  uses `call_once_force`, so a function that failed is followed by the next one), poison/condvar.rs (`wait_timeout_while`
  measures from its start), barrier.rs (the thread that completes the group is the leader).
- Mutex and RwLock (D-2026-12-16-17), rust-src 1.94.1: std/src/sync/poison.rs (`LockResult` 235, `TryLockResult` 243, the
  texts and functions of both errors), std/src/sync/poison/mutex.rs (`lock` 490, `try_lock`, `into_inner`, `get_mut`),
  std/src/sync/poison/rwlock.rs (`downgrade` 869: the guard is forgotten, so it never poisons).
- Box and Poll (D-2026-12-16-16), rust-src 1.94.1: alloc/src/boxed.rs (`new` 264, the unstable `into_inner` 699, `leak` 1825,
  `clone` 1956, `eq` 2050, `cmp` 2086), core/src/task/poll.rs (the order of the variants: Ready before Pending; `map_ok` and
  `map_err` of both kinds; the unstable `Try`, whose output is again a Poll).
- RefCell and its guards (D-2026-12-16-15), rust-src 1.94.1: core/src/cell.rs (`replace_with` 1026: the writer lasts while the
  function runs, `swap` 1056: two writers, so a cell cannot be swapped with itself, `try_borrow` 1135, `try_borrow_mut` 1232,
  `clone` 1419, `eq` 1450 and `cmp` 1507 borrow both cells to read, the messages of the errors 847 and 873).
- Rc, Arc and their Weak (D-2026-12-16-14), rust-src 1.94.1: alloc/src/rc.rs (`try_unwrap` 1047, `weak_count` 1777 without
  the Weak that all handles share, `get_mut` 1917, `make_mut` 2065: a clone when shared, a move when only Weaks are left,
  `Weak::upgrade` 3517, `Weak::weak_count` 3547: 0 once the value is gone), alloc/src/sync.rs (the same functions).
- The addresses of core::net (D-2026-12-16-13), rust-src 1.94.1: core/src/net/ip_addr.rs (the kinds of address, the
  conversions, `Display` with the first longest run of zero segments, the order), core/src/net/socket_addr.rs (`set_ip`
  keeps the flow and the scope only for the same version), core/src/net/parser.rs (`read_number`, `read_groups`,
  `read_scope_id`; every read goes back to its start when it fails).
- The functions of str (D-2026-12-16-12), rust-src 1.94.1: core/src/str/mod.rs (the functions, `escape_debug` at 2997),
  core/src/str/iter.rs (`SplitInternal`, size hints), core/src/str/pattern.rs (`next_match`, `next_reject`, the empty
  pattern), alloc/src/str.rs (`replace` and its capacity, `to_lowercase` with `map_uppercase_sigma`). The tables `cased`,
  `case_ignorable` and `grapheme_extend` are measured through stable functions, because the properties are unstable.
- Small types and modules of core (D-2026-12-16-11), rust-src 1.94.1: core/src/ops/control_flow.rs 82-400,
  core/src/cell.rs 401-582, core/src/cell/once.rs (`try_init` and its panic "reentrant init"), core/src/mem/mod.rs
  (`swap`, `replace`, `drop`), core/src/cmp.rs 1566-1742 (which value wins a tie, and the order of the calls),
  core/src/hint.rs 268, 478, 782.
- A &mut to a primitive, Peekable and try_fold (D-2026-12-16-10), rust-src 1.94.1: core/src/sync/atomic.rs 598
  and 2784 (`get_mut`), core/src/num/mod.rs 617 and 643, core/src/char/methods.rs 1386 and 1412
  (`make_ascii_*`), core/src/iter/adapters/peekable.rs 256, 313, 410, 447, core/src/iter/traits/iterator.rs 2426
  (`try_fold`), 2484 (`try_for_each`), 3132 (`rposition`), core/src/iter/traits/double_ended.rs 230 (`try_rfold`).
- The remaining functions of a slice (D-2026-12-16-09), rust-src 1.94.1: core/src/slice/mod.rs 86-99
  (`split_point_of`), 1396 (`as_chunks`), 1443 (`as_rchunks`), 1646 (`array_windows`), 3516
  (`select_nth_unstable`), 4695-4900 (`split_off` and its siblings), 5229 (`as_flattened`),
  core/src/slice/iter.rs 2181-2285 (`ArrayWindows`), core/src/slice/sort/select.rs 17-60 (the panic, the order
  of the sides), alloc/src/slice.rs 724-782 (`Concat` and `Join` of arrays, one allocation).
- Functions without a native form or a reason (D-2026-12-16-08), rust-src 1.94.1:
  alloc/src/collections/vec_deque/spec_from_iter.rs 8-34 (a `vec::IntoIter` and a VecDeque's IntoIter keep
  their buffer), alloc/src/string.rs 2366-2411 and 2467-2564, core/src/iter/sources/{from_fn,once_with,
  repeat_with,successors}.rs, core/src/ops/range.rs 751 (`Bound::map`).
- Last exclusions (D-2026-12-16-07), rust-src 1.94.1: core/src/iter/adapters/mod.rs 144-229 (GenericShunt
  and try_process), alloc/src/string.rs 619-645 (`from_utf8_lossy`) and 719-731 (`from_utf16`),
  core/src/slice/mod.rs 4998 and 5470-5605 (`get_disjoint_mut`), core/src/sync/atomic.rs (the orderings
  that panic).
- PeekMut (D-2026-12-16-06), rust-src 1.94.1: alloc/src/collections/binary_heap/mod.rs 289-365 (`Drop`
  sifts only after `DerefMut`, which first sets the length to 1) and 617 (`peek_mut`).
- Splice (D-2026-12-16-05), rust-src 1.94.1: alloc/src/vec/mod.rs 4001-4007, alloc/src/vec/splice.rs (the
  work is in `Drop`; a panic of the replacement there still lets `Drain::drop` restore the tail).
- Heap to Vec (D-2026-12-16-04), rust-src 1.94.1: alloc/src/collections/binary_heap/mod.rs 713-731
  (`into_sorted_vec` sorts in place, then `into_vec`) and 1325 (`into_vec` gives up the inner Vec).
- Search by a key and lazy lambdas (D-2026-12-16-02), rust-src 1.94.1: core/src/slice/mod.rs 3071,
  alloc/src/collections/vec_deque/mod.rs 3220 (`b: &B`, `B: Ord`), core/src/bool.rs 61, core/src/cmp.rs 644.
- Set operations (D-2026-12-16-01), rust-src 1.94.1: std/src/collections/hash/set.rs 651-748 and the
  structs 1518-1630 (hasher and allocator parameters); alloc/src/collections/btree/set.rs 183-311, 426-566.
  None has a Default, so a local starts unassigned. Found by tests: a wrapper that takes `&mut` for a
  `&self` function keeps the exclusive borrow for the result's lifetime, although it only reads.
- Shrinking (D-2026-12-15-15), rust-src 1.94.1: alloc/src/raw_vec/mod.rs `shrink_unchecked` 800-834;
  alloc/src/collections/vec_deque/mod.rs `shrink_to` 1204-1303, `From<VecDeque> for Vec` 3756 (no
  reallocation); hashbrown 0.16.1 src/raw/mod.rs `shrink_to` 889-949, `resize_inner` 2923. Prototype
  against std: 64,008 Vec and VecDeque cases equal in contents, capacity and halves; 180,000 random hash
  tables (inserts, removals), capacity never below the promise, 115 larger than std's after removals.
- Small arrays (D-2026-12-15-14), rustc 1.94.1, found by tests: `let a: [i32; _];` assigned later infers N.
  A slice of a temporary array in a plain assignment is dropped too early (E0716), so each gets a
  local. `[T; N]` is Copy: rustc accepts `b = a`, so the frontend must refuse it.
- Native `&mut T` (D-2026-12-15-13), rustc 1.94.1: the whole native table type-checks (7,996 functions
  beside the Places example, 3.7 s). A Place local kept over a push, and one half of split_at_mut
  borrowed twice, are E0499. The exclusion of `into_remainder` was stale: it already had a row.
- Returned iterator types (D-2026-12-15-11), rust-src 1.94.1: core/src/escape.rs 61-420
  (escape_ascii, escape_unicode, EscapeIterInner; Display of an exhausted literal prints it),
  char/methods.rs 464-594, 1117, 1210; char/decode.rs (DecodeUtf16, size_hint); slice/ascii.rs
  143-283 (EscapeAscii is a FlatMap); str/lossy.rs (Utf8Chunks); iter/adapters/scan.rs, flatten.rs
  520-553, cycle.rs (Clone); time.rs 1560-1780 (try_from_secs!). 14 members added; slice: 21 wait.
- Const N (D-2026-12-15-10): core/src/slice/mod.rs at 1.94.1 as_array 850 (len == N),
  first_chunk 327 (len >= N), last_chunk 509 and split_last_chunk 447 (checked_sub(N)),
  split_first_chunk 387 (split_at_checked(N)); the `_mut` forms the same. 10 added; slice: 24 wait.
- Slices (D-2026-12-15-09): 10 members added; `write_copy_of_slice` and `write_clone_of_slice` are
  methods of `[MaybeUninit<T>]` (core/src/mem/maybe_uninit.rs 1144, 1204), now outside;
  `element_offset` compares addresses (core/src/slice/mod.rs 5049-5063), declared missing. Slice:
  33 wait for rules, 1 declared, 19 outside.
- Correction and update, same day (D-2026-12-15-08): the 346 were 110 ready, 100 waiting and 136
  not provided (the per-reason counts below; the totals first written here, 112 and 124, were
  wrong, as rerunning the tool at the commit shows). NonZero/Saturating and the small members are
  now provided and the 14 left have a declared blocker (`@Rust(missing)`): 41 types, 0 ready, 114
  wait (100 + 14 declared), 136 not provided.
- **Ready: 110** (the Java signature translates; only the member is missing). 84 are on
  `NonZero<T>` (`BITS`, `MAX`, `MIN`, `abs`) and `Saturating<T>` (`BITS`, `MAX`, `MIN`,
  `is_power_of_two`), one family each; the rest are single members: `Option`/`Result`
  `unwrap_or_default`, `cloned`, `get_or_insert_default`; `bool::then`; `Range(Inclusive)::contains`;
  `Entry::or_default`; `HashMap/HashSet::hasher`; `carrying_mul_add`; `Iterator::collect`, `unzip`.
- **Waiting for a translator rule:** methods of the primitive type slice (46), a Java class for a
  Rust type (28), slices and arrays of non-primitives (26), const generic parameters (18),
  associated types (17), `&mut` to a primitive (15), `Pin<&mut Self>` receivers (9), `&mut str` (2).
- **Not provided:** unsafe fn (102), raw pointer (19), deprecated in Rust (12, e.g.
  `Atomic*::compare_and_swap`), leaks its storage (`Vec::leak`, `String::leak`), uninitialized
  memory (`Vec::spare_capacity_mut`).
- Correction while measuring: a first rule called `Entry::or_default` a leak. The snapshot drops
  the lifetimes of impl headers, so `fn(self) -> &'a mut V` of a borrow looks like `Vec::leak`'s;
  the rule now also needs the name `leak`.

## 2026-12-14 — slice sorting

- `slice::sort_by_cached_key` (alloc, Rust 1.91.0 `library/alloc/src/slice.rs`): documented stable,
  computes each key once into a `Vec<(K, usize)>` before sorting, so a key that panics leaves the
  slice unchanged. `f32::total_cmp` (`library/core/src/num/f32.rs`) flips the bits below the sign of
  a negative value; RJC uses that integer as the key of a float.
- Gap (found 2026-12-14, closed 2026-12-15): rustdoc's JSON output for Rust 1.94.1 (format 57)
  has no item of alloc's `impl<T> [T]` (`alloc/src/slice.rs:69`) and `impl [u8]` (line 622):
  neither `alloc.json` nor `std.json` lists `slice::sort` or `slice::to_vec` (also with
  `--document-hidden-items`), while `std.json` does list alloc's `impl str`
  (`str::to_uppercase`). Verified by searching both JSON files of x86_64-pc-windows-msvc for the
  method names. `tools/rust_snapshot.py` now reads the public methods of these two blocks from the
  pinned source (`SOURCE_IMPLS`, 13 rows, `fromSource` in `snapshot.json`); a row rustdoc lists
  is never replaced.

## 2026-12-14 — java.lang.Math

- Java's error bounds: `java/lang/Math.java` class comment (1 ulp, semi-monotonic), and the
  methods `sinh`, `cosh`, `tanh` (2.5 ulp), `atan2` (2 ulp), `hypot` (1 ulp), OpenJDK 25+36.
- `pow` special cases: `Math.pow` comment, the case of a negative zero base and an exponent
  that is not a finite odd integer. HotSpot 17 to 26 return `-Infinity` for the exponent
  -4503599627370495.5 (tested); `StrictMath.pow` returns `Infinity`.
- `library/compiler-builtins/libm/src/math/expm1.rs` and `exp.rs` of Rust 1.91.0 (pinned): FreeBSD
  msun via musl; licence MIT or Apache-2.0 for libm, Sun's permission notice per file
  (`libm/LICENSE.txt` lines 248-254). Copied: `expm1`, into `libm-expm1.rs`, with the notice.
- The Windows C library's `exp`, `expm1`, `cbrt` and `hypot` missed Java's bound
  (measurement in D-2026-12-14-11). Not checked on Linux or macOS.

## 2026-12-14 — memory shared with native code

OpenJDK 25+36 source, pinned as in [UPSTREAM-SOURCES.md](UPSTREAM-SOURCES.md).

- An object may become unreachable while its method runs (`java/lang/ref/Reference.java:553-595`,
  JLS 12.6.1); `reachabilityFence` (line 663, since Java 9) prevents it. Consequence: D-2026-12-14-07.
- `Arena.ofShared` (`java/lang/foreign/Arena.java:267`) is closed by any thread, which the
  cleaner needs; `MemorySegment.asByteBuffer` (`MemorySegment.java:1137`) keeps its checks.
- `Unsafe.invokeCleaner` is deprecated for removal since Java 23 (`sun/misc/Unsafe.java:1738`).
  RJC uses it only before Java 22; calling `Unsafe.objectFieldOffset` on Java 25 printed a warning.

## 2026-12-11 — mutable slice parts and native iterator size hints

Source evidence is from installed rust-src 1.94.1 at
`e408947bfd200af42db322daf0fadfe7e26d3bd1` (Apache-2.0 OR MIT). RJC calls the
public Rust APIs through generated wrappers.

- `core/src/slice/mod.rs:1199–1202,1290–1293,1730–1733,1824–1827,1906–1911,2266–2504`
  supplies the chunk and predicate-based iterator constructors. `core/src/slice/iter.rs:720–785`
  scans the active remainder before splitting it into a yielded `&mut [T]` and the remaining
  disjoint interval. The chunk implementation at `1676–1701` likewise advances its remaining
  slice before yielding. `ChunksExactMut::into_remainder` and its reversed counterpart
  consume `self` and return the saved remainder at `2041–2042,2857–2858`.
  `coretests/tests/slice.rs:425–465,601–606` exercises simultaneous slice loans and remainders.
- `core/src/iter/traits/iterator.rs:143–189` defines `size_hint(&self)` and its `(0, None)`
  default. The filter implementation forwards the upper bound and sets the lower bound to
  zero (`core/src/iter/adapters/filter.rs:118–121`). Repeat gives `(usize::MAX, None)`
  (`core/src/iter/sources/repeat.rs:87–89`). Inclusive ranges check whether the inclusive
  count fits into `usize` (`core/src/iter/range.rs:1264–1275`). See Rust's examples in
  `coretests/tests/iter/sources.rs:7–25` and `coretests/tests/iter/range.rs:14–28`.

## 2026-12-11 — owned String and map projections

Source used for both families is the installed rust-src 1.94.1 at
`e408947bfd200af42db322daf0fadfe7e26d3bd1` (Rust library, Apache-2.0 OR MIT).
RJC delegates to the public operations in native code and copies no upstream source.

- `alloc/src/string.rs:1030–1036` implements `String::into_bytes` by moving its
  backing `Vec<u8>`. `String::retain` at `1644–1694` tests each decoded `char` in
  order, advances the read index after the predicate returns, and uses
  `SetLenOnDrop` to fix the length to the kept prefix during unwinding. It does
  not grow the buffer. `alloctests/tests/string.rs:477–510` exercises a throwing
  predicate after both a deletion and a kept multibyte scalar.
- `alloc/src/collections/btree/map.rs:1524–1548` and
  `std/src/collections/hash/map.rs:514–516,609–611` move the map into `IntoIter`
  inside `IntoKeys` or `IntoValues`. Their iterator implementations in
  `btree/map.rs:2203–2305` and `hash/map.rs:2309–2383` project and discard the
  other field at each step. Both report the exact remaining length. Only the
  BTreeMap projections are double-ended. `std/src/collections/hash/map/tests.rs:463–485`
  sorts the projected items before checking them because hash iteration order
  is unspecified.

## 2026-12-06 — stable borrowed array provenance

Rust `f8297e351a40c1439a467bbbb6879088047f50b3`,
`library/alloc/src/vec/mod.rs` 1655–1673 and 3538–3546 give
an initialized Vec a shared slice tied to the receiver. Slice
`index.rs` 209–221 performs a usize bounds check before yielding
the reference. `slice/raw.rs` 10–41 specifies initialized storage,
the allocation extent and the no-mutation rule through the shared
borrow. RJC reuses safe borrowing and checked lookup. The shared
array helper contains no pointer construction. Rust core and alloc
sources are MIT or Apache-2.0.

The current `NativeIntKernel.copyElements` reads a JVM input element
by element, so the resulting slice can reflect writes made during
the copy. RJC uses a separate stable-origin proof for indexed native
helpers. Each admitted array-parameter method has one array and can
only forward it to another helper. The verifier follows these edges
from copied entry points before Rust generation. No source was copied.
Use `python tools/rjc_dev.py inspect stable-array-borrows --source`
to retrieve and check the pinned spans.

## 2026-12-06 — checked indexing and Java store order

- In OpenJDK `6c48f4ed707bf0b15f9b6098de30db8aae6fa40f`,
  `Gen.java` 2311–2315 emits array and index evaluation. Lines
  2080–2090 evaluate the RHS before the eventual simple store, while
  lines 2093–2124 duplicate and load the indexed destination first for
  a compound store. JLS 15.10.4 and 15.26 describe the corresponding
  null, bounds and exception ordering. The admitted array is freshly
  allocated, so its receiver cannot be null. OpenJDK source is
  GPL-2.0-only with the Classpath Exception where marked.
  [Java assignment rules](https://docs.oracle.com/javase/specs/jls/se22/html/jls-15.html#jls-15.26)
- In Rust `f8297e351a40c1439a467bbbb6879088047f50b3`,
  `library/core/src/slice/index.rs` 205–231 checks the bound before
  returning a shared or mutable reference for a usize index. RJC calls
  those safe standard-library entry points on its native Vec. The
  generated code acquires mutable access only for the store. Rust
  scope-based destruction releases the Vec on either return path.
  Rust core is available under MIT or Apache-2.0. No source was copied.

The `owned-array-indexing` research topic checks these pinned spans.
`PrimitiveFamilyApp` compares observable outcomes through javac and
the packaged JAR. `tests/checked_owned_array.rs` calls the emitted
Rust exports directly to demonstrate native success and fault statuses.
The retry status was removed on 2026-12-07 with the JVM fallbacks; a
negative length is now the `NegativeArraySize` fault.

## 2026-12-06 — primitive families, scalar blocks and generated Rust mappings

- OpenJDK `6c48f4ed707bf0b15f9b6098de30db8aae6fa40f`.
  Javac `comp/Operators.java` 107–146 promotes byte, short and char to
  int and selects the common arithmetic operand type. `jvm/Gen.java`
  2203–2255 uses the selected operator's operand types for emission and
  distinct flow for short-circuit and/or. Relevant upstream regression
  coverage includes `test/langtools/tools/javac/types/PrimitiveConversionTest.java`.
  See JLS 5.1.3, 5.6, 15.7 and 15.17–15.24 for conversion and evaluation
  requirements. RJC reuses javac and implements its own primitive lowering
  on attributed operands. OpenJDK source is GPL-2.0-only with the
  Classpath Exception where marked.
  [JLS conversions](https://docs.oracle.com/javase/specs/jls/se22/html/jls-5.html)
  [JLS expressions](https://docs.oracle.com/javase/specs/jls/se22/html/jls-15.html)
- OpenJDK `CallingSequenceBuilder.java` 97–172 adds a callee address and,
  when needed, a return-buffer address before deriving the native method
  type. The Windows x64 `CallArranger.java` 100–122 adds its indirect
  result address for the checked scalar struct. A Windows x64 probe reached
  256 slots at 126 long carriers. The checked export bound is 125, which
  passed the native probe. The packager rejects wider exports before rustc.
- Rust `f8297e351a40c1439a467bbbb6879088047f50b3`.
  `compiler/rustc_middle/src/mir/mod.rs` 1298–1322 pairs statements with a
  terminator. `mir/syntax.rs` 1194–1228 describes base locals and projections.
  `rustc_mir_transform/src/lib.rs` 494–520 invokes `mir_borrowck` for
  non-synthetic MIR before proceeding with the body. The provider in
  `rustc_borrowck/src/lib.rs` 112–142 consumes promoted MIR. RJC adapts
  the block and place model and delegates native borrow checking and
  destruction to ordinary rustc. `library/core/src/num/int_macros.rs`
  2132–2164 documents the wrapped minimum divided by minus one and the
  zero-divisor panic. RJC supplies the Java zero guard and error path
  before calling the signed Rust operation.
- The same pinned Rust revision implements Vec construction, push and
  slice dereference in `library/alloc/src/vec/mod.rs` 453–464, 2569–2591
  and 3538–3546. `library/core/src/slice/mod.rs` 567–575 defines the
  Option-returning checked lookup. The mappings use those standard
  library implementations and compile concrete signature witnesses with
  stable rustc. The pinned `src/librustdoc/config.rs` 484–508 gates
  public-API JSON behind unstable options for documentation generation.
  A full metadata inventory remains pending. Scope the initial generator
  to audited entries with concrete signatures. Rust compiler and standard
  library sources referenced here are MIT or Apache-2.0.
- Javelin `tools/src/main/java/javelin/tools/gate/PlannedLock.java`
  28–60 checks a normalized planned-scope digest against the recorded
  decision. The root Gradle gate links scope and checking. RJC adapts
  the decision-backed digest to its primitive definition and uses its
  existing Python/Gradle gates. The Javelin source was read-only.

Use `python tools/rjc_dev.py inspect primitive-lowering --source` and
`inspect vec-mappings --source` for fingerprint-checked spans. The
upstream test harnesses are separate from RJC's local differential tests.
No upstream code was copied.

## 2026-12-06 — Java and native boundaries

- OpenJDK `6c48f4ed707bf0b15f9b6098de30db8aae6fa40f`.
  `src/java.base/share/classes/jdk/internal/foreign/abi/AbstractLinker.java`
  127–147 checks native access, layouts, target exceptions and method type
  before creating an upcall stub through the native ABI factory.
  `java/lang/foreign/Linker.java` 683–704 describes the stub lifetime bound
  to its arena and the VM termination path for an escaping exception.
  `src/hotspot/share/prims/jni.cpp` 630–686 pushes and pops local handle
  blocks and delegates global root creation/destruction to `JNIHandles`.
  These are different lifetime mechanisms. Relevant jtreg coverage includes
  `TestUpcallException`, `TestUpcallScope` and `TestUpcallAsync`. The FFM files
  carry GPL-2.0-only with the Classpath Exception and the HotSpot source uses
  GPL-2.0-only. RJC reuses FFM as an API. JNI root management remains an
  adaptable precedent.
- Rust `f8297e351a40c1439a467bbbb6879088047f50b3`.
  `library/core/src/slice/raw.rs` 146–194 requires one aligned allocation,
  initialized elements, a valid extent, and exclusive access for the entire
  mutable slice lifetime. The implementation checks some pointer
  preconditions and relies on the caller to establish exclusivity.
  Existing RJC checked placement and Rust-owned slices are reusable.
  Cross-language exclusivity is a new proof and runtime protocol. Rust core
  is available under MIT or Apache-2.0.
- jni-rs `v0.21.1`, `09a5911358ffa846b5c85451c050a0e64669e863`,
  MIT or Apache-2.0. `GlobalRefGuard::drop` in
  `src/wrapper/objects/global_ref.rs` 85–106 deletes the JNI root on an
  attached thread and may attach if necessary. `GlobalRef` 10–33 uses a
  shared guard while the JVM owns the object. Adapt the root and release
  model only if RJC needs retained managed handles.
  [Pinned implementation](https://github.com/jni-rs/jni-rs/blob/09a5911358ffa846b5c85451c050a0e64669e863/src/wrapper/objects/global_ref.rs#L10-L106)
- UniFFI `v0.29.4`, `00cd7e313cf73c78637161831ff17f8f53f7b824`, MPL-2.0.
  `uniffi_core/src/ffi/rustcalls.rs` 39–49, 159–208 defines a C status
  with a receiver-owned error buffer and catches unwindable Rust panics
  before publishing a success or error status. Its `test_rust_call` covers
  success, expected error, lift failure and panic. The callbacks fixture
  `fixtures/callbacks/src/lib.rs` 4–33, 95–113 also gives separate shapes
  for fallible and retained callbacks. Adapt typed error status and
  generated conversion as design precedents.
  [Pinned status implementation and test](https://github.com/mozilla/uniffi-rs/blob/00cd7e313cf73c78637161831ff17f8f53f7b824/uniffi_core/src/ffi/rustcalls.rs#L127-L266)

`python tools/rjc_dev.py inspect interop-boundaries --source` checks the local
OpenJDK and Rust source digests and shows the implementation and tests.
The upstream harnesses were outside this verification run. No upstream
code was copied. The mixed-source boundary and runtime contract checks are
RJC-authored and tested locally. Automatic region extraction, general
contract inference, retained handles and cross-language panic/exception
translation are proposed designs.

## 2026-12-06: checked buffer places

Pinned Rust `f8297e351` separates base locals and projections in
`compiler/rustc_middle/src/mir/syntax.rs` 1194–1228.
`compiler/rustc_borrowck/src/places_conflict.rs` 81–118 passes a
conflict bias for unknown comparisons. Lines 388–402 distinguish shared
and distinct constant indices from the same end of the array. RJC uses
that distinction for one aligned, fixed-width buffer slot. Distinct base
names remain potentially aliased in conservative analysis.

Pinned OpenJDK `6c48f4ed` resolves attributed Java declarations through
`JavacTrees.getElement` 320–338. Its `ValueLayout.java` 436–446
defines `JAVA_INT` as the native-order layout for Java integers.
RJC traces a stable receiver to a matching compiled buffer constructor and
uses the literal capacity and offset to check the slot. `RjcBuffer`
allocates with four-byte alignment and checks thread access, life, and
active borrows before passing the access to FFM. These checks remain part
of execution. No upstream code was copied.

## 2026-12-05: pinned source queries and explicit continuation edges

Pinned Rust `f8297e351`, `compiler/rustc_middle/src/mir/syntax.rs`
812–832 gives calls a destination, normal target, and unwind action.
Lines 1194–1228 pair a base local with typed projections. Pinned OpenJDK
`6c48f4ed`, `Gen.java` 1564–1609 emits catch and finalizer paths,
and `JavacTrees.java` 320–338 resolves attributed symbols from tree paths.
The tool checks normalized full-file digests before reading these spans
from the existing pinned checkout directories. [Pins and licenses](UPSTREAM-SOURCES.md)

RJC adapts the separation of normal and exceptional continuations in its
Java ownership frontend. Its existing `OwnershipAnalysis.MayThrow`
propagates incoming state at the event, so the typed block adapter emits
that event ahead of normal-only effects. Resource initialization keeps its
previous exceptional successor, including cleanup of previously initialized
resources. The abstract ownership transfer is RJC-authored and does not
reuse rustc's MIR or change JVM exception generation.

## 2026-12-05: development infrastructure reference

Reviewed local Javelin HEAD `af9c776532e33bae9f9fd00b049d29ea8ce34264`
from its upstream scope and compressed snapshots through the Java gate,
source annotations, Gradle, independent behavior oracles and workflow
driver. The initial RJC adaptation is a scoped registry, a deterministic
documentation generator, and an evidence check. It builds on RJC's
existing javac/JUnit coverage anchor and was implemented independently.
The owner subsequently authorized copying and adapting original Javelin
tooling into RJC. Upstream inputs and third-party components retain their
own provenance and terms.
[Implementation paths and dispositions](DEVELOPMENT-INFRASTRUCTURE.md)

## 2026-12-05: checked semantic operations and library binding

- **Direct compiler reuse.** OpenJDK `6c48f4ed`,
  `jdk.compiler/share/classes/com/sun/tools/javac/comp/Attr.java`
  1478–1505 and 1562 onward attribute while, for and enhanced-for
  with their respective scopes. `Lower.java` 3548–3610 lowers array
  enhanced-for to a cached array, length, zero index, comparison and
  increment. RJC uses javac's symbols, then independently proves a
  stable parameter, a complete forward traversal and a wrapping sum
  before normalizing supported loop forms. No javac lowering code is
  copied.
- **Architectural adaptation.** Rust `f8297e351`,
  `compiler/rustc_middle/src/mir/syntax.rs` 1194–1235 separates a place
  from field and index projections, 1316 onward models typed operands,
  and 1372 onward models operations producing values. `mir/mod.rs`
  1298 onward represents basic blocks with statements and a terminator.
  The RJC slice uses typed expressions, local bindings and record
  projections, with an explicit checked reduction. It has no general CFG
  yet. The JVM ownership graph consumes explicit events with Java exit
  semantics and unresolved effects. It cannot stand in for typed values.
  A future shared CFG can project verified places, loans and exits into
  that existing analysis once input and alias contracts are defined.
- **Generated Rust and direct library reuse.** Rust
  `library/alloc/src/vec/mod.rs` 1478–1480 reserves capacity fallibly
  and 2571 onward implements push. The standalone Vec experiment
  resolves the trusted Java constructor, push and get symbols and emits
  an actual Rust Vec. The mapping declares ownership of construction and
  receiver access for calls. RJC verifies the index and failure routing.
  `library/core/src/option.rs` 594 and `result.rs` 550 describe variant
  types with different failure contracts. `library/alloc/src/boxed.rs`
  231, `rc.rs` 310 and `sync.rs` 261 identify owned and shared
  allocation types. Native Java-facing mappings for these remain pending.
  They require resolved generic types, lifetime/effect contracts and
  deliberate divergence from observable ordinary Java behavior where
  applicable. Cargo and third-party library bindings remain open.
- **Test adaptation.** Rust `src/tools/compiletest/src/runtest/ui.rs`
  16–43 distinguishes analysis, build, and run expectations and checks
  diagnostic output. RJC uses separate source-rejection tests, Rust
  allocator tests, and JVM/native differential executions, with a
  reproducible randomized input seed. Upstream compiletest and Miri
  were not run for this milestone. Miri
  `src/tools/miri/src/borrow_tracker/mod.rs` 434–476 observes reads and
  writes in the interpreter. A future Rust-only harness could submit
  generated regions and the slice shim to that checker with controlled
  pointers. Actual JVM arena behavior still needs FFM-side execution tests.
  The [safety registry](NATIVE-SAFETY.md) records the current proof boundary
  and generated unsafe slice site.

## 2026-12-05: record values, complete initialization, and native admission

- Pinned OpenJDK `6c48f4ed`, `TypeEnter.java` 1208–1237 and
  1484 onward, distinguishes synthesized accessors and canonical
  construction. `java/lang/Record.java` 90–94 has an empty protected
  constructor. RJC checks the parsed record for authored behavior before
  attribution, then matches the attributed constructor and component
  accessor symbols. `hotspot/share/oops/objArrayKlass.cpp` 152–156
  allocates a zero-initialized reference array. RJC requires a complete
  fill before a borrowed record-array read. Unsupported ways of observing
  null, identity, or custom behavior fail closed.
- Pinned Rust `f8297e351`, `compiler/rustc_abi/src/layout.rs` 123 onward
  uses element layout for arrays, and 228 onward handles aggregate layout.
  RJC emits an ordinary Rust struct and checks its width with `size_of`.
  Vec owns contiguous initialized elements and provides the read-only
  borrow. The JVM runtime tracks admitted payload bytes for this allocation
  path. Allocation overhead and native memory elsewhere in the process
  require separate accounting. [Pins and licenses](UPSTREAM-SOURCES.md)

## 2026-12-05: native-owned Java int arrays and primitive record feasibility

- OpenJDK `6c48f4ed`, `hotspot/share/oops/typeArrayKlass.cpp` 92–97 calls
  `Klass::check_array_allocation_length` before allocating. `klass.cpp`
  943–955 handles negative and oversized lengths. `arrayOop.hpp` 133–150
  derives the length limit from object header, element size, and alignment.
  `hotspot/share/gc/shared/memAllocator.cpp` 401–408 zeroes array payloads
  when requested. The native planner keeps exceptional and over-budget
  lengths in the original Java body.
- Rust `f8297e351`, `library/alloc/src/vec/mod.rs` 1440–1479 delegates the
  fallible capacity reservation to the raw buffer. `resize` at 3280–3287
  uses `extend_with`, which reserves and writes initialized elements at
  3404–3429. RJC reserves capacity first and emits only safe Rust Vec
  operations. The generated code returns a tagged value on rejection and
  borrows initialized storage for the verified consumer. Vec and RawVec
  destruction release elements and storage.
- Primitive record lowering is pending. In pinned OpenJDK,
  `jdk.compiler/share/classes/com/sun/tools/javac/comp/TypeEnter.java`
  1208 onward distinguishes synthesized accessors from existing declarations.
  `Lower.java` 2471 onward generates record members. At pinned Rust,
  `compiler/rustc_abi/src/layout.rs` 303 onward computes struct layout from
  fields and representation options. The first candidate should use default
  primitive accessors and construction, prove that neither the value nor
  identity escapes, and keep Rust layout internal to the region.
  [Source pins and licenses](UPSTREAM-SOURCES.md)

## 2026-12-05: native reachability, stable copying, and startup

- **Reuse.** OpenJDK `6c48f4ed`, `com/sun/tools/javac/api/JavacTaskImpl.java`
  378–420, enters the compilation units together before attribution.
  `JavacTrees.java` 302–343 maps attributed elements to declaration paths.
  RJC uses those paths for multi-file dependency discovery, overload identity,
  source diagnostics, and Rust names for helper methods. An unselected source
  is outside the native graph. Skipping JVM class initialization is permitted
  only inside the current field-free and initializer-free class subset.
- **Adapted for stable input.** OpenJDK `java/lang/foreign/MemorySegment.java`
  1553–1570 defines the byte copy as a copy with `JAVA_BYTE` element layouts.
  `jdk/internal/foreign/AbstractMemorySegmentImpl.java` 604–634 validates the
  segments and calls `ScopedMemoryAccess.copyMemory` for the matching byte
  order. This contract does not promise ordered Java `int` reads in the presence
  of concurrent writers. The explicit bulk path requires a stable input.
- **Incompatible with the unrestricted array workload.** OpenJDK
  `java/lang/foreign/Linker.java` 895–923 restricts critical downcalls to
  extremely short, non-callback work. `jdk/internal/foreign/abi/CallingSequence.java`
  191–197 disables the normal transition for critical calls, and the Windows
  x64 `CallArranger.java` 88–93 passes the heap-access choice into the ABI
  arrangers. An array reduction of caller-controlled length cannot meet that
  contract. A bounded prototype still needs a duration bound, proof of
  stable aliasing, and GC stress evidence.
- **Pending standalone execution.** Pinned rustc
  `compiler/rustc_session/src/config.rs` 2988–2999 maps `--crate-type=bin`
  to an executable. `compiler/rustc_codegen_ssa/src/back/link.rs` 1732–1740
  selects the executable link form. RJC can reuse this pipeline once it can
  lower an independent program entry and its reachable library calls.
  The current JAR facade relies on JVM class initialization and Java
  exception behavior, which a standalone entry must account for explicitly.
- **Pending native placement.** Rust `f8297e351`, `library/alloc/src/vec/mod.rs`
  1478–1480 and 3280–3283 expose fallible capacity reservation and initialization.
  They are candidates for a non-escaping primitive allocation. The lowering
  must account for Java negative lengths, allocation failure, bounds, aliasing,
  and escape before selecting the representation. No allocator or cache code
  is copied from upstream. [Source pins and licenses](UPSTREAM-SOURCES.md)

## 2026-12-05: shared native ABI and batched call graphs

Rust `f8297e351`, `library/core/src/slice/raw.rs` 13–34 and 124 onward,
requires a single live, aligned, initialized allocation and excludes
mutation for the shared borrow. The generated shim keeps the empty case
separate. OpenJDK `6c48f4ed`, `java/lang/foreign/MemorySegment.java` 2560–2604
and `jdk/internal/foreign/AbstractMemorySegmentImpl.java` 664–688, route the
array-copy API through native bulk moves. The packaged bridge uses Java
element reads and confined native writes so its read order follows the
original single traversal. Java owns the scratch allocation through the
downcall. Rust does not retain the pointer.

Rust `library/core/src/num/int_macros.rs` 2138–2160 delegates
`wrapping_div` to `overflowing_div` and documents a panic for zero. The Java
translator requires a nonzero literal divisor before emitting this operation.
The remaining expression and call semantics use attributed javac symbols.
RJC reuses these APIs without copying upstream code. Pins and licenses are
in [Upstream sources](UPSTREAM-SOURCES.md).

## 2026-12-05: native targets, bindings and JAR distribution

The pinned rustc `f8297e351` lists all six selected triples. Source
`compiler/rustc_target/src/spec/base/windows_msvc.rs` 12–13 selects DLL/EXE
suffixes, `base/apple/mod.rs` 122–141 selects the Darwin linker and dylib
suffix, and `spec/mod.rs` 2475–2497 records generic GNU linker and SO
defaults. RJC reuses rustc target selection, resolves the pinned rustup
toolchain and preflights target std. Windows ARM64 failed preflight locally
because std for that target was absent. No linker or execution evidence was
inferred from recognition of the triple.

Pinned OpenJDK `6c48f4ed` `java/lang/foreign/SymbolLookup.java` 329–362
loads a library through a path and associates it with an arena.
`sun/launcher/LauncherHelper.java` handles the `Enable-Native-Access`
manifest attribute at executable-JAR launch. The library lookup registers
unload on arena close. `jdk/internal/foreign/SharedSession.java` 70–85
rejects close while the scope is acquired. The packaged loader checks the
target entry's SHA-256 in the binding's file code source before loading and
uses a shared arena with a shutdown hook to unload the library before deleting
it. Windows JDK 22 and 25 executions, missing-target behavior, and corruption
rejection were exercised.
[Distribution details](NATIVE-JAR-DISTRIBUTION.md)

## 2026-12-05: checked array ABI, Vec lowering, and native calls

At pinned Rust `f8297e351`, `library/core/src/slice/raw.rs` 13–34 and
124–138 require one live initialized allocation, alignment and an `isize` byte
bound for a shared slice. OpenJDK `6c48f4ed` `java/lang/foreign/Linker.java`
629–637 describes retention and thread access at a downcall. The Java
`NativeIntKernel` binding owns and restricts the memory region. The generated
Rust shim checks representable length and address shape before borrowing it.
Tests cover null Java input, empty input, bounds, wrong-thread access,
use after close, and overflow. The pinned Java and Rust source licenses
remain in [Upstream sources](UPSTREAM-SOURCES.md).

Rust `library/alloc/src/vec/mod.rs` 459–464, 2571 onward and 4043 onward
define empty Vec, push, and destruction. The emitter validates a local
`RjcIntVector` try-with-resources body before generating `Vec::try_reserve_exact`,
push, and safe index access. The corresponding MIR shows drops on normal
and reserve-failure paths. A generated-source diagnostic probe demonstrated
rustc E0382 and Java method origin reporting. No Rust implementation source was
copied. Same-class scalar calls are attributed by symbol and checked for cycles
before emission. [Native contract and evidence](NATIVE-BACKEND-EXPERIMENT.md)

## 2026-12-05: reuse rustc through Java-to-Rust translation

The [native-backend experiment](NATIVE-BACKEND-EXPERIMENT.md#reuse-assessment)
records the pinned driver, provider, HIR, THIR, MIR, borrow-check, drop,
monomorphization, and codegen traces and their evidence limits.
The verified end-to-end reuse boundary is Rust source. RJC uses javac symbols
to validate a Java kernel before emitting wrapping operations and a shared slice.
Unmodified rustc 1.91.0 produced MIR, assembly, and native code. A scalar C
export was invoked from ordinary Java via FFM, with no pointer passed between
languages. The existing JVM compiler and its policy gates continue to run.
[Correctness and performance comparison](BENCHMARK-RESULTS.md#java-to-rust-sum-kernel-2026-12-05)

## 2026-12-05: primitive result storage and local scalar replacement

The Rust SHA and licenses remain recorded in [Upstream sources](UPSTREAM-SOURCES.md).
At rustc 1.91.0, `compiler/rustc_abi/src/layout.rs` 610–669 sizes variant
payloads, reserves niches only when invalid encodings are available, and checks
other variants against size and alignment. `tests/codegen-llvm/try_question_mark_nop.rs`
56–74 checks that a known `Result` path can lower to scalar aggregate operations.
The existing pinned platform probe measured an 8-byte tagged `Result<i32, Failure>`.
RJC uses that separation of variant and payload to test two JVM representations.

- For a proven private `Result.Ok`, the staged ASM rewrite verifies the producer,
  the reference's uses and the integer consumer. A direct cast observes the
  known variant. An immediate type pattern folds to its success edge. The
  original integer stays in scalar form, with no generic object to box. JVM
  differential tests verify overflow, division failure and its source line.
  Escapes, failure producers, handlers and a mismatched runtime stay outside
  this proof.
- For an escaping `IntResult.Ok`, a primitive payload field preserves the
  standard Java record surface and avoids an `Integer` object. Explicit
  `boxed()` performs the conversion at a generic boundary. The public
  `Result<Integer,E>` layout stays available for existing code.
- The bytecode experiment reuses pinned ASM 9.10.1 through the existing staged
  method-writer pattern. Methods outside the proof are copied through their
  original writer. No Rust or OpenJDK implementation code is reused.
  [Measurement setup and results](BENCHMARK-RESULTS.md)

## 2026-12-05: consuming calls and standard outcome library

The source pins remain rustc 1.91.0 (`f8297e351`) and OpenJDK 25+36
(`6c48f4ed`). The pinned source, licenses, and archive hashes are recorded in
[Upstream sources](UPSTREAM-SOURCES.md). These changes use original source
and Rust's design as a reference.

| Mechanism | Verified source and invariant | RJC adaptation and verification |
|---|---|---|
| By-value call consumption | `compiler/rustc_mir_build/src/builder/expr/into.rs` 368–410 lowers each argument with `as_local_call_operand`, registers moved operands and builds a call with separate return and unwind paths. `compiler/rustc_mir_dataflow/src/move_paths/builder.rs` 458–473 visits argument operands and marks the destination initialized only on the normal edge. 520–530 gathers moves only for `Operand::Move`. | The pinned `tests/ui/liveness/liveness-move-call-arg.rs` directly reproduced E0382. RJC's versioned consuming runtime operation marks the caller place released. Tests cover live loans, stable aliases, exceptional reuse, and failed thread/borrow preconditions. RJC keeps a separate pre-entry edge for the resource still owned by the caller. |
| Variant-selective mapping | Rust `library/core/src/result.rs` 824–832 and 955–963 invoke the mapper on the selected branch and propagate the other payload. `library/core/src/option.rs` 1154–1162 maps present values and preserves absence. The upstream core tests are `library/coretests/tests/{result,option}.rs`. | Adopt sealed standard outcomes with equivalent branch selection and Java-specific rejection of null payloads. RJC tests verify callback selection, nullable conversion, and nominal result-use contracts. |
| Boxing and physical layout | OpenJDK `src/java.base/share/classes/java/util/Optional.java` 66–89, 126–129, 255–263 uses a shared empty value and nullable mapping. The RJC option initially exposes a distinct non-null present variant and an empty record. Rust enum layout is traced above and tested with the pinned layout probe. | The source audit identifies direct standard factories without claiming a verified allocation or callback effect. The escaping JVM probe and its boxed control isolate a 50% allocation increase versus primitive Java records for this workload. The Rust layout probe measured 8-byte tagged results and a 4-byte niche-bearing option. These are separate units and execution models. |

## 2026-12-05: Rust typed outcomes and Java result-use checking

The Rust paths below are relative to `rust-lang/rust` at `f8297e351a40c1439a467bbbb6879088047f50b3`.
OpenJDK paths are relative to `openjdk/jdk` at `6c48f4ed707bf0b15f9b6098de30db8aae6fa40f`.
Rust uses Apache-2.0 OR MIT for the inspected implementation. OpenJDK source
uses GPL-2.0 with its file-specific exceptions. RJC uses original checker code
and public javac APIs. [Pins and license details](UPSTREAM-SOURCES.md)

| Mechanism | Implementation and caller trace | Tests and RJC disposition |
|---|---|---|
| Result use | `library/core/src/result.rs` 541–560 defines the must-use `Ok`/`Err` enum. `compiler/rustc_lint/src/unused.rs` 98–153 examines semicolon statements and checks inferred type and function; 212–249 resolves function or method definitions, and `check_must_use_def` at 388 reads the declaration. | Pinned `tests/ui/lint/fn_must_use.rs` compiled directly and emitted warnings for discarded function, inherent method and trait method results. The RJC check adapts method declarations and nominal result types as opt-in compile errors. Full handling proof is open. |
| Typed propagation | `compiler/rustc_ast_lowering/src/expr.rs` 1936–2031 desugars `?` into a `Try::branch` match. The residual arm converts through `FromResidual` and breaks to a try scope or returns. `result.rs` 2150–2180 implements error conversion with `From<E>`; `option.rs` 2644–2673 uses an absent residual. | `tests/ui/try-trait/try-operator-expansion-hygiene.rs` compiled and ran with the pinned toolchain. It checks the binding of generated operations. Adapt this as typed control flow with cleanup, following Java exception and return semantics at the boundary. Propagation syntax and lowering are open. |
| Layout and representation | `compiler/rustc_abi/src/layout.rs` 585–714 tries to reserve invalid scalar values from the largest variant, checks size and alignment for the other variants, and requires a suitable ABI before reusing a scalar layout. | `tests/codegen-llvm/try_question_mark_nop.rs` checks both ordinary data-carrying variants and niche-bearing variants at LLVM IR level. Inspected test, LLVM harness unrun. JVM candidates include scalar/tagged private values and ordinary Java boundary objects. |
| Panic versus return | `library/core/src/panicking.rs` 52–74 constructs panic information and calls the panic handler. `Result` propagation above returns or breaks with a value. | Keep recoverable outcomes separate from unwinding or abort. A full panic runtime and cleanup comparison remains pending. |
| javac source checking and classfile contracts | `src/jdk.compiler/share/classes/com/sun/tools/javac/api/JavacTaskImpl.java` 398–437 attributes and flows trees before queuing for generation; 462–475 desugars and generates. `api/JavacTrees.java` 320–339 and 713–718 expose attributed elements/types. `comp/Attr.java` 3329–3366 resolves the functional descriptor and checks lambda results. `jvm/ClassWriter.java` 484–521 emits class-retained annotations in the runtime-invisible attribute. | Reuse the same task for RJC validation and emission. JVM tests cover direct discards, void adaptation, an overload, preserved exception behavior, and class-file annotations consumed from a compiled dependency. `test/langtools/tools/javac/lambda/FunctionalInterfaceConversionTest.java` remains an upstream harness case. |
| Java patterns | `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Flow.java` 712–738 and 751–781 assess switch exhaustiveness. `Division.java` uses record patterns and a sealed interface. | Reuse Java's own exhaustiveness check at the JVM source boundary. The RJC policy only checks result use. [JLS lambda target typing](https://docs.oracle.com/javase/specs/jls/se25/html/jls-15.html#jls-15.27.3) |

## 2026-12-05: policy attribution and local array scalar replacement

Source pins and license terms are recorded in [Upstream sources](UPSTREAM-SOURCES.md).
The Rust and OpenJDK archive hashes were rechecked. The ASM adapter uses published
APIs and all analysis and transformation code is original to RJC.

| Pinned source | Verified implementation and tests | Disposition |
|---|---|---|
| rustc 1.91.0 `compiler/rustc_borrowck/src/lib.rs` 336–347 and 410–444, `rustc_mir_dataflow/src/move_paths/builder.rs` 105–199 | The borrow checker gathers move paths before region inference. The builder walks projections and treats dereference through references or raw pointers as ineligible for move paths; fields and union paths follow separate rules. `tests/ui/structs-enums/struct-partial-move-1.rs` is an upstream projection case. | Adapt the separation of local identity, projections and program-point facts. RJC's whole-place strings have neither a typed projection path nor a general alias proof. Java fields and array elements need a separate identity proof. |
| rustc 1.91.0 `compiler/rustc_mir_transform/src/lib.rs` 601–627 and `elaborate_drops.rs` 53–90, 172–196, 278–336, 423–487 | Runtime lowering runs drop elaboration. The pass gathers paths for types needing drop, computes possible initialization and uninitialization, and selects destruction style before adding flags and applying a MIR patch. Drop bookkeeping includes return edges and unwind handling. Earlier direct runs of conditional-drop and drop-on-move cases are recorded below. The pinned Stage 2 Rust comparison passed again during this checkpoint. | Adapt for resources with verified destruction obligations. Default-initialized primitive array cells need no destructor or runtime drop flags. Java cleanup synthesis stays pending, including invocation failure and suppressed exceptions. |
| rustc 1.91.0 `compiler/rustc_mir_transform/src/dataflow_const_prop.rs` 42–87, 93–115, 161–190 and 412–458 | The pass tracks local/projection values in a lattice and separately applies replacements. Its state distinguishes unknown values from known constants. Its general dataflow and transformation are beyond the array pass. | Adapt analysis before mutation. The JVM experiment proves literal producers in one block, leaving general constant propagation and joins pending. |
| OpenJDK `jdk-25+36` `src/jdk.compiler/share/classes/com/sun/tools/javac/main/JavaCompiler.java` 939–968, 1018–1032, 1721–1765 and `jvm/Gen.java` 2032–2072 | javac processes source files together and calls generation after attribution, flow and desugaring. `genCode` calls the class writer; `visitNewArray` processes dimensions and initializers. RJC's cross-file policy regression exercises a marker on a class that references a sibling input. | Reuse javac attribution and emission. Apply narrow transformations to staged output and keep hierarchical policy discovery separate from the verifier. |
| OpenJDK `jdk-25+36` `src/hotspot/share/interpreter/interpreterRuntime.cpp` 229–233, `oops/typeArrayKlass.cpp` 82–98 and `gc/shared/memAllocator.cpp` 331–362; `opto/escape.cpp` 294–409 and `opto/macro.cpp` 1069–1118 | The interpreter's primitive-array path dispatches into heap allocation and initialization. C2 checks escape and additional scalar-replaceability conditions before attempting allocation removal. `test/hotspot/jtreg/compiler/escapeAnalysis/TestEliminateAllocation.java` and `TestEscapeThroughInvoke.java` cover optimization and escape paths; prior direct runs are recorded below. The RJC run measured both interpreted and warmed allocations. | Reuse JVM heap semantics by default. RJC can prove a small bytecode subset itself, under an opt-in contract for allocation failure and observability. |
| ASM 9.10.1, `org/objectweb/asm/ClassReader.java` 1353–1383, 1510–1518 and 2647–2665; `ClassWriter.java` 457–468; `MethodWriter.java` 1546–1585 and 2186–2189; tree `MethodNode.java` 658–770 | A reader-provided writer retains original method attribute bytes when handed its own compatible method visitor; a transformed tree emits the replacement stream and its limits through `accept`. RJC validates class loading with `-Xverify:all` and compares untouched classes byte-for-byte. ASM's upstream harness was not run. | Reuse ASM as a compiler dependency on JDK 22. The standardized JDK `ClassFile` API implementation invokes `DirectMethodBuilder.transformCode` (129–136), but that API is final from JDK 24. Keep that adapter comparison pending. |

The target release is now consistent across discovery, audit, strict validation,
CFG lowering and generation. OpenJDK's `JavacTrees.getElement(TreePath)` at
`jdk.compiler/share/classes/com/sun/tools/javac/api/JavacTrees.java` 320–351
extracts a declaration symbol with attribution when required. The policy origin
uses that declaration for marker diagnostics. The release regression relies on
`List.getFirst()` resolving at 21 and failing at 17.

The existing ownership graph uses whole-place operations and keeps CFG edges
separate from source symbols. Its primary consumers are diagnostics and the strict
gate. A name match or a flat allocation inventory cannot establish ordinary Java
array uniqueness. The new proof accounts for the only allocation, its local slot,
each reference producer and consumer, and each constant-index cell before
rewriting. Reading an unwritten cell yields JVM default zero. Dynamic indexing,
reference uses outside a cell access, exception handlers and frame-bearing control
flow fall outside the proof. Dividing integers still happens in source order and can
still fail at the original source line.

The proof is limited to fresh allocations in one JVM block. It does not establish
shared/exclusive borrow lifetimes, cross-method transfer or a general cleanup rule.
Typed places, region inference, call effects, closures and async remain pending.
See [architecture decision D-2026-12-05-03](ARCHITECTURE.md#d-2026-12-05-03--early-jvm-optimization-and-proof-boundary).

## 2026-12-05: independent compiler policies (RJC decision, not upstream finding)

The user reaffirmed ordinary Java as the optimization input and required safety,
memory and optimization policies to be independently selectable. This is a
product-direction decision, not a result from rustc/OpenJDK source research. The
CLI now accepts `--safety`, `--memory managed|deterministic`, and
`--optimization off` (`--policy` remains an alias); unsupported optimization
presets fail rather than silently becoming no-ops. Deterministic memory rejects
all current source-inventory allocation/effect findings and requires the existing
strict verified subset. That subset is intentionally narrow and does not prove
general Java or JVM-internal allocation freedom. Hierarchical policy resolution,
call-graph effect propagation and optimization passes are still pending.

## 2026-12-05: growable integer vector

Pinned Rust 1.91.0 `library/alloc/src/vec/mod.rs` lines 2571–2573 delegates
`push` to `push_mut`; `library/alloc/src/raw_vec/mod.rs` lines 162–169 selects a
four-element minimum for moderate element sizes, and lines 635–663 computes the
required capacity, doubles the previous capacity and grows storage. RJC adapts
that growth policy for `int` values using checked FFM segments and a confined
arena; it does not copy rustc or claim `Vec<T>` compatibility. RJC `pop()` throws
on empty rather than returning Rust `Option`. Allocation, copying and cleanup use
the public OpenJDK FFM API; source references for confined arenas and segment
lifetime are recorded in the Stage 0 audit. Runtime tests cover growth, bounds,
overflow, cleanup, wrong-thread use and randomized comparison with a Java list.

- D047 (implemented): `RjcIntVector` owns its native storage, preserves values on
  growth, checks logical bounds and requires explicit closure. No view or general
  ownership inference is exposed. A Java example runs through Gradle.
- Benchmarks: matched 256-element append/sum workloads compare reused and growing
  RJC, Java-array and Rust-vector implementations. The short runs, raw data and
  limitations are recorded in `docs/BENCHMARK-RESULTS.md`; no speedup is claimed.

### Vector slices and disjoint mutable splits

Rust 1.91.0 `library/alloc/src/vec/mod.rs` lines 1657–1665 and 1689–1697 exposes
shared and mutable slices restricted to initialized elements; `library/core/src/slice/mod.rs`
lines 2186–2193 checks a split point before constructing disjoint mutable slices.
RJC adapts these semantics with checked indices and explicit, confined leases; it
does not copy the underlying pointer operations. The vector refuses direct access,
growth or closure while slices are live. A split retains its exclusive lease until
both halves close. Runtime tests cover overlaps, mutability, empty and invalid
ranges, independently closed halves, exceptional exits and wrong-thread closure.

- D048 (implemented runtime subset): provide shared/mutable vector slices and a
  checked disjoint mutable split. Nested vector reborrows were added in D050. The example runs the split through
  standard Java. JMH was rerun after the added checks; results and raw data are in
  `docs/BENCHMARK-RESULTS.md` and do not time slice creation.

- D049 (in progress): the read-only Java ownership frontend recognizes selected
  vector construction, access, mutation and slice operations. It represents a
  mutable split as one exclusive loan covering both halves and tracks direct
  half reads/writes; independently closing or escaping a half remains unresolved.
  A distinct exclusive-read operation reflects the runtime's conservative rule
  that even owner reads are blocked while a slice is live. Tests exercise shared
  slices, grouped splits, read-only parameters and unresolved half closure. The
  checker still fails closed and does not establish complete Java ownership safety.

- D050 (implemented runtime subset): vector slices support checked nested
  reborrows; parents are suspended until children close, and children of the two
  disjoint split halves can coexist. `Split.close` attempts both halves and
  preserves multiple cleanup failures. Tests cover mutation rules, bounds,
  nested exception cleanup, retry after failed close and wrong-thread access.
  The Java frontend lowers selected reborrows using the existing parent-loan IR;
  the grouped split model is conservative across its two halves. Rust place and
  reborrow source references are recorded in D045 and D048.

- D051 (implemented runtime subset): `RjcIntVector.extendFrom` and `copyInto`
  transfer checked ranges between Java arrays and owned vector storage. Rust 1.91.0
  `library/alloc/src/vec/mod.rs` lines 3309–3312 delegates `extend_from_slice`;
  `vec/spec_extend.rs` lines 54–62 specializes copied slice elements. OpenJDK
  `java/lang/foreign/MemorySegment.java` lines 1468–1478 and 1581–1595 describes
  array-backed segments and checked segment copy. Tests cover offsets, growth,
  empty transfers, invalid ranges, active borrows and randomized integer values.
  Java array wrappers remain managed and no allocation-free claim is made.

- D052 (benchmark): added matched array-copy/sum workloads for Java arrays, RJC
  `extendFrom` and Rust `Vec::extend_from_slice`. Short JMH and Criterion runs,
  raw samples and limitations are in `docs/BENCHMARK-RESULTS.md`. Different
  harnesses, wide JMH intervals and uninspected generated code prevent a performance
  parity or cross-language claim. Source references for bulk extension are in D051.

- D053 (implemented runtime subset): add checked `insert`, `remove` and `truncate`
  operations, with vector mutation rejected during a live slice borrow. Rust
  1.91.0 `library/alloc/src/vec/mod.rs` lines 2098–2108, 2194–2218 and 1620–1633
  cover the corresponding operations; OpenJDK `MemorySegment.java` lines 1549–1559
  specifies overlap-safe copying. Tests cover order, boundaries, borrow conflicts,
  randomized Java-list comparison and source-level mutation diagnostics. These
  operations have not been benchmarked.

- D054 (implemented frontend subset): selected vector-to-array transfers lower to
  the appropriate vector read or write access, so active slice conflicts are
  diagnosed. Managed array effects and possible wrapper allocation remain unknown;
  tests verify these unresolved effects are retained alongside borrow diagnostics.

- D055 (implemented whole-place IR): explicit `Initialize` restores ownership of
  a tracked place after its previous value was transferred or released. It rejects
  a potentially live owner, a conflicting loan or read-only input and preserves
  conservative branch and exceptional-path state. Rust 1.91.0
  `compiler/rustc_borrowck/src/lib.rs` lines 2218–2228 permits assignment to an
  uninitialized whole local; `compiler/rustc_mir_dataflow/src/impls/initialized.rs`
  lines 333–352 tracks present/absent initialization effects. The caller and
  partial-place rules require further audit; `tests/ui/borrowck/borrowck-reinit.rs`
  is a source test entry point. RJC unit tests cover transfer, branches, live
  borrows and exceptional paths, with separate pinned-rustc fixtures. This is not
  Java assignment lowering, partial initialization, or automatic destruction.

- D056 (implemented executable subset): Stage 1 accepts explicit allocation into
  a moved or released buffer binding, lowers it to a fresh JVM local and emits
  `Initialize` plus unresolved allocation evidence in its IR. A live binding cannot
  be overwritten. Moved source locals are cleared and each allocation has its own
  cleanup slot, retaining reverse allocation-slot cleanup on exceptions. Tests
  exercise class verification, output, rejection, IR import and exceptional cleanup.
  Rust source for initialized-place tracking is in D055; Rust 1.91.0
  `compiler/rustc_mir_transform/src/elaborate_drops.rs` lines 21–30 describes
  drop flags for possibly uninitialized places, and lines 60–83 computes the
  initialization data. RJC's generated cleanup is a restricted adaptation, not
  rustc drop elaboration. General Java assignment and inferred cleanup remain pending.

- D057 (implemented Java frontend subset): when an owner local was declared with
  a recognized resource constructor, subsequent assignment of another recognized
  construction lowers to `Initialize`. The analyzer reports an overwrite if the
  old ownership may still be active, and clears moved/released state only after
  initialization. Tests cover explicit close followed by construction and live
  overwrite. Exceptional construction remains represented conservatively; alias
  and arbitrary Java assignment effects remain unresolved, and the mandatory
  incomplete-coverage diagnostic is unchanged. Rust initialization references
  are recorded in D055.

- D058 (implemented ownership IR and Java graph subset): `Declare` introduces a
  tracked but uninitialized whole place; `Initialize` supplies its value. Java
  resource locals declared without initializers now lower this way, including
  separate constructor assignments on alternative branches. The analyzer retains
  uninitialized state when a branch or exceptional path skips initialization.
  Rust 1.91.0 `compiler/rustc_mir_dataflow/src/impls/initialized.rs` lines
  102–137 and 192–227 describes the maybe-initialized and maybe-uninitialized
  analyses and their relationship at control-flow joins and drops. RJC tests cover
  both branch outcomes, missing initialization and an exception before assignment;
  pinned-rustc fixtures cover the corresponding branch-initialization distinction.
  Partial places, Java alias rebinding and generated cleanup remain unresolved.

- D059 (implemented Java graph correction): a bare tracked local declaration no
  longer has an invented exception edge; a constructor initialization still has
  one. OpenJDK 25 `src/jdk.compiler/share/classes/com/sun/tools/javac/jvm/Gen.java`
  lines 1056–1063 generates an initializer expression only when one exists.
  Rust 1.91.0 `compiler/rustc_borrowck/src/lib.rs` line 844 treats `StorageLive`
  as having no borrow-check transfer effect. A frontend regression test checks
  both the declaration and constructor edges. This does not prove arbitrary
  declarations or operations exception-free.

- D060 (implemented executable ownership subset): explicit `target = move(source)`
  transfers a buffer into an existing moved or released binding. The `TransferInto`
  IR operation checks ownership of the source, live destination, read-only inputs,
  and conflicting loans. Generated code clears the old source slot and maintains
  the existing cleanup-slot ordering. Rust 1.91.0 `compiler/rustc_borrowck/src/lib.rs`
  lines 2218–2228 describes assignment to an uninitialized place; initialization
  dataflow and move sources are recorded in D055 and D058. Pinned-rustc fixtures
  cover move into a prior binding and moving a borrowed value; RJC compiler and
  IR tests cover the accepted and rejected subset. Rust permits assignment over a
  live owned value with drop behavior; RJC rejects that case until cleanup semantics
  are modeled. This does not change Java reference assignment.

- D061 (implemented Java runtime and frontend subset): `RjcOwnedBuffer` exposes
  an explicitly owned, confined buffer handle. `move()` creates a new handle and
  invalidates the previous handle, including its Java aliases. Shared/exclusive
  views delegate to the checked buffer and must close before a move or owner close.
  Java try-with-resources supplies cleanup. Tests cover alias invalidation, borrow
  conflicts, exception cleanup and wrong-thread access. The Java graph recognizes
  selected constructors, moves, views and accesses, while retaining the incomplete
  coverage marker and unresolved wrapper allocation. Pinned Rust 1.91.0
  `library/core/src/mem/mod.rs` lines 876–892 shows replacement moving out a value
  before writing its replacement; `library/core/src/cell.rs` lines 1025–1045 and
  1120–1138 obtains checked shared/exclusive guards; `library/alloc/src/boxed.rs`
  lines 1656–1666 describes owned allocation cleanup. These are adaptable ideas,
  not equivalent Java or Rust semantics; the RJC handle uses runtime checks,
  managed wrapper allocations and explicit cleanup. Rust source is MIT OR
  Apache-2.0; no source was copied. Full Java strict compilation remains pending.

- D062 (benchmark): added JMH cases for checked owner access, one-operation
  exclusive borrows, and moving an owner, alongside existing array and buffer
  access cases. A short GC-profiled run observed 24 B per moved handle in this
  fixture. The data and limitations are in `docs/BENCHMARK-RESULTS.md`; no
  universal allocation or performance claim follows, and Rust moves were not
  measured with an equivalent harness.

- D063 (implemented source-unit audit): enumerate explicit source method and
  constructor bodies, including overloads and nested classes, and run the existing
  ownership graph on each. An explicit unit-level unresolved finding covers field
  initializers, implicit members, external bodies, lambdas and class loading; the
  audit always exits nonzero and cannot certify a class. OpenJDK 25
  `src/jdk.compiler/share/classes/com/sun/source/util/TreeScanner.java` lines
  196–225 traverses class members and method bodies, while
  `com/sun/tools/javac/jvm/Gen.java` lines 2464–2480 normalizes and generates
  class definitions. Tests cover overloads, explicit constructors, nested methods,
  ownership errors, and the fail-closed empty-method case. This is an audit, not
  interprocedural ownership, a strict compilation gate, or proof of loaded code.

- D064 (implemented unit audit diagnostics): report source locations for fields,
  field initializers, static and instance initializer blocks, bodyless methods,
  lambdas and method references. Their effects remain unresolved; no diagnostic
  implies a particular operation allocates or violates ownership. OpenJDK 25
  `src/jdk.compiler/share/classes/com/sun/source/util/TreeScanner.java` lines
  196–225, 238–245, 270–271 and 646–648 traverses these respective source-tree
  constructs. Tests assert line numbers for fields, initializer blocks,
  unavailable method bodies and lambda captures; implicit and transformed code
  remain covered only by the unit-wide incomplete marker.

- D065 (implemented Java expression subset): selected buffer/vector constructors,
  accesses, split bounds and array-transfer indices accept side-effect-free
  primitive local expressions, retaining the existing access, loan and allocation
  findings. Mutating arguments, calls, division and other unmodeled expressions
  remain unresolved; borrow mutability still requires a boolean literal. OpenJDK
  25 `src/jdk.compiler/share/classes/com/sun/tools/javac/jvm/Gen.java` lines
  882–885 and 1913–1922 evaluates arguments in order. Rust 1.91.0
  `compiler/rustc_borrowck/src/lib.rs` lines 914–920 checks the call operand and
  each argument before the destination. RJC does not yet lower general argument
  effects or model this complete ordering. Tests cover primitive arithmetic,
  active borrow conflict, use after release and an unresolved increment argument.

- D066 (implemented Java frontend subset): assignment of an explicit
  `RjcOwnedBuffer.move()` into an existing tracked local lowers to `TransferInto`
  and records the unresolved moved-handle allocation. It diagnoses a live
  destination, a borrowed source and subsequent use of the moved source. Runtime
  and frontend tests cover reassignment after closure and conflict cases. Rust
  1.91.0 `compiler/rustc_borrowck/src/lib.rs` lines 803–807 checks the right-hand
  side before mutating the assigned place; `library/core/src/mem/mod.rs` lines
  876–892 is the replacement reference in D061. Java assignment itself is not
  treated as a move; only this explicit, symbol-resolved method is recognized.
  Rebinding aliases, field targets, loaded implementation identity, automatic
  cleanup and general Java strict compilation remain unresolved.

- D067 (implemented Java cleanup analysis subset): `CloseIfOwned` represents
  `RjcOwnedBuffer.close()` and its try-with-resources cleanup, including the
  runtime's no-op close after a handle is moved. It preserves the destination's
  ownership while checking live borrows and uninitialized or read-only inputs.
  Runtime close behavior is in `runtime/src/main/java/dev/rjc/runtime/RjcOwnedBuffer.java`;
  OpenJDK 25 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Lower.java`
  lines 1555–1559 and 1579–1581 describes resource close and exception handling.
  Rust 1.91.0 `compiler/rustc_mir_transform/src/elaborate_drops.rs` lines 21–30
  describes conditional drops for initialized places. RJC tests cover moved
  handles, aliases, live loans and uninitialized places. Close failures still
  have conservative exceptional paths; general drop insertion and Java alias
  analysis remain unresolved, and this does not establish strict-mode safety.

- D068 (ownership dataflow correction): track possibly never-initialized places
  independently from possibly moved and released places. Previously, joining an
  uninitialized path with a released path could hide the uninitialized state.
  Access, borrow and conditional cleanup now report it after that join. Rust
  1.91.0 `compiler/rustc_mir_dataflow/src/impls/initialized.rs` lines 192–227
  describes tracking places that may be uninitialized across control flow. An IR
  regression test covers all three operations at the mixed-state join. This fix
  does not establish path correlation, partial-place tracking or whole-Java safety.

- D069 (implemented Java alias subset): locals declared without initializers and
  assigned once from a stable tracked owner or view now share that source's owner
  or loan state. Tests check use after move through an owner alias, input contract
  preservation, use after closing through a view alias, and rejection of the
  unsupported repeated-assignment case. OpenJDK 25
  `src/jdk.compiler/share/classes/com/sun/tools/javac/jvm/Gen.java` lines
  2080–2082 evaluates the left and right sides of assignment; the reference
  assignment is not modeled as a move. Rust 1.91.0
  `compiler/rustc_borrowck/src/places_conflict.rs` lines 65–71 explains the
  conservative overlap choice when aliasing is uncertain. General flow-sensitive
  alias rebinding, fields, escapes and interprocedural aliases remain unresolved.

- D070 (implemented Java runtime and frontend subset): `RjcOwnedBuffer.View`
  supports checked nested reborrows through the existing `RjcBuffer.View` guard.
  Parent views remain suspended until children close; all nested views count
  against owner movement and cleanup. The source frontend lowers selected nested
  calls to `Reborrow`. Tests cover conflicting access, shared children, exclusive
  mutation, exception cleanup and wrong-thread access. Pinned Rust 1.91.0
  `library/core/src/cell.rs` lines 1120–1138 obtains a checked exclusive guard;
  `compiler/rustc_borrowck/src/borrowck_errors.rs` lines 160–169 and 192–201
  defines conflicting-reborrow diagnostics. Separate rustc fixtures exercise a
  valid nested reborrow and a parent-write conflict. Java's explicit runtime
  guard and closure semantics are more restrictive than Rust NLL, not an
  implementation of general Rust lifetimes. Rust source is MIT OR Apache-2.0;
  no code was copied.

Last updated: 2026-12-05. Source inspection began after reading every repository
document. This ledger separates verified source observations from design proposals.
The workspace Git repository is present. Git's partial-clone blob fetch failed, so
full release archives were downloaded instead; archive hashes and resolved commits
are recorded below.

## Pinned primary source audit

| Repository / revision / license | Source, symbols and verified behavior | Callers, invariants and tests | RJC disposition |
|---|---|---|---|
| rust-lang/rust, tag `1.91.0`; Apache-2.0 OR MIT (file-specific exceptions exist) | `compiler/rustc_mir_transform/src/lib.rs` lines 601-627 registers `ElaborateDrops` in runtime lowering, after post-analysis normalization and before drop-recursion linting / packed-drop move insertion. `elaborate_drops.rs` lines 49-90: `run_pass` filters move data by `needs_drop`, runs maybe-initialized and maybe-uninitialized analyses to fixpoint, builds drop flags, elaborates and applies a `MirPatch`. `ElaborateDropsCtxt::elaborate_drops` begins at line 337. | Inspected tests: `tests/mir-opt/issue_41110.*.ElaborateDrops.panic-{unwind,abort}.diff`, `tests/mir-opt/box_partial_move.maybe_move.ElaborateDrops.diff`; UI tests `tests/ui/drop/conditional-drop-10734.rs`, `drop-once-on-move.rs`, `drop-scope-exit.rs`. Not run locally; rustc compiler test harness/bootstrap was not run. | Adaptable: model path-sensitive drop state in RJC IR and elaborate cleanup after ownership analysis. Preserve Java `finally`, try-with-resources and exception edges. No code copied. |
| rust-lang/rust, tag `1.91.0`; Apache-2.0 OR MIT, exceptions by file | `compiler/rustc_borrowck/src/lib.rs` lines 112-138 registers and implements the `mir_borrowck` query; it reads promoted MIR and invokes `BorrowCheckRootCtxt::do_mir_borrowck`. `root_cx.rs` line 240 implements that entry. `dataflow.rs` lines 15-57 composes borrow, maybe-uninitialized, and ever-initialized analyses; lines 191-258 walk CFG successors to find locations where region constraints end a borrow. | Caller: `compiler/rustc_interface/src/passes.rs` line 1095 calls `tcx.ensure_ok().mir_borrowck(def_id)`. Inspected UI fixtures: `tests/ui/borrowck/borrowck-and-init.rs`, `borrowck-access-permissions.rs`, `borrowck-borrow-from-temporary.rs`, and `borrowck-reborrow-from-mut.rs`. Not run locally. | Adaptable as CFG dataflow; RJC needs explicit contracts at Java field, alias, reflection and unknown-call boundaries. Prototype remains straight-line only. |
| openjdk/jdk, tag `jdk-25+36`; GPL-2.0-only; Classpath exception applies only where the individual source header says so | `src/java.base/share/classes/java/lang/classfile/ClassFile.java` lines 68-80 declares the API and `of()`; lines 555-572 expose `build`. Internal `jdk/internal/classfile/impl/ClassFileImpl.java` lines 45 and 139 implement the API. OpenJDK build caller `make/langtools/src/classes/build/tools/symbolgenerator/CreateSymbols.java` lines 806-817 emits class bytes with `ClassFile.of().build(...)`. HotSpot `src/hotspot/share/opto/escape.cpp` lines 104-123 enters connection-graph escape analysis; lines 131-177 build graph and track non-escaping allocations. Caller in `src/hotspot/share/opto/compile.cpp` line 2417. | Inspected tests: `test/jdk/jdk/classfile/WriteTest.java` (`testJavapWrite`, `testPrimitiveWrite`) and `VerifierSelfTest.java` (`testVerify`, `testFailed`); C2 tests `test/hotspot/jtreg/compiler/escapeAnalysis/TestEliminateAllocation.java` and `TestEscapeThroughInvoke.java`. Not run locally. | Reuse JDK ClassFile API without copying for a later backend comparison; current prototype delegates to `javac`. Adapt escape-analysis ideas only where semantic contracts match; HotSpot remains authoritative. |
| openjdk/jdk, tag `jdk-25+36`; GPL-2.0-only with file-specific Classpath Exception for `Arena.java` and implementation files as marked | Public `Arena.java` lines 256-260 routes `ofConfined`; `jdk/internal/foreign/ArenaImpl.java` lines 46-56 delegates `close` and allocation to a session. `SegmentFactories.java` lines 179-230 allocates native memory and registers cleanup (`Unsafe` is encapsulated inside the JDK implementation); line 247 contains the allocation primitive. `ConfinedSession` implements scope/owner-thread rules. | Inspected tests: `test/jdk/java/foreign/TestScopedOperations.java`, `TestScope.java` (including `testZeroedOfConfined`), and `TestConcurrentClose.java`. Not run locally. | Adaptable for explicitly owned native payloads, not arbitrary Java objects. FFM provides runtime bounds/liveness and thread-access checks; RJC's compile-time proof is separate. Wrappers remain managed JVM objects. |

### Source checkout and line-index status

Source archives are present locally with resolved commit hashes and SHA-256 checks
in `research/upstream/README.md`. `rg -n` was used on both extracted trees to record
the paths, line ranges, callers and test names above. Test cases have been inspected
but not run under the upstream harness. Rust compiler bootstrap tests and OpenJDK
jtreg require separate build setups and remain pending. Rust submodules and other
supporting projects remain separate sources in the queue.

## Supporting-project survey queue

No supporting implementation has yet been copied or treated as verified. Each is
kept visible for follow-up rather than silently excluded.

| Project/mechanism | Initial disposition | Needed evidence |
|---|---|---|
| LLVM / rustc_codegen_llvm | Pending | Rust codegen caller chain, LLVM license and optimization tests |
| Rust `alloc`, `core::ptr`, allocators, `Drop` | Pending | allocator APIs, safety invariants, drop glue and tests |
| Rust async lowering, `Future`/`Pin`/`Waker`, Tokio, futures-rs | Pending | coroutine transform, cancellation, executor scheduling, wake races and tests |
| Rust atomics, `Send`/`Sync`, std locks/channels, Crossbeam | Pending | memory-ordering and transfer contracts, loom/Miri tests |
| Rust specialization/monomorphization, traits, variance, interior mutability, panic/unwind | Pending | separate source audits and Java semantic constraints |
| javac, ASM, Byte Buddy | Pending | compare frontend reuse and classfile generation, licenses, verifier tests |
| Graal/JVMCI, HotSpot C1/C2, OpenJ9 | Pending | actual optimization phases, integration constraints and differential tests |
| Java FFM, direct buffers, Cleaner | Adaptable candidate | compare lifetime, cleanup, bounds and wrapper allocations on supported JDKs |
| Agrona, fastutil, JCTools, Chronicle Bytes | Pending | layout, concurrency, allocation and license inspection |
| Checker Framework, JMH, JOL, JFR, Criterion | Pending | analysis/measurement support and test protocols |
| Fabric Loader, SpongePowered Mixin | Pending; outside compiler core | transformed-class timing, loader boundaries, tests and licenses |
| Horizon, RustCraft | Pending identification | exact repositories and licenses are not established |

## Verified observations vs hypotheses

**Verified:** Rust has a MIR drop-elaboration pass distinct from type drop
requirements; C2 escape analysis runs in HotSpot; OpenJDK's own build tooling uses
the JDK ClassFile API; FFM exposes scoped native memory with explicit Arena close.
The workspace has JDK 25.0.3 with `java` and `javac`, Python 3.12, and a Git
repository.

The verified local tools are Temurin OpenJDK/javac 25.0.3+9, rustc/cargo 1.94.1,
and Python 3.12.3. The source references are pinned separately to Rust tag 1.91.0
and OpenJDK tag jdk-25+36; the runtime actually tested is a later 25.0.3 update.
No third-party source implementation is copied into the tracked RJC source tree.

## Local source cache and build dependencies

Complete tracked-file source archives were downloaded into `research/upstream/` and
extracted there. Git ignore verification confirmed that both trees and both archives
are excluded from the RJC repository. The Rust archive SHA-256 is
`2ce409cbf48e9e41d83fbc1858931cf83129baacf982eafe65109d62843812c`; its tag commit is
`f8297e351a40c1439a467bbbb6879088047f50b3`. The OpenJDK archive SHA-256 is
`b54e6d4316c1b396d46cbce47924d65ae0d7ecd2cd54817cfc39fd9020434635`; its tag commit
is `6c48f4ed707bf0b15f9b6098de30db8aae6fa40f`. GitHub source archives omit separate
Rust git submodules (including LLVM); those stay visible in the supporting-source
queue. Windows could not materialize four Rust license symlinks, so their exact
target license files were copied in the extracted tree; original symlink entries
remain in the ignored tarball.

The Gradle Wrapper is pinned to 9.9.3; wrapper JAR SHA-256 verified as
`621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8`; distribution
SHA-256 is pinned in `gradle-wrapper.properties`. Official Gradle compatibility
documentation lists JDK 25 support from Gradle 9.1.0 onward. Dependencies are exact
versions: JUnit Jupiter 5.12.2 (EPL-2.0), JMH 1.37 (GPL-2.0 with its source-specific
Classpath Exception), and Criterion 0.8.2 (Apache-2.0 OR MIT). TestNG 7.10.2
(Apache-2.0, [upstream license](https://github.com/testng-team/testng/blob/master/LICENSE.txt))
was resolved only for the temporary OpenJDK test harness under ignored `build/`.
These are test/build dependencies; no third-party implementation source was copied
into RJC.

Verification: Gradle 9.9.3 `projects` and `check` succeeded; `check` ran the JUnit
runtime tests, compiled JMH fixtures, and ran positive/negative Stage 1 cases.
`:examples:compileBufferExample` succeeded and printed `123`. The installed Gradle
8.10.1 failed to initialize its Windows native library, so validation used the
project wrapper. JMH and Criterion measurements were later run; their raw data and
limitations are recorded in `docs/BENCHMARK-RESULTS.md`.

IDE configuration audit found IntelliJ's registered project SDK is `openjdk-22`,
while Gradle's prior default toolchain was 25. The default is now JDK 22 to match
the IDE and the FFM baseline; `rjcJavaVersion` remains overridable. IntelliJ is
explicitly set to use the Gradle wrapper and registered `openjdk-22` Gradle JVM.
The user reported IntelliJ's `KotlinBuildScript` script-base-class error and chose
the Groovy DSL. All project Kotlin DSL build files were converted to Groovy DSL;
the Gradle wrapper `check` and buffer example then passed. The IDE itself has not
yet been observed after a Gradle reload. A sandboxed wrapper invocation failed
because the sandbox denied Gradle's local daemon socket; rerunning with local
socket access succeeded.

### Selected upstream source tests (2026-12-04)

The exact Rust 1.91.0 toolchain (`rustc 1.91.0`, commit prefix `f8297e351`) was
installed under ignored `build/` and used directly on source tests from the pinned
Rust archive. `conditional-drop-10734.rs`, `drop-once-on-move.rs`, and
`drop-scope-exit.rs` compiled and ran successfully. `borrowck-and-init.rs` produced
the expected E0381 possibly-uninitialized diagnostic. `borrowck-access-permissions.rs`
produced six expected E0596 access-permission diagnostics. These were direct
compiler invocations; rustc's compiletest harness and golden stderr matching were
not run.

Selected OpenJDK tests from pinned `jdk-25+36` source also passed. `WriteTest.java`
ran 2 JUnit tests; `TestScopedOperations.java` ran 66 TestNG cases with native access
enabled. Temporary harness lives under ignored `build/upstream-jdk-tests/` and
resolves JUnit 5.12.2 and TestNG 7.10.2. `TestEliminateAllocation.java` and
`TestEscapeThroughInvoke.java` compiled and ran with their relevant VM flags on
Temurin JDK 25.0.3. `TestEscapeThroughInvoke` checks object identity through an
escaping call; `TestEliminateAllocation` completed but has no allocation-count
assertion. These tests used a later JDK update, not a build of the pinned `jdk-25+36`
tree. `jtreg` is not installed and the JDK source tree is not configured or built,
so the full jtreg suites remain unrun.

### Exploratory measurements

JMH and Criterion results, raw JSON/sample data, hardware and harness settings are
recorded in `docs/BENCHMARK-RESULTS.md` and `benchmarks/results/2026-12-04/`.
The literal constant write/read fixture was discarded after review because it could
be optimized away; the current rotating read/modify/write fixture avoids that
specific issue. Two one-fork JMH repeats still differed substantially in absolute
throughput, so no speed claim is made. Rust Criterion runs used Rust 1.94.1 and
1.91.0, respectively; their difference is not a controlled comparison. These
results do not meet the Stage 5 benchmark gate.

**Hypotheses:** a small RJC frontend can lower a deliberately restricted strict
ownership syntax to Java and use FFM for native integer payload storage. This does
not establish Java compatibility, allocation freedom, or general Rust-like safety.

**Still open:** deeper Rust ecosystem and supporting-project audits, full rustc
compiletest and OpenJDK jtreg runs, Rust submodule sources, frontend expansion,
native vs heap memory tradeoffs, and the supported JDK policy.

## Decision log

D055: Add an explicit whole-place initialization operation to the ownership IR.
It does not infer moves from Java assignment or replace a live resource; the
frontend remains fail-closed until identity, allocation and cleanup are modeled.

D056: Expose reinitialization in the existing explicit Stage 1 language before
attempting standard Java syntax. Preserve every allocation in a separate cleanup
slot and clear the source slot on transfer; do not infer a Java move.

D057: Lower only selected constructor reassignments in the read-only Java graph;
do not change Java execution or treat ordinary reference assignment as a move.

D058: Separate owner declaration from initialization so mutually exclusive
initializations share one tracked place while preserving conservative join state.

D059: Only omit the exception edge for the explicitly modeled declaration with
no initializer; preserve conservative exception edges for resource operations.

D060: Support explicit transfer into an existing empty place without treating
Java reference assignment as a move or silently discarding a live owner.

D061: Provide an opt-in checked Java owner handle and lower its selected operations
to existing ownership IR. Preserve Java assignment semantics and do not use the
incomplete graph as a compilation or safety proof.

D062: Measure handle movement and borrow overhead before proposing ownership
optimizations; retain the observed allocation and negative results.

D063: Audit all explicit method bodies in a source unit without treating their
individual graphs as evidence that unmodeled unit-level behavior is safe.

D064: Attach source locations to identifiable unresolved unit-level constructs,
while retaining the unconditional whole-unit coverage limitation.

D065: Recognize only already-supported pure primitive argument expressions;
retain unknown effects when argument evaluation is not modeled.

D066: Lower explicit owned-buffer moves into existing local places while
retaining allocation uncertainty and conservative transfer conflict checks.

D067: Represent the explicit runtime handle's idempotent cleanup separately from
ordinary owner release, retaining conservative cleanup-failure handling.

D068: Preserve possibly-uninitialized state independently at joins so a moved or
released path cannot mask an uninitialized path.

D069: Track separately declared, single-assignment aliases only when their
source binding is stable; leave other rebindings unresolved.

D070: Reuse checked buffer reborrow behavior for explicit Java owner views and
track the nested loans in the existing IR; retain runtime checks and confinement.

Stage 1 borrow syntax correction: the prototype previously inferred mutable kind
from the declaration when `.borrow()` was used, accidentally accepting a mutable
declaration with the readonly method. It now derives kind from the selected method
and rejects mismatches in both directions. Two negative fixtures cover the cases;
Stage 1 tests passed and the runtime test task was up-to-date. This prototype rule
does not establish Java or Rust borrow semantics.

Runtime close correction: pinned OpenJDK `ArenaImpl.java` lines 46–50 delegates
arena close to its session; `ConfinedSession.java` lines 74–75 checks validity
before closing, and `MemorySessionImpl.java` lines 199–215 checks thread/state.
RJC previously marked its wrapper closed before attempting arena close, so a
wrong-thread failure could block subsequent owner cleanup. It now reads the arena
scope's liveness and closes the arena before reporting it closed. A new test checks
wrong-thread failure, continued owner access, owner cleanup and idempotent close.
Constructor allocation/fill failures also close the newly created arena and retain
any cleanup failure as suppressed. Runtime and Stage 1 tests passed; forced native
allocation failure is not covered by the new test.
Borrow confinement follow-up: pinned OpenJDK `MemorySegment.java` line 599 exposes
`isAccessibleBy(Thread)` and `test/jdk/java/foreign/TestSegments.java` lines
245–246 checks confined versus shared access. Previously RJC allowed a foreign
thread to create a view or mutate its wrapper's closed state without touching the
segment. Borrow creation and view operations/close now check owner-thread access;
a test verifies rejection and continued owner access. Runtime and Stage 1 tests
passed. This does not provide runtime alias enforcement or general thread transfer.
Runtime borrow follow-up: pinned Rust 1.91.0 `library/core/src/cell.rs` lines
1025–1045 and 1120–1135 uses shared and exclusive runtime borrow guards, reporting
conflicts. The independent confined `RjcBuffer` now tracks active shared/exclusive
views, rejects conflicts and owner access/close during a borrow, and releases a
view's guard idempotently on the owner thread. The Stage 1 generator now hoists
views into cleanup resources, closing them before owners on exceptional paths.
Runtime tests exercise conflict and release behavior; an instrumented Stage 1
fixture checks view-before-owner cleanup after a body exception. Full Gradle check
passed (some tasks were up-to-date). This only covers this explicit buffer type,
does not implement Rust `RefCell`, and introduces runtime checks and wrapper state;
performance has not been measured. No Rust code copied.
The generated borrowed-view exception fixture now also runs with the real FFM
runtime before substituting the instrumented test double. It checks that the
expected bounds exception remains primary and no cleanup exception is suppressed;
the test double separately observes view-before-owner close order. Stage 1 tests
passed; the runtime test task was up-to-date. The test does not directly measure
native memory reclamation.
Runtime validation follow-up: OpenJDK `test/jdk/java/foreign/TestSegments.java`
lines 198–219 tests bounds failures. New RJC tests exercise an actual FFM bounds
exception through a mutable view, confirm try-with-resources releases the loan so
the owner can be used and closed, and reject use of a closed view after reborrow.
Runtime and Stage 1 tests passed. These are tests of the explicit buffer, not proof
of general Java alias or lifetime safety.
Generated cleanup order follow-up: pinned Rust `rustc_mir_build/src/builder/scope.rs`
lines 1115–1117 iterates scopes and their drops in reverse, and lines 1865 onward
construct scope cleanup from reverse drop iteration. The straight-line prototype's
generated `finally` now visits owner variables in reverse declaration order. A
fixture checks the generated order and executes an out-of-bounds exceptional path;
compiler and runtime tasks passed. It does not directly observe native deallocation
order or test a close operation that itself throws. Cleanup failure suppression,
full Rust drop ordering, branches, and partial initialization remain open.
Cleanup failure follow-up: pinned OpenJDK `javac/comp/Lower.java` lines 1537–1564
describes try-with-resources desugaring and suppression, and lines 1637–1651 build
the suppressed-exception call. The Stage 1 generator now uses Java
try-with-resources for owner cleanup and retains a body `RuntimeException` or
`Error` as primary if cleanup also fails. An instrumented test double verifies
reverse close attempts, two close failures and suppression under a body failure.
Compiler and runtime tasks passed (runtime tests were up-to-date). This covers the
prototype's unchecked failure paths, not full Rust unwinding or arbitrary Java.
An additional instrumented Stage 1 fixture exercises successful body execution
followed by two cleanup failures. It confirms reverse cleanup order, the first
cleanup failure as primary and the second as suppressed. The Stage 1 task passed.
The deliberately failing test double is used to exercise exception handling; it
is not a claim that the current arena implementation fails in that manner.

### Initial control-flow experiment

The combined experiment now tracks both possibly active and possibly absent loans.
An explicit end is rejected if a loan may be absent on any incoming path; tests
cover conditional creation and repeated ends. This conservative check prevents
the earlier experiment from silently accepting invalid explicit lifetime events.
It does not infer lifetimes or implement Rust's region analysis.

Exceptional-edge experiment: pinned Rust 1.91.0 `rustc_middle/src/mir/syntax.rs`
lines 680–687 and 791–827 represents unwind behavior on terminators, including
drop and call; lines 1041–1054 define cleanup targets. In
`rustc_mir_transform/src/elaborate_drops.rs` lines 98–121, dead unwind edges are
identified using initialization data. The standalone RJC experiment now supports
an explicit may-throw point that propagates its current state to a cleanup block;
normal execution continues independently. Tests cover state at the throw point,
outstanding loans and explicit loan end on cleanup. This is not automatic cleanup,
Java exception lowering, or Rust unwind equivalence. Tests passed with Gradle.
Follow-up tests place throw points both before and after an explicit ownership
transfer. Separate cleanup paths release the correct owner; a shared cleanup path
that assumes the transfer occurred reports a potentially uninitialized destination
and an outstanding source obligation. Compiler and Stage 1 tests passed. The graph
is hand-built; Java exception-edge inference remains pending.

Combined ownership experiment: Rust 1.91.0 `rustc_borrowck/src/lib.rs` lines
1184–1224 routes accesses through conflict checking; lines 1251–1331 distinguish
reads, reservations and writes against loan kinds. Independently written RJC
`OwnershipAnalysis` now checks moves, reads, writes and explicit loans together
on whole-place names with conservative union at joins. Tests cover moves during a
loan, shared reads, exclusive conflicts, branch joins and loops. This is not a port
of Rust's place conflict or lifetime logic; aliasing and two-phase loans remain
unmodeled. Compiler unit tests and Stage 1 fixtures passed.
Release follow-up: pinned `rustc_mir_transform/src/elaborate_drops.rs` lines
66–84 computes initialization state and prepares drop flags; lines 197–204 clear
flags. The independent experiment now tracks explicit whole-place release as a
possibly released state at joins and rejects release with an active loan, repeated
release, and later access or borrow. Tests cover branch joins and an exceptional
cleanup path after a move. This is not Rust drop elaboration, initialization
tracking, or automatic destruction. Compiler and Stage 1 tests passed.
Exit-obligation experiment: Rust's drop elaboration uses `MaybeInitializedPlaces`
at lines 64–71 and sets drop flags for initialization and arguments at lines
423–452. The independent RJC graph experiment now supports explicit `Own` and
terminal `Exit` operations, tracking possible outstanding whole-place obligations
across joins and explicitly modeled exceptional edges. An explicit move transfers
the obligation out of this modeled scope; it does not model a destination. Tests
cover conditional release, exceptional cleanup and missing cleanup. This is not
automatic destruction, reinitialization, destination tracking or a proof for
arbitrary Java. Compiler and Stage 1 tests passed.
Transfer follow-up: pinned Rust `rustc_mir_dataflow/src/move_paths/builder.rs`
lines 73–94 builds move-path entries and parent/child links. The RJC experiment
now has an explicit whole-place `Transfer` with a fresh destination, tracks the
destination's cleanup obligation, and rejects potentially absent sources, reused
destinations and active loans. Tests cover branch-dependent ownership, release of
the destination and loan conflicts. This does not implement Rust move paths,
partial moves, reinitialization or arbitrary aliasing. Compiler and Stage 1 tests
passed; no Rust code was copied.
Conditional initialization follow-up: pinned `rustc_mir_dataflow/src/impls/initialized.rs`
lines 102–138 and 192–228 separately track possibly initialized and possibly
uninitialized places. The RJC experiment now rejects access or borrowing of a
tracked owner that may not have been initialized, including a destination created
on only one branch. Tests also cover releasing the transferred destination on an
exceptional cleanup path. The representation remains whole-place and experimental;
compiler and Stage 1 tests passed.
Loan exit experiment: pinned `rustc_borrowck/src/dataflow.rs` lines 435–468
computes loans out of scope and removes them from the active dataflow state. The
RJC experimental IR instead requires explicit `End` operations and now reports
loans possibly active at explicit terminal exits, including exceptional exits.
Tests cover both branches ending a loan and one path leaving it active. This is a
conservative local rule, not Rust non-lexical lifetime inference or a model of
returning a borrow with a valid external lifetime. Compiler and Stage 1 tests passed.
Loan access follow-up: `rustc_borrowck/src/lib.rs` lines 1289–1295 distinguishes
reads against shared loans, and lines 1329–1363 handle write conflicts. The
independent RJC experiment now represents reads and writes through explicit loans,
rejects use after a possible end, and rejects writes through shared loans. Tests
cover shared/exclusive access and conditional endings. This does not model Rust
reborrows, projections or inferred lifetimes. Compiler and Stage 1 tests passed.
Repeated loan-site correction: pinned Rust `rustc_borrowck/src/borrow_set.rs`
lines 13–31 indexes loans by borrow site, while `tests/ui/borrowck/borrowck-lend-flow-loop.rs`
contains loop lifetime cases (not executed here). RJC's experimental set-based
model previously collapsed repeated live shared-loan instances at one site, so a
single end could hide an earlier instance. Both experimental analyses now reject
re-entering a loan site while its prior loan may still be active, including shared
loans. Re-entering after an end is accepted. Compiler and Stage 1 tests passed.
This is a conservative limitation of the prototype, not Rust-equivalent NLL.
Graph completeness follow-up: pinned `rustc_middle/src/mir/mod.rs` lines
1301–1310 and 1329–1339 document that completed MIR blocks must have terminators.
The experimental `analyzeComplete` entry point now reports reachable terminal
blocks lacking explicit `Exit`, including exceptional targets, while allowing
unreachable blocks and cycles. This detects missing modeled exits, not missing
exceptional edges: the frontend must still supply those edges. Compiler and Stage 1
tests passed.
Untracked-place follow-up: pinned `rustc_borrowck/src/lib.rs` lines 2200–2204
checks move-data lookup for local places. The experimental `analyzeComplete` now
reports reachable accesses, borrows and transfer sources that lack an explicit
`Own` or transfer destination in the graph. The older `analyze` entry point still
supports partial experiments and must not be treated as a complete safety check.
Tests cover tracked and untracked owners; compiler and Stage 1 tests passed. This
does not establish Java symbol identity or alias information.
Place identity follow-up: pinned Rust MIR `rustc_middle/src/mir/mod.rs` line 244
stores locals in an indexed declaration table. Until RJC has symbol identities,
`analyzeComplete` rejects multiple static introductions of the same place name,
including transfer destinations on separate branches. This is deliberately more
restrictive than Java assignment or Rust reinitialization; it prevents accidental
merging of distinct obligations and is not a permanent language rule. Compiler
tests and Stage 1 fixtures passed.
Unknown-effect experiment: pinned Rust MIR `rustc_middle/src/mir/syntax.rs`
lines 812–827 represents call operands, destination, and unwind action explicitly.
The independent experimental graph now represents an `UnknownEffect` and its
complete-graph check rejects reachable unknown effects, including on exceptional
paths. This is RJC's conservative proposed policy, not a claim that Rust performs
the same effect analysis. The Java audit is not yet lowered into these operations;
external contracts and verified call summaries remain pending. Compiler and Stage 1
tests passed.
Allocation bridge follow-up: explicit Java allocation findings now lower to IR
`Allocation` operations classified unresolved with their source path, line and
evidence text. The experimental coverage gate runs deterministic analysis, which
rejects these sites and the separate incomplete-control-flow marker. Tests confirm
classification, evidence, source line and resulting diagnostics; compiler and
Stage 1 tests passed. Java CFG lowering and evidence verification remain pending.
Source position follow-up: pinned OpenJDK `com/sun/source/util/SourcePositions.java`
defines tree start and end positions. Java allocation findings now retain both
offsets, and the IR site label includes the source start offset. Tests verify two
identical allocations on one line retain distinct positions and IR labels. Offsets
identify a site within a particular source version; they are not stable across
source edits. Compiler and Stage 1 tests passed.
Effect inventory follow-up: the flat bridge now assigns an ordinal to each audit
effect so identical same-line calls are not collapsed by diagnostic deduplication.
A test verifies two same-line calls remain distinct. The ordinal is local to the
audit result and is not a stable source identity; precise effect offsets remain
pending. Compiler and Stage 1 tests passed.
Effect position follow-up: audit effects now retain javac start/end source offsets,
and the bridge uses source path plus start offset instead of an inventory ordinal.
A test checks the source substring and two identical same-line call diagnostics.
These offsets are tied to a source version and can be unavailable for synthetic
nodes; the audit does not claim stable identities across edits. Compiler and Stage 1
tests passed.

Allocation classification experiment: the requested deterministic, managed,
eliminated and unresolved categories are now represented as explicit RJC IR
claims with required evidence text. A separate experimental deterministic check
rejects managed/unresolved sites and also rejects deterministic/eliminated claims
until their evidence can actually be verified. Reachability includes explicit
exceptional edges. This is proposed RJC policy, not a port of a Rust allocation
classifier; ownership does not imply storage placement. Tests cover all classes,
exceptional paths and unreachable blocks. Compiler and Stage 1 tests passed.
Audit bridge follow-up: `AuditOwnershipBridge` translates the Java source audit's
allocation and effect inventory into explicit unknown-effect IR operations with
source file and line information, rejecting javac-error results. Since this flat
inventory has no control-flow or complete allocation coverage, it always includes
an unresolved coverage marker: even an empty inventory cannot pass complete
ownership analysis. This is a conservative diagnostic bridge, not Java CFG
lowering or a strict compiler. Tests cover allocations, calls, empty inventory and
compiler errors; compiler and Stage 1 tests passed.
Bridge entry-point follow-up: the Java audit CLI now exposes `--require-complete`,
also available as Gradle property `rjcAuditRequireComplete=true`. It runs the
experimental complete-graph check and fails on unresolved coverage. A test checks
that an empty class succeeds in inventory mode but fails the coverage gate. This
is not an implementation of Java strict mode. Compiler and Stage 1 tests passed.

Follow-up: pinned `rustc_borrowck/src/borrow_set.rs` lines 73–85 records a loan's
kind, region and borrowed place. `dataflow.rs` lines 435–468 computes and applies
out-of-scope loan kills; lines 485–501 consult place conflict checks. The new
independently written RJC experiment tracks explicit loan identifiers and ends,
joins possible active loans, and checks shared/exclusive conflicts on identical
whole-place names. It does not implement Rust's region inference, alias or
projection analysis. Source license and reuse conditions are recorded below.

Rust 1.91.0 `compiler/rustc_middle/src/mir/mod.rs` lines 1293–1327 stores
statements and a terminator in each basic block. Its dataflow framework in
`compiler/rustc_mir_dataflow/src/framework/mod.rs` joins propagated states at
successors around line 294 and iterates to a fixed point. Initialized and
uninitialized places have distinct analyses in `impls/initialized.rs` lines
138, 228, 355 and 492. These observations guided a separate, minimal Java
may-move experiment; it is independently written and does not copy Rust source.
Rust is primarily MIT OR Apache-2.0 with per-file exceptions; any future code port
requires per-file provenance, license compliance and notices. This experiment
tracks only whole-place moves, not rustc's move paths, loans or unwind semantics.

- D008 (experimental): use union at control-flow joins for possible moves, and
  reject a use when a move may have occurred. The standalone analysis does not
  accept Java programs or establish safety for the existing prototype.

### Stage 2 initial source observations

Pinned Rust 1.91.0 `compiler/rustc_borrowck/src/borrow_set.rs` lines 63–85 records
reservation and activation locations, region and borrowed and assigned places;
lines 285–319 record a unique later activation and lines 339–376 register eligible
two-phase loans as pending. `rustc_middle/src/mir/statement.rs` lines 798–806
restricts eligibility to `TwoPhaseBorrow`. Candidate tests include
`tests/ui/borrowck/two-phase-method-receivers.rs` and
`two-phase-control-flow-split-before-activation.rs`; these have not been run or
fully audited. Java adaptation remains pending: call evaluation order, aliasing,
and dynamic dispatch must be analyzed before accepting analogous behavior.

Pinned Rust `library/core/src/cell.rs` lines 1025–1045 and 1120–1135 implements
`RefCell` shared and mutable borrow attempts using runtime borrow guards and
returns errors on conflict; the guard is the stated safety basis for access to the
underlying cell. This is a candidate for an explicit dynamically checked shared
mutation boundary, not proof that arbitrary Java aliases are safe. Caller and test
audit remains pending. Both paths are from Rust's Apache-2.0 OR MIT licensed
source tree; inspect file and third-party notices before reuse. No code copied.

The user's Stage 2 direction makes inference, Java syntax, configuration hierarchy,
conservative contracts, allocation evidence and all four operating modes explicit
research requirements. Copy, partial moves, NLL, elision, reborrowing, interior
mutability, smart pointers, concurrency traits, pinning, unsafe, closures, async,
generics, monomorphization and allocation elimination remain pending individual
source and test audits; none is declared unavailable.

### Follow-up source trace: javac and MIR

Java audit experiment: OpenJDK `jdk-25+36` `JavacTaskImpl.java` lines 247–258
implements `parse()` by invoking `compiler.parseFiles`; lines 378–398 implement
analysis entry points. The public `com.sun.source.util.Trees` API declares source
positions and element/type lookups at lines 104, 192 and 202. OpenJDK tests
`test/langtools/tools/javac/api/T6412669.java` and `TestGetElementReference.java`
exercise related tree APIs; those upstream tests have not been run here. The new
independently written `JavaSourceAudit` uses javac's public task/tree APIs to report
explicit object and array syntax as unresolved and return compiler errors. Tests
cover valid allocations and invalid Java. It is an exploratory API, not an
exhaustive allocation analysis, ownership checker, or code generator. OpenJDK
source is GPL-2.0-only with file-specific exceptions; no implementation copied.
The audit now has a Gradle `:compiler:auditJava` entry point. An actual run against
`RjcBuffer.java` reported five explicit `new` expressions as unresolved, including
view and exception objects; this is an inventory, not a count of all allocations.
Compiler tests and this audit task passed. Its one-file default classpath and
disabled annotation processing limit analysis of dependent source files.
Multi-file follow-up: pinned `javac/main/JavaCompiler.java` lines 1018–1022 accepts
an iterable of source files and parses them as a compilation group. The audit now
accepts multiple source paths in one javac task, and Gradle can scan a directory
via `rjcAuditDir`. Compiler errors include the source name. Tests cover cross-file
resolution and empty input; the compiler tests, Stage 1 fixtures and runtime source
directory audit passed. External dependencies and annotation processing remain
unsupported by the audit configuration.
Classpath follow-up: pinned OpenJDK `javax/tools/StandardJavaFileManager.java` line
358 defines `setLocationFromPaths`. The audit now accepts an explicit replacement
classpath through its API and `rjcAuditClasspath` Gradle property. A test compiles
an external dependency and confirms resolution fails without and succeeds with the
provided classpath. Annotation processing and module-path configuration remain
unsupported. Compiler and Stage 1 tests passed.
Module-path follow-up: pinned OpenJDK `javax/tools/StandardLocation.java` line 106
defines `MODULE_PATH`. The audit now configures that location through
`setLocationFromPaths`, including through `rjcAuditModulepath`. A test compiles an
exported dependency module and verifies that an audited module resolves it only
with the supplied module path. Compiler and Stage 1 tests passed. Annotation
processing, module source-path configuration and generated sources remain pending.
Constructor effects follow-up: pinned `javac/comp/Lower.java` lines 2953–2961
handles constructor invocation and argument conversions for `new` expressions.
The audit now emits both an unresolved allocation site and an unknown constructor
effect for each explicit object creation. This avoids treating constructor bodies
or transitive calls as allocation-free. Tests cover object and array creation and
multiple constructors; compiler and Stage 1 tests passed. Explicit `this(...)` and
`super(...)` invocations are already reported as unknown calls when present.
Follow-up: OpenJDK `com/sun/source/util/TreeScanner.java` lines 589 and 646 exposes
visitors for method invocation and lambda syntax. The exploratory scanner now
records calls, lambdas and method references as unresolved effect sites, without
asserting allocation. Scanning occurs before attribution to avoid reporting
javac-synthesized tree nodes; attribution errors are still returned afterward.
Tests cover explicit allocation and unresolved calls/lambdas. Hidden boxing,
varargs, concatenation, callbacks and external contract analysis remain pending.
Further trace: pinned OpenJDK `javac/jvm/Gen.java` lines 2203–2206 delegates
string addition to `StringConcat.makeConcat`; `javac/comp/Lower.java` lines
3224–3248 constructs an array for expanded varargs and lines 3262–3290 handle
boxing conversion. The audit now uses attributed expression types to flag string
addition as an unresolved allocation effect; it does not assert an allocation
occurs, including for constants. Tests distinguish string and integer addition.
Boxing and varargs classification remain pending.
Follow-up: `Lower.java` lines 3262–3298 checks primitive/reference conversion and
lowers boxing through a wrapper `valueOf` call; whether that call allocates at
runtime is not assumed. The Java audit now flags primitive-to-reference variable
initializers and assignments as unresolved boxing effects. Unit tests cover boxed
locals, `Object` targets, primitive locals, assignments and explicit `valueOf`.
Arguments, returns, conditional expressions, casts and other boxing contexts are
not yet classified, so the audit remains incomplete.
Follow-up: primitive method return expressions targeting reference types are now
flagged as possible boxing. Lambda bodies stop the search for an enclosing method,
so their returns are not incorrectly classified using that method's return type.
Tests cover boxed and primitive returns and a nested lambda; lambda return boxing,
arguments, casts and other conversion contexts remain pending. Compiler tests and
Stage 1 fixtures passed.
Further follow-up: pinned OpenJDK `Lower.java` lines 2960 and 3224–3231 routes
method arguments through `boxArgs` and translates fixed parameters to their
expected types. The audit now flags primitive arguments to reference parameters
for resolved fixed method parameters using the attributed method signature. The
varargs tail, constructor arguments, lambda returns and other contexts remain
unclassified. Tests cover primitive and reference parameters and explicit boxing;
compiler and Stage 1 tests passed.
Pinned OpenJDK `Lower.java` lines 2954–2961 also passes constructor arguments to
`boxArgs`. The audit now inspects fixed constructor parameters using the resolved
constructor as a member of the constructed type. Tests cover overloaded primitive
and reference constructors and a generic constructed class. Varargs tails and
generic constructor method inference remain unclassified. Compiler and Stage 1
tests passed; source code was not copied.
Varargs follow-up: `Lower.java` lines 3237–3248 translates expanded elements to
the varargs element type before constructing the array. The audit now flags
primitive elements passed to reference-typed varargs in methods and constructors;
an existing array argument and primitive varargs do not produce boxing warnings.
Tests passed. Generic inference and other conversion contexts remain incomplete.
Expression follow-up: pinned `Lower.java` includes cast lowering at line 2779 and
conditional lowering at line 3070. The audit now flags primitive expressions cast
to reference types and primitive conditional branches with an attributed reference
result as possible boxing. Tests cover reference and primitive casts and a mixed
conditional. It does not model every poly expression or implicit conversion;
compiler and Stage 1 tests passed.
Array initializer follow-up: pinned `javac/comp/Lower.java` lines 4257–4261
translates array initializer elements to the array element type. The Java audit now
flags primitive elements of reference array initializers as unresolved boxing
effects. A test covers `Object[]`, `Integer[]` and primitive `int[]`; compiler and
Stage 1 tests passed. This remains an inventory, not a proof of runtime allocation.
Lambda follow-up: pinned `javac/comp/Attr.java` lines 3159–3187 uses the target
descriptor during lambda attribution, and `LambdaToMethod.java` lines 815–819 uses
the functional descriptor for generated linkage. The audit now records primitive
lambda expression and block-return values as unresolved boxing risks. It does not
yet resolve the functional descriptor, so it deliberately reports both boxed and
primitive-return functional interfaces; it does not assert that boxing occurs.
Tests cover both forms and a reference return; compiler and Stage 1 tests passed.
Follow-up: OpenJDK `JavacElements.java` lines 726–731 implements the public
`Elements.isFunctionalInterface` query. The audit now uses that query, member
enumeration and `Types.asMemberOf` to resolve a single abstract method's return
type when exactly one abstract member is found. Primitive or void returns suppress
the lambda-return boxing warning; reference returns retain it. Ambiguous or
unresolved descriptors remain unresolved. Tests cover `Supplier<Integer>` and
`IntSupplier`; compiler and Stage 1 tests passed. More complex inherited and
intersection descriptors remain conservatively unresolved.
The Java audit now flags invocations resolved to varargs methods as an unresolved
array-allocation effect. This deliberately includes calls passing an existing array:
the public method symbol alone does not establish which invocation conversion was
chosen. Zero, expanded and existing-array call forms have a compiler test. Varargs
constructors are now flagged using their resolved constructor symbol as well;
tests cover zero, expanded and existing-array arguments plus a non-varargs
constructor. Exact invocation conversion classification remains pending; no
allocation is claimed merely from the warning. The compiler tests and Stage 1
fixtures passed.
Follow-up: for a varargs method or constructor with the same number of arguments
as formal parameters, the audit suppresses the array-risk warning when the last
argument's attributed array type exactly matches the formal array type. Subtype
arrays and unresolved or more complex cases retain the conservative warning.
Tests cover both methods and constructors; this does not classify general generic
invocation conversion or unknown call effects.

In the locally pinned OpenJDK `jdk-25+36` tree, `JavaCompiler.java` lines 624–651
creates a parser using `ParserFactory.newParser` and invokes
`parseCompilationUnit`; lines 939–968 order parsing, module initialization, symbol
entry, attribution, flow analysis, desugaring and generation. Its generation path
at lines 1721–1765 calls `genCode`, which calls `ClassWriter.writeClass` at line
767. `ClassWriter.java` lines 1535–1553 opens the output and calls
`writeClassFile`. These observations identify a pipeline to investigate; they do
not establish a supported public API for internal javac classes. Source license:
OpenJDK GPL-2.0 with Classpath Exception where applicable; no implementation copied.

In pinned Rust 1.91.0, `compiler/rustc_middle/src/mir/mod.rs` lines 1293–1327
define basic blocks containing statements, one terminator, and a cleanup marker.
The comments require unwind blocks to branch only to unwind blocks, and finished
blocks to have a terminator. `mir/syntax.rs` lines 309 and 704 define statement
and terminator variants. These are evidence for explicit control flow and cleanup,
not an RJC safety guarantee. Caller and test audit for this trace remains pending.

- D001 (accepted for prototype): JVM output first; host `javac` emits the class file.
  Reason: preserve JVM linking and verifier behavior while the source language is
  tiny. Later compare direct JDK ClassFile API use. This does not select a permanent
  compiler frontend or backend.
- D002 (accepted): strict ownership is explicit opt-in. Unknown Java calls are not
  classified allocation-free, and arbitrary Java objects never become manually
  freed. Prototype permits no Java calls.
- D003 (accepted): use `Arena.ofConfined()` and `MemorySegment` only for an explicit
  owned integer buffer; release closes the Arena. Views are managed Java wrappers,
  and this prototype does not claim wrapper-allocation elimination.
- D004 (accepted): compiler does a limited source-level check; runtime FFM bounds and
  liveness checks remain. No unchecked memory access or unsafe aliasing is added.
- D005 (open): syntax, production frontend, classfile API backend, JDK minimum,
  general cleanup semantics and support-project reuse require more evidence.
- D006 (accepted): use Gradle multi-project from the start, with wrapper 9.9.3,
  Java toolchains, JUnit/JMH/Cargo integration, and runtime Maven publication
  metadata. The compiler remains the Python prototype for now; the RJC Gradle plugin
  and its proposed DSL are future work. Upstream Rust/OpenJDK archives are local and
  gitignored, not vendored into the project history.
- D007 (accepted): use Gradle Groovy DSL build files (`*.gradle`) at the user's
  request, replacing Kotlin DSL files after IntelliJ reported a missing
  `KotlinBuildScript` base class. Wrapper build verification passes; IDE reload is
  still needed to confirm its editor state.

### Explicit audit path entries

In pinned OpenJDK jdk-25+36, `src/jdk.compiler/share/classes/com/sun/tools/javac/file/Locations.java`
lines 207–221 describe and split empty search-path elements; lines 782–786 configure
the user class path to substitute the current directory. This is implementation
evidence for javac's class path, not a claim about all module-path behavior.
OpenJDK source is GPL-2.0 with Classpath Exception where applicable; no code was copied.

- D009 (experimental): reject empty entries in explicit audit CLI classpath and
  module-path lists. A caller can explicitly supply `.`. This avoids accidentally
  widening the requested dependency set and does not change javac or the audit API's
  explicit `List<Path>` inputs. Tests exercise leading and trailing empty entries.

### Unverified moves across the model boundary

In pinned Rust 1.91.0, `compiler/rustc_mir_dataflow/src/move_paths/builder.rs`
lines 520–526 calls `gather_move` for an MIR move operand; `move_paths/mod.rs`
lines 361–366 exposes move-data gathering. The drop-elaboration caller in
`compiler/rustc_mir_transform/src/elaborate_drops.rs` lines 60–78 gathers moves
and computes possible initialized and uninitialized places. This is evidence of
tracked move state, not proof that RJC models Rust's complete drop rules. Rust's
source is MIT OR Apache-2.0; no implementation was copied.

- D010 (experimental): a bare RJC IR move still represents an escape in the
  low-level analysis, but complete-graph and deterministic checks reject it
  because no verified recipient or external ownership contract is represented.
  Transfers to tracked fresh destinations remain supported. Unit tests cover
  normal and exceptional paths, unreachable blocks, and tracked transfers.

### Valid operation kinds in the ownership experiment

Pinned Rust 1.91.0 `compiler/rustc_middle/src/mir/syntax.rs` defines `BorrowKind`
at lines 153–180 and `MutBorrowKind` at lines 200–203; these Rust enum variants
represent explicit borrow categories. This is a representation observation, not
evidence that RJC implements all of those categories. Rust source is MIT OR
Apache-2.0; no implementation was copied.

- D011 (experimental): RJC IR constructors reject null access and loan kinds and
  null or blank owner/loan names. Java enum fields can otherwise hold null, which
  could evade kind comparisons. Unit tests cover the affected operation types;
  frontend symbol identity and alias verification remain pending.

### Boxed updates and string compound assignment

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Lower.java`
lines 3352–3388 rewrites compound assignment when boxing is required. Lines
3446–3467 lower boxed postfix updates through a compound assignment, and lines
3471–3495 handle boxed prefix and postfix updates. Lines 3397–3403 also handle
string compound assignment. `boxPrimitive` at lines 3285–3298 uses wrapper
conversion; the runtime allocation outcome is not established by this trace.
OpenJDK source is GPL-2.0 with Classpath Exception where applicable; no code copied.

- D012 (experimental): report boxed update expressions and string `+=` as
  unresolved effects in the javac-tree audit. Tests include primitive updates as
  controls. This inventory is incomplete and cannot establish allocation freedom.

### Calls implicit in iteration and resource cleanup

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Lower.java`
lines 3548–3552 chooses array or Iterable enhanced-loop lowering. Lines 3646–3653
and 3658–3689 show the Iterable iterator, hasNext and next calls. Lines 4303–4307
select try-with-resources lowering and lines 1682–1692 construct a close call.
These findings describe javac lowering, not the actual effects of user methods.
OpenJDK is GPL-2.0 with Classpath Exception where applicable; no code was copied.

- D013 (experimental): the source audit flags non-array enhanced loops and each
  try-with-resources resource as unresolved implicit call effects. Array loops and
  ordinary try statements are controls; tests include multiple resource closes.
  Exception suppression, conversions, and other implicit calls remain to audit.

### Assertion failure construction

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Lower.java`
lines 3117–3138 lowers a non-constant-true assertion to a conditional throw of a
new `AssertionError`; lines 547–557 build and resolve the constructor expression.
The constant-true case becomes a skip. Source is GPL-2.0 with Classpath Exception
where applicable; no implementation copied.

- D014 (experimental): report each source `assert` as an unresolved failure
  construction effect, including constant-true cases conservatively. Tests check
  source offsets, nested explicit calls, and propagation to deterministic analysis.
  This does not model assertion enablement or prove runtime allocation.

### Enhanced-loop array element conversion

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Lower.java`
lines 3555–3574 describe array enhanced-loop lowering, and lines 3602–3617 build
the element access as the loop-variable initializer and translate it. Lines
3260–3279 handle required boxing during translation. This is source evidence for
the conversion path; it does not prove allocation at runtime. OpenJDK is GPL-2.0
with Classpath Exception where applicable; no implementation was copied.

- D015 (experimental): flag primitive-array elements assigned to reference
  enhanced-loop variables as potential boxing; report unresolved type information
  conservatively. Tests cover wrapper and supertype variables, primitive widening,
  inferred `var`, reference arrays and propagation through the IR bridge. Other
  implicit conversion contexts remain under investigation.

### Generated local-name collisions

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Lower.java`
lines 669–683 constructs fresh synthetic names by checking a scope; lines 686–687
describe checking conflicts with user symbols. This is evidence for the need to
manage generated names, not a direct implementation of javac's algorithm. OpenJDK
is GPL-2.0 with Classpath Exception where applicable; no code was copied.

- D016 (prototype): map Stage 1 owner and view identifiers to distinct generated
  Java locals. The prototype's source identifier grammar excludes `$`, which
  keeps these locals separate from source names. An end-to-end test exercises
  `args`, `System`, a Java keyword, a move, borrow, read and cleanup. Generated
  class-name collisions and general Java name resolution remain separate work.

### Generated output class names

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/parser/Tokens.java`
lines 95–159 defines keyword, literal and underscore tokens. In
`comp/Lower.java` lines 669–687 javac documents synthetic-name conflict handling;
`parser/JavacParser.java` lines 3854–3879 checks restricted type names depending
on source version. These traces do not constitute a complete Java name resolver.
OpenJDK source is GPL-2.0 with Classpath Exception where applicable; no code copied.

- D017 (prototype): qualify generated runtime and `java.lang` references, allowing
  output classes named like those types. Reject Java reserved and restricted type
  names and, conservatively, `java` and `dev`, which shadow generated package
  references. End-to-end tests compile and run `System`, `RjcBuffer`, `String` and
  `Throwable`, and exercise rejected names. The class-name grammar remains ASCII
  and version-specific completeness is not claimed.

### Decimal literal emission and target ranges

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/parser/JavacParser.java`
lines 945–965 distinguishes invalid octal/binary digits and oversized integral
literals; `JavaTokenizer.java` line 622 notes octal digit scanning. The Java
backend therefore cannot safely emit the prototype's decimal text unchanged when
it has leading zeroes. Source is GPL-2.0 with Classpath Exception where applicable;
no implementation was copied.

- D018 (prototype): interpret matched numeric literals as decimal, normalize them
  before Java generation, and reject buffer sizes and offsets outside signed
  64-bit range and written values outside signed 32-bit range. Source diagnostics
  precede javac; runtime still checks bounds and allocation. Tests execute
  leading-zero and minimum-int cases and reject out-of-range and very long values.

### Monitor synchronization effects

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/jvm/Gen.java`
lines 1471–1502 emits `monitorenter` and a finalizer containing `monitorexit` for
synchronized statements. HotSpot `src/hotspot/share/interpreter/abstractInterpreter.cpp`
lines 170–174 selects synchronized interpreter entry kinds for synchronized methods;
`src/hotspot/share/oops/method.hpp` lines 517 and 564 identifies method synchronization
and monitor bytecodes. This does not establish optimization or scheduling behavior.
OpenJDK is GPL-2.0 with Classpath Exception where applicable; no code was copied.

- D019 (experimental): record source synchronized statements and methods as
  unresolved monitor effects, including static and nested cases. Tests exercise
  source positions and propagation to the deterministic gate. This is an inventory,
  not a complete concurrency or lock analysis.

### Volatile field effects

Pinned OpenJDK jdk-25+36 `src/hotspot/cpu/x86/templateTable_x86.cpp` lines
2164–2189 describes x86 interpreter volatile ordering and its barrier helper;
lines 2740–2746 show a volatile-store flag check. This is architecture-specific
implementation evidence, not a complete Java memory-model or JIT audit. OpenJDK
is GPL-2.0 with Classpath Exception where applicable; no code was copied.

- D020 (experimental): use attributed javac symbols to report references to
  volatile fields as unresolved effects. Tests cover reads, writes, updates,
  qualified and static fields, local-variable shadowing and propagation to the
  IR gate. The inventory does not classify read versus write or prove ordering.

### Switch expression result conversions

Pinned OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Attr.java`
lines 1635–1669 attributes switch expressions and collects yield result types,
avoiding nested class and lambda bodies. `comp/TransTypes.java` lines 847–851 and
908–912 translate switch expressions and yields. Public `TreeScanner.java` lines
399–406 scans a rule's body or a statement case's statements. These are source
observations, not proof that every conversion is inventoried. OpenJDK is GPL-2.0
with Classpath Exception where applicable; no code was copied.

- D021 (experimental): flag primitive arrow and explicit yield results when the
  attributed enclosing switch expression is reference-typed. Tests cover nested
  switches, primitive results as controls, source spans and IR-gate propagation.
  Other conversion contexts and runtime allocation outcomes remain unresolved.

### Loan ends in the borrow-only experiment

Pinned Rust 1.91.0 `compiler/rustc_borrowck/src/borrow_set.rs` lines 73–86 records
borrow kind, region and places. `compiler/rustc_borrowck/src/dataflow.rs` lines
444–468 describes killing loans that leave scope and begins place-based kill
handling. These sources motivate explicit loan state; RJC does not implement
rustc's inferred regions or place-conflict logic here. Rust source is MIT OR
Apache-2.0; no implementation was copied.

- D022 (experimental): the borrow-only graph tracks both possibly active and
  possibly absent loans and diagnoses an end when the loan may be absent. Tests
  cover branch joins, repeated ends, valid paths and loop reuse. Its diagnostics
  now distinguish conflicts from missing loans. This does not establish frontend
  coverage, exceptional flow, alias safety or non-lexical lifetime inference.

### Conservative overlap in the borrow-only experiment

Pinned Rust 1.91.0 `compiler/rustc_borrowck/src/places_conflict.rs` lines 66–95
defines overlap and no-overlap biases for place conflict queries; the exit
invalidation caller in `compiler/rustc_borrowck/src/lib.rs` lines 1815–1824 uses
overlap bias. This is a design reference, not equivalence to Rust place projections
or its region analysis. Rust source is MIT OR Apache-2.0; no code was copied.

- D023 (experimental): add a borrow-only mode that treats any pair of place names
  as potentially overlapping. Tests cover shared and exclusive loans, explicit
  ends, distinct names and branch joins. The exact-name mode remains available;
  neither mode determines Java aliases or constitutes a complete safety check.

### Conservative overlap in the combined ownership experiment

The pinned Rust 1.91.0 place-conflict implementation and overlap-biased caller
traced in D023 are the source reference for this adaptation. RJC's whole-name
approximation does not implement rustc's projection or region rules. Rust source
is MIT OR Apache-2.0; no implementation was copied.

- D024 (experimental): add a combined complete-graph mode that treats distinct
  place names as potentially overlapping when checking loans, owner accesses and
  transfers, and reports simultaneously active owner introductions as potentially
  overlapping. The deterministic gate uses this mode. Tests cover possible alias
  reads, borrows and transfers, shared reads, and overlapping owner obligations.
  This deliberately rejects some distinct resources until verified allocation
  identity exists; it is not Java alias inference or a complete safety proof.

### Stage 1 acceptance and diagnostics

Pinned Rust 1.91.0 `compiler/rustc_errors/src/diagnostic.rs` lines 1249–1256
records a diagnostic span and uses its primary span for sorting. Pinned OpenJDK
jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/jvm/ClassWriter.java`
lines 1535–1553 resolves class output and calls `writeClassFile`. These are source
references for location-bearing diagnostics and the selected javac backend, not
claims that the prototype reproduces either compiler. Rust is MIT OR Apache-2.0;
OpenJDK is GPL-2.0 with Classpath Exception where applicable. No code copied.

- D025 (Stage 1 vertical slice accepted): retain the scoped Python frontend and
  javac JVM backend for this milestone. Unreleased owner/view diagnostics now point
  to declarations; invalid UTF-8 produces a normal error. Gradle task inputs include
  the runtime source and exclude generated example output. The acceptance run on
  Temurin 25.0.3 and Python 3.12.3 passed Gradle `check`, `:compiler:compileSample`,
  `javap` inspection, JVM `-Xverify:all`, negative fixtures, runtime cleanup,
  confinement and reflection probes. The sample printed `123`. This is not full
  Java compatibility, general Rust-equivalent ownership, or a supported JDK matrix.

The Stage 1 runtime creates a managed `RjcBuffer.View` for each source-level
borrow (`runtime/src/main/java/dev/rjc/runtime/RjcBuffer.java` lines 53–58); it
also uses managed arena/segment API objects. No allocation-elimination measurement
is claimed. For the class-loading probe, pinned OpenJDK jdk-25+36
`src/java.base/share/classes/java/lang/ClassLoader.java` lines 956–962 delegates
class definition to `defineClass1`; HotSpot's `classfile/classFileParser.cpp`
lines 3402–3407 checks the SourceFile attribute. The probe changes source-file
metadata and defines a separate class; it does not cover arbitrary transformations.

### Stage 2 Java source control flow and ownership

Pinned Rust 1.91.0 `compiler/rustc_middle/src/mir/syntax.rs` lines 704–719 defines
goto and switch terminators; `compiler/rustc_borrowck/src/dataflow.rs` lines
444–463 kills out-of-scope loans at a location before adding later loans. Pinned
OpenJDK jdk-25+36 `src/jdk.compiler/share/classes/com/sun/tools/javac/comp/Flow.java`
lines 2644–2664 scan loop conditions/bodies and continue edges, lines 2954–2972
merge branch initialization state, and lines 3010–3023 handle continue, return and
throw. Earlier ledger entries trace rustc place conflicts and drop elaboration.
These observations motivate the RJC graph; they do not establish equivalence.
Rust source is MIT OR Apache-2.0 and OpenJDK GPL-2.0 with file-specific Classpath
Exception; no implementation was copied.

- D026 (in progress): lower a selected Java method into ownership IR using javac
  symbols, explicit normal and conservative exceptional edges. Recognize local
  `RjcBuffer` operations and final-local aliases; preserve unsupported operations,
  unknown calls, unverified returns and catch selection as unresolved effects.
  The frontend always emits an incomplete-coverage marker and never certifies
  safety. `docs/STAGE2-COVERAGE.md` records each requested mechanism and remaining
  work; no Java assignment has been silently redefined as a Rust move.
- Tests: Java graph and CLI tests cover branches, loops, release, shared/exclusive
  loans, immutable aliases, unresolved aliases, returns, calls, `finally`, catch
  dispatch and compiler errors. Gradle's `ownershipJava` example reports a possible
  use after release and incomplete coverage. Using the pinned rustc 1.91.0 binary,
  `borrow_sequence.rs` compiled to metadata, while `borrow_conflict.rs` failed
  with E0502 as expected. The analogous Java fixtures produce no borrow-conflict
  finding and a borrow-conflict finding respectively; both remain uncertified.

- D027 (in progress): lower try-with-resources only when all resources resolve to
  recognized local buffer/view operations. Cleanup runs in reverse order on normal,
  return, loop-exit and exceptional paths; failure during later initialization or
  close continues cleanup of earlier resources. Unknown resources remain unresolved.
  Tests inspect these edges, including a failed view close followed by owner cleanup.
  Pinned OpenJDK `comp/Lower.java` lines 1551–1567, 1579–1613 and 1636–1692 trace
  try-with-resources expansion and close calls; exception suppression and the full
  Java lowering remain unmodeled, and the frontend stays fail-closed.

- D028 (in progress): the Stage 1 parser may emit a versioned sequence of its
  actual ownership operations, read by `Stage1OwnershipIr` into the shared graph.
  A compiler-to-IR integration test covers an owner move, borrow and access.
  Allocation classification and generated cleanup/exception edges remain unresolved;
  this optional output does not gate Stage 1 compilation or prove safety. Rust MIR
  operation and control-flow source references are recorded in D026.

- D029 (in progress): lower recognized buffer/view reads in primitive local
  initializers, assignments and return expressions into ownership access operations.
  Reference-typed return conversion remains explicitly unresolved. Tests cover
  reads after owner release, reads after a view ends and reference-return boxing.
  This is selected expression coverage, not full Java expression or effect lowering.

- D030 (in progress): both source-to-IR paths inventory recognized buffer
  construction and borrowed-view wrapper sites as unresolved allocations with
  source positions and evidence text. Deterministic analysis rejects these claims;
  no placement, elimination or transformed-class assumption is treated as proven.
  Tests cover multiple sites and verify they reach the allocation gate. The Stage 1
  runtime wrapper source references are recorded under D025.

- D031 (in progress): local buffer declarations without initializers and later
  literal-argument buffer construction assignments now lower separately; repeated
  owner introductions remain rejected. Tests cover post-release use and repeated
  initialization. Rust 1.91.0 `compiler/rustc_mir_dataflow/src/move_paths/builder.rs`
  lines 344–363 gathers assignment initialization, while lines 458–473 records
  call destinations only on the non-panic path. RJC's handling remains whole-place,
  does not implement Rust reinitialization semantics, and still fails closed.

- D032 (in progress): Java `for` and `do-while` now lower to graph cycles, with
  `continue` flowing through the `for` update before its next condition. Tests
  check use-after-release through an update and a do-while body. Pinned OpenJDK
  `comp/Flow.java` lines 2612 onward and 2680–2705 contains corresponding javac
  flow visitors; this source reference does not establish full loop equivalence.
  Enhanced-for, labeled jumps and general conditions remain unresolved.

- D033 (in progress): `ownershipJava` optionally invokes the existing conservative
  deterministic IR analysis, exposing unresolved allocation findings without
  changing Java source or enabling a production compiler mode. The opt-in check
  still rejects all methods because frontend coverage is incomplete. A CLI test
  covers the allocation diagnostic.

- D034 (in progress): final local aliases of final `RjcBuffer.View` locals share
  the original tracked loan, so closing one alias invalidates access through the
  other. A Java source test covers that case. Mutable reference rebinding, fields,
  cross-thread escape and general alias inference remain unresolved; this preserves
  Java reference assignment rather than treating it as a Rust move.

- D035 (in progress): infer stable local buffer/view alias bindings when neither
  local is assigned after its declaration; explicit `final` is unnecessary. Any
  source-level rebinding keeps the alias unresolved. Pinned OpenJDK `comp/Flow.java`
  lines 2209–2233 initializes and updates javac's effectively-final state; RJC's
  whole-method scan is intentionally more conservative and does not claim to
  replicate javac's flow-sensitive rule. Tests cover inferred aliases, alias use
  after close, and rebinding rejection. Field, parameter and external aliasing remain
  unresolved. This refines D034 without changing Java reference semantics.

- D036 (in progress): boolean parameter/literal combinations using `!`, `&&`,
  `||`, `==` and `!=` can be treated as side-effect-free branch conditions in
  the selected frontend subset; other expressions remain unresolved. Because the
  recognized operands have no side effects, the graph conservatively includes
  both branch outcomes without modeling short-circuit subedges. Tests cover the
  selected operators. Javac control-flow visitor references remain in D026/D032.

- D037 (in progress): `:compiler:stage2RustComparison` reproduces the D026 Rust
  fixture checks with rustc 1.91.0, rejecting a missing or mismatched compiler
  instead of silently skipping. The Java fixtures remain part of compiler tests;
  comparisons are limited to the selected overlap scenarios.

- D038 (in progress): the Java frontend represents buffer parameters as provisional
  read-only inputs with no local cleanup obligation. The combined graph flags
  mutation, release, exclusive borrowing and transfer of such inputs and reports
  the caller contract as unverified in complete analysis. Tests cover read-only
  access, mutation, release, transfer and exclusive borrowing. Rust 1.91.0
  `compiler/rustc_middle/src/mir/syntax.rs` lines 150–155 represents shared
  borrowing; this is an inspiration, not proof of a Java caller's lifetime,
  aliasing or thread guarantees. Mutable parameter contracts and caller verification
  remain pending, and the frontend remains fail-closed.

- D039 (in progress): a local alias of an unreassigned buffer parameter retains
  that parameter's read-only input status. Assignments to parameters are included
  in the stability scan. A source test checks that closing an alias is rejected;
  relationships between different parameters and caller-side contracts remain
  unresolved.

- D040 (in progress): a Java interoperability regression compiles and runs a
  real try-with-resources program before and after read-only graph analysis,
  verifies the source is unchanged, and compares its output under `-Xverify:all`.
  The test passed; it is one compatibility case, not a general proof of Java
  compatibility or support for arbitrary instrumentation.

- D041 (in progress): switch statements now branch to case bodies, preserve
  statement-case fall-through, and route rule cases to the switch exit. Selectors,
  labels, pattern/guard effects and a no-match path remain conservative and
  unresolved. Tests distinguish fall-through from rule cases. Pinned OpenJDK
  `comp/Flow.java` lines 2766–2789 visits the selector, cases, patterns and guards;
  complete switch semantics and switch expressions are not implemented here.

- D042 (in progress): an opt-in Stage 1 straight-line pass closes views without an
  explicit close after their last syntactic read/write, or immediately after an
  unused borrow. Explicit close remains authoritative. Generated cleanup still
  handles exceptions, and emitted Stage 1 operations mark inferred ends. Tests
  execute owner access after an inferred end, sequential reborrowing, explicit
  close rejection, exceptional cleanup and IR import. Pinned Rust 1.91.0
  `compiler/rustc_borrowck/src/dataflow.rs` lines 189–205 and 226–238 computes
  borrow out-of-scope locations from inferred regions and control flow. RJC's pass
  is a syntactic straight-line approximation, not rustc NLL, Java lifetime inference
  or a proof for branches, calls, aliases or closures. Rust is MIT OR Apache-2.0;
  no implementation was copied.

- D043 (in progress): ownership IR loan ends now retain whether they were explicit
  or inferred; the Stage 1 operation importer preserves that origin and the
  last-use source line. This metadata is not yet a proof of lifetime correctness
  and is not consumed by an optimizer. An integration test checks provenance.

- D044 (in progress): extend the selected Java graph subset to side-effect-free
  primitive local/parameter reads, simple arithmetic, comparisons, local assignment
  and increment/decrement, enabling ordinary loop counters. Division, field access,
  method calls and boxing remain unresolved rather than being assumed pure. Tests
  cover loop counters, volatile-field conditions, division and boxed returns. This
  refines D036; it does not model arbitrary Java expressions or prove safety.

- D045 (in progress): explicit confined view reborrowing tracks parent/child loan
  relationships in runtime and IR. Parents cannot be accessed or closed while a
  child is active; mutable children require a mutable parent; shared siblings can
  coexist. Java source lowering recognizes literal-boolean reborrows and reports
  wrapper allocation as unresolved. Runtime and IR tests cover nesting, siblings,
  conflicting access, parent lifetime, exceptional cleanup and wrong-thread access.
  Pinned Rust 1.91.0 `tests/ui/borrowck/borrowck-reborrow-from-mut.rs` lines 11–34
  covers conflicting and disjoint field borrows; `compiler/rustc_borrowck/src/lib.rs`
  lines 1292–1306 handles accesses against mutable borrows. RJC's parent suspension
  is deliberately more restrictive, lacks field splitting and NLL, and is not a
  Rust-equivalence claim. Rust is MIT OR Apache-2.0; no code was copied.

- D046 (in progress): the Stage 1 compiler now emits nested runtime views and
  reborrow IR operations. Its opt-in straight-line last-use pass extends parent
  lifetimes through children and closes inferred children first. Positive execution,
  conflicting reborrow, premature parent close, parent access, inferred lifetime,
  exception behavior and IR-import tests cover the subset. This is not general
  Java reborrow inference or Rust-equivalent lifetime analysis; D045 records the
  source reference and limitations.

Runtime method recognition in D026 uses javac-resolved declaration names; it does
not verify the bytecode actually loaded or exclude substitution/transformation.
The unconditional incomplete-coverage finding prevents such recognition from
being treated as a safety or external-contract proof.

Additional Rust source entry points for the requested Stage 2 audit: `library/core/src/cell.rs`
lines 312, 721, 1087 and 1962 (`Cell`, `RefCell`, `borrow_mut`, `RefMut`);
`library/alloc/src/boxed.rs` lines 231 and 1656 (`Box` and its drop implementation);
`library/alloc/src/sync.rs` lines 261–273 and 336–352 (`Arc`, `Weak` and their
conditional `Send`/`Sync` implementations); `compiler/rustc_borrowck/src/borrow_set.rs`
lines 66–86 and 285–319 (two-phase activation and borrow data); and
`compiler/rustc_mir_transform/src/coroutine.rs` lines 1–14 (coroutine lowering).
These are entry points, not completed caller/invariant/test audits; disposition
remains pending as listed in `docs/STAGE2-COVERAGE.md`.

### Interior mutability and shared ownership follow-up

Verified in pinned Rust 1.91.0 `library/core/src/cell.rs`: `try_borrow_mut` lines
1120–1138 obtains `BorrowRefMut` before constructing a mutable guard; lines
1421–1453 increment/decrement shared borrow state and reject a writer or counter
overflow; lines 1914–1937 decrement/reset the exclusive borrow state. Lines
1940–1944 describe split mutable guards only for disjoint ranges. Caller/test
entry points include `library/coretests/tests/cell.rs`. The confined RJC buffer's
shared/exclusive counters are an adaptable narrow analogue, not a general
`RefCell` implementation, and do not implement guard splitting or interior
mutability of arbitrary Java objects. Full test and caller audit remains pending.

Verified in `library/alloc/src/sync.rs` lines 261–273 and 336–352: `Arc`/`Weak`
have conditional `Send`/`Sync` implementations. Lines 2638–2643 decrement the
strong count atomically with release ordering, and lines 2674–2685 acquire before
the final slow drop. `library/alloctests/tests/sync.rs` contains test entry points.
The Java adaptation, cycle behavior, allocation and complete weak-count lifecycle
remain pending; no RJC shared-ownership or memory-ordering equivalence is claimed.
Rust source is MIT OR Apache-2.0; no implementation was copied.

### Pinning, thread traits and suspension follow-up

Verified in pinned Rust 1.91.0 `library/core/src/pin.rs` lines 1088–1096: `Pin`
wraps a pointer. Lines 1180–1186 use the unchecked constructor in the safe
constructor's `Unpin` context; lines 1345–1350 implement that unsafe constructor,
and lines 1598–1602 expose safe mutable access when `T: Unpin`. Test entry point:
`library/coretests/tests/pin.rs`. This does not prove address stability of a JVM
object or an RJC FFM segment; those require separate contracts and source audits.

`library/core/src/marker.rs` lines 88–96 and 665–668 declares unsafe auto traits
`Send` and `Sync`. `library/alloc/src/rc.rs` lines 320 and 328 gives `Rc` negative
implementations; the conditional `Arc` bounds are recorded above. No Java thread
transfer policy or compiler proof is implemented.

`compiler/rustc_mir_transform/src/coroutine.rs` lines 674–703 computes storage and
borrow-related dataflow for locals live across suspension; lines 725–750 include
borrowed locals for immovable coroutines before intersecting required storage.
Callers, full tests, cancellation and Java async mapping remain pending. Rust source
is MIT OR Apache-2.0; no implementation was copied.

### M1 ordinary-Java compiler path (2026-12-05)

- D047 (implemented strict subset): `compiler/src/main/java/dev/rjc/compiler/Rjc.java`
  uses the public `JavacTask`, `Trees`, attributed `Element` symbols and
  `JavaCompiler` APIs. The strict gate accounts for one top-level class and one
  `main(String[])`, validates its supported calls and class members, lowers the
  method through `JavaOwnershipControlFlow`, and runs `OwnershipAnalysis` before
  javac emission. Compatibility mode delegates compilation to javac and is the
  default. Output is compiled under a temporary sibling directory and moved into
  an empty output directory only on success. Strict mode rejects annotation
  processing and prepends the runtime implementation that loaded with the
  compiler to the analysis/emission classpath, preventing a later user path entry
  from shadowing the trusted runtime symbols.

  Pinned OpenJDK evidence: `src/jdk.compiler/share/classes/com/sun/tools/javac/api/JavacTaskImpl.java`
  lines 247–258 implement public `parse()` and call `JavaCompiler.parseFiles`; lines
  378–405 implement public `analyze()`; `src/jdk.compiler/share/classes/com/sun/tools/javac/main/JavaCompiler.java`
  lines 955–968 run `attribute`, `flow`, `desugar` and `generate` under the compiler
  policies; `src/jdk.compiler/share/classes/com/sun/tools/javac/jvm/Gen.java` is
  instantiated by `JavaCompiler` at line 420 and provides the generation path.
  `test/langtools/tools/javac/api/TestJavacTask.java` and
  `TestJavacTask_ParseAttrGen.java` are relevant OpenJDK tests; the full jtreg
  tests were not run for this change. These files are covered by OpenJDK's GPL-2.0-only
  licensing and were inspected, not copied. The direct JDK ClassFile API remains
  deferred because javac provides both attribution and ordinary class-file
  semantics with fewer compatibility surfaces.

  Runtime close contract: `runtime/.../RjcRuntimeContract.java` marks the exact
  no-throw-on-valid-handle owner and view `close()` methods in `RjcOwnedBuffer.java`.
  The Java graph recognizes those contracts only through attributed method symbols
  and the compiler-loaded runtime classpath. This is a trusted deployment
  assumption; it does not prevent a class loader, transformer or agent from
  replacing bytecode after compilation, and it is not a general external-call
  verifier. The runtime annotation and compiler are RJC code; no OpenJDK or Rust
  implementation was reused.

  `compiler/src/test/java/dev/rjc/compiler/RjcTest.java` covers ordinary Java
  compatibility compilation, multiple source files, strict owned-buffer/view
  compilation and JVM execution, transfer, invalid move/borrow/close, unknown call,
  unsupported field, no publication on rejection, preservation of existing output
  on javac failure, and exceptional try-with-resources bytecode/behavior. All
  seven integration tests passed on Temurin 25.0.3 when this entry was added.

- D048 (M2 partial policy opt-in): `runtime/.../RjcStrict.java` is a
  source-retention marker for package, type and method declarations. With
  `--policy auto`, `Rjc.java` resolves the annotation through attributed javac
  symbols on a class/method or on package-info files for the current and parent
  packages. Explicit compatibility is rejected when this inherited strict marker
  applies. `RjcTest` verifies class opt-in, recursive parent-package inheritance
  and attempted weakening on Temurin 25.0.3. General multiple-policy precedence,
  overrides and ownership/effect contracts remain pending. The marker opts code
  into the existing narrow checker; it conveys no ownership/effect guarantee.
  RJC-authored code only; no upstream source was copied.

- D049 (verified finding, 2026-12-07): panic paths of the 24 signed integer
  functions the family generator marks callable from native code. Source:
  Rust 1.94.1 (`e408947bfd200af42db322daf0fadfe7e26d3bd1`),
  `library/core/src/num/int_macros.rs`, sha256
  `2bdbc036b206e53558533ca7f761327a6619b841fb84a63e20753cd953b21d51`, MIT OR Apache-2.0; read, not copied. Bodies at lines
  76, 90, 112, 130, 148, 166 (`count_*`, `leading_*`, `trailing_*`), 298, 326
  (`rotate_*`), 346, 367 (`swap_bytes`, `reverse_bits`), 1894, 1936
  (`saturating_add/sub`), 2100, 2136, 2172, 2298, 2331, 2368, 2397
  (`wrapping_*`), 2421 (`unsigned_abs`), 3626 (`abs_diff`), 3665 (`signum`),
  3687, 3702 (`is_positive`, `is_negative`). Each body is an intrinsic call,
  a comparison, a cast, or a call to another function of this list or to
  the unsigned counterpart of the same name; none contains `panic`,
  `assert`, `unwrap`, `expect`, indexing, division or remainder. The two
  shifts mask the count before `unchecked_shl`/`unchecked_shr`. Scope of
  the finding: the signed bodies only. The unsigned counterparts they
  delegate to (`uint_macros.rs`) were not read; the claim for those rests
  on the execution evidence below. Execution evidence: 4,710 cases built
  with `-C overflow-checks=on` ran to completion, and the packaged native
  run reproduced the same values on x86_64 Windows. A scan script, not a
  repository tool, produced the line list; a tool that derives
  panic-freedom is pending.

- D050 (verified finding, 2026-12-07): panic facts are now derived by
  `tools/rust_effects.py`, which supersedes the manual scan of D049. Sources,
  Rust 1.94.1 (`e408947bfd200af42db322daf0fadfe7e26d3bd1`), MIT OR Apache-2.0,
  read and not copied: `library/core/src/num/int_macros.rs` (sha256 in D049)
  and `library/core/src/num/uint_macros.rs`, sha256
  `ff30a284097cb163dbc983e3f1ebfe078e8150944689c61d9b61220eb9842465`. Result
  in `definitions/rust-effects/integers.tsv`: 106 functions proved not to
  panic, 149 unproved with the reason. The scan is syntactic. It accepts the
  intrinsics listed in the tool and `unchecked_*` calls, whose precondition
  it does not check. Execution evidence for the proved functions that have a
  rule: 265 native functions reproduced rustc's values on x86_64 Windows.
- D051 (verified finding, 2026-12-07): `Vec` capacity growth, used by the
  generated `Vec*` classes. `library/alloc/src/raw_vec/mod.rs`, sha256
  `0c006d1bedcc8c1aa6d8f37ad5553e1b14c452c732745612cf23c4663c090965`:
  `min_non_zero_cap` lines 158-166 (8 for a one-byte element, 4 up to 1024
  bytes), `grow_amortized` lines 486-507 (`max(cap * 2, required)`, then at
  least the minimum). `library/alloc/src/vec/mod.rs`, sha256
  `4a27ab4bcce0908cb3338cb0c94983a00fb01bb3b25f70d37f62750eff3fd5ae`:
  `split_off` panic and exact capacity of the tail, lines 2997-3016. The
  growth rule is an implementation detail of this Rust release, not a
  documented guarantee. `RustVecTest` compares capacity with the real Vec
  on 3,950 cases, so a change in a later release is detected when the
  vectors are recomputed.
- D052 (verified finding, 2026-12-07): sources behind the native forms of
  the generated library. Rust 1.94.1
  (`e408947bfd200af42db322daf0fadfe7e26d3bd1`), MIT OR Apache-2.0, read and
  not copied.
  - Allocation. `library/alloc/src/raw_vec/mod.rs` (sha256 in D051):
    `try_reserve` lines 667-682 calls `grow_amortized`, the function that
    `grow_one` (line 474) and `reserve` use, so reserving before `push`,
    `insert`, `reserve`, `resize` or `append` gives the capacity the
    function itself would. `library/alloc/src/vec/mod.rs` (sha256 in D051):
    `push_mut` lines 1028-1036 grows only when `len == capacity`;
    `split_off` lines 2990-3016 panics for `at > len` and allocates the tail
    with `with_capacity_in(len - at)` inside std, which is why its native
    form is written from `try_reserve_exact`, `drain` and `extend`.
    Verified by execution, not by proof: `RustVectors` compares capacities
    of the native run with the JVM bodies, which `RustVecTest` compares
    with the real `Vec`.
  - Panic boundary. `library/std/src/panic.rs`, sha256 `c03ecff00c1986fd6d68410343a0419d412d13d3c37abd4217a6fc54d94dd0ba`,
    `catch_unwind` line 358. `NativeJarPackager` passes `-C panic=unwind`
    explicitly, because with `panic=abort` a panic would end the JVM.
    A library built by hand from emitted Rust (`emitRustKernel`) must do
    the same; nothing checks that.
  - Floats. `library/core/src/num/f64.rs`, sha256 `64c9e8d6ac22dbad43b0cb8855d5722611bb8356e3e0139bb1a2a15292de732f`
    (`total_cmp` line 1368, `clamp` lines 1431-1446, `div_euclid` 1874,
    `rem_euclid` 1909); `library/core/src/num/f32.rs`, sha256
    `5619d3fcec3636305633a14a78a51f15e6b63209e8e8e06ade94ac91a83cf58f`; `library/std/src/num/f64.rs`, sha256
    `4411b037541cdac8ae6ee8d2c4bca776ffa97552f843e1aa1dad6b1ef5758f06`; `library/std/src/num/f32.rs`, sha256
    `be822f25b2b9f6e6b3daf72bf4e0e09a159265c06bacb60f655952a7fba46218`. Only the lines named were read. The Java
    bodies were written from the documented result and are accepted on
    execution evidence: 17 values per parameter (zeros, ties, edges, a
    subnormal, infinities, a NaN), compared by bits. NaN results are
    compared as NaN because Rust does not fix their bits. Hypothesis, not
    verified: that `(float) Math.sqrt(double)` and `Math.fma` equal Rust's
    results for all inputs; they agree on the listed values.
  - `Option` and `Result`: `library/core/src/option.rs`, sha256
    `296e9937df5c429a4c7370e1bb6e5a1a6052ba549754e6fdef754db103a0b002`; `library/core/src/result.rs`, sha256
    `4b8826db56f83239d45b3c510969f1f20a425447a2f678f37aa0d0bf83851acc`. Signatures come from the snapshot; bodies
    were not read. 25 functions agree with rustc on the generated cases.
  - Negative results kept: float `min`/`max`, `powi` and the transcendental
    functions have no rule (result not fixed by Rust); `abs`, `pow` and
    `next_power_of_two` for integers have none (overflow depends on the
    build profile); `shrink_to_fit` and `shrink_to` have no native form
    (reallocation inside std; resolved by D-2026-12-15-15); native `Vec` growth is outside the native
    memory budget; the cost of `catch_unwind` per fallible call is not
    measured, so no performance claim is made for the native library.
- D053 (verified finding, 2026-12-07): slices. `library/core/src/slice/mod.rs`
  of Rust 1.94.1, lines from the snapshot: `len` 116, `first` 155, `get`
  572, `swap` 905, `reverse` 978, `split_at` 1952, `split_at_mut` 1986,
  `split_at_checked` 2153, `contains` 2589, `sort_unstable` 3133,
  `rotate_left` 3884, `fill` 3953, `copy_from_slice` 4107, `is_sorted`
  4517. Signatures come from the snapshot; bodies were not read. Execution
  evidence: 190 functions, 5,250 cases, each on the middle of a longer
  array with the whole array compared afterwards. Native evidence:
  `RustVectors.slices` equals the plain Java run, and rustc rejects a view
  used after its vector changed with `E0499`. Negative results:
  `binary_search` has no rule (the reported index among equal elements is
  not fixed); `split_at_mut` has no native form; the JVM classes do not
  enforce borrow rules. Finding about RJC, not Rust: the JVM ownership
  checker's loans end only at `close()`, so it cannot model generated
  slices without last-use liveness.
- D054 (verified finding, 2026-12-08): slice index and iterator. Rust
  1.94.1 snapshot lines: `core::ops::Index::index` `core/src/ops/index.rs:73`;
  impls for slices `core/src/slice/index.rs:11` and `:25`; `slice::iter`
  `core/src/slice/mod.rs:1040`; `core::slice::Iter::as_slice`
  `core/src/slice/iter.rs:137`; `Iterator::next` `:76`, `count` `:222`,
  `last` `:254`, `nth` `:378`, `all` `:2769`, `any` `:2822`, `position`
  `:3067`, `max` `:3181`, `min` `:3217` of
  `core/src/iter/traits/iterator.rs`; `DoubleEndedIterator::next_back`
  `double_ended.rs:94`, `nth_back` `:191`; `ExactSizeIterator::len`
  `exact_size.rs:116`. Signatures from the snapshot; bodies not read.
  Execution evidence: 350 functions, 10,000 cases in `rust-slice.tsv`.
  Native evidence: `RustVectors.iterate` equals the plain Java run.
  Adaptation, stated on each method: consuming functions were measured
  as `it.by_ref().f()`. Negative results: `sum` has no rule (overflow
  panics only with debug assertions); closures have no native form.
- D055 (verified finding, 2026-12-08): integer families and the structs
  `core::num::Saturating`, `core::num::NonZero` of Rust 1.94.1. Signatures
  from the snapshot; bodies not read, except the two facts used as rules
  and confirmed by execution: the mixed-sign overflow flag is the
  same-sign flag inverted when `rhs` has its top bit set, and the `pow`
  loop never squares the base after the last multiplication. Execution
  evidence: every new function agrees with rustc on all cases of
  `rust-families.tsv` (135,054 lines) on the first run of the test;
  1,072 functions also run natively and agree. Signed `midpoint` rounds
  towards zero (measured). Negative results: functions whose overflow
  depends on debug assertions and float functions of unspecified
  precision have no rule; one Java enum cannot hold 2,150 entries (javac:
  "code too large"), so the table rows are a resource file.
- D056 (verified finding, 2026-12-08): trait implementations in rustdoc
  JSON (format 57) of Rust 1.94.1. An `impl` item lists its associated
  types as `assoc_type` items with a `type`; a trait's `generics.params`
  carry `default`; a trait's `bounds` are its supertraits; the `for` of an
  implementation for a reference is a `borrowed_ref`. `tools/rust_snapshot.py`
  now records all four. Finding: the snapshot listed
  `impl Neg for &Saturating<i32>` as `impl core::ops::Neg for core::num::Saturating`
  (reference and arguments dropped); such rows now keep `&`. The item
  count is unchanged (36,514). Execution evidence: the 95 operator
  functions generated from the resolved types agree with rustc on every
  case (`rust-families.tsv`, 143,622 lines) and compile as native
  wrappers with `-D warnings`; `Saturating<i32> % Saturating(-1)` at
  `MIN` panics in rustc, as `i32::strict_rem`. The types derived for
  slice `get` and `index` equal the ones stated by hand before.
  Negative result: blanket implementations are not in the snapshot, so
  types that reach a trait only through one are not resolved.
- D057 (verified finding, 2026-12-08): reach of the signature rules into
  trait implementations of Rust 1.94.1, by `python tools/rjc_dev.py ports
  --reach` (second part; figures in DEVELOPMENT-INFRASTRUCTURE.md). The
  figures are counts of translated signatures, not of working functions:
  a pair counts as native-typed when its Java signature uses only types
  with a native value, assuming a class for the implementor. Findings
  while measuring: a fixed type can name an implementation parameter
  with the trait's own parameter name (`From<T> for Option<T>`), which
  made the translator recurse without end; a projection's subject can
  itself be a projection (`<<P as Deref>::Target as Trait>::Name`).
  Both are handled and the second is covered by the measurement running
  over all 7,975 rows. Limit: blanket implementations are absent, so
  `Into`, `ToOwned`, `ToString` for most types are not counted.
- D058 (verified finding, 2026-12-08; corrects figures in D056 and D057):
  rustdoc JSON lists an implementation in the `impls` of every type its
  header names, not only of the implementing type: `impl From<i32> for i64`
  is in the `impls` of the primitive `i32`. `tools/rust_snapshot.py` wrote
  the row with the listing type as implementor (`impl From<i32> for i32`,
  duplicates as `#2`, `#3`). It now compares the `for` type with the
  listing type (primitive name, or item id) and writes the row only
  with its real implementor. 2,735 rows of `core` removed, none added;
  36,514 items become 33,452. The trait reach figures of D057 were
  measured before this and are replaced in DEVELOPMENT-INFRASTRUCTURE.md.
  Execution evidence for the new rules: 209,634 rustc cases, equal on the
  JVM; 2,839 native wrappers compile with `-D warnings`; 1,202 functions
  run natively. Measured: one `main` holding every test loop took rustc
  more than 20 minutes at about 2,900 members (stopped); one function
  per member takes 36 seconds for generation, compile and run together.
  Negative result: `Shl`/`Shr` of plain integers have no rule (overflow
  depends on the build).
- D059 (verified finding, 2026-12-08): iterator adapters of Rust 1.94.1
  on the JVM. Signatures from the snapshot (`core::iter::Iterator::skip`
  and the others, `core::iter::Skip` … as structs); the standard
  library's bodies were not copied. Each Java body is the documented
  behavior written with `next()` and `nth()` only. Execution evidence:
  `RustIterTest`, 84 chains x 12 endings x 5 slices = 5,040 cases printed
  by a rustc-compiled program, all equal on the JVM at the first run,
  including `step_by(0)` (panics when the adapter is made). Measured
  tool times after the test program split: generation with rustc 19 s,
  full gate with every task rerun 2 min (`NativeExecutionTest` 38 s).
  Not verified: side-effect order of closures where Rust specializes an
  adapter (`Zip` of two slice iterators); the tests observe results only.
- D060 (verified finding, 2026-12-08): native form of the iterator
  adapters. The generated Rust calls `core::iter::Iterator` functions of
  Rust 1.94.1 directly, in wrappers generic over the iterator
  (`tools/generators/generate_iter.py`, `native_rows`); rustc with `-D warnings`
  accepts all of them. Execution evidence: `NativeExecutionTest`, example
  `RustIterators`, same output in a plain Java run and the packaged
  native run for 6 lengths x 7 arguments x 3 functions, including
  `step_by(0)` as a panic. Negative evidence: an iterator used after
  `skip` took it fails the build with rustc's E0382; a closure function
  fails the build before rustc. Not measured: speed against a Java loop.
- D061 (verified finding, 2026-12-08): closures in native code. Rust
  1.94.1 accepts a local declared as
  `let mut x: core::iter::Map<core::slice::Iter<'_, i32>, _>;` and
  assigned later: the closure type is inferred. The generic wrappers
  (`F: FnMut(<I::Item as RjcItem>::Java) -> B`, result
  `core::iter::Map<I, impl FnMut(I::Item) -> B>`) compile with
  `-D warnings`. Execution evidence: `NativeExecutionTest`, example
  `RustIterators.closures`, same output in plain Java and native runs for
  42 inputs. Negative evidence: a lambda with a division and a method
  reference each fail the build before rustc runs. Not verified: order
  of closure calls against Java where an adapter is specialized; speed.
- D062 (verified finding, 2026-12-08): further iterator functions of
  Rust 1.94.1. Behavior checked against rustc, not taken from the
  library's source: `max_by_key`/`max_by` keep the last of several
  greatest items and `min_by_key`/`min_by` the first of several least;
  `map_while` has no stop flag; `take_while` and `fuse` have one;
  `Peekable::next_if` puts a refused item back. Evidence: `RustIterTest`,
  174 chains, 15,750 cases, equal on the JVM at the first run; native
  example `RustIterators.searched` equal in plain Java and native runs.
  Tool time with these: generation with rustc 33 s.
- D063 (verified finding, 2026-12-08): ranges and vector iterators of
  Rust 1.94.1. Checked against rustc for all ten integer types: `nth`
  and `nth_back` of a range leave it empty when they yield `None`
  (`start = end`, `end = start`); `count` of `i64::MIN..i64::MAX` is
  2^64 - 1 and fits `usize` on the 64-bit targets RJC packages; `max` of
  a range is its last value and `min` its first. Source read, not
  copied, for one fact that tests cannot show: `impl Sum for i32` adds
  with `#[rustc_inherit_overflow_checks]`
  (`library/core/src/iter/traits/accum.rs:49-77`), so `sum` depends on the
  build; no rule. Evidence: `RustSourcesTest`, 10,460 cases, equal on
  the JVM at the first run; `NativeExecutionTest` example
  `RustIterators.sources`. Hypothesis, not tested: a 32-bit target would
  panic in `count` of a full 64-bit range ("count overflowed usize").
- D064 (verified finding, 2026-12-08): a fault raised inside a Rust
  closure with `std::panic::resume_unwind(Box::new(fault))` passes
  through std's iterator code (`map`, `fold`, `for_each`, `inspect`,
  `max_by`) and is recovered by `catch_unwind` with
  `payload.downcast::<JavaFault>()`. Rust 1.94.1,
  x86_64-pc-windows-msvc, the only target run. Evidence:
  `NativeExecutionTest`, example `RustIterators.effects`: the native run
  reports `ArithmeticException` and `Panic` for the same inputs as the
  plain Java run (4 and 18 of 42). Not tested: other targets; a fault
  while a `Vec::extend` loop runs (covered by the same `__rjc_catch`,
  not by a test).
- D065 (verified finding, 2026-12-08): block lambdas and method
  references in native code. javac's `MemberReferenceTree` gives the
  referenced method through `Trees.getElement`, as for an invocation;
  `getMode()` separates `Foo::new`. Rust 1.94.1 accepts a closure whose
  body is an immediately called closure with `return`, loops and labels
  inside. Evidence: `NativeExecutionTest`, example
  `RustIterators.blocks`, plain Java and native runs equal for 42 inputs
  (32 values, 10 `ArithmeticException` from inside a loop in a lambda).
- D066 (verified finding, 2026-12-08): `core::ops::RangeInclusive` of
  Rust 1.94.1, checked against rustc for ten integer types, not taken
  from the source: Debug prints `1..=3` and adds ` (exhausted)` after
  the last value was taken; `nth` that lands on `end` yields it and
  exhausts the range; `(i64::MIN..=i64::MAX).count()` and the same for
  `u64`, `isize`, `usize` panic. `Vec<T>: Extend<&T>` and `&[T]:
  IntoIterator` accept a slice where an iterator is expected; a chain of
  `&i32` items with `i32` items is E0271. Evidence: `RustSourcesTest`
  20,760 cases equal on the JVM at the first run; `NativeExecutionTest`
  example `RustIterators.everyday` and
  `chainingReferencesWithValuesFailsTheBuild`.
- D067 (verified finding, 2026-12-08): `ports --reach` listed 2,323
  trait pairs as not provided for types that have a Java class. 1,235
  were not missing work: 510 are operators whose overflow depends on
  rustc's `overflow-checks` (`Add`, `Sub`, `Mul`, `Neg`, `Shl`, `Shr`,
  `Sum`, `Product` of the integers), 725 assign to a `Copy` value; the
  rest of the difference were `Op<&T>` implementations, which are the
  Java method of `Op<T>`. Both groups are now counted apart with the
  reason. Checked against rustc 1.94.1, not taken from the source:
  integer `Div`/`Rem` panic for zero and for `MIN / -1`; `Ord::clamp`
  panics when `min > max`; float `%` equals Java's; an exhausted
  `a..=b` contains nothing and differs from the unexhausted range with
  the same bounds; `Range<i64>` has no `len`. Evidence:
  `RustFamiliesTest` 250,260 cases and `RustSourcesTest` 24,976, equal
  on the JVM at the first run; native example `RustIterators.ranges`.
- D068 (verified finding, 2026-12-08): with `-O -C overflow-checks=on`
  rustc 1.94.1 makes `Iterator::sum` and `product` of the standard
  library panic on overflow in the program that calls them
  (`#[rustc_inherit_overflow_checks]`, `library/core/src/iter/traits/accum.rs`):
  the native example's `(1..=n).product()` for `n = 50` and
  `I32.shl(1, 40)` return a panic, as the JVM bodies do. Checked against
  rustc for ten integer types: `a << b` with `b` of the same type
  panics when `b` is negative or not below the width; `-a` panics for
  `MIN`; `Vec::default()` has capacity 0; a clone of a vector is equal
  to it and independent. The capacity of a clone is not compared: Rust
  does not specify it. Evidence: `RustFamiliesTest` 255,610 cases,
  `RustSourcesTest` 27,196, equal on the JVM at the first run;
  `NativeExecutionTest` examples `summed`, `multiplied`, `shifted`,
  `cloned`. Not measured: the run-time cost of the checks.
- D069 (verified finding, 2026-12-08): float elements, checked against
  rustc 1.94.1 for `f32` and `f64`: `[].iter().sum::<f32>()` is `-0.0`
  and `product` is `1.0`; `dedup` keeps two neighbouring `NaN` and
  reduces `-0.0, 0.0` to `-0.0`; `contains(NaN)` is false; `is_sorted`
  is false for a slice with a `NaN` between values; `Debug` prints
  `f32::from_bits(1)` as `1e-45` and the smallest `f64` as `5e-324`
  (Java: `1.4E-45`, `4.9E-324`), switches to an exponent below `1e-4`
  and from `1e16`, and prints `inf`, `-inf`, `NaN`, `-0.0`. Evidence:
  `RustVecTest` 5,108 cases (with the `Debug` text of 32 bit patterns
  per type), `RustSliceTest` 13,120, `RustSourcesTest` 27,336, equal on
  the JVM after the two fixes; `NativeExecutionTest` example
  `RustIterators.floats`. Negative result kept: the first run differed
  in exactly those two places. Not verified: Java before 19, where
  `Float.toString` may print more digits than the shortest.
- D070 (measurement, 2026-12-08; one machine, in-process timing, not a
  general claim): `benchmarks/current`, Ryzen 9 7940HS, Temurin 25.0.3,
  rustc 1.94.1. Best ns per unit, Java arrays / RJC native: arithmetic
  loop 1.31 / 1.31; near-empty call 0.77 / 5.2; checked `sum` of `i64`
  0.21 / 0.26; wrapping `fold` 0.21 / 0.088; `sort_unstable` of `i32`
  37.5 / 10.1; `f64` `fold` 0.60 / 0.60. Negative results kept: native
  code is not faster for scalar arithmetic or a float fold, is slower
  for a small call (boundary about 4.4 ns), and the overflow checks of
  D-2026-12-08-04 make Rust's `sum` slower than the Java loop. The
  library's JVM bodies ran 2.7 to 39 ns per unit in the same kernels.
  Raw output: `benchmarks/results/2026-12-08/`.
- D071 (source finding and measurement, 2026-12-08): OpenJDK jdk-25+36,
  `src/java.base/share/classes/java/lang/foreign/Linker.java` lines
  894-919 (`Option.critical(boolean allowHeapAccess)`: "extremely short
  running time", no upcalls, heap segments passed as a temporary
  address); `jdk/internal/foreign/abi/CallingSequence.java` 191-197
  (`needsTransition()` is `!isCritical()`);
  `src/hotspot/cpu/x86/downcallLinker_x86_64.cpp` 138, 213-223, 281-296
  (a critical stub writes no `_thread_in_native` state and has no
  safepoint poll on return; objects may be passed only without the
  transition). Consequence, not measured: a safepoint requested during
  a critical call waits for the call to return. Measured
  (`benchmarks/boundary`, one machine): near-empty call 0.83 ns Java,
  4.93 ns downcall, 3.97 ns critical; `int[]` as heap segment 0.10 ns
  per element, equal to off-heap. Negative results kept: baseline SSE2
  library code ran 3.2x slower (0.326 vs 0.100 ns) after a JIT caller
  that makes the heap segment per call, removed by `-XX:UseAVX=0`, by
  `-C target-cpu=x86-64-v3`, or by `vzeroupper` on entry (cause in the
  JDK not traced: hypothesis); `x86-64-v3` gave 3x for a widening sum
  and no change in the six kernels of D070.
- D072 (implementation and measurement, 2026-12-08): slice parameters,
  D-2026-12-08-05. Verified: `RustSlices` through `NativeExecutionTest`
  prints the same results and array hashes on a plain JVM, natively with
  arrays lent (critical call on the Java heap), and natively with
  `-Drjc.native.borrowLimitElements=0` (all copied); an overlapping
  writable pair is refused natively and allowed on the JVM. Measured
  (`benchmarks/current`, one machine, best ns per element, Java /
  native): sum 16: 0.19 / 0.73; sum 4,096: 0.057 / 0.11; sum 65,536:
  0.060 / 0.15; sort 4,096: 10.6 / 5.3; sort 65,536: 35.5 / 8.2.
  Negative results kept: the sum is slower natively at every size; the
  first build failed in rustc with E0499 for
  `values.set(i, values.index(i) * f)` on a `&mut` slice parameter.
  Not verified: a concurrent writer, safepoint delay of a critical
  call, any machine or JVM other than this one.
- D073 (implementation and measurement, 2026-12-08): processor levels,
  D-2026-12-08-06. Verified on a Ryzen 9 7940HS: the JAR holds both
  libraries; all eight `NativeExecutionTest` examples print the same
  with the chosen (x86-64-v3) and the baseline library. Measured, best
  ns per element, baseline / v3 / JIT: slice sum 4,096: 0.11 / 0.036 /
  0.052; 65,536: 0.15 / 0.085 / 0.058; 16: 0.72 / 1.0 / 0.19. Negative
  results kept: v3 is slower at 16 elements, and changes nothing for
  sort, the in-region `i64` sum, the arithmetic loop and the float
  fold. Not verified: a machine without AVX2.
- D074 (negative result, 2026-12-08): a lent, unchecked slice call no
  longer takes the per-thread scratch memory. Measured before and
  after, slice sum of 16 elements: 0.72-0.74 ns per element with the
  baseline library, 1.0-1.2 with x86-64-v3; no change. The 12 to 18 ns
  of a slice call are not explained by the scratch memory; cause open.
- D075 (implementation and measurement, 2026-12-08): native objects
  and the single panic guard, D-2026-12-08-07 and -08. Verified:
  `Particles` equal on a plain JVM and natively (both libraries);
  use after close and use from another thread refused natively; twelve
  rule violations fail the build; all nine native examples pass with
  the guard, `RustIntegers` panics equal to rustc's. Measured
  (`Bodies`, one machine, best ns per element, Java / native with
  catch per call / native with one guard): indexed step, 1,000
  elements: 0.07 / 4.5 / 0.077; 100,000: 0.13 / 4.5 / 0.12; fold:
  0.55 / 0.57 / 0.57; one call: 0.6 / 8.4 / 8.4 ns. Negative results
  kept: the first native-object build was 30 to 60 times slower than
  Java in the indexed loop; the float fold gains nothing; a call costs
  8 ns. Machine note: absolute times rose about 1.6 times for Java and
  native rows alike later that day; only in-run ratios are compared.
- D076 (implementation, 2026-12-08): native-object methods call each
  other and take slices. Verified: `Particles` with `stepTwice`
  (public and private callee, `this.` form), `load(SliceF64)` and
  `store(SliceMutF64)` at 0, 3 and 5,000 elements prints the same on a
  plain JVM, natively lent and natively copied; a `store` into a longer
  array panics in all three. `RustSlices.scale` again uses
  `values.set(i, values.index(i) * f)`: the limit recorded in D072 is
  gone. Not verified: a closure that captures the object.
- D077 (implementation, 2026-12-08): several native object classes in
  one JAR. Verified: `ParticlesApp` with `Particles` (primary) and
  `Tally` (helper source), objects of both classes alive at once, a
  panic in each, equal on a plain JVM and natively with both
  libraries; a helper object without constructor or with a written
  `close()` fails the build. Not verified: two helper object classes;
  an object class in another package is refused, untested.
- D078 (implementation, 2026-12-08): a native object held by native
  code is a Rust value. Verified: `Particles` with a `Tally` field and
  a `Tally` local inside a method (calls, panic of the held object)
  prints the same on a plain JVM and natively; a constructor that may
  fail is called with `?`; a second name for the object, `close()` on
  it, a class holding itself and a call on an unnamed fresh object fail
  the build. Not measured: speed of calls on a held object (plain Rust
  calls, expected to inline; no benchmark yet). Not verified: a
  non-final object field assigned a second time; object locals in
  static native methods beyond the rule tests.
- D079 (implementation and measurement, 2026-12-08): native objects
  as parameters. Verified: `ParticlesApp` passes objects between
  `Tally` objects and into `Particles` (which passes one on to the
  object it holds), equal on a plain JVM and natively; `a.absorb(a)`
  prints 9 on the JVM and throws `IllegalArgumentException` natively;
  four misuse cases fail the build. Measured (`Bodies`, best ns per
  call of a small method, Java / held / lent / one boundary call
  each): 16 per entry 0.78 / 0.91 / 0.87 / 5.7; 100,000 per entry
  0.775 / 0.78 / 0.78 / 5.8. Negative results kept: no gain over the
  JIT for this kernel; per-element boundary calls 7 times slower.
- D080 (implementation and measurement, 2026-12-08): JNI boundary,
  D-2026-12-08-09. Source evidence: OpenJDK `jni.h` of Temurin
  22.0.2 (`include/jni.h`, GPLv2 with Classpath exception), `struct
  JNINativeInterface_` lines 214 to 778; indices counted by script:
  FindClass 6 (line 225), ThrowNew 14 (line 246),
  GetPrimitiveArrayCritical 222 (line 739),
  ReleasePrimitiveArrayCritical 223 (line 741); `JNI_ABORT` line 173.
  Verified on Temurin 21.0.4: seven examples equal to a plain JVM
  (among them 152,871 lines of integer results and panics), slices
  lent and copied, four refusal rules. Measured (`Bodies`, best ns):
  call that may fail 4.6 (foreign-function API 8.3), call that cannot
  4.2 to 4.8 (5.7); indexed loop per element 0.12 at 1,000 and 0.16
  at 100,000 (0.077 and 0.12 with the x86-64-v3 library, which the
  JNI JAR lacks). Negative results kept: baseline-only library is 1.3
  to 1.6 times slower in that loop; two examples with `int[]`
  parameters do not build for JNI. Hypothesis, not verified: holding
  an array with GetPrimitiveArrayCritical delays garbage collection
  on Java 21's G1 (region pinning is JEP 423, Java 22).
- D081 (implementation and measurement, 2026-12-08): x86-64-v3
  library on the JNI boundary. Source evidence: `jni.h` of Temurin
  21.0.4 and 22.0.2, `RegisterNatives` entry 215 of `struct
  JNINativeInterface_` (counted by script in both headers; 235
  entries), `JNINativeMethod` lines 180 to 184. Verified on Temurin
  21.0.4, Windows x86-64: the binding class calls `n_built` before
  (baseline library) and after `n_adopt` and requires level 3 after;
  seven examples report level 3 and print the same as a plain JVM,
  and level 1 with `-Drjc.native.cpuLevel=baseline`. Measured
  (`Bodies`, best ns per element, baseline / x86-64-v3): 1,000
  elements 0.125 / 0.085 to 0.089; 100,000 elements 0.15 / 0.12; 16
  elements 0.77 / 0.84 to 0.86 (negative, as on the other boundary);
  call cost unchanged. Not verified: a processor without AVX2; HotSpot
  source for rebinding a method the JIT has compiled (here only
  `n_abi`, `n_cpu` and `n_built` are bound before, all in the class
  initializer).
- D082 (implementation, 2026-12-08): the two `int[]` forms of the
  first array ABI over JNI. Verified on Temurin 21.0.4:
  `PrimitiveFamily` and `Arithmetic` equal to a plain JVM, and
  `OutOfMemoryError: RJC native memory budget exceeded` with a budget
  of 0. Not measured. Difference kept: the JNI boundary lends a short
  read-only `int[]`, the other boundary copies it.
- D083 (implementation, 2026-12-08): multi-release JAR for both
  boundaries, D-2026-12-08-10. Mechanism: JEP 238 (`Multi-Release:
  true`, `META-INF/versions/22`), used as the JDK provides it; no
  OpenJDK source read for it, the evidence is the run. Verified: nine
  examples from one JAR on Temurin 21.0.4 (JNI) and on the test JVM
  (foreign-function API). Not verified: class loaders of mod loaders,
  a combined multi-target JAR, Java 17.
- D084 (measurement, 2026-12-08): JNI against the foreign-function
  API on Temurin 25.0.3, `Kernels`, two rounds each. Call 3.58 to
  3.66 ns against 5.27 to 5.29; twelve kernels otherwise equal within
  the spread; lent 4,096-element sum 0.057 against 0.043 to 0.055.
  Negative result for the foreign-function API as the faster
  boundary. Hypotheses not tested: pause behaviour while arrays are
  lent, contention, startup.
- D085 (implementation, 2026-12-08): Java 17, D-2026-12-08-11. Method:
  the runtime outside the foreign-function set compiled with javac 25
  `--release 17`, errors counted until none: 20 record patterns, 28
  `Math.unsignedMultiplyHigh`, 2 `WrongThreadException`. Source
  evidence: OpenJDK `jdk-25+36`
  `src/java.base/share/classes/java/lang/Math.java` lines 1420 to
  1437 (`@since 18`; computed as `multiplyHigh` plus each factor where
  the other is negative; GPL-2.0 with Classpath exception, read, the
  arithmetic rewritten). Verified: nine examples on Temurin 17 from a
  JAR built for release 17, each equal to its plain Java 17 run. Not
  verified from source: `@since 19` of `WrongThreadException` (the
  compile error for release 17 is the evidence). Negative result:
  release 11 and 8 fail on records, sealed interfaces and type
  patterns across the generated library.
- D086 (implementation, 2026-12-08): Java 8 and 11, D-2026-12-08-12.
  Measured first (scan of 175 runtime classes against `rt.jar` of
  Corretto 1.8.0_432): 10 records, 30 `ObjectMethods` sites, 3 sealed,
  16 nest groups, 92 `StringConcatFactory` sites, and `Cleaner`,
  `HexFormat`, `Math.fma`, `Math.multiplyHigh`, range `Arrays.equals`,
  `Path.of`, `transferTo`, two `Optional` methods; no private
  interface methods. Source evidence: `lib/ct.sym` of Temurin 25.0.3
  (20,668 entries, 167 release groups; layout read from the file
  itself). `multiplyHighPortable` is the algorithm of Warren,
  Hacker's Delight 8-2, which OpenJDK `Math.java` (`jdk-25+36`, lines
  1400 to 1418) also uses; written from the algorithm. Verified: nine
  examples on Corretto 1.8.0_432 with `-Xverify:all`; rewritten
  records equal to javac's on the test JVM. Found by running on Java
  8: its texts for a bad index and a negative size differ (`-1`, no
  message). Java 11 verified later the same day on Microsoft JDK 11.0.33.1
  (nine examples). Not verified: the documented results of
  `ObjectMethods` from OpenJDK source (the evidence is the comparison
  with javac's records); HotSpot 8 `ThrowNew` with a null message from
  source (the Java 8 run of `Arithmetic` is the evidence). Negative
  result kept: with the library's tests on the older JVMs, one case
  of 5 test classes failed on 8, 11 and 17 alike, `Vec<f32>::debug`
  of bits 1510874057 (rustc `9999999000000000.0`, JVM
  `9999999200000000.0`); cause `Float.toString` before JDK-4511638
  (Java 19). The one probe value decides for `double` too; not
  verified separately for `double` beyond the rustc cases passing.
  Pending:
  Retrolambda, D8 desugaring, Jabel, JvmDowngrader as precedents.


- D087 (implementation, 2026-12-08): float functions with an open
  result, D-2026-12-08-13. Source read: rustc 1.94.1 (`e408947bf`)
  `library/core/src/num/f64.rs` 939 to 968 (`max`, `min` are
  `maxnumf64`, `minnumf64`), 1937 (`powi` is `powif64`), 2007
  (`abs_sub` is `libm::fdim`); `library/std/src/num/f64.rs` 508
  (`log`), 1093 to 1153 (`asinh`, `acosh`, `atanh`). Measured:
  rustc's assembly for `f32::powi` on x86_64-pc-windows-msvc calls
  `powf`; program printed `inf -15.625 inf` for
  `powi(-2.5, 2147483647)`, `powi(-2.5, 3)`, `powf(-2.5, 2147483647 as
  f32)`. 11 of 56 functions differ from rustc by 1 ulp on some case
  (`cbrt`, `exp_m1`, `powf` for both; `atan2`, `atanh`, `cosh`,
  `log2`, `tan` for `f64`), same cases on Java 8, 11, 17, 22 except
  one `f64::powf` case on one JVM. Not verified: other targets;
  compiler-rt source for the `powi` loop (written from the known
  algorithm, agrees with rustc on every compared case).
- D088 (implementation, 2026-12-08): `char`, D-2026-12-08-14.
  Evidence is rustc 1.94.1 itself: `char::UNICODE_VERSION` printed
  17.0.0; ranges per function printed by a program over all scalar
  values (`is_alphabetic` 761 ranges and 147,421 values,
  `is_alphanumeric` 844 and 149,106, `is_numeric` 146 and 1,924,
  `is_lowercase` 677 and 2,595, `is_uppercase` 660 and 2,006,
  `is_whitespace` 10 and 25, `is_control` 2 and 65). Source of the
  panics not read in `library/core/src/char/methods.rs`; the rustc
  cases decide them (`to_digit` and `is_digit` panic for a radix
  outside 2 to 36, `from_digit` above 36). Hypothesis not tested:
  that Java 8's `Character.isLetter` differs from Rust's
  `is_alphabetic`; the design does not depend on it, because the
  JVM's tables are not used.

### String results across the boundary (2026-12-09)

- Verified: a thread-local UTF-8 slot plus a take export returns a Rust
  `String` to Java without Rust memory outliving the call. FFM
  (critical downcall into a heap `byte[]`) and JNI (pinned or copied
  `u8` slice) produce output identical to plain Java for ASCII,
  two-byte and four-byte text (`RustVectors.repeat/echo/pick`).
- Not measured: the cost of the second downcall. Hypothesis: for short
  strings it dominates the transfer; a single-call form (Java passes a
  buffer sized by a guess) is a candidate once measured.

### Iterator batch (2026-12-09)

- Verified: Rust's `Iterator::eq` calls the other iterator's `next`
  once after this one ends, and the Java body does the same; the
  differential test with `inspect` and `by_ref` chains agrees on all
  21,565 new cases.
- Verified constraint: a generic item order on the JVM is wrong for
  unsigned items (signed Java boxes), so ordering functions stay on
  element-typed classes.

### Atomics (2026-12-09)

- Verified from source: rust-src 1.94.1 `core/src/sync/atomic.rs`
  panics for a release/acq-rel load (4030-4031), an acquire/acq-rel
  store (4015-4016) and a release/acq-rel failure ordering (4147-4148);
  `fetch_update` loads with the fetch ordering and loops on
  `compare_exchange_weak` (3452-3464).
- Verified: JVM volatile and CAS operations give the same single-thread
  results on all 45,914 cases, and lose no update with 8 threads.
- Hypothesis, not measured: a `lazySet` for Relaxed/Release stores is
  faster on the JVM.

### Slices part 1 (2026-12-09)

- Verified from source: `binary_search_by` at rust-src 1.94.1
  `core/src/slice/mod.rs` 2970-3000 has no early exit, so the index of
  a duplicate is fixed by the algorithm; the Java body has the same
  steps and agrees on every case.
- Verified: Rust's ASCII whitespace for `trim_ascii` excludes 0x0B.

### Slices part 2 (2026-12-09)

- Verified from source (rust-src 1.94.1 `core/src/slice/iter.rs`):
  - `SplitInclusive` starts finished on an empty slice (569).
  - Its `next_back` ignores the last element (635-660).
  - `GenericSplitN` returns the rest through `finish` when one count is
    left (1105-1135).
  - `Windows::nth_back` empties the slice when exhausted (1416-1430).
  - Every walk (front, back, alternating) agrees with rustc on all
    cases.
- Verified: rustc compile time grows faster than the size of a single
  function. 1,656 closure blocks in one `main` took more than 10
  minutes; split into one function per member, the whole program
  compiles in about 1 minute.

### Collections part 1 (2026-12-09)

- Verified from source (rust-src 1.94.1 `vec_deque/mod.rs`):
  - Every operation keeps the elements at `head..head+len` modulo the
    capacity, so the state Rust exposes is (capacity, head, elements).
  - `clear` resets the head to 0 (1920).
  - `insert` and `remove` move whichever side is shorter (2405, 2485).
  - Agreement on 16,032 cases, including wrapped states.
- Verified from source (`binary_heap/mod.rs`):
  - `pop` uses `sift_down_to_bottom`, then `sift_up` (836).
  - `retain` rebuilds from the first removed index (1000, 494).
  - `append` swaps the heaps when the receiver is shorter (938).
  - Agreement on 1,870 cases.

### Collections part 2 (2026-12-09)

- Verified: what a `BTreeSet`/`BTreeMap` shows a caller (Debug,
  first/last, pop, split_off, append, retain) depends only on the
  elements and the key order, never on the node layout. Agreement on
  3,970 cases, including unsigned keys whose Java carriers are
  negative.

### Collections part 3 (2026-12-09)

- Pinned: hashbrown 0.16.1 (cargo registry copy), the version in
  `library/std/Cargo.toml` line 23 of rust-src 1.94.1.
- Verified from source:
  - `find_or_find_insert_index` (raw/mod.rs 1161) reserves before the
    lookup.
  - `erase` (3249) chooses EMPTY or DELETED from the neighbouring
    groups, so capacity after a removal depends on hash placement.
- Verified by differential tests: capacity after with_capacity,
  inserts, reserve, shrink_to and clear agrees on 4,590 cases on
  x86_64.
- Hypothesis, not tested: on 8-wide-group targets (aarch64 NEON) the
  smallest tables differ.

### Collection iterators (2026-12-09)

- **Verified from rust-src 1.94.1:**
  - `DoubleEndedIterator` and `ExactSizeIterator` impls per iterator
    type: vec_deque iter/drain/into_iter; binary_heap; btree set/map; std
    hash set/map. Hash iterators are not double-ended, and BTree `Range`
    has no `len`.
  - VecDeque `Drain` drop (drain.rs 94-230): the side that moves is chosen
    by comparing head_len and tail_len.
  - `core::slice::range` (index.rs 908) checks the end against len before
    the start.
  - `BTreeMap::range` on an empty map returns before any bound check
    (map.rs 1277); the differential tests found this.
- **Verified by differential tests:** about 7,190 iterator cases, all
  equal.
- **Hypothesis, not measured:** reading the collection through
  `java.util` iterators costs more than an array walk. The cost has not been
  benchmarked.

### &mut access and the entry API (2026-12-09)

- **Verified from source:**
  - hashbrown 0.16.1 `rustc_entry` (rustc_entry.rs 34-53) reserves only for a vacant key, and
    the vacant insert does not grow (512).
  - `PeekMut` drop sifts only after a `DerefMut` (binary_heap/mod.rs 308-320).
  - `PeekMut::pop` does not sift (434-448).
- **Verified by differential tests:**
  - Writes through places appear in the state after the call.
  - The heap is re-sifted after a `peek_mut` write.
  - HashMap capacity after `entry` on a full table matches.
  - About 9,860 cases.
- **Hypothesis, not measured:** a boxed `Place` per element costs allocation on `iter_mut`. A
  primitive-specialized place may be faster; it has not been benchmarked.

### LinkedList, extract_if and Vec closures (2026-12-09)

- **Verified from rust-src 1.94.1** (`alloc/src/collections/linked_list.rs`, `btree/map.rs`,
  `vec/{mod,extract_if}.rs`):
  - LinkedList `append` swaps when self is empty (481-498). `split_off` asserts with "Cannot split
    off at a nonexistent index" (1002), returns `[at, len)` and walks from the nearer end
    (1011-1027). `contains` is `iter().any(|e| e == x)`, PartialEq (717-722).
  - LinkedList `ExtractIf::next` reads the next node before it calls the predicate (1971-1986). It
    has no `Drop`.
  - BTree `extract_if_inner` goes to `lower_bound(start)` (1483). `next` tests only the end bound
    (2050-2055). No bound check panics.
  - Vec `ExtractIf::new` calls `slice::range` at construction and sets the length to 0. `Drop`
    moves the tail (extract_if.rs). `dedup_by` calls `same_bucket(&mut *current, &mut *prev)`
    (2548). `dedup_by_key` is `dedup_by(|a, b| key(a) == key(b))` (2505). `resize_with` reserves
    once through `extend_trusted` (3057, 3933). `pop_if` tests `last_mut` (2758).
  - `java.util.TreeMap.deleteEntry` copies the successor's key and value into an entry with two
    children (OpenJDK behavior relied on by ordering the item before `remove` in
    `Ends.extracting`; not a Rust fact).
- **Verified by differential tests:** 12,380 new rustc cases (LinkedList 2,220, extract_if on the
  BTree and hash collections, Vec functions 5,910), all equal. That includes inverted and empty
  BTree ranges and early drop after one `next`.
- **Hypothesis, not measured:** Vec `extract_if` moves the tail once per removed element (O(n·k)),
  where Rust moves it once. The node-per-element LinkedList allocates one Java object per element,
  as Rust allocates one node.

### try_reserve (2026-12-09)

- **Verified from rust-src 1.94.1 and hashbrown 0.16.1:**
  - raw_vec/mod.rs: `try_reserve` grows only when `additional > cap - len` (735). `grow_amortized`
    checks `len + additional` first (502), then takes `max(2 cap, required, min_non_zero_cap)`
    (506-507). `grow_exact` takes the required length (766). `finish_grow` turns a layout error into
    CapacityOverflow (867-873) and an allocator failure into AllocError with the new layout (549).
  - VecDeque `try_reserve` (1148-1160) and `try_reserve_exact` (1100-1112) check
    `len.checked_add(additional)`, then grow and call `handle_capacity_increase`. BinaryHeap and String
    delegate to their Vec (binary_heap/mod.rs 1203, 1239; string.rs 1304, 1345).
  - String `extend_from_within` (1147-1157) and `replace_range` (2075-2092) check `slice::range`
    first, then the char boundaries.
  - hashbrown `try_reserve` (raw/mod.rs 975-987), `capacity_to_buckets` (105-165, `checked_mul(8)`
    then `next_power_of_two`) and `calculate_layout_for` (218-237).
- **Verified by running rustc 1.94.1 (Windows x64):** the Debug texts `TryReserveError { kind:
  CapacityOverflow }` and `TryReserveError { kind: AllocError { layout: Layout { size: N, align: 4
  (1 << 2) }, non_exhaustive: () } }`. A request of 2^58 or more elements failed to allocate.
- **Verified by differential tests:** 4,796 cases, all equal (Vec, VecDeque, BinaryHeap, String,
  HashSet).
- **Hypothesis:** the AllocError cases are the same on Linux and macOS, because 2^58 bytes exceeds
  every 64-bit target's address space. This was run on Windows only.

### size_hint (2026-12-09)

- **Verified from rust-src 1.94.1:**
  - Adapters, core/src/iter/adapters: skip.rs 91-101, take.rs 60-75, step_by.rs 230-249
    (`first_take`), chain.rs 182-201, zip.rs 220-234 (the general impl; the TrustedRandomAccess one
    gives the same numbers for these pipelines), flatten.rs 531-549 (outer iterator fused), filter.rs
    118, filter_map.rs 126, take_while.rs 59, skip_while.rs 65, map_while.rs 49, fuse.rs 75,
    peekable.rs 76-89. Map, Enumerate, Copied, Cloned, Inspect and Rev forward the inner hint.
  - Sources: empty.rs 47, once.rs 78, once_with.rs 98, repeat.rs 87 (`(usize::MAX, None)`),
    repeat_n.rs 125, repeat_with.rs 97, successors.rs 61. from_fn.rs has no size_hint.
  - Slices, core/src/slice/iter.rs: Split 482, SplitInclusive 622, RSplit 985, GenericSplitN
    1129-1135, Windows 1367, Chunks 1517, ChunksMut 1694, ChunksExact 1904, RChunks 2350, RChunksMut
    2510, RChunksExact 2717, ChunkBy 3051.
  - Ranges, core/src/iter/range.rs 861-867 and 1264-1271.
  - Collections: btree/map.rs 2077-2084 (ExtractIf: the map length), set.rs 1978-1987 (Difference),
    2077-2080 (Intersection), 2107-2111 (Union); vec/extract_if.rs 101-103; linked_list.rs 1988;
    hash/set.rs 1851-1854 (ExtractIf). BTree Range and RangeMut have no size_hint.
- **Verified by differential tests:** about 11,500 new cases, all equal.
- **Found by the new tests:** `FlatMap` did not fuse its outer iterator, and `Ends.meeting` read
  ahead (decision D-2026-12-09-23).
- **Researched for Vec::splice and extend (not implemented):**
  - vec/splice.rs Drop: fill the gap, `move_tail(size_hint lower)` and fill again, then collect the
    rest and `move_tail(collected.len())`. With no tail it calls `extend`.
  - vec/spec_extend.rs: TrustedLen iterators use `extend_trusted` (mod.rs 3924-3953: one
    `reserve(upper)`, and a panic "capacity overflow" without an upper bound). Others use
    `extend_desugared` (3897-3919: `reserve(lower + 1)` when full). `vec::IntoIter` and `slice::Iter`
    append the slice.
  - TrustedLen (unstable trait): slice Iter, Windows, Chunks, ChunksMut, ChunksExact(Mut),
    RChunks(Mut), RChunksExact(Mut); vec IntoIter and Drain; VecDeque Iter, IterMut, IntoIter;
    BTreeMap Iter, IterMut, IntoIter, Keys, Values, ValuesMut, IntoKeys, IntoValues; BTreeSet Iter,
    IntoIter; ranges of TrustedStep types; Empty, Once, OnceWith, Repeat, RepeatN, RepeatWith; Chain
    and Zip of two, Rev, Map, Copied, Cloned, Enumerate, Fuse, Peekable and Take of one; Skip and
    StepBy of a TrustedRandomAccess iterator.
  - TrustedRandomAccess: slice Iter, the chunk and window iterators, VecDeque Iter and IterMut,
    `Range` of all ten integer types on 64-bit targets (range.rs 947-961); Copied, Cloned,
    Enumerate, Fuse, Map, Skip and Zip of such. Vec IntoIter has only the NoCoerce form, so
    `Skip<vec::IntoIter>` is not TrustedLen.
  - **Proposal:** an internal `trustedLen()` and `trustedRandomAccess()` test on Iterator, carried by
    each adapter as Rust's bounds say, so that Vec `extend` reserves as Rust does. Then splice.
    **Done** (D-2026-12-09-24).
- **Verified from rust-src 1.94.1 (extend, from_iter, splice):** spec_from_iter.rs (vec `IntoIter`:
  buffer reused when not advanced or `len >= cap / 2`), spec_from_iter_nested.rs (TrustedLen
  `with_capacity(upper)`; otherwise `max(MIN_NON_ZERO_CAP, lower + 1)` after the first item),
  splice.rs Drop 56-104, `fill` 110-131, `move_tail` 135-149 (`reserve(tail_start + tail_len,
  additional)`).
- **Verified by differential tests:** extend and collect with capacities; splice with five
  replacement kinds, 4,960 cases. The native example agrees with the JVM after the native wrappers
  call Rust's own extend and from_iter.
- **Pending:** in-place collect (in_place_collect.rs: `in_place_collectible` by size and alignment,
  the destination capacity from the source's bytes). **Done** (D-2026-12-10-04). Native `fromIter` of a vec `IntoIter` does not
  reuse the buffer. Other collections' extend (VecDeque, String): **done** (D-2026-12-10-01).

### Option and Result iterators (2026-12-10)

- **Verified from rust-src 1.94.1:** core/src/option.rs 2476-2600: `Iter`, `IterMut` and `IntoIter`
  each wrap the private `Item { opt: Option<A> }`, whose `next` and `next_back` are both
  `self.opt.take()` and whose `size_hint` is the exact 0 or 1; all three implement
  DoubleEndedIterator, ExactSizeIterator, FusedIterator and (unstable) TrustedLen. result.rs
  1975-2104: the same three types hold `Option<&T>`, `Option<&mut T>`, `Option<T>` made by
  `self.ok()`-style matches, with the same four traits. `into_iter` for `Option<T>` (option.rs 2284)
  and `Result<T, E>` (result.rs 1939).
- **Verified by differential tests:** 30 cases (`rust-option.tsv`): len, size_hint before and after
  one step, both steps, from the front and from the back, and for `iter_mut` the value left after a
  write through each item; all equal.
- **FromIterator, Sum, Product (verified from source):** all six impls (option.rs 2643, result.rs
  2111, iter/traits/accum.rs 200-320) are `try_process` (iter/adapters/mod.rs 152). `GenericShunt`
  (144-229): `next` is `try_for_each(ControlFlow::Break)`, so it pulls until one item and stores a
  breaking item as the residual; it does not check the residual before pulling again; `size_hint`
  is `(0, Some(0))` with a residual, else `(0, upper)`; SourceIter/InPlaceIterable forward.
- **Verified by differential tests:** 29 cases, items pulled, results, Vec capacity (4 for 3
  items, 8 for 5: Vec's from_iter starts from lower bound 0; 10 kept in place); all equal.
- **Pending:** `as_slice` (generic slices); trait implementation tags.

### Option and Result on a place (2026-12-10)

- **Verified from rust-src 1.94.1:** core/src/option.rs: `take` is `mem::replace(self, None)`;
  `insert` writes `Some(value)` then unwraps through `as_mut`; `get_or_insert_with` writes only on
  `None`; `take_if` is `if self.as_mut().map_or(false, predicate) { self.take() } else { None }`, so
  the predicate's changes stay when it says false. core/src/result.rs `flatten` (stable 1.89),
  `transpose`, `copied`.
- **Verified by differential tests:** 48 cases (`rust-option.tsv`), including `take_if` with a
  predicate that changes the payload and returns false; all equal.
- **Pending:** `cloned` (needs a Java form of Clone), the `Default` functions, `iter`/`iter_mut`.

### Option and Result combinators (2026-12-10)

- **Verified from rust-src 1.94.1:** core/src/option.rs (`is_none_or` 710, `unwrap_failed` 2198),
  core/src/result.rs (`expect` 1185, `expect_err` 1293-1298, `unwrap_err` 1329, `unwrap_failed`
  1866-1878: `panic!("{msg}: {error:?}")`). Every added function is a match on the variant.
- **Verified by differential tests:** 96 new cases, all equal (618,953 in all).
- **Proposed, not implemented:** the `&mut self` functions (`take`, `replace`, `insert`,
  `get_or_insert*`, `take_if`, `as_mut`) on a `Place<Option<T>>`; `flatten`, `transpose`, `unzip`,
  `copied`/`cloned` as static functions over the constrained type argument.

### In-place collect (2026-12-10)

- **Verified from rust-src 1.94.1:** alloc/src/vec/in_place_collect.rs: `in_place_collectible`
  168-190 (alignments equal, `size_of::<SRC>() * MERGE_BY >= size_of::<DEST>() * EXPAND_BY`),
  `needs_realloc` 192-209, the `SpecFromIter` impl for `InPlaceCollect` 227-245, `from_iter_in_place`
  249-300 (`dst_cap = src_cap * size_of::<SRC>() / size_of::<DEST>()`, the source's remaining items
  dropped and its allocation forgotten). `SourceIter` and `InPlaceIterable` impls: core adapters
  cloned, copied, enumerate, filter, filter_map, inspect, map, map_while, scan, skip, skip_while,
  take, take_while, zip (first side), array_chunks (unstable), GenericShunt; vec and BinaryHeap
  `IntoIter` (vec/into_iter.rs 525-540, binary_heap/mod.rs 1665-1676). Flatten, FlatMap, Fuse and
  Peekable are SourceIter only. The specialization for a bare vec `IntoIter` (spec_from_iter.rs) is
  more specific and wins.
- **Verified by differential tests:** 126 new cases (same type through five adapters, five
  same-size type changes, one size change), all equal.
- **Pending:** `Scan` and the `try` collect (GenericShunt) have no Java form yet; BinaryHeap
  `IntoIter` as an in-place source (`into_vec`-like); the native gap for a bare `IntoIter`.

### HashMap::try_reserve (2026-12-10)

- **Verified from source (hashbrown 0.16.1, as pinned for D-2026-12-09-22):** `TableLayout::new::<T>`
  takes `size_of::<T>()` and `max(align_of::<T>(), Group::WIDTH)`; for `(K, Box<i32>)` that is 16 and
  16 for every integer key. The set's rule (reserve_rehash, capacity_to_buckets,
  calculate_layout_for) applies with that size.
- **Verified by differential tests:** `HashMap<K, Box<i32>>::try_reserve` for every key type over
  the reserve sizes and states, 500 cases, all equal.
- **Verified from source:** hashbrown 0.16.1 control/group/mod.rs 1-39 picks SSE2 (16-byte
  groups, sse2.rs) on x86/x86_64, NEON (8 bytes, `uint8x8_t`, neon.rs 17) on little-endian aarch64,
  else a machine word (generic.rs 13-19). raw/mod.rs 133-138 gives the small-table minimum
  capacity by `(Group::WIDTH, entry size)`; 205-215 sets `ctrl_align = max(align, WIDTH)`;
  218-237 adds `buckets + WIDTH` control bytes. Three of the six packaged targets are aarch64.
- **Hypothesis to check on hardware:** an aarch64 JVM now gives Rust's aarch64 capacities. Not run
  on an aarch64 machine yet.

### Set-operation size_hint (2026-12-10)

- **Verified from rust-src 1.94.1:**
  - alloc/src/collections/btree/set.rs: construction 426-459 (difference), 483-490 (symmetric
    difference), 514-540 (intersection), 561-566 (union); ITER_PERFORMANCE_TIPPING_SIZE_DIFF 326;
    Difference next and size_hint 1949-1985, SymmetricDifference 2001-2020, Intersection
    2050-2082, Union 2094-2106. btree/merge_iter.rs: `nexts` holds back the larger item, `lens`
    counts it.
  - std/src/collections/hash/set.rs: std implements the set operations over `iter()` (651-748);
    Intersection and Difference size_hint `(0, upper)` (1851, 1915); Union and SymmetricDifference
    forward a `Chain` (1973, 2049).
- **Correction to the earlier note** ("Research for the next batch"): hashbrown's own set types are
  not what std's HashSet returns; std's are the ones above.
- **Verified by differential tests:** BTreeSet hints before every item over 6 x 7 state pairs
  reaching every algorithm; HashSet first hints. 2,560 new cases (the new states run every set
  function), all equal.

### VecDeque and String extend and from_iter (2026-12-10)

- **Verified from rust-src 1.94.1:**
  - alloc/src/collections/vec_deque/spec_extend.rs: the default `spec_extend` takes an item, then
    `reserve(lower.saturating_add(1))`, pushes, and fills without reserving while
    `len < capacity`. The TrustedLen impl reserves the upper bound once (panic "capacity overflow"
    without one). `vec::IntoIter` and `slice::Iter` copy their slice after `reserve(len)`.
  - vec_deque/spec_from_iter.rs: the default is `Vec::from_iter(..).into()`; `vec::IntoIter` and
    VecDeque `IntoIter` use `into_vecdeque`. vec/into_iter.rs 171-194 (`head = ptr - buf`,
    capacity kept), vec_deque/into_iter.rs 30-33 (the inner deque), mod.rs 870-888
    (`from_contiguous_raw_parts_in`), 3739-3753 (`From<Vec>`: head 0, buffer kept).
  - vec_deque/spec_extend.rs also has `SpecExtendFront` for `extend_front`, which is unstable
    (`deque_extend_front`): not provided.
  - alloc/src/string.rs 2366-2577: `FromIterator` and `Extend` for char, &char, &str, String,
    Box<str>, Cow<str>, and unstable ascii::Char. Extend<char> reserves the lower bound;
    `SpecExtendStr` for `[&str]` and `[&str; N]` uses `push_str_slice`.
- **Verified by differential tests:** 158 new rustc cases (deque extend and from_iter for every
  element type, String extend and from_iter), all equal.
- **Observed:** the deque's default extend reserves at the first item even with room, where Vec
  waits until full. With an exact lower bound both reserve up to the final length: a deque of
  capacity 4 holding 3, extended by `skip(1)` of a vec `IntoIter` of 4, ends at capacity 8 as Vec's
  rule would give. A difference needs an inexact lower bound; none is tested yet.
- **Pending:** `Box<str>` and `Cow<str>` items (no Java types), `[&str; N]` sources, `extend_front`
  (unstable), the native forms of these functions (collections have no native form yet).
  *VecDeque and BinaryHeap have one since D-2026-12-10-13; extend/from_iter take iterators, which are not native arguments yet.*

### Native collections (2026-12-10, rust-src 1.94.1)

- **Verified from source:** VecDeque grows inside std in `grow` (`buf.grow_one`, amortized like
  `try_reserve(1)` when full), `reserve`, `reserve_exact`, `resize` (extend of `repeat_n`, one
  reserve), `append` (`reserve(other.len())`), `with_capacity_in` (exact) and `split_off`
  (`with_capacity_in(other_len)`). BinaryHeap: `push` is `Vec::push`; `append` (binary_heap/mod.rs
  938-946) swaps when `self.len() < other.len()`, then appends to the longer heap, so a reservation
  made on `self` beforehand would change `other`'s capacity after the swap: the wrapper reserves
  on the longer one.
- **Verified by execution:** the native `RustCollections` example equals plain Java on FFM and JNI
  (Java 8, 11, 17, 21), including capacities and capacity-overflow panics.
- **HashSet (done, D-2026-12-10-14):** hashbrown 0.16.1 raw/mod.rs `insert` reserves one slot only
  when the slot found is EMPTY and growth_left is 0, so `try_reserve(1)` before an absent insert
  equals it except after removals (a DELETED slot reused); verified by the native example.
- **Blocked (verified from source):** BTreeMap/BTreeSet `insert` (btree/map/entry.rs 411, VacantEntry::insert
  -> `insert_recursing`; btree/node.rs 87 and 121 allocate leaf and internal nodes with `Box::new_uninit_in`) and
  LinkedList `push_back`/`push_front` (`Box::new_in(Node)`) have no fallible form;
  `set_alloc_error_hook` is unstable (feature `alloc_error_hook`), as is `-Zoom=panic`. So an
  allocation failure there aborts, which D-2026-12-07 forbids for native code.
  *Owner decision 2026-12-10: accepted for these types (D-2026-12-10-15); BTreeSet and LinkedList are native.*

### Research for the next batch (2026-12-09, rust-src 1.94.1, hashbrown 0.16.1)

Verified from source unless marked as a proposal. Line numbers are for the pinned checkouts.

Done since (D-2026-12-09-21): LinkedList and `extract_if`. Vec's `extract_if` keeps the vector
whole after every `next` instead of the settle proposed below; the settle stays the alternative if
the cost is measured.

- **`extract_if`** (stable: Vec 1.87, LinkedList 1.87, HashMap/HashSet 1.88, BTreeMap/BTreeSet
  1.91; VecDeque is unstable `vec_deque_extract_if`, so skip it):
  - Every version is lazy: an element is removed only when `next` reaches it.
  - BTree, hashbrown and LinkedList `ExtractIf` have no `Drop`. An early drop leaves the
    unvisited elements in place.
  - Vec's `ExtractIf` sets the length to 0 while it lives (vec/extract_if.rs 42-49). Its `Drop`
    moves the unvisited tail down over the hole (108-121).
  - BTreeMap and BTreeSet `extract_if` also take a range, as Vec's does. Vec's range uses
    `slice::range`, so out-of-range panics match `drain`.
  - Proposal for Java: Java has no drop, so reuse the PeekMut pattern
    (D-2026-12-09-20). The iterator compacts as it goes, and an `unsettled` mark makes the
    owner's next use move the tail. Rust's borrow makes this equal. BTree and hash need no
    settle step.
  - The closures are `FnMut(&mut T)` (Vec, LinkedList) and `FnMut(&K, &mut V)` (maps), so the
    Place closures from retain_mut apply as they are.
- **`size_hint`** (`Iterator::size_hint`, missing from the Java `Iterator` interface):
  - It needs `Tuple2<Long, Option<Long>>` and a default `(0, None)`.
  - Exact iterators return `(len, Some(len))`: VecDeque Iter/IterMut/Drain/IntoIter and BTree
    Iter/IterMut/IntoIter/Keys/Values. `Ends.remaining()` already gives this.
  - BTreeSet set operations depend on the algorithm Rust chose at construction (btree/set.rs 326,
    426-456, 528-531, 715). The tipping constant is `ITER_PERFORMANCE_TIPPING_SIZE_DIFF = 16`.
    - Difference has Stitch / Search / Iterate. Its hint is
      `(self_len.saturating_sub(other_len), Some(self_len))`, where `other_len` is 0 for
      Iterate, and for Search it is the other set's full length.
    - Intersection has Stitch / Search / Answer. Stitch's hint is
      `(0, Some(min(a.len(), b.len())))`.
    - Union and SymmetricDifference use `lens()` of the merge state, which counts a peeked item.
  - Proposal: to match these exactly, the Java set operations must record the same choice
    (min/max comparison first, then the 16x tipping rule). Today `Ends.merged` has one
    algorithm. The items are the same either way; only the hint differs.
  - hashbrown: Intersection and Difference give `(0, upper)`; Union and SymmetricDifference
    pass through a chained iterator.
  - **Done** (D-2026-12-10-02), with std's own set types, not hashbrown's.
- **`try_reserve` / `try_reserve_exact`** (Vec, VecDeque, BinaryHeap, String, HashMap, HashSet,
  OsString, PathBuf):
  - `TryReserveError` has a `kind`. `TryReserveErrorKind` is `CapacityOverflow` or
    `AllocError {..}`; `kind()` and the kind enum are unstable, so expose only Display and
    Debug.
  - Display (collections/mod.rs 177-186): "memory allocation failed", then " because the
    computed capacity exceeded the collection's maximum" or " because the memory allocator
    returned an error".
  - CapacityOverflow comes from `len + additional` overflowing, or from a layout over
    `isize::MAX` bytes (raw_vec/mod.rs 440, 498, 502, 763, 766, 871).
  - Proposal: compute CapacityOverflow by Rust's rule, with the element size the Rust type has.
    When the Java array limit (about `Integer.MAX_VALUE - 8`) refuses a size Rust would accept,
    or an `OutOfMemoryError` is caught, report AllocError.
  - It fits the ERROR_TYPES pattern in generate_families.py (a generated error class, native
    "copy" type). An owner decision is needed on whether catching `OutOfMemoryError` is
    acceptable. **Decided 2026-12-10 (owner): yes, it is AllocError, as Rust reports an
    allocator's refusal.** Done; see D-2026-12-09-22.
- **`get_disjoint_mut`:**
  - hashbrown (raw/mod.rs 1313-1330) panics with "duplicate keys found" only when two present
    keys find the same bucket. Repeated absent keys give `None` twice without a panic.
  - `slice::get_disjoint_mut` (core/slice/mod.rs 5470-5487, 5507) returns
    `Result<[&mut I::Output; N], GetDisjointMutError>`.
    - Errors are checked in index order: IndexOutOfBounds first for each index, then
      OverlappingIndices against the earlier ones.
    - The index can be `usize`, `Range<usize>` or `RangeInclusive<usize>`.
  - Proposal:
    - `[X; N]` becomes a Java array or a `java.util.List` of Places.
    - A generic array needs a `List` or an `IntFunction` factory. Prefer `List<Option<Place<V>>>`
      and decide by the rule that also serves `[&Q; N]` arguments (varargs).
    - This is the "const generic parameters" rule that `ports --reach` ranks at 32 unlocks.
  - *Done 2026-12-10 (D-2026-12-10-12): Java arrays, verified against rustc in 360 cases;
    an empty Range inside another overlaps it, as the source says.*
- **LinkedList** (`alloc::collections::LinkedList`): 18 stable members missing, the top owner in
  `ports --reach` among provided-capable types.
  - It has no capacity, so there is nothing allocator-specific to track. All of it fits existing
    pieces: Place (front_mut, back_mut, iter_mut), Ends walks (Iter, IterMut, IntoIter),
    extract_if.
  - Cursor and CursorMut are unstable, so skip them.
  - A cheap batch: a deque-style generator with a `java.util.ArrayDeque` or an array ring.
    Layout does not matter, since nothing observable depends on it.
- **Tooling gaps noticed:**
  - `ports --missing X --impls` lists every trait implementation of the new iterator types
    (Iterator, DoubleEndedIterator, ExactSizeIterator, Clone, Debug, Default) as missing. No
    `@Rust("impl ...")` tag exists anywhere, so implementation rows are never marked, even for
    Vec's IntoIter.
    *(Resolved 2026-12-10, D-2026-12-10-10, for the generic classes: 285 rows; the per-element
    classes such as Vec's IntoIter still wait for parts.)*
  - `ports --reach` counts trait functions by (function, implementor) pair. Iterator default
    methods inherited from the Java interface are probably not credited to the collection
    iterator classes. Check `trait_reach` (rust_ports.py 507-560) before trusting the 4573
    "not written" Iterator pairs.
- **Biggest reach items** (`ports --reach`, 2026-12-09): "a Java class for a Rust type" (588
  unlocks; std::io::Result 129, Box 16, fmt::Result 15), unsafe with verified conditions (143),
  raw pointers (121), associated types (83), slices of non-primitives (59), const generics (32),
  `&mut` to a primitive (21: Place may now cover these outside collections; check which).

## Checked additions and references in Rust's iterators (2026-12-24)

rust-src 1.94.1. Verified: `core/src/iter/adapters/filter.rs` `Filter::count` adds the bools with `sum` (`traits/accum.rs`, which inherits
overflow checks); LLVM reports "Cannot vectorize potentially faulting early exit loop" at `accum.rs:53` with `-C overflow-checks=on`.
`Iterator::max` over `slice::Iter` keeps a `&T`; LLVM reports "value that could not be identified as reduction" at `cmp.rs:2173`. A `fold` with
`wrapping_add` and `copied().max()` are vector code. Standalone timings at 10,000 `i32`, x86-64-v3: 0.196 to 0.025 ns (`max`), 0.289 to 0.063
(`filter`, `count`), 0.423 to 0.064 (`filter_map`, `count`). D-2026-12-24-01.

## Calls from native code to Java (2026-12-26)

Builds on "Java and native boundaries" (2026-12-06). Verified on Java 21 with `-Xcheck:jni`, no complaint: the entries of the JNI table that `java_call.rs` uses (13, 15, 17, 23, 113, 116,
134, 171, 176, 200, 208). Verified on Windows, Java 22 and 26: StackShadowPages 8, StackYellowPages 3, StackRedPages 1. Not verified: the zones on Linux and macOS. Two native JARs built apart,
on one class path, Java 26: native code of the first reached native code of the second through Java in 49 to 57 ns a call. D-2026-12-26-08.

**javac keeps class-path JARs open when it only analyzes** (JDK 26, tried 2026-12-26). `JavacTask.parse` starts the search for plugins (`BasicJavacTask.initPlugins`,
`JavacProcessingEnvironment.initProcessorLoader`), which asks the file manager for a class loader over the processor path, or the class path when there is none. After `parse` and `analyze` the JAR
stayed open on Windows although the file manager was closed; after `call` it did not. With an empty processor path it is free. D-2026-12-26-09.

## Rust's parts for Windows without MSVC (2026-12-26)

rust-lang/rust at `e408947b` (1.94.1). Verified: `src/bootstrap/src/core/build_steps/dist.rs` `make_win_dist` packs gcc, ld and static MinGW libraries for
`*-windows-gnu`; `make_win_llvm_dist` packs libraries only (libunwind, mingw32, mingwex, import libraries) for `*-windows-gnullvm`.
`src/ci/scripts/install-mingw.sh`: the first from a MinGW build on msvcrt, the second from llvm-mingw 20251104 on UCRT. `src/ci/github-actions/jobs.yml`:
`dist-x86_64-llvm-mingw` is built with `--enable-profiler`. MinGW-w64 commit `287a0d4d` from llvm-mingw's `build-mingw-w64.sh`; its
`COPYING.MinGW-w64-runtime.txt` is copied to the compiler's resources. D-2026-12-26-02.

## Crates in Rust files (2026-12-27)

rust-script `99d2c790b303c1d75de5cd90499800283e4b9681` (MIT OR Apache-2.0), `src/manifest.rs`: dependencies in a doc comment. Its form is read; no code is copied.
Cargo 1.94.1 (`29ea6fb6a`): `cargo metadata --format-version 1` (`resolve.nodes[].deps[].name`) and `--message-format=json` (`compiler-artifact`, `build-script-executed`). D-2026-12-27-01.
OpenJDK jdk8u-dev, `jdk/src/solaris/native/sun/nio/fs/UnixNativeDispatcher.c`, `prepAttributes`: nanoseconds of file times. D-2026-12-26-11.

## Copies of generic methods, and patterns (2026-12-27)

rust-lang/rust 1.94.1, `compiler/rustc_monomorphize/src/collector.rs`, `check_recursion_limit` (line 654): rustc makes one copy of a generic function for each use with other types and ends an endless chain with `RecursionLimit`. `JavaForms` does the same with
limits of its own (types nested 20 deep, 2,000 copies). OpenJDK `jdk-25+36`, `comp/TransPatterns.java` (lines 437 to 458, 522): javac writes a pattern `switch` as a `switch` over the number that `typeSwitch` gives, which tests the classes in turn. The number that
says the class in RJC's record needs no test. Both were read for their method; no code is copied. D-2026-12-27-06.

## Ordinary Java classes and functions (2026-12-31)

No upstream code is copied. `java.util.Random`: the generator and the methods follow the algorithm that its Java documentation states; the `log` in `nextGaussian` follows `e_log.c` of FDLIBM 5.3 with its notice (`THIRD-PARTY.md`), and
`EverydayProgramsTest` compares the numbers with the JDK's. An object of a plain class is an `Arc` of rust-lang/rust 1.94.1 with cells for its fields, so circles of objects are not freed, as with `Arc` in Rust. JDK 22's javac leaves inference variables
in the type of a generic method whose argument is a call with a lambda; JDK 25's does not, and `OpenTypes` takes the types from the call and its arguments then. D-2026-12-31-13.

## Counters for one thread (2026-12-31)

rust-lang/rust 1.94.1: `library/alloc/src/rc.rs` has `impl !Send for Rc` and `impl !Sync for Rc`, `library/core/src/cell.rs` has `!Sync` for `Cell` and `RefCell`. So rustc refuses these types
in a static field or a thread; a raw pointer that Java keeps as a number is outside of that check, and RJC looks at the fields of native objects itself. No code is copied. D-2026-12-31-14.
