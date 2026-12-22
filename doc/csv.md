# CSV

Each block starts with a heading and a line of column names.
Use one line per populated row. Leave omitted register writes blank.
See [example.csv](tunes/example.csv) for a complete tune.

See [read and write versions](SPEC.md#the-ymxs-format) and
[JSON equivalents](#7-the-two-forms).
All clauses are normative except section 8 and `Note:` sentences.

---

## 1. Terms

**1.1** Use the terms of SPEC.md and json.md 1.1 and 1.2.

**1.2** Read UTF-8. Other bytes are an error (5.1). Skip one initial
byte order mark (U+FEFF).
End each *line* at line feed (U+000A) or end of file. Strip one
trailing carriage return (U+000D) per line. Preserve all others.

**1.3** *White space* has Unicode property White_Space. A *blank
line* is empty or contains only white space and commas (2.1).

**1.4** A *heading line* starts with `###`. For its *name* strip
that prefix, leading white space and any trailing combination
of white space and commas.

**1.5** Each *block* starts with its heading, then a *column line*
of *column names*, then *row lines* (2.2).

**1.6** A *cell* is a field after splitting (2.3). An *empty cell*
has zero characters. A *quoted cell* starts with `"`.

**1.7** Trim white space around *whole numbers*. Require optional
`+` or `-` then digits `0` to `9`, range -2,147,483,648 to 2,147,483,647.

**1.8** Number tunes from 1. Within each tune number sources and
transformations separately from 1, all in block order. In
`registers` and timer blocks `row` selects a tune row from 0. For
`value` and `entry` assign rows and keys from 0 in file order,
ignoring `row` and `key` on input.

---

## 2. Lines and cells

**2.1** Skip blank lines. If a blank line contains a comma and
precedes the first data row of a `source` or `transformation` block,
use it as the first row of empty cells, e.g. an unnamed source
that plays once.

**2.2** Require a heading first. After each heading read a column
line and rows until the next heading or end of file.

**2.3** Split at commas outside quotes.

- Only `"` at cell start opens a quoted cell. Preserve quotes
  in unquoted cells.
- Inside quotes keep commas and decode `""` as one `"`. A single
  `"` closes the quoted part. Append following text through the
  cell end.
- Without a closing quote decode to line end. If all commas are
  quoted the line is one cell.

**2.4** Match by position using the first occurrence of each column
in section 3. Treat missing cells and columns as empty. Ignore
unlisted columns and extra cells.

**2.5** Quote cells containing a comma or double quote, starting
with `#` or starting or ending with white space. Enclose in double
quotes and double internal quotes. Emit other cells unchanged
except a sole empty cell on a line, written `""` (2.1).
Note: unquoted `###` at line start opens a block.

**2.6** Reject line feeds and carriage returns on output (5.4).
A line feed ends the line even inside quotes. Write the comments a
row a line (3.4).

---

## 3. The blocks

**3.1** Emit one `multi` block first. For each tune, emit these blocks
in order.

1. `tune`
2. `comments` for a tune with comments
3. `source` then `value` for each source in number order (SPEC.md 1.9)
4. `transformation` then `entry` for each transformation in number order
5. `registers`
6. `timerA` through `timerD` for timers used, claimed or restored

**3.2** A tune extends to the next `tune` or end of file. Accept
blocks in any order within a tune. Require a preceding `source`
for `value` and `transformation` for `entry`. Read timers last
(4.1 step 6).

**3.3** Emit one `multi` row. Numeric cells use whole numbers (1.7).

| Column | Cell | Meaning |
|---|---|---|
| `format` | `ymxs` | Format identifier |
| `version` | [Supported version](SPEC.md#the-ymxs-format) (json.md 2.4) | Structure version |
| `tunes` | Tune count | Ignore on input |

**3.4** Emit one `tune` row per tune.

| Column | Cell | Meaning |
|---|---|---|
| `title` | Text | Title |
| `composer` | Text | Composer |
| `writer` | Text | Program or person that produced the tune |
| `rate` | ≥ 1 | Player calls per second |
| `rows` | R, 1 to 1,048,576 | Row count |
| `repeat` | 0 to R - 1 or empty | Repeat row or play once |
| `author` | Text | Person who made the tune, for a tune with an author |

Emit `author` after `repeat`, for a tune with an author. For a tune
with comments emit a `comments` block with the column `line` and a
row for each line of the comments in order, split at each line feed.
An empty line is a sole empty cell (2.5).

**3.5** Each `source` block has one row line. Block n defines
source n with V rows (3.6).

| Column | Cell | Meaning |
|---|---|---|
| `name` | Text | Display and reports only |
| `repeat` | 0 to V - 1 or empty | Repeat row or play once |

**3.6** Append each `value` row to the latest source across blocks.

| Column | Cell | Meaning |
|---|---|---|
| `row` | Whole number | Source row from 0, output only |
| `value` | Whole number | Single value |
| `value1` to `valueU` | Whole numbers | U = 2 or 3 values in target register order |

At each start and mapping change require valid lookup keys.
Identity values and selected entries must fit their registers
(json.md 4.3, SPEC.md 3.6.5).

For V = 0 report a structure error at each start (SPEC.md 1.11,
5.3). Through version 12 assume width 1 for an empty source.
For wider targets stop at 4.1 step 6 with
`a source of 1 values a row on setRn, which reads U` (5.1).

**3.7** Emit one `registers` line for each tune row with a write, sync
or sync length (6.2). Empty cells omit the operation, except for
version 12 lengths (3.8).

| Column | Filled cell | Operation |
|---|---|---|
| `row` | 0 to R - 1 (required) | Select tune row |
| `r0` to `r13` | Register range (json.md 5.1) | Write that register |
| `syncA`, `syncB`, `syncC` | `1` | Sync the voice (SPEC.md 3.9) |
| `syncStepsA`, `syncStepsB`, `syncStepsC` | 1 to 16 | Set sync length (SPEC.md 1.6, 3.9.1) |

**3.8** Combine `registers` lines by row across blocks in file order.
For each register or length use the last filled cell. In version 12
default missing lengths to 1 after combining (json.md 5.5). Lengths
outside 1 to 16 are structure errors (5.3).

**3.9** Emit one line per row with an operation, claim or restore
on timer T (`timerA` to `timerD`, 6.2). In versions 13 to 15 empty
cells omit fields or clear flags.

R counts tune rows, S sources and M transformations. V counts source
rows, 1 for copy from frame. Check cut changes against every source
started on T.

| Column | Filled cell | Meaning |
|---|---|---|
| `row` | 0 to R - 1 (required) | Tune row |
| `source` | 0 to S | Start source. Use 0 for copy from frame (SPEC.md 3.8). |
| `target` | 0 to 30 | Start target (SPEC.md 3.1.2). Use 0 to 13 for `setRn`, 14 to 24 for two or three registers, 25 to 30 for sync. |
| `prescaler` | 4, 10, 16, 50, 64, 100 or 200 | Prescaler divisor |
| `count` | 0 to 255 | Timer data register |
| `timerReset` | `1` | Set `timerReset` |
| `placeReset` | `1` | Set `placeReset` |
| `deferred` | `1` | Defer start (SPEC.md 3.5) |
| `mapping` | `rN:k` pairs (3.10) | Map Rn (N = 0 to 13) through transformation k (1 to M) or identity (0) (json.md 6.7) |
| `first` | 0 to V - 1 | First cut row (SPEC.md 3.7.1) |
| `last` | `first` to V - 1 | Last cut row |
| `stop` | `1` | Stop |
| `claimRestore` | `1`, `2` or `3` | `1` claims Timer T, `2` restores it, `3` claims and restores it (SPEC.md 1.6, 4.7) |

Version 14 has two columns in place of `claimRestore`. `claim` is `1`
at a row that claims Timer T, and `restore`, after it, `1` at a row that
restores it.

Use the first match. Apply `claimRestore` independently (json.md 6.2).

| Cells supplied | Operation |
|---|---|
| `stop` = `1` | Stop |
| `source` filled | Start |
| Any field from `target` through `last` filled | Change |
| Otherwise | Leave the effect unchanged |

**3.10** In versions 13 to 15 check cells in 3.9 order (4.1 step 6).
Require exactly `1` or empty for `timerReset`, `placeReset`, `deferred`
and `stop`, and in version 14 for `claim` and `restore`. Require exactly
`1`, `2`, `3` or empty for `claimRestore`. Check these errors in order
(json.md 6.4).

1. Stop with another operation field.
2. `target` or `deferred` without `source`. An empty start target
   reuses the kept target (json.md 6.5).
3. Only one of `first` and `last` filled.

Trim `mapping` and split at runs of white space.

- **Versions 13 to 15.** An empty cell preserves all parts.
  Otherwise require pairs such as `r8:6 r10:6`, each `r0` to `r13`,
  colon and whole number (1.7). Reject malformed pairs, white
  space alone and duplicate registers (5.1). Values outside 0 to M
  are structure errors (SPEC.md 1.11).
- **Versions 7 to 12.** Use `0` for all identity parts or a list in
  target order (json.md 6.8). For example `0 0 6` maps the third
  value through transformation 6. Reject multiple zeros alone (5.1).

Through version 12 read `shape` instead of `stop` (json.md 6.8).
Read only selected cells in table order, skipping fields excluded
by version. Leave unselected cells empty.

| `shape` | Operation | Read in this order |
|---|---|---|
| 0 | Start | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping`, `first`, `last` |
| 1 | Retune | `prescaler`, `count`, `timerReset`, `placeReset` |
| 2 | Stop | none |
| 3 | Remap with both resets clear | `mapping` |
| 4 | Recut with both resets clear | `first`, `last` |

For legacy resets and `deferred` read 1 as true, other whole numbers
as false. Apply all matching rules (5.1, json.md 2.4).

| Version | Rule |
|---|---|
| 15 | Reject `claim` and `restore` columns. |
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

Check every timer line in file order. For each timer and row use
only the last line across blocks, including empty cells, claims
and restores. Only `registers` combines lines by column (3.8).

**3.11** Each `transformation` block has one row line. Block n defines
transformation n.

| Column | Cell | Meaning |
|---|---|---|
| `name` | Text | Display and reports only |

**3.12** Append each `entry` row to the latest transformation across
blocks in file order. Start with an empty list. A final count
outside 1 to 256 is a structure error (SPEC.md 1.11, 3.6.1 and
section 5.3).

| Column | Cell | Meaning |
|---|---|---|
| `key` | Whole number | Entry index from 0, output only |
| `entry` | 0 to 255 | Value written for this key (SPEC.md 3.6.1) |

---

## 4. Reading

**4.1** Stop at the first form error (5.1). Report structure errors
together (5.3). Return the multi on success.

1. Split into lines and blocks (2.1, 2.2). Reject missing names,
   commas in names, missing column lines and nonblank lines before
   the first heading.
2. Require `multi` first with one row line. Check `format` = `ymxs`,
   then whole number `version` from 3 to 15 (json.md 2.4).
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
| `registers` | Read `row` (0 to R - 1), filled registers and lengths as whole numbers. Require 1 for filled sync and even sync cells (3.7, 3.8). |
| Names beginning `timer` | Save for step 6. |

After the last block, visit each source in order and each row from 0.
Report a width mismatch with N the width of row 0 and K the first
different width (5.1). Then reject rows of two or three values in
version 3.

**Step 6.** Allow only `timerA` to `timerD`. Except in version 14 reject
`claim`, then `restore`. Through version 14 then reject `claimRestore`.
Read `row` as a whole number from 0 to R - 1 per line. Require a listed
prescaler whenever supplied (3.9).

- **Versions 13 to 15.** Check filled cells in 3.9 order. Require
  whole numbers except for flags, `claimRestore` and `mapping`. Require
  targets 0 to 30. Check combinations last (3.10, json.md 6.4).
- **Through version 12.** Require `shape` 0 to 2, also allowing 3
  from version 7 and 4 from version 8. Require whole numbers for
  selected cells except `mapping` (3.10). Check sources 0 to S
  (1 to S through version 8) and targets 0 to 13 in version 3,
  0 to 24 in 4 to 9 and 0 to 27 in 10 to 12.
- **Legacy mappings.** Require one or more whole numbers, at least
  one nonzero if several. Check each against 0 to M in order.
  After a legacy start on source 1 to S check width against target
  (SPEC.md 3.1.1, 3.2.1).

**4.2** Missing `title`, `composer`, `writer`, `author` or `name`
columns default to empty text, and a tune without a `comments` block
has empty comments. Missing `repeat` means an empty cell (play once).

---

## 5. Errors

**5.1** Stop at the first form error (4.1) and report one line. For
the last two conditions report all unstarted sources in block order,
then all unused transformations in block order, one line each.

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
| First block missing or other than `multi` | `the first table is not "### multi"` |
| `multi` row count K ≠ 1 | `the multi table has K rows, and one row opens it` |
| `format` other than `ymxs` | `a text of CELL, and this reads ymxs` |
| `version` outside 3 to 15 | `version N, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14 or 15` |
| Version 3. Filled `value2` or `value3` cell in a `value` block | `source NAME has a row of several values, and version 3 has one value a row` |
| Block between `multi` and first `tune` | `a "### NAME" table before any tune opens` |
| `tune` row count K ≠ 1 | `tune N is opened by K rows, and one row opens it` |
| `rows` above 1,048,576 | `the tune has R rows, and a tune has 1 to 1048576` |
| `source` row count K ≠ 1 | `tune N opens a source with K rows, and one row opens it` |
| `value` before first `source` in tune | `tune N opens values before any source` |
| Versions 7 to 15. `transformation` row count K ≠ 1 | `tune N opens a transformation with K rows, and one row opens it` |
| Versions 7 to 15. `entry` before first `transformation` in tune | `tune N opens entries before any transformation` |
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
| Version 15. Timer column `claim` present | `timerT claim, and version 15 has claimRestore` |
| Version 15. Timer column `restore` present | `timerT restore, and version 15 has claimRestore` |
| Through version 13. Timer column `claimRestore` present | `timerT claimRestore, and version N has no claims` |
| Version 14. Timer column `claimRestore` present | `timerT claimRestore, and version 14 has claim and restore` |
| Timer row X outside 0 to R - 1 | `tune N sets an effect at row X, and the tune runs R rows` |
| Through version 6. `shape` outside 0 to 2 | `row I sets shape N of an effect, and a shape is 0, 1 or 2` |
| Version 7. `shape` outside 0 to 3 | `row I sets shape N of an effect, and a shape is 0, 1, 2 or 3` |
| Versions 8 to 12. `shape` outside 0 to 4 | `row I sets shape N of an effect, and a shape is 0, 1, 2, 3 or 4` |
| Versions 13 to 15. Filled flag COL other than `1` (3.10) | `timerT COL at row I is CELL, and COL is 1 or empty` |
| Version 15. Filled `claimRestore` other than `1`, `2` and `3` (3.10) | `timerT claimRestore at row I is CELL, and claimRestore is 1, 2, 3 or empty` |
| Versions 13 to 15. `stop` = `1` with another operation field COL, first in 3.9 order excluding `row` | `row I stops Timer T and sets COL, and a stop sets no field` |
| Versions 13 to 15. Empty `source` with filled `target` or `deferred`. COL is the first filled | `row I sets COL on Timer T without a source, and COL is a field of a start` |
| Versions 13 to 15. Cut bound COL filled without OTHER | `row I sets COL on Timer T without OTHER, and a cut is the two together` |
| `source` outside 1 to S through version 8 or 0 to S in versions 9 to 12 | `row I starts source N, and the tune runs S` |
| Versions 7 to 12. Missing `mapping` number or part other than a whole number | `mapping is "CELL", and this form requires a whole number a part` |
| Versions 7 to 12. Several `mapping` parts, all zero | `mapping is "CELL", and a mapping of the identity in every part is 0` |
| Versions 13 to 15. Malformed `rN:k` pair (3.10) or white space alone in `mapping` | `mapping is "CELL", and this form requires pairs rN:k` |
| Versions 13 to 15. Repeated register rN in `mapping` | `mapping is "CELL", and it sets rN twice` |
| Versions 7 to 12. `mapping` part outside 0 to M | `row I maps through transformation N, and the tune has M` |
| Version 3. `target` > 13 | `target N, and version 3 reaches 0 to 13` |
| Version K from 4 to 9. `target` > 24 | `target N, and version K reaches 0 to 24` |
| Version K from 10 to 12. `target` > 27 | `target N, and version K reaches 0 to 27` |
| Otherwise `target` outside 0 to 30 | `no target N: a tune reaches 0 to 30` |
| `prescaler` outside the seven divisors | `no prescaler divides by N: a timer's are 4, 10, 16, 50, 64, 100 and 200` |
| Through version 12. Start with source width W ≠ target width U | `a source of W values a row on setRn, which reads U` |
| Invalid whole number (5.2) | `WHAT is "CELL", and this form requires a whole number` |
| Versions 7 to 12. Mapping width P > 0 and P ≠ U. For a remap use the first mismatching start on that timer in row order | `row I: Timer T: a mapping of P parts on setRn, which reads U` |
| Through version 12. Unstarted source | `source N, NAME, is started by no row, and a source a tune does not run is dropped where this form is read` |
| Versions 7 to 12. Unused transformation | `transformation N, NAME, is used by no row, and a transformation a tune does not map through is dropped where this form is read` |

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
| Timer, versions 13 to 15 | `row` and filled numeric fields (`source`, `target`, `prescaler`, `count`, `first`, `last`). Check flags, `claimRestore` and `mapping` separately (3.10). |
| Timer, through version 12 | `row`, `shape` and selected fields except `mapping` (3.10) |

Report missing or empty numbers when first required (2.4).

- Check `version`, `rows` and `rate` at the block's only row.
- Check `row`, `shape`, `entry` and source values from the first row
  line. If `value` and `value1` are empty report `value1`.
- Check legacy timer fields at the first selecting row. Missing
  `mapping` produces `mapping is "", and this form requires a whole
  number a part`.

Empty `repeat` means play once. Empty registers and lengths preserve
values except for the version 12 default of 1.

**5.3** After 4.1 step 9, report all structure errors (SPEC.md 1.11) in
SPEC.md 1.12 order. Zero `tune` blocks means an empty multi. Prefix each
tune line with `tune N: ` and report source errors at every start. In
`transformation F, NAME: ` use the tune's list number F (3.11),
following json.md 6.9 through version 12.

**5.4** In 3.1 order, stop at the first text containing a line feed or
carriage return, a line of the comments included. Escape the value as
for NAME in SPEC.md 1.12 and report one line.

| Error | Message |
|---|---|
| Multiline value | `a value with a line feed or a carriage return in it, which this form cannot write: <value>` |

**5.5** Accept files with writer rule violations (SPEC.md 6, json.md 8.4).

---

## 6. Writing

**6.1** In 3.1 order write `### ` and block name, columns in section 3
order, then rows. End every line with U+000A. Insert one blank line
between blocks and none at the end.

**6.2** Emit `registers` even without rows. Include all register
columns and only used sync and length columns per voice. For timers
with operations, claims or restores emit all 3.9 columns through
`stop`, and `claimRestore` if a row claims or restores the timer. Emit
lines in ascending `row` order in each block (3.7, 3.9).

**6.3** Use decimal integers with a sign only for negative values.
Quote per 2.5. Leave omissions, clear flags and play-once `repeat`
empty. Write `1` for set flags. Preserve repeated values. Separate
`rN:k` pairs by single spaces in register order.

**6.4** Re-emitting valid CSV produced by these rules at the same
write version must reproduce its text exactly.

---

## 7. The two forms

**7.1** Convert the decoded structure using the destination
[write version](SPEC.md#the-ymxs-format). For older input apply
the reader rules first, including list renumbering through version
12 (json.md 6.9). Preserve numbers and text in the decoded tune.

Match expanded JSON cell i to `row` i. Drop skipped fields and leave
omitted values empty. Skip `registers` rows without writes, syncs or
lengths and timer rows without supplied fields. Convert voice `v`
(`a` to `c`) to V (`A` to `C`) in CSV headings.

| JSON (json.md) | CSV |
|---|---|
| `format` | `format` in `multi` (`ymxs`) |
| `version` | `version` in `multi` (write version) |
| Length of `tunes` | `tunes` in `multi` (output only) |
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

**7.2** At the same write version, converting valid emitter output
between forms and back must reproduce the text exactly (6.4,
json.md 9.9). CSV excludes line feeds and carriage returns in text
(5.4). For other input preserve the decoded structure.

---

## 8. The example

**Why is row 2 missing?** In the CSV for
[*Hydrophobic Sealant*](../README.md#change-where-the-music-loops),
row 2 lasts one frame. Timer A continues without a new command.
Match lines across blocks by `row` (7.1).

| Tune row | `registers` | `timerA` |
|---|---|---|
| 1 | Set R0, R1 and R7 | Start source 1 on R8 |
| 2 | No line | No line |
| 3 to 5 | No lines | Start sources 2, 3 and 4 in order |
| 6 | Set R0, R1, R7 and R8 | Stop before the register writes |

In `registers`, the empty `r8` cell on row 1 and the four missing
lines correspond to [one JSON run](json.md#1-terms) of five skipped writes.

**8.1** [example.csv](tunes/example.csv) encodes the four-row tune
in [json.md 10](json.md#10-the-example).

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
1,142,12,,,,,,49,,,,,,
2,251,4,,,,,,,,,,,,
3,89,2,,,,,,56,12,,,,,

### timerA
row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,stop
0,1,8,50,60,1,1,,r8:0,0,1,
1,,,50,61,,,,,,,
3,,,,,,,,,,,1
```

**8.2** Quote `title` because it contains a comma.

| Row | Timer A |
|---|---|
| 0 | Start with both resets set and `deferred` clear. Identity `r8:0` needs no `transformation` block. Cut 0 to 1 covers all of `square 13`. |
| 1 | Repeat prescaler 50 and set count 61 with both resets clear. Fill only `row`, `prescaler` and `count`. |
| 2 | Omit the timer line. Only `registers` changes, setting R0 and R1. |
| 3 | Stop. Fill only `row` and `stop`. |
