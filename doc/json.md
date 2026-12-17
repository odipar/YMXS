# JSON

JSON encodes version 14 of the structure in [SPEC.md](SPEC.md) 1.
[csv.md](csv.md) 7 maps its values to CSV cells. Every clause is
normative except sentences beginning `Note:` and section 10.

---

## 1. Terms

**1.1** The *structure* and its terms are defined in SPEC.md 1.

**1.2** A *reader* reads a file of this form into the structure; an
*emitter* emits a file from the structure. A *writer* is the role of
SPEC.md; the key `writer` (3.1) is text of the structure. A *player* reads
the structure alone.

**1.3** A *file* is UTF-8 text whose first JSON value (RFC 8259) is an
object (section 2); a reader reads that value alone. A reader skips one
byte order mark, U+FEFF, at the start of the text. Note: tools.md 8 defines
a tool that reads each of several values.

**1.4** An *object* and an *array* are JSON's; a *text* is a JSON string; a
*whole number* is a JSON number written as an optional `-` and digits,
-2,147,483,648 to 2,147,483,647. `null` is the value of one key, `repeat`
(3.1, 4.1).

**1.5** A *column* is an array of the R cells of a tune of R rows (3.1),
cell i, from 0, the cell of row i. Each element is a whole number, except
in the `mapping` of a file of version 7 to 12, where each is a whole
number or an array of whole numbers (6.8). In a file of version 13 or 14 a
column of 1.9 has an element a run of cells of -1, and in another column,
or in a file of version 12 or before, element i is cell i.

**1.6** -1 in a register column marks a row that leaves the register
unchanged (5.3); in a timer column, a row that leaves that field, or a
reset or deferral clear (6.1), and in a file of version 12 or before a
column the row's shape leaves out (6.8). Note: -1 is outside the range of
every register and every field of an operation, so it is distinct from
every value.

**1.7** Rows are numbered from 0 in row order; tunes from 1 in `tunes`
order; sources from 1 in `sources` order; the rows of a source from 0
in `values` order; transformations from 1 in `transformations` order; the
entries of a transformation from 0 in `entries` order, each number the key
of its entry.

**1.8** A *key* is a member name of an object, *present* where the
object has that member and *absent* otherwise.

**1.9 Runs.** In a file of version 13 or 14, in a column of `registers`
(5.1), of a timer object (6.1), of a `mapping` object (6.7) and of
`syncSteps` (5.5), n consecutive cells of -1 are the one element -n:
`-1,-1,-1` is `-3`, and one cell of -1 is `-1`. A reader reads an element
-n as n cells of -1 and every other element as one cell; the cells of the
column, the runs read, are R in number (8.1). An emitter emits each run of
cells of -1 between two other cells, or between a cell and an end of the
column, as one element, so a column has one encoding. In a file of version
12 or before an element below -1 is one cell, read as that version defines
it (5.3, 6.8).

---

## 2. The file

**2.1** One object:

| key | value | meaning |
|---|---|---|
| `format` | the text `ymxs` | this form |
| `version` | the whole number 14, or 13, 12, 11, 10, 9, 8, 7, 6, 5, 4 or 3 for a file of a version before it (2.4) | the version of the structure |
| `tunes` | an array of tune objects (section 3); an empty array is an error of the structure (2.3) | the tunes of the multi; tune n is the element at index n minus 1 |

**2.2** A reader reads the listed keys of each object of this form and
skips unknown keys. An emitter
emits only the listed keys, each once, in the order of its section.

**2.3** An empty `tunes` array is an empty multi, an error of the structure
(8.3).

**2.4** A writer writes version 14. A reader reads version 14 and the
eleven versions before it. In a file of version 13 or before a `claim` or
a `restore` column of a timer object (6.1) is an error of the form (8.1),
and the claims and the restores of every row are empty, so each timer of
the tune is implicit (SPEC.md 1.10). In a file of version 12 or before a
timer object is that of 6.8, and its starts, retunes, stops, remaps and
recuts read as the starts, changes and stops 6.8 defines. In a file of
version 11 or before a `syncSteps` key (3.1) is an error of the form
(8.1). In a file of version 11 a reader reads an `evenSyncs` key, an
object of the shape of `syncs` (5.4): 1 at index i of the column of a
voice is a sync length of 2 of the voice at row i, and 0 one of 1 (SPEC.md
1.6); in a file of another version an `evenSyncs` key is an error of the
form (8.1). In a file of version 12 a `syncSteps` column, and in a file of
version 11 an `evenSyncs` column, is the length at each row, read into the
lengths a row sets as 5.5 defines. In a file of version 12 or before a
`target` of 28 to 30 is an error of the form (6.6, 8.1). In a file of
version 9 or before a `syncs` key (3.1) and a `target` of 25 to 27 (6.6)
are errors of the form (8.1). In a file of version 8 or before a `source`
of 0 is an error of the form (6.6, 8.1). In a file of version 7 or before
a reader skips the `first` and `last` columns (6.8) and reads every start
under the whole table of its source, rows 0 to R - 1 of a source of R rows
(SPEC.md 3.7.1); `shape` 4 there is an error of the form (8.1). In a file
of version 6 or before a reader skips a `mapping` column (6.8) and a
`transformations` key (3.1), and reads every start with the mapping of no
parts, the identity in every part (SPEC.md 3.6.3); `shape` 3 there is an
error of the form (8.1). A file of version 5 reads as version 6: the two
differ in the row a deferred start with `placeReset` clear begins its
source at (SPEC.md 3.5.3), which version 5 put at R - 1, the last row's
number, modulo the row count of that source. In a file of version 4 or 3 a
reader skips a `deferred` column (6.8) and reads every start with
`deferred` clear. A file of version 3 has one value a row in every source
and a `target` of 0 to 13, the shapes that version defines, and reads as
the structure those make. A row of several values or a `target` above 13
in a file of version 3 is an error of the form (8.1), as is any other
version (SPEC.md 8).

