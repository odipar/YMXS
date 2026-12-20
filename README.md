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

**Why does the volume keep changing on row 2?** In *Four rows, one
square* ([CSV](doc/tunes/example.csv), [JSON](doc/tunes/example.json)),
the host plays one row per **frame** at 50 Hz. Each Timer A interrupt
is a **tick**. While Timer A runs, each tick writes the next value
from source 1 to R8, alternating 13 and 0.

| Row | Timer A in the CSV | Result |
|---|---|---|
| 0 | Start at prescaler 50, count 60 | Begin the square wave. |
| 1 | Change count to 61 | Slow the ticks at the same prescaler. |
| 2 | No `timerA` entry | Change only the tone period (R0 and R1). The square continues. |
| 3 | Stop | Stop Timer A before writing 12 to R8. Repeat from row 0. |

To change the tick rate, edit `count` in `timerA`. To change the
volume levels, edit the two rows in `value`.

See the [frame order](doc/SPEC.md#4-what-a-frame-does),
[tick order](doc/SPEC.md#5-what-a-tick-does) and
[record for these four rows](doc/SPEC.md#7-what-a-recorder-reports).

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

See [releases](doc/RELEASES.md) for packages and file compatibility.
[YMX](https://github.com/odipar/YMX) lists the other projects.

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
