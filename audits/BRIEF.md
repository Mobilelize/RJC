# Audit brief

You are helping with RJC, a compiler from Java to native code through generated Rust. Your work here is **reading and
checking**, never changing. Another assistant does the coding; it reads what you write, checks each finding, and fixes what is
real. Clear findings with exact quotes save it the most time.

## Rules

1. **Do not edit anything** outside this `audits/` folder: no code, no docs, no build files, no commits.
2. **Every finding has its evidence:** the file path from the repository root, the line number, and the exact text quoted from
   that line. A finding without a quote is not useful.
3. **Say how sure you are.** `sure` means the quoted text plainly shows the problem. `check` means it looks wrong but you
   could not confirm it.
4. **Report, do not fix.** Do not suggest code. One short sentence says what is wrong.
5. **Do not guess numbers.** Do not repeat a number you did not read in a file. If a raw file cannot be found, say so.
6. **Leave out style.** Wording, tone and formatting are not findings, unless the text is wrong or contradicts another place.
7. **Skip generated files.** They are rebuilt by tools, so report a problem in them only once, as `generated`:
   `docs/NATIVE-SAFETY.md`, `docs/PORT-PATTERNS.md`, `docs/RUST-PORTS.md`, and everything in `docs/map/` except
   `docs/map/next.md`.
8. **Ignore** `build/`, `research/upstream/`, `.gradle/` and `.idea/`.
9. **If a task has nothing to find, say so.** Write the file with only the header line and a note at the end, rather than
   inventing findings.

## Output format

One file per task, tab-separated, named `audits/<task>-<date>.tsv`, for example `audits/numbers-2026-12-23.tsv`. The first line
is the header:

```text
file	line	kind	quote	problem	certainty	related
```

| Column | Content |
|---|---|
| `file` | path from the repository root, with forward slashes: `docs/BENCHMARK-RESULTS.md` |
| `line` | line number in that file |
| `kind` | the task's kinds, listed below |
| `quote` | the exact text of the line, or the part that matters; replace tabs with spaces |
| `problem` | one sentence |
| `certainty` | `sure` or `check` |
| `related` | the other place involved, as `path:line`, or empty |

After the table, add a few plain lines starting with `#`: what you read, what you skipped and why, and how long the work
took. Plain text, no Markdown table.

## Task 1: numbers against raw results (`numbers`)

**Read:** `docs/BENCHMARK-RESULTS.md`, and the decisions in `docs/ARCHITECTURE.md` (headings `### D-...`) that state
measured numbers.

**Compare with:** the raw output files they link to, under `benchmarks/results/<date>/`. Each section of
`BENCHMARK-RESULTS.md` names its raw file, as `[Raw output](...)` or "Raw output: `name` in results".

**Check:**
- Each number in a table appears in the raw file, or is the stated range of the raw values. A range `a-b` should be the smallest
  and largest of the runs the section describes.
- Ratios in the text ("2 to 4 times", "4 to 11 percent") follow from the table.
- Each linked raw file exists.

**Kinds:**

| Kind | Meaning |
|---|---|
| `mismatch` | the number differs from the raw file |
| `range` | the range does not cover the raw values, or is wider than they are |
| `ratio` | the claim does not follow from the table |
| `missing-raw` | the raw file is not there |
| `no-source` | there is a number but no raw file is named |

## Task 2: consistency of the documentation (`docs`)

**Read:** every `.md` file in `docs/` (not the generated ones), plus `AGENTS.md` and `README.md` if present.

**Check:**
- Two places that say different things about the same fact: a decision, a default, a limit, a count of tests, a version.
- Links to files or headings that do not exist; relative links are from the file's own folder.
- Code names in backticks that look like Java classes or methods but cannot be found anywhere under `runtime/src`,
  `compiler/src` or `examples/`. Search for the name. If it is not found, report it as `check`.
- Plan steps marked done (`[x]`) that another document still calls next or open.

**Kinds:** `contradiction`, `broken-link`, `missing-name`, `stale-status`, `stale-count`.

## Task 3: code examples in Javadoc (`javadoc`)

**Read:** every `.java` file under `runtime/src/main/java` and `compiler/src/main/java`, only the comments that contain
`<pre>` blocks.

**Check:**
- **Leading `@`:** a line inside a `<pre>{@code ...}</pre>` block that starts with `@` followed directly by a name and `(`. This
  breaks the editor's display. The owner's choice is an invisible U+200B before the `@`; a line that already has it is fine.
- **Names:** method and class names used in the example that exist nowhere in the sources (search for them), or are called
  with a clearly different number of arguments than their declaration.
- **Unbalanced braces:** `{` and `}` inside a `{@code ...}` block that do not pair up. That ends the block early.
- **Entities:** `&lt;`, `&gt;`, `&amp;` or `&#64;` inside `{@code ...}`. They show literally there.

**Kinds:** `leading-at`, `missing-name`, `arity`, `braces`, `entity`.

## When you are done

Tell the owner which files you wrote and how many findings each has, split into `sure` and `check`. If all three tasks found
little, say so plainly; there is another project that can use your time.