---

## 3. A tune

**3.1** An object, R the value of `rows`:

| key | value | meaning |
|---|---|---|
| `title` | a text | the tune's title |
| `composer` | a text | the tune's composer |
| `writer` | a text | the program or the person that produced the tune |
| `rate` | a whole number, 1 upward | the tune's rate: the frames a second the player is called at |
| `rows` | a whole number R, 1 upward | the row count: the length of every column of the tune |
| `repeat` | a whole number from 0 to R minus 1, or `null` | the repeat row; `null` marks a tune that plays once |
| `sources` | an array of source objects (section 4) | the sources of the tune, in number order (SPEC.md 1.9) |
| `transformations` | an array of transformation objects (3.7) | the transformations of the tune, in number order (SPEC.md 1.9) |
| `registers` | an object (section 5) | the registers the rows set, a column a register |
| `syncs` | an object (5.4) | the voices the rows sync, a column a voice (SPEC.md 3.9) |
| `syncSteps` | an object (5.5) | the sync lengths the rows set, a column a voice (SPEC.md 1.6, 3.9.1) |
| `timerA`, `timerB`, `timerC`, `timerD` | an object each (section 6) | the operations the rows perform on the effect of that timer, a column a field |

**3.2** Every tune requires `title`, `composer`, `writer`, `rate`, `rows`
and `sources`, and in a file of version 7 to 13 `transformations`. An
absent `repeat` reads as `null`; absent `registers`, `syncs` and
`syncSteps` read as an empty object; an absent timer object leaves that
timer unchanged on every row. `null` for `registers`, `syncs`,
`syncSteps`, `evenSyncs` or `timerT` is an error (8.1). An emitter emits
`registers` and `transformations` in every tune, `syncs` in a tune some
row of which syncs a voice, `syncSteps` in a tune some row of which sets a
sync length, and a timer object for each timer a row acts on.

**3.3** The empty text is a value of `title`, `composer` and `writer`.

**3.4** Source n of the tune is the element at index n - 1 of
`sources`, and transformation n the element at index n - 1 of
`transformations`; an emitter emits the tune's lists in number order. In
a file of version 12 or before the lists are those of 6.9.

**3.5** Every source and every transformation of a file of version 13 or
14 is in the tune, started or not and selected or not (SPEC.md 1.9).

**3.6** Row i of the tune is cell i of every column of the tune (1.5).

**3.7 A transformation.** An object, E the length of `entries`:

| key | value | meaning |
|---|---|---|
| `name` | a text | the transformation's name, text for display and for reports; a player skips it |
| `entries` | an array of E whole numbers | the entries of the transformation (SPEC.md 3.6.1): entry k, the value written for key k, is the element at index k |

`name` and `entries` are present in every transformation. An element of
`entries` other than a whole number is an error (8.1). An E outside 1 to
256, and an entry outside 0 to 255, are errors of the structure (SPEC.md
1.11, 8.3).

**3.8** Transformation n is selected by a part of number n (6.7, SPEC.md
3.6.3).

---

## 4. A source

**4.1** An object, V the length of `values`:

| key | value | meaning |
|---|---|---|
| `name` | a text | the source's name; a report names a source by it, and a player skips it |
| `repeat` | a whole number from 0 to V minus 1, or `null` | the row the source repeats to; `null` marks a source that plays once |
| `values` | an array of V rows, V at least 1: a row is a whole number where the source has one value a row, and an array of two or three whole numbers where it has more | the rows of the source; row j is the element at index j, and a row of several values is a value a register of the target that runs it (SPEC.md 3.1.1) |

**4.2** `name` and `values` are present in every source; an absent
`repeat` reads as `null`. Every row of one source has one shape: a whole
number in each, or an array of one length, two or three, in each. An
element of `values` other than a whole number or such an array, and an
array of another length or of an element other than a whole number, are
errors (8.1). An empty `values` is a source of no rows, an error of the
structure (SPEC.md 1.11, 8.3). In a file of version 12 or before it reads
as one value a row, and on a target of two or three registers its line is
`a source of 1 values a row on setRn, which reads U` of 8.1, which ends
the reading (7.1 step 8).

**4.3** Validate source values through the parts of each start: identity
values must fit the target register; transformation keys must fit the
entry list, and the selected entries must fit the register. Repeat this
for every change of the mapping on that timer (SPEC.md 3.6.5; ranges in
5.1). Failures are errors of the structure (8.3).

