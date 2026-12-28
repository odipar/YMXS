# CSV

This is the CSV file of a YMXS tune, for editing in a spreadsheet. The
file is a list of blocks. Each block has a heading such as
`### registers`, a line with the names of its columns, and then its rows.

**What do I edit?**

| To change | Edit |
|---|---|
| The title, the speed or the loop | The row under `### tune` (3.4) |
| What a frame writes to the sound chip | The line with that `row` under `### registers` (3.7) |
| An effect on a timer | The line with that `row` under `### timerA` to `### timerD` (3.9) |
| The waveform or sample of an effect | The rows under the `### value` of its `### source` (3.6) |
| How far each level of a pitch effect is from its note | The rows under the `### step` of its `### detune` (3.15) |

**Why are some rows missing?** A row of the tune has a line only in the
blocks where it does something. An empty cell leaves its register or field
as it is. Section 8 has [an example](#8-the-example), and
[example.csv](tunes/example.csv) is a whole tune.

[SPEC.md](SPEC.md#the-ymxs-format) has the versions that the tools read
and write, and [section 7](#7-the-two-forms) compares this file with the
JSON. Every clause is normative, except section 8 and the sentences after
`Note:`.

---

## 1. Terms

**1.1** The terms are those of SPEC.md, and of json.md 1.1 and 1.2.

**1.2** A file is UTF-8, and other bytes are an error (5.1). A reader
skips one byte order mark (U+FEFF) at the beginning. A *line* ends at a
line feed (U+000A) or at the end of the file. One carriage return (U+000D)
at the end of a line is dropped, and any other is part of the line.

**1.3** *White space* is any character with the Unicode property
White_Space. A *blank line* has only white space and commas, or is empty
(2.1).

**1.4** A *heading line* starts with `###`. The *name* of the block is the
rest of that line, without the white space before it and without the white
space and commas after it.

**1.5** A *block* is a heading line, a *column line* with the *column
names*, and then *row lines* (2.2).

**1.6** A *cell* is one field of a line (2.3). An *empty cell* has zero
characters. A *quoted cell* starts with `"`.

**1.7** A *whole number* is digits `0` to `9`, with an optional `+` or `-`
before them, from -2,147,483,648 to 2,147,483,647. White space around it
is dropped.

**1.8** Tunes are numbered from 1. In each tune the sources are numbered
from 1, and so are the transformations and the detunes, each in block
order. In `registers` and the timer blocks, `row` is the number of a tune
row, from 0. In `comments`, `value`, `entry` and `step` the order of the
lines counts, from 0. The `row`, `key` and `level` cells there are for
people, and a reader ignores them.

---

## 2. Lines and cells

**2.1** A reader skips a blank line, with one exception. In a `source`,
`transformation` or `detune` block without a row yet, a blank line with a
comma is a row of empty cells. It is a source without a name that plays
once, for example.

**2.2** The first line that is not blank is a heading. After a heading come
the column line and the rows, up to the next heading or the end of the
file.

**2.3** The commas outside quotes separate the cells. A file with another
separator, such as a semicolon, is an error.

- A `"` opens a quoted cell only as the first character of the cell.
  Elsewhere in an unquoted cell it is an ordinary character.
- Inside quotes a comma is part of the cell, and `""` is one `"`. A single
  `"` closes the quotes. Text between it and the next comma is added to
  the cell.
- Without a closing quote the cell runs to the end of the line.

**2.4** A cell belongs to the column at the same position. The order of
the columns is free. Where a name is there twice, the first counts. A
column of section 3 that is missing counts as empty cells, and so does a
cell missing at the end of a line. A reader ignores a column that section
3 does not list, and extra cells.

**2.5** An emitter quotes a cell that has a comma or a double quote in it,
that starts with `#`, or that starts or ends with white space. It puts
double quotes around the cell and doubles each `"` inside. A line of one
empty cell is written as `""` (2.1). Any other cell is written as it is.
Note: an unquoted `###` at the start of a line would open a block. A
spreadsheet can leave these quotes out when it saves the file. A tune
title, or the name of a source, a transformation or a detune, that starts
with `###` is then read as a heading line.

**2.6** A line feed ends the line, also inside quotes, so a cell cannot
have a line feed or a carriage return in it (5.4). The comments of a tune
have a row for each of their lines (3.4).

---

## 3. The blocks

**3.1** A file starts with one `multi` block. Each tune follows, with
these blocks in this order.

1. `tune`
2. `comments` for a tune with comments
3. `source` then `value` for each source in number order (SPEC.md 1.9)
4. `transformation` then `entry` for each transformation in number order
5. `scale` for a tune with a scale
6. `detune` then `step` for each detune in number order
7. `registers`
8. `timerA` through `timerD` for timers used, claimed or restored

**3.2** A tune ends at the next `tune` block or at the end of the file. A
reader allows its other blocks in any order, as long as a `value` comes
after its `source`, an `entry` after its `transformation` and a `step`
after its `detune`. It reads the timers last (4.1 step 6).

**3.3** `multi` has one row. A number in a cell is always a whole number
(1.7).

| Column | Cell | Meaning |
|---|---|---|
| `format` | `ymxs` | Format identifier |
| `version` | [Supported version](SPEC.md#the-ymxs-format) (json.md 2.4) | Structure version |
| `tunes` | Tune count | For people, ignored by a reader |

**3.4** `tune` has one row.

| Column | Cell | Meaning |
|---|---|---|
| `title` | Text | Title |
| `composer` | Text | Composer |
| `writer` | Text | Program or person that produced the tune |
| `rate` | ≥ 1 | Player calls per second |
| `rows` | R, 1 to 1,048,576 | Row count |
| `repeat` | 0 to R - 1 or empty | Repeat row or play once |
| `author` | Text | Person who made the tune, for a tune with an author |

The `author` column is there only for a tune with an author, after
`repeat`. A tune with comments has a `comments` block, with a row for each
line of the comments. Its columns are `row`, the number of the line from 0,
and `line`, the text of the line. An empty line has an empty `line` cell.

**3.5** `source` has one row. The nth `source` block of a tune is source
n. Its V rows are in the `value` block after it (3.6).

| Column | Cell | Meaning |
|---|---|---|
| `name` | Text | Display and reports only |
| `repeat` | 0 to V - 1 or empty | Repeat row or play once |

**3.6** `value` has the rows of the source before it. A second `value`
block continues the same source.

| Column | Cell | Meaning |
|---|---|---|
| `row` | Whole number | Source row from 0, output only |
| `value` | Whole number | Single value |
| `value1` to `valueU` | Whole numbers | U = 2 or 3 values in target register order, or level and shape for `pitchBuzzer` |

The values must fit the registers they are written to, the keys of a
transformation or the levels of a detune (json.md 4.3).

A source without rows is an error of the structure at each of its starts
(5.3, SPEC.md 1.11). Up to version 12 an empty source counts as one value
a row. On a wider target it is then an error of the form, at step 6 of
4.1: `a source of 1 values a row on setRn, which reads U` (5.1).

**3.7** `registers` has a line for each row of the tune that sets a
register, syncs a voice or sets a sync length (6.2). An empty cell leaves
its register, voice or length as it is. In version 12 an empty length is a
length of 1 (3.8).

| Column | Filled cell | Operation |
|---|---|---|
| `row` | 0 to R - 1 (required) | Select tune row |
| `r0` to `r13` | Register range (json.md 5.1) | Write that register |
| `syncA`, `syncB`, `syncC` | `1` | Sync the voice (SPEC.md 3.9) |
| `syncStepsA`, `syncStepsB`, `syncStepsC` | 1 to 16 | Set sync length (SPEC.md 1.6, 3.9.1) |

**3.8** Several `registers` lines can have the same `row`, also in
different blocks. They are combined, and the last filled cell of each
column counts. In version 12 a length that is still empty then is 1
(json.md 5.5). A length outside 1 to 16 is an error of the structure
(5.3).

**3.9** `timerA` to `timerD` each have a line for every row with an
operation, a claim or a restore on that timer (6.2). In versions 13 to 17
an empty cell leaves its field out, and the empty cell of a flag is a
clear flag.

In this table T is the timer and R the number of rows of the tune. S is
the number of sources, M the number of transformations and B the number of
detunes. V is the number of rows of the source, 1 for copy from frame. A
cut in a change must fit every source that starts on T.

| Column | Filled cell | Meaning |
|---|---|---|
| `row` | 0 to R - 1 (required) | Tune row |
| `source` | 0 to S | Start source. Use 0 for copy from frame (SPEC.md 3.8). |
| `target` | 0 to 34 | Start target (SPEC.md 3.1.2). Use 0 to 13 for `setRn`, 14 to 24 for two or three registers, 25 to 30 for sync, 31 to 34 for pitch. |
| `prescaler` | 4, 10, 16, 50, 64, 100 or 200 | Prescaler divisor |
| `count` | 0 to 255 | Timer data register |
| `timerReset` | `1` | Set `timerReset` |
| `placeReset` | `1` | Set `placeReset` |
| `deferred` | `1` | Defer start (SPEC.md 3.5) |
| `mapping` | Pairs `rN:k`, `level:k` and `shape:k` (3.10) | Map Rn (N = 0 to 13), or the level or the shape of a pitch target, through transformation k (1 to M) or identity (0) (json.md 6.7) |
| `first` | 0 to V - 1 | First cut row (SPEC.md 3.7.1) |
| `last` | `first` to V - 1 | Last cut row |
| `note` | 0 to 16,383 | Entry of the scale that the timer plays (SPEC.md 3.10.3) |
| `detune` | 1 to B | Detune number (SPEC.md 3.10.3) |
| `stop` | `1` | Stop |
| `claimRestore` | `1`, `2` or `3` | `1` claims Timer T, `2` restores it, `3` claims and restores it (SPEC.md 1.6, 4.7) |

Version 14 has two columns in place of `claimRestore`. `claim` is `1`
at a row that claims Timer T, and `restore`, after it, `1` at a row that
restores it.

The first condition that matches selects the operation. `claimRestore` is
separate from it, and a line can have both (json.md 6.2).

| Condition | Operation |
|---|---|
| `stop` = `1` | Stop |
| `source` filled | Start |
| Any field from `target` through `detune` filled | Change |
| Otherwise | Leave the effect unchanged |

**3.10** In versions 13 to 17 the cells of a line are checked in the order
of 3.9 (4.1 step 6). `timerReset`, `placeReset`, `deferred` and `stop` are
exactly `1` or empty, and in version 14 so are `claim` and `restore`.
`claimRestore` is exactly `1`, `2`, `3` or empty. These combinations are
errors, in this order (json.md 6.4).

1. A stop with another field of an operation.
2. A `target` or `deferred` without a `source`. A start with an empty
   `target` is allowed, and has the kept target (json.md 6.5).
3. One of `first` and `last` without the other.

A `mapping` cell has one or more parts, separated by white space.

- **Versions 13 to 17.** Each part is a pair such as `r8:6`: a register
  `r0` to `r13`, a colon and a whole number (1.7). In version 17 a pair
  can have `level` or `shape` in place of the register, for the level part
  or the shape part (SPEC.md 3.10.4). `r8:6 level:2` sets two parts. An
  empty cell leaves every part as it is. A malformed pair, a cell of white
  space alone and a part listed twice are errors (5.1). A number outside 0
  to M is an error of the structure (SPEC.md 1.11).
- **Versions 7 to 12.** The cell is `0` where every part is the identity.
  Otherwise it is a list of parts in target order (json.md 6.8). `0 0 6`
  maps the third value through transformation 6, for example. A list of
  zeros alone is an error (5.1).

Up to version 12 a `shape` column selects the operation, in place of
`stop` (json.md 6.8). A reader reads only the cells in this table for that
shape, in this order, and leaves out the fields that the version does not
have. The other cells are empty.

| `shape` | Operation | Read in this order |
|---|---|---|
| 0 | Start | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping`, `first`, `last` |
| 1 | Retune | `prescaler`, `count`, `timerReset`, `placeReset` |
| 2 | Stop | none |
| 3 | Remap with both resets clear | `mapping` |
| 4 | Recut with both resets clear | `first`, `last` |

In those versions a reset or `deferred` is set by 1, and clear for any
other whole number. Every row of this table with the version of the file
applies (5.1, json.md 2.4).

| Version | Rule |
|---|---|
| 15 to 17 | Reject `claim` and `restore` columns. |
| 13 to 16 | Reject the pairs `level:k` and `shape:k` in `mapping`. |
| Through 15 | Reject `note` and `detune` columns, targets 31 to 34 and unknown blocks `scale`, `detune` and `step` (4.1 step 5). |
| 14 | Read `claim` and `restore` columns (3.9). Reject a `claimRestore` column. |
| Through 13 | Reject `claim`, `restore` and `claimRestore` columns. |
| Through 12 | Reject targets 28 to 30. |
| Through 11 | Reject `syncStepsA` to `syncStepsC`. |
| 11 only | Read `evenSyncA` to `evenSyncC` as `1` for length 2 or empty for length 1. Convert as in json.md 5.5 for version 12. |
| All except 11 | Reject even sync columns. |
| Through 9 | Reject `syncA` to `syncC` and targets 25 to 27. |
| Through 8 | Reject source 0. |
| Through 7 | Skip `first` and `last`. Use the whole table. Reject shape 4. |
| Through 6 | Skip `mapping`. Use identity. Reject shape 3 and unknown blocks `transformation` and `entry` (4.1 step 5). |
| 3 and 4 | Skip `deferred` and treat it as clear. |
| 3 | Require one value per source row and targets 0 to 13. |

Every line of a timer is checked, in file order. Where a timer has several
lines for one row, only the last counts, with its empty cells. This is
another rule than that of `registers`, which combines its lines (3.8).

**3.11** `transformation` has one row. The nth `transformation` block of a
tune is transformation n.

| Column | Cell | Meaning |
|---|---|---|
| `name` | Text | Display and reports only |

**3.12** `entry` has the entries of the transformation before it. A second
`entry` block continues the same transformation. A number of entries
outside 1 to 256 is an error of the structure (SPEC.md 1.11, 3.6.1 and
section 5.3).

| Column | Cell | Meaning |
|---|---|---|
| `key` | Whole number | Entry index from 0, output only |
| `entry` | 0 to 255 | Value written for this key (SPEC.md 3.6.1) |

**3.13** `scale` has one row for each scale of the tune, the tone scale
first. A second row with the same `target`, also in another `scale` block,
is an error (5.1).

| Column | Cell | Meaning |
|---|---|---|
| `target` | `tone` or `buzzer` | Scale of `pitchToneA` to `pitchToneC`, or scale of `pitchBuzzer` (SPEC.md 3.10.1) |
| `period` | Whole number, in the range of json.md 3.9 | Period of entry 0, times 65,536 |
| `octave` | 128, 256, 512, 1024, 2048, 4096, 8192 or 16384 | Number of entries in an octave |

**3.14** `detune` has one row. The nth `detune` block of a tune is detune
n.

| Column | Cell | Meaning |
|---|---|---|
| `name` | Text | Display and reports only |

**3.15** `step` has the entries of the detune before it. A second `step`
block continues the same detune. A number of entries outside 1 to 16 is an
error of the structure (SPEC.md 1.11 and section 5.3).

| Column | Cell | Meaning |
|---|---|---|
| `level` | Whole number | Level from 0, output only |
| `step` | Whole number | Distance of this level from the note, in entries of the scale (SPEC.md 3.10.3) |

---

## 4. Reading

**4.1** This is the order in which a file is read, and so the order in
which errors are found. The first error of the form ends the reading
(5.1). Errors of the structure are reported together (5.3).

1. Split into lines and blocks (2.1, 2.2). Reject missing names,
   commas in names, missing column lines and nonblank lines before
   the first heading.
2. Require `multi` first with one row line. Check `format` = `ymxs`,
   then whole number `version` from 3 to 17 (json.md 2.4).
3. At end of file go to step 9. Otherwise require `tune` next.
   Apply steps 4 to 8 per tune from 1 (3.2).
4. Require one `tune` row line. Read integer `rows` R. Above 1,048,576
   is an error (5.1). Below 1 the table is empty (SPEC.md 1.11).
   Report R as supplied (5.1).
5. Read blocks in file order as below, then check source widths.
6. Read saved timer blocks in file order as below.
7. Read `title`, `composer`, `writer` and `author` as text, and join
   the `line` cells of the `comments` rows in file order with line
   feeds. Then read `rate` and any filled `repeat` as whole numbers.
8. For versions 7 to 12 check mapping widths (json.md 7.1 step 10).
   Through version 12 rebuild both lists in first-use order,
   merging equal entries. For each original entry without a match
   in the rebuilt list, report an error. Renumber references
   (json.md 6.9). Otherwise retain both lists.
9. Check the complete multi in SPEC.md 1.12 order (5.3).

**Step 5.** Apply version restrictions in 3.10. Reject unlisted blocks.

| Block | Read in this order |
|---|---|
| `source` | Require one row line. Open a source with `name` and `repeat`. |
| `value` | Append to the latest source. Read `value` if filled, else `value1`, then filled `value2` and `value3`. Require whole numbers (3.6). |
| `transformation` from version 7 | Require one row line. Open a transformation with `name`. |
| `entry` from version 7 | Append each `entry` (a whole number) to the latest transformation (3.12). |
| `scale` from version 16 | Per line require `target` `tone` or `buzzer`, and one that the tune does not have yet. Then read `period` and `octave` as whole numbers (3.13). |
| `detune` from version 16 | Require one row line. Open a detune with `name`. |
| `step` from version 16 | Append each `step` (a whole number) to the latest detune (3.15). |
| `registers` | Read `row` (0 to R - 1), filled registers and lengths as whole numbers. Require 1 for filled sync and even sync cells (3.7, 3.8). |
| Names beginning `timer` | Save for step 6. |

After the last block, visit each source in order and each row from 0. For
each row report a width K other than the width N of row 0 (5.1), and then,
in version 3, a row of two or three values.

**Step 6.** Allow only `timerA` to `timerD`. Except in version 14 reject
`claim`, then `restore`. Through version 14 then reject `claimRestore`,
and through version 15 `note`, then `detune`. Read `row` as a whole number
from 0 to R - 1 per line. Require a listed prescaler whenever supplied
(3.9).

- **Versions 13 to 17.** Check filled cells in 3.9 order. Require
  whole numbers except for flags, `claimRestore` and `mapping`. Require
  targets 0 to 30, and from version 16 targets 0 to 34. Check
  combinations last (3.10, json.md 6.4).
- **Through version 12.** Require `shape` 0 to 2, also allowing 3
  from version 7 and 4 from version 8. Require whole numbers for
  selected cells except `mapping` (3.10). Check sources 0 to S
  (1 to S through version 8) and targets 0 to 13 in version 3,
  0 to 24 in 4 to 9 and 0 to 27 in 10 to 12.
- **Legacy mappings.** Require one or more whole numbers, at least
  one nonzero if several. Check each against 0 to M in order.
  After a legacy start on source 1 to S check width against target
  (SPEC.md 3.1.1, 3.2.1).

**4.2** A missing `title`, `composer`, `writer`, `author` or `name` column
is an empty text, and a tune without a `comments` block has empty
comments. A missing `repeat` column is an empty cell: the table plays
once.

---

## 5. Errors

**5.1** Only the first error of the form is reported, as one line (4.1).
The last two conditions of the table are the exception. They are reported
for every unstarted source, and then for every unused transformation, both
in block order.

- LINE is the input line. CELL is the cell from 2.3, preserving each `"`.
- NAME is the block name as read. For lines beginning `source` or
  `transformation`, escape the source or transformation name per
  SPEC.md 1.12.
- WHAT and COL are column names. OTHER is the other of `first` and `last`.
- T is a timer letter. P counts mapping parts. `rN` identifies register
  0 to 13. `setRn` is the target name (SPEC.md 3.1.2).
- N and K are numbers. I and X are row numbers. R, S and M count tune
  rows, sources and transformations.
- W is source width, 1 for an empty source (3.6). U is target width.

| condition | the line |
|---|---|
| Input that is not UTF-8. Line L, from 1, has the first such byte, HH in hexadecimal | `this is not UTF-8: line L has the byte HH` |
| Empty heading name | `a table with no name: LINE` |
| Comma in heading name | `the table name "NAME" has a comma in it: a name is alone on its line, and the column names on the line after it` |
| Heading followed by another heading or end of file | `the "### NAME" table names no columns: the line after the name is the column names` |
| Nonblank line before first heading | `a row before any table opens: LINE` |
| First block name beginning `multi`, and a `;` in the first cell of its column line (2.3) | `the separator is ";", and this reads ","` |
| First block missing or other than `multi` | `the first table is not "### multi"` |
| `multi` row count K ≠ 1 | `the multi table has K rows, and one row opens it` |
| `format` other than `ymxs` | `a text of CELL, and this reads ymxs` |
| `version` outside 3 to 17 | `version N, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16 or 17` |
| Version 3. Filled `value2` or `value3` cell in a `value` block | `source NAME has a row of several values, and version 3 has one value a row` |
| Block between `multi` and first `tune` | `a "### NAME" table before any tune opens` |
| `tune` row count K ≠ 1 | `tune N is opened by K rows, and one row opens it` |
| `rows` above 1,048,576 | `the tune has R rows, and a tune has 1 to 1048576` |
| `source` row count K ≠ 1 | `tune N opens a source with K rows, and one row opens it` |
| `value` before first `source` in tune | `tune N opens values before any source` |
| Versions 7 to 17. `transformation` row count K ≠ 1 | `tune N opens a transformation with K rows, and one row opens it` |
| Versions 7 to 17. `entry` before first `transformation` in tune | `tune N opens entries before any transformation` |
| From version 16. `target` of a `scale` row other than `tone` and `buzzer` | `target is "CELL", and this form requires tone or buzzer` |
| From version 16. Second `scale` row with the same `target` in tune | `tune N sets the CELL scale twice` |
| From version 16. `detune` row count K ≠ 1 | `tune N opens a detune with K rows, and one row opens it` |
| From version 16. `step` before first `detune` in tune | `tune N opens steps before any detune` |
| Source row widths N ≠ K | `source NAME has rows of N and of K values, and a source has one shape` |
| `registers` row X outside 0 to R - 1 | `tune N sets a row at row X, and the tune runs R rows` |
| Through version 9. Column WHAT (`syncA` to `syncC`) present in `registers` | `WHAT, and version N has no syncs` |
| Filled `syncA` to `syncC` cell other than `1`, WHAT its column | `WHAT at row X is CELL, and a sync is 1 or empty` |
| Through version 11. Column WHAT (`syncStepsA` to `syncStepsC`) present in `registers` | `WHAT, and version N has no sync lengths` |
| Except version 11. Column WHAT (`evenSyncA` to `evenSyncC`) present in `registers` | `WHAT, and version N has no even syncs` |
| Filled `evenSyncA` to `evenSyncC` cell other than `1`, WHAT its column | `WHAT at row X is CELL, and an even sync is 1 or empty` |
| Block outside version list in 4.1 step 5 | `tune N opens a "### NAME" table, which this form does not have` |
| Block name beginning `timer` other than `timerA` to `timerD` | `tune N opens a "### NAME" table, and a timer is timerA to timerD` |
| Through version 13. Timer column `claim` present | `timerT claim, and version N has no claims` |
| Through version 13. Timer column `restore` present | `timerT restore, and version N has no restores` |
| Versions 15 to 17. Timer column `claim` present | `timerT claim, and version N has claimRestore` |
| Versions 15 to 17. Timer column `restore` present | `timerT restore, and version N has claimRestore` |
| Through version 13. Timer column `claimRestore` present | `timerT claimRestore, and version N has no claims` |
| Version 14. Timer column `claimRestore` present | `timerT claimRestore, and version 14 has claim and restore` |
| Through version 15. Timer column `note` present | `timerT note, and version N has no notes` |
| Through version 15. Timer column `detune` present | `timerT detune, and version N has no detunes` |
| Timer row X outside 0 to R - 1 | `tune N sets an effect at row X, and the tune runs R rows` |
| Through version 6. `shape` outside 0 to 2 | `row I sets shape N of an effect, and a shape is 0, 1 or 2` |
| Version 7. `shape` outside 0 to 3 | `row I sets shape N of an effect, and a shape is 0, 1, 2 or 3` |
| Versions 8 to 12. `shape` outside 0 to 4 | `row I sets shape N of an effect, and a shape is 0, 1, 2, 3 or 4` |
| Versions 13 to 17. Filled flag COL other than `1` (3.10) | `timerT COL at row I is CELL, and COL is 1 or empty` |
| Versions 15 to 17. Filled `claimRestore` other than `1`, `2` and `3` (3.10) | `timerT claimRestore at row I is CELL, and claimRestore is 1, 2, 3 or empty` |
| Versions 13 to 17. `stop` = `1` with another operation field COL, first in 3.9 order excluding `row` | `row I stops Timer T and sets COL, and a stop sets no field` |
| Versions 13 to 17. Empty `source` with filled `target` or `deferred`. COL is the first filled | `row I sets COL on Timer T without a source, and COL is a field of a start` |
| Versions 13 to 17. Cut bound COL filled without OTHER | `row I sets COL on Timer T without OTHER, and a cut is the two together` |
| `source` outside 1 to S through version 8 or 0 to S in versions 9 to 12 | `row I starts source N, and the tune runs S` |
| Versions 7 to 12. Missing `mapping` number or part other than a whole number | `mapping is "CELL", and this form requires a whole number a part` |
| Versions 7 to 12. Several `mapping` parts, all zero | `mapping is "CELL", and a mapping of the identity in every part is 0` |
| Versions 13 to 16. Malformed `rN:k` pair (3.10) or white space alone in `mapping` | `mapping is "CELL", and this form requires pairs rN:k` |
| Version 17. Malformed pair (3.10) or white space alone in `mapping` | `mapping is "CELL", and this form requires pairs rN:k, level:k or shape:k` |
| Versions 13 to 17. Repeated register rN in `mapping` | `mapping is "CELL", and it sets rN twice` |
| Version 17. Repeated `level` or `shape` in `mapping`, COL its name | `mapping is "CELL", and it sets COL twice` |
| Versions 7 to 12. `mapping` part outside 0 to M | `row I maps through transformation N, and the tune has M` |
| Version 3. `target` > 13 | `target N, and version 3 reaches 0 to 13` |
| Version K from 4 to 9. `target` > 24 | `target N, and version K reaches 0 to 24` |
| Version K from 10 to 12. `target` > 27 | `target N, and version K reaches 0 to 27` |
| Version K from 13 to 15. `target` > 30 | `target N, and version K reaches 0 to 30` |
| Otherwise timer `target` outside 0 to 34 | `no target N: a tune reaches 0 to 34` |
| `prescaler` outside the seven divisors | `no prescaler divides by N: a timer's are 4, 10, 16, 50, 64, 100 and 200` |
| Through version 12. Start with source width W ≠ target width U | `a source of W values a row on setRn, which reads U` |
| Invalid whole number (5.2) | `WHAT is "CELL", and this form requires a whole number` |
| Versions 7 to 12. Mapping width P > 0 and P ≠ U. For a remap use the first mismatching start on that timer in row order | `row I: Timer T: a mapping of P parts on setRn, which reads U` |
| Through version 12. Unstarted source | `source N, NAME, is started by no row, and a source a tune does not run is dropped where this form is read` |
| Versions 7 to 12. Unused transformation | `transformation N, NAME, is used by no row, and a transformation a tune does not map through is dropped where this form is read` |

**5.2** These cells are read as whole numbers. In the error WHAT is the
name of the column. For `timerReset`, `placeReset` and `deferred` up to
version 12 it is `true or false`.

| Block | Cells |
|---|---|
| `multi` | `version` |
| `tune` | `rows`, `rate` and filled `repeat` |
| `source` | Filled `repeat` |
| `value` | `value` or, if empty, `value1`. Also filled `value2` and `value3` (4.1 step 5). |
| `entry` | `entry` |
| `scale` | `period` and `octave` |
| `step` | `step` |
| `registers` | `row`, filled `r0` to `r13` and `syncStepsA` to `syncStepsC` |
| Timer, versions 13 to 17 | `row` and filled numeric fields (`source`, `target`, `prescaler`, `count`, `first`, `last`, `note`, `detune`). Check flags, `claimRestore` and `mapping` separately (3.10). |
| Timer, through version 12 | `row`, `shape` and selected fields except `mapping` (3.10) |

A number that is missing or empty is an error at the first line that needs
it (2.4).

- `version`, `rows` and `rate` are needed by the one row of their block.
- `row`, `shape`, `entry`, `step`, the two numbers of a scale and the
  values of a source are needed by every line. Where `value` and `value1`
  are both empty, the error is about `value1`.
- A field of a timer up to version 12 is needed by the first line whose
  `shape` uses it. A missing `mapping` is `mapping is "", and this form
  requires a whole number a part`.

**5.3** Step 9 of 4.1 reports every error of the structure (SPEC.md 1.11)
in the order of SPEC.md 1.12. A file without a `tune` block is an empty
multi. The line of a tune starts with `tune N: `, and an error of a source
is reported at each of its starts. In `transformation P, NAME: ` and
`detune A, NAME: `, P and A are the numbers in the two lists of the tune
(3.11, 3.14), after json.md 6.9 for a version up to 12.

**5.4** An emitter goes through the blocks in the order of 3.1, and stops
at the first text with a line feed or a carriage return in it. This
includes a carriage return in a line of the comments. The error is one
line, with the value escaped as a NAME in SPEC.md 1.12.

| Error | Message |
|---|---|
| Multiline value | `a value with a line feed or a carriage return in it, which this form cannot write: <value>` |

**5.5** A tune that breaks a rule for writers can be read (SPEC.md 6,
json.md 8.4).

---

## 6. Writing

This section is for an emitter whose files are equal, byte for byte, to
those of the tools.

**6.1** The blocks are in the order of 3.1. Each is `### ` and its name,
then its columns in the order of section 3, then its rows. Every line ends
with U+000A. One blank line separates two blocks, and the file ends after
its last row.

**6.2** `registers` is always there, also without rows. It has a column
for every register, and for a sync or a sync length only the columns that
are used. A timer has a block where a row has an operation, a claim or a
restore on it. That block has every column of 3.9, except that `note`,
`detune` and `claimRestore` are each there only where a cell of that
column is filled. The lines are in the order of their `row` (3.7, 3.9).

**6.3** A number is a decimal integer, with a sign only where it is
negative. A field that is left out, a clear flag, and the `repeat` of a
table that plays once are empty cells. A set flag is `1`. A value that
repeats the kept value is written. The pairs `rN:k` are in register order,
and `level:k` and then `shape:k` come after them, with one space between
two pairs. 2.5 defines the quotes.

**6.4** A file that follows these rules, in the version of json.md 2.1 for
its multi, is written again as the same text.

---

## 7. The two forms

**7.1** Both files have the same structure, so a conversion reads one and
writes the other, in the version of json.md 2.1. A file of an older
version is first read by the rules for that version, which include the new
numbers of json.md 6.9 up to version 12. The numbers and texts of the tune
stay the same.

Cell i of a JSON column, after the runs are expanded, is the cell at `row`
i in the CSV. A -1 there is an empty cell here. A row of the tune that
leaves everything in a block out has no line in that block. The voice `v`
in a JSON key, `a` to `c`, is V in a CSV column, `A` to `C`.

| JSON (json.md) | CSV |
|---|---|
| `format` | `format` in `multi` (`ymxs`) |
| `version` | `version` in `multi` (json.md 2.1) |
| Length of `tunes` | `tunes` in `multi` (output only) |
| `tunes[n - 1]` | Tune n and its blocks |
| `title`, `composer`, `writer`, `rate`, `rows` | Same cells in `tune` |
| `author` | Same cell in `tune`, the column is left out if absent or empty (3.4) |
| `comments` | `comments` block, a row for each line, left out if absent or empty (3.4) |
| Tune or source `repeat` | Same cell, empty for `null` |
| `sources[n - 1]` | Source n with `name` and following `value` block |
| `values[j]` | `value` at row j (3.6) |
| `transformations[n - 1]` | Transformation n with `name` and following `entry` block |
| `entries[k]` | `entry` at key k |
| `toneScale`, `buzzerScale` | Row of `scale` with `target` `tone`, `buzzer` |
| `detunes[n - 1]` | Detune n with `name` and following `step` block |
| `entries[k]` of a detune | `step` at level k |
| Register `rn` | `rn`, empty for -1 or an absent column |
| `syncs.v` | `syncV`, 1 for 1, empty for 0 |
| `syncSteps.v` | `syncStepsV`, empty for -1 |
| Absent sync or length column | Omit that column |
| `timerT` | Same block, omitted if absent |
| Timer field | Same cell, empty for -1 |
| `timerT.mapping.rN` | Include `rN:k` in `mapping` for k other than -1 (6.3) |
| `timerT.mapping.level` | Include `level:k` in the same way |
| `timerT.mapping.shape` | Include `shape:k` in the same way |

**7.2** A file of the tools, converted to the other form and back, is the
same text again, in the version of json.md 2.1 (6.4, json.md 9.9). A file
from elsewhere has the same structure afterwards. A tune whose text has a
line feed or a carriage return in it cannot be converted to CSV (5.4).

---

## 8. The example

**Why is row 2 missing?** In the CSV of
[*Hydrophobic Sealant*](../README.md#change-where-the-music-loops), row 2
sets no register, and Timer A plays on without a new operation. The row
still lasts one frame, but has no line in either block. Lines in two
blocks belong together where their `row` is the same (7.1).

| Tune row | `registers` | `timerA` |
|---|---|---|
| 1 | Set R0, R1 and R7 | Start source 1 on R8 |
| 2 | No line | No line |
| 3 to 5 | No lines | Start sources 2, 3 and 4 in order |
| 6 | Set R0, R1, R7 and R8 | Stop before the register writes |

In the JSON, the empty `r8` cell on row 1 and the four missing lines are
[one run](json.md#1-terms) of five cells.

**8.1** [example.csv](tunes/example.csv) is the tune of four rows in
[json.md 10](json.md#10-the-example).

```
### multi
format,version,tunes
ymxs,15,1

### tune
title,composer,writer,rate,rows,repeat
"Four rows, one square",,by hand,50,4,0

### source
name,repeat
square 13,0

### value
row,value
0,13
1,0

### registers
row,r0,r1,r2,r3,r4,r5,r6,r7,r8,r9,r10,r11,r12,r13
0,163,2,238,,,,,56,,,,,,
1,142,12,,,,,,48,,,,,,
2,251,4,,,,,,,,,,,,
3,89,2,,,,,,56,12,,,,,

### timerA
row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,stop
0,1,8,50,60,1,1,,r8:0,0,1,
1,,,50,61,,,,,,,
3,,,,,,,,,,,1
```

**8.2** The `title` is in quotes because it has a comma in it.

| Row | Timer A |
|---|---|
| 0 | A start with both resets set and `deferred` clear. `r8:0` is the identity, so the tune needs no `transformation` block. The cut 0 to 1 is all of `square 13`. |
| 1 | A change of the count to 61. The line also sets the prescaler, to the same 50. The other cells are empty, so both resets are clear. |
| 2 | The effect continues, and the timer has no line. The line in `registers` sets R0 and R1. |
| 3 | A stop. Only `row` and `stop` are filled. |

**8.3** [vibrato.csv](tunes/vibrato.csv) is the tune of
[json.md 10.4](json.md#10-the-example). It has a `scale` block with the tone
scale, and a `detune` and a `step` block for each detune (3.13 to 3.15). In
`timerA` the lines of rows 16, 32 and 48 have only a `note`, and the line of
row 56 has only a `detune`.
