# Looping part of a source

A *cut* selects the rows of a source that an effect plays, from a first
row to a last row. It belongs to the effect, so two timers can loop
different parts of one source. In [cut.json](tunes/cut.json) the cut moves
two rows a frame, and then gets shorter.

![The 16-row cut moves along the 32-row source, then narrows to 8 and 4 rows](cuts.svg)

**What if the repeat row is outside the cut?** The source then repeats at
`first`. In the figure the source repeats to row 0. The cut of tune row 1
is 2 to 17, so source row 2 follows row 17. In the same way a cut from 64
to 95 loops over those 32 rows.

## The structure

In a source of R rows, `0 <= first <= last < R`. A `Start` without a cut
plays all of them, rows 0 to R - 1. [SPEC.md](SPEC.md#37-cuts) has the
rules of playback.

### What a tick reads

The *place* is the source row to read next.

| Event | Place |
|---|---|
| Start with `placeReset` set | `first` |
| Start with `placeReset` clear | Previous place modulo R, or `first` if the result lies outside the cut |
| Tick before `last` | Next row |
| Tick at `last`, with a pending start | `last + 1`, and then the place rule of that start. The source does not repeat. |
| Tick at `last`, source plays once | Still `last`. The timer stops. |
| Tick at `last`, source repeats | Repeat row if inside the cut, otherwise `first` |

### A change of the cut

A `Change` with a new cut moves the place to `first` where `placeReset` is
set, or where the place is outside the new cut. Otherwise the place stays
the same. A pending start still has the cut it was saved with. On an idle
timer the change has no effect on playback, since the next `Start` selects
a cut again.

### Duration

The warnings estimate how long a source that plays once runs. They use the
length of the cut at the start, `last - first + 1`, also where a later
change moves the cut (SPEC.md 6.4).

### Cut errors

F and L are the first and last row of the cut, and R is the number of rows
of the source (SPEC.md 1.11).

| condition | reported as |
|---|---|
| the first row of the cut is outside 0 to R - 1 | `the source has R rows and the cut begins at row F` |
| the last row of the cut is outside 0 to R - 1 | `the source has R rows and the cut ends at row L` |
| the last row of the cut is below its first row | `a cut of rows F to L: a cut ends at or after the row it begins at` |

A `Change` is first checked without a source: an F below 0 is reported as
`a cut of rows F to L: a cut begins at row 0 or after it`, and then an L
below F as in the table. It is then checked against every source that
starts on its timer, also later in the tune. The first two errors of the
table are reported for each source, also for an F below 0, with `start of
row Z: ` before them, where Z is the row of its first start (SPEC.md
1.12).

On the repeat row a `Change` of the cut alone leaves the effect of the
pass before running, and has a warning (rule 1(d)).

### The forms

`first` and `last` are always set together. In a record a `Start` always
has both, those of the whole table where the tune has no cut. A `Change`
has them only where it sets a cut.

| Form | Encoding |
|---|---|
| JSON (json.md 6.1) | Timer columns, nonnegative endpoints or -1 for both when absent |
| CSV (csv.md 3.9) | Timer row cells, empty when absent |
| Record (SPEC.md 7.4) | `"first":F,"last":L` after `mapping` |

### Compatibility

Cuts are in files from version 8 on. An older file plays whole sources. In
versions 8 to 12 a change of the cut is a separate operation, `shape` 4.
From version 13 on it is a field of `Change` (json.md 6.8).

<a id="what-it-changes-in-ymxr"></a>
<a id="the-comparison"></a>

## YMXR cut index

This section is about the player on the ST. YMXR stores the cuts of a tune
in [an index][index] of 8 bytes a cut, a first and a last row. An effect
selects a cut by its number, and a tick compares the place with the last
row. The sources themselves stay as they are, so effects with different
cuts share them.

Two other designs were compared before the [change][change].

[index]: https://github.com/odipar/YMXR/blob/main/doc/SPEC.md#cut-index
[change]: https://github.com/odipar/YMXR/pull/363

- **A, copies.** Each cut is a copy of its rows, with a separate end
  marker and source number.
- **B, an index.** This is the design in use.
- **C, columns.** The first and last row are in the tune table itself. Bit
  7 marks a column that is set, so a row number has 7 bits, 0 to 127. In
  the sample of the comparison 5 of 34 sources are longer than 128 rows,
  and the longest has 293.

| Property | A, copies | B, an index | C, columns |
|---|---|---|---|
| columns | 34 | 38 | 42 |
| a tick of a source under a cut | marker test | a compare | a compare |
| a wave table of 256 rows under 64 cuts of 32 rows | 2,048 bytes | 768 bytes | 256 bytes |
| cuts a tune | 127 sources, cuts counted | 127 | one a start or a change |
| rows a cut reaches | every row | every row | rows 0 to 127 |
| the place of a change of the cut | the copy's numbering | the source's | the source's |
| tune file | version 10 | version 11 | version 11 |