---

## 5. The registers

**5.1** `registers` is an object whose keys are among `r0` to `r13`,
each with a column; `rn` is Rn of SPEC.md 2, its values in the
register's range:

| key | register | range |
|---|---|---|
| `r0`, `r2`, `r4` | R0, R2, R4: the low byte of the tone period of voice A, B and C | 0 to 255 |
| `r1`, `r3`, `r5` | R1, R3, R5: the high four bits of the tone period of voice A, B and C | 0 to 15 |
| `r6` | R6: the noise period | 0 to 31 |
| `r7` | R7: mixing, six bits | 0 to 63 |
| `r8`, `r9`, `r10` | R8, R9, R10: the volume of voice A, B and C | 0 to 31 |
| `r11`, `r12` | R11, R12: the low byte and the high byte of the envelope period | 0 to 255 |
| `r13` | R13: the envelope shape | 0 to 15 |

**5.2** An emitter emits the column of each register some row sets, those
alone; a reader reads an absent column as -1 at every row.

**5.3** Cell i of `rn` is -1 where row i leaves Rn unchanged, otherwise
the value row i sets. A reader reads -1 as absence and every other whole
number as a value, so in a file of version 12 or before one below -1, and
in every file one above the range, is an error of the structure (8.3).

**5.4 The syncs.** `syncs` is an object whose keys are among `a`, `b` and
`c`, each with a column for voice A, B and C: cell i is 1 where row i
syncs the voice (SPEC.md 3.9) and 0 where it leaves it. An emitter emits
the column of each voice some row syncs, those alone; a reader reads an
absent column as 0 at every row. A value other than 0 and 1 is an error of
the form (8.1).

**5.5 The sync lengths.** `syncSteps` is an object whose keys are among
`a`, `b` and `c`, each with a column for voice A, B and C: cell i is the
sync length row i sets for the voice (SPEC.md 1.6, 3.9.1), and -1 where
row i leaves it. A reader reads every whole number other than -1 as a
length, so one outside 1 to 16 is an error of the structure (8.3), and
reads an absent column as -1 at every row. An emitter emits the column of
each voice some row sets a length of, those alone.

In a file of version 12 cell i is the sync length of the voice at row i, 1
for a voice the row leaves out; a reader reads an absent column as 1 at
every row. A reader reads it into lengths a row sets: row i sets the
length of a voice where it differs from the voice's length at the row
before, row 0 where it differs from 1, and the repeat row also where it
differs from the length at the last row, so every frame has the length of
its row. A length outside 1 to 16 that several rows repeat is then
reported at the row that sets it (8.3).

---

## 6. The effects

**6.1** `timerA` to `timerD` are each an object of columns, a column for
each field some row of the tune sets on the effect of that timer, in a
file of version 13 or 14; 6.8 defines the object of version 12 or before.
T is the timer's letter, S the length of `sources`, M the length of
`transformations`, R the rows of the source of a start, 1 for copy from
frame (SPEC.md 3.8), and of each start on Timer T for the cut of a change.
A column has a value at a row that sets that field and -1 at a row that
leaves it:

| key | value at a row that sets it | meaning |
|---|---|---|
| `source` | 0 to S | the number of the source of a start (1.7), 0 for copy from frame (SPEC.md 3.8) |
| `target` | 0 to 30 | the target of a start, of that number (SPEC.md 3.1.2): 0 to 13 is `setRn`, 14 to 24 the targets of two and three registers, and 25 to 30 the targets of a sync |
| `prescaler` | 4, 10, 16, 50, 64, 100 or 200 | the divisor of the prescaler of a start or a change |
| `count` | 0 to 255 | the count of a start or a change, the value of the timer's data register |
| `timerReset` | 1 | `timerReset` of a start or a change set; -1 is clear |
| `placeReset` | 1 | `placeReset` of a start or a change set; -1 is clear |
| `deferred` | 1 | `deferred` of a start set (SPEC.md 3.5); -1 is clear |
| `mapping` | an object of columns `r0` to `r13` (6.7) | the parts of the mapping of a start or a change, a column a register |
| `first` | 0 to R - 1 | the first row of the cut of a start or a change (SPEC.md 3.7.1) |
| `last` | `first` to R - 1 | the last row of that cut |
| `stop` | 1 | a stop |
| `claim` | 1 | a claim of Timer T at the row (SPEC.md 1.6, 4.7); -1 is clear |
| `restore` | 1 | a restore of Timer T at the row (SPEC.md 1.6, 4.7); -1 is clear |

**6.2** Index i of the columns is the operation of row i on Timer T: a
stop where `stop` is 1; a start where `source` is other than -1, with
each field whose column is other than -1 there; a change where another
column of an operation, a column before `stop` in 6.1, is other than -1,
with each such field; none where each of those columns is -1 there. A
start or a change has a reset clear, and a start `deferred` clear, where
that column is -1. Beside its operation, row i claims Timer T where
`claim` is 1 and restores it where `restore` is 1.

