# Releases

## What a release contains

[Download YMXS](https://github.com/odipar/YMXS/releases) for Windows,
macOS or Linux, on x64 or arm64. Each of these six packages has all five
tools, and runs without Java. A seventh, `wasm`, has them as one
WebAssembly module for [a web page and Node](../wasm/README.md).
[A release](tools.md#12-a-release) describes the files in a package.

The documents on the main branch can be ahead of the release you have.
For instructions that match your tools, open the documents at the release
tag below. The Go module `github.com/odipar/ymxs/go` has the same tag with
`go/` before it. *Write* and *Read* are the structure versions of the
files.

| Published | Release tag | Go tag | Write | Read |
|---|---|---|---|---|
| YMXS | `v1.0.0` | `go/v1.0.0` | 15, 16 or 17 | 3 to 17 |

See [release notes and the archive](#published).

## Version 1.0

Five projects have the number 1.0.0 together. RhYMe writes a tune as
YMXS, and YMXR plays it on an Atari ST:

| Project | Release | What it contains |
|---|---|---|
| [MAAT](https://github.com/odipar/MAAT) | [`go/v1.0.0`](https://github.com/odipar/MAAT/releases/tag/go/v1.0.0) | The packer, and its decoders for the 68000 |
| [DTX](https://github.com/odipar/DTX) | [`v1.0.0`](https://github.com/odipar/DTX/releases/tag/v1.0.0) | The tables, and their readers for the 68000 |
| [YMXS](https://github.com/odipar/YMXS) | [`v1.0.0`](https://github.com/odipar/YMXS/releases/tag/v1.0.0) | The tune as text, and the rules of its playback |
| [YMXR](https://github.com/odipar/YMXR) | [`v1.0.0`](https://github.com/odipar/YMXR/releases/tag/v1.0.0) | The encoder, and the 68000 player |
| [YMX](https://github.com/odipar/YMX) | [`v1.0.0`](https://github.com/odipar/YMX/releases/tag/v1.0.0) | The overview of the projects |

The format is complete in 1.0.0. Every later release 1.x reads the
structure versions 3 to 17. A new feature needs a new structure version,
and a tune without it keeps the older number.

## File compatibility

**Can my tools read this file?** Compare its `version`, a key in JSON and
a column of the `multi` block in CSV, with the **Read** range above. Tools
read every [structure](SPEC.md#the-ymxs-format) from version 3 up to the
last one they write. The rules for older files are in
[json.md](json.md#2-the-file) and [csv.md](csv.md#3-the-blocks).

| Structure | Change affecting readers |
|---|---|
| 17 | A mapping can have a level part and a shape part, for the pitch targets. A file whose tunes do not use them is written as 15 or 16. |
| 16 | Pitch targets 31 to 34, scales and detunes, and a note and a detune for each timer. A file whose tunes do not use them is written as 15. |
| 15 | `claimRestore` replaces `claim` and `restore`: 1 claims a timer, 2 restores it, 3 claims and restores it. |
| 14 | `claim` and `restore` allow explicit timer ownership. Through version 13 all tune timers are implicit. |
| 13 | `Start`, `Change` and `Stop` replace separate retunes, remaps and recuts. Timers retain target, prescaler, count and mapping parts. Voices retain sync lengths. Lists preserve file order. JSON runs encode repeated -1 cells. Sync voice targets use 28 to 30. |
| 12 | `syncSteps` stores per-row lengths 1 to 16. Lengths chosen with 0.12.0 to 0.13.1 are for a sync of four writes. With the five of 0.14.0 a restart can have the other level, so choose them again (SPEC.md 3.9.4). |
| 11 | `evenSyncs` selects length 2 or 1. |
| 10 | Frame syncs and sync tone targets 25 to 27. |
| 9 | Source 0 copies frame values. |
| 8 | Inclusive cuts and recuts. |
| 7 | Transformations and remaps. |
| 5 and 6 | Deferred starts. Read 5 as 6, using the old length modulo the new length with `placeReset` clear on whole tables. |
| 4 | Multi-register targets 14 to 24 and source widths up to three. |
| 3 | Single-register targets 0 to 13. Timer count 0 means 256 divided clock steps per tick. |

**The author and comments of a tune.** From 0.17.0 a tune of any
structure version can have an `author` and `comments` (json.md 3.1,
csv.md 3.4). Tools up to 0.16.0 skip both in JSON and the author in CSV,
without a message. They reject the `comments` block in CSV.

**Files older than structure 3** need a change by hand.

- A CSV file of 0.1.0: export it as JSON first, with the tools of 0.1.0.
- A file of structure 1: rename the register columns `rows` to
  `registers`, and the row count `frames` to `rows`. Then change it as one
  of structure 2.
- A file of structure 2: change a timer count of 256 to 0, and `version`
  to 3. Counts 1 to 255, and -1 for a count that is not set, stay the
  same. This is about YMXS files only: in a YM dump a count of 0 is a slot
  that is off.

## Published

[Full notes through 0.14.1](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md)
have the comparisons, measurements and test counts of earlier releases.

### 1.0.0, 2026-12-30

[v1.0.0](https://github.com/odipar/YMXS/releases/tag/v1.0.0) · 433 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 1.0.0 | 17 |

The tools write the same files as those of 0.19.7. The number is that of
the [five projects](#version-10).

**The envelope at a start and a stop.** A row can set R13 and also start
or stop a timer that writes R13. [SPEC.md](SPEC.md) 4.3.1 defines the
order of the writes of such a row: the volumes without the envelope,
R11, R12 and R13 at the change of the timer, and then the volumes with
the envelope. YMXR plays it so since 0.49.0.

**A message.** For a wrong flag, the message of each tool now lists
`-version` too.

### 0.19.7, 2026-12-30

[v0.19.7](https://github.com/odipar/YMXS/releases/tag/v0.19.7) · 433 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.19.7 | 17 |

The tools write the same files as those of 0.19.6.

**Release and help.** Every tool prints its release with `-version` or
`--version`. The link at the end of its help is to
[tools.md](tools.md) of that release instead of the main branch.

**Fewer public Go names.** The packages have 195 public names instead of
258. Package `text` has four functions: `Decoded`, `Read`, `ReadAll` and
`Write`. `MustTune`, `Reaches`, `TuneAt` and `CutOf` are removed. A Go
program that uses a removed name needs a change.

### 0.19.6, 2026-12-30

[v0.19.6](https://github.com/odipar/YMXS/releases/tag/v0.19.6) · 432 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.19.6 | 17 |

The tools write the same files as those of 0.19.5. The change is in the
library, and a program that uses it needs an edit.

**Metadata.** The title, composer, writer, author and comments of a tune
are one record, `Metadata`, which is the first field of `Tune` (SPEC.md
1.1). They were five fields of `Tune`.

- In Java, construct a `Tune` with a `Metadata`, and read
  `tune.metadata().title()` in place of `tune.title()`.
- In Go, `ymxs.Tune` has the field `Metadata`, and the title is
  `tune.Metadata.Title`.

### 0.19.5, 2026-12-29

[v0.19.5](https://github.com/odipar/YMXS/releases/tag/v0.19.5) · 432 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.19.5 | 17 |

A mapping can now change what a pitch source plays. A file whose tunes do
not use this has the same bytes as from 0.19.4.

**Level part and shape part.** A mapping had a part for each register, and
a pitch target used none of them. It now has two parts for the pitch
targets (SPEC.md 3.10.4).

- The *level part* maps the level of a row before the detune is read. With
  another part the same source can play a narrower vibrato.
- The *shape part* maps the envelope shape of a row on `pitchBuzzer`.

A row can change a part while the source plays. The source goes on at its
place and its rate.
[pitch-mapping.json](conformance/tunes/pitch-mapping.json) is an example.

**Which player reads it?** YMXR from 0.48.0 on. The tools of 0.19.4 and
earlier report version 17 as an error.

### 0.19.4, 2026-12-28

[v0.19.4](https://github.com/odipar/YMXS/releases/tag/v0.19.4) · 413 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.19.4 | 16 |

A timer can play a pitch effect, such as a fast vibrato, with one source
for every note. A file whose tunes do not have one is still structure 15,
with the same bytes as from 0.19.3 (#188).

**Pitch targets.** On `pitchToneA` to `pitchToneC` and `pitchBuzzer`, 31 to
34, a row of the source has a level from 0 to 15 in place of a period
(SPEC.md 3.10).

- The tune has a *scale*, a list of periods in equal steps of pitch. Two
  numbers define it: the period of its first entry, and the number of
  entries in an octave.
- A *detune* has for each level its distance from the note, in entries of
  the scale. A tune can have several, for example for a wide and a narrow
  vibrato.
- A row sets the *note* and the detune of a timer. The timer goes on at its
  place and its rate.

[vibrato.json](tunes/vibrato.json) and [its CSV](tunes/vibrato.csv) are an
example. `ymxs-check` reports a note outside the scale, a level that the
detune does not have, and the other conditions of SPEC.md 3.10.7.

**Which player reads it?** YMXR from 0.47.2 on. The tools of 0.19.3 and
earlier report version 16 as an error.

**No short period between two writes.** A tone period has two registers, so
a tick makes two writes. Where the high bits rise and the low byte falls,
the voice could have a very short period between them. SPEC.md 3.1.1 now has
a rule against that, and three writes that satisfy it (#187).

### 0.19.3, 2026-12-27

[v0.19.3](https://github.com/odipar/YMXS/releases/tag/v0.19.3) · 375 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.19.3 | 15 |

The structure version is still 15. The tools read the same tune files as
0.19.2, except for a tune with an error after a deferred start, described
below (#184, #185).

**Damaged archives.** `ym-to-ymxs` compares the CRC-16 in the header of an
archive with that of the unpacked dump (ym.md 2.5). Through 0.19.2 a
damaged archive could import as another tune, with exit code 0. An archive
with a block of 0 codes, or with an unpacked size above 64 MB, is an error
too.

**Two effects on one register.** Where two effects of a dump set one
register, the tune has one of them (ym.md 7.3). Through 0.19.2 two timers
could write the volume of one voice in turn. Import such a dump again.

**A dump for another clock.** The importer copies the periods of a dump. For
a master clock other than 2 MHz the progress line ends with a remark about
the pitch (tools.md 9.4).

**Warnings in the loop.** `ymxs-check` reports rules 1(a), 1(f) and 2 also
for an effect that goes on in the loop (SPEC.md 6.3). The line has `after
the wrap` in it, and the exit code is still 0.

**A change after a deferred start.** Up to the switch, the effect before
the start goes on with its earlier prescaler and count. The check now
calculates the rate of a change there from those values too (SPEC.md 1.11).
A rate above 125,000 ticks a second there is an error that 0.19.2 did not
report.

**Silent voices.** `ymxs-check -unheard` left out a period that a later row
needs, in three cases. It now keeps that period (tools.md 3.9).

**Comments in a spreadsheet.** `ymxs-json-to-csv` writes the column `row`
in the comments block (csv.md 3.4). A spreadsheet then keeps the empty
lines when it saves the file. The tools from 0.17.0 on read the column, and
a file without it is still valid.

**Pipes.** A closed output pipe is a failed write in each tool, with a
message and exit code 2. `ymxs-node.mjs` reads its input when the tool
reads it, so `-help` ends without input.

**Long sources.** A source can have more than 1,048,576 rows, the limit of
a tune. Through 0.19.2 such a source was an error.

**For programs.** `Tunes.lean` leaves a change after a deferred start as it
is. `Tunes.isEmpty`, or `IsEmpty` in the Go module, is gone.

**The licence.** Other projects can copy the conformance kit,
[doc/conformance](conformance/README.md), into their tests (LICENSE,
section 2).

### 0.19.2, 2026-12-25

[v0.19.2](https://github.com/odipar/YMXS/releases/tag/v0.19.2) · 355 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.19.2 | 15 |

The structure version is still 15. The tools read the same files as
0.19.1, except for a tune with an error in its loop, described below
(#181).

**Samples of YM5 and YM6 dumps.** A sample of linear sound now becomes
the nearest levels of the sound chip (ym.md 2.2). Through 0.19.1 the
importer used the high four bits of each byte as the level, and the sound
was distorted. For the five recordings in doc/tunes the ratio of signal to
distortion was between 4.3 and 7.7 dB, and is now between 10.6 and
21.9 dB. Import such a dump again. A sample with attribute bit 2 has its
levels in the dump, and they stay the same.

**The loop frame of a YM3b dump.** Its least significant byte now comes
first, as in ST-Sound (ym.md 2.6). Through 0.19.1 a dump with a loop frame
above 0 repeated from row 0, with its introduction in every pass.

**Errors in the loop.** A timer keeps its target, prescaler, count and
mapping parts when a tune repeats. A row that leaves one of them out can
have an error in the loop that is not in the first pass, and every tool
that reads a tune now reports it (SPEC.md 1.11):

    tune 1: row 1, after the wrap: Timer A: a source of 1 values a row on setToneA, which reads 2

A tune that repeats is read in up to 12% more time in the Go module.

**A tick between two syncs.** Where a row syncs several voices, a tick can
now come between the syncs of two of them (SPEC.md 3.9.3). Before, a
player had to delay each tick until all voices were synced, and a tick of
a digidrum could be lost.

**CSV with semicolons.** Some spreadsheets save a semicolon between the
cells. `ymxs-csv-to-json` now has an error for it (csv.md 2.3):

    the separator is ";", and this reads ","

**The licence.** Each package has `LICENSE.txt`, with the notices of
ST-Sound and the Go runtime (tools.md 12).

### 0.19.1, 2026-12-23

[v0.19.1](https://github.com/odipar/YMXS/releases/tag/v0.19.1) · 349 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.19.1 | 15 |

The structure version is still 15, and the tools read the same files as
0.19.0 (#156).

**Reading JSON needs less time.** Both trees make the text of an error
only where a value is an error. Three tunes of 9,903 to 12,800 rows were
read 2.0 to 3.9 times as fast as with 0.19.0 in the Go module, and 1.9 to
3.2 times as fast in the Java tree. The messages and their order are as
in 0.19.0.

### 0.19.0, 2026-12-23

[v0.19.0](https://github.com/odipar/YMXS/releases/tag/v0.19.0) · 349 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.19.0 | 15 |

The structure version is still 15, and the tools read the same files as
0.18.0 (#154).

**A fifth rule for writers.** A row leaves the tone period of a voice
alone while the tone is silent, by volume 0 or by its bit in R7. R6 has
the same rule while the noise of all three voices is silent, and so has an
effect on one of these registers (SPEC.md 6.2, rule 5). Row 0, the repeat
row and the last row of a tune that plays once are exempt.

**A warning for it.** `ymxs-check` reports rule 5 after the other rules,
with at most one line for each voice, for the noise, and for each timer
that runs on one of these periods (SPEC.md 6.3, 6.5).

    rows 3 to 5: 3 of them set the tone period of voice B while it has volume 0 or its tone off

Such a tune is valid and plays as before, so the exit code stays 0. A
writer that sets a period in every row can have this line for many tunes
that had no warning.

**A filter for it.** Every tool except `ym-to-ymxs` has the new flag
`-unheard`. It leaves out the periods that rule 5 reports for rows, and
the first row after a silence sets the period where it has changed
(tools.md 3.9). Each row that is heard has the same pitch as before.

```bash
ymxs-check -unheard < tune.ymxs > filtered.ymxs
```

The same filter is `check.Unheard` in the Go module and `Unheard.of` in
the Java tree.

**YM import.** `ym-to-ymxs` follows the rule, so the tune of most dumps
differs from that of 0.18.0 (ym.md 6.6). Each tone that is heard has the
same pitch at the same rows. After a silence its wave can continue at
another phase, which is also so between two starts of one tune. Over 68
dumps the JSON is 8,903,471 bytes, 10.7% less than the 9,965,532 of
0.18.0.

### 0.18.0, 2026-12-22

[v0.18.0](https://github.com/odipar/YMXS/releases/tag/v0.18.0) · 326 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.18.0 | 15 |

The structure version is still 15. Some input that earlier releases read
is an error now (#150).

**At most 1,048,576 rows.** A tune has 1 to 1,048,576 rows, which is 5.8
hours at 50 Hz (SPEC.md 1.4). A reader reports a larger number before it
builds the rows. `ym-to-ymxs` has the same limit for the frames of a dump
(ym.md 3).

**Text must be UTF-8.** A JSON or CSV file in another character set is an
error, with the line and the first wrong byte (json.md 8.1, csv.md 5.1).
Earlier releases replaced each such letter without a report. Save the file
as UTF-8 to read it.

**Damaged dumps.** An `-lh5-` archive with a damaged code table ended
`ym-to-ymxs` with a stack trace, and one that ends early was filled with
zero bytes. Both are errors now (ym.md 3.1).

**Cuts.** A cut change that begins below row 0 is an error on every timer,
also on one that starts no source (SPEC.md 1.11, 1.12).

**Documents and help.** The documents, the comments in the code and the
text of `-help` are in plainer words (#151, #152).

### 0.17.0, 2026-12-22

[v0.17.0](https://github.com/odipar/YMXS/releases/tag/v0.17.0) · 320 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.17.0 | 15 |

**Author and comments.** A tune has two new optional texts: `author`, who
made the tune, and `comments`, any lines about it (#148). JSON has each
one where it is not empty. CSV has an `author` column, and a `comments`
block with one row for each line (csv.md 3.4). The structure version is
still 15.

**YM import.** `ym-to-ymxs` copies the comment of a dump to the comments
of the tune. Each CRLF or CR becomes a line feed (ym.md 8.1).

### 0.16.0, 2026-12-21

[v0.16.0](https://github.com/odipar/YMXS/releases/tag/v0.16.0) · 317 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.16.0 | 15 |

Version 0.15.0 was prepared and left unpublished. Its changes, structure
15 and the shorter documents, are in this release.

**Structure 15.** Each timer has one column `claimRestore`, in place of
`claim` and `restore`, in JSON and CSV (#135). A 1 claims the timer, a 2
restores it, and a 3 does both. Playback and frame records are the same as
in structure 14.

Files of version 14, with `claim` and `restore`, read as before. A column
in a file of the wrong version is an error. The 0.14.1 tools reject
version 15.

This was checked with all 28 example and kit tunes, written by the 0.14.1
Go tools as JSON and as CSV. They read as the same tunes. The new JSON
differs from the old only in the version, and in `claims` also in the new
column.

**YM import.** `ym-to-ymxs` has one rule for the row at which a tune
repeats (#144, [tools.md 9.2 to 9.4](tools.md#9-ym-to-ymxs)). A script
with one of the first two calls below needs a change.

| Call | 0.14.1 | 0.16.0 |
|---|---|---|
| Two repeat options, `-r2 -r` | The last `-rROW`, or play once | Exit 2, empty output |
| `-rROW` past the last row | An invalid tune, exit 0 | Exit 2, empty output |
| A loop frame past the last row | Repeats to row 0 | The same, with a clause in the progress line |

**Help.** Each tool writes its help for `-help`, `-h` and `--help`. The
line for an unknown flag lists `-help` (#143).

**WebAssembly.** A seventh package, `wasm`, runs the five tools in a web
page or under Node, as a library or as commands (#143). It has
[a guide](../wasm/README.md).

**Go module.**

- The commands are packages under `cli`, so another module can run them
  (#143).
- `cases` has [test cases](../go/cases/README.md) for any build of
  `ym-to-ymxs` (#145).
- In `ym`, `AtRow` returns an error for a row outside the dump.
- In `ym`, `Said` counts unsupported and missing slots separately.
  `Dropped()` is their sum.

**Documents.** README.md starts with an edit to a tune, and the documents
are shorter (#138).

### 0.14.1, 2026-12-17

[v0.14.1](https://github.com/odipar/YMXS/releases/tag/v0.14.1) · 302 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.14.1 | 14 |

**A CSV file saved by a spreadsheet can be read (#136).** The 0.14.0 Go
tools rejected all 28 example and kit tunes after LibreOffice had saved
them. This release reads all 28.

- JSON and CSV can start with one U+FEFF, the byte order mark.
- In CSV a heading can end with commas, and a line with one CR.
- A line that is empty, or has only commas, is skipped. In a `source` or
  `transformation` block before its first row, a line with a comma is an
  empty row instead.
- Semicolons as separators are still an error.

On the original files, and on twelve imported dumps, the output and the
reports of all five tools are the same as in 0.14.0.
