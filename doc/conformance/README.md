# The conformance kit

**1.** The kit is eighteen tunes under `tunes/`, each a structure in the
JSON form of [json.md](../json.md), and the record of one tune of each
beside it in `records/`. The kit tests the two documents,
[SPEC.md](../SPEC.md) and [json.md](../json.md): an implementer who has
read them alone writes a recorder, and a record equal to the reference
line for line shows that the documents define it.

**2. What the kit tests.** The recorder of SPEC.md 7 reads a tune and
reports the figures of the tune once and one line a frame, each register a
row sets and each timer operation recorded in place of the chip; the ticks
are outside the record (7.1), so a recorder runs on any machine.

**3. The files.**

| file | what it is |
|---|---|
| `TASK.md` | the task an implementer receives, with the line count of each tune |
| `tunes/X.json` | tune file X, one or two tunes in the form json.md defines |
| `records/X.jsonl` | the record of the tune `SOURCES.md` names, outside a run |
| `SOURCES.md` | a row a tune: which tune of the file the record is of, the lines of it, and what the tune reaches |

**4. What each tune reaches.** SOURCES.md has the table. Between them the
eighteen reach the four timers, the three operations of SPEC.md 4.3, a
source that repeats to row 0, one that repeats to a row above it, one that
plays once, every register column, R7's six bits, a row that sets a
register an effect runs on, a tune that wraps, a tune that plays once, a
multi whose second tune runs at another rate, the targets of two and three
registers with the sources of two and three values a row they run, a
deferred start, cuts and changes of the cut (SPEC.md 3.7), copy from frame
(SPEC.md 3.8), syncs at a frame and through the three `syncTone` targets
at sync lengths of 1, 2, 3 and 8 (SPEC.md 3.9), a file of version 11 whose
even syncs read as sync lengths of 2 (json.md 2.4), a file of version 13
with the values a timer keeps across the wrap, a change on an idle timer
and one on a timer outside the tune, `syncVoiceA`, a sync length a voice
keeps and runs of -1 (SPEC.md 1.7, json.md 1.9), a file of version 14
whose rows claim and restore two timers beside an implicit one, with a
claim, a start and a restore on one row (SPEC.md 1.10, 4.7), and
transformation cases:

- Identity defaults and starts through lookup tables.
- Fades by changes of the mapping, including one at the repeat row.
- Separate mapping parts for a target of several registers.
- Lookup transformations of 16 entries and of 256, with keys above
  register limits.
- Equal names with different entries and equal entries under different
  names.
- A remap on a timer no start runs, which reads as no operation.
- File numbering different from recorder numbering (json.md 6.9).

The record contains frame operations and transformation entries; it
excludes tick output.

**5. The exercise.** Initial condition: an implementer whose reading
excludes this repository and every implementation of the structure.

1. Copy `TASK.md`, `tunes/`, `../SPEC.md` and `../json.md` into a fresh
   directory. `SOURCES.md` and `records/` stay behind: an implementer who
   can read the answer is outside the exercise.
2. The implementer produces `record.py`, `READ.md` and `NOTES.md` as
   `TASK.md` defines.
3. For each tune, run the recorder at the line count of `TASK.md` and
   compare its output with `records/X.jsonl` byte for byte.

**6. What passes.** All three:

1. Output: every record line for line the reference.
2. Sources: `READ.md` names documents alone; an implementation named
   there, in this repository or on the web, fails the run.
3. Notes: every entry of `NOTES.md` is marked *leaves output as it is*. An
   entry marked *decides output* is a sentence the documents lack, a guess
   that matches the reference included.

**7. The runs.**

**The first run**, 2026-09-19, against the kit at eight tunes. The
implementer wrote a recorder of 360 lines from SPEC.md and json.md alone
and produced all eight records line for line, the multi's second tune and
the `-1` line of the tune that plays once among them. Its notes had 15
entries with 7 marked *decides output*, and six places changed, three of
them outright contradictions.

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

**The second run**, the same day, against the kit at nine tunes with the
clauses of the first in it and a second implementer. The recorder was 253
lines and produced eight of the nine records line for line; the ninth, of
`several`, it produced at nine lines where `TASK.md` and the kit had
eight, and the reader was right: that tune has four rows repeating to row
0, which 7.5 reads as eight frames and a first line. The kit had recorded
it a line short since the tune arrived, and records it whole now. Its
notes had 6 entries with 3 marked *decides output*, and three clauses
changed:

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

**The third run**, 2026-09-27, against the kit at nine tunes with the
clauses of the first two in it and a third implementer. The recorder was
502 lines and produced all nine records line for line. Its notes had 21
entries with 2 marked *decides output*, and both clauses changed:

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

**8. How the kit is kept true.** `ConformanceTest` reads every tune under
`mvn test` and records it again, and compares the record with the file
line for line; a record the tree does not have is written, and
`SOURCES.generated.md` beside the kit lists what SOURCES.md then has to
say. So the reader writes the kit, and a change that moved a line of it
fails there.