**6.3** At each row a reader reads the columns in the order of 6.1,
verifying each as read (6.4, 6.6, 6.7), then the other conditions of 6.4
in their order. A reader reads an absent column as -1 at every row. An
emitter emits a timer object for each timer some row acts on, claims or
restores, and in it the column of each field some row sets, those alone,
in the order of 6.1: for a start `source`, `target`, each of its
prescaler, count, mapping and cut present, and each reset and `deferred`
set; for a change each of its fields present and each reset set; for a
stop `stop`; `claim` where some row claims the timer, and `restore` where
some row restores it. Note: a timer object whose every operation is a
stop, and whose rows claim and restore no timer, is the column `stop`
alone.

**6.4** Each of these is an error of the form (8.1), the first verified as
its value is read: a value of `timerReset`, `placeReset`, `deferred`,
`stop`, `claim` or `restore` other than 1 and -1; `stop` 1 at a row that
sets another column of an operation; `target` or `deferred` other than -1
at a row whose `source` is -1; `first` other than -1 at a row whose
`last` is -1, or the reverse.

**6.5** `target` -1 at a start leaves the target the timer keeps
(SPEC.md 1.7).

**6.6** `target` other than -1 outside 0 to 30, or outside 0 to 27 in a
file of version 10 to 12, or outside 0 to 24 in a file of version 9 or
before, `source` outside 0 to S in a file of version 12 or before, or
outside 1 to S in a file of version 8 or before, and `prescaler` other
than the seven divisors are errors (8.1). In a file of version 13 or 14 a
`source` above S is an error of the structure (SPEC.md 1.11, 8.3), and an
element below -1 a run (1.9). `count` outside 0 to 255, a prescaler and
count whose rate (SPEC.md 3.3) exceeds 125,000 ticks a second, a `first`
or a `last` outside 0 to R - 1, and a `last` below `first` are errors of
the structure (SPEC.md 3.7.1, 8.3).

**6.7 Mappings.** In a file of version 13 or 14, `mapping` is an object
whose keys are among `r0` to `r13`, each a column of R cells: cell i is
the number of the transformation of the part of register Rn that row i
sets, 0 the identity and n transformation n, and -1 where row i leaves
that part. A value other than a whole number is an error of the form
(8.1); a number above M, M the length of `transformations`, is an error of
the structure (SPEC.md 1.11, 8.3), and an element below -1 a run (1.9). A
reader reads an absent column as -1 at every row. An emitter emits the
column of each register some row of the timer sets a part of, those alone,
in register order, and emits `mapping` where some row sets a part.

**6.8 A timer object of version 12 or before.** In a file of version 12
or before, `timerA` to `timerD` are each an object of the keys of 6.1
other than `stop`, and `shape`, each a column. `shape` has a value at
every row; each other column has a value where the shape selects it and
-1 elsewhere:

| `shape` | operation | the columns it selects, in read order | the columns that are -1 |
|---|---|---|---|
| -1 | none: the row leaves the effect of Timer T as it was | none | the other ten |
| 0 | a start that sets every field | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping`, `first`, `last` | none |
| 1 | a retune: a change of the prescaler and the count | `prescaler`, `count`, `timerReset`, `placeReset` | `source`, `target`, `deferred`, `mapping`, `first`, `last` |
| 2 | a stop | none | the other ten |
| 3 | a remap: a change of the mapping, both resets clear | `mapping` | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `first`, `last` |
| 4 | a recut: a change of the cut, both resets clear | `first`, `last` | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping` |

At each row a reader reads `shape`, then the columns the shape selects in
that order, verifying each as read (6.6, 6.7), those columns alone. A
column absent where the shape of some row selects it is an error (8.1).
`timerReset`, `placeReset` and `deferred` are 1 for true and every other
whole number for false. Note: a retune on an idle timer started that
timer with no source in version 12; as a change it leaves the timer idle
(SPEC.md 4.3).

In such a file `mapping`, at a start or a remap, is `0` or an array of
whole numbers, M the length of `transformations`: `0` is the identity in
every part, and an array one part per element, in the register order of
the target (SPEC.md 3.1.1), 0 the identity and n transformation n. An
array whose every element is 0, the empty array included, an element
outside 0 to M, and a value other than `0` and an array of whole numbers
are errors of the form (8.1). A start sets its target and the part of each
register of its target: part i of its mapping for register i, the identity
for each where its mapping is `0` or the file is of version 6 or before. A
remap sets, for each target a start on its timer runs, part i for register
i of that target, where some row starts that timer; a remap on another
timer reads as a row that leaves the timer alone. A retune and a recut set
no part.

**6.9 The lists of version 12 or before.** In a file of version 12 or
before, the sources of the tune are those of `sources` a row starts, in
the order of the first start of each: read the rows from row 0 to the
last, within a row the timers A, B, C, D, and append the source of each
start that is new to the list, copy from frame excepted. Two sources are
one where their names are equal, their values equal in number and order a
row at a time, and their repeat rows both absent or both present and
equal. The transformations are those a part of the mapping of a start or
a remap selects, in the order of the first part that selects each: rows
from first to last, timers A to D within a row, parts from part 0; two
transformations of equal names and entries are one. A source of `sources`
no row starts, and a transformation of `transformations` no part selects,
are errors of the form (8.1). Note: a file an emitter of version 12
wrote lists both in these orders already.

