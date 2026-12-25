# Check a YMXS recorder

**1.** This kit tests a recorder: a program that writes what a player does
in each frame of a tune. It has [tunes](tunes) as JSON and the
[record](records) of each. [SPEC.md](../SPEC.md) and
[json.md](../json.md) define both.

| Coverage | Files | Timers | Transformation lengths |
|---|---:|---:|---|
| Kit | 18 | 4 | 16, 256 |

**2. What is in a record?** The data of the tune once, and then the
registers and timer operations of each frame (SPEC.md 7). The ticks are
left out, so the test needs no sound chip.

**3. How do I test a recorder?** Run it on `tunes/X.json` and compare the
output with `records/X.jsonl`. [TASK.md](TASK.md) has the number of the
tune in each file and the number of lines. A project can have a copy of
the kit in its tests ([LICENSE](../../LICENSE), section 2).

**4. What do the tunes cover?** Every register column and every timer
operation, changes at the wrap included. [SOURCES.md](SOURCES.md) has the
subject of each tune.

**5. How do I test the documents?** Have the recorder written by someone
who has seen neither this repository nor another implementation.

1. Copy only `TASK.md`, `tunes/`, `../SPEC.md` and `../json.md` to a new
   directory. Keep the records and `SOURCES.md` out of it.
2. Collect `record.py`, `READ.md` and `NOTES.md`, as the task describes.
3. Run each case at its length and compare the output byte for byte.

**6. When do the documents pass?** All records match, `READ.md` lists only
the documents, and every entry in `NOTES.md` is marked *leaves output as it
is*. A guess that changes output is a failure of the documents, also where
the guess was right.

**7. Results.**

<details>
<summary>Four runs and the ambiguities they exposed</summary>

Each run used the documents of its day, with the corrections of the runs
before it, and its section numbers are those of that day. *Matches* is the
number of tunes whose whole record matched. The last column is the number
of notes marked *decides output*.

| Run | Date | Recorder lines | Tunes | Matches | Notes | Decides output |
|---|---|---:|---:|---:|---:|---:|
| 1 | 2026-09-19 | 360 | 8 | 8 | 15 | 7 |
| 2 | 2026-09-19 | 253 | 9 | 8 | 6 | 3 |
| 3 | 2026-09-27 | 502 | 9 | 9 | 21 | 2 |
| 4 | 2026-12-22 | 278 | 18 | 18 | 8 | 3 |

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

**Run 4.** This run came after the documents were rewritten in plainer
words. Three rules in json.md had two readings, and each now has a sentence.

- A remap on a timer without any start still counts in the numbering of
  the transformations (6.8, 6.9).
- Such a row then has no operation on that timer (6.8).
- `evenSyncs` sets a length, and only `syncs` syncs a voice (2.4).

</details>

**8. Maintenance.** `ConformanceTest` compares the records of this
repository with the kit, line by line. Where a record is missing it writes
the file and fails. It also compares the names, tune numbers, line counts
and warnings in these documents with the files.
