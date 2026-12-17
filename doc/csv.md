# CSV

CSV encodes version 14 of the structure in [SPEC.md](SPEC.md) 1 as
blocks of comma-separated values for reading in a spreadsheet. Section
7 maps [JSON](json.md) values to cells. Every clause is normative
except sentences beginning `Note:` and section 8.

---

## 1. Terms

**1.1** The *structure*, a *reader*, an *emitter*, a *writer* and a
*player* are as json.md 1.1 and 1.2 define them, with this form in place
of that one; the terms of SPEC.md have its meanings; a *block* is
defined in 1.5.

**1.2** A *file* is UTF-8 text. A reader skips one byte order mark, U+FEFF,
at its start. A *line* is the text up to a line feed, U+000A, or up to the
end of the text after the last one. A reader skips one carriage return,
U+000D, at the end of a line, and another carriage return is a character of
its line.

**1.3** *White space* is a character of the Unicode property White_Space.
A *blank line* is empty, or white space and `,` alone. Note: a spreadsheet
that saves this form fills each line with `,` to the length of the
longest, the lines between the blocks included.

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

**1.8** Rows are numbered from 0 in row order; tunes from 1 in the order
of their `tune` blocks; sources from 1 in the order of their `source`
blocks within the tune; the rows of a source from 0 in the order of its
values in its `value` blocks; transformations from 1 in the order of their
`transformation` blocks within the tune; the entries of a transformation
from 0, each number its key, in the order of its entries in its `entry`
blocks.

---

## 2. Lines and cells

**2.1** A reader reads line by line, skipping blank lines. A blank line
with a `,` in it is a row line where a `source` or a `transformation`
block has no row line before it: each of its cells is empty, as the cells
of an unnamed source that plays once are.

**2.2** After skipping blank lines, the file begins with a heading line.
Each heading opens a block: the next line is its column line, followed
by row lines up to the next heading or the end of the text.

**2.3** A line is split into cells at each `,` outside a quoted cell. A cell
beginning with a character other than `"` is the characters up to the next
`,` or the end of the line, a `"` among them a character of the cell. A
quoted cell's content is the characters after the opening `"` up to the
closing `"`, a `"` followed by a character other than `"` or by the end of
the line, each `""` before it one `"`, with the characters after the closing
`"` up to the next `,` or the end of the line appended; where the closing
`"` is absent, the content is the characters to the end of the line, each
`""` one `"` and each `,` a character of it. A line whose every `,` is
inside a quoted cell is one cell.

**2.4** A row cell belongs to the column at the same index in the column
line. A reader finds columns by name, using the first occurrence of a
duplicate name. Missing cells and absent columns read as empty cells.
The reader skips cells beyond the last column name and columns outside
the block's list in section 3.

**2.5** An emitter emits a cell as its characters where every character is
other than `,` and `"`, the first character is other than `#`, and the first
and the last character are other than white space, and otherwise as a quoted
cell: `"`, the characters with each `"` doubled, `"`. A row line of one
cell, an empty cell, is emitted as `""`, since a reader skips a blank line
(2.1). Note: a row line whose first cell begins `###` would read as a
heading line.

**2.6** A value of the structure containing a line feed or a carriage return
is an error of the emitter (5.4). A reader reads a line feed as the end of a
line in every position, a quoted cell included.

---

## 3. The blocks

**3.1** In the order an emitter emits them: the `multi` block, first and
once; then for each tune in tune order its `tune` block, for each source
in number order (SPEC.md 1.9) a `source` block then a `value` block, for
each transformation in number order (SPEC.md 1.9) a `transformation` block
then an `entry` block, a `registers` block, and a `timerA`, `timerB`,
`timerC` and `timerD` block for each timer some row acts on, in that
order.

**3.2** A tune's blocks follow its `tune` block up to the next `tune`
block or the end of the file. Within a tune, blocks may appear in any
order, except that a `value` block requires a preceding `source` block
and belongs to the last such source, and an `entry` block requires a
preceding `transformation` block and belongs to the last such
transformation. Note: a reader reads timer blocks after the tune's other
blocks (4.1 step 6).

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

**3.7** A `registers` block has a column a register, a column a voice some
row syncs, a column a voice some row sets a sync length of, and a row line
a row of the tune; an emitter emits one row line for each row that sets a
register, syncs a voice or sets a sync length (6.2). The ranges are those
of json.md 5.1:

| column | cell | meaning |
|---|---|---|
| `row` | a whole number from 0 to R minus 1 | the row of the tune |
| `r0` to `r13` | empty, or a whole number in the range of the register | empty: the row leaves that register unchanged; a number: the value the row sets that register to |
| `syncA`, `syncB`, `syncC` | empty, or 1 | empty: the row leaves the square of voice A, B or C as it is; 1: the row syncs that voice (SPEC.md 3.9) |
| `syncStepsA`, `syncStepsB`, `syncStepsC` | empty, or a whole number from 1 to 16 | empty: the row leaves the sync length of voice A, B or C; a number: the sync length the row sets (SPEC.md 1.6, 3.9.1); in a file of version 12, empty or 1 is a length of 1 at the row, read as json.md 5.5 reads a file of version 12 |

**3.8** A reader reads each row line of a `registers` block in file order;
a row line sets, for the row its `row` cell names, each register whose
cell is filled, syncs each voice whose sync cell is 1, and sets the sync
length of each voice whose sync length cell is filled, a whole number, so
one outside 1 to 16 is an error of the structure (5.3); in a file of
version 12 a cell of 1 or empty is a length of 1 at the row, read as
json.md 5.5 reads a file of version 12. Where two row lines of the
`registers` blocks of one tune name one row, the later in file order sets
a register or a sync length both fill.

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

A row line is a stop where its `stop` cell is `1`, a start where its
`source` cell is filled, a change where another cell of an operation, a
cell before `stop` in the table but `row`, is filled, and leaves the
effect of the timer where each of those cells is empty (json.md 6.2).
Beside its operation, the row claims Timer T where its `claim` cell is `1`
and restores it where its `restore` cell is `1`. A column absent from the
block is an empty cell in every row line.

**3.10** Read the cells in the order of 3.9, verifying each as read (4.1
step 6), a `timerReset`, `placeReset`, `deferred`, `stop`, `claim` or
`restore` cell `1` or empty, compared as written; then the other
conditions of json.md 6.4, a filled cell for a value other than -1, in
their order. An empty `target` cell of a start leaves the target the timer
keeps (json.md 6.5).

For `mapping` in a file of version 13 or 14, trim surrounding white space
and split at runs of white space: each piece is a pair, `r0` to `r13`,
`:`, then a whole number (1.7), as `r8:6 r10:6`, and an empty cell sets no
part. A piece of another kind, a cell of white space alone, and a register
named twice are errors (5.1); a number outside 0 to M is an error of the
structure (SPEC.md 1.11). In a file of version 7 to 12, split the cell the
same way: a single `0` means identity for every value, and otherwise the
numbers are the array of json.md 6.8, as `0 0 6`, which maps the third
value through transformation 6; several zeros without a transformation
number are an error (5.1).

In a file of version 12 or before a timer block has a `shape` column in
place of `stop` (json.md 6.8), whose cell selects the cells with a value,
in read order, and the cells that are empty:

| `shape` | operation | the cells it selects, in read order | the cells that are empty |
|---|---|---|---|
| 0 | a start that sets every field | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping`, `first`, `last` | none |
| 1 | a retune: a change of the prescaler and the count | `prescaler`, `count`, `timerReset`, `placeReset` | `source`, `target`, `deferred`, `mapping`, `first`, `last` |
| 2 | a stop | none | the other ten |
| 3 | a remap: a change of the mapping, both resets clear | `mapping` | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `first`, `last` |
| 4 | a recut: a change of the cut, both resets clear | `first`, `last` | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping` |

There, read `shape`, then only its selected cells, in the order of the
table; for `timerReset`, `placeReset` and `deferred`, 1 is true and every
other whole number is false.

In version 13 or before, a `claim` or a `restore` column of a timer block
is an error (5.1). In version 12 or before, a `target` of 28 to 30 is an
error (5.1). In version 11 or before, a `syncStepsA`, `syncStepsB` or
`syncStepsC` column of a `registers` block is an error (5.1). In version
11 an `evenSyncA`, `evenSyncB` or `evenSyncC` column of a `registers`
block is a column of 1 or empty cells, each 1 a sync length of 2 of voice
A, B or C at the row, read as json.md 5.5 reads a file of version 12
(json.md 2.4), and in another version such a column is an error (5.1). In
version 9 or before, a `syncA`, `syncB` or `syncC` column of a `registers`
block and a `target` of 25 to 27 are errors (5.1). In version 8 or before,
a `source` of 0 is an error (5.1). In version 7 or before, skip `first`
and `last` columns and read each start under the whole table of its source
(json.md 2.4); a `shape` of 4 is an error (5.1). In version 6 or before,
also skip `mapping` columns and read each start with no mapping parts;
reject `transformation` and `entry` as unknown blocks (4.1 step 5). In
version 4 or 3, also skip `deferred` and read it as clear (json.md 2.4).
For repeated row numbers in one timer's blocks, the later row line
replaces the earlier.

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

