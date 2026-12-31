# Exploratory benchmark results

## Arrays of a native object (2026-12-25)

[`ArrayFields`](../benchmarks/current/demo/bench/ArrayFields.java) on Java 25 (FFM), and [`array_fields.rs`](../benchmarks/rust/array_fields.rs), the products written in Rust with the same `Vec<Vec<f64>>`. µs, the best call in two seconds; the range of three processes (Rust: two). [Raw numbers](../benchmarks/results/2026-12-25/array-fields.txt).

| Kernel | Java | RJC | Rust |
|---|---:|---:|---:|
| 100 steps over two arrays of 4,096 doubles that take turns | 163 to 164 | 51 to 52 | not written |
| 200 x 200 product, `a[i][k] * b[k][j]` | 4,097 to 4,170 | 4,905 to 5,070 | 4,869 to 5,027 |
| the same by rows, each row in a local | 669 to 677 | 757 to 781 | 4,670 to 4,714 |

Both products are slower than in Java. The Rust version by rows is slow as written; why was not studied.

## Going through collections on the JVM (2026-12-25)

[`WalkKernels`](../benchmarks/current/demo/bench/WalkKernels.java): the iterators of RJC's collections, each added up with `fold`, before and after D-2026-12-25-10, beside a `for` loop over `java.util`. ns for each item,
the median of three processes, equal results.

| Items of | Count | Java 25 `java.util` | Before | Now | Java 21 `java.util` | Before | Now |
|---|---:|---:|---:|---:|---:|---:|---:|
| `HashMapI32` keys | 100 | 2.0 | 7.8 | 7.2 | 1.9 | 8.8 | 7.2 |
| its values | 100 | 2.0 | 12.1 | 10.2 | 1.9 | 6.9 | 10.0 |
| its entries | 100 | 2.4 | 12.9 | 11.8 | 2.3 | 13.8 | 12.6 |
| `BTreeMapI32` keys | 100 | 5.8 | 9.3 | 7.2 | 5.3 | 9.8 | 7.1 |
| its values | 100 | 2.5 | 8.1 | 5.9 | 2.6 | 8.0 | 6.1 |
| its entries | 100 | 2.5 | 10.8 | 9.2 | 2.5 | 11.5 | 9.4 |
| `HashSetI32` | 100 | 1.6 | 8.2 | 7.7 | 1.6 | 8.6 | 7.1 |
| `BTreeSetI32` | 100 | 2.5 | 8.8 | 6.7 | 2.5 | 11.4 | 7.2 |
| `VecDequeI32` | 100 | 0.6 | 6.7 | 4.3 | 0.6 | 6.6 | 4.3 |
| `LinkedListI32` | 100 | 1.0 | 6.6 | 5.2 | 1.1 | 7.5 | 6.1 |
| `BinaryHeapI32` | 100 | 0.4 | 6.9 | 4.5 | 0.4 | 7.0 | 5.3 |
| tree entries, filter, map | 100 | 2.4 | 11.1 | 9.1 | 2.4 | 14.8 | 10.3 |
| `HashSetI32`, `forEach` | 100 | 1.7 | 6.9 | 5.7 | 1.5 | 7.0 | 5.7 |
| `BTreeSetI32`, a loop over `next()` | 100 | 2.2 | 7.8 | 5.0 | 2.5 | 8.2 | 5.7 |
| `HashMapI32` keys | 10,000 | 9.1 | 8.1 | 8.3 | 9.1 | 11.8 | 10.4 |
| its values | 10,000 | 2.7 | 17.4 | 13.4 | 2.6 | 7.3 | 14.6 |
| its entries | 10,000 | 3.7 | 17.8 | 17.5 | 3.8 | 19.4 | 19.1 |
| `BTreeMapI32` keys | 10,000 | 12.8 | 9.2 | 7.4 | 13.8 | 9.5 | 7.2 |
| its values | 10,000 | 9.7 | 8.1 | 6.0 | 8.4 | 8.1 | 6.0 |
| its entries | 10,000 | 10.9 | 10.8 | 9.3 | 12.8 | 11.6 | 9.5 |
| `HashSetI32` | 10,000 | 2.6 | 8.9 | 7.9 | 2.7 | 11.4 | 10.1 |
| `BTreeSetI32` | 10,000 | 13.0 | 8.8 | 7.1 | 13.0 | 8.9 | 7.1 |
| `VecDequeI32` | 10,000 | 0.7 | 6.8 | 4.2 | 0.7 | 6.8 | 4.4 |
| `LinkedListI32` | 10,000 | 2.0 | 7.1 | 5.1 | 2.2 | 7.1 | 5.8 |
| `BinaryHeapI32` | 10,000 | 0.5 | 7.1 | 4.4 | 0.5 | 6.5 | 5.3 |
| tree entries, filter, map | 10,000 | 12.9 | 11.3 | 9.5 | 11.7 | 15.5 | 10.7 |
| `HashSetI32`, `forEach` | 10,000 | 2.9 | 7.2 | 6.1 | 2.8 | 7.2 | 7.9 |
| `BTreeSetI32`, a loop over `next()` | 10,000 | 12.1 | 8.1 | 5.0 | 12.0 | 7.8 | 5.4 |
| `HashMapI32` keys | 1,000,000 | 43.3 | 13.2 | 14.1 | 43.2 | 14.2 | 12.6 |
| its values | 1,000,000 | 18.3 | 17.1 | 15.4 | 21.1 | 12.2 | 15.3 |
| its entries | 1,000,000 | 23.8 | 18.4 | 19.9 | 24.9 | 19.4 | 17.9 |
| `BTreeMapI32` keys | 1,000,000 | 32.0 | 9.4 | 7.2 | 27.1 | 9.6 | 7.5 |
| its values | 1,000,000 | 30.4 | 8.0 | 6.6 | 26.8 | 8.2 | 6.4 |
| its entries | 1,000,000 | 30.6 | 11.6 | 9.4 | 23.2 | 12.2 | 10.4 |
| `HashSetI32` | 1,000,000 | 19.0 | 20.8 | 12.6 | 21.7 | 21.0 | 15.9 |
| `BTreeSetI32` | 1,000,000 | 29.0 | 8.9 | 7.2 | 23.3 | 9.4 | 7.2 |
| `VecDequeI32` | 1,000,000 | 1.5 | 6.8 | 4.5 | 1.3 | 6.9 | 4.4 |
| `LinkedListI32` | 1,000,000 | 2.1 | 7.3 | 5.6 | 1.8 | 8.1 | 6.4 |
| `BinaryHeapI32` | 1,000,000 | 1.9 | 7.1 | 4.5 | 1.7 | 6.8 | 5.1 |
| tree entries, filter, map | 1,000,000 | 29.6 | 11.6 | 9.7 | 21.2 | 15.9 | 11.2 |
| `HashSetI32`, `forEach` | 1,000,000 | 19.4 | 16.9 | 10.8 | 23.0 | 16.4 | 12.4 |
| `BTreeSetI32`, a loop over `next()` | 1,000,000 | 29.2 | 8.3 | 4.8 | 20.4 | 8.3 | 5.4 |

- **What changed:** the collections' iterators give their items to `fold`, `forEach`, `count` and to chains without an `Option` for each; keys are made by a switch over their type, not by a function object.
- **Trees, deque, list, heap:** 14 to 38% less time on Java 25. Hash maps and sets gain less: most of their time goes into finding the next used place of a table that is at most half full.
- **Slower:** `HashMapI32` keys and entries among 10,000 or 1,000,000 by 2 to 9% on Java 25; its values by 25 to 98% on Java 21, `forEach` among 10,000 by 11%. Alone in a process the values take less time than before on both
  versions (7.3 to 5.1 ns with 100 keys): what HotSpot compiles together depends on the rest of the program.
- **The loop over `next()`** was not changed. It is faster here because fewer other callers share its code with it, which a program of its own need not see.
- **Still behind `java.util`** where that walks an array or few objects (small maps, hash maps of 10,000, deque, list, heap: 1.2 to 11 times); ahead of it for trees of 10,000 and more, and for hash maps of 1,000,000. The boxed key remains: a Java lambda over `Integer` takes one.
- **Negative result:** letting the tree and hash walks push their items themselves was slower than `next()` inside `Ends` (hash keys among 10,000: 17.9 instead of 8.1 ns). Java 8, 11 and 17 were not timed.

Raw output: `collection-walks.txt` in [results](../benchmarks/results/2026-12-25/).

## Ordered maps and sets of integers on the JVM (2026-12-25)

[`OrderedMaps`](../benchmarks/current/demo/bench/OrderedMaps.java): `BTreeMapI32` and `BTreeSetI32` over `java.util.TreeMap` ("Before") and over a tree with primitive keys ("Now", D-2026-12-25-09), beside
`java.util`. ns for each key, the median of three processes, equal results.

| Work | Keys | Java 25 | Before | Now | Java 21 | Before | Now |
|---|---:|---:|---:|---:|---:|---:|---:|
| insert into a new map | 100 | 8.3 | 13.7 | 26.8 | 8.2 | 14.8 | 27.4 |
| the same and look each up, other keys in each call | 100 | 19.5 | 36.2 | 38.5 | 18.0 | 30.9 | 42.0 |
| insert ascending keys | 100 | 18.4 | 27.1 | 9.2 | 17.2 | 27.5 | 10.5 |
| `get`, found | 100 | 5.8 | 12.5 | 7.0 | 6.7 | 12.6 | 6.7 |
| `contains`, not there | 100 | 4.7 | 5.7 | 4.0 | 5.3 | 5.8 | 4.0 |
| remove and insert again | 100 | 22.9 | 27.4 | 37.5 | 25.8 | 25.9 | 35.2 |
| take the smallest, insert a larger one | 100 | 27.0 | 29.0 | 41.8 | 27.9 | 26.8 | 41.8 |
| go through the keys | 100 | 2.2 | 5.5 | 7.9 | 2.4 | 4.6 | 7.6 |
| go through the entries | 100 | 2.4 | 8.8 | 9.8 | 2.5 | 9.4 | 8.9 |
| ten entries from a key on | 100 | 3.0 | 17.3 | 14.0 | 3.2 | 9.0 | 14.5 |
| insert into a new map | 10,000 | 41.4 | 86.3 | 74.8 | 42.0 | 84.7 | 72.5 |
| the same and look each up, other keys in each call | 10,000 | 93.5 | 183.5 | 141.2 | 97.1 | 184.7 | 140.0 |
| insert ascending keys | 10,000 | 36.8 | 61.6 | 9.0 | 34.5 | 67.3 | 9.4 |
| `get`, found | 10,000 | 50.4 | 93.5 | 55.9 | 50.1 | 95.4 | 53.0 |
| `contains`, not there | 10,000 | 9.5 | 10.8 | 9.2 | 10.5 | 10.2 | 9.0 |
| remove and insert again | 10,000 | 118.3 | 123.9 | 130.3 | 115.1 | 115.7 | 127.7 |
| take the smallest, insert a larger one | 10,000 | 117.2 | 135.7 | 93.1 | 119.7 | 140.0 | 91.4 |
| go through the keys | 10,000 | 2.5 | 5.4 | 6.9 | 2.5 | 5.6 | 7.6 |
| go through the entries | 10,000 | 2.6 | 8.0 | 10.0 | 2.6 | 8.6 | 9.8 |
| ten entries from a key on | 10,000 | 6.1 | 25.5 | 21.5 | 6.6 | 18.6 | 21.0 |
| insert into a new map | 1,000,000 | 154.9 | 156.2 | 140.1 | 261.4 | 161.4 | 113.4 |
| the same and look each up, other keys in each call | 1,000,000 | 126.7 | 234.9 | 250.4 | 129.1 | 336.1 | 275.8 |
| insert ascending keys | 1,000,000 | 72.5 | 129.9 | 8.9 | 70.3 | 128.5 | 10.3 |
| `get`, found | 1,000,000 | 386.5 | 474.0 | 194.9 | 399.8 | 503.0 | 199.7 |
| `contains`, not there | 1,000,000 | 18.2 | 19.4 | 12.7 | 18.9 | 19.9 | 14.0 |
| remove and insert again | 1,000,000 | 804.6 | 725.2 | 243.2 | 791.0 | 791.3 | 311.6 |
| take the smallest, insert a larger one | 1,000,000 | 624.7 | 467.5 | 152.7 | 516.9 | 714.4 | 173.1 |
| go through the keys | 1,000,000 | 3.4 | 5.8 | 7.0 | 2.8 | 6.2 | 7.2 |
| go through the entries | 1,000,000 | 4.1 | 8.9 | 10.7 | 2.8 | 9.0 | 10.1 |
| ten entries from a key on | 1,000,000 | 69.1 | 86.2 | 46.4 | 70.0 | 77.6 | 51.3 |

- **Memory** for each key of 1,000,000: 56.0 to 19.3 bytes, 15.4 when the keys come in ascending order (Java 25).
- **Large maps gain most:** a `get` among a million takes 40% of the time before, removing and inserting again and the queue a third. Ascending keys go in 2.6 to 14 times as fast.
- **Slower than before:** maps of 100 keys that change: `insert` with the same keys each time takes twice the time (with other keys in each call, which a processor cannot learn, 6 to 36% more), removing and inserting
  again and the queue 36 to 56% more. Going through all keys takes 15 to 64% more, through all entries -5 to 25%.
  Ten entries from a key on: on Java 21 61% more among 100 keys and 13% more among 10,000, otherwise faster. Removing and inserting again among 10,000 takes 5 to 10% more.
- **Going through stays 3 to 4 times as slow as in `java.util`:** an `Option` and the boxed key for each item.
- **Forms compared** (one process each): 16 and 64 keys in a node, a search without branches (slower for 100 and 1,000,000 keys, faster for 10,000), moving entries by loops only (slower for 10,000 keys).
- A first run beside other programs was half as slow again for every form and is only in the raw file. Values are still objects. Java 8, 11 and 17 were not timed.

Raw output: `ordered-maps.txt` and `ordered-maps-forms.txt` in [results](../benchmarks/results/2026-12-25/).

## Iterator chains on the JVM (2026-12-25)

[`WarmChainsApp`](../benchmarks/current/demo/bench/WarmChainsApp.java): chains of Rust's iterators run by the JVM, not native code, over 2,000 `int` numbers. ns for each number, the median of three processes:

| Work | Java 25 before | After | Times faster | Java 21 before | After |
|---|---:|---:|---:|---:|---:|
| squares, added | 12.20 | 2.69 | 4.5 | 12.98 | 2.71 |
| filter, count | 2.71 | 0.43 | 6.3 | 2.73 | 0.43 |
| filter, map, add | 8.19 | 6.68 | 1.2 | 8.84 | 5.52 |
| zip, multiply, add | 15.71 | 9.76 | 1.6 | 15.68 | 9.86 |
| max | 0.22 | 0.21 | 1.0 | 0.23 | 0.23 |
| chain, skip, map, add | 19.07 | 16.07 | 1.2 | 19.46 | 16.46 |
| flat_map, fold in order | 12.23 | 6.32 | 1.9 | 12.25 | 7.14 |
| map into a new Vec | 7.10 | 5.46 | 1.3 | 7.13 | 5.89 |
| windows(2), differences | 18.22 | 9.87 | 1.8 | 18.87 | 9.91 |
| chunks(16), greatest sum | 5.62 | 4.14 | 1.4 | 10.00 | 9.59 |
| enumerate, map, add | 14.49 | 9.33 | 1.6 | 14.22 | 9.60 |
| filter_map, add | 4.85 | 3.05 | 1.6 | 4.50 | 2.92 |
| for_each | 2.24 | 0.34 | 6.5 | 2.31 | 0.32 |

