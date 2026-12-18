# JSON

Read [example.json](tunes/example.json) alongside
[the annotated example](#10-the-example). The file contains a list of
tunes. Each tune stores register writes and timer operations by column.

This form encodes [YMXS version 14](SPEC.md). See [CSV](csv.md#7-the-two-forms)
for cell equivalents. Section 10 and sentences beginning `Note:` are
informative. All other clauses are normative.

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

**1.5** A *column* encodes R cells for R tune rows (3.1). Cell i
belongs to row i. Each element encodes one cell except for runs (1.9).
Elements are whole numbers. In versions 7 to 12 a `mapping` element may
also be an array of whole numbers (6.8).

**1.6** In a register column, -1 leaves the register unchanged (5.3).
In a timer column it omits the field or clears a reset or deferral
flag (6.1). Through version 12 it also marks a field outside the row's
shape (6.8).

**1.7** Number entries in array order. Tunes, sources and transformations
start at 1. Tune rows, source rows and transformation entries start at
0. An entry number is its lookup key.

**1.8** A *key* is an object member name. It is *present* if the object
includes that member and *absent* otherwise.

**1.9 Runs.** In versions 13 and 14, expand each negative element -n
into n cells of -1 in `registers` (5.1), timer columns (6.1), `mapping`
(6.7) and `syncSteps` (5.5). Each other element occupies one cell.
After expansion the column must contain R cells (8.1).

Emit each maximal run as one element. For example, encode `-1,-1,-1`
as `-3` and a single -1 as `-1`. Through version 12, values below -1
occupy one cell each (5.3, 6.8).

---

## 2. The file

**2.1** One object:

| key | value | meaning |
|---|---|---|
| `format` | the text `ymxs` | this form |
| `version` | the whole number 14, or 13, 12, 11, 10, 9, 8, 7, 6, 5, 4 or 3 for a file of a version before it (2.4) | the version of the structure |
| `tunes` | an array of tune objects (section 3); an empty array is an error of the structure (2.3) | the tunes of the multi; tune n is the element at index n minus 1 |

**2.2** Read listed keys and skip unknown ones. Emit only the listed
keys, once each, in the order of the corresponding section.

**2.3** An empty `tunes` array is an empty multi, a structure error (8.3).

**2.4** A writer writes version 14. A reader reads version 14 and the
eleven versions before it. Other versions are errors of the form (8.1).
Apply every matching row below. Rejected fields are errors of the form.

| Version | Reading rule |
|---|---|
| Through 13 | Reject `claim` and `restore`. All timers are implicit (SPEC.md 1.10). |
| Through 12 | Decode older timer operations as starts, changes and stops (6.8). |
| Through 12 | Reject targets 28 to 30 (6.6). |
| 12 | Convert per-row `syncSteps` lengths to length changes (5.5). |
| Through 11 | Reject `syncSteps` (3.1). |
| 11 | Read `evenSyncs` like `syncs` (5.4). For each voice and row, 1 means length 2 and 0 means length 1. Convert lengths as in 5.5. |
| All except 11 | Reject `evenSyncs`. |
| Through 9 | Reject `syncs` (3.1) and targets 25 to 27 (6.6). |
| Through 8 | Reject source 0 (6.6). |
| Through 7 | Skip `first` and `last`. Use rows 0 to R - 1 of each source. Reject `shape` 4 (6.8). |
| Through 6 | Skip `mapping` and `transformations`. Use identity for every part. Reject `shape` 3 (6.8). |
| 5 | Read as version 6. Version 5 originally used R - 1 modulo the new source length for a deferred start with `placeReset` clear (SPEC.md 3.5.3). |
| 3 and 4 | Skip `deferred`. Clear it for every start. |
| 3 | Require one value per source row and targets 0 to 13. Reject wider rows and higher targets. |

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

**3.2** Require `title`, `composer`, `writer`, `rate`, `rows` and
`sources`. From version 7 also require `transformations`.

| Field | If omitted | Emit |
|---|---|---|
| `repeat` | `null` | Always |
| `registers` | `{}` | Always |
| `syncs` | `{}` | When any row syncs a voice |
| `syncSteps` | `{}` | When any row sets a length |
| `timerT` | Leave timer unchanged | For operations, claims or restores |

Reject `null` for any object above and for `evenSyncs` (8.1). Always
emit `transformations`.

**3.3** Allow empty `title`, `composer` and `writer` strings.

**3.4** Emit sources and transformations in number order. Number n is at
index n - 1. For versions through 12, build the lists as in 6.9.

**3.5** Versions 13 and 14 retain all sources and transformations,
including unused entries (SPEC.md 1.9).

**3.6** Row i combines cell i of every tune column (1.5).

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

**4.2** Require `name` and `values`. Default `repeat` to `null`. Use one
shape throughout `values`. Each row is a whole number, a pair of whole
numbers or a triple of whole numbers (8.1).

Empty `values` is an empty source, a structure error (SPEC.md 1.11,
8.3). Through version 12, read it as width 1. For wider targets, stop at
step 8 of 7.1 with `a source of 1 values a row on setRn, which reads U`
(8.1).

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

**5.2** Emit only registers set by at least one row. An omitted column
reads as -1 throughout.

**5.3** At row i, `rn` = -1 leaves Rn unchanged. Other whole numbers set
it. Values above the register range, or below -1 through version 12, are
structure errors (8.3). For later versions expand runs first (1.9).

**5.4 The syncs.** Both `syncs` and `syncSteps` use keys `a`, `b`, `c`
for voices A, B, C. Emit only columns used by at least one row. A
`syncs` cell of 1 syncs the voice (SPEC.md 3.9). Zero skips sync and is
the default for absent columns. Reject other values (8.1).

**5.5 The sync lengths.** For `syncSteps`, -1 preserves the previous
length and is the default for absent columns. Other whole numbers set
the length (SPEC.md 1.6, 3.9.1). Values outside 1 to 16 are structure
errors (8.3).

Version 12 stores lengths per row, default 1. Convert to changes where a
length differs from the preceding row, comparing row 0 with 1. At the
repeat row also compare with the last row. Report an invalid repeated
length at the row that sets it (8.3).

---

## 6. The effects

**6.1** In versions 13 and 14, `timerA` through `timerD` contain columns
for fields set on at least one row. Use -1 for an unset cell. For
earlier versions see 6.8.

T identifies the timer. S and M count sources and transformations. R
counts rows of the started source, 1 for copy from frame (SPEC.md 3.8).
For a cut change, check R for every start on T.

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

**6.2** At row i use the first matching case. Include every supplied
field. A cell of -1 means absent, or clear for resets and `deferred`.

| Condition | Operation |
|---|---|
| `stop` = 1 | Stop |
| `source` supplied | Start |
| Another field before `stop` in 6.1 supplied | Change |
| Otherwise | None |

Independently, `claim` and `restore` each apply when set to 1.

**6.3** Check columns in 6.1 order as read (6.4, 6.6, 6.7), then check
combinations in 6.4 order. Omitted columns read as -1 throughout. Emit
only used timers and fields in the same order, including set flags,
claims and restores. A timer with only stops needs only `stop`.

**6.4** Report these form errors (8.1).

1. On reading a flag (`timerReset`, `placeReset`, `deferred`, `stop`,
   `claim`, `restore`), reject values other than 1 and -1.
2. Reject a stop with another operation field.
3. Reject `target` or `deferred` without `source`.
4. Require `first` and `last` together.

**6.5** A start with `target` = -1 reuses the kept target (SPEC.md 1.7).

**6.6** Apply these limits to supplied values.

| Field | Valid values | Failure |
|---|---|---|
| `target` | 0 to 13 in version 3, 0 to 24 in 4 to 9, 0 to 27 in 10 to 12, 0 to 30 thereafter | Form (8.1) |
| `source` through version 8 | 1 to S | Form |
| `source` in versions 9 to 12 | 0 to S | Form |
| `source` in versions 13 and 14 | 0 to S after expanding runs below -1 (1.9) | Structure (SPEC.md 1.11, 8.3) |
| `prescaler` | One of the seven divisors (6.1) | Form |
| `count` | 0 to 255 | Structure |
| Rate | At most 125,000 ticks per second (SPEC.md 3.3) | Structure |
| Cut | 0 ≤ `first` ≤ `last` < R (SPEC.md 3.7.1) | Structure |

**6.7 Mappings.** In versions 13 and 14, `mapping` contains columns `r0`
to `r13`, one cell per tune row. Emit only used registers in register
order. Omit `mapping` if unused.

Read -1 for an omitted column or unchanged part, 0 for identity and n
for transformation n. Expand runs below -1 (1.9). A value other than a
whole number is a form error (8.1). A number above M is a structure
error (SPEC.md 1.11, 8.3).

**6.8 A timer object of version 12 or before.** Use `shape` instead of
`stop`. Omit `claim` and `restore`. Each row has a shape. Write -1 for
unselected cells.

| `shape` | operation | the columns it selects, in read order | the columns that are -1 |
|---|---|---|---|
| -1 | none: the row leaves the effect of Timer T as it was | none | the other ten |
| 0 | a start that sets every field | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping`, `first`, `last` | none |
| 1 | a retune: a change of the prescaler and the count | `prescaler`, `count`, `timerReset`, `placeReset` | `source`, `target`, `deferred`, `mapping`, `first`, `last` |
| 2 | a stop | none | the other ten |
| 3 | a remap: a change of the mapping, both resets clear | `mapping` | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `first`, `last` |
| 4 | a recut: a change of the cut, both resets clear | `first`, `last` | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping` |

Read `shape` first, then only selected columns in table order (6.6,
6.7). Require each selected column (8.1). For resets and `deferred`, 1
means true and every other whole number means false.

Note: version 12 retuning started an idle timer without a source. The
corresponding change now leaves it idle (SPEC.md 4.3).

For a start or remap, `mapping` is 0 for all identity parts or an array
of parts in target register order (SPEC.md 3.1.1). Require whole numbers
0 to M with at least one nonzero entry. Reject other forms, including
empty arrays (8.1).

- A start sets the target and one part per target register. Use identity
  throughout for 0 or versions through 6.
- A remap sets part i for register i of every target started on the
  timer. Ignore remaps on timers without starts.
- Retunes and recuts leave parts unchanged.

**6.9 The lists of version 12 or before.** Scan rows in order, then
timers A to D. Reject unused sources and transformations (8.1).

- Append sources on first start, excluding copy from frame. Merge equal
  names, identical ordered rows and equal repeat settings (both absent
  or both present and equal).
- Append transformations on first selection by a start or remap, reading
  parts from 0. Merge equal names and entries.

Note: version 12 output already follows this order.

---

## 7. Reading

**7.1** Stop at the first form error (8.1). Report all structure errors
together (8.3). Return the multi on success.

1. Parse the first JSON value (1.3).
2. Require `format` equal to the string `ymxs`.
3. Read `version` as a whole number from 3 to 14 (2.4).
4. Read the `tunes` array. For tune n at index n - 1, perform steps 5
   to 11 in order.
5. Read `rows` as a whole number R. Below 1 the table is empty (SPEC.md
   1.11). Report R as supplied (8.1).
6. For each object in the `sources` array, read the `values` array,
   `name` string, each row in order, then `repeat` (whole number, `null`
   or absent). Apply the row checks below. From version 7, read the
   `transformations` array next. For each transformation read the
   `entries` array, `name` string, then each entry as a whole number.
7. Read optional register and sync objects in the order below. Require
   R cells per supplied column (1.9). Read cells in index order from
   0 to R - 1. Each must be a whole number.
8. Read present timer objects from `timerA` to `timerD`. Apply the timer
   checks below.
9. Read `title`, `composer` and `writer` as strings, then `rate` as a
   whole number and `repeat` as a whole number, `null` or absent.
10. In versions 7 to 12 require a mapping of 0 or one part per target
    value for each start and for each remap against every start on its
    timer (6.8). Through version 12 check that all sources and
    transformations are used (6.9).
11. Build one row per index with its registers, timer operations, claims
    and restores.
12. After all tunes, check the multi against SPEC.md 2 and 3 (8.3).

**Step 6.** For each row reject the first applicable case (8.1).

1. Array in version 3.
2. Array length other than 2 or 3.
3. Array element other than a whole number.
4. Row other than a whole number or array.

After all rows, compare widths. For the shape error, N is row 0's width
and K the first different width.

**Step 7.** Check versions before reading each object.

| Object | Versions | Column order and values |
|---|---|---|
| `registers` | All | `r0` to `r13`, -1 for unchanged (5.3) |
| `syncs` | From 10 | `a` to `c`, 0 or 1 (5.4) |
| `syncSteps` | From 12 | `a` to `c`, absolute lengths in 12, changes thereafter (5.5) |
| `evenSyncs` | 11 only | As `syncs`, 1 for length 2 and 0 for length 1. Convert as in 5.5. |

**Step 8.** Through version 13 reject `claim`, then `restore`. Read rows
from 0 to R - 1. As each column is read, verify its presence if
required, its array length of R cells (1.9), then the cell type before
its value. Require whole numbers except for mappings.

- In versions 13 and 14, follow 6.1 order, reading mapping columns in
  register order. Apply 6.4 to 6.7.
- Through version 12, require `shape` from -1 to 2, also allowing 3 from
  version 7 and 4 from version 8. Require selected fields in 6.8 order.
  Read `deferred` from version 5, `mapping` from 7 and `first` and
  `last` from 8. Apply 6.6 limits.
- For each legacy mapping accept 0 or an array of whole numbers. For an
  array, require a nonzero element, then check each in order against
  0 to M.
  After a legacy start with source 1 to S, check source width against
  its target (SPEC.md 3.1.1, 3.2.1).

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
| `transformations` or `entries` absent or not an array, in a file of version 7 to 14 | `KEY is X, and this form requires an array` |
| `rows` or `rate` absent or not a whole number | `KEY is X, and this form requires a whole number` |
| `title`, `composer`, `writer` or a source's `name` absent or not a text | `KEY is X, and this form requires a text` |
| a transformation's `name` absent or not a text, in a file of version 7 to 14 | `KEY is X, and this form requires a text` |
| `repeat` present, not `null` and not a whole number | `repeat is X, and this form requires a row number or null` |
| an element of `values`, or an element of an array in it, not a whole number | `NAME at row J is X, and this form requires a whole number`, X that element |
| an element of `entries` not a whole number, in a file of version 7 to 14 | `NAME at entry K is X, and this form requires a whole number`, X that element |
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

**9.1** Accept JSON whitespace between tokens and any member order. For
duplicate keys use the last value.

**9.2** Start at *depth* 1 for the root object. Increase depth by 1
inside each array or object. At depth d, *indent* by 2d spaces.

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

**9.3** For objects at depths 1 to 4 and all `mapping` objects, write
`{`, then one `"key": value` per line at indent d. End each member
except the last with a comma. Close on a new line at indent d - 1 with
`}`. Use `{}` for empty objects.

**9.4** Write other depth 5 objects on one line with comma-space
separators, as in `{"name": "square 13", "repeat": 0, "values": [13,0]}`
(10).

**9.5** Use the line breaks, commas and indentation of 9.3 for arrays at
depths 2 to 4. Enclose elements in brackets. Write empty arrays as `[]`.

**9.6** At depths 5 and 6 use brackets and comma separators without
spaces. After every twentieth element followed by a comma, insert a line
feed and indent d after the comma. Each run (1.9) counts as one element.
Write `[]` for an empty array.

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
