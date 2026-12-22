# Looping part of a source

A *cut* sets inclusive source bounds per effect. Two timers can loop
different parts of one source. In [cut.json](tunes/cut.json), the
first cuts move two rows per frame. The final cuts get shorter.

![The 16-row cut moves along the 32-row source, then narrows to 8 and 4 rows](cuts.svg)

**What if the repeat row lies outside the cut?** Repeat at `first`.
On tune row 1, source row 2 follows 17 because 0 lies outside the cut.
For a source repeating to 0 with a cut from 64 to 95, row 64 follows
row 95. The loop spans 32 rows.

## The structure

For a source of R rows, `0 <= first <= last < R`. A `Start` without
a cut uses rows 0 to R - 1. See [SPEC.md](SPEC.md#37-cuts) for the
playback rules.

### What a tick reads

The *place* is the source row to read next.

| Event | Place |
|---|---|
| Start with `placeReset` set | `first` |
| Start with `placeReset` clear | Previous place modulo R, or `first` if the result lies outside the cut |
| Tick before `last` | Next row |
| End with a deferred start | Set `last + 1` and apply the saved start's place rule before considering a repeat |
| End without a pending start, source plays once | Stop the timer and keep `last` |
| End without a pending start, source repeats | Repeat row if inside the cut, otherwise `first` |

### A change of the cut

If `placeReset` is set or the place lies outside the new cut, move to
`first`. Otherwise keep the place. A pending start retains its cut.
On an idle timer, `Change` leaves the timer idle. The next `Start`
selects the cut.

### Duration

For play-once sources, warnings use the initial cut length
`last - first + 1` despite later changes (SPEC.md 6.4).

### Cut errors

For a `Start`, check endpoints F and L against the selected source's
R rows (SPEC.md 1.11).

| condition | reported as |
|---|---|
| the first row of the cut is outside 0 to R - 1 | `the source has R rows and the cut begins at row F` |
| the last row of the cut is outside 0 to R - 1 | `the source has R rows and the cut ends at row L` |
| the last row of the cut is below its first row | `a cut of rows F to L: a cut ends at or after the row it begins at` |

For `Change`, first report F below 0 as `a cut of rows F to L: a cut
begins at row 0 or after it`, then check endpoint order, each once.
Check bounds against every source started on that timer, including later
starts. Prefix bounds errors with `start of row Z: ` for each source's
first start (SPEC.md 1.12).

A cut change alone at repeat can leave the previous effect running
across wrap (rule 1(d)).

### The forms

Supply `first` and `last` together. The record always includes both
for `Start` (default to the whole table). For `Change`, include them
only for an explicit cut.

| Form | Encoding |
|---|---|
| JSON (json.md 6.1) | Timer columns, nonnegative endpoints or -1 for both when absent |
| CSV (csv.md 3.9) | Timer row cells, empty when absent |
| Record (SPEC.md 7.4) | `"first":F,"last":L` after `mapping` |

### Compatibility

Version 8 introduced cuts. Earlier files use the whole source. In
versions 8 to 12, `shape` 4 encodes a separate cut operation. From
version 13 the cut is part of `Change` (json.md 6.8).

<a id="what-it-changes-in-ymxr"></a>
<a id="the-comparison"></a>

## YMXR cut index

The [YMXR cut index][index] uses 8 bytes per endpoint pair. Each
effect selects a cut without renumbering shared source rows. Ticks
compare place with the last row. See the [size comparison][sizes]
and [original change][change].

[index]: https://github.com/odipar/YMXR/blob/main/doc/SPEC.md#cut-index
[sizes]: https://github.com/odipar/YMX/issues/180
[change]: https://github.com/odipar/YMXR/pull/363

Copies need separate end markers and source numbers. Inline endpoints
use bit 7 to mark a set column, leaving bits 6 to 0 for each endpoint.
In the sample, 5 of 34 sources exceeded 128 rows. The longest had 293.

| Property | A, copies | B, an index | C, columns |
|---|---|---|---|
| columns | 34 | 38 | 42 |
| a tick of a source under a cut | marker test | a compare | a compare |
| a wave table of 256 rows under 64 cuts | 16,384 bytes | 768 bytes | 256 bytes |
| cuts a tune | 127 sources, cuts counted | 127 | one a start or a change |
| rows a cut reaches | every row | every row | rows 0 to 127 |
| the place of a change of the cut | the copy's numbering | the source's | the source's |
| tune file | version 10 | version 11 | version 11 |
