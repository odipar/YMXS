<a id="ymxs---atari-st-tune-data"></a>

# YMXS - edit Atari ST music

YMXS lets you edit a tune in a spreadsheet. Each row describes
what changes in the music, such as a new pitch, a quieter voice
or the start of a drum sample. You can also export YMXS as JSON
from a tracker.

**AI wrote most of YMXS.** See [attribution](#attribution) and
[LICENSE](LICENSE).

## Getting started

If you have [YMXR][all], you're ready to edit. For editing alone,
download [YMXS][tools], unzip it and add its directory to your `PATH`.

[player]: https://github.com/odipar/YMXR#converting-and-playing
[all]: https://github.com/odipar/YMXR#getting-started
[tools]: https://github.com/odipar/YMXS/releases

## Change where the music loops

Start with a YM file named `tune.ym` or save [the sample][sample]
under that name. Run these commands in the same folder. On Windows,
use Command Prompt. If you have `tune.json` already, skip the first
command.

[sample]: https://github.com/odipar/YMXR/blob/adf66b1907b0dadc1b92d9577aa28b3ef643fa36/ym/test/Turrican%20-%20world%204-3.ym

```bash
ym-to-ymxs < tune.ym > tune.json
ymxs-json-to-csv < tune.json > tune.csv
```

Open `tune.csv` in a spreadsheet. To play the intro once, set
`repeat` in the `tune` block to the row where the main theme starts.
Use the tune's row numbers, which start at `0`. Clear `repeat` to
play the tune once.

Keep the headings and column names. Save as comma-separated text,
then convert back to JSON.

```bash
ymxs-csv-to-json < tune.csv | ymxs-check > edited.json
```

Review any [warnings](doc/SPEC.md#6-the-rules-a-writer-satisfies)
in the terminal, then [play `edited.json` with YMXR][player].

<a id="reading-and-playback"></a>

## How a tune works

In *Four rows, one square* ([CSV](doc/tunes/example.csv),
[JSON](doc/tunes/example.json)), the player reads one row per
**frame**, 50 times a second. Row 0 starts Timer A. Each timer
interrupt, or **tick**, switches the volume of voice A between
13 and 0.

Row 1 slows the ticks. Row 2 changes the pitch. It has no timer
command, so the effect continues until row 3 stops it and sets the
volume to 12. The tune then repeats.

In the CSV, `count` in `timerA` controls the tick rate. The two
rows in `value` set the volume levels. See [what the player writes][trace].

[trace]: https://github.com/odipar/YMXR#reading-and-playback

<details>
<summary>More examples and playback rules</summary>

<a id="writing-a-tune"></a>

| Task | Example | Rule |
|---|---|---|
| Play a sample after a square wave | [Drum](doc/tunes/digidrum.json) | [Sources](doc/SPEC.md#32-the-sources) |
| Wait for a source to finish | [Deferred start](doc/tunes/deferred.json) | [Deferred start](doc/SPEC.md#35-a-deferred-start) |
| Change volume without restarting | [Fade](doc/tunes/fade.json) | [Mappings](doc/SPEC.md#36-transformations-and-mappings) |
| Loop part of a source | [Moving cut](doc/tunes/cut.json) | [Cuts](doc/cuts.md) |
| Read register values from the frame | [Copy](doc/conformance/tunes/copy-from-frame.json) | [Copy from frame](doc/SPEC.md#38-copy-from-frame) |
| Restart a square wave | [Sync](doc/conformance/tunes/sync.json) | [Square sync](doc/square-sync.md) |
| Share a timer with the host | [Claims](doc/conformance/tunes/claims.json) | [Frames](doc/SPEC.md#4-what-a-frame-does) |

See the [command guide](doc/tools.md) for checking and merging tunes.
The [YM import rules](doc/ym.md) cover effects and repeat options.

</details>

<a id="implementing-a-player-or-a-reader"></a>

<details>
<summary>Implementing a reader or player</summary>

[YMXS](doc/SPEC.md) defines the tune and its playback. [JSON](doc/json.md)
and [CSV](doc/csv.md) encode the tune. A player can use a separate
binary layout. See the [frame order](doc/SPEC.md#4-what-a-frame-does)
and [tick order](doc/SPEC.md#5-what-a-tick-does).

Compare [frame records](doc/SPEC.md#7-what-a-recorder-reports) with
the [conformance kit](doc/conformance). Test timer writes separately.

</details>

<a id="building"></a>

<details>
<summary>Building the tools from source</summary>

Use Java 23 and Maven for the [Java tools](src/main/java/org/ymxs).
Run `mvn test` from the repository root. See the
[build guide](doc/tools.md#11-the-two-trees) for scripts and tests.
For [Go](go), run

```bash
(cd go && go test ./... && go build ./cmd/...)
```

To use YMXS in another Go project, run

```bash
go get github.com/odipar/ymxs/go@v0.14.1
```

See [file compatibility](doc/RELEASES.md).

</details>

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
