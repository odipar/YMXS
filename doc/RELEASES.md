# Releases

This file defines what a release contains, and each one published is listed
below it.

## What a release contains

`release/publish.sh` writes `dist/release` (tools.md), and
`release/manifest.sh` the manifest in it:

- one zip a platform, over six: Windows, macOS and Linux, each on x64 and
  arm64. A zip contains the five tools as executables, and one runs with
  no Java installed
- `MANIFEST.txt`: every zip's size and sha256, what it contains, and the
  source commit the release was built from

The version names every file. It is read out of `pom.xml`, or is
the script's one argument.

The Go tree is a separate module, `github.com/odipar/ymxs/go`, and a
version of it is a tag of that directory: `go/v0.14.1` beside `v0.14.1`.

A player pins a version of this format: the structure's version is 14, a
writer writes 14 and a reader reads 14, 13, 12, 11, 10, 9, 8, 7, 6, 5, 4
and 3, and a release's number names the tools rather than the format.

## Published

### 0.14.1, 2026-12-17

<https://github.com/odipar/YMXS/releases/tag/v0.14.1>, built from the
commit tagged `v0.14.1`.

The structure's version is 14, as in 0.14.0.

The tools read a CSV file that a spreadsheet saved (#136).

- **Filled lines.** A spreadsheet fills each line with commas to the
  length of the longest. A reader skips the commas after the name of a
  heading line, and a line of white space and commas alone is a blank
  line (csv.md 1.3, 1.4). One such line is a row: the first after the
  column line of a `source` or a `transformation` block, whose every cell
  may be empty (2.1).
- **Carriage returns.** A reader skips one at the end of a line of CSV
  (1.2).
- **The byte order mark.** A reader skips one, U+FEFF, at the start of a
  CSV or a JSON file (csv.md 1.2, json.md 1.3).

A file with semicolons between its cells, as a spreadsheet saves it under
some regional settings, is an error as before.

Against the Go tools of 0.14.0: the 28 tunes of `doc/tunes` and the
conformance kit, each opened and saved as CSV in LibreOffice, read as the
same tunes, and 0.14.0 reads none of the 28 saved files. On the 28 tunes
as they are in the repository, and on twelve dumps through `ym-to-ymxs`,
the five tools write the same bytes and the same reports as 0.14.0.

Checks: `bin/suite` green, 302 tests and 0 skipped.

### 0.14.0, 2026-12-03

<https://github.com/odipar/YMXS/releases/tag/v0.14.0>, built from the
commit tagged `v0.14.0`.

The structure's version is 14: a row has the timers it claims and the
timers it restores (#133).

- **Claims and restores.** A claim at step 3 of a frame makes a timer the
  tune's, and a restore at step 5 stops it and makes it the host's again
  (SPEC.md 1.10, 4.7). A timer some row claims or restores is explicit,
  and the host has it before row 0.
- **The check** reports seven conditions on them (1.11), and rule 3(c) a
  `Stop` after a restore.
- **JSON and CSV** have `claim` and `restore` columns after `stop`, and
  the record has `claims` and `restores` (7.4). A file of version 13 or
  before reads with every timer implicit.
- **The kit** has an eighteenth tune, `claims`.

Checks: `bin/suite` green on #133, 295 tests and 0 skipped.

### 0.13.1, 2026-11-30

<https://github.com/odipar/YMXS/releases/tag/v0.13.1>, built from the
commit tagged `v0.13.1`.

The structure's version is 13, as in 0.13.0.

`ym-to-ymxs` writes each start and change without the fields its timer
keeps already (ym.md 8.4; SPEC.md 1.7): a target, a prescaler or a count
equal to the value the timer keeps before the row in every pass, and a
cut of the whole table of the source. `Tunes.lean` in the Java tree and
`ymxs.Lean` in the Go tree make the same tune.

- **Smaller files.** Over the 555 dumps of YMXR's `ym/test` and the corpus
  the JSON is 74,496,372 bytes against 77,493,875, 3.9% smaller, since the
  register columns are most of it. `DBA 2` of `ym/test` goes from 228,431
  bytes to 146,179, and `Synergy Credits` from 219,874 to 143,022.
- **The same tune.** On every dump `ymxs-check` reports the same lines and
  exits the same, and YMXR 0.24.0's `ymxs-to-ymxr` writes the same tune
  file from 550 and, from 5, a tune file up to 4 bytes shorter with the same
  record under `ymxr-trace`, frame for frame.
- **`doc/cuts.md`** describes a change of the cut in place of the separate
  operation of versions 8 to 12 (#129).

Against the Go tools of 0.13.0: `ym-to-ymxs` reads the eleven dumps of
YMXR's `ym/test` and `src/test/resources/packed.ym` with the same report
and exit, and `ymxs-check` reports the same on the output of both; five
files come out the same bytes and the other seven smaller, `DBA 2` 146,179
bytes against 228,431 and `DBA 5` 207,836 against 307,553. `ymxs-check`
reports the same on the 27 tunes of the kit and the examples of 0.13.0,
and `ymxs-csv-to-json` reads its two CSV examples into the tunes under
`doc/tunes`.

Checks: `bin/suite` green, 283 tests and 0 skipped.

### 0.13.0, 2026-11-30

<https://github.com/odipar/YMXS/releases/tag/v0.13.0>, built from the
commit tagged `v0.13.0`.

The structure's version is 13, every proposal of the review of version 12
(odipar/YMXS#122, #127): an operation is a start, a change or a stop, each
timer keeps the values a row leaves, a tune lists its sources and
transformations and selects them by number, a mapping is a part a
register, a sync is a field of a target, a voice keeps its sync length,
and JSON writes a run of -1 as one element. A writer writes 13, and a
reader reads 13, 12, 11, 10, 9, 8, 7, 6, 5, 4 and 3.

- **The operations.** `Start`, `Change` and `Stop` in place of `Start`,
  `Retune`, `Stop`, `Remap` and `Recut` (SPEC.md 1.7, 4.3). A `Change`
  has a prescaler, a count, a mapping and a cut, each present or absent,
  and the two resets; a `Start` has a source number, a target present or
  absent, `deferred` and a `Change`. Each timer keeps a target, a
  prescaler, a count and a part a register, which a start and a change set
  at their frame, and a start runs with those it keeps after its row, its
  cut the whole table where it has none. A change on an idle timer sets
  them and leaves the timer idle, so every tick has a source connected.
  Rules 3, 4 and 5 go, every place is row 0 before the first frame, and
  rules 6 and 7 are rules 3 and 4.
- **Sources, transformations and mappings.** A tune lists its sources and
  its transformations, started or not and selected or not; a start
  selects a source by number, 0 copy from frame, and a part a
  transformation, 0 the identity (1.9). A source is rows of one to three
  values, and a mapping maps a register to its part (3.6.3). The
  connections, the width types, `Mapping`, `Part` and `Identity` go, and
  so do the first-start order and the equality of sources. New errors of
  the structure: a source or a part outside its list, a start of no
  target, no prescaler or no count where the timer keeps none, a change of
  no field and no reset, and the shape and width of a source (1.11).
- **Syncs.** `SyncTone` goes: `SetTone` and `SetVoice` have `sync`, and
  targets 25 to 27 are `syncToneA` to `syncToneC` and 28 to 30
  `syncVoiceA` to `syncVoiceC`, the period through a sync, then the volume
  (3.1, 3.9). A voice keeps its sync length until a row sets another
  (1.6).
- **The forms.** A JSON timer object has a column a field some row sets,
  `stop` among them, and no `shape`; `mapping` is an object of columns
  `r0` to `r13`; `syncSteps` is -1 where a row leaves a length; and in a
  column of registers, timers, mappings and sync lengths n cells of -1
  are the one element -n (json.md 1.9, 5.5, 6.1, 6.7). A CSV timer block
  has twelve columns, and a mapping cell is pairs `rN:k` (csv.md 3.9,
  3.10). A file of version 3 to 12 reads into version 13: a start sets
  every field, the part of every register of its target included; a
  retune, a remap and a recut are changes; the lists are the first-start
  and first-use lists of version 12 (json.md 6.8, 6.9). Two readings
  differ from version 12: a retune on an idle timer leaves it idle, and a
  remap on a timer no row starts reads as a row that leaves that timer
  alone.
- **The record.** A start has every field, the kept values resolved; a
  `change` replaces a `retune`, a `remap` and a `recut`, with the fields
  it has; and `lengths` are the kept lengths (SPEC.md 7.4).
- **The Go module.** `ymxs.Operation` is a `Start`, a `Change` or a
  `Stop`; `ymxs.Change` has a pointer for each field that may be absent
  and a map of parts; `ymxs.Tune` has `Sources` and `Transformations`;
  `ymxs.Kept` and `ymxs.KeptAfter` are the values a timer keeps;
  `ymxs.SetTone` and `ymxs.SetVoice` have `Sync`. `text.Version` is 13,
  `text.Change` 13, and `text.Version12` reads the layout of version 12
  or before.
- **The examples.** The kit has a seventeenth tune, `kept`, a file of
  version 13 whose record shows the values kept across the wrap, and
  every file under `doc/tunes` is version 13: their JSON is 83,939 bytes,
  317,780 at 0.12.0.

Over YMXR's `ym/test` and the dump here, `ym-to-ymxs` of this release
writes in 12 dumps of 12 the tune that `ym-to-ymxs` of 0.12.0 writes, read
and written again by this release, but for the identity part of every
register of each start's target, which a start of version 12 sets and this
release leaves to the timer; it reports the same. `ymxs-check` exits,
writes and reports the same on 25 of the 26 tunes of the kit and the
examples of 0.12.0, and on `transformations` reports one warning fewer,
the rule 5 line of a remap on an idle timer. `ymxs-csv-to-json` reads the
two CSV examples of 0.12.0, and `ymxs-merge` its ten JSON examples, into
the tunes of version 13 under `doc/tunes`.

Checks: `bin/suite` green, 278 tests and 0 skipped.

### 0.12.0, 2026-11-28

<https://github.com/odipar/YMXS/releases/tag/v0.12.0>, built from the
commit tagged `v0.12.0`.

The structure's version is 12: a row sets the sync length of each voice, 1
to 16 steps of the tone generator, in place of `evenSyncs`, and a sync is
four writes at fixed times (SPEC.md 3.9), so a writer sets the level of
the square after each restart of a hard sync (odipar/YMXR#412). A writer
writes 12, and a reader reads 12, 11, 10, 9, 8, 7, 6, 5, 4 and 3.

- **The sync.** A sync of a voice writes 0 to the coarse register of its
  period, exactly one step later 0 to the fine register, exactly n steps
  later the fine value, and exactly one step later the coarse value, a
  step being 8 cycles of the chip's clock and n the voice's sync length
  (3.9.1). The writes and their times are the same where a value before or
  after the sync is 0. In Tattersall's model the period across them is the
  fine value before the sync for one step, 0 for n steps, and the new fine
  value for one step (3.9.2). In 0.11.0 the zeros came in either order,
  the n steps began at the write after which both registers were 0, and a
  row set only whether n was odd or even.
- **The structure.** `Row`'s fourth field is `syncSteps` in place of
  `evenSyncs`, a map from a voice to its sync length, 1 to 16; a voice
  left out has a length of 1 (SPEC.md 1.6). A frame syncs at the length of
  its row (3.9.3). A sync target's first tick after step 4 of a frame
  syncs at the length of the row the frame before it read, and the later
  ticks until the next frame at the length of the row the latest frame
  read; where the frame's row starts the effect, or a `Start` is pending
  on the timer at step 4, the first tick syncs at the length of the
  frame's row (3.9.4). A row's length is then part of the next row's
  condition, and in the note of 3.9.4 a writer sets the lengths of all
  rows together, with a margin of up to 5 steps either way of the steps
  between two ticks for the latency of the timer's interrupt. A length
  outside 1 to 16 is an error of the structure, `a sync length of D for
  voice V: a sync is 1 to 16 steps`, reported after the lines of the row's
  timers (1.11, 1.12).
- **The forms.** JSON has `syncSteps`, a column of lengths for each voice
  of a length other than 1 at some row (json.md 5.5), CSV has the cells
  `syncStepsA` to `syncStepsC` after the sync cells of the `registers`
  block (csv.md 3.7), and the record has `lengths` after `s`, each voice
  of a length other than 1 (SPEC.md 7.4). In a file of version 11 or
  before `syncSteps` and a sync length cell are errors of the form. A
  reader reads a file of version 11 with each voice of `evenSyncs`, or of
  an `evenSyncA` to `evenSyncC` cell of 1, at a sync length of 2 and the
  others at 1 (json.md 2.4, csv.md 3.10), and in a file of another version
  `evenSyncs` and an even sync cell are errors of the form. A reader
  reports a version other than 3 to 12 as `version N, and this reads 3, 4,
  5, 6, 7, 8, 9, 10, 11 or 12`.
- **The Go module.** `ymxs.Row.SyncSteps` is a `map[Voice]int` in place of
  `EvenSyncs`, each voice's sync length, and `ymxs.Steps(row, voice)` is
  the length at the row, 1 for a voice absent from the map;
  `ymxs.MostSteps` is 16. `text.Version` is 12, `text.Steps` is 12, the
  first version with sync lengths, and `text.Even` is 11, the one version
  with even syncs. `csv.StepsName` is the cell of a voice's sync length.
- **The examples.** The kit has a sixteenth tune, `sync-steps`, at lengths
  of 1, 2, 3, 8 and 16, at a frame and at a tick, and every tune file
  under `doc/tunes` is version 12. `even-syncs` remains a file of version
  11, and its record lists each even sync as a sync length of 2.

Over YMXR's `ym/test` and the dump here, `ym-to-ymxs` of this release
writes in 12 dumps of 12 the tune that `ym-to-ymxs` of 0.11.0 writes, read
and written again by this release, and reports the same. `ymxs-check`
exits, writes and reports the same on the fifteen tunes of the kit and the
ten example tunes of 0.11.0, `even-syncs` and the examples read as version
11 and the others as version 10, and `ymxs-csv-to-json` reads the two CSV
examples of 0.11.0 into the tunes of version 12 under `doc/tunes`.

Checks: `bin/suite` green, 250 tests and 0 skipped.

### 0.11.0, 2026-11-26

<https://github.com/odipar/YMXS/releases/tag/v0.11.0>, built from the
commit tagged `v0.11.0`.

The structure's version is 11: a sync keeps a voice's period at 0 for an
exact number of steps of the tone generator, odd or even as the row says
(SPEC.md 3.9), so a writer sets the level of the square after each restart
of a hard sync. A writer writes 11, and a reader reads 11, 10, 9, 8, 7, 6,
5, 4 and 3.

- **The sync.** From the write after which both registers of a voice's
  period are 0 to the write of the period after which one is other than 0,
  the tone generator steps exactly n times, 8n cycles of the chip's clock:
  n odd for a voice outside the row's `evenSyncs`, and n even, at least 2,
  for a voice among them (3.9.2). An odd sync turns the square to the
  other level and an even sync leaves it at its level. The zeros come in
  either order and the period fine then coarse (3.9.1). The wait of
  0.10.0, at least 9 cycles of the chip's clock, left the count, and the
  level with it, to the phase of the generator (odipar/YMXR#399).
- **The structure.** `Row` has a fourth field, `evenSyncs`, the voices
  whose syncs during the row are even: the sync of its frame and those of
  the ticks until the next frame (SPEC.md 1.1, 1.6). Each voice a frame
  syncs has its steps, and a tick due during the syncs occurs after them
  (3.9.3).
- **The forms.** JSON has `evenSyncs`, a column of 0 and 1 for each voice
  some row lists (json.md 5.5), CSV has the cells `evenSyncA` to
  `evenSyncC` in the `registers` block (csv.md 3.7), and the record has
  `even` after `s` (SPEC.md 7.4). In a file of version 10 or before each
  is an error of the form, and a version other than 3 to 11 reports
  `version N, and this reads 3, 4, 5, 6, 7, 8, 9, 10 or 11`.
- **The Go module.** `ymxs.Row.EvenSyncs` is a `[3]bool`, true at the
  index of each voice whose syncs during the row are even. `text.Version`
  is 11, and `text.Even` is 11, the first version with even syncs.
- **The examples.** The kit has a fifteenth tune, `even-syncs`, every tune
  file of the documents is version 11, and `doc/sync.md`, the plan of
  version 10, goes; SPEC.md 3.9 credits Tattersall's model of the chip and
  gwEm's sync square.

Over YMXR's `ym/test` and the dump here, `ym-to-ymxs` of this release
writes in 12 dumps of 12 the tune that `ym-to-ymxs` of 0.10.0 writes, read
and written again by this release, and reports the same. `ymxs-check`
exits, writes and reports the same on the fourteen tunes of the kit and
the ten example tunes of 0.10.0, each read as version 10, and
`ymxs-csv-to-json` reads the two CSV examples of 0.10.0 into the tunes of
version 11 under `doc/tunes`.

Checks: `bin/suite` green, 245 tests and 0 skipped.

### 0.10.0, 2026-11-25

<https://github.com/odipar/YMXS/releases/tag/v0.10.0>, built from the
commit tagged `v0.10.0`.

The structure's version is 10: a sync of a voice writes 0 to the two
registers of its period, waits at least 9 cycles of the chip's clock, and
then writes the period, so the square's next edge falls one period after
the wait (SPEC.md 3.9). A row syncs voices at its frame, and three
targets, `syncToneA`, `syncToneB` and `syncToneC`, sync their voice at
each tick: with copy from frame as the source, the hard sync of the sync
square. A writer writes 10, and a reader reads 10, 9, 8, 7, 6, 5, 4 and 3.

- **The structure.** `Row` has a third field, `syncs`, the voices the row
  syncs, and `SyncTone(Voice voice)` is a fourth `TwoTarget`, numbered 25
  to 27 (SPEC.md 1.1, 3.1.2). At a frame the syncs come before step 1 of
  4.4, for each voice on whose period no effect runs, and at a tick the
  writes of a sync are one step of the tick (3.9.3, 3.9.4).
- **The rules.** Rule 1(f) warns of a row that syncs a voice while an
  effect runs on the voice's period at step 4: the frame leaves that sync
  to the effect, through a sync target.
- **The forms.** JSON has `syncs`, a column of 0 and 1 for each voice some
  row syncs (json.md 5.4), CSV has `syncA`, `syncB` and `syncC` cells in
  the `registers` block, and the record has `s` after `w`, the voices the
  row syncs (SPEC.md 7.4). In a file of version 9 or before a sync and the
  targets 25 to 27 are errors of the form, and a version other than 3 to
  10 reports `version N, and this reads 3, 4, 5, 6, 7, 8, 9 or 10`.
- **The Go module.** `ymxs.Row.Syncs` is a `[3]bool`, true at the index
  of each voice the row syncs, `ymxs.SyncTone` is a fourth two-register
  target, and `ymxs.Voices` lists the three voices. `text.Version` is 10,
  and `text.Sync` is 10, the first version with syncs.
- **The examples.** The kit has a fourteenth tune, `sync`, and every tune
  file of the documents is version 10.

Over YMXR's `ym/test` and the dump here, `ym-to-ymxs` of this release
writes in 12 dumps of 12 the tune that `ym-to-ymxs` of 0.9.0 writes, read
and written again by this release, and reports the same. `ymxs-check`
exits, writes and reports the same on the thirteen tunes of the kit and
the ten example tunes of 0.9.0, each read as version 9, and
`ymxs-csv-to-json` reads the two CSV examples of 0.9.0 into the tunes of
version 10 under `doc/tunes`.

Checks: `bin/suite` green, 242 tests and 0 skipped.

### 0.9.0, 2026-11-25

<https://github.com/odipar/YMXS/releases/tag/v0.9.0>, built from the commit
tagged `v0.9.0`.

The structure's version is 9: copy from frame is a source of one row that
repeats to row 0, whose value i at a tick is the frame value of register i
of its target, the value the last row that set the register set (SPEC.md
3.8), for issue 114. A fourth connection, `CopyFromFrame`, pairs it with a
target of any width. While it runs on a register, the rows set the
register's frame value and the frame leaves the register to the ticks,
which write it through the mapping. A writer writes 9, and a reader reads
9, 8, 7, 6, 5, 4 and 3.

- **The structure.** `CopyFromFrame(Target target)` is a fourth
  `Connection`, and copy from frame is outside the sources of a tune
  (SPEC.md 1.1, 3.8).
- **The rules.** Rule 1 excludes a register copy from frame runs on, at
  the rows and at the wrap (1(e)), and rule 7 warns of a start before the
  rows set a register its target writes, whose frame value is then 0.
  Through a transformation a frame value is a key, and two errors of the
  structure report the row that sets a key past the last of the
  transformation and one whose entry is past the most of its register
  (3.8.4).
- **The forms.** JSON, CSV and the record select copy from frame as
  source 0, and source 0 in a file of version 8 or before is an error of
  the form (json.md 2.4); a version other than 3 to 9 reports `version N,
  and this reads 3, 4, 5, 6, 7, 8 or 9`.
- **The Go module.** `ymxs.CopyFromFrame` is a fourth connection and
  `Copying` a start of it, and `ConnectionNumber`, `ConnectionSize`,
  `ConnectionRepeats` and `ConnectionWhole` read a connection of any kind.
  `text.Version` is 9, and `text.Frame` is 9, the first version with copy
  from frame.
- **The examples.** The kit has a thirteenth tune, `copy-from-frame`, and
  every tune file of the documents is version 9.

Over YMXR's `ym/test` and the dump here, `ym-to-ymxs` of this release
writes in 12 dumps of 12 the tune that `ym-to-ymxs` of 0.8.0 writes, read
and written again by this release, and reports the same. `ymxs-check`
exits, writes and reports the same on the twelve tunes of the kit and the
ten example tunes of 0.8.0, each read as version 8, and
`ymxs-csv-to-json` reads the two CSV examples of 0.8.0 into the tunes of
version 9 under `doc/tunes`.

Checks: `bin/suite` green, 235 tests and 0 skipped.

### 0.8.0, 2026-11-22

<https://github.com/odipar/YMXS/releases/tag/v0.8.0>, built from the commit
tagged `v0.8.0`.

The structure's version is 8: a cut is the first row and the last row of
its source that an effect reads (SPEC.md 3.7), for YMX issue 180. Each
`Start` has one, and a fifth operation, `Recut`, sets the cut of the
effect a timer runs, as a `Remap` sets its mapping. The tick after the
last row of a cut reads the repeat row of the source where the cut
includes it, and the first row of the cut where it does not, so a recut a
frame moves a window over a wave table. A writer writes 8, and a reader
reads 8, 7, 6, 5, 4 and 3; a reader reads every start of a file of version
7 or before under the whole table of its source, rows 0 to R - 1, the
reading of version 7.

- **The structure.** `Start` is a `Connection`, its timing, the deferred
  flag, its mapping and its `Cut(int first, int last)`, and `Recut` is a
  fifth operation (SPEC.md 1.1). `placeReset` set puts the place at the
  first row of the cut, clear puts it into the cut, and a recut moves a
  place outside the new cut to its first row (3.4.3, 4.3).
- **The errors.** A cut outside the rows of its source and a cut that ends
  before it begins are errors of the structure, of a start and of a recut,
  the cut of a recut read against the source of every start on its timer
  (1.11, 1.12). A recut on an idle timer breaks rule 5, and the reckoning
  of a source that plays once reads the rows of the cut of its start (6.4,
  6.5).
- **The forms.** JSON and CSV have `first` and `last` columns, and `shape`
  4 is a recut (json.md 6, csv.md 3.9); a version other than 3 to 8
  reports `version N, and this reads 3, 4, 5, 6, 7 or 8`. The record's
  start has `first` and `last`, and a recut is
  `{"recut":{"first":F,"last":L}}` (SPEC.md 7.4).
- **The Go module.** `ymxs.Start` has a field `Cut`, whose zero value is
  the cut of row 0 alone; `Whole` is the cut of the whole table of a
  source, and `WholeTable` a start under it. `Starting` has a sixth
  parameter, the cut, and a caller of it changes with it; `Recut` is a
  fifth effect, `CutOf` reads the cut of a start or a recut,
  `check.Recutting` reads a recut against a tune, and `text.Version` is 8.
- **The examples.** `doc/tunes/cut.json` moves a window of 16 rows over a
  triangle of 32, two rows a frame, and the kit gains a tune of cuts and
  recuts. The examples and the kit's tunes are version 8, and the kit's
  records gain the cut of each start alone.

Over YMXR's `ym/test` and the dump here, `ym-to-ymxs` of this release
writes in 12 dumps of 12 the tune that `ym-to-ymxs` of 0.7.1 writes, read
and written again by this release, and reports the same. `ymxs-check`
exits, writes and reports the same on the eleven tunes of the kit and the
nine example tunes of 0.7.1, each read as version 7, and
`ymxs-csv-to-json` reads the two CSV examples of 0.7.1 into the tunes of
version 8 under `doc/tunes`.

Checks: `bin/suite` green, 227 tests and 0 skipped.

### 0.7.1, 2026-11-04

<https://github.com/odipar/YMXS/releases/tag/v0.7.1>, built from the commit
tagged `v0.7.1`.

`ymxs-check` reads the remaps of a tune in time linear in the tune. Under
0.7.0 each remap read every start on its timer again, and in the Go tree
every row of the tune, then every source those starts connect, so a check
grew with the remaps times the rows. Each timer's starts, targets and
connections are now read once, at its first remap, and the lines of a
mapping once a timer. On a structure of 16,384 rows, with a start every 8
rows on Timers A, B and D and 18,432 remaps through four transformations,
the Go `ymxs-check` runs in 0.38 s where 0.7.0's ran in 733 s, and the
Java check in 0.88 s where 0.7.0's ran in 42.9 s.

Every other output is as it was. Over the conformance kit and the tunes of
`doc/tunes`, `ymxs-check`, `ymxs-json-to-csv` and `ymxs-csv-to-json` of
this release and of 0.7.0 agree in exit and output in 62 runs of 62, and
`ym-to-ymxs` in 12 dumps of 12: the one here and the eleven under YMXR's
`ym/test`. The structure's version is 7 as before, and the Go module's API
is as it was.

Checks: `bin/suite` green, 214 tests and 0 skipped.

### 0.7.0, 2026-11-01

<https://github.com/odipar/YMXS/releases/tag/v0.7.0>, built from the commit
tagged `v0.7.0`.

The structure's version is 7: a transformation maps the values of a
source on their way to the target (SPEC.md 3.6). A transformation is a
name and 1 to 256 entries, each 0 to 255, and a source value through it
is a key, at most its last key. Each `Start` has a mapping: empty for
identity at every value, or one part per value, identity or a
transformation. Lookups are optional. A new operation, `Remap`, sets the
mapping of the effect a timer runs, as a `Retune` sets its rate. A fade
is a `Remap` a frame. A writer writes 7, and a reader reads 7, 6, 5, 4
and 3.

- **The structure.** `Start` is one record of a `Connection`, its timing,
  the deferred flag and its mapping, and `OneConnection`, `TwoConnection`
  and `ThreeConnection` each pair a target with a source of its width
  (SPEC.md 1.1).
- **The errors.** A table of E entries, E outside 1 to 256, or with an
  entry outside 0 to 255; a key above the last key, through a `Start` and
  through a `Remap`; a mapping of another number of parts than its target
  reads; an entry mapped above the register's most (SPEC.md 1.11). A remap
  on an idle timer breaks rule 5. The lines of a transformation are
  prefixed `transformation F, NAME: `, and those of a remap's values `start
  of row S: `; a name in a line writes a line feed as `\n` and a carriage
  return as `\r`.
- **The forms.** JSON has `transformations` after `sources`, a `mapping`
  column after `deferred`, and `shape` 3 for a remap; CSV has
  `transformation` and `entry` blocks and a `mapping` cell (json.md 3.7,
  csv.md 3.11, 3.12). A file of version 6 or before reads as before: a
  reader skips the `mapping` column and, in JSON, `transformations`, and in
  CSV a `transformation` or an `entry` block there is the error of a block
  of any other name, as in 0.6.0. A source of other values a row than its
  target reads is an error of the form, where the tools reported it
  already (json.md 8.1, csv.md 5.1). The CSV emitter reports a value with a
  line feed or a carriage return in it on one line.
- **The Go module.** `ymxs.Start` is a struct of a `Connection`, the
  timing, the deferred flag and the mapping, in place of `StartOne`,
  `StartPair` and `StartTriple`; `ConnectionTarget` and `ConnectionSource`
  read a connection; `StartTiming`, `StartDeferred`, `StartMapping`,
  `TimerReset` and `PlaceReset` are gone, and a caller reads the fields.
  `Starting` has a fifth parameter, the mapping, and a caller of it changes
  with it; `Remap` is a fourth effect; `PartNumbers` returns an error for a
  transformation the list lacks; `text.Version` is 7.
- **The examples.** `doc/tunes/fade.json` starts through `V15` and remaps
  through `V14` down to `V0`, each of 16 entries. The kit gains a tune
  through transformations; the examples and the kit's tunes are version 7.

Over YMXR's `ym/test` and the dump here, `ym-to-ymxs` of this release and
of 0.6.0 write the same tune in 12 dumps of 12, but for the version, an
empty `transformations` and a `mapping` column of 0 at each start.
`ymxs-check` exits and reports the same on the ten tunes of the kit and the
eight example tunes of 0.6.0, each read as version 6, and
`ymxs-csv-to-json` reads the two CSV examples of 0.6.0 into the same tune,
its count of characters out larger by the new keys.

Checks: `bin/suite` green, 209 tests and 0 skipped.

### 0.6.0, 2026-10-30

<https://github.com/odipar/YMXS/releases/tag/v0.6.0>, built from the commit
tagged `v0.6.0`.

The structure's version is 6: a deferred start with `placeReset` clear
places the source it connects at R, the row count of the source that
ended, modulo the row count of the source it connects, where version 5
placed it at R - 1 (SPEC.md 3.5.3). The source it connects continues the
count of the rows the one before it played: a square of two rows after
another begins at row 0, where under version 5 it began at row 1 and
played the half the square before it ended on a second time. A writer
writes 6, and a reader reads 6, 5, 4 and 3.

- **The forms.** A file of version 5 reads as version 6 (json.md 2.4).
  A version other than 3 to 6 reports `version N, and this reads 3, 4, 5
  or 6`.
- **The table.** A note under 3.5.3 lists the row the source a `Start`
  connects begins at, at its frame and deferred, for six pairs of row
  counts, and `SpecTest` recomputes every row from the rule.
- **The examples** under `doc/tunes` and the kit's `deferred` tune are
  version 6; the kit's records are as they were.

Over YMXR's `ym/test` and the dump here, `ym-to-ymxs` of this release and
of 0.5.0 write the same tune but for the version in 12 dumps of 12, and
`ymxs-check` exits and reports the same on the ten tunes of the kit and
the eight example tunes, each read by 0.5.0 as version 5.

Checks: `bin/suite` green, 146 tests and 0 skipped.

### 0.5.0, 2026-10-29

<https://github.com/odipar/YMXS/releases/tag/v0.5.0>, built from the commit
tagged `v0.5.0`.

The structure's version is 5: a start has `deferred` beside its two
resets, and a start with `placeReset` clear sets the place to its number
modulo the row count of the source it starts (SPEC.md 3.4.3, 3.5). A
writer writes 5, and a reader reads 5, 4 and 3.

- **The forms.** JSON and CSV have a `deferred` column, a part of a
  start; a file of version 4 or 3 reads with every start's deferral
  clear. A version other than 3 to 5 reports `version N, and this reads 3,
  4 or 5`.
- **The check.** Rule 3 reports one line, a start without the place's
  reset on a timer that has run none. The lines for a changed target and
  a changed row count are gone, since the place is defined for both. The
  model of a timer has a pending start: the effect it follows plays its
  source once from the deferred row, and the pending start begins where
  that source has run out by the reckoning (SPEC.md 6.3, 6.4).
- **The record.** A start's object has `"deferred":B` (SPEC.md 7.4), and
  the conformance kit has a tenth tune, `deferred`.
- **The Go module.** `ymxs.Starting` reads a fourth argument, the
  deferral, and the three start values have a `Deferred` field;
  `ymxs.StartDeferred` is new, and a caller of `Starting` changes with it.

Over YMXR's `ym/test` and the dump here, `ym-to-ymxs` of this release and
of 0.4.9 write the same tune but for the version and the `deferred`
column in 12 dumps of 12, and `ymxs-check` reports the same on the nine
older tunes of the kit and on the seven example tunes of 0.4.9, each read
as version 4.

Checks: `bin/suite` green, 145 tests and 0 skipped.

### 0.4.9, 2026-09-30

<https://github.com/odipar/YMXS/releases/tag/v0.4.9>, built from the commit
tagged `v0.4.9`.

The style check reads strings now, so a line a tool reports reads the
plain verb. A CSV heading line whose table name has a comma in it reports
`the table name "NAME" has a comma in it: a name is alone on its line,
and the column names on the line after it` in both trees, where 0.4.8
read `a name stands alone`, and csv.md's row reads the new text.

Every other output is as it was. Over the conformance kit, `ymxs-check`,
`ymxs-json-to-csv` and `ymxs-csv-to-json` of this release and of 0.4.8
agree in exit, output and report in 18 runs of 18, and `ym-to-ymxs` in
12 dumps of 12: the one here and the eleven under YMXR's `ym/test`. The
structure's version is 4 as before, and the Go module's API is as it was.

Checks: `bin/suite` green, 135 tests and 0 skipped.

### 0.4.8, 2026-09-27

<https://github.com/odipar/YMXS/releases/tag/v0.4.8>, built from the commit
tagged `v0.4.8`.

The two trees read alike every input tools.md 11.5 listed, but the three
that come from their JSON parsers, and a tool that crashed on an input
reports a line instead. The structure's version is 4 as before. A file
that json.md or csv.md defines reads here as it read in 0.4.7; several
files outside them, which the Go tools of 0.4.7 read, are errors now.

- **Inputs the Go tools of 0.4.7 read.** Each reports the line of json.md
  8.1, csv.md 5.1 or ym.md 3 now, as the Java tools did: a CSV file of
  version 3 with a row of several values; a JSON `repeat` of -1 on a tune
  or a source, read as a table that plays once; a CSV `timerReset` or
  `placeReset` that is not a whole number, read as 0; a stored LHA member
  whose unpacked size is above the bytes after its header, read with zero
  bytes after them, `LHA member is truncated` now.
- **Lines where a tool crashed.** In the Go tools of 0.4.7: a title,
  composer, writer or source name with a line feed in it, through
  `ymxs-json-to-csv`; a `rows` below 0, in either form. In the Java tools:
  text after a multi through `ymxs-merge`; the stored LHA member above. In
  both: `ym-to-ymxs -r-1`, a wrong call with exit 2 now.
- **The flags of `ym-to-ymxs`.** With `-r` and `-rROW` in either order the
  tune repeats to ROW, the last ROW where several are passed; the Go tool
  of 0.4.7 wrote a tune that plays once. A ROW outside 32 bits is a wrong
  call, where the Go tool wrote it as the tune's `repeat`.
- **Other lines.** A target above 13 in a file of version 3 reports
  `target N, and version 3 reaches 0 to 13` in both forms, where the CSV
  readers and the Go JSON reader of 0.4.7 reported the shape of its
  source; a target outside 0 to 24 reports `no
  target N: a tune reaches 0 to 24`. A CSV whole number outside 32 bits
  is the whole-number line, where the Go tools read it as a 64-bit number
  and reported a later line. A JSON root, tune or source that is not an
  object reports the line of the first key read; a JSON start reads its
  columns one after another, and a CSV `repeat` cell is read at its
  source block, so a file with two errors reports the first in the order
  json.md 7.1 and csv.md 4.1 define. A source value that is not a whole
  number reports `NAME at row J is X` in the Java tree too.
- **Report lines.** A count of 1 reads in the singular, `1 tune, 1 row, 0
  sources`. A character count is in UTF-16 code units. A dump's name and
  author, a CSV cell and a table name print as read.
- **The Go module.** `csv.Write` returns `(string, error)`: a text with a
  line feed in it is an error of the writing, where 0.4.7 panicked, and a
  caller of `csv.Write` changes with it. `text.TargetOf`, `tool.Count`
  and `tool.Characters` are new.
- **The documents.** SPEC.md, json.md, csv.md and tools.md read what both
  trees do. A third implementer read the conformance kit and produced
  every record (conformance/README.md 7), and tools.md 11.4 lists the
  inputs `ParityTest` runs on both trees.

### 0.4.7, 2026-09-23

<https://github.com/odipar/YMXS/releases/tag/v0.4.7>, built from the commit
tagged `v0.4.7`.

Every file a tool is built from matches 0.4.6, so the five
executables are that release's bytes and the Go module is its source. One
test reads the line a tool reports today.

- **A pipe test read the line before the four formats.** `PipeTest` runs
  the tools one into the next and read `not a YM5! or YM6! dump` from
  `ym-to-ymxs`, which 0.4.6 reworded to name YM3! and YM3b; the test now
  reads the line as it is. It runs where `target/classpath.txt`
  exists, which `bin/run` and the workflow write and `mvn test` alone
  does not, so it and eight others skip on a bare local run: 116 tests
  where the workflow runs 123. 0.4.6 was cut from such a run, and the
  workflow found this after the release was published.

### 0.4.6, 2026-09-23

<https://github.com/odipar/YMXS/releases/tag/v0.4.6>, built from the commit
tagged `v0.4.6`.

`ym-to-ymxs` reads two formats more, so the five executables differ from
0.4.5's. A structure reads as 0.4.5 has it, every file and every form.

- **A YM3 dump reads.** `YM3!` and `YM3b` open with the frames: fourteen
  vectors of one register each, R0 to R13, follow the four bytes of the
  format, and under `YM3b` a long after them is the frame the dump
  repeats to (ym.md 2.6). The frame count is the vectors' length, the
  name and the author are empty, the sample count is 0, the rate is 50
  Hz, and R14 and R15 are zero, so every slot of every frame is off and
  the rows carry registers alone. A loop frame outside the rows falls
  back to row 0, the rule 8.3 already defines for a YM5 dump. YMXR's
  reader has read the two formats since its 0.4.14, so the same file read
  in one repository and ended the reader here with `not a YM5! or YM6!
  dump`. Measured on
  `capture.ym`, a `YM3!` dump of 921 frames: the Java tree, the Go tree
  and YMXR's reader write the same 42,968 bytes of JSON, and
  `ymxs-check` reports every rule of SPEC.md 6 satisfied.
- **The lines a table reports are read against both trees.** Every line a
  table of SPEC.md, tools.md, json.md, csv.md or ym.md quotes is read
  against the Java tree and the Go tree: the longest run of words between
  the figures a tool writes into a line appears in both, and a table whose
  header names the two trees is read a column a tree. A line reworded in
  one tree and the document, or in the document alone, fails it.
- **README.md opens with what YMXS is**, what the five tools do, the
  release to download, a pipe to run on `packed.ym`, and the terms of
  SPEC.md a reader meets first.

### 0.4.5, 2026-09-19

<https://github.com/odipar/YMXS/releases/tag/v0.4.5>, built from the commit
tagged `v0.4.5`.

A structure reads as 0.4.4 has it, every file and every form: what moves
is one line a reader reports, and the documents a reader is written
against.

- **A shape of -1 is named among the shapes a row has.** The JSON form
  reads -1 as the row that leaves the effect of a timer alone (json.md
  6.2), and the line a reader reported of another value named 0, 1 and 2
  alone. Both trees name -1 now, and json.md's row has the line as it
  is. The CSV form's cell is 0, 1 or 2, an empty cell being the row
  that acts on no timer, so the line of that form reads as it did.
- **A conformance kit, and two readers of it.** doc/conformance is nine
  tunes in the JSON form, the record of one tune of each beside them, and
  the task an implementer receives. Two implementers wrote a recorder
  from SPEC.md and json.md alone and produced every record line for line;
  their notes moved nine places of the two documents, three of them
  contradictions. json.md's reading procedure read `version` as equal to
  3, where 2.4 reads 4 and the version before it and every tune of the
  kit is version 4: a reader following the procedure stopped on all of
  them. SPEC.md 1.8 read that this version defines one kind of target and
  one kind of source, where 1.1 and 3.1.1 define three of each. And 7.4's
  `source` is the number in first-start order, where a file numbers its
  sources in file order and only an emitter was bound to the first.
- **A citation of a specification lands on a clause**, which `SpecTest`
  reads over SPEC.md, json.md, csv.md and ym.md: 3.1.1 cited 2.5 for the
  envelope period, which is in 2.2, and a 2.6 no document has.

### 0.4.4, 2026-09-18

<https://github.com/odipar/YMXS/releases/tag/v0.4.4>, built from the commit
tagged `v0.4.4`.

An empty text is not JSON, and a quoted block keeps its words. Every file
a tool is built from matches 0.4.2 - `go/`, `bin/` and every
document - so the five executables are that release's and the Go module is
its bytes. The Java tree gains the reading of an empty text, which the Go
tree already had.

- **An empty text is not JSON.** A reader handed an empty input reported
  `format is null, and this form requires a text` in the Java tree and
  `this is not JSON: EOF` in the Go tree: the Java reader read the empty
  text as an empty object and then found the keys of that object missing,
  where the Go reader found no JSON at all. The Java reader now reports
  what the Go one does, and the two trees answer an empty input alike.
- **The parity tests read the error paths**, which is the gap that hid it:
  each repository of the family read something the others did not, and
  none of the three read an empty input.
- **A code span that wraps is quoted whole.** The style check blanked a
  code span a line at a time while the rest of it reads a paragraph
  joined, so a span broken by a wrap was two unpaired backticks and its
  words were read as prose. doc/tools.md 11.2 has such a message, the
  build lock's, and passed because the span fits one line; YMXR wrapped
  the same sentence and the check fired on a word inside it.
- **A fenced block is quoted as a code span is.** doc/tools.md 2.1 quotes
  `bin/ymxs-check` whole, comment and all, and the check reads that script
  where it is in the tree, under `sources`, so the fenced copy was a
  second reading of a file the check already has. Over the four
  repositories that is 53 blocks, 106 fences and 188 lines.

### 0.4.3, 2026-09-18

<https://github.com/odipar/YMXS/releases/tag/v0.4.3>, built from the commit
tagged `v0.4.3`.

The document checks are one package. Every file a tool is built from matches
0.4.2 - `go/`, `bin/` and every document - so the five
executables are that release's and the Go module is its bytes.

- **`org.ymxs.doc.Documents`** reads a link that resolves, one wrap width
  and the rows a glossary is read from. Those were written in each of the
  four repositories of the family, and the copies had drifted: this tree
  counted a line with a bare URL in it against the wrap width, where ST4
  left one. The package reads the best of the four, and two of them came
  from here - the line a broken link is written at, and the count of
  documents read that says the check is awake. It is carried from DTX,
  where it is kept, as `org.ymxs.style` is.
- `ShapeTest` reads the two it had.

### 0.4.2, 2026-09-18

<https://github.com/odipar/YMXS/releases/tag/v0.4.2>, built from the commit
tagged `v0.4.2`.

The style check, two calls a reader outside this package reads a dump
through, and a plan that shipped. The tools write the bytes 0.4.1 wrote:
the ten dumps under YMXR's `ym/test` convert to the structures a build of
the tag before writes, measured.

- **The struck list is a document.** The check was a list of 88 phrases in
  a test class, matched as substrings over the documents alone.
  `org.ymxs.style` reads `STRUCK.md` - a section a rule of AGENTS.md, an
  entry a name, a pattern and the samples the pattern is and is not in -
  and runs over every document and every code comment. The package is
  carried from DTX, which wrote it, and the four repositories of the family
  run the same 370 lines. Reading comments, which this check never did,
  found 51 lines to reword, and the cleft four more: AGENTS.md has struck
  the cleft since it was written and no list encoded it.
- **`Lha.isArchive` and `Lha.unpack` are public.** They were
  package-private, so YMXR carried a copy of the whole decoder to read a
  packed dump - 351 lines of code identical to these but for the class
  modifier - beside a Go tree that imports this module and calls the
  exported pair. YMXR's copy goes when it reads this release.
- **`doc/plan.md` goes.** It worked the voice target out before it became a
  clause, and 0.4.0 made it SPEC.md 3.1.1.

### 0.4.1, 2026-09-17

<https://github.com/odipar/YMXS/releases/tag/v0.4.1>, built from the commit
tagged `v0.4.1`.

The order a target writes its registers is the player's. One clause moves
and every other file matches 0.4.0, so every file of this release
reads under 0.4.0 and the other way round, and the JSON and CSV the tools
write are the bytes 0.4.0 wrote.

- `3.1.1`'s table read "registers, in the order it writes them", which
  fixed an order for every target. The sound depends on two of those
  orderings alone, and the text under the table already named both: a
  voice's fine byte before its coarse nibble, so the period in effect
  between the two writes is the new fine with the old coarse; and a
  buzzer's shape after its period, since writing the shape restarts the
  generator on the period in effect. Where a volume register comes among
  them is unheard.
- The table is the map from a value of the row to a register now, as its
  column says, and those two orderings are written out below it. A
  player that writes the rest in another order plays the tune this
  structure defines: YMXR's tick writes the marker's column
  last, which is R8 between R0 and R1 for a voice and R6 after R8 for a
  noise.

### 0.4.0, 2026-09-17

<https://github.com/odipar/YMXS/releases/tag/v0.4.0>, built from the commit
tagged `v0.4.0`.

A target that writes several registers, and a source of several values a
row. The structure's version is 4: a writer writes 4, a reader reads 4 and
3, and a 0.3.6 reader reports a file this writes as an error of the form.
A version-3 file reads here as it read there.

- targets 14 to 24, each writing its registers in one order and reading one
  value of the row each: `setToneA/B/C` writes R0 R1, R2 R3, R4 R5;
  `setVoiceA/B/C` those and the voice's volume; `setEnvelope` R11 R12;
  `setBuzzer` those and the shape; `setNoiseA/B/C` the noise period and one
  voice's volume. An effect runs a voice's period and its volume on one
  timer where it needed two
- a source of two or three values a row, whose table is one width from top
  to bottom (SPEC.md 3.2.1)
- a source fits its target by shape and not by a check: `Target` is sealed
  over `OneTarget`, `TwoTarget` and `ThreeTarget`, a source over `Single`,
  `Pair` and `Triple`, and a start over `StartOne`, `StartPair` and
  `StartTriple`, each pairing a target with the source of that width.
  `Timing` is the prescaler, the count and the two resets, which `Retune`
  and every start share
- in JSON a row is a number where the source is one value a row and an
  array of two or three where it is more (json.md 2.4); in CSV a value
  block names its cells `value` for one and `value1`, `value2`, `value3`
  for more (csv.md 3.6)
- the Go tree mirrors the Java tree interface for interface, and
  `ParityTest` reads the same files through both

### 0.3.6, 2026-09-17

<https://github.com/odipar/YMXS/releases/tag/v0.3.6>, built from the commit
tagged `v0.3.6`.

A check reads one citation more. The structure, the tools and the two forms
are 0.3.5's, so every file of this release reads under 0.3.5 and the other
way round, and the JSON and CSV the tools write are the bytes 0.3.5 wrote.

- `everyClauseCitedInAnotherDocumentIsDefined` read a citation written as
  `SPEC.md 7` and passed over one written through a link, the form
  README.md uses, so the clauses a reader follows from there were read by
  no check. The closing bracket is part of the pattern now: 75 citations
  are read where 67 were, and each resolves.
- ST4, DTX and YMXR read a citation the same way, so one check is in
  the four repositories of the family.

### 0.3.5, 2026-09-16

<https://github.com/odipar/YMXS/releases/tag/v0.3.5>, built from the commit
tagged `v0.3.5`.

The documents, and the checks that read their figures back. The structure,
the tools and the two forms are 0.3.4's, so every file of this release reads
under 0.3.4 and the other way round, and the JSON and CSV the tools write
are the bytes 0.3.4 wrote.

- **Four checks read a document against the thing it describes.** Every line
  tools.md quotes of a run is a line a run writes, figures and all; the tune
  json.md 10.1 and csv.md 8.1 quote is the file beside it, byte for byte;
  the release the documents name is the one `pom.xml` names; and every
  clause one document cites in another is one that document defines. Each
  failed on the text as it was.
- **The release the documents named was the one before this.** README.md
  fetched `github.com/odipar/ymxs/go@v0.3.3` of a module the pom had at
  0.3.4, and tools.md 12.5 and this document showed that tag beside it.
- **A list of tunes became a search.** tools.md 11.4 read "each of the seven
  files of `doc/tunes`" for a list `ParityTest` wrote out by name, so a tune
  added later crossed neither way; the test finds them now.
- **The check of SPEC.md 6.6 is read line by line.** `CheckTest` counted six
  warnings of `doc/tunes/warnings.json`; it reads the six lines the clause
  quotes.
- **ym.md 1.4, 1.5 and 1.6 are a paragraph each**, as every clause
  beside them, and README.md opens its second paragraph without a cleft.

### 0.3.4, 2026-09-15

<https://github.com/odipar/YMXS/releases/tag/v0.3.4>, built from the commit
tagged `v0.3.4`.

The documents alone. The structure, the tools and the two forms are
0.3.3's, so every file of this release reads under 0.3.3 and the other way
round, and the JSON and CSV the tools write are the bytes 0.3.3 wrote.

- **YMX is the family this repository belongs to.** README.md names it: a
  design document defining how YMXS, YMXR, DTX and ST4 fit together, where
  YMX was a format and a player until 0.10.1.
- **Read this first**, at the top of README.md, in the words the three
  repositories share: who wrote what, and that the decision to use software
  written that way is the reader's.
- **The prose is shorter and playback is explained where a reader meets
  it**: a frame at the tune's rate and a tick at each effect's, the order
  of the two, and which documents to read for a player or a reader.
- **A negation reads as what is there.** The rule is in AGENTS.md and its
  patterns in `HouseStyleTest`, and the documents define what is there
  rather than what is absent.

### 0.3.3, 2026-09-15

<https://github.com/odipar/YMXS/releases/tag/v0.3.3>, built from the commit
tagged `v0.3.3`.

The documents changed, and the lines the tools write for an error of a
file. The structure's version is 3, as 0.3.0 set it, so every file of
this release reads under 0.3.2 and the other way round, and the JSON and
CSV the tools write are the bytes 0.3.2 wrote.

- **The documents are a specification.** SPEC.md is numbered, citable
  clauses: conventions and roles; the structure, with its Java block
  read as a reader of another language needs it; every error of the
  structure with its text and the order of a report; the rate, the
  count and the two resets with the MC68901's control codes; a frame
  and a tick as ordered steps with their initial conditions, end and
  wrap; the six rules with their conditions; the check as a procedure
  with its model and its reckoning, and every warning text; the record
  a recorder produces, with its three operation entries, held to an
  example by a test; and what a later version defines. json.md and
  csv.md define every key and cell with its range, reading as steps,
  every error with its line, and the layout an emitter emits. tools.md
  defines each tool's flags, exit codes and lines, the pipe, and where
  the Java and Go trees differ. ym.md defines a dump's layout, its
  errors and the mapping frame by frame.
- **One example tune in every form.** `doc/tunes/example.json` and
  `example.csv` are new, four rows and one effect: a start, a retune
  and a stop. json.md shows the file, csv.md the same tune as CSV, and
  SPEC.md 7 the record a recorder produces of it.
- **The lines for an error of a file changed.** Where a value is of the
  wrong kind, both trees write `KEY is X, and this form requires a
  whole number` (an array, an object, a text, a column, a row number
  or null) in place of `..., and a whole number is asked`. json.md 8.1
  and csv.md 5.1 list every line.
- **The Go reader agrees with the Java reader in two more places.** A
  `registers` or timer object whose value is `null` is an error in both
  trees; it read as absent in Go. A source's `values` are read before
  its `name` in both, so a source with neither reports `values` first.
- **The license describes this repository.** LICENSE was YMX's file,
  naming a compressor, 68000 players and a C# tree this repository does
  not have. It now lists what is here, on the same terms, with the
  notices of the LHA depacker kept as they were.
- **Two constructs are struck from the house style:** a metaphor for
  encoded, and a human act for satisfy. AGENTS.md logs both and the
  test strikes them.

### 0.3.2, 2026-09-13

<https://github.com/odipar/YMXS/releases/tag/v0.3.2>, built from the commit
tagged `v0.3.2`.

A rule 0.3.1 added is gone: a tune it rejected is read here. The
structure's version is 3, as 0.3.0 set it, so a file of this release reads
under 0.3.0 and 0.3.1 and the other way round.

- **Two sources under one name are no fault.** 0.3.1 made them an error of
  the form, on the reasoning that a reader of the form could not tell them
  apart. An effect names its source by the number of the table it is
  in, in JSON and in CSV alike, and neither tree looks a source up by
  name: every use of a name writes it out or puts it in a message.
  A tune with two sources named `square`, one of `[12, 0]` and one of
  `[6, 0]`, both started by a row, reads in both trees and comes back
  through `ymxs-json-to-csv | ymxs-csv-to-json` with both names and both
  sets of values.
- **A source no row starts is still an error.** The structure reaches a
  source through the row that starts it, so a form that declares one no
  row starts loses it where the form is read, and that is data lost in
  silence.

### 0.3.1, 2026-09-12

<https://github.com/odipar/YMXS/releases/tag/v0.3.1>, built from the commit
tagged `v0.3.1`.

Every tool reads a tune the way `ymxs-check` does. The structure's version
is 3, as 0.3.0 set it, so a file of this release reads under that one and
the other way round.

- **Every tool that reads a tune reports the warnings of SPEC.md 6**, not
  `ymxs-check` alone: a fault a writer left in is named where the tune is
  used rather than only where it is checked. A warning is reported whether or
  not `-silent` was passed, since that flag quiets what a tool reports of
  its work.
- **The rows of one run of rule 1 are one line.** A row that sets a
  register an effect runs on reported a line a row, so a run of two
  hundred rows reported two hundred warnings. It names the first row, the
  last and the count.
- **Rule 2 is read.** Where a second timer starts on a register another
  runs on, the row it starts at is named. The order is the writer's to
  fix, and the check does not judge it.
- **Rule 1 reaches the wrap.** An effect running when the last row has
  played runs on through the row the tune repeats to, and that row stops
  it or starts a second effect there.
- **A new rule 6: a row does not `Stop` a timer this tune has not
  started.** The row a tune repeats to is the exception, since it stops
  every effect the tune runs so that the wrap resumes from a known
  setting.
- **A rate no 68000 services is an error.** A 68000 at 8 MHz spends 44
  cycles entering an interrupt and 20 leaving it, so at more than 125,000
  ticks a second it spends every cycle it has on those two. Prescaler 4
  with a count of 1 is 614,400.
- **A source no row starts, and two sources under one name, are errors of
  the form.** A form numbers its sources and names them, where the
  structure reaches one through the row that starts it, so a source a tune
  does not run was dropped where the form was read.
- A JSON number past what an int reads is no value of this form. It read
  as a truncated value in the Java tree and as itself in the Go tree, and
  both report it now, in one wording.

The new rules are silent across the 543 tunes of the corpus and the four
`.ymx` files: what a writer of this repository writes keeps them.

### 0.3.0, 2026-09-11

<https://github.com/odipar/YMXS/releases/tag/v0.3.0>, built from the commit
tagged `v0.3.0`.

**The structure's version is 3, and a file of version 2 is read by no tool
here.** The count is the timer's data register.

- A timer's data register is a byte and every value of it is a count: the
  timer loads the value and counts it down through zero, so 1 counts one
  tick and 0 counts 256. The structure recorded the ticks, 1 to 256, which
  made 0 a fault and 256 a value. `count` is the register now, 0 to 255.
- `-1` marks a value a row does not set, as it did, so 0 needed no number
  outside the byte to keep clear of it.
- `Chip.ticks` reads the ticks off the count for the two figures that need
  them: the rate, and the frames a source runs for.

**No file this writes moves.** A YM dump's slot is empty where its count
register is 0, so the reader never wrote a count of 256, and no tune of the
corpus or the five under `doc/tunes` has a count outside 31 to 255.

No file of either version is misread: 1 to 255 mean the same in both, and
the two values that moved are each outside the other version's range, so a
reader rejects rather than reading them wrong.

### 0.2.0, 2026-09-11

<https://github.com/odipar/YMXS/releases/tag/v0.2.0>, built from the commit
tagged `v0.2.0`.

**The structure's version is 2, and a file of version 1 is read by no tool
here.** One word a thing for a row and a frame.

- A frame is one call of the player and a row is one entry of a table. The
  tune's table advances one row a frame, so the two counts part at the end,
  where a tune that plays once runs a frame past its last row. A file
  records rows and a run counts frames.
- The tune key `frames` was the row count under a frame's name, and it is
  `rows`. The key `rows` was the columns a register, which are not rows,
  and it is `registers`, the name the record uses for them.
- CSV follows: the `tune` table's `frames` column is `rows`, and the
  `### rows` table is `### registers`.
- SPEC.md, json.md, csv.md and ym.md define the two words once and use
  them. A dump's frames keep the name, since a dump records frames.

**Section 1 of SPEC.md is Java that compiles.** It wrote a record with no
body, an enum with an ellipsis for its constants and no imports, so a
reader who pasted it read compiler errors. It is
`src/main/java/org/ymxs/YMXS.java` with the javadoc off now, and `SpecTest`
reads the two against each other.

### 0.1.1, 2026-09-11

<https://github.com/odipar/YMXS/releases/tag/v0.1.1>, built from the commit
tagged `v0.1.1`.

The columns of a table are over the cells they name.

- A table opened with its name and its column names on one line, so the
  name took the first column's place and every name after it was one
  cell to the left of the cells it names. The name is alone on the
  heading line now and the column names on the line after it. The two
  tools between the forms write it and read it, doc/csv.md defines it,
  and doc/tunes/circus.csv is one tune in it.
- A column is still found by name, so column order follows the file as it
  did.
- Two lines a reader turns away rather than reading as something else: a
  heading with a comma in it, which is a file of the form this replaced,
  and a heading with no line after it, which is a table whose name is its
  last line. Each is reported for what it is.

**A CSV file 0.1.0 wrote is read by no version of this.** The line naming
the shape reads as the shape it names, and `ymxs-csv-to-json` from 0.1.0
rewrites one as JSON for reading here.

JSON is unchanged, and so is the structure's version: it is 1 in both
forms, and every JSON file 0.1.0 wrote reads here.

### 0.1.0, 2026-09-10

<https://github.com/odipar/YMXS/releases/tag/v0.1.0>, built from the commit
tagged `v0.1.0`.

The first release: the structure, the two forms, the checks and the five
tools.

- The tune data structure of SPEC.md, defined once in records and read by
  functions outside it.
- JSON (doc/json.md) and the tables (doc/csv.md), which write the same
  tune and read into the same structure.
- The rules a structure must satisfy, and the rules of SPEC.md 6 read
  across a tune's rows.
- `ym-to-ymxs`, `ymxs-check`, `ymxs-csv-to-json`, `ymxs-json-to-csv` and
  `ymxs-merge`: each reads standard input and writes standard output, so
  a conversion composes in a pipe.
- The same five in Go under `go/`, which `ParityTest` runs against the
  Java tree byte for byte. A release ships those, one zip a platform.
