# Releases

## What a release contains

Each of six Windows, macOS and Linux packages (x64 or arm64) includes five
tools. Java is optional.

`release/publish.sh` writes `dist/release`. Its argument overrides the
version in `pom.xml`. `release/manifest.sh` records each zip's source
commit, contents, size and SHA256 in `MANIFEST.txt`.

Release numbers identify tools. A player pins a structure version.
The Go module is `github.com/odipar/ymxs/go`.

| Published | Release tag | Go tag | Write | Read |
|---|---|---|---|---|
| YMXS | `v0.14.1` | `go/v0.14.1` | 14 | 3 to 14 |

## Published

Each release links to its build tag and the full historical notes. Use
[SPEC.md](SPEC.md) for current behaviour.

From structure 3 onwards, each release writes its structure version and
reads versions 3 through that version. A version error lists those numbers
in ascending order. In Go, `text.Version` tracks the writer.

The 12 import cases use the eleven YMXR `ym/test` dumps and
`src/test/resources/packed.ym`. For 0.8.0 through 0.12.0, all 12 matched
the preceding release after conversion to the new format, including
reports. Both previous CSV examples converted to the new tunes. Checker
comparisons include exit, output and report. Test totals use `bin/suite`.

### 0.14.1, 2026-12-17

[v0.14.1](https://github.com/odipar/YMXS/releases/tag/v0.14.1) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L21-L45) · 302 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.14.1 | 14 |

Spreadsheet CSV imports (#136). Ignore trailing commas on headings, lines
of commas and whitespace except a comma-only first source or
transformation row, and one trailing carriage return per line. Skip one
initial U+FEFF in JSON or CSV. Semicolon separators remain invalid.

All 28 example and kit tunes survived a LibreOffice round trip. The 0.14.0
Go tools rejected all 28 saved files. All five tools matched 0.14.0 output
and reports on the originals and twelve dump imports.

### 0.14.0, 2026-12-03

[v0.14.0](https://github.com/odipar/YMXS/releases/tag/v0.14.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L47-L66) · 295 tests passed, 0 skipped

Structure 14 adds explicit timer ownership (#133). Claim before use (frame
step 3) and restore after writes (step 5). Explicit timers start with the
host. Versions through 13 use implicit timers.

JSON and CSV add `claim` and `restore` after `stop`. Records use `claims`
and `restores`. Seven new errors cover ownership, and rule 3(c) flags a
stop after restore. Kit tune 18 is `claims`.

### 0.13.1, 2026-11-30

[v0.13.1](https://github.com/odipar/YMXS/releases/tag/v0.13.1) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L68-L101) · 283 tests passed, 0 skipped

Structure 13. `ym-to-ymxs` omits unchanged timer fields. For 555 dumps
(YMXR fixtures and corpus), JSON fell 3.9%, from 77,493,875 to 74,496,372
bytes. Register columns still dominated. `ymxs-check` reports and exits
matched. YMXR 0.24.0 produced 550 identical files and 5 up to 4 bytes
shorter with identical frame traces.

| JSON bytes | Before | After |
|---|---:|---:|
| DBA 2 | 228,431 | 146,179 |
| Synergy Credits | 219,874 | 143,022 |
| DBA 5 | 307,553 | 207,836 |

Against Go 0.13.0, 5 of 12 imports matched byte for byte and 7 shrank.
Import reports and exits and checker reports matched. The checker also
matched on 27 kit and example tunes. Both CSV examples converted
correctly. The cut guide now uses changes instead of the versions 8 to 12
operation (#129).

Both `Tunes.lean` and `ymxs.Lean` drop a target, prescaler or count only
if it matches on every pass. Whole-table cuts are implicit. See ym.md 8.4
and SPEC.md 1.7.

### 0.13.0, 2026-11-30

[v0.13.0](https://github.com/odipar/YMXS/releases/tag/v0.13.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L103-L181) · 278 tests passed, 0 skipped

Structure 13 (#122, #127). Use `Start`, `Change` and `Stop`. Timers retain
omitted fields, including per-register mappings. Select sources and
transformations by list number. JSON compresses runs of -1. `SetTone` and
`SetVoice` gain sync (targets 25 to 27 and 28 to 30). A voice retains its
sync length.

Readers upgrade versions 3 to 12. Old starts set every field, including
identity mappings. Retunes, remaps and recuts become changes. Retuning an
idle timer leaves it idle. Ignore remaps on timers never started.

Kit tune 17, `kept`, checks retention across wrap. Example JSON shrank
from 317,780 to 83,939 bytes. All 12 imports matched 0.12.0 after
conversion except omitted identity mappings. Reports matched. Of 26
checks, 25 matched. `transformations` lost one rule 5 warning for an idle
remap. Both CSV examples and all 10 merged JSON examples matched the
upgraded tunes.

- `Start` combines a source number, optional target, `deferred` and a
  `Change`. Change fields are optional prescaler, count, mapping, cut and
  two resets. Apply updates at the frame, even when idle. Start with the
  resulting values and default to the whole source. Initial place is row
  0. Drop rules 3 to 5 and renumber 6 and 7 as 3 and 4.
- Lists include unused items. Source 0 copies from frame. Part 0 selects
  identity. Each source row has one to three values. Reject invalid list
  references, shape or width, empty changes and starts missing a required
  target, prescaler or count after inheritance. Old files derive lists by
  first start and first use.
- JSON drops `shape`, includes only used fields (including `stop`), and
  maps `r0` to `r13` separately. In register, timer, mapping and sync
  length columns, -n encodes n unchanged cells. CSV has twelve timer
  columns with `rN:k` pairs. Records resolve starts, list only changed
  fields in `change` and report retained `lengths`.
- Go drops connection and width types and `Mapping`, `Part` and
  `Identity`. `ymxs.Change` uses pointers and a parts map. `Tune` adds
  `Sources` and `Transformations`, `SetTone` and `SetVoice` add `Sync`.
  Use `Kept` and `KeptAfter`. `text.Change` is 13 and `text.Version12`
  reads older layouts.

### 0.12.0, 2026-11-28

[v0.12.0](https://github.com/odipar/YMXS/releases/tag/v0.12.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L183-L250) · 250 tests passed, 0 skipped

Structure 12 replaces `evenSyncs` with per-voice `syncSteps` (1 to 16,
default 1). In version 11, even syncs convert to 2, others to 1. Reject
length fields through 11 and even flags outside 11.

For hard sync, write coarse 0, fine 0 one step later, new fine exactly n
steps later and new coarse one step after that. A step lasts 8 chip
cycles. Choose adjacent rows' lengths together with up to 5 steps of
interrupt margin either way (YMXR #412).

Kit tune 16, `sync-steps`, covers 1, 2, 3, 8 and 16 steps at frames and
ticks. `even-syncs` stays at version 11. All 15 previous kit tunes and 10
examples matched, including version 10 inputs.

- Keep the timing even for zero values. Tattersall's model uses old fine
  for one step, zero for n steps and new fine for one step. Frame syncs
  use the current row. The first tick after frame step 4 uses the previous
  row unless the effect started or a start was pending at step 4. Later
  ticks use the current row.
- Report `a sync length of D for voice V: a sync is 1 to 16 steps` after
  timer errors. JSON has columns for voices ever using nondefault lengths.
  CSV adds `syncStepsA` to `syncStepsC` after sync cells. Records add
  nondefault `lengths` after `s`.
- Go replaces `EvenSyncs` with `ymxs.Row.SyncSteps` (`map[Voice]int`).
  `ymxs.Steps(row, voice)` defaults to 1. `ymxs.MostSteps` is 16. Use
  `csv.StepsName`. `text.Steps` is 12 and `text.Even` is 11.

### 0.11.0, 2026-11-26

[v0.11.0](https://github.com/odipar/YMXS/releases/tag/v0.11.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L252-L299) · 245 tests passed, 0 skipped

Structure 11 controls the restart level through `evenSyncs` (YMXR #399).
Keep both period registers at zero for exactly n steps (8n chip cycles).
Use an even n of at least 2 for selected voices and an odd n otherwise.
The earlier 9-cycle minimum depended on generator phase. All 14 previous
kit tunes and 10 examples matched.

Clear registers in either order. Restore fine before coarse. Odd syncs
reverse the level, even ones preserve it. Each voice uses its row setting
for frame sync and ticks until the next frame. Delay ticks until all frame
syncs finish.

`Row` field four uses JSON 0/1 columns for listed voices and CSV
`evenSyncA` to `evenSyncC`. Records add `even` after `s`. Go
`ymxs.Row.EvenSyncs` uses `[3]bool`. `text.Even` is 11. Kit tune 15 is
`even-syncs`. SPEC.md 3.9 replaces sync.md and credits Tattersall and
gwEm.

### 0.10.0, 2026-11-25

[v0.10.0](https://github.com/odipar/YMXS/releases/tag/v0.10.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L301-L343) · 242 tests passed, 0 skipped

Structure 10 adds frame syncs and `SyncTone` targets 25 to 27. Clear both
period registers, wait at least 9 chip cycles and write the period. The
next edge follows one period later. All 13 previous kit tunes and 10
examples matched.

Sync before SPEC.md 4.4 step 1. If an effect uses the period at frame step
4, warn under rule 1(f) and leave sync to the effect. All sync writes form
one tick step.

`Row` field three uses JSON `syncs` (0/1 columns for affected voices), CSV
`syncA` to `syncC` and record key `s` after `w`. Go adds `ymxs.Row.Syncs`
(`[3]bool`), `ymxs.Voices` and the fourth two-register target
`ymxs.SyncTone`. `text.Sync` is 10. Kit tune 14 is `sync`.

### 0.9.0, 2026-11-25

[v0.9.0](https://github.com/odipar/YMXS/releases/tag/v0.9.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L345-L389) · 235 tests passed, 0 skipped

Structure 9 (#114). `CopyFromFrame` uses one row repeating at 0 for any
target width. Select source 0 in JSON, CSV and the record. Earlier formats
reject it. Frames update register values and ticks write them through the
mapping. All 12 previous kit tunes and 10 examples matched.

This fourth connection sits outside the source list. Rule 1(e) exempts
these registers during playback and wrap. Rule 7 warns on starts before
initialisation (default 0). Report rows with out-of-range keys or mapped
results.

Go adds `CopyFromFrame` and `Copying`. `ConnectionNumber`,
`ConnectionSize`, `ConnectionRepeats` and `ConnectionWhole` accept any
connection. `text.Frame` is 9. Kit tune 13 is `copy-from-frame`.

### 0.8.0, 2026-11-22

[v0.8.0](https://github.com/odipar/YMXS/releases/tag/v0.8.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L391-L442) · 227 tests passed, 0 skipped

Structure 8 (YMX #180). `Start` sets inclusive cut bounds. `Recut` moves
them during playback. Loop at the repeat row if inside the cut, otherwise
at its first row. `cut.json` moves a 16-row window over a 32-row triangle
by two rows per frame. All 11 previous kit tunes and 9 examples matched.

Reset or an excluded place selects the first cut row. JSON and CSV add
`first` and `last` and use shape 4 for recuts. Records add those start
fields and `{"recut":{"first":F,"last":L}}`. Kit records change only for
starts. A new kit tune exercises recuts.

Go adds `Cut` as `Starting` argument six. Its zero value selects row 0
alone. `Whole` selects the entire source and `WholeTable` starts it. Use
`CutOf` for starts or recuts and `check.Recutting` to validate this fifth
operation.

### 0.7.1, 2026-11-04

[v0.7.1](https://github.com/odipar/YMXS/releases/tag/v0.7.1) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L444-L466) · 214 tests passed, 0 skipped

Faster remap checks. With 16,384 rows, starts every 8 rows on A, B and D
and 18,432 remaps through four transformations, Go fell from 733 s to 0.38
s and Java from 42.9 s to 0.88 s. Against 0.7.0 the checker and converters
matched exits and outputs in 62 of 62 kit and example runs. All 12 dump
conversions matched.

### 0.7.0, 2026-11-01

[v0.7.0](https://github.com/odipar/YMXS/releases/tag/v0.7.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L468-L525) · 209 tests passed, 0 skipped

Structure 7 adds transformations with 1 to 256 entries of 0 to 255. Check
key bounds, mapping width and mapped register limits on starts and remaps.
`fade.json` steps from `V15` through `V14` to `V0` with 16 entries each.

All 12 imports matched except the version, empty `transformations` and
mapping 0 at starts. Checker exits and reports matched on 10 kit tunes and
8 examples. Both CSV conversions added only the new JSON fields.

- `Start` now combines connection, timing, deferral and mapping.
  `OneConnection`, `TwoConnection` and `ThreeConnection` pair matching
  widths. Width mismatches are format errors. CSV reports embedded line
  breaks on one line.
- JSON adds `transformations` after `sources` and `mapping` after
  `deferred`. Shape 3 remaps. CSV adds mapping cells and `transformation`
  and `entry` blocks. Through version 6 ignore mapping columns and the
  JSON list but reject the CSV blocks.
- Go replaces `StartOne`, `StartPair` and `StartTriple` with `Start`. Read
  fields directly in place of `StartTiming`, `StartDeferred`,
  `StartMapping`, `TimerReset` and `PlaceReset`. Use `ConnectionTarget`
  and `ConnectionSource`. `Starting` adds mapping as argument five.
  `Remap` is operation four. `PartNumbers` rejects missing
  transformations. The kit adds a transformation tune.

### 0.6.0, 2026-10-30

[v0.6.0](https://github.com/odipar/YMXS/releases/tag/v0.6.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L527-L555) · 146 tests passed, 0 skipped

Structure 6. With `placeReset` clear, a deferred start uses the previous
row count R modulo the new length. Version 5 used R - 1, repeating the
last half of a two-row square. Version 5 files now follow the new rule.
Six length pairs cover immediate and deferred starts. All 12 imports
matched except the version. Checker reports and exits matched for 10 kit
tunes and 8 examples read as version 5.

### 0.5.0, 2026-10-29

[v0.5.0](https://github.com/odipar/YMXS/releases/tag/v0.5.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L557-L589) · 145 tests passed, 0 skipped

Structure 5 adds `deferred` to starts, including the record and Go API. It
defaults to false for structures 3 and 4. Without `placeReset`, reduce the
place modulo the new source length. Rule 3 warns only if the timer never
ran. Kit tune 10 is `deferred`. All 12 imports matched except that column
and the version. Checker reports matched on 9 kit tunes and 7 examples
read as version 4.

Go `ymxs.Starting` adds a fourth argument. Three start types add
`Deferred`. Read it with `ymxs.StartDeferred`.

### 0.4.9, 2026-09-30

[v0.4.9](https://github.com/odipar/YMXS/releases/tag/v0.4.9) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L591-L608) · 135 tests passed, 0 skipped

Style checks now cover strings. Against 0.4.8, the checker and CSV
converters matched exits, output and reports in all 18 kit runs. All 12
dump imports matched.

Only the CSV heading diagnostic changed. Both implementations and csv.md
now use `the table name "NAME" has a comma in it: a name is alone on its
line, and the column names on the line after it`.

### 0.4.8, 2026-09-27

[v0.4.8](https://github.com/odipar/YMXS/releases/tag/v0.4.8) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L610-L659)

Structure 4. Java and Go now agree on the listed exceptions in tools.md
11.5 except for three JSON parser differences. Valid 0.4.7 files remain
compatible. Reject repeat arguments outside 32 bits and CSV integers
outside 32 bits even on 64-bit Go. Count UTF-16 code units. Report target
errors before source shape (0 to 13 in version 3, 0 to 24 otherwise).

- Go rejects multivalue version 3 CSV rows, JSON `repeat` -1, noninteger
  CSV resets and truncated stored LHA members (`LHA member is truncated`).
- Errors replace crashes on line feeds in metadata and negative row counts
  (Go), trailing text in `ymxs-merge` and truncated LHA (Java), and
  `ym-to-ymxs -r-1` (both, exit 2). The last `-rROW` overrides `-r` in
  either order.
- Report nonobject JSON at the first key. Read start columns in sequence
  and CSV `repeat` at its source block. See tools.md 11.4 for parity
  cases.

Go `csv.Write` returns `(string, error)` for failures such as embedded
line feeds. Added `text.TargetOf`, `tool.Count` and `tool.Characters`. A
third independent reader reproduced every kit record.

Use `target N, and version 3 reaches 0 to 13` or `no target N: a tune
reaches 0 to 24`. Java now reports `NAME at row J is X` for nonintegers.
Use singular for 1 (`1 tune, 1 row, 0 sources`). Preserve dump name and
author, table names and CSV cells in reports.

### 0.4.7, 2026-09-23

[v0.4.7](https://github.com/odipar/YMXS/releases/tag/v0.4.7) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L661-L677)

Updated `PipeTest` for the four supported dump formats after CI caught the
old wording in 0.4.6. This check requires `target/classpath.txt` from
`bin/run` or CI. The release recorded 116 tests locally and 123 in CI.
Tool inputs matched 0.4.6.

### 0.4.6, 2026-09-23

[v0.4.6](https://github.com/odipar/YMXS/releases/tag/v0.4.6) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L679-L709)

Added YM3! and YM3b import. Use vector length for frames, empty name and
author, 0 samples, 50 Hz and zero R14 and R15. No effect slots run. For
`capture.ym` (YM3!, 921 frames), Java, Go and YMXR produced identical
42,968-byte JSON and the checker reported all writer rules satisfied.

Read fourteen R0 to R13 vectors after the four signature bytes. YM3b
appends a repeat long. Diagnostic checks now compare the longest fixed
phrase in each table message against both implementations, separately for
language-specific columns. README.md adds first steps with `packed.ym`.

### 0.4.5, 2026-09-19

[v0.4.5](https://github.com/odipar/YMXS/releases/tag/v0.4.5) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L711-L740)

Both readers now include -1 (unchanged) in JSON shape errors. CSV uses an
empty cell or 0, 1 or 2. Corrected source numbering, target and source
kinds and clause references. File compatibility unchanged.

Two independent readers reproduced all nine kit records from SPEC.md and
json.md. Nine clarifications resolved three contradictions. The procedure
accepts versions 3 and 4 (all kit tunes use 4). There are three target and
source kinds. Record source numbers follow first starts, file numbers
follow file order. `SpecTest` now checks references, including envelope
period (2.2, previously 2.5) and the missing 2.6.

### 0.4.4, 2026-09-18

[v0.4.4](https://github.com/odipar/YMXS/releases/tag/v0.4.4) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L742-L772)

Empty JSON now reports `this is not JSON: EOF` in Java as in Go. Corrected
handling of quoted code blocks across four repositories (53 blocks, 106
fences, 188 lines). Go binaries and module match 0.4.2.

Previously Java treated empty input as an empty object, reporting `format
is null, and this form requires a text`. Parity checks add error paths.
Style checks skip wrapped code spans and fenced blocks, including the
complete checker script in tools.md 2.1.

### 0.4.3, 2026-09-18

[v0.4.3](https://github.com/odipar/YMXS/releases/tag/v0.4.3) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L774-L791)

Shared document checks for links, wrap width and glossary rows across four
repositories. Go binaries and module match 0.4.2.

`org.ymxs.doc.Documents` replaces diverging checks such as the bare URL
exception. `ShapeTest` uses the two applicable checks.

### 0.4.2, 2026-09-18

[v0.4.2](https://github.com/odipar/YMXS/releases/tag/v0.4.2) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L793-L818)

Replaced the 88-phrase list with shared checks from DTX (370 lines across
four repositories). Reworded 51 comment lines and four more with cleft
sentences. Public `Lha.isArchive` and `Lha.unpack` remove the need for
YMXR's 351-line Java copy.

The shared check uses a separate pattern document and covers comments.
SPEC.md 3.1.1 replaced the voice proposal in plan.md.

### 0.4.1, 2026-09-17

[v0.4.1](https://github.com/odipar/YMXS/releases/tag/v0.4.1) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L820-L843)

Write fine before coarse and buzzer period before shape. Other register
order is player-specific. Only clause 3.1.1 changed. JSON and CSV match
0.4.0 byte for byte.

This preserves the temporary period with new fine and old coarse, and
restarts the buzzer at the new period. Volume order is immaterial. YMXR
can write the marker column last.

### 0.4.0, 2026-09-17

[v0.4.0](https://github.com/odipar/YMXS/releases/tag/v0.4.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L845-L874)

Structure 4 adds multiregister targets 14 to 24. Tone writes the fine and
coarse pair (R0/R1, R2/R3 or R4/R5). Voice adds volume. Envelope uses
R11/R12 and buzzer adds shape. Noise uses noise period and volume.

### 0.3.6, 2026-09-17

[v0.3.6](https://github.com/odipar/YMXS/releases/tag/v0.3.6) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L876-L891)

Fixed bracket matching. All 75 citations resolved, up from 67. Formats and
tools unchanged.

Linked citations now count alongside plain references in YMXS, YMXR, DTX
and ST4.

### 0.3.5, 2026-09-16

[v0.3.5](https://github.com/odipar/YMXS/releases/tag/v0.3.5) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L893-L919)

Four documentation checks compare quoted tool output, examples, release
data and references with their sources. Formats and tools unchanged.

All four checks initially failed, including the outdated Go tag v0.3.3.
`ParityTest` discovers example files instead of listing seven. `CheckTest`
checks each of six `warnings.json` lines. Split ym.md 1.4 to 1.6 into
paragraphs.

### 0.3.4, 2026-09-15

[v0.3.4](https://github.com/odipar/YMXS/releases/tag/v0.3.4) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L921-L941)

Documentation only. Described YMX's role after 0.10.1 and added
introductory guidance. Formats and tools unchanged.

The introduction credits contributors across the family and distinguishes
tune frames from effect ticks. AGENTS.md and `HouseStyleTest` add rules on
negative wording.

### 0.3.3, 2026-09-15

[v0.3.3](https://github.com/odipar/YMXS/releases/tag/v0.3.3) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L943-L984)

Numbered the specifications, aligned diagnostics and corrected license
scope. Structure 3 and emitted JSON and CSV match 0.3.2.

Defined field ranges, parse order, layouts, errors, conversion, warning
models and CLI behaviour. Checked three operations in a four-row JSON and
CSV example (start, retune, stop).

Both implementations use `KEY is X, and this form requires a whole number`
with the required type substituted. Go rejects null register or timer
objects and checks `values` before `name` as Java does. The license drops
unrelated compressor, 68000 and C# references on unchanged terms. Added
two style patterns.

### 0.3.2, 2026-09-13

[v0.3.2](https://github.com/odipar/YMXS/releases/tag/v0.3.2) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L986-L1007)

Permit distinct sources with identical names. Two sources named `square`
with `[12, 0]` and `[6, 0]` survived a JSON to CSV round trip in both
implementations.

Source numbers distinguish names. Unused sources remain invalid because
the structure reaches each source through a start.

### 0.3.1, 2026-09-12

[v0.3.1](https://github.com/odipar/YMXS/releases/tag/v0.3.1) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L1009-L1050)

All tools now report writer warnings even with `-silent`. Rule 1 combines
consecutive conflicts into one warning with first row, last row and count,
including at the wrap. Rule 2 identifies the second timer's start on a
shared register without prescribing order. Rule 6 warns on stops before a
start except at repeat. Reject unused sources and duplicate source names.
At 8 MHz the 68000 needs 44 cycles for interrupt entry and 20 for return,
limiting service to 125,000 ticks per second. Prescaler 4 and count 1
produce 614,400. The new rules flagged none of the 543 corpus tunes or
four `.ymx` files. Both readers report overflowing JSON integers.

### 0.3.0, 2026-09-11

[v0.3.0](https://github.com/odipar/YMXS/releases/tag/v0.3.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L1052-L1075)

Structure 3 stores the timer byte (0 to 255) instead of 1 to 256 ticks.
Version 2 files require conversion. Zero encodes 256. Values 1 to 255
retain their meaning. Each reader rejects the other's exclusive endpoint.
In YM dumps a zero count marks an empty slot. Corpus and five example
tunes used only 31 to 255.

Unset remains -1. `Chip.ticks` converts counts for rate and source
duration. YM import leaves count-zero slots empty.

### 0.2.0, 2026-09-11

[v0.2.0](https://github.com/odipar/YMXS/releases/tag/v0.2.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L1077-L1101)

Structure 2 distinguishes rows from playback frames. Rename `frames` to
`rows` and the register data to `registers`. A nonrepeating tune ends one
call after the last row. Version 1 files require conversion. The Java
declarations in SPEC.md now compile.

JSON and CSV share the new names, including `### registers` in CSV. Dumps
retain frames. `SpecTest` compares SPEC.md 1 against
`src/main/java/org/ymxs/YMXS.java` without Javadoc.

### 0.1.1, 2026-09-11

[v0.1.1](https://github.com/odipar/YMXS/releases/tag/v0.1.1) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L1103-L1128)

CSV headings and column names occupy separate lines. Convert old CSV to
JSON with 0.1.0 before upgrading. JSON and structure version 1 remain
compatible.

Column order remains free. Reject commas in headings and headings without
column names. `circus.csv` demonstrates the layout.

### 0.1.0, 2026-09-10

[v0.1.0](https://github.com/odipar/YMXS/releases/tag/v0.1.0) · [Full notes](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md?plain=1#L1130-L1148)

First release. One tune structure, JSON and CSV encodings, structural
checks and writer rules. Five Java and Go tools support pipes. Releases
package the Go binaries by platform.

`ym-to-ymxs`, `ymxs-check`, `ymxs-csv-to-json`, `ymxs-json-to-csv` and
`ymxs-merge` use standard streams. `ParityTest` compares output byte for
byte.
