# Task graph: work beside the frame, in a known order

Added 2026-12-21. Part 1 is the working plan. Parts 2 and 3 are the owner's two texts, unchanged but for the level of their
headings. Where they differ, part 1 holds (D-2026-12-21-04 to -11). All six steps are done; other names are provisional.

# Part 1: working plan

**Goal:** a program gives work to other threads, says what each piece needs, and the frame never waits for it. RJC refuses what it cannot
show to be safe. The owner's wish (2026-12-21) is wider than a frame: the whole program goes on, and only the part that needs a result waits for it,
as in ordinary programs with several threads. Not a goal: work that is certain to be done at a given time. No desktop system can promise that.

## Rules

1. **Three separate questions.** What must be done first: a typed input, or a stated order. What may overlap: reads and writes. What happens
   when work is late: a stated choice.
2. **A conflict is not an order.** If one task reads what another writes and no order is stated, the graph is refused. RJC never guesses
   whether the reader wants the old or the new values.
3. **Unknown effects never allow overlap.** A declared access is a limit that is checked, not a proof.
4. **The frame's thread never waits for a task:** not for a result, not for a place in the queue, and it never runs a refused task itself. It
   can still wait for the garbage collector, the driver or the system, and short locks remain, so this is not called wait-free.
5. **A task is not a thread, and a small task does not pay.** Handing over costs the frame 13 to 30 µs, so work under about 50 µs stays where it is.
6. **Ordinary Java is unchanged.** Only what is given to the graph follows these rules. A native kernel stays native or fails the build;
   showing an older result is not a change of backend.

## Already there

| Need | In RJC today |
|---|---|
| Hand memory to one other thread | `release` and `claim` of `SharedArray`, `SharedColumns` and `SharedStore`: one owner, checked |
| Many readers, no writer | `view()`: `SharedView`, `SharedColumnsView`; writing is refused until every view is closed |
| Parts of one array on many threads | `split` and `parallel`; `parallel` waits, so it is for a worker or a program without a frame |
| What native code does | `@Guarantee` and its report ([GUARANTEES](GUARANTEES.md)): `NO_BLOCKING`, `NO_IO`, `NO_LOCKING`, `NO_ALLOCATION` and more |
| A limit on native memory | `rjc.native.memoryBudgetBytes`, 64 MB unless set |

Since steps 2 and 3 also a bounded queue that refuses, results with a version, order between tasks, tasks that read the same
memory at once, values that come later (`Later`), and tasks that start tasks. Each task explains itself (`report`, `totals`).

## Decisions where the two texts differ or leave it open

1. **A library first, no annotations and no inference.** Part 2 has the compiler infer effects through helpers. That needs summaries of
   helper calls ([compiler](map/compiler.md) C22), which do not exist. Until then a task may use only the inputs it is given.
2. **The first job is the drawing of the sparks** (`Sparks.draw`: particles to pixels), as part 3 proposes, and not the movement, armor and animation
   of part 2. It exists, is native, can be checked pixel by pixel, and one frame late does no harm.