---

## 7. Reading

**7.1** In order; the reader stops at the first error of the form (8.1),
reports every error of the structure at once (8.3), and ends with the multi
where every step passes.

1. Parse the text as JSON; the first value is the file (1.3).
2. Read `format`, a text equal to `ymxs`.
3. Read `version`, a whole number equal to 3, 4, 5, 6, 7, 8, 9, 10, 11,
   12, 13 or 14 (2.4).
4. Read `tunes`, an array; for each element in order, tune n at index
   n - 1, steps 5 to 11.
5. Read `rows`, a whole number R. An R below 1 is a tune of no rows, the
   empty table of SPEC.md 1.11, and a line of 8.1 reports R as read.
6. Read `sources`, an array; for each element read `values` (an array),
   `name` (a text), each row of `values` in order, and `repeat` (a whole
   number, `null` or absent), in that order. Of a row, the first of these
   met is its line of 8.1: an array in a file of version 3; an array of a
   length other than 2 and 3; an element of an array other than a whole
   number; a row other than an array or a whole number. After the last
   row, a row whose count of values is other than row 0's is the shape
   line of 8.1, N the count of row 0 and K that of the first row that
   differs. Then, in a file of version 7 to 13, read `transformations`, an
   array; for each element read `entries` (an array), `name` (a text) and
   each entry in order (a whole number), in that order.
7. Read `registers` where present, an object; for each key `r0` to `r13`
   present, in that order, verify an array of R cells (1.9) and read cell
   0 to R - 1, each a whole number, each other than -1 the value the row
   sets. Then read `syncs` where present, an error of the form in a file
   of version 9 or before, an object; for each key `a` to `c` present, in
   that order, verify an array of R cells (1.9) and read cell 0 to R - 1,
   each a whole number, 0 or 1, each 1 a sync of the voice at that row.
   Then read `syncSteps` where present, an error of the form in a file of
   version 11 or before, an object; for each key `a` to `c` present, in
   that order, verify an array of R cells (1.9) and read cell 0 to R - 1,
   each a whole number, each other than -1 the sync length the row sets,
   and in a file of version 12 each the sync length of the voice at that
   row (5.5). Then read `evenSyncs` where present, an error of the form in
   a file of a version other than 11, as `syncs`, each 1 a sync length of
   2 of the voice at that row, read as 5.5 reads a file of version 12.
8. Read `timerA` to `timerD` where present, in that order, an object each.
   In a file of version 13 or before, a `claim` key of the object, then a
   `restore` key, is an error of the form. In a file of version 13 or 14,
   for each row i from 0 to R - 1 read cell i of each column present, in
   the order of 6.1: `source`, `target` (0 to 30 or -1), `prescaler` (one
   of the seven divisors), `count`, `timerReset`, `placeReset` and
   `deferred` (1 or -1), the columns of `mapping` in register order (6.7),
   `first`, `last`, `stop`, `claim` and `restore` (1 or -1); then the
   other conditions of 6.4 in their order. In a file of version 12 or
   before, for each row i read `shape` at index i, one of -1, 0, 1, 2, 3
   in a file of version 7 to 12, and 4 in a file of version 8 to 12, then
   for a start `source` (0 to S, 1 to S in a file of version 8 or before),
   `target` (0 to 27, 0 to 24 in a file of version 9 or before),
   `prescaler` (one of the seven divisors), `count`, `timerReset`,
   `placeReset`, in a file of version 5 to 12 `deferred`, in a file of
   version 7 to 12 `mapping`, and in a file of version 8 to 12 `first` and
   `last`; for a retune `prescaler`, `count`, `timerReset` and
   `placeReset`; for a remap `mapping`; and for a recut `first` and
   `last`; the `mapping` at cell i verified in this order, each a line of
   8.1: 0 or an array of whole numbers; of an array, an element other than
   0 among them; each element in order, 0 to M; and after the columns of a
   start whose `source` is 1 to S, that the source has the values a row
   its target reads (SPEC.md 3.1.1, 3.2.1), a line of 8.1. A column is
   verified an array of R cells (1.9) and a whole number at cell i as it
   is read, before its value, and in a file of version 12 or before
   present.
9. Read `title`, `composer`, `writer` (a text each), `rate` (a whole
   number), `repeat` (a whole number, `null` or absent), in that order.
10. In a file of version 7 to 12, verify that the mapping of each start,
    and of each remap against the target of each start on its timer, has
    no parts or a part for each value its target reads (6.8); in a file of
    version 12 or before, that every source is started by some row and
    that every transformation is selected by a part (6.9).
11. The tune is the rows, one an index, each with the registers it sets,
    its operation on each timer and the timers it claims and restores.
12. After the last tune, verify the multi against SPEC.md 2 and 3
    (8.3).

---

## 8. Errors

