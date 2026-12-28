# JSON

This is the JSON file of a YMXS tune. It has a column for each register
and for each field of a timer, and a column has one cell for each row of
the tune.

| Task | Section |
|---|---|
| See a small tune, explained | [10](#10-the-example) |
| Look up a key | [2](#2-the-file) to [6](#6-the-effects) |
| Read an older version | [2.4](#2-the-file), [6.8](#6-the-effects) |
| Look up an error | [8](#8-errors) |
| Write a file byte for byte as the tools do | [9](#9-layout) |

[SPEC.md](SPEC.md#the-ymxs-format) has the versions that the tools read
and write, and [csv.md](csv.md#7-the-two-forms) compares this file with
the CSV. Every clause is normative, except section 10 and the sentences
after `Note:`.

Note: the tune and each source repeat separately. In Steen's
[*Hydrophobic Sealant*](tunes/hydrophobic.ymxs) (version 13) the tune has
`"repeat": null`, so the song plays once. Source 1 has `"repeat": 0`, and
repeats its two volume levels, 15 and 0, for as long as it runs.

---

## 1. Terms

**1.1** The *structure* and its terms are those of SPEC.md 1.

**1.2** A *reader* decodes a file into the structure, an *emitter* encodes
the structure as a file, and a *player* reads only the structure. The
`writer` field is a text of the tune (3.1), and not the role of that name.

**1.3** A file is UTF-8, and other bytes are an error (8.1). A reader
skips one byte order mark (U+FEFF) at the beginning. It reads the first
JSON value (RFC 8259), an object (2), and leaves any text after it unread.
Arrays and objects can be 1,000 levels deep, the root included. A deeper
file is an error, as invalid JSON (8.1). Note: `ymxs-merge` reads several
values (tools.md 8). Text directly after a number, `true`, `false` or
`null` at the root is invalid JSON in some parsers (tools.md 11.5).

**1.4** *Text* is a JSON string. A *whole number* is a JSON number of
digits, with an optional `-` before them, from -2,147,483,648 to
2,147,483,647. Only `repeat` can be `null` (3.1, 4.1).

**1.5** A *column* is an array with a cell for each of the R rows of the
tune (3.1). A cell is a whole number. In versions 7 to 12 a cell of
`mapping` can also be an array of whole numbers (6.8).

**1.6** A cell of -1 means that the row leaves this field out.

| Column | A cell of -1 |
|---|---|
| Register | The row does not set the register (5.3) |
| Field of a timer | The operation does not set the field (6.2) |
| Flag of a timer | The flag is clear (6.4) |
| `syncSteps`, from version 13 | The sync length stays the same (5.5) |
| Timer, up to version 12 | The `shape` of the row does not use this column (6.8) |

`syncs` is the exception: 0 means that the row does not sync the voice
(5.4).

**1.7** Tunes, sources, transformations and detunes are numbered from 1,
in array order. The rows of a tune, the rows of a source and the entries
of a transformation or a detune are numbered from 0.

**1.8** A *key* is the name of a member of an object. It is *present*
where the object has that member, and *absent* otherwise.

**1.9 Runs.** In versions 13 to 17 one element -n is n cells of -1. A
column `[-3,12]` therefore has four cells: three of -1, and then 12. Runs
are in `registers` (5.1), the columns of a timer (6.1), `mapping` (6.7)
and `syncSteps` (5.5). In `syncs`, the rows of a source and the entries of
a transformation or a detune, each element is one value. Up to version 12
each element is one cell, also a number below -1 (5.3, 6.8).

Each column is expanded separately, and then has exactly R cells (8.1). An
emitter writes the longest runs: `-3` for `-1,-1,-1`, and `-1` for a
single -1.

Note: in *Hydrophobic Sealant*, `registers.r8` begins `15,-5,12`.
The frame writes 15 on row 0 and 12 on row 6. On rows 1 to 5,
Timer A controls the volume. See [the same rows in CSV](csv.md#8-the-example).

---

## 2. The file

**2.1** The file is one object.

| Key | Value |
|---|---|
| `format` | Text `ymxs` |
| `version` | Structure version, whole number 3 to 17 (2.4) |
| `tunes` | Array of tune objects (3), tune n at index n - 1 |

An emitter writes version 17 for a multi in which a row sets a level part
or a shape part (6.7), also to 0. It writes version 16 for any other multi
that has pitches, and version 15 for the rest. A multi *has pitches* where
a tune in it has a scale (3.9) or a detune (3.10), or an operation with a
`note`, a `detune` or a `target` from 31 to 34 (6.1).

**2.2** A reader skips a key it does not know. An emitter writes each key
of this document once, in the order of its section.

**2.3** An empty `tunes` is a multi without tunes, an error of the
structure (8.3).

**2.4 Versions.** For an older file, every row of this table with its
version applies. A version outside the
[range](SPEC.md#the-ymxs-format), and a field this table rejects, are
errors of the form (8.1).

| Version | Reading rule |
|---|---|
| 15 to 17 | Reject `claim` and `restore` (6.1). |
| 13 to 16 | Skip `level` and `shape` in `mapping` (6.7). |
| Through 15 | Skip `toneScale`, `buzzerScale` and `detunes` (3.9, 3.10). Reject `note` and `detune` (6.1) and targets 31 to 34 (6.6). |
| 14 | Read `claim` and `restore` (6.1). Reject `claimRestore`. |
| Through 13 | Reject `claim`, `restore` and `claimRestore`. All tune timers are implicit (SPEC.md 1.10). |
| Through 12 | Decode older timer operations as starts, changes and stops (6.8). |
| Through 12 | Reject targets 28 to 30 (6.6). |
| 12 | Convert per-row `syncSteps` lengths to length changes (5.5). |
| Through 11 | Reject `syncSteps` (3.1). |
| 11 | `evenSyncs` has the columns and cells of `syncs` (5.4). For each voice and row, 1 means length 2 and 0 means length 1. It sets the length only: `syncs` alone syncs a voice. Convert lengths as in 5.5. |
| All except 11 | Reject `evenSyncs`. |
| Through 9 | Reject `syncs` (3.1) and targets 25 to 27 (6.6). |
| Through 8 | Reject source 0 (6.6). |
| Through 7 | Skip `first` and `last`. Use each whole source (0 to V - 1, 4.1). Reject `shape` 4 (6.8). |
| Through 6 | Skip `mapping` and `transformations`. Use identity for every part. Reject `shape` 3 (6.8). |
| 5 | Read as version 6. Version 5 originally used the old source's last row (V - 1) modulo the new source length for a deferred start with `placeReset` clear (SPEC.md 3.5.3). |
| 3 and 4 | Skip `deferred`. Clear it for every start. |
| 3 | Require one value per source row and targets 0 to 13. Reject wider rows and higher targets. |

---

## 3. A tune

**3.1** A tune is an object. R is the number of its rows.

| Key | Value | Meaning |
|---|---|---|
| `title` | Text | Title |
| `author` | Text | Person who made the tune (SPEC.md 1.3) |
| `composer` | Text | Composer |
| `writer` | Text | Program or person that produced the tune |
| `comments` | Text | Lines about the tune, separated by line feeds |
| `rate` | Whole number ≥ 1 | Player calls per second |
| `rows` | Whole number R, 1 to 1,048,576 | Expanded column length |
| `repeat` | Whole number 0 to R - 1 or `null` | Repeat row or play once |
| `sources` | Array (4) | Sources in number order (SPEC.md 1.9) |
| `transformations` | Array (3.7) | Transformations in number order (SPEC.md 1.9) |
| `toneScale` | Object (3.9) | Scale of the targets `pitchToneA`, `pitchToneB` and `pitchToneC` (SPEC.md 3.10.2) |
| `buzzerScale` | Object (3.9) | Scale of the target `pitchBuzzer` (SPEC.md 3.10.2) |
| `detunes` | Array (3.10) | Detunes in number order (SPEC.md 3.10.3) |
| `registers` | Object (5) | Column per register |
| `syncs` | Object (5.4) | Syncs per voice (SPEC.md 3.9) |
| `syncSteps` | Object (5.5) | Lengths per voice (SPEC.md 1.6, 3.9.1) |
| `timerA`, `timerB`, `timerC`, `timerD` | Object each (6) | Column per timer field |

**3.2** These keys are required: `title`, `composer`, `writer`, `rate`,
`rows` and `sources`, and from version 7 on also `transformations`. The
others can be left out.

| Field | If omitted | Emit |
|---|---|---|
| `author` | Empty text | When not empty |
| `comments` | Empty text | When not empty |
| `repeat` | `null` | Always |
| `toneScale`, `buzzerScale` | The tune does not have this scale | When the tune has it |
| `detunes` | `[]` | When not empty |
| `registers` | `{}` | Always |
| `syncs` | `{}` | When any row syncs a voice |
| `syncSteps` | `{}` | When any row sets a length |
| `timerT` | Leave timer unchanged | For operations, claims or restores |

An object or array in this table that is `null` is an error, and so is a
`null` for `evenSyncs` (8.1). An emitter always writes `transformations`.

**3.3** `title`, `author`, `composer`, `writer` and `comments` can be
empty text.

**3.4** Sources, transformations and detunes are in number order, number n
at index n - 1. For a version up to 12 the reader rebuilds the first two
lists (6.9).

**3.5** In versions 13 to 17 the lists can have unused entries and equal
entries, and these are kept (SPEC.md 1.9).

**3.6** Row i of the tune is cell i of every column, after the runs are
expanded (1.9).

**3.7 A transformation** is an object with both of these keys.

| Key | Value | Meaning |
|---|---|---|
| `name` | Text | Display and reports only |
| `entries` | Array of E whole numbers | Element k is the value for key k (SPEC.md 3.6.1) |

An element that is not a whole number is an error of the form (8.1). A
number of entries outside 1 to 256, or a value outside 0 to 255, is an
error of the structure (8.3, SPEC.md 1.11).

**3.8** Part n of a mapping is transformation n (6.7, SPEC.md 3.6.3).

**3.9 A scale** is an object with both of these keys. The period of each
entry of the scale follows from the two numbers (SPEC.md 3.10.2).

| Key | Value | Meaning |
|---|---|---|
| `period` | Whole number, 1 to 268,402,687 in `toneScale`, ≥ 1 in `buzzerScale` | Period of entry 0, times 65,536 |
| `octave` | 128, 256, 512, 1024, 2048, 4096, 8192 or 16384 | Number of entries in an octave |

A value that is not a whole number is an error of the form (8.1). Another
number than these is an error of the structure (8.3, SPEC.md 1.11).

**3.10 A detune** is an object with both of these keys. A level is the
first value of a source row on a target from 31 to 34 (SPEC.md 3.10.1).

| Key | Value | Meaning |
|---|---|---|
| `name` | Text | Display and reports only |
| `entries` | Array of E whole numbers | Element k is the distance of level k from the note, in entries of the scale |

An element that is not a whole number is an error of the form (8.1). An
element can be negative: -3 is one entry, and not a run (1.9). A number of
entries outside 1 to 16 is an error of the structure (8.3, SPEC.md 1.11).

---

## 4. A source

**4.1** A source is an object. V is the number of its rows.

| Key | Value | Meaning |
|---|---|---|
| `name` | Text | Name for reports, ignored during playback |
| `repeat` | Whole number from 0 to V - 1 or `null` | Repeat row or play once |
| `values` | Array of V rows, V ≥ 1 | Row j at index j, in target register order (SPEC.md 3.1.1). On a pitch target the level, and on `pitchBuzzer` then the shape (SPEC.md 3.10.1). |

**4.2** `name` and `values` are required, and a source without `repeat`
plays once. A row of one value is a whole number, and a row of two or
three values an array of whole numbers. All rows of a source have the same
number of values (8.1).

An empty `values` is an error of the structure at each start of the source
(8.3, SPEC.md 1.11). Up to version 12 an empty source counts as one value
a row. On a wider target it is then an error of the form, at step 8 of
7.1: `a source of 1 values a row on setRn, which reads U` (8.1).

**4.3** The values of a source must fit the registers they are written to,
the keys of a transformation, as SPEC.md 3.6.5 defines, or the levels of a
detune (SPEC.md 3.10.7). A value that does not is an error of the
structure (8.3).

---

## 5. The registers

**5.1** `registers` has a column `rn` for each register Rn that the tune
sets (SPEC.md 2).

| Key | Register field | Range |
|---|---|---|
| `r0`, `r2`, `r4` | Tone A, B, C low byte | 0 to 255 |
| `r1`, `r3`, `r5` | Tone A, B, C high four bits | 0 to 15 |
| `r6` | Noise period | 0 to 31 |
| `r7` | Mixer, six bits | 0 to 63 |
| `r8`, `r9`, `r10` | Volume A, B, C | 0 to 31 |
| `r11`, `r12` | Envelope period, low then high byte | 0 to 255 |
| `r13` | Envelope shape | 0 to 15 |

**5.2** An emitter writes only the columns that are used. For a register
without a column every cell counts as -1.

**5.3** A cell of -1 leaves the register as it is, and any other number is
the value the row sets (1.9). A number above the range is an error of the
structure, and so is one below -1 in a version up to 12 (8.3).

**5.4 Syncs.** `syncs` has a column `a`, `b` or `c` for voice A, B or C,
and so has `syncSteps`. Only the columns that are used are written. In
`syncs` a cell is 1 where the row syncs the voice (SPEC.md 3.9), and 0
otherwise (8.1). For a voice without a column every cell counts as 0.

**5.5 Sync lengths.** In versions 13 to 17 a cell of `syncSteps` is the
new sync length of the voice, 1 to 16, or -1 where the length stays the
same (SPEC.md 1.6, 3.9.1). Another number is an error of the structure
(8.3).

In version 12 each cell is the length at that row, and 1 where the column
is left out. A reader turns these into changes. A row sets a length where
its cell differs from the row before it, with 1 before row 0. The repeat
row also sets a length that differs from the last row. An invalid length
over several rows is reported at the row that sets it (8.3).

---

## 6. The effects

**6.1** `timerA` to `timerD` each have the columns of one timer. This
table is for versions 13 to 17, and 6.8 for the versions before them. T is
the timer. S is the number of sources, M the number of transformations and
B the number of detunes. V is the number of rows of the source, 1 for copy
from frame (SPEC.md 3.8). A cut in a change must fit every source that
starts on T.

| Key | Supplied value | Meaning |
|---|---|---|
| `source` | 0 to S | Source number (1.7), 0 for copy from frame (SPEC.md 3.8) |
| `target` | 0 to 34 | 0 to 13 select `setRn`, 14 to 24 select two or three registers, 25 to 30 select sync targets, 31 to 34 select pitch targets (SPEC.md 3.1.2) |
| `prescaler` | 4, 10, 16, 50, 64, 100 or 200 | Timer divisor |
| `count` | 0 to 255 | Timer data register |
| `timerReset` | 1 | Reset timer |
| `placeReset` | 1 | Reset place |
| `deferred` | 1 | Defer start (SPEC.md 3.5) |
| `mapping` | Object of columns `r0` to `r13`, `level` and `shape` (6.7) | Mapping part per register, level part and shape part |
| `first` | 0 to V - 1 | First row of cut (SPEC.md 3.7.1) |
| `last` | `first` to V - 1 | Last row of cut |
| `note` | 0 to 16,383 | Entry of the scale that the timer plays (SPEC.md 3.10.3) |
| `detune` | 1 to B | Detune number (1.7, SPEC.md 3.10.3) |
| `stop` | 1 | Stop timer |
| `claimRestore` | 1, 2 or 3 | 1 claims timer T, 2 restores it, 3 claims and restores it (SPEC.md 1.6, 4.7) |

Version 14 has two columns in place of `claimRestore`. `claim` is 1 at
a row that claims timer T, and `restore`, after it, 1 at a row that
restores it.

**6.2 Which operation does a row have?** A row sets a field where the cell
is another number than -1, after the runs are expanded. For a column that
is left out every cell counts as -1. A 0 is a value: source 0, and part 0
for the identity. Each part of `mapping` is a separate field. The first
condition that matches selects the operation.

| Condition | Operation |
|---|---|
| `stop` = 1 | Stop |
| `source` supplied | Start |
| Any field from `target` through `detune` supplied | Change |
| Otherwise | None |

`claimRestore` is separate from the operation, and a row can have both.
Bit 0 is a claim and bit 1 a restore, and -1 is neither. With 3 the tune
has timer T for that frame alone, from the claim before the timer
operations to the restore after the register writes (SPEC.md 4.2).

**6.3** The columns are read and written in the order of 6.1. Only the
timers and columns that are used are written, those with a claim or a
restore included. A file has the fields as the tune has them: a value that
repeats the kept value is written, and a field that is left out stays left
out.

**6.4** Each column is checked as it is read (6.6, 6.7), and the
combinations after that. These are errors of the form, in this order
(8.1).

1. A cell of `timerReset`, `placeReset`, `deferred` or `stop` other than 1
   (set) or -1 (clear). In version 14 also of `claim` and `restore`.
2. A cell of `claimRestore` other than 1, 2, 3 or -1.
3. A stop with another field of an operation.
4. A `target` or `deferred` without a `source`.
5. One of `first` and `last` without the other.

**6.5** A start with a `target` of -1 has the kept target (SPEC.md 1.7).

**6.6** The values of a field have these limits.

| Field | Valid values | Failure |
|---|---|---|
| `target` | 0 to 13 in version 3, 0 to 24 in 4 to 9, 0 to 27 in 10 to 12, 0 to 30 in 13 to 15, 0 to 34 from 16 | Form (8.1) |
| `source` through version 8 | 1 to S | Form |
| `source` in versions 9 to 12 | 0 to S | Form |
| `source` in versions 13 to 17 | 0 to S after expanding runs below -1 (1.9) | Structure (8.3, SPEC.md 1.11) |
| `prescaler` | One of the seven divisors (6.1) | Form |
| `count` | 0 to 255 | Structure |
| Rate | At most 125,000 ticks per second (SPEC.md 3.3) | Structure |
| Cut | 0 ≤ `first` ≤ `last` < V (SPEC.md 3.7.1) | Structure |
| `note` | 0 to 16,383 | Structure |
| `detune` | 1 to B (6.1) | Structure |

**6.7 Mappings.** In versions 13 to 17 `mapping` is an object with a
column for each part that a row sets. The columns of registers come first,
in `r0` to `r13` order. In version 17 `level` follows for the level part,
and `shape` for the shape part (SPEC.md 3.10.4). A cell is -1 where the
part stays the same, 0 for the identity, and n for transformation n. Every
cell is a whole number (1.4, 8.1), and one above M is an error of the
structure (8.3, SPEC.md 1.11). A `mapping` without columns is left out.

**6.8 Up to version 12** a column `shape` selects the operation. It
replaces `stop` and `claimRestore`. The cells that the operation does not
use are -1.

| `shape` | Operation | Read in this order |
|---|---|---|
| -1 | Leave effect unchanged | none |
| 0 | Start | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping`, `first`, `last` |
| 1 | Retune | `prescaler`, `count`, `timerReset`, `placeReset` |
| 2 | Stop | none |
| 3 | Remap with both resets clear | `mapping` |
| 4 | Recut with both resets clear | `first`, `last` |

`shape` is read first, and then only the columns of its row in this table,
in that order. Those columns are required (2.4, 6.6, 8.1). In the resets
and `deferred`, 1 is set and any other whole number is clear.

Note: in version 12 a retune also started a timer that was idle and had no
source. Under the [playback rules](SPEC.md#4-what-a-frame-does) of today a
`Change` leaves an idle timer idle (SPEC.md 4.3).

In versions 7 to 12 a start and a remap have a `mapping`. It is 0 where
every part is the identity. Otherwise it is an array of parts, 0 to M, in
target order, with at least one that is not 0 (7.1, 8.1).

- A start sets the target, and a part for each register of the target. Up
  to version 6 every part is the identity.
- A remap sets part i for register i of every target that is started on
  the timer (SPEC.md 3.1.1). A remap on a timer without any start is
  skipped: the row then has no operation on that timer. Its
  transformations still count in the numbering of 6.9.
- A retune and a recut leave the parts as they are.

**6.9 Lists up to version 12.** The reader numbers the sources and the
transformations again, from 1, in the order in which they are first used.
It goes through the rows, and in each row through timers A to D.

| List | First use | Merge when equal |
|---|---|---|
| Sources | Start | Name, ordered rows and repeat setting, including absence |
| Transformations | Start or remap, parts from 0 | Name and ordered entries |

An unused entry is an error, unless it is equal to a used one (8.1). The
numbers in the operations follow the new lists, and 0 stays 0, for copy
from frame and the identity.

Note: the tools of version 12 wrote their lists in this order already.

---

## 7. Reading

**7.1** This is the order in which a file is read, and so the order in
which errors are found. The first error of the form ends the reading
(8.1). Errors of the structure are reported together (8.3).

1. Parse the first JSON value (1.3).
2. Read `format`, the text `ymxs`.
3. Read `version` as a whole number from 3 to 17 (2.4).
4. Read `tunes`. Apply steps 5 to 11 to each object in array order.
5. Read `rows` as a whole number R. Above 1,048,576 is an error (8.1).
   Below 1 the table is empty (SPEC.md 1.11). Report R as supplied
   (8.1).
6. Read `sources`. Per source read the `values` array, `name` text,
   rows in order (below), then `repeat`. From version 7 read
   `transformations` next. Per transformation read the `entries`
   array, `name` text, then each whole number in order. From version
   16 read `toneScale`, `buzzerScale` and `detunes` next, each where
   present. Per scale read `period`, then `octave`, as whole numbers.
   A detune is read as a transformation is.
7. Read optional register and sync objects in the order below.
   Require R whole-number cells per column (1.9), read from 0.
8. Read present timers from `timerA` to `timerD` as below.
9. Read `title`, `composer` and `writer` as text, then `author` and
   `comments` as text where present, `rate` as a whole number, then
   `repeat`. Both here and in step 6 accept a whole
   number, `null` or omission for `repeat`.
10. In versions 7 to 12 require mapping 0 or one part per target
    value. Check each start against its target and each remap against
    every start on its timer (6.8). Through version 12 check list
    use (6.9).
11. Build each row with its registers, syncs, lengths, operations,
    claims and restores.
12. Check the complete multi in SPEC.md 1.12 order (8.3).

**Step 6.** For each row of a source, the first of these that applies is
an error (8.1).

1. Array in version 3.
2. Array length outside 2 to 3.
3. Array element other than a whole number.
4. Row other than a whole number or array.

The widths of the rows are compared after that. In the error, N is the
width of row 0 and K the first other width.

**Step 7.** The version is checked before each object is read.

| Object | Versions | Column order and values |
|---|---|---|
| `registers` | All | `r0` to `r13`, -1 for unchanged (5.3) |
| `syncs` | From 10 | `a` to `c`, 0 or 1 (5.4) |
| `syncSteps` | From 12 | `a` to `c`, absolute lengths in 12, changes thereafter (5.5) |
| `evenSyncs` | 11 only | As `syncs`, 1 for length 2 and 0 for length 1. Convert as in 5.5. |

**Step 8.** Except in version 14 reject `claim`, then `restore`.
Through version 14 then reject `claimRestore`, and through version 15
`note`, then `detune`. Read rows 0 to R - 1. For each column check
required presence, array length R after expansion (1.9), then cell type
before value. Require whole numbers except for legacy mapping arrays.

- Versions 13 to 17 use 6.1 order, and the order of 6.7 within
  `mapping` (6.4 to 6.7).
- Through version 12 require `shape` from -1 to 2, also allowing 3
  from version 7 and 4 from version 8. Read selected fields in 6.8
  order, `deferred` from version 5, `mapping` from 7 and `first` and
  `last` from 8. Apply 6.6 limits.
- For legacy mappings require 0 or an array of whole numbers.
  For arrays require a nonzero element before checking each part
  against 0 to M in order. After each legacy start on source 1 to S
  check width against target (SPEC.md 3.1.1, 3.2.1).

---

## 8. Errors

**8.1** Only the first error of the form is reported, as one line (7.1).
The last two conditions of the table are the exception. They are reported
for every unstarted source, in the order of `sources`, and then for every
unused transformation, in the order of `transformations`.

- KEY is the key. COL is the column name. T is a timer letter.
  V is a voice key (`a`, `b` or `c`) in `syncs`, `syncSteps` or `evenSyncs`.
- N, L and S are numbers. R is the row count as read, even if zero or
  negative. I is a tune row, J a source row. K is an entry key or the
  second width in a source width mismatch.
- M counts transformations. P counts mapping parts. `rN` is a mapping key,
  N from 0 to 13. In version 17 it is also `level` or `shape`. `setRn` is
  the target name (SPEC.md 3.1.2).
- W is source width, 1 for an empty source (4.2). U is target width.
- NAME is the name of a source, transformation or detune, escaped per
  SPEC.md 1.12.

X is the value in the file, as JSON without whitespace between tokens.
Numbers are spelled as in the file, and strings are escaped as in 9.7.
These cases are different.

| Case | X |
|---|---|
| Absent key | `null` |
| Array in place of `toneScale`, `buzzerScale`, `registers`, `syncs`, `syncSteps`, `evenSyncs`, `timerT` or `mapping` | `an array` |
| `a tree of X` | Text without its surrounding quotes |
| Object with a key twice | The key once, with its last value (9.1), at the place of the first |

**Form errors**

A dot separates an object from its key. A condition on the type of a key
is about a key that is present, unless it lists a missing one too. A whole
number is that of 1.4.

| condition | the line |
|---|---|
| Input that is not UTF-8. Line L, from 1, has the first such byte, HH in hexadecimal | `this is not UTF-8: line L has the byte HH` |
| Invalid JSON | `this is not JSON: ` followed by the parser's report |
| Missing or non-text `format` | `format is X, and this form requires a text` |
| `format` text other than `ymxs` | `a tree of X, and this reads ymxs` |
| `version` missing or not a whole number | `version is X, and this form requires a whole number` |
| `version` outside 3 to 17 | `version N, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16 or 17` |
| Version 3. Array row in `values` | `source NAME has a row of several values, and version 3 has one value a row` |
| Missing or non-array `tunes`, `sources` or `values` | `KEY is X, and this form requires an array` |
| Versions 7 to 17. Missing or non-array `transformations` or `entries` | `KEY is X, and this form requires an array` |
| From version 16. Non-array `detunes` | `detunes is X, and this form requires an array` |
| `rows` or `rate` missing or not a whole number | `KEY is X, and this form requires a whole number` |
| `rows` above 1,048,576 | `the tune has R rows, and a tune has 1 to 1048576` |
| Missing or non-text `title`, `composer`, `writer` or source `name` | `KEY is X, and this form requires a text` |
| Non-text `author` or `comments` | `KEY is X, and this form requires a text` |
| Versions 7 to 17. Missing or non-text `name` of a transformation or detune | `KEY is X, and this form requires a text` |
| `repeat` present, neither `null` nor a whole number | `repeat is X, and this form requires a row number or null` |
| Scalar or array element in `values` not a whole number | `NAME at row J is X, and this form requires a whole number`, X that element |
| Versions 7 to 17. Entry not a whole number | `NAME at entry K is X, and this form requires a whole number`, X that element |
| From version 16. Non-object `toneScale` or `buzzerScale` | `KEY is X, and this form requires a period and an octave` |
| From version 16. `period` or `octave` missing or not a whole number | `KEY is X, and this form requires a whole number` |
| `values` array row of length N outside 2 to 3 | `a row of N values in source NAME, and a row is a number or two or three values` |
| Source row widths N ≠ K | `source NAME has rows of N and of K values, and a source has one shape` |
| Non-object `registers` | `registers is X, and this form requires a column a register` |
| Non-object `timerT` | `timerT is X, and this form requires a column a part of an effect` |
| Through version 13. `timerT.claim` present | `timerT claim, and version N has no claims` |
| Through version 13. `timerT.restore` present | `timerT restore, and version N has no restores` |
| Versions 15 to 17. `timerT.claim` present | `timerT claim, and version N has claimRestore` |
| Versions 15 to 17. `timerT.restore` present | `timerT restore, and version N has claimRestore` |
| Through version 13. `timerT.claimRestore` present | `timerT claimRestore, and version N has no claims` |
| Version 14. `timerT.claimRestore` present | `timerT claimRestore, and version 14 has claim and restore` |
| Through version 15. `timerT.note` present | `timerT note, and version N has no notes` |
| Through version 15. `timerT.detune` present | `timerT detune, and version N has no detunes` |
| Non-array `registers.rN` | `rN is X, and this form requires a column` |
| `registers.rN` length L ≠ R | `rN is L values long, and the tune has R rows` |
| `registers.rN` cell not a whole number | `rN at row I is X, and this form requires a whole number` |
| Through version 9. `syncs` present | `syncs, and version N has no syncs` |
| Non-object `syncs` | `syncs is X, and this form requires a column a voice` |
| Non-array `syncs.V` | `syncs V is X, and this form requires a column` |
| `syncs.V` length L ≠ R | `syncs V is L values long, and the tune has R rows` |
| `syncs.V` cell not a whole number | `syncs V at row I is X, and this form requires a whole number` |
| `syncs.V` value outside 0 to 1 | `syncs V at row I is N, and a sync is 0 or 1` |
| Through version 11. `syncSteps` present | `syncSteps, and version N has no sync lengths` |
| Non-object `syncSteps` | `syncSteps is X, and this form requires a column a voice` |
| Non-array `syncSteps.V` | `syncSteps V is X, and this form requires a column` |
| `syncSteps.V` length L ≠ R | `syncSteps V is L values long, and the tune has R rows` |
| `syncSteps.V` cell not a whole number | `syncSteps V at row I is X, and this form requires a whole number` |
| Except version 11. `evenSyncs` present | `evenSyncs, and version N has no even syncs` |
| Non-object `evenSyncs` | `evenSyncs is X, and this form requires a column a voice` |
| Non-array `evenSyncs.V` | `evenSyncs V is X, and this form requires a column` |
| `evenSyncs.V` length L ≠ R | `evenSyncs V is L values long, and the tune has R rows` |
| `evenSyncs.V` cell not a whole number | `evenSyncs V at row I is X, and this form requires a whole number` |
| `evenSyncs.V` value outside 0 to 1 | `evenSyncs V at row I is N, and an even sync is 0 or 1` |
| Through version 12. Missing `shape` or selected column | `Timer T has no "COL" column` |
| Non-array timer column | `Timer T's COL is X, and this form requires a column` |
| Timer column length L ≠ R | `Timer T's COL is L values long, and the tune has R rows` |
| Timer cell outside `mapping` not a whole number | `Timer T's COL at row I is X, and this form requires a whole number` |
| Through version 6. `shape` outside -1 to 2 | `row I sets shape N on Timer T, and a shape is -1, 0, 1 or 2` |
| Version 7. `shape` outside -1 to 3 | `row I sets shape N on Timer T, and a shape is -1, 0, 1, 2 or 3` |
| Versions 8 to 12. `shape` outside -1 to 4 | `row I sets shape N on Timer T, and a shape is -1, 0, 1, 2, 3 or 4` |
| Versions 13 to 17. Flag outside {1, -1} (6.4) | `timerT COL at row I is N, and COL is 1 or -1` |
| Versions 15 to 17. `claimRestore` outside {1, 2, 3, -1} (6.4) | `timerT claimRestore at row I is N, and claimRestore is 1, 2, 3 or -1` |
| Versions 13 to 17. `stop` = 1 with another operation field COL (first in 6.1 order) | `row I stops Timer T and sets COL, and a stop sets no field` |
| Versions 13 to 17. `source` = -1 with `target` or `deferred` (COL is first supplied) | `row I sets COL on Timer T without a source, and COL is a field of a start` |
| Versions 13 to 17. Cut bound COL supplied without OTHER | `row I sets COL on Timer T without OTHER, and a cut is the two together` |
| `source` outside 1 to S through version 8 or 0 to S in versions 9 to 12 | `row I starts source N, and the tune runs S` |
| Versions 7 to 12. Start or remap `mapping` other than 0 or an array of whole numbers | `Timer T's mapping at row I is X, and this form requires 0 or an array of whole numbers` |
| Versions 7 to 12. Empty or all-zero `mapping` array on start or remap | `Timer T's mapping at row I is X, and a mapping of the identity in every part is 0` |
| Versions 7 to 12. `mapping` element outside 0 to M | `row I maps through transformation N, and the tune has M` |
| Version 3. `target` > 13 | `target N, and version 3 reaches 0 to 13` |
| Version L from 4 to 9. `target` > 24 | `target N, and version L reaches 0 to 24` |
| Version L from 10 to 12. `target` > 27 | `target N, and version L reaches 0 to 27` |
| Version L from 13 to 15. `target` > 30 | `target N, and version L reaches 0 to 30` |
| Otherwise `target` outside 0 to 34 | `no target N: a tune reaches 0 to 34` |
| `prescaler` outside the seven divisors | `no prescaler divides by N: a timer's are 4, 10, 16, 50, 64, 100 and 200` |
| Versions 13 to 17. Non-object `mapping` | `Timer T's mapping is X, and this form requires a column a register` |
| Versions 13 to 17. Non-array `mapping.rN` | `Timer T's mapping rN is X, and this form requires a column` |
| Versions 13 to 17. `mapping.rN` length L ≠ R | `Timer T's mapping rN is L values long, and the tune has R rows` |
| Versions 13 to 17. `mapping.rN` cell not a whole number | `Timer T's mapping rN at row I is X, and this form requires a whole number` |
| Through version 12. Start with source width W ≠ target width U | `a source of W values a row on setRn, which reads U` |
| Versions 7 to 12. Mapping width P > 0 and P ≠ U. For a remap use the first mismatching start on that timer in row order | `row I: Timer T: a mapping of P parts on setRn, which reads U` |
| Through version 12. Unstarted source | `source N, NAME, is started by no row, and a source a tune does not run is dropped where this form is read` |
| Versions 7 to 12. Unused transformation | `transformation N, NAME, is used by no row, and a transformation a tune does not map through is dropped where this form is read` |

**8.2** Where the file, a tune, a source, a transformation or a detune is
another value than an object, it counts as an empty object. The error is
then its first missing key.

| Object | Diagnostic |
|---|---|
| File | `format is null, and this form requires a text` |
| Tune | `rows is null, and this form requires a whole number` |
| Source | `values is null, and this form requires an array` |
| Transformation or detune | `entries is null, and this form requires an array` |

Empty input is not JSON. For the scales, registers, syncs, timers and
mappings, 8.1 has an error for a value that is not an object.

**8.3** Step 12 of 7.1 reports every error of the structure (SPEC.md 1.11)
in the order of SPEC.md 1.12. An empty `tunes` is an empty multi (2.3).
The line of a tune starts with `tune N: `, and an error of a source is
reported at each of its starts. In `transformation P, NAME: ` and
`detune A, NAME: `, P and A are the numbers in the two lists of the tune
(3.4), after 6.9 for a version up to 12.

**8.4** A tune that breaks a rule for writers can be read. The check
reports it as a warning after the reading (SPEC.md 6.5, tools.md 6).

---

## 9. Layout

This section is for an emitter whose files are equal, byte for byte, to
those of the tools.

**9.1 A reader** allows any JSON whitespace between tokens and any order
of the keys. Where a key is there twice, the last value counts.

**9.2** The *depth* d of the file is 1, and one more inside each array or
object. The *indent* at depth d is 2d spaces.

| Depth | Contents | Layout |
|---|---|---|
| 1 | File | 9.3 |
| 2 | `tunes` | 9.5 |
| 3 | Tune | 9.3 |
| 4 | `sources`, `transformations`, `detunes` | 9.5 |
| 4 | `toneScale`, `buzzerScale`, `registers`, `syncs`, `syncSteps`, `timerA` to `timerD` | 9.3 |
| 5 | Source, transformation, detune | 9.4 |
| 5 | `mapping` object | 9.3 |
| 5 | Columns | 9.6 |
| 6 | `values`, `entries` and `mapping` columns | 9.6 |
| 7 | A pair or triple in `values` | 9.6 |

**9.3** An object is `{`, then one `"key": value` a line at the indent of
d, with a comma after each but the last. `}` is on a separate line at the
indent of d - 1. An empty object is `{}`.

**9.4** A source, a transformation or a detune is on one line, with a
comma and a space between its members. Only `values` and `entries` can
continue on further lines (9.6). For example,
`{"name": "square 13", "repeat": 0, "values": [13,0]}`.

**9.5** An array at depths 2 to 4 has the line breaks, commas and indents
of 9.3, with brackets. An empty array is `[]`.

**9.6** An array at depths 5 to 7 has commas without spaces. After every
20 elements, where more follow, a line feed and the indent of d come after
the comma. A run (1.9), a pair or a triple counts as one element. An empty
array is `[]`.

**9.7** A number is a decimal integer, with a sign only where it is
negative. A `repeat` of a table that plays once is `null`. Text is in
double quotes, with these characters escaped.

| Character | Output |
|---|---|
| Double quote | `\"` |
| Backslash | `\\` |
| U+0008 | `\b` |
| U+000C | `\f` |
| U+000A | `\n` |
| U+000D | `\r` |
| U+0009 | `\t` |
| Other U+0000 to U+001F | `\u00XX` with two upper-case hexadecimal digits |
| All others | Unchanged |

**9.8** The file ends with one line feed (U+000A) after the last `}`.

**9.9** A file that follows these rules, in the version of 2.1 for its
multi, is written again as the same text. A file of another version is
written in the version of 2.1.

---

## 10. The example

**10.1** This is `doc/tunes/example.json`. Timer A starts a square wave on
voice A at row 0, has a new count at row 1, and stops at row 3.

```json
{
  "format": "ymxs",
  "version": 15,
  "tunes": [
    {
      "title": "Four rows, one square",
      "composer": "",
      "writer": "by hand",
      "rate": 50,
      "rows": 4,
      "repeat": 0,
      "sources": [
        {"name": "square 13", "repeat": 0, "values": [13,0]}
      ],
      "transformations": [],
      "registers": {
        "r0": [163,142,251,89],
        "r1": [2,12,4,2],
        "r2": [238,-3],
        "r7": [56,48,-1,56],
        "r8": [-3,12]
      },
      "timerA": {
        "source": [1,-3],
        "target": [8,-3],
        "prescaler": [50,50,-2],
        "count": [60,61,-2],
        "timerReset": [1,-3],
        "placeReset": [1,-3],
        "mapping": {
          "r8": [0,-3]
        },
        "first": [0,-3],
        "last": [1,-3],
        "stop": [-3,1]
      }
    }
  ]
}
```

**10.2** The tune has columns for five of the fourteen registers, nine
fields of Timer A and one register of its mapping. The `[-3,12]` in `r8`
is a run of three rows that leave R8 out, and then a row that sets it to
12 (1.9). On those three rows the ticks of Timer A write R8. `deferred` is
left out, because its flag is clear in every row (6.3).

| Row | Timer A after expansion |
|---|---|
| 0 | A start on R8 with both resets. The 0 in `mapping.r8` is the identity. The cut 0 to 1 is all of `square 13`. |
| 1 | A change of the count to 61. This row also sets the prescaler, to the same 50. Both resets are clear. |
| 2 | Every cell is -1, and the effect continues. |
| 3 | A stop. Every other cell is -1, as a stop requires. The row sets R8 itself, after the stop. |

SPEC.md 7.6 has the record of this tune frame by frame, and csv.md 8 the
same tune as `doc/tunes/example.csv`.

**10.3 A fade.** [fade.json](tunes/fade.json) has the volume tables `V15`
to `V0` (SPEC.md 3.6.5) as its `transformations`, and each row of the fade
selects the next one. `mapping` has a column for each register. The last
column of this table has the same parts in target order.

| Row | Operation | Register mapping | Parts |
|---|---|---|---|
| 0 | Timer A starts `square 15` on `setR8` | `r8` selects `V15` | `[1]` |
| 1 to 15 | Change Timer A while the source runs | `r8` selects `V14` down to `V0` | `[2]` through `[16]` |
| 16 | Stop Timer A | Unset | `-1` |
| 16 | Timer B starts `chord` on `setVoiceA` | Identity for tone (`r0`, `r1`), `V10` for volume (`r8`) | `[0,0,6]` |
| 23 | Stop Timer B | Unset | `-1` |

**Why does the chord have another timer?** Before version 13 a remap had to
fit every start on its timer, so the fade on `setR8` and the chord on
`setVoiceA` needed two. The example keeps them. From version 13 on one
timer can do both, because a change sets the part of R8 alone (SPEC.md
3.6.6).

**10.4 A vibrato.** [vibrato.json](tunes/vibrato.json) plays four notes on
voice A with one effect, which moves the pitch around each note. Its source
`sine` has 32 rows with levels 0 to 14. Level 7 is the note itself, because
both detunes have 0 for it, and `wide` has twice the distances of `narrow`.
The tone scale has 512 entries in an octave, so note 2048 is an octave above
note 1536 (SPEC.md 3.10.2).

| Row | Operation | Note | Period of the note | Detune |
|---|---|---|---|---|
| 0 | Timer A starts `sine` on `pitchToneA` | 1536 | 478 | `narrow` |
| 16 | Change of the note | 1707 | 379 | `narrow` |
| 32 | Change of the note | 1835 | 319 | `narrow` |
| 48 | Change of the note | 2048 | 239 | `narrow` |
| 56 | Change of the detune | 2048 | 239 | `wide` |

The source plays on from its place at each change. No row sets R0 or R1,
because the start and the ticks write them (SPEC.md 3.10.4, 3.10.5).