**4.1** In order; the reader stops at the first error of the form (5.1),
reports every error of the structure at once (5.3), and ends with the multi
where every step passes.

1. Split the text into lines and blocks (2.1, 2.2), reporting a heading line
   lacking a name, a name with a `,` in it, a heading line followed by a
   heading line or by the end of the text, and a line other than a blank
   line before the first heading line.
2. Verify that the first block is named `multi` and has one row line; read
   its `format` cell, equal to `ymxs`, and its `version` cell, a whole
   number equal to 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13 or 14 (json.md
   2.4).
3. Verify that the block after `multi` is named `tune`. Each `tune` block
   opens a tune, numbered from 1 in file order, with the blocks after it up
   to the next `tune` block; for each tune, steps 4 to 8.
4. Verify that the `tune` block has one row line; read its `rows` cell, a
   whole number R. An R below 1 is a tune of no rows, the empty table of
   SPEC.md 1.11, and a line of 5.1 reports R as read.
5. Read the blocks of the tune in file order: a `source` block has one row
   line and opens a source with its `name` and `repeat` cells; a `value`
   block follows a `source` block of the tune, each of its row lines the
   next row of the last source opened: the `value` cell where filled and
   the `value1` cell otherwise, then each filled `value2` and `value3`
   cell, each a whole number (3.6); in a file of version 7 to 13 a
   `transformation` block has one row line and opens a transformation with
   its `name` cell, and an `entry` block follows a `transformation` block
   of the tune, each of its row lines the next entry of the last
   transformation opened, its `entry` cell a whole number (3.12); a
   `registers` block is read as 3.7 and 3.8 define, a sync column an error
   in a file of version 9 or before, a sync length column one in a file of
   version 11 or before and an even sync column one in a file of a version
   other than 11, its `row` cell a whole number 0 to R - 1, each filled
   `r0` to `r13` cell a whole number, each filled `syncA` to `syncC` cell
   1, each filled `syncStepsA` to `syncStepsC` cell a whole number and
   each filled `evenSyncA` to `evenSyncC` cell 1; a block whose name
   begins `timer` is set aside for step 6; a block of any other name is an
   error. After the last block of the tune, for each source in order and
   each of its rows from row 0: a row whose count of values is other than
   row 0's is the shape line of 5.1, N the count of row 0 and K that of
   the first row that differs; then, in a file of version 3, a row of two
   or three values is the line of 5.1 of a row of several values.
6. Read the blocks set aside in file order, named `timerA`, `timerB`,
   `timerC` or `timerD`, a `claim` column, then a `restore` column, of a
   block in a file of version 13 or before an error of the form, and each
   row line as 3.9 and 3.10 define: `row` a whole number 0 to R - 1; in a
   file of version 13 or 14 the cells in the order of 3.9, each filled
   cell a whole number as read but `mapping` and the `timerReset`,
   `placeReset`, `deferred`, `stop`, `claim` and `restore` cells, which
   are `1` or empty, `target` 0 to 30 and `prescaler` one of the seven
   divisors, the `mapping` cell pairs (3.10), then the other conditions of
   json.md 6.4 in their order; in a file of version 12 or before `shape`
   0, 1, 2, 3 in a file of version 7 to 12, and 4 in a file of version 8
   to 12, then the cells the shape selects, each but `mapping` a whole
   number as read: for a start `source` (0 to S, 1 to S in a file of
   version 8 or before), `target` (0 to 27, 0 to 24 in a file of version 9
   or before), `prescaler` (one of the seven divisors), `count`,
   `timerReset`, `placeReset`, in a file of version 5 to 12 `deferred`, in
   a file of version 7 to 12 `mapping`, and in a file of version 8 to 12
   `first` and `last`; for a retune `prescaler`, `count`, `timerReset` and
   `placeReset`; for a remap `mapping`; for a recut `first` and `last`; a
   `mapping` cell split (3.10) and verified in this order, each a line of
   5.1: whole numbers, one or more; of several, a number other than 0
   among them; each number in order, 0 to M; and after the cells of a
   start whose `source` is 1 to S, that the source has the values a row
   its target reads (SPEC.md 3.1.1, 3.2.1), a line of 5.1.
7. Read the `title`, `composer` and `writer` cells of the `tune` block as
   text, `rate` as a whole number, `repeat` as empty or a whole number.
8. In a file of version 7 to 12, verify the part counts of the mappings
   as json.md 7.1 step 10 does; in a file of version 12 or before, verify
   that every source the `source` blocks open is started by some row and
   that every transformation the `transformation` blocks open is selected
   by a part (json.md 6.9).
