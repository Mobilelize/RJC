# Native JAR distribution experiment

## Build and run

The selected input is an ordinary Java class. A separate Gradle setting chooses
the source to lower. This slice supports all Java primitive value types in
static methods, and arrays of numbers and `char`. They can call verified
acyclic helpers in the selected class or in sources listed in
`rjcNativeHelpers`. Application code calls the
class normally. The generated facade keeps the public Java signatures and
dispatches to a generated FFM companion. The authored files remain available to
ordinary javac.

The primitive family includes arithmetic and conversions, comparisons,
bitwise and boolean operations, plus selected primitive-local assignments,
branches and loops. General scalar signatures use 64-bit carriers, including
raw bits for floating-point values. Fallible arithmetic adds a status to the
return layout. A fault comes back as a `JavaFault` in that status, and the
binding throws the Java exception from it; the Java body is not run again
(D-2026-12-07, typed faults). Total two-`int` kernels keep the compact ABI. Scalar exports accept up
to 125 parameters because the checked FFM adapter also needs slots for the
callee address and aggregate return buffer.

`PrimitiveFamily.java` and `PrimitiveFamilyApp.java` demonstrate the ABI and
compare plain Java and packaged execution at boundary values and seeded inputs.
The class-wide source can be packaged with the following command.

```powershell
.\gradlew.bat :compiler:packageNativeJar `
  '-PrjcNativeSource=examples/native-jar/demo/nativejar/PrimitiveFamily.java' `
  '-PrjcJvmSources=examples/native-jar/demo/nativejar/PrimitiveFamilyApp.java' `
  '-PrjcNativeMain=demo.nativejar.PrimitiveFamilyApp'
java -Xverify:all -jar build/rjc/PrimitiveFamily.jar
```

The packager can also place a Java-authored `new int[length]` inside a native
region. `Arithmetic.calculate(int)` fills the array and borrows it to
`BatchMath.calculate`, while `Arithmetic.zeroed(int)` observes zero
initialization. The facade sends only the length across FFM. A negative length
throws `NegativeArraySizeException`. A request over the native memory budget
(`rjc.native.memoryBudgetBytes`, default 64 MiB) or a failed reservation
throws `OutOfMemoryError`. The authored Java allocation never runs instead.
Successful placement consumes native memory.

For a fresh primitive array sized by the entry's int parameter, native
compilation also supports dynamic element reads and writes, compound
assignment, statement increments, and array length inside primitive
control flow. The array stays in its region. A checked bounds or
arithmetic fault releases the native array and returns a typed fault;
the generated binding throws the Java exception with the JVM's message. The payload guard scales with the
primitive element width.

An internal helper can take one array alongside primitive arguments.
Checked indexing and length require a stable borrow from native-owned
storage. Fully initialized record arrays can supply indexed field reads.
The compiler follows array-forwarding calls and rejects a copied JVM
entry that can reach a stable-only helper. Such a Java caller can stay
managed when a different entry is opted into native compilation.

```powershell
.\gradlew.bat :compiler:packageNativeJar `
  '-PrjcNativeSource=examples/native-jar/demo/nativejar/Arithmetic.java' `
  '-PrjcNativeHelpers=examples/native-jar/demo/nativejar/BatchMath.java,examples/native-jar/demo/nativejar/Point.java,examples/native-jar/demo/nativejar/TaggedPoint.java' `
  '-PrjcJvmSources=examples/native-jar/demo/nativejar/App.java' `
  '-PrjcNativeMain=demo.nativejar.App'
java -Xverify:all -jar build/rjc/Arithmetic.jar
```

List multiple helper files with commas. Only public methods
of the primary class get a JVM binding. Helper classes are packaged with their
native method bodies replaced by a throwing stub; `@Jvm` methods keep their bodies.
Helpers participating in the native slice are plain classes without fields,
static initializers, or inheritance, enrolled top-level records, or classes
that implement `NativeObject`, with the same rules as in the primary source
(D-2026-12-08; see **Classes** below).

### Mix JVM and native methods in one source

Methods are native by default. `MixedBoundary.apply` is marked
`@dev.rjc.runtime.Jvm`: it reads an `AtomicInteger` on the JVM, calls the
native `calculate(int, int)` through its binding, and writes the result on
the JVM. The file also compiles and runs with javac alone when the RJC
runtime classes are on the class path.

```powershell
.\gradlew.bat :compiler:packageNativeJar `
  '-PrjcNativeSource=examples/native-jar/demo/nativejar/MixedBoundary.java' `
  '-PrjcJvmSources=examples/native-jar/demo/nativejar/MixedBoundaryApp.java' `
  '-PrjcNativeMain=demo.nativejar.MixedBoundaryApp' `
  '-PrjcConfig=examples/native-jar/rjc.toml'
