# JSON

YMXS JSON stores register writes and timer operations by column.
Use the [read and write versions](SPEC.md#the-ymxs-format).
Compare [example.json](tunes/example.json) with the
[annotated example](#10-the-example) and [CSV](csv.md#7-the-two-forms).

All clauses are normative except section 10 and `Note:` sentences.

Note: in Steen's [*Hydrophobic Sealant*](tunes/hydrophobic.ymxs)
(version 13), the tune has `"repeat": null` but source 1 has
`"repeat": 0`. The song plays once. The source repeats its two
volume levels, 15 and 0, while active.

---

## 1. Terms

**1.1** Use the *structure* and terms of SPEC.md 1.

**1.2** A *reader* decodes a file, an *emitter* encodes it and a
*player* reads only the structure. Distinguish the *writer* role
from the `writer` text field (3.1).

**1.3** Read UTF-8. Other bytes are an error (8.1). Skip one initial
byte order mark (U+FEFF).
Read only the first JSON value (RFC 8259), an object (2).
Note: for multiple values see tools.md 8.

**1.4** *Text* is a JSON string. A *whole number* is a JSON number
of digits with optional leading `-`, from -2,147,483,648 to
2,147,483,647. Only `repeat` accepts `null` (3.1, 4.1).

**1.5** Each *column* encodes R cells for R tune rows (3.1).
Elements are whole numbers except that `mapping` also accepts arrays
of whole numbers in versions 7 to 12 (6.8).

**1.6** After expansion, -1 skips a register write (5.3), omits
a timer field or marks a timer flag as clear (6.2, 6.4). From
version 13 it also preserves sync length (5.5). In `syncs` use 0
to skip (5.4). Through version 12 use -1 outside the selected
timer shape (6.8).

**1.7** Number tunes, sources and transformations from 1 in array
order. Number tune rows, source rows and transformation entries
(lookup keys) from 0.

**1.8** A *key* is an object member name, *present* if included
and *absent* otherwise.

**1.9 Runs.** In versions 13 to 15 expand each negative element -n
to n cells of -1 in `registers` (5.1), timer columns (6.1), `mapping`
(6.7) and `syncSteps` (5.5). Never expand `syncs`, source rows or
transformation entries. Other elements occupy one cell each,
including numbers below -1 through version 12 (5.3, 6.8).

Expand each column independently to exactly R cells (8.1) before
matching rows. Emit maximal runs, e.g. `-3` for `-1,-1,-1` and `-1`
for a single -1.

Note: in *Hydrophobic Sealant*, `registers.r8` begins `15,-5,12`.
The frame writes 15 on row 0 and 12 on row 6. On rows 1 to 5,
Timer A controls the volume. See [the same rows in CSV](csv.md#8-the-example).

---

## 2. The file

**2.1** Read one object.

| Key | Value |
|---|---|
| `format` | Text `ymxs` |
| `version` | Structure version, whole number 3 to 15 (2.4) |
| `tunes` | Array of tune objects (3), tune n at index n - 1 |

**2.2** Skip unknown keys. Emit listed keys once in section order.

**2.3** Empty `tunes` is a structure error (empty multi, 8.3).

**2.4** Check the [version range](SPEC.md#the-ymxs-format) and apply
every matching rule. Unsupported versions and rejected fields are
form errors (8.1).

| Version | Reading rule |
|---|---|
| 15 | Reject `claim` and `restore` (6.1). |
| 14 | Read `claim` and `restore` (6.1). Reject `claimRestore`. |
| Through 13 | Reject `claim`, `restore` and `claimRestore`. All tune timers are implicit (SPEC.md 1.10). |
| Through 12 | Decode older timer operations as starts, changes and stops (6.8). |
| Through 12 | Reject targets 28 to 30 (6.6). |
| 12 | Convert per-row `syncSteps` lengths to length changes (5.5). |
| Through 11 | Reject `syncSteps` (3.1). |
| 11 | Read `evenSyncs` like `syncs` (5.4). For each voice and row, 1 means length 2 and 0 means length 1. Convert lengths as in 5.5. |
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

**3.1** Each tune is an object with R rows.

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
| `registers` | Object (5) | Column per register |
| `syncs` | Object (5.4) | Syncs per voice (SPEC.md 3.9) |
| `syncSteps` | Object (5.5) | Lengths per voice (SPEC.md 1.6, 3.9.1) |
| `timerA`, `timerB`, `timerC`, `timerD` | Object each (6) | Column per timer field |

**3.2** Require `title`, `composer`, `writer`, `rate`, `rows` and
`sources`. From version 7 also require `transformations`.

| Field | If omitted | Emit |
|---|---|---|
| `author` | Empty text | When not empty |
| `comments` | Empty text | When not empty |
| `repeat` | `null` | Always |
| `registers` | `{}` | Always |
| `syncs` | `{}` | When any row syncs a voice |
| `syncSteps` | `{}` | When any row sets a length |
| `timerT` | Leave timer unchanged | For operations, claims or restores |

Reject `null` for any object above and for `evenSyncs` (8.1). Always
emit `transformations`.

**3.3** Allow empty `title`, `author`, `composer`, `writer` and
`comments` strings.

**3.4** Emit sources and transformations in number order, n at
index n - 1. Through version 12 rebuild both lists (6.9).

**3.5** Versions 13 to 15 retain unused and duplicate entries
(SPEC.md 1.9).

**3.6** Row i combines cell i of every expanded tune column (1.5).

**3.7 A transformation.** Require both fields.

| Key | Value | Meaning |
|---|---|---|
| `name` | Text | Display and reports only |
| `entries` | Array of E whole numbers | Element k is the value for key k (SPEC.md 3.6.1) |

Reject elements other than whole numbers as form errors (8.1).
E outside 1 to 256 or a value outside 0 to 255 is a structure error
(SPEC.md 1.11, 8.3).

**3.8** Part n selects transformation n (6.7, SPEC.md 3.6.3).

---

## 4. A source

**4.1** Source object with V rows.

| Key | Value | Meaning |
|---|---|---|
| `name` | Text | Name for reports, ignored during playback |
| `repeat` | Whole number from 0 to V - 1 or `null` | Repeat row or play once |
| `values` | Array of V rows, V ≥ 1 | Row j at index j, in target register order (SPEC.md 3.1.1) |

**4.2** Require `name` and `values`. Default `repeat` to `null`.
Use one width throughout. Encode one value as a whole number,
two or three as an array of whole numbers (8.1).

Empty `values` is a structure error at each start (SPEC.md 1.11,
8.3). Through version 12 assume width 1 for an empty source.
For wider targets stop at 7.1 step 8 with
`a source of 1 values a row on setRn, which reads U` (8.1).

**4.3** At every start and mapping change check all source rows
on that timer (SPEC.md 3.6.5). Identity values and selected entries
must fit the register (5.1). Keys must index entries. Violations
are structure errors (8.3).

---

## 5. The registers

**5.1** Object `registers` maps `rn` to a column for Rn (SPEC.md 2).

| Key | Register field | Range |
|---|---|---|
| `r0`, `r2`, `r4` | Tone A, B, C low byte | 0 to 255 |
| `r1`, `r3`, `r5` | Tone A, B, C high four bits | 0 to 15 |
| `r6` | Noise period | 0 to 31 |
| `r7` | Mixer, six bits | 0 to 63 |
| `r8`, `r9`, `r10` | Volume A, B, C | 0 to 31 |
| `r11`, `r12` | Envelope period, low then high byte | 0 to 255 |
| `r13` | Envelope shape | 0 to 15 |

**5.2** Emit only used columns. Omitted register columns default
to -1 throughout.

**5.3** After expansion (1.9) `rn` = -1 leaves Rn unchanged. Other
whole numbers set Rn. Values above its range or below -1 through
version 12 are structure errors (8.3).

**5.4 Syncs.** Use keys `a`, `b`, `c` for voices A, B, C in `syncs`
and `syncSteps`. Emit each column only if used. In `syncs` require
1 for sync (SPEC.md 3.9) or 0 to skip (default, 8.1).

**5.5 Sync lengths.** In versions 13 to 15, `syncSteps` = -1
(default) preserves length. Other whole numbers set it (SPEC.md
1.6, 3.9.1). Lengths outside 1 to 16 are structure errors (8.3).

Version 12 stores absolute lengths per row, default 1. Set a length
if it differs from the preceding length (initially 1) or, on the
repeat row, from the last row. Report invalid repeated lengths at
the row that sets them (8.3).

---

## 6. The effects

**6.1** In versions 13 to 15 use `timerA` through `timerD` for timer
columns (earlier versions, 6.8). T identifies the timer. S and M
count sources and transformations. V counts source rows, 1 for
copy from frame (SPEC.md 3.8). Check cut changes against every
start on T.

| Key | Supplied value | Meaning |
|---|---|---|
| `source` | 0 to S | Source number (1.7), 0 for copy from frame (SPEC.md 3.8) |
| `target` | 0 to 30 | 0 to 13 select `setRn`, 14 to 24 select two or three registers, 25 to 30 select sync targets (SPEC.md 3.1.2) |
| `prescaler` | 4, 10, 16, 50, 64, 100 or 200 | Timer divisor |
| `count` | 0 to 255 | Timer data register |
| `timerReset` | 1 | Reset timer |
| `placeReset` | 1 | Reset place |
| `deferred` | 1 | Defer start (SPEC.md 3.5) |
| `mapping` | Object of columns `r0` to `r13` (6.7) | Mapping part per register |
| `first` | 0 to V - 1 | First row of cut (SPEC.md 3.7.1) |
| `last` | `first` to V - 1 | Last row of cut |
| `stop` | 1 | Stop timer |
| `claimRestore` | 1, 2 or 3 | 1 claims timer T, 2 restores it, 3 claims and restores it (SPEC.md 1.6, 4.7) |

Version 14 has two columns in place of `claimRestore`. `claim` is 1 at
a row that claims timer T, and `restore`, after it, 1 at a row that
restores it.

**6.2** After expansion a cell other than -1 supplies a field.
Missing columns default to -1. Test `mapping` per part. Zero supplies
a value, including source 0 and identity part 0. Use the first match.

| Condition | Operation |
|---|---|
| `stop` = 1 | Stop |
| `source` supplied | Start |
| Any field from `target` through `last` supplied | Change |
| Otherwise | None |

Apply `claimRestore` independently of the operation. Bit 0 is a claim
and bit 1 a restore, and -1 is neither. At 3 the tune has timer T for
that frame alone, from the claim before the timer operations to the
restore after the register writes (SPEC.md 4.2).

**6.3** Read and emit in 6.1 order. Emit only timers and columns
used, including claims and restores. Preserve repeated values and
omissions even when playback reuses kept values.

**6.4** Check columns as read (6.6, 6.7), then combinations in the
order below. Violations are form errors (8.1).

1. On reading `timerReset`, `placeReset`, `deferred` or `stop` require
   1 (set) or -1 (clear). In version 14 also `claim` and `restore`.
2. On reading `claimRestore` require 1, 2, 3 or -1.
3. Reject a stop with any other operation field.
4. Reject `target` or `deferred` without `source`.
5. Require `first` and `last` together.

**6.5** A start with `target` = -1 reuses the kept target (SPEC.md 1.7).

**6.6** Apply these limits to supplied values.

| Field | Valid values | Failure |
|---|---|---|
| `target` | 0 to 13 in version 3, 0 to 24 in 4 to 9, 0 to 27 in 10 to 12, 0 to 30 thereafter | Form (8.1) |
| `source` through version 8 | 1 to S | Form |
| `source` in versions 9 to 12 | 0 to S | Form |
| `source` in versions 13 to 15 | 0 to S after expanding runs below -1 (1.9) | Structure (SPEC.md 1.11, 8.3) |
| `prescaler` | One of the seven divisors (6.1) | Form |
| `count` | 0 to 255 | Structure |
| Rate | At most 125,000 ticks per second (SPEC.md 3.3) | Structure |
| Cut | 0 ≤ `first` ≤ `last` < V (SPEC.md 3.7.1) | Structure |

**6.7 Mappings.** In versions 13 to 15 emit only used `mapping`
columns in `r0` to `r13` order. Omit an empty `mapping`. After expansion
(1.9), -1 preserves the part, 0 selects identity and n selects
transformation n. Require whole numbers (1.4, 8.1). Values above
M are structure errors (SPEC.md 1.11, 8.3).

**6.8 Through version 12.** Replace `stop` with `shape`. Omit
`claimRestore`. Use -1 for unselected cells.

| `shape` | Operation | Read in this order |
|---|---|---|
| -1 | Leave effect unchanged | none |
| 0 | Start | `source`, `target`, `prescaler`, `count`, `timerReset`, `placeReset`, `deferred`, `mapping`, `first`, `last` |
| 1 | Retune | `prescaler`, `count`, `timerReset`, `placeReset` |
| 2 | Stop | none |
| 3 | Remap with both resets clear | `mapping` |
| 4 | Recut with both resets clear | `first`, `last` |

Read `shape` first. Require and read only selected columns in table
order (2.4, 6.6, 8.1). For resets and `deferred` read 1 as true,
other whole numbers as false.

Note: version 12 retuning started an idle timer without a source.
Under the [playback rules](SPEC.md#4-what-a-frame-does), `Change`
does not start an idle timer (SPEC.md 4.3).

In versions 7 to 12 require `mapping` on starts and remaps. Use 0
for all identity parts or an array of whole numbers 0 to M in
target order with at least one nonzero entry (7.1, 8.1).

- Start sets the target and one part per target register. Through
  version 6 use identity.
- Remap sets part i for register i of every target started on the
  timer (SPEC.md 3.1.1). Ignore remaps on timers without starts.
- Retune and recut preserve parts.

**6.9 Lists through version 12.** Scan by row then timer A to D.
Number distinct entries from 1 in first-use order.

| List | First use | Merge when equal |
|---|---|---|
| Sources | Start | Name, ordered rows and repeat setting, including absence |
| Transformations | Start or remap, parts from 0 | Name and ordered entries |

Reject unused entries unless equal to a used entry (8.1). Renumber
references, preserving 0 for copy and identity.

Note: version 12 output already follows this order.

---

## 7. Reading

**7.1** Stop at the first form error (8.1). Report structure errors
together (8.3). Return the multi on success.

1. Parse the first JSON value (1.3).
2. Require `format` text `ymxs`.
3. Read `version` as a whole number from 3 to 15 (2.4).
4. Read `tunes`. Apply steps 5 to 11 to each object in array order.
5. Read `rows` as a whole number R. Above 1,048,576 is an error (8.1).
   Below 1 the table is empty (SPEC.md 1.11). Report R as supplied
   (8.1).
6. Read `sources`. Per source read the `values` array, `name` text,
   rows in order (below), then `repeat`. From version 7 read
   `transformations` next. Per transformation read the `entries`
   array, `name` text, then each whole number in order.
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

**Step 6.** Reject the first applicable case per source row (8.1).

1. Array in version 3.
2. Array length outside 2 to 3.
3. Array element other than a whole number.
4. Row other than a whole number or array.

Then compare widths. N is row 0's width, K the first different width.

**Step 7.** Check versions before reading each object.

| Object | Versions | Column order and values |
|---|---|---|
| `registers` | All | `r0` to `r13`, -1 for unchanged (5.3) |
| `syncs` | From 10 | `a` to `c`, 0 or 1 (5.4) |
| `syncSteps` | From 12 | `a` to `c`, absolute lengths in 12, changes thereafter (5.5) |
| `evenSyncs` | 11 only | As `syncs`, 1 for length 2 and 0 for length 1. Convert as in 5.5. |

**Step 8.** Except in version 14 reject `claim`, then `restore`.
Through version 14 then reject `claimRestore`. Read rows 0 to R - 1.
For each column check required presence, array length R after
expansion (1.9), then cell type before value. Require whole numbers
except for legacy mapping arrays.

- Versions 13 to 15 use 6.1 order and register order within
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

**8.1** Stop at the first form error (7.1) and report one line. For
the last two conditions report all unstarted sources in `sources` order,
then all unused transformations in `transformations` order, one line each.

- KEY is the member name. COL is the column name. T is a timer letter.
  V is a voice key (`a`, `b` or `c`) in `syncs`, `syncSteps` or `evenSyncs`.
- N, L and S are numbers. R is the row count as read, even if zero or
  negative. I is a tune row, J a source row. K is an entry key or the
  second width in a source width mismatch.
- M counts transformations. P counts mapping parts. `rN` is a mapping
  key, N from 0 to 13. `setRn` is the target name (SPEC.md 3.1.2).
- W is source width, 1 for an empty source (4.2). U is target width.
- NAME is the source or transformation name escaped per SPEC.md 1.12.

For X use JSON without whitespace between tokens. Preserve number
spellings and encode strings per 9.7. Apply these exceptions.

| Case | X |
|---|---|
| Absent key | `null` |
| Array in place of `registers`, `syncs`, `syncSteps`, `evenSyncs`, `timerT` or `mapping` | `an array` |
| `a tree of X` | Text without its surrounding quotes |

**Form errors**

A dot separates an object from its key. Test types on present keys
unless the condition includes missing keys. Apply 1.4 to whole numbers.

| condition | the line |
|---|---|
| Input that is not UTF-8. Line L, from 1, has the first such byte, HH in hexadecimal | `this is not UTF-8: line L has the byte HH` |
| Invalid JSON | `this is not JSON: ` followed by the parser's report |
| Missing or non-text `format` | `format is X, and this form requires a text` |
| `format` text other than `ymxs` | `a tree of X, and this reads ymxs` |
| `version` missing or not a whole number | `version is X, and this form requires a whole number` |
| `version` outside 3 to 15 | `version N, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14 or 15` |
| Version 3. Array row in `values` | `source NAME has a row of several values, and version 3 has one value a row` |
| Missing or non-array `tunes`, `sources` or `values` | `KEY is X, and this form requires an array` |
| Versions 7 to 15. Missing or non-array `transformations` or `entries` | `KEY is X, and this form requires an array` |
| `rows` or `rate` missing or not a whole number | `KEY is X, and this form requires a whole number` |
| `rows` above 1,048,576 | `the tune has R rows, and a tune has 1 to 1048576` |
| Missing or non-text `title`, `composer`, `writer` or source `name` | `KEY is X, and this form requires a text` |
| Non-text `author` or `comments` | `KEY is X, and this form requires a text` |
| Versions 7 to 15. Missing or non-text transformation `name` | `KEY is X, and this form requires a text` |
| `repeat` present, neither `null` nor a whole number | `repeat is X, and this form requires a row number or null` |
| Scalar or array element in `values` not a whole number | `NAME at row J is X, and this form requires a whole number`, X that element |
| Versions 7 to 15. Entry not a whole number | `NAME at entry K is X, and this form requires a whole number`, X that element |
| `values` array row of length N outside 2 to 3 | `a row of N values in source NAME, and a row is a number or two or three values` |
| Source row widths N ≠ K | `source NAME has rows of N and of K values, and a source has one shape` |
| Non-object `registers` | `registers is X, and this form requires a column a register` |
| Non-object `timerT` | `timerT is X, and this form requires a column a part of an effect` |
| Through version 13. `timerT.claim` present | `timerT claim, and version N has no claims` |
| Through version 13. `timerT.restore` present | `timerT restore, and version N has no restores` |
| Version 15. `timerT.claim` present | `timerT claim, and version 15 has claimRestore` |
| Version 15. `timerT.restore` present | `timerT restore, and version 15 has claimRestore` |
| Through version 13. `timerT.claimRestore` present | `timerT claimRestore, and version N has no claims` |
| Version 14. `timerT.claimRestore` present | `timerT claimRestore, and version 14 has claim and restore` |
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
| Versions 13 to 15. Flag outside {1, -1} (6.4) | `timerT COL at row I is N, and COL is 1 or -1` |
| Version 15. `claimRestore` outside {1, 2, 3, -1} (6.4) | `timerT claimRestore at row I is N, and claimRestore is 1, 2, 3 or -1` |
| Versions 13 to 15. `stop` = 1 with another operation field COL (first in 6.1 order) | `row I stops Timer T and sets COL, and a stop sets no field` |
| Versions 13 to 15. `source` = -1 with `target` or `deferred` (COL is first supplied) | `row I sets COL on Timer T without a source, and COL is a field of a start` |
| Versions 13 to 15. Cut bound COL supplied without OTHER | `row I sets COL on Timer T without OTHER, and a cut is the two together` |
| `source` outside 1 to S through version 8 or 0 to S in versions 9 to 12 | `row I starts source N, and the tune runs S` |
| Versions 7 to 12. Start or remap `mapping` other than 0 or an array of whole numbers | `Timer T's mapping at row I is X, and this form requires 0 or an array of whole numbers` |
| Versions 7 to 12. Empty or all-zero `mapping` array on start or remap | `Timer T's mapping at row I is X, and a mapping of the identity in every part is 0` |
| Versions 7 to 12. `mapping` element outside 0 to M | `row I maps through transformation N, and the tune has M` |
| Version 3. `target` > 13 | `target N, and version 3 reaches 0 to 13` |
| Version L from 4 to 9. `target` > 24 | `target N, and version L reaches 0 to 24` |
| Version L from 10 to 12. `target` > 27 | `target N, and version L reaches 0 to 27` |
| Otherwise `target` outside 0 to 30 | `no target N: a tune reaches 0 to 30` |
| `prescaler` outside the seven divisors | `no prescaler divides by N: a timer's are 4, 10, 16, 50, 64, 100 and 200` |
| Versions 13 to 15. Non-object `mapping` | `Timer T's mapping is X, and this form requires a column a register` |
| Versions 13 to 15. Non-array `mapping.rN` | `Timer T's mapping rN is X, and this form requires a column` |
| Versions 13 to 15. `mapping.rN` length L ≠ R | `Timer T's mapping rN is L values long, and the tune has R rows` |
| Versions 13 to 15. `mapping.rN` cell not a whole number | `Timer T's mapping rN at row I is X, and this form requires a whole number` |
| Through version 12. Start with source width W ≠ target width U | `a source of W values a row on setRn, which reads U` |
| Versions 7 to 12. Mapping width P > 0 and P ≠ U. For a remap use the first mismatching start on that timer in row order | `row I: Timer T: a mapping of P parts on setRn, which reads U` |
| Through version 12. Unstarted source | `source N, NAME, is started by no row, and a source a tune does not run is dropped where this form is read` |
| Versions 7 to 12. Unused transformation | `transformation N, NAME, is used by no row, and a transformation a tune does not map through is dropped where this form is read` |

**8.2** Treat a non-object file, tune, source or transformation as an
empty object. Report its first missing field.

| Object | Diagnostic |
|---|---|
| File | `format is null, and this form requires a text` |
| Tune | `rows is null, and this form requires a whole number` |
| Source | `values is null, and this form requires an array` |
| Transformation | `entries is null, and this form requires an array` |

Empty input fails JSON parsing. For non-object register, sync, timer
or mapping fields use the specific errors in 8.1.

**8.3** At 7.1 step 12 report all structure errors (SPEC.md 1.11) in
SPEC.md 1.12 order. Empty `tunes` means an empty multi (2.3). Prefix
each tune line with `tune N: ` and report source errors at every start.
In `transformation F, NAME: ` use the tune's list number F (3.4),
following 6.9 through version 12.

**8.4** Writer rule violations do not prevent reading. A check reports
them as warnings after reading (SPEC.md 6.5, tools.md 5).

---

## 9. Layout

**9.1** Accept JSON whitespace between tokens and any member order. For
duplicate keys use the last value.

**9.2** Root *depth* d is 1. Add 1 inside each array or object.
At depth d *indent* by 2d spaces.

| Depth | Contents | Layout |
|---|---|---|
| 1 | File | 9.3 |
| 2 | `tunes` | 9.5 |
| 3 | Tune | 9.3 |
| 4 | `sources`, `transformations` | 9.5 |
| 4 | `registers`, `syncs`, `syncSteps`, `timerA` to `timerD` | 9.3 |
| 5 | Source, transformation | 9.4 |
| 5 | `mapping` object | 9.3 |
| 5 | Columns | 9.6 |
| 6 | `values`, `entries` and `mapping` columns | 9.6 |
| 6 | Arrays inside `mapping` columns through version 12 | 9.6 |

**9.3** Write `{`, then one `"key": value` per line at indent d.
End each except the last with a comma. Write `}` on a new line at
indent d - 1. Use `{}` for empty objects.

**9.4** For sources and transformations use the key format of 9.3
and separate members with comma-space. Break lines only inside
`values` and `entries` (9.6).
For example, write `{"name": "square 13", "repeat": 0, "values": [13,0]}`.

**9.5** For arrays at depths 2 to 4 use brackets with the line
breaks, commas and indentation of 9.3. Write empty arrays as `[]`.

**9.6** At depths 5 and 6 use brackets and commas without spaces.
After each group of 20 elements followed by a comma insert a line
feed after the comma and indent d. Count each run (1.9), pair or
triple as one element. Separate numbers within pairs and triples
by commas alone. Use `[]` for empty arrays.

**9.7** Write decimal integers with a sign only for negative values.
Use `null` for play once. Double-quote text and escape as follows.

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

**9.8** End the file with one line feed (U+000A) after `}`.

**9.9** Re-emitting valid JSON produced by these rules at the same
write version must reproduce its text exactly. For older input,
emit the decoded structure at the [write version](SPEC.md#the-ymxs-format).

---

## 10. The example

**10.1** In `doc/tunes/example.json` Timer A starts a square wave
on voice A at row 0, changes the timer count at row 1 and stops
at row 3.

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

**10.2** The example uses five of fourteen register columns, nine
timer columns and one mapping column. In `r8`, `[-3,12]` skips three
frame writes, then sets R8 to 12 (1.9). Timer A writes R8 between
frames. Omit `deferred` because it is always clear (6.3).

| Row | Timer A after expansion |
|---|---|
| 0 | Start on R8 with both resets. `mapping.r8` = 0 selects identity. Cut 0 to 1 covers all of `square 13`. |
| 1 | Supply both rate fields even though only the count changes. Repeat prescaler 50, set count 61 and leave both resets clear. |
| 2 | All timer cells are -1. The effect continues. |
| 3 | `mapping.r8` is -1, so the stop is valid. Write R8 after the stop. |

Compare the frame record in SPEC.md 7.6 and `doc/tunes/example.csv`
(csv.md 8).

**10.3 A fade.** [fade.json](tunes/fade.json) lists volume tables `V15`
to `V0` (SPEC.md 3.6.5) in `transformations`, one entry list per line.
Read `mapping` by register. The last column below groups the parts
in target order for comparison.

| Row | Operation | Register mapping | Parts |
|---|---|---|---|
| 0 | Timer A starts `square 15` on `setR8` | `r8` selects `V15` | `[1]` |
| 1 to 15 | Remap Timer A while the source runs | `r8` selects `V14` down to `V0` | `[2]` through `[16]` |
| 16 | Stop Timer A | Unset | `-1` |
| 16 | Timer B starts `chord` on `setVoiceA` | Identity for tone (`r0`, `r1`), `V10` for volume (`r8`) | `[0,0,6]` |
| 23 | Stop Timer B | Unset | `-1` |

This version 15 example keeps Timer B for the chord. Before version
13 each remap had to match every start on its timer. From version
13 one timer can change R8 for both `setR8` and `setVoiceA`
(SPEC.md 3.6.6).
