# RJC implementation status

Updated: 2026-12-27

## Current checkpoint

### Projects held at an older Java or Gradle (2026-12-27)

The plugin works on Gradle 8 and Java 17, and can download a Java for its compiler alone (D-2026-12-27-09).

### IDE support and license (2026-12-27)

IDEs get native classes and Rust files as documented Java sources (`rjc sources`, source set `rjc`); RJC is MIT or Apache 2.0 (D-2026-12-27-08).

### Gradle plugin (2026-12-27)

`id 'dev.rjc'` compiles `src/main/rjc` and packs it into the project's JAR; `rjc build` does the same without Gradle (D-2026-12-27-07). Not published yet.

### Interfaces and generic methods in native code (2026-12-27)

Sealed interfaces of records, methods of records and generic static methods work in native code (`JavaForms`, example `shapes/`). What they cannot do yet is in D-2026-12-27-06.

### Exceptions and texts in native code (2026-12-27)

`try`, `catch` and `finally` work in native code, with what they cannot catch in D-2026-12-27-05. Texts join with `+` and `+=` (D-2026-12-27-03).

### Crates of crates.io in Rust files (2026-12-27)

A Rust file beside Java files names crates in a comment at its start; cargo builds them, and their licenses go into the JAR. Example `rust-crates/`. The limits are in D-2026-12-27-01.
The gate passes on Linux x86-64, Linux ARM64 and macOS Apple Silicon, except one case of Java 8 on macOS, corrected since and not run there again (D-2026-12-26-11).

### Native code calls Java (2026-12-26)

Native code of one RJC JAR calls public native methods of another directly, 1.1 ns a call: primitives, Strings, slices and shared arrays of primitives. Another version of that JAR is an error when the
class is loaded. Example `pair/`. The limits are in D-2026-12-26-09.
All native JARs of a program can share one `rjc-runtime.jar`, also when different versions of RJC built them; a JAR can be optional (D-2026-12-26-10).

Native Java code calls static `@Jvm` methods of the same build with primitives and Strings; exceptions pass through unchanged. Java 8 to 26. Example `calls/Calls`. The limits are in D-2026-12-26-08.

### Rust files (2026-12-25)

A `.rs` file can be the native source of a build: Java calls its public functions. D-2026-12-25-18. Native Java code calls them directly; panic messages, `Result` and `Option` arrive in Java. D-2026-12-25-19. `rjc run App.java physics.rs` builds and runs in one step. D-2026-12-26-01. Windows libraries can be built without Microsoft's linker. D-2026-12-26-02. `rjc install-rust` fetches a Rust for RJC alone. D-2026-12-26-03. Structs, unsigned numbers and `char` cross, and an unchanged program is not built again. D-2026-12-26-04. A source may have several files, enums, and structs with texts and lists. D-2026-12-26-05. Enums with fields, methods, tuples and maps: D-2026-12-26-06. Types with private fields as Java objects, aliases: D-2026-12-26-07; example `examples/rust-file`.

### Text search and building (2026-12-25)

`Str.find` uses vector code, a returned text is not copied, appending is cheaper: half the time for both. D-2026-12-25-17.

### throw (2026-12-25)

Native code throws 16 common unchecked exceptions, with a message made of texts, numbers, chars and booleans. Examples `values/Throws` and `values/Purse`. The limits are in D-2026-12-25-16.

### switch (2026-12-25)

`switch` statements and expressions compile to native code: on integers, chars, Strings, library enums and records with patterns, with fall through and `yield`. Examples `values/Switches` and `arrays/Patterns`. The limits are in D-2026-12-25-15.

### Record patterns, library enums, arrays of library values (2026-12-25)

`instanceof` with record patterns, `==` on library enums and local arrays such as `VecI32[]` compile to native code. Examples `arrays/Patterns` and `arrays/Shelves`. The limits are in D-2026-12-25-14.

### Arrays at the edges (2026-12-25)

Private methods of native objects take and return arrays, an array variable may get its array after its declaration, and Java receives arrays of records and of arrays. Example `arrays/Handed`. The limits are in D-2026-12-25-13.

### Helpers with several arrays, and collections lent to read (2026-12-25)

Helpers take any number of arrays, write their caller's arrays, and take one collection twice when they only read it. A wrong result was fixed: a call on a field whose argument puts another value in that field is refused. Example `arrays/Lent`. The limits are in D-2026-12-25-12.

### Arrays in native objects, and arrays of arrays (2026-12-25)

A native object holds arrays, `int[][]` works in native code, and an array can move to another variable or be cloned. Example `arrays/Grids`. The limits are in D-2026-12-25-11.

### Iterators over collections make no `Option` for `fold` and chains on the JVM (2026-12-25)

Trees, deques, lists and heaps take 14 to 38% less time to go through, hash maps less. The boxed key remains. D-2026-12-25-10.

### Ordered maps and sets of integers without boxed keys on the JVM (2026-12-25)

A third of the memory and faster lookups in `BTreeMapI32`, `BTreeSetU64` and so on; small maps that change are slower. D-2026-12-25-09.

### Iterator chains on the JVM are up to 6 times as fast (2026-12-25)

`fold`, `count` and `forEach` use inner iteration. Plain loops and native code stay much faster. D-2026-12-25-08.

### The translation costs 3 to 7% against handwritten Rust (2026-12-25)

47 number kernels, side by side in one Rust program; 41 of them within 10%. D-2026-12-25-07.

### A native JAR starts faster and leaves nothing new behind (2026-12-25)

Windows keeps one checked copy of each library instead of one for each run. A short program starts 50 to 150 ms earlier. D-2026-12-25-06.

### A whole program measured; native objects return text and arrays (2026-12-25)

Warm, a program with a native object takes a third of Java's time, close to Rust. As a short process it loses 130 ms to starting. D-2026-12-25-05.

### Hash maps and sets of integers without boxed keys on the JVM (2026-12-25)

Lookups that find their key 2.5 to 4 times as fast as before, all lookups faster than `java.util.HashMap`; large maps built in half the time. D-2026-12-25-04.

### Formatting on the JVM without `None` objects (2026-12-25)

`format` takes 7 to 12% less time on Java 25 and 7 to 38% less on Java 21. One shared `None` for all of `Option` was tried and made iterators slower. D-2026-12-25-03.

### Faster small blocks of native memory on Windows (2026-12-25)

Each thread keeps the small blocks it freed: linked lists 4 to 6 times as fast, short texts and vectors 1.5 to 2.4, `lines()` 1.75. D-2026-12-25-02.

### Files and sockets measured; lines faster on the JVM (2026-12-25)

Native code is as fast as Rust where the two can be compared; the system call decides most cases. `readLine` and `lines` read straight from the buffer on the JVM. D-2026-12-25-01.

### Cells, `Rc`, `Arc`, locks and atomics measured; `Arc.intoInner` corrected (2026-12-24)

Native code is as fast as Rust. On the JVM guards no longer need an object, `Arc` counts with one atomic, and of several `Arc.intoInner` calls exactly one gets the value. D-2026-12-24-06.

### Text functions on the JVM 1.2 to 10 times as fast (2026-12-24)

`Str`, `RustString`, integer parsing and `Fmt` have short ways for ASCII, chars, 64-bit integers and fixed decimals on the JVM. Splitting, finding and replacing
stay slower than Java's String. D-2026-12-24-05.

### Text measured; Strings handed over faster (2026-12-24)

Nine kinds of work on text against Java and handwritten Rust. The check of a String on its way to native code is vector code now, 5 to 8 times as fast on
Java 21 and 25 for texts of 1,000 letters or more. Native methods may have any ordinary name on the JNI boundary. D-2026-12-24-04.

### Long arrays lent by expected time (2026-12-24)

An array above 4,096 elements is lent to native code, not copied, where the method is expected to take at most 100 µs or
no longer than the copy. Short methods over long arrays are 2 to 13 times as fast; slow ones still copy, so that a garbage collection
does not wait for them. Example `slices/LongSlices`. D-2026-12-24-02 (Java 22 and later), -03 (Java 8 to 21).

### Iterator chains measured; `max`, `min` and `count` as vector code (2026-12-24)

Eleven chains against Java loops, streams and handwritten Rust. Without the copy of the array a native chain takes at most 1.17 times as
long as Rust from 10,000 numbers on. `max` and the `count` of a filter were scalar code and are 5.2 and 2.6 times as fast now (`min` has the same change, not measured). D-2026-12-24-01.

### Casts of floats to integers as vector code (2026-12-22)

