# Releases

## What a release contains

[Download YMXS](https://github.com/odipar/YMXS/releases) for Windows,
macOS or Linux (x64 or arm64). Each of the six packages includes all
five tools. Java is optional.
See [packaging and manifests](tools.md#12-a-release).

For matching instructions, open the command guide at the tool release
tag. The module `github.com/odipar/ymxs/go` uses the same tag with a
`go/` prefix.

| Published | Release tag | Go tag | Write | Read |
|---|---|---|---|---|
| YMXS | `v0.15.0` | `go/v0.15.0` | 15 | 3 to 15 |

See [release notes and the archive](#published).

## File compatibility

Check `version` in JSON or the CSV `multi` block against the **Read**
range above. From [structure](SPEC.md#the-ymxs-format) 3 onwards,
tools read versions 3 through the version they write.
See the [JSON reader rules](json.md#2-the-file) and
[CSV columns](csv.md#3-the-blocks).

| Structure | Change affecting readers |
|---|---|
| 15 | `claimRestore` replaces `claim` and `restore`: 1 claims a timer, 2 restores it, 3 claims and restores it. |
| 14 | `claim` and `restore` allow explicit timer ownership. Through version 13 all tune timers are implicit. |
| 13 | `Start`, `Change` and `Stop` replace separate retunes, remaps and recuts. Timers retain target, prescaler, count and mapping parts. Voices retain sync lengths. Lists preserve file order. JSON runs encode repeated -1 cells. Sync voice targets use 28 to 30. |
| 12 | `syncSteps` stores per-row lengths 1 to 16. |
| 11 | `evenSyncs` selects length 2 or 1. |
| 10 | Frame syncs and sync tone targets 25 to 27. |
| 9 | Source 0 copies frame values. |
| 8 | Inclusive cuts and recuts. |
| 7 | Transformations and remaps. |
| 5 and 6 | Deferred starts. Read 5 as 6, using the old length modulo the new length with `placeReset` clear on whole tables. |
| 4 | Multi-register targets 14 to 24 and source widths up to three. |
| 3 | Single-register targets 0 to 13. Timer count 0 means 256 divided clock steps per tick. |

**Earlier files need conversion.** For 0.1.0 CSV, first export JSON
with 0.1.0. For structure 2, rename register columns `rows` to
`registers` and the row count `frames` to `rows`. For structure 3,
convert timer count 256 to 0. Keep 1 to 255 and unset -1. In a YM
dump a zero count still means an inactive slot.

## Published

[Full notes through 0.14.1](https://github.com/odipar/YMXS/blob/5606d29fe0cd1d87030dc1d23027ab3461c7dd89/doc/RELEASES.md)
include historical comparisons, measurements and test counts.

### 0.15.0, 2026-12-21

[v0.15.0](https://github.com/odipar/YMXS/releases/tag/v0.15.0) · 304 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.15.0 | 15 |

One column a timer, `claimRestore`, replaces `claim` and `restore` in
JSON and CSV (#135). 1 claims the timer, 2 restores it, 3 claims and
restores it. Playback and frame records are those of structure 14.

Version 14 files with `claim` and `restore` read as before. A column
of another version is a form error. The 0.14.1 tools reject version 15.

All 28 example and kit tunes, written by the 0.14.1 Go tools as JSON
and as CSV, read as the same tunes. The JSON of 27 differs from that
of 0.14.1 in the version alone, and `claims` also has the new column.

README.md starts from an edit to a tune, and the documents are
shorter (#138).

### 0.14.1, 2026-12-17

[v0.14.1](https://github.com/odipar/YMXS/releases/tag/v0.14.1) · 302 tests passed, 0 skipped

| Release | Structure |
|---|---|
| 0.14.1 | 14 |

All 28 example and kit tunes in this release survived a LibreOffice
round trip. The 0.14.0 Go tools rejected all 28 saved files. All
five tools matched 0.14.0 output and reports on the originals and
twelve dump imports.

JSON and CSV accept one initial U+FEFF. CSV accepts trailing commas
on headings and one trailing CR per line. Skip blank lines even with
commas, except in a `source` or `transformation` block before its
first row. There, a blank line with a comma supplies an empty row.
Semicolon separators remain invalid (#136).
