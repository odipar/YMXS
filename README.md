# YMXS - Atari ST tune data

YMXS defines the register writes and timer effects in a tune. Use the
tools here to import, check and edit tunes. To hear one on an Atari ST
or in an emulator, use [YMXR](https://github.com/odipar/YMXR).

**AI wrote most of YMXS.** See [attribution](#attribution) and
[LICENSE](LICENSE).

## Getting started

Download the [tools](https://github.com/odipar/YMXS/releases) for
Windows, macOS or Linux on x64 or arm64. Unzip them and add their
directory to your path. Try [packed.ym](src/test/resources/packed.ym)
or a YM3, YM5 or YM6 dump.

```bash
ym-to-ymxs < packed.ym > tune.json
ymxs-check < tune.json > checked.json
ymxs-json-to-csv < checked.json > tune.csv
```

Open `tune.csv` in a spreadsheet. Keep the block headings and column
names. After saving, convert back to JSON and check the result.

```bash
ymxs-csv-to-json < tune.csv | ymxs-check > edited.json
```

`ymxs-check` passes valid input through unchanged. Read warnings on
standard error. For exit codes, repeat options and combining tunes
with `ymxs-merge`, see the [command guide](doc/tools.md).

## Reading and playback

Open [example.json](doc/tunes/example.json) beside
[example.csv](doc/tunes/example.csv). Both encode *Four rows, one
square*. Read down a register column to follow one setting over time.
Read across a row to see the work for one frame.

Timer A starts a square wave on voice A. Each tick alternates the
volume between 13 and 0. The final row stops the timer and writes 12
to R8. The next frame reads row 0 again.

```mermaid
flowchart TD
    host["Host call"] --> frame["Read tune row"]
    frame --> timers["Claim timers and apply operations"]
    timers --> writes["Write registers set by the row"]
    writes --> restore["Restore timers listed in the row"]
    timers -.->|running timer| tick["Timer interrupt"]
    tick --> source["Read source row"]
    source --> map["Apply mapping"]
    map --> target["Write target registers"]
```

A **frame** follows the tune's rate. A **tick** follows the effect's
rate. The two paths show order within each event. A tick can occur
more than once between host calls.

## Writing a tune

| Task | Example | Rule |
|---|---|---|
| Play a sample after a square wave | [Drum](doc/tunes/digidrum.json) | [Sources](doc/SPEC.md#32-the-sources) |
| Wait for a source to finish | [Deferred start](doc/tunes/deferred.json) | [Deferred start](doc/SPEC.md#35-a-deferred-start) |
| Change volume without restarting | [Fade](doc/tunes/fade.json) | [Mappings](doc/SPEC.md#36-transformations-and-mappings) |
| Loop part of a source | [Moving cut](doc/tunes/cut.json) | [Cuts](doc/cuts.md) |
| Read register values from the frame | [Copy](doc/conformance/tunes/copy-from-frame.json) | [Copy from frame](doc/SPEC.md#38-copy-from-frame) |
| Restart a square wave | [Sync](doc/conformance/tunes/sync.json) | [Square sync](doc/square-sync.md) |
| Share a timer with the host | [Claims](doc/conformance/tunes/claims.json) | [Frames](doc/SPEC.md#4-what-a-frame-does) |

## Implementing a player or a reader

Start with the [specification](doc/SPEC.md). A multi contains tunes
numbered from 1. Rows start at 0. A player selects its binary layout.

- [JSON](doc/json.md) encodes every tune. [CSV](doc/csv.md) requires
  text free of carriage returns and line feeds.
- [YM import](doc/ym.md) defines how a dump becomes a tune.
- Compare frame records with the [conformance kit](doc/conformance).
  Test tick writes separately.

## Building

Use Java 23 and Maven for the [Java implementation](src/main/java/org/ymxs).
Run `mvn test` from the repository root. See the [build instructions](doc/tools.md#11-the-two-trees)
for the scripts in [bin](bin), pipe tests and comparisons with Go.

Build and test the [Go module](go) from the repository root.

```bash
(cd go && go test ./... && go build ./cmd/...)
```

To use the module in another Go project, run

```bash
go get github.com/odipar/ymxs/go@v0.14.1
```

See [releases](doc/RELEASES.md) for packages and version history and
[YMX](https://github.com/odipar/YMX) for the other projects.

## License

The format may be implemented freely; [SPEC.md](doc/SPEC.md) is the
specification, and an independent reader, player or writer of it owes
only the acknowledgement of condition 2 of [LICENSE](LICENSE):
documentation that indicates YMXS was used. The structure, the tools and
the tests under `src/` and `go/` may be used freely within your programs,
for any platform, commercial releases included, on that same condition.
LICENSE is the whole of the terms, with the notices that cover the LHA
depacker.

## Attribution

YMXS, its specification, its tools and its tests are © 2026 Robbert van
Dalen. Claude (Anthropic's Claude Code) wrote the structure, the two
trees of tools, the tests and most of the documents, under Robbert van
Dalen's direction: he requested, read and merged every change.

The YM3, YM5 and YM6 register-dump formats are by Arnaud Carré
(Leonard/Oxygene); `ym-to-ymxs` reads them, and its LHA depacker is a
port of the LZH code of his ST-Sound library, itself based on LZH code by
Haruhiko Okumura (1991) and Kerwin F. Medina (1996).