**8.1** An error of the form is a condition of the text that ends the
reading (7.1), reported as one line, except the last two conditions below,
reported once for each unstarted source, in `sources` order, then once for
each unused transformation, in `transformations` order, one line each. KEY
is the key; N, L, S and R numbers, R as read, 0 or below included; K the
key of an entry, and a number in the line of a source's rows of N and of K
values; T a timer letter; COL a column name; I a row number; J a row
number within a source; M the length of `transformations`; V the key of a
voice's column of `syncs`, `syncSteps` or `evenSyncs`, `a`, `b` or `c`; W
the values a row of a source, 1 for a source of no rows (4.2), and U the
values its target reads; P the parts of a mapping; `rN` a key of a
`mapping` object, N 0 to 13; `setRn` the target's name (SPEC.md 3.1.2);
NAME a source's or a transformation's name, each line feed in it written
as the two characters `\n` and each carriage return as `\r`. X is the
value read as JSON text, an array or an object written with no white space
between tokens, each number in it as written in the file and each text in
it as 9.7 defines; `null` where the key is absent; `an array` in place of
the array where the value of `registers`, of `syncs`, of `syncSteps`, of
`evenSyncs`, of a `timerT` or of a `mapping` is an array; and the text
with its quotation marks removed in the `a tree of X` line.