java -Xverify:all -jar build/rjc/MixedBoundary.jar
```

A method without `@Jvm` that the native compiler cannot lower stops the
build. `rjcJvmSources` supplies ordinary Java types for attribution and
packaging; they are checked so that they call native code only through a
binding. Cross-class native helpers still require `rjcNativeHelpers`. A
primary source with a `@Jvm` method may use ordinary type imports. Static
imports and imports using the generated binding name are rejected. The
primary class still requires the existing shape without fields, nested
classes, initializers, or inheritance. `rjcConfig` is optional; the file is
validated and cannot relax the policy.

See [Java–RJC interoperability](JAVA-NATIVE-INTEROP.md) for the boundary
contracts and the staged design.

### Profile-guided builds

rustc can build the library with a profile of real runs: LLVM then lays out branches, inlines and unrolls by what happened. Three
steps, with `llvm-profdata` from `rustup component add llvm-tools`:

```text
gradlew :compiler:packageNativeJar ... -PrjcProfileGenerate=build/profiles     # a training JAR
java -jar build/rjc/App.jar <typical work>                                     # writes build/profiles/*.profraw
llvm-profdata merge -o app.profdata build/profiles/*.profraw
gradlew :compiler:packageNativeJar ... -PrjcProfileUse=app.profdata            # the JAR to ship
```

The packager options are `--profile-generate=<folder>` and `--profile-use=<file>`. The training JAR is for training only: its
library counts and writes files. Guarantees are checked on the code without counters, as for any build; an optimized-stage
guarantee is checked on the code built with the profile. A profile from older source is used where it still fits, and the
result is the same either way, only the speed differs. Measured on the spark demo: 4 to 11 percent faster
([benchmark](BENCHMARK-RESULTS.md#profile-guided-build-2026-12-22)).

### Arrays from Java

A native method takes Java's arrays as they are:

```java
public static void add(int[] to, int[] from) {
    for (int i = 0; i < from.length; i++) to[i] += from[i];
}
```

Java calls `Fast.add(a, b)` and sees what was written. A short array is not copied; a long one is, or is lent when that is
faster. Two rules come from Rust: an array that the method writes is given only once (`add(a, a)` throws
`IllegalArgumentException`), and the method neither keeps nor returns the array itself: use `values.clone()`. No other thread
may write the array during the call. For a part of an array, or Rust's own functions, take a slice such as `SliceI32`; for arrays of
records, a `SharedArray`. `boolean[]`, `int[][]` and constructors with arrays are not supported yet.

### Slices of one length

`@SameLength` names slice parameters that have the same number of elements:

```java
@SameLength({"weights", "values"})
public static long weighted(SliceI32 weights, SliceI32 values) {
    long sum = 0;
    for (long i = 0; i < weights.len(); i++) sum += (long) weights.index(i) * values.index(i);
    return sum;
}
```

The native function compares the lengths once where it starts, for every caller: the JVM on
either boundary and other native methods. Different lengths fail there with `dev.rjc.rust.Panic`,
as Rust's `assert_eq!` does. After the comparison LLVM removes the bounds checks of the other
slices. On the JVM the annotation does nothing. The same array may be passed twice, under the
rule that a slice native code writes overlaps no other. Use a `long` counter, as the length is:
with an `int` counter the check on the first slice stays, because the counter could wrap.
Measured: no faster on the loops tried, because LLVM already tests the lengths before a loop
and vectorizes it ([benchmark](BENCHMARK-RESULTS.md#samelength-2026-12-22)).

### Native record layouts

`Arithmetic.pointValue` lowers a local record to a Rust struct.
`Arithmetic.recordBatch` lowers a fully filled `Point[]` to a contiguous
Rust vector. The compiler verifies that the records are constructed before
any read and used only through default accessors. The array's payload
counts against the admission budget below.
`Arithmetic.nestedRecordBatch` additionally fills each slot with a fresh
`TaggedPoint` containing a fresh `Point`. Nested fields stay within the
region and use the same construction and projection as local records.

`-Drjc.native.memoryBudgetBytes=<bytes>` controls total in-flight payload
admission for compiler-placed arrays in the loaded runtime. The default
is 64 MiB. A denied request throws `OutOfMemoryError`. The budget covers
requested payload bytes and is scoped to the defining runtime class loader.
Allocator overhead, other native allocations and process RSS are outside
this counter. `NativeMemoryBudget.snapshot()` reports current and peak
admission, admitted calls, and rejected calls.

`rjcNativeSource` may be a Rust file: Java then calls its public functions as those of a class
(see [RUST-FILES-PLAN](RUST-FILES-PLAN.md) and `examples/rust-file`).

The build selects the JVM host's OS and architecture by default. Override with
`-PrjcNativeTargets=<comma-separated-triples>`. Generated Rust, Java bindings,
linker diagnostics, native libraries, and the final JAR live under `build/rjc/`.
The task chooses Rust as every command of RJC does: the executable of `rjcRustc`, else rustup's stable toolchain, else
RJC's own from `rjc install-rust`, which needs no linker of Microsoft. `-PrjcOwnRust=true` takes RJC's own before rustup's. Any stable release from the minimum in
`definitions/toolchain.json` is accepted; pre-release channels are rejected. `-PrjcInstallRust=true` downloads
RJC's own Rust when there is none, and what the systems of `rjcNativeTargets` need (`all` names every one). Normal builds
use what is installed. rustup's Rust needs the linker of the system for that system itself. For
a custom linker, set `RJC_LINKER_<UPPERCASE_TRIPLE_WITH_UNDERSCORES>`.
`RJC_CODEGEN_UNITS=1` compiles a library as one part: longer builds, some loops faster and some slower; measure it.
Provisioning and Gradle offline mode are mutually exclusive.

A JAR with the FFM boundary needs JDK 22 or newer; with the JNI boundary, or both, it
also runs on Java 8, 11, 17 and 21 (see [Platform matrix](#platform-matrix)). It embeds the generated bindings and runtime
helpers, so end users do not need Rust, Gradle, or RJC. For an executable JAR
the manifest opts the unnamed module into restricted native access. When
loading it as a classpath dependency, the launcher's native-access configuration
is the application's responsibility. Minecraft loaders and transformations are
outside this experiment.

### Share memory with native code

Declare the element as a record, and add its source to the native scope as a helper:

```java
public record Body(float x, float y, float speed) {}

public final class Physics {
    public static void step(SharedArray<Body> bodies, float time) {
        for (int i = 0; i < bodies.length(); i++) {
            Body b = bodies.get(i);
            bodies.set(i, new Body(b.x() + b.speed() * time, b.y(), b.speed()));
        }
    }
}
```

```java
try (var bodies = SharedArray.of(Body.class, 100_000)) {
    bodies.set(0, new Body(1, 2, 3));   // Java writes the memory; no native call
    Physics.step(bodies, 0.1f);         // Rust works on the same memory; no copy
    float x = bodies.get(0).x();
}
```

The second argument of `of` is the number of elements, not bytes: 100,000 bodies of 12 bytes
each. Plain numbers need no record: `SharedArray.of(float.class, 100_000)` is a `SharedArray<Float>`.

**Columns.** `SharedColumns<Body>` keeps all x together, then all y, and so on. Make it with
`SharedColumns.of(Body.class, n)` and write the parameter's type as `SharedColumns<Body>`; the loop above stays as it is.
Choose it when loops over many elements use few of their fields, and a `SharedArray` when the program looks up whole
elements or uses most fields ([numbers](BENCHMARK-RESULTS.md#rows-and-columns-2026-12-20)). It has `get`, `set`,
`length`, `split`, `parallel`, `release` and `claim`, and takes records of up to 32 fields.

**Elements with methods.** A `@Columnar` class is an ordinary class instead of a record:

```java
@Columnar
public final class Motion {
    private double x, vx;
    public Motion(double x, double vx) { this.x = x; this.vx = vx; }
    public void advance(double dt) { x += vx * dt; }
    public double x() { return x; }
}

public static void advanceAll(SharedColumns<Motion> all, double dt) {   // native
    all.each(m -> m.advance(dt));
}
```

List its source with the native helpers. `get` gives a copy: call methods on it and `set` it, or use `each`, or `update(id, ...)` of a
store. A method sees its own fields and its arguments only. Native code refuses a second name for an object
(`Motion b = a;`), passing it to a static method and `==`, because Java and Rust would disagree there.

A method may take another object and change both: `a.bounce(b)`. For two elements there is
`all.pair(i, j, (a, b) -> a.bounce(b))`, which refuses `i == j`; a store has `pair(idA, idB, ...)`. See the
[balls](../examples/native-jar/demo/nativejar/records/Balls.java), which keep the first ball in a local while a loop tries the others: that is faster than `pair` there.

**Work on another thread.** `Tasks` lends shared memory to a task and never makes the thread that offers it wait:

```java
var tasks = new Tasks(1, 2);                                        // one thread, at most two tasks waiting
var drawing = tasks.offer(frame, picture, pixels -> sparks.scan(all -> Sparks.draw(all, pixels, 320, 200)), sparks);
if (drawing.refused()) skipped++;                                   // no room: nothing was lent
if (drawing.finished()) show(drawing.take());                       // in a later frame: sparks and picture are back
```

A task that uses what another one wrote comes after it, and enters the queue only when that one is done:

```java
var moved = tasks.offer(frame, sparks, store -> store.scan(all -> Sparks.step(all, time)));
var drawn = tasks.after(moved).offer(frame, picture, pixels -> sparks.scan(all -> Sparks.draw(all, pixels, 320, 200)), sparks);
```

Without `after(moved)` the second offer fails, because `sparks` is with the first task. `drawn.take()` gives both back. If `moved` fails, `drawn` is cancelled.

Tasks that only read the same memory run at the same time; native methods take the view (`SharedColumnsView<Spark>`):

```java
var drawn = tasks.after(moved).reading(sparks).offer(frame, picture, (out, views) -> Sparks.drawSeen(views.of(sparks).columns(), out, 320, 200));
var counted = tasks.after(moved).reading(sparks).offer(frame, above, (out, views) -> Sparks.count(views.of(sparks).columns(), out));
var next = tasks.after(drawn, counted).offer(frame + 1, sparks, store -> store.scan(all -> Sparks.step(all, time)));
```

A value can come later while everything else goes on. Its place exists at once, also in a record:

```java
record Entity(int number, String name, Later<Look> look) {}
var entity = new Entity(7, "stone", tasks.compute(frame, () -> loadLook("stone")));
if (entity.look().ready()) draw(entity.look().get()); else drawPlaceholder();      // never waits
var shown = tasks.after(entity.look()).compute(frame, () -> describe(entity.look().get()));
shown.onFinished(later -> label = later.get());                                  // runs in tasks.runFinished(), on this thread
```

Only values that cannot change are passed: records of numbers, strings, enums and such records. A task can start further tasks with `compute`.
Handing work over costs microseconds, so it pays for work of about 50 µs and more, not for a counter or a field.

Work that may be left out, such as a picture, is offered as `tasks.skippable()`. Memory that must change every turn is marked `tasks.live(sparks)`, and
is then never lent to such work: the offer fails and asks for a copy. Work that must happen cannot come after skippable work. `new Tasks(1, 4, 2)` keeps two of the four
places for work that must happen, so pictures cannot fill them; and waiting must-work runs before waiting pictures. A picture that still waits for the thread can be
taken back with `drawing.withdraw()`, and one of the newest frame offered with the same memory.

When a frame is slow, a task says why: `drawing.report()` prints for example
`task 4537 DONE: waited for no task, for a thread 59.944 ms, ran 0.246 ms on rjc-task-1`. `tasks.totals()` sums all tasks, cheap enough to log every second.

Until `take`, only the task can use `picture` and `sparks`. It pays for work of about 50 microseconds and more. Close `tasks` before the memory it is lent.

**Things that come and go.** A `SharedStore` gives each element an `Id` that stays good wherever the element moves:

```java
try (var bodies = SharedStore.columns(Body.class, 10_000)) {        // or SharedStore.rows
    Id<Body> a = bodies.spawn(new Body(1, 2, 3));
    bodies.scan(all -> Physics.step(all, 0.1f));                    // native: step(SharedColumns<Body>, float)
    float x = bodies.get(a).x();
    bodies.destroy(a);                                              // a now finds nothing, for ever
}
```

That store never has more than 10,000 elements. `SharedStore.columns(Body.class, 1_000, 1_000_000)` starts with room for 1,000 and
grows up to a million; `reserve(n)` makes the room ahead. Old and new memory exist together while it grows, and both count against
`rjc.native.memoryBudgetBytes`.

**Results that are computed again only where something changed.** `trackChunks` gives every chunk of rows a version, which
each write raises; `ChunkResults` keeps one result for each chunk:

```java
bodies.trackChunks(1024);                                           // a power of two
var sums = ChunkResults.columns(bodies, Physics::sumX);
double total = 0;
for (double part : sums.refresh()) total += part;                   // next time only changed chunks run

@Guarantee(profile = Guarantee.Profile.PURE)                        // in the native source
public static double sumX(SharedColumnsView<Body> bodies, int from, int to) { ... }
```

A result is reused only when the build proved the work `PURE`: no input or output, atomic, lock or wait, and arguments native
code can only read. The JAR then lists the method in `META-INF/rjc/pure/<class>`. A lambda, a method on the JVM or a plain JVM run
computes every chunk every time, with the same results (`sums.reuses()` says which). `compute(view)` works from a task's view;
`commit` takes its results only if no chunk it read changed since and the store is the same one, still open: a world loaded again
with equal elements does not take results from the old one. Measured: one changed chunk of 98 takes 2 µs instead of 65 µs;
every chunk changed costs a few percent more than computing them all
([benchmark](BENCHMARK-RESULTS.md#chunk-results-2026-12-22)).

**Some rows only.** A `Selection` holds rows of a store that a native method found once, for other native methods that need
only those:

```java
int found = 0;
try (var view = sparks.view()) {
    found = Sparks.onScreen(view.columns(), left, right, rows);          // native: writes ascending rows into SharedArray<Integer>
}
try (var seen = Selection.rows(sparks, rows, found); var view = sparks.view()) {
    Sparks.drawRows(view.columns(), seen.rows(), seen.count(), pixels);  // native: SharedView<Integer> rows, int count
    Sparks.glowRows(view.columns(), seen.rows(), seen.count());
}
```

`Selection.bits` takes a `SharedArray<Long>` with a bit for each row, `Selection.range` and `Selection.all` a range, and
`Selection.matching` finds rows on the JVM. The rows are checked once, when the selection is made: in range and ascending, with no
bit after the last row. The array is read through a view until `close`, so it is not changed meanwhile and serves the next frame.
Adding or removing an element makes the selection stale, and every later use of it is refused. Changing elements does not:
it lists rows, it does not ask again. Measured on 100,000 sparks drawn 4 times, a selection is 2 to 4 times faster than testing
every spark when 1 to 50 percent are selected. Drawn once, or with everything selected, it is no faster or slower; use
`Selection.all`, a range, then ([benchmark](BENCHMARK-RESULTS.md#selections-2026-12-22)).

**Rows in groups by a key.** `Groups.byKey(selection, keys, keyCount)` puts the selected rows in groups by a key that a native
method wrote for each row (`SharedArray<Integer>`, from 0 up to `keyCount`). A native method then gets `groups.rows()` and
`groups.starts()` and does the work of one key for all its rows. Rows ascend within a group, so results by row keep the store's
order. Like a selection, the groups go stale when an element is added or removed. Measured: not faster than a branch on the key in
each element, in any case tried, so use it where the work of a key needs something once per group, not to save branches
([benchmark](BENCHMARK-RESULTS.md#groups-by-key-2026-12-22)).

**Elements that refer to others.** An element keeps the key of another one in a `long` field, and a scan with two arguments finds it:

```java
long key = store.key(id);                                           // 0 is the key of nobody
store.scan((all, ids) -> Chasers.step(all, ids, 0.1f));             // native: step(SharedColumns<Chaser>, SharedIds<Chaser>, float)

int target = ids.row(c.target());                                   // in native code; -1 if it was destroyed
if (target >= 0) c.follow(all.get(target), time);
```

With several threads, a thread writes only its own part but may read all through a view, here of a copy from before the step:

```java
try (var before = copy.view()) {                                    // native: stepPart(SharedColumnsView<Chaser>, ...)
    all.parallel(8, part -> Chasers.stepPart(before, ids, part, part.start(), 0.1f));
}
```

Keep a key in elements of the store it came from: another store may find an element of its own with it. The whole example is in
[`Chasers`](../examples/native-jar/demo/nativejar/records/Chasers.java).

Native code gets all living elements side by side. During a scan the store refuses `get`, `spawn` and `destroy`; do these
before or after it. `parallel(8, ...)` scans on several threads, and `idAt(row)` tells whose row a native method found. The
order of the rows changes when an element is destroyed. To end many, let a native method write their rows, in ascending order,
into a `SharedArray<Integer>` and call `destroyRows(rows, count)`. When a new element comes for each that goes, as in a fountain,
`replaceRows(rows, count, row -> made)` puts each new one into the row of an old one: no other element moves, and the old ids find
nothing afterwards.

**All of it together:** the [spark fountain](../examples/native-jar/demo/nativejar/sparks/). Build and watch it:

```powershell
.\gradlew.bat :compiler:packageNativeJar `
  "-PrjcRustc=$(rustup which --toolchain stable rustc)" `
  "-PrjcNativeSource=examples/native-jar/demo/nativejar/sparks/Sparks.java" `
  "-PrjcNativeMain=demo.nativejar.sparks.SparksApp" `
  "-PrjcJvmSources=examples/native-jar/demo/nativejar/sparks/SparksApp.java,examples/native-jar/demo/nativejar/sparks/Fountain.java" `
  "-PrjcNativeHelpers=examples/native-jar/demo/nativejar/sparks/Spark.java"
java --enable-native-access=ALL-UNNAMED -jar build/rjc/Sparks.jar window 200000
```

**Where code runs.** A class in the native scope (`-PrjcNativeSource`, here `Physics`) runs as Rust,
except methods marked `@Jvm`. Everything else runs on the JVM, including the second block above.
A native method that RJC cannot compile fails the build; it never becomes Java silently. The
element record is used by both sides.

**For speed:** Java fills the array, calls native code once for the whole array, and reads what it
needs. Do not call native code per element, and do not loop over a large shared array in Java.

**Several threads on one array.** Each thread gets its own part; the parts never overlap:

```java
bodies.parallel(8, part -> Physics.step(part, 0.1f));   // returns when all 8 parts are done
```

`part.start()` is the index of the part's first element in the whole array. Use this for work that
takes one thread longer than about 50 microseconds; below that the threads cost more than they
save. With threads of your own, call `split(n)`; each thread calls `claim()` and `close()` on its
part, and `bodies.claim()` takes the whole array back.

**Many threads read the same array.** A view is the read-only side of an array. A native method
takes it as `SharedView<Body>`. Read the old state, write the new one into a second array:

```java
try (var all = bodies.view()) {
    next.parallel(8, part -> Physics.step(all, part, part.start(), 0.1f));
}
```

Nobody can change `bodies` until the view is closed, so close it after the readers are done.

**Math.** Native code calls `Math.sqrt`, `Math.sin`, `Math.floorMod`, `Integer.bitCount`,
`Float.compare` and most other static methods of `Math` and the number classes, also through
`import static`. Exact methods give the same bits as Java; `sin`, `exp`, `pow` and the like stay
within the error Java allows, and their last bit may differ from the JVM's, as it may between two
JVMs. `Math.random()` is refused: pass the number in.

**Classes.** A class of static methods becomes Rust functions. A class with fields that implements
`NativeObject` becomes a Rust struct with its methods; Rust owns it, and Java calls its methods. A
record is a struct whose values Java and Rust both read directly. Any other class with fields in
the native scope fails the build, and classes outside the scope stay on the JVM.

A public method may take a `String` and return a `String` or an array of primitives; see `describe` and
`energies` of [`Particles`](../examples/native-jar/demo/nativejar/Particles.java).

A method of a `NativeObject` class takes shared arrays, views and records too, so an object can keep
its settings in Rust and work on the game's data in place:

```java
public final class Simulation implements NativeObject {
    private float gravity;
    public Simulation(float gravity) { this.gravity = gravity; }
    public int step(SharedArray<Body> bodies, float time) { ... }
}
```

A shared array has Rust's slice functions: `fill`, `reverse`, `swap`, `rotateLeft`, `rotateRight`,
`copyFromSlice`, `copyWithin` and `sortUnstable` (floats in Rust's total order). Records sort by a
field: `bodies.sortByKey(Body::speed)` or `bodies.sortByKey(b -> b.position().x())`; the sort is
stable, so bodies with the same key keep their order. For more than one key, sort by a comparison:
`bodies.sortBy((a, b) -> Float.compare(a.speed(), b.speed()))`, written as a lambda at the call.

A view (and an array) can be searched: `contains`, `binarySearch` (the result of
`Arrays.binarySearch`), `isSorted`, `startsWith`, `endsWith`, and `partitionPoint(b -> b.speed() < limit)`
to find where bodies sorted by speed reach a limit. Records sorted by a field are searched by it:
`bodies.binarySearchByKey(2f, Body::speed)`. Numbers only, except `partitionPoint` and
`binarySearchByKey`, which take records. In native code they
are Rust's own; on the JVM they give the same result. Where Rust panics they throw
`dev.rjc.rust.Panic`.

A method may read and write the fields of another object of its class, as in Java
(`other.balance -= amount;`). A field that holds a Vec or another object is used through a method.

A native method may also return a record, and an object may keep one in a field:

```java
public static Position centre(SharedArray<Body> bodies) { ... return new Position(x, y, z); }
```

A record that holds a shared array cannot be returned: the array is only lent for the call.

A small record, one whose numbers take at most 64 bits (two floats, an int and a float, four
shorts), comes back in one register and costs about as much as returning a number.

A record can be chosen with `?:`: `return a <= b ? new Pair(a, b) : new Pair(b, a);`, also for a
local, an argument or `bodies.set(i, slow ? stopped : body)`. Only the chosen side runs, as in Java.

As in Rust, an array that the call may write cannot also be passed as another argument, and an object
cannot be passed to its own method: the call throws `IllegalArgumentException`. Two arguments that are
only read may be the same array.

**Whole records.** A native method also takes a record, like a struct in Rust. The record may hold
numbers, other records and shared arrays; its source is a native helper like the element's:

```java
public record World(SharedArray<Body> bodies, SharedArray<Integer> hits, float time) {}

public static void step(World world) { /* world.bodies().get(0), world.time() */ }
```

A record is a fixed value. What native code should change for Java goes into a shared array; for
a single struct that is `SharedArray.of(State.class, 1)`.

One thread holds an array, and one call takes it once. To pass it on, call `release()`, give the
array to the other thread, for example through a queue, and call `claim()` there. `close` frees the memory. For more
than 64 MB in total, start Java with `-Drjc.native.memoryBudgetBytes=<bytes>`. Keep the loop
in native code: a call costs more than a short piece of Java
([numbers](BENCHMARK-RESULTS.md#shared-arrays-2026-12-14)).

**Rust's slice methods on vectors.** A `VecI32` (and the other element types) gives its slice with
`asSlice()` and `asMutSlice()`; their methods are Rust's, and in native code they are Rust's own
calls:

```java
values.asMutSlice().sortByKey(x -> x * x);       // stable, as Rust's sort_by_key
VecI32 copy = values.asSlice().toVec();
VecI32 twice = copy.asSlice().repeat(2);
```

`firstMut()` and the other `&mut` accessors give a `Place` (below).

Functions of `char` and of byte slices that return an iterator return Rust's:

```java
var lower = Char.toLowercase(c);                    // up to three chars: next(), len(), toString()
for (var it = lower.next(); it.isSome(); it = lower.next()) use(it.unwrap());
var chars = Char.decodeUtf16(units.asSlice().iter().copied());
var parts = Iterator.flatten(values.asSlice().windows(2));
```

A small array with a constant length is Rust's `[T; N]` in native code, on the stack:

```java
byte[] bytes = U32.toBeBytes(x);
bytes[0] ^= 1;
int back = U32.fromBeBytes(bytes);
out.extendFromSlice(SliceU8.of(bytes));             // an array as a slice
int[] primes = {2, 3, 5, 7};
for (int prime : primes) sum += prime;
```

An array has at most 4096 bytes and one name: `b = a` fails the build, `b = a.clone()` copies. For
another length use a vector.

A `Place` is Rust's `&mut` to one element. It works the same in native code:

```java
values.asMutSlice().iterMut().forEach(place -> place.set(place.get() * 2));
var halves = values.asMutSlice().splitAtMut(middle);
halves._0().set(0, halves._1().index(0));           // both halves at once
```

In native code rustc checks the borrow: a Place used after its collection changed fails the build.
`filter` and `inspect` do not take the items of `iterMut()`; `peekMut()` and `getDisjointMut()` are for the JVM.

Rust's fixed-size chunks take N as an argument. In native code it must be a constant, because
Rust compiles one function per N:

```java
final long PAIR = 2;
var head = values.asSlice().firstChunk(PAIR);   // Rust's first_chunk::<2>
var tail = values.asSlice().lastChunk(3);       // a literal works too; a variable n is refused
```

## Platform matrix

All six triples appear in pinned rustc's `--print target-list`. This establishes
target recognition. Linux entries select the GNU/glibc ABI. A musl ABI would
need a distinct target selection and compatibility test.
[CI workflow](../.github/workflows/native-jar.yml)

| OS and architecture | Rust target | Library | RJC verification |
|---|---|---|---|
| Windows x86-64 | `x86_64-pc-windows-msvc` | `.dll` | Built and executed on Windows with JDK 22 and 25 |
| Windows ARM64 | `aarch64-pc-windows-msvc` | `.dll` | Configured. Missing Rust std verified locally; ARM64 execution pending |
| Windows x86-64, no Microsoft linker (`-PrjcWindowsParts`) | `x86_64-pc-windows-gnullvm` | `.dll` | Built and executed on Windows, all compiler tests (D-2026-12-26-02) |
| Linux x86-64 | `x86_64-unknown-linux-gnu` | `.so` | Configured. Native CI pending |
| Linux ARM64 | `aarch64-unknown-linux-gnu` | `.so` | Configured. Native CI pending |
| macOS Intel | `x86_64-apple-darwin` | `.dylib` | Configured. Native CI pending |
| macOS Apple Silicon | `aarch64-apple-darwin` | `.dylib` | Configured. Native CI pending |

Each CI job builds and runs its target JAR. The combine job verifies matching
Java entries, source fingerprint, policy and target digests before merging.
The assembler rejects input that declares a native library missing from the
archive before replacing the output JAR.
Run the same assembler independently using
`:compiler:assembleNativeJar -PrjcNativeJars=<comma-separated-target-jars>`.
It writes `build/rjc/combined.jar`. Tests cover different target entries with
archive fixtures, and a real Windows payload was assembled and executed.
The six-target combined binary remains to be verified by CI.
[Rust platform documentation](https://doc.rust-lang.org/rustc/platform-support.html) ·
[GitHub runner labels](https://docs.github.com/en/actions/reference/runners/github-hosted-runners)

## Loading, failure and scope

The loader selects a target from the JVM's OS and architecture and opens the
JAR from the generated class's local code source. In that JAR it verifies
the library against its SHA-256 manifest entry before loading a copy of it.
On Windows that copy stays in the temporary directory as `rjc-kept-<SHA-256>`
for the next run, which checks it again; `-Drjc.native.keepLibrary=false`
turns this off. It is used only where the temporary directory lies in the
user's `LOCALAPPDATA`. Otherwise the copy is in a fresh directory for one run.
Digests check integrity within a trusted JAR.
A generated static binding caches the FFM lookup and downcall handles.
On normal JVM shutdown, a hook closes the shared FFM arena to unload the
library before deleting the temporary file and directory. Abrupt process
termination can leave the extraction behind. Custom and nested archive loaders
are outside this slice.
[JDK symbol lookup and lifetime](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/foreign/SymbolLookup.html)

There is no fallback. A host without a packaged target, a corrupted or
unloadable library, an invalid manifest, or a missing symbol fails when the
binding class initializes, with the cause in the message. A null array
argument throws `NullPointerException` at the binding. For non-null inputs,
the native path makes a confined copy per call, so it requires additional
native memory proportional to array size. Calls on different threads use
separate copies.

This checkpoint selects one entry class and an explicit list of native helper
sources. Package/module policies, floating point,
and `Math.sqrt` remain later work. The existing
explicit array/native-region experiment remains available.

### Gradle plugin

The plugin `dev.rjc` compiles the folder `src/main/rjc`. Nothing has to be set; what can be:

```groovy
rjc {
    javaRelease = 17                              // lowest Java version of the native JAR: 8, 11, 17, 21 or 22; else that of the project's classes
    installJava = true                            // download a Java for the compiler alone when the computer has none of 22 or later
    installRust = true                            // download a Rust for RJC alone when the computer has none
    targets = ['host']                            // systems of the project's JAR: 'all' (default), 'host' or names such as 'x86_64-unknown-linux-gnu'
    config = file('rjc.toml')                     // policy of the native code
    sourceFolder = file('native')
    testSourceFolder = file('nativeTest')         // native code for tests only; else src/test/rjc
    rustc = '/path/to/rustc'
}

