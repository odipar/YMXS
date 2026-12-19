# Looping part of a source

A *cut* sets inclusive source bounds per effect. Two timers can loop
different parts of one source. In [cut.json](tunes/cut.json) the cut moves
two rows per frame.

**What if the repeat row lies outside the cut?** For a source repeating to
0, a cut from 64 to 95 loops over 32 rows. After row 95 read row 64.

```mermaid
flowchart TD
    last["Write the last row of the cut"] --> pending{"Start pending?"}
    pending -->|Yes| past["Set place to last + 1"]
    past --> start["Apply the saved start<br/>and its place rule"]
    pending -->|No| loop{"Source repeats?"}
    loop -->|No| stop["Stop timer<br/>Keep place at last"]
    loop -->|Yes| inside{"Repeat row inside cut?"}
    inside -->|Yes| repeat["Continue at the repeat row"]
    inside -->|No| first["Continue at the first row of the cut"]
```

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
| End with a deferred start | `last + 1` before the new start applies its place rule |
| End of a source that plays once without a pending start | `last` |

### A change of the cut

Changing only the cut on a running timer preserves the place if it falls
inside the new cut. If it falls outside, the next tick reads `first`. A
pending start retains its original cut. On an idle timer, a `Change`
leaves the timer idle. The next `Start` selects the cut.

### Duration

For a source that plays once, the warning check uses the length at
the start, `last - first + 1` rows. Later changes leave that estimate
unchanged (SPEC.md 6.4).

### Cut errors

Three errors of the structure (SPEC.md 1.11) read the cut of a `Start`
against the source that `Start` connects. F is the first row of the cut,
L its last row, R the rows of the source:

| condition | reported as |
|---|---|
| the first row of the cut is outside 0 to R - 1 | `the source has R rows and the cut begins at row F` |
| the last row of the cut is outside 0 to R - 1 | `the source has R rows and the cut ends at row L` |
| the last row of the cut is below its first row | `a cut of rows F to L: a cut ends at or after the row it begins at` |

For a `Change`, check the order of the endpoints once. Check the
bounds against every source started on that timer, even on a later
row. Prefix each bounds error with `start of row Z: ` for the first
start of that source. See SPEC.md 1.12 for report order.

Changing only the cut at the repeat row can leave the previous
effect running across the wrap. Rule 1(d) covers this warning.

### The forms

| form | what it gains |
|---|---|
| JSON (json.md 6.1) | `first` and `last` columns in a timer object, 0 upward where the row sets a cut and -1 elsewhere |
| CSV (csv.md 3.9) | `first` and `last` cells in a timer's row lines |
| the record (SPEC.md 7.4) | `"first":F,"last":L` in the object of a start, after `mapping` |
| the record (SPEC.md 7.4) | `"first":F,"last":L` in the object of a change with a cut, after `mapping` |

A start or a change with a cut sets the two columns; another row leaves
both at -1.

### Compatibility

Version 8 introduced cuts. Earlier files use the whole source. In
versions 8 to 12, `shape` 4 encodes a separate cut operation. From
version 13 the cut is part of `Change` (json.md 6.8).

## What it changes in YMXR

[YMX #180](https://github.com/odipar/YMX/issues/180) led to the cut
index in [YMXR #363](https://github.com/odipar/YMXR/pull/363). The
table below compares the original proposals. For the current layout,
see the [YMXR specification](https://github.com/odipar/YMXR/blob/main/doc/SPEC.md).

- **A. Copy each cut.** Each copy has a separate end marker. Moving
  the cut changes the numbering of the place and uses another source.
- **B. Index the cuts.** Each entry stores both endpoints in 8 bytes.
  The effect selects an entry. The tick compares the place with the
  last row. This preserves source row numbers and permits different
  cuts of a shared source.
- **C. Store both endpoints in the row.** Bit 7 marks a set column,
  leaving bits 6 to 0 for each endpoint. In the original sample, 5 of
  34 sources exceeded 128 rows. The longest had 293.

### The comparison

| Property | A, copies | B, an index | C, columns |
|---|---|---|---|
| columns | 34 | 38 | 42 |
| a tick of a source under a cut | marker test | a compare | a compare |
| a wave table of 256 rows under 64 cuts | 16,384 bytes | 768 bytes | 256 bytes |
| cuts a tune | 127 sources, cuts counted | 127 | one a start or a change |
| rows a cut reaches | every row | every row | rows 0 to 127 |
| the place of a change of the cut | the copy's numbering | the source's | the source's |
| tune file | version 10 | version 11 | version 11 |