| condition | the line |
|---|---|
| the text is not JSON | `this is not JSON: ` followed by the parser's report |
| `format` absent or not a text | `format is X, and this form requires a text` |
| `format` a text other than `ymxs` | `a tree of X, and this reads ymxs` |
| `version` absent or not a whole number | `version is X, and this form requires a whole number` |
| `version` other than 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13 and 14 | `version N, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13 or 14` |
| a row of `values` that is an array, in a file of version 3 | `source NAME has a row of several values, and version 3 has one value a row` |
| `tunes`, `sources` or `values` absent or not an array | `KEY is X, and this form requires an array` |
| `transformations` or `entries` absent or not an array, in a file of version 7 to 13 | `KEY is X, and this form requires an array` |
| `rows` or `rate` absent or not a whole number | `KEY is X, and this form requires a whole number` |
| `title`, `composer`, `writer` or a source's `name` absent or not a text | `KEY is X, and this form requires a text` |
| a transformation's `name` absent or not a text, in a file of version 7 to 13 | `KEY is X, and this form requires a text` |
| `repeat` present, not `null` and not a whole number | `repeat is X, and this form requires a row number or null` |
| an element of `values`, or an element of an array in it, not a whole number | `NAME at row J is X, and this form requires a whole number`, X that element |
| an element of `entries` not a whole number, in a file of version 7 to 13 | `NAME at entry K is X, and this form requires a whole number`, X that element |
| a row of `values` an array of N elements, N other than 2 and 3 | `a row of N values in source NAME, and a row is a number or two or three values` |
| rows of one source of N values and of K, N other than K | `source NAME has rows of N and of K values, and a source has one shape` |
| `registers` present and not an object | `registers is X, and this form requires a column a register` |
| `timerT` present and not an object | `timerT is X, and this form requires a column a part of an effect` |
| a `claim` key of `timerT`, in a file of version 13 or before | `timerT claim, and version N has no claims` |
| a `restore` key of `timerT`, in a file of version 13 or before | `timerT restore, and version N has no restores` |
| register column `rN` not an array | `rN is X, and this form requires a column` |
| register column `rN` of L cells other than R | `rN is L values long, and the tune has R rows` |
| a value of register column `rN` not a whole number | `rN at row I is X, and this form requires a whole number` |
| `syncs` present in a file of version 9 or before | `syncs, and version N has no syncs` |
| `syncs` present and not an object | `syncs is X, and this form requires a column a voice` |
| sync column `V` not an array | `syncs V is X, and this form requires a column` |
| sync column `V` of L cells other than R | `syncs V is L values long, and the tune has R rows` |
| a value of sync column `V` not a whole number | `syncs V at row I is X, and this form requires a whole number` |
| a value of sync column `V` other than 0 and 1 | `syncs V at row I is N, and a sync is 0 or 1` |
| `syncSteps` present in a file of version 11 or before | `syncSteps, and version N has no sync lengths` |
| `syncSteps` present and not an object | `syncSteps is X, and this form requires a column a voice` |
| sync length column `V` not an array | `syncSteps V is X, and this form requires a column` |
| sync length column `V` of L cells other than R | `syncSteps V is L values long, and the tune has R rows` |
| a value of sync length column `V` not a whole number | `syncSteps V at row I is X, and this form requires a whole number` |
| `evenSyncs` present in a file of a version other than 11 | `evenSyncs, and version N has no even syncs` |
| `evenSyncs` present and not an object | `evenSyncs is X, and this form requires a column a voice` |
| even sync column `V` not an array | `evenSyncs V is X, and this form requires a column` |
| even sync column `V` of L cells other than R | `evenSyncs V is L values long, and the tune has R rows` |
| a value of even sync column `V` not a whole number | `evenSyncs V at row I is X, and this form requires a whole number` |
| a value of even sync column `V` other than 0 and 1 | `evenSyncs V at row I is N, and an even sync is 0 or 1` |
| `shape` absent, or a timer column absent where a shape selects it, in a file of version 12 or before | `Timer T has no "COL" column` |
| a timer column not an array | `Timer T's COL is X, and this form requires a column` |
| a timer column of L cells other than R | `Timer T's COL is L values long, and the tune has R rows` |
| a value of a timer column other than `mapping` not a whole number | `Timer T's COL at row I is X, and this form requires a whole number` |
| `shape` other than -1, 0, 1 and 2 in a file of version 6 or before | `row I sets shape N on Timer T, and a shape is -1, 0, 1 or 2` |
| `shape` other than -1, 0, 1, 2 and 3 in a file of version 7 | `row I sets shape N on Timer T, and a shape is -1, 0, 1, 2 or 3` |
| any other `shape` outside -1 to 4, in a file of version 8 to 12 | `row I sets shape N on Timer T, and a shape is -1, 0, 1, 2, 3 or 4` |
| a value of `timerReset`, `placeReset`, `deferred`, `stop`, `claim` or `restore` other than 1 and -1, in a file of version 13 or 14 | `timerT COL at row I is N, and COL is 1 or -1` |
| `stop` 1 at a row that sets another column of an operation, COL the first in the order of 6.1, in a file of version 13 or 14 | `row I stops Timer T and sets COL, and a stop sets no field` |
| `target` or `deferred` other than -1 at a row whose `source` is -1, COL the first of the two, in a file of version 13 or 14 | `row I sets COL on Timer T without a source, and COL is a field of a start` |
| `first` other than -1 at a row whose `last` is -1, or the reverse, COL the one other than -1 and OTHER the other, in a file of version 13 or 14 | `row I sets COL on Timer T without OTHER, and a cut is the two together` |
| `source` outside 0 to S in a file of version 12 or before, or outside 1 to S in a file of version 8 or before | `row I starts source N, and the tune runs S` |
| `mapping` at a start or a remap other than 0 and an array of whole numbers, in a file of version 7 to 12 | `Timer T's mapping at row I is X, and this form requires 0 or an array of whole numbers` |
| `mapping` at a start or a remap an array whose every element is 0, the empty array included, in a file of version 7 to 12 | `Timer T's mapping at row I is X, and a mapping of the identity in every part is 0` |
| an element of `mapping` outside 0 to M, in a file of version 7 to 12 | `row I maps through transformation N, and the tune has M` |
| `target` above 13 in a file of version 3 | `target N, and version 3 reaches 0 to 13` |
| `target` above 24 in a file of version 4 to 9, L the version | `target N, and version L reaches 0 to 24` |
| `target` above 27 in a file of version 10 to 12, L the version | `target N, and version L reaches 0 to 27` |
| any other `target` outside 0 to 30 | `no target N: a tune reaches 0 to 30` |
| `prescaler` other than the seven divisors | `no prescaler divides by N: a timer's are 4, 10, 16, 50, 64, 100 and 200` |
| `mapping` present and not an object, in a file of version 13 or 14 | `Timer T's mapping is X, and this form requires a column a register` |
| a column `rN` of `mapping` not an array, in a file of version 13 or 14 | `Timer T's mapping rN is X, and this form requires a column` |
| a column `rN` of `mapping` of L cells other than R, in a file of version 13 or 14 | `Timer T's mapping rN is L values long, and the tune has R rows` |
| a value of a column `rN` of `mapping` not a whole number, in a file of version 13 or 14 | `Timer T's mapping rN at row I is X, and this form requires a whole number` |
| a start whose source has W values a row on a target that reads U, U other than W, in a file of version 12 or before | `a source of W values a row on setRn, which reads U` |
| the mapping of a start of P parts, P of 1 or more and other than the U values its target reads, or of a remap and the target of a start on its timer, the first in row order, in a file of version 7 to 12 | `row I: Timer T: a mapping of P parts on setRn, which reads U` |
| a source of `sources` that no row starts, in a file of version 12 or before | `source N, NAME, is started by no row, and a source a tune does not run is dropped where this form is read` |
| a transformation of `transformations` that no row uses, in a file of version 7 to 12 | `transformation N, NAME, is used by no row, and a transformation a tune does not map through is dropped where this form is read` |

**8.2** A value other than an object where one is required reads as an empty
object, so the line is that of the first key read from it: `format is null,
and this form requires a text` for the file, `rows is null, and this form
requires a whole number` for a tune, `values is null, and this form requires
an array` for a source, `entries is null, and this form requires an array`
for a transformation. An empty text is not JSON, and its line is the first
of 8.1. A `registers`, a `syncs`, a `syncSteps`, an `evenSyncs` or a
`timerT` other than an object has its line in 8.1.

**8.3** An error of the structure is a condition of SPEC.md 1.11. A reader
reports every one present after step 12 of 7.1, one line each, the lines
of SPEC.md 1.11 in the order of 1.12, every line of a tune prefixed `tune
N: ` as 1.12 defines for a multi, a source's lines at every row that
starts it. The first condition of SPEC.md 1.11 is, in this form, an empty
`tunes` array (2.3). The number F of a line prefixed `transformation F,
NAME: ` is the number of the transformation in the tune's list (3.4), in a
file of version 12 or before that of 6.9.

