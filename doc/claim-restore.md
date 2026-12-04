# One column for claims and restores: a plan for version 15

Version 14 encodes the claims and the restores of a timer as two columns
of JSON and two cells of CSV, `claim` and `restore`, each 1 at a row that
claims or restores the timer and -1 or empty at the other rows (json.md
6.1, csv.md 3.9). This document is the plan for version 15, which encodes
both in one column, `claimRestore`: the cell, JSON, CSV, the versions a
reader reads, the errors, and what changes in YMXS and in the
repositories that read and write the forms. A version of the structure
that defines it replaces this document.

## The structure

The structure stays as version 14 defines it: a row has `claims`, the
timers it claims from the host at step 3 of its frame, and `restores`,
the timers it restores to the host at step 5 (SPEC.md 1.6, 4.2, 4.7).
Version 15 changes JSON and CSV alone; the rules of a writer, the errors
of the structure and what a player does are those of version 14.

## The cell

Timer T is in the claims of a row, in its restores, in both or in
neither, and the cell of `claimRestore` at the row is one value for each:

| cell | the row |
|---|---|
| -1 | leaves Timer T with the host or the tune, as the row before left it |
| 1 | claims Timer T at step 3 |
| 2 | restores Timer T at step 5 |
| 3 | claims Timer T at step 3 and restores it at step 5: the tune has the timer for that frame alone |

Bit 0 of a cell other than -1 is a claim and bit 1 a restore, so the cell
is 1 for a claim plus 2 for a restore. SPEC.md 4.2 orders the steps of a
frame, so 3 is a claim, the writes of step 4, then a restore. A run of n
cells of -1 is the one element -n, as in every column of a timer object
(json.md 1.9): `[-4,1,-5,2,-7,3]` is 19 cells, a claim at row 4, a
restore at row 10, and a claim and a restore at row 18.

Note: in one frame a claim of Timer T comes before a restore of it. A
restore followed by a claim needs two rows: a claim of a timer the tune
has after the row before is an error of the structure (SPEC.md 1.11).

## JSON

In 6.1 `claimRestore` replaces `claim` and `restore`, after `stop`:

| key | value at a row that sets it | meaning |
|---|---|---|
| `claimRestore` | 1, 2 or 3 | bit 0 a claim of Timer T at the row, bit 1 a restore of it (SPEC.md 1.6, 4.7); -1 is neither |

In 6.2 row i claims Timer T where `claimRestore` is 1 or 3, and restores
it where `claimRestore` is 2 or 3. An emitter emits `claimRestore` where
some row claims or restores the timer (6.3). A value of `claimRestore`
other than 1, 2, 3 and -1 is an error of the form, verified as read
(6.4). Step 8 of 7.1 reads `claimRestore` after `stop`.

The conformance tune `claims.json` claims Timer C at rows 1 and 5 and
restores it at row 3, and claims and restores Timer D at row 2. At
version 14:

```
"timerC": { ..., "claim": [-1,1,-3,1], "restore": [-3,1,-2] },
"timerD": { ..., "claim": [-2,1,-3], "restore": [-2,1,-3] }
```

At version 15:

```
"timerC": { ..., "claimRestore": [-1,1,-1,2,-1,1] },
"timerD": { ..., "claimRestore": [-2,3,-3] }
```

## CSV

In 3.9 a `claimRestore` column replaces `claim` and `restore`, after
`stop`: a cell `1`, `2` or `3`, as in JSON, and an empty cell for
neither. 3.10 verifies the cell as read, compared as written.

## The versions

A writer writes 15, and a reader reads 15 and the twelve versions before
it. In a file of version 15 a `claim` or a `restore` key of a timer
object, or column of a timer block, is an error of the form. In a file of
version 14 a `claimRestore` key or column is an error of the form, and
`claim` and `restore` read as version 14 defines them. In a file of
version 13 or before each of the three is an error of the form.

The change needs a version: a reader of version 14 skips an unknown key
or column (json.md 2.2, csv.md 2.4), so it would read a file of version
14 with `claimRestore` as a tune whose every timer is implicit (SPEC.md
1.10), and report the file as read. A reader of version 15 keeps reading
the two columns of version 14: RhYMe writes them from 2026-12-04.

## Errors

The lines of json.md 8.1:

| condition | line |
|---|---|
| a `claimRestore` key of `timerT`, in a file of version 13 or before | `timerT claimRestore, and version N has no claims` |
| a `claimRestore` key of `timerT`, in a file of version 14 | `timerT claimRestore, and version 14 has claim and restore` |
| a `claim` key of `timerT`, in a file of version 15 | `timerT claim, and version 15 has claimRestore` |
| a `restore` key of `timerT`, in a file of version 15 | `timerT restore, and version 15 has claimRestore` |
| a value of `claimRestore` other than 1, 2, 3 and -1 | `timerT claimRestore at row I is N, and claimRestore is 1, 2, 3 or -1` |

csv.md 5.1 has the same lines for a column of a timer block, the last
with CELL in place of N and `1, 2, 3 or empty` in place of `1, 2, 3 or
-1`. The line for a value of `timerReset`, `placeReset`, `deferred`,
`stop`, `claim` or `restore` other than 1 and -1 lists `claim` and
`restore` in a file of version 14 alone.

## What changes

In YMXS:

- SPEC.md: the head and 8.1, versions 3 to 15.
- json.md and csv.md: the clauses above, and each `version 13 or 14`
  becomes `version 13 to 15`.
- The conformance kit: `claims.json` at version 15, and its row of
  SOURCES.md and of ConformanceTest, which describe it as a file of
  version 14.
- Java: `Json` and `Csv` read and emit `claimRestore`, with TextTest and
  CsvTest.
- Go: `go/text` and `go/csv` the same, with their tests.

Elsewhere:

- YMXR reads the forms through the YMXS libraries: the YMXS version in
  `pom.xml` and `go/go.mod` moves to the release of version 15.
  ClaimsTest and `go/schema/claims_test.go` write their tune at version
  14, which a reader of version 15 reads.
- RhYMe writes `claim` and `restore` at version 14 (YmxsJson.cs); at
  version 15 it writes `claimRestore`, 1 for a claim plus 2 for a
  restore.

## Questions

Settled:

- 1, 2 and 3, the bits of a claim and a restore, over 1 for a claim, 0
  for a restore and 2 for both. A reader tests bit 0 at step 3 and bit 1
  at step 5, and 0 is an error of the form, distinct from -1.
- CSV changes in the same version as JSON, so the two forms keep one
  vocabulary.

Open:

- The key: `claimRestore`, in the camel case of `timerReset` and
  `placeReset`.