- **What changed:** `fold`, `count` and `forEach` let the iterator push its items ("inner iteration", as Rust's own `fold` does) instead of asking for an `Option` each time.
- **Long inputs in a young process gain less:** with 10,000 numbers and few calls HotSpot compiles the loop apart from its chain, and `squares` goes only from 9.3 to 9.0 ns, `dot` from 14.3 to 8.8.
- **Still far from a Java loop** (0.07 to 0.7 ns in "Iterator chains" below): most chains take 3 to 16 ns. Every number and every sum is an object, as Java's generic types require. Hot loops belong in native code or in a plain loop.
- **Negative results, tried and not kept** (prototypes, two or three processes each, 10,000 and 1,000,000 numbers): pushing through `chain` (17 to 26% slower) and into a `Vec` (16 to 37% slower); an abstract class instead of `Predicate` for the step (no steady gain); the loop's index in a local (`count` 0.64 instead of 0.43 ns, `filter, map, add` faster, the rest about equal).
- **Slower:** `chunks` in the young process, 4.0 to 4.4 ns over 100 numbers and 4.0 to 4.1 over 10,000; warm it is faster. Java 8, 11 and 17 were not timed.

Raw output: `chains-jvm.txt` and, for the prototypes, `chains-jvm-prototypes.txt` in [results](../benchmarks/results/2026-12-25/).

## What the translation loses (2026-12-25)

[`kernels.rs`](../benchmarks/current/demo/bench/kernels.rs) holds the Rust that RJC makes from 47 number kernels and the same kernels written by hand, in one program with the same flags. No JVM and no boundary take part.
All results are equal. Time of RJC divided by the time of the handwritten form:

| | x86-64-v3, 4,096 elements | x86-64-v3, 100,000 | baseline library, 4,096 |
|---|---:|---:|---:|
| Mean (geometric) | 1.04 | 1.03 | 1.07 |
| Kernels at 1.05 or less | 38 of 47 | 35 | 35 |
| Kernels at 1.10 or less | 41 of 47 | 40 | 39 |

The kernels above 1.10 on x86-64-v3 with 4,096 elements, ns for each element:

| Kernel | RJC | By hand | Ratio | Why |
|---|---:|---:|---:|---|
| `fullStore` | 0.68 | 0.45 | 1.48 | one loop over 16 columns; by hand one loop for each column |
| `moveRows` | 0.63 | 0.49 | 1.27 | the Java source writes the whole record, by hand three fields; 1.03 with 100,000 |
| `compareParticles` | 16.4 | 13.0 | 1.23 | `sortBy` sorts a copy, so that a failed comparison changes nothing, and `Float.compare` treats every NaN alike; without both 1.00. `sortByKey` takes 12.1 |
| `stepSlice` | 0.070 | 0.058 | 1.22 | probably the checks of `i` and `i + 1`; by hand `chunks_exact` has none |
| `oneStore` | 0.039 | 0.033 | 1.18 | 1.00 with 100,000 |
| `fullColumns` | 0.51 | 0.44 | 1.15 | as `fullStore` |

- **Baseline library:** `minMax` 2.2 (Java's rules for NaN and -0) and `dotInt` 1.7 (an `int` counter, see `@SameLength`).
- **The shape of a loop counts for more than the translation:** written by hand as one loop over 16 columns, `fullColumns` takes 3.6 ns, seven times as long as RJC's.
- **The place of columns counts most:** columns that start at the same offset of a memory page make `fullColumns` up to 17 times as slow (8.0 against 0.48 ns). `SharedColumns` moves each by 320 bytes, within the best range (128 to 512).
  Separate arrays of one size, as `SharedArray` or Rust's `Vec` give them, do not.
- **`overflow-checks=on`** makes Rust's own `sum()` and `count()` over a comparison 3 to 9 times as slow, since LLVM does not vectorize a checked addition. The handwritten forms use `wrapping_add`.
- One machine, one run of `rustc`; the fastest loops move by 10% with the place of code and data.

Raw output: `kernels-rust.txt` in [results](../benchmarks/results/2026-12-25/).

## The start of a native JAR (2026-12-25)

The program of the next section with 1,000 orders, from the start of the process to its end, ms, the median:

| | Before | After | Plain Java |
|---|---:|---:|---:|
| Java 25 in Program Files | 213 | 166 | 85 |
| Java 21 in the user folder | 248 | 147 | 117 |
| Java 25 in the user folder (another table) | 295 | 144 | |

- **What it was:** a new copy of a library takes 27 to 48 ms to load when `java.exe` is outside Program Files, 2 ms inside, and 1 ms when the file was loaded before; two libraries, so twice.
  It fits a virus scanner that trusts some programs; not proven. The name of a temporary directory (`SecureRandom`) took 24 ms, the JVM's first downcall handle 27 to 30 ms.
- **What is left:** about 80 ms on Java 25, 30 ms on Java 21. On Java 25 most of it seems to be the foreign-function linker, which Java 21 does not use.
- **A class archive of the JVM** takes another 23 ms off on Java 25 (147 to 124; plain Java 77 to 70). The user makes it: [Starting faster](NATIVE-JAR-DISTRIBUTION.md#starting-faster).
- Times vary by 10 to 20 ms from table to table; compare within one. Windows only: Linux and macOS not measured.

Raw output: `start.txt` in [results](../benchmarks/results/2026-12-25/).

## A whole program (2026-12-25)

[`OrdersApp`](../benchmarks/current/demo/bench/OrdersApp.java): a Java program with settings and a price rule of its own, and a native object ([`Orders`](../benchmarks/current/demo/bench/Orders.java)) that
reads 400,000 orders (6.3 MiB of CSV), adds them for each of 50,000 customers and 200 products and writes a report. Plain Java and [Rust](../benchmarks/current/demo/bench/orders.rs) do the same; all reports are equal.
ns for each order in a warm process, the median of three processes:

| Who reads the file | Java 25 | Java 21 | RJC on the JVM, Java 25 | Native, Java 25 | Native, Java 21 | Rust |
|---|---:|---:|---:|---:|---:|---:|
| the program itself | 273 | 285 | | | | 88 |
| the native object | | | 340 | 95 | 97 | |
| Java, 1,000 lines for each call | | | 349 | 130 | 131 | |
| Java, one call for each line | | | 295 | 131 | 150 | |

From the start of the process to its end, ms, the median:

| Orders | Java 25 | Java 21 | Native, Java 25 | Native, Java 21 | RJC on the JVM, Java 25 | Rust |
|---|---:|---:|---:|---:|---:|---:|
| 1,000 | 78 | 122 | 207 | 232 | 120 | 7 |
| 400,000 | 255 | 312 | 244 | 275 | 377 | 41 |

- **Warm, the native object takes a third of Java's time and 8 to 10% more than Rust.** Even one call for each line is twice as fast as Java.
- **Negative result: as a whole process it gains nothing at 400,000 orders and costs 130 ms at 1,000.** Those go into unpacking, checking and loading the library (S16).
- **Negative result:** RJC on the JVM takes 1.1 to 1.3 times as long as plain Java.
- The plain Java is ordinary code (`readLine`, `HashMap.merge`), not tuned; a hand-tuned one would come closer.

Raw output: `orders.txt` in [results](../benchmarks/results/2026-12-25/).

## Maps and sets of integers on the JVM (2026-12-25)

[`KeyMaps`](../benchmarks/current/demo/bench/KeyMaps.java): `HashMapI32`, `HashMapI64` and `HashSetI32` over `java.util.HashMap` ("Before") and over a table with primitive keys ("Now", D-2026-12-25-04), beside
`java.util`. ns for each key, the median of three processes, equal results.

| Work | Keys | Java 25 | Before | Now | Java 21 | Before | Now |
|---|---:|---:|---:|---:|---:|---:|---:|
| insert into a new map | 100 | 5.9 | 7.1 | 8.2 | 6.4 | 9.8 | 9.2 |
| `get`, int, found | 100 | 1.8 | 3.6 | 1.3 | 2.1 | 4.0 | 1.4 |
| `get`, long, found | 100 | 2.1 | 3.9 | 1.5 | 2.2 | 4.2 | 1.5 |
| `contains`, not there | 100 | 1.5 | 1.7 | 1.3 | 1.7 | 1.7 | 1.3 |
| remove and insert again | 100 | 6.6 | 6.9 | 6.9 | 6.9 | 7.6 | 6.9 |
| go through the keys | 100 | 1.8 | 6.8 | 6.2 | 1.6 | 5.3 | 6.2 |
| go through the entries | 100 | 2.0 | 11.3 | 11.7 | 1.9 | 11.3 | 11.3 |
| insert into a new map | 10,000 | 8.7 | 15.0 | 12.5 | 8.7 | 17.6 | 14.0 |
| `get`, int, found | 10,000 | 2.6 | 4.7 | 1.4 | 2.9 | 5.5 | 1.4 |
| `get`, long, found | 10,000 | 3.1 | 5.4 | 1.6 | 3.4 | 5.9 | 1.6 |
| `contains`, not there | 10,000 | 2.3 | 2.6 | 1.3 | 2.7 | 2.6 | 1.3 |
| remove and insert again | 10,000 | 9.3 | 10.4 | 8.4 | 9.8 | 10.9 | 8.3 |
| go through the keys | 10,000 | 1.4 | 7.2 | 9.4 | 1.3 | 7.4 | 8.4 |
| go through the entries | 10,000 | 1.7 | 13.3 | 12.9 | 1.7 | 14.9 | 12.3 |
| insert into a new map | 1,000,000 | 87.0 | 119.2 | 51.5 | 90.4 | 132.0 | 59.4 |
| `get`, int, found | 1,000,000 | 35.6 | 45.6 | 16.5 | 35.0 | 49.2 | 19.4 |
| `get`, long, found | 1,000,000 | 36.2 | 55.8 | 17.4 | 40.4 | 60.6 | 17.7 |
| `contains`, not there | 1,000,000 | 20.8 | 23.0 | 17.4 | 21.0 | 22.0 | 19.9 |
| remove and insert again | 1,000,000 | 64.5 | 65.6 | 95.1 | 76.2 | 69.8 | 77.8 |
| go through the keys | 1,000,000 | 7.1 | 13.9 | 13.5 | 6.6 | 13.9 | 13.2 |
| go through the entries | 1,000,000 | 7.5 | 16.9 | 17.1 | 7.0 | 16.5 | 17.1 |

- **A `get` that finds its key takes a quarter to 40% of the time before**, a `contains` that finds nothing 50 to 90%; both take less than in `java.util.HashMap`. A large map is built in under half the time.
- **Memory** for each key: 60.1 to 49.5 bytes with 600,000 keys, 58.9 to 30.0 with 1,000,000 (Java 25).
- **Negative results:** on Java 25 a map of 100 keys takes 15% longer to build, and to remove and insert again in a set of 1,000,000 takes 45% longer (12% on Java 21). The keys of 10,000 take 14 to 32% longer to go through, those of 100 18% longer on Java 21.
- Going through keys and entries stays 2 to 8 times as slow as in Java: an `Option`, a boxed key and for entries a tuple each.
- The mixed kernel `hashMap` of `CollectionKernels` (values are new `Long`s) gains only at 1,000,000: 209 to 99 ns. With 100 and 10,000 it is unchanged and 1.3 to 1.4 times Java's.

Raw output: `key-maps.txt` in [results](../benchmarks/results/2026-12-25/).

## One shared `None`: not kept (2026-12-25)

RJC on the JVM. `Option.none()` made a new `None` each time; the trial gave the same one always. ns for each number, the median of three processes in turn, equal results.

| Work | Java 25, new each time | Java 25, shared | Java 21, new each time | Java 21, shared |
|---|---:|---:|---:|---:|
| `count` after a filter, 10,000 | 2.43 | 2.94 | 2.06 | 3.20 |
| `count`, 1,000,000 | 2.65 | 3.03 | 2.22 | 2.61 |
| `evens`, 10,000 | 8.12 | 9.46 | 6.82 | 7.69 |
| `chained`, 100 | 17.1 | 16.7 | 16.4 | 19.4 |
| `format`, 1,000 characters | 12.6 | 12.1 | 15.3 | 14.5 |

- **Negative result:** iterators that end in a plain loop got slower, most others stayed the same, formatting gained 3 to 5% (11% for a short text on Java 21). Probably HotSpot removes a `Some` that meets
  a new `None` and not one that meets a constant; the compiled code was not read. A shared `None` allocates less and is still slower.
- **Kept instead (D-2026-12-25-03):** formatting itself no longer makes them. `None` was 79% of what `format` allocated.

| `format`, ns for each character | Java 25 before | after | Java 21 before | after |
|---|---:|---:|---:|---:|
| 30 characters | 9.26 | 8.13 | 24.2 | 15.1 |
| 1,000 characters | 12.7 | 11.5 | 15.3 | 13.3 |
| 100,000 characters | 12.8 | 11.9 | 15.5 | 14.4 |

Raw output: `shared-none.txt` in [results](../benchmarks/results/2026-12-25/).

## Small blocks (2026-12-25)

The kernels of collections, text, cells and files as native JARs on Java 25, with the heap of Windows and with RJC's lists of freed blocks (`small_blocks.rs`, D-2026-12-25-02). ns for each unit, the
median of three processes in turn, equal results.

| Work | Windows' heap | Small blocks | |
|---|---:|---:|---:|
| `LinkedList`, 1,000,000 numbers | 26.6 | 4.6 | 5.8x |
| `Vec` of 100 numbers, made and dropped | 2.91 | 1.26 | 2.3x |
| `VecDeque`, 100 numbers | 3.41 | 2.04 | 1.7x |
| build a text of 30 characters | 5.95 | 2.51 | 2.4x |
| upper case, 30 characters | 4.89 | 2.71 | 1.8x |
| format numbers, 1,000 characters | 6.49 | 4.30 | 1.5x |
| read a line, `lines()` | 60.2 | 34.4 | 1.75x |

- **All others are unchanged** (within what differs between processes): long texts and vectors, maps, cells, locks, atomics.
- `lines()` against Java's `BufferedReader`, three processes: Java 25 26 to 28 ns, native 69 to 71 before and 34 to 37 now; Java 21 22 to 24, native 49 to 54 before and 27 to 28 now. **Still slower than Java**, by 1.2 to 1.3 times.
- `BinaryHeap` with 10,000 numbers takes 19 or 23 ns from process to process, in both forms; six more processes of each showed no difference.
- Four threads at once: `LinkedList` 28.3 to 7.4 ns for each number of one thread; one thread 27.3 to 6.7.
- **Negative result:** the same allocator inside the library was up to 3 ns faster for each block, but LLVM no longer removed a `Box` nobody needs, and the allocation lost the name that guarantees look for.
- Not measured: Linux and macOS, which keep the system allocator.

Raw output: `small-blocks.txt` in [results](../benchmarks/results/2026-12-25/).

## Files and sockets (2026-12-25)

[`IoKernels`](../benchmarks/current/demo/bench/IoKernels.java): a file of 50,000 lines (976 KiB) in the cache of the system, and a TCP connection with both ends in one thread. ns for
each unit, the median of three processes, equal results. Java's own: `BufferedOutputStream`, `BufferedReader`, `Files.readAllBytes`, `FileInputStream`, `Socket`.
"Before" and "Now": RJC on the JVM, before and after D-2026-12-25-01.

| One unit | Java 25 | Before | Now | Native | Java 21 | RJC on the JVM, Java 21 | Native, Java 21 | Rust |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| write a line, buffered | 18.5 | 39.3 | 36.1 | 16.6 | 22.2 | 36 | 17.3 | 98.2 |
| read a line, `lines()` | 30 | 43.5 | 34.7 | 57.4 | 23.5 | 27.1 | 49.8 | 44.5 |
| read a line into one text | 28.7 | 30.5 | 23.2 | 25.6 | 23.3 | 18.4 | 18 | 18.3 |
| read a whole file, per KiB | 280 | 302 | 290 | 196 | 119 | 135 | 71.1 | 66 |
| read 64 bytes from the system | 1,600 | 1,570 | 1,590 | 1,530 | 1,290 | 1,280 | 1,200 | 1,180 |
| open, ask for the length, close | 129,000 | 145,000 | 138,000 | 145,000 | 21,200 | 37,000 | 22,100 | 24,700 |
| copy a file, per KiB | 1,290 | 1,440 | 1,400 | 1,250 | 1,020 | 1,020 | 985 | 4,880 |
| 64 bytes there and back, TCP | 15,100 | 14,800 | 14,400 | 14,100 | 15,500 | 14,900 | 14,000 | 14,000 |
| 32 KiB there and back, TCP | 22,600 | 23,300 | 23,500 | 21,100 | 22,900 | 23,500 | 20,400 | 20,400 |

- **Compare within one process kind only.** On this machine each process of Java 25 pays about 130 us to open a file and each of Java 21 or Rust about 23, with the same native code. Rust's own
  program writes 5 times as slowly as the same Rust code does inside Java. Probably the virus protection, which treats programs differently; not proven, and it stayed on.
- **Native code is as fast as Rust** beside Java 21, but for the writes above, which cannot be compared.
- **The system call decides:** small reads, copies and opening cost about the same in every form. Native code reads a whole file 1.4 to 1.7 times as fast as Java, and sends 32 KiB about 1.1 times as fast.
- **Negative result:** `lines()` in native code takes about twice as long as `BufferedReader`: each line is a new String of Rust's, whose memory comes from the heap of Windows. `readLine` into one text
  takes less than half the time of that and is as fast as Java or faster.
- **Negative result:** writing lines on the JVM takes 1.6 to 2 times as long as Java's stream with ready arrays: each text is made into UTF-8 at each call.
- Opening a file and asking for its length takes 1.7 times as long as in Java 21 on the JVM: Java has no metadata of an open file, so the path is asked again.
- Not measured: a disk without the cache, Linux and macOS, several connections at once.

Raw output: `files-sockets.txt` in [results](../benchmarks/results/2026-12-25/).

## Cells, counted pointers, locks, atomics (2026-12-24)

[`ShareKernels`](../benchmarks/current/demo/bench/ShareKernels.java): 10,000 steps on one value that one thread uses. ns for each step, the median of three
processes, equal results. Java's own: an object's field for the cells, a count by hand for `Rc`, `AtomicLong`, `ReentrantLock`, `ReentrantReadWriteLock`.
"Before" and "Now": RJC on the JVM, before and after D-2026-12-24-06.

| One step | Java 25 | Before | Now | Native | Java 21 | Native, Java 21 | Rust |
|---|---:|---:|---:|---:|---:|---:|---:|
| `Cell` get and set | 0.65 | 1.14 | 1.11 | 0.11 | 0.65 | 0.11 | 0.16 |
| `RefCell` borrowMut, write, drop | 0.65 | 5.75 | 1.22 | 0.11 | 0.65 | 0.11 | 0.11 |
| `Rc` clone, use, drop | 0.65 | 7.98 | 2.85 | 0.72 | 0.65 | 0.72 | 0.11 |
| `Arc` clone, read, drop | 3.2 | 11.4 | 3.32 | 2.92 | 3.26 | 2.84 | 2.96 |
| `Mutex` lock, write, drop | 3.37 | 12.7 | 3.91 | 3.42 | 3.37 | 3.44 | 3.43 |
| `RwLock` read, drop | 5.63 | 10.9 | 4.96 | 3.77 | 4.33 | 3.78 | 3.78 |
| atomic load | 0.44 | 0.44 | 0.45 | 0.11 | 0.44 | 0.11 | 0.11 |
| atomic store | 0.03 | 0.03 | 0.03 | 0.01 | 0.03 | 0.01 | 0.01 |
| fetch_add | 1.62 | 1.62 | 1.64 | 1.64 | 1.62 | 1.65 | 1.58 |
| fetch_xor | 2.02 | 2.08 | 2.08 | 1.99 | 2.08 | 1.99 | 1.99 |
| compare_exchange | 1.84 | 1.41 | 1.45 | 1.87 | 1.86 | 1.87 | 1.86 |
| fetch_update | 2.65 | 2.62 | 2.64 | 2.37 | 2.46 | 2.38 | 2.4 |

[`ShareThreads`](../benchmarks/current/demo/bench/ShareThreads.java): one value that 1 or 4 threads use at once, on the JVM only, as native code shares no such value with other threads.
Wall ns for each step of one thread.

| One step | Threads | Java 25 | Before | Now | Java 21 | Before | Now |
|---|---:|---:|---:|---:|---:|---:|---:|
| `Arc` clone, read, drop | 1 | 3.05 | 10.8 | 3.37 | 3.39 | 9.39 | 3.39 |
| `Mutex` lock, write, drop | 1 | 3.55 | 8.42 | 6.54 | 3.44 | 9.16 | 7.39 |
| `Arc` clone, read, drop | 4 | 45.8 | 421 | 55.5 | 40.2 | 222 | 54.4 |
| `Mutex` lock, write, drop | 4 | 22.3 | 85.4 | 55.1 | 22.4 | 75.7 | 56.3 |

- **Native code is as fast as Rust,** and up to 6 times as fast as Java where no atomic step is needed. `Rc` is the exception: 0.72 against 0.11. The cause is rustc's
  `codegen-units`: Rust with the default 16 takes 0.73 too, and RJC with `RJC_CODEGEN_UNITS=1` 0.11. The default stays (D-2026-12-21-01).
- **On the JVM** guards and handles cost 2 to 5 times as much before; now locks and `Arc` take 0.9 to 1.2 times Java's time for one thread, and a shared `Arc` 1.2 to 1.4 times for four.
- **Negative result:** a cell takes 1.7 to 1.9 times as long as a field, a shared `Mutex` 1.8 to 2.5 times as long as `ReentrantLock`: the value is a boxed
  `Long`, made anew at each write. Java with a boxed value takes as long (5.1 ns against 5.4 for the `Mutex` and 3.1 for a plain `long`).
- **Negative result:** an `Arc` that never leaves its method took 0.41 ns while its lock was one the JIT could remove, and takes 3.3 with atomic counts. A shared one is what an `Arc` is for.
- `Rc` on the JVM varies with the choices of the JIT: 1.1 to 2.9 ns from process to process.
- Not measured: Java 8, 11 and 17; `RwLock` with several threads; more than four threads.

Raw output: `sharing.txt` in [results](../benchmarks/results/2026-12-24/).

## Text on the JVM, before and after (2026-12-24)

The work of `TextKernels` (see "Text" below) on the JVM, where RJC's `Str`, `RustString` and `Fmt` are Java code: Java's own classes, RJC before
D-2026-12-24-05 and after it. ns for each letter, the median of three rounds, one thread, equal results.

| Work | Letters | Java 25 | Before | Now | Java 21 | Before | Now |
|---|---:|---:|---:|---:|---:|---:|---:|
| length only | 30 | 0 | 0.947 | 0.476 | 0 | 0.944 | 0.458 |
| length only | 1,000 | 0.003 | 0.871 | 0.262 | 0.003 | 0.892 | 0.315 |
| length only | 100,000 | 0 | 0.856 | 0.26 | 0 | 0.829 | 0.303 |
| count the letters | 30 | 0.03 | 3.51 | 0.481 | 0.034 | 3.47 | 0.461 |
| count the letters | 1,000 | 0.003 | 1.75 | 0.264 | 0.003 | 1.74 | 0.32 |
| count the letters | 100,000 | 0 | 1.79 | 0.254 | 0 | 1.75 | 0.299 |
| find a missing piece | 30 | 0.193 | 0.892 | 0.782 | 0.171 | 0.905 | 0.746 |
| find a missing piece | 1,000 | 0.075 | 0.476 | 0.303 | 0.075 | 0.463 | 0.387 |
| find a missing piece | 100,000 | 0.072 | 0.456 | 0.289 | 0.072 | 0.445 | 0.38 |
| count the words | 30 | 1.34 | 5.29 | 3.94 | 1.38 | 5.53 | 3.93 |
| count the words | 1,000 | 1.11 | 5.82 | 2.82 | 1.21 | 5.2 | 2.95 |
| count the words | 100,000 | 1.93 | 6.77 | 3.76 | 1.96 | 6.26 | 3.91 |
| split at commas, parse, add | 30 | 2.38 | 24.8 | 5.58 | 2.46 | 26.3 | 5.44 |
| split at commas, parse, add | 1,000 | 2.01 | 23.4 | 5 | 2.06 | 25.4 | 5.02 |
| split at commas, parse, add | 100,000 | 1.95 | 25.8 | 4.97 | 2.07 | 24.6 | 4.99 |
| to upper case | 30 | 0.718 | 5.66 | 1.66 | 0.838 | 5.89 | 1.6 |
| to upper case | 1,000 | 0.549 | 5.34 | 0.534 | 0.693 | 5.22 | 0.529 |
| to upper case | 100,000 | 0.661 | 6.08 | 0.584 | 0.697 | 6.04 | 0.602 |
| replace a word | 30 | 0.885 | 5.03 | 3.23 | 0.815 | 4.73 | 3.63 |
| replace a word | 1,000 | 0.642 | 2.88 | 1.88 | 0.488 | 2.85 | 2.33 |
| replace a word | 100,000 | 0.609 | 2.99 | 1.71 | 0.456 | 2.9 | 1.99 |
| build from small pieces | 30 | 0.809 | 1.97 | 1.29 | 1.16 | 2.14 | 1.3 |
| build from small pieces | 1,000 | 0.408 | 1.2 | 0.498 | 0.574 | 1.46 | 0.514 |
| build from small pieces | 100,000 | 0.527 | 1.3 | 0.631 | 0.679 | 1.54 | 0.631 |
| format lines | 30 | 6.91 | 13 | 9.83 | 12.1 | 21.2 | 12.1 |
| format lines | 1,000 | 9.42 | 32.3 | 12.8 | 16.4 | 39 | 16.1 |
| format lines | 100,000 | 10.5 | 32.3 | 13.6 | 17.6 | 35.5 | 16.9 |

- **Faster in every row:** upper case 3 to 10 times, splitting and parsing about 5 times, counting letters 5 to 7 times, `format` 1.3 to 2.5 times.
- **As fast as Java or nearly:** upper case and building from 1,000 letters on, `format` (0.9 to 1.4 times Java's time).
- **Negative result:** splitting and parsing takes 2.2 to 2.6 times as long as the Java loop, words 1.9 to 3 times, replacing 2.8 to 4.8 times, finding 4 to 5
  times. An Option, a boxed number and the check for surrogates are left.
- **Negative result, corrected:** the first form encoded each small piece as long texts are encoded; building took 4.2 instead of 1.2 ns. Small pieces go straight into the buffer now.
- Not measured: Java 8, 11 and 17, and texts with other letters than ASCII. The machine was busier for the table of "Text" below: compare times within one table only.

Raw output: `text-jvm.txt` in [results](../benchmarks/results/2026-12-24/).

## Text, search and building (2026-12-25)

[`TextKernels`](../benchmarks/current/demo/bench/TextKernels.java) as in "Text" below, before and after D-2026-12-25-17. ns for each letter, the
median of three processes, Java 25, one thread. The forms ran in turn and gave equal results.

| Work | Letters | Java | Native before | Native now |
|---|---:|---:|---:|---:|
| find a missing piece | 30 | 0.171 | 2.38 | 2.38 |
| find a missing piece | 1,000 | 0.075 | 0.317 | 0.169 |
| find a missing piece | 100,000 | 0.071 | 0.369 | 0.183 |
| build from small pieces | 30 | 0.809 | 2.44 | 2.16 |
| build from small pieces | 1,000 | 0.404 | 0.832 | 0.404 |
| build from small pieces | 100,000 | 0.547 | 0.755 | 0.349 |
| to upper case | 30 | 0.718 | 2.68 | 2.51 |
| to upper case | 1,000 | 0.547 | 0.409 | 0.338 |
| to upper case | 100,000 | 0.777 | 0.330 | 0.322 |
| replace a word | 30 | 0.884 | 5.03 | 4.59 |
| replace a word | 1,000 | 0.527 | 1.08 | 0.915 |
| replace a word | 100,000 | 0.470 | 0.875 | 0.835 |

- **Negative results:** a short text stays 3 to 14 times as slow as in Java; a single find stays slower at every size, as the text has to be handed over first (0.13 to 0.15 ns for each letter).
- **Negative result:** the check of room for a `Vec` too: 100 numbers 1.30 to 1.46 ns. Not kept.
- **Negative result:** `lines()` with the size of the line before: lines of about 10 letters 23 to 20 ns, of about 40 letters 25 to 28, of about 200 letters 36 to 52. Not kept. One text for all lines takes 16, 17 and 28 (a program in Rust, `lines.exe` in the raw output).
- Not measured: Java 21 and older, and texts with other letters than ASCII.

Raw output: `text-search-build.txt` in [results](../benchmarks/results/2026-12-25/).

## Text (2026-12-24)

[`TextKernels`](../benchmarks/current/demo/bench/TextKernels.java): one call takes a Java `String` of plain letters, or makes one, or both. ns for each
letter, the median of three processes, one thread. Java's own `String`, `StringBuilder`, `StringTokenizer` and `String.format` do the same work;
"RJC on the JVM" is the source of "Native" compiled by javac; "Rust" is [the work by hand](../benchmarks/current/demo/bench/text.rs), whose text
is there already. All forms gave equal results.

| Work | Letters | Java 25 | RJC on the JVM | Native | Java 21 | Native, Java 21 | Rust |
|---|---:|---:|---:|---:|---:|---:|---:|
| only handed over | 30 | 0 | 1.71 | 2.08 | 0 | 3.04 | 0.081 |
| only handed over | 1,000 | 0.004 | 1.55 | 0.241 | 0.004 | 0.264 | 0.003 |
| only handed over | 100,000 | 0 | 1.43 | 0.219 | 0 | 0.211 | 0 |
| count the letters | 30 | 0.042 | 4.69 | 2.66 | 0.057 | 3.96 | 0.428 |
| count the letters | 1,000 | 0.004 | 2.94 | 0.318 | 0.005 | 0.312 | 0.047 |
| count the letters | 100,000 | 0 | 2.96 | 0.26 | 0 | 0.263 | 0.04 |
| find a missing piece | 30 | 0.281 | 1.66 | 5.46 | 0.302 | 7.21 | 1.5 |
| find a missing piece | 1,000 | 0.107 | 0.758 | 0.63 | 0.117 | 0.639 | 0.344 |
| find a missing piece | 100,000 | 0.108 | 0.816 | 0.554 | 0.109 | 0.552 | 0.292 |
| count the words | 30 | 2.5 | 9.19 | 4.46 | 2.72 | 5.14 | 2.22 |
| count the words | 1,000 | 2.04 | 10.2 | 2.25 | 2.41 | 2.15 | 1.83 |
| count the words | 100,000 | 2.75 | 11.2 | 2.82 | 3.16 | 2.81 | 2.53 |
| split at commas, parse, add | 30 | 3.29 | 41.9 | 5.04 | 3.79 | 5.78 | 1.83 |
| split at commas, parse, add | 1,000 | 2.9 | 37.6 | 2.48 | 3.24 | 2.47 | 1.8 |
| split at commas, parse, add | 100,000 | 2.85 | 44.2 | 2.53 | 3.34 | 2.54 | 1.92 |
| to upper case | 30 | 1.31 | 10.3 | 9.28 | 1.51 | 11.4 | 2.08 |
| to upper case | 1,000 | 0.884 | 9.37 | 0.709 | 1.14 | 0.787 | 0.111 |
| to upper case | 100,000 | 1.22 | 10.5 | 0.479 | 1.57 | 0.533 | 0.189 |
| replace a word | 30 | 1.23 | 9.2 | 16.6 | 1.39 | 20.6 | 6.13 |
| replace a word | 1,000 | 0.941 | 5.7 | 1.92 | 1.11 | 2.04 | 0.996 |
| replace a word | 100,000 | 0.763 | 6.03 | 1.59 | 1.01 | 1.56 | 0.998 |
| build from small pieces | 30 | 1.41 | 2.5 | 10.9 | 1.74 | 11.8 | 6.46 |
| build from small pieces | 1,000 | 0.689 | 1.92 | 1.79 | 1 | 1.98 | 0.796 |
| build from small pieces | 100,000 | 0.798 | 2 | 1.27 | 1.03 | 1.32 | 0.345 |
| format lines | 30 | 11.5 | 44.4 | 8.81 | 35.4 | 8.67 | 7.89 |
| format lines | 1,000 | 16.7 | 67 | 11.7 | 37.8 | 11.8 | 11.6 |
| format lines | 100,000 | 17.9 | 65.7 | 12.4 | 31.4 | 12.1 | 11.7 |

- **Faster than Java from 1,000 letters on:** upper case (1.2 to 2.9 times), `format` (1.4 to 3.2 times), and slightly the numbers. Lines are
  formatted faster at every size, as no text crosses.
- **Negative results:** a text has to be encoded and copied for native code. Up to about 30 letters every call that takes or gives a text is
  slower than Java; finding and replacing stay 1.5 to 6 times as slow at every size, building 1.3 to 2.6 times from 1,000 on. Java's own code
  for these works on vectors and needs no copy.
- **Negative result:** on the JVM RJC's text functions are far slower than Java's, most of all splitting and parsing (38 to 44 ns, 13 to 15 times).
- **Found and fixed (D-2026-12-24-04):** handing a text over took 1.5 to 2.0 ns for each letter from 1,000 on, more than most of the work. It takes 0.21 to 0.26 now.
- Not measured: texts with other letters than ASCII, Java 8 (the new check took about as long as the old one there).

Raw output: `text-java25-java21.txt` in [results](../benchmarks/results/2026-12-24/).

## Lending long arrays (2026-12-24)

[`LendKernelsApp`](../benchmarks/current/demo/bench/LendKernelsApp.java): a native method over an `int[]`, called again and again while two
threads make garbage (`-Xmn32m`, about 500 collections a second). *Cheap* squares and adds, *heavy* takes 7 to 10 ns for each number. "Before" is
the fixed limit of 4,096 elements, "Now" lends by expected time (D-2026-12-24-02). The wait is "Reaching safepoint" of the JVM's log: how
long a collection waits before it can start. One process each of 2 seconds, Java 25, µs.

| Method | Elements | Call: before | Now | Wait, p99: before | Now |
|---|---:|---:|---:|---:|---:|
| Cheap | 16,384 | 1.9 | 1.0 | 66 | 83 |
| | 65,536 | 8.4 | 3.6 | 235 | 176 |
| | 262,144 | 57.4 | 14.4 | 130 | 82 |
| | 1,048,576 | 649 | 59.6 | 166 | 100 |
| | 4,194,304 | 14,443 | 1,116 | 2,525 | 640 |
| Heavy | 65,536 | 450 | 450 | 34 | 52 |
| | 1,048,576 | 7,837 | 7,809 | 154 | 163 |
| | 4,194,304 | 42,888 | 42,499 | 586 | 846 |

- **Lending every array would be wrong:** a heavy call of 4,194,304 numbers then made collections wait 30 ms (p99).
- **The copy holds up a collection too:** for the cheap method the wait is no longer when lent, and shorter from 65,536 on.
- The waits vary much between runs (the heavy rows run the same code before and now); only large differences mean anything.
- The chains of the next section by default now, at 10,000: squares 0.058 ns (0.110 before), `max` 0.034 (0.086), zip 0.080 (0.190).
- Not measured: other collectors than G1 here (Java 8 below uses its parallel one).

**Java 21 and 8 (JNI).** There a lent array keeps the collection itself from starting, and threads that allocate stand still. The stall is what
those threads saw, the collection included (allocations over 50 µs). One process each of 1.5 seconds, µs:

| Java | Method | Elements | Call: before | Now | Stall, p99: before | Now |
|---|---|---:|---:|---:|---:|---:|
| 21 | Cheap | 65,536 | 9.2 | 3.9 | 1,952 | 1,454 |
| | | 1,048,576 | 1,793 | 168 | 1,964 | 2,105 |
| | | 4,194,304 | 6,170 | 1,388 | 11,559 | 2,071 |
| | Heavy | 1,048,576 | 10,420 | 9,979 | 1,808 | 2,845 |
| | | 4,194,304 | 41,353 | 43,993 | 2,698 | 2,278 |
| 8 | Cheap | 65,536 | 9.9 | 3.9 | 4,990 | 3,123 |
| | | 1,048,576 | 2,440 | 114 | 2,666 | 2,232 |
| | | 4,194,304 | 7,044 | 1,455 | 4,688 | 3,543 |
| | Heavy | 1,048,576 | 10,329 | 10,026 | 10,044 | 3,191 |
| | | 4,194,304 | 37,547 | 38,408 | 2,937 | 3,365 |

- Lending every array would be wrong here too: heavy calls of 4,194,304 then gave stalls of 31 ms (21) and 39 ms (8), p99.
- Longest stalls of 10 to 40 ms came up with both rules; one process each does not say which has more. No allocation ran out of memory.

Raw output: `lending-java25.txt` and `lending-jni.txt` in [results](../benchmarks/results/2026-12-24/).

## Iterator chains (2026-12-24)

[`IteratorKernels`](../benchmarks/current/demo/bench/IteratorKernels.java): each work as a chain of Rust's iterators and as a loop, over
`int` slices. ns for each number, the median of three processes, one thread, Java 25, rustc 1.94.1. "Java loop" and "Stream" work on `int[]`.
"RJC on the JVM" is the source of "Native chain", compiled by javac. "Lent" is the native chain with
`-Drjc.native.borrowLimitElements=2000000`: past 4,096 elements the default then copied the array for the call (since D-2026-12-24-02 only where the call is long). "Rust" is
[the chains by hand](../benchmarks/current/demo/bench/iterators.rs) for the same processor level. All forms gave equal results.

| Work | Count | Java loop | Stream | RJC on the JVM | Native loop | Native chain | Lent | Rust |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| squares, added | 100 | 0.129 | 0.227 | 7.07 | 0.134 | 0.137 | 0.137 | 0.066 |
| squares, added | 10,000 | 0.065 | 5.46 | 12.2 | 0.11 | 0.11 | 0.054 | 0.051 |
| filter, count | 100 | 0.367 | 0.462 | 2.71 | 0.164 | 0.161 | 0.264 | 0.092 |
| filter, count | 10,000 | 0.408 | 0.451 | 2.62 | 0.128 | 0.128 | 0.071 | 0.106 |
| filter, map, add | 100 | 0.247 | 1.18 | 5.67 | 0.274 | 0.268 | 0.343 | 0.149 |
| filter, map, add | 10,000 | 0.493 | 10.9 | 8.58 | 0.173 | 0.177 | 0.12 | 0.157 |
| zip, multiply, add | 100 | 0.127 | 2.85 | 14.5 | 0.199 | 0.207 | 0.196 | 0.081 |
| zip, multiply, add | 10,000 | 0.073 | 5.73 | 15.1 | 0.19 | 0.19 | 0.078 | 0.072 |
| max | 100 | 0.327 | 1.61 | 0.278 | 0.12 | 0.128 | 0.149 | 0.037 |
| max | 10,000 | 0.415 | 2.17 | 0.204 | 0.082 | 0.086 | 0.031 | 0.027 |
| position of a missing number | 100 | 0.149 | 2.5 | 0.174 | 0.493 | 0.404 | 0.409 | 0.27 |
| position of a missing number | 10,000 | 0.123 | 3.22 | 0.129 | 0.38 | 0.263 | 0.217 | 0.297 |
| chain, skip, map, add | 100 | 0.163 | 8.96 | 18.2 | 0.241 | 0.236 | 0.312 | 0.184 |
| chain, skip, map, add | 10,000 | 0.112 | 12.8 | 19.4 | 0.138 | 0.141 | 0.083 | 0.084 |
| flat_map, fold in order | 100 | 0.533 | 11.6 | 9.83 | 0.527 | 0.602 | 0.607 | 0.522 |
| flat_map, fold in order | 10,000 | 0.659 | 8.17 | 15.7 | 0.562 | 0.629 | 0.64 | 0.558 |
| map into a new Vec | 100 | 0.231 | 7.34 | 7.26 | 0.477 | 0.415 | 0.422 | 0.303 |
| map into a new Vec | 10,000 | 0.217 | 4.05 | 6.91 | 0.15 | 0.126 | 0.075 | 0.075 |
| windows(2), differences | 100 | 0.377 | 2.83 | 16 | 0.181 | 0.237 | 0.228 | 0.095 |
| windows(2), differences | 10,000 | 0.323 | 3.25 | 18.3 | 0.126 | 0.141 | 0.084 | 0.081 |
| chunks(16), greatest sum | 100 | 0.315 | 5.27 | 4.11 | 0.516 | 0.164 | 0.167 | 0.154 |
| chunks(16), greatest sum | 10,000 | 0.283 | 4.57 | 3.87 | 0.463 | 0.118 | 0.061 | 0.058 |

- A lent chain takes at most 1.17 times as long as handwritten Rust at 10,000 and at 1,000,000. At 100 the call itself (about 6 ns) is most
  of the difference.
- **The copy costs as much as the work:** at 10,000 about 0.05 ns for each number, which doubles the time of the short kernels. A
  `SharedArray` has no copy; the limit is there because a lent array holds up the garbage collector.
- **Negative results:** Java's own loops are vector code for squares, zip, chain and the search, and beat the copying native chain there at
  10,000 (1.3 to 2.6 times as fast). They are about as fast as the lent one, and faster in the search.
- **Negative result:** on the JVM a chain takes 2 to 19 ns for each number, 6 to 200 times a Java loop, and is mostly slower than a
  stream. Only `max` and `position`, which the slice iterators write out as loops, are fast.
- **Found and fixed (D-2026-12-24-01):** before, `max` took 0.45 ns and `filter` with `count` 0.34 ns at 10,000 (one process, with the copy);
  now 0.086 and 0.128.
- Not measured: Java 21 and older, chains over other element types, the effect of a longer lending limit on garbage collection.

Raw output: `iterators-java25.txt` in [results](../benchmarks/results/2026-12-24/), with the numbers at 1,000,000.

## Groups by key (2026-12-22)

[`GroupKernelsApp`](../benchmarks/current/demo/bench/GroupKernelsApp.java) with the kernels of the
[`MoteGroups`](../examples/native-jar/demo/nativejar/records/MoteGroups.java) example: motes of 4 kinds in a `SharedStore` of
columns, the kinds at random or in runs of 1,024. In the light work each kind moves differently in a few operations; in the heavy
work kind k takes 2 + 3k such steps. The forms:
- **mixed:** every mote in row order, with a branch on its kind.
- **grouped:** `Groups.byKey` over `Selection.all`, then one native call that loops group by group with the kind fixed. Either the
  grouping is made each frame (the native method that writes the keys included) or the groups are kept from frame to frame.

µs per frame, the best of 500 after 500 to warm up, the forms in turns. All forms ended with the same positions, bit for bit.
Windows x86-64, Temurin 25.0.3, foreign-function boundary, x86-64-v3 library, rustc 1.94.1, hand-written loop (not JMH).
[Raw output](../benchmarks/results/2026-12-22/groups-java.txt).

| Work | Motes | Kinds | Mixed | Grouped each frame (grouping) | Groups kept |
|---|---:|---|---:|---:|---:|
| light | 10,000 | random | 5.2-5.7 | 121-129 (38-40) | 18-23 |
| | | runs | 3.7-4.2 | 104-115 (28-31) | 16-17 |
| | 100,000 | random | 44-46 | 496-583 (229-245) | 162-241 |
| | | runs | 42-46 | 394-441 (161-189) | 147-158 |
| | 1,000,000 | random | 837 | 6,682 (3,086) | 3,421 |
| | | runs | 836 | 4,674 (2,466) | 1,931 |
| heavy | 10,000 | random | 202 | 374 (42) | 238 |
| | | runs | 190 | 361 (40) | 227 |
| | 100,000 | random | 2,020 | 2,941 (243) | 2,450 |
| | | runs | 2,034 | 2,905 (232) | 2,560 |
| | 1,000,000 | random | 19,880 | 26,749 (2,643) | 23,724 |

- **Negative result: grouping is slower in every case.** Mixed is 2.3 to 5.5 times as fast as kept groups with light work, and 1.2 to
  1.3 times with heavy work. The optimization report shows why: LLVM turns the branches of the mixed loop into selects and vectorizes it
  (width 4), while the grouped loop reads each row through an index (with a bounds check, "early exit") and is not vectorized.
  Random kinds cost mixed hardly more than runs, so there were few branch misses to save.
- **The grouping itself** costs 1.6 to 4 ns a row (the key-writing native method, a counting sort on the JVM and two new shared
  arrays); not split further.
- Not measured: work whose cost per group is high once and low per row (a model or material bound once per group), which is what
  grouping is for in a renderer. 1,000,000 motes needed `-Drjc.native.memoryBudgetBytes` above 64 MiB for three stores.

## Profile-guided build (2026-12-22)

[`pgo_sparks.py`](../benchmarks/current/pgo_sparks.py) packages the spark demo three ways: as usual, as a training JAR
(`-PrjcProfileGenerate`), and with the merged profile (`-PrjcProfileUse`). The training was the demo's check and `bench store 1`
at 10,000 and 100,000 sparks. Then the usual and the guided JAR ran `SparksApp bench store` in turns, one process each, 8 rounds,
opposite order every other round. µs for one whole step (move, find, remove, add); the best and the median of 8 processes (of an
even count, the upper middle value, as the script computes it). Both
JARs gave the same check output. Windows x86-64, Temurin 25.0.3, foreign-function boundary, the x86-64-v3 library, rustc 1.94.1.
[Raw output](../benchmarks/results/2026-12-22/pgo-sparks-java.txt).

| Sparks | Threads | Usual: best / median | Guided: best / median | Guided faster in | Median of the paired ratios |
|---:|---:|---:|---:|---:|---:|
| 10,000 | 1 | 8.0 / 8.4 | 7.3 / 7.7 | 8 of 8 | 0.91 |
| 100,000 | 1 | 82.4 / 85.4 | 76.0 / 81.6 | 7 of 8 | 0.96 |
| 1,000,000 | 1 | 1,416 / 1,733 | 1,371 / 1,548 | 7 of 8 | 0.90 |
| 100,000 | 8 | 109.3 / 110.7 | 94.9 / 103.0 | 8 of 8 | 0.93 |
| 1,000,000 | 8 | 1,256 / 1,427 | 1,160 / 1,232 | 7 of 8 | 0.89 |

- **Faster, kept:** 4 to 11 percent at the median, in 37 of 40 pairs. The first pair of each size (0.43 to 0.75) came right after
  the builds and is an outlier; without it the ratios are 0.80 to 1.03. An earlier run with libraries built by hand from the same
  source gave 5 to 9 percent; its output was not saved (the raw file has only its heading).
- Not shown: which loop gained. The demo's search for burnt-out sparks is the most branchy part; that is a guess.
- The baseline library (no x86-64-v3) was built with a profile of the v3 library and was not measured here; rustc reported no
  mismatch.

## Selections (2026-12-22)

[`SelectionKernelsApp`](../benchmarks/current/demo/bench/SelectionKernelsApp.java) with the kernels of the
[`SparkSelections`](../examples/native-jar/demo/nativejar/sparks/SparkSelections.java) example: sparks at random places in a
`SharedStore` of columns. A window holding 1 to 100 percent of them is drawn once or 4 times. The forms:
- **scan:** tests every spark in each pass.
- **rows** and **bits:** find the sparks once natively, make a `Selection` (which checks them on the JVM), and draw only those.
- **range:** `Selection.all`, at 100 percent.

µs per frame, building included, the best of 500 frames after 500 to warm up, two processes as a range. Every form gave the same
sum each frame. Windows x86-64, Temurin 25.0.3, foreign-function boundary, rustc 1.94.1, hand-written loop (not JMH).
[Raw output](../benchmarks/results/2026-12-22/selection-java.txt).

| Sparks | Passes | Selected | Scan | Rows (check) | Bits | Range |
|---:|---:|---:|---:|---:|---:|---:|
| 10,000 | 1 | 1% | 8.5-9.3 | 9.2-10.3 (0.6) | 10.2-11.4 | |
| | | 10% | 8.6-11.8 | 10.3-13.4 (1.3) | 10.8-15.8 | |
| | | 50% | 13.0-18.8 | 22.4-31.6 (2.9-3.2) | 22.3-31.9 | |
| | | 100% | 20.8-31.5 | 33.6-50.2 (4.5-4.9) | 30.0-45.0 | 19.0-28.8 |
| | 4 | 1% | 22.5-24.4 | 7.9-9.8 (0.5-0.7) | 8.7-10.1 | |
| | | 10% | 37.5-39.7 | 19.4-20.5 (1.0-1.1) | 21.7-21.8 | |
| | | 50% | 45.6-74.1 | 56.7-79.5 (2.4-3.0) | 62.9-80.0 | |
| | | 100% | 77.3-82.9 | 99.6-101.4 (4.3-4.7) | 88.2-96.0 | 70.9-77.7 |
| 100,000 | 1 | 1% | 80.0-85.4 | 80.7-81.1 (1.7-1.8) | 93.4-94.0 | |
| | | 10% | 143.1-147.5 | 152.0-158.1 (4.9-5.2) | 157.6-163.0 | |
| | | 50% | 458.1-489.0 | 494.0-557.3 (20-22) | 491.7-510.1 | |
| | | 100% | 194.9-209.9 | 303.2-347.2 (39-40) | 272.3-310.0 | 172.5-191.2 |
| | 4 | 1% | 229.9-339.7 | 64.1-75.3 (1.4-1.7) | 68.4-92.6 | |
| | | 10% | 488.4-533.2 | 219.4-219.6 (5.2-5.6) | 219.0-242.2 | |
| | | 50% | 2007-2287 | 804-1004 (21-22) | 795-836 | |
| | | 100% | 838.3-904.5 | 1006-1046 (41-42) | 903-1019 | 748.5-758.4 |

- **Several passes over few rows: a selection pays.** With 4 passes and 1 to 50 percent selected it is 2 to 4 times faster at
  100,000 sparks; at 10,000, 50 percent is even.
- **One pass: no gain.** Finding the rows is a scan, which the single pass would have done anyway; at 50 and 100 percent it is
  slower. With everything selected, `Selection.all` (a range) is about as fast as the scan, slightly faster, and has no check.
- **50 percent is the scan's worst case:** a random half makes the test in the loop unpredictable. Bits and rows have no test in
  the drawing loop.
- **Negative result, fixed:** the check first read each row through `SharedView.get`, at about 3.5 ns a row (356 µs of a 645 µs
  frame at 100,000 rows). It now copies 1,024 rows at a time out of the buffer, at about 0.4 ns a row. Both runs are in the raw
  output.
- Not measured: the compact scratch batch of the plan (gathering the selected elements into a contiguous copy). It is not built.

## Chunk results (2026-12-22)

[`ChunkKernelsApp`](../benchmarks/current/demo/bench/ChunkKernelsApp.java): a store of 100,000 `Particle`s in columns, the sum of
`x` per chunk by a native `PURE` method (proven, so results are reused), after single elements in different chunks were set.
µs per refresh against computing every chunk through one view; ns per `set` without and with `trackChunks`. The best of 500 rounds
after 500 to warm up, two processes for each of two forms of the versions, all shown as a range. Windows x86-64, Temurin 25.0.3,
foreign-function boundary, rustc 1.94.1, hand-written loop (not JMH). [Raw output](../benchmarks/results/2026-12-22/chunk-results-java.txt).

| Rows | Rows per chunk | Chunks changed | Refresh | All chunks | `set` plain | `set` with versions |
|---:|---:|---:|---:|---:|---:|---:|
| 100,000 | 1,024 | 0 of 98 | 1.2-1.5 | 64.7-68.0 | 4.8-15.6 | 8.9-17.3 |
| | | 1 | 2.0-2.2 | 64.5-67.7 | 4.7-15.9 | 9.5-17.3 |
| | | 10 | 7.5-8.1 | 64.3-64.7 | 3.0-16.5 | 6.4-17.5 |
| | | 98 (all) | 65.7-68.3 | 64.3-65.5 | 4.5-16.1 | 9.2-18.7 |
| | 256 | 10 of 391 | 4.6-6.8 | 64.9-76.4 | 4.6-16.3 | 9.4-15.3 |
| 10,000 | 1,024 | 1 of 10 | 0.9-1.4 | 6.7-10.0 | 9.0-14.0 | 10.1-15.6 |

- Reuse pays when few chunks change: one of 98 is about 30 times faster than all. With all changed it is 1 to 5 percent
  slower (versions are compared and copied).
- A refresh costs about 1.3 µs with nothing changed. The first runs, of 30 rounds, gave 17 µs: `compute` was still interpreted.
- A `set` costs about 4 to 5 ns more with versions in the quiet runs, but the plain `set` itself varies between 4.5 and 16 ns
  between rounds, and the two loops ran in a fixed order, so this is not separated from the order. Versions from a counter
  raised by each write and from an epoch that moves only when versions are read measured the same; the epoch is kept, as it is
  simpler.

## `@SameLength` (2026-12-22)

[`SameLengthKernels`](../benchmarks/current/demo/bench/SameLengthKernels.java): the same loops with and without
`@SameLength`, a dot product of two `SliceI32` and `out[i] = a[i] + b[i]`, with `long` counters; `dotInt` has an `int`
counter. ns per element, the best of 20 rounds after 10 to warm up, the forms timed in turns; two processes, both shown as a
range. Windows x86-64, Temurin 25.0.3, foreign-function boundary, x86-64-v3 library, rustc 1.94.1, hand-written loop (not JMH).
Arrays of up to 4,096 elements are lent, so no copy is timed.

| Work | Elements | `@SameLength` | Checked | Java `int[]` | `@SameLength`, `int` counter |
|---|---:|---:|---:|---:|---:|
| dot | 100 | 0.27-0.29 | 0.27-0.28 | 0.15-0.20 | 0.29-0.30 |
| | 1,000 | 0.10-0.12 | 0.12 | 0.11 | 0.13 |
| | 4,000 | 0.12 | 0.12 | 0.09-0.11 | 0.12 |
| add | 100 | 0.38-0.40 | 0.38-0.39 | 0.13-0.14 | |
| | 1,000 | 0.10 | 0.09 | 0.06-0.08 | |
| | 4,000 | 0.13-0.14 | 0.11-0.14 | 0.13 | |

- **Negative result: no gain.** The optimized IR confirms that `@SameLength` removes every bounds check of `dot` and `add`
  (0 left, against 2 and 4 checked). The checked forms are vectorized anyway: LLVM tests the lengths before the loop and keeps
  a scalar loop with the checks for the other case. So the time is the same within noise.
- **The `int` counter:** `a.len()` is a `long`; an `int` counter could wrap, so the check on the first slice stays
  (2 left) and on the SSE2 baseline the loop is not vectorized (`rjc_dev.py remarks`). On x86-64-v3 it is, with the same time.
- On the SSE2 baseline LLVM judged vectorizing `dot` not worth it in both forms (64-bit multiply); `add` with `@SameLength`
  was vectorized there, and checked was too (by the same length test).
- Where a gain may remain, not measured: loops LLVM cannot version, such as an index that is not the counter, and smaller code.
- At 100 elements the call costs more than the loop: native is 2 to 3 times Java.

Reproduce, from the repository root (Git Bash):

```
R="$(rustup which --toolchain stable rustc)"
./gradlew --offline :compiler:packageNativeJar -PrjcRustc="$R" \
  -PrjcNativeSource=benchmarks/current/demo/bench/SameLengthKernels.java \
  -PrjcNativeMain=demo.bench.SameLengthKernelsApp \
  -PrjcJvmSources=benchmarks/current/demo/bench/SameLengthKernelsApp.java -PrjcRemarks=build/same-length-remarks.txt
for c in dot add; do for n in 100 1000 4000; do java --enable-native-access=ALL-UNNAMED -jar build/rjc/SameLengthKernels.jar $c $n; done; done
```

Raw output: `same-length-java.txt` in [results](../benchmarks/results/2026-12-22/).

## A frame that never waits (2026-12-21)

Step 5 of the [task graph plan](TASK-GRAPH-PLAN.md) ([`Frames`](../benchmarks/current/demo/nativejar/sparks/Frames.java)). Each frame takes a finished picture if there is one,
moves the sparks and offers the next drawing if the sparks are back, and shows the newest picture; it never waits. Three ways in turns of 20 frames, 60 frames a
second, one worker: all on the frame's thread; a plain `ThreadPoolExecutor` with the same rules written by hand; `Tasks`. The drawing is lent the whole store.
Microseconds the frame's thread is busy, the median of three processes, 120 frames of each way in each:

| Case | On the frame's thread | Executor | `Tasks` | p95: frame's thread | Executor | `Tasks` |
|---|---:|---:|---:|---:|---:|---:|
| 10,000 sparks | 438 | 367 | 368 | 661 | 524 | 524 |
| 100,000 | 752 | 489 | 495 | 1,112 | 699 | 742 |
| 1,000,000 | 3,870 | 1,886 | 1,878 | 6,274 | 3,445 | 3,176 |
| 100,000, every 10th drawing 25 ms late | 694 | 466 | 462 | 1,049 | 723 | 731 |
| 100,000, other work fills thread and queue | 714 | 457 | 481 | 1,086 | 766 | 710 |

- **Gain over the frame's thread, every time:** a third less at 100,000 sparks, half at 1,000,000. The picture is one frame old.
- **`Tasks` against the executor:** level within the noise. The library adds its checks for nothing that shows here.
- **When the drawing is late, the frame does not wait:** it shows the old picture (at most 2 frames old with a slow drawing). But the sparks were lent, so they do
  not move meanwhile: 6 to 12 of 360 moves were left out. A copy would avoid that, for its cost (step 1).
- **Other work:** two pieces of 60 ms in each block. Pictures were at most 4 frames old with the executor and 8 with `Tasks`, because `Tasks` accepted 7 of the 12 pieces
  and the executor 6: once it took both, and the drawing waited for both. The executor drops a piece when its queue is full, as `Tasks` refuses one.
- **Negative results:** p99 and the slowest frame vary a lot between processes for all three ways (at 100,000: 0.73-2.06 ms p99); no way is reliably better there.
  No copies were made, so "bytes copied" is 0 for all.

Raw output: `frames-java25.txt` in [results](../benchmarks/results/2026-12-21/).

**A copy for the drawing** (D-2026-12-21-12): a fourth way moves the sparks every frame and gives the drawing a copy of what it needs (x, y and color, 12
bytes of a spark), made on the frame's thread; when the last drawing is still out, the frame is not drawn. Median of three processes, 120 frames each:

| Case | Frame's thread | `Tasks`, lent | `Tasks`, copy | Moves left out: lent | copy | Pictures not drawn: lent | copy |
|---|---:|---:|---:|---:|---:|---:|---:|
| 10,000 sparks | 423 | 347 | 345 | 0 | 0 | 0 | 0 |
| 100,000 | 731 | 458 | 535 | 0 | 0 | 0 | 0 |
| 1,000,000 | 3,854 | 2,030 | 3,030 | 0 | 0 | 0 | 0 |
| 100,000, every 10th drawing 25 ms late | 719 | 498 | 516 | 6 | **0** | 6 | 6 |
| 100,000, other work fills thread and queue | 748 | 474 | 527 | 16-18 | **0** | 16-18 | 18-30 |

- **No move is left out with the copy,** in every run; only pictures are, which a frame may skip.
- **The price is the copy on the frame's thread:** 80 µs at 100,000 sparks, 1,000 at 1,000,000 (as in step 1, 976). Still a fifth to a third less than all on
  the frame's thread. At 10,000 no difference shows.
- **Negative result:** with a full queue the copy left out more pictures (18-30 against 16-18): the frame no longer waits for the sparks, so it offers more
  drawings, and more are refused. Shown pictures were as old (at most 8 frames).

Raw output: `frames-copy-java25.txt`.

**The newest picture** (D-2026-12-21-17): withdrawing a waiting drawing for one of the newest frame lowered the mean age of the shown picture from 2.55 to
2.40 frames with the queue full (18 withdrawn a run, three of three processes); the oldest stayed 8. No change with a slow drawing, which runs. Raw output:
`frames-newest-java25.txt`.

**Only the sparks in view** (D-2026-12-21-16), negative: copying only the visible sparks took the frame 2-3 times as long as copying all of them, at 100%,
85% and 13% in view; the kernels alone 1.8-6.9 ms against 0.8-1.2 at 1,000,000. Measured while another program used the processor; the ratio held in all
runs. Raw output: `frames-seen-java25.txt`. Hand-written Rust on a quiet machine is the same: copy of all 0.57-0.68 ms, filters 1.2-5.2 ms;
RJC 0.54-0.65 and 1.09-4.2 (`cull-rust-java25.txt`, source `benchmarks/current/demo/bench/cull.rs`).

**A reserve for must-work** (D-2026-12-21-14): the copying way with `Tasks(1, 2, 1)`. With the queue full, all 6 of 6 pieces of other work were accepted in
three of three processes (lent way without reserve: 4 of 6); pictures not drawn 21 against 8-9, mean age 2.55 frames against 1.80. Frame time unchanged
(512-526 µs). Raw output: `frames-reserve-java25.txt`.

**Reports kept always** (step 6, D-2026-12-21-11): a task there and back took 2.0, 2.1 and 2.2 µs in three processes, against 1.9, 1.9 and 1.8 before
(`later-java25.txt`); hand over 0.7-0.8 against 0.6-0.7. A small cost, about the spread between processes. Raw output: `report-java25.txt`, and the
explained slowest drawings in `frames-explained-java25.txt`.

## Drawing in the background (2026-12-21)

Step 1 of the [task graph plan](TASK-GRAPH-PLAN.md): what the frame's thread gains when another thread draws the sparks, with a plain bounded
`ThreadPoolExecutor` of one thread and no new RJC code ([`Background`](../benchmarks/current/demo/nativejar/sparks/Background.java)).
A frame moves the sparks, draws them into 1000x600 pixels and reads the picture once. *Copy*: the frame copies the 12 bytes that the
drawing needs of each spark. *Lend*: it gives the whole `SharedStore` away with `release` and takes it back at the next frame. All three draw the
same picture, compared pixel by pixel. 60 frames a second, the kinds in turns, 120 frames of each kind in each of three processes, machine as below.

Microseconds, the median of the three processes' medians. "Drawing" is what the drawing costs the frame's thread:

| Sparks | Drawing: here | Copy | Lend | Whole frame: here | Copy | Lend | Picture ready after (copy) |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 1,000 | 75 | 29 | 20 | 416 | 366 | 354 | 133 |
| 10,000 | 87 | 28 | 13 | 411 | 347 | 341 | 157 |
| 100,000 | 261 | 70 | 16 | 695 | 500 | 450 | 391 |
| 1,000,000 | 1,788 | 976 | 17 | 3,643 | 2,986 | 1,956 | 2,306 |

An empty task, for a worker that slept 4 ms: `execute` takes 6-9 (p99 26-104), and the task begins after 23-39 (p99 248-684). One after the other: 0.5 and 1.2.

- It pays at every count, and lending more than copying: the frame then does the same small work at any count. The copy at 1,000,000 takes
  more than half as long as the drawing itself.
- **Small gain up to 100,000:** 0.05 to 0.25 ms of a frame of 16.7 ms. At 1,000,000 it is 1.7 ms with lending.
- **Negative results:** the slowest frames did not get reliably better below 1,000,000 (p99 at 100,000: 1.12-1.36 ms here, 1.01-1.33 with a copy,
  0.74-1.33 with lending). The picture is ready later than on the frame's thread, and is shown one frame late.
- No picture was late for the next frame. A slow worker and other load on the processor were not tested, nor two sets of columns that change places.
- With 360 frames of each kind, p99 rests on few frames.

**The library against the plain executor** (D-2026-12-21-06, -07): an empty task that is lent one array, and two of them in order; with the executor the first one submits the second.
The median of five processes in microseconds.

| | Hand over: executor | `Tasks` | There and back: executor | `Tasks` |
|---|---:|---:|---:|---:|
| One task, one after the other | 0.5 | 0.6 | 1.3 | 1.7 |
| One task each 4 ms | 3.9 | 5.9 | 37.9 | 40.4 |
| Two in order, one after the other | | 1.7 | 4.1 | 4.5 |
| Two in order each 4 ms | | 5.7 | 36.4 | 39.5 |

**Negative result:** the order between tasks made a single task a little slower too. Before it `Tasks` was level with the executor (0.4 and 4.3 to hand over, both).
Raw output: `task-order-java25.txt`, and `tasks-java25.txt` for the version before, in the same folder.

**Two tasks that read the same sparks** (step 4, D-2026-12-21-08): two drawings of 1000x600 pixels, time until both are done, two threads, the median of three
processes in microseconds. Offering both takes the main thread about 3.

| Sparks | Both on this thread | Two tasks in order | Two tasks at once |
|---:|---:|---:|---:|
| 10,000 | 81 | 94 | 65 |
| 100,000 | 382 | 392 | 296 |
| 1,000,000 | 3,458 | 3,911 | 2,134 |

Two threads are 1.2 to 1.6 times as fast, not twice. Raw output: `task-readers-java25.txt` in the same folder.

**A value task** (step 4b, D-2026-12-21-09): `compute` of a number, there and back, the median of three processes: 1.7 µs one after the other and 39.6 every 4 ms,
as a task with memory (1.9 and 36.7 in the same runs). Raw output: `later-java25.txt` in the same folder.

Raw output: `background-java25.txt` in [results](../benchmarks/results/2026-12-21/).

## Why the native VecDeque was slower than Rust's (2026-12-21)

The queue of the collections section below. The index of a ring buffer goes back to 0 at its end. LLVM makes that a branch, which the
processor foresees, or a conditional move, on which the next index waits: 6 or 8 clock cycles for each number. Which one it takes
depends on small things around it: a second way out of the loop (the fault of a refused allocation), rustc's `overflow-checks`, and the number
of parts rustc compiles a library in. Not the cause: the position of the code or data in memory, and the JVM.

ns for each number from Java, the median of three processes, machine as below:

| Work | Count | 16 parts (rustc's default) | `RJC_CODEGEN_UNITS=1` | Rust by hand, one part |
|---|---:|---:|---:|---:|
| VecDeque | 100 | 3.28 | 3.05 | 2.99 |
| | 10,000 | 1.65 | 1.14 | 1.20 |
| | 1,000,000 | 1.67 | 1.12 | 1.15 |
| HashMap | 100 | 29.5 | 30.8 | |
| | 10,000 | 28.5 | 30.1 | |
| | 1,000,000 | 95.7 | 104 | |

- With one part and the new `push_back` (D-2026-12-21-03) the deque is as fast as Rust's. The old one took 1.6-1.7 with one part too.
- **Negative result:** with 16 parts, the default, the new `push_back` gains nothing.
- **Negative results of one part:** HashMap 4-9% slower; in a library with `FastState` the maps of the default hasher about 40% slower (called without a
  JVM: 49 and 35 ns at 10,000); rustc took 8.1 s and not 5.1 s for a large source (`collections/RustCollections`), 0.8 and not 0.6 s for this one. Vec,
  BinaryHeap, LinkedList and BTreeMap did not change clearly. So it is a setting to measure with, not the default.
- One test of the hasher for each hash in place of three did not help the maps beside `FastState`; not kept.

Raw output: `deque-java25.txt` in [results](../benchmarks/results/2026-12-21/). The runs without a JVM were not saved.

## Native maps with `FastState` (2026-12-21)

The HashMap work of the next section, with `HashMapI32.withHasher(new FastState())` in place of `new HashMapI32<>()`. ns for each number,
the median of three processes, machine as below. "Rust" is the same hash as the only hasher of a handwritten program's map.

| Count | Java's HashMap | Native, default | Native, `FastState` | Rust, the same hash |
|---:|---:|---:|---:|---:|
| 100 | 11.6 | 30.9 | 20.5 | 18.3 |
| 10,000 | 24.3 | 29.9 | 18.5 | 15.2 |
| 1,000,000 | 173 | 106 | 79.6 | 63.2 |

- `FastState` is 1.3 to 1.6 times as fast as the default. **Negative result:** at 100 numbers Java's map is still 1.8 times as fast.
- **Negative result:** a program that uses `FastState` anywhere pays for the choice in its maps of the default hasher: 3-7% up to
  10,000 and 9-24% at a million (medians of five processes in turn, two comparisons, the second in the raw output). A program without it is as fast as before: 29.4, 29.1 and 94.6 against 29.3, 29.2 and 97.0.
- It is also 1.1 to 1.3 times as slow as Rust with that hash as the type's only hasher, most likely for the same reason.
- Spread over the buckets, 131,072 keys of ten patterns (in order, multiples of powers of two, negative, two halves, bits of a double):
  at most 12 in a place, and `FastState` was faster than the default with every pattern.

Raw output: `fast-state-java25.txt` in [results](../benchmarks/results/2026-12-21/).

## Collections (2026-12-21)

[`CollectionKernels`](../benchmarks/current/demo/bench/CollectionKernels.java): one call makes a collection of `int`, uses it and ends it.
ns for each number, the median of three processes (each the median of its rounds, after a warm-up); one thread, machine as below.
Java's collections hold boxed numbers (`ArrayList`, `ArrayDeque`, `LinkedList`, `PriorityQueue`, `HashMap`, `TreeMap`). "RJC on the JVM" is the
same source as "Native", compiled by javac. "Rust" is [the same work by hand](../benchmarks/current/demo/bench/collections.rs). All forms gave equal results.

| Work | Count | Java | RJC on the JVM | Native | Rust |
|---|---:|---:|---:|---:|---:|
| Vec: append, read all | 100 | 4.2 | 2.7 | 2.9 | 3.0 |
| | 10,000 | 3.0 | 2.2 | 1.1 | 1.1 |
| | 1,000,000 | 5.5 | 1.6 | 1.9 | 2.0 |
| VecDeque: queue of 1,000 | 100 | 4.2 | 3.8 | 3.4 | 2.9 |
| | 10,000 | 3.3 | 1.8 | 1.7 | 1.2 |
| | 1,000,000 | 5.0 | 1.7 | 1.8 | 1.2 |
| LinkedList: queue of 1,000 | 100 | 1.9 | 1.8 | 28.1 | 28.0 |
| | 10,000 | 5.7 | 3.6 | 25.4 | 25.5 |
| | 1,000,000 | 6.1 | 3.6 | 26.2 | 25.9 |
| BinaryHeap: push all, pop all | 100 | 18.9 | 10.2 | 15.6 | 16.2 |
| | 10,000 | 93.7 | 50.7 | 18.7 | 18.7 |
| | 1,000,000 | 345 | 83.5 | 60.8 | 64.2 |
| HashMap: insert all, look up as many | 100 | 12.2 | 14.5 | 28.2 | 22.6 |
| | 10,000 | 23.2 | 31.2 | 27.9 | 34.9 |
| | 1,000,000 | 167 | 204 | 90.1 | 95.0 |
| BTreeMap: insert all, look up as many | 100 | 19.3 | 27.6 | 20.4 | 19.4 |
| | 10,000 | 131 | 216 | 87.7 | 88.4 |
| | 1,000,000 | 894 | 996 | 256 | 343 |

- **Negative results:** the native linked list takes 4 to 15 times as long as Java's, and a native HashMap of 100 more than twice as long.
  At 10,000 it is 1.2 times as long. Handwritten Rust has the same two weaknesses, so they are not the translation's.
- The list's cause is the memory allocator: one `Box` of the size of a node made and ended costs 25 ns by itself. The small map's is in part
  Rust's default hash, SipHash: with a multiplication instead, handwritten Rust took 15 ns, not 24, at 100, and 21-23, not 42, at 10,000.
- Native code is within 1.25 times of handwritten Rust, but for the VecDeque from 10,000 on: about 1.5 times (explained in the section on it above).
- On the JVM, RJC's HashMap and BTreeMap are 1.1 to 1.6 times as slow as Java's; they wrap those and box the key. The others are faster than Java's.
- The BTreeMap and HashMap of a million varied much between processes (native 254-360 and 87-114, Rust 256-352 and 90-111).
- Not measured: memory, garbage collection apart from the time, other processors and systems, values larger than a `long`.

Raw output: `collections-java25.txt` in [results](../benchmarks/results/2026-12-21/).

## Elements that refer to others (2026-12-20)

[`ChasersApp`](../examples/native-jar/demo/nativejar/records/ChasersApp.java) with `<objects|columns|rows> <count>`: each of them moves
towards another one anywhere in the store, which it knows by its key; the Java objects have a reference. One thread, ns for each, the
range of two processes, six at 100,000; machine as below, `-Drjc.native.memoryBudgetBytes=1000000000`.

| Chasers | Java objects | Columns | Rows |
|---:|---:|---:|---:|
| 1,000 | 1.1-1.3 | 1.5-1.6 | 1.3-1.4 |
| 100,000 | 2.2-8.1 | 2.8-2.9 | 2.3-9.0 |
| 1,000,000 | 16.1-16.5 | 12.0-12.4 | 14.5-15.7 |

- **Negative results:** at 1,000 the store is no faster than Java objects: a reference needs no lookup. At a million most of the time
  is spent waiting for memory, and the store is 1.0 to 1.4 times as fast.
- At 100,000 the Java objects and once the rows varied much between processes; the columns did not. Not explained.
- The Java objects were made in order, one after the other, which is the best case for them.

The step with threads: all are copied, then each chaser follows the place its target had in the copy, which every thread reads through a
`SharedColumnsView` (`together1` and `together8`, the copying included). Columns and Java objects are the step above, on one thread.

| Chasers | Java objects, 1 thread | Columns, 1 thread | Copy and view, 1 thread | Copy and view, 8 threads |
|---:|---:|---:|---:|---:|
| 10,000 | 1.2 | 1.6 | 2.5-2.6 | 5.7-5.9 |
| 100,000 | 2.3-2.7 | 2.8-2.9 | 4.4 | 4.0-4.1 |
| 1,000,000 | 16.2-16.4 | 11.7-12.0 | 21.3-25.1 | 5.0-5.2 |

- **Negative results:** the copy makes the step 1.6 to 2.1 times as long on one thread, and up to 100,000 chasers 8 threads do not make up
  for it. At a million they take less than a third of the time of the Java objects. A Java version with threads was not measured.

Raw output: `chasers-java25.txt` and `chasers-threads-java25.txt` in [results](../benchmarks/results/2026-12-20/).

## Pairs of objects (2026-12-20)

[`BallsApp`](../examples/native-jar/demo/nativejar/records/BallsApp.java) with `<objects|columns|rows> <count>`: every ball against every
later one, few of which touch. ns for each pair, the range of two processes, machine as below. Java objects are an array made in order.

| Balls | Java objects | Columns, the first ball in a local | Rows, `pair` for each |
|---:|---:|---:|---:|
| 1,000 | 0.59-0.66 | 0.60-0.62 | 1.72 |
| 3,000 | 1.49-1.53 | 0.59-0.61 | 1.74 |
| 10,000 | 1.49-1.54 | 0.59 | 1.75-1.79 |

- **Negative results:** `pair` in the inner loop is slower than Java objects at every size, because it copies both balls out and back for
  every pair. At 1,000 balls columns are no faster than Java objects.

Raw output: `pairs-java25.txt` in [results](../benchmarks/results/2026-12-20/).

## The spark fountain (2026-12-20)

[`SparksApp`](../examples/native-jar/demo/nativejar/sparks/SparksApp.java) `bench`: one whole step in time. All sparks move, those that
went out (0.6%) are found, removed and replaced. A `SharedStore` with native loops against an `ArrayList` of Java objects of the same
class that does the same work. Microseconds for each step, the range of two processes, machine as below.

| Sparks | Objects, 1 thread | Objects, 8 | Store, 1 thread | Store, 8 |
|---:|---:|---:|---:|---:|
| 10,000 | 28-30 | 43-46 | 7.2-7.5 | 18-19 |
| 100,000 | 375-388 | 303-316 | 69-71 | 98-100 |
| 1,000,000 | 13,200-14,000 | 4,600-4,670 | 1,250-1,450 | 1,200-1,240 |

This table is from before D-2026-12-22-15: both forms then removed the sparks that went out and added new ones at the end. Since
then both put each new spark into the row of one that went out.

The parts of a step of the store on one thread, one process ([`Phase`](../benchmarks/current/demo/nativejar/sparks/Phase.java);
`-Dsingle=true` removes one by one):

| Sparks | Move | Find | Remove one by one | `destroyRows` | Add | Move, 8 threads |
|---:|---:|---:|---:|---:|---:|---:|
| 10,000 | 1.5 | 3.5 | 2.1 | 0.4 | 1.2 | 11.7 |
| 100,000 | 15 | 33 | 25 | 6.1 | 11 | 30 |
| 1,000,000 | 513 | 327 | 1,220 | 250 | 106 | 287 |

- **Negative results:** 8 threads make the move slower up to 100,000 sparks, and at 1,000,000 the whole step is hardly faster with them.
  The move alone varied there: 1.2 and 1.8 times as fast with 8 threads in two runs.
- The search for the sparks that went out writes a list, which LLVM does not vectorize. Up to 100,000 sparks it is the longest part.
  Since D-2026-12-22-13 it is 1.8 times as fast; see below.

Raw output: `sparks-java25.txt` in [results](../benchmarks/results/2026-12-20/).

### The search for burnt-out sparks, by masks (2026-12-22)

[`SearchApp`](../benchmarks/current/demo/nativejar/sparks/SearchApp.java) runs the fountain as the demo does and, after each step,
lets every form of the search ([`SearchKernels`](../benchmarks/current/demo/nativejar/sparks/SearchKernels.java)) find the same
sparks, in turns in one process; each must write the same rows. µs per search with its scan, the range of two runs of one build:

| Sparks | Out | Each spark (demo) | Without a branch | Count per 16, then search | per 64 | per 256 | Mask of 64 |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 10,000 | 0.65% | 4.84-4.92 | 5.51-5.61 | 6.44-6.52 | 4.67-4.77 | 5.72-5.80 | 2.74-2.78 |
| 100,000 | 0.64% | 48.6-48.7 | 55.1-55.9 | 64.2-64.5 | 47.1-47.5 | 57.2-57.2 | 27.0-27.0 |
| 1,000,000 | 0.56% | 471-490 | 558-566 | 621-643 | 422-429 | 512-533 | 260-285 |

- **Mask of 64:** each block of 64 sparks becomes a `long` with one bit per spark that went out, in a loop without writes that LLVM
  vectorizes (optimization report: width 2, interleaved 2). Then only the set bits are visited, with `numberOfTrailingZeros`.
- **Negative results:** without a branch (the row is written every time) is slower. Counting per block, then searching only blocks
  with one, is vectorized too (width 4) but reads every spark twice: about as fast per 64, slower per 16 and per 256.
- An earlier build of the same benchmark gave about 1.7 times these numbers for every form; the order of the forms was the same.
- `Sparks.out` in the demo now uses the mask. `Phase`, the parts of one step, old against new search (two runs each):

| Sparks | Find, before | Find, after | Other parts |
|---:|---:|---:|---|
| 10,000 | 4.7 | 2.7-2.8 | the same |
| 100,000 | 46.5-46.7 | 25.4-25.8 | the same |
| 1,000,000 | 455-470 | 280-283 | move and remove vary by 20% between runs in both |

- The whole step through `SparksApp bench store` varies too much between runs to show the difference: the ranges of before and
  after overlap. The demo's checked output is the same.

Raw output: `spark-search-java.txt` in [results](../benchmarks/results/2026-12-22/).

### The fountain at 1,000,000 sparks: remove, add, move (2026-12-22)

AMD Ryzen 9 7940HS (L2 8 MB, L3 16 MB); 1,000,000 sparks are 24 MB of columns. D-2026-12-22-14.

**`destroyRows` by parts** (counters put in for one run, then removed; shares of its time): the column move 48%, ending the
removed slots 19%, exchanging slots 12%, finding the sources 10%, placing 7%, checking the rows 5%. Each part is random access into
arrays of 1,000,000: the move writes six columns at each gap, about 6 ns per line, which is the memory's pace.

**One `long` per slot** for generation and row (they were two `int` arrays) and the rows read in bulk, `Phase`, µs:

| Sparks | Remove: before | after | Add: before | after |
|---:|---:|---:|---:|---:|
| 10,000 | 0.7 | 0.7 | 1.6-1.8 | 1.3 |
| 100,000 | 9.2-11.7 | 9.5-10.4 | 14.3-15.5 | 11.3-11.8 |
| 1,000,000, 10 processes each | 295-441, median 319 | 283-448, median 318 | 118-206, median 158 | 97-120, median 106 |

- Adding is 1.3 to 1.5 times as fast: the slot's generation and row are one line of memory, not two. Removing did not change: the
  column move is most of it.

**The move and the search in one pass** ([`FuseKernels`](../benchmarks/current/demo/nativejar/sparks/FuseKernels.java),
[`FuseApp`](../benchmarks/current/demo/nativejar/sparks/FuseApp.java)): each block of sparks is moved, then searched by masks of
64 while it is still in the cache. µs for move and search together, each form alone in its process, one store:

| Sparks | Apart (two scans) | One pass, blocks of 64 | One pass, blocks of 4,096 |
|---:|---:|---:|---:|
| 10,000 | 4.1-4.3 | 7.2-7.6 | 4.4-4.6 |
| 100,000 | 41.0-45.7 | 73.1-76.0 | 46.7-48.9 |
| 200,000 | 88.3-94.7 | 150-157 | 98.5-106 |
| 300,000 | 143-164 | 224-240 | 169-176 |
| 500,000 | 316-356 | 396-410 | 326-409 |
| 1,000,000 | 997-1,053 | 751-872 | 864-919 |

- **Pays only beyond the cache:** at 1,000,000 sparks (more than L3) one pass is 15 to 25 percent faster; up to 500,000 it is
  slower, blocks of 64 by up to 75 percent. The point depends on the processor's cache, so the demo keeps the two scans.
- **The move is at the memory's pace:** LLVM reads and writes 5 of the 6 columns (`color` is neither read nor written, checked in
  the IR), 40 MB a step, in about 650 µs: some 60 GB/s.
- **The search is bound by computing,** about 0.26 ns a spark in the cache and out of it. Masks of 32 bits (eight lanes) were
  twice as slow; a count per block before its mask, 1.2 times as slow (SearchApp, `mask32`, `countMask64`).

Raw output: `spark-step-1m-java.txt` in [results](../benchmarks/results/2026-12-22/).

### Replacing in place: `replaceRows` (2026-12-22)

`SharedStore.replaceRows(rows, count, made)` puts each new spark into the row of one that went out, instead of `destroyRows` (which
moves sparks from the end into the gaps) and a `spawn` for each new one. `Phase`, one thread, five processes of each form in turns;
µs for removing and adding together:

| Sparks | `destroyRows` and `spawn` | `replaceRows` |
|---:|---:|---:|
| 10,000 | 1.8-1.9, median 1.9 | 1.6-1.7, median 1.6 |
| 100,000 | 20.7-22.1, median 21.6 | 16.8-17.7 (one 42.6), median 17.3 |
| 1,000,000 | 394-458, median 427 | 343-401, median 360 |

- 1.15 to 1.25 times as fast. What is left is writing six columns at each row that changes, about 64 ns a spark at 1,000,000 with
  making the spark (`Random`): random access into 24 MB, as for the move of `destroyRows`.
- The whole step through `SparksApp bench` varied up to 1.6 times between processes in this session and is not used for a claim.

Raw output: `spark-replace-java.txt` in [results](../benchmarks/results/2026-12-22/).

### Sparks in 16 bits (2026-12-22)

[`SmallSpark`](../benchmarks/current/demo/nativejar/sparks/SmallSpark.java): the fields of `Spark` as `short` in fixed point,
1/1024 of a unit (14 bytes a spark instead of 24); the same methods with floats in and out.
[`SmallApp`](../benchmarks/current/demo/nativejar/sparks/SmallApp.java) runs the fountain (move, search, `replaceRows`) with
either, one store per process, alternating. µs:

| Sparks | Move, floats | Move, 16 bits | Search, floats | Search, 16 bits |
|---:|---:|---:|---:|---:|
| 10,000 | 2.2-2.6 | 5.7-6.5 | 3.4-3.9 | 2.9-3.8 |
| 100,000 | 23.2-32.2 | 55.6-65.8 | 32.7-39.8 | 27.6-35.7 |
| 300,000 | 88.7-98.6 | 167-195 | 99.8-110 | 85.9-107 |
| 500,000 | 210-255 | 283-327 | 174-201 | 145-184 |
| 1,000,000 | 821-930 | 576-654 | 374-455 | 284-353 |

- **Pays only beyond the cache:** at 1,000,000 sparks the move is about 1.4 times as fast (half the bytes); up to 500,000 it is
  1.3 to 2.5 times as slow, since every field is converted twice. The search is a little faster at every size. The demo keeps
  floats.
- **Results:** within 0.4 percent of the float fountain (sparks that went out, mean position), from rounding to 1/1024.
- **Finding, the cast:** the first forms rounded with `Math.round` and with `(int) (v + 0.5f)`. The move took 25 and 15 times as
  long as with floats. Java's cast of a float to an int saturates; the generated `as i32` is LLVM's `fptosi.sat`, which the x86
  back end turns into one scalar conversion per lane even inside a vectorized loop (85 `cvttss2si` in the function). The form
  kept rounds with `Float.floatToRawIntBits(v * 1024 + 1.5 * 2^23) - 0x4B400000`, which is exact below 2^22 and has no
  conversion.
- Of seven Rust forms of Java's cast tried, only a clamp followed by `to_int_unchecked` gives vector code: an `unsafe` call,
  safe after the clamp. Not used yet (D-2026-12-22-16).

Raw output: `spark-16bit-java.txt` in [results](../benchmarks/results/2026-12-22/).

### Casts of floats to integers in vector code (2026-12-22)

D-2026-12-22-17 lowers Java's cast of a float or double to an integer (and `Math.round`) with a clamp and `to_int_unchecked`
instead of Rust's saturating `as`. The same source built with the old and the new lowering, alternating, three processes each; µs:

| Kernel | Sparks | Old (`as`) | New | For comparison |
|---|---:|---:|---:|---:|
| `SmallSpark` move, rounding by `(int) (v ± 0.5f)` (vectorized) | 10,000 | 37.0-40.4 | 8.8-9.3 | 4.5-4.7 by `floatToRawIntBits` |
| | 100,000 | 382-400 | 85.3-87.3 | 41.4-46.4 |
| | 1,000,000 | 3,883-4,076 | 840-932 | 438-446 |
| `DrawKernels.draw` (a scatter, scalar code) | 10,000 | 34.9-36.2 | 34.5-35.9 | |
| | 100,000 | 170-183 | 171-181 | |
| | 1,000,000 | 1,546-1,604 | 1,556-1,677 | |

- 4.3 to 4.6 times as fast where the loop is vectorized; the same where it is not. Results and checksums are identical.
- The form without a conversion (`floatToRawIntBits`) stays twice as fast: it does less work than Java's cast requires.

Raw output: `float-casts-java.txt` in [results](../benchmarks/results/2026-12-22/).

## Methods of columnar classes (2026-12-20)

[`ThingApp`](../benchmarks/current/demo/bench/ThingApp.java): `all.each(t -> t.move(time))` in native code on a `@Columnar` class of 16
floats, the same loop over records, and plain Java calling the same methods on an array of objects. ns per element, the range of two
processes, machine as below. Shuffled: the objects lie in memory in another order than the array, as after a program has run for a while.

| Method | Elements | Java objects | Shuffled | `each`, columns | Records, columns |
|---|---:|---:|---:|---:|---:|
| `one`: x | 10,000 | 0.62-0.66 | 0.57-0.59 | 0.11 | 0.11 |
| | 1,000,000 | 3.8-4.2 | 8.8-9.3 | 0.06 | 0.06 |
| `move`: x, y, z | 10,000 | 1.2-1.4 | 1.6 | 0.21-0.22 | 0.22-0.24 |
| | 1,000,000 | 3.5 | 15.2-15.6 | 0.49-0.50 | 0.48-0.49 |
| `bounce`: x, and a branch | 10,000 | 0.71-0.78 | 0.66 | 0.10-0.11 | not measured |
| | 1,000,000 | 3.5 | 9.1-9.2 | 0.06-0.07 | not measured |

The table was corrected on 2026-12-22 from the raw file: an audit found that several of its earlier ranges matched no run in it.

- The first form took 5.8 to 6.2 ns for `one` and `move`, slower than Java objects: D-2026-12-20-04 has the cause.
- Methods that use most of the fields, or a few elements by index, were not measured here; for records, rows are better there.

Raw output: `columnar-java25.txt` in [results](../benchmarks/results/2026-12-20/). Built as below, with
`-PrjcNativeSource=$B/ThingKernels.java -PrjcNativeMain=demo.bench.ThingApp -PrjcJvmSources=$B/ThingApp.java
-PrjcNativeHelpers=$B/Entity.java,$B/Thing.java`; arguments such as `one methods 10000 1000000`.

## Shared stores (2026-12-20)

[`StoreApp`](../benchmarks/current/demo/bench/StoreApp.java): a `SharedStore` of 16-float records against a
`HashMap<Integer, Entity>` of the same records. ns per element, the range of two processes, machine and method as below.
Read, write and replace go through the ids in random order, in Java code. Write reads a record and stores a new one with
another x. Replace destroys an element and adds one. Scan is `x += vx * t` over all: native for the stores.

| Work | Elements | Store, rows | Store, columns | `HashMap` |
|---|---:|---:|---:|---:|
| Read x | 1,000 | 2.1 | 8.5-8.6 | 2.2-2.4 |
| | 100,000 | 9.4-9.8 | 15.4-15.9 | 6.4-8.4 |
| Write | 1,000 | 22-23 | 23 | 8.5-8.9 |
| | 100,000 | 121-134 | 46-48 | 57-59 |
| Replace | 1,000 | 28-29 | 38-39 | 6.8 |
| | 100,000 | 38-39 | 71-72 | 14 |
| Scan | 1,000 | 0.60-0.61 | 0.11 | 7.1-7.9 |
| | 100,000 | 0.50-0.51 | 0.05 | 12.4-13.7 |

- **Negative results:** adding and destroying costs 3 to 6 times what the map takes, and writing one element from Java up to
  2.7 times at 1,000 elements. A store pays when scans visit many more elements than come, go or are written singly.
- A scan costs about 42 ns in itself, with one element.
- Not explained: writes at 100,000 elements take 121 to 134 ns in rows and 46 to 48 in columns.
- Not measured: garbage collection pauses, which the map's objects cause and the store's memory does not.

Filling a new store one element at a time and freeing it, ns per element, the range of two processes. "Grown" starts with no room:

| Elements | Rows | Rows, grown | Columns | Columns, grown | `ArrayList` |
|---:|---:|---:|---:|---:|---:|
| 1,000 | 25-26 | 183 | 28-30 | 182-192 | 2.9 |
| 100,000 | 19-21 | 43-44 | 24 | 48 | 2.4 |
| 1,000,000 | 16 | 33-34 | 21 | 39-42 | 3.0 |

- **Negative result:** growing from nothing about doubles the time of filling, and takes 6 to 7 times as long at 1,000 elements, where
  making and freeing each new memory weighs most. `reserve` avoids it. The list is not comparable work: it only keeps references to
  records that exist.
- The grown stores of 1,000,000 elements need a budget above the default 64 MB, since both memories exist during a copy.
- Reading and replacing by id did not change (the classes before and after, alternating, four processes each). Both were slower
  that day than in the table above for columns (read 12.5-13.7 at 1,000), and at 100,000 elements jumped between processes
  (read 25-77, replace 69-147). Not explained.

Raw output: `store-java25.txt` and `store-growing-java25.txt` in [results](../benchmarks/results/2026-12-20/). Built as below, with
`-PrjcNativeMain=demo.bench.StoreApp -PrjcJvmSources=$B/StoreApp.java`; arguments such as `read rows 1000 100000`.

## Rows and columns (2026-12-20)

[`LayoutKernels`](../benchmarks/current/demo/bench/LayoutKernels.java): elements of 16 floats (64 bytes), as records
in one `SharedArray` (rows), as one array per field (columns), and all columns in one allocation (block). "Java
arrays" is one `float[]` per field, "objects" a mutable class whose objects were allocated in order, the best case for
objects. ns per element, the range of two processes, each the best of 15 rounds after 10 warm-up rounds. Windows
x86-64, Ryzen 9 7940HS, Temurin 25.0.3, foreign-function boundary, hand-written timing (not JMH).

| Loop | Elements | Native rows | Native columns | Native block | Java arrays | Java objects |
|---|---:|---:|---:|---:|---:|---:|
| `x += vx * t` (2 of 16 fields) | 10,000 | 0.39-0.41 | 0.06 | 0.05-0.06 | 0.06 | 0.54-0.60 |
| | 1,000,000 | 2.11-2.41 | 0.06-0.07 | 0.06 | 0.06-0.07 | 3.17-3.42 |
| Move in x, y, z (6 fields) | 10,000 | 0.57-0.60 | 0.16-0.17 | 0.16-0.17 | 0.16-0.17 | 1.16-1.26 |
| | 1,000,000 | 2.04-2.07 | 0.49-0.50 | 0.53-0.54 | 0.86-0.87 | 3.12-3.52 |
| Count those in a box (4 fields) | 10,000 | 0.50-0.53 | 0.16 | 0.16-0.17 | 1.85-1.90 | 1.73 |
| | 1,000,000 | 1.44-1.49 | 0.22-0.23 | 0.19-0.22 | 1.88-1.95 | 2.27-2.39 |
| Change all 16 fields | 10,000 | 0.42 | 0.46-0.52 | 0.45 | 3.44-3.54 | 3.46-3.47 |
| | 1,000,000 | 2.06-2.22 | 8.6-10.2 | 2.61-2.68 | 354-405 | 3.76-3.83 |
| Whole elements in random order | 10,000 | 2.06-2.17 | 6.23-6.67 | 6.37-6.46 | 6.10-6.72 | 3.10-3.11 |
| | 1,000,000 | 30.2-31.4 | 107-113 | 78-79 | 219-313 | 40.1-40.4 |

- Loops that use few fields run 3 to 8 times faster over columns than over rows at 10,000 elements, and 4 to 40
  times at 1,000,000.
- **Negative results:** whole elements in random order take about 3 times as long in columns. Changing every field
  gains nothing from columns. For the two simple loops, native columns are no faster than plain `float[]` columns
  in Java at 10,000 elements.
- **16 columns in 16 allocations collapse at 1,000,000 elements** when all are used; one block does not. The likely
  reason is that large allocations start at the same cache offset and evict each other. Hardware counters were not read.
- The column loops take the smallest length first (`Math.min`), so that one comparison can cover every index.
- **`SharedColumns<Entity>`** (D-2026-12-20-02) with the source of the row loops, against the block, both measured
  together in a later run (so compare these two only with each other), ns per element:

| Loop | 10,000: `SharedColumns` | Block | 1,000,000: `SharedColumns` | Block |
|---|---:|---:|---:|---:|
| `x += vx * t` | 0.06 | 0.06 | 0.06-0.07 | 0.06 |
| Move in x, y, z | 0.16-0.17 | 0.17 | 0.54-0.62 | 0.61-0.89 |
| Count those in a box | 0.17-0.18 | 0.17 | 0.24-0.30 | 0.29-0.33 |
| Change all 16 fields | 0.59-0.65 | 0.52-0.53 | 3.17-3.37 | 2.82-2.99 |
| Whole elements in random order | 6.3-7.3 | 6.6-6.7 | 79-87 | 86-92 |

- **Negative result:** changing all 16 fields through `SharedColumns` is 12 to 25 percent slower than the hand-written
  loop at 10,000 elements, about 12 percent at 1,000,000. Both are slower than rows.
- Every layout ended with the same values (284 checks). Not measured: Java 8, JNI, other processors, deletion, lookup
  by ID with its checks, single fields in random order.

Raw output: `layouts-java25.txt`, `layouts-block-java25.txt`, `shared-columns-java25.txt` in [results](../benchmarks/results/2026-12-20/). Reproduce:

```
B=benchmarks/current/demo/bench
./gradlew --offline :compiler:packageNativeJar -PrjcRustc="$(rustup which --toolchain stable rustc)" \
  -PrjcNativeSource=$B/LayoutKernels.java -PrjcNativeMain=demo.bench.LayoutKernelsApp \
  -PrjcJvmSources=$B/LayoutKernelsApp.java -PrjcNativeHelpers=$B/Entity.java,$B/Columns.java
java -Drjc.native.memoryBudgetBytes=1000000000 --enable-native-access=ALL-UNNAMED \
  -jar build/rjc/LayoutKernels.jar move native-block 10000 1000000
```

## Time of the local gate (2026-12-16)

16 logical processors, one run each unless a range is given (D-2026-12-16-03).

| | Before | After |
|---|---:|---:|
| `RustIntegers` in `NativeExecutionTest` | 171 s | 67-82 s |
| Packaging `RustIntegers`, libraries cached | 64 s | 17 s |
| The same, nothing cached | 83 s | 55 s |
| `:compiler:compileJava` alone | 33 s | 6 s |
| `rjcVerifyLocal` after a change | 305 s | 176 s |
| `rjcVerifyLocal --rerun-tasks` | | 278 s, 294 s |

- The same old compiler packaged the same example in 46 s and, minutes later, in 62 s: compare within a run.
- **Negative result:** `:compiler:test` with 6, 8 and 10 tests at a time took 157-167 s, 123-158 s and 153 s.
  The difference is within the noise, so the default stays 6.

## Rust slice functions on shared arrays (2026-12-14)

[`SliceKernels`](../benchmarks/current/demo/bench/SliceKernels.java): Rust's slice function on a
shared array against `java.util.Arrays` on a plain array, ns per element, one call timed, best of
21 rounds (`slice-functions.txt`).

| Length | Sort int native | `Arrays.sort(int[])` | Sort float native | `Arrays.sort(float[])` |
|---:|---:|---:|---:|---:|
| 100,000 (FFM, Java 25) | 8.7-9.3 | 37.2-37.4 | 16.4-18.0 | 45.2-45.4 |
| 100,000 (JNI, Java 8) | 8.6-8.7 | 35.7-36.0 | 16.3-16.5 | 48.0-48.1 |
| 1,000,000 (FFM, Java 25) | 16.3-16.5 | 71.5-72.0 | 29.6-30.4 | 90.7-91.2 |

Records by a float field: `sortByKey(Particle::x)` against `Arrays.sort(Particle[], comparingDouble(Particle::x))`,
and `sortBy((a, b) -> Float.compare(a.x(), b.x()))` against `Arrays.sort` with the same lambda:

| Length | By key native | Java | By comparison native | Java |
|---:|---:|---:|---:|---:|
| 100,000 (FFM, Java 25) | 20.4-21.1 | 145-150 | 30.0-32.8 | 135-148 |
| 100,000 (JNI, Java 8) | 21.0-21.6 | 118-123 | 29.5-29.8 | 117-119 |
| 1,000,000 (JNI, Java 8) | 48.4-49.6 | 341-351 | 61.5-64.6 | 332-344 |

- Before `Float.compare` was made branch-free (same day), the comparison sort took 109-115 ns per
  element at 100,000: the branches of the old form mispredicted on random data.
- One million elements on FFM varied by 2x between rounds (39.5-59.3 native, 206-416 Java); the
  machine was loaded, and earlier runs of the same day were up to 40% apart. Compare within a run.
- `fill` of 1,000,000 ints: 0.047-0.062 ns per element native, 0.046-0.056 `Arrays.fill` on Java
  25, 0.158 on Java 8. At 1,000 elements one call is too short for the timer; those numbers are noise.

Searches in a read-only view (a later run, 2026-12-15): `SliceKernels.searchMany` runs one
`binarySearch` per target in one native call, against `Arrays.binarySearch` in a Java loop; ns per
search. `contains` of a value that is absent, ns per element.

| Length | Search native | Java | `contains` native | Java loop |
|---:|---:|---:|---:|---:|
| 100,000 (FFM, Java 25) | 26.9 | 87.5-90.1 | 0.074-0.077 | 0.18-0.90 |
| 100,000 (JNI, Java 8) | 24.4-27.0 | 85.5-89.0 | 0.048 | 0.18-0.85 |
| 1,000,000 (JNI, Java 8) | 65.2-69.0 | 143.5 | 0.047 | 0.184 |

Records by a float field (2026-12-15): `binarySearchByKey(x, Particle::x)` in one native call
against `Arrays.binarySearch(Particle[], probe, comparingDouble(Particle::x))`, ns per search, half
the targets present.

| Length | Native FFM | Java 25 | Native JNI | Java 8 |
|---:|---:|---:|---:|---:|
| 100,000 | 62.0-72.6 | 250-268 | 56.2-61.0 | 239-245 |
| 1,000,000 | 231-240 | 485-502 | 286-446 | 533-882 |

## Small records in one register (2026-12-15)

[`RecordCall`](../benchmarks/current/demo/bench/RecordCall.java): `hit` returns `Hit(float, int)`,
64 bits, as one long (`small-records.txt`), ns per call.

| | Record in slots (16 bytes) | Small record (one long) | Number |
|---|---:|---:|---:|
| FFM, Java 25 | 8.4-8.6 | 5.7 | 4.6 |
| JNI, Java 21 | 7.8-7.9 | 5.4-5.5 | 4.7-4.8 |
| JNI, Java 8 | 7.8-8.0 | 5.0-5.2 | 4.5-4.6 |

## Records as results (2026-12-14)

[`RecordCall`](../benchmarks/current/demo/bench/RecordCall.java): a native method that returns a
16-byte record against one that returns a float, ns per call, best of two processes
(`record-results.txt`).

| | Record | Number |
|---|---:|---:|
| FFM, Java 25 | 7.6-7.7 | 4.1-4.3 |
| JNI, Java 21 | 7.4-7.5 | 4.1-4.2 |
| JNI, Java 8 | 6.8-6.9 | 3.4-3.5 |

- **Negative results on the way:** with the register-clearing step the record call was no critical
  call: 10.4 ns (FFM) and 19.4 ns (JNI 21). Writing the slots by index left a bounds-check panic
  that the guarantee check found; the slice pattern has none.

## Shared arrays in methods of native objects (2026-12-14)

[`Stepper`](../benchmarks/current/demo/bench/Stepper.java): one step over 16-byte particles, as a
method of a native object and as a static method. ns per call, best of two processes
(`object-shared.txt`).

| Elements | Object FFM | Static FFM | Object JNI (Java 8) | Static JNI |
|---:|---:|---:|---:|---:|
| 0 | 15-20 | 20-21 | 13 | 12 |
| 16 | 16-23 | 24 | 20-23 | 19 |
| 1,000 | 417 | 414-420 | 386-418 | 399-411 |
| 10,000 | 4,076-4,102 | 4,084-4,094 | 4,076 | 4,074-4,095 |

- **Measurement lesson:** the first version timed the object first and the static method second,
  and showed 46 ns for the static call. Timed in turns, both cost the same.

## java.lang.Math (2026-12-14)

[`MathKernels`](../benchmarks/current/demo/bench/MathKernels.java): one function over 10,000 doubles,
native over shared arrays against Java over a `double[]`. ns per value, best of two processes.

| Work | Native | Java |
|---|---:|---:|
| `max(0.1, min(0.9, x))` | 0.13 | 0.20 |
| `x - floor(x)` | 0.14 | 0.11 |
| `sqrt(abs(x))` | 0.45 | 0.39 |
| `sin(x)` | 3.33 | 5.13 |
| `exp(x)` | 2.45 | 2.88 |
| `pow(x, 1.7)` | 8.84 | 7.93 |

- **Negative results:** `pow`, `floor` and `sqrt` are slower than in Java. The first form of
  `min`/`max`, with branches, took 0.55 ns: rustc made no SIMD code of it.
- Error of the approximate functions: `math-error-wide.txt` (native, then JVM, in ulp).

## Shared arrays (2026-12-14)

[`SharedKernels`](../benchmarks/current/demo/bench/SharedKernels.java): `x += y * t` for
every 16-byte record. ns per record, best of two processes each. Windows x86-64, Temurin
25.0.3, foreign-function boundary, x86-64-v3 library, hand-written loop (not JMH).

| Records | Native, shared | Native, `float[]` slice | Java on the shared array | Java, flat `float[]` | Java, record objects |
|---:|---:|---:|---:|---:|---:|
| 1 | 12.4 | 13.0 | 3.4 | 2.3 | 4.4 |
| 16 | 0.88 | 0.81 | 0.94 | 0.35 | 2.6 |
| 1,000 | 0.22 | 0.26 | 0.69 | 0.20 | 2.8 |
| 16,384 | 0.21 | 0.66 | 0.92 | 0.21 | 2.7 |
| 262,144 | 0.22 | 1.18 | 0.97 | 0.25 | 3.0 |

- The time no longer grows with the array: past the lending limit a Java array is copied,
  a shared one never is (0.22 against 1.18 ns).
- Over JNI on Java 21: 10.0 ns for one record, 0.21 ns per record for 262,144 (the slice: 2.41).
- **Not faster than flat Java:** where the program already keeps its fields in one
  `float[]`, the JIT does this loop equally well. The gain is over objects and over copying.
- **Negative result:** one record per call costs about four times what Java takes. The
  loop belongs in native code.
- Summing one field in order is 0.55 to 0.60 ns for both sides: the float additions depend
  on each other.

Plain numbers, `x = x * 31 + 1` on `int`, ns per element, same setup:

| Elements | Native, shared | Native, `int[]` slice | Java on the shared array | Java, `int[]` |
|---:|---:|---:|---:|---:|
| 16 | 1.00 | 0.80 | 0.83 | 0.31 |
| 1,000 | 0.045 | 0.048 | 0.50 | 0.032 |
| 16,384 | 0.043 | 0.139 | 0.64 | 0.030 |
| 1,000,000 | 0.035 | 0.311 | 0.59 | 0.031 |

- **Negative results:** Java's own loop over an `int[]` is as fast as native code here, and
  Java over a shared array is about 19 times slower than over an `int[]` (each access checks
  thread and index, and the JIT does not vectorize it). Java fills and reads a shared
  array; loops over it belong in native code.

Several threads, `SharedArray.parallel`, ns per record of the whole array. "Heavy" does 32 rounds
of float arithmetic for each record, "step" is the loop of the first table. 16 logical processors.

| Work | Records | Java, 1 thread | Native, 1 thread | 2 parts | 4 parts | 8 parts | 16 parts |
|---|---:|---:|---:|---:|---:|---:|---:|
| Heavy | 1,000 | 21.5 | 3.9 | 4.0 | 8.3 | 9.6 | 9.5 |
| Heavy | 16,384 | 21.7 | 3.8 | 2.3 | 2.1 | 2.1 | 2.3 |
| Heavy | 1,000,000 | 21.5 | 3.8 | 2.0 | 1.0 | 0.56 | 0.46 |
| Step | 1,000 | 0.69 | 0.23 | 2.2 | 4.6 | 6.4 | 7.0 |
| Step | 16,384 | 0.92 | 0.21 | 0.31 | 0.52 | 0.59 | 0.60 |
| Step | 1,000,000 | — | 0.24 | 0.18 | 0.11 | 0.10 | 0.11 |

- **Negative result:** starting and joining the parts costs about 2 to 10 microseconds. Work that
  one thread does in less than about 50 microseconds is not worth splitting.
- The best of two processes; the 16-part runs differed by up to a third (0.46 and 0.63).
- The light loop gains little past 4 parts: memory is then the limit.

Every record reads all records through one `SharedView` and writes its own (`neighbours`), time for
the whole array, best of two processes:

| Records | Java, objects | Java, view | Native | 4 threads | 8 threads | 16 threads |
|---:|---:|---:|---:|---:|---:|---:|
| 200 | 0.024 ms | 0.027 ms | 0.025 ms | 0.022 ms | 0.021 ms | 0.023 ms |
| 2,000 | 2.37 ms | 2.40 ms | 2.36 ms | 0.71 ms | 0.63 ms | 0.51 ms |
| 10,000 | 58.5 ms | 59.0 ms | 59.2 ms | 15.9 ms | 8.5 ms | 8.3 ms |

- **Negative result:** on one thread native code is no faster than Java here. The loop adds floats
  in order, each addition waits for the one before, and Java may not change that order either. The
  gain is the threads, which Java could also use.
- A native call that takes a view costs 8.3 ns.
- A volatile check in each `get` made the Java loop over the view take 30.1 instead of 5.9
  microseconds per record; it was removed.

Raw output: `shared-reading-java25.txt`, `shared-parallel-java25.txt`, `shared-java25.txt`, `shared-numbers-java25.txt`, `shared-jni-java21.txt` in [results](../benchmarks/results/2026-12-14/).

## Both boundaries on one JVM (2026-12-08)

[`Kernels`](../benchmarks/current/demo/bench/Kernels.java) built once
with `-PrjcNativeBoundary=jni` and once with `ffm`, both run on
Temurin 25.0.3 (x86-64-v3 library in both), two rounds each, best ns
per unit of the native rows.

| Kernel | JNI | Foreign-function API |
|---|---:|---:|
| `small` (one call, little work) | 3.58–3.66 | 5.27–5.29 |
| `mix` | 1.37–1.43 | 1.35–1.36 |
| `sum`, checked | 0.23 | 0.21–0.23 |
| `sum`, wrapping | 0.069 | 0.067–0.072 |
| `sort` | 9.5–10.1 | 10.4–10.5 |
| `scale` | 0.66 | 0.67–0.68 |
| slice sum, 16 elements | 1.23–1.26 | 1.08–1.36 |
| slice sum, 4,096 (lent) | 0.057–0.058 | 0.043–0.055 |
| slice sum, 65,536 (copied) | 0.14 | 0.14 |
| slice sort, 16 | 5.7–5.8 | 5.5–5.7 |
| slice sort, 4,096 | 8.7–8.8 | 8.6–8.8 |
| slice sort, 65,536 | 13.6–14.0 | 13.8–13.9 |

- The call itself is cheaper over JNI (3.6 ns against 5.3 ns).
- Slices, lent or copied, cost the same within the spread of two
  rounds; the lent 4,096-element sum may be slightly cheaper over the
  foreign-function API (0.043 to 0.055 against 0.057).
- So nothing measured here makes the foreign-function API the faster
  boundary on Java 22 and later. Not measured: garbage-collection
  pauses while an array is lent, many threads, startup, other
  platforms. One machine.

Raw output: `kernels-boundary-jni-java25-*.txt`,
`kernels-boundary-ffm-java25-*.txt` in
[results](../benchmarks/results/2026-12-08/).

## JNI boundary on Java 21 (2026-12-08)

[`Bodies`](../benchmarks/current/demo/bench/Bodies.java) built with
`-PrjcNativeBoundary=jni`, run on Temurin 21.0.4 and, the same JAR, on
Temurin 25.0.3. Foreign-function numbers are those of the two sections
below (Temurin 25.0.3, x86-64-v3 library). Best of two rounds, ns.

| Kernel | Java (JIT) | Foreign-function API | JNI, Java 21 | JNI, Java 25 |
|---|---:|---:|---:|---:|
| one call, may fail (`first`) | 0.58 | 8.3 | 4.6 | 4.3–4.7 |
| one call, cannot fail (`Cell.mix`) | 0.78 | 5.7 | 4.2–4.6 | 4.6–4.8 |
| `step`, 16 elements, per element | 0.24 | 0.83 | 0.78–1.34 | 0.76 |
| `step`, 1,000 elements, per element | 0.075 | 0.077 | 0.12 | 0.12 |
| `step`, 100,000 elements, per element | 0.13 | 0.12 | 0.16 | 0.16 |
| `held`, 100,000 calls inside, per call | 0.78 | 0.78 | 0.78–0.86 | 0.78 |

- A JNI call is cheaper than a foreign-function call here: about 4.5 ns
  against 5.7 ns, and against 8.3 ns when the function may fail (JNI
  throws from native code; the other boundary returns a structure
  through memory).
- **Negative result:** the JNI JAR of this table has the baseline
  library only, and the indexed float loop is 1.3 to 1.6 times slower
  than with the x86-64-v3 library. Removed the same day:

| Kernel, JNI on Java 21 | Java (JIT) | baseline library | x86-64-v3 library |
|---|---:|---:|---:|
| `step`, 16 elements, per element | 0.24 | 0.77 | 0.84–0.86 |
| `step`, 1,000 elements, per element | 0.073–0.078 | 0.125 | 0.085–0.089 |
| `step`, 100,000 elements, per element | 0.13–0.15 | 0.15 | 0.12 |
| one call, may fail (`first`) | 0.58 | 4.5 | 4.5–4.7 |

  The JNI JAR now carries both libraries and the second takes over at
  load (D-2026-12-08-09). At 1,000 elements the JNI call still shows
  (0.085 against 0.077 over the foreign-function API, one run each,
  not a controlled comparison). Baseline column: one round
  (`-Drjc.native.cpuLevel=baseline`); x86-64-v3: two rounds.
- Not compared: slice calls, startup, other platforms.

Raw output: `bodies-jni-java21-*.txt`, `bodies-jni-java25-*.txt`,
`bodies-jni-v3-java21-*.txt`, `bodies-jni-baseline-java21-1.txt` in
[results](../benchmarks/results/2026-12-08/).

## Native object held by native code (2026-12-08)

[`Bodies`](../benchmarks/current/demo/bench/Bodies.java) holds a
[`Cell`](../benchmarks/current/demo/bench/Cell.java) (two `long`
fields, `mix` is a dependent xor-multiply-shift chain). Best ns per
`mix` call, two rounds, x86-64-v3 library.

| Where the loop runs | 16 calls per entry | 100,000 calls per entry |
|---|---:|---:|
| Java object, Java loop (JIT) | 0.78–0.79 | 0.775 |
| Held object, loop in a native method (`held`) | 0.91–0.92 | 0.78 |
| Object passed in from JVM code, loop native (`lent`) | 0.85–0.88 | 0.77–0.78 |
| Loop in JVM code, one native call per `mix` (`each`) | 5.6–5.7 | 5.8 |

- Calls between native objects are plain Rust calls and cost what the
  JIT's inlined calls cost. **No gain over Java** here: the chain is
  limited by the multiply, not by the call.
- **Negative result:** calling a small method of a native object once
  per element from JVM code is 7 times slower than Java. The loop
  belongs inside a native method.
- The entry of an infallible method is about 5.7 ns; of one that may
  fail (result struct) 8.3 ns, as before.

Raw output: `bodies-held-native-jar-*.txt` in
[results](../benchmarks/results/2026-12-08/).

## Native object and single panic guard (2026-12-08)

Compiler output, D-2026-12-08-07 and -08:
[`Bodies`](../benchmarks/current/demo/bench/Bodies.java), a native
object with two `VecF64` fields, against the same class written with
`double[]` ([`BodiesApp`](../benchmarks/current/demo/bench/BodiesApp.java)).
Method as below; best ns per element of two rounds, x86-64-v3 library.

| Kernel | Elements | Java arrays (JIT) | Native object, catch per call | Native object, one guard |
|---|---:|---:|---:|---:|
| `step`: indexed read, multiply, add, write | 16 | 0.23–0.25 | 5.5–6.0 | 0.83–0.85 |
| `step` | 1,000 | 0.062–0.079 | 4.5 | 0.077–0.078 |
| `step` | 100,000 | 0.13–0.15 | 4.5–4.6 | 0.120 |
| `energy`: fold with a closure | 1,000 | 0.55 | 0.57 | 0.57 |
| `energy` | 100,000 | 0.58–0.62 | 0.58–0.59 | 0.58 |
| one call that reads one element | | 0.57–0.64 ns | 8.2–8.4 ns | 8.2–8.4 ns |

- Catching a panic at every library call made the Java-style loop 30
  to 60 times slower than the JIT. With one guard at the exported
  function it is level with the JIT at 1,000 elements and slightly
  ahead at 100,000, with data that never crosses the boundary.
- **Negative results:** a float fold is not faster than the JIT (it
  may not be reordered). A call on a native object costs about 8 ns
  against 0.6 ns for a Java call: at 16 elements the object is 3.5
  times slower.

Note on the machine: later on this day every row, Java included, ran
about 1.6 times slower than in the sections below (`mix java` 1.31 ->
1.44 ns, `slice sort java 4,096` 10.7 -> 19.4 ns; raw output
`kernels-guard-native-jar-*.txt`). Ratios within one run stayed the
same (slice sort 2.2x and 4.3x). Numbers of different sections are not
comparable; ratios within a table are.

Raw output: `bodies-native-jar-*.txt` (catch per call),
`bodies-guard-native-jar-*.txt` in
[results](../benchmarks/results/2026-12-08/).

## Processor level: baseline and x86-64-v3 libraries (2026-12-08)

Compiler output, D-2026-12-08-06: the same JAR run with the library the
loader chooses on this machine (x86-64-v3) and with
`-Drjc.native.cpuLevel=baseline`. Method as below; best ns per element,
two rounds.

| Kernel | Java (JIT) | Baseline library | x86-64-v3 library |
|---|---:|---:|---:|
| Slice sum, 16 elements | 0.19–0.21 | 0.72–0.73 | 0.98–1.03 |
| Slice sum, 4,096 (lent) | 0.050–0.055 | 0.102–0.113 | 0.035–0.037 |
| Slice sum, 65,536 (copied) | 0.055–0.061 | 0.152–0.153 | 0.080–0.090 |
| Slice sort, 4,096 | 10.7–11.9 | 5.32–5.50 | 5.21–5.23 |
| Slice sort, 65,536 | 35.2–36.8 | 8.26–8.36 | 8.13–8.18 |
| `sum` wrapping, in-region `i64` | 0.20–0.21 | 0.084–0.086 | 0.083 |
| `sort` in-region | 38 | 9.65–9.85 | 9.96–10.3 |

- The sum of a lent `int[]` of 4,096 elements is now faster than the
  JIT (about 1.4 times); with the baseline library it was 2 times
  slower.
- At 65,536 elements the copy dominates: faster than baseline, still
  slower than the JIT, which reads the array where it is.
- **Negative results:** at 16 elements the x86-64-v3 library is slower
  than the baseline one (about 16 ns per call against 12 ns; cause not
  investigated). Sort, the `i64` sum and the other kernels do not
  change.

Raw output: `kernels-levels-*.txt` in
[results](../benchmarks/results/2026-12-08/).

## Slice parameters: the caller's array in native code (2026-12-08)

Compiler output, D-2026-12-08-05:
[`Kernels.sumSlice` and `sortSlice`](../benchmarks/current/demo/bench/Kernels.java),
called with the caller's `int[]`. Same machine and method as the section
below; best ns per element of two rounds. Up to 4,096 elements the array
is lent, above it copied.

| Kernel | Elements | Java (JIT) | RJC native |
|---|---:|---:|---:|
| Sum | 16 | 0.19 | 0.72–0.73 (11.6 ns per call) |
| Sum | 4,096 | 0.056–0.058 | 0.108–0.111 |
| Sum | 65,536 (copied) | 0.059–0.061 | 0.152–0.160 |
| Sort (copy in, sort) | 16 | 3.73 | 3.20–3.35 |
| Sort | 4,096 | 10.6–11.2 | 5.28–5.37 |
| Sort | 65,536 (copied in and back) | 35.5–35.7 | 8.17–8.24 |

- Sorting the caller's array is 2 times faster at 4,096 elements and
  4.3 times at 65,536, with the copies included.
- **Negative result:** a plain sum is slower natively at every size. A
  call costs about 12 ns, and the JIT sums with AVX where the library
  is built for baseline SSE2 (the `x86-64-v3` build of the experiment
  above ran 0.035 ns). A processor-level build is not implemented.
- A lent array costs what off-heap data costs (0.11 ns here, 0.10 in
  the experiment); the copy adds about 0.05 ns per element.

Raw output: `kernels-slices-native-jar-*.txt` in
[results](../benchmarks/results/2026-12-08/).

## Boundary: call cost, array passing, processor level (2026-12-08)

Hand-written experiment, not compiler output:
[`benchmarks/boundary`](../benchmarks/boundary/). It asks what a
JVM-to-native call costs and how a Java `int[]` can reach native code.

- AMD Ryzen 9 7940HS, Windows 11 x64, Temurin 25.0.3 (G1), rustc
  1.94.1 `-O`. In-process timing: six warm-up runs, best of nine.
- Kernel: wrapping sum of `i32` into `i64`. Checksums equal per size.

Call that does almost nothing (`BoundaryBench`, round 1; round 2 was
disturbed by other load and is kept in the raw output):

| Call | ns |
|---|---:|
| Java method | 0.83 |
| FFM downcall | 4.93 |
| FFM downcall, `Linker.Option.critical(false)` | 3.97 |

Sum of an `int[]`, ns per element (`BoundaryBench` round 1, except the
last two rows, from `UpperStateProbe`):

| Path | n=16 | n=4,096 | n=65,536 |
|---|---:|---:|---:|
| Java loop (JIT) | 0.21 | 0.061 | 0.061 |
| Copy to a new arena per call | 4.69 | 0.22 | 0.49 |
| Copy to a reused native buffer | 1.00 | 0.22 | 0.17 |
| Data already off-heap | 0.66 | 0.10 | 0.11 |
| Data already off-heap, `critical(false)` | 0.34 | 0.11 | 0.11 |
| Java array itself, `critical(true)`, segment made per call | 0.53 | 0.33 | 0.35 |
| Java array itself, `critical(true)`, segment made once | | | 0.10 |
| The same, library built with `-C target-cpu=x86-64-v3` | | | 0.035 |

Findings:

1. **Passing the Java array itself works and costs nothing per
   element**: 0.10 ns, equal to off-heap data, when measured cleanly.
2. **The 0.33 ns rows are not heap access.** The same native loop over
   the same array runs 3 times slower when the JIT-compiled caller
   creates the heap segment for every call. `UpperStateProbe` isolates
   it: the slow state disappears (a) with `java -XX:UseAVX=0`, (b) when
   the library is built for `x86-64-v3`, and (c) when the native
   function executes `vzeroupper` on entry (0.326 -> 0.100 ns median).
   Array address and alignment were ruled out (offsets 0, 4, 8, 16, 32;
   before and after `System.gc()`; G1 and Parallel). Explanation
   (hypothesis, consistent with all three): the caller leaves the upper
   halves of the vector registers in use and SSE2 code then pays for
   every instruction. Where the JDK leaves that state was not traced.
3. **Processor level.** rustc's default `x86-64` target is SSE2 only;
   the JIT uses what the machine has. For this kernel the `x86-64-v3`
   library is 3 times faster than the baseline library and faster than
   the JIT (0.035 vs 0.047-0.061 ns). **Negative result:** the six
   kernels of the section below, rebuilt with `x86-64-v3`, did not
   change (sum 0.092, sort 10.4, scale 0.61 ns). The gain depends on
   the kernel.
4. Copying is cheap for large arrays and costly for small ones: a new
   arena per call is 9 times slower than heap access at 16 elements.
   The current compiler path for `int f(int[])` (`invokeCopied`) uses a
   new arena and copies element by element.

Limits: one machine, one JVM, one kernel; no JMH; `critical` keeps the
thread out of the native state, so a safepoint waits until the call
returns (JDK: "extremely short running time") - the stall was not
measured here. `critical` needs Java 22; nothing here applies to Java
21 and lower.

Reproduce (Git Bash, in `benchmarks/boundary`):

```
rustc --edition 2024 --crate-type cdylib -O -o boundary.dll boundary.rs
rustc --edition 2024 --crate-type cdylib -O -o upper.dll upper_state.rs
javac -d out BoundaryBench.java UpperStateProbe.java
java --enable-native-access=ALL-UNNAMED -cp out BoundaryBench boundary.dll
java --enable-native-access=ALL-UNNAMED -cp out UpperStateProbe upper.dll
```

Raw output: `boundary-1.txt`, `boundary-2.txt`, `upper-state.txt`,
`kernels-native-jar-x86-64-v3-*.txt` in
[results](../benchmarks/results/2026-12-08/).

## Current library kernels: JVM arrays, RJC on the JVM, RJC native (2026-12-08)

First measurement of the generated Rust library. One source,
[`Kernels.java`](../benchmarks/current/demo/bench/Kernels.java), is run
two ways by
[`KernelsApp.java`](../benchmarks/current/demo/bench/KernelsApp.java):
on a plain JVM (the library's JVM bodies) and from the packaged native
JAR (the class is Rust). The app also runs the same work on ordinary
Java arrays, JIT compiled in both runs: the baseline.

- AMD Ryzen 9 7940HS, Windows 11 x64, Temurin 25.0.3, rustc 1.94.1,
  `-O -C overflow-checks=on -C panic=unwind`.
- Six warm-up runs, then nine timed runs in one process; best time per
  unit, native JAR, two rounds. Checksums equal in every row.
- 100,000 elements, 100 passes (sum, scale); 100,000 elements, 5 sorts;
  20,000,000 steps (mix); 5,000,000 calls (small).

| Kernel | Unit | Java arrays (JIT) | RJC native | RJC source on the JVM |
|---|---|---:|---:|---:|
| `mix`: 64-bit arithmetic loop | step | 1.31 ns | 1.30–1.32 ns | 1.31 ns |
| `small`: one call that does almost nothing | call | 0.77 ns | 5.20–5.23 ns | 0.77 ns |
| `sum`, Rust's checked `iter().sum()` | element | 0.20–0.22 ns | 0.26–0.27 ns | 2.71 ns |
| `sum`, Java's `+` in `fold` (wraps) | element | 0.20–0.22 ns | 0.086–0.090 ns | 8.40 ns |
| `sort`: fill and `sort_unstable` of `i32` | element | 37.0–38.2 ns | 9.98–10.2 ns | 39.0 ns |
| `scale`: `fold` with a closure over `f64` | element | 0.60 ns | 0.60–0.61 ns | 3.90 ns |

What the numbers say, for this machine and these kernels only:

- Scalar arithmetic is not faster natively: the JIT and LLVM give the
  same loop.
- Entering native code costs about 4.4 ns per call (FFM downcall,
  Java 25, no `critical` option). A native method that does little is
  slower than Java. Work must be done inside the region, not across it.
- The overflow checks of D-2026-12-08-04 cost: Rust's checked `sum` is
  about 3 times slower than the wrapping `fold` and slower than Java.
  The wrapping `fold` is about 2.4 times faster than the Java loop.
- Sorting is about 3.8 times faster.
- A float `fold` is not faster: neither compiler may reorder float
  additions.
- The library's JVM bodies are 6 to 40 times slower than Java arrays in
  these loops. They exist to define and test behavior; a class in the
  RJC scope is meant to run natively.

Limits: one machine, one JVM, one size, no JMH (in-process timing with
`System.nanoTime`), cold start and native library loading not measured,
no data crossing the boundary (each kernel builds its data inside the
region). No other kernel and no application was measured.

Reproduce, from the repository root (Git Bash):

```
R="$(rustup which --toolchain stable rustc)"
./gradlew --offline :compiler:packageNativeJar -PrjcRustc="$R" \
  -PrjcNativeSource=benchmarks/current/demo/bench/Kernels.java \
  -PrjcNativeMain=demo.bench.KernelsApp \
  -PrjcJvmSources=benchmarks/current/demo/bench/KernelsApp.java
java --enable-native-access=ALL-UNNAMED -jar build/rjc/Kernels.jar
```

[Raw output](../benchmarks/results/2026-12-08/)

## Structured scalar flow (2026-12-06)

Compares two Rust renderings of the same Java method,
`PrimitiveFamily.flow(int, byte, boolean)`: the earlier `enum Block`
dispatch loop and the structured `loop`/`break` form. Both functions
are the compiler's own output, copied into
[one harness](../benchmarks/results/2026-12-06/structured-flow.rs)
and marked `#[inline(never)]`.

- rustc 1.94.1 (`e408947bf`), LLVM 21.1.8, `-O`, Windows x64.
- Arguments `(2_000_000 + k, 3, false)` through `black_box`, 20 calls
  per sample, best of 15 samples, two rounds.
- Checksums matched (`-8850`).

| Rendering | Best time per call, round 1 | Round 2 |
|---|---:|---:|
| Dispatch loop | 5.393 ms | 5.451 ms |
| Structured | 0.128 ms | 0.118 ms |

Limits: one kernel, one machine, Rust only. No Java, FFM boundary or
packaged-JAR timing is included, and the result does not describe
kernels without loops. The earlier array and record benchmarks used
other render paths and were not rerun.

## Nested record arrays, 2026-12-05

Windows x86-64, Temurin 25.0.3 and rustc 1.91.0. Each call fills an
array of a two-int point plus one integer weight and sums the three
fields with wrapping arithmetic. Packaged RJC includes the downcall,
native allocation, budget admission, fill, sum and cleanup. Java
timings include heap allocation and GC activity during the samples.

Three processes per variant ran five warmup and seven timed batches.
Each batch contained 10,000 calls at base length 1,024 and 2,000 at
16,384. The input length cycles through base plus three. JVM launches
used `-Xbatch -Xverify:all -Xms128m -Xmx256m`. Checksums agreed.

| Base length | Optimized Java | Packaged RJC | Generated Rust, standalone | Handwritten Rust |
|---:|---:|---:|---:|---:|
| 1,024 | 4,434.40 | 1,070.53 | 1,021.34 | 1,017.89 |
| 16,384 | 72,354.20 | 16,722.40 | 16,114.35 | 15,983.15 |

Values are median ns/call. At 16,384 the packaged range was
15,268–17,882 ns/call and the handwritten range 14,673–17,203.
The warmed packaged JVM thread allocation counter reported zero bytes
per call. Requested native payload peaked at 196,644 bytes and returned
to zero. The Rust allocator fixture observed one allocation and release
for the matching record-vector layout.

Use the owned-array harness with `nested` after the JVM arguments and
`nested-generated` or `nested-handwritten` for the Rust executable.
Append `memory` for the admission and JVM allocation measurements.

## Contiguous record arrays, 2026-12-05

Windows x86-64, Temurin 25.0.3 and rustc 1.91.0. Each call constructs
a two-int record for every array slot, traverses the array once, and
returns a wrapping sum. The base length cycles through base plus
three. Rust destroys the Vec before returning, and the JVM timings
include collection work that occurs within the measured batches.
The packaged path includes the length-only downcall and budget admission.

There were three processes per variant, with five warmup batches and seven
measured batches of 10,000 calls for bases 64 and 1,024, and 2,000 calls at
16,384. Warm JVM variants used `-Xbatch -Xverify:all -Xms128m -Xmx256m`.
All checksums agreed. The table shows medians in ns/call.

| Base length | Optimized Java | Packaged RJC | Generated Rust, standalone | Handwritten Rust |
|---:|---:|---:|---:|---:|
| 64 | 253.59 | 75.19 | 42.51 | 40.72 |
| 1,024 | 2,523.23 | 270.65 | 250.92 | 251.83 |
| 16,384 | 38,783.45 | 3,695.65 | 3,591.95 | 3,624.60 |

At base 16,384 the ranges were 35,916.40–43,323.50 for Java,
3,619.10–4,097.05 for packaged RJC, 3,568.50–3,922.95 for generated Rust,
and 3,570.80–4,308.95 for handwritten Rust. Small-size ranges were much
wider relative to their medians. The local-record example compiled to
the same allocation-free register arithmetic as scalar addition.

For the largest size, the HotSpot thread allocation counter recorded
458,812 JVM bytes per call for Java and 0 for the warmed packaged
benchmark thread. The native admission counter peaked at 131,096 bytes
and returned to zero. It accounts for requested vector payload, so
allocator overhead and process-wide RSS are outside the measurement.
The allocator probe independently observed one vector reservation
and release on the successful record-array path.

In three separate JVMs with normal launch options, the first 16,384-element
call took 3.876–4.555 ms for plain Java and 105.397–111.182 ms for the
packaged variant, including extraction and linkage on the packaged run.

Use the owned-array harness below with `records` after the JVM arguments
and `record-generated` or `record-handwritten` for the Rust executable.
Append `memory` after `records` for the JVM thread allocation and budget
snapshot probe.

## In-region owned int array, 2026-12-05

Windows x86-64, Temurin 25.0.3, rustc 1.91.0. Each call allocates, fills
and sums an array whose length cycles from the base size through base plus
three. Rust releases the allocation before return. JVM samples include
allocation and any GC pauses that occur during the timed batches. The
packaged path includes the length-only FFM call. Generated and handwritten
Rust run as executables with the same fill and wrapping sum.

Three processes per variant used five warmup and seven measured batches.
Each batch used 20,000 calls for bases 64 and 1,024, and 4,000 calls for
16,384. Both JVM paths used `-Xbatch -Xverify:all -Xms128m -Xmx256m`.
All checksums agreed for each base length.

| Base length | Optimized Java | Packaged RJC | Generated Rust, standalone | Handwritten Rust |
|---:|---:|---:|---:|---:|
| 64 | 54.065 | 61.380 | 30.845 | 30.655 |
| 1,024 | 583.060 | 126.760 | 115.990 | 118.000 |
| 16,384 | 10,449.325 | 1,517.100 | 1,444.100 | 1,443.075 |

Values are median ns/call. The shortest packaged case had a higher median
than Java and wide, overlapping ranges. At 16,384, Java ranged from
9,537.550–11,852.600 ns/call, packaged from 1,365.550–1,714.775, generated
Rust from 1,333.575–1,811.200, and handwritten Rust from 1,311.925–1,682.075.
The generated Windows assembly still allocates and deallocates and uses
packed integer adds. The facade bytecode's successful native branch
returns before the Java `newarray` instruction.

For the JVM comparison, compile the authored `Arithmetic.java`,
`BatchMath.java`, `Point.java`, `TaggedPoint.java`, and `OwnedArrayBench.java`
with javac. For the packaged
variant, include `OwnedArrayBench.java` in `rjcJvmSources` when building
the [example JAR](NATIVE-JAR-DISTRIBUTION.md#build-and-run). Run
`demo.nativejar.OwnedArrayBench <base> <iterations>` with the corresponding
classpath. The packaged classpath launch uses
`--enable-native-access=ALL-UNNAMED`. Point `RJC_GENERATED_RUST` at the
absolute path to the generated `kernels.rs`. Compile
`benchmarks/native-kernel/owned_array_bench.rs` with pinned rustc and
`--edition=2021 -O`, then run it with
`generated|handwritten <base> <iterations>`. Compile the same fixture
with `--test` instead of `-O` for the allocator fault-injection tests.

## Native memory strategy comparison, 2026-12-05

Windows x86-64 with Temurin 25.0.3 and rustc 1.91.0. The standalone
`ArrayBoundaryBench` uses the same generated Rust sum and changes one
element before each call. Each variant and size used three processes with
five warmup batches and seven measured batches of 10,000 operations.
Java used `-Xbatch -Xverify:all`. Checksums matched for each size.

| Elements per call | JVM | Fresh, Java reads | Fresh, bulk | Reuse, Java reads | Reuse, bulk | Native-owned, no copy |
|---:|---:|---:|---:|---:|---:|---:|
| 64 | 0.299 | 1.478 | 1.753 | 0.776 | 0.788 | 0.935 |
| 1,024 | 0.242 | 0.208 | 0.222 | 0.123 | 0.120 | 0.089 |
| 16,384 | 0.219 | 0.127 | 0.157 | 0.094 | 0.090 | 0.033 |

Values are median ns/element. Reusing storage or keeping data native lowered
the median for the largest array. Fresh bulk copying had a higher median than
fresh ordered reads at all three sizes in this run. At 16,384 the sampled
ranges overlapped (ordered 0.121–0.174 and bulk 0.149–0.197 ns/element).
Small-array ranges were noisy.

The instrumented 16,384-element probe measured the following medians of three
per-process means, in ns/call. Its stage-level clocks and checked buffer
operations perturb the timings. Use the table above for throughput.

| Fresh scratch strategy | Allocation and zeroing | Copy | Checked downcall | Close |
|---|---:|---:|---:|---:|
| Ordered Java reads | 613 | 996 | 557 | 130 |
| Stable-input bulk | 601 | 996 | 553 | 129 |

The first packaged sum in an uninstrumented JVM took **103–114 ms** with
normal launch options and **297–320 ms** with `-Xbatch -Xverify:all`
(three new JVMs per configuration). In three separate profiled normal
launches, temporary-path preparation took **31–34 ms**, extraction
and SHA-256 together **5.7–6.4 ms**, library loading and FFM lookup
**5.1–5.5 ms**, and constructing the first downcall handle **18.8–21.9 ms**.
These phase probes are separate from the uninstrumented first-call timings.
They do not attribute the entire first call to those measured stages.

Pass an array size to `ArrayBoundaryBench <library> <mode> <size>` to repeat
the warm benchmark. The native experiment script compiles the harness and
supplies its runtime classpath. Append `phases` for the instrumented scratch
probe with `COPY_EACH` or `BULK_EACH`. FFM allocation and zero
initialization occur in one operation, and the phase probe times them together.

## Packaged integer batch, 2026-12-05

Windows x86-64, Temurin 25.0.3, rustc 1.91.0 at `f8297e351`. The same
xorshift-generated array is updated at one index and summed once per iteration.
Three processes for each variant and size ran five warmup batches and seven
measured batches of 10,000 operations. All checksum sequences matched. The
Java variants used `-Xbatch -Xverify:all`. Median nanoseconds per element:

| Elements per call | Plain Java | Packaged native with fresh copy | Generated Rust in isolation | Handwritten Rust in isolation |
|---:|---:|---:|---:|---:|
| 64 | 0.293 | 1.879 | 0.119 | 0.118 |
| 1,024 | 0.210 | 0.209 | 0.051 | 0.030 |
| 16,384 | 0.215 | 0.121 | 0.028 | 0.028 |

The packaged path includes per-call confined allocation, copy, downcall and
close. The isolated Rust harness holds a reusable slice and excludes all FFM
and copy cost. Under these JVM flags the first packaged sum, including
extraction and linkage, took 309.641–347.381 ms across all forks and sizes.
The first plain Java sum took 1.199–2.349 ms. The 1,024-element warm medians
were close with overlapping ranges. At 16,384 elements the packaged path
ranged from 0.112 to 0.300 ns/element and the JVM path from 0.197 to 0.258.
This measures one operation and target.

Compile `BatchBench.java` alongside `Arithmetic.java` and its authored
`BatchMath.java` helper for the plain JVM
run and include it in `rjcJvmSources` for the packaged run. Invoke
`demo.nativejar.BatchBench <size> 10000` with the corresponding classpath.
The packaged classpath launch also needs `--enable-native-access=ALL-UNNAMED`.
For the isolated Rust variants, build with `benchmarks/native-kernel/run.ps1`
and pass the same size and iteration count to both Rust executables under
`build/native-kernel/`.

## Packaged scalar dispatch, 2026-12-05

On Windows x86-64 with Temurin 25.0.3+9, `ScalarBench` called the same source
method `Arithmetic.add` with changing arguments. Three processes per variant,
five warmup and seven timed batches of two million calls, `-Xbatch`.
All sampled checksums matched. Timing excludes native library extraction,
linkage and initial Java class initialization.

| Path | Median ns/call | Min–max ns/call |
|---|---:|---:|
| Plain javac/JVM arithmetic | 0.358 | 0.348–0.542 |
| Packaged native dispatch through FFM | 3.533 | 3.321–3.800 |
| Explicit JVM fallback on simulated missing target | 0.387 | 0.316–0.598 |

A single native addition did not amortize the FFM boundary. The result favors
grouping substantial work per native call and retaining trivial arithmetic in
the JVM. The fallback ranges overlap the plain JVM ranges. The kernel and
array-boundary measurements below use different operations and should be
considered separately.
[Raw samples](../benchmarks/results/2026-12-05/native-jar-scalar.json)

## Checked Java-to-native array boundary, 2026-12-05

AMD Ryzen 9 7940HS, Windows x64, Temurin 25.0.3+9, pinned rustc 1.91.0.
The Java harness updates one element and sums 16,384 integers per call. Each
case ran in three processes, with five batches of 10,000 warmup calls and seven
timed batches per process. All paths matched the same checksum sequence across
all measured batches. JVM and FFM paths used `-Xbatch` and JVM verification.

| Path | Median ns/element | Min–max ns/element | Median setup ms | Median final cleanup ms |
|---|---:|---:|---:|---:|
| Java heap array, JVM sum | 0.220 | 0.200–0.282 | 1.449 | 0.001 |
| Allocate, copy, invoke native, and close every call | 0.132 | 0.118–0.280 | 157.500 | 0.244 |
| Reuse native buffer, copy and invoke each call | 0.100 | 0.084–0.240 | 171.662 | 0.517 |
| Java initializes native-owned buffer, invoke without copying | 0.032 | 0.030–0.122 | 180.695 | 0.353 |

The timed copy-each path includes scratch allocation, the array copy, native
invocation, and closing the scratch allocation. Reused buffers include only
per-call work in these timings. Setup includes Java-side data initialization
and, on native paths, cold FFM linkage and library loading. Final cleanup
includes releasing persistent native resources. Zero-copy here means a
Java-accessible native allocation with no heap-array shadow and no per-call
copy. Each native call is synchronous and thread-confined. Small arrays, other
workloads, sharing, and application startup need separate measurements. The
observed ranges include slow samples in both copied modes.

[Raw per-fork samples](../benchmarks/results/2026-12-05/native-array-boundary.json) ·
[Reproduce the experiment](NATIVE-BACKEND-EXPERIMENT.md#reproduce)

## Java-to-Rust sum kernel, 2026-12-05

A Java enhanced-for sum translated to Rust and compiled by rustc 1.91.0
(`f8297e351`, LLVM 21.1.2) was compared with the same Java source on HotSpot
and a handwritten Rust wrapping fold. AMD Ryzen 9 7940HS, Windows x64,
Temurin 25.0.3+9. Both Rust versions used `-O -C codegen-units=1`, the default
target CPU, and a non-inlined kernel. Java ran with `-Xbatch`, both with and
without a `dontinline` directive for the kernel.

Each process warmed up with five batches, then timed seven batches of 10,000
calls over 16,384 integers, updating one element before each call. Three
processes per variant. Every sample's checksum sequence matched across all runs.
The Rust programs consumed Rust-owned vectors. The experiment does not time
Java-to-native array transfer, startup, or native boundary overhead.

| Build and execution | Median ns/element | Min–max across 21 samples |
|---|---:|---:|
| Java, inlining allowed | 0.209 | 0.199–0.234 |
| Java, sum kept out of line | 0.206 | 0.198–0.218 |
| Generated Rust | 0.026 | 0.026–0.031 |
| Handwritten Rust | 0.026 | 0.025–0.036 |

The two Rust kernels both used packed `paddd` with two SIMD accumulators and
eight integers per vector-loop iteration. Their prologues and residual loops
differed. The decoded HotSpot C2 out-of-line kernel used an unrolled series of
scalar integer adds. This is a plausible explanation for the kernel gap in
this run. The measured workload was small and had repeated accesses to a
single array. It establishes no application-level speedup or cross-platform
ranking. The generated scalar C ABI was exercised from Java through FFM
separately, with identical values at the tested signed overflow boundaries.

[Raw timings](../benchmarks/results/2026-12-05/native-kernel.json) ·
[Script and code inspection](NATIVE-BACKEND-EXPERIMENT.md#reproduce)

## Local integer result scalar replacement, 2026-12-05

Compiled `LocalResult.calculate(int)` from identical Java source using ordinary
javac output and `scalar-replace-int-results`. `javap` showed the optimized body
contains four JVM instructions and no boxing, result construction, or type
branch. Temurin 25.0.3+9 on Windows x64, target 21, three fresh JVMs per cell,
five one-million-call warmup batches and one one-million-call measured batch.
All runs under `-Xverify:all` produced checksum `3359704641`.

| JVM mode | javac allocation | RJC allocation |
|---|---:|---:|
| Interpreter, `-Xint` | 32.000 B/call | 0 B/call |
| Default warmed compilation, `-Xbatch` | 0 B/call | 0 B/call |
| Warmed compilation with `Result.ok` inlining disabled | 32.000 B/call | 0 B/call |

The no-inline case is a diagnostic configuration shared by both variants.
Default warmed HotSpot already removed the allocations in this fixture.
The measurement does not cover elapsed time. The third case isolates what
happens when the factory is deliberately kept out of the caller's JIT body.

```powershell
$runtime = 'runtime/build/classes/java/main'
foreach ($mode in @('off', 'scalar-replace-int-results')) {
    .\gradlew.bat :compiler:rjc '-PrjcCommand=compile' '-PrjcSource=examples/results/LocalResult.java' "-PrjcOptimization=$mode" "-PrjcOutput=build/local-result-$mode" '-PrjcTarget=21'
    javap -c -cp "build/local-result-$mode" LocalResult
}
javac --release 21 -cp build/local-result-off -d build/local-result-probe benchmarks/LocalResultAllocationProbe.java
foreach ($flags in @('-Xint', '-Xbatch', '-Xbatch -XX:CompileCommand=dontinline,dev.rjc.runtime.Result::ok')) {
    foreach ($mode in @('off', 'scalar-replace-int-results')) {
        1..3 | ForEach-Object {
            & java ($flags -split ' ') -Xverify:all -cp "build/local-result-probe;build/local-result-$mode;$runtime" LocalResultAllocationProbe
        }
    }
}
```

## Escaping outcome representation, 2026-12-05

`OutcomeAllocationProbe` processes one million alternating successes and errors.
The four JVM variants publish each outcome through a volatile reference to force
it to escape, then match it and accumulate a checksum. Success values start above
the default integer cache. Temurin 25.0.3+9 on Windows x64, target 21, three fresh
JVMs per cell, five warmup batches and one measured batch per JVM. All runs
reported checksum `250499500000`.

| JVM mode | Java record with `int` | Java record with `Integer` | RJC generic `Result<Integer, Failure>` | RJC `IntResult<Failure>` |
|---|---:|---:|---:|---:|
| `-Xint` | 16 B/op | 24 B/op | 24 B/op | 16 B/op |
| `-Xbatch` | 16 B/op | 24 B/op | 24 B/op | 16 B/op |

The 8 B/op aggregate difference tracks boxing on the success half of this workload.
The boxed Java control and generic RJC representation allocated the same amount.
The new primitive RJC variant matched the primitive Java control in both modes.
`javap` on the updated `Division` shows `IntResult.ok:(I)` and the integer payload
accessor `IntResult.Ok.value:()I`. Managed record allocation remains on this
escaping path.

The pinned rustc 1.91.0 x86-64 MSVC build of `OutcomeLayoutProbe.rs` produced the
same checksum and reported inline sizes of 8 bytes for `Result<i32, Failure>`,
8 for `Option<i32>`, and 4 for `Option<NonZeroI32>`. Inline layout sizes and JVM
heap allocation counters measure different quantities. The Rust probe does not
reproduce publication through a Java object reference. These are allocation and
layout observations, and timing remains unmeasured.

```powershell
.\gradlew.bat :runtime:classes
$runtime = 'runtime/build/classes/java/main'
javac --release 21 -cp $runtime -d build/outcome-allocation-probe benchmarks/OutcomeAllocationProbe.java
foreach ($vm in @('-Xint', '-Xbatch')) {
    foreach ($variant in @('java', 'java-boxed', 'rjc', 'rjc-int')) {
        1..3 | ForEach-Object { & java $vm -cp "build/outcome-allocation-probe;$runtime" OutcomeAllocationProbe $variant }
    }
}
$rust = 'build/upstream-rust-toolchain/rustup/toolchains/1.91.0-x86_64-pc-windows-msvc/bin/rustc.exe'
& $rust -O benchmarks/OutcomeLayoutProbe.rs -o build/outcome-layout.exe
& ./build/outcome-layout.exe
```

## Local int array scalar replacement, 2026-12-05

Measured the same `Calculator.calculate(int)` source with javac output and the
RJC transform. Temurin 25.0.3+9 on Windows, JVM class-file target 17, one thread,
three separate JVMs per variant and mode. Each JVM executed five one-million-call
warmup batches and one one-million-call measured batch with varied integers.
The HotSpot `ThreadMXBean` counter measures bytes allocated by the benchmark
thread. Every measured batch returned checksum `3359704641`.

| JVM flags | javac B/call | RJC B/call |
|---|---:|---:|
| `-Xint` | 32.000 | 0.000 |
| `-Xbatch` | 0.000 | 0.000 |
| `-Xbatch -XX:-DoEscapeAnalysis` | 0.000 | 0.000 |

All three runs in each cell agreed. `javap` shows that RJC removes `newarray`,
`iaload`, and `iastore` from `calculate`. Warmed HotSpot showed no allocation
advantage even when `DoEscapeAnalysis` was disabled. The run did not inspect
machine code or isolate the HotSpot phase responsible. It measured allocations.

Reproduce from a fresh pair of output directories:

```powershell
$baseline = 'build/scalar-probe-baseline'
$optimized = 'build/scalar-probe-optimized'
.\gradlew.bat :compiler:rjc '-PrjcCommand=compile' '-PrjcSource=examples/optimization/Calculator.java' "-PrjcOutput=$baseline" '-PrjcTarget=17'
.\gradlew.bat :compiler:rjc '-PrjcCommand=compile' '-PrjcSource=examples/optimization/Calculator.java' "-PrjcOutput=$optimized" '-PrjcTarget=17' '-PrjcOptimization=scalar-replace-int-arrays'
javap -c -cp $baseline Calculator
javap -c -cp $optimized Calculator
javac -cp $baseline -d build/scalar-probe-harness benchmarks/ScalarArrayAllocationProbe.java
foreach ($flags in @('-Xint', '-Xbatch', '-Xbatch -XX:-DoEscapeAnalysis')) {
    foreach ($variant in @($baseline, $optimized)) {
        "$flags $variant"
        1..3 | ForEach-Object {
            & java ($flags -split ' ') -cp "build/scalar-probe-harness;$variant" ScalarArrayAllocationProbe
        }
    }
}
```

## Checked ownership handle, 2026-12-05

`RjcBufferBenchmark` compares changing read-modify-write operations on a reused
256-int Java array, `RjcBuffer`, and `RjcOwnedBuffer`. A separate case creates
and closes an exclusive view around each access; `moveOwner` repeatedly moves the
handle, stores the new handle in JMH state and returns it. The move and borrow
operations have no equivalent Java-array comparison in this run. Setup and final
cleanup are outside the timed methods.

JMH 1.37, Temurin JDK 22.0.2, one thread, one fork, two 1-second warmups,
three 1-second measurements, average-time mode, GC profiler enabled. Lower is
better; this is a short exploratory run on the machine described below.

| Operation | Average time | GC profiler allocation |
|---|---:|---:|
| Java array read-modify-write | 0.737 ns/op | approximately 0 B/op |
| `RjcBuffer` read-modify-write | 2.255 ns/op | approximately 0 B/op |
| `RjcOwnedBuffer` read-modify-write | 2.750 ns/op | approximately 0 B/op |
| Owned buffer borrow, read-modify-write, close | 3.381 ns/op | 0.024 B/op observed |
| Owned buffer move | 2.714 ns/op | 24.000 B/op observed |

The checked-owner timing had a 99.9% interval of 0.273–5.227 ns/op with only
three samples, so its difference from the underlying buffer is not established.
The move result includes a new handle stored in benchmark state and measured
garbage collection; it is not a comparison with Rust's compile-time move. The
borrow result is specific to this JIT and benchmark; generated code was not
inspected, and it does not establish that borrowing is allocation-free generally.
The Java array is heap storage and the buffers use native storage, so their
lifetime and allocation semantics differ. No multi-fork stability, native-memory
profile or application-level performance was measured.

Raw measurements: [owned-buffer JMH JSON](../benchmarks/results/2026-12-05/owned-buffer-jmh.json).
Reproduce from the repository root with:

```powershell
.\gradlew.bat :benchmarks:jmh '-PjmhArgs=dev.rjc.benchmarks.RjcBufferBenchmark.* -bm avgt -tu ns -f 1 -wi 2 -w 1s -i 3 -r 1s -prof gc -rf json -rff results/2026-12-05/owned-buffer-jmh.json'
```

## Growable integer vector, 2026-12-05

Removed 2026-12-07 (D-2026-12-07-07): `RjcIntVector`, its tests, example and benchmark are deleted; `dev.rjc.rust.VecI32` and the generated slices replace it. These results can no longer be reproduced from this revision; the Rust side still can.

`RjcIntVector` adapts Rust's amortized growth strategy to checked FFM storage.
The workload appends 256 changing `int` values and sums them. The reuse case
retains capacity across invocations; the growth case starts empty and includes
the RJC vector's explicit close and Rust vector destruction. Java arrays rely on
garbage collection, so cleanup semantics and allocation placement differ.

Windows 10.0.26200, AMD64 Family 25 Model 116, 16 logical processors. JMH 1.37
used Temurin JDK 22.0.2, one thread, one fork, 2 × 1-second warmup and 3 ×
1-second measurement iterations. Criterion 0.8.2 used Rust 1.94.1, 2-second
warmup, about 3 seconds of measurement and 20 samples. One operation is one batch
of 256 appends and a sum; lower times are better.

| Workload | Harness | Estimate |
|---|---|---:|
| Java array, reused | JMH | 98.0 ns/batch |
| RJC vector, reused | JMH | 188.9 ns/batch |
| Java array, grow | JMH | 246.0 ns/batch |
| RJC vector, grow and close | JMH | 1,524.8 ns/batch |
| Rust `Vec`, reused | Criterion | 163.1 ns/batch |
| Rust `Vec`, grow and drop | Criterion | 596.5 ns/batch |

These short exploratory runs show the RJC vector behind the Java array in this
fixture. The JMH error ranges, especially for growth, are wide; more forks and
warmup are needed. JMH and Criterion use different harnesses, so their values are
not a controlled cross-language ranking. We did not inspect generated code, profile
allocations, measure GC or native memory, or pin the machine's power and background
load. The tests verify correctness separately; no speedup is claimed.
The JMH numbers above were rerun after adding vector borrow checks, but the
workloads do not create slices or measure split operations. Earlier JMH files
below predate those checks and should not be treated as current measurements.

A separate bulk-copy workload changes one input element, copies 256 integers and
sums them. In another short run with the same JMH settings, Java array copy
measured 76.3 ns/batch and RJC `extendFrom` measured 79.5 ns/batch. Criterion's
Rust `extend_from_slice` workload measured 26.5 ns/batch. The three-sample JMH
error intervals were wider than the estimates, and JMH and Criterion are different
harnesses; these results do not establish parity or a cross-language ranking.
Generated code and wrapper allocations were not inspected.

Raw results: [JMH after borrow checks](../benchmarks/results/2026-12-05/vector-jmh-borrows.json),
[earlier JMH reuse and growth](../benchmarks/results/2026-12-05/vector-jmh-growth.json),
[earlier JMH reuse run](../benchmarks/results/2026-12-05/vector-jmh.json),
[Rust reuse repeat](../benchmarks/results/2026-12-05/vector-rust-reuse-repeat/),
[Rust initial reuse](../benchmarks/results/2026-12-05/vector-rust/), and
[Rust growth](../benchmarks/results/2026-12-05/vector-rust-growth/). Bulk-copy raw
data: [JMH](../benchmarks/results/2026-12-05/vector-jmh-bulk.json) and
[Rust](../benchmarks/results/2026-12-05/vector-rust-bulk/).

Reproduce the Java run with `:benchmarks:jmh` and `jmhArgs` selecting
`RjcIntVectorBenchmark`; run the Rust side with `cargo bench --locked --manifest-path
benchmarks/rust/Cargo.toml --bench vector`. Use the same warmup and sample settings
above when comparing a repeat.

Date: 2026-12-04. These are first-run diagnostics, not performance claims or a
Stage 5 acceptance result.

These measurements predate the runtime's shared/exclusive borrow checks and must
not be treated as measurements of the current buffer implementation.

## Workload and method

The workload repeatedly increments one of 256 `i32` slots, selected by a rotating
index. Java and Rust paths reuse a primitive array/vector. The RJC path uses a
reused FFM-backed `RjcBuffer`, whose reads and writes retain its open-state and
segment bounds checks. Setup and cleanup happen outside the timed methods. Java
returns each result to JMH's blackhole; Rust passes each result through
`std::hint::black_box`.

An earlier fixture wrote the constant `42` and immediately read the same slot. Its
results were discarded because either compiler could fold that pair away. The
current workload changes values and indices; generated-code inspection remains
necessary before drawing stronger conclusions.

## Build and gate time, large generated source (2026-12-15)

One run each on the development machine (16 logical processors, 15 GB, Windows 11, rustc 1.94.1),
with other work on it; wall time. Not a benchmark of generated code.

| Measured | Before | After |
|---|---|---|
| rustc, baseline library of RustIntegers (7,915 exports) | 59.9 s (59.4 s of processor time) | 16.0 s |
| Packaging RustIntegers, both libraries | 148.9 s | 50 s |
| `rjcVerifyLocal` | 627 s (one failing example) | 181 s; 177 s with `-PrjcLibraryCache=off` |

Negative results for the same library: 64 code generation units 65.8 s, no local ThinLTO 51.4 s,
no warnings 68.3 s; modules without `#[inline]` on `__rjc_guard` 42.8 to 47.3 s. Moving the function
bodies into the modules too gave 14.0 s and was not kept: 2 s for a more involved division.
The speed of the divided library's functions was not measured.

## Environment

- Windows `10.0.26200.0`, AMD64 Family 25 Model 116, 16 logical processors; the
  exact CPU model was unavailable to the test process.
- Java: Temurin 22.0.2+9, OpenJDK 64-Bit Server VM.
- JMH: 1.37; one thread, one fork, 3 x 1-second warmup iterations, 5 x 1-second
  measurement iterations.
- Rust: Criterion 0.8.2; 100 samples, 3-second warmup, about 5 seconds of
  measurement. Both Rust 1.94.1 and the pinned Rust 1.91.0 toolchain were run.
- No profiler, allocation recorder, or hardware performance counters were used.

## Results

| Harness / compiler | Workload | Estimate | Reported interval |
|---|---|---:|---:|
| JMH / JDK 22, run A | Java array RMW | 856,522,641 ops/s | 801,395,984–911,649,299 (99.9%) |
| JMH / JDK 22, run A | RJC FFM buffer RMW | 362,684,433 ops/s | 332,790,849–392,578,018 (99.9%) |
| JMH / JDK 22, run B | Java array RMW | 1,332,202,537 ops/s | 1,328,301,410–1,336,103,664 (99.9%) |
| JMH / JDK 22, run B | RJC FFM buffer RMW | 566,567,776 ops/s | 556,730,978–576,404,574 (99.9%) |
| Criterion / Rust 1.94.1 | Rust vector RMW | 707.17 ps/op | 697.04–720.28 ps/op |
| Criterion / Rust 1.91.0 | Rust vector RMW | 664.98 ps/op | 659.85–670.68 ps/op |

Both JMH runs show lower throughput for the FFM wrapper than for the Java array
in this specific fixture. The absolute JMH rates changed by roughly one third
between runs, while the relative gap stayed near 2.4x. This run-to-run movement
is too large for a stable conclusion. The Criterion runs used different Rust
compiler versions; their difference is not a controlled compiler comparison.
Criterion's reported change between those runs must not be read as evidence of a
Rust speed improvement.

JMH and Criterion use different harnesses and optimize under different rules, so
their numbers are not compared across languages. The fixture also does not measure
allocation, cleanup cost, memory footprint, contention, cold startup, or application
workloads. No performance improvement is established.

## Ordinary Java as native code (2026-12-31)

`python benchmarks/everyday/measure.py` runs the same source as plain Java and as native code, in turns, three new JVMs each. A value is the median of the three runs' medians (41 calls after 0.7 s of warm-up).
One laptop (Ryzen 9 7940HS, Windows 11, JDK 25.0.3, rustc 1.94.1) with an IDE open, so small differences mean nothing. Both sides gave the same results.

| Work | Java, us | Native, us | Native is |
| --- | ---: | ---: | --- |
| sorting records | 9783 | 1101 | 8.9x faster |
| counting in a map | 3304 | 1464 | 2.3x faster |
| loop over an array | 300 | 202 | 1.5x faster |
| map of lists | 3914 | 4300 | about the same |
| building text | 1672 | 2306 | 1.4x slower |
| stream over a list | 1628 | 4243 | 2.6x slower |
| list to Java | 399 | 1407 | 3.5x slower |
| functions kept in a list | 4080 | 27434 | 6.7x slower |
| objects with methods | 3685 | 24715 | 6.7x slower |
| tree of small objects | 2912 | 21116 | 7.3x slower |
| list from Java | 136 | 2212 | 16x slower |

The generated Rust shows why objects are slow: every call that gets an object raises and lowers an atomic counter, and every read of a reference field takes a lock. `benchmarks/everyday/counters` has the same two
pieces of work as small Rust programs, with the counters as now (`Arc`, `RwLock`), lent to calls, single-thread (`Rc`, `RefCell`), and both. Two runs, us:

| Form | objects | tree |
| --- | --- | --- |
| as now | 33939, 33396 | 23081, 23935 |
| lent to calls | 16402, 7715 | 31378, 19678 |
| single-thread | 9160, 8232 | 12408, 9467 |
| single-thread and lent | 5464, 5474 | 12017, 9894 |

So single-thread counters that are lent may make objects about 6x and trees about 2x faster. That is an expectation from these programs, not a result of RJC; trees would still be slower than in Java. It is safe only where
no other thread can reach the objects: rustc refuses `Rc` in statics and threads, but native objects that several Java threads call need a check by RJC.

### After single-thread counters and lending (2026-12-31)

The same program after D-2026-12-31-14, three runs, on the same laptop. Java was also faster in this run, for an unknown reason (the load of the computer changes), so compare the last column with "Before", not the times with the table above.

| Work | Java, us | Native, us | Native is | Before |
| --- | ---: | ---: | --- | --- |
| sorting records | 5962 | 786 | 7.6x faster | 8.9x faster |
| counting in a map | 2298 | 611 | 3.8x faster | 2.3x faster |
| map of lists | 2696 | 1285 | 2.1x faster | about the same |
| loop over an array | 171 | 96 | 1.8x faster | 1.5x faster |
| stream over a list | 1328 | 932 | 1.4x faster | 2.6x slower |
| functions kept in a list | 2918 | 2793 | about the same | 6.7x slower |
| building text | 1284 | 1750 | 1.4x slower | 1.4x slower |
| list to Java | 378 | 570 | 1.5x slower | 3.5x slower |
| objects with methods | 1881 | 3132 | 1.7x slower | 6.7x slower |
| tree of small objects | 1643 | 5123 | 3.1x slower | 7.3x slower |
| list from Java | 94 | 677 | 7.2x slower | 16x slower |

Trees stay slow because each step to a child counts, and each node is freed by itself. A program that keeps objects in a static field or in a native object has the thread-safe counters and does not get all of this.

## Raw data

- [JMH run A JSON](../benchmarks/results/2026-12-04/jmh.json)
- [JMH run B JSON](../benchmarks/results/2026-12-04/jmh-repeat.json)
- [Criterion Rust 1.94.1 raw estimates and samples](../benchmarks/results/2026-12-04/criterion-rust-1.94.1/)
- [Criterion Rust 1.91.0 raw estimates and samples](../benchmarks/results/2026-12-04/criterion-rust-1.91.0/)

## Next benchmark work

Pin the CPU power plan and background load; run more forks and longer iterations;
inspect generated code; profile allocation and native memory; and compare equivalent
operations with deliberate control of bounds-check and wrapper costs. Preserve noisy
and negative runs alongside later results.
