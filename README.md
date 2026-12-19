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

**Can I edit the CSV in a spreadsheet?** Yes. Keep headings and column
names, save with comma separators and [convert back](doc/csv.md).

```bash
ymxs-csv-to-json < tune.csv | ymxs-check > edited.json
```

**Why warn about valid input?** `ymxs-check` passes it through unchanged
and reports [writer rule](doc/SPEC.md#6-the-rules-a-writer-satisfies)
violations on standard error. See the [command guide](doc/tools.md) for
exit codes, repeat options and `ymxs-merge`.

## Reading and playback

Read *Four rows, one square* in [JSON](doc/tunes/example.json) or
[CSV](doc/tunes/example.csv). Follow a register down a column or a frame
across a row.

**Does a blank source cell stop Timer A?** No. Row 1 changes the count.
Ticks still alternate voice A's volume between 13 and 0. Row 3 stops the
timer and sets R8 to 12. Row 0 follows.

```mermaid
flowchart TD
    host["Frame · Host call"] --> frame["Read tune row"]
    frame --> claim["Claim listed timers"]
    claim --> ops["Start, change or stop effects"]
    ops --> writes["Write registers set by the row"]
    writes --> restore["Restore listed timers"]
    restore --> next["Advance, repeat or end"]
    tick["Tick · Timer interrupt"] --> active["Use the running effect"]
    active --> source["Read source at current place"]
    source --> map["Apply the mapping"]
    map --> target["Write target registers"]
    target --> place["Advance within the cut<br/>or handle its last row"]
    ops -.->|source and mapping| source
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

You may implement [SPEC.md](doc/SPEC.md) independently or use the
structure, tools and tests in `src/` and `go/` on any platform, including
in commercial releases. In both cases, acknowledge YMXS in your
documentation (condition 2). See [LICENSE](LICENSE) for the full terms and
the LHA depacker notices.

## Attribution

YMXS, its specification, its tools and its tests are © 2026 Robbert van
Dalen. Claude (Anthropic's Claude Code) wrote the structure, the two
trees of tools, the tests and most of the documents, under Robbert van
Dalen's direction: he requested, read and merged every change.

The YM3, YM5 and YM6 register-dump formats are by Arnaud Carré
(Leonard/Oxygene); `ym-to-ymxs` reads them, and its LHA depacker is a
port of the LZH code of his ST-Sound library, itself based on LZH code by
Haruhiko Okumura (1991) and Kerwin F. Medina (1996).
