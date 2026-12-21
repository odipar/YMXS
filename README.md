<a id="ymxs---atari-st-tune-data"></a>

# YMXS - edit Atari ST music

Use a spreadsheet to turn a **RhYMe** export into a title screen
loop. Keep the original for the credits.

**AI wrote most of YMXS.** See [attribution](#attribution) and
[LICENSE](LICENSE).

## Getting started

If you have [YMXR][all], use the included tools. For editing
alone, unzip [YMXS][tools] and add the tools folder to your `PATH`.

[player]: https://github.com/odipar/YMXR#converting-and-playing
[all]: https://github.com/odipar/YMXR/releases
[tools]: https://github.com/odipar/YMXS/releases
[song]: <https://raw.githubusercontent.com/odipar/YMXS/main/doc/tunes/hydrophobic.ymxs>

<a id="edit-loop"></a>

## Change where the music loops

Open a terminal in the folder containing Steen's
[*Hydrophobic Sealant*][song] (`hydrophobic.ymxs`). On Windows, use
Command Prompt. Convert the RhYMe export from JSON to CSV.

```bash
ymxs-json-to-csv < hydrophobic.ymxs > tune.csv
```

In a spreadsheet, edit two cells under `### tune` in `tune.csv`.

- Set `title` to `Sealant loop` to distinguish the two versions on the ST.
- Enter `0` in the blank `repeat` cell to loop from the beginning.
  To skip an intro, enter the row number where the main theme starts.

Leave the `### source` blocks and headings unchanged. Save as
comma-separated text and convert back to YMXS.

```bash
ymxs-csv-to-json < tune.csv | ymxs-check > loop.ymxs
```

Review any [warnings](doc/SPEC.md#6-the-rules-a-writer-satisfies),
then [combine both versions in `SET.PRG`][player].

<a id="reading-and-playback"></a>

## How a tune works

The player reads one row per **frame**, 50 times a second in
*Hydrophobic Sealant*. In the `timerA` block of `tune.csv`, row 1
starts source 1 (`square 15`) on the volume register of voice A.

While source 1 runs, timer interrupts (**ticks**) write 15 and 0
alternately. Row 3 switches to source 2.
[Why is row 2 missing?](doc/csv.md#8-the-example)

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
For YM5 or YM6 see [effect conversion](doc/ym.md) and
[loop defaults by package](doc/tools.md#9-ym-to-ymxs).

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

For the [Java tools](src/main/java/org/ymxs), use Maven and the
Java release in [pom.xml](pom.xml). From the repository root,
`mvn test` runs the Java tests. [`bin/suite`](doc/tools.md#11-the-two-trees)
also prepares the classpath and checks for skipped tests.

For the [Go tools](go), use the Go version in [go.mod](go/go.mod).
From the repository root, test and build the commands in `dist/`.

```bash
(cd go && go test ./... && go build -o ../dist/ ./cmd/...)
```

For the tools in a web page or under Node, see the
[WebAssembly module](wasm/README.md).

To use the module in another project, match the
[release tag](doc/RELEASES.md) for the tools you use. For example,

```bash
go get github.com/odipar/ymxs/go@v0.16.0
```

See [file compatibility](doc/RELEASES.md#file-compatibility).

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
