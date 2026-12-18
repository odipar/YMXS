# CSV

Open [example.csv](tunes/example.csv) in a spreadsheet. Each heading
begins a block. The next line lists columns. Keep one row per line
and leave omitted register writes blank.

CSV encodes version 14 of the [structure](SPEC.md). See
[section 7](#7-the-two-forms) for the corresponding [JSON](json.md)
values. Section 8 and sentences beginning `Note:` are informative.
All other clauses are normative.

---

## 1. Terms

**1.1** Use the terms in SPEC.md and json.md 1.1 and 1.2. The reader
and emitter here use CSV. Clause 1.5 defines a *block*.

**1.2** A *file* is UTF-8 text. Skip one initial byte order mark
(U+FEFF). A *line* ends at a line feed (U+000A) or the end of the
file. Strip one trailing carriage return (U+000D) from each line.
Preserve any other carriage returns.

**1.3** *White space* has the Unicode property White_Space. A *blank
line* is empty or contains only white space and commas. Note: this
includes separators padded with commas by a spreadsheet.

**1.4** A *heading line* begins with `###`; its *name* is the text after
`###` with leading white space, and trailing white space and `,`, removed.

**1.5** A *block* is a heading line, the *column line* after it, and the
*row lines* after that (2.2); its name is the heading line's, and the
cells of the column line are the *column names*.

**1.6** A *cell* is one value of a line as 2.3 splits it; an *empty cell* is
the empty text; a *quoted cell* begins with `"`.

**1.7** A *whole number* in a cell is an optional `+` or `-` and the
digits `0` to `9`, -2,147,483,648 to 2,147,483,647, with any white space
before and after it, which a reader removes.

**1.8** Number tune blocks from 1. Within each tune, number sources
and transformations separately from 1. Use block order throughout.
Number tune rows, source rows and transformation entries from 0, in
file order. Each entry number is its lookup key.

---

## 2. Lines and cells

**2.1** Skip blank lines with one exception. In a `source` or
`transformation` block, count a blank line containing a comma as
the first row if the block has yet to supply a row. Its cells are
empty. This represents, for example, an unnamed source that plays once.

**2.2** After skipping blank lines, require a heading first. Each
heading opens a block. Read a column line, then row lines until the
next heading or the end of the file.

**2.3** Split at commas outside quotes.

- Only a double quote at the start of a cell opens a quoted cell.
  Keep quotes in unquoted cells as ordinary characters.
- Within quotes, keep commas and decode each `""` as one `"`. A single
  `"` closes the quoted part. Append any following text up to the
  next comma or the end of the line.
- If the closing quote is missing, continue decoding the quoted
  text through the end of the line. A line with all its commas
  inside quotes forms one cell.

**2.4** A row cell belongs to the column at the same index in the column
line. A reader finds columns by name, using the first occurrence of a
duplicate name. Missing cells and absent columns read as empty cells.
The reader skips cells beyond the last column name and columns outside
the block's list in section 3.

**2.5** Quote a cell if it contains a comma or double quote, begins
with `#`, or begins or ends with white space. Enclose it in double
quotes and double each internal quote. Emit other cells unchanged,
except that a single empty cell on a row must be `""` (2.1).
Note: an unquoted `###` at the start of a line opens a block.

**2.6** A value of the structure containing a line feed or a carriage return
is an error of the emitter (5.4). A reader reads a line feed as the end of a
line in every position, a quoted cell included.

---

## 3. The blocks

**3.1** Emit one `multi` block first. For each tune, emit these blocks
in order.

1. `tune`
2. `source` then `value` for each source in number order (SPEC.md 1.9)
3. `transformation` then `entry` for each transformation in number order
4. `registers`
5. `timerA` through `timerD` for timers used, claimed or restored

**3.2** Read from each `tune` block to the next or end of file. Accept
any order within a tune. Attach `value` to the latest preceding `source`
and `entry` to the latest preceding `transformation`. Require both
predecessors when applicable. Read timer blocks last (4.1 step 6).

**3.3** The `multi` block has one row line:

| column | cell | meaning |
|---|---|---|
| `format` | `ymxs` | this form |
| `version` | the whole number 14, or 13, 12, 11, 10, 9, 8, 7, 6, 5, 4 or 3 for a file of a version before it (json.md 2.4) | the version of the structure |
| `tunes` | a whole number | the number of tunes; an emitter emits it, and a reader skips it |

**3.4** A `tune` block has one row line; R is the value of `rows`:

| column | cell | meaning |
|---|---|---|
| `title` | text | the tune's title |
| `composer` | text | the tune's composer |
| `writer` | text | the program or the person that produced the tune |
| `rate` | a whole number, 1 upward | the tune's rate: the frames a second the player is called at |
| `rows` | a whole number R, 1 upward | the row count |
| `repeat` | a whole number from 0 to R minus 1, or empty | the repeat row; an empty cell marks a tune that plays once |

**3.5** A `source` block has one row line and opens a source, the n-th
`source` block of a tune opening source n; V is the number of values of
the source (3.6):

| column | cell | meaning |
|---|---|---|
| `name` | text | the source's name; a report names a source by it, and a player skips it |
| `repeat` | a whole number from 0 to V minus 1, or empty | the row the source repeats to; an empty cell marks a source that plays once |

**3.6** A `value` block has one row line a value of the source it
belongs to, its `value` cells being rows 0 upward of that source; where
several `value` blocks belong to one source, their values continue in
file order, and V counts all of them:

| column | cell | meaning |
|---|---|---|
| `row` | a whole number | the row number of the value within the source; an emitter emits it, and a reader skips it |
| `value` | a whole number, 0 to the most of the register of every target the tune's rows start the source on through the identity, and a key, 0 to the last key of the transformation, through a transformation, in the mapping of each start and of every change of the mapping on its timer (json.md 4.3, SPEC.md 3.6.5) | the value of that row, where the source has one value a row; a source of several has `value1` to `valueU` in its place |
| `value1` to `valueU` | a whole number in the range of register i of those targets through the identity, and a key, 0 to the last key of the transformation, through a transformation, in the mapping of each start and of every change of the mapping on its timer (json.md 4.3, SPEC.md 3.6.5), U the values a row of the source, 2 or 3 | value i of that row; a source of two values a row has `value1` and `value2`, and one of three has `value3` beside them |

A source with no `value` block, or whose `value` blocks have no row line,
is a source of no rows, an error of the structure (SPEC.md 1.11, 5.3). In
a file of version 12 or before it reads as one value a row, and on a
target of two or three registers its line is `a source of 1 values a row
on setRn, which reads U` of 5.1, which ends the reading (4.1 step 6).

**3.7** Emit one `registers` row line per tune row that writes a
register, syncs a voice or sets a sync length (6.2). Use the ranges in
json.md 5.1.

| column | cell | meaning |
|---|---|---|
| `row` | a whole number from 0 to R minus 1 | the row of the tune |
| `r0` to `r13` | empty, or a whole number in the range of the register | empty: the row leaves that register unchanged; a number: the value the row sets that register to |
| `syncA`, `syncB`, `syncC` | empty, or 1 | empty: the row leaves the square of voice A, B or C as it is; 1: the row syncs that voice (SPEC.md 3.9) |
| `syncStepsA`, `syncStepsB`, `syncStepsC` | empty, or a whole number from 1 to 16 | empty: the row leaves the sync length of voice A, B or C; a number: the sync length the row sets (SPEC.md 1.6, 3.9.1); in a file of version 12, empty or 1 is a length of 1 at the row, read as json.md 5.5 reads a file of version 12 |

**3.8** Apply filled cells to the specified `row` in file order. For
repeated register or length assignments, the last filled cell wins
across all `registers` blocks. A sync cell of 1 syncs the voice. Reject
lengths outside 1 to 16 as structure errors (5.3). In version 12, empty
and 1 both mean length 1 (json.md 5.5).

**3.9** A `timerA`, `timerB`, `timerC` or `timerD` block has a row line a
row of the tune that acts on that timer, claims it or restores it, T the
timer's letter, S the number of `source` blocks of the tune, M the number
of its `transformation` blocks, R the rows of the source of a start, and
of each start on Timer T for the cut of a change; an emitter emits one row
line for each row that acts on the timer, claims it or restores it (6.2).
In a file of version 13 or 14 an empty cell is a field the row leaves:

| column | cell | meaning |
|---|---|---|
| `row` | a whole number from 0 to R minus 1 | the row of the tune |
| `source` | a whole number from 0 to S | the number of the source of a start, 0 for copy from frame (SPEC.md 3.8) |
| `target` | a whole number from 0 to 30 | the target of a start (SPEC.md 3.1.2): 0 to 13 is `setRn`, 14 to 24 the targets of two and three registers, and 25 to 30 the targets of a sync |
| `prescaler` | 4, 10, 16, 50, 64, 100 or 200 | the divisor of the prescaler of a start or a change |
| `count` | a whole number from 0 to 255 | the count of a start or a change, the value of the timer's data register |
| `timerReset` | `1` | `timerReset` of a start or a change set; an empty cell is clear |
| `placeReset` | `1` | `placeReset` of a start or a change set; an empty cell is clear |
| `deferred` | `1` | `deferred` of a start set (SPEC.md 3.5); an empty cell is clear |
| `mapping` | pairs `rN:k` separated by white space (3.10), N 0 to 13 and k a whole number from 0 to M | the parts of the mapping of a start or a change (json.md 6.7): pair `rN:k` the part of register Rn, transformation k, 0 the identity |
| `first` | a whole number from 0 to R minus 1 | the first row of the cut of a start or a change (SPEC.md 3.7.1) |
| `last` | a whole number from `first` to R minus 1 | the last row of that cut |
| `stop` | `1` | a stop |
| `claim` | `1` | a claim of Timer T at the row (SPEC.md 1.6, 4.7); an empty cell is clear |
| `restore` | `1` | a restore of Timer T at the row (SPEC.md 1.6, 4.7); an empty cell is clear |

Apply the first matching operation (json.md 6.2).

| Cells supplied | Operation |
|---|---|
| `stop` = `1` | Stop |
| `source` filled | Start |
| Any other field before `stop` except `row` | Change |
| Otherwise | Leave the effect unchanged |

Independently apply `claim` and `restore` when set to `1`. Missing
columns read as empty cells.

**3.10** Check cells in 3.9 order (4.1 step 6). For versions 13 and 14,
flags `timerReset`, `placeReset`, `deferred`, `stop`, `claim` and
`restore` must be exactly `1` or empty. Then check combinations in
json.md 6.4 order, treating filled cells as supplied. An empty start
target retains the previous target (json.md 6.5).

For `mapping`, trim surrounding white space and split at runs of white
space.

- **Versions 13 and 14.** An empty cell preserves all parts. Otherwise
  require pairs such as `r8:6 r10:6`, each a register `r0` to `r13`,
  colon and whole number (1.7). Reject malformed pairs, white space
  alone and duplicate registers (5.1). Numbers outside 0 to M are
  structure errors (SPEC.md 1.11).
- **Versions 7 to 12.** A single `0` selects identity throughout.
  Otherwise use the array in json.md 6.8. For example, `0 0 6` maps the
  third value through transformation 6. Reject multiple zeros alone
  (5.1).

Through version 12, use `shape` instead of `stop` (json.md 6.8).

| `shape` | operation | the cells it selects, in read order | the cells that are empty |
|---|---|---|---|
| 0 | a start that sets every field | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping`, `first`, `last` | none |
| 1 | a retune: a change of the prescaler and the count | `prescaler`, `count`, `timerReset`, `placeReset` | `source`, `target`, `deferred`, `mapping`, `first`, `last` |
| 2 | a stop | none | the other ten |
| 3 | a remap: a change of the mapping, both resets clear | `mapping` | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `first`, `last` |
| 4 | a recut: a change of the cut, both resets clear | `first`, `last` | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping` |

Read `shape` first, then only selected cells in table order. For legacy
resets and `deferred`, 1 means true and other whole numbers mean false.

Apply all matching version rules (5.1, json.md 2.4).

| Version | Rule |
|---|---|
| Through 13 | Reject `claim` and `restore` columns. |
| Through 12 | Reject targets 28 to 30. |
| Through 11 | Reject `syncStepsA` to `syncStepsC`. |
| 11 only | Read `evenSyncA` to `evenSyncC` as `1` for length 2 or empty for length 1. Convert as in json.md 5.5 for version 12. |
| All except 11 | Reject even sync columns. |
| Through 9 | Reject `syncA` to `syncC` and targets 25 to 27. |
| Through 8 | Reject source 0. |
| Through 7 | Skip `first` and `last`. Use the whole table. Reject shape 4. |
| Through 6 | Skip `mapping`. Use identity. Reject `transformation` and `entry` as unknown blocks (4.1 step 5). |
| 3 and 4 | Skip `deferred` and treat it as clear. |

For a repeated row number on one timer, replace the entire earlier row
line.

**3.11** A `transformation` block has one row line and opens a
transformation, the n-th `transformation` block of a tune opening
transformation n:

| column | cell | meaning |
|---|---|---|
| `name` | text | the transformation's name, text for display and for reports; a player skips it |

**3.12** An `entry` block appends entries to the preceding transformation,
one per row line in file order. The first entry has key 0. Further
`entry` blocks continue that list; `key` cells are labels and do not
select positions. A transformation without an `entry` block has an empty
list. A count outside 1 to 256 is an error of the structure (SPEC.md
1.11, 3.6.1; 5.3):

| column | cell | meaning |
|---|---|---|
| `key` | a whole number | the key of the entry; an emitter emits it, and a reader skips it |
| `entry` | a whole number from 0 to 255 | the entry of that key, the value written where the value read is the key (SPEC.md 3.6.1) |

---

## 4. Reading

**4.1** Stop at the first form error (5.1). Report structure errors
together (5.3). Return the multi on success.

1. Split into lines and blocks (2.1, 2.2). Reject missing names, commas
   in names, headings without a column line and nonblank lines before
   the first heading.
2. Require `multi` first with one row line. Check `format` = `ymxs`,
   then `version`, a whole number from 3 to 14 (json.md 2.4).
3. Require `tune` next. Number tunes from 1. Apply steps 4 to 8 per tune
   (3.2).
4. Require one `tune` row line. Read `rows` as a whole number R. Below
   1 the table is empty (SPEC.md 1.11). Report R as supplied (5.1).
5. Read the blocks in file order as below, then check source widths.
6. Read deferred timer blocks in file order as below.
7. Read `title`, `composer` and `writer` as text, `rate` as a whole
   number and `repeat` as empty or a whole number.
8. For versions 7 to 12 check mapping part counts (json.md 7.1 step 10).
   Through version 12 verify that each source has a start and each
   transformation a selection (json.md 6.9).
9. After all tunes, check the multi against SPEC.md 2 and 3 (5.3).

**Step 5.** Apply version restrictions in 3.10. Reject unlisted blocks.

| Block | Read in this order |
|---|---|
| `source` | Require one row line. Open a source with `name` and `repeat`. |
| `value` | Append to the latest source. Read `value` if filled, else `value1`, then filled `value2` and `value3`. Require whole numbers (3.6). |
| `transformation` from version 7 | Require one row line. Open a transformation with `name`. |
| `entry` from version 7 | Append each `entry` (a whole number) to the latest transformation (3.12). |
| `registers` | Read `row` (0 to R - 1), filled registers and lengths as whole numbers. Require 1 for filled sync and even sync cells (3.7, 3.8). |
| Names beginning `timer` | Save for step 6. |

After the last block, visit each source in order and each row from 0.
Report a width mismatch with N the width of row 0 and K the first
different width (5.1). Then reject rows of two or three values in
version 3.

**Step 6.** Allow only `timerA` to `timerD`. Through version 13 reject
`claim`, then `restore`. For each row line require `row`, a whole number
from 0 to R - 1.

- **Versions 13 and 14.** Check filled cells in 3.9 order. Require
  whole numbers except for flags and `mapping` (3.10). Require targets
  0 to 30 and one of the seven prescalers. Check combinations last
  (json.md 6.4).
- **Earlier versions.** Require `shape` 0 to 2, also allowing 3 from
  version 7 and 4 from version 8. Read only the selected cells in 3.10
  order, skipping fields excluded by version. Require whole numbers
  except for `mapping`. Check sources 0 to S (1 to S through version 8),
  targets 0 to 13 in version 3, 0 to 24 in 4 to 9 and 0 to 27 in 10
  to 12. Require one of the seven prescalers.
- **Legacy mappings.** Require one or more whole numbers, at least one
  nonzero if several, then check each in order against 0 to M. After a
  legacy start with source 1 to S, verify source width against the
  target (SPEC.md 3.1.1, 3.2.1).

**4.2** Missing `title`, `composer`, `writer` or `name` columns default
to empty text. Missing `repeat` means an empty cell (play once).

---

## 5. Errors

**5.1** An error of the form is a condition of the text that ends the
reading (4.1), reported as one line, except the last two conditions below,
reported once for each unstarted source, in `source` block order, then
once for each unused transformation, in `transformation` block order, one
line each. LINE is the line read; NAME a block's name as read, or, in a
line beginning `source` or `transformation`, a source's or a
transformation's name with each line feed in it written as the two
characters `\n` and each carriage return as `\r`; CELL the characters of a
cell as 2.3 reads them, a `"` among them as it is; WHAT and COL a column
name, and OTHER the other of `first` and `last`; T a timer's letter; P the
parts of a mapping; `rN` a register of a pair, N 0 to 13; N and K numbers;
I and X row numbers; R the row count; S the number of sources; M the
number of transformations; W the values a row of a source, 1 for a source
of no rows (3.6), and U the values its target reads; and `setRn` the
target's name (SPEC.md 3.1.2).

| condition | the line |
|---|---|
| a heading line with no name | `a table with no name: LINE` |
| a heading line whose name has a `,` in it | `the table name "NAME" has a comma in it: a name is alone on its line, and the column names on the line after it` |
| a heading line followed by a heading line or by the end of the text | `the "### NAME" table names no columns: the line after the name is the column names` |
| a line that is not blank before the first heading line | `a row before any table opens: LINE` |
| no block, or a first block not named `multi` | `the first table is not "### multi"` |
| a `multi` block of K row lines other than 1 | `the multi table has K rows, and one row opens it` |
| a `format` cell other than `ymxs` | `a text of CELL, and this reads ymxs` |
| a `version` cell other than 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13 and 14 | `version N, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13 or 14` |
| a row line of a `value` block with its `value2` or `value3` cell filled, in a file of version 3 | `source NAME has a row of several values, and version 3 has one value a row` |
| a block after `multi` and before the first `tune` block | `a "### NAME" table before any tune opens` |
| a `tune` block of K row lines other than 1 | `tune N is opened by K rows, and one row opens it` |
| a `source` block of K row lines other than 1 | `tune N opens a source with K rows, and one row opens it` |
| a `value` block before any `source` block of its tune | `tune N opens values before any source` |
| a `transformation` block of K row lines other than 1, in a file of version 7 to 14 | `tune N opens a transformation with K rows, and one row opens it` |
| an `entry` block before any `transformation` block of its tune, in a file of version 7 to 14 | `tune N opens entries before any transformation` |
| a source whose rows have N values and K values, N other than K | `source NAME has rows of N and of K values, and a source has one shape` |
| a `row` cell of a `registers` block outside 0 to R minus 1 | `tune N sets a row at row X, and the tune runs R rows` |
| a `syncA`, `syncB` or `syncC` column of a `registers` block, WHAT that column, in a file of version 9 or before | `WHAT, and version N has no syncs` |
| a filled `syncA`, `syncB` or `syncC` cell other than `1`, WHAT that column | `WHAT at row X is CELL, and a sync is 1 or empty` |
| a `syncStepsA`, `syncStepsB` or `syncStepsC` column of a `registers` block, WHAT that column, in a file of version 11 or before | `WHAT, and version N has no sync lengths` |
| an `evenSyncA`, `evenSyncB` or `evenSyncC` column of a `registers` block, WHAT that column, in a file of a version other than 11 | `WHAT, and version N has no even syncs` |
| a filled `evenSyncA`, `evenSyncB` or `evenSyncC` cell other than `1`, WHAT that column | `WHAT at row X is CELL, and an even sync is 1 or empty` |
| a block of a tune whose name is none of `source`, `value`, `registers`, a name beginning `timer`, and in a file of version 7 to 14 `transformation` and `entry` | `tune N opens a "### NAME" table, which this form does not have` |
| a block whose name begins `timer` and is not `timerA` to `timerD` | `tune N opens a "### NAME" table, and a timer is timerA to timerD` |
| a `claim` column of a timer block, in a file of version 13 or before | `timerT claim, and version N has no claims` |
| a `restore` column of a timer block, in a file of version 13 or before | `timerT restore, and version N has no restores` |
| a `row` cell of a timer block outside 0 to R minus 1 | `tune N sets an effect at row X, and the tune runs R rows` |
| a `shape` cell other than 0, 1 and 2, in a file of version 6 or before | `row I sets shape N of an effect, and a shape is 0, 1 or 2` |
| a `shape` cell other than 0, 1, 2 and 3, in a file of version 7 | `row I sets shape N of an effect, and a shape is 0, 1, 2 or 3` |
| any other `shape` cell outside 0 to 4, in a file of version 8 to 12 | `row I sets shape N of an effect, and a shape is 0, 1, 2, 3 or 4` |
| a filled `timerReset`, `placeReset`, `deferred`, `stop`, `claim` or `restore` cell other than `1`, COL that column, in a file of version 13 or 14 | `timerT COL at row I is CELL, and COL is 1 or empty` |
| a `stop` cell of `1` in a row line with another cell of an operation but `row` filled, COL the first in the order of 3.9, in a file of version 13 or 14 | `row I stops Timer T and sets COL, and a stop sets no field` |
| a filled `target` or `deferred` cell in a row line whose `source` cell is empty, COL the first of the two, in a file of version 13 or 14 | `row I sets COL on Timer T without a source, and COL is a field of a start` |
| a filled `first` cell with an empty `last` cell, or the reverse, COL the filled one and OTHER the other, in a file of version 13 or 14 | `row I sets COL on Timer T without OTHER, and a cut is the two together` |
| a `source` cell outside 0 to S in a file of version 12 or before, or outside 1 to S in a file of version 8 or before | `row I starts source N, and the tune runs S` |
| a `mapping` cell without a number, or with a part other than a whole number, in a file of version 7 to 12 | `mapping is "CELL", and this form requires a whole number a part` |
| a `mapping` cell of several numbers, each 0, in a file of version 7 to 12 | `mapping is "CELL", and a mapping of the identity in every part is 0` |
| a `mapping` cell with a piece other than a pair of `r0` to `r13`, `:` and a whole number, or of white space alone, in a file of version 13 or 14 | `mapping is "CELL", and this form requires pairs rN:k` |
| a `mapping` cell that names a register twice, rN that register, in a file of version 13 or 14 | `mapping is "CELL", and it sets rN twice` |
| a part of a `mapping` cell outside 0 to M, in a file of version 7 to 12 | `row I maps through transformation N, and the tune has M` |
| a `target` cell above 13 in a file of version 3 | `target N, and version 3 reaches 0 to 13` |
| a `target` cell above 24 in a file of version 4 to 9, K the version | `target N, and version K reaches 0 to 24` |
| a `target` cell above 27 in a file of version 10 to 12, K the version | `target N, and version K reaches 0 to 27` |
| any other `target` cell outside 0 to 30 | `no target N: a tune reaches 0 to 30` |
| a `prescaler` cell other than the seven divisors | `no prescaler divides by N: a timer's are 4, 10, 16, 50, 64, 100 and 200` |
| a start whose source has W values a row on a target that reads U, U other than W, in a file of version 12 or before | `a source of W values a row on setRn, which reads U` |
| a cell read as a whole number that is not one | `WHAT is "CELL", and this form requires a whole number` |
| the mapping of a start of P parts, P of 1 or more and other than the U values its target reads, or of a remap and the target of a start on its timer, the first in row order, in a file of version 7 to 12 | `row I: Timer T: a mapping of P parts on setRn, which reads U` |
| a source no row starts, in a file of version 12 or before | `source N, NAME, is started by no row, and a source a tune does not run is dropped where this form is read` |
| a transformation no row uses, in a file of version 7 to 12 | `transformation N, NAME, is used by no row, and a transformation a tune does not map through is dropped where this form is read` |

**5.2** For a whole-number error, WHAT is the column name. Through
version 12 use `true or false` for `timerReset`, `placeReset` and
`deferred`. Check these cells as whole numbers.

| Block | Cells |
|---|---|
| `multi` | `version` |
| `tune` | `rows`, `rate` and filled `repeat` |
| `source` | Filled `repeat` |
| `value` | `value` or, if empty, `value1`. Also filled `value2` and `value3` (4.1 step 5). |
| `entry` | `entry` |
| `registers` | `row`, filled `r0` to `r13` and `syncStepsA` to `syncStepsC` |
| Timer, versions 13 and 14 | `row` and filled numeric fields (`source`, `target`, `prescaler`, `count`, `first`, `last`). Check flags and `mapping` separately (3.10). |
| Timer, through version 12 | `row`, `shape` and selected fields except `mapping` (3.10) |

An empty required number fails on its row. If both `value` and `value1`
are empty, report `value1`. Missing columns (2.4) fail when first
required.

- `version`, `rows`, `rate` at the block's only row.
- `row`, `shape`, `entry` or both value columns at the first row line.
- Legacy timer fields at the first selecting row. Missing `mapping`
  reads as empty and produces `mapping is "", and this form requires a
  whole number a part`.

Empty `repeat` means play once. Empty registers and sync lengths remain
unchanged, except that an empty length in version 12 means 1.

**5.3** After 4.1 step 9, report all structure errors (SPEC.md 1.11) in
SPEC.md 1.12 order. Zero `tune` blocks means an empty multi. Prefix each
tune line with `tune N: ` and report source errors at every start. In
`transformation F, NAME: ` use the tune's list number F (3.11),
following json.md 6.9 through version 12.

**5.4** An emitter stops at the first text of the structure, in the order of
3.1, with a line feed or a carriage return in it, and reports one line: `a
value with a line feed or a carriage return in it, which this form cannot
write: ` followed by the text, each line feed in it written as the two
characters `\n` and each carriage return as `\r`.

**5.5** A file that breaks a rule of SPEC.md 6 reads into the structure as
any other (json.md 8.4).

---

## 6. Writing

**6.1** Use block order 3.1. Write `### ` followed by the block name,
the column line in section 3 order, then the row lines. Separate blocks
by one blank line. End every line with U+000A, including the last row
line. Omit trailing blank lines.

**6.2** Always emit `registers`, even with only the column line. Include
all register columns. Add sync and length columns only for voices using
each field. Emit rows as in 3.7.

Emit one block per timer with operations, claims or restores. Include
every column in 3.9 except unused `claim` and `restore` columns. Emit
one line for each row acting on, claiming or restoring that timer.

**6.3** Use decimal whole numbers. Only negative values have a sign.
Quote cells per 2.5. Leave absent fields empty, including unchanged
registers and lengths and a play-once `repeat`. Set flags with `1`,
clear them with empty cells. Write supplied mapping parts in register
order as `rN:k` pairs separated by single spaces.

**6.4** Reading and re-emitting a valid emitted file must reproduce its
text exactly (SPEC.md 1.11).

---

## 7. The two forms

**7.1** Preserve numbers and text between forms. For index i in a tune
column, use the line with `row` i. Empty cells represent omitted values.
Omit a register line only if the row sets neither registers nor syncs
nor lengths. Omit a timer line if all its columns are unset. For voice
`v` (`a` to `c`) use the capital letter V (`A` to `C`) in CSV headings.

| JSON (json.md) | CSV |
|---|---|
| `format`, `version`, length of `tunes` | `multi` cells `format`, `version`, `tunes` |
| `tunes[n - 1]` | Tune n and its blocks |
| `title`, `composer`, `writer`, `rate`, `rows` | Same cells in `tune` |
| Tune or source `repeat` | Same cell, empty for `null` |
| `sources[n - 1]` | Source n with `name` and following `value` block |
| `values[j]` | `value` at row j (3.6) |
| `transformations[n - 1]` | Transformation n with `name` and following `entry` block |
| `entries[k]` | `entry` at key k |
| Register `rn` | `rn`, empty for -1 or an absent column |
| `syncs.v` | `syncV`, 1 for 1, empty for 0 |
| `syncSteps.v` | `syncStepsV`, empty for -1 |
| Absent sync or length column | Omit that column |
| `timerT` | Same block, omitted if absent |
| Timer field | Same cell, empty for -1 |
| `timerT.mapping.rN` | Include `rN:k` in `mapping` for k other than -1 (6.3) |

**7.2** A file of either form, read and emitted in the other, then read
and emitted in the first, is the text it was, except a file whose title,
composer, writer, source name or transformation name has a line feed or a
carriage return in it, which the emitter of this form reports (5.4).

---

## 8. The example

**8.1** `doc/tunes/example.csv`, informative: the tune of json.md 10 in
this form.

```
### multi
format,version,tunes
ymxs,14,1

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
1,142,12,,,,,,49,,,,,,
2,251,4,,,,,,,,,,,,
3,89,2,,,,,,56,12,,,,,

### timerA
row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,stop
0,1,8,50,60,1,1,,r8:0,0,1,
1,,,50,61,,,,,,,
3,,,,,,,,,,,1
```

**8.2** The `title` cell is quoted for the `,` in it. Row 2 sets R0 and R1
and leaves every timer alone, so it has a row line in `registers` and its
row number is absent from `timerA`. Row 0 is a start that sets every field
but `deferred`, which is clear: the part of R8, `r8:0`, the identity, so
the tune has no `transformation` block, and the cut of rows 0 to 1, the
whole table of `square 13`. Row 1 is a change of the prescaler and the
count, its resets clear, so every cell but `row`, `prescaler` and `count`
is empty; row 3 is a stop, so every cell but `row` and `stop` is empty.
