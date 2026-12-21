# Check a YMXS recorder

**1.** Test a recorder against the [JSON inputs](tunes) and
[reference records](records) using [SPEC.md](../SPEC.md) and
[json.md](../json.md).

| Coverage | Files | Timers | Transformation lengths |
|---|---:|---:|---|
| Kit | 18 | 4 | 16, 256 |

**2. Coverage.** Write tune data once, then register settings and timer
operations per frame (SPEC.md 7). The record excludes ticks and needs no
sound chip.

**3. Files.** [TASK.md](TASK.md) lists the tune number and line count
for each input. Compare `tunes/X.json` with `records/X.jsonl` using
the selected tune.

**4. Cases.** The inputs cover every register column and timer
operation, including changes at wrap. See [cases](SOURCES.md) for
specific features and warnings.

**5. Independent implementation.** Choose an implementer unfamiliar
with the repository and existing implementations.

1. Copy only `TASK.md`, `tunes/`, `../SPEC.md` and `../json.md` to a
   fresh directory. Withhold the reference files and `SOURCES.md`.
2. Collect `record.py`, `READ.md` and `NOTES.md` as specified in the task.
3. Run each case at the listed length and compare output byte for byte.

**6. Pass criteria.** All records match. `READ.md` lists only documents.
Every entry in `NOTES.md` is marked *leaves output as it is*. A guess
that affects output fails even if the bytes match.

**7. Recorder results.**

<details>
<summary>Three earlier kits and the ambiguities they exposed</summary>

Section numbers refer to the documents used in each run. Each run
included earlier corrections. Matches count complete records. The
last column counts notes marked *decides output*.

| Run | Date | Recorder lines | Tunes | Matches | Notes | Decides output |
|---|---|---:|---:|---:|---:|---:|
| 1 | 2026-09-19 | 360 | 8 | 8 | 15 | 7 |
| 2 | 2026-09-19 | 253 | 9 | 8 | 6 | 3 |
| 3 | 2026-09-27 | 502 | 9 | 9 | 21 | 2 |

**Run 1.** The recorder matched the multi's second tune and play-once
`-1`. Six rules needed clarification. The first three conflicted.

- json.md 7.1 step 3 required version 3. Section 2.4 also allowed 4,
  the version of every kit tune.
- SPEC.md 1.8 listed one target and source kind. Sections 1.1,
  3.1.1 and 3.2.1 defined three of each.
- json.md 7.1 step 6 allowed only whole numbers in `values`. Under
  4.1 two- and three-value rows are arrays.
- Four `four-timers` lines depended on first-start numbering for
  `source` in that version (1.9, 7.4, json.md 3.4), distinct from
  file order (json.md 1.7).
- 7.5 defines the default length when the host omits it.
- 7.3 lists source values in row order from row 0.

**Run 2.** The ninth tune `several` tested three sources with two-
and three-register targets. Its four rows repeat to 0. The recorder
correctly emitted eight frames plus the header (nine lines, 7.5).
The reference and `TASK.md` omitted the last line.

- 7.4 includes every row operation in `e`, even on timers outside
  the tune that playback skips (4.3).
- 7.3 uses target width (3.1.1). Source equality in 1.9 compared
  rows, distinguishing one value per row from two.
- Correct references for 3.1.1 are 2.1 for R6, 2.2 for envelope
  period and 2.5 for shape restart. The earlier references used
  2.2, 2.5 and nonexistent 2.6 respectively.

**Run 3.** Two ambiguities affected output. Of eleven multi-register
targets, 3.1.2 numbered only five. `several` used `setVoiceC`, one of
the other six. The corrected 3.1.2 listed all eleven and the 7.3
example showed `rows` as one flat list.

Six json.md clarifications matched both implementations.

- Check `format` before version (7.1).
- Skip unknown keys in nested objects too (2.2).
- Read `name` before individual `values` rows for diagnostics.
  Step 6 of 7.1 defines row check order.
- Two keys require objects (8.1).
- The version 3 diagnostic applies to arrays of any length.
- Empty `values` means an empty table (SPEC.md 1.11).

The correction to `TASK.md` section 5 listed both required files,
`READ.md` and `NOTES.md`.

</details>

**8. Maintenance.** `ConformanceTest` compares records line by line. It
writes missing records and fails. It checks case names, tune numbers,
line counts and warnings against the kit files.