9. After the last tune, verify the multi against SPEC.md 2 and 3 (5.3).

**4.2** A `title`, `composer`, `writer` or `name` column absent from its
block reads as an empty text; a `repeat` column absent reads as an empty
cell, a table that plays once.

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
| a `transformation` block of K row lines other than 1, in a file of version 7 to 13 | `tune N opens a transformation with K rows, and one row opens it` |
| an `entry` block before any `transformation` block of its tune, in a file of version 7 to 13 | `tune N opens entries before any transformation` |
| a source whose rows have N values and K values, N other than K | `source NAME has rows of N and of K values, and a source has one shape` |
| a `row` cell of a `registers` block outside 0 to R minus 1 | `tune N sets a row at row X, and the tune runs R rows` |
| a `syncA`, `syncB` or `syncC` column of a `registers` block, WHAT that column, in a file of version 9 or before | `WHAT, and version N has no syncs` |
| a filled `syncA`, `syncB` or `syncC` cell other than `1`, WHAT that column | `WHAT at row X is CELL, and a sync is 1 or empty` |
| a `syncStepsA`, `syncStepsB` or `syncStepsC` column of a `registers` block, WHAT that column, in a file of version 11 or before | `WHAT, and version N has no sync lengths` |
| an `evenSyncA`, `evenSyncB` or `evenSyncC` column of a `registers` block, WHAT that column, in a file of a version other than 11 | `WHAT, and version N has no even syncs` |
| a filled `evenSyncA`, `evenSyncB` or `evenSyncC` cell other than `1`, WHAT that column | `WHAT at row X is CELL, and an even sync is 1 or empty` |
| a block of a tune whose name is none of `source`, `value`, `registers`, a name beginning `timer`, and in a file of version 7 to 13 `transformation` and `entry` | `tune N opens a "### NAME" table, which this form does not have` |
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

**5.2** WHAT in the whole-number line is the column name, `version`,
`rows`, `rate`, `repeat`, `value`, `value1` to `value3`, `entry`, `row`,
`r0` to `r13`, `syncStepsA` to `syncStepsC`, `shape`, `source`, `target`,
`prescaler`, `count`, `first` or `last`, and in a file of version 12 or
before `true or false` for `timerReset`, `placeReset` and `deferred`. A
reader reads as a whole number: `version`; `rows` and `rate` of the `tune`
block; `repeat` of the `tune` block and of a `source` block where filled;
`value`, or `value1` where `value` is empty, and each filled `value2` and
`value3` cell (4.1 step 5); `entry`; `row` of every block that has it;
each filled `r0` to `r13` cell; each filled `syncStepsA` to `syncStepsC`
cell; in a file of version 13 or 14 each filled cell of a timer block but
`mapping` and the `timerReset`, `placeReset`, `deferred`, `stop`, `claim`
and `restore` cells,
and in a file of version 12 or before `shape` and the cells `shape`
selects but `mapping`, which 3.10 reads. An empty cell read as a whole
number is such an error, so an empty `value` and an empty `value1` report
WHAT `value1`; an empty `repeat` is a table that plays once, an empty `r0`
to `r13` a register the row leaves unchanged, and an empty `syncStepsA` to
`syncStepsC` a sync length the row leaves, in a file of version 12 a sync
length of 1. A `version`, `rows` or `rate` column absent from its block
(2.4) is such an error at the block's one row line; a `row`, `shape` or
`entry` column absent, or a `value` block with neither a `value` nor a
`value1` column, at the first row line; in a file of version 12 or before
a `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset` or
`deferred` column absent from a timer block, at the first row line whose
shape selects it, and a `mapping` column absent reads as an empty cell,
the line `mapping is "", and this form requires a whole number a part` at
the first row line whose shape selects it.

**5.3** An error of the structure is a condition of SPEC.md 1.11. A reader
reports every one present after step 9 of 4.1, one line each, the lines of
SPEC.md 1.11 in the order of 1.12, every line of a tune prefixed `tune N:
` as 1.12 defines for a multi, a source's lines at every row that starts
it. The first condition of SPEC.md 1.11 is, in this form, a file whose
`tune` blocks number zero. The number F of a line prefixed `transformation
F, NAME: ` is the number of the transformation in the tune's list (3.11),
in a file of version 12 or before that of json.md 6.9.

**5.4** An emitter stops at the first text of the structure, in the order of
3.1, with a line feed or a carriage return in it, and reports one line: `a
value with a line feed or a carriage return in it, which this form cannot
write: ` followed by the text, each line feed in it written as the two
characters `\n` and each carriage return as `\r`.