**8.4** A breach of a rule of SPEC.md 6 is a warning (SPEC.md 6.5), reported
by a check, and a reader reads such a tune as any other; tools.md 5 defines
the tools that run the check after reading.

---

## 9. Layout

**9.1** A reader reads any white space between the tokens of the JSON value
and the members of an object in any order, the last of two members of one
name: it reads any layout.

**9.2** An emitter emits this layout. The *depth* of a value is 1 for
the file's object and d + 1 inside an object or array at depth d; an
*indent* of d is 2d spaces.

| value | depth | layout |
|---|---|---|
| the file's object | 1 | one key a line (9.3) |
| `tunes` | 2 | one tune a line (9.5) |
| a tune | 3 | one key a line (9.3) |
| `sources` | 4 | one source a line (9.5) |
| `transformations` | 4 | one transformation a line (9.5) |
| `registers`, `syncs`, `syncSteps`, `timerA` to `timerD` | 4 | one key a line (9.3) |
| a source | 5 | one line (9.4) |
| a transformation | 5 | one line (9.4) |
| a column | 5 | 20 values a line (9.6) |
| `values` | 6 | 20 values a line (9.6) |
| `entries` | 6 | 20 values a line (9.6) |
| a `mapping` object | 5 | one key a line (9.3) |
| a column of a `mapping` object | 6 | 20 values a line (9.6) |
| an array of a `mapping` column of version 12 or before | 6 | 20 values a line (9.6) |

**9.3** An object at depth 1 to 4 with a key, and a `mapping` object: `{`,
a line feed, each member on a line as the indent of d, the key in
quotation marks, `: ` and the value, `,` after every member but the last,
then a line feed, the indent of d - 1 and `}`; empty, `{}`.

**9.4** An object at depth 5 other than a `mapping` object: one line, `{`,
the members as `"key": value` separated by `, `, and `}`, as
`{"name": "square 13", "repeat": 0, "values": [13,0]}` in section 10.

**9.5** An array at depth 2 to 4 with an element: `[`, a line feed, each
element on a line as the indent of d and the element, `,` after every
element but the last, then a line feed, the indent of d - 1 and `]`; empty,
`[]`.

**9.6** An array at depth 5 or 6: `[`, the elements separated by `,`
alone, `]`, a run of 1.9 one element; after every twentieth element the `,`
is followed by a line feed and the indent of d; empty, `[]`.

**9.7** A number is decimal, `-` before one below 0 and the one sign. `null`
is the `repeat` of a table that plays once. A text is in quotation marks
with `"` as `\"`, `\` as `\\`, U+0008 as `\b`, U+000C as `\f`, U+000A as
`\n`, U+000D as `\r`, U+0009 as `\t`, every other U+0000 to U+001F as
`\u00XX`, XX two upper-case hexadecimal digits, and every other character as
it is.

**9.8** The file ends with one line feed, U+000A, after the closing
`}`.

**9.9** A file an emitter emits from a structure free of the conditions of
SPEC.md 1.11 reads into a structure that is emitted again as identical
text.

---

## 10. The example

**10.1** `doc/tunes/example.json`, informative: four rows and one
effect, a square wave on voice A's volume started on Timer A at row 0,
changed at row 1, stopped at row 3.

```json
{
  "format": "ymxs",
  "version": 14,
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
        "r7": [56,49,-1,56],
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

**10.2** Five register columns of fourteen, one timer object of nine
columns and a `mapping` object of one. Row 0 is a start that sets every
field: its target, the part of R8, the identity, so `transformations` is
empty, the cut of rows 0 to 1, the whole table of `square 13`, and both
resets; its `deferred` is clear, and no row sets it, so `timerA` has no
`deferred` column (6.3). Row 1 is a change of the prescaler and the count,
its resets clear; row 2 leaves Timer A alone, so every column of `timerA`
is -1 there; row 3 is a stop. A run of cells of -1 is one element (1.9):
`r8` is `[-3,12]`, three rows that leave R8 and then 12.
`doc/tunes/example.csv` is the same tune in the CSV form (csv.md 8).

**10.3 A fade.** `doc/tunes/fade.json`, informative, uses the `Vn` volume
transformations of SPEC.md 3.6.5. Its `transformations` array begins with
`V15` and ends with `V0`, each entry list on one line. The mapping below
is the parts of the registers of the target, in its register order.

| tune rows | operation | mapping |
|---|---|---|
| 0 | start `square 15` on `setR8`, Timer A | `[1]`, through `V15` |
| 1 to 15 | change the part of R8 of Timer A, leaving the source running | `[2]` through `[16]`, selecting `V14` down to `V0` |
| 16 | stop Timer A | unused (`-1`) |
| 16 | start `chord` on `setVoiceA`, Timer B | `[0,0,6]`: the identity for R0 and R1, the tone, and `V10` for R8, the volume |

The chord uses another timer because the file was written before version
13, where a remap fitted every start on its timer; at version 13 a change
of the part of R8 fits `setR8` and `setVoiceA` alike (SPEC.md 3.6.6).
