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

**7. The runs.**

<details>
<summary>Earlier kit versions and changes to the specification</summary>

Each implementer used the previous corrections. Matches count
complete records. The last column counts notes marked *decides output*.

| Run | Date | Recorder lines | Tunes | Matches | Notes | Decides output |
|---|---|---:|---:|---:|---:|---:|
| 1 | 2026-09-19 | 360 | 8 | 8 | 15 | 7 |
| 2 | 2026-09-19 | 253 | 9 | 8 | 6 | 3 |
| 3 | 2026-09-27 | 502 | 9 | 9 | 21 | 2 |

**Run 1.** The SPEC.md and json.md implementation matched the
second tune of the multi and the play-once `-1`. Six clauses changed,
including three contradictions.

- json.md 7.1 step 3 read "Read `version`, a whole number equal to 3",
  where 2.4 reads version 4 and the version before it and every tune of
  this kit is version 4: a reader that followed the step stopped on every
  tune of it. The step reads 3 or 4.
- SPEC.md 1.8 read that this version defines one kind of target and one
  kind of source, which 1.1, 3.1.1 and 3.2.1 contradict. It lists the
  three of each.
- json.md 7.1 step 6 read `values` as an array of whole numbers, where
  4.1 has a row of two or three as an array. The step reads 4.1.
- 7.4's `source` is the number in first-start order (1.9) where a file
  numbers the sources in it in file order (json.md 1.7), and no clause
  bound a reader to the first: four lines of `four-timers` turn on it. 7.4
  and json.md 3.4 define the order now.
- 7.5 left the count where a host names none to the arithmetic of the
  sentence after it. The clause reads the count.
- 7.3 left the shape of a source of several values a row: one list, the
  values of row 0 then those of row 1 and so on.

**Run 2.** The recorder exposed an error in the `several` reference.
Four rows repeating to row 0 require eight frames plus the header
(7.5). The recorder emitted nine lines. The kit and `TASK.md` listed
eight and now include the last line. Three clauses changed.

- 7.4's `e` is the timers the row acts on, where 4.3 performs an
  operation on a timer of the tune alone. The clause reads that the record
  has the row's operations in it whichever timer they name.
- 7.3 left the values a row of a source of several: they are the values
  the target that runs it reads (3.1.1).
- 1.9 read source equality as values "equal in number and order", which
  leaves a source of one value a row and one of two as equal. It
  compares a row at a time.

3.1.1 cited 2.5 for the envelope period, which is in 2.2, and a 2.6
that no document has for the shape that every write restarts, which is
2.5; R6 is in 2.1's table rather than 2.2. The kit gained a ninth
tune for what the run could not reach, `several`, whose three sources of
two and three values a row run on targets of two and three registers.

**Run 3.** Both disputed clauses changed.

- 3.1.2 numbered five of the eleven targets of several registers and left
  the other six to the order of the table above it; `several` starts one
  of the six, `setVoiceC`. The clause lists the eleven.
- 7.3 read `rows` as one list of the values in row order, which a reader
  of a source of two or three values a row could also read as a list of
  rows. The clause reads one flat list, with an example.

Six entries that left output as it is changed clauses too, each to what
both trees do: SPEC.md read that a reader reads the version first, where
json.md 7.1 reads `format` before it; json.md 2.2 skipped the unknown keys
of the file object alone; 7.1 step 6 read `values` before `name`, where a
line of `values` includes the name, and left the order of a row's checks;
8.1's legend had `an object` for two keys whose value is an object; 8.1's
version 3 line reads for an array of any length; and an empty `values` is
the empty table of SPEC.md 1.11.

`TASK.md` gained its section 5, `READ.md` and `NOTES.md`, which the
exercise (5) names and `TASK.md` lacked.

</details>

**8. Maintenance.** `ConformanceTest` compares records line by line. It
writes missing records and fails. It checks case names, tune numbers,
line counts and warnings against the kit files.