**5.5** A file that breaks a rule of SPEC.md 6 reads into the structure as
any other (json.md 8.4).

---

## 6. Writing

**6.1** An emitter emits the blocks in the order of 3.1, each as its heading
line, `### ` and the name; its column line, the column names of section 3 in
the order listed; and its row lines. A blank line precedes every block but
the first. Every line ends with a line feed, U+000A, the last of the file
included, and the last row line is the last line of the file.

**6.2** An emitter emits a `registers` block in every tune, with a row
line for each row that sets a register, syncs a voice or sets a sync
length, a sync column for each voice some row syncs and a sync length
column for each voice some row sets a length of, a tune whose rows act on
timers alone having a `registers` block of its column line alone, and a
timer block, with every column of 3.9 but `claim` and `restore`, those two
where some row claims or restores the timer, and a row line for each row
that acts on the timer, claims it or restores it, where some row does.

**6.3** An emitter emits a number in decimal, `-` before one below 0 and
the one sign; an empty cell for the `repeat` of a table that plays once,
for a register the row leaves unchanged, for a sync length the row leaves,
and for a field the row leaves (3.9); `1` for a reset, `deferred`, `stop`,
`claim` or `restore` set and an empty cell for one clear; and in `mapping`
a pair `rN:k` for each part the row sets, in register order, separated by
one space, and an empty cell where it sets none. A cell is quoted as 2.5
defines.

**6.4** A file an emitter emits from a structure free of the conditions of
SPEC.md 1.11 reads into a structure that is emitted again as identical
text.

---

## 7. The two forms

**7.1** The two forms encode one structure, and a value present in both
is the same number or text in both:

| json.md | this form |
|---|---|
| `format`, `version` of the file | the `format` and `version` cells of `multi` |
| the length of `tunes` | the `tunes` cell of `multi` |
| the tune at index n minus 1 of `tunes` | the n-th `tune` block and the blocks after it |
| `title`, `composer`, `writer`, `rate`, `rows` of a tune | the cells of those columns in the `tune` block |
| `repeat` of a tune, a number | the `repeat` cell of the `tune` block |
| `repeat` of a tune, `null` | an empty `repeat` cell of the `tune` block |
| the source at index n minus 1 of `sources` | the n-th `source` block of the tune and the `value` block after it |
| `name` and `repeat` of a source | the cells of those columns in the `source` block; `null` is an empty cell |
| the value at index j of `values` | the row line of the `value` block with `row` j and `value` that value |
| the transformation at index n minus 1 of `transformations` | the n-th `transformation` block of the tune and the `entry` block after it |
| `name` of a transformation | the `name` cell of the `transformation` block |
| the entry at index k of `entries` | the row line of the `entry` block with `key` k and `entry` that entry |
| the value v at index i of register column `rn`, v other than -1 | the cell `rn` of the row line of `registers` with `row` i |
| -1 at index i of register column `rn` | an empty cell `rn` of the row line with `row` i, or no row line with `row` i where every register column is -1 at i |
| a register column absent from `registers` | an empty cell `rn` in every row line |
| 1 at index i of sync column `v` of `syncs` | the cell `syncV` of the row line of `registers` with `row` i, `1`, V the voice of `v` |
| 0 at index i of sync column `v` of `syncs` | an empty cell `syncV` of the row line with `row` i, or no row line with `row` i where the row sets no register, syncs no voice and sets no sync length |
| a sync column absent from `syncs` | no `syncV` column in the `registers` block |
| the value n at index i of sync length column `v` of `syncSteps`, n other than -1 | the cell `syncStepsV` of the row line of `registers` with `row` i, n, V the voice of `v` |
| -1 at index i of sync length column `v` of `syncSteps` | an empty cell `syncStepsV` of the row line with `row` i, or no row line with `row` i where the row sets no register, syncs no voice and sets no sync length |
| a sync length column absent from `syncSteps` | no `syncStepsV` column in the `registers` block |
| the value v at index i of a column of `timerT`, v other than -1 | the cell of that column of the row line of the `timerT` block with `row` i |
| -1 at index i of a column of `timerT`, another column other than -1 at i | an empty cell of that column of the row line with `row` i |
| the value k at index i of column `rN` of the `mapping` of `timerT`, k other than -1 | the pair `rN:k` in the `mapping` cell of the row line with `row` i, the pairs in register order separated by one space |
| -1 at index i of every column of `timerT` | no row line with `row` i in the `timerT` block |
| `timerT` absent | no `timerT` block |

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