Java's casts of `float` and `double` to `byte`, `short`, `char`, `int` and `long`, and `Math.round`, lower to a clamp and
`to_int_unchecked` (owner's OK for the `unsafe`, 2026-12-22): the same results as Rust's `as`, but LLVM keeps them vector code on
x86. 4.3 to 4.6 times as fast in a vectorized loop, unchanged in scalar code. Example `values/FloatCasts`. D-2026-12-22-17.

### Sparks in 16 bits; casts of floats to ints (2026-12-22)

A spark in 16-bit fixed point moves 1.4 times as fast at 1,000,000 sparks and 1.3 to 2.5 times as slow up to 500,000; the demo
keeps floats. On the way: a Java cast of a float to an `int` (also `Math.round`) is saturating, and LLVM makes scalar code of it
inside a vectorized loop on x86, 15 to 25 times slower here. Only an `unsafe` form after a clamp is vector code; not used yet.
D-2026-12-22-16.

### `SharedStore.replaceRows` (2026-12-22)

Puts a new element into the row of each listed one: the old ids end, nothing else moves. 1.15 to 1.25 times as fast as
`destroyRows` and `spawn` for the fountain, which now uses it. `made` runs for every row first; a wrong row, a failing `made`, or
a `made` that spawns or destroys changes nothing. Slots whose generations are used up retire as in `destroy`. D-2026-12-22-15.

### The fountain at 1,000,000 sparks (2026-12-22)

`SharedStore` keeps a slot's generation and row in one `long`: adding is 1.3 to 1.5 times as fast, finding an id reads one line
of memory. Removing (`destroyRows`) is unchanged: its column move is memory-bound. Moving and searching in one pass is 15 to 25
percent faster only when the store exceeds the L3 cache and slower below, so the demo keeps two scans. D-2026-12-22-14.

### The burnt-out spark search (2026-12-22)

`Sparks.out` turns each block of 64 sparks into a bit mask in a loop LLVM vectorizes, then visits only the set bits: 1.8 times as
fast as testing each spark and writing its row (25.6 against 46.6 µs at 100,000 sparks). Writing without a branch and counting
per block were slower or equal. A form in the Java source; the compiler does not do this itself. D-2026-12-22-13.

### Report over all examples (2026-12-22)

The optimization report ran over all 74 native examples (the parser now reads rustc's doubled `remark:` prefixes and chains of
places, which had ended it with an exception). The loops that were not vectorized have reasons in the algorithm or in Java's
rules, or are rows of records, which the columns layout is for. No item of parts 2 and 3 of the information-driven plan has a
finding yet. D-2026-12-22-12.

### Groups by key (2026-12-22)

`Groups.byKey` puts the rows of a `Selection` in groups by native-written keys, ascending within each group, for native methods
that do the work of a key once. Measured slower than a branch per element in every case on the mote fixture: LLVM vectorizes the
branchy loop, and the grouped one goes through an index. Kept as a mechanism, no speed claim. D-2026-12-22-11.

### Profile-guided builds (2026-12-22)

The packager builds a training JAR (`--profile-generate`) whose runs write profiles, and a JAR with the merged profile
(`--profile-use`). Guarantees are checked as without; the library cache keys a profile by its contents. The spark demo is 4 to 11
percent faster at the median with a profile. D-2026-12-22-10.

### Selections (2026-12-22)

`Selection` holds rows of a `SharedStore` (range, ascending rows in a `SharedArray<Integer>`, or bits in a `SharedArray<Long>`) for
native methods that need only those. It is checked when made and refused after an element is added or removed. With 4 passes over
1 to 50 percent of 100,000 sparks it is 2 to 4 times faster than a full scan; it is not faster with one pass. D-2026-12-22-09.

### Chunk results (2026-12-22)

`SharedStore.trackChunks` keeps a version for each chunk of rows; `ChunkResults` computes a result per chunk again only where it
changed, and only for work the build proved `PURE` (listed in `META-INF/rjc/pure/`); else it computes everything, with the same
results. Results computed by a task are refused for a chunk that changed, a closed store and a store loaded anew. One changed chunk
of 98: 2 µs against 65 µs. D-2026-12-22-08.

### `@SameLength` (2026-12-22)

`@SameLength` compares slice lengths where the native method starts, for every caller; a mismatch is a `dev.rjc.rust.Panic`. The bounds checks of the other slices are gone from the IR, but no speed gain was measured. D-2026-12-22-07.

### Guarantees on optimized code (2026-12-22)

`@Guarantee(stage = Guarantee.Stage.OPTIMIZED)` proves properties on the optimized LLVM IR, and the library is built from exactly that code; the report gives each property's stage and the boundary apart. D-2026-12-22-06.

### Optimization report (2026-12-22)

`rjc_dev.py remarks <Example>` and `--remarks=<file>` show what LLVM's loop vectorizer did with each Java loop; remarks inside inlined library code are listed without a Java place. The owner's optimization addendum is part 3 of the information-driven plan (D-2026-12-22-04). D-2026-12-22-05.

### Fixed Rust in .rs files (2026-12-22)

The helpers, the result encoding and the fixed JNI parts are `.rs` resources (`RustSources`), formatted by rustfmt and tested by `rustc --test`; status numbers come from `NativeSignature` by name; the family generator checks against the real prelude. D-2026-12-22-03.

### String.substring in native code (2026-12-22)

A view of the text in UTF-16 units; a bad range throws this JVM's own message (three forms by version); a cut inside a surrogate pair panics. The owner's information-driven compiler plan joined the project (D-2026-12-22-01). D-2026-12-22-02.

### String.charAt in native code (2026-12-21)

A bad index throws this JVM's own `StringIndexOutOfBoundsException` message (four forms by version and text). New fault status 7, ABI version 3. D-2026-12-21-22.

### Java's String in native code (2026-12-21)

`length`, `isEmpty`, `startsWith`, `endsWith`, `indexOf`, `compareTo`, `hashCode` of `java.lang.String` run natively with Java's results (UTF-16 counts, Java's hash). D-2026-12-21-21.

### Small compiler gaps closed (2026-12-21)

Lambdas that drop a value, a heap's top taken and the heap read in one expression, widths from values in format texts, elements of unnamed arrays, constant static fields, and an RJC message for float keys of Ord functions. D-2026-12-21-20.

### Arrays made in native code (2026-12-21)