dependencies {
    rjcImplementation project(':physics')         // native code calls the native methods of that project directly
}
```

- Every class of the folder is native, and JVM code calls the public static methods of all of them. Native objects, Rust files and sealed interfaces of one project are in one package; other classes may be in others.
- **Systems:** the project's JAR runs on Windows, Linux (glibc 2.17 of 2012 and later) and macOS (10.12, on ARM 11, and later), on x86-64 and ARM64, whichever system builds it. The first such build downloads Rust's parts for the other systems, about 140 MB together, into `~/.rjc/rust`. Running and testing the project builds for this computer only. Crates with C code or with frameworks of Apple cannot be built for another system this way.
- **Tests:** ordinary tests in `src/test/java` call the native methods as they are; `gradle test` builds them first. Native code that only the tests need goes into `src/test/rjc`. It calls the public static methods of `src/main/rjc` directly, and is never in the project's JAR.
- The task `rjcBuild` makes the native code for this computer, `rjcBuildTargets` that of the project's JAR; both are skipped when nothing changed; the build cache and the configuration cache work. A mistake is reported with the file and line in `src/main/rjc`.
- The project's JAR gets the classes, the library, the runtime, and the digests in its manifest. A plugin that packs several JARs into one must keep those manifest sections, or the library is refused when it is loaded.
- **IDE:** the folder is the source set `rjc`. The task `rjcSources` writes the Java classes of the Rust files into `build/generated/sources/rjc`, with their `///` comments as Javadoc; IntelliJ and Eclipse run it when they load the project. After a change of a Rust file's functions run it again or load the project again. `sourcesJar` has these sources too.
- **A newer Rust:** `rustup update` is all; the next build uses it and builds again. Rust 1.91.0 is the oldest one.
- **The project keeps its Java and its Gradle.** The compiler runs in a JVM of its own, only while it builds, on the first of these of Java 22 or later: the project's toolchain, the Java that runs Gradle, the one that RJC downloaded, or another that Gradle finds. Without any, the build says what to do; `installJava = true` lets RJC fetch one into `~/.rjc/java` (about 140 MB, once), which nothing else uses.
- Gradle must run on Java 17 or later. Tested with Gradle 9.9.3 and 8.x, and by hand with 7.6.6. For an older one build the JAR with `rjc build` and use it as a file.

### Starting faster

The JVM can keep its own classes in an archive (Java 13 and later). Make it once, and again after each
change of the JAR or the JVM:

```
java -XX:ArchiveClassesAtExit=app.jsa -jar app.jar
java -XX:SharedArchiveFile=app.jsa -jar app.jar
```

Use `java -Drjc.native.profileStartup=true -jar build/rjc/Arithmetic.jar` to
report loader and binding phase durations to standard error. The extraction
and SHA-256 phases are measured together because verification runs as bytes
are streamed. Measure overall cold latency separately without the phase logs.