3. **Lend first, copy only when the frame needs the data too** (measured in step 1). The frame gives the whole store away and takes it back at the next
   frame: 17 µs at 1,000,000 sparks, where a copy takes 976. The price: if the task is late, the frame cannot move the sparks. Then a program
   skips that step or uses a copy from the start; the task says which.
   **Two sets of columns that change places** are the third way, for elements that neither come nor go. The step writes the next set from a view of the last one. In the
   chasers a copy made the step 1.6 to 2.1 times as long on one thread ([numbers](BENCHMARK-RESULTS.md#elements-that-refer-to-others-2026-12-20)).
4. **No cycles by construction.** A task can only name tasks that were made before it. A check for cycles is needed only if graphs are later
   declared as a whole.
5. **Memory changes hands when a task is accepted.** A refused task leaves its inputs with the caller, unchanged. After a task that failed or was
   cancelled the lender gets everything back; the task itself frees nothing.
6. **One thread for each task.** A task does not call `parallel`: that waits, and uses the pool all of Java shares.
7. **The core knows no Minecraft.** World, entity and render thread are the program's; RJC knows an owner thread and a version number.

## Sketch

~~~java
try (var tasks = new Tasks(2, 8)) {                                   // 2 threads, at most 8 tasks waiting
    var drawing = tasks.offer(frame, spare, pixels -> draw(sparks, pixels), sparks);   // never waits; lends both
    if (drawing.refused()) skipped++;                                 // this thread still holds both
    if (drawing.finished()) shown = drawing.take();                   // in a later frame: both are back
}
~~~

## Steps

1. [x] **Measure before any API** (2026-12-21, [numbers](BENCHMARK-RESULTS.md#drawing-in-the-background-2026-12-21)). It pays at every count, up to 100,000 sparks
   only 0.05 to 0.25 ms a frame, and the slowest frames did not get reliably better. The drawing stays the first job. A plain bounded `ThreadPoolExecutor`: the time to hand a task over and get its result back; `Sparks.draw` and the copy
   it needs at 1,000, 10,000, 100,000 and 1,000,000 sparks. Done when the size is known from which another thread frees time for the frame.
   If the drawing never pays at 100,000 or fewer, choose another job before step 2.
2. [x] **One task, one result** (`Tasks`, `Task`, D-2026-12-21-06). Inputs lent or copied. A bounded queue, `offer` that refuses, a result that belongs to the task and then to the owner thread, a version, `close`.
   Tests: full queue, a task that fails, a late result after `close`, use from the wrong thread, memory freed once, also on Java 8.
3. [x] **Order** (`Tasks.after`, D-2026-12-21-07). Typed inputs from other tasks, and a stated order for side effects. A task enters the queue only when its inputs are done, so no
   thread waits inside one. A failure or cancellation reaches the tasks after it. Random graphs against a serial run.
4. [x] **Access** (`Tasks.reading`, D-2026-12-21-08). Each task states the whole arrays or stores it reads and those it writes. Tasks that only read the same memory may run at once. A conflict without
   an order is refused when the task is offered: done in step 3 for memory that counts as written. The owner checks of shared memory stay as a second net.
4b. [x] **Any part of a program** (`Later`, `compute`, `onFinished`, D-2026-12-21-09), after the owner's wish. A value that comes later has a place at once, for example in a
   record that is complete but for it. Only values that cannot change are passed. Tasks start tasks; the main thread runs what waits for their end when it chooses.
5. [x] **The sparks in the background** (D-2026-12-21-10, [numbers](BENCHMARK-RESULTS.md#a-frame-that-never-waits-2026-12-21)): a third to half less work for the frame, level with a plain executor. with the last picture kept while a new one is made. The same kernel three ways: on the frame's thread, with a plain Java
   executor, with this library. Median, p95 and p99 of the frame, waiting time, age of the picture, bytes copied, memory; also with a slow worker and
   a full queue. If there is no repeatable gain over the frame's thread, or a clear loss against the plain executor, that is recorded and the library stays an experiment.
6. [x] **An explanation** (`Task.report`, `Tasks.totals`, D-2026-12-21-11). For each task what it waited for and why (input, order, access, thread), how long, how old its result was, why it was dropped.

Each step ends with tests, numbers and a decision, as in the [shared storage plan](SHARED-STORAGE-PLAN.md).

## When it pays

Handing work to another thread costs the thread that offers it about 2 µs, and the work begins 1 to 40 µs later (40 after the worker slept). So:

- **Worth it:** work of 50 µs and more whose result is not needed at once: loading or decoding a file, building a chunk or a mesh, finding a path, a reply from
  the network, a drawing of many elements. Several such pieces at once, and pieces that wait only for some of the others.
- **Not worth it:** a counter, an id from a table, a field that a constructor sets, a short calculation. Done at once they cost nanoseconds; as a task, microseconds.
- **The owner's example of a client:** the window is made on the main thread, while textures, sounds and the world load as tasks. Drawing waits for the window; a
  part waits only for the texture it shows, and is drawn without it (or with a placeholder) until `ready()`.

Ideas of the owner (2026-12-21) that are not planned yet: that the compiler itself finds the part of a construction that waits and builds the rest first
(it needs C22, summaries of helper calls); classes of the program whose objects are built in parts, as records are now built at once.

## Later, each only with a measurement or a real use

- Ranges of rows in place of whole stores, once a range can be held while nothing moves elements.
- Done: work marked as one that may be left out (`skippable`, `live`, D-2026-12-21-13). A reserve of room that skippable work cannot use (D-2026-12-21-14).
  Must-work first in the queue (D-2026-12-21-15). A copy of only what is visible: slower on the frame, as in hand-written Rust (D-2026-12-21-16).
- Done for waiting skippable work: `withdraw` (D-2026-12-21-17). Open: replacing a waiting task by a newer one of the same kind, and stopping a running one between parts. Never for work that must happen.
- A picture made of parts that are late one by one (owner, 2026-12-25: "skippable frames"): the camera and the input always new, and for each other part
  (terrain, shadows, animations) the last finished result until a new one is there. Most of that text exists here already: a frame that never waits, `skippable`,
  `withdraw`, a bounded queue, versions. New in it are the replacing and stopping above, and a slot that holds the newest result of one part. Parts first, not whole
  frames: a newer frame often waits for the same late part. To measure first: which parts make the slow frames of a real client.
- Effects inferred by the compiler (after C22), then annotations, then a check of the graph when the program is built.
- Separate limits for work the owner thread does with results, such as uploads: time, number, bytes.
- Combining small tasks, taking work from other threads' queues, priorities.

## Not checked

The external links and what part 3 says about Unity, oneTBB, Bevy, Fabric, Tokio and Linux were not verified. AGENTS.md asks for pinned sources before a design
follows one of them; steps 1 to 4 need none.

# Part 2: the owner's design

## RJC task graph: verified effects and versioned dependencies

### Decision

Make **no undeclared effects** the default for opted-in tasks, not **everything is independent**. A task can touch only the resources it is given or the compiler has verified it may use. Unknown effects fail strict verification; they never grant permission to run concurrently. Ordinary Java outside the task scope keeps its existing behavior.

A task is a scheduling unit, not a thread. Ordinary helpers run directly inside a task and inherit its access limits. The compiler may batch or schedule tasks only where doing so preserves the declared behavior.

### Separate three questions

| Question | What answers it |
|---|---|
| What must finish first? | A typed input produced by another task, or an explicit ordering edge for a side effect. |
| What can safely overlap? | Verified reads and writes, resource identity and version, aliasing, and thread affinity. |
| What can happen when work is late? | An explicit policy: keep a compatible published result, use a conservative default, defer the consumer, or treat it as a required dependency. |

**An access conflict is not an execution order.** Reading live positions conflicts with writing them, but that alone does not tell RJC whether the reader expects the old or new values. Require a versioned input or explicit order instead of guessing.

### Example: one simulation tick

~~~text
Previous positions + velocity → movement → this tick's positions → animation
Equipment snapshot → armor preparation
Previous positions → distant animation (if one-tick-old data is allowed)
~~~

Movement and armor preparation may overlap if their verified effects do not intersect. Current-tick animation consumes movement's output and cannot enter the ready queue before it arrives. Distant animation can run concurrently on the previous published version while movement writes a separate next version. Reuse old storage only after all readers release it. A mesh or texture upload that must run on the render thread is a separate task with explicit affinity.

### Verification and execution

- Infer transitive effects through known helpers. Treat declared reads/writes as limits that the compiler checks, not facts callers can assert to bypass checking. Reject unknown escapes, mutable aliases, untracked globals, and calls to thread-bound APIs from a worker task.
- Start with whole-component checks. Add disjoint row ranges once the store can keep those ranges valid for the lease: no relocation, compaction, or structural mutation underneath live borrows. A plain read-only view is not immutable if some other path can still write it.
- Generate static dependency edges at build time when possible. Reject cycles in static graphs and refuse or explicitly resolve conflicting accesses without a defined order. Track actual resource instances, versions, and ranges at runtime when necessary.
- Queue only ready tasks. Propagate prerequisite failures and cancellations instead of running dependents with missing data. Do not let them wait on a worker or turn a full queue into inline render-thread work.
- Keep frame-facing work non-waiting. A deadline is a scheduling goal, not a wall-clock guarantee. If no correct substitute exists for a current result, keep that requirement explicit rather than silently using stale data.

### First implementation ticket

1. Build an explicit task API with typed outputs, previous/current snapshot inputs, whole-component reads/writes, and a render-thread commit lane.
2. Implement movement, armor preparation, and animation against a serial reference. Generate an explanation that distinguishes data dependencies, access conflicts, and affinity.
3. Test missing ordering, cycles, helper effects, stale results after teardown, worker failure, and queue saturation. Verify identical results against the serial reference for matching inputs. For optional work, verify the declared late-result behavior separately.
4. Compare p95/p99 frame time, enqueue overhead, snapshot copies, and time waiting to become ready. Add disjoint ranges next. Defer field-level analysis, auto-fusion, and aggressive scheduling until a real workload justifies them.

This is a design handoff, not an implemented feature or a benchmark result.

# Part 3: the owner's research

## RJC Task Graph: non-waiting background work

**Recommendation:** Keep ordinary Java methods and their synchronous behavior. Start with a small explicit task API that schedules existing Java or RJC-native kernels; add annotations and inference after the runtime proves useful. Make the main/render thread independent of worker completion by design, not by assigning priority.

### Three different things to declare

| Contract | What the developer says | What RJC should do |
|---|---|---|
| Dependencies | This task consumes the output of A and B. | Only queue it once both succeeded. Reject cycles in a static graph. Propagate failure/cancellation without consuming a worker in a wait. |
| Access and lane | Read an immutable snapshot; write only this owned result; publish on the render thread. | Infer verified reads/writes through known helpers; reject escaped borrows, mutable captures with unknown ownership, and worker calls to thread-bound APIs. Serialize ordered conflicting accesses; flag unordered conflicts rather than guessing which write wins. |
| Timing and overload | Useful until this version/frame; if it misses, use a declared safe alternative. | Admit work within a finite budget, record lateness, and never make the render thread wait. Support explicit keep-previous, conservative default, replace/drop when permitted, or defer the dependent operation. |

Prefer typed inputs and resource/view parameters over a long annotation list. A declaration is a requirement, not proof. RJC can infer facts about verified Java/Rust code and known callees; it cannot infer business priority, what counts as stale, or whether silently dropping an operation preserves behavior. Reuse RJC’s existing guarantee report: label checked code, boundary checks, assumptions and unknown calls separately. A Java record containing an array is not automatically an immutable snapshot.

For example, terrain may feed both lighting and raw geometry. Those tasks may overlap only if they truly read stable data independently. If mesh generation reads light values (even through a helper), lighting must precede that stage; a separate geometry stage can still run early. A read/write conflict says work cannot overlap, not which result must come first.

### Non-waiting frame path

1. On the owning thread, capture a small, versioned snapshot or transfer exclusive data; don't pass the live world, arbitrary mod callbacks, or a borrowed view that keeps the main thread from making progress. Charge extraction and retained native bytes to the budget.
2. Try to submit to a shared, bounded CPU executor. On saturation return a visible status; don't wait for a queue slot or run the heavy task inline. Bound ready work, in-flight bytes, and completed-but-unconsumed results. Keep known blocking I/O off CPU workers. No dedicated OS thread per task. Start without work stealing or nested pools.
3. When ready, a worker computes and publishes a completed, owned result using a Java-memory-model-safe handoff. Only the consumer/owner commits thread-bound work. Poll or try a bounded drain at a known phase; do not run arbitrary callbacks as part of submission or completion. Budget uploads separately by time, count, and bytes. This prevents waiting on the worker, not every possible driver/GC/OS stall.
4. Recheck world, resource, and request revision at consumption. Discard incompatible results and release them exactly once. Keep prior results only if still safe: an outdated visibility set might wrongly hide a now-visible entity; treat uncertain cases as visible or use the renderer’s existing path outside the RJC-native method contract.
5. For replaceable work, coalesce queued tasks by logical resource and use cooperative cancellation for running chunks. Don't recycle a buffer until the worker is done using it. Prevent latest-only starvation: don't invalidate work on irrelevant input changes; cap queue age and record result age. Authoritative world writes, physics decisions and ordered effects must not be casually dropped or committed late.

Don't describe a general executor or a lock-taking queue as formally wait-free because its submit method rejects when full. If a hard no-wait API is required, cap producer-side operations and retries, return contention/full status instead of waiting, and test this path under load. Keep existing explicit synchronous APIs available off protected threads. Keep RJC-native code native-or-build-error; using an older valid data result is not switching the method’s backend.

### What “on time” can honestly mean

Desktop Java and a normal OS can't guarantee that an arbitrary job finishes by a frame deadline. The contract to promise first is **the frame does not wait on the job**. Treat deadlines as goals and priorities as hints. For important work, start ahead, measure queue delay separately from compute, split long jobs into bounded pieces when possible, and reserve capacity if measurement shows contention. If the frame needs a result that cannot be computed early, approximated, or safely reused, it is a true dependency: leave that step synchronous or change the feature’s semantics explicitly. A proven loop bound is not a wall-clock bound.

### What already works elsewhere

- [Unity job dependencies](https://docs.unity.com/en-us/engine/6000.0/manual/scripting/programming-distribute-work-threads/job-system/job-dependencies) and [oneTBB flow graphs](https://oneapi-spec.uxlfoundation.org/specifications/oneapi/latest/elements/onetbb/source/flow_graph/continue_node_cls) demonstrate expressing prerequisites rather than occupying workers while waiting. Unity's completion call can still wait; borrow the dependency idea, not that render-thread usage. [oneTBB’s limiter](https://oneapi-spec.uxlfoundation.org/specifications/oneapi/latest/elements/onetbb/source/flow_graph/limiter_node_cls) is an admission-control precedent.
- [Bevy ECS](https://docs.rs/bevy_ecs/latest/bevy_ecs/system/) derives some access from system parameters and exposes ambiguous ordering. [Rust Send/Sync](https://doc.rust-lang.org/stable/book/ch16-04-extensible-concurrency-sync-and-send.html) separates transferable ownership from safe sharing. Copy the distinction without exposing Rust syntax to Java users.
- [CompletableFuture](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/CompletableFuture.html) gives dependency composition; non-async continuations do not establish frame/render affinity. [ThreadPoolExecutor](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html) offers bounded queues and overload handling; specifically avoid caller-runs on render submission.
- [Fabric’s render documentation](https://docs.fabricmc.net/develop/rendering/world) separates render-state extraction and drawing; it is direction, not evidence an arbitrary vanilla stage is safe to offload. [Tokio’s cancellation docs](https://docs.rs/tokio/latest/tokio/task/struct.AbortHandle.html) illustrate why a cancel request cannot stop arbitrary running work. [Linux deadline scheduling](https://docs.kernel.org/scheduler/sched-deadline.html) illustrates the need for execution budgets and admission for timing guarantees; this is not a recommendation to require kernel settings.

### First implementation ticket

Choose one RJC-owned, optional visual preparation job (e.g., preparing particle draw data from a frozen batch), not Minecraft’s authoritative tick or replacement of existing chunk workers. Add two upstream steps and one dependent step in a test graph to exercise readiness; present the last compatible snapshot or a safe default while a replacement is pending. Produce a graph/timeline naming the prerequisite, access conflict, queue delay, execution time, publication age, and drop/stale reason. Only emit per-batch telemetry by default.

Compare the existing synchronous path, a plain Java bounded executor, and the RJC task API with the **same kernel**, then compare Java vs native separately. Inject worker delays, saturation, rapid supersession, failures, and world unload; test dependency cycles, lost completions, wrong-thread calls, stale commits, use-after-close, and buffer cleanup. Check equivalent output for the same snapshot; under misses check the explicitly designed fallback behavior. Measure p95/p99 frame time, queue delay, misses, stale-result age, throughput, copied bytes and memory. Keep it opt-in if there is no repeatable win; add compiler inference only where it makes a useful workflow easier without changing Java semantics.

The precedent is established; RJC’s benefit and deadlines still need to be measured. No checkout changes or new benchmarks were run for this research.