Native code makes arrays of any length (a `Vec`, with Java's checks of the length and the memory), arrays of records (filled before they are read), and gives arrays back: a helper to its caller, a public method to Java (each primitive type). Example `arrays/MadeArrays`, `NativeSemanticCoverageTest#arraysOfAnyLengthAreFreshVecsThatHelpersGiveAway`. Limits in D-2026-12-21-19.

### Tasks (2026-12-21)

`Tasks` and `Task`: work on another thread that is lent its shared memory, with a bounded queue that refuses, an order between tasks, tasks that read the same memory at once, values that come later (`Later`), and a report of each task's waits. Tests: `TasksTest`, `TaskOrderTest`, `TaskReadersTest`, `LaterTest`, `TaskReportTest`, `TaskSkippableTest` (also on Java 8, 11 and 17), example `Sparks`. The limits are in D-2026-12-21-06 to -17.

### Shared columns and stores (2026-12-20)

`@Columnar` classes: elements with fields that change and methods, and `each`. Tests: `ColumnarTest`, example `Motions`. The limits are in D-2026-12-20-04.

`SharedStore<T, A>` with `Id<T>`: elements found by a lasting id over either layout. Tests: `SharedStoreTest`, example `StoreBodies`. The limits are in D-2026-12-20-03.

`SharedColumns<T>`: shared records with each field in a column, the source of `SharedArray` loops unchanged. Tests: `SharedColumnsTest`, example `ColumnBodies`. Windows x64 only. The limits are in D-2026-12-20-02.

### Copies of iterators, cycle, hashes (2026-12-19)

`clone` of every iterator that Rust can clone except the set operations, `cycle`, and `Hash`, `Hasher`, `DefaultHasher`, `RandomState`. Tests: `RustCloneTest`, `RustHashTest`. Example: `Hashed`. The limits are in D-2026-12-19-05.

### Native maps of owned values (2026-12-19)

HashMap and BTreeMap hold vectors, Strings, sets and maps in native code. Example: `MapsOfValues`. Their iterators lend the values. The limits are in D-2026-12-19-03 and -04.
`withHasher(new FastState())` makes a map or set with a faster hasher (D-2026-12-21-02).

### Whole values copied, compared and ordered (2026-12-19)

`clone`, `eq`, `cmp`, `max` and their relatives on collections, String, Option, Result and every class with an order. Test: `RustTraitsTest`. Example: `Compared`. The limits are in D-2026-12-19-02.

### Adapters walked from the back (2026-12-19)

`rev`, `next_back` and the other functions of DoubleEndedIterator on 15 adapters. Test: `RustBackTest`. Example: `BackForms`. The limits are in D-2026-12-19-01.

### Comparing iterators (2026-12-18)

Every iterator has `cmp`, `partial_cmp`, `lt`, `le`, `gt`, `ge`, `is_sorted`, `max` and `min`, ordered as Rust orders its items, also unsigned ones. Tests: `RustIterTest`, `RustOrderTest`. Example: `OrderForms`. The limits are in D-2026-12-18-03.

### Printing as Rust does (2026-12-17)

New in Java: `Formatter`, `DebugStruct`, `DebugTuple`, `DebugList`, `DebugSet`, `DebugMap`, `Debug`, `Display`, `FmtWrite`, `FmtError`, `Alignment`, `FmtFromFn`, `Fmt`; on the JVM alone `FormattingOptions`, `Sign`, `DebugAsHex`.
Test: `RustFmtTest`. Examples: `Printing`, `RecordPrinting`. The limits are in D-2026-12-17-07; format texts in native code and records in D-2026-12-17-08.

### Lazy values and the strings of C (2026-12-17)

New in Java: `LazyCell`, `LazyLock`, `CStr`, `CString`, `NulError`, `FromBytesWithNulError`, `FromBytesUntilNulError`, `FromVecWithNulError`, `IntoStringError`.
Tests: `RustLazyTest`, `RustCStringTest`. Example: `LazyCStrings`. The limits are in D-2026-12-17-06.

### Starting programs (2026-12-17)

New in Java: `Command`, `Child`, `ChildStdin`, `ChildStdout`, `ChildStderr`, `Stdio`, `Output`, `ExitStatus`, `ExitCode`, `Termination`, `Processes`.
Tests: `RustProcessTest`, `ChildArgumentsTest`. Example: `ProcessForms`. The limits are in D-2026-12-17-05.

### Sockets (2026-12-17)

New in Java: `TcpStream`, `TcpListener`, `Incoming`, `UdpSocket`, `Shutdown`, `ToSocketAddrs`. Test: `RustSocketTest`. Example: `SocketForms`. The limits are in D-2026-12-17-04.

### Paths, files, streams and the environment (2026-12-17)

New in Java: `Path`, `PathBuf`, `OsStr`, `OsString`, `File`, `Fs`, `OpenOptions`, `Read`, `Write`, `BufReader`, `BufWriter`, `Cursor`, `Env` and their relatives.
Tests: `RustPathTest`, `RustStreamTest`, `RustFilesTest`, `RustEnvTest`, `PathPartsTest`. The limits are in D-2026-12-17-03.

### Helper methods return values that own something (2026-12-17)

A native helper method returns a `Result` with an error, a vector, a box or a text. Example: `HelperResults`. The limits are in D-2026-12-17-02.

### Errors of input and output (2026-12-17)

New in Java: `IoError` and `ErrorKind`. Test: `RustIoTest`. The limits are in D-2026-12-17-01.

### Names and identities of types (2026-12-16)

New in Java: `Types`, `TypeId` and `Box.downcast`. Test: `RustAnyTest`. The limits are in D-2026-12-16-27.

### Panics (2026-12-16)

New in Java: `Panics`, `PanicHookInfo` and `Location`. Test: `RustPanicTest`. The limits are in D-2026-12-16-26.

### Threads (2026-12-16)

New in Java: `Threads`, the thread handles, scopes and thread-local values. Test: `RustThreadTest`. The limits are in D-2026-12-16-25.

### Layout and sizes (2026-12-16)

New in Java and in native code: `Layout`, `LayoutError`, `Mem.sizeOf`, `alignOf`, `sizeOfVal`, `alignOfVal`, `needsDrop`. Tests: `RustLayoutTest`,
example `LayoutForms`. The limits are in D-2026-12-16-24.

### Channels (2026-12-16)

New in Java: `Mpsc.channel`, `Mpsc.syncChannel`, their ends, iterators and errors. Test: `RustMpscTest`. The limits are in
D-2026-12-16-23. `NonZeroI32.tryNew`, `new NonZeroI32(n)` and `SocketAddr.of` replace the last `new_` (D-2026-12-16-22).

### Instant and SystemTime (2026-12-16)

New in Java and in native code: `Instant`, `SystemTime` and `SystemTimeError`. Tests: `RustTimeTest`, `ClockSystemsTest`, and the
example `TimeForms` on both bridges. The limits are in D-2026-12-16-21. Rust's `new` is now the Java constructor
(D-2026-12-16-20).

### Once, OnceLock, Condvar and Barrier (2026-12-16)

New in Java: `SyncOnce`, `OnceLock`, `Condvar` and `Barrier`; `OnceLock` also in native code. Tests: `RustSyncTest`,
`CountedHandlesTest`, and the example `OnceForms` on both bridges. The limits are in D-2026-12-16-19.

### Mutex and RwLock (2026-12-16)

New in Java and in native code: `Mutex`, `RwLock`, their guards, `PoisonError` and `TryLockError`. Tests: rustc's results in
`RustLockTest`, `CountedHandlesTest`, and the example `LockForms` on both bridges. The limits are in D-2026-12-16-17.

### Box and Poll (2026-12-16)

New in Java and in native code: `Box` of one value, and `Poll`. Tests: rustc's results in `RustBoxTest` and `RustCoreTest`,
`CountedHandlesTest`, and the example `BoxForms` on both bridges. The limits are in D-2026-12-16-16.

### RefCell and its guards (2026-12-16)

New in Java and in native code: `RefCell`, `Ref`, `RefMut`, `BorrowError` and `BorrowMutError`. A borrow ends with
`Mem.drop` of its guard. Native code refuses a guard that Rust would end by itself. Tests: rustc's results in
`RustRefCellTest`, `CountedHandlesTest`, and the example `RefCellForms` on both bridges. The limits are in D-2026-12-16-15.

### Rc, Arc and their Weak (2026-12-16)

New in Java and in native code: `Rc`, `RcWeak`, `Arc` and `ArcWeak`. A handle ends with `Mem.drop` or with a function
that takes it. Native code refuses a handle that Rust would end by itself where a count could show it. Helper methods
now take cells and handles. Tests: rustc's results in `RustRcTest`, `CountedHandlesTest`, and the example `RcForms`
on both bridges. The limits are in D-2026-12-16-14.

### The addresses of core::net (2026-12-16)

New in Java and in native code: `Ipv4Addr`, `Ipv6Addr`, `IpAddr`, `SocketAddrV4`, `SocketAddrV6`, `SocketAddr` and
`AddrParseError`. They are values: a function that changes one takes a `Place`. Tests: rustc's results in
`RustNetTest`, and the example `NetForms` on both bridges. The limits are in D-2026-12-16-13.

### The functions of str (2026-12-16)

New in Java and in native code: the class `Str` with the functions of Rust's `str`, and the 21 iterators they return.
A `String` is a `&str`, and positions count UTF-8 bytes. Tests: rustc's results in `RustStrTest`, and the example
`TextForms` on both bridges. Native code gave wrong results for a lambda that wrote an array of the method; this is
fixed. The limits are in D-2026-12-16-12.

### Small types and modules of core (2026-12-16)

New in Java and in native code: `ControlFlow`, `Cell`, `OnceCell`, and the classes `Mem`, `Cmp` and `Hint` with
functions of `core::mem`, `core::cmp` and `core::hint`. `tryFold` and its relatives accept a `ControlFlow`. Tests:
rustc's results in `RustCoreTest`, and the example `CoreForms` on both bridges. The limits are in
D-2026-12-16-11.

### A &mut to a primitive, Peekable and try_fold (2026-12-16)

New in Java and in native code: `getMut` of the 11 atomics, `makeAsciiLowercase` and `makeAsciiUppercase` of
`U8` and `Char`, `peekMut`, `nextIfEq`, `nextIfMap` and `nextIfMapMut` of `Peekable`, and `tryFold`,
`tryForEach`, `tryRfold` and `rposition` of every iterator. The start value of the `try` functions is given
wrapped (`Option.some(0)`). Tests: rustc's results in `RustIterTest`, `RustAtomicTest` and `RustTextIterTest`,
and the example `TryFolds` on both bridges. The limits are in D-2026-12-16-10.

### The remaining functions of a slice (2026-12-16)

Every safe stable function of Rust's slice has a Java form and a native form, except `element_offset` and
`into_vec`, whose reasons are on the classes. New, for every element type: `getMut`, `selectNthUnstable`,
`selectNthUnstableBy` and `ByKey`, the six `splitOff` functions, `asChunks`, `asRchunks` and their `Mut`
forms, `arrayWindows`, and `concat`, `join` and `asFlattened` of the arrays that `asChunks` gives.
`Place.holding` makes a `&mut` to a new variable, so `Option.take` and its siblings now also work on a local.
Tests: rustc's results in `RustSliceTest`, and the example `SliceArrays` on both bridges. The limits are in
D-2026-12-16-09.

### Java methods without a native form (2026-12-16)

Every function the generated Java classes provide of Rust now has a native form (70 more). New: `fromIter`
and `extend` of every `VecDeque` class and of `RustString`, the iterators that hold a function (`FmtFromFn`,
`OnceWith`, `RepeatWith`, `Successors`), `start` and `end` of the ranges, `Bound.map`, `StringDrain.asStr`,
and `eq`, `ne` and `clone` of `Utf8Error` and `DecodeUtf16Error`. The generator now lists a method with
neither a native form nor a reason in `definitions/native-exclusions.tsv`. Tests: the examples
`FunctionSources` and `Collected` on both bridges. The limits are in D-2026-12-16-08.

### The last native exclusions (2026-12-16)

The table of functions excluded from native code is empty (14 entries before). The Java methods
that had neither a native form nor a recorded reason came next (above). New in native code:
`byRef`, `flatMap`, `iter`, `intoIter` and `asRef` of `Option` and `Result` with a Copy payload, their `fromIter`, `sum`
and `product`, `Char.encodeUtf16`, `RustString.fromUtf16` and `fromUtf8Lossy`, the atomic classes in a
local, and `getDisjointMut` of slices and `HashMap`. Tests: the examples `IterForms`, `TextForms`, `Atomics`
and `Disjoint` on both bridges. The limits are in D-2026-12-16-07.

### Native heap top (2026-12-16)

`peekMut` of every `BinaryHeap` class, and `get`, `set` and `pop` of its result, work in native code (14
exclusions left). Test: the `HeapTop` example on both bridges: lowering the top in a loop, taking or
replacing it, a written top that is popped, unsigned elements (D-2026-12-16-06).

### Native Vec::splice (2026-12-16)

`splice` of every `Vec` class works in native code (12 functions; 25 exclusions left), with any native
iterator as the replacement. Test: the `Splicing` example on both bridges: empty, growing, shrinking and
impossible ranges, capacities, a replacement of unknown length and one that fails (D-2026-12-16-05).

### Native heap to Vec (2026-12-16)

`intoVec` and `intoSortedVec` of every `BinaryHeap` class work in native code (20 functions; 37 exclusions
left). The heap's memory becomes the Vec's. Using the heap afterwards, or using up a helper's parameter,
fails the build. Tests: the `HeapVectors` example on both bridges,
`NativeExecutionTest#aHeapUsedAfterItBecameAVecFailsTheBuild`,
`RustKernelEmitterTest#aHelperDoesNotUseUpItsCallersCollection` (D-2026-12-16-04).

### Native search by a key (2026-12-16)

`binarySearchByKey` of every slice and `VecDeque` class works in native code, and so do `Bool.then` and
`Ordering.thenWith`, whose lambda runs only when needed (38 functions; 57 exclusions left). Test: the
`KeySearch` example on both bridges, with keys present, missing and repeated, a wrapped deque, unsigned
elements and a lambda that fails. Float keys fail the build, as in Rust (D-2026-12-16-02).

### Native set operations and shared borrows (2026-12-16)

`union`, `intersection`, `difference` and `symmetricDifference` of every `HashSet` and `BTreeSet` class work
in native code (80 functions; 95 exclusions left). A collection can be read while an iterator of it is in
use, and one set can be both sides of an operation; changing it then fails the build (E0502). Locals that
hold an iterator of an unsigned collection now compile. Tests: the `SetOperations` example on both bridges,
`NativeExecutionTest#aSetChangedWhileASetOperationReadsItFailsTheBuild`. One collection still cannot be
passed twice to a helper method (D-2026-12-16-01).

### Native shrinking (2026-12-15)

`shrinkTo` and `shrinkToFit` of every `Vec`, `VecDeque`, `BinaryHeap`, `HashSet`, `HashMap` class and of
`RustString` work in native code (110 functions; 175 exclusions left). When memory is refused they throw
`OutOfMemoryError` and the collection is unchanged. Tests:
`NativeExecutionTest#shrinkingMatchesStdAndSurvivesAFailedAllocation` (against std, and with an allocator
that refuses) and the `Shrinking` example on both bridges. After removals a hash table's capacity may
differ from std's (D-2026-12-15-15).

### Small arrays in native code (2026-12-15)

A Java array of primitives with a constant length (up to 4096 bytes) is Rust's `[T; N]` on the stack:
`new int[4]`, `{1, 2, 3}`, element reads and writes, `length`, `clone()`, for-each, and helper
parameters. `toBeBytes`, `fromLeBytes` and the others are native, and `SliceU8.of(bytes)` gives a
slice of an array. Native code refuses a second name for an array ([decision](ARCHITECTURE.md)).

### `&mut T` in native code (2026-12-15)

Native code calls every Rust function that gives a `&mut` to an element (`firstMut`, `getMut`,
`splitAtMut`, `iterMut`, `valuesMut`, `rangeMut`), `scan`, and Option's functions of `&mut self`.
Both halves of a split are usable at once. `filter` and others that need a Copy item do not work
over `iterMut`; `peekMut` and `getDisjointMut` stay on the JVM ([decision](ARCHITECTURE.md)).

### Iterators over a char, bytes and UTF-16 units (2026-12-15)

`Char.toLowercase(c)`, `toUppercase`, `escapeUnicode`, `escapeDefault`, `escapeDebug`,
`decodeUtf16(units)`, `U8.escapeAscii(b)`, and `escapeAscii()` and `utf8Chunks()` of a byte slice
return Rust's iterators, with rustc's Unicode tables. `scan`, `Iterator.flatten(it)`, `iterMut()` of a
mutable slice and `Duration.tryFromSecsF64` are there too. Native code calls Rust's own
([decision](ARCHITECTURE.md)).

### Fixed-size chunks with a constant N (2026-12-15)

`firstChunk(2)`, `lastChunk(n)`, `splitFirstChunk`, `splitLastChunk`, `asArray` and the `_mut`
forms take Rust's const N as an argument. Native code needs it to be a compile-time constant and
calls Rust's own `first_chunk::<2>` ([decision](ARCHITECTURE.md)).

### Slice methods of alloc (2026-12-15)

The slice classes have Rust's `sort`, `sort_by_key`, `to_vec`, `repeat`, `to_ascii_uppercase`,
`to_ascii_lowercase`, `first_mut`, `last_mut`, `split_first_mut` and `split_last_mut`, tested
against rustc; native code calls Rust's own for all but the four `&mut` ones
([decision](ARCHITECTURE.md)).

### No ready gaps left (2026-12-15)

`carrying_mul_add`, `bool::then`, `char::encode_utf16`, the inherent `contains` of the ranges and
the iterator associated types are provided; every other stable member that translates states its
blocker on its class with `@Rust(missing)` ([decision](ARCHITECTURE.md)). What remains waits for a
translator rule or is outside the strict native rules.

### NonZero and Saturating complete (2026-12-15)

Every stable member of `NonZero<T>` and `Saturating<T>` with a Java form is generated: the constants
`BITS`, `MAX`, `MIN`, `NonZero::abs` and `Saturating::is_power_of_two` were the last
([decision](ARCHITECTURE.md)).

### A choice of records (2026-12-15)

`condition ? recordA : recordB` works wherever native code takes a record value; only the chosen
arm runs ([decision](ARCHITECTURE.md)). Example `RecordChoices` runs in `NativeExecutionTest`.

### Small records in one register (2026-12-15)

A record result of at most 64 bits is returned as one long and taken apart by the binding; wider
records use `NativeResult` slots ([decision](ARCHITECTURE.md)). Example `SmallRecords` runs in
`NativeExecutionTest`.

### Search on read-only views (2026-12-15)

`SharedView`/`SharedArray.contains/binarySearch/binarySearchByKey/isSorted/startsWith/endsWith/partitionPoint` are
Rust's functions of `&[T]` in native code and give the same results on the JVM, including the index
among equal elements ([decision](ARCHITECTURE.md)). Example `SliceSearch` runs in `NativeExecutionTest`.

### Rust slice functions on shared arrays (2026-12-14)

`SharedArray.fill/reverse/swap/rotateLeft/rotateRight/copyFromSlice/copyWithin/sortUnstable/sortByKey/sortBy` are
Rust's slice functions in native code and give the same results and panics on the JVM
([decision](ARCHITECTURE.md)). Example `SliceFunctions` runs in `NativeExecutionTest`.

### Fields of another native object (2026-12-14)

A method reads and writes `other.field` of another object of its class, as Java allows
([decision](ARCHITECTURE.md)); a field holding a Vec or an object is used through its methods.

### Records as results (2026-12-14)

Native methods return records of plain values, and native objects hold them in fields
([decision](ARCHITECTURE.md)). Example `RecordResults` runs in `NativeExecutionTest`.

### Shared arrays in methods of native objects (2026-12-14)

Methods of `NativeObject` classes take shared arrays, views and records of them, with the checks
of static methods ([decision](ARCHITECTURE.md)). Example `Simulation` runs in `NativeExecutionTest`.

### java.lang.Math in native code (2026-12-14)

Native code calls 233 static methods of `Math`, `StrictMath` and the number classes
([decision](ARCHITECTURE.md)); `JavaLibraryTest` compares every one with the JVM on both
boundaries and both processor levels. Others fail the build with the reason.

### Memory shared by Java and native code (2026-12-14)

A `SharedArray<T>` over a primitive or a record of the native scope is the same memory on both sides
([use](NATIVE-JAR-DISTRIBUTION.md#share-memory-with-native-code),
[decision and limits](ARCHITECTURE.md)). The example `SharedBodies` equals a plain Java
run on Java 8, 11, 17, 21 and 22 or later (Windows x86-64). A crash of the JVM when a
native object was collected during its own call is fixed, with a test on both boundaries.
An array moves between threads with `release` and `claim`. The example `SharedNumbers`
printed the same on ten installed JVMs from Java 8 to 26. `split` and `parallel` let several
threads work on parts of one array, and a native method takes whole records, also ones that hold
shared arrays; the example `SharedWorld` printed the same five times on each of nine JVMs.
With `view` many threads read one array; the example `SharedReading` did the same. Closing the view
and freeing the array while four threads read, 2,000 to 4,000 times on each of Java 8, 17, 21 and
25, gave only the documented exceptions.
`rjcVerifyLocal` passed with 451 JUnit tests and 42 Python tool tests.

### Critical calls without an annotation (2026-12-14)

On Java 22 and later a method of primitives with at most 64 instructions is called
without a thread transition when the compiler proves that it may be
([measurements](GUARANTEES.md#used-for-speed)). On Windows x86-64 with Java 25.0.3,
`rjcVerifyLocal` passed with 423 JUnit tests and 42 Python tool tests.

### Counted loops in guarantees (2026-12-14)

`NO_UNBOUNDED_LOOPS` accepts loops whose steps LLVM can count, and a critical call may
have a short loop. Guarantees in `package-info.java` are read. On Windows x86-64 with
Java 25.0.3, `rjcVerifyLocal` passed with 420 JUnit tests and 42 Python tool tests.

### Proven properties of native code, equality of slice views (2026-12-14)

`@Guarantee` makes ten properties of native code a condition of the build
([what is proven](GUARANTEES.md)). Views of slices compare by their elements
on the JVM and in native code. 8,463 native members and 620,463 Rust comparison
cases. On Windows x86-64 with Java 25.0.3,
`rjcVerifyLocal` passed with 399 JUnit tests and 42 Python tool tests.

### Mutable slice parts and native size hints (2026-12-11)

All ten generated mutable slice part iterators have native constructors and
stepping methods. Both exact iterator variants expose their consuming
`intoRemainder` as a mutable borrow. Rust checks whether yielded views can
coexist with other borrows or mutations. Native `sizeHint` exposes the Rust
iterator's current bounds to Java code using `Tuple2<Long, Option<Long>>`.

This adds 140 mutable slice registrations and 122 size hint registrations
for 8,415 native members overall. On Windows x86-64, `rjcVerifyLocal`
passed with 383 JUnit tests and 42 Python tool tests. The affected packaged
examples matched plain Java through FFM on Java 22 and JNI on Java 8, 11,
17 and 21. The Stage 2 borrow comparison passed and a fresh rustc 1.94.1
run reproduced all 619,569 library comparison cases.

### Owned String and map projections (2026-12-11)

Native `RustString.retain` accepts a Unicode scalar predicate, and `intoBytes`
moves the native String into a `Vec<u8>`. On the JVM, `retain` commits the
retained prefix even when the predicate throws. Native BTreeMap and HashMap
`intoKeys` and `intoValues` move the map for every supported key class. An
unsigned key keeps its Rust type in the iterator and is converted to its Java
carrier when yielded.

The generator records 8,153 native members and 619,569 Rust comparison cases,
including 25 `String::retain` cases. On Windows x86-64, `rjcVerifyLocal`
passed with 380 JUnit and 42 Python tool tests. The native examples matched
plain Java through FFM on Java 22 and JNI on Java 8, 11, 17 and 21. The
separate Stage 2 borrow comparison passed with rustc 1.94.1.

### Stable Rust toolchain and execution plan

- [The execution plan](EXECUTION-PLAN.md) records the current native IR
  restrictions, the target structure and the ordered work.
- The fixed Rust 1.91.0 requirement is replaced by one rule in
  `definitions/toolchain.json`: stable channel, 1.91.0 or later. See
  decision D-2026-12-06-01. The upstream source archive is still 1.91.0.
- Windows x64 with rustc 1.94.1 passed 345 JUnit tests, five Python tool
  tests, the ten Stage 2 borrow fixtures and the Vec mapping signature
  check.

### JNI boundary for Java 21 (2026-12-08)

- `-PrjcNativeBoundary=jni` builds a native JAR for Java 21
  ([decision D-2026-12-08-09](ARCHITECTURE.md#d-2026-12-08-09--a-jni-boundary-for-java-21)).
- Verified on Temurin 21.0.4: all nine examples (`PrimitiveFamily`,
  `Arithmetic`, `RustIntegers`, `RustValues`, `RustVectors`,
  `RustIterators`, `RustSlices`, `Particles`, `MixedBoundary`) equal
  to a plain JVM; the native memory budget refuses as on the other
  boundary; slices lent and copied; the
  rules of native objects and slices throw as on the other boundary.
- An x86-64 JAR carries the baseline and the x86-64-v3 library; the
  second replaces the first at load where the processor allows
  (`RegisterNatives`), and the load fails if it did not.
- Measured: [a call 4.5 ns; indexed loop 0.085 ns per element with the x86-64-v3 library](BENCHMARK-RESULTS.md#jni-boundary-on-java-21-2026-12-08).
- `-PrjcNativeBoundary=both` builds one multi-release JAR: JNI on
  Java 21, the foreign-function API on Java 22 and later
  ([decision D-2026-12-08-10](ARCHITECTURE.md#d-2026-12-08-10--one-jar-for-both-boundaries-is-a-multi-release-jar));
  the nine examples run from it on both.
- `-PrjcJavaRelease=17` builds such a JAR for Java 17
  ([decision D-2026-12-08-11](ARCHITECTURE.md#d-2026-12-08-11--java-17-is-the-lowest-version-of-a-jni-native-jar));
  the nine examples run from one JAR on Java 17, 21 and 25. The
  runtime classes outside the foreign-function set are compiled for
  Java 17.
- `-PrjcJavaRelease=8` or `11`: the classes are compiled for Java 17
  and rewritten for the older JVM
  ([decision D-2026-12-08-12](ARCHITECTURE.md#d-2026-12-08-12--java-8-and-11-class-files-compiled-for-java-17-are-rewritten)).
  The nine examples run from one JAR on Java 8, 11, 17, 21 and 22.
- Limits: before Java 19 a native object used on another thread throws
  `IllegalStateException`.
- The generated library's rustc-computed tests also run on Java 8,
  11 and 17 JVMs (`rustCasesOnJava8`, `11`, `17`, in `check`).

### Native objects (2026-12-08)

- A class that implements `NativeObject` is a Rust struct in a native
  JAR; JVM code holds a checked handle and frees it with `close()`
  ([decision D-2026-12-08-07](ARCHITECTURE.md#d-2026-12-08-07--native-objects-a-class-is-a-rust-struct-the-jvm-holds-a-handle)).
- Verified: `NativeExecutionTest` example `Particles` (constructor,
  five methods, two `VecF64` fields and a counter, two objects alive at
  once, panics) prints the same on a plain JVM and natively with both
  libraries; a call after `close()` and a call from another thread
  throw natively. `NativeJarPackagingTest.nativeObjectRulesFailTheBuild`:
  twelve rule violations fail the build.
- A panic is caught once per exported function
  ([decision D-2026-12-08-08](ARCHITECTURE.md#d-2026-12-08-08--a-panic-is-caught-once-at-the-exported-function)).
- Measured: [indexed loop level with the JIT; 8 ns per call](BENCHMARK-RESULTS.md#native-object-and-single-panic-guard-2026-12-08).
- Methods call methods of the same object and take Java arrays as
  slices (`Particles.stepTwice`, `load`, `store`; equal on the JVM,
  lent and copied).
- An argument that reads the value its call changes now compiles for
  mutable slices too: `values.set(i, values.index(i) * f)` (the other
  arguments are evaluated before the reborrow, as for owned values).
- Several native object classes in one JAR (`Particles` with helper
  `Tally`, both kinds alive at once, equal on the JVM).
- A native object as a field or local of native code
  (`Particles.tally`, `Particles.record`): held by value, equal on the
  JVM; four misuse cases fail the build.
- Native objects as method parameters, from JVM code and between
  native methods (`Tally.absorb`, `absorbBoth`, `Particles.take`;
  equal on the JVM); the same object twice in one call is refused.
- Measured: [calls on a held or lent object cost what the Java calls cost](BENCHMARK-RESULTS.md#native-object-held-by-native-code-2026-12-08).
- Limits: listed in the decision; objects are not yet results.

### Processor levels (2026-12-08)

- A native JAR carries two libraries per x86-64 target: baseline and
  `x86-64-v3`. The loader uses the second only where the baseline
  library finds every required feature
  ([decision D-2026-12-08-06](ARCHITECTURE.md#d-2026-12-08-06--two-libraries-for-x86-64-baseline-and-x86-64-v3-chosen-at-load)).
- Verified: every `NativeExecutionTest` example gives the same output
  with the chosen library and with `-Drjc.native.cpuLevel=baseline`;
  the JAR holds both; `NativeJarAssembler` accepts both.
- Measured: [sum of a lent array 3x faster than baseline and faster than the JIT; nothing for sort; slower at 16 elements](BENCHMARK-RESULTS.md#processor-level-baseline-and-x86-64-v3-libraries-2026-12-08).
- Not verified: a processor without AVX2 (the fallback path ran only
  by the property), Linux, macOS.

### Java arrays as slices in native code (2026-12-08)

- A native method takes slices of primitives next to primitives:
  `SliceI32` is `&[i32]`, `SliceMutF64` is `&mut [f64]`, twelve element
  types. Helpers take them too. The whole slice library applies to the
  caller's array: `Kernels.sortSlice` sorts a Java `int[]` in place.
- Short arrays are lent without a copy, long ones copied
  ([decision D-2026-12-08-05](ARCHITECTURE.md#d-2026-12-08-05--java-arrays-reach-native-code-as-slices-lent-when-short-copied-when-long)).
- Verified: `NativeExecutionTest` example `RustSlices` (six methods,
  five element types, sizes 0 to 20,000 on both sides of the limit):
  results and array contents equal to plain Java when lent and when
  every array is copied; elements outside a slice untouched; panics
  reported; overlapping writable slices refused.
  `NativeJarPackagingTest`: `Object`, `int[]` and `VecI32` parameters
  fail the build.
- Measured: [sort 2–4.3x faster, plain sum slower than the JIT](BENCHMARK-RESULTS.md#slice-parameters-the-callers-array-in-native-code-2026-12-08).
- Limits: Java 22+; a writer on another thread and a long-running
  method on a short array are not checked; results are primitives
  only.

### Generated Rust library (2026-12-07)

`tools/generate_families.py` generates, from 477 rules, 3,862 functions
in 76 types: ten integer classes (`I8` … `USize`, 1,035 functions), `F32` and
`F64` (62), the enums `Ordering` and `FpCategory`, `Option` and `Result`
(25), `Tuple2`–`Tuple4`, ten vector classes
(`VecI8` … `VecUSize`, 240), twenty slice classes (`SliceI8` … for
`&[T]`, `SliceMutI8` … for `&mut [T]`, 350, with index read and write),
ten slice iterators (`IterI8` …, 130), `SaturatingI8` … and `NonZeroI8` …
and `WrappingI8` … (1,033, with operators, comparison and `Clone` as methods) and `Panic`. Java signatures come from
`tools/rust_signature.py`, panic facts from `tools/rust_effects.py`.
1,668 Rust items have a Java counterpart. Ranges (`RangeI32` for `core::ops::Range<i32>`, `RangeInclusiveI32` for `start..=end`, ...) and the iterator that owns a vector (`IntoIterI32`, from `vec.intoIter()`) are iterators for each integer type; `VecI32.fromIter(iter)` is Rust's `collect` and `vec.extend(iter)` appends; these, `chain` and `zip` take an `IntoIterator`, which a vector, a shared slice and every iterator are. All of these run in native code. `Iterator` and `DoubleEndedIterator` are generated interfaces whose default methods are the trait's provided functions, with sixteen adapter classes (`Skip`, `Take`, `StepBy`, `Chain`, `Zip`, `Enumerate`, `Map`, `Filter`, `Rev`, `TakeWhile`, `SkipWhile`, `MapWhile`, `FilterMap`, `Fuse`, `Inspect`, `Peekable`); in native code a chain is the Rust iterator itself (`Skip<Integer, IterI32>` is `core::iter::Skip<core::slice::Iter<'_, i32>>`), a Rust function that takes `self` moves the Java local, and rustc rejects a later use. A lambda passed to an iterator function (`map`, `filter`, `fold`, `all`, `any`, `position`, `find`, `reduce`, `take_while`, `skip_while`, `map_while`, `filter_map`, `find_map`, `max_by_key`, `min_by_key`, `max_by`, `min_by`, `rfind`, `rfold`, `Peekable::next_if`) is a Rust closure in native code; its body is one expression or a block of statements, and it may read locals of the method. A method reference to a static method of the program, to a Rust library function or to a method of a local (`out::push`) is a closure too. A fault in the lambda (a division by zero, a Rust panic, a failed allocation, a fault of a called method) ends the native method with the same Java exception as on the JVM. `for_each` and `inspect` are native too. A function held in a variable, a field or a parameter, and any other method reference, fail the native build. Classes are in packages that follow
Rust's module tree (`dev.rjc.rust.primitive`, `.core.option`,
`.alloc.vec`, …); see DEVELOPMENT-INFRASTRUCTURE.

Native code: 3,919 members are in the generated compiler table
`RustIntrinsic` and are lowered to calls of the real Rust functions.
Library values (`Option`, `Result`, tuples, `Ordering`, `FpCategory`)
are Copy Rust values in locals and expressions of one native method; a
`Vec*` is an owned `Vec<T>` with one local; a slice is a real Rust
reference, so rustc rejects a view used after its vector changed and the
build fails. A Rust panic in native code
reaches the JVM as `dev.rjc.rust.Panic` (status 5, ABI version 2). A
`Vec` function that may allocate reserves with `try_reserve` first and
reports failure as `OutOfMemoryError`. Anything without a table row is a
build error in native code.
[How it works](DEVELOPMENT-INFRASTRUCTURE.md#family-generator)

Verified on x86_64 Windows with rustc 1.94.1:

- `RustFamiliesTest` (257,117 cases), `RustVecTest` (5,108 cases, with
  capacity and panics) `RustSliceTest` (13,120 cases) and `RustIterTest` (15,840 cases of chained iterator functions) and `RustSourcesTest` (27,336 cases of ranges, `into_iter`, `from_iter` and `extend`): JVM bodies against values a rustc-compiled
  program printed.
- `NativeExecutionTest`: 1,369 functions run natively and compared with
  the same values; `RustValues`, `RustVectors`, `RustCollections` and `RustIterators` compare native runs
  with plain Java runs.
- All 3,919 native Rust functions compile under rustc with `-D warnings`.
- The gate checks that generated files are current and that each of 2,714
  tagged methods has the structure of its Rust item (2,704; trait functions
  through the implementation rows of the snapshot) or states the
  difference (151; most are trait functions whose associated type the
  gate does not resolve yet).
- 337 JUnit tests and 25 tool tests pass.

Not claimed: correctness outside the listed values; the other five
targets (unrun); a memory budget for native `Vec` growth; panic
messages from native code; library values across a native method
boundary; closures in native code; borrow rules for `Vec*` and slices on the JVM (`RjcIntVector` and its
model in the JVM ownership checker are deleted; rustc checks these
borrows in native code).
The cost of `catch_unwind` on fallible calls is not measured.

### Typed native faults (2026-12-07)

- Native code reports a Java exception as a typed fault. Rust kernels
  return `Result<T, JavaFault>`; the exported function encodes the kind
  in the result status and the operands in the value. The generated
  binding throws `ArithmeticException("/ by zero")` or
  `ArrayIndexOutOfBoundsException("Index i out of bounds for length n")`.
- The authored Java body is no longer re-run after a native fault.
  `RetryArithmetic` is removed and the owned-array export returns the
  same result structure as checked scalars.
- Known difference from the JVM: the exception's stack trace starts in
  the generated binding, not at the faulting source line.
- The remaining JVM fallbacks were removed the same day; see the
  execution policy section below.
- Windows x64, rustc 1.94.1: 351 JUnit tests passed, including the
  three packaged examples with exact exception messages. The direct
  Rust ABI test `tests/checked_owned_array.rs` passed against the
  generated kernels and checks fault kind, index and length.

### Execution policy: native by default, no JVM fallback (2026-12-07)

- Every method in the native source and its helper sources is native
  unless `@dev.rjc.runtime.Jvm` applies to it, to an enclosing type or
  to its package. `@NativeOnly` cannot be combined with `@Jvm`. Method
  selection (`rjcNativeMethods`) and the fallback switch
  (`rjcNativeFallback=jvm`) are removed; using either stops the build
  with an explanation.
- A native method that cannot be lowered fails the build. The message
  gives the source location, the reason, and the two fixes: supported
  constructs or an explicit `@Jvm`.
- Boundary checks at build time: JVM code may call a native method
  only through a generated binding (public methods of the primary
  class). Native code may not call a `@Jvm` method; native-to-JVM
  bridges do not exist yet.
- The packaged classes contain no authored native body. A bound method
  is one call to its binding. Any other native method throws
  `IllegalStateException` if JVM code reaches it reflectively.
- Runtime failures are defined errors, never a switch to the JVM:
  negative array length gives `NegativeArraySizeException` with Java's
  message; a request over the native memory budget, or a failed native
  reservation, gives `OutOfMemoryError`; a null array argument gives
  `NullPointerException` at the binding. The four-MiB per-allocation
  placement bound is removed; `rjc.native.memoryBudgetBytes` (default
  64 MiB) is the limit.
- Initialization fails with a named cause for a JAR without the host
  library, an unsupported platform, a digest mismatch, a missing
  digest, a library the system loader rejects, a missing export, and
  a library built for another ABI version (`PackagedNativeLoadTest`).
  Each library exports `rjc_abi_version`; the loader compares it with
  `NativeSignature.ABI_VERSION` before binding any method. The version
  is a hand-maintained constant.
- `rjc.toml` is parsed by `ScopeConfig`. Mandatory settings accept one
  value; `fallback = true` and similar are errors. Efficiency settings
  accept `warning` or `allow`; `error` is refused because that analysis
  is not implemented. The file does not yet select the scope.
- Not done: an ABI version derived from the generated signatures,
  bridges for native-to-JVM calls, and
  reconciliation of the earlier `--safety`/`--memory`/`@RjcStrict` CLI.
- Windows x64, rustc 1.94.1, Gradle Java 22: 361 JUnit tests passed.
  The three examples ran packaged; with a zero native budget the two
  allocating examples exit with the budget `OutOfMemoryError` and the
  scalar example still matches plain Java. Stage 2 borrow comparison,
  the Vec mapping witnesses and `tests/checked_owned_array.rs` passed.
  Other targets and the edited CI workflow were not run.

### Gate hardening and native-strict requirements (2026-12-07)

- `NativeExecutionTest` compiles the three native JAR examples with
  rustc, packages them without JVM fallback and compares each run with
  plain javac output, plus a zero-budget run. It is part of
  `:compiler:test` and so of `rjcVerifyLocal`. A missing Rust toolchain
  fails the gate. `-PrjcSkipNative=true` skips it and the verification
  report says so.
- `UnsupportedJava` reports rejected source with a location.
  `InvalidIr` reports a broken IR invariant and is no longer caught by
  the pattern fallbacks in `RustKernelEmitter`.
- [The native-strict requirements](NATIVE-STRICT-REQUIREMENTS.md) are
  recorded and [the execution plan](EXECUTION-PLAN.md) is reordered
  around them. No policy behavior changed: native remains opt-in and
  the four fallback mechanisms still exist.
- Windows x64, rustc 1.94.1: 350 JUnit tests passed with the Gradle
  Java 22 toolchain.

### Structured scalar control flow

- `ScalarFlow` is a statement tree: `Store`, `WriteElement`, `If`,
  `Loop`, `Scope`, `Break` and `Return`. The frontend lowers statements
  in source order. Java `continue` leaves a scope around the loop body,
  so for-loop updates and do-while tests still run. The IR rejects
  breaks without an enclosing label, duplicate labels and bodies that
  can end without a result.
- Labeled `break`, labeled `continue` and labeled blocks are accepted.
  `switch`, `throw` and handlers remain unsupported.
- The Rust renderer emits `loop`, labeled blocks and `break`. The
  earlier `enum Block` dispatch loop is removed. The registry has 21
  classified operations and no terminator kind.
- Windows x64, rustc 1.94.1, Java 25: 347 JUnit tests passed. The
  primitive fixture, including 936 labeled-flow cases against an
  independently written Java reference, agreed on plain javac, native
  and zero-budget runs. The Arithmetic and mixed-source JARs ran. Java
  22, simulated missing-target fallback, the earlier array and record
  benchmarks and the other five targets were not rerun.
- One generated kernel (`PrimitiveFamily.flow`, 2,000,000 iterations)
  measured 5.39 ms per call with the dispatch loop and 0.13 ms with the
  structured form. [Method and limits](BENCHMARK-RESULTS.md#structured-scalar-flow-2026-12-06)

### Checked read-only borrows of stable arrays

- Internal native helpers accept one shared array with primitive
  arguments, checked indexed reads and length. A fully initialized
  record array can be indexed before projecting a primitive component.
  The Rust slice is scoped to the verified native calls.
- The compiler traces array forwarding from copied JVM entries and
  rejects any path into a helper requiring stable storage. It also
  rejects borrowed-element mutation and array binding changes.
- Checked initialization and borrowed consumers use the existing
  owned-array retry status. The owner is dropped before the JVM
  reproduces the original bounds or arithmetic exception.
- Windows x64 passed 342 JUnit tests, two direct Rust ABI tests, the
  pinned library and borrow comparisons, and the existing Arithmetic
  JAR. The primitive example ran on Java 22 and 25. A separate native
  JAR verified indexed reads of nested record fields.

### Checked access to fresh primitive arrays

- Packaged int-length kernels can use the scalar graph after allocating
  one fresh primitive array. Reads, length, simple and compound stores,
  and statement increments share typed places. The native Vec is
  default-initialized with the matching Java primitive representation.
- Safe Rust accessors check dynamic indices. The graph preserves Java's
  different failure order for simple and compound assignment. A
  region-local bounds or arithmetic fault releases native storage and
  retries the authored Java body. The existing size and budget guards
  still apply.
- Indexed access to copied JVM input, reference-array stores, escaping
  arrays, general borrowing and in-region Java exception handlers
  remain pending.
- Windows x64 verification passed 340 JUnit tests, the pinned Rust
  borrow comparison, two direct Rust ABI tests and the existing
  Arithmetic JAR. The primitive example passed with javac, native
  execution, a zero native budget and simulated missing-target fallback.

### General compiler foundation and generated operations

- The generated primitive inventory covers all eight Java value types.
  Scalar regions share Java promotion, casts, unary and binary operators,
  typed calls and conditional expressions. Primitive local assignment,
  compound assignment, statement increments, branches and loops use
  validated basic blocks with jump, branch and return terminators.
- Scalar integer faults propagate through Rust Result and replay on the
  JVM. The existing two-int ABI remains for total kernels. Other scalar
  methods have generated carriers and checked methods use a separate
  result status. General exception handlers remain pending.
- Places compose a local with projections. Record layout uses primitive
  and nested value fields with alignment and tail padding. Native-owned
  arrays support primitive initialization and checked full fills. Other
  array representations, borrowing across arbitrary places and general
  class representations remain open.
- Gradle gates check generated primitive and Vec mapping tables. The
  primitive scope is recorded in the decision log. The Vec mapping
  signature witnesses use the pinned compiler. [Phase inventory](../definitions/roadmap.json)
- Windows x64 passed the plain javac, native Rust, and simulated missing-target
  runs of the primitive fixture, including 2,000 seeded inputs. The existing
  Arithmetic and mixed-source JARs passed as well as the mixed primitive record
  placement, allocator checks, 339 JUnit tests, five Python tests and the
  Rust 1.91.0 borrow comparison. The platform matrix includes the primitive
  fixture for additional targets.

### Mixed JVM and native source

- `rjcNativeMethods` selects explicit native entries in an ordinary Java class.
  The demo and negative tests cover native dispatch after a managed read,
  a JVM-side write, unsupported object arguments and JVM-only callees.
- The compiler resolves three versioned JVM ownership contracts only against
  its trusted runtime class files. Copied annotations on substitute runtime
  bytecode do not activate the consuming effect. The developer tool checks
  contract IDs, test references and the generated effect table.
- The mixed-source demo passed plain javac, native Windows x64 execution with
  Rust 1.91.0 and simulated missing-target JVM fallback. It checks wrapping
  arithmetic, state updates and a managed null exception. The native JAR
  matrix includes the demo for its existing Windows, Linux and macOS targets.
- Pending work includes verified record carriers at the ABI, synchronized
  snapshots, shared and exclusive cross-language loan protocols, allocation
  transfer, managed and native object handles, callbacks, typed errors,
  general effect inference and automatic partitioning. See
  [the interoperability design](JAVA-NATIVE-INTEROP.md).

### Typed buffer places

- `OwnershipPlace` distinguishes a whole owner from an aligned, in-bounds
  integer slot. The analyzer compares projections for conflicts and keeps
  initialization and destruction at the whole owner. Reborrows retain the
  parent's location.
- Java buffer reads and writes lower to a slot for a stable, directly
  constructed receiver with a proven literal capacity and offset.
  Reads through the owner require an unborrowed buffer, matching the
  runtime. Dynamic offsets and Java view creation keep the whole-buffer
  analysis. The JVM and native runtime checks are unchanged.
- Tests exercise disjoint slots, conflicting reads and release, and
  imprecise or invalid projections. A partial-borrow frontend contract
  and typed record field projections remain open.

### Pinned source lookup and typed exceptional edges

- `rjc_dev.py inspect` has focused `exception-edges` and `places`
  topics. With `--source` it verifies the pinned Rust or OpenJDK file
  fingerprint and prints numbered excerpts, alongside RJC implementation
  and test references. CI validates topic metadata and local paths.
- `TypedControlFlow` explicitly represents normal and exceptional
  continuations and projects them into `OwnershipAnalysis`. The
  production Java ownership frontend uses it for statement effects,
  resource initialization and cleanup, and method exits. The tests check
  that failure during construction does not acquire ownership and that
  failed cleanup preserves an earlier ownership obligation.
- The next slice is a typed place and a checked projection. Native
  execution of general Java exceptional control flow remains pending.
  [Source queries and usage](DEVELOPMENT-INFRASTRUCTURE.md)

### Development automation

- `AGENTS.md` records the read-only Javelin reference, permission to reuse
  original Javelin tooling, and the RJC automation workflow.
  [Reference audit and decisions](DEVELOPMENT-INFRASTRUCTURE.md)
- The `@IrOperation` annotations (earlier `tools/native-ir.json`) are the canonical input for the sealed-operation
  rows in the native safety registry. `rjc_dev.py` supports concise status,
  focused inspection, JSON coverage, generation, and stale-output checks.
  Gradle runs the registry gate and its tests. JUnit still compares the
  generated scope with the actual sealed operation types.
- The first scope is the existing native expressions and initialization
  forms. Upstream inventories, dependency planning, revision-aware test
  evidence, and binding generation remain separate milestones.

### Typed native operations, common reductions, and nested records

- The frontend lowers attributed Java into typed operations for int values,
  local initialization, arithmetic, calls, record construction and projection,
  array ownership, slice borrows, and bounded reductions. A separate renderer
  translates those operations into Rust. Enhanced-for, indexed for, and
  postincrement while sums emit the same checked reduction.
- Enrolled nested records compose the same value types and projection rules.
  Every nested value must be freshly constructed before a projection, and
  recursive reference layouts and nullable components are rejected. Arrays
  of nested records borrow contiguous Rust-owned storage after a complete fill.
- The standalone Vec prototype uses resolved constructor, push and get
  symbols checked against a trusted runtime declaration. The mapping
  records receiver effects. Other Rust library mappings and Cargo contracts
  remain pending.
- The [safety registry](NATIVE-SAFETY.md) maps guarantees to implementation
  and tests. The JUnit gate checks sealed expression and initialization
  coverage and rejects invalid typed operations. The
  [contributor guide](NATIVE-COMPILER-GUIDE.md) describes the boundaries and
  how to add an operation or mapping.
- **326 JUnit tests**, pinned Rust comparison, and allocator tests passed.
  Plain JVM, native, fallback and budget-denied runs agreed on Windows x64
  with JDK 22 and 25, including 128 seeded array cases. The other five
  platform executions remain pending.
- Next, add typed basic blocks with explicit Java exceptional edges,
  places and effects. Then test projecting those events into the existing
  JVM ownership analysis and widening the accepted loop shapes.

### Confined records, contiguous record arrays, and native admission

- An enrolled top-level record with int components and default members can
  be constructed as a Rust struct and read through its resolved accessors.
  The example's local record compiles to the same register arithmetic as
  integer addition. Its record-array batch uses one contiguous Vec, with a
  complete-fill proof before the consumer can read the elements.
- The compiler rejects custom record behavior, identity observations, and
  arrays whose Java null slots could still be read. Java-authored fallback
  bodies handle cases outside the native allocation bounds or budget.
- The packaged runtime admits at most 64 MiB of compiler-placed array
  payloads by default, shared within one runtime class loader. Set
  `rjc.native.memoryBudgetBytes` to change the limit. Counters expose
  current and peak admitted bytes and admitted/rejected calls. They exclude
  allocator overhead and unrelated memory.
- **321 JUnit tests**, the pinned Rust comparison, and both allocator tests
  passed. The tests cover concurrent admission, release on exception, and
  one Rust allocation and release for an admitted record vector. Windows
  x86-64 JDK 22 and 25 passed plain Java, native, missing-target fallback,
  budget denial, and cleanup. The other platform runs remain pending.
- [Record-array measurements](BENCHMARK-RESULTS.md#contiguous-record-arrays-2026-12-05)
  include warmed throughput, first call, and allocated JVM thread bytes.
  Nested record components are the next representation slice. Prove
  non-null construction and non-escape transitively before flattening
  their fields into another native layout.

### Java-authored arrays placed inside native regions

- The native packager lowers a verified length-taking `int -> int` method
  whose only array is a fresh `new int[length]`. It checks an optional
  complete fill and a single read-only borrow to the resolved consumer,
  including consumers in another helper source. It rejects observable
  identity, unproven bounds, and unsupported aliases.
- The facade passes only the length. Rust reserves and owns a local Vec,
  initializes it with zeros or the verified fill expression, and releases
  it on return. Negative lengths, lengths above 1,048,576 and rejected
  native reservations use the original Java allocation. This guard bounds
  native memory per call and keeps the JVM's own size and exception policy
  on the Java branch. Native allocations draw from a different resource pool.
- **317 JUnit tests**, the pinned Rust comparison, and both generated
  allocator tests passed. Windows x86-64 with Temurin 22 and 25 passed the
  plain JVM, packaged native, and missing-target fallback smoke cases,
  including zeroing, wrapping arithmetic, concurrency and heap-limit behavior.
  The assembled required-native JAR also ran and rejected an absent target.
  Other target runs remain pending in CI.
- The allocation/fill/sum benchmark matched all checksums. At base length
  16,384 the packaged median was 1.517 µs/call versus 10.449 µs for Java.
  [Method, sizes, and ranges](BENCHMARK-RESULTS.md#in-region-owned-int-array-2026-12-05)
- The next representation candidate is a primitive-only record with a
  synthesized canonical constructor and accessors, used entirely within
  one native region. Explicit constructors, overridden accessors, reflection,
  and identity observation require further analysis. Continue expanding
  region selection across sources toward packages.

### Cross-class native regions and memory strategy measurements

- `rjcNativeHelpers` enrolls additional Java sources for attributed call
  resolution. RJC discovers reachable static methods, distinguishes overloads
  in helper classes, and exports only the entry class. The example's
  `Arithmetic.process` calls both helpers in `BatchMath` inside Rust. Optimized
  Windows assembly vectorizes the loop and contains no helper calls.
- `NativeIntKernel.invokeBulk` supports an explicit stable-input bulk copy.
  `OwnedInts` now supports both bulk and ordered int reads into its reusable
  allocation, as well as native-owned data with no repeated copies. The
  packaged heap-array path continues using ordered Java reads.
- `-Drjc.native.profileStartup=true` reports cold loader and symbol stages.
  [Memory and startup measurements](BENCHMARK-RESULTS.md#native-memory-strategy-comparison-2026-12-05)
- **314 JUnit tests**, the pinned Rust comparison, and native interop passed.
  Windows x86-64 with Temurin 22 and 25 verified plain Java, packaged native,
  missing-target fallback, and shutdown cleanup. Other native targets remain
  pending execution.
- Next, prove non-escape for one Java-authored allocation inside a native
  region, preserve zero initialization and Java error behavior, and lower
  the allocation to Rust-owned storage. Extend region selection and test
  primitive-only records with a bounded layout and no escaping identity.

### Shared native ABI and packaged batch regions

- `NativeSignature` defines the scalar and read-only integer-slice ABI used
  by the Rust emitter, generated Java companions and standalone FFM samples.
  The package example contains ordinary Java `sum` and `process` methods.
  One call to `process` enters Rust and invokes private `calculate` and
  `normalize` helpers. Optimized Windows assembly inlines the helpers and
  contains packed integer additions.
- Attributed same-class graphs support initialized int locals in an array
  region and division by a nonzero int literal. The compiler rejects cycles,
  external calls, repeated array traversals, and unsupported export signatures.
  The runtime copies non-null arrays into a confined allocation for the call.
- Plain javac, native JAR and simulated missing-target JVM fallback matched
  on Temurin 22 and 25 on Windows x86-64, including empty and null input,
  negative values, overflow, and repeated concurrent calls. A separate
  corruption test rejected the DLL with fallback enabled and cleaned up the
  extraction. The local assembled JAR also passed. The six-target CI workflow
  runs both the plain and packaged fixtures, with execution elsewhere pending.
- The full regression passed with **312 JUnit tests** and the pinned Rust
  comparison. [Packaged batch timings](BENCHMARK-RESULTS.md#packaged-integer-batch-2026-12-05)
- Next, trace reachable methods across source units using attributed symbols
  and prototype an explicit native value representation for a primitive-only
  record. Develop project selection and memory strategy work in parallel with
  the native platform matrix.

### Source-transparent native JAR packaging

- The Gradle packager takes an ordinary Java scalar class and optional caller
  sources. It emits Rust, generated Java bindings and a self-contained JAR
  under `build/rjc/`. An assembler combines compatible target-specific JARs.
  The default build resolves the installed pinned rustup toolchain.
- Windows x86-64 packaging and normal Java calls ran on JDK 22 and 25.
  The packaged and assembled JARs both removed their extracted DLLs and
  temporary directories on normal shutdown on both JDKs. The assembler
  rejected a manifest-only target without replacing the output.
  The integrity test rejected a changed DLL with fallback enabled. Explicit
  fallback worked for a simulated missing platform and required native mode
  rejected it. An ARM64 build gave a missing-target-std diagnostic without
  replacing the last successful JAR. The other five native CI jobs await
  results. [Target matrix](NATIVE-JAR-DISTRIBUTION.md#platform-matrix)
- Full regression verification passed with **309 JUnit tests**, Stage 1
  fixtures, JVM examples, and pinned Rust comparison. The scalar timing probe
  measured **3.533 ns/call** for packaged FFM dispatch versus **0.358** for
  plain Java. This small call does not amortize the boundary.
  [Raw timing and methods](BENCHMARK-RESULTS.md#packaged-scalar-dispatch-2026-12-05)
- Next: run the native matrix across actual platform runners and adapt the
  verified array ABI to generated Java bindings. Package-level selection and
  broader Java native semantics remain open.

### Checked array boundary and native Vec reuse

- Gradle compiles `examples/native/` as `nativeDemo` with an explicit `:runtime`
  dependency. The native benchmark reuses that output and passed its scalar
  and array interoperability checks.

- `NativeIntKernel` calls the emitted array bridge from ordinary Java. It
  supports per-call heap-array copies, a reusable copy buffer, and native-owned
  input that Java fills directly. Wrong-thread and closed-buffer or closed-library
  calls fail. The raw Rust slice is confined to the generated ABI shim.
- The emitter accepts attributed, acyclic same-class scalar calls. It also
  mapped a local `RjcIntVector` with proved constant indexing to actual Rust
  `Vec<i32>` (replaced by `VecI32`; `RjcIntVector` is deleted). The compiled example passed FFM checks for raw integer results,
  helper graphs, and Vec. Emitted MIR shows destruction. Injecting a move-then-use
  into a generated-file copy produced rustc E0382 mapped to the Java method.
- In the boundary benchmark, all paths matched checksums. Medians were
  **0.220 ns/element** on the JVM, **0.132** with allocation/copy/close per call,
  **0.100** with a reusable copy buffer, and **0.032** without per-call copying
  from native-owned data. Cold native setup was much higher and is reported
  separately. The results cover one 16,384-element kernel on Windows x64.
- Full JVM and pinned Rust comparison verification passed with **305 JUnit
  tests**. Native interop and the timings are in the separate experiment script.
  Next: sweep array sizes to identify the practical break-even point and add
  an audited Cargo path-dependency adapter with generated ABI declarations
  before exposing third-party crates.
  [Reproduce](NATIVE-BACKEND-EXPERIMENT.md#reproduce) · [Raw results](BENCHMARK-RESULTS.md#checked-java-to-native-array-boundary-2026-12-05)

### Java-to-Rust native backend experiment

- `:compiler:emitRustKernel` validates a small attributed Java subset and emits
  Rust for wrapping integer arithmetic and an enhanced-for array sum. Unmodified
  rustc 1.91.0 compiled the emitted source and generated native code. The
  existing JVM compiler and its default behavior remain available.
- Rust and Java agreed on empty inputs, negative values, both overflow
  directions, and all measured checksums. Java FFM invoked the generated
  scalar C export successfully. The slice benchmark remains on the Rust
  side of the boundary.
- The full gate passed with **303 JUnit tests**, Stage 1 fixtures, JVM examples,
  and the pinned Rust borrow comparison. The native script passed separately
  and captured timings and code artifacts.
- The generated and handwritten Rust kernels both measured a median
  **0.026 ns/element** in this workload. Java measured **0.209 ns/element**
  with inlining enabled. The decoded code showed packed Rust adds and scalar
  unrolled HotSpot adds. Transfer, boundary and application costs remain
  unmeasured. [Benchmark details](BENCHMARK-RESULTS.md#java-to-rust-sum-kernel-2026-12-05)
- Next for native interop is an explicit owned or copied buffer boundary that
  proves range, lifetime and aliasing, then measures end-to-end transfer and
  kernel cost. The direct rustc integration audit identifies a pinned driver
  and query-provider spike as the next test of deeper reuse.
  [Architecture and reproduction](NATIVE-BACKEND-EXPERIMENT.md)

### Primitive result payloads and compiler scalar replacement

- `scalar-replace-int-results` eliminates a private `Result.Ok<Integer, E>`
  and its box when a direct payload access or a provably successful type pattern
  consumes the integer. Tests compare execution under JVM verification and
  preserve methods with escapes, failure producers and handlers. The compiler
  rejects a mismatched runtime classpath before publishing.
- On the same local source, interpreted allocation fell from about 32 B/call to
  zero. Warmed HotSpot also measured 32 to zero when factory inlining was
  deliberately disabled. Both variants measured zero in default warmed HotSpot.
- `IntResult<E>` keeps an escaping successful integer as a primitive without
  changing generic `Result`. The repeated escaping probe measured **16 B/op**
  for the primitive RJC outcome versus **24 B/op** for generic RJC, matching the
  primitive Java control. The division example now uses `IntResult` and ran
  successfully under JVM verification.
- Full verification passed with **300 JUnit tests**, Stage 1 cases, JVM
  examples and the pinned Rust Stage 2 comparison. Next for this pass: prove
  variant and payload facts across a join where one path produces `Ok` and the
  other `Err`, before attempting a mixed-success switch transform.
  [Results and commands](BENCHMARK-RESULTS.md)

### Consuming arguments and standard outcomes

- Strict RJC recognizes `RjcOwnedBuffer.readIntAndClose(owner, offset)` as a
  consuming call by its resolved runtime symbol and versioned contract. The
  caller passes the owner directly. The verifier rejects live loans and later
  uses through the original binding or a tracked alias, including on a caught
  read failure. The caller's resource scope still covers failure before entry.
- The runtime now provides sealed `Result<T, E>` and `Option<T>`. RJC's result-use
  policy observes their class-retained contracts. The source inventory identifies
  standard factory variants while preserving unresolved allocation and call
  effects. The division example uses the standard `Result` and prints `42` and
  `division by zero` under `-Xverify:all`. `javap` confirms integer boxing at the
  generic boundary.
- The full verification command below passed with **296 JUnit tests**, no
  failures or errors, Stage 1 fixtures, the JVM examples, and the pinned Rust
  comparison. The upstream Rust call-argument fixture also reproduced E0382
  in a direct rustc invocation.
- The escaping Java probe measured 24 B/op for RJC and for the boxed Java
  control, versus 16 B/op for primitive Java records. The pinned Rust probe
  measured inline layout sizes for the corresponding variants.
  [Measurements and reproduction](BENCHMARK-RESULTS.md#escaping-outcome-representation-2026-12-05)
- General user-defined consuming contracts, cross-thread transfer, typed
  propagation, and specialized outcome lowering remain open. The next
  representation experiment is a primitive success payload and variant facts
  flowing from a factory through an attributed switch, with a generic Java
  boundary when the value escapes.

M0 and M1 are complete. M2 remains in progress alongside the early result-use
and JVM scalar-replacement experiments. The preceding checkpoint started from clean
commit `f8db349` with a passing `rjcVerifyLocal` gate and 283 JUnit tests.

### Rust-equivalent scope and direct result-use checkpoint

- The project mission and roadmap now cover Rust language semantics, compiler and
  runtime mechanisms, standard library, and tooling. The [capability registry](RUST-CAPABILITIES.md)
  tracks evidence, proposals, verified slices and outstanding tests by mechanism.
- `--result-use require` enables `@RjcMustUse` for the caller's selected method and
  nominal result type. It validates direct discards before emission and reads
  class-retained contracts from dependencies. It is a separate opt-in with
  processors disabled, independent of ownership verification.
- `examples/results/Division.java` uses record patterns and an exhaustive sealed
  switch over a marked outcome type. The compiler uses the same attributed javac
  task to check and generate classes. The generated Java representation remains
  a sealed interface with record implementations.
- Pinned rustc 1.91.0 reproduced the function/trait result-use diagnostics and
  ran the upstream question-mark hygiene fixture. The [ledger](RESEARCH-LEDGER.md)
  traces the Rust branch/residual lowering separately from layout and panic.
- The verification command below passed with **288 JUnit tests**, including five
  new result-policy tests, all Stage 1 fixtures, JVM examples, and the pinned Rust
  borrow comparison. Both result policy settings emitted four byte-for-byte
  identical class files for `Division` with target 21. Running the checked version
  under `java -Xverify:all` printed `42` and `division by zero`. This is a
  compile-time validation slice and has no runtime performance measurement.
- Next for typed results: establish variant tag, payload, and case-edge facts from
  attributed Java sealed switches. Validate propagation through normal return and
  exceptional cleanup paths before choosing a syntax convention or optimizing
  storage. Inherited result-use contracts and hierarchical policy enforcement
  remain open.

### Policy attribution and JVM optimization checkpoint

- `StrictSourcePolicy` attributes input units together and retains the package
  ancestry check. It records the location and attributed package, type, or method
  behind each strict marker. The regression checks the reported method when its
  body depends on a sibling input.
- `--target` now selects the javac release in policy discovery, the effect
  inventory, strict validation, ownership lowering, and class generation.
  An audit regression accepts `List.getFirst()` at target 21 and rejects it at 17.
- `scalar-replace-int-arrays` is a compile-only opt-in. It eliminates the fresh
  array and its access bytecode in `examples/optimization/Calculator.java`. It
  uses ASM 9.10.1 in the compiler and emits standard JVM class files. The option
  permits removal of the erased allocation's failure and observability, and it
  disables processors.
- Differential tests exercise signed overflow, nested reads and writes, default
  zero, exceptions and line information, reflection, concurrent calls and
  independent class loading. Negative tests retain dynamic indexing, aliases,
  escapes, identity observations, branches, and handlers.
- The interpreted allocation probe measured 32 B/call for javac and 0 B/call
  for RJC. Warmed HotSpot measured 0 B/call for both variants. See the [probe
  setup and results](BENCHMARK-RESULTS.md#local-int-array-scalar-replacement-2026-12-05).
- The pinned Rust 1.91.0 Stage 2 comparison ran separately using the toolchain
  already cached under `build/upstream-rust-toolchain/`. The default `rustc`
  on PATH is still 1.94.1.

The final command passed with **283 JUnit tests**, zero failures or errors, the
Stage 1 positive and negative fixtures, the JVM examples, and the pinned Rust
comparison. The JSON report covers `rjcVerifyLocal` and its PATH probe. The
separate comparison task used the explicit executable below.

```powershell
.\gradlew.bat rjcVerifyLocal :compiler:stage2RustComparison --offline '-PrjcRustc=build/upstream-rust-toolchain/rustup/toolchains/1.91.0-x86_64-pc-windows-msvc/bin/rustc.exe'
```

## M0 — reproducible baseline (complete)

- `.\gradlew.bat --version`: Gradle 9.9.3, revision
  `0dd6ee0b627383856db81ba6635c3fc6718160ce`.
- `java -version` / `javac -version`: Temurin 25.0.3+9, JDK 25.0.3.
- `.\gradlew.bat rjcVerifyLocal --rerun-tasks`: `BUILD SUCCESSFUL`; 18 tasks
  executed. The report is [rjc-verification.json](../build/rjc-verification.json):
  270 tests, 0 failures, 0 errors. `:compiler:stage1PrototypeTest` passed.
- Existing examples ran and printed `123`, `42`, and `28` / `[6, 9, 2, 3]`.
  The new strict Java example compiled and ran, printing `42`.
- `rustc --version` reports 1.94.1 (`e408947bf`), not pinned rustc 1.91.0
  (`f8297e351`). `:compiler:stage2RustComparison` was not run with the wrong
  compiler. This is a research comparison blocker, not a build blocker.
- The wrapper initially could not connect to its daemon inside the filesystem
  sandbox. Running the authorized Gradle command outside that sandbox succeeded;
  later commands can use `GRADLE_USER_HOME=.gradle-home` to avoid the denied
  global wrapper-cache lock.

## M1 — javac-backed ordinary-Java path (vertical-slice gate complete)

Implemented:

- `dev.rjc.compiler.Rjc` exposes `audit`, `check`, and `compile`. Compatibility
  mode is the default and accepts one or more ordinary Java source files through
  javac. It preserves javac annotation processing. The `--target` option maps to
  javac `--release`.
- Explicit `--policy strict` accepts a deliberately narrow subset: one top-level
  class; one `public static void main(String[])`; primitive local expressions;
  local `RjcOwnedBuffer` and view construction, reads, writes, borrows and moves;
  `try-with-resources`; and `RjcConsole.printInt`. Unsupported fields, methods,
  nested types, non-policy annotations and calls without a strict contract fail
  closed. `--policy auto` recognizes source-retained `@RjcStrict` on a class or
  method and inherits the marker through the current/parent package-info chain.
- The strict source-unit whitelist feeds the existing Java ownership CFG and
  complete-graph analysis. Coverage output distinguishes `VERIFIED`, `REJECTED`
  and `UNKNOWN`. Strict mode disables processors and places the runtime loaded by
  the compiler before user classpath entries. Output is compiled in a temporary
  sibling directory and published only after success to an empty destination.
- `RjcRuntimeContract` metadata marks narrowly trusted valid-handle close
  operations for the owner and view. A successful strict demo and exceptional
  body-exit test verify the javac-generated cleanup call. This assumes the runtime
  implementation is not replaced or transformed after compilation.
- The Python `.rjc` prototype remains in `check` as a regression fixture.

Verification after M1 changes:

- `.\gradlew.bat :compiler:test --rerun-tasks`: passed; all 8 `RjcTest`
  integration tests passed.
- `.\gradlew.bat rjcVerifyLocal --rerun-tasks`: passed; all 270 JUnit tests,
  Stage 1 positive/negative fixtures, existing examples and strict Java compile/run
  passed. Exact machine-readable result is in `build/rjc-verification.json`.
- Positive cases cover ordinary Java single- and multi-file compatibility,
  strict owner/view use, explicit transfer, JVM execution, and exceptional cleanup.
  Negative cases cover use after move, borrow conflict, use after close, unknown
  calls, unsupported fields, and output preservation/no publication on failure.

## M2 — policy foundation (in progress)

Added `@RjcStrict` source-retention annotation targets for package, type and method,
and `--policy auto` detection for class/method annotations through attributed javac
symbols. Explicit `--policy strict` and the compatibility default remain available.
`rjc audit` in compatibility mode also invokes the existing read-only allocation
and effect scanner without rejecting Java source. `--policy auto` now detects
`@RjcStrict` on the source type/method or in `package-info.java` for the current
package and parent package chain. An explicit compatibility policy rejects a
source with inherited `@RjcStrict` rather than weakening it. Seventeen compiler CLI
integration tests pass. The full `rjcVerifyLocal` gate passed after these changes:
279 tests, zero failures/errors after the policy-axis changes. See
[rjc-verification.json](../build/rjc-verification.json).

Added independent CLI axis names: `--safety` (`--policy` remains a compatibility
alias), `--memory managed|deterministic`, and `--optimization off`. The first
deterministic-memory implementation rejects any allocation/effect from the
conservative source inventory and additionally requires the existing strict
verified subset, even when safety is configured as compatibility. Added positive,
negative allocation/call-effect and unsupported-optimization tests. Other presets fail
explicitly. This is a fail-closed slice, not a general Java allocation proof;
hierarchical project/module/package/type/method/resource policies, `rjc.toml`,
and transitive effects remain unimplemented.

Prior M2 verification: `.\gradlew.bat --no-daemon rjcVerifyLocal` succeeded on
Gradle 9.9.3 / Temurin 25.0.3: 279 tests, 0 failures, 0 errors; existing strict
Java example and prototype regression tests passed. Rust comparison remains
unavailable because host rustc 1.94.1 differs from pinned 1.91.0.

The package strict-marker chain and CLI strict/compatibility conflict are covered.
Full project/module/package/class/method precedence for multiple policy kinds,
override checks and ownership/borrow/mutable/managed/external-effect contracts
remain unimplemented. No annotation was added for a contract the strict gate does
not consume.

Architecture direction reaffirmed: ordinary Java is the optimization input;
safety, memory and optimization policies are independent; strict memory
requirements reject unproven guarantees, while compatibility mode may preserve
JVM behavior. Interprocedural effects should include allocation, copying,
mutation, aliasing, escape, blocking, synchronization, boxing, dispatch,
exceptions and cleanup. Optimizations should complement HotSpot and be reported
with correctness evidence separate from estimated performance benefits. These
are roadmap requirements, not current compiler capabilities. The illustrative
`Frame` example and performance expectations are in `docs/ARCHITECTURE.md`.

Known limits: the strict source grammar and class shape are tiny; there is no
general Java strict mode, helper-method support, full typed policy hierarchy, full CFG
coverage, interprocedural effects, deterministic allocation proof, generated
cleanup, or cross-JDK test matrix. Runtime metadata is a trusted
compile-time boundary, not an anti-transformation mechanism. No performance claim
is made.

## Next implementation task — general native IR

Follow step 1 of [the execution plan](EXECUTION-PLAN.md). The snapshot
boundary below comes after it.

Build an explicit, verifiable snapshot boundary for managed arrays whose
writers follow the same synchronization or publication protocol. Preserve
ordinary JVM execution for call paths without that proof. Develop typed
exception handling and metadata-backed Cargo mappings independently.

### JVM policy acceptance work

Compute effective policy for each declaration using the resolved `@RjcStrict`
origins. Require verifier coverage for every affected declaration before relaxing
the one-unit gate. Test inherited markers across mixed source roots and overrides
that would weaken inherited guarantees. Then add summaries for
statically bound helper calls with a finite worklist over recursive call groups.
Keep external and virtual dispatch conservative. `rjc.toml` remains provisional
until its precedence and diagnostics have executable tests.

Start with:

```powershell
.\gradlew.bat rjcVerifyLocal
Get-Content docs/IMPLEMENTATION-STATUS.md
```

## Remaining roadmap

M2 is in progress. The full acceptance gates for M3–M13 remain pending. The Java source-to-IR audit
and research ledgers are not safety certifications. Rust `Box`/`Rc`/`Arc`/`Weak`,
`RefCell`, `Pin`, `Send`/`Sync`, NLL, partial moves, async/coroutine lowering,
allocation proofs, concurrency and optimizer mechanisms remain as recorded in
`docs/STAGE2-COVERAGE.md` and `docs/RESEARCH-LEDGER.md`.
